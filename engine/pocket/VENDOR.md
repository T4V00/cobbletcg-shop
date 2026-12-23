# 2.1.0: TCG Pocket changes to the vendored twinleaf.gg engine

The duel engine is twinleaf.gg (MIT), vendored at `_addon-dev/vendor/twinleafgg/ptcg-server` as its own git repo
(NOT tracked by the tcgshop repo). The Pocket format needs a few engine hooks; they are kept as a patch here so the
vendor tree can be re-created or updated.

- Base commit: `d3d7a00` (`fix(replays): Replay Animations`)
- Patch: `engine/pocket/twinleaf_pocket.patch` (made with `git -C ../vendor/twinleafgg diff`)

## Re-apply

```sh
cd _addon-dev/vendor/twinleafgg
git checkout d3d7a00            # or a newer upstream commit
git apply --check ../../tcgshop/engine/pocket/twinleaf_pocket.patch
git apply ../../tcgshop/engine/pocket/twinleaf_pocket.patch
cd ../../tcgshop/engine && node build.js && node pocket_test.js && node test.js 5 && node formats_test.js
```

On a newer upstream commit use `git apply -3` and fix conflicts by hand; every hunk is small and marked `2.1.0:`.
Do not commit inside the vendor repo.

## Rule: everything is gated

Every change checks `state.gameSettings.format === Format.POCKET` (or `rules.turnLimit`, which is 0 by default).
Paper formats (Standard, Expanded, Unlimited, GLC, Retro) behave exactly as before.

## Files

| File | Change |
|---|---|
| `src/game/store/card/card-types.ts` | `Format.POCKET` appended after `PRE_RELEASE` (no renumbering) |
| `src/game/store/state/player.ts` | `zoneTypes`, `zoneEnergy`, `zoneNext`, `zoneSeed`, `rollZone()` (seeded xorshift32) |
| `src/game/store/state/rules.ts` | `turnLimit` (0 = off; Pocket 30) |
| `src/game/store/actions/game-actions.ts` | `AttachZoneEnergyAction` (`ATTACH_ZONE_ENERGY`) |
| `src/game/store/reducers/player-turn-reducer.ts` | zone attach reducer; `pocketZoneEnergyTemplate`, `pocketZoneEnergyCard`, `pocketAttachZoneCard` |
| `src/game/store/reducers/setup-reducer.ts` | `PocketPointCard`, `isPocketState`; opening hand 5 with a guaranteed Basic (no mulligans); bench 3; 3 point slots holding point markers; setup max 4 Pokemon |
| `src/game/store/reducers/play-card-reducer.ts` | Supporters allowed on turn 1 in Pocket |
| `src/game/store/prefabs/trainer-prefabs.ts` | `CAN_PLAY_TRAINER_CARD`: Supporters playable on turn 1 in Pocket (playable-card hints) |
| `src/game/store/pokemon-evolution.ts` | the `"<evolvesFrom> "` name-prefix rule is skipped for Pocket set ids (Raichu cannot evolve from Pikachu ex) |
| `src/game/store/effect-reducers/check-effect.ts` | Pocket points (KO 1 / ex 2 / Mega 3 empty point slots, no prompt); both win at once = draw; bench size 3 |
| `src/game/store/effect-reducers/game-effect.ts` | Pocket confusion (tails = attack fails, no self-damage) |
| `src/game/store/effect-reducers/game-phase-effect.ts` | turn limit draw; Energy Zone roll at turn start (none for the first player's turn 1); no deck-out loss; draw skipped at 10 cards |
| `src/game/cards/deck-analyser.ts` | deck size 20 in Pocket |
| `src/game/game-message.ts` | `POCKET_ZONE_EMPTY`, `POCKET_ZONE_USED`, `LOG_POCKET_*` (appended) |
| `src/simple-bot/simple-tactics/attach-energy-tactic.ts` | SimpleTacticsAi attaches the zone Energy where the energy score gains most |

The rest of the Pocket format lives in the tcgshop repo: `engine/pocket/zone.ts`, `engine/pocket/rules.ts`,
`engine/formats.ts` (pocket format, deck rules, Energy Zone suggestion), `engine/bridge.ts` (match options, view,
actions, deck building), `engine/pro_ai.ts` (zone candidates, `POCKET_WEIGHTS`).
