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
