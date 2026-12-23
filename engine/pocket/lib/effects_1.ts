// 2.1.0: helpers for the EFFECTS_1 batch of hand-written Pocket cards (engine/pocket/gen/todo.json batch 1).
// Other batches may import these; the pattern library (pocket_effects.ts) stays the GENERATOR's.
import { State, GamePhase } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/state';
import { StoreLike } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/store-like';
import { Player } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/player';
import { PokemonCardList } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/pokemon-card-list';
import { Card } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/card';
import { PokemonCard } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/pokemon-card';
import { TrainerCard } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/trainer-card';
import { CardType, Stage, SuperType } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/card-types';
import { Attack } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/pokemon-types';
import { StateUtils } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state-utils';
import { GameError } from '../../../../vendor/twinleafgg/ptcg-server/src/game/game-error';
import { GameLog, GameMessage } from '../../../../vendor/twinleafgg/ptcg-server/src/game/game-message';
import { PlayerType, SlotType } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/actions/play-card-action';
import { Effect } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/effects/effect';
import { AttackEffect, RetreatEffect } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/effects/game-effects';
import { CheckAttackCostEffect } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/effects/check-effects';
import { PutDamageEffect } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/effects/attack-effects';
import { PlayItemEffect, PlayPokemonEffect } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/effects/play-card-effects';
import { ChoosePokemonPrompt } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/choose-pokemon-prompt';
import { MOVE_CARDS, WAS_POWER_USED } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/prefabs/prefabs';
import { COPY_ATTACK_FROM_POKEMON_LIST } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/prefabs/copy-attack-prefabs';
import { energyMap, inPlay } from './pocket_effects';

// ------------------------------------------------------------------ ownership

/** 2.1.0: the player that has `card` in play (Active or Bench, any stack position), or undefined. */
export function ownerInPlay(state: State, card: Card): Player | undefined {
  for (const p of state.players) {
    if (p.active.cards.includes(card)) return p;
    for (const b of p.bench) if (b.cards.includes(card)) return p;
  }
  return undefined;
}

/** 2.1.0: the in-play list whose top Pokémon is `card`, or undefined. */
export function listOf(state: State, card: Card): PokemonCardList | undefined {
  for (const p of state.players) {
    if (p.active.getPokemonCard() === card) return p.active;
    for (const b of p.bench) if (b.getPokemonCard() === card) return b;
  }
  return undefined;
}

/** 2.1.0: whether `player` has a Pokémon named one of `names` in play. */
export function hasInPlayNamed(player: Player, names: string[]): boolean {
  return inPlay(player).some(l => names.includes(l.getPokemonCard()!.name));
}

// ------------------------------------------------------------------ attacks

/** 2.1.0: whether `source` has the Energy for `attack` (cost after CheckAttackCostEffect modifiers). */
export function canPayAttack(store: StoreLike, state: State, player: Player, source: PokemonCardList, attack: Attack): boolean {
  const check = new CheckAttackCostEffect(player, attack);
  store.reduceEffect(state, check);
  return StateUtils.checkEnoughEnergy(energyMap(store, state, player, source), check.cost as CardType[]);
}

/**
 * 2.1.0: "Choose 1 of your opponent's Pokémon's attacks and use it as this attack. If this Pokémon doesn't have the
 * necessary Energy to use that attack, this attack does nothing." Attacks the copier cannot pay are blocked in the
 * prompt (choosing one would do nothing anyway); when none is payable the attack does nothing.
 */
export function copyOppAttackNeedingEnergy(store: StoreLike, state: State, effect: AttackEffect): State {
  const cards: PokemonCard[] = [];
  const blocked: { index: number; attack: string }[] = [];
  let payable = 0;
  for (const list of inPlay(effect.opponent)) {
    const card = list.getPokemonCard();
    if (!(card instanceof PokemonCard) || card.attacks.length === 0 || cards.includes(card)) continue;
    const index = cards.length;
    cards.push(card);
    for (const a of card.attacks) {
      if (a.copycatAttack === true || !canPayAttack(store, state, effect.player, effect.source, a)) {
        blocked.push({ index, attack: a.name });
      } else {
        payable++;
      }
    }
  }
  effect.damage = 0;
  if (payable === 0) return state;
  return COPY_ATTACK_FROM_POKEMON_LIST(store, state, effect, cards, { allowCancel: false, blocked });
}

// ------------------------------------------------------------------ "used <attack> during your last turn"

const LAST_TURN_PREFIX = 'POCKET_ATTACK_USED_';

/** 2.1.0: records that `player` used the attack `name` this turn (player-level marker keyed by turn number). */
export function markAttackUsed(state: State, player: Player, name: string): void {
  const prefix = LAST_TURN_PREFIX + name + '_T';
  // keep only this turn and the previous own turn
  player.marker.markers = player.marker.markers.filter(m => !m.name.startsWith(prefix)
    || Number(m.name.substring(prefix.length)) >= state.turn - 2);
  player.marker.addMarkerToState(prefix + state.turn);
}

/** 2.1.0: whether `player` used the attack `name` during their previous turn. */
export function usedAttackLastTurn(state: State, player: Player, name: string): boolean {
  return player.marker.hasMarker(LAST_TURN_PREFIX + name + '_T' + (state.turn - 2));
}

// ------------------------------------------------------------------ damage reduction

/** 2.1.0: on a PutDamageEffect from an opponent's attack against `owner`'s Pokémon, reduces it by `amount`. */
export function reduceAttackDamageTo(state: State, effect: Effect, owner: Player, amount: number): void {
  if (!(effect instanceof PutDamageEffect) || state.phase !== GamePhase.ATTACK) return;
  if (effect.player === owner) return;
  const targetOwner = StateUtils.findOwner(state, effect.target);
  if (targetOwner !== owner) return;
  effect.damage = Math.max(0, effect.damage - amount);
}

// ------------------------------------------------------------------ Pocket Fossils

/**
 * 2.1.0: Pocket Fossil items ("Play this card as if it were a 40-HP Basic {C} Pokémon. At any time during your turn,
 * you may discard this card from play. This card can't retreat."). twinleaf only treats a fixed list of Fossil names as
 * Pokémon in play (PokemonCardList.getPokemons checks superType or the name), so a Pocket Fossil flips its own
 * superType to POKEMON when it is played and keeps it (one-way, as PocketFossilCard). 2.1.0: it used to flip back to
 * TRAINER once it left play, but Card objects are shared between the real state and the AI's search clones (deepClone
 * skips Card), so a KO simulated in a clone turned the real in-play Fossil into a non-Pokémon (empty Active, the attack
 * on it stalled). Setup and Basic searches test `instanceof PokemonCard`, never this. Call fossilReduce() first in the
 * card's reduceEffect; the card must declare the Rare Fossil fields (stage, hp, cardType, weakness, retreat, attacks,
 * powers[0] = the discard TRAINER_ABILITY with isFossil).
 */
export function fossilReduce(card: TrainerCard, store: StoreLike, state: State, effect: Effect): State {
  const self = card as any;

  // play from hand onto an empty Bench slot
  if (effect instanceof PlayItemEffect && effect.trainerCard === card) {
    const player = effect.player;
    const slot = player.bench.find(b => b.cards.length === 0);
    if (!slot) throw new GameError(GameMessage.CANNOT_PLAY_THIS_CARD);
    const before = self.superType;
    self.superType = SuperType.POKEMON;
    try {
      store.reduceEffect(state, new PlayPokemonEffect(player, card as unknown as PokemonCard, slot));
    } catch (e) {
      self.superType = before;
      throw e;
    }
    if (!slot.cards.includes(card)) self.superType = before;
    // the item reducer that runs next finds the card no longer in hand and moves nothing (as twinleaf's Rare Fossil)
    return state;
  }

  // "At any time during your turn, you may discard this card from play."
  if (WAS_POWER_USED(effect, 0, card as unknown as PokemonCard)) {
    const player = effect.player;
    const list = listOf(state, card);
    if (!list || ownerInPlay(state, card) !== player) throw new GameError(GameMessage.CANNOT_USE_POWER);
    const discard = (from: PokemonCardList) => {
      store.log(state, GameLog.LOG_PLAYER_DISCARDS_CARD, { name: player.name, card: card.name, effect: card.name });
      MOVE_CARDS(store, state, from, player.discard, { cards: from.cards.slice(), sourceCard: card });
      from.clearEffects();
    };
    if (list !== player.active) {
      discard(list);
      return state;
    }
    // Active: a Benched Pokémon replaces it first (no bench = it cannot leave)
    if (!player.bench.some(b => b.cards.length > 0)) throw new GameError(GameMessage.CANNOT_USE_POWER);
    return store.prompt(state, new ChoosePokemonPrompt(player.id, GameMessage.CHOOSE_POKEMON_TO_SWITCH,
      PlayerType.BOTTOM_PLAYER, [SlotType.BENCH], { min: 1, max: 1, allowCancel: false }), selected => {
      const target = (selected || [])[0];
      if (!target) return;
      player.switchPokemon(target, store, state);
      const now = listOf(state, card);
      if (now) discard(now);
    });
  }

  // "This card can't retreat."
  if (effect instanceof RetreatEffect && effect.player.active.getPokemonCard() === (card as unknown as PokemonCard)) {
    throw new GameError(GameMessage.CANNOT_RETREAT);
  }
  return state;
}

/** 2.1.0: canPlay for a Pocket Fossil: an empty Bench slot is needed. */
export function fossilCanPlay(player: Player): boolean {
  return player.bench.some(b => b.cards.length === 0);
}

/** 2.1.0: Basic Pokémon cards only (a Pocket Fossil left in the discard pile is never one). */
export function isRealBasic(c: Card): boolean {
  return c instanceof PokemonCard && c.stage === Stage.BASIC;
}
