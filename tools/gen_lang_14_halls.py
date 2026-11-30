#!/usr/bin/env python3
"""1.4.0 texts, H: the Customer's Hall (Wide) 11x10 variant, up to hallMaxPerShop halls per shop, halls as the only
customer entrance, hall info in the Manager Glasses. Code: lategame/hall (HallShape, CustomersHall, HallBlock, HallItem,
HallRegistry), shop/ShopLife (hall arrivals and their waiting line), client/ShopClient (glasses line).

Replaces the 1.3 hall texts that changed meaning (one hall per shop -> several). gen_lang_14_lategame.py writes the
same 1.4.0 texts for the keys both scripts share, so the two can run in any order.

Usage: python tools/gen_lang_14_halls.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    "block.tcgshop.customers_hall_wide": ("Salón de Clientes (Ancho)", "Customer's Hall (Wide)"),
    "block.tcgshop.customers_hall_wide_piece": ("Salón de Clientes (Ancho)", "Customer's Hall (Wide)"),
    "tcgshop.hall.tip.wide": ("11 de ancho: se centra en la baldosa donde lo colocas, ideal frente a una puerta de fachada impar.",
                              "11 wide: centred on the tile you place it on, made for a door in an odd-width front."),
    "tcgshop.hall.tip.where": ("Sólo dentro de tu propia tienda (completo), hasta %s por tienda",
                               "Only inside your own shop (all of it), up to %s per shop"),
    "tcgshop.hall.tip.effect": ("Cada salón suma un %1$s de llegadas de clientes; el %2$s de los clientes llega por los salones (la única entrada de la tienda)",
                                "Each hall brings %1$s more customer arrivals; %2$s of the customers arrive on the halls (the shop's only entrance)"),
    "tcgshop.hall.bought_hint": ("Colócalo dentro de tu tienda, frente a la puerta: se extiende 10×10 hacia donde miras (4 baldosas a tu izquierda, 5 a tu derecha). Una tienda puede tener varios salones.",
                                 "Place it inside your shop, in front of the door: it spreads 10×10 forward from where you look (4 tiles to your left, 5 to your right). A shop can hold several halls."),
    "tcgshop.hall.bought_hint_wide": ("Colócalo dentro de tu tienda, frente a la puerta: se extiende 11×10 hacia donde miras, centrado en la baldosa donde lo pones (5 baldosas a cada lado). Una tienda puede tener varios salones.",
                                      "Place it inside your shop, in front of the door: it spreads 11×10 forward from where you look, centred on the tile you place it on (5 tiles each side). A shop can hold several halls."),
    "tcgshop.hall.placed": ("¡Salón de Clientes abierto (%2$s/%3$s en esta tienda)! Cada salón suma un %1$s de llegadas, y ahora los clientes llegan por tus salones.",
                            "Customer's Hall open (%2$s/%3$s in this shop)! Each hall brings %1$s more customer arrivals, and customers now arrive on your halls."),
    "tcgshop.hall.err.has_hall": ("Esta tienda ya tiene el máximo de Salones de Clientes (%s).",
                                  "This shop already has the maximum number of halls (%s)."),
    "tcgshop.hall.info.working": ("Salón de Clientes de la tienda de %1$s: funcionando (salones %4$s). +%2$s de llegadas de clientes en total; el %3$s de los clientes llega por los salones.",
                                  "Customer's Hall of %1$s's shop: working (halls %4$s). +%2$s customer arrivals in total; %3$s of the customers arrive on the halls."),
    "tcgshop.hall.info.second": ("Este salón no funciona: su tienda ya tiene el máximo de salones funcionando (%s).",
                                 "This hall is not working: its shop already has the maximum number of working halls (%s)."),
    "tcgshop.size.hall": ("Tus Salones de Clientes necesitan al menos %s×%s", "Your Customer's Halls need at least %s×%s"),
    "tcgshop.size.err.hall": ("No se puede poner %1$s×%2$s: alguno de tus Salones de Clientes quedaría fuera de la tienda.",
                              "Can't resize to %1$s×%2$s: one of your Customer's Halls would be left outside the shop."),
    "tcgshop.goggles.halls": ("Salones: %s/%s · %s llegadas hoy", "Halls: %s/%s · %s arrivals today"),
}


def load(path):
    raw = path.read_bytes()
    return json.loads(raw.decode("utf-8")), ("\r\n" if b"\r\n" in raw else "\n")


def main():
    pe, pn = LANG / "es_es.json", LANG / "en_us.json"
    es, eol_es = load(pe)
    en, eol_en = load(pn)
    for k, (a, b) in T.items():
        es[k], en[k] = a, b
    assert set(es) == set(en), "es_es and en_us key sets differ: " + str(sorted(set(es) ^ set(en))[:10])
    # keep each file's own line endings
    pe.write_text(json.dumps(es, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline=eol_es)
    pn.write_text(json.dumps(en, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline=eol_en)
    print(f"{len(T)} texts")


if __name__ == "__main__":
    main()
