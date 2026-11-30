#!/usr/bin/env python3
"""1.3.5 texts, F2: the Cleaning Robot (50,000,000 at the Furniture Seller / phone Furniture app). Every N real minutes it
cleans everything dirty in its shop within 3 seconds; the Manager Goggles show its countdown.
Code: shop/CleaningRobot.java, shop/CleaningRobotBlock.java, client/render/CleaningRobotClient.java, client/ShopClient.java;
art: tools/gen_robot_assets.py.

Usage: python tools/gen_lang_14_robot.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    "block.tcgshop.cleaning_robot": ("Robot de limpieza", "Cleaning Robot"),
    # no number: the interval is the server's config (the client's own config may differ)
    "block.tcgshop.cleaning_robot.tip": ("Cada pocos minutos reales (10 por defecto) limpia TODO lo sucio de tu tienda en 3 segundos: "
                                         "excrementos, grafitis, charcos, mugre y mal olor.",
                                         "Every few real minutes (10 by default) it cleans EVERYTHING dirty in your shop within 3 seconds: "
                                         "droppings, graffiti, puddles, grime and bad smell."),
    "block.tcgshop.cleaning_robot.tip2": ("Colócalo dentro de una tienda tuya (o de la que eres socio). Uno por tienda. "
                                          "Con las gafas de gerente ves cuánto le falta.",
                                          "Place it inside a shop you own (or are a partner of). One per shop. "
                                          "Wear the Manager Goggles to see its countdown."),
    # placing
    "tcgshop.robot.need_shop": ("El robot de limpieza solo funciona dentro de una tienda.", "The cleaning robot only works inside a shop."),
    "tcgshop.robot.not_yours": ("Solo puedes colocarlo en una tienda tuya o de la que eres socio.",
                                "You can only place it in a shop you own or are a partner of."),
    "tcgshop.robot.one_per_shop": ("Esta tienda ya tiene un robot de limpieza.", "This shop already has a cleaning robot."),
    "tcgshop.robot.placed": ("¡Robot de limpieza listo! Limpiará la tienda entera cada %s.",
                             "Cleaning robot ready! It will clean the whole shop every %s."),
    # status (click on it); %1$s = time left, %2$s = messes cleaned so far; no_shop: %s = placer
    "tcgshop.robot.status": ("Robot de limpieza: próxima limpieza en %s (%s suciedades limpiadas).",
                             "Cleaning robot: next cleaning in %s (%s messes cleaned so far)."),
    "tcgshop.robot.status_working": ("Robot de limpieza: ¡limpiando ahora!", "Cleaning robot: cleaning right now!"),
    "tcgshop.robot.status_no_shop": ("Robot de limpieza en pausa: debe estar dentro de una tienda de %s (dueño o socio).",
                                     "Cleaning robot idle: it must be inside a shop %s owns or is a partner of."),
    "tcgshop.robot.status_spare": ("Robot de limpieza en pausa: otro robot ya limpia esta tienda.",
                                   "Cleaning robot idle: another robot already cleans this shop."),
    "tcgshop.robot.status_dormant": ("Robot de limpieza en pausa: la tienda no tiene núcleo.",
                                     "Cleaning robot idle: the shop has no core."),
    # working; done: %1$s = messes cleaned, %2$s = interval
    "tcgshop.robot.started": ("¡El robot de limpieza se puso a trabajar!", "The cleaning robot is getting to work!"),
    "tcgshop.robot.done": ("Robot de limpieza: ¡tienda impecable! %s suciedades limpiadas. Vuelve en %s.",
                           "Cleaning robot: shop spotless! %s messes cleaned. Back in %s."),
    "tcgshop.robot.done_clean": ("Robot de limpieza: todo estaba limpio. Vuelve en %s.",
                                 "Cleaning robot: everything was already clean. Back in %s."),
    # Manager Goggles: label above the robot and the panel line (%s = the label)
    "tcgshop.robot.label_next": ("Limpieza en %s", "Cleaning in %s"),
    "tcgshop.robot.label_working": ("¡Limpiando!", "Cleaning!"),
    "tcgshop.robot.label_no_shop": ("En pausa: fuera de su tienda", "Idle: not in its shop"),
    "tcgshop.robot.label_spare": ("En pausa: ya hay otro robot", "Idle: another robot works here"),
    "tcgshop.robot.label_dormant": ("En pausa: tienda sin núcleo", "Idle: shop has no core"),
    "tcgshop.robot.hud": ("Robot: %s", "Robot: %s"),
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
    # keep each file's own line endings
    pe.write_text(json.dumps(es, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline=eol_es)
    pn.write_text(json.dumps(en, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline=eol_en)
    print(f"{len(T)} texts")


if __name__ == "__main__":
    main()
