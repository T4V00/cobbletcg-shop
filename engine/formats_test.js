// 1.8.0: format enforcement + deck pool tests (Node, on the built engine.js). Usage: node formats_test.js
// Exit code 1 on any failure. Covers: legal/illegal fixtures per format, reprint rule, pending sets, the Expanded ban
// list (Medicham V, Archeops), GLC (singleton / one type / Rule Box / ACE SPEC / GLC bans), retro alternatives,
// the shipped format JSON = built-in defaults, every pool deck legal in its own format, pickDeck weighting / tiers /
// exclusions / fallback, and the strict meta_decks.js (fails and lists missing cards).
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const cp = require('child_process');

const root = path.join(__dirname, '..');
const DATA = path.join(root, 'common/src/main/resources/data/tcgshop');
const ctx = { console };
ctx.globalThis = ctx;
vm.createContext(ctx);
vm.runInContext(fs.readFileSync(path.join(root, 'common/src/main/resources/assets/tcgshop/ptcg/engine.js'), 'utf8'), ctx, { filename: 'engine.js' });
const P = ctx.PTCG;
P.init();

let pass = 0, fail = 0;
function ok(cond, what, extra) {
  if (cond) pass++;
  else { fail++; console.log('FAIL', what, extra === undefined ? '' : extra); }
}
const cards = JSON.parse(P.cardsJson());
const bySetNum = {};
for (const c of cards) if (!bySetNum[c.s + ' ' + c.num]) bySetNum[c.s + ' ' + c.num] = c;
const full = (set, num) => { const c = bySetNum[set + ' ' + num]; if (!c) throw new Error('no card ' + set + ' ' + num); return c.f; };
const v = (deck, f) => P.validateDeck(JSON.stringify(deck), f);
const code = s => s.split(':')[0];
const swap = (deck, from, to, n = 1) => { const d = deck.slice(); for (let i = 0; i < n; i++) { const k = d.indexOf(from); if (k < 0) throw new Error('not in deck ' + from); d[k] = to; } return d; };

// ---- the shipped JSON files are the runtime truth and must equal the built-in defaults
const builtIn = JSON.parse(P.formatsJson(true));
for (const id of ['standard', 'expanded', 'unlimited', 'glc', 'retro']) {
  const file = path.join(DATA, 'ptcg_formats', id + '.json');
  ok(fs.existsSync(file), 'format file ' + id);
  if (!fs.existsSync(file)) continue;
  const j = JSON.parse(fs.readFileSync(file, 'utf8'));
  ok(JSON.stringify(j) === JSON.stringify(builtIn[id]), 'format file = built-in default: ' + id);
  P.loadFormats(JSON.stringify(j));
}
ok(builtIn.expanded.banned.includes('EVS 83'), 'Medicham V EVS 83 is in the Expanded ban list');
for (const b of builtIn.expanded.banned.concat(builtIn.glc.banned)) ok(!!bySetNum[b], 'ban list entry exists in the catalogue: ' + b);

// ---- pool decks (also loads the pool like the mod does)
const index = JSON.parse(fs.readFileSync(path.join(DATA, 'ptcg_decks/index.json'), 'utf8'));
const files = [];
for (const [fmt, ids] of Object.entries(index)) for (const id of ids) files.push(JSON.parse(fs.readFileSync(path.join(DATA, 'ptcg_decks', fmt, id + '.json'), 'utf8')));
const load = JSON.parse(P.loadDeckPool(JSON.stringify(files)));
ok(load.errors.length === 0, 'pool loads without errors', load.errors);
ok(load.loaded === files.length, 'every pool deck loaded', load.loaded + '/' + files.length);
ok((index.standard || []).length >= 18, 'standard pool >= 18 decks', (index.standard || []).length);
ok((index.expanded || []).length >= 12, 'expanded pool >= 12 decks', (index.expanded || []).length);
ok((index.retro || []).length >= 10, 'retro pool >= 10 decks', (index.retro || []).length);
const SCRIPTS = ['dragapult', 'basic_box', 'alakazam', 'crustle', 'slowking', 'festival_lead', 'zoroark', 'excadrill', 'generic'];
const ids = new Set();
const deckOf = {};
for (const f of files) {
  ok(!ids.has(f.id), 'unique deck id ' + f.id);
  ids.add(f.id);
  ok(SCRIPTS.includes(f.script), 'script id ' + f.id, f.script);
  ok(f.tier >= 1 && f.tier <= 3 && f.weight >= 0, 'tier/weight (0 = forced-only, 1.9.0 gym decks) ' + f.id);
  const d = JSON.parse(P.poolDeck(f.id)).deck;
  deckOf[f.id] = d;
  ok(d.length === (f.format === 'pocket' ? 20 : 60), (f.format === 'pocket' ? '20' : '60') + ' cards ' + f.id, d.length); // 2.1.0: Pocket decks
  const p = v(d, f.format);
  ok(p === '', f.id + ' legal in its own format ' + f.format, p);
}
let byFormat = {};
for (const f of files) byFormat[f.format] = (byFormat[f.format] || 0) + 1;
console.log('pool:', JSON.stringify(byFormat));

// ---- STANDARD: H/I/J marks, reprints, pending sets
const drag = deckOf.dragapult;
ok(v(drag, 'standard') === '', 'standard: Dragapult list legal');
ok(v(drag) === '', 'no format = old rules (legal)');
ok(code(v(swap(drag, full('MEG', '119'), full('PAL', '185')), 'standard')) === 'NOT_LEGAL', 'standard: Iono (G) is not legal');
ok(v(swap(drag, full('MEG', '119'), full('PAL', '185'))) === '', 'no format: Iono still accepted (old behaviour)');
ok(code(v(swap(drag, full('MEG', '119'), full('OBF', '186')), 'standard')) === 'NOT_LEGAL', 'standard: Arven (G) is not legal');
ok(v(swap(drag, full('MEG', '131'), full('BRS', '150')), 'standard') === '', 'standard: an old Ultra Ball print is legal by the reprint rule');
ok(code(v(swap(drag, full('MEG', '119'), full('M7', '17')), 'standard')) === 'NOT_LEGAL', 'standard: a pending (M7 / Flowing Fists) card is not legal');
ok(v(swap(drag, full('MEG', '119'), full('M7', '17')), 'unlimited') === '', 'unlimited: a pending card is fine');
ok(v(deckOf.crustle, 'standard') === '', 'standard: an unmarked CRI print (Prism Tower) counts as legal');
ok(code(v(drag, 'nope')) === 'UNKNOWN_FORMAT', 'unknown format code');

// ---- EXPANDED: set range + ban list
const rd = deckOf.exp_regidrago;
ok(v(rd, 'expanded') === '', 'expanded: Regidrago list legal');
ok(code(v(rd, 'standard')) === 'NOT_LEGAL', 'expanded deck is not standard');
ok(code(v(swap(rd, full('UNB', '81'), full('EVS', '83')), 'expanded')) === 'BANNED', 'expanded: Medicham V EVS 83 banned');
ok(code(v(swap(rd, full('UNB', '81'), full('EVS', '185')), 'expanded')) === 'BANNED', 'expanded: Medicham V EVS 185 banned');
ok(code(v(swap(rd, full('UNB', '81'), full('NVI', '67')), 'expanded')) === 'BANNED', 'expanded: Archeops NVI 67 banned');
ok(v(swap(rd, full('UNB', '81'), full('SIT', '147')), 'expanded') === '', 'expanded: Archeops SIT 147 legal');
ok(code(v(swap(rd, full('MEG', '131'), full('UNM', '206')), 'expanded')) === 'BANNED', 'expanded: Reset Stamp banned by name');
ok(code(v(swap(rd, full('MEG', '131'), full('BS', '92')), 'expanded')) === 'NOT_LEGAL', 'expanded: a never-reprinted Base Set card is not legal');
ok(v(swap(rd, full('MEG', '131'), full('BS', '92')), 'unlimited') === '', 'unlimited: a Base Set card is fine');
ok(v(swap(rd, full('UNB', '81'), full('EVO', '62')), 'expanded') === '', 'expanded: Evolutions reprint legal');
ok(JSON.parse(P.cardFormatsJson(JSON.stringify([full('BS', '7')])))[full('BS', '7')].includes('expanded'), 'reprint rule: Hitmonchan BS = Hitmonchan EVO (same attacks)');
ok(!JSON.parse(P.cardFormatsJson(JSON.stringify([full('BS', '71')])))[full('BS', '71')].includes('expanded'), 'reprint rule: Computer Search BS is not the BCR ACE SPEC');
ok(v(swap(rd, full('UNB', '81'), full('EVS', '83')), 'unlimited') === '', 'unlimited: Medicham V is fine');

// ---- GLC: built from the catalogue (singleton Fighting, no Rule Box)
const glcLegal = f => JSON.parse(P.cardFormatsJson(JSON.stringify([f])))[f].includes('glc');
const det = JSON.parse(P.detailsJson(JSON.stringify(cards.filter(c => c.st === 1 && Array.isArray(c.ct) && c.ct.length === 1 && c.ct[0] === 6 && c.stage === 2 && !(c.ex || []).length).map(c => c.f))));
const glc = [], names = new Set();
for (const c of cards) {
  if (glc.length >= 15) break;
  if (det[c.f] && !names.has(c.n) && glcLegal(c.f)) { glc.push(c.f); names.add(c.n); }
}
const avoid = new Set(['Professor Sycamore', 'Professor Juniper', 'Lysandre', 'Hex Maniac', 'Pokémon Research Lab']);
for (const c of cards) {
  if (glc.length >= 40) break;
  if (c.st === 2 && !names.has(c.n) && !avoid.has(c.n) && !(c.ex || []).length && glcLegal(c.f)) { glc.push(c.f); names.add(c.n); }
}
const fe = full('MEE', '14');
while (glc.length < 60) glc.push(fe);
const g0 = v(glc, 'glc');
ok(g0 === '', 'glc: singleton Fighting deck legal', g0 + ' / base ' + v(glc));
const trainer = glc[20];
ok(code(v(swap(glc, fe, trainer), 'glc')) === 'GLC_SINGLETON', 'glc: a second copy fails');
ok(v(swap(glc, fe, trainer), 'expanded') === '', 'expanded: the same deck with 2 copies is fine');
const grass = cards.find(c => c.st === 1 && Array.isArray(c.ct) && c.ct.length === 1 && c.ct[0] === 1 && c.stage === 2 && !(c.ex || []).length && glcLegal(c.f));
ok(code(v(swap(glc, fe, grass.f), 'glc')) === 'GLC_ONE_TYPE', 'glc: a Grass Pokémon fails one type');
const exFighting = cards.find(c => c.st === 1 && Array.isArray(c.ct) && c.ct[0] === 6 && (c.ex || []).includes('ex') && JSON.parse(P.cardFormatsJson(JSON.stringify([c.f])))[c.f].includes('expanded'));
ok(code(v(swap(glc, fe, exFighting.f), 'glc')) === 'GLC_RULE_BOX', 'glc: a Pokémon ex fails the Rule Box rule', exFighting && exFighting.f);
ok(code(v(swap(glc, fe, full('TEF', '157')), 'glc')) === 'GLC_ACE_SPEC', 'glc: an ACE SPEC (Prime Catcher) fails');
ok(code(v(swap(glc, fe, full('SUM', '136')), 'glc')) === 'BANNED', 'glc: Double Colorless Energy banned');
ok(code(v(swap(glc, fe, full('NVI', '67')), 'glc')) === 'BANNED', 'glc: inherits the Expanded ban list');
const gf = JSON.parse(P.deckFormats(JSON.stringify(glc)));
ok(gf.includes('glc') && gf.includes('expanded') && gf.includes('unlimited'), 'deckFormats of the GLC deck', gf.join(','));

// ---- RETRO: classic WotC or Standard 2025 (G-I), not a mix
ok(v(deckOf.retro_haymaker, 'retro') === '', 'retro: Haymaker legal');
ok(v(deckOf.retro_gardevoir_2025, 'retro') === '', 'retro: 2025 Gardevoir legal');
ok(code(v(deckOf.retro_gardevoir_2025, 'standard')) === 'NOT_LEGAL', 'retro 2025 Gardevoir is not standard today');
const mix = swap(deckOf.retro_haymaker, full('BS', '88'), full('PAL', '185'));
ok(v(mix, 'retro') !== '', 'retro: classic + 2025 mix is not legal', v(mix, 'retro'));
ok(code(v(swap(deckOf.retro_haymaker, full('BS', '88'), full('MEG', '119')), 'retro')) === 'NOT_LEGAL', 'retro: a J/I-era Supporter in a classic deck fails');
const df = JSON.parse(P.deckFormats(JSON.stringify(drag)));
ok(df.includes('standard') && df.includes('expanded') && df.includes('unlimited') && !df.includes('glc') && !df.includes('retro'), 'deckFormats(Dragapult)', df.join(','));
ok(P.deckFormats(JSON.stringify(drag.slice(0, 59))) === '[]', 'deckFormats of a 59-card deck = []');

// ---- pickDeck
const count = {};
for (let s = 1; s <= 3000; s++) { const p = JSON.parse(P.pickDeck('standard', 3, s * 7919)); count[p.id] = (count[p.id] || 0) + 1; }
const top = Object.entries(count).sort((a, b) => b[1] - a[1]);
ok(top[0][0] === 'dragapult', 'pickDeck: Dragapult is the most picked', JSON.stringify(top.slice(0, 3)));
const totalW = files.filter(f => f.format === 'standard').reduce((a, f) => a + f.weight, 0);
const share = count.dragapult / 3000, expect = 33 / totalW;
ok(Math.abs(share - expect) < 0.05, 'pickDeck: Dragapult share ~ its weight', share.toFixed(3) + ' vs ' + expect.toFixed(3));
const small = new Set();
for (let s = 1; s <= 20; s++) small.add(JSON.parse(P.pickDeck('standard', 3, s)).id);
ok(small.size >= 5, 'pickDeck: consecutive small seeds give varied decks', small.size);
let tierOk = true;
for (let s = 1; s <= 300; s++) { const p = JSON.parse(P.pickDeck('standard', 1, s)); if (p.tier !== 1) tierOk = false; }
ok(tierOk, 'pickDeck tierMin 1 only returns tier-1 decks');
let exOk = true;
for (let s = 1; s <= 300; s++) { const p = JSON.parse(P.pickDeck('standard', 1, s, JSON.stringify(['dragapult', 'basic_box']))); if (['dragapult', 'basic_box'].includes(p.id)) exOk = false; }
ok(exOk, 'pickDeck exclusions');
ok(JSON.parse(P.pickDeck('expanded', 3, 5)).format === 'expanded', 'pickDeck expanded');
ok(JSON.parse(P.pickDeck('retro', 3, 5)).format === 'retro', 'pickDeck retro');
ok(JSON.parse(P.pickDeck('glc', 3, 5)).format === 'glc', 'pickDeck glc'); // 1.8.0: GLC has its own pool now
ok(JSON.parse(P.pickDeck('unlimited', 3, 5)).format === 'standard', 'pickDeck unlimited (no pool) falls back to standard');
ok((index.glc || []).length >= 6, 'glc pool >= 6 decks', (index.glc || []).length);
ok(JSON.parse(P.pickDeck(null, 3, 5)).format === 'standard', 'pickDeck null format = standard');
const pk = JSON.parse(P.pickDeck('standard', 2, 42));
ok(pk.id && pk.name && pk.script && Array.isArray(pk.deck) && pk.deck.length === 60, 'pickDeck result shape');
ok(P.poolDeck('nope') === '', 'poolDeck unknown id = ""');

// ---- loadDeckPool rejects unresolved / short decks
const badLoad = JSON.parse(P.loadDeckPool(JSON.stringify([{ id: 'bad', format: 'standard', cards: ['ZZZ 999 x60'] }, { id: 'short', format: 'standard', cards: ['MEE 14 x59'] }])));
ok(badLoad.loaded === 0 && badLoad.errors.length === 2 && badLoad.errors[0].includes('MISSING:ZZZ 999'), 'loadDeckPool lists missing cards and short decks', JSON.stringify(badLoad));
P.loadDeckPool(JSON.stringify(files)); // restore

// ---- strict meta_decks.js
const r1 = cp.spawnSync(process.execPath, [path.join(__dirname, 'meta_decks.js'), '--check'], { encoding: 'utf8' });
ok(r1.status === 0, 'meta_decks.js --check passes', (r1.stdout || '').split('\n').slice(-4).join(' | '));
const inject = { id: 'zz_test', name: 'test', tier: 3, weight: 1, script: 'generic', src: 'test', list: [[4, 'Definitely Not A Card', 'XXX', '1'], [56, 'Fighting Energy', 'MEE', '14']] };
const r2 = cp.spawnSync(process.execPath, [path.join(__dirname, 'meta_decks.js'), '--check'], { encoding: 'utf8', env: { ...process.env, META_DECKS_INJECT: JSON.stringify(inject) } });
ok(r2.status === 1 && /MISSING CARDS/.test(r2.stdout) && /Definitely Not A Card/.test(r2.stdout), 'meta_decks.js fails and lists a missing card', r2.status);

console.log(`formats_test: ${pass} passed, ${fail} failed`);
process.exit(fail ? 1 : 0);
