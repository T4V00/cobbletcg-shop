# Config and commands

## Keys

| Key | Does |
|---|---|
| **G** | Open the General Binder |
| **Y** | Mod options |
| **U** | Open the Ball Bandolier |
| Not set | Answer a call, show objective details, edit the HUD |

Change them in Options > Controls > MasterBall Traders Co.

## Commands for everybody

| Command | Does |
|---|---|
| `/tcgshop price` | Price of the card in your hand |
| `/tcgshop value` | Value of the cards you carry |
| `/tcgshop guide` | Gives you the Getting Started book |
| `/tcgshop progress` | Your chapter, objectives and next step |
| `/tcgshop call back` | Return a missed call |
| `/tcgtrade <player>` | Trade cards with a player close by |
| `/tcgduel <player>` | Challenge a player to a TCG match |
| `/tcghardgyms status` | Is Hard Mode on, and which leaders you beat |

## Commands for operators

| Command | Does |
|---|---|
| `/tcgshop reload` | Read every config file again and send it to the players |
| `/tcghardgyms on` / `off` | Hard Mode for the Cobbleverse gyms |
| `/tcgshop packhard on` / `off` | Pack Hard Mode (COBBLEVERSE) |
| `/tcgfoes` | Test attackers, patrols and raids |
| `/tcgfolk` | Test neighbors |

Press Tab after a command to see its options.

## Files

They are in `config/` and are created the first time the game starts. Most have a `_help` section that explains every value. After an edit, run `/tcgshop reload`. A file with a mistake is never applied or overwritten.

| File | What it controls |
|---|---|
| `tcgshop.json` | Difficulty, price level, market, starter packs |
| `tcgshop-economy.json` | Item prices, wages, grading, reputation |
| `tcgshop-vanilla-prices.json` | What the Wholesaler pays for vanilla items |
| `tcgshop-foes.json` | Attackers, patrols and raids |
| `tcgshop-folk.json` | Neighbors |
| `tcgshop-plans.json` | Prices of the buildings |
| `tcgshop-story.json` | Story and the final match |
| `tcgshop-calls.json` | Phone calls, partners and bond |
| `tcgshop-partnergames.json` | Daily puzzle, quiz and favors |
| `tcgshop-progress.json` | Objectives and the HUD |
| `tcgshop-phone.json` | Phone tiers and loans |
| `tcgshop-delivery.json` | Couriers |
| `tcgshop-npcshops.json`, `tcgshop-theft.json` | Village shops, guards and stealing |
| `tcgshop-village-events.json` | Tournaments in village shops |
| `tcgshop-gyms.json`, `tcgshop-tower.json` | TCG Gyms and the TCG Tower |
| `tcgshop-hardgyms.json` | Hard Mode gyms |
| `tcgshop-worldloot.json` | Where structures appear, trash cans |
| `tcgshop-cobblemon.json` | Cards from catches, helpers, lures |
| `tcgshop-packchallengers.json` | Pack Challengers |
| `tcgshop-npcs.json`, `tcgshop-visitors.json` | Mayor, Collector, Engineer, visitors |
| `tcgshop-events.json`, `tcgshop-actors.json` | Shop events |
| `tcgshop-clean.json` | Dirt, robot and repeller |
| `tcgshop-casino.json`, `tcgshop-luxury.json`, `tcgshop-lighting.json` | Casino, statues, lights |
| `tcgshop-lategame.json`, `tcgshop-empire.json`, `tcgshop-peak.json`, `tcgshop-park.json`, `tcgshop-staff.json`, `tcgshop-collecting.json`, `tcgshop-compete.json`, `tcgshop-life.json`, `tcgshop-collectors.json` | Late game |
| `tcgshop-social.json` | Trades, gifts, tournaments between players |
| `tcgshop-bandolier.json` | Ball Bandolier |
| `masterball-api.json` | Card art and what recipe viewers show |

### Values people change most

| I want… | File | Value |
|---|---|---|
| Easier or harder economy | `tcgshop.json` | `difficulty`: `easy`, `normal`, `hard` |
| Higher or lower card prices | `tcgshop.json` | `cobbleDollarsPerUsd` |
| Fixed prices | `tcgshop.json` | `marketEnabled`: `false` |
| No raids | `tcgshop-foes.json` | `enabled`: `false` |
| No droppings | `tcgshop-clean.json` | `poopEnabled`: `false` |
| No story | `tcgshop-story.json` | `enabled`: `false` |
| More customers | `tcgshop-economy.json` | `customerDemand` |

### Your own card prices

Real prices come from `data/tcgshop/tcgshop_prices/*.json`, in USD. A datapack can change any of them:

```json
{
  "cards_usd": { "masterball:aradiance/cards/asr001": 5.0 },
  "sealed_usd": { "aradiance": { "pack": 4.0, "box": 150.0, "etb": 60.0 } }
}
```
