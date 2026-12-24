// 2.7.2: plays the "N's" cards (GitHub issue 3) in a real match. Usage: node ncards_test.js
const fs = require('fs'), path = require('path'), vm = require('vm');
const ctx = { console }; ctx.globalThis = ctx; vm.createContext(ctx);
vm.runInContext(fs.readFileSync(path.join(__dirname, '..', 'common/src/main/resources/assets/tcgshop/ptcg/engine.js'), 'utf8'), ctx);
const P = ctx.PTCG; P.init();
let pass = 0, fail = 0;
const ok = (c, w, x) => { if (c) pass++; else { fail++; console.log('FAIL', w, x === undefined ? '' : x); } };
const V = id => JSON.parse(P.view(id, 1));
let n = 0;
const D0 = 'Darkness Energy SVE';
/** A match on player 1's turn with the given hand; bench and active are put in play directly. */
function setup(active, bench, hand, discard) {
  const id = 'n' + (n++), fill = "N's Zorua JTG";
  const deck = [active, ...bench, ...hand, ...discard];
  for (let i = 0; i < 3; i++) deck.push('Budew ASC', 'Torchic JTG', 'Swinub JTG').valueOf(); while (deck.length < 60) deck.push('Darkness Energy SVE');
  const e = P.create(id, JSON.stringify({ id: 1, name: 'A', deck, bot: false }), JSON.stringify({ id: 2, name: 'B', deck, bot: false }));
  if (e) throw new Error('create ' + e);
  for (let i = 0; i < 600; i++) { const v = V(id); if (v.phase === 2 || v.turn >= 1 && !v.prompt && v.me) break; P.auto(id, 1); P.auto(id, 2); }
  const m = P._match(id), st = m.store.state;
  const me = st.players.find(p => p.id === 1);
  if (!me) throw new Error('no players: ' + [active, ...bench, ...hand, ...discard].join(' | '));
  st.activePlayer = st.players.indexOf(me); st.turn = Math.max(st.turn, 3);
  const all = [me.deck, me.hand, me.discard, me.active, ...me.bench, ...me.prizes];
  const pull = f => { for (const l of all) { const i = l.cards.findIndex(c => c.fullName === f); if (i >= 0) return l.cards.splice(i, 1)[0]; } throw new Error('no ' + f); };
  const a = pull(active), b = bench.map(pull), h = hand.map(pull), d = discard.map(pull);
  for (const l of [me.hand, me.discard, me.active, ...me.bench]) { me.deck.cards.push(...l.cards); l.cards.length = 0; }
  me.active.cards.push(a); b.forEach((c, i) => me.bench[i].cards.push(c)); me.hand.cards.push(...h); me.discard.cards.push(...d);
  const give = names => { // extra attached cards, taken from a second match built with them
    const id2 = 'x' + (n++), d = names.slice(); while (d.length < 60) d.push(d.length < 58 ? D0 : fill);
    P.create(id2, JSON.stringify({ id: 1, name: 'A', deck: d, bot: false }), JSON.stringify({ id: 2, name: 'B', deck: d, bot: false }));
    const pl = P._match(id2).store.state.players.find(p => p.id === 1), pool = [pl.deck, pl.hand, pl.discard, pl.active, ...pl.bench, ...pl.prizes].flatMap(l => l.cards);
    let k = 9000; for (const f of names) { const c = pool.splice(pool.findIndex(x => x.fullName === f), 1)[0]; c.id = k++; me.active.cards.push(c); }
  };
  return { id, me, st, m, pull, give };
}
module.exports = { P, V, setup, ok, done: () => { console.log(`ncards_test: ${pass} passed, ${fail} failed`); process.exitCode = fail ? 1 : 0; } };
const D = 'Darkness Energy SVE';
const play = (s, f, target) => P.act(s.id, 1, JSON.stringify({ t: 'play', hand: V(s.id).me.handCards.indexOf(f), target: target || { player: 2, slot: 0, index: 0 } }));
const clear = (s, max = 12) => { for (let i = 0; i < max; i++) if (P.auto(s.id, 1) === 'NO_PROMPT' && P.auto(s.id, 2) === 'NO_PROMPT') break; };
if (require.main === module) {
  const BENCHED = "N's Reshiram JTG";
  for (const f of ["N's PP Up JTG", "N's PP Up ASC", "N's PP Up2 ASC"]) {
    const s = setup("N's Zorua JTG", [BENCHED, 'Budew ASC'], [f], [D]);
    const e = play(s, f); ok(!e, f + ' can be played', e);
    const p = V(s.id).prompt;
    ok(p && p.kind === 'attach' && p.targets.length === 1 && p.targets[0].f === BENCHED, f + " offers only the benched N's Pokemon", JSON.stringify(p && p.targets));
    if (p) { const r = P.resolve(s.id, 1, p.id, JSON.stringify([{ to: { player: 2, slot: 2, index: 0 }, index: 0 }])); ok(!r, f + ' accepts the answer', r); }
    const v = V(s.id);
    ok(v.me.bench[0].en.length === 1, f + ' attaches the Energy', JSON.stringify(v.me.bench[0]));
    ok(v.me.discard.includes(f) && !v.me.supporter.length && !v.me.handCards.includes(f), f + ' goes to the discard pile', JSON.stringify([v.me.discard, v.me.supporter, v.me.handCards]));
  }
  { // N's Castle: free retreat
    const s = setup("N's Reshiram JTG", ["N's Zorua JTG"], ["N's Castle JTG"], []);
    const e = play(s, "N's Castle JTG"); ok(!e, 'Castle can be played', e); clear(s);
    ok(V(s.id).me.retreatOk && V(s.id).me.retreatCost === 0, "Castle: N's Pokemon retreat for free", V(s.id).me.retreatCost);
    const r = P.act(s.id, 1, JSON.stringify({ t: 'retreat', bench: 0 })); ok(!r && V(s.id).me.active.f === "N's Zorua JTG", 'Castle: retreats', r);
  }
  for (const f of ["N's Zoroark ex JTG", "N's Zoroark ex ASC", "N's Zoroark exSIR JTG"]) { // Trade and Night Joker
    const s = setup(f, ["N's Darmanitan JTG"], ["N's Zorua JTG"], []);
    s.me.active.cards.push(s.pull(D), s.pull(D));
    const a = P.act(s.id, 1, JSON.stringify({ t: 'ability', name: 'Trade', target: { player: 2, slot: 1, index: 0 } }));
    ok(!a, f + ' Trade', a); clear(s);
    ok(V(s.id).me.handCards.length === 2, f + ' Trade draws 2', V(s.id).me.handCards.length);
    const k = P.act(s.id, 1, JSON.stringify({ t: 'attack', name: 'Night Joker' })); ok(!k, f + ' Night Joker', k);
    const p = V(s.id).prompt; ok(p && /ttack/.test(p.kind + p.type), f + ' Night Joker asks for the attack', p && p.kind);
    clear(s); const v = V(s.id); ok(!v.myTurn || v.lastAttack, f + ' Night Joker resolves', v.lastAttack);
  }
  for (const f of ['N BWP', 'N NVI', 'N2 NVI', 'N DEX', 'N FCO', 'N FCO 105a', "N's Resolve CEC", "N's Resolve CEC 232", "N's Plot SV11B", "N's PlotFA SV11B", "N's PlotSIR SV11B"]) {
    const plan = /Plot/.test(f), s = setup(plan ? "N's Zorua JTG" : /Resolve/.test(f) ? 'Dragonite V EVS' : "N's Zorua JTG", ["N's Reshiram JTG"], [f], [D]);
    if (plan) s.me.bench[0].cards.push(s.pull(D));
    const e = play(s, f); ok(!e, f + ' can be played', e); clear(s);
    const v = V(s.id); ok(v.me.discard.includes(f), f + ' ends in the discard pile', JSON.stringify([v.me.discard, v.me.supporter, v.prompt && v.prompt.type]));
    if (f[1] === ' ') ok(v.me.handCards.length === v.me.prizes, f + ' draws one card per prize', v.me.handCards.length + '/' + v.me.prizes);
    if (plan) ok(v.me.active.en.length === 1, f + ' moves the Energy', JSON.stringify(v.me.active.en));
  }
  { // a Tool that looks for itself at the end of a turn must not block it (it froze the match)
    const s = setup("N's Zorua JTG", ["N's Reshiram JTG"], ['Buffer Piece AR'], []);
    const e = P.act(s.id, 1, JSON.stringify({ t: 'play', hand: 0, target: { player: 2, slot: 1, index: 0 } })); ok(!e && V(s.id).me.active.tools.length === 1, 'Buffer Piece attaches', e);
    for (const id of [1, 2]) { const r = P.act(s.id, id, '{"t":"pass"}'); ok(!r, 'Buffer Piece: player ' + id + ' can end the turn', r); clear(s); }
    const v = V(s.id); ok(v.me.active.tools.length === 0 && v.me.discard.includes('Buffer Piece AR'), 'Buffer Piece is discarded after the opponent turn', JSON.stringify([v.me.active.tools, v.me.discard]));
  }
  // every attack of the other N's Pokemon resolves
  const all = JSON.parse(P.cardsJson()).filter(c => c.st === 1 && c.n.startsWith("N's"));
  for (const c of all) {
    const det = JSON.parse(P.detailsJson(JSON.stringify([c.f])))[c.f];
    for (const at of (det.attacks || det.atk || [])) {
      const s = setup(c.f, ["N's Darmanitan JTG"], [], []);
      const types = { 0: 'x' };
      for (let i = 0; i < 2; i++) for (const t of JSON.parse(P.energiesJson())) { const o = s.m.store.state.players.find(p => p.id === 2); void o; s.extra = (s.extra || []).concat(t.f); }
      s.give(s.extra);
      const e = P.act(s.id, 1, JSON.stringify({ t: 'attack', name: at.name || at.n })); ok(!e, c.f + ' ' + (at.name || at.n), e); clear(s);
      ok(!V(s.id).myTurn || V(s.id).prompt === null, c.f + ' attack ends', V(s.id).prompt && V(s.id).prompt.type);
    }
  }
  module.exports.done();
}
