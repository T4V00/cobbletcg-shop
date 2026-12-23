#!/usr/bin/env python3
"""
2.0.0 (Phase 6) poster assets, all original and procedurally generated here (no copyrighted art, no Cobblemon assets):

  * textures/poster/bg/<id>.png: 20 backgrounds, 256x256 (one per Pokemon type mood + stadium + night_sky), drawn
    from gradients, noise and simple geometric motifs with fixed seeds.
  * textures/poster/white.png: 16x16 white (coloured frames / plates are vertex-coloured quads on it).
  * blockstates/poster_part.json + models/block/poster_part.json: the invisible multiblock cell (particle only).
  * data advancement poster_first (parent tcgshop:root, minecraft:impossible, granted by CardAdvancements.grant).

The id list mirrors poster/PosterData.BACKGROUNDS - keep both in step.
Usage:  python -I -X utf8 tools/gen_poster_bg.py      (standard library only; idempotent, fixed seeds)
"""
import json
import math
import random
import struct
import zlib
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
RES = PROJECT / "common" / "src" / "main" / "resources"
ASSETS = RES / "assets" / "tcgshop"
DATA = RES / "data" / "tcgshop"
S = 256

IDS = ["normal", "fire", "water", "grass", "electric", "ice", "fighting", "poison", "ground", "flying", "psychic", "bug",
       "rock", "ghost", "dragon", "dark", "steel", "fairy", "stadium", "night_sky"]


def write_png(path, w, h, px):
    """px: list of (r, g, b, a) rows-major."""
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        for x in range(w):
            r, g, b, a = px[y * w + x]
            raw += bytes((r, g, b, a))

    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)

    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
    data += chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def hexc(v):
    return ((v >> 16) & 255, (v >> 8) & 255, v & 255)


def lerp(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def mix(c, d, t):
    return lerp(c, d, t)


class Noise:
    """Smooth value noise (bilinear over a seeded lattice), tileable over the poster."""

    def __init__(self, seed, cells):
        r = random.Random(seed)
        self.n = cells
        self.v = [[r.random() for _ in range(cells)] for _ in range(cells)]

    def at(self, x, y):
        fx, fy = x / S * self.n, y / S * self.n
        x0, y0 = int(fx) % self.n, int(fy) % self.n
        x1, y1 = (x0 + 1) % self.n, (y0 + 1) % self.n
        tx, ty = fx - int(fx), fy - int(fy)
        tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
        a = self.v[y0][x0] + (self.v[y0][x1] - self.v[y0][x0]) * tx
        b = self.v[y1][x0] + (self.v[y1][x1] - self.v[y1][x0]) * tx
        return a + (b - a) * ty


def fbm(ns, x, y):
    return sum(n.at(x, y) * w for n, w in ns) / sum(w for _, w in ns)


def vgrad(top, bottom, y):
    return lerp(hexc(top), hexc(bottom), y / (S - 1))


def vignette(c, x, y, k=0.35):
    d = math.hypot(x - S / 2, y - S / 2) / (S * 0.72)
    f = 1 - k * d * d
    return tuple(max(0, min(255, int(v * f))) for v in c)


def paint(id_):
    seed = sum(ord(ch) * (i + 1) for i, ch in enumerate(id_))
    rnd = random.Random(seed)
    ns = [(Noise(seed, 4), 1.0), (Noise(seed + 1, 8), 0.5), (Noise(seed + 2, 16), 0.25)]
    px = [None] * (S * S)
    # per-design scattered features, computed once
    pts = [(rnd.uniform(0, S), rnd.uniform(0, S), rnd.uniform(3, 14)) for _ in range(40)]
    for y in range(S):
        for x in range(S):
            n = fbm(ns, x, y)
            u, v = x / S, y / S
            if id_ == "normal":
                c = vgrad(0xF3E9D6, 0xCDBB9C, y)
                r = math.hypot(x - S / 2, y - S * 0.42) / S
                c = mix(c, (255, 250, 238), 0.55 - r)
            elif id_ == "fire":
                c = vgrad(0xFFD25A, 0xB3200E, y)
                flame = math.sin(u * 18 + n * 6) * 0.5 + 0.5
                if v > 0.55 + 0.2 * flame * n:
                    c = mix(c, (255, 120, 20), 0.6)
                c = mix(c, (255, 240, 180), max(0, 0.35 - v) * n)
            elif id_ == "water":
                c = vgrad(0x8FD8FF, 0x0E4C92, y)
                wave = math.sin(u * 14 + math.sin(v * 9) * 1.4 + v * 22)
                if wave > 0.82:
                    c = mix(c, (225, 245, 255), 0.45)
                c = mix(c, (10, 40, 90), n * 0.25)
            elif id_ == "grass":
                c = vgrad(0xC9F29B, 0x2F7D32, y)
                blade = (x * 7 + int(n * 40)) % 23
                if v > 0.6 and blade < 3 and v > 1 - (0.35 + 0.15 * math.sin(x * 0.7)):
                    c = mix(c, (30, 90, 30), 0.55)
                c = mix(c, (255, 255, 210), max(0, 0.3 - v) * 0.8)
            elif id_ == "electric":
                c = vgrad(0xFFF27A, 0xF0A500, y)
                zig = abs(((u * 6 + (v * 12) % 2 * 0.25) % 1) - 0.5)
                if abs(zig - 0.25) < 0.025 + 0.01 * n:
                    c = (255, 255, 240)
                ray = math.atan2(y - S / 2, x - S / 2)
                if math.sin(ray * 12) > 0.6:
                    c = mix(c, (255, 200, 40), 0.35)
            elif id_ == "ice":
                c = vgrad(0xEFFBFF, 0x6EB9D8, y)
                for (px_, py_, r) in pts[:18]:
                    dx, dy = x - px_, y - py_
                    d = math.hypot(dx, dy)
                    if d < r * 1.6:
                        a = math.atan2(dy, dx)
                        if abs(math.sin(a * 3)) < 0.12 or d < 1.5:
                            c = mix(c, (255, 255, 255), 0.8)
                c = mix(c, (200, 235, 250), n * 0.3)
            elif id_ == "fighting":
                c = vgrad(0xF6B36B, 0x8E2B12, y)
                a = math.atan2(y - S * 0.45, x - S / 2)
                if math.sin(a * 16) > 0.3:
                    c = mix(c, (255, 220, 160), 0.35)
                r = math.hypot(x - S / 2, y - S * 0.45) / S
                c = mix(c, (255, 245, 220), max(0, 0.3 - r) * 2)
            elif id_ == "poison":
                c = vgrad(0xC58FE8, 0x3E1658, y)
                for (px_, py_, r) in pts:
                    d = math.hypot(x - px_, y - py_)
                    if r - 1.5 < d < r:
                        c = mix(c, (190, 240, 90), 0.7)
                    elif d < r:
                        c = mix(c, (150, 80, 190), 0.3)
            elif id_ == "ground":
                band = int((v * 9 + n * 1.3))
                pal = [0xE8C88A, 0xD4A96A, 0xBF8E50, 0xA4733C, 0x8B5E2F, 0x734B24, 0x5E3C1C, 0x4C2F15, 0x3D2610, 0x2F1D0C]
                c = hexc(pal[max(0, min(len(pal) - 1, band))])
                c = mix(c, (0, 0, 0), (n - 0.5) * 0.2)
            elif id_ == "flying":
                c = vgrad(0x5FB2F2, 0xDDF1FF, y)
                cloud = fbm(ns, x * 1.0, y * 1.6)
                if cloud > 0.58:
                    c = mix(c, (255, 255, 255), (cloud - 0.58) * 5)
            elif id_ == "psychic":
                c = vgrad(0xFFB3E6, 0x7A2A8C, y)
                r = math.hypot(x - S / 2, y - S / 2)
                a = math.atan2(y - S / 2, x - S / 2)
                if math.sin(r * 0.18 - a * 2) > 0.7:
                    c = mix(c, (255, 225, 250), 0.5)
            elif id_ == "bug":
                c = vgrad(0xD9E86B, 0x5D7A1E, y)
                hx = 20
                q = (x / hx - (y / (hx * 0.866)) / 2)
                rr = y / (hx * 0.866)
                fq, fr = q - math.floor(q), rr - math.floor(rr)
                edge = min(fq, 1 - fq, fr, 1 - fr, abs(fq + fr - 1))
                if edge < 0.06:
                    c = mix(c, (70, 95, 20), 0.6)
            elif id_ == "rock":
                c = vgrad(0xC8B48C, 0x6B5A3E, y)
                best, second = 1e9, 1e9
                for (px_, py_, _) in pts[:24]:
                    d = (x - px_) ** 2 + (y - py_) ** 2
                    if d < best:
                        best, second = d, best
                    elif d < second:
                        second = d
                if math.sqrt(second) - math.sqrt(best) < 2.2:
                    c = mix(c, (60, 48, 30), 0.6)
                c = mix(c, (0, 0, 0), (n - 0.5) * 0.25)
            elif id_ == "ghost":
                c = vgrad(0x4A3A7A, 0x120C24, y)
                wisp = fbm(ns, x, y * 0.6 + math.sin(x * 0.04) * 20)
                if wisp > 0.55:
                    c = mix(c, (150, 240, 200), (wisp - 0.55) * 2.2)
            elif id_ == "dragon":
                c = vgrad(0x7C6BE0, 0x1F1550, y)
                sy = y // 14
                sx = (x + (sy % 2) * 9) / 18
                fx = sx - math.floor(sx)
                fy = (y % 14) / 14
                if (fx - 0.5) ** 2 * 3 + (fy - 0.15) ** 2 > 0.33 and fy > 0.2:
                    c = mix(c, (240, 200, 90), 0.25)
            elif id_ == "dark":
                c = vgrad(0x3A2B4E, 0x07060C, y)
                d1 = math.hypot(x - S * 0.68, y - S * 0.28)
                d2 = math.hypot(x - S * 0.62, y - S * 0.24)
                if d1 < 30 and d2 > 28:
                    c = (230, 220, 255)
                c = mix(c, (0, 0, 0), n * 0.25)
            elif id_ == "steel":
                c = vgrad(0xD8DEE6, 0x6E7987, y)
                c = mix(c, (255, 255, 255), (math.sin(y * 0.9 + n * 8) * 0.5 + 0.5) * 0.12)
                for gx in (16, S - 16):
                    for gy in range(16, S, 56):
                        if math.hypot(x - gx, y - gy) < 4:
                            c = (120, 128, 140)
            elif id_ == "fairy":
                c = vgrad(0xFFE3F1, 0xE58BC2, y)
                for (px_, py_, r) in pts:
                    dx, dy = abs(x - px_), abs(y - py_)
                    if dx * dy < r * 0.9 and dx + dy < r * 1.3:
                        c = mix(c, (255, 255, 255), 0.85)
            elif id_ == "stadium":
                c = vgrad(0x1B2440, 0x0A0E1C, y)
                if v > 0.62:
                    stripe = int(x / 32 + v * 4) % 2
                    c = (52, 140, 64) if stripe else (44, 124, 56)
                    if abs(v - 0.8) < 0.006 or abs(u - 0.5) < 0.004:
                        c = (235, 245, 235)
                for lx in (40, 128, 216):
                    d = math.hypot(x - lx, y - 30)
                    if d < 10:
                        c = (255, 250, 220)
                    elif d < 60:
                        c = mix(c, (255, 250, 220), (60 - d) / 60 * 0.35)
            else:  # night_sky
                c = vgrad(0x0B1033, 0x2A1B4D, y)
                band = math.exp(-((u - v * 0.8 - 0.1) ** 2) * 40)
                c = mix(c, (120, 90, 180), band * n * 0.8)
            px[y * S + x] = (*vignette(c, x, y), 255)
    if id_ == "night_sky":
        for _ in range(260):
            sx, sy = rnd.randrange(S), rnd.randrange(S)
            b = rnd.randint(150, 255)
            px[sy * S + sx] = (b, b, min(255, b + 20), 255)
    return px


def main():
    for id_ in IDS:
        write_png(ASSETS / "textures" / "poster" / "bg" / (id_ + ".png"), S, S, paint(id_))
    write_png(ASSETS / "textures" / "poster" / "white.png", 16, 16, [(255, 255, 255, 255)] * 256)
    (ASSETS / "blockstates").mkdir(parents=True, exist_ok=True)
    (ASSETS / "blockstates" / "poster_part.json").write_text(json.dumps(
        {"variants": {"": {"model": "tcgshop:block/poster_part"}}}, indent=1) + "\n", encoding="utf-8")
    (ASSETS / "models" / "block" / "poster_part.json").write_text(json.dumps(
        {"textures": {"particle": "minecraft:block/white_wool"}}, indent=1) + "\n", encoding="utf-8")
    adv = {
        "display": {
            "icon": {"id": "tcgshop:poster"},
            "title": {"translate": "advancement.tcgshop.poster_first.title"},
            "description": {"translate": "advancement.tcgshop.poster_first.desc"},
            "frame": "task", "show_toast": True, "announce_to_chat": True, "hidden": False,
        },
        "criteria": {"done": {"trigger": "minecraft:impossible"}},
        "parent": "tcgshop:root",
    }
    (DATA / "advancement" / "poster_first.json").write_text(json.dumps(adv, indent=1) + "\n", encoding="utf-8")
    print("poster assets: %d backgrounds, white, poster_part blockstate/model, advancement poster_first" % len(IDS))


if __name__ == "__main__":
    main()
