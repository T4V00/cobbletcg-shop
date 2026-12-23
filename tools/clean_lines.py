"""2.6.1: one pass over the short lines (greetings, advice, reactions): shop talk gets the tag @shop, video-call talk goes.
Writes tools/lang_fragments/zzz_clean_261.json. Run on lang files that do not have it yet:
python -X utf8 tools/clean_lines.py <folder with en_us.json and es_es.json>, then tools/merge_lang.py."""
import json, re, collections, pathlib, sys
T = pathlib.Path(__file__).resolve().parent
B = pathlib.Path(sys.argv[1])
en, es = (json.loads((B / f).read_text(encoding="utf-8")) for f in ("en_us.json", "es_es.json"))
K = re.compile(r"(tcgshop\.(?:pline\.\w+?|call\.s|preact\.generic|hangout\.line|pgift\.generic)\.)(\w+)((?:@\w+)*)(?:~(\d+))?(?:\.(\d+))?$")
SHOP = re.compile(r"\b(shops?|shopkeepers?|store|shelf|shelves|counters?|customers?|regulars|registers?|cash box|stock(ed|ing)?|restock\w*|tills?|sales?|sell(s|ing)?|sold|opening hours|display case|your prices?|your sign|doors open|core|empire|franchise)\b", re.I)
VID = re.compile(r"cameras?\b|\b(on|the|my|your) screen\b|\blens\b|\bvideo\b|\bpixel|screenshot|picture keeps|hold it (up|still|to|closer|near|a)|hold still|bring it closer|tilt it|turn it toward|hand it to|your (face|side of the screen)|that face\b|see you (thinking|think)|I can see (your|you|the|see|it on)|I see (your|you|them|fire|the same)|(glow|fire|sky|shelves|lava|Nether|End|red|black and purple|thunder|slabs|counter) behind you|behind you\?|behind you isn't|behind you is|all dark|so dark on|grainy|blocky|show me\. closer|show me the (counter|window|shop)|look tired\.|You look tired,|picture is clear|your hands|let me zoom|no sky|dark\. Is that", re.I)
VES = re.compile(r"cámara|captura de pantalla|en pantalla|la pantalla|videollamada|tu cara|esa cara", re.I)
OK = re.compile(r"corner of (your|the) screen|on your screen[.,]|camera traps|cameras (or not|everywhere)|video ideas|ranking|esquina de la pantalla", re.I)
SAFE = {"react_sale", "first_shop", "visit_arrive", "visit_browse", "visit_buy", "netherite_shop", "hangout_shift", "react_fairmarket",
        "react_first_shop", "react_first_sale", "react_rivalry", "react_lategame", "react_act_1", "react_act_2", "react_act_3", "react_act_4", "react_cashier",
        "react_shoplifting", "react_sales_100", "react_sales_1000", "react_netherite_shop", "react_robbery", "react_guard"} \
    | {f"chapter_{i}_done" for i in range(1, 7)} | {f"react_buyout_{i}" for i in range(1, 7)}
SOFT = re.compile(r"react_(champion|god|act|end|don|buyout|shiny)|pick|chapter_6")
fam = collections.defaultdict(dict)
for k in en:
    m = K.match(k)
    if m: fam[m[1], m[2]].setdefault((m[3], int(m[4] or 1)), {})[m[5] or ""] = k
out_en, out_es, rem = {}, {}, set()
def key(p, t, tags, v, n):
    return p + t + tags + (f"~{v}" if v > 1 or tags else "") + (f".{n}" if n else "")
def put(p, t, tags, v, lines):
    num = p.startswith(("tcgshop.pline.", "tcgshop.call.s."))
    for i, (a, b) in enumerate(lines): k = key(p, t, tags, v, i + 1 if num else ""); out_en[k] = a; out_es[k] = b
def free(p, t): 
    used = {v for _, v in vs_new[p, t]}
    return next(v for v in range(2, 57) if v not in used)
manual = collections.defaultdict(list)
for l in (T / "clean_manual.txt").read_text(encoding="utf-8").splitlines():
    if l.strip() and l[0] != "#":
        k, a, b = l.replace(" || ", " | ").split(" | "); p, t = ("tcgshop." + k.strip()).rsplit(".", 1); manual[p + ".", t].append((a.strip(), b.strip()))
hand = collections.defaultdict(lambda: collections.defaultdict(list))
for l in (T / "clean_texts.txt").read_text(encoding="utf-8").splitlines():
    if l.strip() and l[0] != "#":
        w, t, a, b = l.replace(" || ", " | ").split(" | "); hand[w][t].append((a.strip(), b.strip()))
PROFS = {"oak"}
HOW_SHOP = [("A Paper Stall is enough to begin. You can craft one or buy it from the Wholesaler.", "Con un Puesto de Papel basta para empezar. Lo fabricas o se lo compras al Mayorista."),
            ("Place a shop block where you want it and the ground around it is yours.", "Pon un bloque de tienda donde quieras y el terreno de alrededor es tuyo."),
            ("The first shop block is cheap. You'll find it in the Market app, on your phone.", "El primer bloque de tienda es barato. Está en la app Mercado, en tu teléfono.")]
HOW_MONEY = [("Quick-sell your duplicates from the phone. It's fast, and you won't miss them.", "Vende rápido tus repetidas desde el teléfono. Es fácil y no las vas a extrañar."),
             ("Finish an objective or two. They pay, and you were going to do them anyway.", "Termina uno o dos objetivos. Pagan, y de todos modos los ibas a hacer."),
             ("Win a few battles and check the League's quests. Both of them pay.", "Gana unos combates y revisa las misiones de la Liga. Las dos cosas pagan.")]
ANY_SHOP = [("The next step on your list is about a shop.", "El siguiente paso de tu lista es sobre una tienda."), ("Check that goal's details. They tell you what you need.", "Revisa los detalles de esa meta. Ahí dice lo que hace falta.")]
vs_new = {}
stat = collections.Counter(); bad = []
def strip(p, t, x, ls):  # a variant leaves its old keys
    rem.update(ls.values())
def lines(ls): return [(en[ls[n]], es[ls[n]]) for n in sorted(ls)]
for (p, t), vs in fam.items():
    man = manual.pop((p, t), None)
    who = p.split(".")[2] if ".pline." in p else ("oak" if p.endswith("call.s.") else "")
    h = hand.get(who, {})
    new, moved = {}, []
    for (tags, v), ls in vs.items():
        x = lines(ls); a = " ".join(i[0] for i in x); b = " ".join(i[1] for i in x)
        vid = (VID.search(a) or VES.search(b)) and not OK.search(a) and not OK.search(b)
        if vid and SOFT.match(t) and not re.search(r"hold it|show me|camera|cámara", a + b, re.I): vid = False
        if t == "hangout_photo" and h: vid = True
        if man and not tags and v == 1: vid = True
        if vid: stat["dropped"] += 1; continue
        if (t not in SAFE and SHOP.search(a) or t in ("stuck_shop_tier",)) and "@shop" not in tags and "@no_shop" not in tags:
            stat["only with a shop"] += 1; moved.append((tags + "@shop", v, x)); continue
        new[tags, v] = x
    vs_new[p, t] = set(new)
    for tags, v, x in moved:
        if v == 1: v = next(i for i in range(2, 57) if i not in {j for _, j in vs} | {j for _, j in new})
        new[tags, v] = x
    vs_new[p, t] = set(new)
    def add(tags, x, v=None): 
        v = v or free(p, t); new[tags, v] = x; vs_new[p, t] = set(new); stat["written"] += 1
    i = sum(map(ord, who))
    if man: add("", man, 1)
    if t == "hangout_photo" and h: add("", [h["photo"][0]], 1); add("", [h["photo"][1]])
    if t == "hangout_shift" and h: new.pop(("", 1), None); add("", h["shift"], 1)
    if h and p.startswith(("tcgshop.pline.", "tcgshop.call.s.")):
        if t == "stuck_shop_tier": add("", ANY_SHOP + ([("And if you get stuck on it, ring me.", "Y si te atoras, llámame.")] if who == "oak" else []), 1); add("@no_shop", [h["shop"][0], HOW_SHOP[i % 3]]); add("@no_shop", [HOW_SHOP[(i + 1) % 3]])
        if t == "stuck_money":
            if ("", 1) in new: new["", free(p, t)] = new.pop(("", 1)); vs_new[p, t] = set(new)
            add("", [h["money"][0], HOW_MONEY[i % 3]] + ([HOW_MONEY[(i + 1) % 3]] if who == "oak" else []), 1)
    if ("", 1) not in new and ("", 1) in vs:  # line 1 must exist: the lowest untagged variant takes its place
        c = sorted(v for tg, v in new if not tg)
        if c: new["", 1] = new.pop(("", c[0]))
        elif not t.startswith("react_region_"): bad.append(p + t)
    if new != {k: lines(l) for k, l in vs.items()}:
        for ls in vs.values(): rem.update(ls.values())
        for (tags, v), x in new.items(): put(p, t, tags, v, x)
for (p, t), x in manual.items(): put(p, t, "", 1, x); print("new topic", p + t)
ui = json.loads((T / "clean_ui.json").read_text(encoding="utf-8"))
out_en.update(ui["en"]); out_es.update(ui["es"])
rem -= {k for k in out_en if k in rem and False}
(T / "lang_fragments/zzz_clean_261.json").write_text(json.dumps({"en": out_en, "es": out_es, "remove": sorted(rem)}, ensure_ascii=False, indent=1), encoding="utf-8")
print(dict(stat), len(out_en), "keys,", len(rem), "removed"); print("NO LINE 1:", len(bad), bad)
