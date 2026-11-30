# MasterBall Traders Co. 1.3.5

**Requires MasterBall Traders API 0.3.1 or newer.** The API did not change for this release, so 0.3.1 is still the one to install. Minecraft 1.21.1, Java 21. This build was released for Fabric only. Its features are on NeoForge from 1.4.0, which ships for both loaders.

Existing worlds and configs load as before. New config keys are added with their defaults on first start, and each file's `_help` block explains them. Use `/tcgshop reload` after editing. Every amount below is a default in CobbleDollars.

## Quick store cards into your Binder

- **Right-click with cards in hand.** A small screen shows the card and asks "Store N card(s) in your Binder?".
  - Yes (or Enter) files the whole held stack. No (or Esc) closes it. Nothing is sent to the server until you press Yes, and the server checks everything again.
  - It only asks when nothing else used the click: in the air, or on a block or NPC that does not use the card. Displays, NPCs and trades work as before.
  - With cards in both hands, only the main hand asks. The screen closes by itself if the cards in that hand change.
  - Cards go to your General Binder first, otherwise your Personal Binder.
  - If you have no Binder you are told so instead.
  - Client option `quickStoreCards` in `tcgshop.json` (default true) turns the prompt off.
- **Drag and drop in the inventory.** Drop cards from the cursor onto your own (or an unbound) General or Personal Binder in any slot and they are filed at once, with a page-turn sound.
  - Left click stores the whole cursor stack, right click stores one card.
  - If a Personal Binder is full, the cards that do not fit stay on the cursor.
  - Someone else's Binder just swaps as usual.
  - In the creative inventory screen itself the normal swap happens instead (that screen never tells the server about the click). Right-click storing works in creative.
- Raw cards, print variants, graded slabs, damaged and counterfeit cards are accepted. Stolen cards the collector is still hunting are refused.

## Cleaning Robot (50,000,000)

- A new robot sold by the Furniture Seller and the phone's Furniture app (shop category). The price is the same at both. The Wholesaler does not sell it. The model and textures are original.
- It works only inside a shop its placer owns or is a partner of. One robot per shop: a second one cannot be placed while one is loaded there, and if two still end up in the same shop, only the first one placed works (the other shows "spare").
- **Every 10 real minutes** it cleans everything dirty in the shop within 3 seconds, wherever it is in the zone: all droppings and graffiti, every floor-mess incident (puddles, dirt, droppings, mess), grime and bad smell. Smelly customers are freshened too. Floor messes it removes count as fixed.
- The timer uses the real clock, so `/tick`, lag and day speed do not change it. The next run is saved: after a restart it continues, and runs at once if it is already due.
- It lights up, plays sounds and shows sparks and bubbles while it works, and nearby managers get a message.
- **Manager Goggles** show its countdown above the robot ("Cleaning in 9:59") and in the goggles panel. Clicking the robot shows its status, the messes it has cleaned, or why it is idle (no shop, spare, dormant shop).
- Config in `tcgshop-clean.json`: `robotPrice` (50,000,000) and `robotIntervalSeconds` (600, from 30 to 86,400).

## Set completion reward: once per set, every set

- Each card set pays its completion reward once per player, and **every new set you complete pays**. The same set can never pay twice.
- Your cards are now counted across every General Binder you own (carried or not) and every Personal Binder bound to you that you carry. Before, only the one General Binder being opened or filed was counted.
- The check now also runs whenever a card is credited to your collection, when you file into a Personal Binder, use "Deposit all" or move Personal Binder cards to the General Binder, and when you join.
- Sealed Cases and Error Packs now mark cards as pulled before filing them, so the last card of a set counts right away.
- Lots won from the game's Grail auctions now count as cards obtained from the game.
- Existing saves: sets already rewarded stay rewarded. Sets that are complete but were never paid pay on your next check (at the latest when you join).
- Plain cards and print variants count. Graded or damaged slabs and counterfeits do not. Cards bought from other players or won as tournament prizes still do not count (anti-farm rule).
- Rewards: `setCompleteMoney` (500,000) and `setCompleteMasterBalls` (1) in `tcgshop-economy.json`.

## Shop sales history

- A new **History** tab in the phone's Shop app, for the owner and partners.
- Every sale is logged: register checkouts (with the customer's name and tip), hagglers closed by a cashier, deals the owner or a partner accepts, self-service buys by other players, and drone deliveries (with the delivery fee).
- Buys are logged too: cards the shop buys from seller customers, and stock bought from the Store or Wholesaler while you stand inside a shop you manage.
- Each line has the real time and in-game day, the item (with grade for slabs) and quantity, the price, the buyer or seller, who rang it up (cashier or night cashier by name, manager, owner or partner, self-service, drone) and how (register, deal, haggle, direct, delivery, seller, supplier).
- Filters: All / Sales / Buys and Today / 7 days / All time. Tiles with revenue, money spent, number of sales and buys, average and best sale change with the filter. Pages of 40 lines, newest first, with details on hover.
- The data is only sent while the tab is open (refresh every 10 s), so it adds no lag.
- Saved with the world. A dormant shop that is restored keeps its history. The history of shops that no longer exist is removed.
- Config: `salesHistoryMax` in `tcgshop-economy.json` (2,000 lines per shop, from 50 to 20,000; the oldest are dropped).
- Not logged: quick-sell, the Wandering Collector and other traders (they pay your wallet, not a shop), and vending machines (they have their own till).

## Pokemon Repeller (50,000,000)

- A new machine sold by the Furniture Seller and the phone's Furniture app (shop category). The price is the same at both. The Wholesaler does not sell it. The model and animated orb are original.
- It keeps **wild Cobblemon Pokemon** out of your shop and 16 blocks around it:
  - Wild Pokemon in the area are sent walking away, with purple sparks.
  - One still inside the shop after 8 seconds, or anywhere in the area after 30 seconds, is despawned with a puff (no drops or XP).
  - Wild Pokemon that spawn or load in the area are removed right away.
- It never touches owned or tamed Pokemon (player, NPC, pasture), sent-out or battling Pokemon, Pokemon being recalled, ridden or leashed ones, anything with a name tag or nickname, or the mod's own Pokemon (event Pokemon, mascots, ranch residents, the tutorial Meowth).
- Cobblemon is optional. Without it the machine still exists and says it has nothing to do.
- One per shop, placed inside a shop you own or are a partner of. Extra ones stay idle ("spare"). Clicking it shows its status and how many Pokemon it has shooed away and removed.
- It survives explosions and drops itself when mined.
- Config in `tcgshop-clean.json`: `repellerEnabled` (true), `repellerPrice` (50,000,000) and `repellerMargin` (16, from 0 to 64).

## Box and pack prices

- The sealed booster **boxes** of **Skyridge**, **Aquapolis** and **Base Set** now all cost exactly **12,671,937** (market price, no daily trend).
- Their single booster **packs** now all cost exactly box / 36 = **351,998** (no daily trend), so opening a box and selling its 36 packs never makes a profit.
- Everything priced from them follows: the Wholesaler and phone Market, customers, sealed cases, vending, delivery and the pack screens.
- The "most expensive packs" lock ranks these three sets by their new pack price.
- Config in `tcgshop-economy.json`: `sealedBoxPrices` (set id -> price) `sealedPackFromBox` (true = packs of a fixed-price box cost box / 36) and `sealedPackPriceAs` (set id -> set whose pack price it copies; empty by default). Existing files get the new values once on first start (`sealedPricesVersion`). After that, your edits are kept.

## NPC names

- New NPCs (customers, staff, visitors, traders, the mayor, park NPCs and so on) now get a full first and last name from 1,080 distinct names: 500 US English, 300 Latin American Spanish, 100 Chinese, 30 Indian, 50 Russian and 100 Japanese, half female and half male.
- Chinese names put the family name first ("Wang Li"), many Latin American names have two surnames, and Russian surnames use female forms for women. Well-known real people's names are blocked.
- An NPC's look still matches the sex of its name.
- NPCs from older saves keep their names.
- Config: `npcNameWeights` in `tcgshop.json` sets how often each pool is used (default: the pool sizes). `classic` (the old first-name lists) is 0 by default.

## Other changes

- **Grade Pliers last three times longer:** 24 uses instead of 8.
- **Shop size range:** from the Iron tier up, every shop can be set as small as a side of 32, whatever its tier (Iron 32-40, Gold 32-48 ... Netherite 32-100). Config: `minShopSide` in `tcgshop-lategame.json` (default 32; 0 = the old rule, the previous tier's side + 2).

## Technical

- Version 1.3.5. The dependency is still `masterball >= 0.3.1`. MasterBall Traders API is unchanged, with no source change since its 0.3.1 build.
- New lang keys in en_us and es_es for the quick store, the Cleaning Robot, the sales history and the Pokemon Repeller.
