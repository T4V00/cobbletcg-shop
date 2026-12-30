# Questions and answers

## Installing

**CurseForge says the API can't be downloaded, or the game asks for "masterball".**
Download the API here and put it in `mods`:
**Fabric: [⬇ DOWNLOAD](https://github.com/T4V00/masterball-api/releases/download/v1.2.2/masterball-traders-api-1.2.2.jar)** · **NeoForge: [⬇ DOWNLOAD](https://github.com/T4V00/masterball-api/releases/download/v1.2.2/masterball-traders-api-neoforge-1.2.2.jar)**

**It asks for "masterball" 1.2.0 or newer, but I have the API.**
Your API is old. Delete it and use 1.2.2.

**Does it work with COBBLEVERSE?**
It is made for it, on Fabric, and the Cobbleverse gyms count for your progress. Other Cobblemon packs for 1.21.1 work too.

**Do I need Create, Legendary Monuments or the Cobbleverse gyms?**
No. They add content when they are installed. Objectives that need a missing mod are skipped.

**Do other players need the mod?**
Yes. The server and every player need the same files.

**Which Minecraft versions work?**
Only 1.21.1.

**I used ScalperTCG before.**
ScalperTCG is incompatible, so remove it. Back up your world first. This version does not convert old ScalperTCG cards.

## Cards and art

**Why do my cards have pixel art?**
That is the original art of the mod. Press **Y** and open the official art screen to download the real pictures. No official art is included in the files.

**How much space does the art use?**
You choose all sets or only some. The saved pictures are limited to 16 GB by default (`officialArtCacheMB`).

**I can't see cards or packs in creative or REI/JEI/EMI.**
They are hidden so the game does not stutter. Change `showCardsInCreativeAndRecipeViewers` and `showPacksInCreativeAndRecipeViewers` in `config/masterball-api.json`.

**Can I lose my binder?**
Not by dying. It stays with you.

**Can I have more than one deck?**
Yes, since 2.8.0. Open **TCG League > My decks** on the phone and press **New**. You can keep up to 20 decks in each format, and every player has their own.

## Shop

**Nobody comes to my shop.**
Check that it is open, that displays are full, that prices are fair and that the floor is clean. A Paper Stall gets very few visitors, so upgrade it.

**Where do I buy displays and furniture?**
Only from the **Furniture Seller**. Call them from the phone.

**Where is my phone order?**
A courier brings it after about a minute, while you are online.

**Can I move my shop?**
Yes. Break the shop block: your money, stats, staff and reviews stay with it. Place it somewhere else.

**Somebody stole from me.**
Chase them. Beating a thief always returns what they took.

## Phone and story

**The phone never rings.**
Carry a phone in your inventory, turn Silent mode off and check that the story is on in **Settings > Story**.

**I hung up on an important call.**
It rings again later. You can also call back from the Calls app.

**I don't want the story.**
Turn it off in **Settings > Story**.

**Do I need 100 trillion to finish?**
No. That goal is optional.

**Don says he won't sit down with me.**
Finish the six chapters and win all 15 TCG badges.

**Can I change my partner?**
Yes, in **Settings > Partner**.

## World

**I can't find the new village shops, the tower or the gyms.**
They only appear in land generated after you installed the mod. Explore new areas and use the Tower Map and the Gym Map.

**The raids are too hard, or I don't want them.**
Edit `config/tcgshop-foes.json`: lower `damageMultiplier` and the "PerDay" values, or set `enabled` to `false`. Then run `/tcgshop reload`.

**My building did not start.**
Use the plan once to see the outline, then sneak and use it again within 10 seconds. Stay close until it ends.

**A Create building won't build.**
Those plans need Create installed.

## Technical

**The game is slow.**
Press **Y** and lower the effects, turn on **Data saver** on the phone and use fewer animated displays in one room.

**I found a bug.**
[Open an issue](https://github.com/T4V00/cobbletcg-shop/issues) with your loader, your mod list and the file `logs/latest.log` or the crash report.

**Is this official? Was AI used?**
It is a fan project, not affiliated with Nintendo or The Pokémon Company. It was made with the help of Claude (Anthropic): code, generated textures, texts and balancing, directed and play-tested by a person.
