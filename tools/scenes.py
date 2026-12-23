"""Compiles tools/scenes/*.scene to data/tcgshop/scenes/<owner>.json and assets/tcgscenes/lang. Usage: scenes.py [owner...]"""
import json, re, sys, pathlib
sys.stdout.reconfigure(encoding="utf-8")
ROOT = pathlib.Path(__file__).resolve().parent
RES = ROOT.parent / "common/src/main/resources"
OUT, LANG = RES / "data/tcgshop/scenes", RES / "assets/tcgscenes/lang"
MOODS = {"neutral", "smile", "happy", "thinking", "serious", "flustered"}
ENGINE_FLAGS = {"two_vans"}  # set by the Java side (scene.SceneRunner)
FACTS = {"night", "morning", "rain", "thunder", "has_shop", "league", "champion", "nether", "the_end",
         "on_list", "known", "told", "told_oak", "with_giovanni"}  # 2.5.0: Don's list was heard / this partner had their first chapter / some partner explained Don / Oak did
NUMS = {"trust", "spar", "mischief", "tcg_badges", "away", "wins", "chapter"}
KINDS = {"catch_type": 2, "duel_wins": 1, "battle_wins": 1, "sell": 1, "open_packs": 1, "grade": 1}
MONS = {p["id"]: p["mons"] for p in json.loads((RES / "data/tcgshop/partners/partners.json").read_text(encoding="utf-8"))["partners"]}
SPECIAL = {"story", "wholesaler"}
BANNED = [r"\bmeans a lot\b", r"\bI needed (that|to hear)", r"\bthanks for listening\b", r"\bgood friend\b", "\u2014", "[\u201c\u201d\u2018\u2019]"]
VOSOTROS = r"\b(vosotros|vuestr[oa]s?|os habéis|tenéis|sois|estáis|podéis|queréis|habéis|ordenador|móvil|vale,)\b"

class Err(Exception): pass

# 2.6.1: a partner's line may take a shop for granted only behind [if has_shop], and it is a phone call: nobody sees anybody.
SHOP = re.compile(r"\b(your|you).{0,40}\b(shop|store|counter|shelf|shelves|till|register|customers?)\b|\b(tu|tus)\b.{0,30}\b(tienda|mostrador|estantes?|caja|clientes?)\b", re.I)
VIDEO = re.compile(r"\b(camera|webcam|on (the )?screen|video ?call|behind you|your face|that face|can you see (it|me|this)|look at this|look here)\b|\b(cámara|en pantalla|videollamada|detrás de ti|atrás de ti|esa cara|tu cara|me ves|¿ves)\b", re.I)
WHEN = {"don": "on_list", "m_turn": "set:told & chapter>=3 & !champion"}
FX = ["trust+1", "mischief+1", "spar+1", "trust+1"]

def longform(lines, special):
    """Short scenes: lines, then replies "- say || di => {mood} answer || respuesta", then more lines. Turns them into nodes."""
    out, i = [], 0
    while i < len(lines):
        n, s = lines[i]
        if special or not s.startswith("==="): out.append((n, s)); i += 1; continue
        j = i + 1
        while j < len(lines) and not lines[j][1].startswith("==="): j += 1
        body = lines[i + 1:j]; sid = s[3:].partition("|")[0].strip()
        out.append((n, s))
        if sid in ("quiz", "favours", "banter", "daily", "checkin") or any(re.fullmatch(r"\[[a-z0-9_]+\]", x) for _, x in body): out += body; i = j; continue
        if sid in WHEN and not any(x.startswith("when:") for _, x in body): out.append((n, "when: " + WHEN[sid]))
        out += [b for b in body if b[1].startswith("when:")]; body = [b for b in body if not b[1].startswith("when:")]
        out.append((n, "[start]")); k = 0; g = 0
        while k < len(body):
            if not body[k][1].startswith("- "): out.append(body[k]); k += 1; continue
            m = k
            while m < len(body) and body[m][1].startswith("- "): m += 1
            more = m < len(body); g += 1; nodes = []
            for c, (cn, cs) in enumerate(body[k:m]):
                say, _, answer = cs.partition("=>")
                fx = FX[c] + (", set:told" if sid == "don" and g == 1 else "")
                nodes += [(cn, f"[r{g}{'abcd'[c]}]"), (cn, answer.strip()), (cn, f"-> {'g%d' % g if more else 'end'}")]
                out.append((cn, f"{say.strip()} -> r{g}{'abcd'[c]} ({fx})"))
            out += nodes
            if more: out.append((body[m][0], f"[g{g}]"))
            k = m
        if not body or not body[-1][1].startswith("- "): out.append((n, "-> end"))
        i = j
    return out

def compile_file(path):
    owner, errs, warns = path.stem, [], []
    en, es = {}, {}
    data = {"owner": owner, "scenes": [], "quiz": [], "favours": [], "banter": {}}
    def err(n, m): errs.append(f"{path.name}:{n}: {m}")
    def pair(n, s, key, limit):
        parts = s.split("||")
        if len(parts) != 2: err(n, f"needs exactly one ||: {s[:60]}"); return key
        a, b = parts[0].strip(), parts[1].strip()
        for t, l in ((a, "en"), (b, "es")):
            if not t: err(n, f"empty {l} text")
            if len(t) > limit: err(n, f"{l} {len(t)} chars, limit {limit}: {t[:50]}")
        for p in BANNED:
            if re.search(p, a, re.I): warns.append(f"{path.name}:{n}: avoid /{p}/")
        if re.search(VOSOTROS, b, re.I): err(n, f"not Latin American Spanish: {b[:60]}")
        if ("{player}" in a) != ("{player}" in b): err(n, "{player} only in one language")
        f = lambda t: t.replace("%", "%%").replace("{player}", "%1$s")
        en[key], es[key] = f(a), f(b)
        return key
    def cond(n, s):
        out = []
        for c in [x.strip() for x in s.split("&") if x.strip()]:
            b = c.lstrip("!").strip()
            if not (re.fullmatch(r"set:[a-z0-9_.]+", b) or b in FACTS or (re.fullmatch(r"([a-z_]+)>=(-?\d+)", b) and b.split(">=")[0] in NUMS)):
                err(n, f"unknown condition '{c}'")
            out.append(("!" if c.startswith("!") else "") + b)
        return out
    def fx(n, s):
        out = []
        for c in [x.strip() for x in s.split(",") if x.strip()]:
            if not re.fullmatch(r"(trust|spar|mischief)[+-][1-3]|(un)?set:[a-z0-9_.]+", c): err(n, f"unknown effect '{c}'")
            if owner not in SPECIAL and c.startswith(("set:story.", "unset:story.")): err(n, "partners cannot change story flags")
            out.append(c)
        return out
    sec = None; node = None; scene = None; fav = None; q = None
    src = [(n, x.strip()) for n, x in enumerate(path.read_text(encoding="utf-8").splitlines(), 1) if x.strip() and not x.strip().startswith("#")]
    if owner not in SPECIAL:
        for n, x in src:
            if VIDEO.search(x): err(n, f"it is a phone call, nobody sees anybody: {x[:90]}")
            if SHOP.search(x) and "has_shop" not in x and "[shop" not in x: err(n, f"takes a shop for granted: {x[:90]}")
    talk = {"daily": [], "checkin": []}
    for n, s in longform(src, owner in SPECIAL):
        if s.startswith("==="):
            h = s[3:].strip(); sid, _, title = h.partition("|"); sid = sid.strip(); node = None
            if sid in ("quiz", "favours", "banter", "daily", "checkin"): sec = sid; continue
            sec = "scene"
            if not re.fullmatch(r"[a-z0-9_]+", sid): err(n, f"bad scene id '{sid}'")
            if any(x["id"] == sid for x in data["scenes"]): err(n, f"scene '{sid}' twice")
            scene = {"id": sid, "title": pair(n, title, f"tcgscenes.{owner}.{sid}.title", 34), "when": [], "nodes": {}, "_n": n}
            data["scenes"].append(scene); continue
        if sec == "scene":
            base = f"tcgscenes.{owner}.{scene['id']}"
            if s.startswith("when:"): scene["when"] = cond(n, s[5:]); continue
            m = re.fullmatch(r"\[([a-z0-9_]+)\]", s)
            if m:
                node = m[1]
                if node in scene["nodes"]: err(n, f"node '{node}' twice")
                scene["nodes"][node] = {"lines": [], "choices": [], "texts": [], "next": None, "_n": n}; continue
            if node is None: err(n, "text outside a node"); continue
            nd = scene["nodes"][node]
            if s.startswith("->"): nd["next"] = s[2:].strip(); continue
            if s.startswith("text:"):
                nd["texts"].append(pair(n, s[5:], f"{base}.{node}.t{len(nd['texts'])+1}", 240)); continue
            if s.startswith("- "):
                b = s[2:].strip(); c = {}
                m = re.match(r"\[if ([^\]]+)\]\s*", b)
                if m: c["if"] = cond(n, m[1]); b = b[m.end():]
                txt, arrow, to = b.rpartition("->")
                if not arrow: err(n, "a choice needs -> node"); continue
                m = re.fullmatch(r"\s*([a-z0-9_]+)\s*(?:\((.*)\))?\s*", to)
                if not m: err(n, f"bad target '{to}'"); continue
                c["to"] = m[1]
                if m[2]: c["fx"] = fx(n, m[2])
                c["k"] = pair(n, txt, f"{base}.{node}.c{len(nd['choices'])+1}", 90)
                nd["choices"].append(c); continue
            l = {}
            m = re.match(r"\[if ([^\]]+)\]\s*", s)
            if m: l["if"] = cond(n, m[1]); s = s[m.end():]
            m = re.match(r"\{show:([a-z0-9_-]+)\}\s*", s)
            if m:
                if m[1] not in MONS.get(owner, []): err(n, f"{m[1]} is not in mons of {owner}: {MONS.get(owner)}")
                l["show"] = m[1]; s = s[m.end():]
            m = re.match(r"\{([a-z]+)\}\s*", s)
            if m and m[1] != "player":
                if m[1] not in MOODS: err(n, f"unknown mood {m[1]}")
                l["mood"] = m[1]; s = s[m.end():]
            l["k"] = pair(n, s, f"{base}.{node}.l{len(nd['lines'])+1}", 145)
            nd["lines"].append(l); continue
        if sec in talk: # the everyday calls: "[night] line / line || línea / línea"
            m = re.match(r"\[([a-z0-9_ ]+)\]\s*", s); tags = m[1].split() if m else []
            if m: s = s[m.end():]
            a, _, b = s.partition("||"); a, b = [x.strip() for x in a.split(" / ")], [x.strip() for x in b.split(" / ")]
            if len(a) != len(b): err(n, f"{len(a)} lines in English, {len(b)} in Spanish"); continue
            for x in a + b:
                if not x or len(x) > 145: err(n, f"{len(x)} chars, limit 145: {x[:50]}")
            if re.search(VOSOTROS, " ".join(b), re.I): err(n, "not Latin American Spanish")
            talk[sec].append((tags, a, b)); continue
        if sec == "quiz" and s[0] == "=":
            i = len(data["quiz"]); it = [x.strip() for x in s[1:].split(";")]
            if len(it) != 4 or not q: err(n, "quiz: = needs four answers"); continue
            it = [x if "||" in x else f"{x} || {x}" for x in it]
            q["a"] = pair(n, it[0], f"tcgscenes.{owner}.quiz.{i}.a", 40); q["w"] = [pair(n, x, f"tcgscenes.{owner}.quiz.{i}.w{c}", 40) for c, x in enumerate(it[1:], 1)]; continue
        if sec == "quiz":
            i = len(data["quiz"])
            if s[0] == "?": q = {"q": pair(n, s[1:], f"tcgscenes.{owner}.quiz.{i+1}.q", 110), "a": None, "w": [], "_n": n}; data["quiz"].append(q)
            elif s[0] == "+" and q: q["a"] = pair(n, s[1:], f"tcgscenes.{owner}.quiz.{i}.a", 40)
            elif s[0] == "-" and q: q["w"].append(pair(n, s[1:], f"tcgscenes.{owner}.quiz.{i}.w{len(q['w'])+1}", 40))
            else: err(n, "quiz: expected ? + or -")
        elif sec == "favours":
            i = len(data["favours"])
            if s[0] == "@":
                p = s[1:].split()
                if not p or p[0] not in KINDS or len(p) != KINDS[p[0]] + 1 or not p[-1].isdigit(): err(n, f"bad favour '{s}'"); continue
                fav = {"kind": p[0], "arg": p[1] if len(p) == 3 else "", "n": int(p[-1]), "_n": n}; data["favours"].append(fav)
            elif fav and s.startswith(("ask:", "done:")):
                k, _, t = s.partition(":"); fav[k] = pair(n, t, f"tcgscenes.{owner}.fav.{i}.{k}", 145)
            else: err(n, "favours: expected @, ask: or done:")
        elif sec == "banter":
            k, _, t = s.partition(":")
            if k not in ("win", "lose", "start"): err(n, "banter: win, lose or start"); continue
            L = data["banter"].setdefault(k, []); L.append(pair(n, t, f"tcgscenes.{owner}.banter.{k}.{len(L)+1}", 110))
        else: err(n, "text before the first section")
    # graph checks
    flags_set, flags_read = set(), set()
    for sc in data["scenes"]:
        ns, at = sc["nodes"], sc["_n"]
        for c in sc["when"]:
            if "set:" in c: flags_read.add(c.split("set:")[1])
        if "start" not in ns: err(at, f"{sc['id']}: no [start]"); continue
        seen, stack = set(), ["start"]
        def visit(x, trail):
            if x == "end": return
            if x not in ns: err(at, f"{sc['id']}: node '{x}' does not exist"); return
            if x in trail: err(ns[x]["_n"], f"{sc['id']}: loop at '{x}'"); return
            first = x not in seen; seen.add(x)
            if not first: return
            for t in ([c["to"] for c in ns[x]["choices"]] or [ns[x]["next"] or ""]): visit(t, trail | {x})
        visit("start", frozenset())
        for k, nd in ns.items():
            if k not in seen: err(nd["_n"], f"{sc['id']}: '{k}' cannot be reached")
            if nd["choices"] and nd["next"]: err(nd["_n"], f"{sc['id']}.{k}: both choices and ->")
            if not nd["choices"] and not nd["next"]: err(nd["_n"], f"{sc['id']}.{k}: no way on (-> end?)")
            if nd["choices"] and not 2 <= len(nd["choices"]) <= 4: err(nd["_n"], f"{sc['id']}.{k}: {len(nd['choices'])} choices (2-4)")
            if nd["choices"] and all("if" in c for c in nd["choices"]): err(nd["_n"], f"{sc['id']}.{k}: one choice must always be there")
            if not nd["lines"]: err(nd["_n"], f"{sc['id']}.{k}: no line")
            elif all("if" in l for l in nd["lines"]) and not any(len(l["if"]) == 1 and any(m["if"] == ["!" + l["if"][0]] for m in nd["lines"]) for l in nd["lines"]): err(nd["_n"], f"{sc['id']}.{k}: one line must always be shown")
            for x in nd["lines"] + nd["choices"]:
                for c in x.get("if", []):
                    if "set:" in c: flags_read.add(c.split("set:")[1])
                for c in x.get("fx", []):
                    if c.startswith("set:"): flags_set.add(c[4:])
    for f in sorted(flags_read - flags_set - ENGINE_FLAGS):
        if not f.startswith("story."): err(0, f"flag '{f}' is read but never set")
    for f in sorted(flags_set - flags_read):
        if owner not in SPECIAL: warns.append(f"{path.name}: flag '{f}' is set but never read")
    if owner not in SPECIAL:
        ids = [x["id"] for x in data["scenes"]]
        for i in ["arc1", "arc2", "arc3", "arc4", "arc5", "don", "m_turn"]:
            if i not in ids: err(0, f"missing scene {i}")
        for sc in data["scenes"]:
            L = sum(len(x["lines"]) for x in sc["nodes"].values()); mo = sc["id"].startswith("m_") or sc["id"] == "don"
            if not mo and L < 5: err(sc["_n"], f"{sc['id']}: only {L} lines")
            if mo and L < 4: err(sc["_n"], f"{sc['id']}: only {L} lines")
            if not mo and sc["id"] not in ("arc1", "arc2", "arc3", "arc4", "arc5"): err(sc["_n"], f"unknown scene id {sc['id']}")
        if sum(i.startswith("m_") for i in ids) < 4: err(0, "needs 3 moments and m_turn")
        if len(data["quiz"]) < 6: err(0, f"{len(data['quiz'])} quiz questions, needs 6")
        if sum(not g for g, _, _ in talk["daily"]) < 4 or not any(not g for g, _, _ in talk["checkin"]): err(0, "needs 4 daily talks and a checkin without tags")
        if len(data["favours"]) != 5: err(0, f"{len(data['favours'])} favours, needs 5")
        for k in ("win", "lose", "start"):
            if len(data["banter"].get(k, [])) != 3: err(0, f"banter {k}: needs 3")
    for x in data["quiz"]:
        if not x["a"] or len(x["w"]) != 3: err(x["_n"], "a question needs one + and three -")
    for f in data["favours"]:
        if "ask" not in f or "done" not in f: err(f["_n"], "a favour needs ask: and done:")
    def clean(o):
        if isinstance(o, dict): return {k: clean(v) for k, v in o.items() if k != "_n" and v is not None}
        return [clean(v) for v in o] if isinstance(o, list) else o
    return clean(data), en, es, errs, warns, talk

def main():
    want = sys.argv[1:]
    files = sorted((ROOT / "scenes").glob("*.scene"))
    EN, ES, bad, results = {}, {}, 0, []; TE, TS = {}, {}
    for f in files:
        if want and f.stem not in want: continue
        d, en, es, errs, warns, talk = compile_file(f)
        for topic, vs in talk.items():
            for v, (tags, a, b) in enumerate(vs, 1):
                if tags and v == 1: print(f"ERROR: {f.name}: the first {topic} needs no tag"); bad += 1
                suf = "".join("@" + x for x in tags) + (f"~{v}" if v > 1 else "")
                for i, (x, y) in enumerate(zip(a, b), 1):
                    k = f"tcgshop.pline.{f.stem}.{topic}{suf}.{i}"; TE[k], TS[k] = [z.replace("{player}", "%1$s") for z in (x, y)]
        for w in warns: print("warning:", w)
        for e in errs: print("ERROR:", e)
        bad += len(errs)
        lines = sum(len(n["lines"]) for s in d["scenes"] for n in s["nodes"].values())
        print(f"{f.stem}: {len(d['scenes'])} scenes, {lines} lines, {len(d['quiz'])} questions, {len(errs)} errors")
        EN.update(en); ES.update(es); results.append(d)
    if bad: sys.exit(1)
    if want: return
    OUT.mkdir(parents=True, exist_ok=True); LANG.mkdir(parents=True, exist_ok=True)
    for p in OUT.glob("*.json"): p.unlink()
    for d in results: (OUT / f"{d['owner']}.json").write_text(json.dumps(d, separators=(",", ":")), encoding="utf-8", newline="\n")
    (OUT / "index.json").write_text(json.dumps([d["owner"] for d in results]), encoding="utf-8", newline="\n")
    for n, d in (("en_us", EN), ("es_es", ES)):
        (LANG / f"{n}.json").write_text(json.dumps(d, ensure_ascii=False, indent=1) + "\n", encoding="utf-8", newline="\n")
    main = RES / "assets/tcgshop/lang"
    old = [k for k in json.loads((main / "en_us.json").read_text(encoding="utf-8")) if re.match(r"tcgshop\.pline\.[a-z]+\.(daily|checkin)[~@.]", k) and k not in TE]
    (ROOT / "lang_fragments/zz_talks_261.json").write_text(json.dumps({"en": TE, "es": TS, "remove": old}, ensure_ascii=False, indent=1) + "\n", encoding="utf-8", newline="\n")
    print(f"{len(results)} owners, {len(EN)} texts")
if __name__ == "__main__": main()
