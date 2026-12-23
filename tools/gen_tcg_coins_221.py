#!/usr/bin/env python3
"""
2.2.1 collectible TCG coins (tcgshop:tcg_coin): original metal flip-coin art for the 24 designs of
dev.tcgshop.coins.CoinDesigns (keep DESIGNS below in the same order: custom_model_data = index + 1).

Every design gets a heads and a tails face. All art is original and procedural: generic type symbols (leaf, flame,
drop, bolt, eye, impact burst, moon, gear), Poke Ball motifs, set-themed patterns (hexagon grid, crystal facets,
checker ring, starfield) and metallic shading (raised rim, beaded ring, embossed emblems, lathe lines, holo foil).

Writes (standard library only; idempotent):
  * textures/item/coin/<id>_heads.png, <id>_tails.png   32x32  (item model faces)
  * textures/item/coin/<id>_rim.png                      16x16  (reeded edge of the item model)
  * textures/gui/coin/<id>_heads.png, <id>_tails.png    128x128 (duel coin flip / Coin Case, drawn by Coin3D) + .mcmeta (blur)
  * models/item/tcg_coin_base.json (a thick disc: two faces + a stepped round rim), models/item/tcg_coin.json
    (custom_model_data overrides) and models/item/coins/<id>.json

Usage:  python -I -X utf8 tools/gen_tcg_coins_221.py
"""
import colorsys
import json
import math
import random
import struct
import zlib
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
ASSETS = PROJECT / "common" / "src" / "main" / "resources" / "assets" / "tcgshop"

N = 256                      # supersampled grid
NN = N * N
FULL = (1 << NN) - 1


def hx(s):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16))


# ============================================================================================ png

def write_png(path, w, h, rgba):
    path.parent.mkdir(parents=True, exist_ok=True)
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        raw.extend(rgba[y * w * 4:(y + 1) * w * 4])

    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b"")
    path.write_bytes(png)


def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=1) + "\n", encoding="utf-8", newline="\n")


# ============================================================================================ masks (bitmaps as ints)

def cc(i):
    return (i + 0.5) / N * 2 - 1


def span_row(j, x0, x1):
    i0 = max(0, math.ceil((x0 + 1) * N / 2 - 0.5))
    i1 = min(N - 1, math.ceil((x1 + 1) * N / 2 - 0.5) - 1)
    if i1 < i0:
        return 0
    return ((1 << (i1 - i0 + 1)) - 1) << (i0 + j * N)


def rows_for(y0, y1):
    j0 = max(0, math.ceil((y0 + 1) * N / 2 - 0.5))
    j1 = min(N - 1, math.ceil((y1 + 1) * N / 2 - 0.5))
    return range(j0, j1 + 1)


def ellipse(cx, cy, rx, ry):
    m = 0
    for j in rows_for(cy - ry, cy + ry):
        dy = (cc(j) - cy) / ry
        if dy * dy >= 1:
            continue
        dx = rx * math.sqrt(1 - dy * dy)
        m |= span_row(j, cx - dx, cx + dx)
    return m


def disc(cx, cy, r):
    return ellipse(cx, cy, r, r)


def ring(cx, cy, r0, r1):
    return disc(cx, cy, r1) & ~disc(cx, cy, r0)


def poly(pts):
    ys = [p[1] for p in pts]
    m = 0
    n = len(pts)
    for j in rows_for(min(ys), max(ys)):
        y = cc(j)
        xs = []
        for k in range(n):
            x0, y0 = pts[k]
            x1, y1 = pts[(k + 1) % n]
            if (y0 <= y < y1) or (y1 <= y < y0):
                xs.append(x0 + (y - y0) * (x1 - x0) / (y1 - y0))
        xs.sort()
        for a in range(0, len(xs) - 1, 2):
            m |= span_row(j, xs[a], xs[a + 1])
    return m


def rect(x0, y0, x1, y1):
    return poly([(x0, y0), (x1, y0), (x1, y1), (x0, y1)])


def rot(pts, deg, cx=0.0, cy=0.0):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    return [(cx + (x - cx) * c - (y - cy) * s, cy + (x - cx) * s + (y - cy) * c) for x, y in pts]


def bar(cx, cy, length, wid, deg):
    pts = [(cx - length / 2, cy - wid / 2), (cx + length / 2, cy - wid / 2), (cx + length / 2, cy + wid / 2), (cx - length / 2, cy + wid / 2)]
    return poly(rot(pts, deg, cx, cy))


def star_pts(cx, cy, n, ro, ri, start=-90.0):
    pts = []
    for k in range(n * 2):
        a = math.radians(start + k * 180.0 / n)
        r = ro if k % 2 == 0 else ri
        pts.append((cx + math.cos(a) * r, cy + math.sin(a) * r))
    return pts


def star(cx, cy, n, ro, ri, start=-90.0):
    return poly(star_pts(cx, cy, n, ro, ri, start))


def ngon(cx, cy, n, r, start=-90.0):
    return poly([(cx + math.cos(math.radians(start + k * 360.0 / n)) * r, cy + math.sin(math.radians(start + k * 360.0 / n)) * r) for k in range(n)])


def shift_ul(m, d):   # value at pixel = mask at (x - d, y - d)
    return (m << (d * N + d)) & FULL


def shift_dr(m, d):   # value at pixel = mask at (x + d, y + d)
    return m >> (d * N + d)


def ones(m):
    s = format(m, "b")[::-1]
    i = s.find("1")
    while i != -1:
        yield i
        i = s.find("1", i + 1)


# ============================================================================================ shapes (u, v in -1..1, v down)

def flame(cx, cy, s):
    m = disc(cx, cy + 0.32 * s, 0.56 * s)
    m |= poly([(cx - 0.55 * s, cy + 0.24 * s), (cx + 0.55 * s, cy + 0.24 * s), (cx + 0.1 * s, cy - 1.0 * s)])
    m |= poly([(cx - 0.56 * s, cy + 0.3 * s), (cx - 0.14 * s, cy + 0.02 * s), (cx - 0.46 * s, cy - 0.34 * s)])
    m |= poly([(cx + 0.56 * s, cy + 0.3 * s), (cx + 0.24 * s, cy - 0.06 * s), (cx + 0.52 * s, cy - 0.5 * s)])
    return m


def drop(cx, cy, s):
    return disc(cx, cy + 0.28 * s, 0.58 * s) | poly([(cx - 0.54 * s, cy + 0.12 * s), (cx + 0.54 * s, cy + 0.12 * s), (cx, cy - 0.95 * s)])


def bolt(cx, cy, s):
    return poly([(cx + 0.22 * s, cy - 1.0 * s), (cx - 0.48 * s, cy + 0.12 * s), (cx - 0.04 * s, cy + 0.12 * s),
                 (cx - 0.24 * s, cy + 1.0 * s), (cx + 0.5 * s, cy - 0.16 * s), (cx + 0.06 * s, cy - 0.16 * s), (cx + 0.36 * s, cy - 1.0 * s)])


def eye(cx, cy, s):
    return disc(cx, cy - 0.55 * s, 0.95 * s) & disc(cx, cy + 0.55 * s, 0.95 * s)


def burst(cx, cy, s, n=9, seed=3):
    rnd = random.Random(seed)
    pts = []
    for k in range(n * 2):
        a = math.radians(-90 + k * 180.0 / n)
        r = (1.0 + rnd.uniform(-0.12, 0.1)) * s if k % 2 == 0 else (0.52 + rnd.uniform(-0.06, 0.06)) * s
        pts.append((cx + math.cos(a) * r, cy + math.sin(a) * r))
    return poly(pts)


def crescent(cx, cy, s):
    return disc(cx, cy, s) & ~disc(cx + 0.42 * s, cy - 0.22 * s, 0.82 * s)


def gear(cx, cy, s, teeth=10):
    m = disc(cx, cy, 0.78 * s)
    for k in range(teeth):
        m |= bar(cx + math.cos(math.radians(k * 360 / teeth)) * 0.84 * s, cy + math.sin(math.radians(k * 360 / teeth)) * 0.84 * s,
                 0.3 * s, 0.26 * s, k * 360 / teeth)
    return m & ~disc(cx, cy, 0.34 * s)


def heart(cx, cy, s):
    return disc(cx - 0.36 * s, cy - 0.2 * s, 0.42 * s) | disc(cx + 0.36 * s, cy - 0.2 * s, 0.42 * s) | \
        poly([(cx - 0.76 * s, cy - 0.06 * s), (cx + 0.76 * s, cy - 0.06 * s), (cx, cy + 0.9 * s)])


def ball_parts(cx, cy, s):
    """(top half, bottom half, band + button ring, button) of a Poke Ball motif."""
    whole = disc(cx, cy, s)
    top = whole & rect(cx - s, cy - s, cx + s, cy)
    bottom = whole & ~top
    band = (whole & rect(cx - s, cy - 0.09 * s, cx + s, cy + 0.09 * s)) | disc(cx, cy, 0.34 * s)
    button = disc(cx, cy, 0.22 * s)
    return top, bottom, band & ~button, button


# ============================================================================================ colour helpers

def mul(c, k):
    return (min(255.0, c[0] * k), min(255.0, c[1] * k), min(255.0, c[2] * k))


def mix(a, b, t):
    return (a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t)


def metal3(l, m, d, t):
    """t: 0 dark .. 0.5 mid .. 1 light."""
    return mix(d, m, t * 2) if t < 0.5 else mix(m, l, (t - 0.5) * 2)


def holo(u, v, base=(236, 240, 248)):
    r = math.hypot(u, v)
    hue = (math.atan2(v, u) / (2 * math.pi) + r * 0.7 + u * 0.25 - v * 0.2) % 1.0
    c = colorsys.hsv_to_rgb(hue, 0.42, 1.0)
    return mix(base, (c[0] * 255, c[1] * 255, c[2] * 255), 0.62)


# ============================================================================================ designs

E, B, F, S, X, V = "energy", "ball", "foil", "set", "shiny", "event"

# id, series, field (l, m, d), rim (l, m, d), emblem main, emblem accent, pattern
DESIGNS = [
    ("tcg_grass", E, ("B8E68C", "5DAE4B", "2E6E2C"), ("EEF6D2", "9CC46A", "3F6E22"), "FFF8D8", "2E6E2C", "lathe"),
    ("tcg_fire", E, ("FFB27A", "E2502C", "8A1E10"), ("FFE8B0", "D99A3A", "7A4A10"), "FFF1C8", "B8300F", "lathe"),
    ("tcg_water", E, ("9ED8FF", "3A8FDB", "174C8C"), ("E6F4FF", "8FB4D8", "3A5A80"), "F2FAFF", "1F5FA8", "lathe"),
    ("tcg_lightning", E, ("FFF09A", "F2C230", "9A6E00"), ("FFF8D0", "D8B040", "7A5A10"), "3B3226", "FFF6C8", "lathe"),
    ("tcg_psychic", E, ("F2B6F0", "B04BC9", "5A1A6E"), ("FBE6FF", "C890D8", "6A3A80"), "FFF0FC", "7A2A90", "lathe"),
    ("tcg_fighting", E, ("F0C49A", "B8622A", "5E2C10"), ("FBE8D0", "C89A6A", "6A4020"), "FFF0DC", "7A3A14", "lathe"),
    ("tcg_darkness", E, ("7A7A92", "33334A", "16161F"), ("D0D0DE", "7A7A90", "2A2A3A"), "F2E6A8", "E33B3B", "lathe"),
    ("tcg_metal", E, ("F0F4F8", "A9B4C2", "5E6876"), ("FFFFFF", "C8D0DA", "6E7886"), "6E7A8A", "FFFFFF", "lathe"),
    ("tcg_poke_ball", B, ("F2F5F8", "B8C2CE", "6E7886"), ("FFF4C0", "D8B040", "7A5A10"), "E0302A", "F7F3E8", "rays"),
    ("tcg_great_ball", B, ("DDE8F8", "7FA6D8", "2D4E80"), ("F2F5F8", "B8C2CE", "6E7886"), "2D64B8", "E33B3B", "rays"),
    ("tcg_ultra_ball", B, ("F6E8B8", "C9A640", "6E5410"), ("A0A0AA", "4A4A52", "16161A"), "26262C", "FFC928", "rays"),
    ("tcg_master_ball", B, ("E8DAFF", "8F5BD8", "3E2270"), ("FFF0B0", "E0B040", "7A5A10"), "6A3AB8", "E070C8", "rays"),
    ("tcg_gold_foil", F, ("FFF4B8", "F2C14E", "8A6A1A"), ("FFF8D0", "E0B040", "7A5A10"), "FFF6D0", "B8862A", "sunburst"),
    ("tcg_silver_foil", F, ("FFFFFF", "C8D0DA", "6E7886"), ("FFFFFF", "D0D6DE", "6E7886"), "FFFFFF", "7D8894", "sunburst"),
    ("tcg_rose_gold", F, ("FFE4DA", "E8A090", "8A4A40"), ("FFF0E8", "D89080", "7A3A30"), "FFF4F0", "B85A6A", "sunburst"),
    ("tcg_pocket", S, ("EEFAFF", "8ADAF2", "2A86B8"), ("FFFFFF", "BFE8F6", "4A9AC0"), "FF4A5A", "23324A", "hex"),
    ("tcg_gem", S, ("E6F6FF", "7FC8E8", "2A5A9A"), ("FFFFFF", "BFD8EE", "4A6A90"), "4FD2FF", "FFFFFF", "facets"),
    ("tcg_retro_star", S, ("FFE7A8", "F2B33A", "9A5A10"), ("EEEEF4", "A0A8B8", "505868"), "E33B3B", "FFF4D0", "checker"),
    ("tcg_galaxy", S, ("5A4AAA", "1E1A4A", "0A0820"), ("EEE2FF", "9A80D8", "3A2A70"), "F2C14E", "E070C8", "stars"),
    ("tcg_champion_gold", V, ("FFF4B8", "F2C14E", "8A6A1A"), ("FFF8D0", "D8A030", "6A4A08"), "FFE680", "D62828", "sunburst"),
    ("tcg_shiny_poke_ball", X, ("FFFFFF", "D8DEE8", "8A94A6"), ("FFFFFF", "D8DEE8", "8A94A6"), "E0302A", "F7F3E8", "holo"),
    ("tcg_shiny_fire", X, ("FFFFFF", "D8DEE8", "8A94A6"), ("FFFFFF", "D8DEE8", "8A94A6"), "FF6A2C", "FFE07A", "holo"),
    ("tcg_shiny_water", X, ("FFFFFF", "D8DEE8", "8A94A6"), ("FFFFFF", "D8DEE8", "8A94A6"), "2E86DE", "E6F6FF", "holo"),
    ("tcg_shiny_lightning", X, ("FFFFFF", "D8DEE8", "8A94A6"), ("FFFFFF", "D8DEE8", "8A94A6"), "F5C542", "3B3226", "holo"),
]

INK = hx("1C1C22")
WHITE = hx("F7F3E8")


class Face:
    def __init__(self, field, rim, pattern, seed):
        self.fl, self.fm, self.fd = (hx(c) for c in field)
        self.rl, self.rm, self.rd = (hx(c) for c in rim)
        self.pattern = pattern
        self.layers = []      # (mask, colour (tuple or fn(u, v)), emboss depth px, flat)
        self.rnd = random.Random(seed)
        self.facets = None

    def add(self, mask, colour, depth=3, flat=False):
        self.layers.append((mask, colour, depth, flat))

    # ------------------------------------------------------------------ field

    def field(self, u, v, r):
        t = 0.55 - (u + v) * 0.22                       # light from the top left
        p = self.pattern
        if p == "holo":
            c = holo(u, v, self.fm)
            return mul(c, 0.86 + 0.2 * (1 - r))
        if p == "stars":
            neb = max(0.0, 1 - math.hypot(u + 0.25, v - 0.15) * 1.4)
            c = mix(metal3(self.fl, self.fm, self.fd, 0.35 + t * 0.3), hx("B04BC9"), neb * 0.35)
            return c
        if p == "hex":                                  # Pocket: flat digital coin with a hexagon grid
            c = mix(self.fm, self.fl, max(0.0, min(1.0, 0.5 - v * 0.6)))
            hxv = _hexline(u * 7.5, v * 7.5)
            return mul(c, 0.9) if hxv else c
        c = metal3(self.fl, self.fm, self.fd, max(0.0, min(1.0, t)))
        if p == "lathe":
            c = mul(c, 1 + 0.045 * math.sin(r * 95))
        elif p == "rays":
            a = math.atan2(v, u)
            c = mul(c, 1 + 0.05 * (1 if math.sin(a * 24) > 0 else -1))
        elif p == "sunburst":
            a = math.atan2(v, u)
            c = mul(c, 1 + 0.09 * math.sin(a * 36) * min(1.0, r * 2.2))
        elif p == "facets":
            k = _facet(u, v)
            c = mix(c, holo(u, v, self.fl), 0.25)
            c = mul(c, 0.86 + 0.28 * k)
        elif p == "checker":
            if r > 0.62:
                a = math.atan2(v, u)
                if (int((a + math.pi) / (2 * math.pi) * 28) + int(r * 40)) % 2 == 0:
                    c = mul(c, 0.82)
        return c

    def rim(self, u, v, r):
        nx, ny = u / r, v / r
        ld = -(nx + ny) * 0.7071                        # +1 = facing the light
        if r < 0.895:                                   # inner slope faces the centre
            k = 0.5 - ld * 0.42
        elif r < 0.955:                                 # flat top of the rim
            k = 0.72 + ld * 0.08
        else:                                           # outer slope
            k = 0.52 + ld * 0.45
        if self.pattern == "holo":
            return mix(holo(u, v, self.rl), metal3(self.rl, self.rm, self.rd, k), 0.5)
        return metal3(self.rl, self.rm, self.rd, max(0.0, min(1.0, k)))

    # ------------------------------------------------------------------ render

    def render(self):
        R = [0.0] * NN
        G = [0.0] * NN
        Bc = [0.0] * NN
        inside = disc(0, 0, 1.0)
        rim_zone = inside & ~disc(0, 0, 0.86)
        for idx in ones(inside):
            u, v = cc(idx % N), cc(idx // N)
            r = math.hypot(u, v) or 1e-6
            c = self.rim(u, v, r) if r >= 0.86 else self.field(u, v, r)
            R[idx], G[idx], Bc[idx] = c
        # engraved line + beads under the rim (every face)
        line = ring(0, 0, 0.80, 0.815)
        beads = 0
        for k in range(40):
            a = k * 2 * math.pi / 40
            beads |= disc(math.cos(a) * 0.8375, math.sin(a) * 0.8375, 0.017)
        layers = [(line, None, 0, False), (beads, self.rl, 2, False)] + self.layers
        for mask, colour, depth, flat in layers:
            mask &= inside & ~rim_zone
            if colour is None:                           # engraving: darken
                for idx in ones(mask):
                    R[idx], G[idx], Bc[idx] = R[idx] * 0.62, G[idx] * 0.62, Bc[idx] * 0.62
                continue
            if depth and not flat:
                shadow = shift_ul(mask, depth + 1) & ~mask & inside & ~rim_zone
                for idx in ones(shadow):
                    R[idx], G[idx], Bc[idx] = R[idx] * 0.72, G[idx] * 0.72, Bc[idx] * 0.72
            fn = colour if callable(colour) else None
            for idx in ones(mask):
                u, v = cc(idx % N), cc(idx // N)
                c = fn(u, v) if fn else colour
                if not flat:
                    c = mul(c, 1.06 - (u + v) * 0.08)
                R[idx], G[idx], Bc[idx] = c
            if depth:
                hi = mask & ~shift_ul(mask, depth)
                lo = mask & ~shift_dr(mask, depth)
                for idx in ones(hi):
                    R[idx], G[idx], Bc[idx] = mix((R[idx], G[idx], Bc[idx]), (255, 255, 255), 0.45)
                for idx in ones(lo):
                    R[idx], G[idx], Bc[idx] = R[idx] * 0.66, G[idx] * 0.66, Bc[idx] * 0.66
        # diagonal sheen on the whole face
        for idx in ones(inside):
            u, v = cc(idx % N), cc(idx // N)
            d = (u + v) * 0.7071 + 0.35
            g = 0.22 * math.exp(-d * d / 0.03)
            if g > 0.01:
                R[idx], G[idx], Bc[idx] = mix((R[idx], G[idx], Bc[idx]), (255, 255, 255), g)
        return inside, R, G, Bc


def _hexline(x, y):
    # distance to the nearest edge of a pointy hexagon lattice (unit size), True on the line
    q = (math.sqrt(3) / 3 * x - y / 3)
    r = 2 / 3 * y
    s = -q - r
    rq, rr, rs = round(q), round(r), round(s)
    dq, dr, ds = abs(rq - q), abs(rr - r), abs(rs - s)
    if dq > dr and dq > ds:
        rq = -rr - rs
    elif dr > ds:
        rr = -rq - rs
    cx = math.sqrt(3) * (rq + rr / 2)
    cy = 1.5 * rr
    dx, dy = abs(x - cx), abs(y - cy)
    edge = max(dx * 0.8660 + dy * 0.5, dy)
    return edge > 0.80


_FACETS = None


def _facet(u, v):
    global _FACETS
    if _FACETS is None:
        rnd = random.Random(17)
        _FACETS = [(rnd.uniform(-1, 1), rnd.uniform(-1, 1), rnd.random()) for _ in range(26)]
    best, k = 9.0, 0.0
    for x, y, w in _FACETS:
        d = (u - x) ** 2 + (v - y) ** 2
        if d < best:
            best, k = d, w
    return k


def sparkle(cx, cy, s):
    return star(cx, cy, 4, s, s * 0.22, -90)


# ============================================================================================ emblems

def energy_symbol(t, s=0.5):
    if t == "tcg_grass" or t == "tcg_shiny_grass":
        m = poly(rot([(math.sin(k / 40 * 2 * math.pi) * 0.42 * s, math.cos(k / 40 * 2 * math.pi) * 0.98 * s) for k in range(40)], 35))
        vein = bar(0, 0, 1.5 * s, 0.08 * s, 125)
        side = 0
        for k in (-1, 1):
            for j in (-0.35, 0.1, 0.5):
                cx, cy = rot([(0, j * s)], 35)[0]
                side |= bar(cx + k * 0.12 * s, cy, 0.42 * s, 0.06 * s, 35 + 90 + k * 45)
        return [(m, None), (vein | (side & m), "accent")]
    if t in ("tcg_fire", "tcg_shiny_fire"):
        outer = flame(0, 0, s * 1.05)
        inner = flame(0, 0.28 * s, s * 0.52)
        return [(outer, None), (inner, "accent")]
    if t in ("tcg_water", "tcg_shiny_water"):
        d = drop(0, 0.04 * s, s)
        shine = disc(-0.22 * s, 0.32 * s, 0.14 * s) | bar(-0.32 * s, 0.05 * s, 0.32 * s, 0.09 * s, -60)
        return [(d, None), (shine & d, "accent")]
    if t in ("tcg_lightning", "tcg_shiny_lightning"):
        b = bolt(0, 0, s)
        return [(disc(0, 0, s * 1.02), "accent"), (b, None)]
    if t == "tcg_psychic":
        e = eye(0, 0, s * 1.05) & ~eye(0, 0, s * 0.82)
        iris = disc(0, 0, 0.36 * s)
        pupil = disc(0, 0, 0.16 * s)
        lashes = bar(0, -0.62 * s, 0.32 * s, 0.07 * s, 90) | bar(-0.4 * s, -0.5 * s, 0.26 * s, 0.07 * s, 60) | bar(0.4 * s, -0.5 * s, 0.26 * s, 0.07 * s, 120)
        return [(e | iris | lashes, None), (pupil, "accent")]
    if t == "tcg_fighting":
        b = burst(0, 0, s * 1.05, 9, 5)
        core = disc(0, 0, 0.36 * s)
        cracks = bar(0.1 * s, 0, 0.6 * s, 0.06 * s, 30) | bar(-0.12 * s, 0.05 * s, 0.5 * s, 0.06 * s, 110)
        return [(b, None), (core, "accent"), (cracks & core, None)]
    if t == "tcg_darkness":
        c = crescent(-0.06 * s, 0, s)
        st = star(0.48 * s, 0.38 * s, 5, 0.26 * s, 0.11 * s)
        return [(c, None), (st, "accent")]
    if t == "tcg_metal":
        g = gear(0, 0, s)
        hexn = ngon(0, 0, 6, 0.26 * s, 0)
        return [(g, None), (hexn, "accent")]
    return []


def ball(face, s, top_col, wing=None, kind="poke", shiny=False):
    top, bottom, band, button = ball_parts(0, 0, s)
    face.add(top, hx(top_col))
    face.add(bottom, WHITE)
    if kind == "great":
        wings = 0
        for k in (-1, 1):
            wings |= poly([(k * 0.86 * s, -0.48 * s), (k * 0.44 * s, -0.76 * s), (k * 0.2 * s, -0.5 * s), (k * 0.62 * s, -0.16 * s)])
        face.add(wings & top, hx(wing), 2)
    elif kind == "ultra":
        h = 0
        for k in (-1, 1):
            h |= rect(k * 0.62 * s - 0.11 * s, -1 * s, k * 0.62 * s + 0.11 * s, -0.12 * s)
        face.add(h & top, hx(wing), 2)
    elif kind == "master":
        bumps = disc(-0.5 * s, -0.48 * s, 0.2 * s) | disc(0.5 * s, -0.48 * s, 0.2 * s)
        face.add(bumps & top, hx(wing), 2)
        face.add(star(0, -0.58 * s, 5, 0.2 * s, 0.085 * s), hx("FFE680"), 2)
    face.add(band, INK, 2)
    face.add(button, WHITE, 2)
    face.add(ring(0, 0, 0.1 * s, 0.135 * s), hx("B8C2CE"), 1)


def laurel(face, col, r=0.62):
    for side in (-1, 1):
        for k in range(8):
            a = math.radians(90 + side * (28 + k * 17))
            cx, cy = math.cos(a) * r, math.sin(a) * r
            pts = [(math.sin(t / 20 * 2 * math.pi) * 0.045, math.cos(t / 20 * 2 * math.pi) * 0.11) for t in range(20)]
            face.add(poly(rot([(cx + x, cy + y) for x, y in pts], math.degrees(a) + side * 30, cx, cy)), col, 2)


def heads(d):
    did, series, field, rim, em, acc, pat = d
    f = Face(field, rim, pat, zlib.crc32(did.encode()) & 0xFFFF)
    E1, A1 = hx(em), hx(acc)
    if series in (E,) or did in ("tcg_shiny_fire", "tcg_shiny_water", "tcg_shiny_lightning"):
        scale = {"tcg_grass": 0.66, "tcg_water": 0.6, "tcg_shiny_water": 0.6, "tcg_fire": 0.56, "tcg_shiny_fire": 0.56}.get(did, 0.52)
        for mask, which in energy_symbol(did, scale):
            f.add(mask, A1 if which == "accent" else E1, 3)
        if series == X:
            _shiny_sparkles(f)
        return f
    if did == "tcg_poke_ball" or did == "tcg_shiny_poke_ball":
        ball(f, 0.6, em)
        if series == X:
            _shiny_sparkles(f)
        return f
    if did == "tcg_great_ball":
        ball(f, 0.6, em, acc, "great")
        return f
    if did == "tcg_ultra_ball":
        ball(f, 0.6, em, acc, "ultra")
        return f
    if did == "tcg_master_ball":
        ball(f, 0.6, em, acc, "master")
        return f
    if did in ("tcg_gold_foil", "tcg_silver_foil"):
        f.add(star(0, 0, 8, 0.66, 0.2, -90), E1, 3)
        f.add(star(0, 0, 4, 0.42, 0.12, -45), A1, 2)
        f.add(disc(0, 0, 0.12), E1, 2)
        return f
    if did == "tcg_rose_gold":
        petals = 0
        for k in range(5):
            a = math.radians(-90 + k * 72)
            petals |= disc(math.cos(a) * 0.3, math.sin(a) * 0.3, 0.27)
        f.add(petals, E1, 3)
        f.add(disc(0, 0, 0.17), A1, 2)
        return f
    if did == "tcg_pocket":
        f.add(ring(0, 0, 0.6, 0.66), hx("FFFFFF"), 0, True)
        top, bottom, band, button = ball_parts(0, 0, 0.5)
        f.add(top, E1, 0, True)
        f.add(bottom, hx("FFFFFF"), 0, True)
        f.add(band, A1, 0, True)
        f.add(button, hx("FFFFFF"), 0, True)
        f.add(disc(-0.18, -0.28, 0.07), hx("FFFFFF"), 0, True)
        return f
    if did == "tcg_gem":
        out = [(-0.6, -0.24), (-0.3, -0.6), (0.3, -0.6), (0.6, -0.24), (0.0, 0.66)]
        f.add(poly(out), hx("2A8FD8"), 3)
        f.add(poly([(-0.3, -0.6), (0.3, -0.6), (0.0, -0.24)]), hx("B9F0FF"), 1)
        f.add(poly([(-0.6, -0.24), (-0.3, -0.6), (0.0, -0.24)]), hx("6FD8FF"), 1)
        f.add(poly([(0.6, -0.24), (0.3, -0.6), (0.0, -0.24)]), hx("4FB8F0"), 1)
        f.add(poly([(-0.6, -0.24), (0.0, -0.24), (0.0, 0.66)]), hx("3AA6E8"), 1)
        f.add(poly([(0.6, -0.24), (0.0, -0.24), (0.0, 0.66)]), hx("1F6FB8"), 1)
        f.add(sparkle(0.36, -0.46, 0.14), hx("FFFFFF"), 0, True)
        return f
    if did == "tcg_retro_star":
        f.add(star(0, 0.03, 5, 0.6, 0.25), E1, 3)
        f.add(star(0, 0.03, 5, 0.32, 0.13), A1, 2)
        return f
    if did == "tcg_galaxy":
        _starfield(f, 40)
        def ell(rx, ry):
            return poly(rot([(math.cos(t / 48 * 2 * math.pi) * rx, math.sin(t / 48 * 2 * math.pi) * ry) for t in range(48)], -18))
        ringm = ell(0.66, 0.17) & ~ell(0.5, 0.1)
        front = ringm & ~rect(-1, -1, 1, -0.02)
        planet = disc(0, 0, 0.36)
        f.add(ringm & ~front & ~planet, A1, 1)
        f.add(planet, lambda u, v: mix(hx("FFE7A0"), hx("D8862A"), max(0.0, min(1.0, (u + v) * 0.9 + 0.5))), 3)
        f.add(front, A1, 1)
        return f
    if did == "tcg_champion_gold":
        crown = poly([(-0.55, 0.3), (-0.62, -0.32), (-0.3, -0.05), (0, -0.48), (0.3, -0.05), (0.62, -0.32), (0.55, 0.3)])
        f.add(crown, E1, 3)
        f.add(rect(-0.55, 0.3, 0.55, 0.44), hx("E8B730"), 2)
        for x, y in ((-0.62, -0.36), (0, -0.52), (0.62, -0.36)):
            f.add(disc(x, y, 0.07), A1, 1)
        f.add(disc(0, 0.37, 0.05), A1, 1)
        laurel(f, hx("FFF0B0"), 0.66)
        return f
    return f


def tails(d):
    did, series, field, rim, em, acc, pat = d
    f = Face(field, rim, pat, (zlib.crc32(did.encode()) + 7) & 0xFFFF)
    E1, A1 = hx(em), hx(acc)
    dark = hx(field[2])
    if series == E:
        rays = 0
        for k in range(12):
            rays |= poly([(0, 0)] + [(math.cos(math.radians(k * 30 + o)) * 0.66, math.sin(math.radians(k * 30 + o)) * 0.66) for o in (-6, 6)])
        f.add(rays & ~disc(0, 0, 0.3), E1, 2)
        f.add(ring(0, 0, 0.22, 0.3), A1, 2)
        top, bottom, band, button = ball_parts(0, 0, 0.18)
        f.add(top, A1, 1)
        f.add(band | button, E1, 1)
        return f
    if series == B:
        f.add(ring(0, 0, 0.56, 0.62), E1, 2)
        f.add(ring(0, 0, 0.42, 0.46), A1, 1)
        for k in range(4):
            a = math.radians(45 + k * 90)
            f.add(sparkle(math.cos(a) * 0.51, math.sin(a) * 0.51, 0.1), hx("FFFFFF"), 1)
        top, bottom, band, button = ball_parts(0, 0, 0.3)
        f.add(top, E1, 2)
        f.add(bottom, WHITE, 2)
        f.add(band, INK, 1)
        f.add(button, WHITE, 1)
        return f
    if series == F:
        laurel(f, E1, 0.6)
        if did == "tcg_rose_gold":
            f.add(heart(0, 0.02, 0.34), A1, 3)
        else:
            top, bottom, band, button = ball_parts(0, 0, 0.3)
            f.add(top, A1, 2)
            f.add(bottom, E1, 2)
            f.add(band, mul(dark, 0.8), 1)
            f.add(button, E1, 1)
        return f
    if did == "tcg_pocket":
        for k, (deg, col) in enumerate(((-24, "FFD34D"), (0, "FF4A5A"), (24, "5BC8F5"))):
            pts = [(-0.24, -0.34), (0.24, -0.34), (0.24, 0.34), (-0.24, 0.34)]
            pts = [(x, y - 0.06) for x, y in pts]
            pts = rot(pts, deg, 0, 0.42)
            f.add(poly(pts), hx("FFFFFF"), 0, True)
            inner = rot([(-0.19, -0.35), (0.19, -0.35), (0.19, 0.02), (-0.19, 0.02)], deg, 0, 0.42)
            f.add(poly(inner), hx(col), 0, True)
        f.add(ring(0, 0, 0.66, 0.7), hx("23324A"), 0, True)
        return f
    if did == "tcg_gem":
        for k in range(6):
            a = math.radians(-90 + k * 60)
            nxt = math.radians(-90 + (k + 1) * 60)
            tri = poly([(0, 0), (math.cos(a) * 0.62, math.sin(a) * 0.62), (math.cos(nxt) * 0.62, math.sin(nxt) * 0.62)])
            f.add(tri, mix(hx("4FD2FF"), hx("E070C8"), k / 5), 1)
        f.add(ngon(0, 0, 6, 0.26, -90), hx("FFFFFF"), 2)
        return f
    if did == "tcg_retro_star":
        stripes = 0
        for k in range(16):
            if k % 2 == 0:
                stripes |= poly([(0, 0)] + [(math.cos(math.radians(k * 22.5 + o)) * 0.6, math.sin(math.radians(k * 22.5 + o)) * 0.6) for o in (0, 22.5)])
        f.add(stripes & ~disc(0, 0, 0.26), A1, 1)
        top, bottom, band, button = ball_parts(0, 0, 0.26)
        f.add(top, E1, 2)
        f.add(bottom, WHITE, 2)
        f.add(band, INK, 1)
        f.add(button, WHITE, 1)
        return f
    if did == "tcg_galaxy":
        _starfield(f, 46)
        f.add(crescent(-0.12, 0, 0.5), E1, 3)
        pts = [(0.3, -0.42), (0.48, -0.2), (0.4, 0.08), (0.56, 0.3), (0.34, 0.46)]
        for x, y in pts:
            f.add(sparkle(x, y, 0.08), hx("FFFFFF"), 0, True)
        for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
            f.add(bar((x0 + x1) / 2, (y0 + y1) / 2, math.hypot(x1 - x0, y1 - y0), 0.012, math.degrees(math.atan2(y1 - y0, x1 - x0))),
                  hx("B8A8F0"), 0, True)
        return f
    if did == "tcg_champion_gold":
        cup = poly([(-0.42, -0.5), (0.42, -0.5), (0.34, -0.1), (0.12, 0.08), (-0.12, 0.08), (-0.34, -0.1)])
        f.add(ring(-0.42, -0.26, 0.1, 0.17) & ~rect(-0.36, -1, 1, 1), E1, 2)
        f.add(ring(0.42, -0.26, 0.1, 0.17) & ~rect(-1, -1, 0.36, 1), E1, 2)
        f.add(cup, E1, 3)
        f.add(rect(-0.06, 0.08, 0.06, 0.3), E1, 2)
        f.add(rect(-0.28, 0.3, 0.28, 0.42), hx("E8B730"), 2)
        f.add(star(0, -0.28, 5, 0.13, 0.055), A1, 1)
        laurel(f, hx("FFF0B0"), 0.66)
        return f
    if series == X:                                     # shiny reverse: a sparkle cluster on holo foil
        f.add(sparkle(0, 0, 0.6), hx("FFFFFF"), 3)
        f.add(sparkle(-0.36, -0.34, 0.22), E1, 2)
        f.add(sparkle(0.38, 0.32, 0.18), A1 if A1 != hx("3B3226") else E1, 2)
        f.add(ring(0, 0, 0.62, 0.66), E1, 1)
        return f
    return f


def _shiny_sparkles(f):
    for x, y, s in ((-0.48, -0.44, 0.16), (0.5, -0.36, 0.11), (0.42, 0.5, 0.13), (-0.5, 0.42, 0.09)):
        f.add(sparkle(x, y, s), hx("FFFFFF"), 0, True)


def _starfield(f, seed):
    rnd = random.Random(seed)
    dots = 0
    for _ in range(46):
        r = math.sqrt(rnd.random()) * 0.78
        a = rnd.random() * 2 * math.pi
        dots |= disc(math.cos(a) * r, math.sin(a) * r, rnd.choice((0.008, 0.012, 0.018)))
    f.add(dots, hx("FFFFFF"), 0, True)


# ============================================================================================ output

def downsample(inside, R, G, Bc, out):
    k = N // out
    bits = format(inside, "b")[::-1].ljust(NN, "0")
    px = bytearray(out * out * 4)
    for oy in range(out):
        for ox in range(out):
            n = 0
            sr = sg = sb = 0.0
            for y in range(oy * k, oy * k + k):
                base = y * N + ox * k
                for x in range(base, base + k):
                    if bits[x] == "1":
                        n += 1
                        sr += R[x]
                        sg += G[x]
                        sb += Bc[x]
            o = (oy * out + ox) * 4
            if n:
                px[o] = max(0, min(255, round(sr / n)))
                px[o + 1] = max(0, min(255, round(sg / n)))
                px[o + 2] = max(0, min(255, round(sb / n)))
                px[o + 3] = round(255 * n / (k * k))
    return px


def rim_texture(d):
    did, series, field, rim, em, acc, pat = d
    l, m, dk = (hx(c) for c in rim)
    px = bytearray(16 * 16 * 4)
    for y in range(16):
        for x in range(16):
            if series == X:
                hue = (y / 16 + x / 64) % 1.0
                c = colorsys.hsv_to_rgb(hue, 0.45, 1.0)
                c = mix(l, (c[0] * 255, c[1] * 255, c[2] * 255), 0.6)
            else:
                c = metal3(l, m, dk, 0.62 if y % 2 == 0 else 0.34)
            c = mul(c, 1.08 - abs(x - 7.5) / 7.5 * 0.2)
            o = (y * 16 + x) * 4
            px[o:o + 4] = bytes((max(0, min(255, round(c[0]))), max(0, min(255, round(c[1]))), max(0, min(255, round(c[2]))), 255))
    return px


def models():
    # a 12 px disc, 1.5 px thick: the two faces (round by their alpha) + a stepped rim of 5 boxes (side faces only)
    z0, z1 = 7.25, 8.75
    els = [{
        "from": [2, 2, z0], "to": [14, 14, z1],
        "faces": {"south": {"uv": [0, 0, 16, 16], "texture": "#heads"}, "north": {"uv": [0, 0, 16, 16], "texture": "#tails"}}
    }]
    for deg in (12, 30, 45, 60, 78):
        hw, hh = round(math.cos(math.radians(deg)) * 6, 2), round(math.sin(math.radians(deg)) * 6, 2)
        els.append({
            "from": [round(8 - hw, 2), round(8 - hh, 2), z0 + 0.02], "to": [round(8 + hw, 2), round(8 + hh, 2), z1 - 0.02],
            "faces": {
                "east": {"uv": [0, 0, 16, 16], "texture": "#rim"}, "west": {"uv": [0, 0, 16, 16], "texture": "#rim"},
                "up": {"uv": [0, 0, 16, 16], "texture": "#rim", "rotation": 90}, "down": {"uv": [0, 0, 16, 16], "texture": "#rim", "rotation": 90}
            }
        })
    first = DESIGNS[8][0]  # the Poke Ball coin is the default look
    write_json(ASSETS / "models" / "item" / "tcg_coin_base.json", {
        "gui_light": "front",
        "textures": {"heads": "tcgshop:item/coin/%s_heads" % first, "tails": "tcgshop:item/coin/%s_tails" % first,
                     "rim": "tcgshop:item/coin/%s_rim" % first, "particle": "tcgshop:item/coin/%s_rim" % first},
        "elements": els,
        "display": {
            "gui": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1.15, 1.15, 1.15]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.45, 0.45, 0.45]},
            "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
            "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [1, 1, 1]},
            "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 1], "scale": [0.45, 0.45, 0.45]},
            "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 3, 1], "scale": [0.45, 0.45, 0.45]},
            "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [0.55, 0.55, 0.55]},
            "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, 3.2, 1.13], "scale": [0.55, 0.55, 0.55]}
        }
    })
    overrides = []
    for i, d in enumerate(DESIGNS):
        did = d[0]
        write_json(ASSETS / "models" / "item" / "coins" / (did + ".json"), {
            "parent": "tcgshop:item/tcg_coin_base",
            "textures": {"heads": "tcgshop:item/coin/%s_heads" % did, "tails": "tcgshop:item/coin/%s_tails" % did,
                         "rim": "tcgshop:item/coin/%s_rim" % did, "particle": "tcgshop:item/coin/%s_rim" % did}
        })
        overrides.append({"predicate": {"custom_model_data": i + 1}, "model": "tcgshop:item/coins/" + did})
    write_json(ASSETS / "models" / "item" / "tcg_coin.json", {"parent": "tcgshop:item/tcg_coin_base", "overrides": overrides})


def main():
    import sys
    only = set(sys.argv[1:])
    models()
    for d in DESIGNS:
        did = d[0]
        if only and did not in only:
            continue
        for side, fn in (("heads", heads), ("tails", tails)):
            inside, R, G, Bc = fn(d).render()
            write_png(ASSETS / "textures" / "gui" / "coin" / ("%s_%s.png" % (did, side)), 128, 128, downsample(inside, R, G, Bc, 128))
            write_json(ASSETS / "textures" / "gui" / "coin" / ("%s_%s.png.mcmeta" % (did, side)), {"texture": {"blur": True, "clamp": True}})
            write_png(ASSETS / "textures" / "item" / "coin" / ("%s_%s.png" % (did, side)), 32, 32, downsample(inside, R, G, Bc, 32))
        write_png(ASSETS / "textures" / "item" / "coin" / ("%s_rim.png" % did), 16, 16, rim_texture(d))
        print("coin", did)


if __name__ == "__main__":
    main()
