#!/usr/bin/env node
// 2.1.0: Pocket card generator (sets A1, A1a, P-A) for the twinleaf engine.
//
//   node engine/pocket/gen/gen_pocket.js [--offline] [--check]
//
// Downloads TCGdex (MIT) per set + the flibustier pokemon-tcg-pocket-database (MIT) cards.extra.json subset, plus
// pocket.limitlesstcg.com card pages for prints TCGdex lacks, into engine/pocket/gen/data/ (--offline: use that snapshot).
// Writes engine/pocket/sets/** (one class per functionally distinct card, set indexes, prints.ts), gen/todo.json,
// gen/report.json and the Java item map data/tcgshop/tcgshop_ptcg/pocket.json.
// Files whose line 1 is `// @pocket-hand <SET> <NUM>` are never touched. --check writes nothing, reports what would change
// and exits 1 if a @pocket-hand file would have to change (its card data changed or the card disappeared).
// Never uses deckgym-core (AGPL). Node 18+ built-in fetch, no npm deps.
'use strict';
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const ARGS = process.argv.slice(2);
const OFFLINE = ARGS.includes('--offline');
const CHECK = ARGS.includes('--check');

const GEN = __dirname;
const DATA = path.join(GEN, 'data');
const POCKET = path.join(GEN, '..');
const ENGINE = path.join(POCKET, '..');
const ROOT = path.join(ENGINE, '..');
const SETS_DIR = path.join(POCKET, 'sets');
const JAVA_MAP = path.join(ROOT, 'common', 'src', 'main', 'resources', 'data', 'tcgshop', 'tcgshop_ptcg', 'pocket.json');
const CATALOG = path.join(ROOT, '..', 'masterball-api', 'common', 'src', 'main', 'resources', 'data', 'masterball', 'cards', 'catalog.json');
const PAPER_NAMES = path.join(ENGINE, 'twinleaf_cards.json');
const VENDOR = '../../../../../vendor/twinleafgg/ptcg-server/src/game';

// engine set code -> sources, folder, class tag, masterball set id
const SETS = [
  { code: 'A1', tcgdex: 'A1', flib: 'A1', limitless: 'A1', folder: 'set-pocket-a1', tag: 'A1', exportName: 'setPocketA1', mb: 'tcgp_a1' },
  { code: 'A1a', tcgdex: 'A1a', flib: 'A1a', limitless: 'A1a', folder: 'set-pocket-a1a', tag: 'A1a', exportName: 'setPocketA1a', mb: 'tcgp_a1a' },
  { code: 'P-A', tcgdex: 'P-A', flib: 'PROMO-A', limitless: 'P-A', folder: 'set-pocket-pa', tag: 'PA', exportName: 'setPocketPA', mb: 'tcgp_pa' },
];

// =====================================================================================================================
// download
// =====================================================================================================================

const TCGDEX = 'https://api.tcgdex.net/v2/en';
const FLIB = [
  'https://raw.githubusercontent.com/flibustier/pokemon-tcg-pocket-database/main/dist/cards.extra.json',
  'https://cdn.jsdelivr.net/npm/pokemon-tcg-pocket-database/dist/cards.extra.json',
];
const LIMITLESS = 'https://pocket.limitlesstcg.com/cards';
const UA = { 'User-Agent': 'tcgshop-pocket-gen/2.1 (card data generator)' };

async function getUrl(url, json, tries = 4) {
  let last;
  for (let i = 0; i < tries; i++) {
    try {
      const r = await fetch(url, { headers: UA });
      if (r.status === 404) return null;
      if (!r.ok) throw new Error('HTTP ' + r.status + ' ' + url);
      return json ? await r.json() : await r.text();
    } catch (e) {
      last = e;
      await new Promise(res => setTimeout(res, 600 * (i + 1)));
    }
  }
  throw last;
}

async function pool(items, n, fn) {
  const out = new Array(items.length);
  let next = 0;
  const worker = async () => {
    while (next < items.length) {
      const i = next++;
      out[i] = await fn(items[i], i);
    }
  };
  await Promise.all(Array.from({ length: Math.min(n, items.length) }, worker));
  return out;
}

// only the gameplay fields, so snapshots diff cleanly
function slimTcgdex(c) {
  const o = { id: c.id, localId: c.localId, name: c.name, category: c.category, rarity: c.rarity };
  for (const k of ['hp', 'types', 'evolveFrom', 'stage', 'suffix', 'attacks', 'abilities', 'weaknesses', 'retreat', 'effect',
    'trainerType']) {
    if (c[k] !== undefined) o[k] = c[k];
  }
  return o;
}

const SYM_NAME = { G: 'Grass', R: 'Fire', W: 'Water', L: 'Lightning', P: 'Psychic', F: 'Fighting', D: 'Darkness', M: 'Metal',
  C: 'Colorless', Y: 'Fairy', N: 'Dragon' };

function htmlText(s) {
  return s.replace(/<span class="copy-only">\[<\/span><span[^>]*>(\w)<\/span><span class="copy-only">\]<\/span>/g, '{$1}')
    .replace(/<br\s*\/?>/g, '\n').replace(/<[^>]+>/g, '').replace(/&amp;/g, '&').replace(/&#0?39;|&apos;/g, "'")
    .replace(/&quot;/g, '"').replace(/[ \t]+/g, ' ').replace(/\s*\n\s*/g, '\n').trim();
}

// Limitless card page -> TCGdex-like object (card text as data, only for prints TCGdex lacks)
function parseLimitless(html, setCode, num) {
  const title = /<p class="card-text-title">([\s\S]*?)<\/p>/.exec(html);
  if (!title) return null;
  const name = htmlText(/<span class="card-text-name">([\s\S]*?)<\/span>/.exec(title[1])[1]);
  const titleParts = htmlText(title[1]).split(/\s+-\s+/).map(s => s.trim());
  const typeText = htmlText((/<p class="card-text-type">([\s\S]*?)<\/p>/.exec(html) || ['', ''])[1]);
  const typeLine = typeText.split(/\s*-\s*/).map(s => s.trim());
  const o = { id: setCode + '-' + String(num).padStart(3, '0'), localId: String(num).padStart(3, '0'), name, source: 'limitless' };
  let m;
  if (typeLine[0].startsWith('Pok') && !/Trainer/.test(typeText)) {
    o.category = 'Pokemon';
    o.types = [titleParts[1]];
    o.hp = parseInt(titleParts[2], 10);
    o.stage = (typeLine[1] || 'Basic').replace(/\s+/g, '');
    const ev = /Evolves from\s*(.*)$/.exec(typeText);
    if (ev) o.evolveFrom = ev[1].trim();
    if (/ ex$/.test(name)) o.suffix = 'EX';
    const abilities = [];
    const abRe = /<div class="card-text-ability">[\s\S]*?<p class="card-text-ability-info">([\s\S]*?)<\/p>\s*<p class="card-text-ability-effect">([\s\S]*?)<\/p>/g;
    while ((m = abRe.exec(html))) {
      abilities.push({ type: 'Ability', name: htmlText(m[1]).replace(/^Ability:\s*/, ''), effect: htmlText(m[2]) });
    }
    if (abilities.length) o.abilities = abilities;
    o.attacks = [];
    const atRe = /<div class="card-text-attack">\s*<p class="card-text-attack-info">([\s\S]*?)<\/p>\s*<p class="card-text-attack-effect">([\s\S]*?)<\/p>/g;
    while ((m = atRe.exec(html))) {
      const costM = /<span class="ptcg-symbol">([^<]*)<\/span>/.exec(m[1]);
      const rest = htmlText(m[1].replace(/<span class="ptcg-symbol">[^<]*<\/span>/, ''));
      const dm = /^(.*?)\s+(\d+[x×+]?)$/.exec(rest);
      const cost = costM ? costM[1].trim().split('').filter(ch => SYM_NAME[ch]).map(ch => SYM_NAME[ch]) : [];
      const at = { cost, name: dm ? dm[1].trim() : rest };
      if (dm) at.damage = dm[2];
      const eff = htmlText(m[2]);
      if (eff) at.effect = eff;
      o.attacks.push(at);
    }
    const wrr = htmlText((/<p class="card-text-wrr">([\s\S]*?)<\/p>/.exec(html) || ['', ''])[1]);
    const wk = /Weakness:\s*(\w+)/.exec(wrr);
    if (wk && wk[1].toLowerCase() !== 'none') o.weaknesses = [{ type: wk[1], value: '+20' }];
    const rt = /Retreat:\s*(\d+)/.exec(wrr);
    o.retreat = rt ? parseInt(rt[1], 10) : 0;
  } else {
    o.category = 'Trainer';
    o.trainerType = /Supporter/.test(typeText) ? 'Supporter' : /Tool/.test(typeText) ? 'Tool' : 'Item';
    const sec = html.split('<div class="card-text-section">');
    o.effect = sec.length > 2 ? htmlText(sec[2].split('</div>')[0]) : '';
  }
  return o;
}

async function download(log) {
  let flibAll = null;
  for (const u of FLIB) {
    try { flibAll = await getUrl(u, true); if (flibAll) break; } catch (e) { log('flibustier ' + u + ': ' + e.message); }
  }
  if (!flibAll) throw new Error('flibustier cards.extra.json unavailable');
  const flibCodes = new Set(SETS.map(s => s.flib));
  const files = {};
  const flib = flibAll.filter(c => flibCodes.has(c.set));
  files['flibustier_extra.json'] = flib;
  log('flibustier: ' + flib.length + ' prints');
  const fallback = {};
  for (const s of SETS) {
    const setJson = await getUrl(TCGDEX + '/sets/' + encodeURIComponent(s.tcgdex), true);
    const ids = setJson ? setJson.cards.map(c => c.id) : [];
    const cards = (await pool(ids, 8, id => getUrl(TCGDEX + '/cards/' + encodeURIComponent(id), true))).filter(Boolean).map(slimTcgdex);
    cards.sort((a, b) => parseInt(a.localId, 10) - parseInt(b.localId, 10));
    files['tcgdex_' + s.code + '.json'] = cards;
    log('tcgdex ' + s.code + ': ' + cards.length + ' cards');
    const have = new Set(cards.map(c => parseInt(c.localId, 10)));
    const missing = flib.filter(c => c.set === s.flib && !have.has(c.number)).map(c => c.number);
    const got = await pool(missing, 4, async n => {
      const html = await getUrl(LIMITLESS + '/' + s.limitless + '/' + n, false);
      return html ? parseLimitless(html, s.code, n) : null;
    });
    fallback[s.code] = got.filter(Boolean);
    if (missing.length) log('limitless ' + s.code + ': ' + fallback[s.code].length + '/' + missing.length + ' fallback prints');
  }
  files['limitless_fallback.json'] = fallback;
  return files;
}

function readSnapshot() {
  const files = {};
  for (const f of ['flibustier_extra.json', 'limitless_fallback.json', ...SETS.map(s => 'tcgdex_' + s.code + '.json')]) {
    const p = path.join(DATA, f);
    if (!fs.existsSync(p)) throw new Error('missing snapshot ' + p + ' (run once without --offline)');
    files[f] = JSON.parse(fs.readFileSync(p, 'utf8'));
  }
  return files;
}

// =====================================================================================================================
// normalize
// =====================================================================================================================

const TYPE_CONST = { Grass: 'GRASS', Fire: 'FIRE', Water: 'WATER', Lightning: 'LIGHTNING', Psychic: 'PSYCHIC', Fighting: 'FIGHTING',
  Darkness: 'DARK', Metal: 'METAL', Colorless: 'COLORLESS', Fairy: 'FAIRY', Dragon: 'DRAGON' };
const SYM_CONST = { G: 'GRASS', R: 'FIRE', W: 'WATER', L: 'LIGHTNING', P: 'PSYCHIC', F: 'FIGHTING', D: 'DARK', M: 'METAL',
  C: 'COLORLESS' };
const COND_CONST = { Poisoned: 'POISONED', Burned: 'BURNED', Asleep: 'ASLEEP', Paralyzed: 'PARALYZED', Confused: 'CONFUSED' };

function normText(s) {
  return String(s || '').replace(/[‘’]/g, "'").replace(/[“”]/g, '"').replace(/[−–]/g, '-')
    .replace(/\s+/g, ' ').trim();
}

function parseDamage(d) {
  if (d === undefined || d === null || d === '') return { damage: 0, mod: '' };
  const m = /^(\d+)\s*([x×+]?)$/.exec(String(d).trim());
  if (!m) return { damage: parseInt(d, 10) || 0, mod: '' };
  return { damage: parseInt(m[1], 10), mod: m[2] === '×' ? 'x' : m[2] };
}

function typeName(t) {
  if (!t) return null;
  const k = Object.keys(TYPE_CONST).find(n => n.toLowerCase() === String(t).toLowerCase());
  return k || null;
}

function normalize(raw, setCode) {
  const num = parseInt(raw.localId, 10);
  const c = { set: setCode, num, id: setCode + ' ' + num, name: normText(raw.name), source: raw.source || 'tcgdex' };
  if (raw.category === 'Pokemon') {
    c.category = 'pokemon';
    c.kind = 'pokemon';
    c.stage = raw.stage === 'Stage2' ? 2 : raw.stage === 'Stage1' ? 1 : 0;
    c.hp = raw.hp || 0;
    c.types = (raw.types || ['Colorless']).map(typeName).filter(Boolean);
    c.evolveFrom = raw.evolveFrom ? normText(raw.evolveFrom) : '';
    c.ex = raw.suffix === 'EX' || / ex$/.test(c.name);
    c.weakness = (raw.weaknesses || []).map(w => typeName(w.type)).filter(Boolean);
    c.retreat = raw.retreat || 0;
    c.abilities = (raw.abilities || []).map(a => ({ name: normText(a.name), text: normText(a.effect) }));
    c.attacks = (raw.attacks || []).map(a => {
      const d = parseDamage(a.damage);
      return { name: normText(a.name), cost: (a.cost || []).map(typeName).filter(Boolean), damage: d.damage, mod: d.mod,
        text: normText(a.effect) };
    });
  } else {
    c.category = 'trainer';
    c.text = normText(raw.effect);
    const tt = String(raw.trainerType || 'Item').toLowerCase();
    c.kind = tt === 'supporter' ? 'supporter' : tt === 'tool' ? 'tool' : /^Play this card as if it were a \d+-HP Basic/.test(c.text) ? 'fossil' : 'item';
  }
  return c;
}

function functionalKey(c) {
  if (c.category === 'pokemon') {
    return JSON.stringify(['P', c.name, c.stage, c.hp, c.types, c.evolveFrom, c.ex, c.weakness, c.retreat, c.abilities,
      c.attacks.map(a => [a.name, a.cost, a.damage, a.mod, a.text])]);
  }
  return JSON.stringify(['T', c.name, c.kind, c.text]);
}

// =====================================================================================================================
// naming
// =====================================================================================================================

function ascii(s) {
  return s.replace(/♀/g, ' F').replace(/♂/g, ' M').normalize('NFD').replace(/[̀-ͯ]/g, '');
}

function pascal(name) {
  return ascii(name).replace(/[^A-Za-z0-9 ]/g, '').split(/\s+/).filter(Boolean)
    .map(w => w[0].toUpperCase() + w.slice(1)).join('');
}

function kebab(name) {
  return ascii(name).replace(/[^A-Za-z0-9 ]/g, '').trim().toLowerCase().split(/\s+/).join('-');
}

// =====================================================================================================================
// patterns. Each consumes a prefix of the (normalized) text and returns code lines.
// where: 'attack' = inside WAS_ATTACK_USED, 'after' = inside AFTER_ATTACK.
// =====================================================================================================================

const T = s => 'CardType.' + SYM_CONST[s];
const COND = s => 'SpecialCondition.' + COND_CONST[s];
const N = s => (s === 'a' || s === 'an' || s === 'A') ? 1 : parseInt(s, 10);
const CONDS = '(Poisoned|Burned|Asleep|Paralyzed|Confused)';

const ATTACK_PATTERNS = [
  { re: /^Flip (a|\d+) coins?\. This attack does (\d+) damage for each heads\./, code: m => [`return PE.coinsDamage(store, state, effect, ${N(m[1])}, ${m[2]});`] },
  { re: /^Flip a coin until you get tails\. This attack does (\d+) (more )?damage for each heads\./,
    code: m => [`return PE.untilTailsDamage(store, state, effect, ${m[1]}, ${m[2] ? 'true' : 'false'});`] },
  { re: /^Flip a coin\. If heads, this attack does (\d+) more damage\. If tails, this Pokémon also does (\d+) damage to itself\./,
    code: m => [`return PE.headsMoreElseSelfDamage(store, state, effect, ${m[1]}, ${m[2]});`] },
  { re: /^Flip a coin\. If heads, this attack does (\d+) more damage\./, code: m => [`return PE.headsMore(store, state, effect, ${m[1]});`] },
  { re: /^Flip (\d+) coins\. If (?:both|all) of them are heads, this attack does (\d+) more damage\./,
    code: m => [`return PE.allHeadsMore(store, state, effect, ${m[1]}, ${m[2]});`] },
  { re: /^Flip a coin\. If tails, this attack does nothing\./, code: () => ['return PE.tailsNothing(store, state, effect);'] },
  { re: /^Flip a coin for each Energy attached to this Pokémon\. This attack does (\d+) damage for each heads\./,
    code: m => [`return PE.energyCoinsDamage(store, state, effect, ${m[1]});`] },
  { re: /^If this Pokémon has at least (\d+) extra \{(\w)\} Energy attached, this attack does (\d+) more damage\./,
    code: m => [`PE.extraEnergyMore(store, state, effect, ${T(m[2])}, ${m[1]}, ${m[3]});`] },
  { re: /^If this Pokémon has damage on it, this attack does (\d+) more damage\./, code: m => [`PE.moreIf(effect, PE.selfDamaged(effect), ${m[1]});`] },
  { re: /^If your opponent's Active Pokémon has damage on it, this attack does (\d+) more damage\./,
    code: m => [`PE.moreIf(effect, PE.oppActiveDamaged(effect), ${m[1]});`] },
  { re: new RegExp('^If your opponent\'s Active Pokémon is ' + CONDS + ', this attack does (\\d+) more damage\\.'),
    code: m => [`PE.moreIf(effect, PE.oppActiveHas(effect, ${COND(m[1])}), ${m[2]});`], imports: ['SpecialCondition'] },
  { re: /^If your opponent's Active Pokémon is an Evolution Pokémon, this attack does (\d+) more damage\./,
    code: m => [`PE.moreIf(effect, PE.oppActiveEvolution(effect), ${m[1]});`] },
  { re: /^If your opponent's Active Pokémon is a Pokémon \{?ex\}?, this attack does (\d+) more damage\./,
    code: m => [`PE.moreIf(effect, PE.oppActiveEx(effect), ${m[1]});`] },
  { re: /^This attack does (\d+) more damage for each Energy attached to your opponent's Active Pokémon\./,
    code: m => [`PE.perOppActiveEnergyMore(store, state, effect, ${m[1]});`] },
  { re: /^This attack does (\d+) more damage for each of your opponent's Benched Pokémon\./, code: m => [`PE.perOppBenchMore(effect, ${m[1]});`] },
  { re: /^This attack does (\d+) damage for each of your Benched (?:\{(\w)\} )?Pokémon\./,
    code: m => [m[2] ? `PE.perOwnBenchDamage(effect, ${m[1]}, ${T(m[2])});` : `PE.perOwnBenchDamage(effect, ${m[1]});`] },
  { re: /^This attack does (\d+) more damage for each of your Benched ([A-Z][^.{}]*?)\./,
    code: m => [`PE.perOwnBenchNamedMore(effect, ${q(m[2])}, ${m[1]});`] },
  { re: /^This attack does more damage equal to the damage this Pokémon has on it\./, code: () => ['PE.selfDamageMore(effect);'] },
  { re: /^This attack does damage to your opponent's Active Pokémon equal to the damage this Pokémon has on it\./,
    code: () => ['PE.selfDamageAsDamage(effect);'] },
  { re: /^If this Pokémon has a Pokémon Tool attached, this attack does (\d+) more damage\./, code: m => [`PE.moreIf(effect, PE.selfHasTool(effect), ${m[1]});`] },
  { re: /^If ([A-Z][^.{}]*?) is on your Bench, this attack does (\d+) more damage\./,
    code: m => [`PE.moreIf(effect, PE.hasBenchedNamed(effect.player, ${q(m[1])}), ${m[2]});`] },
  { re: /^If this Pokémon evolved during this turn, this attack does (\d+) more damage\./,
    code: m => [`PE.moreIf(effect, PE.selfEvolvedThisTurn(state, effect), ${m[1]});`] },
  // healing
  { re: /^Heal (\d+) damage from this Pokémon\./, code: m => [`PE.healSelf(store, state, effect, ${m[1]});`] },
  { re: /^Heal (\d+) damage from each of your Pokémon\./, code: m => [`PE.healAll(store, state, effect.player, ${m[1]});`] },
  { re: /^Flip a coin\. If heads, heal (\d+) damage from this Pokémon\./, code: m => [`return PE.healSelfOnHeads(store, state, effect, ${m[1]});`] },
  // energy
  { re: /^Discard (a|an|\d+) \{(\w)\} Energy from this Pokémon\./, code: m => [`PE.discardEnergySelf(store, state, effect, ${T(m[2])}, ${N(m[1])});`] },
  { re: /^Discard (a|an|\d+) Energy from this Pokémon\./, code: m => [`PE.discardEnergySelf(store, state, effect, CardType.COLORLESS, ${N(m[1])});`] },
  { re: /^Discard all Energy from this Pokémon\./, code: () => ['PE.discardAllEnergySelf(store, state, effect);'] },
  { re: /^Discard a random Energy from your opponent's Active Pokémon\./, code: () => ['PE.discardRandomEnergyOppActive(store, state, effect);'] },
  { re: /^Flip a coin\. If heads, discard a random Energy from your opponent's Active Pokémon\./,
    code: () => ['return PE.onHeads(store, state, effect.player, () => PE.discardRandomEnergyOppActive(store, state, effect));'] },
  { re: /^Discard a random card from your opponent's hand\./, code: () => ['PE.discardRandomOppHand(store, state, effect.player);'] },
  { re: /^Flip a coin\. If heads, discard a random card from your opponent's hand\./,
    code: () => ['return PE.onHeads(store, state, effect.player, () => PE.discardRandomOppHand(store, state, effect.player));'] },
  // special conditions
  { re: new RegExp('^Your opponent\'s Active Pokémon is now ' + CONDS + '(?: and ' + CONDS + ')?\\.'),
    code: m => [`PE.condition(store, state, effect, [${[m[1], m[2]].filter(Boolean).map(COND).join(', ')}]);`], imports: ['SpecialCondition'] },
  { re: new RegExp('^Flip a coin\\. If heads, your opponent\'s Active Pokémon is now ' + CONDS + '\\.'),
    code: m => [`return PE.conditionOnHeads(store, state, effect, [${COND(m[1])}]);`], imports: ['SpecialCondition'] },
  { re: new RegExp('^This Pokémon is now ' + CONDS + '\\.'), code: m => [`PE.selfCondition(store, state, effect, [${COND(m[1])}]);`],
    imports: ['SpecialCondition'] },
  // extra damage
  { re: /^This Pokémon also does (\d+) damage to itself\./, code: m => [`PE.selfDamage(store, state, effect, ${m[1]});`] },
  { re: /^This attack also does (\d+) damage to each of your opponent's Benched Pokémon\./, code: m => [`PE.damageEachOppBench(store, state, effect, ${m[1]});`] },
  { re: /^This attack (?:also )?does (\d+) damage to 1 of your opponent's Benched Pokémon\./, code: m => [`return PE.damageOneOppBench(store, state, effect, ${m[1]});`] },
  { re: /^This attack (?:also )?does (\d+) damage to 1 of your opponent's Pokémon\./, code: m => [`return PE.damageOneOpp(store, state, effect, ${m[1]});`] },
  { re: /^This attack also does (\d+) damage to 1 of your (Benched )?Pokémon\./,
    code: m => [`return PE.damageOneOwn(store, state, effect, ${m[1]}, ${m[2] ? 'true' : 'false'});`] },
  { re: /^1 of your opponent's Pokémon is chosen at random (\d+) times\. For each time a Pokémon was chosen, do (\d+) damage to it\./,
    code: m => [`return PE.randomHitsOpp(store, state, effect, ${m[1]}, ${m[2]});`] },
  // switching (after the damage)
  { re: /^Switch this Pokémon with 1 of your Benched Pokémon\./, where: 'after', code: () => ['return PE.switchSelf(store, state, effect.player);'] },
  { re: /^Switch out your opponent's Active Pokémon to the Bench\. \(Your opponent chooses the new Active Pokémon\.\)/, where: 'after',
    code: () => ['return PE.switchOutOpp(store, state, effect.player);'] },
  { re: /^Flip a coin\. If heads, switch in 1 of your opponent's Benched Pokémon to the Active Spot\./, where: 'after',
    code: () => ['return PE.gustOppOnHeads(store, state, effect.player);'] },
  // cards
  { re: /^Draw (a|\d+) cards?\./, code: m => [`PE.draw(store, state, effect.player, ${N(m[1])});`] },
  { re: /^Put (?:a|1) random Pokémon from your deck into your hand\./, code: () => ['PE.randomFromDeckToHand(store, state, effect.player, PE.isPokemon);'] },
  { re: /^Put (?:a|1) random \{(\w)\} Pokémon from your deck into your hand\./,
    code: m => [`PE.randomFromDeckToHand(store, state, effect.player, PE.isTypePokemon(${T(m[1])}));`] },
  { re: /^Put (?:a|1) random ([A-Z][^.{}]*?) from your deck onto your Bench\./,
    code: m => [`PE.randomFromDeckToBench(store, state, effect.player, PE.isNamed(${q(m[1])}));`] },
  { re: /^Your opponent reveals their hand\./, code: () => ['return PE.revealOppHand(store, state, effect.player);'] },
  // next turn
  { re: /^During your opponent's next turn, the Defending Pokémon can't attack\./, code: () => ['PE.defendingCantAttack(store, state, effect, this);'] },
  { re: /^Flip a coin\. If heads, the Defending Pokémon can't attack during your opponent's next turn\./,
    code: () => ['return PE.defendingCantAttackOnHeads(store, state, effect, this);'] },
  { re: /^During your opponent's next turn, the Defending Pokémon can't retreat\./, code: () => ['PE.defendingCantRetreat(store, state, effect, this);'] },
  { re: /^During your opponent's next turn, attacks used by the Defending Pokémon do -(\d+) damage\./,
    code: m => [`PE.defendingDoesLess(store, state, effect, this, ${m[1]});`] },
  { re: /^During your opponent's next turn, this Pokémon takes -(\d+) damage from attacks\./, code: m => [`PE.selfTakesLess(store, state, effect, ${m[1]});`] },
  { re: /^Flip a coin\. If heads, during your opponent's next turn, prevent all damage done to this Pokémon by attacks\./,
    code: () => ['return PE.preventDamageOnHeads(store, state, effect, this, false);'] },
  { re: /^Flip a coin\. If heads, during your opponent's next turn, prevent all damage from—and effects of—attacks done to this Pokémon\./,
    code: () => ['return PE.preventDamageOnHeads(store, state, effect, this, true);'] },
  { re: /^During your opponent's next turn, if the Defending Pokémon tries to use an attack, your opponent flips a coin\. If tails, that attack doesn't happen\./,
    code: () => ['PE.defendingFlipsToAttack(store, state, effect, this);'] },
  { re: /^During your opponent's next turn, if this Pokémon is damaged by an attack, do (\d+) damage to the Attacking Pokémon\./,
    code: m => [`PE.retaliate(store, state, effect, this, ${m[1]});`] },
  { re: /^Your opponent can't use any Supporter cards from their hand during their next turn\./, code: () => ['PE.oppNoSupporters(store, state, effect, this);'] },
];

// whole-text patterns for Abilities: {use: true} = activated ("Once during your turn"), else passive
const ABILITY_PATTERNS = [
  { re: /^Once during your turn, you may heal (\d+) damage from each of your Pokémon\.$/, use: true,
    code: m => [`return PE.healAll(store, state, effect.player, ${m[1]});`] },
  { re: /^Once during your turn, you may switch out your opponent's Active Pokémon to the Bench\. \(Your opponent chooses the new Active Pokémon\.\)$/,
    use: true, code: () => ['return PE.switchOutOpp(store, state, effect.player);'] },
  { re: /^Once during your turn, you may flip a coin\. If heads, your opponent's Active Pokémon is now Asleep\.$/, use: true,
    code: () => ['return PE.onHeads(store, state, effect.player, () => PE.abilityConditionOpp(store, state, effect.player, this, [SpecialCondition.ASLEEP]));'],
    imports: ['SpecialCondition'] },
  { re: /^This Pokémon takes -(\d+) damage from attacks\.$/, passive: m => [`state = PE.passiveTakesLess(store, state, effect, this, ${m[1]});`] },
  { re: /^If this Pokémon is in the Active Spot and is damaged by an attack from your opponent's Pokémon, do (\d+) damage to the Attacking Pokémon\.$/,
    passive: m => [`state = PE.passiveRetaliate(store, state, effect, this, ${m[1]});`] },
];

// whole-text patterns for Trainers
const TRAINER_PATTERNS = [
  { re: /^Heal (\d+) damage from 1 of your (?:\{(\w)\} )?Pokémon\.$/,
    code: m => [m[2] ? `return PE.healOne(store, state, effect.player, ${m[1]}, ${T(m[2])});` : `return PE.healOne(store, state, effect.player, ${m[1]});`] },
  { re: /^Draw (a|\d+) cards?\.$/, code: m => [`return PE.draw(store, state, effect.player, ${N(m[1])}, effect.trainerCard);`] },
  { re: /^Put a random Basic Pokémon from your deck into your hand\.$/, code: () => ['return PE.randomFromDeckToHand(store, state, effect.player, PE.isBasicPokemon);'] },
  { re: /^Switch out your opponent's Active Pokémon to the Bench\. \(Your opponent chooses the new Active Pokémon\.\)$/,
    code: () => ['return PE.switchOutOpp(store, state, effect.player);'] },
  { re: /^Your opponent reveals their hand\.$/, code: () => ['return PE.revealOppHand(store, state, effect.player);'] },
  { re: /^Look at the top (\d+) cards of your deck\.$/, code: m => [`return PE.lookTop(store, state, effect.player, ${m[1]});`] },
  { re: /^Your opponent shuffles their hand into their deck and draws (\d+) cards\.$/,
    code: m => [`return PE.oppShuffleHandDraw(store, state, effect.player, ${m[1]});`] },
];

function q(s) {
  return "'" + String(s).replace(/\\/g, '\\\\').replace(/'/g, "\\'") + "'";
}

/** Matches an attack text; returns {ok, steps:[{where, lines, imports}], rest} */
function matchAttack(text) {
  let rest = text.trim();
  const steps = [];
  while (rest.length) {
    let hit = null;
    for (const p of ATTACK_PATTERNS) {
      const m = p.re.exec(rest);
      if (m) { hit = { p, m }; break; }
    }
    if (!hit) return { ok: false, steps, rest };
    steps.push({ where: hit.p.where || 'attack', lines: hit.p.code(hit.m), imports: hit.p.imports || [], re: String(hit.p.re) });
    rest = rest.slice(hit.m[0].length).trim();
  }
  return { ok: true, steps, rest: '' };
}

function matchWhole(patterns, text) {
  for (const p of patterns) {
    const m = p.re.exec(text.trim());
    if (m) return { p, m };
  }
  return null;
}

// =====================================================================================================================
// code emit
// =====================================================================================================================

function costCode(cost) {
  return '[' + cost.map(t => 'CardType.' + TYPE_CONST[t]).join(', ') + ']';
}

function tsText(s) {
  // twinleaf writes energy symbols as [G]
  return s.replace(/\{(\w)\}/g, (m, x) => (SYM_CONST[x] ? '[' + x + ']' : m));
}

function emitCard(card) {
  const c = card.data;
  const imp = new Map(); // path -> Set(names)
  const use = (p, n) => { if (!imp.has(p)) imp.set(p, new Set()); imp.get(p).add(n); };
  const L = [];
  const header = [
    `// @pocket-generated ${c.set} ${c.num}`,
    `// @pocket-sig ${card.sig}`,
    '// 2.1.0: generated by engine/pocket/gen/gen_pocket.js from TCGdex + flibustier data (MIT). Regenerated freely;',
    '// change line 1 to `// @pocket-hand <SET> <NUM>` before editing by hand (the generator then never touches this file).',
  ];
  use(VENDOR + '/store/state/state', 'State');
  use(VENDOR + '/store/store-like', 'StoreLike');
  use(VENDOR + '/store/effects/effect', 'Effect');
  use(VENDOR + '/store/card/card-types', 'CardType');
  let usesPE = false;
  const todo = [];
  if (c.category === 'pokemon') {
    use(VENDOR + '/store/card/pokemon-card', 'PokemonCard');
    use(VENDOR + '/store/card/card-types', 'Stage');
    L.push(`export class ${card.cls} extends PokemonCard {`);
    if (c.ex) {
      use(VENDOR + '/store/card/card-types', 'CardTag');
      L.push('  protected _tags = [CardTag.POKEMON_ex];');
    }
    L.push(`  public stage: Stage = Stage.${['BASIC', 'STAGE_1', 'STAGE_2'][c.stage]};`);
    if (c.evolveFrom) L.push(`  public evolvesFrom: string = ${q(c.evolveFrom)};`);
    L.push(`  public cardType: CardType[] = ${costCode(c.types)};`);
    L.push(`  public hp: number = ${c.hp};`);
    L.push(`  public weakness = [${c.weakness.map(w => `{ type: CardType.${TYPE_CONST[w]}, value: 20 }`).join(', ')}];`);
    L.push(`  public retreat: CardType[] = [${Array(c.retreat).fill('CardType.COLORLESS').join(', ')}];`);
    // abilities
    const powerLines = [];
    const reduce = []; // statements in reduceEffect
    c.abilities.forEach((a, i) => {
      const hit = matchWhole(ABILITY_PATTERNS, a.text);
      const activated = /^(Once during your turn|As often as you like during your turn)/.test(a.text) || (hit && hit.p.use);
      powerLines.push(`    { name: ${q(a.name)}, powerType: PowerType.ABILITY, useWhenInPlay: ${activated ? 'true' : 'false'}, text: ${q(tsText(a.text))} },`);
      if (!hit) { todo.push({ kind: 'ability', index: i, name: a.name, text: a.text }); return; }
      usesPE = true;
      (hit.p.imports || []).forEach(n => use(VENDOR + '/store/card/card-types', n));
      if (hit.p.passive) {
        hit.p.passive(hit.m).forEach(l => reduce.push('    ' + l));
      } else {
        use(VENDOR + '/store/prefabs/prefabs', 'WAS_POWER_USED');
        const marker = `POCKET_${kebab(a.name).toUpperCase().replace(/-/g, '_')}_MARKER`;
        reduce.push(`    PE.abilityTurnEnd(effect, ${q(marker)}, this);`);
        reduce.push(`    if (WAS_POWER_USED(effect, ${i}, this)) {`);
        reduce.push(`      PE.abilityOnce(effect, ${q(marker)}, this);`);
        hit.p.code(hit.m).forEach(l => reduce.push('      ' + l));
        reduce.push('    }');
      }
    });
    if (powerLines.length) {
      use(VENDOR + '/store/card/pokemon-types', 'Power');
      use(VENDOR + '/store/card/pokemon-types', 'PowerType');
      L.push('  public powers: Power[] = [');
      L.push(...powerLines);
      L.push('  ];');
    }
    L.push('  public attacks = [');
    c.attacks.forEach((a, i) => {
      L.push(`    { name: ${q(a.name)}, cost: ${costCode(a.cost)}, damage: ${a.damage}, ${a.mod ? `damageCalculation: ${q(a.mod)}, ` : ''}text: ${q(tsText(a.text))} },`);
      if (!a.text) return;
      const r = matchAttack(a.text);
      if (!r.ok) { todo.push({ kind: 'attack', index: i, name: a.name, text: a.text }); return; }
      usesPE = true;
      for (const where of ['attack', 'after']) {
        const steps = r.steps.filter(s => s.where === where);
        if (!steps.length) continue;
        steps.forEach(s => s.imports.forEach(n => use(VENDOR + '/store/card/card-types', n)));
        const guard = where === 'attack' ? 'WAS_ATTACK_USED' : 'AFTER_ATTACK';
        use(VENDOR + '/store/prefabs/prefabs', guard);
        reduce.push(`    if (${guard}(effect, ${i}, this)) {`);
        // only the last step may return (prompt-based helpers); earlier ones run as statements
        const lines = [];
        steps.forEach((s, k) => s.lines.forEach(l => lines.push(k < steps.length - 1 ? l.replace(/^return /, '') : l)));
        lines.forEach(l => reduce.push('      ' + l));
        if (!/^return /.test(lines[lines.length - 1])) reduce.push('      return state;');
        reduce.push('    }');
      }
    });
    L.push('  ];');
    pushTail(L, c, card);
    if (todo.length) L.push('  public pocketStub = true; // 2.1.0: TODO(pocket) see engine/pocket/gen/todo.json');
    for (const t of todo) L.push(`  // TODO(pocket): ${t.kind} ${t.index} "${t.name}": ${t.text}`);
    if (reduce.length) {
      L.push('');
      L.push('  public reduceEffect(store: StoreLike, state: State, effect: Effect): State {');
      L.push(...reduce);
      L.push('    return state;');
      L.push('  }');
    }
    L.push('}');
  } else {
    use(VENDOR + '/store/card/trainer-card', 'TrainerCard');
    use(VENDOR + '/store/card/card-types', 'TrainerType');
    L.push(`export class ${card.cls} extends TrainerCard {`);
    const tt = { supporter: 'SUPPORTER', tool: 'TOOL' }[c.kind] || 'ITEM';
    L.push(`  protected _trainerType: TrainerType = TrainerType.${tt};`);
    pushTail(L, c, card);
    L.push(`  public text: string = ${q(tsText(c.text))};`);
    const hit = c.kind === 'fossil' ? null : matchWhole(TRAINER_PATTERNS, c.text);
    if (!hit) {
      todo.push({ kind: 'trainer', index: 0, name: c.name, text: c.text });
      L.push('  public pocketStub = true; // 2.1.0: TODO(pocket) see engine/pocket/gen/todo.json');
    } else {
      usesPE = true;
      use(VENDOR + '/store/effects/play-card-effects', 'TrainerEffect');
      L.push('');
      L.push('  public reduceEffect(store: StoreLike, state: State, effect: Effect): State {');
      L.push('    if (effect instanceof TrainerEffect && effect.trainerCard === this) {');
      hit.p.code(hit.m).forEach(l => L.push('      ' + l));
      L.push('    }');
      L.push('    return state;');
      L.push('  }');
    }
    L.push('}');
  }
  const importLines = [];
  for (const [p, names] of [...imp.entries()].sort((a, b) => a[0].localeCompare(b[0]))) {
    importLines.push(`import { ${[...names].sort().join(', ')} } from ${q(p)};`);
  }
  if (usesPE) importLines.push("import * as PE from '../../lib/pocket_effects';");
  return { text: [...header, ...importLines, '', ...L, ''].join('\n'), todo };
}

function pushTail(L, c, card) {
  L.push(`  public set: string = ${q(c.set)};`);
  L.push(`  public setNumber: string = ${q(String(c.num))};`);
  L.push("  public cardImage: string = 'assets/cardback.png';");
  L.push(`  public name: string = ${q(c.name)};`);
  L.push(`  public fullName: string = ${q(card.fullName)};`);
}

// =====================================================================================================================
// main
// =====================================================================================================================

function sha(s) {
  return crypto.createHash('sha1').update(s).digest('hex').slice(0, 12);
}

function headerOf(file) {
  if (!fs.existsSync(file)) return null;
  const txt = fs.readFileSync(file, 'utf8');
  const first = txt.split('\n', 1)[0];
  const sig = (/^\/\/ @pocket-sig (\w+)/m.exec(txt) || [])[1] || '';
  const cls = (/export class (\w+)/.exec(txt) || [])[1] || '';
  return { hand: first.startsWith('// @pocket-hand'), generated: first.startsWith('// @pocket-generated'), sig, cls, txt };
}

async function main() {
  const log = s => console.log('[gen_pocket] ' + s);
  let files;
  if (OFFLINE) {
    files = readSnapshot();
    log('offline: using snapshot in ' + path.relative(ROOT, DATA));
  } else {
    files = await download(log);
    if (!CHECK) {
      fs.mkdirSync(DATA, { recursive: true });
      for (const [f, j] of Object.entries(files)) fs.writeFileSync(path.join(DATA, f), JSON.stringify(j, null, 1) + '\n');
    }
  }

  // ---- normalize + cross-check with flibustier
  const report = { generated: new Date().toISOString(), sources: {}, mismatches: [], clashes: [], hand: [], warnings: [], patternHits: {},
    unmatched: { attack: {}, ability: {}, trainer: {} } };
  const flibBy = new Map(files['flibustier_extra.json'].map(f => [f.set + ' ' + f.number, f]));
  const prints = [];
  for (const s of SETS) {
    const raw = files['tcgdex_' + s.code + '.json'].concat((files['limitless_fallback.json'] || {})[s.code] || []);
    raw.sort((a, b) => parseInt(a.localId, 10) - parseInt(b.localId, 10));
    report.sources[s.code] = { tcgdex: files['tcgdex_' + s.code + '.json'].length, limitless: ((files['limitless_fallback.json'] || {})[s.code] || []).length };
    const seen = new Set();
    for (const r of raw) {
      const c = normalize(r, s.code);
      if (seen.has(c.num)) continue;
      seen.add(c.num);
      prints.push(c);
      const f = flibBy.get(s.flib + ' ' + c.num);
      if (!f) { report.mismatches.push(c.id + ': not in flibustier'); continue; }
      if (c.category === 'pokemon') {
        if (f.health !== c.hp) report.mismatches.push(`${c.id} ${c.name}: hp ${c.hp} vs flibustier ${f.health}`);
        if (f.retreatCost !== undefined && f.retreatCost !== c.retreat) report.mismatches.push(`${c.id} ${c.name}: retreat ${c.retreat} vs flibustier ${f.retreatCost}`);
        const fw = f.weakness ? typeName(f.weakness) : null;
        if ((fw || null) !== (c.weakness[0] || null)) {
          // TCGdex lists a bogus Colorless Weakness on some promos; flibustier wins for Weakness
          report.mismatches.push(`${c.id} ${c.name}: weakness ${c.weakness[0]} vs flibustier ${fw} (flibustier used)`);
          c.weakness = fw ? [fw] : [];
        }
      }
    }
  }

  // ---- dedup (canonical = first print in A1, A1a, P-A order by number)
  const groups = new Map();
  for (const p of prints) {
    const k = functionalKey(p);
    if (!groups.has(k)) groups.set(k, { key: k, data: p, prints: [] });
    groups.get(k).prints.push(p);
  }
  const cards = [...groups.values()];

  // ---- names
  const paper = new Set();
  if (fs.existsSync(PAPER_NAMES)) for (const b of JSON.parse(fs.readFileSync(PAPER_NAMES, 'utf8'))) paper.add(b.f);
  const bySetName = new Map();
  for (const card of cards) {
    const k = card.data.set + '|' + card.data.name;
    if (!bySetName.has(k)) bySetName.set(k, []);
    bySetName.get(k).push(card);
  }
  for (const card of cards) {
    const c = card.data;
    const s = SETS.find(x => x.code === c.set);
    const clash = bySetName.get(c.set + '|' + c.name).length > 1;
    const base = `${c.name} ${c.set}`;
    card.fullName = clash || paper.has(base) ? `${base} ${c.num}` : base;
    card.cls = pascal(c.name) + (clash ? c.num : '') + s.tag;
    card.file = path.join(SETS_DIR, s.folder, kebab(c.name) + (clash ? '-' + c.num : '') + '.ts');
    card.sig = sha(card.key);
    if (clash) report.clashes.push(`${c.set} ${c.name} #${c.num} -> ${card.fullName}`);
  }

  // ---- emit
  const plan = new Map(); // abs file -> content
  const todoEntries = [];
  const counts = { total: cards.length, vanilla: 0, pattern: 0, todo: 0, hand: 0, prints: prints.length };
  let handProblems = 0;
  for (const card of cards) {
    const c = card.data;
    const out = emitCard(card);
    const h = headerOf(card.file);
    if (h && h.hand) {
      counts.hand++;
      card.cls = h.cls || card.cls;
      report.hand.push(path.relative(ROOT, card.file).replace(/\\/g, '/'));
      if (h.sig && h.sig !== card.sig) {
        handProblems++;
        report.warnings.push(`@pocket-hand ${path.relative(ROOT, card.file)}: card data changed (sig ${h.sig} -> ${card.sig}), update it by hand`);
      }
      continue;
    }
    plan.set(card.file, out.text);
    const hasText = c.category === 'trainer' || c.attacks.some(a => a.text) || c.abilities.length > 0;
    if (out.todo.length) {
      counts.todo++;
      const weight = out.todo.reduce((w, t) => w + (t.kind === 'trainer' ? 3 : t.kind === 'ability' ? 2 : 1), 0);
      todoEntries.push({ id: `${c.set} ${String(c.num).padStart(3, '0')}`, fullName: card.fullName, class: card.cls,
        file: path.relative(ROOT, card.file).replace(/\\/g, '/'), kind: c.kind, parts: out.todo, weight });
      for (const t of out.todo) {
        const bucket = report.unmatched[t.kind === 'trainer' ? 'trainer' : t.kind];
        bucket[t.text] = (bucket[t.text] || 0) + 1;
      }
    } else if (hasText) counts.pattern++;
    else counts.vanilla++;
  }

  // ---- set indexes + prints
  for (const s of SETS) {
    const inSet = cards.filter(c => c.data.set === s.code).sort((a, b) => a.data.num - b.data.num);
    const lines = ['// 2.1.0: generated by engine/pocket/gen/gen_pocket.js (Pocket ' + s.code + ', canonical prints only).',
      `import { Card } from '${VENDOR}/store/card/card';`];
    for (const c of inSet) lines.push(`import { ${c.cls} } from './${path.basename(c.file, '.ts')}';`);
    lines.push('', `export const ${s.exportName}: Card[] = [`);
    for (const c of inSet) lines.push(`  new ${c.cls}(),`);
    lines.push('];', '');
    plan.set(path.join(SETS_DIR, s.folder, 'index.ts'), lines.join('\n'));
  }
  plan.set(path.join(SETS_DIR, 'index.ts'), ['// 2.1.0: Pocket sets A1/A1a/P-A, generated by engine/pocket/gen/gen_pocket.js.',
    ...SETS.map(s => `export { ${s.exportName} } from './${s.folder}';`), ''].join('\n'));
  const printMap = {};
  const printOrder = [];
  for (const card of cards) for (const p of card.prints) printOrder.push([p, card]);
  printOrder.sort((a, b) => SETS.findIndex(s => s.code === a[0].set) - SETS.findIndex(s => s.code === b[0].set) || a[0].num - b[0].num);
  for (const [p, card] of printOrder) printMap[`${p.set} ${p.num}`] = card.fullName;
  plan.set(path.join(SETS_DIR, 'prints.ts'), ['// 2.1.0: every Pocket print ("<SET> <NUM>") -> canonical engine fullName. Generated by gen_pocket.js.',
    'export const POCKET_PRINTS: { [setNum: string]: string } = {',
    ...Object.entries(printMap).map(([k, v]) => `  ${q(k)}: ${q(v)},`), '};', ''].join('\n'));

  // ---- Java item map (every A1/A1a/P-A print in the masterball catalog; canonical print first)
  if (fs.existsSync(CATALOG)) {
    const cat = JSON.parse(fs.readFileSync(CATALOG, 'utf8')).sets;
    const lines = [];
    let missing = 0;
    for (const card of cards) {
      for (const p of card.prints) {
        const s = SETS.find(x => x.code === p.set);
        const key = String(p.num).padStart(3, '0');
        if (!cat[s.mb] || !cat[s.mb].cards[key]) { missing++; report.warnings.push(`catalog lacks ${s.mb}/${key} (${p.name})`); continue; }
        lines.push(`  "masterball:${s.mb}/cards/${key}": ${JSON.stringify(card.fullName)}`);
      }
    }
    for (const s of SETS) {
      for (const key of Object.keys((cat[s.mb] || {}).cards || {})) {
        if (!printMap[`${s.code} ${parseInt(key, 10)}`]) report.warnings.push(`catalog print ${s.mb}/${key} has no card data`);
      }
    }
    plan.set(JAVA_MAP, '{\n' + lines.join(',\n') + '\n}\n');
    counts.javaMapped = lines.length;
    counts.javaMissing = missing;
  } else {
    report.warnings.push('masterball catalog not found: ' + CATALOG + ' (pocket.json not written)');
  }

  // ---- todo batches (greedy by weight, heaviest first, into the lightest batch)
  const batches = { 1: [], 2: [], 3: [] };
  const load = { 1: 0, 2: 0, 3: 0 };
  for (const e of todoEntries.slice().sort((a, b) => b.weight - a.weight || a.id.localeCompare(b.id))) {
    const b = Object.keys(load).sort((x, y) => load[x] - load[y] || x - y)[0];
    batches[b].push(e);
    load[b] += e.weight;
  }
  for (const b of Object.keys(batches)) batches[b].sort((x, y) => x.id.localeCompare(y.id));
  const todo = { generated: report.generated, counts: { total: counts.total, vanilla: counts.vanilla, pattern: counts.pattern, todo: counts.todo },
    weights: load, batches };
  plan.set(path.join(GEN, 'todo.json'), JSON.stringify(todo, null, 1) + '\n');
  report.counts = counts;
  report.batchWeights = load;
  for (const card of cards) {
    const c = card.data;
    if (c.category !== 'pokemon') continue;
    for (const a of c.attacks) {
      if (!a.text) continue;
      const r = matchAttack(a.text);
      if (r.ok) for (const s of r.steps) report.patternHits[s.re] = (report.patternHits[s.re] || 0) + 1;
    }
  }

  // ---- stale generated files
  const planned = new Set([...plan.keys()].map(f => path.resolve(f)));
  const stale = [];
  for (const s of SETS) {
    const dir = path.join(SETS_DIR, s.folder);
    if (!fs.existsSync(dir)) continue;
    for (const f of fs.readdirSync(dir)) {
      const abs = path.resolve(dir, f);
      if (!f.endsWith('.ts') || planned.has(abs)) continue;
      const h = headerOf(abs);
      if (h && h.hand) {
        if (!report.hand.includes(path.relative(ROOT, abs).replace(/\\/g, '/'))) {
          handProblems++;
          report.warnings.push(`@pocket-hand ${path.relative(ROOT, abs)}: its card is no longer generated (orphan)`);
        }
      } else if (h && h.generated) stale.push(abs);
    }
  }

  // ---- write / check
  const changed = [], created = [];
  for (const [f, txt] of plan) {
    if (!fs.existsSync(f)) created.push(f);
    else if (fs.readFileSync(f, 'utf8') !== txt) changed.push(f);
  }
  const rel = f => path.relative(ROOT, f).replace(/\\/g, '/');
  if (CHECK) {
    // report.json and todo.json carry a timestamp; ignore them for "would change"
    const real = changed.filter(f => !/todo\.json$/.test(f));
    log(`check: ${created.length} new, ${real.length} changed, ${stale.length} stale files`);
    for (const f of created.slice(0, 40)) log('  + ' + rel(f));
    for (const f of real.slice(0, 40)) log('  ~ ' + rel(f));
    for (const f of stale) log('  - ' + rel(f));
    for (const w of report.warnings) log('  ! ' + w);
    if (handProblems) { log(`FAIL: ${handProblems} @pocket-hand file(s) would need changes`); process.exit(1); }
    return;
  }
  report.counts.writtenNew = created.length;
  report.counts.writtenChanged = changed.length;
  report.counts.deletedStale = stale.length;
  for (const [f, txt] of plan) {
    fs.mkdirSync(path.dirname(f), { recursive: true });
    fs.writeFileSync(f, txt);
  }
  for (const f of stale) fs.unlinkSync(f);
  fs.writeFileSync(path.join(GEN, 'report.json'), JSON.stringify(report, null, 1) + '\n');
  log(`cards ${counts.total} (prints ${counts.prints}): vanilla ${counts.vanilla}, pattern ${counts.pattern}, todo ${counts.todo}, hand ${counts.hand}`);
  log(`todo batches weight ${load[1]}/${load[2]}/${load[3]}; java map ${counts.javaMapped || 0} prints; ${created.length} new, ${changed.length} changed, ${stale.length} deleted`);
  if (report.mismatches.length) log(`${report.mismatches.length} TCGdex/flibustier mismatches (see report.json)`);
  if (handProblems) log(`WARNING: ${handProblems} @pocket-hand file(s) need a manual update (see report.json)`);
}

main().catch(e => { console.error(e); process.exit(1); });
