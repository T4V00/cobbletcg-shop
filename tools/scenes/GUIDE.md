# Writing scenes

One file per owner: `tools/scenes/<owner>.scene`, UTF-8. Check with `python tools/scenes.py <owner>` (prints errors).

## Format

```
# a comment
=== arc1 | English title || Título en español
when: night & !set:foo            (optional; all conditions joined by &)

[start]
{smile} What they say. || Lo que dicen.
[if set:foo] {serious} Only shown if the flag is set. || Solo si...
- What the player answers || Lo que responde -> node_b (trust+2, set:told_name)
- [if spar>=4] A choice that needs history || ... -> node_c (spar+2)
- (Say nothing) || (No decir nada) -> node_d

[node_b]
{thinking} ... || ...
-> node_e

[node_e]
{neutral} ... || ...
text: A text message that arrives after the call. || Un mensaje...
-> end
```

* A node = lines, then EITHER 2-4 choices OR one `-> node` / `-> end`. No loops. Every node reachable.
* Moods: neutral, smile, happy, thinking, serious, flustered.
* `{show:togepi} {smile} text` puts that Pokemon in front of the camera for the line (their own picture is replaced by
  official art of it). Only species in the partner's `mons` list (partners.json). Use it 3-8 times per partner, where it
  makes sense.
* Effects: `trust+n`, `spar+n`, `mischief+n` (n 1-3, may be negative), `set:flag`, `unset:flag`. Flags belong to the
  owner; `story.x` flags are shared and read-only for partners (`story.stance_open`, `story.stance_safe`,
  `story.stance_own`).
* Conditions: `set:flag`, `!set:flag`, `trust>=n` (also spar, mischief), `night`, `morning`, `rain`, `thunder`,
  `has_shop`, `league` (beat a League Champion), `champion` (won the Title Match), `nether`, `the_end`, `tcg_badges>=n`,
  `away>=n` (in-game days since the last talk), `wins>=n` (daily challenges won with them). `!` negates.
* `{player}` = the player's name. Use it rarely.
* Limits: a line is at most 145 characters in EACH language, a choice 90 (aim for 72), a title 34, a text 240. ASCII quotes.

### Scenes an owner needs
| id | what |
|---|---|
| `arc1`..`arc5` | the partner's own story, in order. Each at a deeper bond stage. |
| `route_trust`, `route_spar`, `route_mischief` | between arc4 and arc5; a player only ever sees ONE. Must feel like three different friendships. |
| `m_<name>` x6 | moments: 7-14 lines, once each, any stage. At least two use `when:`. |

arc and route scenes: 22-34 spoken lines over all branches, at least two real forks (different nodes, not the same
reply reworded), at least two different endings that `set:` something a LATER scene reads with `[if set:...]`.

### Quiz, favours, banter
```
=== quiz
? Question || Pregunta
+ Right answer || Correcta
- Wrong || Incorrecta          (exactly three wrong)

=== favours
@ catch_type ghost 3
ask: Why they want it, in their words || ...
done: What they say afterwards || ...

=== banter
win: ... || ...                 (3 each: win, lose, start)
```
* Quiz: 10 questions. At least 6 can only be answered by someone who listened in the scenes (or read their texts); the
  rest are about their field or canon life. Answers at most 40 characters; the question 110.
* Favours: exactly 5, from easy to hard. Kinds: `catch_type <type> <n>`, `duel_wins <n>` (card duels),
  `battle_wins <n>` (Pokemon battles), `sell <n>` (cards sold in a shop), `open_packs <n>`, `grade <n>` (cards graded).
  ask/done at most 145 characters.
* Banter: remarks around the daily puzzle. `start` before, `win` / `lose` after.

## How to write them

The player told us the old dialogue was short, clichéd, made by a machine, always the same answers, and won hearts by
saying "X is the best!". So:

1. **They have a life that continues without the player.** Decide first: what does this person want right now, what are
   they avoiding, what are they wrong about, who else is in their life. The arc is ONE ongoing concrete situation (a
   gym inspection, a rented room, a letter not answered, a Pokemon that stopped eating), not five talks about feelings.
2. **Subtext.** People talk about the boiler when they mean the brother. Do not name the feeling. Never let anyone
   explain the lesson.
3. **Choices are positions, not compliments.** Each is something a reasonable person would say, and costs something:
   push or let it go, tell your own truth or joke, take their side or the other person's, keep a secret or not. If one
   option is obviously "the nice one", rewrite all of them. Agreeing with everything should get a player nowhere:
   sometimes a flattering or safe answer is trust-1. Disagreement well put is often spar+2.
4. **Consequences come back.** They quote what the player said two scenes ago; a joke becomes a running joke; a promise
   is checked on.
5. **They can be wrong, petty, busy, funny.** They may hang up. They may ring about something trivial.
6. **It is a VIDEO CALL.** Nobody can touch, hand over, sit next to, walk with, smell or meet at. They can show things to
   the camera, move the phone, have bad signal, be interrupted by someone off screen, share a photo, send a text. They
   can see only what the player's camera would show. Not every call should mention the call.
7. **Canon.** Personality, region, team, relatives and history must fit the games. Invent small private things around
   canon, not against it. The world here: trainers, a card game everybody plays, the player runs a card shop.
8. **Friendship.** Never romance, flirting or anything that could read as it, for anyone, at any route. Many of these
   people are children or teenagers.
9. **Voice.** A reader should know who is speaking with the name hidden. Give each a rhythm, things they notice, words
   they'd never use. No catchphrase in every scene.

Avoid: opening with "Hey" / the player's name / "Got a minute?"; closing on a wise sentence; "That means a lot",
"I needed that", "Thanks for listening", "You're a good friend", "Funny, isn't it", "Not X. Y." pairs; lists of three;
rhetorical questions; em dashes; explaining jokes; every line the same length; starting every scene with weather;
everyone being gentle and wistful. Spanish is written as Spanish, not translated word by word: jokes may change.

### A short example (tone and mechanics; do not imitate its content)
```
=== m_cable | The Cable || El cable
[start]
{serious} Don't talk. Look at this cable. Tell me what colour it is. || No hables. Mira este cable. Dime de qué color es.
- Blue. || Azul. -> blue
- Green? || ¿Verde? -> green (mischief+1)
- Why are you whispering? || ¿Por qué susurras? -> why (trust+1)

[blue]
{thinking} That's what I said. Surge says green, and Surge installed it. || Eso dije yo. Surge dice que verde, y él lo instaló.
-> call

[green]
{flustered} Oh, wonderful, now there are two of you. || Ah, qué bien, ahora son dos.
-> call

[why]
{neutral} Because he's on the ladder behind me and I have told him I know what I'm doing. || Porque está en la escalera detrás de mí y le dije que sé lo que hago.
- Do you? || ¿Y sabes? -> call (spar+1)
- Pull it. I'll say it was me. || Jálalo. Digo que fui yo. -> pull (mischief+2, set:cable)

[call]
{smile} I'm going to switch it off at the wall like an adult. If I don't text you, send flowers. || Voy a cortarlo desde la pared, como gente adulta. Si no te escribo, manda flores.
text: It was the doorbell. || Era el timbre.
-> end

[pull]
{happy} Three, two... huh. The lights are fine. Why did next door just scream? || Tres, dos... ah. Las luces siguen. ¿Por qué gritaron los de al lado?
-> end
```
