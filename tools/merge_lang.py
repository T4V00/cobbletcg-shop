"""Merges tools/lang_fragments/*.json ({"en":{},"es":{},"remove":[]}) into the main lang files (order kept)."""
import json, sys, pathlib
ROOT = pathlib.Path(__file__).resolve().parent
LANG = ROOT.parent / "common/src/main/resources/assets/tcgshop/lang"
def load(p): return json.loads(p.read_text(encoding="utf-8"))
en, es = load(LANG / "en_us.json"), load(LANG / "es_es.json")
bad = 0
for f in sorted((ROOT / "lang_fragments").glob("*.json")):
    d = load(f)
    e, s = d.get("en", {}), d.get("es", {})
    for k in set(e) ^ set(s):
        print(f"{f.name}: {k} is only in one language"); bad += 1
    for k in e.keys() & s.keys():
        if e[k].count("%") != s[k].count("%"): print(f"{f.name}: {k} has different arguments"); bad += 1
    for k in d.get("remove", []): en.pop(k, None); es.pop(k, None)
    en.update(e); es.update(s)
    print(f"{f.name}: {len(e)} keys, {len(d.get('remove', []))} removed")
if bad: sys.exit(1)
for n, d in (("en_us.json", en), ("es_es.json", es)):
    (LANG / n).write_text(json.dumps(d, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\r\n")
