#!/usr/bin/env python3
"""
2.2.0: Gym Leader Cards (tcgshop:gym_leader_card), the trophy a Hard Mode gym leader gives on the first hard win.

Writes (all original pixel art, drawn here from simple shapes; no sprites or official art are copied):
  textures/item/leader_cards/<trainerId>.png   32 card fronts, 64 x 88
  textures/item/leader_cards/leader_card_back.png   the shared back
  textures/item/leader_cards/leader_card_blank.png  front of a card with no leader (creative tab / broken data)
  models/item/gym_leader_card_base.json        the card: a 0.5 px thick element model, front (south) + back (north)
  models/item/gym_leader_card.json             base + 32 overrides on minecraft:custom_model_data 1..32
  models/item/leader_cards/<trainerId>.json    one model per leader (base + its front texture)

Card layout (64 x 88): gold trophy edge, a name plate (3x5 pixel font), a portrait window with a type-coloured sunburst
and a stylized bust of the leader (hair colour/shape, skin, outfit and accessory from the LOOK table), the HARD MODE foil
strip, then the region crest, the level cap and the badge glyph (a small geometric emblem per badge), and finally the
type name with one pip per gym order. Deterministic (seeded per trainer id).

Run: python -I -X utf8 tools/gen_leader_cards_22.py      (standard library only; idempotent)
"""
import json
import math
import random
import struct
import zlib
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
ASSETS = PROJECT / "common" / "src" / "main" / "resources" / "assets" / "tcgshop"
TEX = ASSETS / "textures" / "item" / "leader_cards"
MODELS = ASSETS / "models" / "item"

W, H = 64, 88

# Order = RctGyms.leaders() order = custom_model_data 1..32. (id, name on the card, region, order, type, cap, badge glyph)
LEADERS = [
    ("kanto_brock", "BROCK", "kanto", 1, "rock", 20, "octagon"),
    ("kanto_misty", "MISTY", "kanto", 2, "water", 25, "drop"),
    ("kanto_ltsurge", "LT. SURGE", "kanto", 3, "electric", 35, "star"),
    ("kanto_erika", "ERIKA", "kanto", 4, "grass", 40, "flower"),
    ("kanto_koga", "KOGA", "kanto", 5, "poison", 50, "heart"),
    ("kanto_sabrina", "SABRINA", "kanto", 6, "psychic", 55, "ring"),
    ("kanto_blaine", "BLAINE", "kanto", 7, "fire", 60, "flame"),
    ("kanto_giovanni", "GIOVANNI", "kanto", 8, "ground", 70, "leaf"),
    ("johto_valerio", "VALERIO", "johto", 1, "flying", 20, "wing"),
    ("johto_raffaello", "RAFFAELLO", "johto", 2, "bug", 30, "hive"),
    ("johto_chiara", "CHIARA", "johto", 3, "normal", 35, "diamond"),
    ("johto_angelo", "ANGELO", "johto", 4, "ghost", 45, "cloud"),
    ("johto_furio", "FURIO", "johto", 5, "fighting", 50, "fist"),
    ("johto_jasmine", "JASMINE", "johto", 6, "steel", 60, "gem"),
    ("johto_alfredo", "ALFREDO", "johto", 7, "ice", 65, "snow"),
    ("johto_sandra", "SANDRA", "johto", 8, "dragon", 70, "rising"),
    ("hoenn_petra", "PETRA", "hoenn", 1, "rock", 21, "stone"),
    ("hoenn_rudi", "RUDI", "hoenn", 2, "fighting", 30, "fist"),
    ("hoenn_walter", "WALTER", "hoenn", 3, "electric", 36, "gear"),
    ("hoenn_fiammetta", "FIAMMETTA", "hoenn", 4, "fire", 42, "flame"),
    ("hoenn_norman", "NORMAN", "hoenn", 5, "normal", 50, "balance"),
    ("hoenn_alice", "ALICE", "hoenn", 6, "flying", 56, "wing"),
    ("hoenn_tell", "TELL", "hoenn", 7, "psychic", 62, "eye"),
    ("hoenn_adriano", "ADRIANO", "hoenn", 8, "water", 70, "drop"),
    ("sinnoh_pedro", "PEDRO", "sinnoh", 1, "rock", 30, "hex"),
    ("sinnoh_gardenia", "GARDENIA", "sinnoh", 2, "grass", 36, "tree"),
    ("sinnoh_marzia", "MARZIA", "sinnoh", 3, "fighting", 43, "diamond"),
    ("sinnoh_omar", "OMAR", "sinnoh", 4, "water", 49, "wave"),
    ("sinnoh_fannie", "FANNIE", "sinnoh", 5, "ghost", 55, "ring"),
    ("sinnoh_ferruccio", "FERRUCCIO", "sinnoh", 6, "steel", 60, "hex"),
    ("sinnoh_bianca", "BIANCA", "sinnoh", 7, "ice", 67, "snow"),
    ("sinnoh_corrado", "CORRADO", "sinnoh", 8, "electric", 75, "bolt"),
]

TYPE_COL = {
    "normal": (168, 168, 120), "fire": (240, 128, 48), "water": (104, 144, 240), "grass": (120, 200, 80),
    "electric": (248, 208, 48), "ice": (152, 216, 216), "fighting": (192, 48, 40), "poison": (160, 64, 160),
    "ground": (224, 192, 104), "flying": (168, 144, 240), "psychic": (248, 88, 136), "bug": (168, 184, 32),
    "rock": (184, 160, 56), "ghost": (112, 88, 152), "dragon": (112, 56, 248), "dark": (112, 88, 72),
    "steel": (184, 184, 208), "fairy": (238, 153, 172),
}
REGION_COL = {"kanto": (214, 52, 52), "johto": (214, 170, 40), "hoenn": (46, 160, 96), "sinnoh": (120, 92, 200)}

# id -> skin, hair colour, hair style, outfit, outfit accent, accessory
SKIN_L, SKIN_M, SKIN_T = (250, 214, 182), (232, 186, 146), (196, 140, 98)
LOOK = {
    "kanto_brock": (SKIN_T, (96, 60, 30), "spiky", (214, 120, 40), (70, 120, 60), "squint"),
    "kanto_misty": (SKIN_L, (240, 120, 40), "sidetail", (250, 210, 60), (220, 60, 50), None),
    "kanto_ltsurge": (SKIN_M, (250, 220, 90), "spiky", (100, 120, 60), (60, 70, 40), "tags"),
    "kanto_erika": (SKIN_L, (40, 30, 30), "bob", (90, 150, 80), (240, 200, 90), "headband_r"),
    "kanto_koga": (SKIN_M, (70, 40, 100), "spiky", (40, 40, 80), (140, 60, 140), "scarf"),
    "kanto_sabrina": (SKIN_L, (30, 40, 40), "long", (190, 40, 60), (30, 30, 30), None),
    "kanto_blaine": (SKIN_M, (235, 235, 235), "bald", (240, 240, 240), (220, 80, 40), "shades_mustache"),
    "kanto_giovanni": (SKIN_M, (30, 25, 25), "slick", (200, 110, 50), (60, 40, 30), "tie"),
    "johto_valerio": (SKIN_L, (70, 110, 200), "short", (70, 110, 200), (240, 240, 240), None),
    "johto_raffaello": (SKIN_L, (120, 70, 150), "bob", (90, 150, 80), (230, 220, 180), None),
    "johto_chiara": (SKIN_L, (250, 140, 180), "twin", (245, 245, 245), (250, 140, 180), None),
    "johto_angelo": (SKIN_L, (240, 210, 110), "short", (60, 40, 90), (140, 90, 180), "headband_p"),
    "johto_furio": (SKIN_T, (30, 30, 30), "short", (245, 245, 235), (60, 60, 60), "mustache"),
    "johto_jasmine": (SKIN_L, (120, 70, 40), "twin", (245, 245, 245), (90, 170, 120), None),
    "johto_alfredo": (SKIN_M, (235, 235, 240), "short", (120, 80, 50), (200, 60, 50), "scarf"),
    "johto_sandra": (SKIN_L, (70, 90, 200), "ponytail", (30, 30, 50), (70, 90, 200), "cape"),
    "hoenn_petra": (SKIN_L, (120, 80, 50), "twin", (50, 60, 120), (220, 70, 70), None),
    "hoenn_rudi": (SKIN_T, (40, 50, 110), "wave", (60, 110, 210), (240, 240, 240), "headband_b"),
    "hoenn_walter": (SKIN_M, (240, 240, 240), "bald", (250, 200, 50), (60, 60, 60), "beard"),
    "hoenn_fiammetta": (SKIN_L, (220, 50, 40), "ponytail", (30, 30, 30), (220, 50, 40), None),
    "hoenn_norman": (SKIN_M, (30, 30, 30), "short", (200, 50, 50), (40, 50, 90), None),
    "hoenn_alice": (SKIN_L, (180, 150, 220), "long", (245, 245, 245), (90, 140, 220), None),
    "hoenn_tell": (SKIN_L, (40, 40, 60), "twins", (220, 70, 80), (70, 110, 220), None),
    "hoenn_adriano": (SKIN_L, (80, 180, 190), "short", (245, 245, 245), (130, 80, 170), "hat"),
    "sinnoh_pedro": (SKIN_L, (210, 60, 40), "short", (80, 120, 60), (240, 210, 60), "helmet_glasses"),
    "sinnoh_gardenia": (SKIN_L, (230, 120, 40), "bob", (60, 150, 70), (40, 40, 40), None),
    "sinnoh_marzia": (SKIN_L, (240, 140, 170), "short", (70, 100, 200), (240, 240, 240), None),
    "sinnoh_omar": (SKIN_T, (40, 90, 200), "bald", (250, 200, 50), (40, 90, 200), "mask"),
    "sinnoh_fannie": (SKIN_L, (120, 60, 140), "big", (150, 70, 170), (240, 200, 90), None),
    "sinnoh_ferruccio": (SKIN_M, (110, 70, 40), "short", (140, 100, 60), (230, 210, 120), "headband_lamp"),
    "sinnoh_bianca": (SKIN_L, (100, 60, 40), "twin", (245, 245, 245), (70, 160, 90), "scarf"),
    "sinnoh_corrado": (SKIN_L, (250, 220, 100), "spiky", (60, 90, 170), (30, 30, 40), None),
}

# --------------------------------------------------------------------------------------------- 3x5 pixel font
FONT = {
    "A": "010101111101101", "B": "110101110101110", "C": "011100100100011", "D": "110101101101110",
    "E": "111100110100111", "F": "111100110100100", "G": "011100101101011", "H": "101101111101101",
    "I": "111010010010111", "J": "001001001101010", "K": "101101110101101", "L": "100100100100111",
    "M": "101111111101101", "N": "110101101101101", "O": "010101101101010", "P": "110101110100100",
    "Q": "010101101110011", "R": "110101110101101", "S": "011100010001110", "T": "111010010010010",
    "U": "101101101101111", "V": "101101101101010", "W": "101101111111101", "X": "101101010101101",
    "Y": "101101010010010", "Z": "111001010100111", "0": "111101101101111", "1": "010110010010111",
    "2": "110001010100111", "3": "110001010001110", "4": "101101111001001", "5": "111100110001110",
    "6": "011100111101111", "7": "111001010010010", "8": "111101111101111", "9": "111101111001110",
    "?": "111001010000010", ".": "000000000000010", " ": "000000000000000", "-": "000000111000000",
}


def mix(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c)


class Canvas:
    def __init__(self, w, h, bg=(0, 0, 0, 0)):
        self.w, self.h = w, h
        self.px = [[bg for _ in range(w)] for _ in range(h)]

    def set(self, x, y, c, a=255):
        x, y = int(x), int(y)
        if 0 <= x < self.w and 0 <= y < self.h:
            if len(c) == 4:
                c, a = c[:3], c[3]
            if a >= 255:
                self.px[y][x] = (c[0], c[1], c[2], 255)
            else:
                o = self.px[y][x]
                t = a / 255.0
                self.px[y][x] = (int(o[0] + (c[0] - o[0]) * t), int(o[1] + (c[1] - o[1]) * t),
                                 int(o[2] + (c[2] - o[2]) * t), max(o[3], a))

    def rect(self, x0, y0, x1, y1, c, a=255):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.set(x, y, c, a)

    def ellipse(self, cx, cy, rx, ry, c, a=255, clip=None):
        for y in range(int(cy - ry) - 1, int(cy + ry) + 2):
            for x in range(int(cx - rx) - 1, int(cx + rx) + 2):
                if ((x + 0.5 - cx) / rx) ** 2 + ((y + 0.5 - cy) / ry) ** 2 <= 1.0:
                    if clip is None or clip(x, y):
                        self.set(x, y, c, a)

    def poly(self, pts, c, a=255):
        xs, ys = [p[0] for p in pts], [p[1] for p in pts]
        for y in range(int(min(ys)), int(max(ys)) + 1):
            for x in range(int(min(xs)), int(max(xs)) + 1):
                if inside(pts, x + 0.5, y + 0.5):
                    self.set(x, y, c, a)

    def text(self, s, x, y, c, shadow=None):
        for ch in s:
            g = FONT.get(ch.upper(), FONT[" "])
            for i, bit in enumerate(g):
                if bit == "1":
                    if shadow:
                        self.set(x + i % 3 + 1, y + i // 3 + 1, shadow)
                    self.set(x + i % 3, y + i // 3, c)
            x += 4

    def png(self, path):
        raw = b"".join(b"\x00" + b"".join(bytes(p) for p in row) for row in self.px)

        def chunk(t, d):
            return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)

        data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", self.w, self.h, 8, 6, 0, 0, 0)) \
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)


def inside(pts, x, y):
    n, c = len(pts), False
    j = n - 1
    for i in range(n):
        xi, yi = pts[i]
        xj, yj = pts[j]
        if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi + 1e-9) + xi:
            c = not c
        j = i
    return c


def text_w(s):
    return len(s) * 4 - 1


GOLD_HI, GOLD, GOLD_LO = (255, 236, 150), (232, 183, 48), (150, 104, 20)


def gold_frame(cv):
    for y in range(H):
        for x in range(W):
            d = min(x, y, W - 1 - x, H - 1 - y)
            if d <= 1:
                t = (x + y) / (W + H)
                c = mix(GOLD_HI, GOLD_LO, t) if d == 0 else mix(GOLD, GOLD_HI, 0.5 + 0.5 * math.sin((x - y) * 0.35))
                cv.set(x, y, c)
    # corner rivets
    for (x, y) in ((3, 3), (W - 4, 3), (3, H - 4), (W - 4, H - 4)):
        cv.set(x, y, GOLD_HI)


# --------------------------------------------------------------------------------------------- portrait
def bust(cv, tid, rng, x0, y0, x1, y1, typ):
    skin, hair, style, outfit, accent, acc = LOOK[tid]
    cx = (x0 + x1) // 2 + 0.5
    inside_win = lambda x, y: x0 <= x <= x1 and y0 <= y <= y1
    if style == "twins":  # Tate & Liza: two smaller busts side by side
        for dx, out in ((-9, outfit), (9, accent)):
            mini(cv, cx + dx, y1, skin, hair, out, inside_win)
        return
    hy = y0 + 17  # head centre
    # shoulders / torso
    cv.ellipse(cx, y1 + 6, 17, 14, shade(outfit, 0.8), clip=inside_win)
    cv.ellipse(cx, y1 + 7, 16, 13, outfit, clip=inside_win)
    cv.poly([(cx - 4, y1 - 10), (cx + 4, y1 - 10), (cx, y1 - 3)], accent)  # collar V
    if acc == "cape":
        cv.poly([(cx - 17, y1 - 4), (cx - 11, y1 - 13), (cx - 9, y1 + 1)], shade(accent, 0.7))
        cv.poly([(cx + 17, y1 - 4), (cx + 11, y1 - 13), (cx + 9, y1 + 1)], shade(accent, 0.7))
    if acc == "tie":
        cv.rect(int(cx) - 1, y1 - 9, int(cx), y1 - 1, accent)
    if acc == "tags":
        cv.set(int(cx) - 2, y1 - 6, (210, 210, 220))
        cv.set(int(cx) + 1, y1 - 5, (210, 210, 220))
    # back hair (long styles) behind the head
    if style in ("long", "big"):
        w = 11 if style == "long" else 14
        cv.ellipse(cx, hy + 6, w, 15 if style == "long" else 13, shade(hair, 0.85), clip=inside_win)
    if style == "twin":
        cv.ellipse(cx - 11, hy + 6, 3, 7, shade(hair, 0.9), clip=inside_win)
        cv.ellipse(cx + 11, hy + 6, 3, 7, shade(hair, 0.9), clip=inside_win)
    if style == "ponytail":
        cv.poly([(cx + 6, hy - 6), (cx + 15, hy + 2), (cx + 12, hy + 12), (cx + 7, hy)], shade(hair, 0.9))
    if style == "sidetail":
        cv.ellipse(cx + 10, hy - 4, 4, 5, shade(hair, 0.9))
    # neck + head
    cv.rect(int(cx) - 3, hy + 7, int(cx) + 2, hy + 11, shade(skin, 0.85))
    cv.ellipse(cx, hy, 8, 9, skin)
    cv.ellipse(cx - 7.5, hy + 1, 1.6, 2.2, shade(skin, 0.9))  # ears
    cv.ellipse(cx + 7.5, hy + 1, 1.6, 2.2, shade(skin, 0.9))
    # front hair
    hd = shade(hair, 0.75)
    if style in ("short", "spiky", "bob", "long", "twin", "ponytail", "sidetail", "wave", "big"):
        cv.ellipse(cx, hy - 4, 8.6, 6, hair, clip=lambda x, y: y <= hy - 3 + (2 if style in ("bob", "long", "big") and abs(x - cx) > 5 else 0))
        cv.rect(int(cx) - 8, hy - 3, int(cx) - 7, hy + (4 if style in ("bob", "long", "big", "twin") else 0), hair)
        cv.rect(int(cx) + 7, hy - 3, int(cx) + 8, hy + (4 if style in ("bob", "long", "big", "twin") else 0), hair)
        for x in range(int(cx) - 6, int(cx) + 7, 3):  # fringe strands
            cv.set(x, hy - 3, hd)
    if style == "spiky":
        for k in range(-2, 3):
            bx = cx + k * 4
            cv.poly([(bx - 2.5, hy - 7), (bx + 2.5, hy - 7), (bx + k * 1.5, hy - 13 + abs(k))], hair)
    if style == "wave":
        cv.poly([(cx - 8, hy - 7), (cx + 9, hy - 9), (cx + 13, hy - 4), (cx + 4, hy - 5)], hair)
    if style == "slick":
        cv.ellipse(cx, hy - 5, 8.4, 5, hair, clip=lambda x, y: y <= hy - 3)
        for x in range(int(cx) - 6, int(cx) + 7, 2):
            cv.set(x, hy - 6, hd)
    if style == "bald":
        cv.set(int(cx) - 3, hy - 6, mix(skin, (255, 255, 255), 0.5))
        cv.set(int(cx) - 2, hy - 7, mix(skin, (255, 255, 255), 0.5))
        cv.rect(int(cx) - 8, hy - 2, int(cx) - 7, hy + 2, hair)
        cv.rect(int(cx) + 7, hy - 2, int(cx) + 8, hy + 2, hair)
    if style == "big":
        cv.ellipse(cx, hy - 8, 11, 6, hair, clip=lambda x, y: y <= hy - 5)
    # eyes / mouth
    ey = hy + 1
    if acc == "squint":
        cv.rect(int(cx) - 5, ey, int(cx) - 3, ey, (40, 30, 30))
        cv.rect(int(cx) + 2, ey, int(cx) + 4, ey, (40, 30, 30))
    else:
        for ex in (int(cx) - 4, int(cx) + 3):
            cv.set(ex, ey, (30, 30, 40))
            cv.set(ex, ey - 1, (30, 30, 40))
            cv.set(ex + 1, ey - 1, (255, 255, 255))
    cv.rect(int(cx) - 1, hy + 5, int(cx), hy + 5, shade(skin, 0.6))
    # accessories
    if acc in ("shades_mustache",):
        cv.rect(int(cx) - 6, ey - 1, int(cx) + 5, ey, (20, 20, 25))
        cv.set(int(cx) - 5, ey - 1, (90, 90, 110))
        cv.set(int(cx) + 2, ey - 1, (90, 90, 110))
    if acc in ("shades_mustache", "mustache"):
        cv.rect(int(cx) - 3, hy + 4, int(cx) + 2, hy + 4, hair if acc == "mustache" else (235, 235, 235))
        cv.set(int(cx) - 4, hy + 5, hair if acc == "mustache" else (235, 235, 235))
        cv.set(int(cx) + 3, hy + 5, hair if acc == "mustache" else (235, 235, 235))
    if acc == "beard":
        cv.ellipse(cx, hy + 6, 6, 4, (240, 240, 240), clip=lambda x, y: y >= hy + 4)
    if acc in ("headband_r", "headband_p", "headband_b", "headband_lamp"):
        col = {"headband_r": (220, 50, 60), "headband_p": (130, 70, 170), "headband_b": (40, 60, 160),
               "headband_lamp": (90, 60, 40)}[acc]
        cv.rect(int(cx) - 8, hy - 4, int(cx) + 8, hy - 3, col)
        if acc == "headband_lamp":
            cv.rect(int(cx) - 1, hy - 6, int(cx), hy - 4, (250, 230, 120))
    if acc == "hat":
        cv.rect(int(cx) - 10, hy - 6, int(cx) + 10, hy - 5, (245, 245, 245))
        cv.ellipse(cx, hy - 8, 7, 4, (245, 245, 245), clip=lambda x, y: y <= hy - 6)
        cv.rect(int(cx) - 7, hy - 7, int(cx) + 7, hy - 7, accent)
    if acc == "helmet_glasses":
        cv.ellipse(cx, hy - 5, 9.5, 6, (240, 200, 60), clip=lambda x, y: y <= hy - 3)
        cv.rect(int(cx) - 1, hy - 10, int(cx), hy - 8, (255, 255, 200))
        for ex in (int(cx) - 5, int(cx) + 2):
            cv.rect(ex, ey - 2, ex + 2, ey + 1, (60, 60, 70))
            cv.rect(ex + 1, ey - 1, ex + 1, ey, (180, 220, 240))
    if acc == "mask":
        cv.rect(int(cx) - 8, ey - 2, int(cx) + 8, ey + 1, accent)
        for ex in (int(cx) - 4, int(cx) + 3):
            cv.set(ex, ey - 1, (255, 255, 255))
            cv.set(ex, ey, (20, 20, 30))
    if acc == "scarf":
        cv.rect(int(cx) - 6, hy + 9, int(cx) + 5, hy + 11, accent)
        cv.rect(int(cx) + 3, hy + 11, int(cx) + 5, hy + 15, shade(accent, 0.8))


def mini(cv, cx, ybot, skin, hair, outfit, clip):
    hy = ybot - 16
    cv.ellipse(cx, ybot + 4, 9, 9, outfit, clip=clip)
    cv.ellipse(cx, hy, 6, 7, skin)
    cv.ellipse(cx, hy - 3, 6.5, 4.5, hair, clip=lambda x, y: y <= hy - 2)
    cv.rect(int(cx) - 6, hy - 2, int(cx) - 5, hy + 3, hair)
    cv.rect(int(cx) + 5, hy - 2, int(cx) + 6, hy + 3, hair)
    for ex in (int(cx) - 3, int(cx) + 2):
        cv.set(ex, hy + 1, (30, 30, 40))
        cv.set(ex, hy, (30, 30, 40))
    cv.set(int(cx), hy + 4, shade(skin, 0.6))


# --------------------------------------------------------------------------------------------- badge glyphs
def glyph(cv, kind, cx, cy, col):
    hi, lo = mix(col, (255, 255, 255), 0.5), shade(col, 0.6)
    r = 4.5
    def reg(n, rad, rot=0.0):
        return [(cx + rad * math.cos(rot + 2 * math.pi * i / n), cy + rad * math.sin(rot + 2 * math.pi * i / n)) for i in range(n)]
    if kind == "octagon":
        cv.poly(reg(8, r, math.pi / 8), col)
        cv.poly(reg(8, r - 2, math.pi / 8), hi)
    elif kind in ("drop", "rain"):
        cv.ellipse(cx, cy + 1.5, 3.2, 3.2, col)
        cv.poly([(cx - 2.6, cy + 0.5), (cx + 2.6, cy + 0.5), (cx, cy - 4.8)], col)
        cv.set(int(cx) - 1, int(cy), hi)
    elif kind == "star":
        pts = []
        for i in range(10):
            rad = r if i % 2 == 0 else r * 0.45
            a = -math.pi / 2 + i * math.pi / 5
            pts.append((cx + rad * math.cos(a), cy + rad * math.sin(a)))
        cv.poly(pts, col)
    elif kind == "flower":
        for i in range(5):
            a = -math.pi / 2 + i * 2 * math.pi / 5
            cv.ellipse(cx + 2.6 * math.cos(a), cy + 2.6 * math.sin(a), 1.9, 1.9, col)
        cv.ellipse(cx, cy, 1.5, 1.5, (250, 230, 120))
    elif kind == "heart":
        cv.ellipse(cx - 1.8, cy - 1, 2.3, 2.3, col)
        cv.ellipse(cx + 1.8, cy - 1, 2.3, 2.3, col)
        cv.poly([(cx - 4.1, cy - 0.5), (cx + 4.1, cy - 0.5), (cx, cy + 4.2)], col)
    elif kind == "ring":
        cv.ellipse(cx, cy, r, r, col)
        cv.ellipse(cx, cy, r - 2, r - 2, lo)
        cv.ellipse(cx, cy, 1.2, 1.2, hi)
    elif kind == "flame":
        cv.poly([(cx - 3.5, cy + 4), (cx + 3.5, cy + 4), (cx + 3, cy - 1), (cx + 1, cy + 1), (cx, cy - 5), (cx - 2, cy - 1), (cx - 3, cy)], col)
        cv.poly([(cx - 1.5, cy + 4), (cx + 1.5, cy + 4), (cx, cy)], (255, 230, 120))
    elif kind == "leaf":
        cv.ellipse(cx, cy, 2.6, r, col)
        cv.rect(int(cx), int(cy - 4), int(cx), int(cy + 4), lo)
    elif kind == "wing":
        cv.poly([(cx - 4.5, cy + 3), (cx + 4.5, cy - 4), (cx + 3, cy + 1), (cx + 4, cy + 2), (cx + 1, cy + 3.5)], col)
        cv.set(int(cx) + 1, int(cy) - 1, hi)
    elif kind == "hive":
        cv.poly(reg(6, r), col)
        cv.poly(reg(6, 2.2), lo)
    elif kind == "diamond":
        cv.poly([(cx, cy - r), (cx + 3.5, cy), (cx, cy + r), (cx - 3.5, cy)], col)
        cv.poly([(cx, cy - 2), (cx + 1.5, cy), (cx, cy + 2), (cx - 1.5, cy)], hi)
    elif kind == "cloud":
        for dx, dy, rr in ((-2, 0.5, 2.5), (1.5, -0.5, 3), (3, 1.5, 2)):
            cv.ellipse(cx + dx, cy + dy, rr, rr, col)
        cv.rect(int(cx) - 4, int(cy) + 1, int(cx) + 4, int(cy) + 3, col)
    elif kind == "fist":
        cv.rect(int(cx) - 3, int(cy) - 3, int(cx) + 3, int(cy) + 3, col)
        for k in range(3):
            cv.set(int(cx) - 2 + k * 2, int(cy) - 1, lo)
        cv.rect(int(cx) - 4, int(cy), int(cx) - 3, int(cy) + 2, hi)
    elif kind == "gem":
        cv.poly([(cx - 4, cy - 1), (cx - 2, cy - 4), (cx + 2, cy - 4), (cx + 4, cy - 1), (cx, cy + 4.5)], col)
        cv.poly([(cx - 2, cy - 1), (cx, cy - 3), (cx + 2, cy - 1), (cx, cy + 2)], hi)
    elif kind == "snow":
        for a in range(3):
            ang = a * math.pi / 3
            for t in range(-4, 5):
                cv.set(int(round(cx + t * math.cos(ang))), int(round(cy + t * math.sin(ang))), col)
        cv.set(int(cx), int(cy), hi)
    elif kind == "rising":
        cv.poly([(cx - 4.5, cy + 4), (cx + 4.5, cy + 4), (cx, cy - 4.5)], col)
        cv.poly([(cx - 2, cy + 4), (cx + 2, cy + 4), (cx, cy - 0.5)], lo)
    elif kind == "stone":
        cv.rect(int(cx) - 4, int(cy) - 3, int(cx) + 4, int(cy) + 3, col)
        cv.rect(int(cx) - 3, int(cy) - 2, int(cx) + 1, int(cy) - 2, hi)
    elif kind == "gear":
        for i in range(8):
            a = i * math.pi / 4
            cv.rect(int(round(cx + 4 * math.cos(a))) - 0, int(round(cy + 4 * math.sin(a))) - 0,
                    int(round(cx + 4 * math.cos(a))), int(round(cy + 4 * math.sin(a))), col)
        cv.ellipse(cx, cy, 3.4, 3.4, col)
        cv.ellipse(cx, cy, 1.3, 1.3, lo)
    elif kind == "balance":
        cv.rect(int(cx) - 4, int(cy) - 3, int(cx) + 4, int(cy) - 3, col)
        cv.rect(int(cx), int(cy) - 4, int(cx), int(cy) + 3, col)
        cv.ellipse(cx - 3.5, cy + 0.5, 1.8, 1.4, col)
        cv.ellipse(cx + 3.5, cy + 0.5, 1.8, 1.4, col)
        cv.rect(int(cx) - 2, int(cy) + 4, int(cx) + 2, int(cy) + 4, col)
    elif kind == "eye":
        cv.ellipse(cx, cy, r, 2.8, col)
        cv.ellipse(cx, cy, 1.8, 1.8, lo)
        cv.set(int(cx), int(cy) - 1, (255, 255, 255))
    elif kind == "hex":
        cv.poly(reg(6, r, math.pi / 6), col)
        cv.poly(reg(6, 2.3, math.pi / 6), hi)
    elif kind == "tree":
        cv.poly([(cx - 4, cy + 2), (cx + 4, cy + 2), (cx, cy - 4.5)], col)
        cv.rect(int(cx) - 1, int(cy) + 2, int(cx), int(cy) + 4, (120, 80, 40))
    elif kind == "wave":
        for x in range(-4, 5):
            y = int(round(cy + 1.6 * math.sin(x * 0.9)))
            cv.set(int(cx) + x, y, col)
            cv.set(int(cx) + x, y + 1, col)
            cv.set(int(cx) + x, y + 3, lo)
    elif kind == "bolt":
        cv.poly([(cx + 1, cy - 5), (cx - 3, cy + 1), (cx, cy + 1), (cx - 1, cy + 5), (cx + 3, cy - 1), (cx, cy - 1)], col)
    else:
        cv.ellipse(cx, cy, r, r, col)


# --------------------------------------------------------------------------------------------- the card
def front(tid, name, region, order, typ, cap, badge):
    rng = random.Random("leader:" + tid)
    tc = TYPE_COL[typ]
    cv = Canvas(W, H, (0, 0, 0, 255))
    # card body: dark type-tinted gradient
    for y in range(H):
        for x in range(W):
            cv.set(x, y, mix(shade(tc, 0.55), shade(tc, 0.22), y / H))
    gold_frame(cv)
    # name plate
    cv.rect(3, 3, W - 4, 11, (20, 20, 28))
    cv.rect(3, 11, W - 4, 11, GOLD_LO)
    cv.text(name, (W - text_w(name)) // 2, 5, (255, 255, 255), shadow=(60, 60, 70))
    # portrait window: sunburst in the type colour
    x0, y0, x1, y1 = 4, 13, W - 5, 53
    cx, cy = (x0 + x1) / 2, y0 + 18
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            a = math.atan2(y - cy, x - cx)
            ray = (int((a + math.pi) / (math.pi / 8)) % 2) == 0
            d = math.hypot(x - cx, y - cy) / 40.0
            base = mix(mix(tc, (255, 255, 255), 0.45), tc, d)
            cv.set(x, y, mix(base, (255, 255, 255), 0.12) if ray else base)
    for _ in range(14):  # foil sparkles
        sx, sy = rng.randint(x0 + 1, x1 - 1), rng.randint(y0 + 1, y0 + 20)
        cv.set(sx, sy, (255, 255, 255), 200)
    bust(cv, tid, rng, x0, y0, x1, y1, typ)
    # window bevel
    for x in range(x0 - 1, x1 + 2):
        cv.set(x, y0 - 1, GOLD_LO)
        cv.set(x, y1 + 1, GOLD_HI)
    for y in range(y0 - 1, y1 + 2):
        cv.set(x0 - 1, y, GOLD_LO)
        cv.set(x1 + 1, y, GOLD_HI)
    # HARD MODE foil strip
    for y in range(55, 63):
        for x in range(3, W - 3):
            hue = (x * 9 + y * 5) % 360
            r, g, b = hsv(hue / 360.0, 0.45, 1.0)
            cv.set(x, y, (r, g, b))
    cv.text("HARD MODE", (W - text_w("HARD MODE")) // 2, 57, (40, 20, 50), shadow=(255, 255, 255))
    # info row: region crest, level, badge glyph
    rc = REGION_COL[region]
    cv.ellipse(10.5, 69.5, 6, 6, shade(rc, 0.6))
    cv.ellipse(10.5, 69.5, 5, 5, rc)
    cv.text(region[0].upper(), 9, 67, (255, 255, 255))
    lv = "LV%d" % cap
    cv.text(lv, (W - text_w(lv)) // 2, 67, (255, 236, 150), shadow=(30, 20, 10))
    cv.ellipse(W - 11.5, 69.5, 6.5, 6.5, (30, 30, 40))
    cv.ellipse(W - 11.5, 69.5, 5.5, 5.5, (60, 60, 75))
    glyph(cv, badge, W - 11.5, 69.5, mix(tc, (255, 255, 255), 0.25))
    # type plate + one pip per gym order
    cv.rect(3, 76, W - 4, 85, (20, 20, 28))
    t = typ.upper()
    cv.text(t, (W - text_w(t)) // 2, 77, mix(tc, (255, 255, 255), 0.35))
    for i in range(8):  # one pip per gym order (1..8), centred under the type name
        px = (W - 31) // 2 + i * 4
        col = GOLD if i < order else (70, 70, 80)
        cv.rect(px, 83, px + 2, 84, col)
    return cv


def hsv(h, s, v):
    i = int(h * 6) % 6
    f = h * 6 - int(h * 6)
    p, q, t = v * (1 - s), v * (1 - f * s), v * (1 - (1 - f) * s)
    r, g, b = [(v, t, p), (q, v, p), (p, v, t), (p, q, v), (t, p, v), (v, p, q)][i]
    return int(r * 255), int(g * 255), int(b * 255)


def back():
    cv = Canvas(W, H, (0, 0, 0, 255))
    for y in range(H):
        for x in range(W):
            diag = ((x + y) // 4) % 2 == 0
            base = mix((24, 30, 64), (10, 12, 30), y / H)
            cv.set(x, y, mix(base, (40, 50, 100), 0.35) if diag else base)
    gold_frame(cv)
    cx, cy = W / 2, H / 2 - 4
    pts = [(cx + 17 * math.cos(math.pi / 8 + i * math.pi / 4), cy + 17 * math.sin(math.pi / 8 + i * math.pi / 4)) for i in range(8)]
    cv.poly(pts, GOLD_LO)
    pts = [(cx + 15 * math.cos(math.pi / 8 + i * math.pi / 4), cy + 15 * math.sin(math.pi / 8 + i * math.pi / 4)) for i in range(8)]
    cv.poly(pts, GOLD)
    pts = [(cx + 11 * math.cos(math.pi / 8 + i * math.pi / 4), cy + 11 * math.sin(math.pi / 8 + i * math.pi / 4)) for i in range(8)]
    cv.poly(pts, (30, 36, 80))
    glyph(cv, "star", cx, cy, GOLD_HI)
    cv.text("GYM", (W - text_w("GYM")) // 2, cy + 20, GOLD_HI, shadow=(10, 10, 20))
    cv.text("LEADER", (W - text_w("LEADER")) // 2, cy + 27, GOLD_HI, shadow=(10, 10, 20))
    cv.text("HARD MODE", (W - text_w("HARD MODE")) // 2, 8, (200, 200, 230))
    return cv


def blank():
    cv = Canvas(W, H, (0, 0, 0, 255))
    for y in range(H):
        for x in range(W):
            cv.set(x, y, mix((90, 90, 100), (40, 40, 50), y / H))
    gold_frame(cv)
    cv.rect(4, 13, W - 5, 53, (120, 120, 135))
    cv.text("?", (W - 3) // 2, 30, (255, 255, 255))
    cv.text("GYM LEADER", (W - text_w("GYM LEADER")) // 2, 5, (255, 255, 255))
    return cv


# --------------------------------------------------------------------------------------------- models
def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=1) + "\n", encoding="utf-8", newline="\n")


# card = 64:88 -> 10.18 x 14 model px; 0.5 px thick around z = 8
X0, X1, Y0, Y1, Z0, Z1 = 2.91, 13.09, 1.0, 15.0, 7.75, 8.25
DISPLAY = {
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 1], "scale": [0.55, 0.55, 0.55]},
    "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
    "fixed": {"rotation": [0, 180, 0], "scale": [1, 1, 1]},
    "gui": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
}


def base_model():
    edge = {"uv": [0, 0, 1, 1], "texture": "#back"}
    return {
        "gui_light": "front",
        "textures": {"front": "tcgshop:item/leader_cards/leader_card_blank", "back": "tcgshop:item/leader_cards/leader_card_back",
                     "particle": "tcgshop:item/leader_cards/leader_card_back"},
        "elements": [{
            "from": [X0, Y0, Z0], "to": [X1, Y1, Z1],
            "faces": {
                "south": {"uv": [0, 0, 16, 16], "texture": "#front"},
                "north": {"uv": [0, 0, 16, 16], "texture": "#back"},
                "east": edge, "west": edge, "up": edge, "down": edge,
            },
        }],
        "display": DISPLAY,
    }


def main():
    for tid, name, region, order, typ, cap, badge in LEADERS:
        front(tid, name, region, order, typ, cap, badge).png(TEX / (tid + ".png"))
        write_json(MODELS / "leader_cards" / (tid + ".json"),
                   {"parent": "tcgshop:item/gym_leader_card_base",
                    "textures": {"front": "tcgshop:item/leader_cards/" + tid}})
    back().png(TEX / "leader_card_back.png")
    blank().png(TEX / "leader_card_blank.png")
    write_json(MODELS / "gym_leader_card_base.json", base_model())
    write_json(MODELS / "gym_leader_card.json", {
        "parent": "tcgshop:item/gym_leader_card_base",
        "overrides": [{"predicate": {"custom_model_data": i + 1}, "model": "tcgshop:item/leader_cards/" + l[0]}
                      for i, l in enumerate(LEADERS)],
    })
    print("wrote", len(LEADERS), "leader cards + back + blank + models")


if __name__ == "__main__":
    main()
