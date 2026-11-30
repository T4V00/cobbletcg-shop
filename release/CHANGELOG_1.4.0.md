# MasterBall Traders Co. 1.4.0

**Requires MasterBall Traders API 0.4.0 or newer.** The API changed for this release (texture memory, card art caching, the new pack visibility option, safer disconnect handling and the registry audit), so update both jars together. Minecraft 1.21.1, Java 21. Fabric and NeoForge, same features on both (NeoForge 21.1+): install the MasterBall Traders Co. and MasterBall Traders API files for your loader. This is the first NeoForge build since 1.2.0, so it also brings the 1.3.0 and 1.3.5 features to NeoForge.

This release is mostly about performance: the mod should use much less CPU and memory while doing exactly what it did before. It also brings a wide Customer's Hall with up to 4 halls per shop, a much better MasterBall Mansion and a fix for remote players crashing when they leave a server. Nothing was removed. Existing worlds and configs load as before; new config keys are added with their defaults on first start, and each file's `_help` block explains them.

## Fabric and NeoForge

- **1.4.0 is released on both loaders with the same features (NeoForge parity).** Fabric: MasterBall Traders Co. 1.4.0 + MasterBall Traders API 0.4.0. NeoForge: MasterBall Traders Co. (NeoForge) 1.4.0 + MasterBall Traders API (NeoForge) 0.4.0. Each loader has its own files; never mix them.

## Old ScalperTCG / CobbleTCG worlds (API 0.4.0)

- **The API no longer bundles the ScalperTCG/CobbleTCG world conversion.** API 0.4.0 (Fabric) does not convert `cobbletcg:` items, does not rescue placed ScalperTCG albums and pack boxes, and no longer declares that it breaks ScalperTCG. The NeoForge API never had this conversion, so nothing changes there.
- The conversion is now a separate, optional Fabric mod: **MasterBall Traders ScalperTCG Migration 1.0.0** (`masterball-traders-scalpertcg-migration-1.0.0.jar`), **distributed on GitHub only**. When installed it does exactly what the API did up to 0.3.x.
- **Players converting an old ScalperTCG world must install the migration mod from GitHub once:** back up the world, remove ScalperTCG, add the migration jar next to API 0.4.0, then load the world and visit the areas with old cards, albums and pack boxes. Afterwards it can be removed again (leaving it installed is harmless). While ScalperTCG is installed it does nothing.
- Worlds that never used ScalperTCG do not need it. Card ids that MasterBall Traders Co. itself saved with the old `cobbletcg:` namespace (Binder, collection, wishlists) are still read correctly without it.

## NeoForge

- Same features, network protocol, configs and save data as the Fabric build. A server and its players must use the same mod and API versions.
- Booster packs and cards hidden from recipe viewers (`showCardsInCreativeAndRecipeViewers` / `showPacksInCreativeAndRecipeViewers`) use the `c:hidden_from_recipe_viewers` tag, which JEI, EMI and REI honour on NeoForge. No recipe viewer is required.
- Player data stored through the API (card collection and the other per-player records) is now read from the other loader's save format when a player first joins after a world moved between Fabric and NeoForge. Moving worlds between loaders is still not officially supported; keep a backup.
- Known small differences, unchanged since 1.1.0: on NeoForge the death hook runs before an entity's drops are created, mod loot table additions also apply to built-in loot tables, and the overworld filter for spawns and features uses the `minecraft:is_overworld` biome tag.

**An honest note:** none of the performance work below was measured in game. Every change was built so that it gives the same result as the old code (and most areas have a new selftest step that compares the fast path with the old formula), but the actual frame-rate and tick-time gains have not been benchmarked. Please report anything that looks or behaves differently from 1.3.5.

## Performance

Grouped by area, biggest expected wins first.

### World rendering (shops, displays, statues, parks)

- **Fewer draw calls.** Shop furniture, card slabs, packs, glows and shrink wrap are now collected into shared batches and drawn together right after the vanilla block entities, instead of in many small batches. Opaque parts are always drawn before glows and wrap, so glows can no longer hide geometry drawn after them. If Sodium/Iris (or anything else) prevents this, rendering falls back to the 1.3.5 path automatically.
- **Off-screen culling.** Displays, park cores, giant and Hall of Fame statues, the robot label, the casino wheel and shop doors are skipped when they are outside the camera view. Their animations, park particles and door state still update. Create contraptions, ponder scenes and Iris shadow passes are never culled.
- **Text and label caches.** Grade numbers, slab labels (world and GUI), booster box names, and paper price tags are built once and reused, instead of being formatted and measured every frame. They refresh on resource reload, language change and font option changes.
- **Theme park renderer.** Animation data is parsed once per design, block quads are cached per block state (refreshed on F3+T), and per-frame allocations were removed.
- **Display lighting and contents.** Slot light is read with precomputed offsets, and slot animations only rescan a display's items when its contents actually change. Play-table boards are cached per table.

### Binders, phone and other screens

- **The card catalog is built once** instead of every time the General Binder, Personal Binder or phone opens. Search uses cached lowercase names.
- **General Binder:** no more hashing the whole collection every frame. Per-set counts, "Closest to completion" and the copies total are only recomputed when your collection changes.
- **Personal Binder styles:** static patterns and scenes are drawn once into a texture and copied each frame (animated styles still draw live), and touching rectangles are merged. Falls back to live drawing at non-whole GUI scales or when clipped.
- **Card grids** (binders, card pickers, grading panel) draw all card faces in one batch instead of one draw per card, keeping the same overlap order.
- **Phone apps:** the Prices list, Market, Wholesaler, Binder Market, Sales History and app icons only rebuild their lists when something they show changes. Generated duel backgrounds you are not using are freed when you leave the Backgrounds tab.
- Text shortening ("...") is memoised, and the trade screen no longer rebuilds its card list every half second.

### Server: shop AI and zone scans

- **Shop reputation, door and seat scans** now read chunk sections directly and skip empty sections or sections that cannot contain anything relevant. Per-block-state decoration facts are cached (cleared on `/tcgshop reload`). Results, ordering and tie-breaks are identical to before.
- **Registers and queues:** register lists and queue spots are cached briefly and cleared when a register is placed, broken or turned. Incomplete lists (unloaded chunks) fall back to the old search.
- **NPC crowd checks** (queue position, cashiers, guards, janitors) share one entity snapshot per zone per tick instead of each NPC querying the world.
- **Card pools** for customers, beggars, the black market, scalpers and the Wholesaler are built once from the registry, in the same order.
- **Display lists** per shop are cached and rebuilt only when a display is placed or removed, the zone changes or its chunks reload.

### Server: syncing and Binder access

- **Collection syncs send only what changed** (new delta packets), and nothing at all when nothing changed. Full syncs are still sent on join, when you switch binders and when needed.
- **Zone syncs are combined:** several server-wide zone updates in one tick are sent once at the end of that tick, and are flushed early before any shop window opens.
- **Binder slot access** looks up your binder and sorts it once per request instead of once per card. Trader wish lists value each card once.
- Sync packets no longer carry live binder maps.

### Card art and textures (API 0.4.0)

- **Card textures are freed on resource reload** and the texture cache now also has a memory budget (96 MB) on top of the 384-texture limit, so VRAM use no longer grows with large card images.
- **Original-art mode caches its painted faces on disk** (in `masterball/cache/original/`), painted in the background. The first time this takes about a minute of low-priority work and roughly 75-100 MB per language; old caches are cleaned up automatically.
- Texture paths, rarity lookups and image folder listings are memoised. Note: images added by hand to an image folder mid-session are picked up after F3+T.

### Prices, late-game systems, duels, HUD and NPCs

- **Prices:** number formatting no longer uses `NumberFormat`, and per-card price data is memoised until the price revision changes. Ranking, Grail auctions, the Card Museum and Master Sets reuse computed values; the ranking refresh is spread across players instead of everyone at once.
- **Empire:** an open system panel or the auction panel asks the server for just that system, not the whole empire.
- **Card duel engine:** after 5 idle minutes with no matches, the duel engine is unloaded to free memory, and reloads automatically on the next duel (the first duel after that may take a few seconds to start).
- **Faster startup:** bundled engine files are only re-extracted when their size changed.
- **HUD and NPCs:** Manager Goggles state and panel are built once per tick instead of every frame; NPC title lines, speech bubble padding and the casino wheel reuse cached values.

## Booster packs hidden from creative and recipe viewers

- Booster packs (every set's sealed and opened packs, and the premium pack) are now **hidden by default** from the creative inventory (tabs and search) and from REI, JEI and EMI.
- They still exist, open normally, and can be given with `/give`. Booster boxes and sealed cases stay visible.
- To show them again, set `showPacksInCreativeAndRecipeViewers` to `true` in `config/masterball-api.json` and restart (recipe viewers also pick it up after `/reload`). On a server, the server's file decides the recipe-viewer tag; the creative menu and the REI plugin use the client's file.

## Lighting: 40 new lamps

- A new **Lighting** category with 40 original light pieces, sold by the Furniture Seller, the phone's Furniture app and the Wholesaler's Furniture tab. They count as the mod's own decoration for shop reputation.
  - **10 large lamps** (22,000-65,000): crystal chandelier, brass candle, halo ring, art deco tiers, industrial cluster, grand paper lantern, grand dome, plus Master Ball, booster pack and Dragon-type designs. Their models reach up to 3 blocks wide.
  - **10 medium lamps** (7,000-15,000): glass globe, brass dome, neon ring, deco fan, cage, red paper lantern, plus Poke Ball, Great Ball, Fire-type and Water-type designs.
  - **10 small lamps** (2,800-6,500): crystal drop, brass bell, Edison bulb, Nordic cone, frosted cube, opal orb, plus Ultra Ball, Electric-type, Grass-type and Psychic-type designs.
  - **10 other pieces** (800-9,000): wall sconce, torchiere, banker's desk lamp, connecting LED strip, neon tube, track spotlight, glowing floor tile, shelf under-light, fairy lights and a card light box.
- Ceiling lamps hang from the block above, wall pieces need a solid wall and floor pieces need a block below; each breaks and drops itself if its support is removed. Tooltips show size, mount and theme.
- They are cheap to render: plain block models with no block entities, ticking or particles.
- New config `config/tcgshop-lighting.json`: `ceilingLampLight` (default 15, 1-15) and `otherLightMax` (default 15, 10-15). Light levels are fixed at startup, so changes need a restart.
- The lamp models have not been reviewed in game yet; some angled parts may get art tweaks in a later update.

## Customer's Hall: wide type and up to 4 per shop

- **New 11x10 "Customer's Hall (Wide)"** next to the 10x10 one: same height and style, but its base tile is the exact centre of the front row (5 tiles on each side), so it sits symmetrically in front of a door in a building with an odd-width front. Sold in the same places and for the same price as the 10x10 hall. Tooltips show the right size for each type. Existing 10x10 halls and their saves keep working unchanged.
- **A shop can now hold up to 4 halls**, in any mix of the two types. When the limit is reached, placing another says so and shows the maximum. Halls left outside the area (shop moved or shrunk) still don't count and can be replaced.
- Each working hall adds `hallArrivalBonus` to the arrival chance (4 halls = 4x the bonus). The shop size check keeps every hall inside the area. Right-clicking a hall shows the shop's hall count (e.g. "2/4"), and the Manager Goggles overlay shows halls N/max and today's hall arrivals.
- **Halls are now the only entrance.** If a shop has at least one working hall, every arriving customer appears on a free floor tile of a random working hall, then steps off toward the shop instead of standing on the tile. If every tile is taken or the shop is full, the customer waits and arrives later, never from outside. Shops without a hall work as before, and customers still leave through a door or past the edge of the area.
- `hallSpawnShare` now **defaults to 1.0** (halls only). Set it below 1 to bring back the old mix, where that share of customers appears on a hall and the rest walk in from outside.
- **Better art for both types** (original, generated): harlequin marble floor with a gold-studded black border, a red carpet runner from the door into the shop, a large MasterBall-style inlay in the centre, fluted pillars topped with real lanterns that give light level 15, and velvet rope barriers along the sides. When a customer arrives there are a few particles and a soft chime, at most once every 2 seconds per hall.
- New config keys in `config/tcgshop-lategame.json`: `hallMaxPerShop` (default 4, 1-16), `hallBonusMaxHalls` (default 4, 1-16: how many halls add the bonus) and `hallArrivalEffects` (default true). Each has a `_help` entry.

## MasterBall Mansion overhaul

- **New design** on the same 100x100 plot, built by the same pipeline:
  - Outside: pilasters, a plinth, a cornice, framed windows, two balconies, corner turrets with spires, lit dormers and chimneys.
  - Inside: a theme and full furniture for every room (fireplace living room, Pokémon Center, chef's kitchen with a cellar, collector's gallery, master suite, office, game room and more), with per-room floors and the new 1.4.0 lamps.
  - Garden: formal parterres, avenue hedges, benches, a garden shed, a gazebo, cherry and apricorn trees, and a shrine.
  - Lighting: a final pass hides a light in every spot that would still be dark, so mobs can't spawn anywhere inside the estate.
  - Missing mods: pieces that used to look wrong without CobbleFurnies now fall back to proper replacements (our poster as the TV, trapdoor cabinets, our own floor and desk lamps).
- **Chests:** 21 chests (9 of them double) and 29 barrels across bedrooms, cellar, office, collector's room and garden shed. Some come with a small welcome loot: a few packs and everyday items, no money. It is given only on the owner's first build and never refilled by a rebuild, so it can't be farmed. As before, a rebuild or demolish refuses to go ahead while a chest is not empty.
- **Statue fixes:**
  - The four missing `statue_*` furniture pieces, which showed up as decorated pots, are replaced by real luxury statues.
  - Statues are placed at full size with their whole footprint kept clear in every plan rotation. They are no longer placed as half-built legacy blocks, crammed together or dropped as items when a rebuild clears them.
- **A random legendary Pokémon** lives in each estate's garden shrine (needs Cobblemon). It is picked once per estate, saved, and never rerolled on restart. It follows the usual resident rules: it can't be caught or battled, takes no damage, never despawns and stays near its spot. The owner is told which legendary moved in.
  - New config keys in `config/tcgshop-luxury.json`: `mansionLegendary` (default true), `mansionLegendaryFromLabels` (default true: pick from Cobblemon's legendary/mythical labels), `mansionLegendaries` (fallback species list, empty = the built-in Gen 1-9 list), `mansionLegendaryLevel` (1-100) and `mansionChestLoot` (default true). Each has a `_help` entry.
- **Existing mansions:**
  - Old saves load fine and old residents keep working.
  - An estate built before 1.4.0 gets its legendary the next time it loads; it lives in the garden until the estate is rebuilt.
  - `/tcgshop mansion` shows your estate's design and legendary. `/tcgshop mansion rebuild` (then `confirm` within 30 seconds) rebuilds a finished estate with the new design for free, with the same safety checks as a new build.

## Fixes

- **Remote players leaving a server could crash.** On a remote client, the disconnect event runs on the network thread, and it was clearing state that binder screens use on the render thread.
  - Disconnect handlers are now forwarded to the render thread (API 0.4.0), and each one is isolated: one failing handler is logged and the rest still run.
  - The client collection state is reset on the render thread, and again when joining.
  - Sending the "cards seen" batch now works on a copy and survives send failures.
- **Registry audit (API 0.4.0).** The friend's crash report showed a different cause: a Fabric registry sync NPE on disconnect, caused by a synced registry with an empty raw-id slot. No registration in our mods does this. To find the mod responsible, the API now checks every game registry once on server start and once on the client after loading. The check is read-only and never changes a registry. It can be turned off with `registryAudit` in `config/masterball-api.json`.
  - A clean game logs a single INFO line: `Registry audit (server): all N registries consistent`.
  - An **ERROR** line `Registry audit (...): registry <name> ... has N problem(s)` means some mod registered something wrong in that registry. The problems it looks for: empty raw ids, the same value under several ids, the same key twice, a value with no key, or ids Fabric would leave out of the sync map.
  - Each ERROR line ends with the **namespaces involved**, which are the mod ids of the culprit. Detail lines follow it, then a summary saying a broken synced registry can crash clients that join and leave. If you see these lines, report them to the mod they name; send them to us only if the namespace is `tcgshop` or `masterball`.

## Notes

- The `masterball_api` selftest step now checks that the API alone converts no `cobbletcg:` ids; when the ScalperTCG Migration mod is installed it also runs the migration's own self-check (old ids, saved items, album rescue into a barrel).
- New selftest steps: `render_caches`, `gui_caches`, `server_caches`, `sync_caches`, `api_caches`, `price_caches`, `lighting`, `halls`, `disconnect_safety` and `registry_audit`; `mansion` was extended.
- A new client on an old server gets no answer to the new Empire single-system request, so an open system panel would stop refreshing until you return to the hub. Update client and server together.
