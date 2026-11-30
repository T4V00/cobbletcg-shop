#!/usr/bin/env python3
"""
1.3 (C2) Empire assets (FEATURES_1_3.md items 3 and 71), all original and generated here:

  * Village card vending machine (lategame/vending/VendingMachineBlock): a two-block-tall cabinet with a glass window
    full of booster packs on shelves, a dispensing tray, a control column (coin slot, keypad, card reader, small screen)
    and a lit header sign with "TCG" and a card glyph. Five looks (LOOKS 0-4 = the looks upgrade): brushed steel, painted
    red-and-white, dark neon (glowing cyan/magenta strips), chrome-and-gold, holographic. Sign, buttons, screen and neon
    strips are "shade": false (full-bright through ClientPlatform.emissiveFaces).
    Writes textures/block/vending/l<N>.png (64x64 atlas per look: front lower / front upper / side / sign / trim / glow /
    top / panel regions), models/block/vending/l<N>_lower.json + l<N>_upper.json, blockstates/vending_machine.json
    (facing x half x looks; models face north, rotated by y), models/item/vending_machine.json (both halves, look 1).
  * Trillionaire trophies (lategame/milestones/MilestoneItems): a cup on a stem and a stepped plinth with an engraved
    plaque ("1T", "10T", "100T"): gold with a ruby (1T), diamond-blue with a sapphire (10T), holographic violet with a
    prism star (100T). Writes textures/item/trophy/t<N>.png (32x32) and models/item/trillion_trophy_<1t|10t|100t>.json.
  * Adds tcgshop:vending_machine to the mineable/pickaxe and dragon_immune block tags (merged, line endings kept).

Model orientation: the machine faces north; a north face shows its texture with u = 0 at the east edge (x = 16), so the
control column painted on the right of the front textures sits at low x (the bezel elements at x 1.8-4.8).

Usage:  python -I -X utf8 tools/gen_empire_assets.py      (standard library only; idempotent)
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


def clamp(v):
    return max(0, min(255, int(round(v))))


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
            m = mix(o[:3], c, t)
            self.px[y][x] = (m[0], m[1], m[2], 255)

    def frame(self, x0, y0, x1, y1, light, dark):
        for x in range(x0, x1):
            self.set(x, y0, light)
            self.set(x, y1 - 1, dark)
        for y in range(y0, y1):
            self.set(x0, y, light)
            self.set(x1 - 1, y, dark)


# 3x5 pixel font (original glyph shapes)
FONT = {
    "T": ["###", ".#.", ".#.", ".#.", ".#."],
    "C": [".##", "#..", "#..", "#..", ".##"],
    "G": [".##", "#..", "#.#", "#.#", ".##"],
    "0": ["###", "#.#", "#.#", "#.#", "###"],
    "1": [".#", "##", ".#", ".#", ".#"],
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


# ====================================================================================== vending machine looks

LOOKS = [
    # name, body light, body dark, trim, accent, accent2, sign bg top, sign bg bottom, sign text, glass tint
    dict(name="steel", body=(168, 174, 184), body2=(122, 128, 140), trim=(54, 58, 68), accent=(82, 140, 210), accent2=(230, 236, 244),
         sign1=(46, 72, 132), sign2=(24, 38, 80), signtext=(255, 255, 255), glass=(150, 190, 220), holo=False, neon=False),
    dict(name="painted", body=(206, 50, 56), body2=(150, 30, 38), trim=(38, 36, 44), accent=(250, 250, 246), accent2=(255, 206, 48),
         sign1=(255, 214, 60), sign2=(236, 160, 20), signtext=(186, 26, 34), glass=(170, 205, 230), holo=False, neon=False),
    dict(name="neon", body=(30, 32, 52), body2=(18, 19, 32), trim=(10, 10, 18), accent=(60, 232, 244), accent2=(244, 72, 206),
         sign1=(16, 16, 28), sign2=(6, 6, 12), signtext=(80, 240, 250), glass=(70, 120, 170), holo=False, neon=True),
    dict(name="chrome_gold", body=(214, 220, 230), body2=(140, 146, 162), trim=(196, 150, 44), accent=(242, 196, 70), accent2=(255, 240, 190),
         sign1=(238, 190, 70), sign2=(170, 116, 24), signtext=(56, 34, 8), glass=(176, 206, 226), holo=False, neon=True),
    dict(name="holo", body=(150, 100, 230), body2=(60, 190, 210), trim=(34, 22, 56), accent=(255, 120, 220), accent2=(120, 255, 230),
         sign1=(40, 20, 70), sign2=(20, 10, 40), signtext=(255, 255, 255), glass=(160, 150, 230), holo=True, neon=True),
]

PACK_COLORS = [(232, 64, 64), (64, 132, 236), (250, 196, 40), (80, 196, 96), (176, 90, 230), (250, 130, 40), (40, 200, 210), (236, 90, 170)]


def body_color(L, x, y, w, h, rnd):
    """Body paint at (x, y) of a region: brushed steel, flat paint, dark neon, chrome gradient or holographic."""
    if L["holo"]:
        t = ((x * 0.8 + y * 1.3) / (w + h)) % 1.0
        c = hsv((0.72 + t * 0.6) % 1.0, 0.45, 0.88)
        band = math.sin((x + y) * 0.55) * 0.5 + 0.5
        return mix(c, (255, 255, 255), band * 0.18)
    if L["name"] == "chrome_gold":
        t = y / max(1, h - 1)
        c = mix(L["body"], L["body2"], abs(math.sin(t * math.pi * 1.5)))
        return mix(c, (255, 255, 255), 0.25 if (x + y * 2) % 11 == 0 else 0)
    base = mix(L["body"], L["body2"], y / max(1, h - 1) * 0.6)
    if L["name"] == "steel":  # brushed streaks
        return shade(base, 0.94 + 0.08 * rnd.random())
    return shade(base, 0.97 + 0.04 * rnd.random())


def draw_pack(img, x, y, c, rnd):
    """A 4x6 booster pack: crimped top/bottom, foil sheen, a round emblem."""
    for yy in range(6):
        for xx in range(4):
            k = 1.0
            if yy in (0, 5):
                k = 0.72 if xx % 2 == 0 else 0.86
            elif xx == 0:
                k = 1.12
            elif xx == 3:
                k = 0.8
            img.set(x + xx, y + yy, shade(c, k))
    img.set(x + 1, y + 2, (255, 255, 255))
    img.set(x + 2, y + 3, mix(c, (255, 240, 160), 0.7))
    if rnd.random() < 0.5:
        img.blend(x + 2, y + 1, (255, 255, 255), 0.5)


def window(img, x0, y0, x1, y1, L, rnd, shelf_rows, glass_top=False):
    """Glass window with shelves of packs behind it."""
    dark = shade(L["trim"], 0.8)
    for y in range(y0, y1):
        for x in range(x0, x1):
            t = (y - y0) / max(1, y1 - y0)
            img.set(x, y, mix(shade(L["glass"], 0.35), shade(L["glass"], 0.18), t))
    # shelves
    rows = len(shelf_rows)
    for i, sy in enumerate(shelf_rows):
        # packs standing on the shelf
        px = x0 + 1
        while px + 4 <= x1 - 1:
            draw_pack(img, px, sy - 6, PACK_COLORS[rnd.randrange(len(PACK_COLORS))], rnd)
            px += 5
        for x in range(x0, x1):
            img.set(x, sy, mix(L["accent2"], (255, 255, 255), 0.2) if L["neon"] else (196, 200, 210))
            img.set(x, sy + 1, (70, 74, 84))
        # little price tags under the shelf
        for x in range(x0 + 2, x1 - 2, 5):
            img.set(x, sy + 1, (255, 236, 120))
    # glass reflections (diagonal streaks)
    for k in range(-30, 40, 13):
        for d in range(0, 40):
            x, y = x0 + k + d, y0 + d
            if x0 <= x < x1 and y0 <= y < y1:
                img.blend(x, y, (255, 255, 255), 0.22)
                img.blend(x + 1, y, (255, 255, 255), 0.12)
    # frame
    img.frame(x0 - 1, y0 - (1 if glass_top else 0), x1 + 1, y1 + 1, L["accent2"] if L["name"] != "steel" else (210, 214, 222), dark)


def make_look(L, idx):
    rnd = random.Random(1300 + idx * 77)
    img = Img(64, 64, (0, 0, 0, 255))
    # ---------------- front lower: region px (0,0)-(32,32)
    for y in range(32):
        for x in range(32):
            img.set(x, y, body_color(L, x, y + 32, 32, 64, rnd))
    window(img, 2, 0, 21, 19, L, rnd, [8, 17])
    # dispensing tray: dark slot with a flap
    img.rect(3, 22, 20, 28, (14, 14, 18))
    img.rect(4, 23, 19, 25, (40, 42, 50))
    for x in range(4, 19):
        img.set(x, 23, (90, 94, 104))
    img.frame(2, 21, 21, 29, L["accent2"] if L["name"] != "steel" else (200, 204, 212), shade(L["trim"], 0.7))
    # control column
    img.rect(23, 0, 31, 29, shade(L["trim"], 1.2))
    img.frame(23, 0, 31, 29, shade(L["trim"], 1.8), shade(L["trim"], 0.6))
    img.rect(25, 3, 29, 4, (10, 10, 10))  # coin slot
    img.set(27, 2, (255, 214, 60))
    for r in range(4):  # keypad 3x4
        for c in range(3):
            col = L["accent"] if (r + c) % 2 == 0 else L["accent2"]
            img.set(24 + c * 2, 7 + r * 2, col)
            img.set(25 + c * 2, 7 + r * 2, shade(col, 0.7))
    img.rect(24, 17, 30, 20, (20, 22, 28))  # card reader
    img.rect(25, 18, 29, 19, (60, 230, 120))
    img.rect(25, 23, 29, 27, (8, 8, 10))  # change cup
    img.set(26, 24, (200, 170, 60))
    # kick plate
    img.rect(0, 29, 32, 32, shade(L["trim"], 0.9))
    for x in range(1, 32, 3):
        img.set(x, 30, shade(L["trim"], 1.6))
    # side bevels
    for y in range(32):
        img.blend(0, y, (255, 255, 255), 0.25)
        img.blend(31, y, (0, 0, 0), 0.3)
    # accent stripe (painted: white band; others: accent line)
    for x in range(0, 2):
        for y in range(0, 29):
            img.set(x, y, L["accent"] if L["name"] == "painted" else mix(img.get(x, y)[:3], L["accent"], 0.5))

    # ---------------- front upper: region px (32,0)-(64,32)
    for y in range(32):
        for x in range(32):
            img.set(32 + x, y, body_color(L, x, y, 32, 64, rnd))
    sub = Img(32, 32)
    for y in range(32):
        for x in range(32):
            sub.set(x, y, img.get(32 + x, y)[:3])
    window(sub, 2, 6, 21, 32, L, rnd, [13, 22, 31], glass_top=True)
    sub.rect(23, 6, 31, 32, shade(L["trim"], 1.2))
    sub.frame(23, 6, 31, 33, shade(L["trim"], 1.8), shade(L["trim"], 0.6))
    sub.rect(24, 9, 30, 16, (12, 30, 24))  # screen
    for x in range(25, 29):
        sub.set(x, 11, (80, 255, 150))
    sub.set(25, 13, (80, 255, 150))
    sub.set(26, 13, (80, 255, 150))
    sub.set(28, 13, (255, 220, 80))
    sub.rect(25, 19, 29, 22, L["accent"])  # big select button
    sub.set(25, 19, mix(L["accent"], (255, 255, 255), 0.6))
    sub.set(27, 25, (255, 60, 60))  # status LED
    for x in range(0, 2):
        for y in range(0, 32):
            sub.set(x, y, L["accent"] if L["name"] == "painted" else mix(sub.get(x, y)[:3], L["accent"], 0.5))
    for y in range(32):
        sub.blend(0, y, (255, 255, 255), 0.25)
        sub.blend(31, y, (0, 0, 0), 0.3)
    for y in range(32):
        for x in range(32):
            img.set(32 + x, y, sub.get(x, y)[:3])

    # ---------------- side: region (0,32)-(32,64)
    for y in range(32):
        for x in range(32):
            img.set(x, 32 + y, body_color(L, x, y, 32, 32, rnd))
    for y in range(32):  # panel seams
        img.blend(3, 32 + y, (0, 0, 0), 0.35)
        img.blend(28, 32 + y, (0, 0, 0), 0.35)
        img.blend(4, 32 + y, (255, 255, 255), 0.15)
    for x in range(32):
        img.blend(x, 32 + 15, (0, 0, 0), 0.3)
        img.blend(x, 32 + 16, (255, 255, 255), 0.12)
    for (rx, ry) in ((5, 2), (26, 2), (5, 29), (26, 29), (5, 13), (26, 13), (5, 18), (26, 18)):  # rivets
        img.set(rx, 32 + ry, mix(L["accent2"], (255, 255, 255), 0.3))
        img.set(rx + 1, 32 + ry + 1, shade(L["trim"], 0.8))
    # side graphic: a fan of three tilted cards
    cx, cy = 16, 32 + 16
    for k, ang in enumerate((-0.45, 0.0, 0.45)):
        col = [L["accent"], L["accent2"], PACK_COLORS[(idx + 2) % len(PACK_COLORS)]][k]
        for yy in range(-7, 8):
            for xx in range(-4, 5):
                rx = int(round(cx + xx * math.cos(ang) - yy * math.sin(ang)))
                ry = int(round(cy + xx * math.sin(ang) + yy * math.cos(ang) - 2 + abs(k - 1)))
                edge = abs(xx) == 4 or abs(yy) == 7
                img.set(rx, ry, shade(col, 0.6) if edge else col)
    img.set(cx, cy - 2, (255, 255, 255))
    if L["neon"]:  # vertical neon line along the front edge
        for y in range(32):
            img.set(30, 32 + y, L["accent"])
            img.set(31, 32 + y, mix(L["accent"], (255, 255, 255), 0.4))

    # ---------------- sign: region (32,32)-(64,40) (32x8)
    for y in range(8):
        for x in range(32):
            c = mix(L["sign1"], L["sign2"], y / 7)
            if L["holo"]:
                c = mix(c, hsv((x / 32 + y / 16) % 1.0, 0.6, 0.6), 0.35)
            img.set(32 + x, 32 + y, c)
    img.frame(32, 32, 64, 40, mix(L["accent2"], (255, 255, 255), 0.3), shade(L["sign2"], 0.6))
    sh = shade(L["sign2"], 0.5)
    if L["holo"]:
        for i, ch in enumerate("TCG"):
            text(img, ch, 32 + 8 + i * 4, 32 + 1, hsv(0.08 + i * 0.3, 0.55, 1.0), sh)
    else:
        text(img, "TCG", 32 + 8, 32 + 1, L["signtext"], sh)
    # card glyph on the left, stars on the right
    img.rect(32 + 2, 32 + 1, 32 + 6, 32 + 7, L["accent2"])
    img.rect(32 + 3, 32 + 2, 32 + 5, 32 + 4, L["accent"])
    for (sx, sy) in ((24, 2), (27, 5), (29, 2)):
        img.set(32 + sx, 32 + sy, (255, 240, 140))
        img.set(32 + sx + 1, 32 + sy, (255, 255, 220))

    # ---------------- sign side (32,40)-(48,48), trim (48,40)-(56,48), glow (56,40)-(64,48)
    for y in range(8):
        for x in range(16):
            img.set(32 + x, 40 + y, mix(L["sign1"], L["sign2"], y / 7))
        for x in range(8):
            img.set(48 + x, 40 + y, shade(L["trim"], 0.9 + 0.2 * ((x + y) % 2)))
            img.set(56 + x, 40 + y, mix(L["accent"], (255, 255, 255), 0.35 if y in (3, 4) else 0.0))
    # ---------------- top (32,48)-(48,64): vent grille
    for y in range(16):
        for x in range(16):
            img.set(32 + x, 48 + y, body_color(L, x, y, 16, 16, rnd))
    for y in range(3, 13, 2):
        for x in range(3, 13):
            img.set(32 + x, 48 + y, shade(L["trim"], 0.6))
    # ---------------- panel (48,48)-(64,64): bezel of the control boxes
    for y in range(16):
        for x in range(16):
            img.set(48 + x, 48 + y, shade(L["trim"], 1.1))
    img.frame(48, 48, 64, 64, shade(L["trim"], 1.9), shade(L["trim"], 0.5))
    for r in range(3):
        for c in range(3):
            col = L["accent"] if (r * 3 + c) % 2 == 0 else L["accent2"]
            img.rect(48 + 3 + c * 4, 48 + 3 + r * 4, 48 + 5 + c * 4, 48 + 5 + r * 4, col)
            img.set(48 + 3 + c * 4, 48 + 3 + r * 4, mix(col, (255, 255, 255), 0.5))
    write_png(A / "textures" / "block" / "vending" / f"l{idx}.png", img.px)


# atlas regions in UV units (64 px = 16 units)
UV = dict(front_lower=[0, 0, 8, 8], front_upper=[8, 0, 16, 8], side=[0, 8, 8, 16], sign=[8, 8, 16, 10], sign_side=[8, 10, 12, 12],
          trim=[12, 10, 14, 12], glow=[14, 10, 16, 12], top=[8, 12, 12, 16], panel=[12, 12, 16, 16])


def box(frm, to, faces, shade_=True):
    e = {"from": frm, "to": to, "faces": {}}
    for k, (tex, uv) in faces.items():
        e["faces"][k] = {"texture": tex, "uv": uv}
    if not shade_:
        e["shade"] = False
    return e


def all_faces(region, front=None, top=None):
    f = {d: ("#t", UV[region]) for d in ("east", "south", "west", "up", "down")}
    f["north"] = ("#t", UV[front or region])
    if top:
        f["up"] = ("#t", UV[top])
    return f


def models_for(idx):
    L = LOOKS[idx]
    tex = {"t": f"{NS}:block/vending/l{idx}", "particle": f"{NS}:block/vending/l{idx}"}
    lower = [
        box([1, 0, 1], [15, 1.5, 15], all_faces("trim")),
        box([1, 1.5, 2], [15, 16, 15], {"north": ("#t", UV["front_lower"]), "east": ("#t", [0, 12, 8, 16]), "west": ("#t", [0, 12, 8, 16]),
                                        "south": ("#t", [0, 12, 8, 16]), "down": ("#t", UV["trim"])}),
        # tray lip
        box([6.2, 3.2, 1.2], [13.7, 4, 2], {"north": ("#t", UV["trim"]), "up": ("#t", UV["trim"]), "east": ("#t", UV["trim"]), "west": ("#t", UV["trim"])}),
        # control column bezel and keypad (lit)
        box([1.8, 7, 1.4], [4.8, 13, 2], {"north": ("#t", UV["panel"]), "east": ("#t", UV["trim"]), "west": ("#t", UV["trim"]),
                                            "up": ("#t", UV["trim"]), "down": ("#t", UV["trim"])}, shade_=False),
    ]
    upper = [
        box([1, 0, 2], [15, 12.5, 15], {"north": ("#t", UV["front_upper"]), "east": ("#t", [0, 8, 8, 12]), "west": ("#t", [0, 8, 8, 12]),
                                        "south": ("#t", [0, 8, 8, 12])}),
        # header sign (lit)
        box([0.5, 12.5, 1], [15.5, 15.5, 15.5], {"north": ("#t", UV["sign"]), "south": ("#t", UV["sign"]), "east": ("#t", UV["sign_side"]),
                                                 "west": ("#t", UV["sign_side"]), "down": ("#t", UV["trim"])}, shade_=False),
        box([1, 15.5, 1.5], [15, 16, 15], {"up": ("#t", UV["top"]), "north": ("#t", UV["trim"]), "south": ("#t", UV["trim"]),
                                           "east": ("#t", UV["trim"]), "west": ("#t", UV["trim"])}),
        # screen bezel (lit)
        box([1.8, 2.5, 1.4], [4.8, 8.5, 2], {"north": ("#t", [14, 2, 15.5, 4.5]), "east": ("#t", UV["trim"]), "west": ("#t", UV["trim"]),
                                               "up": ("#t", UV["trim"]), "down": ("#t", UV["trim"])}, shade_=False),
    ]
    if L["neon"]:  # glowing strips on the front corners and along the base
        for x0 in (0.6, 14.6):
            lower.append(box([x0, 1.5, 1.4], [x0 + 0.8, 16, 2.2], {"north": ("#t", UV["glow"]), "east": ("#t", UV["glow"]), "west": ("#t", UV["glow"])}, False))
            upper.append(box([x0, 0, 1.4], [x0 + 0.8, 12.5, 2.2], {"north": ("#t", UV["glow"]), "east": ("#t", UV["glow"]), "west": ("#t", UV["glow"])}, False))
        lower.append(box([1, 0.3, 0.6], [15, 0.9, 1.2], {"north": ("#t", UV["glow"]), "up": ("#t", UV["glow"])}, False))
    if idx == 4:  # holo: a floating prism above the sign
        upper.append(box([7, 16, 7], [9, 17.5, 9], all_faces("glow"), False))
    return tex, lower, upper


def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + "\n", encoding="utf-8")


def vending():
    for i in range(len(LOOKS)):
        make_look(LOOKS[i], i)
        tex, lower, upper = models_for(i)
        write_json(A / "models" / "block" / "vending" / f"l{i}_lower.json", {"parent": "block/block", "ambientocclusion": False,
                                                                           "textures": tex, "elements": lower})
        write_json(A / "models" / "block" / "vending" / f"l{i}_upper.json", {"parent": "block/block", "ambientocclusion": False,
                                                                           "textures": tex, "elements": upper})
    variants = {}
    rot = {"north": 0, "east": 90, "south": 180, "west": 270}
    for f, y in rot.items():
        for half in ("lower", "upper"):
            for i in range(len(LOOKS)):
                v = {"model": f"{NS}:block/vending/l{i}_{half}"}
                if y:
                    v["y"] = y
                variants[f"facing={f},half={half},looks={i}"] = v
    write_json(A / "blockstates" / "vending_machine.json", {"variants": variants})
    # item: both halves stacked (look 1, painted)
    tex, lower, upper = models_for(1)
    els = [json.loads(json.dumps(e)) for e in lower]
    for e in upper:
        e = json.loads(json.dumps(e))
        e["from"][1] += 16
        e["to"][1] += 16
        els.append(e)
    write_json(A / "models" / "item" / "vending_machine.json", {
        "parent": "block/block", "textures": tex, "elements": els,
        "display": {
            "gui": {"rotation": [30, 225, 0], "translation": [0, -3.5, 0], "scale": [0.4, 0.4, 0.4]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.2, 0.2, 0.2]},
            "fixed": {"rotation": [0, 180, 0], "translation": [0, -4, 0], "scale": [0.42, 0.42, 0.42]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 1.5, 0], "scale": [0.25, 0.25, 0.25]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, -2, 0], "scale": [0.28, 0.28, 0.28]},
            "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, -2, 0], "scale": [0.28, 0.28, 0.28]}}})


# ====================================================================================== trophies

TROPHY = [
    dict(key="1t", metal=(250, 200, 60), metal2=(170, 110, 20), gem=(230, 40, 70), label="1T", holo=False),
    dict(key="10t", metal=(150, 230, 255), metal2=(50, 120, 200), gem=(40, 90, 240), label="10T", holo=False),
    dict(key="100t", metal=(200, 150, 255), metal2=(90, 60, 190), gem=(255, 255, 255), label="100T", holo=True),
]


def trophy(i):
    T = TROPHY[i]
    img = Img(32, 32, (0, 0, 0, 255))
    # metal region (0,0)-(16,16): polished cup metal with a vertical highlight
    for y in range(16):
        for x in range(16):
            t = abs(x - 5) / 10
            c = mix(T["metal"], T["metal2"], t + y / 40)
            if T["holo"]:
                c = mix(c, hsv((x / 16 + y / 24) % 1.0, 0.5, 1.0), 0.35)
            if x in (4, 5):
                c = mix(c, (255, 255, 255), 0.5)
            img.set(x, y, c)
    # base region (16,0)-(32,16): dark lacquered wood / obsidian with gold edge
    for y in range(16):
        for x in range(16):
            c = (44, 30, 28) if i == 0 else (24, 26, 40) if i == 1 else (28, 18, 44)
            c = shade(c, 0.85 + 0.25 * ((x * 7 + y * 3) % 5) / 5)
            if y in (0, 15):
                c = T["metal"]
            img.set(16 + x, y, c)
    # plaque (0,16)-(16,32): metal plate with the engraved amount
    for y in range(16):
        for x in range(16):
            img.set(x, 16 + y, mix(T["metal"], T["metal2"], y / 20))
    img.frame(0, 16, 16, 32, mix(T["metal"], (255, 255, 255), 0.5), T["metal2"])
    lab = T["label"]
    wtxt = sum(len(FONT[ch][0]) + 1 for ch in lab) - 1
    text(img, lab, (16 - wtxt) // 2, 16 + 5, shade(T["metal2"], 0.45), mix(T["metal"], (255, 255, 255), 0.6))
    # gem (16,16)-(32,32): faceted
    for y in range(16):
        for x in range(16):
            d = abs(x - 7.5) + abs(y - 7.5)
            c = shade(T["gem"], 1.15 - d / 16)
            if T["holo"]:
                c = hsv(((x + y) / 30) % 1.0, 0.35, 1.0)
            if (x + y) % 6 == 0:
                c = mix(c, (255, 255, 255), 0.4)
            img.set(16 + x, 16 + y, c)
    write_png(A / "textures" / "item" / "trophy" / f"t{i}.png", img.px)
    tex = {"t": f"{NS}:item/trophy/t{i}", "particle": f"{NS}:item/trophy/t{i}"}
    M, B, P, G = [0, 0, 8, 8], [8, 0, 16, 8], [0, 8, 8, 16], [8, 8, 16, 16]

    def b(frm, to, uv, front=None, shade_=True):
        f = {d: ("#t", uv) for d in ("north", "east", "south", "west", "up", "down")}
        if front:
            f["north"] = ("#t", front)
        return box(frm, to, f, shade_)

    els = [
        b([3, 0, 3], [13, 2, 13], B),                    # plinth
        b([4, 2, 4], [12, 4.5, 12], B, front=P),         # engraved step (plaque on the front)
        b([7, 4.5, 7], [9, 8, 9], M),                    # stem
        b([6, 8, 6], [10, 9, 10], M),                    # stem collar
        b([4.5, 9, 4.5], [11.5, 14.5, 11.5], M),         # cup
        b([5, 14.5, 5], [11, 15, 11], M),                # rim
        b([2.5, 10.5, 7.25], [4.5, 13.5, 8.75], M),      # handles
        b([11.5, 10.5, 7.25], [13.5, 13.5, 8.75], M),
        b([7, 11, 4], [9, 13, 4.5], G, shade_=False),    # gem on the cup
    ]
    if i == 2:  # prism star topper
        els.append(b([7, 15, 7], [9, 17, 9], G, shade_=False))
        els.append(b([6.5, 15.5, 7.5], [9.5, 16.5, 8.5], G, shade_=False))
    write_json(A / "models" / "item" / f"trillion_trophy_{T['key']}.json", {
        "parent": "block/block", "textures": tex, "elements": els,
        "display": {
            "gui": {"rotation": [25, 210, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.45, 0.45, 0.45]},
            "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
            "head": {"rotation": [0, 180, 0], "translation": [0, 13, 0], "scale": [1, 1, 1]},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.5, 0.5, 0.5]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 2, 0], "scale": [0.55, 0.55, 0.55]},
            "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 2, 0], "scale": [0.55, 0.55, 0.55]}}})


# ====================================================================================== tags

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
    vending()
    for i in range(len(TROPHY)):
        trophy(i)
    merge_tag(D / "minecraft" / "tags" / "block" / "mineable" / "pickaxe.json", [f"{NS}:vending_machine"])
    merge_tag(D / "minecraft" / "tags" / "block" / "dragon_immune.json", [f"{NS}:vending_machine"])
    print("ok: vending machine (5 looks), 3 trophies, tags")


if __name__ == "__main__":
    main()
