"""2.7.0: icons of the building plans (rendered from the designs), and the model, texture and data of the motion sensor."""
import json, struct, sys, zlib
from pathlib import Path
import numpy as np
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import design_kit as k, gen_builds as gb
R = HERE.parent / "common/src/main/resources"
A, D = R / "assets/tcgshop", R / "data"


def png(path, a):
    h, w = a.shape[:2]
    raw = b"".join(b"\0" + a[y].tobytes() for y in range(h))
    ch = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))  # noqa: E731
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + ch(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) + ch(b"IDAT", zlib.compress(raw, 9)) + ch(b"IEND", b""))


def js(path, o):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(o, indent=1) + "\n", encoding="utf-8", newline="\n")


def icon(img, n=64):
    """The picture on a transparent square, shrunk by area average."""
    a = (np.abs(img.astype(int) - (150, 185, 220)).sum(2) > 1).astype(float)
    h, w = a.shape
    s = max(h, w)
    big = np.zeros((s, s, 4))
    y, x = (s - h) // 2, (s - w) // 2
    big[y:y + h, x:x + w, :3] = img * a[..., None]
    big[y:y + h, x:x + w, 3] = a
    e = np.linspace(0, s, n + 1).astype(int)
    out = np.zeros((n, n, 4))
    for i in range(n):
        for j in range(n):
            c = big[e[i]:max(e[i] + 1, e[i + 1]), e[j]:max(e[j] + 1, e[j + 1])].reshape(-1, 4).mean(0)
            if c[3] > .4: out[i, j] = (*np.clip(c[:3] / c[3] * 1.08, 0, 255), 255)
    solid = out[..., 3] > 0  # dark outline, so it reads on any slot
    for dy, dx in ((0, 1), (1, 0), (0, -1), (-1, 0)):
        m = np.roll(solid, (dy, dx), (0, 1)) & ~solid
        out[m] = (34, 40, 58, 255)
    return out.astype("uint8")


if __name__ == "__main__":
    ims = []
    for id_, (_, f) in gb.PLANS.items():
        b = f()
        for p in b.floating() if id_.startswith("statue") else (): b.cells.pop(p, None)
        ic = icon(k.render(b, None, 12))
        png(A / f"textures/item/plan_{id_}.png", ic)
        js(A / f"models/item/plan_{id_}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"tcgshop:item/plan_{id_}"}})
        ims.append(ic)
    for on in (0, 1):  # 16x16: plate (0..5), lens (8..11), side (0..5, 8..10)
        t = np.zeros((16, 16, 4), "uint8"); t[...] = (58, 62, 74, 255)
        t[0:6, 0:6] = (92, 98, 114, 255); t[0, 0:6] = t[0:6, 0] = (132, 138, 156, 255); t[5, 0:6] = t[0:6, 5] = (64, 68, 82, 255)
        for y, x in ((1, 1), (1, 4), (4, 1), (4, 4)): t[y, x] = (200, 160, 70, 255)
        t[0:4, 8:12] = (255, 96, 70, 255) if on else (60, 150, 190, 255); t[1, 9] = (255, 230, 200, 255) if on else (190, 235, 250, 255)
        t[3, 8:12] = (190, 40, 30, 255) if on else (34, 96, 130, 255)
        png(A / f"textures/block/motion_sensor{'_on' if on else ''}.png", t)
        tx = "#t"
        side = {"uv": [0, 8, 6, 11], "texture": tx}
        js(A / f"models/block/motion_sensor{'_on' if on else ''}.json", {
            "parent": "minecraft:block/block", "textures": {"t": f"tcgshop:block/motion_sensor{'_on' if on else ''}", "particle": f"tcgshop:block/motion_sensor"},
            "elements": [
                {"from": [5, 5, 14], "to": [11, 11, 16], "faces": {**{f: side for f in ("up", "down", "east", "west")}, "north": {"uv": [0, 0, 6, 6], "texture": tx}, "south": {"uv": [0, 0, 6, 6], "texture": tx}}},
                {"from": [6, 6, 13], "to": [10, 10, 14], "faces": {**{f: side for f in ("up", "down", "east", "west")}, "north": {"uv": [8, 0, 12, 4], "texture": tx}}}]})
    rot = {"north": {}, "south": {"y": 180}, "east": {"y": 90}, "west": {"y": 270}, "down": {"x": 90}, "up": {"x": 270}}
    js(A / "blockstates/motion_sensor.json", {"variants": {f"facing={f},powered={p}": {"model": "tcgshop:block/motion_sensor" + ("_on" if p == "true" else ""), **r} for f, r in rot.items() for p in ("false", "true")}})
    js(A / "models/item/motion_sensor.json", {"parent": "tcgshop:block/motion_sensor", "display": {
        "gui": {"rotation": [20, 215, 0], "translation": [2.5, 1, 0], "scale": [1.6, 1.6, 1.6]}, "ground": {"translation": [0, 3, 0], "scale": [.8, .8, .8]},
        "firstperson_righthand": {"rotation": [0, 135, 0], "translation": [0, 4, 2], "scale": [1, 1, 1]}, "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [.7, .7, .7]}}})
    js(D / "tcgshop/loot_table/blocks/motion_sensor.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "tcgshop:motion_sensor"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    tag = D / "minecraft/tags/block/mineable/pickaxe.json"
    o = json.loads(tag.read_text(encoding="utf-8"))
    if "tcgshop:motion_sensor" not in o["values"]:
        o["values"].append("tcgshop:motion_sensor"); js(tag, o)
    for n, icn in (("foes_don", "minecraft:iron_bars"), ("foes_scalpers", "minecraft:brick"), ("build_plan", "tcgshop:plan_cabin")):
        js(D / f"tcgshop/advancement/{n}.json", {"display": {"icon": {"id": icn}, "title": {"translate": f"advancement.tcgshop.{n}.title"}, "description": {"translate": f"advancement.tcgshop.{n}.desc"},
           "frame": "task" if n == "build_plan" else "goal", "show_toast": True, "announce_to_chat": False, "hidden": False}, "criteria": {"done": {"trigger": "minecraft:impossible"}}, "parent": "tcgshop:buy_box" if n == "build_plan" else "tcgshop:battle_win"})
    if len(sys.argv) > 1:
        rows = [ims[i:i + 8] for i in range(0, len(ims), 8)]
        sh = np.zeros((len(rows) * 72, 8 * 72, 4), "uint8"); sh[...] = (139, 139, 139, 255)
        for r, row in enumerate(rows):
            for c, im in enumerate(row):
                m = im[..., 3] > 0; sh[r * 72 + 4:r * 72 + 68, c * 72 + 4:c * 72 + 68][m] = im[m]
        png(Path(sys.argv[1]), sh)
