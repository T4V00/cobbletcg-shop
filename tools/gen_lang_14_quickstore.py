#!/usr/bin/env python3
"""1.3.5 F1: quick store cards into the Binder (en_us + es_es).

Where each text is used:
  * tcgshop.quickstore.title / question / yes / no / hint: client/screen/QuickStoreScreen, the Yes / No screen opened by
    right-clicking with cards in hand (question: %s = cards in that hand). Enter = Yes, Esc = No.
  * tcgshop.quickstore.no_binder: TcgShopClient (before asking) and binder/QuickStore.storeHeld: the player carries no
    General or Personal Binder of their own (or unbound).
  * tcgshop.quickstore.changed: QuickStore.storeHeld, the hand no longer holds the card that was asked about.
  * tcgshop.quickstore.stored: QuickStore.storeHeld, filed into the General Binder (%s cards). Personal Binder filings
    use the existing tcgshop.personal.stored / full_store texts.
  * tcgshop.quickstore.dropped: QuickStore.stackedOnBinder, cards dropped from the cursor onto a General Binder item.
Merges the keys below into en_us.json / es_es.json, keeping the files' line endings.
Usage: python tools/gen_lang_14_quickstore.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common/src/main/resources/assets/tcgshop/lang"

EN = {
    "tcgshop.quickstore.title": "Store in Binder",
    "tcgshop.quickstore.question": "Store %s card(s) in your Binder?",
    "tcgshop.quickstore.yes": "Yes",
    "tcgshop.quickstore.no": "No",
    "tcgshop.quickstore.hint": "Enter = Yes  ·  Esc = No",
    "tcgshop.quickstore.no_binder": "You don't have a Binder: carry a General Binder or a Personal Binder to store cards.",
    "tcgshop.quickstore.changed": "The cards in your hand changed: nothing was stored.",
    "tcgshop.quickstore.stored": "%s card(s) stored in your General Binder",
    "tcgshop.quickstore.dropped": "%s card(s) stored in this General Binder",
}

ES = {
    "tcgshop.quickstore.title": "Guardar en el binder",
    "tcgshop.quickstore.question": "¿Guardar %s carta(s) en tu binder?",
    "tcgshop.quickstore.yes": "Sí",
    "tcgshop.quickstore.no": "No",
    "tcgshop.quickstore.hint": "Enter = Sí  ·  Esc = No",
    "tcgshop.quickstore.no_binder": "No tienes un binder: lleva un Binder General o un Personal Binder para guardar cartas.",
    "tcgshop.quickstore.changed": "Las cartas de tu mano cambiaron: no se guardó nada.",
    "tcgshop.quickstore.stored": "%s carta(s) guardadas en tu Binder General",
    "tcgshop.quickstore.dropped": "%s carta(s) guardadas en este Binder General",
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
