#!/usr/bin/env python3
"""1.3 C7 part 1 review fixes: theme park texts (en_us + es_es). Run AFTER gen_lang_14_park.py (it overrides some keys).

What each text describes, and where the code does it:
  * protection (ParkRules.mayBreak): the blocks of a built structure cannot be broken in survival by anyone, the owner
    included (break the ticket booth to take the whole structure down); booths, paths and lamps only by the park's
    owner; every other block inside a park zone is not protected (a zone over someone else's build never locks them out).
  * rebuild (ParkDesign.dismantle / ParkRules.removed / placeProblem / placed): design blocks missing when a structure
    is taken down (blown up, pushed by a piston...) are written on the dropped item ("miss"); placing it again rebuilds
    them for ParkConfig.rebuildBlockPrice each (default 250,000) from the wallet, and it cannot be placed without it.
  * ride tickets (ParkData.ticketFactor, ParkSim): ticket factor = 1 / sqrt(ticket / default), 0.5-2, multiplies the
    ride's popularity (its share of the rides) and the riders who want it.
Run:  python -I -X utf8 tools/gen_lang_14_parkfix.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common" / "src" / "main" / "resources" / "assets" / "tcgshop" / "lang"

EN = {
    "tcgshop.park.err.protected": "Only the owner of this theme park can break its ticket booths, paths and lamps.",
    "tcgshop.park.err.design_block": "This block is part of the %s. Its owner takes the whole structure down by breaking its ticket booth.",
    "tcgshop.park.err.rebuild": "Placing it again rebuilds its %2$s missing blocks for %1$s, and your wallet doesn't have that much.",
    "tcgshop.park.rebuilt": "Paid %s to rebuild %s missing blocks of the structure.",
    "tcgshop.park.tip.missing": "%s blocks missing · rebuilt for %s when placed",
    "tcgshop.park.info.owner": "Manage it in the Park app. Its blocks can't be broken one by one: breaking this booth takes the structure down and gives the item back.",
    "tcgshop.park.price.info": "Entry: visitors compare the ticket with the fair price, which grows with your stars: visitor factor = 1.6 - 0.6 x ticket / fair price (between x0.1 and x1.3). Stands: the share of visitors who buy falls as the price rises above its default (x price ratio^-0.7). Ride tickets are set in the Rides tab: the ride's popularity and the riders who want it are both x 1 / square root of the ticket ratio (between x0.5 and x2).",
}

ES = {
    "tcgshop.park.err.protected": "Solo el dueño de este parque temático puede romper sus taquillas, caminos y faroles.",
    "tcgshop.park.err.design_block": "Este bloque es parte de: %s. Su dueño desmonta toda la estructura rompiendo su taquilla.",
    "tcgshop.park.err.rebuild": "Al colocarla de nuevo se reconstruyen sus %2$s bloques faltantes por %1$s, y no tienes tanto en tu cartera.",
    "tcgshop.park.rebuilt": "Pagaste %s para reconstruir %s bloques faltantes de la estructura.",
    "tcgshop.park.tip.missing": "Faltan %s bloques · se reconstruyen por %s al colocarla",
    "tcgshop.park.info.owner": "Adminístralo en la app Parque. Sus bloques no se pueden romper uno por uno: romper esta taquilla desmonta la estructura y te devuelve el objeto.",
    "tcgshop.park.price.info": "Entrada: los visitantes comparan el boleto con el precio justo, que sube con tus estrellas: factor de visitantes = 1.6 - 0.6 x boleto / precio justo (entre x0.1 y x1.3). Puestos: la parte de los visitantes que compra baja cuando el precio sube por encima del normal (x proporción de precio^-0.7). Los boletos de los juegos se ponen en la pestaña Juegos: la popularidad del juego y los pasajeros que lo quieren se multiplican por 1 / raíz cuadrada de la proporción del boleto (entre x0.5 y x2).",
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
