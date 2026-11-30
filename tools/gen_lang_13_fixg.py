#!/usr/bin/env python3
"""1.2 texts, group G review fixes (D6 Card Restorer): the Restore tab now also lists damaged cards in the off hand, says
that cards filed in a binder must be taken out first, and (until 1.2.0 X4) gave the old-print restore rules; that intro text
now lives in tools/gen_lang_14_grading.py.
Code: client/screen/PhoneScreen.java (gradeRestore), grading/Grading.java (rollRestored), grading/GradingService.java.

Usage: python tools/gen_lang_13_fixg.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    # tcgshop.restore.intro: superseded by tools/gen_lang_14_grading.py (X4: restore uses the normal whole-grade
    # tables, never below the old grade; the argument is now Grading.OLD_YEAR, not a percentage).
    "tcgshop.restore.empty": (
        "No tienes cartas parcialmente dañadas en el inventario ni en la mano secundaria. Si guardaste alguna en una carpeta, "
        "sácala primero. Rompe un slab por debajo de Grado 5.0 con las Pinzas Rompe-Grado (Mayorista o Mercado del teléfono).",
        "No partially damaged cards in your inventory or off hand. If you filed one in a binder, take it out first. Crack a "
        "slab below Grade 5.0 with the Grade-Breaking Pliers (Wholesaler or phone Market)."),
}


def main():
    pe, pn = LANG / "es_es.json", LANG / "en_us.json"
    es = json.loads(pe.read_text(encoding="utf-8"))
    en = json.loads(pn.read_text(encoding="utf-8"))
    for k, (a, b) in T.items():
        es[k], en[k] = a, b
    pe.write_text(json.dumps(es, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    pn.write_text(json.dumps(en, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"{len(T)} texts")


if __name__ == "__main__":
    main()
