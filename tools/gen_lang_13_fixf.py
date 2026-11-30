#!/usr/bin/env python3
"""1.2 texts, group F review fixes (D5 shop core): clicking a locked core in a sell grid only asks why (it never sells), a
partner holding the key of the owner's dormant shop, a direct upgrade request for a tier the shop no longer has (duplicated
click) or for a shop whose block is missing.
Code: shop/CardSales.java, shop/CoreUpgrade.java, client/screen/CardPickGrid.java.

Usage: python tools/gen_lang_13_fixf.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    # ------------------------------------------------------------------ direct upgrade refusals (nothing charged)
    "tcgshop.core_upgrade.stale": ("Esta tienda ya es de %s: no se te cobró nada. Revisa la nueva oferta de mejora.",
                                   "This shop is already %s: nothing was charged. Check the new upgrade offer."),
    "tcgshop.core_upgrade.no_block": ("Falta el bloque de la tienda en %s %s %s: vuelve a colocarlo antes de mejorarla. No se te cobró nada.",
                                      "The shop block is missing at %s %s %s: put it back before upgrading. Nothing was charged."),
    # ------------------------------------------------------------------ locked cores in the sell grids
    "tcgshop.core_sell.free": ("Ese bloque de tienda ya no está vinculado a ninguna tienda: se vende como un bloque normal.",
                               "That shop block is no longer linked to any shop: it sells like a plain one."),
    "tcgshop.core_sell.partner_key": ("Ese bloque es la llave de la tienda inactiva de %s (%s, %s×%s), donde eres socio. Solo el dueño puede "
                                      "restaurarla (colocando el bloque) o abandonarla: devuélveselo.",
                                      "That shop block is the key of %s's dormant shop (%s, %s×%s), where you are a partner. Only the owner "
                                      "can restore it (by placing the block) or abandon it: give it back to them."),
    "tcgshop.sell.core_partner_tip": ("Vinculado a una tienda inactiva donde eres socio: solo su dueño puede liberarlo (haz clic para ver más)",
                                      "Linked to a dormant shop where you are a partner: only its owner can free it (click for details)"),
    "tcgshop.sell.core_unknown_tip": ("Vinculado a otra tienda (de otra persona o que no se ve desde aquí): no se puede vender aquí. Haz clic para revisarlo",
                                      "Linked to another shop (someone else's, or one not visible from here): it can't be sold here. Click to check it"),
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
