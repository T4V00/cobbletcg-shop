#!/usr/bin/env python3
"""
1.3 (C7 part 2) THEME PARK expansion assets, all original and generated here (standard library only, idempotent). It
reuses the design / texture / model helpers of tools/gen_park_14_assets.py (C7 part 1, loaded from this folder) and
writes the same formats: data/tcgshop/tcgshop_park/<kind>.json (read by lategame/park/ParkDesign; authored as if the
placing player looked SOUTH, +z = forward, grid y = 0 = the floor layer, the ticket booth at "core"), the booth block
models / blockstates / item models with a sign pictogram per kind, and the new moving parts drawn by ParkCoreRenderer.

Attractions (rides):
  * drop:      God-Pack Drop Tower. A starburst plaza, a glass-walled boarding ring, a 38-block tower clad in holo-foil
               bands with glowing ring markers, and a golden crown holding a giant "god pack" with a lightning rod;
               four seat benches ride up, hold, drop and bounce; holo shards orbit the crown.
  * haunted:   Grading-House Haunted Ride. A two-storey deepslate and dark-oak mansion with two crooked towers, a steep
               tiled roof, eerie stained windows and a giant graded-card slab (grade seal, card art) over the door; a
               graveyard yard with tombstones, dead trees, jack o'lanterns, cobwebs and a fenced gate arch; coffin carts
               roll a rail loop through the house and the yard; ghost cards circle the roof and a tower.
  * water:     Holo River Log Flume. A prismarine flume loop: a roofed station, a water channel, an 8-block conveyor
               lift, an elevated run on quartz supports, a 45-degree drop into a splash pool with lily pads; an infield
               garden with trees, flowers and a standing holo card; boats float the water, climb, plunge and splash.
  * arcade:    Holo Arcade Hall. A black neon hall with magenta / cyan stripes and a marquee whose froglight border chases
               colours; inside glazed-terracotta arcade cabinets with buttons, a dance floor, air hockey, a claw machine
               and a prize counter; a giant gold token spins on the roof.
Stands:
  * foodcourt: Grand Food Court. A mosaic plaza with four striped kiosks (pizza, ice cream, noodles, berries), tables with
               umbrellas and chairs, a pergola with hanging lanterns and planters; a giant pumpkin pie spins in the centre.
  * giftshop:  Gift Emporium. A two-storey shop wrapped like a gift box (gold ribbon, a bow on the roof), display windows
               with candles and amethyst, a balcony, shelves and pots inside; a giant booster box spins over the bow.
  * hotel:     Grand Holo Hotel. A forecourt with a red carpet, flower beds and flagpoles, a gold canopy, a podium lobby
               (reception, chandeliers), a 20-storey setback tower with a window grid that glows at night, a gold crown
               with a star emblem and a rooftop pool with loungers; a giant nether star spins on top.
Decorations / themed-zone landmarks:
  * fountain:  Holo Card Fountain (two basins, water jets, a spinning holo card).
  * statue:    Champion's Trophy Statue (stepped plinth, a 15-block golden trophy cup with handles, a holo card rising
               from the cup).
  * garden:    Topiary Garden (hedges, card-suit flower beds, topiaries, a pink-domed gazebo with benches).
  * zone_thrill: Thrill Peaks Spire (a cluster of amethyst / glass crystal shards on a rock mound, orbiting holo shards).
  * zone_spooky: Grader's Hollow Gate (two twisted dead trees forming an arch with soul lanterns, a sign board, ghosts).
  * zone_splash: Splash Lagoon Lighthouse (a striped lighthouse on a rock island in a pond, a sweeping light beam).
  * zone_market: Collector's Row Clock Tower (brick tower, four clock faces whose hands follow the time of day, a bell,
               a copper roof and a gold spire).
New moving-part models: drop seat, ghost card, coffin cart, flume boat, arcade token, lighthouse beam, clock hands,
prism shard.

Usage:  python -I -X utf8 tools/gen_park_14_plus.py      (run tools/gen_park_14_assets.py first)
"""
import importlib.util
import math
import random
from pathlib import Path

HERE = Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("park_base", HERE / "gen_park_14_assets.py")
B = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(B)

Design, c, stairs, slab = B.Design, B.c, B.stairs, B.slab
PILLAR, LEAVES, FLEAVES, LANTERN, LANTERN_H, CHAIN, ROD = B.PILLAR, B.LEAVES, B.FLEAVES, B.LANTERN, B.LANTERN_H, B.CHAIN, B.ROD
SOUL_H = "minecraft:soul_lantern[hanging=true,waterlogged=false]"
SOUL = "minecraft:soul_lantern[hanging=false,waterlogged=false]"
LIGHT = "minecraft:light[level=15,waterlogged=false]"
WATER = "minecraft:water[level=0]"
LAMP_LO, LAMP_HI = "tcgshop:park_lamp[half=lower]", "tcgshop:park_lamp[half=upper]"
PATH = "tcgshop:park_path"
NEW_KINDS = ("drop", "haunted", "water", "arcade", "foodcourt", "giftshop", "hotel", "fountain", "statue", "garden",
             "zone_thrill", "zone_spooky", "zone_splash", "zone_market")


def lamp(d, x, z, base=None):
    if base:
        d.set(x, 0, z, base)
    d.set(x, 1, z, LAMP_LO)
    d.set(x, 2, z, LAMP_HI)


def disc_cells(d, cx, cz, r):
    for x in range(d.W):
        for z in range(d.D):
            dd = math.hypot(x + 0.5 - cx, z + 0.5 - cz)
            if dd <= r:
                yield x, z, dd, math.atan2(z + 0.5 - cz, x + 0.5 - cx)


def sector(a, deg):
    return int((math.degrees(a) + 360) // deg)


def fence(mat, **conn):
    props = ",".join(f"{k}={'true' if v else 'false'}" for k, v in conn.items())
    return f"minecraft:{mat}_fence[{props},waterlogged=false]" if props else f"minecraft:{mat}_fence"


def turtle(start, segs):
    """Closed track walk (same convention as the coaster): returns [(x, level, z, kind, dir)], kind flat / up / down / lift."""
    dirs = {"E": (1, 0), "W": (-1, 0), "S": (0, 1), "N": (0, -1)}
    x, lvl, z = start
    cells = [(x, lvl, z, "flat", segs[0][0])]
    for (dn, n, dy) in segs:
        dx, dz = dirs[dn]
        for _ in range(n):
            x, z = x + dx, z + dz
            if dy == 0:
                cells.append((x, lvl, z, "flat", dn))
            elif dy > 0:
                cells.append((x, lvl, z, "lift" if dy == 2 else "up", dn))
                lvl += 1
            else:
                lvl -= 1
                cells.append((x, lvl, z, "down", dn))
    if (cells[-1][0], cells[-1][2]) == (start[0], start[2]):
        cells.pop()
    assert (x, z) == (start[0], start[2]) and lvl == start[1], (x, z, lvl)
    return cells


FACE = {"E": "east", "W": "west", "N": "north", "S": "south"}
OPP = {"E": "west", "W": "east", "N": "south", "S": "north"}
RAINBOW = ("red", "orange", "yellow", "lime", "light_blue", "blue", "purple", "magenta")


# ====================================================================================== drop tower

def design_drop():
    d = Design("drop", (15, 46, 17), (7, 1, 0))
    cx, cz = 7.5, 9.5
    for x, z, dd, a in disc_cells(d, cx, cz, 7.4):
        if dd < 2.2:
            s = c("gold_block")
        elif dd >= 6.6:
            s = c("purple_concrete")
        elif dd >= 6.0:
            s = c("gold_block") if sector(a, 15) % 2 else c("yellow_concrete")
        else:
            s = c("yellow_concrete") if sector(a, 22.5) % 2 else c("white_concrete")
        d.set(x, 0, z, s)
    for x in range(5, 10):
        for z in range(0, 3):
            d.set(x, 0, z, c("purple_concrete") if (x + z) % 2 else c("smooth_quartz"))
    # boarding ring (slabs) and a glass parapet with a gap at the front
    for x, z, dd, a in disc_cells(d, cx, cz, 4.3):
        if 1.6 < dd <= 3.6:
            d.set(x, 1, z, slab("smooth_quartz"))
        elif 3.6 < dd <= 4.3:
            front = z + 0.5 < cz and abs(x + 0.5 - cx) < 1.6
            if not front:
                d.set(x, 1, z, c("light_blue_stained_glass") if sector(a, 30) % 2 else c("white_stained_glass"))
    # the tower: quartz corners, holo-foil bands, glowing ring markers, a gold / black core
    for y in range(1, 39):
        band = RAINBOW[((y - 1) // 4) % len(RAINBOW)]
        for x in range(6, 9):
            for z in range(8, 11):
                if x == 7 and z == 9:
                    d.set(x, y, z, c("gold_block") if y % 4 == 0 else c("black_concrete"))
                elif x != 7 and z != 9:
                    d.set(x, y, z, PILLAR)
                else:
                    d.set(x, y, z, c("sea_lantern") if y % 4 == 0 else c(f"{band}_concrete"))
    # crown: platform, gold ring with spikes, the giant god pack, a lightning rod
    d.fill(5, 39, 7, 9, 39, 11, c("smooth_quartz"))
    for x in range(4, 11):
        for z in range(6, 13):
            if x in (4, 10) or z in (6, 12):
                d.set(x, 39, z, c("gold_block") if (x + z) % 2 else c("yellow_concrete"))
                if (x in (4, 10) and z in (6, 9, 12)) or (z in (6, 12) and x == 7):
                    d.set(x, 40, z, c("gold_block"))
                    d.set(x, 41, z, ROD)
    for y in range(40, 44):
        for x in range(6, 9):
            for z in range(8, 11):
                if y == 43 and x == 7 and z == 9:
                    s = c("gold_block")
                elif z in (8, 10):
                    s = c("white_concrete") if x == 7 and y in (41, 42) else c("gold_block")
                else:
                    s = c("yellow_concrete")
                d.set(x, y, z, s)
    for x in range(6, 9):
        for z in range(8, 11):
            if (x + z) % 2 == 0:
                d.set(x, 44, z, c("iron_block"))
    d.set(7, 44, 9, c("iron_block"))
    d.set(7, 45, 9, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    # lamps on the plaza and the free ring the seats ride through
    for (lx, lz) in ((2, 4), (12, 4), (2, 15), (12, 15)):
        lamp(d, lx, lz)
    for x, z, dd, a in disc_cells(d, cx, cz, 2.9):
        if dd > 1.45:
            d.clear_box(x, 2, z, x, 39, z)
    d.clear_box(6, 1, 1, 8, 3, 5)
    d.extra["queue"] = [7, 1, -2]
    d.extra["exit"] = [11, 1, 0]
    d.extra["anim"] = {"type": "drop", "pivot": [cx, 0, cz], "bottom": 1.5, "top": 36.5, "radius": 2.0, "period": 14,
                       "parts": [{"type": "orbit", "pivot": [cx, 41.5, cz], "radius": 4.2, "count": 6, "model": "shard", "holo": True,
                                  "always": True, "scale": 0.8, "speed": 0.6}]}
    return d.write()


# ====================================================================================== haunted ride

def design_haunted():
    d = Design("haunted", (25, 22, 25), (12, 1, 0))
    rnd = random.Random(9101)
    # yard and house floor
    for x in range(25):
        for z in range(25):
            if 3 <= x <= 21 and 8 <= z <= 22:
                s = c("dark_oak_planks")
            elif 11 <= x <= 13 and z <= 8:
                s = c("deepslate_tiles")
            else:
                s = c(rnd.choice(("podzol", "coarse_dirt", "podzol", "rooted_dirt", "soul_soil")))
            d.set(x, 0, z, s)
    # the rail loop of the coffin carts (through the house and the yard)
    loop = []
    for z in range(4, 19):
        loop.append((5, z))
    for x in range(6, 20):
        loop.append((x, 18))
    for z in range(17, 3, -1):
        loop.append((19, z))
    for x in range(18, 5, -1):
        loop.append((x, 4))
    cells = set(loop)


    def rails():
        for i, (x, z) in enumerate(loop):
            rail(i, x, z)

    def rail(i, x, z):
        px, pz = loop[i - 1]
        nx, nz = loop[(i + 1) % len(loop)]
        sides = set()
        for (ax, az) in ((px, pz), (nx, nz)):
            if ax > x:
                sides.add("east")
            elif ax < x:
                sides.add("west")
            elif az > z:
                sides.add("south")
            else:
                sides.add("north")
        if sides == {"east", "west"}:
            shape = "east_west"
        elif sides == {"north", "south"}:
            shape = "north_south"
        else:
            shape = "_".join(sorted(sides, key=lambda s: 0 if s in ("north", "south") else 1))
        d.set(x, 1, z, f"minecraft:rail[shape={shape},waterlogged=false]")
        for y in (2, 3):
            d.set(x, y, z, None)
        d.clear_box(x, 1, z, x, 3, z)
    # front fence with a gate arch over the path
    for x in range(0, 25):
        if 10 <= x <= 14:
            continue
        if x % 4 == 0:
            d.set(x, 1, 1, "minecraft:cobbled_deepslate_wall[up=true,east=low,west=low,north=none,south=none,waterlogged=false]")
            d.set(x, 2, 1, SOUL)
        else:
            d.set(x, 1, 1, fence("dark_oak", east=True, west=True))
    for px in (10, 14):
        d.fill(px, 1, 1, px, 5, 1, c("deepslate_bricks"))
        d.set(px, 6, 1, c("chiseled_deepslate"))
    d.fill(10, 6, 1, 14, 6, 1, c("deepslate_bricks"))
    d.set(12, 7, 1, c("carved_pumpkin[facing=north]"))
    for lx in (11, 13):
        d.set(lx, 5, 1, CHAIN)
        d.set(lx, 4, 1, SOUL_H)
    # graveyard: tombstones, pumpkins, dead bushes, dead trees, cobwebs
    for _ in range(34):
        x, z = rnd.randrange(0, 25), rnd.randrange(2, 8)
        if (x, z) in cells or 10 <= x <= 14 or (x, 1, z) in d.blocks:
            continue
        r = rnd.random()
        if r < 0.45:
            d.set(x, 1, z, c(rnd.choice(("mossy_cobblestone_wall[up=true]", "cobbled_deepslate_wall[up=true]", "stone_brick_wall[up=true]"))))
            if rnd.random() < 0.4:
                d.set(x, 2, z, "minecraft:stone_button[face=floor,facing=north,powered=false]")
        elif r < 0.6:
            d.set(x, 1, z, c(rnd.choice(("jack_o_lantern[facing=north]", "carved_pumpkin[facing=north]"))))
        elif r < 0.85:
            d.set(x, 1, z, c("dead_bush"))
        else:
            d.set(x, 1, z, c("cobweb"))
    for (tx, tz, h) in ((1, 3, 7), (23, 5, 6), (1, 20, 6), (23, 21, 7)):
        d.fill(tx, 1, tz, tx, h, tz, c("dark_oak_log[axis=y]"))
        dx = 1 if tx < 12 else -1
        d.set(tx + dx, h - 1, tz, c("dark_oak_log[axis=x]"))
        d.set(tx + 2 * dx, h, tz, c("stripped_dark_oak_log[axis=x]"))
        d.set(tx, h + 1, tz, c("stripped_dark_oak_log[axis=y]"))
        d.set(tx, h - 2, tz + 1, c("dark_oak_log[axis=z]"))
        d.set(tx + 2 * dx, h - 1, tz, c("cobweb"))
        d.set(tx + dx, h - 2, tz, SOUL_H)
    # the mansion: deepslate ground floor, dark oak upper floor, log corners
    x0, x1, z0, z1 = 3, 21, 8, 22
    for y in range(1, 10):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                ex, ez = x in (x0, x1), z in (z0, z1)
                if not (ex or ez):
                    continue
                if ex and ez:
                    s = c("dark_oak_log[axis=y]")
                elif y == 5:
                    s = c("stripped_dark_oak_log[axis=x]") if ez else c("stripped_dark_oak_log[axis=z]")
                elif y < 5:
                    s = c("deepslate_bricks") if (x + y + z) % 5 else c("cracked_deepslate_bricks")
                else:
                    s = c("dark_oak_planks")
                win = (ez and x % 3 == 0 and x0 < x < x1) or (ex and z % 3 == 1 and z0 < z < z1)
                if win and y in (2, 3, 6, 7):
                    s = c("magenta_stained_glass") if y < 5 else c("cyan_stained_glass")
                if win and y in (4, 8):
                    s = c("dark_oak_trapdoor[facing=north,half=top,open=false]") if ez else s
                d.set(x, y, z, s)
    d.fill(x0 + 1, 5, z0 + 1, x1 - 1, 5, z1 - 1, c("dark_oak_planks"))
    d.clear_box(x0 + 1, 1, z0 + 1, x1 - 1, 4, z1 - 1)
    d.clear_box(x0 + 1, 6, z0 + 1, x1 - 1, 9, z1 - 1)
    # doors: the main door and the carts' openings on both sides of the front
    d.set(12, 1, z0, "minecraft:dark_oak_door[facing=north,half=lower,hinge=left,open=false,powered=false]")
    d.set(12, 2, z0, "minecraft:dark_oak_door[facing=north,half=upper,hinge=left,open=false,powered=false]")
    d.fill(11, 1, z0, 11, 3, z0, c("polished_deepslate"))
    d.fill(13, 1, z0, 13, 3, z0, c("polished_deepslate"))
    d.set(12, 3, z0, c("chiseled_deepslate"))
    # porch roof over the door
    d.fill(10, 4, z0 - 1, 14, 4, z0 - 1, slab("deepslate_tile", "bottom"))
    for px in (10, 14):
        d.fill(px, 1, z0 - 1, px, 3, z0 - 1, fence("dark_oak"))
    # steep gabled roof (ridge along x) with gable walls
    for z in range(z0 - 1, z1 + 2):
        h = min(z - (z0 - 1), (z1 + 1) - z)
        y = 10 + h
        for x in range(x0 - 1, x1 + 2):
            if z <= (z0 + z1) // 2:
                d.set(x, y, z, stairs("deepslate_tile", "south"))
            else:
                d.set(x, y, z, stairs("deepslate_tile", "north"))
            if x in (x0, x1):
                d.fill(x, 10, z, x, y - 1, z, c("dark_oak_planks"))
    ridge = 10 + ((z1 + 1) - (z0 - 1)) // 2
    d.fill(x0 - 1, ridge, (z0 + z1) // 2, x1 + 1, ridge, (z0 + z1) // 2, c("deepslate_tiles"))
    for x in (6, 12, 18):
        d.set(x, ridge + 1, (z0 + z1) // 2, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    # dormer windows in the front slope
    for x in (7, 17):
        d.set(x, 12, z0 + 1, c("purple_stained_glass"))
        d.set(x, 11, z0 + 1, c("dark_oak_planks"))
    # crooked towers at the front corners
    for (tx0, tz0, top, lean) in ((1, 6, 15, 1), (20, 6, 17, -1)):
        for y in range(1, top):
            off = 0 if y < top - 5 else lean
            for x in range(tx0, tx0 + 4):
                for z in range(tz0, tz0 + 4):
                    if x in (tx0, tx0 + 3) or z in (tz0, tz0 + 3):
                        xx = x + off
                        s = c("polished_deepslate") if y % 4 == 0 else c("deepslate_bricks")
                        if (x - tx0) in (1, 2) and z == tz0 and y % 4 == 2:
                            s = c("purple_stained_glass")
                        d.set(xx, y, z, s)
            d.set(tx0 + 1 + off, y, tz0 + 1, LIGHT if y in (3, 9) else None)
        off = lean
        for i, y in enumerate(range(top, top + 4)):
            for x in range(tx0 + i // 2, tx0 + 4 - i // 2):
                for z in range(tz0 + i // 2, tz0 + 4 - i // 2):
                    d.set(x + off, y, z, c("purple_terracotta") if i < 3 else c("deepslate_tiles"))
        d.set(tx0 + 1 + off, top + 4, tz0 + 1, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
        d.set(tx0 + 1 + off, top - 1, tz0 - 1, SOUL_H)
        d.set(tx0 + 1 + off, top, tz0 - 1, c("deepslate_brick_slab[type=top]"))
    # the giant graded-card slab over the door (iron frame, red label with a gold grade seal, the card art)
    sx0, sx1, sy0, sy1, sz = 9, 15, 5, 10, z0 - 1
    for x in range(sx0, sx1 + 1):
        for y in range(sy0, sy1 + 1):
            if x in (sx0, sx1) or y in (sy0, sy1):
                s = c("iron_block")
            elif y == sy1 - 1:
                s = c("gold_block") if x == 12 else c("red_concrete")
            elif x in (sx0 + 1, sx1 - 1) or y == sy0 + 1:
                s = c("yellow_concrete")
            elif y == sy1 - 2:
                s = c("light_blue_concrete")
            else:
                s = c("lime_concrete") if (x + y) % 3 else c("green_concrete")
            d.set(x, y, sz, s)
    d.set(12, 7, sz, c("orange_concrete"))
    # inside: soul lanterns, cobwebs, a few light sources
    for (x, z) in ((8, 12), (16, 12), (8, 17), (16, 17), (12, 14)):
        d.set(x, 4, z, CHAIN)
        d.set(x, 3, z, SOUL_H)
    for (x, z) in ((4, 9), (20, 9), (4, 21), (20, 21)):
        d.set(x, 4, z, c("cobweb"))
    for (x, z) in ((10, 11), (14, 19)):
        d.set(x, 1, z, c("cauldron"))
        d.set(x, 2, z, c("cobweb"))
    rails()  # laid last: they cut the openings in the front wall where the loop enters and leaves the house
    # cart path: rail cell centres
    pts = [[x + 0.5, 1.05, z + 0.5] for (x, z) in loop]
    d.extra["queue"] = [12, 1, -2]
    d.extra["exit"] = [16, 1, -1]
    d.extra["anim"] = {"type": "carts", "path": pts, "lift": [-10, -10], "station": [0, 6], "trains": 3, "cars": 2,
                       "parts": [{"type": "orbit", "pivot": [12.5, 15.5, 15.5], "radius": 10.5, "count": 6, "model": "ghost", "speed": 0.35},
                                 {"type": "orbit", "pivot": [3.5, 18.5, 7.5], "radius": 2.6, "count": 2, "model": "ghost", "speed": -0.8, "scale": 0.7}]}
    return d.write()


# ====================================================================================== log flume

def design_water():
    d = Design("water", (33, 16, 31), (16, 1, 0))
    rnd = random.Random(9201)
    cells = turtle((8, 1, 4), [("E", 16, 0), ("S", 6, 0), ("S", 8, 1), ("S", 3, 0), ("W", 6, 0), ("W", 8, -1), ("W", 2, 0), ("N", 17, 0)])
    n = len(cells)
    track = {(x, z): (lvl, kind) for (x, lvl, z, kind, dn) in cells}
    # infield garden and outer lawn edge
    for x in range(33):
        for z in range(31):
            if 9 <= x <= 23 and 5 <= z <= 20:
                d.set(x, 0, z, c("moss_block") if rnd.random() < 0.3 else c("grass_block[snowy=false]"))
    # splash pool around the bottom of the drop
    pool = set()
    for x in range(6, 13):
        for z in range(19, 24):
            if (x, z) not in track or track[(x, z)][0] == 1 and track[(x, z)][1] == "flat":
                pool.add((x, z))
    water = set()
    for i, (x, lvl, z, kind, dn) in enumerate(cells):
        prev, nxt = cells[i - 1], cells[(i + 1) % n]
        if kind == "flat" and prev[3] == "flat" and nxt[3] == "flat" and prev[1] == lvl == nxt[1]:
            water.add((x, lvl, z))
    for (x, z) in pool:
        water.add((x, 1, z))
    track_at = {(x, lvl, z) for (x, lvl, z, kind, dn) in cells}
    # place the track
    for i, (x, lvl, z, kind, dn) in enumerate(cells):
        if (x, lvl, z) in water:
            d.set(x, lvl, z, WATER)
        elif kind == "flat":
            d.set(x, lvl, z, slab("prismarine"))
        elif kind == "down":
            d.set(x, lvl, z, stairs("prismarine", OPP[dn]))
        else:
            d.set(x, lvl, z, f"minecraft:dark_prismarine_stairs[facing={FACE[dn]},half=bottom,shape=straight,waterlogged=false]")
        d.clear_box(x, lvl + 1, z, x, lvl + 3, z)
        if lvl >= 2:
            d.set(x, lvl - 1, z, c("prismarine_bricks"))
            if i % 3 == 0 and lvl >= 3:
                d.fill(x, 1, z, x, lvl - 2, z, PILLAR)
        d.set(x, 0, z, c("prismarine_bricks"))
    for (x, z) in pool:
        d.set(x, 0, z, c("prismarine_bricks"))
    # channel walls: every horizontal neighbour of water / track that is not water or track at that level
    occupied = set(water) | track_at
    for (x, lvl, z) in sorted(occupied):
        kind = track.get((x, z), (lvl, "flat"))[1]
        for (nx, nz) in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
            # never on the track itself (any level: the boats pass there) nor on water / track of this level
            if (nx, lvl, nz) in occupied or (nx, nz) in track:
                continue
            d.set(nx, lvl, nz, c("prismarine_bricks") if lvl == 1 else c("dark_prismarine"))
            if kind != "flat" or lvl >= 2:
                d.set(nx, lvl + 1, nz, c("light_blue_stained_glass"))
            if lvl >= 3 and (nx + nz) % 6 == 0 and kind == "flat":
                d.fill(nx, 1, nz, nx, lvl - 1, nz, PILLAR)
    # lily pads on the pool, rocks around it
    for (x, z) in pool:
        if (x, z) not in track and rnd.random() < 0.3:
            d.set(x, 2, z, c("lily_pad"))
    for (x, z) in ((5, 18), (13, 24), (5, 24), (13, 18)):
        if (x, 1, z) not in d.blocks:
            d.set(x, 1, z, c("mossy_cobblestone"))
            d.set(x, 2, z, c("mossy_cobblestone_wall[up=true]"))
    # station: platform, roof on quartz posts, striped canopy, a booster-pack sign
    d.fill(11, 1, 1, 21, 1, 3, c("smooth_quartz"))
    d.fill(11, 0, 0, 21, 0, 3, c("smooth_quartz"))
    for x in range(11, 22):
        for z in range(0, 1):
            d.set(x, 0, z, c("cyan_concrete") if x % 2 else c("smooth_quartz"))
    for (px, pz) in ((11, 1), (21, 1), (11, 5), (21, 5)):
        d.fill(px, 2, pz, px, 4, pz, PILLAR)
        if pz == 5:
            d.set(px, 1, pz, c("prismarine_bricks"))
    for x in range(10, 23):
        for z in range(0, 7):
            d.set(x, 5, z, c("cyan_concrete") if (x // 2) % 2 else c("white_concrete"))
    d.fill(14, 6, 2, 18, 8, 2, c("light_blue_concrete"))
    d.fill(15, 7, 2, 17, 7, 2, c("white_concrete"))
    d.set(16, 8, 2, c("gold_block"))
    d.fill(14, 9, 2, 18, 9, 2, c("iron_block"))
    d.set(16, 4, 3, c("sea_lantern"))
    d.set(13, 4, 3, LANTERN_H)
    d.set(19, 4, 3, LANTERN_H)
    # infield: trees, flowers, a giant standing holo card, lamps
    B.tree(d, 12, 8, 4)
    B.tree(d, 20, 16, 5)
    B.tree(d, 20, 8, 4, flowering=False)
    for (x0, y0) in ((15, 12),):
        for x in range(x0, x0 + 3):
            for y in range(1, 6):
                edge = x in (x0, x0 + 2) or y in (1, 5)
                d.set(x, y, 12, c("light_blue_concrete") if edge else (c("cyan_concrete") if y % 2 else c("white_concrete")))
        d.set(x0 + 1, 3, 12, c("gold_block"))
    for _ in range(30):
        x, z = rnd.randrange(10, 23), rnd.randrange(6, 20)
        if (x, 1, z) not in d.blocks and (x, 2, z) not in d.blocks:
            d.set(x, 1, z, c(rnd.choice(("blue_orchid", "cornflower", "allium", "oxeye_daisy", "lily_of_the_valley", "short_grass"))))
    for (lx, lz) in ((26, 2), (6, 2), (27, 24), (3, 13)):
        if (lx, 1, lz) not in d.blocks:
            lamp(d, lx, lz, c("smooth_quartz"))
    # boat path: water surface (sunk a little), slab top, ramp centre
    pts, lift = [], []
    for i, (x, lvl, z, kind, dn) in enumerate(cells):
        if (x, lvl, z) in water:
            y = lvl + 0.35
        elif kind == "flat":
            y = lvl + 0.5
        else:
            y = lvl + 1.0
        pts.append([x + 0.5, round(y, 3), z + 0.5])
        if kind in ("lift", "up"):
            lift.append(i)
    d.extra["queue"] = [16, 1, -2]
    d.extra["exit"] = [10, 1, -1]
    d.extra["anim"] = {"type": "flume", "path": pts, "lift": [min(lift), max(lift)], "station": [3, 13], "trains": 5, "cars": 1,
                       "splashAt": [9.5, 1.4, 21.5]}
    return d.write()


# ====================================================================================== arcade hall

def design_arcade():
    d = Design("arcade", (21, 15, 19), (10, 1, 0))
    rnd = random.Random(9301)
    for x in range(21):
        for z in range(0, 3):
            d.set(x, 0, z, c("black_concrete") if (x + z) % 2 else c("white_concrete"))
    x0, x1, z0, z1 = 1, 19, 3, 18
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            d.set(x, 0, z, c("black_concrete"))
            if x0 < x < x1 and z0 < z < z1:
                d.set(x, 1, z, c(("magenta_carpet", "cyan_carpet", "black_carpet", "purple_carpet")[(x // 2 + z // 2) % 4]))
    for y in range(1, 9):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                ex, ez = x in (x0, x1), z in (z0, z1)
                if not (ex or ez):
                    continue
                if ex and ez:
                    s = c("purpur_pillar[axis=y]")
                elif y in (2, 6):
                    s = c("magenta_concrete") if (x + z) % 2 else c("cyan_concrete")
                elif y == 4 and not ez:
                    s = c("purple_stained_glass")
                else:
                    s = c("black_concrete")
                d.set(x, y, z, s)
    # roof with a purpur border and a skylight
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            edge = x in (x0, x1) or z in (z0, z1)
            d.set(x, 9, z, c("purpur_block") if edge else (c("magenta_stained_glass") if 8 <= x <= 12 and 7 <= z <= 14 else c("black_concrete")))
    d.fill(9, 10, 9, 11, 10, 11, c("gold_block"))
    # entrance with a gold frame
    d.clear_box(8, 1, z0, 12, 4, z0)
    for (x, y, z) in [(x, y, z0) for x in range(8, 13) for y in range(1, 5)]:
        d.blocks.pop((x, y, z), None)
    for y in range(1, 6):
        d.set(7, y, z0, c("gold_block"))
        d.set(13, y, z0, c("gold_block"))
    d.fill(7, 5, z0, 13, 5, z0, c("gold_block"))
    # marquee panel (pixel token and stars) and its chasing froglight border (moving blocks in front of it)
    token = ["..###..", ".#+++#.", "#++#++#", "#+###+#", "#++#++#", ".#+++#.", "..###.."]
    for j, row in enumerate(token):
        for i, ch in enumerate(row):
            x, y = 7 + i, 12 - j
            if 6 <= y <= 12:
                s = c("gold_block") if ch == "#" else c("yellow_concrete") if ch == "+" else c("black_concrete")
                d.set(x, y, z0, s)
    for y in range(6, 13):
        for x in (5, 6, 14, 15):
            d.set(x, y, z0, c("black_concrete") if x in (6, 14) else c("purple_concrete"))
    for (sx, sy) in ((5, 11), (15, 7), (5, 7), (15, 11)):
        d.set(sx, sy, z0, c("sea_lantern"))
    frogs = ("pearlescent_froglight[axis=y]", "verdant_froglight[axis=y]", "ochre_froglight[axis=y]")
    k = 0
    for x in range(4, 17):
        for y in (5, 13):
            d.move(x, y, z0 - 1, c(frogs[k % 3]))
            k += 1
    for y in range(6, 13):
        for x in (4, 16):
            d.move(x, y, z0 - 1, c(frogs[k % 3]))
            k += 1
    # cabinets along the side walls (glazed screens, sea lantern marquee, buttons)
    screens = ("magenta_glazed_terracotta", "light_blue_glazed_terracotta", "lime_glazed_terracotta", "orange_glazed_terracotta",
               "purple_glazed_terracotta", "cyan_glazed_terracotta")
    for z in range(6, 17, 2):
        for (x, face) in ((2, "east"), (18, "west")):
            d.set(x, 1, z, c("polished_blackstone_bricks"))
            d.set(x, 2, z, c(f"{rnd.choice(screens)}[facing={face}]"))
            d.set(x, 3, z, c("sea_lantern"))
            bx = x + (1 if face == "east" else -1)
            d.set(bx, 1, z, f"minecraft:stone_button[face=wall,facing={face},powered=false]")
    # dance floor, air hockey, claw machine, prize counter
    for x in range(8, 13):
        for z in range(6, 9):
            d.set(x, 0, z, c(("red_concrete", "lime_concrete", "blue_concrete", "yellow_concrete")[(x + z * 2) % 4]))
            d.set(x, 1, z, None)
    d.clear_box(8, 1, 6, 12, 1, 8)
    d.fill(5, 1, 10, 7, 1, 11, c("white_concrete"))
    d.fill(5, 2, 10, 7, 2, 11, c("light_blue_carpet"))
    d.fill(13, 1, 10, 15, 1, 11, c("white_concrete"))
    d.fill(13, 2, 10, 15, 2, 11, c("light_blue_carpet"))
    for (cx0, cz0) in ((9, 11),):
        for x in range(cx0, cx0 + 3):
            for z in range(cz0, cz0 + 2):
                d.set(x, 1, z, c("pink_wool") if (x + z) % 2 else c("light_blue_wool"))
                for y in (2, 3):
                    d.set(x, y, z, c("white_stained_glass"))
                d.set(x, 4, z, c("iron_block"))
        d.set(cx0 + 1, 3, cz0, CHAIN)
    for x in range(5, 16):
        d.set(x, 1, 15, stairs("quartz", "south", "top") if 6 <= x <= 14 else c("quartz_block"))
    for x in range(5, 16):
        s = rnd.choice(("decorated_pot[cracked=false,facing=north,waterlogged=false]", "amethyst_cluster[facing=up,waterlogged=false]",
                        "potted_blue_orchid", "cake[bites=0]", "gold_block"))
        d.set(x, 1, 17, c("bookshelf") if x % 3 == 0 else c("quartz_block"))
        d.set(x, 2, 17, c(s))
    for (x, z) in ((6, 8), (14, 8), (6, 14), (14, 14), (10, 13)):
        d.set(x, 8, z, LIGHT)
    d.clear_box(x0 + 1, 1, z0 + 1, x1 - 1, 8, z1 - 1)
    d.extra["queue"] = [10, 1, -2]
    d.extra["exit"] = [13, 1, -1]
    d.extra["anim"] = {"type": "spin", "pivot": [10.5, 10.7, 10.5], "model": "token", "scale": 1.6, "speed": 60,
                       "parts": [{"type": "lights"}]}
    return d.write()


# ====================================================================================== food court

def kiosk(d, x0, z0, open_dir, stripe_a, stripe_b, inside):
    """5 x 4 kiosk; open_dir = 'east' or 'west' (its counter faces the plaza)."""
    xs = range(x0, x0 + 5)
    zs = range(z0, z0 + 4)
    back = x0 if open_dir == "east" else x0 + 4
    front = x0 + 4 if open_dir == "east" else x0
    for y in range(1, 4):
        for z in zs:
            d.set(back, y, z, c("white_concrete"))
        for x in xs:
            d.set(x, y, z0, c("white_concrete"))
            d.set(x, y, z0 + 3, c("white_concrete"))
    for z in range(z0 + 1, z0 + 3):
        d.set(front, 1, z, c(f"{stripe_a}_concrete"))
        d.set(front, 2, z, slab("smooth_quartz", "top"))
    for x in xs:
        for z in zs:
            d.set(x, 4, z, c(f"{stripe_a}_concrete") if (z - z0) % 2 == 0 else c(f"{stripe_b}_concrete"))
    awn = front + (1 if open_dir == "east" else -1)
    for z in zs:
        d.set(awn, 4, z, slab(f"smooth_quartz", "top") if z % 2 else c(f"{stripe_a}_concrete"))
    d.fill(x0, 5, z0, x0 + 4, 5, z0 + 3, slab("smooth_quartz"))
    mid = x0 + 2
    for (dx, y, dz, s) in inside:  # dx from the kiosk's middle column, dz 0 / 1 = its two inner rows
        d.set(mid + dx, y, z0 + 1 + dz, s)
    d.set(mid, 3, z0 + 1, LIGHT)


def design_foodcourt():
    d = Design("foodcourt", (23, 13, 21), (11, 1, 0))
    cx, cz = 11.5, 10.5
    for x in range(23):
        for z in range(21):
            dd = math.hypot(x + 0.5 - cx, z + 0.5 - cz)
            ring = int(dd) % 4
            s = (c("smooth_quartz"), c("orange_terracotta"), c("white_terracotta"), c("yellow_terracotta"))[ring]
            if dd < 2:
                s = c("gold_block")
            d.set(x, 0, z, s)
    kiosk(d, 0, 2, "east", "red", "white", [(-1, 1, 0, c("smoker[facing=east,lit=true]")), (-1, 1, 1, c("barrel[facing=up,open=false]")),
                                              (-1, 2, 1, c("potted_red_mushroom")), (0, 1, 1, c("crafting_table"))])
    kiosk(d, 18, 2, "west", "pink", "light_blue", [(1, 1, 0, c("pink_terracotta")), (1, 2, 0, c("cake[bites=0]")),
                                                     (1, 1, 1, c("barrel[facing=up,open=false]")), (1, 2, 1, c("potted_pink_tulip"))])
    kiosk(d, 0, 15, "east", "orange", "yellow", [(-1, 1, 0, c("campfire[facing=east,lit=true,signal_fire=false,waterlogged=false]")),
                                                   (-1, 1, 1, c("barrel[facing=up,open=false]")), (-1, 2, 1, c("potted_bamboo"))])
    kiosk(d, 18, 15, "west", "purple", "magenta", [(1, 1, 0, c("composter[level=7]")), (1, 1, 1, c("sweet_berry_bush[age=3]")),
                                                     (1, 2, 0, c("potted_azalea_bush"))])
    # tables with umbrellas and chairs
    for (tx, tz, col) in ((7, 6, "red"), (15, 6, "cyan"), (7, 14, "yellow"), (15, 14, "magenta")):
        d.set(tx, 1, tz, fence("spruce"))
        d.set(tx, 2, tz, fence("spruce"))
        d.set(tx, 3, tz, fence("spruce"))
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                d.set(tx + dx, 4, tz + dz, c(f"{col}_wool") if (dx + dz) % 2 else c("white_wool"))
        d.set(tx, 5, tz, c(f"{col}_carpet"))
        for (dx, dz, f) in ((2, 0, "west"), (-2, 0, "east"), (0, 2, "north"), (0, -2, "south")):
            d.set(tx + dx, 1, tz + dz, stairs("spruce", f))
        d.set(tx + 1, 1, tz, fence("oak"))
        d.set(tx + 1, 2, tz, "minecraft:oak_pressure_plate[powered=false]")
        d.set(tx - 1, 1, tz, fence("oak"))
        d.set(tx - 1, 2, tz, "minecraft:oak_pressure_plate[powered=false]")
    # pergola: posts, beams and hanging lanterns around the plaza
    for x in range(5, 18):
        for z in (1, 19):
            if x % 4 == 1:
                d.fill(x, 1, z, x, 5, z, c("stripped_oak_log[axis=y]"))
                d.set(x, 4, z + (1 if z == 1 else -1), LANTERN_H)
            d.set(x, 6, z, c("stripped_oak_log[axis=x]"))
    # centre pedestal for the giant pie and planters
    d.fill(10, 1, 9, 12, 1, 11, c("quartz_bricks"))
    d.fill(11, 2, 10, 11, 4, 10, PILLAR)
    d.set(11, 5, 10, c("gold_block"))
    for (x0, z0, x1, z1) in ((5, 9, 6, 11), (16, 9, 17, 11)):
        B.planter(d, x0, z0, x1, z1)
    for (lx, lz) in ((3, 9), (19, 9), (3, 12), (19, 12)):
        lamp(d, lx, lz)
    d.clear_box(6, 1, 0, 16, 4, 20)
    d.extra["queue"] = [11, 1, -2]
    d.extra["exit"] = [14, 1, -1]
    d.extra["anim"] = {"type": "stand", "pivot": [11.5, 6.9, 10.5], "item": "minecraft:pumpkin_pie", "scale": 3.0}
    return d.write()


# ====================================================================================== gift emporium

def design_giftshop():
    d = Design("giftshop", (15, 17, 13), (7, 1, 0))
    for x in range(15):
        for z in range(13):
            d.set(x, 0, z, c("purple_concrete") if (x + z) % 2 and z >= 3 else c("smooth_quartz") if z >= 3 else
                  (c("gold_block") if x == 7 else c("white_concrete") if x % 2 else c("purple_concrete")))
    x0, x1, z0, z1 = 1, 13, 3, 12
    for y in range(1, 11):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                ex, ez = x in (x0, x1), z in (z0, z1)
                if not (ex or ez):
                    continue
                ribbon = (x == 7 and ez) or (z == 7 and ex) or y == 8
                if y <= 5:
                    s = c("white_concrete") if not (ex and ez) else PILLAR
                    if y == 5:
                        s = c("purple_concrete")
                else:
                    s = c("gold_block") if ribbon else c("magenta_concrete")
                d.set(x, y, z, s)
    d.fill(x0 + 1, 6, z0 + 1, x1 - 1, 6, z1 - 1, c("spruce_planks"))
    d.fill(x0, 11, z0, x1, 11, z1, c("magenta_concrete"))
    d.fill(x0, 11, 7, x1, 11, 7, c("gold_block"))
    d.fill(7, 11, z0, 7, 11, z1, c("gold_block"))
    # display windows, door, awning, balcony
    for xa, xb in ((2, 5), (9, 12)):
        d.fill(xa, 2, z0, xb, 4, z0, c("glass"))
        for x in range(xa, xb + 1):
            d.set(x, 1, z0 + 1, c("quartz_slab[type=top]"))
            d.set(x, 2, z0 + 1, c(("candle[candles=3,lit=true,waterlogged=false]", "amethyst_cluster[facing=up,waterlogged=false]",
                                    "potted_allium", "small_amethyst_bud[facing=up,waterlogged=false]")[x % 4]))
    d.clear_box(6, 1, z0, 8, 3, z0)
    for (x, y) in [(x, y) for x in range(6, 9) for y in range(1, 4)]:
        d.blocks.pop((x, y, z0), None)
    d.fill(5, 1, z0 - 1, 5, 4, z0 - 1, c("gold_block"))
    d.fill(9, 1, z0 - 1, 9, 4, z0 - 1, c("gold_block"))
    for x in range(0, 15):
        d.set(x, 5, z0 - 1, slab("purpur", "top") if x % 2 else c("yellow_concrete"))
    for x in range(2, 13):
        d.set(x, 6, z0 - 1, slab("smooth_quartz", "bottom"))
        d.set(x, 7, z0 - 1, fence("birch", east=x < 12, west=x > 2))
    d.fill(3, 7, z0, 5, 9, z0, c("light_blue_stained_glass"))
    d.fill(9, 7, z0, 11, 9, z0, c("light_blue_stained_glass"))
    for (x, y, z) in [(x, y, z0) for x in (3, 4, 5, 9, 10, 11) for y in (8,)]:
        d.set(x, y, z, c("gold_block"))
    # the bow on the roof
    bow = [(5, 12, 7), (4, 13, 7), (3, 13, 7), (4, 14, 7), (3, 14, 7), (5, 13, 7), (9, 12, 7), (10, 13, 7), (11, 13, 7), (10, 14, 7),
           (11, 14, 7), (9, 13, 7), (6, 12, 7), (7, 12, 7), (8, 12, 7), (7, 13, 7)]
    for (x, y, z) in bow:
        d.set(x, y, z, c("gold_block") if (x + y) % 2 else c("yellow_concrete"))
    d.set(7, 12, 6, c("gold_block"))
    d.set(7, 12, 8, c("gold_block"))
    # inside: shelves, pots, display tables, the counter, lights
    for z in range(z0 + 1, z1):
        d.set(x0 + 1, 1, z, c("chiseled_bookshelf[facing=east]") if z % 2 else c("bookshelf"))
        d.set(x0 + 1, 2, z, c("decorated_pot[cracked=false,facing=east,waterlogged=false]") if z % 3 == 0 else c("bookshelf"))
        d.set(x1 - 1, 1, z, c("chiseled_bookshelf[facing=west]") if z % 2 else c("bookshelf"))
        d.set(x1 - 1, 2, z, c("amethyst_cluster[facing=up,waterlogged=false]") if z % 3 == 0 else c("bookshelf"))
    for (tx, tz) in ((5, 7), (9, 7)):
        d.set(tx, 1, tz, c("gold_block"))
        d.set(tx, 2, tz, c("quartz_slab[type=bottom]"))
    for x in range(4, 11):
        d.set(x, 1, z1 - 2, stairs("quartz", "north", "top"))
    d.set(7, 2, z1 - 2, c("lectern[facing=north,has_book=false,powered=false]"))
    for (x, z) in ((4, 5), (10, 5), (7, 9)):
        d.set(x, 5, z, LIGHT)
        d.set(x, 9, z, LIGHT)
    d.clear_box(x0 + 1, 1, z0 + 1, x1 - 1, 5, z1 - 1)
    d.clear_box(x0 + 1, 7, z0 + 1, x1 - 1, 10, z1 - 1)
    d.extra["queue"] = [7, 1, -2]
    d.extra["exit"] = [10, 1, -1]
    d.extra["anim"] = {"type": "stand", "pivot": [7.5, 15.3, 7.5], "item": "booster", "scale": 3.0}
    return d.write()


# ====================================================================================== grand hotel

def design_hotel():
    d = Design("hotel", (23, 37, 19), (11, 1, 0))
    rnd = random.Random(9401)
    for x in range(23):
        for z in range(0, 6):
            d.set(x, 0, z, c("smooth_quartz") if (x + z) % 2 else c("white_concrete"))
    for z in range(0, 6):
        for x in (10, 11, 12):
            d.set(x, 1, z, c("red_carpet"))
    for (x0, x1) in ((2, 8), (14, 20)):
        for x in range(x0, x1 + 1):
            d.set(x, 1, 1, c("quartz_bricks"))
            d.set(x, 2, 1, c(rnd.choice(("red_tulip", "white_tulip", "pink_tulip", "oxeye_daisy", "allium"))))
    for fx in (1, 21):
        d.fill(fx, 1, 2, fx, 9, 2, c("iron_bars"))
        d.fill(fx, 7, 3, fx, 9, 3, c("purple_wool") if fx == 1 else c("cyan_wool"))
        d.set(fx, 10, 2, c("gold_block"))
    # canopy on gold pillars
    for px in (7, 15):
        d.fill(px, 1, 3, px, 4, 3, c("gold_block"))
    d.fill(7, 5, 3, 15, 5, 5, slab("smooth_quartz", "top"))
    d.fill(7, 5, 3, 15, 5, 3, c("gold_block"))
    for x in (9, 13):
        d.set(x, 4, 4, LANTERN_H)
    # podium (lobby, two floors) x 3..19, z 6..17, y 1..6
    def shell(xa, xb, za, zb, ya, yb, floor_h, accent):
        for y in range(ya, yb + 1):
            for x in range(xa, xb + 1):
                for z in range(za, zb + 1):
                    ex, ez = x in (xa, xb), z in (za, zb)
                    if not (ex or ez):
                        continue
                    if ex and ez:
                        s = c("quartz_pillar[axis=y]")
                    elif (y - ya) % floor_h == 0:
                        s = c(accent)
                    else:
                        col = x if ez else z
                        s = c("light_blue_stained_glass") if col % 2 == 0 else c("smooth_quartz")
                    d.set(x, y, z, s)
    shell(3, 19, 6, 17, 1, 6, 3, "gold_block")
    d.fill(3, 7, 6, 19, 7, 17, c("smooth_quartz"))
    # the lobby's entrance: glass doors
    for x in range(9, 14):
        for y in range(1, 4):
            d.set(x, y, 6, c("glass") if x in (9, 13) or y == 3 else None)
    d.clear_box(10, 1, 6, 12, 2, 6)
    # tower x 5..17, z 8..16, y 8..28 (floors of 3), then the crown x 7..15, z 9..15, y 29..32
    shell(5, 17, 8, 16, 8, 28, 3, "white_concrete")
    for y in range(8, 29, 3):
        for x in range(5, 18):
            if x % 4 == 1:
                d.set(x, y, 7, slab("smooth_quartz", "top"))
                d.set(x, y + 1, 7, "minecraft:iron_bars")
    for y in range(9, 29):
        for x in range(6, 17):
            for z in range(9, 16):
                if (x in (6, 16) or z in (9, 15)) and rnd.random() < 0.35 and (y - 8) % 3:
                    d.set(x, y, z, LIGHT.replace("15", "12"))
    d.fill(5, 29, 8, 17, 29, 16, c("smooth_quartz"))
    shell(7, 15, 9, 15, 29, 32, 4, "gold_block")
    d.fill(7, 33, 9, 15, 33, 15, c("gold_block"))
    # the star emblem on the crown's front
    star = ["..#..", "#####", ".###.", "#...#"]
    for j, row in enumerate(star):
        for i, ch in enumerate(row):
            if ch == "#":
                d.set(9 + i, 32 - j, 9, c("gold_block"))
            else:
                d.set(9 + i, 32 - j, 9, c("purple_concrete"))
    # rooftop pool and loungers on the crown
    d.fill(9, 34, 10, 13, 34, 14, c("smooth_quartz"))
    d.fill(10, 34, 11, 12, 34, 13, WATER)
    d.fill(10, 33, 11, 12, 33, 13, c("prismarine_bricks"))
    for (x, z) in ((8, 10), (8, 12), (8, 14), (14, 10), (14, 12), (14, 14)):
        d.set(x, 34, z, c("white_carpet") if z != 12 else LANTERN)
    # podium roof terrace: planters, loungers, lamps
    for x in range(3, 20, 4):
        d.set(x, 8, 6, c("flowering_azalea"))
    for (x, z) in ((4, 7), (18, 7)):
        d.set(x, 8, z, LANTERN)
    # lobby: reception desk, chandeliers, carpets, plants, elevator doors
    for x in range(8, 15):
        d.set(x, 1, 14, stairs("quartz", "north", "top"))
    d.set(11, 2, 14, c("bell[attachment=floor,facing=north,powered=false]"))
    for x in range(5, 18):
        for z in range(7, 17):
            if 9 <= x <= 13 and z < 13:
                d.set(x, 1, z, c("red_carpet"))
    for (cx, cz) in ((7, 10), (15, 10), (11, 11)):
        d.set(cx, 6, cz, CHAIN)
        d.set(cx, 5, cz, CHAIN)
        d.set(cx, 4, cz, LANTERN_H)
    for (x, z) in ((4, 7), (18, 7), (4, 16), (18, 16)):
        d.set(x, 1, z, c("potted_azalea_bush"))
    d.set(10, 1, 16, "minecraft:iron_door[facing=north,half=lower,hinge=left,open=false,powered=false]")
    d.set(10, 2, 16, "minecraft:iron_door[facing=north,half=upper,hinge=left,open=false,powered=false]")
    d.set(12, 1, 16, "minecraft:iron_door[facing=north,half=lower,hinge=right,open=false,powered=false]")
    d.set(12, 2, 16, "minecraft:iron_door[facing=north,half=upper,hinge=right,open=false,powered=false]")
    d.clear_box(4, 1, 7, 18, 6, 16)
    d.extra["queue"] = [11, 1, -2]
    d.extra["exit"] = [14, 1, -1]
    d.extra["anim"] = {"type": "stand", "pivot": [11.5, 35.4, 12.5], "item": "minecraft:nether_star", "scale": 3.0}
    return d.write()


# ====================================================================================== fountain

def design_fountain():
    d = Design("fountain", (13, 10, 13), (6, 1, 0))
    cx, cz = 6.5, 6.5
    for x, z, dd, a in disc_cells(d, cx, cz, 6.45):
        if dd < 5.2:
            d.set(x, 0, z, c("prismarine_bricks") if dd > 1.2 else PILLAR)
            if dd > 1.2:
                d.set(x, 1, z, WATER)
        else:
            d.set(x, 0, z, c("gold_block") if dd > 6.0 else c("smooth_quartz"))
            d.set(x, 1, z, c("gold_block") if sector(a, 30) % 3 == 0 else c("smooth_quartz"))
    for (x, z) in ((0, 0), (12, 0), (0, 12), (12, 12)):
        d.set(x, 0, z, c("smooth_quartz"))
        d.set(x, 1, z, c("potted_azalea_bush"))
    # centre column and the upper basin
    for x, z, dd, a in disc_cells(d, cx, cz, 2.7):
        if dd <= 1.2:
            d.fill(x, 1, z, x, 4, z, PILLAR)
        d.set(x, 2, z, c("smooth_quartz") if dd > 1.2 else PILLAR)
        if dd >= 1.75:
            d.set(x, 3, z, c("smooth_quartz") if sector(a, 45) % 2 else c("gold_block"))
        elif dd > 1.2:
            d.set(x, 3, z, WATER)
    d.set(6, 5, 6, c("gold_block"))
    jets = []
    for k in range(8):
        a = k * math.pi / 4
        jets.append([round(cx + math.cos(a) * 3.6, 2), 1.9, round(cz + math.sin(a) * 3.6, 2), 0.45])
    jets.append([cx, 6.0, cz, 0.8])
    d.extra["queue"] = [6, 1, -2]
    d.extra["exit"] = [9, 1, -1]
    d.extra["anim"] = {"type": "spin", "pivot": [cx, 6.3, cz], "model": "card", "scale": 0.75, "speed": 35,
                       "parts": [{"type": "jets", "points": jets}]}
    return d.write()


# ====================================================================================== trophy statue

def design_statue():
    d = Design("statue", (11, 24, 11), (5, 1, 0))
    cx, cz = 5.5, 5.5
    for x, z, dd, a in disc_cells(d, cx, cz, 5.45):
        d.set(x, 0, z, c("gold_block") if 4.6 < dd else (c("polished_andesite") if sector(a, 45) % 2 else c("smooth_quartz")))
    for (x, z) in ((0, 0), (10, 0), (0, 10), (10, 10)):
        lamp(d, x, z, c("smooth_quartz"))
    d.fill(1, 1, 1, 9, 1, 9, c("quartz_bricks"))
    d.fill(2, 2, 2, 8, 2, 8, c("chiseled_quartz_block"))
    d.fill(3, 3, 3, 7, 3, 7, c("gold_block"))
    d.fill(4, 3, 4, 6, 3, 6, c("chiseled_quartz_block"))
    for x in range(1, 10):
        for z in (1, 9):
            if x % 2:
                d.set(x, 2, z, LANTERN)
    profile = {4: 2.3, 5: 1.6, 6: 0.9, 7: 0.9, 8: 0.9, 9: 1.5, 10: 1.0, 11: 1.8, 12: 2.4, 13: 2.8, 14: 3.0, 15: 3.1, 16: 3.1, 17: 3.0, 18: 3.2}
    for y, r in profile.items():
        for x, z, dd, a in disc_cells(d, cx, cz, r + 0.01):
            hollow = y >= 15 and dd < r - 1.0
            if hollow:
                d.clear_box(x, y, z, x, y, z)
                continue
            s = c("gold_block")
            if y == 13 and sector(a, 30) % 2:
                s = c("yellow_concrete")
            if y in (9, 18):
                s = c("raw_gold_block")
            d.set(x, y, z, s)
    for sx in (1, 9):
        d.fill(sx, 13, 5, sx, 15, 5, c("gold_block"))
        d.set(sx + (1 if sx == 1 else -1), 12, 5, c("gold_block"))
        d.set(sx + (1 if sx == 1 else -1), 16, 5, c("gold_block"))
    d.extra["queue"] = [5, 1, -2]
    d.extra["exit"] = [8, 1, -1]
    d.extra["anim"] = {"type": "spin", "pivot": [cx, 15.6, cz], "model": "card", "scale": 1.2, "speed": 30}
    return d.write()


# ====================================================================================== topiary garden

SUITS = {
    "heart": [".#.#.", "#####", "#####", ".###.", "..#.."],
    "diamond": ["..#..", ".###.", "#####", ".###.", "..#.."],
    "club": ["..#..", ".###.", "#####", "#.#.#", "..#.."],
    "spade": ["..#..", ".###.", "#####", "##.##", "..#.."],
}


def design_garden():
    d = Design("garden", (17, 10, 17), (8, 1, 0))
    for x in range(17):
        for z in range(17):
            onpath = x in (7, 8, 9) or z in (7, 8, 9) or 5.5 <= math.hypot(x + 0.5 - 8.5, z + 0.5 - 8.5) <= 6.6
            d.set(x, 0, z, PATH if onpath else c("grass_block[snowy=false]"))
            if (x in (0, 16) or z in (0, 16)) and not (6 <= x <= 10 or 6 <= z <= 10):
                d.set(x, 1, z, LEAVES)
                d.set(x, 2, z, FLEAVES if (x + z) % 3 == 0 else LEAVES)
    flowers = {"heart": ("red_tulip", "poppy"), "diamond": ("orange_tulip", "torchflower"), "club": ("cornflower", "blue_orchid"),
               "spade": ("allium", "lily_of_the_valley")}
    for (name, ox, oz) in (("heart", 1, 1), ("diamond", 11, 1), ("club", 1, 11), ("spade", 11, 11)):
        main, edge = flowers[name]
        for j, row in enumerate(SUITS[name]):
            for i, ch in enumerate(row):
                d.set(ox + i, 1, oz + j, c(main) if ch == "#" else c(edge) if (i + j) % 2 else c("short_grass"))
    for (tx, tz) in ((5, 5), (11, 5), (5, 11), (11, 11)):
        d.set(tx, 1, tz, c("oak_log[axis=y]"))
        d.set(tx, 2, tz, c("oak_log[axis=y]"))
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                for dy in (3, 4):
                    if abs(dx) + abs(dz) + (dy - 3) <= 2:
                        d.set(tx + dx, dy, tz + dz, LEAVES)
        d.set(tx, 5, tz, FLEAVES)
    # gazebo
    for (px, pz) in ((6, 6), (10, 6), (6, 10), (10, 10)):
        d.fill(px, 1, pz, px, 4, pz, PILLAR)
    for x, z, dd, a in disc_cells(d, 8.5, 8.5, 3.3):
        d.set(x, 5, z, c("white_concrete") if dd > 2.4 else c("pink_concrete"))
        if dd <= 2.2:
            d.set(x, 6, z, c("pink_concrete") if dd > 1.2 else c("pink_terracotta"))
        if dd <= 1.0:
            d.set(x, 7, z, c("pink_concrete"))
    d.set(8, 8, 8, c("gold_block"))
    d.set(8, 9, 8, ROD)
    d.set(8, 4, 8, LANTERN_H)
    for (x, z, f) in ((7, 9, "north"), (9, 9, "north"), (7, 7, "south"), (9, 7, "south")):
        d.set(x, 1, z, stairs("birch", f))
    d.set(8, 1, 8, c("potted_flowering_azalea_bush"))
    for (lx, lz) in ((3, 8), (13, 8), (8, 13)):
        lamp(d, lx, lz)
    d.extra["queue"] = [8, 1, -2]
    d.extra["exit"] = [10, 1, -1]
    d.extra["anim"] = {"type": "none"}
    return d.write()


# ====================================================================================== themed-zone landmarks

def shard(d, base, tip, r0, mats, rnd):
    bx, by, bz = base
    tx, ty, tz = tip
    L = math.dist(base, tip)
    for x in range(d.W):
        for y in range(d.H):
            for z in range(d.D):
                p = (x + 0.5, y + 0.5, z + 0.5)
                vx, vy, vz = tx - bx, ty - by, tz - bz
                t = ((p[0] - bx) * vx + (p[1] - by) * vy + (p[2] - bz) * vz) / (L * L)
                if t < 0 or t > 1:
                    continue
                q = (bx + vx * t, by + vy * t, bz + vz * t)
                r = r0 * (1 - t) ** 0.8 + 0.25
                dist = math.dist(p, q)
                if dist <= r:
                    edge = dist > r - 0.7
                    m = mats[min(len(mats) - 1, int(t * len(mats)))]
                    d.set(x, y, z, c("tinted_glass") if edge and rnd.random() < 0.25 else c(m))


def design_zone_thrill():
    d = Design("zone_thrill", (11, 28, 11), (5, 1, 0))
    rnd = random.Random(9501)
    cx, cz = 5.5, 5.5
    for x, z, dd, a in disc_cells(d, cx, cz, 5.45):
        d.set(x, 0, z, c(rnd.choice(("tuff", "andesite", "calcite", "smooth_basalt"))))
        if dd < 4.2:
            d.set(x, 1, z, c(rnd.choice(("cobbled_deepslate", "tuff", "calcite", "smooth_basalt"))))
        if dd < 3.0:
            d.set(x, 2, z, c(rnd.choice(("calcite", "amethyst_block", "smooth_basalt"))))
    mats = ("amethyst_block", "amethyst_block", "purple_stained_glass", "magenta_stained_glass", "pink_stained_glass")
    shard(d, (5.5, 2, 5.5), (5.6, 25.5, 5.4), 2.2, mats, rnd)
    shard(d, (4.0, 2, 4.5), (1.6, 13, 3.0), 1.2, mats, rnd)
    shard(d, (7.2, 2, 6.8), (9.6, 15, 8.6), 1.3, mats, rnd)
    shard(d, (6.2, 2, 3.8), (7.8, 10, 1.6), 1.0, mats, rnd)
    shard(d, (4.0, 2, 7.0), (2.4, 9, 9.6), 0.9, mats, rnd)
    d.set(5, 26, 5, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    for (x, z) in ((2, 6), (8, 4), (3, 3), (8, 8), (6, 9), (2, 8)):
        if (x, 2, z) not in d.blocks:
            d.set(x, 2, z, "minecraft:amethyst_cluster[facing=up,waterlogged=false]")
    d.set(5, 3, 1, None)
    d.extra["queue"] = [5, 1, -2]
    d.extra["exit"] = [8, 1, -1]
    d.extra["anim"] = {"type": "orbit", "pivot": [cx, 13.5, cz], "radius": 4.4, "count": 5, "model": "shard", "holo": True, "always": True, "speed": 0.5,
                       "parts": [{"type": "orbit", "pivot": [cx, 21.0, cz], "radius": 2.8, "count": 3, "model": "shard", "holo": True, "always": True,
                                  "speed": -0.9, "scale": 0.7}]}
    return d.write()


def design_zone_spooky():
    d = Design("zone_spooky", (13, 15, 7), (6, 1, 0))
    rnd = random.Random(9601)
    for x in range(13):
        for z in range(7):
            d.set(x, 0, z, c("deepslate_tiles") if 5 <= x <= 7 else c(rnd.choice(("podzol", "coarse_dirt", "soul_soil", "podzol"))))
    # two twisted dead trees bending over the path into an arch
    for side in (-1, 1):
        bx = 6 + side * 4
        for y in range(1, 11):
            sway = int(round(math.sin(y * 0.7) * 0.8))
            x = bx + sway - (side * max(0, y - 6))
            d.set(x, y, 3, c("dark_oak_wood[axis=y]") if y % 3 else c("stripped_dark_oak_wood[axis=y]"))
            if y <= 2:
                d.set(x, y, 2, c("dark_oak_wood[axis=y]"))
                d.set(x + side, y, 3, c("dark_oak_wood[axis=y]"))
            if y == 7:
                d.set(x + side, y + 1, 3, c("dark_oak_log[axis=x]"))
                d.set(x + 2 * side, y + 2, 3, c("stripped_dark_oak_log[axis=y]"))
                d.set(x + 2 * side, y + 1, 4, c("cobweb"))
        d.set(bx, 1, 1, c("jack_o_lantern[facing=north]"))
        d.set(bx + side, 1, 5, c("carved_pumpkin[facing=north]"))
        d.set(bx + 2 * side, 1, 2, "minecraft:cobbled_deepslate_wall[up=true,waterlogged=false]")
        d.set(bx + 2 * side, 2, 2, SOUL)
    d.fill(5, 11, 3, 7, 11, 3, c("dark_oak_wood[axis=x]"))
    d.set(6, 12, 3, c("stripped_dark_oak_wood[axis=y]"))
    # the hanging sign board and soul lanterns on chains
    d.fill(4, 8, 2, 8, 9, 2, c("dark_oak_planks"))
    d.set(6, 9, 2, c("chiseled_deepslate"))
    d.set(6, 8, 2, c("carved_pumpkin[facing=north]"))
    d.set(4, 10, 2, CHAIN)
    d.set(8, 10, 2, CHAIN)
    for x in (5, 7):
        d.set(x, 10, 3, CHAIN)
        d.set(x, 9, 3, SOUL_H)
    for _ in range(8):
        x, z = rnd.randrange(0, 13), rnd.choice((0, 5, 6))
        if not 4 <= x <= 8 and (x, 1, z) not in d.blocks:
            d.set(x, 1, z, c(rnd.choice(("mossy_cobblestone_wall[up=true]", "dead_bush", "cobweb", "stone_brick_wall[up=true]"))))
    d.clear_box(5, 1, 0, 7, 7, 6)
    d.extra["queue"] = [6, 1, -2]
    d.extra["exit"] = [6, 1, 8]
    d.extra["anim"] = {"type": "orbit", "pivot": [6.5, 7.5, 3.5], "radius": 4.0, "count": 3, "model": "ghost", "always": True, "speed": 0.45,
                       "parts": [{"type": "orbit", "pivot": [6.5, 12.5, 3.5], "radius": 1.6, "count": 2, "model": "ghost", "always": True, "speed": -1.0, "scale": 0.6}]}
    return d.write()


def design_zone_splash():
    d = Design("zone_splash", (13, 26, 13), (6, 1, 0))
    rnd = random.Random(9701)
    cx, cz = 6.5, 6.5
    for x, z, dd, a in disc_cells(d, cx, cz, 6.45):
        d.set(x, 0, z, c("sand") if dd < 5.6 else c("smooth_sandstone"))
        if dd >= 5.6:
            d.set(x, 1, z, c(rnd.choice(("mossy_cobblestone", "stone", "cobblestone", "mossy_stone_bricks"))))
        elif dd < 3.1:
            d.set(x, 1, z, c(rnd.choice(("stone", "andesite", "mossy_cobblestone"))))
            d.set(x, 2, z, c("sand") if dd > 2.4 else c("smooth_stone"))
        else:
            d.set(x, 1, z, WATER)
            if rnd.random() < 0.12:
                d.set(x, 2, z, c("lily_pad"))
    for (x, z) in ((3, 9), (9, 3), (9, 9)):
        d.set(x, 3, z, c("sea_pickle[pickles=3,waterlogged=false]"))
    # the lighthouse: tapering red / white tower, a door, windows, the gallery, the lantern room and roof
    for y in range(3, 19):
        r = 2.2 - (y - 3) * 0.035
        for x, z, dd, a in disc_cells(d, cx, cz, r):
            band = ((y - 3) // 3) % 2
            s = c("red_concrete") if band else c("white_concrete")
            if dd < r - 1.0:
                s = None
            if s:
                d.set(x, y, z, s)
        if y in (8, 13):
            d.set(6, y, 4, c("glass"))
    d.set(6, 3, 4, "minecraft:spruce_door[facing=north,half=lower,hinge=left,open=false,powered=false]")
    d.set(6, 4, 4, "minecraft:spruce_door[facing=north,half=upper,hinge=left,open=false,powered=false]")
    for x, z, dd, a in disc_cells(d, cx, cz, 3.1):
        d.set(x, 19, z, c("polished_andesite") if dd > 1.5 else c("smooth_stone"))
        if 2.4 < dd <= 3.1:
            d.set(x, 20, z, "minecraft:iron_bars")
        if dd <= 1.6:
            for y in (20, 21, 22):
                d.set(x, y, z, c("glass") if dd > 0.8 else None)
            d.set(x, 23, z, c("red_concrete"))
    d.set(6, 21, 6, c("sea_lantern"))
    d.set(6, 20, 6, c("gold_block"))
    d.set(6, 22, 6, c("gold_block"))
    d.set(6, 24, 6, c("red_concrete"))
    d.set(6, 25, 6, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    d.extra["queue"] = [6, 1, -2]
    d.extra["exit"] = [9, 1, -1]
    d.extra["anim"] = {"type": "beam", "pivot": [cx, 21.5, cz], "length": 5.0}
    return d.write()


def design_zone_market():
    d = Design("zone_market", (9, 29, 9), (4, 1, 0))
    for x in range(9):
        for z in range(9):
            d.set(x, 0, z, c("bricks") if (x + z) % 2 else c("stone_bricks"))
    x0, x1, z0, z1 = 2, 6, 2, 6
    for y in range(1, 21):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                ex, ez = x in (x0, x1), z in (z0, z1)
                if not (ex or ez):
                    continue
                if ex and ez:
                    s = c("stone_bricks") if y % 4 else c("chiseled_stone_bricks")
                elif y % 5 == 0:
                    s = c("polished_andesite")
                else:
                    s = c("bricks")
                d.set(x, y, z, s)
    # arched doorways at the bottom and windows
    for (x, z) in ((4, z0), (4, z1), (x0, 4), (x1, 4)):
        d.set(x, 1, z, None)
        d.set(x, 2, z, None)
        d.clear_box(x, 1, z, x, 2, z)
    for y in (7, 11):
        for (x, z) in ((4, z0), (4, z1), (x0, 4), (x1, 4)):
            d.set(x, y, z, c("yellow_stained_glass"))
    d.clear_box(3, 1, 3, 5, 2, 5)
    d.set(4, 3, 4, LIGHT)
    # clock faces (the hands are drawn by the renderer): quartz ring, white face, gold hour marks
    faces = []
    for (fx, fz, axis, yaw) in ((4, z0, "z", 0), (4, z1, "z", 180), (x0, 4, "x", 90), (x1, 4, "x", -90)):
        for dy in (-1, 0, 1):
            for dh in (-1, 0, 1):
                x = fx + (dh if axis == "z" else 0)
                z = fz + (dh if axis == "x" else 0)
                d.set(x, 17 + dy, z, c("gold_block") if (dy == 0 or dh == 0) and not (dy == 0 and dh == 0) else c("white_concrete"))
        d.set(fx, 17, fz, c("smooth_quartz"))
        nx = (fx + 0.5) + (-0.53 if (axis == "x" and fx == x0) else 0.53 if axis == "x" else 0)
        nz = (fz + 0.5) + (-0.53 if (axis == "z" and fz == z0) else 0.53 if axis == "z" else 0)
        faces.append([round(nx, 3), 17.5, round(nz, 3), yaw])
    # belfry with a bell and the copper roof with a gold spire
    for y in (21, 22):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                if (x in (x0, x1)) and (z in (z0, z1)):
                    d.set(x, y, z, c("stone_bricks"))
    d.fill(x0, 23, z0, x1, 23, z1, c("polished_andesite"))
    d.set(4, 22, 4, "minecraft:bell[attachment=ceiling,facing=north,powered=false]")
    for i, y in enumerate(range(24, 27)):
        for x in range(x0 + i, x1 + 1 - i):
            for z in range(z0 + i, z1 + 1 - i):
                d.set(x, y, z, c("waxed_oxidized_cut_copper"))
    d.set(4, 27, 4, c("gold_block"))
    d.set(4, 28, 4, "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]")
    for (x, z, f) in ((0, 3, "east"), (0, 5, "east"), (8, 3, "west"), (8, 5, "west")):
        d.set(x, 1, z, stairs("spruce", f))
    for (x, z) in ((0, 0), (8, 0), (0, 8), (8, 8)):
        lamp(d, x, z)
    d.extra["queue"] = [4, 1, -2]
    d.extra["exit"] = [7, 1, -1]
    d.extra["anim"] = {"type": "clock", "faces": faces, "scale": 1.6}
    return d.write()


# ====================================================================================== textures

PICTO_NEW = {
    "drop": ["....##......", "...####.....", "....##......", "....##......", "..+.##.+....", "..+.##.+....", ".+++##+++...",
             "..+.##.+....", "....##......", "....##......", "...####.....", "..######...."],
    "haunted": ["...######...", "..########..", ".##..##..##.", ".##..##..##.", ".##########.", ".####++####.", ".###.++.###.",
                ".##########.", ".##########.", ".#.##.##.#..", "............", "............"],
    "water": ["............", "....##......", "...####.....", "..##..##....", ".##....##...", "............", "+..+..+..+..",
              ".++.++.++.++", "............", "+..+..+..+..", ".++.++.++.++", "............"],
    "arcade": ["....++......", "...++++.....", "....++......", ".....#......", ".....#......", "..########..", ".##########.",
               ".#+##+#####.", ".##########.", ".##########.", "..########..", "............"],
    "foodcourt": ["............", ".#.#.#...+..", ".#.#.#..+++.", ".#.#.#..+++.", ".#####..+++.", "..###...+++.", "...#.....+..",
                  "...#.....+..", "...#.....+..", "...#.....+..", "...#.....+..", "............"],
    "giftshop": ["..++....++..", "...++..++...", "....++++....", ".##########.", ".####++####.", ".####++####.", ".++++++++++.",
                 ".####++####.", ".####++####.", ".####++####.", ".##########.", "............"],
    "hotel": ["............", "..########..", "..#+#+#+#...", "..########..", "..#+#+#+#...", "..########..", "..#+#+#+#...",
              "..########..", "..#+#..#+#..", "..##....##..", "############", "............"],
    "fountain": ["...+...+....", "..+.+.+.+...", ".+...#...+..", ".....#......", "...#####....", ".....#......", ".....#......",
                 ".+++++++++..", "#+++++++++#.", "###########.", ".#########..", "............"],
    "statue": ["............", ".#########..", "#.#######.#.", "#.#######.#.", ".#.#####.#..", "...#####....", "....###.....",
               ".....#......", ".....#......", "....###.....", "..+++++++...", "..+++++++..."],
    "garden": ["....#.......", "...#+#......", "....#..#....", "..#...#+#...", ".#+#...#....", "..#..+......", "....+.+.....",
               "...+...+....", "..+..+..+...", ".+++++++++..", "############", "............"],
    "zone_thrill": [".....#......", "....###.....", "....#+#.....", "...##+##....", "...#+++#.#..", "..##+++###..", "..#+++++#...",
                    ".##+++++##..", ".#+++++++#..", "##########..", "############", "............"],
    "zone_spooky": ["............", "....####....", "..###++###..", ".##########.", ".#++####++#.", ".##########.", ".###+##+###.",
                    ".####++####.", "..###++###..", "...######...", "............", "............"],
    "zone_splash": ["....++......", "....##......", "...#..#.....", "...####.....", "...#++#.....", "...####.....", "...#++#.....",
                    "...####.....", "..######....", "+..+..+..+..", ".++.++.++.++", "............"],
    "zone_market": ["....####....", "..##....##..", ".#...#....#.", "#....#.....#", "#....#.....#", "#....###...#", "#..........#",
                    "#..........#", ".#........#.", "..##....##..", "....####....", "............"],
}
SIGN_COL_NEW = {"drop": ((255, 214, 92), (255, 120, 220)), "haunted": ((210, 240, 255), (120, 60, 160)),
                "water": ((110, 220, 255), (255, 255, 255)), "arcade": ((255, 110, 230), (255, 214, 92)),
                "foodcourt": ((255, 255, 255), (255, 170, 90)), "giftshop": ((255, 110, 200), (255, 214, 92)),
                "hotel": ((255, 255, 255), (255, 214, 92)), "fountain": ((110, 220, 255), (200, 240, 255)),
                "statue": ((255, 214, 92), (255, 255, 255)), "garden": ((255, 150, 200), (120, 230, 120)),
                "zone_thrill": ((210, 140, 255), (255, 200, 255)), "zone_spooky": ((255, 150, 40), (40, 20, 40)),
                "zone_splash": ((255, 90, 90), (110, 220, 255)), "zone_market": ((255, 240, 210), (60, 40, 30))}

A = B.A


def tex_new():
    Img, write_png, mix, shade, noise_img = B.Img, B.write_png, B.mix, B.shade, B.noise_img
    # ghost card: pale, with eyes and a ragged bottom (transparent notches)
    img = Img(16, 16)
    for y in range(16):
        for x in range(2, 14):
            col = mix((236, 246, 255), (176, 206, 240), y / 15)
            img.set(x, y, col, 255)
        if y >= 13:
            for x in range(2, 14):
                if (x + y) % 3 == 0:
                    img.set(x, y, (0, 0, 0), 0)
    for (x, y) in ((5, 5), (6, 5), (9, 5), (10, 5), (5, 6), (6, 6), (9, 6), (10, 6)):
        img.set(x, y, (30, 26, 52))
    for x in range(6, 10):
        img.set(x, 9, (60, 50, 90))
    img.set(7, 10, (60, 50, 90))
    img.set(8, 10, (60, 50, 90))
    write_png(A / "textures" / "block" / "park_ghost.png", img)
    # coffin cart wood with purple trim
    img = noise_img((70, 44, 30), 9801, 0.08)
    for y in range(16):
        for x in range(16):
            if x in (0, 15) or y in (0, 15):
                img.set(x, y, (120, 56, 160))
            elif y % 5 == 0:
                img.set(x, y, shade(img.get(x, y), 0.75))
    for (x, y) in ((7, 4), (8, 4), (7, 5), (8, 5), (6, 5), (9, 5), (7, 6), (8, 6), (7, 7), (8, 7), (7, 8), (8, 8)):
        img.set(x, y, (236, 190, 62))
    write_png(A / "textures" / "block" / "park_coffin.png", img)
    # flume boat: teal hull with a booster stripe and rivets
    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            img.set(x, y, mix((30, 150, 170), (20, 96, 120), y / 15))
            if 5 <= y <= 7:
                img.set(x, y, (255, 214, 92) if x % 4 else (255, 255, 255))
            if y in (0, 15):
                img.set(x, y, (210, 214, 224))
            if y == 12 and x % 3 == 1:
                img.set(x, y, (200, 206, 216))
    write_png(A / "textures" / "block" / "park_boat.png", img)
    # arcade token: gold with a star and a rim
    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            dd = math.hypot(x - 7.5, y - 7.5)
            col = (255, 226, 120) if dd < 5.5 else (214, 160, 40) if dd < 7.0 else (180, 130, 30)
            img.set(x, y, col)
    for (x, y) in ((7, 3), (8, 3), (7, 4), (8, 4), (4, 6), (5, 6), (6, 6), (7, 6), (8, 6), (9, 6), (10, 6), (11, 6), (5, 7), (6, 7), (7, 7),
                   (8, 7), (9, 7), (10, 7), (6, 8), (7, 8), (8, 8), (9, 8), (5, 9), (6, 9), (9, 9), (10, 9), (5, 10), (10, 10)):
        img.set(x, y, (255, 250, 220))
    write_png(A / "textures" / "block" / "park_token.png", img)
    # lighthouse beam (warm light, brighter in the middle)
    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            dd = abs(x - 7.5) / 8 + abs(y - 7.5) / 16
            img.set(x, y, mix((255, 252, 230), (255, 214, 120), dd))
    write_png(A / "textures" / "block" / "park_beam.png", img)
    # clock hands: black with a gold edge
    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            img.set(x, y, (24, 22, 30) if 3 <= x <= 12 else (236, 190, 62))
    write_png(A / "textures" / "block" / "park_clock_hand.png", img)
    # drop seat padding: magenta quilted with a gold seam
    img = Img(16, 16)
    for y in range(16):
        for x in range(16):
            col = (200, 40, 150) if ((x // 4) + (y // 4)) % 2 else (230, 70, 180)
            if x % 4 == 0 or y % 4 == 0:
                col = shade(col, 0.78)
            img.set(x, y, col)
    for x in range(16):
        img.set(x, 15, (236, 190, 62))
    write_png(A / "textures" / "block" / "park_seat.png", img)
    # booth sign pictograms of the new kinds (same style as part 1)
    for k in NEW_KINDS:
        img = Img(16, 16)
        for y in range(16):
            for x in range(16):
                img.set(x, y, mix((86, 40, 150), (40, 20, 88), y / 15))
                if x in (0, 15) or y in (0, 15):
                    img.set(x, y, (236, 190, 62))
        main, acc = SIGN_COL_NEW[k]
        for j, row in enumerate(PICTO_NEW[k]):
            for i, ch in enumerate(row):
                if ch == "#":
                    img.set(2 + i, 2 + j, main)
                elif ch == "+":
                    img.set(2 + i, 2 + j, acc)
        write_png(A / "textures" / "block" / f"park_sign_{k}.png", img)


# ====================================================================================== models

def new_part_models():
    box, model, tex, ALL = B.box, B.model, B.tex, B.ALL
    # drop seat bench: origin bottom centre, facing outward (+z); back plate against the tower, seat, harness bars
    t = {"s": tex("park_seat"), "m": tex("park_metal"), "o": tex("park_gold"), "p": tex("park_pack_1")}
    els = [box([0, 0, 0], [16, 22, 2.5], "p"), box([1, 6, 2.5], [15, 8.5, 12], "s"), box([1, 8.5, 2.5], [15, 20, 4.5], "s"),
           box([0, 0, 2.5], [1.5, 10, 12], "m"), box([14.5, 0, 2.5], [16, 10, 12], "m"), box([1, 1, 10], [15, 2.5, 13], "m"),
           box([2, 17, 4.5], [3.5, 19, 9], "o"), box([12.5, 17, 4.5], [14, 19, 9], "o"), box([2, 10, 8], [14, 11.5, 9.5], "o")]
    model("park/drop_seat", t, els)
    # ghost card: tinted pale card with a ragged bottom; origin bottom centre
    t = {"h": tex("park_ghost")}
    els = [box([2, 0, 7.4], [14, 18, 8.6], "h", ("north", "south"), uv={"north": [0, 0, 16, 16], "south": [0, 0, 16, 16]}),
           box([2, 18, 7.6], [14, 19.5, 8.4], "h", ("north", "south", "up"), uv={"north": [2, 0, 14, 1], "south": [2, 0, 14, 1], "up": [2, 0, 14, 1]})]
    model("park/ghost_card", t, els)
    # coffin cart: origin bottom centre, front +z
    t = {"w": tex("park_coffin"), "m": tex("park_metal"), "o": tex("park_gold")}
    els = [box([2, 0, 1], [14, 2, 15], "m"), box([1, 2, 0], [15, 9, 16], "w"), box([2, 9, 11], [14, 13, 16], "w"),
           box([0, 0.5, 2], [1, 2.5, 4], "o"), box([15, 0.5, 2], [16, 2.5, 4], "o"), box([0, 0.5, 12], [1, 2.5, 14], "o"),
           box([15, 0.5, 12], [16, 2.5, 14], "o"), box([3, 9, 6], [13, 10, 7], "o")]
    model("park/haunted_cart", t, els)
    # flume boat: a hollow hull with a raised bow and stern; origin bottom centre, front +z
    t = {"b": tex("park_boat"), "m": tex("park_metal"), "o": tex("park_gold"), "c": tex("park_card_back")}
    els = [box([1, 0, -4], [15, 2, 20], "b"), box([0, 2, -4], [2, 8, 20], "b"), box([14, 2, -4], [16, 8, 20], "b"),
           box([2, 2, -4], [14, 10, -2], "b"), box([2, 2, 18], [14, 11, 20], "b"), box([2, 2, -2], [14, 3, 18], "m"),
           box([4, 3, 6], [12, 6, 8], "c"), box([4, 3, 13], [12, 6, 15], "c"), box([1.5, 8, -4], [14.5, 9, 20], "o", ("up",))]
    model("park/flume_boat", t, els)
    # arcade token: a thick octagonal coin (24 px wide) standing up, centred on (8, 0, 8)
    t = {"g": tex("park_token"), "o": tex("park_gold")}
    els = [box([-4, 4, 6.5], [20, 20, 9.5], "g", ("north", "south"), uv={"north": [0, 0, 16, 16], "south": [0, 0, 16, 16]}),
           box([-4, 4, 6.5], [20, 20, 9.5], "o", ("east", "west", "up", "down")),
           box([0, 0, 6.6], [16, 24, 9.4], "g", ("north", "south"), uv={"north": [0, 0, 16, 16], "south": [0, 0, 16, 16]}),
           box([0, 0, 6.6], [16, 24, 9.4], "o", ("east", "west", "up", "down"))]
    model("park/arcade_token", t, els)
    # lighthouse beam: from the pivot outward along +z, widening (scaled along z by the renderer)
    t = {"l": tex("park_beam")}
    els = [box([6.5, 6.5, 0], [9.5, 9.5, 6], "l", emissive=True), box([5.5, 5.5, 6], [10.5, 10.5, 12], "l", emissive=True),
           box([4.5, 4.5, 12], [11.5, 11.5, 16], "l", emissive=True)]
    model("park/lighthouse_beam", t, els)
    # clock hands: pivot at (8, 8, 8), pointing up (+y), lying flat on the face (in front of it, toward -z)
    t = {"k": tex("park_clock_hand")}
    model("park/clock_hour", t, [box([7.1, 7, 7.2], [8.9, 16, 7.9], "k"), box([6.8, 6.8, 7.0], [9.2, 9.2, 7.2], "k")])
    model("park/clock_minute", t, [box([7.4, 7.2, 6.4], [8.6, 21, 7.1], "k")])
    # prism shard: a tall crystal (holo foil, tinted) with tips; origin bottom centre
    t = {"h": tex("park_holo")}
    rot = {"origin": [8, 8, 8], "axis": "y", "angle": 45}
    els = [box([6, 4, 6], [10, 20, 10], "h", rot=rot), box([6.8, 1, 6.8], [9.2, 4, 9.2], "h", rot=rot),
           box([6.8, 20, 6.8], [9.2, 23, 9.2], "h", rot=rot), box([7.4, 23, 7.4], [8.6, 25, 8.6], "h", rot=rot)]
    model("park/prism_shard", t, els)


def main():
    stats = {}
    for f in (design_drop, design_haunted, design_water, design_arcade, design_foodcourt, design_giftshop, design_hotel,
              design_fountain, design_statue, design_garden, design_zone_thrill, design_zone_spooky, design_zone_splash, design_zone_market):
        stats[f.__name__[7:]] = f()
    tex_new()
    # booth models / blockstates / item models of the new kinds (part 1's generator, with its kind list swapped)
    B.KINDS = NEW_KINDS
    B.booth_models()
    new_part_models()
    for k, (b, m) in stats.items():
        print(f"  {k:12s} {b:5d} blocks, {m:4d} moving")
    print("park expansion assets ok")


if __name__ == "__main__":
    main()
