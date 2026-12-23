"""2.3.0 (story): Don Cobbledome's silhouette, drawn from vector shapes (no AI art, no downloaded art).

Writes assets/tcgshop/textures/gui/story/don_silhouette.png (256x256 RGBA): a figure from the chest up, all grey/black,
with an absurdly tall top hat, a wide brim, a popped collar and a thin backlight rim on the right edge. 4x4 supersampling
for clean edges. Pure Python (zlib + struct), run from the repository root:

    python tools/gen_don_silhouette_230.py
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


# the hat: the crown flares a little towards the top, a band near the brim
CROWN = [(86, 114), (80, 10), (176, 10), (170, 114)]
BAND = [(85, 106), (84, 90), (172, 90), (171, 106)]
COLLAR_L = [(80, 210), (100, 166), (124, 204)]
COLLAR_R = [(176, 210), (156, 166), (132, 204)]


def body(x, y):
    """0 = outside, 1 = figure, 2 = hat band (a shade lighter)."""
    if poly(x, y, BAND):
        return 2
    if poly(x, y, CROWN):
        return 1
    if ellipse(x, y, 128, 115, 104, 11):  # the brim (wider than the shoulders)
        return 1
    if ellipse(x, y, 128, 150, 31, 33):  # head
        return 1
    if 115 <= x <= 141 and 166 <= y <= 205:  # neck
        return 1
    if poly(x, y, COLLAR_L) or poly(x, y, COLLAR_R):
        return 1
    if superellipse(x, y, 128, 272, 122, 76, 2.2):  # shoulders and chest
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
    out = os.path.join(root, "common", "src", "main", "resources", "assets", "tcgshop", "textures", "gui", "story", "don_silhouette.png")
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
