/*
 * 2.1.0: Pocket Energy Zone helpers for card effects (Misty, Moltres ex, Gardevoir...) and the bridge.
 * The turn's own zone attachment is the vendor AttachZoneEnergyAction; attachFromZone() is the extra Energy that
 * card effects take "from your Energy Zone" and does NOT use the turn's attachment.
 */
import { State } from '../../../vendor/twinleafgg/ptcg-server/src/game/store/state/state';
import { Player } from '../../../vendor/twinleafgg/ptcg-server/src/game/store/state/player';
import { PokemonCardList } from '../../../vendor/twinleafgg/ptcg-server/src/game/store/state/pokemon-card-list';
import { EnergyCard } from '../../../vendor/twinleafgg/ptcg-server/src/game/store/card/energy-card';
import { CardType, Format, SuperType } from '../../../vendor/twinleafgg/ptcg-server/src/game/store/card/card-types';
import { StoreLike } from '../../../vendor/twinleafgg/ptcg-server/src/game/store/store-like';
import { GameLog } from '../../../vendor/twinleafgg/ptcg-server/src/game/game-message';
import { pocketZoneEnergyCard } from '../../../vendor/twinleafgg/ptcg-server/src/game/store/reducers/player-turn-reducer';

/** 2.1.0: whether the match runs Pocket rules. */
export function isPocket(state: State): boolean {
  return !!state && !!state.gameSettings && state.gameSettings.format === Format.POCKET;
}

/** 2.1.0: the player's Energy Zone types (empty outside Pocket). */
export function zoneTypes(player: Player): CardType[] {
  return player && Array.isArray(player.zoneTypes) ? player.zoneTypes.slice() : [];
}

/** 2.1.0: a fresh basic Energy of `type`, registered in the match (new card id), not placed anywhere yet. */
export function zoneEnergyCard(state: State, type: CardType): EnergyCard {
  return pocketZoneEnergyCard(state, type);
}

/**
 * 2.1.0: attaches `count` (default 1) fresh Energy of `type` from the Energy Zone to `target`. Extra Energy from a
 * card effect: it does not use (or need) the turn's zone attachment and does not touch zoneEnergy.
 */
export function attachFromZone(store: StoreLike, state: State, player: Player, target: PokemonCardList, type: CardType, count?: number): State {
  const n = count === undefined ? 1 : Math.max(0, Math.floor(count));
  const top = target.getPokemonCard();
  if (!top || n === 0) return state;
  for (let i = 0; i < n; i++) {
    const card = zoneEnergyCard(state, type);
    target.cards.push(card);
    if (card.superType === SuperType.ENERGY && !target.energies.cards.includes(card)) target.energies.cards.push(card);
    store.log(state, GameLog.LOG_PLAYER_ATTACHES_CARD, { name: player.name, card: card.name, pokemon: top.name });
  }
  return state;
}
