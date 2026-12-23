/*
 * 1.8.0: play formats (standard, expanded, unlimited, glc, retro) and the NPC deck pools.
 * Format rules are data: built-in defaults below, replaced at runtime by data/tcgshop/ptcg_formats/<id>.json
 * through loadFormats(json). Deck pools come from data/tcgshop/ptcg_decks/<format>/<id>.json through loadDeckPool(json).
 * Every exported function only reads the card catalogue (CardManager) and never touches a match.
 */
import { Card } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/card';
import { PokemonCard } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/pokemon-card';
import { EnergyCard } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/energy-card';
import { EnergyType } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/card-types';
import { CardManager } from '../../vendor/twinleafgg/ptcg-server/src/game/cards/card-manager';
// 2.1.0: Pocket format
import { Stage, CardType } from '../../vendor/twinleafgg/ptcg-server/src/game/store/card/card-types';
import { POCKET_DECK_SIZE, POCKET_MAX_COPIES, POCKET_ZONE_MAX, ZONE_KEYS, zoneType, zoneKey } from './pocket/rules';
import { POCKET_PRINTS } from './pocket/sets/prints';

/** 1.8.0: the format keys shared with Java (League, tables, tournaments). 2.1.0: + pocket. */
export const FORMAT_KEYS = ['standard', 'expanded', 'unlimited', 'glc', 'retro', 'pocket'];

/** 2.1.0: playable Pocket sets (Limitless codes used as the engine's Card.set). */
export const POCKET_SETS = ['A1', 'A1a', 'P-A'];

/** 2.1.0: a Pocket card (by set). Pocket cards are illegal in every paper format and paper cards in Pocket. */
export function isPocketCard(c: Card): boolean {
  return !!c && POCKET_SETS.includes(c.set);
}

/** 2.1.0: a generated Pocket card whose effects are not implemented yet (illegal in decks). */
export function isPocketStub(c: Card): boolean {
  return !!c && (c as any).pocketStub === true;
}

/** 1.8.0: one format (or one alternative pool of a format, see anyOf). */
export interface FormatDef {
  id: string;
  /** every printing is in the pool (bans still apply) */
  all?: boolean;
  /** set codes whose printings are in the pool */
  sets?: string[];
  /** when present, a printing also needs one of these regulation marks */
  marks?: string[];
  /** sets whose printings without a regulation mark count as legal (catalogue gaps in recent sets) */
  unmarkedSets?: string[];
  /** announced sets that are not legal yet */
  pending?: string[];
  /** banned printings, "SET NUMBER" */
  banned?: string[];
  /** banned by name (every printing) */
  bannedNames?: string[];
  /** inherit sets/marks/pending/bans from another format id */
  base?: string;
  singleton?: boolean;
  oneType?: boolean;
  noRuleBox?: boolean;
  noAceSpec?: boolean;
  /** legal when the whole deck fits ONE of these pools (retro: classic WotC or Standard 2025) */
  anyOf?: FormatDef[];
  /** 2.1.0: TCG Pocket rules (20 cards, 2 copies, no Energy cards, Pocket cards only) */
  pocket?: boolean;
}

const SV_MEG = ['SVI', 'PAL', 'OBF', 'MEW', 'PAR', 'PAF', 'TEF', 'TWM', 'SFA', 'SCR', 'SSP', 'PRE', 'JTG', 'DRI', 'BLK', 'WHT',
  'MEG', 'PFL', 'ASC', 'POR', 'CRI', 'PBL', 'DLR', '30C', 'MEP', 'M-P', 'MEE', 'SVE', 'SVP', 'SV-P', 'M7', 'M7a'];
const BW_TO_SWSH = ['BLW', 'BWP', 'EPO', 'NVI', 'NXD', 'DEX', 'DRX', 'DRV', 'BCR', 'PLS', 'PLF', 'PLB', 'LTR', 'KSS', 'TK5E', 'TK5Z',
  'XY', 'XYP', 'FLF', 'FFI', 'PHF', 'PRC', 'DCR', 'ROS', 'AOR', 'BKT', 'BKP', 'GEN', 'FCO', 'STS', 'EVO', 'TK6N', 'TK6S', 'TK7B',
  'TK8a', 'TK8O', 'TK9P', 'TK9S', 'TK10A', 'TK10L', 'SUM', 'SMP', 'SM10a', 'GRI', 'BUS', 'SLG', 'CIN', 'UPR', 'FLI', 'CES', 'DRM',
  'LOT', 'TEU', 'DET', 'UNB', 'UNM', 'HIF', 'CEC', 'SWSH', 'SSH', 'RCL', 'DAA', 'CPA', 'VIV', 'SHF', 'BST', 'CRE', 'EVS', 'CEL',
  'FST', 'BRS', 'ASR', 'PGO', 'LOR', 'SIT', 'CRZ'];
const PENDING = ['M7', 'M7a'];

/** 1.8.0: built-in defaults, identical to the shipped JSON files (Node tests work without loading them). */
const DEFAULTS: { [id: string]: FormatDef } = {
  standard: { id: 'standard', sets: SV_MEG, marks: ['H', 'I', 'J'], unmarkedSets: SV_MEG.slice(SV_MEG.indexOf('TEF')), pending: PENDING,
    banned: [], bannedNames: [] },
  expanded: {
    id: 'expanded', sets: BW_TO_SWSH.concat(SV_MEG), pending: PENDING,
    banned: ['NVI 67', 'DEX 110', 'FLI 83', 'SLG 45', 'SMP 85', 'FLF 23', 'UNB 78', 'UPR 114', 'DEX 62', 'ROS 77', 'ROS 77a',
      'ROS 106', 'LOT 90', 'LOT 91', 'CEC 83', 'EVS 83', 'EVS 185', 'EVS 186'],
    bannedNames: ['Chip-Chip Ice Axe', 'Delinquent', 'Forest of Giant Plants', 'Ghetsis', 'Hex Maniac', 'Island Challenge Amulet',
      'Jessie & James', 'Lt. Surge\'s Strategy', 'Lysandre\'s Trump Card', 'Puzzle of Time', 'Red Card', 'Reset Stamp', 'Scoop Up Net']
  },
  unlimited: { id: 'unlimited', all: true, banned: [], bannedNames: [] },
  glc: {
    id: 'glc', base: 'expanded', singleton: true, oneType: true, noRuleBox: true, noAceSpec: true,
    banned: ['CES 133', 'HIF SV85', 'SHF 21', 'VIV 50'],
    bannedNames: ['Pokémon Research Lab', 'Double Colorless Energy', 'Twin Energy']
  },
  retro: {
    id: 'retro', anyOf: [
      { id: 'retro_classic', sets: ['BS', 'JU', 'FO', 'TR', 'G1', 'G2', 'SI', 'N1', 'N2', 'N3', 'N4', 'LC', 'EX', 'AQ', 'SK', 'PR', 'BP'] },
      { id: 'retro_2025', sets: SV_MEG, marks: ['G', 'H', 'I'], pending: PENDING }
    ]
  },
  // 2.1.0: experimental TCG Pocket (A1, A1a, P-A)
  pocket: { id: 'pocket', pocket: true, sets: POCKET_SETS.slice(), banned: [], bannedNames: [] }
};

let defs: { [id: string]: FormatDef } = JSON.parse(JSON.stringify(DEFAULTS));
const legalKeys: { [id: string]: Set<string> } = {};

/**
 * 1.8.0: replaces format definitions: a JSON object {id: def}, an array of defs or one def. Unknown ids are added.
 * Returns the number of definitions read.
 */
export function loadFormats(json: string): number {
  const v = JSON.parse(json);
  const list: FormatDef[] = Array.isArray(v) ? v : v && v.id ? [v] : Object.values(v || {});
  let n = 0;
  for (const d of list) {
    if (!d || !d.id) continue;
    defs[d.id] = d;
    n++;
  }
  for (const k of Object.keys(legalKeys)) delete legalKeys[k];
  return n;
}

/** 1.8.0: back to the built-in definitions (tests). */
export function resetFormats(): void {
  defs = JSON.parse(JSON.stringify(DEFAULTS));
  for (const k of Object.keys(legalKeys)) delete legalKeys[k];
}

export function formatDef(id: string): FormatDef | undefined {
  return defs[id];
}

/** 1.8.0: the active definitions ({id: def}); builtIn = the defaults compiled into the engine. */
export function formatsJson(builtIn?: boolean): string {
  return JSON.stringify(builtIn ? DEFAULTS : defs);
}

// ------------------------------------------------------------------ card helpers

let byFull: { [f: string]: Card } | null = null;
let bySetNum: { [k: string]: Card } | null = null;

function index(): void {
  if (byFull) return;
  const all = CardManager.getInstance().getAllCards();
  if (!all.length) return; // catalogue not loaded yet (bridge init): do not cache an empty index
  const f: { [f: string]: Card } = {}, s: { [k: string]: Card } = {};
  for (const c of all) {
    f[c.fullName] = c;
    const k = c.set + ' ' + c.setNumber;
    if (!s[k]) s[k] = c;
  }
  byFull = f;
  bySetNum = s;
}

/** 1.8.0: catalogue card by full name, without the deep clone getCardByName makes. */
export function cardByFull(f: string): Card | undefined {
  index();
  return byFull ? byFull[f] : undefined;
}

/** 1.8.0: catalogue card by "SET NUMBER" (e.g. "TWM 130"). */
export function cardBySetNum(set: string, num: string): Card | undefined {
  index();
  return bySetNum ? bySetNum[set + ' ' + num] : undefined;
}

function isBasicEnergy(c: Card): boolean {
  return c instanceof EnergyCard && c.energyType === EnergyType.BASIC;
}

function tags(c: Card): string[] {
  return ((c as any).tags || []).map((t: any) => String(t));
}

const RULE_BOX = ['EX', 'GX', 'V', 'VMAX', 'VSTAR', 'V-UNION', 'ex', 'Radiant', 'Prism Star', 'Tag Team', 'Mega EX', 'Mega ex',
  'Break', 'Legend', 'Lv.X', 'Star'];

/**
 * Same card for the reprint rule: same name, same ACE SPEC / Prism Star status (Computer Search BS is not the BCR ACE SPEC)
 * and, for Pokémon, the same attack and ability names.
 */
function reprintKey(c: Card): string {
  const t = tags(c);
  const k = c.name + (t.includes('Ace Spec') ? '|ace' : '') + (t.includes('Prism Star') ? '|prism' : '');
  if (c instanceof PokemonCard) {
    return k + '|' + c.attacks.map(a => a.name).join(',') + '|' + c.powers.map(p => p.name).join(',');
  }
  return k;
}

function resolved(d: FormatDef): FormatDef {
  if (!d.base || !defs[d.base]) return d;
  const b = resolved(defs[d.base]);
  return {
    ...b, ...d, base: undefined,
    sets: d.sets || b.sets, marks: d.marks || b.marks, unmarkedSets: d.unmarkedSets || b.unmarkedSets, pending: d.pending || b.pending,
    all: d.all !== undefined ? d.all : b.all,
    banned: (b.banned || []).concat(d.banned || []), bannedNames: (b.bannedNames || []).concat(d.bannedNames || [])
  };
}

function printLegal(d: FormatDef, c: Card): boolean {
  if (d.all) return true;
  if (!d.sets || !d.sets.includes(c.set)) return false;
  if (d.pending && d.pending.includes(c.set)) return false;
  const mark = String((c as any).regulationMark || '');
  if (d.marks && !d.marks.includes(mark) && !(mark === '' && d.unmarkedSets && d.unmarkedSets.includes(c.set))) return false;
  return true;
}

function keysFor(d: FormatDef): Set<string> {
  let k = legalKeys[d.id];
  if (k) return k;
  k = new Set<string>();
  // 2.1.0: Pocket printings never make a paper card legal (and the other way round)
  for (const c of CardManager.getInstance().getAllCards()) if (isPocketCard(c) === !!d.pocket && printLegal(d, c)) k.add(reprintKey(c));
  legalKeys[d.id] = k;
  return k;
}

function label(c: Card): string {
  return c.name + ' (' + c.set + ' ' + c.setNumber + ')';
}

/** "" when the card can be in a deck of this (resolved) pool, else the problem code. */
function cardProblem(d: FormatDef, c: Card): string {
  // 2.1.0: the Pocket / paper boundary comes first
  if (d.pocket) {
    if (!isPocketCard(c)) return 'NOT_POCKET:' + c.name;
    if (isPocketStub(c)) return 'POCKET_STUB:' + c.name;
  } else if (isPocketCard(c)) return 'POCKET_ONLY:' + c.name;
  if ((d.banned || []).includes(c.set + ' ' + c.setNumber) || (d.bannedNames || []).includes(c.name)) return 'BANNED:' + label(c);
  if (isBasicEnergy(c)) return '';
  if (printLegal(d, c) || keysFor(d).has(reprintKey(c))) return '';
  return 'NOT_LEGAL:' + label(c);
}

function poolProblem(d0: FormatDef, cards: Card[]): string {
  const d = resolved(d0);
  for (const c of cards) {
    const p = cardProblem(d, c);
    if (p) return p;
  }
  if (d.noRuleBox || d.noAceSpec) {
    for (const c of cards) {
      const t = tags(c);
      if (d.noAceSpec && t.includes('Ace Spec')) return 'GLC_ACE_SPEC:' + c.name;
      if (d.noRuleBox && c instanceof PokemonCard && t.some(x => RULE_BOX.includes(x))) return 'GLC_RULE_BOX:' + c.name;
    }
  }
  if (d.singleton) {
    const seen = new Set<string>();
    for (const c of cards) {
      if (isBasicEnergy(c)) continue;
      if (seen.has(c.name)) return 'GLC_SINGLETON:' + c.name;
      seen.add(c.name);
    }
  }
  if (d.oneType) {
    let common: number[] | null = null;
    for (const c of cards) {
      if (!(c instanceof PokemonCard)) continue;
      const ct: any = (c as any).cardType;
      const types: number[] = Array.isArray(ct) ? ct : [ct];
      common = common === null ? types.slice() : common.filter(t => types.includes(t));
      if (common.length === 0) return 'GLC_ONE_TYPE:' + c.name;
    }
  }
  return '';
}

/**
 * 1.8.0: format-specific problem of a deck that already passed the base rules ("" = legal).
 * Codes: UNKNOWN_FORMAT, UNKNOWN_CARD, NOT_LEGAL, BANNED, GLC_SINGLETON, GLC_ONE_TYPE, GLC_RULE_BOX, GLC_ACE_SPEC.
 */
export function formatProblem(deck: string[], format: string): string {
  const d = defs[format];
  if (!d) return 'UNKNOWN_FORMAT:' + format;
  if (d.pocket) return pocketDeckProblem(deck); // 2.1.0: Pocket has its own base rules
  const cards: Card[] = [];
  for (const f of deck) {
    const c = cardByFull(f);
    if (!c) return 'UNKNOWN_CARD:' + f;
    cards.push(c);
  }
  if (d.anyOf && d.anyOf.length) {
    // legal if one pool fits; otherwise report the pool the deck is closest to (fewest illegal cards)
    let best = '', bestBad = Infinity;
    for (const sub of d.anyOf) {
      const p = poolProblem(sub, cards);
      if (!p) return '';
      const r = resolved(sub);
      const bad = cards.filter(c => cardProblem(r, c) !== '').length;
      if (bad < bestBad) { bestBad = bad; best = p; }
    }
    return best;
  }
  return poolProblem(d, cards);
}

/** 1.8.0: whether one card can be played in a format at all (deck builder badges). */
export function cardLegalIn(f: string, format: string): boolean {
  const c = cardByFull(f);
  const d = defs[format];
  if (!c || !d) return false;
  if (d.anyOf) return d.anyOf.some(s => cardProblem(resolved(s), c) === '');
  return cardProblem(resolved(d), c) === '';
}

// ------------------------------------------------------------------ 2.1.0: Pocket decks and Energy Zone

/**
 * 2.1.0: Pocket deck rules ("" = legal): 20 cards, max 2 per name, at least one Basic Pokemon, Pocket cards only
 * (no Energy cards: they are not Pocket cards), no unfinished cards. With `zone` (keys) the Energy Zone is checked too.
 * Codes: DECK_SIZE:n, UNKNOWN_CARD:f, NOT_POCKET:name, POCKET_STUB:name, BANNED, MAX_COPIES:name, NO_BASIC, ZONE_*.
 */
export function pocketDeckProblem(deck: string[], zone?: string[] | null): string {
  if (!Array.isArray(deck)) return 'DECK_SIZE:0';
  if (deck.length !== POCKET_DECK_SIZE) return 'DECK_SIZE:' + deck.length;
  const d = resolved(defs.pocket || DEFAULTS.pocket);
  const names: { [n: string]: number } = {};
  let basic = false;
  for (const f of deck) {
    const c = cardByFull(f);
    if (!c) return 'UNKNOWN_CARD:' + f;
    const p = cardProblem(d, c);
    if (p) return p;
    names[c.name] = (names[c.name] || 0) + 1;
    if (names[c.name] > POCKET_MAX_COPIES) return 'MAX_COPIES:' + c.name;
    if (c instanceof PokemonCard && c.stage === Stage.BASIC) basic = true;
  }
  if (!basic) return 'NO_BASIC';
  return zone === undefined || zone === null ? '' : zoneProblem(zone);
}

/** 2.1.0: Energy Zone check: 1-3 distinct ZONE_KEYS. Codes ZONE_EMPTY, ZONE_TOO_MANY:n, ZONE_BAD_TYPE:x. */
export function zoneProblem(zone: string[]): string {
  const z = Array.isArray(zone) ? zone : [];
  if (z.length === 0) return 'ZONE_EMPTY';
  for (const k of z) if (zoneType(k) === undefined) return 'ZONE_BAD_TYPE:' + k;
  const distinct = new Set(z.map(k => String(k).toLowerCase()));
  if (distinct.size > POCKET_ZONE_MAX) return 'ZONE_TOO_MANY:' + distinct.size;
  return '';
}

/** 2.1.0: normalized zone (lower case, distinct, known keys only, at most 3). */
export function cleanZone(zone: any): string[] {
  const out: string[] = [];
  for (const k of Array.isArray(zone) ? zone : []) {
    const key = String(k || '').toLowerCase();
    if (zoneType(key) !== undefined && !out.includes(key) && out.length < POCKET_ZONE_MAX) out.push(key);
  }
  return out;
}

/**
 * 2.1.0: the zone a deck needs: the Energy types in its Pokemon's attack costs (weighted by copies), 1 type, or 2 when
 * the second one is a real part of the deck (>= 25 % of the typed cost). Colorless-only decks get their Pokemon's type,
 * else grass. Returns ZONE_KEYS.
 */
export function suggestZoneFor(deck: string[]): string[] {
  const need: { [k: string]: number } = {};
  const own: { [k: string]: number } = {};
  for (const f of deck || []) {
    const c = cardByFull(f);
    if (!(c instanceof PokemonCard)) continue;
    for (const a of c.attacks || []) {
      for (const t of a.cost || []) {
        const k = zoneKey(t as CardType);
        if (k) need[k] = (need[k] || 0) + 1;
      }
    }
    const types: any = (c as any).cardType;
    for (const t of Array.isArray(types) ? types : [types]) {
      const k = zoneKey(t as CardType);
      if (k) own[k] = (own[k] || 0) + 1;
    }
  }
  const order = (m: { [k: string]: number }) => Object.keys(m).sort((a, b) => m[b] - m[a] || ZONE_KEYS.indexOf(a) - ZONE_KEYS.indexOf(b));
  const n = order(need);
  if (n.length === 0) {
    const o = order(own);
    return [o.length ? o[0] : 'grass'];
  }
  const total = n.reduce((s, k) => s + need[k], 0);
  if (n.length >= 2 && need[n[1]] >= total * 0.25) return [n[0], n[1]];
  return [n[0]];
}

// ------------------------------------------------------------------ NPC deck pools

/** 1.8.0: one pool deck, already resolved to engine full names. */
export interface PoolDeck {
  id: string;
  name: string;
  format: string;
  tier: number;
  weight: number;
  script: string;
  deck: string[];
  /** 2.1.0: Pocket Energy Zone keys (empty in paper) */
  zone: string[];
}

const SCRIPTS = ['dragapult', 'basic_box', 'alakazam', 'crustle', 'slowking', 'festival_lead', 'zoroark', 'excadrill', 'generic'];
let pool: PoolDeck[] = [];

/** "TWM 130 x3" -> {set, num, n}. Set codes may contain '-' (M-P); numbers may be letters (TG24, SV85). */
export function parseEntry(e: string): { set: string; num: string; n: number } | null {
  const m = /^\s*(\S+)\s+(\S+)\s+x(\d+)\s*$/.exec(e);
  return m ? { set: m[1], num: m[2], n: Number(m[3]) } : null;
}

/** 1.8.0: resolves a pool deck's "SET NUM xN" lines; returns the full names or the first problem. */
export function resolveEntries(cards: string[]): { deck: string[]; problems: string[] } {
  const deck: string[] = [], problems: string[] = [];
  for (const e of cards) {
    const p = parseEntry(e);
    if (!p) { problems.push('BAD_LINE:' + e); continue; }
    // 2.1.0: Pocket reprints resolve through POCKET_PRINTS ("A1 251" -> canonical fullName)
    const alias = POCKET_PRINTS[p.set + ' ' + p.num] || POCKET_PRINTS[p.set + ' ' + p.num.replace(/^0+(?=\d)/, '')];
    const c = cardBySetNum(p.set, p.num) || cardBySetNum(p.set, p.num.replace(/^0+(?=\d)/, '')) || (alias ? cardByFull(alias) : undefined);
    if (!c) { problems.push('MISSING:' + p.set + ' ' + p.num); continue; }
    for (let i = 0; i < p.n; i++) deck.push(c.fullName);
  }
  return { deck, problems };
}

/** 1.8.0: v as a finite number clamped to [min, max], or def when missing / not a number. */
function finiteOr(v: any, def: number, min: number, max: number): number {
  const n = v === undefined || v === null || v === '' ? NaN : Number(v);
  return Number.isFinite(n) ? Math.max(min, Math.min(max, n)) : def;
}

/**
 * 1.8.0: replaces the NPC deck pool. json = array of deck files ({id, name, format, tier, weight, script, cards}).
 * Decks with unresolved cards or not 60 cards are skipped and listed. Returns {loaded, errors: [..]}.
 */
export function loadDeckPool(json: string): string {
  const arr: any[] = JSON.parse(json);
  const next: PoolDeck[] = [];
  const errors: string[] = [];
  for (const d of arr || []) {
    if (!d || !d.id || !Array.isArray(d.cards)) { errors.push('BAD_DECK:' + (d && d.id)); continue; }
    const r = resolveEntries(d.cards);
    if (r.problems.length) { errors.push(d.id + ':' + r.problems.join(',')); continue; }
    // 2.1.0: Pocket decks have 20 cards and an Energy Zone (suggested from the cards when missing)
    const pocketDeck = String(d.format || '') === 'pocket';
    if (r.deck.length !== (pocketDeck ? POCKET_DECK_SIZE : 60)) { errors.push(d.id + ':DECK_SIZE:' + r.deck.length); continue; }
    const zone = pocketDeck ? (cleanZone(d.zone).length ? cleanZone(d.zone) : suggestZoneFor(r.deck)) : [];
    next.push({
      id: String(d.id), name: String(d.name || d.id), format: String(d.format || 'standard'),
      // 1.8.0: finite checks, not `|| default`: weight 0 retires a deck from pickDeck (it stays reachable as a forced
      // id through poolDeck) and tier 0 clamps to the strongest tier 1 instead of becoming 2
      tier: finiteOr(d.tier, 2, 1, 3), weight: finiteOr(d.weight, 1, 0, Infinity),
      script: SCRIPTS.includes(d.script) ? d.script : 'generic', deck: r.deck, zone
    });
  }
  pool = next;
  return JSON.stringify({ loaded: pool.length, errors });
}

export function deckPool(): PoolDeck[] {
  return pool;
}

function rand(seed: number): () => number {
  // 1.8.0: mix the seed first: small or consecutive seeds (1, 2, 3...) must not all start near 0
  let s = Math.imul((seed >>> 0) ^ 0x9E3779B9, 0x85EBCA6B) >>> 0;
  s = Math.imul(s ^ (s >>> 13), 0xC2B2AE35) >>> 0;
  s = (s ^ (s >>> 16)) >>> 0 || 1;
  const next = () => { s ^= s << 13; s >>>= 0; s ^= s >>> 17; s ^= s << 5; s >>>= 0; return s / 4294967296; };
  next();
  return next;
}

/**
 * 1.8.0: weighted random pool deck. tierMin = the weakest tier still accepted (1 = only tier-1 decks, 3 = any).
 * excludeJson = optional array of deck ids to skip (Challenger best-of-3). Falls back to every tier of the format,
 * then to standard. Returns {id, name, script, format, tier, deck} or "" when the pool is empty.
 */
export function pickDeck(format: string, tierMin: number, seed: number, excludeJson?: string): string {
  const ex: string[] = excludeJson ? JSON.parse(excludeJson) : [];
  const maxTier = finiteOr(tierMin, 3, 1, 3); // 1.8.0: tierMin 0 clamps to 1 (it used to widen to 3)
  const fmt = format || 'standard';
  // 1.8.0: weight-0 decks are never picked at random (every fallback skips them too)
  const live = pool.filter(d => d.weight > 0);
  let cand = live.filter(d => d.format === fmt && d.tier <= maxTier && !ex.includes(d.id));
  if (!cand.length) cand = live.filter(d => d.format === fmt && !ex.includes(d.id));
  if (!cand.length) cand = live.filter(d => d.format === fmt);
  // 2.1.0: never across the Pocket / paper boundary (an empty Pocket pool returns "" and Java builds a house deck)
  if (!cand.length && fmt !== 'standard' && fmt !== 'pocket') return pickDeck('standard', tierMin, seed, excludeJson);
  if (!cand.length) return '';
  const total = cand.reduce((a, d) => a + d.weight, 0);
  let r = rand(seed)() * total;
  for (const d of cand) {
    r -= d.weight;
    if (r <= 0) return JSON.stringify(d);
  }
  return JSON.stringify(cand[cand.length - 1]);
}

/** 1.8.0: a pool deck by id (forced decks: Tower, challenges, Challenger), or "". */
export function poolDeck(id: string): string {
  const d = pool.find(x => x.id === id);
  return d ? JSON.stringify(d) : '';
}

/** 1.8.0: pool summary without card lists: [{id, name, format, tier, weight, script}]. */
export function deckPoolJson(): string {
  return JSON.stringify(pool.map(d => ({ id: d.id, name: d.name, format: d.format, tier: d.tier, weight: d.weight, script: d.script })));
}

// 2.1.0 POCKET house tuning {
/** 2.1.0: Pocket house deck builder knobs (bridge buildDeck(..., "pocket")); META_AI tunes this block only. */
export const POCKET_HOUSE = {
  /**
   * evolution lines (or lone Basics) the builder tries to fit. 2.1.0 META_AI: 1, so the deck stays one type (one Energy
   * Zone type, as in the meta lists); the type's best Basics fill up to 16 cards after the staples
   */
  lines: 1,
  /** copies of each card of a line (Basic, Stage 1, Stage 2) */
  lineCopies: [2, 2, 2],
  /** max Pokemon cards before Trainers are added */
  maxPokemon: 12,
  /**
   * Trainers added first (2 copies each when the pool has them), in order. 2.1.0 META_AI: the three every meta list
   * plays; more here would leave no room for the Basics fill (the builder stops filling Basics at 16 cards)
   */
  staples: ['Professor\'s Research', 'Poké Ball', 'X Speed'],
  /** score bonus for Pokemon ex lines (they take 2 points but hit hard) */
  exBonus: 40,
  /**
   * score per point of the best attack damage / per HP. 2.1.0 META_AI: lower, so the Easy / Normal chaos (random up to
   * 150 / 90) can pick lines other than Charizard ex (it won every build at 1.4 / 0.6)
   */
  damageWeight: 0.8,
  hpWeight: 0.4
};
// }
