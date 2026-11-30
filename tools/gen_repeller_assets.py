#!/usr/bin/env python3
"""1.3.5 (F5) assets: the Pokemon Repeller (tcgshop:pokemon_repeller). Writes its textures (the working orb is an
animated strip with its .mcmeta), block models (idle and active), blockstate, item model, loot table and the pickaxe
tag entry.

All art is our own 16x16 pixel art generated here (no vanilla, Pokemon or Cobblemon assets). A compact emitter machine:
a dark steel base plate with a hazard-striped rim, a lilac casing with vents and a crossed-out paw-print panel on the
front, two copper coil bands, four thin prongs and a glass emitter orb on top. Idle: the orb is dim and the coils are
copper; active: the coils glow magenta and the orb pulses with rings (8-frame animation). Faces north (-Z) like the
other shop furniture. Code: shop/PokemonRepeller.java, shop/PokemonRepellerBlock.java, compat/CobblemonWild.java.

Usage: python tools/gen_repeller_assets.py  (idempotent)
"""
import json
import importlib.util
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / "common/src/main/resources"
A = ROOT / "assets/tcgshop"
DATA = ROOT / "data"
spec = importlib.util.spec_from_file_location("gt", Path(__file__).resolve().parent / "gen_textures.py")
gt = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gt)
png, hexc, T = gt.png, gt.hexc, gt.T

NAME = "pokemon_repeller"


def eol(path):
    """Line ending to write: the one the file already has, else the platform's."""
    if path.exists():
        return "\r\n" if b"\r\n" in path.read_bytes() else "\n"
    return None


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=1), encoding="utf-8", newline=eol(path))


def grid(fill, w=16, h=16):
    return [[fill(x, y) for x in range(w)] for y in range(h)]


def shade(c, k):
    r, g, b, a = c
    return (max(0, min(255, int(r * k))), max(0, min(255, int(g * k))), max(0, min(255, int(b * k))), a)


def mix(c1, c2, t):
    t = max(0.0, min(1.0, t))
    return tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(4))


STEEL, STEEL_L, STEEL_D = hexc("3A3F4A"), hexc("596171"), hexc("23262D")
HAZ_Y, HAZ_K = hexc("E8B923"), hexc("1E1E22")
LILAC, LILAC_L, LILAC_D = hexc("9C7FD0"), hexc("BCA6E6"), hexc("6A529A")
COPPER, COPPER_L, COPPER_D = hexc("C4773F"), hexc("E39A5E"), hexc("85491F")
MAGENTA, MAGENTA_B = hexc("E048E8"), hexc("FFB8FF")
GLASS, GLASS_L = hexc("2C2440"), hexc("4A3D6E")
RED, WHITE = hexc("E2483A"), hexc("F3F1F7")


def tex_base():
    """Steel plate: hazard stripes on the rim, rivets in the corners, brushed middle."""
    def f(x, y):
        if x in (0, 15) or y in (0, 15):
            return HAZ_Y if ((x + y) // 2) % 2 == 0 else HAZ_K
        if (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)):
            return STEEL_L
        if x in (1, 14) or y in (1, 14):
            return STEEL_D
        return shade(STEEL, 0.95 + ((x * 5 + y * 11) % 7) * 0.015)
    return grid(f)


def tex_body():
    """Lilac casing with seams and three vertical vents on each side."""
    def f(x, y):
        if x in (0, 15):
            return LILAC_D
        if y in (0, 15):
            return LILAC_D
        if 4 <= y <= 11 and x in (4, 8, 12):
            return STEEL_D
        if 4 <= y <= 11 and x in (5, 9, 13):
            return LILAC_L
        return shade(LILAC, 0.96 + ((x + y * 3) % 4) * 0.02)
    return grid(f)


def tex_panel():
    """Front panel: a white disc with a paw print, crossed out by a red slash (original "no wild Pokemon" sign)."""
    def f(x, y):
        if x in (0, 15) or y in (0, 15):
            return LILAC_D
        cx, cy = 7.5, 7.5
        d = math.hypot(x - cx, y - cy)
        if d > 6.6:
            return shade(LILAC, 0.97)
        if d > 5.6:
            return RED
        # slash (top-left to bottom-right)
        if abs((x - cx) - (y - cy)) < 1.1:
            return RED
        # paw: a pad and four toes
        if math.hypot(x - 7.5, y - 9.5) < 2.1:
            return STEEL_D
        for tx_, ty in ((4.5, 6.5), (6.5, 4.5), (8.5, 4.5), (10.5, 6.5)):
            if math.hypot(x - tx_, y - ty) < 1.05:
                return STEEL_D
        return WHITE
    return grid(f)


def tex_coil(on):
    """Wound coil band: copper (idle) or glowing magenta (active)."""
    a, b = (MAGENTA, MAGENTA_B) if on else (COPPER, COPPER_L)
    d = shade(MAGENTA, 0.7) if on else COPPER_D
    return grid(lambda x, y: b if y % 4 == 1 else (d if y % 4 == 3 else (a if (x + y) % 3 else shade(a, 1.1))))


def orb_frame(on, phase):
    """Glass orb face: dark glass with a highlight; active: rings expanding from the middle (phase 0..1)."""
    def f(x, y):
        if x in (0, 15) or y in (0, 15):
            return STEEL_L
        d = math.hypot(x - 7.5, y - 7.5)
        base = mix(GLASS, GLASS_L, 1 - d / 8)
        if not on:
            if (x, y) in ((4, 4), (5, 4), (4, 5)):
                return shade(GLASS_L, 1.5)
            return base
        glow = mix(shade(MAGENTA, 0.45), MAGENTA, 1 - d / 9)
        for k in range(2):
            r = ((phase + k * 0.5) % 1.0) * 8.5
            if abs(d - r) < 0.75:
                return mix(MAGENTA_B, glow, abs(d - r) / 0.75 * 0.6)
        if d < 1.6:
            return MAGENTA_B
        if (x, y) in ((4, 4), (5, 4), (4, 5)):
            return WHITE
        return glow
    return grid(f)


def tex_orb_on():
    """8 frames stacked vertically (animated with the .mcmeta)."""
    rows = []
    for i in range(8):
        rows.extend(orb_frame(True, i / 8.0))
    return rows


TEX = {
    NAME + "_base": tex_base,
    NAME + "_body": tex_body,
    NAME + "_panel": tex_panel,
    NAME + "_coil": lambda: tex_coil(False),
    NAME + "_coil_on": lambda: tex_coil(True),
    NAME + "_orb": lambda: orb_frame(False, 0),
    NAME + "_orb_on": tex_orb_on,
}
ANIMATED = {NAME + "_orb_on": {"animation": {"frametime": 2, "interpolate": False}}}

FACES = ["north", "south", "east", "west", "up", "down"]


def el(frm, to, tex, uv=None, shade_=True):
    """Element with automatic UVs. tex: '#var' for every face, or dict face -> '#var' ('*' = default)."""
    if isinstance(tex, str):
        tex = {"*": tex}
    fs = {}
    for n in FACES:
        t = tex.get(n, tex.get("*"))
        if t:
            fs[n] = {"texture": t}
            if uv and n in uv:
                fs[n]["uv"] = uv[n]
    e = {"from": frm, "to": to, "faces": fs}
    if not shade_:
        e["shade"] = False
    return e


def tx(name):
    return "tcgshop:block/" + name


def model(on):
    s = "_on" if on else ""
    textures = {"base": tx(NAME + "_base"), "body": tx(NAME + "_body"), "panel": tx(NAME + "_panel"),
                "coil": tx(NAME + "_coil" + s), "orb": tx(NAME + "_orb" + s), "particle": tx(NAME + "_body")}
    full = [0, 0, 16, 16]
    elements = [
        # base plate and its top step
        el([1, 0, 1], [15, 2, 15], "#base", uv={"north": [0, 0, 16, 2], "south": [0, 0, 16, 2], "east": [0, 0, 16, 2], "west": [0, 0, 16, 2]}),
        el([2.5, 2, 2.5], [13.5, 3, 13.5], "#base", uv={"up": [2, 2, 14, 14]}),
        # casing with the crossed-paw panel in front
        el([4, 3, 4], [12, 11, 12], {"*": "#body", "north": "#panel"}, uv={"north": full, "south": full, "east": full, "west": full}),
        # coil bands
        el([3.5, 4.5, 3.5], [12.5, 5.75, 12.5], "#coil", shade_=not on),
        el([3.5, 8, 3.5], [12.5, 9.25, 12.5], "#coil", shade_=not on),
        # neck
        el([6, 11, 6], [10, 11.75, 10], "#base"),
        # prongs at the casing's corners, with coil tips
        el([4, 11, 4], [5, 13.5, 5], "#base"),
        el([11, 11, 4], [12, 13.5, 5], "#base"),
        el([4, 11, 11], [5, 13.5, 12], "#base"),
        el([11, 11, 11], [12, 13.5, 12], "#base"),
        el([3.75, 13.5, 3.75], [5.25, 14.25, 5.25], "#coil", shade_=not on),
        el([10.75, 13.5, 3.75], [12.25, 14.25, 5.25], "#coil", shade_=not on),
        el([3.75, 13.5, 10.75], [5.25, 14.25, 12.25], "#coil", shade_=not on),
        el([10.75, 13.5, 10.75], [12.25, 14.25, 12.25], "#coil", shade_=not on),
        # emitter orb and its tip
        el([5.5, 11.75, 5.5], [10.5, 15.25, 10.5], "#orb", uv={"north": full, "south": full, "east": full, "west": full, "up": full},
           shade_=not on),
        el([7.5, 15.25, 7.5], [8.5, 16, 8.5], "#coil", shade_=not on),
    ]
    return {"parent": "minecraft:block/block", "textures": textures, "elements": elements,
            "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.7, 0.7, 0.7]}}}


ROT = {"north": 0, "east": 90, "south": 180, "west": 270}


def main():
    tex = A / "textures/block"
    tex.mkdir(parents=True, exist_ok=True)
    for name, fn in TEX.items():
        png(tex / f"{name}.png", fn())
    for name, meta in ANIMATED.items():
        write(tex / f"{name}.png.mcmeta", meta)
    write(A / f"models/block/{NAME}.json", model(False))
    write(A / f"models/block/{NAME}_on.json", model(True))
    write(A / f"blockstates/{NAME}.json", {"variants": {
        f"active={str(on).lower()},facing={f}": {"model": f"tcgshop:block/{NAME}" + ("_on" if on else ""), "y": r}
        for f, r in ROT.items() for on in (False, True)}})
    write(A / f"models/item/{NAME}.json", {"parent": f"tcgshop:block/{NAME}"})
    write(DATA / f"tcgshop/loot_table/blocks/{NAME}.json", {"type": "minecraft:block", "pools": [{
        # no survives_explosion condition: a 50M machine must never be lost to a creeper (like the luxury statues)
        "rolls": 1, "entries": [{"type": "minecraft:item", "name": f"tcgshop:{NAME}"}]}]})
    pick = DATA / "minecraft/tags/block/mineable/pickaxe.json"
    p = json.loads(pick.read_text(encoding="utf-8")) if pick.exists() else {"replace": False, "values": []}
    if f"tcgshop:{NAME}" not in p["values"]:
        p["values"].append(f"tcgshop:{NAME}")
        write(pick, p)
    print(len(TEX), "textures (1 animated), 2 models, 1 blockstate")


if __name__ == "__main__":
    main()
