#!/usr/bin/env python3
"""1.3 C3 collecting systems of the Empire app (en_us + es_es): grail auction house, your own grading company,
restoration lab and card museum (FEATURES_1_3.md items 6, 7, 8, 9).

What each text describes, and where the code does it (defaults from config/tcgshop-collectors.json, CollectorsConfig;
unlock prices from tcgshop-lategame.json empireUnlockPrices: auctions 500M, gradinglab 1B, restorelab 600M, museum 750M):
  * tcgshop.auction.*: lategame/auction/GrailAuctions + client/AuctionPanel. One auction house per server. Every
    auctionWeekDays (7) in-game days of game time a catalogue of auctionLots (4) lots is drawn from the auctionPool (250)
    most valuable cards; auctionGradedShare (60%) are CobbleGrade 10 slabs, the rest raw. Ends spread over the week.
    Opening bid = market x 0.8; each raise >= +auctionIncrement (5%), rounded up to two significant figures. A bid holds
    bid + auctionPremium (10%); outbid holds are paid back when the player is online. 3-6 NPC billionaires per lot with
    a secret max of market x 1.0-2.2; LIVE = last auctionLiveTicks (6000 = 5 min): an NPC may raise every second;
    before that one check every auctionIdleTicks. A player bid in the last auctionExtendTicks (30 s) pushes the end to
    now + 30 s. Winner: the card (inventory when online), a phone message, server announcement (announceAuctions).
  * tcgshop.lab.* (grading): lategame/labs/GradingLab + LabBrand + client/GradingLabPanel. Brand = "<player> Grading" or
    a preset, plus a colour; first choice free, changes cost gradingLabRebrandCost (50M); slabs keep their brand. Grade
    now: main inventory + off hand, ungraded and undamaged, up to 20 per click, instant, fee = (2,000 + 2% of value) x
    (1 - 5% x (level - 1)); same odds as CobbleGrade (owner's tables + decimal + difficulty second roll). Slab name
    "[CODE x]", tooltip brand line, value = CobbleGrade slab of that grade. NPC jobs per day: 100 x level x (0.5 +
    renown/100) x random 0.85-1.15, 50,000 each, upkeep 1M x level, into the till (cap 14 days of expected net).
    Renown +0.05 per own card, +0.002 per NPC card, -1% a day. Upgrade L->L+1: 300M x 1.8^(L-1), max level 10.
  * tcgshop.lab.restore.* / tcgshop.restore.lab_note: lategame/labs/RestorationLab + client/RestorationLabPanel + the
    CobbleGrade Restore tab (PhoneScreen via LabClient). Fees x 0.5 x (1 - 4% x (L - 1)); time x (1 - 8% x (L - 1)),
    at least x0.25, fixed when the order is sent; second roll (better grade kept) with chance min(6% x L, 60%) when the
    order is collected; never below the cracked grade. NPC jobs: 20 x L x random, 120,000 each, upkeep 600,000 x L.
    Upgrade: 200M x 1.8^(L-1), max 10.
  * tcgshop.museum.* and tcgshop.rep.museum: lategame/museum/CardMuseum + client/MuseumPanel + ShopLife (factor
    "museum"). Six wings bought in order with slots and base visitors per exhibit per day. An exhibit = a complete set
    you own (own General Binder, Personal Binder or inventory; graded / variant copies count); the cards are not taken;
    curation fee = 10% of the set's value (min 5M); re-checked every museumCheckTicks (5 min) while online, and offline days run on login after a re-check; incomplete
    = no income. Daily visitors = wing base x set factor (sqrt(value / 10M), 0.5-3) x (0.5 + renown/100) x ticket
    multiplier x random; income = visitors x ticket - wing upkeep (0.15% of price per day) into the till (cap 14
    days). Renown moves 10% a day toward 8 x complete exhibits + 2 x wings (max 100); up to +6 reputation in every
    shop at 100 renown.
Merges the keys below into en_us.json / es_es.json, keeping the files' line endings.
Usage: python tools/gen_lang_14_cards.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common/src/main/resources/assets/tcgshop/lang"

EN = {
    # ---------------------------------------------------------------- hub cards
    "tcgshop.empire.sys.auctions.name": "Grail auction house",
    "tcgshop.empire.sys.auctions.desc": "Weekly auctions of Grade 10 slabs and rare cards",
    "tcgshop.empire.sys.auctions.info": "Every in-game week the server's auction house puts up a few grail lots, drawn from the most valuable cards there are: most of them CobbleGrade 10 slabs, the rest raw copies of rare cards. Their ends are spread over the week. NPC billionaires bid against you (and against the other players), each up to a secret limit above the market value; in the last minutes a lot goes LIVE and they raise every few seconds. A bid holds the bid plus the buyer's premium from your wallet; if someone outbids you, that money comes back to you. A bid in the last seconds pushes the end back. Win, and the card is yours.",
    "tcgshop.empire.sys.gradinglab.name": "Your grading company",
    "tcgshop.empire.sys.gradinglab.desc": "Your own lab and certificate brand: instant, cheaper grading",
    "tcgshop.empire.sys.gradinglab.info": "Build your own grading lab with its own certificate brand. Cards from your inventory are graded at once (no waiting) for less than CobbleGrade charges, with the same odds; your slabs carry your brand's code and name and are worth the same as CobbleGrade slabs of that grade. NPC customers also send their cards to your lab every day and pay you for it: the more renown your brand has, the more cards they send. Upgrade the lab for lower fees and more NPC work, and collect its till here.",
    "tcgshop.empire.sys.restorelab.name": "Restoration lab",
    "tcgshop.empire.sys.restorelab.desc": "Own the Card Restorer: lower fees, faster, better odds",
    "tcgshop.empire.sys.restorelab.info": "Buy the Card Restorer. Your restorations (CobbleGrade app, Restore tab) cost much less, take less time and, with each lab level, get a growing chance of a second roll that keeps the better grade (a restored card is still never below the grade its slab had). NPCs also bring their damaged cards to your lab every day, and what they pay goes into its till.",
    "tcgshop.empire.sys.museum.name": "Card museum",
    "tcgshop.empire.sys.museum.desc": "Exhibit complete sets; visitors pay entry",
    "tcgshop.empire.sys.museum.info": "Open a card museum. Buy wings one by one and put complete sets you own on display (you keep the cards, but the set must stay complete). Visitors come every day and pay for their tickets: bigger wings and more valuable sets bring more of them, and so does the museum's renown, which also adds reputation to every shop you own. Wings have a daily upkeep; the takings go into the museum's till.",

    # ---------------------------------------------------------------- auction house
    # %1$s = NPC or player, %2$s = their bid, %3$s = card
    "tcgshop.auction.outbid": "%1$s outbid you with %2$s on %3$s. Your hold will be paid back.",
    # %1$s = card, %2$s = hammer price, %3$s = paid with the premium
    "tcgshop.auction.won_msg": "You won %1$s at the Grail auction house for %2$s (%3$s with the buyer's premium). The card goes to your inventory.",
    "tcgshop.auction.announce": "%1$s won %2$s at the Grail auction house for %3$s!",
    "tcgshop.auction.refunded": "Auction holds paid back to you: %s.",
    "tcgshop.auction.delivered": "Your auction lot was delivered: %s.",
    "tcgshop.auction.err.closed": "That lot has already closed.",
    "tcgshop.auction.err.low": "Someone bid first: the lowest bid now is %s.",
    "tcgshop.auction.bid_ok": "You are leading with %1$s (%2$s held, premium included).",
    # %1$s = held in leading bids, %2$s = owed back, %3$s = lots won
    "tcgshop.auction.summary": "Held: %1$s · To pay back: %2$s · Won: %3$s",
    "tcgshop.auction.next": "Next catalogue in %1$s · buyer's premium %2$s",
    "tcgshop.auction.disabled": "The auction house puts up no new lots (turned off in the server's config).",
    "tcgshop.auction.tab.lots": "Lots (%s)",
    "tcgshop.auction.tab.results": "Results",
    "tcgshop.auction.info": "Each bid must beat the current one by at least %1$s. Bidding holds the bid plus the premium (%2$s) from your wallet; if you are outbid you get it back. NPC billionaires only go up to their own limit. A player bid in the last %3$s pushes the end back to %3$s from then.",
    "tcgshop.auction.none": "No lots yet: the first catalogue is drawn in a moment.",
    "tcgshop.auction.closed": "Closed",
    "tcgshop.auction.live": "● LIVE",
    "tcgshop.auction.ends": "Ends in %s",
    "tcgshop.auction.live_left": "Live bidding · ends in %s",
    "tcgshop.auction.market": "Market %1$s · %2$s NPC bidders",
    "tcgshop.auction.no_bids": "No bids yet · opening bid %s",
    "tcgshop.auction.bid_you": "%1$s · you are leading",
    "tcgshop.auction.bid_by": "%1$s by %2$s",
    "tcgshop.auction.won": "You won this lot.",
    "tcgshop.auction.lost": "This lot has closed.",
    "tcgshop.auction.bid": "Bid %s",
    "tcgshop.auction.stats": "Lots won: %1$s · spent: %2$s",
    "tcgshop.auction.no_results": "No lot has closed yet.",
    "tcgshop.auction.unsold": "Not sold (no bids)",
    "tcgshop.auction.sold_npc": "Sold to %1$s for %2$s",
    "tcgshop.auction.sold_player": "Won by %1$s for %2$s",

    # ---------------------------------------------------------------- labs (shared)
    "tcgshop.lab.collected": "You collected %s from the lab's till.",
    "tcgshop.lab.upgraded": "Lab upgraded to level %s.",
    "tcgshop.lab.collect": "Collect %s",
    "tcgshop.lab.level": "Level",
    "tcgshop.lab.expected": "Expected net per day",
    "tcgshop.lab.last_day": "Last day",
    "tcgshop.lab.till": "Till",
    "tcgshop.lab.upgrade": "Upgrade to level %1$s · %2$s",
    "tcgshop.lab.max_level": "Highest level",

    # ---------------------------------------------------------------- your grading company
    "tcgshop.lab.branded": "Your lab now grades as %s.",
    "tcgshop.lab.none_selected": "None of the selected cards can be graded any more (moved, graded or damaged).",
    # %1$s = brand, %2$s = level, %3$s = max level
    "tcgshop.lab.grading.summary": "%1$s · level %2$s/%3$s",
    "tcgshop.lab.tab.lab": "Lab",
    "tcgshop.lab.tab.grade": "Grade now",
    "tcgshop.lab.brand": "Certificate brand",
    "tcgshop.lab.brand_current": "This is your brand",
    "tcgshop.lab.brand_change": "Change brand · %s",
    "tcgshop.lab.brand_save": "Choose this brand (free)",
    "tcgshop.lab.fee_now": "Lab fee discount",
    "tcgshop.lab.renown": "Brand renown",
    "tcgshop.lab.npc_jobs": "NPC cards per day (expected)",
    "tcgshop.lab.grading.stats": "Graded by you: %1$s · NPC cards: %2$s · earned: %3$s",
    "tcgshop.lab.grading.info": "Your slabs show your brand's code (\"[CODE 9.5]\") and name, and are worth the same as CobbleGrade slabs of the same grade; slabs you already made keep the brand they were graded with. NPC cards: their number grows with the lab level and with renown (you gain renown with every card graded, and lose %1$s of it every day); each pays a fee, and the lab's upkeep is paid from them. The till holds %2$s days of expected income: collect it.",
    # %1$s = brand, %2$s = cards per click
    "tcgshop.lab.grade.intro": "Graded at once by %1$s, with the same odds as CobbleGrade. Cards in your main inventory and off hand; up to %2$s per click. Grading cards in the Binder: use the CobbleGrade app.",
    "tcgshop.lab.grade.empty": "You have no ungraded cards in your inventory (graded and damaged cards are left out).",
    "tcgshop.lab.grade.all": "Select %s",
    "tcgshop.lab.grade.none": "Clear",
    "tcgshop.lab.grade.pick": "Click cards to select them",
    "tcgshop.lab.grade.go": "Grade %1$s now · %2$s",
    "tcgshop.lab.grade.row": "Value %1$s · x%2$s",

    # ---------------------------------------------------------------- restoration lab
    "tcgshop.lab.restore.summary": "Restoration lab · level %1$s/%2$s",
    "tcgshop.lab.restore.bonuses": "Your restorations (now → next level)",
    "tcgshop.lab.restore.fee": "Restorer fee",
    "tcgshop.lab.restore.time": "Restoration time",
    "tcgshop.lab.restore.second": "Second roll chance",
    "tcgshop.lab.restore.jobs": "NPC restoration jobs per day",
    "tcgshop.lab.restore.stats": "Your cards restored: %1$s · NPC jobs: %2$s · earned: %3$s",
    "tcgshop.lab.restore.info": "The bonuses apply to the Card Restorer in the CobbleGrade app (Restore tab): the fee and the time are set when you send an order; the second roll is checked when you collect it and keeps the better grade, which is still never below the grade the slab had when it was cracked. NPC jobs pay into the lab's till every in-game day, minus the lab's upkeep; the till holds %s days of expected income.",
    # %1$s = fee discount %, %2$s = time cut %, %3$s = second roll %
    "tcgshop.restore.lab_note": "Your Restoration lab: fee -%1$s%%, time -%2$s%%, second roll %3$s%%",

    # ---------------------------------------------------------------- card museum
    "tcgshop.museum.complete_again": "Museum: \"%s\" is complete again and receives visitors.",
    "tcgshop.museum.incomplete": "Museum: \"%s\" is no longer complete in what you own; it earns nothing until it is.",
    "tcgshop.museum.wing_bought": "Museum: you opened the %1$s for %2$s.",
    "tcgshop.museum.err.full": "Every slot of your wings is taken: buy a new wing or remove an exhibit.",
    "tcgshop.museum.err.incomplete": "You no longer own every card of \"%s\".",
    # %1$s = set, %2$s = wing, %3$s = curation fee
    "tcgshop.museum.exhibited": "\"%1$s\" is now on display in the %2$s (curation %3$s).",
    "tcgshop.museum.removed": "\"%s\" was taken off display.",
    "tcgshop.museum.collected": "You collected %s from the museum's till.",
    # %1$s = renown, %2$s = shop reputation now, %3$s = at 100 renown
    "tcgshop.museum.summary": "Renown %1$s · +%2$s/%3$s reputation in your shops",
    "tcgshop.museum.collect": "Collect %s",
    "tcgshop.museum.tab.wings": "Wings (%s)",
    "tcgshop.museum.tab.new": "New exhibit (%s)",
    "tcgshop.museum.expected": "Expected net per day",
    "tcgshop.museum.last_day": "Last day",
    "tcgshop.museum.last_day_v": "%1$s visitors · %2$s",
    "tcgshop.museum.upkeep": "Wing upkeep per day",
    "tcgshop.museum.totals": "Visitors · earned so far",
    "tcgshop.museum.pol.0": "Popular · %s",
    "tcgshop.museum.pol.1": "Standard · %s",
    "tcgshop.museum.pol.2": "Exclusive · %s",
    "tcgshop.museum.wing.0": "East wing",
    "tcgshop.museum.wing.1": "West wing",
    "tcgshop.museum.wing.2": "Holo gallery",
    "tcgshop.museum.wing.3": "Grail vault",
    "tcgshop.museum.wing.4": "Hall of legends",
    "tcgshop.museum.wing.5": "Crown pavilion",
    "tcgshop.museum.slots": "%1$s/%2$s slots",
    "tcgshop.museum.wing_empty": "Empty: add a set from «New exhibit».",
    # %1$s = visitors per day, %2$s = set value, %3$s = set factor
    "tcgshop.museum.exhibit_row": "%1$s visitors/day · value %2$s · x%3$s",
    "tcgshop.museum.exhibit_bad": "Incomplete: no visitors until you own every card again",
    "tcgshop.museum.remove": "Remove",
    "tcgshop.museum.wing_row": "%1$s slots · %2$s base visitors per exhibit per day",
    "tcgshop.museum.buy_wing": "Open · %s",
    "tcgshop.museum.all_wings": "Every wing is open.",
    "tcgshop.museum.info": "Visitors per exhibit and day = the wing's base × the set's factor (the square root of its value ÷ %1$s, from ×%2$s to ×%3$s) × (0.5 + renown/100) × the ticket's pull (Popular ×%4$s, Standard ×%5$s, Exclusive ×%6$s), ±15%% each day; each pays the ticket price. The wings' upkeep is paid from it and the rest goes to the till (up to %7$s days of expected income). Renown moves %8$s of the way a day toward %9$s per complete exhibit + %10$s per wing (max 100). Your cards are never taken, but while you are online the exhibits are checked against them every %11$s. Days that pass while you are offline are counted when you log in, after a fresh check, and only complete exhibits earn for them.",
    "tcgshop.museum.need_wing": "Open your first wing (tab «Wings») to start exhibiting.",
    "tcgshop.museum.new_intro": "Complete sets you own (in your own General Binder and Personal Binder that you carry, and in your inventory; graded copies and variants count). Exhibiting costs a curation fee of %1$s of the set's value (at least %2$s) and takes no cards; the set goes to your best wing with a free slot.",
    "tcgshop.museum.check": "Check my sets now",
    "tcgshop.museum.no_sets": "No complete set that is not on display yet. Complete a set in your binders to exhibit it.",
    "tcgshop.museum.cand_row": "%1$s cards · value %2$s",
    "tcgshop.museum.exhibit": "Exhibit · %s",
    "tcgshop.rep.museum": "Your card museum",
    "tcgshop.rep.tip.museum": "Tip: your card museum's renown adds reputation to every shop you own.",
}

ES = {
    # ---------------------------------------------------------------- hub cards
    "tcgshop.empire.sys.auctions.name": "Casa de subastas Grial",
    "tcgshop.empire.sys.auctions.desc": "Subastas semanales de slabs Grado 10 y cartas raras",
    "tcgshop.empire.sys.auctions.info": "Cada semana del juego, la casa de subastas del servidor saca a remate unos pocos lotes grial, elegidos entre las cartas más valiosas que existen: la mayoría son slabs CobbleGrade 10 y el resto, copias sin gradear de cartas raras. Sus cierres se reparten a lo largo de la semana. Millonarios NPC pujan contra ti (y contra los demás jugadores), cada uno hasta un límite secreto por encima del valor de mercado; en los últimos minutos el lote pasa a EN VIVO y suben la puja cada pocos segundos. Al pujar se retiene de tu billetera la puja más la comisión del comprador; si alguien te supera, ese dinero te vuelve. Una puja en los últimos segundos alarga el cierre. Si ganas, la carta es tuya.",
    "tcgshop.empire.sys.gradinglab.name": "Tu empresa de gradeo",
    "tcgshop.empire.sys.gradinglab.desc": "Tu propio laboratorio y marca de certificados: gradeo al instante y más barato",
    "tcgshop.empire.sys.gradinglab.info": "Monta tu propio laboratorio de gradeo con su propia marca de certificados. Las cartas de tu inventario se gradean al instante (sin esperas) por menos de lo que cobra CobbleGrade y con las mismas probabilidades; tus slabs llevan el código y el nombre de tu marca y valen lo mismo que un slab CobbleGrade del mismo grado. Además, los clientes NPC mandan sus cartas a tu laboratorio cada día y te pagan por ello: cuanto más renombre tenga tu marca, más cartas mandan. Mejora el laboratorio para bajar las tarifas y recibir más trabajo NPC, y cobra su caja desde aquí.",
    "tcgshop.empire.sys.restorelab.name": "Laboratorio de restauración",
    "tcgshop.empire.sys.restorelab.desc": "Hazte dueño del Restaurador: más barato, más rápido, mejores probabilidades",
    "tcgshop.empire.sys.restorelab.info": "Compra el Restaurador de Cartas. Tus restauraciones (app CobbleGrade, pestaña Restaurar) cuestan mucho menos, tardan menos y, con cada nivel del laboratorio, tienen más probabilidad de una segunda tirada que se queda con el mejor grado (una carta restaurada nunca baja del grado que tenía su slab). Además, los NPC traen cada día sus cartas dañadas a tu laboratorio, y lo que pagan va a su caja.",
    "tcgshop.empire.sys.museum.name": "Museo de cartas",
    "tcgshop.empire.sys.museum.desc": "Exhibe sets completos; los visitantes pagan entrada",
    "tcgshop.empire.sys.museum.info": "Abre un museo de cartas. Compra alas una por una y exhibe sets completos que tengas (te quedas con las cartas, pero el set tiene que seguir completo). Cada día llegan visitantes que pagan su entrada: las alas más grandes y los sets más valiosos atraen a más, y también el renombre del museo, que además suma reputación a todas tus tiendas. Las alas tienen un mantenimiento diario; lo recaudado va a la caja del museo.",

    # ---------------------------------------------------------------- auction house
    "tcgshop.auction.outbid": "%1$s te superó con %2$s en %3$s. Se te devolverá lo retenido.",
    "tcgshop.auction.won_msg": "Ganaste %1$s en la casa de subastas Grial por %2$s (%3$s con la comisión del comprador). La carta va a tu inventario.",
    "tcgshop.auction.announce": "¡%1$s ganó %2$s en la casa de subastas Grial por %3$s!",
    "tcgshop.auction.refunded": "Se te devolvió lo retenido en subastas: %s.",
    "tcgshop.auction.delivered": "Te entregaron tu lote de subasta: %s.",
    "tcgshop.auction.err.closed": "Ese lote ya cerró.",
    "tcgshop.auction.err.low": "Alguien pujó antes: la puja mínima ahora es %s.",
    "tcgshop.auction.bid_ok": "Vas ganando con %1$s (%2$s retenidos, comisión incluida).",
    "tcgshop.auction.summary": "Retenido: %1$s · Por devolverte: %2$s · Ganados: %3$s",
    "tcgshop.auction.next": "Próximo catálogo en %1$s · comisión del comprador %2$s",
    "tcgshop.auction.disabled": "La casa de subastas no saca lotes nuevos (desactivada en la configuración del servidor).",
    "tcgshop.auction.tab.lots": "Lotes (%s)",
    "tcgshop.auction.tab.results": "Resultados",
    "tcgshop.auction.info": "Cada puja tiene que superar la actual al menos en %1$s. Pujar retiene de tu billetera la puja más la comisión (%2$s); si te superan, te la devuelven. Los millonarios NPC solo suben hasta su propio límite. Una puja de un jugador en los últimos %3$s corre el cierre a %3$s desde ese momento.",
    "tcgshop.auction.none": "Todavía no hay lotes: el primer catálogo sale en un momento.",
    "tcgshop.auction.closed": "Cerrado",
    "tcgshop.auction.live": "● EN VIVO",
    "tcgshop.auction.ends": "Cierra en %s",
    "tcgshop.auction.live_left": "Pujas en vivo · cierra en %s",
    "tcgshop.auction.market": "Mercado %1$s · %2$s postores NPC",
    "tcgshop.auction.no_bids": "Sin pujas · puja inicial %s",
    "tcgshop.auction.bid_you": "%1$s · vas ganando",
    "tcgshop.auction.bid_by": "%1$s de %2$s",
    "tcgshop.auction.won": "Ganaste este lote.",
    "tcgshop.auction.lost": "Este lote ya cerró.",
    "tcgshop.auction.bid": "Pujar %s",
    "tcgshop.auction.stats": "Lotes ganados: %1$s · gastado: %2$s",
    "tcgshop.auction.no_results": "Todavía no cerró ningún lote.",
    "tcgshop.auction.unsold": "Sin vender (no hubo pujas)",
    "tcgshop.auction.sold_npc": "Vendido a %1$s por %2$s",
    "tcgshop.auction.sold_player": "Lo ganó %1$s por %2$s",

    # ---------------------------------------------------------------- labs (shared)
    "tcgshop.lab.collected": "Cobraste %s de la caja del laboratorio.",
    "tcgshop.lab.upgraded": "Laboratorio mejorado a nivel %s.",
    "tcgshop.lab.collect": "Cobrar %s",
    "tcgshop.lab.level": "Nivel",
    "tcgshop.lab.expected": "Neto esperado por día",
    "tcgshop.lab.last_day": "Último día",
    "tcgshop.lab.till": "Caja",
    "tcgshop.lab.upgrade": "Mejorar a nivel %1$s · %2$s",
    "tcgshop.lab.max_level": "Nivel máximo",

    # ---------------------------------------------------------------- your grading company
    "tcgshop.lab.branded": "Tu laboratorio ahora gradea como %s.",
    "tcgshop.lab.none_selected": "Ninguna de las cartas elegidas se puede gradear ya (se movió, ya está gradeada o está dañada).",
    "tcgshop.lab.grading.summary": "%1$s · nivel %2$s/%3$s",
    "tcgshop.lab.tab.lab": "Laboratorio",
    "tcgshop.lab.tab.grade": "Gradear ya",
    "tcgshop.lab.brand": "Marca de certificados",
    "tcgshop.lab.brand_current": "Esta es tu marca",
    "tcgshop.lab.brand_change": "Cambiar marca · %s",
    "tcgshop.lab.brand_save": "Elegir esta marca (gratis)",
    "tcgshop.lab.fee_now": "Descuento en la tarifa",
    "tcgshop.lab.renown": "Renombre de la marca",
    "tcgshop.lab.npc_jobs": "Cartas NPC por día (esperadas)",
    "tcgshop.lab.grading.stats": "Gradeadas por ti: %1$s · cartas NPC: %2$s · ganado: %3$s",
    "tcgshop.lab.grading.info": "Tus slabs muestran el código de tu marca (\"[CÓDIGO 9.5]\") y su nombre, y valen lo mismo que un slab CobbleGrade del mismo grado; los slabs que ya hiciste conservan la marca con la que se gradearon. Cartas NPC: su cantidad crece con el nivel del laboratorio y con el renombre (ganas renombre con cada carta gradeada y pierdes el %1$s cada día); cada una paga una tarifa, y de ahí se paga el mantenimiento del laboratorio. La caja guarda hasta %2$s días de ingreso esperado: cóbrala.",
    "tcgshop.lab.grade.intro": "Gradeo al instante por %1$s, con las mismas probabilidades que CobbleGrade. Cartas de tu inventario principal y de la mano secundaria; hasta %2$s por clic. Para gradear cartas del Binder, usa la app CobbleGrade.",
    "tcgshop.lab.grade.empty": "No tienes cartas sin gradear en el inventario (las gradeadas y las dañadas no cuentan).",
    "tcgshop.lab.grade.all": "Elegir %s",
    "tcgshop.lab.grade.none": "Limpiar",
    "tcgshop.lab.grade.pick": "Haz clic en las cartas para elegirlas",
    "tcgshop.lab.grade.go": "Gradear %1$s ya · %2$s",
    "tcgshop.lab.grade.row": "Valor %1$s · x%2$s",

    # ---------------------------------------------------------------- restoration lab
    "tcgshop.lab.restore.summary": "Laboratorio de restauración · nivel %1$s/%2$s",
    "tcgshop.lab.restore.bonuses": "Tus restauraciones (ahora → siguiente nivel)",
    "tcgshop.lab.restore.fee": "Tarifa del Restaurador",
    "tcgshop.lab.restore.time": "Tiempo de restauración",
    "tcgshop.lab.restore.second": "Probabilidad de segunda tirada",
    "tcgshop.lab.restore.jobs": "Trabajos de restauración NPC por día",
    "tcgshop.lab.restore.stats": "Cartas tuyas restauradas: %1$s · trabajos NPC: %2$s · ganado: %3$s",
    "tcgshop.lab.restore.info": "Las ventajas se aplican al Restaurador de Cartas de la app CobbleGrade (pestaña Restaurar): la tarifa y el tiempo se fijan al enviar el pedido; la segunda tirada se revisa al recogerlo y se queda con el mejor grado, que igual nunca baja del grado que tenía el slab al romperlo. Los trabajos NPC pagan a la caja del laboratorio cada día del juego, menos su mantenimiento; la caja guarda hasta %s días de ingreso esperado.",
    "tcgshop.restore.lab_note": "Tu laboratorio de restauración: tarifa -%1$s%%, tiempo -%2$s%%, segunda tirada %3$s%%",

    # ---------------------------------------------------------------- card museum
    "tcgshop.museum.complete_again": "Museo: \"%s\" vuelve a estar completo y recibe visitantes.",
    "tcgshop.museum.incomplete": "Museo: \"%s\" ya no está completo entre tus cartas; no gana nada hasta que lo esté.",
    "tcgshop.museum.wing_bought": "Museo: abriste el ala %1$s por %2$s.",
    "tcgshop.museum.err.full": "Todos los espacios de tus alas están ocupados: compra un ala nueva o retira una exhibición.",
    "tcgshop.museum.err.incomplete": "Ya no tienes todas las cartas de \"%s\".",
    "tcgshop.museum.exhibited": "\"%1$s\" ya se exhibe en el ala %2$s (curaduría %3$s).",
    "tcgshop.museum.removed": "\"%s\" se retiró de la exhibición.",
    "tcgshop.museum.collected": "Cobraste %s de la caja del museo.",
    "tcgshop.museum.summary": "Renombre %1$s · +%2$s/%3$s de reputación en tus tiendas",
    "tcgshop.museum.collect": "Cobrar %s",
    "tcgshop.museum.tab.wings": "Alas (%s)",
    "tcgshop.museum.tab.new": "Nueva exhibición (%s)",
    "tcgshop.museum.expected": "Neto esperado por día",
    "tcgshop.museum.last_day": "Último día",
    "tcgshop.museum.last_day_v": "%1$s visitantes · %2$s",
    "tcgshop.museum.upkeep": "Mantenimiento diario de las alas",
    "tcgshop.museum.totals": "Visitantes · ganado hasta ahora",
    "tcgshop.museum.pol.0": "Popular · %s",
    "tcgshop.museum.pol.1": "Estándar · %s",
    "tcgshop.museum.pol.2": "Exclusiva · %s",
    "tcgshop.museum.wing.0": "Este",
    "tcgshop.museum.wing.1": "Oeste",
    "tcgshop.museum.wing.2": "Galería Holo",
    "tcgshop.museum.wing.3": "Bóveda Grial",
    "tcgshop.museum.wing.4": "Salón de las Leyendas",
    "tcgshop.museum.wing.5": "Pabellón de la Corona",
    "tcgshop.museum.slots": "%1$s/%2$s espacios",
    "tcgshop.museum.wing_empty": "Vacía: agrega un set desde «Nueva exhibición».",
    "tcgshop.museum.exhibit_row": "%1$s visitantes/día · valor %2$s · x%3$s",
    "tcgshop.museum.exhibit_bad": "Incompleto: sin visitantes hasta que vuelvas a tener todas las cartas",
    "tcgshop.museum.remove": "Retirar",
    "tcgshop.museum.wing_row": "%1$s espacios · %2$s visitantes base por exhibición por día",
    "tcgshop.museum.buy_wing": "Abrir · %s",
    "tcgshop.museum.all_wings": "Todas las alas están abiertas.",
    "tcgshop.museum.info": "Visitantes por exhibición y día = la base del ala × el factor del set (la raíz cuadrada de su valor ÷ %1$s, de ×%2$s a ×%3$s) × (0,5 + renombre/100) × la atracción de la entrada (Popular ×%4$s, Estándar ×%5$s, Exclusiva ×%6$s), ±15%% cada día; cada uno paga la entrada. De ahí se paga el mantenimiento de las alas y el resto va a la caja (hasta %7$s días de ingreso esperado). El renombre recorre cada día el %8$s de lo que le falta para llegar a %9$s por exhibición completa + %10$s por ala (máximo 100). Nunca se llevan tus cartas, pero mientras estás conectado las exhibiciones se comparan con ellas cada %11$s. Los días que pasan mientras no estás conectado se cuentan cuando entras, después de una revisión nueva, y solo ganan las exhibiciones completas.",
    "tcgshop.museum.need_wing": "Abre tu primera ala (pestaña «Alas») para empezar a exhibir.",
    "tcgshop.museum.new_intro": "Sets completos que tienes (en tu propio Binder General y Binder Personal que lleves encima, y en tu inventario; cuentan las copias gradeadas y las variantes). Exhibir cuesta una curaduría del %1$s del valor del set (mínimo %2$s) y no se lleva ninguna carta; el set va a tu mejor ala con un espacio libre.",
    "tcgshop.museum.check": "Revisar mis sets ahora",
    "tcgshop.museum.no_sets": "No hay ningún set completo que no esté exhibido. Completa un set en tus binders para exhibirlo.",
    "tcgshop.museum.cand_row": "%1$s cartas · valor %2$s",
    "tcgshop.museum.exhibit": "Exhibir · %s",
    "tcgshop.rep.museum": "Tu museo de cartas",
    "tcgshop.rep.tip.museum": "Consejo: el renombre de tu museo de cartas suma reputación a todas tus tiendas.",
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
