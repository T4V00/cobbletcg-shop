"""tools/story_texts/*.txt ("key | EN || ES", "@prefix" lines) -> tools/lang_fragments/zz_story_260.json. Then run merge_lang.py."""
import json, pathlib, re, sys
sys.stdout.reconfigure(encoding="utf-8")
R = pathlib.Path(__file__).resolve().parent
en, es, bad, pre = {}, {}, 0, ""
WHEN = re.compile(r"\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday|january|february|march|april|june|july|august|september|october|november|december|spring|summer|autumn|winter|years?|months?"
                  r"|lunes|martes|miércoles|jueves|viernes|sábado|domingo|enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|octubre|noviembre|diciembre|primavera|verano|otoño|invierno|mes|meses)\b", re.I)
for f in sorted((R / "story_texts").glob("*.txt")):
    for n, l in enumerate(f.read_text(encoding="utf-8").splitlines(), 1):
        l = l.strip()
        if not l or l.startswith("#"): continue
        if l.startswith("@"): pre = l[1:]; continue
        m = re.match(r"(\S+) \| (.+?) \|\| (.+)$", l)
        if not m: print(f"{f.name}:{n}: format"); bad += 1; continue
        k, a, b = pre + m[1], m[2].strip(), m[3].strip()
        if k in en: print(f"{f.name}:{n}: {k} twice"); bad += 1
        lim = 240 if not ".pline." in k and not ".preact." in k else 145
        for t in (a, b):
            if len(t) > lim: print(f"{f.name}:{n}: {len(t)} > {lim}: {t[:60]}"); bad += 1
            if WHEN.search(t) and ".act." not in k: print(f"{f.name}:{n}: date word {WHEN.search(t)[0]!r}: {t[:70]}")
        en[k], es[k] = a, b
if bad: sys.exit(1)
old = [f"tcgshop.story.wren.wren_{i}" for i in range(1, 6)] + ["tcgshop.contact.wren", "tcgshop.contact.wren.place", "tcgshop.contact.neighbour", "tcgshop.contact.neighbour.place"]
P = sorted({k.split(".")[2] for k in en if ".react_act_" in k and ".pline." in k})
old += [f"tcgshop.pline.{p}.react_act_{a}~2.1" for p in P for a in range(1, 5)]  # written for the older story
assert len(P) == 32, len(P)
(R / "lang_fragments/zz_story_260.json").write_text(json.dumps({"en": en, "es": es, "remove": old}, ensure_ascii=False, indent=1) + "\n", encoding="utf-8", newline="\n")
print(len(en), "texts")
