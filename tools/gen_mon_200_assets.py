#!/usr/bin/env python3
"""
2.0.0 (Phase 6) Cobblemon interaction assets (agent COBBLEMON):

  * Advancements mon_caught_bonus, mon_helper, mon_lure (parent tcgshop:root, criterion minecraft:impossible,
    granted by CardAdvancements.grant from cobblemon/CaughtBonus, ShopHelpers and CardLures). Icons are vanilla items.
  * Checks that every advancement.tcgshop.mon_* title/desc key exists in en_us.json and es_es.json.

No textures: the mon_trader NPC reuses the "trader" skin set (NpcSkins); no Cobblemon or official art is bundled.
Usage:  python -I -X utf8 tools/gen_mon_200_assets.py      (standard library only; idempotent)
"""
import json
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
RES = PROJECT / "common" / "src" / "main" / "resources"
ADV = RES / "data" / "tcgshop" / "advancement"
LANG = RES / "assets" / "tcgshop" / "lang"

# id, icon, frame
ADVANCEMENTS = [
    ("mon_caught_bonus", "minecraft:emerald", "task"),
    ("mon_helper", "minecraft:lead", "task"),
    ("mon_lure", "minecraft:glow_berries", "goal"),
]


def advancement(aid, icon, frame):
    return {
        "display": {
            "icon": {"id": icon},
            "title": {"translate": f"advancement.tcgshop.{aid}.title"},
            "description": {"translate": f"advancement.tcgshop.{aid}.desc"},
            "frame": frame,
            "show_toast": True,
            "announce_to_chat": False,
            "hidden": False,
        },
        "criteria": {"done": {"trigger": "minecraft:impossible"}},
        "parent": "tcgshop:root",
    }


def main():
    ADV.mkdir(parents=True, exist_ok=True)
    for aid, icon, frame in ADVANCEMENTS:
        path = ADV / f"{aid}.json"
        text = json.dumps(advancement(aid, icon, frame), indent=2) + "\n"
        path.write_bytes(text.encode("utf-8"))
        print("wrote", path.relative_to(PROJECT))
    missing = []
    for lang in ("en_us.json", "es_es.json"):
        data = json.loads((LANG / lang).read_text(encoding="utf-8"))
        for aid, _, _ in ADVANCEMENTS:
            for suffix in ("title", "desc"):
                k = f"advancement.tcgshop.{aid}.{suffix}"
                if k not in data:
                    missing.append(f"{lang}: {k}")
    if missing:
        print("MISSING lang keys:")
        for m in missing:
            print("  ", m)
        raise SystemExit(1)
    print("lang OK")


if __name__ == "__main__":
    main()
