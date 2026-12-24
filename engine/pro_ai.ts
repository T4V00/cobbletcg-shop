/*
 * 1.8.0: ProAi, the stronger duel bot (levels 2..4). Easy and Normal keep twinleaf's SimpleTacticsAi untouched.
 *
 * Each call to decodeNextAction() plans the rest of the bot's turn with a beam search over cloned game states:
 *  - candidate actions are generated in phase order (draw Supporters, Items, bench/evolve, abilities, energy, tools,
 *    stadium, retreat, attack) and simulated on a fast state clone (logs dropped, playability checks skipped);
 *  - hidden information is determinized (own deck + prizes, opponent hand + deck + prizes are shuffled together);
 *  - coin flips alternate heads/tails, and attacks that flip are simulated twice (heads first / tails first) and
 *    averaged: an expected value instead of twinleaf's ALL_HEADS;
 *  - the end-of-turn evaluation counts prizes (ex/V = 2, Mega ex = 3), damage toward KOs, board development and an
 *    opponent-reply penalty for exposed multi-prize Pokemon; resource holds keep Boss's Orders, Unfair Stamp, Judge,
 *    Special Red Card and recovery cards in hand until they pay off; deck thinning stops under 8 cards;
 *  - archetype scripts (level 4) tweak the weights per deck plan;
 *  - review fixes: simulations use copy-on-write Cards and the real state's Cards are restored after planning, so no
 *    simulation can write into the real match; lines that stop without attacking simulate the end of turn; Special
 *    Energy is asked what it provides; the bot's own yes/no prompts are decided by lookahead; attack damage that is
 *    not printed is learned from the simulations; a build-up term concentrates energy on the next attacker.
 * Every step is capped by simulations (Hard ~150, Champion ~600) and time-boxed (250 ms); when the box runs out the
 * best action found so far is used (greedy fallback), and with nothing found it falls back to SimpleTacticsAi.
 */
import { Store } from '../../vendor/twinleafgg/ptcg-server/src/game/store/store';
import { StoreHandler } from '../../vendor/twinleafgg/ptcg-server/src/game/store/store-handler';
import { State, GamePhase } from '../../vendor/twinleafgg/ptcg-server/src/game/store/state/state';
import { Player } from '../../vendor/twinleafgg/ptcg-server/src/game/store/state/player';
import { PokemonCardList } from '../../vendor/twinleafgg/ptcg-server/src/game/store/state/pokemon-card-list';
import { Card } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/card';
import { PokemonCard } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/pokemon-card';
import { TrainerCard } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/trainer-card';
import { EnergyCard } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/energy-card';
import { Stage, CardType, CardTag, TrainerType, SpecialCondition, EnergyType } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/card-types';
import { PlayCardAction, PlayerType, SlotType, CardTarget } from '../../vendor/twinleafgg/ptcg-server/src/game/store/actions/play-card-action';
import { AttackAction, PassTurnAction, RetreatAction, UseAbilityAction, UseStadiumAction } from '../../vendor/twinleafgg/ptcg-server/src/game/store/actions/game-actions';
// 2.1.0: Pocket (Energy Zone attachments, point slots)
import { AttachZoneEnergyAction } from '../../vendor/twinleafgg/ptcg-server/src/game/store/actions/game-actions';
import { Format } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/card-types';
import { ResolvePromptAction } from '../../vendor/twinleafgg/ptcg-server/src/game/store/actions/resolve-prompt-action';
import { Action } from '../../vendor/twinleafgg/ptcg-server/src/game/store/actions/action';
import { Prompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/prompt';
import { ChooseCardsPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/choose-cards-prompt';
import { ConfirmPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/confirm-prompt';
import { ChoosePokemonPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/choose-pokemon-prompt';
import { CoinFlipPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/coin-flip-prompt';
import { ShuffleDeckPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/shuffle-prompt';
import { GameMessage } from '../../vendor/twinleafgg/ptcg-server/src/game/game-message';
import { StateUtils } from '../../vendor/twinleafgg/ptcg-server/src/game/store/state-utils';
import { SimpleTacticsAi } from '../../vendor/twinleafgg/ptcg-server/src/simple-bot/simple-tactics-ai';
import { allPromptResolvers } from '../../vendor/twinleafgg/ptcg-server/src/simple-bot/simple-bot-definitions';
import { setupPhaseReducer } from '../../vendor/twinleafgg/ptcg-server/src/game/store/reducers/setup-reducer';
import { playCardReducer } from '../../vendor/twinleafgg/ptcg-server/src/game/store/reducers/play-card-reducer';
import { playerTurnReducer } from '../../vendor/twinleafgg/ptcg-server/src/game/store/reducers/player-turn-reducer';
import { CAN_PLAY_CARD } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prefabs/prefabs';
import { getOverriddenReduceEffect } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/card-effect-overrides';
import { effectWasBlocked, stampEffectBlocker } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prefabs/auto-log';
import { TrainerEffect } from '../../vendor/twinleafgg/ptcg-server/src/game/store/effects/play-card-effects';
import { checkState } from '../../vendor/twinleafgg/ptcg-server/src/game/store/effect-reducers/check-effect';
import { CheckProvidedEnergyEffect } from '../../vendor/twinleafgg/ptcg-server/src/game/store/effects/check-effects';

// ------------------------------------------------------------------ options and scripts

export interface ProAiOptions {
  level: number;      // 2 = Hard, 3 = Champion, 4 = Challenger
  script?: string;    // archetype script id (used at level 4)
  seed?: number;
  ms?: number;        // time box per step (default 250)
  sims?: number;      // simulation cap per step (default by level)
}

/** 1.8.0: per-archetype weight multipliers (missing keys = 1). */
interface Weights {
  prize: number; oppDamage: number; benchDamage: number; board: number; energy: number; ready: number;
  threat: number; hand: number; oppHand: number; hold: number; bench: number; heal: number;
}

const BASE: Weights = { prize: 1, oppDamage: 1, benchDamage: 1, board: 1, energy: 1, ready: 1, threat: 1, hand: 1, oppHand: 1, hold: 1, bench: 1, heal: 1 };

/** 1.8.0: archetype scripts: small priority tweaks keyed by the deck pool's script id. */
const SCRIPTS: { [id: string]: Partial<Weights> } = {
  generic: {},
  // spread: damage counters on the bench set up later multi-KOs
  dragapult: { benchDamage: 1.8, oppDamage: 1.1 },
  // Basic Box / Mega Kangaskhan: power the attacker that can KO now (Crispin, Energy Switch)
  basic_box: { ready: 1.4, energy: 1.2, bench: 0.8 },
  // Alakazam Powerful Hand: damage scales with hand size, keep it big before attacking
  alakazam: { hand: 2.2, hold: 0.6 },
  // Crustle / stall: never expose the wall, heal, value the opponent's empty hand and deck
  crustle: { threat: 1.8, heal: 1.6, ready: 0.7, oppHand: 1.5 },
  // Slowking Seek Inspiration: needs a full hand and a healthy deck
  slowking: { hand: 1.4, ready: 1.2 },
  // Festival Lead: two attacks per turn, energy on the active attacker
  festival_lead: { ready: 1.4, energy: 1.2, oppDamage: 1.2 },
  // N's Zoroark: bench of N's Pokemon to copy, energy on board
  zoroark: { bench: 1.3, energy: 1.1 },
  // Mega Excadrill: heavy Metal energy investment, Petrel searches
  excadrill: { energy: 1.4, ready: 1.2 }
};

// 2.1.0 POCKET_WEIGHTS {
/** 2.1.0: weight multipliers applied on top of the script weights in Pocket matches (META_AI tunes this block). */
/**
 * 2.1.0 META_AI: with 3 points and a 3-Pokemon bench, keeping the board (and healing it) is worth more than in paper.
 * Pocket gauntlet, 600 games per level vs SimpleTacticsAi: {} Hard 69.3 % / Champion 68.0 %, this 75.2 % / 68.3 %;
 * prize / threat / ready / energy / hand / spread tweaks were all within noise of {} (300-game runs).
 */
export const POCKET_WEIGHTS: Partial<Weights> = Object.assign({ board: 1.3, heal: 1.4 },
  // 2.1.0: tuning hook for engine/gauntlet.js (env PTCG_POCKET_WEIGHTS); never set in game
  (globalThis as any).PTCG_POCKET_WEIGHTS || {});
// }

/** 2.1.0: Pocket rules in this state. */
function pocketState(state: State): boolean {
  return !!state.gameSettings && state.gameSettings.format === Format.POCKET;
}

function weightsFor(script: string | undefined): Weights {
  const w: any = Object.assign({}, BASE);
  const s = script && SCRIPTS[script] ? SCRIPTS[script] : {};
  for (const k of Object.keys(s)) w[k] = (s as any)[k];
  return w as Weights;
}

/** 1.8.0: per-step budgets by level (index = level). */
const SIMS = [0, 0, 250, 600, 600];
const WIDTH = [0, 0, 5, 7, 7];
const DEPTH = [0, 0, 8, 12, 12];
/** 1.8.0: time box per step in ms (Hard thinks less; the contract caps every level at 250 ms). */
const TIME = [0, 0, 200, 250, 250];
/**
 * 2.7.1: Minecraft's Java runs GraalJS as an interpreter: about 30 ms per simulation, 50 times slower than Node. The time
 * box alone left 6-8 simulations per step, all spent before the attacks (last in phase order), so Hard and above passed
 * every turn. A step now keeps going past TIME until it has done MIN_SIMS, up to SLOW_MS; fast engines never notice.
 */
const MIN_SIMS = [0, 0, 28, 40, 40];
const SLOW_MS = 1200;
/** 2.7.1: "pass" only beats an attack that deals damage when the attack is worse by more than this (heavy self-harm). */
const PASS_MARGIN = 250;
/**
 * 1.8.0: hidden-information samples per step; their values are averaged per first action. Two samples tested even
 * with one at Champion (81.7 % vs 80-83 %, 120 games) at a higher ms/step, so every level uses one for now.
 */
const SAMPLES = [0, 0, 1, 1, 1];

/** 1.8.0: counters read by engine/gauntlet.js (globalThis.PTCG_AI). */
export const aiStats = { steps: 0, ms: 0, sims: 0, timeouts: 0, fallbacks: 0, maxMs: 0 };
(globalThis as any).PTCG_AI = aiStats;

// ------------------------------------------------------------------ small rng

function rng(seed: number): () => number {
  let s = (seed >>> 0) || 0x9e3779b9;
  return () => { s ^= s << 13; s >>>= 0; s ^= s >>> 17; s ^= s << 5; s >>>= 0; return s / 4294967296; };
}

function shuffleInPlace<T>(a: T[], r: () => number): void {
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(r() * (i + 1));
    const t = a[i]; a[i] = a[j]; a[j] = t;
  }
}

// ------------------------------------------------------------------ fast state clone + simulator

/**
 * 1.8.0: like twinleaf's deepClone but with a Map instead of a linear ref list, so it is O(n). Unlike twinleaf's, Cards
 * are copied too (review F4): reducers write per-game fields on Cards (damageTakenLastTurn, movedToActiveThisTurn,
 * usedRoar, extraPrizes...), and with shared Cards every simulation wrote them into the real match. The memo Map
 * keeps Card identity consistent inside one clone.
 */
function fastClone(src: any, seen: Map<any, any>): any {
  if (src === null || typeof src !== 'object') return src;
  const got = seen.get(src);
  if (got !== undefined) return got;
  if (src instanceof Card) return cloneCard(src, seen);
  if (Array.isArray(src)) {
    const a: any[] = new Array(src.length);
    seen.set(src, a);
    for (let i = 0; i < src.length; i++) a[i] = fastClone(src[i], seen);
    return a;
  }
  if (src instanceof Map) {
    const m = new Map();
    seen.set(src, m);
    src.forEach((v, k) => m.set(fastClone(k, seen), fastClone(v, seen)));
    return m;
  }
  if (src instanceof Set) {
    const s = new Set();
    seen.set(src, s);
    src.forEach(v => s.add(fastClone(v, seen)));
    return s;
  }
  const dest = Object.create(Object.getPrototypeOf(src));
  seen.set(src, dest);
  for (const k in src) {
    if (Object.prototype.hasOwnProperty.call(src, k)) dest[k] = fastClone(src[k], seen);
  }
  return dest;
}

/** 1.8.0: printed card data (arrays never written during a game): shared with the real Card, not copied. */
const STATIC_CARD_FIELDS = new Set(['attacks', 'powers', 'weakness', 'resistance', 'retreat', 'cardType', '_tags', 'cardTag',
  'evolvesTo', 'evolvesToStage', 'evolvesFromBase', 'archetype', 'provides']);

/** 1.8.0: on a simulation Card, the real-match Card it copies on write. */
const CARD_BASE = Symbol('proAiCardBase');

/**
 * 1.8.0: copy-on-write Card (review F4). The copy's prototype is the real-match Card, so reads of untouched fields fall
 * through to it and every field write (damageTakenLastTurn = .., movedToActiveThisTurn = .., usedRoar = ..) lands on
 * the copy, never on the real Card. A copy of a copy points at the same real Card (the chain stays one level deep) and
 * takes over the copy's own fields. The real Card's object fields (its Marker, CardList, _runtimeTags, Effects kept
 * on the card) stay shared: a simulation changing them in place is undone by guardCards() after planning.
 * Measured at Champion (30 games, 15 workers): shared Cards 92 sims/step; copying every Card field 41; this ~85.
 */
function cloneCard(src: any, seen: Map<any, any>): any {
  const base = src[CARD_BASE] || src;
  const dest = Object.create(base);
  dest[CARD_BASE] = base;
  seen.set(src, dest);
  if (src === base) {
    // copy-attack-delegation reads a source card's MARKER constants with Object.keys (own fields only)
    const mk = markerKeys(base);
    for (let i = 0; i < mk.length; i++) dest[mk[i]] = base[mk[i]];
    return dest;
  }
  const keys = Object.keys(src);
  for (let i = 0; i < keys.length; i++) dest[keys[i]] = fastClone(src[keys[i]], seen);
  return dest;
}

const MARKER_KEYS = new Map<any, string[]>();

/** 1.8.0: the string-valued *MARKER* fields of a Card class (constants, the same for every instance). */
function markerKeys(card: any): string[] {
  const proto = Object.getPrototypeOf(card);
  let ks = MARKER_KEYS.get(proto);
  if (!ks) {
    ks = Object.keys(card).filter(k => /MARKER/i.test(k) && typeof card[k] === 'string');
    MARKER_KEYS.set(proto, ks);
  }
  return ks;
}

/**
 * 1.8.0: snapshot of the mutable data of every Card reachable from the real state (own fields, plus one level into
 * its object fields: Marker.markers, CardList.cards, _runtimeTags..., and the own fields of its attack / power objects). The returned function puts it all back; plan()
 * runs it after every search, so no simulation can leave a trace on the real match (review F4).
 */
function guardCards(state: State): () => void {
  const seen = new Set<any>();
  const restores: (() => void)[] = [];
  const saveArray = (a: any[]) => {
    const copy = a.slice();
    restores.push(() => {
      if (a.length === copy.length) {
        let same = true;
        for (let i = 0; i < a.length; i++) if (a[i] !== copy[i]) { same = false; break; }
        if (same) return;
      }
      a.length = 0;
      for (let i = 0; i < copy.length; i++) a.push(copy[i]);
    });
  };
  const saveFields = (o: any, deep: boolean) => {
    const keys = Object.keys(o), vals = keys.map(k => o[k]);
    restores.push(() => {
      for (const k of Object.keys(o)) if (!keys.includes(k)) delete o[k];
      for (let i = 0; i < keys.length; i++) if (o[keys[i]] !== vals[i]) o[keys[i]] = vals[i];
    });
    for (let i = 0; i < keys.length; i++) {
      const v = vals[i];
      if (v === null || typeof v !== 'object' || seen.has(v)) continue;
      if (v instanceof Card) { walk(v); continue; }
      if (deep && (keys[i] === 'attacks' || keys[i] === 'powers') && Array.isArray(v)) {
        // printed data, but some cards flip flags on it during a game (Dipplin: attacks[0].barrage = true)
        seen.add(v);
        for (const x of v) if (x && typeof x === 'object' && !seen.has(x)) { seen.add(x); saveFields(x, false); }
        continue;
      }
      if (!deep || STATIC_CARD_FIELDS.has(keys[i])) continue;
      seen.add(v);
      if (Array.isArray(v)) { saveArray(v); for (const x of v) if (x instanceof Card) walk(x); continue; }
      saveFields(v, false);
      for (const k of Object.keys(v)) {
        const x = v[k];
        if (Array.isArray(x) && !seen.has(x)) { seen.add(x); saveArray(x); for (const y of x) if (y instanceof Card) walk(y); }
      }
    }
  };
  const walk = (o: any) => {
    if (o === null || typeof o !== 'object' || seen.has(o)) return;
    seen.add(o);
    if (o instanceof Card) { saveFields(o, true); return; }
    if (o === state.logs) return;
    if (Array.isArray(o)) { for (const x of o) walk(x); return; }
    if (o instanceof Map) { o.forEach((v, k) => { walk(k); walk(v); }); return; }
    if (o instanceof Set) { o.forEach(v => walk(v)); return; }
    for (const k of Object.keys(o)) walk(o[k]);
  };
  walk(state);
  return () => { for (let i = restores.length - 1; i >= 0; i--) restores[i](); };
}

/**
 * Clone of a state without its log and without the prompts already answered (the engine keeps both forever; the
 * answered prompts alone were most of a clone's objects late in a game).
 */
function cloneState(state: State): State {
  const logs = state.logs, prompts = state.prompts;
  state.logs = [];
  state.prompts = prompts.filter(p => p.result === undefined);
  try {
    return fastClone(state, new Map()) as State;
  } finally {
    state.logs = logs;
    state.prompts = prompts;
  }
}

/** 1.8.0: debug only: one line per Card reachable from the state, with its own primitive fields and array lengths. */
function cardFingerprint(state: State): string {
  const seen = new Set<any>(), lines: string[] = [];
  const walk = (o: any) => {
    if (o === null || typeof o !== 'object' || seen.has(o)) return;
    seen.add(o);
    if (o instanceof Card) {
      const f: string[] = [];
      for (const k of Object.keys(o).sort()) {
        const v = (o as any)[k];
        if (v === null || typeof v !== 'object') f.push(k + '=' + String(v));
        else if (Array.isArray(v)) f.push(k + '#' + v.length);
        else if (!(v instanceof Card)) {
          for (const k2 of Object.keys(v)) {
            const x = v[k2];
            if (x === null || typeof x !== 'object') f.push(k + '.' + k2 + '=' + String(x));
            else if (Array.isArray(x)) f.push(k + '.' + k2 + '#' + x.length);
          }
        }
      }
      lines.push(o.fullName + '#' + o.id + ' ' + f.join(','));
      return;
    }
    if (o === state.logs) return;
    if (Array.isArray(o)) { for (const x of o) walk(x); return; }
    if (o instanceof Map) { o.forEach((v, k) => { walk(k); walk(v); }); return; }
    if (o instanceof Set) { o.forEach(v => walk(v)); return; }
    for (const k of Object.keys(o)) walk(o[k]);
  };
  walk(state);
  return lines.join('\n');
}

interface Resolver { resolvePrompt(state: State, player: Player, prompt: Prompt<any>): Action | undefined; }

class Sim implements StoreHandler {
  store: Store;
  flips = 0;
  sawFlip = false;

  constructor(state: State, private rand: () => number, private headsFirst: boolean, private resolvers: Resolver[]) {
    this.store = new Store(this);
    this.store.state = cloneState(state);
    const st: any = this.store;
    st.calculatePlayability = (s: State) => s; // 1.8.0: no UI playability inside simulations
    // 1.8.0: Store.reduce without its full-state backup (a failed simulation is thrown away anyway)
    st.reduce = function (state: State, action: Action): State {
      this.promptItems.length = 0;
      state = setupPhaseReducer(this, state, action);
      state = playCardReducer(this, state, action);
      state = playerTurnReducer(this, state, action);
      this.resolveWaitItems();
      if (this.promptItems.length === 0) state = checkState(this, state);
      return state;
    };
    st.log = function () { /* 1.8.0: no logs (and no locale time formatting) inside simulations */ };
    // 1.8.0: Store.callReduceEffect with a static import: the bundled original runs a require() (an esbuild export
    // copy) for every Trainer card on every effect, about a quarter of all simulation time
    st.callReduceEffect = function (card: any, store: any, state: State, effect: any): State {
      const resolvingThisTrainer = effect instanceof TrainerEffect && effect.trainerCard === card;
      const previous = this.resolvingTrainer;
      if (resolvingThisTrainer) this.resolvingTrainer = { player: effect.player, trainerCard: effect.trainerCard };
      const alreadyBlocked = effectWasBlocked(effect);
      try {
        if (card.trainerType !== undefined) {
          const override = getOverriddenReduceEffect(card, (store && store.handler && store.handler.gameSettings && store.handler.gameSettings.format) || 0);
          if (override) return override(store, state, effect);
        }
        return card.reduceEffect(store, state, effect);
      } finally {
        stampEffectBlocker(effect, card, alreadyBlocked);
        if (resolvingThisTrainer) this.resolvingTrainer = previous;
      }
    };
  }

  onStateChange(state: State): void { /* simulation only */ }

  /** Ids of the hand cards `me` can play now (only for candidate generation; this simulator is thrown away after). */
  playable(me: number): Set<number> {
    const out = new Set<number>();
    const state = this.store.state;
    const pl = state.players.find(p => p.id === me);
    if (!pl) return out;
    for (const c of pl.hand.cards.slice()) {
      // Rare Candy's check scans the whole card database: let the simulation decide instead
      if (c.name === 'Rare Candy') { out.add(c.id); continue; }
      try { if (CAN_PLAY_CARD(this.store, state, pl, c)) out.add(c.id); } catch (e) { /* not playable */ }
    }
    return out;
  }

  private arbiter(state: State): ResolvePromptAction | undefined {
    for (const p of state.prompts) {
      if (p.result !== undefined) continue;
      if (p instanceof ShuffleDeckPrompt) {
        const owner = state.players.find(pl => pl.id === p.getPerspectivePlayerId());
        const n = owner ? owner.deck.cards.length : 0;
        const order: number[] = [];
        for (let i = 0; i < n; i++) order.push(i);
        shuffleInPlace(order, this.rand);
        return new ResolvePromptAction(p.id, order);
      }
      if (p instanceof CoinFlipPrompt) {
        this.sawFlip = true;
        const heads = (this.flips++ % 2 === 0) === this.headsFirst;
        return new ResolvePromptAction(p.id, heads);
      }
    }
    return undefined;
  }

  /** Runs an action and every prompt it opens. false = illegal or the simulation broke. */
  run(action: Action): boolean {
    try {
      this.store.dispatch(action);
      for (let guard = 0; guard < 80; guard++) {
        const state = this.store.state;
        const ar = this.arbiter(state);
        if (ar) { this.store.dispatch(ar); continue; }
        const prompt = state.prompts.find(p => p.result === undefined);
        if (!prompt) return true;
        const pl = state.players.find(p => p.id === prompt.playerId);
        if (!pl) return false;
        let act: Action | undefined;
        for (const r of this.resolvers) {
          try { act = r.resolvePrompt(state, pl, prompt); } catch (e) { act = undefined; }
          if (act) break;
        }
        this.store.dispatch(act || new ResolvePromptAction(prompt.id, null));
      }
      return false;
    } catch (e) {
      return false;
    }
  }
}

// ------------------------------------------------------------------ card math

function prizeValue(list: PokemonCardList): number {
  const c = list.getPokemonCard();
  if (!c) return 0;
  const t = c.tags || [];
  let v = 1;
  if (t.includes(CardTag.POKEMON_EX) || t.includes(CardTag.POKEMON_V) || t.includes(CardTag.POKEMON_VSTAR) || t.includes(CardTag.POKEMON_ex) || t.includes(CardTag.POKEMON_GX)) v++;
  if (t.includes(CardTag.POKEMON_SV_MEGA) || t.includes(CardTag.TAG_TEAM) || t.includes(CardTag.DUAL_LEGEND)) v++;
  if (t.includes(CardTag.POKEMON_VMAX) || t.includes(CardTag.POKEMON_VUNION)) v += 2;
  return v;
}

function maxHp(list: PokemonCardList): number {
  const c = list.getPokemonCard();
  return c ? Math.max(10, c.hp + ((list as any).hpBonus || 0)) : 0;
}

function hpLeft(list: PokemonCardList): number {
  return Math.max(0, maxHp(list) - list.damage);
}

/** Energy units on a Pokemon (each element of provides is one unit; ANY matches every type). */
function energyUnits(list: PokemonCardList): CardType[] {
  const out: CardType[] = [];
  for (const c of list.cards) {
    if (!(c instanceof EnergyCard)) continue;
    if (c.energyType === EnergyType.SPECIAL && specialUnits(c, list, out)) continue;
    for (const t of (c.provides || [])) out.push(t);
  }
  const extra: any = (list as any).energies;
  if (extra && extra.cards) for (const c of extra.cards) for (const t of ((c as any).provides || [])) out.push(t);
  return out;
}

/** 1.8.0: a do-nothing store for asking one Special Energy card what it provides (no ability / blocker checks). */
const STUB_STORE: any = { reduceEffect: (state: State) => state, prompt: (state: State) => state, log: () => { /* none */ } };

/**
 * 1.8.0: what a Special Energy provides where it is attached, asked from the card itself through a
 * CheckProvidedEnergyEffect (the engine's own rule): Ignition Energy gives [C][C][C] on an Evolution, Neo Upper Energy
 * two of any type on a Stage 2, Team Rocket's Energy two [P]/[D]... The static `provides` ([C] for all three) made
 * those decks look unable to attack: attack candidates were skipped and their attackers valued as unpowered. An entry
 * with mixed types ([P, D] = one of them) counts as one ANY unit. false = the card adds nothing itself (static).
 */
function specialUnits(c: EnergyCard, list: PokemonCardList, out: CardType[]): boolean {
  try {
    const eff = new CheckProvidedEnergyEffect(null as any, list);
    c.reduceEffect(STUB_STORE, null as any, eff);
    let any = false;
    for (const e of eff.energyMap) {
      if (e.card !== c) continue;
      any = true;
      const p = e.provides || [];
      if (p.length > 1 && p.some(t => t !== p[0])) out.push(CardType.ANY);
      else for (const t of p) out.push(t);
    }
    return any;
  } catch (e) {
    return false;
  }
}

/** How many more energy units the cost needs (0 = payable). */
function missingFor(cost: CardType[], units: CardType[]): number {
  const left = units.slice();
  let miss = 0, colorless = 0;
  for (const t of cost) {
    if (t === CardType.COLORLESS) { colorless++; continue; }
    let i = left.indexOf(t);
    if (i < 0) i = left.indexOf(CardType.ANY);
    if (i < 0) { miss++; continue; }
    left.splice(i, 1);
  }
  return miss + Math.max(0, colorless - left.length);
}

function attackDamage(attacker: PokemonCard, base: number, target: PokemonCardList): number {
  const tc = target.getPokemonCard();
  if (!tc || base <= 0) return base;
  let d = base;
  for (const w of tc.weakness || []) if (attacker.cardType.includes(w.type)) d = w.value === undefined ? d * 2 : d + w.value;
  for (const r of tc.resistance || []) if (attacker.cardType.includes(r.type)) d += r.value;
  return Math.max(0, d);
}

/**
 * 1.8.0: damage each attack really dealt to the opponent's Active in this bot's simulations (key = card fullName +
 * attack name; running mean). Attacks whose damage is not printed (copy attacks like N's Zoroark ex's Night Joker,
 * "X for each" attacks, printed 30x / 30+ bases) are worth what they did, not 0 or their base. Set by ProAi.plan().
 */
let learned: Map<string, { sum: number, n: number }> | null = null;

/** 1.8.0: per Pokemon in play, the best printed damage among its owner's other Benched Pokemon (set by evaluate()). */
let copyDamage = new Map<PokemonCardList, number>();

function noteCopySources(p: Player): void {
  const lists = pokemonLists(p);
  for (const l of lists) {
    const me = l.getPokemonCard()!;
    const ns = me.name.startsWith('N\'s ');
    let best = 0;
    for (const b of p.bench) {
      const c = b.getPokemonCard();
      if (!c || b === l || (ns && !c.name.startsWith('N\'s '))) continue;
      for (const a of c.attacks) if (!(a as any).copycatAttack) best = Math.max(best, a.damage || 0);
    }
    copyDamage.set(l, best);
  }
}

/** 1.8.0: an attack's expected damage to the target: printed (with weakness / resistance) or learned, whichever is higher. */
function attackEstimate(attacker: PokemonCard, atk: any, target: PokemonCardList, from?: PokemonCardList): number {
  let printed = attackDamage(attacker, atk.damage || 0, target);
  // 1.8.0: a copy attack (N's Zoroark ex's Night Joker) is worth the best attack it could copy from the bench
  if (atk.copycatAttack && from) printed = Math.max(printed, attackDamage(attacker, copyDamage.get(from) || 0, target));
  if (!learned) return printed;
  const e = learned.get(attacker.fullName + '|' + atk.name);
  return e && e.n > 0 ? Math.max(printed, e.sum / e.n) : printed;
}

/** Best damage this Pokemon can deal to the target with `extra` more energy attachments (-1 = cannot attack). */
function bestDamage(attackerList: PokemonCardList, target: PokemonCardList, extra: number): number {
  const a = attackerList.getPokemonCard();
  if (!a || !target.getPokemonCard()) return -1;
  const units = energyUnits(attackerList);
  let best = -1;
  for (const atk of a.attacks) {
    if (missingFor(atk.cost || [], units) > extra) continue;
    best = Math.max(best, attackEstimate(a, atk, target, attackerList));
  }
  return best;
}

/** Cheapest attack cost still missing on this Pokemon (0 = can attack now). */
function readiness(list: PokemonCardList): number {
  const a = list.getPokemonCard();
  if (!a || a.attacks.length === 0) return 9;
  const units = energyUnits(list);
  let best = 9;
  for (const atk of a.attacks) best = Math.min(best, missingFor(atk.cost || [], units));
  return best;
}

function maxCost(list: PokemonCardList): number {
  const a = list.getPokemonCard();
  if (!a) return 0;
  let m = 0;
  for (const atk of a.attacks) m = Math.max(m, (atk.cost || []).length);
  return m;
}

function pokemonLists(p: Player): PokemonCardList[] {
  const out: PokemonCardList[] = [];
  if (p.active.getPokemonCard()) out.push(p.active);
  for (const b of p.bench) if (b.getPokemonCard()) out.push(b);
  return out;
}

function prizesLeft(p: Player): number {
  return p.prizes.filter(x => x.cards.length > 0).length;
}

/** Cards held for the right moment: value of keeping them in hand. */
const HOLD: { [name: string]: number } = {
  'Boss\'s Orders': 45, 'Unfair Stamp': 50, 'Judge': 25, 'Special Red Card': 35, 'Night Stretcher': 20, 'Super Rod': 18,
  'Prime Catcher': 40, 'Counter Catcher': 30, 'Iono': 20, 'Lysandre': 45, 'Guzma': 45
};
const GUSTS = new Set(['Boss\'s Orders', 'Prime Catcher', 'Counter Catcher', 'Lysandre', 'Guzma', 'Pokémon Catcher']);

// ------------------------------------------------------------------ evaluation

/**
 * Static value of a state for player `me` (higher = better). Used both mid-turn (as "pass now") and after an
 * attack (the opponent's turn has started).
 */
function evaluate(state: State, me: number, w: Weights): number {
  const pl = state.players.find(p => p.id === me);
  const op = state.players.find(p => p.id !== me);
  if (!pl || !op) return 0;
  if (state.phase === GamePhase.FINISHED) {
    const idx = state.players.indexOf(pl);
    if (state.winner === idx) return 1e6;
    if (state.winner === 1 - idx) return -1e6;
    return 0;
  }
  copyDamage = new Map();
  noteCopySources(pl);
  noteCopySources(op);
  const myLeft = prizesLeft(pl), opLeft = prizesLeft(op);
  let s = 1000 * w.prize * (opLeft - myLeft);
  // 1.8.0: lock breaker: in a game this long (both sides passing, e.g. two Academy at Night loops) a prize taken is
  // worth more than the one it gives up, so even trades (Dusknoir's Cursed Blast) move the game toward an end
  if (state.turn > LOCK_TURN) s += 400 * (6 - opLeft);

  // my board
  const mine = pokemonLists(pl);
  if (!pl.active.getPokemonCard()) s -= 3000;
  let benchN = 0;
  for (const l of mine) {
    const c = l.getPokemonCard()!;
    const active = l === pl.active;
    let v = 40 + (c.stage === Stage.STAGE_2 ? 90 : c.stage === Stage.STAGE_1 ? 50 : 0) + (prizeValue(l) > 1 ? 25 : 0);
    v += 0.35 * w.heal * hpLeft(l);
    const n = energyUnits(l).length, useful = Math.max(1, maxCost(l));
    // 1.8.0: lower than before (34 / 28): the build-up term below now pays for energy that makes an attacker
    v += w.energy * ((active ? 26 : 20) * Math.min(n, useful) + 6 * Math.max(0, n - useful));
    v += 15 * (l.tools ? l.tools.length : 0);
    v += w.ready * (active ? 1 : 0.5) * attackerValue(l, op.active);
    if (!active) { benchN++; if (benchN > 4) v *= 0.5; }
    s += w.board * v;
  }
  // 1.8.0: multi-turn build-up: the attacker closest to a big hit is worth more the fewer energy it still misses, so
  // energy goes onto one attacker (then a second one) instead of a spread that powers nobody
  if (op.active.getPokemonCard()) {
    let best = 0, second = 0;
    for (const l of mine) {
      const b = buildValue(l, op.active, l === pl.active);
      if (b > best) { second = best; best = b; } else if (b > second) second = b;
    }
    s += w.ready * BUILD * (best + 0.35 * second);
  }
  const benchCount = pl.bench.filter(b => b.getPokemonCard()).length;
  s += w.bench * 20 * Math.min(3, benchCount);
  if (benchCount === 0) s -= 350; else if (benchCount === 1) s -= 80; // one KO from losing on board

  // opponent board and the damage on it
  for (const l of pokemonLists(op)) {
    const c = l.getPokemonCard()!;
    const active = l === op.active;
    let v = 40 + (c.stage === Stage.STAGE_2 ? 90 : c.stage === Stage.STAGE_1 ? 50 : 0);
    const n = energyUnits(l).length;
    v += 26 * Math.min(n, Math.max(1, maxCost(l)));
    s -= 0.8 * v;
    const frac = Math.min(1, l.damage / maxHp(l));
    s += (active ? w.oppDamage : w.benchDamage) * frac * prizeValue(l) * 320;
  }

  // my KO threat for next turn (active vs their active, gust vs their bench)
  const turnSc = pl.active.specialConditions || [];
  const canAct = !turnSc.includes(SpecialCondition.PARALYZED) && !turnSc.includes(SpecialCondition.ASLEEP);
  if (op.active.getPokemonCard() && pl.active.getPokemonCard()) {
    const d = bestDamage(pl.active, op.active, 1);
    if (d > 0 && canAct) {
      if (d >= hpLeft(op.active)) s += w.ready * 230 * prizeValue(op.active);
      else s += w.ready * 90 * prizeValue(op.active) * d / maxHp(op.active);
    }
    const gust = pl.hand.cards.some(c => GUSTS.has(c.name));
    if (gust) {
      let bestBench = 0;
      for (const b of op.bench) if (b.getPokemonCard()) {
        const d2 = bestDamage(pl.active, b, 1);
        if (d2 >= hpLeft(b)) bestBench = Math.max(bestBench, prizeValue(b));
      }
      s += 110 * bestBench;
    }
  }

  // the opponent's reply: can their active (with one more attachment) KO my active, or a benched liability?
  if (op.active.getPokemonCard() && pl.active.getPokemonCard()) {
    const d = bestDamage(op.active, pl.active, 1);
    const pv = prizeValue(pl.active);
    if (d >= hpLeft(pl.active) && d > 0) {
      s -= w.threat * 420 * pv;
      if (opLeft <= pv) s -= w.threat * 2500; // that KO would end the game
      if (benchCount === 0) s -= 2500; // ... and so would an empty bench
    } else if (d > 0) {
      s -= w.threat * 120 * pv * d / maxHp(pl.active);
    }
    for (const b of pl.bench) {
      if (!b.getPokemonCard()) continue;
      const pvb = prizeValue(b);
      if (pvb < 2) continue;
      const db = bestDamage(op.active, b, 1);
      if (db >= hpLeft(b) && db > 0) s -= w.threat * 90 * pvb;
    }
  }

  // hand, holds and deck
  const h = pl.hand.cards.length;
  s += w.hand * 11 * Math.min(h, 8) + w.hand * 3 * Math.max(0, h - 8);
  let sup = false, en = false;
  for (const c of pl.hand.cards) {
    if (!sup && c instanceof TrainerCard && c.trainerType === TrainerType.SUPPORTER) { sup = true; s += 22; }
    if (!en && c instanceof EnergyCard) { en = true; s += 14; }
    const hv = HOLD[c.name];
    if (hv) s += w.hold * hv;
  }
  s -= w.oppHand * 7 * Math.min(op.hand.cards.length, 10);
  const deck = pl.deck.cards.length;
  // 2.1.0: Pocket: 20-card decks and no deck-out loss, so no deck terms
  if (!pocketState(state)) {
    if (deck < 10) s -= 40 * (10 - deck);
    // 1.8.0: every card drawn is a turn less before decking out: a gentle cost from 20 cards down (draw engines like
    // N's Zoroark ex's Trade decked the bot out in ~1 of 4 losses)
    if (deck < DECK_SOFT) s -= DECK_COST * (DECK_SOFT - deck);
    if (deck === 0) s -= 4000;
    if (op.deck.cards.length === 0) s += 2000;
  }

  // special conditions
  const sc = (l: PokemonCardList) => {
    let v = 0;
    for (const c of l.specialConditions || []) {
      if (c === SpecialCondition.ASLEEP || c === SpecialCondition.PARALYZED) v += 60;
      else v += 25;
    }
    return v;
  };
  s -= sc(pl.active);
  s += 0.6 * sc(op.active);
  return s;
}

/** 1.8.0: simulate the end of turn for lines that stop without attacking (see search()). */
const PASS_SIM = true;

/** 1.8.0: build-up weight and its decay by energy still missing (index = units missing). */
const BUILD = 2;
/** 1.8.0: turn after which evaluate() favours any prize taken (normal games end by turn ~20-40). */
const LOCK_TURN = 80;
/** 1.8.0: soft deck-out cost (see evaluate). */
const DECK_SOFT = 20, DECK_COST = 5;
const BUILD_DECAY = [1, 0.55, 0.3, 0.15];

/** 1.8.0: the best hit this Pokemon could make on the target, discounted by the energy it still misses for it. */
function buildValue(l: PokemonCardList, target: PokemonCardList, active: boolean): number {
  const a = l.getPokemonCard();
  if (!a) return 0;
  const units = energyUnits(l);
  const hpT = hpLeft(target), pv = prizeValue(target);
  let best = 0;
  for (const atk of a.attacks) {
    const miss = missingFor(atk.cost || [], units);
    if (miss >= BUILD_DECAY.length) continue;
    const est = attackEstimate(a, atk, target, l);
    const d = est > 0 ? est : 30;
    const v = (30 + 0.5 * Math.min(d, hpT) + (d >= hpT ? 50 * pv : 0)) * BUILD_DECAY[miss];
    if (v > best) best = v;
  }
  return active ? best : 0.85 * best;
}

/**
 * 1.8.0: how good an attacker this Pokemon is right now: the damage it can deal to their Active (attacks without a
 * printed damage count as 30), a KO bonus, and a third of that when one more attachment would make it ready.
 */
function attackerValue(l: PokemonCardList, target: PokemonCardList): number {
  const a = l.getPokemonCard();
  if (!a || !target.getPokemonCard()) return 0;
  const units = energyUnits(l);
  const hpT = hpLeft(target);
  let now = -1, next = -1;
  for (const atk of a.attacks) {
    const miss = missingFor(atk.cost || [], units);
    if (miss > 1) continue;
    const est = attackEstimate(a, atk, target, l);
    const d = Math.max(est > 0 ? est : 30, 0);
    if (miss === 0) now = Math.max(now, d); else next = Math.max(next, d);
  }
  const val = (d: number) => 40 + 0.7 * Math.min(d, hpT) + (d >= hpT ? 60 : 0);
  if (now >= 0) return val(now);
  return next >= 0 ? 0.35 * val(next) : 0;
}

// ------------------------------------------------------------------ prompt resolvers

/**
 * 1.8.0: picks targets for single-choice Pokemon prompts the default resolver gets wrong: gusts / damage on the
 * opponent's side (the one we can KO for the most prizes) and our new Active (the best ready attacker).
 */
class ProChoosePokemonResolver implements Resolver {
  resolvePrompt(state: State, player: Player, prompt: Prompt<any>): Action | undefined {
    if (!(prompt instanceof ChoosePokemonPrompt)) return undefined;
    if (prompt.options.max !== 1 || prompt.options.min > 1) return undefined;
    const opp = state.players.find(p => p !== player);
    if (!opp) return undefined;
    const blocked: PokemonCardList[] = [];
    for (const b of prompt.options.blocked || []) {
      try { blocked.push(StateUtils.getTarget(state, player, b)); } catch (e) { /* ignore */ }
    }
    const ok = (l: PokemonCardList) => !!l.getPokemonCard() && !blocked.includes(l);
    if (prompt.playerType === PlayerType.TOP_PLAYER && prompt.slots.length >= 1) {
      // opponent's side: gust / counters. Heal, move-damage-off or similar messages are left to the default.
      const harmful = [GameMessage.CHOOSE_POKEMON_TO_SWITCH, GameMessage.CHOOSE_POKEMON_TO_DAMAGE];
      if (!harmful.includes(prompt.message as any)) return undefined;
      const cands: PokemonCardList[] = [];
      if (prompt.slots.includes(SlotType.BENCH)) opp.bench.forEach(b => { if (ok(b)) cands.push(b); });
      if (prompt.slots.includes(SlotType.ACTIVE) && ok(opp.active)) cands.push(opp.active);
      if (cands.length === 0) return undefined;
      let best = cands[0], bestScore = -Infinity;
      for (const c of cands) {
        const d = bestDamage(player.active, c, 0);
        const pv = prizeValue(c);
        let sc = 0;
        if (d > 0 && d >= hpLeft(c)) sc = 10000 + pv * 1000 - hpLeft(c);
        else {
          // no KO: a stranded, slow-to-retreat target without energy, or the most damaged multi-prizer
          sc = pv * 120 + Math.max(0, d) / Math.max(1, hpLeft(c)) * 300 - energyUnits(c).length * 40
            + (c.getPokemonCard()!.retreat.length * 30);
          if (prompt.message === GameMessage.CHOOSE_POKEMON_TO_DAMAGE) sc = pv * 200 - hpLeft(c);
        }
        if (sc > bestScore) { bestScore = sc; best = c; }
      }
      return new ResolvePromptAction(prompt.id, [best]);
    }
    if (prompt.playerType === PlayerType.BOTTOM_PLAYER && prompt.slots.length === 1 && prompt.slots[0] === SlotType.BENCH
        && (prompt.message === GameMessage.CHOOSE_NEW_ACTIVE_POKEMON || prompt.message === GameMessage.CHOOSE_POKEMON_TO_SWITCH)) {
      const cands = player.bench.filter(b => ok(b));
      if (cands.length === 0) return undefined;
      let best = cands[0], bestScore = -Infinity;
      for (const c of cands) {
        let sc = 0;
        const d = opp.active.getPokemonCard() ? bestDamage(c, opp.active, 0) : -1;
        if (d >= 0) sc += 300 + d;
        if (d > 0 && d >= hpLeft(opp.active)) sc += 2000 * prizeValue(opp.active);
        const dn = opp.active.getPokemonCard() ? bestDamage(c, opp.active, 1) : -1;
        if (d < 0 && dn > 0) sc += 120 + dn / 2;
        const threat = opp.active.getPokemonCard() ? bestDamage(opp.active, c, 1) : 0;
        if (threat >= hpLeft(c)) sc -= 250 * prizeValue(c);
        sc += hpLeft(c) * 0.5;
        if (d < 0 && dn <= 0) sc -= c.getPokemonCard()!.retreat.length * 20 + (prizeValue(c) - 1) * 150; // a pivot: cheap retreat, few prizes
        if (sc > bestScore) { bestScore = sc; best = c; }
      }
      return new ResolvePromptAction(prompt.id, [best]);
    }
    return undefined;
  }
}

/**
 * 1.8.0: the bot's own yes/no prompts ("you may ..."). twinleaf's resolver always answers no, so Festival Lead never
 * attacked twice, optional draws and switches were never taken, and the search never valued the lines that open
 * them (Festival Grounds stayed in hand). Both answers are simulated from the prompt and the better end state wins
 * (no on a tie, the old answer). The nested simulations answer with the plain resolvers, so this never recurses.
 * The opponent's prompts keep twinleaf's answer (that is what SimpleTacticsAi does).
 */
/** 1.8.0: the running plan's deadline (0 = not planning), read by ProConfirmResolver. */
let planDeadline = 0;

class ProConfirmResolver implements Resolver {
  constructor(private me: number, private rand: () => number, private base: Resolver[], private weights: () => Weights) {}

  resolvePrompt(state: State, player: Player, prompt: Prompt<any>): Action | undefined {
    if (!(prompt instanceof ConfirmPrompt) || player.id !== this.me || prompt.playerId !== this.me) return undefined;
    if (state.phase !== GamePhase.PLAYER_TURN) return undefined;
    // inside a search past its time box: twinleaf's answer (no) instead of two more simulations
    if (planDeadline > 0 && Date.now() > planDeadline) return undefined;
    let best = false, bestValue = -Infinity;
    for (const answer of [false, true]) {
      try {
        const sim = new Sim(state, this.rand, true, this.base);
        if (!sim.run(new ResolvePromptAction(prompt.id, answer))) continue;
        const v = evaluate(sim.store.state, this.me, this.weights());
        if (v > bestValue) { bestValue = v; best = answer; }
      } catch (e) { /* that answer broke: skip it */ }
    }
    return new ResolvePromptAction(prompt.id, best);
  }
}

/**
 * 1.8.0: what to take from a deck / discard search: Basics first while the board is thin, then evolutions for what is
 * in play, a Supporter when the hand has none, Energy when an attacker still misses some. Hand prompts (discard
 * costs) and choices among the opponent's cards stay with the default resolver.
 */
class ProChooseCardsResolver implements Resolver {
  resolvePrompt(state: State, player: Player, prompt: Prompt<any>): Action | undefined {
    if (!(prompt instanceof ChooseCardsPrompt) || prompt.playerId !== player.id) return undefined;
    if (prompt.message === GameMessage.CHOOSE_STARTING_POKEMONS) return undefined; // setup: twinleaf's default
    const opp = state.players.find(p => p !== player);
    const cards = prompt.cards.cards;
    if (cards.length === 0 || prompt.options.max <= 0) return undefined;
    if (cards.every(c => player.hand.cards.includes(c))) return undefined;
    if (opp && cards.some(c => opp.hand.cards.includes(c) || opp.deck.cards.includes(c) || opp.discard.cards.includes(c))) return undefined;
    const lists = pokemonLists(player);
    const inPlay = new Set(lists.filter(l => l.pokemonPlayedTurn < state.turn).map(l => l.getPokemonCard()!.name));
    const allPlay = new Set(lists.map(l => l.getPokemonCard()!.name));
    const handNames = new Set(player.hand.cards.map(c => c.name));
    const handSup = player.hand.cards.some(c => c instanceof TrainerCard && c.trainerType === TrainerType.SUPPORTER);
    const handEnergy = player.hand.cards.some(c => c instanceof EnergyCard);
    const needEnergy = lists.some(l => readiness(l) > 0);
    const freeBench = player.bench.filter(b => b.cards.length === 0).length;
    const want = (c: Card): number => {
      if (c instanceof PokemonCard) {
        if (c.stage === Stage.BASIC) {
          if (freeBench === 0) return 5;
          return 60 + (lists.length <= 1 ? 500 : lists.length <= 2 ? 120 : lists.length <= 3 ? 40 : 0)
            + (allPlay.has(c.name) || handNames.has(c.name) ? -15 : 0);
        }
        if (inPlay.has(c.evolvesFrom)) return 220 + (c.stage === Stage.STAGE_2 ? 30 : 0) + (handNames.has(c.name) ? -120 : 0);
        if (allPlay.has(c.evolvesFrom) || handNames.has(c.evolvesFrom)) return 90;
        return 25;
      }
      if (c instanceof TrainerCard) {
        if (c.trainerType === TrainerType.SUPPORTER) return handSup ? 45 : 160;
        if (c.trainerType === TrainerType.ITEM) return 55;
        if (c.trainerType === TrainerType.TOOL) return 40;
        return 30;
      }
      if (c instanceof EnergyCard) return needEnergy ? (handEnergy ? 70 : 130) : 25;
      return 10;
    };
    const blocked = prompt.options.blocked || [];
    const order = cards.filter((c, i) => !blocked.includes(i)).map(c => ({ c, v: want(c) })).sort((a, b) => b.v - a.v);
    const result: Card[] = [];
    const min = prompt.options.min;
    prompt.options.min = 0;
    try {
      for (const o of order) {
        if (result.length >= prompt.options.max) break;
        if (prompt.validate([...result, o.c])) result.push(o.c);
      }
    } finally {
      prompt.options.min = min;
    }
    if (result.length < min) return undefined; // let the default resolver handle odd constraints
    return new ResolvePromptAction(prompt.id, result);
  }
}

// ------------------------------------------------------------------ candidate actions

interface Cand { action: Action; phase: number; terminal: boolean; key: string; }

const DRAW_SUPPORTERS = /Research|Lillie|Iono|Judge|Cynthia|Marnie|Hop|Professor|Dawn|Hilda|Crispin|Arven|Irida|Colress|N$|Sada|Turo|Rosa|Cyrano|Kieran|Brock|Petrel|Gwynn|Ciphermaniac/;

function candidates(state: State, pl: Player, playable: Set<number> | null): Cand[] {
  const out: Cand[] = [];
  const me = pl.id;
  const turn = state.turn;
  const seen = new Set<string>();
  const add = (action: Action, phase: number, key: string, terminal = false) => {
    if (seen.has(key)) return;
    seen.add(key);
    out.push({ action, phase, terminal, key });
  };
  const ownTarget = (l: PokemonCardList): CardTarget | null => {
    if (l === pl.active) return { player: PlayerType.BOTTOM_PLAYER, slot: SlotType.ACTIVE, index: 0 };
    const i = pl.bench.indexOf(l);
    return i >= 0 ? { player: PlayerType.BOTTOM_PLAYER, slot: SlotType.BENCH, index: i } : null;
  };
  const lists = pokemonLists(pl);
  const emptyBench = pl.bench.findIndex(b => b.cards.length === 0);
  const deckLow = pl.deck.cards.length < 8;
  pl.hand.cards.forEach((c, i) => {
    const can = !playable || playable.has(c.id);
    if (c instanceof PokemonCard) {
      for (const pw of c.powers || []) {
        if (pw.useFromHand) add(new UseAbilityAction(me, pw.name, { player: PlayerType.BOTTOM_PLAYER, slot: SlotType.HAND, index: i }), 2, 'ha:' + c.fullName + pw.name);
      }
      if (!can) return;
      if (c.stage === Stage.BASIC) {
        if (emptyBench >= 0) add(new PlayCardAction(me, i, { player: PlayerType.BOTTOM_PLAYER, slot: SlotType.BENCH, index: emptyBench }), 3, 'b:' + c.fullName);
      } else {
        for (const l of lists) {
          const top = l.getPokemonCard()!;
          if (top.name !== c.evolvesFrom && !(c.evolvesFromBase || []).includes(top.name)) continue;
          if (l.pokemonPlayedTurn >= turn) continue;
          const t = ownTarget(l);
          if (t) add(new PlayCardAction(me, i, t), 3, 'e:' + c.fullName + ':' + t.slot + t.index);
        }
      }
    } else if (c instanceof EnergyCard) {
      if (!can) return;
      if (pl.energyPlayedTurn === turn && !((pl as any).unlimitedEnergyAttachTurnsRemaining > 0)) return;
      for (const l of lists) {
        const t = ownTarget(l);
        if (t) add(new PlayCardAction(me, i, t), 5, 'n:' + c.fullName + ':' + t.slot + t.index);
      }
    } else if (c instanceof TrainerCard) {
      if (!can) return;
      if (c.trainerType === TrainerType.TOOL) {
        for (const l of lists) {
          if (l.tools && l.tools.length > 0) continue;
          const t = ownTarget(l);
          if (t) add(new PlayCardAction(me, i, t), 6, 't:' + c.fullName + ':' + t.slot + t.index);
        }
        return;
      }
      const board = { player: PlayerType.ANY, slot: SlotType.BOARD, index: 0 };
      if (c.trainerType === TrainerType.SUPPORTER) {
        if (pl.supporter.cards.length > 0) return;
        add(new PlayCardAction(me, i, board), DRAW_SUPPORTERS.test(c.name) ? 0 : 7, 's:' + c.fullName);
      } else if (c.trainerType === TrainerType.STADIUM) {
        const cur = StateUtils.getStadiumCard(state);
        if (cur && cur.name === c.name) return;
        add(new PlayCardAction(me, i, board), 6, 'st:' + c.fullName);
      } else {
        if (deckLow && /Ball|Poffin|Pad|Gear|Transceiver|Vessel|Scouting/.test(c.name)) return; // no deck thinning under 8
        add(new PlayCardAction(me, i, board), 1, 'i:' + c.fullName);
      }
    }
  });
  // 2.1.0: Pocket: this turn's Energy Zone Energy onto any of my Pokemon
  if (pl.zoneEnergy !== CardType.NONE && pocketState(state) && (pl.energyPlayedTurn !== turn || (pl as any).usedDragonsWish === true)) {
    for (const l of lists) {
      const t = ownTarget(l);
      if (t) add(new AttachZoneEnergyAction(me, t), 5, 'z:' + t.slot + t.index);
    }
  }
  // abilities in play and from the discard
  pl.forEachPokemon(PlayerType.BOTTOM_PLAYER, (list, card, target) => {
    for (const pw of card.powers || []) {
      if (pw.useWhenInPlay) add(new UseAbilityAction(me, pw.name, target), 4, 'a:' + card.fullName + pw.name + ':' + target.slot + target.index);
    }
  });
  pl.discard.cards.forEach((c, i) => {
    if (!(c instanceof PokemonCard)) return;
    for (const pw of c.powers || []) {
      if (pw.useFromDiscard) add(new UseAbilityAction(me, pw.name, { player: PlayerType.BOTTOM_PLAYER, slot: SlotType.DISCARD, index: i }), 4, 'da:' + c.fullName + pw.name);
    }
  });
  if (StateUtils.getStadiumCard(state) && pl.stadiumUsedTurn !== turn) add(new UseStadiumAction(me), 6, 'us');
  if (pl.retreatedTurn !== turn && pl.active.getPokemonCard()) {
    pl.bench.forEach((b, i) => { if (b.getPokemonCard()) add(new RetreatAction(me, i), 8, 'r:' + i); });
  }
  const top = pl.active.getPokemonCard();
  if (top) {
    const sc = pl.active.specialConditions || [];
    if (!sc.includes(SpecialCondition.PARALYZED) && !sc.includes(SpecialCondition.ASLEEP)) {
      for (const atk of top.attacks) {
        if (missingFor(atk.cost || [], energyUnits(pl.active)) > 0 && !(pl as any).ignoreAttackCostCardTypes) continue;
        add(new AttackAction(me, atk.name), 9, 'x:' + atk.name, true);
      }
    }
  }
  out.sort((a, b) => a.phase - b.phase);
  return out;
}

/** Cheap duplicate detector for states reached by different action orders. */
function signature(state: State, me: number): string {
  const parts: string[] = [];
  for (const p of state.players) {
    const lists = [p.active, ...p.bench];
    for (const l of lists) {
      const c = l.getPokemonCard();
      if (!c) { parts.push('-'); continue; }
      parts.push(c.fullName + '/' + l.damage + '/' + l.cards.length + '/' + (l.tools ? l.tools.length : 0) + '/' + (l.specialConditions || []).join(''));
    }
    if (p.id === me) parts.push(p.hand.cards.map(c => c.fullName).sort().join(','));
    parts.push('h' + p.hand.cards.length + 'd' + p.deck.cards.length + 'x' + p.discard.cards.length + 'p' + prizesLeft(p)
      + 's' + p.supporter.cards.length + 'e' + p.energyPlayedTurn + 'r' + p.retreatedTurn + 'st' + p.stadium.cards.length);
  }
  parts.push('t' + state.turn + 'a' + state.activePlayer + 'w' + state.winner);
  return parts.join('|');
}

// ------------------------------------------------------------------ the bot

interface Node { state: State; first: Action | null; depth: number; score: number; }

export class ProAi {
  private fallback: SimpleTacticsAi;
  private resolvers: Resolver[];
  private w: Weights;
  private rand: () => number;
  private turnKey = -1;
  private turnActions = 0;
  private repeats: { [k: string]: number } = {};
  private level: number;
  private learned = new Map<string, { sum: number, n: number }>();

  constructor(private client: { id: number, name: string }, botOptions: any, deck: string[] | null, private opts: ProAiOptions) {
    this.level = Math.max(2, Math.min(4, opts.level | 0));
    this.fallback = new SimpleTacticsAi(client as any, botOptions, deck);
    const defaults = allPromptResolvers.map(r => new r(botOptions));
    const base: Resolver[] = [new ProChoosePokemonResolver(), new ProChooseCardsResolver(), ...defaults];
    // 1.8.0: the bot's own yes/no prompts are decided by a two-way lookahead (nested simulations use `base`)
    this.resolvers = [new ProConfirmResolver(client.id, () => this.rand(), base, () => this.w), ...base];
    this.w = weightsFor(this.level >= 4 ? opts.script : 'generic');
    this.rand = rng(opts.seed === undefined ? (Date.now() & 0x7fffffff) : opts.seed);
  }

  public resolvePrompt(player: Player, state: State, prompt: Prompt<any>): Action {
    for (const r of this.resolvers) {
      let a: Action | undefined;
      try { a = r.resolvePrompt(state, player, prompt); } catch (e) { a = undefined; }
      if (a) return a;
    }
    return this.fallback.resolvePrompt(player, state, prompt);
  }

  public decodeNextAction(state: State): Action | undefined {
    const player = state.players.find(p => p.id === this.client.id);
    if (!player) return undefined;
    const mine = state.prompts.find(p => p.playerId === player.id && p.result === undefined);
    if (mine) {
      // the setup / invite prompts go to twinleaf's resolver (deck, mulligans)
      if (state.phase !== GamePhase.PLAYER_TURN && !(mine instanceof ChoosePokemonPrompt)) return this.fallback.decodeNextAction(state);
      return this.resolvePrompt(player, state, mine);
    }
    if (state.prompts.some(p => p.result === undefined)) return undefined;
    const active = state.players[state.activePlayer];
    if (state.phase !== GamePhase.PLAYER_TURN || !active || active.id !== player.id) return undefined;
    const t0 = Date.now();
    let action: Action | undefined;
    // 1.8.0: debug-only isolation check (gauntlet --check): the real state's Card fields must not change while planning
    const check = (globalThis as any).PTCG_AI_CHECK;
    const before = check ? cardFingerprint(state) : '';
    const restore = guardCards(state);
    try {
      action = this.plan(state, player);
    } catch (e) {
      action = undefined;
    } finally {
      planDeadline = 0;
      restore();
    }
    if (check) {
      const after = cardFingerprint(state);
      if (after !== before) check(before, after);
    }
    if (!action) {
      aiStats.fallbacks++;
      try { action = this.fallback.decodeNextAction(state); } catch (e) { action = new PassTurnAction(player.id); }
    }
    const ms = Date.now() - t0;
    aiStats.steps++;
    aiStats.ms += ms;
    aiStats.maxMs = Math.max(aiStats.maxMs, ms);
    return action;
  }

  /** Determinized root: our own deck and prizes and the opponent's hidden cards are reshuffled. */
  private determinize(state: State, me: number): State {
    const s = cloneState(state);
    for (const p of s.players) {
      // 2.1.0: Pocket point slots hold point markers, never real cards
      const prizes = pocketState(s) ? [] : p.prizes.filter(pr => pr.cards.length > 0);
      const pool: Card[] = [...p.deck.cards];
      prizes.forEach(pr => pool.push(...pr.cards));
      if (p.id !== me) pool.push(...p.hand.cards);
      shuffleInPlace(pool, this.rand);
      let k = 0;
      if (p.id !== me) { const n = p.hand.cards.length; p.hand.cards = pool.slice(k, k + n); k += n; }
      for (const pr of prizes) { const n = pr.cards.length; pr.cards = pool.slice(k, k + n); k += n; }
      p.deck.cards = pool.slice(k);
    }
    return s;
  }

  private plan(state: State, pl: Player): Action | undefined {
    const me = pl.id;
    if (this.turnKey !== state.turn) { this.turnKey = state.turn; this.turnActions = 0; this.repeats = {}; }
    this.turnActions++;
    const budget = this.opts.sims || SIMS[this.level];
    const deadline = Date.now() + Math.min(this.opts.ms || 250, TIME[this.level]);
    const w = pocketState(state) ? this.pocketWeights() : this.w;
    learned = this.learned;
    // 2.7.1: a slow engine gets more time (see MIN_SIMS); an explicit ms option (tests) is still respected
    const minSims = this.opts.ms ? 0 : Math.min(MIN_SIMS[this.level], budget);
    const hard = this.opts.ms ? deadline : Math.max(deadline, Date.now() + SLOW_MS);
    planDeadline = hard;

    // a runaway turn (an ability that never fails, a loop): attack if possible, else pass
    if (this.turnActions > 40) {
      const root = candidates(state, pl, null).filter(c => c.terminal);
      return root.length ? root[0].action : new PassTurnAction(me);
    }

    const samples = Math.max(1, SAMPLES[this.level]);
    const totals = new Map<string, { action: Action, sum: number, n: number }>();
    let sims = 0;
    for (let k = 0; k < samples; k++) {
      // each sample gets an equal share of what is left of the budget and the time box
      const left = samples - k;
      const subBudget = Math.floor((budget - sims) / left);
      const subDeadline = Date.now() + Math.max(10, (deadline - Date.now()) / left);
      const r = this.search(state, me, subBudget, subDeadline, Math.ceil(minSims / samples), hard);
      sims += r.sims;
      for (const [key, e] of r.values) {
        const t = totals.get(key);
        if (t) { t.sum += e.value; t.n++; } else if (k === 0) totals.set(key, { action: e.action, sum: e.value, n: 1 });
      }
    }
    let bestAction: Action = new PassTurnAction(me);
    let bestValue = -Infinity;
    for (const t of totals.values()) {
      if (t.n < samples && samples > 1 && !(t.action instanceof PassTurnAction)) {
        // a line one sample never reached: count it at its mean, slightly discounted
        const v = t.sum / t.n - 15;
        if (v > bestValue) { bestValue = v; bestAction = t.action; }
        continue;
      }
      const v = t.sum / t.n;
      if (v > bestValue) { bestValue = v; bestAction = t.action; }
    }
    // 2.7.1: never end the turn without attacking when an attack deals damage and is not clearly worse than passing
    if (bestAction instanceof PassTurnAction) {
      let atkValue = -Infinity, atk: Action | null = null;
      for (const t of totals.values()) {
        if (!(t.action instanceof AttackAction) || t.sum / t.n <= atkValue || !this.dealsDamage(pl, t.action.name)) continue;
        atkValue = t.sum / t.n;
        atk = t.action;
      }
      if (atk && atkValue > bestValue - PASS_MARGIN) { bestAction = atk; bestValue = atkValue; }
    }
    aiStats.sims += sims;
    const dbg = (globalThis as any).PTCG_AI_DEBUG;
    if (dbg) {
      const alts = Array.from(totals.values()).map(t => ({ d: this.describe(t.action, pl), v: t.sum / t.n })).sort((x, y) => y.v - x.v)
        .slice(0, 4).map(x => x.d + '=' + Math.round(x.v)).join('; ');
      dbg('T' + state.turn + ' ' + this.describe(bestAction, pl) + ' v=' + Math.round(bestValue) + ' now=' + Math.round(evaluate(state, me, w)) + ' sims=' + sims + ' [' + alts + ']');
    }
    const key = this.keyOf(bestAction);
    if (key) this.repeats[key] = (this.repeats[key] || 0) + 1;
    return bestAction;
  }

  /** One determinized beam search; returns the best value reached by each first action. */
  private search(state: State, me: number, budget: number, deadline: number, minSims: number, hard: number): { values: Map<string, { action: Action, value: number }>, sims: number } {
    const pl = state.players.find(p => p.id === me)!;
    const w = pocketState(state) ? this.pocketWeights() : this.w; // 2.1.0
    let sims = 0;
    const late = () => { const t = Date.now(); return t > hard || (t > deadline && sims >= minSims); }; // 2.7.1
    const values = new Map<string, { action: Action, value: number }>();
    const note = (a: Action, v: number) => {
      const k = this.rootKey(a);
      const e = values.get(k);
      if (!e) values.set(k, { action: a, value: v }); else if (v > e.value) e.value = v;
    };
    const root: Node = { state: this.determinize(state, me), first: null, depth: 0, score: 0 };
    const pass = new PassTurnAction(me);
    // 1.8.0: "pass" is simulated too: end-of-turn effects (Ignition Energy and other energy discarded at the end of the
    // turn, Pokemon Checkup damage, the opponent's draw) used to be invisible to every line that did not attack
    const passValue = (from: State): number => {
      if (sims < budget && !late()) {
        const ps = new Sim(from, this.rand, true, this.resolvers);
        sims++;
        if (ps.run(pass)) return evaluate(ps.store.state, me, w);
      }
      return evaluate(from, me, w) + 6; // +6: the opponent's draw an end-of-turn sim would count
    };
    note(pass, passValue(root.state));
    let frontier: Node[] = [root];
    const seen = new Set<string>();
    let out = false;

    const width = WIDTH[this.level], maxDepth = DEPTH[this.level];
    for (let depth = 0; depth < maxDepth && frontier.length > 0 && !out; depth++) {
      const next: Node[] = [];
      for (const node of frontier) {
        if (out) break;
        const npl = node.state.players.find(p => p.id === me)!;
        let playable: Set<number> | null = null;
        if (depth > 0) {
          playable = new Sim(node.state, this.rand, true, this.resolvers).playable(me);
        } else {
          const ids = npl.playableCardIds || [];
          playable = ids.length > 0 ? new Set(ids) : null;
        }
        let cands = candidates(node.state, npl, playable);
        // 2.7.1: attacking right now is always looked at first, whatever happens to the rest of the time box
        if (depth === 0) cands = cands.filter(c => c.terminal).concat(cands.filter(c => !c.terminal));
        for (const cand of cands) {
          const slow = late();
          if (sims >= budget || (slow && !(depth === 0 && cand.terminal))) { out = true; if (slow) aiStats.timeouts++; break; }
          if (depth === 0 && (this.repeats[this.keyOf(cand.action)] || 0) >= 3) continue;
          const first = node.first || cand.action;
          const sim = new Sim(node.state, this.rand, true, this.resolvers);
          sims++;
          if (!sim.run(cand.action)) continue;
          const after = sim.store.state;
          const ended = cand.terminal || after.phase !== GamePhase.PLAYER_TURN || after.players[after.activePlayer].id !== me;
          let value: number;
          if (ended) {
            if (cand.action instanceof AttackAction) this.learn(node.state, after, me, cand.action.name);
            value = evaluate(after, me, w);
            if (sim.sawFlip && sims < budget) {
              // expected value of a coin-flip attack: average with the tails-first run
              const sim2 = new Sim(node.state, this.rand, false, this.resolvers);
              sims++;
              if (sim2.run(cand.action)) value = (value + evaluate(sim2.store.state, me, w)) / 2;
            }
          } else {
            // the line ends with "pass" or with the best attack from there: simulate that attack now
            const sig = signature(after, me);
            if (seen.has(sig)) continue;
            seen.add(sig);
            value = PASS_SIM ? passValue(after) : evaluate(after, me, w) + 6;
            for (const atk of candidates(after, after.players.find(p => p.id === me)!, new Set<number>()).filter(c => c.terminal)) {
              if (sims >= budget || late()) break;
              const a1 = new Sim(after, this.rand, true, this.resolvers);
              sims++;
              if (!a1.run(atk.action)) continue;
              this.learn(after, a1.store.state, me, (atk.action as AttackAction).name);
              let av = evaluate(a1.store.state, me, w);
              if (a1.sawFlip && sims < budget) {
                const a2 = new Sim(after, this.rand, false, this.resolvers);
                sims++;
                if (a2.run(atk.action)) av = (av + evaluate(a2.store.state, me, w)) / 2;
              }
              if (av > value) value = av;
            }
          }
          value -= 2 * (depth + 1); // shorter lines first on ties
          note(first, value);
          if (depth === 0 && (globalThis as any).PTCG_AI_DEBUG_ROOT) (globalThis as any).PTCG_AI_DEBUG_ROOT('    ' + this.describe(cand.action, pl) + ' = ' + Math.round(value));
          if (ended) continue;
          next.push({ state: after, first, depth: depth + 1, score: value });
        }
      }
      next.sort((a, b) => b.score - a.score);
      frontier = next.slice(0, width);
    }
    return { values, sims };
  }

  /**
   * 1.8.0: records the damage an attack did to the opponent's Active in a simulation (a KO counts its HP left). The
   * mean is capped at 30 samples so a matchup change (a new Active, a damage modifier) still moves it.
   */
  private learn(pre: State, post: State, me: number, atkName: string): void {
    const pp = pre.players.find(p => p.id === me), po = pre.players.find(p => p.id !== me);
    const qo = post.players.find(p => p.id !== me);
    if (!pp || !po || !qo) return;
    const a = pp.active.getPokemonCard(), t = po.active.getPokemonCard();
    if (!a || !t) return;
    const before = hpLeft(po.active);
    let now = 0;
    for (const l of pokemonLists(qo)) {
      const c = l.getPokemonCard();
      if (c && c.id === t.id) { now = hpLeft(l); break; }
    }
    const dealt = Math.max(0, before - now);
    const key = a.fullName + '|' + atkName;
    const e = this.learned.get(key);
    if (!e) this.learned.set(key, { sum: dealt, n: 1 });
    else {
      if (e.n >= 30) { e.sum -= e.sum / e.n; e.n--; }
      e.sum += dealt; e.n++;
    }
  }

  /** 2.7.1: does this attack of the Active do damage (printed, or seen in the simulations)? */
  private dealsDamage(pl: Player, name: string): boolean {
    const a = pl.active.getPokemonCard();
    if (!a) return false;
    const e = this.learned.get(a.fullName + '|' + name);
    if (e) return e.sum > 0;
    return a.attacks.some(x => x.name === name && (x.damage || 0) > 0);
  }

  /** 2.1.0: the script weights times POCKET_WEIGHTS. */
  private pocketWeights(): Weights {
    const w: any = Object.assign({}, this.w);
    for (const k of Object.keys(POCKET_WEIGHTS)) w[k] = w[k] * ((POCKET_WEIGHTS as any)[k] as number);
    return w as Weights;
  }

  /** Same first action across samples (our own hand is not reshuffled, so hand indexes match). */
  private rootKey(a: Action): string {
    if (a instanceof PlayCardAction) return 'p' + a.handIndex + ':' + a.target.player + a.target.slot + a.target.index;
    if (a instanceof AttackAction) return 'k' + a.name;
    if (a instanceof UseAbilityAction) return 'a' + a.name + ':' + a.target.player + a.target.slot + a.target.index;
    if (a instanceof RetreatAction) return 'r' + a.benchIndex;
    if (a instanceof UseStadiumAction) return 's';
    if (a instanceof PassTurnAction) return 'x';
    if (a instanceof AttachZoneEnergyAction) return 'z' + a.target.slot + a.target.index; // 2.1.0
    return a.constructor.name + JSON.stringify(a);
  }

  private describe(a: Action, pl: Player): string {
    if (a instanceof PlayCardAction) return 'play ' + (pl.hand.cards[a.handIndex] ? pl.hand.cards[a.handIndex].fullName : '?') + ' -> ' + a.target.slot + ':' + a.target.index;
    if (a instanceof AttackAction) return 'attack ' + a.name;
    if (a instanceof UseAbilityAction) return 'ability ' + a.name;
    if (a instanceof RetreatAction) return 'retreat ' + a.benchIndex;
    if (a instanceof AttachZoneEnergyAction) return 'zone energy -> ' + a.target.slot + ':' + a.target.index; // 2.1.0
    return a.constructor.name;
  }

  private keyOf(a: Action): string {
    if (a instanceof UseAbilityAction) return 'a:' + a.name + ':' + a.target.slot + a.target.index;
    if (a instanceof RetreatAction) return 'r:' + a.benchIndex;
    if (a instanceof UseStadiumAction) return 'us';
    return ''; // cards leave the hand: they cannot loop
  }
}
