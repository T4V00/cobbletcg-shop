"""2.4.0: the Wholesaler's silhouette, drawn from vector shapes (no AI art, no downloaded art).

Writes assets/tcgshop/textures/gui/story/wholesaler_silhouette.png (256x256 RGBA): a figure from the chest up, all grey/black,
a flat cap, a scarf, an overloaded backpack with a crate on top and a thin backlight rim on the right edge. 4x4 supersampling
for clean edges. Pure Python (zlib + struct), run from the repository root:

    python tools/gen_wholesaler_silhouette_240.py
"""
import math
import os
import struct
import zlib

W = H = 256
SS = 4  # supersamples per axis


def ellipse(x, y, cx, cy, rx, ry):
    return ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 <= 1.0


def superellipse(x, y, cx, cy, rx, ry, n=2.6):
    return abs((x - cx) / rx) ** n + abs((y - cy) / ry) ** n <= 1.0


def poly(x, y, pts):
    inside = False
    j = len(pts) - 1
    for i in range(len(pts)):
        xi, yi = pts[i]
        xj, yj = pts[j]
        if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi + 1e-9) + xi:
            inside = not inside
        j = i
    return inside


# a flat cap pulled low, a big scarf, and a backpack taller than the head with a rolled mat and a crate on top
CAP_PEAK = [(92, 104), (68, 116), (72, 122), (112, 116), (120, 104)]
PACK = [(166, 92), (244, 92), (252, 256), (166, 256)]
CRATE = [(178, 40), (228, 36), (232, 80), (182, 82)]
SLAT_A = [(179, 50), (229, 47), (229, 50), (179, 53)]
SLAT_B = [(180, 63), (230, 60), (230, 63), (180, 66)]
STRAP = [(156, 182), (170, 186), (166, 256), (150, 256)]


def body(x, y):
    """0 = outside, 1 = figure, 2 = a shade lighter (crate slats, strap, cap seam)."""
    if poly(x, y, SLAT_A) or poly(x, y, SLAT_B) or poly(x, y, STRAP):
        return 2
    if poly(x, y, CRATE) or poly(x, y, PACK):
        return 1
    if superellipse(x, y, 206, 88, 47, 13, 3.0):  # the rolled mat
        return 1
    if y <= 108 and superellipse(x, y, 122, 104, 42, 30, 2.4):  # cap
        return 2 if 98 <= y <= 101 else 1
    if poly(x, y, CAP_PEAK):
        return 1
    if ellipse(x, y, 122, 124, 31, 36):  # head
        return 1
    if superellipse(x, y, 122, 166, 48, 18, 2.6):  # scarf up to the chin
        return 1
    if superellipse(x, y, 118, 268, 104, 92, 2.4):  # shoulders and coat
        return 1
    return 0


def coverage(px, py):
    inside = band = 0
    for sy in range(SS):
        for sx in range(SS):
            v = body(px + (sx + 0.5) / SS, py + (sy + 0.5) / SS)
            if v:
                inside += 1
                if v == 2:
                    band += 1
    n = SS * SS
    return inside / n, band / n


def main():
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out = os.path.join(root, "common", "src", "main", "resources", "assets", "tcgshop", "textures", "gui", "story", "wholesaler_silhouette.png")
    cov = [[coverage(x, y) for x in range(W)] for y in range(H)]
    rows = bytearray()
    for y in range(H):
        rows.append(0)  # filter: none
        for x in range(W):
            a, band = cov[y][x]
            if a <= 0:
                rows += bytes((0, 0, 0, 0))
                continue
            # base: near black with a faint vertical gradient (lighter towards the top of the hat)
            g = 18 + int(14 * (1 - y / H))
            r, gg, b = g, g + 1, g + 5
            if band > 0:
                r, gg, b = r + 14, gg + 14, b + 16
            # backlight rim: inside pixels close to the right-hand edge of the shape get a cool grey glow
            rim = 0.0
            for d in (2, 4, 6):
                xx = x + d
                if xx >= W or cov[y][xx][0] < 0.5:
                    rim = max(rim, 1.0 - (d - 2) / 6.0)
            # a softer rim along the top edges (light from behind and above)
            for d in (2, 4):
                yy = y - d
                if yy < 0 or cov[yy][x][0] < 0.5:
                    rim = max(rim, 0.45 * (1.0 - (d - 2) / 4.0))
            r = int(r + (165 - r) * rim * 0.9)
            gg = int(gg + (170 - gg) * rim * 0.9)
            b = int(b + (186 - b) * rim * 0.9)
            rows += bytes((min(255, r), min(255, gg), min(255, b), int(round(a * 255))))

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", W, H, 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(bytes(rows), 9)) + chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with open(out, "wb") as f:
        f.write(png)
    print("wrote", out, len(png), "bytes")


if __name__ == "__main__":
    main()
