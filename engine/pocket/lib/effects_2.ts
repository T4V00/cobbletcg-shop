// 2.1.0: EFFECTS_2 helpers for the hand-written Pocket cards of todo.json batch 2 (Energy Zone attachments that fire the
// normal AttachEnergyEffect, own-Pokémon choice prompts, the Pocket fossil base class, Sweets Relay counting).
// Owned by EFFECTS_2; other card files may import it read-only.
import { State } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/state';
import { StoreLike } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/store-like';
import { Player } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/player';
import { PokemonCardList } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state/pokemon-card-list';
import { PokemonCard } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/pokemon-card';
import { TrainerCard } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/trainer-card';
import { CardType, CardTag, PokemonType, Stage, SuperType, TrainerType } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/card-types';
import { Power, PowerType, Attack, Weakness, Resistance } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/card/pokemon-types';
import { GameError } from '../../../../vendor/twinleafgg/ptcg-server/src/game/game-error';
import { GameLog, GameMessage } from '../../../../vendor/twinleafgg/ptcg-server/src/game/game-message';
import { PlayerType, SlotType, CardTarget } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/actions/play-card-action';
import { Effect } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/effects/effect';
import { AttackEffect, PowerEffect, RetreatEffect } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/effects/game-effects';
import { PlayItemEffect } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/effects/play-card-effects';
import { ChoosePokemonPrompt } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/prompts/choose-pokemon-prompt';
import { MOVE_CARDS } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/prefabs/prefabs';
import { StateUtils } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/state-utils';
import { pocketAttachZoneCard } from '../../../../vendor/twinleafgg/ptcg-server/src/game/store/reducers/player-turn-reducer';
import { attachFromZone, zoneEnergyCard } from '../zone';

/**
 * 2.1.0: "Take a {T} Energy from your Energy Zone and attach it to <target>." Fires the normal AttachEnergyEffect (like the
 * turn's zone attachment) so on-attach abilities such as Cresselia ex's Lunar Plumage apply. Does not use the turn's
 * attachment. Falls back to the plain zone.ts attach if the AttachEnergyEffect path is blocked.
 */
export function zoneAttach(store: StoreLike, state: State, player: Player, target: PokemonCardList, type: CardType): State {
  if (!target.getPokemonCard()) return state;
  const card = zoneEnergyCard(state, type);
  try {
    return pocketAttachZoneCard(store, state, player, card, target);
  } catch (e) {
    if (!(e instanceof GameError)) throw e;
    return attachFromZone(store, state, player, target, type, 1);
  }
}

/** 2.1.0: the player's in-play lists matching `filter` (Active first). */
export function ownLists(player: Player, slots: SlotType[], filter: (list: PokemonCardList, card: PokemonCard) => boolean): PokemonCardList[] {
  const out: PokemonCardList[] = [];
  if (slots.includes(SlotType.ACTIVE)) {
    const c = player.active.getPokemonCard();
    if (c && filter(player.active, c)) out.push(player.active);
  }
  if (slots.includes(SlotType.BENCH)) {
    for (const b of player.bench) {
      const c = b.getPokemonCard();
      if (c && filter(b, c)) out.push(b);
    }
  }
  return out;
}

/**
 * 2.1.0: lets the player choose `count` of their own Pokémon in `slots` that match `filter` (exactly
 * min(count, matches); nothing happens with no match) and calls `then` for each chosen list.
 */
export function chooseOwn(store: StoreLike, state: State, player: Player, slots: SlotType[], count: number,
  filter: (list: PokemonCardList, card: PokemonCard) => boolean, message: GameMessage,
  then: (list: PokemonCardList) => void): State {
  const ok = ownLists(player, slots, filter);
  if (ok.length === 0) return state;
  const n = Math.min(count, ok.length);
  if (ok.length === n) {
    ok.forEach(then);
    return state;
  }
  const blocked: CardTarget[] = [];
  player.forEachPokemon(PlayerType.BOTTOM_PLAYER, (list, card, target) => {
    if (!ok.includes(list)) blocked.push(target);
  });
  return store.prompt(state, new ChoosePokemonPrompt(player.id, message, PlayerType.BOTTOM_PLAYER, slots,
    { min: n, max: n, allowCancel: false, blocked }), selected => {
    for (const list of selected || []) then(list);
  });
}

/** 2.1.0: true when `list` belongs to a player and its top card is a {type} Pokémon. */
export function topIsType(list: PokemonCardList, type: CardType): boolean {
  const c = list.getPokemonCard();
  return !!c && Array.isArray(c.cardType) && c.cardType.includes(type);
}

// ------------------------------------------------------------------ Sweets Relay counter (Alcremie, Vanillite line)

/** 2.1.0: per-player count of Sweets Relay uses this game (plain number on the vendor Player, survives deepClone). */
export function sweetsRelayCount(player: Player): number {
  const n = (player as any).pocketSweetsRelay;
  return typeof n === 'number' ? n : 0;
}

/**
 * 2.1.0: counts a Sweets Relay use once per AttackEffect. Any card can call it from reduceEffect (it dedupes on the
 * effect object), so the count is right however many copies of the counting card are in the match.
 */
export function countSweetsRelay(effect: Effect): void {
  if (!(effect instanceof AttackEffect) || !effect.attack || effect.attack.name !== 'Sweets Relay') return;
  if ((effect as any).pocketSweetsCounted) return;
  (effect as any).pocketSweetsCounted = true;
  (effect.player as any).pocketSweetsRelay = sweetsRelayCount(effect.player) + 1;
}

// ------------------------------------------------------------------ Pocket fossils

/**
 * 2.1.0: Pocket fossil Item: "Play this card as if it were a 40-HP Basic {C} Pokémon. At any time during your turn, you
 * may discard this card from play. This card can't retreat."
 * It is a TrainerCard (played from the hand as an Item; never a starting Pokémon, never a Basic for deck rules). The
 * vendor's PokemonCardList.getPokemons() only special-cases older fossil names, so the instance switches its superType to
 * POKEMON when it is played and keeps it from then on (one-way: cards are shared between the real state and bot/backup
 * clones because deepClone ignores Card, so a per-state toggle would leak between them; catalog instances used for
 * cardsJson/detailsJson stay TRAINER). Evolutions match it by name (Kabuto evolvesFrom 'Dome Fossil').
 * 2.1.0: stage is BASIC like Helix Fossil and Old Amber (the card plays "as a Basic Pokémon", so Basic/Evolution checks
 * such as Victreebel's Fragrance Trap or Kangaskhan's +40 treat it as one). Setup, PlayBasicTactic and PE.isBasicPokemon
 * test `instanceof PokemonCard`, which this TrainerCard never is, so it is still never a starting Pokémon.
 */
export abstract class PocketFossilCard extends TrainerCard {
  protected _trainerType: TrainerType = TrainerType.ITEM;
  public superType: SuperType = SuperType.TRAINER;
  public stage: Stage = Stage.BASIC;
  public cardType: CardType[] = [CardType.COLORLESS];
  public cardTag: CardTag[] = [];
  public pokemonType: PokemonType = PokemonType.NORMAL;
  public evolvesFrom: string = '';
  public evolvesTo: string[] = [];
  public evolvesToStage: Stage[] = [];
  public evolvesFromBase: string[] = [];
  public archetype: CardType[] = [];
  public hp: number = 40;
  public weakness: Weakness[] = [];
  public resistance: Resistance[] = [];
  public retreat: CardType[] = [];
  public attacks: Attack[] = [];
  public tools: TrainerCard[] = [];
  public maxTools: number = 1;
  public movedToActiveThisTurn = false;
  public damageTakenLastTurn: number = 0;
  /** 2.1.0: the in-play "discard this card from play" action (a trainer ability, never ability-locked). */
  public powers: Power[] = [{
    name: 'Discard',
    powerType: PowerType.TRAINER_ABILITY,
    useWhenInPlay: true,
    exemptFromAbilityLock: true,
    text: 'At any time during your turn, you may discard this card from play.'
  }];

  public canPlay(_store: StoreLike, _state: State, player: Player): boolean {
    return player.bench.some(b => b.cards.length === 0);
  }

  private inPlayList(state: State): PokemonCardList | undefined {
    for (const p of state.players) {
      if (p.active.cards.includes(this)) return p.active;
      for (const b of p.bench) if (b.cards.includes(this)) return b;
    }
    return undefined;
  }

  public reduceEffect(store: StoreLike, state: State, effect: Effect): State {
    // 2.1.0: played from the hand onto the first empty Bench spot as a 40-HP {C} Pokémon (no TrainerEffect, no discard)
    if (effect instanceof PlayItemEffect && effect.trainerCard === this) {
      const player = effect.player;
      if (player.cannotPlayItemCards) throw new GameError(GameMessage.BLOCKED_BY_EFFECT);
      const slot = player.bench.find(b => b.cards.length === 0);
      if (!slot || !player.hand.cards.includes(this)) throw new GameError(GameMessage.CANNOT_PLAY_THIS_CARD);
      effect.preventDefault = true;
      this.superType = SuperType.POKEMON;
      player.hand.moveCardTo(this, slot);
      slot.pokemonPlayedTurn = state.turn;
      store.log(state, GameLog.LOG_PLAYER_PLAYS_BASIC_POKEMON, { name: player.name, card: this.name });
      return state;
    }

    if (effect instanceof PowerEffect && effect.card === (this as unknown as PokemonCard) && effect.power === this.powers[0]) {
      const player = effect.player;
      const list = this.inPlayList(state);
      if (!list || list.getPokemonCard() !== (this as unknown as PokemonCard)) throw new GameError(GameMessage.CANNOT_USE_POWER);
      const hasBench = player.bench.some(b => b.cards.length > 0 && b !== list);
      // never discard your last Pokémon in play
      if (list === player.active && !hasBench) throw new GameError(GameMessage.CANNOT_USE_POWER);
      const discard = () => {
        store.log(state, GameLog.LOG_PLAYER_DISCARDS_CARD, { name: player.name, card: this.name, effect: this.name });
        // the fossil's slot (on the Bench by now) goes to the discard pile
        const slot = this.inPlayList(state);
        if (slot) {
          MOVE_CARDS(store, state, slot, player.discard, { sourceCard: this });
          slot.clearEffects();
        }
      };
      if (list !== player.active) {
        discard();
        return state;
      }
      // 2.1.0: Active: the player chooses which Benched Pokémon replaces it (as Helix Fossil and Old Amber)
      return store.prompt(state, new ChoosePokemonPrompt(player.id, GameMessage.CHOOSE_NEW_ACTIVE_POKEMON,
        PlayerType.BOTTOM_PLAYER, [SlotType.BENCH], { min: 1, max: 1, allowCancel: false }), selected => {
        const target = (selected || [])[0];
        if (!target) return;
        player.switchPokemon(target, store, state);
        discard();
      });
    }

    if (effect instanceof RetreatEffect && effect.player.active.getPokemonCard() === (this as unknown as PokemonCard)) {
      throw new GameError(GameMessage.CANNOT_RETREAT);
    }
    return state;
  }
}

/** 2.1.0: owner of a card list (or undefined), safe for lists that are not in play. */
export function ownerOf(state: State, list: PokemonCardList): Player | undefined {
  try {
    return StateUtils.findOwner(state, list);
  } catch (e) {
    return undefined;
  }
}
