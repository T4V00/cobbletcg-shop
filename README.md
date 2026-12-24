# MasterBall Traders Co.

**Open your own Pokémon card shop in Minecraft.** For Cobblemon worlds, on Fabric and NeoForge 1.21.1. Current version: **2.7.2**.

[![Watch the trailer](https://raw.githubusercontent.com/T4V00/cobbletcg-shop/main/docs/images/trailer.jpg)](https://t4v00.github.io/cobbletcg-shop/index.html#trailer)

## ⚠️ CurseForge can't download the API? Click DOWNLOAD

| Loader | The mod | The API (required) |
|---|---|---|
| **Fabric** | [⬇ Download](https://github.com/T4V00/cobbletcg-shop/releases/download/v2.7.2/masterball-traders-2.7.2.jar) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/masterball-traders-co) | **[⬇ DOWNLOAD](https://github.com/T4V00/masterball-api/releases/download/v1.2.2/masterball-traders-api-1.2.2.jar)** · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/masterball-traders-api-fabric) |
| **NeoForge** | [⬇ Download](https://github.com/T4V00/cobbletcg-shop/releases/download/v2.7.2/masterball-traders-neoforge-2.7.2.jar) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/masterball-traders-co-neoforge) | **[⬇ DOWNLOAD](https://github.com/T4V00/masterball-api/releases/download/v1.2.2/masterball-traders-api-neoforge-1.2.2.jar)** · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/masterball-traders-api-neoforge) |

The file downloads at once. Put the mod **and** the API, for the same loader, in your `mods` folder.

## 📚 Documentation

### 👉 [Open the documentation website](https://t4v00.github.io/cobbletcg-shop/)

Every item, guide, objective and answer, with search.

**[Install](https://t4v00.github.io/cobbletcg-shop/install.html)** · **[Getting started](https://t4v00.github.io/cobbletcg-shop/getting-started.html)** · **[Guides](https://t4v00.github.io/cobbletcg-shop/index.html#guides)** · **[Items](https://t4v00.github.io/cobbletcg-shop/items.html)** · **[Progression](https://t4v00.github.io/cobbletcg-shop/progression.html)** · **[Story, no spoilers](https://t4v00.github.io/cobbletcg-shop/story.html)** · **[Story with spoilers](https://t4v00.github.io/cobbletcg-shop/story-spoilers.html)** · **[Questions and answers](https://t4v00.github.io/cobbletcg-shop/faq.html)** · **[Config and commands](https://t4v00.github.io/cobbletcg-shop/config.html)**

## What you do

- **Run a card shop.** Start with a tiny stall and grow it to a 100×100 store. Set prices, hire staff, serve customers and stop thieves.
- **Open packs and collect.** 26,000+ cards from 221 sets, with real market prices, binders and grading.
- **Follow the story.** It starts with a wrong number: Don Cobbledome tells you too much, and you choose who to warn. It is told in phone calls where you decide what to say.
- **Choose a partner** from the Pokémon world. They call, react, play daily puzzles and send you gifts.
- **Raise your town.** Buy houses, shops, a clinic, a stadium and statues, and watch them being built.
- **Defend it.** Team Rocket and the scalpers attack, with their Pokémon.
- **Play the real TCG** against the AI or your friends, win badges in 15 TCG Gyms and climb the TCG Tower.
- **Explore.** Card shops near villages, tournaments, wandering duelists and abandoned stores.
- **Build with Create.** Automatic doors, a lifting castle gate, a windmill and a clock tower.
- **Grow an empire.** Franchises, a theme park, a museum, a private island and more for the late game.
- **Play with a controller**, in the game and in every menu.

## 📸 In the game

| | |
|---|---|
| ![Card walls with prices](docs/images/card_wall.jpg) | ![Glass case, stands and pedestal](docs/images/glass_case.jpg) |
| ![RGB shop](docs/images/shop_neon.jpg) | ![Black and gold lounge](docs/images/shop_lounge.jpg) |
| ![RGB card wall](docs/images/neon_wall.jpg) | ![A town built with the plans](docs/images/town.jpg) |

The card pictures in the photos are the optional official art, which only downloads if you accept it.

| | |
|---|---|
| ![The TCG Tower](docs/images/tower.jpg) | ![A raid](docs/images/raid.jpg) |
| ![A castle gate moved by Create](docs/images/castle_gate.jpg) | ![A village card shop](docs/images/village_shop.jpg) |

## What you need

| | Fabric | NeoForge |
|---|---|---|
| Minecraft 1.21.1, Java 21 | ✅ | ✅ |
| MasterBall Traders API 1.2.2 | ✅ | ✅ |
| Cobblemon 1.7+ | ✅ | ✅ |
| CobbleDollars | ✅ | ✅ |
| Fabric API | ✅ | - |

**Optional:** Create, Radical Cobblemon Trainers (Cobbleverse gyms), Legendary Monuments, CobbleFurnies, Pokeblocks, Accessories or Curios, Jade or WTHIT, Xaero's Minimap.

On a server, install the same files on the server and on every client. **Back up your world before updating.**

## Building from source

Build the [API](https://github.com/T4V00/masterball-api) first, next to this folder in `../masterball-api`. Then run `./gradlew :fabric:build :neoforge:build`. The files end up in `fabric/build/libs` and `neoforge/build/libs`.

`tools/` has the generators for texts, textures, prices and buildings. `python -X utf8 tools/gen_docs.py` writes the item and progression pages.

## Credits

- Pokémon TCG rules engine from [twinleaf.gg](https://github.com/twinleafgg/twinleafgg), based on [ryuu-play](https://github.com/keeshii/ryuu-play) (MIT, license included).
- Market data from TCGplayer, via [tcgcsv.com](https://tcgcsv.com).
- Inspired by TCG Card Shop Simulator and Pokémon TCG Pocket.

**AI disclosure:** made with the help of Claude (Anthropic): code, procedurally generated textures, texts and balancing. The project is directed, play-tested and curated by a human.

*Fan-made project, not affiliated with or endorsed by Nintendo, The Pokémon Company, Game Freak, Creatures or TCGplayer. No official art is included. Prices are for in-game use only.*
