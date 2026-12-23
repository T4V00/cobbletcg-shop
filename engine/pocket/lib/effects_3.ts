// 2.1.0: EFFECTS_3 helpers for the hand-written Pocket cards of todo.json batch 3 (Moltres ex, Magneton, Koga,
// Budding Expeditioner, Lt. Surge, Vaporeon, Old Amber...). Owned by EFFECTS_3; other batches may import it.
import { State } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/state';
import { StoreLike } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/store-like';
import { Player } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/player';
import { PokemonCardList } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/pokemon-card-list';
import { CardList } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/card-list';
import { Card } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/card';
import { EnergyCard } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/energy-card';
import { CardType, SuperType } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/card-types';
import { GameError } from '../../../../vendor/twinleafgg/ptcg-server/src/game/game-error';
import { GameMessage } from '../../../../vendor/twinleafgg/ptcg-server/src/game/game-message';
import { PlayerType, SlotType, CardTarget } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/actions/play-card-action';
import { ChoosePokemonPrompt } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/choose-pokemon-prompt';
import { AttachEnergyPrompt } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/attach-energy-prompt';
import { StateUtils } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state-utils';
import { MOVE_POKEMON_OFF_BOARD } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/prefabs/prefabs';
import { zoneEnergyCard, attachFromZone } from '../zone';

/** 2.1.0: the Active/Bench slot holding `card` (as a Pokémon, energy or tool), or undefined when not in play. */
export function slotOf(state: State, card: Card): PokemonCardList | undefined {
  return StateUtils.findPokemonSlot(state, card);
}

/** 2.1.0: whether `list` holds a Pokémon of `type` on top. */
export function topIsType(list: PokemonCardList, type: CardType): boolean {
  const top = list.getPokemonCard();
  return !!top && top.cardType.includes(type);
}

/** 2.1.0: basic-style Energy cards attached to `list` that provide `type`. */
export function energiesOfType(list: PokemonCardList, type: CardType): EnergyCard[] {
  return list.cards.filter(c => c instanceof EnergyCard && c.provides.includes(type)) as EnergyCard[];
}

/** 2.1.0: benched slots (with a Pokémon) as targets, for prompt `blocked` lists. */
export function benchTarget(index: number): CardTarget {
  return { player: PlayerType.BOTTOM_PLAYER, slot: SlotType.BENCH, index };
}

/** 2.1.0: "Take a {T} Energy from your Energy Zone and attach it to this Pokémon." (attack/ability, extra Energy). */
export function zoneToSlot(store: StoreLike, state: State, player: Player, list: PokemonCardList | undefined, type: CardType, count = 1): State {
  if (!list || !list.getPokemonCard()) return state;
  return attachFromZone(store, state, player, list, type, count);
}

/**
 * 2.1.0: "Take N {T} Energy from your Energy Zone and attach it to your Benched {T} Pokémon in any way you like."
 * Fresh zone Energy is offered through an AttachEnergyPrompt restricted to Benched Pokémon of `type`.
 */
export function zoneToBenchedOfType(store: StoreLike, state: State, player: Player, type: CardType, count: number): State {
  if (count <= 0) return state;
  const blockedTo: CardTarget[] = [];
  let any = false;
  player.bench.forEach((b, i) => {
    if (b.getPokemonCard() && topIsType(b, type)) any = true;
    else blockedTo.push(benchTarget(i));
  });
  if (!any) return state;
  const pool = new CardList();
  for (let i = 0; i < count; i++) pool.cards.push(zoneEnergyCard(state, type));
  return store.prompt(state, new AttachEnergyPrompt(
    player.id, GameMessage.ATTACH_ENERGY_TO_BENCH, pool, PlayerType.BOTTOM_PLAYER, [SlotType.BENCH],
    { superType: SuperType.ENERGY }, { allowCancel: false, min: count, max: count, blockedTo },
  ), transfers => {
    for (const t of transfers || []) {
      const target = StateUtils.getTarget(state, player, t.to);
      if (!target || !target.getPokemonCard() || target.cards.includes(t.card)) continue;
      // 2.1.0: the prompt may hand back its own copy of the pool, so place the card directly (fresh zone Energy).
      const i = pool.cards.indexOf(t.card);
      if (i >= 0) pool.cards.splice(i, 1);
      target.cards.push(t.card);
      if (!target.energies.cards.includes(t.card)) target.energies.cards.push(t.card);
    }
  });
}

/**
 * 2.1.0: Supporter "Put your <names> in the Active Spot into your hand." The player first picks a Benched Pokémon as the
 * new Active; the Pokémon (all its evolution stages) goes to the hand, attached Energy/other cards are discarded.
 * Throws CANNOT_PLAY_THIS_CARD when the Active is not one of `names` or the Bench is empty.
 */
export function activeToHand(store: StoreLike, state: State, player: Player, names: string[], source: Card): State {
  const top = player.active.getPokemonCard();
  if (!top || !names.includes(top.name) || !player.bench.some(b => b.getPokemonCard() !== undefined)) {
    throw new GameError(GameMessage.CANNOT_PLAY_THIS_CARD);
  }
  return store.prompt(state, new ChoosePokemonPrompt(
    player.id, GameMessage.CHOOSE_NEW_ACTIVE_POKEMON, PlayerType.BOTTOM_PLAYER, [SlotType.BENCH],
    { allowCancel: false, min: 1, max: 1 },
  ), chosen => {
    const target = (chosen || [])[0];
    if (!target) return;
    const old = player.active;
    player.switchPokemon(target);
    MOVE_POKEMON_OFF_BOARD(store, state, old, { pokemonDestination: player.hand, attachedDestination: player.discard, sourceCard: source });
  });
}

/**
 * 2.1.0: "Discard this card from play" for a slot that may be the Active: the player picks the new Active first.
 * Throws CANNOT_USE_POWER when the slot is the Active and the Bench is empty.
 */
export function discardSlotFromPlay(store: StoreLike, state: State, player: Player, list: PokemonCardList, source: Card): State {
  const discard = (l: PokemonCardList) => MOVE_POKEMON_OFF_BOARD(store, state, l, { pokemonDestination: player.discard, sourceCard: source });
  if (list !== player.active) {
    discard(list);
    return state;
  }
  if (!player.bench.some(b => b.getPokemonCard() !== undefined)) {
    throw new GameError(GameMessage.CANNOT_USE_POWER);
  }
  return store.prompt(state, new ChoosePokemonPrompt(
    player.id, GameMessage.CHOOSE_NEW_ACTIVE_POKEMON, PlayerType.BOTTOM_PLAYER, [SlotType.BENCH],
    { allowCancel: false, min: 1, max: 1 },
  ), chosen => {
    const target = (chosen || [])[0];
    if (!target) return;
    player.switchPokemon(target);
    discard(list);
  });
}
