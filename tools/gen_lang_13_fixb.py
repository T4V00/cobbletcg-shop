#!/usr/bin/env python3
"""1.2 texts, group B review fixes: the shop status screen's staff tab now lists every cashier, the guard count,
the janitors and the partners. Code: client/screen/ShopStatusScreen.java, shop/ShopMissions.java.

Usage: python tools/gen_lang_13_fixb.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    "tcgshop.status.cashiers": ("Cajeros %s/%s", "Cashiers %s/%s"),
    "tcgshop.status.guards": ("Guardias %s/%s", "Guards %s/%s"),
    "tcgshop.status.janitors": ("Conserjes %s/%s", "Janitors %s/%s"),
    "tcgshop.status.partners": ("Socios (%s)", "Partners (%s)"),
    "tcgshop.status.nobody": ("Nadie", "Nobody"),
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
