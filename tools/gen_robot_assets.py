#!/usr/bin/env python3
"""1.3.5 (F2) assets: the Cleaning Robot (tcgshop:cleaning_robot). Writes its textures, block models (idle and working),
blockstate, item model, loot table and the pickaxe tag entry.

All art is our own 16x16 pixel art generated here (no vanilla, Pokemon or Create assets). A small upright service robot:
dark bumper skirt with a yellow spinning brush in front, a white body with a teal stripe and a MasterBall-style badge,
two stubby arms, a round-cornered head with a screen face (idle: calm cyan eyes; working: bright eyes and a smile) and
an antenna whose tip lights up while it cleans. The model faces north (-Z) like the other shop furniture.
Code: shop/CleaningRobot.java, shop/CleaningRobotBlock.java, client/render/CleaningRobotClient.java.

Usage: python tools/gen_robot_assets.py  (idempotent)
"""
import json
import importlib.util
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / "common/src/main/resources"
A = ROOT / "assets/tcgshop"
DATA = ROOT / "data"
spec = importlib.util.spec_from_file_location("gt", Path(__file__).resolve().parent / "gen_textures.py")
gt = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gt)
png, hexc, T = gt.png, gt.hexc, gt.T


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


WHITE, WHITE_D, TEAL, TEAL_D = hexc("EEF2F5"), hexc("C9D2DA"), hexc("1FB5A6"), hexc("12796F")
DARK, DARK_L, SCREEN, YELLOW, YELLOW_D = hexc("2B3038"), hexc("444B56"), hexc("10161F"), hexc("F2C230"), hexc("B98A12")
RED, CYAN, CYAN_B = hexc("E2483A"), hexc("4FD8E8"), hexc("B8FBFF")


def tex_body():
    """White plating with panel seams, a teal stripe and a small red-white badge in the middle."""
    def f(x, y):
        if y in (0, 15) or x in (0, 15):
            return WHITE_D
        if 6 <= y <= 8:
            return TEAL_D if y == 8 else TEAL
        if y == 11 and 2 <= x <= 13:
            return WHITE_D
        d = (x - 7.5) ** 2 + (y - 3.5) ** 2
        if d < 4.5:
            if abs(y - 3.5) < 0.6:
                return DARK
            return RED if y < 3.5 else WHITE
        if d < 6.5:
            return DARK
        return shade(WHITE, 0.97 + ((x * 7 + y * 3) % 5) * 0.01)
    return grid(f)


def tex_dark():
    """Rubber bumper / joints: dark grey with a lighter rim and tread marks."""
    return grid(lambda x, y: DARK_L if y in (0, 15) else (shade(DARK, 1.15) if (x + y) % 4 == 0 else DARK))


def tex_accent(on):
    """Teal trim; working: brighter, lit."""
    base = hexc("46F0DE") if on else TEAL
    return grid(lambda x, y: shade(base, 0.85) if (x == 0 or y == 15) else base)


def tex_brush():
    """Yellow bristles in stripes."""
    return grid(lambda x, y: YELLOW_D if (x + y // 2) % 3 == 0 else YELLOW)


def tex_face(on):
    """Screen face: dark glass, a white rim, two eyes (and a smile while working)."""
    eye = CYAN_B if on else CYAN

    def f(x, y):
        if x in (0, 15) or y in (0, 15):
            return WHITE_D
        if x in (1, 14) or y in (1, 14):
            return DARK_L
        if 5 <= y <= 7 and (4 <= x <= 5 or 10 <= x <= 11):
            return eye if not (on and y == 5 and x in (4, 10)) else hexc("FFFFFF")
        if on and ((y == 10 and 5 <= x <= 10) or (y == 9 and x in (4, 11))):
            return eye
        if not on and y == 10 and 6 <= x <= 9:
            return shade(CYAN, 0.6)
        return shade(SCREEN, 1.0 + ((x + y) % 3) * 0.06)
    return grid(f)


def tex_light(on):
    """Antenna tip."""
    c = hexc("FF5A4A") if on else hexc("7A2A24")
    return grid(lambda x, y: shade(c, 1.2) if (x + y) % 5 == 0 else c)


TEX = {
    "cleaning_robot_body": tex_body,
    "cleaning_robot_dark": tex_dark,
    "cleaning_robot_accent": lambda: tex_accent(False),
    "cleaning_robot_accent_on": lambda: tex_accent(True),
    "cleaning_robot_brush": tex_brush,
    "cleaning_robot_face": lambda: tex_face(False),
    "cleaning_robot_face_on": lambda: tex_face(True),
    "cleaning_robot_light": lambda: tex_light(False),
    "cleaning_robot_light_on": lambda: tex_light(True),
}

FACES = ["north", "south", "east", "west", "up", "down"]


def el(frm, to, tex, faces=None, uv=None, shade_=True):
    """Element with automatic UVs. tex: '#var' for every face, or dict face -> '#var' ('*' = default)."""
    if isinstance(tex, str):
        tex = {"*": tex}
    fs = {}
    for n in faces or FACES:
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


def robot_model(on):
    s = "_on" if on else ""
    textures = {"body": tx("cleaning_robot_body"), "dark": tx("cleaning_robot_dark"), "acc": tx("cleaning_robot_accent" + s),
                "brush": tx("cleaning_robot_brush"), "face": tx("cleaning_robot_face" + s), "light": tx("cleaning_robot_light" + s),
                "particle": tx("cleaning_robot_body")}
    elements = [
        # bumper skirt and the spinning brush in front
        el([2, 0, 2], [14, 3, 14], "#dark"),
        el([2.5, 3, 2.5], [13.5, 3.5, 13.5], "#acc"),
        el([4, 0, 0.5], [12, 1.5, 2], "#brush"),
        # body (badge + stripe on the front)
        el([3, 3.5, 3], [13, 11, 13], "#body", uv={"north": [0, 0, 16, 16], "south": [0, 0, 16, 16],
                                                 "east": [0, 0, 16, 16], "west": [0, 0, 16, 16]}),
        # arms
        el([1.5, 5, 6.5], [3, 9, 9.5], "#dark"),
        el([13, 5, 6.5], [14.5, 9, 9.5], "#dark"),
        el([1.25, 4.25, 6.25], [3.25, 5, 9.75], "#acc"),
        el([12.75, 4.25, 6.25], [14.75, 5, 9.75], "#acc"),
        # neck and head with the screen face
        el([6.5, 11, 6.5], [9.5, 11.5, 9.5], "#dark"),
        el([4, 11.5, 4], [12, 15, 12], {"*": "#body", "north": "#face"}, uv={"north": [0, 0, 16, 16]}, shade_=not on),
        el([3.75, 12.5, 5], [4, 14, 11], "#acc"),
        el([12, 12.5, 5], [12.25, 14, 11], "#acc"),
        # antenna
        el([7.75, 15, 7.75], [8.25, 15.5, 8.25], "#dark"),
        el([7.5, 15.5, 7.5], [8.5, 16, 8.5], "#light", shade_=not on),
    ]
    return {"parent": "minecraft:block/block", "textures": textures, "elements": elements,
            "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.7, 0.7, 0.7]}}}


ROT = {"north": 0, "east": 90, "south": 180, "west": 270}


def main():
    tex = A / "textures/block"
    tex.mkdir(parents=True, exist_ok=True)
    for name, fn in TEX.items():
        png(tex / f"{name}.png", fn())
    write(A / "models/block/cleaning_robot.json", robot_model(False))
    write(A / "models/block/cleaning_robot_on.json", robot_model(True))
    write(A / "blockstates/cleaning_robot.json", {"variants": {
        f"facing={f},working={str(w).lower()}": {"model": "tcgshop:block/cleaning_robot" + ("_on" if w else ""), "y": r}
        for f, r in ROT.items() for w in (False, True)}})
    write(A / "models/item/cleaning_robot.json", {"parent": "tcgshop:block/cleaning_robot"})
    write(DATA / "tcgshop/loot_table/blocks/cleaning_robot.json", {"type": "minecraft:block", "pools": [{
        "rolls": 1, "entries": [{"type": "minecraft:item", "name": "tcgshop:cleaning_robot"}],
        "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    pick = DATA / "minecraft/tags/block/mineable/pickaxe.json"
    p = json.loads(pick.read_text(encoding="utf-8")) if pick.exists() else {"replace": False, "values": []}
    if "tcgshop:cleaning_robot" not in p["values"]:
        p["values"].append("tcgshop:cleaning_robot")
        write(pick, p)
    print(len(TEX), "textures, 2 models, 1 blockstate")


if __name__ == "__main__":
    main()
