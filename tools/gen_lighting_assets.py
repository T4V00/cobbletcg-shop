#!/usr/bin/env python3
"""1.4.0 (F7) assets: the Lighting collection, 30 ceiling lamps (10 large, 10 medium, 10 small; 10 of them Pokemon-themed)
and 10 other lighting pieces (wall sconce, torchiere, desk lamp, connecting LED strip, neon tube, track spotlight, glow
floor tile, shelf under-light, fairy lights, card light box). Writes textures, block / item models, blockstates, loot
tables and block tags.

All art is our own 16x16 pixel art generated here (no vanilla, Pokemon or other mods' assets). Built to be cheap to
render: every model is a plain baked block model with opaque textures (solid render layer, no cutout / translucency),
glowing parts are unshaded elements ("shade": false) and there is no block entity or renderer. The textures are a small
shared palette (block/lighting/*) so the 40 pieces add few atlas sprites. Models face north (-Z); wall pieces have their
back on the south side (z = 16), ceiling pieces hang from y = 16. Large lamps go beyond their block (model limits
-16..32): up to 3 blocks wide and down into the block below; the block's outline stays in its own block (Java side).
Code: shop/LightingBlocks.java, LampBlock.java, LedStripBlock.java. Texts: tools/gen_lang_14_lighting.py.

Usage: python tools/gen_lighting_assets.py
"""
import json
import math
import random
import importlib.util
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / "common/src/main/resources"
A = ROOT / "assets/tcgshop"
DATA = ROOT / "data"
spec = importlib.util.spec_from_file_location("gt", Path(__file__).resolve().parent / "gen_textures.py")
gt = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gt)
png, hexc = gt.png, gt.hexc


def eol(path):
    """Line ending to write: the one the file already has, else LF."""
    if path.exists():
        return "\r\n" if b"\r\n" in path.read_bytes() else "\n"
    return "\n"


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=1), encoding="utf-8", newline=eol(path))


def merge_tag(path, values):
    """Adds values to a block tag file, keeping what other generators put there."""
    data = json.loads(path.read_text(encoding="utf-8")) if path.exists() else {"replace": False, "values": []}
    for v in values:
        if v not in data["values"]:
            data["values"].append(v)
    write(path, data)


# ================================================================ textures

def cl(v):
    return max(0, min(255, int(v)))


def shade(c, k):
    return (cl(c[0] * k), cl(c[1] * k), cl(c[2] * k), 255)


def mix(c1, c2, t):
    return tuple(cl(c1[i] + (c2[i] - c1[i]) * t) for i in range(3)) + (255,)


def grid(fill):
    return [[fill(x, y) for x in range(16)] for y in range(16)]


def brushed(base, seed, amount=0.12, vertical=True):
    rnd = random.Random(seed)
    cols = [1 - amount / 2 + rnd.random() * amount for _ in range(16)]
    return grid(lambda x, y: shade(base, cols[x if vertical else y] * (1.08 if (y if vertical else x) < 3 else 1.0)))


def noisy(base, seed, amount=0.1):
    rnd = random.Random(seed)
    return grid(lambda x, y: shade(base, 1 - amount / 2 + rnd.random() * amount))


def radial(inner, outer, seed=0, amount=0.05):
    rnd = random.Random(seed)

    def f(x, y):
        d = math.hypot(x - 7.5, y - 7.5) / 10.6
        return shade(mix(inner, outer, min(1, d)), 1 - amount / 2 + rnd.random() * amount)
    return grid(f)


def tex_chain():
    def f(x, y):
        link = (y // 3) % 2
        edge = x in (0, 15) or (y % 3 == 0)
        c = hexc("5A5D63") if link else hexc("3C3F44")
        return shade(c, 0.75) if edge else c
    return grid(f)


def tex_crystal():
    def f(x, y):
        facet = ((x + y) // 4 + (x - y + 16) // 5) % 3
        c = [hexc("E8F7FF"), hexc("C4E8FA"), hexc("FFFFFF")][facet]
        if (x + 2 * y) % 11 == 0:
            c = hexc("FFFFFF")
        return c
    return grid(f)


def tex_glass_clear():
    def f(x, y):
        c = mix(hexc("DDF1F7"), hexc("B9DCE8"), y / 15)
        if 2 <= x <= 4 and 2 <= y <= 9:
            c = hexc("FFFFFF")
        return c
    return grid(f)


def tex_opal():
    rnd = random.Random(31)

    def f(x, y):
        t = 0.5 + 0.5 * math.sin((x * 0.7 + y * 0.4) + math.sin(y * 0.5) * 1.5)
        c = mix(hexc("FFF8EE"), hexc("F1E6F7"), t)
        return shade(c, 0.97 + rnd.random() * 0.05)
    return grid(f)


def tex_paper(base, rib, seed):
    rnd = random.Random(seed)

    def f(x, y):
        if y % 4 == 0:
            return rib
        return shade(base, 0.95 + rnd.random() * 0.08)
    return grid(f)


def tex_neon(core, glow):
    def f(x, y):
        d = abs(y - 7.5)
        return mix(hexc("FFFFFF"), core, min(1, d / 2.5)) if d < 5 else mix(core, glow, (d - 5) / 3)
    return grid(f)


def tex_ball_button():
    def f(x, y):
        d = math.hypot(x - 7.5, y - 7.5)
        if d < 3.5:
            return hexc("F7F7F7") if d < 2.4 else hexc("C8C8C8")
        if d < 5.5:
            return hexc("1C1C1E")
        return hexc("2A2A2E")
    return grid(f)


def tex_ball_red():
    def f(x, y):
        c = mix(hexc("F0412F"), hexc("B8231A"), y / 15)
        if 3 <= x <= 5 and 2 <= y <= 4:
            c = hexc("FF9A8C")
        return c
    return grid(f)


def tex_ball_white():
    return grid(lambda x, y: mix(hexc("FBFBFB"), hexc("D9D9DE"), y / 15))


def tex_great():
    def f(x, y):
        c = mix(hexc("3D7BE0"), hexc("2350A8"), y / 15)
        if (2 <= x <= 4 or 11 <= x <= 13) and y <= 9:
            c = hexc("E8392E")
        return c
    return grid(f)


def tex_ultra():
    def f(x, y):
        c = hexc("26272B")
        if (x in (3, 4, 11, 12) and y <= 10) or (y in (5, 6) and 3 <= x <= 12):
            c = hexc("F4CB2A")
        return c
    return grid(f)


def tex_master():
    def f(x, y):
        c = mix(hexc("8A3FC6"), hexc("5E2394"), y / 15)
        if math.hypot(x - 3.5, y - 5.5) < 2.2 or math.hypot(x - 12.5, y - 5.5) < 2.2:
            c = hexc("E8569B")
        if 6 <= x <= 9 and 3 <= y <= 8 and (x + y) % 2 == 0:
            c = hexc("FFFFFF")
        return c
    return grid(f)


def tex_fire():
    rnd = random.Random(5)

    def f(x, y):
        h = 15 - y + math.sin(x * 1.3) * 2 + rnd.random()
        if h > 12:
            return hexc("FFF2A8")
        if h > 8:
            return hexc("FFB236")
        if h > 4:
            return hexc("F2661C")
        return hexc("C2341A")
    return grid(f)


def tex_water():
    def f(x, y):
        w = math.sin(x * 0.8 + y * 0.3) * 1.5
        band = int((y + w) // 3) % 3
        return [hexc("6CC8F5"), hexc("3D9BE8"), hexc("A8E4FF")][band]
    return grid(f)


def tex_electric():
    def f(x, y):
        c = mix(hexc("FFE14D"), hexc("F7C21E"), y / 15)
        zig = (4 + (y % 6 if (y // 6) % 2 == 0 else 6 - y % 6))
        if abs(x - zig - 3) <= 0:
            c = hexc("FFFFFF")
        return c
    return grid(f)


def tex_leaf():
    def f(x, y):
        c = mix(hexc("5DBB4A"), hexc("2F8A33"), y / 15)
        if x == 7 or x == 8 or (abs((x - 7.5)) == (y % 8) and y > 2):
            c = hexc("A6E07A")
        return c
    return grid(f)


def tex_bud():
    return radial(hexc("FFF0F8"), hexc("F27FB8"), seed=9)


def tex_psychic():
    def f(x, y):
        a = math.atan2(y - 7.5, x - 7.5)
        d = math.hypot(x - 7.5, y - 7.5)
        t = 0.5 + 0.5 * math.sin(a * 2 + d * 0.9)
        return mix(hexc("FF8FD8"), hexc("C23A9E"), t)
    return grid(f)


def tex_dragon_scale():
    def f(x, y):
        row = y // 4
        xx = (x + (2 if row % 2 else 0)) % 4
        yy = y % 4
        c = hexc("4A3F9E") if yy < 3 else hexc("2C2466")
        if xx == 0:
            c = hexc("2C2466")
        if yy == 0 and xx in (1, 2):
            c = hexc("6E63C9")
        return c
    return grid(f)


def tex_dragon_glow():
    return radial(hexc("E6FFFB"), hexc("3FD9C9"), seed=14)


def tex_booster():
    def f(x, y):
        if y <= 1 or y >= 14:
            return hexc("B9BEC6") if x % 2 else hexc("8F959E")  # crimped foil edges
        t = ((x + y) % 12) / 12
        c = mix(hexc("FF6A6A"), hexc("6AC8FF"), t) if t < 0.5 else mix(hexc("6AC8FF"), hexc("FFE36A"), (t - 0.5) * 2)
        if 6 <= y <= 9 and 4 <= x <= 11:
            c = hexc("1F2433") if y in (6, 9) or x in (4, 11) else hexc("FFFFFF")
        return c
    return grid(f)


def tex_card_light():
    def f(x, y):
        if x in (0, 15) or y in (0, 15):
            return hexc("D4A72C")
        if x in (1, 14) or y in (1, 14):
            return hexc("F5D35C")
        if 3 <= x <= 12 and 3 <= y <= 9:  # art window: a soft starburst
            d = math.hypot(x - 7.5, y - 6)
            a = math.atan2(y - 6, x - 7.5)
            ray = 0.5 + 0.5 * math.cos(a * 6)
            return mix(hexc("FFFFFF"), hexc("8FD3FF"), min(1, d / 5.5) * (0.6 + 0.4 * ray))
        if 11 <= y <= 12 and 3 <= x <= 12:
            return hexc("C9C2B0") if x % 3 else hexc("FFFDF5")
        return hexc("FFF9E8")
    return grid(f)


def tex_glow_tile():
    def f(x, y):
        if x in (0, 15) or y in (0, 15):
            return hexc("2B3038")
        if x in (7, 8) or y in (7, 8):
            return hexc("3A414C")
        d = min(abs(x % 8 - 3.5), abs(y % 8 - 3.5))
        return mix(hexc("FFFFFF"), hexc("9EE7FF"), min(1, (3.5 - d) / 3.5 * 0.2 + math.hypot(x % 8 - 3.5, y % 8 - 3.5) / 5))
    return grid(f)


def tex_led():
    return grid(lambda x, y: hexc("FFFFFF") if x % 4 == 1 else hexc("D8F4FF"))


def tex_banker():
    def f(x, y):
        c = mix(hexc("2E9E5B"), hexc("17663A"), y / 15)
        if y in (1, 2) and x % 3 != 0:
            c = hexc("6FD69A")
        return c
    return grid(f)


TEX = {
    "brass": lambda: brushed(hexc("C9A23E"), 1),
    "brass_dark": lambda: brushed(hexc("8E6B22"), 2),
    "gold": lambda: brushed(hexc("F2C94C"), 3, 0.18),
    "chrome": lambda: brushed(hexc("C9CED6"), 4, 0.2, vertical=False),
    "black_iron": lambda: noisy(hexc("2E3036"), 5, 0.14),
    "copper": lambda: brushed(hexc("C87A4A"), 6),
    "white_enamel": lambda: noisy(hexc("F2F0EA"), 7, 0.05),
    "chain": tex_chain,
    "glow_warm": lambda: radial(hexc("FFFBE6"), hexc("FFD27A"), 8),
    "glow_white": lambda: radial(hexc("FFFFFF"), hexc("E4F1FF"), 10),
    "crystal": tex_crystal,
    "glass_clear": tex_glass_clear,
    "opal": tex_opal,
    "frosted": lambda: noisy(hexc("F4F7FA"), 11, 0.08),
    "neon_pink": lambda: tex_neon(hexc("FF4FB8"), hexc("C21F82")),
    "neon_cyan": lambda: tex_neon(hexc("3FE6FF"), hexc("1A9FC2")),
    "neon_purple": lambda: tex_neon(hexc("B06BFF"), hexc("6F2FC2")),
    "paper": lambda: tex_paper(hexc("FBF4E2"), hexc("D9CDB0"), 13),
    "paper_red": lambda: tex_paper(hexc("E84A3C"), hexc("A82A20"), 15),
    "shade_black": lambda: noisy(hexc("1E1F24"), 17, 0.12),
    "ball_red": tex_ball_red,
    "ball_white": tex_ball_white,
    "ball_button": tex_ball_button,
    "ball_band": lambda: noisy(hexc("1C1C1E"), 18, 0.08),
    "great_blue": tex_great,
    "ultra_black": tex_ultra,
    "master_purple": tex_master,
    "fire_glow": tex_fire,
    "water_glow": tex_water,
    "electric_glow": tex_electric,
    "leaf_green": tex_leaf,
    "bud_pink": tex_bud,
    "psychic_glow": tex_psychic,
    "dragon_scale": tex_dragon_scale,
    "dragon_glow": tex_dragon_glow,
    "booster_foil": tex_booster,
    "card_light": tex_card_light,
    "glow_tile": tex_glow_tile,
    "led": tex_led,
    "banker_green": tex_banker,
}


def t(name):
    return "tcgshop:block/lighting/" + name


# ================================================================ model geometry

FACES = ["north", "south", "east", "west", "up", "down"]


def _span(a0, a1):
    """UV span on one axis: the element's own span, wrapped into the 16-px sprite (never outside it)."""
    w = min(16.0, abs(a1 - a0))
    u = a0 % 16
    if u + w > 16:
        u = 16 - w
    return round(u, 3), round(u + w, 3)


def uv(face, f, to):
    x0, y0, z0 = f
    x1, y1, z1 = to
    if face in ("north", "south"):
        u0, u1 = _span(x0, x1)
        v0, v1 = _span(16 - y1, 16 - y0)
    elif face in ("east", "west"):
        u0, u1 = _span(z0, z1)
        v0, v1 = _span(16 - y1, 16 - y0)
    else:
        u0, u1 = _span(x0, x1)
        v0, v1 = _span(z0, z1)
    return [u0, v0, u1, v1]


def r3(v):
    return [round(c, 3) for c in v]


def E(f, to, tex, glow=False, faces=None, rot=None, full_uv=False, cull=False):
    """One element. tex: texture key for every face, or dict face -> key ('*' = default). glow = unshaded."""
    if isinstance(tex, str):
        tex = {"*": tex}
    f, to = r3(f), r3(to)
    fs = {}
    for n in faces or FACES:
        k = tex.get(n, tex.get("*"))
        if not k:
            continue
        fs[n] = {"texture": "#" + k, "uv": [0, 0, 16, 16] if full_uv else uv(n, f, to)}
        if cull:
            fs[n]["cullface"] = n
    e = {"from": f, "to": to, "faces": fs}
    if glow:
        e["shade"] = False
    if rot:
        e["rotation"] = rot
    return e


def box(cx, cz, y0, y1, rx, rz=None, tex="brass", glow=False, rot=None, faces=None):
    rz = rx if rz is None else rz
    return E([cx - rx, y0, cz - rz], [cx + rx, y1, cz + rz], tex, glow, faces=faces, rot=rot)


def rod(y0, y1, tex="chain", cx=8, cz=8, w=0.5):
    return box(cx, cz, y0, y1, w, tex=tex)


def canopy(tex="brass", r=2.5):
    return [box(8, 8, 15, 16, r, tex=tex)]


def disc(cx, cz, y0, y1, r, tex, glow=False):
    """An octagon-ish disc: two crossing boxes (a single box when small)."""
    if r <= 1.6:
        return [box(cx, cz, y0, y1, r, tex=tex, glow=glow)]
    k = r * 0.62
    return [box(cx, cz, y0, y1, r, k, tex=tex, glow=glow), box(cx, cz, y0, y1, k, r, tex=tex, glow=glow)]


def ball(cx, cy, cz, r, top, bottom=None, glow=False, band=None):
    """A sphere-ish ball of 3 slices (top / middle / bottom); bottom texture for the lower half; band = a ring at the middle."""
    bottom = bottom or top
    out = []
    out += disc(cx, cz, cy + r * 0.62, cy + r, r * 0.62, top, glow)
    out += disc(cx, cz, cy, cy + r * 0.62, r, top, glow)
    out += disc(cx, cz, cy - r * 0.62, cy, r, bottom, glow)
    out += disc(cx, cz, cy - r, cy - r * 0.62, r * 0.62, bottom, glow)
    if band:
        out += disc(cx, cz, cy - 0.5, cy + 0.5, r + 0.25, band)
    return out


def poke_ball(cx, cy, cz, r, top):
    """A Poke Ball style ball: top colour, white bottom, black band, a white button on all four sides."""
    out = ball(cx, cy, cz, r, top, "ball_white", band="ball_band")
    b = max(1.0, r * 0.32)
    out.append(E([cx - b, cy - b, cz - r - 0.4], [cx + b, cy + b, cz + r + 0.4], {"north": "ball_button", "south": "ball_button"},
                 faces=["north", "south"], full_uv=True))
    out.append(E([cx - r - 0.4, cy - b, cz - b], [cx + r + 0.4, cy + b, cz + b], {"east": "ball_button", "west": "ball_button"},
                 faces=["east", "west"], full_uv=True))
    return out


def ring(cx, cz, y0, y1, r, th, tex, glow=False, round_=True):
    """A horizontal ring: a square of 4 bars, plus the same square turned 45 degrees (reads as round)."""
    bars = [
        E([cx - r, y0, cz - r], [cx + r, y1, cz - r + th], tex, glow),
        E([cx - r, y0, cz + r - th], [cx + r, y1, cz + r], tex, glow),
        E([cx - r, y0, cz - r + th], [cx - r + th, y1, cz + r - th], tex, glow),
        E([cx + r - th, y0, cz - r + th], [cx + r, y1, cz + r - th], tex, glow),
    ]
    if round_:
        k = r * 0.83
        for b in [
            E([cx - k, y0, cz - k], [cx + k, y1, cz - k + th], tex, glow),
            E([cx - k, y0, cz + k - th], [cx + k, y1, cz + k], tex, glow),
            E([cx - k, y0, cz - k + th], [cx - k + th, y1, cz + k - th], tex, glow),
            E([cx + k - th, y0, cz - k + th], [cx + k, y1, cz + k - th], tex, glow),
        ]:
            b["rotation"] = {"origin": [cx, (y0 + y1) / 2, cz], "axis": "y", "angle": 45}
            bars.append(b)
    return bars


def cone(cx, cz, ytop, ybot, rtop, rbot, steps, tex, glow=False):
    """Stacked discs from radius rtop at ytop to rbot at ybot."""
    out = []
    for i in range(steps):
        a, b = i / steps, (i + 1) / steps
        y_hi = ytop + (ybot - ytop) * a
        y_lo = ytop + (ybot - ytop) * b
        r = rtop + (rbot - rtop) * (a + b) / 2
        out += disc(cx, cz, min(y_hi, y_lo), max(y_hi, y_lo), r, tex, glow)
    return out


def circle(n, r, start=0.0):
    return [(8 + r * math.cos(start + 2 * math.pi * i / n), 8 + r * math.sin(start + 2 * math.pi * i / n)) for i in range(n)]


# ================================================================ the 40 models

def large():
    M = {}
    # crystal chandelier: brass frame, two crystal tiers with drops, candle bulbs and a big crystal heart
    e = canopy() + [rod(8, 15)] + disc(8, 8, -6, 8, 1, "brass")
    e += ring(8, 8, 0, 1.5, 11, 1, "brass") + ring(8, 8, -6, -4.5, 6.5, 1, "brass")
    e += [box(x, z, -4, 0, 0.5, tex="crystal", glow=True) for x, z in circle(8, 10.5)]
    e += [box(x, z, -10, -6, 0.5, tex="crystal", glow=True) for x, z in circle(4, 6, math.pi / 4)]
    e += [box(x, z, 1.5, 4, 0.5, tex="glow_warm", glow=True) for x, z in circle(4, 10.5)]
    e += ball(8, -1, 8, 3, "crystal", glow=True) + cone(8, 8, -6, -13, 2, 0.5, 3, "crystal", glow=True)
    M["lamp_crystal_chandelier"] = e
    # brass chandelier: baluster column, eight arms with cups, candles and flames
    e = canopy() + [rod(9, 15)]
    e += disc(8, 8, 6, 9, 1.5, "brass") + disc(8, 8, 2, 6, 2.5, "brass_dark") + disc(8, 8, -3, 2, 3, "brass") + disc(8, 8, -8, -3, 1.5, "brass_dark")
    e += [box(8, 8, -6.5, -5.5, 1.5, tex="gold")]
    arm_x = E([-3, -1.5, 7.5], [19, -0.5, 8.5], "brass")
    arm_z = E([7.5, -1.5, -3], [8.5, -0.5, 19], "brass")
    e += [arm_x, arm_z]
    for a in (dict(arm_x), dict(arm_z)):
        a = json.loads(json.dumps(a))
        a["rotation"] = {"origin": [8, -1, 8], "axis": "y", "angle": 45}
        e.append(a)
    for x, z in circle(8, 11):
        e += [box(x, z, -0.5, 1, 1.25, tex="brass_dark"), box(x, z, 1, 4, 0.5, tex="white_enamel"),
              box(x, z, 4, 5.5, 0.4, tex="glow_warm", glow=True)]
    M["lamp_brass_chandelier"] = e
    # halo ring: two floating light rings on four fine cables
    e = []
    for x, z in [(8, -6), (8, 22), (-6, 8), (22, 8)]:
        e.append(rod(0.5, 16, "black_iron", x, z, 0.25))
    e += ring(8, 8, -1, 0.5, 14.5, 1.5, "black_iron") + ring(8, 8, -1, 0, 13, 1, "glow_white", glow=True)
    e += ring(8, 8, -6, -4.5, 8.5, 1.25, "black_iron") + ring(8, 8, -6, -5, 7.25, 0.8, "glow_white", glow=True)
    e += [rod(-4.5, -1, "black_iron", 8, -0.5, 0.25), rod(-4.5, -1, "black_iron", 8, 16.5, 0.25)]
    # centre: canopy, stem and four spokes out to the big ring (so the lamp's own block is not empty)
    e += canopy("black_iron", 2) + [rod(-0.5, 15, "black_iron", w=0.6), box(8, 8, -1, 1, 1.5, tex="glow_white", glow=True)]
    e += [E([-6, -0.5, 7.75], [22, 0, 8.25], "black_iron"), E([7.75, -0.5, -6], [8.25, 0, 22], "black_iron")]
    M["lamp_halo_ring"] = e
    # art deco tiers: stepped frosted glass tiers with gold bands and a finial
    e = canopy("gold") + [rod(5, 15, "gold")]
    for (y0, y1, r) in [(1, 5, 10), (-4, 1, 7.5), (-9, -4, 5)]:
        e += [box(8, 8, y0, y1, r, tex="frosted", glow=True), box(8, 8, y1 - 0.75, y1, r + 0.5, tex="gold"),
              box(8, 8, y0, y0 + 0.75, r + 0.5, tex="gold")]
        e += [box(8, 8, y0, y1, r + 0.3, 0.4, tex="gold"), box(8, 8, y0, y1, 0.4, r + 0.3, tex="gold")]
    e += cone(8, 8, -9, -14, 2, 0.5, 2, "gold")
    M["lamp_art_deco_tiers"] = e
    # industrial cluster: a rail with five caged edison pendants of different lengths
    e = canopy("black_iron", 2) + [E([-7, 14, 7], [23, 15, 9], "black_iron")]
    for i, x in enumerate([-4, 2, 8, 14, 20]):
        drop = [6, 2, -3, 3, 7][i]
        e += [rod(drop + 5, 14, "black_iron", x, 8, 0.25), box(x, 8, drop + 4, drop + 5, 1.5, tex="black_iron"),
              box(x, 8, drop - 1, drop + 4, 1, tex="glow_warm", glow=True), box(x, 8, drop - 1.5, drop - 1, 1.5, tex="black_iron")]
        e += [rod(drop - 1, drop + 4, "black_iron", x + sx, 8 + sz, 0.2) for sx, sz in [(-1.5, -1.5), (1.5, -1.5), (-1.5, 1.5), (1.5, 1.5)]]
    M["lamp_industrial_cluster"] = e
    # grand paper lantern: a big round rice-paper lantern with black rims
    e = [rod(6, 16, "black_iron", w=0.3)] + ball(8, -4, 8, 10, "paper", glow=True)
    e += disc(8, 8, 5, 6.5, 4, "shade_black") + disc(8, 8, -14.5, -13, 4, "shade_black")
    M["lamp_grand_paper_lantern"] = e
    # grand dome: a huge black dome with a brass rim and a glowing underside
    e = canopy("black_iron") + [rod(8, 15, "black_iron")] + cone(8, 8, 8, -4, 2.5, 14, 4, "black_iron")
    e += disc(8, 8, -4.75, -4.25, 13.5, "glow_warm", True) + ring(8, 8, -5, -3.5, 15, 1, "brass")
    M["lamp_grand_dome"] = e
    # Master Ball chandelier: a big Master Ball style globe in a gold ring with four glowing orbs
    e = canopy("gold") + [rod(5, 15)] + poke_ball(8, -4, 8, 9, "master_purple")
    e += ring(8, 8, -4.75, -3.25, 14.5, 1, "gold")
    e += [box(x, z, -5.5, -2.5, 1.5, tex="glow_white", glow=True) for x, z in circle(4, 14)]
    e += [box(8, 8, 4.5, 5.5, 3, tex="gold"), box(8, 8, -14, -13, 2, tex="gold")]
    M["lamp_master_ball_chandelier"] = e
    # booster chandelier: eight glowing booster packs around a brass ring and a warm core
    e = canopy() + [rod(4, 15)] + ring(8, 8, 2, 3, 11, 1, "brass") + ball(8, -2, 8, 3, "glow_warm", glow=True)
    for i, (x, z) in enumerate(circle(8, 11)):
        if i % 2 == 0:
            radial_x = abs(x - 8) > abs(z - 8)
            f = [x - 0.5, -6, z - 2.5] if radial_x else [x - 2.5, -6, z - 0.5]
            to = [x + 0.5, 2, z + 2.5] if radial_x else [x + 2.5, 2, z + 0.5]
            e.append(E(f, to, "booster_foil", True, full_uv=True))
        else:
            p = E([x - 2.5, -6, z - 0.5], [x + 2.5, 2, z + 0.5], "booster_foil", True, full_uv=True)
            p["rotation"] = {"origin": [x, -2, z], "axis": "y", "angle": 45 if (x - 8) * (z - 8) < 0 else -45}
            e.append(p)
    e += [rod(-2, 4, "brass", 8, 8, 0.5)]
    M["lamp_booster_chandelier"] = e
    # dragon chandelier: scaled body with horns, two swept wings with glowing gems and a glowing heart orb
    e = canopy("brass_dark") + [rod(8, 15, "brass_dark")] + disc(8, 8, -2, 8, 2.5, "dragon_scale")
    e += [E([6, 8, 7.5], [7, 10, 8.5], "brass_dark"), E([9, 8, 7.5], [10, 10, 8.5], "brass_dark")]
    wl = E([-10, 0, 5], [6, 2, 11], "dragon_scale")
    wl["rotation"] = {"origin": [6, 1, 8], "axis": "z", "angle": -22.5}
    wr = E([10, 0, 5], [26, 2, 11], "dragon_scale")
    wr["rotation"] = {"origin": [10, 1, 8], "axis": "z", "angle": 22.5}
    e += [wl, wr]
    e += [box(-7, 8, -6, -3, 1.25, tex="dragon_glow", glow=True), box(23, 8, -6, -3, 1.25, tex="dragon_glow", glow=True)]
    e += [rod(-3, 4, "chain", -7, 8, 0.25), rod(-3, 4, "chain", 23, 8, 0.25)]
    e += ball(8, -6, 8, 4, "dragon_glow", glow=True) + [box(8, 8, -12, -10, 0.75, tex="dragon_glow", glow=True)]
    M["lamp_dragon_chandelier"] = e
    return M


def medium():
    M = {}
    M["lamp_glass_globe"] = canopy() + [rod(9, 15)] + disc(8, 8, 8.5, 9.5, 2, "brass") + ball(8, 3, 8, 5.5, "glass_clear", glow=True)
    M["lamp_brass_dome"] = canopy() + [rod(10, 15)] + cone(8, 8, 10, 3, 2, 7, 3, "brass") + disc(8, 8, 2.5, 3, 6.5, "glow_warm", True)
    e = [rod(4, 16, "black_iron", 3, 8, 0.25), rod(4, 16, "black_iron", 13, 8, 0.25)]
    e += ring(8, 8, 2, 3, 7, 1, "neon_pink", True) + ring(8, 8, 5, 6, 5, 0.8, "neon_cyan", True)
    e += [E([2.5, 3, 7.5], [13.5, 4, 8.5], "black_iron")]
    M["lamp_neon_ring"] = e
    e = canopy("gold") + [rod(7, 15, "gold")] + [box(8, 8, 6, 7, 2, tex="gold")]
    for (y0, y1, w) in [(0, 2, 6), (2, 4, 4.5), (4, 6, 3)]:
        e += [box(8, 8, y0, y1, w, 0.5, tex="frosted", glow=True), box(8, 8, y0, y1, 0.5, w, tex="frosted", glow=True)]
    e += [box(8, 8, -0.5, 0, 6.5, 0.7, tex="gold"), box(8, 8, -0.5, 0, 0.7, 6.5, tex="gold")]
    M["lamp_deco_fan"] = e
    e = canopy("black_iron", 2) + [rod(10, 15, "black_iron", w=0.3), box(8, 8, 9, 10, 3, tex="black_iron"),
                                   box(8, 8, 1, 2, 3, tex="black_iron"), box(8, 8, 5, 5.5, 3.2, tex="black_iron")]
    e += [rod(1, 10, "black_iron", 8 + sx, 8 + sz, 0.3) for sx, sz in [(-3, -3), (3, -3), (-3, 3), (3, 3)]]
    e += [box(8, 8, 2, 8, 1.5, tex="glow_warm", glow=True), box(8, 8, 8, 9, 1, tex="brass")]
    M["lamp_cage_pendant"] = e
    e = [rod(9, 16, "black_iron", w=0.3)] + ball(8, 3, 8, 6, "paper_red", glow=True)
    e += disc(8, 8, 8.5, 9.5, 2.5, "shade_black") + disc(8, 8, -3.5, -2.5, 2.5, "shade_black") + [rod(-7, -3.5, "gold", w=0.5)]
    M["lamp_paper_lantern"] = e
    M["lamp_poke_ball_pendant"] = canopy() + [rod(8, 15)] + poke_ball(8, 3, 8, 5, "ball_red")
    M["lamp_great_ball_pendant"] = canopy("chrome") + [rod(8, 15)] + poke_ball(8, 3, 8, 5, "great_blue")
    e = canopy("black_iron", 2) + [rod(11, 15, "black_iron", w=0.3), box(8, 8, 10, 11, 1, tex="black_iron")]
    e += [box(8, 8, 8.5, 10, 4.5, tex="black_iron"), box(8, 8, 0, 1.5, 4.5, tex="black_iron"),
          box(8, 8, 1.5, 8.5, 3.8, tex="fire_glow", glow=True)]
    e += [rod(1.5, 8.5, "black_iron", 8 + sx, 8 + sz, 0.6) for sx, sz in [(-4, -4), (4, -4), (-4, 4), (4, 4)]]
    e += [box(8, 8, 3, 7, 1.5, tex="glow_warm", glow=True)]
    M["lamp_fire_lantern"] = e
    e = canopy("chrome", 2) + [rod(12, 15, "chrome", w=0.3)] + disc(8, 8, 11, 12, 1.5, "chrome")
    for (y0, y1, r) in [(9, 11, 1.2), (7, 9, 2.2), (5, 7, 3.4), (3, 5, 4.6), (1, 3, 5.2), (-1, 1, 4.4), (-2, -1, 2.6)]:
        e += disc(8, 8, y0, y1, r, "water_glow", True)
    M["lamp_water_drop"] = e
    return M


def small():
    M = {}
    e = [box(8, 8, 15, 16, 1.5, tex="chrome"), rod(10, 15, "chrome", w=0.25)]
    for (y0, y1, r) in [(9, 10, 0.75), (7, 9, 1.5), (5, 7, 2.25), (3.5, 5, 1.5), (2.5, 3.5, 0.6)]:
        e += disc(8, 8, y0, y1, r, "crystal", True)
    M["lamp_crystal_drop"] = e
    M["lamp_brass_bell"] = canopy("brass", 1.5) + [rod(11, 15)] + cone(8, 8, 11, 5, 1.5, 4.5, 3, "brass") + disc(8, 8, 4.5, 5, 4, "glow_warm", True) \
        + [box(8, 8, 3.5, 4.5, 0.75, tex="brass_dark")]
    e = [box(8, 8, 15, 16, 1.25, tex="black_iron"), rod(11, 15, "black_iron", w=0.25), box(8, 8, 9, 11, 1, tex="brass"),
         box(8, 8, 4, 9, 1.5, tex="glow_warm", glow=True), box(8, 8, 3, 4, 1, tex="glow_warm", glow=True)]
    M["lamp_edison_bulb"] = e
    M["lamp_scandi_cone"] = [box(8, 8, 15, 16, 1.25, tex="white_enamel"), rod(12, 15, "black_iron", w=0.25),
                             box(8, 8, 11, 12, 1.25, tex="copper")] + cone(8, 8, 11, 4, 1.25, 3.75, 4, "white_enamel") \
        + disc(8, 8, 3.5, 4, 3.25, "glow_white", True)
    M["lamp_frosted_cube"] = [box(8, 8, 15, 16, 1.25, tex="gold"), rod(11, 15, "gold", w=0.25), box(8, 8, 10, 11, 2, tex="gold"),
                              box(8, 8, 4, 10, 3, tex="frosted", glow=True), box(8, 8, 3.5, 4, 2, tex="gold")]
    M["lamp_opal_orb"] = [box(8, 8, 15, 16, 1.25, tex="brass"), rod(10, 15, "brass", w=0.25), box(8, 8, 9.5, 10.5, 1, tex="brass")] \
        + ball(8, 6, 8, 3.5, "opal", glow=True)
    M["lamp_ultra_ball_pendant"] = [box(8, 8, 15, 16, 1.25, tex="black_iron"), rod(10, 15, "chain", w=0.4)] \
        + poke_ball(8, 6, 8, 3.5, "ultra_black")
    e = [box(8, 8, 15, 16, 1.25, tex="black_iron"), rod(12, 15, "black_iron", w=0.25), box(8, 8, 10, 12, 1.25, tex="chrome"),
         box(8, 8, 4, 10, 2, tex="electric_glow", glow=True), box(8, 8, 3, 4, 1.25, tex="electric_glow", glow=True)]
    bl = E([4, 6, 7.75], [6, 9, 8.25], "electric_glow", True)
    bl["rotation"] = {"origin": [6, 7.5, 8], "axis": "z", "angle": 22.5}
    br = E([10, 6, 7.75], [12, 9, 8.25], "electric_glow", True)
    br["rotation"] = {"origin": [10, 7.5, 8], "axis": "z", "angle": -22.5}
    M["lamp_electric_bulb"] = e + [bl, br]
    e = [box(8, 8, 15, 16, 1.25, tex="leaf_green"), rod(10, 15, "leaf_green", w=0.3), box(8, 8, 4, 9, 2, tex="bud_pink", glow=True)]
    for axis, sgn, f, to in [("x", 1, [6, 4, 4], [10, 9, 5]), ("x", -1, [6, 4, 11], [10, 9, 12]),
                             ("z", -1, [4, 4, 6], [5, 9, 10]), ("z", 1, [11, 4, 6], [12, 9, 10])]:
        lf = E(f, to, "leaf_green")
        lf["rotation"] = {"origin": [8, 4, 8], "axis": axis, "angle": 22.5 * sgn}
        e.append(lf)
    e += [box(8, 8, 3, 4, 2.5, tex="leaf_green")]
    M["lamp_grass_bud"] = e
    e = [box(8, 8, 15, 16, 1.25, tex="gold"), rod(10, 15, "gold", w=0.25)] + ball(8, 6, 8, 3, "psychic_glow", glow=True)
    tilt = ring(8, 8, 5.75, 6.25, 4.5, 0.5, "gold", round_=False)
    for b in tilt:
        b["rotation"] = {"origin": [8, 6, 8], "axis": "x", "angle": 22.5}
    M["lamp_psychic_orb"] = e + tilt
    return M


def forms():
    M = {}
    M["light_wall_sconce"] = [E([6, 3, 15], [10, 11, 16], "brass"), E([7.5, 6, 12], [8.5, 7, 15], "brass"),
                              box(8, 12, 7, 8.5, 2, tex="brass"), box(8, 12, 8.5, 9.5, 1, tex="glow_warm", glow=True),
                              box(8, 12, 9, 14, 3, tex="frosted", glow=True), box(8, 12, 13.5, 14, 3.25, tex="brass")]
    M["light_torchiere"] = disc(8, 8, 0, 1, 4, "black_iron") + [box(8, 8, 1, 2, 2, tex="brass"), rod(2, 13, "brass", w=0.6)] \
        + cone(8, 8, 13, 16, 2, 5, 3, "brass") + disc(8, 8, 15.5, 16, 4.25, "glow_warm", True)
    M["light_desk_lamp"] = [E([4, 0, 5], [12, 1.5, 13], "brass"), E([5, 1.5, 6], [11, 2, 12], "brass_dark"), rod(2, 8, "brass", 8, 9, 0.6),
                            E([3, 8, 4], [13, 12, 10], "banker_green"), E([3.5, 7.5, 4.5], [12.5, 8, 9.5], "glow_warm", True),
                            E([7.5, 6, 9], [8.5, 8, 10], "brass")]
    M["light_led_strip_center"] = [E([6, 0, 6], [10, 0.5, 10], "black_iron"), E([6.5, 0.5, 6.5], [9.5, 1, 9.5], "led", True)]
    M["light_led_strip_side"] = [E([6.5, 0, 0], [9.5, 0.5, 6], "black_iron"), E([7, 0.5, 0], [9, 1, 6], "led", True)]
    M["light_neon_tube"] = [E([0, 7.5, 15.5], [16, 8.5, 16], "black_iron"), E([0, 7, 13], [16, 9, 15], "neon_pink", True)] \
        + [E([x, 6.5, 12.75], [x + 1, 9.5, 16], "black_iron") for x in (2, 7.5, 13)]
    head = [E([5, 6, 4], [11, 12, 11], {"*": "black_iron", "north": "glow_white"}),
            E([5.5, 6.5, 3.5], [10.5, 11.5, 4], {"north": "glow_white"}, True, faces=["north"], full_uv=True)]
    for h in head:
        h["rotation"] = {"origin": [8, 12, 8], "axis": "x", "angle": -22.5}
    M["light_track_spotlight"] = [E([1, 14.5, 6.5], [15, 16, 9.5], "black_iron"), E([7.5, 12, 7.5], [8.5, 14.5, 8.5], "chrome")] + head
    M["light_glow_tile"] = [E([0, 0, 0], [16, 16, 16], "glow_tile", True, full_uv=True, cull=True)]
    M["light_shelf_underlight"] = [E([1, 14.5, 5], [15, 16, 11], "chrome"), E([1.5, 14, 5.5], [14.5, 14.5, 10.5], "glow_white", True)]
    e = []
    wire = [(0, 4, 13), (4, 8, 12), (8, 12, 12), (12, 16, 13)]
    for x0, x1, y in wire:
        e.append(E([x0, y, 15], [x1, y + 0.5, 15.5], "black_iron"))
        e.append(E([x0, y - 4, 15], [x1, y - 3.5, 15.5], "black_iron"))
    bulbs = ["glow_warm", "neon_pink", "neon_cyan", "electric_glow", "leaf_green", "neon_purple", "glow_warm", "bud_pink"]
    for i, x in enumerate([2, 6, 10, 14]):
        y = 13 if x in (2, 14) else 12
        e.append(E([x - 0.5, y - 1.5, 14.5], [x + 0.5, y, 15.5], bulbs[i], True))
        e.append(E([x - 0.5 + 0.5, y - 5.5, 14.5], [x + 1, y - 4, 15.5], bulbs[i + 4], True))
    M["light_fairy_lights"] = e
    M["light_card_lightbox"] = [E([2, 1, 14], [14, 15, 16], "black_iron"),
                                E([3, 2, 13.5], [13, 14, 14], {"north": "card_light"}, True, faces=["north"], full_uv=True)]
    return M


# ================================================================ files

PAPER = ["lamp_grand_paper_lantern", "lamp_paper_lantern", "lamp_grass_bud"]
ROT = {"north": 0, "east": 90, "south": 180, "west": 270}


def model_json(elements):
    keys = []
    for e in elements:
        for f in e["faces"].values():
            k = f["texture"][1:]
            if k not in keys:
                keys.append(k)
    tex = {k: t(k) for k in keys}
    tex["particle"] = tex[keys[0]]
    return {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": tex, "elements": elements}


def bounds(elements):
    lo, hi = [99.0] * 3, [-99.0] * 3
    for e in elements:
        for i in range(3):
            lo[i] = min(lo[i], e["from"][i], e["to"][i])
            hi[i] = max(hi[i], e["from"][i], e["to"][i])
    return lo, hi


def item_display(elements):
    """Item transforms scaled so a model bigger than one block still fits the slot / hand, centred on its own bounds."""
    lo, hi = bounds(elements)
    ext = max(hi[i] - lo[i] for i in range(3))
    f = min(1.0, 16.0 / max(1.0, ext))
    cy = (lo[1] + hi[1]) / 2 - 8

    def tr(base, ty_extra=0.0):
        s = round(base * f, 4)
        return s, round(max(-80, min(80, -cy * s * 0.87 + ty_extra)), 3)

    gui_s, gui_t = tr(0.625)
    gnd_s, gnd_t = tr(0.25, 3)
    fix_s, fix_t = tr(0.5)
    tp_s, tp_t = tr(0.375, 2.5)
    fp_s, fp_t = tr(0.4)
    return {
        "gui": {"rotation": [30, 225, 0], "translation": [0, gui_t, 0], "scale": [gui_s] * 3},
        "ground": {"rotation": [0, 0, 0], "translation": [0, gnd_t, 0], "scale": [gnd_s] * 3},
        "fixed": {"rotation": [0, 0, 0], "translation": [0, fix_t, 0], "scale": [fix_s] * 3},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, tp_t, 0], "scale": [tp_s] * 3},
        "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, fp_t, 0], "scale": [fp_s] * 3},
        "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, fp_t, 0], "scale": [fp_s] * 3},
    }


def loot(name):
    return {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "tcgshop:" + name}],
                                                  "conditions": [{"condition": "minecraft:survives_explosion"}]}]}


def check(name, elements):
    for e in elements:
        for v in e["from"] + e["to"]:
            assert -16 <= v <= 32, (name, e)
        if "rotation" in e:
            assert e["rotation"]["angle"] in (-45, -22.5, 0, 22.5, 45), (name, e)
        for f in e["faces"].values():
            u = f["uv"]
            assert all(0 <= c <= 16 for c in u), (name, f)


def main():
    tdir = A / "textures/block/lighting"
    tdir.mkdir(parents=True, exist_ok=True)
    for name, fn in TEX.items():
        png(tdir / f"{name}.png", fn())
    M = {}
    for part in (large(), medium(), small(), forms()):
        M.update(part)
    used = set()
    for name, els in M.items():
        check(name, els)
        mj = model_json(els)
        used.update(v for k, v in mj["textures"].items())
        write(A / f"models/block/{name}.json", mj)
    missing = {u for u in used if u.split("/")[-1] not in TEX}
    assert not missing, missing
    unused = set(TEX) - {u.split("/")[-1] for u in used}
    assert not unused, unused  # every sprite in the atlas is used
    ids = [n for n in M if not n.startswith("light_led_strip_")] + ["light_led_strip"]
    assert len(ids) == 40, len(ids)
    for name in ids:
        if name == "light_led_strip":
            bs = {"multipart": [{"apply": {"model": "tcgshop:block/light_led_strip_center"}}] + [
                {"when": {side: "true"}, "apply": {"model": "tcgshop:block/light_led_strip_side", "y": r, "uvlock": False}}
                for side, r in ROT.items()]}
            # the item shows a straight strip: centre + both arms along z
            item = model_json(M["light_led_strip_center"] + M["light_led_strip_side"] + [
                E([6.5, 0, 10], [9.5, 0.5, 16], "black_iron"), E([7, 0.5, 10], [9, 1, 16], "led", True)])
            item["display"] = item_display(item["elements"])
        elif name == "light_glow_tile":
            bs = {"variants": {"": {"model": "tcgshop:block/light_glow_tile"}}}
            item = {"parent": "tcgshop:block/light_glow_tile"}
        else:
            bs = {"variants": {f"facing={f}": {"model": f"tcgshop:block/{name}", "y": r} for f, r in ROT.items()}}
            item = {"parent": f"tcgshop:block/{name}", "display": item_display(M[name])}
        write(A / f"blockstates/{name}.json", bs)
        write(A / f"models/item/{name}.json", item)
        write(DATA / f"tcgshop/loot_table/blocks/{name}.json", loot(name))
    merge_tag(DATA / "minecraft/tags/block/mineable/pickaxe.json", ["tcgshop:" + n for n in ids if n not in PAPER])
    merge_tag(DATA / "minecraft/tags/block/mineable/axe.json", ["tcgshop:" + n for n in PAPER])
    print(len(TEX), "textures,", len(M), "block models,", len(ids), "blockstates / item models / loot tables")


if __name__ == "__main__":
    main()
