#!/usr/bin/env python3
"""
1.9.0 (Phase 5b) TCG Gyms assets, all original and procedurally generated here (no copyrighted art):

  * Item models + 16x16 textures: tcg_badge_<type> x15 (a rimmed medal with the type's emblem, each its own outline
    shape), tcg_badge_case (a small hinged case with badge studs), tcg_gym_map (a folded map with a medal mark).
  * Cosmetic textures (duel/Cosmetics extras added by GymLeaders.cosmetics()): sleeve tcg_gym_<type> x15 and the
    playmat champion_of_champions, drawn with the gen_cosmetics_18.py painters (the phone frame is drawn in code).
  * Advancements: tcg_gym_first (parent tcgshop:root), tcg_gym_<type> x15 and tcg_gym_all (parent tcg_gym_first),
    tcg_gym_champion (parent tcg_gym_all); all criteria minecraft:impossible (granted by CardAdvancements.grant).

The type table mirrors world/gym/GymLeaders.java (colours) — keep both in step.
Usage:  python -I -X utf8 tools/gen_gym_190_assets.py      (standard library only; idempotent, fixed seeds)
"""
import importlib.util
import json
import math
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
RES = PROJECT / "common" / "src" / "main" / "resources"
ASSETS = RES / "assets" / "tcgshop"
DATA = RES / "data" / "tcgshop"

_spec = importlib.util.spec_from_file_location("gen_cosmetics_18", Path(__file__).resolve().parent / "gen_cosmetics_18.py")
cos = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(cos)

# type, main colour, trim, emblem shape, badge outline, advancement icon (vanilla item)
TYPES = [
    ("dark", 0xFF2A1840, 0xFFB48CFF, "crescent", "circle", "minecraft:black_dye"),
    ("ice", 0xFF7FD3F0, 0xFFF4FBFF, "star4", "hex", "minecraft:packed_ice"),
    ("dragon", 0xFF4B3A9C, 0xFFF2C14E, "ribbon", "shield", "minecraft:dragon_breath"),
    ("psychic", 0xFFB04BC9, 0xFFFFE0FA, "spiral", "circle", "minecraft:amethyst_shard"),
    ("water", 0xFF2E86DE, 0xFFE6F6FF, "drop", "drop", "minecraft:water_bucket"),
    ("ghost", 0xFF3B2F5C, 0xFF9CF0C8, "hex", "shield", "minecraft:soul_lantern"),
    ("normal", 0xFFC9B79C, 0xFF5A4632, "star", "circle", "minecraft:hay_block"),
    ("steel", 0xFF8E99A8, 0xFF1F2A36, "gear", "hex", "minecraft:iron_ingot"),
    ("fairy", 0xFFF29BC9, 0xFFFFF4FA, "cup", "diamond", "minecraft:pink_tulip"),
    ("bug", 0xFF6BAF3A, 0xFFF2E86B, "leaf", "diamond", "minecraft:honeycomb"),
    ("flying", 0xFF8FC8F0, 0xFFFFFFFF, "chev1", "wing", "minecraft:feather"),
    ("fire", 0xFFE0402A, 0xFFFFD34D, "flame", "shield", "minecraft:blaze_powder"),
    ("poison", 0xFF7B3FA0, 0xFFB6F04B, "chev3", "drop", "minecraft:spider_eye"),
    ("electric", 0xFFF5C542, 0xFF2B2B33, "bolt", "wing", "minecraft:lightning_rod"),
    ("fighting", 0xFFB8622A, 0xFFFFE2C2, "fist", "hex", "minecraft:iron_chestplate"),
]


def _c(h):
    return cos._c(h)


def outline_in(kind, x, y):
    """Badge outline in [-1,1]^2 (y down)."""
    if kind == "circle":
        return math.hypot(x, y) <= 1.0
    if kind == "hex":
        ax, ay = abs(x), abs(y)
        return ay <= 0.92 and ax * 0.866 + ay * 0.5 <= 0.92
    if kind == "diamond":
        return abs(x) + abs(y) * 0.9 <= 1.02
    if kind == "shield":
        if y < 0.1:
            return abs(x) <= 0.92 and y >= -0.95
        return abs(x) <= 0.92 * (1 - (y - 0.1) / 0.95) and y <= 1.0
    if kind == "drop":
        if y > -0.1:
            return math.hypot(x, y - 0.25) <= 0.75
        return abs(x) <= 0.75 * (1 + (y + 0.1) / 0.95) and y >= -1.0
    if kind == "wing":  # a medal with two side flares
        return math.hypot(x, y) <= 0.78 or (abs(y + 0.15 * abs(x)) <= 0.32 * (1.05 - abs(x)) * 1.6 and abs(x) <= 1.0)
    return math.hypot(x, y) <= 1.0


def badge(t, main, trim, shape, outline):
    img = cos.Img(16, 16)
    gold, dark = (242, 193, 78), cos.shade(main, 0.45)
    ss = 4
    for py in range(16):
        for px in range(16):
            cov = rim = 0
            for sy in range(ss):
                for sx in range(ss):
                    x = ((px + (sx + 0.5) / ss) - 8) / 7.4
                    y = ((py + (sy + 0.5) / ss) - 8) / 7.4
                    if outline_in(outline, x, y):
                        cov += 1
                        if not outline_in(outline, x * 1.22, y * 1.22):
                            rim += 1
            n = ss * ss
            if cov:
                body = cos.mix(main, (255, 255, 255), 0.18 * (1 - py / 15))  # soft top light
                img.put(px, py, dark if rim else body, cov / n)
                if rim:
                    img.put(px, py, cos.mix(gold, trim, 0.25), rim / n * 0.9)
    cos.emblem(img, shape, 8, 8, 4.2, trim, cos.shade(main, 0.35), 3)
    img.put(5, 4, (255, 255, 255), 0.55)  # glint
    img.put(6, 3, (255, 255, 255), 0.35)
    return img


def badge_case():
    img = cos.Img(16, 16)
    body, lid, edge = (120, 40, 40), (150, 52, 52), (60, 20, 22)
    gold = (242, 193, 78)
    for y in range(3, 14):
        for x in range(1, 15):
            c = lid if y < 7 else body
            if x in (1, 14) or y in (3, 13):
                c = edge
            img.put(x, y, c)
    for x in range(2, 14):
        img.put(x, 7, gold, 0.9)  # hinge line
    img.put(7, 7, (255, 240, 180))
    img.put(8, 7, (255, 240, 180))
    studs = [(3, 9), (6, 9), (9, 9), (12, 9), (3, 11), (6, 11), (9, 11), (12, 11)]
    cols = [_c(t[1]) for t in TYPES]
    for i, (x, y) in enumerate(studs):
        img.put(x, y, cols[i * 2 % len(cols)])
        img.put(x + 1, y, cos.shade(cols[i * 2 % len(cols)], 0.7))
    for x in range(3, 13):
        img.put(x, 4, (255, 255, 255), 0.18)
    return img


def gym_map():
    img = cos.Img(16, 16)
    paper, fold, ink = (226, 210, 168), (196, 178, 132), (92, 70, 48)
    for y in range(2, 14):
        for x in range(1, 15):
            c = fold if x in (5, 10) else paper
            if x in (1, 14) or y in (2, 13):
                c = cos.shade(paper, 0.7)
            img.put(x, y, c)
    for (x, y) in [(3, 11), (4, 10), (5, 10), (6, 9), (7, 9), (8, 8), (9, 7)]:  # dotted route
        img.put(x, y, ink, 0.8)
    for y in range(4, 9):  # medal mark
        for x in range(9, 14):
            d = math.hypot(x - 11, y - 6)
            if d <= 2.2:
                img.put(x, y, (242, 193, 78) if d <= 1.4 else (176, 40, 40))
    img.put(11, 6, (255, 250, 220))
    return img


def model(name):
    p = ASSETS / "models" / "item" / (name + ".json")
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps({"parent": "minecraft:item/generated", "textures": {"layer0": "tcgshop:item/" + name}}, indent=1) + "\n",
                 encoding="utf-8", newline="\n")


def advancement(path, icon, parent, frame="task", hidden=False, icon_components=None):
    ic = {"id": icon}
    if icon_components:
        ic["components"] = icon_components
    a = {
        "display": {
            "icon": ic,
            "title": {"translate": "advancement.tcgshop." + path + ".title"},
            "description": {"translate": "advancement.tcgshop." + path + ".desc"},
            "frame": frame, "show_toast": True, "announce_to_chat": True, "hidden": hidden,
        },
        "criteria": {"done": {"trigger": "minecraft:impossible"}},
        "parent": parent,
    }
    p = DATA / "advancement" / (path + ".json")
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(a, indent=1) + "\n", encoding="utf-8", newline="\n")


def main():
    tex = ASSETS / "textures" / "item"
    n = 0
    for t, m, tr, shape, outline, icon in TYPES:
        name = "tcg_badge_" + t
        cos.write_png(tex / (name + ".png"), badge(t, _c(m), _c(tr), shape, outline))
        model(name)
        cos.SLEEVE_EMBLEM["tcg_gym_" + t] = shape
        cos.write_png(ASSETS / "textures" / "gui" / "cosmetics" / "sleeve" / ("tcg_gym_" + t + ".png"), cos.sleeve("tcg_gym_" + t, _c(m), _c(tr)))
        advancement("tcg_gym_" + t, "tcgshop:" + name, "tcgshop:tcg_gym_first", "goal")
        n += 3
    cos.write_png(tex / "tcg_badge_case.png", badge_case())
    model("tcg_badge_case")
    cos.write_png(tex / "tcg_gym_map.png", gym_map())
    model("tcg_gym_map")
    cos.PLAYMAT_PATTERN["champion_of_champions"] = "diamonds"
    cos.write_png(ASSETS / "textures" / "gui" / "cosmetics" / "playmat" / "champion_of_champions.png",
                  cos.playmat("champion_of_champions", _c(0xFF1B1030), _c(0xFFF2C14E)))
    advancement("tcg_gym_first", "tcgshop:tcg_badge_case", "tcgshop:root")
    advancement("tcg_gym_all", "tcgshop:tcg_badge_case", "tcgshop:tcg_gym_first", "challenge")
    advancement("tcg_gym_champion", "minecraft:nether_star", "tcgshop:tcg_gym_all", "challenge")
    print("wrote", n + 7, "gym assets (15 badges, case, map, 15 sleeves, 1 playmat, 18 advancements)")


if __name__ == "__main__":
    main()
