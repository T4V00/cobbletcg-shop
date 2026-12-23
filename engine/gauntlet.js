// 1.8.0: ProAi gauntlet. ProAi (Hard / Champion) vs twinleaf's SimpleTacticsAi on the meta decks, in parallel workers.
// Usage: node gauntlet.js [games per level=60] [levels=2,3] [workers=cpus-1] [ms per step=250]
// Prints win rates per level and per deck pair, crashes, stalls and average / max ms per ProAi step.
// Gate (phase4_contract.md): Hard >= 75 %, Champion >= 85 %, 0 crashes.
// 1.8.0: PTCG_RESULTS=<file> (env) writes every game's result (pair, win, turns, prizes / decks left) as JSON.
// 1.8.0: PTCG_CHECK=1 (env) also fingerprints the real state's Cards around every ProAi plan and counts the steps whose
// planning changed them ("leaks": simulations writing into the real match). The gate then also requires 0 leaks.
// 2.1.0: --format pocket (anywhere in the arguments): TCG Pocket rules on the Pocket pool decks
// (data/tcgshop/ptcg_decks/index.json "pocket" ids), each seat with its deck's Energy Zone; gate Hard >= 60 %, Champion >= 65 %.
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const os = require('os');
const { fork } = require('child_process');

// 2.1.0: PTCG_ENGINE=<file> (env) plays a private bundle (node build.js --out <file>) instead of the shared engine.js
const ENGINE = process.env.PTCG_ENGINE || path.join(__dirname, '..', 'common', 'src', 'main', 'resources', 'assets', 'tcgshop', 'ptcg', 'engine.js');
const METAS = path.join(__dirname, '..', 'common', 'src', 'main', 'resources', 'data', 'tcgshop', 'ptcg_meta_decks.json');
const DECKS = path.join(__dirname, '..', 'common', 'src', 'main', 'resources', 'data', 'tcgshop', 'ptcg_decks'); // 2.1.0
// 2.1.0: --format <f> is taken out of argv so the positional arguments keep their places
let FORMAT = '';
{
  const k = process.argv.indexOf('--format');
  if (k > 1) { FORMAT = String(process.argv[k + 1] || ''); process.argv.splice(k, 2); }
}
const POCKET = FORMAT === 'pocket';
const MAX_STEPS = 4000;
const MAX_TURNS = 120; // a game still going at turn 120 counts as a stall
const MAX_GAME_MS = 10 * 60 * 1000; // 1.8.0: was 6 min; long mirror games spend minutes in SimpleTacticsAi steps when 15 workers share the CPU
let TRACE = false;

function loadEngine() {
  const ctx = { console: { log() {}, warn() {}, error() {}, info() {} } };
  ctx.globalThis = ctx;
  if (process.env.PTCG_CHECK) {
    ctx.PTCG_LEAKS = { n: 0, sample: '' };
    ctx.PTCG_AI_CHECK = (a, b) => {
      ctx.PTCG_LEAKS.n++;
      if (!ctx.PTCG_LEAKS.sample) {
        const la = a.split('\n'), lb = b.split('\n');
        const i = lb.findIndex((x, k) => x !== la[k]);
        ctx.PTCG_LEAKS.sample = (la[i] || '(none)') + '  ->  ' + (lb[i] || '(none)');
      }
    };
  }
  // 2.1.0: PTCG_POCKET_WEIGHTS='{"threat":1.3}' (env) overrides ProAi's POCKET_WEIGHTS for tuning runs
  if (process.env.PTCG_POCKET_WEIGHTS) ctx.PTCG_POCKET_WEIGHTS = JSON.parse(process.env.PTCG_POCKET_WEIGHTS);
  vm.createContext(ctx);
  vm.runInContext(fs.readFileSync(ENGINE, 'utf8'), ctx, { filename: 'engine.js' });
  ctx.PTCG.init();
  return ctx;
}

/** 2.1.0: the decks a run plays: the paper meta decks, or (pocket) the Pocket pool decks resolved by the engine. */
function loadMetas(ctx) {
  if (!POCKET) return JSON.parse(fs.readFileSync(METAS, 'utf8'));
  const ids = JSON.parse(fs.readFileSync(path.join(DECKS, 'index.json'), 'utf8')).pocket || [];
  const files = ids.map(id => JSON.parse(fs.readFileSync(path.join(DECKS, 'pocket', id + '.json'), 'utf8')));
  const load = JSON.parse(ctx.PTCG.loadDeckPool(JSON.stringify(files)));
  if (load.errors.length) console.log('pocket pool errors: ' + load.errors.join(', '));
  return ids.map(id => JSON.parse(ctx.PTCG.poolDeck(id) || 'null')).filter(d => d)
    .map(d => ({ id: d.id, name: d.name, script: d.script, cards: d.deck, zone: d.zone }));
}

/** Game g: a deck pair (each pair played both ways) and the ProAi seat. */
function setup(g, metas) {
  const pair = Math.floor(g / 2), n = metas.length;
  const i = pair % n, j = (pair * 5 + 3 + Math.floor(pair / n)) % n;
  const proDeck = g % 2 === 0 ? i : j, simpleDeck = g % 2 === 0 ? j : i;
  const proFirst = Math.floor(g / 2) % 2 === 0;
  return { proDeck, simpleDeck, proFirst };
}

function playGame(ctx, g, level, metas, ms) {
  const P = ctx.PTCG;
  const s = setup(g, metas);
  const deck = k => {
    const d = metas[k].cards;
    if (POCKET) return P.validateDeck(JSON.stringify(d), 'pocket') === '' ? d : JSON.parse(P.buildDeck('', 1000 + k, 0, '', 'pocket')); // 2.1.0
    return P.validateDeck(JSON.stringify(d)) === '' ? d : JSON.parse(P.buildDeck('', 1000 + k));
  };
  // level 4 (challenger) plays its deck's archetype script (unknown ids fall back to the generic weights)
  const script = level >= 4 ? metas[s.proDeck].script || metas[s.proDeck].id.replace(/^ns_/, '') : undefined;
  const pro = { id: s.proFirst ? 1 : 2, name: 'Pro', deck: deck(s.proDeck), bot: { level, seed: 7919 * g + level, ms, script } };
  const simple = { id: s.proFirst ? 2 : 1, name: 'Simple', deck: deck(s.simpleDeck), bot: true };
  if (POCKET) { pro.zone = metas[s.proDeck].zone; simple.zone = metas[s.simpleDeck].zone; } // 2.1.0
  const a = s.proFirst ? pro : simple, b = s.proFirst ? simple : pro;
  const id = 'g' + level + '_' + g;
  const res = { g, level, pair: metas[s.proDeck].id + ' vs ' + metas[s.simpleDeck].id, win: false, crash: '', stall: false, turns: 0, steps: 0, ms: 0 };
  const t0 = Date.now();
  try {
    const err = POCKET ? P.create(id, JSON.stringify(a), JSON.stringify(b), JSON.stringify({ format: 'pocket', seed: 104729 * g + level })) // 2.1.0
      : P.create(id, JSON.stringify(a), JSON.stringify(b));
    if (err) { res.crash = 'create: ' + err; return res; }
    let view;
    for (;;) {
      if (res.steps >= MAX_STEPS || Date.now() - t0 > MAX_GAME_MS) { res.stall = res.steps >= MAX_STEPS ? 'steps' : 'time'; break; }
      const s0 = Date.now();
      const acted = P.botStep(id);
      res.steps++;
      if (TRACE && (res.steps % 25 === 0 || Date.now() - s0 > 2000)) {
        const v = JSON.parse(P.view(id, 1));
        console.log(`  step ${res.steps} turn ${v.turn} ${Date.now() - s0} ms (game ${Math.round((Date.now() - t0) / 1000)} s) prizes ${v.me && v.me.prizes}-${v.opp && v.opp.prizes} deck ${v.me && v.me.deck}-${v.opp && v.opp.deck}`);
      }
      if (res.steps % 20 === 0 && JSON.parse(P.view(id, 1)).turn > MAX_TURNS) { res.stall = 'turns'; break; }
      if (!acted) {
        view = JSON.parse(P.view(id, 1));
        if (view.winner !== -1 || view.phase === 7) break;
        const x = P.auto(id, 1), y = P.auto(id, 2);
        if (x && y) { res.stall = 'auto'; break; }
      }
    }
    view = JSON.parse(P.view(id, 1));
    res.turns = view.turn;
    const proIndex = s.proFirst ? 0 : 1;
    res.win = view.winner === proIndex;
    res.draw = view.winner !== 0 && view.winner !== 1;
    // 1.8.0: end state for PTCG_RESULTS dumps (prizes left and deck sizes, ProAi first)
    const pv = s.proFirst ? view.me : view.opp, sv = s.proFirst ? view.opp : view.me;
    res.end = { proPrizes: pv && pv.prizes, simplePrizes: sv && sv.prizes, proDeck: pv && pv.deck, simpleDeck: sv && sv.deck, proFirst: s.proFirst };
    if (POCKET) { res.end.proPoints = pv && pv.points; res.end.simplePoints = sv && sv.points; } // 2.1.0
  } catch (e) {
    res.crash = String(e && e.stack || e).slice(0, 400);
  } finally {
    try { P.dispose(id); } catch (e) { /* ignore */ }
  }
  res.ms = Date.now() - t0;
  return res;
}

if (process.argv[2] === '--one') {
  // node gauntlet.js --one <level> <game>: one traced game
  TRACE = true;
  const ctx = loadEngine();
  const metas = loadMetas(ctx); // 2.1.0
  console.log(JSON.stringify(playGame(ctx, Number(process.argv[4]), Number(process.argv[3]), metas, 250)), JSON.stringify(ctx.PTCG_AI));
  process.exit(0);
}

if (process.argv[2] === '--worker') {
  const jobs = JSON.parse(process.argv[3]);
  const ms = Number(process.argv[4]) || 250;
  const ctx = loadEngine();
  const metas = loadMetas(ctx); // 2.1.0
  for (const job of jobs) {
    process.send({ start: job });
    const before = Object.assign({}, ctx.PTCG_AI || {});
    const r = playGame(ctx, job.g, job.level, metas, ms);
    const st = ctx.PTCG_AI || {};
    r.aiSteps = (st.steps || 0) - (before.steps || 0);
    r.aiMs = (st.ms || 0) - (before.ms || 0);
    r.aiSims = (st.sims || 0) - (before.sims || 0);
    r.aiTimeouts = (st.timeouts || 0) - (before.timeouts || 0);
    r.aiFallbacks = (st.fallbacks || 0) - (before.fallbacks || 0);
    r.aiMaxMs = st.maxMs || 0;
    if (ctx.PTCG_LEAKS) { r.leaks = ctx.PTCG_LEAKS.n; r.leakSample = ctx.PTCG_LEAKS.sample.slice(0, 400); ctx.PTCG_LEAKS.n = 0; ctx.PTCG_LEAKS.sample = ''; }
    process.send(r);
  }
  process.exit(0);
}

const games = Number(process.argv[2] || 60);
const levels = (process.argv[3] || '2,3').split(',').map(Number);
const workers = Math.max(1, Number(process.argv[4] || Math.max(1, os.cpus().length - 1)));
const ms = Number(process.argv[5] || 250);
const jobs = [];
for (const level of levels) for (let g = 0; g < games; g++) jobs.push({ g, level });
// spread long and short jobs across the workers
const slices = Array.from({ length: Math.min(workers, jobs.length) }, () => []);
jobs.forEach((j, k) => slices[k % slices.length].push(j));
const results = [];
const watch = [];
// a botStep that never returns (an engine loop) would hang a worker: kill it and count its game as a stall
const HANG_MS = MAX_GAME_MS + 2 * 60 * 1000;
const dog = setInterval(() => {
  for (const w of watch) {
    if (w.job && Date.now() - w.last > HANG_MS) {
      console.log(`  worker hung on level ${w.job.level} game ${w.job.g}: killed (stall)`);
      results.push({ g: w.job.g, level: w.job.level, pair: 'hung', win: false, crash: '', stall: true, turns: 0, steps: 0, ms: HANG_MS });
      w.job = null;
      w.child.kill();
    }
  }
}, 10000);
const t0 = Date.now();
let done = 0, exited = 0;
console.log(`gauntlet${POCKET ? ' (pocket)' : ''}: ${games} games x levels ${levels.join(',')} on ${slices.length} workers, ${ms} ms per step`);
for (const slice of slices) {
  const child = fork(__filename, ['--worker', JSON.stringify(slice), String(ms)].concat(FORMAT ? ['--format', FORMAT] : []), { stdio: ['ignore', 'inherit', 'inherit', 'ipc'] }); // 2.1.0: + format
  const w = { child, job: null, last: Date.now() };
  watch.push(w);
  child.on('message', r => {
    w.last = Date.now();
    if (r.start) { w.job = r.start; return; }
    w.job = null;
    results.push(r);
    done++;
    if (done % 10 === 0 || done === jobs.length) console.log(`  ${done}/${jobs.length} games (${Math.round((Date.now() - t0) / 1000)} s)`);
  });
  child.on('exit', () => { if (++exited === slices.length) maybeReport(true); });
}

let reported = false;
function maybeReport(all) {
  if (reported || (!all && results.length < jobs.length)) return;
  clearInterval(dog);
  if (results.length < jobs.length) console.log(`WARNING: ${jobs.length - results.length} games lost (a worker died)`);
  reported = true;
  const name = l => ['easy', 'normal', 'hard', 'champion', 'challenger'][l];
  let gateOk = true;
  for (const level of levels) {
    const rs = results.filter(r => r.level === level);
    const played = rs.filter(r => !r.crash && !r.stall);
    const wins = played.filter(r => r.win).length;
    const rate = played.length ? wins / played.length : 0;
    const se = played.length ? Math.sqrt(rate * (1 - rate) / played.length) : 0;
    const crashes = rs.filter(r => r.crash).length, stalls = rs.filter(r => r.stall).length;
    const steps = rs.reduce((a, r) => a + (r.aiSteps || 0), 0), aiMs = rs.reduce((a, r) => a + (r.aiMs || 0), 0);
    const sims = rs.reduce((a, r) => a + (r.aiSims || 0), 0), tos = rs.reduce((a, r) => a + (r.aiTimeouts || 0), 0);
    const fbs = rs.reduce((a, r) => a + (r.aiFallbacks || 0), 0), maxMs = rs.reduce((a, r) => Math.max(a, r.aiMaxMs || 0), 0);
    const turns = played.length ? played.reduce((a, r) => a + r.turns, 0) / played.length : 0;
    const gate = POCKET ? (level === 2 ? 0.60 : 0.65) : (level === 2 ? 0.75 : 0.85); // 2.1.0: Pocket gates (phase7_contract.md)
    const leaks = rs.reduce((a, r) => a + (r.leaks || 0), 0);
    const pass = rate >= gate && crashes === 0 && stalls === 0 && leaks === 0;
    if (!pass) gateOk = false;
    console.log(`\n== ${name(level)} (level ${level}): ${wins}/${played.length} wins = ${(rate * 100).toFixed(1)} % (+-${(1.96 * se * 100).toFixed(1)} % 95% CI), `
      + `draws ${played.filter(r => r.draw).length}, crashes ${crashes}, stalls ${stalls}, avg turns ${turns.toFixed(1)}`);
    console.log(`   ProAi: ${steps} steps, ${(aiMs / Math.max(1, steps)).toFixed(1)} ms/step avg, max ${maxMs} ms, ${(sims / Math.max(1, steps)).toFixed(1)} sims/step, `
      + `${tos} time-outs, ${fbs} fallbacks · gate ${gate * 100} %: ${pass ? 'PASS' : 'FAIL'}`);
    const pairs = {};
    for (const r of played) { const p = pairs[r.pair] = pairs[r.pair] || [0, 0]; p[1]++; if (r.win) p[0]++; }
    for (const k of Object.keys(pairs).sort()) console.log(`   ${k.padEnd(34)} ${pairs[k][0]}/${pairs[k][1]}`);
    if (process.env.PTCG_CHECK) {
      console.log(`   isolation check: ${leaks} leaking steps`);
      const sample = rs.find(r => r.leakSample);
      if (sample) console.log('   first leak (game ' + sample.g + '): ' + sample.leakSample);
    }
    for (const r of rs.filter(x => x.crash)) console.log('   CRASH game ' + r.g + ': ' + r.crash);
    for (const r of rs.filter(x => x.stall)) console.log(`   STALL game ${r.g} (${r.stall}): ${r.pair}, turn ${r.turns}, ${r.steps} steps, ${Math.round(r.ms / 1000)} s`);
  }
  if (process.env.PTCG_RESULTS) fs.writeFileSync(process.env.PTCG_RESULTS, JSON.stringify(results)); // 1.8.0: per-game dump
  console.log(`\ntotal ${Math.round((Date.now() - t0) / 1000)} s · gates ${gateOk ? 'PASS' : 'FAIL'}`);
  process.exitCode = gateOk ? 0 : 1;
}
