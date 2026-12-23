#!/usr/bin/env python3
"""1.7.0 (Phase 3): textures, models and blockstates of the sealed products (shop/sealed).

One model per family (tcgshop:block/sealed/<family>), drawn by SealedClient and tinted per set: faces with
"tintindex": 0 use the light grey "body" texture and take the set colour; labels / foil / window are untinted.
Bounds must match SealedBlock.bounds(). Only generic shapes (no official artwork).

Usage: python tools/gen_sealed_17_assets.py
"""
import json
import random
import importlib.util
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / "common/src/main/resources"
A = ROOT / "assets/tcgshop"
spec = importlib.util.spec_from_file_location("gt", Path(__file__).resolve().parent / "gen_textures.py")
gt = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gt)
png, hexc, T = gt.png, gt.hexc, gt.T

TEX = A / "textures/block/sealed"
MOD = A / "models/block/sealed"

# family -> (x0, y0, z0, x1, y1, z1) facing north; = SealedBlock.bounds()
BOUNDS = {
    "etb": (2.5, 0, 3.5, 13.5, 8, 12.5),
    "bundle": (3.5, 0, 4.5, 12.5, 6, 11.5),
    "tin": (3.5, 0, 4.5, 12.5, 10, 11.5),
    "mini_tin": (5, 0, 6, 11, 2.5, 10),
    "blister": (4, 0, 6, 12, 13, 10),
    "collection": (2, 0, 4, 14, 9, 12),
    "upc": (1, 0, 2, 15, 10.5, 14),
    "deck_box": (5, 0, 6, 11, 8, 10),
}

# tiny 3x5 pixel font for the front labels
FONT = {
    "E": ["111", "100", "110", "100", "111"], "T": ["111", "010", "010", "010", "010"], "B": ["110", "101", "110", "101", "110"],
    "U": ["101", "101", "101", "101", "111"], "P": ["110", "101", "110", "100", "100"], "C": ["111", "100", "100", "100", "111"],
    "N": ["101", "111", "111", "111", "101"], "I": ["111", "010", "010", "010", "111"], "D": ["110", "101", "101", "101", "110"],
    "K": ["101", "110", "100", "110", "101"], "L": ["100", "100", "100", "100", "111"], "O": ["111", "101", "101", "101", "111"],
    "X": ["101", "101", "010", "101", "101"], "S": ["111", "100", "111", "001", "111"], "M": ["101", "111", "111", "101", "101"],
}
LABEL = {"etb": "ETB", "bundle": "BUN", "tin": "TIN", "mini_tin": "MINI", "blister": "", "collection": "BOX", "upc": "UPC",
         "deck_box": "DECK"}


def shade(c, k):
    r, g, b, a = c
    return (max(0, min(255, int(r * k))), max(0, min(255, int(g * k))), max(0, min(255, int(b * k))), a)


def body():
    """Light grey cardboard with a soft diagonal pattern and a darker rim (tinted per set)."""
    rnd = random.Random("sealed-body")
    px = [[None] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            v = 0.86 + rnd.random() * 0.06 + (0.06 if (x + y) % 6 < 2 else 0)
            px[y][x] = shade((240, 240, 240, 255), v)
    for i in range(16):
        for (x, y) in ((i, 0), (i, 15), (0, i), (15, i)):
            px[y][x] = shade((240, 240, 240, 255), 0.66)
    return px


def foil():
    """Untinted gold foil band."""
    px = [[None] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            px[y][x] = hexc("F2C230") if (x + y) % 4 else hexc("FFE89A")
    return px


def window():
    """Untinted clear-ish plastic window showing a generic pack (no artwork)."""
    px = [[hexc("BFE6F5") if (x + y) % 7 else hexc("E8F8FF") for x in range(16)] for y in range(16)]
    for y in range(2, 14):
        for x in range(4, 12):
            px[y][x] = hexc("3A6FD8") if 3 < y < 12 else hexc("D8D8D8")
    for y in range(6, 10):
        for x in range(6, 10):
            px[y][x] = hexc("F2C230")
    return px


def star(px, cx, cy, col):
    for (dx, dy) in [(0, -2), (0, -1), (-2, 0), (-1, 0), (0, 0), (1, 0), (2, 0), (0, 1), (-1, 2), (1, 2)]:
        x, y = cx + dx, cy + dy
        if 0 <= x < 16 and 0 <= y < 16:
            px[y][x] = col


def label(text):
    """Untinted front label: transparent background, white plate with a gold star and the product's abbreviation."""
    px = [[T] * 16 for _ in range(16)]
    for y in range(2, 14):
        for x in range(2, 14):
            px[y][x] = hexc("FAFAF5") if 2 < x < 13 and 2 < y < 13 else hexc("2B2B2B")
    star(px, 8, 6, hexc("F2C230"))
    w = len(text) * 4 - 1
    x0 = 8 - w // 2
    for i, ch in enumerate(text):
        g = FONT.get(ch)
        if not g:
            continue
        for gy, row in enumerate(g):
            for gx, bit in enumerate(row):
                x, y = x0 + i * 4 + gx, 9 + gy - 1
                if bit == "1" and 0 <= x < 16 and 0 <= y < 16 and 2 < y < 13:
                    px[y][x] = hexc("C0392B")
    return px


def vault(gold):
    """Item texture of a vault: a steel (or gold) safe with a round dial."""
    base = hexc("E0B030") if gold else hexc("9AA4B0")
    px = [[T] * 16 for _ in range(16)]
    for y in range(2, 15):
        for x in range(1, 15):
            edge = x in (1, 14) or y in (2, 14)
            px[y][x] = shade(base, 0.55 if edge else 0.9 + ((x * 7 + y * 3) % 5) * 0.03)
    for y in range(4, 13):
        px[y][3] = px[y][12] = shade(base, 0.6)
    for x in range(3, 13):
        px[4][x] = px[12][x] = shade(base, 0.6)
    for (dx, dy) in [(0, -2), (1, -2), (-1, -1), (2, -1), (-1, 0), (2, 0), (0, 1), (1, 1)]:
        px[8 + dy][7 + dx] = hexc("2B2B2B")
    px[7][7] = px[7][8] = hexc("F2F2F2")
    px[9][13] = px[10][13] = hexc("3A3A3A")
    return px


def face(tex, uv, tint):
    f = {"texture": tex, "uv": uv}
    if tint:
        f["tintindex"] = 0
    return f


def cuboid(fr, to, tex="#body", tint=True, faces=("north", "south", "east", "west", "up", "down")):
    x0, y0, z0 = fr
    x1, y1, z1 = to
    uvs = {"north": [x0, 16 - y1, x1, 16 - y0], "south": [x0, 16 - y1, x1, 16 - y0], "east": [z0, 16 - y1, z1, 16 - y0],
           "west": [z0, 16 - y1, z1, 16 - y0], "up": [x0, z0, x1, z1], "down": [x0, z0, x1, z1]}
    return {"from": list(fr), "to": list(to), "faces": {d: face(tex, [max(0, min(16, v)) for v in uvs[d]], tint) for d in faces}}


def front_plate(x0, y0, x1, y1, z, tex):
    """Thin untinted plane just in front of a north face (cutout texture)."""
    return {"from": [x0, y0, z - 0.02], "to": [x1, y1, z - 0.02], "faces": {"north": {"texture": tex, "uv": [0, 0, 16, 16]}}}


def elements(fam):
    x0, y0, z0, x1, y1, z1 = BOUNDS[fam]
    cx = (x0 + x1) / 2
    els = []
    if fam == "etb":
        els.append(cuboid((x0 + 0.5, 0, z0 + 0.5), (x1 - 0.5, 6, z1 - 0.5)))
        els.append(cuboid((x0, 5.5, z0), (x1, y1, z1)))  # lid
        els.append(cuboid((cx - 1, 5.49, z0 - 0.01), (cx + 1, y1 + 0.01, z1 + 0.01), "#foil", False))  # foil band over the lid
        els.append(front_plate(cx - 3, 0.5, cx + 3, 5.5, z0 + 0.5, "#label"))
    elif fam in ("bundle", "collection", "upc", "deck_box"):
        els.append(cuboid((x0, 0, z0), (x1, y1, z1)))
        if fam == "upc":
            els.append(cuboid((x0 - 0.01, y1 - 1.5, z0 - 0.01), (x1 + 0.01, y1 + 0.01, z1 + 0.01), "#foil", False))
        if fam == "collection":
            els.append(front_plate(x0 + 1, 1, x0 + 7, 8, z0, "#window"))
            els.append(front_plate(x0 + 7.5, 2, x1 - 0.5, 8, z0, "#label"))
        else:
            h = min(y1 - 1, 7)
            els.append(front_plate(cx - h / 2, (y1 - h) / 2, cx + h / 2, (y1 + h) / 2, z0, "#label"))
        if fam == "bundle":
            els.append(cuboid((cx - 0.5, -0.01, z0 - 0.01), (cx + 0.5, y1 + 0.01, z1 + 0.01), "#foil", False))
    elif fam in ("tin", "mini_tin"):
        lid = 1.0 if fam == "tin" else 0.8
        els.append(cuboid((x0 + 0.5, 0, z0 + 0.5), (x1 - 0.5, y1 - lid, z1 - 0.5)))
        els.append(cuboid((x0, y1 - lid, z0), (x1, y1, z1), "#foil", False))
        if fam == "tin":
            els.append(front_plate(cx - 3, 1, cx + 3, 7, z0 + 0.5, "#label"))
        else:
            els.append({"from": [cx - 2, y1 + 0.02, z0 + 0.5], "to": [cx + 2, y1 + 0.02, z1 - 0.5],
                        "faces": {"up": {"texture": "#label", "uv": [0, 0, 16, 16]}}})
    elif fam == "blister":
        els.append(cuboid((x0, 0, z0), (x1, 1, z1)))  # foot
        els.append(cuboid((x0, 1, 7.5), (x1, y1, 8.5)))  # card back (tinted)
        els.append(cuboid((x0 + 1, 2.5, 6.5), (x1 - 1, y1 - 1.5, 7.5), "#window", False))  # bubble
    return els


def model(fam):
    return {"parent": "minecraft:block/block", "ambientocclusion": False,
            "textures": {"particle": "tcgshop:block/sealed/body", "body": "tcgshop:block/sealed/body", "foil": "tcgshop:block/sealed/foil",
                         "window": "tcgshop:block/sealed/window", "label": f"tcgshop:block/sealed/label_{fam}"},
            "elements": elements(fam)}


def write(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + "\n", encoding="utf-8", newline="\n")


def main():
    TEX.mkdir(parents=True, exist_ok=True)
    png(TEX / "body.png", body())
    png(TEX / "foil.png", foil())
    png(TEX / "window.png", window())
    for fam in BOUNDS:
        png(TEX / f"label_{fam}.png", label(LABEL[fam]))
        write(MOD / f"{fam}.json", model(fam))
        # the block itself draws nothing (block entity renderer): its state model only gives the particles
        write(A / f"blockstates/sealed_{fam}.json",
              {"variants": {f"facing={d}": {"model": "tcgshop:block/sealed/particle"} for d in ("north", "east", "south", "west")}})
    write(MOD / "particle.json", {"textures": {"particle": "tcgshop:block/sealed/body"}})
    # item: builtin/entity (SealedClient draws the family model, tinted)
    item = json.loads((A / "models/item/booster_box.json").read_text(encoding="utf-8"))
    write(A / "models/item/sealed_product.json", item)
    itex = A / "textures/item"
    png(itex / "collectors_vault.png", vault(True))
    png(itex / "pack_vault.png", vault(False))
    for v in ("collectors_vault", "pack_vault"):
        write(A / f"models/item/{v}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"tcgshop:item/{v}"}})
    print(len(BOUNDS), "families, 2 vaults")


if __name__ == "__main__":
    main()
