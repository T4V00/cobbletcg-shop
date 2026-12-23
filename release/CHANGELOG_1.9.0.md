# MasterBall Traders Co. 1.9.0: village card shops, guards and theft, the TCG Tower, TCG Gyms and prefab shops

## Local card shops near villages
- **40 hand-designed card shops** now generate next to villages: 8 building styles (kiosk, cottage, townhouse, market, barn, lighthouse, greenhouse, train car) in 5 biome themes (oak, sandstone, spruce, acacia, cherry).
- Many villages get a shop 36 to 64 blocks away. Shops never overlap villages or other structures (including other mods'), and Repurposed Structures villages count too.
- **Each shop has its own focus:** vintage, modern, pocket, kids, graded, warehouse or mixed.
- **The shop opens the first time you visit:** a shopkeeper, 2 or 3 guards and up to 6 displays with real stock:
  - booster boxes, Elite Trainer Boxes, tins and other sealed products;
  - singles at the counter (50 to 5,000 CD);
  - one chase card in the showcase (5,000 to 60,000 CD).
- Prices are 5% to 25% above market. Stock refreshes every 5 days.
- To keep FPS high, the shopkeeper and guards leave when nobody is nearby and come back when you return. The shop remembers everything.
- **Shops are protected:** you can't break blocks, blow them up, push them with pistons, or let mobs and Endermen grief them.

## Shop exclusives
- **Shop-stamped promos:** some cards carry the stamp of the shop that sold them.
- **Local Exclusive Pack** and the **Pokémon Center Elite Trainer Box**, sold only in village shops.
- **Loyalty card:** get a stamp for each village shop purchase of 1,000 CD or more; 10 stamps give a free pack.
- **40 cosmetics**, one per shop design (sleeves, playmats, binder covers and phone frames).
- **Advancements** for visiting 1, 10, 25 and all 40 shops.

## Theft and guards
- **You can try to steal** a card from a counter or showcase: sneak and right-click the slot, then confirm. The alarm always goes off.
- **Guards are tough:** they chase you a long way, one carries a crossbow, and more guards arrive if the alarm keeps ringing (up to 6).
- **If they catch you,** the card is voided and you pay a double fine. If you escape, you're **Wanted** for 7 days: guards everywhere attack you on sight, the shop you robbed bans you and other shops charge you more.
- A robbed shop may close for up to 3 days as a crime scene.
- **With Cobblemon,** you can challenge a hunting guard to a Pokémon battle. Win and that guard stands down.
- The Collector's theft and hunt from earlier versions work the same, and old saves load.
- New advancement: "Wanted!".

## The TCG Tower
- A rare **tower** (17 x 17, about 56 blocks high) generates far from villages.
- **Lobby, 5 floors and a vault.** On each floor a Tower Master offers a TCG duel (Hard up to Champion, one floor with a top meta deck) or, with Cobblemon, a Pokémon battle with teams of 3 to 6 at or above your party level.
- Clear a floor to unlock the lift to the next one. After a loss, wait 10 minutes to try again.
- **Floor rewards:** 2,000 / 4,000 / 7,000 / 12,000 / 20,000 CD plus a pack.
- **The vault prize:** a card worth 50,000 to 500,000 CD. It can't be broken or stolen, and you can only claim it after clearing every floor (by default each player can claim it once).
- The **Tower Map** (8,000 CD, phone Store and Wholesaler) leads you to the nearest tower.
- New playmat "Tower Conqueror" and tower advancements.

## TCG Gyms
- **15 TCG Gyms**, one per type, generate across the world (never on top of Cobbleverse gyms).
- Each gym has an arena with Play Tables, 2 or 3 trainers to beat first (one game each), and a **Gym Leader** inspired by a legendary competitive player (parody names, original looks).
- Leaders play famous tournament-winning decklists in Standard, Expanded, Unlimited or Retro, at Challenger level, best-of-3. After a loss, wait 10 minutes for a rematch.
- **Rewards per gym:** a badge for your **Badge Case**, an advancement, an exclusive sleeve, a signature promo card and 40,000 CD.
- **All 15 badges** unlock the **Champion of Champions** rematch (best-of-3 against rotating champion decks) with 250,000 CD, a unique playmat, phone frame and advancement.
- The **TCG Gym Map** (6,000 CD, phone Store and Wholesaler) points to the nearest gym you haven't beaten.
- New phone app **Gyms:** your badges and the gyms you've found. With Xaero's Minimap installed, found gyms are added as waypoints.

## Prefab shops
- Three **ready-made shop kits** (phone Store and Wholesaler): Stone (145,000 CD, 1 floor), Iron (380,000 CD, 2 floors with a play room) and Gold (690,000 CD, 2 floors and a front yard). Prices scale with the economy difficulty.
- Use the kit to preview the outline, then sneak-use within 10 seconds to confirm. The building comes with its fixtures, builds itself a little at a time without lag, and hands you its shop core when done (even if you were offline).
- The one-shop rule still applies. To relocate, break your current shop core and carry it: the shop moves into the new building.
- Mansions now build with the same lag-free builder.

## Duels
- **Your equipped sleeves and playmat now show in the duel screen,** and your opponent's sleeves too (AI opponents use the classic look).
- **AI house decks are always Standard-legal now.**

## Configuration
- New config files: `tcgshop-npcshops.json`, `tcgshop-theft.json`, `tcgshop-tower.json` and `tcgshop-gyms.json`. Village shop placement settings are in the world loot config. Prefab kit prices are in the economy config.
