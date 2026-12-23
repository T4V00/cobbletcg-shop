"""2.4.0: draws the Ground Leveler item texture (16x16) with pure-Python PNG writing (zlib + struct, no PIL).

A steel grader blade with a yellow, black-striped guard and a spirit-level bubble, on a wooden handle, held like a
shovel (handle bottom left). Run from the project root:  python tools/gen_ground_leveler_240.py [preview.png]
"""
import os
import struct
import sys
import zlib

W = H = 16
OUT = os.path.join("common", "src", "main", "resources", "assets", "tcgshop", "textures", "item", "ground_leveler.png")
PAL = {
    ".": (0, 0, 0, 0),
    "o": (40, 26, 14, 255), "w": (137, 95, 48, 255), "l": (176, 128, 70, 255), "d": (98, 66, 32, 255),
    "k": (32, 32, 36, 255), "y": (247, 201, 44, 255), "Y": (255, 231, 120, 255), "u": (190, 140, 22, 255),
    "s": (176, 186, 196, 255), "S": (226, 234, 240, 255), "g": (112, 122, 134, 255), "e": (58, 64, 74, 255),
    "b": (94, 226, 120, 255), "B": (206, 255, 214, 255),
}
ART = [
    "......eee.......",
    ".....eSSse......",
    "......eSsge.....",
    ".......eykge....",
    "......eykyyge...",
    "......kyybYkge..",
    ".......yBbyyuge.",
    "......owkyykusge",
    ".....olwdkkyygSe",
    "....olwdo.kukgse",
    "...olwdo...kege.",
    "..olwdo.....ee..",
    ".olwdo..........",
    "olwdo...........",
    "owdo............",
    ".oo.............",
]


def png(path, scale=1):
    rows = b""
    for y in range(H * scale):
        rows += b"\x00"
        for x in range(W * scale):
            rows += bytes(PAL[ART[y // scale][x // scale]])

    def chunk(t, data):
        c = struct.pack(">I", len(data)) + t + data
        return c + struct.pack(">I", zlib.crc32(t + data) & 0xFFFFFFFF)

    ihdr = struct.pack(">IIBBBBB", W * scale, H * scale, 8, 6, 0, 0, 0)
    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)


if __name__ == "__main__":
    assert len(ART) == H and all(len(r) == W for r in ART)
    png(OUT)
    print("wrote", OUT)
    if len(sys.argv) > 1:
        png(sys.argv[1], 16)
