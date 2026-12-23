#!/usr/bin/env python3
"""
2.1.1 Closing Bell (tcgshop:closing_bell): an original 16x16 item texture (a hand bell: dark wooden handle with a gold
collar, a gold bell body with a highlight and shading, a grey iron clapper under the rim) and its item/generated model.

Recipe and lang are hand-written (data/tcgshop/recipe/closing_bell.json; lang en_us / es_es).

Usage:  python -I -X utf8 tools/gen_closing_bell_211.py      (standard library only; idempotent)
"""
import json
import struct
import zlib
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
ASSETS = PROJECT / "common" / "src" / "main" / "resources" / "assets" / "tcgshop"

PALETTE = {
    ".": (0, 0, 0, 0),
    "k": (52, 36, 18, 255),      # outline
    "w": (110, 72, 38, 255),     # handle wood
    "v": (150, 100, 54, 255),    # handle highlight
    "y": (255, 226, 110, 255),   # gold highlight
    "g": (232, 182, 40, 255),    # gold
    "d": (186, 132, 24, 255),    # gold shade
    "D": (138, 92, 18, 255),     # gold deep shade (rim)
    "i": (150, 156, 166, 255),   # iron clapper
    "I": (96, 100, 110, 255),    # iron shade
}

BELL = [
    "................",
    "......kkkk......",
    "......kvwk......",
    "......kvwk......",
    "......kvwk......",
    ".....kkggkk.....",
    ".....kyggdk.....",
    "....kyygggdk....",
    "....kyggggdk....",
    "...kyygggggdk...",
    "...kygggggddk...",
    "..kyggggggdddk..",
    "..kDDDDDDDDDDk..",
    "...kkkkiikkkk...",
    "......kIIk......",
    ".......kk.......",
]


def write_png(path, rows):
    h, w = len(rows), len(rows[0])
    raw = bytearray()
    for row in rows:
        assert len(row) == w, row
        raw.append(0)
        for ch in row:
            raw += bytes(PALETTE[ch])

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    out = b"\x89PNG\r\n\x1a\n"
    out += chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
    out += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    out += chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(out)


def main():
    assert len(BELL) == 16
    write_png(ASSETS / "textures" / "item" / "closing_bell.png", BELL)
    model = ASSETS / "models" / "item" / "closing_bell.json"
    model.parent.mkdir(parents=True, exist_ok=True)
    model.write_text(json.dumps({"parent": "minecraft:item/generated", "textures": {"layer0": "tcgshop:item/closing_bell"}},
                                indent=1) + "\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
    print("closing bell: OK")
