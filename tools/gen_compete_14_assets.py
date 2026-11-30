#!/usr/bin/env python3
"""
1.3 (C5) competition assets (FEATURES_1_3.md items 20 and 58), all original and generated here:

  * World Championship Trophy (lategame/compete/CompeteItems.WORLD_TROPHY): a 3D item. A black marble plinth with a
    gold band and an engraved front plaque ("WC" with laurel ticks), a fluted gold stem with a collar, a wide two-handled
    cup with a ruby set in its front, and on top a little globe (ocean blue with green-gold continents, a gold meridian
    ring) crowned by a four-pointed star. Faces of the globe, the ruby and the star are "shade": false (they glow a bit
    brighter). Writes textures/item/compete/world_trophy.png (32x32 atlas: gold / marble / plaque / globe / gem /
    meridian regions) and models/item/world_champion_trophy.json.
  * Official League Medal (CompeteItems.LEAGUE_MEDAL): a flat 32x32 item sprite. A V-shaped ribbon in violet with gold
    edge stripes and a centre line, a round gold medal with a bevelled rim, an embossed five-pointed star with a drop
    shadow, a sand-blasted field, soft specular highlights and a dark outline. Writes textures/item/compete/league_medal.png and
    models/item/league_medal.json (item/generated).

Usage:  python -I -X utf8 tools/gen_compete_14_assets.py      (standard library only; idempotent)
"""
import json
import math
import struct
import zlib
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
A = PROJECT / "common" / "src" / "main" / "resources" / "assets" / "tcgshop"
NS = "tcgshop"


# ====================================================================================== PNG / colour

def clamp(v):
    return max(0, min(255, int(round(v))))


def write_png(path, px):
    h = len(px)
    w = len(px[0])
    raw = bytearray()
    for row in px:
        raw.append(0)
        for (r, g, b, a) in row:
            raw += bytes((clamp(r), clamp(g), clamp(b), clamp(a)))

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    out = b"\x89PNG\r\n\x1a\n"
    out += chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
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

    def alpha(self, x, y):
        return self.px[y][x][3] if 0 <= x < self.w and 0 <= y < self.h else 0


def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + "\n", encoding="utf-8")


def box(frm, to, faces, shade_=True):
    e = {"from": frm, "to": to, "faces": {}}
    for k, (tex, uv) in faces.items():
        e["faces"][k] = {"texture": tex, "uv": uv}
    if not shade_:
        e["shade"] = False
    return e


GOLD = (246, 196, 64)
GOLD_D = (150, 98, 22)
GOLD_L = (255, 238, 160)


# ====================================================================================== world trophy

def world_trophy():
    img = Img(32, 32, (0, 0, 0, 255))
    # gold region (0,0)-(16,16): polished metal, vertical highlight band and flutes every 4 px
    for y in range(16):
        for x in range(16):
            t = abs(x - 5) / 9
            c = mix(GOLD_L, GOLD, t * 1.2)
            c = mix(c, GOLD_D, max(0, (x - 9) / 8) + y / 60)
            if x % 4 == 3:
                c = shade(c, 0.82)  # flutes
            if x in (4, 5):
                c = mix(c, (255, 255, 255), 0.45)
            img.set(x, y, c)
    # marble region (16,0)-(32,16): black marble with white veins and a gold band at top and bottom
    for y in range(16):
        for x in range(16):
            v = math.sin(x * 0.9 + y * 0.55) + math.sin(x * 0.35 - y * 1.1) * 0.7
            c = (26, 24, 30) if abs(v) > 0.18 else (150, 150, 160)
            c = mix(c, (60, 56, 70), ((x * 5 + y * 3) % 7) / 20)
            if y in (0, 1, 14, 15):
                c = GOLD if y in (1, 14) else GOLD_D
            img.set(16 + x, y, c)
    # plaque (0,16)-(16,32): brushed gold plate, bevel, "WC" engraving and laurel ticks
    for y in range(16):
        for x in range(16):
            c = mix(GOLD_L, GOLD, y / 16)
            if (x + y) % 3 == 0:
                c = shade(c, 0.96)
            img.set(x, 16 + y, c)
    for x in range(16):
        img.set(x, 16, GOLD_L)
        img.set(x, 31, GOLD_D)
    for y in range(16):
        img.set(0, 16 + y, GOLD_L)
        img.set(15, 16 + y, GOLD_D)
    glyph = {"W": ["#...#", "#...#", "#.#.#", "#.#.#", ".#.#."], "C": [".###", "#...", "#...", "#...", ".###"]}
    ox = 3
    for ch in "WC":
        g = glyph[ch]
        for gy, row in enumerate(g):
            for gx, v in enumerate(row):
                if v == "#":
                    img.set(ox + gx, 16 + 5 + gy, shade(GOLD_D, 0.55))
                    img.set(ox + gx + 1, 16 + 6 + gy, mix(GOLD, (255, 255, 255), 0.4))
        ox += len(g[0]) + 1
    for i in range(4):  # laurel ticks under the letters
        img.set(3 + i, 28 - i // 2, (70, 120, 40))
        img.set(12 - i, 28 - i // 2, (70, 120, 40))
    # globe (16,16)-(24,24): ocean with continents, lit from the upper left
    land = ["..##....", ".####...", "..###.##", "...#.###", "......##", "##....#.", "###.....", ".#......"]
    for y in range(8):
        for x in range(8):
            ocean = mix((40, 110, 210), (12, 40, 110), (x + y) / 14)
            c = mix((90, 170, 70), (210, 190, 80), y / 10) if land[y][x] == "#" else ocean
            if x + y <= 2:
                c = mix(c, (255, 255, 255), 0.35)
            img.set(16 + x, 16 + y, c)
    # gem (24,16)-(32,24): faceted ruby
    for y in range(8):
        for x in range(8):
            d = abs(x - 3.5) + abs(y - 3.5)
            c = shade((220, 30, 60), 1.2 - d / 8)
            if (x + y) % 4 == 0:
                c = mix(c, (255, 200, 210), 0.35)
            img.set(24 + x, 16 + y, c)
    # meridian / star (16,24)-(32,32): bright gold with a sparkle
    for y in range(8):
        for x in range(16):
            c = mix(GOLD_L, (255, 255, 230), 0.4 if (x + y) % 5 == 0 else 0)
            img.set(16 + x, 24 + y, c)
    write_png(A / "textures" / "item" / "compete" / "world_trophy.png", img.px)

    tex = {"t": f"{NS}:item/compete/world_trophy", "particle": f"{NS}:item/compete/world_trophy"}
    M, B, P, G, R, S = [0, 0, 8, 8], [8, 0, 16, 8], [0, 8, 8, 16], [8, 8, 12, 12], [12, 8, 16, 12], [8, 12, 16, 16]

    def b(frm, to, uv, front=None, shade_=True):
        f = {d: ("#t", uv) for d in ("north", "east", "south", "west", "up", "down")}
        if front:
            f["north"] = ("#t", front)
        return box(frm, to, f, shade_)

    els = [
        b([2.5, 0, 2.5], [13.5, 2, 13.5], B),                 # marble plinth
        b([3.5, 2, 3.5], [12.5, 4.5, 12.5], B, front=P),      # engraved step with the plaque
        b([4.5, 4.5, 4.5], [11.5, 5.2, 11.5], M),             # gold band
        b([7, 5.2, 7], [9, 8.5, 9], M),                       # fluted stem
        b([6.2, 8.5, 6.2], [9.8, 9.3, 9.8], M),               # collar
        b([4.2, 9.3, 4.2], [11.8, 10.3, 11.8], M),            # cup foot
        b([3.8, 10.3, 3.8], [12.2, 14, 12.2], M),             # cup body
        b([4.3, 14, 4.3], [11.7, 14.4, 11.7], M),             # rim
        b([1.8, 10.8, 7.2], [3.8, 13.2, 8.8], M),             # handles
        b([12.2, 10.8, 7.2], [14.2, 13.2, 8.8], M),
        b([1.8, 13.2, 7.2], [2.6, 14, 8.8], M),
        b([13.4, 13.2, 7.2], [14.2, 14, 8.8], M),
        b([7.1, 11.2, 3.3], [8.9, 13, 3.8], R, shade_=False),  # ruby on the cup
        b([6.5, 14.4, 6.5], [9.5, 17.4, 9.5], G, shade_=False),  # globe
        b([6.1, 15.3, 7.6], [9.9, 16.5, 8.4], S),             # meridian ring (east-west)
        b([7.6, 15.3, 6.1], [8.4, 16.5, 9.9], S),             # meridian ring (north-south)
        b([7.5, 17.4, 7.5], [8.5, 19.2, 8.5], S, shade_=False),  # star: vertical spike
        b([6.6, 18, 7.6], [9.4, 18.6, 8.4], S, shade_=False),  # star: horizontal spikes
        b([7.6, 18, 6.6], [8.4, 18.6, 9.4], S, shade_=False),
    ]
    write_json(A / "models" / "item" / "world_champion_trophy.json", {
        "parent": "block/block", "textures": tex, "elements": els,
        "display": {
            "gui": {"rotation": [25, 210, 0], "translation": [0, -1.5, 0], "scale": [0.8, 0.8, 0.8]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.45, 0.45, 0.45]},
            "fixed": {"rotation": [0, 180, 0], "translation": [0, -1, 0], "scale": [0.8, 0.8, 0.8]},
            "head": {"rotation": [0, 180, 0], "translation": [0, 13, 0], "scale": [1, 1, 1]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.5, 0.5, 0.5]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
            "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]}}})


# ====================================================================================== league medal

def league_medal():
    img = Img(32, 32)
    violet, violet_d = (120, 70, 210), (70, 34, 140)
    # ribbon: two straps from the top corners meeting behind the medal
    for y in range(0, 17):
        for side in (-1, 1):
            cx = 16 + side * (12 - y * 0.55)
            for dx in range(-4, 5):
                x = int(round(cx + dx))
                edge = abs(dx) >= 3
                c = GOLD if edge else violet if dx * side < 0 else violet_d
                if dx == 0:
                    c = mix(c, (255, 255, 255), 0.25)
                img.set(x, y, c)
    # medal disc centred at (16, 21), radius 9.5
    cx, cy, r = 15.5, 21.0, 9.5
    for y in range(32):
        for x in range(32):
            d = math.hypot(x - cx, y - cy)
            if d > r:
                continue
            light = 1.0 - ((x - cx) + (y - cy)) / (2.2 * r)  # lit from the upper left
            if d > r - 1.6:  # bevelled rim
                c = mix(GOLD_D, GOLD_L, light * 0.8)
            elif d > r - 2.6:
                c = shade(GOLD_D, 0.9)
            else:  # recessed field, a shade deeper than the rim so the star stands out
                c = mix(mix(GOLD, GOLD_D, 0.3), GOLD, max(0, light - 0.4))
                if (x * 3 + y * 5) % 7 == 0:
                    c = shade(c, 0.95)  # fine sand-blast texture
            img.set(x, y, c)
    # embossed five-pointed star
    pts = []
    for i in range(10):
        ang = -math.pi / 2 + i * math.pi / 5
        rad = 5.2 if i % 2 == 0 else 2.2
        pts.append((cx + rad * math.cos(ang), cy + rad * math.sin(ang)))

    def inside(px_, py_):
        c_ = False
        j = len(pts) - 1
        for i_ in range(len(pts)):
            xi, yi = pts[i_]
            xj, yj = pts[j]
            if (yi > py_) != (yj > py_) and px_ < (xj - xi) * (py_ - yi) / (yj - yi + 1e-9) + xi:
                c_ = not c_
            j = i_
        return c_

    star = [[inside(x + 0.5, y + 0.5) for x in range(32)] for y in range(32)]
    for y in range(32):  # drop shadow first (down-right), then the raised star with a lit upper-left edge
        for x in range(32):
            if star[y][x] and x + 1 < 32 and y + 1 < 32 and not star[y + 1][x + 1]:
                img.set(x + 1, y + 1, shade(GOLD_D, 0.75))
    for y in range(32):
        for x in range(32):
            if not star[y][x]:
                continue
            lit = x == 0 or y == 0 or not star[y - 1][x] or not star[y][x - 1]
            img.set(x, y, (255, 250, 214) if lit else (255, 224, 112))
    # specular glint on the rim
    img.set(11, 16, (255, 255, 255))
    img.set(12, 15, (255, 250, 220))
    # dark outline around everything opaque
    out = [row[:] for row in img.px]
    for y in range(32):
        for x in range(32):
            if img.alpha(x, y) == 0 and any(img.alpha(x + dx, y + dy) > 0 for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                out[y][x] = (40, 22, 10, 255)
    img.px = out
    write_png(A / "textures" / "item" / "compete" / "league_medal.png", img.px)
    write_json(A / "models" / "item" / "league_medal.json",
               {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/compete/league_medal"}})


def main():
    world_trophy()
    league_medal()
    print("ok: world championship trophy, league medal")


if __name__ == "__main__":
    main()
