# Pocket card data snapshot (2.1.0)

Written by `node engine/pocket/gen/gen_pocket.js` (online run). `--offline` regenerates the cards from these files only.
Only gameplay fields are kept (no images, no art). Scope: TCG Pocket sets A1 (Genetic Apex), A1a (Mythical Island) and
P-A (Promo-A); every other Pocket set is collectible-only and is not downloaded.

| File | Source | License | Content |
|---|---|---|---|
| `tcgdex_A1.json`, `tcgdex_A1a.json`, `tcgdex_P-A.json` | TCGdex API `https://api.tcgdex.net/v2/en/sets/<set>` + `/cards/<id>` | MIT (tcgdex/cards-database) | name, category, HP, types, stage, evolves from, suffix (ex), attacks (cost, damage, text), abilities, weakness, retreat, trainer type and text |
| `flibustier_extra.json` | flibustier/pokemon-tcg-pocket-database `dist/cards.extra.json` (GitHub raw, jsDelivr fallback), subset A1 / A1a / PROMO-A | MIT | set, number, HP, retreat, weakness, stage per print (cross-check; it wins for Weakness) |
| `limitless_fallback.json` | `https://pocket.limitlesstcg.com/cards/<SET>/<n>` card pages, only for prints TCGdex lacks (P-A 101+) | card text used as data | same fields as TCGdex, parsed from the page |

Never used: deckgym-core (AGPL) or any data derived from it.

Notes
- Pocket Weakness is always +20: the generator writes `value: 20` regardless of the source.
- TCGdex lists a Colorless Weakness on a few promos (P-A 81, 88, 93); flibustier has none and is used (see `../report.json` `mismatches`).
- Snapshot first taken 2026-12-18; a later online run with `--check` reported 0 changes.
