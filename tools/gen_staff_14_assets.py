#!/usr/bin/env python3
"""1.3 (C4b) art of the late-game staff: the delivery drone texture (textures/entity/delivery_drone.png, 64 x 32), painted
for the UV layout of the model in lategame/staff/client/DroneRenderer (box -> texOffs, size):
  hull 6x3x6 @ (0,0) · dome 4x2x4 @ (0,9) · arm 1x1x6 @ (24,0) · motor pod 2x2x2 @ (40,0) · blade 7x0.2x1 @ (40,8)
  blade 1x0.2x7 @ (40,12) · skid 1x1x7 @ (24,10) · front light 1x1x1 @ (56,0) · parcel 4x4x4 @ (0,20) · hook @ (16,20)
The NPC skins of the general manager and the card expert are made by tools/gen_npc_skins.py (manager, card_expert).
Original pixel art from code. Usage: python tools/gen_staff_14_assets.py [--preview out.png]
"""
import random
import struct
import sys
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "common/src/main/resources/assets/tcgshop/textures/entity/delivery_drone.png"
W, H = 64, 32
T = (0, 0, 0, 0)
rng = random.Random("delivery-drone-14")


def hexc(s, a=255):
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), a)


def shade(c, amt):
    return (max(0, min(255, c[0] + amt)), max(0, min(255, c[1] + amt)), max(0, min(255, c[2] + amt)), c[3])


px = [[T] * W for _ in range(H)]


def put(x, y, c):
    if 0 <= x < W and 0 <= y < H:
        px[y][x] = c


def rect(x0, y0, w, h, c, noise=0):
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            put(x, y, shade(c, rng.randint(-noise, noise)) if noise else c)


def faces(u, v, w, h, d):
    """Vanilla cube UV: name -> (x, y, w, h)."""
    return {
        "top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d),
        "east": (u, v + d, d, h), "north": (u + d, v + d, w, h), "west": (u + d + w, v + d, d, h), "south": (u + 2 * d + w, v + d, w, h),
    }


def cube(u, v, w, h, d, side, top=None, bottom=None, noise=4):
    f = faces(u, v, w, h, d)
    for k, (x, y, fw, fh) in f.items():
        c = top if k == "top" and top else bottom if k == "bottom" and bottom else side
        rect(x, y, fw, fh, c, noise)
    return f


WHITE = hexc("EEF1F6")
SHELL = hexc("D9DEE8")
GRAPHITE = hexc("2B2F3A")
DARK = hexc("1C1F27")
GOLD = hexc("F2C14E")
GOLD_D = hexc("B88A26")
PURPLE = hexc("6A3FB8")
GLASS = hexc("3A6E9C")
SILVER = hexc("AEB6C4")

# hull: white shell, graphite belly, gold trim line round the sides, purple brand stripe on top
f = cube(0, 0, 6, 3, 6, SHELL, top=WHITE, bottom=GRAPHITE)
for k in ("north", "south", "east", "west"):
    x, y, fw, fh = f[k]
    rect(x, y + fh - 1, fw, 1, GOLD_D)  # lower trim
    rect(x, y, fw, 1, shade(SHELL, 12))  # highlight
x, y, fw, fh = f["top"]
rect(x, y + 2, fw, 2, PURPLE, 6)  # brand stripe
put(x + 1, y + 2, GOLD); put(x + 4, y + 3, GOLD)  # tiny gold stars on the stripe
rect(x, y, fw, 1, shade(WHITE, 8))
x, y, fw, fh = f["north"]
put(x + 2, y + 1, DARK); put(x + 3, y + 1, DARK)  # front camera
put(x + 2, y + 1, hexc("4EE2EC"))
x, y, fw, fh = f["bottom"]
rect(x + 1, y + 1, fw - 2, fh - 2, DARK)  # belly hatch
rect(x + 2, y + 2, fw - 4, fh - 4, hexc("3A3F4C"))

# dome: tinted glass with a highlight streak
f = cube(0, 9, 4, 2, 4, GLASS, top=shade(GLASS, 10), bottom=GRAPHITE, noise=6)
for k in ("north", "east"):
    x, y, fw, fh = f[k]
    put(x, y, hexc("BFE6FF")); put(x + 1, y, hexc("8CC8F0"))
x, y, fw, fh = f["top"]
put(x + 1, y + 1, hexc("D8F2FF")); put(x + 2, y + 1, hexc("9BD2F2"))

# arms: carbon-fibre graphite with a weave
f = cube(24, 0, 1, 1, 6, GRAPHITE, top=shade(GRAPHITE, 8), bottom=DARK, noise=3)
for k, (x, y, fw, fh) in f.items():
    for i in range(fw):
        for j in range(fh):
            if (i + j) % 2 == 0:
                put(x + i, y + j, shade(px[y + j][x + i], 10))

# motor pods: brushed silver with a gold ring
f = cube(40, 0, 2, 2, 2, SILVER, top=shade(SILVER, 20), bottom=GRAPHITE, noise=5)
for k in ("north", "south", "east", "west"):
    x, y, fw, fh = f[k]
    rect(x, y, fw, 1, GOLD)

# rotor blades: smoky grey with lighter tips
for (u, v, w, h, d) in ((40, 8, 7, 1, 1), (40, 12, 1, 1, 7)):
    f = cube(u, v, w, h, d, hexc("5A6070"), top=hexc("6A7080"), bottom=hexc("4A505E"), noise=4)
    x, y, fw, fh = f["top"]
    if fw > fh:
        put(x, y, hexc("E0503A")); put(x + fw - 1, y, hexc("E0503A"))
    else:
        put(x, y, hexc("E0503A")); put(x, y + fh - 1, hexc("E0503A"))

# skids: matte black with rubber feet
f = cube(24, 10, 1, 1, 7, DARK, top=GRAPHITE, bottom=hexc("111318"), noise=3)

# front light: bright green running light
cube(56, 0, 1, 1, 1, hexc("6BFF8A"), noise=0)

# parcel: cardboard with tape, a shipping label and a gold "MB" seal
f = cube(0, 20, 4, 4, 4, hexc("C08A52"), top=hexc("CC965C"), bottom=hexc("A8763F"), noise=7)
for k in ("north", "south", "east", "west", "top"):
    x, y, fw, fh = f[k]
    if k == "top":
        rect(x + 1, y, 2, fh, hexc("E2C28C"))  # tape across the lid
    else:
        rect(x + 1, y, 2, 1, hexc("E2C28C"))  # tape down the side
x, y, fw, fh = f["north"]
rect(x, y + 2, 3, 2, hexc("F4F1E8"))  # label
put(x, y + 3, DARK); put(x + 2, y + 2, DARK)
x, y, fw, fh = f["south"]
put(x + 1, y + 2, GOLD); put(x + 2, y + 2, GOLD_D); put(x + 1, y + 3, GOLD_D); put(x + 2, y + 3, GOLD)

# hook / cable
rect(16, 20, 2, 3, hexc("3A3F4C"))


def png(path, rows):
    raw = b"".join(b"\x00" + bytes(v for p in row for v in p) for row in rows)
    def chunk(t, data):
        return struct.pack(">I", len(data)) + t + data + struct.pack(">I", zlib.crc32(t + data) & 0xFFFFFFFF)
    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", len(rows[0]), len(rows), 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


png(OUT, px)
print("drone texture ->", OUT)
if "--preview" in sys.argv:
    s = 8
    big = [[px[y // s][x // s] if px[y // s][x // s][3] else (40, 44, 52, 255) for x in range(W * s)] for y in range(H * s)]
    p = Path(sys.argv[sys.argv.index("--preview") + 1])
    png(p, big)
    print("preview ->", p)
