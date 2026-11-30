#!/usr/bin/env python3
"""1.3 C7 part 2 review fixes: festival refusal texts (en_us + es_es). Run AFTER gen_lang_14_park2.py.

What each text describes, and where the code does it:
  * ParkNet.festival refuses (nothing is charged) while the park is closed by its owner, while the till is below
    ParkConfig.tillFloor (bankrupt), or while the park rating is 0 (no entrance gate, or broken / unstaffed rides pull
    it to 0), because ParkSim.step brings no visitors in those states. ParkApp shows the same reason in the Events tab
    and disables the start buttons.
  * festival prices are paid from the wallet and no longer added to the park's "Costs" stats (those are the till's
    upkeep, wages, parts and fines).
Run:  python -I -X utf8 tools/gen_lang_14_parkfix2.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common" / "src" / "main" / "resources" / "assets" / "tcgshop" / "lang"

EN = {
    "tcgshop.park.err.fest_closed": "Your park is closed: open it before starting a festival, or nobody will come.",
    "tcgshop.park.err.fest_bankrupt": "Your park till is below its minimum and the park is shut: deposit money before starting a festival.",
    "tcgshop.park.err.fest_no_stars": "Your park has 0 stars (no entrance gate, or broken rides and rides without an operator), so no visitors would come to a festival.",
}

ES = {
    "tcgshop.park.err.fest_closed": "Tu parque está cerrado: ábrelo antes de empezar un festival, o no vendrá nadie.",
    "tcgshop.park.err.fest_bankrupt": "La caja de tu parque está por debajo del mínimo y el parque está cerrado: deposita dinero antes de empezar un festival.",
    "tcgshop.park.err.fest_no_stars": "Tu parque tiene 0 estrellas (no tiene portal de entrada, o tiene juegos descompuestos y juegos sin operador), así que ningún visitante vendría a un festival.",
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
