#!/usr/bin/env python3
"""X3 (1.2.0 fixes): help/info texts that no longer matched the code, corrected in en_us + es_es.

What each corrected text now says, and where the code does it:
  * gradeinfo.7: R and B of every rarity come from masterball-api Rarity (scarcity, art); the listed values are real
    examples (Common R 0 / B 0.10, no rarity R 0.10) instead of "others 0.15".
  * staff.quit_unpaid / phone.staff_tip: ShopServer daily wages: a closed day is not paid; when the till can't pay,
    ONE employee quits that day (extra cashiers first, then the last guard, then the last janitor, the first cashier
    last), not the whole staff.
  * phone.staff_tip2: the tier caps of ShopServer.cashierCap / guardCap / janitorCap (with the default
    EconomyConfig.maxJanitors = 3 the janitor cap stops at 3 from Gold up).
  * phone.security_tip: guards also fight hostile mobs (EconomyConfig.guardsFightMobs).
  * janup.effect.range.*: JanitorUpgrades.grimePerPass / smellPerPass per Range level.
  * sell.phone_hint / sell.wholesaler_hint: now take the real rate (%s = CardSales.PHONE_RATE + phone bonus,
    CardSales.WHOLESALER_RATE) instead of a fixed 50% / 40%.
  * phoneup.perks.masterball: PhoneTier.EXTRA_BOX_SETS (8) and WHOLESALE_DISCOUNT (-5%) of the top phone.
  * status.upgrade, shop.one_per_player.hint, shop.max_shops.hint: the 1.2 direct upgrade (right-click the shop
    block, CoreUpgrade), which costs money (CoreUpgrade.price: the next shop block's price minus
    EconomyConfig.coreUpgradeCreditRate of the current one's), besides using a higher-tier shop block. The "_core"
    variants are shown instead when EconomyConfig.directCoreUpgrade = false (only the shop block route exists).
  * loan.how: the interest range is PhoneConfig.loanRateMin..loanRateMax (sent by Loans), not a fixed 10-20%.
  * item mop / deodorant spray tooltips: the lucky mop pack (CleanConfig.luckyMopChance, only droppings that
    appeared on their own) and the spray cloud that keeps freshening customers (sprayCloudSeconds;
    0 turns the cloud off, so the tooltip says the server may have it off).
Merges the keys below into en_us.json / es_es.json, keeping the files' line endings.
Usage: python tools/gen_lang_14_menus.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common/src/main/resources/assets/tcgshop/lang"

EN = {
    "tcgshop.gradeinfo.7": "Q = 0.70·Pfinal + 0.15·S + 0.10·R + 0.05·B. For cards without a Pokémon, Pfinal is replaced by T (weights still add up to 1). R = print rarity (for example Common 0, Double rare 0.25, Illustration rare 0.50, Ultra rare 0.60, Hyper rare 0.85, Special illustration 1; no rarity 0.10). B = artwork appeal (for example Special illustration 1, Illustration rare 0.85, Ultra rare 0.75, Hyper rare 0.55, Double rare 0.35, Common 0.10). Every rarity has its own R and B.",
    "tcgshop.staff.quit_unpaid": "There wasn't enough money in the register for today's wages: one of your employees quit. Each unpaid day another one leaves (extra cashiers first, then guards, then janitors, your first cashier last).",
    "tcgshop.phone.staff_tip": "Without a cashier, packs and boxes only sell while you are at the cash register. Wages are paid every day from the shop register (closed days are not paid); if it can't cover them, one employee quits that day.",
    "tcgshop.phone.staff_tip2": "Cashiers work the day shift (the ones without a register of their own help at the nearest one), guards work day and night and janitors clean droppings, graffiti, grime and smell. The shop tier sets how many you can hire (the counters show this shop's limit): cashiers 2, 3 from Iron, 4 from Lapis, 5 from Diamond; guards 3, 4 from Gold, 5 from Diamond; janitors 1, 2 from Stone, 3 from Gold (more only if the server allows it). Wages come out of the till every day.",
    "tcgshop.phone.security_tip": "Anti-theft detectors near the exit trigger the alarm; guards chase and detain thieves, return stolen goods and fight hostile mobs that come into or near the shop.",
    "tcgshop.janup.effect.range.1": "Covers half the shop; removes more smell per pass",
    "tcgshop.janup.effect.range.2": "Covers most of the shop; removes more grime per pass",
    "tcgshop.janup.effect.range.3": "The whole shop and its eaves; removes the most smell",
    # %s = quick-sell rate in % (config rate + the phone's bonus)
    "tcgshop.sell.phone_hint": "Sell them now at %s%% of their value (a better phone pays more). To get more, put them in your shop or trade with the Collector.",
    # %s = the Wholesaler's rate in %
    "tcgshop.sell.wholesaler_hint": "Cards at %s%% · also gold, diamonds, Poké Balls and Mega Stones:",
    "tcgshop.phoneup.perks.masterball": "EVERYTHING unlocked (even the sets reserved for high-tier shops) · −12% in the Market · the Wholesaler brings 8 extra box sets and gives you −5% · quick sell +8% · 1 call per day: Collector or Wholesaler.",
    # %1$s = next tier, %2$s = its capacity, %3$s = direct upgrade price (CoreUpgrade.price)
    "tcgshop.status.upgrade": "Your shop keeps filling up and people leave! Upgrade it to %1$s (capacity %2$s): right-click your shop block for the direct upgrade (%3$s: the new shop's price minus part of this one's), or right-click it with the new shop block.",
    # directCoreUpgrade = false: only the shop block route
    "tcgshop.status.upgrade_core": "Your shop keeps filling up and people leave! Upgrade it to %1$s (capacity %2$s): right-click your shop block with the new shop block. You keep everything.",
    "tcgshop.shop.one_per_player.hint": "Upgrade the one you have instead: right-click its shop block for the direct upgrade (it costs the next shop's price minus part of the current one's), or right-click it with a higher-tier one. You keep everything.",
    "tcgshop.shop.one_per_player.hint_core": "Upgrade the one you have instead: right-click its shop block with a higher-tier one. You keep everything.",
    "tcgshop.shop.max_shops.hint": "Upgrade one of the shops you have instead: right-click its shop block for the direct upgrade (it costs the next shop's price minus part of the current one's), or right-click it with a higher-tier one. You keep everything.",
    "tcgshop.shop.max_shops.hint_core": "Upgrade one of the shops you have instead: right-click its shop block with a higher-tier one. You keep everything.",
    "item.tcgshop.mop.tip": "Cleans puddles, droppings and mess in your shop. On your shop's floor it scrubs grime. Now and then a cheap booster pack turns up in a dropping left by a customer or a Pokémon.",
    "item.tcgshop.deodorant_spray.tip": "Right-click to spray. Removes bad smell from your shop and from smelly customers; inside your shop its cloud keeps freshening every smelly customer for a while (unless the server turned the cloud off). Right-click a graffiti to scrub it off.",
    # %1$s = max amount, %2$s / %3$s = best / worst credit interest in % (PhoneConfig.loanRateMin / loanRateMax)
    "tcgshop.loan.how": "The better your phone, the more often offers come and the bigger they are (up to %1$s). A good credit history raises the amount and lowers the interest (%2$s-%3$s%%); paying late makes it worse.",
}
ES = {
    "tcgshop.gradeinfo.7": "Q = 0,70·Pfinal + 0,15·S + 0,10·R + 0,05·B. En cartas sin Pokémon, Pfinal se sustituye por T (los pesos siguen sumando 1). R = rareza de impresión (por ejemplo Común 0, Doble rara 0,25, Ilustración rara 0,50, Ultra rara 0,60, Hiper rara 0,85, Ilustración especial 1; sin rareza 0,10). B = atractivo de la ilustración (por ejemplo Ilustración especial 1, Ilustración rara 0,85, Ultra rara 0,75, Hiper rara 0,55, Doble rara 0,35, Común 0,10). Cada rareza tiene su propio R y B.",
    "tcgshop.staff.quit_unpaid": "No alcanzó el dinero de la caja para los sueldos de hoy: uno de tus empleados renunció. Cada día sin pago se va otro (primero los cajeros extra, luego los guardias, después los conserjes y tu primer cajero al final).",
    "tcgshop.phone.staff_tip": "Sin cajero, los sobres y las cajas sólo se venden mientras tú estás en la caja registradora. Los sueldos se pagan cada día de la caja de la tienda (los días cerrada no se pagan); si no alcanza, ese día renuncia un empleado.",
    "tcgshop.phone.staff_tip2": "Los cajeros trabajan de día (los que no tienen caja propia ayudan en la más cercana), los guardias de día y de noche, y los conserjes limpian popó, grafitis, mugre y mal olor. El nivel de la tienda decide cuántos puedes contratar (los contadores muestran el límite de esta tienda): cajeros 2, 3 desde Hierro, 4 desde Lapislázuli, 5 desde Diamante; guardias 3, 4 desde Oro, 5 desde Diamante; conserjes 1, 2 desde Piedra, 3 desde Oro (más sólo si el servidor lo permite). Los sueldos salen de la caja cada día.",
    "tcgshop.phone.security_tip": "Los detectores antirrobo junto a la salida hacen sonar la alarma; los guardias persiguen y detienen a los ladrones, devuelven lo robado y pelean contra los monstruos hostiles que entran o se acercan a la tienda.",
    "tcgshop.janup.effect.range.1": "Cubre la mitad de la tienda; quita más mal olor por pasada",
    "tcgshop.janup.effect.range.2": "Cubre casi toda la tienda; quita más mugre por pasada",
    "tcgshop.janup.effect.range.3": "Toda la tienda y sus aleros; quita el máximo de mal olor",
    "tcgshop.sell.phone_hint": "Véndelas ya al %s%% de su valor (un teléfono mejor paga más). Para sacar más, ponlas en tu tienda o cámbialas con el Coleccionista.",
    "tcgshop.sell.wholesaler_hint": "Cartas al %s%% · también oro, diamantes, Poké Balls y Megapiedras:",
    "tcgshop.phoneup.perks.masterball": "TODO desbloqueado (también los sets reservados a tiendas de nivel alto) · −12% en el Mercado · el Mayorista trae 8 sets de cajas extra y te hace −5% · venta rápida +8% · 1 llamada al día: Coleccionista o Mayorista.",
    "tcgshop.status.upgrade": "¡Tu tienda se llena y la gente se va! Mejórala a %1$s (aforo %2$s): clic derecho en el bloque de tu tienda para la mejora directa (%3$s: el precio de la tienda nueva menos una parte de esta), o clic derecho en él con el bloque nuevo.",
    "tcgshop.status.upgrade_core": "¡Tu tienda se llena y la gente se va! Mejórala a %1$s (aforo %2$s): clic derecho en el bloque de tu tienda con el bloque nuevo. Conservas todo.",
    "tcgshop.shop.one_per_player.hint": "Mejor mejora la que ya tienes: clic derecho en su bloque de tienda para la mejora directa (cuesta el precio de la siguiente tienda menos una parte de la actual), o clic derecho en él con uno de nivel superior. Conservas todo.",
    "tcgshop.shop.one_per_player.hint_core": "Mejor mejora la que ya tienes: clic derecho en su bloque de tienda con uno de nivel superior. Conservas todo.",
    "tcgshop.shop.max_shops.hint": "Mejor mejora una de las que tienes: clic derecho en su bloque de tienda para la mejora directa (cuesta el precio de la siguiente tienda menos una parte de la actual), o clic derecho en él con uno de nivel superior. Conservas todo.",
    "tcgshop.shop.max_shops.hint_core": "Mejor mejora una de las que tienes: clic derecho en su bloque de tienda con uno de nivel superior. Conservas todo.",
    "item.tcgshop.mop.tip": "Limpia charcos, popó y desorden de tu tienda. En el piso de tu tienda, quita mugre. De vez en cuando aparece un sobre barato en la popó que dejó un cliente o un Pokémon.",
    "item.tcgshop.deodorant_spray.tip": "Clic derecho para rociar. Quita el mal olor de tu tienda y de los clientes apestosos; dentro de tu tienda su nube sigue refrescando a cada cliente apestoso por un rato (salvo que el servidor la haya desactivado). Clic derecho en un grafiti para borrarlo.",
    "tcgshop.loan.how": "Cuanto mejor es tu teléfono, más a menudo llegan las ofertas y más grandes son (máximo %1$s). Un buen historial de crédito sube la cantidad y baja el interés (%2$s-%3$s%%); pagar tarde lo empeora.",
}

assert EN.keys() == ES.keys()

for f, d in (("en_us.json", EN), ("es_es.json", ES)):
    p = R / f
    raw = p.read_bytes().decode("utf-8")
    crlf = "\r\n" in raw
    j = json.loads(raw)
    # keys this script adds (the "_core" hints for directCoreUpgrade = false); every other key must already exist
    NEW = {"tcgshop.status.upgrade_core", "tcgshop.shop.one_per_player.hint_core", "tcgshop.shop.max_shops.hint_core"}
    missing = [k for k in d if k not in j and k not in NEW]
    if missing:
        raise SystemExit(f"{f}: unknown keys {missing}")
    j.update(d)
    out = json.dumps(j, ensure_ascii=False, indent=2) + "\n"
    if crlf:
        out = out.replace("\n", "\r\n")
    p.write_bytes(out.encode("utf-8"))
print("ok", len(EN), "keys")
