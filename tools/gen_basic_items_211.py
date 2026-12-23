#!/usr/bin/env python3
"""
2.1.1 basic items: assets of the Basic Card Stand (tcgshop:basic_card_stand) and the Basic Phone (tcgshop:basic_phone).

  * Basic Card Stand: blockstate (facing x part, like every ShopDisplayBlock), block model (vanilla oak textures: a plank
    base and a back rest the two small cards lean on; the cards themselves are drawn by the display renderer),
    item model, loot table (drops itself from part 0). Matches DisplayKind.BASIC_STAND: outline 1..15 x 0..12 x 3..13 px.
  * Basic Phone: an original 16x16 item texture (pixel art in the style of tcg_phone.png: same 8 x 14 footprint, a grey
    plastic body, a small green LCD showing a gold coin, a keypad) and its item/generated model.

Recipes and lang are hand-written (data/tcgshop/recipe/basic_*.json, tcg_phone_from_basic.json; lang en_us / es_es).

Usage:  python -I -X utf8 tools/gen_basic_items_211.py      (standard library only; idempotent)
"""
import json
import struct
import zlib
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
RES = PROJECT / "common" / "src" / "main" / "resources"
ASSETS = RES / "assets" / "tcgshop"
DATA = RES / "data" / "tcgshop"


def write_json(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=1) + "\n", encoding="utf-8", newline="\n")


# ============================================================================================ Basic Card Stand

def stand():
    name = "basic_card_stand"
    model = "tcgshop:block/" + name + "_p0"
    variants = {}
    for facing, rot in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for part in range(16):  # ShopDisplayBlock.PART is 0..15; this 1 x 1 x 1 kind only ever uses part 0
            v = {"model": model}
            if rot:
                v["y"] = rot
            variants["facing=%s,part=%d" % (facing, part)] = v
    write_json(ASSETS / "blockstates" / (name + ".json"), {"variants": variants})

    def box(frm, to, tex):
        return {"from": frm, "to": to,
                "faces": {f: {"texture": tex} for f in ("north", "south", "east", "west", "up", "down")}}

    elements = [
        box([1, 0, 3], [15, 2, 13], "#wood"),        # plank base
        box([1, 2, 9.5], [15, 9, 10.5], "#wood"),    # back rest (the cards lean back 12 degrees onto it)
        box([7.5, 2, 7.5], [8.5, 8, 9.5], "#trim"),  # divider between the two cards
        box([2, 2, 10.5], [3, 6, 12.5], "#trim"),    # left brace
        box([13, 2, 10.5], [14, 6, 12.5], "#trim"),  # right brace
    ]
    write_json(ASSETS / "models" / "block" / (name + "_p0.json"), {
        "parent": "minecraft:block/block",
        "textures": {"wood": "minecraft:block/oak_planks", "trim": "minecraft:block/stripped_oak_log",
                     "particle": "minecraft:block/oak_planks"},
        "elements": elements,
    })
    write_json(ASSETS / "models" / "item" / (name + ".json"), {"parent": model})
    write_json(DATA / "loot_table" / "blocks" / (name + ".json"), {
        "type": "minecraft:block",
        "pools": [{
            "rolls": 1,
            "entries": [{"type": "minecraft:item", "name": "tcgshop:" + name}],
            "conditions": [
                {"condition": "minecraft:survives_explosion"},
                {"condition": "minecraft:block_state_property", "block": "tcgshop:" + name, "properties": {"part": "0"}},
            ],
        }],
    })


# ============================================================================================ Basic Phone

PALETTE = {
    ".": (0, 0, 0, 0),
    "k": (40, 43, 50, 255),      # outline
    "b": (126, 134, 150, 255),   # body
    "h": (168, 176, 190, 255),   # body highlight
    "s": (92, 99, 114, 255),     # body shade
    "g": (44, 92, 58, 255),      # LCD dark
    "l": (96, 168, 104, 255),    # LCD light
    "c": (242, 194, 48, 255),    # coin
    "o": (190, 140, 30, 255),    # coin shade
    "p": (221, 230, 240, 255),   # keypad keys
    "r": (214, 72, 60, 255),     # red key
    "e": (88, 190, 110, 255),    # green key
}

PHONE = [
    "................",
    "....kkkkkkkk....",
    "....khhhhhbk....",
    "....khggggsk....",
    "....kglllgsk....",
    "....kglcclgk....",
    "....kgcoocgk....",
    "....kglcclgk....",
    "....khggggsk....",
    "....kbebbrbk....",
    "....kpbpbpsk....",
    "....kbbbbbsk....",
    "....kpbpbpsk....",
    "....ksssssbk....",
    "....kkkkkkkk....",
    "................",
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


def phone():
    write_png(ASSETS / "textures" / "item" / "basic_phone.png", PHONE)
    write_json(ASSETS / "models" / "item" / "basic_phone.json",
               {"parent": "minecraft:item/generated", "textures": {"layer0": "tcgshop:item/basic_phone"}})


if __name__ == "__main__":
    stand()
    phone()
    print("basic items: OK")
