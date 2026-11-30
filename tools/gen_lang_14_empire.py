#!/usr/bin/env python3
"""1.3 C2 Empire systems (en_us + es_es): franchises, buying out Don Cobbledome, village vending machines, distribution
contracts, prestige, noble titles and trillionaire milestones (FEATURES_1_3.md items 1, 2, 3, 4, 5, 39, 71).

What each text describes, and where the code does it (default values from config/tcgshop-empire.json, EmpireConfig;
unlock prices from tcgshop-lategame.json empireUnlockPrices):
  * tcgshop.empire.sys.*: the hub cards / descriptions of the systems registered in LateGame.registerSystems.
  * tcgshop.franchise.*: lategame/franchise/Franchises + client/FranchisePanel. Five location tiers; daily
    (in-game day) income = base x manager efficiency x price policy x level x random swing (policy volatility) x Empire
    bonus - manager wage, into the branch till (never below 0, capped at franchiseTillDays of base x level). New branch:
    level 1, Fair policy, trainee. Policy change free; manager change costs franchiseHireDays days of wage; upgrade to
    L+1 costs price x franchiseUpgradeCost x L; selling pays franchiseSellRefund of price + upgrades plus the till.
    Ranking capital: sale value + tills; the Ranking shows the count (RankingApp, Ranking.send "franchises"/"fr").
  * tcgshop.buyout.*: lategame/buyout/DonBuyout. Six pieces in order with their bonuses; the last one crowns the
    player (#1 of the Ranking for good: Ranking.table) and adds the noble title "Don of the TCG". buyoutAssetShare (50%)
    of the money paid counts in the capital. The Cobbledome piece multiplies the shops' arrival chance (ShopLife).
  * tcgshop.vending.* and block.tcgshop.vending_machine: lategame/vending. Bought in the Empire app as an item, placed
    only in a village (structure area or vendingVillagersInstead villagers within 32 blocks); owner: right-click with
    packs/boxes loads, empty hand collects (and shows the status), sneak + empty hand takes a stack back; other players:
    first right-click shows a random item and its price, a second one within 5 s buys it. Sales once a minute only while
    the owner is away (offline, other dimension, or farther than vendingAwayDistance = 48 blocks); break-ins once per
    in-game day (security level; none while empty or unplaced), taking 20% of the stock and 30% of the uncollected
    earnings; phone message. A linked item only places for the machine's owner (err.not_owner).
  * tcgshop.contract.*: lategame/contracts/Contracts. Daily offers (two from ranks 2-10, the rest from 11-100), fee,
    daily income and stock fixed when signed; display stock (EmpireKit.stockValue) covers contracts in signing order;
    uncovered = no pay + a strike; contractMaxStrikes = cancelled; contractDays long; phone messages when they end.
  * tcgshop.prestige.*: lategame/prestige/Prestige. Requirement = franchise investment + running contract fees; the
    sale pays prestigeSaleShare of the franchise investment + tills, then the fee; franchises and contracts are removed;
    vending machines, buyout pieces, titles and milestones are kept; +prestigeIncomeBonus Empire income per level and a
    rank title shown in the badge line.
  * tcgshop.noble.*: lategame/nobility. Titles bought in order; the shown one is drawn above the player's name
    (PlayerEntityRendererMixin + NobleClient) with the prestige rank and the milestone badge.
  * tcgshop.milestone.* and the trophy items: lategame/milestones. Checked on every Ranking refresh whether or not the
    system is unlocked; once per milestone: announcement, fireworks, trophy (inventory or dropped), badge. The panel can
    hide the badge and replace each trophy once for 0.1% of the milestone capital (refused while a copy is in the
    inventory or ender chest).
Merges the keys below into en_us.json / es_es.json, keeping the files' line endings.
Usage: python tools/gen_lang_14_empire.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common/src/main/resources/assets/tcgshop/lang"

EN = {
    # ---------------------------------------------------------------- shared
    "tcgshop.empire.kit.again": "Click again: %s",
    "tcgshop.empire.kit.sure": "Click again to confirm",
    "tcgshop.msg.sender.empire": "Your Empire",
    "tcgshop.rank.part.franchises": "Franchises",
    # %1$s = shop line, %2$s = franchises
    "tcgshop.rank.shop_franchises": "%1$s · %2$s franchises",

    # ---------------------------------------------------------------- hub cards
    "tcgshop.empire.sys.franchises.name": "Franchises",
    "tcgshop.empire.sys.franchises.desc": "NPC-run branch shops that earn every day",
    "tcgshop.empire.sys.franchises.info": "Buy branch shops in the towns of the TCG world, run by an NPC manager (they have no building). Every in-game day each branch earns its location's base income × its manager × its price policy × its level, minus the manager's wage, into its till; the till holds a limited number of days, so collect it from here. Upgrade branches, change their price policy for free and their manager for a hiring fee; selling a branch returns part of what you invested plus its till. Your branches count in your Ranking capital and the Ranking shows how many you own.",
    "tcgshop.empire.sys.buyout.name": "Buy out Don Cobbledome",
    "tcgshop.empire.sys.buyout.desc": "Buy his empire piece by piece and take the #1 spot",
    "tcgshop.empire.sys.buyout.info": "Don Cobbledome, the #1 of the Ranking, can be bought out piece by piece, in order: his corner shops, the wholesale warehouse, his distribution network, the Cobbledome, his media empire and finally his title. Each piece costs billions (or trillions) and gives a permanent bonus, and part of what you pay counts in your Ranking capital. With the last piece you become the #1 of the Ranking for good, whatever your capital, and get the noble title \"Don of the TCG\".",
    "tcgshop.empire.sys.vending.name": "Vending machines",
    "tcgshop.empire.sys.vending.desc": "Village machines that sell your packs while you're away",
    "tcgshop.empire.sys.vending.info": "Buy card vending machines and place them in villages. Load them with sealed packs and booster boxes; while you are away (offline, in another dimension or far from the machine) villagers buy from them at the market price × your markup, and other players can buy from them too. Upgrade each machine's capacity, security (fewer break-ins) and looks (more sales and a new look), and collect the earnings at the machine or from here.",
    "tcgshop.empire.sys.contracts.name": "Distribution contracts",
    "tcgshop.empire.sys.contracts.desc": "Daily income from the Ranking's shops for keeping stock",
    "tcgshop.empire.sys.contracts.info": "Sign distribution contracts with the shops of the Ranking. You pay a signing fee; for the length of the contract the partner pays you a daily income every in-game day your display stock (the market value of what is on the displays of your active shops) covers the stock it asks for. Bigger partners pay more and ask for more. New offers every day.",
    "tcgshop.empire.sys.prestige.name": "Prestige",
    "tcgshop.empire.sys.prestige.desc": "Sell your empire for a permanent bonus and a title",
    "tcgshop.empire.sys.prestige.info": "When your empire is big enough you can sell it: your franchises are sold for part of what you invested and your contracts end, and you pay a prestige fee. In exchange you get a permanent bonus on all Empire income and a prestige rank shown above your name. Vending machines, Don Cobbledome pieces, noble titles and milestones are kept. Each prestige needs a bigger empire and costs more.",
    "tcgshop.empire.sys.nobles.name": "Noble titles",
    "tcgshop.empire.sys.nobles.desc": "Baron, Count, Duke... shown above your name",
    "tcgshop.empire.sys.nobles.info": "Buy noble titles, in order: Baron, Viscount, Count, Marquis, Duke, Archduke and Emperor of the TCG, each one costing billions more. The title you choose is shown above your name to every player, together with your prestige rank and your trillionaire badge. Every title bought is announced to the server.",
    "tcgshop.empire.sys.milestones.name": "Trillionaire milestones",
    "tcgshop.empire.sys.milestones.desc": "1T, 10T and 100T: trophies, badges and fame",
    "tcgshop.empire.sys.milestones.info": "Reach a Ranking capital of 1, 10 and 100 trillion. The first time you reach each one you get a server announcement, fireworks, a trophy and a badge (◆) next to your name, whether or not this is unlocked. Unlocking it shows your progress, lets you hide the badge and replace a lost trophy once (only when it is no longer in your inventory or ender chest).",

    # ---------------------------------------------------------------- franchises
    "tcgshop.franchise.loc.0": "Village kiosk",
    "tcgshop.franchise.loc.1": "Town street shop",
    "tcgshop.franchise.loc.2": "City mall store",
    "tcgshop.franchise.loc.3": "Capital flagship",
    "tcgshop.franchise.loc.4": "Global megastore",
    "tcgshop.franchise.mgr.0": "Trainee",
    "tcgshop.franchise.mgr.1": "Veteran",
    "tcgshop.franchise.mgr.2": "Star",
    "tcgshop.franchise.mgr.0.short": "Trainee",
    "tcgshop.franchise.mgr.1.short": "Veteran",
    "tcgshop.franchise.mgr.2.short": "Star",
    "tcgshop.franchise.pol.0.short": "Budget",
    "tcgshop.franchise.pol.1.short": "Fair",
    "tcgshop.franchise.pol.2.short": "Premium",
    # %1$s = net amount, %2$s = branches
    "tcgshop.franchise.daily": "Your %2$s franchises made %1$s today (into their tills).",
    "tcgshop.franchise.err.max": "You already have the most franchises allowed (%s).",
    # %1$s = town, %2$s = location, %3$s = price
    "tcgshop.franchise.opened": "New franchise in %1$s (%2$s) for %3$s.",
    "tcgshop.franchise.collected": "You collected %s from your franchises.",
    "tcgshop.franchise.upgraded": "%1$s is now level %2$s.",
    # %1$s = manager, %2$s = town
    "tcgshop.franchise.hired": "%1$s manager hired in %2$s.",
    "tcgshop.franchise.sold": "You sold the %1$s franchise for %2$s.",
    "tcgshop.franchise.summary": "Branches %s",
    "tcgshop.franchise.collect": "Collect %s",
    "tcgshop.franchise.tab.branches": "Branches (%s)",
    "tcgshop.franchise.tab.open": "Open new",
    "tcgshop.franchise.none": "You have no franchises yet. Open your first one in the «Open new» tab.",
    "tcgshop.franchise.level": "Lv %s/%s",
    # %1$s = till, %2$s = till cap, %3$s = expected net per day
    "tcgshop.franchise.row": "Till %1$s/%2$s · %3$s/day",
    "tcgshop.franchise.wage": "Manager wage: %s per day (paid from the income)",
    "tcgshop.franchise.upgrade": "Upgrade %s",
    "tcgshop.franchise.max_level": "Max level",
    "tcgshop.franchise.sell": "Sell %s",
    "tcgshop.franchise.info": "Pick a location: bigger places cost more and earn more. A new branch starts at level 1 with the Fair price policy and a trainee manager. Policies: Budget (steadier, a bit less income), Fair, Premium (more income, bigger daily swings). Managers: trainee, veteran, star (more efficient, higher wage; hiring one costs a few days of their wage). Your franchise income bonus: %s.",
    "tcgshop.franchise.loc_row": "Base income %s per day at level 1",
    "tcgshop.franchise.open": "Open %s",

    # ---------------------------------------------------------------- buyout
    "tcgshop.buyout.piece.0": "His corner shops",
    "tcgshop.buyout.piece.1": "The wholesale warehouse",
    "tcgshop.buyout.piece.2": "His distribution network",
    "tcgshop.buyout.piece.3": "The Cobbledome",
    "tcgshop.buyout.piece.4": "His media empire",
    "tcgshop.buyout.piece.5": "His title",
    "tcgshop.buyout.bonus.0": "%s franchise income",
    "tcgshop.buyout.bonus.1": "%s vending machine earnings",
    "tcgshop.buyout.bonus.2": "%1$s contract income, +%2$s contract slots",
    "tcgshop.buyout.bonus.3": "%s customer arrivals in all your shops",
    "tcgshop.buyout.bonus.4": "%s on all Empire income",
    "tcgshop.buyout.bonus.5": "%s on all Empire income, #1 for good",
    "tcgshop.buyout.bought": "You bought %1$s from Don Cobbledome for %2$s.",
    "tcgshop.buyout.announce": "%1$s bought %2$s from Don Cobbledome for %3$s!",
    "tcgshop.buyout.announce_final": "%s bought Don Cobbledome's title: there is a new #1 of the TCG world, for good!",
    "tcgshop.buyout.progress": "Pieces bought: %s/%s",
    "tcgshop.buyout.done": "You own everything Don Cobbledome had. You are the #1 of the Ranking for good.",
    "tcgshop.buyout.owned_day": "Yours (day %s)",
    "tcgshop.buyout.owned": "Yours",
    "tcgshop.buyout.buy": "Buy",
    "tcgshop.buyout.locked": "Buy the one before",

    # ---------------------------------------------------------------- vending machines
    "block.tcgshop.vending_machine": "Card Vending Machine",
    # %1$s %2$s %3$s = position, %4$s = units, %5$s = money
    "tcgshop.vending.msg.theft": "Break-in at your vending machine at %1$s %2$s %3$s: thieves took %4$s items and %5$s of its earnings. Better security makes this rarer.",
    "tcgshop.vending.full": "The machine is full (%s).",
    "tcgshop.vending.loaded": "Loaded %1$s · stock %2$s/%3$s",
    "tcgshop.vending.empty": "The machine is empty.",
    "tcgshop.vending.took": "You took %1$s × %2$s back.",
    "tcgshop.vending.collected": "Collected %s from the machine.",
    # %1$s/%2$s = stock, %3$s = markup, %4$s = sold, %5$s = security, %6$s = looks
    "tcgshop.vending.status": "Stock %1$s/%2$s · markup x%3$s · sold %4$s · security %5$s · looks %6$s. It only sells while you are away.",
    "tcgshop.vending.sold_out": "%s's machine is sold out.",
    "tcgshop.vending.bought": "You bought %1$s for %2$s.",
    # %1$s = item, %2$s = price, %3$s = owner
    "tcgshop.vending.offer": "%1$s for %2$s (machine of %3$s). Right-click again within 5 s to buy.",
    "tcgshop.vending.err.max": "You already have the most vending machines allowed (%s).",
    "tcgshop.vending.bought_machine": "Vending machine bought for %s: it's in your inventory. Place it in a village.",
    "tcgshop.vending.recalled": "Here is that machine's item again (its stock and upgrades are kept).",
    # %1$s = upgrade, %2$s = level
    "tcgshop.vending.upgraded": "%1$s upgraded to level %2$s.",
    "tcgshop.vending.up.cap": "Capacity",
    "tcgshop.vending.up.sec": "Security",
    "tcgshop.vending.up.looks": "Looks",
    "tcgshop.vending.collected_all": "Collected %s from your vending machines.",
    "tcgshop.vending.placed": "Vending machine placed. Right-click it with packs or booster boxes to load it; it sells while you are away.",
    "tcgshop.vending.unlinked": "This machine has no owner.",
    "tcgshop.vending.err.already_placed": "This machine is already placed at %1$s %2$s %3$s.",
    "tcgshop.vending.err.not_owner": "This vending machine belongs to %s: only its owner can place it.",
    "tcgshop.vending.err.village": "Vending machines can only be placed in a village.",
    "tcgshop.vending.tip.flavor": "Fresh packs, day and night.",
    "tcgshop.vending.tip.where": "Place it in a village (2 blocks tall).",
    "tcgshop.vending.tip.use": "With packs / boxes: load · empty hand: collect · sneak: take a stack back",
    "tcgshop.vending.tip.away": "Sells while you are away; upgrades in the phone's Empire app",
    "tcgshop.vending.tip.new": "New machine (no stock yet)",
    "tcgshop.vending.tip.linked": "Machine %s (keeps its stock and upgrades)",
    "tcgshop.vending.summary": "Machines %s/%s",
    "tcgshop.vending.collect_all": "Collect %s",
    "tcgshop.vending.buy": "Buy a machine %s",
    "tcgshop.vending.info": "Place it inside a village. Right-click it with sealed packs or booster boxes to load them, with an empty hand to collect, sneak + empty hand to take a stack back. It sells only while you are away (offline, in another dimension or far from it); better looks sell more, a higher markup earns more per item but sells less. Other players can buy from it. Security makes break-ins rarer. Vending bonus: %s.",
    "tcgshop.vending.info_anywhere": "Place it anywhere. Right-click it with sealed packs or booster boxes to load them, with an empty hand to collect, sneak + empty hand to take a stack back. It sells only while you are away (offline, in another dimension or far from it); better looks sell more, a higher markup earns more per item but sells less. Other players can buy from it. Security makes break-ins rarer. Vending bonus: %s.",
    # %1$s %2$s %3$s = position, %4$s = dimension
    "tcgshop.vending.where": "%1$s %2$s %3$s (%4$s)",
    "tcgshop.vending.unplaced": "Not placed",
    "tcgshop.vending.row": "Earnings %1$s · sold %2$s · break-ins %3$s",
    "tcgshop.vending.state.unplaced": "Not placed: place its item in a village",
    "tcgshop.vending.state.selling": "Selling (you are away)",
    "tcgshop.vending.state.paused": "Paused while you are near it",
    "tcgshop.vending.markup": "Markup",
    "tcgshop.vending.recall": "Get item again",
    "tcgshop.vending.up_max": "%s max",
    # %1$s = upgrade, %2$s = level, %3$s = price
    "tcgshop.vending.up_btn": "%1$s %2$s · %3$s",
    "tcgshop.vending.none": "You have no vending machines yet.",

    # ---------------------------------------------------------------- contracts
    "tcgshop.contract.msg.cancelled": "%1$s cancelled your distribution contract: your display stock did not cover it on %2$s days.",
    "tcgshop.contract.msg.ended": "Your distribution contract with %1$s has ended. It paid you %2$s in total.",
    "tcgshop.contract.daily": "Your distribution contracts paid %1$s today (collect it in the Empire app).",
    "tcgshop.contract.daily_short": "Contracts paid %1$s today, but %2$s were not covered by your display stock (strike).",
    "tcgshop.contract.err.slots": "All your contract slots are in use (%s).",
    # %1$s = partner, %2$s = daily, %3$s = stock
    "tcgshop.contract.signed": "Contract signed with %1$s: %2$s per day while you keep %3$s of display stock.",
    "tcgshop.contract.cancelled": "You cancelled the contract with %s (the fee is not returned).",
    "tcgshop.contract.collected": "You collected %s from your contracts.",
    "tcgshop.contract.summary": "Contracts %s/%s",
    # %1$s = your stock, %2$s = needed
    "tcgshop.contract.stock": "Display stock %1$s / needed %2$s",
    "tcgshop.contract.collect": "Collect %s",
    "tcgshop.contract.tab.active": "Active (%s)",
    "tcgshop.contract.tab.offers": "Today's offers",
    "tcgshop.contract.none": "No contracts yet. Sign one in «Today's offers».",
    "tcgshop.contract.row": "%1$s/day · keep %2$s of stock",
    # %1$s = days left, %2$s/%3$s = strikes, %4$s = paid
    "tcgshop.contract.row2": "%1$s days left · strikes %2$s/%3$s · paid %4$s",
    "tcgshop.contract.cancel": "Cancel",
    "tcgshop.contract.info": "Each contract lasts %1$s days. Every in-game day the partner pays its daily income if your display stock (the market value of what is on the displays of your active shops) covers the stock it asks for; contracts are covered in signing order. An uncovered contract pays nothing that day and gets a strike; at %2$s strikes it is cancelled. New offers every day. Contract bonus: %3$s.",
    "tcgshop.contract.offer_row": "%1$s/day for %2$s days",
    "tcgshop.contract.offer_stock": "Keep %s of display stock",
    "tcgshop.contract.signed_tag": "Signed",
    "tcgshop.contract.sign": "Sign %s",

    # ---------------------------------------------------------------- prestige
    "tcgshop.prestige.err.value": "Your empire is not big enough yet: you need an empire value of %s.",
    "tcgshop.prestige.rank.1": "Mogul",
    "tcgshop.prestige.rank.2": "Magnate",
    "tcgshop.prestige.rank.3": "Tycoon",
    "tcgshop.prestige.rank.4": "Titan",
    "tcgshop.prestige.rank.5": "Colossus",
    "tcgshop.prestige.rank.6": "Legend",
    "tcgshop.prestige.rank.7": "Myth",
    "tcgshop.prestige.rank.8": "Icon",
    "tcgshop.prestige.rank.9": "Paragon",
    "tcgshop.prestige.rank.10": "Eternal",
    # %1$s = level, %2$s = rank, %3$s = sale, %4$s = fee
    "tcgshop.prestige.done": "Prestige %1$s: you are now a %2$s. The sale paid %3$s and the fee was %4$s.",
    "tcgshop.prestige.announce": "%1$s sold their empire and reached prestige %2$s: %3$s!",
    "tcgshop.prestige.none": "No prestige yet",
    "tcgshop.prestige.bonus_now": "Empire income bonus",
    "tcgshop.prestige.maxed": "You reached the highest prestige.",
    "tcgshop.prestige.value": "Empire value",
    "tcgshop.prestige.sale": "The sale pays you",
    "tcgshop.prestige.fee": "Prestige fee",
    "tcgshop.prestige.next": "Next",
    "tcgshop.prestige.info": "Empire value = money invested in your franchises (prices + upgrades) + the fees of your running contracts. Selling: your %1$s franchises are sold for part of what you invested (plus their tills) and your %2$s contracts end, then the fee is charged. You keep your vending machines, Don Cobbledome pieces, noble titles and milestones. Each level adds %3$s to all Empire income for good and a rank title above your name; each next prestige needs a bigger empire and costs more.",
    "tcgshop.prestige.button": "Sell my empire (prestige %s)",

    # ---------------------------------------------------------------- noble titles
    "tcgshop.noble.0": "Baron",
    "tcgshop.noble.1": "Viscount",
    "tcgshop.noble.2": "Count",
    "tcgshop.noble.3": "Marquis",
    "tcgshop.noble.4": "Duke",
    "tcgshop.noble.5": "Archduke",
    "tcgshop.noble.6": "Emperor of the TCG",
    "tcgshop.noble.don": "Don of the TCG",
    "tcgshop.noble.bought": "You are now %1$s! (%2$s)",
    "tcgshop.noble.announce": "%1$s has been made %2$s!",
    "tcgshop.noble.preview_none": "(nothing above your name)",
    "tcgshop.noble.preview": "Shown above %s's name",
    "tcgshop.noble.hide": "Hide title",
    "tcgshop.noble.don_how": "From buying out Don Cobbledome's title",
    "tcgshop.noble.shown": "Shown",
    "tcgshop.noble.show": "Show",
    "tcgshop.noble.buy": "Buy",
    "tcgshop.noble.locked": "Buy the one before",

    # ---------------------------------------------------------------- milestones
    "tcgshop.milestone.title": "Trillionaire milestone",
    "tcgshop.milestone.notice": "Your capital reached %s! A trophy is in your inventory and a new badge shines next to your name.",
    "tcgshop.milestone.reached.0": "You are a trillionaire: your capital reached %s!",
    "tcgshop.milestone.reached.1": "Ten times a trillionaire: your capital reached %s!",
    "tcgshop.milestone.reached.2": "A hundred trillion: your capital reached %s, as much as Don Cobbledome!",
    "tcgshop.milestone.announce.0": "%1$s is now a trillionaire (%2$s)!",
    "tcgshop.milestone.announce.1": "%1$s reached a capital of %2$s!",
    "tcgshop.milestone.announce.2": "%1$s reached a legendary capital of %2$s!",
    "tcgshop.milestone.replaced": "Here is your replacement trophy.",
    "tcgshop.milestone.err.still_have": "You still have this trophy (inventory or ender chest): only a lost trophy can be replaced.",
    "item.tcgshop.trillion_trophy_1t": "Trillionaire Trophy",
    "item.tcgshop.trillion_trophy_10t": "Ten-Trillion Trophy",
    "item.tcgshop.trillion_trophy_100t": "Hundred-Trillion Trophy",
    "tcgshop.milestone.trophy.tip.0": "Awarded for a capital of one trillion.",
    "tcgshop.milestone.trophy.tip.1": "Awarded for a capital of ten trillion.",
    "tcgshop.milestone.trophy.tip.2": "Awarded for a capital of one hundred trillion.",
    "tcgshop.milestone.trophy.cosmetic": "Cosmetic: it does nothing, it just shines.",
    "tcgshop.milestone.capital": "Your capital: %s",
    "tcgshop.milestone.badge_show": "Show badge",
    "tcgshop.milestone.badge_hide": "Hide badge",
    "tcgshop.milestone.name.0": "%s capital",
    "tcgshop.milestone.name.1": "%s capital",
    "tcgshop.milestone.name.2": "%s capital",
    "tcgshop.milestone.done_day": "Reached on day %s",
    "tcgshop.milestone.reward.0": "Gold trophy, ◆ badge, announcement, fireworks",
    "tcgshop.milestone.reward.1": "Diamond trophy, ◆◆ badge, announcement, fireworks",
    "tcgshop.milestone.reward.2": "Holo trophy, ◆◆◆ badge, announcement, fireworks",
    "tcgshop.milestone.replace": "Replace trophy %s",
    "tcgshop.milestone.replaced_tag": "Trophy already replaced",
    "tcgshop.milestone.info": "Milestones are checked against your Ranking capital every minute. The badge next to your name: ◆ gold, ◆◆ aqua, ◆◆◆ purple. A lost trophy can be replaced once per milestone for 0.1% of that milestone's capital, only while it is in neither your inventory nor your ender chest.",
}

ES = {
    # ---------------------------------------------------------------- shared
    "tcgshop.empire.kit.again": "Otro clic: %s",
    "tcgshop.empire.kit.sure": "Otro clic para confirmar",
    "tcgshop.msg.sender.empire": "Tu Imperio",
    "tcgshop.rank.part.franchises": "Franquicias",
    "tcgshop.rank.shop_franchises": "%1$s · %2$s franquicias",

    # ---------------------------------------------------------------- hub cards
    "tcgshop.empire.sys.franchises.name": "Franquicias",
    "tcgshop.empire.sys.franchises.desc": "Sucursales con gerente NPC que ganan cada día",
    "tcgshop.empire.sys.franchises.info": "Compra sucursales en los pueblos y ciudades del mundo TCG, manejadas por un gerente NPC (no tienen edificio). Cada día del juego cada sucursal gana el ingreso base de su ubicación × su gerente × su política de precios × su nivel, menos el sueldo del gerente, y lo guarda en su caja; la caja aguanta un número limitado de días, así que cóbrala desde aquí. Mejora tus sucursales, cambia su política de precios gratis y su gerente pagando la contratación; al vender una sucursal recuperas parte de lo invertido más su caja. Tus sucursales cuentan en tu capital del Ranking y el Ranking muestra cuántas tienes.",
    "tcgshop.empire.sys.buyout.name": "Comprarle todo a Don Cobbledome",
    "tcgshop.empire.sys.buyout.desc": "Compra su imperio pieza por pieza y quédate con el #1",
    "tcgshop.empire.sys.buyout.info": "A Don Cobbledome, el #1 del Ranking, le puedes comprar todo pieza por pieza y en orden: sus tiendas de barrio, el almacén mayorista, su red de distribución, el Cobbledome, su imperio de medios y por último su título. Cada pieza cuesta miles de millones (o billones) y da un bono permanente, y parte de lo que pagas cuenta en tu capital del Ranking. Con la última pieza pasas a ser el #1 del Ranking para siempre, tengas el capital que tengas, y obtienes el título nobiliario «Don del TCG».",
    "tcgshop.empire.sys.vending.name": "Máquinas expendedoras",
    "tcgshop.empire.sys.vending.desc": "Máquinas en las aldeas que venden tus sobres mientras no estás",
    "tcgshop.empire.sys.vending.info": "Compra máquinas expendedoras de cartas y colócalas en aldeas. Cárgalas con sobres y cajas de sobres sellados; mientras no estás (desconectado, en otra dimensión o lejos de la máquina) los aldeanos les compran al precio del mercado × tu recargo, y otros jugadores también pueden comprarles. Mejora la capacidad, la seguridad (menos robos) y la apariencia (más ventas y un look nuevo) de cada máquina, y cobra lo ganado en la máquina o desde aquí.",
    "tcgshop.empire.sys.contracts.name": "Contratos de distribución",
    "tcgshop.empire.sys.contracts.desc": "Ingreso diario de las tiendas del Ranking por tener stock",
    "tcgshop.empire.sys.contracts.info": "Firma contratos de distribución con las tiendas del Ranking. Pagas una comisión de firma; mientras dure el contrato, el socio te paga un ingreso diario cada día del juego en que tu stock en exhibición (el valor de mercado de lo que hay en las vitrinas de tus tiendas activas) cubra el stock que te pide. Los socios más grandes pagan más y piden más. Hay ofertas nuevas cada día.",
    "tcgshop.empire.sys.prestige.name": "Prestigio",
    "tcgshop.empire.sys.prestige.desc": "Vende tu imperio a cambio de un bono permanente y un título",
    "tcgshop.empire.sys.prestige.info": "Cuando tu imperio sea lo bastante grande puedes venderlo: tus franquicias se venden por parte de lo invertido, tus contratos terminan y pagas una tarifa de prestigio. A cambio obtienes un bono permanente en todos los ingresos del Imperio y un rango de prestigio que se ve sobre tu nombre. Conservas las máquinas expendedoras, las piezas de Don Cobbledome, los títulos nobiliarios y los hitos. Cada prestigio pide un imperio más grande y cuesta más.",
    "tcgshop.empire.sys.nobles.name": "Títulos nobiliarios",
    "tcgshop.empire.sys.nobles.desc": "Barón, Conde, Duque... sobre tu nombre",
    "tcgshop.empire.sys.nobles.info": "Compra títulos nobiliarios en orden: Barón, Vizconde, Conde, Marqués, Duque, Archiduque y Emperador del TCG, cada uno miles de millones más caro. El título que elijas se ve sobre tu nombre para todos los jugadores, junto con tu rango de prestigio y tu insignia de billonario. Cada título comprado se anuncia en el servidor.",
    "tcgshop.empire.sys.milestones.name": "Hitos de billonario",
    "tcgshop.empire.sys.milestones.desc": "1, 10 y 100 billones: trofeos, insignias y fama",
    "tcgshop.empire.sys.milestones.info": "Llega a un capital del Ranking de 1, 10 y 100 billones. La primera vez que llegas a cada uno recibes un anuncio en el servidor, fuegos artificiales, un trofeo y una insignia (◆) junto a tu nombre, aunque esto no esté desbloqueado. Al desbloquearlo ves tu progreso, puedes ocultar la insignia y reponer una vez un trofeo perdido (solo si ya no está en tu inventario ni en tu cofre de Ender).",

    # ---------------------------------------------------------------- franchises
    "tcgshop.franchise.loc.0": "Kiosco de aldea",
    "tcgshop.franchise.loc.1": "Local en la calle principal",
    "tcgshop.franchise.loc.2": "Tienda en centro comercial",
    "tcgshop.franchise.loc.3": "Tienda insignia en la capital",
    "tcgshop.franchise.loc.4": "Megatienda global",
    "tcgshop.franchise.mgr.0": "Practicante",
    "tcgshop.franchise.mgr.1": "Veterano",
    "tcgshop.franchise.mgr.2": "Estrella",
    "tcgshop.franchise.mgr.0.short": "Practic.",
    "tcgshop.franchise.mgr.1.short": "Veterano",
    "tcgshop.franchise.mgr.2.short": "Estrella",
    "tcgshop.franchise.pol.0.short": "Barato",
    "tcgshop.franchise.pol.1.short": "Justo",
    "tcgshop.franchise.pol.2.short": "Premium",
    "tcgshop.franchise.daily": "Tus %2$s franquicias hicieron %1$s hoy (en sus cajas).",
    "tcgshop.franchise.err.max": "Ya tienes el máximo de franquicias permitido (%s).",
    "tcgshop.franchise.opened": "Nueva franquicia en %1$s (%2$s) por %3$s.",
    "tcgshop.franchise.collected": "Cobraste %s de tus franquicias.",
    "tcgshop.franchise.upgraded": "%1$s ahora es nivel %2$s.",
    "tcgshop.franchise.hired": "Contrataste un gerente %1$s en %2$s.",
    "tcgshop.franchise.sold": "Vendiste la franquicia de %1$s por %2$s.",
    "tcgshop.franchise.summary": "Sucursales %s",
    "tcgshop.franchise.collect": "Cobrar %s",
    "tcgshop.franchise.tab.branches": "Sucursales (%s)",
    "tcgshop.franchise.tab.open": "Abrir nueva",
    "tcgshop.franchise.none": "Todavía no tienes franquicias. Abre la primera en la pestaña «Abrir nueva».",
    "tcgshop.franchise.level": "Nv %s/%s",
    "tcgshop.franchise.row": "Caja %1$s/%2$s · %3$s/día",
    "tcgshop.franchise.wage": "Sueldo del gerente: %s por día (sale del ingreso)",
    "tcgshop.franchise.upgrade": "Mejorar %s",
    "tcgshop.franchise.max_level": "Nivel máximo",
    "tcgshop.franchise.sell": "Vender %s",
    "tcgshop.franchise.info": "Elige una ubicación: los lugares más grandes cuestan más y ganan más. Una sucursal nueva empieza en nivel 1 con la política de precios Justo y un gerente practicante. Políticas: Barato (más estable, algo menos de ingreso), Justo, Premium (más ingreso, más altibajos diarios). Gerentes: practicante, veterano, estrella (más eficientes, más sueldo; contratar uno cuesta unos días de su sueldo). Tu bono de ingresos de franquicias: %s.",
    "tcgshop.franchise.loc_row": "Ingreso base de %s por día en nivel 1",
    "tcgshop.franchise.open": "Abrir %s",

    # ---------------------------------------------------------------- buyout
    "tcgshop.buyout.piece.0": "Sus tiendas de barrio",
    "tcgshop.buyout.piece.1": "El almacén mayorista",
    "tcgshop.buyout.piece.2": "Su red de distribución",
    "tcgshop.buyout.piece.3": "El Cobbledome",
    "tcgshop.buyout.piece.4": "Su imperio de medios",
    "tcgshop.buyout.piece.5": "Su título",
    "tcgshop.buyout.bonus.0": "%s en ingresos de franquicias",
    "tcgshop.buyout.bonus.1": "%s en ganancias de máquinas expendedoras",
    "tcgshop.buyout.bonus.2": "%1$s en ingresos de contratos, +%2$s espacios de contrato",
    "tcgshop.buyout.bonus.3": "%s de llegada de clientes en todas tus tiendas",
    "tcgshop.buyout.bonus.4": "%s en todos los ingresos del Imperio",
    "tcgshop.buyout.bonus.5": "%s en todos los ingresos del Imperio, #1 para siempre",
    "tcgshop.buyout.bought": "Le compraste a Don Cobbledome %1$s por %2$s.",
    "tcgshop.buyout.announce": "¡%1$s le compró a Don Cobbledome %2$s por %3$s!",
    "tcgshop.buyout.announce_final": "¡%s le compró el título a Don Cobbledome: hay un nuevo #1 del mundo TCG, para siempre!",
    "tcgshop.buyout.progress": "Piezas compradas: %s/%s",
    "tcgshop.buyout.done": "Eres dueño de todo lo que tenía Don Cobbledome. Eres el #1 del Ranking para siempre.",
    "tcgshop.buyout.owned_day": "Tuya (día %s)",
    "tcgshop.buyout.owned": "Tuya",
    "tcgshop.buyout.buy": "Comprar",
    "tcgshop.buyout.locked": "Compra la anterior",

    # ---------------------------------------------------------------- vending machines
    "block.tcgshop.vending_machine": "Máquina expendedora de cartas",
    "tcgshop.vending.msg.theft": "Robo en tu máquina expendedora de %1$s %2$s %3$s: los ladrones se llevaron %4$s artículos y %5$s de sus ganancias. Con mejor seguridad pasa menos.",
    "tcgshop.vending.full": "La máquina está llena (%s).",
    "tcgshop.vending.loaded": "Cargaste %1$s · stock %2$s/%3$s",
    "tcgshop.vending.empty": "La máquina está vacía.",
    "tcgshop.vending.took": "Sacaste %1$s × %2$s.",
    "tcgshop.vending.collected": "Cobraste %s de la máquina.",
    "tcgshop.vending.status": "Stock %1$s/%2$s · recargo x%3$s · vendidos %4$s · seguridad %5$s · apariencia %6$s. Solo vende mientras no estás.",
    "tcgshop.vending.sold_out": "La máquina de %s está agotada.",
    "tcgshop.vending.bought": "Compraste %1$s por %2$s.",
    "tcgshop.vending.offer": "%1$s por %2$s (máquina de %3$s). Haz clic derecho otra vez antes de 5 s para comprar.",
    "tcgshop.vending.err.max": "Ya tienes el máximo de máquinas expendedoras permitido (%s).",
    "tcgshop.vending.bought_machine": "Compraste una máquina expendedora por %s: está en tu inventario. Colócala en una aldea.",
    "tcgshop.vending.recalled": "Aquí tienes otra vez el objeto de esa máquina (conserva su stock y sus mejoras).",
    "tcgshop.vending.upgraded": "%1$s mejorada a nivel %2$s.",
    "tcgshop.vending.up.cap": "Capacidad",
    "tcgshop.vending.up.sec": "Seguridad",
    "tcgshop.vending.up.looks": "Apariencia",
    "tcgshop.vending.collected_all": "Cobraste %s de tus máquinas expendedoras.",
    "tcgshop.vending.placed": "Máquina expendedora colocada. Haz clic derecho con sobres o cajas de sobres para cargarla; vende mientras no estás.",
    "tcgshop.vending.unlinked": "Esta máquina no tiene dueño.",
    "tcgshop.vending.err.already_placed": "Esta máquina ya está colocada en %1$s %2$s %3$s.",
    "tcgshop.vending.err.not_owner": "Esta máquina expendedora es de %s: solo su dueño puede colocarla.",
    "tcgshop.vending.err.village": "Las máquinas expendedoras solo se pueden colocar en una aldea.",
    "tcgshop.vending.tip.flavor": "Sobres frescos, de día y de noche.",
    "tcgshop.vending.tip.where": "Colócala en una aldea (mide 2 bloques de alto).",
    "tcgshop.vending.tip.use": "Con sobres / cajas: cargar · mano vacía: cobrar · agachado: sacar un stack",
    "tcgshop.vending.tip.away": "Vende mientras no estás; mejoras en la app Imperio del celular",
    "tcgshop.vending.tip.new": "Máquina nueva (todavía sin stock)",
    "tcgshop.vending.tip.linked": "Máquina %s (conserva su stock y sus mejoras)",
    "tcgshop.vending.summary": "Máquinas %s/%s",
    "tcgshop.vending.collect_all": "Cobrar %s",
    "tcgshop.vending.buy": "Comprar una máquina %s",
    "tcgshop.vending.info": "Colócala dentro de una aldea. Haz clic derecho con sobres o cajas de sobres sellados para cargarla, con la mano vacía para cobrar, y agachado con la mano vacía para sacar un stack. Solo vende mientras no estás (desconectado, en otra dimensión o lejos de ella); con mejor apariencia vende más, y con más recargo gana más por artículo pero vende menos. Otros jugadores pueden comprarle. La seguridad hace que los robos sean más raros. Bono de máquinas: %s.",
    "tcgshop.vending.info_anywhere": "Colócala donde quieras. Haz clic derecho con sobres o cajas de sobres sellados para cargarla, con la mano vacía para cobrar, y agachado con la mano vacía para sacar un stack. Solo vende mientras no estás (desconectado, en otra dimensión o lejos de ella); con mejor apariencia vende más, y con más recargo gana más por artículo pero vende menos. Otros jugadores pueden comprarle. La seguridad hace que los robos sean más raros. Bono de máquinas: %s.",
    "tcgshop.vending.where": "%1$s %2$s %3$s (%4$s)",
    "tcgshop.vending.unplaced": "Sin colocar",
    "tcgshop.vending.row": "Ganancias %1$s · vendidos %2$s · robos %3$s",
    "tcgshop.vending.state.unplaced": "Sin colocar: pon su objeto en una aldea",
    "tcgshop.vending.state.selling": "Vendiendo (no estás cerca)",
    "tcgshop.vending.state.paused": "En pausa mientras estás cerca",
    "tcgshop.vending.markup": "Recargo",
    "tcgshop.vending.recall": "Recuperar objeto",
    "tcgshop.vending.up_max": "%s al máx.",
    "tcgshop.vending.up_btn": "%1$s %2$s · %3$s",
    "tcgshop.vending.none": "Todavía no tienes máquinas expendedoras.",

    # ---------------------------------------------------------------- contracts
    "tcgshop.contract.msg.cancelled": "%1$s canceló tu contrato de distribución: tu stock en exhibición no lo cubrió durante %2$s días.",
    "tcgshop.contract.msg.ended": "Terminó tu contrato de distribución con %1$s. En total te pagó %2$s.",
    "tcgshop.contract.daily": "Tus contratos de distribución pagaron %1$s hoy (cóbralo en la app Imperio).",
    "tcgshop.contract.daily_short": "Los contratos pagaron %1$s hoy, pero %2$s no quedaron cubiertos por tu stock en exhibición (falta).",
    "tcgshop.contract.err.slots": "Tienes todos tus espacios de contrato ocupados (%s).",
    "tcgshop.contract.signed": "Contrato firmado con %1$s: %2$s por día mientras mantengas %3$s de stock en exhibición.",
    "tcgshop.contract.cancelled": "Cancelaste el contrato con %s (la comisión no se devuelve).",
    "tcgshop.contract.collected": "Cobraste %s de tus contratos.",
    "tcgshop.contract.summary": "Contratos %s/%s",
    "tcgshop.contract.stock": "Stock en exhibición %1$s / necesario %2$s",
    "tcgshop.contract.collect": "Cobrar %s",
    "tcgshop.contract.tab.active": "Activos (%s)",
    "tcgshop.contract.tab.offers": "Ofertas de hoy",
    "tcgshop.contract.none": "Todavía no tienes contratos. Firma uno en «Ofertas de hoy».",
    "tcgshop.contract.row": "%1$s/día · mantener %2$s de stock",
    "tcgshop.contract.row2": "Quedan %1$s días · faltas %2$s/%3$s · pagado %4$s",
    "tcgshop.contract.cancel": "Cancelar",
    "tcgshop.contract.info": "Cada contrato dura %1$s días. Cada día del juego el socio te paga su ingreso diario si tu stock en exhibición (el valor de mercado de lo que hay en las vitrinas de tus tiendas activas) cubre el stock que te pide; los contratos se cubren en el orden en que los firmaste. Un contrato sin cubrir no paga ese día y suma una falta; con %2$s faltas se cancela. Hay ofertas nuevas cada día. Bono de contratos: %3$s.",
    "tcgshop.contract.offer_row": "%1$s/día durante %2$s días",
    "tcgshop.contract.offer_stock": "Mantener %s de stock en exhibición",
    "tcgshop.contract.signed_tag": "Firmado",
    "tcgshop.contract.sign": "Firmar %s",

    # ---------------------------------------------------------------- prestige
    "tcgshop.prestige.err.value": "Tu imperio todavía no es lo bastante grande: necesitas un valor de imperio de %s.",
    "tcgshop.prestige.rank.1": "Mogul",
    "tcgshop.prestige.rank.2": "Magnate",
    "tcgshop.prestige.rank.3": "Tycoon",
    "tcgshop.prestige.rank.4": "Titán",
    "tcgshop.prestige.rank.5": "Coloso",
    "tcgshop.prestige.rank.6": "Leyenda",
    "tcgshop.prestige.rank.7": "Mito",
    "tcgshop.prestige.rank.8": "Ícono",
    "tcgshop.prestige.rank.9": "Paradigma",
    "tcgshop.prestige.rank.10": "Eterno",
    "tcgshop.prestige.done": "Prestigio %1$s: ahora eres %2$s. La venta te pagó %3$s y la tarifa fue de %4$s.",
    "tcgshop.prestige.announce": "¡%1$s vendió su imperio y llegó al prestigio %2$s: %3$s!",
    "tcgshop.prestige.none": "Todavía sin prestigio",
    "tcgshop.prestige.bonus_now": "Bono de ingresos del Imperio",
    "tcgshop.prestige.maxed": "Llegaste al prestigio más alto.",
    "tcgshop.prestige.value": "Valor del imperio",
    "tcgshop.prestige.sale": "La venta te paga",
    "tcgshop.prestige.fee": "Tarifa de prestigio",
    "tcgshop.prestige.next": "Siguiente",
    "tcgshop.prestige.info": "Valor del imperio = lo invertido en tus franquicias (precios + mejoras) + las comisiones de tus contratos activos. Al vender: tus %1$s franquicias se venden por parte de lo invertido (más sus cajas) y tus %2$s contratos terminan; después se cobra la tarifa. Conservas tus máquinas expendedoras, las piezas de Don Cobbledome, tus títulos nobiliarios y tus hitos. Cada nivel suma %3$s a todos los ingresos del Imperio para siempre y un rango sobre tu nombre; cada prestigio siguiente pide un imperio más grande y cuesta más.",
    "tcgshop.prestige.button": "Vender mi imperio (prestigio %s)",

    # ---------------------------------------------------------------- noble titles
    "tcgshop.noble.0": "Barón",
    "tcgshop.noble.1": "Vizconde",
    "tcgshop.noble.2": "Conde",
    "tcgshop.noble.3": "Marqués",
    "tcgshop.noble.4": "Duque",
    "tcgshop.noble.5": "Archiduque",
    "tcgshop.noble.6": "Emperador del TCG",
    "tcgshop.noble.don": "Don del TCG",
    "tcgshop.noble.bought": "¡Ahora eres %1$s! (%2$s)",
    "tcgshop.noble.announce": "¡%1$s fue nombrado %2$s!",
    "tcgshop.noble.preview_none": "(nada sobre tu nombre)",
    "tcgshop.noble.preview": "Se ve sobre el nombre de %s",
    "tcgshop.noble.hide": "Ocultar título",
    "tcgshop.noble.don_how": "Por comprarle el título a Don Cobbledome",
    "tcgshop.noble.shown": "Visible",
    "tcgshop.noble.show": "Mostrar",
    "tcgshop.noble.buy": "Comprar",
    "tcgshop.noble.locked": "Compra el anterior",

    # ---------------------------------------------------------------- milestones
    "tcgshop.milestone.title": "Hito de billonario",
    "tcgshop.milestone.notice": "¡Tu capital llegó a %s! Tienes un trofeo en tu inventario y una insignia nueva brilla junto a tu nombre.",
    "tcgshop.milestone.reached.0": "Eres billonario: ¡tu capital llegó a %s!",
    "tcgshop.milestone.reached.1": "Diez veces billonario: ¡tu capital llegó a %s!",
    "tcgshop.milestone.reached.2": "Cien billones: ¡tu capital llegó a %s, tanto como Don Cobbledome!",
    "tcgshop.milestone.announce.0": "¡%1$s ya es billonario (%2$s)!",
    "tcgshop.milestone.announce.1": "¡%1$s llegó a un capital de %2$s!",
    "tcgshop.milestone.announce.2": "¡%1$s llegó a un capital legendario de %2$s!",
    "tcgshop.milestone.replaced": "Aquí tienes tu trofeo de reemplazo.",
    "tcgshop.milestone.err.still_have": "Todavía tienes este trofeo (inventario o cofre de Ender): solo se puede reponer un trofeo perdido.",
    "item.tcgshop.trillion_trophy_1t": "Trofeo de billonario",
    "item.tcgshop.trillion_trophy_10t": "Trofeo de diez billones",
    "item.tcgshop.trillion_trophy_100t": "Trofeo de cien billones",
    "tcgshop.milestone.trophy.tip.0": "Premio por un capital de un billón.",
    "tcgshop.milestone.trophy.tip.1": "Premio por un capital de diez billones.",
    "tcgshop.milestone.trophy.tip.2": "Premio por un capital de cien billones.",
    "tcgshop.milestone.trophy.cosmetic": "Cosmético: no hace nada, solo brilla.",
    "tcgshop.milestone.capital": "Tu capital: %s",
    "tcgshop.milestone.badge_show": "Mostrar insignia",
    "tcgshop.milestone.badge_hide": "Ocultar insignia",
    "tcgshop.milestone.name.0": "Capital de %s",
    "tcgshop.milestone.name.1": "Capital de %s",
    "tcgshop.milestone.name.2": "Capital de %s",
    "tcgshop.milestone.done_day": "Logrado el día %s",
    "tcgshop.milestone.reward.0": "Trofeo de oro, insignia ◆, anuncio, fuegos artificiales",
    "tcgshop.milestone.reward.1": "Trofeo de diamante, insignia ◆◆, anuncio, fuegos artificiales",
    "tcgshop.milestone.reward.2": "Trofeo holográfico, insignia ◆◆◆, anuncio, fuegos artificiales",
    "tcgshop.milestone.replace": "Reponer trofeo %s",
    "tcgshop.milestone.replaced_tag": "Trofeo ya repuesto",
    "tcgshop.milestone.info": "Los hitos se revisan contra tu capital del Ranking cada minuto. La insignia junto a tu nombre: ◆ dorada, ◆◆ celeste, ◆◆◆ morada. Un trofeo perdido se puede reponer una vez por hito por el 0,1% del capital de ese hito, solo si no está ni en tu inventario ni en tu cofre de Ender.",
}

assert EN.keys() == ES.keys(), set(EN) ^ set(ES)

for f, d in (("en_us.json", EN), ("es_es.json", ES)):
    p = R / f
    raw = p.read_bytes().decode("utf-8")
    crlf = "\r\n" in raw
    j = json.loads(raw)
    j.update(d)
    out = json.dumps(j, ensure_ascii=False, indent=2) + "\n"
    if crlf:
        out = out.replace("\n", "\r\n")
    p.write_bytes(out.encode("utf-8"))
print("ok", len(EN), "keys")
