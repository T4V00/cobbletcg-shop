#!/usr/bin/env node
// 2.1.0: Pocket card smoke test. For each generated Pocket card (or one todo.json batch) it plays G Pocket bot games with a
// 20-card deck built around the card and reports engine exceptions (anything that is not a GameError), stalls and static
// data problems per card. Exit code 1 on any error or stall.
//
//   node engine/pocket/card_smoke.js [--batch N] [--games G] [--card "<fullName>"] [--stubs] [--limit K] [--verbose]
//                                    [--engine <engine.js> | --shared]
//
// By default it bundles a private engine (engine/build.js --out <tmp>) so it never races the shared engine.js;
// --shared uses common/src/main/resources/assets/tcgshop/ptcg/engine.js as is, --engine <file> any other bundle.
// Default set: every non-stub Pocket card. --batch N: the cards of todo.json batch N (stubs included, flagged).
// --stubs: include stub cards in the default set too. Games: even = SimpleTacticsAi vs SimpleTacticsAi,
// odd = ProAi level 2 (the card's side) vs SimpleTacticsAi. Math.random is seeded per card and game (reproducible).
'use strict';
const fs = require('fs');
const os = require('os');
const path = require('path');
const vm = require('vm');
const { execFileSync } = require('child_process');

const ENGINE_DIR = path.join(__dirname, '..');
const ROOT = path.join(ENGINE_DIR, '..');
const SHARED = path.join(ROOT, 'common', 'src', 'main', 'resources', 'assets', 'tcgshop', 'ptcg', 'engine.js');
const TODO = path.join(__dirname, 'gen', 'todo.json');

const argv = process.argv.slice(2);
const opt = (name, def) => { const i = argv.indexOf(name); return i >= 0 && i + 1 < argv.length ? argv[i + 1] : def; };
const flag = name => argv.includes(name);
const BATCH = opt('--batch', null);
const GAMES = Math.max(1, parseInt(opt('--games', '2'), 10) || 2);
const ONLY = opt('--card', null);
const LIMIT = parseInt(opt('--limit', '0'), 10) || 0;
const VERBOSE = flag('--verbose');
const STUBS = flag('--stubs') || BATCH !== null;
const STEP_CAP = 4000;

// ------------------------------------------------------------------ engine

let engineFile;
if (opt('--engine', null)) engineFile = path.resolve(opt('--engine'));
else if (flag('--shared')) engineFile = SHARED;
else {
  engineFile = path.join(os.tmpdir(), 'tcgshop_card_smoke_' + process.pid + '.js');
  execFileSync(process.execPath, [path.join(ENGINE_DIR, 'build.js'), '--out', engineFile], { cwd: ENGINE_DIR, stdio: 'inherit' });
}
const ctx = { console: { log() {}, warn() {}, error() {}, info() {}, debug() {} } };
ctx.globalThis = ctx;
vm.createContext(ctx);
vm.runInContext(fs.readFileSync(engineFile, 'utf8'), ctx, { filename: 'engine.js' });
if (engineFile !== SHARED && !opt('--engine', null)) { try { fs.unlinkSync(engineFile); } catch (e) { /* ignore */ } }
const P = ctx.PTCG;
P.init();

// seeded Math.random inside the engine context
vm.runInContext(`globalThis.__seed = function (s) {
  let a = s >>> 0;
  Math.random = function () { a = (a + 0x6D2B79F5) >>> 0; let t = a; t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61); return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
};`, ctx);
const seedRandom = s => ctx.__seed(s);

// ------------------------------------------------------------------ cards

const all = JSON.parse(P.cardsJson());
const brief = {};
for (const c of all) brief[c.f] = c;
const pocket = all.filter(c => c.pk === 1);
const byName = {};
for (const c of pocket) (byName[c.n] = byName[c.n] || []).push(c);
const details = JSON.parse(P.detailsJson(JSON.stringify(pocket.map(c => c.f))));
const SUPERTYPE = { POKEMON: 1, TRAINER: 2, ENERGY: 3 };
const STAGE = { BASIC: 2 }; // twinleaf Stage enum: NONE, RESTORED, BASIC, ...

let targets;
if (BATCH !== null) {
  const todo = JSON.parse(fs.readFileSync(TODO, 'utf8'));
  const entries = (todo.batches || {})[BATCH];
  if (!entries) { console.log('card_smoke: no batch ' + BATCH + ' in ' + path.relative(ROOT, TODO)); process.exit(1); }
  targets = entries.map(e => e.fullName);
} else {
  targets = pocket.filter(c => STUBS || !c.stub).map(c => c.f);
}
if (ONLY) targets = targets.filter(f => f === ONLY).concat(targets.includes(ONLY) || !brief[ONLY] ? [] : [ONLY]);
if (LIMIT > 0) targets = targets.slice(0, LIMIT);

// ------------------------------------------------------------------ static checks

function staticProblems(f) {
  const out = [];
  const c = brief[f], d = details[f];
  if (!c) return ['not registered in the engine (class missing from its set index?)'];
  if (!c.pk) out.push('not a Pocket card (set ' + c.s + ')');
  if (c.st === SUPERTYPE.ENERGY) out.push('Energy card in a Pocket set');
  if (c.st === SUPERTYPE.POKEMON && d) {
    if (!(c.hp > 0)) out.push('hp ' + c.hp);
    if (!d.attacks.length && !d.powers.length) out.push('no attacks and no abilities');
    for (const w of d.weak) if (w.v !== 20) out.push('weakness value ' + w.v + ' (Pocket = +20)');
    if (d.res.length) out.push('has Resistance (none in Pocket)');
  }
  return out;
}

/** 2.1.0: data notes that are not errors (e.g. a promo Stage 1 whose Basic is outside A1 / A1a / P-A). */
function staticNotes(f) {
  const c = brief[f];
  if (c && c.st === SUPERTYPE.POKEMON && c.stage !== STAGE.BASIC && c.ev && !byName[c.ev]) {
    return ['evolves from ' + c.ev + ', which is not a playable Pocket card (cannot be played in Pocket yet)'];
  }
  return [];
}

// ------------------------------------------------------------------ deck around a card

function pickCard(name, prefer) {
  const list = (byName[name] || []).filter(c => !c.stub || c.f === prefer);
  return list.find(c => c.s === (brief[prefer] || {}).s) || list[0] || (byName[name] || [])[0];
}

/** The card plus its evolution line (2 copies each), filled up to 20 from a Pocket house deck. */
function deckAround(f, seed) {
  const c = brief[f];
  const deck = [], per = {};
  const add = (card, n) => {
    for (let i = 0; i < n && deck.length < 20 && (per[card.n] || 0) < 2; i++) { deck.push(card.f); per[card.n] = (per[card.n] || 0) + 1; }
  };
  if (c.st === SUPERTYPE.POKEMON) {
    const line = [c];
    let cur = c;
    for (let g = 0; g < 3 && cur.ev; g++) {
      const pre = pickCard(cur.ev, null);
      if (!pre) break;
      line.unshift(pre);
      cur = pre;
    }
    line.forEach(l => add(l, 2));
  } else {
    add(c, 2);
  }
  let house = [];
  try { house = JSON.parse(P.buildDeck('', seed, 0.4, JSON.stringify(c.stub ? [] : [f]), 'pocket')); } catch (e) { house = []; }
  const names = new Set(deck.map(x => brief[x].n));
  const fits = x => { const b = brief[x]; return b && (b.st !== SUPERTYPE.POKEMON || b.stage === STAGE.BASIC || names.has(b.ev)); };
  for (let pass = 0; pass < 3 && deck.length < 20; pass++) {
    for (const x of house) {
      if (deck.length >= 20) break;
      if (!fits(x) || (per[brief[x].n] || 0) >= 2) continue;
      add(brief[x], 1);
      names.add(brief[x].n);
    }
  }
  // last resort: any non-stub Pocket Basic
  for (const b of pocket) {
    if (deck.length >= 20) break;
    if (b.st === SUPERTYPE.POKEMON && b.stage === STAGE.BASIC && !b.stub) add(b, 2);
  }
  return deck;
}

// ------------------------------------------------------------------ games

const S = id => P._match(id).store.state;
const isGameError = e => !!e && (e.constructor && /^GameError\d*$/.test(e.constructor.name) || /^[A-Z][A-Z0-9_]*$/.test(String(e.message || '')));
const where = e => String(e && e.stack || e).split('\n').slice(0, 4).map(s => s.trim()).join(' | ').slice(0, 400);

/** Wraps the match store so exceptions that are not GameErrors are recorded (they are rethrown as before). */
function instrument(id, focus, rec) {
  const m = P._match(id);
  const store = m.store;
  const dispatch = store.dispatch.bind(store);
  store.dispatch = (action, role) => {
    try {
      return dispatch(action, role);
    } catch (e) {
      if (!isGameError(e)) rec.errors.push('dispatch ' + (action && action.type) + ': ' + where(e));
      throw e;
    }
  };
  const reduce = store.reduceEffect.bind(store);
  store.reduceEffect = (state, effect) => {
    try {
      const t = effect && effect.type;
      if (t === 'ATTACK_EFFECT' && effect.source && effect.source.getPokemonCard && (effect.source.getPokemonCard() || {}).fullName === focus) rec.used.attack++;
      else if (t === 'POWER_EFFECT' && effect.card && effect.card.fullName === focus) rec.used.ability++;
      else if (t === 'TRAINER_EFFECT' && effect.trainerCard && effect.trainerCard.fullName === focus) rec.used.trainer++;
    } catch (e) { /* counting only */ }
    return reduce(state, effect);
  };
  return m;
}

function playGame(id, focus, d1, d2, bots, seed, rec) {
  seedRandom(seed);
  const err = P.create(id, JSON.stringify({ id: 1, name: 'A', deck: d1, bot: bots[0], zone: JSON.parse(P.suggestZone(JSON.stringify(d1))) }),
    JSON.stringify({ id: 2, name: 'B', deck: d2, bot: bots[1], zone: JSON.parse(P.suggestZone(JSON.stringify(d2))) }),
    JSON.stringify({ format: 'pocket', seed }));
  if (err) { rec.errors.push('create: ' + err); P.dispose(id); return; }
  const m = instrument(id, focus, rec);
  let steps = 0;
  try {
    while (steps < STEP_CAP) {
      const s = S(id);
      if (s.phase === 7) break;
      let did = false;
      for (const key of Object.keys(m.bots)) {
        let action;
        try {
          action = m.bots[key].decodeNextAction(m.store.state);
        } catch (e) {
          if (!isGameError(e)) rec.errors.push('bot ' + key + ' decide: ' + where(e));
          action = undefined;
        }
        if (!action) continue;
        const e2 = m.dispatch(action);
        if (e2) {
          const st = m.store.state;
          if (st.phase === 2 && st.players[st.activePlayer] && st.players[st.activePlayer].id === Number(key)
              && !st.prompts.some(p => p.result === undefined)) {
            P.act(id, Number(key), JSON.stringify({ t: 'pass' }));
          }
        }
        did = true;
        break;
      }
      if (!did) {
        if (S(id).phase === 7) break;
        const a = P.auto(id, 1), b = P.auto(id, 2);
        if (a && b) {
          const open = S(id).prompts.filter(p => p.result === undefined).map(p => p.type).join(',');
          rec.stalls.push(`stall at turn ${S(id).turn} (auto ${a}/${b}, prompts ${open || 'none'})`);
          break;
        }
      }
      steps++;
    }
  } catch (e) {
    rec.errors.push('crash: ' + where(e));
  }
  const s = S(id);
  if (steps >= STEP_CAP && s.phase !== 7) rec.stalls.push('step cap ' + STEP_CAP + ' at turn ' + s.turn);
  rec.games++;
  rec.turns += s.turn;
  P.dispose(id);
}

// ------------------------------------------------------------------ main

const t0 = Date.now();
let bad = 0, unused = 0, ran = 0, stubs = 0;
const results = [];
targets.forEach((f, idx) => {
  const rec = { f, games: 0, turns: 0, errors: [], stalls: [], used: { attack: 0, ability: 0, trainer: 0 }, statics: staticProblems(f) };
  results.push(rec);
  const c = brief[f];
  if (!c) { bad++; console.log(`ERR  ${f}: ${rec.statics.join('; ')}`); return; }
  if (c.stub) { stubs++; rec.stub = true; }
  const deck = deckAround(f, 7000 + idx);
  rec.deckProblem = P.validateDeck(JSON.stringify(deck), 'pocket');
  for (let g = 0; g < GAMES; g++) {
    let opp = [];
    try { opp = JSON.parse(P.buildDeck('', 100 + idx * 7 + g, 0.4, undefined, 'pocket')); } catch (e) { opp = deck; }
    if (!opp.length) opp = deck;
    const bots = g % 2 ? [{ level: 2, seed: idx + g, ms: 40 }, { level: 1 }] : [{ level: 1 }, { level: 1 }];
    const first = g % 4 >= 2; // swap seats now and then
    playGame('smoke' + idx + '_' + g, f, first ? opp : deck, first ? deck : opp, first ? bots.slice().reverse() : bots,
      (idx + 1) * 1009 + g * 31, rec);
  }
  ran++;
  const used = rec.used.attack + rec.used.ability + rec.used.trainer;
  if (!used) unused++;
  const problems = rec.errors.length + rec.stalls.length + rec.statics.length;
  if (problems) bad++;
  const tag = problems ? 'ERR ' : 'ok  ';
  for (const n of staticNotes(f)) console.log(`note ${f}: ${n}`);
  if (problems || VERBOSE) {
    console.log(`${tag} ${f}${rec.stub ? ' [stub]' : ''}: ${rec.games} games, used atk ${rec.used.attack} abil ${rec.used.ability} trainer ${rec.used.trainer}`
      + (rec.deckProblem ? ` (deck: ${rec.deckProblem})` : ''));
    const uniq = [...new Set([...rec.statics.map(s => 'static: ' + s), ...rec.errors, ...rec.stalls])];
    for (const u of uniq.slice(0, 6)) console.log('       ' + u);
    if (uniq.length > 6) console.log(`       ... ${uniq.length - 6} more`);
  }
});
console.log(`card_smoke: ${ran} cards${BATCH !== null ? ' (batch ' + BATCH + ')' : ''}, ${ran * GAMES} games, ${bad} with errors/stalls, `
  + `${unused} never used by the bots, ${stubs} stubs, ${Math.round((Date.now() - t0) / 1000)} s`);
if (VERBOSE && unused) console.log('never used: ' + results.filter(r => r.games && !(r.used.attack + r.used.ability + r.used.trainer)).map(r => r.f).join(', '));
process.exit(bad ? 1 : 0);
