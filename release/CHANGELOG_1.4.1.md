# MasterBall Traders Co. 1.4.1

**Compatibility hotfix.** It fixes bugs that stopped the mod from loading in some modpacks and setups. Update the mod and the API together: MasterBall Traders Co. 1.4.1 + MasterBall Traders API 0.4.1, for the same loader (Fabric or NeoForge). Minecraft 1.21.1, Java 21. Worlds and configs from 1.4.0 load as before. There are no new features, but Cobblemon and CobbleDollars are now required (see below).

## Cobblemon and CobbleDollars are now required

- **Cobblemon and CobbleDollars are now required dependencies** on both loaders. The mod is built around them (Pokémon customers, CobbleDollars as the shop currency), so the game now tells you at startup if one is missing instead of loading with features silently disabled. Install the versions for your loader (Fabric or NeoForge).

## Fixed: the game crashed while loading in some modpacks (NeoForge)

- **The game no longer crashes at startup in large modpacks such as All the Mons.** The mod set up its NPCs' attributes too early, before other mods had registered theirs. In packs with a mod that adds an attribute to every mob (for example Eternal Starlight), loading stopped with "Trying to access unbound value". This also made Farming for Blockheads crash in the same pack. NPC attributes are now set up once every mod has registered its own, and the mod no longer starts in the middle of the attribute registration step.

## Fixed: server crashes with automated "fake players" (API 0.4.1)

- **Create deployers, ComputerCraft turtles and other machines that act as a "fake player" can no longer crash the server** when they interact with the mod's blocks or NPCs. The API now skips sending data to players that have no real connection.
- **A client or server without the mod's network channel no longer crashes.** Packets that the other side cannot receive are skipped (this happened, for example, when the client and server had different mod setups).

## Fixed: config prices for other mods' items

- **Fixed prices for items from other mods in `tcgshop-economy.json` now work.** The file is read before other mods' items exist, so those prices were dropped as "unknown item" and the item used the default price until `/tcgshop reload`. They are now applied when the server starts. A real typo is still reported in the log.

## Fabric

- **The Fabric jars now declare Minecraft 1.21.1 exactly.** Before, they also accepted 1.21.2 and newer, which the mod does not support; Fabric Loader now shows a clear "requires Minecraft 1.21.1" message there instead of a crash.

The Fabric mod gets the same version number for parity; besides the points above, it behaves exactly like 1.4.0.
