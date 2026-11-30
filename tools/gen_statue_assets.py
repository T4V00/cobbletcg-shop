#!/usr/bin/env python3
"""
Generates the resources of the 7 luxury statues (1.2 overhaul, FEATURES_1_2.md C5): high-resolution textures
(64x64 metals / stone, 32x32 gems, animated glow and flames), multi-block models sliced per block, item models,
blockstates, loot tables, tags and the generated Java class luxury/StatueShapes.java (footprint cells, collision
boxes and particle emitters of every tier). Standard library only (PNG with zlib + struct).
Abstract, original designs (trophy, obelisk, orb, winged figure, crown, crystals, great orb): no Pokemon art.

Each statue is designed as one big set of cuboids in "world pixels" relative to the corner of its base block (the
bottom center block of the footprint): x/z from -16*r to 16+16*r (r = footprint radius), y from 0 to 16*height.
Axis-aligned cuboids are cut along block boundaries, every block of the footprint gets its own model (the inner
cut faces are dropped), rotated cuboids (wings, crystals) go whole to the block holding their center. Collision is
voxelised at 2 px and merged into boxes per block.

The pre-1.2 designs are kept as "legacy" models: statues placed before 1.2 keep their old 1-3 block footprint
(blockstate legacy=true) until their owner right-clicks them with enough room around (see StatueBlock).

Usage:  python -I -X utf8 tools/gen_statue_assets.py [--preview DIR]
Writes only inside common/src/main/resources and common/src/main/java/dev/tcgshop/luxury/StatueShapes.java
(--preview also writes one isometric PNG per statue to DIR). Idempotent.
"""
import json
import math
import random
import struct
import sys
import zlib
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
ROOT = PROJECT / "common" / "src" / "main" / "resources"
JAVA = PROJECT / "common" / "src" / "main" / "java" / "dev" / "tcgshop" / "luxury" / "StatueShapes.java"
A = ROOT / "assets" / "tcgshop"
D = ROOT / "data"
NS = "tcgshop"


# ====================================================================================== PNG

def write_png(path, px):
    """px: list of rows of (r, g, b, a)."""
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


# ====================================================================================== colour / noise helpers

def hexc(s):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16))


def clamp8(v):
    return max(0, min(255, int(round(v))))


def mix(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))


def ramp(t, stops):
    """stops: [(t, (r, g, b)), ...] sorted by t."""
    if t <= stops[0][0]:
        return stops[0][1]
    for (t0, c0), (t1, c1) in zip(stops, stops[1:]):
        if t <= t1:
            return mix(c0, c1, (t - t0) / max(1e-6, t1 - t0))
    return stops[-1][1]


def rgba(c, a=255):
    return (clamp8(c[0]), clamp8(c[1]), clamp8(c[2]), a)


def smooth(t):
    return t * t * (3 - 2 * t)


def vnoise(seed, n, px, py=None):
    """Tileable value noise n x n with px x py lattice cells (values 0..1)."""
    py = py or px
    rnd = random.Random(seed)
    g = [[rnd.random() for _ in range(px)] for _ in range(py)]
    out = []
    for y in range(n):
        fy = y * py / n
        iy = int(fy)
        ty = smooth(fy - iy)
        row = []
        for x in range(n):
            fx = x * px / n
            ix = int(fx)
            tx = smooth(fx - ix)
            a = g[iy % py][ix % px]
            b = g[iy % py][(ix + 1) % px]
            c = g[(iy + 1) % py][ix % px]
            d = g[(iy + 1) % py][(ix + 1) % px]
            row.append((a + (b - a) * tx) * (1 - ty) + (c + (d - c) * tx) * ty)
        out.append(row)
    return out


def fbm(seed, n, periods=(3, 6, 12, 24), amps=(0.45, 0.28, 0.17, 0.10)):
    layers = [vnoise(seed * 31 + i, n, p) for i, p in enumerate(periods)]
    tot = sum(amps)
    return [[sum(l[y][x] * a for l, a in zip(layers, amps)) / tot for x in range(n)] for y in range(n)]


def voronoi(seed, n, cells):
    """Tileable Voronoi: per pixel (nearest id, d1, d2) in pixels."""
    rnd = random.Random(seed)
    step = n / cells
    pts = []
    for gy in range(cells):
        for gx in range(cells):
            pts.append(((gx + 0.15 + rnd.random() * 0.7) * step, (gy + 0.15 + rnd.random() * 0.7) * step))
    out = []
    for y in range(n):
        row = []
        for x in range(n):
            best = []
            for i, (qx, qy) in enumerate(pts):
                dx = abs(x + 0.5 - qx)
                dy = abs(y + 0.5 - qy)
                dx = min(dx, n - dx)
                dy = min(dy, n - dy)
                best.append((dx * dx + dy * dy, i))
            best.sort()
            row.append((best[0][1], math.sqrt(best[0][0]), math.sqrt(best[1][0])))
        out.append(row)
    return out


WHITE = (255, 255, 255)


# ====================================================================================== textures

def tex_metal(seed, dark, base, light, n=64, sheen=0.20, brush=0.16, spec=0.80):
    """Brushed, polished metal: periodic diagonal sheen, horizontal brushing, soft mottling, specular sparks."""
    d, b, l = hexc(dark), hexc(base), hexc(light)
    streak = vnoise(seed + 1, n, 3, 24)
    mott = fbm(seed + 2, n)
    rnd = random.Random(seed)
    px = []
    for y in range(n):
        row = []
        for x in range(n):
            t = (0.52 + sheen * math.sin(2 * math.pi * (x + y) / n) + 0.08 * math.sin(2 * math.pi * (x - 2 * y) / n)
                 + brush * (streak[y][x] - 0.5) * 2 + 0.16 * (mott[y][x] - 0.5))
            c = ramp(t, [(0.0, d), (0.5, b), (0.95, l)])
            if t > spec:
                c = mix(c, WHITE, (t - spec) * 2.2)
            row.append(rgba(c))
        px.append(row)
    for _ in range(n // 8):
        x, y = rnd.randrange(n), rnd.randrange(n)
        px[y][x] = rgba(mix(px[y][x][:3], WHITE, 0.75))
    return px


def tex_trim(seed, dark, base, light, n=64):
    """Gilded moulding that reads well in any thin slice: fine vertical ribs, a bead every 8 texels, bevel light."""
    d, b, l = hexc(dark), hexc(base), hexc(light)
    mott = fbm(seed, n, (4, 8), (0.6, 0.4))
    px = []
    for y in range(n):
        row = []
        for x in range(n):
            ry = y % 8
            rib = 0.5 + 0.5 * math.cos(2 * math.pi * x / 4.0)            # ribs, 1 model px period
            bev = 1.0 - ry / 7.0                                            # light from the top of each 2 px row
            t = 0.30 + 0.30 * bev + 0.18 * rib + 0.2 * (mott[y][x] - 0.5)
            # beads: a round highlight on rows 2..5 every 8 texels
            bx, by = (x % 8) - 3.5, ry - 3.5
            r = math.sqrt(bx * bx + by * by)
            if r < 2.6:
                t = 0.45 + 0.55 * (1 - r / 2.6) - 0.15 * (bx + by) / 3.5
            if ry == 7:
                t *= 0.55                                                   # groove under each row
            c = ramp(t, [(0.0, d), (0.5, b), (1.0, l)])
            if t > 0.85:
                c = mix(c, WHITE, (t - 0.85) * 2.5)
            row.append(rgba(c))
        px.append(row)
    return px


def tex_stone(seed, base, vein, dark, n=64, veins=3.0, glint=None):
    """Veined, polished stone (marble, obsidian, netherite block): tileable turbulence veins."""
    b, v, d = hexc(base), hexc(vein), hexc(dark)
    turb = fbm(seed, n)
    tone = fbm(seed + 7, n, (2, 4, 8), (0.5, 0.3, 0.2))
    rnd = random.Random(seed)
    px = []
    for y in range(n):
        row = []
        for x in range(n):
            s = math.sin(2 * math.pi * ((x + y * 0.5) / n * veins + turb[y][x] * 2.2))
            vein_k = max(0.0, 1 - abs(s) * 7.0)
            c = mix(b, d, (tone[y][x] - 0.35) * 0.9)
            c = mix(c, v, vein_k * 0.85)
            row.append(rgba(c))
        px.append(row)
    if glint:
        g = hexc(glint)
        for _ in range(n // 3):
            x, y = rnd.randrange(n), rnd.randrange(n)
            px[y][x] = rgba(mix(px[y][x][:3], g, 0.8))
    return px


def tex_carved(seed, base, vein, dark, groove, inlay=None, n=64):
    """Carved panel (one per block): veined stone with a sunken frame, a meander band and a centre rosette.
    The engraving is a dark groove with a lit lower lip; with inlay, the grooves are filled with metal."""
    px = tex_stone(seed, base, vein, dark, n)
    gcol, lip = hexc(groove), mix(hexc(base), WHITE, 0.45)
    inl = hexc(inlay) if inlay else None

    def cut(x, y, strength=1.0):
        if 0 <= x < n and 0 <= y < n:
            if inl:
                hl = 0.35 + 0.4 * ((x + y) % 7 == 0)
                px[y][x] = rgba(mix(inl, WHITE, hl * strength * 0.6))
            else:
                px[y][x] = rgba(mix(px[y][x][:3], gcol, 0.75 * strength))
                if y + 1 < n:
                    px[y + 1][x] = rgba(mix(px[y + 1][x][:3], lip, 0.45 * strength))

    # frame
    for i in range(4, n - 4):
        cut(i, 4)
        cut(i, n - 5)
        cut(4, i)
        cut(n - 5, i)
    for i in range(7, n - 7):
        cut(i, 7, 0.6)
        cut(i, n - 8, 0.6)
        cut(7, i, 0.6)
        cut(n - 8, i, 0.6)
    # meander (Greek key) band along the top and bottom inside the frame
    unit = [(0, 0), (1, 0), (2, 0), (3, 0), (3, 1), (3, 2), (2, 2), (1, 2), (1, 3), (1, 4), (2, 4), (3, 4), (4, 4),
            (5, 4), (5, 3), (5, 2), (5, 1), (5, 0), (6, 0), (7, 0)]
    for band_y in (10, n - 16):
        for ox in range(10, n - 12, 8):
            for (ux, uy) in unit:
                cut(ox + ux, band_y + uy, 0.9)
    # centre rosette: two rings and 8 petals
    cx = cy = n / 2 - 0.5
    for y in range(n):
        for x in range(n):
            r = math.hypot(x - cx, y - cy)
            a = math.atan2(y - cy, x - cx)
            if abs(r - 9.5) < 0.6 or abs(r - 4.0) < 0.6:
                cut(x, y, 0.9)
            elif 4.6 < r < 9.0 and abs(math.sin(a * 4)) < 0.12:
                cut(x, y, 0.7)
    return px


def tex_plaque(seed, dark, base, light, n=64):
    """Engraved name plate (mapped whole on the plaque): bevelled border, two rows of abstract glyphs, a star."""
    d, b, l = hexc(dark), hexc(base), hexc(light)
    px = tex_metal(seed, hexc_s(d), hexc_s(b), hexc_s(l), n, sheen=0.12, brush=0.10)
    rnd = random.Random(seed)
    for y in range(n):
        for x in range(n):
            e = min(x, y, n - 1 - x, n - 1 - y)
            if e < 3:
                k = 0.45 if (x < y and x + y < n) or (x >= y and x + y >= n) else -0.35
                if x <= e or y <= e:
                    k = 0.45
                if x >= n - 1 - e or y >= n - 1 - e:
                    k = -0.4
                px[y][x] = rgba(mix(px[y][x][:3], WHITE if k > 0 else d, abs(k)))
            elif e == 5:
                px[y][x] = rgba(mix(px[y][x][:3], d, 0.6))
    # glyph rows (no real letters: little engraved strokes)
    for row_y in (n // 2 - 9, n // 2 + 5):
        x = 10
        while x < n - 12:
            w = rnd.choice((2, 3, 4))
            for gx in range(w):
                for gy in range(5):
                    if rnd.random() < 0.55 or gy in (0, 4) and gx == 0:
                        px[row_y + gy][x + gx] = rgba(mix(px[row_y + gy][x + gx][:3], d, 0.7))
            x += w + 2
    # small star on top
    sx, sy = n // 2, 13
    for i in range(-4, 5):
        for (xx, yy) in ((sx + i, sy), (sx, sy + i)):
            px[yy][xx] = rgba(mix(px[yy][xx][:3], l, 0.9))
    return px


def hexc_s(c):
    return "%02X%02X%02X" % tuple(clamp8(v) for v in c)


def tex_gem(seed, dark, base, light, n=32):
    """Cut gem seen from the front (mapped whole on each face): table, radiating facets, girdle, specular glint."""
    d, b, l = hexc(dark), hexc(base), hexc(light)
    rnd = random.Random(seed)
    c0 = (n - 1) / 2.0
    px = []
    for y in range(n):
        row = []
        for x in range(n):
            dx, dy = x - c0, y - c0
            r = max(abs(dx), abs(dy)) / c0
            ang = math.atan2(dy, dx)
            facet = int(((ang + math.pi) / (2 * math.pi)) * 8) % 8
            if r < 0.42:
                t = 0.62 + 0.18 * (-(dx + dy) / n)                       # table
            elif r < 0.9:
                t = 0.30 + 0.45 * ((facet * 37 % 8) / 7.0) * (1 - (r - 0.42))
            else:
                t = 0.12                                                   # girdle
            t += (rnd.random() - 0.5) * 0.06
            c = ramp(t, [(0.0, d), (0.5, b), (1.0, l)])
            row.append(rgba(c))
        px.append(row)
    # glints
    for (gx, gy, s) in ((int(n * 0.3), int(n * 0.28), 3), (int(n * 0.68), int(n * 0.62), 1)):
        for i in range(-s, s + 1):
            for (xx, yy) in ((gx + i, gy), (gx, gy + i)):
                px[yy][xx] = rgba(mix(px[yy][xx][:3], WHITE, 1 - abs(i) / (s + 1.5)))
    return px


def tex_crystal(seed, dark, base, light, n=64, cells=3):
    """Large crystal body (emerald, amethyst, diamond): tileable Voronoi facets with bright edges and inner depth."""
    d, b, l = hexc(dark), hexc(base), hexc(light)
    vor = voronoi(seed, n, cells)
    rnd = random.Random(seed)
    shade = [rnd.random() for _ in range(cells * cells)]
    px = []
    for y in range(n):
        row = []
        for x in range(n):
            i, d1, d2 = vor[y][x]
            edge = d2 - d1
            t = 0.22 + 0.5 * shade[i] + 0.18 * math.sin(2 * math.pi * (x - y) / n) + 0.25 * (1 - min(1.0, d1 / (n / cells)))
            if edge < 0.8:
                t = 0.5 * t + 0.48
            elif edge < 2.0:
                t = min(1.0, t + 0.12)
            c = ramp(t, [(0.0, d), (0.55, b), (1.0, l)])
            if t >= 0.9:
                c = mix(c, WHITE, (t - 0.9) * 3)
            row.append(rgba(c))
        px.append(row)
    for _ in range(n // 4):
        x, y = rnd.randrange(n), rnd.randrange(n)
        px[y][x] = rgba(mix(px[y][x][:3], WHITE, 0.8))
    return px


def tex_feather(seed, dark, base, light, n=64):
    """Overlapping feather scales (rows of rounded tips, 2 px each), soft white-gold with barbs."""
    d, b, l = hexc(dark), hexc(base), hexc(light)
    mott = fbm(seed, n, (4, 8), (0.6, 0.4))
    px = []
    for y in range(n):
        row = []
        for x in range(n):
            ry = y % 8
            ox = 4 if (y // 8) % 2 else 0
            fx = ((x + ox) % 8) - 3.5
            r = math.hypot(fx, (ry - 1.0) * 1.1)
            t = 0.75 - 0.08 * ry + 0.12 * (mott[y][x] - 0.5)
            if r > 4.0:
                t -= 0.25                                                   # shadow of the scale above
            if abs(fx) < 0.6:
                t += 0.12                                                   # shaft
            elif (x + y) % 3 == 0:
                t -= 0.06                                                   # barbs
            c = ramp(t, [(0.0, d), (0.55, b), (1.0, l)])
            row.append(rgba(c))
        px.append(row)
    return px


def tex_feather_fit(seed, dark, base, light, n=32):
    """One whole feather (mapped on each feather bar, length along v): shaft, chevron barbs, darker rim and ends."""
    d, b, l = hexc(dark), hexc(base), hexc(light)
    mott = fbm(seed, n, (4, 8), (0.6, 0.4))
    c0 = (n - 1) / 2
    px = []
    for y in range(n):
        row = []
        for x in range(n):
            fx = (x - c0) / c0
            fy = y / (n - 1)
            t = 0.62 + 0.15 * (1 - fy) + 0.12 * (mott[y][x] - 0.5) - 0.18 * abs(fx)
            if abs(fx) < 0.09:
                t = 0.95
            elif (y + abs(x - c0) * 0.9) % 4 < 1.1:
                t -= 0.16
            if abs(fx) > 0.84 or fy < 0.05 or fy > 0.95:
                t -= 0.22
            row.append(rgba(ramp(t, [(0.0, d), (0.55, b), (1.0, l)])))
        px.append(row)
    return px


def tex_lacquer(seed, dark, base, light, star, n=64):
    """Deep polished lacquer (MasterBall orb): strong sheen and tiny golden star specks."""
    px = tex_metal(seed, dark, base, light, n, sheen=0.26, brush=0.05, spec=0.86)
    rnd = random.Random(seed + 5)
    s = hexc(star)
    for _ in range(14):
        x, y = rnd.randrange(1, n - 1), rnd.randrange(1, n - 1)
        px[y][x] = rgba(mix(s, WHITE, 0.4))
        for (xx, yy) in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
            px[yy][xx] = rgba(mix(px[yy][xx][:3], s, 0.55))
    return px


def tex_velvet(seed, base, dark, n=32):
    """Tufted velvet cushion: soft noise and a diamond button pattern."""
    b, d = hexc(base), hexc(dark)
    mott = fbm(seed, n, (4, 8, 16), (0.5, 0.3, 0.2))
    px = []
    for y in range(n):
        row = []
        for x in range(n):
            u, v = (x + y) % 16, (x - y) % 16
            fold = min(u, 16 - u, v, 16 - v) / 8.0
            t = 0.35 + 0.45 * fold + 0.25 * (mott[y][x] - 0.5)
            c = mix(d, b, t)
            if fold < 0.08:
                c = mix(c, d, 0.6)
            row.append(rgba(c))
        px.append(row)
    for y in range(0, n, 16):
        for x in range(0, n, 16):
            for (xx, yy) in ((x, y), ((x + 8) % n, (y + 8) % n)):
                px[yy][xx] = rgba(mix(hexc("F2C230"), WHITE, 0.3))
    return px


def anim_glow(seed, core, edge, n=32, frames=8):
    """Emissive accent, 8 animation frames: pulsing hot centre and drifting sparks (opaque: solid layer)."""
    c, e = hexc(core), hexc(edge)
    rnd = random.Random(seed)
    sparks = [(rnd.random() * n, rnd.random() * n, rnd.random() * 2 * math.pi) for _ in range(7)]
    rows = []
    for f in range(frames):
        pulse = 0.5 + 0.5 * math.sin(2 * math.pi * f / frames)
        for y in range(n):
            row = []
            for x in range(n):
                dist = math.hypot(x - (n - 1) / 2, y - (n - 1) / 2) / (n * 0.66)
                col = mix(mix(c, WHITE, 0.25 + 0.35 * pulse), e, min(1.0, dist * (1.1 - 0.25 * pulse)))
                row.append(rgba(col))
            rows.append(row)
        for (sx, sy, ph) in sparks:
            x = int(sx + 2 * math.cos(ph + f * 0.8)) % n
            y = int(sy - f * n / frames / 2) % n
            rows[f * n + y][x] = (255, 255, 255, 255)
    return rows


def anim_flame(seed, hot, mid, tip, n=32, frames=8):
    """Opaque stylised flame, 8 frames: white-hot bottom to coloured tips, rising flicker bands."""
    h, m, t_ = hexc(hot), hexc(mid), hexc(tip)
    noise = vnoise(seed, n, 4, 8)
    rows = []
    for f in range(frames):
        for y in range(n):
            row = []
            for x in range(n):
                ny = (y + f * n // frames) % n
                flick = noise[ny][x]
                height = 1 - y / (n - 1)                                     # 1 at the top
                k = height * 0.85 + (flick - 0.5) * 0.45
                col = ramp(k, [(0.0, WHITE), (0.25, h), (0.6, m), (1.0, t_)])
                row.append(rgba(col))
            rows.append(row)
    return rows


ANIMATED = {}  # texture name -> frametime


def textures():
    T = {}
    # metals (main bodies)
    T["statue_bronze"] = lambda: tex_metal(11, "4A2810", "B0682E", "F2B57A")
    T["statue_bronze_dark"] = lambda: tex_metal(12, "1E0E04", "4A2A12", "7A4A26", sheen=0.1)
    T["statue_silver"] = lambda: tex_metal(21, "5E6570", "C3C9D2", "FAFCFF")
    T["statue_gold"] = lambda: tex_metal(31, "7A4E06", "E8B42A", "FFF2A8")
    T["statue_platinum"] = lambda: tex_metal(41, "56687A", "C6D6E2", "F4FBFF", sheen=0.24)
    T["statue_netherite"] = lambda: tex_metal(51, "17121A", "443A44", "7E6E7C", sheen=0.16)
    T["statue_masterball"] = lambda: tex_lacquer(61, "1E0838", "5E22A8", "C08CFF", "FFD866")
    # gilded trims
    T["statue_bronze_trim"] = lambda: tex_trim(13, "4E2A0E", "A86230", "F5C08A")
    T["statue_silver_trim"] = lambda: tex_trim(23, "4E545E", "B4BBC6", "FFFFFF")
    T["statue_gold_trim"] = lambda: tex_trim(33, "6E4404", "D9A520", "FFF4B0")
    T["statue_emerald_trim"] = lambda: tex_trim(43, "5E4006", "D8A82A", "FFF0A0")
    T["statue_diamond_trim"] = lambda: tex_trim(53, "4A6A7A", "D6E8F0", "FFFFFF")
    T["statue_netherite_trim"] = lambda: tex_trim(54, "120E14", "4A3E4A", "C9A04A")
    T["statue_masterball_gold"] = lambda: tex_trim(63, "6A4004", "E2AE2A", "FFF6C0")
    # stone
    T["statue_marble"] = lambda: tex_stone(71, "ECE8E0", "A9A196", "C9C2B6")
    T["statue_obsidian"] = lambda: tex_stone(72, "1C1226", "6A44A0", "0A0610", glint="B48CFF")
    T["statue_netherite_block"] = lambda: tex_stone(73, "2C2428", "5A4A50", "141012", veins=2.0)
    T["statue_marble_carved"] = lambda: tex_carved(74, "ECE8E0", "B9B2A6", "C9C2B6", "6E665C")
    T["statue_obsidian_inlay"] = lambda: tex_carved(75, "1C1226", "4E3478", "0A0610", "000000", inlay="E8B640")
    T["statue_netherite_carved"] = lambda: tex_carved(76, "2C2428", "4A3C42", "141012", "000000", inlay="B07CF0")
    # plaques
    T["statue_plaque_bronze"] = lambda: tex_plaque(81, "3E2008", "A86230", "F5C08A")
    T["statue_plaque_silver"] = lambda: tex_plaque(82, "4E545E", "BCC2CC", "FFFFFF")
    T["statue_plaque_gold"] = lambda: tex_plaque(83, "6A4204", "E0AC28", "FFF4B0")
    T["statue_plaque_platinum"] = lambda: tex_plaque(84, "4A6070", "CFDDE8", "FFFFFF")
    # gems (mapped whole)
    T["statue_gem_ruby"] = lambda: tex_gem(91, "4A0410", "D0203A", "FF9AAA")
    T["statue_gem_sapphire"] = lambda: tex_gem(92, "06124A", "2A58D8", "A8C8FF")
    T["statue_gem_emerald"] = lambda: tex_gem(93, "04381A", "1FBF62", "A8FFCC")
    T["statue_gem_diamond"] = lambda: tex_gem(94, "3A8AA0", "BFF4FF", "FFFFFF")
    T["statue_gem_amethyst"] = lambda: tex_gem(95, "2E0A52", "A050E0", "F0C8FF")
    # crystal bodies
    T["statue_emerald"] = lambda: tex_crystal(101, "0A5A2C", "27C46A", "B4FFD2")
    T["statue_diamond"] = lambda: tex_crystal(102, "2A8C9C", "8EEAF4", "F2FFFF")
    T["statue_amethyst"] = lambda: tex_crystal(103, "3A1462", "9A5CD0", "E8C8FF")
    T["statue_velvet"] = lambda: tex_velvet(111, "B01830", "3A0410")
    T["statue_feather"] = lambda: tex_feather_fit(112, "7A5A20", "EEDCA6", "FFFFFF")
    T["statue_emerald_polished"] = lambda: tex_metal(113, "06361A", "1FA858", "9CF5C4", sheen=0.24, brush=0.06, spec=0.84)
    # animated emissive parts
    T["statue_amethyst_glow"] = lambda: anim_glow(121, "E8C0FF", "8A3CD8")
    T["statue_masterball_glow"] = lambda: anim_glow(122, "FF9CF4", "A83CFF")
    T["statue_glow_gold"] = lambda: anim_glow(123, "FFF4B8", "FFA820")
    T["statue_glow_emerald"] = lambda: anim_glow(124, "C8FFE0", "20D070")
    T["statue_glow_diamond"] = lambda: anim_glow(125, "F0FFFF", "40D8F0")
    T["statue_flame"] = lambda: anim_flame(131, "FFE070", "FF8A1A", "C8300A")
    T["statue_flame_soul"] = lambda: anim_flame(132, "D8FFFF", "6AD0F0", "5A30C8")
    T["statue_flame_magenta"] = lambda: anim_flame(133, "FFD0F8", "F050D0", "7A10C0")
    for k in ("statue_amethyst_glow", "statue_masterball_glow", "statue_glow_gold", "statue_glow_emerald", "statue_glow_diamond"):
        ANIMATED[k] = 3
    for k in ("statue_flame", "statue_flame_soul", "statue_flame_magenta"):
        ANIMATED[k] = 2
    return T


# ====================================================================================== design DSL

CX = CZ = 8.0
CORNERS = ((-1, -1), (1, -1), (-1, 1), (1, 1))


class Design:
    def __init__(self, key, radius, height):
        self.key, self.radius, self.height = key, radius, height
        self.els = []
        self.emit = []

    def box(self, f, t, tex, glow=False, rot=None, fit=False, solid=True, uvrot=0):
        f = [float(v) for v in f]
        t = [float(v) for v in t]
        for i in range(3):
            if f[i] > t[i]:
                f[i], t[i] = t[i], f[i]
        self.els.append({"f": f, "t": t, "tex": tex, "glow": glow, "rot": rot, "fit": fit, "solid": solid, "uvrot": uvrot})
        return self

    def c(self, hx, y0, y1, tex, hz=None, cx=CX, cz=CZ, **kw):
        hz = hx if hz is None else hz
        return self.box((cx - hx, y0, cz - hz), (cx + hx, y1, cz + hz), tex, **kw)

    def oct(self, h, y0, y1, tex, cx=CX, cz=CZ, k=0.70, **kw):
        """Rounded square section: two crossed boxes."""
        self.c(h, y0, y1, tex, h * k, cx, cz, **kw)
        self.c(h * k, y0, y1, tex, h, cx, cz, **kw)

    def sphere(self, cx, cy, cz, r, tex, step=1.0, k=0.70, y_from=None, y_to=None, **kw):
        n = int(round(2 * r / step))
        for i in range(n):
            y0 = cy - r + i * step
            y1 = y0 + step
            if y_from is not None and y1 <= y_from:
                continue
            if y_to is not None and y0 >= y_to:
                continue
            ym = (y0 + y1) / 2 - cy
            h = math.sqrt(max(0.0, r * r - ym * ym))
            h = max(0.75, round(h * 4) / 4)
            self.oct(h, max(y0, y_from) if y_from is not None else y0, min(y1, y_to) if y_to is not None else y1,
                     tex, cx, cz, k, **kw)

    def ring_xz(self, cx, cy, cz, R, n, size, tex, tilt_z=0.0, phase=0.0, **kw):
        """Bead ring around the vertical axis (optionally tilted around z)."""
        ct, st = math.cos(math.radians(tilt_z)), math.sin(math.radians(tilt_z))
        for i in range(n):
            a = 2 * math.pi * i / n + phase
            x, z = R * math.cos(a), R * math.sin(a)
            y = 0.0
            x, y = x * ct - y * st, x * st + y * ct
            s = size / 2
            self.box((cx + x - s, cy + y - s, cz + z - s), (cx + x + s, cy + y + s, cz + z + s), tex, **kw)

    def ring_xy(self, cx, cy, z0, z1, R, n, size, tex, **kw):
        """Bead ring standing in the x/y plane (halo, meridian)."""
        for i in range(n):
            a = 2 * math.pi * i / n
            x, y = R * math.cos(a), R * math.sin(a)
            s = size / 2
            self.box((cx + x - s, cy + y - s, z0), (cx + x + s, cy + y + s, z1), tex, **kw)

    def emitter(self, x, y, z, kind):
        self.emit.append((x, y, z, kind))

    def steps(self, levels, trim="trim"):
        """levels: [(half, y0, y1, tex[, edged])] centred square slabs; edged ones get a thin gilded band along their
        top edge (it shows as a moulding on the riser and a hairline on the tread)."""
        for lv in levels:
            h, y0, y1, tex = lv[:4]
            self.c(h, y0, y1, tex)
            if len(lv) > 4 and lv[4]:
                self.c(h + 0.35, max(y0, y1 - 0.9), y1 - 0.06, trim)

    def gem(self, x, y, z, s, tex, face="north", depth=0.5, diamond=True):
        """Small gem set into a face: square or (diamond=True) turned 45 degrees in the face plane."""
        h = s / 2
        if face == "north":
            f, t, rot = (x - h, y - h, z - depth), (x + h, y + h, z), ("z", 45, x, y, z)
        elif face == "south":
            f, t, rot = (x - h, y - h, z), (x + h, y + h, z + depth), ("z", 45, x, y, z)
        elif face == "west":
            f, t, rot = (x - depth, y - h, z - h), (x, y + h, z + h), ("x", 45, x, y, z)
        else:
            f, t, rot = (x, y - h, z - h), (x + depth, y + h, z + h), ("x", 45, x, y, z)
        self.box(f, t, tex, rot=rot if diamond else None, fit=True)


def octahedron(d, cx, cy, cz, r, h_up, h_down, tex, glow=False):
    """Cut-gem silhouette: turned 45 degrees around y, layered up and down from the girdle."""
    lay = 5
    for i in range(lay):
        k0 = i / lay
        s = r * (1 - k0)
        d.box((cx - s, cy + h_up * k0, cz - s), (cx + s, cy + h_up * (i + 1) / lay, cz + s), tex, glow=glow,
              rot=("y", 45, cx, cy, cz), fit=True)
        d.box((cx - s, cy - h_down * (i + 1) / lay, cz - s), (cx + s, cy - h_down * k0, cz + s), tex, glow=glow,
              rot=("y", 45, cx, cy, cz), fit=True)


# -------------------------------------------------------------------------------------- 1 · Bronze: trophy

def design_bronze():
    d = Design("bronze", 0, 2)
    d.c(7.5, 0, 1.5, "base")
    d.c(7, 1.5, 2.25, "trim")
    d.c(6, 2.25, 10, "carved")
    for sx, sz in CORNERS:                                            # bronze corner posts
        d.c(0.85, 2.25, 10, "trim", cx=CX + sx * 5.6, cz=CZ + sz * 5.6)
    d.box((5, 4, 1.6), (11, 8, 2.05), "plaque", fit=True)              # front plate
    d.c(6.5, 10, 11, "trim")
    d.c(5.6, 11, 11.75, "base")
    # trophy
    d.oct(3.2, 11.75, 12.75, "main")
    d.oct(2.2, 12.75, 13.5, "trim")
    d.c(1, 13.5, 17, "main")
    d.oct(1.8, 14.6, 15.6, "trim")                                     # knot
    for (y0, y1, h) in ((17, 18, 2.6), (18, 19, 3.6), (19, 20.5, 4.4), (20.5, 25, 5.0), (25, 26.5, 5.4)):
        d.oct(h, y0, y1, "main")
    d.oct(4.6, 25.6, 26.6, "inner", k=0.8)                             # dark inside of the cup
    # rim as four bars around the dark inside
    d.box((2.3, 26.5, 2.3), (13.7, 27.6, 3.4), "trim")
    d.box((2.3, 26.5, 12.6), (13.7, 27.6, 13.7), "trim")
    d.box((2.3, 26.5, 3.4), (3.4, 27.6, 12.6), "trim")
    d.box((12.6, 26.5, 3.4), (13.7, 27.6, 12.6), "trim")
    d.c(5.3, 22.5, 23.3, "trim")                                      # engraved band
    for sx in (-1, 1):                                                 # handles
        x_out = CX + sx * 7.1
        d.box((x_out - 0.6, 19.5, 7.2), (x_out + 0.6, 25.0, 8.8), "trim")
        d.box((CX + sx * 5.0, 24.0, 7.2), (x_out, 25.0, 8.8), "trim")
        d.box((CX + sx * 4.6, 19.5, 7.2), (x_out, 20.5, 8.8), "trim")
    d.gem(8, 21.2, 3.0, 2.2, "gem")
    d.gem(8, 21.2, 13.0, 2.2, "gem", face="south")
    return d


# -------------------------------------------------------------------------------------- 2 · Silver: obelisk

def design_silver():
    d = Design("silver", 0, 3)
    d.c(8, 0, 1.5, "base")
    d.c(7.25, 1.5, 3, "base")
    d.c(6.75, 3, 3.75, "trim")
    d.c(6, 3.75, 12, "carved")
    for sx, sz in CORNERS:
        d.c(0.9, 3.75, 12, "trim", cx=CX + sx * 5.5, cz=CZ + sz * 5.5)
    d.box((4.5, 5, 1.6), (11.5, 10.5, 2.05), "plaque", fit=True)
    d.box((4.5, 5, 13.95), (11.5, 10.5, 14.4), "plaque", fit=True)
    d.box((1.6, 5, 4.5), (2.05, 10.5, 11.5), "plaque", fit=True)
    d.box((13.95, 5, 4.5), (14.4, 10.5, 11.5), "plaque", fit=True)
    d.c(6.75, 12, 13, "trim")
    d.c(6, 13, 13.75, "base")
    for sx, sz in CORNERS:                                            # corner orbs
        x, z = CX + sx * 5.2, CZ + sz * 5.2
        d.oct(0.9, 13.75, 14.25, "trim", cx=x, cz=z)
        d.sphere(x, 15.25, z, 1.1, "main", step=0.55)
    d.c(4, 13.75, 15.5, "trim")
    d.c(3.25, 15.5, 24, "main")
    d.c(2.75, 24, 32, "main")
    d.c(2.25, 32, 39, "main")
    d.c(1.75, 39, 43, "main")
    for (y, h) in ((23.5, 3.55), (31.5, 3.05), (38.5, 2.55)):
        d.c(h, y, y + 1, "trim")
    # engraved glyph panels on the first shaft segment
    d.box((5.75, 17, 4.5), (10.25, 22.5, 4.8), "plaque", fit=True)
    d.box((5.75, 17, 11.2), (10.25, 22.5, 11.5), "plaque", fit=True)
    d.box((4.5, 17, 5.75), (4.8, 22.5, 10.25), "plaque", fit=True)
    d.box((11.2, 17, 5.75), (11.5, 22.5, 10.25), "plaque", fit=True)
    d.gem(8, 28, 5.25, 2.0, "gem")
    d.gem(8, 28, 10.75, 2.0, "gem", face="south")
    d.gem(5.25, 28, 8, 2.0, "gem", face="west")
    d.gem(10.75, 28, 8, 2.0, "gem", face="east")
    d.c(1.25, 43, 44.5, "trim")
    d.c(0.8, 44.5, 45.75, "trim")
    octahedron(d, 8, 46.4, 8, 0.9, 1.4, 0.6, "gem")
    return d


# -------------------------------------------------------------------------------------- 3 · Gold: orb on a column

def design_gold():
    d = Design("gold", 1, 3)
    d.steps([(23, 0, 2, "base", True), (20, 2, 4.5, "base", True), (17, 4.5, 7, "base", True),
             (13, 7, 13, "carved"), (13.5, 13, 14, "trim"), (12.6, 14, 14.6, "base")])
    d.box((2, 8, -5.45), (14, 12, -4.95), "plaque", fit=True)
    d.box((2, 8, 20.95), (14, 12, 21.45), "plaque", fit=True)
    for sx, sz in CORNERS:                                            # gilded lanterns on the third step
        x, z = CX + sx * 15, CZ + sz * 15
        d.c(1.6, 7, 8, "trim", cx=x, cz=z)
        d.c(1.0, 8, 12.5, "main", cx=x, cz=z)
        d.c(1.6, 12.5, 13.5, "trim", cx=x, cz=z)
        d.c(0.8, 13.5, 15.2, "glow", cx=x, cz=z, glow=True)
        d.c(1.2, 15.2, 15.9, "trim", cx=x, cz=z)
        d.emitter(x, 15.0, z, "flame")
    # column
    d.c(6, 14.6, 16.2, "trim")
    d.c(4.5, 16.2, 30.5, "main")
    for off in (-2.5, 2.5):                                            # flutes
        d.box((CX + off - 0.5, 16.2, 3.1), (CX + off + 0.5, 30.5, 3.5), "trim")
        d.box((CX + off - 0.5, 16.2, 12.5), (CX + off + 0.5, 30.5, 12.9), "trim")
        d.box((3.1, 16.2, CZ + off - 0.5), (3.5, 30.5, CZ + off + 0.5), "trim")
        d.box((12.5, 16.2, CZ + off - 0.5), (12.9, 30.5, CZ + off + 0.5), "trim")
    d.c(5.2, 23, 24, "trim")
    d.c(5.6, 30.5, 32, "trim")
    d.c(4.6, 32, 33, "main")
    # orb, equator band, front ruby, bead meridian
    d.sphere(8, 39.5, 8, 6.5, "main", step=1.0)
    d.oct(6.85, 38.9, 40.1, "trim")
    d.gem(8, 39.5, 1.15, 2.4, "gem")
    d.gem(8, 39.5, 14.85, 2.4, "gem", face="south")
    d.ring_xy(8, 39.5, 7.4, 8.6, 7.3, 18, 1.1, "trim")
    return d


# -------------------------------------------------------------------------------------- 4 · Emerald: winged figure

def feather(d, side, ax, ay, theta, L, w, z0, tex, overlap=1.0, edge=None):
    """Bar of length L hanging from (ax, ay) at theta degrees from straight down towards the outside (side -1 = -x).
    Minecraft only rotates by multiples of 22.5 up to 45, so between 45 and 135 a horizontal bar is turned instead."""
    a = math.radians(theta)
    dx, dy = side * math.sin(a), -math.cos(a)
    cxm, cym = ax + dx * (L / 2 - overlap), ay + dy * (L / 2 - overlap)
    vertical = abs(theta) <= 45 or abs(theta) >= 135
    if vertical:
        ang = side * theta if abs(theta) <= 45 else side * (theta - 180)
        f, t = (cxm - w / 2, cym - L / 2, z0), (cxm + w / 2, cym + L / 2, z0 + 1.1)
    else:
        ang = side * (theta - 90)
        f, t = (cxm - L / 2, cym - w / 2, z0), (cxm + L / 2, cym + w / 2, z0 + 1.1)
    rot = ("z", ang, cxm, cym, z0 + 0.55) if ang else None
    d.box(f, t, tex, rot=rot, fit=True, uvrot=0 if vertical else 90)
    if edge:  # a thin gilded rim showing behind the feather
        g = 0.45
        if vertical:
            fe, te = (cxm - w / 2 - g, cym - L / 2 - g, z0 + 0.4), (cxm + w / 2 + g, cym + L / 2 + g, z0 + 0.9)
        else:
            fe, te = (cxm - L / 2 - g, cym - w / 2 - g, z0 + 0.4), (cxm + L / 2 + g, cym + w / 2 + g, z0 + 0.9)
        d.box(fe, te, edge, rot=rot)


def wing(d, side, shoulder, z0, tex_feather, tex_bone):
    """Wing: a leading edge rising up and out from the shoulder blade, primaries hanging from it (longest at the
    tip, splaying outwards) and a row of short coverts on top. side -1 = towards -x."""
    sx, sy = shoulder
    lead_theta, lead_len = 157.5, 17.0                                 # 22.5 degrees off vertical, upwards-out
    a = math.radians(lead_theta)
    ux, uy = side * math.sin(a), -math.cos(a)
    feather(d, side, sx, sy, lead_theta, lead_len, 2.2, z0, tex_bone, overlap=0.0)
    prim = [(0.10, 0.0, 13.0), (0.28, 0.0, 16.0), (0.46, 22.5, 18.0), (0.64, 22.5, 19.0), (0.80, 45.0, 17.0),
            (0.94, 45.0, 14.0), (1.00, 67.5, 10.0)]
    for i, (k, th, L) in enumerate(prim):
        axp, ayp = sx + ux * lead_len * k, sy + uy * lead_len * k
        feather(d, side, axp, ayp, th, L, 3.8, z0 + 0.6 + 0.22 * i, tex_feather, edge="trim" if i % 2 == 0 else None)
    for i, k in enumerate((0.2, 0.42, 0.64, 0.86)):                    # coverts
        axp, ayp = sx + ux * lead_len * k, sy + uy * lead_len * k
        feather(d, side, axp, ayp, 22.5, 7.0, 3.4, z0 + 0.25 - 0.05 * i, tex_feather, overlap=1.5)


def design_emerald():
    d = Design("emerald", 1, 4)
    d.steps([(23.5, 0, 2, "base", True), (20.5, 2, 5.5, "base", True), (16, 5.5, 8, "carved", True),
             (10, 8, 13, "carved", True), (10.4, 13, 14, "base", True)])
    for x in (0.0, 8.0, 16.0):                                         # gems in the third step
        d.gem(x, 6.75, -8.0, 1.6, "gem")
        d.gem(x, 6.75, 24.0, 1.6, "gem", face="south")
    d.box((3, 9.4, -2.45), (13, 12.4, -1.95), "plaque", fit=True)
    for sx, sz in CORNERS:                                            # lantern obelisks
        x, z = CX + sx * 17, CZ + sz * 17
        d.c(1.6, 5.5, 6.5, "trim", cx=x, cz=z)
        d.c(1.1, 6.5, 13, "base", cx=x, cz=z)
        d.c(1.5, 13, 14, "trim", cx=x, cz=z)
        octahedron(d, x, 15.5, z, 1.2, 2.5, 1.5, "glow", glow=True)
        d.emitter(x, 17.5, z, "happy")
    # figure (robe, belt, torso, shoulders, head)
    d.box((2.5, 14, 3.5), (13.5, 15, 12.5), "trim")
    d.box((3.5, 15, 4.5), (12.5, 19, 11.5), "main")
    d.box((4, 19, 5), (12, 28, 11), "main")
    for xx in (5.0, 8.0, 11.0):                                        # robe folds
        d.box((xx - 0.4, 15, 4.1), (xx + 0.4, 28, 4.5), "main")
    d.box((3.7, 28, 4.7), (12.3, 29.3, 11.3), "trim")
    d.gem(8, 28.65, 4.7, 1.6, "gem")
    d.box((4.5, 29.3, 5.5), (11.5, 37, 10.5), "main")
    d.box((3, 36, 5), (13, 39, 11), "main")
    d.box((7, 39, 7), (9, 40.5, 9), "main")
    d.box((6, 40.5, 6), (10, 45.5, 10), "main")
    d.box((5.5, 41.5, 6.5), (10.5, 44.5, 9.5), "main")
    d.box((6.5, 41.5, 5.5), (9.5, 44.5, 10.5), "main")
    # arms offering a great emerald
    d.box((3, 31, 6), (4.8, 38, 9), "main")
    d.box((11.2, 31, 6), (13, 38, 9), "main")
    d.box((3.3, 31, 2.5), (5, 33, 7), "main")
    d.box((11, 31, 2.5), (12.7, 33, 7), "main")
    octahedron(d, 8, 34.5, 2.6, 2.6, 3.5, 2.5, "crystal")
    d.c(1.0, 33.5, 35.5, "glow", cx=8, cz=2.6, glow=True)
    d.emitter(8, 36.5, 2.6, "happy")
    # halo behind the head
    d.ring_xy(8, 46, 11.0, 12.0, 6.0, 16, 1.3, "trim")
    d.ring_xy(8, 46, 11.3, 11.8, 4.8, 12, 0.9, "glow", glow=True)
    d.emitter(8, 52, 11.5, "sparkle")
    # wings
    wing(d, -1, (5.0, 38.0), 10.6, "wing", "trim")
    wing(d, 1, (11.0, 38.0), 10.6, "wing", "trim")
    # laurel circlet on the head
    d.c(2.25, 44.2, 45.0, "trim", 2.25)
    return d


# -------------------------------------------------------------------------------------- 5 · Diamond: crown on a column

def design_diamond():
    d = Design("diamond", 1, 5)
    d.steps([(23.5, 0, 2.5, "base", True), (20, 2.5, 6.5, "base", True), (16.5, 6.5, 10, "carved", True),
             (12, 10, 15, "carved", True), (12.5, 15, 16, "base", True)])
    d.box((2, 11, -4.45), (14, 14, -3.95), "plaque", fit=True)
    d.box((2, 11, 19.95), (14, 14, 20.45), "plaque", fit=True)
    for sx, sz in CORNERS:                                            # crystal pillars
        x, z = CX + sx * 18, CZ + sz * 18
        d.c(1.6, 6.5, 8, "trim", cx=x, cz=z)
        d.c(1.0, 8, 22, "gem2", cx=x, cz=z, fit=False)
        d.c(1.3, 14.5, 15.5, "trim", cx=x, cz=z)
        octahedron(d, x, 23, z, 1.4, 3.5, 1.0, "gem")
        d.emitter(x, 26.5, z, "spark")
    # column with diamond inlays
    d.c(6, 16, 18, "trim")
    d.c(4.5, 18, 46, "main")
    for face in range(4):
        if face == 0:
            f, t = (7.25, 19, 3.1), (8.75, 45, 3.5)
        elif face == 1:
            f, t = (7.25, 19, 12.5), (8.75, 45, 12.9)
        elif face == 2:
            f, t = (3.1, 19, 7.25), (3.5, 45, 8.75)
        else:
            f, t = (12.5, 19, 7.25), (12.9, 45, 8.75)
        d.box(f, t, "glow", glow=True)
    for y in (26, 36):
        d.c(5.1, y - 0.6, y + 0.6, "trim")
    # floating diamonds around the column
    for (dx, dz) in ((-13, 0), (13, 0), (0, -13), (0, 13)):
        octahedron(d, 8 + dx, 34, 8 + dz, 1.6, 3.0, 3.0, "gem")
        d.emitter(8 + dx, 37.5, 8 + dz, "spark")
    d.c(6.5, 46, 48, "trim")
    d.c(5.5, 48, 49, "main")
    # velvet cushion with golden tassels
    d.c(6, 49, 52.5, "velvet")
    for sx, sz in CORNERS:
        d.c(0.5, 48.5, 51, "trim", cx=CX + sx * 6, cz=CZ + sz * 6)
    # crown
    d.c(5.5, 52.5, 57, "trim")
    d.c(4.6, 57, 63, "velvet")
    for (gx, tex) in ((4.5, "gem3"), (8, "gem"), (11.5, "gem2")):
        d.gem(gx, 54.75, 2.5, 1.8, tex)
        d.gem(gx, 54.75, 13.5, 1.8, tex, face="south")
        d.gem(2.5, 54.75, gx, 1.8, tex, face="west")
        d.gem(13.5, 54.75, gx, 1.8, tex, face="east")
    for sx, sz in CORNERS:
        x, z = CX + sx * 4.6, CZ + sz * 4.6
        d.c(0.9, 57, 62.5, "trim", cx=x, cz=z)
        octahedron(d, x, 63.2, z, 0.8, 1.4, 0.6, "gem")
    for (x, z) in ((8, 2.9), (8, 13.1), (2.9, 8), (13.1, 8)):
        d.c(0.8, 57, 64.5, "trim", cx=x, cz=z)
        octahedron(d, x, 65.0, z, 0.7, 1.2, 0.5, "gem3")
    d.box((7.3, 63, 3.2), (8.7, 64.4, 12.8), "trim")                    # arches
    d.box((3.2, 63.6, 7.3), (12.8, 65.0, 8.7), "trim")
    d.c(1.2, 65, 66, "trim")
    octahedron(d, 8, 69.5, 8, 3.6, 7.5, 3.5, "gem")                     # the great diamond
    d.emitter(8, 77.5, 8, "spark")
    return d


# -------------------------------------------------------------------------------------- 6 · Netherite: amethyst geode

def design_netherite():
    d = Design("netherite", 2, 5)
    d.steps([(39.5, 0, 2.5, "base", True), (35, 2.5, 6.5, "base", True), (30, 6.5, 10.5, "carved", True),
             (24, 10.5, 14, "base", True), (17, 14, 18, "carved", True), (17.5, 18, 19, "base", True)])
    for sx, sz in CORNERS:                                            # soul braziers
        x, z = CX + sx * 32, CZ + sz * 32
        d.c(2.6, 6.5, 8, "trim", cx=x, cz=z)
        d.c(1.4, 8, 13, "metal", cx=x, cz=z)
        d.oct(3.3, 13, 15, "trim", cx=x, cz=z)
        d.c(2.5, 15, 15.4, "metal", cx=x, cz=z)
        d.oct(2.0, 15.4, 19.5, "flame", cx=x, cz=z, glow=True)
        d.oct(1.3, 19.5, 22.5, "flame", cx=x, cz=z, glow=True)
        d.c(0.5, 22.5, 24.5, "flame", cx=x, cz=z, glow=True)
        d.emitter(x, 23.5, z, "soul")
    # main crystal (hexagonal-ish section, tapering)
    for (y0, y1, a, b) in ((19, 56, 6, 4), (56, 64, 5, 3), (64, 70, 3, 2), (70, 75, 1.6, 1.6), (75, 78, 0.8, 0.8)):
        d.c(a, y0, y1, "main", b)
        d.c(b, y0, y1, "main", a)
    for (f, t) in (((7.4, 22, 1.7), (8.6, 58, 2.05)), ((7.4, 22, 13.95), (8.6, 58, 14.3)),
                   ((1.7, 22, 7.4), (2.05, 58, 8.6)), ((13.95, 22, 7.4), (14.3, 58, 8.6))):
        d.box(f, t, "glow", glow=True)                                   # glowing veins
    # satellite crystals leaning outwards
    sat = [((8, -7), "x", -22.5, 30), ((8, 23), "x", 22.5, 30), ((-7, 8), "z", 22.5, 30), ((23, 8), "z", -22.5, 30)]
    for ((x, z), axis, ang, L) in sat:
        lean = math.radians(abs(ang))
        out = 1 if (x > 8 or z > 8) else -1
        cy = 19 + L / 2 * math.cos(lean)
        off = L / 2 * math.sin(lean) * out
        cxm, czm = (x + off, z) if axis == "z" else (x, z + off)
        d.box((cxm - 2.6, cy - L / 2, czm - 2.6), (cxm + 2.6, cy + L / 2, czm + 2.6), "main", rot=(axis, ang, cxm, cy, czm))
        d.box((cxm - 1.4, cy + L / 2, czm - 1.4), (cxm + 1.4, cy + L / 2 + 3, czm + 1.4), "main", rot=(axis, ang, cxm, cy, czm))
    for sx, sz in CORNERS:                                            # small diagonal crystals
        x, z = CX + sx * 9.5, CZ + sz * 9.5
        d.box((x - 1.8, 19, z - 1.8), (x + 1.8, 34, z + 1.8), "main", rot=("y", 45, x, 26, z))
        d.box((x - 1.0, 34, z - 1.0), (x + 1.0, 37, z + 1.0), "main", rot=("y", 45, x, 26, z))
    # floating rings and orbiting shards
    d.ring_xz(8, 44, 8, 17, 20, 1.8, "gem", phase=0.0)
    d.ring_xz(8, 44, 8, 17, 10, 1.0, "glow", phase=math.pi / 10, glow=True)
    d.ring_xz(8, 60, 8, 12, 14, 1.5, "gem", phase=0.2)
    d.ring_xz(8, 60, 8, 12, 7, 0.9, "glow", phase=0.2 + math.pi / 14, glow=True)
    for i in range(4):
        a = 2 * math.pi * i / 4 + math.pi / 4
        x, z = 8 + 23 * math.cos(a), 8 + 23 * math.sin(a)
        octahedron(d, x, 32, z, 1.8, 3.5, 3.5, "gem")
        d.emitter(x, 32, z, "portal")
    d.emitter(8, 78, 8, "portal")
    d.emitter(8, 50, 8, "portal")
    return d


# -------------------------------------------------------------------------------------- 7 · MasterBall: great orb

def design_masterball():
    d = Design("masterball", 2, 6)
    d.steps([(39.5, 0, 2.5, "base", True), (36, 2.5, 6.5, "base", True), (32, 6.5, 10, "carved", True),
             (26, 10, 13, "base", True), (21, 13, 17, "carved", True), (16, 17, 20, "marble", True)])
    d.box((0, 13.6, -13.45), (16, 15.6, -12.95), "plaque", fit=True)
    d.box((0, 13.6, 28.95), (16, 15.6, 29.45), "plaque", fit=True)
    for sx, sz in CORNERS:                                            # golden obelisks with magenta flames
        x, z = CX + sx * 29, CZ + sz * 29
        d.c(2.6, 10, 12, "trim", cx=x, cz=z)
        d.c(2.0, 12, 40, "trim", cx=x, cz=z)
        d.c(1.5, 40, 52, "trim", cx=x, cz=z)
        d.c(1.0, 52, 56, "trim", cx=x, cz=z)
        for y in (22.0, 34.0, 46.0):
            d.c(2.3 if y < 40 else 1.8, y, y + 1.2, "main", cx=x, cz=z)
        d.gem(x, 28, z - 2.0, 1.6, "gem2") if sz < 0 else d.gem(x, 28, z + 2.0, 1.6, "gem2", face="south")
        d.sphere(x, 57.5, z, 1.6, "glow", step=0.8, glow=True)
        d.oct(1.0, 59, 62.5, "flame", cx=x, cz=z, glow=True)
        d.c(0.45, 62.5, 64, "flame", cx=x, cz=z, glow=True)
        d.emitter(x, 63.5, z, "magenta")
    # pedestal column with glowing inlays and golden claws
    d.c(7, 20, 22, "trim")
    d.c(5.5, 22, 40, "main")
    for (f, t) in (((7.2, 23, 2.1), (8.8, 39, 2.5)), ((7.2, 23, 13.5), (8.8, 39, 13.9)),
                   ((2.1, 23, 7.2), (2.5, 39, 8.8)), ((13.5, 23, 7.2), (13.9, 39, 8.8))):
        d.box(f, t, "glow", glow=True)
    d.c(5.9, 30.4, 31.6, "trim")
    d.c(8, 40, 42, "trim")
    d.c(10, 42, 44, "trim")
    for sx, sz in CORNERS:
        x, z = CX + sx * 8.6, CZ + sz * 8.6
        d.c(1.1, 44, 51, "trim", cx=x, cz=z)
        d.box((x - 1.0, 51, z - 1.0), (x + 1.0, 56, z + 1.0), "trim",
              rot=("y", 45, x, 53, z))
    # the great orb: purple lacquer, golden equator with gems, golden star studs
    d.sphere(8, 66, 8, 21, "main", step=1.5)
    d.oct(21.6, 65, 67, "trim")
    for i in range(8):
        a = 2 * math.pi * i / 8
        x, z = 8 + 21.9 * math.cos(a), 8 + 21.9 * math.sin(a)
        d.box((x - 1.2, 64.6, z - 1.2), (x + 1.2, 67.4, z + 1.2), "glow", glow=True, rot=("y", 45, x, 66, z))
    rnd = random.Random(7)
    for _ in range(26):                                                # star studs on the surface
        th = rnd.uniform(0.25, 2.9)
        ph = rnd.uniform(0, 2 * math.pi)
        if abs(th - math.pi / 2) < 0.18:
            continue
        r = 21.1
        x, y, z = 8 + r * math.sin(th) * math.cos(ph), 66 + r * math.cos(th), 8 + r * math.sin(th) * math.sin(ph)
        d.box((x - 0.6, y - 0.6, z - 0.6), (x + 0.6, y + 0.6, z + 0.6), "trim", solid=False)
    # tilted orbit ring of beads
    d.ring_xz(8, 66, 8, 27, 28, 2.0, "trim", tilt_z=22.0)
    d.ring_xz(8, 66, 8, 27, 7, 1.2, "glow", tilt_z=22.0, phase=math.pi / 14, glow=True)
    # crown
    d.c(6.5, 86.5, 88.5, "trim")
    for sx, sz in CORNERS:
        x, z = CX + sx * 5.6, CZ + sz * 5.6
        d.c(0.9, 88.5, 92.5, "trim", cx=x, cz=z)
        octahedron(d, x, 93.2, z, 0.8, 1.2, 0.6, "gem2")
    for (x, z) in ((8, 1.9), (8, 14.1), (1.9, 8), (14.1, 8)):
        d.c(0.8, 88.5, 91.5, "trim", cx=x, cz=z)
    octahedron(d, 8, 91.0, 8, 2.6, 4.5, 2.0, "gem")
    d.c(0.6, 94.5, 95.5, "glow", glow=True)
    d.emitter(8, 96, 8, "sparkle")
    d.emitter(8, 66, 8, "sparkle")
    return d


TIERS = [
    # key, design, logical texture -> texture name
    ("bronze", design_bronze, {"main": "statue_bronze", "trim": "statue_bronze_trim", "base": "statue_marble",
                               "carved": "statue_marble_carved", "plaque": "statue_plaque_bronze",
                               "gem": "statue_gem_ruby", "inner": "statue_bronze_dark"}),
    ("silver", design_silver, {"main": "statue_silver", "trim": "statue_silver_trim", "base": "statue_marble",
                               "carved": "statue_marble_carved", "plaque": "statue_plaque_silver",
                               "gem": "statue_gem_sapphire"}),
    ("gold", design_gold, {"main": "statue_gold", "trim": "statue_gold_trim", "base": "statue_marble",
                           "carved": "statue_marble_carved", "plaque": "statue_plaque_gold",
                           "gem": "statue_gem_ruby", "glow": "statue_glow_gold"}),
    ("emerald", design_emerald, {"main": "statue_emerald_polished", "trim": "statue_emerald_trim", "base": "statue_marble",
                                 "wing": "statue_feather", "crystal": "statue_emerald",
                                 "carved": "statue_marble_carved", "plaque": "statue_plaque_gold",
                                 "gem": "statue_gem_emerald", "glow": "statue_glow_emerald"}),
    ("diamond", design_diamond, {"main": "statue_platinum", "trim": "statue_diamond_trim", "base": "statue_obsidian",
                                 "carved": "statue_obsidian_inlay", "plaque": "statue_plaque_platinum",
                                 "gem": "statue_gem_diamond", "gem2": "statue_gem_sapphire", "gem3": "statue_gem_ruby",
                                 "glow": "statue_glow_diamond", "velvet": "statue_velvet"}),
    ("netherite", design_netherite, {"main": "statue_amethyst", "trim": "statue_netherite_trim",
                                     "base": "statue_netherite_block", "carved": "statue_netherite_carved",
                                     "metal": "statue_netherite", "gem": "statue_gem_amethyst",
                                     "glow": "statue_amethyst_glow", "flame": "statue_flame_soul"}),
    ("masterball", design_masterball, {"main": "statue_masterball", "trim": "statue_masterball_gold",
                                       "base": "statue_obsidian", "carved": "statue_obsidian_inlay",
                                       "marble": "statue_marble", "plaque": "statue_plaque_gold",
                                       "gem": "statue_gem_amethyst", "gem2": "statue_gem_ruby",
                                       "glow": "statue_masterball_glow", "flame": "statue_flame_magenta"}),
]

EMITTER_KINDS = ["sparkle", "flame", "soul", "portal", "spark", "happy", "magenta"]


# ====================================================================================== geometry

def rot_matrix(axis, ang):
    """Right-handed rotation (as FaceBakery: Quaternionf.rotationAxis)."""
    a = math.radians(ang)
    c, s = math.cos(a), math.sin(a)
    if axis == "x":
        return ((1, 0, 0), (0, c, -s), (0, s, c))
    if axis == "y":
        return ((c, 0, s), (0, 1, 0), (-s, 0, c))
    return ((c, -s, 0), (s, c, 0), (0, 0, 1))


def apply(m, v):
    return tuple(m[i][0] * v[0] + m[i][1] * v[1] + m[i][2] * v[2] for i in range(3))


def corners_of(e):
    f, t = e["f"], e["t"]
    pts = [(x, y, z) for x in (f[0], t[0]) for y in (f[1], t[1]) for z in (f[2], t[2])]
    if e["rot"]:
        axis, ang, ox, oy, oz = e["rot"]
        m = rot_matrix(axis, ang)
        pts = [tuple(p + o for p, o in zip(apply(m, (x - ox, y - oy, z - oz)), (ox, oy, oz))) for (x, y, z) in pts]
    return pts


def inside_rotated(e, p):
    axis, ang, ox, oy, oz = e["rot"]
    m = rot_matrix(axis, -ang)
    q = apply(m, (p[0] - ox, p[1] - oy, p[2] - oz))
    q = (q[0] + ox, q[1] + oy, q[2] + oz)
    f, t = e["f"], e["t"]
    return all(f[i] <= q[i] <= t[i] for i in range(3))


def cell_of(v):
    return int(math.floor(v / 16.0))


FACES = ("north", "south", "east", "west", "up", "down")


def auto_uv(face, f, t):
    if face == "down":
        return [f[0], 16 - t[2], t[0], 16 - f[2]]
    if face == "up":
        return [f[0], f[2], t[0], t[2]]
    if face == "north":
        return [16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]]
    if face == "south":
        return [f[0], 16 - t[1], t[0], 16 - f[1]]
    if face == "west":
        return [f[2], 16 - t[1], t[2], 16 - f[1]]
    return [16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]]


def wrap_uv(uv):
    """Brings UVs computed from coordinates outside 0..16 back into the texture (keeping the size up to 16)."""
    out = list(uv)
    for i in (0, 1):
        lo, hi = out[i], out[i + 2]
        span = min(16.0, hi - lo)
        lo = lo % 16.0
        if lo + span > 16.0:
            lo = 16.0 - span
        out[i], out[i + 2] = lo, lo + span
    return [round(v, 4) for v in out]


def r4(v):
    return round(v + 0.0, 4)


def make_element(f, t, e, tm_key, faces, uv_mode, rot_local=None, scale=None):
    el = {"from": [r4(v) for v in f], "to": [r4(v) for v in t], "faces": {}}
    for face in faces:
        if uv_mode == "fit":
            uv = [0, 0, 16, 16]
        elif uv_mode == "auto":
            uv = [r4(v) for v in auto_uv(face, f, t)]
        else:  # "wrap": from given (unscaled) coordinates
            uf, ut = uv_mode
            uv = wrap_uv(auto_uv(face, uf, ut))
        el["faces"][face] = {"uv": uv, "texture": "#" + tm_key}
        if e.get("uvrot") and face in ("north", "south"):
            el["faces"][face]["rotation"] = e["uvrot"]
    if e["glow"]:
        el["shade"] = False
        el["light_emission"] = 15                     # vanilla ignores it on 1.21.1; harmless
        # full-bright: NeoForge reads neoforge_data; on Fabric the client registers the statue blocks with
        # masterball-api's ClientPlatform.emissiveFaces, which draws every "shade": false face emissive
        el["neoforge_data"] = {"block_light": 15, "sky_light": 15}
    if rot_local:
        axis, ang, ox, oy, oz = rot_local
        el["rotation"] = {"origin": [r4(ox), r4(oy), r4(oz)], "axis": axis, "angle": ang}
    for v in el["from"] + el["to"]:
        assert -16 <= v <= 32, ("element out of the -16..32 range", e)
    return el


def slice_design(d):
    """-> {cell: [model elements]} and voxel collision {cell: set(voxels)}."""
    pieces = {}
    for e in d.els:
        f, t = e["f"], e["t"]
        if e["rot"]:
            pts = corners_of(e)
            cen = [(min(p[i] for p in pts) + max(p[i] for p in pts)) / 2 for i in range(3)]
            cell = tuple(cell_of(v) for v in cen)
            off = [c * 16 for c in cell]
            lf = [f[i] - off[i] for i in range(3)]
            lt = [t[i] - off[i] for i in range(3)]
            axis, ang, ox, oy, oz = e["rot"]
            rl = (axis, ang, ox - off[0], oy - off[1], oz - off[2])
            uvm = "fit" if e["fit"] else (lf, lt)
            pieces.setdefault(cell, []).append(make_element(lf, lt, e, e["tex"], FACES, uvm, rl))
            continue
        ranges = [range(cell_of(f[i]), cell_of(t[i] - 1e-6) + 1) for i in range(3)]
        multi = sum(len(r) for r in ranges) > 3
        for cx in ranges[0]:
            for cy in ranges[1]:
                for cz in ranges[2]:
                    cell = (cx, cy, cz)
                    off = (cx * 16, cy * 16, cz * 16)
                    lf = [max(f[i], off[i]) - off[i] for i in range(3)]
                    lt = [min(t[i], off[i] + 16) - off[i] for i in range(3)]
                    if any(lt[i] - lf[i] < 0.01 for i in range(3)):
                        continue
                    faces = []
                    cut = {"west": f[0] < off[0], "east": t[0] > off[0] + 16, "down": f[1] < off[1],
                           "up": t[1] > off[1] + 16, "north": f[2] < off[2], "south": t[2] > off[2] + 16}
                    for face in FACES:
                        if not cut[face]:
                            faces.append(face)
                    if not faces:
                        continue
                    uvm = "fit" if (e["fit"] and not multi) else "auto"
                    pieces.setdefault(cell, []).append(make_element(lf, lt, e, e["tex"], faces, uvm))
    return pieces


def voxelize(d):
    """2 px voxels covered by solid elements (>= 25 % of the voxel, or the centre for rotated ones)."""
    vox = set()
    for e in d.els:
        if not e["solid"]:
            continue
        pts = corners_of(e)
        lo = [min(p[i] for p in pts) for i in range(3)]
        hi = [max(p[i] for p in pts) for i in range(3)]
        for vx in range(int(math.floor(lo[0] / 2)), int(math.ceil(hi[0] / 2))):
            for vy in range(int(math.floor(lo[1] / 2)), int(math.ceil(hi[1] / 2))):
                for vz in range(int(math.floor(lo[2] / 2)), int(math.ceil(hi[2] / 2))):
                    if (vx, vy, vz) in vox:
                        continue
                    if e["rot"]:
                        hit = 0
                        for sx in (0.5, 1.5):
                            for sy in (0.5, 1.5):
                                for sz in (0.5, 1.5):
                                    if inside_rotated(e, (vx * 2 + sx, vy * 2 + sy, vz * 2 + sz)):
                                        hit += 1
                        if hit >= 3:
                            vox.add((vx, vy, vz))
                    else:
                        ov = 1.0
                        for i, v in enumerate((vx, vy, vz)):
                            ov *= max(0.0, min(hi[i], v * 2 + 2) - max(lo[i], v * 2))
                        if ov >= 2.0:
                            vox.add((vx, vy, vz))
    return vox


def merge_boxes(occ):
    """Greedy merge of an 8x8x8 occupancy set -> [(x0, y0, z0, x1, y1, z1)] in 2 px units."""
    occ = set(occ)
    boxes = []
    for y in range(8):
        for z in range(8):
            for x in range(8):
                if (x, y, z) not in occ:
                    continue
                x1 = x
                while x1 + 1 < 8 and (x1 + 1, y, z) in occ:
                    x1 += 1
                z1 = z
                while z1 + 1 < 8 and all((xx, y, z1 + 1) in occ for xx in range(x, x1 + 1)):
                    z1 += 1
                y1 = y
                while y1 + 1 < 8 and all((xx, y1 + 1, zz) in occ for xx in range(x, x1 + 1) for zz in range(z, z1 + 1)):
                    y1 += 1
                for yy in range(y, y1 + 1):
                    for zz in range(z, z1 + 1):
                        for xx in range(x, x1 + 1):
                            occ.discard((xx, yy, zz))
                boxes.append((x, y, z, x1 + 1, y1 + 1, z1 + 1))
    return boxes


def build(d):
    pieces = slice_design(d)
    vox = voxelize(d)
    by_cell = {}
    for (vx, vy, vz) in vox:
        cell = (vx // 8, vy // 8, vz // 8)
        by_cell.setdefault(cell, set()).add((vx % 8, vy % 8, vz % 8))
    cells = set(pieces) | set(by_cell)
    r, h = d.radius, d.height
    for (cx, cy, cz) in cells:
        assert -r <= cx <= r and -r <= cz <= r and 0 <= cy < h, (d.key, "cell outside the footprint", (cx, cy, cz))
    assert (0, 0, 0) in cells, d.key
    order = [(0, 0, 0)] + sorted((c for c in cells if c != (0, 0, 0)), key=lambda c: (c[1], c[2], c[0]))
    boxes = {}
    for c in order:
        if c in by_cell:
            boxes[c] = merge_boxes(by_cell[c])
        else:  # only thin details here: outline = their bounds (rounded out to 2 px)
            els = pieces[c]
            lo = [min(e["from"][i] for e in els) for i in range(3)]
            hi = [max(e["to"][i] for e in els) for i in range(3)]
            b = [max(0, int(math.floor(lo[i] / 2))) for i in range(3)] + [min(8, max(int(math.ceil(hi[i] / 2)), 1)) for i in range(3)]
            for i in range(3):
                if b[i + 3] <= b[i]:
                    b[i + 3] = min(8, b[i] + 1)
                    b[i] = b[i + 3] - 1
            boxes[c] = [tuple(b)]
    return order, pieces, boxes


# ====================================================================================== legacy (pre-1.2) designs

def LB(f, t, tex, glow_=False, rot=None):
    return {"f": list(f), "t": list(t), "tex": tex, "glow": glow_, "rot": rot}


def legacy_uv(face, f, t):
    w = {"north": t[0] - f[0], "south": t[0] - f[0], "east": t[2] - f[2], "west": t[2] - f[2],
         "up": t[0] - f[0], "down": t[0] - f[0]}[face]
    h = {"north": t[1] - f[1], "south": t[1] - f[1], "east": t[1] - f[1], "west": t[1] - f[1],
         "up": t[2] - f[2], "down": t[2] - f[2]}[face]
    w = max(0.5, min(16.0, abs(w)))
    h = max(0.5, min(16.0, abs(h)))
    return [0, 0, round(w, 3), round(h, 3)]


def legacy_element(b, dy=0):
    f = [b["f"][0], b["f"][1] - dy, b["f"][2]]
    t = [b["t"][0], b["t"][1] - dy, b["t"][2]]
    el = {"from": f, "to": t, "faces": {}}
    for face in FACES:
        el["faces"][face] = {"uv": legacy_uv(face, f, t), "texture": "#" + b["tex"]}
    if b["glow"]:
        el["shade"] = False
        el["light_emission"] = 15
    if b["rot"]:
        axis, ang, ox, oy, oz = b["rot"]
        el["rotation"] = {"origin": [ox, oy - dy, oz], "axis": axis, "angle": ang}
    return el


def legacy_orb(cx, cz, y0, radius, tex, step=2):
    out = []
    n = int(radius * 2 / step)
    for i in range(n):
        yc = y0 + i * step + step / 2.0 - (y0 + radius)
        half = max(1.5, (radius ** 2 - yc ** 2) ** 0.5)
        half = round(half * 2) / 2.0
        out.append(LB((cx - half, y0 + i * step, cz - half), (cx + half, y0 + (i + 1) * step, cz + half), tex))
    return out


def legacy_designs():
    bronze = [LB((4.5, 0, 4.5), (11.5, 1.5, 11.5), "base"), LB((5.5, 1.5, 5.5), (10.5, 2.5, 10.5), "trim"),
              LB((7, 2.5, 7), (9, 4.5, 9), "main"), LB((6, 4.5, 6), (10, 5, 10), "trim"),
              LB((5, 5, 5), (11, 8.5, 11), "main"), LB((4, 5.5, 7.25), (5, 7.5, 8.75), "trim"),
              LB((11, 5.5, 7.25), (12, 7.5, 8.75), "trim"), LB((5.5, 8.5, 5.5), (10.5, 9, 10.5), "trim")]
    silver = [LB((3, 0, 3), (13, 2.5, 13), "base"), LB((4, 2.5, 4), (12, 3.5, 12), "trim"),
              LB((5.5, 3.5, 5.5), (10.5, 5, 10.5), "main"), LB((6, 5, 6), (10, 12, 10), "main"),
              LB((6.5, 12, 6.5), (9.5, 14, 9.5), "main"), LB((7.25, 14, 7.25), (8.75, 16, 8.75), "trim"),
              LB((5.75, 8, 5.75), (10.25, 8.5, 10.25), "trim")]
    gold = [LB((2, 0, 2), (14, 2, 14), "base"), LB((3, 2, 3), (13, 3, 13), "trim"), LB((5, 3, 5), (11, 11, 11), "main"),
            LB((4.5, 3, 4.5), (5.5, 11, 5.5), "trim"), LB((10.5, 3, 4.5), (11.5, 11, 5.5), "trim"),
            LB((4.5, 3, 10.5), (5.5, 11, 11.5), "trim"), LB((10.5, 3, 10.5), (11.5, 11, 11.5), "trim"),
            LB((3.5, 11, 3.5), (12.5, 12.5, 12.5), "trim")]
    gold += legacy_orb(8, 8, 12.5, 4.5, "main", step=1.5)
    gold += [LB((3, 16, 7.5), (13, 17, 8.5), "trim"), LB((7.5, 16, 3), (8.5, 17, 13), "trim"),
             LB((7.25, 21.5, 7.25), (8.75, 24, 8.75), "trim")]
    emerald = [LB((1, 0, 1), (15, 3, 15), "base"), LB((2, 3, 2), (14, 4.5, 14), "trim"), LB((5, 4.5, 5), (11, 7, 11), "trim"),
               LB((6, 7, 6.5), (10, 17, 9.5), "main"), LB((5.5, 15, 6), (10.5, 18, 10), "main"),
               LB((6.5, 18, 6.5), (9.5, 22, 9.5), "main"),
               LB((0.5, 13, 7.5), (6, 25, 8.5), "main", rot=("z", 22.5, 6, 17, 8)),
               LB((10, 13, 7.5), (15.5, 25, 8.5), "main", rot=("z", -22.5, 10, 17, 8)),
               LB((5, 24.5, 7.5), (11, 25.5, 8.5), "trim"), LB((5, 24.5, 7.5), (6, 28, 8.5), "trim"),
               LB((10, 24.5, 7.5), (11, 28, 8.5), "trim"), LB((5, 27, 7.5), (11, 28, 8.5), "trim")]
    diamond = [LB((0, 0, 0), (16, 3, 16), "base"), LB((1, 3, 1), (15, 4.5, 15), "trim"), LB((4, 4.5, 4), (12, 20, 12), "main"),
               LB((3.5, 4.5, 7), (4, 20, 9), "trim"), LB((12, 4.5, 7), (12.5, 20, 9), "trim"),
               LB((7, 4.5, 3.5), (9, 20, 4), "trim"), LB((7, 4.5, 12), (9, 20, 12.5), "trim"),
               LB((2, 20, 2), (14, 22.5, 14), "trim"), LB((4, 22.5, 4), (12, 24, 12), "main"),
               LB((3, 24, 3), (13, 27, 13), "trim"),
               LB((3, 27, 3), (5, 31, 5), "trim"), LB((11, 27, 3), (13, 31, 5), "trim"),
               LB((3, 27, 11), (5, 31, 13), "trim"), LB((11, 27, 11), (13, 31, 13), "trim"),
               LB((7, 27, 2.5), (9, 30, 3.5), "trim"), LB((7, 27, 12.5), (9, 30, 13.5), "trim"),
               LB((2.5, 27, 7), (3.5, 30, 9), "trim"), LB((12.5, 27, 7), (13.5, 30, 9), "trim"),
               LB((6, 27, 6), (10, 32, 10), "main")]
    netherite = [LB((-4, 0, -4), (20, 3, 20), "base"), LB((-2, 3, -2), (18, 5, 18), "trim"), LB((1, 5, 1), (15, 7, 15), "trim"),
                 LB((5, 7, 5), (11, 28, 11), "main"), LB((6, 28, 6), (10, 31, 10), "main"), LB((7, 31, 7), (9, 32, 9), "glow", True),
                 LB((6.5, 9, 6.5), (9.5, 26, 9.5), "glow", True),
                 LB((1, 6, 6), (5, 20, 10), "main", rot=("z", 22.5, 5, 7, 8)),
                 LB((11, 6, 6), (15, 20, 10), "main", rot=("z", -22.5, 11, 7, 8)),
                 LB((6, 6, 1), (10, 18, 5), "main", rot=("x", -22.5, 8, 7, 5)),
                 LB((6, 6, 11), (10, 18, 15), "main", rot=("x", 22.5, 8, 7, 11)),
                 LB((-3, 5, -3), (-1, 9, -1), "glow", True), LB((17, 5, -3), (19, 9, -1), "glow", True),
                 LB((-3, 5, 17), (-1, 9, 19), "glow", True), LB((17, 5, 17), (19, 9, 19), "glow", True)]
    masterball = [LB((-8, 0, -8), (24, 3, 24), "base"), LB((-6, 3, -6), (22, 5, 22), "trim"), LB((-4, 5, -4), (20, 7, 20), "base"),
                  LB((-6, 5, -6), (-3, 18, -3), "trim"), LB((19, 5, -6), (22, 18, -3), "trim"),
                  LB((-6, 5, 19), (-3, 18, 22), "trim"), LB((19, 5, 19), (22, 18, 22), "trim"),
                  LB((-5.5, 18, -5.5), (-3.5, 20, -3.5), "glow", True), LB((19.5, 18, -5.5), (21.5, 20, -3.5), "glow", True),
                  LB((-5.5, 18, 19.5), (-3.5, 20, 21.5), "glow", True), LB((19.5, 18, 19.5), (21.5, 20, 21.5), "glow", True),
                  LB((3, 7, 3), (13, 9, 13), "trim"), LB((4, 9, 4), (12, 24, 12), "main"),
                  LB((3.5, 9, 7), (4, 24, 9), "glow", True), LB((12, 9, 7), (12.5, 24, 9), "glow", True),
                  LB((7, 9, 3.5), (9, 24, 4), "glow", True), LB((7, 9, 12), (9, 24, 12.5), "glow", True),
                  LB((2, 24, 2), (14, 26, 14), "trim"),
                  LB((4, 26, 4), (12, 28, 12), "main"), LB((2, 28, 2), (14, 30, 14), "main"), LB((1, 30, 1), (15, 32, 15), "main"),
                  LB((0, 32, 0), (16, 36, 16), "main"), LB((-0.5, 33, -0.5), (16.5, 35, 16.5), "trim"),
                  LB((6, 32.5, -1), (10, 35.5, 0), "glow", True), LB((6, 32.5, 16), (10, 35.5, 17), "glow", True),
                  LB((1, 36, 1), (15, 38, 15), "main"), LB((2, 38, 2), (14, 40, 14), "main"), LB((4, 40, 4), (12, 42, 12), "main"),
                  LB((5, 42, 5), (11, 43, 11), "trim"),
                  LB((5, 43, 5), (6.5, 46, 6.5), "trim"), LB((9.5, 43, 5), (11, 46, 6.5), "trim"),
                  LB((5, 43, 9.5), (6.5, 46, 11), "trim"), LB((9.5, 43, 9.5), (11, 46, 11), "trim"),
                  LB((7, 43, 7), (9, 48, 9), "glow", True)]
    texmaps = {
        "bronze": {"main": "statue_bronze", "trim": "statue_bronze_trim", "base": "statue_marble"},
        "silver": {"main": "statue_silver", "trim": "statue_silver_trim", "base": "statue_marble"},
        "gold": {"main": "statue_gold", "trim": "statue_gold_trim", "base": "statue_marble"},
        "emerald": {"main": "statue_emerald", "trim": "statue_emerald_trim", "base": "statue_marble"},
        "diamond": {"main": "statue_diamond", "trim": "statue_diamond_trim", "base": "statue_obsidian"},
        "netherite": {"main": "statue_amethyst", "trim": "statue_netherite", "base": "statue_netherite",
                      "glow": "statue_amethyst_glow"},
        "masterball": {"main": "statue_masterball", "trim": "statue_masterball_gold", "base": "statue_obsidian",
                       "glow": "statue_masterball_glow"},
    }
    return {"bronze": bronze, "silver": silver, "gold": gold, "emerald": emerald, "diamond": diamond,
            "netherite": netherite, "masterball": masterball}, texmaps


# ====================================================================================== output

def tex_map(tm, used=None):
    out = {k: f"{NS}:block/{v}" for k, v in tm.items() if used is None or k in used}
    out["particle"] = f"{NS}:block/{tm['main']}"
    return out


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")


FACINGS = [("north", 0), ("east", 90), ("south", 180), ("west", 270)]


def item_model(d, tm):
    """The whole statue scaled down into one block, for the inventory / hand / item frame."""
    pts = [p for e in d.els for p in corners_of(e)]
    lo = [min(p[i] for p in pts) for i in range(3)]
    hi = [max(p[i] for p in pts) for i in range(3)]
    ext = max(hi[0] - lo[0], hi[1] - lo[1], hi[2] - lo[2])
    s = 15.5 / ext
    cxm, czm = (lo[0] + hi[0]) / 2, (lo[2] + hi[2]) / 2

    def tr(p):
        return (8 + (p[0] - cxm) * s, (p[1] - lo[1]) * s + (16 - (hi[1] - lo[1]) * s) / 2, 8 + (p[2] - czm) * s)

    els = []
    used = set()
    for e in d.els:
        if not e["solid"] and s < 0.25:
            continue  # sub-pixel studs vanish at this scale
        f, t = tr(e["f"]), tr(e["t"])
        rl = None
        if e["rot"]:
            axis, ang, ox, oy, oz = e["rot"]
            o = tr((ox, oy, oz))
            rl = (axis, ang, o[0], o[1], o[2])
        uvm = "fit" if e["fit"] else ([v % 16 for v in e["f"]], [v % 16 + (e["t"][i] - e["f"][i]) for i, v in enumerate(e["f"])])
        els.append(make_element(f, t, e, e["tex"], FACES, uvm, rl))
        used.add(e["tex"])
    display = item_display(els)
    return {"parent": "minecraft:block/block", "gui_light": "side", "textures": tex_map(tm, used), "elements": els,
            "display": display}


def euler_xyz(rx, ry, rz):
    """Matrix of Quaternionf.rotationXYZ (ItemTransform): R = Rx * Ry * Rz."""
    def mm(a, b):
        return tuple(tuple(sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)) for i in range(3))
    return mm(mm(rot_matrix("x", rx), rot_matrix("y", ry)), rot_matrix("z", rz))


def fitted(els, rotation, fill, extra_y=0.0, cap=1.6):
    """Display transform that makes the model's projection (orthographic, around the block centre) fill `fill`
    block units and centres it (translation is applied in screen space, in 1/16 units)."""
    m = euler_xyz(*rotation)
    pts = []
    for el in els:
        f, t = el["from"], el["to"]
        e = {"f": f, "t": t, "rot": None}
        if "rotation" in el:
            r = el["rotation"]
            e["rot"] = (r["axis"], r["angle"], *r["origin"])
        for p in corners_of(e):
            pts.append(apply(m, ((p[0] - 8) / 16, (p[1] - 8) / 16, (p[2] - 8) / 16)))
    xs, ys = [p[0] for p in pts], [p[1] for p in pts]
    w, h = max(xs) - min(xs), max(ys) - min(ys)
    sc = min(cap, fill / max(w, h))
    cx, cy = (max(xs) + min(xs)) / 2, (max(ys) + min(ys)) / 2
    return {"rotation": list(rotation), "translation": [round(-cx * sc * 16, 3), round(-cy * sc * 16 + extra_y, 3), 0],
            "scale": [round(sc, 4)] * 3}


def item_display(els):
    return {
        "gui": fitted(els, (25, 205, 0), 0.98),
        "ground": fitted(els, (0, 0, 0), 0.45, 3.0),
        "fixed": fitted(els, (0, 180, 0), 0.9),
        "thirdperson_righthand": fitted(els, (75, 45, 0), 0.55, 2.5),
        "thirdperson_lefthand": fitted(els, (75, 225, 0), 0.55, 2.5),
        "firstperson_righthand": fitted(els, (0, 45, 0), 0.6),
        "firstperson_lefthand": fitted(els, (0, 225, 0), 0.6),
        "head": fitted(els, (0, 180, 0), 0.9, 6.0),
    }


def java_class(results):
    """Footprints, collision and emitters as compact strings (a big array initializer would pass the 64 KB
    method limit of a class initializer)."""
    lines = []
    lines.append("package dev.tcgshop.luxury;")
    lines.append("")
    lines.append("/**")
    lines.append(" * GENERATED by tools/gen_statue_assets.py (1.2 statue overhaul) - do not edit by hand, re-run the script.")
    lines.append(" * <p>")
    lines.append(" * Per tier (index = ordinal): footprint radius and height in blocks, the cells of the footprint (cell 0 = the")
    lines.append(" * base block, the bottom centre), their collision boxes and the particle emitters, all facing north.")
    lines.append(" * Cells are \"dx,dy,dz\" separated by ';'. Boxes: per cell (separated by '|') groups of 6 digits x0 y0 z0 x1 y1 z1")
    lines.append(" * in 2-pixel units (0..8). Emitters: \"x,y,z,kind\" in pixels from the base block's corner, separated by ';'.")
    lines.append(" */")
    lines.append("final class StatueShapes {")
    lines.append("    private StatueShapes() {}")
    lines.append("")
    lines.append("    /** Emitter kinds (index in EMITTERS' 4th value). */")
    lines.append("    static final String[] KINDS = {" + ", ".join(f'"{k}"' for k in EMITTER_KINDS) + "};")
    lines.append("    static final int[] RADIUS = {" + ", ".join(str(r["radius"]) for r in results) + "};")
    lines.append("    static final int[] HEIGHT = {" + ", ".join(str(r["height"]) for r in results) + "};")
    for name, key in (("CELLS", "cells"), ("BOXES", "boxes"), ("EMITTERS", "emit")):
        lines.append(f"    static final String[] {name} = {{")
        for r in results:
            lines.append(f"            // {r['key']}")
            s = r[key]
            chunks = [s[i:i + 100] for i in range(0, len(s), 100)] or [""]
            lines.append("            " + "\n                    + ".join(f'"{c}"' for c in chunks) + ",")
        lines.append("    };")
    lines.append("}")
    return ("\n".join(lines) + "\n").replace("\n", "\r\n")


def main():
    preview_dir = None
    if "--preview" in sys.argv:
        preview_dir = Path(sys.argv[sys.argv.index("--preview") + 1])
    tex_fns = textures()
    tex_px = {}
    for name, fn in tex_fns.items():
        px = fn()
        tex_px[name] = px
        write_png(A / "textures" / "block" / f"{name}.png", px)
        meta = A / "textures" / "block" / f"{name}.png.mcmeta"
        if name in ANIMATED:
            dump(meta, {"animation": {"frametime": ANIMATED[name], "interpolate": True}})
        elif meta.exists():
            meta.unlink()

    legacy, legacy_tm = legacy_designs()
    results = []
    for idx, (key, design, tm) in enumerate(TIERS, start=1):
        d = design()
        for e in d.els:
            assert e["tex"] in tm, (key, e["tex"])
        order, pieces, boxes = build(d)
        name = f"statue_{key}"
        # cell models
        model_of = {}
        for i, c in enumerate(order):
            els = pieces.get(c, [])
            used = {el["faces"][next(iter(el["faces"]))]["texture"][1:] for el in els}
            mpath = f"block/statue/{key}_c{i}"
            if els:
                dump(A / "models" / f"{mpath}.json", {"parent": "minecraft:block/block", "textures": tex_map(tm, used),
                                                      "elements": els})
            else:
                dump(A / "models" / f"{mpath}.json", {"textures": {"particle": f"{NS}:block/{tm['main']}"}})
            model_of[i] = f"{NS}:{mpath}"
        empty = f"block/statue/{key}_empty"
        dump(A / "models" / f"{empty}.json", {"textures": {"particle": f"{NS}:block/{tm['main']}"}})
        # legacy models (pre-1.2 footprint)
        lb = legacy[key]
        base_boxes = [b for b in lb if b["t"][1] <= 32]
        top_boxes = [b for b in lb if b["f"][1] >= 32]
        lmodel = {"parent": "minecraft:block/block", "textures": tex_map(legacy_tm[key]),
                  "elements": [legacy_element(b) for b in base_boxes]}
        if idx >= 3:
            lmodel["ambientocclusion"] = False
        dump(A / "models" / "block" / f"{name}_legacy.json", lmodel)
        dump(A / "models" / "block" / f"{name}_part.json", {"textures": {"particle": f"{NS}:block/{legacy_tm[key]['main']}"}})
        if top_boxes:
            dump(A / "models" / "block" / f"{name}_top.json", {
                "parent": "minecraft:block/block", "ambientocclusion": False, "textures": tex_map(legacy_tm[key]),
                "elements": [legacy_element(b, dy=32) for b in top_boxes]})
        stale = A / "models" / "block" / f"{name}.json"
        if stale.exists():
            stale.unlink()
        # item
        item = item_model(d, tm)
        dump(A / "models" / "item" / f"{name}.json", item)
        # base blockstate: new footprint or legacy
        variants = {}
        for f, r in FACINGS:
            for legacy_flag in ("false", "true"):
                m = model_of[0] if legacy_flag == "false" else f"{NS}:block/{name}_legacy"
                variants[f"facing={f},legacy={legacy_flag}"] = {"model": m} | ({"y": r} if r else {})
        dump(A / "blockstates" / f"{name}.json", {"variants": variants})
        # piece blockstate: cell 1..max(2, n-1) (padding cells are empty)
        n = len(order)
        pv = {}
        for cell in range(1, max(2, n - 1) + 1):
            for f, r in FACINGS:
                m = model_of[cell] if cell < n else f"{NS}:{empty}"
                pv[f"cell={cell},facing={f}"] = {"model": m} | ({"y": r} if r else {})
        dump(A / "blockstates" / f"{name}_piece.json", {"variants": pv})
        # loot table: the base drops the statue (also when blown up: it's very expensive)
        dump(D / NS / "loot_table" / "blocks" / f"{name}.json", {
            "type": "minecraft:block",
            "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{NS}:{name}"}]}]})
        emit = ";".join(f"{x:.2f},{y:.2f},{z:.2f},{EMITTER_KINDS.index(k)}" for (x, y, z, k) in d.emit)
        results.append({
            "key": key, "radius": d.radius, "height": d.height,
            "cells": ";".join(f"{c[0]},{c[1]},{c[2]}" for c in order),
            "boxes": "|".join("".join("".join(str(v) for v in b) for b in boxes[c]) for c in order),
            "emit": emit, "design": d, "order": order, "pieces": pieces, "tm": tm, "item": item,
        })
        nel = sum(len(v) for v in pieces.values())
        print(f"  {key}: {len(d.els)} cuboids -> {nel} model elements in {n} blocks "
              f"({2 * d.radius + 1}x{2 * d.radius + 1}x{d.height}), {sum(len(b) for b in boxes.values())} collision boxes")

    # legacy part blockstate (pre-1.2 statues: levels 1..2 above the base)
    part_variants = {}
    for idx, (key, _, _) in enumerate(TIERS, start=1):
        has_top = any(b["f"][1] >= 32 for b in legacy[key])
        for level in (1, 2):
            for f, r in FACINGS:
                m = f"{NS}:block/statue_{key}_top" if (level == 2 and has_top) else f"{NS}:block/statue_{key}_part"
                v = {"model": m}
                if r and m.endswith("_top"):
                    v["y"] = r
                part_variants[f"facing={f},level={level},tier={idx}"] = v
    dump(A / "blockstates" / "statue_part.json", {"variants": part_variants})

    names = [f"{NS}:statue_{t[0]}" for t in TIERS]
    dump(D / NS / "tags" / "block" / "luxury_statues.json", {"replace": False, "values": names})
    dump(D / NS / "tags" / "item" / "luxury_statues.json", {"replace": False, "values": names})
    # mineable/pickaxe, dragon_immune and wither_immune are shared with other generators: merge, never drop their
    # entries. Withers and the ender dragon break blocks whatever their blast resistance, and breaking any block of a
    # statue breaks (drops) the whole statue: every statue block is immune to both.
    every = names + [f"{NS}:statue_part"] + [f"{NS}:statue_{t[0]}_piece" for t in TIERS]
    for tag in ("mineable/pickaxe", "dragon_immune", "wither_immune"):
        path = D / "minecraft" / "tags" / "block" / f"{tag}.json"
        vals = json.loads(path.read_text(encoding="utf-8"))["values"] if path.exists() else []
        if tag == "dragon_immune" and f"#{NS}:luxury_statues" in vals:
            every_tag = [v for v in every if v not in names]  # the bases are already in through #tcgshop:luxury_statues
        else:
            every_tag = every
        for v in every_tag:
            if v not in vals:
                vals.append(v)
        dump(path, {"replace": False, "values": vals})

    JAVA.write_bytes(java_class(results).encode("utf-8"))
    print("Statues generated:", len(TIERS), "tiers,", len(tex_fns), "textures ->", JAVA.name)
    if preview_dir:
        import statue_preview  # tools/statue_preview.py (optional, needs numpy)
        statue_preview.render_all(results, tex_px, preview_dir, corners_of)


if __name__ == "__main__":
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    main()
