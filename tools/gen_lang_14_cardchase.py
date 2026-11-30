#!/usr/bin/env python3
"""1.3 C3b card-chase systems of the Empire app (en_us + es_es): sealed cases, master sets, pop bounties, premium slab
finishes, the Wall of Fame, premium packs with error cards, the bounty board and the ultimate collection challenge
(FEATURES_1_3.md items 10, 11, 12, 43, 44, 52, 63, 72).

What each text describes, and where the code does it (defaults from config/tcgshop-collecting.json, CollectingConfig;
unlock prices from tcgshop-lategame.json empireUnlockPrices: cases 300M, mastersets 400M, popbounty 500M, finishes 2B,
walloffame 1B, errorpacks 800M, bounties 250M, ultimate 100M):
  * tcgshop.cases.*: lategame/cases/SealedCases + SealedCaseItem + client/CasesPanel. Cases of 6 or 12 booster boxes of
    any set with boxes; price = boxes x the shop's box price x 1.10 (6) / 1.15 (12); 1 / 3 toppers (god packs) stored on
    the item. Opening (right-click, General Binder needed): one box every caseBoxTicks (2.5 s) via openDirect, then the
    toppers; action bar for the opener and players within 24 blocks; spectators see the 10 best pulls; announce with a
    Watch button (if spectating is allowed); chat summary + best pull announced; the opening is saved after every step (logout pauses it, joining resumes it).
  * tcgshop.mastersets.*: lategame/mastersets/MasterSets. Every card x every print variant with market data that its packs can give (standard,
    reverse holo, balls, 1st edition, Shadowless...; not the Base Set 4th print); any copy (graded / error) in own
    binders or inventory; not taken, but one copy of each print is sealed (gen_lang_14_cardfix); reward once per set = 50M + 50% of the master set's market value.
  * tcgshop.pop.*: lategame/bounty/PopBounties. Targets: held card, wishlist, missing ultimate top cards; grades 9.0+,
    9.5+, 10; scouts rookie/pro/legend: commission 25/50/100% of the slab value, up to 10/6/3 days, 18/30/55% a day;
    pay value + commission; success = fresh CobbleGrade slab at that grade or better into the claims box; failure =
    value owed back (paid when online), commission kept; max 5 hunts.
  * tcgshop.finish.*: lategame/finish/SlabFinishes + cards/CardExtras. Held slab (main hand, or off hand); gold x1.35
    (8.0+, 50M + 25%), holographic x1.8 (9.0+, 500M + 60%), black diamond x3 (10, 5B + 160%) of the value without a
    finish; one finish, better ones replace; cracking removes it; tooltip line + coloured slot frame.
  * tcgshop.wall.* / tcgshop.rep.walloffame: lategame/walloffame/*. Frames 250M each from the panel; three niches, Grade
    10 only; owner-only insert / take / break; slabs drop when broken; +3 reputation per slab in the owner's shop where
    the frame hangs, max 24; slab values count in the Ranking capital.
  * tcgshop.errorpacks.* / tcgshop.misprint.*: lategame/misprint/*. Premium pack = pack price x 150 (min 5M); normal pack
    roll; 1.2% per card of an error card; 8 types (weights 30/24/16/14/7/4/3/2) with multiplier ranges and a fixed value:
    value = (normal + flat) x multiplier, stored on the card; announced.
  * tcgshop.bounty.* / tcgshop.board.*: lategame/bounty/BountyBoard + BountyBoardBlock + client screens. Post: grade any /
    9.0+ / 9.5+ / 10, reward x1 / 1.25 / 1.5 / 2 of the market value, fee 5% (min 100,000) kept; 14 days; max 8; NPCs fill
    with 5% x multiple^3 a day (max 60%); players deliver at any Bounty Board (cheapest matching card of the inventory,
    not damaged / stolen, not their own bounty) and get the reward; expired / cancelled = reward back; board 25M.
  * tcgshop.ultimate.*: lategame/ultimate/*. Top card = most valuable at its standard print (no market trend); a Grade
    10 of each set's top card in own binders / inventory; once: 100B + numbered crown; announced.
Merges the keys below into en_us.json / es_es.json, keeping the files' line endings.
Usage: python tools/gen_lang_14_cardchase.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common/src/main/resources/assets/tcgshop/lang"

EN = {
    # ---------------------------------------------------------------- hub cards
    "tcgshop.empire.sys.cases.name": "Sealed cases",
    "tcgshop.empire.sys.cases.desc": "Cases of 6 or 12 booster boxes, opened as a show",
    "tcgshop.empire.sys.cases.info": "Buy factory-sealed cases of 6 or 12 booster boxes of any set, each with extra case toppers (god packs) sealed inside. Opening a case is a show: the boxes are opened one after another, every box's best pull is shown to you and to the players around you, and spectators can watch the case's best pulls grow box by box. All the cards go straight into your General Binder.",
    "tcgshop.empire.sys.mastersets.name": "Master sets",
    "tcgshop.empire.sys.mastersets.desc": "Every card of a set in every print: big rewards",
    "tcgshop.empire.sys.mastersets.info": "A master set is one copy of every card of a set in every print variant it really has and its packs can give: standard, reverse holo, Poké Ball, Master Ball and the other balls, 1st edition, Shadowless (a set without packs only needs the standard prints). Collect one (graded and error copies count) and claim a big reward for it, once per set: a fixed bonus plus a share of the master set's market value. You keep every card, but the copies you claim with are sealed: they keep their value and can be sold or traded, yet never count for a master set again.",
    "tcgshop.empire.sys.popbounty.name": "Pop bounties",
    "tcgshop.empire.sys.popbounty.desc": "Hire scouts to find a specific graded card",
    "tcgshop.empire.sys.popbounty.info": "Hire a scout to hunt down a graded copy of a card you want (the one you hold, one from your wishlist or a missing top card of the ultimate challenge) at Grade 9.0, 9.5 or 10. You pay the slab's market value plus the scout's commission. Every day the scout may find it; if the hunt runs out of time, the value part comes back to you and the commission is kept. Better scouts cost more but are faster and surer.",
    "tcgshop.empire.sys.finishes.name": "Premium slab finishes",
    "tcgshop.empire.sys.finishes.desc": "Gold, holographic and black diamond slabs (ULTRA expensive)",
    "tcgshop.empire.sys.finishes.info": "Have your best slabs re-cased in a premium finish: gold-plated, holographic or black diamond. Each finish multiplies the slab's value, needs a minimum grade and costs a huge fixed fee plus a share of the slab's value, so it only pays off on very valuable slabs. Hold the slab in a hand (the off hand while you use the phone) and choose the finish here.",
    "tcgshop.empire.sys.walloffame.name": "Wall of Fame",
    "tcgshop.empire.sys.walloffame.desc": "A wall display only for Grade 10 slabs; huge reputation",
    "tcgshop.empire.sys.walloffame.info": "Buy Wall of Fame frames: gold-and-velvet wall displays with three niches that only accept Grade 10 slabs. Hang them inside your shops and fill them: every Grade 10 slab on a frame adds a lot of reputation to the shop it hangs in. Only you can put slabs in, take them out or break your frames.",
    "tcgshop.empire.sys.errorpacks.name": "Premium packs & error cards",
    "tcgshop.empire.sys.errorpacks.desc": "Special packs: the only source of very rare, very valuable misprints",
    "tcgshop.empire.sys.errorpacks.info": "Buy premium packs of any set. They open like normal packs of the set, but every card has a small chance of being an error card: a miscut, an ink smear, a missing holo, a double print, a wrong back... Error cards only come from premium packs and are worth many times a normal copy.",
    "tcgshop.empire.sys.bounties.name": "Bounty board",
    "tcgshop.empire.sys.bounties.desc": "Post bounties for cards; NPCs and players bring them",
    "tcgshop.empire.sys.bounties.info": "Post bounties for the cards you want, with a minimum grade and a reward you pick as a multiple of their market value. NPC hunters may bring the card any day (the bigger the reward, the likelier), and any player can fill your bounty at a Bounty Board block with a card from their inventory. Buy Bounty Boards here and hang them where people pass.",
    "tcgshop.empire.sys.ultimate.name": "Ultimate collection",
    "tcgshop.empire.sys.ultimate.desc": "Own every set's top card at Grade 10: a unique reward",
    "tcgshop.empire.sys.ultimate.info": "The ultimate challenge for a collector: own a Grade 10 slab of the top card (the most valuable card) of every set there is. Complete it and claim a fortune and a unique, numbered Ultimate Collector's Crown, announced to the whole server. The slabs you claim with are sealed and never count for the challenge again.",

    # ---------------------------------------------------------------- shared
    "tcgshop.cards.err.disabled": "This system has been turned off on this server.",
    "tcgshop.cards.grade.any": "Any copy",
    "tcgshop.cards.no_targets": "No cards to choose from. Hold a card (the off hand works while you use the phone) or add cards to your wishlist in the General Binder. The top cards of the sets you have no Grade 10 of are listed too.",
    "tcgshop.cards.owed": "Money to collect: %s",
    "tcgshop.cards.claims": "%s waiting",
    "tcgshop.cards.collect": "Collect",
    "tcgshop.cards.collected": "Collected: %s item(s) to your inventory, and any money owed to your wallet.",
    "tcgshop.cards.pick_target": "Choose the card:",
    "tcgshop.cards.src.0": "in hand",
    "tcgshop.cards.src.1": "wishlist",
    "tcgshop.cards.src.2": "top card",

    # ---------------------------------------------------------------- sealed cases
    "item.tcgshop.sealed_case_6": "Sealed Case (6 boxes)",
    "item.tcgshop.sealed_case_12": "Sealed Case (12 boxes)",
    # %1$s = boxes, %2$s = set
    "item.tcgshop.sealed_case.named": "Sealed Case · %2$s (%1$s boxes)",
    "tcgshop.cases.tip.contents": "%1$s booster boxes (%2$s packs) + %3$s case topper(s): extra god packs",
    "tcgshop.cases.tip.open": "Right-click to open it as a show. Needs a General Binder: every card goes straight into it.",
    "tcgshop.cases.busy": "You are already opening a case.",
    "tcgshop.cases.dead_set": "This set can no longer be opened.",
    "tcgshop.cases.need_binder": "You need your own General Binder with you to open a case: thousands of cards go straight into it.",
    "tcgshop.cases.start": "You break the seal of a %1$s-box case of %2$s (%3$s topper(s))...",
    "tcgshop.cases.announce": "%1$s is opening a sealed case of %2$s booster boxes of %3$s!",
    "tcgshop.cases.box": "Box %1$s/%2$s · best: %3$s %4$s",
    "tcgshop.cases.topper": "CASE TOPPER %1$s/%2$s · %3$s %4$s",
    "tcgshop.cases.box_empty": "Box %1$s/%2$s opened.",
    "tcgshop.cases.topper_empty": "A case topper was opened.",
    "tcgshop.cases.done": "Case opened: %1$s boxes of %2$s, %3$s packs, %4$s cards, %5$s god pack(s). Value: %6$s. Best pulls:",
    "tcgshop.cases.announce_done": "%1$s opened a %2$s-box case of %3$s and pulled %4$s (%5$s)!",
    "tcgshop.cases.bought": "Bought a %1$s-box case of %2$s for %3$s. It is in your inventory.",
    "tcgshop.cases.info": "A sealed case holds 6 or 12 booster boxes of a set plus case toppers (extra god packs: %1$s in a 6-box case, %2$s in a 12-box case). Right-click it to open it as a show: one box every %3$s seconds, then the toppers; you and the players around you see each box's best pull, and spectators see the case's best pulls. Every card goes into your General Binder. The opening is saved after every box: if you log out (or the server restarts), it goes on when you come back.",
    "tcgshop.cases.stats": "Cases bought: %1$s · opened: %2$s · best pull: %3$s",
    "tcgshop.cases.box_price": "Box: %s",
    "tcgshop.cases.buy": "%1$s · %2$s",
    "tcgshop.watch.case": "Best pulls of a sealed case opening (so far)",
    "tcgshop.watch.premium": "A premium pack (error cards possible)",

    # ---------------------------------------------------------------- master sets
    "tcgshop.mastersets.info": "Collect one copy of every card of a set in every print variant it really has and its packs can give (the Base Set 4th print is not needed; a set without packs only needs the standard prints). Graded and error copies count; cards in your own General Binder, Personal Binder or inventory count, and nothing is taken. Reward, once per set: %1$s + %2$s of the master set's market value when you claim it. Claiming seals one copy of every print: sealed copies keep their value and can be sold or traded, but never count for a master set again, for anyone.",
    "tcgshop.mastersets.summary": "Claimed: %1$s · earned %2$s",
    "tcgshop.mastersets.row": "%1$s/%2$s prints",
    "tcgshop.mastersets.claim": "Claim · %s",
    "tcgshop.mastersets.claimed_row": "✔ Claimed",
    "tcgshop.mastersets.missing": "Missing: %1$s · %2$s",
    "tcgshop.mastersets.incomplete": "The master set of %s is not complete any more.",
    "tcgshop.mastersets.claimed": "Master set of %1$s complete! Reward: %2$s.",
    "tcgshop.mastersets.announce": "%1$s completed the master set of %2$s (%3$s prints)!",

    # ---------------------------------------------------------------- pop bounties
    "tcgshop.pop.tab.hire": "Hire a scout",
    "tcgshop.pop.tab.hunts": "Hunts %1$s/%2$s",
    "tcgshop.pop.intro": "Choose a card, the grade and a scout. You pay the slab's market value now plus the scout's commission. Each day of the hunt the scout may find it (also while you are offline): then a fresh slab of that card at that grade or better waits in «Hunts». If the hunt runs out of days, the value part comes back to you; the commission is kept.",
    "tcgshop.pop.grade": "Grade %s",
    "tcgshop.pop.scout.0": "Rookie scout",
    "tcgshop.pop.scout.1": "Pro scout",
    "tcgshop.pop.scout.2": "Legendary scout",
    "tcgshop.pop.scout_row": "Commission %1$s · up to %2$s days · %3$s chance a day",
    "tcgshop.pop.hire": "Hire for %1$s · %2$s",
    "tcgshop.pop.err.max": "You already have %s hunts running.",
    "tcgshop.pop.totals": "Found: %1$s · failed: %2$s",
    "tcgshop.pop.none": "No hunts running.",
    "tcgshop.pop.hunt_row": "%1$s · %2$s · %3$s day(s) left · %4$s",
    "tcgshop.pop.hired": "%1$s hired to find %2$s at Grade %3$s+. Paid: %4$s.",
    "tcgshop.pop.found": "Your %1$s found %2$s (worth %3$s)! Collect it in the Empire app (Pop bounties).",
    "tcgshop.pop.failed": "Your %1$s could not find %2$s at Grade %3$s+. %4$s comes back to you; the commission is kept.",

    # ---------------------------------------------------------------- bounty board
    "tcgshop.bounty.tab.post": "Post",
    "tcgshop.bounty.tab.mine": "My bounties %1$s/%2$s",
    "tcgshop.bounty.intro": "Post a bounty for a card: the reward is taken from your wallet now, plus a posting fee you don't get back. NPC hunters may bring the card any day, and any player can bring it to a Bounty Board. The card waits for you in «My bounties». After %s days without a taker the reward comes back.",
    "tcgshop.bounty.buy_board": "Buy a Bounty Board · %s",
    "tcgshop.bounty.k.value": "Market value",
    "tcgshop.bounty.k.reward_fee": "Reward + fee",
    "tcgshop.bounty.k.npc": "NPC chance a day",
    "tcgshop.bounty.post": "Post for %1$s · %2$s",
    "tcgshop.bounty.err.max": "You already have %s open bounties.",
    "tcgshop.bounty.totals": "Posted %1$s · by players %2$s · by NPCs %3$s · expired %4$s",
    "tcgshop.bounty.none": "No open bounties.",
    "tcgshop.bounty.row": "%1$s · reward %2$s · %3$s day(s) left · NPCs %4$s a day",
    "tcgshop.bounty.cancel": "Cancel",
    "tcgshop.bounty.posted": "Bounty posted for %1$s: reward %2$s (fee %3$s).",
    "tcgshop.bounty.cancelled": "Bounty for %1$s cancelled. %2$s comes back to you.",
    "tcgshop.bounty.board_bought": "Bounty Board bought for %s. It is in your inventory.",
    "tcgshop.bounty.npc_filled": "An NPC hunter brought %1$s for your bounty and took the %2$s reward. Collect it in the Empire app (Bounty board).",
    "tcgshop.bounty.expired": "Your bounty for %1$s expired. %2$s comes back to you.",
    "tcgshop.bounty.delivered": "You delivered %1$s and earned %2$s!",
    "tcgshop.bounty.player_filled": "%1$s brought %2$s for your bounty and took the %3$s reward. Collect it in the Empire app (Bounty board).",
    "tcgshop.bounty.no_card": "You don't have a matching card in your inventory.",
    "block.tcgshop.bounty_board": "Bounty Board",
    "tcgshop.board.title": "Bounty Board",
    "tcgshop.board.head": "Open bounties on this server: %s. Bring a matching card in your inventory and deliver it for the reward.",
    "tcgshop.board.empty": "No open bounties right now.",
    "tcgshop.board.row": "%1$s · posted by %2$s · %3$s day(s) left",
    "tcgshop.board.yours": "Your bounty",
    "tcgshop.board.deliver": "Deliver",

    # ---------------------------------------------------------------- premium slab finishes
    "tcgshop.finish.gold": "Gold-plated",
    "tcgshop.finish.holo": "Holographic",
    "tcgshop.finish.black_diamond": "Black diamond",
    "tcgshop.finish.none": "no finish",
    "tcgshop.finish.tooltip": "✦ %1$s slab (%2$s value)",
    "tcgshop.finish.held": "Grade %1$s · value %2$s without finish, now %3$s · %4$s",
    "tcgshop.finish.hold": "Hold a graded card in a hand (the off hand while the phone is in your main hand), then press ↻.",
    "tcgshop.finish.row": "%1$s value · from Grade %2$s · fee %3$s + %4$s of the value",
    "tcgshop.finish.after": "Value after: %s",
    "tcgshop.finish.apply": "Apply · %s",
    "tcgshop.finish.info": "One finish per slab: a better one replaces the old one (and costs its full fee). Cracking the slab removes the finish. Spent on finishes so far: %s.",
    "tcgshop.finish.err.hand": "Hold the slab you chose (it is no longer in your hand).",
    "tcgshop.finish.err.stack": "Only a single slab can be finished (not a stack).",
    "tcgshop.finish.err.grade": "This finish needs at least Grade %s.",
    "tcgshop.finish.err.better": "This slab already has this finish or a better one.",
    "tcgshop.finish.done": "%1$s finish applied for %2$s. The slab is now worth %3$s.",
    "tcgshop.finish.chat": "%1$s now shines in a %2$s finish!",

    # ---------------------------------------------------------------- Wall of Fame
    "block.tcgshop.wall_of_fame": "Wall of Fame",
    "tcgshop.wall.info": "A Wall of Fame frame shows three slabs and only accepts Grade 10 slabs. Hang it inside one of your shops: every Grade 10 slab on it adds %1$s reputation points to that shop (at most %2$s per shop). Right-click with a slab to put it in the niche you aim at (or the first free one if that one is taken), right-click with an empty hand to take it out. Only you can fill, empty or break your frames; when one is broken its slabs drop.",
    "tcgshop.wall.buy": "Buy a frame · %s",
    "tcgshop.wall.summary": "Bought %1$s · placed %2$s · %3$s slabs · %4$s",
    "tcgshop.wall.none": "No frames placed yet.",
    "tcgshop.wall.row": "%1$s, %2$s, %3$s (%4$s)",
    "tcgshop.wall.row_in": "%1$s slab(s) · %2$s · in one of your shops",
    "tcgshop.wall.row_out": "%1$s slab(s) · %2$s · not in one of your shops: no reputation",
    "tcgshop.wall.placed": "Wall of Fame placed. Right-click it with Grade 10 slabs to fill its niches.",
    "tcgshop.wall.not_owner": "This Wall of Fame belongs to %s.",
    "tcgshop.wall.only_tens": "Only Grade 10 slabs go on a Wall of Fame.",
    "tcgshop.wall.full": "This frame is full.",
    "tcgshop.wall.added": "%1$s is on the Wall of Fame (%2$s/%3$s) · %4$s",
    "tcgshop.wall.of": "Wall of Fame of %1$s · %2$s slab(s)",
    "tcgshop.wall.hint": "Right-click with a Grade 10 slab to put it in this niche.",
    "tcgshop.wall.bought": "Wall of Fame frame bought for %s. It is in your inventory.",
    "tcgshop.rep.walloffame": "Wall of Fame (Grade 10 slabs)",
    "tcgshop.rep.tip.walloffame": "Tip: every Grade 10 slab on a Wall of Fame of yours inside the shop adds reputation.",

    # ---------------------------------------------------------------- premium packs and error cards
    "item.tcgshop.premium_pack": "Premium Pack",
    "item.tcgshop.premium_pack.named": "Premium Pack · %s",
    "tcgshop.errorpacks.tip": "A pack of the set where any card may come out as an error card (misprint).",
    "tcgshop.errorpacks.tip_open": "Right-click to open it.",
    "tcgshop.errorpacks.tab.packs": "Packs",
    "tcgshop.errorpacks.tab.errors": "Error cards",
    "tcgshop.errorpacks.intro": "Premium pack price = the set's pack price %1$s (at least %2$s). It opens like a normal pack of the set, and each card has a %3$s chance of being an error card. Error cards come only from premium packs.",
    "tcgshop.errorpacks.each": "%s each",
    "tcgshop.errorpacks.buy": "x%1$s · %2$s",
    "tcgshop.errorpacks.stats": "Bought %1$s · opened %2$s · error cards %3$s · best: %4$s",
    "tcgshop.errorpacks.how": "Each card of a premium pack has a %s chance of being an error card. Its type decides how much it is worth: value = (normal value + the type's fixed value) × a multiplier drawn in the type's range. Both are stored on the card when you pull it.",
    "tcgshop.errorpacks.type_row": "%1$s to %2$s · +%3$s",
    "tcgshop.errorpacks.opened_binder": "Premium pack of %s opened (cards filed in your binder):",
    "tcgshop.errorpacks.opened_inv": "Premium pack of %s opened (cards in your inventory):",
    "tcgshop.errorpacks.error_tag": "ERROR: %1$s (%2$s)",
    "tcgshop.errorpacks.announce": "%1$s pulled an error card from a premium pack: %2$s %3$s (%4$s)!",
    "tcgshop.errorpacks.bought": "Bought %1$s premium pack(s) of %2$s for %3$s. They are in your inventory.",
    "tcgshop.misprint.tooltip": "⚠ Error card: %1$s (%2$s value)",
    "tcgshop.misprint.type.miscut": "Miscut",
    "tcgshop.misprint.type.ink_smear": "Ink smear",
    "tcgshop.misprint.type.missing_holo": "Missing holo",
    "tcgshop.misprint.type.off_center": "Off-center",
    "tcgshop.misprint.type.double_print": "Double print",
    "tcgshop.misprint.type.wrong_back": "Wrong back",
    "tcgshop.misprint.type.upside_down": "Upside-down back",
    "tcgshop.misprint.type.blank_back": "Blank back",
    "tcgshop.misprint.desc.miscut": "The sheet was cut off line: part of the next card shows on one edge.",
    "tcgshop.misprint.desc.ink_smear": "A streak of wet ink was dragged across the card.",
    "tcgshop.misprint.desc.missing_holo": "The holo foil layer was never applied.",
    "tcgshop.misprint.desc.off_center": "The artwork is printed far from the centre of the card.",
    "tcgshop.misprint.desc.double_print": "The card went through the press twice: a ghost image overlaps it.",
    "tcgshop.misprint.desc.wrong_back": "The back belongs to a different card game.",
    "tcgshop.misprint.desc.upside_down": "The back is printed upside down.",
    "tcgshop.misprint.desc.blank_back": "The back was never printed at all.",

    # ---------------------------------------------------------------- ultimate collection
    "item.tcgshop.ultimate_crown": "Ultimate Collector's Crown",
    "tcgshop.ultimate.crown.who": "Earned by %1$s · completer #%2$s · day %3$s",
    "tcgshop.ultimate.crown.tip": "For owning a Grade 10 of the top card of every set.",
    "tcgshop.ultimate.info": "Own a Grade 10 slab of the top card of each of the %1$s sets (the set's most valuable card at its standard print). Any print and any grading brand count, in your own General Binder, Personal Binder or inventory; you keep the slabs. Reward, once: %2$s and a unique, numbered Ultimate Collector's Crown. Claiming seals one Grade 10 slab of each top card: sealed slabs keep their value and can be sold or traded, but never count for the challenge again, for anyone.",
    "tcgshop.ultimate.done": "Completed! You are completer #%s of this server.",
    "tcgshop.ultimate.progress": "Top cards at Grade 10: %1$s/%2$s",
    "tcgshop.ultimate.claim": "Claim the crown",
    "tcgshop.ultimate.missing": "You are still missing %s top card(s) at Grade 10.",
    "tcgshop.ultimate.claimed": "Ultimate collection complete! %1$s and the Ultimate Collector's Crown #%2$s are yours.",
    "tcgshop.ultimate.announce": "%1$s completed the ULTIMATE COLLECTION: a Grade 10 of the top card of all %2$s sets! (completer #%3$s)",
}

ES = {
    # ---------------------------------------------------------------- hub cards
    "tcgshop.empire.sys.cases.name": "Cajas selladas de fábrica",
    "tcgshop.empire.sys.cases.desc": "Cajas de 6 o 12 booster boxes, abiertas como un show",
    "tcgshop.empire.sys.cases.info": "Compra cajas selladas de fábrica de 6 o 12 booster boxes de cualquier set, cada una con «case toppers» extra (sobres dios) sellados adentro. Abrir una caja es todo un show: las booster boxes se abren una tras otra, tú y los jugadores cercanos ven lo mejor de cada una, y los espectadores pueden ver cómo crecen los mejores pulls de la caja. Todas las cartas van directo a tu Binder General.",
    "tcgshop.empire.sys.mastersets.name": "Master sets",
    "tcgshop.empire.sys.mastersets.desc": "Todas las cartas de un set en todas sus impresiones: grandes premios",
    "tcgshop.empire.sys.mastersets.info": "Un master set es una copia de cada carta de un set en cada variante de impresión que realmente tiene y que puede salir de sus sobres: estándar, reverse holo, Poké Ball, Master Ball y las demás Balls, 1.ª edición, Shadowless (un set sin sobres solo pide las impresiones estándar). Junta uno (las copias gradeadas y las cartas con error cuentan) y reclama un gran premio, una vez por set: un bono fijo más una parte del valor de mercado del master set. Te quedas con todas las cartas, pero las copias con las que reclamas quedan selladas: conservan su valor y se pueden vender o intercambiar, pero ya no cuentan para ningún master set.",
    "tcgshop.empire.sys.popbounty.name": "Cazarrecompensas de slabs",
    "tcgshop.empire.sys.popbounty.desc": "Contrata buscadores para encontrar una carta gradeada en concreto",
    "tcgshop.empire.sys.popbounty.info": "Contrata a un buscador para que consiga una copia gradeada de la carta que quieres (la que tienes en la mano, una de tu lista de deseos o una carta top que te falte del desafío definitivo) en Grado 9.0, 9.5 o 10. Pagas el valor de mercado del slab más la comisión del buscador. Cada día puede encontrarlo; si la búsqueda se queda sin tiempo, te devuelven el valor y la comisión se pierde. Los mejores buscadores cobran más, pero son más rápidos y seguros.",
    "tcgshop.empire.sys.finishes.name": "Acabados premium de slab",
    "tcgshop.empire.sys.finishes.desc": "Slabs de oro, holográficos y diamante negro (ULTRA caros)",
    "tcgshop.empire.sys.finishes.info": "Haz que vuelvan a encapsular tus mejores slabs con un acabado premium: bañado en oro, holográfico o diamante negro. Cada acabado multiplica el valor del slab, pide un grado mínimo y cuesta una tarifa fija enorme más una parte del valor del slab, así que solo conviene en slabs muy valiosos. Sostén el slab en una mano (la mano secundaria mientras usas el teléfono) y elige el acabado aquí.",
    "tcgshop.empire.sys.walloffame.name": "Muro de la Fama",
    "tcgshop.empire.sys.walloffame.desc": "Una vitrina de pared solo para slabs de Grado 10; muchísima reputación",
    "tcgshop.empire.sys.walloffame.info": "Compra marcos del Muro de la Fama: vitrinas de pared de oro y terciopelo con tres nichos que solo aceptan slabs de Grado 10. Cuélgalos dentro de tus tiendas y llénalos: cada slab de Grado 10 en un marco le suma muchísima reputación a la tienda donde está. Solo tú puedes poner o sacar slabs y romper tus marcos.",
    "tcgshop.empire.sys.errorpacks.name": "Sobres premium y cartas con error",
    "tcgshop.empire.sys.errorpacks.desc": "Sobres especiales: la única fuente de errores de impresión rarísimos y valiosísimos",
    "tcgshop.empire.sys.errorpacks.info": "Compra sobres premium de cualquier set. Se abren como sobres normales del set, pero cada carta tiene una pequeña probabilidad de salir con error: mal cortada, con tinta corrida, sin holo, impresa dos veces, con el reverso equivocado... Las cartas con error solo salen de sobres premium y valen muchas veces más que una copia normal.",
    "tcgshop.empire.sys.bounties.name": "Tablón de recompensas",
    "tcgshop.empire.sys.bounties.desc": "Publica recompensas por cartas; NPCs y jugadores te las traen",
    "tcgshop.empire.sys.bounties.info": "Publica recompensas por las cartas que quieres, con un grado mínimo y una recompensa que eliges como un múltiplo de su valor de mercado. Los cazadores NPC pueden traerte la carta cualquier día (cuanto mayor la recompensa, más probable), y cualquier jugador puede cumplir tu recompensa en un Tablón de Recompensas con una carta de su inventario. Compra Tablones aquí y cuélgalos donde pase la gente.",
    "tcgshop.empire.sys.ultimate.name": "Colección definitiva",
    "tcgshop.empire.sys.ultimate.desc": "Ten la carta top de cada set en Grado 10: un premio único",
    "tcgshop.empire.sys.ultimate.info": "El desafío máximo de un coleccionista: tener un slab de Grado 10 de la carta top (la más valiosa) de cada set que existe. Complétalo y reclama una fortuna y una Corona del Coleccionista Definitivo única y numerada, anunciada a todo el servidor. Los slabs con los que reclamas quedan sellados y ya no cuentan para el desafío.",

    # ---------------------------------------------------------------- shared
    "tcgshop.cards.err.disabled": "Este sistema está desactivado en este servidor.",
    "tcgshop.cards.grade.any": "Cualquier copia",
    "tcgshop.cards.no_targets": "No hay cartas para elegir. Sostén una carta (la mano secundaria sirve mientras usas el teléfono) o agrega cartas a tu lista de deseos en el Binder General. También aparecen las cartas top de los sets de los que no tienes un Grado 10.",
    "tcgshop.cards.owed": "Dinero por cobrar: %s",
    "tcgshop.cards.claims": "%s esperando",
    "tcgshop.cards.collect": "Recoger",
    "tcgshop.cards.collected": "Recogido: %s objeto(s) a tu inventario, y el dinero pendiente a tu billetera.",
    "tcgshop.cards.pick_target": "Elige la carta:",
    "tcgshop.cards.src.0": "en la mano",
    "tcgshop.cards.src.1": "deseada",
    "tcgshop.cards.src.2": "carta top",

    # ---------------------------------------------------------------- sealed cases
    "item.tcgshop.sealed_case_6": "Caja sellada (6 booster boxes)",
    "item.tcgshop.sealed_case_12": "Caja sellada (12 booster boxes)",
    "item.tcgshop.sealed_case.named": "Caja sellada · %2$s (%1$s booster boxes)",
    "tcgshop.cases.tip.contents": "%1$s booster boxes (%2$s sobres) + %3$s case topper(s): sobres dios extra",
    "tcgshop.cases.tip.open": "Clic derecho para abrirla como un show. Necesitas un Binder General: todas las cartas van directo ahí.",
    "tcgshop.cases.busy": "Ya estás abriendo una caja.",
    "tcgshop.cases.dead_set": "Este set ya no se puede abrir.",
    "tcgshop.cases.need_binder": "Necesitas llevar tu propio Binder General para abrir una caja: miles de cartas van directo ahí.",
    "tcgshop.cases.start": "Rompes el sello de una caja de %1$s booster boxes de %2$s (%3$s topper(s))...",
    "tcgshop.cases.announce": "¡%1$s está abriendo una caja sellada de %2$s booster boxes de %3$s!",
    "tcgshop.cases.box": "Booster box %1$s/%2$s · lo mejor: %3$s %4$s",
    "tcgshop.cases.topper": "CASE TOPPER %1$s/%2$s · %3$s %4$s",
    "tcgshop.cases.box_empty": "Booster box %1$s/%2$s abierta.",
    "tcgshop.cases.topper_empty": "Se abrió un case topper.",
    "tcgshop.cases.done": "Caja abierta: %1$s booster boxes de %2$s, %3$s sobres, %4$s cartas, %5$s sobre(s) dios. Valor: %6$s. Lo mejor:",
    "tcgshop.cases.announce_done": "¡%1$s abrió una caja de %2$s booster boxes de %3$s y sacó %4$s (%5$s)!",
    "tcgshop.cases.bought": "Compraste una caja de %1$s booster boxes de %2$s por %3$s. Está en tu inventario.",
    "tcgshop.cases.info": "Una caja sellada trae 6 o 12 booster boxes de un set más case toppers (sobres dios extra: %1$s en la caja de 6, %2$s en la de 12). Dale clic derecho para abrirla como un show: una booster box cada %3$s segundos y después los toppers; tú y los jugadores cercanos ven lo mejor de cada booster box, y los espectadores ven los mejores pulls de la caja. Todas las cartas van a tu Binder General. La apertura se guarda después de cada booster box: si te desconectas (o el servidor se reinicia), sigue cuando vuelvas.",
    "tcgshop.cases.stats": "Cajas compradas: %1$s · abiertas: %2$s · mejor pull: %3$s",
    "tcgshop.cases.box_price": "Booster box: %s",
    "tcgshop.cases.buy": "%1$s · %2$s",
    "tcgshop.watch.case": "Lo mejor de una caja sellada (hasta ahora)",
    "tcgshop.watch.premium": "Un sobre premium (pueden salir cartas con error)",

    # ---------------------------------------------------------------- master sets
    "tcgshop.mastersets.info": "Junta una copia de cada carta de un set en cada variante de impresión que realmente tiene y que puede salir de sus sobres (la 4.ª impresión del Base Set no hace falta; un set sin sobres solo pide las impresiones estándar). Cuentan las copias gradeadas y con error, en tu propio Binder General, Binder Personal o inventario, y no se lleva ninguna. Premio, una vez por set: %1$s + el %2$s del valor de mercado del master set al reclamarlo. Al reclamar se sella una copia de cada impresión: las copias selladas conservan su valor y se pueden vender o intercambiar, pero ya no cuentan para ningún master set, de nadie.",
    "tcgshop.mastersets.summary": "Reclamados: %1$s · ganado %2$s",
    "tcgshop.mastersets.row": "%1$s/%2$s impresiones",
    "tcgshop.mastersets.claim": "Reclamar · %s",
    "tcgshop.mastersets.claimed_row": "✔ Reclamado",
    "tcgshop.mastersets.missing": "Falta: %1$s · %2$s",
    "tcgshop.mastersets.incomplete": "El master set de %s ya no está completo.",
    "tcgshop.mastersets.claimed": "¡Master set de %1$s completo! Premio: %2$s.",
    "tcgshop.mastersets.announce": "¡%1$s completó el master set de %2$s (%3$s impresiones)!",

    # ---------------------------------------------------------------- pop bounties
    "tcgshop.pop.tab.hire": "Contratar",
    "tcgshop.pop.tab.hunts": "Búsquedas %1$s/%2$s",
    "tcgshop.pop.intro": "Elige una carta, el grado y un buscador. Pagas ahora el valor de mercado del slab más la comisión del buscador. Cada día de la búsqueda puede encontrarlo (también mientras no estás conectado): entonces un slab nuevo de esa carta en ese grado o mejor te espera en «Búsquedas». Si se acaban los días, te devuelven el valor; la comisión se pierde.",
    "tcgshop.pop.grade": "Grado %s",
    "tcgshop.pop.scout.0": "Buscador novato",
    "tcgshop.pop.scout.1": "Buscador profesional",
    "tcgshop.pop.scout.2": "Buscador legendario",
    "tcgshop.pop.scout_row": "Comisión %1$s · hasta %2$s días · %3$s de probabilidad por día",
    "tcgshop.pop.hire": "Contratar por %1$s · %2$s",
    "tcgshop.pop.err.max": "Ya tienes %s búsquedas en curso.",
    "tcgshop.pop.totals": "Encontradas: %1$s · fallidas: %2$s",
    "tcgshop.pop.none": "No hay búsquedas en curso.",
    "tcgshop.pop.hunt_row": "%1$s · %2$s · quedan %3$s día(s) · %4$s",
    "tcgshop.pop.hired": "Contrataste a un %1$s para encontrar %2$s en Grado %3$s+. Pagaste %4$s.",
    "tcgshop.pop.found": "¡Tu %1$s encontró %2$s (vale %3$s)! Recógelo en la app Imperio (Cazarrecompensas de slabs).",
    "tcgshop.pop.failed": "Tu %1$s no pudo encontrar %2$s en Grado %3$s+. Te devuelven %4$s; la comisión se pierde.",

    # ---------------------------------------------------------------- bounty board
    "tcgshop.bounty.tab.post": "Publicar",
    "tcgshop.bounty.tab.mine": "Mis recompensas %1$s/%2$s",
    "tcgshop.bounty.intro": "Publica una recompensa por una carta: la recompensa sale de tu billetera ahora, más una tarifa de publicación que no se devuelve. Los cazadores NPC pueden traer la carta cualquier día, y cualquier jugador puede llevarla a un Tablón de Recompensas. La carta te espera en «Mis recompensas». Si en %s días nadie la cumple, te devuelven la recompensa.",
    "tcgshop.bounty.buy_board": "Comprar un Tablón de Recompensas · %s",
    "tcgshop.bounty.k.value": "Valor de mercado",
    "tcgshop.bounty.k.reward_fee": "Recompensa + tarifa",
    "tcgshop.bounty.k.npc": "Probabilidad NPC por día",
    "tcgshop.bounty.post": "Publicar por %1$s · %2$s",
    "tcgshop.bounty.err.max": "Ya tienes %s recompensas abiertas.",
    "tcgshop.bounty.totals": "Publicadas %1$s · por jugadores %2$s · por NPCs %3$s · vencidas %4$s",
    "tcgshop.bounty.none": "No tienes recompensas abiertas.",
    "tcgshop.bounty.row": "%1$s · recompensa %2$s · quedan %3$s día(s) · NPCs %4$s por día",
    "tcgshop.bounty.cancel": "Cancelar",
    "tcgshop.bounty.posted": "Recompensa publicada por %1$s: %2$s (tarifa %3$s).",
    "tcgshop.bounty.cancelled": "Recompensa por %1$s cancelada. Te devuelven %2$s.",
    "tcgshop.bounty.board_bought": "Compraste un Tablón de Recompensas por %s. Está en tu inventario.",
    "tcgshop.bounty.npc_filled": "Un cazador NPC trajo %1$s para tu recompensa y se llevó los %2$s. Recógela en la app Imperio (Tablón de recompensas).",
    "tcgshop.bounty.expired": "Tu recompensa por %1$s venció. Te devuelven %2$s.",
    "tcgshop.bounty.delivered": "¡Entregaste %1$s y ganaste %2$s!",
    "tcgshop.bounty.player_filled": "%1$s trajo %2$s para tu recompensa y se llevó los %3$s. Recógela en la app Imperio (Tablón de recompensas).",
    "tcgshop.bounty.no_card": "No tienes una carta que sirva en tu inventario.",
    "block.tcgshop.bounty_board": "Tablón de Recompensas",
    "tcgshop.board.title": "Tablón de Recompensas",
    "tcgshop.board.head": "Recompensas abiertas en este servidor: %s. Trae una carta que sirva en tu inventario y entrégala para cobrar.",
    "tcgshop.board.empty": "Ahora no hay recompensas abiertas.",
    "tcgshop.board.row": "%1$s · de %2$s · quedan %3$s día(s)",
    "tcgshop.board.yours": "Es tuya",
    "tcgshop.board.deliver": "Entregar",

    # ---------------------------------------------------------------- premium slab finishes
    "tcgshop.finish.gold": "Bañado en oro",
    "tcgshop.finish.holo": "Holográfico",
    "tcgshop.finish.black_diamond": "Diamante negro",
    "tcgshop.finish.none": "sin acabado",
    "tcgshop.finish.tooltip": "✦ Slab %1$s (valor %2$s)",
    "tcgshop.finish.held": "Grado %1$s · vale %2$s sin acabado, ahora %3$s · %4$s",
    "tcgshop.finish.hold": "Sostén una carta gradeada en una mano (la secundaria mientras el teléfono está en la principal) y toca ↻.",
    "tcgshop.finish.row": "valor %1$s · desde Grado %2$s · tarifa %3$s + %4$s del valor",
    "tcgshop.finish.after": "Valor después: %s",
    "tcgshop.finish.apply": "Aplicar · %s",
    "tcgshop.finish.info": "Un acabado por slab: uno mejor reemplaza al anterior (y cuesta su tarifa completa). Si rompes el slab, el acabado se pierde. Gastado en acabados hasta ahora: %s.",
    "tcgshop.finish.err.hand": "Sostén el slab que elegiste (ya no está en tu mano).",
    "tcgshop.finish.err.stack": "Solo se le puede poner acabado a un slab suelto (no a un stack).",
    "tcgshop.finish.err.grade": "Este acabado pide al menos Grado %s.",
    "tcgshop.finish.err.better": "Este slab ya tiene este acabado o uno mejor.",
    "tcgshop.finish.done": "Acabado %1$s aplicado por %2$s. Ahora el slab vale %3$s.",
    "tcgshop.finish.chat": "¡%1$s ahora brilla con un acabado %2$s!",

    # ---------------------------------------------------------------- Wall of Fame
    "block.tcgshop.wall_of_fame": "Muro de la Fama",
    "tcgshop.wall.info": "Un marco del Muro de la Fama muestra tres slabs y solo acepta slabs de Grado 10. Cuélgalo dentro de una de tus tiendas: cada slab de Grado 10 que tenga le suma %1$s puntos de reputación a esa tienda (máximo %2$s por tienda). Clic derecho con un slab para ponerlo en el nicho al que apuntas (o en el primero libre si ese está ocupado), clic derecho con la mano vacía para sacarlo. Solo tú puedes llenar, vaciar o romper tus marcos; si se rompe uno, sus slabs caen al suelo.",
    "tcgshop.wall.buy": "Comprar un marco · %s",
    "tcgshop.wall.summary": "Comprados %1$s · colocados %2$s · %3$s slabs · %4$s",
    "tcgshop.wall.none": "Todavía no colocaste ningún marco.",
    "tcgshop.wall.row": "%1$s, %2$s, %3$s (%4$s)",
    "tcgshop.wall.row_in": "%1$s slab(s) · %2$s · en una de tus tiendas",
    "tcgshop.wall.row_out": "%1$s slab(s) · %2$s · fuera de tus tiendas: no da reputación",
    "tcgshop.wall.placed": "Muro de la Fama colocado. Dale clic derecho con slabs de Grado 10 para llenar sus nichos.",
    "tcgshop.wall.not_owner": "Este Muro de la Fama es de %s.",
    "tcgshop.wall.only_tens": "En el Muro de la Fama solo van slabs de Grado 10.",
    "tcgshop.wall.full": "Este marco está lleno.",
    "tcgshop.wall.added": "%1$s está en el Muro de la Fama (%2$s/%3$s) · %4$s",
    "tcgshop.wall.of": "Muro de la Fama de %1$s · %2$s slab(s)",
    "tcgshop.wall.hint": "Clic derecho con un slab de Grado 10 para ponerlo en este nicho.",
    "tcgshop.wall.bought": "Compraste un marco del Muro de la Fama por %s. Está en tu inventario.",
    "tcgshop.rep.walloffame": "Muro de la Fama (slabs de Grado 10)",
    "tcgshop.rep.tip.walloffame": "Consejo: cada slab de Grado 10 en un Muro de la Fama tuyo dentro de la tienda suma reputación.",

    # ---------------------------------------------------------------- premium packs and error cards
    "item.tcgshop.premium_pack": "Sobre premium",
    "item.tcgshop.premium_pack.named": "Sobre premium · %s",
    "tcgshop.errorpacks.tip": "Un sobre del set en el que cualquier carta puede salir con error de impresión.",
    "tcgshop.errorpacks.tip_open": "Clic derecho para abrirlo.",
    "tcgshop.errorpacks.tab.packs": "Sobres",
    "tcgshop.errorpacks.tab.errors": "Cartas con error",
    "tcgshop.errorpacks.intro": "Precio del sobre premium = el precio del sobre del set %1$s (mínimo %2$s). Se abre como un sobre normal del set, y cada carta tiene un %3$s de probabilidad de salir con error. Las cartas con error solo salen de sobres premium.",
    "tcgshop.errorpacks.each": "%s c/u",
    "tcgshop.errorpacks.buy": "x%1$s · %2$s",
    "tcgshop.errorpacks.stats": "Comprados %1$s · abiertos %2$s · cartas con error %3$s · la mejor: %4$s",
    "tcgshop.errorpacks.how": "Cada carta de un sobre premium tiene un %s de probabilidad de salir con error. El tipo de error decide cuánto vale: valor = (valor normal + el valor fijo del tipo) × un multiplicador sorteado en el rango del tipo. Los dos quedan guardados en la carta cuando la sacas.",
    "tcgshop.errorpacks.type_row": "%1$s a %2$s · +%3$s",
    "tcgshop.errorpacks.opened_binder": "Sobre premium de %s abierto (cartas guardadas en tu binder):",
    "tcgshop.errorpacks.opened_inv": "Sobre premium de %s abierto (cartas en tu inventario):",
    "tcgshop.errorpacks.error_tag": "ERROR: %1$s (%2$s)",
    "tcgshop.errorpacks.announce": "¡%1$s sacó una carta con error de un sobre premium: %2$s %3$s (%4$s)!",
    "tcgshop.errorpacks.bought": "Compraste %1$s sobre(s) premium de %2$s por %3$s. Están en tu inventario.",
    "tcgshop.misprint.tooltip": "⚠ Carta con error: %1$s (valor %2$s)",
    "tcgshop.misprint.type.miscut": "Mal cortada",
    "tcgshop.misprint.type.ink_smear": "Tinta corrida",
    "tcgshop.misprint.type.missing_holo": "Sin holo",
    "tcgshop.misprint.type.off_center": "Descentrada",
    "tcgshop.misprint.type.double_print": "Doble impresión",
    "tcgshop.misprint.type.wrong_back": "Reverso equivocado",
    "tcgshop.misprint.type.upside_down": "Reverso al revés",
    "tcgshop.misprint.type.blank_back": "Reverso en blanco",
    "tcgshop.misprint.desc.miscut": "La hoja se cortó fuera de línea: en un borde se ve parte de la carta vecina.",
    "tcgshop.misprint.desc.ink_smear": "Una raya de tinta fresca se corrió sobre la carta.",
    "tcgshop.misprint.desc.missing_holo": "Nunca le pusieron la capa de foil holográfico.",
    "tcgshop.misprint.desc.off_center": "La ilustración quedó impresa muy lejos del centro.",
    "tcgshop.misprint.desc.double_print": "La carta pasó dos veces por la imprenta: una imagen fantasma se le encima.",
    "tcgshop.misprint.desc.wrong_back": "El reverso es de otro juego de cartas.",
    "tcgshop.misprint.desc.upside_down": "El reverso está impreso de cabeza.",
    "tcgshop.misprint.desc.blank_back": "El reverso nunca se imprimió.",

    # ---------------------------------------------------------------- ultimate collection
    "item.tcgshop.ultimate_crown": "Corona del Coleccionista Definitivo",
    "tcgshop.ultimate.crown.who": "Ganada por %1$s · coleccionista n.º %2$s · día %3$s",
    "tcgshop.ultimate.crown.tip": "Por tener un Grado 10 de la carta top de cada set.",
    "tcgshop.ultimate.info": "Ten un slab de Grado 10 de la carta top de cada uno de los %1$s sets (la carta más valiosa del set en su impresión estándar). Cuenta cualquier impresión y cualquier marca de gradeo, en tu propio Binder General, Binder Personal o inventario; te quedas con los slabs. Premio, una sola vez: %2$s y una Corona del Coleccionista Definitivo única y numerada. Al reclamar se sella un slab de Grado 10 de cada carta top: los slabs sellados conservan su valor y se pueden vender o intercambiar, pero ya no cuentan para el desafío, de nadie.",
    "tcgshop.ultimate.done": "¡Completada! Eres el coleccionista n.º %s de este servidor.",
    "tcgshop.ultimate.progress": "Cartas top en Grado 10: %1$s/%2$s",
    "tcgshop.ultimate.claim": "Reclamar la corona",
    "tcgshop.ultimate.missing": "Todavía te faltan %s carta(s) top en Grado 10.",
    "tcgshop.ultimate.claimed": "¡Colección definitiva completa! %1$s y la Corona del Coleccionista Definitivo n.º %2$s son tuyos.",
    "tcgshop.ultimate.announce": "¡%1$s completó la COLECCIÓN DEFINITIVA: un Grado 10 de la carta top de los %2$s sets! (coleccionista n.º %3$s)",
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
