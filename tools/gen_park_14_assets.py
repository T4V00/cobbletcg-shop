#!/usr/bin/env python3
"""
1.3 (C7 part 1) THEME PARK assets, all original and generated here (standard library only, idempotent):

Structure designs (data/tcgshop/tcgshop_park/<kind>.json, read by lategame/park/ParkDesign). Each design is authored
as if the placing player looked SOUTH (+z = forward, away from the player; +x = east); the mod rotates it to the
player's facing. Grid y = 0 is the floor layer (it replaces the ground the item was placed on), the core block (the
attraction's ticket booth, the item you place) sits at "core". Fields:
    size [W, H, D], core [x, y, z], palette [block state strings], blocks [x, y, z, palette index, ...] (static blocks
    placed in the world), clear [x, y, z, ...] (cells that must be free: natural blocks there are removed),
    queue [x, y, z] (where tourists line up), exit [x, y, z], anim {...} (moving parts drawn by ParkCoreRenderer).
  * gate:      the park entrance gate. Two striped towers with ticket windows, pyramid roofs with gold spires and
               lanterns, a rounded arch with hanging lanterns, a sign board (the renderer writes the park's name on
               it) and a giant holo card spinning above the arch; azalea planters; a checkered purple entrance lane.
  * slide:     the giant card slide. A 7x7 tower painted as a standing deck of cards (a giant card back on the front,
               deck-edge stripes on the sides), a roofed top deck, two 45-degree chutes (cherry pink and warped teal)
               with glass side walls on quartz supports, a run-out; sleds with riders whoosh down both lanes.
  * coaster:   the pack-opening roller coaster. The station is a giant booster pack (wrapper art with a starburst,
               crimped foil top, cards bursting out of the torn top); a 140-cell purpur track with a copper chain lift
               hill (19 high), a 45-degree first drop, two camelback hills, white quartz supports, a garden with trees
               and a giant standing card inside the loop; two trains of three pack-shaped cars run the circuit.
  * wheel:     the booster Ferris wheel. Twin white A-frames, a gold axle, a boarding deck; the 23-block wheel (two
               rims, eight spokes each, inner ring and froglight lamps that chase colours with the lights upgrade) and
               twelve booster-pack gondolas that stay upright while it turns.
  * carousel:  the holo-foil carousel. A round gold-ringed plaza, a two-tone platform, a gold centre column, a striped
               circus canopy with a lantern fringe and a gold finial; fourteen holo-card mounts on glowing poles circle
               and bob, their foil shimmering through the colours.
  * food:      a food stand (red-white awning, smoker, barrels, tables with chairs; a giant spinning snack on top).
  * souvenir:  a souvenir shop (purple-gold awning, bookshelves, decorated pots, a giant spinning booster box on top).
Block models / textures: the seven ticket booths (one sign pictogram each), park path, two-block park lamp, and the
moving parts (gondolas x4, coaster car, riders, slide sleds x2, carousel mount, gate card). Blockstates, item models
and loot tables (path and lamp drop themselves; the booths drop from code with their upgrades).

Usage:  python -I -X utf8 tools/gen_park_14_assets.py
"""
import json
import math
import random
import struct
import zlib
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
RES = PROJECT / "common" / "src" / "main" / "resources"
A = RES / "assets" / "tcgshop"
D = RES / "data"
NS = "tcgshop"
KINDS = ("gate", "slide", "coaster", "wheel", "carousel", "food", "souvenir")


# ====================================================================================== io

def clamp(v):
    return max(0, min(255, int(round(v))))


class Img:
    def __init__(self, w, h, fill=(0, 0, 0, 0)):
        self.w, self.h = w, h
        self.px = [[tuple(fill) for _ in range(w)] for _ in range(h)]

    def set(self, x, y, c, a=255):
        if 0 <= x < self.w and 0 <= y < self.h:
            self.px[y][x] = (c[0], c[1], c[2], a if len(c) < 4 else c[3])

    def get(self, x, y):
        return self.px[y][x]


def write_png(path, img):
    raw = bytearray()
    for row in img.px:
        raw.append(0)
        for (r, g, b, a) in row:
            raw += bytes((clamp(r), clamp(g), clamp(b), clamp(a)))

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    out = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", img.w, img.h, 8, 6, 0, 0, 0))
    out += chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(out)


def write_json(path, obj, compact=False):
    path.parent.mkdir(parents=True, exist_ok=True)
    if compact:
        path.write_text(json.dumps(obj, separators=(",", ":")) + "\n", encoding="utf-8")
    else:
        path.write_text(json.dumps(obj, indent=2) + "\n", encoding="utf-8")


def mix(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def shade(c, k):
    return tuple(c[i] * k for i in range(3))


def hsv(h, s, v):
    h = (h % 1.0) * 6
    i = int(h)
    f = h - i
    p, q, t = v * (1 - s), v * (1 - s * f), v * (1 - s * (1 - f))
    r, g, b = ((v, t, p), (q, v, p), (p, v, t), (p, q, v), (t, p, v), (v, p, q))[i % 6]
    return (r * 255, g * 255, b * 255)


# ====================================================================================== structure designs

def stairs(mat, facing, half="bottom"):
    return f"minecraft:{mat}_stairs[facing={facing},half={half},shape=straight,waterlogged=false]"


def slab(mat, t="bottom"):
    return f"minecraft:{mat}_slab[type={t},waterlogged=false]"


PILLAR = "minecraft:quartz_pillar[axis=y]"
LEAVES = "minecraft:azalea_leaves[distance=1,persistent=true,waterlogged=false]"
FLEAVES = "minecraft:flowering_azalea_leaves[distance=1,persistent=true,waterlogged=false]"
LANTERN_H = "minecraft:lantern[hanging=true,waterlogged=false]"
LANTERN = "minecraft:lantern[hanging=false,waterlogged=false]"
CHAIN = "minecraft:chain[axis=y,waterlogged=false]"
ROD = "minecraft:end_rod[facing=up]"


def c(name):
    return f"minecraft:{name}"


class Design:
    def __init__(self, ident, size, core):
        self.id = ident
        self.W, self.H, self.D = size
        self.core = core
        self.blocks = {}
        self.moving = {}
        self.clear = set()
        self.extra = {}

    def set(self, x, y, z, s):
        if (x, y, z) == tuple(self.core):
            return
        if 0 <= x < self.W and 0 <= y < self.H and 0 <= z < self.D:
            if s is None:
                self.blocks.pop((x, y, z), None)
            else:
                self.blocks[(x, y, z)] = s

    def fill(self, x0, y0, z0, x1, y1, z1, s):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.set(x, y, z, s)

    def clear_box(self, x0, y0, z0, x1, y1, z1):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    if 0 <= x < self.W and 0 <= y < self.H and 0 <= z < self.D:
                        self.clear.add((x, y, z))

    def move(self, x, y, z, s):
        self.moving[(x, y, z)] = s

    def write(self):
        palette, index = [], {}

        def pi(s):
            if s not in index:
                index[s] = len(palette)
                palette.append(s)
            return index[s]

        flat = []
        for (x, y, z), s in sorted(self.blocks.items(), key=lambda kv: (kv[0][1], kv[0][2], kv[0][0])):
            flat += [x, y, z, pi(s)]
        mflat = []
        for (x, y, z), s in sorted(self.moving.items()):
            mflat += [x, y, z, pi(s)]
        clear = []
        for (x, y, z) in sorted(self.clear):
            if (x, y, z) not in self.blocks and (x, y, z) != tuple(self.core):
                clear += [x, y, z]
        obj = {"v": 1, "id": self.id, "size": [self.W, self.H, self.D], "core": list(self.core), "palette": palette,
               "blocks": flat, "clear": clear}
        obj.update(self.extra)
        if mflat:
            obj.setdefault("anim", {})["blocks"] = mflat
        write_json(D / NS / "tcgshop_park" / f"{self.id}.json", obj, compact=True)
        return len(self.blocks), len(self.moving)


def floor_disc(d, cx, cz, r, pick, y=0):
    for x in range(d.W):
        for z in range(d.D):
            dd = math.hypot(x + 0.5 - cx, z + 0.5 - cz)
            if dd <= r:
                s = pick(x, z, dd, math.atan2(z + 0.5 - cz, x + 0.5 - cx))
                if s:
                    d.set(x, y, z, s)


def tree(d, x, z, h=4, flowering=True):
    d.fill(x, 1, z, x, h, z, c("oak_log[axis=y]"))
    rnd = random.Random(x * 31 + z)
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            for dy in range(h - 1, h + 2):
                r = abs(dx) + abs(dz) + max(0, dy - h)
                if r <= 3 and not (dx == 0 and dz == 0 and dy <= h):
                    if abs(dx) == 2 and abs(dz) == 2:
                        continue
                    d.set(x + dx, dy, z + dz, FLEAVES if flowering and rnd.random() < 0.35 else LEAVES)
    d.set(x, h + 2, z, LEAVES)


def planter(d, x0, z0, x1, z1):
    d.fill(x0, 1, z0, x1, 1, z1, c("smooth_quartz"))
    rnd = random.Random(x0 * 7 + z0)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            d.set(x, 2, z, FLEAVES if rnd.random() < 0.45 else LEAVES)


# -------------------------------------------------------------------------------- gate

def design_gate():
    d = Design("gate", (17, 16, 9), (8, 1, 1))
    for x in range(17):
        for z in range(9):
            if 6 <= x <= 10:
                s = c("purple_concrete") if (x + z) % 2 else c("white_concrete")
            elif x in (5, 11):
                s = c("gold_block")
            else:
                s = c("smooth_quartz")
            d.set(x, 0, z, s)
    for tx in (0, 12):
        x0, x1 = tx, tx + 4
        for y in range(1, 11):
            for x in range(x0, x1 + 1):
                for z in range(2, 7):
                    edge_x, edge_z = x in (x0, x1), z in (2, 6)
                    if not (edge_x or edge_z):
                        continue
                    if edge_x and edge_z:
                        s = PILLAR
                    elif y == 4:
                        s = c("magenta_concrete")
                    elif y == 8:
                        s = c("cyan_concrete")
                    elif y == 1:
                        s = c("purple_concrete")
                    else:
                        s = c("white_concrete")
                    d.set(x, y, z, s)
        # ticket window on the front, round windows on the sides, a lamp above the window
        d.fill(x0 + 1, 2, 2, x1 - 1, 3, 2, c("light_blue_stained_glass"))
        d.fill(x0 + 1, 1, 1, x1 - 1, 1, 1, c("smooth_quartz"))
        d.fill(x0 + 1, 2, 1, x1 - 1, 2, 1, slab("smooth_quartz", "bottom"))
        d.set(x0 + 2, 6, 2, c("sea_lantern"))
        outer = x0 if tx == 0 else x1
        d.fill(outer, 6, 3, outer, 7, 5, c("magenta_stained_glass"))
        d.set(outer, 6, 4, c("sea_lantern"))
        # interior light
        d.set(x0 + 2, 9, 4, c("light[level=15,waterlogged=false]"))
        # roof: overhanging cap, two steps, gold spire, corner lanterns
        d.fill(x0 - (1 if tx == 0 else 0), 11, 1, x1 + (1 if tx == 12 else 0), 11, 7, c("purple_concrete"))
        d.fill(x0, 11, 2, x1, 11, 6, c("purple_concrete"))
        d.fill(x0 + 1, 12, 3, x1 - 1, 12, 5, c("magenta_concrete"))
        d.set(x0 + 2, 13, 4, c("gold_block"))
        d.set(x0 + 2, 14, 4, ROD)
        for (lx, lz) in ((x0, 2), (x1, 2), (x0, 6), (x1, 6)):
            d.set(lx, 12, lz, LANTERN)
    # the arch: lintel, rounded corners, gold trim, sign board, hanging lanterns, centre post
    d.fill(5, 9, 3, 11, 10, 5, c("white_concrete"))
    d.fill(5, 9, 3, 11, 9, 3, c("gold_block"))
    d.fill(5, 10, 3, 11, 10, 3, c("magenta_concrete"))
    d.fill(5, 9, 5, 11, 9, 5, c("gold_block"))
    for z in range(3, 6):
        d.set(5, 8, z, stairs("quartz", "west", "top"))
        d.set(11, 8, z, stairs("quartz", "east", "top"))
    d.fill(5, 11, 4, 11, 12, 4, c("purple_concrete"))
    d.fill(4, 11, 4, 4, 13, 4, c("gold_block"))
    d.fill(12, 11, 4, 12, 13, 4, c("gold_block"))
    d.fill(5, 13, 4, 11, 13, 4, c("gold_block"))
    for lx in (6, 10):
        d.set(lx, 8, 4, CHAIN)
        d.set(lx, 7, 4, LANTERN_H)
    d.fill(8, 1, 4, 8, 2, 4, PILLAR)
    d.set(8, 3, 4, c("sea_lantern"))
    # planters in front of the towers and flower pots by the booth
    planter(d, 0, 0, 4, 0)
    planter(d, 12, 0, 16, 0)
    d.set(4, 1, 7, c("smooth_quartz"))
    d.set(4, 2, 7, c("potted_red_tulip"))
    d.set(12, 1, 7, c("smooth_quartz"))
    d.set(12, 2, 7, c("potted_pink_tulip"))
    d.clear_box(5, 1, 0, 11, 7, 8)
    d.extra["queue"] = [8, 1, -3]
    d.extra["exit"] = [8, 1, 10]
    d.extra["anim"] = {"type": "gate", "pivot": [8.5, 14.6, 4.5], "sign": [8.5, 11.95, 3.98], "signWidth": 7.0}
    return d.write()


# -------------------------------------------------------------------------------- card slide

def design_slide():
    d = Design("slide", (13, 22, 29), (6, 1, 0))
    for x in range(13):
        for z in range(0, 10):
            d.set(x, 0, z, c("purple_concrete") if (x + z) % 2 else c("smooth_quartz"))
    # tower: a standing deck of cards
    for y in range(1, 17):
        for x in range(3, 10):
            for z in range(2, 9):
                ex, ez = x in (3, 9), z in (2, 8)
                if not (ex or ez):
                    continue
                if ex and ez:
                    s = PILLAR
                elif ez and z == 2:
                    s = None  # the card art below
                else:
                    s = c("white_concrete") if y % 2 else c("light_gray_concrete")
                    if y % 6 == 0:
                        s = c("red_concrete")
                    if y % 6 == 3:
                        s = c("blue_concrete")
                if s:
                    d.set(x, y, z, s)
    # the card back on the front (x 4..8, y 2..15): light-blue frame, red / white halves, black band, a button
    for x in range(4, 9):
        for y in range(1, 17):
            if y in (1, 16) or x in (4, 8) and y in (2, 15):
                s = c("light_blue_concrete")
            elif x in (4, 8):
                s = c("light_blue_concrete")
            elif y in (8, 9):
                s = c("black_concrete")
            elif y >= 10:
                s = c("red_concrete")
            else:
                s = c("white_concrete")
            d.set(x, y, 2, s)
    d.set(6, 8, 2, c("white_concrete"))
    d.set(6, 9, 2, c("white_concrete"))
    d.set(6, 15, 2, c("gold_block"))
    d.set(6, 3, 2, c("gold_block"))
    # the door the riders use and the stairs inside (light inside)
    d.set(5, 1, 2, None)
    d.set(5, 2, 2, None)
    d.clear_box(5, 1, 1, 5, 2, 3)
    d.set(6, 8, 5, c("light[level=15,waterlogged=false]"))
    # top deck with a roof on four posts
    d.fill(2, 17, 1, 10, 17, 8, slab("smooth_quartz"))
    for (px, pz) in ((2, 1), (10, 1), (2, 8), (10, 8)):
        d.fill(px, 18, pz, px, 19, pz, PILLAR)
        d.set(px, 18, pz, PILLAR)
    for x in range(2, 11):
        for z in range(1, 9):
            d.set(x, 20, z, c("red_concrete") if (x // 2 + z // 2) % 2 else c("white_concrete"))
    d.fill(5, 21, 4, 7, 21, 6, c("white_concrete"))
    d.set(6, 21, 5, c("gold_block"))
    d.set(4, 19, 5, c("sea_lantern"))
    d.set(8, 19, 5, c("sea_lantern"))
    # two chutes: 45 degrees from the top deck (y 16) down to the ground (z 24), glass walls, quartz supports
    lanes = ((4, 5, "cherry"), (7, 8, "warped"))
    for z in range(9, 25):
        y = 25 - z
        for (a, b, mat) in lanes:
            for x in (a, b):
                d.set(x, y, z, stairs(mat, "north"))
        for x in (3, 6, 9):
            d.set(x, y, z, c("smooth_quartz"))
            d.set(x, y + 1, z, c("white_stained_glass"))
            if z % 3 == 0 and y > 1:
                d.fill(x, 1, z, x, y - 1, z, PILLAR)
        d.clear_box(4, y + 1, z, 8, y + 2, z)
    for z in range(25, 28):
        for (a, b, mat) in lanes:
            for x in (a, b):
                d.set(x, 1, z, slab(mat))
        for x in (3, 6, 9):
            d.set(x, 1, z, c("smooth_quartz"))
        d.set(3, 0, z, c("smooth_quartz"))
        d.set(9, 0, z, c("smooth_quartz"))
        for x in range(4, 9):
            d.set(x, 0, z, c("smooth_quartz"))
    d.fill(3, 1, 28, 9, 1, 28, c("smooth_quartz"))
    d.set(3, 2, 28, LANTERN)
    d.set(9, 2, 28, LANTERN)
    # flower planters at the foot of the tower
    planter(d, 0, 2, 1, 8)
    planter(d, 11, 2, 12, 8)
    # sled paths (lane centre x = 5.0 / 8.0): wait on the deck, slide down, run out
    paths = []
    for lx in (5.0, 8.0):
        pts = [[lx, 17.5, 4.5], [lx, 17.5, 8.0]]
        for z in range(9, 25):
            pts.append([lx, (25 - z) + 1.0, z + 0.5])
        pts += [[lx, 1.5, 25.5], [lx, 1.5, 27.6]]
        paths.append(pts)
    d.extra["queue"] = [5, 1, -2]
    d.extra["exit"] = [6, 1, 29]
    d.extra["anim"] = {"type": "slide", "paths": paths, "sleds": 3}
    return d.write()


# -------------------------------------------------------------------------------- pack-opening roller coaster

def coaster_track():
    """Turtle walk of the closed track. Returns [(x, level, z, kind, dir)] where kind is flat / up / down / lift."""
    dirs = {"E": (1, 0), "W": (-1, 0), "S": (0, 1), "N": (0, -1)}
    segs = [("E", 16, 0), ("S", 2, 0), ("S", 19, 2), ("W", 2, 0), ("W", 19, -1), ("N", 2, 0), ("N", 4, 1), ("N", 1, 0),
            ("N", 4, -1), ("N", 3, 0), ("N", 3, 1), ("N", 1, 0), ("N", 3, -1), ("E", 5, 0)]
    x, lvl, z = 12, 1, 5
    cells = [(x, lvl, z, "flat", "E")]
    for (dn, n, dy) in segs:
        dx, dz = dirs[dn]
        for i in range(n):
            x, z = x + dx, z + dz
            if dy == 0:
                cells.append((x, lvl, z, "flat", dn))
            elif dy > 0:  # up (2 = lift): stair at the current level, level + 1 after it
                cells.append((x, lvl, z, "lift" if dy == 2 else "up", dn))
                lvl += 1
            else:
                lvl -= 1
                cells.append((x, lvl, z, "down", dn))
    if (cells[-1][0], cells[-1][2]) == (12, 5):
        cells.pop()  # back at the start
    assert (x, z) == (12, 5) and lvl == 1, (x, z, lvl)
    return cells


OPP = {"E": "west", "W": "east", "N": "south", "S": "north"}
FACE = {"E": "east", "W": "west", "N": "north", "S": "south"}


def design_coaster():
    d = Design("coaster", (33, 26, 31), (13, 1, 0))
    cells = coaster_track()
    # front plaza
    for x in range(9, 24):
        for z in range(0, 2):
            d.set(x, 0, z, c("purple_concrete") if (x + z) % 2 else c("smooth_quartz"))
    # garden floor inside the loop (left as the natural ground) with paths and flowers
    rnd = random.Random(4417)
    for x in range(8, 28):
        for z in range(9, 26):
            if (x - 17) ** 2 / 64 + (z - 16) ** 2 / 36 <= 1:
                d.set(x, 0, z, c("moss_block"))
    tree(d, 11, 12, 4)
    tree(d, 24, 21, 5)
    tree(d, 23, 11, 4)
    tree(d, 11, 22, 4, flowering=False)
    for _ in range(26):
        x, z = rnd.randrange(9, 27), rnd.randrange(10, 25)
        if (x, 1, z) not in d.blocks and abs(x - 17) > 2:
            d.set(x, 1, z, c(rnd.choice(("potted_allium", "potted_blue_orchid", "potted_oxeye_daisy", "potted_cornflower"))))
    # the giant standing card in the garden (3 x 5, purple frame, holo face)
    for x in range(16, 19):
        for y in range(1, 7):
            edge = x in (16, 18) or y in (1, 6)
            d.set(x, y, 16, c("purple_concrete") if edge else (c("cyan_concrete") if y % 2 else c("magenta_concrete")))
    d.set(17, 4, 16, c("gold_block"))
    d.set(17, 0, 16, c("gold_block"))
    # the station: a giant booster pack standing upright (x 11..21, z 1..8)
    for x in range(11, 22):
        for z in range(1, 9):
            d.set(x, 0, z, c("smooth_quartz"))
    for y in range(1, 11):
        for x in range(11, 22):
            for z in range(1, 9):
                ex, ez = x in (11, 21), z in (1, 8)
                if not (ex or ez):
                    continue
                if z == 1:  # wrapper art
                    t = (y - 1) / 9
                    s = c("magenta_concrete") if y <= 3 else c("purple_concrete") if y <= 6 else c("blue_concrete")
                    dist = abs(x - 16) + abs(y - 6)
                    if dist <= 1:
                        s = c("gold_block")
                    elif dist <= 2:
                        s = c("yellow_concrete")
                    elif dist == 3 and (x - 16 == 0 or y - 6 == 0):
                        s = c("orange_concrete")
                    if y == 9:
                        s = c("white_concrete") if 12 <= x <= 20 else c("gold_block")
                    if x in (11, 21):
                        s = c("light_gray_concrete")
                elif z == 8:
                    s = c("light_gray_concrete") if y % 3 else c("white_concrete")
                else:
                    s = c("purple_concrete") if y not in (4, 8) else c("magenta_concrete")
                d.set(x, y, z, s)
    # crimped foil top and the cards bursting out of the torn pack
    for x in range(11, 22):
        for z in range(1, 9):
            if x in (11, 21) or z in (1, 8):
                d.set(x, 11, z, c("iron_block"))
                if (x + z) % 2 == 0:
                    d.set(x, 12, z, c("iron_block"))
    d.fill(12, 10, 2, 20, 10, 7, c("white_concrete"))
    for i, (x, z, h, col) in enumerate(((13, 4, 4, "red"), (15, 3, 5, "blue"), (17, 5, 6, "yellow"), (19, 4, 4, "lime"))):
        for y in range(11, 11 + h):
            d.set(x, y, z, c(f"{col}_concrete") if y in (11, 10 + h) else c("white_concrete"))
            d.set(x + 1, y, z, c(f"{col}_concrete") if y in (11, 10 + h) else c("white_concrete"))
        d.set(x, 10 + h - 1, z, c(f"{col}_concrete"))
    # station openings: the door in the art, the track tunnels on both sides, inside lights and platform
    d.clear_box(15, 1, 1, 17, 3, 1)
    for (x, y, z) in list(d.blocks):
        if 15 <= x <= 17 and 1 <= y <= 3 and z == 1:
            del d.blocks[(x, y, z)]
    for wx in (11, 21):
        for y in range(1, 4):
            for z in range(4, 7):
                d.blocks.pop((wx, y, z), None)
        d.clear_box(wx, 1, 4, wx, 3, 6)
    d.clear_box(12, 1, 2, 20, 9, 7)
    d.fill(12, 1, 2, 20, 1, 3, slab("smooth_quartz"))
    for x in (13, 16, 19):
        d.set(x, 9, 4, c("sea_lantern"))
    # the track
    track = set()
    for (x, lvl, z, kind, dn) in cells:
        track.add((x, z))
        if kind == "flat":
            s = slab("purpur")
        elif kind == "lift":
            s = f"minecraft:waxed_cut_copper_stairs[facing={FACE[dn]},half=bottom,shape=straight,waterlogged=false]"
        elif kind == "up":
            s = stairs("purpur", FACE[dn])
        else:
            s = stairs("purpur", OPP[dn])
        d.set(x, lvl, z, s)
        d.clear_box(x, lvl + 1, z, x, lvl + 2, z)
    for i, (x, lvl, z, kind, dn) in enumerate(cells):
        if lvl >= 2 and (i % 3 == 0 or (kind == "lift" and i % 2 == 0)):
            d.fill(x, 1, z, x, lvl - 1, z, PILLAR)
            d.set(x, 0, z, c("smooth_quartz"))
    # lamp posts along the drop and the queue line
    for (x, z) in ((6, 27), (6, 4), (29, 4), (29, 27)):
        if (x, z) not in track:
            d.set(x, 0, z, c("smooth_quartz"))
            d.set(x, 1, z, "tcgshop:park_lamp[half=lower]")
            d.set(x, 2, z, "tcgshop:park_lamp[half=upper]")
    # car path: cell centres at the track surface (flat L + 0.5, ramp centre L + 1)
    pts, lift = [], []
    for i, (x, lvl, z, kind, dn) in enumerate(cells):
        y = lvl + 0.5 if kind == "flat" else lvl + 1.0
        pts.append([x + 0.5, round(y, 3), z + 0.5])
        if kind == "lift":
            lift.append(i)
    d.extra["queue"] = [16, 1, -2]
    d.extra["exit"] = [9, 1, 0]
    d.extra["anim"] = {"type": "coaster", "path": pts, "lift": [min(lift), max(lift)], "station": [0, 8],
                       "trains": 2, "cars": 3}
    return d.write()


# -------------------------------------------------------------------------------- booster Ferris wheel

def raster_line(d, x0, y0, x1, y1, z, s):
    n = int(max(abs(x1 - x0), abs(y1 - y0)) * 3) + 1
    for i in range(n + 1):
        t = i / n
        d.set(int(math.floor(x0 + (x1 - x0) * t)), int(math.floor(y0 + (y1 - y0) * t)), z, s)


def design_wheel():
    d = Design("wheel", (27, 29, 10), (13, 1, 0))
    hx, hy = 13.5, 15.5
    R = 11.0
    # plaza with a cyan / magenta ring
    for x in range(2, 25):
        for z in range(0, 10):
            dd = math.hypot(x + 0.5 - hx, (z + 0.5 - 4.5) * 2.2)
            s = c("smooth_quartz")
            if 9.0 <= dd < 10.2:
                s = c("cyan_concrete")
            elif 10.2 <= dd < 11.2:
                s = c("magenta_concrete")
            d.set(x, 0, z, s)
    # boarding deck under the wheel's lowest point
    d.fill(10, 1, 2, 17, 1, 7, c("smooth_quartz"))
    d.fill(10, 2, 2, 17, 2, 7, slab("smooth_quartz"))
    for x in range(11, 17):
        d.set(x, 1, 1, stairs("quartz", "south"))
    for (px, pz) in ((10, 2), (17, 2), (10, 7), (17, 7)):
        d.set(px, 3, pz, LANTERN)
    # A-frames at z = 1 and z = 8 with a cross brace, gold feet and a gold axle
    for z in (1, 8):
        raster_line(d, 6.5, 1.0, 13.0, 15.0, z, c("white_concrete"))
        raster_line(d, 20.5, 1.0, 14.0, 15.0, z, c("white_concrete"))
        for x in range(9, 19):
            d.set(x, 8, z, c("light_blue_concrete") if 9 < x < 18 else c("white_concrete"))
        d.fill(5, 0, z, 7, 0, z, c("gold_block"))
        d.fill(19, 0, z, 21, 0, z, c("gold_block"))
        d.set(6, 1, z, c("white_concrete"))
        d.set(20, 1, z, c("white_concrete"))
        d.set(13, 15, z, c("gold_block"))
        d.set(13, 16, z, c("sea_lantern"))
    d.fill(13, 15, 2, 13, 15, 7, c("gold_block"))
    # the turning wheel (drawn by the renderer, not placed): rims, spokes, inner ring and lamps
    lamps = ("pearlescent_froglight[axis=y]", "verdant_froglight[axis=y]", "ochre_froglight[axis=y]")
    for z in (3, 6):
        for x in range(0, 27):
            for y in range(2, 29):
                cx, cy = x + 0.5, y + 0.5
                r = math.hypot(cx - hx, cy - hy)
                a = math.degrees(math.atan2(cy - hy, cx - hx)) % 360
                if abs(r - R) < 0.56:
                    k = round(a / 15)
                    d.move(x, y, z, c(lamps[k % 3]) if abs(a - k * 15) < 3.4 else c("white_concrete"))
                elif abs(r - 5.0) < 0.5:
                    d.move(x, y, z, c("light_blue_concrete"))
        for k in range(8):
            a = math.radians(k * 45 + 22.5)
            for i in range(16, 104):
                rr = i / 10
                x, y = int(math.floor(hx + math.cos(a) * rr)), int(math.floor(hy + math.sin(a) * rr))
                if (x, y) != (13, 15):
                    d.move(x, y, z, c("white_concrete") if rr > 5.4 or rr < 4.6 else c("light_blue_concrete"))
    for x in range(0, 27):
        for y in range(2, 29):
            for z in range(2, 8):
                if math.hypot(x + 0.5 - hx, y + 0.5 - hy) <= R + 1.6 and y >= 3:
                    d.clear_box(x, y, z, x, y, z)
    d.extra["queue"] = [13, 1, -2]
    d.extra["exit"] = [16, 1, -1]
    d.extra["anim"] = {"type": "wheel", "pivot": [hx, hy, 5.0], "radius": R, "gondolas": 12, "light": lamps}
    return d.write()


# -------------------------------------------------------------------------------- holo-foil carousel

def design_carousel():
    d = Design("carousel", (19, 15, 21), (9, 1, 0))
    cx, cz = 9.5, 10.5
    gold_ring = lambda x, z, dd, a: (c("gold_block") if 8.6 <= dd < 9.4 else c("smooth_quartz") if dd < 8.6
                                    else c("purple_concrete") if (int((math.degrees(a) + 360) // 15)) % 2 else c("white_concrete"))
    floor_disc(d, cx, cz, 10.4, gold_ring)
    for x in range(7, 12):
        for z in range(0, 2):
            d.set(x, 0, z, c("purple_concrete") if (x + z) % 2 else c("white_concrete"))

    def platform(x, z, dd, a):
        if dd > 7.6:
            return None
        if dd > 7.0:
            return c("gold_block")
        sector = int((math.degrees(a) + 360) // 30) % 2
        return slab("smooth_quartz") if sector else slab("purpur")
    floor_disc(d, cx, cz, 7.6, platform, y=1)
    # centre column
    for y in range(1, 9):
        d.set(9, y, 10, c("gold_block") if y % 3 == 1 else PILLAR)
    d.set(9, 5, 10, c("sea_lantern"))
    # canopy: three striped rings, a lantern fringe and a gold finial
    rings = ((9, 5.0, 8.6, "magenta_concrete"), (10, 2.6, 5.0, "pink_concrete"), (11, 1.0, 2.6, "cyan_concrete"))
    for (y, r0, r1, col) in rings:
        def pick(x, z, dd, a, r0=r0, r1=r1, col=col):
            if r0 <= dd < r1 or (r0 <= 1.0 and dd < r1):
                sector = int((math.degrees(a) + 360) // 30) % 2
                return c(col) if sector else c("white_concrete")
            return None
        floor_disc(d, cx, cz, r1, pick, y=y)
    d.set(9, 12, 10, c("gold_block"))
    d.set(9, 13, 10, ROD)

    def fringe(x, z, dd, a):
        if 7.6 <= dd < 8.6:
            deg = (math.degrees(a) + 360) % 360
            if abs(deg / 30 - round(deg / 30)) < 0.12:
                return c("sea_lantern")
            return c("yellow_concrete") if int(deg // 10) % 2 else c("gold_block")
        return None
    floor_disc(d, cx, cz, 8.6, fringe, y=8)
    d.set(9, 7, 13, c("light[level=15,waterlogged=false]"))
    d.set(9, 7, 7, c("light[level=15,waterlogged=false]"))
    for x in range(0, 19):
        for z in range(0, 21):
            if 1.2 < math.hypot(x + 0.5 - cx, z + 0.5 - cz) <= 7.4:
                d.clear_box(x, 2, z, x, 7, z)
    d.extra["queue"] = [9, 1, -2]
    d.extra["exit"] = [12, 1, 0]
    d.extra["anim"] = {"type": "carousel", "pivot": [cx, 1.5, cz], "rings": [[5.9, 8, 9], [3.6, 6, 10]]}
    return d.write()


# -------------------------------------------------------------------------------- food stand / souvenir shop

def stand(ident, wall, stripe_a, stripe_b, trim, inside):
    d = Design(ident, (7, 9, 7), (3, 1, 0))
    for x in range(7):
        for z in range(7):
            d.set(x, 0, z, c("smooth_quartz") if (x + z) % 2 else c(f"{trim}_concrete") if ident == "food" else c("purple_concrete"))
    # back and side walls, front counter, corner posts
    for y in range(1, 4):
        for x in range(1, 6):
            d.set(x, y, 5, c(f"{wall}"))
        for z in range(1, 6):
            d.set(1, y, z, c(f"{wall}"))
            d.set(5, y, z, c(f"{wall}"))
    for x in (1, 2, 4, 5):
        d.set(x, 1, 1, c(f"{stripe_a}_concrete"))
        d.set(x, 2, 1, slab("smooth_quartz", "top"))
    d.set(3, 2, 1, slab("smooth_quartz", "top"))
    for (px, pz) in ((1, 1), (5, 1), (1, 5), (5, 5)):
        d.fill(px, 1, pz, px, 4, pz, PILLAR)
    # awning: stripes, a front lip, a slab roof
    for x in range(0, 7):
        s = c(f"{stripe_a}_concrete") if x % 2 else c(f"{stripe_b}_concrete")
        for z in range(1, 6):
            d.set(x, 5, z, s)
        d.set(x, 4, 0, slab("smooth_quartz", "top") if x % 2 == 0 else slab("red_nether_brick" if ident == "food" else "purpur", "top"))
        d.set(x, 5, 0, s)
    d.fill(1, 6, 1, 5, 6, 5, slab("smooth_quartz"))
    d.fill(2, 6, 2, 4, 6, 4, c("gold_block"))
    d.set(3, 4, 3, c("light[level=15,waterlogged=false]"))
    for (x, y, z, s) in inside:
        d.set(x, y, z, s)
    d.extra["queue"] = [3, 1, -2]
    d.extra["exit"] = [5, 1, -2]
    d.extra["anim"] = {"type": "stand", "pivot": [3.5, 7.6, 3.5]}
    return d.write()


def design_food():
    inside = [(2, 1, 4, c("smoker[facing=north,lit=true]")), (4, 1, 4, c("barrel[facing=up,open=false]")),
              (3, 1, 4, c("barrel[facing=north,open=false]")), (2, 2, 4, c("potted_red_mushroom")),
              (4, 2, 4, c("potted_bamboo")), (3, 3, 4, c("sea_lantern")),
              # two little tables with chairs at the sides
              (0, 1, 3, c("oak_fence")), (0, 2, 3, c("oak_pressure_plate")), (6, 1, 3, c("oak_fence")), (6, 2, 3, c("oak_pressure_plate"))]
    return stand("food", "white_concrete", "red", "white", "red", inside)


def design_souvenir():
    inside = [(2, 1, 4, c("bookshelf")), (3, 1, 4, c("bookshelf")), (4, 1, 4, c("bookshelf")),
              (2, 2, 4, c("decorated_pot[cracked=false,facing=north,waterlogged=false]")), (4, 2, 4, c("decorated_pot[cracked=false,facing=north,waterlogged=false]")),
              (3, 2, 4, c("amethyst_cluster[facing=up,waterlogged=false]")), (3, 3, 4, c("sea_lantern")),
              (0, 1, 2, c("barrel[facing=up,open=false]")), (6, 1, 2, c("barrel[facing=up,open=false]")),
              (0, 2, 2, c("potted_allium")), (6, 2, 2, c("potted_blue_orchid"))]
    return stand("souvenir", "white_concrete", "purple", "yellow", "purple", inside)


# ====================================================================================== textures

def noise_img(base, seed, amp=0.06, w=16, h=16):
    rnd = random.Random(seed)
    img = Img(w, h)
    for y in range(h):
        for x in range(w):
            img.set(x, y, shade(base, 1 + (rnd.random() - 0.5) * 2 * amp))
    return img


def tex_booth():
    # painted wood panels (cream with gold trim) for the booth body
    img = noise_img((238, 228, 206), 7101, 0.04)
    for y in range(16):
        for x in range(16):
            if x % 4 == 0:
                img.set(x, y, shade(img.get(x, y), 0.86))
            if y in (0, 15):
                img.set(x, y, (214, 168, 52))
            if y in (1, 14):
                img.set(x, y, (246, 210, 104))
    write_png(A / "textures" / "block" / "park_booth.png", img)
    # roof stripes purple / white with a gold band
    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            col = (122, 58, 196) if (x // 4) % 2 == 0 else (246, 244, 250)
            img.set(x, y, shade(col, 0.94 + 0.06 * math.cos(y / 16 * math.pi)))
            if y >= 14:
                img.set(x, y, (232, 186, 64))
    write_png(A / "textures" / "block" / "park_roof.png", img)
    # window glass: pale cyan, a reflection streak, a thin frame
    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            a = 120
            col = (176, 228, 246)
            if (x - y) % 11 in (0, 1):
                col, a = (240, 252, 255), 180
            if x in (0, 15) or y in (0, 15):
                col, a = (214, 168, 52), 255
            img.set(x, y, col, a)
    write_png(A / "textures" / "block" / "park_glass.png", img)
    # gold
    img = noise_img((236, 190, 62), 7102, 0.05)
    for x in range(16):
        img.set(x, 0, (255, 232, 140))
    write_png(A / "textures" / "block" / "park_gold.png", img)


PICTO = {
    # 12x12 pictograms ('#' = main colour, '+' = accent)
    "gate": ["............", "..##....##..", "..##.++.##..", "..########..", "..#.++++.#..", "..#.+..+.#..",
             "..#.+..+.#..", "..#.+..+.#..", "..#......#..", "..#......#..", ".####..####.", "............"],
    "slide": ["............", ".##.........", ".##+........", ".##.+.......", ".##..+......", ".##...+.....",
              ".##....+....", ".##.....+...", ".##......+..", ".##.......++", ".##.........", "............"],
    "coaster": ["............", "......#.....", ".....#.#....", "....#...#...", "...#.....#..", "..#.......#.",
                ".#.........#", "#...+++.....", "...+++++....", "...+.+.+....", "............", "............"],
    "wheel": ["....####....", "..##....##..", ".#..+..+..#.", ".#...++...#.", "#...+##+...#", "#...+##+...#",
              ".#...++...#.", ".#..+..+..#.", "..##....##..", "....####....", "...#....#...", "..##....##.."],
    "carousel": [".....##.....", "....####....", "..########..", ".##########.", "..+..+..+...", "..+..+..+...",
                 ".##.+#.+##..", "..+..+..+...", "..+..+..+...", ".##########.", "............", "............"],
    "food": ["............", "....+..+....", "...+..+.....", "....+..+....", "............", ".##########.",
             "#++++++++++#", "############", "#++++++++++#", ".##########.", "............", "............"],
    "souvenir": ["............", "...######...", "..#++++++#..", "..#+####+#..", "..#+#..#+#..", "..#+####+#..",
                 "..#+....+#..", "..#+.##.+#..", "..#+....+#..", "..#++++++#..", "...######...", "............"],
}
SIGN_COL = {"gate": ((255, 214, 92), (255, 255, 255)), "slide": ((255, 134, 196), (120, 232, 240)),
            "coaster": ((255, 255, 255), (255, 214, 92)), "wheel": ((140, 220, 255), (255, 214, 92)),
            "carousel": ((255, 150, 220), (255, 230, 120)), "food": ((255, 120, 90), (255, 220, 120)),
            "souvenir": ((255, 214, 92), (200, 160, 255))}


def tex_signs():
    for k in KINDS:
        img = Img(16, 16)
        for y in range(16):
            for x in range(16):
                img.set(x, y, mix((86, 40, 150), (40, 20, 88), y / 15))
                if x in (0, 15) or y in (0, 15):
                    img.set(x, y, (236, 190, 62))
        main, acc = SIGN_COL[k]
        for j, row in enumerate(PICTO[k]):
            for i, ch in enumerate(row):
                if ch == "#":
                    img.set(2 + i, 2 + j, main)
                elif ch == "+":
                    img.set(2 + i, 2 + j, acc)
        write_png(A / "textures" / "block" / f"park_sign_{k}.png", img)


def tex_path():
    rnd = random.Random(7201)
    img = Img(16, 16)
    tones = ((196, 170, 140), (210, 186, 156), (182, 156, 128), (204, 176, 150))
    for by in range(0, 16, 4):
        off = 2 if (by // 4) % 2 else 0
        for bx in range(-2, 18, 4):
            t = tones[rnd.randrange(4)]
            for y in range(by, by + 4):
                for x in range(bx + off, bx + off + 4):
                    if 0 <= x < 16:
                        edge = y == by or x == bx + off
                        img.set(x, y, shade(t, 0.72 if edge else 0.96 + rnd.random() * 0.08))
    # small inlaid card-suit gems
    for (x, y, col) in ((5, 5, (196, 60, 200)), (12, 10, (60, 196, 210)), (2, 13, (236, 190, 62))):
        img.set(x, y, col)
        img.set(x + 1, y, shade(col, 0.8))
    write_png(A / "textures" / "block" / "park_path_top.png", img)
    side = noise_img((150, 126, 100), 7202, 0.08)
    for x in range(16):
        for y in range(0, 3):
            side.set(x, y, img.get(x, y + 3))
    write_png(A / "textures" / "block" / "park_path_side.png", side)


def tex_lamp():
    img = noise_img((44, 58, 52), 7301, 0.06)
    for y in range(16):
        img.set(5, y, (70, 92, 82))
    write_png(A / "textures" / "block" / "park_lamp_metal.png", img)
    glass = Img(16, 16)
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5) / 10.6
            glass.set(x, y, mix((255, 250, 214), (255, 196, 92), d))
    write_png(A / "textures" / "block" / "park_lamp_glass.png", glass)


def tex_parts():
    # booster wrapper faces of the gondolas / cars: gradient, crimped silver ends, a starburst
    themes = (((226, 58, 58), (255, 160, 60)), ((46, 110, 226), (90, 210, 255)), ((46, 160, 82), (176, 232, 96)),
              ((236, 184, 40), (255, 240, 130)))
    for i, (a, b) in enumerate(themes):
        img = Img(16, 16)
        for y in range(16):
            for x in range(16):
                img.set(x, y, mix(a, b, y / 15))
                if y in (0, 15) or (y in (1, 14) and x % 2 == 0):
                    img.set(x, y, (200, 206, 216))
        for y in range(16):
            for x in range(16):
                dd = abs(x - 7.5) + abs(y - 7.5)
                if dd < 3:
                    img.set(x, y, (255, 246, 190))
                elif dd < 4.2 and (x == 7 or x == 8 or y == 7 or y == 8):
                    img.set(x, y, (255, 255, 255))
        write_png(A / "textures" / "block" / f"park_pack_{i}.png", img)
    # card back (gate card back, sleds): blue frame, red / white halves, black band
    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            col = (60, 110, 220) if x in (0, 1, 14, 15) or y in (0, 1, 14, 15) else (220, 40, 46) if y < 7 else (20, 20, 26) if y < 9 else (246, 246, 246)
            img.set(x, y, col)
    for (x, y) in ((7, 7), (8, 7), (7, 8), (8, 8)):
        img.set(x, y, (246, 246, 246))
    write_png(A / "textures" / "block" / "park_card_back.png", img)
    # holo foil: rainbow diagonals with sparkles (tinted again by the renderer)
    rnd = random.Random(7401)
    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            col = hsv((x + y) / 22.0, 0.55, 1.0)
            if rnd.random() < 0.05:
                col = (255, 255, 255)
            img.set(x, y, col)
    for x in range(16):
        img.set(x, 0, (236, 190, 62))
        img.set(x, 15, (236, 190, 62))
    for y in range(16):
        img.set(0, y, (236, 190, 62))
        img.set(15, y, (236, 190, 62))
    write_png(A / "textures" / "block" / "park_holo.png", img)
    # rider: shirt colours, skin tone, hair
    img = Img(16, 16)
    cols = ((231, 76, 60), (52, 152, 219), (46, 204, 113), (241, 196, 15))
    for y in range(16):
        for x in range(16):
            if y < 4:
                img.set(x, y, (92, 60, 36) if (x // 4) % 2 else (40, 30, 24))
            elif y < 8:
                img.set(x, y, (240, 200, 168) if (x // 4) % 2 else (196, 140, 104))
            else:
                img.set(x, y, cols[(x // 4) % 4])
    write_png(A / "textures" / "block" / "park_rider.png", img)
    # car / sled metal
    img = noise_img((210, 214, 224), 7402, 0.05)
    for x in range(16):
        img.set(x, 7, (150, 156, 170))
    write_png(A / "textures" / "block" / "park_metal.png", img)


# ====================================================================================== models

DISPLAY = {"gui": {"rotation": [30, 225, 0], "translation": [0, -2, 0], "scale": [0.48, 0.48, 0.48]},
           "ground": {"translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
           "fixed": {"translation": [0, -2, 0], "scale": [0.45, 0.45, 0.45]},
           "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.3, 0.3, 0.3]},
           "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.32, 0.32, 0.32]},
           "firstperson_lefthand": {"rotation": [0, 225, 0], "scale": [0.32, 0.32, 0.32]}}
ALL = ("north", "south", "east", "west", "up", "down")


def box(frm, to, t, faces=ALL, emissive=False, uv=None, rot=None):
    e = {"from": [round(v, 3) for v in frm], "to": [round(v, 3) for v in to], "faces": {}}
    for f in faces:
        fe = {"texture": f"#{t}"}
        if uv and f in uv:
            fe["uv"] = uv[f]
        e["faces"][f] = fe
    if emissive:
        e["shade"] = False
    if rot:
        e["rotation"] = rot
    return e


def model(path, textures, els, display=None, parent="block/block"):
    for e in els:  # holo foil faces are tinted by the renderer (the colour shifts over time)
        for fe in e["faces"].values():
            if fe["texture"] == "#h":
                fe["tintindex"] = 0
    t = dict(textures)
    t.setdefault("particle", next(iter(textures.values())))
    write_json(A / "models" / "block" / f"{path}.json", {"parent": parent, "textures": t, "elements": els, "display": display or DISPLAY})


def tex(name):
    return f"{NS}:block/{name}"


def booth_models():
    """A ticket booth: base, counter, glass window on the front (north = towards the player for facing south), a
    striped roof with a gold crest and an illuminated sign pictogram on the front and back."""
    for k in KINDS:
        name = f"park_{k}"
        els = [
            box([1, 0, 1], [15, 2, 15], "g"),
            box([2, 2, 2], [14, 13, 14], "b"),
            box([1, 7, 0.5], [15, 8, 3], "g"),  # counter
            box([3, 8, 1.6], [13, 13, 2.2], "w", ("north", "south")),
            box([1.5, 13, 1.5], [14.5, 14, 14.5], "g"),
            box([0.5, 14, 0.5], [15.5, 16, 15.5], "r"),
            box([2, 16, 2], [14, 17.5, 14], "r"),
            box([3.5, 17.5, 7.2], [12.5, 26.5, 8.8], "s", ("north", "south"), emissive=True,
                uv={"north": [0, 0, 16, 16], "south": [0, 0, 16, 16]}),
            box([3.5, 17.5, 7.2], [12.5, 26.5, 8.8], "g", ("east", "west", "up")),
            box([7.2, 26.5, 7.2], [8.8, 28, 8.8], "g"),
        ]
        model(name, {"b": tex("park_booth"), "g": tex("park_gold"), "w": tex("park_glass"), "r": tex("park_roof"),
                     "s": tex(f"park_sign_{k}")}, els)
        rot = {"south": 0, "west": 90, "north": 180, "east": 270}
        variants = {}
        for f, y in rot.items():
            v = {"model": f"{NS}:block/{name}"}
            if y:
                v["y"] = y
            variants[f"facing={f}"] = v
        write_json(A / "blockstates" / f"{name}.json", {"variants": variants})
        write_json(A / "models" / "item" / f"{name}.json", {"parent": f"{NS}:block/{name}"})


def path_models():
    write_json(A / "models" / "block" / "park_path.json", {"parent": "minecraft:block/cube_bottom_top", "textures": {
        "top": tex("park_path_top"), "bottom": tex("park_path_side"), "side": tex("park_path_side")}})
    write_json(A / "blockstates" / "park_path.json", {"variants": {"": {"model": f"{NS}:block/park_path"}}})
    write_json(A / "models" / "item" / "park_path.json", {"parent": f"{NS}:block/park_path"})
    write_json(D / NS / "loot_table" / "blocks" / "park_path.json", {
        "type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{NS}:park_path"}],
                                              "conditions": [{"condition": "minecraft:survives_explosion"}]}]})


def lamp_models():
    t = {"m": tex("park_lamp_metal"), "g": tex("park_lamp_glass"), "o": tex("park_gold")}
    lower = [box([4, 0, 4], [12, 2, 12], "m"), box([5, 2, 5], [11, 3, 11], "o"), box([6.5, 3, 6.5], [9.5, 16, 9.5], "m"),
             box([6, 9, 6], [10, 10, 10], "o")]
    upper = [box([6.5, 0, 6.5], [9.5, 7, 9.5], "m"), box([5, 7, 5], [11, 8, 11], "o"),
             box([5.5, 8, 5.5], [10.5, 13, 10.5], "g", emissive=True), box([4.5, 13, 4.5], [11.5, 14, 11.5], "m"),
             box([5.5, 14, 5.5], [10.5, 15, 10.5], "m"), box([7, 15, 7], [9, 16, 9], "o")]
    # twin arms with small globes
    upper += [box([1, 5, 7], [6.5, 6, 9], "m"), box([9.5, 5, 7], [15, 6, 9], "m"),
              box([0.5, 3, 6.5], [3.5, 5, 9.5], "g", emissive=True), box([12.5, 3, 6.5], [15.5, 5, 9.5], "g", emissive=True)]
    model("park_lamp_lower", t, lower)
    model("park_lamp_upper", t, upper)
    item = [dict(e) for e in lower] + [{**e, "from": [e["from"][0], e["from"][1] + 16, e["from"][2]],
                                        "to": [e["to"][0], e["to"][1] + 16, e["to"][2]]} for e in upper]
    model("park_lamp_item", t, item, {**DISPLAY, "gui": {"rotation": [30, 225, 0], "translation": [0, -4, 0], "scale": [0.42, 0.42, 0.42]}})
    write_json(A / "blockstates" / "park_lamp.json", {"variants": {
        "half=lower": {"model": f"{NS}:block/park_lamp_lower"}, "half=upper": {"model": f"{NS}:block/park_lamp_upper"}}})
    write_json(A / "models" / "item" / "park_lamp.json", {"parent": f"{NS}:block/park_lamp_item"})
    write_json(D / NS / "loot_table" / "blocks" / "park_lamp.json", {
        "type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{NS}:park_lamp"}],
                                              "conditions": [{"condition": "minecraft:survives_explosion"},
                                                             {"condition": "minecraft:block_state_property", "block": f"{NS}:park_lamp",
                                                              "properties": {"half": "lower"}}]}]})


def part_models():
    """Moving parts (loaded as extra models, drawn by ParkCoreRenderer). Origin conventions are in the renderer."""
    # Ferris gondola: hangs from its pivot at the top centre (8, 32, 8): hanger, roof, a booster-pack cabin
    for i in range(4):
        t = {"p": tex(f"park_pack_{i}"), "m": tex("park_metal"), "o": tex("park_gold"), "w": tex("park_glass")}
        els = [box([7, 26, 7], [9, 32, 9], "m"), box([2, 24, 2], [14, 26, 14], "o"),
               box([1, 4, 2.5], [15, 24, 13.5], "p", ("north", "south"), uv={"north": [0, 0, 16, 16], "south": [0, 0, 16, 16]}),
               box([1, 4, 2.5], [15, 24, 13.5], "m", ("east", "west", "up", "down")),
               box([0.6, 12, 3.5], [15.4, 20, 12.5], "w", ("east", "west")),
               box([2, 2, 3], [14, 4, 13], "o")]
        model(f"park/wheel_gondola_{i}", t, els)
    # coaster car: origin bottom centre (8, 0, 8), front = +z (south); a pack-shaped car with a lap bar
    t = {"p": tex("park_pack_0"), "q": tex("park_pack_3"), "m": tex("park_metal"), "o": tex("park_gold")}
    els = [box([1, 0, 0], [15, 2, 16], "m"), box([0, 2, 0], [16, 10, 3], "q"), box([0, 2, 13], [16, 12, 16], "p"),
           box([0, 2, 3], [2, 9, 13], "p"), box([14, 2, 3], [16, 9, 13], "p"), box([2, 2, 3], [14, 4, 13], "m"),
           box([2, 9, 9], [14, 10, 10], "o"), box([3, 0.5, -1], [13, 1.5, 0], "o"), box([3, 0.5, 16], [13, 1.5, 17], "o")]
    model("park/coaster_car", t, els)
    # riders (two people, arms up): drawn in cars / gondolas / sleds when the ride has riders
    t = {"r": tex("park_rider")}
    els = []
    for dx in (3, 9):
        els += [box([dx, 4, 5], [dx + 4, 10, 8], "r", uv={f: [0, 8, 4, 14] for f in ALL}),
                box([dx + 0.5, 10, 5], [dx + 3.5, 13, 8], "r", uv={f: [4, 4, 7, 7] for f in ALL}),
                box([dx + 0.5, 13, 5], [dx + 3.5, 14, 8], "r", uv={f: [4, 0, 7, 1] for f in ALL}),
                box([dx - 0.5, 9, 6], [dx + 0.5, 15, 7], "r", uv={f: [8, 8, 9, 14] for f in ALL}),
                box([dx + 3.5, 9, 6], [dx + 4.5, 15, 7], "r", uv={f: [12, 8, 13, 14] for f in ALL})]
    model("park/riders", t, els)
    # slide sleds: origin bottom centre, a card-shaped mat with a curled front
    for i, ptex in enumerate(("park_pack_0", "park_pack_1")):
        t = {"p": tex(ptex), "c": tex("park_card_back"), "m": tex("park_metal")}
        els = [box([1, 0, 0], [15, 1.5, 16], "c", ("up", "down"), uv={"up": [0, 0, 16, 16], "down": [0, 0, 16, 16]}),
               box([1, 0, 0], [15, 1.5, 16], "p", ("north", "south", "east", "west")),
               box([1, 1.5, 14], [15, 5, 16], "p"), box([2, 1.5, 1], [14, 3, 2], "m")]
        model(f"park/slide_sled_{i}", t, els)
    # carousel mount: a tilted holo card on a gold saddle; origin = the pole at (8, 0, 8)
    t = {"h": tex("park_holo"), "o": tex("park_gold"), "c": tex("park_card_back")}
    els = [box([7, 0, 7], [9, 4, 9], "o"),
           box([2, 4, 7.2], [14, 22, 8.8], "h", ("north",), uv={"north": [0, 0, 16, 16]}),
           box([2, 4, 7.2], [14, 22, 8.8], "c", ("south",), uv={"south": [0, 0, 16, 16]}),
           box([2, 4, 7.2], [14, 22, 8.8], "o", ("east", "west", "up", "down")),
           box([4, 10, 4], [12, 12, 12], "o"), box([5, 12, 5], [11, 13, 11], "c", ("up",))]
    model("park/carousel_mount", t, els)
    # gate card: a big standing holo card (32 px tall) centred on (8, 0, 8)
    t = {"h": tex("park_holo"), "c": tex("park_card_back"), "o": tex("park_gold")}
    els = [box([-4, 0, 7.4], [20, 32, 8.6], "h", ("north",), uv={"north": [0, 0, 16, 16]}),
           box([-4, 0, 7.4], [20, 32, 8.6], "c", ("south",), uv={"south": [0, 0, 16, 16]}),
           box([-4, 0, 7.4], [20, 32, 8.6], "o", ("east", "west", "up", "down"))]
    model("park/gate_card", t, els)


def main():
    stats = {}
    for f in (design_gate, design_slide, design_coaster, design_wheel, design_carousel, design_food, design_souvenir):
        stats[f.__name__[7:]] = f()
    tex_booth()
    tex_signs()
    tex_path()
    tex_lamp()
    tex_parts()
    booth_models()
    path_models()
    lamp_models()
    part_models()
    for k, (b, m) in stats.items():
        print(f"  {k:9s} {b:5d} blocks, {m:4d} moving")
    print("park assets ok")


if __name__ == "__main__":
    main()
