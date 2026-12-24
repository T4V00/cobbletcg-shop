/*
 * Bridge between the twinleaf.gg Pokémon TCG engine (MIT, based on keeshii's ryuu-play, MIT) and MasterBall Traders Co..
 * Compiled with esbuild into a single file and run inside Minecraft with GraalJS. Every function
 * takes and returns text (JSON) so interop with Java is trivial.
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
import { SuperType, Stage, CardType, EnergyType, TrainerType } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/card-types';
import { CardManager } from '../../vendor/twinleafgg/ptcg-server/src/game/cards/card-manager';
import { Arbiter } from '../../vendor/twinleafgg/ptcg-server/src/game/core/arbiter';
import { AddPlayerAction } from '../../vendor/twinleafgg/ptcg-server/src/game/store/actions/add-player-action';
import { ResolvePromptAction } from '../../vendor/twinleafgg/ptcg-server/src/game/store/actions/resolve-prompt-action';
import { ConcedeAction } from '../../vendor/twinleafgg/ptcg-server/src/game/store/actions/concede-action';
import { PlayCardAction, PlayerType, SlotType, CardTarget } from '../../vendor/twinleafgg/ptcg-server/src/game/store/actions/play-card-action';
import { AttackAction, PassTurnAction, RetreatAction, UseAbilityAction, UseStadiumAction } from '../../vendor/twinleafgg/ptcg-server/src/game/store/actions/game-actions';
import { Action } from '../../vendor/twinleafgg/ptcg-server/src/game/store/actions/action';
import { Prompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/prompt';
import { ChooseCardsPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/choose-cards-prompt';
import { ChoosePokemonPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/choose-pokemon-prompt';
import { ChoosePrizePrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/choose-prize-prompt';
import { ConfirmPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/confirm-prompt';
import { SelectPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/select-prompt';
import { SelectOptionPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/select-option-prompt';
import { AlertPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/alert-prompt';
import { ShowCardsPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/show-cards-prompt';
import { ConfirmCardsPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/confirm-cards-prompt';
import { ShowMulliganPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/show-mulligan-prompt';
import { WaitPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/wait-prompt';
import { AttachEnergyPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/attach-energy-prompt';
import { ChooseEnergyPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/choose-energy-prompt';
import { DiscardEnergyPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/discard-energy-prompt';
import { MoveEnergyPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/move-energy-prompt';
import { MoveDamagePrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/move-damage-prompt';
import { PutDamagePrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/put-damage-prompt';
import { RemoveDamagePrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/remove-damage-prompt';
import { OrderCardsPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/order-cards-prompt';
import { ChooseAttackPrompt } from '../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/choose-attack-prompt';
import { DeckAnalyser } from '../../vendor/twinleafgg/ptcg-server/src/game/cards/deck-analyser';
import { Format, CardTag } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/card-types';
import { CheckHpEffect, CheckAttackCostEffect, CheckProvidedEnergyEffect, CheckRetreatCostEffect } from '../../vendor/twinleafgg/ptcg-server/src/game/store/effects/check-effects';
import { EndTurnEffect, BetweenTurnsEffect, BeginTurnEffect, DrawCardForTurnEffect, DrewTopdeckEffect, AfterAttackEffect } from '../../vendor/twinleafgg/ptcg-server/src/game/store/effects/game-phase-effects';
import { MoveCardsEffect } from '../../vendor/twinleafgg/ptcg-server/src/game/store/effects/game-effects';
import { StateUtils } from '../../vendor/twinleafgg/ptcg-server/src/game/store/state-utils';
import { SimpleTacticsAi } from '../../vendor/twinleafgg/ptcg-server/src/simple-bot/simple-tactics-ai';
import { allSimpleTactics, allPromptResolvers, defaultStateScores, defaultArbiterOptions } from '../../vendor/twinleafgg/ptcg-server/src/simple-bot/simple-bot-definitions';
import * as sets from '../../vendor/twinleafgg/ptcg-server/src/sets';
import { ProAi } from './pro_ai'; // 1.8.0: Hard / Champion / Challenger bot
// 1.8.0: formats and NPC deck pools (FORMATS region)
import { FORMAT_KEYS, formatProblem, loadFormats, loadDeckPool, pickDeck, poolDeck, deckPoolJson, cardLegalIn, formatsJson } from './formats';
import * as pocketSets from './pocket/sets'; // 2.1.0: Pocket A1/A1a/P-A
// 2.1.0: Pocket format (ENGINE region)
import { AttachZoneEnergyAction } from '../../vendor/twinleafgg/ptcg-server/src/game/store/actions/game-actions';
import { PocketPointCard } from '../../vendor/twinleafgg/ptcg-server/src/game/store/reducers/setup-reducer';
import { isPocketCard, isPocketStub, pocketDeckProblem, suggestZoneFor, cleanZone, POCKET_HOUSE } from './formats';
import { POCKET_DECK_SIZE, POCKET_MAX_COPIES, POCKET_POINTS, POCKET_HAND_MAX, POCKET_BENCH, POCKET_TURN_LIMIT, POCKET_POINT_NAME, zoneType, zoneKey } from './pocket/rules';

// ------------------------------------------------------------------ engine guards (2.7.2)

// Attached Tools and Energies live in their own lists: findCardList did not look there, so older Tools that ask where
// they are (Buffer Piece, Flyinium Z...) threw at the end of every turn and nobody could pass.
const findCardList = StateUtils.findCardList;
StateUtils.findCardList = function (state: State, card: Card) {
  return StateUtils.findPokemonSlot(state, card) || findCardList.call(StateUtils, state, card);
};

// Four cards take a Tool off its Pokémon before moving it, and the move then found nothing: the Tool left the game.
const storeReduceEffect = Store.prototype.reduceEffect;
Store.prototype.reduceEffect = function (this: Store, state: State, effect: any): State {
  const tools: Card[] = effect instanceof MoveCardsEffect && !(this as any).calculatingPlayability
    ? (effect.cards || []).filter(c => c instanceof TrainerCard && c.trainerType === TrainerType.TOOL) : [];
  state = storeReduceEffect.call(this, state, effect);
  for (const c of tools) {
    const lists = [effect.source, effect.destination];
    if (lists.some(l => l.cards.includes(c) || (l.tools || []).includes(c))) continue;
    try { StateUtils.findCardList(state, c); } catch (e) {
      if (effect.destination instanceof PokemonCardList) effect.destination.tools.push(c); else effect.destination.cards.push(c);
    }
  }
  return state;
};

/** Effects no player asks for: a card that breaks on one of them is skipped, it must never stop a turn from ending. */
function isUpkeep(e: any): boolean {
  return e instanceof EndTurnEffect || e instanceof BetweenTurnsEffect || e instanceof BeginTurnEffect || e instanceof DrawCardForTurnEffect
    || e instanceof DrewTopdeckEffect || e instanceof AfterAttackEffect;
}
const callReduceEffect = (Store.prototype as any).callReduceEffect;
(Store.prototype as any).callReduceEffect = function (card: Card, store: any, state: State, effect: any): State {
  try {
    return callReduceEffect.call(this, card, store, state, effect);
  } catch (e) {
    // a rule of the game (GameError) still stops an action; a bug inside a card that is only watching does not
    const own = effect.trainerCard === card || effect.pokemonCard === card || effect.energyCard === card || effect.card === card || effect.source === card;
    if (isUpkeep(effect) || (e instanceof Error && !(e instanceof RangeError) && !own)) return state;
    throw e;
  }
};

// ------------------------------------------------------------------ cards

let initialized = false;

function init(): number {
  if (initialized) return CardManager.getInstance().getAllCards().length;
  const cm = CardManager.getInstance();
  for (const value of [...Object.values(sets as any), ...Object.values(pocketSets as any)]) {
    if (!Array.isArray(value) || value.length === 0 || !(value[0] instanceof Card)) continue;
    try {
      cm.defineSet(value as Card[]);
    } catch (e) {
      // a set with duplicate names: add the cards that don't clash
      for (const c of value as Card[]) {
        try { cm.defineSet([c]); } catch (ignored) { /* duplicate */ }
      }
    }
  }
  // 2.1.0: the Pocket point marker (view defs resolve it; never listed, never in a deck)
  try { if (!cm.isCardDefined(POCKET_POINT_NAME)) cm.defineSet([new PocketPointCard()]); } catch (ignored) { /* duplicate */ }
  initialized = true;
  return cm.getAllCards().length;
}

function brief(c: Card): any {
  const o: any = { f: c.fullName, n: c.name, s: c.set, num: c.setNumber, st: c.superType };
  if (c instanceof PokemonCard) {
    o.stage = c.stage;
    o.hp = c.hp;
    o.ct = c.cardType;
    o.ev = c.evolvesFrom || '';
    o.ex = (c as any).tags ? (c as any).tags.map((t: any) => String(t)) : [];
  } else if (c instanceof TrainerCard) {
    o.tt = c.trainerType;
  } else if (c instanceof EnergyCard) {
    o.et = c.energyType;
    o.prov = (c as any).provides || [];
  }
  if (isPocketCard(c)) o.pk = 1; // 2.1.0: Pocket card
  if (isPocketStub(c)) o.stub = 1; // 2.1.0: unfinished Pocket card (illegal in decks)
  return o;
}

/** Compact list of every card (to match them with cobbletcg and build decks). */
function cardsJson(): string {
  init();
  return JSON.stringify(CardManager.getInstance().getAllCards().filter(c => c.fullName !== POCKET_POINT_NAME).map(brief)); // 2.1.0: no point marker
}

function detail(c: Card): any {
  const o = brief(c);
  o.text = (c as any).text || '';
  if (c instanceof PokemonCard) {
    o.attacks = c.attacks.map(a => ({ n: a.name, c: a.cost, d: a.damage, dc: a.damageCalculation || '', t: a.text || '' }));
    o.powers = c.powers.map(p => ({ n: p.name, t: p.text || '', pt: (p as any).powerType }));
    o.retreat = c.retreat.length;
    o.weak = c.weakness.map(w => ({ t: w.type, v: (w as any).value || 0 }));
    o.res = c.resistance.map(r => ({ t: r.type, v: (r as any).value || 0 }));
  }
  return o;
}

function detailsJson(namesJson: string): string {
  init();
  const out: any = {};
  for (const n of JSON.parse(namesJson) as string[]) {
    const c = CardManager.getInstance().getCardByName(n);
    if (c) out[n] = detail(c);
  }
  return JSON.stringify(out);
}

// ------------------------------------------------------------------ matches

class Match implements StoreHandler {
  store: Store;
  arbiter = new Arbiter();
  bots: { [id: number]: SimpleTacticsAi | ProAi } = {};
  busy = false;
  /** Pending animations for the clients (attacks, abilities, phase changes), with a sequence number. */
  anims: any[] = [];
  seq = 0;
  /** 2.1.0: Pocket rules match (point slots, Energy Zone). */
  pocket = false;

  constructor() {
    this.store = new Store(this);
  }

  onStateChange(state: State): void { /* the bridge reads the state on demand */ }

  /**
   * Resolves what isn't any player's decision: shuffles and coin flips (arbiter) and animation pauses
   * (WaitPrompt), which are turned into animation events for the client.
   */
  pump(): void {
    for (let guard = 0; guard < 400; guard++) {
      const state = this.store.state;
      let action: ResolvePromptAction | undefined;
      for (const p of state.prompts) {
        if (p.result !== undefined) continue;
        if (p instanceof WaitPrompt) {
          if (p.showVisual !== false && p.message) {
            const active = state.players.find(pl => pl.id === p.playerId);
            this.anims.push({ seq: ++this.seq, player: p.playerId, kind: String(p.message), ms: p.duration,
              lastAttack: state.lastAttack ? state.lastAttack.name : '', src: active && active.active.getPokemonCard() ? active.active.getPokemonCard()!.fullName : '' });
            while (this.anims.length > 12) this.anims.shift();
          }
          action = new ResolvePromptAction(p.id, null);
          break;
        }
        // 2.1.0: Pocket points are never chosen by the player: take the first filled slots
        if (this.pocket && p instanceof ChoosePrizePrompt) {
          action = pocketPrizeAction(state, p);
          if (action) break;
        }
        action = this.arbiter.resolvePrompt(state, p);
        if (action) break;
      }
      if (!action) return;
      try {
        this.store.dispatch(action);
      } catch (e) {
        return;
      } finally {
        if (this.pocket) scrubPoints(this.store.state);
      }
    }
  }

  dispatch(action: Action): string {
    try {
      this.store.dispatch(action);
      if (this.pocket) scrubPoints(this.store.state); // 2.1.0
      this.pump();
      return '';
    } catch (e: any) {
      this.pump();
      return e && e.message ? String(e.message) : 'ERROR';
    }
  }
}

/** 2.1.0: Pocket: resolves a ChoosePrizePrompt (card effects) with the first filled point slots. */
function pocketPrizeAction(state: State, p: ChoosePrizePrompt): ResolvePromptAction | undefined {
  const owner = state.players.find(pl => pl.id === p.playerId);
  if (!owner) return undefined;
  const side = p.options.useOpponentPrizes ? state.players.find(pl => pl !== owner) : owner;
  if (!side) return undefined;
  const lists = side.prizes.filter(pr => pr.cards.length > 0).slice(0, Math.max(1, p.options.count || 1));
  return new ResolvePromptAction(p.id, lists);
}

/** 2.1.0: Pocket point markers never leave the point slots: drop any that a card effect moved elsewhere. */
function scrubPoints(state: State): void {
  for (const pl of state.players) {
    for (const list of [pl.hand, pl.deck, pl.discard, pl.lostzone]) {
      if (list.cards.some(c => c instanceof PocketPointCard)) list.cards = list.cards.filter(c => !(c instanceof PocketPointCard));
    }
  }
}

const matches: { [id: string]: Match } = {};
const botOptions: any = {
  tactics: allSimpleTactics,
  promptResolvers: allPromptResolvers,
  scores: defaultStateScores,
  arbiter: defaultArbiterOptions
};

/**
 * 1.8.0: the bot for a player JSON. bot: true (old callers) or {level: 0..4, script?, seed?, ms?, sims?}.
 * Levels 0-1 (and true) = twinleaf's SimpleTacticsAi exactly as before; 2 Hard, 3 Champion, 4 Challenger = ProAi.
 */
function makeBot(p: any): SimpleTacticsAi | ProAi {
  const b = p.bot;
  const level = b && typeof b === 'object' && typeof b.level === 'number' ? b.level : 1;
  if (level < 2) return new SimpleTacticsAi({ id: p.id, name: p.name } as any, botOptions, p.deck);
  return new ProAi({ id: p.id, name: p.name }, botOptions, p.deck,
    { level, script: b.script || undefined, seed: typeof b.seed === 'number' ? b.seed : undefined, ms: b.ms, sims: b.sims });
}

/**
 * Creates a match. 2.1.0: optsJson {format?: "pocket", seed?, turnLimit?} (absent = paper exactly as before); in Pocket
 * each player JSON may carry zone: [ZONE_KEYS] (missing / empty = suggestZone(deck)).
 */
function create(id: string, p1Json: string, p2Json: string, optsJson?: string): string {
  init();
  const m = new Match();
  matches[id] = m;
  const opts: any = optsJson ? JSON.parse(optsJson) : {};
  if (opts && opts.format === 'pocket') {
    // 2.1.0: Pocket rules (vendor Format.POCKET gates) and the turn limit
    m.pocket = true;
    m.store.state.gameSettings.format = Format.POCKET;
    const limit = opts.turnLimit === undefined || opts.turnLimit === null ? POCKET_TURN_LIMIT : Number(opts.turnLimit);
    m.store.state.rules.turnLimit = Number.isFinite(limit) && limit > 0 ? Math.floor(limit) : 0;
  }
  const seed = opts && typeof opts.seed === 'number' && Number.isFinite(opts.seed) ? opts.seed : Math.floor(Math.random() * 2147483647);
  let seat = 0;
  for (const pj of [p1Json, p2Json]) {
    const p = JSON.parse(pj);
    if (p.bot) m.bots[p.id] = makeBot(p);
    const err = m.dispatch(new AddPlayerAction(p.id, p.name, p.deck));
    if (err) return err;
    if (m.pocket) {
      // 2.1.0: the setup prompts wait for the players, so the zone is in place before the first turn
      const pl = m.store.state.players.find(x => x.id === p.id);
      if (pl) {
        const keys = cleanZone(p.zone).length ? cleanZone(p.zone) : suggestZoneFor(p.deck || []);
        pl.zoneTypes = keys.map(k => zoneType(k)!).filter(t => t !== undefined);
        pl.zoneSeed = (Math.imul((seed >>> 0) ^ 0x9E3779B9, 0x85EBCA6B) + Math.imul(seat + 1, 0x27D4EB2F)) >>> 0 || 1;
        pl.zoneNext = CardType.NONE;
        pl.zoneEnergy = CardType.NONE;
      }
    }
    seat++;
  }
  return '';
}

function dispose(id: string): void {
  delete matches[id];
}

function target(t: any): CardTarget {
  return { player: t.player, slot: t.slot, index: t.index };
}

/** A player's action (JSON: {t:"play"|"attack"|"ability"|"retreat"|"stadium"|"pass"|"concede", ...}). */
function act(id: string, clientId: number, json: string): string {
  const m = matches[id];
  if (!m) return 'NO_MATCH';
  const a = JSON.parse(json);
  switch (a.t) {
    case 'play': return m.dispatch(new PlayCardAction(clientId, a.hand, target(a.target)));
    case 'attack': return m.dispatch(new AttackAction(clientId, a.name));
    case 'ability': return m.dispatch(new UseAbilityAction(clientId, a.name, target(a.target)));
    case 'retreat': return m.dispatch(new RetreatAction(clientId, a.bench));
    case 'stadium': return m.dispatch(new UseStadiumAction(clientId));
    case 'pass': return m.dispatch(new PassTurnAction(clientId));
    case 'concede': return m.dispatch(new ConcedeAction(clientId));
    case 'attachZoneEnergy': return m.dispatch(new AttachZoneEnergyAction(clientId, target(a.target))); // 2.1.0: Pocket
  }
  return 'UNKNOWN_ACTION';
}

function myPrompt(m: Match, clientId: number): Prompt<any> | undefined {
  return m.store.state.prompts.find(p => p.playerId === clientId && p.result === undefined);
}

/** Answers the player's current prompt (result already encoded the way the engine expects it). */
function resolve(id: string, clientId: number, promptId: number, resultJson: string): string {
  const m = matches[id];
  if (!m) return 'NO_MATCH';
  const p = myPrompt(m, clientId);
  if (!p || p.id !== promptId) return 'PROMPT_GONE';
  // like the official server: decode (indices -> cards / Pokémon) and validate before passing it to the engine
  let result: any;
  try {
    result = p.decode(JSON.parse(resultJson), m.store.state);
    if (p.validate(result, m.store.state) === false) return 'INVALID_PROMPT_RESULT';
  } catch (e: any) {
    return e && e.message ? String(e.message) : 'INVALID_PROMPT_RESULT';
  }
  return m.dispatch(new ResolvePromptAction(promptId, result));
}

/** Move suggestion for the player (what twinleaf's AI would do in their place). */
function suggest(id: string, clientId: number): string {
  const m = matches[id];
  if (!m) return '';
  const state = m.store.state;
  const player = state.players.find(pl => pl.id === clientId);
  if (!player || myPrompt(m, clientId)) return '';
  const active = state.players[state.activePlayer];
  if (state.phase !== GamePhase.PLAYER_TURN || !active || active.id !== clientId) return '';
  const ai = new SimpleTacticsAi({ id: clientId, name: player.name } as any, botOptions, null);
  let a: any;
  try { a = ai.decodeNextAction(state); } catch (e) { return ''; }
  if (!a) return '';
  if (a instanceof PlayCardAction) return JSON.stringify({ t: 'play', hand: a.handIndex, target: a.target, f: player.hand.cards[a.handIndex] ? player.hand.cards[a.handIndex].fullName : '' });
  if (a instanceof AttackAction) return JSON.stringify({ t: 'attack', name: a.name });
  if (a instanceof RetreatAction) return JSON.stringify({ t: 'retreat', bench: a.benchIndex });
  if (a instanceof UseAbilityAction) return JSON.stringify({ t: 'ability', name: a.name, target: a.target });
  if (a instanceof UseStadiumAction) return JSON.stringify({ t: 'stadium' });
  if (a instanceof PassTurnAction) return JSON.stringify({ t: 'pass' });
  if (a instanceof AttachZoneEnergyAction) return JSON.stringify({ t: 'attachZoneEnergy', target: a.target }); // 2.1.0
  return '';
}

/** The bot answers the current prompt for the player ("auto" button and fallback for complex prompts). */
function auto(id: string, clientId: number): string {
  const m = matches[id];
  if (!m) return 'NO_MATCH';
  const state = m.store.state;
  const player = state.players.find(pl => pl.id === clientId);
  const p = myPrompt(m, clientId);
  if (!player || !p) return 'NO_PROMPT';
  const ai = m.bots[clientId] || new SimpleTacticsAi({ id: clientId, name: player.name } as any, botOptions, null);
  const action = ai.resolvePrompt(player, state, p);
  if (!action) return 'NO_AUTO';
  return m.dispatch(action);
}

/** One bot step: returns true if any of them did something. */
function botStep(id: string): boolean {
  const m = matches[id];
  if (!m) return false;
  for (const key of Object.keys(m.bots)) {
    const bot = m.bots[Number(key)];
    let action: Action | undefined;
    try {
      action = bot.decodeNextAction(m.store.state);
    } catch (e) {
      // 2.7.1: a bot that breaks on its own turn used to freeze the match: it ends its turn instead
      const s = m.store.state, act = s.players[s.activePlayer];
      action = s.phase === GamePhase.PLAYER_TURN && act && act.id === Number(key) && !s.prompts.some(p => p.result === undefined)
        ? new PassTurnAction(Number(key)) : undefined;
    }
    if (!action) continue;
    const err = m.dispatch(action);
    if (err) {
      // the bot made a mistake: if it's its turn, pass; if it was a prompt, let auto resolve it
      const s = m.store.state;
      if (s.phase === GamePhase.PLAYER_TURN && s.players[s.activePlayer] && s.players[s.activePlayer].id === Number(key)
          && !s.prompts.some(p => p.result === undefined)) {
        m.dispatch(new PassTurnAction(Number(key)));
      }
    }
    return true;
  }
  return false;
}

// ------------------------------------------------------------------ view

function hpOf(m: Match, player: Player, list: PokemonCardList): number {
  try {
    const e = new CheckHpEffect(player, list);
    m.store.reduceEffect(m.store.state, e);
    return e.hp;
  } catch (err) {
    const c = list.getPokemonCard();
    return c ? c.hp : 0;
  }
}

function pokemonView(m: Match, player: Player, list: PokemonCardList, defs: Set<string>): any {
  const top = list.getPokemonCard();
  if (!top) return null;
  defs.add(top.fullName);
  const energies = list.cards.filter(c => c.superType === SuperType.ENERGY).map(c => c.fullName);
  energies.forEach(e => defs.add(e));
  const tools = (list.tools || []).map(c => c.fullName);
  tools.forEach(t => defs.add(t));
  const below = list.getPokemons().filter(c => c !== top).map(c => c.fullName);
  return {
    f: top.fullName, hp: hpOf(m, player, list), dmg: list.damage, en: energies, tools,
    sc: list.specialConditions, below, fresh: list.pokemonPlayedTurn === m.store.state.turn
  };
}

/** In-play Pokémon a prompt can target (with damage, HP and attached energies with their position in the stack). */
function boardTargets(m: Match | null, state: State, perspective: number, playerType: PlayerType, slots: SlotType[], blocked: CardTarget[], defs: Set<string>): any[] {
  const out: any[] = [];
  const me = state.players.find(pl => pl.id === perspective);
  if (!me) return out;
  const opp = state.players.find(pl => pl !== me);
  const sides: [PlayerType, Player | undefined][] = [];
  if (playerType === PlayerType.BOTTOM_PLAYER || playerType === PlayerType.ANY) sides.push([PlayerType.BOTTOM_PLAYER, me]);
  if (playerType === PlayerType.TOP_PLAYER || playerType === PlayerType.ANY) sides.push([PlayerType.TOP_PLAYER, opp]);
  for (const [pt, pl] of sides) {
    if (!pl) continue;
    const lists: [SlotType, number, PokemonCardList][] = [];
    if (slots.includes(SlotType.ACTIVE)) lists.push([SlotType.ACTIVE, 0, pl.active]);
    if (slots.includes(SlotType.BENCH)) pl.bench.forEach((b, i) => lists.push([SlotType.BENCH, i, b]));
    for (const [slot, index, list] of lists) {
      const top = list.getPokemonCard();
      if (!top) continue;
      if ((blocked || []).some(b => b.player === pt && b.slot === slot && b.index === index)) continue;
      defs.add(top.fullName);
      const energies: any[] = [];
      list.cards.forEach((c, i) => { if (c.superType === SuperType.ENERGY) { energies.push({ i, f: c.fullName }); defs.add(c.fullName); } });
      out.push({ player: pt, slot, index, f: top.fullName, dmg: list.damage, hp: m ? hpOf(m, pl, list) : top.hp, en: energies, mine: pt === PlayerType.BOTTOM_PLAYER });
    }
  }
  return out;
}

function cardTargetCandidates(state: State, p: ChoosePokemonPrompt): any[] {
  return boardTargets(null, state, p.getPerspectivePlayerId(), p.playerType, p.slots, p.options.blocked || [], new Set<string>());
}

let currentMatch: Match | null = null;

function promptView(state: State, p: Prompt<any>, defs: Set<string>): any {
  const o: any = { id: p.id, type: p.type, msg: (p as any).message || '' };
  if ((p as any).sourceCard) { o.src = (p as any).sourceCard.fullName; defs.add(o.src); }
  if (p instanceof ChooseCardsPrompt) {
    o.kind = 'cards';
    o.secret = !!p.options.isSecret;
    o.cards = p.cards.cards.map(c => { defs.add(c.fullName); return c.fullName; });
    o.min = p.options.min;
    o.max = p.options.max;
    o.cancel = !!p.options.allowCancel;
    o.blocked = p.options.blocked || [];
  } else if (p instanceof ChoosePokemonPrompt) {
    o.kind = 'pokemon';
    o.targets = boardTargets(currentMatch, state, p.getPerspectivePlayerId(), p.playerType, p.slots, p.options.blocked || [], defs);
    o.targets.forEach((t: any) => defs.add(t.f));
    o.min = p.options.min;
    o.max = p.options.max;
    o.cancel = !!p.options.allowCancel;
  } else if (p instanceof ChoosePrizePrompt) {
    o.kind = 'prize';
    o.count = p.options.count;
    o.cancel = !!p.options.allowCancel;
    const owner = state.players.find(pl => pl.id === p.playerId);
    o.slots = owner ? owner.prizes.map((pr, i) => pr.cards.length > 0 ? i : -1).filter(i => i >= 0) : [];
  } else if (p instanceof ConfirmPrompt) {
    o.kind = 'confirm';
  } else if (p instanceof SelectPrompt || p instanceof SelectOptionPrompt) {
    o.kind = 'select';
    o.values = (p as any).values;
    o.cancel = !!((p as any).options && (p as any).options.allowCancel);
  } else if (p instanceof AlertPrompt || p instanceof ShowMulliganPrompt) {
    o.kind = 'ok';
  } else if (p instanceof ShowCardsPrompt || p instanceof ConfirmCardsPrompt) {
    o.kind = 'ok';
    const list = (p as any).cards;
    const arr: Card[] = Array.isArray(list) ? list : (list && list.cards) || [];
    o.cards = arr.map((c: Card) => { defs.add(c.fullName); return c.fullName; });
  } else if (p instanceof AttachEnergyPrompt) {
    o.kind = 'attach';
    o.cards = p.cardList.cards.map(c => { defs.add(c.fullName); return c.fullName; });
    o.blocked = p.options.blocked || [];
    o.targets = boardTargets(currentMatch, state, p.getPerspectivePlayerId(), p.playerType, p.slots, p.options.blockedTo || [], defs);
    o.min = p.options.min;
    o.max = p.options.max;
    o.cancel = !!p.options.allowCancel;
    o.sameTarget = !!p.options.sameTarget;
    o.differentTargets = !!p.options.differentTargets;
  } else if (p instanceof MoveEnergyPrompt) {
    o.kind = 'moveEnergy';
    o.targets = boardTargets(currentMatch, state, p.getPerspectivePlayerId(), p.playerType, p.slots, [], defs);
    // 2.7.2: a Pokémon whose every Energy is blocked (N's Plan: your Active) can't be a source either
    o.blockedFrom = (p.options.blockedFrom || []).concat((p.options.blockedMap || []).filter(b => {
      const t = o.targets.find((x: any) => x.player === b.source.player && x.slot === b.source.slot && x.index === b.source.index);
      return !!t && t.en.every((e: any) => b.blocked.includes(e.i));
    }).map(b => b.source));
    o.blockedTo = p.options.blockedTo || [];
    o.min = p.options.min;
    o.max = p.options.max === undefined ? 99 : p.options.max;
    o.cancel = !!p.options.allowCancel;
  } else if (p instanceof DiscardEnergyPrompt) {
    o.kind = 'discardEnergy';
    o.targets = boardTargets(currentMatch, state, p.getPerspectivePlayerId(), p.playerType, p.slots, p.options.blockedFrom || [], defs);
    o.min = p.options.min;
    o.max = p.options.max === undefined ? 99 : p.options.max;
    o.cancel = !!p.options.allowCancel;
  } else if (p instanceof ChooseEnergyPrompt) {
    o.kind = 'chooseEnergy';
    o.cards = p.energy.map(e => { defs.add(e.card.fullName); return e.card.fullName; });
    o.provides = p.energy.map(e => e.provides);
    o.cost = p.cost;
    o.cancel = !!p.options.allowCancel;
  } else if (p instanceof PutDamagePrompt) {
    o.kind = 'putDamage';
    o.targets = boardTargets(currentMatch, state, p.getPerspectivePlayerId(), p.playerType, p.slots, p.options.blocked || [], defs);
    o.damage = p.damage;
    o.maxAllowed = p.maxAllowedDamage;
    o.partial = !!(p.options as any).allowPlacePartialDamage;
    o.step = (p.options as any).damageMultiple || 10;
    o.cancel = !!p.options.allowCancel;
  } else if (p instanceof MoveDamagePrompt || p instanceof RemoveDamagePrompt) {
    o.kind = p instanceof MoveDamagePrompt ? 'moveDamage' : 'removeDamage';
    o.targets = boardTargets(currentMatch, state, p.getPerspectivePlayerId(), p.playerType, p.slots, [], defs);
    o.blockedFrom = (p.options as any).blockedFrom || [];
    o.blockedTo = (p.options as any).blockedTo || [];
    o.min = p.options.min;
    o.max = p.options.max === undefined ? 99 : p.options.max;
    o.cancel = !!p.options.allowCancel;
  } else if (p instanceof OrderCardsPrompt) {
    o.kind = 'order';
    o.cards = p.cards.cards.map(c => { defs.add(c.fullName); return c.fullName; });
    o.cancel = !!p.options.allowCancel;
  } else if (p instanceof ChooseAttackPrompt) {
    o.kind = 'chooseAttack';
    o.cards = p.cards.map(c => { defs.add(c.fullName); return c.fullName; });
    o.attacks = p.cards.map(c => (c instanceof PokemonCard ? c.attacks.map(a => a.name) : []));
    o.blocked = p.options.blocked || [];
    o.cancel = !!p.options.allowCancel;
  } else {
    o.kind = 'other';
  }
  return o;
}

function playerView(m: Match, pl: Player, me: boolean, defs: Set<string>): any {
  const o: any = {
    id: pl.id, name: pl.name, deck: pl.deck.cards.length, hand: pl.hand.cards.length,
    prizes: pl.prizes.filter(p => p.cards.length > 0).length,
    discard: pl.discard.cards.map(c => { defs.add(c.fullName); return c.fullName; }),
    lost: pl.lostzone.cards.length,
    active: pokemonView(m, pl, pl.active, defs),
    bench: pl.bench.map(b => pokemonView(m, pl, b, defs)),
    supporter: pl.supporter.cards.map(c => { defs.add(c.fullName); return c.fullName; })
  };
  if (m.pocket) {
    // 2.1.0: Pocket points (prizes = point slots left) and the Energy Zone (public for both players)
    o.points = pl.prizes.filter(p => p.cards.length === 0).length;
    o.zone = { types: (pl.zoneTypes || []).map(t => zoneKey(t)).filter(k => k), cur: zoneKey(pl.zoneEnergy), next: zoneKey(pl.zoneNext) };
  }
  if (me) {
    o.handCards = pl.hand.cards.map(c => { defs.add(c.fullName); return c.fullName; });
    const turn = m.store.state.turn;
    o.used = { sup: pl.supporterTurn === turn, energy: pl.energyPlayedTurn === turn, retreat: pl.retreatedTurn === turn,
      stadium: pl.stadiumUsedTurn === turn };
    // which of the Active's attacks you can pay for right now (same checks as the engine) and whether you can retreat
    o.atkOk = [];
    const top = pl.active.getPokemonCard();
    if (top) {
      for (const a of top.attacks) {
        try {
          const cost = new CheckAttackCostEffect(pl, a);
          m.store.reduceEffect(m.store.state, cost);
          const prov = new CheckProvidedEnergyEffect(pl, pl.active);
          m.store.reduceEffect(m.store.state, prov);
          o.atkOk.push(StateUtils.checkEnoughEnergy(prov.energyMap, cost.cost as CardType[]));
        } catch (e) { o.atkOk.push(true); }
      }
      try {
        const rc = new CheckRetreatCostEffect(pl);
        m.store.reduceEffect(m.store.state, rc);
        const prov = new CheckProvidedEnergyEffect(pl);
        m.store.reduceEffect(m.store.state, prov);
        o.retreatCost = rc.cost.length;
        o.retreatOk = StateUtils.checkEnoughEnergy(prov.energyMap, rc.cost as CardType[]);
      } catch (e) { o.retreatOk = true; }
    }
  }
  return o;
}

function view(id: string, clientId: number): string {
  const m = matches[id];
  if (!m) return '{}';
  currentMatch = m;
  const state = m.store.state;
  const defs = new Set<string>();
  const me = state.players.find(p => p.id === clientId);
  const opp = state.players.find(p => p.id !== clientId);
  let stadium: string | null = null;
  for (const pl of state.players) if (pl.stadium.cards.length > 0) stadium = pl.stadium.cards[0].fullName;
  if (stadium) defs.add(stadium);
  const prompt = myPrompt(m, clientId);
  const active = state.players[state.activePlayer];
  const o: any = {
    phase: state.phase, turn: state.turn, myTurn: !!active && active.id === clientId, winner: state.winner,
    meIndex: state.players.findIndex(p => p.id === clientId),
    me: me ? playerView(m, me, true, defs) : null,
    opp: opp ? playerView(m, opp, false, defs) : null,
    stadium,
    prompt: prompt ? promptView(state, prompt, defs) : null,
    waiting: state.prompts.some(p => p.result === undefined && p.playerId !== clientId),
    logs: state.logs.slice(-20).map(l => ({ i: l.id, m: l.message, p: l.params, c: l.client })),
    anims: m.anims, seq: m.seq,
    meId: clientId,
    lastAttack: state.lastAttack ? state.lastAttack.name : '',
    // 2.1.0: format and table sizes (paper: format "", 6 prizes, bench 5)
    format: m.pocket ? 'pocket' : '',
    pointsToWin: m.pocket ? POCKET_POINTS : 6,
    turnLimit: state.rules.turnLimit || 0,
    handMax: m.pocket ? POCKET_HAND_MAX : 0,
    benchMax: m.pocket ? POCKET_BENCH : 5
  };
  o.defs = {};
  defs.forEach(n => {
    const c = CardManager.getInstance().getCardByName(n);
    if (c) o.defs[n] = detail(c);
  });
  return JSON.stringify(o);
}

// ------------------------------------------------------------------ decks

function basicEnergy(type: CardType): string | null {
  init();
  let best: Card | null = null;
  for (const c of CardManager.getInstance().getAllCards()) {
    if (c instanceof EnergyCard && c.energyType === EnergyType.BASIC && (c as any).provides && (c as any).provides.length === 1
        && (c as any).provides[0] === type) {
      if (!best || (c.set === 'SVE' && best.set !== 'SVE')) best = c;
    }
  }
  return best ? best.fullName : null;
}

/** Available basic Energies: [{type, f}]. */
function energiesJson(): string {
  const out: any[] = [];
  for (const t of [CardType.GRASS, CardType.FIRE, CardType.WATER, CardType.LIGHTNING, CardType.PSYCHIC, CardType.FIGHTING,
    CardType.DARK, CardType.METAL]) {
    const f = basicEnergy(t);
    if (f) out.push({ type: t, f });
  }
  return JSON.stringify(out);
}

function rng(seed: number): () => number {
  let s = seed >>> 0 || 1;
  return () => { s ^= s << 13; s >>>= 0; s ^= s >>> 17; s ^= s << 5; s >>>= 0; return s / 4294967296; };
}

// 1.8.0: Scarlet & Violet + Mega Evolution only (SWSH dropped; ASC, DLR, 30C, MEP added)
const MODERN = ['SVI', 'PAL', 'OBF', 'MEW', 'PAR', 'PAF', 'TEF', 'TWM', 'SFA', 'SCR', 'SSP', 'PRE', 'JTG', 'DRI', 'BLK', 'WHT', 'MEG',
  'SVP', 'PBL', 'PFL', 'POR', 'CRI', 'ASC', 'DLR', '30C', 'MEP'];
// 1.8.0: no pending sets (M7 / M7a are not Standard-legal yet, formats.ts PENDING), so house decks stay legal

function hasTag(c: Card, t: CardTag): boolean {
  return ((c as any).tags || []).includes(t);
}

/** Reason a deck isn't legal ("" = legal). Same rules as the engine's analyser. */
function deckProblem(deck: string[]): string {
  init();
  if (deck.length !== 60) return 'DECK_SIZE:' + deck.length;
  const cm = CardManager.getInstance();
  const names: { [n: string]: number } = {};
  let basic = false, ace = 0, radiant = 0, star = 0;
  const prism = new Set<string>();
  for (const f of deck) {
    const c = cm.getCardByName(f);
    if (!c) return 'UNKNOWN_CARD:' + f;
    if (isPocketCard(c) || c.fullName === POCKET_POINT_NAME) return 'POCKET_ONLY:' + c.name; // 2.1.0: paper decks only
    const be = c instanceof EnergyCard && c.energyType === EnergyType.BASIC;
    if (!be) {
      names[c.name] = (names[c.name] || 0) + 1;
      if (names[c.name] > 4) return 'MAX_COPIES:' + c.name;
    }
    if (c instanceof PokemonCard && c.stage === Stage.BASIC) basic = true;
    if (hasTag(c, CardTag.ACE_SPEC) && ++ace > 1) return 'ACE_SPEC:' + c.name;
    if (hasTag(c, CardTag.RADIANT) && ++radiant > 1) return 'RADIANT:' + c.name;
    if (hasTag(c, CardTag.STAR) && ++star > 1) return 'STAR:' + c.name;
    if (hasTag(c, CardTag.PRISM_STAR)) {
      if (prism.has(c.name)) return 'PRISM_STAR:' + c.name;
      prism.add(c.name);
    }
  }
  const has = (n: string) => names[n] !== undefined;
  if ((has('Professor Sycamore') && has('Professor Juniper')) || (has('Professor Juniper') && has('Professor\'s Research'))
      || (has('Professor Sycamore') && has('Professor\'s Research'))) return 'PROFESSOR_COMBO';
  if (has('Lysandre') && has('Boss\'s Orders')) return 'BOSS_COMBO';
  if (!basic) return 'NO_BASIC';
  if (!new DeckAnalyser(deck).isValid(Format.STANDARD)) return 'ENGINE_RULES';
  return '';
}

/**
 * Builds a legal 60-card deck from a pool {fullName: copies} (max. 4 per name except basic Energy):
 * complete evolution lines, key trainers (respecting single ACE SPEC / Radiant and banned combinations)
 * and free basic Energy of the main type up to 60. chaos (0..1) = how much randomness when choosing (easy AI = a lot).
 */
/**
 * 2.7.1: the card a line continues down to. LV.X cards (and a few misprinted entries) "evolve" from a card of their own
 * name: taking them as their own previous stage looped forever and froze every duel until the game was restarted.
 */
function previousStage(cur: PokemonCard, line: PokemonCard[], byName: { [n: string]: Card[] }): PokemonCard | undefined {
  if (line.length >= 5) return undefined;
  return (byName[cur.evolvesFrom] || []).find(c => c instanceof PokemonCard && c.evolvesFrom !== c.name
    && !line.some(l => l === c || (l.name === c.name && l !== cur))) as PokemonCard | undefined;
}

function buildDeckOnce(pool: { [f: string]: number }, house: boolean, rand: () => number, chaos: number, seeds: string[] = []): string[] {
  const cm = CardManager.getInstance();
  const avail = (f: string) => house ? 4 : (pool[f] || 0);
  // 1.9.0: house decks only use Standard-legal printings
  const all = cm.getAllCards().filter(c => house ? (MODERN.includes(c.set) && (pool[c.fullName] || 0) > 0 || (!Object.keys(pool).length && MODERN.includes(c.set)))
      && cardLegalIn(c.fullName, 'standard')
    : (pool[c.fullName] || 0) > 0 && !isPocketCard(c) && c.fullName !== POCKET_POINT_NAME); // 2.1.0: paper path ignores Pocket cards
  const byName: { [n: string]: Card[] } = {};
  for (const c of all) (byName[c.name] = byName[c.name] || []).push(c);
  const deck: string[] = [];
  const countName: { [n: string]: number } = {};
  let ace = 0, radiant = 0;
  const banned = new Set<string>();
  const add = (c: Card, n: number) => {
    let added = 0;
    const isBasicEnergy = c instanceof EnergyCard && c.energyType === EnergyType.BASIC;
    if (banned.has(c.name)) return 0;
    if (hasTag(c, CardTag.ACE_SPEC)) { if (ace >= 1) return 0; n = 1; }
    if (hasTag(c, CardTag.RADIANT)) { if (radiant >= 1) return 0; n = 1; }
    if (hasTag(c, CardTag.STAR) || hasTag(c, CardTag.PRISM_STAR)) n = 1;
    while (added < n && deck.length < 60) {
      if (!isBasicEnergy && (countName[c.name] || 0) >= 4) break;
      if (!isBasicEnergy && deck.filter(x => x === c.fullName).length >= avail(c.fullName)) break;
      deck.push(c.fullName);
      countName[c.name] = (countName[c.name] || 0) + 1;
      added++;
    }
    if (added > 0) {
      if (hasTag(c, CardTag.ACE_SPEC)) ace++;
      if (hasTag(c, CardTag.RADIANT)) radiant++;
      if (c.name === 'Professor\'s Research') { banned.add('Professor Sycamore'); banned.add('Professor Juniper'); }
      if (c.name === 'Professor Sycamore') { banned.add('Professor\'s Research'); banned.add('Professor Juniper'); }
      if (c.name === 'Professor Juniper') { banned.add('Professor\'s Research'); banned.add('Professor Sycamore'); }
      if (c.name === 'Boss\'s Orders') banned.add('Lysandre');
      if (c.name === 'Lysandre') banned.add('Boss\'s Orders');
    }
    return added;
  };
  const pokes = all.filter(c => c instanceof PokemonCard) as PokemonCard[];
  const types: { [t: number]: number } = {};
  let lines = 0;
  // --- cards the player already added: they are kept and the deck is built around them
  const seedCount: { [f: string]: number } = {};
  for (const f of seeds) seedCount[f] = (seedCount[f] || 0) + 1;
  const seedTypes = new Set<number>();
  const seedNames: string[] = [];
  const lineFor = (c: PokemonCard): PokemonCard[] => {
    const line: PokemonCard[] = [c];
    let cur = c;
    while (cur.evolvesFrom) {
      const prev = previousStage(cur, line, byName);
      if (!prev) break
      cur = prev;
      line.unshift(cur);
    }
    cur = c;
    for (let k = 0; k < 2; k++) {
      const next = pokes.filter(x => x.evolvesFrom === cur.name).sort((a, b) => b.hp - a.hp)[0];
      if (!next) break;
      line.push(next);
      cur = next;
    }
    return line;
  };
  for (const f of Object.keys(seedCount)) {
    const c = cm.getCardByName(f);
    if (!c) continue;
    if (house && !cardLegalIn(f, 'standard')) continue; // 1.9.0: no non-Standard seeds in house decks
    if (isPocketCard(c)) continue; // 2.1.0: no Pocket seeds in paper decks
    if (c instanceof EnergyCard && c.energyType === EnergyType.BASIC) continue; // basic Energy is distributed at the end
    if (c instanceof PokemonCard) {
      seedNames.push(c.name);
      c.cardType.forEach(t => { if (t !== CardType.COLORLESS) seedTypes.add(t); });
      const line = lineFor(c);
      const counts = line.length >= 3 ? [4, 2, 3] : line.length === 2 ? [4, 3] : [3];
      line.forEach((lc, i) => add(lc, Math.max(lc.fullName === f ? seedCount[f] : 0, counts[Math.min(i, counts.length - 1)])));
      for (const t of c.cardType) types[t] = (types[t] || 0) + 1;
      lines++;
    } else add(c, seedCount[f]);
  }
  const seedText = (c: Card) => seedNames.some(n => ((c as any).text || '').includes(n));
  const score = (c: PokemonCard) => c.hp + (c.attacks.reduce((a, b) => Math.max(a, b.damage || 0), 0)) * 1.2
    + (c.stage === Stage.STAGE_2 ? 40 : c.stage === Stage.STAGE_1 ? 20 : 0) + rand() * 200 * chaos
    + (seedTypes.size > 0 && c.cardType.some(t => seedTypes.has(t)) ? 400 : 0) + (seedText(c) ? 300 : 0);
  const tops = pokes.slice().sort((a, b) => score(b) - score(a));
  for (const top of tops) {
    if (lines >= 4 || deck.length >= 24) break;
    const line: PokemonCard[] = [top];
    let cur: PokemonCard = top, ok = true;
    while (cur.evolvesFrom) {
      const prev = previousStage(cur, line, byName);
      if (!prev) { ok = false; break; }
      cur = prev;
      line.unshift(cur);
    }
    if (!ok || line[0].stage !== Stage.BASIC) continue;
    if ((countName[top.name] || 0) > 0) continue;
    // the line must be of the main type (or colorless) to avoid mixing too many energies
    const mainTypes = Object.keys(types).map(Number).filter(t => t !== CardType.COLORLESS);
    if (mainTypes.length >= 2 && !top.cardType.some(t => t === CardType.COLORLESS || mainTypes.includes(t))) continue;
    const counts = line.length === 3 ? [4, 2, 3] : line.length === 2 ? [4, 3] : [3];
    line.forEach((c, i) => add(c, counts[i]));
    for (const t of top.cardType) types[t] = (types[t] || 0) + 1;
    lines++;
  }
  const staples = ['Professor\'s Research', 'Nest Ball', 'Ultra Ball', 'Boss\'s Orders', 'Rare Candy', 'Switch', 'Iono', 'Arven',
    'Buddy-Buddy Poffin', 'Super Rod', 'Night Stretcher', 'Earthen Vessel', 'Pokégear 3.0', 'Energy Retrieval', 'Quick Ball',
    'Evolution Incense', 'Marnie', 'Potion', 'Great Ball', 'Poké Ball', 'Hop', 'Hilda', 'Lillie\'s Determination'];
  const trainers = all.filter(c => c instanceof TrainerCard) as TrainerCard[];
  // Trainers that name your seed Pokémon (e.g. ones that search for or power up that Pokémon)
  for (const c of trainers) if (seedNames.length && seedText(c) && deck.length < 44) add(c, 2);
  const hasStage2 = () => deck.some(f => { const k = cm.getCardByName(f) as any; return k && k.stage === Stage.STAGE_2; });
  for (const name of staples) {
    if (deck.length >= 44) break;
    const c = trainers.find(t => t.name === name);
    if (c) add(c, name === 'Rare Candy' ? (hasStage2() ? 3 : 0) : 3);
  }
  let stadium = false;
  for (const c of trainers.slice().sort(() => rand() - 0.5)) {
    if (deck.length >= 44) break;
    if (c.trainerType === TrainerType.STADIUM) { if (stadium) continue; if (add(c, 2) > 0) stadium = true; continue; }
    add(c, 2);
  }
  const typeList = Object.entries(types).sort((a, b) => b[1] - a[1]).map(e => Number(e[0])).filter(t => t !== CardType.COLORLESS);
  if (typeList.length === 0) typeList.push(CardType.FIRE);
  let i = 0;
  while (deck.length < 60) {
    const f = basicEnergy(typeList[i % Math.min(2, typeList.length)] as CardType) || basicEnergy(CardType.FIRE);
    if (!f) break;
    deck.push(f);
    i++;
  }
  return deck;
}

function buildDeck(poolJson: string, seed: number, chaos?: number, seedsJson?: string, format?: string): string {
  init();
  if (format === 'pocket') return buildPocketDeck(poolJson, seed, chaos, seedsJson); // 2.1.0
  const pool: { [f: string]: number } = poolJson ? JSON.parse(poolJson) : {};
  const house = !poolJson || chaos !== undefined && chaos >= 0 && (pool as any).__house === 1;
  delete (pool as any).__house;
  const level = chaos === undefined || chaos < 0 ? (house ? 0.6 : 0.15) : chaos;
  let best: string[] = [];
  for (let attempt = 0; attempt < 6; attempt++) {
    const seeds: string[] = seedsJson ? JSON.parse(seedsJson) : [];
    const deck = buildDeckOnce(pool, house, rng(seed + attempt * 7919), level, attempt < 4 ? seeds : seeds.slice(0, Math.max(1, seeds.length >> 1)));
    // 1.9.0: house decks must also pass the Standard format rules
    if (deckProblem(deck) === '' && (!house || formatProblem(deck, 'standard') === '')) return JSON.stringify(deck);
    best = deck;
  }
  return JSON.stringify(best);
}

/** Checks a deck: "" if legal, or the reason ("DECK_SIZE:n", "MAX_COPIES:name", "ACE_SPEC:name", "NO_BASIC"...). */
function validateDeck(deckJson: string, format?: string): string {
  if (format === 'pocket') {
    // 2.1.0: Pocket: an array of 20 names, or {cards, zone} to check the Energy Zone too
    init();
    const v = JSON.parse(deckJson);
    if (Array.isArray(v)) return pocketDeckProblem(v);
    return pocketDeckProblem(v && Array.isArray(v.cards) ? v.cards : [], v ? (v.zone || []) : []);
  }
  const deck: string[] = JSON.parse(deckJson);
  const base = deckProblem(deck);
  // 1.8.0: no format = the old rules only (old callers keep their behaviour)
  if (base || !format) return base;
  return formatProblem(deck, format);
}

/** 1.8.0: JSON array of the formats a deck is legal in (base rules + each format's rules). */
function deckFormats(deckJson: string): string {
  init();
  const v = JSON.parse(deckJson);
  const deck: string[] = Array.isArray(v) ? v : v && Array.isArray(v.cards) ? v.cards : [];
  // 2.1.0: Pocket decks have their own base rules
  const paper = deckProblem(deck) === '';
  return JSON.stringify(FORMAT_KEYS.filter(f => f === 'pocket' ? pocketDeckProblem(deck) === '' : paper && formatProblem(deck, f) === ''));
}

/** 1.8.0: {fullName: [formats]} for the given cards (deck builder legality badges). */
function cardFormatsJson(namesJson: string): string {
  init();
  const out: any = {};
  for (const f of JSON.parse(namesJson) as string[]) out[f] = FORMAT_KEYS.filter(k => cardLegalIn(f, k));
  return JSON.stringify(out);
}

// ------------------------------------------------------------------ 2.1.0: Pocket decks

/** 2.1.0: JSON array of 1-2 ZONE_KEYS for a deck (array of names, or {cards}). */
function suggestZone(deckJson: string): string {
  init();
  const v = JSON.parse(deckJson);
  return JSON.stringify(suggestZoneFor(Array.isArray(v) ? v : v && Array.isArray(v.cards) ? v.cards : []));
}

/**
 * 2.1.0: a 20-card Pocket deck from a pool {fullName: copies} of Pocket cards (stubs and paper cards ignored; an empty
 * pool = every finished Pocket card x2). Picks POCKET_HOUSE.lines evolution lines by HP, damage and ex status (chaos adds
 * noise), keeps the player's seed cards, then adds staple Trainers and fills with more Basics / Trainers.
 */
function buildPocketDeck(poolJson: string, seed: number, chaos?: number, seedsJson?: string): string {
  const cm = CardManager.getInstance();
  const pool: { [f: string]: number } = poolJson ? JSON.parse(poolJson) : {};
  delete (pool as any).__house;
  const anyPool = Object.keys(pool).length === 0;
  const usable = cm.getAllCards().filter(c => isPocketCard(c) && !isPocketStub(c) && (anyPool || (pool[c.fullName] || 0) > 0));
  const avail = (c: Card) => Math.min(POCKET_MAX_COPIES, anyPool ? POCKET_MAX_COPIES : (pool[c.fullName] || 0));
  const level = chaos === undefined || chaos < 0 ? 0.3 : Math.max(0, Math.min(1, chaos));
  const H = POCKET_HOUSE;
  let best: string[] = [];
  for (let attempt = 0; attempt < 4; attempt++) {
    const rand = rng(seed + attempt * 7919);
    const deck: string[] = [];
    const perName: { [n: string]: number } = {};
    const add = (c: Card, n: number): number => {
      let k = 0;
      while (k < n && deck.length < POCKET_DECK_SIZE && (perName[c.name] || 0) < POCKET_MAX_COPIES
          && deck.filter(x => x === c.fullName).length < avail(c)) {
        deck.push(c.fullName);
        perName[c.name] = (perName[c.name] || 0) + 1;
        k++;
      }
      return k;
    };
    const pokes = usable.filter(c => c instanceof PokemonCard) as PokemonCard[];
    const byName: { [n: string]: PokemonCard[] } = {};
    for (const c of pokes) (byName[c.name] = byName[c.name] || []).push(c);
    const lineOf = (top: PokemonCard): PokemonCard[] | null => {
      const line: PokemonCard[] = [top];
      let cur = top;
      while (cur.evolvesFrom) {
        if (line.length >= 5) return null; // 2.7.1: a card that evolves from its own name must not loop forever
        const prev = byName[cur.evolvesFrom];
        if (!prev || !prev.length) return null;
        cur = prev[0];
        line.unshift(cur);
      }
      return line[0].stage === Stage.BASIC ? line : null;
    };
    const types = new Set<number>();
    let lines = 0;
    // the player's own cards first
    const seeds: string[] = seedsJson ? JSON.parse(seedsJson) : [];
    for (const f of seeds) {
      const c = cm.getCardByName(f);
      if (!c || !isPocketCard(c) || isPocketStub(c)) continue;
      if (c instanceof PokemonCard) {
        const line = lineOf(c) || [c];
        line.forEach((lc, i) => add(lc, H.lineCopies[Math.min(i, H.lineCopies.length - 1)]));
        c.cardType.forEach(t => { if (t !== CardType.COLORLESS) types.add(t); });
        lines++;
      } else add(c, 1);
    }
    const score = (c: PokemonCard) => c.hp * H.hpWeight + c.attacks.reduce((a, b) => Math.max(a, b.damage || 0), 0) * H.damageWeight
      + (((c as any).tags || []).includes(CardTag.POKEMON_ex) ? H.exBonus : 0) + (c.stage === Stage.STAGE_2 ? 30 : c.stage === Stage.STAGE_1 ? 15 : 0)
      + (types.size && c.cardType.some(t => types.has(t)) ? 200 : 0) + rand() * 150 * level;
    for (const top of pokes.slice().sort((a, b) => score(b) - score(a))) {
      if (lines >= H.lines || deck.length >= H.maxPokemon) break;
      if ((perName[top.name] || 0) > 0) continue;
      const line = lineOf(top);
      if (!line) continue;
      if (types.size >= 2 && !top.cardType.some(t => t === CardType.COLORLESS || types.has(t))) continue;
      line.forEach((lc, i) => add(lc, H.lineCopies[Math.min(i, H.lineCopies.length - 1)]));
      top.cardType.forEach(t => { if (t !== CardType.COLORLESS) types.add(t); });
      lines++;
    }
    const trainers = usable.filter(c => c instanceof TrainerCard) as TrainerCard[];
    for (const name of H.staples) {
      if (deck.length >= POCKET_DECK_SIZE) break;
      const c = trainers.find(t => t.name === name);
      if (c) add(c, 2);
    }
    // fill: more Basics of the deck's types, then any Trainer, then any Basic
    const basics = pokes.filter(c => c.stage === Stage.BASIC).sort((a, b) => score(b) - score(a));
    for (const c of basics) {
      if (deck.length >= POCKET_DECK_SIZE - 4) break;
      if (types.size && !c.cardType.some(t => types.has(t))) continue;
      add(c, 2);
    }
    for (const c of trainers.slice().sort(() => rand() - 0.5)) { if (deck.length >= POCKET_DECK_SIZE) break; add(c, 2); }
    for (const c of basics) { if (deck.length >= POCKET_DECK_SIZE) break; add(c, 2); }
    if (pocketDeckProblem(deck) === '') return JSON.stringify(deck);
    if (deck.length > best.length) best = deck;
  }
  return JSON.stringify(best);
}

(globalThis as any).PTCG = { init, cardsJson, detailsJson, create, dispose, act, resolve, auto, botStep, view, energiesJson, buildDeck, validateDeck, suggest,
  deckFormats, cardFormatsJson, loadFormats, loadDeckPool: (json: string) => { init(); return loadDeckPool(json); },
  pickDeck, poolDeck, deckPoolJson, formatsJson, // 1.8.0: FORMATS API
  suggestZone, // 2.1.0: Pocket
  _match: (id: string) => matches[id] }; // 2.1.0: tests only (engine/pocket_test.js)
