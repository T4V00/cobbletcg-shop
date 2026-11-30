# MasterBall Traders Co. 1.2.0

**Requires MasterBall Traders API 0.3.1 or newer** (update both mods together; the new pack odds live in the API). Minecraft 1.21.1, Java 21. Fabric and NeoForge, same features on both.

Existing worlds and configs load as before. Changed defaults are migrated only when your config still holds the old default (for example `maxGuards` 3 -> 5).

## Customers and checkout

- **Better checkout.** Customers now pay from the floor, from up to about one block away from the register. They never path over the register, shop furniture or a counter top next to a register, so they no longer climb onto the register or walk along the counter.
- **Paid = gone.** After paying, a customer heads straight for the exit. The luxury-statue "one more item" roll is now decided when the customer picks the product, before checkout, so nobody wanders back for a second browse unless that roll already said so.
- If the door a customer came in through has been closed (redstone off), they leave through another open door. If every way out is shut, they despawn once nobody is watching.
- **"Do I own this card?"** Cards offered to you now carry a badge: green **Owned xN** (counting your General and Personal Binder, print variants, graded copies and your inventory) or red **Missing**. It shows in the haggling/deal window (sellers and traders), the Wandering Collector and Unique Collector screens, player trades, other players' shop displays, the sell grids, and mystery/box reveals ("New for your collection!" / "You already had N"). The counts come from the server and refresh when a screen opens.
- **Smelly customers get freshened.** Every 3 s, every smelly customer inside the shop is cleaned if the shop has a wall air freshener with charges left. A sweep that cleans someone uses 1 charge from the fullest can, and a sweep with nobody to clean costs nothing. Using the handheld deodorant spray inside the shop also leaves a cloud that does the same for 30 s, at no extra cost. Config: `customerDeodorizeInterval`, `freshenerCustomerCharge`, `sprayCloudSeconds` in `tcgshop-clean.json`.

## Staff and shop access

- **New staff: the Janitor.** Hire one from the phone (Shop app, Staff tab) for $25,000, with a wage of $3,000 a day. A janitor walks the shop and cleans droppings first, then graffiti, then mops away grime and bad smell. It keeps cleaning while the shop is closed, but not while the shop is dormant, and it can't be hurt.
  - Upgrades (Upgrades tab): **Speed** (a mess takes 3 s, 2.2 s, 1.6 s or 1.1 s, and the janitor walks faster) and **Range** (from the middle of the shop up to the whole zone and its eaves, with stronger mopping).
  - Per-shop cap by tier: 1 below Stone, 2 from Stone to Iron, 3 at Gold, 4 at Lapis and 5 from Diamond, never above `maxJanitors` (default 3, max 5; 0 turns janitors off).
- **Guards fight hostile mobs.** Guards now attack vanilla monsters and other mods' hostile mobs inside the shop or within their leash range, and they never leave the leash. They do not attack players, pets or owned mobs, Cobblemon Pokémon (or any Cobblemon entity), villagers or traders, named or leashed mobs, event actors, or the mod's own NPCs (thieves are still handled by the thief logic). Neutral mobs are only attacked once they turn hostile. Toggle: `guardsFightMobs`.
- **Shop partners.** The owner can add online players as partners from the phone (Shop app, new **Partners** tab), up to `maxPartners` (default 8, 0 = off).
  - Partners get the owner's permissions in that shop: open/close, the cash register, hiring and managing staff, upgrades, prices, building and protection, displays, the direct upgrade and answering staff raise requests. Customers also come while a partner is present.
  - **Owner-only:** adding or removing partners, abandoning the shop, and using or breaking the shop block (the core item). A dormant shop can only be restored or freed by its owner.
  - Partners are saved per shop, kept while the shop is dormant, listed in the phone and the shop status screen, and can leave a shop themselves.
- **Bigger staff caps.** A shop can now have up to **5 guards** and **5 cashiers**, each paid its own wage.
  - Guards: 3 below Gold, 4 at Gold and Lapis, 5 from Diamond.
  - Cashiers: 2 below Iron, 3 at Iron and Gold, 4 at Lapis, 5 from Diamond. Cashiers without a register of their own help at the nearest one.
  - Config: `maxGuards` (1-5, default 5; old configs still on 3 are moved to 5) and `maxCashiers` (1-5, default 5). The phone and status screen show x/cap.
- **Lucky mop.** When you clean a dropping with the mop, there is a 1% chance (`luckyMopChance`) that a booster pack from the cheapest sets (the starter-pack pool) pops out, with a sound and a chat message. Only droppings that appeared on their own (customers, Pokémon) roll. Janitors never roll it, and droppings from commands, debug or events don't count.

## Blocks

- **The 3-wide storefront shutter now works like an iron door.** Only redstone opens it (lever, button, pressure plate). A hand right-click does nothing, even for the owner or partners. No NPC or mob AI can open it, and pathfinding treats it as a wall while it is closed. An open shutter that lost its redstone signal while the server was off closes again by itself. It is now in the `minecraft:doors` tag, not `wooden_doors`, and still counts as a door for shop detection.
- **Four big storefront shutters: 3x4, 3x5, 5x5 and 5x6** (width x height). They follow the same rules as the triple door: redstone only, no NPC can open them, placed and broken as one block, and they count as one shop door.
  - Place them from the bottom center. Every cell must be free, the whole bottom row needs a solid floor, and nobody may stand there. If a door doesn't fit, the message gives that door's size.
  - They are sold by the Furniture Seller and the phone's Furniture app: Tall (3x4) $11,000, Grand (3x5) $13,000, Wide (5x5) $16,000, Warehouse (5x6) $19,000 (overridable in `itemPrices`).
  - Each size has its own accent colour on the kick plate and the icon: teal, blue, red, and yellow-black hazard stripes. All shutters now have side guide tracks, a roll housing with end brackets and a raised bottom bar. The art is original and generated.
- **Shutters animate.** Every shutter, the triple door too, rolls up into its housing and back down smoothly, in 0.7 s for the triple door and up to 1 s for the biggest. Rolling up, rolling down and the final clank have their own sounds, and bigger doors sound deeper. All nearby players see the same roll, including players who join while it moves. Collision and NPC paths follow the real open/closed state at once. The animation is only visual: observers next to a door fire once per open or close.
- **Noir collection: 20 elegant black display shelves.** They are made of black lacquer, brass and gold trim, smoked glass and warm LED strips: Floating Shelf, Turntable Plinth, Cubby Trio, Jewel Case, Corner Etagere, Pack Tower, Easel, Tall Vitrine, Box Tower, Counter Case, Tiered Stand, Card Gallery, Pyramid Stand, Column Pedestal, Box Cabinet, Double Vitrine, Slab Cabinet, Pack Wall, Island (double-sided) and the 4x3 Grand Gallery.
  - Each one is a real shop display (stocking, buying, theft) with its own slot layout and gives 2-7 decoration points.
  - They are sold by the Furniture Seller and the phone's Furniture app for $14,000 to $140,000 (overridable in `itemPrices`), and they are listed in the creative tab.
  - Models and textures are original and generated.
- **Luxury statue overhaul.** The 7 luxury statues are rebuilt much bigger and far more detailed. Each tier is clearly larger than the one before:
  - Bronze 1x1, 2 blocks tall · Silver 1x1, 3 tall · Gold 3x3, 3 tall · Emerald 3x3, 4 tall · Diamond 3x3, 5 tall · Netherite 5x5, 5 tall · MasterBall 5x5, 6 tall (base width x depth, height).
  - Same abstract, original designs as before, now with stepped bases, gilded edges, carved and inlaid panels, plaques and gems: a trophy, an obelisk, an orb with a bead meridian, a winged figure with a halo, a crown on a velvet cushion, an amethyst geode with soul braziers and floating rings, and a great orb with an orbit ring and flame obelisks.
  - Higher-resolution textures (64x64 metals and stone, 32x32 gems), animated glow and flame textures, faces that glow at full brightness even in the dark, and particles from Gold up (flames, sparks, portal motes). The item icon shows the whole statue.
  - Place a statue from the bottom center. The whole area must be free, and nobody may stand there; the tooltip and the refusal message give the statue's size. Every block of the statue has its own collision, and breaking any of them breaks the whole statue and drops it once.
  - Prices and gameplay bonuses are unchanged. Statue blocks can't be washed away by water or lava and are immune to withers and the Ender Dragon. The mansion's pre-build check also sees the bigger statues.
  - **Statues from older saves** keep their old size and their bonuses. Right-clicking one with an empty hand explains how to enlarge it. The owner of the place (the shop's owner or a partner, or the mansion's owner) can sneak + right-click it with an empty hand to rebuild it at full size once the area around it is free. Anywhere else, break it and place it again.
  - Models, textures and collision are original and generated. On Fabric the glowing faces need a renderer that supports the Fabric Renderer API (the default renderer and Sodium 0.6+ do); without one the statue simply doesn't glow.

## Phone and social

- **Pack-opening spectators.** When a player opens packs, nearby players (within 32 blocks) and their friends (anywhere) get a chat notice with a **[Watch]** button. It opens a live, read-only view of the same reveal, in sync: the packs being torn, each card, and the summary. Box-Opening Gloves openings show their best pulls.
  - Watching never gives or moves any card.
  - Anyone can refuse to be watched in the mod options ("Let others watch my openings").
  - Config: `spectate*` in the new `tcgshop-social.json` (range, friends anywhere, notice cooldown, max watchers).
- **Tournaments from the phone** (new Tournaments app; hosting needs phone tier 2 or better, joining needs no phone).
  - Host a **4- or 8-seat** single-elimination TCG tournament on **Easy, Medium or Hard**. The prize is either money ($1,000-$10,000,000) or a card from your General Binder worth at least $200. The prize is held in escrow as soon as you create the tournament.
  - **Entry fee per seat = prize value x rate x 4 / seats.** The rate is 25% on Easy, 18% on Medium and 10% on Hard, and the fee is kept between $100 and $5,000,000. For a $10,000 prize that means $2,500 / $1,800 / $1,000 for a 4-seat bracket and half that for 8 seats. Harder tournaments are cheaper to enter because the AI is tougher.
  - Players join from the app or the chat invite by paying the fee. Registration stays open for 3 minutes, or the host can start early. Empty seats are filled by AI duelists of that difficulty, and on Hard the AI in the final plays at champion level.
  - Matches are real TCG duels started with **Play**, at a free play table next to you if there is one. Not starting within 2 minutes counts as a walkover. Matches between two AI duelists are decided after a short pause.
  - **Payouts:** the winner gets the prize and the host gets 80% of the entry fees. The rest is the house cut. If an AI duelist wins, the prize goes back to the host, and the host's 80% share is refunded to the entrants instead.
  - **Refunds:** if the host cancels, the host leaves before the start, or the server restarts, every fee is refunded and the prize is returned. Payouts for offline players are kept until they log in.
  - The app shows the bracket, each match's state and the results. Config: `tournament*` in `tcgshop-social.json`.
- **Collector and trade screens overhaul** (Wandering Collector, Unique Collector and player-to-player trades):
  - Bigger card previews, and a right-click **zoom** that shows set, number, grade and value.
  - Both sides' totals ("You get" / "You give") and a **fair / good for you / good for them** meter. When the collector would refuse, the meter says "too little".
  - The collector's wants and stall at a glance: which of your cards he loves, how many cards he has, how many of them you're missing, and his best card.
  - Owned/missing badges on every card.
  - Quick add/remove, **Undo**, **Clear**, and **Auto-fill**, which picks the cheapest offer he accepts from your visible cards, using duplicates first.
  - A **confirmation summary** ("Review the trade") before accepting. A player trade warns you if the cards on the table changed before you confirm.
  - **Filters on every card picker:** search (name, set, rarity, print), set, rarity family or exact rarity, type (Pokémon / Trainer / Energy), print variant, price min/max, owned / missing, duplicates only, graded / ungraded and grade range. Sort by price (both ways), rarity, name, set or newest.
  - Each screen remembers its last filters.
  - The 1.1 phone-tier limits, Charisma talk options and the collector's fairness rule are unchanged.
- **Staff raise requests.** Cashiers, guards and janitors now and then ask for a raise through the phone's Messages app, with **Accept / Decline / Counter-offer** buttons. The owner and every partner get the request, and the first answer closes it for everyone.
  - **Size:** the request grows with seniority, shop tier, the shop's revenue and the role's upgrades. It is 3-12% per request, and all raises together are capped at +60% of the base wage.
  - **Timing:** about every 7 days per employee (skilled or senior staff ask a little more often, never under 3 days). You have 2 days to answer, and an ignored request counts as a decline.
  - **Accept:** the wage goes up for good and morale rises.
  - **Decline:** costs morale. Below 60 morale the employee works slower (down to 60% speed). From the 2nd decline in a row they may quit (15%, growing with each further decline).
  - **Counter-offer:** proposes half the raise. It succeeds with 35% plus up to 45% from your Charisma. If it is refused, it counts as a decline with half the morale loss.
  - Morale recovers every paid day, and the phone shows each employee's wage, raise and morale.
  - Config: `staffRaises` and `raise*` in `tcgshop-economy.json`.
- **Shop core resale fixed.** Breaking a shop, placing a different one and then trying to sell the old core used to fail silently. Abandoning the dormant shop left the link on the core item, and the phone quick sell and the Wholesaler then refused it forever.
  - Stale links are now removed by the server (on abandon, and when the shop is restored with another copy). An unlinked core sells like a plain one.
  - A core that is still the key of a dormant shop shows a clear message: shop tier, size and till, a **[Abandon it]** button with confirmation (the till is paid to you), and how to restore it instead. A partner holding the owner's key is told to give it back.
- **Direct shop upgrade.** Right-click your shop block (status window), use the phone's Shop app or click the chat button to see **"Upgrade to <next tier> for $X"**.
  - X = the next core's price minus 50% of your current core's price (`coreUpgradeCreditRate`). It is never negative, and crafted tiers like Paper give no credit.
  - It upgrades in place like upgrading with a core item: it keeps the till, stats, staff, reviews and partners, and the area grows with the same overlap check. No core item is needed.
  - Owner and partners can use it. You get clear reasons when it isn't possible (top tier, overlap, dormant shop, missing block, not enough money, price changed). Nothing is charged if the tier or price changed in the meantime.
  - Toggle: `directCoreUpgrade`.
- **Grade-Breaking Pliers and the Card Restorer.**
  - **Pliers:** $25,000 from the Wholesaler / Market, 8 uses. They crack the slab of a graded card **below Grade 5.0**; slabs at 5.0 or higher are refused. Hold the slab in your other hand and use the pliers, or right-click the slab with the pliers in your inventory.
  - **Partially damaged cards:** a cracked card loses its grade and certificate for good and becomes **[Damaged]**, showing the grade it had. It is worth 35% of the ungraded card (`damagedValueFactor`, always below a Grade 1 slab), and it doesn't count again for collection, set or stat credit.
  - **Card Restorer** (phone, CobbleGrade app, new **Restore** tab): the fee per card is $12,000 + 35% of the undamaged value, and it takes 48 in-game hours. The card comes back graded with a **new certificate**.
    - **50%** of restorations land at **Grade 5.1 or higher**, from a boosted table: about 95% of those are 5.6+ and 20% are 9.0+. Overall that is about 47.5% at 5.6+, versus about 35% for normal grading, and about 10% at 9.0+, versus about 5%.
    - The other 50% land between the cracked grade and 5.0 and are **never worse** than before.
    - Cards from 2017 or earlier keep their own harsher rules: a 15% chance of 5.1+, almost always 5.1-5.5. This stops "grade, crack, restore" from turning the high old-card multipliers into a money printer.
  - Config: `restore*` and `damagedValueFactor`.
- **Bigger pack hits (API 0.3.1).** Per opened pack, a **Special Illustration Rare is now 1%**, a **Hyper (gold) Rare is 1%** and a **god pack is 1%**. They were about 0.9%, 0.4% and 0.15%. Semi-god packs stay at 0.8%. Normal packs are now 98.2%.
  - The luck-slot weights are solved so those per-pack chances hold, counting normal, semi-god and god packs. Sets missing a rarity fall back to their plain Rares as before.
  - Pack and box prices are unchanged (they use the separate pricing table), so boxes now pay off a bit more often. See the box odds below.
- **Grading results re-centered.** On sets released after 2017, grades now land about 15% below 5.0, 50% at 5.0-5.5, 30% at 5.6-8.9 and 5% at 9.0+, with an average around 5.5-5.6. Grade 10 stays very rare (0.3% on a brand-new card, less with age). Sets from 2017 or earlier keep their own rules. The grade info texts (English and Spanish) describe the new odds.
- **Hostile mobs no longer attack the mod's NPCs.** Zombies, skeletons, raiders, endermen, piglins and other mods' hostile mobs no longer target or hurt any MasterBall Traders NPC: customers, staff, collectors, traders, Wholesaler, Furniture Seller, Mayor, Engineer, scalpers, duelists, beggar, event actors and so on.
  - The cause: every vanilla monster was given a "target the Scalpers" goal, and NPCs that hit a mob drew its revenge onto every NPC nearby.
  - The fix is a common mixin on `Mob#setTarget` (and the vanilla overrides in Enderman and Zombified Piglin), `LivingEntity#canAttack` and `LivingEntity#hurt`, so it also covers other mods' AI, on both loaders.
  - The mod's own fights (guards vs thieves and so on) and players' pets are unaffected. Toggle: `npcsIgnoredByMobs`.

## Box odds (selftest "box_odds", API 0.3.1)

Simulated with 2,000 booster boxes (36 packs each) for each of the 68 sets with sealed packs:

- **All sets:** the chance that a box is worth more than its price has a median of 0.5%, a 90th percentile of 19.5% and a maximum of 34.6% (set `ani30`). The average box value is 0.34x its price.
- **Content-priced modern sets** (15 sets): median 19.3%, 90th percentile 32.1%, maximum 34.6%. The average box value is 0.66x its price. In 1.1 the typical figure was about 5-10%.
- Vintage and collector sets, whose box price comes from the real market rather than from their contents, still almost never pay off (0%).
- Grading simulation on a 2024 card (selftest "grading_odds"): 15.0% below 5.0, 49.8% at 5.0-5.5, 30.2% at 5.6-8.9, 5.0% at 9.0+ (Grade 10 0.25%), mean 5.61.
- Card Restorer simulation (100,000 restorations): 50.1% at 5.1+, 47.5% at 5.6+ (normal grading 34.7%), 9.9% at 9.0+ (normal 4.9%), none below the cracked grade. Old card (Base Set, 1999): 15.1% at 5.1+ (normal 10.4%).

## New and changed config keys

- `tcgshop-economy.json`: `maxGuards` (5), `maxCashiers`, `maxJanitors`, `janitorHire`, `janitorWage`, `janitorUpgradeCostMult`, `guardsFightMobs`, `maxPartners`, `directCoreUpgrade`, `coreUpgradeCreditRate`, `npcsIgnoredByMobs`, `staffRaises`, `raise*`, `restore*`, `damagedValueFactor`, `staffCapsVersion` (migration marker).
- `tcgshop-clean.json`: `customerDeodorizeInterval`, `freshenerCustomerCharge`, `sprayCloudSeconds`, `luckyMopChance`.
- New `tcgshop-social.json`: `spectate*`, `tournament*`.
