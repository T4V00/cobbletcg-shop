"""2.3.0: draws the Ball Bandolier item texture (16x16) with pure-Python PNG writing (zlib + struct, no PIL).

A diagonal brown leather strap (darker edges, light stitches) carrying two red / white Poke Balls and a brass
buckle. Run from the project root:  python tools/gen_ball_bandolier_230.py [preview.png]
"""
import os
import struct
import sys
import zlib

W = H = 16
OUT = os.path.join("common", "src", "main", "resources", "assets", "tcgshop", "textures", "item", "ball_bandolier.png")

CLEAR = (0, 0, 0, 0)
EDGE = (58, 34, 18, 255)
LEATHER_D = (110, 66, 34, 255)
LEATHER = (139, 87, 46, 255)
LEATHER_L = (168, 112, 64, 255)
STITCH = (226, 196, 150, 255)
RED = (214, 48, 40, 255)
RED_L = (255, 120, 104, 255)
RED_D = (150, 28, 26, 255)
WHITE = (240, 240, 236, 255)
GREY = (176, 176, 172, 255)
BLACK = (24, 22, 22, 255)
BRASS = (222, 178, 62, 255)
BRASS_D = (150, 110, 30, 255)


def draw():
    px = [[CLEAR for _ in range(W)] for _ in range(H)]
    # strap along x + y = 15, 7 px wide (|d| <= 3): dark edges, lit upper side, stitched middle
    for y in range(H):
        for x in range(W):
            d = x + y - 15
            if abs(d) > 3:
                continue
            if abs(d) == 3:
                px[y][x] = EDGE
            elif d == -2:
                px[y][x] = LEATHER_L
            elif d == 2:
                px[y][x] = LEATHER_D
            elif d == 0:
                px[y][x] = STITCH if x % 2 == 0 else LEATHER
            else:
                px[y][x] = LEATHER
    # balls (5x5) sitting on the strap, outlined where they stick out
    ball = ["_RRR_",
            "RHRRR",
            "KKWKK",
            "WWWWG",
            "_WWG_"]
    cmap = {"R": RED, "H": RED_L, "K": BLACK, "W": WHITE, "G": GREY}
    for bx, by in ((1, 10), (6, 5)):
        cells = set()
        for j, row in enumerate(ball):
            for i, c in enumerate(row):
                if c != "_":
                    px[by + j][bx + i] = cmap[c]
                    cells.add((bx + i, by + j))
        for (x, y) in list(cells):
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                nx, ny = x + dx, y + dy
                if 0 <= nx < W and 0 <= ny < H and (nx, ny) not in cells and px[ny][nx] == CLEAR:
                    px[ny][nx] = RED_D if ny < by + 2 else BLACK
    # brass buckle near the top-right end
    for (x, y) in ((11, 1), (12, 1), (13, 1), (11, 2), (13, 2), (11, 3), (12, 3), (13, 3)):
        px[y][x] = BRASS
    px[2][12] = LEATHER_D
    px[3][13] = BRASS_D
    px[3][12] = BRASS_D
    return px


def png(px, path, scale=1):
    rows = b""
    for y in range(H * scale):
        rows += b"\x00"
        for x in range(W * scale):
            rows += bytes(px[y // scale][x // scale])

    def chunk(t, data):
        c = struct.pack(">I", len(data)) + t + data
        return c + struct.pack(">I", zlib.crc32(t + data) & 0xFFFFFFFF)

    ihdr = struct.pack(">IIBBBBB", W * scale, H * scale, 8, 6, 0, 0, 0)
    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)


if __name__ == "__main__":
    p = draw()
    png(p, OUT)
    print("wrote", OUT)
    if len(sys.argv) > 1:
        png(p, sys.argv[1], 16)
        print("preview", sys.argv[1])
