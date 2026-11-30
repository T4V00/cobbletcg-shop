#!/usr/bin/env python3
"""
1.3 (C3b) card-chase assets (FEATURES_1_3.md items 10, 44, 52, 63, 72), all original and generated here:

  * Sealed cases (lategame/cases/SealedCaseItem): sealed_case_6 / sealed_case_12. A shrink-wrapped master case seen
    from the front at an angle: dark cardboard with gold corner guards, a strapping band, a factory label with the box
    count ("6" / "12") and the stacked box ends visible through a window; the 12-box case is taller with two box rows.
    Writes textures/item/sealed_case_6.png, sealed_case_12.png (32x32) and their item models.
  * Premium pack (lategame/misprint/PremiumPackItem): a black-and-gold foil booster with crimped ends, a holo sheen
    band, a crown crest and a red "ERROR?" seal stamp. textures/item/premium_pack.png (32x32) + item model.
  * Ultimate Collector's Crown (lategame/ultimate/UltimateCrownItem): a five-point gold crown with gems on a velvet band
    and a tiny slab with "10" in front. textures/item/ultimate_crown.png (32x32) + item model.
  * Wall of Fame (lategame/walloffame/WallOfFameBlock): a walnut wall panel with a gold moulding, three deep-red velvet
    niches split by gold pilasters, a gold star above each niche and an engraved brass plaque ("FAME 10"). The stars
    and the plaque letters are "shade": false (full-bright via ClientPlatform.emissiveFaces). Front faces north; the
    blockstate rotates it by y. textures/block/wall_of_fame.png (64x64 atlas), models/block/wall_of_fame.json,
    blockstates/wall_of_fame.json, models/item/wall_of_fame.json, loot table (drops itself).
  * Bounty Board (lategame/bounty/BountyBoardBlock): a cork board in a dark oak frame with a carved "BOUNTIES" header and
    four pinned notices (a red "wanted" or blue "reward" header stripe, a card silhouette with a "?" and a "$" reward line), each pinned with a coloured pin.
    textures/block/bounty_board.png (64x64 atlas), model, blockstate, item model, loot table.
  * Adds both blocks to minecraft:mineable/axe (merged, line endings kept).

Usage:  python -I -X utf8 tools/gen_cards_14_assets.py      (standard library only; idempotent, fixed seeds)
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


def hsv(h, s, v):
    i = int(h * 6) % 6
    f = h * 6 - int(h * 6)
    p, q, t = v * (1 - s), v * (1 - f * s), v * (1 - (1 - f) * s)
    r, g, b = [(v, t, p), (q, v, p), (p, v, t), (p, q, v), (t, p, v), (v, p, q)][i]
    return (r * 255, g * 255, b * 255)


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
    "A": [".#.", "#.#", "###", "#.#", "#.#"], "B": ["##.", "#.#", "##.", "#.#", "##."], "D": ["##.", "#.#", "#.#", "#.#", "##."],
    "E": ["###", "#..", "##.", "#..", "###"], "F": ["###", "#..", "##.", "#..", "#.."], "H": ["#.#", "#.#", "###", "#.#", "#.#"],
    "I": ["###", ".#.", ".#.", ".#.", "###"], "L": ["#..", "#..", "#..", "#..", "###"], "M": ["#.#", "###", "###", "#.#", "#.#"],
    "N": ["##.", "#.#", "#.#", "#.#", "#.#"], "O": ["###", "#.#", "#.#", "#.#", "###"], "R": ["##.", "#.#", "##.", "#.#", "#.#"],
    "S": [".##", "#..", ".#.", "..#", "##."], "T": ["###", ".#.", ".#.", ".#.", ".#."], "U": ["#.#", "#.#", "#.#", "#.#", "###"],
    "W": ["#.#", "#.#", "###", "###", "#.#"], "Y": ["#.#", "#.#", ".#.", ".#.", ".#."], "?": ["##.", "..#", ".#.", "...", ".#."],
    "0": ["###", "#.#", "#.#", "#.#", "###"], "1": [".#", "##", ".#", ".#", ".#"], "2": ["##.", "..#", ".#.", "#..", "###"],
    "6": [".##", "#..", "###", "#.#", "###"], "$": [".##", "##.", ".#.", ".##", "##."],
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


def item_model(name, tex):
    write_json(A / "models" / "item" / f"{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/{tex}"}})


# ====================================================================================== sealed cases

def sealed_case(boxes):
    rnd = random.Random(1006 + boxes)
    img = Img(32, 32)
    tall = boxes == 12
    x0, x1 = 3, 28
    y0, y1 = (3, 29) if tall else (8, 28)
    side = 4  # visible right side (perspective)
    card = (96, 70, 44)
    card_d = (66, 46, 28)
    # body front
    for y in range(y0, y1):
        for x in range(x0, x1):
            n = rnd.random() * 10 - 5
            c = shade(card, 1.0 + (x - x0) * -0.006 + n / 160)
            img.set(x, y, c)
    # right side and top in perspective
    for y in range(y0 - 2, y1):
        for k in range(side):
            yy = y - k // 2
            img.set(x1 + k, yy + 1, shade(card_d, 0.95 - k * 0.04 + rnd.random() * 0.04))
    for k in range(2):
        for x in range(x0 + k, x1 + side - 1):
            img.set(x + 1, y0 - 1 - k, shade(card, 1.12 - k * 0.05))
    # window with box ends
    wy0, wy1 = y0 + 3, y1 - 8
    rows = 2 if tall else 1
    cols = 3
    img.rect(x0 + 2, wy0, x1 - 2, wy1, (26, 22, 20))
    bw = (x1 - x0 - 4) // cols
    bh = (wy1 - wy0) // rows
    pal = [(214, 52, 60), (56, 112, 212), (236, 186, 40), (90, 180, 90), (170, 84, 220), (40, 190, 200)]
    for r in range(rows):
        for cidx in range(cols):
            bx0 = x0 + 2 + cidx * bw + 1
            by0 = wy0 + r * bh + 1
            col = pal[(r * cols + cidx + boxes) % len(pal)]
            img.rect(bx0, by0, bx0 + bw - 1, by0 + bh - 1, shade(col, 0.85))
            img.rect(bx0, by0, bx0 + bw - 1, by0 + 1, shade(col, 1.25))
            img.set(bx0 + bw // 2 - 1, by0 + bh // 2, (255, 255, 255))
            img.set(bx0 + bw // 2, by0 + bh // 2, (255, 240, 190))
    # shrink-wrap sheen: a diagonal glare across the window
    for t in range(wy1 - wy0):
        img.blend(x0 + 4 + t // 2, wy0 + t, (255, 255, 255), 0.35)
    # strapping band
    by = y1 - 6
    img.rect(x0, by, x1 + side, by + 2, (40, 40, 46))
    for x in range(x0, x1 + side):
        img.set(x, by, (90, 92, 104))
    # factory label with the box count
    lx0, lx1 = x0 + 4, x1 - 4
    label = str(boxes)
    img.rect(lx0, y1 - 4, lx1, y1 - 1, (236, 228, 206))
    for x in range(lx0 + 1, lx1 - 1, 2):
        img.set(x, y1 - 2, (120, 110, 96))
    # count badge on the top-left corner
    bx0, by0 = x0 + 1, y0 + 1
    img.rect(bx0, by0 - 1, bx0 + text_w(label) + 3, by0 + 6, (232, 186, 52))
    img.frame(bx0, by0 - 1, bx0 + text_w(label) + 3, by0 + 6, (255, 228, 120), (150, 104, 20))
    text(img, label, bx0 + 2, by0, (60, 30, 6))
    # gold corner guards
    gold, gold_d = (246, 200, 70), (160, 112, 24)
    for (cx, cy, sx, sy) in ((x0, y0, 1, 1), (x1 - 1, y0, -1, 1), (x0, y1 - 1, 1, -1), (x1 - 1, y1 - 1, -1, -1)):
        for i in range(4):
            img.set(cx + sx * i, cy, gold if i < 3 else gold_d)
            img.set(cx, cy + sy * i, gold if i < 3 else gold_d)
        img.set(cx + sx, cy + sy, gold_d)
    img.outline((20, 14, 8))
    write_png(A / "textures" / "item" / f"sealed_case_{boxes}.png", img)
    item_model(f"sealed_case_{boxes}", f"sealed_case_{boxes}")


# ====================================================================================== premium pack

def premium_pack():
    img = Img(32, 32)
    x0, x1, y0, y1 = 8, 24, 2, 30
    gold, gold_d, black = (244, 198, 66), (150, 104, 24), (22, 20, 28)
    for y in range(y0, y1):
        for x in range(x0, x1):
            t = (x - x0) / (x1 - x0)
            c = mix((36, 32, 46), (12, 10, 16), abs(t - 0.4))
            img.set(x, y, c)
    # crimped ends (zig-zag)
    for x in range(x0, x1):
        for y in (y0, y0 + 1, y1 - 2, y1 - 1):
            img.set(x, y, gold if (x + y) % 2 == 0 else gold_d)
    for x in range(x0, x1, 2):
        img.set(x, y0 - 1, gold_d)
        img.set(x + 1, y1, gold_d)
    # holo band
    for y in range(y0 + 4, y0 + 9):
        for x in range(x0 + 1, x1 - 1):
            img.blend(x, y, hsv(((x * 0.07 + y * 0.05) % 1.0), 0.6, 1.0), 0.55)
    # crown crest
    cx = (x0 + x1) // 2
    cy = 15
    for i, (dx, h) in enumerate(((-4, 3), (-2, 4), (0, 5), (2, 4), (4, 3))):
        for k in range(h):
            img.set(cx + dx - 1 if dx < 0 else cx + dx, cy - k, gold if k < h - 1 else (255, 240, 170))
    img.rect(cx - 5, cy + 1, cx + 6, cy + 3, gold)
    img.rect(cx - 5, cy + 3, cx + 6, cy + 4, gold_d)
    img.set(cx, cy - 2, (230, 40, 60))
    img.set(cx - 3, cy - 1, (60, 120, 240))
    img.set(cx + 3, cy - 1, (60, 200, 120))
    # gold side rails
    for y in range(y0 + 2, y1 - 2):
        img.set(x0, y, gold_d)
        img.set(x1 - 1, y, shade(gold_d, 0.8))
        img.set(x0 + 1, y, shade(gold, 0.6))
    # red "ERROR?" seal (round stamp)
    sx, sy, r = x0 + 11, 24, 4.2
    for y in range(int(sy - r) - 1, int(sy + r) + 2):
        for x in range(int(sx - r) - 1, int(sx + r) + 2):
            d = math.hypot(x - sx, y - sy)
            if d <= r:
                img.set(x, y, (196, 30, 40) if d < r - 1 else (120, 14, 20))
    img.set(int(sx), int(sy) - 2, (255, 255, 255))
    img.set(int(sx), int(sy) - 1, (255, 255, 255))
    img.set(int(sx), int(sy), (255, 255, 255))
    img.set(int(sx), int(sy) + 2, (255, 255, 255))
    # "PREMIUM" hint line in gold dots
    for x in range(x0 + 3, x1 - 3):
        if x % 2 == 0:
            img.set(x, 20, gold)
    img.outline((8, 6, 10))
    write_png(A / "textures" / "item" / "premium_pack.png", img)
    item_model("premium_pack", "premium_pack")


# ====================================================================================== ultimate crown

def ultimate_crown():
    img = Img(32, 32)
    gold, gold_l, gold_d = (246, 198, 60), (255, 236, 150), (156, 104, 20)
    base_y0, base_y1 = 18, 23
    # points
    pts = [(5, 6), (10, 3), (16, 1), (22, 3), (27, 6)]
    for (px, py) in pts:
        for y in range(py, base_y0 + 1):
            half = max(1, int((y - py) * 0.55) + 1)
            for x in range(px - half, px + half + 1):
                t = (x - (px - half)) / max(1, 2 * half)
                img.set(x, y, mix(gold_l, gold_d, t))
        # orb on top
        img.set(px, py - 1, gold_l)
        img.set(px - 1, py, gold_l)
        img.set(px + 1, py, gold)
    # fill between points
    for y in range(11, base_y0 + 1):
        for x in range(5, 28):
            if img.get(x, y)[3] == 0:
                img.set(x, y, mix(gold, gold_d, (y - 11) / 8))
    # velvet band and rim
    img.rect(4, base_y0, 29, base_y1, (150, 20, 40))
    for x in range(4, 29):
        img.set(x, base_y0, gold_l)
        img.set(x, base_y1 - 1, gold_d)
        if x % 3 == 0:
            img.set(x, base_y0 + 2, (255, 230, 120))
    # gems
    for (gx, c) in ((9, (40, 110, 240)), (16, (230, 40, 70)), (23, (40, 200, 120))):
        img.rect(gx - 1, 13, gx + 2, 16, c)
        img.set(gx - 1, 13, mix(c, (255, 255, 255), 0.6))
        img.set(gx + 1, 15, shade(c, 0.6))
    # tiny slab with "10" in front
    sx0, sy0 = 12, 22
    img.rect(sx0, sy0, sx0 + 9, sy0 + 9, (210, 222, 236))
    img.rect(sx0 + 1, sy0 + 1, sx0 + 8, sy0 + 3, (250, 250, 246))
    img.rect(sx0 + 1, sy0 + 3, sx0 + 8, sy0 + 8, (60, 90, 170))
    text(img, "10", sx0 + 1, sy0 + 3, (255, 214, 60))
    img.frame(sx0, sy0, sx0 + 9, sy0 + 9, (240, 246, 252), (140, 150, 170))
    img.outline((40, 24, 6))
    write_png(A / "textures" / "item" / "ultimate_crown.png", img)
    item_model("ultimate_crown", "ultimate_crown")


# ====================================================================================== Wall of Fame (block)

def wood(img, x0, y0, x1, y1, base, rnd, grain=0.08):
    for y in range(y0, y1):
        for x in range(x0, x1):
            g = math.sin((x + rnd.random() * 0.6) * 0.9 + math.sin(y * 0.35) * 1.6) * grain
            img.set(x, y, shade(base, 1 + g + (rnd.random() - 0.5) * 0.05))


def wall_of_fame():
    rnd = random.Random(4410)
    img = Img(64, 64)
    walnut = (92, 58, 36)
    gold, gold_l, gold_d = (232, 182, 56), (255, 230, 140), (150, 100, 22)
    # region board 0..32 x 0..28: walnut backboard
    wood(img, 0, 0, 32, 28, walnut, rnd)
    for x in range(32):
        img.set(x, 0, shade(walnut, 1.25))
        img.set(x, 27, shade(walnut, 0.7))
    # region gold moulding 32..64 x 0..8 (repeating ornament)
    for y in range(0, 8):
        for x in range(32, 64):
            t = y / 7
            c = mix(gold_l, gold_d, t)
            if (x - 32) % 6 in (0, 5) and 2 <= y <= 5:
                c = shade(c, 0.75)
            if y == 3 and (x - 32) % 6 == 3:
                c = (255, 248, 200)
            img.set(x, y, c)
    # region velvet 32..48 x 8..32 (crushed velvet, deep red)
    for y in range(8, 32):
        for x in range(32, 48):
            n = math.sin(x * 1.3 + y * 0.7) * 0.06 + math.sin(x * 0.4 - y * 1.1) * 0.05 + (rnd.random() - 0.5) * 0.08
            img.set(x, y, shade((128, 18, 34), 1 + n))
    # inner shadow line at the top of the velvet
    for x in range(32, 48):
        img.set(x, 8, (60, 8, 16))
        img.set(x, 9, (90, 12, 24))
    # region pilaster 48..56 x 8..32 (fluted gold column)
    for y in range(8, 32):
        for x in range(48, 56):
            k = x - 48
            c = gold_d if k in (0, 7) else gold_l if k in (2, 5) else gold
            if k in (3, 4):
                c = shade(gold, 0.82)
            img.set(x, y, c)
    # region star 56..64 x 8..16 (full-bright)
    img.rect(56, 8, 64, 16, (120, 80, 14))
    star = ["...#....", "...#....", "#######.", ".#####..", "..###...", ".##.##..", "##...##.", "........"]
    for y, row in enumerate(star):
        for x, v in enumerate(row):
            if v == "#":
                img.set(56 + x, 8 + y, (255, 236, 120) if y < 4 else (250, 206, 70))
    # region plaque 0..32 x 32..40: brass plaque with "HALL OF 10" (full-bright letters on brass)
    for y in range(32, 40):
        for x in range(0, 32):
            img.set(x, y, mix((214, 170, 70), (150, 108, 32), (y - 32) / 7))
    img.frame(0, 32, 32, 40, (255, 226, 140), (110, 76, 18))
    label = "FAME 10"
    text(img, label, (32 - text_w(label)) // 2, 33 + 1, (60, 34, 8))
    # region gold flat 0..16 x 40..56
    for y in range(40, 56):
        for x in range(0, 16):
            img.set(x, y, mix(gold_l, gold_d, ((x + y) % 16) / 16 * 0.6 + 0.2))
    # region walnut side 16..32 x 40..56 (end grain)
    wood(img, 16, 40, 32, 56, shade(walnut, 0.85), rnd, 0.05)
    # region dark back 32..48 x 32..48
    img.rect(32, 32, 48, 48, (40, 26, 16))
    write_png(A / "textures" / "block" / "wall_of_fame.png", img)

    UV = {  # in 16ths of the 64px atlas (u, v pairs)
        "board": [0, 0, 8, 7], "moulding": [8, 0, 16, 2], "velvet": [8, 2, 12, 8], "pilaster": [12, 2, 14, 8], "star": [14, 2, 16, 4],
        "plaque": [0, 8, 8, 10], "gold": [0, 10, 4, 14], "side": [4, 10, 8, 14], "back": [8, 8, 12, 12],
    }

    def box(frm, to, faces, shade_=True):
        e = {"from": frm, "to": to, "faces": {k: {"texture": "#t", "uv": UV[v]} for k, v in faces.items()}}
        if not shade_:
            e["shade"] = False
        return e

    els = [
        # backboard (against the wall at z 15..16)
        box([0, 1, 14.5], [16, 15, 16], {"north": "board", "south": "back", "east": "side", "west": "side", "up": "side", "down": "side"}),
        # moulding: top and bottom rails, side stiles
        box([0, 14, 13.4], [16, 15.4, 14.5], {"north": "moulding", "up": "gold", "down": "gold", "east": "gold", "west": "gold"}),
        box([0, 0.6, 13.4], [16, 2, 14.5], {"north": "moulding", "up": "gold", "down": "gold", "east": "gold", "west": "gold"}),
        box([0, 2, 13.4], [0.9, 14, 14.5], {"north": "pilaster", "east": "gold", "west": "gold"}),
        box([15.1, 2, 13.4], [16, 14, 14.5], {"north": "pilaster", "east": "gold", "west": "gold"}),
        # pilasters between the niches
        box([5.1, 2, 13.6], [5.9, 14, 14.5], {"north": "pilaster", "east": "gold", "west": "gold"}),
        box([10.1, 2, 13.6], [10.9, 14, 14.5], {"north": "pilaster", "east": "gold", "west": "gold"}),
    ]
    # velvet niches (recessed a little)
    for (a, b) in ((0.9, 5.1), (5.9, 10.1), (10.9, 15.1)):
        els.append(box([a, 2, 14.2], [b, 12.4, 14.5], {"north": "velvet"}))
        # niche top lintel with the star above
        els.append(box([a, 12.4, 13.8], [b, 14, 14.5], {"north": "gold", "down": "gold"}))
        cx = (a + b) / 2
        els.append(box([cx - 0.8, 12.5, 13.7], [cx + 0.8, 13.9, 13.8], {"north": "star"}, shade_=False))
    # plaque on the bottom rail
    els.append(box([4.5, 0.8, 13.2], [11.5, 2.2, 13.4], {"north": "plaque", "up": "gold", "east": "gold", "west": "gold"}, shade_=False))
    model = {"parent": "block/block", "ambientocclusion": False, "textures": {"t": f"{NS}:block/wall_of_fame", "particle": f"{NS}:block/wall_of_fame"},
             "elements": els,
             "display": {"gui": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.7, 0.7, 0.7]},
                         "fixed": {"rotation": [0, 180, 0], "scale": [0.6, 0.6, 0.6]},
                         "ground": {"scale": [0.3, 0.3, 0.3]},
                         "thirdperson_righthand": {"rotation": [75, 225, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
                         "firstperson_righthand": {"rotation": [0, 225, 0], "scale": [0.4, 0.4, 0.4]},
                         "firstperson_lefthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]}}}
    write_json(A / "models" / "block" / "wall_of_fame.json", model)
    facing_blockstate("wall_of_fame")
    write_json(A / "models" / "item" / "wall_of_fame.json", {"parent": f"{NS}:block/wall_of_fame"})
    self_drop("wall_of_fame")


# ====================================================================================== Bounty Board (block)

def bounty_board():
    rnd = random.Random(6363)
    img = Img(64, 64)
    oak = (70, 46, 26)
    # region cork 0..32 x 0..32
    for y in range(32):
        for x in range(32):
            n = rnd.random()
            c = (176, 128, 80) if n > 0.18 else (140, 96, 56) if n > 0.06 else (206, 160, 110)
            img.set(x, y, shade(c, 0.95 + rnd.random() * 0.1))
    # region frame 32..64 x 0..8 (dark oak with grain)
    wood(img, 32, 0, 64, 8, oak, rnd, 0.12)
    for x in range(32, 64):
        img.set(x, 0, shade(oak, 1.3))
        img.set(x, 7, shade(oak, 0.6))
    # region header 32..64 x 8..16: carved sign "BOUNTIES"
    wood(img, 32, 8, 64, 16, shade(oak, 1.15), rnd, 0.06)
    lab = "BOUNTIES"
    text(img, lab, 32 + (32 - text_w(lab)) // 2, 9 + 1, (236, 200, 120), (30, 18, 8))
    # notices 0..16 x 32..48 and 16..32 x 32..48 (two designs), 32..48 x 32..48 (third)
    for n, (ox, tint) in enumerate(((0, (236, 228, 204)), (16, (226, 214, 180)), (32, (240, 236, 222)))):
        for y in range(32, 48):
            for x in range(ox, ox + 16):
                img.set(x, y, shade(tint, 0.94 + rnd.random() * 0.08))
        img.frame(ox, 32, ox + 16, 48, shade(tint, 1.05), shade(tint, 0.75))
        # header stripe (red "wanted" / blue "reward") with a line of lettering dots
        stripe = (176, 34, 30) if n != 1 else (40, 76, 150)
        img.rect(ox + 1, 33, ox + 15, 37, stripe)
        for x in range(ox + 3, ox + 13):
            if x % 2 == 1:
                img.set(x, 35, (250, 236, 220))
        img.set(ox + 2, 34, shade(stripe, 1.4))
        # card silhouette with a "?" (the card wanted)
        img.rect(ox + 4, 38, ox + 10, 46, (60, 60, 80))
        img.rect(ox + 5, 39, ox + 9, 43, hsv((0.1 + n * 0.3) % 1.0, 0.6, 0.9))
        text(img, "?", ox + 5, 39, (255, 255, 255))
        img.rect(ox + 5, 44, ox + 9, 45, (200, 200, 210))
        # reward line: "$" and a number scribble
        text(img, "$", ox + 11, 39, (40, 120, 50))
        for x in range(ox + 11, ox + 15):
            img.set(x, 45, (90, 80, 70))
        img.set(ox + 12, 46, (150, 40, 40))
        img.set(ox + 13, 46, (150, 40, 40))
    # pins 48..52 x 32..36 (red, blue, yellow, green 2x2 heads)
    for i, c in enumerate(((220, 40, 40), (50, 110, 230), (240, 200, 40), (60, 180, 80))):
        x = 48 + i * 4
        img.rect(x, 32, x + 3, 35, c)
        img.set(x, 32, mix(c, (255, 255, 255), 0.6))
        img.set(x + 2, 34, shade(c, 0.6))
    # back 48..64 x 40..56
    wood(img, 48, 40, 64, 56, shade(oak, 0.8), rnd, 0.05)
    write_png(A / "textures" / "block" / "bounty_board.png", img)

    UV = {"cork": [0, 0, 8, 8], "frame": [8, 0, 16, 2], "header": [8, 2, 16, 4], "n0": [0, 8, 4, 12], "n1": [4, 8, 8, 12], "n2": [8, 8, 12, 12],
          "pin0": [12, 8, 12.75, 8.75], "pin1": [13, 8, 13.75, 8.75], "pin2": [14, 8, 14.75, 8.75], "pin3": [15, 8, 15.75, 8.75], "back": [12, 10, 16, 14]}

    def box(frm, to, faces):
        return {"from": frm, "to": to, "faces": {k: {"texture": "#t", "uv": UV[v]} for k, v in faces.items()}}

    els = [
        box([1, 1, 15.2], [15, 15, 16], {"north": "cork", "south": "back"}),
        # frame
        box([0, 0, 14.4], [16, 1.2, 16], {"north": "frame", "up": "frame", "down": "frame", "east": "frame", "west": "frame", "south": "back"}),
        box([0, 12.8, 14.4], [16, 16, 16], {"north": "header", "up": "frame", "down": "frame", "east": "frame", "west": "frame", "south": "back"}),
        box([0, 1.2, 14.4], [1.2, 12.8, 16], {"north": "frame", "east": "frame", "west": "frame", "south": "back"}),
        box([14.8, 1.2, 14.4], [16, 12.8, 16], {"north": "frame", "east": "frame", "west": "frame", "south": "back"}),
    ]
    notes = [([1.8, 6.6], 0, 4.6, -6), ([7.2, 7.0], 1, 4.4, 4), ([2.6, 1.6], 2, 4.4, 3), ([8.4, 1.8], 0, 4.8, -4)]
    for i, ((nx, ny), kind, size, rot) in enumerate(notes):
        e = box([nx, ny, 15.0], [nx + size, ny + size, 15.15], {"north": f"n{kind}"})
        e["rotation"] = {"origin": [nx + size / 2, ny + size / 2, 15.1], "axis": "z", "angle": 22.5 if rot > 5 else (-22.5 if rot < -5 else 0)}
        if e["rotation"]["angle"] == 0:
            del e["rotation"]
        els.append(e)
        px, py = nx + size / 2, ny + size - 0.7
        els.append(box([px - 0.35, py - 0.35, 14.7], [px + 0.35, py + 0.35, 15.0],
                       {"north": f"pin{i}", "east": f"pin{i}", "west": f"pin{i}", "up": f"pin{i}", "down": f"pin{i}"}))
    model = {"parent": "block/block", "textures": {"t": f"{NS}:block/bounty_board", "particle": f"{NS}:block/bounty_board"}, "elements": els,
             "display": {"gui": {"rotation": [0, 180, 0], "scale": [0.7, 0.7, 0.7]}, "fixed": {"rotation": [0, 180, 0], "scale": [0.6, 0.6, 0.6]},
                         "ground": {"scale": [0.3, 0.3, 0.3]},
                         "thirdperson_righthand": {"rotation": [75, 225, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
                         "firstperson_righthand": {"rotation": [0, 225, 0], "scale": [0.4, 0.4, 0.4]},
                         "firstperson_lefthand": {"rotation": [0, 45, 0], "scale": [0.4, 0.4, 0.4]}}}
    write_json(A / "models" / "block" / "bounty_board.json", model)
    facing_blockstate("bounty_board")
    write_json(A / "models" / "item" / "bounty_board.json", {"parent": f"{NS}:block/bounty_board"})
    self_drop("bounty_board")


# ====================================================================================== shared block files

def facing_blockstate(name):
    rot = {"north": 0, "east": 90, "south": 180, "west": 270}
    variants = {}
    for f, y in rot.items():
        v = {"model": f"{NS}:block/{name}"}
        if y:
            v["y"] = y
        variants[f"facing={f}"] = v
    write_json(A / "blockstates" / f"{name}.json", {"variants": variants})


def self_drop(name):
    write_json(D / NS / "loot_table" / "blocks" / f"{name}.json", {
        "type": "minecraft:block",
        "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{NS}:{name}"}],
                   "conditions": [{"condition": "minecraft:survives_explosion"}]}]})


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
    sealed_case(6)
    sealed_case(12)
    premium_pack()
    ultimate_crown()
    wall_of_fame()
    bounty_board()
    merge_tag(D / "minecraft" / "tags" / "block" / "mineable" / "axe.json", [f"{NS}:wall_of_fame", f"{NS}:bounty_board"])
    print("ok: 2 sealed cases, premium pack, crown, Wall of Fame, Bounty Board, tags")


if __name__ == "__main__":
    main()
