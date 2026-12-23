#!/usr/bin/env python3
"""
1.8.0 cosmetics textures (duel/Cosmetics.java EXTRAS), all original and procedurally generated here (no copyrighted art):

  * Sleeves (Kind.SLEEVE): the card back a player's cards show in duels. 126x176 (63:88), rounded corners, a trim-coloured
    border, a main-colour field with a subtle diagonal weave and an original geometric emblem in the middle.
    textures/gui/cosmetics/sleeve/<id>.png
  * Playmats (Kind.PLAYMAT): the duel board's centre mat. 256x160, a main-colour cloth with a vignette, a per-id pattern
    (hex grid, dots, stripes, strata...), a trim-coloured border, centre line and centre circle.
    textures/gui/cosmetics/playmat/<id>.png
  * Binder covers (Kind.BINDER_COVER): a 64x64 seamless leather tile (wrapping grain) with a per-id trim motif; the
    collection binder tiles it over its frame. textures/gui/cosmetics/binder_cover/<id>.png
  * Phone frames (Kind.PHONE_FRAME) are drawn in code from their two colours (a 7 px bezel has no room for art), so no
    texture is written for them. The "classic" id of every kind is the mod's default look and has no texture either.

Every client renderer falls back to a tint of the cosmetic's colours when its texture is missing, so a missing PNG never
shows the missing-texture checkerboard. The table below mirrors Cosmetics.buildExtras(); keep both in step.

Usage:  python -I -X utf8 tools/gen_cosmetics_18.py      (standard library only; idempotent, fixed seeds)
"""
import math
import random
import struct
import zlib
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
OUT = PROJECT / "common" / "src" / "main" / "resources" / "assets" / "tcgshop" / "textures" / "gui" / "cosmetics"


# ====================================================================================== table (mirror of Cosmetics.java)

def _c(h):
    h = h & 0xFFFFFF
    return ((h >> 16) & 255, (h >> 8) & 255, h & 255)


EXTRAS = []  # (kind, id, main, trim)
for g, m, t in [("grass", 0xFF3FA34D, 0xFFE8FFD8), ("fire", 0xFFE0402A, 0xFFFFD34D), ("water", 0xFF2E86DE, 0xFFE6F6FF),
                ("lightning", 0xFFF5C542, 0xFF2B2B33), ("psychic", 0xFFB04BC9, 0xFFFFE0FA), ("fighting", 0xFFB8622A, 0xFFFFE2C2),
                ("darkness", 0xFF2A2A3A, 0xFFE33B3B), ("metal", 0xFF8E99A8, 0xFFF4F6FA)]:
    EXTRAS.append(("sleeve", "gym_" + g, m, t))
EXTRAS += [
    ("playmat", "elite_four", 0xFF4B2A7A, 0xFFF2C14E),
    ("binder_cover", "champion", 0xFF8A1C1C, 0xFFF2C14E),
    ("phone_frame", "rocket", 0xFF1A1A1E, 0xFFD62828),
    ("sleeve", "rocket", 0xFF26262C, 0xFFD62828),
    ("binder_cover", "fossil", 0xFF8A6A3A, 0xFFE8D8B0),
    ("playmat", "fossil", 0xFFA07840, 0xFF4A3A28),
    ("sleeve", "mono_cup", 0xFFFFFFFF, 0xFF3A6FD8),
    ("playmat", "retro", 0xFF6E8C94, 0xFFFFC928),
    ("phone_frame", "glc", 0xFF0E4A4A, 0xFF3FB8A8),
    ("sleeve", "expanded", 0xFF1F4E9C, 0xFFF2C14E),
    ("sleeve", "challenger", 0xFFD94BC9, 0xFFFFF4D0),
    ("phone_frame", "challenger_ladder", 0xFFFFFFFF, 0xFFD94BC9),
]
for n, m in [("kael", 0xFF5B3596), ("rina", 0xFFC99A1E), ("orin", 0xFF3A8FC8), ("vesper", 0xFF2A1840), ("juno", 0xFFE06FD8),
             ("brask", 0xFF7D8894), ("selka", 0xFF1F7A70), ("tamsin", 0xFFB83A18), ("corvin", 0xFF242B52), ("aurelia", 0xFFF2C14E)]:
    EXTRAS.append(("playmat", "ch_" + n, m, 0xFFFFF4D0))
EXTRAS += [
    ("sleeve", "pass_bronze", 0xFFB0763A, 0xFFFFE2C2),
    ("playmat", "pass_silver", 0xFFC0C8D4, 0xFF3A4478),
    ("binder_cover", "pass_gold", 0xFFFFC233, 0xFF8A6A1A),
    ("phone_frame", "pass_platinum", 0xFF6FE3D9, 0xFF1A1F3D),
    ("sleeve", "pass_master", 0xFF8F5BD8, 0xFFFFD34D),
]


# ====================================================================================== PNG / colour

def clamp(v):
    return max(0, min(255, int(round(v))))


class Img:
    def __init__(self, w, h):
        self.w, self.h = w, h
        self.px = [[(0, 0, 0, 0)] * w for _ in range(h)]

    def put(self, x, y, rgb, a=1.0):
        if not (0 <= x < self.w and 0 <= y < self.h) or a <= 0:
            return
        r0, g0, b0, a0 = self.px[y][x]
        a = min(1.0, a)
        na = a + a0 / 255 * (1 - a)
        if na <= 0:
            return
        mixc = [(rgb[i] * a + (r0, g0, b0)[i] * (a0 / 255) * (1 - a)) / na for i in range(3)]
        self.px[y][x] = (mixc[0], mixc[1], mixc[2], na * 255)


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
    return tuple(min(255, c[i] * k) for i in range(3))


def lum(c):
    return (0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]) / 255


def rounded_inside(x, y, w, h, r):
    """Coverage (0..1) of pixel (x, y) inside a w x h rect with corner radius r."""
    cx = min(max(x + 0.5, r), w - r)
    cy = min(max(y + 0.5, r), h - r)
    d = math.hypot(x + 0.5 - cx, y + 0.5 - cy)
    return max(0.0, min(1.0, r - d + 0.5))


# ====================================================================================== emblems (shape tests in -1..1)

def poly_in(px, py, pts):
    inside = False
    n = len(pts)
    j = n - 1
    for i in range(n):
        xi, yi = pts[i]
        xj, yj = pts[j]
        if (yi > py) != (yj > py) and px < (xj - xi) * (py - yi) / (yj - yi + 1e-12) + xi:
            inside = not inside
        j = i
    return inside


def star_pts(n, ro, ri, rot=-math.pi / 2):
    pts = []
    for k in range(n * 2):
        r = ro if k % 2 == 0 else ri
        a = rot + k * math.pi / n
        pts.append((math.cos(a) * r, math.sin(a) * r))
    return pts


STAR5 = star_pts(5, 0.95, 0.4)
STAR4 = star_pts(4, 0.95, 0.28)
BOLT = [(0.15, -0.95), (-0.55, 0.12), (-0.05, 0.12), (-0.25, 0.95), (0.55, -0.2), (0.05, -0.2), (0.3, -0.95)]
HEX = [(math.cos(a) * 0.9, math.sin(a) * 0.9) for a in [k * math.pi / 3 for k in range(6)]]
OCT = [(math.cos(a) * 0.85, math.sin(a) * 0.85) for a in [math.pi / 8 + k * math.pi / 4 for k in range(8)]]


def shape(kind, x, y):
    r = math.hypot(x, y)
    if kind == "leaf":  # vesica rotated 45 degrees, with a midrib cut
        u, v = (x + y) / math.sqrt(2), (y - x) / math.sqrt(2)
        inside = math.hypot(u - 0.55, v) < 1.0 and math.hypot(u + 0.55, v) < 1.0 and abs(v) < 0.95
        return inside and not (abs(u) < 0.06 and abs(v) < 0.7)
    if kind == "flame":
        if y > 0.1:
            return math.hypot(x, y - 0.25) < 0.62
        w = 0.62 * (1 - (0.1 - y) / 1.05)
        return abs(x + 0.12 * math.sin((y + 1) * 3)) < max(0.0, w) and y > -0.95
    if kind == "drop":
        if y > -0.05:
            return math.hypot(x, y - 0.3) < 0.6
        w = 0.6 * (1 - (-0.05 - y) / 0.9)
        return abs(x) < max(0.0, w)
    if kind == "bolt":
        return poly_in(x, y, BOLT)
    if kind == "spiral":  # concentric rings with an eye
        return r < 0.25 or (0.42 < r < 0.58) or (0.75 < r < 0.92)
    if kind == "fist":
        return poly_in(x, y, OCT) and not (0.25 < r < 0.4)
    if kind == "crescent":
        return r < 0.9 and math.hypot(x - 0.38, y - 0.2) > 0.72
    if kind == "gear":
        a = math.atan2(y, x)
        tooth = 0.9 if (math.cos(a * 8) > 0.2) else 0.72
        return r < tooth and r > 0.28
    if kind == "star4":
        return poly_in(x, y, STAR4)
    if kind == "star":
        return poly_in(x, y, STAR5)
    if kind == "hex":
        return poly_in(x, y, HEX) and not poly_in(x * 1.6, y * 1.6, HEX)
    if kind == "cup":
        bowl = y < 0.15 and y > -0.75 and abs(x) < 0.62 * (1 - max(0.0, y + 0.1) * 0.9) + 0.02
        handles = abs(math.hypot(abs(x) - 0.6, y + 0.42) - 0.22) < 0.07 and abs(x) > 0.6
        stem = abs(x) < 0.1 and 0.1 <= y < 0.6
        base = abs(x) < 0.45 and 0.6 <= y < 0.82
        return bowl or handles or stem or base
    if kind == "ribbon":
        return (abs(x) < 0.3 and -0.9 < y < 0.9 and not (y > 0.6 and abs(x) < 0.3 - (0.9 - y))) or r < 0.45
    if kind.startswith("chev"):
        n = int(kind[4:])
        for k in range(n):
            oy = (k - (n - 1) / 2) * 0.5
            yy = y - oy - abs(x) * 0.6
            if abs(x) < 0.8 and -0.12 < yy < 0.12:
                return True
        return False
    return poly_in(x, y, [(0, -0.9), (0.7, 0), (0, 0.9), (-0.7, 0)])  # diamond


SLEEVE_EMBLEM = {
    "gym_grass": "leaf", "gym_fire": "flame", "gym_water": "drop", "gym_lightning": "bolt", "gym_psychic": "spiral",
    "gym_fighting": "fist", "gym_darkness": "crescent", "gym_metal": "gear", "rocket": "star4", "mono_cup": "cup",
    "expanded": "hex", "challenger": "ribbon", "pass_bronze": "chev1", "pass_master": "chev3",
}


def emblem(img, kind, cx, cy, rad, col, outline, ss=3):
    x0, x1 = int(cx - rad - 3), int(cx + rad + 3)
    y0, y1 = int(cy - rad - 3), int(cy + rad + 3)
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            cov = 0
            near = 0
            for sy in range(ss):
                for sx in range(ss):
                    u = (x + (sx + 0.5) / ss - cx) / rad
                    v = (y + (sy + 0.5) / ss - cy) / rad
                    if shape(kind, u, v):
                        cov += 1
                    elif any(shape(kind, u + du, v + dv) for du, dv in ((0.07, 0), (-0.07, 0), (0, 0.07), (0, -0.07))):
                        near += 1
            n = ss * ss
            if near:
                img.put(x, y, outline, near / n * 0.85)
            if cov:
                img.put(x, y, col, cov / n)


# ====================================================================================== sleeves

def sleeve(sid, main, trim):
    W, H = 126, 176
    img = Img(W, H)
    rng = random.Random("sleeve:" + sid)
    light, dark = shade(main, 1.25), shade(main, 0.62)
    if lum(main) > 0.85:  # white sleeves get a soft grey field so the emblem reads
        light, dark = (250, 250, 252), (205, 212, 226)
    for y in range(H):
        for x in range(W):
            cov = rounded_inside(x, y, W, H, 7)
            if cov <= 0:
                continue
            border = min(x, y, W - 1 - x, H - 1 - y)
            if border < 5:
                c = shade(trim, 0.92 + 0.08 * (border / 5))
            else:
                t = y / H
                c = mix(light, dark, t)
                weave = ((x + y) // 6) % 2 == 0
                c = shade(c, 1.07 if weave else 0.97)
                c = shade(c, 0.98 + rng.random() * 0.04)
                # radial glow behind the emblem
                d = math.hypot(x - W / 2, y - H / 2) / (W * 0.55)
                c = mix(c, shade(main, 1.45), max(0.0, 0.35 - d * 0.5))
                if border in (9, 10):
                    c = mix(c, trim, 0.75)
            img.put(x, y, c, cov)
    # corner diamonds
    for (dx, dy) in ((16, 16), (W - 17, 16), (16, H - 17), (W - 17, H - 17)):
        emblem(img, "diamond", dx, dy, 4.5, trim, dark, 2)
    emblem(img, SLEEVE_EMBLEM.get(sid, "star"), W / 2, H / 2, 30, trim, shade(dark, 0.55))
    return img


# ====================================================================================== playmats

PLAYMAT_PATTERN = {"elite_four": "diamonds", "fossil": "strata", "retro": "grid", "pass_silver": "stripes"}


def playmat(pid, main, trim):
    W, H = 256, 160
    img = Img(W, H)
    rng = random.Random("playmat:" + pid)
    pat = PLAYMAT_PATTERN.get(pid, ["hex", "dots", "waves", "diamonds"][sum(map(ord, pid)) % 4] if pid.startswith("ch_") else "dots")
    base = main
    if lum(main) > 0.8:
        base = shade(main, 0.85)
    for y in range(H):
        for x in range(W):
            cov = rounded_inside(x, y, W, H, 10)
            if cov <= 0:
                continue
            d = math.hypot((x - W / 2) / (W / 2), (y - H / 2) / (H / 2))
            c = shade(base, 1.12 - 0.35 * d * d)
            c = shade(c, 0.97 + rng.random() * 0.06)
            m = 0.0
            if pat == "dots":
                m = 1.0 if math.hypot((x % 12) - 6, (y % 12) - 6) < 1.6 else 0.0
            elif pat == "grid":
                m = 1.0 if x % 16 == 0 or y % 16 == 0 else 0.0
            elif pat == "stripes":
                m = 1.0 if (x + y) % 14 < 3 else 0.0
            elif pat == "strata":
                m = 1.0 if (y + 4 * math.sin(x / 17) + 2 * math.sin(x / 7)) % 18 < 2.2 else 0.0
            elif pat == "waves":
                m = 1.0 if abs(((y + 5 * math.sin(x / 11)) % 14) - 7) < 1.0 else 0.0
            elif pat == "diamonds":
                m = 1.0 if (abs((x % 20) - 10) + abs((y % 20) - 10)) in (9, 10) else 0.0
            elif pat == "hex":
                q = (x / 10.0, y / 8.66)
                row = int(q[1])
                xx = q[0] + (0.5 if row % 2 else 0)
                fx, fy = xx - math.floor(xx), q[1] - row
                m = 1.0 if (fx < 0.08 or fy < 0.1) else 0.0
            c = mix(c, trim, 0.16 * m)
            border = min(x, y, W - 1 - x, H - 1 - y)
            if 5 <= border <= 6:
                c = mix(c, trim, 0.85)
            if abs(y - H / 2) < 0.8 and 10 < x < W - 10:
                c = mix(c, trim, 0.55)
            rr = math.hypot(x - W / 2, y - H / 2)
            if 21 <= rr <= 23:
                c = mix(c, trim, 0.6)
            img.put(x, y, c, cov)
    emblem(img, "star4", W / 2, H / 2, 11, trim, shade(base, 0.5), 2)
    return img


# ====================================================================================== binder covers (seamless 64x64)

COVER_MOTIF = {"champion": "lattice", "fossil": "amber", "pass_gold": "pinstripe"}


def binder_cover(bid, main, trim):
    N = 64
    img = Img(N, N)
    rng = random.Random("cover:" + bid)
    g = [[rng.random() for _ in range(N)] for _ in range(N)]
    # wrapping 3x3 blur twice = leather grain that tiles
    for _ in range(2):
        g = [[sum(g[(y + dy) % N][(x + dx) % N] for dy in (-1, 0, 1) for dx in (-1, 0, 1)) / 9 for x in range(N)] for y in range(N)]
    motif = COVER_MOTIF.get(bid, "lattice")
    for y in range(N):
        for x in range(N):
            c = shade(main, 0.82 + (g[y][x] - 0.5) * 0.9)
            m = 0.0
            if motif == "lattice":
                m = 1.0 if (x + y) % 32 in (0, 1) or (x - y) % 32 in (0, 1) else 0.0
                if (x % 32, y % 32) in ((16, 0), (0, 16)):
                    m = 1.0
            elif motif == "pinstripe":
                m = 1.0 if x % 16 == 0 else 0.0
            elif motif == "amber":
                for (ax, ay, ar) in ((14, 18, 6), (44, 40, 8), (50, 10, 4), (22, 52, 5)):
                    dx = min(abs(x - ax), N - abs(x - ax))
                    dy = min(abs(y - ay), N - abs(y - ay))
                    dd = math.hypot(dx, dy)
                    if dd < ar:
                        m = max(m, 0.9 - dd / ar * 0.4)
            c = mix(c, trim, 0.5 * m)
            img.put(x, y, c, 1.0)
    return img


# ====================================================================================== main

def main():
    n = 0
    for kind, cid, m, t in EXTRAS:
        main_c, trim_c = _c(m), _c(t)
        if kind == "sleeve":
            img = sleeve(cid, main_c, trim_c)
        elif kind == "playmat":
            img = playmat(cid, main_c, trim_c)
        elif kind == "binder_cover":
            img = binder_cover(cid, main_c, trim_c)
        else:
            continue  # phone frames: drawn in code from their colours
        write_png(OUT / kind / (cid + ".png"), img)
        n += 1
    print("wrote", n, "textures to", OUT)


if __name__ == "__main__":
    main()
