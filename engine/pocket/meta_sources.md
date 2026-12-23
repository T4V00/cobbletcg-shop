# 2.1.0: Pocket meta deck sources

The NPC Pocket deck pool (`common/src/main/resources/data/tcgshop/ptcg_decks/pocket/*.json`, ids listed under the `"pocket"`
key of `ptcg_decks/index.json`) holds 20 archetypes of the A1 (Genetic Apex) and A1a (Mythical Island) eras of TCG Pocket.

## Where the lists come from
- Archetypes and their share: `https://play.limitlesstcg.com/decks?game=POCKET&format=standard&set=A1a` (A1a era, 14 decks)
  and `...&set=A1` (A1 era, 6 more decks that left the top of the A1a table).
- Decklists: for each archetype, the first decklist linked on its deck page (`/decks/<archetype>?game=POCKET&set=<era>`,
  i.e. a recent high placing) whose 20 cards are all from A1, A1a or P-A. Every archetype's first list qualified.
- Lists are used as data only (card counts, set codes, numbers). Deck names are archetype names; no player names are stored.
  `source` in each file names the archetype page and the era, not the player.
- Never deckgym-core (AGPL).

## File format
`{id, name, format: "pocket", tier, weight, script: "generic", source, zone, cards}`; `cards` = `"<SET> <NUM> x<N>"` with
Limitless set codes (`A1`, `A1a`, `P-A`); reprints resolve through `engine/pocket/sets/prints.ts` (`POCKET_PRINTS`).
`zone` = the Energy Zone keys (`ZONE_KEYS` in `engine/pocket/rules.ts`): the deck's attacking type(s), as `suggestZone`
gives them, except Pidgeot (Colorless attackers: one type, `water`, set by hand).

## Tier and weight
- tier 1: the most played archetypes of the era (share >= ~5 %, or the A1 top four still played in A1a).
- tier 2: 1-5 % share. tier 3: under 1 % (or A1-era decks that faded).
- weight: roughly proportional to the share, flattened (3.0 for the top deck down to 0.6) so every deck shows up.

## Refreshing
The pool was fetched on 2026-12-18. To refresh: pick the archetypes from the tables above, take one 20-card list each
(A1/A1a/P-A cards only), write the files in the format above, then run
`node engine/gauntlet.js <games> 2,3 --format pocket` (cwd `tcgshop/`) to check that every deck loads and plays.

## Tuning notes (2026-12-18)
- `POCKET_WEIGHTS` (engine/pro_ai.ts) = `{ board: 1.3, heal: 1.4 }`. Tried with `PTCG_POCKET_WEIGHTS` + `PTCG_ENGINE` (private
  bundle) on 300-600 games per level: prize/threat, threat/ready, prize/oppDamage/threat/hand, ready/energy/bench,
  low threat + spread, hand/hold were all within noise of `{}`; board/heal gave Hard 75.2 % vs 69.3 % (600 games).
- Final run (`node engine/gauntlet.js 400 2,3,4 --format pocket`, shared engine.js): Hard 73.0 %, Champion 71.8 %,
  Challenger 68.8 % (+-4.5 %), 0 crashes, 0 stalls, ~85-98 ms per ProAi step, ~13 turns and ~3.4 s per game.
- Decks the bots play best (both sides): Starmie ex / Articuno ex, Venusaur ex / Exeggutor ex; worst: Pidgeot,
  Gyarados ex / Greninja, Charizard ex / Moltres ex (Stage 2 / Magikarp lines are slow for SimpleTacticsAi).
- House builder (`POCKET_HOUSE`, engine/formats.ts): one line (one Energy type), staples Professor's Research / Poké Ball /
  X Speed, then the type's Basics to 16 cards; lower damage / HP / ex weights so Easy and Normal chaos vary the line
  (chaos 1.0: Charizard ex in ~half the builds instead of all).
