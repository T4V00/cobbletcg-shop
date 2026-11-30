#!/usr/bin/env python3
"""1.3 C1 core (second part): shop size choice, Customer's Hall, late-game stage and the Empire app (en_us + es_es).

What each text describes, and where the code does it:
  * tcgshop.size.*: lategame/size/ShopSizes + lategame/size/client/ShopSizeScreen. From LateGameConfig.sizeChoiceFromTier
    (Iron) up the side is any even value from the previous tier's side + 2 to the tier's side (Iron 34-40 ... Netherite
    82-100). Placing a core gives the largest side that does not overlap another shop and opens the selector; an
    upgrade grows to the largest side that fits (never smaller than before) and opens it too; the phone's Shop app has
    a size button ("⤢ WxW", the current side) in its top bar. Resizing is free, checked again on the server (range, overlap, the shop's Customer's
    Hall must stay inside). Capacity, staff caps and display limits come from the tier (Zone.baseCapacity,
    ShopServer.*Cap); protection, decoration needs (DecorScore.k(size)), cleanliness caps and staff reach use the side.
    Shrinking leaves the blocks past the new edge outside the shop.
  * tcgshop.shop.overlap / upgrade_overlap / core_upgrade.block.overlap: the size shown is the smallest side the tier
    allows there (CoreUpgrade.newSize = ShopSizes.upgradeNeed); placement fails only when not even that fits.
  * tcgshop.hall.* and block.tcgshop.customers_hall: lategame/hall (HallBlock, CustomersHall, HallItem). 10x10 floor with
    3-block corner pillars; placed only fully inside a shop the player manages; one per shop (an older hall left outside
    a moved shop no longer counts); while the shop is active and the whole hall is inside its area: +hallArrivalBonus
    (5%) customer arrival chance and hallSpawnShare (100%) of arriving customers appear on its floor while the shop has
    room (ShopLife.spawnAt), then leave through a door / past the edge as usual. Sold in Exclusives (Furniture Seller and
    phone Furniture app) for hallPrice (10,000,000), never resold. Breaking any block breaks it and drops the hall item.
  * tcgshop.empire.*: lategame/empire (Empire, EmpireApp). The late game starts for good the first time the Ranking
    capital reaches lateGameCapital (100,000,000; Ranking.refresh); the Empire app lists the registered late-game systems
    with their unlock prices (paid from the wallet, two clicks, late game only); none are registered yet in this part.
  * 1.4.0 (H): the hall keys gen_lang_14_halls.py also writes (several halls per shop) carry the same 1.4.0 texts
    here, so the two scripts can run in any order.
Merges the keys below into en_us.json / es_es.json, keeping the files' line endings.
Usage: python tools/gen_lang_14_lategame.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common/src/main/resources/assets/tcgshop/lang"

EN = {
    # ---------------------------------------------------------------- shop size
    "tcgshop.shop.overlap": "Not here: it would overlap another shop (even at the smallest size this tier allows)",
    "tcgshop.shop.upgrade_overlap": "Can't upgrade: a %s×%s area (the smallest this tier allows here) would overlap another shop.",
    "tcgshop.core_upgrade.block.overlap": "Can't upgrade: a %1$s×%2$s area (the smallest this tier allows here) would overlap another shop. Leave more room around it.",
    "tcgshop.size.title": "Shop size",
    # %1$s = tier, %2$s/%3$s = side
    "tcgshop.size.head_placed": "Your %1$s shop was created with the largest area that fits here (%2$s×%3$s). This tier lets you choose its size:",
    "tcgshop.size.head": "%1$s shop · current area %2$s×%3$s. Pick another size if you want:",
    "tcgshop.size.range": "Allowed: %s to %s (steps of 2)",
    "tcgshop.size.fit": "Fits here: up to %s×%s",
    "tcgshop.size.fit_none": "No larger size fits next to the other shops",
    "tcgshop.size.hall": "Your Customer's Halls need at least %s×%s",
    "tcgshop.size.shrink_warn": "Smaller: blocks past the new edge stop being part of the shop (unprotected, not counted).",
    "tcgshop.size.info": "The tier still sets the customers, capacity, staff limits and display limits. The size only changes the area: protection, decoration needs, cleanliness and everything measured inside the shop use it. Changing it is free and can be done again from the phone (My shop → the ⤢ size button in the top bar).",
    "tcgshop.size.apply": "Set %s×%s",
    "tcgshop.size.keep": "Keep %s×%s",
    "tcgshop.size.phone_btn": "⤢ %s×%s",
    "tcgshop.size.phone_tip": "Change the shop's size (%s to %s). Free; it must not overlap another shop and must keep your Customer's Hall inside.",
    # %1$s/%2$s = new side, %3$s/%4$s = old side
    "tcgshop.size.done": "Shop resized to %1$s×%2$s (it was %3$s×%4$s).",
    "tcgshop.size.shrunk_hint": "Blocks outside the new edge are no longer part of the shop: they are not protected and customers ignore them.",
    "tcgshop.size.chat": "Choose your shop's size (%s to %s):",
    "tcgshop.size.chat_hover": "Set the area to %s×%s",
    # %1$s/%2$s = side asked, %3$s = min, %4$s = max
    "tcgshop.size.err.not_manager": "Only the owner or a partner can resize this shop.",
    "tcgshop.size.err.dormant": "This shop is dormant: place its core again first.",
    "tcgshop.size.err.no_choice": "This shop's tier has no size choice.",
    "tcgshop.size.err.range": "%1$s×%2$s is not allowed for this tier: pick an even size from %3$s to %4$s.",
    "tcgshop.size.err.overlap": "Can't resize: a %1$s×%2$s area would overlap another shop.",
    "tcgshop.size.err.hall": "Can't resize to %1$s×%2$s: one of your Customer's Halls would be left outside the shop.",
    "tcgshop.size.err.same": "The shop already has that size.",
    # ---------------------------------------------------------------- Customer's Hall
    "block.tcgshop.customers_hall": "Customer's Hall",
    "block.tcgshop.customers_hall_piece": "Customer's Hall",
    "tcgshop.hall.tip.flavor": "Marble, gold and a red carpet: the grand entrance of a real tycoon.",
    "tcgshop.hall.tip.size": "Floor of %s×%s blocks, %s-block pillars on the corners",
    "tcgshop.hall.tip.where": "Only inside your own shop (all of it), up to %s per shop",
    "tcgshop.hall.tip.effect": "Each hall brings %1$s more customer arrivals; %2$s of the customers arrive on the halls (the shop's only entrance)",
    "tcgshop.hall.tip.no_resale": "Exclusive: cannot be resold",
    "tcgshop.hall.no_resale": "The Customer's Hall cannot be resold",
    "tcgshop.hall.bought_hint": "Place it inside your shop, in front of the door: it spreads 10×10 forward from where you look (4 tiles to your left, 5 to your right). A shop can hold several halls.",
    "tcgshop.hall.placed": "Customer's Hall open (%2$s/%3$s in this shop)! Each hall brings %1$s more customer arrivals, and customers now arrive on your halls.",
    "tcgshop.hall.err.room": "No room: the hall needs a free %s×%s floor and %s blocks of height on its corners.",
    "tcgshop.hall.err.not_in_shop": "The Customer's Hall must be placed completely inside your shop.",
    "tcgshop.hall.err.not_manager": "You can only place it inside a shop you own or are a partner of.",
    "tcgshop.hall.err.has_hall": "This shop already has the maximum number of halls (%s).",
    # %1$s = owner, %2$s = bonus, %3$s = share
    "tcgshop.hall.info.working": "Customer's Hall of %1$s's shop: working (halls %4$s). +%2$s customer arrivals in total; %3$s of the customers arrive on the halls.",
    "tcgshop.hall.info.second": "This hall is not working: its shop already has the maximum number of working halls (%s).",
    "tcgshop.hall.info.idle": "This Customer's Hall is not working: all of it must be inside the shop it was placed in, and that shop must be active (its core in place).",
    # ---------------------------------------------------------------- late game / Empire
    "tcgshop.phone.empire": "Empire",
    "tcgshop.empire.title": "Empire",
    "tcgshop.empire.notice.title": "The late game begins!",
    "tcgshop.empire.notice.reached": "Your capital reached %s: the Empire app is open for good.",
    "tcgshop.empire.reached": "Your capital reached %s! The late game begins: open the Empire app on your phone.",
    "tcgshop.empire.announce": "%1$s's capital reached %2$s: a new TCG empire is born!",
    "tcgshop.empire.err.locked": "The Empire opens when your Ranking capital reaches %s.",
    "tcgshop.empire.err.price_changed": "The price changed to %s. Check it and try again.",
    "tcgshop.empire.err.money": "You need %s in your wallet.",
    # %1$s = system name, %2$s = price
    "tcgshop.empire.unlocked": "%1$s unlocked for %2$s.",
    "tcgshop.empire.your_empire": "Your empire",
    "tcgshop.empire.stage_open": "Late game: open",
    "tcgshop.empire.since_day": "Since day %s",
    "tcgshop.empire.stage_locked": "Late game: locked",
    "tcgshop.empire.locked_text": "It opens for good the first time your Ranking capital reaches %s (wallet + registers + shop value + assets - loan owed, refreshed every minute).",
    "tcgshop.empire.capital": "Capital",
    "tcgshop.empire.wallet": "Wallet",
    "tcgshop.empire.systems": "Late-game systems",
    "tcgshop.empire.none": "No late-game systems are available on this server yet. When there are, each one appears here with its unlock price.",
    "tcgshop.empire.unlocked_tag": "Unlocked",
    "tcgshop.empire.open": "Open",
    "tcgshop.empire.unlock": "Unlock",
    "tcgshop.empire.confirm": "Sure?",
    "tcgshop.empire.unlock_price": "Unlock for %s",
    "tcgshop.empire.confirm_price": "Click again to pay %s",
    "tcgshop.empire.need_late": "Reach the late game first",
    "tcgshop.empire.need_money": "Not enough money in your wallet",
    "tcgshop.empire.no_panel": "Unlocked. This version has no screen for it.",
}

ES = {
    "tcgshop.shop.overlap": "Aquí no: se solaparía con otra tienda (incluso con el tamaño más chico que permite este nivel)",
    "tcgshop.shop.upgrade_overlap": "No se puede mejorar: una zona de %s×%s (la más chica que permite este nivel aquí) se solaparía con otra tienda.",
    "tcgshop.core_upgrade.block.overlap": "No se puede mejorar: un área de %1$s×%2$s (la más chica que permite este nivel aquí) chocaría con otra tienda. Deja más espacio alrededor.",
    "tcgshop.size.title": "Tamaño de la tienda",
    "tcgshop.size.head_placed": "Tu tienda de %1$s se creó con el área más grande que cabe aquí (%2$s×%3$s). Este nivel te deja elegir su tamaño:",
    "tcgshop.size.head": "Tienda de %1$s · área actual %2$s×%3$s. Elige otro tamaño si quieres:",
    "tcgshop.size.range": "Permitido: de %s a %s (de 2 en 2)",
    "tcgshop.size.fit": "Cabe aquí: hasta %s×%s",
    "tcgshop.size.fit_none": "No cabe un tamaño mayor junto a las otras tiendas",
    "tcgshop.size.hall": "Tus Salones de Clientes necesitan al menos %s×%s",
    "tcgshop.size.shrink_warn": "Más chica: los bloques que queden fuera del nuevo borde dejan de ser parte de la tienda (sin protección, no cuentan).",
    "tcgshop.size.info": "El nivel sigue fijando los clientes, la capacidad, el límite de personal y el de exhibidores. El tamaño sólo cambia el área: la protección, la decoración necesaria, la limpieza y todo lo que se mide dentro de la tienda la usan. Cambiarlo es gratis y lo puedes volver a hacer desde el celular (Mi tienda → el botón ⤢ de tamaño en la barra superior).",
    "tcgshop.size.apply": "Poner %s×%s",
    "tcgshop.size.keep": "Dejar %s×%s",
    "tcgshop.size.phone_btn": "⤢ %s×%s",
    "tcgshop.size.phone_tip": "Cambia el tamaño de la tienda (de %s a %s). Es gratis; no puede solaparse con otra tienda y tu Salón de Clientes debe quedar adentro.",
    "tcgshop.size.done": "Tienda redimensionada a %1$s×%2$s (antes era %3$s×%4$s).",
    "tcgshop.size.shrunk_hint": "Los bloques fuera del nuevo borde ya no son parte de la tienda: no están protegidos y los clientes los ignoran.",
    "tcgshop.size.chat": "Elige el tamaño de tu tienda (de %s a %s):",
    "tcgshop.size.chat_hover": "Poner el área en %s×%s",
    "tcgshop.size.err.not_manager": "Sólo el dueño o un socio puede cambiar el tamaño de esta tienda.",
    "tcgshop.size.err.dormant": "Esta tienda está inactiva: primero vuelve a colocar su núcleo.",
    "tcgshop.size.err.no_choice": "El nivel de esta tienda no permite elegir tamaño.",
    "tcgshop.size.err.range": "%1$s×%2$s no está permitido para este nivel: elige un tamaño par de %3$s a %4$s.",
    "tcgshop.size.err.overlap": "No se puede cambiar: un área de %1$s×%2$s se solaparía con otra tienda.",
    "tcgshop.size.err.hall": "No se puede poner %1$s×%2$s: alguno de tus Salones de Clientes quedaría fuera de la tienda.",
    "tcgshop.size.err.same": "La tienda ya tiene ese tamaño.",
    "block.tcgshop.customers_hall": "Salón de Clientes",
    "block.tcgshop.customers_hall_piece": "Salón de Clientes",
    "tcgshop.hall.tip.flavor": "Mármol, oro y alfombra roja: la gran entrada de un verdadero magnate.",
    "tcgshop.hall.tip.size": "Piso de %s×%s bloques, columnas de %s bloques en las esquinas",
    "tcgshop.hall.tip.where": "Sólo dentro de tu propia tienda (completo), hasta %s por tienda",
    "tcgshop.hall.tip.effect": "Cada salón suma un %1$s de llegadas de clientes; el %2$s de los clientes llega por los salones (la única entrada de la tienda)",
    "tcgshop.hall.tip.no_resale": "Exclusivo: no se puede revender",
    "tcgshop.hall.no_resale": "El Salón de Clientes no se puede revender",
    "tcgshop.hall.bought_hint": "Colócalo dentro de tu tienda, frente a la puerta: se extiende 10×10 hacia donde miras (4 baldosas a tu izquierda, 5 a tu derecha). Una tienda puede tener varios salones.",
    "tcgshop.hall.placed": "¡Salón de Clientes abierto (%2$s/%3$s en esta tienda)! Cada salón suma un %1$s de llegadas, y ahora los clientes llegan por tus salones.",
    "tcgshop.hall.err.room": "No hay espacio: el salón necesita un piso libre de %s×%s y %s bloques de alto en sus esquinas.",
    "tcgshop.hall.err.not_in_shop": "El Salón de Clientes debe quedar completamente dentro de tu tienda.",
    "tcgshop.hall.err.not_manager": "Sólo lo puedes colocar dentro de una tienda tuya o de la que eres socio.",
    "tcgshop.hall.err.has_hall": "Esta tienda ya tiene el máximo de Salones de Clientes (%s).",
    "tcgshop.hall.info.working": "Salón de Clientes de la tienda de %1$s: funcionando (salones %4$s). +%2$s de llegadas de clientes en total; el %3$s de los clientes llega por los salones.",
    "tcgshop.hall.info.second": "Este salón no funciona: su tienda ya tiene el máximo de salones funcionando (%s).",
    "tcgshop.hall.info.idle": "Este Salón de Clientes no funciona: debe quedar completo dentro de la tienda donde se colocó, y esa tienda debe estar activa (con su núcleo puesto).",
    "tcgshop.phone.empire": "Imperio",
    "tcgshop.empire.title": "Imperio",
    "tcgshop.empire.notice.title": "¡Empieza el juego avanzado!",
    "tcgshop.empire.notice.reached": "Tu capital llegó a %s: la app Imperio quedó abierta para siempre.",
    "tcgshop.empire.reached": "¡Tu capital llegó a %s! Empieza el juego avanzado: abre la app Imperio en tu celular.",
    "tcgshop.empire.announce": "El capital de %1$s llegó a %2$s: ¡nace un nuevo imperio del TCG!",
    "tcgshop.empire.err.locked": "El Imperio se abre cuando tu capital del Ranking llega a %s.",
    "tcgshop.empire.err.price_changed": "El precio cambió a %s. Revísalo e inténtalo de nuevo.",
    "tcgshop.empire.err.money": "Necesitas %s en tu billetera.",
    "tcgshop.empire.unlocked": "%1$s desbloqueado por %2$s.",
    "tcgshop.empire.your_empire": "Tu imperio",
    "tcgshop.empire.stage_open": "Juego avanzado: abierto",
    "tcgshop.empire.since_day": "Desde el día %s",
    "tcgshop.empire.stage_locked": "Juego avanzado: bloqueado",
    "tcgshop.empire.locked_text": "Se abre para siempre la primera vez que tu capital del Ranking llega a %s (billetera + cajas + valor de las tiendas + activos - lo que debes del préstamo; se actualiza cada minuto).",
    "tcgshop.empire.capital": "Capital",
    "tcgshop.empire.wallet": "Billetera",
    "tcgshop.empire.systems": "Sistemas del juego avanzado",
    "tcgshop.empire.none": "Este servidor todavía no tiene sistemas de juego avanzado. Cuando los haya, cada uno aparecerá aquí con su precio de desbloqueo.",
    "tcgshop.empire.unlocked_tag": "Desbloqueado",
    "tcgshop.empire.open": "Abrir",
    "tcgshop.empire.unlock": "Desbloquear",
    "tcgshop.empire.confirm": "¿Seguro?",
    "tcgshop.empire.unlock_price": "Desbloquear por %s",
    "tcgshop.empire.confirm_price": "Haz clic otra vez para pagar %s",
    "tcgshop.empire.need_late": "Primero llega al juego avanzado",
    "tcgshop.empire.need_money": "No te alcanza el dinero de la billetera",
    "tcgshop.empire.no_panel": "Desbloqueado. Esta versión no tiene pantalla para esto.",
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
