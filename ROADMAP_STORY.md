# Story mode, living dialogue, HUD layout, Pack Hard Mode (2.3.0)

User request (2026-12-21): a real story told through the phone. Nothing happens when you craft or buy the phone; the
first time you USE it, Professor Oak explains that the TCG world is dominated by Don Cobbledome and why you must
out-trade him and take his title so everyone can collect at fair prices again. Don is only ever shown as a grey
silhouette with a giant hat. Dialogue must never repeat, never be cliché, personalities subtle and human, answers
that make sense with the mechanics. Everything ties together: shop, TCG duels and gyms, Cobbleverse gyms (Kanto,
Johto, Hoenn, Sinnoh only; the Cobblemon road stays "halfway" until more regions exist), late game, the vanilla
endgame, and the final boss. Partners react to everything and text you when you miss their call. Plus: every HUD
element customizable (size, opacity, position, hidden), a one-click Pack Hard Mode with a restart notice, and a
"what's new" choice for players who played before the story existed.

## 1. The story

### Premise
Ten years ago the card market was a commons: corner shops, kids trading on benches, Oak's lab using card
illustrations as field notes (the artists drew from real sightings; Oak calls the TCG "the most honest Pokédex ever
printed"). Then **Don Cobbledome** arrived. He never played; he *bought*. Print runs before they shipped, the
distributors, the grading houses' backlog, the League's sponsorship. He rebranded the whole thing around his arena,
the **Cobbledome**, and crowned himself **TCG Champion** by sponsoring the title instead of winning it. Packs went
to his vaults as "assets", prices tripled, scalpers became his informal sales force, small shops closed, and a
generation of kids stopped collecting. Nobody has seen his face; the only photo anyone has is a backlit shadow with
an absurd hat, which he now uses as his logo.

Oak's reason to call you: he watched his research archive dry up (cards stopped reaching the people who would care
about them) and he has run out of polite ways to complain. He cannot beat Don with money or lawyers. But a market
can be won back the way Don took it, one counter at a time: a shop that sells fair, earns trust, and gets loud
enough that the League has to let it compete. "He bought the title. You can earn it. That difference is the whole
point."

### Why every system matters (the in-world logic)
| System | Story meaning |
|---|---|
| Your shop, fair prices, sales | Every fair sale is a customer who didn't go to Don's network. Ranking capital = market share. |
| Cobbleverse gym badges (RCT) | Each region's gym leaders are the people kids actually look up to. Their respect = their **endorsement**: your shop becomes the place their region trusts. A region's 8 badges = that region's **distribution license** (narratively: suppliers there start selling to you instead of Don). Elite Four + Champion = the region publicly backs you. |
| TCG gyms (15 badges) | Competitive legitimacy. Don's title can only be challenged by a player the League can't ignore: all 15 TCG badges = **League credentials**. |
| TCG duels, League rating | Proof you play, not just sell. Don never plays: that is his weakness at the end. |
| Catching Pokémon / catch cards | Oak's angle: you're re-linking the cards to the living Pokémon they were drawn from. Shiny catches matter to him personally. |
| Grading | Breaking Don's hold on grading houses: your graded slabs carry weight. |
| Village card shops, village events | The small shops Don squeezed. Winning their events rebuilds the network. |
| Late game (empire, rivalry, buyout) | Don notices you and fights back (rivalry sabotage), then you dismantle him piece by piece (the 6 buyout pieces). |
| Vanilla endgame | Oak: "Don's people say no one has ever done anything he couldn't buy." The Ender Dragon and the Wither are the two things money can't do for you; defeating them is told back to Don by the press as a story he can't own. They unlock story beats and lines (and Don's growing nervousness). |
| Final boss | **The Title Match at the Cobbledome**: once you own the Cobbledome (buyout piece 4) and hold League credentials, Don is forced to defend his title in a real TCG duel, the first match he has ever played in public. Win it and you are TCG Champion; buying his "title" afterwards is no longer needed (the buyout's last piece becomes the formal handover). |
| Ending | **Fair Market**: Don's vaults open, prices across the world relax (a permanent world modifier), scalpers vanish, more kids visit shops. Oak's last call. Then "the road goes on": the Cobblemon journey stays open, "to be continued" when new regions arrive (Unova and later). |

### Acts (built on the existing 6 chapters, re-framed; existing objectives kept so saves don't break)
- **Prologue: The Shadow on the Hat** (first phone use): Oak's call + Don silhouette cinematic, then partner pick ("I'm
  an old man with a lab to run; someone younger should keep you company on the road").
- **Act I: A Fair Counter** (Ch1 first_steps + Ch2 shopkeeper): open, first sales, Brock. Don hasn't noticed you.
- **Act II: Word of Mouth** (Ch3 trainer_duelist + Ch4 rising_business): duels, grading, Kanto complete (Kanto
  backs you), first TCG badges. A first anonymous message from "the Cobbledome" (a polite warning).
- **Act III: Four Regions** (Ch5 champion_path): Johto, Hoenn, Sinnoh; each region's Champion beaten = public backing;
  8+ TCG badges; village events. Don's scalpers get more aggressive (rivalry heat begins in story framing).
- **Act IV: The Long Game** (Ch6 legend, late game): late game, the buyout pieces, rivalry sabotage, Ender Dragon,
  Wither, all 15 TCG badges.
- **Finale: Title Match** (new): duel Don at the Cobbledome Arena (new boss duel, Don's deck = an expensive, joyless
  "investment" deck; he plays scripted-greedy). Win = TCG Champion.
- **Epilogue: Fair Market** + the open road.

New tracked milestones (flags/metrics): Elite Four and Champion of each region (RCT ids exist: kanto_champion_blue,
johto_champion_lance, hoenn_champion_rocco, sinnoh_champion_camilla), Ender Dragon killed, Wither killed, first
visit to the End/Nether, title match won, Fair Market active.

### Don Cobbledome presentation
Never a face. A grey/black silhouette with a giant hat (drawn procedurally / generated PNG from vector shapes; no AI
art), used in: the prologue cinematic, his messages (phone contact "Cobbledome Holdings", avatar = the silhouette),
the ranking row, the rivalry notices and the finale duel. He writes short, cold, polite messages; never shouts.

## 2. Story on/off and players from older versions
- New players: phone first use → prologue → partner pick → story ON.
- Players who already had progress (any chapter progress, a shop, a phone, or the old intro call) and no story flag:
  the first phone open after updating shows **What's New** (a short tour of 2.3.0) and a choice:
  1. **Start the story**: prologue (adapted: "you've already been doing this; I should have called sooner"), partner
     pick, story ON; chapters already done are recognised (no reward re-payment), Oak summarises where you stand.
  2. **Keep playing without it**: story OFF. No prologue, no story calls, no partner calls/picker/hangouts, objectives
     HUD shows the same objectives with neutral wording, generic professor tips stay available from the Professor app
     only if the player calls. Everything else in the update works. Settings > Story lets them turn it on later
     (then the prologue plays next phone open).
- Dedicated server: per player.

## 2b. Framing rule: every conversation is a VIDEO CALL
User (2026-12-21): conversations happen over video call, never in person. All lines, story beats and interactions
assume a screen between you: they see you and a bit of your shop through the camera, you see their room / gym / lab
/ wherever they are (that is where subtle details live: background noises, someone walking past, bad signal in a
cave, Iris's branch creaking). Hangouts become video-call activities (opening packs while they watch, a duel played
online, a "photo" = a screenshot of the call, a coffee each on your own side of the screen, keeping you company on
camera during a shop shift). Texts are phone messages. The tier-85 shop visit is the one in-person event and must be
framed as special ("I'm finally coming over in person").

## 3. Living dialogue
- **No repeats**: every topic gets many variants; a per-player "seen" set picks unseen lines first and only recycles
  after all were heard (and never the same line twice in a row). Multi-line topics are variant *sets*.
- **Context-aware**: lines can require conditions (act, region progress, recent event, bond tier, time of day, weather,
  money band, story on/off) so answers make sense.
- **Reactions**: partners react to: each Cobbleverse gym badge (by leader, with personal relationships: Misty on
  beating Brock...), each region completed, Elite Four/Champions, each TCG badge, chapters, big sales, god pulls,
  shiny catches, graded 10s, village event wins, late-game milestones, buyout pieces, rivalry attacks, Ender
  Dragon, Wither, the finale, Fair Market. Calls for big moments, texts for small ones.
- **Missed calls**: if you don't answer, the caller texts you something in character (varied), and story calls stay
  pending until heard ("Call back").
- Style: human, specific, understated; traits shown sideways (Iris never says "I'm in a tree"; she mentions a branch
  creaking or Axew falling asleep on her lap). No catchphrases as filler, no forced puns, no generic cheering.

### 3a. The engine as built (phase 3)
- **Keys.** Variant 1 keeps the old key `tcgshop.pline.<partner>.<topic>.<n>`; more variants are
  `tcgshop.pline.<partner>.<topic>~<v>.<n>` (v = 2..56); conditional ones `tcgshop.pline.<partner>.<topic>@<tag>[@<tag>]~<v>.<n>`
  (tags first, the number last, v unique inside the topic). n = the consecutive lines of one variant. The same suffixes
  work on the generic families without line numbers (`tcgshop.preact.generic.<topic>~2`, `tcgshop.hangout.line.<topic>~2`,
  `tcgshop.pgift.generic.<topic>~2`) and on the professor script lines (`tcgshop.call.s.<script>~2.<n>`).
- **Selection** (`partners/LineVariants`, `partners/Dialogue`): always on the server (the jar's en_us key set). Eligible =
  every tag of the variant is in the context. Unheard tagged-eligible variants first, then unheard untagged ones; never
  the same variant twice in a row; once all eligible ones were heard the topic's record resets (still avoiding the last).
  Deterministic per player (seeded by player + family + record). Record: one long per family in `CallState.Entry#heard`
  (bits = heard variants, high bits = the last one). Calls carry the picks in the ring context (`ctx.lv`: greet / body /
  bye / ask bases + the bond chat index, also chosen without repeats); texts, gift reactions and hangout toasts carry the
  chosen key.
- **Context tags**: `day` `night` `rain` `thunder` `overworld` `nether` `end` `underground`; `story_on` `story_off`
  `act1`..`act6` (6 = epilogue) `champion` `fair_market` `lategame`; `bond_low` (0-24) `bond_mid` (25-64) `bond_high`
  (65-99) `bond_max` (100); `broke` (< 5,000 CD) `rich` (5M+) `tycoon` (1B+); `hard` (Hard Gyms on); `kanto` `johto`
  `hoenn` `sinnoh` (the region being worked on); event tags: `declined` (missed_call after a declined call), `first` /
  `again` (react_shiny, react_shiny_card, react_titlematch_lost).
- **Reactions bus** (`PartnerReactions.react`): topics most specific first, own lines then generic; CALL (a short "react"
  call only when nothing else rings or waits, `reactCallsPerDay` 1), CALL_WAIT (queues behind Oak's story call), TEXT.
  Repeatable events: once per topic per in-game day and `reactTextsPerDay` 3. One-time milestones always go out, spaced
  `reactGapSeconds` 90 apart (small runtime queue). Hooks: HardGyms (each Cobbleverse badge except the first and a
  region's eighth, which have their own calls; Elite Four), Story.scan reaction beats `pr:*` (acts 1-4, Nether, End, each
  region's Champion, late game, Don's 6 buyout pieces, Ender Dragon, Wither, Title Match won, Fair Market; baselined
  silently for existing saves), GymMatch (TCG badges), CatchCards (shiny captures), GradingService (Grade 10), VillageEvents
  (wins after the first), DonRivalry (each sabotage that hits), TitleMatch (losses). The region-complete call prefers
  `react_region_<region>` over `region_complete`.
- **Missed calls**: a missed / declined partner call (and Oak's story calls) leaves the caller's own `missed_call` text
  (tag `declined` when declined) on the Call back card; missed story calls stay pending and ring again every
  `storyRetryMinutes` (30) until heard.
- **Hangouts are video calls**: the hangout screen and the screenshot frame show a blinking "Video call" badge on the
  partner's feed; the UI strings say coffee call / pack night on camera / online duel / call screenshot / shift on camera.
  The tier-85 shop visit is the one in-person event.
- **Writing spec** for the writers: the topic list, args, lines per variant, useful tags and variant targets (see the
  phase 4 brief). Selftests: `dialogue` (engine + generic/optional lang) and `partners` (every partner key: grammar,
  known topic/tags, lines per variant, unique variant numbers, fit, args; variant 1 line 1 of every required topic).

## 4. HUD layout
Every HUD element gets: shown/hidden, scale, opacity, anchor (9 points), x/y offset, and is draggable in one shared
layout editor (extends HudEditScreen) with a detailed list in Mod Options > HUD. Elements: objectives, ring banner,
partner toast, hangout frame, Manager Goggles panel, progress/advancement toasts, speech bubbles (scale/opacity),
controller highlight. Reset per element and all. Client-only config `tcgshop-hud.json` (migrates the progress HUD
values).

## 5. Pack Hard Mode (one click)
Mod Options > Pack Hard Mode (singleplayer / host only; a /tcgshop packhard command for dedicated servers):
- Disables the pack's softeners: moves "COBBLEVERSE - No Hunger" and "COBBLEVERSE - No Ender Dragon" datapacks out
  of `datapacks/` into `datapacks/_disabled_by_masterball/` (and back when turned off), empties the MobsBeGone
  blacklist if that mod is present (keeping a backup), lenientdeath item preservation off, forgivingvoid off.
- Turns on: Fight or Flight aggression, Cobblemon playerDamagePokemon, tcgshop Hard Gyms (2v2), vanilla difficulty
  Hard for the world.
- Every change is recorded with the previous value in `config/tcgshop-packhard.json` so turning it off restores
  exactly what was there. Shows a confirmation and a "restart the game for the changes to apply" notice.
- Named "Pack Hard Mode" to avoid clashing with the existing economy `difficulty`.

## 6. Phases
1. Story core: StoryState, phone first-use trigger (no more 180 s intro), prologue cinematic + Don silhouette,
   What's New / opt-in for old saves, story on/off everywhere, Settings > Story.
2. Story structure: act framing of chapters, new milestones (E4/Champions, End, Dragon, Wither), finale Title Match
   duel vs Don, Fair Market world modifier, epilogue + "to be continued".
3. Dialogue engine: variants + no-repeat + conditions; reactions bus for all events; missed-call texts.
4. Writing: all partners × all topics, many variants, en + es (Latin American); Oak's story calls; Don's messages.
5. HUD layout system.
6. Pack Hard Mode.
7. Review, build both loaders, commit, install.
