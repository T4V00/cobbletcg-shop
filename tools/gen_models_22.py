#!/usr/bin/env python3
"""
2.2.0 (part "models"): 3D element models for the items that were flat PNG sprites, plus the booster box textures.

Writes (standard library only, original pixel art drawn from simple shapes here; no external images):

  textures/block/box_print.png      near-flat 16x16 paper grain (replaces the old tiled print; the box colour comes
                                    from the vertex colours, so no pattern can repeat)
  textures/block/box_foil_22.png    64x32 atlas for client/render/BoxArt22: rows 0-15 foil gradient (the diagonal band),
                                    rows 16-23 perforation dashes ("PULL HERE" strip), rows 24-31 barcode + age rating
  textures/item/m22/<name>.png      one atlas per converted item
  models/item/<name>.json           element (cuboid) models with display transforms, replacing item/generated

Converted items: mystery_box, sealed_case_6, sealed_case_12, premium_pack, local_exclusive_pack, pack_vault,
collectors_vault, tcg_badge_case, league_medal, ultimate_crown, closing_bell, prefab_shop_stone|iron|gold,
giant_card_statue, hall_of_fame_statue, scratch_card_bronze|silver|gold, loyalty_card, membership_card,
tower_map, tcg_gym_map (rolled scrolls).
Kept flat on purpose: basic_phone, grade_pliers, tcg_badge_* (item/generated already extrudes them 1 px thick),
wide doors. The old flat sprites stay in textures/item/ (GUI screens and books still use some of them).

The selftest "models_22" (client/render/Models22SelfTest) re-checks every file written here: elements present and
<= 64, UVs inside 0..16, textures exist, display transforms present, box_print luminance stdev < 6.

Usage:  python -I -X utf8 tools/gen_models_22.py      (idempotent)
"""
import json
import math
import random
import struct
import zlib
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
A = PROJECT / "common" / "src" / "main" / "resources" / "assets" / "tcgshop"
T = (0, 0, 0, 0)


# ================================================================================================= png + colour helpers

def write_png(path, px):
    h, w = len(px), len(px[0])
    raw = b"".join(b"\x00" + b"".join(bytes(p) for p in row) for row in px)

    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)

    data = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=1) + "\n", encoding="utf-8", newline="\n")


def hexc(s, a=255):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), a)


def cl(v):
    return max(0, min(255, int(round(v))))


def mix(c1, c2, t):
    return tuple(cl(c1[i] + (c2[i] - c1[i]) * t) for i in range(3)) + (c1[3] if len(c1) > 3 else 255,)


def shade(c, f):
    if f >= 1:
        return mix(c, (255, 255, 255, 255), f - 1)
    return tuple(cl(c[i] * f) for i in range(3)) + (c[3] if len(c) > 3 else 255,)


def with_a(c, a):
    return c[:3] + (a,)


# palette
KRAFT = hexc("b48654")
KRAFT_D = hexc("8a6238")
PURPLE = hexc("6e3aa0")
PURPLE_D = hexc("44206a")
GOLD = hexc("e8b730")
GOLD_L = hexc("ffe08a")
GOLD_D = hexc("9a7414")
STEEL = hexc("8e97a3")
STEEL_D = hexc("4a515c")
STEEL_L = hexc("c9d0d9")
INK = hexc("15151c")
PAPER = hexc("f6f3ea")
WHITE = hexc("ffffff")
RED = hexc("c8352e")
BLUE = hexc("2f63b8")
CYAN = hexc("7fd8ff")
VIOLET = hexc("b98cff")


class Tex:
    """An RGBA canvas with a shelf allocator for model faces."""

    def __init__(self, size, seed):
        self.w = self.h = size
        self.px = [[T] * size for _ in range(size)]
        self.rng = random.Random(seed)
        self.sx = self.sy = self.shelf = 0

    # -- allocation
    def alloc(self, w, h):
        w, h = max(1, int(math.ceil(w - 1e-6))), max(1, int(math.ceil(h - 1e-6)))
        if self.sx + w > self.w:
            self.sx, self.sy, self.shelf = 0, self.sy + self.shelf, 0
        if self.sy + h > self.h or w > self.w:
            raise ValueError("texture atlas full (%dx%d wanted in %d)" % (w, h, self.w))
        r = (self.sx, self.sy, w, h)
        self.sx += w
        self.shelf = max(self.shelf, h)
        return r

    # -- drawing
    def set(self, x, y, c):
        if 0 <= x < self.w and 0 <= y < self.h:
            self.px[y][x] = c

    def get(self, x, y):
        return self.px[y][x]

    def blend(self, x, y, c, a):
        if 0 <= x < self.w and 0 <= y < self.h:
            b = self.px[y][x]
            self.px[y][x] = c[:3] + (255,) if b[3] == 0 else mix(b, c, a)[:3] + (b[3],)

    def rect(self, x, y, w, h, c):
        for yy in range(int(y), int(y + h)):
            for xx in range(int(x), int(x + w)):
                self.set(xx, yy, c)

    def outline(self, x, y, w, h, c):
        for xx in range(x, x + w):
            self.set(xx, y, c)
            self.set(xx, y + h - 1, c)
        for yy in range(y, y + h):
            self.set(x, yy, c)
            self.set(x + w - 1, yy, c)

    def vgrad(self, x, y, w, h, top, bottom, amp=0):
        for yy in range(h):
            c = mix(top, bottom, yy / max(1, h - 1))
            for xx in range(w):
                n = self.rng.uniform(-amp, amp) if amp else 0
                self.set(x + xx, y + yy, tuple(cl(c[i] + n) for i in range(3)) + (c[3],))

    def material(self, r, c, amp=6, style="noise"):
        x, y, w, h = r
        rows = [self.rng.uniform(-amp, amp) for _ in range(h)]
        cols = [self.rng.uniform(-amp, amp) for _ in range(w)]
        for yy in range(h):
            for xx in range(w):
                n = self.rng.uniform(-amp, amp)
                if style == "brushed_h":
                    n = rows[yy] + n * 0.35
                elif style == "brushed_v":
                    n = cols[xx] + n * 0.35
                elif style == "corrugated":
                    n = (amp if xx % 3 == 0 else -amp * 0.4) + n * 0.3
                self.set(x + xx, y + yy, tuple(cl(c[i] + n) for i in range(3)) + (c[3] if len(c) > 3 else 255,))

    def bevel(self, r, light=1.18, dark=0.72):
        """Lighter top/left edge, darker bottom/right edge (inside the rect)."""
        x, y, w, h = r
        for xx in range(x, x + w):
            self.set(xx, y, shade(self.get(xx, y), light))
            self.set(xx, y + h - 1, shade(self.get(xx, y + h - 1), dark))
        for yy in range(y + 1, y + h - 1):
            self.set(x, yy, shade(self.get(x, yy), light))
            self.set(x + w - 1, yy, shade(self.get(x + w - 1, yy), dark))

    def disc(self, cx, cy, r, c, a=1.0):
        for yy in range(int(cy - r - 1), int(cy + r + 2)):
            for xx in range(int(cx - r - 1), int(cx + r + 2)):
                if (xx + 0.5 - cx) ** 2 + (yy + 0.5 - cy) ** 2 <= r * r:
                    if a >= 1:
                        self.set(xx, yy, c)
                    else:
                        self.blend(xx, yy, c, a)

    def ring(self, cx, cy, r0, r1, c):
        for yy in range(int(cy - r1 - 1), int(cy + r1 + 2)):
            for xx in range(int(cx - r1 - 1), int(cx + r1 + 2)):
                d = ((xx + 0.5 - cx) ** 2 + (yy + 0.5 - cy) ** 2) ** 0.5
                if r0 <= d <= r1:
                    self.set(xx, yy, c)

    def glyph(self, rows, x, y, c, scale=1):
        for j, row in enumerate(rows):
            for i, ch in enumerate(row):
                if ch == "#":
                    self.rect(x + i * scale, y + j * scale, scale, scale, c)

    def text(self, s, x, y, c, scale=1):
        for ch in s:
            g = FONT.get(ch)
            if g is None:
                x += 2 * scale
                continue
            self.glyph(g, x, y, c, scale)
            x += (len(g[0]) + 1) * scale

    def save(self, path):
        write_png(path, self.px)


FONT = {  # 3x5 pixel font (original)
    "0": ["###", "#.#", "#.#", "#.#", "###"], "1": [".#.", "##.", ".#.", ".#.", "###"],
    "2": ["###", "..#", "###", "#..", "###"], "3": ["###", "..#", "###", "..#", "###"],
    "4": ["#.#", "#.#", "###", "..#", "..#"], "5": ["###", "#..", "###", "..#", "###"],
    "6": ["###", "#..", "###", "#.#", "###"], "7": ["###", "..#", ".#.", ".#.", ".#."],
    "8": ["###", "#.#", "###", "#.#", "###"], "9": ["###", "#.#", "###", "..#", "###"],
    "+": ["...", ".#.", "###", ".#.", "..."], "?": ["###", "..#", ".##", "...", ".#."],
    "A": [".#.", "#.#", "###", "#.#", "#.#"], "B": ["##.", "#.#", "##.", "#.#", "##."],
    "C": [".##", "#..", "#..", "#..", ".##"], "D": ["##.", "#.#", "#.#", "#.#", "##."],
    "E": ["###", "#..", "##.", "#..", "###"], "F": ["###", "#..", "##.", "#..", "#.."],
    "G": [".##", "#..", "#.#", "#.#", ".##"], "H": ["#.#", "#.#", "###", "#.#", "#.#"],
    "I": ["###", ".#.", ".#.", ".#.", "###"], "K": ["#.#", "#.#", "##.", "#.#", "#.#"],
    "L": ["#..", "#..", "#..", "#..", "###"], "M": ["#.#", "###", "###", "#.#", "#.#"],
    "N": ["##.", "#.#", "#.#", "#.#", "#.#"], "O": [".#.", "#.#", "#.#", "#.#", ".#."],
    "P": ["##.", "#.#", "##.", "#..", "#.."], "R": ["##.", "#.#", "##.", "#.#", "#.#"],
    "S": [".##", "#..", ".#.", "..#", "##."], "T": ["###", ".#.", ".#.", ".#.", ".#."],
    "U": ["#.#", "#.#", "#.#", "#.#", "###"], "V": ["#.#", "#.#", "#.#", "#.#", ".#."],
    "W": ["#.#", "#.#", "###", "###", "#.#"], "X": ["#.#", "#.#", ".#.", "#.#", "#.#"],
    "Y": ["#.#", "#.#", ".#.", ".#.", ".#."], "!": ["#", "#", "#", ".", "#"],
}
BIG_Q = [".####.", "##..##", "....##", "...##.", "..##..", "..##..", "......", "..##..", "..##.."]
STAR5 = ["..#..", "..#..", "#####", ".###.", ".#.#."]
STAR7 = ["...#...", "...#...", "..###..", "#######", ".#####.", "..###..", ".##.##.", ".#...#."]


def text_w(s, scale=1):
    return sum((len(FONT[c][0]) + 1) * scale if c in FONT else 2 * scale for c in s) - scale


# ================================================================================================= model builder

DIRS = ("north", "south", "east", "west", "up", "down")


def face_dims(frm, to, d):
    dx, dy, dz = to[0] - frm[0], to[1] - frm[1], to[2] - frm[2]
    return {"north": (dx, dy), "south": (dx, dy), "east": (dz, dy), "west": (dz, dy), "up": (dx, dz), "down": (dx, dz)}[d]


class Model:
    """Element model on one atlas. ppu = texture pixels per model unit (1/16 block). Faces are packed on a 256 canvas;
    save() crops it to the smallest power-of-two square that holds them and converts the face rects to UVs."""

    def __init__(self, name, size=64, ppu=2.0, seed=1):
        self.name = name
        self.tex = Tex(256, seed)
        self.ppu = ppu
        self.elements = []
        self.cache = {}

    def region(self, w, h, paint):
        """Allocates a w x h px region and paints it. paint = colour tuple (shared 8x8 swatch), (colour, amp, style)
        or fn(tex, rect)."""
        if isinstance(paint, tuple) and len(paint) == 4 and isinstance(paint[0], int):
            key = ("solid", paint)
            if key not in self.cache:
                r = self.tex.alloc(8, 8)
                self.tex.material(r, paint, 0 if paint[3] < 255 else 4)
                self.cache[key] = r
            return self.cache[key]
        r = self.tex.alloc(w, h)
        if callable(paint):
            paint(self.tex, r)
        else:
            self.tex.material(r, paint[0], paint[1], paint[2])
        return r

    def cube(self, frm, to, faces, rot=None, ppu=None, shade_faces=True):
        """faces: {dir: paint} or {"all": paint, dir: paint}; a paint of None skips the face."""
        ppu = ppu or self.ppu
        out = {}
        base = faces.get("all")
        for d in DIRS:
            p = faces.get(d, base)
            if p is None:
                continue
            fw, fh = face_dims(frm, to, d)
            r = p["rect"] if isinstance(p, dict) else self.region(fw * ppu, fh * ppu, p)
            out[d] = {"_r": r, "texture": "#0"}
        e = {"from": [round(v, 4) for v in frm], "to": [round(v, 4) for v in to], "faces": out}
        if not shade_faces:
            e["shade"] = False
        if rot:
            e["rotation"] = {"angle": rot[0], "axis": rot[1], "origin": [round(v, 4) for v in rot[2]]}
        self.elements.append(e)
        return e

    def save(self, display, gui_light="side"):
        assert 0 < len(self.elements) <= 64, (self.name, len(self.elements))
        # repack the used regions (tallest first, shelf packing) into the smallest power-of-two square
        rects = []
        for e in self.elements:
            for f in e["faces"].values():
                if f["_r"] not in rects:
                    rects.append(f["_r"])
        # sub-rects of a shared region (pixel_disc) must move with their parent: pack the outermost regions only
        def inside(r, o):
            return r != o and o[0] <= r[0] and o[1] <= r[1] and r[0] + r[2] <= o[0] + o[2] and r[1] + r[3] <= o[1] + o[3]
        roots = [r for r in rects if not any(inside(r, o) for o in rects)]
        order = sorted(roots, key=lambda r: (-r[3], -r[2]))
        size = 16
        while True:
            x = y = shelf = 0
            place, okay = {}, True
            for r in order:
                if x + r[2] > size:
                    x, y, shelf = 0, y + shelf, 0
                if r[2] > size or y + r[3] > size:
                    okay = False
                    break
                place[r] = (x, y)
                x += r[2]
                shelf = max(shelf, r[3])
            if okay:
                break
            size *= 2
        px = [[T] * size for _ in range(size)]
        for r, (nx, ny) in place.items():
            for yy in range(r[3]):
                for xx in range(r[2]):
                    px[ny + yy][nx + xx] = self.tex.px[r[1] + yy][r[0] + xx]
        def moved(r):
            for o, (nx, ny) in place.items():
                if r == o or inside(r, o):
                    return (nx + r[0] - o[0], ny + r[1] - o[1], r[2], r[3])
            raise AssertionError(r)
        s = 16.0 / size
        for e in self.elements:
            for f in e["faces"].values():
                x, y, w, h = moved(f.pop("_r"))
                f["uv"] = [round(x * s, 4), round(y * s, 4), round((x + w) * s, 4), round((y + h) * s, 4)]
        tex_id = "tcgshop:item/m22/" + self.name
        write_png(A / "textures" / "item" / "m22" / (self.name + ".png"), px)
        model = {
            "credit": "MasterBall Traders Co. 2.2.0 - generated by tools/gen_models_22.py",
            "texture_size": [size, size],
            "gui_light": gui_light,
            "textures": {"0": tex_id, "particle": tex_id},
            "elements": self.elements,
            "display": display,
        }
        write_json(A / "models" / "item" / (self.name + ".json"), model)
        return model


def tf(rot=(0, 0, 0), tr=(0, 0, 0), sc=1.0):
    if isinstance(sc, (int, float)):
        sc = (sc, sc, sc)
    return {"rotation": [round(v, 3) for v in rot], "translation": [round(v, 3) for v in tr], "scale": [round(v, 4) for v in sc]}


def block_display(model, gui_scale=None, ground=0.25):
    """Vanilla block-like transforms, the GUI scale fitted to the model's size and its centre lifted to the middle."""
    lo = [min(min(e["from"][i], e["to"][i]) for e in model.elements) for i in range(3)]
    hi = [max(max(e["from"][i], e["to"][i]) for e in model.elements) for i in range(3)]
    size = max(hi[0] - lo[0], hi[1] - lo[1], hi[2] - lo[2])
    s = gui_scale or round(min(0.9, 0.625 * 15.0 / max(8.0, size)), 3)
    cy = (lo[1] + hi[1]) / 2
    lift = round((8 - cy) * s * 0.85, 2)
    return {
        "gui": tf((30, 225, 0), (0, lift, 0), s),
        "ground": tf((0, 0, 0), (0, 3, 0), ground),
        "fixed": tf((0, 0, 0), (0, round((8 - cy) * 0.5, 2), 0), 0.5 * min(1.5, 14.0 / max(8.0, size))),
        "head": tf((0, 0, 0), (0, 13, 0), 1),
        "thirdperson_righthand": tf((75, 45, 0), (0, 2.5, 0), 0.375),
        "thirdperson_lefthand": tf((75, 45, 0), (0, 2.5, 0), 0.375),
        "firstperson_righthand": tf((0, 45, 0), (0, 1, 0), 0.4),
        "firstperson_lefthand": tf((0, 225, 0), (0, 1, 0), 0.4),
    }


def flat_display(gui_rot=(0, 0, 0), gui_scale=1.0):
    """item/generated-like transforms for flat things (front = south face), slightly turned in the GUI so the
    thickness shows."""
    return {
        "gui": tf(gui_rot, (0, 0, 0), gui_scale),
        "ground": tf((0, 0, 0), (0, 2, 0), 0.5),
        "fixed": tf((0, 180, 0), (0, 0, 0), 1),
        "head": tf((0, 180, 0), (0, 13, 7), 1),
        "thirdperson_righthand": tf((0, 0, 0), (0, 3, 1), 0.55),
        "thirdperson_lefthand": tf((0, 0, 0), (0, 3, 1), 0.55),
        "firstperson_righthand": tf((0, -90, 25), (1.13, 3.2, 1.13), 0.68),
        "firstperson_lefthand": tf((0, 90, -25), (1.13, 3.2, 1.13), 0.68),
    }


def octagon(m, frm, to, faces, axis, k=0.76):
    """A square prism plus a 45-degree copy (k x smaller) about `axis` through the centre: a rounder silhouette."""
    m.cube(frm, to, faces)
    c = [(frm[i] + to[i]) / 2 for i in range(3)]
    idx = {"x": 0, "y": 1, "z": 2}[axis]
    f2, t2 = list(frm), list(to)
    for i in range(3):
        if i != idx:
            half = (to[i] - frm[i]) / 2 * k
            f2[i], t2[i] = c[i] - half, c[i] + half
    m.cube(f2, t2, faces, rot=(45, axis, c))


def pixel_disc(m, axis, centre, lo, hi, diameter, face_paint, side, ppu=None, rot=None, faces_out=("+",)):
    """A round, pixel-art disc (or a cylinder along `axis`) from three overlapping cross-shaped prisms: widths
    (d, 0.75 d, 0.5 d) x heights (0.5 d, 0.75 d, d). The round face(s) are painted ONCE (one region) and every prism
    samples its own sub-rectangle of it, so the overlaps show the very same texels (no visible z-fighting).
    axis: the disc normal ("z" = facing south/north, "y" = lying flat). lo / hi: extent along the axis.
    faces_out: which axis faces get the round image: "+" (south / up), "-" (north / down)."""
    ppu = ppu or m.ppu
    px = int(round(diameter * ppu))
    full = m.region(px, px, face_paint)
    a, b = centre  # the two in-plane coordinates: (x, y) for axis z, (x, z) for axis y
    for wk, hk in ((1.0, 0.5), (0.75, 0.75), (0.5, 1.0)):
        hw, hh = diameter * wk / 2, diameter * hk / 2
        fx, fy, fw, fh = full
        sub = (fx + int(round((1 - wk) / 2 * px)), fy + int(round((1 - hk) / 2 * px)), max(1, int(round(wk * px))), max(1, int(round(hk * px))))
        faces = {"all": side}
        if axis == "z":
            frm, to = [a - hw, b - hh, lo], [a + hw, b + hh, hi]
            if "+" in faces_out:
                faces["south"] = {"rect": sub}
            if "-" in faces_out:
                faces["north"] = {"rect": sub}
        else:
            frm, to = [a - hw, lo, b - hh], [a + hw, hi, b + hh]
            if "+" in faces_out:
                faces["up"] = {"rect": sub}
            if "-" in faces_out:
                faces["down"] = {"rect": sub}
        m.cube(frm, to, faces, ppu=ppu, rot=rot)


def round_paint(inner, outer, rim=None, extra=None):
    """Radial gradient disc image (transparent corners), optional darker rim and an extra painter."""
    def paint(t, r):
        x, y, w, h = r
        cx, cy, rr = x + w / 2, y + h / 2, w / 2
        for yy in range(y, y + h):
            for xx in range(x, x + w):
                d = ((xx + 0.5 - cx) ** 2 + (yy + 0.5 - cy) ** 2) ** 0.5 / rr
                c = mix(inner, outer, min(1.0, d))
                if rim is not None and d > 0.82:
                    c = rim
                t.set(xx, yy, c)
        if extra:
            extra(t, r)
    return paint


# ================================================================================================= booster box textures

def box_textures():
    rng = random.Random(22)
    # near-flat paper grain: luminance stdev ~1.5 (the selftest wants < 6)
    px = []
    for y in range(16):
        row = []
        for x in range(16):
            n = rng.gauss(0, 1.6)
            v = cl(246 + n)
            row.append((v, v, cl(v - 2), 255))
        px.append(row)
    write_png(A / "textures" / "block" / "box_print.png", px)

    W, H = 64, 32
    px = [[T] * W for _ in range(H)]
    # rows 0-15: foil profile across u (bright core, two specular lines, a faint iridescent hue drift)
    for x in range(W):
        t = x / (W - 1)
        b = 0.62 + 0.38 * math.exp(-((t - 0.5) / 0.2) ** 2)
        b += 0.22 * math.exp(-((t - 0.27) / 0.025) ** 2) + 0.16 * math.exp(-((t - 0.74) / 0.03) ** 2)
        b = min(1.0, b)
        ph = t * math.pi * 2
        r = b * (0.97 + 0.03 * math.sin(ph))
        g = b * (0.97 + 0.03 * math.sin(ph + 2.1))
        bl = b * (0.97 + 0.03 * math.sin(ph + 4.2))
        for y in range(16):
            n = rng.uniform(-3, 3)
            px[y][x] = (cl(r * 255 + n), cl(g * 255 + n), cl(bl * 255 + n), 255)
    # rows 16-23: perforation dashes (period 8 px: 5 cut, 3 kept), two px thick in the middle rows
    for x in range(W):
        if x % 8 < 5:
            for y in (19, 20):
                px[y][x] = (64, 56, 52, 255)
    # rows 24-31: barcode (x 0-47) and an age rating box (x 48-63)
    for y in range(24, 32):
        for x in range(W):
            px[y][x] = (250, 250, 248, 255)
    widths = [1, 2, 1, 1, 3, 1, 2, 2, 1, 1, 2, 1, 3, 1, 1, 2, 1, 2, 1, 1, 2, 3, 1, 1]
    x, dark = 2, True
    for wd in widths:
        if x + wd > 46:
            break
        if dark:
            for xx in range(x, x + wd):
                for y in range(24, 30 if xx not in (2, 3, 45) else 31):
                    px[y][xx] = (16, 16, 20, 255)
        x += wd
        dark = not dark
    for y in range(24, 32):
        for xx in range(49, 63):
            edge = y in (24, 31) or xx in (49, 62)
            px[y][xx] = (16, 16, 20, 255) if edge else (250, 250, 248, 255)
    for j, row in enumerate(FONT["6"]):
        for i, ch in enumerate(row):
            if ch == "#" and 25 + j < 31:
                px[25 + j][51 + i] = (16, 16, 20, 255)
    for j, row in enumerate(FONT["+"]):
        for i, ch in enumerate(row):
            if ch == "#" and 25 + j < 31:
                px[25 + j][56 + i] = (16, 16, 20, 255)
    write_png(A / "textures" / "block" / "box_foil_22.png", px)


# ================================================================================================= painters

def p_solid(c, amp=5, style="noise"):
    return (c, amp, style)


def kraft_face(decal=None, tape=None, seam=False):
    def paint(t, r):
        x, y, w, h = r
        t.material(r, KRAFT, 7)
        for yy in range(y, y + h, 3):  # faint corrugation shadow lines
            for xx in range(x, x + w):
                t.set(xx, yy, shade(t.get(xx, yy), 0.95))
        t.outline(x, y, w, h, KRAFT_D)
        if seam:
            for xx in range(x + 1, x + w - 1):
                t.set(xx, y + h // 2, KRAFT_D)
        if tape == "h":
            th = max(4, h // 5)
            ty = y + (h - th) // 2
            t.rect(x, ty, w, th, PURPLE)
            t.rect(x, ty, w, 1, GOLD)
            t.rect(x, ty + th - 1, w, 1, GOLD)
        elif tape == "v":
            tw = max(4, w // 5)
            tx = x + (w - tw) // 2
            t.rect(tx, y, tw, h, PURPLE)
            t.rect(tx, y, 1, h, GOLD)
            t.rect(tx + tw - 1, y, 1, h, GOLD)
        elif tape == "top":
            th = max(4, h // 4)
            t.rect(x, y, w, th, PURPLE)
            t.rect(x, y + th - 1, w, 1, GOLD)
        if decal == "q":
            cx, cy, rr = x + w / 2, y + h / 2 + (2 if tape == "top" else 0), min(w, h) * 0.36
            t.disc(cx, cy, rr + 1, GOLD)
            t.disc(cx, cy, rr, PURPLE)
            sc = max(1, int(rr * 2 / 9))
            t.glyph(BIG_Q, int(cx - 3 * sc), int(cy - 4.5 * sc), PAPER, sc)
        elif decal == "q_small":
            cx, cy = x + w / 2, y + h / 2 + 2
            t.disc(cx, cy, min(w, h) * 0.22 + 1, GOLD)
            t.disc(cx, cy, min(w, h) * 0.22, PURPLE)
            t.glyph(FONT["?"], int(cx - 1.5), int(cy - 2.5), PAPER)
    return paint


def mystery_box():
    m = Model("mystery_box", 64, 2, seed=11)
    m.cube([2, 0, 2], [14, 10, 14], {
        "north": kraft_face("q", "top"), "south": kraft_face("q", "top"),
        "east": kraft_face("q_small", "top"), "west": kraft_face("q_small", "top"),
        "up": kraft_face(None, "h", seam=False), "down": p_solid(KRAFT_D, 4)})
    # raised tape over the lid seam and down the sides
    tape = lambda t, r: (t.material(r, PURPLE, 4), t.rect(r[0], r[1], r[2], 1, GOLD), t.rect(r[0], r[1] + r[3] - 1, r[2], 1, GOLD))
    tape_v = lambda t, r: (t.material(r, PURPLE, 4), t.rect(r[0], r[1], 1, r[3], GOLD), t.rect(r[0] + r[2] - 1, r[1], 1, r[3], GOLD))
    m.cube([1.9, 10, 7], [14.1, 10.2, 9], {"up": tape, "north": PURPLE, "south": PURPLE, "east": PURPLE, "west": PURPLE})
    m.cube([1.85, 6.5, 7], [2, 10.2, 9], {"west": tape_v, "north": PURPLE, "south": PURPLE, "down": PURPLE})
    m.cube([14, 6.5, 7], [14.15, 10.2, 9], {"east": tape_v, "north": PURPLE, "south": PURPLE, "down": PURPLE})
    # the folded lid flaps: a thin raised seam lip
    m.cube([2.3, 10, 2.3], [13.7, 10.1, 6.9], {"up": kraft_face(), "north": KRAFT_D, "east": KRAFT_D, "west": KRAFT_D})
    m.cube([2.3, 10, 9.1], [13.7, 10.1, 13.7], {"up": kraft_face(), "south": KRAFT_D, "east": KRAFT_D, "west": KRAFT_D})
    m.save(block_display(m))


def case_label(n, accent):
    """Shipping label: accent header with a box glyph, the box count big, a barcode underneath."""
    def paint(t, r):
        x, y, w, h = r
        t.material(r, PAPER, 3)
        t.outline(x, y, w, h, shade(PAPER, 0.7))
        t.rect(x + 1, y + 1, w - 2, 4, accent)
        for i in range(0, w - 4, 4):
            t.rect(x + 2 + i, y + 2, 2, 2, WHITE)
        s = str(n)
        sc = 2 if text_w(s, 2) <= w - 4 and h >= 20 else 1
        t.text(s, x + (w - text_w(s, sc)) // 2, y + 7, INK, sc)
        by = y + 7 + 5 * sc + 2
        for i in range(x + 2, x + w - 2):
            if (i * 7 + n) % 5 < 2:
                for yy in range(by, min(y + h - 2, by + 4)):
                    t.set(i, yy, INK)
    return paint


def sealed_case(n):
    big = n == 12
    name = "sealed_case_%d" % n
    m = Model(name, 64, 2, seed=20 + n)
    x0, x1, z0, z1, hgt = (1, 15, 2, 14, 11) if big else (2, 14, 3, 13, 8.5)
    accent = RED if big else BLUE

    def side(label):
        def paint(t, r):
            x, y, w, h = r
            t.material(r, hexc("a8794a"), 6, "corrugated")
            t.outline(x, y, w, h, hexc("7a5430"))
            for yy in (y + 2, y + h - 3):  # printed brand bands
                t.rect(x + 1, yy, w - 2, 1, shade(accent, 0.8))
        return paint

    def top(t, r):
        x, y, w, h = r
        t.material(r, hexc("b0814f"), 6)
        t.outline(x, y, w, h, hexc("7a5430"))
        t.rect(x, y + h // 2 - 2, w, 4, (222, 214, 196, 255))  # clear tape over the seam
        t.rect(x, y + h // 2 - 2, w, 1, (240, 236, 226, 255))
        for i in range(3):  # "this side up" arrows
            ax = x + 4 + i * 5
            if ax + 3 < x + w:
                t.glyph([".#.", "###", ".#.", ".#."], ax, y + 2, INK)

    m.cube([x0, 0, z0], [x1, hgt, z1], {"north": side(True), "south": side(True), "east": side(False), "west": side(False),
                                        "up": top, "down": hexc("7a5430")})
    strap = p_solid(accent, 4, "brushed_h")
    for sx in ((4, 5), (11, 12)) if not big else ((3.5, 4.5), (11.5, 12.5)):
        m.cube([sx[0], -0.02, z0 - 0.15], [sx[1], hgt + 0.15, z1 + 0.15], {"north": strap, "south": strap, "up": strap, "down": strap})
    # strap buckles on the front
    for sx in ((4, 5), (11, 12)) if not big else ((3.5, 4.5), (11.5, 12.5)):
        m.cube([sx[0] - 0.2, 1, z0 - 0.35], [sx[1] + 0.2, 2.4, z0 - 0.15], {"all": p_solid(STEEL_L, 4, "brushed_h"), "south": None})
    # the shipping label between the straps (front and back)
    lt = hgt - 1.6
    m.cube([5.6 if not big else 5, 1.6, z0 - 0.08], [10.4 if not big else 11, lt, z0], {"north": case_label(n, accent), "east": PAPER, "west": PAPER, "up": PAPER, "down": PAPER, "south": None}, ppu=4)
    # corner protectors (top front)
    for cx in (x0 - 0.1, x1 - 1.4):
        m.cube([cx, hgt - 1.5, z0 - 0.1], [cx + 1.5, hgt + 0.1, z0 + 1.4], {"all": p_solid(hexc("3b3f47"), 4)})
    m.save(block_display(m))


def foil_pack_front(base_a, base_b, emblem):
    def paint(t, r):
        x, y, w, h = r
        for yy in range(h):
            for xx in range(w):
                k = (xx + yy * 0.6) / (w + h * 0.6)
                c = mix(base_a, base_b, k)
                sheen = math.exp(-(((xx - yy * 0.7) / max(1, w) - 0.15) / 0.12) ** 2) * 0.35
                t.set(x + xx, y + yy, mix(c, WHITE, sheen))
        t.outline(x, y, w, h, GOLD)
        t.outline(x + 1, y + 1, w - 2, h - 2, GOLD_D)
        if emblem == "crown":
            cx = x + w // 2
            t.glyph([".#.#.#.", ".#.#.#.", "#######", "#######", ".#####."], cx - 7, y + h // 2 - 6, GOLD, 2)
            t.rect(cx - 2, y + h // 2 - 5, 2, 2, RED)
            for i in range(3):
                t.set(cx - 5 + i * 4, y + h // 2 + 4, CYAN)
        elif emblem == "house":
            cx, cy = x + w // 2, y + h // 2
            t.glyph(["...##...", "..####..", ".######.", "########", ".##..##.", ".##..##.", ".######."], cx - 8, cy - 7, GOLD, 2)
            t.rect(cx - 2, cy + 1, 4, 5, PURPLE_D)
    return paint


def crimp(c):
    def paint(t, r):
        x, y, w, h = r
        t.material(r, c, 6)
        for xx in range(x, x + w, 2):
            for yy in range(y, y + h):
                t.set(xx, yy, shade(t.get(xx, yy), 0.8))
    return paint


def premium_pack():
    m = Model("premium_pack", 64, 2, seed=31)
    # black acrylic stand: base + back strut
    acrylic = p_solid(hexc("1d1f26"), 3)
    m.cube([3, 0, 5.5], [13, 1, 10.5], {"all": acrylic, "up": lambda t, r: (t.material(r, hexc("23262e"), 3), t.outline(*r, GOLD_D))})
    m.cube([5.5, 1, 9.6], [10.5, 9, 10.2], {"all": acrylic}, rot=(22.5, "x", (8, 1, 9.9)))
    # the thick foil pack, leaning back on the strut
    rot = (22.5, "x", (8, 1, 8))
    front = foil_pack_front(hexc("8f3fd0"), hexc("2fb5d6"), "crown")
    back = foil_pack_front(hexc("4a1f70"), hexc("1c5b70"), None)
    m.cube([4, 2.2, 7], [12, 14.4, 8.8], {"north": front, "south": back, "east": p_solid(GOLD_D, 3), "west": p_solid(GOLD_D, 3)}, rot=rot, ppu=3)
    m.cube([3.6, 14.4, 7.5], [12.4, 15.8, 8.3], {"all": crimp(GOLD)}, rot=rot)
    m.cube([3.6, 1, 7.5], [12.4, 2.2, 8.3], {"all": crimp(GOLD)}, rot=rot)
    m.save(block_display(m, gui_scale=0.78), gui_light="side")


def local_exclusive_pack():
    m = Model("local_exclusive_pack", 64, 2, seed=41)
    front = foil_pack_front(hexc("6e3aa0"), hexc("3a1660"), "house")
    m.cube([4.5, 1.5, 7.5], [11.5, 14, 8.5], {"north": foil_pack_front(hexc("3a1660"), hexc("6e3aa0"), None), "south": front,
                                               "east": p_solid(PURPLE_D, 3), "west": p_solid(PURPLE_D, 3), "up": crimp(GOLD), "down": crimp(GOLD)}, ppu=3)
    m.cube([4.2, 13.4, 7.7], [11.8, 14.6, 8.3], {"all": crimp(GOLD)})
    m.cube([4.2, 1.0, 7.7], [11.8, 2.2, 8.3], {"all": crimp(GOLD)})

    def sleeve(t, r):
        x, y, w, h = r
        for yy in range(h):
            for xx in range(w):
                g = (xx - yy * 0.5) % max(6, w)
                a = 150 if g < 2 else 64
                t.set(x + xx, y + yy, (235, 240, 255, a))
        t.outline(x, y, w, h, (255, 255, 255, 170))

    def header(t, r):
        x, y, w, h = r
        t.material(r, hexc("f1ecff"), 3)
        t.outline(x, y, w, h, GOLD)
        hx = x + w // 2
        t.rect(hx - 2, y + 1, 4, max(1, h // 3), (0, 0, 0, 0))  # hang hole (cut out)
    # translucent sleeve and its sealed header with a hang hole
    m.cube([4, 0.7, 7.2], [12, 15, 8.8], {"north": sleeve, "south": sleeve, "east": sleeve, "west": sleeve, "up": sleeve, "down": sleeve})
    m.cube([4, 15, 7.85], [12, 16, 8.15], {"north": header, "south": header, "up": p_solid(GOLD, 2), "east": p_solid(GOLD, 2), "west": p_solid(GOLD, 2)}, ppu=3)
    # "local" store sticker
    def sticker(t, r):
        x, y, w, h = r
        t.rect(x, y, w, h, GOLD)
        t.outline(x, y, w, h, GOLD_D)
        t.glyph(STAR5, x + (w - 5) // 2, y + (h - 5) // 2, RED)
    m.cube([8.6, 10.6, 8.8], [11.2, 13.2, 8.95], {"south": sticker, "north": None, "east": GOLD, "west": GOLD, "up": GOLD, "down": GOLD}, ppu=3)
    m.save(flat_display((10, -20, 0), 1.0), gui_light="front")


def vault(collectors):
    name = "collectors_vault" if collectors else "pack_vault"
    m = Model(name, 64, 2, seed=51 if collectors else 52)
    body_c = GOLD if collectors else STEEL
    dark = shade(body_c, 0.55)
    door_c = hexc("2a2d35") if collectors else shade(STEEL, 0.85)
    metal = p_solid(body_c, 5, "brushed_h")
    # feet
    for fx, fz in ((2.5, 3.5), (12, 3.5), (2.5, 11), (12, 11)):
        m.cube([fx, 0, fz], [fx + 1.5, 0.8, fz + 1.5], {"all": p_solid(hexc("1e2026"), 3)})

    def body_side(t, r):
        t.material(r, body_c, 5, "brushed_v")
        t.bevel(r, 1.15, 0.7)

    def body_top(t, r):
        x, y, w, h = r
        t.material(r, body_c, 5, "brushed_h")
        t.bevel(r, 1.15, 0.7)
        pw, ph = w // 2, max(3, h // 4)  # brand plate
        t.rect(x + (w - pw) // 2, y + (h - ph) // 2, pw, ph, GOLD_L if not collectors else hexc("2a2d35"))
        t.outline(x + (w - pw) // 2, y + (h - ph) // 2, pw, ph, dark)

    def front(t, r):
        x, y, w, h = r
        t.material(r, body_c, 5, "brushed_v")
        t.bevel(r, 1.15, 0.7)
    m.cube([2, 0.8, 3], [14, 12.8, 13], {"north": front, "south": body_side, "east": body_side, "west": body_side, "up": body_top, "down": dark})

    def door(t, r):
        x, y, w, h = r
        t.material(r, door_c, 4, "brushed_h")
        t.outline(x, y, w, h, shade(door_c, 0.6))
        t.outline(x + 2, y + 2, w - 4, h - 4, shade(door_c, 1.2))
        for bx, by in ((x + 1, y + 1), (x + w - 2, y + 1), (x + 1, y + h - 2), (x + w - 2, y + h - 2)):
            t.set(bx, by, STEEL_L)
    m.cube([3, 1.8, 2.5], [13, 11.8, 3], {"north": door, "east": door_c, "west": door_c, "up": door_c, "down": door_c}, ppu=2)

    def dial_face(t, r):
        x, y, w, h = r
        t.material(r, STEEL_L if not collectors else GOLD_L, 3)
        cx, cy = x + w / 2, y + h / 2
        t.ring(cx, cy, w / 2 - 1.2, w / 2, shade(STEEL_D, 0.9))
        for k in range(8):
            a = k * math.pi / 4
            t.set(int(cx + math.cos(a) * (w / 2 - 2)), int(cy + math.sin(a) * (w / 2 - 2)), INK)
        t.rect(int(cx) - 1, int(cy) - 1, 2, 2, RED if collectors else INK)
    pixel_disc(m, "z", (7.5, 7), 1.9, 2.5, 4.4, dial_face, p_solid(STEEL_D, 3), ppu=4, faces_out=("-",))
    m.cube([7.4, 6.6, 1.5], [8.6, 7.4, 1.9], {"all": p_solid(INK, 2)})
    # handle lever + hub
    m.cube([10.4, 6.4, 1.9], [11.4, 7.6, 2.5], {"all": p_solid(STEEL_D, 3)})
    m.cube([10.6, 4.5, 1.4], [11.2, 9.5, 1.9], {"all": p_solid(GOLD if collectors else STEEL_L, 3, "brushed_v")})
    # hinges
    for hy in (3, 9):
        m.cube([2.4, hy, 2.3], [3.2, hy + 1.8, 3.1], {"all": p_solid(STEEL_D, 3, "brushed_v")})
    if collectors:  # a red gem crest above the door
        m.cube([7.2, 10.2, 2.2], [8.8, 11.4, 2.5], {"all": p_solid(hexc("d0202a"), 6), "north": lambda t, r: (t.material(r, hexc("e8343c"), 6), t.set(r[0], r[1], WHITE))})
    m.save(block_display(m))


BADGE_COLS = ["a8a878", "f08030", "6890f0", "f8d030", "78c850", "98d8d8", "c03028", "a040a0", "e0c068",
              "a890f0", "f85888", "a8b820", "705898", "7038f8", "b8b8d0"]


def badge_case():
    m = Model("tcg_badge_case", 128, 4, seed=61)
    leather = hexc("7a1d24")

    def tray_top(t, r):
        x, y, w, h = r
        t.material(r, hexc("3a1a40"), 6)  # velvet
        t.outline(x, y, w, h, GOLD)
        t.outline(x + 1, y + 1, w - 2, h - 2, GOLD_D)
        cw, ch = (w - 6) / 5, (h - 6) / 3
        for i in range(15):
            cx, cy = x + 3 + (i % 5 + 0.5) * cw, y + 3 + (i // 5 + 0.5) * ch
            t.disc(cx, cy, min(cw, ch) * 0.42, hexc("2a1030"))

    def leather_face(t, r):
        x, y, w, h = r
        t.material(r, leather, 6)
        t.outline(x, y, w, h, shade(leather, 0.65))
        for xx in range(x + 2, x + w - 2, 2):  # stitching
            t.set(xx, y + 1, GOLD_D)
            t.set(xx, y + h - 2, GOLD_D)
    m.cube([1, 0, 4], [15, 2.6, 12], {"up": tray_top, "north": leather_face, "south": leather_face, "east": leather_face, "west": leather_face,
                                      "down": shade(leather, 0.6)})
    # the 15 badges (raised pins in their slots)
    for i, c in enumerate(BADGE_COLS):
        cx = 1 + 0.75 + (i % 5 + 0.5) * (12.5 / 5)
        cz = 4 + 0.75 + (i // 5 + 0.5) * (6.5 / 3)
        col = hexc(c)

        def pin(t, r, col=col):
            x, y, w, h = r
            t.material(r, col, 6)
            t.outline(x, y, w, h, shade(col, 0.6))
            t.set(x + 1, y + 1, shade(col, 1.4))
        m.cube([cx - 0.75, 2.6, cz - 0.75], [cx + 0.75, 3.0, cz + 0.75], {"up": pin, "north": shade(col, 0.7), "south": shade(col, 0.7),
                                                                           "east": shade(col, 0.7), "west": shade(col, 0.7)}, ppu=4)

    def lid_inner(t, r):
        x, y, w, h = r
        t.material(r, hexc("3a1a40"), 6)
        t.outline(x, y, w, h, GOLD)
        cx, cy = x + w // 2, y + h // 2
        t.disc(cx, cy, min(w, h) * 0.22 + 1, GOLD_D)
        t.disc(cx, cy, min(w, h) * 0.22, GOLD)
        t.glyph(STAR7, cx - 7, cy - 8, hexc("3a1a40"), 2)
    # the open lid standing on the back hinge, leaning back
    m.cube([1, 2.6, 11.4], [15, 12.6, 12.2], {"north": lid_inner, "south": leather_face, "east": leather_face, "west": leather_face, "up": leather_face},
           rot=(22.5, "x", (8, 2.6, 12.2)))
    # clasp
    m.cube([7, 1, 3.7], [9, 2.2, 4], {"all": p_solid(GOLD, 4)})
    m.save(block_display(m))


def medal():
    m = Model("league_medal", 64, 3, seed=71)

    def star(t, r):
        x, y, w, h = r
        t.glyph(STAR7, x + (w - 7) // 2, y + (h - 8) // 2 + 1, GOLD_D)
    # outer disc (rim + engraved field), the raised inner disc with the star
    pixel_disc(m, "z", (8, 5.5), 7.4, 8.6, 8, round_paint(GOLD_L, GOLD, GOLD_D), p_solid(GOLD_D, 4), faces_out=("+", "-"))
    pixel_disc(m, "z", (8, 5.5), 8.6, 9.0, 5, round_paint(hexc("fff0b0"), GOLD, None, star), p_solid(GOLD, 4))

    def ribbon(t, r):
        x, y, w, h = r
        t.material(r, PURPLE, 4)
        for xx in (x, x + w - 1):
            for yy in range(y, y + h):
                t.set(xx, yy, GOLD)
        t.rect(x + w // 2, y, 1, h, GOLD_D)
    rb = {"south": ribbon, "north": ribbon, "east": PURPLE_D, "west": PURPLE_D, "up": PURPLE_D}
    m.cube([5.2, 9.3, 7.8], [7.4, 16, 8.2], rb, rot=(22.5, "z", (6.3, 9.3, 8)))
    m.cube([8.6, 9.3, 7.7], [10.8, 16, 8.1], rb, rot=(-22.5, "z", (9.7, 9.3, 8)))
    m.cube([7, 9, 7.6], [9, 10.4, 8.4], {"all": p_solid(GOLD_D, 4), "south": p_solid(GOLD, 4)})
    m.save(flat_display((0, -18, 0), 1.0), gui_light="front")


def crown():
    m = Model("ultimate_crown", 64, 2, seed=81)

    def band(t, r):
        x, y, w, h = r
        t.material(r, GOLD, 5, "brushed_h")
        t.rect(x, y, w, 1, GOLD_L)
        t.rect(x, y + h - 1, w, 1, GOLD_D)
        for i, c in enumerate((hexc("e8343c"), hexc("2f80ed"), hexc("2ea44f"))):
            gx = x + int((i + 0.5) * w / 3)
            t.rect(gx - 1, y + h // 2 - 1, 2, 2, c)
            t.set(gx - 1, y + h // 2 - 1, WHITE)
    g = p_solid(GOLD, 5, "brushed_v")
    # ermine rim (white fur with black tips)
    def ermine(t, r):
        x, y, w, h = r
        t.material(r, hexc("f4f1ea"), 5)
        for xx in range(x + 1, x + w, 4):
            t.set(xx, y + h // 2, INK)
    m.cube([2.8, 0, 2.8], [13.2, 1.4, 13.2], {"all": ermine})
    for frm, to in (([3, 1.4, 3], [13, 5, 4]), ([3, 1.4, 12], [13, 5, 13]), ([3, 1.4, 4], [4, 5, 12]), ([12, 1.4, 4], [13, 5, 12])):
        m.cube(frm, to, {"all": band, "up": GOLD_L, "down": GOLD_D})
    # velvet cap
    vel = p_solid(hexc("b3262e"), 6)
    m.cube([4, 3, 4], [12, 7, 12], {"all": vel})
    m.cube([5, 7, 5], [11, 8.2, 11], {"all": vel})
    # spikes: corners + side middles, gem tips
    tips = []
    for sx, sz in ((3, 3), (11.6, 3), (3, 11.6), (11.6, 11.6)):
        m.cube([sx, 5, sz], [sx + 1.4, 8.5, sz + 1.4], {"all": g})
        tips.append((sx + 0.7, 8.5, sz + 0.7, hexc("f2f2f2")))
    for frm, to, tip in ((([7.25, 5, 3], [8.75, 10, 4]), None, (8, 10, 3.5)), (([7.25, 5, 12], [8.75, 10, 13]), None, (8, 10, 12.5)),
                         (([3, 5, 7.25], [4, 10, 8.75]), None, (3.5, 10, 8)), (([12, 5, 7.25], [13, 10, 8.75]), None, (12.5, 10, 8))):
        m.cube(frm[0], frm[1], {"all": g})
        tips.append(tip + (hexc("e8343c"),))
    for tx, ty, tz, c in tips:
        m.cube([tx - 0.6, ty, tz - 0.6], [tx + 0.6, ty + 1.2, tz + 0.6], {"all": p_solid(c, 8)})
    # orb + cross on top
    m.cube([7.2, 8.2, 7.2], [8.8, 9.8, 8.8], {"all": g})
    m.cube([7.6, 9.8, 7.6], [8.4, 12, 8.4], {"all": g})
    m.cube([6.9, 10.6, 7.6], [9.1, 11.3, 8.4], {"all": g})
    # front jewel on the band
    m.cube([7, 2.4, 2.6], [9, 4.2, 3], {"all": p_solid(hexc("2f80ed"), 8), "north": lambda t, r: (t.material(r, hexc("4a9af5"), 6), t.set(r[0], r[1], WHITE))})
    m.save(block_display(m))


def bell():
    m = Model("closing_bell", 64, 2, seed=91)
    wood = p_solid(hexc("4a2e1c"), 6, "brushed_h")
    m.cube([3, 0, 3], [13, 1.4, 13], {"all": wood, "up": lambda t, r: (t.material(r, hexc("5a3a24"), 6, "brushed_h"), t.outline(*r, hexc("2e1c10")))})
    brass = p_solid(GOLD, 5, "brushed_v")
    # a round dome: four stacked discs, each smaller, the top one shiny
    pixel_disc(m, "y", (8, 8), 1.4, 2.0, 9.4, round_paint(GOLD_D, shade(GOLD_D, 0.8)), p_solid(GOLD_D, 4))
    for (lo, hi, dia, top) in ((2.0, 4.0, 8.4, GOLD), (4.0, 5.6, 7.2, GOLD), (5.6, 6.8, 5.4, GOLD_L), (6.8, 7.4, 3.2, GOLD_L)):
        pixel_disc(m, "y", (8, 8), lo, hi, dia, round_paint(shade(top, 1.12), top), brass)
    m.cube([7.6, 7.4, 7.6], [8.4, 8.6, 8.4], {"all": p_solid(STEEL, 3)})
    pixel_disc(m, "y", (8, 8), 8.6, 9.3, 2.2, round_paint(STEEL_L, STEEL), p_solid(STEEL_L, 3))
    m.save(block_display(m))


PREFAB = {
    "stone": dict(wall=hexc("9a9a9a"), wall2=hexc("7c7c7c"), ribbon=RED, roof=hexc("5a5f66"), box=hexc("6c7480")),
    "iron": dict(wall=hexc("e4e7ea"), wall2=hexc("c4c9cf"), ribbon=BLUE, roof=hexc("8c96a3"), box=hexc("4f6d9a")),
    "gold": dict(wall=hexc("f0c648"), wall2=hexc("c99a24"), ribbon=WHITE, roof=hexc("9a7414"), box=hexc("7a3fae")),
}


def prefab(tier):
    p = PREFAB[tier]
    m = Model("prefab_shop_" + tier, 64, 2, seed=101 + len(tier))

    def kit_side(t, r):
        x, y, w, h = r
        t.material(r, p["box"], 5)
        t.outline(x, y, w, h, shade(p["box"], 0.6))
        for xx in range(x + 2, x + w - 1, 4):  # blueprint grid
            for yy in range(y + 1, y + h - 1):
                t.set(xx, yy, shade(p["box"], 1.18))
        t.rect(x + w // 2 - 1, y, 3, h, p["ribbon"])

    def kit_top(t, r):
        x, y, w, h = r
        t.material(r, p["box"], 5)
        t.outline(x, y, w, h, shade(p["box"], 0.6))
        t.rect(x + w // 2 - 1, y, 3, h, p["ribbon"])
        t.rect(x, y + h // 2 - 1, w, 3, p["ribbon"])
    m.cube([1, 0, 1], [15, 4, 15], {"north": kit_side, "south": kit_side, "east": kit_side, "west": kit_side, "up": kit_top, "down": shade(p["box"], 0.5)})

    def facade(t, r):
        x, y, w, h = r
        t.material(r, p["wall"], 6)
        for yy in range(y + 2, y + h, 3):  # brick / panel courses
            for xx in range(x, x + w):
                t.set(xx, yy, shade(t.get(xx, yy), 0.9))
        dw = max(4, w // 4)
        t.rect(x + (w - dw) // 2, y + h - int(h * 0.6), dw, int(h * 0.6), hexc("3b2a1c"))  # door
        t.rect(x + (w - dw) // 2 + 1, y + h - int(h * 0.6) + 1, dw - 2, 2, hexc("9ad4ff"))
        for wx in (x + 2, x + w - 2 - max(3, w // 6)):  # windows
            ww = max(3, w // 6)
            t.rect(wx, y + h // 3, ww, max(3, h // 4), hexc("9ad4ff"))
            t.outline(wx, y + h // 3, ww, max(3, h // 4), shade(p["wall"], 0.6))

    def wall(t, r):
        x, y, w, h = r
        t.material(r, p["wall2"], 6)
        for yy in range(y + 2, y + h, 3):
            for xx in range(x, x + w):
                t.set(xx, yy, shade(t.get(xx, yy), 0.9))
        ww = max(3, w // 5)
        t.rect(x + (w - ww) // 2, y + h // 3, ww, max(3, h // 4), hexc("9ad4ff"))
    m.cube([3, 4, 4], [13, 10, 12], {"north": facade, "south": wall, "east": wall, "west": wall, "down": None})
    m.cube([2.4, 10, 3.4], [13.6, 11, 12.6], {"all": p_solid(p["roof"], 5), "up": lambda t, r: (t.material(r, p["roof"], 5), t.bevel(r, 1.2, 0.7))})

    def sign(t, r):
        x, y, w, h = r
        t.material(r, p["ribbon"] if p["ribbon"] != WHITE else GOLD, 3)
        t.outline(x, y, w, h, INK)
        t.text("TCG", x + (w - text_w("TCG")) // 2, y + (h - 5) // 2, INK if p["ribbon"] in (WHITE, GOLD) else WHITE)
    m.cube([5, 11, 3.6], [11, 13, 4.4], {"north": sign, "south": p_solid(p["roof"], 3), "east": INK, "west": INK, "up": INK}, ppu=3)

    def awning(t, r):
        x, y, w, h = r
        for xx in range(w):
            c = p["ribbon"] if (xx // 2) % 2 == 0 else WHITE
            if c == WHITE and p["ribbon"] == WHITE:
                c = GOLD
            for yy in range(h):
                t.set(x + xx, y + yy, shade(c, 1.0 - 0.15 * yy / max(1, h)))
    m.cube([5, 7.6, 2.6], [11, 8.2, 4], {"all": awning}, rot=(22.5, "x", (8, 8.2, 4)))
    m.save(block_display(m))


def giant_card_statue():
    m = Model("giant_card_statue", 64, 2, seed=111)
    marble = lambda t, r: (t.material(r, hexc("1c1c22"), 6), [t.set(r[0] + (i * 7) % max(1, r[2]), r[1] + (i * 3) % max(1, r[3]), hexc("3a3a46")) for i in range(r[2] * r[3] // 6)])
    m.cube([3, 0, 5], [13, 2.4, 11], {"all": marble})
    m.cube([2.8, 2.2, 4.8], [13.2, 2.8, 11.2], {"all": p_solid(GOLD, 4, "brushed_h")})

    def card_face(t, r):
        x, y, w, h = r
        t.rect(x, y, w, h, GOLD)
        t.outline(x, y, w, h, GOLD_D)
        ix, iy, iw, ih = x + 2, y + 2, w - 4, h - 4
        for yy in range(ih):  # holo art window
            for xx in range(iw):
                k = (xx * 0.8 + yy) / (iw * 0.8 + ih)
                c = mix(hexc("ff8ad8"), hexc("7fd8ff"), k)
                t.set(ix + xx, iy + yy, mix(c, WHITE, 0.25 if (xx + yy) % 6 == 0 else 0))
        t.rect(ix, iy, iw, 3, hexc("fff4c8"))  # name bar
        t.glyph(STAR7, ix + (iw - 7) // 2, iy + ih // 2 - 4, WHITE)
        t.rect(ix, iy + ih - 6, iw, 6, hexc("fff4c8"))  # text box
        for yy in (iy + ih - 5, iy + ih - 3):
            t.rect(ix + 1, yy, iw - 3, 1, shade(GOLD_D, 0.8))

    def card_back(t, r):
        x, y, w, h = r
        t.material(r, hexc("2f5fb0"), 5)
        t.outline(x, y, w, h, GOLD_D)
        t.disc(x + w / 2, y + h / 2, min(w, h) * 0.3, hexc("e8343c"))
        t.rect(x + 1, y + h // 2, w - 2, 1, INK)
        t.disc(x + w / 2, y + h / 2, min(w, h) * 0.1, WHITE)
    m.cube([4.6, 3.2, 8.4], [11.4, 14.4, 8.7], {"all": p_solid(GOLD_L, 3), "north": None}, shade_faces=False)  # glow plate
    m.cube([5, 2.8, 7.6], [11, 13.8, 8.4], {"north": card_face, "south": card_back, "east": GOLD_D, "west": GOLD_D, "up": GOLD_D}, ppu=4)
    m.save(block_display(m))


def hof_statue():
    m = Model("hall_of_fame_statue", 64, 2, seed=121)

    def marble(t, r):
        x, y, w, h = r
        t.material(r, hexc("ece8df"), 5)
        for i in range(max(1, w // 3)):
            yy = y + (i * 5) % max(1, h)
            for k in range(min(4, w)):
                t.set(x + (i * 3 + k) % w, min(y + h - 1, yy + k // 2), hexc("c9c3b6"))

    def plinth_front(t, r):
        marble(t, r)
        x, y, w, h = r
        pw, ph = w // 2, max(2, h // 2)
        t.rect(x + (w - pw) // 2, y + (h - ph) // 2, pw, ph, GOLD)
        t.outline(x + (w - pw) // 2, y + (h - ph) // 2, pw, ph, GOLD_D)
    m.cube([2, 0, 2], [14, 3, 14], {"north": plinth_front, "south": marble, "east": marble, "west": marble, "up": marble, "down": hexc("a8a294")})
    m.cube([3, 3, 3], [13, 3.6, 13], {"all": p_solid(GOLD, 4)})
    gold = p_solid(GOLD, 6, "brushed_v")
    goldl = p_solid(GOLD_L, 5)
    m.cube([6.6, 3.6, 7.2], [7.8, 7.6, 8.4], {"all": gold})
    m.cube([8.2, 3.6, 7.2], [9.4, 7.6, 8.4], {"all": gold})
    m.cube([6.2, 7.6, 6.8], [9.8, 11.4, 8.8], {"all": gold, "up": goldl})
    m.cube([7, 11.4, 6.9], [9, 13.4, 8.9], {"all": goldl})
    m.cube([6.8, 13.2, 6.5], [9.2, 13.8, 9.1], {"all": gold})  # cap
    m.cube([7.2, 13.2, 6.1], [8.8, 13.5, 6.6], {"all": gold})  # cap brim (front)
    m.cube([9.8, 10.4, 7.3], [10.9, 14.2, 8.3], {"all": gold}, rot=(-22.5, "z", (9.8, 10.8, 7.8)))  # raised arm
    m.cube([5.1, 8.2, 7.3], [6.2, 11.2, 8.3], {"all": gold})  # other arm
    m.cube([10.3, 13.6, 7.2], [12.1, 15.4, 8.4], {"all": goldl, "north": lambda t, r: (t.material(r, GOLD_L, 4), t.glyph(["#.#", ".#.", "#.#"], r[0] + 0, r[1] + 0, WHITE))},
           rot=(-22.5, "z", (9.8, 10.8, 7.8)))  # the star in the raised hand
    m.save(block_display(m))


def card_slab(name, front_paint, back_paint, edge, raised=None, gui_rot=(0, -22, 0)):
    m = Model(name, 64, 4, seed=zlib.crc32(name.encode()) & 0xFFFF)
    m.cube([1.5, 4, 7.75], [14.5, 12.5, 8.25], {"south": front_paint, "north": back_paint, "east": edge, "west": edge, "up": edge, "down": edge})
    for frm, to, paint in raised or ():
        m.cube(frm, to, {"south": paint, "east": shade(edge, 0.8), "west": shade(edge, 0.8), "up": shade(edge, 0.8), "down": shade(edge, 0.8)})
    m.save(flat_display(gui_rot, 1.0), gui_light="front")


SCRATCH = {"bronze": (hexc("b87333"), hexc("6e3f18")), "silver": (hexc("c9d0d9"), hexc("6b7480")), "gold": (GOLD, GOLD_D)}


def scratch(tier):
    c, d = SCRATCH[tier]

    def front(t, r):
        x, y, w, h = r
        t.vgrad(x, y, w, h, shade(c, 1.15), c, 3)
        t.outline(x, y, w, h, d)
        t.outline(x + 1, y + 1, w - 2, h - 2, shade(c, 1.3))
        t.rect(x + 2, y + 2, w - 4, 7, d)  # title band
        t.text("SCRATCH", x + 4, y + 3, shade(c, 1.45))
        for i in range(3):  # three stars on the title band
            t.glyph(STAR5, x + w - 19 + i * 5, y + 3, GOLD_L if tier != "gold" else WHITE)
        t.rect(x + 2, y + h - 4, w - 4, 2, shade(c, 0.85))

    def back(t, r):
        x, y, w, h = r
        t.material(r, PAPER, 3)
        t.outline(x, y, w, h, d)
        for i in range(5):
            t.rect(x + 3, y + 4 + i * 5, w - 6 - (i * 7) % 12, 1, shade(PAPER, 0.6))

    def coat(t, r):
        x, y, w, h = r
        t.material(r, hexc("b9bec6"), 8)
        for i in range(3):
            px0 = x + 1 + i * (w - 2) // 3
            t.outline(px0, y + 1, (w - 2) // 3 - 1, h - 2, hexc("8e949e"))
            t.glyph(FONT["?"], px0 + ((w - 2) // 3 - 4) // 2, y + (h - 5) // 2, hexc("70757e"))
    card_slab("scratch_card_" + tier, front, back, d, raised=[([3, 5.2, 8.25], [13, 8.4, 8.4], coat)])


def loyalty():
    def front(t, r):
        x, y, w, h = r
        t.material(r, PAPER, 3)
        t.outline(x, y, w, h, shade(PAPER, 0.75))
        t.rect(x + 1, y + 1, w - 2, 7, BLUE)
        t.text("LOYALTY", x + 3, y + 2, WHITE)
        for i in range(10):  # stamp grid: six stamped
            sx, sy = x + 4 + (i % 5) * ((w - 8) // 5), y + 12 + (i // 5) * 9
            t.ring(sx + 3, sy + 3, 2.2, 3.2, shade(PAPER, 0.7))
            if i < 6:
                t.disc(sx + 3, sy + 3, 2.4, RED)
                t.set(sx + 2, sy + 2, shade(RED, 1.4))

    def back(t, r):
        x, y, w, h = r
        t.material(r, hexc("e9eef7"), 3)
        t.outline(x, y, w, h, BLUE)
        t.rect(x, y + h // 2 - 3, w, 6, BLUE)
    card_slab("loyalty_card", front, back, shade(PAPER, 0.8))


def membership():
    def front(t, r):
        x, y, w, h = r
        t.vgrad(x, y, w, h, hexc("26262e"), hexc("0c0c10"), 2)
        t.outline(x, y, w, h, GOLD_D)
        for xx in range(w - 4):  # holo stripe
            k = xx / max(1, w - 4)
            c = mix(mix(CYAN, VIOLET, k), hexc("ff8ad8"), max(0, k * 2 - 1))
            for yy in range(4):
                t.set(x + 2 + xx, y + h - 8 + yy, c)
        t.text("VIP", x + w - 16, y + 4, GOLD)
        for i in range(4):
            t.rect(x + w - 30 + i * 5, y + h // 2 + 1, 4, 1, shade(PAPER, 0.7))

    def back(t, r):
        x, y, w, h = r
        t.material(r, hexc("15151c"), 2)
        t.rect(x, y + 4, w, 5, INK)  # magnetic stripe
        t.rect(x + 3, y + 12, w // 2, 4, PAPER)
        t.outline(x, y, w, h, GOLD_D)

    def chip(t, r):
        x, y, w, h = r
        t.material(r, GOLD, 4)
        t.outline(x, y, w, h, GOLD_D)
        t.rect(x + w // 2, y, 1, h, GOLD_D)
        t.rect(x, y + h // 2, w, 1, GOLD_D)
    card_slab("membership_card", front, back, hexc("2a2a33"), raised=[([3.4, 7.4, 8.25], [6.2, 9.6, 8.36], chip)])


def scroll(name, kind):
    m = Model(name, 64, 3, seed=131 + len(name))
    parch = hexc("e9d9b0")

    def sheet(t, r):
        x, y, w, h = r
        t.material(r, parch, 5)
        for i in range(w):
            t.set(x + i, y, shade(parch, 0.85))
            t.set(x + i, y + h - 1, shade(parch, 0.85))
        if kind == "tower":
            tx, ty = x + w // 2 - 4, y + 4
            t.rect(tx, ty + 4, 8, h - 10, hexc("3b2a5a"))  # the tower
            t.rect(tx + 1, ty + 1, 6, 3, hexc("3b2a5a"))
            t.rect(tx + 2, ty - 1, 1, 2, hexc("3b2a5a"))
            t.rect(tx + 5, ty - 1, 1, 2, hexc("3b2a5a"))
            for yy in range(ty + 6, y + h - 6, 4):
                t.rect(tx + 3, yy, 2, 2, GOLD_L)
            for i in range(6):  # dotted trail to the tower
                t.set(x + 3 + i * 2, y + h - 4 - i, RED)
            t.glyph(["#.#", ".#.", "#.#"], x + w - 9, y + 4, RED, 2)
        else:
            for i in range(w - 8):  # winding route
                yy = int(y + h / 2 + math.sin(i / 3.2) * (h / 4))
                if i % 2 == 0:
                    t.set(x + 4 + i, yy, hexc("7a5430"))
            for k, (fx, fy) in enumerate(((0.25, 0.3), (0.6, 0.7), (0.8, 0.25))):
                t.disc(x + fx * w, y + fy * h, 2.2, (RED, BLUE, hexc("2ea44f"))[k])
            t.glyph(["#.#", ".#.", "#.#"], x + w - 9, y + h - 10, RED, 2)
    m.cube([2.6, 2.6, 7.9], [13.4, 13.4, 8.1], {"south": sheet, "north": p_solid(shade(parch, 0.9), 4), "east": parch, "west": parch})
    wood = p_solid(hexc("7a4e2a"), 5, "brushed_h")
    paper_roll = lambda t, r: (t.material(r, parch, 4), t.bevel(r, 1.08, 0.8))
    for y0 in (1.4, 13):
        octagon(m, [2.2, y0, 7.3], [13.8, y0 + 1.6, 8.7], {"all": paper_roll}, "x", 0.76)
        for ex in (1.2, 13.8):
            octagon(m, [ex, y0 + 0.1, 7.4], [ex + 1, y0 + 1.5, 8.6], {"all": wood}, "x", 0.76)
    if kind == "gym":  # wax seal
        m.cube([9.8, 3.6, 8.1], [11.8, 5.6, 8.4], {"all": p_solid(hexc("b3262e"), 6), "south": lambda t, r: (t.material(r, hexc("c8352e"), 6), t.set(r[0] + 2, r[1] + 2, GOLD_L))}, ppu=3)
    m.save(flat_display((0, -16, 0), 1.0), gui_light="front")


CONVERTED = ["mystery_box", "sealed_case_6", "sealed_case_12", "premium_pack", "local_exclusive_pack", "pack_vault",
             "collectors_vault", "tcg_badge_case", "league_medal", "ultimate_crown", "closing_bell", "prefab_shop_stone",
             "prefab_shop_iron", "prefab_shop_gold", "giant_card_statue", "hall_of_fame_statue", "scratch_card_bronze",
             "scratch_card_silver", "scratch_card_gold", "loyalty_card", "membership_card", "tower_map", "tcg_gym_map"]


def main():
    box_textures()
    mystery_box()
    sealed_case(6)
    sealed_case(12)
    premium_pack()
    local_exclusive_pack()
    vault(False)
    vault(True)
    badge_case()
    medal()
    crown()
    bell()
    for t in PREFAB:
        prefab(t)
    giant_card_statue()
    hof_statue()
    for t in SCRATCH:
        scratch(t)
    loyalty()
    membership()
    scroll("tower_map", "tower")
    scroll("tcg_gym_map", "gym")
    # client/render/Models22SelfTest.MODELS lists the same names (keep both in sync)
    for n in CONVERTED:
        assert (A / "models" / "item" / (n + ".json")).exists(), n
    print("wrote %d models + box textures" % len(CONVERTED))


if __name__ == "__main__":
    main()
