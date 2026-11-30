#!/usr/bin/env python3
"""1.2 grading group (D6 Grade-Breaking Pliers + Card Restorer, D8 re-centered grading odds): en_us + es_es texts.
The grade info texts (odds note, age paragraph) live in tools/gen_lang_gradeinfo.py, which this script runs first so
both stay in sync. Usage: python tools/gen_lang_13_grading.py"""
import json
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    "item.tcgshop.grade_pliers": ("Pinzas Rompe-Grado", "Grade-Breaking Pliers"),
    "tcgshop.pliers.tip1": ("Rompen el slab de una carta gradeada por debajo de Grado 5.0: la carta queda parcialmente dañada.",
                            "Cracks the slab of a graded card below Grade 5.0: the card becomes partially damaged."),
    "tcgshop.pliers.tip2": ("Ten el slab en la otra mano y usa las pinzas, o en el inventario haz clic derecho sobre el slab con las pinzas.",
                            "Hold the slab in your other hand and use the pliers, or right-click the slab with the pliers in your inventory."),
    "tcgshop.pliers.uses": ("Usos: %s/%s", "Uses: %s/%s"),
    "tcgshop.pliers.how": ("Ten en la otra mano una carta gradeada por debajo de 5.0 para romper su slab.",
                           "Hold a graded card below 5.0 in your other hand to crack its slab."),
    "tcgshop.pliers.too_high": ("Sólo se pueden romper slabs por debajo de Grado 5.0.", "Only slabs below Grade 5.0 can be cracked."),
    "tcgshop.pliers.not_graded": ("Esa carta no tiene slab que romper.", "That card has no slab to crack."),
    "tcgshop.pliers.already": ("Esa carta ya está dañada: mándala al Restaurador de cartas.", "That card is already damaged: send it to the Card Restorer."),
    "tcgshop.pliers.cracked": ("Rompiste el slab de %s (tenía Grado %s). Su certificado ya no vale; el Restaurador de cartas puede volver a gradearla.",
                               "You cracked the slab of %s (it was Grade %s). Its certificate is void; the Card Restorer can grade it again."),
    "tcgshop.damaged.suffix": ("[Dañada]", "[Damaged]"),
    "tcgshop.damaged.tooltip": ("Parcialmente dañada (era CG %s)", "Partially damaged (was CG %s)"),
    "tcgshop.damaged.hint": ("Vale menos que una carta sin gradear. Restáurala en el teléfono: CobbleGrade → Restaurar.",
                             "Worth less than an ungraded card. Restore it on the phone: CobbleGrade → Restore."),
    "tcgshop.grade.tab.restore": ("Restaurar", "Restore"),
    "tcgshop.grade.service.restore": ("Restaurador de cartas", "Card Restorer"),
    # tcgshop.restore.intro / tcgshop.restore.empty: now in gen_lang_13_fixg.py (old-print odds, off hand)
    "tcgshop.restore.send": ("Restaurar %s · %s · %s", "Restore %s · %s · %s"),
    "tcgshop.restore.pick": ("Haz clic en las cartas para elegirlas", "Click cards to select them"),
    "tcgshop.restore.none_selected": ("Elige al menos una carta parcialmente dañada de tu inventario.", "Pick at least one partially damaged card from your inventory."),
    "tcgshop.restore.sent": ("%s carta(s) enviadas al Restaurador de cartas por %s. Recógelas en CobbleGrade → Mis pedidos.",
                             "%s card(s) sent to the Card Restorer for %s. Collect them in CobbleGrade → My orders."),
}


def main():
    subprocess.run([sys.executable, str(HERE / "gen_lang_gradeinfo.py")], check=True)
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
