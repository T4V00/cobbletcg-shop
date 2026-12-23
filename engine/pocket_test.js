// 2.1.0: Pocket format rules tests (Node, on the built engine.js). Usage: node pocket_test.js [games] [--engine <file>]
// Exit code 1 on any failure. Covers: Pocket deck validation and the Pocket / paper boundary, deck pool + pickDeck,
// suggestZone, setup (bench 3, 3 point slots, opening hand 5 with a Basic), Energy Zone (none on the first player's
// turn 1, once per turn, cur / next), points (KO 1, ex 2, Mega 3, win at 3), no deck-out loss, hand cap 10, turn-limit
// draw, Pocket confusion, and bot games (SimpleTacticsAi and ProAi level 2) with 0 crashes / stalls.
// Until generated Pocket cards exist the rules run on 20-card decks of paper cards with optsJson.format = "pocket";
// the real-card section is skipped with a notice.
const fs = require('fs');
const path = require('path');
const vm = require('vm');

const root = path.join(__dirname, '..');
const argEngine = process.argv.indexOf('--engine');
const file = argEngine > 0 ? path.resolve(process.argv[argEngine + 1])
  : path.join(root, 'common/src/main/resources/assets/tcgshop/ptcg/engine.js');
const GAMES = Number(process.argv.find((a, i) => i >= 2 && /^\d+$/.test(a) && process.argv[i - 1] !== '--engine') || 24);
const ctx = { console };
ctx.globalThis = ctx;
vm.createContext(ctx);
vm.runInContext(fs.readFileSync(file, 'utf8'), ctx, { filename: 'engine.js' });
const P = ctx.PTCG;
P.init();

let pass = 0, fail = 0;
function ok(cond, what, extra) {
  if (cond) pass++;
  else { fail++; console.log('FAIL', what, extra === undefined ? '' : extra); }
}
const ZONE_KEYS = ['grass', 'fire', 'water', 'lightning', 'psychic', 'fighting', 'darkness', 'metal'];
const POINT = 'Pocket Point PKT';
const NONE = 12; // CardType.NONE
const cards = JSON.parse(P.cardsJson());
const brief = {};
for (const c of cards) brief[c.f] = c;
ok(!brief[POINT], 'the point marker is not listed in cardsJson');
const pocketCards = cards.filter(c => c.pk === 1);
const SUP = 1, STADIUM = 2; // TrainerType.SUPPORTER / STADIUM (card-types.ts)

/** 20 non-Energy, non-Stadium paper cards (max 2 per name, Pokemon first) from a house deck. */
function paperPocketDeck(seed) {
  const d60 = JSON.parse(P.buildDeck('', seed));
  const out = [], per = {};
  const take = f => {
    const c = brief[f];
    if (!c || c.st === 3 || (c.st === 2 && c.tt === STADIUM)) return; // no Energy, no Stadium (bench-size Stadiums)
    if ((per[c.n] || 0) >= 2 || out.length >= 20) return;
    per[c.n] = (per[c.n] || 0) + 1;
    out.push(f);
  };
  d60.filter(f => brief[f] && brief[f].st === 1).forEach(take);
  d60.filter(f => brief[f] && brief[f].st === 2).forEach(take);
  if (out.length < 20) for (const c of cards) { if (c.st === 1 && c.stage === 2 && !c.pk) take(c.f); if (out.length >= 20) break; }
  return out;
}

function mkMatch(id, deck1, deck2, opts, bots) {
  const b = bots || [{ level: 1 }, { level: 1 }];
  const err = P.create(id, JSON.stringify({ id: 1, name: 'A', deck: deck1, bot: b[0], zone: opts && opts.zone1 }),
    JSON.stringify({ id: 2, name: 'B', deck: deck2, bot: b[1], zone: opts && opts.zone2 }),
    JSON.stringify(Object.assign({ format: 'pocket', seed: 1234 }, opts || {})));
  return err;
}

const S = id => P._match(id).store.state;
const view = (id, me) => JSON.parse(P.view(id, me));

/** Steps the bots until the first PLAYER_TURN with no open prompt (setup done). */
function toFirstTurn(id) {
  for (let i = 0; i < 200; i++) {
    const s = S(id);
    if (s.phase === 2 && !s.prompts.some(p => p.result === undefined)) return true;
    if (!P.botStep(id)) { P.auto(id, 1); P.auto(id, 2); }
  }
  return false;
}

/** Answers every open prompt with the bots (no turn actions). */
function settle(id) {
  for (let i = 0; i < 50; i++) {
    const s = S(id);
    const open = s.prompts.filter(p => p.result === undefined);
    if (!open.length) return;
    for (const p of open) P.auto(id, p.playerId);
  }
}

function checkInvariants(id, tag) {
  const s = S(id);
  for (const pl of s.players) {
    if (pl.bench.length !== 3) { ok(false, tag + ' bench size 3', pl.bench.length); return false; }
    if (pl.prizes.length !== 3) { ok(false, tag + ' 3 point slots', pl.prizes.length); return false; }
    for (const list of [pl.hand, pl.deck, pl.discard]) {
      if (list.cards.some(c => c.fullName === POINT)) { ok(false, tag + ' point marker outside the point slots'); return false; }
    }
    for (const pr of pl.prizes) if (pr.cards.some(c => c.fullName !== POINT)) { ok(false, tag + ' real card in a point slot'); return false; }
  }
  return true;
}

// ------------------------------------------------------------------ validation and the Pocket / paper boundary

const paper20 = paperPocketDeck(11), paper20b = paperPocketDeck(22);
ok(paper20.length === 20 && paper20b.length === 20, 'paper fixtures have 20 cards', paper20.length + '/' + paper20b.length);
ok(/^NOT_POCKET:/.test(P.validateDeck(JSON.stringify(paper20), 'pocket')), 'paper cards are illegal in pocket', P.validateDeck(JSON.stringify(paper20), 'pocket'));
ok(P.validateDeck(JSON.stringify(paper20.slice(0, 19)), 'pocket') === 'DECK_SIZE:19', 'pocket deck size 20');
ok(P.validateDeck(JSON.stringify({ cards: paper20.slice(0, 19), zone: ['fire'] }), 'pocket') === 'DECK_SIZE:19', 'pocket {cards, zone} form');
ok(P.validateDeck(JSON.stringify(['Nope XYZ'].concat(paper20.slice(1))), 'pocket') === 'UNKNOWN_CARD:Nope XYZ', 'pocket unknown card');
const p60 = JSON.parse(P.buildDeck('', 5));
ok(P.validateDeck(JSON.stringify(p60)) === '', 'paper house deck still valid (no format)');
ok(P.validateDeck(JSON.stringify(p60), 'standard') === '', 'paper house deck still valid in standard');
ok(!JSON.parse(P.deckFormats(JSON.stringify(p60))).includes('pocket'), 'paper deck is not a pocket deck');
ok(JSON.parse(P.deckFormats(JSON.stringify(paper20))).length === 0, '20 paper cards: no format');
const cf = JSON.parse(P.cardFormatsJson(JSON.stringify([p60[0]])));
ok(Array.isArray(cf[p60[0]]) && !cf[p60[0]].includes('pocket'), 'paper card not legal in pocket (badges)', cf[p60[0]]);
ok(JSON.parse(P.formatsJson(true)).pocket && JSON.parse(P.formatsJson(true)).pocket.pocket === true, 'built-in pocket format');
const pocketFile = path.join(root, 'common/src/main/resources/data/tcgshop/ptcg_formats/pocket.json');
ok(fs.existsSync(pocketFile) && fs.readFileSync(pocketFile, 'utf8').replace(/\s/g, '') === JSON.stringify(JSON.parse(P.formatsJson(true)).pocket),
  'pocket.json = built-in default');
const sz = JSON.parse(P.suggestZone(JSON.stringify(paper20)));
ok(Array.isArray(sz) && sz.length >= 1 && sz.length <= 2 && sz.every(k => ZONE_KEYS.includes(k)), 'suggestZone gives 1-2 zone keys', sz);
ok(JSON.parse(P.suggestZone(JSON.stringify({ cards: paper20 }))).join() === sz.join(), 'suggestZone {cards} form');

// deck pool: pocket decks (20 + zone), no fallback across the boundary
const entries = d => { const m = {}; for (const f of d) { const c = brief[f]; const k = c.s + ' ' + c.num; m[k] = (m[k] || 0) + 1; } return Object.entries(m).map(([k, n]) => k + ' x' + n); };
const std = { id: 'std_t', name: 'Std', format: 'standard', tier: 1, weight: 1, script: 'generic', cards: entries(p60) };
let load = JSON.parse(P.loadDeckPool(JSON.stringify([std])));
ok(load.loaded === 1, 'paper pool loads', load);
ok(P.pickDeck('pocket', 3, 1) === '', 'empty pocket pool: pickDeck("pocket") = "" (no paper fallback)');
const pk = { id: 'pk_t', name: 'Pk', format: 'pocket', tier: 1, weight: 1, script: 'generic', cards: entries(paper20) };
const pk2 = { id: 'pk_z', name: 'Pk Z', format: 'pocket', tier: 1, weight: 1, script: 'generic', zone: ['Water', 'fire'], cards: entries(paper20b) };
load = JSON.parse(P.loadDeckPool(JSON.stringify([std, pk, pk2, Object.assign({}, pk, { id: 'pk_bad', cards: entries(paper20.slice(0, 18)) })])));
ok(load.loaded === 3 && load.errors.length === 1 && /pk_bad:DECK_SIZE:18/.test(load.errors[0]), 'pocket pool decks: 20 cards', load);
const pick = JSON.parse(P.pickDeck('pocket', 3, 7) || '{}');
ok(pick.format === 'pocket' && pick.deck.length === 20 && Array.isArray(pick.zone) && pick.zone.length >= 1, 'pickDeck pocket has 20 cards and a zone', pick.zone);
ok(JSON.parse(P.poolDeck('pk_z')).zone.join() === 'water,fire', 'pool zone kept (normalized)');
for (let k = 0; k < 20; k++) ok(JSON.parse(P.pickDeck('standard', 3, k)).format === 'standard', 'pickDeck standard never returns a pocket deck');
ok(JSON.parse(P.pickDeck('expanded', 3, 3)).format === 'standard', 'paper fallback to standard unchanged');
P.loadDeckPool('[]');

// ------------------------------------------------------------------ setup

{
  const err = mkMatch('s1', paper20, paper20b);
  ok(err === '', 'pocket create', err);
  const s = S('s1');
  ok(s.gameSettings.format === 17, 'Format.POCKET set', s.gameSettings.format);
  ok(s.rules.turnLimit === 30, 'default turn limit 30', s.rules.turnLimit);
  // the first player is decided (coin flip + go-first prompt) before the opening hands are dealt
  for (let i = 0; i < 10 && s.players.some(pl => pl.hand.cards.length === 0); i++) P.botStep('s1');
  for (const pl of s.players) {
    ok(pl.hand.cards.length === 5, 'opening hand 5', pl.hand.cards.length);
    ok(pl.hand.cards.some(c => c.superType === 1 && c.stage === 2), 'opening hand has a Basic');
    ok(pl.bench.length === 3, 'bench 3');
    ok(pl.prizes.length === 3, '3 point slots');
    ok(pl.zoneTypes.length >= 1, 'zone set from suggestZone', pl.zoneTypes);
  }
  ok(toFirstTurn('s1'), 'setup finishes');
  const v1 = view('s1', 1);
  ok(v1.format === 'pocket' && v1.pointsToWin === 3 && v1.turnLimit === 30 && v1.handMax === 10 && v1.benchMax === 3, 'view top level', JSON.stringify({ f: v1.format, p: v1.pointsToWin, t: v1.turnLimit }));
  ok(v1.me.points === 0 && v1.me.prizes === 3 && v1.opp.points === 0 && v1.me.bench.length === 3, 'view points / bench');
  ok(v1.me.zone && Array.isArray(v1.me.zone.types) && v1.opp.zone && 'next' in v1.opp.zone, 'view zone for both players');
  for (const pl of S('s1').players) for (const pr of pl.prizes) ok(pr.cards.length === 1 && pr.cards[0].fullName === POINT, 'point slot holds the marker');
  P.dispose('s1');
  const paperView = (() => { P.create('pp', JSON.stringify({ id: 1, name: 'A', deck: p60, bot: true }), JSON.stringify({ id: 2, name: 'B', deck: JSON.parse(P.buildDeck('', 6)), bot: true })); const v = view('pp', 1); P.dispose('pp'); return v; })();
  ok(paperView.format === '' && paperView.benchMax === 5 && paperView.pointsToWin === 6 && paperView.me.zone === undefined, 'paper view unchanged (format "")');
}

// ------------------------------------------------------------------ Energy Zone

function zoneMatch(id, zone) {
  mkMatch(id, paper20, paper20b, { zone1: zone, zone2: zone });
  toFirstTurn(id);
  return S(id);
}
{
  const s = zoneMatch('z1', ['fire']);
  const first = s.players[s.activePlayer];
  // 2.1.0: a refused action restores a state backup (new objects): re-read players by id after one
  let second = s.players[1 - s.activePlayer];
  const secondId = second.id;
  const fresh = () => S('z1').players.find(p => p.id === secondId);
  ok(s.turn === 1 && first.zoneEnergy === NONE, 'first player: no zone Energy on turn 1');
  ok(first.zoneNext !== NONE && second.zoneNext !== NONE, 'zone preview rolled for both');
  const tgt = { player: 2, slot: 1, index: 0 }; // BOTTOM_PLAYER, ACTIVE
  ok(P.act('z1', first.id, JSON.stringify({ t: 'attachZoneEnergy', target: tgt })) === 'POCKET_ZONE_EMPTY', 'turn 1 attach refused');
  P.act('z1', first.id, JSON.stringify({ t: 'pass' }));
  settle('z1');
  const s2 = S('z1');
  second = fresh();
  ok(s2.turn === 2 && s2.players[s2.activePlayer] === second, 'second player turn');
  ok(second.zoneEnergy === 2, 'zone Energy = the single zone type (fire)', second.zoneEnergy); // CardType.FIRE = 2
  const vz = view('z1', second.id);
  ok(vz.me.zone.cur === 'fire' && vz.me.zone.next === 'fire' && vz.me.zone.types.join() === 'fire', 'view zone cur / next', JSON.stringify(vz.me.zone));
  const before = second.active.cards.filter(c => c.superType === 3).length;
  const handBefore = second.hand.cards.length;
  const r1 = P.act('z1', second.id, JSON.stringify({ t: 'attachZoneEnergy', target: tgt }));
  ok(r1 === '', 'zone attach ok', r1);
  ok(second.active.cards.filter(c => c.superType === 3).length === before + 1, 'Energy attached to the Active');
  ok(second.active.energies.cards.length >= 1, 'Energy listed in energies');
  ok(second.hand.cards.length === handBefore, 'hand unchanged by a zone attach');
  ok(second.zoneEnergy === NONE && second.energyPlayedTurn === s2.turn, 'zone used, counts as the turn attachment');
  ok(P.act('z1', second.id, JSON.stringify({ t: 'attachZoneEnergy', target: tgt })) === 'POCKET_ZONE_USED', 'second attach refused');
  second = fresh();
  const vz2 = view('z1', second.id);
  ok(vz2.me.zone.cur === '' && vz2.me.used.energy === true, 'view after attach');
  const att = second.active.cards.find(c => c.superType === 3);
  ok(att && S('z1').cardNames[att.id] === att.fullName, 'zone Energy registered in cardNames');
  P.dispose('z1');
  // three types: every roll is one of them
  const s3 = zoneMatch('z3', ['grass', 'water', 'psychic']);
  const seen = new Set();
  for (let i = 0; i < 60; i++) seen.add(s3.players[0].rollZone());
  ok([...seen].every(t => [1, 3, 5].includes(t)) && seen.size === 3, 'rolls cover exactly the zone types', [...seen]);
  P.dispose('z3');
  // paper matches reject the action
  P.create('zp', JSON.stringify({ id: 1, name: 'A', deck: p60, bot: true }), JSON.stringify({ id: 2, name: 'B', deck: JSON.parse(P.buildDeck('', 6)), bot: true }));
  toFirstTurn('zp');
  const sp = S('zp');
  ok(P.act('zp', sp.players[sp.activePlayer].id, JSON.stringify({ t: 'attachZoneEnergy', target: tgt })) === 'POCKET_ZONE_EMPTY', 'paper: zone action refused');
  ok(sp.players[0].bench.length === 5 && sp.players[0].prizes.length === 6, 'paper: bench 5, 6 prizes');
  P.dispose('zp');
}

// ------------------------------------------------------------------ points

function koOpponentActive(id, tags) {
  const s = S(id);
  const me = s.players[s.activePlayer];
  const op = s.players[1 - s.activePlayer];
  const card = op.active.getPokemonCard();
  if (tags) card.tags = card.tags.concat(tags);
  op.active.damage = 999;
  P.act(id, me.id, JSON.stringify({ t: 'pass' }));
  settle(id);
  return { me, op };
}
{
  mkMatch('p1', paper20, paper20b);
  toFirstTurn('p1');
  let { me } = koOpponentActive('p1', ['ex']);
  let s = S('p1');
  const pts = pl => pl.prizes.filter(p => p.cards.length === 0).length;
  ok(pts(me) === 2 || s.winner !== -1, 'ex KO = 2 points', pts(me));
  if (s.winner === -1) {
    ok(view('p1', me.id).me.points === 2 && view('p1', me.id).me.prizes === 1, 'view points 2 / slots left 1');
    ok(me.hand.cards.every(c => c.fullName !== POINT) && me.discard.cards.every(c => c.fullName !== POINT), 'points never go to hand / discard');
    // the other player's turn: KO my active (1 point for them), then mine: KO theirs (3rd point = win)
    const r = koOpponentActive('p1');
    s = S('p1');
    ok(pts(r.me) === 1 || s.winner !== -1, 'normal KO = 1 point', pts(r.me));
    if (s.winner === -1) {
      const r2 = koOpponentActive('p1');
      s = S('p1');
      ok(s.winner === s.players.indexOf(r2.me), 'third point wins', s.winner);
    }
  }
  P.dispose('p1');
  mkMatch('p2', paper20, paper20b);
  toFirstTurn('p2');
  const r3 = koOpponentActive('p2', ['ex', 'Mega ex']);
  s = S('p2');
  ok(s.winner === s.players.indexOf(r3.me) && s.phase === 7, 'Mega ex KO = 3 points = win', s.winner);
  P.dispose('p2');

  // 2.1.0: 3rd point taken while your own Active is KO'd in the same check (both have a Bench): a win, not a draw
  mkMatch('p3', paper20, paper20b);
  toFirstTurn('p3');
  s = S('p3');
  const a = s.players[s.activePlayer], b = s.players[1 - s.activePlayer];
  for (const pl of [a, b]) {
    if (!pl.bench.some(x => x.cards.length > 0)) {
      const i = pl.deck.cards.findIndex(c => c.superType === 1 && c.stage === 2);
      const j = i >= 0 ? i : pl.hand.cards.findIndex(c => c.superType === 1 && c.stage === 2);
      const from = i >= 0 ? pl.deck : pl.hand;
      if (j >= 0) pl.bench[0].cards.push(from.cards.splice(j, 1)[0]);
    }
  }
  a.prizes[0].cards = [];
  a.prizes[1].cards = [];
  a.active.damage = 999;
  b.active.damage = 999;
  P.act('p3', a.id, JSON.stringify({ t: 'pass' }));
  settle('p3');
  s = S('p3');
  ok(s.phase === 7 && s.winner === s.players.indexOf(a), 'last point + own Active KO = win (not a draw)', s.phase + '/' + s.winner);
  P.dispose('p3');
}

// ------------------------------------------------------------------ deck-out, hand cap, turn limit, confusion

{
  mkMatch('d1', paper20, paper20b);
  toFirstTurn('d1');
  let s = S('d1');
  const op = s.players[1 - s.activePlayer];
  op.deck.cards = [];
  P.act('d1', s.players[s.activePlayer].id, JSON.stringify({ t: 'pass' }));
  settle('d1');
  s = S('d1');
  ok(s.winner === -1 && s.phase === 2 && s.players[s.activePlayer] === op, 'empty deck: no loss, the turn starts', s.phase + '/' + s.winner);
  P.dispose('d1');

  mkMatch('h1', paper20, paper20b);
  toFirstTurn('h1');
  s = S('h1');
  const op2 = s.players[1 - s.activePlayer];
  while (op2.hand.cards.length < 10 && op2.deck.cards.length) op2.hand.cards.push(op2.deck.cards.shift());
  const deckBefore = op2.deck.cards.length;
  P.act('h1', s.players[s.activePlayer].id, JSON.stringify({ t: 'pass' }));
  settle('h1');
  ok(op2.hand.cards.length === 10 && op2.deck.cards.length === deckBefore, 'hand 10: the turn draw is skipped', op2.hand.cards.length);
  const me2 = op2;
  me2.hand.cards.splice(5); // back to 5: the next draw happens
  P.act('h1', me2.id, JSON.stringify({ t: 'pass' }));
  settle('h1');
  P.act('h1', S('h1').players[S('h1').activePlayer].id, JSON.stringify({ t: 'pass' }));
  settle('h1');
  ok(me2.hand.cards.length === 6, 'under the cap the turn draw happens', me2.hand.cards.length);
  P.dispose('h1');

  mkMatch('t1', paper20, paper20b, { turnLimit: 3 });
  toFirstTurn('t1');
  for (let i = 0; i < 6 && S('t1').phase !== 7; i++) {
    const st = S('t1');
    P.act('t1', st.players[st.activePlayer].id, JSON.stringify({ t: 'pass' }));
    settle('t1');
  }
  s = S('t1');
  ok(s.phase === 7 && s.winner === 3 && s.turn === 4, 'turn limit: draw after turn 3', s.phase + '/' + s.winner + '/' + s.turn);
  ok(view('t1', 1).turnLimit === 3, 'view turnLimit');
  P.dispose('t1');

  // confusion: tails = the attack fails, no damage to itself (paper: 30 to itself, checked below for contrast)
  const confused = (id, pocket) => {
    if (pocket) mkMatch(id, paper20, paper20b);
    else P.create(id, JSON.stringify({ id: 1, name: 'A', deck: p60, bot: true }), JSON.stringify({ id: 2, name: 'B', deck: JSON.parse(P.buildDeck('', 6)), bot: true }));
    toFirstTurn(id);
    let st = S(id);
    P.act(id, st.players[st.activePlayer].id, JSON.stringify({ t: 'pass' }));
    settle(id);
    st = S(id);
    st.gameSettings.sandboxMode = true;
    st.gameSettings.sandboxAttacksCostNoEnergy = true;
    const pl = st.players[st.activePlayer];
    const atk = pl.active.getPokemonCard().attacks[0];
    pl.active.specialConditions.push(1); // CONFUSED
    pl.active.damage = 0;
    const oppDmg = st.players[1 - st.activePlayer].active.damage;
    vm.runInContext('globalThis.__rnd = Math.random; Math.random = function () { return 0.9; };', ctx); // tails
    const err = atk ? P.act(id, pl.id, JSON.stringify({ t: 'attack', name: atk.name })) : 'NO_ATTACK';
    settle(id);
    vm.runInContext('Math.random = globalThis.__rnd;', ctx);
    const out = { err, self: pl.active.damage, opp: st.players[1 - st.players.indexOf(pl)].active.damage - oppDmg, turnOver: S(id).players[S(id).activePlayer] !== pl };
    P.dispose(id);
    return out;
  };
  const cp = confused('c1', true);
  ok(cp.err === '' && cp.self === 0 && cp.opp === 0 && cp.turnOver, 'pocket confusion: tails = attack fails, no self-damage', JSON.stringify(cp));
  const cpp = confused('c2', false);
  ok(cpp.err === '' && cpp.self === 30 && cpp.turnOver, 'paper confusion unchanged (30 to itself)', JSON.stringify(cpp));
}

// ------------------------------------------------------------------ bot games

function playGame(id, d1, d2, bots, opts) {
  const err = mkMatch(id, d1, d2, opts, bots);
  if (err) return { err };
  let steps = 0, stuck = '', crash = '';
  const firstTurnZone = { checked: false, ok: true };
  try {
    while (steps < 4000) {
      const s = S(id);
      if (s.turn === 1 && s.phase === 2 && !firstTurnZone.checked) {
        firstTurnZone.checked = true;
        firstTurnZone.ok = s.players[s.activePlayer].zoneEnergy === NONE;
      }
      if (!checkInvariants(id, id)) { crash = 'invariant'; break; }
      if (!P.botStep(id)) {
        const v = view(id, 1);
        if (v.winner !== -1 || v.phase === 7) break;
        const a = P.auto(id, 1), b = P.auto(id, 2);
        if (a && b) { stuck = a + '/' + b + ' ' + JSON.stringify(v.prompt); break; }
      }
      steps++;
    }
  } catch (e) {
    crash = String(e && e.stack || e);
  }
  const s = S(id);
  const res = { steps, turn: s.turn, winner: s.winner, phase: s.phase, stuck, crash, zone1: firstTurnZone.ok,
    points: s.players.map(p => p.prizes.filter(x => x.cards.length === 0).length) };
  if (steps >= 4000 && s.phase !== 7) res.stuck = 'step cap';
  P.dispose(id);
  return res;
}

function runGames(label, deckFn, n, botsFn) {
  let crashes = 0, stalls = 0, draws = 0, wins = [0, 0];
  const t0 = Date.now();
  for (let g = 0; g < n; g++) {
    const [d1, d2] = deckFn(g);
    const r = playGame(label + g, d1, d2, botsFn(g), { seed: 900 + g });
    if (r.err) { ok(false, label + ' create', r.err); continue; }
    if (r.crash) { crashes++; console.log('  crash', label, g, r.crash.split('\n').slice(0, 3).join(' | ')); }
    if (r.stuck) { stalls++; console.log('  stall', label, g, r.stuck.slice(0, 200)); }
    ok(r.phase === 7, label + ' game ' + g + ' finished', JSON.stringify(r));
    ok(r.turn <= 31, label + ' game ' + g + ' within the turn limit', r.turn);
    ok(r.zone1, label + ' game ' + g + ' no zone Energy on turn 1');
    ok(r.winner === 3 || r.points[r.winner] === 3 || r.points.every(p => p < 3), label + ' game ' + g + ' winner consistent with points', JSON.stringify(r));
    if (r.winner === 3) draws++; else if (r.winner >= 0) wins[r.winner]++;
  }
  ok(crashes === 0 && stalls === 0, label + ': 0 crashes / stalls', crashes + '/' + stalls);
  console.log(`${label}: ${n} games, p1 ${wins[0]} p2 ${wins[1]} draws ${draws}, crashes ${crashes}, stalls ${stalls}, ${Date.now() - t0} ms`);
}

const paperDecks = g => [paperPocketDeck(300 + g * 2), paperPocketDeck(301 + g * 2)];
const nSimple = Math.ceil(GAMES * 2 / 3), nPro = GAMES - nSimple;
runGames('simple', paperDecks, nSimple, () => [{ level: 1 }, { level: 1 }]);
runGames('pro2', paperDecks, nPro, g => (g % 2 ? [{ level: 2, seed: g, ms: 120 }, { level: 1 }] : [{ level: 1 }, { level: 2, seed: g, ms: 120 }]));

// ------------------------------------------------------------------ real Pocket cards (generated sets)

const finished = pocketCards.filter(c => !c.stub);
if (finished.length < 10) {
  console.log(`NOTICE: real-card section skipped (${pocketCards.length} Pocket cards, ${finished.length} finished): run the generator first`);
} else {
  ok(pocketCards.every(c => ['A1', 'A1a', 'P-A'].includes(c.s)), 'Pocket cards only from A1 / A1a / P-A');
  const c0 = finished.find(c => c.st === 1);
  const fm = JSON.parse(P.cardFormatsJson(JSON.stringify([c0.f])))[c0.f];
  ok(fm.length === 1 && fm[0] === 'pocket', 'Pocket card legal only in pocket', fm);
  const built = [];
  for (let k = 0; k < 4; k++) {
    const d = JSON.parse(P.buildDeck('', 40 + k, 0.4, undefined, 'pocket'));
    const why = P.validateDeck(JSON.stringify(d), 'pocket');
    ok(why === '', 'pocket house deck ' + k + ' legal', why + ' (' + d.length + ')');
    ok(JSON.parse(P.deckFormats(JSON.stringify(d))).join() === 'pocket', 'pocket deck only legal in pocket');
    const z = JSON.parse(P.suggestZone(JSON.stringify(d)));
    ok(P.validateDeck(JSON.stringify({ cards: d, zone: z }), 'pocket') === '', 'deck + suggested zone legal');
    if (k === 0) {
      ok(P.validateDeck(JSON.stringify({ cards: d, zone: [] }), 'pocket') === 'ZONE_EMPTY', 'ZONE_EMPTY');
      ok(P.validateDeck(JSON.stringify({ cards: d, zone: ['fire', 'water', 'grass', 'metal'] }), 'pocket') === 'ZONE_TOO_MANY:4', 'ZONE_TOO_MANY');
      ok(P.validateDeck(JSON.stringify({ cards: d, zone: ['fairy'] }), 'pocket') === 'ZONE_BAD_TYPE:fairy', 'ZONE_BAD_TYPE');
      const three = d.slice(); three[19] = three[0]; three[18] = three[0];
      ok(/^MAX_COPIES:/.test(P.validateDeck(JSON.stringify(three), 'pocket')), 'MAX_COPIES 2');
      const withEnergy = d.slice(); withEnergy[19] = 'Fire Energy SVE';
      ok(P.validateDeck(JSON.stringify(withEnergy), 'pocket') === 'NOT_POCKET:Fire Energy', 'no Energy cards in pocket');
      const mixed = p60.slice(); mixed[0] = d.find(f => brief[f].st === 1);
      ok(/^POCKET_ONLY:/.test(P.validateDeck(JSON.stringify(mixed), 'standard')), 'Pocket card in a paper deck: POCKET_ONLY');
      ok(/^POCKET_ONLY:/.test(P.validateDeck(JSON.stringify(mixed))), 'Pocket card in a paper deck (no format): POCKET_ONLY');
    }
    built.push(d);
  }
  const stub = pocketCards.find(c => c.stub);
  if (stub) ok(JSON.parse(P.cardFormatsJson(JSON.stringify([stub.f])))[stub.f].length === 0, 'stub card legal nowhere');
  ok(JSON.parse(P.buildDeck('', 9)).every(f => !brief[f] || !brief[f].pk), 'paper house deck has no Pocket cards');
  // 2.1.0: Professor's Research does not count itself against the 10-card hand limit
  const RESEARCH = "Professor's Research P-A";
  if (brief[RESEARCH]) {
    for (const [size, want] of [[9, 10], [10, 10], [5, 6]]) {
      const d = built[0].slice();
      if (!d.includes(RESEARCH)) d[19] = RESEARCH;
      mkMatch('pr', d, built[1], { zone1: JSON.parse(P.suggestZone(JSON.stringify(d))), zone2: JSON.parse(P.suggestZone(JSON.stringify(built[1]))) });
      toFirstTurn('pr');
      const st = S('pr');
      const me = st.players[st.activePlayer];
      const all = me.hand.cards.concat(me.deck.cards);
      const r = all.find(c => c.fullName === RESEARCH);
      if (!r) { ok(false, "Professor's Research in the test deck"); P.dispose('pr'); break; }
      const rest = all.filter(c => c !== r);
      me.hand.cards = [r].concat(rest.slice(0, size - 1));
      me.deck.cards = rest.slice(size - 1);
      me.supporterTurn = 0;
      const res = P.act('pr', me.id, JSON.stringify({ t: 'play', hand: 0, target: { player: 0, slot: 0, index: 0 } }));
      settle('pr');
      ok(me.hand.cards.length === want, "Research from a hand of " + size + ' ends at ' + want, res + ' / ' + me.hand.cards.length);
      P.dispose('pr');
    }
  }
  const realDecks = g => [built[g % built.length], built[(g + 1) % built.length]];
  runGames('real', realDecks, Math.max(4, Math.floor(GAMES / 2)), g => (g % 2 ? [{ level: 2, seed: g, ms: 120 }, { level: 1 }] : [{ level: 1 }, { level: 1 }]));
}

console.log(`pocket_test: ${pass} passed, ${fail} failed`);
process.exit(fail ? 1 : 0);
