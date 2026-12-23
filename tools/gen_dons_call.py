"""Puts the user's own script of Don's first call (story/6_DONS_CALL.txt) into tools/scenes/story.scene, word for word.
Long lines become consecutive bubbles, cut between sentences at the same place in both languages. Then run scenes.py."""
import pathlib, re, sys
sys.stdout.reconfigure(encoding="utf-8")
R = pathlib.Path(__file__).resolve().parent.parent
LIMIT = 145
def load():
    t = (R / "story/6_DONS_CALL.txt").read_text(encoding="utf-8").replace("\u2019", "'").replace("\u2026", "...").replace("\xa0", " ")
    t = re.sub(r"\s+", " ", t).replace("estafalos", "estáfalos")
    out = []
    for part in t.split("PART 2: SHORT VERSION"):
        d = {}
        stop = r"(?= \d+[A-D]?\. (?:Don|EN:|Wrong|Play|Ask|Silence)| PLAYER| PATH [A-D]| SHORT (?:PATH|ENDING)| IF PLAYER| Continue to| COMMON ENDING|$| *$)"
        for m in re.finditer(r"(\d+[A-D]?)\. (?:Don |Wrong number |Play along |Ask questions |Silence )?(?:\(text message\) )?EN: (.*?) ES: (.*?)" + stop, part):
            assert m[1] not in d, m[1]
            d[m[1]] = (m[2].strip(), m[3].strip())
        out.append(d)
    return out
# one sentence longer than a bubble: it also breaks here
CUTS = ["and wait for their", "y esperamos a que", "until someone is", "hasta que alguien"]
def sentences(s):
    for c in CUTS: s = s.replace(" " + c, "\n" + c)
    return re.split(r"(?<=[.?!])\s+|\n", s)
def bubbles(pair):
    a, b = pair
    if max(len(a), len(b)) <= LIMIT: return [pair]
    A, B = sentences(a), sentences(b)
    if len(A) != len(B): sys.exit(f"cut by hand: {len(A)}/{len(B)} {a}")
    best = None
    def go(i, acc):
        nonlocal best
        if i == len(A):
            k = (len(acc), max(len(x) for p in acc for x in p))
            if best is None or k < best[0]: best = (k, acc)
            return
        for j in range(i + 1, len(A) + 1):
            p = (" ".join(A[i:j]), " ".join(B[i:j]))
            if max(map(len, p)) <= LIMIT: go(j, acc + [p])
    go(0, [])
    if best is None: sys.exit("too long: " + a)
    return best[1]
N, S, T, X = "neutral", "smile", "thinking", "serious"
FULL = [("start", [("1",N),("2",S),("3",T),("4",S),("5",N),("6",N),("7",N),("8",S),("9",N),("10",X),("11",X),("12",N),("13",N)],
          [("14A","wrong","d_wrong"),("14B","played","d_played"),("14C","asked","d_asked"),("14D","silent","d_silent")]),
        ("wrong", [("15A",X),("16A",N),("17A",T)], [("18A","nobody",""),("19A","someone","")]),
        ("nobody", [("20A",X)], "warn"), ("someone", [("21A",S)], "warn"), ("warn", [("22A",X)], "common"),
        ("played", [("15B",N),("16B",T)], [("17B","sure",""),("18B","short","")]),
        ("sure", [("19B",S),("20B",X)], "fee"), ("short", [("21B",S),("22B",N)], "fee"),
        ("fee", [("23B",T)], [("24B","later",""),("25B","fair",""),("26B","number","")]),
        ("later", [("27B",T)], "enough"), ("fair", [("28B",S)], "enough"), ("number", [("29B",T)], "enough"),
        ("enough", [("30B",N)], "common"),
        ("asked", [("15C",N),("16C",X),("17C",X)], [("18C","why",""),("19C","blind",""),("20C","into","")]),
        ("why", [("21C",X)], "deal"), ("blind", [("22C",X)], "deal"), ("into", [("23C",N)], "deal"),
        ("deal", [("24C",X)], [("25C","think",""),("26C","person",""),("27C","have","")]),
        ("think", [("28C",N)], "common"), ("person", [("29C",T)], "common"), ("have", [("30C",X)], "common"),
        ("silent", [("15D",N),("16D",N),("17D",T),("18D",X)], "common"),
        ("common", [("19",T),("20",T),("21",N),("22",X)], [("23","seeing",""),("24","done","")]),
        ("seeing", [("25",X),("27","text")], "end"), ("done", [("26",X),("27","text")], "end")]
LEGACY = [("start", [("1",N),("2",S),("3",T),("4",N),("5",S),("6",X),("7",X),("8",N)],
            [("9A","wrong","d_wrong"),("9B","played","d_played"),("9C","asked","d_asked"),("9D","silent","d_silent")]),
          ("wrong", [("10A",N),("11A",T),("12A",X)], "ending"),
          # the short script has no answers to "what did we agree": the three of the full version stand here
          ("played", [("10B",N),("11B",X),("12B",T)], [("F24B","fee",""),("F25B","fee",""),("F26B","fee","")]),
          ("fee", [("13B",T)], "ending"),
          ("asked", [("10C",X),("11C",X),("12C",N)], "ending"), ("silent", [("10D",N),("11D",N)], "ending"),
          ("ending", [("12",T),("13",X),("14","text")], "end")]
def build(d, plan):
    out, used = [], set()
    for name, lines, nxt in plan:
        out.append(f"[{name}]")
        for i, mood in lines:
            used.add(i)
            if mood == "text": out.append("text: " + " || ".join(d[i]))
            else: out += [f"{{{mood}}} {a} || {b}" for a, b in bubbles(d[i])]
        if isinstance(nxt, str): out.append("-> " + nxt)
        else:
            for i, to, flag in nxt:
                used.add(i); a, b = d[i]
                if a.startswith("("): a, b = a.replace(".)", ")"), b.replace(".)", ")")
                out.append(f"- {a} || {b} -> {to}" + (f" (set:{flag})" if flag else ""))
        out.append("")
    left = {k for k in d if not k.startswith("F")} - used
    if left: sys.exit(f"unused lines: {sorted(left)}")
    return "\n".join(out)
def main():
    full, short = load()
    print(len(full), "+", len(short), "lines read")
    short.update({"F" + k: full[k] for k in ("24B", "25B", "26B")})
    p = R / "tools/scenes/story.scene"; s = p.read_text(encoding="utf-8")
    head = "# WRITTEN BY THE USER (2026-12-23), from story/6_DONS_CALL.txt with tools/gen_dons_call.py. Do not reword.\n"
    s = re.sub(r"=== prologue \|.*?(?==== ch_1 )", lambda _: "=== prologue | No Caller ID || Sin identificar\n" + head + build(full, FULL)
               + "\n=== prologue_legacy | No Caller ID || Sin identificar\n# Players who already have a shop: the user's short version.\n" + build(short, LEGACY) + "\n", s, flags=re.S)
    p.write_text(s, encoding="utf-8", newline="\n")
if __name__ == "__main__": main()
