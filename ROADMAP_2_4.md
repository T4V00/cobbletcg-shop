# 2.4.0: "The Number That Never Rang"

Rules for everyone working on this: English in code and docs; every player-facing string in en AND es (Latin American
Spanish: no vosotros; "celular", "computadora"; never gender the player). Java 21, Mojang names, common code has no
loader API. Compile with `./gradlew :neoforge:build :fabric:build -x test --offline -q`. Commit locally on your branch,
never push. Touch only the files your part owns.

**Lang**: do NOT edit `lang/en_us.json` / `es_es.json`. Write `tools/lang_fragments/<part>.json`:
`{"en": {key: text}, "es": {key: text}, "remove": [keys]}`; `python tools/merge_lang.py` merges it. Changing an existing
key's text = give it again in en/es. No orphan or missing keys, equal `%s` counts in both languages.

## 1. Story premise (replaces "Don bought all the cards, go and beat him")

MasterBall Traders Co. was one counter in Celadon, run by two friends: **Wren Halloway**, who lent cards on an honesty
book, and **Domenico Cobbledome**, who did the sums. Eleven years ago card prices fell nine tenths in one week. Eleven
shops closed. Theirs was the twelfth. Wren left without a word. Domenico stayed, signed for every debt, and swore no
counter would fall that way again: he buys stock and sits on it so prices never drop. That is Cobbledome Holdings.
He is not greedy. He is frightened, and he is partly right.

The trading licence is tied to a phone number nobody closed. Prof. Oak, once a regular, rings it every year on the day
the shop shut, only to hear it ring. The number was reissued to the player's phone. This year someone answers.

So whoever holds that number holds Wren's half of the company. The other half is Don's. The founding contract is on a
napkin: "If we ever disagree about what this shop is for, we play for it. Fifteen badges each, or it isn't a match, it's
a robbery."

* **Player's reason**: half a company with a name, and Wren's ledger: unfinished promises to real customers.
* **Question of the story**: should cards be cheap and move, or dear and safe? The player's answers (`story.stance`:
  `open`, `safe`, `own`) are remembered and quoted back. No answer is the right one.
* **Don**: writes to the number believing it is Wren. Each piece of the Holdings the player buys is a shop that fell in
  the crash; he sells because he wants to see if somebody else can carry the weight.
* **Wren**: alive. Texts from an unknown number. Calls once, at the end.
* **Title Match**: the napkin clause. If the player wins, the reserve is released (Fair Market). Don is relieved.

## 2. Scenes (engine: `dev.tcgshop.scene`)

Server-authoritative conversation graphs. Source: `tools/scenes/<owner>.scene` (see `tools/scenes/GUIDE.md`), compiled by
`python tools/scenes.py` to `data/tcgshop/scenes/<owner>.json` + the lang files of the `tcgscenes` namespace. Owners: the
32 partners, `story`, `wholesaler`. Three axes per partner: **trust** (they tell you things), **spar** (they push you and
like being pushed back), **mischief** (you two make things). The strongest axis at stage 3 decides the route. No choice
is marked good or bad. Friendship only, never romance.

## 3. Bond gates (the bond stops at each tier until the work for it is done)

| To pass | Story scenes | Daily challenges won | Quiz | Favours |
|---|---|---|---|---|
| 10 | arc 1 | 1 | | |
| 25 | arc 2 | 4 | | 1 |
| 45 | arc 3 | 9 | 60 % | 2 |
| 65 | arc 4 | 16 | 80 % | 3 |
| 85 | route scene | 25 | 90 % | 4 |
| 99 | arc 5 | 40 | 100 % | 5 |

Daily caps 3/3/2/1/1, slow days 3. After 7 in-game days without contact the bond cools 1 a day, never below the last
passed gate. Existing bond is never lowered; a gate already behind the player counts as passed.

## 4. Partner games (`dev.tcgshop.partners.games`)
One of four puzzles is "today's" per partner and in-game day (server-authoritative, one try per day, free practice):
Who's That (Pokedle-style Pokemon guess with attribute clues), Close-up (card art that zooms out), Higher or Lower
(card prices), Six Letters (word puzzle on Pokemon names). Plus the partner quiz and favours. Each owner's quiz and
favour texts are in its `.scene` file.

API used by the bond gates: `PartnerGames.wins(MinecraftServer, UUID, String partner)`, `.quizBest(...)` (0-100),
`.favours(...)`.

## 5. Phone
Page 1 always holds Market, My Shop, Collection, Messages, Calls. Folders with subfolders. Hubs. "Not unlocked" page.
Silent mode: no calls ring, texts still arrive.

## 6. Goods
Phone and Wholesaler: sealed product, vaults, shop cores, tools. Furniture Seller: every display, decor, machine and
piece of furniture, and the Ground Leveler. Default list: available, price high to low.

## 7. Deliveries
Every order (phone or Wholesaler catalogue ordered by phone) is carried by its own courier Wholesaler after 60 real
seconds. Orders are saved. Nothing paid for is ever lost.

## 8. Pack challengers
Wandering trainers who stake a pack on a Cobblemon battle. Pack value sets their level. Accept or decline.
