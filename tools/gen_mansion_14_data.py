#!/usr/bin/env python3
"""1.4.0 (M) - MasterBall Mansion overhaul: the one-time welcome loot tables of the estate's chests.

Writes common/src/main/resources/data/tcgshop/loot_table/chests/mansion_<kind>.json for the kinds used by
luxury/house/MansionDesign.java (bedroom, storage, office, collector, shed, kitchen). Modest everyday items only (no
CobbleDollars / money items); luxury/house/MansionLoot.java adds a chance at one sealed pack to each table in code
(the collector's room always has one). The builder rolls them only on the owner's first build.

Usage: python -I -X utf8 tools/gen_mansion_14_data.py  (idempotent: rewrites the same files)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = HERE.parent / "common/src/main/resources/data/tcgshop/loot_table/chests"


def item(name, weight=1, lo=1, hi=1):
    e = {"type": "minecraft:item", "name": name, "weight": weight}
    if hi > 1 or lo != 1:
        e["functions"] = [{"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": lo, "max": hi}}]
    return e


# kind: (min rolls, max rolls, entries)
TABLES = {
    "bedroom": (2, 3, [
        item("minecraft:cookie", 4, 2, 5), item("minecraft:bread", 3, 1, 3), item("minecraft:book", 3, 1, 2),
        item("minecraft:paper", 3, 2, 6), item("minecraft:candle", 2, 1, 3), item("minecraft:white_wool", 2, 1, 4),
        item("minecraft:sweet_berries", 2, 2, 6), item("minecraft:music_disc_cat", 1), item("minecraft:name_tag", 1),
    ]),
    "storage": (3, 5, [
        item("minecraft:coal", 4, 2, 8), item("minecraft:torch", 4, 4, 12), item("minecraft:iron_ingot", 3, 1, 4),
        item("minecraft:bread", 3, 2, 4), item("minecraft:string", 2, 2, 6), item("minecraft:ladder", 2, 2, 6),
        item("minecraft:lantern", 2, 1, 2), item("minecraft:oak_planks", 3, 4, 16), item("minecraft:bucket", 1),
    ]),
    "office": (2, 4, [
        item("minecraft:paper", 4, 3, 9), item("minecraft:book", 3, 1, 3), item("minecraft:writable_book", 2),
        item("minecraft:ink_sac", 2, 1, 3), item("minecraft:feather", 2, 1, 3), item("minecraft:map", 1),
        item("minecraft:clock", 1), item("minecraft:compass", 1), item("tcgshop:grade_pliers", 1),
    ]),
    "collector": (1, 2, [
        item("minecraft:gold_nugget", 4, 3, 9), item("minecraft:amethyst_shard", 3, 1, 4), item("minecraft:emerald", 2, 1, 2),
        item("minecraft:item_frame", 3, 1, 3), item("minecraft:glow_ink_sac", 2, 1, 3), item("minecraft:book", 2, 1, 2),
    ]),
    "shed": (2, 4, [
        item("minecraft:bone_meal", 4, 2, 6), item("minecraft:wheat_seeds", 3, 2, 8), item("minecraft:flower_pot", 2, 1, 3),
        item("minecraft:oak_sapling", 2, 1, 3), item("minecraft:cherry_sapling", 2, 1, 2), item("minecraft:shears", 1),
        item("minecraft:stone_hoe", 1), item("minecraft:string", 2, 1, 4), item("minecraft:torch", 2, 2, 6),
    ]),
    "kitchen": (3, 5, [
        item("minecraft:bread", 4, 1, 4), item("minecraft:apple", 4, 1, 4), item("minecraft:sugar", 3, 1, 4),
        item("minecraft:egg", 3, 1, 4), item("minecraft:cooked_beef", 2, 1, 3), item("minecraft:pumpkin_pie", 2, 1, 2),
        item("minecraft:cake", 1), item("minecraft:milk_bucket", 1), item("minecraft:honey_bottle", 1, 1, 2),
    ]),
}


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for kind, (lo, hi, entries) in TABLES.items():
        table = {
            "type": "minecraft:chest",
            "pools": [{"rolls": {"type": "minecraft:uniform", "min": lo, "max": hi}, "entries": entries}],
        }
        (OUT / f"mansion_{kind}.json").write_text(json.dumps(table, indent=2) + "\n", encoding="utf-8")
    print("gen_mansion_14_data:", len(TABLES), "loot tables in", OUT)


if __name__ == "__main__":
    main()
