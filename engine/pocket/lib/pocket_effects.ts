// 2.1.0: Pocket effect pattern library. Thin wrappers over twinleaf prefabs, used by the generated Pocket cards
// (engine/pocket/sets/**) and by hand-written ones. Owned by the GENERATOR; EFFECTS agents import it, never edit it.
// Attack helpers take the AttackEffect of the attack being used; "after" helpers run on AfterAttackEffect.
import { State } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/state';
import { StoreLike } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/store-like';
import { Player } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/player';
import { PokemonCardList } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/pokemon-card-list';
import { Card } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/card';
import { PokemonCard } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/pokemon-card';
import { EnergyCard } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/energy-card';
import { CardType, CardTag, SpecialCondition, Stage, SuperType } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/card-types';
import { StateUtils } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state-utils';
import { GameError } from '../../../../vendor/twinleafgg/ptcg-server/src/game/game-error';
import { GameMessage } from '../../../../vendor/twinleafgg/ptcg-server/src/game/game-message';
import { PlayerType, SlotType, CardTarget } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/actions/play-card-action';
import { AttackEffect, HealEffect, PowerEffect } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/effects/game-effects';
import { Effect } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/effects/effect';
import { GamePhase } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/state';
import { CheckProvidedEnergyEffect } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/effects/check-effects';
import { AddSpecialConditionsEffect, AfterDamageEffect, DiscardCardsEffect, HealTargetEffect, PutDamageEffect } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/effects/attack-effects';
import { PlayPokemonFromDeckEffect } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/effects/play-card-effects';
import { ChoosePokemonPrompt } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/choose-pokemon-prompt';
import { ShowCardsPrompt } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/show-cards-prompt';
import {
  COIN_FLIP_PROMPT, MULTIPLE_COIN_FLIPS_PROMPT, FLIP_UNTIL_TAILS_AND_COUNT_HEADS, DAMAGE_OPPONENT_POKEMON,
  THIS_POKEMON_DOES_DAMAGE_TO_ITSELF, DISCARD_SPECIFIC_ENERGY_FROM_THIS_POKEMON, SWITCH_ACTIVE_WITH_BENCHED,
  SWITCH_IN_OPPONENT_BENCHED_POKEMON, SWITCH_OUT_OPPONENT_ACTIVE_POKEMON, DRAW_CARDS, SHUFFLE_DECK, MOVE_CARD_TO,
  MOVE_CARDS, SHOW_CARDS_TO_PLAYER, USE_ABILITY_ONCE_PER_TURN, REMOVE_MARKER_AT_END_OF_TURN, IS_ABILITY_BLOCKED,
  ADD_SPECIAL_CONDITIONS_TO_PLAYER_ACTIVE,
} from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/prefabs/prefabs';
import {
  DEFENDING_POKEMON_CANNOT_ATTACK, FLIP_COIN_IF_HEADS_DEFENDING_POKEMON_CANNOT_ATTACK, BLOCK_RETREAT,
  DEFENDING_POKEMON_DOES_LESS_DAMAGE, THIS_POKEMON_TAKES_LESS_DAMAGE_FROM_ATTACKS_DURING_OPPONENTS_NEXT_TURN,
  FLIP_COIN_TO_PREVENT_DAMAGE_DURING_OPPONENTS_NEXT_TURN, FLIP_COIN_TO_PREVENT_DAMAGE_AND_EFFECTS_DURING_OPPONENTS_NEXT_TURN,
  DEFENDING_POKEMON_FLIPS_COIN_TO_ATTACK, THIS_POKEMON_RETALIATES_ON_DAMAGE_DURING_OPPONENTS_NEXT_TURN,
  OPPONENT_CANNOT_PLAY_SUPPORTER_CARDS,
} from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/prefabs/effect-of-attack-prefabs';

// ------------------------------------------------------------------ small utils

/** 2.1.0: random int in [0, n). Uses the engine's Math.random (the host seeds/overrides it if needed). */
export function randomInt(n: number): number {
  return Math.floor(Math.random() * n);
}

/** All of a player's Pokémon in play (Active first). */
export function inPlay(player: Player): PokemonCardList[] {
  const out: PokemonCardList[] = [];
  if (player.active.getPokemonCard()) out.push(player.active);
  for (const b of player.bench) if (b.getPokemonCard()) out.push(b);
  return out;
}

export function benched(player: Player): PokemonCardList[] {
  return player.bench.filter(b => b.getPokemonCard() !== undefined);
}

export function isType(list: PokemonCardList, type: CardType): boolean {
  const c = list.getPokemonCard();
  return !!c && c.cardType.includes(type);
}

/** Energy cards attached to a Pokémon with what they provide. */
export function energyMap(store: StoreLike, state: State, player: Player, list: PokemonCardList) {
  const check = new CheckProvidedEnergyEffect(player, list);
  store.reduceEffect(state, check);
  return check.energyMap;
}

export function energyCount(store: StoreLike, state: State, player: Player, list: PokemonCardList, type?: CardType): number {
  let n = 0;
  for (const e of energyMap(store, state, player, list)) {
    for (const p of e.provides) if (type === undefined || p === type || p === CardType.ANY) n++;
  }
  return n;
}

// ------------------------------------------------------------------ damage modifiers (on AttackEffect)

/** "Flip N coins. This attack does X damage for each heads." */
export function coinsDamage(store: StoreLike, state: State, effect: AttackEffect, coins: number, per: number): State {
  return MULTIPLE_COIN_FLIPS_PROMPT(store, state, effect.player, coins, results => {
    effect.damage = results.filter(r => r).length * per;
  });
}

/** "Flip a coin until you get tails. This attack does X [more] damage for each heads." */
export function untilTailsDamage(store: StoreLike, state: State, effect: AttackEffect, per: number, more: boolean): State {
  const base = more ? effect.damage : 0;
  return FLIP_UNTIL_TAILS_AND_COUNT_HEADS(store, state, effect.player, heads => {
    effect.damage = base + heads * per;
  });
}

/** "Flip a coin. If heads, this attack does X more damage." */
export function headsMore(store: StoreLike, state: State, effect: AttackEffect, more: number): State {
  return COIN_FLIP_PROMPT(store, state, effect.player, heads => {
    if (heads) effect.damage += more;
  });
}

/** "Flip a coin. If heads, this attack does X more damage. If tails, this Pokémon also does Y damage to itself." */
export function headsMoreElseSelfDamage(store: StoreLike, state: State, effect: AttackEffect, more: number, self: number): State {
  return COIN_FLIP_PROMPT(store, state, effect.player, heads => {
    if (heads) effect.damage += more;
    else THIS_POKEMON_DOES_DAMAGE_TO_ITSELF(store, state, effect, self);
  });
}

/** "Flip N coins. If all of them are heads, this attack does X more damage." */
export function allHeadsMore(store: StoreLike, state: State, effect: AttackEffect, coins: number, more: number): State {
  return MULTIPLE_COIN_FLIPS_PROMPT(store, state, effect.player, coins, results => {
    if (results.every(r => r)) effect.damage += more;
  });
}

/** "Flip a coin. If tails, this attack does nothing." */
export function tailsNothing(store: StoreLike, state: State, effect: AttackEffect): State {
  return COIN_FLIP_PROMPT(store, state, effect.player, heads => {
    if (!heads) effect.damage = 0;
  });
}

/** "Flip a coin for each Energy attached to this Pokémon. This attack does X damage for each heads." */
export function energyCoinsDamage(store: StoreLike, state: State, effect: AttackEffect, per: number): State {
  const n = energyCount(store, state, effect.player, effect.source);
  if (n <= 0) { effect.damage = 0; return state; }
  return coinsDamage(store, state, effect, n, per);
}

/** "If this Pokémon has at least N extra {T} Energy attached, this attack does X more damage." */
export function extraEnergyMore(store: StoreLike, state: State, effect: AttackEffect, type: CardType, count: number, more: number): State {
  const map = energyMap(store, state, effect.player, effect.source);
  const cost = [...effect.attack.cost, ...Array(count).fill(type)];
  if (StateUtils.checkEnoughEnergy(map, cost)) effect.damage += more;
  return state;
}

/** Adds X damage when cond holds (pair with the condition helpers below). */
export function moreIf(effect: AttackEffect, cond: boolean, more: number): void {
  if (cond) effect.damage += more;
}

export function selfDamaged(effect: AttackEffect): boolean {
  return effect.source.damage > 0;
}

export function oppActiveDamaged(effect: AttackEffect): boolean {
  return effect.opponent.active.damage > 0;
}

export function oppActiveHas(effect: AttackEffect, sc: SpecialCondition): boolean {
  return effect.opponent.active.specialConditions.includes(sc);
}

export function oppActiveEvolution(effect: AttackEffect): boolean {
  const c = effect.opponent.active.getPokemonCard();
  return !!c && c.stage !== Stage.BASIC;
}

export function oppActiveEx(effect: AttackEffect): boolean {
  const c = effect.opponent.active.getPokemonCard();
  return !!c && c.hasTag(CardTag.POKEMON_ex);
}

export function selfHasTool(effect: AttackEffect): boolean {
  return effect.source.tools.length > 0;
}

export function hasBenchedNamed(player: Player, name: string): boolean {
  return benched(player).some(b => b.getPokemonCard()!.name === name);
}

/** "If this Pokémon evolved during this turn" */
export function selfEvolvedThisTurn(state: State, effect: AttackEffect): boolean {
  return effect.source.getPokemons().length > 1 && effect.source.pokemonPlayedTurn === state.turn;
}

/** "This attack does X more damage for each Energy attached to your opponent's Active Pokémon." */
export function perOppActiveEnergyMore(store: StoreLike, state: State, effect: AttackEffect, per: number): State {
  effect.damage += per * energyCount(store, state, effect.opponent, effect.opponent.active);
  return state;
}

/** "This attack does X more damage for each of your opponent's Benched Pokémon." */
export function perOppBenchMore(effect: AttackEffect, per: number): void {
  effect.damage += per * benched(effect.opponent).length;
}

/** "This attack does X damage for each of your Benched [{T}] Pokémon." (replaces the base damage) */
export function perOwnBenchDamage(effect: AttackEffect, per: number, type?: CardType): void {
  const n = benched(effect.player).filter(b => type === undefined || isType(b, type)).length;
  effect.damage = per * n;
}

/** "This attack does X more damage for each of your Benched <name>." */
export function perOwnBenchNamedMore(effect: AttackEffect, name: string, per: number): void {
  effect.damage += per * benched(effect.player).filter(b => b.getPokemonCard()!.name === name).length;
}

/** "This attack does more damage equal to the damage this Pokémon has on it." */
export function selfDamageMore(effect: AttackEffect): void {
  effect.damage += effect.source.damage;
}

/** "This attack does damage to your opponent's Active Pokémon equal to the damage this Pokémon has on it." */
export function selfDamageAsDamage(effect: AttackEffect): void {
  effect.damage = effect.source.damage;
}

// ------------------------------------------------------------------ healing

/** "Heal X damage from this Pokémon." */
export function healSelf(store: StoreLike, state: State, effect: AttackEffect, amount: number): State {
  const heal = new HealTargetEffect(effect, amount);
  heal.target = effect.source;
  return store.reduceEffect(state, heal);
}

/** "Flip a coin. If heads, heal X damage from this Pokémon." */
export function healSelfOnHeads(store: StoreLike, state: State, effect: AttackEffect, amount: number): State {
  return COIN_FLIP_PROMPT(store, state, effect.player, heads => {
    if (heads) healSelf(store, state, effect, amount);
  });
}

/** "Heal X damage from each of your Pokémon." (attack, ability or trainer) */
export function healAll(store: StoreLike, state: State, player: Player, amount: number): State {
  for (const list of inPlay(player)) {
    if (list.damage > 0) store.reduceEffect(state, new HealEffect(player, list, amount));
  }
  return state;
}

/** "Heal X damage from 1 of your [{T}] Pokémon." (trainer: throws CANNOT_PLAY_THIS_CARD when nothing to heal) */
export function healOne(store: StoreLike, state: State, player: Player, amount: number, type?: CardType): State {
  const blocked: CardTarget[] = [];
  let any = false;
  player.forEachPokemon(PlayerType.BOTTOM_PLAYER, (list, card, target) => {
    if (list.damage > 0 && (type === undefined || card.cardType.includes(type))) any = true;
    else blocked.push(target);
  });
  if (!any) throw new GameError(GameMessage.CANNOT_PLAY_THIS_CARD);
  return store.prompt(state, new ChoosePokemonPrompt(player.id, GameMessage.CHOOSE_POKEMON_TO_HEAL, PlayerType.BOTTOM_PLAYER,
    [SlotType.ACTIVE, SlotType.BENCH], { allowCancel: false, blocked }), targets => {
    for (const t of targets || []) store.reduceEffect(state, new HealEffect(player, t, amount));
  });
}

// ------------------------------------------------------------------ energy

/** "Discard N {T} Energy from this Pokémon." (type COLORLESS = any Energy) */
export function discardEnergySelf(store: StoreLike, state: State, effect: AttackEffect, type: CardType, count: number): State {
  const map = energyMap(store, state, effect.player, effect.source);
  if (map.length === 0) return state;
  DISCARD_SPECIFIC_ENERGY_FROM_THIS_POKEMON(store, state, effect, Array(count).fill(type));
  return state;
}

/** "Discard all Energy from this Pokémon." */
export function discardAllEnergySelf(store: StoreLike, state: State, effect: AttackEffect): State {
  const cards = effect.source.cards.filter(c => c instanceof EnergyCard);
  if (cards.length === 0) return state;
  const discard = new DiscardCardsEffect(effect, cards);
  discard.target = effect.source;
  return store.reduceEffect(state, discard);
}

/** "Discard a random Energy from your opponent's Active Pokémon." */
export function discardRandomEnergyOppActive(store: StoreLike, state: State, effect: AttackEffect): State {
  const cards = effect.opponent.active.cards.filter(c => c instanceof EnergyCard);
  if (cards.length === 0) return state;
  const discard = new DiscardCardsEffect(effect, [cards[randomInt(cards.length)]]);
  discard.target = effect.opponent.active;
  return store.reduceEffect(state, discard);
}

// ------------------------------------------------------------------ special conditions

/** "Your opponent's Active Pokémon is now <conditions>." */
export function condition(store: StoreLike, state: State, effect: AttackEffect, conditions: SpecialCondition[]): State {
  return store.reduceEffect(state, new AddSpecialConditionsEffect(effect, conditions));
}

/** "Flip a coin. If heads, your opponent's Active Pokémon is now <conditions>." */
export function conditionOnHeads(store: StoreLike, state: State, effect: AttackEffect, conditions: SpecialCondition[]): State {
  return COIN_FLIP_PROMPT(store, state, effect.player, heads => {
    if (heads) condition(store, state, effect, conditions);
  });
}

/** "This Pokémon is now <conditions>." */
export function selfCondition(store: StoreLike, state: State, effect: AttackEffect, conditions: SpecialCondition[]): State {
  const add = new AddSpecialConditionsEffect(effect, conditions);
  add.target = effect.source;
  return store.reduceEffect(state, add);
}

// ------------------------------------------------------------------ extra damage

/** "This Pokémon also does X damage to itself." */
export function selfDamage(store: StoreLike, state: State, effect: AttackEffect, amount: number): State {
  return THIS_POKEMON_DOES_DAMAGE_TO_ITSELF(store, state, effect, amount);
}

/** "This attack also does X damage to each of your opponent's Benched Pokémon." */
export function damageEachOppBench(store: StoreLike, state: State, effect: AttackEffect, amount: number): State {
  for (const b of benched(effect.opponent)) {
    const put = new PutDamageEffect(effect, amount);
    put.target = b;
    store.reduceEffect(state, put);
  }
  return state;
}

function chooseAndDamage(store: StoreLike, state: State, effect: AttackEffect, amount: number, slots: SlotType[],
  owner: PlayerType): State {
  const side = owner === PlayerType.TOP_PLAYER ? effect.opponent : effect.player;
  const any = slots.includes(SlotType.ACTIVE) ? inPlay(side).length > 0 : benched(side).length > 0;
  if (!any) return state;
  return store.prompt(state, new ChoosePokemonPrompt(effect.player.id, GameMessage.CHOOSE_POKEMON_TO_DAMAGE, owner, slots,
    { min: 1, max: 1, allowCancel: false }), selected => {
    const targets = selected || [];
    if (owner === PlayerType.TOP_PLAYER) {
      DAMAGE_OPPONENT_POKEMON(store, state, effect, amount, targets);
    } else {
      for (const t of targets) {
        const put = new PutDamageEffect(effect, amount);
        put.target = t;
        store.reduceEffect(state, put);
      }
    }
  });
}

/** "This attack [also] does X damage to 1 of your opponent's Benched Pokémon." */
export function damageOneOppBench(store: StoreLike, state: State, effect: AttackEffect, amount: number): State {
  return chooseAndDamage(store, state, effect, amount, [SlotType.BENCH], PlayerType.TOP_PLAYER);
}

/** "This attack does X damage to 1 of your opponent's Pokémon." (Active: Weakness applies) */
export function damageOneOpp(store: StoreLike, state: State, effect: AttackEffect, amount: number): State {
  return chooseAndDamage(store, state, effect, amount, [SlotType.ACTIVE, SlotType.BENCH], PlayerType.TOP_PLAYER);
}

/** "This attack also does X damage to 1 of your [Benched] Pokémon." */
export function damageOneOwn(store: StoreLike, state: State, effect: AttackEffect, amount: number, benchOnly: boolean): State {
  return chooseAndDamage(store, state, effect, amount, benchOnly ? [SlotType.BENCH] : [SlotType.ACTIVE, SlotType.BENCH],
    PlayerType.BOTTOM_PLAYER);
}

/** "1 of your opponent's Pokémon is chosen at random N times. For each time a Pokémon was chosen, do X damage to it." */
export function randomHitsOpp(store: StoreLike, state: State, effect: AttackEffect, times: number, amount: number): State {
  const targets = inPlay(effect.opponent);
  if (targets.length === 0) return state;
  const hits = new Map<PokemonCardList, number>();
  for (let i = 0; i < times; i++) {
    const t = targets[randomInt(targets.length)];
    hits.set(t, (hits.get(t) || 0) + 1);
  }
  hits.forEach((n, t) => DAMAGE_OPPONENT_POKEMON(store, state, effect, amount * n, [t]));
  return state;
}

// ------------------------------------------------------------------ switching (call on AfterAttackEffect for attacks)

/** "Switch this Pokémon with 1 of your Benched Pokémon." */
export function switchSelf(store: StoreLike, state: State, player: Player): State {
  SWITCH_ACTIVE_WITH_BENCHED(store, state, player);
  return state;
}

/** "Switch out your opponent's Active Pokémon to the Bench. (Your opponent chooses the new Active Pokémon.)" */
export function switchOutOpp(store: StoreLike, state: State, player: Player): State {
  return SWITCH_OUT_OPPONENT_ACTIVE_POKEMON(store, state, player);
}

/** "Switch in 1 of your opponent's Benched Pokémon to the Active Spot." */
export function gustOpp(store: StoreLike, state: State, player: Player): State {
  return SWITCH_IN_OPPONENT_BENCHED_POKEMON(store, state, player);
}

export function gustOppOnHeads(store: StoreLike, state: State, player: Player): State {
  return COIN_FLIP_PROMPT(store, state, player, heads => {
    if (heads) gustOpp(store, state, player);
  });
}

// ------------------------------------------------------------------ cards

/**
 * "Draw N cards." (stops at the Pocket hand limit of 10)
 * 2.1.0: `exclude` is the Trainer being played: vendor moves a Supporter out of the hand only after its own
 * reduceEffect ran, so it must not count against the limit.
 */
export function draw(store: StoreLike, state: State, player: Player, count: number, exclude?: Card): State {
  const inHand = player.hand.cards.filter(c => c !== exclude).length;
  const room = Math.max(0, 10 - inHand);
  return DRAW_CARDS(store, state, player, Math.min(count, room));
}

/** "Put a random <filter> from your deck into your hand." (shows it to the opponent, shuffles) */
export function randomFromDeckToHand(store: StoreLike, state: State, player: Player, filter: (c: Card) => boolean): State {
  const matches = player.deck.cards.filter(filter);
  if (matches.length > 0) {
    const card = matches[randomInt(matches.length)];
    SHOW_CARDS_TO_PLAYER(store, state, StateUtils.getOpponent(state, player), [card]);
    MOVE_CARD_TO(state, card, player.hand);
  }
  SHUFFLE_DECK(store, state, player);
  return state;
}

/** "Put 1 random <filter> from your deck onto your Bench." */
export function randomFromDeckToBench(store: StoreLike, state: State, player: Player, filter: (c: Card) => boolean): State {
  const slot = player.bench.find(b => b.cards.length === 0);
  const matches = player.deck.cards.filter(c => c instanceof PokemonCard && filter(c));
  if (slot && matches.length > 0) {
    const card = matches[randomInt(matches.length)] as PokemonCard;
    store.reduceEffect(state, new PlayPokemonFromDeckEffect(player, card, slot));
  }
  SHUFFLE_DECK(store, state, player);
  return state;
}

export function isPokemon(c: Card): boolean {
  return c.superType === SuperType.POKEMON;
}

export function isBasicPokemon(c: Card): boolean {
  return c instanceof PokemonCard && c.stage === Stage.BASIC;
}

export function isTypePokemon(type: CardType): (c: Card) => boolean {
  return c => c instanceof PokemonCard && c.cardType.includes(type);
}

export function isNamed(name: string): (c: Card) => boolean {
  return c => c.name === name;
}

/** "Your opponent reveals their hand." */
export function revealOppHand(store: StoreLike, state: State, player: Player): State {
  const opponent = StateUtils.getOpponent(state, player);
  if (opponent.hand.cards.length === 0) return state;
  return store.prompt(state, new ShowCardsPrompt(player.id, GameMessage.CARDS_SHOWED_BY_EFFECT, opponent.hand.cards), () => {});
}

/** "Look at the top N cards of your deck." */
export function lookTop(store: StoreLike, state: State, player: Player, count: number): State {
  const cards = player.deck.cards.slice(0, count);
  if (cards.length === 0) return state;
  return store.prompt(state, new ShowCardsPrompt(player.id, GameMessage.CARDS_SHOWED_BY_EFFECT, cards), () => {});
}

/** "Discard a random card from your opponent's hand." */
export function discardRandomOppHand(store: StoreLike, state: State, player: Player): State {
  const opponent = StateUtils.getOpponent(state, player);
  if (opponent.hand.cards.length === 0) return state;
  const card = opponent.hand.cards[randomInt(opponent.hand.cards.length)];
  MOVE_CARDS(store, state, opponent.hand, opponent.discard, { cards: [card] });
  return state;
}

// ------------------------------------------------------------------ next-turn effects (on AttackEffect)

export function defendingCantAttack(store: StoreLike, state: State, effect: AttackEffect, source: Card): State {
  return DEFENDING_POKEMON_CANNOT_ATTACK(store, state, effect, source);
}

export function defendingCantAttackOnHeads(store: StoreLike, state: State, effect: AttackEffect, source: Card): State {
  return FLIP_COIN_IF_HEADS_DEFENDING_POKEMON_CANNOT_ATTACK(store, state, effect, source);
}

export function defendingCantRetreat(store: StoreLike, state: State, effect: AttackEffect, source: Card): State {
  return BLOCK_RETREAT(store, state, effect, source);
}

export function defendingDoesLess(store: StoreLike, state: State, effect: AttackEffect, source: Card, amount: number): State {
  return DEFENDING_POKEMON_DOES_LESS_DAMAGE(store, state, effect, source, amount);
}

export function selfTakesLess(store: StoreLike, state: State, effect: AttackEffect, amount: number): State {
  return THIS_POKEMON_TAKES_LESS_DAMAGE_FROM_ATTACKS_DURING_OPPONENTS_NEXT_TURN(store, state, effect, amount);
}

export function preventDamageOnHeads(store: StoreLike, state: State, effect: AttackEffect, source: Card, effectsToo: boolean): State {
  return effectsToo
    ? FLIP_COIN_TO_PREVENT_DAMAGE_AND_EFFECTS_DURING_OPPONENTS_NEXT_TURN(store, state, effect, source)
    : FLIP_COIN_TO_PREVENT_DAMAGE_DURING_OPPONENTS_NEXT_TURN(store, state, effect, source);
}

export function defendingFlipsToAttack(store: StoreLike, state: State, effect: AttackEffect, source: Card): State {
  return DEFENDING_POKEMON_FLIPS_COIN_TO_ATTACK(store, state, effect, source, 1);
}

export function retaliate(store: StoreLike, state: State, effect: AttackEffect, source: Card, amount: number): State {
  return THIS_POKEMON_RETALIATES_ON_DAMAGE_DURING_OPPONENTS_NEXT_TURN(store, state, effect, source, { damage: amount });
}

export function oppNoSupporters(store: StoreLike, state: State, effect: AttackEffect, source: Card): State {
  return OPPONENT_CANNOT_PLAY_SUPPORTER_CARDS(store, state, effect, source);
}

// ------------------------------------------------------------------ generic coin / misc

/** "Flip a coin. If heads, <then>." */
export function onHeads(store: StoreLike, state: State, player: Player, then: () => void): State {
  return COIN_FLIP_PROMPT(store, state, player, heads => {
    if (heads) then();
  });
}

/** "Your opponent shuffles their hand into their deck and draws N cards." */
export function oppShuffleHandDraw(store: StoreLike, state: State, player: Player, count: number): State {
  const opponent = StateUtils.getOpponent(state, player);
  if (opponent.hand.cards.length > 0) MOVE_CARDS(store, state, opponent.hand, opponent.deck, { cards: opponent.hand.cards.slice() });
  SHUFFLE_DECK(store, state, opponent);
  return draw(store, state, opponent, count);
}

// ------------------------------------------------------------------ abilities

/**
 * "Once during your turn" guard for an activated Ability (throws POWER_ALREADY_USED). Pair it with
 * abilityTurnEnd(effect, marker, this) at the top of reduceEffect.
 */
export function abilityOnce(effect: PowerEffect, marker: string, card: Card): void {
  USE_ABILITY_ONCE_PER_TURN(effect.player, marker, card);
}

export function abilityTurnEnd(effect: Effect, marker: string, card: Card): void {
  REMOVE_MARKER_AT_END_OF_TURN(effect, marker, card);
}

/** "This Pokémon takes -X damage from attacks." (passive Ability) */
export function passiveTakesLess(store: StoreLike, state: State, effect: Effect, card: PokemonCard, amount: number): State {
  if (effect instanceof PutDamageEffect && effect.target.getPokemonCard() === card && state.phase === GamePhase.ATTACK) {
    const owner = StateUtils.findOwner(state, effect.target);
    if (owner === effect.player) return state;
    if (IS_ABILITY_BLOCKED(store, state, owner, card)) return state;
    effect.damage = Math.max(0, effect.damage - amount);
  }
  return state;
}

/**
 * "If this Pokémon is in the Active Spot and is damaged by an attack from your opponent's Pokémon, do X damage to the
 * Attacking Pokémon." (passive Ability)
 */
export function passiveRetaliate(store: StoreLike, state: State, effect: Effect, card: PokemonCard, amount: number): State {
  if (effect instanceof AfterDamageEffect && effect.target.getPokemonCard() === card && effect.damage > 0
    && state.phase === GamePhase.ATTACK) {
    const owner = StateUtils.findOwner(state, effect.target);
    if (owner === effect.player || owner.active !== effect.target) return state;
    if (IS_ABILITY_BLOCKED(store, state, owner, card)) return state;
    effect.source.damage += amount;
  }
  return state;
}

/** Ability: "your opponent's Active Pokémon is now <conditions>." */
export function abilityConditionOpp(store: StoreLike, state: State, player: Player, card: Card, conditions: SpecialCondition[]): State {
  ADD_SPECIAL_CONDITIONS_TO_PLAYER_ACTIVE(store, state, StateUtils.getOpponent(state, player), card, conditions);
  return state;
}
