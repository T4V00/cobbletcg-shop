# MasterBall Traders Co. 1.3.0

**Requires MasterBall Traders API 0.3.1 or newer.** The API did not change for this release, so 0.3.1 is still the one to install. Minecraft 1.21.1, Java 21. This build was released for Fabric only. Its features are on NeoForge from 1.4.0, which ships for both loaders.

Existing worlds and configs load as before. Every new system saves its own versioned data. Changed defaults are only migrated when your file still holds the old default (for example the house duel rewards). Every amount below is a default in CobbleDollars and can be changed in the config files named in each section. Each file has a `_help` block that explains its keys. Use `/tcgshop reload` after editing.

## Fixes (also shipped in the 1.2.0 fixes build)

- **Lag in collector menus and card grids.** The Wandering and Unique Collector screens, the Trader, trades, the Binder Market and every card picker no longer redo all their work on every frame:
  - The Binder slot list, the filtered and sorted results, the per-card search text and the unit prices are cached until a filter, the Binder, the inventory or the prices change.
  - Only the rows you can see are drawn.
  - The "Owned" badges count your copies at most once per tick.
- **Janitors clean reliably.**
  - They go for the worst mess within their range first: big droppings, then small ones, then graffiti.
  - They find a floor spot the mop can reach from, so messes on counters, in low gaps or high on walls get cleaned too.
  - They open wooden doors. Two janitors never take the same mess.
  - When stuck, they pick a new spot. A mess they still cannot reach is skipped for a while.
  - They keep working while the shop is closed. When no mess is left, they mop away grime and bad smell.
- **Help texts match the code.** The grade info, staff wages and hire caps, security, janitor upgrades, quick-sell rates, Master Ball phone perks, shop upgrades, loan rates and several tooltips were rewritten in English and Spanish.
- **Decimal grades.** The owner's whole-grade tables are kept exactly (old table = sets from 2016 or earlier). A whole grade 1-9 now gets an even random decimal (7 becomes 7.0-7.9), and 10 stays 10.0. The Card Restorer rolls the same way and never goes below the cracked grade.

## Core changes

- **Restorer speeds.** The Restore tab of the CobbleGrade app lets you pick a speed:
  - Economy: 72 h, fee x0.7.
  - Standard: 48 h, fee x1.
  - Express: 12 h, fee x2.
  - Config: `restoreEconomyHours`, `restoreHours`, `restoreExpressHours` and `restoreSpeedFeeMult` in `tcgshop-economy.json`.
- **Choose your shop size (from Iron up).** The tier sets the largest side. The owner can pick any even side from 32 up to that maximum (Iron 32-40, Gold 32-48 ... Netherite 32-100).
  - Placing or upgrading a core picks the largest side that fits next to other shops, then opens the size selector. The phone's Shop app can change the size later.
  - Customers, capacity, staff caps and display limits still come from the tier. Decoration needs, cleanliness and every check on the shop's area use the real side.
  - Config: `chooseShopSize`, `sizeChoiceFromTier` and `minShopSide` (default 32; 0 = the previous tier's side + 2) in `tcgshop-lategame.json`.
- **Customer's Hall ($10,000,000).** A 10x10 hall that you buy from the Furniture Seller or the phone's Furniture app (Exclusives). The model is original.
  - It works when its whole floor is inside your shop. Only one hall per shop counts.
  - It gives +5% customer arrivals.
  - Arriving customers appear on free tiles of the hall's floor and walk in from there. When the shop is full they arrive from outside as usual. They still leave through a door.
  - Config: `hallEnabled`, `hallPrice`, `hallArrivalBonus`, `hallSpawnShare`.
- **Bigger TCG match rewards.** House duel wins now pay 100,000 on Easy, 200,000 on Normal, 400,000 on Hard and 800,000 on Champion. This applies to friendly and League wins, up to `houseDuelDailyWins` (10) a day. Files that still had the old 800 / 1,500 / 3,000 / 6,000 are moved to the new values.
  - League wins against another player also pay a house bonus of 100,000.
  - Anti-farming: at most 5 paid PvP wins a day, at most 1 a day against the same opponent, and the match must reach 6 turns and last 5 minutes.
- **Difficulty modes.** Set `"difficulty"` in `config/tcgshop.json` to `easy`, `normal` or `hard`. Normal changes nothing. The other modes multiply values from the other config files and never rewrite them.
  - **Easy:**
    - Income x1.25 (customer arrivals, house duel prizes, PvP house bonus).
    - The mod's fixed prices, staff, grading and restorer costs x0.80.
    - 25% chance that a graded or restored card is rolled twice, keeping the better grade.
    - Haggling patience and price tolerance x1.25. Thieves x0.75.
  - **Hard:**
    - Customer arrivals x0.85.
    - The same costs x1.25.
    - 25% chance of a second roll that keeps the worse grade.
    - Haggling patience and price tolerance x0.80. Thieves x1.30.
  - Card, pack and box market prices are never changed. Duel prizes are only raised, never lowered.

## The late game and the Empire app

The late game starts the first time your Ranking capital reaches **100,000,000**: wallet + registers + shop value + assets, minus what you owe on loans. It stays open even if your capital drops later. The whole server is told (`announceLateGame`).

The new phone app **Empire** shows your progress toward that capital, then lists every late-game system with its unlock price. You unlock a system once, from your wallet. The unlock prices are in `empireUnlockPrices` in `tcgshop-lategame.json`. Each system's money values are in its own file:

| File | Systems |
|---|---|
| `tcgshop-empire.json` | Franchises, Don Cobbledome buyout, vending machines, distribution contracts, prestige, noble titles, trillionaire milestones |
| `tcgshop-collectors.json` | Grail auctions, grading lab, restoration lab, card museum |
| `tcgshop-collecting.json` | Sealed cases, master sets, pop bounties, slab finishes, Wall of Fame, premium/error packs, bounty board, ultimate challenge |
| `tcgshop-peak.json` | Elite staff, marketing, pro security, luxury themes, VIP lounge, Hall of Fame, giant card statues, celebrations |
| `tcgshop-staff.json` | Academy, staff happiness, general manager, night shift, delivery drones, card expert, counterfeits |
| `tcgshop-compete.json` | Conventions, official leagues, sponsored PvP, Cobbledome arena, world championship, celebrities, rivalry, gang wars |
| `tcgshop-life.json` | Pokémon ranch, fast travel, VIP membership, investments, charity, high-roller room and lottery, mascots, Pokémon delivery, private island |
| `tcgshop-park.json` | Theme park |

What each system holds (its unlock price, then its contents) counts in your Ranking capital as described in its `_help`.

### Empire

- **Franchises (unlock 250M).** Up to 12 NPC-run branch shops with no structure.
  - Locations: village kiosk 150M, town street shop 750M, city mall store 4B, capital flagship 25B, global megastore 150B.
  - Each branch has a price policy (budget, fair or premium), a manager (trainee, veteran or star, each with a daily wage) and up to 10 levels.
  - Income goes to each branch's till once per in-game day, offline days included (up to a catch-up limit). You collect it in the app. Selling a branch refunds part of what you invested in it.
  - The Ranking shows how many branches you own.
- **Buy out Don Cobbledome (unlock 1B).** Six pieces, bought in order, each with a permanent bonus:
  - His corner shops (5B): franchise income.
  - The wholesale warehouse (40B): vending sales.
  - His distribution network (250B): contract income and extra contract slots.
  - The Cobbledome (1.5T): +5% arrivals in every shop you own.
  - His media empire (8T): all Empire income.
  - His title (40T): more Empire income, the "Don of the TCG" title, and the #1 Ranking spot for good.
- **Village vending machines (unlock 500M, 25M each, up to 8).**
  - Place them in a village, then load them with sealed packs and boxes. They sell while you are away (offline, in another dimension or far from the machine), and other players can buy from them.
  - Upgrades: capacity, security (fewer and smaller break-ins) and looks (more sales; the machine changes from steel to painted, neon, chrome-gold and holo).
  - You set the markup.
- **Distribution contracts (unlock 750M).** Each day the app offers contracts from the Ranking's NPC shops.
  - You pay a signing fee and get daily income for 30 days, as long as your display stock covers the contract.
  - A day the stock does not cover it pays nothing and counts as a strike. Too many strikes and the partner cancels.
  - 4 slots, plus more from the buyout.
- **Prestige (unlock 2B).** Sell your franchises and contracts for part of their invested value. In return you get a permanent +10% Empire income bonus per level and a prestige rank title, up to 10 levels.
  - Each level needs a bigger empire and a bigger fee (x4 per level).
  - Vending machines, buyout pieces, titles and milestones stay.
- **Noble titles (unlock 100M).** Baron 1B, Viscount 5B, Count 25B, Marquis 120B, Duke 600B, Archduke 3T, Emperor of the TCG 15T, bought in order.
  - The title you choose shows above your name, with your prestige rank and milestone badge.
- **Trillionaire milestones (1T, 10T, 100T).** The first time you reach each one you get a server announcement, fireworks, a trophy and a badge next to your name.
  - The free Empire panel shows your progress, can hide the badge and can replace a lost trophy.

### Cards and collecting

- **Grail auction house (unlock 500M).** Every week a server-wide catalogue of Grade 10 slabs and raw rare cards goes up.
  - NPC billionaires bid against you. Every lot ends with a live part where they raise the bid every few seconds.
  - Bids hold the money plus a buyer's premium. If you are outbid, it all comes back. A late player bid extends the end.
- **Your own grading company (unlock 1B).** Your lab grades cards from your inventory instantly, with the same odds as CobbleGrade, for a fee that drops with the lab level.
  - You choose the lab's brand name and colour, which are printed on your slabs.
  - NPCs also send cards to your lab, depending on its renown, and the earnings go to its till after upkeep.
- **Restoration lab (unlock 600M).** You own the restorer: Card Restorer fees and times drop with each level, and each level adds a chance to roll a second time and keep the better grade. NPC restoration jobs fill the lab's till.
- **Card museum (unlock 750M).** Buy up to six wings and exhibit complete sets, with a curation fee.
  - Your cards are not taken, but an exhibit earns only while the set stays complete in what you own.
  - Visitors pay the entry ticket you choose.
  - The museum's renown adds reputation to every shop you own.
- **Sealed cases (unlock 300M).** Cases of 6 or 12 booster boxes of a set, plus 1 or 3 extra god packs, priced from today's box price.
  - Opening one is a staged show: one box every 2.5 s, with its best pull shown to the players around you.
  - Spectators can follow with `/tcgshop watch`.
  - Progress is saved after every box, so a logout, restart or crash never loses the rest.
  - You need a General Binder.
- **Master sets (unlock 400M).** Own every print variant of every card of a set, graded copies included.
  - Reward: 50M + 50% of the master set's value, once per set.
  - Claiming seals one copy of each print. Sealed copies keep their value but never count again.
- **Pop bounties (unlock 500M).** Hire a scout (rookie, pro or legend) to find a slab of a given card at a given grade or better, within a few days.
  - You pay the slab's value plus a commission.
  - If the scout fails, the value part comes back and the commission is kept.
- **Premium slab finishes (unlock 2B).** Gold-plated (x1.35 value, from 8.0), holographic (x1.8, from 9.0) and black diamond (x3, 10 only). Each has a large fee.
- **Wall of Fame (unlock 1B, 250M per frame).** A wall frame that holds three slabs and accepts only Grade 10 slabs. Each slab adds 3 reputation to the shop it hangs in, up to 24.
- **Premium packs and error cards (unlock 800M).** Premium packs, at 150x the pack price (5M minimum), open like normal packs of their set. Each card has a 1.2% chance to be an error card.
  - Eight misprint types: miscut, ink smear, missing holo, off-center, double print, wrong back, upside-down back and blank back.
  - Each type raises the value by its own multiplier, which is stored on the card.
- **Bounty board (unlock 250M, 25M per board).** Post bounties for cards on a placeable board. Any player can deliver a matching card at any board, and NPC hunters may fill them too.
  - The reward is held from your wallet until the card is delivered.
  - If nobody delivers it within 14 days, the reward comes back to you (the posting fee does not).
- **Ultimate collection challenge (unlock 100M).** Own a Grade 10 slab of every set's top card. Reward: 100B and a unique, numbered Ultimate Collector's Crown.

### Shop at its peak

- **Elite staff (unlock 2B).** Each one is hired per shop, works next to a normal employee of the same role, and is paid in advance:
  - Master cashier: rings customers up twice as fast and gets more tips.
  - Ex-cop guard: fewer thieves, notices every theft, and grabbed thieves never slip free.
  - Chef janitor: cleans faster, walks faster and mops harder.
- **Marketing campaigns (unlock 500M).** Billboards (12 h), radio (24 h) and TV (48 h).
  - Each campaign brings an instant wave of customers, higher arrivals (x1.5 / x2.2 / x3) and more whales.
  - The price grows with the shop tier.
- **Pro security (unlock 1.5B).**
  - Three camera levels: fewer thieves and a better chance to spot them.
  - Laser grid: every theft trips the alarm.
  - Armoured vault: armed robbers and heist crews take much less.
  - Theft insurance: pays 80% of what escaped thieves take into a claims till.
- **Luxury themes and cosmetics (unlock 750M).**
  - Four shop themes that add decoration points: Gold Rush, Royal Velvet, Neon Nights and Crystal Palace.
  - Cosmetic bundles: gold and marble floors, velvet carpet, an animated neon sign, velvet ropes, a VIP entrance and a gold plating kit for registers.
- **VIP lounge (unlock 3B).** Build it per shop, pay its upkeep and place a VIP sofa. Whales then come more often, look at more items, accept higher prices and tip more.
- **Hall of Fame statue (unlock 10B).** A statue of yourself, with your skin, that stands in town (outside every shop zone). While it stands, every shop you own gets +8 reputation.
- **Giant card statues (unlock 5B).** A pedestal that shows a graded slab at giant size. It adds reputation by grade (up to 12 per shop) and decoration points, and the mounted slab still counts in your capital.
- **Celebrations (unlock 250M).** Buy charges of firework shows (Sparkle, Grand, Legendary gala). Launch one yourself, or let it fire on its own when you open a god pack or reach a milestone. A show inside your shop also brings a temporary rise in arrivals.

### Staff

- **Staff academy (unlock 1B).** Courses take an employee to levels 1-5, for +8% work speed per level. A card expert gains detection and sight instead.
  - A course takes 1-7 days, and the employee keeps working meanwhile.
  - Levels are lost if the employee leaves.
- **Staff happiness (unlock 750M).**
  - Break room: faster work, more morale, and smaller, later raise requests.
  - Three uniform sets with growing bonuses.
  - Cash bonuses for the whole staff: morale and a few days of faster work.
- **General manager (unlock 5B, 10B hire).** While you and your partners are away and the shop is open and loaded, the manager:
  - Keeps customers coming.
  - Works the register.
  - Restocks the displays from the shop's chests every 20 s.
  - Reprices the displays to the markup policy you pick.
- **Night shift (unlock 1B, 750M licence).** From dusk to dawn the shop stays open with its cashiers, more customers and night owls who browse more and tip more. Each night costs staff wages plus lighting by floor area, paid from the till.
- **Delivery drones (unlock 2.5B).** A drone hub and up to 8 drones take phone orders from customers who live up to 1,024 blocks away. You get the display price plus a delivery fee. Range and speed can be upgraded.
- **Card expert and counterfeit cards (unlock 1.2B).**
  - New behaviour: some sellers bring fakes. By default this happens only at shops of late-game owners, to 20% of sellers of cards worth 25,000 or more.
  - Nothing in the deal shows a fake. Once bought, it is marked Counterfeit, is worth 1 CobbleDollar and cannot be graded.
  - The card expert is a new employee who patrols like a guard. A counterfeit seller it sees is caught with a 55% chance, plus 8% per academy level, and thrown out before you can buy.

### Events and competition

- **TCG conventions (unlock 2B).** Host a Local expo, Regional convention or World TCG Expo in one of your shops.
  - They bring dozens of visitors, stands to rent and a 3-round tournament against the AI.
  - Revenue depends on reputation, cleanliness and the hype your tournament wins add.
- **Official leagues (unlock 1B).** Five weekly divisions, from Regional (100M entry) to Legends (1T), each with a League rating requirement.
  - League wins score points. House wins count up to a cap; PvP wins score more.
  - Prizes, shop reputation and a medal for 1st place.
- **Sponsored PvP (unlock 500M).**
  - Stake money on your next PvP match. Matched stakes go to the winner, minus a 5% house cut.
  - Or fund prize pools paid to League PvP winners, which also give your shops reputation.
- **Cobbledome arena (unlock 3B).** Needs the Cobbledome buyout piece. Host a pro showdown, an exhibition match or a grand gala for a paying audience.
  - Upgrades: seats, a giant screen and VIP boxes.
  - Your own match result changes the revenue.
- **World championship (unlock 10B).** Once a year (120 phone days) there is a 5-round tournament, with a 250B entry and a 1400 rating requirement.
  - Prizes grow with each round won.
  - Winning every round makes you world champion: a trophy, a server announcement and reputation in every shop.
- **Celebrity visits (unlock 750M).** Six original celebrities, from Pip the Pack Streamer to Mr. Mint. Each visit lasts 24 in-game hours and brings fans, more arrivals, whales and reputation.
- **Rivalry with Don Cobbledome (unlock 250M).** Once you reach the late game he sabotages you: price wars, buying your stock, poaching staff and smear campaigns.
  - The war room sells defences (legal team, security contract, loyalty contracts) and counterattacks (ad blitz, steal his customers, expose him).
  - The rivalry ends once you buy his title.
- **Gang wars (unlock 1B).** A thieves' gang grows when thieves escape and changes how many thieves come to your shops.
  - Hire a security company (patrol, task force or black ops) whose raids weaken the gang and recover stolen value.
  - Dismantling the gang pays a 10B bounty.

### Lifestyle and Cobblemon

- **Pokémon ranch (unlock 500M).** Six habitats at your finished MasterBall Mansion: Meadow, Forest, Lake, Cave, Volcano and Sky garden.
  - Pokémon residents move in. They bring paying visitors and small items, and add customer arrivals to every shop you own.
  - With Cobblemon installed, the residents appear on the lawn. They cannot be caught, hurt or battled.
- **Fast travel (unlock 150M).** Paid trips to your shops. The shuttle bus can be upgraded to a helicopter, then a private jet (cheaper, faster). A placeable Shuttle stop sets a shop's arrival point.
- **VIP membership (unlock 100M).** Silver, Gold and Black tiers, each paid by 30-day period, with optional auto-renew. Perks:
  - Cashback at the Furniture Seller and on grading fees.
  - Better quick-sell rates.
  - Fast-travel discounts.
  - Free lottery tickets.
- **Investments (unlock 300M).** Eight fictional card companies whose share prices follow the in-game market of one card set, with dividends.
  - Weekly crashes, scandals and booms are a real risk.
- **Charity foundations (unlock 200M).** Donations earn five philanthropy ranks, each with a title, an aura cosmetic and reputation. Donating 5B to one foundation makes you its patron.
- **High-roller room and lottery (unlock 1B).**
  - Baccarat (real punto banco rules) and Sic Bo at a placeable High-roller table.
  - A weekly lottery with a growing jackpot.
- **Shop mascots (unlock 400M).** Eight Pokémon mascots (Meowth, Pikachu, Alakazam, Growlithe, Kecleon, Psyduck, Sableye, Gholdengo). Each one draws certain customer types to its shop. They need daily care and appear near the core with Cobblemon installed.
- **Pokémon delivery service (unlock 750M).** Hire couriers (Pidgeot courier, Dragonite express, Latios jet).
  - Couriers on franchise routes earn a daily bonus.
  - Sealed products you ship to a franchise are sold there at a markup.
- **Private island (unlock 5B, 25B to build).** The island is built around you on the ocean.
  - A shop whose core stands on it gets only whales, who pay more.
  - Upgrades: a yacht marina, a helipad (free fast travel to the island) and a five-star resort.

## Theme park (fully optional)

Without the **park licence (100,000,000, Empire app)** you get no park content at all. Park items are not sold and cannot be placed, the Park app only shows the licence offer, no tourists spawn and nothing costs money. The licence is per player; shop partners do not inherit it.

With the licence:

- **The park zone.** Create a square zone from the Park app, centred on you, away from shops and other parks. It is 64 blocks across and can grow to 256.
- **21 structures.** Each is original and generated by the mod's scripts. You buy it in the Park app and place its ticket booth, and the whole structure builds on free ground inside your park.
  - The structures: entrance gate, card slide, pack-opening roller coaster, booster Ferris wheel, holo-foil carousel, god-pack drop tower, grading-house haunted ride, holo river log flume, holo arcade hall, food stand, souvenir shop, grand food court, gift emporium, grand hotel, holo card fountain, champion's trophy statue, topiary garden, and four themed-zone landmarks: Thrill Peaks spire, Grader's Hollow gate, Splash Lagoon lighthouse and Collector's Row clock tower.
  - Prices range from 25M (food stand) to 60B (grand hotel).
  - Breaking the booth takes the structure down and gives the item back with its upgrades and condition. Nobody can break the rest of a built structure in survival.
  - Park paths and two-block lamps are sold in bundles.
- **Tourists, a new NPC type.** They arrive at the gate, queue for and ride the attractions, buy food and souvenirs, then leave. They are the visible part of the simulated visitors. Ride operators, mechanics and costumed mascots also walk the park.
- **The simulation, every 10 s, also while you are offline at half rate:**
  - Visitors come by park rating (0-5 stars), entry price, night lighting and the draw of your structures. Each one pays the entry ticket, ride tickets and stand prices.
  - Rides wear down and break. Mechanics repair them, or you pay to repair or service them at once.
  - Every structure has daily upkeep, and every ride needs a paid operator.
  - When the till runs dry the park closes until you deposit money.
- **Upgrades.**
  - Per ride: capacity, theming, maintenance and lights.
  - Three levels for each themed zone, once its landmark stands.
  - Park-wide: marketing, monorail, fast pass, night shows, resort wing and mega-park status.
- **Events.**
  - Five festivals you can start, from Holo Night Festival to Grand Champion Parade.
  - Random events: rain, heatwave, a viral post, and safety inspections that fine a badly kept park.
- **The Park app.** Rating, visitors, income and costs, prices, staff, upgrades, events and a daily summary. The park counts in your Ranking capital.

## Technical

- Version 1.3.0. The dependency is still `masterball >= 0.3.1`. MasterBall Traders API is unchanged, with no source change since its 0.3.1 build.
- All new art (block and item models, textures, NPC skins, hall and park structures) is original and generated by the project's Python scripts in `tools/`.
- All new player texts are in English and Latin American Spanish.
