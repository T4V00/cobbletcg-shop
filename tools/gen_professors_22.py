#!/usr/bin/env python3
"""
2.2.0 professor video calls (part "calls"): original pixel art for the call screen.

  * textures/gui/calls/prof_<id>.png   576 x 96: 6 frames of 96 x 96 (neutral, talk A, talk B, blink, smile, thinking)
                                        for oak / elm / birch / rowan. Our own stylization drawn from primitives here
                                        (lab coat, hair colour/shape, age cues, glasses, beard, moustache); nothing is
                                        traced from or copied out of official art.
  * textures/gui/calls/lab_<id>.png    192 x 108: an original lab background per region (window, shelves, monitors,
                                        desk), each in the region's palette.
  * textures/gui/calls/frame.png       32 x 32: the device bezel, drawn 9-sliced (10 px borders).
  * textures/gui/calls/scanlines.png   192 x 108: scanline + vignette overlay of the video feed.
  * textures/gui/calls/icons.png       128 x 16: 8 glyphs (answer, decline, mic, mic off, camera, camera off,
                                        vibrating phone, signal bars).

Usage:  python -I -X utf8 tools/gen_professors_22.py      (standard library only; deterministic; idempotent)
"""
import math
import random
import struct
import zlib
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
OUT = PROJECT / "common" / "src" / "main" / "resources" / "assets" / "tcgshop" / "textures" / "gui" / "calls"


# ============================================================================================ PNG + canvas

def write_png(path, w, h, px):
    path.parent.mkdir(parents=True, exist_ok=True)
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        for x in range(w):
            raw.extend(px[y * w + x])

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    out = b"\x89PNG\r\n\x1a\n"
    out += chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
    out += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    out += chunk(b"IEND", b"")
    path.write_bytes(out)


def hexc(s, a=255):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), a)


def mix(c1, c2, t):
    t = max(0.0, min(1.0, t))
    return tuple(int(round(c1[i] + (c2[i] - c1[i]) * t)) for i in range(4))


def shade(c, f):
    """f < 1 darker, f > 1 lighter (towards white)."""
    if f <= 1:
        return (int(c[0] * f), int(c[1] * f), int(c[2] * f), c[3])
    t = f - 1
    return (int(c[0] + (255 - c[0]) * t), int(c[1] + (255 - c[1]) * t), int(c[2] + (255 - c[2]) * t), c[3])


class Canvas:
    def __init__(self, w, h, fill=(0, 0, 0, 0)):
        self.w, self.h = w, h
        self.px = [fill] * (w * h)

    def get(self, x, y):
        if 0 <= x < self.w and 0 <= y < self.h:
            return self.px[y * self.w + x]
        return (0, 0, 0, 0)

    def set(self, x, y, c):
        x, y = int(x), int(y)
        if not (0 <= x < self.w and 0 <= y < self.h) or c[3] == 0:
            return
        if c[3] >= 255:
            self.px[y * self.w + x] = c
            return
        d = self.px[y * self.w + x]
        a = c[3] / 255.0
        da = d[3] / 255.0
        oa = a + da * (1 - a)
        if oa <= 0:
            return
        r = tuple(int(round((c[i] * a + d[i] * da * (1 - a)) / oa)) for i in range(3))
        self.px[y * self.w + x] = (r[0], r[1], r[2], int(round(oa * 255)))

    def rect(self, x0, y0, x1, y1, c):
        for y in range(int(y0), int(y1)):
            for x in range(int(x0), int(x1)):
                self.set(x, y, c)

    def vgrad(self, x0, y0, x1, y1, c0, c1):
        hh = max(1, y1 - y0 - 1)
        for y in range(y0, y1):
            c = mix(c0, c1, (y - y0) / hh)
            for x in range(x0, x1):
                self.set(x, y, c)

    def ellipse(self, cx, cy, rx, ry, c, mask=None):
        for y in range(int(cy - ry - 1), int(cy + ry + 2)):
            for x in range(int(cx - rx - 1), int(cx + rx + 2)):
                dx = (x + 0.5 - cx) / rx
                dy = (y + 0.5 - cy) / ry
                if dx * dx + dy * dy <= 1.0 and (mask is None or mask(x, y)):
                    self.set(x, y, c)

    def poly(self, pts, c, mask=None):
        ys = [p[1] for p in pts]
        for y in range(int(min(ys)), int(max(ys)) + 1):
            yc = y + 0.5
            xs = []
            n = len(pts)
            for i in range(n):
                (x0, y0), (x1, y1) = pts[i], pts[(i + 1) % n]
                if (y0 <= yc < y1) or (y1 <= yc < y0):
                    xs.append(x0 + (yc - y0) * (x1 - x0) / (y1 - y0))
            xs.sort()
            for i in range(0, len(xs) - 1, 2):
                for x in range(int(math.ceil(xs[i] - 0.5)), int(math.floor(xs[i + 1] - 0.5)) + 1):
                    if mask is None or mask(x, y):
                        self.set(x, y, c)

    def line(self, x0, y0, x1, y1, c):
        n = int(max(abs(x1 - x0), abs(y1 - y0))) + 1
        for i in range(n + 1):
            t = i / max(1, n)
            self.set(round(x0 + (x1 - x0) * t), round(y0 + (y1 - y0) * t), c)

    def blit(self, other, ox, oy):
        for y in range(other.h):
            for x in range(other.w):
                self.set(ox + x, oy + y, other.px[y * other.w + x])

    def outline(self, c, src_alpha=128):
        """Dark 1 px outline around every opaque area (drawn into transparent neighbours)."""
        add = []
        for y in range(self.h):
            for x in range(self.w):
                if self.px[y * self.w + x][3] >= src_alpha:
                    continue
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    if self.get(x + dx, y + dy)[3] >= src_alpha:
                        add.append((x, y))
                        break
        for x, y in add:
            self.set(x, y, c)


# ============================================================================================ professors

PROFS = {
    # an older professor: swept-back grey hair, tan skin, a wine-red shirt under the coat
    "oak": dict(skin="E8B48A", hair="9EA3A8", hair_hi="CDD1D5", brow="7E8388", shirt="A3392F", tie=None,
                eye="3A2A20", style="swept", age=2, glasses=False, beard=False, stache=False),
    # a young researcher: messy brown hair, round glasses, a green shirt
    "elm": dict(skin="F2C9A0", hair="6B4226", hair_hi="94603A", brow="5A361E", shirt="3E8E5A", tie=None,
                eye="2E3A55", style="messy", age=0, glasses=True, beard=False, stache=False),
    # a field researcher: curly dark-brown hair and full beard, tanned, a blue shirt
    "birch": dict(skin="D49A6A", hair="4A2E1C", hair_hi="6E4630", brow="3E2616", shirt="3D6FB0", tie=None,
                  eye="2A1C14", style="curly", age=1, glasses=False, beard=True, stache=False),
    # a senior scholar: white slicked hair, a big white moustache, stern brows, a vest and tie
    "rowan": dict(skin="E9BE98", hair="E6E6E6", hair_hi="FFFFFF", brow="CFCFCF", shirt="4A3A30", tie="7A1F2A",
                  eye="2A2A2A", style="slick", age=3, glasses=False, beard=False, stache=True),
}

OUTLINE = hexc("2A2030")
COAT = hexc("EEF1F4")
COAT_SH = hexc("C3CAD6")
COAT_DK = hexc("9AA3B3")

NEUTRAL, TALK_A, TALK_B, BLINK, SMILE, THINK = range(6)


def draw_prof(pid, frame):
    p = PROFS[pid]
    skin = hexc(p["skin"])
    skin_sh = shade(skin, 0.82)
    skin_dk = shade(skin, 0.66)
    hair = hexc(p["hair"])
    hair_hi = hexc(p["hair_hi"])
    hair_sh = shade(hair, 0.75)
    shirt = hexc(p["shirt"])
    cv = Canvas(96, 96)

    # ---- body: lab coat shoulders (a rounded trapezoid), lapels, shirt, tie
    body = Canvas(96, 96)
    body.poly([(14, 96), (18, 76), (28, 68), (40, 65), (56, 65), (68, 68), (78, 76), (82, 96)], COAT)
    body.ellipse(24, 80, 12, 12, COAT)
    body.ellipse(72, 80, 12, 12, COAT)
    # side shading of the coat
    body.poly([(14, 96), (18, 76), (24, 70), (22, 96)], COAT_SH)
    body.poly([(82, 96), (78, 76), (72, 70), (74, 96)], COAT_SH)
    # shirt V and lapels
    body.poly([(40, 65), (56, 65), (52, 96), (44, 96)], shirt)
    body.poly([(40, 65), (48, 82), (44, 96), (36, 96), (34, 72)], COAT_SH)
    body.poly([(56, 65), (48, 82), (52, 96), (60, 96), (62, 72)], COAT_SH)
    body.line(40, 66, 47, 81, COAT_DK)
    body.line(56, 66, 49, 81, COAT_DK)
    # collar of the shirt
    body.poly([(41, 64), (48, 70), (44, 72)], shade(shirt, 1.25))
    body.poly([(55, 64), (48, 70), (52, 72)], shade(shirt, 1.25))
    if p["tie"]:
        tie = hexc(p["tie"])
        body.poly([(46, 70), (50, 70), (49, 73), (47, 73)], tie)
        body.poly([(47, 73), (49, 73), (51, 90), (48, 94), (45, 90)], tie)
        body.line(48, 74, 48, 90, shade(tie, 0.8))
    # coat pocket + pen (a little detail on the left breast)
    body.rect(26, 84, 35, 85, COAT_DK)
    body.rect(29, 80, 30, 85, hexc("3B6FD6"))
    body.rect(31, 81, 32, 85, hexc("D64B3B"))
    body.outline(OUTLINE)
    cv.blit(body, 0, 0)

    # ---- neck
    cv.rect(41, 54, 56, 67, skin_sh)
    cv.rect(41, 64, 56, 67, skin_dk)

    # ---- back hair (behind the head)
    style = p["style"]
    head = Canvas(96, 96)
    if style == "curly":
        for (x, y, r) in ((30, 28, 8), (36, 18, 9), (48, 14, 10), (60, 18, 9), (66, 28, 8), (28, 40, 7), (68, 40, 7)):
            head.ellipse(x, y, r, r, hair)
    elif style == "messy":
        head.ellipse(48, 30, 21, 21, hair)
    elif style == "swept":
        head.ellipse(49, 30, 20, 19, hair)
    else:  # slick
        head.ellipse(48, 31, 19, 19, hair)

    # ---- ears and face
    head.ellipse(30, 41, 3.5, 5, skin)
    head.ellipse(66, 41, 3.5, 5, skin)
    head.ellipse(30, 41, 1.5, 3, skin_sh)
    head.ellipse(66, 41, 1.5, 3, skin_sh)
    head.ellipse(48, 39, 17, 20, skin)
    # jaw shadow and cheek light
    head.ellipse(48, 52, 13, 6, skin_sh, mask=lambda x, y: y >= 53)
    head.ellipse(40, 36, 6, 5, shade(skin, 1.08))

    # ---- front hair
    if style == "swept":  # grey hair combed back with spiky ends to the right; a high hairline
        head.poly([(30, 34), (32, 22), (40, 15), (52, 13), (62, 16), (68, 24), (67, 33), (63, 26), (55, 22),
                   (44, 22), (36, 27)], hair)
        head.poly([(58, 15), (70, 12), (66, 20)], hair)
        head.poly([(64, 19), (73, 19), (68, 26)], hair)
        head.line(38, 22, 52, 17, hair_hi)
        head.line(42, 25, 58, 19, hair_hi)
        head.line(34, 30, 38, 24, hair_sh)
    elif style == "messy":  # a brown mop with a fringe of uneven locks
        head.poly([(29, 38), (30, 24), (38, 15), (50, 12), (61, 15), (67, 24), (67, 38), (63, 30), (60, 27),
                   (57, 31), (53, 26), (49, 31), (45, 26), (41, 31), (37, 27), (33, 33)], hair)
        head.poly([(46, 12), (50, 6), (52, 13)], hair)
        head.poly([(54, 13), (60, 9), (59, 16)], hair)
        head.line(36, 20, 46, 15, hair_hi)
        head.line(52, 16, 60, 20, hair_hi)
        head.line(44, 25, 45, 28, hair_sh)
        head.line(56, 25, 57, 29, hair_sh)
    elif style == "curly":  # curls on top, a fringe of curls over the forehead
        for (x, y, r) in ((36, 22, 5), (43, 19, 5), (50, 18, 5), (57, 20, 5), (62, 25, 4.5), (33, 28, 4.5)):
            head.ellipse(x, y, r, r, hair)
            head.ellipse(x - 1, y - 1, r * 0.45, r * 0.45, hair_hi)
    else:  # slick: white hair combed straight back, a clean side line, high forehead
        head.poly([(30, 36), (31, 24), (39, 16), (50, 13), (60, 16), (66, 24), (66, 36), (63, 27), (52, 21),
                   (40, 22), (34, 28)], hair)
        head.line(40, 18, 58, 18, shade(hair, 0.85))
        head.line(36, 22, 50, 16, hair_hi)
        head.line(54, 19, 63, 25, shade(hair, 0.85))

    # ---- age cues: forehead lines, cheek lines
    if p["age"] >= 2:
        head.line(42, 29, 54, 29, skin_sh)
        if p["age"] >= 3:
            head.line(43, 31, 53, 31, skin_sh)
        head.line(37, 48, 38, 51, skin_sh)
        head.line(59, 48, 58, 51, skin_sh)

    # ---- beard (Birch): a full beard along the jaw, the mouth area left open
    if p["beard"]:
        beard = hexc(p["hair"])
        head.ellipse(48, 51, 16, 10, beard, mask=lambda x, y: y >= 45)
        head.ellipse(48, 50, 6, 3.5, skin)  # the mouth area
        head.poly([(32, 40), (35, 40), (35, 50), (32, 48)], beard)
        head.poly([(64, 40), (61, 40), (61, 50), (64, 48)], beard)
        head.line(40, 56, 44, 58, hair_hi)
        head.line(52, 58, 56, 56, hair_hi)

    head.outline(OUTLINE)
    cv.blit(head, 0, 0)

    # ---- face features (drawn after the outline so they stay crisp)
    eye_c = hexc(p["eye"])
    brow = hexc(p["brow"])
    ex = (41, 55)
    ey = 40
    look = (1, -1) if frame == THINK else (0, 0)
    for i, x in enumerate(ex):
        if frame == BLINK:
            cv.line(x - 2, ey + 1, x + 2, ey + 1, OUTLINE)
            cv.set(x - 3, ey, OUTLINE)
            cv.set(x + 3, ey, OUTLINE)
        elif frame == SMILE:
            cv.line(x - 2, ey, x + 2, ey, OUTLINE)
            cv.set(x - 3, ey + 1, OUTLINE)
            cv.set(x + 3, ey + 1, OUTLINE)
        else:
            cv.rect(x - 3, ey - 1, x + 3, ey + 3, hexc("FFFFFF"))
            cv.rect(x - 1 + look[0], ey - 1 + look[1] + 1, x + 1 + look[0], ey + 2 + look[1], eye_c)
            cv.set(x - 1 + look[0], ey + look[1], hexc("FFFFFF"))  # catch light
            cv.line(x - 3, ey - 2, x + 2, ey - 2, OUTLINE)  # upper lid
        # brows: stern (Rowan) slant inwards, thinking raises the right one
        by = ey - 5
        if p["age"] >= 3:
            if i == 0:
                cv.rect(x - 4, by, x + 3, by + 2, brow)
                cv.set(x + 2, by + 2, brow)
            else:
                cv.rect(x - 3, by, x + 4, by + 2, brow)
                cv.set(x - 3, by + 2, brow)
        else:
            raise_b = 2 if (frame == THINK and i == 1) else (1 if frame == SMILE else 0)
            cv.rect(x - 3, by - raise_b, x + 3, by + 1 - raise_b + (1 if p["age"] >= 2 else 0), brow)

    if p["glasses"]:
        frame_c = hexc("2B2B35")
        lens = hexc("BFE3FF", 70)
        for x in ex:
            cv.ellipse(x, ey + 1, 5.2, 4.4, lens)
            for a in range(0, 360, 8):
                r = math.radians(a)
                cv.set(round(x + math.cos(r) * 5.2 - 0.5), round(ey + 1 + math.sin(r) * 4.4 - 0.5), frame_c)
        cv.line(46, ey, 50, ey, frame_c)
        cv.line(36, ey, 32, ey - 1, frame_c)
        cv.line(60, ey, 64, ey - 1, frame_c)
        cv.set(39, ey - 1, hexc("FFFFFF", 200))
        cv.set(53, ey - 1, hexc("FFFFFF", 200))

    # nose
    cv.line(49, 42, 50, 46, skin_dk)
    cv.set(47, 47, skin_dk)
    cv.set(48, 47, skin_sh)

    # mouth
    mx, my = 48, 51
    mouth = OUTLINE
    inner = hexc("6A2430")
    tongue = hexc("D9707A")
    if frame == TALK_A:
        cv.rect(mx - 3, my - 1, mx + 3, my + 1, inner)
        cv.line(mx - 3, my - 1, mx + 2, my - 1, mouth)
    elif frame == TALK_B:
        cv.rect(mx - 3, my - 1, mx + 3, my + 3, inner)
        cv.rect(mx - 2, my + 1, mx + 2, my + 3, tongue)
        cv.line(mx - 3, my - 1, mx + 2, my - 1, mouth)
        cv.rect(mx - 2, my - 1, mx + 2, my, hexc("FFFFFF"))  # teeth
    elif frame == SMILE:
        cv.line(mx - 4, my - 1, mx - 3, my, mouth)
        cv.line(mx - 3, my + 1, mx + 2, my + 1, mouth)
        cv.line(mx + 3, my, mx + 4, my - 1, mouth)
        cv.rect(mx - 2, my, mx + 2, my + 1, hexc("FFFFFF"))
    elif frame == THINK:
        cv.line(mx - 1, my, mx + 3, my - 1, mouth)
    else:
        cv.line(mx - 3, my, mx + 2, my, mouth)
        cv.set(mx - 4, my - 1, skin_dk)
        cv.set(mx + 3, my - 1, skin_dk)

    # moustache (Rowan): over the top of the mouth, curled ends
    if p["stache"]:
        st = hexc(p["hair"])
        st_sh = shade(st, 0.8)
        cv.ellipse(44, 48.5, 5, 2.4, st)
        cv.ellipse(52, 48.5, 5, 2.4, st)
        cv.ellipse(38, 50, 2.2, 1.6, st)
        cv.ellipse(58, 50, 2.2, 1.6, st)
        cv.line(40, 50, 56, 50, st_sh)
        cv.set(48, 47, st_sh)

    # blush on the smile
    if frame == SMILE:
        cv.ellipse(37, 46, 2.5, 1.3, hexc("E77A7A", 90))
        cv.ellipse(59, 46, 2.5, 1.3, hexc("E77A7A", 90))

    # thinking: a hand at the chin (coat sleeve + fingers)
    if frame == THINK:
        hand = Canvas(96, 96)
        hand.poly([(66, 96), (60, 74), (64, 66), (72, 70), (78, 96)], COAT)
        hand.line(62, 70, 68, 94, COAT_SH)
        hand.ellipse(58, 60, 6, 5, skin)
        hand.rect(52, 56, 60, 59, skin)
        hand.rect(52, 59, 58, 62, skin_sh)
        hand.line(53, 59, 58, 59, skin_dk)
        hand.outline(OUTLINE)
        cv.blit(hand, 0, 0)

    return cv


def sheet(pid):
    out = Canvas(576, 96)
    for f in range(6):
        out.blit(draw_prof(pid, f), f * 96, 0)
    write_png(OUT / ("prof_%s.png" % pid), out.w, out.h, out.px)


# ============================================================================================ lab backgrounds

LABS = {
    # warm beige walls, a sunset window over hills
    "oak": dict(wall=("ECDDC2", "CDB894"), floor=("8E6A4A", "6E4E34"), sky=("FFB36B", "FF7D6B"), ground="6C8F4E",
                accent="C8453A", weather="sun"),
    # soft green walls, a blue day sky over mountains
    "elm": dict(wall=("D3E6D5", "A9C8B0"), floor=("7C6A55", "5C4C3C"), sky=("8FD0FF", "DDF2FF"), ground="5B8C5A",
                accent="3E8E5A", weather="mountains"),
    # sea-blue walls, a sea horizon
    "birch": dict(wall=("D2EBF2", "9CCBDB"), floor=("8A7A5A", "6A5A40"), sky=("7FD3F5", "D8F4FF"), ground="2E86B8",
                  accent="2E86B8", weather="sea"),
    # lavender walls, a snowy night
    "rowan": dict(wall=("DCD8EE", "B1A9D6"), floor=("5C5470", "433C55"), sky=("2B2F5E", "4E5A92"), ground="E8EEF8",
                  accent="6C5BB0", weather="snow"),
}


def lab(pid):
    L = LABS[pid]
    rnd = random.Random(sum(ord(ch) * 31 ** i for i, ch in enumerate(pid)))
    cv = Canvas(192, 108)
    cv.vgrad(0, 0, 192, 86, hexc(L["wall"][0]), hexc(L["wall"][1]))
    # wainscot + floor
    cv.rect(0, 70, 192, 72, shade(hexc(L["wall"][1]), 0.85))
    cv.vgrad(0, 86, 192, 108, hexc(L["floor"][0]), hexc(L["floor"][1]))
    for x in range(0, 192, 24):
        cv.line(x, 86, x - 8, 107, shade(hexc(L["floor"][1]), 0.9))
    cv.rect(0, 86, 192, 87, shade(hexc(L["floor"][0]), 1.2))

    # window (left)
    wx0, wy0, wx1, wy1 = 10, 10, 62, 58
    cv.rect(wx0 - 2, wy0 - 2, wx1 + 2, wy1 + 2, hexc("F7F7F2"))
    cv.vgrad(wx0, wy0, wx1, wy1, hexc(L["sky"][0]), hexc(L["sky"][1]))
    wz = L["weather"]
    if wz == "sun":
        cv.ellipse(46, 42, 7, 7, hexc("FFE08A"))
        for x in range(wx0, wx1):
            hgt = 50 + int(3 * math.sin(x / 6.0))
            cv.rect(x, hgt, x + 1, wy1, hexc(L["ground"]))
    elif wz == "mountains":
        cv.poly([(wx0, wy1), (22, 34), (34, wy1)], hexc("7C93B0"))
        cv.poly([(26, wy1), (42, 28), (wx1, wy1)], hexc("6A80A0"))
        cv.poly([(39, 31), (42, 28), (45, 31), (42, 33)], hexc("FFFFFF"))
        cv.rect(wx0, 52, wx1, wy1, hexc(L["ground"]))
        for cx in (20, 30):
            cv.ellipse(cx, 18, 5, 2, hexc("FFFFFF", 220))
    elif wz == "sea":
        cv.rect(wx0, 40, wx1, wy1, hexc(L["ground"]))
        for y in range(42, wy1, 4):
            for x in range(wx0 + (y % 8), wx1, 9):
                cv.rect(x, y, x + 3, y + 1, hexc("BFE9FF"))
        cv.ellipse(22, 20, 6, 2, hexc("FFFFFF", 230))
        cv.ellipse(48, 26, 4, 1.5, hexc("FFFFFF", 200))
    else:
        cv.rect(wx0, 50, wx1, wy1, hexc(L["ground"]))
        cv.ellipse(50, 20, 4, 4, hexc("F5F2DA"))
        for _ in range(26):
            cv.set(rnd.randint(wx0, wx1 - 1), rnd.randint(wy0, 49), hexc("FFFFFF", rnd.randint(150, 255)))
        cv.poly([(16, 50), (20, 38), (24, 50)], hexc("2F5D4A"))
        cv.poly([(17, 44), (20, 38), (23, 44)], hexc("FFFFFF"))
    # window cross bars + sill
    cv.rect((wx0 + wx1) // 2 - 1, wy0, (wx0 + wx1) // 2 + 1, wy1, hexc("F7F7F2"))
    cv.rect(wx0, (wy0 + wy1) // 2 - 1, wx1, (wy0 + wy1) // 2, hexc("F7F7F2"))
    cv.rect(wx0 - 4, wy1 + 2, wx1 + 4, wy1 + 5, hexc("E2DED2"))
    # a potted plant on the sill
    cv.rect(14, wy1 - 4, 22, wy1 + 2, hexc("B5653A"))
    cv.ellipse(18, wy1 - 8, 6, 5, hexc("4E9A4A"))
    cv.ellipse(16, wy1 - 10, 3, 3, hexc("6CC064"))

    # bookshelf (right)
    sx0, sy0, sx1, sy1 = 142, 6, 188, 86
    cv.rect(sx0, sy0, sx1, sy1, hexc("6B4A30"))
    cv.rect(sx0 + 2, sy0 + 2, sx1 - 2, sy1, hexc("3E2A1C"))
    for row in range(4):
        y_bot = sy0 + 20 + row * 20
        cv.rect(sx0 + 2, y_bot - 2, sx1 - 2, y_bot, hexc("7D5A3C"))
        x = sx0 + 3
        while x < sx1 - 5:
            wdt = rnd.randint(2, 4)
            hgt = rnd.randint(11, 16)
            col = hexc(rnd.choice(["C8453A", "3D6FB0", "E0B040", "4E9A4A", "8E5AB8", "D07A3A", "E8E0D0", L["accent"]]))
            if rnd.random() < 0.12:  # a flask instead of a book
                cv.ellipse(x + 2, y_bot - 5, 3, 3, hexc("9FE8E0", 200))
                cv.rect(x + 1, y_bot - 11, x + 3, y_bot - 7, hexc("CFEFF0", 200))
                x += 6
                continue
            cv.rect(x, y_bot - 2 - hgt, x + wdt, y_bot - 2, col)
            cv.rect(x, y_bot - 2 - hgt, x + 1, y_bot - 2, shade(col, 1.25))
            cv.rect(x, y_bot - 6 - (hgt // 3), x + wdt, y_bot - 5 - (hgt // 3), shade(col, 0.7))
            x += wdt + (1 if rnd.random() < 0.3 else 0)

    # desk with two monitors (middle-right, behind the professor's shoulder)
    cv.rect(92, 64, 140, 68, hexc("8A6440"))
    cv.rect(94, 68, 97, 86, hexc("6B4A30"))
    cv.rect(135, 68, 138, 86, hexc("6B4A30"))
    for (mx0, w) in ((98, 18), (118, 20)):
        cv.rect(mx0, 44, mx0 + w, 60, hexc("1E2230"))
        cv.vgrad(mx0 + 1, 45, mx0 + w - 1, 59, hexc("1C3E5E"), hexc("0E2238"))
        pts = [(mx0 + 2 + i * 2, 56 - int(5 * abs(math.sin((i + len(pid)) * 0.9)))) for i in range((w - 4) // 2)]
        for i in range(len(pts) - 1):
            cv.line(pts[i][0], pts[i][1], pts[i + 1][0], pts[i + 1][1], hexc("6CF0B0"))
        cv.rect(mx0 + w // 2 - 1, 60, mx0 + w // 2 + 1, 64, hexc("2A2E3A"))
    # beaker rack on the desk
    for i, col in enumerate(("FF8A8A", "8AD0FF", "B8FF8A")):
        x = 124 + i * 5
        cv.rect(x, 58, x + 3, 64, hexc("E8F4F8", 160))
        cv.rect(x, 61, x + 3, 64, hexc(col, 220))

    # left: a tall machine with lights (in the region accent colour)
    cv.rect(66, 30, 84, 86, hexc("A9AFBC"))
    cv.rect(68, 32, 82, 50, hexc("2A2E3A"))
    for i in range(3):
        for j in range(2):
            cv.ellipse(71 + j * 8, 36 + i * 5, 1.6, 1.6, hexc(L["accent"]) if (i + j) % 2 == 0 else hexc("FFE680"))
    cv.rect(68, 54, 82, 56, hexc("8A909C"))
    cv.rect(68, 60, 82, 62, hexc("8A909C"))
    cv.rect(66, 30, 84, 31, hexc("D0D5DE"))

    # soft light from the window + a gentle vignette
    for y in range(108):
        for x in range(192):
            d = math.hypot((x - 36) / 120.0, (y - 30) / 90.0)
            if d < 1:
                cv.set(x, y, (255, 250, 230, int(40 * (1 - d))))
            v = math.hypot((x - 96) / 110.0, (y - 54) / 70.0)
            if v > 0.75:
                cv.set(x, y, (10, 8, 20, int(min(90, (v - 0.75) * 180))))
    write_png(OUT / ("lab_%s.png" % pid), cv.w, cv.h, cv.px)


# ============================================================================================ device pieces

def frame_png():
    """32 x 32 bezel for a 10 px 9-slice: graphite body, a bright top edge, an inner dark lip."""
    cv = Canvas(32, 32)
    r = 9.5
    for y in range(32):
        for x in range(32):
            cx = min(max(x + 0.5, r), 32 - r)
            cy = min(max(y + 0.5, r), 32 - r)
            d = math.hypot(x + 0.5 - cx, y + 0.5 - cy)
            if d <= r:
                t = y / 31.0
                c = mix(hexc("4A4F5E"), hexc("23262F"), t)
                if d > r - 1.2:
                    c = hexc("15171D")
                elif d > r - 2.4 and y < 16:
                    c = shade(c, 1.25)
                cv.set(x, y, c)
    # inner lip (where the screen sits)
    cv.rect(8, 8, 24, 24, hexc("0B0C10"))
    cv.rect(9, 9, 23, 23, hexc("000000", 0))
    for x in range(9, 23):
        cv.set(x, 9, hexc("000000", 0))
    write_png(OUT / "frame.png", cv.w, cv.h, cv.px)


def scanlines_png():
    cv = Canvas(192, 108)
    for y in range(108):
        a = 46 if y % 2 == 0 else 0
        for x in range(192):
            v = math.hypot((x - 96) / 96.0, (y - 54) / 54.0)
            va = int(max(0, (v - 0.55)) * 150)
            cv.set(x, y, (0, 0, 0, min(255, a + va)))
    write_png(OUT / "scanlines.png", cv.w, cv.h, cv.px)


def icons_png():
    cv = Canvas(128, 16)
    white = hexc("FFFFFF")

    def handset(ox, oy, down=False):
        # a classic handset: two ear/mouth pieces joined by a curved grip
        if down:
            cv.poly([(ox + 3, oy + 9), (ox + 13, oy + 9), (ox + 13, oy + 11), (ox + 3, oy + 11)], white)
            cv.rect(ox + 2, oy + 8, ox + 5, oy + 12, white)
            cv.rect(ox + 11, oy + 8, ox + 14, oy + 12, white)
        else:
            for i in range(7):
                a = math.radians(200 + i * 22)
                cv.ellipse(ox + 8 + math.cos(a) * 4.2, oy + 8 + math.sin(a) * 4.2, 1.3, 1.3, white)
            cv.ellipse(ox + 4.5, oy + 10.5, 2, 1.6, white)
            cv.ellipse(ox + 11.5, oy + 10.5, 2, 1.6, white)

    # 0 answer, 1 decline
    cv.ellipse(8, 8, 7.5, 7.5, hexc("2FBF5A"))
    handset(0, 0)
    cv.ellipse(24, 8, 7.5, 7.5, hexc("E0403A"))
    handset(16, 0, down=True)
    # 2 mic, 3 mic off
    for k in (2, 3):
        ox = k * 16
        cv.ellipse(ox + 8, 6, 2.6, 4, white)
        cv.line(ox + 4, 7, ox + 5, 10, white)
        cv.line(ox + 12, 7, ox + 11, 10, white)
        cv.line(ox + 5, 11, ox + 11, 11, white)
        cv.rect(ox + 7, 12, ox + 9, 14, white)
        cv.rect(ox + 5, 14, ox + 11, 15, white)
        if k == 3:
            cv.line(ox + 2, 2, ox + 14, 14, hexc("FF5A5A"))
            cv.line(ox + 3, 2, ox + 14, 13, hexc("FF5A5A"))
    # 4 camera, 5 camera off
    for k in (4, 5):
        ox = k * 16
        cv.rect(ox + 1, 4, ox + 11, 12, white)
        cv.poly([(ox + 11, 7), (ox + 15, 4), (ox + 15, 12), (ox + 11, 9)], white)
        cv.ellipse(ox + 6, 8, 2, 2, hexc("8A90A0"))
        if k == 5:
            cv.line(ox + 1, 1, ox + 15, 15, hexc("FF5A5A"))
            cv.line(ox + 2, 1, ox + 15, 14, hexc("FF5A5A"))
    # 6 vibrating phone
    ox = 96
    cv.rect(ox + 5, 1, ox + 11, 15, hexc("2A2E3A"))
    cv.rect(ox + 6, 2, ox + 10, 13, hexc("8FD0FF"))
    cv.set(ox + 8, 14, white)
    for (x, y) in ((ox + 2, 4), (ox + 1, 6), (ox + 2, 8), (ox + 1, 10), (ox + 13, 4), (ox + 14, 6), (ox + 13, 8), (ox + 14, 10)):
        cv.set(x, y, white)
    # 7 signal bars
    ox = 112
    for i in range(4):
        cv.rect(ox + 2 + i * 3, 13 - i * 3, ox + 4 + i * 3, 15, white)
    write_png(OUT / "icons.png", cv.w, cv.h, cv.px)


def main():
    for pid in PROFS:
        sheet(pid)
        lab(pid)
    frame_png()
    scanlines_png()
    icons_png()
    print("wrote", sorted(p.name for p in OUT.glob("*.png")))


if __name__ == "__main__":
    main()
