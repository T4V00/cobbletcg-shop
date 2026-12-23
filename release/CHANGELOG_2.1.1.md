# MasterBall Traders Co. 2.1.1: Basic Card Stand, Basic Phone, real-world prices, Closing Bell

## At a glance
- New **Basic Card Stand** and **Basic Phone** (both craftable); the TCG Phone recipe was removed.
- Optional **real-world prices** (USD) in tooltips.
- **Village shop theft fixed:** steal any displayed item, with anything in your hand.
- **Lottery** messages now reach only the players in the draw.
- New **Getting Started** book for new players (`/tcgshop guide`).
- The phone's **Furniture** app now needs the top phone tier.
- New **Closing Bell** to send a customer or visitor away.
- Many **binder and phone layout fixes** for small screens and Spanish.

## Basic Card Stand (new, craftable)
The simplest display in the mod, for opening your first shop.
- Holds **2 cards** upright on a small oak stand, in a single block.
- Works like every other display: place it in your shop, put cards on it, set prices, and customers can buy from it.
- **Recipe:** 2 paper, 1 stick and 3 wooden slabs (any wood), shaped `paper / stick / paper` on top of `slab slab slab`.
- You can also buy it from the Wholesaler or the phone Market for 900 CobbleDollars, the cheapest display.

## Basic Phone (new, craftable)
A starter phone that only has the **Market** app.
- Opens straight on the Market, so you can buy stock from anywhere. Every other app stays locked until you upgrade.
- **Recipe:** 1 glass pane, 1 redstone, 4 copper ingots and 1 iron ingot (`_ glass _` / `copper redstone copper` /
  `copper iron copper`).
- **Getting a TCG Phone**, two ways:
  - **Upgrade in the phone:** open the Upgrades app and pick "Upgrade to TCG Phone". It costs the same as buying a TCG
    Phone (5,000 CobbleDollars by default). Click twice to confirm. Your phone keeps its custom name.
  - **Buy one** in the phone Market (or from the Wholesaler).
- **The TCG Phone crafting recipe was removed.** There is no recipe that makes a TCG Phone anymore: craft the Basic
  Phone and upgrade it, or buy a TCG Phone. TCG Phones you already have are not affected.
- Your phone tiers and upgrades are saved per player, so nothing is lost when you switch phones. Existing TCG Phones
  are unchanged.

## Real-world price option
New option: **Real-world price (USD)**, off by default. Turn it on in the mod options or in the phone's
Settings > General.
- Card, pack, booster box and sealed product tooltips (and the Personal Binder) show an extra line:
  "Real market: $X (source)".
- The card zoom shows a box with the real price next to today's in-game price.
- The source is always shown:
  - **TCGplayer market:** the card has its own market price.
  - **PriceCharting graded:** a graded slab with a known real price for that grade (7, 8, 9, 9.5 or 10).
  - **Estimate (set/rarity median):** the card has no price of its own.
  - **TCGplayer sealed market:** packs, booster boxes and sealed products with a known market price.
  - **No real market (estimate by rarity):** **TCG Pocket** cards and packs. Pocket is a digital game, so its cards
    have no real market; their in-game prices come from their rarity.
- The real price ignores the in-game market trend, errors, signatures and slab finishes; only the in-game price
  reflects those.
- It works on servers too: the prices already reach every player when they join.

## Furniture app moved to the top phone tier
- The phone's **Furniture** app now needs the **MasterBall Edition** phone (the highest tier). It used to unlock at Pro.
- Below that tier, buy furniture from the **Furniture Seller** (you can still call them once a day from the phone at
  Plus and up) or from the Wholesaler's Furniture tab. Buying and selling there is unchanged.
- The phone Market also locks Furniture Seller items (like the wall air freshener) until the top tier. Poké plushies
  keep their own tier (Ultra).
- Players below the top tier just lose the app until they upgrade. Their furniture, money and phone data are not
  touched. This also applies to players from before 0.9 who kept every app.
- The server checks this too, so a modified client cannot open the app or buy from it early.

## Closing Bell
New item: the **Closing Bell**. Right-click **one** customer or visiting NPC with it and they leave.
- They drop what they were doing, walk 64-96 blocks away from you (customers walk away from their shop), and vanish
  only where you can't see it: when every player is at least 48 blocks away, or at least 24 blocks away and they are out
  of view. After 3 minutes, being out of view is enough; after 6 minutes they leave no matter what.
- Customers leave the normal way: anything they were holding goes back on the display, they leave the door queue and
  stand up if seated. They leave **no review**, unless they were already unhappy (hit, saw a crime, unsafe shop...):
  that review is still written.
- Only your own NPCs listen: customers and the Pokemon trader of shops you own or co-own, your own visitors, and a
  Furniture Seller or black marketeer called for you. NPCs that belong to nobody listen to anyone. Server operators can
  ring anyone.
- Event visitors (the inspector and other event guests) and customers already on their way out don't listen.
- Works on customers, the Retired Pro, the Card Artist, the Kid with a binder, the Wandering Collector, the Wholesaler,
  the Furniture Seller, the CREATive Engineer, the beggar, the black marketeer, the Pokemon trader and the Wandering
  Duelist (his table and chairs are packed up, and any stake is returned).
- It does nothing to staff, guards and officers, village shopkeepers, Tower masters, gym leaders and trainers, the
  Mayor, the Challenger, the onboarding visitors or scalpers. It also won't send away a customer who is paying or
  waiting on a deal, a thief who already stole something, anyone in a battle, a collector chasing a thief, or a duelist
  with a match or offer in progress. An action bar message tells you why.
- Once they are leaving, they don't trade or talk, not even through a trade window that was still open.
- 3-second cooldown. **Crafting:** 1 stick (top), 3 gold ingots (middle row), 1 iron nugget (bottom). Also sold by the
  Wholesaler and the phone Market.

## Binder and phone layout fixes
Fixes for buttons, labels and tabs that overlapped or were cut off on small screens (GUI 320x240 to 640x360) and with
the longer Spanish texts.
- **Phone side tabs:** the rows get shorter when needed so every tab fits. At a GUI height of 240 the League (10 tabs),
  My shop and Market (9 each) lost their last tabs. Cut-off names show in full in a tooltip, and the count badges no
  longer cover the names.
- **Phone top bars:** the Market search, sort and lock filter, the Prices set selector and search, and the My shop
  selector and size button now start after the app title instead of covering it. On narrow screens the search box
  shrinks first, then the lock filter shows only its icon. The CobbleGrade and Quick Sell slogans are hidden when they
  would run into the title.
- **Phone apps:** the four Displays "All ..." buttons share the width of the row. Display rows cut the block/position
  line and the name before the price. In Friends, long names stop before "Remove", and friend shop lines are cut to
  the row with the full text in a tooltip.
- **General Binder:** the rarity tabs share the room that is left, so they no longer run under the Duplicates /
  Missing / Gaps chips. On narrow screens those three chips get their own row. The title and "of <player>" line stop
  before the search box. The card on the right gets smaller so the Take buttons never cover "Select all" or the
  selection buttons. Long set and rarity names are cut, and the 7-day trend is hidden when it would run into the price.
- **Personal Binder:** the book leaves room for the next-page / add-page arrow, which used to be off the right edge on
  screens up to ~430 wide. The title plate stays between the top buttons and "Customize" (it used to run under it at
  widths 320-480). Auto-fill now shows whenever it fits. The Customize swatches get smaller so all 16 palettes fit
  above "Done".
- New selftest `ui_layout`: checks this layout math at 320x240, 427x240, 480x270, 640x360 and 854x480 in English and
  Spanish.

## Village shop theft fix
Stealing from village card shops works again, and for more than single cards.
- Sneak + right-click any stocked item on a village shop display to steal it: single cards, packs, sealed products and
  booster boxes (one at a time). It works with anything in either hand, or with empty hands.
- Every village shop now shows at least **2 single cards**.
- The first time you visit a village shop in a session, a chat tip explains how stealing works (and that the alarm
  and the guards will come for you).
- Stolen ("hot") items carry a theft mark. While marked, they **cannot be sold** (shops, Wholesaler,
  Quick Sell), **opened** (packs, sealed products, booster boxes), **placed** (booster boxes), put in a **vending
  machine** or **shipped** with Pokémon delivery. This stops stolen goods from being turned into clean cards or money.

## Lottery messages only for players in the draw
- The draw result and the jackpot roll-over are no longer announced to the whole server. Only players holding a ticket
  for that draw, plus the winner, get the message.

## Getting Started book
- New players get a **Getting Started** book once, the first time they join (even with starter packs turned off). It
  explains the binder, packs, CobbleDollars, the phone, your first shop, grading, duels, the League and village shops.
- Lost it? Use **`/tcgshop guide`** to get a new copy at any time.
- Players who already got the starter kit before 2.1.1 don't get the book automatically; they can use the command.
