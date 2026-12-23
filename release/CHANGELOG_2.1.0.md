# MasterBall Traders Co. 2.1.0: experimental Pocket format, Jade/WTHIT, FTB Chunks

## Pocket format (experimental)
You can now **play** the first Pocket sets, not just collect them. Pick the **Pocket** format in the Deck Builder or the
League.
- **Playable sets:** Genetic Apex (A1), Mythical Island (A1a) and the Promo-A cards (P-A): 489 prints, 383 different
  cards. Every other print of the same card (full arts, immersives, promo reprints) plays as that card. Every later
  Pocket set stays collectible only for now; more sets will follow one at a time.
- **Pocket rules:**
  - 20-card decks, up to 2 copies of a card, at least 1 Basic Pokémon, and no Energy cards.
  - **Energy Zone:** choose 1 to 3 Energy types for your deck. Each turn the zone gives you one Energy of those types
    to attach (you can see the next one coming). The player who goes first gets no Energy and can't attack on turn 1.
  - **Bench of 3**, and the first to **3 points** wins: a KO is worth 1 point, a Pokémon ex 2. If both players reach
    3 points at the same time, the game is a draw.
  - Opening hand of 5 with a Basic guaranteed (no mulligans); Supporters can be played on your first turn; no deck-out
    loss; your turn draw is skipped while you hold 10 cards.
  - Weakness is +20 damage, there is no Resistance, and Confusion makes the attack fail on tails (no self-damage).
  - After 30 turns the game ends in a draw.
- **Deck Builder:** a Pocket deck is saved separately from your paper decks; the card list shows only playable Pocket
  cards, with an Energy type picker.
- **Duel screen:** point pips instead of Prize cards, 3 bench slots, the Energy Zone (current and next Energy) for both
  players: click or drag the Energy onto your Pokémon. The hand counter shows n/10 and the turn counter n/30.
- **AI opponents** play Pocket with 20 meta decks based on public A1 and A1a tournament lists (archetype names only),
  each with its own Energy Zone. Hard and Champion (the highest level you can pick for a Pocket duel) use these decks;
  Easy and Normal build a one-type deck from the playable cards. In 400-game bot tests the Hard and Champion AIs won
  73 % and 72 % against the simple bot, so in Pocket they play at about the same strength.
- **Card effects:** every attack, ability and Trainer of the three sets is implemented: most from shared effect
  patterns, 54 by hand (fossils included: Helix Fossil, Dome Fossil and Old Amber go onto your Bench as 40-HP Pokémon).
- **Where you can play it:** casual AI duels and table duels. Pocket duels never change your Elo; ranked, tournaments,
  the Tower, gyms and challenges keep using paper formats. Both players need a deck of the same kind (Pocket vs Pocket).
- Pocket cards can't be used in paper formats, and paper cards can't be used in Pocket.
- It is **experimental**: a few card effects are simplified (see Known issues). Please report anything that plays
  wrong.

## Jade and WTHIT tooltips
If you have **Jade** or **WTHIT** installed, looking at the mod's blocks and NPCs now shows extra info:
- **Shop core:** whose shop it is, its tier, rating and whether it is open or closed.
- **Displays and cases:** how many slots are filled; the owner of a home display; the village card shop they belong to.
- **Mod NPCs:** their role (customer, guard, shopkeeper...), the shop they are in, and for village card shops whether the
  shop is closed (crime scene).
- Both mods are optional: nothing changes if you don't have them. Jade's config screen can turn each line off.

## FTB Chunks / FTB Teams awareness
- With **FTB Chunks** installed, the mod respects claim edit protection (team members and allies included): placing a
  shop core, choosing a prefab shop site or a mansion site that touches a chunk you may not edit is refused with a
  message.
- Without FTB Chunks nothing changes.

## Official card art
Every card, every booster pack and every sealed product can now show its **official picture**, if you want it.
- **Opt-in:** nothing is downloaded until you say yes. The first time you open the binder or the pack selection you are
  asked once: download official art for **all sets**, only **chosen sets**, or **not now / never**. Change it any time
  from the phone's new **Art** app or Mod options → **Official art…** (there is also a quick on/off toggle).
- **Coverage:** all 26,292 cards of the 221 sets (21,569 paper cards and all 4,723 Pocket cards), all 221 pack items and
  all 714 sealed products (booster boxes, ETBs, tins, blisters, collections, decks...) have a source.
  - 26,121 cards use the exact official print; 171 (mostly old trainer-kit cards) have no public image of that exact
    print and use the same card's art from another set.
  - 892 pack and product slots use their own product photo, 9 a photo of a related product of the same set, and 34 the
    official set logo placed on the generated pack or box.
- **How it works:** pictures are fetched on demand, one set at a time, from public card image sites (TCGdex,
  pokemontcg.io, TCGplayer, Limitless for Pocket, and similar). The mod does not include or re-host any official image.
  - Downloads run in the background and never freeze the game; they are rate-limited per site and send no player data.
  - Pictures are cached on your disk in `masterball/art` (2 GB cap by default, oldest sets removed first) and work
    offline afterwards. You can delete one set or everything from the Official art screen.
  - Until a picture arrives (or if you said no) you see the mod's own generated art, exactly as before.
  - Booster boxes, sealed products and packs show the photo on their front face in the world, in the shop and in menus;
    a set logo is drawn as a smaller sticker.
- Players who used the old 3 GB image bundle keep it: it is still read, and it counts as "yes, all sets".
- New selftest steps for pack makers: `official_art` (download engine, URL list, decoders); the `masterball_api` step now
  also checks that every card, pack and product has an art source.

## Rendering compatibility
- Sodium, Embeddium, Iris and Oculus: a risk review and a smoke-test checklist are in `RENDER_COMPAT_2.1.0.md`. The
  in-game pass with these mods has not been done yet for this build.

## Other
- Version 2.1.0 for Fabric and NeoForge (Minecraft 1.21.1).
- Cobblemon, CobbleDollars and MasterBall Traders API are still required; the API must now be **1.1.0 or newer** (the
  official art uses its new art classes).

## Known issues
- Rendering mods: see `RENDER_COMPAT_2.1.0.md` (results grid still to fill in).
- Pocket format (experimental):
  - Some Promo-A cards evolve from a card that is not in A1, A1a or P-A, so they can be put in a deck but never played
    yet: Cherrim, Floatzel, Pawmot, Lycanroc, Alolan Ninetales, Toucannon, Greedent, Houndoom, Weavile, Milotic,
    Staraptor and Alcremie.
  - Raichu (P-A): its damage reduction needs Arceus in play, which is not in these sets yet.
  - Card draw effects are not all capped at 10 cards in hand; only the turn draw is skipped at 10.
  - Cresselia ex and Darkrai ex react to the turn's Energy Zone attachment, not to every extra Energy a card effect
    attaches. Darkrai ex's 20 damage and Greninja's 20 damage ignore damage-prevention effects.
  - Aerodactyl (Primal Wingbeat) puts the Energy on the shuffled Pokémon into the discard pile instead of the deck.
  - Zoroark: its protection blocks attack damage and effects like Special Conditions, but not switching effects.
  - Blaine can only be played with Ninetales, Rapidash or Magmar in play; Koga, Lt. Surge and Budding Expeditioner are
    refused when they would do nothing.
  - Fossils count as Pokémon only while they are in play; Dome Fossil does not count as a "Basic Pokémon" for other
    cards' effects.
  - When an Ability can't be used (for example, once per turn already), nothing happens and no message is shown.
  - The 30-turn limit counts both players' turns.

## For pack makers
- New optional integrations: Jade (15.x), WTHIT (12.x), FTB Chunks (2101.x). None of them is required.
- New selftest steps: `pocket_format`, `pocket_cards`, `compat_extras`.
