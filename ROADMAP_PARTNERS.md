# Partners: favourite character, personal calls and bond system (proposal)

Status: proposal, nothing implemented. Prototype (local only, holds downloaded art, never commit):
`_addon-dev/companions_proto/partner_calls_prototype.html`.

## 1. The art: as close to official as possible

**Idea:** every popular character already has official illustrations in the card catalog: their Supporter
cards (1,370 Supporters, about 148 named characters, many Special Illustration Rare / Full Art / Trainer
Gallery). The mod's art downloader already fetches those images at runtime from the allow-listed hosts
(tcgdex, pokemontcg.io, ...), only with the player's consent, into `<game>/masterball/art`. Nothing is
bundled in the jar. So:

- **Call video feed:** a 4:3 crop of the character's SIR / Full Art card, drawn with a slow pan, scanlines,
  vignette and the existing call HUD (`CallScreen`). Crop rectangles are data (`partners.json`), per card.
- **Avatar / ringing screen / phone app:** a round face crop of the same card (`Draw.circleTexture`).
- **Moods:** characters with several cards get a different card per mood (Iono has 12, Giovanni 17,
  Cynthia 5...): neutral, happy, thinking, serious, flustered. The call swaps the card when the mood changes.
- **Talking:** no lip-sync is possible on an illustration, so the feed pulses (tiny zoom + bob) while text
  types, plus per-character voice blips (pitch/timbre) like today.
- **Without consent / not downloaded yet:** the picker offers a one-click "Download partner portraits
  (about 60 images, 10 MB)" that queues only those cards at high priority. Until they arrive, the call uses
  a stylised fallback (accent colour, initials, the original pixel professors for the 4 that have one).
- **Copyright stance:** identical to the card art today (runtime download from public card-image hosts,
  opt-in, no re-hosting). Our own text/dialogue is original.

## 2. First phone: choose your partner

- The first time a TCG Phone or Basic Phone is used, a **Partner picker** opens before the intro call
  (replaces the current region-locked professor). Grid of round portraits, filter tabs: Professors / Gym
  Leaders / Champions / Friends. Selecting one plays a short intro line in their voice.
- **Settings -> Partner** (new tab in the phone Settings app) lets you switch at any time. Each character's
  bond is stored separately; only the active partner calls you and earns bond. Former partners
  occasionally text you ("Haven't heard from you in a while...").
- Server-side choice (CallState per player, synced by a C2S payload), so multiplayer works per player.

## 3. Roster (v1 = 12, then +18 in later updates)

Chosen for popularity and for having at least one SIR / Full Art card.

| Group | v1 | Later |
|---|---|---|
| Professors | Oak, Sada, Turo, Magnolia | Rowan (Professor's Research), Kukui, Burnet, Elm |
| Gym Leaders | Iono, Erika, Misty, Morty | Brock, Lt. Surge, Elesa, Nessa, Raihan, Grusha, Gardenia, Skyla |
| Champions / elite | Cynthia, Geeta | Leon, Iris, Giovanni (villain route) |
| Friends / rivals | Penny, Arven | Nemona, Lillie, Marnie, Acerola, N |

## 4. Personalities

Each partner has a personality profile in `partners.json` that drives tone, likes and reactions:

- **voice:** blip pitch, text speed, ring melody, catchphrases (Iono "Ya like jazz? No? Then ya like
  me!"-style original lines, never quoted from the games/anime).
- **traits:** e.g. Iono = hype streamer, Erika = gentle and sleepy, Giovanni = cold businessman (comments
  on profit), Turo = data-driven futurist, Penny = shy gamer, Arven = chef/caring, Geeta = strict mentor.
- **advice:** the existing advice system (stuck objective -> topic) stays; each topic gets per-partner
  line variants, with a generic fallback so missing lines never break a call.
- **reactions:** gym badge won, big sale, god pull, Don Cobbledome passed, long absence, birthday.

## 5. Bond (the mini dating sim)

Bond 0-100 per partner, shown as 5 hearts. Cozy design: no decay, no fail state.

**Earning bond**
- Answer their calls (+1), finish a call without hanging up early (+1).
- **Dialogue choices:** 2-3 replies per call; the reply that fits their personality gives +3, neutral +1,
  a disliked one 0 and a pouty line.
- **Gifts:** give items from the phone ("Send gift"). Each partner has loved / liked / disliked tags
  (Iono: sweets and Electric cards; Arven: food; Erika: flowers and Grass cards; Giovanni: graded slabs and
  money; Penny: Eevee cards and plushies). One gift per day counts.
- **Hangouts (phone "Partner" app, once per in-game day):** pick an activity: cafe chat, pack-opening
  night (they open one with you and react to the pull), practice duel (a TCG duel against their deck),
  shop shift (they boost sales in your shop for a day), photo walk (screenshot frame with their portrait).
- **Shared milestones:** progress objectives, gym badges, Ranking climbs give bond with the active partner.
- **Birthdays:** each partner has a date on the in-game calendar; a call + double bond that day.

**Tiers and rewards**

| Bond | Tier | Reward |
|---|---|---|
| 10 | Acquaintance | Daily check-in calls, their ringtone |
| 25 | Friend | A booster pack every 3 days (from a set themed on them) |
| 45 | Close friend | Partner card sleeve + phone wallpaper (their art crop) + title |
| 65 | Best friend | A sealed box on each bond anniversary; hangout "shop shift" unlocked |
| 85 | Trusted | Special event: they visit your shop in person as a customer NPC |
| 100 | Max bond | **Their full-art card** (the real catalog SIR/Full Art item) as a signed print, plus a pack every week forever |

"Signed" = a print variant component on the card item that overlays a gold signature and "To <player>"
in the binder/zoom view; it keeps the normal market value plus a premium, and is not sellable to NPCs.

## 6. Data and code plan

- `data/tcgshop/partners/partners.json`: id, name key, group, region, accent, cards (card key + video crop
  + face centre + mood), voice, traits, gift tags, birthday, reward set.
- `calls/Partners.java` (registry + selection), `CallState` gains `partner`, `bond{id->pts}`,
  `bondDay`, `giftDay`, `hangoutDay`, rewards claimed. Migration: existing players keep calls working with
  their region professor until they open the picker.
- Client: `client/partners/PartnerPortrait` (official crop + fallback), `PartnerPickerScreen`,
  Settings tab "Partner", phone app "Partner" (bond hearts, gift, hangout).
- `CallScreen` / `IncomingCallScreen` / `RingBanner` / `ProfessorApp` switch from `CallArt` sprite sheets
  to `PartnerPortrait` (the 4 pixel professors stay as fallback).
- Lang: every partner line in en_us + es_es (Spanish only in es_es).
- Selftests: partners.json schema, every card key exists, crops inside the image, lang keys for every
  partner/topic, bond tier math, reward idempotence, migration.

## 7. Phases

1. Partner data + picker + Settings tab + portraits from official art (with download prompt + fallback).
2. Per-partner voice and advice lines for the v1 roster (12 x about 40 lines x 2 languages).
3. Bond: choices in calls, gifts, tiers, rewards (packs, sleeve, wallpaper, title).
4. Hangouts app + max-bond signed card + birthdays + shop visit event.
5. Roster expansion (+18) and polish; full test pass at the end.

## 8. Phase 3 notes (implemented, 2.3.0)

- Code: `partners/Bond` (pure math), `partners/GiftTags` (gift tags + reactions), `partners/PartnerBond` (server:
  call bond, chats, gifts, tier rewards, perks), client `GiftScreen`, `BondHearts`, Settings -> Partner hearts + «Send
  gift», a bond chat step in `CallScreen`, the "partner" phone wallpaper, partner sleeves (`Cosmetics`) and titles
  (`Titles`, key `partner|<id>`). Config (tcgshop-calls.json): `bond`, `bondCheckinDays` (2), `bondPackDays` (3).
- Data: partners.json gains `gifts` (all 32) and `chats` (score arrays, v1 only); `reward` and per-card `quality` are
  parsed. Lang: `tcgshop.pchat.<id>.<n>.{q,r1..r3,x1..x3}`, bond topics `tcgshop.pline.<id>.{daily,gift_*,bond_up}.1`.
- Earning: answer +1, «Goodbye» +1, chat reply 0..3, at most 3 calls per in-game day; one gift a day (5/3/1/0).
- Tiers delivered now: 10 (check-in calls + own ringtone), 25 (themed pack every few days), 45 (sleeve, wallpaper,
  title). 65 / 85 / 100 are announced but NOT claimed, so phase 4 can deliver them retroactively via `Bond.unclaimed`.
- Left for phase 4/5: hangouts app, signed max-bond card (partner `reward`), anniversary box, shop shift / visit,
  birthdays, the section 4 reactions (big sale, god pull, Don Cobbledome passed, long absence) and former partners
  texting you.

## 9. Phase 4 notes (implemented, 2.3.0)

- Code (server): `partners/Hangouts` (pure rules), `partners/PartnerHangouts` (start / cafe replies / done / pack-night
  pull listener / shop shift multiplier), `partners/PartnerRewards` (tiers 65 / 85 / 100, anniversaries, weekly pack,
  birthday call), `partners/PartnerVisits` (the partner as a shop customer NPC), `partners/PartnerSigned` (signed
  max-bond print), `partners/PartnerCalendar` (in-game calendar), `partners/Expressions` (picture rotation),
  `partners/FanArtMeta` (fan art sidecar parser). Client: phone app "Partner" (`PartnerApp`), `HangoutScreen` (cafe /
  pack night), `Hangout` (photo walk frame + reactions), `PartnerToast`, `FanArt` (folder loader), `SignedOverlay`.
  Selftest: `PartnersPhase4SelfTest`, run inside the "partners" step.
- Config (tcgshop-calls.json): `hangouts` (true), `shiftArrivalBoost` (0.25), `bondVisitDays` (7), `bondWeeklyDays` (7),
  `signedPremium` (0.5), `calendarDaysPerMonth` (8), `fanArt` (true), `preferFanArt` (false).
- Hangouts: one per in-game day (`hangoutDay`, validated on the server). Cafe (any bond): 2 of the partner's 3 cafe
  prompts, rotating by day; reply scores 0..3 + 1 at the end. Pack night (bond 10+): the first pack opened afterwards
  that day gets a reaction to its most valuable card: loved (it matches a loved gift tag) +5, great (rarity tier 2+) or
  ok +2. Practice duel (25+): `PtcgDuels.startAi(..., Mode.CHALLENGE, level 1, ...)` with deck A of the TCG gym whose
  type is the partner's `deck` (the duel system allows a forced gym deck in its own format); played +3, won +2 more; if
  the duel never starts (outcome -2) the day is given back. Photo walk (any bond): a frame with the partner's live
  portrait, name and in-game date over the HUD; the screenshot key completes it (+2). Shop shift (65+): +3 and customer
  arrivals x (1 + shiftArrivalBoost) in the player's shops for the rest of that in-game day.
- Tier rewards (claimed through `Bond.unclaimed`, so players already past them get them retroactively on the next
  scan): 65 = a sealed booster box of the partner's set now and on every bond anniversary (in-game calendar years since
  the bond's first day) + the shop shift; 85 = the partner visits the shop the player stands in (open, with displays)
  as a customer NPC named after them (arrive / browse / buy lines, never a "regular"), now and every `bondVisitDays`;
  100 = their `reward` card as a SIGNED print (gold signature + "To <player>" on the face in binders / zoom, tooltip
  line, own binder entry, value x (1 + signedPremium), never sold to NPCs: customers, wishes, General Manager and Card
  Artist skip it) + a themed pack now and every `bondWeeklyDays`.
- Birthdays: the calendar has 12 months of `calendarDaysPerMonth` in-game days (day 0 = January 1st); a real birthday
  day is scaled into the shorter month. That day the partner calls (a "checkin" call with arg "birthday" at milestone
  priority, instead of the check-in) and every bond gain counts double (`Bond.birthdayDelta`).
- Expression rotation: `PartnerPortrait.pool(partner, mood)` = every approved + downloaded card of that mood plus the
  fan art of that mood; a new seed per call line / hangout step picks one with `Expressions.pick` (stable for the
  same seed, never the picture shown last when there is another). Every approved card of the active partner is
  requested for download. With zero approved cards it falls back to the legacy professor art / initials as before.
- Data: partners.json v1 partners gain `cafe` (score arrays) and `deck` (TCG gym type); `species:hooh` became
  `species:ho-oh` (GiftTags now allows inner hyphens; a selftest checks every species tag against the species map).
  Cards may carry an optional `illustrator` (credited in a corner when drawn); none is set yet: no illustrator data
  exists locally and nothing is fetched. Lang: `tcgshop.pcafe.<id|generic>.<n>.{q,r1..r3,x1..x3}`, phase 4 topics
  `tcgshop.pline.<id>.<topic>.1` (hangout_*, pull_*, duel_*, birthday, anniversary, visit_*, signed, weekly) and the
  generic fallbacks `tcgshop.hangout.line.<topic>` for partners without their own.

### Fan art slot

The mod never bundles or downloads fan art. Players (or pack makers) put images in:

```
<game dir>/masterball/partner_fanart/<partner id>/
    my_iono.png      PNG, at most 4096 x 4096 px and 8 MB
    my_iono.json     sidecar, REQUIRED (an image without it is skipped)
```

Sidecar:

```json
{
  "artist": "Artist name",            // required, credited as "Art: <artist>" (max 40 chars)
  "url": "https://...",               // optional, http(s) only (kept for reference, never opened by the mod)
  "mood": "happy",                    // optional, one of the partner moods (default neutral)
  "video": [0.0, 0.1, 1.0, 0.56],     // optional 4:3 feed crop [u0, v0, width, height] as image fractions
  "face": [0.5, 0.3, 0.2]             // optional avatar circle [centre u, centre v, radius as a width fraction]
}
```

- The folder name must be a partner id (`iono`, `misty`, ...); up to 32 images per partner; the folder is rescanned
  when its files change (or with «Reload» in the Partner app, which also opens the folder).
- Fan art joins the partner's picture pool (call feed, avatar, hangouts, photo frame) for its mood; `preferFanArt`
  shows only fan art when there is some; `fanArt: false` turns the slot off.
- Whenever fan art is drawn, a small semi-transparent "Art: <artist>" credit is drawn in a corner. Official cards get
  the same credit when partners.json has their `illustrator`.

### Phase 4 TODO / left for phase 5

- Fill `illustrator` for the approved cards (needs a local source; no network lookup by design).
- The section 4 reactions (big sale, god pull, Don Cobbledome, long absence) and former partners texting you. (Done in
  phase 5.)
- Cafe prompts for the 20 non-v1 partners (they use the generic cafe and generic hangout lines for now). (Done in phase 5.)

## 10. Phase 5 notes (implemented, 2.3.0)

- Roster expansion: all 32 partners are flagged `v1` in partners.json, so every one is selectable without `allPartners`
  (the switch now only matters for partners a data pack adds without the flag; the rule itself is
  `Partners.selectableRule`). The 20 new partners got the full v1 data: voice (speed, 6-note ring, topic moods; moods
  without an approved card of that mood were dropped), extended gift lists, 3 bond chats, 3 cafe prompts (scores, some
  with the best reply not first) and a practice duel `deck` (no Grass / Rock / Ground TCG gyms: Gardenia bug, Brock and
  Giovanni fighting, Kukui fire). Lang: 121 keys per new partner (every call / UI / bond / phase 4 line, chats, cafe) in
  en_us + es_es, written per character (Spain Spanish, never gendering the player; Rowan, Geeta and Giovanni use usted).
- Elm and Rowan (legacy pixel professors) now have their own full line set: `PartnerLines.VOICED_PROFS` makes them
  voiced; only Oak keeps the 2.2.0 professor lines (plus his pick / bond / phase 4 / phase 5 lines).
- Picker: layout is the pure `partners/PickerLayout` (portraits 36..68 px, the largest size that shows the biggest
  group, 12 gym leaders, without scrolling; at least 320 x 180 GUI px never scrolls, smaller windows scroll), columns
  spread over the grid width, the current partner is scrolled into view on open, arrows move the selection and Tab /
  Shift+Tab switch groups.
- Section 4 reactions + former partners (`partners/PartnerReactions`, phone messages in the partner's voice, decided on
  the server from server state only, one per topic per in-game day; only a chosen partner texts):
  - `react_sale` (%1$s = amount): a single NPC sale (ShopServer.payFromNpc, owner online or not) of at least
    `reactSaleMin` that beats the owner's best sale (`saleBest`; only players with a calls entry are tracked);
  - `react_god` (%1$s = card name): a pulled card of rarity tier 3 (PullEvents; skipped while a pack night waits for
    that pull, which reacts on its own);
  - `react_don`: passing Don Cobbledome in the Ranking (Ranking.checkClimb, once per player);
  - `react_back`: logging in after `absenceHours` real hours offline (`lastSeenMs`, saved on leave and every 10 min);
  - `former`: every `formerTextDays` in-game days one partner with bond above 0 that is not the active one texts you
    (highest bond first, rotating by day); the timer starts at the first scan and restarts on a partner switch.
  - Lang `tcgshop.pline.<id>.{react_sale,react_god,react_don,react_back,former}.1` for all 32 (they are bond topics, so
    the existing line checks cover them) + generic fallbacks `tcgshop.preact.generic.<topic>` for partners without the
    v1 flag.
- Professor app: with a partner chosen the title reads "Call <partner>" and the subtitle names them
  (`tcgshop.call.app.title.partner` / `.sub.partner`).
- Config (tcgshop-calls.json): `reactions` (true), `reactSaleMin` (25000), `absenceHours` (72), `formerTexts` (true),
  `formerTextDays` (5). CallState: `rDay` (reaction day per topic), `sBest`, `seen`, `fDay` (older saves: none).
- Selftests: `PartnersSelfTest` now expects 32 v1 partners (31 voiced, all but Oak) and runs `PartnersPhase5SelfTest`
  (roster / group sizes 8-12-5-7 / data / mood art, picker layout at GUI scales 1-4 for 7 window sizes, reaction rules,
  generic reaction + Professor app strings, CallState phase 5 NBT); phase 3 / 4 data and lang checks now cover all 32.
  Not run yet (compile only): the full test pass is due at the end.

### Phase 5 TODO / still open

- Fill `illustrator` for the approved cards (needs a local source; no network lookup by design).
- Full selftest pass (both loaders) and an in-game look at the picker / reaction texts.

## 11. Partner gifts + hard max bond (implemented, 2.3.0)

User request: partners now and then mail you a card of a Pokémon they use, or their badge; cheap unless the bond is at
100; reaching 100 must be very, very hard.

### Data

- partners.json: every partner has `mons` (5-8 signature Pokémon, species ids as in the species map, e.g. `ho-oh`,
  `mr-rime`, `iron-moth`; parsed lower case, `[a-z0-9]+([-_][a-z0-9]+)*`, at most 12, duplicates dropped; a species
  without cards just gives nothing) and the 7 gym leaders with a COBBLEVERSE Badges badge have `badge`
  (`cobbleversebadges:<region>_<name>_badge`, namespace checked in CobbleverseBadges-1.3.jar): Brock (Boulder), Misty
  (Cascade), Lt. Surge (Thunder), Erika (Rainbow), Giovanni (Earth), Morty (Fog), Gardenia (Forest). Everyone else (Iono,
  Elesa, Nessa, Raihan, Grusha, Skyla, champions, professors, friends) has no badge there.
- Progression check: COBBLEVERSE badges do NOT gate anything. RCT level caps and series follow RCT's own defeat records
  (`requiredDefeats`, `rctmod:defeat_count`); the datapacks only use badges as advancement icons and as RCT loot (first
  defeat); `lenientdeath` keeps them on death. So the badge gift does not need a win; `giftBadgeNeedsWin` (default false)
  can still require the tcgshop flag `rctgym:<region>:<leader>` or RCT's defeat record of that leader
  (`PartnerGifts.leaderOf` maps the badge to the RctGyms leader).

### Partner gifts (`partners/PartnerGifts`)

- Every `giftEveryDays` (5) in-game days a roll (`giftChance` 0.6) on ONE player-wide timer (`reactDay["gift:*"]`, like
  the shared pack timer: switching partners cannot farm gifts; the first scan only starts the timer).
- Sender: the active partner at bond `giftMinBond` (25)+; with `giftFormerShare` (0.25) a former partner at that bond
  sends instead (rotating like the former texts); without an eligible active partner only that share sends.
- Card (`pickCard`): one card of the sender's `mons` (`MonTrades.cardsOf`, priced with `PriceService.priceCd`). Below 100:
  priced 1..`giftMaxCd` (4,000), weight 1/sqrt(price + 100) so cheap ones are the common outcome. At 100: uniform among
  cards worth `giftTopMinCd` (20,000)+, else among their `giftTopCount` (5) most valuable. No fitting card = no gift.
- Badge: at bond `giftBadgeBond` (85)+ a gift is the partner's badge instead with `giftBadgeChance` (0.35), once per
  partner (claim key `<id>:badge` in `claimed`, not a tier key); skipped (not claimed) when the item does not exist.
- Delivery: inventory (dropped when full), phone message in the partner's voice (`tcgshop.pline.<id>.gift_card.1`,
  %1$s = card name, all 32; `gift_badge.1`, no args, the 7 badge holders), generic fallbacks
  `tcgshop.pgift.generic.{gift_card,gift_badge}`, an action bar toast (`tcgshop.pgift.card.toast`), a gold chat line for a
  max-bond card (`tcgshop.pgift.card.big`) and for the badge (`tcgshop.pgift.badge.got`).

### Hard bond (`Bond.hardGain`, config `bondHard`, default on)

- Bands: 0-24, 25-44, 45-64, 65-84, 85-94, 95-99. Every positive gain (call answer / goodbye / chat, gift, every
  hangout) is scaled by `bondGainPercent` [100, 75, 50, 35, 25, 20] of the band the bond is in; the part under one point
  carries over (hundredths) to the next gain.
- Daily cap per partner and in-game day, `bondDailyCaps` [6, 4, 3, 2, 1] for the first five bands, counting every gain
  of the day across bands; at 95-99 one point every `bondSlowDays` (2) days. Whole points over the cap are lost.
- Birthdays: gains x2 (as before) and the cap x2 (95-99: one point that day, the slow gate is open).
- Losses are never scaled or capped; existing bond points are kept as they are (no reduction, no ledger = a fresh day).
- Balance (`Bond.daysToMax`, selftest): perfect daily play (3 full calls with the best replies, a loved gift, a cafe
  hangout) = 45 in-game days to 100 (about 5 + 5 + 7 + 10 + 10 + 9 days per band); one call a day = 59; one call and a
  gift every other day = 81 (2-3x for normal play, more for casual play).
- The day ledger lives in `CallState.Entry#reactDay` (keys `bond:day|got|frac|slow:<id>`, `bond:capmsg`), so no new
  CallState field was needed. When the cap cuts a gain the player sees `tcgshop.bond.cap` (or `.slow` at 95+) once per day.
  `PartnerBond.add` now returns the points really applied (gift screen, hangout results, bond toast show those).
- Config `bondHard: false` restores the phase 3 rules.

### Selftests

- `PartnersBondSelfTest` (run by the "partners" step): bands / caps / scale / carry / slow gate / birthday math, the
  ledger, the balance (45-60 days perfect, casual clearly longer), config defaults, gift sender / card pick / badge-once
  rules, the mons (5-8, in the species map) and the 7 expected badges (each an RCT leader's), parser errors, the gift lines
  (en_us + es_es, fit, args, no orphans, parity) and the ledger / timer / badge claim NBT round trip.
- `PartnersSelfTest` accepts the gift topics as partner lines; `PartnersPhase4SelfTest` checks the doubled birthday cap;
  `PartnersPhase5SelfTest` checks the ledger never clashes with the reaction days and older saves keep their points.
