#!/usr/bin/env python3
"""
1.3 (C4a) "shop at its peak" assets (FEATURES_1_3.md items 16, 17, 18, 40), all original and generated here:

  * Luxury cosmetics (lategame/luxury, PeakBlocks):
      - lux_gold_floor: polished gold tiles, bevelled edges and a small inlaid diamond in every tile (16x16).
      - lux_marble_floor: white veined marble with a thin gold inlay border (16x16).
      - lux_velvet_carpet: crimson crushed velvet with a gold braid border (carpet model, 16x16).
      - lux_neon_sign: an acrylic backboard with an animated neon picture (a card outline, "TCG" lit letter by letter, a
        twinkling star; 32x32 frames, 8 frames, textures/block/lux_neon_sign.png + .mcmeta). The tubes are "shade": false
        (full-bright via ClientPlatform.emissiveFaces); the rest of the front is transparent (cut out).
      - lux_velvet_rope: a gold stanchion (round-ish base, post, ball top) with a sagging crimson rope.
      - lux_vip_entrance: a red-carpet runner with gold "VIP" letters between two gold posts with glowing bulbs.
      - gold_plating (item): a folded sheet of gold leaf with a sparkle and a brush (32x32).
      - cash_register gold variant: models/block/cash_register_gold.json (gold body with engraved scrolls, marble base,
        gold metal) and the cash_register blockstate with facing x gold.
  * VIP sofa (lategame/vip): a purple tufted velvet sofa with gold legs and a gold top rail.
  * Hall of Fame statue (lategame/halloffame): a three-step white marble plinth with gold trims and a brass plaque (the
    renderer writes the owner's name on it), item icon (a gold figure with a raised fist on a plinth, 32x32), and
    textures/entity/hof_marble.png (64x64 carved marble used for the "marble" finish of the statue).
  * Giant card statue pedestal (lategame/giantcards): black marble steps, a drum with glowing gold star inlays, a gold post
    and bracket for the slab; item icon (a slab on the pedestal, 32x32).
  * Blockstates, block/item models, self-drop loot tables; floors, plinth and pedestal added to
    minecraft:mineable/pickaxe (merged, line endings kept).

Usage:  python -I -X utf8 tools/gen_peak_14_assets.py      (standard library only; idempotent, fixed seeds)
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


# ====================================================================================== PNG / colour

def clamp(v):
    return max(0, min(255, int(round(v))))


def write_png(path, img):
    raw = bytearray()
    for row in img.px:
        raw.append(0)
        for (r, g, b, a) in row:
            raw += bytes((clamp(r), clamp(g), clamp(b), clamp(a)))

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    out = b"\x89PNG\r\n\x1a\n"
    out += chunk(b"IHDR", struct.pack(">IIBBBBB", img.w, img.h, 8, 6, 0, 0, 0))
    out += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    out += chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(out)


def mix(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def shade(c, k):
    return tuple(c[i] * k for i in range(3))


class Img:
    def __init__(self, w, h, fill=(0, 0, 0, 0)):
        self.w, self.h = w, h
        self.px = [[fill for _ in range(w)] for _ in range(h)]

    def set(self, x, y, c, a=255):
        if 0 <= x < self.w and 0 <= y < self.h:
            self.px[y][x] = (c[0], c[1], c[2], a)

    def get(self, x, y):
        return self.px[y][x]

    def rect(self, x0, y0, x1, y1, c, a=255):
        for y in range(y0, y1):
            for x in range(x0, x1):
                self.set(x, y, c, a)

    def blend(self, x, y, c, t):
        if 0 <= x < self.w and 0 <= y < self.h:
            o = self.px[y][x]
            if o[3] == 0:
                return
            m = mix(o[:3], c, t)
            self.px[y][x] = (m[0], m[1], m[2], o[3])

    def frame(self, x0, y0, x1, y1, light, dark):
        for x in range(x0, x1):
            self.set(x, y0, light)
            self.set(x, y1 - 1, dark)
        for y in range(y0, y1):
            self.set(x0, y, light)
            self.set(x1 - 1, y, dark)

    def paste(self, other, ox, oy):
        for y in range(other.h):
            for x in range(other.w):
                p = other.px[y][x]
                if p[3]:
                    self.set(ox + x, oy + y, p[:3], p[3])

    def outline(self, c):
        """Dark 1-px outline around every opaque pixel (item sprites)."""
        src = [row[:] for row in self.px]
        for y in range(self.h):
            for x in range(self.w):
                if src[y][x][3] != 0:
                    continue
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    xx, yy = x + dx, y + dy
                    if 0 <= xx < self.w and 0 <= yy < self.h and src[yy][xx][3] > 0:
                        self.px[y][x] = (c[0], c[1], c[2], 255)
                        break


# 3x5 pixel font (original glyph shapes)
FONT = {
    "A": [".#.", "#.#", "###", "#.#", "#.#"], "C": [".##", "#..", "#..", "#..", ".##"], "E": ["###", "#..", "##.", "#..", "###"],
    "F": ["###", "#..", "##.", "#..", "#.."], "G": [".##", "#..", "#.#", "#.#", ".##"], "H": ["#.#", "#.#", "###", "#.#", "#.#"],
    "I": ["###", ".#.", ".#.", ".#.", "###"], "L": ["#..", "#..", "#..", "#..", "###"], "M": ["#.#", "###", "###", "#.#", "#.#"],
    "O": ["###", "#.#", "#.#", "#.#", "###"], "P": ["##.", "#.#", "##.", "#..", "#.."], "T": ["###", ".#.", ".#.", ".#.", ".#."],
    "V": ["#.#", "#.#", "#.#", ".#.", ".#."],
}


def text(img, s, x, y, c, shadow=None):
    for ch in s:
        g = FONT.get(ch)
        if g is None:
            x += 2
            continue
        for gy, row in enumerate(g):
            for gx, v in enumerate(row):
                if v == "#":
                    if shadow is not None:
                        img.set(x + gx + 1, y + gy + 1, shadow)
                    img.set(x + gx, y + gy, c)
        x += len(g[0]) + 1


def text_w(s):
    return sum((len(FONT[ch][0]) + 1) if ch in FONT else 2 for ch in s) - 1


def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + "\n", encoding="utf-8")


# ====================================================================================== materials

GOLD, GOLD_L, GOLD_D = (232, 182, 56), (255, 232, 150), (148, 98, 20)


def turb(x, y, seed, scale=1.0):
    """Cheap smooth turbulence (sum of sines) for marble veins."""
    s = 0.0
    for k, (fx, fy, ph) in enumerate(((0.21, 0.13, 1.3), (0.37, -0.29, 2.9), (0.71, 0.53, 0.4), (1.37, -1.11, 5.1))):
        s += math.sin((x * fx + y * fy) * scale + ph + seed) / (k + 1)
    return s


def marble(img, x0, y0, x1, y1, base, vein, seed, strength=1.0, rnd=None):
    """Veined marble: thin main veins along a warped diagonal, fainter cross veins, very light grain."""
    rnd = rnd or random.Random(seed)
    for y in range(y0, y1):
        for x in range(x0, x1):
            t = turb(x * 0.55, y * 0.55, seed)
            k = max(0.0, 1 - abs(math.sin(x * 0.30 + y * 0.18 + t * 1.6)) * 6)
            k2 = max(0.0, 1 - abs(math.sin(x * 0.12 - y * 0.27 + t + seed)) * 10) * 0.5
            c = mix(base, vein, max(k, k2) * 0.8 * strength)
            c = shade(c, 1 + (rnd.random() - 0.5) * 0.025)
            img.set(x, y, c)


def gold_metal(img, x0, y0, x1, y1, rnd, band=5):
    for y in range(y0, y1):
        for x in range(x0, x1):
            t = 0.5 + 0.5 * math.sin((x + y) * 0.55) * 0.6 + (rnd.random() - 0.5) * 0.08
            c = mix(GOLD_D, GOLD_L, 0.35 + t * 0.5)
            if (x + y) % band == 0:
                c = mix(c, (255, 246, 205), 0.35)
            img.set(x, y, c)


def velvet(img, x0, y0, x1, y1, base, rnd):
    for y in range(y0, y1):
        for x in range(x0, x1):
            n = math.sin(x * 1.3 + y * 0.7) * 0.06 + math.sin(x * 0.4 - y * 1.1) * 0.05 + (rnd.random() - 0.5) * 0.09
            img.set(x, y, shade(base, 1 + n))


def tex(name):
    return f"{NS}:block/{name}"


# ====================================================================================== textures

def textures():
    # gold floor: 2x2 tiles per block with bevels and a small inlaid diamond
    rnd = random.Random(16001)
    img = Img(16, 16)
    gold_metal(img, 0, 0, 16, 16, rnd, 7)
    for ty in (0, 8):
        for tx in (0, 8):
            img.frame(tx, ty, tx + 8, ty + 8, (255, 240, 175), (120, 78, 14))
            cx, cy = tx + 4, ty + 4
            for (dx, dy) in ((0, -1), (-1, 0), (1, 0), (0, 1)):  # a small inlaid diamond: pale blue facets, white centre
                img.set(cx + dx, cy + dy, (150, 220, 245))
            img.set(cx, cy, (250, 252, 255))
    write_png(A / "textures" / "block" / "lux_gold_floor.png", img)

    # white marble with gold inlay border
    img = Img(16, 16)
    marble(img, 0, 0, 16, 16, (236, 234, 230), (150, 150, 158), 2.0)
    for i in range(16):
        for (x, y) in ((i, 0), (i, 15), (0, i), (15, i)):
            img.set(x, y, mix(GOLD, GOLD_L, 0.3 if (x + y) % 3 else 0.7))
    for i in range(1, 15):
        for (x, y) in ((i, 1), (1, i)):
            img.set(x, y, shade(img.get(x, y)[:3], 0.92))
    write_png(A / "textures" / "block" / "lux_marble_floor.png", img)

    # plain marble (plinth, gold register base)
    img = Img(16, 16)
    marble(img, 0, 0, 16, 16, (238, 236, 232), (156, 154, 162), 5.0)
    write_png(A / "textures" / "block" / "lux_marble_white.png", img)
    img = Img(16, 16)
    marble(img, 0, 0, 16, 16, (28, 26, 32), (120, 104, 70), 7.0, 0.9)
    write_png(A / "textures" / "block" / "lux_marble_black.png", img)

    # velvet carpet with braid border
    rnd = random.Random(16003)
    img = Img(16, 16)
    velvet(img, 0, 0, 16, 16, (150, 20, 38), rnd)
    for i in range(16):
        for (x, y) in ((i, 0), (i, 15), (0, i), (15, i)):
            img.set(x, y, GOLD_L if i % 2 == 0 else GOLD_D)
        for (x, y) in ((i, 1), (i, 14), (1, i), (14, i)):
            if 1 <= i <= 14:
                img.set(x, y, mix((150, 20, 38), GOLD, 0.35))
    write_png(A / "textures" / "block" / "lux_velvet_carpet.png", img)

    # rope / sofa velvets, gold metal, brass plaque, bulb
    rnd = random.Random(16004)
    img = Img(16, 16)
    velvet(img, 0, 0, 16, 16, (140, 16, 34), rnd)
    for y in range(16):
        for x in range(16):
            if (x + y * 2) % 6 == 0:
                img.blend(x, y, (70, 6, 16), 0.5)  # twisted rope
    write_png(A / "textures" / "block" / "lux_velvet_rope.png", img)

    img = Img(16, 16)
    velvet(img, 0, 0, 16, 16, (92, 34, 128), random.Random(16005))
    for (cx, cy) in ((3, 3), (11, 3), (7, 8), (3, 13), (11, 13)):  # tufting buttons with folds
        for d in range(1, 4):
            for (x, y) in ((cx - d, cy - d), (cx + d, cy - d), (cx - d, cy + d), (cx + d, cy + d)):
                img.blend(x, y, (50, 14, 74), 0.45 - d * 0.1)
        img.set(cx, cy, GOLD_L)
    write_png(A / "textures" / "block" / "lux_velvet_purple.png", img)

    img = Img(16, 16)
    gold_metal(img, 0, 0, 16, 16, random.Random(16006))
    write_png(A / "textures" / "block" / "lux_gold_metal.png", img)

    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            img.set(x, y, mix((226, 186, 92), (156, 112, 38), y / 15))
    img.frame(0, 0, 16, 16, (255, 232, 150), (96, 64, 14))
    img.frame(1, 1, 15, 15, (196, 150, 60), (230, 196, 110))
    write_png(A / "textures" / "block" / "lux_brass_plaque.png", img)

    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            r = math.hypot(x - 7.5, y - 7.5) / 8
            img.set(x, y, mix((255, 255, 236), (255, 196, 80), r))
    write_png(A / "textures" / "block" / "lux_bulb.png", img)

    # neon backboard (dark smoked acrylic with a thin chrome edge)
    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            img.set(x, y, shade((22, 18, 34), 1 + math.sin(x * 0.4 + y * 0.2) * 0.05))
    img.frame(0, 0, 16, 16, (150, 150, 170), (70, 70, 86))
    write_png(A / "textures" / "block" / "lux_neon_back.png", img)

    # VIP carpet runner: red with gold side stripes and "VIP" in gold
    rnd = random.Random(16007)
    img = Img(16, 16)
    velvet(img, 0, 0, 16, 16, (164, 22, 36), rnd)
    for y in range(16):
        for x in (0, 15):
            img.set(x, y, GOLD_L if y % 2 else GOLD)
        for x in (1, 14):
            img.set(x, y, GOLD_D)
    text(img, "VIP", (16 - text_w("VIP")) // 2, 5, (255, 222, 120), (90, 10, 20))
    write_png(A / "textures" / "block" / "lux_vip_carpet.png", img)

    # gold register body: gold with engraved scrolls
    rnd = random.Random(16008)
    img = Img(16, 16)
    gold_metal(img, 0, 0, 16, 16, rnd, 9)
    for x in range(16):
        y = int(7.5 + math.sin(x * 0.8) * 3)
        img.blend(x, y, GOLD_D, 0.6)
        img.blend(x, 15 - y, GOLD_D, 0.4)
    img.frame(0, 0, 16, 16, GOLD_L, GOLD_D)
    write_png(A / "textures" / "block" / "register_body_gold.png", img)

    # giant pedestal star inlay (full-bright)
    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            img.set(x, y, (30, 26, 34))
    star = [".......#........", "......###.......", "......###.......", ".....#####......", "################", ".##############.", "..############..",
            "...##########...", "....########....", "...##########...", "...####..####...", "..###......###..", "..##........##..", ".#............#.",
            "................", "................"]
    for y, row in enumerate(star):
        for x, v in enumerate(row):
            if v == "#":
                img.set(x, y + 1, mix((255, 246, 190), GOLD, y / 14))
    write_png(A / "textures" / "block" / "lux_star_inlay.png", img)

    neon()
    hof_marble()


def neon():
    """8 frames of 32x32: card outline (magenta), TCG lit one letter at a time (cyan), twinkling star (gold)."""
    frames = 8
    img = Img(32, 32 * frames)
    pink, cyan, gold = (255, 70, 200), (90, 240, 255), (255, 214, 90)
    big = {  # 5x7 letters
        "T": ["#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."],
        "C": [".####", "#....", "#....", "#....", "#....", "#....", ".####"],
        "G": [".####", "#....", "#....", "#.###", "#...#", "#...#", ".###."],
    }
    for f in range(frames):
        oy = f * 32
        flicker = f == 5
        # card outline (tilted rounded rectangle), left
        for y in range(7, 26):
            for x in (3, 12):
                if not (flicker and y % 5 == 0):
                    img.set(x, oy + y, pink)
        for x in range(4, 12):
            for y in (6, 26):
                img.set(x, oy + y, pink)
        for x in range(6, 10):  # inner "art" arc
            img.set(x, oy + 12 - (1 if x in (7, 8) else 0), (255, 150, 230))
        # letters
        lit = min(3, f + 1) if f < 3 else (3 if f % 2 == 1 or f == 6 else 0 if f == 4 else 3)
        x = 15
        for i, ch in enumerate("TCG"):
            if i < lit:
                for gy, row in enumerate(big[ch]):
                    for gx, v in enumerate(row):
                        if v == "#":
                            img.set(x + gx, oy + 9 + gy, cyan)
            x += 6 if ch != "G" else 5
        # underline + star
        for xx in range(15, 31):
            if f >= 2:
                img.set(xx, oy + 19, (255, 120, 220) if xx % 2 == f % 2 else pink)
        tw = [(27, 23), (25, 22), (29, 22), (27, 21), (27, 25)]
        if f % 2 == 0:
            for (sx, sy) in tw:
                img.set(sx, oy + sy, gold)
        else:
            img.set(27, oy + 23, (255, 250, 210))
    # soft glow: a dim halo of the tube colour around every lit pixel (the face is full-bright, so it reads as a glow)
    src = [row[:] for row in img.px]
    for y in range(img.h):
        for x in range(img.w):
            if src[y][x][3]:
                continue
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                xx, yy = x + dx, y + dy
                if 0 <= xx < img.w and 0 <= yy < img.h and (yy // 32) == (y // 32) and src[yy][xx][3]:
                    img.set(x, y, shade(src[yy][xx][:3], 0.38))
                    break
    write_png(A / "textures" / "block" / "lux_neon_sign.png", img)
    write_json(A / "textures" / "block" / "lux_neon_sign.png.mcmeta", {"animation": {"frametime": 6, "interpolate": False}})


def hof_marble():
    img = Img(64, 64)
    marble(img, 0, 0, 64, 64, (232, 230, 226), (168, 166, 172), 11.0, 0.8)
    # a soft carved shading at the edges of every skin box face (8 px grid)
    for y in range(64):
        for x in range(64):
            if x % 8 in (0, 7) or y % 8 in (0, 7):
                img.blend(x, y, (190, 188, 192), 0.25)
    # eyes on the face (8..16, 8..16 of the skin layout) as carved hollows
    for (x, y) in ((10, 12), (13, 12)):
        img.set(x, y, (150, 148, 152))
    # hat / jacket overlay regions (second layer) left transparent so the carved body stays clean
    for (x0, y0, x1, y1) in ((32, 0, 64, 16), (16, 32, 40, 48), (0, 32, 16, 48), (40, 32, 56, 48), (0, 48, 16, 64), (48, 48, 64, 64)):
        for y in range(y0, y1):
            for x in range(x0, x1):
                img.px[y][x] = (0, 0, 0, 0)
    write_png(A / "textures" / "entity" / "hof_marble.png", img)


# ====================================================================================== item sprites

def gold_plating_icon():
    rnd = random.Random(16101)
    img = Img(32, 32)
    # folded gold leaf sheet (parallelogram)
    for y in range(8, 24):
        off = (y - 8) // 3
        for x in range(6 + off, 24 + off):
            t = (x - y) * 0.08
            c = mix(GOLD_D, GOLD_L, 0.45 + 0.4 * math.sin(t * 3) + (rnd.random() - 0.5) * 0.1)
            img.set(x, y, c)
    for x in range(6, 30):  # fold line
        img.blend(x, 15 + (x - 6) // 8, GOLD_D, 0.5)
    # brush
    for i in range(10):
        img.set(4 + i, 27 - i // 2, (120, 74, 36))
        img.set(4 + i, 28 - i // 2, (92, 54, 24))
    for (x, y) in ((14, 22), (15, 22), (15, 21), (16, 21)):
        img.set(x, y, (236, 220, 190))
    # sparkle
    for (x, y) in ((25, 4), (25, 5), (25, 6), (24, 5), (26, 5), (27, 9), (22, 3)):
        img.set(x, y, (255, 255, 230))
    img.outline((70, 44, 10))
    write_png(A / "textures" / "item" / "gold_plating.png", img)
    write_json(A / "models" / "item" / "gold_plating.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/gold_plating"}})


def hof_icon():
    img = Img(32, 32)
    # plinth
    marble(img, 6, 23, 26, 30, (236, 234, 230), (160, 158, 166), 3.0)
    for x in range(5, 27):
        img.set(x, 22, GOLD_L)
        img.set(x, 30, GOLD_D)
    img.rect(12, 25, 20, 28, (214, 170, 70))
    # figure (gold), raised right fist
    fig = [
        "......##......",
        ".....####.....",
        ".....####...##",
        "......##...##.",
        "....######.#..",
        "...########...",
        "...#.####.....",
        "...#.####.....",
        "..##.####.....",
        ".....####.....",
        ".....#..#.....",
        ".....#..#.....",
        ".....#..#.....",
        "....##..##....",
    ]
    ox, oy = 9, 6
    for y, row in enumerate(fig):
        for x, v in enumerate(row):
            if v == "#":
                img.set(ox + x, oy + y + 2, mix(GOLD_L, GOLD_D, (x + y) / 26))
    for (x, y) in ((24, 3), (23, 4), (25, 4), (24, 5), (28, 8)):
        img.set(x, y, (255, 255, 220))
    img.outline((60, 40, 12))
    write_png(A / "textures" / "item" / "hall_of_fame_statue.png", img)
    write_json(A / "models" / "item" / "hall_of_fame_statue.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/hall_of_fame_statue"}})


def giant_icon():
    img = Img(32, 32)
    # pedestal
    marble(img, 7, 24, 25, 30, (34, 30, 38), (130, 110, 70), 4.0)
    for x in range(6, 26):
        img.set(x, 23, GOLD)
        img.set(x, 30, GOLD_D)
    img.rect(14, 20, 18, 23, GOLD)
    # slab (clear case, gold label, card art)
    img.rect(9, 2, 23, 20, (200, 214, 226))
    img.frame(9, 2, 23, 20, (240, 248, 255), (120, 136, 150))
    img.rect(10, 3, 22, 6, (232, 182, 56))
    for x in range(11, 21):
        img.set(x, 4, (120, 70, 10) if x % 3 else (255, 240, 170))
    for y in range(7, 19):
        for x in range(11, 21):
            img.set(x, y, mix((255, 210, 80), (230, 70, 140), (y - 7) / 11 * 0.8 + ((x * 7) % 5) * 0.03))
    for y in range(9, 16):
        for x in range(13, 19):
            if math.hypot(x - 15.5, y - 12) < 3:
                img.set(x, y, (250, 250, 255))
    img.outline((30, 26, 36))
    write_png(A / "textures" / "item" / "giant_card_statue.png", img)
    write_json(A / "models" / "item" / "giant_card_statue.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/giant_card_statue"}})


# ====================================================================================== models

DISPLAY = {"gui": {"rotation": [30, 225, 0], "scale": [0.625, 0.625, 0.625]},
           "ground": {"translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
           "fixed": {"scale": [0.5, 0.5, 0.5]},
           "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
           "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]},
           "firstperson_lefthand": {"rotation": [0, 225, 0], "scale": [0.4, 0.4, 0.4]}}
ALL = ("north", "south", "east", "west", "up", "down")


def box(frm, to, t, faces=ALL, emissive=False, uv=None):
    e = {"from": frm, "to": to, "faces": {}}
    for f in faces:
        fe = {"texture": f"#{t}"}
        if uv and f in uv:
            fe["uv"] = uv[f]
        e["faces"][f] = fe
    if emissive:
        e["shade"] = False
    return e


def model(name, textures, els, display=None):
    t = dict(textures)
    t.setdefault("particle", next(iter(textures.values())))
    m = {"parent": "block/block", "textures": t, "elements": els, "display": display or DISPLAY}
    write_json(A / "models" / "block" / f"{name}.json", m)


def simple_cube(name, texture):
    write_json(A / "models" / "block" / f"{name}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": tex(texture)}})
    write_json(A / "blockstates" / f"{name}.json", {"variants": {"": {"model": f"{NS}:block/{name}"}}})
    write_json(A / "models" / "item" / f"{name}.json", {"parent": f"{NS}:block/{name}"})
    self_drop(name)


def facing_blockstate(name, mdl=None):
    rot = {"north": 0, "east": 90, "south": 180, "west": 270}
    variants = {}
    for f, y in rot.items():
        v = {"model": f"{NS}:block/{mdl or name}"}
        if y:
            v["y"] = y
        variants[f"facing={f}"] = v
    write_json(A / "blockstates" / f"{name}.json", {"variants": variants})


def block_item(name):
    write_json(A / "models" / "item" / f"{name}.json", {"parent": f"{NS}:block/{name}"})


def self_drop(name, copy=None):
    """Self-drop loot table; copy = data components copied from the block entity onto the drop."""
    entry = {"type": "minecraft:item", "name": f"{NS}:{name}"}
    if copy:
        entry["functions"] = [{"function": "minecraft:copy_components", "source": "block_entity", "include": copy}]
    write_json(D / NS / "loot_table" / "blocks" / f"{name}.json", {
        "type": "minecraft:block",
        "pools": [{"rolls": 1, "entries": [entry],
                   "conditions": [{"condition": "minecraft:survives_explosion"}]}]})


def models():
    simple_cube("lux_gold_floor", "lux_gold_floor")
    simple_cube("lux_marble_floor", "lux_marble_floor")

    # carpet
    write_json(A / "models" / "block" / "lux_velvet_carpet.json", {"parent": "minecraft:block/carpet", "textures": {"wool": tex("lux_velvet_carpet")}})
    write_json(A / "blockstates" / "lux_velvet_carpet.json", {"variants": {"": {"model": f"{NS}:block/lux_velvet_carpet"}}})
    block_item("lux_velvet_carpet")
    self_drop("lux_velvet_carpet")

    # neon sign: backboard against the wall (south), animated front picture facing north
    model("lux_neon_sign", {"b": tex("lux_neon_back"), "n": tex("lux_neon_sign"), "g": tex("lux_gold_metal")}, [
        box([0, 2, 15], [16, 14, 16], "b"),
        box([0.5, 2.5, 14.7], [15.5, 13.5, 14.75], "n", ("north",), emissive=True, uv={"north": [0.5, 2.5, 15.5, 13.5]}),
        box([1, 13.6, 14.6], [2, 15.6, 15], "g"), box([14, 13.6, 14.6], [15, 15.6, 15], "g"),  # hanging brackets
    ], {**DISPLAY, "gui": {"rotation": [0, 180, 0], "scale": [0.7, 0.7, 0.7]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.6, 0.6, 0.6]}})
    facing_blockstate("lux_neon_sign")
    block_item("lux_neon_sign")
    self_drop("lux_neon_sign")

    # velvet rope stanchion
    model("lux_velvet_rope", {"g": tex("lux_gold_metal"), "r": tex("lux_velvet_rope")}, [
        box([5, 0, 5], [11, 1, 11], "g"), box([4.5, 0, 6], [11.5, 0.6, 10], "g"), box([6, 0, 4.5], [10, 0.6, 11.5], "g"),
        box([7, 1, 7], [9, 13, 9], "g"),
        box([6.5, 13, 6.5], [9.5, 15, 9.5], "g"), box([7.25, 15, 7.25], [8.75, 15.6, 8.75], "g"),
        box([0, 10.5, 7.25], [5, 11.8, 8.75], "r"), box([5, 9.8, 7.25], [7, 11.1, 8.75], "r"),
        box([9, 9.8, 7.25], [11, 11.1, 8.75], "r"), box([11, 10.5, 7.25], [16, 11.8, 8.75], "r"),
        box([7, 11.2, 7.6], [9, 12, 8.4], "g"),  # hook ring
    ])
    facing_blockstate("lux_velvet_rope")
    block_item("lux_velvet_rope")
    self_drop("lux_velvet_rope")

    # VIP entrance: carpet runner + two posts with bulbs and VIP plates
    els = [box([0, 0, 0], [16, 1, 16], "c", ("up", "north", "south", "east", "west", "down"))]
    for x0 in (0.5, 13.5):
        els += [box([x0, 1, 7], [x0 + 2, 13, 9], "g"), box([x0 - 0.3, 1, 6.7], [x0 + 2.3, 2, 9.3], "g"),
                box([x0 + 0.2, 13, 7.2], [x0 + 1.8, 15.4, 8.8], "l", emissive=True),
                box([x0 + 0.5, 15.4, 7.5], [x0 + 1.5, 16, 8.5], "g")]
    els += [box([2.5, 8, 7.6], [4.5, 11, 8.4], "p", ("north", "south")), box([11.5, 8, 7.6], [13.5, 11, 8.4], "p", ("north", "south"))]
    model("lux_vip_entrance", {"c": tex("lux_vip_carpet"), "g": tex("lux_gold_metal"), "l": tex("lux_bulb"), "p": tex("lux_brass_plaque")}, els)
    facing_blockstate("lux_vip_entrance")
    block_item("lux_vip_entrance")
    self_drop("lux_vip_entrance")

    # VIP sofa
    v, g = "v", "g"
    els = [
        box([0.5, 2, 1], [15.5, 6, 15], v),
        box([1.5, 6, 2], [14.5, 8.2, 11], v),
        box([0.5, 6, 11], [15.5, 15, 15], v),
        box([0, 15, 10.6], [16, 16, 15.4], g),
        box([0, 6, 1.5], [2.2, 11, 11], v), box([13.8, 6, 1.5], [16, 11, 11], v),
        box([0, 11, 1.2], [2.2, 11.6, 11], g), box([13.8, 11, 1.2], [16, 11.6, 11], g),
        box([0.5, 1.6, 0.8], [15.5, 2.2, 1.4], g),
    ]
    for (x, z) in ((1, 1.5), (13.5, 1.5), (1, 13), (13.5, 13)):
        els.append(box([x, 0, z], [x + 1.5, 2, z + 1.5], g))
    model("vip_sofa", {"v": tex("lux_velvet_purple"), "g": tex("lux_gold_metal")}, els)
    facing_blockstate("vip_sofa")
    block_item("vip_sofa")
    self_drop("vip_sofa")

    # Hall of Fame plinth (statue drawn by the renderer)
    model("hall_of_fame_statue", {"m": tex("lux_marble_white"), "g": tex("lux_gold_metal"), "p": tex("lux_brass_plaque")}, [
        box([0, 0, 0], [16, 2, 16], "m"),
        box([0, 2, 0], [16, 2.6, 16], "g"),
        box([1, 2.6, 1], [15, 9.6, 15], "m"),
        box([0.6, 9.6, 0.6], [15.4, 10.2, 15.4], "g"),
        box([0, 10.2, 0], [16, 12, 16], "m"),
        box([3, 3.5, 0.5], [13, 7.5, 1], "p", ("north", "up", "down", "east", "west"), emissive=False),
    ])
    facing_blockstate("hall_of_fame_statue")
    self_drop("hall_of_fame_statue", ["minecraft:custom_data"])  # keeps the statue bound to its owner

    # giant card statue pedestal
    model("giant_card_statue", {"k": tex("lux_marble_black"), "g": tex("lux_gold_metal"), "s": tex("lux_star_inlay")}, [
        box([0, 0, 0], [16, 3, 16], "k"),
        box([0, 3, 0], [16, 3.5, 16], "g"),
        box([1, 3.5, 1], [15, 6, 15], "k"),
        box([2, 6, 2], [14, 12, 14], "k"),
        box([5, 7, 1.9], [11, 11, 2], "s", ("north",), emissive=True), box([5, 7, 14], [11, 11, 14.1], "s", ("south",), emissive=True),
        box([1.9, 7, 5], [2, 11, 11], "s", ("west",), emissive=True), box([14, 7, 5], [14.1, 11, 11], "s", ("east",), emissive=True),
        box([1.6, 12, 1.6], [14.4, 12.6, 14.4], "g"),
        box([6, 12.6, 6], [10, 15, 10], "g"),
        box([3.5, 15, 6.8], [12.5, 16, 9.2], "g"),
    ])
    facing_blockstate("giant_card_statue")
    self_drop("giant_card_statue")

    # gold-plated register: same shape as the register, gold textures; blockstate facing x gold
    write_json(A / "models" / "block" / "cash_register_gold.json", {"parent": f"{NS}:block/cash_register", "textures": {
        "base": tex("lux_marble_white"), "body": tex("register_body_gold"), "metal": "minecraft:block/gold_block", "particle": tex("register_body_gold")}})
    rot = {"north": 0, "east": 90, "south": 180, "west": 270}
    variants = {}
    for gold in ("false", "true"):
        for f, y in rot.items():
            vv = {"model": f"{NS}:block/" + ("cash_register_gold" if gold == "true" else "cash_register")}
            if y:
                vv["y"] = y
            variants[f"facing={f},gold={gold}"] = vv
    p = A / "blockstates" / "cash_register.json"
    raw = p.read_bytes().decode("utf-8") if p.exists() else ""
    out = json.dumps({"variants": variants}, indent=1) + "\n"
    if "\r\n" in raw:
        out = out.replace("\n", "\r\n")
    p.write_bytes(out.encode("utf-8"))


def merge_tag(path, values):
    if path.exists():
        raw = path.read_bytes().decode("utf-8")
        crlf = "\r\n" in raw
        j = json.loads(raw)
        indent = 1 if raw.startswith("{\n \"") or raw.startswith("{\r\n \"") else 2
    else:
        crlf, j, indent = False, {"replace": False, "values": []}, 2
    for v in values:
        if v not in j["values"]:
            j["values"].append(v)
    out = json.dumps(j, indent=indent) + "\n"
    if crlf:
        out = out.replace("\n", "\r\n")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(out.encode("utf-8"))


def main():
    textures()
    gold_plating_icon()
    hof_icon()
    giant_icon()
    models()
    merge_tag(D / "minecraft" / "tags" / "block" / "mineable" / "pickaxe.json",
              [f"{NS}:lux_gold_floor", f"{NS}:lux_marble_floor", f"{NS}:hall_of_fame_statue", f"{NS}:giant_card_statue", f"{NS}:lux_velvet_rope",
               f"{NS}:lux_neon_sign"])
    print("ok: luxury cosmetics, gold register, VIP sofa, Hall of Fame plinth + marble skin, giant pedestal, icons, tags")


if __name__ == "__main__":
    main()
