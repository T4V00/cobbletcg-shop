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

## Everything else since 1.4 (recap)

### 1.5.0: performance and protection
- Phone and binder drawn in far fewer draw calls; shop displays simplify with distance (16 / 32 / 48 blocks).
- Card art loads gradually, so big shops no longer stutter.
- Explosions and pistons can no longer damage shop zones.

### 1.6.0: every card
- **221 sets and 26,292 cards**, from Base Set to Mega Evolution, plus all 28 TCG Pocket expansions as collectibles with real Pocket odds.
- Real market prices re-checked, with optional daily price updates (`onlinePrices`).
- Booster boxes only for sets that really had them.
- The binder groups sets by era, with a set search and card sizes.

### 1.7.0: every sealed product
- 16 kinds of real sealed products (Elite Trainer Boxes, bundles, tins, blisters, collections, Build & Battle boxes, theme decks and more): 603 products across 140 sets.
- The Collector's Vault and Pack Vault end-game prizes.

### 1.8.0: smarter duels
- A new **Pro AI** for Hard and Champion, and the new **Challenger** level.
- Five formats (Standard, Expanded, Unlimited, Gym Leader Challenge, Retro) with one saved deck each and AI decks from real tournament lists.
- The Challenger, 16 themed PvE challenges, daily and weekly quests, ranked seasons, the Duel Pass and visible cosmetics (sleeves, playmats, binder covers, phone frames).

### 1.9.0: the world
- **40 village card shops** with shopkeepers, guards, real stock, exclusives and a loyalty card, plus theft, Wanted status and guard battles.
- The **TCG Tower** (5 floors and a vault).
- **15 TCG Gyms** with badges, the Badge Case and the Champion of Champions.
- **Prefab shop kits** that build themselves without lag.

## Requirements
- Minecraft 1.21.1, Fabric or NeoForge.
- Cobblemon and CobbleDollars (required since 1.4.1), and MasterBall Traders API.
