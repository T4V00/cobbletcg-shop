# 1.2.0 update (requested 2026-11-28)

Builds on 1.1.0 (published; main branch). Same rules as 1.1: shared code in `common/`, loader hooks only through the
masterball-api platform layer, both loaders must build and pass every selftest, English code/docs, en_us + es_es lang via
`tools/gen_lang_13_<group>.py`, original generated art only, config default changes migrated.

## Group A: customers and checkout
1. **Checkout AI.** Customers pay from up to 1 block away from the register (never climb or stand on top of it, never
   stand on the counter), and leave the shop right after paying (no lingering, no second browse unless a deliberate
   "one more item" roll already decided it before checkout).
2. **"Do I own this card?"** Everywhere a card is offered to the player (customer sellers in the deal window, collectors'
   trade menu, scalpers, beggar, binder market, mystery/gift offers, trader screens), show clearly whether the player
   already owns it (owned / missing badge, and how many copies if owned), using the player's collection.
3. **Smell spray.** The wall air freshener (and the handheld deodorant spray's effect while active) cleans the bad smell
   of every customer inside the shop zone every 3 seconds, consuming uses sensibly.

## Group B: staff and shop access
1. **Cleaning NPC (janitor).** New hireable staff member: walks the shop, mops droppings, cleans graffiti and grime,
   lowers smell; wage like the other staff; a couple of upgrades (speed, range); max per shop by tier.
2. **Guards fight mobs.** Guards now attack hostile mobs (vanilla `Enemy`/monsters and other mods' hostile mobs) that
   enter or approach the shop zone, without leaving the leash; never attack players' pets, Cobblemon Pokémon, villagers
   or the mod's own NPCs except thieves.
3. **Partners.** The owner can add other players as shop partners (phone, shop app): partners have the same permissions
   as the owner in that shop (open/close, register, staff, upgrades, prices, building/protection, displays). Owner can
   remove partners. Saved per shop; works with dormant shops; partners appear in the shop UI.
4. **Bigger staff caps (added 2026-11-28).** Up to **5 guards** and up to **5 cashiers** per shop (was 3 guards; check
   the current cashier cap). Raise the config maximums, the phone hire UI (x/5), wages and save/load; old saves load as
   before. Tier gating may still limit how many are available at low tiers, but the top tiers must allow 5 of each.

5. **Lucky mop (added 2026-11-28).** When a player cleans a dropping with the mop, there is a 1% chance (configurable)
   that a low-tier booster pack pops out (one of the cheapest packs, like the starter/basic pool), with a small sound
   and message. Only player cleaning rolls (the janitor NPC never does), and it can't be farmed: droppings that the
   player placed or that were spawned by commands/debug don't roll.

## Group C: blocks
1. **Triple door like iron.** The 3-wide storefront shutter behaves like an iron door: opened/closed by redstone only
   (and by the owner/partners with a right-click is NOT allowed, like iron doors); NPCs can never open it.
3. **More big doors (added 2026-11-28).** New door blocks in sizes **3x4, 3x5, 5x5 and 5x6** (width x height), with
   the same iron-door behaviour (redstone only, NPCs can't open them) and the same look family as the triple door,
   placed and broken as one multiblock, counted as doors by shop detection, sold like the triple door, with lang
   en/es and original generated models.
   *Implemented:* `BigDoorBlock` (blocks `wide_door_3x4` / `_3x5` / `_5x5` / `_5x6`, $11,000 / $13,000 / $16,000 /
   $19,000 in the furniture catalog's shop category), placed from the bottom center (every cell free, solid floor under
   the whole bottom row, nobody standing there, no foreign shop; refusals give the door's own size). Art from
   `tools/gen_clean_assets.py doors`: one panel texture per size, side guide tracks, housing with end brackets, raised
   bottom bar and a per-size accent (3x4 teal, 3x5 blue, 5x5 red, 5x6 hazard stripes) on the doors and their icons.
4. **Door animations (added 2026-11-28).** The triple door and all the new big doors animate when opening and closing
   (smooth slide/roll-up or swing over ~0.5–1 s, rendered client-side with a block entity renderer or animated model),
   with an open/close sound. Collision and NPC pathing follow the logical open/closed state; the animation is visual
   only and stays in sync for all nearby players (including when they join while the door is moving).
   *Implemented:* a roll-up shutter. OPEN flips at once (collision, pathing); the main part's block entity keeps a
   synced clock (toggle tick, start position, target) and every cell shows the frame only while `moving=true`; the
   client's `ShopDoorRenderer` draws the panel rolling into the housing with ease-in/out, 0.7 s for the triple door up
   to 1 s for the 5x6 (a reversed roll starts where the panel is). Sounds `door.shutter_open` (roll up),
   `door.shutter_close` (roll down) and `door.shutter_stop` (clank at the end), deeper for bigger doors. The end of the
   roll is cosmetic (no block updates for neighbours: observers fire once per toggle), and bad clock data is reset.
2. **20 new elegant black shelves.** 20 new detailed display shelves/cases in an elegant black style (black lacquer,
   gold/brass trim, glass), varied shapes and sizes (wall shelves, corner units, tall glass cabinets, counters, tiered
   stands, card walls...). Each works as a real shop display like the existing ones, gives decoration points, is sold by
   the Furniture Seller / furniture app, with original generated models and textures.

5. **Statue overhaul (added 2026-11-28).** The 7 luxury statues (luxury/StatueBlock, StatuePartBlock, StatueTier,
   tools/gen_statue_assets.py) look ugly and small. Rebuild them to be MUCH bigger and far more detailed: each tier
   clearly larger than the previous (from about 2 blocks tall up to 5-6 blocks tall for the top tiers, wider bases
   too), multi-part JSON models with many elements (pedestal with steps and trim, the figure itself, details like
   engravings, gems, rings, wings, flames), higher-resolution original textures (32x32 or 64x64 per face where it
   helps, real shading, metallic/gem highlights), emissive glow or particles on high tiers, and a nicer item/inventory
   icon. Keep the same abstract, original designs per tier (trophy, obelisk, orb, winged figure, crown, crystals, great
   orb — no Pokémon art). Placement must check the larger footprint, break as one unit, keep existing placed statues
   working (old saves: migrate or keep the old footprint valid), and keep their gameplay bonuses.
   *Implemented:* footprints Bronze 1x1x2, Silver 1x1x3, Gold 3x3x3, Emerald 3x3x4, Diamond 3x3x5, Netherite 5x5x5,
   MasterBall 5x5x6 (stepped bases with gilded edges, carved/inlaid panels, plaques, gems; trophy, obelisk, orb with
   bead meridian, winged figure with halo, crown on a velvet cushion, amethyst geode with soul braziers and floating
   rings, great orb with orbit ring and flame obelisks). `tools/gen_statue_assets.py` designs each statue as cuboids,
   slices them into one model per block (pieces `statue_<tier>_piece`, cell + facing), voxelises the collision and
   writes `luxury/StatueShapes.java`; 64x64 metals/stone, 32x32 gems, animated glow/flame textures, emissive faces,
   particle emitters (flames, sparks, portal motes) from gold up, and a scaled whole-statue item model
   (`--preview DIR` renders them). Old saves load as `legacy=true` (old model and footprint, unchanged bonuses);
   a plain right-click with an empty hand says so, and the owner of the place (shop zone owner/partner or mansion
   owner) sneak + right-clicks it with an empty hand to rebuild it at full size once the area is free (anyone else:
   break and re-place). Statue blocks are solid for fluids and wither/dragon immune; the mansion pre-build check sees
   statue pieces too; structure pastes (mirrored or not) are repaired by the base. Emissive faces on Fabric go through
   masterball-api 0.3.1's new `ClientPlatform.emissiveFaces` (Fabric Renderer API; NeoForge also reads neoforge_data).

## Group D: phone and social
1. **Pack-opening spectators.** When a player opens packs, nearby players (or friends) can watch live: a notice with a
   "Watch" button opens a read-only view of the same reveal sequence in sync. Opt-out setting.
2. **Tournaments from the phone.** The phone can host a PTCG tournament with difficulty easy / medium / hard. The host
   chooses the prize (money amount or a card from their binder); the entry cost depends on the prize and difficulty.
   Players nearby/online can join by paying the entry fee; empty seats are filled by AI duelists of that difficulty.
   Single-elimination bracket played with the existing duel system (play tables, AI). The winner gets the prize. Clear
   UI for creating, joining, the bracket and results; safe refunds if cancelled.
3. **Collector menu and trades overhaul (added 2026-11-28).** Redesign the Wandering Collector / Unique Collector trade
   screens (TraderScreen, UniqueCollectorScreen, TradeScreen and the player-to-player trade screen) to be clearer and
   nicer: bigger card previews with zoom, both sides' totals and a clear "fair / good for you / good for them" meter,
   the collector's wants and haves at a glance, owned/missing badges (Group A adds the badge; reuse it), quick add/remove,
   undo, and a confirmation summary before accepting. **More filters** on every card picker in these screens: search by
   name, set, rarity, type, price range (min/max), owned/missing, duplicates only, graded/ungraded and grade range,
   print variant, plus sort (price, rarity, name, set, newest); filters remember their last state per screen.
   Keep the 1.1 phone-tier limits, charisma talk options and fairness rules intact.
4. **Staff raise requests (added 2026-11-28).** Employees (cashiers, guards, janitors) periodically ask the owner for a
   raise through the phone (Messages app notice with Accept / Decline / Counter-offer). The request size and frequency
   depend on how long they've worked, the shop's tier and revenue, and their upgrades (more skilled = asks more). Accept
   raises that employee's wage permanently; declining lowers their morale (slower work / small chance to quit after
   repeated declines); a counter-offer uses Charisma. Reasonable caps so it never becomes absurd, configurable
   (frequency, max raise %, quit chance), saved per employee, works for partners too (they can answer). Build on Group B's
   staff code (EmployeeEntity, JanitorEntity, SecurityLedger, wages in ShopLife).
5. **Shop core: resell bug + direct upgrade (added 2026-11-28).** Owner report: "removing a shop and placing another
   one bugs out and won't let you resell". Reproduce it in a selftest (break a shop core -> dormant shop + linked core
   item; place a different core / new shop; then try to resell the old core on the phone and to the Wholesaler) and fix
   the root cause so the player always has a clean path: an old core that is linked to a dormant shop can be resold
   after confirming that its dormant shop is abandoned (or is unlinked automatically when the shop is abandoned/replaced),
   with clear messages instead of a silent refusal. Also add **direct upgrade**: right-click your placed shop core (and a
   button in the phone shop app / status screen) shows "Upgrade to <next tier> for $X", where X is the price difference
   (next core price minus the resale credit of the current core, never negative, configurable). Paying upgrades the
   block in place (same as the existing in-place upgrade with a core item: keeps stats, staff, reviews, partners, zone
   grows to the new size with the same space checks), no core item needed. Respect the tier's requirements (e.g.
   wall/space checks, owned-shop limits) and show why it's not possible when it isn't. Owner and partners can use it.
6. **Grade-breaking pliers + card restorer (added 2026-11-28, VERY IMPORTANT to the owner).** Any graded card whose
   grade is below 5.0 can be "cracked" with a new item, **Grade-Breaking Pliers** (buyable, original texture/model, a
   few uses or consumed — pick a sensible design): it removes the slab/grade and the card becomes **"Partially
   damaged"** (a visible state on the card item/tooltip and in binders; worth less than an ungraded card). Partially
   damaged cards can be sent to a **Card Restorer** (new service: phone app entry and/or an NPC; expensive fee scaled to
   the card's value, takes some in-game time like grading): it returns the card restored and graded, with a **50% chance
   of a grade of 5.1 or higher, boosted versus the normal odds** (the other 50% follows a lower distribution, never below
   the original grade's band? decide sensibly and document it). Cards above 5.0 can't be cracked. Integrate with the
   existing grading code (grading/Grading.java, GradingService, GradeSendPanel, GradeRevealScreen, CertNumbers) so
   certificates/serials stay consistent and no duplication exploit exists (a cracked card loses its old cert).
   Selftests for the 50% rule (simulate many restorations) and for the <5 restriction.
7. **Pack hits to 1% (added 2026-11-28).** Raise the big hits in ALL packs: per opened pack, Special Illustration Rare
   = 1%, Hyper/gold Rare = 1%, and god packs = 1% (semi-god stays 0.8% unless it must change). This lives in the API:
   ../masterball-api common pack/PackContents.java PULL tables (the PRICING tables that drive prices stay unchanged).
   Recompute the luck-slot weights so the per-pack probabilities hit those targets (sets that lack a rarity fall back as
   today), update the API's own checks and tcgshop's pricing/BoxOddsSelfTest expectations, rebuild the API, and report
   the new box profit stats. API version becomes 0.3.1 (release step handles the bump).
8. **Grading results re-centered (added 2026-11-28).** Owner: after the 1.1 change (NEW_HIGH_FROM=56,
   NEW_HIGH_FACTOR=0.05 in grading/Grading.java) grading results on newer sets average below 5.0 — too harsh. New target
   for grading results on newer sets (old pre-2017 sets keep their own rules): about 15% below 5.0, about 50% from
   5.0 to 5.5, about 30% from 5.6 to 8.9, about 5% for 9.0 and above (Grade 10 stays very rare), average about 5.5.
   Retune the weights in Grading.java (and GradeModel if involved) to hit those numbers, verify with a simulation
   selftest (many grades, assert each band within ±3 points of the target and the mean in 5.3–5.7), and update the grade
   info texts (tools/gen_lang_gradeinfo.py, en + es) to describe the new odds. The Card Restorer (item 6) gives 5.1+
   with 50% chance; keep that consistent with this new baseline (it must still be a clear boost).
9. **Hostile mobs must not attack the mod's NPCs (added 2026-11-28, bug report).** Owner: "mobs attack all the mod's
   NPCs". Find why (e.g. the NPCs extend a villager-like class, or zombies/pillagers/raiders and other mods' mobs pick
   them as targets via NearestAttackableTargetGoal / hurtBy) and stop hostile mobs from targeting or damaging ANY tcgshop
   NPC (customers, staff, collectors, traders, Wholesaler, Furniture Seller, Mayor, Engineer, scalpers, duelists,
   beggar, event actors...). Prefer a single common mixin on Mob#setTarget (+ canAttack) that refuses tcgshop NPC
   targets, which also covers other mods' mobs; keep it in tcgshop.mixins.json (both loaders) and confirm on NeoForge.
   Selftest: spawn a zombie next to a customer and an employee and assert it never targets/damages them for N ticks.

