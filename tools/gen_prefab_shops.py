#!/usr/bin/env python3
"""
1.9.0 (Phase 5): the three prefab player shops (Shop Kits, world/prefab), written as Design JSON v2
(research_2_0/phase5_contract.md) into data/tcgshop/tcgshop_prefab/<id>.json plus index.json, and the kit item
textures/models.

  stone  18 x 8 x 16   one floor, porch with an awning         (Stone core, 24x24 zone)
  iron   30 x 10 x 26  two floors, stair to a play-room deck   (Iron core, 40x40 zone)
  gold   36 x 12 x 32  two floors + a front yard               (Gold core, 48x48 zone)

Frame (ParkDesign convention): authored facing SOUTH, +z = from the street into the building, door wall at low z;
y = 0 is the floor layer (all solid), the walkable surface is y = 1. "anchor" is the shop core position (centre of the
building, so the tier's zone, centred on the core, covers the whole design). Fixtures are "display" markers (kind =
DisplayKind name, or CASH_REGISTER / PLAY_TABLE; pos = master block; facing = the fixture's FACING, toward the customer)
placed by the builder after the structure, owned by the buyer and empty. Every kit's fixtures + core, x 0.9, plus the
build fee, is its price (EconomyConfig.prefabShop*Price; PrefabSelfTest checks it).

Original designs, all generated here (no copied structures). Standard library only; idempotent.
Usage:  python -I -X utf8 tools/gen_prefab_shops.py
"""
import json
import struct
import zlib
from collections import deque
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
RES = PROJECT / "common" / "src" / "main" / "resources"
DATA = RES / "data" / "tcgshop" / "tcgshop_prefab"
ASSETS = RES / "assets" / "tcgshop"

# fixture footprints (width along the fixture's own x, height) - mirror of shop/DisplayKind (all depth 1)
FOOT = {
    "CARD_STAND": (2, 2), "DISPLAY_CASE": (3, 1), "PACK_SHELF": (3, 3), "GONDOLA": (3, 2), "BOX_PALLET": (2, 2),
    "PEDESTAL": (1, 3), "CARD_WALL": (3, 3), "COUNTER": (2, 1), "SHOWCASE": (1, 3), "LEDGE": (2, 1), "BOX_SHELF": (3, 2),
    "CASH_REGISTER": (1, 1), "PLAY_TABLE": (1, 1),
}
# default fixed prices (shop/ShopServer FIXED) used for the formula; the Java selftest reads the live ones
PRICE = {
    "CARD_STAND": 6_000, "DISPLAY_CASE": 18_000, "PACK_SHELF": 16_000, "GONDOLA": 22_000, "BOX_PALLET": 9_000,
    "PEDESTAL": 28_000, "CARD_WALL": 20_000, "COUNTER": 8_000, "SHOWCASE": 14_000, "LEDGE": 4_000, "BOX_SHELF": 12_000,
    "CASH_REGISTER": 2_000, "PLAY_TABLE": 9_000,
}
CORE_PRICE = {"stone": 45_000, "iron": 110_000, "gold": 250_000}
FEE = {"stone": 15_000, "iron": 50_000, "gold": 85_000}
TARGET = {"stone": 145_000, "iron": 380_000, "gold": 690_000}
# width direction of a fixture by FACING (DisplayKind.offset with i = width): north +x, south -x, west -z, east +z
WDIR = {"north": (1, 0), "south": (-1, 0), "west": (0, -1), "east": (0, 1)}

NON_SOLID = ("pane", "fence", "door", "lantern", "slab", "stairs", "poppy", "dandelion", "orchid", "tulip", "allium",
             "cornflower", "torch", "carpet", "button", "path")


class Design:
    def __init__(self, did, w, h, d, anchor):
        self.id, self.w, self.h, self.d, self.anchor = did, w, h, d, anchor
        self.g = {}
        self.markers = []
        self.taken = set()  # fixture cells

    # ---------------------------------------------------------------- blocks
    def inb(self, x, y, z):
        return 0 <= x < self.w and 0 <= y < self.h and 0 <= z < self.d

    def set(self, x, y, z, s):
        assert self.inb(x, y, z), (self.id, x, y, z, s)
        if s is None:
            self.g.pop((x, y, z), None)
        else:
            self.g[(x, y, z)] = s

    def fill(self, x0, y0, z0, x1, y1, z1, s):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.set(x, y, z, s)

    def walls(self, x0, z0, x1, z1, y0, y1, s):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.set(x, y, z0, s)
                self.set(x, y, z1, s)
            for z in range(z0, z1 + 1):
                self.set(x0, y, z, s)
                self.set(x1, y, z, s)

    # ---------------------------------------------------------------- fixtures
    def fixture(self, kind, x, y, z, facing):
        """kind at master (x, y, z) facing `facing`; footprint must be free and inside."""
        fw, fh = FOOT[kind]
        dx, dz = WDIR[facing]
        cells = [(x + dx * i, y + j, z + dz * i) for i in range(fw) for j in range(fh)]
        for c in cells:
            assert self.inb(*c), (self.id, kind, c)
            assert c not in self.g, (self.id, kind, "block in the way", c, self.g.get(c))
            assert c not in self.taken, (self.id, kind, "fixture overlap", c)
        self.taken.update(cells)
        self.markers.append({"type": "display", "pos": [x, y, z], "facing": facing, "kind": kind, "floor": 0 if y < 5 else 1, "text": ""})

    def span(self, kind, lo, y, fixed, facing):
        """kind occupying the run lo..lo+w-1 along its width axis (x for north/south, z for east/west)."""
        fw, _ = FOOT[kind]
        dx, dz = WDIR[facing]
        if dx != 0:
            mx = lo if dx > 0 else lo + fw - 1
            self.fixture(kind, mx, y, fixed, facing)
        else:
            mz = lo if dz > 0 else lo + fw - 1
            self.fixture(kind, fixed, y, mz, facing)

    def marker(self, t, x, y, z, facing="south"):
        self.markers.append({"type": t, "pos": [x, y, z], "facing": facing, "kind": "", "floor": 0, "text": ""})

    def door(self, x, z, y=1, wood="spruce", hinge="left"):
        self.set(x, y, z, f"minecraft:{wood}_door[facing=south,half=lower,hinge={hinge},open=false,powered=false]")
        self.set(x, y + 1, z, f"minecraft:{wood}_door[facing=south,half=upper,hinge={hinge},open=false,powered=false]")
        self.marker("door", x, y, z)

    def stairs(self, x0, x1, z0, y0, steps, wood, deck_y):
        """straight stair rising toward +z from (z0, y0); opens the deck above it and rails the hole."""
        for i in range(steps):
            for x in range(x0, x1 + 1):
                self.set(x, y0 + i, z0 + i, f"minecraft:{wood}_stairs[facing=south,half=bottom]")
        hole = [z0 + i for i in range(steps - 1) if y0 + i + 1 <= deck_y <= y0 + i + 3]
        for z in range(min(hole) - 1, max(hole) + 1):
            for x in range(x0, x1 + 1):
                if self.g.get((x, deck_y, z), "").endswith("_stairs[facing=south,half=bottom]"):
                    continue
                self.set(x, deck_y, z, None)
        return hole

    # ---------------------------------------------------------------- output
    def finish_connections(self):
        """glass panes and fences get their north/south/east/west from their neighbours (shape updates are not relied on)."""
        def solid(s):
            return s is not None and not any(k in s for k in NON_SOLID)

        for (x, y, z), s in list(self.g.items()):
            base = s.split("[")[0]
            if not (base.endswith("_pane") or base.endswith("_fence")):
                continue
            props = []
            for name, (dx, dz) in (("north", (0, -1)), ("south", (0, 1)), ("west", (-1, 0)), ("east", (1, 0))):
                n = self.g.get((x + dx, y, z + dz))
                nb = n.split("[")[0] if n else ""
                ok = solid(n) or nb == base or (base.endswith("_fence") and nb.endswith("_fence_gate"))
                props.append(f"{name}={'true' if ok else 'false'}")
            self.g[(x, y, z)] = base + "[" + ",".join(props) + ",waterlogged=false]"

    def validate(self):
        ax, ay, az = self.anchor
        assert self.inb(ax, ay, az) and (ax, ay, az) not in self.g, (self.id, "anchor")
        for x in range(self.w):
            for z in range(self.d):
                assert (x, 0, z) in self.g, (self.id, "floor layer hole", x, z)
        # no floating blocks: every block 6-connected to the y = 0 layer
        seen = {p for p in self.g if p[1] == 0}
        q = deque(seen)
        while q:
            x, y, z = q.popleft()
            for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                n = (x + dx, y + dy, z + dz)
                if n in self.g and n not in seen:
                    seen.add(n)
                    q.append(n)
        floating = [p for p in self.g if p not in seen]
        assert not floating, (self.id, "floating", floating[:5])
        types = [m["type"] for m in self.markers]
        assert types.count("core") == 1 and types.count("door") >= 1 and types.count("display") >= 1, (self.id, types)
        core = [m for m in self.markers if m["type"] == "core"][0]
        assert core["pos"] == list(self.anchor)
        # every fixture cell and the core cell must stay free of static blocks
        for c in self.taken:
            assert c not in self.g, (self.id, "fixture cell has a block", c)

    def price(self):
        comp = sum(PRICE[m["kind"]] for m in self.markers if m["type"] == "display") + CORE_PRICE[self.id]
        return comp, round(comp * 0.9) + FEE[self.id]

    def to_json(self, name_key, foundation):
        pal, idx = [], {}
        blocks = []
        for (x, y, z), s in sorted(self.g.items(), key=lambda kv: (kv[0][1], kv[0][2], kv[0][0])):
            if s not in idx:
                idx[s] = len(pal)
                pal.append(s)
            blocks += [x, y, z, idx[s]]
        if foundation not in idx:
            idx[foundation] = len(pal)
            pal.append(foundation)
        return {"v": 2, "id": self.id, "kind": "prefab", "nameKey": name_key, "archetype": self.id, "theme": self.id,
                "focus": "mixed", "size": [self.w, self.h, self.d], "anchor": list(self.anchor), "palette": pal,
                "blocks": blocks, "clear": [], "foundation": idx[foundation], "markers": self.markers}


def lights(dsn, y, x0, x1, z0, z1, step, s="minecraft:sea_lantern"):
    for x in range(x0, x1 + 1, step):
        for z in range(z0, z1 + 1, step):
            if (x, y, z) in dsn.g:
                dsn.set(x, y, z, s)


def awning(dsn, x0, x1, y, z0, z1, a, b):
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            dsn.set(x, y, z, a if (x // 2) % 2 == 0 else b)


def windows(dsn, axis, fixed, lo, hi, y0, y1, s="minecraft:glass_pane"):
    for t in range(lo, hi + 1):
        for y in range(y0, y1 + 1):
            if axis == "x":
                dsn.set(t, y, fixed, s)
            else:
                dsn.set(fixed, y, t, s)


def chairs(dsn, x, y, z, wood):
    """two stair chairs facing a play table at (x, y, z) (north and south of it)."""
    dsn.set(x, y, z - 1, f"minecraft:{wood}_stairs[facing=north,half=bottom]")
    dsn.set(x, y, z + 1, f"minecraft:{wood}_stairs[facing=south,half=bottom]")


# ====================================================================================== stone
def stone():
    W, H, D = 18, 8, 16
    s = Design("stone", W, H, D, (9, 1, 11))
    # floor: porch smooth stone, interior spruce border around a polished andesite / stone checker
    s.fill(0, 0, 0, W - 1, 0, 1, "minecraft:smooth_stone")
    for x in range(W):
        for z in range(2, D):
            edge = x in (0, W - 1) or z in (2, D - 1)
            inner_edge = x in (1, W - 2) or z in (3, D - 2)
            s.set(x, 0, z, "minecraft:stone_bricks" if edge else "minecraft:spruce_planks" if inner_edge
                  else ("minecraft:polished_andesite" if (x + z) % 2 == 0 else "minecraft:smooth_stone"))
    s.walls(0, 2, W - 1, D - 1, 1, 5, "minecraft:stone_bricks")
    s.fill(0, 1, 2, W - 1, 1, 2, "minecraft:mossy_stone_bricks")  # a weathered plinth along the front
    for x, z in ((0, 2), (W - 1, 2), (0, D - 1), (W - 1, D - 1), (7, 2), (10, 2)):
        s.fill(x, 1, z, x, 5, z, "minecraft:stripped_spruce_log[axis=y]")
    for x in range(W):
        s.set(x, 5, 2, "minecraft:spruce_planks")
    windows(s, "x", 2, 2, 5, 2, 4)
    windows(s, "x", 2, 12, 15, 2, 4)
    windows(s, "z", W - 1, 10, 13, 2, 4)
    s.door(8, 2, hinge="left")
    s.door(9, 2, hinge="right")
    s.set(8, 3, 2, "minecraft:spruce_planks")
    s.set(9, 3, 2, "minecraft:spruce_planks")
    s.fill(0, 6, 2, W - 1, 6, D - 1, "minecraft:smooth_stone")  # ceiling / roof
    lights(s, 6, 3, 15, 5, 13, 4)
    for x in range(W):
        for z in (2, D - 1):
            s.set(x, 7, z, "minecraft:stone_brick_slab[type=bottom]")
    for z in range(3, D - 1):
        s.set(0, 7, z, "minecraft:stone_brick_slab[type=bottom]")
        s.set(W - 1, 7, z, "minecraft:stone_brick_slab[type=bottom]")
    awning(s, 1, W - 2, 5, 0, 1, "minecraft:red_wool", "minecraft:white_wool")
    s.set(3, 4, 0, "minecraft:lantern[hanging=true]")
    s.set(W - 4, 4, 0, "minecraft:lantern[hanging=true]")
    # fixtures
    s.span("PACK_SHELF", 2, 1, 14, "north")
    s.span("BOX_SHELF", 6, 1, 14, "north")
    s.span("SHOWCASE", 10, 1, 14, "north")
    s.span("CARD_STAND", 12, 1, 14, "north")
    s.span("LEDGE", 4, 2, 1, "east")
    s.span("LEDGE", 7, 2, 1, "east")
    s.span("CARD_STAND", 10, 1, 1, "east")
    s.span("DISPLAY_CASE", 6, 1, 9, "north")
    s.span("COUNTER", 5, 1, 16, "west")
    s.fixture("CASH_REGISTER", 16, 1, 8, "west")
    s.fixture("PLAY_TABLE", 13, 1, 10, "north")
    s.marker("core", *s.anchor)
    return s, "minecraft:stone_bricks"


# ====================================================================================== iron
def iron():
    W, H, D = 30, 10, 26
    s = Design("iron", W, H, D, (15, 1, 14))
    s.fill(0, 0, 0, W - 1, 0, 1, "minecraft:polished_andesite")
    for x in range(W):
        for z in range(2, D):
            edge = x in (0, W - 1) or z in (2, D - 1)
            s.set(x, 0, z, "minecraft:polished_andesite" if edge else
                  ("minecraft:dark_oak_planks" if (x // 3 + z // 3) % 2 == 0 else "minecraft:spruce_planks"))
    s.walls(0, 2, W - 1, D - 1, 1, 8, "minecraft:white_concrete")
    s.walls(0, 2, W - 1, D - 1, 5, 5, "minecraft:light_gray_concrete")  # the deck band outside
    s.fill(0, 5, 2, W - 1, 5, D - 1, "minecraft:light_gray_concrete")  # floor 2 deck
    for x in range(1, W - 1):
        for z in range(3, D - 1):
            s.set(x, 5, z, "minecraft:stripped_dark_oak_wood[axis=y]")
    for x, z in ((0, 2), (W - 1, 2), (0, D - 1), (W - 1, D - 1), (13, 2), (16, 2), (W // 2, D - 1)):
        s.fill(x, 1, z, x, 8, z, "minecraft:polished_andesite")
    # ground-floor shop windows and the upper windows all round
    windows(s, "x", 2, 2, 11, 2, 3)
    windows(s, "x", 2, 18, 27, 2, 3)
    for lo, hi in ((2, 11), (18, 27)):
        windows(s, "x", 2, lo, hi, 6, 7)
        windows(s, "x", D - 1, lo, hi, 6, 7)
    windows(s, "z", 0, 9, 22, 6, 7)
    windows(s, "z", W - 1, 9, 22, 6, 7)
    s.door(14, 2, hinge="left")
    s.door(15, 2, hinge="right")
    s.fill(0, 9, 2, W - 1, 9, D - 1, "minecraft:gray_concrete")  # roof
    lights(s, 9, 3, 27, 5, 23, 4)
    lights(s, 5, 3, 27, 5, 23, 4)
    awning(s, 1, W - 2, 4, 0, 1, "minecraft:blue_wool", "minecraft:white_wool")
    for x in (4, 10, 19, 25):
        s.set(x, 3, 0, "minecraft:lantern[hanging=true]")
    # stair to the deck along the left wall, railed
    s.stairs(1, 2, 4, 1, 5, "spruce", 5)
    for z in range(5, 8):
        s.set(3, 6, z, "minecraft:spruce_fence")
    for x in (1, 2):
        s.set(x, 6, 3, "minecraft:spruce_fence")
    s.finish_connections()
    # ground floor: back wall shelves, gondola aisle, display cases, card stands, checkout
    for kind, lo in (("PACK_SHELF", 2), ("PACK_SHELF", 6), ("BOX_SHELF", 10), ("BOX_SHELF", 14), ("CARD_WALL", 18),
                     ("SHOWCASE", 22), ("PEDESTAL", 24), ("BOX_PALLET", 26)):
        s.span(kind, lo, 1, D - 2, "north")
    s.span("GONDOLA", 8, 1, 18, "north")
    s.span("GONDOLA", 18, 1, 18, "north")
    s.span("DISPLAY_CASE", 5, 1, 9, "north")
    s.span("DISPLAY_CASE", 21, 1, 9, "north")
    s.span("CARD_STAND", 12, 1, 1, "east")
    s.span("CARD_STAND", 16, 1, 1, "east")
    s.span("COUNTER", 7, 1, W - 2, "west")
    s.fixture("CASH_REGISTER", W - 2, 1, 10, "west")
    s.span("COUNTER", 12, 1, W - 2, "west")
    s.fixture("CASH_REGISTER", W - 2, 1, 15, "west")
    # upstairs play room
    for x in (9, 15):
        s.fixture("PLAY_TABLE", x, 6, 15, "north")
        chairs(s, x, 6, 15, "spruce")
    s.marker("core", *s.anchor)
    return s, "minecraft:stone_bricks"


# ====================================================================================== gold
def gold():
    W, H, D = 36, 12, 32
    Z0 = 10  # front wall; the yard is z 0..9
    s = Design("gold", W, H, D, (18, 1, 16))
    # yard: lawn, a paved path to the door, hedges, flower beds and two lamp posts
    s.fill(0, 0, 0, W - 1, 0, Z0 - 1, "minecraft:grass_block[snowy=false]")
    s.fill(15, 0, 0, 20, 0, Z0 - 1, "minecraft:polished_andesite")
    s.fill(16, 0, 0, 19, 0, Z0 - 1, "minecraft:smooth_sandstone")
    for z in range(Z0):
        for x in (0, W - 1):
            s.set(x, 1, z, "minecraft:oak_leaves[persistent=true,distance=7,waterlogged=false]")
    for x in list(range(1, 15)) + list(range(21, W - 1)):
        s.set(x, 1, 0, "minecraft:oak_leaves[persistent=true,distance=7,waterlogged=false]")
    flowers = ["minecraft:poppy", "minecraft:dandelion", "minecraft:blue_orchid", "minecraft:allium", "minecraft:cornflower"]
    for i, x in enumerate(list(range(3, 13, 2)) + list(range(23, 33, 2))):
        for z in (3, 6):
            s.set(x, 1, z, flowers[(i + z) % len(flowers)])
    for x in (14, 21):
        s.fill(x, 1, 2, x, 2, 2, "minecraft:polished_andesite")
        s.set(x, 3, 2, "minecraft:lantern[hanging=false]")
    # hall floor: quartz with a blackstone grid
    for x in range(W):
        for z in range(Z0, D):
            edge = x in (0, W - 1) or z in (Z0, D - 1)
            s.set(x, 0, z, "minecraft:quartz_bricks" if edge else
                  ("minecraft:polished_blackstone" if x % 4 == 0 or (z - Z0) % 4 == 0 else "minecraft:smooth_quartz"))
    s.walls(0, Z0, W - 1, D - 1, 1, 10, "minecraft:quartz_bricks")
    s.fill(0, 6, Z0, W - 1, 6, D - 1, "minecraft:yellow_concrete")  # floor 2 deck + the gilded band outside
    for x in range(1, W - 1):
        for z in range(Z0 + 1, D - 1):
            s.set(x, 6, z, "minecraft:stripped_birch_wood[axis=y]")
    for x, z in ((0, Z0), (W - 1, Z0), (0, D - 1), (W - 1, D - 1), (15, Z0), (20, Z0), (9, Z0), (26, Z0)):
        s.fill(x, 1, z, x, 10, z, "minecraft:quartz_pillar[axis=y]")
    windows(s, "x", Z0, 2, 8, 2, 4)
    windows(s, "x", Z0, 10, 14, 2, 4)
    windows(s, "x", Z0, 21, 25, 2, 4)
    windows(s, "x", Z0, 27, 33, 2, 4)
    for lo, hi in ((2, 8), (10, 14), (21, 25), (27, 33)):
        windows(s, "x", Z0, lo, hi, 7, 9)
    windows(s, "x", Z0, 16, 19, 7, 9)
    windows(s, "x", D - 1, 3, 32, 7, 9)
    windows(s, "z", 0, Z0 + 3, D - 4, 7, 9)
    windows(s, "z", W - 1, Z0 + 3, D - 4, 7, 9)
    s.door(17, Z0, wood="dark_oak", hinge="left")
    s.door(18, Z0, wood="dark_oak", hinge="right")
    for x in (16, 17, 18, 19):
        s.set(x, 4, Z0, "minecraft:glass")
    s.fill(17, 3, Z0, 18, 3, Z0, "minecraft:glass")
    s.fill(0, 11, Z0, W - 1, 11, D - 1, "minecraft:smooth_quartz")  # roof
    lights(s, 11, 3, 33, Z0 + 3, D - 3, 4)
    lights(s, 6, 3, 33, Z0 + 3, D - 3, 4)
    awning(s, 12, 23, 5, Z0 - 2, Z0 - 1, "minecraft:yellow_wool", "minecraft:white_wool")
    s.set(13, 4, Z0 - 2, "minecraft:lantern[hanging=true]")
    s.set(22, 4, Z0 - 2, "minecraft:lantern[hanging=true]")
    # grand stair along the right wall, railed
    s.stairs(W - 3, W - 2, Z0 + 2, 1, 6, "dark_oak", 6)
    for z in range(Z0 + 4, Z0 + 7):
        s.set(W - 4, 7, z, "minecraft:dark_oak_fence")
    for x in (W - 3, W - 2):
        s.set(x, 7, Z0 + 2, "minecraft:dark_oak_fence")
    s.finish_connections()
    # ground floor
    for kind, lo in (("PACK_SHELF", 2), ("PACK_SHELF", 6), ("PACK_SHELF", 10), ("BOX_SHELF", 14), ("BOX_SHELF", 18),
                     ("BOX_SHELF", 22), ("CARD_WALL", 26), ("BOX_PALLET", 30)):
        s.span(kind, lo, 1, D - 2, "north")
    s.span("SHOWCASE", 13, 1, 1, "east")
    s.span("CARD_STAND", 16, 1, 1, "east")
    s.span("SHOWCASE", 20, 1, 1, "east")
    s.span("BOX_PALLET", 23, 1, 1, "east")
    s.fixture("PEDESTAL", 12, 1, 17, "north")
    s.fixture("PEDESTAL", 24, 1, 17, "north")
    for lo in (6, 10, 22, 26):
        s.span("GONDOLA", lo, 1, 22, "north")
    for lo in (4, 13, 27):
        s.span("DISPLAY_CASE", lo, 1, 13, "north")
    s.span("COUNTER", 20, 1, W - 2, "west")
    s.fixture("CASH_REGISTER", W - 2, 1, 23, "west")
    s.span("COUNTER", 25, 1, W - 2, "west")
    s.fixture("CASH_REGISTER", W - 2, 1, 28, "west")
    s.fixture("CASH_REGISTER", W - 2, 1, 19, "west")
    # upstairs: a gallery wall and the tournament room
    s.span("CARD_WALL", 2, 7, D - 2, "north")
    for x in (8, 16, 24):
        s.fixture("PLAY_TABLE", x, 7, 21, "north")
        chairs(s, x, 7, 21, "dark_oak")
    s.marker("core", *s.anchor)
    return s, "minecraft:quartz_bricks"


# ====================================================================================== item textures
def write_png(path, w, h, px):
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        for x in range(w):
            raw += bytes(px[y][x])

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    out = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
    out += chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(out)


def kit_texture(main, dark, light, accent):
    """16x16 'shop kit' box: a tied cardboard crate with a little shop facade printed on it, tinted by tier."""
    T = (0, 0, 0, 0)
    px = [[T] * 16 for _ in range(16)]
    for y in range(3, 15):
        for x in range(1, 15):
            c = main
            if x in (1, 14) or y in (3, 14):
                c = dark
            px[y][x] = c + (255,)
    for x in range(2, 14):  # lid
        px[2][x] = light + (255,)
    px[2][1] = px[2][14] = dark + (255,)
    for y in range(2, 15):  # ribbon
        px[y][7] = px[y][8] = accent + (255,)
    for x in (5, 6, 9, 10):
        px[1][x] = accent + (255,)
    # printed facade: roof stripe, two windows, a door
    for x in range(3, 13):
        if x not in (7, 8):
            px[6][x] = light + (255,)
    for x, y in ((4, 8), (5, 8), (4, 9), (5, 9), (10, 8), (11, 8), (10, 9), (11, 9)):
        px[y][x] = (190, 225, 240, 255)
    for y in (11, 12, 13):
        for x in (4, 5, 10, 11):
            px[y][x] = dark + (255,)
    return px


KITS = {
    "stone": ((138, 138, 138), (78, 78, 82), (190, 190, 186), (196, 48, 48)),
    "iron": ((216, 216, 216), (120, 124, 132), (245, 245, 245), (52, 96, 196)),
    "gold": ((242, 194, 48), (150, 104, 20), (255, 236, 150), (250, 250, 250)),
}


def main():
    DATA.mkdir(parents=True, exist_ok=True)
    ids = []
    for gen in (stone, iron, gold):
        dsn, foundation = gen()
        dsn.validate()
        comp, price = dsn.price()
        assert abs(price - TARGET[dsn.id]) <= TARGET[dsn.id] * 0.02, (dsn.id, comp, price)
        js = dsn.to_json("tcgshop.prefab.design." + dsn.id, foundation)
        (DATA / (dsn.id + ".json")).write_text(json.dumps(js, separators=(",", ":")) + "\n", encoding="utf-8", newline="\n")
        ids.append(dsn.id)
        n = sum(1 for m in dsn.markers if m["type"] == "display")
        print(f"{dsn.id}: {dsn.w}x{dsn.h}x{dsn.d}, {len(dsn.g)} blocks, {len(js['palette'])} states, {n} fixtures, "
              f"components {comp:,} -> price {price:,} (target {TARGET[dsn.id]:,})")
    (DATA / "index.json").write_text(json.dumps(ids) + "\n", encoding="utf-8", newline="\n")
    for tier, cols in KITS.items():
        write_png(ASSETS / "textures" / "item" / f"prefab_shop_{tier}.png", 16, 16, kit_texture(*cols))
        model = {"parent": "minecraft:item/generated", "textures": {"layer0": f"tcgshop:item/prefab_shop_{tier}"}}
        (ASSETS / "models" / "item" / f"prefab_shop_{tier}.json").write_text(json.dumps(model, indent=2) + "\n", encoding="utf-8", newline="\n")
    print("ok")


if __name__ == "__main__":
    main()
