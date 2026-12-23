#!/usr/bin/env python3
"""
1.9.0 (Phase 5) TCG Tower: data and assets, from one source of truth (standard library only, idempotent, fixed seeds).

Writes:
  data/tcgshop/tcgshop_tower/index.json + tcg_tower.json         the building (Design JSON v2, kind "tower", 17x56x17)
  data/tcgshop/worldgen/structure/tcg_tower.json                 structure (type tcgshop:tcg_tower)
  data/tcgshop/worldgen/structure_set/tcg_tower.json             random_spread 64/24, 10 chunks away from villages
  data/tcgshop/tags/worldgen/biome/has_structure/tcg_tower.json  plains, forest, savanna, taiga, meadow
  data/tcgshop/advancement/tower_floor_1|tower_conqueror|tower_prize.json  (granted by code, minecraft:impossible)
  assets/tcgshop/blockstates + models/block for tower_lift (floor 0..5), tower_gate, tower_prize (the 3D models/item/tower_map belongs to gen_models_22.py)
  assets/tcgshop/textures/block/tower_*.png, textures/item/tower_map.png     original pixel art drawn here
  assets/tcgshop/textures/gui/cosmetics/playmat/tower_conqueror.png         via tools/gen_cosmetics_18.py's playmat()

Design frame (ParkDesign convention, see research_2_0/phase5_contract.md): authored facing SOUTH, the door wall at z=0,
y=0 = foundation layer (solid except the anchor cell (12,0,12)), floor k's slab at y=8k and its walk level at 8k+1
(k = 0 lobby, 1..5 type floors, 6 vault). Markers: receptionist, master 1..5, lift 0..5 (= the tower_lift block in the
slab), arrive 1..6, prize, door. The vault's exit pad is a plain tower_lift[floor=5] block (no marker): it only goes down.
Floors are reached only by the lift: windows above the lobby are unbreakable tower_gate bars.

Usage:  python -X utf8 tools/gen_tower.py
"""
import json
import math
import struct
import sys
import zlib
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import design_kit as dk  # noqa: E402

PROJECT = Path(__file__).resolve().parent.parent
RES = PROJECT / "common" / "src" / "main" / "resources"
DATA = RES / "data" / "tcgshop"
ASSETS = RES / "assets" / "tcgshop"

W, H, D = 25, 80, 25
CX = CZ = 12
ANCHOR = (12, 0, 12)

# ====================================================================================== the building
# 2.7.0: "tcg_tower_2", an octagonal tower: ribs of deepslate over calcite, one glowing band per element, balconies,
# four buttress turrets, a lantern crown and a copper spire. The 1.9.0 box (tcg_tower.json) stays in the jar for towers
# that already stand in a world (their lifts read its markers) but is not in index.json, so it never generates again.

# k: (theme, inner wall, floor, carpet, light, column, band outside, glass outside)
LEVELS = [
    ("lobby", "smooth_quartz", "polished_diorite", None, "sea_lantern", "quartz_pillar[axis=y]", "gold_block", "glass"),
    ("fire", "red_nether_bricks", "polished_blackstone", "red_carpet", "shroomlight", "polished_basalt[axis=y]", "red_glazed_terracotta[facing=north]", "red_stained_glass"),
    ("water", "prismarine_bricks", "dark_prismarine", "light_blue_carpet", "sea_lantern", "prismarine", "light_blue_concrete", "light_blue_stained_glass"),
    ("grass", "mossy_stone_bricks", "oak_planks", "moss_carpet", "ochre_froglight[axis=y]", "oak_log[axis=y]", "lime_concrete", "lime_stained_glass"),
    ("lightning", "yellow_terracotta", "waxed_cut_copper", "yellow_carpet", "glowstone", "waxed_oxidized_cut_copper", "yellow_concrete", "yellow_stained_glass"),
    ("psychic", "purpur_block", "polished_deepslate", "purple_carpet", "pearlescent_froglight[axis=y]", "purpur_pillar[axis=y]", "magenta_concrete", "magenta_stained_glass"),
    ("vault", "deepslate_tiles", "chiseled_quartz_block", None, "sea_lantern", "gold_block", "gold_block", "white_stained_glass"),
]
LEVELS[1] = LEVELS[1][:6] + ("red_concrete", "red_stained_glass")
FOUNDATION = "minecraft:stone_bricks"
GATE = "tcgshop:tower_gate"
LIFT_POS = (17, 17)          # x, z of every lift pad
ARRIVE_POS = (17, 15)        # x, z where the lift drops you
MASTER_POS = (12, 17)
PRIZE_POS = (12, 14)


def lift(n):
    return f"tcgshop:tower_lift[floor={n}]"


def octa(x, z):
    """Distance in an octagonal metric from the centre (8 flat sides)."""
    a, b = abs(x - CX), abs(z - CZ)
    return max(a, b, (a + b) * 0.7072)


def build():
    b = dk.Build("tcg_tower_2", W, H, D)
    b.anchor = ANCHOR
    b.foundation = "stone_bricks"
    R = [10.6, 9.6, 9.6, 9.6, 9.6, 9.6, 8.6]   # outer radius per floor
    cells = [(x, z) for x in range(W) for z in range(D)]
    # the plinth: paving, two steps
    for x, z in cells:
        o = octa(x, z)
        b.put(x, 0, z, "polished_diorite" if o <= 9.6 and (x + z) % 2 else "polished_andesite" if o <= 11.2 else "stone_bricks" if o <= 12.05 else "grass_block")
    b.cells.pop(ANCHOR)
    for k, (theme, wall, floor, carpet, light, column, band, glass) in enumerate(LEVELS):
        y0, r = 8 * k, R[k]
        top = y0 + 8
        for x, z in cells:
            o = octa(x, z)
            a, c = abs(x - CX), abs(z - CZ)
            if k and o <= max(r, R[k - 1]) + .05:   # the slab, with the edge as a cornice
                b.put(x, y0, z, "minecraft:" + floor if o <= r - 1 else "polished_deepslate")
            if o > r + .05: continue
            outer, inner = o > r - 1, r - 2 < o <= r - 1
            if not (outer or inner): continue
            rib = outer and (a == c or abs(a - c) <= 1 and a + c > r * 1.25 or min(a, c) in (4,) and max(a, c) > r - 1)
            for y in range(y0 + 1, top):
                yy = y - y0
                mid = min(a, c) <= 2 or (abs(a - c) <= 2 and not rib)
                win = 2 <= yy <= 5 and mid and min(a, c) != 3
                if outer:
                    s = "polished_deepslate" if rib else "calcite"
                    if yy == 7: s = band
                    elif yy == 1 and not rib: s = "deepslate_bricks"
                    elif win and not rib: s = glass if min(a, c) != 0 or max(a, c) < r - 1 else glass
                    elif yy == 6 and mid and not rib: s = "chiseled_quartz_block"
                else:
                    s = wall
                    if win: s = "glass" if k == 0 else GATE
                b.put(x, y, z, s)
        # a glowing line under every band, on the ribs
        for x, z in cells:
            if octa(x, z) <= r - 2 + .05 and k: pass
        # inner columns and ceiling lights
        q = 6 if k < 6 else 5
        for (sx, sz) in ((-1, -1), (1, -1), (-1, 1)):
            for (dx, dz) in ((q, 3), (3, q)):
                x, z = CX + sx * dx, CZ + sz * dz
                if octa(x, z) < r - 2:
                    b.box(x, y0 + 1, z, x, top - 1, z, "minecraft:" + column)
        for (dx, dz) in ((-3, -3), (3, -3), (-3, 3), (3, 3), (0, 0)):
            if k < 6: b.put(CX + dx, top, CZ + dz, None)
        # carpet: an octagon ring and a centre medallion
        if carpet:
            for x, z in cells:
                o = octa(x, z)
                if 4.4 < o <= 5.3 or o <= 2.2: b.soft(x, y0 + 1, z, carpet)
    # ceilings carry the lights of the floor below, lift pads
    for k in range(1, 8):
        light = LEVELS[k - 1][4]
        for (dx, dz) in ((-3, -3), (3, -3), (-3, 3), (3, 3), (0, 0)):
            b.put(CX + dx, 8 * k, CZ + dz, light)
    for x, z in cells:   # the vault's ceiling = the crown's terrace
        o = octa(x, z)
        if o <= 10.05 and (x, 56, z) not in b.cells: b.put(x, 56, z, "polished_deepslate")
    for k in range(7):
        b.put(LIFT_POS[0], 8 * k, LIFT_POS[1], lift(min(k, 5)))
    # ---- balconies: a railed ledge round floors 2 and 4, and round the crown
    for (y, r) in ((16, 11.05), (32, 11.05), (56, 10.05)):
        for x, z in cells:
            o = octa(x, z)
            if 9.6 < o <= r and (x, y, z) not in b.cells: b.put(x, y, z, "polished_deepslate_slab[type=top]")
            if r - 1 < o <= r: b.put(x, y + 1, z, "polished_deepslate_wall")
            if 9.6 < o <= r - 1 and y < 50: b.soft(x, y - 1, z, "deepslate_tile_slab[type=top]")
    # ---- four buttress turrets on the diagonals
    for sx in (-1, 1):
        for sz in (-1, 1):
            tx, tz = CX + sx * 9, CZ + sz * 9
            for y in range(1, 42):
                for dx in (-1, 0, 1):
                    for dz in (-1, 0, 1):
                        if y > 30 and abs(dx) + abs(dz) == 2: continue
                        if y > 38 and (dx or dz): continue
                        cap = y in (8, 24, 30)
                        b.put(tx + dx, y, tz + dz, "gold_block" if cap and abs(dx) + abs(dz) == 1 else "polished_deepslate" if abs(dx) + abs(dz) == 2 or y > 38 else "deepslate_bricks")
            for y, rr in ((36, 1), (37, 1), (38, 1)):
                for dx in (-1, 0, 1):
                    for dz in (-1, 0, 1): b.put(tx + dx, y, tz + dz, "waxed_oxidized_copper" if y > 36 else "waxed_oxidized_cut_copper")
            b.put(tx, 42, tz, "lightning_rod[facing=up,powered=false,waterlogged=false]")
            for (dx, dz) in ((-sx, 0), (0, -sz)):   # flying bridges back to the wall
                for i in (2, 3):
                    x, z = tx + dx * i, tz + dz * i
                    for y in (29, 30): b.soft(x, y, z, "polished_deepslate")
            b.put(tx, 20, tz + 1 * sz, LEVELS[2][4]); b.put(tx + 1 * sx, 20, tz, LEVELS[2][4]); b.put(tx, 12, tz + sz, "sea_lantern"); b.put(tx + sx, 12, tz, "sea_lantern")
    # ---- crown: eight pillars, a lantern room of glass, a stepped copper roof and the spire
    for x, z in cells:
        o = octa(x, z)
        a, c = abs(x - CX), abs(z - CZ)
        for y in range(57, 63):
            if 6.6 < o <= 7.6 and (a == c or min(a, c) == 3): b.put(x, y, z, "quartz_pillar[axis=y]")
            if 3.7 < o <= 4.7: b.put(x, y, z, "yellow_stained_glass" if y < 62 and (a != c) else "gold_block")
            if o <= 1.2: b.put(x, y, z, "ochre_froglight[axis=y]")
        for (y, r0) in ((63, 8.6), (64, 8.0), (65, 7.0), (66, 6.0), (67, 5.0), (68, 4.2), (69, 3.4), (70, 2.7), (71, 2.0), (72, 1.5), (73, 1.0)):
            if o <= r0 + .05: b.put(x, y, z, "gold_block" if y == 63 and o > r0 - 1 else "waxed_oxidized_cut_copper" if y % 3 == 0 else "waxed_oxidized_copper")
    b.box(CX, 74, CZ, CX, 77, CZ, "gold_block"); b.put(CX, 78, CZ, "sea_lantern"); b.put(CX, 79, CZ, "end_rod[facing=up]")
    for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)): b.put(CX + dx, 76, CZ + dz, "gold_block")
    # ---- the four faces: a tall gold card frame with a star over the third and fifth floors
    for (fx, fz) in ((0, -1), (0, 1), (1, 0), (-1, 0)):
        for i in range(-2, 3):
            for y in range(34, 40):
                x, z = CX + fx * 10 + (i if fx == 0 else 0), CZ + fz * 10 + (i if fz == 0 else 0)
                edge = abs(i) == 2 or y in (34, 39)
                star = (i, y) in ((0, 37), (-1, 36), (0, 36), (1, 36), (0, 35))
                b.put(x, y, z, "gold_block" if edge else "ochre_froglight[axis=y]" if star else "blue_concrete")
    # ---- gate house: pillars, a pointed arch, steps, braziers
    dz0 = 2  # the outer wall of the lobby at x 12 is z = 2
    for x in (8, 9, 15, 16): b.box(x, 1, 0, x, 7, 1, "quartz_pillar[axis=y]")
    b.box(8, 8, 0, 16, 8, 1, "polished_deepslate"); b.box(9, 9, 0, 15, 9, 1, "polished_deepslate"); b.box(10, 10, 0, 14, 10, 1, "polished_deepslate"); b.box(11, 11, 0, 13, 11, 1, "gold_block"); b.put(12, 12, 0, "gold_block"); b.put(12, 9, 0, "ochre_froglight[axis=y]")
    for (x, f) in ((10, "west"), (14, "east")): b.stair(x, 7, 0, "polished_deepslate", f, "top"); b.stair(x, 7, 1, "polished_deepslate", f, "top")
    for x in range(10, 15):
        for y in range(1, 8):
            for z in (1, 2, 3):
                if z == 1: b.put(x, y, z, None) if y < 7 else None
        for y in range(1, 6): b.put(x, y, 2, "polished_deepslate" if x in (10, 14) or y > 3 else "calcite"); b.put(x, y, 3, "smooth_quartz")
    b.box(11, 4, 2, 13, 5, 2, "glass"); b.box(11, 4, 3, 13, 5, 3, "glass"); b.put(12, 6, 2, "gold_block")
    b.box(11, 1, 2, 13, 3, 3, "polished_deepslate"); b.box(12, 1, 3, 12, 2, 3, None); b.door(12, 2, "dark_oak", mark=False)
    for x in (6, 18): b.put(x, 1, 1, "polished_deepslate"); b.put(x, 2, 1, "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]")
    b.box(10, 0, 0, 14, 0, 3, "polished_deepslate"); b.box(11, 0, 0, 13, 0, 3, "gold_block" if False else "red_concrete")
    # ---- lobby
    for x in range(9, 16): b.put(x, 1, 15, "smooth_quartz"); b.put(x, 2, 15, "quartz_slab[type=bottom]")
    for (x, z) in ((9, 16), (15, 16)): b.put(x, 1, z, "smooth_quartz")
    for x in range(9, 16):
        b.box(x, 1, 19, x, 3, 19, "bookshelf")
    for z in range(4, 12):
        for x in (11, 12, 13): b.soft(x, 1, z, "red_carpet")
    b.put(ANCHOR[0], 1, ANCHOR[2], "red_carpet")
    for (x, f) in ((5, "west"), (19, "east")):
        for z in (11, 12, 13): b.stair(x, 1, z, "quartz", f)
    # ---- what makes every floor its own place
    def spots(y, r=6.2):  # free cells along the wall, away from the lift and the master
        out = []
        for x, z in cells:
            o = octa(x, z)
            if r < o <= 7.05 and z < 14 and (x, y, z) not in b.cells and abs(x - CX) > 2: out.append((x, z))
        return out
    for i, (x, z) in enumerate(spots(9)):
        b.put(x, 9, z, "magma_block" if i % 3 else "polished_blackstone"); b.put(x, 10, z, "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]") if i % 3 == 0 else None
    for i, (x, z) in enumerate(spots(17)):
        b.box(x, 17, z, x, 19, z, "light_blue_stained_glass") if i % 2 else b.box(x, 17, z, x, 18, z, ("tube_coral_block", "brain_coral_block", "bubble_coral_block", "horn_coral_block")[i // 2 % 4])
    for i, (x, z) in enumerate(spots(25)):
        b.put(x, 25, z, "moss_block"); b.put(x, 26, z, ("azalea", "fern", "flowering_azalea", "oak_leaves")[i % 4])
    for i, (x, z) in enumerate(spots(33)):
        b.put(x, 33, z, "waxed_copper_block" if i % 2 else "waxed_oxidized_copper"); b.put(x, 34, z, "lightning_rod[facing=up,powered=false,waterlogged=false]") if i % 2 else b.put(x, 34, z, "sea_lantern")
    for i, (x, z) in enumerate(spots(41)):
        b.put(x, 41, z, "amethyst_block"); b.put(x, 42, z, "amethyst_cluster[facing=up,waterlogged=false]" if i % 2 else "purple_stained_glass")
    # ---- vault: gold around the case
    py = 49
    for (gx, gz) in ((10, 13), (14, 13), (10, 15), (14, 15)):
        b.box(gx, py, gz, gx, py + 1, gz, "gold_block"); b.put(gx, py + 2, gz, "sea_lantern")
    for x in range(9, 16): b.put(x, py, 10, "smooth_quartz_slab[type=bottom]")
    for p in b.floating(): b.put(*p, None)
    # keep every marker spot and its head room free
    for (x, z), ys in (((ARRIVE_POS), range(1, 7)), ((MASTER_POS), range(1, 6)), ((LIFT_POS), range(0, 7))):
        for n in ys:
            for y in (8 * n + 1, 8 * n + 2): b.put(x, y, z, None)
    return b


def markers():
    out = [{"type": "receptionist", "pos": [12, 1, 17], "facing": "north", "floor": 0},
           {"type": "door", "pos": [12, 1, 2], "facing": "south", "floor": 0},
           {"type": "prize", "pos": [PRIZE_POS[0], 49, PRIZE_POS[1]], "facing": "north", "floor": 6}]
    for n in range(0, 6):
        out.append({"type": "lift", "pos": [LIFT_POS[0], 8 * n, LIFT_POS[1]], "facing": "north", "floor": n})
    for n in range(1, 6):
        out.append({"type": "master", "pos": [MASTER_POS[0], 8 * n + 1, MASTER_POS[1]], "facing": "north", "floor": n})
    for n in range(1, 7):
        out.append({"type": "arrive", "pos": [ARRIVE_POS[0], 8 * n + 1, ARRIVE_POS[1]], "facing": "north", "floor": n})
    for m in out:
        m.setdefault("kind", "")
        m.setdefault("text", "")
    return out


def design():
    b = build()
    b.markers = markers()
    dz = b.export("tower", "tcgshop.tower.design.tcg_tower", "tower", "mixed", "mixed", anchor_empty=True)
    bad = dk.check_states(dz)
    if bad: raise SystemExit("bad states: " + "; ".join(bad))
    return dz


def check(dz):
    """Cheap local checks (tools/validate_designs.py is the real validator)."""
    g = {}
    pal = dz["palette"]
    b = dz["blocks"]
    for i in range(0, len(b), 4):
        g[(b[i], b[i + 1], b[i + 2])] = pal[b[i + 3]]
    for x in range(W):
        for z in range(D):
            if (x, 0, z) != ANCHOR and (x, 0, z) not in g:
                raise SystemExit(f"foundation hole at {x},0,{z}")
    # 6-connected to y=0
    seen = {p for p in g if p[1] == 0} | {ANCHOR}  # 1.9.0: the anchor block holds the lobby carpet above it
    stack = list(seen)
    while stack:
        x, y, z = stack.pop()
        for dx, dy, dz2 in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            q = (x + dx, y + dy, z + dz2)
            if q in g and q not in seen:
                seen.add(q)
                stack.append(q)
    floating = [p for p in g if p not in seen]
    if floating:
        raise SystemExit(f"floating blocks: {floating[:5]}")
    for m in dz["markers"]:
        if m["type"] == "lift":
            p = tuple(m["pos"])
            if g.get(p) != lift(m["floor"]):
                raise SystemExit(f"lift marker {m} is {g.get(p)}")
        if m["type"] in ("arrive", "master", "receptionist", "prize"):
            p = tuple(m["pos"])
            if p in g and "carpet" not in g[p]:
                raise SystemExit(f"{m['type']} marker {p} is inside {g[p]}")
    return len(g)


# ====================================================================================== worldgen + advancements

def wjson(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=1, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")


def worldgen():
    wjson(DATA / "worldgen" / "structure" / "tcg_tower.json", {
        "type": "tcgshop:tcg_tower", "biomes": "#tcgshop:has_structure/tcg_tower", "step": "surface_structures",
        "spawn_overrides": {}, "terrain_adaptation": "beard_thin"})
    wjson(DATA / "worldgen" / "structure_set" / "tcg_tower.json", {
        "structures": [{"structure": "tcgshop:tcg_tower", "weight": 1}],
        "placement": {"type": "minecraft:random_spread", "spacing": 64, "separation": 24, "salt": 1840576213,
                      "exclusion_zone": {"other_set": "minecraft:villages", "chunk_count": 10}}})
    wjson(DATA / "tags" / "worldgen" / "biome" / "has_structure" / "tcg_tower.json", {
        "replace": False,
        "values": ["minecraft:plains", "minecraft:sunflower_plains", "minecraft:meadow", "minecraft:forest", "minecraft:birch_forest",
                   "minecraft:savanna", "minecraft:savanna_plateau", "minecraft:taiga", "minecraft:snowy_taiga",
                   {"id": "#c:is_plains", "required": False}]})


ADVANCEMENTS = [
    # path, parent, icon, frame
    ("tower_floor_1", "tcgshop:root", "minecraft:ladder", "task"),
    ("tower_conqueror", "tcgshop:tower_floor_1", "minecraft:end_crystal", "challenge"),
    ("tower_prize", "tcgshop:tower_conqueror", "minecraft:nether_star", "goal"),
]


def advancements():
    for path, parent, icon, frame in ADVANCEMENTS:
        wjson(DATA / "advancement" / f"{path}.json", {
            "display": {"icon": {"id": icon}, "title": {"translate": f"advancement.tcgshop.{path}.title"},
                        "description": {"translate": f"advancement.tcgshop.{path}.desc"}, "frame": frame,
                        "show_toast": True, "announce_to_chat": True, "hidden": False},
            "criteria": {"done": {"trigger": "minecraft:impossible"}},
            "parent": parent})


# ====================================================================================== models

def models():
    wjson(ASSETS / "blockstates" / "tower_lift.json",
          {"variants": {f"floor={n}": {"model": "tcgshop:block/tower_lift"} for n in range(6)}})
    wjson(ASSETS / "models" / "block" / "tower_lift.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {"top": "tcgshop:block/tower_lift_top", "side": "tcgshop:block/tower_lift_side", "bottom": "tcgshop:block/tower_lift_side"}})
    wjson(ASSETS / "blockstates" / "tower_gate.json", {"variants": {"": {"model": "tcgshop:block/tower_gate"}}})
    wjson(ASSETS / "models" / "block" / "tower_gate.json", {
        "parent": "minecraft:block/cube_all", "render_type": "minecraft:cutout", "textures": {"all": "tcgshop:block/tower_gate"}})
    rot = {"north": 0, "east": 90, "south": 180, "west": 270}
    wjson(ASSETS / "blockstates" / "tower_prize.json",
          {"variants": {f"facing={f}": ({"model": "tcgshop:block/tower_prize", "y": r} if r else {"model": "tcgshop:block/tower_prize"})
                        for f, r in rot.items()}})

    def box(fr, to, tex, faces=("north", "south", "east", "west", "up", "down")):
        return {"from": fr, "to": to, "faces": {f: {"texture": tex} for f in faces}}

    wjson(ASSETS / "models" / "block" / "tower_prize.json", {
        "parent": "minecraft:block/block", "render_type": "minecraft:cutout",
        "textures": {"base": "tcgshop:block/tower_prize_base", "glass": "minecraft:block/glass", "particle": "tcgshop:block/tower_prize_base"},
        "elements": [
            box([1, 0, 1], [15, 2, 15], "#base"),
            box([2, 2, 2], [14, 6, 14], "#base"),
            box([2, 6, 2], [14, 16, 14], "#glass"),
        ]})


# ====================================================================================== textures (original pixel art)

def write_png(path, px, w, h):
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        for x in range(w):
            r, g, b, a = px[y][x]
            raw += bytes((max(0, min(255, r)), max(0, min(255, g)), max(0, min(255, b)), max(0, min(255, a))))

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    out = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
    out += chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(out)


def grid(c=(0, 0, 0, 0)):
    return [[c] * 16 for _ in range(16)]


def noise(x, y, seed):
    v = (x * 374761393 + y * 668265263 + seed * 2147483647) & 0xFFFFFFFF
    v = (v ^ (v >> 13)) * 1274126177 & 0xFFFFFFFF
    return ((v ^ (v >> 16)) & 255) / 255.0


def metal(x, y, seed, base=(54, 60, 74)):
    n = noise(x, y, seed) * 14 - 7
    return (int(base[0] + n), int(base[1] + n), int(base[2] + n), 255)


def lift_top():
    px = grid()
    for y in range(16):
        for x in range(16):
            px[y][x] = metal(x, y, 3)
            d = math.hypot(x - 7.5, y - 7.5)
            if 5.6 <= d <= 6.9:
                px[y][x] = (70, 220, 235, 255)
            elif 4.8 <= d < 5.6:
                px[y][x] = (36, 120, 140, 255)
            if x in (0, 15) or y in (0, 15):
                px[y][x] = (96, 104, 120, 255)
    # an upward chevron (the "up" sign)
    for i in range(4):
        for x in (7 - i, 8 + i):
            px[5 + i][x] = (190, 255, 255, 255)
            px[8 + i][x] = (110, 230, 240, 255)
    return px


def lift_side():
    px = grid()
    for y in range(16):
        for x in range(16):
            px[y][x] = metal(x, y, 5, (64, 70, 84))
            if y in (0, 15):
                px[y][x] = (96, 104, 120, 255)
            if y in (6, 7):
                px[y][x] = (70, 220, 235, 255) if x % 4 != 3 else (36, 120, 140, 255)
            if x in (0, 15) and y not in (6, 7):
                px[y][x] = (44, 48, 60, 255)
    return px


def gate():
    px = grid()
    bar, hi, rivet = (40, 42, 52, 255), (92, 96, 112, 255), (214, 172, 64, 255)
    for y in range(16):
        for x in (1, 5, 10, 14):
            px[y][x] = bar
            px[y][x + 1] = hi if y % 5 else bar
    for x in range(16):
        for y in (0, 7, 15):
            px[y][x] = bar
            if y == 7:
                px[y + 1][x] = hi
    for x in (1, 5, 10, 14):
        px[7][x] = rivet
    return px


def prize_base():
    px = grid()
    for y in range(16):
        for x in range(16):
            n = noise(x, y, 11)
            vein = abs(math.sin((x + y * 0.6) * 0.7 + n * 2.0)) < 0.12
            c = (34, 30, 44) if not vein else (88, 76, 110)
            k = int(n * 10 - 5)
            px[y][x] = (c[0] + k, c[1] + k, c[2] + k, 255)
            if y in (0, 1, 14, 15) or x in (0, 15):
                px[y][x] = (214, 172, 64, 255) if (x + y) % 3 else (250, 214, 110, 255)
    return px


def tower_map():
    px = grid()
    paper, edge, ink, red = (222, 204, 160, 255), (150, 120, 80, 255), (70, 62, 80, 255), (200, 40, 40, 255)
    for y in range(1, 15):
        for x in range(1, 15):
            n = noise(x, y, 21)
            px[y][x] = (int(paper[0] - n * 18), int(paper[1] - n * 18), int(paper[2] - n * 14), 255)
    for i in range(1, 15):
        for (x, y) in ((i, 1), (i, 14), (1, i), (14, i)):
            px[y][x] = edge
    # the tower silhouette
    for y in range(4, 13):
        for x in range(5, 9):
            px[y][x] = ink
    for x in range(4, 10):
        px[12][x] = ink
    for x in (5, 7):
        px[3][x] = ink
    for y in (6, 9):
        px[y][6] = (240, 220, 120, 255)
    # a dashed path to a red X
    for (x, y) in ((9, 11), (10, 10), (11, 9)):
        px[y][x] = edge
    for d in range(3):
        px[4 + d][10 + d] = red
        px[6 - d][10 + d] = red
    return px


def textures():
    for name, fn in (("tower_lift_top", lift_top), ("tower_lift_side", lift_side), ("tower_gate", gate), ("tower_prize_base", prize_base)):
        write_png(ASSETS / "textures" / "block" / f"{name}.png", fn(), 16, 16)
    write_png(ASSETS / "textures" / "item" / "tower_map.png", tower_map(), 16, 16)
    # the cosmetic playmat, drawn by the 1.8.0 cosmetics generator (hex pattern, Cosmetics colours 0xFF1B2A4A / 0xFFF2C14E)
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    import gen_cosmetics_18 as cos
    cos.PLAYMAT_PATTERN["tower_conqueror"] = "hex"
    img = cos.playmat("tower_conqueror", cos._c(0xFF1B2A4A), cos._c(0xFFF2C14E))
    cos.write_png(ASSETS / "textures" / "gui" / "cosmetics" / "playmat" / "tower_conqueror.png", img)


def main():
    dz = design()
    n = check(dz)
    folder = DATA / "tcgshop_tower"
    wjson(folder / "index.json", ["tcg_tower_2"])  # tcg_tower.json (1.9.0) stays for towers already in a world
    folder.joinpath("tcg_tower_2.json").write_text(json.dumps(dz, separators=(",", ":")) + "\n", encoding="utf-8", newline="\n")
    worldgen()
    advancements()
    models()
    textures()
    print(f"tower design: {n} blocks, {len(dz['palette'])} palette entries, {len(dz['clear']) // 3} cleared cells, {len(dz['markers'])} markers")


if __name__ == "__main__":
    main()
