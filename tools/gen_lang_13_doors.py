#!/usr/bin/env python3
"""1.2 texts, group C "doors" (C3 + C4): the big storefront shutters (3x4, 3x5, 5x5 and 5x6, same iron-door rules as
the triple door) and the subtitles of the new roll-up / roll-down sounds of every shutter.
Code: shop/WideDoorBlock.java, shop/BigDoorBlock.java, shop/CleanBlocks.java, TcgSounds.java (door.shutter_*);
art: tools/gen_clean_assets.py doors.

Usage: python tools/gen_lang_13_doors.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    # ------------------------------------------------------------------ the big shutters
    "block.tcgshop.wide_door_3x4": ("Cortina metálica alta (3x4)", "Tall Storefront Shutter (3x4)"),
    "block.tcgshop.wide_door_3x5": ("Cortina metálica grande (3x5)", "Grand Storefront Shutter (3x5)"),
    "block.tcgshop.wide_door_5x5": ("Cortina metálica ancha (5x5)", "Wide Storefront Shutter (5x5)"),
    "block.tcgshop.wide_door_5x6": ("Cortina de bodega (5x6)", "Warehouse Shutter (5x6)"),
    # tooltip lines shared by the four sizes: %1$s = width, %2$s = height (tip2: %3$s = floor blocks = width)
    "block.tcgshop.big_door.tip": ("Cortina de %s bloques de ancho y %s de alto. Como una puerta de hierro: solo se abre con "
                                   "redstone (palanca, botón, placa) y los NPC no pueden abrirla.",
                                   "A shutter %s blocks wide and %s high. Like an iron door: only redstone opens it (lever, "
                                   "button, pressure plate) and NPCs can't open it."),
    "block.tcgshop.big_door.tip2": ("Se coloca desde el centro de abajo: necesita %sx%s espacios libres y %s bloques sólidos de piso. "
                                    "Si está cerrada, los clientes entran por otra puerta.",
                                    "Placed from the bottom center: needs %sx%s free spaces and %s solid floor blocks. While it's "
                                    "closed, customers come in through another door."),
    # placement refusals of the four big sizes (WideDoorBlock#problemMessage): %1$s = width, %2$s = height;
    # no_floor: %s = floor blocks (= width). The triple door keeps its own fixed tcgshop.wide_door.* texts.
    "tcgshop.big_door.no_room": ("La cortina necesita %sx%s espacios libres, con el bloque que apuntas en el centro de abajo.",
                                 "The shutter needs %sx%s free spaces, with the block you aim at in the bottom center."),
    "tcgshop.big_door.no_floor": ("La cortina necesita %s bloques sólidos de piso debajo.",
                                  "The shutter needs %s solid floor blocks under it."),
    # ------------------------------------------------------------------ roll sounds (every shutter, triple door included)
    "subtitles.tcgshop.door.shutter_open": ("Cortina metálica subiendo", "Shutter rolls up"),
    "subtitles.tcgshop.door.shutter_close": ("Cortina metálica bajando", "Shutter rolls down"),
    "subtitles.tcgshop.door.shutter_stop": ("Cortina metálica se detiene", "Shutter clanks to a stop"),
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
