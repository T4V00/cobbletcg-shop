// 1.8.0: NPC deck pools by format, generated from the decklists below (strict: no padding, no silent fixes).
// Each line is [count, name, set, number] as printed on limitlesstcg.com. Resolution order:
//   1. the exact set + number (names compared without accents/punctuation)
//   2. the same name in the same set (number differs)
//   3. a printing of the same name that is legal in the deck's format (reprint)
//   4. SUBS: an explicit, documented replacement for a card the engine lacks
// Anything else is MISSING: the script lists every missing card and exits with code 1 without writing.
// Then every deck must load through the engine's loadDeckPool and pass validateDeck(deck, format).
// Output: common/src/main/resources/data/tcgshop/ptcg_decks/<format>/<id>.json + index.json,
//         plus the legacy data/tcgshop/ptcg_meta_decks.json (the standard pool) and engine/meta_decks.json.
// Usage: node meta_decks.js [--check]   (--check = verify only, write nothing)
const fs = require('fs');
const path = require('path');
const vm = require('vm');

const root = path.join(__dirname, '..');
const ctx = { console };
ctx.globalThis = ctx;
vm.createContext(ctx);
vm.runInContext(fs.readFileSync(path.join(root, 'common/src/main/resources/assets/tcgshop/ptcg/engine.js'), 'utf8'), ctx, { filename: 'engine.js' });
const P = ctx.PTCG;
P.init();
const CHECK_ONLY = process.argv.includes('--check');
const DATA = path.join(root, 'common/src/main/resources/data/tcgshop');
// the format JSON files are the runtime truth: load them like the mod does
const fdir = path.join(DATA, 'ptcg_formats');
if (fs.existsSync(fdir)) for (const f of fs.readdirSync(fdir).filter(x => x.endsWith('.json'))) P.loadFormats(fs.readFileSync(path.join(fdir, f), 'utf8'));

const cards = JSON.parse(P.cardsJson());
const norm = s => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[^a-z0-9]/g, '');
const bySetNum = {}, byName = {};
for (const c of cards) {
  const k = c.s + ' ' + c.num;
  if (!bySetNum[k]) bySetNum[k] = c;
  (byName[norm(c.n)] = byName[norm(c.n)] || []).push(c);
}
const legalCache = {};
function legalIn(f, format) {
  const k = f + '|' + format;
  if (legalCache[k] === undefined) legalCache[k] = JSON.parse(P.cardFormatsJson(JSON.stringify([f])))[f].includes(format);
  return legalCache[k];
}

/** Explicit replacements for cards the engine does not have (name -> [name, set?]). Reported in the output. */
const SUBS = {
  'Greedent ex': ['Squawkabilly ex', 'PAL'], // 1.8.0: OBF 179 is not in the engine; another Basic draw engine
  'Double Turbo Energy': ['Reversal Energy', 'PAL'], // 1.8.0: retro 2025 only: the 1.7 Terapagos list had the rotated (F) Double Turbo
  'Raichu V': ['Iron Hands ex', 'PAR'] // 1.8.0: retro 2025 only: the 1.7 Miraidon list had the rotated (F) Raichu V
};
/** The same printing under the engine's (machine-translated) name. */
const ALIASES = {
  'Voltaic Lightning Energy': 'Voltaic [L] Energy',
  'Growing Grass Energy': 'Growing [G] Energy' // 1.8.0: POR 86 (vendor grow-grass-energy.ts)
};

// ------------------------------------------------------------------ STANDARD (TEF-DLR, H/I/J), Limitless shares 2026-12
const STANDARD = [
  { id: 'dragapult', name: 'Dragapult ex', tier: 1, weight: 33.0, script: 'dragapult', src: 'limitlesstcg.com/decks/list/30015', list: [
    [4, 'Dreepy', 'TWM', '128'], [4, 'Drakloak', 'TWM', '129'], [3, 'Dragapult ex', 'TWM', '130'], [2, 'Budew', 'ASC', '16'], [2, 'Munkidori', 'TWM', '95'],
    [1, 'Dunsparce', 'TEF', '128'], [1, 'Dudunsparce', 'TEF', '129'], [1, 'Dudunsparce ex', 'JTG', '121'], [1, 'Meowth ex', 'POR', '62'],
    [1, 'Fezandipiti ex', 'ASC', '142'], [4, "Lillie's Determination", 'MEG', '119'], [3, "Boss's Orders", 'MEG', '114'], [2, 'Crispin', 'SCR', '133'],
    [1, "Rosa's Encouragement", 'POR', '84'], [1, 'Judge', 'POR', '76'], [4, 'Buddy-Buddy Poffin', 'TEF', '144'], [4, 'Poké Pad', 'POR', '81'],
    [4, 'Crushing Hammer', 'POR', '71'], [3, 'Ultra Ball', 'MEG', '131'], [2, 'Night Stretcher', 'ASC', '196'], [1, 'Unfair Stamp', 'TWM', '165'],
    [2, 'Risky Ruins', 'MEG', '127'], [3, 'Psychic Energy', 'MEE', '13'], [3, 'Fire Energy', 'MEE', '10'], [3, 'Darkness Energy', 'MEE', '15']] },
  { id: 'basic_box', name: 'Basic Box (Mega Kangaskhan ex)', tier: 1, weight: 11.8, script: 'basic_box', src: 'limitlesstcg.com/decks/list/32026', list: [
    [4, 'Mega Kangaskhan ex', 'MEG', '104'], [3, 'Meowth ex', 'POR', '62'], [2, "Lillie's Clefairy ex", 'JTG', '56'], [2, 'Latias ex', 'SSP', '76'],
    [2, 'Teal Mask Ogerpon ex', 'TWM', '25'], [1, 'Iron Leaves ex', 'TEF', '25'], [1, 'Passimian', 'SSP', '111'], [1, 'Chien-Pao', 'SSP', '56'],
    [1, 'Wellspring Mask Ogerpon ex', 'TWM', '64'], [1, 'Raging Bolt ex', 'TEF', '123'], [1, 'Fezandipiti ex', 'ASC', '142'], [1, 'Talonflame ex', 'DLR', '88'],
    [4, 'Crispin', 'SCR', '133'], [2, 'Cyrano', 'SSP', '170'], [2, "Boss's Orders", 'MEG', '114'], [1, "Ciphermaniac's Codebreaking", 'TEF', '145'],
    [1, 'Judge', 'POR', '76'], [4, 'Ultra Ball', 'MEG', '131'], [4, 'Energy Switch', 'MEG', '115'], [2, 'Night Stretcher', 'ASC', '196'],
    [1, 'Glass Trumpet', 'SCR', '135'], [1, 'Unfair Stamp', 'TWM', '165'], [1, "Lillie's Pearl", 'JTG', '151'], [3, 'Area Zero Underdepths', 'SCR', '131'],
    [6, 'Grass Energy', 'MEE', '9'], [3, 'Psychic Energy', 'MEE', '13'], [2, 'Fighting Energy', 'MEE', '14'], [2, 'Lightning Energy', 'MEE', '12'],
    [1, 'Water Energy', 'MEE', '11']] },
  { id: 'slowking', name: 'Slowking Seek Inspiration', tier: 1, weight: 7.4, script: 'slowking', src: 'limitlesstcg.com/decks/list/32031', list: [
    [3, 'Slowpoke', 'SCR', '57'], [3, 'Slowking', 'SCR', '58'], [3, 'Mega Kangaskhan ex', 'MEG', '104'], [2, 'Latias ex', 'SSP', '76'], [2, 'Kyurem', 'SFA', '47'],
    [1, 'Metagross', 'CRI', '61'], [1, 'Annihilape', 'PBL', '41'], [1, 'Drapion', 'POR', '52'], [1, 'Munkidori', 'TWM', '95'],
    [1, "Lillie's Clefairy ex", 'JTG', '56'], [1, 'Meowth ex', 'POR', '62'], [1, 'Zeraora', 'DRI', '78'], [1, 'Mew ex', '30C', '66'],
    [1, 'Fezandipiti ex', 'ASC', '142'], [4, "Lillie's Determination", 'MEG', '119'], [3, "Ciphermaniac's Codebreaking", 'TEF', '145'],
    [1, 'Crispin', 'SCR', '133'], [4, 'Ultra Ball', 'MEG', '131'], [3, 'Poké Pad', 'POR', '81'], [3, 'Night Stretcher', 'ASC', '196'],
    [3, 'Wondrous Patch', 'PFL', '94'], [1, 'Switch', 'MEG', '130'], [1, 'Secret Box', 'TWM', '163'], [1, 'Powerglass', 'SFA', '63'],
    [4, 'Academy at Night', 'SFA', '54'], [4, 'Telepathic Psychic Energy', 'POR', '88'], [3, 'Psychic Energy', 'MEE', '13'],
    [2, 'Darkness Energy', 'MEE', '15'], [1, 'Boomerang Energy', 'TWM', '166']] },
  { id: 'ns_zoroark', name: "N's Zoroark ex", tier: 1, weight: 7.2, script: 'zoroark', src: 'limitlesstcg.com/decks/list/32027', list: [
    [4, "N's Zorua", 'JTG', '97'], [4, "N's Zoroark ex", 'JTG', '98'], [2, 'Munkidori', 'TWM', '95'], [2, 'Pecharunt ex', 'SFA', '39'],
    [2, "N's Zekrom", 'ASC', '155'], [1, 'Fezandipiti ex', 'ASC', '142'], [1, 'Meowth ex', 'POR', '62'], [1, 'Budew', 'ASC', '16'],
    [4, "Lillie's Determination", 'MEG', '119'], [3, "Boss's Orders", 'MEG', '114'], [1, "Janine's Secret Art", 'PRE', '112'],
    [1, "Black Belt's Training", 'JTG', '143'], [1, 'Judge', 'POR', '76'], [1, 'Cyrano', 'SSP', '170'], [4, "N's PP Up", 'JTG', '153'],
    [4, 'Ultra Ball', 'MEG', '131'], [4, 'Buddy-Buddy Poffin', 'TEF', '144'], [2, 'Poké Pad', 'POR', '81'], [2, 'Night Stretcher', 'ASC', '196'],
    [1, 'Secret Box', 'TWM', '163'], [1, 'Special Red Card', 'CRI', '82'], [2, 'Binding Mochi', 'PRE', '95'],
    [2, "Team Rocket's Watchtower", 'DRI', '180'], [1, "N's Castle", 'JTG', '152'], [1, 'Gravity Mountain', 'SSP', '177'], [8, 'Darkness Energy', 'MEE', '15']] },
  { id: 'excadrill', name: 'Mega Excadrill ex', tier: 1, weight: 6.3, script: 'excadrill', src: 'limitlesstcg.com/decks/list/32030', list: [
    [4, 'Beldum', 'TEF', '113'], [4, 'Metang', 'TEF', '114'], [2, 'Metagross', 'CRI', '61'], [2, 'Drilbur', 'PBL', '46'], [2, 'Mega Excadrill ex', 'PBL', '65'],
    [2, 'Fezandipiti ex', 'ASC', '142'], [2, 'Genesect ex', 'BLK', '67'], [1, 'Shaymin', 'DRI', '10'], [4, "Team Rocket's Petrel", 'DRI', '176'],
    [3, "Boss's Orders", 'MEG', '114'], [2, "Brock's Scouting", 'JTG', '146'], [4, "Team Rocket's Transceiver", 'DRI', '178'],
    [3, 'Special Red Card', 'CRI', '82'], [2, 'Pokégear 3.0', 'SVI', '186'], [1, 'Buddy-Buddy Poffin', 'TEF', '144'], [1, 'Precious Trolley', 'SSP', '185'],
    [1, 'Energy Recycler', 'DRI', '164'], [2, "Team Rocket's Watchtower", 'DRI', '180'], [1, 'Jamming Tower', 'TWM', '153'],
    [1, 'Gravity Mountain', 'SSP', '177'], [16, 'Metal Energy', 'MEE', '16']] },
  { id: 'hydrapple', name: 'Hydrapple ex', tier: 1, weight: 5.5, script: 'generic', src: 'limitlesstcg.com/decks/list/32034', list: [
    [4, 'Teal Mask Ogerpon ex', 'TWM', '25'], [2, 'Applin', 'TWM', '17'], [2, 'Dipplin', 'TWM', '18'], [2, 'Hydrapple ex', 'SCR', '14'],
    [2, 'Chikorita', 'ASC', '8'], [2, 'Bayleef', 'MEG', '9'], [2, 'Meganium', 'MEG', '10'], [2, 'Celebi', 'MEG', '12'], [1, 'Fezandipiti ex', 'ASC', '142'],
    [1, 'Meowth ex', 'POR', '62'], [4, "Lillie's Determination", 'MEG', '119'], [3, "Boss's Orders", 'MEG', '114'], [1, 'Judge', 'POR', '76'],
    [1, "Iris's Fighting Spirit", 'JTG', '149'], [4, 'Bug Catching Set', 'TWM', '143'], [3, 'Ultra Ball', 'MEG', '131'], [3, 'Night Stretcher', 'ASC', '196'],
    [1, 'Tera Orb', 'SSP', '189'], [1, 'Unfair Stamp', 'TWM', '165'], [3, 'Forest of Vitality', 'MEG', '117'], [16, 'Grass Energy', 'MEE', '9']] },
  { id: 'crustle', name: 'Crustle Mysterious Rock Inn', tier: 2, weight: 4.9, script: 'crustle', src: 'limitlesstcg.com/decks/list/32042', list: [
    [4, 'Mega Kangaskhan ex', 'MEG', '104'], [3, 'Dwebble', 'DRI', '11'], [3, 'Crustle', 'DRI', '12'], [1, 'Azurill', 'DLR', '80'],
    [4, "Lillie's Determination", 'MEG', '119'], [4, "Team Rocket's Petrel", 'DRI', '176'], [4, "Boss's Orders", 'MEG', '114'], [3, 'Hilda', 'WHT', '84'],
    [2, 'Eri', 'TEF', '146'], [1, "Xerosic's Machinations", 'SFA', '64'], [4, 'Jumbo Ice Cream', 'PFL', '91'], [4, 'Tasty Rice Ball', 'DLR', '101'],
    [2, 'Pokégear 3.0', 'SVI', '186'], [2, 'Buddy-Buddy Poffin', 'TEF', '144'], [1, 'Ultra Ball', 'MEG', '131'], [1, 'Switch', 'MEG', '130'],
    [1, 'Air Balloon', 'ASC', '181'], [1, "Hero's Cape", 'TEF', '152'], [1, 'Prism Tower', 'CRI', '80'], [1, 'Festival Grounds', 'TWM', '149'],
    [1, 'Lumiose City', 'POR', '77'], [4, 'Mist Energy', 'TEF', '161'], [4, 'Spiky Energy', 'JTG', '159'], [4, 'Growing Grass Energy', 'POR', '86']] },
  { id: 'alakazam', name: 'Alakazam Powerful Hand', tier: 2, weight: 4.2, script: 'alakazam', src: 'limitlesstcg.com/decks/list/29493', list: [
    [4, 'Duskull', 'PRE', '35'], [2, 'Dusclops', 'PRE', '36'], [2, 'Dusknoir', 'PRE', '37'], [3, 'Abra', 'MEG', '54'], [1, 'Abra', 'TWM', '80'],
    [4, 'Kadabra', 'MEG', '55'], [3, 'Alakazam', 'MEG', '56'], [2, 'Budew', 'ASC', '16'], [1, 'Shaymin', 'DRI', '10'], [1, 'Fezandipiti ex', 'ASC', '142'],
    [4, 'Hilda', 'WHT', '84'], [4, 'Dawn', 'PFL', '87'], [3, 'Gwynn', 'PBL', '78'], [1, "Boss's Orders", 'MEG', '114'], [4, 'Rare Candy', 'MEG', '125'],
    [4, 'Poké Pad', 'POR', '81'], [3, 'Buddy-Buddy Poffin', 'TEF', '144'], [3, 'Strange Timepiece', 'MEG', '128'], [2, 'Special Red Card', 'CRI', '82'],
    [2, 'Night Stretcher', 'ASC', '196'], [1, 'Sacred Ash', 'DRI', '168'], [1, 'Prime Catcher', 'TEF', '157'],
    [4, 'Telepathic Psychic Energy', 'POR', '88'], [1, 'Psychic Energy', 'MEE', '13']] },
  { id: 'festival_lead', name: 'Festival Lead', tier: 2, weight: 3.3, script: 'festival_lead', src: 'limitlesstcg.com/decks/list/32058', list: [
    [2, 'Applin', 'TWM', '17'], [2, 'Applin', 'TWM', '126'], [3, 'Dipplin', 'TWM', '18'], [3, 'Grookey', 'TWM', '14'], [4, 'Thwackey', 'TWM', '15'],
    [2, 'Goldeen', 'TWM', '44'], [1, 'Seaking', 'PRE', '21'], [1, 'Rellor', 'TEF', '23'], [1, 'Rabsca', 'TEF', '24'], [1, 'Shaymin', 'DRI', '10'],
    [4, "Lillie's Determination", 'MEG', '119'], [2, "Boss's Orders", 'MEG', '114'], [2, "Gladion's Final Battle", 'PBL', '77'], [1, 'Kieran', 'TWM', '154'],
    [1, "Lana's Aid", 'TWM', '155'], [4, 'Buddy-Buddy Poffin', 'TEF', '144'], [4, 'Poké Pad', 'POR', '81'], [3, 'Ultra Ball', 'MEG', '131'],
    [2, 'Night Stretcher', 'ASC', '196'], [1, 'Switch', 'MEG', '130'], [1, 'Tool Scrapper', 'ASC', '212'], [1, 'Secret Box', 'TWM', '163'],
    [2, 'Air Balloon', 'ASC', '181'], [2, 'Brave Bangle', 'WHT', '80'], [4, 'Festival Grounds', 'TWM', '149'], [1, 'Forest of Vitality', 'MEG', '117'],
    [3, 'Growing Grass Energy', 'POR', '86'], [2, 'Grass Energy', 'MEE', '9']] },
  { id: 'mega_rayquaza', name: 'Mega Rayquaza ex', tier: 2, weight: 2.2, script: 'basic_box', src: 'limitlesstcg.com/decks/list/32032', list: [
    [4, 'Mega Kangaskhan ex', 'MEG', '104'], [2, 'Mega Rayquaza ex', 'DLR', '84'], [2, 'Talonflame ex', 'DLR', '88'], [2, "Ethan's Ho-Oh ex", 'DRI', '39'],
    [2, 'Latias ex', 'SSP', '76'], [2, 'Meowth ex', 'POR', '62'], [1, 'Fezandipiti ex', 'ASC', '142'], [1, 'Iron Thorns ex', 'TWM', '77'],
    [3, "Boss's Orders", 'MEG', '114'], [3, 'Cyrano', 'SSP', '170'], [2, 'Crispin', 'SCR', '133'], [2, "Lillie's Determination", 'MEG', '119'],
    [2, 'Judge', 'POR', '76'], [4, 'Energy Switch', 'MEG', '115'], [4, 'Ultra Ball', 'MEG', '131'], [1, 'Adventure Lantern', 'DLR', '90'],
    [1, 'Blowtorch', 'PFL', '86'], [1, 'Special Red Card', 'CRI', '82'], [1, 'Switch', 'MEG', '130'], [1, "Hero's Cape", 'TEF', '152'],
    [2, 'Legendary Pyroduct', 'DLR', '94'], [2, 'Legendary Pyroduct', 'DLR', '95'], [10, 'Fire Energy', 'MEE', '10'], [5, 'Lightning Energy', 'MEE', '12']] },
  { id: 'mega_lucario', name: 'Mega Lucario ex', tier: 2, weight: 1.8, script: 'generic', src: 'limitlesstcg.com/decks/list/31710', list: [
    [3, 'Riolu', 'MEG', '76'], [3, 'Mega Lucario ex', 'MEG', '77'], [3, 'Solrock', 'MEG', '75'], [2, 'Makuhita', 'MEG', '72'], [2, 'Hariyama', 'MEG', '73'],
    [2, 'Lunatone', 'MEG', '74'], [1, 'Shaymin', 'DRI', '10'], [1, 'Meowth ex', 'POR', '62'], [4, "Lillie's Determination", 'MEG', '119'],
    [2, 'Judge', 'POR', '76'], [2, "Boss's Orders", 'MEG', '114'], [1, "Ciphermaniac's Codebreaking", 'TEF', '145'], [1, "Wally's Compassion", 'MEG', '132'],
    [4, 'Poké Pad', 'POR', '81'], [4, 'Ultra Ball', 'MEG', '131'], [4, 'Fighting Gong', 'MEG', '116'], [4, 'Premium Power Pro', 'MEG', '124'],
    [1, 'Switch', 'MEG', '130'], [1, 'Secret Box', 'TWM', '163'], [2, 'Air Balloon', 'ASC', '181'], [2, 'Gravity Mountain', 'SSP', '177'],
    [11, 'Fighting Energy', 'MEE', '14']] },
  { id: 'dhelmise', name: "Dhelmise Hide n' Sneak", tier: 2, weight: 1.7, script: 'generic', src: 'limitlesstcg.com/decks/list/32045', list: [
    [4, 'Poltchageist', 'PBL', '5'], [2, 'Sinistcha', 'PBL', '6'], [4, 'Dhelmise', 'PBL', '39'], [3, 'Shuppet', 'PBL', '33'], [3, 'Banette', 'PBL', '34'],
    [2, 'Dunsparce', 'JTG', '120'], [2, 'Dudunsparce', 'TEF', '129'], [1, 'Dudunsparce ex', 'JTG', '121'], [2, "Lillie's Clefairy ex", 'JTG', '56'],
    [1, 'Latias ex', 'SSP', '76'], [1, 'Bloodmoon Ursaluna ex', 'TWM', '141'], [4, "Lillie's Determination", 'MEG', '119'], [3, "Boss's Orders", 'MEG', '114'],
    [3, "Explorer's Guidance", 'TEF', '147'], [3, 'Gwynn', 'PBL', '78'], [4, 'Poké Pad', 'POR', '81'], [4, 'Ultra Ball', 'MEG', '131'],
    [3, 'Night Stretcher', 'ASC', '196'], [1, 'Pokégear 3.0', 'SVI', '186'], [3, 'Prism Tower', 'CRI', '80'], [4, 'Telepathic Psychic Energy', 'POR', '88'],
    [2, 'Psychic Energy', 'MEE', '13'], [1, 'Legacy Energy', 'TWM', '167']] },
  { id: 'rockets_honchkrow', name: "Rocket's Honchkrow", tier: 3, weight: 1.5, script: 'generic', src: 'limitlesstcg.com/decks/list/27485', list: [
    [4, "Team Rocket's Murkrow", 'DRI', '127'], [3, "Team Rocket's Honchkrow", 'ASC', '127'], [2, "Team Rocket's Porygon", 'DRI', '153'],
    [1, "Team Rocket's Porygon2", 'DRI', '154'], [2, "Team Rocket's Articuno", 'DRI', '51'], [4, "Team Rocket's Archer", 'DRI', '170'],
    [4, "Team Rocket's Ariana", 'DRI', '171'], [4, "Team Rocket's Petrel", 'DRI', '176'], [4, "Team Rocket's Proton", 'DRI', '177'],
    [4, "Team Rocket's Giovanni", 'DRI', '174'], [4, "Team Rocket's Transceiver", 'DRI', '178'], [4, 'Roto-Stick', 'PRE', '127'],
    [3, 'Night Stretcher', 'ASC', '196'], [3, 'Poké Pad', 'POR', '81'], [1, 'Ultra Ball', 'MEG', '131'], [1, 'Miracle Headset', 'SSP', '183'],
    [1, 'Brave Bangle', 'WHT', '80'], [3, "Team Rocket's Factory", 'DRI', '173'], [4, "Team Rocket's Energy", 'DRI', '182'], [4, 'Ignition Energy', 'WHT', '86']] },
  { id: 'mega_sharpedo', name: 'Mega Sharpedo ex', tier: 3, weight: 1.4, script: 'generic', src: 'limitlesstcg.com/decks/list/32359', list: [
    [3, 'Carvanha', 'PFL', '60'], [4, 'Mega Sharpedo ex', 'PFL', '61'], [3, 'Pecharunt ex', 'SFA', '39'], [2, 'Toxel', 'PFL', '67'], [2, 'Toxtricity', 'PFL', '68'],
    [2, 'Tatsugiri', 'TWM', '131'], [2, 'Munkidori', 'TWM', '95'], [1, 'Yveltal', 'MEG', '88'], [1, 'Fezandipiti ex', 'ASC', '142'],
    [4, "Lillie's Determination", 'MEG', '119'], [3, "Boss's Orders", 'MEG', '114'], [2, "Team Rocket's Petrel", 'DRI', '176'], [2, 'Judge', 'POR', '76'],
    [1, "Janine's Secret Art", 'PRE', '112'], [4, 'Ultra Ball', 'MEG', '131'], [4, 'Buddy-Buddy Poffin', 'TEF', '144'], [3, 'Poké Pad', 'POR', '81'],
    [1, 'Night Stretcher', 'ASC', '196'], [1, 'Unfair Stamp', 'TWM', '165'], [3, 'Binding Mochi', 'PRE', '95'], [2, "Team Rocket's Watchtower", 'DRI', '180'],
    [1, 'Gravity Mountain', 'SSP', '177'], [9, 'Darkness Energy', 'MEE', '15']] },
  { id: 'mega_lopunny', name: 'Mega Lopunny ex', tier: 3, weight: 1.1, script: 'generic', src: 'limitlesstcg.com/decks/list/32055', list: [
    [3, 'Duskull', 'PRE', '35'], [2, 'Dusclops', 'PRE', '36'], [3, 'Dusknoir', 'PRE', '37'], [2, 'Bronzor', 'TEF', '68'], [2, 'Bronzong', 'TEF', '69'],
    [2, 'Buneary', 'PFL', '83'], [2, 'Mega Lopunny ex', 'PFL', '84'], [2, 'Mega Kangaskhan ex', 'MEG', '104'], [2, 'Latias ex', 'SSP', '76'],
    [1, 'Bloodmoon Ursaluna ex', 'TWM', '141'], [1, 'Mew ex', '30C', '66'], [1, 'Meowth ex', 'POR', '62'], [4, 'Hilda', 'WHT', '84'],
    [4, "Lillie's Determination", 'MEG', '119'], [3, "Boss's Orders", 'MEG', '114'], [1, 'Salvatore', 'TEF', '160'], [1, "Wally's Compassion", 'MEG', '132'],
    [4, 'Ultra Ball', 'MEG', '131'], [4, 'Poké Pad', 'POR', '81'], [4, 'Switch', 'MEG', '130'], [3, 'Rare Candy', 'MEG', '125'],
    [1, 'Special Red Card', 'CRI', '82'], [2, 'Jamming Tower', 'TWM', '153'], [4, 'Telepathic Psychic Energy', 'POR', '88'],
    [1, 'Enriching Energy', 'SSP', '191'], [1, 'Psychic Energy', 'MEE', '13']] },
  { id: 'talonflame_dusknoir', name: 'Talonflame Dusknoir', tier: 3, weight: 1.0, script: 'generic', src: 'limitlesstcg.com/decks/list/31360', list: [
    [4, 'Duskull', 'PRE', '35'], [3, 'Dusclops', 'PRE', '36'], [3, 'Dusknoir', 'PRE', '37'], [4, 'Mega Kangaskhan ex', 'MEG', '104'],
    [3, 'Talonflame ex', 'DLR', '88'], [2, 'Latias ex', 'SSP', '76'], [2, 'Meowth ex', 'POR', '62'], [1, 'Fezandipiti ex', 'ASC', '142'],
    [1, 'Bloodmoon Ursaluna ex', 'TWM', '141'], [3, "Lillie's Determination", 'MEG', '119'], [3, 'Hilda', 'WHT', '84'], [3, "Boss's Orders", 'MEG', '114'],
    [2, "Black Belt's Training", 'JTG', '143'], [1, 'Judge', 'POR', '76'], [1, 'Dawn', 'PFL', '87'], [4, 'Dusk Ball', 'SSP', '175'],
    [4, 'Ultra Ball', 'MEG', '131'], [3, 'Rare Candy', 'MEG', '125'], [2, 'Buddy-Buddy Poffin', 'TEF', '144'], [2, 'Special Red Card', 'CRI', '82'],
    [1, 'Night Stretcher', 'ASC', '196'], [1, 'Switch', 'MEG', '130'], [2, 'Jamming Tower', 'TWM', '153'], [4, 'Ignition Energy', 'WHT', '86'],
    [1, 'Neo Upper Energy', 'TEF', '162']] },
  { id: 'cynthias_garchomp', name: "Cynthia's Garchomp ex", tier: 3, weight: 0.8, script: 'generic', src: 'limitlesstcg.com/decks/list/32037', list: [
    [4, "Cynthia's Gible", 'DRI', '102'], [4, "Cynthia's Gabite", 'DRI', '103'], [3, "Cynthia's Garchomp ex", 'DRI', '104'],
    [2, "Cynthia's Roselia", 'DRI', '7'], [2, "Cynthia's Roserade", 'DRI', '8'], [1, 'Budew', 'ASC', '16'], [1, 'Psyduck', 'ASC', '39'],
    [1, "Cynthia's Spiritomb", 'DRI', '129'], [3, "Lillie's Determination", 'MEG', '119'], [3, 'Judge', 'POR', '76'], [3, "Boss's Orders", 'MEG', '114'],
    [3, "Team Rocket's Petrel", 'DRI', '176'], [2, 'Hilda', 'WHT', '84'], [3, 'Buddy-Buddy Poffin', 'TEF', '144'], [3, 'Poké Pad', 'POR', '81'],
    [3, 'Fighting Gong', 'MEG', '116'], [2, 'Night Stretcher', 'ASC', '196'], [2, 'Premium Power Pro', 'MEG', '124'], [1, 'Switch', 'MEG', '130'],
    [1, 'Rare Candy', 'MEG', '125'], [3, "Cynthia's Power Weight", 'DRI', '162'], [2, 'Battle Cage', 'PFL', '85'], [4, 'Fighting Energy', 'MEE', '14'],
    [3, 'Rocky Fighting Energy', 'POR', '87'], [1, 'Neo Upper Energy', 'TEF', '162']] },
  { id: 'ethans_typhlosion', name: "Ethan's Typhlosion", tier: 3, weight: 0.7, script: 'generic', src: 'limitlesstcg.com/decks/list/32060', list: [
    [4, "Ethan's Cyndaquil", 'DRI', '32'], [4, "Ethan's Quilava", 'DRI', '33'], [3, "Ethan's Typhlosion", 'DRI', '34'], [2, 'Dreepy', 'TWM', '128'],
    [2, 'Drakloak', 'TWM', '129'], [2, 'Victini', 'SSP', '21'], [1, 'Shaymin', 'DRI', '10'], [1, 'Fezandipiti ex', 'ASC', '142'],
    [4, "Ethan's Adventure", 'DRI', '165'], [3, "Lillie's Determination", 'MEG', '119'], [2, "Boss's Orders", 'MEG', '114'], [1, "Lana's Aid", 'TWM', '155'],
    [1, 'Kieran', 'TWM', '154'], [4, 'Poké Pad', 'POR', '81'], [4, 'Ultra Ball', 'MEG', '131'], [3, 'Buddy-Buddy Poffin', 'TEF', '144'],
    [2, 'Night Stretcher', 'ASC', '196'], [2, 'Rare Candy', 'MEG', '125'], [1, 'Redeemable Ticket', 'JTG', '156'], [1, 'Special Red Card', 'CRI', '82'],
    [1, 'Secret Box', 'TWM', '163'], [1, 'Sacred Ash', 'DRI', '168'], [2, 'Brave Bangle', 'WHT', '80'], [2, 'Battle Cage', 'PFL', '85'],
    [1, "Team Rocket's Watchtower", 'DRI', '180'], [1, 'Gravity Mountain', 'SSP', '177'], [5, 'Fire Energy', 'MEE', '10']] }
,
  // 1.8.0: themed gym decks for the challenges (Lightning gym, Metal / Water gym trainers, mono cup); low weight so random picks stay meta
  { id: 'iron_hands', name: 'Lightning Box (Iron Hands)', tier: 3, weight: 0.3, script: 'generic', src: 'MasterBall Traders 1.8.0 themed gym deck (built for the challenges)', list: [
    [3, "Iron Hands", 'TEF', '61'], [2, "Raikou ex", 'DLR', '33'], [2, "Zapdos", '30C', '55'], [2, "Zeraora", 'SCR', '55'],
    [2, "Thundurus", 'DLR', '35'], [2, "Tapu Koko ex", 'JTG', '51'], [2, "Pikachu ex", 'ASC', '57'], [1, "Iron Thorns ex", 'PRE', '32'],
    [4, "Ultra Ball", '30C', '128'], [2, "Pokégear 3.0", 'HS', '96'], [2, "Energy Switch", 'BLW', '94'], [3, "Boss's Orders", 'ASC', '183'],
    [4, "Lillie's Determination", 'ASC', '192'], [2, "Crispin", 'PRE', '105'], [2, "Judge", 'BKT', '143'], [3, "Switch", '30C', '127'],
    [2, "Night Stretcher", 'ASC', '196'], [2, "Energy Retrieval", 'AOR', '99'], [3, "Poké Pad", '30C', '126'], [2, "Levincia", 'DRI', '244'],
    [1, "Air Balloon", 'ASC', '181'], [12, "Lightning Energy", 'MEE', '12']] },
  { id: 'miraidon', name: 'Miraidon ex', tier: 2, weight: 0.4, script: 'generic', src: 'MasterBall Traders 1.8.0 themed gym deck (built for the challenges)', list: [
    [3, "Miraidon ex", 'ASC', '73'], [2, "Pikachu ex", 'ASC', '57'], [2, "Raikou ex", 'DLR', '33'], [2, "Zekrom ex", 'BLK', '34'],
    [2, "Iron Hands", 'TEF', '61'], [1, "Tapu Koko ex", 'JTG', '51'], [2, "Mega Zeraora ex", 'PBL', '98'], [4, "Ultra Ball", '30C', '128'],
    [3, "Boss's Orders", 'ASC', '183'], [4, "Lillie's Determination", 'ASC', '192'], [2, "Crispin", 'PRE', '105'], [2, "Judge", 'BKT', '143'],
    [2, "Switch", '30C', '127'], [2, "Energy Switch", 'BLW', '94'], [2, "Night Stretcher", 'ASC', '196'], [2, "Pokégear 3.0", 'HS', '96'],
    [3, "Poké Pad", '30C', '126'], [1, "Prime Catcher", 'PRE', '119'], [2, "Levincia", 'DRI', '244'], [2, "Air Balloon", 'ASC', '181'],
    [2, "Energy Retrieval", 'AOR', '99'], [13, "Lightning Energy", 'MEE', '12']] },
  { id: 'greninja', name: 'Greninja ex', tier: 2, weight: 0.4, script: 'generic', src: 'MasterBall Traders 1.8.0 themed gym deck (built for the challenges)', list: [
    [4, "Froakie", 'CRI', '88'], [3, "Frogadier", 'CRI', '89'], [2, "Greninja ex", '30C', '21'], [1, "Mega Greninja ex", 'CRI', '100'],
    [1, "Kyurem ex", 'BLK', '28'], [1, "Keldeo ex", 'WHT', '30'], [1, "Wellspring Mask Ogerpon ex", 'PRE', '27'], [1, "Regice ex", 'ASC', '48'],
    [1, "Lapras", '30C', '17'], [3, "Rare Candy", 'CES', '142'], [4, "Ultra Ball", '30C', '128'], [4, "Buddy-Buddy Poffin", 'ASC', '184'],
    [2, "Boss's Orders", 'ASC', '183'], [4, "Lillie's Determination", 'ASC', '192'], [2, "Crispin", 'PRE', '105'], [1, "Judge", 'BKT', '143'],
    [2, "Switch", '30C', '127'], [2, "Night Stretcher", 'ASC', '196'], [3, "Poké Pad", '30C', '126'], [2, "Energy Retrieval", 'AOR', '99'],
    [1, "Pokégear 3.0", 'HS', '96'], [1, "Air Balloon", 'ASC', '181'], [1, "Prime Catcher", 'PRE', '119'], [13, "Water Energy", 'MEE', '11']] },
  { id: 'archaludon', name: 'Archaludon', tier: 2, weight: 0.4, script: 'generic', src: 'MasterBall Traders 1.8.0 themed gym deck (built for the challenges)', list: [
    [4, "Duraludon", 'PFL', '74'], [3, "Archaludon", 'PRE', '70'], [2, "Mega Mawile ex", 'MEG', '94'], [2, "Cobalion ex", 'CRI', '103'],
    [1, "Registeel ex", 'ASC', '145'], [1, "Genesect ex", 'BLK', '67'], [1, "Jirachi ex", '30C', '102'], [1, "Hop's Zacian ex", 'JTG', '111'],
    [4, "Ultra Ball", '30C', '128'], [3, "Boss's Orders", 'ASC', '183'], [4, "Lillie's Determination", 'ASC', '192'], [2, "Crispin", 'PRE', '105'],
    [2, "Judge", 'BKT', '143'], [2, "Switch", '30C', '127'], [2, "Night Stretcher", 'ASC', '196'], [3, "Poké Pad", '30C', '126'],
    [2, "Energy Retrieval", 'AOR', '99'], [2, "Pokégear 3.0", 'HS', '96'], [2, "Air Balloon", 'ASC', '181'], [2, "Energy Switch", 'BLW', '94'],
    [1, "Prime Catcher", 'PRE', '119'], [1, "Tool Scrapper", 'ASC', '212'], [13, "Metal Energy", 'MEE', '16']] }
];

// ------------------------------------------------------------------ EXPANDED (BLW-DLR), play.limitlesstcg.com online shares (DLR)
const EXPANDED = [
  { id: 'exp_regidrago', name: 'Regidrago VSTAR', tier: 1, weight: 6.9, script: 'generic', src: 'play.limitlesstcg.com Expanded Weekly #3, 1st', list: [
    [3, 'Regidrago V', 'SIT', '135'], [3, 'Regidrago VSTAR', 'SIT', '136'], [1, 'Kyurem', 'SFA', '47'], [1, 'Oricorio-GX', 'CEC', '95'],
    [1, 'Dedenne-GX', 'UNB', '57'], [1, 'Dialga-GX', 'UPR', '100'], [1, 'Squawkabilly ex', 'PAL', '169'], [1, 'Leafeon V', 'EVS', '7'],
    [1, 'Budew', 'ASC', '16'], [1, 'Tapu Lele-GX', 'GRI', '60'], [1, 'Mega Dragonite ex', 'ASC', '152'], [1, 'Pikachu ex', 'SSP', '57'],
    [1, 'Latias ex', 'SSP', '76'], [1, 'Hisuian Goodra VSTAR', 'LOR', '136'], [1, 'Dragapult ex', 'TWM', '130'], [1, 'Marshadow', 'UNB', '81'],
    [2, 'Guzma', 'BUS', '115'], [2, 'Crispin', 'SCR', '133'], [2, 'Raihan', 'EVS', '152'], [1, 'Carmine', 'TWM', '145'],
    [1, "Lillie's Determination", 'MEG', '119'], [1, 'Iono', 'PAL', '185'], [1, "Professor's Research", 'JTG', '155'], [4, 'Battle VIP Pass', 'FST', '225'],
    [4, 'Mysterious Treasure', 'FLI', '113'], [3, 'Quick Ball', 'FST', '237'], [2, 'Super Rod', 'PAL', '188'], [1, 'Prime Catcher', 'TEF', '157'],
    [1, 'Hisuian Heavy Ball', 'ASR', '146'], [1, 'Pal Pad', 'SVI', '182'], [1, 'Ultra Ball', 'MEG', '131'], [3, 'Area Zero Underdepths', 'SCR', '131'],
    [6, 'Grass Energy', 'MEE', '9'], [3, 'Fire Energy', 'MEE', '10'], [1, 'Counter Energy', 'CIN', '100']] },
  { id: 'exp_snorlax_stall', name: 'Snorlax Stall', tier: 1, weight: 6.0, script: 'crustle', src: 'play.limitlesstcg.com BZGC Online, 1st', list: [
    [4, 'Snorlax', 'PGO', '55'], [2, 'Rotom V', 'LOR', '58'], [1, 'Mimikyu', 'PAL', '97'], [1, 'Axew', 'UNM', '154'], [1, 'Psyduck', 'ASC', '39'],
    [4, 'Arven', 'OBF', '186'], [3, 'Penny', 'SVI', '183'], [2, 'Plumeria', 'BUS', '120'], [2, 'Lusamine', 'CIN', '96'],
    [2, 'Bellelba & Brycen-Man', 'CEC', '186'], [2, "Lillie's Determination", 'MEG', '119'], [1, "Team Yell's Cheer", 'BRS', '149'], [1, 'Faba', 'LOT', '173'],
    [1, "Boss's Orders", 'MEG', '114'], [1, 'Gladion', 'CIN', '95'], [1, 'Sidney', 'FST', '241'], [1, "Xerosic's Machinations", 'SFA', '64'],
    [1, 'Cyllene', 'ASR', '138'], [1, 'Eri', 'TEF', '146'], [4, 'Counter Catcher', 'PAR', '160'], [4, 'Pokégear 3.0', 'SVI', '186'],
    [4, 'Nest Ball', 'SVI', '181'], [3, 'Accompanying Flute', 'TWM', '142'], [2, 'Pal Pad', 'SVI', '182'], [1, 'Hisuian Heavy Ball', 'ASR', '146'],
    [1, 'Megaton Blower', 'SSP', '182'], [1, 'Echoing Horn', 'CRE', '136'], [1, 'Rescue Stretcher', 'GRI', '130'], [1, 'Forest Seal Stone', 'SIT', '156'],
    [1, 'Handheld Fan', 'TWM', '150'], [2, 'Chaotic Swell', 'CEC', '187'], [3, 'Capture Energy', 'RCL', '171']] },
  { id: 'exp_gardevoir', name: 'Gardevoir ex', tier: 1, weight: 5.1, script: 'generic', src: "play.limitlesstcg.com Gengar's Hideout, 2nd", list: [
    [3, 'Ralts', 'ASR', '60'], [1, 'Ralts', 'SIT', '67'], [3, 'Kirlia', 'SIT', '68'], [1, 'Kirlia', 'CRE', '60'], [2, 'Gardevoir', 'CRE', '61'],
    [2, 'Gardevoir ex', 'SVI', '86'], [1, 'Cresselia', 'LOR', '74'], [1, 'Mew', 'CEL', '11'], [1, 'Jirachi', 'PAR', '126'], [1, 'Scream Tail', 'PAR', '86'],
    [1, 'Radiant Greninja', 'ASR', '46'], [1, 'Manaphy', 'BRS', '41'], [1, 'Zacian V', 'CEL', '16'], [4, 'Iono', 'PAL', '185'],
    [1, "Boss's Orders", 'MEG', '114'], [1, "Professor Turo's Scenario", 'PAR', '171'], [1, 'Worker', 'SIT', '167'], [1, "Professor's Research", 'JTG', '155'],
    [4, 'Level Ball', 'BST', '129'], [4, 'Ultra Ball', 'MEG', '131'], [4, 'Fog Crystal', 'CRE', '140'], [2, 'Counter Catcher', 'PAR', '160'],
    [2, 'Super Rod', 'PAL', '188'], [2, 'Rare Candy', 'MEG', '125'], [1, 'Artazon', 'PAL', '171'], [1, 'Moonlit Hill', 'PAF', '81'],
    [1, 'Collapsed Stadium', 'BRS', '137'], [10, 'Psychic Energy', 'MEE', '13'], [2, 'Reversal Energy', 'PAL', '192']] },
  { id: 'exp_lugia_archeops', name: 'Lugia Archeops', tier: 2, weight: 4.5, script: 'generic', src: 'play.limitlesstcg.com BZGC Online Vol2, 1st', list: [
    [4, 'Archeops', 'SIT', '147'], [3, 'Lugia V', 'SIT', '138'], [3, 'Lugia VSTAR', 'SIT', '139'], [2, 'Lumineon V', 'BRS', '40'], [1, 'Raikou', '30C', 'CC27'],
    [1, 'Flutter Mane', 'TEF', '78'], [1, 'Marshadow', 'UNB', '81'], [1, 'Pikachu ex', 'SSP', '57'], [1, 'Yveltal', 'SHF', '46'],
    [1, 'Naganadel & Guzzlord-GX', 'CEC', '158'], [1, 'Guzzlord', 'CEC', '136'], [3, 'Guzma', 'BUS', '115'], [3, "Professor's Research", 'JTG', '155'],
    [2, 'Iono', 'PAL', '185'], [1, 'Professor Burnet', 'SWSH', '167'], [1, 'Thorton', 'LOR', '167'], [1, "Lillie's Determination", 'MEG', '119'],
    [4, 'Ultra Ball', 'MEG', '131'], [4, 'Quick Ball', 'FST', '237'], [2, 'Evolution Incense', 'SSH', '163'], [2, 'Poké Pad', 'POR', '81'],
    [1, 'Chaotic Swell', 'CEC', '187'], [4, 'Aurora Energy', 'SSH', '186'], [4, 'Prism Energy', 'ASC', '216'], [3, 'Double Colorless Energy', 'SUM', '136'],
    [2, 'Voltaic Lightning Energy', 'PBL', '84'], [1, 'Beast Energy Prism Star', 'FLI', '117'], [1, 'Rainbow Energy', 'CES', '151'],
    [1, 'Legacy Energy', 'TWM', '167'], [1, 'Hiding Darkness Energy', 'DAA', '175']] },
  { id: 'exp_charizard_pidgeot', name: 'Charizard Pidgeot', tier: 2, weight: 3.4, script: 'generic', src: 'play.limitlesstcg.com C-C Colosseum #23, 1st', list: [
    [2, 'Charmander', 'PAF', '7'], [2, 'Charmander', 'OBF', '26'], [1, 'Charmeleon', 'MEW', '5'], [3, 'Charizard ex', 'OBF', '125'], [2, 'Pidgey', 'MEW', '16'],
    [2, 'Pidgeot ex', 'OBF', '164'], [1, 'Lumineon V', 'BRS', '40'], [1, 'Rotom V', 'LOR', '58'], [1, 'Mew', 'CEL', '11'], [1, 'Manaphy', 'BRS', '41'],
    [1, 'Jirachi', 'PAR', '126'], [1, 'Radiant Charizard', 'CRZ', '20'], [4, 'Arven', 'OBF', '186'], [3, 'Iono', 'PAL', '185'],
    [3, "Boss's Orders", 'MEG', '114'], [1, "Professor's Research", 'JTG', '155'], [4, 'Ultra Ball', 'MEG', '131'], [4, 'Rare Candy', 'MEG', '125'],
    [4, 'Battle VIP Pass', 'FST', '225'], [2, 'Nest Ball', 'SVI', '181'], [1, 'Escape Rope', 'BST', '125'], [1, 'Counter Catcher', 'PAR', '160'],
    [1, 'Lost Vacuum', 'LOR', '162'], [1, 'Super Rod', 'PAL', '188'], [1, 'Vitality Band', 'SVI', '197'], [1, 'Forest Seal Stone', 'SIT', '156'],
    [1, 'Justified Gloves', 'CRE', '143'], [1, 'Temple of Sinnoh', 'ASR', '155'], [1, 'Collapsed Stadium', 'BRS', '137'], [8, 'Fire Energy', 'MEE', '10']] },
  { id: 'exp_calyrex', name: 'Shadow Rider Calyrex VMAX', tier: 2, weight: 3.0, script: 'generic', src: 'play.limitlesstcg.com TCGL Expanded Weekly #2, 1st', list: [
    [2, 'Shadow Rider Calyrex V', 'CRE', '74'], [4, 'Shadow Rider Calyrex VMAX', 'CRE', '75'], [2, 'Tapu Lele-GX', 'GRI', '60'], [1, 'Mew', 'UNB', '76'],
    [1, 'Latias ex', 'SSP', '76'], [1, 'Chimecho', 'CIN', '43'], [1, 'Frillish', 'WHT', '44'], [1, 'Girafarig', 'LOT', '94'],
    [1, 'Gengar & Mimikyu-GX', 'TEU', '53'], [1, 'Radiant Eternatus', 'CRZ', '105'], [1, "Lillie's Clefairy ex", 'JTG', '56'],
    [1, 'Trevenant & Dusknoir-GX', 'SMP', '217'], [3, "Lillie's Determination", 'MEG', '119'], [2, 'Acerola', 'BUS', '112'], [2, 'Guzma', 'BUS', '115'],
    [2, 'N', '30C', 'CC18'], [1, 'Tulip', 'PAR', '181'], [1, 'Guzma & Hala', 'CEC', '193'], [1, 'Marnie', 'SSH', '169'], [1, 'Raihan', 'EVS', '152'],
    [4, 'Fog Crystal', 'CRE', '140'], [4, 'Mysterious Treasure', 'FLI', '113'], [1, 'Rescue Stretcher', 'GRI', '130'], [1, 'Unfair Stamp', 'TWM', '165'],
    [1, 'Field Blower', 'GRI', '125'], [1, 'Hisuian Heavy Ball', 'ASR', '146'], [2, 'Air Balloon', 'ASC', '181'], [1, 'Forest Seal Stone', 'SIT', '156'],
    [2, 'Temple of Sinnoh', 'ASR', '155'], [1, 'Chaotic Swell', 'CEC', '187'], [10, 'Psychic Energy', 'MEE', '13'],
    [2, 'Telepathic Psychic Energy', 'POR', '88']] },
  { id: 'exp_eternatus', name: 'Eternatus Weavile', tier: 2, weight: 3.0, script: 'generic', src: 'play.limitlesstcg.com Turtwig Den Expanded #1, 1st', list: [
    [4, 'Crobat V', 'DAA', '104'], [3, 'Eternatus V', 'DAA', '116'], [2, 'Eternatus VMAX', 'DAA', '117'], [2, 'Sneasel', 'PAL', '133'],
    [2, 'Weavile-GX', 'UNM', '132'], [2, 'Darkrai-GX', 'BUS', '88'], [2, 'Kecleon', 'CRE', '122'], [1, 'Galarian Zigzagoon', 'SSH', '117'],
    [1, 'Pecharunt ex', 'SFA', '39'], [1, 'Umbreon & Darkrai-GX', 'UNM', '125'], [1, 'Mega Sableye & Tyranitar-GX', 'UNM', '126'],
    [1, 'Guzzlord', 'CEC', '136'], [4, 'Guzma', 'BUS', '115'], [2, 'Iono', 'PAL', '185'], [1, "Professor's Research", 'JTG', '155'],
    [4, 'Acro Bike', 'CES', '123'], [4, 'Quick Ball', 'FST', '237'], [4, 'Ultra Ball', 'MEG', '131'], [2, 'Nest Ball', 'SVI', '181'],
    [2, 'Rescue Stretcher', 'GRI', '130'], [1, 'Brilliant Blender', 'SSP', '164'], [2, 'Big Parasol', 'DAA', '157'], [1, 'Forest Seal Stone', 'SIT', '156'],
    [1, 'Black Market Prism Star', 'TEU', '134'], [10, 'Darkness Energy', 'MEE', '15']] },
  { id: 'exp_iron_thorns', name: 'Iron Thorns ex', tier: 2, weight: 2.4, script: 'crustle', src: 'play.limitlesstcg.com The Wild Area Expanded #0, 2nd', list: [
    [4, 'Iron Thorns ex', 'TWM', '77'], [4, 'Plumeria', 'BUS', '120'], [3, 'Guzma', 'BUS', '115'], [2, 'Cyllene', 'ASR', '138'], [2, 'Sidney', 'FST', '241'],
    [2, 'Lusamine', 'CIN', '96'], [2, 'Guzma & Hala', 'CEC', '193'], [1, 'Penny', 'SVI', '183'], [1, 'Faba', 'LOT', '173'], [1, 'Gladion', 'CIN', '95'],
    [1, 'Cynthia & Caitlin', 'CEC', '189'], [1, "Lillie's Determination", 'MEG', '119'], [1, 'Eri', 'TEF', '146'], [1, 'Team Skull Grunt', 'SUM', '133'],
    [1, "Erika's Invitation", 'MEW', '160'], [1, 'Bellelba & Brycen-Man', 'CEC', '186'], [4, 'Crushing Hammer', 'POR', '71'], [2, 'Rotom Bike', 'SSH', '181'],
    [2, 'Pal Pad', 'SVI', '182'], [2, 'Enhanced Hammer', 'TWM', '148'], [2, 'Tag Call', 'CEC', '206'], [1, 'Camping Gear', 'BST', '122'],
    [1, 'Megaton Blower', 'SSP', '182'], [1, 'Nest Ball', 'SVI', '181'], [2, 'Handheld Fan', 'TWM', '150'], [1, 'Future Booster Energy Capsule', 'TEF', '149'],
    [1, 'Tool Jammer', 'BST', '136'], [1, 'Thunder Mountain Prism Star', 'LOT', '191'], [1, 'Jubilife Village', 'ASR', '148'],
    [1, 'Wondrous Labyrinth Prism Star', 'TEU', '158'], [1, 'Chaotic Swell', 'CEC', '187'], [4, 'Speed Lightning Energy', 'RCL', '173'],
    [2, 'Capture Energy', 'RCL', '171'], [2, 'Double Colorless Energy', 'SUM', '136'], [1, 'Spiky Energy', 'JTG', '159']] },
  { id: 'exp_mew_genesect', name: 'Mew Genesect', tier: 2, weight: 1.9, script: 'generic', src: 'play.limitlesstcg.com The Wild Area Expanded #1, 1st', list: [
    [4, 'Mew V', 'FST', '113'], [3, 'Mew VMAX', '30C', 'CC28'], [4, 'Genesect V', 'FST', '185'], [1, 'Oricorio', 'FST', '42'], [1, 'Budew', 'ASC', '16'],
    [2, 'Guzma', 'BUS', '115'], [1, 'Salvatore', 'TEF', '160'], [1, 'Plumeria', 'BUS', '120'], [1, 'Iono', 'PAL', '185'], [1, 'Judge', 'POR', '76'],
    [1, 'Channeler', 'UNM', '190'], [1, 'Marnie', 'SSH', '169'], [4, 'Ultra Ball', 'MEG', '131'], [4, 'Cram-o-matic', 'FST', '229'],
    [4, 'Battle VIP Pass', 'FST', '225'], [4, 'Quick Ball', 'FST', '237'], [4, 'Power Tablet', 'FST', '236'], [2, 'Antique Root Fossil', 'SCR', '130'],
    [2, 'Escape Rope', 'BST', '125'], [2, 'Field Blower', 'GRI', '125'], [1, 'Lost Vacuum', 'LOR', '162'], [1, 'Special Red Card', 'CRI', '82'],
    [1, 'Miracle Headset', 'SSP', '183'], [2, 'Forest Seal Stone', 'SIT', '156'], [1, 'Choice Belt', 'PAL', '176'], [3, 'Path to the Peak', 'CRE', '148'],
    [4, 'Double Colorless Energy', 'SUM', '136']] },
  { id: 'exp_miraidon', name: 'Miraidon ex', tier: 2, weight: 1.9, script: 'basic_box', src: 'play.limitlesstcg.com BZGC Online, 2nd', list: [
    [2, 'Miraidon ex', 'SVI', '81'], [1, 'Iron Hands ex', 'PAR', '70'], [1, 'Raichu V', 'BRS', '45'], [1, 'Raikou V', 'BRS', '48'], [1, 'Vikavolt V', 'DAA', '60'],
    [1, 'Tapu Koko Prism Star', 'TEU', '51'], [1, 'Dedenne-GX', 'UNB', '57'], [1, 'Latias ex', 'SSP', '76'], [1, 'Fezandipiti ex', 'ASC', '142'],
    [1, 'Squawkabilly ex', 'PAL', '169'], [1, 'Lumineon V', 'BRS', '40'], [4, 'Arven', 'OBF', '186'], [4, 'Guzma', 'BUS', '115'],
    [1, 'Guzma & Hala', 'CEC', '193'], [4, 'Electropower', 'LOT', '172'], [4, 'Electric Generator', 'SVI', '170'], [4, 'Quick Ball', 'FST', '237'],
    [2, 'Nest Ball', 'SVI', '181'], [1, 'Hisuian Heavy Ball', 'ASR', '146'], [1, 'Energy Switch', 'MEG', '115'], [1, 'Super Rod', 'PAL', '188'],
    [1, 'Secret Box', 'TWM', '163'], [2, 'Forest Seal Stone', 'SIT', '156'], [1, 'Academy at Night', 'SFA', '54'],
    [1, 'Thunder Mountain Prism Star', 'LOT', '191'], [15, 'Lightning Energy', 'MEE', '12'], [2, 'Speed Lightning Energy', 'RCL', '173']] },
  { id: 'exp_lost_box', name: 'Lost Zone Box', tier: 3, weight: 1.2, script: 'generic', src: "play.limitlesstcg.com Gengar's Hideout, 4th", list: [
    [4, 'Comfey', 'LOR', '79'], [2, 'Sableye', 'LOR', '70'], [1, 'Iron Hands ex', 'PAR', '70'], [1, 'Manaphy', 'BRS', '41'], [1, 'Crabominable V', 'FST', '76'],
    [1, 'Radiant Greninja', 'ASR', '46'], [1, 'Cramorant', 'LOR', '50'], [1, 'Dragonite V', 'SWSH', '154'], [1, 'Raikou V', 'BRS', '48'],
    [4, "Colress's Experiment", 'LOR', '155'], [1, 'Roxanne', 'ASR', '150'], [1, "Boss's Orders", 'MEG', '114'], [4, 'Switch Cart', 'ASR', '154'],
    [4, 'Escape Rope', 'BST', '125'], [4, 'Battle VIP Pass', 'FST', '225'], [4, 'Super Rod', 'PAL', '188'], [4, 'Mirage Gate', 'LOR', '163'],
    [4, 'Nest Ball', 'SVI', '181'], [2, 'Lost Vacuum', 'LOR', '162'], [1, 'Counter Catcher', 'PAR', '160'], [1, 'Hisuian Heavy Ball', 'ASR', '146'],
    [1, 'Pal Pad', 'SVI', '182'], [2, 'Forest Seal Stone', 'SIT', '156'], [2, 'PokéStop', 'PGO', '68'], [4, 'Water Energy', 'MEE', '11'],
    [2, 'Psychic Energy', 'MEE', '13'], [2, 'Lightning Energy', 'MEE', '12']] },
  { id: 'exp_zoroark_gx', name: 'Zoroark Stinger Combo', tier: 3, weight: 0.75, script: 'generic', src: 'play.limitlesstcg.com BZGC Online Vol2, 2nd', list: [
    [4, 'Zorua', 'SFA', '31'], [3, 'Zoroark', 'EVS', '103'], [2, 'Zoroark-GX', 'SLG', '53'], [1, 'Poipole', 'LOT', '107'], [1, 'Naganadel-GX', 'FLI', '56'],
    [1, 'Oricorio-GX', 'CEC', '95'], [1, 'Terapagos ex', 'SCR', '128'], [1, 'Jirachi Prism Star', 'CES', '97'], [1, 'Dedenne-GX', 'UNB', '57'],
    [1, 'Tapu Lele-GX', 'GRI', '60'], [1, 'Ditto Prism Star', 'LOT', '154'], [1, 'Slowbro', 'PGO', '20'], [1, 'Zacian V', '30C', 'CC26'],
    [1, 'Fezandipiti ex', 'ASC', '142'], [1, 'Greedent ex', 'OBF', '179'], [1, 'Persian-GX', 'UNB', '149'], [1, 'Dusclops', 'PRE', '36'],
    [1, 'Magcargo', 'CES', '24'], [1, 'Manaphy', 'BRS', '41'], [1, 'Crobat V', 'DAA', '104'], [1, "Ciphermaniac's Codebreaking", 'TEF', '145'],
    [1, 'Guzma', 'BUS', '115'], [1, 'Peonia', 'CRE', '149'], [1, 'Iono', 'PAL', '185'], [1, 'Briar', 'SCR', '132'], [1, 'Cynthia & Caitlin', 'CEC', '189'],
    [1, 'Lusamine', 'CIN', '96'], [1, "Lillie's Determination", 'MEG', '119'], [4, 'Quick Ball', 'FST', '237'], [3, 'Buddy-Buddy Poffin', 'TEF', '144'],
    [1, 'Hisuian Heavy Ball', 'ASR', '146'], [1, 'Counter Catcher', 'PAR', '160'], [1, 'Cherish Ball', 'UNM', '191'], [1, 'Secret Box', 'TWM', '163'],
    [1, 'Pokémon Communication', 'TEU', '152'], [1, 'Field Blower', 'GRI', '125'], [1, 'Ultra Ball', 'MEG', '131'], [1, 'Rescue Stretcher', 'GRI', '130'],
    [1, 'Forest Seal Stone', 'SIT', '156'], [1, 'Air Balloon', 'ASC', '181'], [1, 'Technical Machine: Crisis Punch', 'PAF', '90'],
    [3, 'Area Zero Underdepths', 'SCR', '131'], [4, 'Ignition Energy', 'WHT', '86'], [1, 'Double Colorless Energy', 'SUM', '136']] }
];

// ------------------------------------------------------------------ RETRO: Standard 2025 (G-I, the 1.7 meta decks) + Base-Fossil classics
const OLD_2025 = { dragapult: 1, gardevoir: 1, charizard: 1, ragingbolt: 1, gholdengo: 2, terapagos: 2, miraidon: 2, archaludon: 2 };
const RETRO_CLASSIC = [
  { id: 'retro_haymaker', name: 'Haymaker (Base-Fossil)', tier: 1, weight: 2, script: 'generic', src: 'classic 1999 archetype', list: [
    [4, 'Hitmonchan', 'BS', '7'], [4, 'Electabuzz', 'BS', '20'], [3, 'Scyther', 'JU', '10'], [2, 'Mr. Mime', 'JU', '6'], [4, 'Professor Oak', 'BS', '88'],
    [4, 'Bill', 'BS', '91'], [4, 'Energy Removal', 'BS', '92'], [3, 'Super Energy Removal', 'BS', '79'], [4, 'Gust of Wind', 'BS', '93'],
    [4, 'PlusPower', 'BS', '84'], [2, 'Computer Search', 'BS', '71'], [2, 'Item Finder', 'BS', '74'], [2, 'Defender', 'BS', '80'], [2, 'Switch', 'BS', '95'],
    [8, 'Fighting Energy', 'BS', '97'], [4, 'Lightning Energy', 'BS', '100'], [4, 'Double Colorless Energy', 'BS', '96']] },
  { id: 'retro_raindance', name: 'Raindance (Base-Fossil)', tier: 1, weight: 2, script: 'generic', src: 'classic 1999 archetype', list: [
    [4, 'Squirtle', 'BS', '63'], [2, 'Wartortle', 'BS', '42'], [3, 'Blastoise', 'BS', '2'], [2, 'Lapras', 'FO', '10'], [2, 'Articuno', 'FO', '2'],
    [4, 'Professor Oak', 'BS', '88'], [4, 'Bill', 'BS', '91'], [3, 'Computer Search', 'BS', '71'], [4, 'Pokémon Breeder', 'BS', '76'],
    [3, 'Pokémon Trader', 'BS', '77'], [2, 'Energy Retrieval', 'BS', '81'], [2, 'Super Potion', 'BS', '90'], [3, 'Gust of Wind', 'BS', '93'],
    [22, 'Water Energy', 'BS', '102']] }
];

// ------------------------------------------------------------------ 1.8.0: GLC (Gym Leader Challenge: Expanded cards, singleton, one type, no Rule Box)
const GLC = [
  { id: 'glc_fighting', name: 'GLC Fighting (Lucario)', tier: 2, weight: 1, script: 'generic', src: 'MasterBall Traders 1.8.0 GLC deck (singleton, one type, no Rule Box)', list: [
    [1, "Riolu", 'ASC', '112'], [1, "Lucario", 'PAF', '174'], [1, "Silicobra", 'BST', '81'], [1, "Sandaconda", 'SSH', '109'],
    [1, "Rockruff", 'CPA', '29'], [1, "Lycanroc", '30C', '85'], [1, "Makuhita", 'FFI', '51'], [1, "Hariyama", 'MEG', '73'],
    [1, "Mudbray", 'BUS', '77'], [1, "Mudsdale", 'VIV', '97'], [1, "Hawlucha", 'BKT', '87'], [1, "Marshadow", 'MEG', '80'],
    [1, "Hitmonlee", 'MEW', '106'], [1, "Hitmonchan", 'MEW', '107'], [1, "Landorus", 'FFI', '58'], [1, "Stonjourner", 'RCL', '111'],
    [1, "Zamazenta", 'VIV', '102'], [1, "Passimian", 'BUS', '79'], [1, "Professor's Research", 'BRS', '147'], [1, "Marnie", 'CPA', '56'],
    [1, "Cynthia", 'UPR', '119'], [1, "N", 'BWP', '100'], [1, "Boss's Orders", 'ASC', '183'], [1, "Guzma", 'BUS', '115'],
    [1, "Judge", 'BKT', '143'], [1, "Korrina", 'FFI', '95'], [1, "Ultra Ball", '30C', '128'], [1, "Quick Ball", 'FST', '237'],
    [1, "Level Ball", 'AOR', '76'], [1, "Nest Ball", 'PAF', '84'], [1, "Evolution Incense", 'SSH', '163'], [1, "Pokémon Communication", 'BLW', '99'],
    [1, "Switch", '30C', '127'], [1, "Escape Rope", 'BST', '125'], [1, "Air Balloon", 'ASC', '181'], [1, "Float Stone", 'BKT', '137'],
    [1, "Choice Belt", 'ASR', '211'], [1, "Muscle Band", 'XY', '121'], [1, "Super Rod", 'BKT', '149'], [1, "Energy Retrieval", 'AOR', '99'],
    [1, "Pal Pad", 'FLF', '92'], [1, "Training Court", 'RCL', '169'], [1, "Great Ball", 'BCR', '129'], [1, "Strong Energy", 'FCO', '115'],
    [16, "Fighting Energy", 'MEE', '14']] },
  { id: 'glc_water', name: 'GLC Water (Greninja)', tier: 2, weight: 1, script: 'generic', src: 'MasterBall Traders 1.8.0 GLC deck (singleton, one type, no Rule Box)', list: [
    [1, "Froakie", 'CRI', '88'], [1, "Frogadier", 'CRI', '89'], [1, "Greninja", 'DET', '9'], [1, "Totodile", 'ASC', '41'],
    [1, "Croconaw", 'ASC', '42'], [1, "Feraligatr", 'SVP', '89'], [1, "Horsea", 'BST', '31'], [1, "Seadra", 'BST', '32'],
    [1, "Kingdra", 'BST', '33'], [1, "Snom", 'ASC', '52'], [1, "Frosmoth", 'ASC', '53'], [1, "Lapras", '30C', '17'],
    [1, "Kyogre", 'MEG', '34'], [1, "Palkia", 'CEL', '4'], [1, "Keldeo", 'ASR', '45'], [1, "Manaphy", 'BRS', '41'],
    [1, "Suicune", 'BKP', '30'], [1, "Articuno", '30C', '18'], [1, "Mantine", 'LOT', '58'], [1, "Professor's Research", 'BRS', '147'],
    [1, "Marnie", 'CPA', '56'], [1, "Cynthia", 'UPR', '119'], [1, "N", 'BWP', '100'], [1, "Boss's Orders", 'ASC', '183'],
    [1, "Guzma", 'BUS', '115'], [1, "Judge", 'BKT', '143'], [1, "Ultra Ball", '30C', '128'], [1, "Quick Ball", 'FST', '237'],
    [1, "Level Ball", 'AOR', '76'], [1, "Nest Ball", 'PAF', '84'], [1, "Evolution Incense", 'SSH', '163'], [1, "Pokémon Communication", 'BLW', '99'],
    [1, "Rare Candy", 'CES', '142'], [1, "Switch", '30C', '127'], [1, "Escape Rope", 'BST', '125'], [1, "Air Balloon", 'ASC', '181'],
    [1, "Float Stone", 'BKT', '137'], [1, "Choice Belt", 'ASR', '211'], [1, "Super Rod", 'BKT', '149'], [1, "Energy Retrieval", 'AOR', '99'],
    [1, "Pal Pad", 'FLF', '92'], [1, "Great Ball", 'BCR', '129'], [1, "Melony", 'CRE', '146'], [17, "Water Energy", 'MEE', '11']] },
  { id: 'glc_fire', name: 'GLC Fire (Charizard)', tier: 2, weight: 1, script: 'generic', src: 'MasterBall Traders 1.8.0 GLC deck (singleton, one type, no Rule Box)', list: [
    [1, "Charmander", 'ASC', '20'], [1, "Charmeleon", 'ASC', '21'], [1, "Charizard", 'PGO', '10'], [1, "Cyndaquil", 'BKT', '18'],
    [1, "Quilava", 'LOT', '41'], [1, "Typhlosion", 'LOT', '42'], [1, "Larvesta", 'CRE', '23'], [1, "Volcarona", 'CRE', '24'],
    [1, "Growlithe", 'SVI', '31'], [1, "Arcanine", 'UNB', '22'], [1, "Victini", '30C', '13'], [1, "Entei", 'ASC', '25'],
    [1, "Reshiram", '30C', '14'], [1, "Ho-Oh", '30C', '12'], [1, "Moltres", '30C', '11'], [1, "Heatran", 'LOT', '48'],
    [1, "Turtonator", 'BUS', '26'], [1, "Torkoal", 'SVI', '35'], [1, "Litleo", 'CEC', '36'], [1, "Pyroar", 'CEC', '37'],
    [1, "Professor's Research", 'BRS', '147'], [1, "Marnie", 'CPA', '56'], [1, "Cynthia", 'UPR', '119'], [1, "N", 'BWP', '100'],
    [1, "Boss's Orders", 'ASC', '183'], [1, "Guzma", 'BUS', '115'], [1, "Judge", 'BKT', '143'], [1, "Ultra Ball", '30C', '128'],
    [1, "Quick Ball", 'FST', '237'], [1, "Level Ball", 'AOR', '76'], [1, "Nest Ball", 'PAF', '84'], [1, "Evolution Incense", 'SSH', '163'],
    [1, "Pokémon Communication", 'BLW', '99'], [1, "Rare Candy", 'CES', '142'], [1, "Switch", '30C', '127'], [1, "Escape Rope", 'BST', '125'],
    [1, "Air Balloon", 'ASC', '181'], [1, "Float Stone", 'BKT', '137'], [1, "Choice Belt", 'ASR', '211'], [1, "Super Rod", 'BKT', '149'],
    [1, "Energy Retrieval", 'AOR', '99'], [1, "Pal Pad", 'FLF', '92'], [1, "Great Ball", 'BCR', '129'], [1, "Kiawe", 'BUS', '116'],
    [16, "Fire Energy", 'MEE', '10']] },
  { id: 'glc_psychic', name: 'GLC Psychic (Gardevoir)', tier: 2, weight: 1, script: 'generic', src: 'MasterBall Traders 1.8.0 GLC deck (singleton, one type, no Rule Box)', list: [
    [1, "Ralts", 'ASC', '87'], [1, "Kirlia", 'ASC', '88'], [1, "Gardevoir", 'SIT', '69'], [1, "Gastly", 'SSH', '83'],
    [1, "Haunter", 'CRE', '56'], [1, "Gengar", 'BKT', '60'], [1, "Mew", 'HIF', '32'], [1, "Mewtwo", '30C', '64'],
    [1, "Cresselia", 'UNM', '87'], [1, "Latios", 'PAR', '73'], [1, "Latias", 'TK8a', '30'], [1, "Deoxys", 'CES', '67'],
    [1, "Necrozma", 'SMP', '204'], [1, "Uxie", 'ASR', '65'], [1, "Azelf", 'SSP', '80'], [1, "Mesprit", 'FLI', '42'],
    [1, "Mimikyu", 'CEC', '96'], [1, "Spiritomb", 'UPR', '53'], [1, "Indeedee", 'RCL', '88'], [1, "Professor's Research", 'BRS', '147'],
    [1, "Marnie", 'CPA', '56'], [1, "Cynthia", 'UPR', '119'], [1, "N", 'BWP', '100'], [1, "Boss's Orders", 'ASC', '183'],
    [1, "Guzma", 'BUS', '115'], [1, "Judge", 'BKT', '143'], [1, "Ultra Ball", '30C', '128'], [1, "Quick Ball", 'FST', '237'],
    [1, "Level Ball", 'AOR', '76'], [1, "Nest Ball", 'PAF', '84'], [1, "Evolution Incense", 'SSH', '163'], [1, "Pokémon Communication", 'BLW', '99'],
    [1, "Rare Candy", 'CES', '142'], [1, "Switch", '30C', '127'], [1, "Escape Rope", 'BST', '125'], [1, "Air Balloon", 'ASC', '181'],
    [1, "Float Stone", 'BKT', '137'], [1, "Choice Belt", 'ASR', '211'], [1, "Super Rod", 'BKT', '149'], [1, "Energy Retrieval", 'AOR', '99'],
    [1, "Pal Pad", 'FLF', '92'], [1, "Great Ball", 'BCR', '129'], [1, "Fog Crystal", 'CRE', '140'], [17, "Psychic Energy", 'MEE', '13']] },
  { id: 'glc_lightning', name: 'GLC Lightning (Magnezone)', tier: 2, weight: 1, script: 'generic', src: 'MasterBall Traders 1.8.0 GLC deck (singleton, one type, no Rule Box)', list: [
    [1, "Pikachu", 'ASC', '55'], [1, "Raichu", 'ASC', '56'], [1, "Magnemite", 'MEG', '45'], [1, "Magneton", 'SVP', '153'],
    [1, "Magnezone", 'UNM', '60'], [1, "Mareep", 'DAA', '55'], [1, "Flaaffy", 'CRE', '48'], [1, "Ampharos", 'CRI', '90'],
    [1, "Toxel", '30C', '58'], [1, "Toxtricity", 'OBF', '72'], [1, "Zapdos", '30C', '55'], [1, "Zeraora", 'SCR', '55'],
    [1, "Raikou", 'BKT', '55'], [1, "Thundurus", 'CRE', '52'], [1, "Tapu Koko", 'ASC', '67'], [1, "Regieleki", 'ASR', '51'],
    [1, "Zekrom", '30C', '56'], [1, "Electabuzz", 'DRI', '68'], [1, "Electivire", 'BST', '45'], [1, "Professor's Research", 'BRS', '147'],
    [1, "Marnie", 'CPA', '56'], [1, "Cynthia", 'UPR', '119'], [1, "N", 'BWP', '100'], [1, "Boss's Orders", 'ASC', '183'],
    [1, "Guzma", 'BUS', '115'], [1, "Judge", 'BKT', '143'], [1, "Ultra Ball", '30C', '128'], [1, "Quick Ball", 'FST', '237'],
    [1, "Level Ball", 'AOR', '76'], [1, "Nest Ball", 'PAF', '84'], [1, "Evolution Incense", 'SSH', '163'], [1, "Pokémon Communication", 'BLW', '99'],
    [1, "Rare Candy", 'CES', '142'], [1, "Switch", '30C', '127'], [1, "Escape Rope", 'BST', '125'], [1, "Air Balloon", 'ASC', '181'],
    [1, "Float Stone", 'BKT', '137'], [1, "Choice Belt", 'ASR', '211'], [1, "Super Rod", 'BKT', '149'], [1, "Energy Retrieval", 'AOR', '99'],
    [1, "Pal Pad", 'FLF', '92'], [1, "Great Ball", 'BCR', '129'], [1, "Electropower", 'LOT', '172'], [17, "Lightning Energy", 'MEE', '12']] },
  { id: 'glc_grass', name: 'GLC Grass (Decidueye)', tier: 2, weight: 1, script: 'generic', src: 'MasterBall Traders 1.8.0 GLC deck (singleton, one type, no Rule Box)', list: [
    [1, "Rowlet", 'POR', '90'], [1, "Dartrix", 'OBF', '14'], [1, "Decidueye", 'SFA', '5'], [1, "Bulbasaur", 'MEG', '1'],
    [1, "Ivysaur", 'MEG', '2'], [1, "Venusaur", 'SLG', '3'], [1, "Snivy", 'BLK', '1'], [1, "Servine", 'BLK', '2'],
    [1, "Serperior", 'MEP', '64'], [1, "Virizion", 'DLR', '9'], [1, "Tapu Bulu", 'SFA', '6'], [1, "Zarude", 'CRE', '19'],
    [1, "Shaymin", 'DRI', '10'], [1, "Celebi", 'UNM', '4'], [1, "Tropius", '30C', '5'], [1, "Scyther", 'TEF', '1'],
    [1, "Heracross", 'CEC', '9'], [1, "Pinsir", 'TEU', '9'], [1, "Genesect", 'VIV', '16'], [1, "Professor's Research", 'BRS', '147'],
    [1, "Marnie", 'CPA', '56'], [1, "Cynthia", 'UPR', '119'], [1, "N", 'BWP', '100'], [1, "Boss's Orders", 'ASC', '183'],
    [1, "Guzma", 'BUS', '115'], [1, "Judge", 'BKT', '143'], [1, "Ultra Ball", '30C', '128'], [1, "Quick Ball", 'FST', '237'],
    [1, "Level Ball", 'AOR', '76'], [1, "Nest Ball", 'PAF', '84'], [1, "Evolution Incense", 'SSH', '163'], [1, "Pokémon Communication", 'BLW', '99'],
    [1, "Rare Candy", 'CES', '142'], [1, "Switch", '30C', '127'], [1, "Escape Rope", 'BST', '125'], [1, "Air Balloon", 'ASC', '181'],
    [1, "Float Stone", 'BKT', '137'], [1, "Choice Belt", 'ASR', '211'], [1, "Super Rod", 'BKT', '149'], [1, "Energy Retrieval", 'AOR', '99'],
    [1, "Pal Pad", 'FLF', '92'], [1, "Great Ball", 'BCR', '129'], [1, "Leafy Camo Poncho", 'SIT', '160'], [17, "Grass Energy", 'MEE', '9']] }
];

// ------------------------------------------------------------------ resolution

const missing = [], notes = [];

function resolveLine(deck, line) {
  const [n, name, set, num] = line;
  const want = norm(ALIASES[name] || name);
  let c = set && num ? bySetNum[set + ' ' + num] : null;
  if (c && norm(c.n) !== want) c = null;
  if (!c && set) {
    c = (byName[want] || []).find(x => x.s === set) || null;
    if (c) notes.push(`${deck.id}: ${name} ${set} ${num} -> ${c.s} ${c.num} (same set)`);
  }
  if (!c) {
    const prints = (byName[want] || []).slice().sort((a, b) => (/\d$/.test(a.f) ? 1 : 0) - (/\d$/.test(b.f) ? 1 : 0));
    c = prints.find(x => legalIn(x.f, deck.format)) || null;
    if (c) notes.push(`${deck.id}: ${name} ${set} ${num} -> ${c.s} ${c.num} (reprint)`);
  }
  if (!c && SUBS[name]) {
    const [sn, ss] = SUBS[name];
    c = (byName[norm(sn)] || []).find(x => !ss || x.s === ss) || null;
    if (c) notes.push(`${deck.id}: ${n}x ${name} ${set} ${num} -> ${c.f} (SUBSTITUTE: not in the engine)`);
  }
  if (!c) { missing.push(`${deck.id}: ${n}x ${name} ${set || ''} ${num || ''}`.trim()); return; }
  deck.counts[c.s + ' ' + c.num] = (deck.counts[c.s + ' ' + c.num] || 0) + n;
  for (let i = 0; i < n; i++) deck.full.push(c.f);
}

// test hook (formats_test.js): an extra standard deck from the environment, to prove that missing cards fail the run
if (process.env.META_DECKS_INJECT) STANDARD.push(JSON.parse(process.env.META_DECKS_INJECT));

const all = [];
for (const [format, list] of [['standard', STANDARD], ['expanded', EXPANDED], ['retro', RETRO_CLASSIC], ['glc', GLC]]) { // 1.8.0: + GLC
  for (const d of list) {
    const deck = { id: d.id, name: d.name, format, tier: d.tier, weight: d.weight, script: d.script, source: d.src, counts: {}, full: [] };
    for (const line of d.list) resolveLine(deck, line);
    all.push(deck);
  }
}
// the 1.7 meta decks become retro "Standard 2025" decks: read from the retro deck files this script wrote (set + number),
// or the first time from the old engine/meta_decks.json (full names, before this script replaced it with the standard pool)
const byFull = {};
for (const c of cards) byFull[c.f] = c;
const oldJson = JSON.parse(fs.readFileSync(path.join(__dirname, 'meta_decks.json'), 'utf8'));
const retroDir = path.join(DATA, 'ptcg_decks', 'retro');
for (const key of Object.keys(OLD_2025)) {
  const id = 'retro_' + key + '_2025';
  const deck = { id, name: '', format: 'retro', tier: OLD_2025[key], weight: 1, script: key === 'dragapult' ? 'dragapult' : 'generic',
    source: 'MasterBall Traders 1.7 meta deck (2025 G-I)', counts: {}, full: [] };
  const file = path.join(retroDir, id + '.json');
  const old = fs.existsSync(file) ? null : oldJson.find(x => x.id === key);
  if (old) {
    deck.name = old.name + ' (2025)';
    for (const f of old.cards) {
      let c = byFull[f];
      if (!c) { missing.push(`${id}: ${f}`); continue; }
      if (!legalIn(c.f, 'retro')) {
        // the 1.7 resolver sometimes picked a newer reprint: use a printing of that time, else SUBS
        const alt = (byName[norm(c.n)] || []).find(x => legalIn(x.f, 'retro'));
        const sub = !alt && SUBS[c.n] ? (byName[norm(SUBS[c.n][0])] || []).find(x => x.s === SUBS[c.n][1] && legalIn(x.f, 'retro')) : null;
        if (alt || sub) notes.push(`${id}: ${c.f} -> ${(alt || sub).f} (${alt ? 'reprint' : 'SUBSTITUTE: not legal in 2025'})`);
        else { missing.push(`${id}: ${f} (not legal in retro)`); continue; }
        c = alt || sub;
      }
      deck.counts[c.s + ' ' + c.num] = (deck.counts[c.s + ' ' + c.num] || 0) + 1;
      deck.full.push(c.f);
    }
  } else if (fs.existsSync(file)) {
    const prev = JSON.parse(fs.readFileSync(file, 'utf8'));
    deck.name = prev.name;
    for (const e of prev.cards) {
      const m = /^(\S+) (\S+) x(\d+)$/.exec(e);
      const c = m && bySetNum[m[1] + ' ' + m[2]];
      if (!c) { missing.push(`${id}: ${e}`); continue; }
      deck.counts[m[1] + ' ' + m[2]] = Number(m[3]);
      for (let i = 0; i < Number(m[3]); i++) deck.full.push(c.f);
    }
  } else { missing.push(`${id}: source deck not found`); continue; }
  all.push(deck);
}

if (missing.length) {
  console.log('MISSING CARDS (' + missing.length + '):');
  for (const m of missing) console.log('  ' + m);
  process.exit(1);
}

// ------------------------------------------------------------------ verification through the engine (same path as the mod)
const files = all.map(d => ({ id: d.id, name: d.name, format: d.format, tier: d.tier, weight: d.weight, script: d.script, source: d.source,
  cards: Object.entries(d.counts).map(([k, n]) => k + ' x' + n) }));
const load = JSON.parse(P.loadDeckPool(JSON.stringify(files)));
let bad = load.errors.length;
for (const e of load.errors) console.log('LOAD ERROR', e);
for (const d of all) {
  const v = P.validateDeck(JSON.stringify(d.full), d.format);
  const legal = JSON.parse(P.deckFormats(JSON.stringify(d.full)));
  console.log(d.format.padEnd(9), d.id.padEnd(24), String(d.full.length).padStart(2), v === '' ? 'OK' : 'INVALID ' + v, ' legal in: ' + legal.join(','));
  if (v !== '' || d.full.length !== 60) bad++;
  // the engine must read back exactly the same cards ("SET NUM" collisions would swap a card silently)
  const back = P.poolDeck(d.id);
  if (back && JSON.stringify(JSON.parse(back).deck.slice().sort()) !== JSON.stringify(d.full.slice().sort())) {
    console.log('ROUND TRIP MISMATCH', d.id);
    bad++;
  }
}
for (const n of notes) console.log('note', n);
if (bad) { console.log('FAILED:', bad, 'deck(s)'); process.exit(1); }

if (CHECK_ONLY) { console.log('check only: nothing written'); process.exit(0); }
const out = path.join(DATA, 'ptcg_decks');
const index = {};
for (const f of files) {
  const dir = path.join(out, f.format);
  fs.mkdirSync(dir, { recursive: true });
  fs.writeFileSync(path.join(dir, f.id + '.json'), JSON.stringify(f, null, 1) + '\n');
  (index[f.format] = index[f.format] || []).push(f.id);
}
// 1.9.0: keep ids this script did not generate (gym decks from tools/gen_gym_decks.py) when their file still exists
try {
  const prev = JSON.parse(fs.readFileSync(path.join(out, 'index.json'), 'utf8'));
  for (const [fmt, ids] of Object.entries(prev)) for (const id of ids) {
    if ((index[fmt] || []).includes(id) || !fs.existsSync(path.join(out, fmt, id + '.json'))) continue;
    (index[fmt] = index[fmt] || []).push(id);
  }
} catch (e) { /* no previous index */ }
fs.writeFileSync(path.join(out, 'index.json'), JSON.stringify(index, null, 1) + '\n');
// legacy outputs (the standard pool, full names) for code that still reads ptcg_meta_decks.json
const std = all.filter(d => d.format === 'standard').map(d => ({ id: d.id, name: d.name, cards: d.full }));
fs.writeFileSync(path.join(__dirname, 'meta_decks.json'), JSON.stringify(std, null, 1) + '\n');
fs.writeFileSync(path.join(DATA, 'ptcg_meta_decks.json'), JSON.stringify(std));
console.log('decks written:', files.length, JSON.stringify(Object.fromEntries(Object.entries(index).map(([k, v]) => [k, v.length]))));
