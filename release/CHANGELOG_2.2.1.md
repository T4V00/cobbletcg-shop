# MasterBall Traders Co. 2.2.1: freeze fix, movable objectives HUD, TCG coins, night mode

**Requires MasterBall Traders API 1.2.0 or newer** (use the newest 1.2.x build for the overall download bar).

## At a glance
- **Fixed:** the game could freeze or stop responding when creating or joining a world with **Entity Texture Features** installed.
- **The objectives HUD can be moved**, starts in the **top-left corner** and has a **translucent** background you can adjust.
- **One overall progress bar** for official card art downloads, on top of the per-set bars.
- **24 collectible TCG coins** you can find, buy, collect in a Coin Case and flip in your duels.
- **Night mode** for the mod's screens: Off, On or Auto (follows the in-game time).

## Fixes
- **World freeze with Entity Texture Features (ETF):** card, pack and product rendering asked ETF to look up its
  textures on every frame, and ETF checked every resource pack each time. With a large modpack this could freeze
  the game for minutes ("Not responding") when a world was created or joined. Those lookups now happen once and are
  reused, so the freeze is gone.

## Objectives HUD
- **Default position is now the top-left corner.**
- **Move it anywhere:** Mod options (Y) > **Move objectives HUD…** opens an editor where you drag the HUD with the
  mouse. It snaps to screen edges and corners, and the arrow keys nudge it 1 px at a time (10 px with Shift).
  There is also a key binding, "Objectives: move HUD" (unbound by default).
- **Translucent background:** an **opacity slider** (0-100 %, default 45 %) and a **size slider** in the editor.
  The text always stays readable.
- **Reset** puts it back in the top-left corner.
- The HUD stays anchored to the corner you put it closest to, so it stays in place when the window or GUI scale changes.

## Official card art downloads
- The official art screen now shows **one overall bar for everything that is left to download**, above the
  per-set bars: images done out of the total, how much is on disk, sets complete, items queued, failures,
  download speed and an estimated time left.

## TCG coins (new)
- **24 collector coins**, all original designs:
  - 8 **energy coins** (Grass, Fire, Water, Lightning, Psychic, Fighting, Darkness, Metal);
  - 4 **Poké Ball coins** (Poké Ball, Great Ball, Ultra Ball, Master Ball);
  - 3 **foil coins** (gold, silver, rose gold);
  - 4 **set-themed coins** (Pocket digital, Crystal Gem, Retro Star, Galaxy);
  - **Champion's Gold**;
  - 4 rare **shiny holo coins** (Poké Ball, Fire, Water, Lightning).
- **Where to get them:**

  | Source | Coin |
  |---|---|
  | Elite Trainer Box | the set's own energy or Poké Ball coin, 5 % chance of a shiny one |
  | Pokémon Center ETB | a foil coin |
  | Ultra-Premium Collection | Master Ball or Galaxy |
  | Special / premium collections | Gem, Retro Star, Great Ball, Ultra Ball or Galaxy |
  | Collections | 50 % chance of a Poké Ball coin |
  | Theme decks / Build & Battle | an energy coin |
  | Booster boxes | 6 % chance of a rare or epic coin |
  | Wholesaler and the phone's Market | the 8 energy coins and the Poké Ball coin |
  | Village TCG event champion | Champion's Gold |

- **Use a coin (right-click):** the first time, it is added to your collection for good and becomes your duel coin.
  If it already is your duel coin, you flip it for real: Heads or Tails, with a sound.
- **Coin Case (sneak + right-click):** every coin in one grid. The ones you own spin, the others are locked. Pick a
  coin to see it large, both sides, its series, rarity and where it comes from, and press **Use in duels**.
- **In duels:** your coin is used for every coin flip in Standard and Pocket duels, with its own art, shine and
  sparkles. You can also pick it in the phone's League > Coins tab, next to the League coins.
- **AI opponents** now flip the coin of their deck's main type.
- Coins stack to 16 and can be sold and traded like other items.

## Night mode (new)
- **Off / On / Auto** (default **Auto**). Auto turns it on from dusk to dawn, and always in the Nether and the End.
- Change it in **Mod options** or in the phone: **Settings > General > Night mode**. It applies right away.
- **Duel screen:** the white and pale panels, prompts, log and banners turn deep navy with light text. Card art,
  sleeves, boards, playmats, coins and effects keep their colours.
- **Phone, binders, shops and other mod screens:** darker and softer at night, while card art, icons and text keep
  their colours.
- **Objectives HUD:** deeper colours at night, same opacity.
