#!/usr/bin/env python3
"""
1.9.0 (Phase 5, THEFT): data the village card shop theft needs.

  * advancement tcgshop:lcs_wanted ("Wanted!"; parent tcgshop:lcs_visit_1, minecraft:impossible criterion, granted by
    theft.TheftCase when a thief escapes, beats every guard or makes them all stand down; also on join while Wanted).

The guards reuse the existing "guard" NPC skins and vanilla items (dyed leather uniform, netherite sword, crossbow), so no
texture is generated. Lang keys are added by hand (tcgshop.theft.*, tcgshop.trainer_battle.*, entity.tcgshop.lcs_guard,
advancement.tcgshop.lcs_wanted.*); --check verifies that both lang files have every key the Java code uses.

Usage:  python -I -X utf8 tools/gen_theft_190_assets.py [--check]      (standard library only; idempotent)
"""
import json
import re
import sys
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
RES = PROJECT / "common" / "src" / "main" / "resources"
ADV = RES / "data" / "tcgshop" / "advancement"
LANG = RES / "assets" / "tcgshop" / "lang"
JAVA = PROJECT / "common" / "src" / "main" / "java" / "dev" / "tcgshop"

ADVANCEMENTS = {
    "lcs_wanted": {"icon": "minecraft:crossbow", "parent": "tcgshop:lcs_visit_1", "frame": "goal", "hidden": True},
}

# speech line categories and counts (theft.LcsGuards.LINES)
LINES = {"alarm": 4, "chase": 5, "wanted": 3, "stand_down": 3, "won": 3, "post": 3, "reinforce": 3}


def advancement(path, a):
    return {
        "display": {
            "icon": {"id": a["icon"]},
            "title": {"translate": f"advancement.tcgshop.{path}.title"},
            "description": {"translate": f"advancement.tcgshop.{path}.desc"},
            "frame": a["frame"],
            "show_toast": True,
            "announce_to_chat": False,
            "hidden": a["hidden"],
        },
        "criteria": {"done": {"trigger": "minecraft:impossible"}},
        "parent": a["parent"],
    }


def write_json(path, obj):
    text = json.dumps(obj, indent=2, ensure_ascii=False) + "\n"
    if path.exists() and path.read_text(encoding="utf-8") == text:
        return False
    path.write_text(text, encoding="utf-8", newline="\n")
    return True


def used_keys():
    keys = set()
    for f in [JAVA / "theft", JAVA / "compat" / "TrainerBattle.java", JAVA / "entity" / "CollectorTheft.java", JAVA / "entity" / "LcsGuardEntity.java"]:
        files = f.rglob("*.java") if f.is_dir() else [f]
        for jf in files:
            for k in re.findall(r'"((?:tcgshop\.theft|tcgshop\.trainer_battle)\.[a-z0-9_.]+)"', jf.read_text(encoding="utf-8")):
                if not k.endswith("."):
                    keys.add(k)
    keys.discard("tcgshop.theft.line")
    for cat, n in LINES.items():
        for i in range(n):
            keys.add(f"tcgshop.theft.line.{cat}.{i}")
    keys |= {"entity.tcgshop.lcs_guard", "advancement.tcgshop.lcs_wanted.title", "advancement.tcgshop.lcs_wanted.desc"}
    return keys


def check():
    need = used_keys()
    ok = True
    for lang in ("en_us", "es_es"):
        raw = (LANG / f"{lang}.json").read_bytes()
        data = json.loads(raw.decode("utf-8"))
        missing = sorted(k for k in need if k not in data)
        if missing:
            ok = False
            print(f"{lang}: missing {len(missing)}: {missing}")
        lf = raw.count(b"\n") - raw.count(b"\r\n")
        if lf:
            ok = False
            print(f"{lang}: {lf} bare LF line endings (the file is CRLF)")
    print("lang OK" if ok else "lang FAILED", f"({len(need)} keys)")
    return ok


def main():
    changed = 0
    for path, a in ADVANCEMENTS.items():
        if write_json(ADV / f"{path}.json", advancement(path, a)):
            changed += 1
    print(f"advancements: {len(ADVANCEMENTS)} ({changed} written)")
    if "--check" in sys.argv:
        sys.exit(0 if check() else 1)


if __name__ == "__main__":
    main()
