#!/usr/bin/env python3
"""1.3 C4b late-game staff systems of the Empire app (en_us + es_es): staff training academy, staff happiness, general
manager, night shift, delivery drones and the card expert with the counterfeit sellers (FEATURES_1_3.md items 46, 47,
48, 49, 50, 54).

What each text describes, and where the code does it (defaults from config/tcgshop-staff.json, StaffConfig; unlock prices
from tcgshop-lategame.json empireUnlockPrices: academy 1B, happiness 750M, gmanager 5B, nightshift 1B, drones 2.5B,
cardexpert 1.2B). Everything is per shop, bought by the shop's owner only (ShopPeak.ownShop), saved in StaffState
(data/tcgshop_staff.dat); prepaid periods use overworld game time.
  * tcgshop.academy.*: lategame/staff/Academy + client/AcademyPanel. Course to level 1-5 costs 50M / 200M / 750M / 2.5B /
    8B and takes 1 / 2 / 3 / 5 / 7 in-game days; 2 courses at once per shop; the employee keeps working. Level = +8 %
    work speed each (StaffHub.workBonus via StaffRaises.workFactor: cashier walk + ring-up, guard chase, janitor walk +
    clean); the card expert gets +8 detection points and +2 blocks of sight per level instead. Lost when they leave
    (StaffRaises.forget hook).
  * tcgshop.happy.*: lategame/staff/Happiness + HappinessPanel. Break room 1.5B: +5 % work, +3 morale per paid day,
    raise requests 2 days later and 1 point smaller. Uniforms 300M / 1.2B / 5B: +3 / 6 / 10 % work, requests 1 / 2 / 3
    days later and 0 / 1 / 2 points smaller (a better set replaces the old one). Bonus 25M per employee: +30 morale now,
    +8 % work for 3 days (a new bonus restarts the period).
  * tcgshop.gm.*: lategame/staff/GeneralManager + ManagerPanel + LateStaffEntity. Hire 10B (includes 7 days), then 250M a
    day in blocks of 7, max 60 ahead. Runs the shop while open, loaded and with no owner / partner within 96 blocks of
    the core: customers keep coming (deal customers shop normally), it takes payments at the register (day and night),
    and every 20 s moves up to 24 items from chests / barrels / shulker boxes in the shop to the displays (same product
    top-up, refills of slots it saw sold out, optionally empty slots with the most valuable card / pack / box) and sets
    prices to market x (1 + markup) of the policy (-10 / 0 / +10 / +25 / +50 %, or Off; left alone within 1 %).
  * tcgshop.night.*: lategame/staff/NightShift + NightShiftPanel. Licence 750M; each night it is on, from nightfall the
    till pays 15M per hired employee + 20M + 20,000 per block of floor area (size x size); not enough = no shift that
    night. While it runs: cashiers stay on (ShopServer.onShift), arrivals x1.35, 35 % night owls (+2 products looked at,
    +12 tip chance points).
  * tcgshop.drones.*: lategame/staff/Drones + DronesPanel + DroneEntity. Hub 2B (comes with 1 drone), drones 400M each
    (max 8), range 64 / 128 / 256 / 512 / 1024 blocks (upgrades 500M / 1.5B / 4B / 10B), speed 4 / 6 / 9 / 13 / 18 blocks
    a second (same prices). Every 30 s an open, loaded shop with a free drone gets an order with chance 35 % x (1 + 0.2
    x range level): one product priced at most 1.3x market leaves the display; on arrival the till gets the price (NPC
    sale) + fee = price x 3 % x distance / 64 (max 50 % of the price). Trip = distance / speed each way.
  * tcgshop.expert.* / tcgshop.fake.*: lategame/staff/CardExpert + ExpertPanel + Counterfeits. Hire 1.5B (includes 7
    days), then 40M a day. Patrols like a guard, checks each counterfeit seller in sight (12 blocks + 2 per level, line of
    sight) once: 55 % + 8 per level (max 98 %) = caught and thrown out. Counterfeiters (owners in the late game only):
    20 % of sellers of one ungraded card worth >= 25,000, prices x0.85 (not under the sell floor); nothing shows it in
    the deal; bought = marked counterfeit, worth 1, refused for grading.
Merges the keys below into en_us.json / es_es.json, keeping the files' line endings.
Usage: python tools/gen_lang_14_staff.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common" / "src" / "main" / "resources" / "assets" / "tcgshop" / "lang"

EN = {
    # ---------------------------------------------------------------- Empire hub entries
    "tcgshop.empire.sys.academy.name": "Staff academy",
    "tcgshop.empire.sys.academy.desc": "Train your employees for days: permanent levels",
    "tcgshop.empire.sys.academy.info": "Send your cashiers, guards, janitors and card expert to the academy. Each course takes a few in-game days and gives the employee a permanent level (up to 5) while they work for you: trained staff work faster, and a trained card expert sees through more fakes from farther away. Employees keep working while they study. Every level costs more than the one before.",
    "tcgshop.empire.sys.happiness.name": "Staff happiness",
    "tcgshop.empire.sys.happiness.desc": "Break room, uniforms and bonuses: better work, fewer raise requests",
    "tcgshop.empire.sys.happiness.info": "Keep your staff happy: build a break room, give them smart, premium or designer uniforms and pay cash bonuses. Happy employees work faster, recover morale sooner and ask for raises less often and for less.",
    "tcgshop.empire.sys.gmanager.name": "General manager",
    "tcgshop.empire.sys.gmanager.desc": "Runs your shop while you are away: register, restocking, prices",
    "tcgshop.empire.sys.gmanager.info": "Hire a general manager for a shop. While you and your partners are away (but the shop is still loaded) the manager keeps it running: customers keep coming, the manager takes payments at the register day and night, restocks the displays from the chests in the shop and keeps your prices on the policy you choose. Very expensive.",
    "tcgshop.empire.sys.nightshift.name": "Night shift",
    "tcgshop.empire.sys.nightshift.desc": "Open at night: night owls, night staff and lighting costs",
    "tcgshop.empire.sys.nightshift.info": "Get a night licence for a shop. On every night the shift is on, the till pays the night staff and the lighting at nightfall; then your cashiers keep working until dawn, more customers come and many of them are night owls who look around longer and tip more often.",
    "tcgshop.empire.sys.drones.name": "Delivery drones",
    "tcgshop.empire.sys.drones.desc": "Phone orders delivered by drone; range and speed upgrades",
    "tcgshop.empire.sys.drones.info": "Build a drone hub at a shop and people in the area start ordering your products by phone. A drone takes each order from your displays to the customer's home and you are paid the display price plus a delivery fee when it arrives, even while you are away. Buy more drones and upgrade their range (more orders, bigger fees) and speed (shorter trips).",
    "tcgshop.empire.sys.cardexpert.name": "Card expert",
    "tcgshop.empire.sys.cardexpert.desc": "Patrols the shop and catches sellers of fake cards",
    "tcgshop.empire.sys.cardexpert.info": "In the late game some customers who come to sell you a card bring a counterfeit, and nothing in the deal tells you. A counterfeit you buy is worth nothing and graders refuse it. Hire a card expert: it patrols your shop like a guard and, when it sees through a counterfeiter, throws them out before you pay.",

    # ---------------------------------------------------------------- shared
    "tcgshop.lstaff.unpaid": "not paid",
    "tcgshop.role.manager": "General manager",
    "tcgshop.role.card_expert": "Card expert",
    "tcgshop.role.night_owl": "Night owl",
    "entity.tcgshop.late_staff": "Late-game staff",
    "entity.tcgshop.delivery_drone": "Delivery drone",
    "tcgshop.status.shift_night_on": "Night (night shift)",

    # ---------------------------------------------------------------- academy
    "tcgshop.academy.info": "Choose an employee and pay for a course to their next level. Every level gives +%1$s work speed (cashiers walk and ring customers up faster, guards chase faster, janitors walk and clean faster); for a card expert it adds detection chance and sight range. Up to %2$s courses run at once per shop; the employee keeps working while studying and the level is theirs while they work for you.",
    "tcgshop.academy.seats": "Courses running: %1$s/%2$s",
    "tcgshop.academy.no_staff": "This shop has no employees yet. Hire cashiers, guards or janitors in the Shop app (or a card expert here in the Empire app).",
    "tcgshop.academy.row": "%1$s · %2$s · Level %3$s/%4$s",
    "tcgshop.academy.role.cashier": "Cashier",
    "tcgshop.academy.role.guard": "Guard",
    "tcgshop.academy.role.janitor": "Janitor",
    "tcgshop.academy.role.expert": "Card expert",
    "tcgshop.academy.eff.none": "No training yet.",
    "tcgshop.academy.eff.work": "Works %s faster.",
    "tcgshop.academy.eff.expert": "+%1$s detection chance, +%2$s blocks of sight.",
    "tcgshop.academy.course": "Studying for level %1$s: %2$s left",
    "tcgshop.academy.soon": "finishing",
    "tcgshop.academy.top": "Top level reached.",
    "tcgshop.academy.can": "Ready for the next course.",
    "tcgshop.academy.train": "Train to level %1$s (%2$s days): %3$s",
    "tcgshop.academy.spent": "Spent on courses at this shop: %s",
    "tcgshop.academy.started": "%1$s started the course to level %2$s (%3$s days) for %4$s.",
    "tcgshop.academy.done": "%1$s finished the academy course and is now level %2$s.",
    "tcgshop.academy.err.gone": "That employee no longer works at this shop.",
    "tcgshop.academy.err.seats": "This shop already has %s courses running. Wait until one ends.",

    # ---------------------------------------------------------------- happiness
    "tcgshop.happy.info": "Happy staff work better. A break room and uniforms are bought once per shop and work for every employee there (cashiers, guards and janitors); a cash bonus lifts everyone's morale at once and makes them work faster for a few days. The break room and uniforms also make raise requests come later and ask for less.",
    "tcgshop.happy.summary": "Staff: %s employees",
    "tcgshop.happy.morale": "Average morale %1$s/100 · lowest %2$s/100",
    "tcgshop.happy.effects": "Now: +%1$s work speed · raise requests %2$s days later · %3$s points smaller",
    "tcgshop.happy.room": "Break room",
    "tcgshop.happy.room_eff": "+%1$s work speed, +%2$s morale every paid day, raise requests %3$s days later and %4$s point(s) smaller.",
    "tcgshop.happy.owned": "Built.",
    "tcgshop.happy.build": "Build the break room: %s",
    "tcgshop.happy.uniform.0": "Smart uniforms",
    "tcgshop.happy.uniform.1": "Premium uniforms",
    "tcgshop.happy.uniform.2": "Designer uniforms",
    "tcgshop.happy.uniform_eff": "+%1$s work speed, raise requests %2$s days later and %3$s point(s) smaller.",
    "tcgshop.happy.wearing": "Your staff wear these.",
    "tcgshop.happy.replaced": "Replaced by a better set.",
    "tcgshop.happy.buy": "Buy: %s",
    "tcgshop.happy.upgrade": "Upgrade to these: %s",
    "tcgshop.happy.bonus": "Cash bonus",
    "tcgshop.happy.bonus_eff": "%1$s per employee: +%2$s morale at once and +%3$s work speed for %4$s days. A new bonus starts the days again (they do not add up).",
    "tcgshop.happy.bonus_left": "Bonus effect: %s left",
    "tcgshop.happy.pay_bonus": "Pay a bonus to %1$s employees: %2$s",
    "tcgshop.happy.room_built": "The staff break room is ready (%s).",
    "tcgshop.happy.uniform_bought": "Your staff wear their new %1$s (%2$s).",
    "tcgshop.happy.bonus_paid": "You paid a bonus to %1$s employees (%2$s). They will work faster for %3$s days.",
    "tcgshop.happy.err.no_staff": "This shop has no cashiers, guards or janitors to pay a bonus to.",

    # ---------------------------------------------------------------- general manager
    "tcgshop.gm.info": "The general manager runs the shop only while it is open, its area is loaded and neither you nor a partner is within %1$s blocks of the core. Then customers keep coming (hagglers, sellers and collectors who want a deal shop like normal customers: the manager does not haggle), the manager takes payments at the register day and night, and every %2$s seconds moves up to %3$s items from the chests, barrels and shulker boxes inside the shop to the displays and reprices them.",
    "tcgshop.gm.title": "General manager",
    "tcgshop.gm.terms": "Salary %1$s a day, paid in advance %2$s days at a time (at most %3$s days ahead). The hiring fee includes the first %2$s days.",
    "tcgshop.gm.hire": "Hire a general manager: %s",
    "tcgshop.gm.name": "%s · general manager",
    "tcgshop.gm.paid": "Salary paid for %1$s (%2$s a day)",
    "tcgshop.gm.st.works": "Running the shop right now.",
    "tcgshop.gm.st.unpaid": "Not working: the salary is not paid.",
    "tcgshop.gm.st.here": "Waiting: you or a partner are at the shop, so you run it yourselves.",
    "tcgshop.gm.st.closed": "Waiting: the shop is closed.",
    "tcgshop.gm.st.unloaded": "Waiting: the shop's area is not loaded (nobody is near enough).",
    "tcgshop.gm.stats": "Items restocked: %1$s · prices changed: %2$s",
    "tcgshop.gm.extend": "Pay %1$s more days: %2$s",
    "tcgshop.gm.policy": "Price policy",
    "tcgshop.gm.policy.off": "Off",
    "tcgshop.gm.policy.off_desc": "The manager does not touch your prices.",
    "tcgshop.gm.policy.desc": "Every product is priced at its market value %s (a price within 1%% of that is left alone).",
    "tcgshop.gm.fill_on": "Fill empty slots: ON",
    "tcgshop.gm.fill_off": "Fill empty slots: OFF",
    "tcgshop.gm.fill_desc": "The manager always tops up slots of the same product and refills slots it saw holding a product that sold out. With this on it also puts the most valuable card, pack or box from the stockroom on other empty slots. Keep the stock in chests, barrels or shulker boxes inside the shop.",
    "tcgshop.gm.hired": "%1$s is your new general manager (%2$s, %3$s days of salary included).",
    "tcgshop.gm.extended": "Salary paid: %1$s days left (%2$s).",

    # ---------------------------------------------------------------- night shift
    "tcgshop.night.info": "With the night shift on, at nightfall the shop's till pays the night staff and the lighting. That night, until dawn, your cashiers keep working, %1$s more customers come and %2$s of them are night owls who look at %3$s more products and get +%4$s tip chance at checkout. If the till cannot pay, there is no night shift that night. A closed shop pays nothing.",
    "tcgshop.night.title": "Night shift",
    "tcgshop.night.cost": "One night costs %1$s: %2$s employees x %3$s plus lighting (%4$s + %5$s x %6$s blocks x %7$s).",
    "tcgshop.night.buy": "Buy the night licence: %s",
    "tcgshop.night.st.off": "Turned off.",
    "tcgshop.night.st.running": "The night shift is running tonight.",
    "tcgshop.night.st.unpaid": "It is night but the shift is not paid (not enough money in the till, or the shop is closed).",
    "tcgshop.night.st.waiting": "On: it starts at nightfall.",
    "tcgshop.night.till": "Shop till: %s",
    "tcgshop.night.stats": "Nights run: %1$s · spent: %2$s",
    "tcgshop.night.turn_on": "Turn the night shift on",
    "tcgshop.night.turn_off": "Turn the night shift off",
    "tcgshop.night.licensed": "Night licence bought (%1$s). The night shift is on; each night costs %2$s from the till.",
    "tcgshop.night.no_money": "No night shift tonight: it costs %1$s and the shop's till has %2$s.",
    "tcgshop.night.started": "The night shift starts: %s paid from the till for the night staff and the lighting.",

    # ---------------------------------------------------------------- drones
    "tcgshop.drones.info": "Every %1$s seconds a shop that is open, loaded and has a free drone gets a phone order with a %2$s chance (%3$s more per range level). The customer orders one product from your displays priced at most %4$s its market value; it leaves the display at once and a drone flies it over. When it arrives you get the display price plus a delivery fee of %5$s of the price per 64 blocks (at most %6$s) into the till, even while you are away.",
    "tcgshop.drones.hub": "Drone hub",
    "tcgshop.drones.hub_desc": "Comes with your first drone. Each drone carries one order at a time.",
    "tcgshop.drones.buy_hub": "Build the drone hub: %s",
    "tcgshop.drones.fleet": "Drones: %1$s/%2$s · flying: %3$s",
    "tcgshop.drones.specs": "Range %1$s blocks (level %2$s) · speed %3$s blocks/s (level %4$s)",
    "tcgshop.drones.stats": "Deliveries: %1$s · earned: %2$s",
    "tcgshop.drones.st.on": "Taking phone orders.",
    "tcgshop.drones.st.off": "Paused: no new orders.",
    "tcgshop.drones.buy_drone": "Buy a drone: %s",
    "tcgshop.drones.up_range": "Range level %1$s (%2$s blocks): %3$s",
    "tcgshop.drones.up_speed": "Speed level %1$s (%2$s blocks/s): %3$s",
    "tcgshop.drones.turn_on": "Take phone orders",
    "tcgshop.drones.turn_off": "Pause phone orders",
    "tcgshop.drones.none_flying": "No drone is flying right now.",
    "tcgshop.drones.flying": "In flight",
    "tcgshop.drones.flight_out": "%1$s · %2$s blocks · %3$s · arrives in %4$s",
    "tcgshop.drones.flight_back": "%1$s delivered (%3$s) · back in %4$s",
    "tcgshop.drones.secs": "%ss",
    "tcgshop.drones.order": "Phone order: %1$s for %2$s, %3$s blocks away. A drone takes off!",
    "tcgshop.drones.delivered": "Drone delivery: %1$s, %2$s + %3$s fee into the till.",
    "tcgshop.drones.bought.hub": "Drone hub built (%1$s), with your first drone.",
    "tcgshop.drones.bought.drone": "New drone bought (%1$s). You now have %2$s.",
    "tcgshop.drones.bought.range": "Range upgraded (%1$s): %3$s blocks.",
    "tcgshop.drones.bought.speed": "Speed upgraded (%1$s): %4$s blocks a second.",

    # ---------------------------------------------------------------- card expert and counterfeits
    "tcgshop.expert.info": "The card expert patrols your shop like a guard. Each counterfeit seller who comes within its sight (%2$s blocks to start, with a clear view) is checked once: with a %1$s chance to start, the expert sees through them, walks up to them and throws them out before you can buy the fake. Academy levels improve both. %3$s",
    "tcgshop.expert.fakes_on": "Counterfeiters only visit shops of owners in the late game: about %1$s of the customers who sell you one ungraded card worth %2$s or more bring a fake, often at a tempting price.",
    "tcgshop.expert.fakes_off": "Counterfeit sellers are turned off on this server.",
    "tcgshop.expert.losses": "Fakes bought at this shop: %1$s (%2$s lost)",
    "tcgshop.expert.title": "Card expert",
    "tcgshop.expert.terms": "Wage %1$s a day, paid in advance %2$s days at a time (at most %3$s days ahead). The hiring fee includes the first %2$s days.",
    "tcgshop.expert.hire": "Hire a card expert: %s",
    "tcgshop.expert.name": "%1$s · card expert · level %2$s",
    "tcgshop.expert.paid": "Wage paid for %1$s (%2$s a day)",
    "tcgshop.expert.st.works": "On patrol.",
    "tcgshop.expert.st.unpaid": "Not working: the wage is not paid.",
    "tcgshop.expert.skill": "Sees through a fake: %1$s · sight: %2$s blocks",
    "tcgshop.expert.stats": "Counterfeiters caught: %1$s · fakes stopped worth %2$s",
    "tcgshop.expert.extend": "Pay %1$s more days: %2$s",
    "tcgshop.expert.train_hint": "Train your expert in the Staff academy to catch more counterfeiters from farther away.",
    "tcgshop.expert.hired": "%1$s is your new card expert (%2$s, %3$s days of wages included).",
    "tcgshop.expert.extended": "Wage paid: %1$s days left (%2$s).",
    "tcgshop.expert.caught": "%1$s caught %2$s trying to sell you a counterfeit card (asking %3$s) and threw them out.",
    "tcgshop.expert.caught_line": "Your card expert caught %s with a fake card.",
    "tcgshop.fake.title": "Counterfeit card",
    "tcgshop.fake.bought": "The %1$s you bought from %2$s for %3$s is a counterfeit! It is worth nothing. A card expert would have caught it.",
    "tcgshop.fake.bought_missed": "The %1$s you bought from %2$s for %3$s is a counterfeit! Your card expert never got a good look at the seller.",
    "tcgshop.fake.tooltip": "COUNTERFEIT · worthless",
    "tcgshop.fake.tooltip_desc": "A fake. Graders refuse it.",
    "tcgshop.fake.tooltip_from": "A fake sold to you by %s. Graders refuse it.",
    "tcgshop.fake.grade_refused": "%s counterfeit card(s) refused: graders do not accept fakes.",

    # ---------------------------------------------------------------- what the NPCs say
    "tcgshop.lstaff.say.manager.0": "Shelves full, prices right, till balanced. Go enjoy yourself, boss.",
    "tcgshop.lstaff.say.manager.1": "I keep the stockroom chests in order. Leave the boxes there and I'll do the rest.",
    "tcgshop.lstaff.say.manager.2": "Your shop never sleeps while I'm here.",
    "tcgshop.lstaff.say.manager.3": "I checked the market this morning. Our prices follow your policy.",
    "tcgshop.lstaff.say.manager.4": "A sold-out slot is a sad slot. I refill them as soon as I see them.",
    "tcgshop.lstaff.say.manager.5": "When you're here, you're in charge. When you're away, I am.",
    "tcgshop.lstaff.say.manager.6": "I don't haggle. Fair prices, quick checkout, happy customers.",
    "tcgshop.lstaff.say.manager.7": "Report: everything under control. As usual.",
    "tcgshop.lstaff.say.expert.0": "Centering, edges, holo pattern, card stock... a fake always gives itself away.",
    "tcgshop.lstaff.say.expert.1": "Hold it to the light. A real card never glows like cheap plastic.",
    "tcgshop.lstaff.say.expert.2": "Counterfeiters love a too-good-to-be-true price. I love catching them.",
    "tcgshop.lstaff.say.expert.3": "Gloves on. Fingerprints ruin evidence and collectibles alike.",
    "tcgshop.lstaff.say.expert.4": "The font on the attack numbers. That's where most fakes slip.",
    "tcgshop.lstaff.say.expert.5": "I keep walking around. A fake seller can't hide from my loupe forever.",
    "tcgshop.lstaff.say.expert.6": "More training means sharper eyes. Just saying.",
    "tcgshop.lstaff.say.expert.7": "Real holo shifts colour when you tilt it. Printed holo just sits there.",
    "tcgshop.lstaff.say.spotted.0": "Hold on... let me see that card.",
    "tcgshop.lstaff.say.spotted.1": "That print looks off. Wait right there!",
    "tcgshop.lstaff.say.spotted.2": "Hey, you with the card! A word, please.",
    "tcgshop.lstaff.say.spotted.3": "Something's not right with that holo...",
    "tcgshop.lstaff.say.caught.0": "Fake! Out of this shop, %s, and take your printer with you.",
    "tcgshop.lstaff.say.caught.1": "Nice try, %s. The back is the wrong shade of blue. Out!",
    "tcgshop.lstaff.say.caught.2": "Counterfeit, plain and simple. Goodbye, %s.",
    "tcgshop.lstaff.say.caught.3": "%s, nobody sells fakes in this shop while I'm on duty.",
    "tcgshop.lstaff.say.caught.4": "Wrong card stock, blurry text. Leave now, %s.",
    "tcgshop.lstaff.say.caught.5": "I've seen better fakes in a cereal box, %s. Out you go.",
}

ES = {
    # ---------------------------------------------------------------- Empire hub entries
    "tcgshop.empire.sys.academy.name": "Academia del personal",
    "tcgshop.empire.sys.academy.desc": "Capacita a tus empleados durante días: niveles permanentes",
    "tcgshop.empire.sys.academy.info": "Manda a tus cajeros, guardias, conserjes y a tu experto en cartas a la academia. Cada curso dura unos días del juego y le da al empleado un nivel permanente (hasta 5) mientras trabaje para ti: el personal capacitado trabaja más rápido y un experto capacitado detecta más falsificaciones desde más lejos. Los empleados siguen trabajando mientras estudian. Cada nivel cuesta más que el anterior.",
    "tcgshop.empire.sys.happiness.name": "Felicidad del personal",
    "tcgshop.empire.sys.happiness.desc": "Sala de descanso, uniformes y bonos: mejor trabajo y menos pedidos de aumento",
    "tcgshop.empire.sys.happiness.info": "Mantén contento a tu personal: construye una sala de descanso, dales uniformes elegantes, premium o de diseñador y págales bonos en efectivo. Los empleados contentos trabajan más rápido, recuperan la moral antes y piden aumentos con menos frecuencia y por menos.",
    "tcgshop.empire.sys.gmanager.name": "Gerente general",
    "tcgshop.empire.sys.gmanager.desc": "Lleva tu tienda mientras no estás: caja, reabastecimiento, precios",
    "tcgshop.empire.sys.gmanager.info": "Contrata un gerente general para una tienda. Mientras tú y tus socios no están (pero la tienda sigue cargada), el gerente la mantiene funcionando: siguen llegando clientes, el gerente cobra en la caja de día y de noche, reabastece los exhibidores desde los cofres de la tienda y mantiene tus precios con la política que elijas. Carísimo.",
    "tcgshop.empire.sys.nightshift.name": "Turno nocturno",
    "tcgshop.empire.sys.nightshift.desc": "Abre de noche: noctámbulos, personal nocturno y costos de iluminación",
    "tcgshop.empire.sys.nightshift.info": "Saca una licencia nocturna para una tienda. Cada noche que el turno esté activado, al anochecer la caja paga al personal nocturno y la iluminación; luego tus cajeros siguen trabajando hasta el amanecer, llegan más clientes y muchos son noctámbulos que miran más tiempo y dejan propina más seguido.",
    "tcgshop.empire.sys.drones.name": "Drones de reparto",
    "tcgshop.empire.sys.drones.desc": "Pedidos por teléfono entregados por dron; mejoras de alcance y velocidad",
    "tcgshop.empire.sys.drones.info": "Construye una base de drones en una tienda y la gente de la zona empieza a pedir tus productos por teléfono. Un dron lleva cada pedido desde tus exhibidores hasta la casa del cliente y te pagan el precio del exhibidor más una tarifa de envío cuando llega, aunque no estés. Compra más drones y mejora su alcance (más pedidos, tarifas más altas) y su velocidad (viajes más cortos).",
    "tcgshop.empire.sys.cardexpert.name": "Experto en cartas",
    "tcgshop.empire.sys.cardexpert.desc": "Patrulla la tienda y atrapa a quienes venden cartas falsas",
    "tcgshop.empire.sys.cardexpert.info": "En la etapa final algunos clientes que vienen a venderte una carta traen una falsificación, y nada en el trato te lo indica. Una falsificación que compres no vale nada y los evaluadores la rechazan. Contrata un experto en cartas: patrulla tu tienda como un guardia y, cuando descubre a un falsificador, lo echa antes de que pagues.",

    # ---------------------------------------------------------------- shared
    "tcgshop.lstaff.unpaid": "sin pagar",
    "tcgshop.role.manager": "Gerente general",
    "tcgshop.role.card_expert": "Experto en cartas",
    "tcgshop.role.night_owl": "Noctámbulo",
    "entity.tcgshop.late_staff": "Personal de élite",
    "entity.tcgshop.delivery_drone": "Dron de reparto",
    "tcgshop.status.shift_night_on": "De noche (turno nocturno)",

    # ---------------------------------------------------------------- academy
    "tcgshop.academy.info": "Elige un empleado y paga un curso para su siguiente nivel. Cada nivel da +%1$s de velocidad de trabajo (los cajeros caminan y cobran más rápido, los guardias persiguen más rápido, los conserjes caminan y limpian más rápido); a un experto en cartas le suma probabilidad de detección y alcance de vista. Hasta %2$s cursos a la vez por tienda; el empleado sigue trabajando mientras estudia y el nivel es suyo mientras trabaje para ti.",
    "tcgshop.academy.seats": "Cursos en marcha: %1$s/%2$s",
    "tcgshop.academy.no_staff": "Esta tienda todavía no tiene empleados. Contrata cajeros, guardias o conserjes en la app Tienda (o un experto en cartas aquí, en la app Imperio).",
    "tcgshop.academy.row": "%1$s · %2$s · Nivel %3$s/%4$s",
    "tcgshop.academy.role.cashier": "Cajero",
    "tcgshop.academy.role.guard": "Guardia",
    "tcgshop.academy.role.janitor": "Conserje",
    "tcgshop.academy.role.expert": "Experto en cartas",
    "tcgshop.academy.eff.none": "Todavía sin capacitación.",
    "tcgshop.academy.eff.work": "Trabaja un %s más rápido.",
    "tcgshop.academy.eff.expert": "+%1$s de probabilidad de detección, +%2$s bloques de vista.",
    "tcgshop.academy.course": "Estudiando para el nivel %1$s: faltan %2$s",
    "tcgshop.academy.soon": "terminando",
    "tcgshop.academy.top": "Nivel máximo alcanzado.",
    "tcgshop.academy.can": "Listo para el siguiente curso.",
    "tcgshop.academy.train": "Capacitar al nivel %1$s (%2$s días): %3$s",
    "tcgshop.academy.spent": "Gastado en cursos en esta tienda: %s",
    "tcgshop.academy.started": "%1$s empezó el curso al nivel %2$s (%3$s días) por %4$s.",
    "tcgshop.academy.done": "%1$s terminó el curso de la academia y ahora es nivel %2$s.",
    "tcgshop.academy.err.gone": "Ese empleado ya no trabaja en esta tienda.",
    "tcgshop.academy.err.seats": "Esta tienda ya tiene %s cursos en marcha. Espera a que termine uno.",

    # ---------------------------------------------------------------- happiness
    "tcgshop.happy.info": "El personal contento trabaja mejor. La sala de descanso y los uniformes se compran una vez por tienda y sirven para todos sus empleados (cajeros, guardias y conserjes); un bono en efectivo sube la moral de todos de inmediato y los hace trabajar más rápido por unos días. La sala de descanso y los uniformes además hacen que los pedidos de aumento lleguen más tarde y sean más chicos.",
    "tcgshop.happy.summary": "Personal: %s empleados",
    "tcgshop.happy.morale": "Moral promedio %1$s/100 · la más baja %2$s/100",
    "tcgshop.happy.effects": "Ahora: +%1$s de velocidad · pedidos de aumento %2$s días más tarde · %3$s puntos más chicos",
    "tcgshop.happy.room": "Sala de descanso",
    "tcgshop.happy.room_eff": "+%1$s de velocidad de trabajo, +%2$s de moral cada día pagado, pedidos de aumento %3$s días más tarde y %4$s punto(s) más chicos.",
    "tcgshop.happy.owned": "Construida.",
    "tcgshop.happy.build": "Construir la sala de descanso: %s",
    "tcgshop.happy.uniform.0": "Uniformes elegantes",
    "tcgshop.happy.uniform.1": "Uniformes premium",
    "tcgshop.happy.uniform.2": "Uniformes de diseñador",
    "tcgshop.happy.uniform_eff": "+%1$s de velocidad de trabajo, pedidos de aumento %2$s días más tarde y %3$s punto(s) más chicos.",
    "tcgshop.happy.wearing": "Tu personal los está usando.",
    "tcgshop.happy.replaced": "Reemplazados por un juego mejor.",
    "tcgshop.happy.buy": "Comprar: %s",
    "tcgshop.happy.upgrade": "Cambiar a estos: %s",
    "tcgshop.happy.bonus": "Bono en efectivo",
    "tcgshop.happy.bonus_eff": "%1$s por empleado: +%2$s de moral al instante y +%3$s de velocidad de trabajo por %4$s días. Un bono nuevo reinicia los días (no se suman).",
    "tcgshop.happy.bonus_left": "Efecto del bono: faltan %s",
    "tcgshop.happy.pay_bonus": "Pagar un bono a %1$s empleados: %2$s",
    "tcgshop.happy.room_built": "La sala de descanso del personal está lista (%s).",
    "tcgshop.happy.uniform_bought": "Tu personal ya usa sus nuevos %1$s (%2$s).",
    "tcgshop.happy.bonus_paid": "Le pagaste un bono a %1$s empleados (%2$s). Trabajarán más rápido durante %3$s días.",
    "tcgshop.happy.err.no_staff": "Esta tienda no tiene cajeros, guardias ni conserjes a quienes pagarles un bono.",

    # ---------------------------------------------------------------- general manager
    "tcgshop.gm.info": "El gerente general lleva la tienda solo mientras está abierta, su zona está cargada y ni tú ni un socio están a menos de %1$s bloques del núcleo. Entonces siguen llegando clientes (los regateadores, vendedores y coleccionistas que buscan un trato compran como clientes normales: el gerente no regatea), el gerente cobra en la caja de día y de noche, y cada %2$s segundos pasa hasta %3$s artículos de los cofres, barriles y cajas de shulker de la tienda a los exhibidores y ajusta sus precios.",
    "tcgshop.gm.title": "Gerente general",
    "tcgshop.gm.terms": "Sueldo de %1$s al día, pagado por adelantado de a %2$s días (hasta %3$s días por adelantado). La contratación incluye los primeros %2$s días.",
    "tcgshop.gm.hire": "Contratar un gerente general: %s",
    "tcgshop.gm.name": "%s · gerente general",
    "tcgshop.gm.paid": "Sueldo pagado por %1$s (%2$s al día)",
    "tcgshop.gm.st.works": "Llevando la tienda en este momento.",
    "tcgshop.gm.st.unpaid": "No trabaja: el sueldo no está pagado.",
    "tcgshop.gm.st.here": "En espera: tú o un socio están en la tienda, así que ustedes la llevan.",
    "tcgshop.gm.st.closed": "En espera: la tienda está cerrada.",
    "tcgshop.gm.st.unloaded": "En espera: la zona de la tienda no está cargada (no hay nadie lo bastante cerca).",
    "tcgshop.gm.stats": "Artículos repuestos: %1$s · precios cambiados: %2$s",
    "tcgshop.gm.extend": "Pagar %1$s días más: %2$s",
    "tcgshop.gm.policy": "Política de precios",
    "tcgshop.gm.policy.off": "No",
    "tcgshop.gm.policy.off_desc": "El gerente no toca tus precios.",
    "tcgshop.gm.policy.desc": "Cada producto se pone a su valor de mercado %s (un precio a menos del 1%% de eso se deja igual).",
    "tcgshop.gm.fill_on": "Llenar espacios vacíos: SÍ",
    "tcgshop.gm.fill_off": "Llenar espacios vacíos: NO",
    "tcgshop.gm.fill_desc": "El gerente siempre completa los espacios del mismo producto y vuelve a llenar los que vio con un producto que se agotó. Con esto activado también pone la carta, el sobre o la caja más valiosa de la bodega en otros espacios vacíos. Guarda el inventario en cofres, barriles o cajas de shulker dentro de la tienda.",
    "tcgshop.gm.hired": "%1$s es tu nuevo gerente general (%2$s, con %3$s días de sueldo incluidos).",
    "tcgshop.gm.extended": "Sueldo pagado: quedan %1$s días (%2$s).",

    # ---------------------------------------------------------------- night shift
    "tcgshop.night.info": "Con el turno nocturno activado, al anochecer la caja de la tienda paga al personal nocturno y la iluminación. Esa noche, hasta el amanecer, tus cajeros siguen trabajando, llegan %1$s más clientes y el %2$s de ellos son noctámbulos que miran %3$s productos más y tienen +%4$s de probabilidad de dejar propina al pagar. Si la caja no alcanza, esa noche no hay turno nocturno. Una tienda cerrada no paga nada.",
    "tcgshop.night.title": "Turno nocturno",
    "tcgshop.night.cost": "Una noche cuesta %1$s: %2$s empleados x %3$s más la iluminación (%4$s + %5$s x %6$s bloques x %7$s).",
    "tcgshop.night.buy": "Comprar la licencia nocturna: %s",
    "tcgshop.night.st.off": "Desactivado.",
    "tcgshop.night.st.running": "El turno nocturno está funcionando esta noche.",
    "tcgshop.night.st.unpaid": "Ya es de noche pero el turno no se pagó (no alcanza el dinero de la caja o la tienda está cerrada).",
    "tcgshop.night.st.waiting": "Activado: empieza al anochecer.",
    "tcgshop.night.till": "Caja de la tienda: %s",
    "tcgshop.night.stats": "Noches trabajadas: %1$s · gastado: %2$s",
    "tcgshop.night.turn_on": "Activar el turno nocturno",
    "tcgshop.night.turn_off": "Desactivar el turno nocturno",
    "tcgshop.night.licensed": "Licencia nocturna comprada (%1$s). El turno nocturno está activado; cada noche cuesta %2$s de la caja.",
    "tcgshop.night.no_money": "Esta noche no hay turno nocturno: cuesta %1$s y la caja de la tienda tiene %2$s.",
    "tcgshop.night.started": "Empieza el turno nocturno: se pagaron %s de la caja por el personal nocturno y la iluminación.",

    # ---------------------------------------------------------------- drones
    "tcgshop.drones.info": "Cada %1$s segundos, una tienda abierta, cargada y con un dron libre recibe un pedido por teléfono con una probabilidad de %2$s (un %3$s más por nivel de alcance). El cliente pide un producto de tus exhibidores que cueste como mucho %4$s su valor de mercado; sale del exhibidor al instante y un dron lo lleva. Cuando llega, recibes en la caja el precio del exhibidor más una tarifa de envío del %5$s del precio por cada 64 bloques (como máximo %6$s), aunque no estés.",
    "tcgshop.drones.hub": "Base de drones",
    "tcgshop.drones.hub_desc": "Viene con tu primer dron. Cada dron lleva un pedido a la vez.",
    "tcgshop.drones.buy_hub": "Construir la base de drones: %s",
    "tcgshop.drones.fleet": "Drones: %1$s/%2$s · en vuelo: %3$s",
    "tcgshop.drones.specs": "Alcance %1$s bloques (nivel %2$s) · velocidad %3$s bloques/s (nivel %4$s)",
    "tcgshop.drones.stats": "Entregas: %1$s · ganado: %2$s",
    "tcgshop.drones.st.on": "Recibiendo pedidos por teléfono.",
    "tcgshop.drones.st.off": "En pausa: no se aceptan pedidos nuevos.",
    "tcgshop.drones.buy_drone": "Comprar un dron: %s",
    "tcgshop.drones.up_range": "Alcance nivel %1$s (%2$s bloques): %3$s",
    "tcgshop.drones.up_speed": "Velocidad nivel %1$s (%2$s bloques/s): %3$s",
    "tcgshop.drones.turn_on": "Recibir pedidos por teléfono",
    "tcgshop.drones.turn_off": "Pausar los pedidos por teléfono",
    "tcgshop.drones.none_flying": "Ningún dron está volando ahora.",
    "tcgshop.drones.flying": "En vuelo",
    "tcgshop.drones.flight_out": "%1$s · %2$s bloques · %3$s · llega en %4$s",
    "tcgshop.drones.flight_back": "%1$s entregado (%3$s) · vuelve en %4$s",
    "tcgshop.drones.secs": "%ss",
    "tcgshop.drones.order": "Pedido por teléfono: %1$s por %2$s, a %3$s bloques. ¡Despega un dron!",
    "tcgshop.drones.delivered": "Entrega con dron: %1$s, %2$s + %3$s de envío a la caja.",
    "tcgshop.drones.bought.hub": "Base de drones construida (%1$s), con tu primer dron.",
    "tcgshop.drones.bought.drone": "Compraste un dron nuevo (%1$s). Ahora tienes %2$s.",
    "tcgshop.drones.bought.range": "Alcance mejorado (%1$s): %3$s bloques.",
    "tcgshop.drones.bought.speed": "Velocidad mejorada (%1$s): %4$s bloques por segundo.",

    # ---------------------------------------------------------------- card expert and counterfeits
    "tcgshop.expert.info": "El experto en cartas patrulla tu tienda como un guardia. Cada vendedor de falsificaciones que entra en su campo de vista (%2$s bloques al principio, sin nada que tape) se revisa una sola vez: con una probabilidad inicial de %1$s, el experto lo descubre, se le acerca y lo echa antes de que puedas comprar la falsificación. Los niveles de la academia mejoran ambas cosas. %3$s",
    "tcgshop.expert.fakes_on": "Los falsificadores solo visitan tiendas de dueños en la etapa final: más o menos el %1$s de los clientes que te venden una carta sin evaluar que vale %2$s o más traen una falsa, muchas veces a un precio tentador.",
    "tcgshop.expert.fakes_off": "Los vendedores de falsificaciones están desactivados en este servidor.",
    "tcgshop.expert.losses": "Falsificaciones compradas en esta tienda: %1$s (%2$s perdidos)",
    "tcgshop.expert.title": "Experto en cartas",
    "tcgshop.expert.terms": "Sueldo de %1$s al día, pagado por adelantado de a %2$s días (hasta %3$s días por adelantado). La contratación incluye los primeros %2$s días.",
    "tcgshop.expert.hire": "Contratar un experto en cartas: %s",
    "tcgshop.expert.name": "%1$s · experto en cartas · nivel %2$s",
    "tcgshop.expert.paid": "Sueldo pagado por %1$s (%2$s al día)",
    "tcgshop.expert.st.works": "De patrulla.",
    "tcgshop.expert.st.unpaid": "No trabaja: el sueldo no está pagado.",
    "tcgshop.expert.skill": "Descubre una falsificación: %1$s · vista: %2$s bloques",
    "tcgshop.expert.stats": "Falsificadores atrapados: %1$s · falsificaciones frenadas por %2$s",
    "tcgshop.expert.extend": "Pagar %1$s días más: %2$s",
    "tcgshop.expert.train_hint": "Capacita a tu experto en la Academia del personal para atrapar más falsificadores desde más lejos.",
    "tcgshop.expert.hired": "%1$s es tu nuevo experto en cartas (%2$s, con %3$s días de sueldo incluidos).",
    "tcgshop.expert.extended": "Sueldo pagado: quedan %1$s días (%2$s).",
    "tcgshop.expert.caught": "%1$s atrapó a %2$s tratando de venderte una carta falsificada (pedía %3$s) y lo echó.",
    "tcgshop.expert.caught_line": "Tu experto en cartas atrapó a %s con una carta falsa.",
    "tcgshop.fake.title": "Carta falsificada",
    "tcgshop.fake.bought": "¡La %1$s que le compraste a %2$s por %3$s es una falsificación! No vale nada. Un experto en cartas la habría detectado.",
    "tcgshop.fake.bought_missed": "¡La %1$s que le compraste a %2$s por %3$s es una falsificación! Tu experto en cartas nunca alcanzó a ver bien al vendedor.",
    "tcgshop.fake.tooltip": "FALSIFICADA · sin valor",
    "tcgshop.fake.tooltip_desc": "Una falsificación. Los evaluadores la rechazan.",
    "tcgshop.fake.tooltip_from": "Una falsificación que te vendió %s. Los evaluadores la rechazan.",
    "tcgshop.fake.grade_refused": "Se rechazaron %s carta(s) falsificada(s): los evaluadores no aceptan falsificaciones.",

    # ---------------------------------------------------------------- what the NPCs say
    "tcgshop.lstaff.say.manager.0": "Exhibidores llenos, precios correctos, caja cuadrada. Ve a disfrutar, jefe.",
    "tcgshop.lstaff.say.manager.1": "Yo mantengo en orden los cofres de la bodega. Deja ahí las cajas y yo me encargo del resto.",
    "tcgshop.lstaff.say.manager.2": "Tu tienda nunca duerme mientras yo esté aquí.",
    "tcgshop.lstaff.say.manager.3": "Revisé el mercado esta mañana. Nuestros precios siguen tu política.",
    "tcgshop.lstaff.say.manager.4": "Un espacio agotado es un espacio triste. Lo vuelvo a llenar apenas lo veo.",
    "tcgshop.lstaff.say.manager.5": "Cuando estás aquí, mandas tú. Cuando no estás, mando yo.",
    "tcgshop.lstaff.say.manager.6": "Yo no regateo. Precios justos, cobro rápido, clientes contentos.",
    "tcgshop.lstaff.say.manager.7": "Reporte: todo bajo control. Como siempre.",
    "tcgshop.lstaff.say.expert.0": "Centrado, bordes, patrón holo, cartulina... una falsa siempre se delata.",
    "tcgshop.lstaff.say.expert.1": "Ponla a contraluz. Una carta auténtica nunca brilla como plástico barato.",
    "tcgshop.lstaff.say.expert.2": "A los falsificadores les encanta un precio demasiado bueno para ser verdad. A mí me encanta atraparlos.",
    "tcgshop.lstaff.say.expert.3": "Guantes puestos. Las huellas arruinan tanto la evidencia como los coleccionables.",
    "tcgshop.lstaff.say.expert.4": "La tipografía de los números de ataque. Ahí fallan casi todas las falsas.",
    "tcgshop.lstaff.say.expert.5": "Sigo caminando. Un vendedor de falsas no se puede esconder de mi lupa para siempre.",
    "tcgshop.lstaff.say.expert.6": "Más capacitación, ojos más afilados. Nomás digo.",
    "tcgshop.lstaff.say.expert.7": "El holo auténtico cambia de color al inclinarlo. El holo impreso se queda igual.",
    "tcgshop.lstaff.say.spotted.0": "Un momento... déjame ver esa carta.",
    "tcgshop.lstaff.say.spotted.1": "Esa impresión se ve rara. ¡Quédate ahí!",
    "tcgshop.lstaff.say.spotted.2": "¡Oye, tú, el de la carta! Una palabrita, por favor.",
    "tcgshop.lstaff.say.spotted.3": "Algo no cuadra con ese holo...",
    "tcgshop.lstaff.say.caught.0": "¡Falsa! Fuera de esta tienda, %s, y llévate tu impresora.",
    "tcgshop.lstaff.say.caught.1": "Buen intento, %s. El reverso tiene el tono de azul equivocado. ¡Fuera!",
    "tcgshop.lstaff.say.caught.2": "Falsificada, así de simple. Adiós, %s.",
    "tcgshop.lstaff.say.caught.3": "%s, aquí nadie vende falsas mientras yo esté de turno.",
    "tcgshop.lstaff.say.caught.4": "Cartulina equivocada, texto borroso. Vete ya, %s.",
    "tcgshop.lstaff.say.caught.5": "He visto falsas mejores en una caja de cereal, %s. Para afuera.",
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
