#!/usr/bin/env python3
"""
Matches each cobbletcg card with the equivalent card in the real engine (twinleaf.gg).
Input: engine/twinleaf_cards.json (exported by the engine) and the cobbletcg en_us lang.
Output: common/src/main/resources/data/tcgshop/tcgshop_ptcg/cards.json -> {"cobbletcg:<set>/cards/<id>": "<engine fullName>"}
Rules: same set code and number; otherwise (secret rarities with a different number), same name within the set;
Trainers and Energies also match by name in any set (they are reprints with the same effect).
Usage: python tools/gen_ptcg_map.py   (cards: catalog from ../masterball-api)
"""
import json
import re
import sys
import zipfile
from collections import defaultdict, Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "common/src/main/resources/data/tcgshop/tcgshop_ptcg/cards.json"
RARITY_SUFFIX = re.compile(r"\s+(SIR|IR|FA|HR|UR|SR|AR|TG|GG|SAR|CHR|CSR|ACE|PR|RR|RRR|S|SSR|Full Art|Secret|Gold|Rainbow)$", re.I)


def norm(s):
    s = s.replace("’", "'").replace("é", "e").replace("É", "E")
    s = RARITY_SUFFIX.sub("", s.strip())
    return re.sub(r"[^a-z0-9']", "", s.lower())


def num_key(no):
    """Printed number without leading zeros, letters kept: "TG01" -> "TG1", "SWSH001" -> "SWSH1", "105a" -> "105A"."""
    m = re.match(r"([A-Za-z]*)0*(\d+)([A-Za-z]*)", str(no or ""))
    return (m.group(1) + m.group(2) + m.group(3)).upper() if m else str(no or "").upper()


def main():
    tl = json.loads((ROOT / "engine/twinleaf_cards.json").read_text(encoding="utf-8"))
    by_code_num = {}
    by_code_name = defaultdict(list)
    by_name_any = defaultdict(list)
    for c in tl:
        by_code_num[(c["s"], str(c["num"]).lstrip("0"))] = c
        by_code_name[(c["s"], norm(c["n"]))].append(c)
        by_name_any[norm(c["n"])].append(c)
    by_code_full = {}
    for c in tl:
        by_code_full.setdefault((c["s"], num_key(c["num"])), c)
    codes = sorted(set(c["s"] for c in tl))

    sys.path.insert(0, str(Path(__file__).resolve().parent))
    import fetch_prices as fp  # MasterBall Traders API catalog
    catalog = fp.load_catalog(fp.API_CATALOG)
    cards = defaultdict(list)  # set -> [(id, code, number, printed number, name)]
    for c in fp.load_cards(catalog, {}):
        if c["pocket"]:
            continue  # pocket.json (its own generator)
        stamped = re.search(r"\s+(ETB|UPC)$", c["name"])  # stamped copy of a card of the same set: plays like it
        if stamped:
            cards[c["set"]].append((c["id"], c["code"], "", "", c["name"][:stamped.start()]))
        elif c["num"] > 0 and not c["promo"]:
            cards[c["set"]].append((c["id"], c["code"], str(c["num"]), num_key(c["no"]), c["name"]))

    # 2.7.2: entries that already exist stay as they are (saved decks use their engine names); only new cards are added
    old = json.loads(OUT.read_text(encoding="utf-8")) if OUT.exists() else {}
    out, stats, left = {}, {}, []
    for cset, lst in cards.items():
        def by_number(cd, num, full, name):
            for t in (by_code_full.get((cd, full)), by_code_num.get((cd, num))):
                if t and norm(t["n"]) == norm(name):
                    return t
            return None
        # engine code for this set: the one with the most number + name matches; a few matches by chance do not count
        votes = Counter()
        for _, code, num, full, name in lst:
            for cand in codes:
                if by_number(cand, num, full, name):
                    votes[cand] += 1
        code = lst[0][1]
        best = max(votes, key=lambda k: (votes[k], k == code, k)) if votes else code
        tcode = best if best == code or votes[best] >= 0.3 * len(lst) else code
        ok = 0
        for cid, _, num, full, name in lst:
            if cid in old:
                out[cid] = old[cid]
                ok += 1
                continue
            t = by_number(tcode, num, full, name)
            if t is None:
                same = by_code_name.get((tcode, norm(name)))
                t = sorted(same, key=lambda c: int(re.sub(r"\D", "", str(c["num"])) or 0))[0] if same else None
            if t is None:
                anyset = [c for c in by_name_any.get(norm(name), []) if c["st"] in (2, 3)]  # Trainer / Energy
                t = anyset[0] if anyset else None
            if t:
                out[cid] = t["f"]
                ok += 1
            else:
                left.append(cid + " " + name)
        stats[cset] = (tcode, ok, len(lst))
    out = {**old, **out}
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(out, indent=0, sort_keys=True), encoding="utf-8")
    # identical copy for the client (duel screen)
    (ROOT / "common/src/main/resources/assets/tcgshop/ptcg/cards.json").write_text(json.dumps(out, indent=0, sort_keys=True), encoding="utf-8")
    total = sum(v[2] for v in stats.values())
    for k, (code, ok, n) in sorted(stats.items(), key=lambda x: x[1][1] / max(1, x[1][2])):
        print(f"{k:22s} -> {code:4s} {ok:4d}/{n:4d}")
    print("TOTAL", len(out), "/", total)
    if "--left" in sys.argv:
        print("\n".join(left))


if __name__ == "__main__":
    main()
