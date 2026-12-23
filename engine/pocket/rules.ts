/*
 * 2.1.0: TCG Pocket rule constants shared by the bridge, formats.ts, ProAi and the Pocket card effects.
 * The vendored engine keeps its own copies of the few numbers it needs (bench 3, 3 point slots, hand cap 10),
 * all gated on Format.POCKET.
 */
import { CardType } from '../../../vendor/twinleafgg/ptcg-server/src/game/store/card/card-types';

export const POCKET_DECK_SIZE = 20;
export const POCKET_MAX_COPIES = 2;
export const POCKET_BENCH = 3;
export const POCKET_POINTS = 3;
export const POCKET_HAND_MAX = 10;
export const POCKET_TURN_LIMIT = 30;
export const POCKET_ZONE_MIN = 1;
export const POCKET_ZONE_MAX = 3;

/** 2.1.0: Energy Zone keys shared with Java (PocketRules.ZONE_TYPES) and deck JSON. */
export const ZONE_KEYS = ['grass', 'fire', 'water', 'lightning', 'psychic', 'fighting', 'darkness', 'metal'];

export const ZONE_KEY_TO_TYPE: { [key: string]: CardType } = {
  grass: CardType.GRASS,
  fire: CardType.FIRE,
  water: CardType.WATER,
  lightning: CardType.LIGHTNING,
  psychic: CardType.PSYCHIC,
  fighting: CardType.FIGHTING,
  darkness: CardType.DARK,
  metal: CardType.METAL
};

export const ZONE_TYPE_TO_KEY: { [type: number]: string } = {};
for (const k of ZONE_KEYS) ZONE_TYPE_TO_KEY[ZONE_KEY_TO_TYPE[k]] = k;

/** 2.1.0: zone key -> CardType (undefined for unknown keys). */
export function zoneType(key: string): CardType | undefined {
  return ZONE_KEY_TO_TYPE[String(key || '').toLowerCase()];
}

/** 2.1.0: CardType -> zone key ("" for NONE / Colorless / anything that is not a zone type). */
export function zoneKey(type: CardType): string {
  return ZONE_TYPE_TO_KEY[type] || '';
}

/** 2.1.0: fullName of the synthetic point marker that fills the 3 point slots (never shown, never in a deck). */
export const POCKET_POINT_NAME = 'Pocket Point PKT';
