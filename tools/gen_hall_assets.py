#!/usr/bin/env python3
"""
Customer's Hall assets: 1.3 (C1, FEATURES_1_3.md) 10x10 hall, redrawn and extended for 1.4.0 (H, FEATURES_1_4_0.md)
with the 11x10 wide hall. Everything here is original, generated art (no third-party pictures, no logos).

Design (both types share it; the floor picture is drawn for each type's own size):
  * floor: a jade-and-cream harlequin marble with fine gold grout and gold studs where the diamonds meet, framed by a
    black-marble border with two gold inlay lines and gold diamond studs; a crimson carpet runner with gold edging and
    fringes runs from the front edge (the shop's door) to the back edge (into the shop);
  * centre: a large MasterBall-style ball inlay (purple upper half with two pink lobes, ivory lower half, black band,
    gold-rimmed button) inside an ivory disc, a navy ring with gold studs and a beaded gold ring;
  * corners: fluted marble pillars on dark plinths with gold rings, crowned by gold capitals holding real glowing
    lanterns (glass, gold frame, warm core: those blocks give light level 15, HallBlocks);
  * sides: brass stanchions with crimson velvet rope barriers between the pillars along the left and right edges, so the
    hall reads as a red-carpet corridor from the door into the shop (decorative: no collision; customers never appear
    on the rope columns, CustomersHall.arrival).

Writes (all generated, idempotent):
  textures/block/hall_floor.png (320x320: 32 px per tile, the 10x10 floor as one picture), hall_floor_wide.png
  (352x320, the 11x10 floor), hall_trim.png, hall_marble.png, hall_gold.png, hall_lamp.png, hall_plinth.png,
  hall_rope.png, hall_brass.png (32x32);
  models/block/customers_hall/c<N>.json for the 100 floor tiles of the 10x10 hall and customers_hall_wide/c<N>.json for
  the 110 of the wide hall (cell numbering of lategame/hall/HallShape.java: cell 0 = the base (front tile at lx 4, or
  lx 5 for the wide hall), then lz 0..9 x lx 0..sideX-1 without it, then the pillar blocks), shared column.json and
  capital.json (pillar cells of both types use them);
  models/item/customers_hall.json and customers_hall_wide.json (a small hall);
  blockstates/customers_hall(_wide).json (base) and customers_hall(_wide)_piece.json (every cell x facing);
  loot tables of both bases; all four blocks added to the pickaxe / wither_immune / dragon_immune tags (merged, line
  endings kept).

Model orientation: the models are drawn for a hall facing north (lx grows to the east, lz to the north); the blockstate
rotates them (east 90, south 180, west 270) exactly like HallShape.offset. Texture row 0 is the far (north) edge.

Usage:  python -I -X utf8 tools/gen_hall_assets.py
Standard library only (PNG written with zlib + struct).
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

PILLAR = 2
TILE = 32  # pixels per tile in the floor pictures


class HallType:
    """One hall type (mirrors HallShape.NORMAL / HallShape.WIDE)."""

    def __init__(self, key, block, side_x, side_z, base_lx, floor_tex):
        self.key, self.block = key, block
        self.side_x, self.side_z, self.base_lx = side_x, side_z, base_lx
        self.floor_tex = floor_tex
        self.w, self.h = side_x * TILE, side_z * TILE


NORMAL = HallType("normal", "customers_hall", 10, 10, 4, "hall_floor")
WIDE = HallType("wide", "customers_hall_wide", 11, 10, 5, "hall_floor_wide")
TYPES = (NORMAL, WIDE)


# ====================================================================================== PNG

def write_png(path, px):
    h = len(px)
    w = len(px[0])
    raw = bytearray()
    for row in px:
        raw.append(0)
        for (r, g, b, a) in row:
            raw += bytes((r, g, b, a))

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    out = b"\x89PNG\r\n\x1a\n"
    out += chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
    out += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    out += chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(out)


def clamp(v):
    return max(0, min(255, int(round(v))))


def mix(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def shade(c, k):
    return tuple(c[i] * k for i in range(3))


# ====================================================================================== noise

class Noise:
    """Deterministic value noise with smooth interpolation (tileable on `period`)."""

    def __init__(self, seed, period=64):
        rnd = random.Random(seed)
        self.p = period
        self.g = [[rnd.random() for _ in range(period)] for _ in range(period)]

    def at(self, x, y):
        p = self.p
        x0, y0 = int(math.floor(x)), int(math.floor(y))
        fx, fy = x - x0, y - y0
        fx = fx * fx * (3 - 2 * fx)
        fy = fy * fy * (3 - 2 * fy)
        g = self.g
        a = g[y0 % p][x0 % p]
        b = g[y0 % p][(x0 + 1) % p]
        c = g[(y0 + 1) % p][x0 % p]
        d = g[(y0 + 1) % p][(x0 + 1) % p]
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy

    def fbm(self, x, y, octaves=4):
        v, amp, f, tot = 0.0, 1.0, 1.0, 0.0
        for _ in range(octaves):
            v += self.at(x * f, y * f) * amp
            tot += amp
            amp *= 0.5
            f *= 2
        return v / tot


N1 = Noise(1301, 64)
N2 = Noise(1302, 64)
N3 = Noise(1303, 64)


def marble(x, y, base, vein, scale=0.045, sharp=7.0, seed_noise=N1):
    """Cream / coloured marble with soft veins."""
    t = seed_noise.fbm(x * scale, y * scale, 4)
    v = abs(math.sin((x * 0.05 + y * 0.032 + t * 7.0)))
    v = v ** sharp
    cloud = N2.fbm(x * 0.09, y * 0.09, 3) - 0.5
    c = mix(base, vein, v * 0.6)
    return shade(c, 1.0 + cloud * 0.10)


# ====================================================================================== colours

CREAM = (238, 229, 212)
CREAM_VEIN = (176, 160, 140)
JADE = (46, 92, 86)
JADE_VEIN = (126, 176, 160)
BLACK = (30, 28, 36)
BLACK_VEIN = (88, 84, 102)
GOLD = (224, 180, 74)
GOLD_HI = (255, 236, 160)
GOLD_LO = (150, 104, 34)
CRIMSON = (150, 22, 40)
CRIMSON_DK = (98, 12, 26)
CRIMSON_HI = (196, 52, 66)
NAVY = (26, 36, 78)
NAVY_HI = (48, 66, 128)
IVORY = (246, 240, 226)
PURPLE = (104, 52, 168)
PURPLE_HI = (156, 102, 214)
PURPLE_LO = (62, 28, 110)
PINK = (226, 86, 168)
PINK_HI = (250, 160, 214)
BALL_WHITE = (244, 242, 238)
BALL_SHADE = (196, 192, 200)
BRASS = (196, 150, 64)


def gold_at(x, y, k=1.0):
    t = 0.5 + 0.5 * math.sin((x + y) * 0.35)
    c = mix(GOLD_LO, GOLD, 0.55 + 0.45 * t)
    if (int(x) * 7 + int(y) * 13) % 29 == 0:
        c = mix(c, GOLD_HI, 0.8)
    return shade(c, k)


# ====================================================================================== floor

BORDER = 14          # black-marble frame width
RUN = 26             # half width of the carpet runner
MED = 66             # medallion radius
DISC = 48            # ivory disc inside the navy ring
BALL = 43            # radius of the ball inlay
DIAMOND = 32         # harlequin diamond size


def ball_pixel(x, y, cx, cy):
    """The MasterBall-style inlay (r < BALL), or None outside it."""
    dx, dy = x - cx, y - cy
    r = math.hypot(dx, dy)
    if r >= BALL:
        return None
    if r > BALL - 1.6:                                            # dark outline
        return (24, 20, 30)
    light = 1.0 + 0.16 * (-(dx + dy) / BALL)                      # lit from the top left
    if r < 12:                                                    # centre button
        if r < 7:
            c = mix((255, 255, 255), BALL_SHADE, r / 9)
            if dx < -1.5 and dy < -1.5 and r < 4.5:
                c = mix(c, (255, 255, 255), 0.7)
            return c
        if r < 8.6:
            return gold_at(x, y, 1.05)
        return (28, 24, 34)
    if abs(dy) < 4.5:                                             # black band with gold edges
        if abs(dy) > 3.4:
            return gold_at(x, y, 0.9)
        return shade((34, 30, 40), light)
    if dy < 0:                                                    # upper half: purple with two pink lobes
        for lx in (-19.0, 19.0):
            d = math.hypot(dx - lx, dy + 20.0)
            if d < 9.5:
                if d > 8.4:
                    return PURPLE_LO
                return shade(mix(PINK_HI, PINK, d / 9.0), light)
        c = mix(PURPLE_HI, PURPLE, min(1.0, (r / BALL) ** 0.8))
        if -dy < 9:                                               # soft shadow over the band
            c = shade(c, 0.85)
        sheen = max(0.0, 1.0 - math.hypot(dx + 16, dy + 26) / 12.0)
        return mix(shade(c, light), (230, 210, 255), sheen * 0.6)
    c = mix(BALL_WHITE, BALL_SHADE, min(1.0, (r / BALL) ** 1.6))  # lower half: ivory
    return shade(c, light)


def floor_pixel(t, u, v):
    W, H = t.w, t.h
    x, y = u + 0.5, v + 0.5
    cx, cy = W / 2.0, H / 2.0
    dx, dy = x - cx, y - cy
    r = math.hypot(dx, dy)
    edge = min(x, y, W - x, H - y)
    # ---------------------------------------------------------------- medallion with the ball inlay
    if r < MED:
        if r > MED - 6:                                           # outer gold ring with beads
            ang = math.atan2(dy, dx)
            bead = 0.5 + 0.5 * math.cos(ang * 48)
            c = gold_at(x, y, 0.85 + 0.25 * bead)
            if r > MED - 1.2 or r < MED - 5:
                c = shade(c, 0.72)
            return c
        if r > DISC:                                              # navy ring with gold studs
            c = mix(NAVY, NAVY_HI, 0.35 + 0.35 * N3.fbm(x * 0.2, y * 0.2, 2))
            mid = (MED - 6 + DISC) / 2.0
            for k in range(16):
                a = k * math.pi / 8 + math.pi / 16
                sx, sy = cx + math.cos(a) * mid, cy + math.sin(a) * mid
                d = math.hypot(x - sx, y - sy)
                if d < 2.6:
                    return mix(GOLD_HI, GOLD, d / 2.6)
            if abs(r - (DISC + 0.6)) < 0.9:
                return GOLD
            return c
        b = ball_pixel(x, y, cx, cy)
        if b is not None:
            return b
        c = marble(x, y, IVORY, CREAM_VEIN, sharp=10)            # ivory disc around the ball
        if abs(r - (BALL + 2.4)) < 0.6:
            c = GOLD
        return c
    runner = abs(dx) < RUN
    # ---------------------------------------------------------------- frame
    if edge < BORDER:
        if runner and (y < BORDER or y > H - BORDER):             # the runner crosses the front and back frame
            return carpet(x, y, dx, edge)
        c = marble(x, y, BLACK, BLACK_VEIN, scale=0.07, sharp=9, seed_noise=N3)
        if 9 <= edge < 10.5 or 3 <= edge < 4:
            c = gold_at(x, y, 1.0 if edge >= 9 else 0.85)
        if edge < 1.0:
            c = shade(c, 0.7)
        # gold diamond studs along the frame (every tile)
        along = x if (y < BORDER or y > H - BORDER) else y
        k = (along % TILE) - TILE / 2.0
        across = edge - 6.5
        if abs(k) + abs(across) < 2.8:
            c = mix(GOLD_HI, GOLD, (abs(k) + abs(across)) / 2.8)
        return c
    if BORDER <= edge < BORDER + 1.5:
        return carpet(x, y, dx, edge) if runner else shade(GOLD, 0.95)
    # ---------------------------------------------------------------- carpet runner (front to back)
    if runner:
        return carpet(x, y, dx, edge)
    # ---------------------------------------------------------------- harlequin marble
    a = int(math.floor((x + y) / DIAMOND))
    b = int(math.floor((x - y) / DIAMOND))
    dark = (a + b) % 2 == 0
    c = marble(x, y, JADE, JADE_VEIN, scale=0.06, sharp=8, seed_noise=N2) if dark else marble(x, y, CREAM, CREAM_VEIN)
    gx = (x + y) % DIAMOND
    gy = (x - y) % DIAMOND
    if gx < 0.9 or gy < 0.9:
        c = mix(c, GOLD, 0.75)
    # small gold studs where four diamonds meet
    sx = min(gx, DIAMOND - gx)
    sy = min(gy, DIAMOND - gy)
    if sx + sy < 2.2:
        c = mix(GOLD_HI, GOLD, (sx + sy) / 2.2)
    # soft light from the lanterns: slightly brighter near the corners
    corner = min(math.hypot(x - qx, y - qy) for qx in (16, W - 16) for qy in (16, H - 16))
    c = shade(c, 1.0 + max(0.0, 0.10 - corner / 1400.0))
    return c


def carpet(x, y, dx, edge):
    """Crimson runner with gold edging, a diamond pattern and fringes where it reaches the front and back edges."""
    d_edge = RUN - abs(dx)                                        # distance to the runner's long edge
    if d_edge < 3:
        return gold_at(x, y, 0.9 if d_edge > 1 else 0.7)
    if d_edge < 4.2:
        return CRIMSON_DK
    if edge < 4:                                                  # fringe at the ends
        return mix((236, 214, 170), (196, 170, 120), ((int(x) % 3) == 0) * 1.0)
    pat = (y % 20.0) - 10.0
    diamond = abs(pat) + abs(dx) * 0.55
    c = CRIMSON
    if diamond < 9:
        c = CRIMSON_HI if diamond < 4 else CRIMSON
        if 7.6 < diamond < 9:
            c = mix(CRIMSON, GOLD, 0.6)
    elif abs(abs(dx) - (RUN - 8)) < 0.8:
        c = mix(CRIMSON, GOLD, 0.5)
    nap = N3.fbm(x * 0.6, y * 0.6, 2) - 0.5
    return shade(c, 1.0 + nap * 0.18)


def gen_floor(t):
    px = []
    for v in range(t.h):
        row = []
        for u in range(t.w):
            c = floor_pixel(t, u, v)
            row.append((clamp(c[0]), clamp(c[1]), clamp(c[2]), 255))
        px.append(row)
    write_png(A / "textures" / "block" / f"{t.floor_tex}.png", px)


def runner_tiles(t):
    """Tile columns (lx) the carpet runner crosses (no gold lip there on the front / back edge)."""
    cx = t.w / 2.0
    return {lx for lx in range(t.side_x) if lx * TILE < cx + RUN and (lx + 1) * TILE > cx - RUN}


# ====================================================================================== small textures (32 x 32)

def tex(name, fn):
    px = []
    for y in range(32):
        row = []
        for x in range(32):
            c = fn(x, y)
            a = 255 if len(c) == 3 else c[3]
            row.append((clamp(c[0]), clamp(c[1]), clamp(c[2]), a))
        px.append(row)
    write_png(A / "textures" / "block" / f"{name}.png", px)


def gen_small():
    def trim(x, y):  # the floor slab's sides (uv rows 13-16 of 16 = pixel rows 26-31): black marble with a gold line
        c = marble(x * 2, y * 2, BLACK, BLACK_VEIN, scale=0.08, sharp=9, seed_noise=N3)
        if y in (27, 28):
            c = gold_at(x, y, 1.0 if y == 27 else 0.8)
        if y == 31:
            c = shade(c, 0.6)
        return c

    def marble_tex(x, y):  # fluted column shaft with a soft highlight
        c = marble(x * 3 + 7, y * 3, CREAM, CREAM_VEIN, scale=0.05, sharp=12)
        k = (0.78, 0.92, 1.08, 1.0)[x % 4]
        return shade(c, k * (1.0 + 0.05 * math.cos((x - 10) / 32 * math.pi)))

    def gold(x, y):  # polished, with highlights
        g = 0.5 + 0.5 * math.sin((x * 0.4 + y * 0.18))
        c = mix(GOLD_LO, GOLD, 0.45 + 0.55 * g)
        if (x + y * 3) % 23 == 0:
            c = mix(c, GOLD_HI, 0.9)
        if x == 0 or y == 0:
            c = mix(c, GOLD_HI, 0.35)
        if x == 31 or y == 31:
            c = shade(c, 0.75)
        return c

    def lamp(x, y):  # warm lantern glass with a flame-like bright core and a thin gold lattice
        d = math.hypot((x - 15.5) * 1.2, (y - 18.0) * 0.8) / 18.0
        c = mix((255, 252, 230), (255, 170, 70), d)
        if x % 16 in (0, 15) or y in (0, 31):
            c = mix(c, GOLD_LO, 0.8)
        return c

    def plinth(x, y):  # dark marble block with a gold rim
        c = marble(x * 2 + 40, y * 2 + 11, BLACK, BLACK_VEIN, scale=0.08, sharp=8, seed_noise=N1)
        if x < 2 or x > 29 or y < 2 or y > 29:
            c = gold_at(x, y, 0.9)
        return c

    def rope(x, y):  # crimson velvet rope, twisted
        tw = 0.5 + 0.5 * math.sin((x + y * 1.4) * 0.9)
        c = mix(CRIMSON_DK, CRIMSON_HI, 0.25 + 0.6 * tw)
        return shade(c, 1.0 + (N3.fbm(x * 0.7, y * 0.7, 2) - 0.5) * 0.2)

    def brass(x, y):  # brushed brass for the stanchions
        g = 0.5 + 0.5 * math.sin(x * 0.55)
        c = mix(shade(BRASS, 0.7), BRASS, 0.4 + 0.6 * g)
        if y % 11 == 0:
            c = mix(c, GOLD_HI, 0.5)
        return c

    tex("hall_trim", trim)
    tex("hall_marble", marble_tex)
    tex("hall_gold", gold)
    tex("hall_lamp", lamp)
    tex("hall_plinth", plinth)
    tex("hall_rope", rope)
    tex("hall_brass", brass)


# ====================================================================================== geometry (HallShape)

def cells(t):
    out = [(t.base_lx, 0, 0)]
    for z in range(t.side_z):
        for x in range(t.side_x):
            if x != t.base_lx or z != 0:
                out.append((x, 0, z))
    for cx, cz in ((0, 0), (t.side_x - 1, 0), (0, t.side_z - 1), (t.side_x - 1, t.side_z - 1)):
        for y in range(1, PILLAR + 1):
            out.append((cx, y, cz))
    return out


def corner(t, lx, lz):
    return lx in (0, t.side_x - 1) and lz in (0, t.side_z - 1)


def textures(t):
    return {
        "particle": f"{NS}:block/hall_marble",
        "floor": f"{NS}:block/{t.floor_tex}",
        "trim": f"{NS}:block/hall_trim",
        "marble": f"{NS}:block/hall_marble",
        "gold": f"{NS}:block/hall_gold",
        "lamp": f"{NS}:block/hall_lamp",
        "plinth": f"{NS}:block/hall_plinth",
        "rope": f"{NS}:block/hall_rope",
        "brass": f"{NS}:block/hall_brass",
    }


def box(frm, to, tex_, faces=("north", "south", "east", "west", "up", "down"), shade_=True, uv=None):
    e = {"from": [r2(v) for v in frm], "to": [r2(v) for v in to], "faces": {}}
    for f in faces:
        face = {"texture": "#" + tex_}
        if uv and f in uv:
            face["uv"] = uv[f]
        e["faces"][f] = face
    if not shade_:
        e["shade"] = False
    return e


def r2(v):
    return round(v, 4)


# rope barrier: posts on the side columns at these lz (between the corner pillars), rope at this height
ROPE_Y0, ROPE_Y1 = 12.0, 13.2


def post_rows(t):
    """lz of the stanchions on each side (the pillars stand at 0 and side_z - 1)."""
    return {3, t.side_z - 4}


def stanchion():
    return [
        box((6, 3, 6), (10, 3.6, 10), "brass"),                                  # foot
        box((7.2, 3.6, 7.2), (8.8, 13.6, 8.8), "brass", ("north", "south", "east", "west")),
        box((6.8, 13.6, 6.8), (9.2, 15.4, 9.2), "gold"),                          # ball top
    ]


def rope_along_z(z0, z1):
    return box((7.45, ROPE_Y0, z0), (8.55, ROPE_Y1, z1), "rope", ("east", "west", "up", "down", "north", "south"))


def floor_model(t, lx, lz):
    sx, sz = 16.0 / t.side_x, 16.0 / t.side_z
    u0, v0 = r2(lx * sx), r2((t.side_z - 1 - lz) * sz)
    up_uv = [u0, v0, r2(u0 + sx), r2(v0 + sz)]
    faces = {"up": {"texture": "#floor", "uv": up_uv}, "down": {"texture": "#trim", "uv": [0, 0, 16, 16], "cullface": "down"}}
    side_uv = [0, 13, 16, 16]
    if lz == t.side_z - 1:
        faces["north"] = {"texture": "#trim", "uv": side_uv}
    if lz == 0:
        faces["south"] = {"texture": "#trim", "uv": side_uv}
    if lx == 0:
        faces["west"] = {"texture": "#trim", "uv": side_uv}
    if lx == t.side_x - 1:
        faces["east"] = {"texture": "#trim", "uv": side_uv}
    els = [{"from": [0, 0, 0], "to": [16, 3, 16], "faces": faces}]
    # raised gold lip on the outer edges (not where the carpet runner leaves the hall, front and back)
    run = runner_tiles(t)
    lip = ("north", "south", "east", "west", "up")
    if lz == t.side_z - 1 and lx not in run:
        els.append(box((0, 3, 0), (16, 3.5, 1), "gold", lip))
    if lz == 0 and lx not in run:
        els.append(box((0, 3, 15), (16, 3.5, 16), "gold", lip))
    if lx == 0:
        els.append(box((0, 3, 0), (1, 3.5, 16), "gold", lip))
    if lx == t.side_x - 1:
        els.append(box((15, 3, 0), (16, 3.5, 16), "gold", lip))
    if corner(t, lx, lz):  # pillar base, and the rope from the pillar toward the next tile of the side
        els.append(box((2, 3, 2), (14, 6, 14), "plinth"))
        els.append(box((2.5, 6, 2.5), (13.5, 7, 13.5), "gold"))
        els.append(box((3, 7, 3), (13, 8, 13), "marble"))
        els.append(box((4, 8, 4), (12, 16, 12), "marble", ("north", "south", "east", "west")))
        els.append(box((3.6, 11.6, 3.6), (12.4, 12.4, 12.4), "gold", ("north", "south", "east", "west", "up", "down")))
        if lz == 0:
            els.append(rope_along_z(0, 4))      # toward lz 1 (north)
        else:
            els.append(rope_along_z(12, 16))    # toward lz side_z - 2 (south)
    elif lx in (0, t.side_x - 1):  # rope barrier along the sides
        if lz in post_rows(t):
            els += stanchion()
            els.append(rope_along_z(0, 7.2))
            els.append(rope_along_z(8.8, 16))
        else:
            els.append(rope_along_z(0, 16))
    return {"parent": "block/block", "textures": textures(t), "elements": els}


def column_model():
    return {"parent": "block/block", "textures": textures(NORMAL), "elements": [
        box((4, 0, 4), (12, 16, 12), "marble", ("north", "south", "east", "west")),
        box((3.5, 4, 3.5), (12.5, 5, 12.5), "gold"),
        box((3.5, 11, 3.5), (12.5, 12, 12.5), "gold"),
    ]}


def capital_model():
    """Gold capital holding a real lantern: glass body with a gold frame, a warm core, a roof and a finial."""
    els = [
        box((3.5, 0, 3.5), (12.5, 1, 12.5), "gold"),
        box((3, 1, 3), (13, 2.5, 13), "marble"),
        box((2, 2.5, 2), (14, 4, 14), "gold"),
        box((4.5, 4, 4.5), (11.5, 5, 11.5), "gold"),                 # lantern base
        box((5.5, 5, 5.5), (10.5, 10.5, 10.5), "lamp", shade_=False),  # glass, full-bright
        box((6.8, 6, 6.8), (9.2, 9.5, 9.2), "lamp", shade_=False),     # bright core
    ]
    for (x, z) in ((5, 5), (10, 5), (5, 10), (10, 10)):           # frame posts
        els.append(box((x, 5, z), (x + 1, 10.5, z + 1), "gold"))
    els += [
        box((4.5, 10.5, 4.5), (11.5, 11.5, 11.5), "gold"),           # roof, stepped
        box((5.5, 11.5, 5.5), (10.5, 12.3, 10.5), "gold"),
        box((6.5, 12.3, 6.5), (9.5, 13, 9.5), "gold"),
        box((7.4, 13, 7.4), (8.6, 14.6, 8.6), "gold"),               # finial
        box((7.1, 14.6, 7.1), (8.9, 15.4, 8.9), "gold"),
    ]
    return {"parent": "block/block", "textures": textures(NORMAL), "elements": els}


def item_model(t):
    wide = t.side_x > t.side_z
    x0, x1 = (-0.8, 16.8) if wide else (0.0, 16.0)
    trim_uv = [0, 13, 16, 16]
    els = [{"from": [x0, 0, 0], "to": [x1, 2, 16], "faces": {
        "up": {"texture": "#floor", "uv": [0, 0, 16, 16]},
        "down": {"texture": "#trim", "uv": [0, 0, 16, 16]},
        "north": {"texture": "#trim", "uv": trim_uv}, "south": {"texture": "#trim", "uv": trim_uv},
        "east": {"texture": "#trim", "uv": trim_uv}, "west": {"texture": "#trim", "uv": trim_uv}}}]
    for (x, z) in ((x0 + 0.5, 0.5), (x1 - 2.5, 0.5), (x0 + 0.5, 13.5), (x1 - 2.5, 13.5)):
        els.append(box((x, 2, z), (x + 2, 3, z + 2), "plinth"))
        els.append(box((x + 0.4, 3, z + 0.4), (x + 1.6, 10, z + 1.6), "marble"))
        els.append(box((x - 0.2, 10, z - 0.2), (x + 2.2, 11, z + 2.2), "gold"))
        els.append(box((x + 0.3, 11, z + 0.3), (x + 1.7, 13, z + 1.7), "lamp", shade_=False))
    for x in (x0 + 1.3, x1 - 1.7):                                # rope barriers
        els.append(box((x, 6.5, 2.5), (x + 0.4, 7.1, 13.5), "rope"))
        els.append(box((x - 0.1, 2, 7.6), (x + 0.5, 7.6, 8.4), "brass"))
    return {"parent": "block/block", "textures": textures(t), "elements": els,
            "display": {
                "gui": {"rotation": [30, 225, 0], "translation": [0, 1, 0], "scale": [0.58 if wide else 0.62] * 3},
                "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
                "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
                "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
                "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
                "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]}}}


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + "\n", encoding="utf-8", newline="\n")


ROT = {"north": 0, "east": 90, "south": 180, "west": 270}


def gen_models(t):
    mb = A / "models" / "block" / t.block
    cl = cells(t)
    names = []
    for i, (lx, ly, lz) in enumerate(cl):
        if ly == 0:
            dump(mb / f"c{i}.json", floor_model(t, lx, lz))
            names.append(f"{NS}:block/{t.block}/c{i}")
        elif ly == 1:
            names.append(f"{NS}:block/customers_hall/column")
        else:
            names.append(f"{NS}:block/customers_hall/capital")
    dump(A / "models" / "item" / f"{t.block}.json", item_model(t))
    bs = A / "blockstates"
    dump(bs / f"{t.block}.json", {"variants": {f"facing={f}": {"model": names[0], "y": r} if r else {"model": names[0]}
                                               for f, r in ROT.items()}})
    variants = {}
    for i in range(1, len(cl)):
        for f, r in ROT.items():
            v = {"model": names[i]}
            if r:
                v["y"] = r
            variants[f"cell={i},facing={f}"] = v
    dump(bs / f"{t.block}_piece.json", {"variants": variants})
    return len(cl)


# ====================================================================================== data

def gen_data():
    blocks = []
    for t in TYPES:
        dump(D / NS / "loot_table" / "blocks" / f"{t.block}.json", {
            "type": "minecraft:block",
            "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{NS}:{t.block}"}]}]})
        blocks += [f"{NS}:{t.block}", f"{NS}:{t.block}_piece"]
    for tag in ("mineable/pickaxe", "wither_immune", "dragon_immune"):
        merge_tag(D / "minecraft" / "tags" / "block" / f"{tag}.json", blocks)


def merge_tag(path, values):
    """Adds the values to a block tag, keeping its indentation and line endings."""
    if path.exists():
        raw = path.read_bytes().decode("utf-8")
        crlf = "\r\n" in raw
        j = json.loads(raw)
        lines = raw.replace("\r\n", "\n").split("\n")
        indent = len(lines[1]) - len(lines[1].lstrip(" ")) if len(lines) > 1 else 2
    else:
        crlf, j, indent = False, {"replace": False, "values": []}, 2
    changed = False
    for v in values:
        if v not in j["values"]:
            j["values"].append(v)
            changed = True
    if not changed:
        return
    out = json.dumps(j, indent=max(1, indent)) + "\n"
    if crlf:
        out = out.replace("\n", "\r\n")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(out.encode("utf-8"))


if __name__ == "__main__":
    gen_small()
    dump(A / "models" / "block" / "customers_hall" / "column.json", column_model())
    dump(A / "models" / "block" / "customers_hall" / "capital.json", capital_model())
    counts = []
    for ht in TYPES:
        gen_floor(ht)
        counts.append(gen_models(ht))
    gen_data()
    print("ok: floors 320x320 + 352x320, 7 small textures, cells", counts)
