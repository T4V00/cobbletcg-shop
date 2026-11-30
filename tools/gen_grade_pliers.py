#!/usr/bin/env python3
"""1.2: original 16x16 art for the Grade-Breaking Pliers (item texture + handheld item model).

Drawn procedurally: two red rubber grips coming from the bottom-left corner, a riveted steel pivot and two steel jaws
biting a small cracked slab corner at the top right. Usage: python tools/gen_grade_pliers.py"""
import importlib.util
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
A = HERE.parent / "common/src/main/resources/assets/tcgshop"
spec = importlib.util.spec_from_file_location("gt", HERE / "gen_textures.py")
gt = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gt)
png, hexc, T = gt.png, gt.hexc, gt.T

GRIP, GRIP_D, GRIP_L = hexc("C8323A"), hexc("7E1A22"), hexc("E8636A")
STEEL, STEEL_D, STEEL_L = hexc("A9B2BE"), hexc("5C6672"), hexc("E4EAF1")
RIVET = hexc("D9B44A")
SLAB, SLAB_D, CRACK = hexc("CFEFFF", 220), hexc("8FB8D0", 230), hexc("2B3440")


def put(px, x, y, c):
    if 0 <= x < 16 and 0 <= y < 16:
        px[y][x] = c


def pliers():
    px = [[T] * 16 for _ in range(16)]
    # slab corner being cracked (top right), drawn first so the jaws overlap it
    for y in range(0, 6):
        for x in range(10, 16):
            if x - 10 + (5 - y) >= 3:
                put(px, x, y, SLAB if (x + y) % 4 else SLAB_D)
    for x, y in ((15, 0), (14, 1), (13, 1), (13, 2), (12, 3), (11, 3)):
        put(px, x, y, CRACK)
    # two grips: diagonal bands from the bottom-left corner towards the pivot (around 8,7)
    for i in range(7):
        # lower grip runs along the bottom, upper grip along the left side
        gx, gy = 1 + i, 14 - i // 2
        for d in (0, 1):
            put(px, gx, gy + d, GRIP if d == 0 else GRIP_D)
        put(px, gx, gy - 1, GRIP_L if i % 2 == 0 else GRIP)
        hx, hy = 1 + i // 2, 14 - i
        for d in (0, 1):
            put(px, hx + d, hy, GRIP if d == 0 else GRIP_D)
        put(px, hx - 1, hy, GRIP_L if i % 2 else GRIP)
    # grip end caps
    put(px, 0, 15, GRIP_D)
    put(px, 1, 15, GRIP_D)
    # steel necks to the pivot
    for i in range(3):
        put(px, 8 + i, 10 - i, STEEL)
        put(px, 8 + i, 11 - i, STEEL_D)
        put(px, 5 + i, 7 - i, STEEL)
        put(px, 4 + i, 7 - i, STEEL_D)
    # pivot with a brass rivet
    for x, y in ((8, 6), (9, 6), (8, 7), (9, 7), (7, 7), (10, 6)):
        put(px, x, y, STEEL)
    put(px, 8, 7, STEEL_D)
    put(px, 9, 6, RIVET)
    # jaws: two short steel beaks biting the slab
    for i in range(4):
        put(px, 9 + i, 5 - i, STEEL_L if i % 2 == 0 else STEEL)
        put(px, 10 + i, 6 - i, STEEL_D)
        put(px, 11 + i, 6 - i, STEEL)
    put(px, 13, 2, STEEL_L)
    put(px, 14, 3, STEEL_L)
    return px


def main():
    (A / "textures/item").mkdir(parents=True, exist_ok=True)
    png(A / "textures/item/grade_pliers.png", pliers())
    model = {"parent": "minecraft:item/handheld", "textures": {"layer0": "tcgshop:item/grade_pliers"}}
    (A / "models/item/grade_pliers.json").write_text(json.dumps(model, indent=1) + "\n", encoding="utf-8")
    print("ok")


if __name__ == "__main__":
    main()
