#!/usr/bin/env python3
"""1.3 C7 licence-gating fix: "not for sale" text (en_us + es_es). Run AFTER gen_lang_14_parkfix2.py.

What the text describes, and where the code does it:
  * ShopDisplayBlock.put and ShopServer.stock refuse park structure items, park paths and park lamps on shop
    displays (ParkRules.isParkItem): park content is never sold in shops, so players without the licence can't buy it.
Run:  python -I -X utf8 tools/gen_lang_14_parkfix3.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common" / "src" / "main" / "resources" / "assets" / "tcgshop" / "lang"

EN = {
    "tcgshop.park.err.not_for_sale": "Theme park items can't be sold in a shop.",
}

ES = {
    "tcgshop.park.err.not_for_sale": "Los objetos del parque temático no se pueden vender en una tienda.",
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
