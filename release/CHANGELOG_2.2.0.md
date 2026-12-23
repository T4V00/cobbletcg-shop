# MasterBall Traders Co. 2.2.0: Hard Mode gyms, professor calls, objectives HUD, village TCG events

**Requires MasterBall Traders API 1.2.0 or newer.**

## At a glance
- **Hard Mode gym leaders** (optional, off by default): all 32 Cobbleverse gym leaders get new 2v2 doubles teams with
  near-max EVs, Megas, Tera and Z-Moves, at the same level caps. Each one pays **$50,000** and gives their own
  **Gym Leader Card**.
- **Objectives and an end goal:** 35 objectives in 6 chapters, an always-visible objectives HUD with a details key,
  a pace grade, and the end goal "Cobbleverse TCG Legend" ($1,000,000).
- **Professor video calls:** your phone vibrates and rings, and you can answer and talk to Prof. Oak, Elm, Birch or
  Rowan in a Black 2 / White 2 style video call, and ask them questions.
- **Village shops host competitive TCG events** (Pocket Cup, Standard Open, Expanded Masters): hard opponents, big prizes.
- **Catching a Pokémon gives a card of that Pokémon.**
- **TCG Pocket and the official TCG now look clearly different** on cards, packs and products.
- **Redrawn basic Energy packs:** round energy logos instead of whole cards.
- **3D models** for trainer kits, promos, booster boxes and 23 items that were flat icons.
- **New booster box design** (no more repeated pattern).
- **Shop droppings can be turned off.**
- **Counterfeit cards only start at Netherite**, with a warning before you upgrade.
- **Only real booster packs open like packs**; kits, promos and energy bundles unbox instead.

## Hard Mode gym leaders (Cobbleverse, optional)
Needs Radical Cobblemon Trainers (included in Cobbleverse). Without it nothing changes.
- **Turn it on** with `/tcghardgyms on` (operators) or `enabled: true` in `config/tcgshop-hardgyms.json`. It is
  **off by default**.
- **New teams for all 32 gym leaders** of Kanto, Johto, Hoenn and Sinnoh. Every battle is a **2v2 doubles** battle.
  - Six Pokémon per leader, with new species and new moves.
  - Every Pokémon has a purposeful, near-max EV spread (500 to 510), a real nature, ability and held item, and a
    doubles moveset: Fake Out, Follow Me, Tailwind, Trick Room, Protect, spread moves, weather and terrain cores.
  - **The level caps do not change.** Every Pokémon is at exactly the same cap as the leader's normal team, so
    Cobbleverse's level-cap progression is untouched. A leader whose normal team changed in a later modpack version
    stays in normal mode instead of guessing.
- **Every battle mechanic, scaled to the gym:**

  | Level cap | Gimmicks |
  |---|---|
  | 25 or less | none |
  | 26 to 45 | exactly one: a Mega Evolution, Terastallization or Z-Move |
  | 46 to 60 | one Mega and one Tera |
  | 61 and up | one Mega, one Tera and a Z-crystal on another Pokémon |

  Mega stones and Z-crystals come from Mega Showdown when it is installed. Without it they become normal Cobblemon
  held items, and the teams stay valid.
- **Harder fights:** a sharper battle AI, and each leader carries one more Full Restore and item use than normal.
- **Rewards, once per leader per player:**
  - **$50,000 CobbleDollars.** If the bank is not available at that moment, you are paid on your next join.
  - That leader's **Gym Leader Card**: a new collectible with original art (a type sunburst portrait, region, badge,
    level cap, a HARD MODE foil strip, your name and the day you won it).
  - A title on screen, a server announcement, a professor call and two advancements: **Hard Mode Challenger**, and the
    hidden **Unbreakable** for beating all 32.
  - Winning again only gives a short message.
- **Fair rules:**
  - A leader you already beat in normal mode can be fought once more in Hard Mode. The badge never drops twice.
  - Leaders say a new line before Hard Mode battles.
  - You need at least 2 Pokémon that can fight; you are warned when the battle starts.
  - Turning Hard Mode off puts every original team back at once.
- **Commands:** `/tcghardgyms` or `/tcghardgyms status|list` for everyone; `on`, `off` and `card <leader>` for
  operators.
- **Config** (`config/tcgshop-hardgyms.json`): `enabled`, `rewardCd`, `leaderCards`, `allowRematchAfterNormalWin`,
  `announce`, `exclude` (leaders that stay normal), `bagFullRestores`, `hardDialog`. `/tcgshop reload` applies it.
- Leader names follow the Cobbleverse datapack.

## Objectives, chapters and an end goal
- **35 objectives in 6 chapters** guide you through the whole mod:
  1. **First Steps:** open your starter packs, start your binder, get a phone, open a shop, make your first sale.
  2. **Shopkeeper:** a Stone shop, 6 shop missions, $100,000, 10 Pokémon species, beat Brock.
  3. **Trainer & Duelist:** win a TCG duel, an Iron shop, grade a card, your first TCG badge, 4 Kanto gym badges.
  4. **Rising Business:** a Gold shop, 500 unique cards, Silver League, 4 TCG badges, all of Kanto.
  5. **Champion Path:** a Diamond shop, 8 TCG badges, win a village TCG event, all of Johto and Hoenn.
  6. **Legend:** a Netherite shop, all 15 TCG badges, the late game, all of Sinnoh.
- **Optional bonus goals** never block a chapter: a card from a capture, 100 and 2,500 unique cards, 50 species,
  Gold League, and 8 Hard Mode leaders.
- **The Cobbleverse gyms count.** Without Radical Cobblemon Trainers the gym objectives are skipped automatically
  (shown greyed out), so the end goal is still reachable. The village event objective is skipped the same way when
  village events are turned off.
- **End goal: "Cobbleverse TCG Legend".** Finishing all six chapters pays **$1,000,000**, grants a challenge
  advancement, launches fireworks and tells the server. After that the HUD switches to free play with the optional goals.
- **Every objective pays CobbleDollars**, from $2,000 early up to $300,000 late. Rewards that can't be paid yet are
  kept and paid later. Each objective, chapter and the end goal gets a toast, a chat line and a sound.
- **Objectives HUD (top right), always visible:**
  - the chapter and your pace grade;
  - the objective's icon and **title**;
  - a **subtitle**;
  - a medium-length explanation;
  - a progress bar with the numbers and the reward.

  It hides with F1, F3 and while a screen is open. It can only be turned off in the config (`hudEnabled`).
- **Details key.** The new key "Objectives: show details" comes **unbound**. Until you assign it in Controls, the HUD
  shows "Assign a key to see details"; once it is bound, that hint goes away. Pressing it opens a panel for 20 seconds
  with step-by-step instructions, the chapter checklist, your overall percentage and pace, and the rewards left.
- **How well you're doing:** a pace grade (S, A, B, C or D) compares what you have done with the time you have played.
  The professors comment on it in their calls.
- **Commands:** `/tcgshop progress` shows your chapter, checklist, pace and next objective, with [Pin] buttons.
  `/tcgshop progress pin <id>` and `unpin` choose what the HUD shows. Operators: `/tcgshop progress <player>`,
  `reset <player>`, `complete <player> <id>`, `flag <player> <flag>`.
- **Existing worlds:** objectives you already met are marked done the first time the system sees you, without paying
  them (set `retroRewards` to pay them).
- **Config** (`config/tcgshop-progress.json`): `enabled`, `hudEnabled`, `hudScale`, `hudX`, `hudY`, `rewards`,
  `rewardMult`, `retroRewards`, `evalTicks`, `detailsSeconds`, `chatMessages`.

## Professor video calls
- **Your regional professor calls you:** Prof. Oak in Kanto, Prof. Elm in Johto, Prof. Birch in Hoenn, Prof. Rowan in
  Sinnoh (Oak when the Cobbleverse gyms are not installed). It works like the Xtransceiver calls of Black 2 / White 2.
- **You need a phone.** A TCG Phone or a Basic Phone anywhere in your inventory.
- **Ringing:**
  - Your phone vibrates (two short buzzes every 1.2 seconds; players around you hear it too) and plays the
    professor's own ringtone.
  - A banner at the top of the screen shows the professor's face and how to answer. A call rings for 20 seconds.
- **Ways to answer:**
  - right-click any phone (sneak + right-click declines);
  - the new key "Answer professor call" (unbound by default; set it in Controls);
  - the [Answer] / [Decline] buttons in chat;
  - open your phone: a full-screen incoming call with Answer and Decline appears.
- **The call screen:**
  - A live video feed of the professor in their lab, in original pixel art. The professor blinks, talks while the
    text types, breathes and strikes a "thinking" pose, with slow camera movement, scanlines, a LIVE dot, the call
    timer, signal bars and your own face in a self-view corner.
  - A dialogue box with typewriter text, talk sounds and a ▼ prompt (click, Space or Enter).
  - Buttons: talk sounds on/off, hang up, self-view on/off. Esc hangs up with a "picture collapses to a line" effect
    and "Call ended mm:ss".
- **Ask questions.** After the professor's lines and your status (for example "You've finished 14 of 35 objectives. A
  great pace: grade A!"), pick a question with the mouse, arrows/WASD + Enter, or number keys:
  - What should I do next?
  - How am I doing?
  - Any tips for the gyms?
  - Tips for my shop?
  - Tips for TCG duels?
  - How do I get better cards?
  - Tell me about Hard Mode (only when Hard Mode is on)
  - Goodbye

  Answers use your real progress (next objective, grade, badges in your region, shop tier...) and can offer a
  follow-up question.
- **When they call:**
  - a welcome call 3 minutes after you first carry a phone;
  - a milestone call for every finished chapter and for the end goal;
  - key moments: first shop, first Cobbleverse badge, all 8 badges of a region, a Netherite shop, first village event
    win, first card from a capture, Hard Mode leader wins, village event announcements;
  - advice when you have been stuck for 3 in-game days, matched to what blocks you (shop tier, money, gyms, TCG
    badges, duels, cards, catching).

  At most one call waits at a time, a more important call replaces a less important one, and there are 20 real
  minutes between calls (milestones skip the wait). Existing worlds don't get a flood of calls for things already done.
- **Missed calls** leave a phone message (Messages app) with a «Call back» button, plus a chat line with [Call back].
  `/tcgshop call back` works too.
- **Professor app:** a new TCG Phone app that shows your professor live and lets you call them whenever you want
  (30 seconds between calls).
- **Commands:** `/tcgshop call answer|decline <id>`, `/tcgshop call back`. Operators: `/tcgshop call test <script>
  [player]`, `/tcgshop call stats <player>`, `/tcgshop call reset <player>`.
- **Config** (`config/tcgshop-calls.json`): `enabled`, `minMinutesBetweenCalls`, `ringSeconds`, `stuckDays`,
  `introCall`, `introDelaySeconds`, `callOnChapter`, `callOnObjectives`, `adviceCalls`, `missedCallMessage`,
  `professorApp`, `dialCooldownSeconds`; client options `ringtoneVolume`, `talkBlips`, `textSpeed`. Resource packs
  can rewrite the dialogue (`assets/tcgshop/calls/scripts.json` and `qa.json`).

## Competitive TCG events at village shops
- **Events:** every 3 Minecraft days, each village card shop may run a one-day event (60% chance, fixed per shop):
  - the **Pocket Cup** (TCG Pocket rules);
  - the **Standard Open**;
  - more rarely, the **Expanded Masters**.
- **How you find out:** the shop's sign shows the event, the shopkeeper calls out to players nearby, players within
  160 blocks get a chat announcement, and players who visited that shop get a phone message and a professor call.
- **Entering:** while an event runs, talking to the shopkeeper shows the event card first (sneak to go straight to the
  shop). It shows the format, the 3-round bracket with each opponent's name, deck archetype and difficulty, the prize
  pool, the entry fee, your wallet and your Village Cups. Fees: Standard $25,000, Pocket $15,000, Expanded $35,000.
- **Very hard:**
  - 3 rounds, best of 1, against Champion, Champion and Challenger AI playing decks from the format's competitive pool.
    The final opponent always plays a top-tier deck.
  - One loss eliminates you. You may buy one Last Chance per event (half the fee, you keep your wins), or take the
    prize you already earned.
  - Matches are played at a free play table nearby, or on your screen, with your saved deck for that format (or one
    built from your cards).
- **Big prizes** (Standard; Pocket pays x0.6, Expanded x1.3):
  - 3 wins: $300,000, a sealed booster box of an in-print set and the **Village Cup** trophy;
  - 2 wins: $60,000;
  - 1 win: $15,000.

  Each player is paid once per event. A match that never starts refunds its fee. Offline players are paid on their
  next join. Your League rating is not affected.
- **Config** (`config/tcgshop-village-events.json`): `enabled`, `everyDays`, `durationDays`, `eventChance`,
  `pocketShare`, `expandedShare`, `fees`, `prizes`, `pocketMult`, `expandedMult`, `levels`, `boxPrize`, `lastChance`,
  `lastChanceFeeFactor`, `announceRadius`, `phoneAnnouncements`.

## Catching a Pokémon gives a card of it
- Every Cobblemon capture gives one random card of that species (Official TCG and TCG Pocket), straight into your
  binder (or your inventory, or dropped at your feet if both are full).
- Cards under $20,000 are the usual result, cheaper ones more often.
- **1% of catches** (5% for shinies) give a card worth **$20,000 or more**, with no upper limit. Big hits get a chat
  line, sounds and particles.
- Species with no cards give nothing (you are told once).
- **Config** (`config/tcgshop-cobblemon.json`): `catchCards`, `catchCardThreshold`, `catchCardHighChance`,
  `catchCardShinyMult`, `catchCardCooldownTicks`.

## TCG Pocket vs official TCG
- **Pocket cards look digital:**
  - no printed border, a thin silver-cyan rim and rounder corners (in hand, in frames and in slots);
  - a faint moving holographic sweep on every Pocket card, stronger on rares;
  - a small cyan "POCKET" tag on the card icon in inventories;
  - in original art mode, a digital frame and the Pocket rarity symbols (diamonds, stars, shiny stars, crown).

  Official cards keep the printed look.
- **Zoom, duel and pack-opening screens** show the same difference, and big cards carry a format pill: a cyan
  "POCKET" or a gold "TCG".
- **Pocket packs** without a downloaded photo get their own wrapper: taller and slimmer, smooth sealed ends, rounded
  corners, a glossy cyan and violet foil, the set code in a big diamond, the set name and a "POCKET" ribbon. In the pack
  picker and the opening screen they shimmer and show the POCKET pill.
- **Tooltips** name the format on every card, pack and product: "TCG Pocket" (cyan, with the rarity symbols),
  "Official TCG", "Official TCG booster pack" or "Official TCG product" (gold).

## Redrawn basic Energy packs
- The Scarlet & Violet Energy and Mega Evolution Energy packs no longer show a photo full of whole cards. They show the
  eight basic Energy symbols as round logos (grass leaf, fire flame, water drop, lightning bolt, psychic eye, fighting
  fist, darkness moon, metal gear) in a ring around an ENERGY emblem, on a navy-to-teal foil with the series band.
- They are always drawn by the game (in both art modes), so nothing is downloaded for them. The basic Energy cards in
  original art mode use the same symbols.

## Only booster packs open like packs
- **Trainer kits** unbox into their whole deck list, with a chat summary of the best cards.
- **Promo products** give one sleeved promo card.
- **Basic Energy sets** give a bundle of 10 Energy cards.
- Each unboxing shows a toast, and hovering the item tells you what is inside. The pack-opening screen lists real
  booster packs only. Stolen ("hot") products can't be unboxed.

## 3D models
- **New booster box design.** The repeated tiled pattern is gone. Boxes now have:
  - a clean two-tone print in the set colour and a diagonal foil band;
  - a framed fan of three packs (or the official box photo when that art option is on);
  - a set-name plate, a series plate and a gold "36 BOOSTER PACKS" ribbon;
  - a barcode with an age rating on the side; the sides carry the pack art and the set name running vertically.
- **Better lid and opening.** The lid has real thickness, a rounded bevel, a seal on top and a
  "PERFORATED · PULL HERE" tear strip. Opened boxes show the inner lining, a corrugated rim and two dust flaps. The
  shrink wrap has pinched corners, a back seam and a moving shine.
- **TCG Pocket sets get a "digital crate":** a glass case on a dark plinth with glowing cyan and violet edges, a light
  beam and a floating, turning hologram of the pack. When it opens, the glass top lifts and fades.
- **3D trainer kits and promos.** Trainer kits and theme decks are 3D tuck boxes with the pack art in a cover window,
  the kit name and a "READY-TO-PLAY DECK · N CARDS" band; opened kits show the flap up and the deck inside. Promos are a
  blister card with a hang hole, a sleeved card in a clear shell and a gold PROMO starburst. Shop displays show them
  in 3D too.
- **3D item models** for 23 items that were flat icons: mystery box, 6- and 12-pack sealed cases, premium pack, local
  exclusive pack, pack vault, collector's vault, badge case, league medal, ultimate crown, Closing Bell, the three
  prefab shops, giant card statue, hall of fame statue, the three scratch cards, loyalty card, membership card, and
  rolled scroll maps for the tower and the gym.

## Shop droppings can be turned off
- Each shop's status window (right-click the shop block, Staff tab) has a **"Droppings: On / Off"** button for the
  owner and partners. Off removes the current droppings, no new ones appear, they stop lowering cleanliness and adding
  smell, and customers stop complaining.
- Operators (and the single-player host) also get a **"Droppings (server)"** switch in Mod options that turns them off
  for every shop (`poopEnabled` in `config/tcgshop-clean.json`).

## Counterfeit cards only at Netherite
- Counterfeit sellers now only visit owners who own a **Netherite shop** (`counterfeitNetheriteOnly` in
  `config/tcgshop-staff.json`, on by default; it replaces the late-game rule).
- **You are warned before your first Netherite upgrade:**
  - the upgrade button in the shop status window and in the phone shows a red warning and needs a second click;
  - a Netherite core needs a second right-click within 10 seconds;
  - the chat upgrade offer carries the warning;
  - after the upgrade, a chat line reminds you that counterfeiters can now come. A Card Expert catches them before you buy.

## Fixes in this release
- Trainer kits, promo sets and energy bundles now cost at least what they unbox into (a kit = its whole card list,
  a promo = one promo, an energy bundle = 10 cards), so buying and unboxing them is no longer a money loop or a loss.
- Catch cards follow the 1% rule everywhere: a species with only cards worth 20,000+ gives one on the 1% roll and
  nothing otherwise, and shiny captures use the same 1% by default (`catchCardShinyMult` = 1).
- Professor calls are no longer lost when a bigger call arrives first: a progress or Hard Mode call waits its turn
  behind a chapter call and rings afterwards.
- Hard Mode gyms: `/tcgshop reload` applies a new `bagFullRestores` at once and retries leaders that failed; no
  warning is logged without the Cobbleverse trainer datapack while Hard Mode is off, and `/tcghardgyms status` says
  when that datapack is missing. The Sinnoh leaders keep their original RCT identity in Hard Mode.
- Faster rendering of booster boxes, trainer kits and TCG Pocket cards in inventories and on far shelves.
