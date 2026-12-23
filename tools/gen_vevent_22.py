#!/usr/bin/env python3
"""
2.2.0 village events: original GUI art of the village shop competitive events (VillageEventScreen).

  * gui/vevent/pocket.png    64x64  Pocket Cup emblem: a rounded "app tile" in the TCG Pocket look of the mod (ice cyan
                                    -> violet gradient, a soft pixel grid), a white card with a four-point sparkle.
  * gui/vevent/standard.png  64x64  Standard Open emblem: a printed-gold laurel ring on a deep red disc, a card with a star.
  * gui/vevent/expanded.png  64x64  Expanded Masters emblem: a violet shield, two fanned cards and a small gold crown.
  * gui/vevent/skulls.png    18x9   difficulty icons: [lit skull | dim skull], 9x9 each.
  * gui/vevent/bracket.png   16x48  bracket node states: [won | current | lost], 16x16 each.

All shapes are drawn with 4x supersampling (anti-aliased edges). Standard library only.

Usage:  python -I -X utf8 tools/gen_vevent_22.py      (idempotent)
"""
import math
import struct
import zlib
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
OUT = PROJECT / "common" / "src" / "main" / "resources" / "assets" / "tcgshop" / "textures" / "gui" / "vevent"


# ============================================================================================ PNG + canvas

def write_png(path, w, h, px):
    """px: list of (r, g, b, a) rows-major, w*h entries."""
    path.parent.mkdir(parents=True, exist_ok=True)
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        for x in range(w):
            r, g, b, a = px[y * w + x]
            raw += bytes((r, g, b, a))

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b"")
    path.write_bytes(png)


class Canvas:
    """Float RGBA canvas at SS x the output size; shapes are coverage tests on sample centres."""
    SS = 4

    def __init__(self, w, h):
        self.w, self.h = w, h
        self.W, self.H = w * self.SS, h * self.SS
        self.c = [[0.0, 0.0, 0.0, 0.0] for _ in range(self.W * self.H)]

    def plot(self, X, Y, col, a=1.0):
        if not (0 <= X < self.W and 0 <= Y < self.H):
            return
        r, g, b, ca = col
        sa = ca * a
        d = self.c[Y * self.W + X]
        oa = d[3]
        na = sa + oa * (1 - sa)
        if na <= 0:
            return
        for i, v in enumerate((r, g, b)):
            d[i] = (v * sa + d[i] * oa * (1 - sa)) / na
        d[3] = na

    def fill(self, inside, color_at):
        """inside(x, y) -> bool, color_at(x, y) -> (r, g, b, a); x, y in output pixel units (float)."""
        s = self.SS
        for Y in range(self.H):
            y = (Y + 0.5) / s
            for X in range(self.W):
                x = (X + 0.5) / s
                if inside(x, y):
                    self.plot(X, Y, color_at(x, y))

    def pixels(self):
        s = self.SS
        out = []
        for y in range(self.h):
            for x in range(self.w):
                acc = [0.0, 0.0, 0.0, 0.0]
                for yy in range(s):
                    for xx in range(s):
                        d = self.c[(y * s + yy) * self.W + x * s + xx]
                        a = d[3]
                        acc[0] += d[0] * a
                        acc[1] += d[1] * a
                        acc[2] += d[2] * a
                        acc[3] += a
                n = s * s
                a = acc[3] / n
                if a <= 0:
                    out.append((0, 0, 0, 0))
                    continue
                out.append(tuple(max(0, min(255, int(round(v)))) for v in (acc[0] / acc[3], acc[1] / acc[3], acc[2] / acc[3], a * 255)))
        return out


def hexc(h, a=1.0):
    return ((h >> 16) & 255, (h >> 8) & 255, h & 255, a)


def lerp(c1, c2, t):
    t = max(0.0, min(1.0, t))
    return tuple(c1[i] + (c2[i] - c1[i]) * t for i in range(4))


def rrect(x0, y0, x1, y1, r):
    def inside(x, y):
        if x < x0 or x > x1 or y < y0 or y > y1:
            return False
        cx = min(max(x, x0 + r), x1 - r)
        cy = min(max(y, y0 + r), y1 - r)
        return (x - cx) ** 2 + (y - cy) ** 2 <= r * r
    return inside


def circle(cx, cy, r):
    return lambda x, y: (x - cx) ** 2 + (y - cy) ** 2 <= r * r


def ring(cx, cy, r0, r1):
    return lambda x, y: r0 * r0 <= (x - cx) ** 2 + (y - cy) ** 2 <= r1 * r1


def poly(pts):
    def inside(x, y):
        c = False
        n = len(pts)
        for i in range(n):
            x1, y1 = pts[i]
            x2, y2 = pts[(i + 1) % n]
            if (y1 > y) != (y2 > y) and x < (x2 - x1) * (y - y1) / (y2 - y1) + x1:
                c = not c
        return c
    return inside


def rotated(inside, cx, cy, deg):
    a = math.radians(deg)
    ca, sa = math.cos(a), math.sin(a)

    def f(x, y):
        dx, dy = x - cx, y - cy
        return inside(cx + dx * ca + dy * sa, cy - dx * sa + dy * ca)
    return f


def star(cx, cy, r_out, r_in, points=5, rot=-90):
    pts = []
    for i in range(points * 2):
        r = r_out if i % 2 == 0 else r_in
        a = math.radians(rot + i * 180 / points)
        pts.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return poly(pts)


def capsule(x0, y0, x1, y1, r):
    """A thick line segment with round ends."""
    def inside(x, y):
        dx, dy = x1 - x0, y1 - y0
        t = max(0.0, min(1.0, ((x - x0) * dx + (y - y0) * dy) / (dx * dx + dy * dy)))
        return (x - x0 - t * dx) ** 2 + (y - y0 - t * dy) ** 2 <= r * r
    return inside


def solid(c):
    return lambda x, y: c


# ============================================================================================ emblems

def pocket():
    cv = Canvas(64, 64)
    top, bot = hexc(0x7FD8FF), hexc(0xB98CFF)
    cv.fill(rrect(3, 3, 61, 61, 14), solid(hexc(0x0E1A2E)))  # dark rim
    cv.fill(rrect(5, 5, 59, 59, 12), lambda x, y: lerp(top, bot, (x + y - 10) / 108))
    # soft digital grid
    cv.fill(lambda x, y: rrect(5, 5, 59, 59, 12)(x, y) and ((int(x) % 6 == 0) or (int(y) % 6 == 0)), solid(hexc(0xFFFFFF, 0.10)))
    # glossy top
    cv.fill(lambda x, y: rrect(7, 7, 57, 30, 10)(x, y), lambda x, y: hexc(0xFFFFFF, 0.22 * (1 - (y - 7) / 23)))
    # card (white, slight tilt) with a violet window
    card = rotated(rrect(20, 14, 44, 50, 3.5), 32, 32, -8)
    cv.fill(rotated(rrect(21, 15.5, 45, 51.5, 3.5), 32, 32, -8), solid(hexc(0x1B1440, 0.45)))  # shadow
    cv.fill(card, solid(hexc(0xFFFFFF)))
    cv.fill(rotated(rrect(23, 17, 41, 33, 2), 32, 32, -8), lambda x, y: lerp(hexc(0x9EE6FF), hexc(0xC9A8FF), (y - 17) / 16))
    cv.fill(rotated(rrect(23, 36, 41, 38, 1), 32, 32, -8), solid(hexc(0xB7C3D9)))
    cv.fill(rotated(rrect(23, 41, 36, 43, 1), 32, 32, -8), solid(hexc(0xB7C3D9)))
    # four-point sparkle
    cv.fill(star(46, 16, 9, 2.2, 4, -90), solid(hexc(0xFFFFFF)))
    cv.fill(star(46, 16, 4, 1.2, 4, -45), solid(hexc(0xFFF6B0)))
    cv.fill(star(17, 47, 4.5, 1.2, 4, -90), solid(hexc(0xFFFFFF, 0.9)))
    return cv


def standard():
    cv = Canvas(64, 64)
    gold_hi, gold_lo = hexc(0xFFE58A), hexc(0xB8861E)
    cv.fill(circle(32, 32, 30), lambda x, y: lerp(gold_hi, gold_lo, (y - 2) / 60))  # gold rim
    cv.fill(circle(32, 32, 26.5), lambda x, y: lerp(hexc(0xD9343A), hexc(0x6E0F18), math.hypot(x - 26, y - 24) / 34))
    cv.fill(ring(32, 32, 26.5, 27.5), solid(hexc(0x5A3A08, 0.8)))
    # laurel leaves along the lower ring (two branches)
    for side in (-1, 1):
        for i in range(6):
            ang = math.radians(90 + side * (28 + i * 19))
            lx, ly = 32 + 21.5 * math.cos(ang), 32 + 21.5 * math.sin(ang)
            leaf = rotated(lambda x, y, lx=lx, ly=ly: ((x - lx) / 4.4) ** 2 + ((y - ly) / 2.0) ** 2 <= 1, lx, ly,
                           -(math.degrees(ang) + 90) + side * 30)
            cv.fill(leaf, lambda x, y: lerp(gold_hi, gold_lo, (y - 10) / 44))
    # card with a gold star
    cv.fill(rrect(22.5, 15.5, 42.5, 45.5, 2.5), solid(hexc(0x2A0508, 0.5)))
    cv.fill(rrect(21, 14, 41, 44, 2.5), solid(hexc(0xFFF7E6)))
    cv.fill(rrect(23, 16, 39, 42, 1.5), lambda x, y: lerp(hexc(0xFFE58A), hexc(0xE8B730), (y - 16) / 26))
    cv.fill(star(31, 29, 9, 3.8), solid(hexc(0xFFFFFF)))
    cv.fill(star(31, 29, 6, 2.6), solid(hexc(0xD9343A)))
    # top gloss
    cv.fill(lambda x, y: circle(32, 32, 29)(x, y) and y < 20, lambda x, y: hexc(0xFFFFFF, 0.14 * (1 - (y - 3) / 17)))
    return cv


def expanded():
    cv = Canvas(64, 64)
    shield = [(32, 3), (58, 11), (56, 36), (32, 61), (8, 36), (6, 11)]
    inner = [(32, 7), (54, 14), (52.5, 35), (32, 56.5), (11.5, 35), (10, 14)]
    cv.fill(poly(shield), lambda x, y: lerp(hexc(0xE9D27A), hexc(0x8C6B12), y / 64))
    cv.fill(poly(inner), lambda x, y: lerp(hexc(0x6B3FC4), hexc(0x24104F), (y - 7) / 50))
    cv.fill(lambda x, y: poly(inner)(x, y) and abs((x - 32) - (y - 30) * 0.0) < 0.6, solid(hexc(0xFFFFFF, 0.08)))
    # two fanned cards
    for deg, col in ((-14, hexc(0xCFE9FF)), (10, hexc(0xFFFFFF))):
        cv.fill(rotated(rrect(23, 20, 41, 46, 2.5), 32, 40, deg), solid(hexc(0x0B0420, 0.45)))
        cv.fill(rotated(rrect(22, 19, 40, 45, 2.5), 32, 40, deg), solid(col))
        cv.fill(rotated(rrect(24, 21, 38, 33, 1.5), 32, 40, deg), lambda x, y: lerp(hexc(0x7FE0A0), hexc(0x3A9C6A), (y - 21) / 12))
    # crown
    crown = [(22, 18), (24, 9), (28, 14), (32, 6), (36, 14), (40, 9), (42, 18)]
    cv.fill(poly(crown), lambda x, y: lerp(hexc(0xFFF0A8), hexc(0xD39B1C), (y - 6) / 12))
    for cx in (24, 32, 40):
        cv.fill(circle(cx, 9 if cx != 32 else 6, 1.6), solid(hexc(0xFFFFFF)))
    cv.fill(lambda x, y: poly(inner)(x, y) and y < 24, lambda x, y: hexc(0xFFFFFF, 0.10 * (1 - (y - 7) / 17)))
    return cv


def skull(lit):
    """9x9 skull: lit = bone white with a red glow; dim = dark slate."""
    cv = Canvas(9, 9)
    bone = hexc(0xF4EEE2) if lit else hexc(0x3A3F52)
    edge = hexc(0x8A1C1C) if lit else hexc(0x1C1F2A)
    cv.fill(lambda x, y: circle(4.5, 4.0, 4.1)(x, y) or rrect(2.2, 4.5, 6.8, 8.6, 1.0)(x, y), solid(edge))
    cv.fill(lambda x, y: circle(4.5, 4.0, 3.3)(x, y) or rrect(2.9, 4.5, 6.1, 7.9, 0.6)(x, y), solid(bone))
    eye = hexc(0xC81E1E) if lit else hexc(0x181A22)
    cv.fill(circle(3.1, 4.2, 1.0), solid(eye))
    cv.fill(circle(5.9, 4.2, 1.0), solid(eye))
    cv.fill(poly([(4.5, 5.4), (4.0, 6.3), (5.0, 6.3)]), solid(edge))
    return cv


def node(kind):
    """16x16 bracket node: 0 = won (green check), 1 = current (gold play arrow), 2 = lost (red cross)."""
    cv = Canvas(16, 16)
    rim, fill_hi, fill_lo = [
        (hexc(0x1D5C2E), hexc(0x7BE08F), hexc(0x2F9A4A)),
        (hexc(0x6B4A08), hexc(0xFFE58A), hexc(0xD39B1C)),
        (hexc(0x5C1414), hexc(0xFF8A8A), hexc(0xC0303A)),
    ][kind]
    cv.fill(circle(8, 8, 7.6), solid(rim))
    cv.fill(circle(8, 8, 6.4), lambda x, y: lerp(fill_hi, fill_lo, (y - 1.6) / 12.8))
    white = hexc(0xFFFFFF)
    if kind == 0:
        cv.fill(capsule(4.6, 8.2, 7.0, 10.8, 1.05), solid(white))
        cv.fill(capsule(7.0, 10.8, 11.6, 5.2, 1.05), solid(white))
    elif kind == 1:
        cv.fill(poly([(6, 4.4), (11.8, 8), (6, 11.6)]), solid(white))
    else:
        cv.fill(capsule(5.2, 5.2, 10.8, 10.8, 1.0), solid(white))
        cv.fill(capsule(10.8, 5.2, 5.2, 10.8, 1.0), solid(white))
    cv.fill(lambda x, y: circle(8, 8, 6.4)(x, y) and y < 6, lambda x, y: hexc(0xFFFFFF, 0.25 * (1 - (y - 1.6) / 4.4)))
    return cv


def strip(canvases, w, h, horizontal=True):
    tiles = [c.pixels() for c in canvases]
    n = len(tiles)
    W, H = (w * n, h) if horizontal else (w, h * n)
    out = [(0, 0, 0, 0)] * (W * H)
    for i, t in enumerate(tiles):
        for y in range(h):
            for x in range(w):
                X, Y = (x + i * w, y) if horizontal else (x, y + i * h)
                out[Y * W + X] = t[y * w + x]
    return W, H, out


def main():
    for name, fn in (("pocket", pocket), ("standard", standard), ("expanded", expanded)):
        write_png(OUT / (name + ".png"), 64, 64, fn().pixels())
    W, H, px = strip([skull(True), skull(False)], 9, 9, True)
    write_png(OUT / "skulls.png", W, H, px)
    W, H, px = strip([node(0), node(1), node(2)], 16, 16, False)
    write_png(OUT / "bracket.png", W, H, px)
    print("wrote", sorted(p.name for p in OUT.glob("*.png")))


if __name__ == "__main__":
    main()
