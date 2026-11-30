#!/usr/bin/env python3
"""
1.3 (C6) "lifestyle and Cobblemon" assets (FEATURES_1_3.md items 24, 25 and 28), all original and generated here:

  * Shuttle stop (lategame/life/LifeBlocks.SHUTTLE_STOP, fast travel): a 3D block. A dark steel base plate with bolts,
    a tall yellow-painted post with a darker collar, a double-sided route sign (deep blue panel, gold rim, a white
    shuttle-bus pictogram with windows and wheels; "shade": false so it glows a little at night) and a slim canopy
    on top. Textures life_stop_metal / life_stop_dark / life_stop_sign.
  * High-roller table (LifeBlocks.HIGH_ROLLER_TABLE, high-roller room): a 3D block. A carved mahogany pedestal and
    foot, a felt top in deep casino green with a fine weave and a gold diamond inlay, a polished gold rail on all four
    edges, two stacks of chips (red / black with white edge spots) and a pair of face-down cards with a red lattice
    back. Textures life_felt / life_gold_rail / life_mahogany / life_chips / life_card_back.
  * Membership card (LifeBlocks.MEMBER_CARD): a flat 32x32 item sprite. A black card with a brushed sheen, a gold
    border and corner fillets, a gold contact chip with engraved lines, a holographic stripe along the bottom that
    shifts from violet to cyan, and a small gold star crest; a soft drop shadow.
Writes blockstates (4 facings), block / item models, textures and the blocks' self-drop loot tables.

Usage:  python -I -X utf8 tools/gen_life_14_assets.py      (standard library only; idempotent)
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

    def alpha(self, x, y):
        return self.px[y][x][3] if 0 <= x < self.w and 0 <= y < self.h else 0


def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + "\n", encoding="utf-8")


def tex(name):
    return f"{NS}:block/{name}"


# ====================================================================================== block textures

def painted_metal(base, seed, scratches=True):
    rnd = random.Random(seed)
    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            band = 1.0 + 0.10 * math.cos((x - 5) / 16 * math.pi * 2)  # a vertical highlight band
            c = shade(base, band * (0.95 + rnd.random() * 0.07))
            img.set(x, y, c)
    if scratches:
        for _ in range(7):
            x, y = rnd.randrange(16), rnd.randrange(16)
            for k in range(rnd.randint(2, 4)):
                if 0 <= x + k < 16 and 0 <= y + k // 2 < 16:
                    img.set(x + k, y + k // 2, mix(img.get(x + k, y + k // 2)[:3], (255, 255, 240), 0.35))
    return img


def stop_textures():
    write_png(A / "textures" / "block" / "life_stop_metal.png", painted_metal((236, 186, 40), 24001))
    dark = painted_metal((64, 68, 78), 24002)
    for (bx, by) in ((2, 2), (13, 2), (2, 13), (13, 13)):  # bolts
        dark.set(bx, by, (150, 156, 168))
        dark.set(bx + 1, by + 1, (30, 32, 38))
    write_png(A / "textures" / "block" / "life_stop_dark.png", dark)
    # route sign: blue panel, gold rim, white bus pictogram
    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            c = mix((40, 90, 200), (18, 44, 120), y / 15)
            if x in (0, 15) or y in (0, 15):
                c = (246, 196, 64) if (x + y) % 2 == 0 else (200, 140, 30)
            elif x in (1, 14) or y in (1, 14):
                c = shade(c, 0.7)
            img.set(x, y, c)
    white = (245, 248, 255)
    for y in range(5, 11):
        for x in range(3, 13):
            img.set(x, y, white)
    for x in range(4, 12, 2):  # windows
        img.set(x, 6, (70, 140, 230))
        img.set(x + 1, 6, (70, 140, 230))
        img.set(x, 7, (60, 120, 210))
        img.set(x + 1, 7, (60, 120, 210))
    for x in (4, 5, 10, 11):  # wheels
        img.set(x, 11, (30, 30, 40))
    img.set(12, 9, (255, 220, 90))  # headlight
    img.set(3, 3, (255, 255, 255))
    img.set(12, 3, (255, 255, 255))
    for x in range(5, 11):
        img.set(x, 3, (220, 230, 255))
    write_png(A / "textures" / "block" / "life_stop_sign.png", img)


def table_textures():
    rnd = random.Random(28001)
    felt = Img(16, 16)
    for y in range(16):
        for x in range(16):
            c = (22, 112, 62)
            c = shade(c, 0.92 + 0.08 * ((x + y) % 2) + rnd.random() * 0.05)
            felt.set(x, y, c)
    for k in range(-3, 4):  # gold diamond inlay
        w = 3 - abs(k)
        for dx in (-w, w):
            felt.set(7 + dx, 7 + k, (230, 184, 60))
            felt.set(8 + dx, 8 + k, (180, 130, 30))
    felt.set(7, 7, (255, 230, 140))
    write_png(A / "textures" / "block" / "life_felt.png", felt)
    gold = Img(16, 16)
    for y in range(16):
        for x in range(16):
            t = abs(y - 5) / 10
            c = mix((255, 240, 170), (238, 182, 50), t * 1.4)
            c = mix(c, (150, 96, 20), max(0, (y - 10) / 6))
            if x % 5 == 2:
                c = shade(c, 0.9)
            gold.set(x, y, c)
    write_png(A / "textures" / "block" / "life_gold_rail.png", gold)
    wood = Img(16, 16)
    for y in range(16):
        for x in range(16):
            g = math.sin(x * 0.9 + math.sin(y * 0.45) * 2.2)
            c = mix((92, 34, 22), (138, 58, 34), 0.5 + 0.5 * g)
            c = shade(c, 0.94 + rnd.random() * 0.08)
            wood.set(x, y, c)
    for y in (0, 15):
        for x in range(16):
            wood.set(x, y, shade(wood.get(x, y)[:3], 0.7))
    write_png(A / "textures" / "block" / "life_mahogany.png", wood)
    chips = Img(16, 16)
    for y in range(16):
        layer = y // 2
        base = (200, 36, 40) if layer % 2 == 0 else (30, 30, 36)
        for x in range(16):
            c = base
            if (x + layer * 3) % 6 == 0:
                c = (245, 245, 245)
            if y % 2 == 1:
                c = shade(c, 0.75)
            chips.set(x, y, c)
    write_png(A / "textures" / "block" / "life_chips.png", chips)
    back = Img(16, 16)
    for y in range(16):
        for x in range(16):
            c = (250, 250, 250)
            if 1 <= x <= 14 and 1 <= y <= 14:
                c = (196, 30, 44) if (x + y) % 4 and (x - y) % 4 else (240, 200, 200)
            back.set(x, y, c)
    write_png(A / "textures" / "block" / "life_card_back.png", back)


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
    write_json(A / "models" / "block" / f"{name}.json", {"parent": "block/block", "textures": t, "elements": els, "display": display or DISPLAY})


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


def stop_model():
    model("shuttle_stop", {"m": tex("life_stop_metal"), "d": tex("life_stop_dark"), "s": tex("life_stop_sign")}, [
        box([3, 0, 3], [13, 1, 13], "d"),
        box([6.5, 1, 6.5], [9.5, 2.5, 9.5], "d"),
        box([7, 2.5, 7], [9, 28, 9], "m"),
        box([6.6, 13.5, 6.6], [9.4, 14.5, 9.4], "d"),
        # the double-sided sign (glows a little)
        box([1.5, 15, 7.4], [14.5, 23, 8.6], "s", ("north", "south"), emissive=True, uv={"north": [0, 0, 16, 16], "south": [0, 0, 16, 16]}),
        box([1.5, 15, 7.4], [14.5, 23, 8.6], "d", ("east", "west", "up", "down")),
        # canopy
        box([6.6, 26.5, 6.6], [9.4, 27.5, 9.4], "d"),
        box([1, 28, 4], [15, 28.8, 12], "m"),
        box([0.5, 27.4, 3.5], [15.5, 28, 12.5], "d"),
    ], {**DISPLAY, "gui": {"rotation": [30, 225, 0], "translation": [0, -3, 0], "scale": [0.45, 0.45, 0.45]},
        "fixed": {"translation": [0, -3, 0], "scale": [0.4, 0.4, 0.4]}})
    facing_blockstate("shuttle_stop")
    write_json(A / "models" / "item" / "shuttle_stop.json", {"parent": f"{NS}:block/shuttle_stop"})
    self_drop("shuttle_stop")


def table_model():
    model("high_roller_table", {"f": tex("life_felt"), "g": tex("life_gold_rail"), "w": tex("life_mahogany"), "c": tex("life_chips"),
                                "k": tex("life_card_back")}, [
        box([3, 0, 3], [13, 1.5, 13], "w"),
        box([4.5, 1.5, 4.5], [11.5, 2.5, 11.5], "g"),
        box([5.5, 2.5, 5.5], [10.5, 11, 10.5], "w"),
        box([1, 11, 1], [15, 12.5, 15], "w"),
        box([1, 12.5, 1], [15, 13.5, 15], "f", ("up",)),
        box([1, 12.5, 1], [15, 13.5, 15], "w", ("north", "south", "east", "west", "down")),
        # gold rail on the four edges
        box([0, 12, 0], [16, 14.5, 1], "g"), box([0, 12, 15], [16, 14.5, 16], "g"),
        box([0, 12, 1], [1, 14.5, 15], "g"), box([15, 12, 1], [16, 14.5, 15], "g"),
        # chip stacks and two face-down cards
        box([3, 13.5, 3], [5, 15.5, 5], "c", ("north", "south", "east", "west"), uv={k: [0, 0, 2, 4] for k in ("north", "south", "east", "west")}),
        box([3, 13.5, 3], [5, 15.5, 5], "g", ("up",)),
        box([11, 13.5, 10], [13, 14.7, 12], "c", ("north", "south", "east", "west"), uv={k: [4, 4, 6, 6.4] for k in ("north", "south", "east", "west")}),
        box([11, 13.5, 10], [13, 14.7, 12], "g", ("up",)),
        box([6.5, 13.5, 6], [8.5, 13.6, 9], "k", ("up",)),
        box([8.8, 13.5, 6.4], [10.8, 13.6, 9.4], "k", ("up",)),
    ])
    facing_blockstate("high_roller_table")
    write_json(A / "models" / "item" / "high_roller_table.json", {"parent": f"{NS}:block/high_roller_table"})
    self_drop("high_roller_table")


# ====================================================================================== membership card

def member_card():
    img = Img(32, 32)
    x0, y0, x1, y1 = 2, 8, 29, 25  # card body
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            corner = (x in (x0, x1) and y in (y0, y1))
            if corner:
                continue
            sheen = 0.5 + 0.5 * math.sin((x - y) * 0.35)
            c = mix((14, 14, 18), (44, 44, 54), sheen * 0.6)
            if x in (x0, x1) or y in (y0, y1):
                c = mix((255, 230, 140), (186, 128, 26), (x + y) / 60)
            elif x in (x0 + 1, x1 - 1) or y in (y0 + 1, y1 - 1):
                c = shade(c, 0.8)
            img.set(x, y, c)
    for y in range(y1 - 4, y1 - 1):  # holographic stripe
        for x in range(x0 + 2, x1 - 1):
            t = (x - x0) / (x1 - x0)
            c = mix((176, 96, 255), (80, 230, 240), t)
            c = mix(c, (255, 255, 255), 0.25 if (x + y) % 4 == 0 else 0)
            img.set(x, y, c)
    for y in range(12, 17):  # contact chip
        for x in range(5, 11):
            c = mix((255, 226, 130), (196, 140, 40), (y - 12) / 5)
            if x in (7, 8) or y == 14:
                c = shade(c, 0.72)
            img.set(x, y, c)
    star = [(24, 11), (23, 12), (24, 12), (25, 12), (22, 13), (23, 13), (24, 13), (25, 13), (26, 13), (23, 14), (25, 14), (24, 13)]
    for (sx, sy) in star:
        img.set(sx, sy, (255, 214, 80))
    for x in range(14, 22):  # name line
        img.set(x, 18, (150, 150, 162) if x % 2 == 0 else (110, 110, 120))
    for x in range(14, 19):
        img.set(x, 15, (205, 205, 215))
    # drop shadow
    for y in range(32):
        for x in range(32):
            if img.alpha(x, y) == 0 and img.alpha(x - 1, y - 1) > 200:
                img.set(x, y, (0, 0, 0), 90)
    write_png(A / "textures" / "item" / "membership_card.png", img)
    write_json(A / "models" / "item" / "membership_card.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/membership_card"}})


def main():
    stop_textures()
    table_textures()
    stop_model()
    table_model()
    member_card()
    print("life assets ok")


if __name__ == "__main__":
    main()
