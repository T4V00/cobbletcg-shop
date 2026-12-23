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
