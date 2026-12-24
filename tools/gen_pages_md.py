import re
D='https://t4v00.github.io/cobbletcg-shop/'
AF='https://github.com/T4V00/masterball-api/releases/download/v1.2.2/masterball-traders-api-1.2.2.jar'
AN='https://github.com/T4V00/masterball-api/releases/download/v1.2.2/masterball-traders-api-neoforge-1.2.2.jar'
IMG='https://raw.githubusercontent.com/T4V00/cobbletcg-shop/main/docs/images/'
trailer=f'''[![Watch the trailer]({IMG}trailer.jpg)]({D}index.html#trailer)'''
gal=lambda b:f'''## 📸 In the game

| | |
|---|---|
| ![Card walls with prices]({b}card_wall.jpg) | ![Glass case, stands and pedestal]({b}glass_case.jpg) |
| ![RGB shop]({b}shop_neon.jpg) | ![Black and gold lounge]({b}shop_lounge.jpg) |
| ![RGB card wall]({b}neon_wall.jpg) | ![A town built with the plans]({b}town.jpg) |

The card pictures in the photos are the optional official art, which only downloads if you accept it.'''
docs=f'''### 👉 [Open the documentation website]({D})

Every item, guide, objective and answer, with search.

**[Install]({D}install.html)** · **[Getting started]({D}getting-started.html)** · **[Guides]({D}index.html#guides)** · **[Items]({D}items.html)** · **[Progression]({D}progression.html)** · **[Story, no spoilers]({D}story.html)** · **[Story with spoilers]({D}story-spoilers.html)** · **[Questions and answers]({D}faq.html)** · **[Config and commands]({D}config.html)**'''
warn=f'''## ⚠️ You need MasterBall Traders API 1.2.2

The mod does not start without it. **If your launcher can't download the API, click your loader and the file downloads at once.** Then put it in your `mods` folder.

# 👉 [DOWNLOAD for Fabric]({AF})

# 👉 [DOWNLOAD for NeoForge]({AN})'''
feat='''## What you do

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
- **Play with a controller**, in the game and in every menu.'''
req='''## What you need

| | Fabric | NeoForge |
|---|---|---|
| Minecraft 1.21.1, Java 21 | ✅ | ✅ |
| MasterBall Traders API 1.2.2 | ✅ | ✅ |
| Cobblemon 1.7+ | ✅ | ✅ |
| CobbleDollars | ✅ | ✅ |
| Fabric API | ✅ | - |

**Optional:** Create, Radical Cobblemon Trainers (Cobbleverse gyms), Legendary Monuments, CobbleFurnies, Pokeblocks, Accessories or Curios, Jade or WTHIT, Xaero's Minimap.

On a server, install the same files on the server and on every client. **Back up your world before updating.**'''
cred='''## Credits

- Pokémon TCG rules engine from [twinleaf.gg](https://github.com/twinleafgg/twinleafgg), based on [ryuu-play](https://github.com/keeshii/ryuu-play) (MIT, license included).
- Market data from TCGplayer, via [tcgcsv.com](https://tcgcsv.com).
- Inspired by TCG Card Shop Simulator and Pokémon TCG Pocket.

**AI disclosure:** made with the help of Claude (Anthropic): code, procedurally generated textures, texts and balancing. The project is directed, play-tested and curated by a human.

*Fan-made project, not affiliated with or endorsed by Nintendo, The Pokémon Company, Game Freak, Creatures or TCGplayer. No official art is included. Prices are for in-game use only.*
'''
mod=f'''# MasterBall Traders Co.

**Open your own Pokémon card shop in Minecraft.** Works with **COBBLEVERSE** and other Cobblemon packs, on **Fabric and NeoForge** 1.21.1.

{trailer}

{warn}

## 📚 Documentation

{docs}

---

{feat}

{gal(IMG)}

{req}

## Links

Source code, every file and issues: [GitHub](https://github.com/T4V00/cobbletcg-shop)

{cred}'''
api=f'''# MasterBall Traders API

**The Pokémon TCG card library behind [MasterBall Traders Co.](https://modrinth.com/mod/masterball-traders-co)** On its own it only adds the card and pack items.

## Direct downloads (1.2.2)

If your launcher can't download it, click your loader and the file downloads at once. Then put it in your `mods` folder.

# 👉 [DOWNLOAD for Fabric]({AF})

# 👉 [DOWNLOAD for NeoForge]({AN})

## What it has

- **26,000+ cards from 221 sets**, from Base Set to today, plus TCG Pocket cards as collectibles.
- **Official rarities**, with each era's holo pattern and print variants.
- **Sealed packs and products**, with realistic contents.
- **Original art by default.** No official art is included in the file.
- **Official art only if you want it.** The API asks first. If you accept, each set downloads from public card sites when you look at it. Choose all sets, some or none.
- **Your own pictures:** set `imageFolder` in `config/masterball-api.json`.

## What you need

Minecraft 1.21.1, Java 21 and Fabric (with Fabric API) or NeoForge 21.1+. Install the API and the mod **for the same loader**.

## 📚 Documentation

{docs}

Source code: [GitHub](https://github.com/T4V00/masterball-api)

**AI disclosure:** made with the help of Claude (Anthropic): code, procedurally generated textures and texts. The project is directed, play-tested and curated by a human.

*Fan-made project, not affiliated with or endorsed by Nintendo, The Pokémon Company, Game Freak, Creatures or TCGplayer.*
'''
w=lambda p,t:open(p,'w',encoding='utf-8',newline='\n').write(t)
# Modrinth does not allow direct file links in a description, so there the API links to its own page.
MR='https://modrinth.com/mod/masterball-traders-api'
def mr(t):
    t=t.replace(warn,f'''## ⚠️ You need MasterBall Traders API 1.2.2

The mod does not start without it. Get the file for your loader and put it in your `mods` folder.

**👉 [GET THE API ON MODRINTH]({MR})**''')
    return t
mod=mr(mod); i=api.index('## Direct downloads'); api=api[:i]+trailer+'\n\n'+api[api.index('## What it has'):]
w('release/modrinth/mod.md',mod); w('release/modrinth/api.md',api)
CFM='https://www.curseforge.com/minecraft/mc-mods/'
tab=lambda m:f'''| Loader | The mod | The API (required) |
|---|---|---|
| **Fabric** | [⬇ Download](https://github.com/T4V00/cobbletcg-shop/releases/download/v2.7.1/masterball-traders-2.7.1.jar) · [CurseForge]({CFM}masterball-traders-co) | **[⬇ DOWNLOAD]({AF})** · [CurseForge]({CFM}masterball-traders-api-fabric) |
| **NeoForge** | [⬇ Download](https://github.com/T4V00/cobbletcg-shop/releases/download/v2.7.1/masterball-traders-neoforge-2.7.1.jar) · [CurseForge]({CFM}masterball-traders-co-neoforge) | **[⬇ DOWNLOAD]({AN})** · [CurseForge]({CFM}masterball-traders-api-neoforge) |'''
rel=lambda t:t
w('README.md',f'''# MasterBall Traders Co.

**Open your own Pokémon card shop in Minecraft.** For Cobblemon worlds, on Fabric and NeoForge 1.21.1. Current version: **2.7.1**.

{trailer}

## ⚠️ CurseForge can't download the API? Click DOWNLOAD

{tab(0)}

The file downloads at once. Put the mod **and** the API, for the same loader, in your `mods` folder.

## 📚 Documentation

{rel(docs)}

{feat}

{gal('docs/images/')}

| | |
|---|---|
| ![The TCG Tower](docs/images/tower.jpg) | ![A raid](docs/images/raid.jpg) |
| ![A castle gate moved by Create](docs/images/castle_gate.jpg) | ![A village card shop](docs/images/village_shop.jpg) |

{req}

## Building from source

Build the [API](https://github.com/T4V00/masterball-api) first, next to this folder in `../masterball-api`. Then run `./gradlew :fabric:build :neoforge:build`. The files end up in `fabric/build/libs` and `neoforge/build/libs`.

`tools/` has the generators for texts, textures, prices and buildings. `python -X utf8 tools/gen_docs.py` writes the item and progression pages.

{cred}''')
r=open('../masterball-api/README.md',encoding='utf-8').read()
r=re.sub(r'\[!\[Watch the trailer\].*\n+','',r); a=r.index("## ⚠️ CurseForge can't download it?"); b=r.index('## Images: where they come from')
r=r[:a]+f'''{trailer}

## ⚠️ CurseForge can't download it? Click DOWNLOAD

{tab(1)}

The file downloads at once. Put it in your `mods` folder, next to the mod for the same loader. Every version: [GitHub releases](https://github.com/T4V00/masterball-api/releases). Guides and help: [documentation]({D}).

## What it provides
- **26,000+ cards from 221 sets**, from Base Set to today, plus TCG Pocket cards as collectibles, as items.
- **Official rarities**, each card's era holo pattern and **print variants** (reverse holo, Poké Ball and Master Ball reverse, 1st Edition, Shadowless and more). Data comes from TCGdex and TCGplayer (via tcgcsv.com).
- **Pack contents** drawn by official rarity family, with rare semi-god and god packs.
- **Official art, only if you want it.** The API asks first. If you accept, each set downloads from public card sites (TCGdex, pokemontcg.io, TCGplayer, Limitless) into `masterball/art` when you look at it. No official art is included in the file.
- **Old ScalperTCG worlds** are not converted.

'''+r[b:]
r=re.sub(r'In this order:\n1\. .*\n2\. .*\n3\. ',"In this order:\n1. `<game>/masterball/art`: official art, if you accepted it.\n2. `<game>/masterball/images`: images downloaded by older versions.\n3. ",r)
w('../masterball-api/README.md',r)
