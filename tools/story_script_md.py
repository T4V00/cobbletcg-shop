"""Turns tools/scenes/story.scene into story/5_SCRIPT.md for reading. Usage: python tools/story_script_md.py"""
import json, pathlib, re
R = pathlib.Path(__file__).resolve().parent.parent
WHO = {
    "prologue": "Unknown number (Don Cobbledome). First time the phone is opened",
    "prologue_legacy": "Unknown number (Don Cobbledome). The same call for players who already had a shop",
    "ch_1": "Prof. Oak, after chapter 1",
    "ch_2": "The neighbour, after chapter 2",
    "ch_3": "\"Professor Oak\" (it is Petrel), after chapter 3",
    "ch_4": "Emma, after chapter 4",
    "ch_5": "Emma, after chapter 5",
    "ch_6": "Prof. Oak, after chapter 6",
    "end_goal": "Prof. Oak, the very last call",
    "league_kanto": "Prof. Oak, Kanto champion",
    "league_johto": "Prof. Oak, Johto champion",
    "league_hoenn": "Prof. Oak, Hoenn champion",
    "league_sinnoh": "Prof. Oak, Sinnoh champion",
    "credentials": "Prof. Oak, fifteen card badges",
    "dragon": "Prof. Oak, after the Ender Dragon",
    "wither": "Prof. Oak, after the Wither",
    "don_call": "Don Cobbledome, after chapter 6",
    "finale": "His old partner, when the match opens",
    "champion": "Prof. Oak, after you win",
    "epilogue": "Emma, a little later",
    "wren_call": "His old partner, later still"
}
L = [json.loads((R / f"common/src/main/resources/assets/tcgshop/lang/{n}.json").read_text(encoding="utf-8")) for n in ("en_us", "es_es")]
out = ["# The Reserve: every call in the game", "", "English first, Spanish underneath in italics. **[names]** are branches; an arrow shows where an answer leads.",
       "*(if: ...)* lines depend on something you did earlier. Generated from `tools/scenes/story.scene`; do not edit here."]
def cond(c): return "*(" + c.replace("!set:", "if not: ").replace("set:", "if: ").replace("_", " ") + ")* "
for s in (R / "tools/scenes/story.scene").read_text(encoding="utf-8").splitlines():
    s = s.strip()
    if not s or s.startswith("#") or s.startswith("when:"): continue
    if s.startswith("==="):
        sid, t = [x.strip() for x in s[3:].split("|", 1)]; out.append(f"\n---\n\n## {t.replace('||', '/')}\n*{WHO[sid]}*"); continue
    if s.startswith("[") and s.endswith("]") and not s.startswith("[if "): out.append(f"\n**[{s[1:-1]}]**\n"); continue
    if s.startswith("->"): out.append(f"\n→ {s[2:].strip()}"); continue
    ch = s.startswith("- "); s = s[2:] if ch else s; pre = ""
    m = re.match(r"\[if (.+?)\]\s*", s)
    if m: pre = cond(m[1]); s = s[m.end():]
    s = re.sub(r"^\{\w+\}\s*", "", s)
    if ch:
        body, _, to = s.rpartition("->"); en, es = [x.strip() for x in body.split("||")]
        out.append(f"- {pre}**{en}** / *{es}* → {to.split('(')[0].strip()}")
    else:
        txt = s.startswith("text:"); en, es = [x.strip() for x in (s[5:] if txt else s).split("||")]
        out.append(f"\n{pre}{'**Text message:** ' if txt else ''}{en}<br>*{es}*\n")
def texts(title, prefix, name=lambda k: k):
    out.append(f"\n---\n\n## {title}\n")
    for k, v in L[0].items():
        if k.startswith(prefix) and v != L[1][k] and not k.endswith((".name", ".line")): out.append(f"- **{name(k[len(prefix):])}**: {v}<br>*{L[1][k]}*")
texts("What each companion answers when you ring them from the list", "tcgshop.story.list.", lambda k: L[0].get("tcgshop.partner." + k + ".name", k.capitalize()))
texts("Messages signed D.C.", "tcgshop.story.don.", lambda k: k.replace("don_", "").replace("_", " "))
texts("Messages from the unknown number (1 to 4 are him, 5 is his old partner)", "tcgshop.story.wren.wren_")
(R / "story/5_SCRIPT.md").write_text(re.sub(r"\n{3,}", "\n\n", "\n".join(out)) + "\n", encoding="utf-8", newline="\n")
