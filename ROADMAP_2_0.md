# MasterBall Traders Co. 2.0: phased roadmap

Research only; I edited no files. All paths are relative to `_addon-dev\` under the COBBLEVERSE instance. One "session" means about one long Claude working session, roughly 1–1.5 dev-days. Current versions: mod 1.4.1, API 0.4.1. The API was approved on NeoForge; the Fabric API is still pending, and the notice about it (item 19) is being handled separately.

**One fact checked for this roadmap.** `masterball-api\common\src\main\java\dev\masterball\api\item\CardItems.java:28-32` registers **one Item per card** (`<set>/cards/<leaf>`) plus 4 pack items per set. Going from 11.8k to about 24k physical cards plus 4.7k Pocket cards means about 29k card items and about 1k pack items. Startup time, registry sync (NeoForge sends the ID map at login), JEI/EMI indexing and the creative tabs therefore become real risks. Phase 2 measures them before committing to the full set list.

---

## Decisions the owner must make (recommended default in bold)

| # | Decision | Options | Recommended |
|---|---|---|---|
| D1 | Card scope for "every card" | (a) all English physical sets incl. promos, McDonald's, POP, trainer kits; (b) also Japanese-only; (c) also World Championship decks | **(a)**. Skip Japanese-only and WC decks (about 1,700 non-legal gold-border reprints). Revisit Japanese after 2.0. |
| D2 | Pocket in 2.0 | collectible only, or collectible plus a playable format | **Collectible in 2.0** (all 28 sets through C2). Playable Pocket becomes a separate "experimental" 2.1, starting with A1/A1a/P-A only. Full playability is about 2.5–3.5 months of card code. |
| D3 | Image hosting for about 2.5 GB more art plus Pocket art | GitHub release bundles (current method); per-set lazy download; no bundling (TCGdex/Limitless CDN at runtime) | **Lazy per-set bundles from GitHub releases** through the existing `ImageDownloader` manifest. Only sets the player opens get downloaded. Never pack images into the jar. |
| D4 | Real price refresh | frozen snapshot per release; opt-in daily JSON from a GitHub Action | **Monthly snapshot as a datapack, plus an opt-in server download (default OFF)**. |
| D5 | Special-set booster boxes (151, Prismatic, Crown Zenith, etc. had no English box) | keep them; gate them to real products only | **Gate**: special sets sell only ETB/bundle/tin/collection. Existing box items in saves keep working; they just stop being sold. |
| D6 | Posters' Pokémon art | player-supplied PNGs only; render the installed Cobblemon model; ship official art | **Cobblemon model baked at runtime + player PNGs + generated silhouette fallback**. Never bundle or auto-download official artwork. |
| D7 | Guard difficulty in village shops | as specified (220 HP ×2–3, dmg 14) | **As specified**, configurable, scaled by `Difficulty`. |
| D8 | Village shop count / chance | 40 designs, 70% near villages, 0% standalone | **As requested**. Also support `repurposed_structures:villages_overworld`. |
| D9 | CobbleDollars hard dependency on NeoForge | keep it required; make it soft | **Make it soft on NeoForge** (fallback to an internal wallet). The Cobblemon Official pack and Cookiemon ship without it. Deferred to Phase 7 if time is short. |
| D10 | Version naming | ship all of it as one 2.0; ship phases as 1.5 … 2.0 | **Ship phases incrementally (1.5, 1.6, … 2.0)**. Each phase below can ship on its own. |
| D11 | Cobblemon floor | `*`; `>=1.7.0` | **`>=1.7.0`** (Fabric) and `[1.7.0,)` (NeoForge). All reflection targets were verified identical on 1.7.3 and 1.8.4. |

---

## Phase 1: Performance and compatibility hardening (ship as 1.5.0)
**Why first:** cheap, independent, helps every current user, and Phase 2 (2–3× more cards and sets) would make today's hotspots worse.

**Deliverables**
1. GUI draw-call batching. In 1.21.1 every `GuiGraphics.fill` outside `drawManaged` is its own draw call, and the phone home screen does about 3–6k per frame.
   - Wrap these helpers in `ctx.drawManaged(...)`, never nested: `client/binder/Ui.roundedGradient/glass/roundedOutline`, `StylePainter.circle/ring`, `PhoneScreen.ring()`, the stats glyph (about line 605), phone casing/halo (render lines 397–422), the binder `drawUnder` pass.
   - Fix the wrong comment in `client/screen/Draw.java` (about line 52).
2. Wallpaper bake. In `client/phone/PhoneWallpaper.java` (lines 123–250), bake the static layer through `client/binder/StyleBake` (key: style, colour, size, GUI scale). Draw only stars and fireflies live.
3. Displays app cache. `PhoneScreen.displaysApp()` (about lines 1085–1100) runs `ItemStack.parse` for every slot every frame. Rebuild rows only when the `ClientSocial.displays` generation changes.
4. Card back quad. `masterball-api/.../client/CardItemRenderer.render()`: skip the back face in `ItemDisplayContext.GUI` and on wall-hung displays. In the world, draw it only when the camera is behind the card. This halves card draw calls.
5. Display LOD in `client/render/ShopRenderers.DisplayRenderer.render()` (from line 519):
   - beyond 16 blocks: no paper tags, glows or sparkles;
   - beyond 32: no `stackBehind`/`standFoot`, cards as one flat quad;
   - beyond 48: boxes and packs only;
   - one light lookup per block entity when far.
6. `CardTextures`: at most about 8 new texture uploads per frame, with a placeholder until loaded.
7. Per-frame string and allocation caches:
   - `GeneralBinderScreen.drawOver` (`String.format("%03d")`, `"x"+count`), cached in the pooled `Cell`;
   - the phone clock and compact numbers;
   - pooled `Area` hit-boxes.
8. Server ticks:
   - `PokemonRepeller.tick` and `CleaningRobot.tick` (drop the `new ArrayList<>(SERVER)` copy every tick);
   - `EventManager.serverTick` (cache `ShopLife.zoneLoaded` per zone per second);
   - `StatuePacks.tick` (use the `ZoneCrowd` snapshot instead of `getEntitiesOfClass`).
9. Protection gap. Add a common mixin on `Explosion.finalizeExplosion` that filters `toBlow` inside `ShopZones`, plus an optional `PistonBaseBlock` mixin. Phases 5 and 6 reuse both.
10. Compat:
    - version floors (D11);
    - bump fabric-api to 0.116.18 and Fabric Loader to 0.19.x in `gradle.properties`;
    - smoke-test on the "COBBLEVERSE … (1)" instance (Cobblemon 1.8.4, Cobbleverse 1.8.1) and on ATMons 2.2.1 (NeoForge);
    - check that `CobblemonWheelCompat.freeSlot` still finds an Orientation with 1.8's extra wheel entries;
    - add a Curios path beside `compat/AccessoriesCompat`;
    - confirm Pokeblocks plush selling with pokeblocks-neoforge 1.5.0.

**Risks:** `drawManaged` changes draw order only if helpers interleave text, so leave text-bearing `Ui.button/chip` unwrapped. ImmediatelyFast on Fabric hides the gains, so measure on NeoForge.

**Effort:** 3–4 sessions.

**Headless tests:**
- Extend `shop/GuiCacheSelfTest` and `RenderCacheSelfTest`, including a pixel check that the wallpaper bake matches the live drawing (same method as `StyleBake`).
- Count draw calls with a debug counter mixin on `BufferUploader.drawWithShader`, logged by `/tcgshop debug drawcalls`. Gate: phone home under 400.
- Time ticks with `/tcgshop debug tickprof` over 6,000 ticks on a test world with 3 shops.
- `gradle build` for both loaders, plus the existing `runGameTestServer` if present.

---

## Phase 2: Card data 2.0, all physical cards, Pocket collectibles, real prices (API 1.0.0 + mod 1.6.0)
**Items covered:** 1, 3, 14 (data part), price re-check.

**Deliverables**
1. **One catalog generator** (new `masterball-api/tools/gen_catalog_v2.py`, standard library only) keyed by TCGdex set id. It replaces the ScalperTCG-jar dependency and the three duplicated group tables (`TCG_GROUPS` in `gen_card_catalog.py`, `SET_GROUPS` in `tcgshop/tools/fetch_prices.py`, and the one used by `fetch_rarities.py`).
   - Master data: TCGdex `api.tcgdex.net/v2/en` or `github.com/tcgdex/cards-database` (MIT), with 221 sets and 24,147 cards.
   - Cross-check counts, `legalities` and `regulationMark` against pokemontcg-data's static JSON on GitHub, not its live API.
   - A **legacy map** keeps the 68 existing sets' ids and leaf ids byte-identical (e.g. `masterball:paldeanevolved/cards/pal269`). New sets get `masterball:<tcgdexId>/cards/<localId>`.
   - Fix the `pflames` name ("Paldean Flames" should be "Phantasmal Flames").
   - Emit a per-set `products` list (which sealed SKUs really exist) for Phase 3.
2. **About 101 missing sets / about 9,000 cards:** WotC/e-Card, all EX, DP/Pt/HGSS, BW, XY, SM, the rest of SWSH, SV/ME promos and energies, McDonald's, POP, trainer kits. Optional: Jumbo. Pre-add ME07 Flowing Fists, hidden until 2027-02-06.
3. **Pocket as collectibles under new ids** `tcgp_a1 … tcgp_c2`, plus promos `tcgp_pa/pb/pc` and `tcgp_sp1`. That is 28 sets and 4,723 cards, which avoids the purge in `CardCatalog.REMOVED_SETS` + `migrate/RemovedItems` + `ItemStackMixin`. Keep that purge as is.
   - Source: flibustier/pokemon-tcg-pocket-database (MIT), using `sets.json`, `cards.min.json`, `cards.extra.json`, `rarities.json` and `pullRates.json`.
   - Images: Limitless CDN `limitlesstcg.nyc3.cdn.digitaloceanspaces.com/pocket/<SET>/<SET>_<nnn>_EN.webp`, packaged into bundles by `tools/build_image_bundles.py`. Remove its `POCKET_SETS` skip list, and the same list in `fetch_rarities.py` and `gen_api_lang.py`.
   - `card/Rarity.java`: add a POCKET family: diamond 1–4, star 1–3, shiny 1–2, crown, anomaly.
   - `pack/PackContents.java`: Pocket branch driven by `pullRates.json`:
     - 5-card packs;
     - "Rare Pack" at 0.05% as the god tier;
     - 6-card "+1" packs at 5.238% (8.33% in A4/A4a);
     - 4-card Deluxe packs (A4b, B4b);
     - C1, C2 and SP1 are missing from `pullRates.json`, so copy the B4 table.
   - Price Pocket cards synthetically by rarity, from `rarities.json` tradePrice and points, since Pocket has no real market.
4. **Prices** (`tcgshop/tools/fetch_prices.py` rewritten):
   - Join on TCGdex `variants_detailed[].thirdParty` (tcgplayer productId) to tcgcsv `/tcgplayer/3/{group}/prices` marketPrice per subType, falling back to lowPrice.
   - When TCGplayer has nothing, use Cardmarket `price_guide_6.json` trend/avg30 converted EUR→USD.
   - Keep the output format (`cards_usd`, `rarity_median_usd`, `rarity\cards.json` "v").
   - Damp `MarketModel` noise for cards with a real price.
   - Add `.github/workflows/prices.yml` in masterball-api. It runs the script daily and publishes `prices.json` as a release asset.
   - `PriceService` gets an opt-in loader (config `onlinePrices: false`) that layers the downloaded JSON as a datapack override, syncs via `PriceSyncPayload`, and falls back to the bundled snapshot.
5. **Engine mapping:** rerun `tcgshop/tools/gen_ptcg_map.py`; the engine has 15,370 cards. Target is over 80% of physical cards playable, up from 9,047 mapped today. Rerun `fetch_card_i18n.py` for Spanish card texts.
6. **Binder at scale** (it becomes unusable without this):
   - `GeneralBinderScreen`: group sets by series (WotC, EX, DP, HGSS, BW, XY, SM, SWSH, SV, ME, Pocket) with collapsible headers and a set search box;
   - build the grouped list once per `dirty` (today it is iterated at lines 243, 365, 467, 1067);
   - GUI-scale-aware panel instead of the fixed 700×420 cap, and a cell size option (S/M/L);
   - creative tabs split per series (`CardItems` lines 34–44).

**Risks**
- **Registry size.** About 30k items: measure startup, login sync and memory on both loaders with the full catalog behind a config/dev flag before release. Fallback if NeoForge registry sync or login takes too long: ship old-era sets as a second content jar or lazily, or give new sets a data-component card item (new sets only, so saves are unaffected).
- **Download size.** About 3.1 GB today grows to about 5.6 GB plus Pocket at roughly 0.6–0.9 GB. D3's per-set lazy bundles are mandatory.
- **Save compatibility.** A golden test asserts all 11,767 legacy ids still resolve.
- **Legal.**
  - Card art is © Pokémon/Nintendo. The MIT license covers TCGdex and flibustier data only, so the art status does not change from today.
  - TCGplayer-derived prices: the gray area is unchanged.
  - Card names are trademarked, the same as today.
  - Do not ship TCGdex `pricing` raw; ship derived numbers only.
- **Lang file size:** about 30k names × 2 languages.

**Effort:** 7–9 sessions (generator 2, Pocket 2, prices + Action 2, binder grouping 1–2, size testing 1).

**Headless tests**
- Python asserts in the generator: legacy id set ⊆ new id set; every set count matches TCGdex ±0; no duplicate leaf; every card has a price or rarity fallback.
- A Java unit test in API `common/src/test`: load `catalog.json`, check every `CardCatalog` set has a pack item and all Pocket rarities map.
- A `PackContents` Monte-Carlo test: 1M openings per Pocket set within ±5% of `pullRates.json`.
- Run `runServer` headless with `--nogui` and a stop-after-load hook: record startup ms and heap in the log as a regression gate.
- Before/after price diff report (`tools/price_diff.py`): flag over 5× changes for manual review.

---

## Phase 3: Sealed products and "a box of every set" (mod 1.7.0)
**Items covered:** 10, 11, part of 7's furniture, and the exclusives Phase 5 needs.

**Deliverables**
1. **A generic `SealedProductItem`** (new `tcgshop/.../shop/sealed/`) with a data component `{type, set, packs, promo, extras}`, like `BoosterBox` does with BOX_SET.
   - Types, by priority:
     - ETB 9/10 packs + promo + sleeves/dice cosmetic;
     - PC ETB 11 packs + exclusive promo, rare, sold only in village shops;
     - booster bundle 6;
     - tin 4 + promo;
     - mini tin 2 + art card;
     - 1-pack and 3-pack blister;
     - collection box 4–6 + promo + oversized;
     - premium collection 6–8;
     - SPC about 12;
     - UPC 16–18 + metal card + playmat cosmetic;
     - Build & Battle 4 + 23-card evolution pack;
     - League Battle Deck: a real 60-card list usable in `PtcgDuels`;
     - Holiday Calendar 7 packs;
     - Trick or Trade bundle of 3-card mini packs;
     - McDonald's 4-card packs;
     - JP 30×5 box.
   - Opening reuses `PackItem`/`PackOpener` in sequence, like `lategame/cases/SealedCases`.
   - One placeable block model per type family (about 8 models: ETB, tin, mini tin, blister, bundle, collection, UPC, deck box), recoloured per set via tint or an atlas, not one model per set.
2. `PriceService.Sealed` enum becomes a data-driven map: kind → per-set USD from the new `sealed_usd` (half_box, booster_bundle, build_battle, blister_1, blister_3, checklane, mini_tin, tin, collection, premium_collection, upc, pc_etb, sleeved_pack, deck).
   - Source: tcgcsv non-card products (no "Number" extendedData), regex-classified, excluding Code Card, Case and Display.
   - Cardmarket `products_nonsingles_6.json` as the EU fallback.
3. Per-set `products` gating (D5) in `BoosterBox`, `WholesalerEntity.rollStock`, `ShopServer.phoneCatalog()`, `SealedCases.hasBoxes` and the vending machines.
4. **Box of every set:**
   - (a) creative tab: loop `CardPools.sealedSets()` instead of the 6 hard-coded boxes at `item/TcgItems.java:104-105`;
   - (b) a **"Collector's Vault"** item: one box, or the set's real top product if it has no box, for every set, opened set by set;
   - priced at the sum of contents × 0.95. That is tens of millions of CD, so put it in Empire/Luxury as an end-game sink;
   - add a cheaper "Pack Vault" (one pack of every set).
5. Display support for the new kinds in `ShopDisplayBlockEntity` and `DisplayKind` (BOX_SHELF/BOX_PALLET/COUNTER/SHOWCASE accept every `SealedProductItem`), plus NPC customer demand weights for them.

**Risks**
- Item count: one registry entry, so none.
- Model and texture work.
- Price outliers for vintage sealed (aquapolis box $71,999): cap the Vault price formula.
- Pocket sets have no sealed products: Pocket packs only.

**Effort:** 5–6 sessions.

**Headless tests**
- Unit tests: every `(type, set)` permitted by the `products` table opens into the declared pack count; no special set yields a 36-box.
- Price coverage: every sellable SKU has a price.
- GameTest: place each block type, open it, count inventory.

---

## Phase 4: Duel AI 2.0, formats and regulations, Challenger, PvE challenges (mod 1.8.0)
**Items covered:** 4 (paper), 14, 18, 20 (themed PvE), and the Tower dependency.

**Deliverables**
1. **`ProAi` in `tcgshop/engine/bridge.ts`**, keeping twinleaf `SimpleTacticsAi` only for Easy:
   - whole-turn beam search over `Simulator` clones with phase move ordering: draw Supporters → search → bench/evolve → attach → gust → retreat → attack;
   - damage/KO calculator with prize values (ex/V = 2, Mega ex = 3);
   - an opponent-reply penalty for exposed multi-prize liabilities;
   - expected-value coin flips instead of `ALL_HEADS`, and determinized hidden info instead of `NO_SHUFFLE`;
   - resource holds: Boss's Orders for lethal; Unfair Stamp, Judge and Special Red Card after a KO; Night Stretcher until needed; stop deck thinning under 8 cards;
   - its own Supporter logic, since twinleaf's `play-supporter-tactic.ts` has the `supporterTurn` bug;
   - simulation caps of about 150 (Hard) and about 600 (Champion) per step.
2. **Wire difficulty into play.** `PtcgDuels` (`LEVELS`/`LEVEL_CHAOS` line 50, `startAi` about 446, `create`) passes `level` through, so `p.bot = {level}`. Add tier 4 "challenger" and a League `AI_WIN` entry.
   - `PlayTables.java:364` mix shifts toward normal/hard.
   - `WanderingDuelistEntity.LEVEL` becomes a roll by location and difficulty.
   - Add `startAi(..., forcedDeck)` for the Tower and challenges.
3. **Archetype scripts** for Dragapult spread, Basic Box/Kangaskhan, Alakazam, Crustle stall, Slowking, Festival Lead, N's Zoroark and Excadrill.
   - Verify each meta card's agent-written effect with bot-vs-bot runs first, highest risk first: Slowking, Alakazam, Crustle/Mist, Festival Grounds, Legendary Pyroduct, Telepathic Psychic, TR Petrel/Watchtower.
   - Implement Growing Grass Energy (POR 86), the one missing meta card.
4. **Deck pools by format:** `data/tcgshop/ptcg_decks/<format>/*.json`, each deck with `{id, name, format, tier, weight, script, list by set+number}`.
   - Standard TEF–DLR: about 18 decks (the 11 collected lists plus 7 more from limitlesstcg.com).
   - Expanded: about 12.
   - Retro: the existing 8 2025 decks, plus Haymaker and Raindance.
   - `engine/meta_decks.js` must fail on missing cards instead of FILL-padding.
   - Pick decks weighted by meta share.
5. **Format enforcement in `deckProblem(deck, format)`:**
   - STANDARD: H/I/J regulation marks plus a reprint-name map;
   - EXPANDED: BLW→now set range plus a ban list JSON (`data/tcgshop/ptcg_formats/expanded.json`, including the Medicham V ban);
   - UNLIMITED;
   - GLC: singleton, one type, no Rule Box;
   - a `format` field on League decks, tables, tournaments and Worlds;
   - format picker plus legality badges in `client/screen/league/DeckBuilderPanel.java`;
   - update `MODERN` (bridge.ts:577): drop SWSH, add ASC/DLR/M7/30C/MEP;
   - store multiple decks per player in `duel/League.java` (one per format).
6. **The Challenger NPC** (`entity/ChallengerEntity`, modelled on `WanderingDuelistEntity`):
   - weekly rotating name and signature deck;
   - best-of-3 at tier 4 with 3 different top decks;
   - entry fee in CobbleDollars;
   - rewards: unique `duel/Cosmetics` playmat/sleeve, ribbon advancement, League points, sealed League Battle Deck;
   - win streak shown in the Ranking app;
   - a ladder of 10 named challengers.
7. **Themed PvE challenges (`ptcg/challenge/`):**
   - `ChallengeDef` loaded from `data/tcgshop/challenges/*.json`: type gyms, Elite Four + Champion, Team Rocket raid, Fossil Week, rule mods;
   - SavedData `tcgshop_challenges`;
   - `Cosmetics.Rule.CHALLENGE` plus new cosmetic kinds: sleeves via `CardArt.back()`, playmats, binder covers, phone frames;
   - advancements from `tools/gen_advancements_challenges.py` (en + es);
   - shown as a League "Challenges" rail tab.
8. **More reasons to play TCG** (item 18):
   - daily/weekly duel quests (win with type X, win at Hard);
   - first-win-of-day pack;
   - ranked season rewards;
   - a "duel pass" track using existing `Cosmetics` rules;
   - customers at Play Tables pay small appearance fees;
   - a Dex bonus: owning the cards of your Cobblemon party gives duel XP.

**Risks**
- GraalJS cost of beam search on the server thread. It already runs off-thread in `PtcgEngine.call`; enforce the per-step caps and time-box each step (e.g. 250 ms), falling back to greedy.
- A strong AI can feel unfair: keep Easy and Normal truly easy.
- Agent-written card effects may be wrong.
- Decklists go stale on 2027-02-06 when Flowing Fists releases. The data-driven pool makes that a data-only update.

**Effort:** 9–12 sessions (ProAi core 3–4, scripts and card checks 2–3, formats 2, Challenger + challenges 2–3).

**Headless tests**
- `engine/test.js` gauntlet in Node: ProAi vs SimpleTacticsAi, 200 games per deck pair, with a CI gate of ≥75% ProAi win rate at Hard and ≥85% at Champion. Also a crash/stall rate of 0 and the average ms per step.
- `common/src/bench/java/PtcgBench.java` runs the same on GraalJS.
- `deckProblem` unit fixtures: legal/illegal per format, ban list, GLC.
- `meta_decks.js` strict mode: CI fails on any unresolved card.

---

## Phase 5: World: 40 village card shops, guards and theft, TCG Tower, prefab shops (mod 1.9.0)
**Items covered:** 2, 7, 21. Depends on Phase 3 (products) and Phase 4 (forced deck, AI tiers).

**Deliverables**
1. **Placement refactor.** Pull `world/BankruptShopStructure` logic out into `world/VillageAdjacentPlacement`.
   - Default `villageStructureSets` adds `repurposed_structures:villages_overworld`.
   - Generalize `overlapsVillage` to "any structure", so shops avoid Cobbleverse gyms and towers, Pokécenters, RGS, YUNG's and cobblemonextrastructures.
2. **Village shops (`VillageShopStructure` + `VillageShopPiece`):**
   - `nearVillageChance` 0.70, `standaloneChance` 0, 36–64 blocks from the village, `VILLAGE_SEARCH` 128;
   - structure_set `tcgshop:village_card_shop` (random_spread, spacing 17, separation 6, new salt);
   - 40 JSON designs in `data/tcgshop/tcgshop_village_shop/` in the ParkDesign format, generated by `tools/gen_village_shops.py`;
   - 8 archetypes × 5 biome themes, 9–15 × 9–15 footprint, 6–10 high;
   - worldgen places only static blocks plus a `tcgshop:npc_shop_anchor` block entity.
3. **Hydration on first visit** (`world/npcshop/NpcShopState`, SavedData). Within 48 blocks it places at most 6 fixtures from the design markers, owned by `NPC_SHOP_UUID`. Stock is seeded from the Phase 3 products:
   - boxes, ETBs and tins;
   - counter singles worth 50–5,000 CD;
   - a showcase chase card worth 5k–60k;
   - prices at market × 1.05–1.25;
   - restock every 5 days.
   - `ShopkeeperEntity` (invulnerable `TcgNpc`, TraderScreen-style buy UI) plus 2–3 guards.
   - NPCs despawn (state kept) when no player is within 96 blocks for 60 s.
4. **Protection:** `NpcShopProtection` (BREAK/USE veto), the Phase 1 explosion mixin, and LCS boxes excluded from `CollectorHunt` block edits, `ShopZones` overlap and `MansionService.check()`.
5. **Theft and guards:**
   - generalize `entity/CollectorTheft` into a `TheftCase` keyed by victim, and pull `CollectorHunt.HuntGoal` out into a `Hunter` interface;
   - steal by sneak + right-click on a counter/showcase slot, then confirm; the alarm is always on;
   - guards: 220 HP, damage 14, armor 16/4, knockback resistance 0.8, speed 0.30 + Speed I, follow 96, give up after 600 ticks, hunt 9,000 ticks;
   - one guard has a crossbow;
   - reinforcements after 60 s, capped at 6;
   - outcomes: Wanted 7 days, or voided card plus 2× fine, or crime-scene closure;
   - optional Cobblemon challenge to make a guard stand down.
6. **Shop exclusives:**
   - shop-stamped promo print variant (API print-variant system);
   - Local Exclusive Pack;
   - PC ETB;
   - 40 cosmetics, one per design;
   - loyalty stamp card;
   - advancements for visiting 10/25/40 shops and "Wanted!".
7. **`compat/TrainerBattle`**, pulled out of `MayorBattle`: `start(player, entity, name, teamSpecs, skill, End)`. Optional RCT team import through reflection on `rctapi` when `rctmod` is present.
8. **TCG Tower** (`tcgshop:tcg_tower`, spacing 64, separation 24, at least 160 blocks from villages, 17×17, about 56 high):
   - lobby, 5 type floors, vault;
   - `TowerMasterEntity` offers a choice of TCG duel (hard, hard, hard + forced meta, champion, champion) or Cobblemon battle (teams 3/4/5/6/6 at party level +0…+8);
   - `TowerState` per-player bitmask, 10-minute cooldown after a loss;
   - `TowerLiftBlock` instead of per-player collision;
   - unbreakable `tower_gate`;
   - floor rewards 2k/4k/7k/12k/20k CD plus a pack;
   - `TowerPrizeBlock` with a 50k–500k card that can't be broken, stolen or claimed until all floors are cleared (`towerPrizeMode: per_player` default);
   - Tower Map sold by the Wholesaler.
9. **Three prefab shops** (`tcgshop:prefab_shop_stone|iron|gold`):
   - generalize `MansionBuilder` into a `TickBuilder`;
   - preview and confirm flow from `MansionService`;
   - JSON designs from `tools/gen_prefab_shops.py`;
   - prices: stone about 145,000, iron about 380,000, gold about 690,000 (components × 0.9 + build fee 15k/50k/85k), in `EconomyConfig`;
   - respect the one-shop rule (relocate flow).
10. Optional in this phase, otherwise post-2.0: Collector's Cabin (1–2 days, reuses TraderEntity) and Roadside Booster Kiosk (1 day, reuses VendingMachine).

**Risks**
- Block entities in a `WorldGenRegion` across chunk borders, hence hydration on first visit.
- `/locate` can be up to about 6 chunks off.
- Structure references reach only 8 chunks, so keep `MAX_OFFSET` ≤ 96.
- Entity count and FPS: despawn rule and the 6-fixture cap.
- Cobblemon reflection on 1.7.3 vs 1.8.4: verified, but recheck `TrainerBattleActor` on NeoForge.
- Griefing exploits: pistons, Create contraptions in the CVCR pack, and Endermen. Add the piston mixin and veto mob griefing inside the boxes.
- Designing 40 genuinely distinct, good-looking buildings is the long pole.

**Effort:** 14–18 sessions (placement and infrastructure 3, designs 4–6 with in-game screenshot iteration, theft and guards 3, Tower 3–4, prefabs 2).

**Headless tests**
- Design validator in Python: footprint bounds, required markers (keeper, ≥2 guard, door, ≤6 displays), no floating blocks, palette resolves to valid blockstates.
- GameTest structure placement: spawn each of the 40 designs via a `/place template`-style test, assert the anchor exists and protection vetoes a break and a TNT blast.
- Seeded worldgen scan: `runServer` with a fixed seed, pre-generate a 4k radius (Chunky if available), count shops per village. Gates: about 70% of villages within 128 blocks, 0 overlaps with village pieces.
- Unit test of `TheftCase` state transitions.
- Tower: bot-driven TCG floors through `PtcgDuels` hooks in a GameTest; Cobblemon floors only in a manual pass.

---

### 5b. TCG Gyms (user request 2026-12-17)
Cobbleverse-style gym structures, but for the TCG. User decision: the leaders represent the 15 best real-world pro players.
- **15 gym structures**, one per leader, placed like the village shops (Phase 5 placement), never overlapping Cobbleverse gyms. Each has a themed arena with a Play Table, trainers to beat first, and the leader.
- **Leaders:** each one plays that pro's famous winning or signature decklists (decklists are public tournament results), at the Challenger AI tier with the matching archetype script, best-of-3.
  - Leaders get **parody names very similar to the real ones** (user decision 2026-12-17: recognizable, one or two letters changed, e.g. a swapped vowel), with original looks. The mod never claims they are the real people and uses no photos or likeness; the exact real names only appear in `research_2_0/pro_gyms.md`.
  - Formats follow each list's era: Standard, Expanded, or Retro for old lists.
- **Rewards:**
  - an exclusive TCG gym badge per leader (badge-case item, advancement, en + es);
  - an exclusive cosmetic (sleeve or playmat) and a signature promo-style card reward;
  - all 15 badges unlock a "Champion of Champions" rematch with a unique title and playmat.
- **Gym map:** a TCG Gym Map item (sold by the Collector and the phone) that marks the nearest unbeaten TCG gym, like a vanilla explorer map (map decoration plus a structure locate on the server, async, with a cooldown). There is also a phone "Gyms" page listing badges and the gyms you've found. Xaero's waypoints are added when the mod is present (soft compat).
- **Selftest:** every leader deck validates in its format, every structure template loads, and the map locate finds a gym in a test world.

## Phase 6: Social, phone, binder polish, posters, NPCs/events, Cobblemon (2.0.0 release)
**Items covered:** 5, 8, 9, 13, 17, 20.

**Deliverables**
1. **Phone home 2.0** (`client/screen/PhoneScreen.java`):
   - turn the `apps` list into a key → `AppDef` registry map (`def(key)` at line 1240 becomes O(1), and dock indices no longer break);
   - pages of fixed 4×4 (page 1: widgets + 3×4), page dots, swipe/wheel/arrow keys;
   - edit mode via 0.6 s long-press or Settings → "Home screen": drag between pages and the dock, folders as a 3×3 overlay, an always-present App Library page;
   - custom icons: `glyph:` / `item:` / `mon:<species>` (Cobblemon `drawProfilePokemon`, baked) plus colour or gradient and shape;
   - stored client-side in `config/tcgshop-phone-client.json`, with unknown keys dropped;
   - more Settings options: icon labels, haptic sounds, notification filters, clock format, data saver (disables the live wallpaper).
2. **Friends trading and sharing** (server: `shop/SocialServer`, `trade/TradeManager`):
   - phone Trade app: no distance limit when both players are friends and online; source is binder or inventory; 1–5 cards each; `TradeMeter` verdict; `phoneTradesPerDay` 5; graded cards allowed only between friends;
   - Share: a card snapshot or a read-only binder page as a Messages item that opens `CardZoom` with Wishlist and Make Offer;
   - Gift: per-day limit, excluded from `pulled`;
   - Wonder Pick: daily, 1 of 5 cards from a friend's recent pulls.
3. **Binder polish:**
   - "duplicates only" filter, sort by recently obtained;
   - multi-select actions Send / Offer / Add to deck / Wishlist missing;
   - "friends who own this" in `CardZoom`, plus price history once Phase 2 provides a series;
   - Personal Binder: page overview/jump, 4/9/12-pocket layouts, named pages, auto-fill set in order.
4. **Posters** (`PosterBlockEntity`, replacing and extending `shop/DecorBlocks.PosterBlock`):
   - 1025 species via a Cobblemon model baked into a shared 2048² dynamic atlas (`TextureTarget` + `NativeImage`, like `StyleBake`), or a player PNG from `config/tcgshop/posters/{pokemon,backgrounds}/` through a virtual pack (pattern: `masterball-api/.../client/images/ImageResourcePack`);
   - silhouette + dex plate fallback for the about 174 species without a model (`client/art/Silhouette`);
   - about 20 generated backgrounds (`tools/gen_poster_bg.py`);
   - sizes 1×1 to 3×3 multiblock; shapes rect/rounded/circle/card/banner; frames none/wood/gold/neon/Poké Ball/holo; types flat/canvas/cutout/banner/holo;
   - `PosterScreen` with species search;
   - live model only within 8 blocks, respecting `ClientCull`.
5. **New NPCs and events:**
   - NPCs: Retired Pro (deck recipes into DeckBuilder), Card Artist (signed print variant), Kid with a binder, Officer (LCS reinforcements and your own HEIST alarms), Pelipper Courier (Cobblemon actor tied to `lategame/delivery/PokeDelivery`);
   - 8 or more JSON events in `tcgshop_events/`: Prerelease Weekend, Mass Outbreak demand, Shiny Sighting, Ditto Impostor, Kecleon Shoplifter (battle to resolve), Smeargle graffiti, Pikachu fan meetup, Regional announcement.
6. **Cobblemon interactions** (reflection only):
   - `POKEMON_CAPTURED` / `EVOLUTION_COMPLETE` / `BATTLE_VICTORY` hooks: +5% sell price for caught species, a starter promo, a cry on pulling a party species;
   - shop helper Pokémon (Pickup → daily pack, Psychic → grading odds, Fighting/Dark → guard);
   - card lure spawns;
   - fair Pokémon-for-cards trader;
   - Cobblemon 1.8 items (TMs, Type Gems, Tera Shards) as trader goods and prizes, behind a version check.

**Risks**
- Legal: never bundle official art or Cobblemon assets (CC BY-NC-SA), only render them at runtime. Player PNGs are not synced server→client.
- Poster atlas memory: cap 256 slots with LRU.
- Trade duplication exploits: re-check both sides at swap time, atomically, inside one server tick, as now.
- Remote trading abuse: daily caps and a log.
- Phone layout migration: if the file is missing, generate it from the current order.

**Effort:** 12–15 sessions (phone 3–4, social 3, binder 1–2, posters 3, NPCs/events 2, Cobblemon 2).

**Headless tests**
- Unit tests for phone layout JSON migration (unknown keys, new apps appended).
- `TradeManager` property test: random interleavings of offer, cancel, disconnect and item move never duplicate or lose a card. Two fake players in a GameTest.
- Poster bake pixel test vs live draw, like `StyleBake`.
- Event JSON schema validator in the existing events loader self-test.

---

## Phase 7 (after 2.0, as 2.1): experimental Pocket format, NeoForge economy, trailer
1. `Format.POCKET` in the vendored twinleaf fork:
   - bench of 3 (`setup-reducer.ts:648`);
   - 3 point slots reusing prize counting (ex = 2, Mega = 3 already in `game-effect.ts:518-531`);
   - opening hand of 5 with a guaranteed Basic;
   - no deck-out loss (`game-phase-effect.ts:89`);
   - hand cap of 10, turn limit leading to a draw, Pocket confusion rule;
   - Energy Zone with a `attachZoneEnergy` bridge action.
   - UI: `DeckBuilderPanel` (20 cards / 2 copies / energy type picker), `PtcgDuelScreen` (point pips, zone widget, 3 bench slots), and a separate Pocket deck in `League`.
   - Cards: A1 + A1a + P-A only, using a TCGdex-driven generator modelled on `sets/generate-card-from-tcgdex.ts`, plus hand-written trainers and effects.
   - Meta decks from play.limitlesstcg.com.
   - Do **not** use deckgym-core (AGPL).
   - Effort: about 4–5 weeks (about 20–25 sessions). Later sets one at a time.
2. D9: soft CobbleDollars on NeoForge (internal wallet fallback), FTB Chunks/Teams awareness, a Jade plugin, and an Embeddium/Oculus smoke test.
3. Extra structures: TCG Gyms ×8 with badges, Scalper Hideout tied to GangWars, Flea Market, Sunken Cargo, Grading Outpost, Haunted Shop, Legendary Shrine. 2–7 days each.
4. Showcase trailer (item 16): after 2.0 ships, the owner shares the footage and I help with a shot list and script covering village shop theft and chase, Tower, posters, phone pages, Pocket packs and a Challenger duel.

---

## Summary table

| Phase | Release | Main content | Sessions | Depends on |
|---|---|---|---|---|
| 1 | 1.5.0 | FPS/tick fixes, explosion protection, compat floors, Cobblemon 1.8.4 / Curios | 3–4 | none |
| 2 | API 1.0 / 1.6.0 | All about 24k physical cards, 28 Pocket sets, real prices + daily opt-in, binder grouping | 7–9 | 1 |
| 3 | 1.7.0 | Every sealed product type, real product gating, Collector's Vault | 5–6 | 2 |
| 4 | 1.8.0 | ProAi, format enforcement, meta deck pools, Challenger, PvE challenges, play incentives | 9–12 | 2 |
| 5 | 1.9.0 | 40 village shops + guards/theft, TCG Tower, prefab shops, TrainerBattle | 14–18 | 3, 4 |
| 6 | 2.0.0 | Phone pages/icons, friend trade/share/gift, binder polish, posters, NPCs/events, Cobblemon hooks | 12–15 | 2 (5 for Officer) |
| 7 | 2.1+ | Pocket format, NeoForge economy soft-dep, extra structures, trailer | 25+ | 2, 4 |

**Total for 2.0 (Phases 1–6):** about 50–64 sessions.

**Not covered:**
- item 15, the mod's comments: not readable by me, so the owner should paste them; they can be slotted into whichever phase matches;
- item 19: being done separately.

## Global risks
- **Size.** A jar under 25 MB is achievable only if card art stays external. Image downloads go to about 6–6.5 GB total, so per-set lazy bundles are mandatory. The posters add no shipped art.
- **Registry.** About 30k items: measure early in Phase 2 and have a fallback ready.
- **Legal.**
  - Card and Pokémon art and names: © Nintendo/TPCi; status unchanged from today.
  - Never redistribute official Pokémon artwork or Cobblemon assets.
  - TCGplayer-derived prices: gray area, unchanged.
  - AGPL code (deckgym-core) must stay out.
- **Performance.** Every new feature (village shops, posters, more cards) adds render load, so Phase 1's draw-call gates and the LOD must stay in place as regression tests.