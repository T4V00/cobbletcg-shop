#!/usr/bin/env python3
"""
2.7.0: the Building Plans (items tcgshop:plan_<id>): homes, small shops, a trainers' clinic, a supply store, a
small stadium, wool statues of original creatures and the Create structures. Writes data/tcgshop/tcgshop_plan/<id>.json (design JSON v2) and
index.json. Usage: python -X utf8 tools/gen_builds.py [--sheet out.png] [ids...]
"""
import json
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import design_kit as k  # noqa: E402
from design_kit import Build, S  # noqa: E402

OUT = k.DATA / "tcgshop_plan"
PLANS = {}


def plan(group):
    def deco(f):
        PLANS[f.__name__] = (group, f)
        return f
    return deco


def yard(b, ground="grass_block", path="dirt_path", door=None):
    for x in range(b.w):
        for z in range(b.d):
            if (x, 0, z) not in b.cells:
                b.put(x, 0, z, ground)
    if door:
        for z in range(door[1]):
            b.put(door[0], 0, z, path)


def table(b, x, y, z, wood="oak", chairs=()):
    b.put(x, y, z, wood + "_fence"); b.put(x, y + 1, z, wood + "_pressure_plate")
    for d in chairs:
        dx, dz = k.DIRV[d]
        b.stair(x + dx, y, z + dz, wood, d)


def tree(b, x, z, wood="cherry", h=4):
    b.box(x, 1, z, x, h, z, S(wood + "_log", axis="y"))
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            for dy in range(0, 3):
                r = abs(dx) + abs(dz) + dy
                if r <= 3 and b.inb(x + dx, h + dy, z + dz):
                    b.soft(x + dx, h + dy, z + dz, wood + "_leaves")


# =============================================================================================== homes

@plan("home")
def cabin():
    b = Build("cabin", 13, 12, 14)
    b.box(1, 0, 3, 11, 0, 12, "spruce_planks"); b.box(1, 0, 1, 11, 0, 2, "stripped_spruce_log[axis=x]")
    log = "spruce_log[axis=x]"
    b.ring(1, 3, 11, 12, 1, 1, "cobblestone")
    for y in (2, 3, 4):
        b.box(1, y, 3, 11, y, 3, log); b.box(1, y, 12, 11, y, 12, log)
        b.box(1, y, 4, 1, y, 11, "spruce_log[axis=z]"); b.box(11, y, 4, 11, y, 11, "spruce_log[axis=z]")
    b.posts([(1, 3), (11, 3), (1, 12), (11, 12)], 1, 4, "stripped_spruce_log[axis=y]")
    b.door(6, 3, "spruce")
    for x in (3, 4, 8, 9):
        b.box(x, 2, 3, x, 3, 3, "glass_pane"); b.box(x, 2, 12, x, 3, 12, "glass_pane")
    for z in (6, 7, 9, 10):
        b.box(1, 2, z, 1, 3, z, "glass_pane")
    # porch
    b.posts([(1, 1), (4, 1), (8, 1), (11, 1)], 1, 4, "spruce_fence")
    for x in (2, 3, 9, 10):
        b.put(x, 1, 1, "spruce_fence")
    b.box(1, 1, 2, 1, 1, 2, "spruce_fence"); b.box(11, 1, 2, 11, 1, 2, "spruce_fence")
    b.box(1, 5, 1, 11, 5, 12, "spruce_planks")
    b.gable(0, 0, 12, 13, 5, "dark_oak", ridge="z", fill=("spruce_planks", (3, 12)))
    b.box(6, 7, 3, 6, 8, 3, "glass_pane"); b.box(6, 7, 12, 6, 8, 12, "glass_pane")
    b.box(5, 5, 4, 7, 5, 11, None); b.box(2, 5, 4, 4, 5, 6, None); b.box(8, 5, 4, 10, 5, 6, None)  # open ceiling, a loft at the back
    for x in (3, 9):
        b.lantern(x, 4, 2)
    # stone fireplace and chimney on the right wall
    b.box(10, 1, 7, 10, 4, 9, "stone_bricks"); b.put(10, 1, 8, "campfire[facing=west,lit=true,signal_fire=false,waterlogged=false]"); b.put(10, 2, 8, None)
    b.box(11, 1, 8, 11, 11, 8, "stone_bricks")
    b.box(10, 5, 8, 10, 6, 8, "stone_bricks")
    # inside
    b.box(4, 1, 6, 8, 1, 9, "red_carpet"); b.box(5, 1, 7, 7, 1, 8, "white_carpet")
    b.stair(8, 1, 7, "spruce", "west"); b.stair(8, 1, 9, "spruce", "west")
    b.put(2, 1, 4, "crafting_table"); b.put(2, 1, 5, "furnace[facing=east,lit=false]"); b.put(2, 1, 6, "chest[facing=east,type=single,waterlogged=false]")
    b.bed(3, 1, 10, "red", "south"); b.put(2, 1, 11, "bookshelf"); b.put(4, 1, 11, "barrel[facing=up,open=false]"); b.lantern(4, 2, 11, False)
    b.put(10, 1, 11, "bookshelf"); b.put(10, 2, 11, "bookshelf"); b.put(9, 1, 11, "bookshelf"); b.put(9, 2, 11, "potted_fern")
    table(b, 9, 1, 5, "spruce", ("north", "west"))
    b.put(6, 10, 7, "chain[axis=y]"); b.put(6, 9, 7, "chain[axis=y]"); b.lantern(6, 8, 7)
    yard(b, "grass_block", "coarse_dirt", (6, 1))
    b.put(0, 1, 2, "sweet_berry_bush[age=2]"); b.put(12, 1, 5, "fern"); b.put(12, 1, 11, "fern"); b.put(0, 1, 9, "fern")
    return b


@plan("home")
def family_house():
    b = Build("family_house", 17, 15, 15)
    W = "white_terracotta"
    b.box(2, 0, 3, 14, 0, 12, "oak_planks"); b.box(6, 0, 1, 10, 0, 2, "stone_bricks")
    b.ring(2, 3, 14, 12, 1, 1, "bricks"); b.ring(2, 3, 14, 12, 2, 8, W)
    b.posts([(2, 3), (14, 3), (2, 12), (14, 12), (5, 3), (11, 3), (5, 12), (11, 12)], 1, 8, "stripped_dark_oak_log[axis=y]")
    for z in (3, 12):
        b.box(3, 5, z, 13, 5, z, "stripped_dark_oak_log[axis=x]")
    for x in (2, 14):
        b.box(x, 5, 4, x, 5, 11, "stripped_dark_oak_log[axis=z]")
    b.box(3, 5, 4, 13, 5, 11, "oak_planks")
    b.door(8, 3, "dark_oak")
    for x in (3, 4, 12, 13):
        for y0 in (2, 6):
            b.box(x, y0, 3, x, y0 + 1, 3, "glass_pane"); b.box(x, y0, 12, x, y0 + 1, 12, "glass_pane")
    for z in (6, 7, 9, 10):
        for x in (2, 14):
            b.box(x, 2, z, x, 3, z, "glass_pane"); b.box(x, 6, z, x, 7, z, "glass_pane")
    b.box(7, 6, 3, 9, 7, 3, "glass_pane")
    for x in (3, 4, 12, 13):
        b.put(x, 1, 2, "spruce_trapdoor[facing=north,half=top,open=true,powered=false,waterlogged=false]")
        b.put(x, 1, 2, "flowering_azalea_leaves")
    # porch
    b.posts([(6, 1), (10, 1)], 1, 3, "dark_oak_fence")
    b.gable(5, 0, 11, 3, 4, "brick", ridge="z", fill=(W, (1,)), full="bricks") if False else None
    for x in range(5, 12):
        b.slab(x, 4, 1, "brick"); b.slab(x, 4, 2, "brick")
    b.lantern(7, 3, 2) if False else None
    b.put(6, 4, 0, None)
    # roof
    b.box(2, 9, 3, 14, 9, 12, "oak_planks")
    b.gable(1, 2, 15, 13, 9, "brick", ridge="x", fill=(W, (2, 14)), full="bricks")
    for (x, y) in ((2, 11), (14, 11)):
        b.box(x, y, 7, x, y, 8, "glass_pane")
    b.box(12, 10, 10, 12, 14, 10, "stone_bricks"); b.put(12, 14, 10, "stone_brick_wall")
    # stairs up along the back wall
    for i, x in enumerate((4, 5, 6, 7)):
        b.stair(x, 1 + i, 11, "oak", "east")
        for y in range(1, 1 + i):
            b.put(x, y, 11, "oak_planks")
    b.stair(8, 5, 11, "oak", "east")
    b.box(5, 5, 11, 7, 5, 11, None)
    for x in (4, 5, 6, 7):
        b.put(x, 6, 10, "oak_fence")
    # kitchen, table, living
    b.put(13, 1, 4, "smoker[facing=west,lit=false]"); b.put(13, 1, 5, "crafting_table"); b.put(13, 1, 6, "water_cauldron[level=3]"); b.put(13, 1, 7, "barrel[facing=up,open=false]")
    table(b, 11, 1, 8, "dark_oak", ("east", "west", "north", "south"))
    b.box(4, 1, 5, 6, 1, 8, "light_blue_carpet")
    b.stair(3, 1, 6, "dark_oak", "west"); b.stair(3, 1, 7, "dark_oak", "west"); b.put(3, 1, 8, "bookshelf"); b.put(3, 1, 5, "bookshelf"); b.put(3, 2, 5, "potted_poppy")
    # bedrooms
    b.box(8, 6, 4, 8, 8, 9, W); b.box(9, 6, 9, 13, 8, 9, W) if False else None
    b.put(8, 6, 8, None); b.put(8, 7, 8, None)
    b.door(8, 8, "oak", "west", y=6, mark=False)
    b.bed(11, 6, 10, "blue", "south"); b.bed(12, 6, 10, "blue", "south"); b.put(13, 6, 11, "bookshelf"); b.put(10, 6, 11, "chest[facing=north,type=single,waterlogged=false]")
    b.box(10, 6, 5, 12, 6, 7, "blue_carpet"); b.put(13, 6, 4, "loom[facing=west]")
    b.bed(3, 6, 5, "yellow", "north"); b.put(4, 6, 4, "bookshelf"); b.box(4, 6, 6, 6, 6, 8, "yellow_carpet"); b.put(7, 6, 4, "chest[facing=south,type=single,waterlogged=false]")
    for (x, y, z) in ((5, 4, 6), (11, 4, 6), (5, 8, 7), (11, 8, 7)):
        b.lantern(x, y, z)
    yard(b, "grass_block", "gravel", (8, 1))
    for z in (0,):
        for x in list(range(0, 7)) + list(range(10, 17)):
            b.put(x, 1, z, "oak_fence")
    for z in range(1, 15):
        b.put(0, 1, z, "oak_fence"); b.put(16, 1, z, "oak_fence")
    for x in range(1, 16):
        b.put(x, 1, 14, "oak_fence")
    for i, (x, z) in enumerate(((1, 2), (4, 1), (12, 1), (15, 2), (13, 1), (3, 1))):
        b.soft(x, 1, z, ("poppy", "dandelion", "cornflower", "oxeye_daisy")[i % 4])
    return b


@plan("home")
def modern_villa():
    b = Build("modern_villa", 19, 11, 16)
    W, G, F = "white_concrete", "gray_concrete", "light_gray_stained_glass_pane"
    b.box(0, 0, 0, 18, 0, 15, "smooth_stone")
    for x in range(19):
        for z in range(16):
            if z < 4 and x < 9 or z > 14: b.put(x, 0, z, "grass_block")
    b.box(1, 0, 4, 17, 0, 14, "birch_planks")
    # ground floor
    b.ring(1, 4, 17, 14, 1, 3, W); b.box(1, 4, 4, 17, 4, 14, W)
    b.box(2, 4, 5, 16, 4, 13, "birch_planks")
    b.box(2, 1, 4, 7, 3, 4, F); b.box(17, 1, 6, 17, 3, 9, F); b.box(12, 2, 14, 15, 2, 14, F); b.box(1, 2, 7, 1, 2, 11, F)
    b.box(8, 1, 4, 10, 3, 4, "stripped_dark_oak_log[axis=y]"); b.door(9, 4, "dark_oak")
    # upper volume, turned and overhanging the front
    b.ring(8, 2, 18, 11, 5, 8, G); b.box(8, 4, 2, 18, 4, 11, G); b.box(8, 9, 2, 18, 9, 11, W); b.box(9, 4, 5, 16, 4, 10, "birch_planks")
    b.box(10, 6, 2, 16, 7, 2, F); b.box(18, 6, 4, 18, 7, 9, F); b.box(8, 5, 6, 8, 7, 9, F); b.box(8, 5, 7, 8, 6, 7, None)
    b.door(8, 7, "dark_oak", "west", y=5, mark=False)
    b.ring(8, 2, 18, 11, 9, 9, G)
    b.box(18, 1, 2, 18, 3, 2, G)
    b.box(8, 1, 2, 8, 3, 2, G)
    # roof terrace
    for x in range(1, 8):
        b.put(x, 5, 4, "white_stained_glass_pane"); b.put(x, 5, 14, "white_stained_glass_pane")
    for z in range(4, 15):
        b.put(1, 5, z, "white_stained_glass_pane")
    b.box(8, 5, 14, 17, 5, 14, S("smooth_quartz_slab", type="bottom")); b.box(17, 5, 12, 17, 5, 13, S("smooth_quartz_slab", type="bottom"))
    b.box(3, 5, 11, 5, 5, 12, "moss_block"); b.put(4, 6, 11, "azalea"); b.put(3, 6, 12, "azalea"); b.stair(3, 5, 7, "birch", "west"); b.stair(3, 5, 8, "birch", "west")
    # pool
    b.box(1, 0, 0, 7, 0, 3, "light_blue_concrete"); b.box(1, 1, 0, 7, 1, 3, "smooth_quartz"); b.box(2, 1, 1, 6, 1, 2, "water[level=0]")
    # inside, stairs along the back wall
    for i, x in enumerate((11, 12, 13, 14)):
        b.stair(x, 1 + i, 10, "birch", "east")
        for y in range(1, 1 + i): b.put(x, y, 10, "white_concrete")
    b.box(12, 4, 10, 13, 4, 10, None); b.put(11, 4, 10, None)
    b.box(15, 1, 13, 16, 1, 13, "smooth_quartz"); b.put(14, 1, 13, "smoker[facing=north,lit=false]"); b.put(13, 1, 13, "water_cauldron[level=3]"); b.put(12, 1, 13, "crafting_table"); b.put(16, 2, 13, "potted_bamboo")
    b.box(3, 1, 7, 6, 1, 10, "gray_carpet")
    for z in (7, 8, 9): b.stair(2, 1, z, "quartz", "west")
    b.put(4, 1, 8, "smooth_quartz_slab[type=bottom]"); b.put(4, 1, 9, "smooth_quartz_slab[type=bottom]")
    b.box(3, 1, 13, 7, 1, 13, "bookshelf"); b.put(4, 2, 13, "potted_azalea_bush"); b.put(6, 2, 13, "potted_cactus")
    b.bed(14, 5, 8, "white", "south") if False else None
    b.bed(12, 5, 4, "cyan", "north"); b.bed(13, 5, 4, "cyan", "north"); b.put(11, 5, 3, "bookshelf"); b.put(14, 5, 3, "bookshelf"); b.box(11, 5, 6, 14, 5, 7, "cyan_carpet")
    b.put(17, 5, 3, "chest[facing=west,type=single,waterlogged=false]"); b.put(17, 5, 10, "potted_flowering_azalea_bush")
    for (x, y, z) in ((4, 4, 8), (14, 4, 7), (9, 4, 12), (12, 9, 6), (15, 9, 6)):
        b.put(x, y, z, "sea_lantern")
    return b


@plan("home")
def blossom_house():
    b = Build("blossom_house", 15, 13, 15)
    b.box(1, 0, 3, 13, 0, 13, "polished_andesite")
    b.box(2, 1, 4, 12, 1, 12, "spruce_planks"); b.box(1, 1, 3, 13, 1, 13, S("spruce_slab", type="bottom")) if False else None
    for x in range(1, 14):
        for z in (3, 13): b.slab(x, 1, z, "spruce", "top")
    for z in range(4, 13):
        for x in (1, 13): b.slab(x, 1, z, "spruce", "top")
    b.put(7, 1, 2, "stone_brick_slab[type=bottom]")
    b.ring(2, 4, 12, 12, 2, 4, "calcite")
    b.posts([(2, 4), (12, 4), (2, 12), (12, 12), (5, 4), (9, 4), (5, 12), (9, 12), (2, 8), (12, 8)], 2, 4, "stripped_cherry_log[axis=y]")
    b.box(3, 5, 5, 11, 5, 11, "cherry_planks"); b.ring(2, 4, 12, 12, 5, 5, "stripped_cherry_log[axis=x]")
    b.door(7, 4, "cherry", y=2)
    for x in (3, 4, 10, 11):
        b.box(x, 3, 4, x, 3, 4, "white_stained_glass_pane"); b.put(x, 3, 12, "white_stained_glass_pane")
    for z in (6, 10):
        for x in (2, 12): b.put(x, 3, z, "white_stained_glass_pane")
    # two swept roofs with a clerestory between
    T = "deepslate_tile"
    b.hip(0, 2, 14, 14, 5, T, "deepslate_tiles", 3) if False else None
    def swept(x0, z0, x1, z1, y, rings):
        for i in range(rings):
            for x in range(x0, x1 + 1):
                b.stair(x, y, z0, T, "south"); b.stair(x, y, z1, T, "north")
            for z in range(z0, z1 + 1):
                b.stair(x0, y, z, T, "east"); b.stair(x1, y, z, T, "west")
            for (x, z, f) in ((x0, z0, "south"), (x1, z0, "south"), (x0, z1, "north"), (x1, z1, "north")):
                b.stair(x, y, z, T, f)
                if i == 0: b.put(x, y + 1, z, T + "_slab[type=bottom]")
            b.ring(x0 + 1, z0 + 1, x1 - 1, z1 - 1, y, y, "deepslate_tiles")
            x0 += 1; z0 += 1; x1 -= 1; z1 -= 1; y += 1
        return x0, z0, x1, z1, y
    x0, z0, x1, z1, y = swept(0, 2, 14, 14, 5, 3)
    b.box(x0, y - 1, z0, x1, y - 1, z1, "cherry_planks")
    b.ring(4, 6, 10, 10, 8, 8, "calcite"); b.box(5, 8, 6, 9, 8, 6, "white_stained_glass_pane"); b.box(5, 8, 10, 9, 8, 10, "white_stained_glass_pane")
    x0, z0, x1, z1, y = swept(3, 5, 11, 11, 9, 3)
    b.box(x0, y, z0, x1, y, z1, "deepslate_tile_slab[type=bottom]"); b.box(x0, y - 1, z0, x1, y - 1, z1, "deepslate_tiles")
    b.box(5, 7, 7, 9, 7, 9, None)
    # inside: tatami, low table, beds
    b.box(3, 1, 5, 11, 1, 11, "bamboo_mosaic"); b.box(3, 2, 5, 3, 2, 5, "bookshelf")
    b.put(5, 2, 7, "cherry_slab[type=bottom]"); b.put(6, 2, 7, "cherry_slab[type=bottom]"); b.put(5, 2, 6, "pink_carpet"); b.put(6, 2, 8, "pink_carpet"); b.put(4, 2, 7, "pink_carpet")
    b.bed(10, 2, 9, "pink", "south"); b.bed(11, 2, 9, "pink", "south"); b.put(9, 2, 11, "chest[facing=north,type=single,waterlogged=false]")
    b.put(3, 2, 11, "furnace[facing=east,lit=false]"); b.put(3, 2, 10, "crafting_table"); b.put(4, 2, 11, "barrel[facing=up,open=false]"); b.put(4, 3, 11, "potted_cherry_sapling")
    b.put(3, 3, 5, "potted_pink_tulip"); b.lantern(7, 8, 8) if False else None
    for (x, z) in ((4, 9), (10, 6)): b.lantern(x, 4, z)
    for x in (5, 9): b.lantern(x, 4, 3)
    yard(b, "grass_block", "gravel", (7, 3)); b.put(7, 0, 2, "polished_andesite")
    tree(b, 2, 0, "cherry", 4) if False else None
    for (x, z, n) in ((4, 1, 3), (10, 1, 4), (0, 6, 2), (14, 9, 3), (11, 0, 2), (3, 0, 1)):
        b.put(x, 1, z, f"pink_petals[facing=north,flower_amount={n}]")
    b.put(1, 1, 1, "stone_brick_wall"); b.lantern(1, 2, 1, False); b.put(13, 1, 1, "stone_brick_wall"); b.lantern(13, 2, 1, False)
    return b


# =============================================================================================== small shops

@plan("shop")
def cafe():
    b = Build("cafe", 13, 9, 13)
    b.box(1, 0, 3, 11, 0, 11, "spruce_planks")
    for x in range(1, 12):
        for z in range(3, 12):
            if (x + z) % 2: b.put(x, 0, z, "birch_planks")
    b.box(0, 0, 0, 12, 0, 2, "bricks")
    b.ring(1, 3, 11, 11, 1, 1, "dark_oak_planks"); b.ring(1, 3, 11, 11, 2, 4, "brown_terracotta")
    b.posts([(1, 3), (11, 3), (1, 11), (11, 11)], 1, 5, "stripped_dark_oak_log[axis=y]")
    b.box(2, 2, 3, 4, 3, 3, "glass_pane"); b.box(8, 2, 3, 10, 3, 3, "glass_pane"); b.box(1, 2, 5, 1, 3, 6, "glass_pane"); b.box(11, 2, 5, 11, 3, 6, "glass_pane"); b.box(11, 2, 8, 11, 3, 9, "glass_pane")
    b.door(6, 3, "dark_oak")
    b.box(2, 5, 3, 10, 5, 3, "white_concrete"); b.box(5, 5, 3, 7, 5, 3, "brown_concrete")
    for x in range(1, 12):  # striped awning
        b.stair(x, 4, 2, "dark_oak", "south") if False else b.put(x, 4, 2, ("green" if x % 2 else "white") + "_wool")
    b.box(1, 5, 4, 11, 5, 11, "dark_oak_planks"); b.ring(1, 3, 11, 11, 6, 6, "brick_wall") if False else None
    b.box(1, 5, 11, 11, 5, 11, "stripped_dark_oak_log[axis=x]")
    for x in range(1, 12):
        for z in (3, 11): b.slab(x, 6, z, "brick")
    for z in range(4, 11):
        for x in (1, 11): b.slab(x, 6, z, "brick")
    # a giant cup on the roof
    b.box(5, 6, 6, 7, 7, 8, "white_concrete"); b.box(5, 8, 6, 7, 8, 8, "white_concrete"); b.put(6, 8, 7, "brown_concrete_powder"); b.put(4, 7, 7, "white_concrete"); b.put(4, 6, 7, "quartz_stairs[facing=east,half=top,shape=straight]")
    # counter, coffee machine, cakes
    b.box(3, 1, 8, 9, 1, 8, "dark_oak_planks"); b.box(3, 2, 8, 9, 2, 8, "smooth_stone_slab[type=bottom]"); b.put(6, 2, 8, "cake[bites=0]"); b.put(8, 2, 8, "cake[bites=2]")
    b.put(9, 1, 8, None); b.put(9, 2, 8, None)
    for x in (3, 5, 7): b.put(x, 1, 7, "dark_oak_stairs[facing=south,half=bottom,shape=straight]") if False else None
    b.put(3, 1, 10, "barrel[facing=up,open=false]"); b.put(4, 1, 10, "smoker[facing=north,lit=true]"); b.put(5, 1, 10, "brewing_stand[has_bottle_0=true,has_bottle_1=true,has_bottle_2=false]"); b.put(6, 1, 10, "water_cauldron[level=3]"); b.put(7, 1, 10, "barrel[facing=up,open=false]"); b.put(7, 2, 10, "potted_red_tulip")
    b.box(3, 3, 10, 7, 3, 10, "bookshelf")
    table(b, 3, 1, 5, "spruce", ("west", "east")); table(b, 9, 1, 5, "spruce", ("west", "east"))
    for (x, z) in ((3, 6), (9, 6), (6, 9), (6, 6)): b.lantern(x, 4, z)
    # terrace
    table(b, 2, 1, 1, "dark_oak", ("west", "east")); table(b, 10, 1, 1, "dark_oak", ("west", "east"))
    b.put(0, 1, 2, "flowering_azalea"); b.put(12, 1, 2, "flowering_azalea"); b.put(0, 0, 2, "grass_block"); b.put(12, 0, 2, "grass_block")
    yard(b, "bricks")
    return b


@plan("shop")
def flower_shop():
    b = Build("flower_shop", 11, 9, 12)
    b.box(1, 0, 3, 9, 0, 10, "moss_block"); b.box(4, 0, 3, 6, 0, 10, "birch_planks")
    b.ring(1, 3, 9, 10, 1, 1, "mossy_stone_bricks"); b.ring(1, 3, 9, 10, 2, 4, "glass_pane")
    b.posts([(1, 3), (9, 3), (1, 10), (9, 10), (3, 3), (7, 3), (3, 10), (7, 10), (1, 6), (9, 6)], 1, 4, "stripped_birch_log[axis=y]")
    b.door(5, 3, "birch"); b.box(4, 1, 3, 4, 2, 3, "birch_planks"); b.box(6, 1, 3, 6, 2, 3, "birch_planks")
    b.ring(1, 3, 9, 10, 5, 5, "stripped_birch_log[axis=x]")
    # glass gable
    for i in range(0, 4):
        for z in range(3, 11):
            for x in {1 + i, 9 - i}:
                b.put(x, 5 + i, z, "stripped_birch_log[axis=z]" if z in (3, 10) else "lime_stained_glass")
        for x in range(2 + i, 9 - i):
            for z in (3, 10): b.soft(x, 5 + i, z, "lime_stained_glass")
    b.box(5, 8, 3, 5, 8, 10, "stripped_birch_log[axis=z]")
    # flower beds inside and out
    fl = ("poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley", "dandelion")
    i = 0
    for z in range(4, 10):
        for x in (2, 3, 7, 8):
            b.put(x, 1, z, fl[(i * 5) % 12]); i += 1
    b.box(4, 1, 8, 6, 1, 8, "birch_planks"); b.put(6, 1, 8, None); b.put(4, 2, 8, "potted_allium"); b.put(5, 2, 8, "potted_red_tulip")
    b.put(4, 1, 9, "composter[level=4]")
    for z in (5, 8): b.put(5, 7, z, "chain[axis=y]"); b.lantern(5, 6, z)
    for x in (0, 1, 2, 3, 7, 8, 9, 10):
        b.put(x, 0, 1, "grass_block"); b.put(x, 0, 2, "grass_block")
        b.put(x, 1, 1, fl[(x * 7) % 12]); b.put(x, 1, 2, fl[(x * 7 + 4) % 12])
    for x in (0, 10):
        for z in range(3, 12): b.put(x, 0, z, "grass_block")
    b.put(2, 1, 0, "barrel[facing=up,open=false]"); b.put(2, 2, 0, "flowering_azalea"); b.put(8, 1, 0, "barrel[facing=up,open=false]"); b.put(8, 2, 0, "azalea")
    yard(b, "stone_bricks")
    return b


@plan("shop")
def ramen_stand():
    b = Build("ramen_stand", 11, 8, 8)
    b.box(0, 0, 0, 10, 0, 7, "polished_andesite"); b.box(1, 0, 3, 9, 0, 6, "dark_oak_planks")
    b.posts([(1, 2), (9, 2), (1, 6), (9, 6)], 1, 4, "stripped_dark_oak_log[axis=y]")
    b.box(2, 1, 6, 8, 4, 6, "dark_oak_planks"); b.box(1, 1, 3, 1, 4, 5, "red_terracotta"); b.box(9, 1, 3, 9, 4, 5, "red_terracotta")
    b.box(2, 1, 3, 8, 1, 3, "dark_oak_planks"); b.box(2, 2, 3, 8, 2, 3, "polished_blackstone_slab[type=bottom]"); b.put(8, 1, 3, "dark_oak_fence_gate[facing=north,in_wall=false,open=false,powered=false]"); b.put(8, 2, 3, None)
    for x in (2, 4, 6): b.put(x, 1, 2, "dark_oak_stairs[facing=north,half=bottom,shape=straight]") if False else b.put(x, 1, 1, "dark_oak_slab[type=bottom]")
    # noren (cloth) over the counter
    for x in range(2, 9): b.put(x, 4, 2, ("red" if x % 2 == 0 else "white") + "_wool")
    b.put(1, 4, 2, "stripped_dark_oak_log[axis=y]")
    x0, z0, x1, z1 = 0, 1, 10, 7
    for i in range(3):
        for x in range(x0, x1 + 1):
            b.stair(x, 5 + i, z0, "dark_oak", "south"); b.stair(x, 5 + i, z1, "dark_oak", "north")
        for z in range(z0, z1 + 1):
            b.stair(x0, 5 + i, z, "dark_oak", "east"); b.stair(x1, 5 + i, z, "dark_oak", "west")
        for (x, z, f) in ((x0, z0, "south"), (x1, z0, "south"), (x0, z1, "north"), (x1, z1, "north")): b.stair(x, 5 + i, z, "dark_oak", f)
        if z1 - z0 > 1: b.ring(x0 + 1, z0 + 1, x1 - 1, z1 - 1, 5 + i, 5 + i, "dark_oak_planks")
        x0 += 1; z0 += 1; x1 -= 1; z1 -= 1
    b.box(3, 7, 4, 7, 7, 4, "dark_oak_planks")
    # kitchen
    b.put(2, 1, 5, "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]"); b.put(3, 1, 5, "water_cauldron[level=3]"); b.put(4, 1, 5, "smoker[facing=north,lit=true]"); b.put(5, 1, 5, "barrel[facing=up,open=false]"); b.put(6, 1, 5, "barrel[facing=up,open=false]")
    b.put(5, 2, 5, "potted_bamboo"); b.put(4, 3, 5, "dark_oak_slab[type=top]"); b.put(5, 3, 5, "dark_oak_slab[type=top]"); b.put(6, 3, 5, "dark_oak_slab[type=top]")
    for x in (0, 10): b.lantern(x, 4, 1, True, "lantern")
    b.lantern(5, 4, 4) if False else None
    b.put(5, 5, 4, "dark_oak_planks"); b.lantern(5, 4, 4)
    b.put(5, 6, 4, "dark_oak_planks")
    return b


@plan("shop")
def berry_stand():
    b = Build("berry_stand", 9, 7, 7)
    b.box(0, 0, 0, 8, 0, 6, "grass_block"); b.box(1, 0, 1, 7, 0, 5, "coarse_dirt"); b.box(2, 0, 3, 6, 0, 5, "oak_planks")
    b.posts([(1, 1), (7, 1), (1, 5), (7, 5)], 1, 4, "oak_fence")
    for i, x in enumerate(range(0, 9)):
        c = ("pink" if x % 2 == 0 else "white") + "_wool"
        b.box(x, 5, 1, x, 5, 5, c)
        b.put(x, 4, 0, c)
        b.put(x, 5, 0, c)
    b.box(1, 6, 2, 7, 6, 4, S("oak_slab", type="bottom"))
    for x, t in ((2, "melon"), (3, "pumpkin"), (4, "barrel[facing=up,open=false]"), (5, "hay_block[axis=y]"), (6, "melon")): b.put(x, 1, 2, "composter[level=7]"); b.put(x, 2, 2, t if x in (3, 5) else None) if False else None
    b.put(4, 1, 2, "oak_planks"); b.put(4, 2, 2, "potted_flowering_azalea_bush")
    b.put(2, 1, 5, "barrel[facing=up,open=false]"); b.put(3, 1, 5, "melon"); b.put(5, 1, 5, "pumpkin"); b.put(6, 1, 5, "chest[facing=north,type=single,waterlogged=false]"); b.put(2, 2, 5, "melon")
    b.lantern(4, 4, 3)
    b.put(0, 1, 3, "sweet_berry_bush[age=3]"); b.put(8, 1, 3, "sweet_berry_bush[age=3]"); b.put(0, 1, 5, "sweet_berry_bush[age=2]"); b.put(8, 1, 5, "sweet_berry_bush[age=3]")
    return b


# =============================================================================================== for trainers

def crest(b, cx, cy, z, rows, col, back=None):
    """A flat sign in the x-y plane: rows of characters, top row first; '.' = empty."""
    for j, row in enumerate(rows):
        for i, ch in enumerate(row):
            if ch != ".": b.put(cx - len(row) // 2 + i, cy - j, z, col[ch])


HEART = (".aa.aa.", "aabaaaa", "aaaaaaa", ".aaaaa.", "..aaa..", "...a...")
BAG = ("..aaa..", ".a...a.", "bbbbbbb", "bcccccb", "bbbabbb", "bbbbbbb", ".bbbbb.")
STAR = ("...a...", "...a...", "aaaaaaa", ".aabaa.", ".aaaaa.", ".aa.aa.", "aa...aa")


@plan("trainer")
def trainer_clinic():
    """A round-shouldered clinic in teal copper and cream with a heart sign: healing machines and PCs inside."""
    b = Build("trainer_clinic", 21, 15, 17)
    W, R = "smooth_quartz", "waxed_oxidized_copper"
    b.box(0, 0, 0, 20, 0, 16, "smooth_stone")
    for x in range(2, 19):
        for z in range(4, 16): b.put(x, 0, z, "birch_planks" if (x // 2 + z // 2) % 2 else "stripped_birch_log[axis=x]")
    b.ring(1, 4, 19, 15, 1, 5, W); b.ring(1, 4, 19, 15, 1, 1, "dark_prismarine")
    b.posts([(1, 4), (19, 4), (1, 15), (19, 15), (6, 4), (14, 4), (1, 9), (19, 9)], 1, 5, "stripped_birch_log[axis=y]")
    b.box(2, 2, 4, 5, 4, 4, "glass_pane"); b.box(15, 2, 4, 18, 4, 4, "glass_pane")
    for z in (6, 7, 11, 12):
        for x in (1, 19): b.box(x, 2, z, x, 4, z, "glass_pane")
    # arched porch
    b.posts([(7, 1), (13, 1), (7, 4), (13, 4)], 1, 5, "quartz_pillar[axis=y]"); b.box(8, 1, 4, 12, 4, 4, "glass_pane"); b.door(10, 4, "birch"); b.box(9, 1, 4, 9, 2, 4, "birch_planks"); b.box(11, 1, 4, 11, 2, 4, "birch_planks")
    b.box(7, 5, 1, 13, 5, 4, W); b.stair(8, 4, 1, "quartz", "west", "top"); b.stair(12, 4, 1, "quartz", "east", "top")
    b.box(7, 6, 1, 13, 6, 3, "dark_prismarine_slab[type=bottom]")
    b.box(1, 6, 4, 19, 6, 15, W)
    # barrel vault of copper along x with glazed ends
    prof = {3: 6, 4: 8, 5: 9, 6: 10, 7: 11, 8: 11, 9: 12, 10: 12, 11: 11, 12: 11, 13: 10, 14: 9, 15: 8, 16: 6}
    for z, top in prof.items():
        nb = min(prof.get(z - 1, 5), prof.get(z + 1, 5))
        for x in range(0, 21):
            for y in range(max(6, min(top, nb + 1)), top + 1): b.put(x, y, z, "waxed_oxidized_cut_copper" if x % 5 == 0 else R)
            if x in (1, 19):
                for y in range(7, top): b.soft(x, y, z, "cyan_stained_glass" if 5 < z < 14 and y > 7 else W)
    # heart sign on a cream shield
    b.box(6, 7, 3, 14, 13, 3, W); b.put(6, 13, 3, None); b.put(14, 13, 3, None); b.box(8, 14, 3, 12, 14, 3, "waxed_oxidized_cut_copper"); b.box(7, 13, 3, 13, 13, 3, "waxed_oxidized_cut_copper")
    crest(b, 10, 12, 2, HEART, {"a": "orange_concrete", "b": "white_concrete"})
    # inside
    for x in range(6, 15): b.put(x, 1, 11, "stripped_birch_log[axis=x]"); b.put(x, 2, 11, "smooth_quartz_slab[type=bottom]")
    for z in (12, 13, 14): b.put(14, 1, z, "stripped_birch_log[axis=z]")
    b.put(6, 1, 12, "stripped_birch_log[axis=z]"); b.put(6, 1, 13, "birch_fence_gate[facing=east,in_wall=false,open=false,powered=false]"); b.put(6, 1, 14, "stripped_birch_log[axis=z]")
    for x in (8, 12): b.put(x, 2, 11, "cobblemon:healing_machine[facing=north,charge=6,natural=false]")
    for x in (16, 17):
        b.put(x, 1, 14, "cobblemon:pc[facing=north,part=bottom,on=false,natural=false,waterlogged=false]"); b.put(x, 2, 14, "cobblemon:pc[facing=north,part=top,on=false,natural=false,waterlogged=false]")
    b.box(7, 1, 6, 13, 1, 9, "cyan_carpet"); b.box(8, 1, 7, 12, 1, 8, "white_carpet")
    for z in (6, 7, 8, 11, 12): b.stair(2, 1, z, "birch", "west")
    for z in (6, 7, 8): b.stair(18, 1, z, "birch", "east")
    for x in (2, 18): b.put(x, 1, 9, "smooth_quartz"); b.put(x, 2, 9, "potted_azalea_bush")
    b.box(2, 1, 14, 4, 2, 14, "bookshelf"); b.box(8, 1, 14, 12, 1, 14, "smooth_quartz"); b.put(8, 2, 14, "brewing_stand[has_bottle_0=true,has_bottle_1=true,has_bottle_2=true]"); b.put(12, 2, 14, "potted_blue_orchid")
    for (x, z) in ((5, 7), (10, 7), (15, 7), (5, 12), (10, 13), (15, 12)): b.put(x, 6, z, "verdant_froglight[axis=y]")
    for x in range(0, 21):
        for z in (0, 1, 2, 3):
            if not 7 <= x <= 13: b.put(x, 0, z, "grass_block")
    for i, x in enumerate((1, 2, 3, 4, 5, 15, 16, 17, 18, 19)): b.put(x, 1, 3, ("azure_bluet", "blue_orchid", "oxeye_daisy")[i % 3])
    for x in (0, 20): b.put(x, 1, 1, "stone_brick_wall"); b.lantern(x, 2, 1, False)
    return b


@plan("trainer")
def supply_store():
    """A general store for travellers: green roof, yellow gable with a rucksack sign, shelves of barrels."""
    b = Build("supply_store", 17, 13, 14)
    W = "yellow_terracotta"
    b.box(0, 0, 0, 16, 0, 13, "stone_bricks"); b.box(1, 0, 3, 15, 0, 12, "oak_planks")
    b.ring(1, 3, 15, 12, 1, 1, "bricks"); b.ring(1, 3, 15, 12, 2, 4, W)
    b.posts([(1, 3), (15, 3), (1, 12), (15, 12), (6, 3), (10, 3)], 1, 4, "stripped_oak_log[axis=y]")
    b.box(2, 2, 3, 5, 3, 3, "glass_pane"); b.box(11, 2, 3, 14, 3, 3, "glass_pane"); b.box(7, 3, 3, 9, 3, 3, "glass_pane"); b.door(8, 3, "oak"); b.box(7, 1, 3, 7, 2, 3, "oak_planks"); b.box(9, 1, 3, 9, 2, 3, "oak_planks")
    for z in (5, 6, 9, 10): b.box(1, 2, z, 1, 3, z, "glass_pane"); b.box(15, 2, z, 15, 3, z, "glass_pane")
    b.box(1, 5, 3, 15, 5, 12, "oak_planks")
    for x in range(1, 16): b.put(x, 4, 2, ("green" if x % 2 else "yellow") + "_wool")
    b.gable(0, 2, 16, 13, 5, "dark_prismarine", ridge="x", fill=(W, (1, 15)), full="dark_prismarine")
    # front gable with the rucksack sign
    b.box(4, 5, 2, 12, 11, 2, W); b.box(4, 11, 2, 5, 11, 2, None); b.box(11, 11, 2, 12, 11, 2, None); b.box(5, 12, 2, 11, 12, 2, "dark_prismarine_slab[type=bottom]") if False else b.box(6, 12, 2, 10, 12, 2, "dark_prismarine_slab[type=bottom]")
    b.box(4, 5, 3, 12, 7, 3, W); b.box(6, 8, 3, 10, 11, 5, W)
    crest(b, 8, 11, 1, BAG, {"a": "brown_wool", "b": "orange_wool", "c": "white_wool"})
    for z in (6, 8, 10):
        for x in (3, 4, 5, 6): b.put(x, 1, z, "barrel[facing=up,open=false]"); b.put(x, 2, z, ("orange_wool", "lime_wool", "yellow_wool", "brown_wool")[(x + z // 2) % 4])
    b.box(10, 1, 8, 14, 1, 8, "stripped_oak_log[axis=x]"); b.put(10, 1, 9, "oak_fence_gate[facing=east,in_wall=false,open=false,powered=false]"); b.box(11, 2, 8, 14, 2, 8, "oak_slab[type=bottom]")
    b.box(11, 1, 11, 14, 2, 11, "bookshelf"); b.put(12, 3, 11, "potted_dandelion"); b.box(7, 1, 4, 9, 1, 5, "green_carpet"); b.put(14, 1, 4, "barrel[facing=up,open=false]"); b.put(14, 2, 4, "potted_oxeye_daisy")
    b.put(2, 1, 11, "chest[facing=north,type=single,waterlogged=false]"); b.put(3, 1, 11, "chest[facing=north,type=single,waterlogged=false]")
    for (x, z) in ((4, 7), (8, 7), (12, 6), (12, 10)): b.lantern(x, 4, z)
    for (x, s) in ((2, "barrel[facing=up,open=false]"), (3, "hay_block[axis=y]"), (12, "pumpkin"), (13, "barrel[facing=up,open=false]")): b.put(x, 1, 1, s)
    return b


@plan("trainer")
def mini_stadium():
    b = Build("mini_stadium", 33, 15, 25)
    cx, cz = 16, 12
    A, B_ = "orange_concrete", "cyan_concrete"
    b.box(0, 0, 0, 32, 0, 24, "grass_block")
    def ell(x, z, a, c): return ((x - cx) / a) ** 2 + ((z - cz) / c) ** 2
    for x in range(33):
        for z in range(25):
            if ell(x, z, 16.4, 12.4) > 1: continue
            b.put(x, 0, z, "smooth_stone")
            r = [ell(x, z, 11.6 + 1.2 * i, 7.6 + 1.2 * i) for i in range(4)]
            if r[0] <= 1 or (abs(x - cx) <= 1 and z < cz): continue
            h = next((i for i in (1, 2, 3) if r[i] <= 1), 5)
            for y in range(1, h + 1): b.put(x, y, z, "smooth_quartz" if h == 5 else "stone_bricks")
            side = A if x < cx else B_ if x > cx else "white_concrete"
            if h < 5:
                dx, dz = x - cx, z - cz
                f = ("east" if dx > 0 else "west") if abs(dx) / 16 > abs(dz) / 12 else ("south" if dz > 0 else "north")
                b.stair(x, h, z, ("acacia", "birch", "acacia")[h - 1] if x < cx else ("warped", "birch", "warped")[h - 1], f)
            else:
                b.put(x, 6, z, side); b.put(x, 3, z, side)
    for x in (cx - 2, cx + 2): b.box(x, 1, 0, x, 7, 1, "quartz_pillar[axis=y]")
    b.box(cx - 2, 8, 0, cx + 2, 8, 1, "chiseled_quartz_block"); b.box(cx - 1, 5, 1, cx + 1, 7, 1, "smooth_quartz"); b.box(cx - 3, 9, 1, cx + 3, 13, 1, "deepslate_tiles")
    crest(b, cx, 14, 0, STAR, {"a": "gold_block", "b": "ochre_froglight[axis=y]"}); b.box(cx - 1, 0, 0, cx + 1, 0, 4, "gold_block" if False else "polished_andesite")
    for x in range(33):
        for z in range(25):
            if ell(x, z, 11.6, 7.6) <= 1: b.put(x, 0, z, "smooth_sandstone")
    for x in range(8, 25):
        for z in range(7, 18):
            line = x in (8, 24) or z in (7, 17) or x == cx or (abs(x - cx) + abs(z - cz)) == 4
            b.put(x, 0, z, "white_concrete" if line else "lime_terracotta" if (x // 2) % 2 else "green_terracotta")
    for x in range(cx - 1, cx + 2):
        for z in range(cz - 1, cz + 2): b.put(x, 0, z, "gold_block" if (x, z) == (cx, cz) else "white_concrete")
    b.box(9, 0, 11, 10, 0, 13, A); b.box(22, 0, 11, 23, 0, 13, B_)
    for (x, z) in ((5, 2), (27, 2), (5, 22), (27, 22)):
        b.box(x, 1, z, x, 11, z, "light_gray_concrete"); b.box(x - 1, 12, z, x + 1, 12, z, "gray_concrete"); b.put(x - 1, 11, z, "ochre_froglight[axis=y]"); b.put(x + 1, 11, z, "ochre_froglight[axis=y]"); b.put(x, 13, z, "light_gray_concrete")
    b.box(cx - 5, 5, 23, cx + 5, 5, 23, "smooth_quartz"); b.box(cx - 5, 6, 23, cx + 5, 11, 23, "gray_concrete"); b.box(cx - 4, 7, 22, cx + 4, 10, 22, "black_concrete"); b.box(cx - 4, 10, 22, cx - 1, 10, 22, A); b.box(cx + 1, 10, 22, cx + 4, 10, 22, B_)
    for x in (cx - 3, cx - 2, cx + 2, cx + 3): b.put(x, 8, 22, "shroomlight" if x < cx else "sea_lantern")
    for x in (3, 4, 8, 24, 28, 29): b.put(x, 1, 0, "flowering_azalea")
    b.mark("door", cx, 1, 0)
    return b


@plan("trainer")
def battle_court():
    b = Build("battle_court", 19, 6, 13)
    b.box(0, 0, 0, 18, 0, 12, "stone_bricks")
    for x in range(1, 18):
        for z in range(1, 12):
            line = x in (1, 17, 9) or z in (1, 11) or 2.0 < math.hypot(x - 9, z - 6) < 2.9
            b.put(x, 0, z, "white_concrete" if line else "red_terracotta" if x < 9 else "cyan_terracotta")
    b.put(9, 0, 6, "white_concrete")
    for (x, z) in ((0, 0), (18, 0), (0, 12), (18, 12)):
        b.box(x, 1, z, x, 4, z, "polished_blackstone_brick_wall"); b.put(x, 5, z, "ochre_froglight[axis=y]")
    for z in (3, 4, 5, 7, 8, 9): b.stair(0, 1, z, "spruce", "west"); b.stair(18, 1, z, "spruce", "east")
    for x in list(range(2, 7)) + list(range(12, 17)): b.stair(x, 1, 12, "spruce", "south")
    b.box(8, 1, 12, 10, 1, 12, "spruce_planks"); b.lantern(9, 2, 12, False)
    return b


@plan("trainer")
def day_care():
    b = Build("day_care", 21, 11, 17)
    b.box(0, 0, 0, 20, 0, 16, "grass_block")
    b.box(1, 0, 2, 9, 0, 10, "birch_planks"); b.ring(1, 2, 9, 10, 1, 1, "stone_bricks"); b.ring(1, 2, 9, 10, 2, 4, "yellow_terracotta")
    b.posts([(1, 2), (9, 2), (1, 10), (9, 10)], 1, 4, "stripped_birch_log[axis=y]")
    b.door(5, 2, "birch"); b.box(2, 2, 2, 3, 3, 2, "glass_pane"); b.box(7, 2, 2, 8, 3, 2, "glass_pane")
    for z in (4, 5, 8): b.box(1, 2, z, 1, 3, z, "glass_pane")
    b.door(9, 6, "birch", "east", mark=False)
    b.box(1, 5, 2, 9, 5, 10, "birch_planks")
    b.gable(0, 1, 10, 11, 5, "warped", ridge="z", fill=("yellow_terracotta", (2, 10)))
    b.box(4, 6, 2, 6, 7, 2, "glass_pane"); b.box(5, 8, 2, 5, 8, 2, "yellow_terracotta")
    b.box(3, 1, 6, 6, 1, 6, "birch_planks"); b.box(3, 2, 6, 6, 2, 6, "birch_slab[type=bottom]"); b.put(4, 2, 6, "potted_dandelion")
    b.put(2, 1, 9, "hay_block[axis=y]"); b.put(3, 1, 9, "hay_block[axis=x]"); b.put(2, 2, 9, "hay_block[axis=y]"); b.box(5, 1, 8, 7, 1, 9, "yellow_carpet"); b.put(8, 1, 9, "bookshelf"); b.put(8, 1, 3, "chest[facing=west,type=single,waterlogged=false]"); b.put(2, 1, 3, "crafting_table")
    b.lantern(5, 4, 4); b.lantern(5, 4, 8)
    # paddock with a pond, hay and a pasture block
    for x in range(10, 21):
        for z in (1, 15): b.put(x, 1, z, "birch_fence")
    for z in range(1, 16): b.put(20, 1, z, "birch_fence"); 
    for z in list(range(1, 2)) + list(range(11, 16)): b.put(10, 1, z, "birch_fence")
    for z in (1,): b.put(15, 1, z, "birch_fence_gate[facing=north,in_wall=false,open=false,powered=false]")
    for x in range(14, 19):
        for z in range(9, 14):
            if math.hypot((x - 16), (z - 11)) < 2.4: b.put(x, 0, z, "water[level=0]")
    b.put(12, 1, 13, "hay_block[axis=x]"); b.put(13, 1, 13, "hay_block[axis=z]"); b.put(12, 2, 13, "hay_block[axis=x]")
    b.put(12, 1, 4, "cobblemon:pasture[facing=north,part=bottom,on=false,waterlogged=false]"); b.put(12, 2, 4, "cobblemon:pasture[facing=north,part=top,on=false,waterlogged=false]")
    tree(b, 17, 5, "oak", 4)
    for (x, z, f) in ((2, 0, "dandelion"), (3, 1, "poppy"), (7, 1, "dandelion"), (8, 0, "oxeye_daisy"), (13, 7, "short_grass"), (19, 8, "poppy"), (12, 10, "dandelion"), (15, 3, "short_grass")): b.put(x, 1, z, f)
    b.put(5, 0, 1, "dirt_path"); b.put(5, 0, 0, "dirt_path")
    return b


@plan("trainer")
def star_fountain():
    b = Build("star_fountain", 13, 12, 13)
    b.box(0, 0, 0, 12, 0, 12, "stone_bricks"); c = 6
    for x in range(13):
        for z in range(13):
            d = math.hypot(x - c, z - c)
            if d > 6.4: b.put(x, 0, z, "grass_block")
            elif d > 5.4: b.put(x, 0, z, "polished_andesite")
            elif d > 4.4: b.put(x, 0, z, "smooth_quartz"); b.put(x, 1, z, "smooth_quartz")
            else: b.put(x, 0, z, "dark_prismarine"); b.put(x, 1, z, "water[level=0]")
    b.box(5, 1, 5, 7, 2, 7, "smooth_quartz"); b.box(6, 3, 6, 6, 4, 6, "quartz_pillar[axis=y]")
    crest(b, 6, 11, 6, STAR, {"a": "gold_block", "b": "ochre_froglight[axis=y]"}); b.put(6, 5, 6, "gold_block"); b.put(6, 6, 6, "gold_block")
    for (x, z) in ((3, 6), (9, 6), (6, 3), (6, 9)): b.put(x, 0, z, "sea_lantern")
    for (x, z) in ((0, 0), (12, 0), (0, 12), (12, 12)): b.put(x, 1, z, "flowering_azalea")
    return b


# =============================================================================================== wool statues (original creatures and objects)

class Sculpt:
    """Wool statue: ellipsoids painted by a colour rule, on a small stone plinth; the face looks at z = 0."""

    def __init__(self, id_, w, h, d):
        self.b = Build(id_, w, h, d)
        self.b.box(0, 0, 0, w - 1, 0, d - 1, "smooth_stone")
        for x in range(w):
            for z in range(d):
                if x in (0, w - 1) or z in (0, d - 1): self.b.put(x, 0, z, "stone_bricks")
        self.cx = (w - 1) / 2

    def e(self, cx, cy, cz, rx, ry, rz, c, only=None):
        b = self.b
        for x in range(b.w):
            for y in range(1, b.h):
                for z in range(b.d):
                    if ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 + ((z - cz) / rz) ** 2 <= 1.0 and (only is None or only(x, y, z)):
                        b.put(x, y, z, (c(x, y, z) if callable(c) else c) + "_wool")

    def pair(self, dx, cy, cz, rx, ry, rz, c, only=None):
        self.e(self.cx - dx, cy, cz, rx, ry, rz, c, only); self.e(self.cx + dx, cy, cz, rx, ry, rz, c, only)

    def dots(self, pts, c):
        """Paint the first block met from the front at (x, y)."""
        for (x, y) in pts:
            zs = [z for z in range(self.b.d) if (x, y, z) in self.b.cells]
            if zs and y > 0: self.b.put(x, y, zs[0], c + "_wool")

    def sym(self, pts, c):
        self.dots([p for (x, y) in pts for p in ((int(self.cx - x), y), (int(math.ceil(self.cx + x)), y))], c)

    def back(self, pts, c):
        for (x, y) in pts:
            zs = [z for z in range(self.b.d) if (x, y, z) in self.b.cells]
            if zs and y > 0: self.b.put(x, y, zs[-1], c + "_wool")

    def limb(self, pts, r, c):
        for (x0, y0, z0), (x1, y1, z1) in zip(pts, pts[1:]):
            n = int(max(abs(x1 - x0), abs(y1 - y0), abs(z1 - z0)) * 2) + 1
            for i in range(n + 1):
                t = i / n
                self.e(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, z0 + (z1 - z0) * t, r, r, r, c)

    def done(self):
        for p in self.b.floating(): self.b.put(*p, None)
        return self.b


@plan("statue")
def statue_owl():
    s = Sculpt("statue_owl", 15, 20, 13)
    s.pair(2.5, 1.2, 4.5, 1.6, .9, 2.2, "orange")
    s.e(7, 8, 7, 5.4, 7.4, 4.6, lambda x, y, z: "white" if z < 5 and abs(x - 7) < 3.6 and (x + y) % 3 else "light_gray" if z < 5 and abs(x - 7) < 3.6 else "brown")
    s.e(7, 14, 6.6, 5, 4.4, 4.4, "brown"); s.pair(3.6, 18, 7, 1.1, 1.8, 1, "brown")
    s.pair(2.4, 14, 3, 2.3, 2.3, 1.2, "white"); s.sym([(3, 14), (2, 14), (3, 13), (2, 13)], "black"); s.sym([(3, 14)], "yellow")
    s.e(7, 12.4, 2, .9, 1.3, 1.2, "orange"); s.pair(5.4, 7.5, 7.4, 1.3, 5, 3.2, "black")
    return s.done()


@plan("statue")
def statue_cat():
    s = Sculpt("statue_cat", 15, 19, 15)
    G = "gray"
    s.e(7, 5, 8, 4.4, 5, 4.6, G); s.pair(2.4, 2.4, 4, 1.4, 2.4, 1.6, "white"); s.e(7, 6, 5, 2.4, 3.4, 1.8, "white")
    s.e(7, 12, 6.6, 5, 4, 4.2, G); s.e(7, 10.8, 3.4, 2.4, 1.6, 1.4, "white")
    for y, r in ((15, 1.6), (16, 1.1), (17, .6)): s.pair(3.4, y, 6.6, r, .6, .8, G)
    s.sym([(3, 13), (3, 12)], "lime"); s.sym([(2, 13)], "black"); s.dots([(7, 11)], "pink")
    s.limb([(10, 2, 11), (12.4, 3, 12), (12.6, 7, 12.4), (11, 9.4, 12.4)], 1.1, G); s.e(11, 9.8, 12.4, 1.3, 1.3, 1.3, "white")
    s.e(7, 8.6, 5.4, 3.6, .7, 3.4, "red"); s.dots([(7, 8)], "yellow")
    return s.done()


@plan("statue")
def statue_whale():
    s = Sculpt("statue_whale", 17, 17, 25)
    B = "blue"
    s.e(8, 6, 9, 7.2, 5.6, 8.4, lambda x, y, z: "white" if y < 4 else B)
    s.limb([(8, 6, 16), (8, 7, 19), (8, 10, 21.5)], 2.2, B); s.pair(3, 11.4, 21.6, 3, 1, 1.8, B)
    s.pair(7, 3.6, 9, 1.8, 1, 3, B); s.sym([(5, 6)], "black"); s.sym([(4, 6)], "white"); s.dots([(x, 4) for x in range(4, 13)], "light_gray")
    s.b.box(8, 12, 9, 8, 14, 9, "light_blue_wool"); s.b.box(6, 15, 9, 10, 15, 9, "light_blue_wool"); s.b.put(5, 14, 9, "light_blue_wool"); s.b.put(11, 14, 9, "light_blue_wool"); s.b.box(8, 15, 7, 8, 15, 11, "light_blue_wool")
    return s.done()


@plan("statue")
def statue_dragon():
    """A small sleeping-hill dragon: green, folded wings, a ridge of yellow spines."""
    s = Sculpt("statue_dragon", 21, 20, 23)
    G = "green"
    for (x, z) in ((6, 7), (14, 7), (6, 14), (14, 14)): s.e(x, 2, z, 1.9, 2.4, 2.3, G)
    s.e(10, 5.6, 11, 5, 4.2, 6.4, lambda x, y, z: "lime" if y < 4 else G)
    s.limb([(10, 7, 6), (10, 10.4, 4.6), (10, 13.4, 5)], 2.3, G); s.e(10, 15, 4.6, 3, 2.4, 3, G); s.e(10, 14.2, 2.2, 2, 1.5, 2, G)
    s.limb([(8.4, 16.6, 6), (7.4, 18.4, 7.6)], .8, "white"); s.limb([(11.6, 16.6, 6), (12.6, 18.4, 7.6)], .8, "white")
    s.limb([(10, 5, 16), (12, 3, 19), (16, 2, 20), (18.4, 3.4, 18.4)], 1.5, G); s.e(18.6, 5, 17.6, 1.2, 1.6, 1.2, "yellow")
    for i in range(9):  # raised wings: a bony front edge and a red skin with a stepped hem
        for sx in (-1, 1):
            x = 10 + sx * (3 + i * 3 // 4)
            for zz in range(9, 17 - i // 2 - (i % 3)):
                s.b.put(x, 8 + i, zz, "green_wool" if zz == 9 else "red_wool")
                if i < 8 and (i + 1) * 3 // 4 != i * 3 // 4: s.b.put(x, 9 + i, zz, "green_wool" if zz == 9 else "red_wool")
    s.back([], G)
    for z in range(6, 17, 2):
        ys = [y for y in range(20) if (10, y, z) in s.b.cells]
        if ys and max(ys) < 19: s.b.put(10, max(ys) + 1, z, "yellow_wool")
    s.sym([(2, 15)], "yellow"); s.dots([(9, 14), (11, 14)], "black"); s.dots([(8, 13), (9, 13), (10, 13), (11, 13), (12, 13)], "white")
    return s.done()


@plan("statue")
def statue_robot():
    b = Build("statue_robot", 13, 19, 9); b.box(0, 0, 0, 12, 0, 8, "smooth_stone")
    for x in (3, 8): b.box(x, 1, 3, x + 1, 4, 5, "gray_wool"); b.box(x, 1, 2, x + 1, 1, 5, "black_wool")
    b.box(2, 5, 2, 10, 11, 6, "light_gray_wool"); b.box(4, 7, 2, 8, 9, 2, "black_wool"); b.put(5, 8, 2, "lime_wool"); b.put(6, 8, 2, "yellow_wool"); b.put(7, 8, 2, "red_wool"); b.box(2, 5, 2, 10, 5, 6, "orange_wool")
    for x in (0, 11): b.box(x, 6, 3, x + 1, 10, 5, "gray_wool"); b.box(x, 5, 3, x + 1, 5, 5, "orange_wool")
    b.box(5, 12, 3, 7, 12, 5, "gray_wool"); b.box(3, 13, 2, 9, 16, 6, "light_gray_wool"); b.box(4, 15, 2, 5, 15, 2, "cyan_wool"); b.box(7, 15, 2, 8, 15, 2, "cyan_wool"); b.box(5, 13, 2, 7, 13, 2, "black_wool"); b.put(6, 17, 4, "gray_wool"); b.put(6, 18, 4, "red_wool")
    return b


@plan("statue")
def statue_toadstool():
    """A mushroom house with a round door and a small snail."""
    s = Sculpt("statue_toadstool", 17, 15, 17)
    s.e(8, 4, 8, 4, 6, 4, "white"); s.e(8, 8.4, 8, 7.6, 5.6, 7.6, lambda x, y, z: "white" if ((x * 5 + z * 3) % 11 < 2 and y > 9) else "red", lambda x, y, z: y >= 8)
    s.e(8, 8, 8, 6.4, .6, 6.4, "pink")
    s.dots([(7, 1), (8, 1), (9, 1), (7, 2), (8, 2), (9, 2), (8, 3)], "brown"); s.dots([(9, 2)], "yellow"); s.dots([(6, 5), (10, 5)], "light_blue")
    s.e(14, 2, 2.4, 1.2, 1.4, 1.4, "orange"); s.b.put(14, 1, 1, "yellow_wool"); s.b.put(13, 1, 1, "yellow_wool"); s.b.put(13, 2, 1, "yellow_wool")
    return s.done()


@plan("statue")
def statue_trophy():
    b = Build("statue_trophy", 13, 17, 9); b.box(0, 0, 0, 12, 0, 8, "smooth_stone"); b.box(3, 1, 1, 9, 2, 7, "black_wool"); b.box(4, 3, 2, 8, 3, 6, "yellow_wool")
    for y, r in ((4, 1.2), (5, 1.0), (6, 1.2), (7, 2.2), (8, 3.1), (9, 3.6), (10, 3.9), (11, 4.1), (12, 4.2), (13, 4.3), (14, 4.4)):
        for x in range(13):
            for z in range(9):
                d = math.hypot(x - 6, z - 4)
                if d <= r and (y < 12 or d > r - 1.1): b.put(x, y, z, "yellow_wool" if y != 13 else "orange_wool")
    for x in (0, 12):
        b.box(x, 8, 4, x, 13, 4, "yellow_wool"); b.put(1 if x == 0 else 11, 8, 4, "yellow_wool"); b.put(1 if x == 0 else 11, 13, 4, "yellow_wool")
    z0 = min(z for z in range(9) if (6, 10, z) in b.cells)
    for (x, y) in ((6, 9), (6, 10), (6, 11), (5, 10), (7, 10)): b.put(x, y, min(z for z in range(9) if (x, y, z) in b.cells), "white_wool")
    return b


@plan("statue")
def statue_booster():
    """A giant sealed card pack with a mountain landscape."""
    b = Build("statue_booster", 13, 19, 5); b.box(0, 0, 0, 12, 0, 4, "smooth_stone")
    for x in range(1, 12):
        for y in range(1, 18):
            t = 1 if x in (1, 11) or y in (1, 17) else 2
            for z in range(3 - t, 2 + t):
                c = "light_gray" if y in (1, 2, 16, 17) else "light_blue" if y > 9 else "cyan"
                if 3 <= y <= 15:
                    if y - 3 < 7 - abs(x - 4) * 1.6 or y - 3 < 5 - abs(x - 9) * 1.4: c = "purple"
                    if (y - 3 >= 5 and c == "purple"): c = "white"
                    if math.hypot(x - 8, y - 13) < 1.8: c = "yellow"
                b.put(x, y, z, c + "_wool")
    for x in range(1, 12, 2): b.put(x, 18, 2, "light_gray_wool")
    return b


# =============================================================================================== Create

def sensor(b, x, y, z, facing="north", mode="everyone", rng=3):
    b.put(x, y, z, f"tcgshop:motion_sensor[facing={facing},mode={mode},powered=false,range={ {3: 1, 5: 2, 8: 3}[rng] }]")


def slide(b, x, z, block, hinge, out="north", y=1):
    f = k.OPP[out]
    for i, half in enumerate(("lower", "upper")):
        b.put(x, y + i, z, S("create:" + block, facing=f, half=half, hinge=hinge, open="false", powered="false", visible="true"))


@plan("create")
def auto_glass_doors():
    """Shop entrance: a pair of Create sliding glass doors opened by motion sensors on both sides."""
    b = Build("auto_glass_doors", 7, 5, 3)
    b.box(0, 0, 0, 6, 0, 2, "smooth_stone"); b.box(2, 0, 0, 4, 0, 2, "light_gray_concrete")
    b.box(0, 1, 1, 6, 4, 1, "white_concrete"); b.box(1, 1, 1, 1, 3, 1, "create:framed_glass") ; b.box(5, 1, 1, 5, 3, 1, "create:framed_glass")
    b.box(2, 1, 1, 4, 3, 1, "create:framed_glass")
    slide(b, 2 + 1, 1, "framed_glass_door", "right"); slide(b, 2, 1, "framed_glass_door", "left")
    b.box(4, 1, 1, 4, 3, 1, "create:framed_glass")
    b.box(2, 3, 1, 3, 3, 1, "create:brass_casing"); b.box(0, 4, 1, 6, 4, 1, "create:brass_casing")
    sensor(b, 2, 3, 0, "north"); sensor(b, 3, 3, 0, "north"); sensor(b, 2, 3, 2, "south"); sensor(b, 3, 3, 2, "south")
    b.mark("door", 2, 1, 1)
    return b


@plan("create")
def auto_brass_gate():
    """A heavy entrance of brass sliding doors, four wide, with lamps."""
    b = Build("auto_brass_gate", 10, 7, 4)
    b.box(0, 0, 0, 9, 0, 3, "polished_andesite"); b.box(3, 0, 0, 6, 0, 3, "create:industrial_iron_block")
    for x in (1, 2, 7, 8): b.box(x, 1, 1, x, 5, 2, "deepslate_bricks")
    b.box(0, 1, 1, 0, 3, 2, "deepslate_brick_wall"); b.box(9, 1, 1, 9, 3, 2, "deepslate_brick_wall")
    b.box(1, 4, 1, 8, 5, 2, "deepslate_bricks"); b.box(3, 3, 1, 6, 3, 1, "create:brass_casing"); b.box(3, 3, 2, 6, 3, 2, "create:brass_casing")
    b.box(2, 1, 0, 2, 4, 0, "create:brass_block") if False else None
    b.box(1, 6, 1, 8, 6, 2, "deepslate_brick_slab[type=bottom]")
    slide(b, 3, 1, "brass_door", "left"); slide(b, 4, 1, "brass_door", "right"); slide(b, 5, 1, "brass_door", "left"); slide(b, 6, 1, "brass_door", "right")
    for x in (3, 4, 5, 6): sensor(b, x, 3, 0, "north"); sensor(b, x, 3, 3, "south")
    for x in (2, 7): b.put(x, 5, 1, "create:rose_quartz_lamp[activate=false,powered=false,powering=true]") if False else b.put(x, 4, 1, "ochre_froglight[axis=y]")
    b.mark("door", 4, 1, 1)
    return b


@plan("create")
def lifting_gate():
    """A castle gate: a rope pulley lifts a wall of sails when somebody comes near. A water wheel in the right tower drives it."""
    b = Build("lifting_gate", 17, 12, 7)
    M = "stone_bricks"
    b.box(0, 0, 0, 16, 0, 6, "cobblestone"); b.box(5, 0, 0, 9, 0, 6, "polished_andesite")
    # left tower (solid look, hollow), right tower holds the wheel
    b.ring(0, 1, 4, 5, 1, 9, M); b.ring(10, 1, 16, 5, 1, 9, M)
    for (x0, x1) in ((0, 4), (10, 16)):
        b.box(x0, 10, 1, x1, 10, 5, M)
        for x in range(x0, x1 + 1):
            for z in (1, 5):
                if (x - x0) % 2 == 0: b.put(x, 11, z, M)
        for x in (x0, x1): b.put(x, 11, 3, M)
    # the walk over the gate, with the pulley in the middle
    b.box(5, 8, 2, 9, 8, 4, M); b.box(5, 9, 2, 9, 9, 2, "stone_brick_wall"); b.box(5, 9, 4, 9, 9, 4, "stone_brick_wall")
    b.box(5, 8, 3, 9, 8, 3, None)
    # wheel (x 13) -> two cog pairs, 4x faster -> gearshift (x 9) -> pulley (x 7)
    SH, C, L = "create:shaft[axis=x,waterlogged=false]", "create:cogwheel[axis=x,waterlogged=false]", "create:large_cogwheel[axis=x,waterlogged=false]"
    b.box(5, 9, 3, 9, 9, 3, "spruce_slab[type=bottom]"); b.box(5, 8, 3, 6, 8, 3, M)
    b.put(7, 8, 3, "create:rope_pulley[axis=x]"); b.put(8, 8, 3, SH); b.put(9, 8, 3, "create:gearshift[axis=x,powered=false]"); b.put(10, 8, 3, C)
    b.put(10, 9, 4, L); b.put(11, 9, 4, SH); b.put(12, 9, 4, C); b.put(12, 8, 3, L)
    b.put(13, 8, 3, "create:water_wheel[facing=east]")
    # falling water in front of the wheel, in its own one-block shaft: idle = the gate goes down
    b.put(13, 9, 2, "water[level=0]")
    for y in range(1, 9): b.put(13, y, 2, "water[level=8]")
    for y in range(1, 10):
        for x in (12, 14): b.put(x, y, 2, M)
        if y < 8: b.put(13, y, 3, M)
    b.put(13, 9, 3, None)
    # the gate: a wall of sails right under the pulley (raised); it comes down when the world starts turning
    for x in range(5, 10):
        for y in range(4, 8): b.put(x, y, 3, "create:sail_frame[facing=north]")
    b.put(7, 7, 3, "create:sail_frame[facing=north]")
    # sensors in front and behind: powered = the shaft turns the other way = up
    for z, f in ((1, "north"), (5, "south")): b.box(5, 8, 2 if z == 1 else 4, 9, 8, 2 if z == 1 else 4, M)
    sensor(b, 9, 8, 2, "north", rng=8); sensor(b, 9, 8, 4, "south", rng=8)
    for (x, z) in ((3, 0), (11, 0), (3, 6), (11, 6)): b.put(x, 4, z, "lantern[hanging=true,waterlogged=false]"); b.put(x, 5, z, "stone_brick_slab[type=bottom]")
    b.box(2, 5, 1, 2, 6, 1, "iron_bars"); b.box(13, 5, 1, 13, 6, 1, "iron_bars"); b.door(0, 3, "spruce", "west", mark=False)
    b.box(16, 5, 3, 16, 7, 3, "glass")
    b.mark("door", 7, 1, 0)
    return b


@plan("create")
def power_house():
    """A water wheel mill: free rotation on the shaft that comes out of the front wall."""
    b = Build("power_house", 13, 11, 11)
    b.box(0, 0, 0, 12, 0, 10, "grass_block"); b.box(1, 0, 2, 8, 0, 9, "spruce_planks")
    b.ring(1, 2, 8, 9, 1, 1, "cobblestone"); b.ring(1, 2, 8, 9, 2, 4, "stripped_spruce_log[axis=y]")
    b.posts([(1, 2), (8, 2), (1, 9), (8, 9)], 1, 4, "spruce_log[axis=y]"); b.door(3, 2, "spruce"); b.box(5, 2, 2, 6, 3, 2, "glass_pane"); b.box(1, 2, 5, 1, 3, 6, "glass_pane")
    b.box(1, 5, 2, 8, 5, 9, "spruce_planks"); b.gable(0, 1, 9, 10, 5, "create:andesite" if False else "dark_oak", ridge="z", fill=("spruce_planks", (2, 9)))
    # race: a stone tower with the falling water, the wheel on the wall's shaft
    b.box(9, 0, 3, 12, 0, 8, "cobblestone"); b.box(11, 1, 5, 11, 1, 7, "cobblestone")
    for y in range(1, 6):
        for (x, z) in ((10, 7), (12, 7), (11, 8)): b.put(x, y, z, "cobblestone")
    b.put(11, 5, 7, "water[level=0]")
    for y in range(1, 5): b.put(11, y, 7, "water[level=8]")
    b.box(11, 1, 5, 11, 1, 6, "cobblestone"); b.put(11, 1, 6, None); b.put(11, 1, 6, "cobblestone"); b.box(11, 2, 6, 11, 2, 6, None)
    b.put(11, 3, 6, "create:water_wheel[facing=east]"); b.put(11, 2, 6, "cobblestone"); b.put(11, 4, 6, None); b.put(11, 5, 6, "cobblestone")
    b.put(11, 6, 7, "cobblestone")
    b.put(12, 3, 6, "create:shaft[axis=x,waterlogged=false]"); b.box(12, 1, 6, 12, 2, 6, "cobblestone"); b.put(12, 0, 6, "cobblestone")
    b.box(9, 3, 6, 10, 3, 6, "create:shaft[axis=x,waterlogged=false]"); b.put(8, 3, 6, "create:andesite_encased_shaft[axis=x]"); b.put(7, 3, 6, "create:shaft[axis=x,waterlogged=false]")
    # inside: a gearbox splits to a stress meter, a millstone and a shaft out of the front wall
    b.put(6, 3, 6, "create:gearbox[axis=y]"); b.box(6, 3, 3, 6, 3, 5, "create:shaft[axis=z,waterlogged=false]"); b.put(6, 3, 2, "create:andesite_encased_shaft[axis=z]"); b.put(6, 3, 1, "create:shaft[axis=z,waterlogged=false]"); b.put(6, 2, 2, "stripped_spruce_log[axis=y]"); b.put(5, 3, 2, "stripped_spruce_log[axis=y]"); b.put(5, 2, 2, "glass_pane")
    b.put(5, 3, 6, "create:shaft[axis=x,waterlogged=false]"); b.put(4, 3, 6, "create:gearbox[axis=z]"); b.put(4, 2, 6, "create:cogwheel[axis=y,waterlogged=false]"); b.put(3, 2, 6, "create:millstone"); b.put(3, 1, 6, "barrel[facing=up,open=false]"); b.put(4, 1, 6, "create:andesite_casing")
    b.put(2, 1, 8, "chest[facing=north,type=single,waterlogged=false]"); b.put(3, 1, 8, "crafting_table"); b.put(7, 1, 8, "create:andesite_casing"); b.lantern(4, 4, 4)
    b.put(6, 1, 0, "spruce_fence"); b.put(6, 1, 1, "spruce_fence"); b.put(6, 2, 1, "spruce_fence"); b.put(6, 1, 0, None)
    b.put(3, 0, 1, "dirt_path"); b.put(3, 0, 0, "dirt_path")
    return b


@plan("create")
def windmill():
    """A tower mill. Its bearing starts by itself (PlanService wakes it when the build ends)."""
    b = Build("windmill", 17, 21, 13)
    b.box(3, 0, 3, 13, 0, 12, "grass_block")
    cx, cz = 8, 8
    for y in range(0, 14):
        r = 4.4 - y * .13
        for x in range(17):
            for z in range(13):
                d = math.hypot(x - cx, z - cz)
                if y == 0 and d <= r + .2: b.put(x, 0, z, "spruce_planks")
                elif y and r - 1.05 < d <= r + .05: b.put(x, y, z, "cobblestone" if y < 3 else "white_terracotta" if y not in (6, 11) else "stripped_spruce_log[axis=y]")
    for y in (6, 11):
        for x in range(17):
            for z in range(13):
                if math.hypot(x - cx, z - cz) <= 4.4 - y * .13 - 1.05: b.put(x, y, z, "spruce_planks")
    for i in range(5):
        r = 3.6 - i * .75
        for x in range(17):
            for z in range(13):
                if math.hypot(x - cx, z - cz) <= r: b.put(x, 14 + i, z, "dark_oak_planks" if i % 2 == 0 else "spruce_planks")
    zf = min(z for z in range(13) if (cx, 1, z) in b.cells); b.door(cx, zf, "spruce")
    for y in (4, 8): b.put(cx, y, min(z for z in range(13) if (cx, y, z) in b.cells), "glass"); b.put(cx - 4 if y < 5 else cx - 3, y, cz, "glass"); b.put(cx + 4 if y < 5 else cx + 3, y, cz, "glass")
    for y in range(1, 12): b.put(cx + 2, y, cz + 1, "ladder[facing=north,waterlogged=false]") if False else None
    # bearing at the top front, sails in the x-y plane in front of the tower
    by, bz = 12, 5  # one block out of the wall, so the sails clear the wider foot of the tower
    b.put(cx, by, bz, "create:windmill_bearing[facing=north]"); b.box(cx, by, bz + 1, cx, by, cz - 1, "create:shaft[axis=z,waterlogged=false]"); b.put(cx, by, cz, "create:gearbox[axis=x]")
    for y in range(2, by): b.put(cx, y, cz, "create:shaft[axis=y,waterlogged=false]")
    b.put(cx, 1, cz, "create:millstone") if False else b.put(cx, 1, cz, "create:gearbox[axis=x]")
    b.put(cx, 1, cz + 1, "create:shaft[axis=z,waterlogged=false]"); b.put(cx, 1, cz + 2, "create:andesite_casing")
    z = bz - 1
    for i in range(-8, 9):
        for (x, y) in ((cx + i, by), (cx, by + i)): b.put(x, y, z, "create:sail_frame[facing=north]")
    for i in range(2, 9):
        for w in (1, 2):
            for (x, y) in ((cx + i, by + w), (cx - i, by - w), (cx - w, by + i), (cx + w, by - i)): b.put(x, y, z, "create:white_sail[facing=north]")
    b.put(cx, by, z, "create:sail_frame[facing=north]")
    b.cells = {p: v for p, v in b.cells.items()}
    for x in range(17):
        for zz in range(13): b.soft(x, 0, zz, "grass_block")
    b.mark("windmill", cx, by, bz)
    return b


@plan("create")
def clock_tower():
    """A brass clock tower: four cuckoo clocks, a big flywheel turned by a hidden water wheel."""
    b = Build("clock_tower", 9, 21, 9)
    b.box(0, 0, 0, 8, 0, 8, "polished_andesite"); b.ring(1, 1, 7, 7, 1, 3, "polished_deepslate"); b.ring(1, 1, 7, 7, 4, 13, "bricks")
    b.posts([(1, 1), (7, 1), (1, 7), (7, 7)], 1, 13, "create:brass_casing")
    for y in (4, 9, 14): b.ring(1, 1, 7, 7, y, y, "create:brass_casing")
    b.box(1, 14, 1, 7, 14, 7, "create:brass_casing"); b.door(4, 1, "dark_oak")
    for y in (5, 6, 7): b.put(4, y, 1, "create:framed_glass"); b.put(4, y, 7, "create:framed_glass"); b.put(1, y, 4, "create:framed_glass"); b.put(7, y, 4, "create:framed_glass")
    # clock faces
    for (f, x, z) in (("north", 4, 1), ("south", 4, 7), ("west", 1, 4), ("east", 7, 4)):
        dx, dz = k.DIRV[f]
        for a in (-1, 0, 1):
            for y in (10, 11, 12): b.put(x + (a if dx == 0 else 0), y, z + (a if dz == 0 else 0), "white_concrete" if (a, y) != (0, 11) else "black_concrete")
        b.put(x + dx, 11, z + dz, S("create:cuckoo_clock", facing=f))
        for a in (-1, 1): b.put(x + dx + (a if dx == 0 else 0), 13, z + dz + (a if dz == 0 else 0), "lantern[hanging=true,waterlogged=false]"); b.put(x + dx + (a if dx == 0 else 0), 14, z + dz + (a if dz == 0 else 0), "create:brass_casing")
    # belfry and spire
    b.posts([(2, 2), (6, 2), (2, 6), (6, 6)], 15, 17, "create:brass_block"); b.put(4, 17, 4, "bell[attachment=ceiling,facing=north,powered=false]"); b.box(1, 18, 1, 7, 18, 7, "waxed_copper_block")
    b.box(2, 19, 2, 6, 19, 6, "waxed_copper_block"); b.box(3, 20, 3, 5, 20, 5, "waxed_oxidized_copper"); b.ring(2, 2, 6, 6, 15, 15, "iron_bars"); b.posts([(2, 2), (6, 2), (2, 6), (6, 6)], 15, 17, "create:brass_block")
    # wheel inside: water falls behind it, the flywheel turns under the glass
    b.box(3, 9, 6, 5, 9, 6, "bricks"); b.put(4, 8, 6, "water[level=0]") if False else None
    b.lantern(4, 3, 4); b.put(4, 4, 4, "create:brass_casing"); b.box(2, 4, 2, 6, 4, 6, "create:brass_casing"); b.put(2, 1, 6, "chest[facing=north,type=single,waterlogged=false]"); b.put(6, 1, 6, "bookshelf"); b.put(6, 2, 6, "bookshelf")
    return b


@plan("create")
def workshop():
    """A roofed bench of machines (press, mixer, saw, fan) joined to one line shaft, ready for any power source."""
    b = Build("workshop", 15, 9, 11)
    b.box(0, 0, 0, 14, 0, 10, "polished_andesite"); b.box(1, 0, 2, 13, 0, 9, "create:industrial_iron_block") if False else b.box(1, 0, 2, 13, 0, 9, "smooth_stone")
    b.ring(1, 2, 13, 9, 1, 5, "bricks"); b.posts([(1, 2), (5, 2), (9, 2), (13, 2), (1, 9), (13, 9), (5, 9), (9, 9)], 1, 5, "create:andesite_casing")
    b.box(6, 1, 2, 8, 4, 2, "create:framed_glass") if False else None
    for x0 in (2, 10): b.box(x0, 2, 2, x0 + 2, 4, 2, "create:industrial_iron_window")
    for x0 in (2, 6, 10): b.box(x0, 2, 9, x0 + 2, 4, 9, "create:industrial_iron_window")
    slide(b, 6, 2, "andesite_door", "left"); slide(b, 7, 2, "andesite_door", "right"); b.box(8, 1, 2, 8, 2, 2, "bricks"); b.box(6, 3, 2, 8, 3, 2, "create:andesite_casing"); sensor(b, 6, 3, 1, "north"); sensor(b, 7, 3, 1, "north"); sensor(b, 6, 3, 3, "south"); sensor(b, 7, 3, 3, "south")
    # saw-tooth roof
    b.box(1, 6, 2, 13, 6, 9, "create:andesite_casing")
    for x0 in (1, 5, 9):
        for z in range(2, 10):
            b.put(x0, 7, z, "glass"); b.put(x0, 8, z, "deepslate_tile_slab[type=bottom]"); b.stair(x0 + 1, 7, z, "deepslate_tile", "west"); b.put(x0 + 2, 7, z, "deepslate_tile_slab[type=bottom]")
    for x0 in (1, 5, 9):
        for z in (2, 9): b.put(x0, 7, z, "bricks")
    # line shaft at y 5, z 7 out of the right wall; belts are the player's business
    b.put(13, 4, 7, "create:andesite_encased_shaft[axis=x]"); b.put(14, 4, 7, "create:shaft[axis=x,waterlogged=false]")
    for x in range(2, 13): b.put(x, 4, 7, "create:shaft[axis=x,waterlogged=false]")
    b.put(3, 4, 7, "create:mechanical_press[facing=north]"); b.put(3, 2, 7, "create:depot[waterlogged=false]"); b.put(3, 1, 7, "create:andesite_casing")
    b.put(5, 4, 7, "create:mechanical_press[facing=north]"); b.put(5, 2, 7, "create:basin[facing=down]"); b.put(5, 1, 7, "create:andesite_casing")
    b.put(8, 4, 7, "create:speedometer[facing=north,axis_along_first=true]"); b.put(10, 4, 7, "create:stressometer[facing=north,axis_along_first=true]")
    b.put(7, 1, 8, "create:item_vault[axis=x,large=false]"); b.put(8, 1, 8, "create:item_vault[axis=x,large=false]") if False else None
    b.put(11, 1, 8, "crafting_table"); b.put(12, 1, 8, "chest[facing=north,type=single,waterlogged=false]"); b.put(2, 1, 3, "barrel[facing=up,open=false]"); b.put(12, 1, 3, "anvil[facing=north]")
    for x in (4, 7, 10): b.lantern(x, 5, 5)
    b.mark("door", 6, 1, 2)
    return b


LARGE_OK = {"mini_stadium"}


def main():
    args = sys.argv[1:]
    sheet = None
    if "--sheet" in args:
        i = args.index("--sheet"); sheet = args[i + 1]; del args[i:i + 2]
    OUT.mkdir(parents=True, exist_ok=True)
    ims, bad = [], 0
    for id_, (group, f) in PLANS.items():
        if args and id_ not in args and group not in args: continue
        b = f()
        assert b.id == id_
        b.anchor = (b.w // 2, 0, 0)
        fl = b.floating()
        holes = [(x, z) for x in range(b.w) for z in range(b.d) if (x, 0, z) not in b.cells]
        for i, (x, y, z) in enumerate(fl): b.cells.pop((x, y, z)) if id_.startswith("statue") else None
        d = b.export("plan", f"item.tcgshop.plan_{id_}", archetype=group)
        err = k.check_states(d) + ([f"{len(fl)} floating {sorted(fl)[:4]}"] if fl else []) + ([f"holes {holes[:4]}"] if holes else [])
        bad += len(err)
        (OUT / f"{id_}.json").write_text(json.dumps(d, separators=(",", ":")) + "\n", encoding="utf-8", newline="\n")
        print(f"{id_:20s} {group:8s} {d['size']} blocks {len(d['blocks']) // 4}", "  !! " + "; ".join(err) if err else "")
        if sheet: ims.append(k.render(b, None, 12 if max(b.w, b.d) < 20 else 9))
    if not args:
        (OUT / "index.json").write_text(json.dumps(list(PLANS), indent=1) + "\n", encoding="utf-8", newline="\n")
        (k.PROJECT / "tools" / "plans.json").write_text(json.dumps({i: g for i, (g, _) in PLANS.items()}, indent=1) + "\n", encoding="utf-8")
    if sheet: k.sheet(ims, sheet, 4)
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
