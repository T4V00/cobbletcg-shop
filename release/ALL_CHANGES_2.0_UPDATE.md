# MasterBall Traders Co. — every change in the 2.0 update (1.5.0 → 2.1.0)

Built 2026-12-17/18. Mod 2.1.0 needs MasterBall Traders API 1.1.0 or newer, Cobblemon 1.7.0+ and CobbleDollars. Selftests: 72/72 on Fabric and NeoForge.


## Also in 2.1.0 (added last)
- **NPCs pay attention:** right-click any of the mod's NPCs and it stops walking, turns to face you and keeps looking at you for 15 s (refreshed by each click; ends if you walk more than 6 blocks away). Busy NPCs (guards chasing, NPCs in a battle or duel, customers on their way to pay, cashiers serving) keep doing their job.
- **New players start with a General Binder** (registered to their name, no card limit, pack cards go straight into it) instead of the 25-pocket Personal Binder. Existing players are unaffected.
- **Fix:** the phone home screen could crash on load (icon settings initialization order).

---

# MasterBall Traders Co. 2.1.0: experimental Pocket format, Jade/WTHIT, FTB Chunks

## Pocket format (experimental)
You can now **play** the first Pocket sets, not just collect them. Pick the **Pocket** format in the Deck Builder or the
League.
- **Playable sets:** Genetic Apex (A1), Mythical Island (A1a) and the Promo-A cards (P-A): 489 prints, 383 different
  cards. Every other print of the same card (full arts, immersives, promo reprints) plays as that card. Every later
  Pocket set stays collectible only for now; more sets will follow one at a time.
- **Pocket rules:**
  - 20-card decks, up to 2 copies of a card, at least 1 Basic Pokémon, and no Energy cards.
  - **Energy Zone:** choose 1 to 3 Energy types for your deck. Each turn the zone gives you one Energy of those types
    to attach (you can see the next one coming). The player who goes first gets no Energy and can't attack on turn 1.
  - **Bench of 3**, and the first to **3 points** wins: a KO is worth 1 point, a Pokémon ex 2. If both players reach
    3 points at the same time, the game is a draw.
  - Opening hand of 5 with a Basic guaranteed (no mulligans); Supporters can be played on your first turn; no deck-out
    loss; your turn draw is skipped while you hold 10 cards.
  - Weakness is +20 damage, there is no Resistance, and Confusion makes the attack fail on tails (no self-damage).
  - After 30 turns the game ends in a draw.
- **Deck Builder:** a Pocket deck is saved separately from your paper decks; the card list shows only playable Pocket
  cards, with an Energy type picker.
- **Duel screen:** point pips instead of Prize cards, 3 bench slots, the Energy Zone (current and next Energy) for both
  players: click or drag the Energy onto your Pokémon. The hand counter shows n/10 and the turn counter n/30.
- **AI opponents** play Pocket with 20 meta decks based on public A1 and A1a tournament lists (archetype names only),
  each with its own Energy Zone. Hard and Champion (the highest level you can pick for a Pocket duel) use these decks;
  Easy and Normal build a one-type deck from the playable cards. In 400-game bot tests the Hard and Champion AIs won
  73 % and 72 % against the simple bot, so in Pocket they play at about the same strength.
- **Card effects:** every attack, ability and Trainer of the three sets is implemented: most from shared effect
  patterns, 54 by hand (fossils included: Helix Fossil, Dome Fossil and Old Amber go onto your Bench as 40-HP Pokémon).
- **Where you can play it:** casual AI duels and table duels. Pocket duels never change your Elo; ranked, tournaments,
  the Tower, gyms and challenges keep using paper formats. Both players need a deck of the same kind (Pocket vs Pocket).
- Pocket cards can't be used in paper formats, and paper cards can't be used in Pocket.
- It is **experimental**: a few card effects are simplified (see Known issues). Please report anything that plays
  wrong.

## Jade and WTHIT tooltips
If you have **Jade** or **WTHIT** installed, looking at the mod's blocks and NPCs now shows extra info:
- **Shop core:** whose shop it is, its tier, rating and whether it is open or closed.
- **Displays and cases:** how many slots are filled; the owner of a home display; the village card shop they belong to.
- **Mod NPCs:** their role (customer, guard, shopkeeper...), the shop they are in, and for village card shops whether the
  shop is closed (crime scene).
- Both mods are optional: nothing changes if you don't have them. Jade's config screen can turn each line off.

## FTB Chunks / FTB Teams awareness
- With **FTB Chunks** installed, the mod respects claim edit protection (team members and allies included): placing a
  shop core, choosing a prefab shop site or a mansion site that touches a chunk you may not edit is refused with a
  message.
- Without FTB Chunks nothing changes.

## Official card art
Every card, every booster pack and every sealed product can now show its **official picture**, if you want it.
- **Opt-in:** nothing is downloaded until you say yes. The first time you open the binder or the pack selection you are
  asked once: download official art for **all sets**, only **chosen sets**, or **not now / never**. Change it any time
  from the phone's new **Art** app or Mod options → **Official art…** (there is also a quick on/off toggle).
- **Coverage:** all 26,292 cards of the 221 sets (21,569 paper cards and all 4,723 Pocket cards), all 221 pack items and
  all 714 sealed products (booster boxes, ETBs, tins, blisters, collections, decks...) have a source.
  - 26,121 cards use the exact official print; 171 (mostly old trainer-kit cards) have no public image of that exact
    print and use the same card's art from another set.
  - 892 pack and product slots use their own product photo, 9 a photo of a related product of the same set, and 34 the
    official set logo placed on the generated pack or box.
- **How it works:** pictures are fetched on demand, one set at a time, from public card image sites (TCGdex,
  pokemontcg.io, TCGplayer, Limitless for Pocket, and similar). The mod does not include or re-host any official image.
  - Downloads run in the background and never freeze the game; they are rate-limited per site and send no player data.
  - Pictures are cached on your disk in `masterball/art` (2 GB cap by default, oldest sets removed first) and work
    offline afterwards. You can delete one set or everything from the Official art screen.
  - Until a picture arrives (or if you said no) you see the mod's own generated art, exactly as before.
  - Booster boxes, sealed products and packs show the photo on their front face in the world, in the shop and in menus;
    a set logo is drawn as a smaller sticker.
- Players who used the old 3 GB image bundle keep it: it is still read, and it counts as "yes, all sets".
- New selftest steps for pack makers: `official_art` (download engine, URL list, decoders); the `masterball_api` step now
  also checks that every card, pack and product has an art source.

## Rendering compatibility
- Sodium, Embeddium, Iris and Oculus: a risk review and a smoke-test checklist are in `RENDER_COMPAT_2.1.0.md`. The
  in-game pass with these mods has not been done yet for this build.

## Other
- Version 2.1.0 for Fabric and NeoForge (Minecraft 1.21.1).
- Cobblemon, CobbleDollars and MasterBall Traders API are still required; the API must now be **1.1.0 or newer** (the
  official art uses its new art classes).

## Known issues
- Rendering mods: see `RENDER_COMPAT_2.1.0.md` (results grid still to fill in).
- Pocket format (experimental):
  - Some Promo-A cards evolve from a card that is not in A1, A1a or P-A, so they can be put in a deck but never played
    yet: Cherrim, Floatzel, Pawmot, Lycanroc, Alolan Ninetales, Toucannon, Greedent, Houndoom, Weavile, Milotic,
    Staraptor and Alcremie.
  - Raichu (P-A): its damage reduction needs Arceus in play, which is not in these sets yet.
  - Card draw effects are not all capped at 10 cards in hand; only the turn draw is skipped at 10.
  - Cresselia ex and Darkrai ex react to the turn's Energy Zone attachment, not to every extra Energy a card effect
    attaches. Darkrai ex's 20 damage and Greninja's 20 damage ignore damage-prevention effects.
  - Aerodactyl (Primal Wingbeat) puts the Energy on the shuffled Pokémon into the discard pile instead of the deck.
  - Zoroark: its protection blocks attack damage and effects like Special Conditions, but not switching effects.
  - Blaine can only be played with Ninetales, Rapidash or Magmar in play; Koga, Lt. Surge and Budding Expeditioner are
    refused when they would do nothing.
  - Fossils count as Pokémon only while they are in play; Dome Fossil does not count as a "Basic Pokémon" for other
    cards' effects.
  - When an Ability can't be used (for example, once per turn already), nothing happens and no message is shown.
  - The 30-turn limit counts both players' turns.

## For pack makers
- New optional integrations: Jade (15.x), WTHIT (12.x), FTB Chunks (2101.x). None of them is required.
- New selftest steps: `pocket_format`, `pocket_cards`, `compat_extras`.

---


# MasterBall Traders Co. 2.0.0: the big one

2.0 is the end of the six-part roadmap that started with 1.5.0. This note covers this release's new content first, then a short recap of everything added since 1.4.

## A new phone home screen
- **Home screen pages:** apps sit on 4 x 4 pages (the first page keeps the widgets on top), with page dots. Swipe, use the mouse wheel or the arrow keys to change page.
- **Edit mode:** long-press an app or open Settings -> Home screen. Drag apps between pages and the dock, drop one app on another to make a **folder**, and find every app A-Z on the **App Library**, always the last page.
- **Custom icons:** pick a symbol, any item, or a Pokémon (drawn from your installed Cobblemon), plus a colour or gradient and a shape (rounded, circle or square).
- **More settings:** icon labels on or off, tap sounds, notification filters (for example, mute friend and social notices), a 12/24-hour clock and **Data saver** (static wallpaper, no live Pokémon icons).
- Your layout is saved on your computer. Your current app order is kept the first time you open 2.0, and new apps are added to your last page.

## Friends: trade, share, gift and Wonder Pick
- **Trade app:** trade 1 to 5 cards each with a friend from anywhere while you are both online, or with any player nearby. Cards can come from your inventory or your General Binder. The fairness meter shows if the deal is even. Graded cards can only be traded between friends.
- **Share:** send a card or a whole Personal Binder page to a friend's Messages. Share a card from its zoomed view in either binder. Your friend can zoom in, add the card to their wishlist or make you an offer.
- **Gifts:** send cards from your binder to a friend, even if they are offline (they get them when they join). Gifts have a daily limit.
- **Wonder Pick:** once a day, pick 1 of 5 face-down cards from a friend's recent pulls (their last 20). You get your own copy; your friend loses nothing.
- **Safe by design:** both sides are checked again at the moment of the swap, everything happens at once or not at all, there are daily limits, and every trade and gift is logged in your history.

## Binder polish
- **General Binder:** "duplicates only" filter, sort by recently obtained, and multi-select actions: **Send**, **Offer**, **Add to deck** and **Wishlist missing**.
- **Card zoom:** see which of your friends own a card, and its price history over the last 30 market days.
- **Personal Binder:** 4, 9 or 12 pockets per page, named pages, a page overview to jump anywhere, **Auto-fill** (puts a set in collector-number order, with the missing cards as wishlist pockets) and a **Share page** button.

## Posters
- **The poster is now fully customizable:** a booster pack (the old look), any Pokémon species drawn from your installed Cobblemon, or your own PNG image.
- **Sizes from 1 x 1 to 3 x 3** blocks on a wall, 5 shapes (rectangle, rounded, circle, card, banner), 6 frames (none, wood, gold, neon, Poké Ball, holo), 5 finishes (flat, canvas, cutout, banner, holo) and 20 original backgrounds.
- **Your own images:** put PNG files in `config/tcgshop/posters/pokemon/` or `config/tcgshop/posters/backgrounds/`. They stay on your computer and are never sent to other players.
- Pokémon without a model get a silhouette with a Pokédex plate.
- **Light on FPS:** portraits are drawn once and reused; the live 3D model is only shown within 8 blocks.
- Posters you already placed keep their pack look: they are converted automatically when their chunk loads, and you can edit them like any new poster.

## New visitors and events
- **Retired Pro:** once a week, sends you a deck recipe you can open straight in the Deck Builder.
- **Card Artist:** signs one of your cards for a fee (12% of its value, 500 to 75,000 CobbleDollars, up to 2 a day). Signed cards are worth up to 25% more (the extra value never exceeds the signing fee).
- **Kid with a binder:** offers fair trade-ups: a few of your commons and uncommons for one better card.
- **Officer:** arrives with village shop reinforcements, and when your own shop's heist alarm goes off.
- **Pelipper Courier** (with Cobblemon): a Pelipper flies in with your phone orders and Poké Delivery shipments (just for looks).
- **8 new events:** Prerelease Weekend, Mass Outbreak, Shiny Sighting, Ditto Impostor, Kecleon Shoplifter (beat it in a battle to get the stolen goods back), Smeargle Graffiti, Pikachu Fan Meetup and Regional Announcement.

## Cobblemon interactions
- **Caught it? Sell it for more:** cards of a species you have caught sell for 5% more.
- **Starter promo:** your starter (or your first catch) gives you a card of that Pokémon, once.
- **Party cry:** pull a card of a Pokémon in your party and it cries.
- **Shop helpers** (new phone app **Helpers**): assign a party Pokémon to your shop (up to 3 helpers, one per shop). Pickup finds a daily pack, Psychic types improve grading odds, Fighting and Dark types help catch thieves.
- **Card lures:** a holo (or better) card on display can attract a wild Pokémon of that species near your shop (up to 3 a day per shop; never a legendary, mythical or Ultra Beast, and at most level 50).
- **Pokémon Trader:** a new NPC that visits shops and trades cards for your Pokémon at a fair value (level, IVs, shiny, legendary), up to 3 trades a day.
- **Cobblemon 1.8 items:** with Cobblemon 1.8 or newer, blank TMs, Type Gems and Tera Shards appear as Wholesaler goods and as occasional Pokémon Trader bonus prizes.

## Smaller changes
- **Badge Case screen:** use the TCG Badge Case with no badges in your inventory to open it. It shows all 15 badge slots (stored, won but not in the case, or missing) and your Champion of Champions status.
- **Village shopkeepers** no longer show a Sell tab (they only sell; sell your cards to the Wholesaler or with the phone).
- New advancements for your first friend trade, gift and Wonder Pick, your first poster, signed cards, the Kecleon thief, and the Cobblemon features.

## New config files and entries
- `tcgshop-social.json` (new entries): `phoneTradesPerDay` (5), `phoneTradeMaxCards` (5), `phoneTradeNearbyRange` (12), `giftsPerDay` (3), `sharesPerDay` (30), `wonderPicksPerDay` (1), `wonderPickPool` (20), `remoteTradesEnabled` (true).
- `tcgshop-visitors.json`: the new visitors (visit chances, Card Artist fees and limits, the Kid's trades, officers, the Pelipper Courier).
- `tcgshop-cobblemon.json`: the caught-species bonus (`caughtSellBonus` 0.05), starter promo, party cry, helpers, lures (`lureChancePerHour` 0.25), the Pokémon Trader and the Cobblemon 1.8 items.
- `tcgshop-phone-client.json` (client): your home screen layout and the new phone settings.
- Old configs get the new entries added automatically.

---

---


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

---


# MasterBall Traders Co. 1.8.0: smarter duel AI, formats, Challenger and PvE challenges

## A much stronger duel AI
- **New Pro AI** for Hard and Champion. It plans each turn by simulating many possible lines and picks the best one.
  - **Hard** wins about 83% of games against the old AI.
  - **Champion** wins about 85%.
  - Each step is time-limited, so the game doesn't freeze.
- **New level, Challenger:** Champion strength plus a play style tuned to each archetype (Dragapult, Lost Box, Gardevoir, Festival Lead and more).
- Easy and Normal stay exactly as before.
- Play Tables and Wandering Duelists now choose their level based on distance from spawn and the world difficulty.

## Formats and regulations
- **Five formats:** Standard (regulation marks H/I/J, with reprints), Expanded (Black & White to today, with a ban list), Unlimited, Gym Leader Challenge (singleton, one type, no Rule Box) and Retro.
- **One saved deck per format.** The deck builder has a format picker and legality badges on every card.
- **Older decks are kept.** A deck from before 1.8 that isn't legal in Standard moves to Unlimited, and you get a notice.
- **AI deck pools for every format:** 18+ Standard, 12 Expanded, 6 GLC and 10 Retro decks, built from real tournament lists.

## The Challenger and PvE challenges
- **The Challenger:** a rare wandering duelist. Ten named challengers rotate weekly, each with a signature deck. Matches are best-of-3 at Challenger level and have an entry fee. Rewards: unique cosmetics, a ribbon advancement, challenge points and a League Battle Deck. Your win streak shows in the Ranking app.
- **16 themed challenges:**
  - 8 type gyms;
  - Elite Four + Champion;
  - Team Rocket Raid;
  - Fossil Week;
  - Mono-Type Cup;
  - Expanded Trial;
  - GLC Gauntlet;
  - Retro Rumble;
  - Type Trial.
- Challenges have their own League tab, with progress and rewards. A run that never started refunds its fee, even if you're offline.

## More reasons to duel
- **Daily and weekly duel quests:** win with a type, win at Hard, play matches, take Prize cards, and more.
- **First win of the day** gives a free pack.
- **Monthly ranked seasons:** rewards are based on your League rank and paid on your next login.
- **Duel Pass:** 30 tiers of free cosmetics, packs and CobbleDollars.
- **Dex bonus:** extra Pass XP for winning with cards of the Pokémon in your Cobblemon party.
- **Anti-abuse rules:** quick concedes, farming Easy bots and repeat matches against the same player don't count.

## Cosmetics you can see
- **Card sleeves, playmats, binder covers and phone frames.** Equip them in the new League **Style** tab.
- Sleeves and playmats show in duels, the binder cover on the collection binder, and the phone frame on the phone.

## Economy
- Challenger match rewards and penalties are new config entries. Old configs get sensible values added automatically.
- The Wandering Duelist's prize scales with its level.

---


# MasterBall Traders Co. 1.7.0: every sealed product

## 16 kinds of sealed products
- **New products:** Elite Trainer Boxes, booster bundles, half boxes, tins and mini tins, 1-pack and 3-pack blisters, checklane blisters, sleeved packs, collection boxes, premium collections, Special and Ultra Premium Collections, Build & Battle boxes and theme decks.
  - **Real products only:** each set sells only the products that really existed for it (603 products across 140 sets). There are no fake booster boxes for special sets.
  - **Opening:** open them in your hand or place them as blocks. The packs go through the normal pack opening, and promo products include a promo card.
  - **Looks:** 8 block models, coloured per set.
- **Collector's Vault:** an end-game prize with one booster box from every set, or the set's best product when it had no box. It costs the value of its contents × 0.95. **Pack Vault:** one pack of every set, Pocket included. Both are sold in the Empire's cases. A vault opens as far as your inventory allows, and the rest stays inside it for the next right-click.
- **Pokémon Center Elite Trainer Boxes** exist, but they are kept for the village card shops coming in a later update.

## Shops and economy
- Every sealed product has a price: the real market price when one exists, otherwise a price based on its packs.
- Shop displays (box shelves, pallets, counters, showcases) hold sealed products. Customers ask for them, and Poké Delivery ships them.
- The Wholesaler and the phone sell them, and the phone catalog has a new **Sealed** category.
- Pack locks also apply to sealed products of a locked set.
- The creative tab now shows a booster box of every set that had one, every kind of sealed product and both vaults.

## Safety
- Placed sealed products drop as an item when they're destroyed by water, lava, explosions, `/setblock` or machines (unless the shop protects them), so they can't be lost.
- Opening a product is never automatically profitable: products cost at least the price of their packs (plus the promo).

---


# MasterBall Traders Co. 1.6.0 + MasterBall Traders API 1.0.0: every card

## Every English card ever printed
- **221 sets and 26,292 cards** (was 68 sets and 11,767 cards):
  - every main set from Base Set (1999) to Mega Evolution, including e-Card, EX, Diamond & Pearl, Platinum, HeartGold SoulSilver, Call of Legends, Black & White, XY, Sun & Moon and the rest of Sword & Shield;
  - black star promos, McDonald's collections, POP series and trainer kits.
- **TCG Pocket returns as collectibles:** all 28 Pocket expansions (A1 to C2, plus the promo and special sets), 4,723 cards. Their packs follow the real Pocket odds: 5-card packs, the rare "+1" 6-card packs, Deluxe packs and the 0.05% Rare Pack. Pocket rarities (◊ to ♛) are new in the binder.
- **Your saves are safe:** every existing card, pack and binder entry keeps the same id.
- **Art:** new cards use the generated pixel art for now. Official art for the new sets will come as an optional download later.

## Real prices, re-checked
- Prices were refreshed on 2026-12-17 from TCGplayer (with Cardmarket as a fallback): 99.4% of physical cards now have a real market price. Pocket cards have no real market, so they get a price from their rarity.
- Prices of existing cards barely moved: 96% changed by less than 1.5×.
- **Optional daily prices:** set `onlinePrices: true` in the config, and the server downloads a fresh price file once a day. Datapack prices always win over it. If anything fails, the bundled prices are used.

## Only real products
- New booster boxes are only sold for sets that really had English 36-pack boxes. Special sets such as 151, Prismatic Evolutions, Crown Zenith, Hidden Fates or Dragon Vault, and promos and Pocket sets, no longer appear as boxes at the Wholesaler, on the phone, in customer deals or in cases.
- Boxes you already own still open normally.

## A binder for 26,000 cards
- Sets are grouped by era (WotC, EX, DP, …, Mega Evolution, Pocket) under collapsible headers.
- New set search box and small / medium / large cards.
- The binder window grows with your GUI scale.
- The creative menu has one card tab per era.

## Fixes
- The price table sent when you join is less than half its old size (438 KB for 26,200 cards).

---


# MasterBall Traders Co. 1.5.0: performance and protection

First step of the 2.0 roadmap. Nothing was removed and nothing should look different: the game simply draws less and works less.

## Faster
- **Phone and binder:** fills are now batched into a few draw calls instead of thousands per frame. The phone wallpaper's static layers are drawn once and reused. The clock, numbers, labels and the Displays app are cached instead of being rebuilt every frame.
- **Shop displays at a distance:**
  - beyond 16 blocks, no price tags, glows or sparkles;
  - beyond 32 blocks, cards are drawn as one flat card and the stacks behind them are hidden;
  - beyond 48 blocks, only boxes and packs are drawn.

  Up close, nothing changes.
- **Cards (API 0.4.2):**
  - The back of a card is no longer drawn when it can't be seen.
  - New card art loads at most 8 images per frame, so walking into a big shop no longer stutters.
- **Server:** the Pokémon repeller and the cleaning robot no longer copy their lists every tick.

## Protection
- Explosions (creepers, TNT, ghasts, wind charges…) no longer break blocks inside a shop zone.
- Pistons can no longer push or pull blocks into or out of a shop zone.

## Compatibility
- Cobblemon 1.7.0 or newer is now declared as the minimum (both loaders).
- NeoForge: binders in a **Curios** slot now count like the Accessories slot.

## For server admins
- `/tcgshop debug drawcalls` (client) shows draw calls per frame.
- `/tcgshop debug tickprof [ticks]` measures the mod's own server tick time.

---

