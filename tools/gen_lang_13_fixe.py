#!/usr/bin/env python3
"""1.2 texts, group E review fixes: player trades refuse a confirmation of cards that changed while the summary was open,
the phone's staff app shows each employee's real wage (raises) and morale, a late answer to a raise request, and the
trade pickers' exact rarity filter.
Code: trade/TradeManager.java, client/screen/PhoneScreen.java, shop/StaffRaises.java, client/screen/CardFilterBar.java.

Usage: python tools/gen_lang_13_fixe.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    "tcgshop.trade.offer_changed": ("Las cartas de la mesa cambiaron: revísalas antes de confirmar.",
                                    "The cards on the table changed: check them before confirming."),
    "tcgshop.phone.wage_total": ("Sueldos: %s/día (con aumentos)", "Wages: %s/day (with raises)"),
    "tcgshop.phone.staff_pay_title": ("Sueldo y ánimo", "Wage and morale"),
    "tcgshop.phone.staff_pay_line": ("%1$s: %2$s/día (+%3$s%%), ánimo %4$s%%", "%1$s: %2$s/day (+%3$s%%), morale %4$s%%"),
    "tcgshop.raise.notice.expired.title": ("Demasiado tarde", "Too late"),
    "tcgshop.raise.notice.expired": ("El plazo para responder esta petición ya pasó: cuenta como ignorada.",
                                     "The time to answer this request has passed: it counts as ignored."),
    "tcgshop.tfilter.rarity_exact": ("Exacta", "Exact"),  # short: the label column is 52 px, right under "Rarity" (family)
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
