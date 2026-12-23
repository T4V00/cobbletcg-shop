#!/usr/bin/env python3
"""
1.9.0 (Phase 5b), decoration v2 (2.1.x): the 15 TCG Gym buildings (design JSON v2, kind "gym") and their worldgen data.

Writes (all original, generated here):
  data/tcgshop/tcgshop_gym/gym_<type>.json + index.json       15 themed arenas, one per leader type
  data/tcgshop/worldgen/structure/tcg_gym_<type>.json         type tcgshop:tcg_gym with "leader": "<type>"
  data/tcgshop/worldgen/structure_set/tcg_gyms.json           random_spread 40/16, salt 963201457, 15 x weight 1
  data/tcgshop/tags/worldgen/structure/tcg_gyms.json          the 15 structures (gym map locate)
  data/tcgshop/tags/worldgen/biome/has_structure/tcg_gym.json land biomes

Design frame (phase5_contract.md, ParkDesign convention): authored facing SOUTH, +z goes from the street into the
building, the door wall is at z = 0; y = 0 is the solid sub-floor (every cell but the anchor), entities stand at y = 1;
"clear" cells become air. Markers: leader = 1, trainer = 2..3, table >= 1 (a tcgshop:play_table at that pos, the first
is the arena), door >= 1.

Shared hall layout (every gym; 3-trainer gyms are 23 x 12 x 25, 2-trainer gyms 21 x 12 x 23, flying 23 x 12 x 25):
  shell       layered walls (wainscot, trim bands, windows between pillars, upper wall), inner pillars with lamps,
              cross beams + two long beams under the ceiling, coffer lamps / skylight in the ceiling, a framed door
  path        a carpet runner from the door to the stage over hidden lamps, trimmed edges
  trainers    5 x 5 inlaid pads (lamp inlays, lamp posts, plants) along the path: left, right, (left again)
  showpieces  the unused pad spots get a themed sculpture (geode, volcano, balloon, fountain, Pokeball...)
  stage       9 x 7 raised arena at the back: footlights, stairs, duel ring, the arena table, the leader in front of
              a throne, braziers, a 9 x 9 type emblem on the back wall flanked by light columns and banners
  spectators  3-row bleachers on both sides of the stage
  foyer       two type statues and planters by the door; theme decor along the side walls
  lighting    every walkable cell is checked with a block-light simulation; dark spots get an invisible
              minecraft:light block (level 15) so the whole hall reads bright on camera

Checks done here (the shared tools/validate_designs.py checks them again): bounds 15..25 x 8..14 x 15..25, markers,
y = 0 solid, every block 6-connected to y = 0, door -> every trainer table -> arena walkable, block light, palette ids
present in the 1.21.1 client jar when it is found.

Usage:  python -I -X utf8 tools/gen_tcg_gyms.py      (standard library only; idempotent)
"""
import json
import zipfile
from collections import deque
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
DATA = PROJECT / "common" / "src" / "main" / "resources" / "data" / "tcgshop"
OUT = DATA / "tcgshop_gym"
CLIENT_JARS = [Path.home() / ".gradle" / "caches" / "neoformruntime" / "artifacts" / "minecraft_1.21.1_client.jar"]

TYPES = ["dark", "ice", "dragon", "psychic", "water", "ghost", "normal", "steel", "fairy", "bug", "flying", "fire", "poison",
         "electric", "fighting"]

M = "minecraft:"
BIG, SMALL = (23, 12, 25), (21, 12, 23)
LIGHT_TARGET = 12  # minimum block light wanted on every walkable cell (feet level)


def mc(*names):
    return [M + n for n in names]


# --------------------------------------------------------------------------------------------- themes
# size, trainers (fixed per type: the Java side reads the trainer markers), foundation
# floor/floor2/pattern       hall floor
# path/edge                  carpet runner + its border (y = 0)
# pad/pad_edge               trainer pad inlay
# lamp                       the visible light block of the theme (pillars, inlays, footlights, chandeliers)
# base/wall/trim/pillar/window/ceil/beam    the shell; mix = (block, every-nth) sprinkled into the wall
# sky                        skylight glass in the centre coffer (None = solid ceiling)
# hang                       hanging light under the chandeliers; post/post_top the lamp posts
# stage/rim/ring             the arena stage; seat = stairs id (bleachers, throne, slabs derive from it)
# banner                     (main, tip) wool of the hanging banners; pots: potted plants
# emblem                     symbol + palette of the back-wall badge
# statue                     column from y = 1 (pedestal first); brazier: column from the stage top; strip: list of
#                            columns cycled along the side walls ("{in}"/"{out}" = facing into the room / to the wall)
THEMES = {
    "bug": dict(size=BIG, trainers=3, foundation=M + "mossy_stone_bricks",
                floor=M + "moss_block", floor2=M + "oak_planks", pattern="checker",
                path=M + "yellow_carpet", edge=M + "honeycomb_block", pad=M + "rooted_dirt", pad_edge=M + "stripped_oak_wood[axis=y]",
                lamp=M + "verdant_froglight", base=M + "mossy_stone_bricks", wall=M + "glass", trim=M + "stripped_oak_log",
                pillar=M + "oak_log", window=M + "lime_stained_glass", ceil=M + "glass", beam=M + "oak_log", sky=M + "glass",
                hang=M + "lantern[hanging=true]", post=M + "oak_fence", post_top=M + "lantern[hanging=false]",
                stage=M + "moss_block", rim=M + "stripped_oak_wood[axis=y]", ring=M + "honeycomb_block", seat=M + "oak_stairs",
                riser=M + "oak_planks", banner=(M + "lime_wool", M + "yellow_wool"),
                pots=mc("potted_fern", "potted_flowering_azalea_bush", "potted_azalea_bush"),
                emblem=dict(sym="bug", fill=M + "lime_concrete", rim=M + "green_concrete", **{"#": M + "red_concrete", "*": M + "black_concrete"}),
                statue=mc("mossy_stone_bricks", "oak_log[axis=y]", "flowering_azalea_leaves[persistent=true]", "azalea_leaves[persistent=true]"),
                brazier=mc("honeycomb_block", "verdant_froglight"),
                strip=[mc("moss_block", "azalea"), mc("moss_block", "fern"), mc("honeycomb_block", "potted_flowering_azalea_bush"),
                       mc("moss_block", "flowering_azalea")]),
    "dark": dict(size=SMALL, trainers=2, foundation=M + "polished_blackstone_bricks",
                 floor=M + "polished_blackstone_bricks", floor2=M + "polished_blackstone", pattern="grid",
                 path=M + "purple_carpet", edge=M + "crying_obsidian", pad=M + "black_concrete", pad_edge=M + "purple_terracotta",
                 lamp=M + "pearlescent_froglight", base=M + "polished_blackstone_bricks", wall=M + "deepslate_tiles",
                 trim=M + "polished_blackstone", pillar=M + "polished_basalt", window=M + "purple_stained_glass",
                 ceil=M + "polished_deepslate", beam=M + "polished_basalt", sky=None,
                 hang=M + "soul_lantern[hanging=true]", post=M + "polished_blackstone_wall", post_top=M + "soul_lantern[hanging=false]",
                 stage=M + "polished_blackstone", rim=M + "polished_blackstone_bricks", ring=M + "amethyst_block",
                 seat=M + "polished_blackstone_brick_stairs", riser=M + "polished_blackstone", banner=(M + "purple_wool", M + "black_wool"),
                 pots=mc("potted_wither_rose", "potted_crimson_fungus", "potted_dead_bush"),
                 emblem=dict(sym="dark", fill=M + "black_concrete", rim=M + "purple_concrete", **{"#": M + "pearlescent_froglight", "+": M + "sea_lantern"}),
                 statue=mc("polished_blackstone_bricks", "obsidian", "crying_obsidian", "amethyst_cluster[facing=up]"),
                 brazier=mc("crying_obsidian", "amethyst_cluster[facing=up]"),
                 strip=[mc("obsidian", "amethyst_cluster[facing=up]"), mc("polished_blackstone_bricks", "soul_lantern[hanging=false]"),
                        mc("crying_obsidian")]),
    "dragon": dict(size=BIG, trainers=3, foundation=M + "deepslate_bricks",
                   floor=M + "polished_deepslate", floor2=M + "purpur_block", pattern="diamond",
                   path=M + "red_carpet", edge=M + "gold_block", pad=M + "dark_prismarine", pad_edge=M + "purpur_block",
                   lamp=M + "shroomlight", base=M + "deepslate_bricks", wall=M + "deepslate_tiles", trim=M + "purpur_block",
                   pillar=M + "purpur_pillar", window=M + "purple_stained_glass", ceil=M + "deepslate_tiles", beam=M + "polished_basalt",
                   sky=None, hang=M + "lantern[hanging=true]", post=M + "deepslate_tile_wall", post_top=M + "lantern[hanging=false]",
                   stage=M + "purpur_block", rim=M + "polished_blackstone_bricks", ring=M + "gold_block", seat=M + "purpur_stairs",
                   riser=M + "deepslate_bricks", banner=(M + "purple_wool", M + "orange_wool"),
                   pots=mc("potted_dead_bush", "potted_crimson_fungus"),
                   emblem=dict(sym="dragon", fill=M + "purple_concrete", rim=M + "gold_block", **{"#": M + "shroomlight"}),
                   statue=mc("polished_blackstone_bricks", "obsidian", "purpur_pillar[axis=y]", "end_rod[facing=up]"),
                   brazier=mc("obsidian", "lava_cauldron"),
                   strip=[mc("obsidian", "end_rod[facing=up]"), mc("purpur_pillar[axis=y]", "purpur_pillar[axis=y]"), mc("crying_obsidian")]),
    "electric": dict(size=BIG, trainers=3, foundation=M + "polished_deepslate",
                     floor=M + "gray_concrete", floor2=M + "light_gray_concrete", pattern="grid",
                     path=M + "yellow_carpet", edge="hazard", pad=M + "waxed_cut_copper", pad_edge="hazard",
                     lamp=M + "ochre_froglight", base=M + "polished_deepslate", wall=M + "gray_concrete", trim=M + "waxed_cut_copper",
                     pillar=M + "waxed_copper_block", window=M + "yellow_stained_glass", ceil=M + "polished_deepslate",
                     beam=M + "waxed_copper_grate", sky=None, hang=M + "end_rod[facing=down]", post=M + "polished_deepslate_wall",
                     post_top=M + "waxed_copper_bulb[lit=true]", stage=M + "gray_concrete", rim="hazard", ring=M + "yellow_concrete",
                     seat=M + "polished_deepslate_stairs", riser=M + "polished_deepslate", banner=(M + "yellow_wool", M + "black_wool"),
                     pots=mc("potted_dead_bush"),
                     emblem=dict(sym="electric", fill=M + "black_concrete", rim=M + "yellow_concrete", **{"#": M + "ochre_froglight"}),
                     statue=mc("polished_deepslate", "waxed_copper_grate", "waxed_cut_copper", "lightning_rod[facing=up]"),
                     brazier=mc("waxed_copper_block", "lightning_rod[facing=up]"),
                     strip=[mc("polished_deepslate", "waxed_copper_grate", "lightning_rod[facing=up]"), mc("yellow_concrete"),
                            mc("waxed_copper_bulb[lit=true]"), mc("black_concrete")]),
    "fairy": dict(size=SMALL, trainers=2, foundation=M + "mossy_stone_bricks",
                  floor=M + "smooth_quartz", floor2=M + "pink_concrete", pattern="diamond",
                  path=M + "pink_carpet", edge=M + "cherry_planks", pad=M + "pink_terracotta", pad_edge=M + "quartz_bricks",
                  lamp=M + "pearlescent_froglight", base=M + "quartz_bricks", wall=M + "smooth_quartz", trim=M + "pink_concrete",
                  pillar=M + "cherry_log", window=M + "pink_stained_glass", ceil=M + "smooth_quartz", beam=M + "stripped_cherry_log",
                  sky=M + "white_stained_glass", hang=M + "lantern[hanging=true]", post=M + "cherry_fence",
                  post_top=M + "lantern[hanging=false]", stage=M + "cherry_planks", rim=M + "quartz_bricks", ring=M + "pink_concrete",
                  seat=M + "cherry_stairs", riser=M + "cherry_planks", banner=(M + "pink_wool", M + "white_wool"),
                  pots=mc("potted_pink_tulip", "potted_allium", "potted_cherry_sapling", "potted_lily_of_the_valley"),
                  emblem=dict(sym="fairy", fill=M + "white_concrete", rim=M + "pink_concrete", **{"#": M + "magenta_concrete", "+": M + "pearlescent_froglight"}),
                  statue=mc("quartz_bricks", "cherry_log[axis=y]", "cherry_leaves[persistent=true]", "cherry_leaves[persistent=true]"),
                  brazier=mc("amethyst_block", "amethyst_cluster[facing=up]"),
                  strip=[mc("moss_block", "rose_bush[half=lower]", "rose_bush[half=upper]"), mc("moss_block", "lilac[half=lower]", "lilac[half=upper]"),
                         mc("cherry_leaves[persistent=true]"), mc("moss_block", "peony[half=lower]", "peony[half=upper]")]),
    "fighting": dict(size=SMALL, trainers=2, foundation=M + "tuff_bricks",
                     floor=M + "hay_block[axis=x]", floor2=M + "stripped_spruce_log[axis=z]", pattern="tatami",
                     path=M + "red_carpet", edge=M + "stripped_dark_oak_log[axis=z]", pad=M + "bamboo_mosaic", pad_edge=M + "dark_oak_planks",
                     lamp=M + "ochre_froglight", base=M + "stripped_spruce_log", wall=M + "white_terracotta", trim=M + "dark_oak_planks",
                     pillar=M + "dark_oak_log", window=M + "white_stained_glass", ceil=M + "spruce_planks", beam=M + "dark_oak_log", sky=None,
                     hang=M + "lantern[hanging=true]", post=M + "dark_oak_fence", post_top=M + "lantern[hanging=false]",
                     stage=M + "bamboo_mosaic", rim=M + "dark_oak_planks", ring=M + "red_wool", seat=M + "spruce_stairs",
                     riser=M + "spruce_planks", banner=(M + "red_wool", M + "white_wool"), rail=M + "dark_oak_fence",
                     pots=mc("potted_bamboo", "potted_spruce_sapling"),
                     emblem=dict(sym="fighting", fill=M + "white_concrete", rim=M + "red_concrete", **{"#": M + "red_concrete", "*": M + "black_concrete"}),
                     statue=mc("spruce_planks", "spruce_fence", "hay_block[axis=y]", "carved_pumpkin[facing=north]"),
                     brazier=mc("dark_oak_fence", "lantern[hanging=false]"),
                     strip=[mc("hay_block[axis=y]", "hay_block[axis=y]"), mc("target"),
                            mc("spruce_fence", "hay_block[axis=y]", "carved_pumpkin[facing={in}]"), mc("spruce_planks", "potted_bamboo")]),
    "fire": dict(size=BIG, trainers=3, foundation=M + "nether_bricks",
                 floor=M + "polished_blackstone_bricks", floor2=M + "nether_bricks", pattern="grid",
                 path=M + "orange_carpet", edge=M + "red_nether_bricks", pad=M + "red_nether_bricks", pad_edge=M + "polished_blackstone",
                 lamp=M + "shroomlight", base=M + "polished_blackstone_bricks", wall=M + "red_nether_bricks", trim=M + "polished_blackstone",
                 pillar=M + "polished_basalt", window=M + "orange_stained_glass", ceil=M + "nether_bricks", beam=M + "crimson_stem", sky=None,
                 hang=M + "lantern[hanging=true]", post=M + "nether_brick_fence", post_top=M + "lantern[hanging=false]",
                 stage=M + "polished_blackstone", rim=M + "red_nether_bricks", ring=M + "gilded_blackstone",
                 seat=M + "red_nether_brick_stairs", riser=M + "nether_bricks", banner=(M + "red_wool", M + "orange_wool"),
                 pots=mc("potted_crimson_fungus", "potted_dead_bush"),
                 emblem=dict(sym="fire", fill=M + "black_concrete", rim=M + "red_concrete",
                             **{"#": M + "orange_concrete", "*": M + "yellow_concrete", "+": M + "shroomlight"}),
                 statue=mc("polished_blackstone_bricks", "magma_block", "lava_cauldron"),
                 brazier=mc("polished_blackstone_bricks", "lava_cauldron"),
                 # 2.2.1: magma under the brick cap (its top was a reachable hot plate via the 1-high blackstone)
                 strip=[mc("magma_block", "polished_blackstone_bricks"), mc("blackstone"), mc("gilded_blackstone")]),
    "flying": dict(size=BIG, trainers=2, foundation=M + "stone_bricks",
                   floor=M + "white_concrete", floor2=M + "light_blue_concrete", pattern="waves",
                   path=M + "light_blue_carpet", edge=M + "light_blue_terracotta", pad=M + "light_blue_concrete", pad_edge=M + "birch_planks",
                   lamp=M + "sea_lantern", base=M + "birch_planks", wall=M + "white_concrete", trim=M + "stripped_birch_log",
                   pillar=M + "birch_log", window=M + "glass", ceil=M + "white_concrete", beam=M + "stripped_birch_log",
                   sky=M + "light_blue_stained_glass", hang=M + "lantern[hanging=true]", post=M + "birch_fence",
                   post_top=M + "lantern[hanging=false]", stage=M + "white_concrete", rim=M + "light_blue_concrete", ring=M + "white_wool",
                   seat=M + "birch_stairs", riser=M + "birch_planks", banner=(M + "light_blue_wool", M + "white_wool"),
                   pots=mc("potted_azure_bluet", "potted_oxeye_daisy", "potted_birch_sapling"),
                   emblem=dict(sym="flying", fill=M + "light_blue_concrete", rim=M + "white_concrete", **{"#": M + "white_wool"}),
                   statue=mc("quartz_bricks", "birch_fence", "birch_fence", "white_wool"),
                   brazier=mc("quartz_pillar[axis=y]", "sea_lantern"),
                   strip=[mc("birch_stairs[facing={out},half=bottom,shape=straight]"), mc("birch_stairs[facing={out},half=bottom,shape=straight]"),
                          mc("birch_planks", "potted_azure_bluet")]),
    "ghost": dict(size=SMALL, trainers=2, foundation=M + "cobblestone",
                  floor=M + "dark_oak_planks", floor2=M + "polished_deepslate", pattern="checker",
                  path=M + "purple_carpet", edge=M + "polished_deepslate", pad=M + "deepslate_tiles", pad_edge=M + "dark_oak_planks",
                  lamp=M + "pearlescent_froglight", base=M + "dark_oak_planks", wall=M + "deepslate_bricks",
                  mix=(M + "cracked_deepslate_bricks", 4), trim=M + "polished_deepslate", pillar=M + "dark_oak_log",
                  window=M + "purple_stained_glass", ceil=M + "dark_oak_planks", beam=M + "dark_oak_log", sky=None,
                  hang=M + "soul_lantern[hanging=true]", post=M + "dark_oak_fence", post_top=M + "soul_lantern[hanging=false]",
                  stage=M + "polished_deepslate", rim=M + "dark_oak_planks", ring=M + "purple_terracotta", seat=M + "dark_oak_stairs",
                  riser=M + "dark_oak_planks", banner=(M + "purple_wool", M + "gray_wool"),
                  pots=mc("potted_wither_rose", "potted_dead_bush", "potted_warped_fungus"),
                  emblem=dict(sym="ghost", fill=M + "black_concrete", rim=M + "purple_concrete", **{"#": M + "white_concrete"}),
                  statue=mc("chiseled_deepslate", "polished_deepslate_wall", "soul_lantern[hanging=false]"),
                  brazier=mc("soul_soil", "soul_lantern[hanging=false]"),
                  strip=[mc("bookshelf", "bookshelf", "candle[candles=3,lit=true]"), mc("dark_oak_planks", "soul_lantern[hanging=false]"),
                         mc("bookshelf", "jack_o_lantern[facing={in}]")]),
    "ice": dict(size=BIG, trainers=3, foundation=M + "packed_ice",
                floor=M + "snow_block", floor2=M + "packed_ice", pattern="diamond",
                # 2.2.1: nothing slippery where NPCs and players stand (pads, table surroundings, runner, stage):
                # snow / quartz / white concrete there, ice only as inlays (pad corners under the posts, floor pattern, ring)
                path=M + "light_blue_carpet", edge=M + "quartz_bricks", pad=M + "white_concrete", pad_edge=M + "quartz_bricks",
                pad_corner=M + "blue_ice",
                lamp=M + "sea_lantern", base=M + "packed_ice", wall=M + "snow_block", trim=M + "blue_ice", pillar=M + "quartz_pillar",
                window=M + "light_blue_stained_glass", ceil=M + "packed_ice", beam=M + "quartz_pillar", sky=M + "light_blue_stained_glass",
                hang=M + "end_rod[facing=down]", post=M + "packed_ice", post_top=M + "sea_lantern",
                stage=M + "snow_block", rim=M + "quartz_bricks", ring=M + "blue_ice", seat=M + "quartz_stairs", riser=M + "quartz_bricks",
                banner=(M + "light_blue_wool", M + "white_wool"), pots=mc("potted_spruce_sapling", "potted_blue_orchid"),
                emblem=dict(sym="ice", fill=M + "light_blue_concrete", rim=M + "blue_ice", **{"#": M + "white_concrete", "+": M + "sea_lantern"}),
                statue=mc("snow_block", "packed_ice", "packed_ice", "blue_ice"),
                brazier=mc("packed_ice", "sea_lantern", "end_rod[facing=up]"),
                strip=[mc("packed_ice", "packed_ice", "packed_ice"), mc("snow_block", "packed_ice"), mc("blue_ice")]),
    "normal": dict(size=SMALL, trainers=2, foundation=M + "stone_bricks",
                   floor=M + "smooth_quartz", floor2=M + "red_concrete", pattern="court",
                   path=M + "red_carpet", edge=M + "quartz_bricks", pad=M + "white_concrete", pad_edge=M + "black_concrete",
                   lamp=M + "ochre_froglight", base=M + "red_concrete", wall=M + "white_concrete", trim=M + "black_concrete",
                   pillar=M + "quartz_pillar", window=M + "glass", ceil=M + "smooth_quartz", beam=M + "quartz_pillar", sky=None,
                   hang=M + "lantern[hanging=true]", post=M + "oak_fence", post_top=M + "lantern[hanging=false]",
                   stage=M + "white_concrete", rim=M + "red_concrete", ring=M + "black_concrete", seat=M + "quartz_stairs",
                   riser=M + "quartz_bricks", banner=(M + "red_wool", M + "white_wool"),
                   pots=mc("potted_bamboo", "potted_red_tulip", "potted_oxeye_daisy"),
                   emblem=dict(sym="pokeball"),
                   statue=mc("chiseled_quartz_block", "white_concrete", "black_concrete", "red_concrete"),
                   brazier=mc("quartz_pillar[axis=y]", "lantern[hanging=false]"),
                   strip=[mc("oak_stairs[facing={out},half=bottom,shape=straight]"), mc("oak_stairs[facing={out},half=bottom,shape=straight]"),
                          mc("oak_planks", "potted_bamboo"), mc("oak_planks", "potted_red_tulip")]),
    "poison": dict(size=SMALL, trainers=2, foundation=M + "cobblestone",
                   floor=M + "polished_deepslate", floor2=M + "purple_terracotta", pattern="diamond",
                   path=M + "lime_carpet", edge=M + "purple_concrete", pad=M + "mud_bricks", pad_edge=M + "lime_terracotta",
                   lamp=M + "verdant_froglight", base=M + "mossy_stone_bricks", wall=M + "purple_terracotta",
                   mix=(M + "magenta_terracotta", 5), trim=M + "lime_terracotta", pillar=M + "deepslate_bricks",
                   window=M + "lime_stained_glass", ceil=M + "deepslate_tiles", beam=M + "mangrove_log", sky=None,
                   hang=M + "lantern[hanging=true]", post=M + "mossy_cobblestone_wall", post_top=M + "lantern[hanging=false]",
                   stage=M + "mud_bricks", rim=M + "lime_concrete", ring=M + "purple_concrete", seat=M + "mossy_cobblestone_stairs",
                   riser=M + "mossy_cobblestone", banner=(M + "purple_wool", M + "lime_wool"),
                   pots=mc("potted_brown_mushroom", "potted_red_mushroom", "potted_dead_bush"),
                   emblem=dict(sym="poison", fill=M + "purple_concrete", rim=M + "green_concrete", **{"#": M + "white_concrete", "+": M + "verdant_froglight"}),
                   statue=mc("polished_deepslate", "slime_block", "slime_block", "polished_deepslate_slab[type=bottom]"),
                   brazier=mc("verdant_froglight", "water_cauldron[level=3]"),
                   strip=[mc("water_cauldron[level=3]"), mc("composter[level=7]"), mc("slime_block"), mc("mossy_cobblestone", "verdant_froglight")]),
    "psychic": dict(size=SMALL, trainers=2, foundation=M + "quartz_bricks",
                    floor=M + "purpur_block", floor2=M + "smooth_quartz", pattern="checker",
                    path=M + "magenta_carpet", edge=M + "amethyst_block", pad=M + "smooth_quartz", pad_edge=M + "purpur_pillar[axis=y]",
                    lamp=M + "pearlescent_froglight", base=M + "bookshelf", wall=M + "quartz_bricks", trim=M + "purpur_pillar",
                    pillar=M + "purpur_pillar", window=M + "magenta_stained_glass", ceil=M + "smooth_quartz", beam=M + "purpur_pillar",
                    sky=None, hang=M + "end_rod[facing=down]", post=M + "quartz_pillar[axis=y]", post_top=M + "pearlescent_froglight",
                    stage=M + "smooth_quartz", rim=M + "purpur_block", ring=M + "amethyst_block", seat=M + "purpur_stairs",
                    riser=M + "purpur_block", banner=(M + "magenta_wool", M + "pink_wool"),
                    pots=mc("potted_allium", "potted_blue_orchid"),
                    emblem=dict(sym="psychic", fill=M + "magenta_concrete", rim=M + "amethyst_block",
                                **{"#": M + "white_concrete", "*": M + "purple_concrete", "+": M + "pearlescent_froglight"}),
                    statue=mc("chiseled_quartz_block", "purpur_pillar[axis=y]", "amethyst_block", "amethyst_cluster[facing=up]"),
                    brazier=mc("amethyst_block", "end_rod[facing=up]"),
                    strip=[mc("bookshelf", "bookshelf", "bookshelf", "amethyst_cluster[facing=up]"), mc("bookshelf", "bookshelf", "bookshelf")]),
    "steel": dict(size=BIG, trainers=3, foundation=M + "polished_andesite",
                  floor=M + "polished_andesite", floor2=M + "smooth_stone", pattern="grid",
                  path=M + "light_gray_carpet", edge=M + "iron_block", pad=M + "smooth_stone", pad_edge=M + "waxed_cut_copper",
                  lamp=M + "waxed_copper_bulb[lit=true]", base=M + "polished_deepslate", wall=M + "light_gray_concrete",
                  trim=M + "waxed_cut_copper", pillar=M + "iron_block", window=M + "light_gray_stained_glass", ceil=M + "polished_andesite",
                  beam=M + "polished_deepslate", sky=None, hang=M + "lantern[hanging=true]", post=M + "iron_bars",
                  post_top=M + "lantern[hanging=false]", stage=M + "smooth_stone", rim=M + "waxed_cut_copper", ring=M + "iron_block",
                  seat=M + "polished_andesite_stairs", riser=M + "polished_andesite", banner=(M + "light_gray_wool", M + "cyan_wool"),
                  rail=M + "iron_bars", pots=mc("potted_dead_bush"),
                  emblem=dict(sym="steel", fill=M + "gray_concrete", rim=M + "waxed_copper_block",
                              **{"#": M + "iron_block", "+": M + "waxed_copper_bulb[lit=true]"}),
                  statue=mc("polished_deepslate", "iron_block", "anvil[facing=north]"),
                  brazier=mc("polished_deepslate", "lava_cauldron"),
                  strip=[mc("smithing_table"), mc("anvil[facing=north]"), mc("iron_block", "iron_block"), mc("grindstone[face=floor,facing=north]")]),
    "water": dict(size=BIG, trainers=3, foundation=M + "prismarine_bricks",
                  floor=M + "prismarine_bricks", floor2=M + "dark_prismarine", pattern="waves",
                  path=M + "blue_carpet", edge=M + "dark_prismarine", pad=M + "prismarine", pad_edge=M + "dark_prismarine",
                  lamp=M + "sea_lantern", base=M + "dark_prismarine", wall=M + "prismarine", trim=M + "prismarine_bricks",
                  pillar=M + "quartz_pillar", window=M + "light_blue_stained_glass", ceil=M + "dark_prismarine",
                  beam=M + "quartz_pillar", sky=M + "light_blue_stained_glass", hang=M + "lantern[hanging=true]",
                  post=M + "prismarine_wall", post_top=M + "lantern[hanging=false]", stage=M + "prismarine_bricks",
                  rim=M + "dark_prismarine", ring=M + "light_blue_concrete", seat=M + "prismarine_brick_stairs", riser=M + "prismarine",
                  banner=(M + "blue_wool", M + "light_blue_wool"), pots=mc("potted_fern", "potted_blue_orchid"),
                  emblem=dict(sym="water", fill=M + "blue_concrete", rim=M + "prismarine_bricks",
                              **{"#": M + "light_blue_concrete", "*": M + "cyan_concrete", "+": M + "sea_lantern"}),
                  statue=mc("dark_prismarine", "white_concrete", "red_concrete", "white_concrete", "sea_lantern"),
                  brazier=mc("prismarine_bricks", "sea_lantern"),
                  strip=[mc("dark_prismarine", "sea_lantern")]),
}

# 7 x 7 symbols, top row first: '#' main, '*' second colour, '+' glow, '.' the badge fill
SYMBOLS = {
    "fire": ["...#...", "..##...", "..##.#.", ".##*##.", ".#*+*#.", ".#*+*#.", "..###.."],
    "water": ["...#...", "..###..", "..###..", ".##*##.", ".#*+*#.", ".##*##.", "..###.."],
    "electric": ["...###.", "..###..", ".###...", ".#####.", "...###.", "..###..", ".##...."],
    "ice": ["#..#..#", ".#.#.#.", "..#+#..", "###+###", "..#+#..", ".#.#.#.", "#..#..#"],
    "bug": [".*...*.", "..*.*..", ".##*##.", "##*#*##", "###*###", "##*#*##", ".##*##."],
    "ghost": ["..###..", ".#####.", "##.#.##", "##.#.##", "#######", "#######", "#.#.#.#"],
    "dark": ["..###..", ".##..+.", "##.....", "##...+.", "##.....", ".##..+.", "..###.."],
    "dragon": ["#.#.#..", "#.#.#..", ".#.#.#.", ".#.#.#.", ".#.#.#.", "..#.#.#", "..#.#.#"],
    "psychic": [".......", "..###..", ".#*+*#.", "#*+++*#", ".#*+*#.", "..###..", "......."],
    "fighting": [".......", ".####..", "######*", "######*", "######.", ".#####.", "..###.."],
    "flying": ["......#", "....###", "..#####", ".######", "#######", "..#####", "....##."],
    "poison": [".#####.", "#######", "#++#++#", "#++#++#", "###.###", ".#####.", ".#.#.#."],
    "steel": ["..#.#..", ".#####.", "###.###", "##.+.##", "###.###", ".#####.", "..#.#.."],
    "fairy": [".......", ".##.##.", "#######", "###+###", ".#####.", "..###..", "...#..."],
}


# --------------------------------------------------------------------------------------------- helpers
AXIAL = ("_log", "_wood", "_stem", "_hyphae", "_pillar", "basalt", "hay_block", "bamboo_block", "bone_block")


def axis(block, a):
    """The block with axis=a when it is a pillar-like block (logs, pillars, basalt...)."""
    base = block.split("[")[0]
    if base.endswith(AXIAL):
        return base + "[axis=%s]" % a
    return block


def stairs(mat, facing, half="bottom"):
    return "%s[facing=%s,half=%s,shape=straight]" % (mat, facing, half)


def slab(seat, typ="bottom"):
    return seat.replace("_stairs", "_slab") + "[type=%s]" % typ


class Design:
    def __init__(self, gid, w, h, d):
        self.id, self.w, self.h, self.d = gid, w, h, d
        self.cells = {}  # (x,y,z) -> blockstate string
        self.clear = set()
        self.markers = []
        self.anchor = (2, 0, 2)
        self.lights_added = 0

    def set(self, x, y, z, s):
        assert 0 <= x < self.w and 0 <= y < self.h and 0 <= z < self.d, (self.id, x, y, z, s)
        self.cells[(x, y, z)] = s
        self.clear.discard((x, y, z))

    def setif(self, x, y, z, s):
        """Set only an empty cell (keeps what is already there)."""
        if (x, y, z) not in self.cells:
            self.set(x, y, z, s)

    def column(self, x, y, z, blocks, facing_in="east"):
        out = {"east": "west", "west": "east", "north": "south", "south": "north"}[facing_in]
        for i, s in enumerate(blocks):
            self.set(x, y + i, z, s.replace("{in}", facing_in).replace("{out}", out))

    def air(self, x, y, z):
        self.cells.pop((x, y, z), None)
        self.clear.add((x, y, z))

    def get(self, x, y, z):
        return self.cells.get((x, y, z))

    def marker(self, t, x, y, z, facing="north", kind="", text=""):
        self.markers.append({"type": t, "pos": [x, y, z], "facing": facing, "kind": kind, "floor": 0, "text": text})


class Layout:
    """Where everything goes for a w x h x d hall (see the module docstring)."""

    def __init__(self, w, h, d, n):
        self.w, self.h, self.d, self.n = w, h, d, n
        self.cx, self.top = w // 2, h - 1
        self.sz0, self.az = d - 8, d - 5          # stage front row, arena table row
        self.T1, self.T2 = 6, 11                  # trainer table rows
        self.txl, self.txr = self.cx - 5, self.cx + 5
        k = max(1, round((d - 3) / 4))
        self.pz = sorted({1 + round(i * (d - 3) / k) for i in range(k + 1)})  # wall pillar rows, 1 .. d-2
        self.bays = list(zip(self.pz, self.pz[1:]))
        self.trainers = [(self.txl, self.T1), (self.txr, self.T1), (self.txl, self.T2)][:n]
        self.shows = [(self.txr, self.T2)] if n == 3 else [(self.txl, self.T2), (self.txr, self.T2)]
        self.npc = set()


def hazard(x, z):
    return M + ("yellow_concrete" if (x + z) % 2 == 0 else "black_concrete")


def pick(block, x, z):
    return hazard(x, z) if block == "hazard" else block


# --------------------------------------------------------------------------------------------- the hall
def build(gtype):
    t = THEMES[gtype]
    w, h, d = t["size"]
    g = Design("gym_" + gtype, w, h, d)
    L = Layout(w, h, d, t["trainers"])
    cx = L.cx
    for x in range(1, w - 1):
        for z in range(1, d - 1):
            for y in range(1, h - 1):
                g.air(x, y, z)
    floor(g, t, L)
    shell(g, t, L)
    ceiling(g, t, L)
    entrance(g, t, L)
    runner(g, t, L)
    # 2.2.1: table markers in the order Java reads them (Gyms.tableFor: index 0 = the arena table in front of the
    # leader, index i + 1 = trainer i's table, trainers sorted by kind as Gyms.resolve does), so the arena goes first
    g.marker("table", cx, 2, L.az, "north", text="arena")
    g.marker("leader", cx, 2, L.az + 1, "north")
    for i, (tx, tz) in enumerate(L.trainers):
        pad(g, t, L, tx, tz)
        g.set(tx, 1, tz, "tcgshop:play_table[facing=north]")
        g.marker("table", tx, 1, tz, "north", text="trainer" + str(i))
        g.marker("trainer", tx, 1, tz + 1, "north", kind=str(i))
        L.npc |= {(tx, 1, tz + 1), (tx, 2, tz + 1)}
    stage(g, t, L)
    bleachers(g, t, L)
    backdrop(g, t, L)
    chandeliers(g, t, L)
    foyer(g, t, L)
    strips(g, t, L, gtype)
    for i, (sx, sz) in enumerate(L.shows):
        SHOWPIECES[gtype](g, t, L, sx, sz, i)
    EXTRAS.get(gtype, lambda *a: None)(g, t, L)
    # 2.2.1: no hidden 1-wide trench between the side walls and the planters / benches / decor strips: every empty
    # y = 1 cell along x = 1 and x = w - 2 gets the wainscot block (a solid ledge, lit like the rest of the floor)
    for x in (1, w - 2):
        for z in range(1, d - 1):
            g.setif(x, 1, z, t["base"])
    chorus_connect(g)
    g.cells.pop(g.anchor, None)
    g.clear.discard(g.anchor)
    auto_light(g, L)
    return g


def floor(g, t, L):
    w, d, cx = g.w, g.d, L.cx
    a, b, p = t["floor"], t["floor2"], t["pattern"]
    for x in range(w):
        for z in range(d):
            s = a
            if p == "checker" and (x + z) % 2 == 0:
                s = b
            elif p == "grid" and (x % 4 == 2 or z % 4 == 2):
                s = b
            elif p == "diamond" and (abs(x - cx) + abs(z - L.T2)) % 4 == 0:
                s = b
            elif p == "tatami" and ((x // 2) + (z // 4)) % 2 == 0:
                s = b
            elif p == "waves" and (z + (0, 1, 1, 0, -1, -1)[x % 6]) % 4 == 0:
                s = b
            elif p == "court":
                r2 = (x - cx) ** 2 + (z - (L.T1 + L.T2) // 2) ** 2
                if x in (2, w - 3) or z in (2, L.sz0 - 2) or 9 <= r2 <= 12:
                    s = b
            g.set(x, 0, z, s)


def shell(g, t, L):
    """Walls in layers (base, trim, windows, trim, upper), corner + inner pillars with lamps."""
    w, h, d, cx = g.w, g.h, g.d, L.cx
    mix = t.get("mix")

    def wall_at(x, y, z, run_axis):
        if y <= 2:
            return t["base"]
        if y in (3, 7):
            return axis(t["trim"], run_axis)
        if mix and (x * 7 + y * 3 + z * 5) % mix[1] == 0:
            return mix[0]
        return t["wall"]

    for y in range(1, h - 1):
        for z in range(d):
            for x in (0, w - 1):
                g.set(x, y, z, wall_at(x, y, z, "z"))
        for x in range(w):
            for z in (0, d - 1):
                g.set(x, y, z, wall_at(x, y, z, "x"))
    pil = axis(t["pillar"], "y")
    # side walls: pillar rows (shell + inner face), windows in the bays
    for z in L.pz:
        for y in range(1, h - 1):
            for x in (0, w - 1):
                g.set(x, y, z, pil)
            for x in (1, w - 2):
                g.set(x, y, z, t["lamp"] if y in (3, 7) else pil)
    for z0, z1 in L.bays:
        for z in range(z0 + 1, z1):
            for x in (0, w - 1):
                for y in (4, 5, 6):
                    g.set(x, y, z, t["window"])
    # corners
    for x, z in ((0, 0), (w - 1, 0), (0, d - 1), (w - 1, d - 1)):
        for y in range(1, h - 1):
            g.set(x, y, z, pil)
    # front wall windows (between mullions), keeping the door frame free
    for x in list(range(2, cx - 3)) + list(range(cx + 4, w - 2)):
        if x % 3 != 0:
            for y in (4, 5, 6):
                g.set(x, y, 0, t["window"])
        else:
            for y in range(1, h - 1):
                g.set(x, y, 0, pil)


def ceiling(g, t, L):
    w, h, d, cx, top = g.w, g.h, g.d, L.cx, L.top
    for x in range(w):
        for z in range(d):
            edge = x in (0, w - 1) or z in (0, d - 1)
            s = axis(t["trim"], "x") if edge else t["ceil"]
            if not edge and t["sky"] and cx - 3 <= x <= cx + 3 and 2 <= z <= d - 3:
                s = t["sky"]
            g.set(x, top, z, s)
    beam_x = axis(t["beam"], "x")
    beam_z = axis(t["beam"], "z")
    for z in L.pz:
        for x in range(2, w - 2):
            g.set(x, top - 1, z, beam_x)
    for x in (cx - 4, cx + 4):
        for z in range(1, d - 1):
            if z not in L.pz:
                g.set(x, top - 1, z, beam_z)
    # coffer lamps in the side coffers (every bay) and in the centre of bays without a chandelier
    for z0, z1 in L.bays:
        zc = (z0 + z1) // 2
        for x in ((1 + cx - 4) // 2, (cx + 4 + w - 2) // 2 + 1):
            g.set(x, top, zc, t["lamp"])
        if not t["sky"]:
            g.set(cx, top, zc, t["lamp"])


def entrance(g, t, L):
    cx = L.cx
    pil = axis(t["pillar"], "y")
    for x in range(cx - 1, cx + 2):
        for y in range(1, 4):
            g.air(x, y, 0)
        g.set(x, 4, 0, axis(t["trim"], "x"))
        for y in (5, 6):
            g.set(x, y, 0, t["window"])
    for x in (cx - 2, cx + 2):
        for y in range(1, 5):
            g.set(x, y, 0, pil)
        g.set(x, 5, 0, t["lamp"])
    for x in (cx - 3, cx + 3):
        g.set(x, 3, 0, t["lamp"])
    g.marker("door", cx, 1, 0, "north")


def runner(g, t, L):
    """Carpet from the door to the stage stairs; lamps hidden under it, a trimmed border."""
    cx = L.cx
    for z in range(0, L.sz0 - 1):
        for x in (cx - 1, cx, cx + 1):
            g.set(x, 1, z, t["path"])
            g.set(x, 0, z, t["lamp"] if (x == cx and z % 2 == 1) or (x != cx and z % 4 == 3) else t["floor"])
    for z in range(1, L.sz0):
        for x in (cx - 2, cx + 2):
            g.set(x, 0, z, pick(t["edge"], x, z))


def pad(g, t, L, tx, tz, table=True):
    for x in range(tx - 2, tx + 3):
        for z in range(tz - 2, tz + 3):
            border = x in (tx - 2, tx + 2) or z in (tz - 2, tz + 2)
            g.set(x, 0, z, pick(t["pad_edge"], x, z) if border else t["pad"])
    for x, z in ((tx - 2, tz), (tx + 2, tz), (tx, tz - 2)):
        g.set(x, 0, z, t["lamp"])
    if t.get("pad_corner"):  # 2.2.1: optional inlay under the four lamp posts (ice: blue ice nobody stands on)
        for x, z in ((tx - 2, tz - 2), (tx + 2, tz - 2), (tx - 2, tz + 2), (tx + 2, tz + 2)):
            g.set(x, 0, z, t["pad_corner"])
    if not table:
        return
    for x, z in ((tx - 2, tz - 2), (tx + 2, tz - 2), (tx - 2, tz + 2), (tx + 2, tz + 2)):
        g.set(x, 1, z, t["post"])
        g.set(x, 2, z, t["post"])
        g.set(x, 3, z, t["post_top"])
    pots = t["pots"]
    g.set(tx - 1, 1, tz + 2, pots[0])
    g.set(tx + 1, 1, tz + 2, pots[1 % len(pots)])


def stage(g, t, L):
    cx, az, sz0, d = L.cx, L.az, L.sz0, g.d
    for x in range(cx - 4, cx + 5):
        for z in range(sz0, d - 1):
            rim = x in (cx - 4, cx + 4) or z in (sz0, d - 2)
            r2 = (x - cx) ** 2 + (z - az) ** 2
            s = pick(t["rim"], x, z) if rim else (t["ring"] if 4 < r2 <= 8 else t["stage"])
            g.set(x, 1, z, s)
            g.set(x, 0, z, t["floor"])
    for x in (cx - 3, cx + 3):  # footlights
        g.set(x, 1, sz0, t["lamp"])
    for x in (cx - 4, cx + 4):
        g.set(x, 1, az, t["lamp"])
    for x in (cx - 1, cx, cx + 1):
        g.set(x, 1, sz0 - 1, stairs(t["seat"], "south"))
    for x in (cx - 4, cx + 4):  # front corner lamp posts
        g.set(x, 2, sz0, t["post"])
        g.set(x, 3, sz0, t["post"])
        g.set(x, 4, sz0, t["post_top"])
    rail = t.get("rail")
    if rail:
        spots = [(x, z) for x in (cx - 4, cx + 4) for z in range(sz0 + 1, d - 2)]
        spots += [(x, sz0) for x in (cx - 3, cx - 2, cx + 2, cx + 3)]
        sset = set(spots) | {(cx - 4, sz0), (cx + 4, sz0)}
        for x, z in spots:
            props = ",".join("%s=%s" % (n, "true" if (x + dx, z + dz) in sset else "false")
                             for n, dx, dz in (("east", 1, 0), ("north", 0, -1), ("south", 0, 1), ("west", -1, 0)))
            g.set(x, 2, z, rail + "[" + props + "]")
    # arena table, leader right behind it, throne behind the leader
    g.set(cx, 2, az, "tcgshop:play_table[facing=north]")  # 2.2.1: its table + leader markers are emitted in build()
    L.npc |= {(cx, 2, az + 1), (cx, 3, az + 1)}
    g.set(cx, 2, d - 3, stairs(t["seat"], "south"))
    for x in (cx - 1, cx + 1):
        g.set(x, 2, d - 3, slab(t["seat"]))
    g.set(cx, 2, d - 2, axis(t["pillar"], "y"))
    g.set(cx, 3, d - 2, axis(t["pillar"], "y"))
    g.set(cx, 4, d - 2, t["lamp"])
    for x in (cx - 3, cx + 3):
        g.column(x, 2, d - 2, t["brazier"])


def bleachers(g, t, L):
    w, d = g.w, g.d
    for side, xs, face in (("l", (4, 3, 2), "west"), ("r", (w - 5, w - 4, w - 3), "east")):
        for row, x in enumerate(xs):
            for z in range(L.sz0, d - 1):
                for y in range(1, row + 1):
                    g.set(x, y, z, t["lamp"] if (row == 2 and y == 1 and z % 3 == 0) else t["riser"])
                g.set(x, row + 1, z, stairs(t["seat"], face))
        xb = 1 if side == "l" else w - 2
        for z in range(L.sz0, d - 1):
            for y in (1, 2, 3):
                g.setif(xb, y, z, t["riser"])


def backdrop(g, t, L):
    """The type badge on the back wall, light columns beside it, hanging banners."""
    cx, d, h = L.cx, g.d, g.h
    e = t["emblem"]
    for j in range(9):          # j = row from the top
        for i in range(9):
            r2 = (i - 4) ** 2 + (j - 4) ** 2
            if r2 > 20.5:
                continue
            y = h - 2 - j
            if e["sym"] == "pokeball":
                if r2 > 12.5 or j == 4 or (abs(i - 4) <= 1 and abs(j - 4) <= 1):
                    s = M + "black_concrete"
                else:
                    s = M + ("red_concrete" if j < 4 else "white_concrete")
                if i == 4 and j == 4:
                    s = M + "sea_lantern"
            elif r2 > 12.5:
                s = e["rim"]
            else:
                c = SYMBOLS[e["sym"]][j - 1][i - 1] if 1 <= i <= 7 and 1 <= j <= 7 else "."
                s = e.get(c, e["fill"]) if c != "." else e["fill"]
            g.set(cx - 4 + i, y, d - 1, s)
    pil = axis(t["pillar"], "y")
    for x in (cx - 5, cx + 5):
        for y in range(1, h - 1):
            g.set(x, y, d - 2, t["lamp"] if y in (3, 6, 9) else pil)
    c1, c2 = t["banner"]
    for x in (cx - 8, cx - 7, cx + 7, cx + 8):
        for y in range(h - 6, h - 1):
            g.set(x, y, d - 2, c2 if y == h - 6 else c1)


def chandeliers(g, t, L):
    top = L.top
    for z in (L.T1, L.T2, L.az):
        x = L.cx
        g.set(x, top - 1, z, M + "chain[axis=y]")
        g.set(x, top - 2, z, M + "chain[axis=y]")
        g.set(x, top - 3, z, t["lamp"])
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            g.set(x + dx, top - 3, z + dz, axis(t["trim"], "x" if dx else "z"))
            g.set(x + dx, top - 4, z + dz, t["hang"])


def foyer(g, t, L):
    w, cx = g.w, L.cx
    for x in (cx - 3, cx + 3):
        g.column(x, 1, 2, t["statue"])
    pots = t["pots"]
    for i, x in enumerate((2, w - 3)):   # planters (the left one sits on the anchor cell)
        g.set(x, 1, 2, t["riser"])
        g.set(x, 2, 2, pots[i % len(pots)])
        g.set(x, 1, 1, pots[(i + 1) % len(pots)])


def strips(g, t, L, gtype):
    """Theme decor along the side walls between the foyer and the bleachers (water / fire bays: EXTRAS)."""
    w = g.w
    used = set()
    if gtype in ("water", "fire"):
        used = {z for z0, z1 in front_bays(L) for z in range(z0, z1 + 1)}
    cols = t["strip"]
    for i, z in enumerate(range(3, L.sz0 - 1)):
        if z in used:
            continue
        col = cols[i % len(cols)]
        g.column(2, 1, z, col, "east")
        g.column(w - 3, 1, z, col, "west")


# --------------------------------------------------------------------------------------------- showpieces (5 x 5)
def show_bug(g, t, L, x, z, i):     # a little oak with glow-berry vines in a log planter
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            edge = abs(dx) == 2 or abs(dz) == 2
            g.set(x + dx, 0, z + dz, M + "moss_block")
            if edge:
                g.set(x + dx, 1, z + dz, M + ("stripped_oak_log[axis=x]" if abs(dz) == 2 else "stripped_oak_log[axis=z]"))
            elif (dx, dz) != (0, 0):
                g.set(x + dx, 1, z + dz, M + ("fern" if (dx + dz) % 2 else "azalea"))
    for y in range(1, 6):
        g.set(x, y, z, M + "oak_log[axis=y]")
    for y, r in ((4, 2), (5, 2), (6, 1)):
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                if (dx, dz) == (0, 0) and y < 6 or (r == 2 and abs(dx) == 2 and abs(dz) == 2):
                    continue
                leaf = "flowering_azalea_leaves" if (dx * 3 + dz + y) % 3 == 0 else "azalea_leaves"
                g.set(x + dx, y, z + dz, M + leaf + "[persistent=true]")
    for dx, dz in ((-2, 0), (2, 0), (0, -2), (0, 2)):
        g.set(x + dx, 3, z + dz, M + "cave_vines[age=25,berries=true]")


def show_dark(g, t, L, x, z, i):    # amethyst geode
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            edge = abs(dx) == 2 or abs(dz) == 2
            corner = abs(dx) == 2 and abs(dz) == 2
            if corner:
                g.set(x + dx, 1, z + dz, t["lamp"])
            elif edge:
                g.set(x + dx, 1, z + dz, M + ("smooth_basalt" if (dx + dz) % 2 else "calcite"))
            else:
                g.set(x + dx, 1, z + dz, M + "amethyst_block")
    g.set(x, 2, z, M + "amethyst_block")
    g.set(x, 3, z, M + "amethyst_block")
    g.set(x, 4, z, M + "amethyst_cluster[facing=up]")
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        g.set(x + dx, 2, z + dz, M + "amethyst_cluster[facing=up]")
    for dx, dz in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        g.set(x + dx, 2, z + dz, M + "medium_amethyst_bud[facing=up]")


def show_dragon(g, t, L, x, z, i):  # chorus tree on an end-stone island
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            g.set(x + dx, 0, z + dz, M + "end_stone")
            if abs(dx) == 2 and abs(dz) == 2:
                g.set(x + dx, 1, z + dz, M + "purpur_pillar[axis=y]")
                g.set(x + dx, 2, z + dz, M + "end_rod[facing=up]")
            elif abs(dx) == 2 or abs(dz) == 2:
                g.set(x + dx, 1, z + dz, M + "end_stone_brick_slab[type=bottom]")
            else:
                g.set(x + dx, 1, z + dz, M + "end_stone_bricks")

    # 2.2.1: rebuilt so every stem passes vanilla ChorusPlantBlock.canSurvive: branches leave only from the trunk top
    # (air above it), each arm cell has air below, and no two arms touch. chorus_connect() sets the six props.
    g.set(x, 1, z, M + "end_stone")
    for y in (2, 3, 4, 5):                      # trunk, its top (y = 5) is the branch point
        g.set(x, y, z, M + "chorus_plant")
    for dx, dz, n in ((1, 0, 3), (-1, 0, 2), (0, -1, 1)):   # east / west / north arms: n stems, then a flower
        for k in range(n):
            g.set(x + dx, 5 + k, z + dz, M + "chorus_plant")
        g.set(x + dx, 5 + n, z + dz, M + "chorus_flower[age=5]")


CHORUS_DIRS = (("down", 0, -1, 0), ("east", 1, 0, 0), ("north", 0, 0, -1), ("south", 0, 0, 1), ("up", 0, 1, 0), ("west", -1, 0, 0))


def chorus_connect(g):
    """2.2.1: chorus_plant props as vanilla getStateForPlacement sets them (plant/flower neighbours, end stone below)."""
    for (x, y, z), s in list(g.cells.items()):
        if s.split("[")[0] != M + "chorus_plant":
            continue
        props = []
        for n, dx, dy, dz in CHORUS_DIRS:
            nb = (g.get(x + dx, y + dy, z + dz) or "").split("[")[0]
            on = nb in (M + "chorus_plant", M + "chorus_flower") or (n == "down" and nb == M + "end_stone")
            props.append("%s=%s" % (n, "true" if on else "false"))
        g.cells[(x, y, z)] = M + "chorus_plant[" + ",".join(props) + "]"


def chorus_errors(cells):
    """2.2.1: vanilla ChorusPlantBlock.canSurvive + stale connection props, for every chorus_plant (cells: pos -> state)."""
    errs = []

    def bid(p):
        return (cells.get(p) or "").split("[")[0]
    for (x, y, z), s in cells.items():
        if s.split("[")[0] != M + "chorus_plant":
            continue
        below, above = (x, y - 1, z), (x, y + 1, z)
        both = cells.get(above) is not None and cells.get(below) is not None
        ok = None
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nb = (x + dx, y, z + dz)
            if bid(nb) == M + "chorus_plant":
                if both:
                    ok = False
                    break
                if bid((nb[0], y - 1, nb[2])) in (M + "chorus_plant", M + "end_stone"):
                    ok = True
                    break
        if ok is None:
            ok = bid(below) in (M + "chorus_plant", M + "end_stone")
        if not ok:
            errs.append("chorus_plant cannot survive at %s" % ((x, y, z),))
        props = dict(kv.split("=") for kv in s.split("[")[1].rstrip("]").split(",")) if "[" in s else {}
        for n, dx, dy, dz in CHORUS_DIRS:
            nb = bid((x + dx, y + dy, z + dz))
            want = nb in (M + "chorus_plant", M + "chorus_flower") or (n == "down" and nb == M + "end_stone")
            if props.get(n) != ("true" if want else "false"):
                errs.append("chorus_plant at %s: %s=%s, neighbour says %s" % ((x, y, z), n, props.get(n), want))
    return errs


def show_electric(g, t, L, x, z, i):  # generator core behind copper grates
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if abs(dx) == 2 or abs(dz) == 2:
                g.set(x + dx, 0, z + dz, hazard(x + dx, z + dz))
                if abs(dx) == 2 and abs(dz) == 2:
                    g.set(x + dx, 1, z + dz, M + "end_rod[facing=up]")
            else:
                g.set(x + dx, 1, z + dz, M + "waxed_cut_copper")
                g.set(x + dx, 2, z + dz, M + "waxed_copper_grate")
                g.set(x + dx, 3, z + dz, M + "waxed_cut_copper_slab[type=bottom]")
    g.set(x, 2, z, M + "ochre_froglight")
    g.set(x, 3, z, M + "waxed_copper_block")
    g.set(x, 4, z, M + "lightning_rod[facing=up]")
    for dx, dz in ((1, 1), (-1, -1)):
        g.set(x + dx, 4, z + dz, M + "lightning_rod[facing=up]")


def show_fairy(g, t, L, x, z, i):   # quartz fountain with a crystal and lily pads
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if abs(dx) == 2 or abs(dz) == 2:
                g.set(x + dx, 1, z + dz, M + "quartz_bricks")
            else:
                g.set(x + dx, 1, z + dz, M + "water")
    for dx, dz, p in ((-2, -2, "potted_pink_tulip"), (2, -2, "potted_allium"), (-2, 2, "potted_allium"), (2, 2, "potted_pink_tulip")):
        g.set(x + dx, 2, z + dz, M + p)
    g.set(x, 1, z, M + "quartz_pillar[axis=y]")
    g.set(x, 2, z, M + "quartz_pillar[axis=y]")
    g.set(x, 3, z, M + "pearlescent_froglight")
    g.set(x, 4, z, M + "amethyst_cluster[facing=up]")
    for dx, dz in ((-1, 1), (1, -1)):
        g.set(x + dx, 2, z + dz, M + "lily_pad")
    for dx, dz in ((1, 1), (-1, -1)):
        g.set(x + dx, 1, z + dz, M + "sea_pickle[pickles=3,waterlogged=true]")


def show_fighting(g, t, L, x, z, i):  # training corner: heavy bag, dummy, targets, mat
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            g.set(x + dx, 0, z + dz, M + "red_wool")
    for y in range(4, L.top):
        g.setif(x, y, z, M + "chain[axis=y]")
    g.set(x, 2, z, M + "red_wool")
    g.set(x, 3, z, M + "red_wool")
    g.set(x + 2 * (1 if i else -1), 1, z + 1, M + "spruce_fence")
    g.set(x + 2 * (1 if i else -1), 2, z + 1, M + "hay_block[axis=y]")
    g.set(x + 2 * (1 if i else -1), 3, z + 1, M + "carved_pumpkin[facing=north]")
    for dx in (-1, 0, 1):
        g.set(x + dx, 1, z + 2, M + "target")
    g.set(x - 2 * (1 if i else -1), 1, z - 1, M + "anvil[facing=north]")
    g.set(x - 2 * (1 if i else -1), 1, z + 1, M + "hay_block[axis=y]")
    g.set(x - 2 * (1 if i else -1), 2, z + 1, M + "lantern[hanging=false]")


def show_fire(g, t, L, x, z, i):    # basalt volcano with a lava crater
    # 2.2.1: safe to climb. Every top a player can stand on is non-damaging (gilded blackstone / blackstone / basalt);
    # magma only where a block covers its top (the crater-rim corners under the basalt spires), and the lava source
    # sits under a glass cap (the glow still shows through) so nobody can step into the crater.
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if abs(dx) == 2 and abs(dz) == 2:
                g.set(x + dx, 1, z + dz, M + "gilded_blackstone")
            else:
                g.set(x + dx, 1, z + dz, M + ("blackstone" if (dx + dz) % 2 else "basalt[axis=y]"))
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            if (dx, dz) != (0, 0):
                g.set(x + dx, 2, z + dz, M + ("blackstone" if (dx + dz) % 2 else "magma_block"))
                if dx and dz:
                    g.set(x + dx, 3, z + dz, M + "basalt[axis=y]")
    g.set(x, 2, z, M + "lava")
    g.set(x, 3, z, M + "orange_stained_glass")


def show_flying(g, t, L, x, z, i):  # hot-air balloon
    c1, c2 = [("red_wool", "yellow_wool"), ("lime_wool", "orange_wool")][i % 2]
    ring = [(dx, dz) for dx in (-1, 0, 1) for dz in (-1, 0, 1) if (dx, dz) != (0, 0)]
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            g.set(x + dx, 1, z + dz, M + "spruce_planks")
    rs = set(ring)
    for dx, dz in ring:
        props = ",".join("%s=%s" % (n, "true" if (dx + ddx, dz + ddz) in rs else "false")
                         for n, ddx, ddz in (("east", 1, 0), ("north", 0, -1), ("south", 0, 1), ("west", -1, 0)))
        g.set(x + dx, 2, z + dz, M + "spruce_fence[" + props + "]")
    for dx, dz in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        for y in (3, 4):
            g.set(x + dx, y, z + dz, M + "chain[axis=y]")
    for y, r in ((5, 1), (6, 2), (7, 2), (8, 2), (9, 1)):
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                if r == 2 and abs(dx) == 2 and abs(dz) == 2:
                    continue
                g.set(x + dx, y, z + dz, M + (c1 if dx % 2 == 0 else c2))
    g.set(x, 4, z, M + "lantern[hanging=true]")


def show_ghost(g, t, L, x, z, i):   # little graveyard with soul-fire brazier
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            g.set(x + dx, 0, z + dz, M + ("podzol" if (dx + dz) % 3 else "soul_soil"))
    for dx, dz in ((-2, -2), (2, -2), (-2, 2), (2, 2)):
        g.set(x + dx, 1, z + dz, M + "dark_oak_fence")
        g.set(x + dx, 2, z + dz, M + "soul_lantern[hanging=false]")
    for dx in (-1, 1):
        g.set(x + dx, 1, z + 1, M + "mossy_stone_bricks")
        g.set(x + dx, 2, z + 1, M + "mossy_stone_brick_wall")
        g.set(x + dx, 3, z + 1, M + "white_candle[candles=2,lit=true]")
    g.set(x, 1, z + 2, M + "cobblestone")
    g.set(x, 2, z + 2, M + "cobblestone_wall")
    g.set(x, 3, z + 2, M + "cobweb")
    g.set(x, 1, z - 1, M + "soul_soil")
    g.set(x, 2, z - 1, M + "soul_lantern[hanging=false]")  # 2.2.1: was open soul_fire (players could walk into it)
    g.set(x + (1 if i else -1), 1, z - 1, M + "dead_bush")


def show_ice(g, t, L, x, z, i):     # ice spike cluster on a blue-ice pond
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            g.set(x + dx, 0, z + dz, M + "blue_ice")
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            hgt = 3 if dx == 0 or dz == 0 else 1
            for y in range(1, hgt + 1):
                g.set(x + dx, y, z + dz, M + "packed_ice")
    for y in range(1, 8):
        g.set(x, y, z, M + ("blue_ice" if y >= 6 else "packed_ice"))
    for dx, dz, hgt in ((-2, -2, 2), (2, 2, 3), (2, -2, 1), (-2, 2, 2)):
        for y in range(1, hgt + 1):
            g.set(x + dx, y, z + dz, M + "packed_ice")
    for dx, dz in ((-2, 0), (2, 0)):
        g.set(x + dx, 1, z + dz, M + "sea_lantern")


def show_normal(g, t, L, x, z, i):  # giant Pokeball
    for y, r, c in ((1, 1, "white_concrete"), (2, 2, "white_concrete"), (3, 2, "black_concrete"), (4, 2, "red_concrete"), (5, 1, "red_concrete")):
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                if r == 2 and abs(dx) == 2 and abs(dz) == 2:
                    continue
                g.set(x + dx, y, z + dz, M + c)
    g.set(x, 3, z - 2, M + "sea_lantern")
    g.set(x, 3, z + 2, M + "sea_lantern")


def show_poison(g, t, L, x, z, i):  # toxic pool with glowing pickles
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if abs(dx) == 2 and abs(dz) == 2:
                g.set(x + dx, 1, z + dz, t["lamp"])
            elif abs(dx) == 2 or abs(dz) == 2:
                g.set(x + dx, 1, z + dz, M + "mossy_cobblestone")
            else:
                g.set(x + dx, 0, z + dz, M + "mud")
                g.set(x + dx, 1, z + dz, M + "water")
    g.set(x, 1, z, M + "sea_pickle[pickles=4,waterlogged=true]")
    g.set(x - 1, 2, z + 1, M + "lily_pad")
    g.set(x + 1, 2, z - 1, M + "lily_pad")
    g.set(x + 2, 2, z + 2, M + "cauldron")
    g.set(x - 2, 2, z - 2, M + "slime_block")


def show_psychic(g, t, L, x, z, i):  # crystal shrine in a ring of shelves
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if abs(dx) == 2 and abs(dz) == 2:
                g.set(x + dx, 1, z + dz, M + "bookshelf")
                g.set(x + dx, 2, z + dz, M + "bookshelf")
                g.set(x + dx, 3, z + dz, M + "end_rod[facing=up]")
            elif abs(dx) <= 1 and abs(dz) <= 1:
                g.set(x + dx, 0, z + dz, M + "amethyst_block")
    for dx, dz in ((-2, 0), (2, 0), (0, 2), (0, -2)):
        g.set(x + dx, 1, z + dz, M + "potted_allium")
    g.set(x, 1, z, M + "chiseled_quartz_block")
    g.set(x, 2, z, M + "purpur_pillar[axis=y]")
    g.set(x, 3, z, M + "pearlescent_froglight")
    g.set(x, 4, z, M + "amethyst_cluster[facing=up]")


def show_steel(g, t, L, x, z, i):   # foundry crucible under a crane hook
    for dx in range(-1, 2):
        for dz in range(-1, 2):
            g.set(x + dx, 1, z + dz, M + "polished_deepslate")
    g.set(x, 2, z, M + "lava_cauldron")
    for dx, dz in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        g.set(x + dx, 2, z + dz, M + "iron_block")
    g.set(x - 1, 2, z, M + "anvil[facing=east]")
    g.set(x + 1, 2, z, M + "grindstone[face=floor,facing=north]")
    g.set(x, 2, z + 1, M + "smithing_table")
    for y in range(5, L.top):
        g.setif(x, y, z, M + "chain[axis=y]")
    g.set(x, 4, z, M + "heavy_core")
    g.set(x, 3, z, M + "iron_bars")  # 2.2.1: grate over the crucible: it still glows, nobody can jump into the lava
    for dx, dz in ((-2, -2), (2, -2), (-2, 2), (2, 2)):
        g.set(x + dx, 1, z + dz, M + "iron_block")
        g.set(x + dx, 2, z + dz, M + "waxed_copper_bulb[lit=true]")


def show_water(g, t, L, x, z, i):   # fountain pool
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if abs(dx) == 2 or abs(dz) == 2:
                g.set(x + dx, 1, z + dz, M + "dark_prismarine")
            else:
                g.set(x + dx, 1, z + dz, M + "water")
    for dx, dz in ((-2, -2), (2, -2), (-2, 2), (2, 2)):
        g.set(x + dx, 1, z + dz, M + "sea_lantern")
    g.set(x, 1, z, M + "prismarine_bricks")
    g.set(x, 2, z, M + "prismarine_wall")
    g.set(x, 3, z, M + "sea_lantern")
    for dx, dz in ((1, 1), (-1, -1)):
        g.set(x + dx, 1, z + dz, M + "sea_pickle[pickles=4,waterlogged=true]")
    for dx, dz in ((-1, 1), (1, -1)):
        g.set(x + dx, 2, z + dz, M + "lily_pad")


SHOWPIECES = {"bug": show_bug, "dark": show_dark, "dragon": show_dragon, "electric": show_electric, "fairy": show_fairy,
              "fighting": show_fighting, "fire": show_fire, "flying": show_flying, "ghost": show_ghost, "ice": show_ice,
              "normal": show_normal, "poison": show_poison, "psychic": show_psychic, "steel": show_steel, "water": show_water}


# --------------------------------------------------------------------------------------------- per-type extras
def front_bays(L):
    """Side-wall bays fully inside the trainer zone (both pillars between the foyer and the bleachers)."""
    return [(z0, z1) for z0, z1 in L.bays if z0 >= 2 and z1 <= L.sz0 - 2]


def extra_water(g, t, L):
    """Aquarium tanks in the side-wall bays: water 2 deep behind glass with kelp, coral and sea pickles."""
    w = g.w
    for z0, z1 in front_bays(L):
        for xs in ((1, 2, 3), (w - 2, w - 3, w - 4)):
            back, mid, front = xs
            for z in (z0, z1):  # frame at the bay ends (the pillar is at x = back)
                for y in range(1, 5):
                    g.set(mid, y, z, M + "prismarine_bricks")
                    g.set(front, y, z, M + "prismarine_bricks")
            for k, z in enumerate(range(z0 + 1, z1)):
                for y in (1, 2, 3):
                    g.set(back, y, z, M + "water")
                    g.set(mid, y, z, M + "water")
                    g.set(front, y, z, M + "glass")
                for x in xs:
                    g.set(x, 4, z, M + "dark_prismarine")
                    g.set(x, 0, z, M + "sandstone" if x != front else M + "dark_prismarine")
                if k % 2 == 0:
                    g.set(back, 1, z, M + "kelp_plant")
                    g.set(back, 2, z, M + "kelp[age=25]")
                    g.set(mid, 1, z, M + "sea_pickle[pickles=4,waterlogged=true]")
                else:
                    g.set(back, 1, z, M + ("tube_coral_block" if k % 4 == 1 else "brain_coral_block"))
                    g.set(back, 2, z, M + ("tube_coral[waterlogged=true]" if k % 4 == 1 else "brain_coral[waterlogged=true]"))
                    g.set(mid, 1, z, M + "seagrass")


def extra_fire(g, t, L):
    """Lava windows in the side-wall bays: lava at x = 1 behind glass, framed in blackstone."""
    w = g.w
    for z0, z1 in front_bays(L):
        for xl, xg, xo in ((1, 2, 0), (w - 2, w - 3, w - 1)):
            for z in range(z0 + 1, z1):
                g.set(xl, 1, z, M + "polished_blackstone_bricks")
                g.set(xl, 2, z, M + "polished_blackstone_bricks")
                g.set(xl, 3, z, M + "magma_block")
                for y in (4, 5, 6):
                    g.set(xl, y, z, M + "lava")
                    g.set(xg, y, z, M + "glass")
                    g.set(xo, y, z, t["wall"])
                g.set(xl, 7, z, M + "polished_blackstone")
                g.set(xg, 7, z, M + "polished_blackstone")
                g.set(xg, 3, z, M + "polished_blackstone_brick_slab[type=top]")
                g.set(xg, 1, z, M + "polished_blackstone_bricks")
                g.set(xg, 2, z, M + "polished_blackstone_bricks")
            for z in (z0, z1):  # the glass needs a frame at the bay ends too
                for y in range(1, 8):
                    g.setif(xg, y, z, M + "polished_blackstone_bricks")


def extra_bug(g, t, L):
    """Glow-berry vines from the glass roof over the side aisles."""
    w, top = g.w, L.top
    for z0, z1 in L.bays:
        zc = (z0 + z1) // 2
        for x in (3, w - 4):
            if g.get(x, top - 1, zc) is None and g.get(x, top - 2, zc) is None:
                g.set(x, top - 1, zc, M + "cave_vines_plant[berries=true]")
                g.set(x, top - 2, zc, M + "cave_vines[age=25,berries=true]")


def extra_ghost(g, t, L):
    w, d, top = g.w, g.d, L.top
    for x, z in ((2, 1), (w - 3, 1), (2, d - 2), (w - 3, d - 2)):
        g.setif(x, top - 1, z, M + "cobweb")
    for x in (L.cx - 4, L.cx + 4):
        g.setif(x, top - 2, 2, M + "cobweb")
    for z in L.pz:
        for x in (2, w - 3):
            g.setif(x, top - 2, z, M + "cobweb")


def extra_ice(g, t, L):
    """Icicles (end rods) under the cross beams."""
    for z in L.pz[1:-1]:
        for x in range(3, g.w - 3, 3):
            if g.get(x, L.top - 2, z) is None and abs(x - L.cx) > 1:
                g.set(x, L.top - 2, z, M + "end_rod[facing=down]")


def extra_steel(g, t, L):
    """Hanging chains with work lamps over the side aisles."""
    w, top = g.w, L.top
    for z0, z1 in L.bays:
        zc = (z0 + z1) // 2
        for x in (3, w - 4):
            if all(g.get(x, y, zc) is None for y in range(top - 3, top)):
                g.set(x, top - 1, zc, M + "chain[axis=y]")
                g.set(x, top - 2, zc, M + "chain[axis=y]")
                g.set(x, top - 3, zc, M + "lantern[hanging=true]")


def extra_dark(g, t, L):
    """Sculk creeping over the floor near the walls."""
    w, d = g.w, g.d
    for x in range(1, w - 1):
        for z in range(1, d - 1):
            if (x < 3 or x > w - 4) and (x * 5 + z * 3) % 7 == 0 and g.get(x, 0, z) == t["floor"]:
                g.set(x, 0, z, M + "sculk")


EXTRAS = {"water": extra_water, "fire": extra_fire, "bug": extra_bug, "ghost": extra_ghost, "ice": extra_ice,
          "steel": extra_steel, "dark": extra_dark}


# --------------------------------------------------------------------------------------------- walking + light
PASS = ("_carpet", "pink_petals")


def passable(s):
    return s is None or s == M + "light" or s.startswith(M + "light[") or s.split("[")[0].endswith(PASS)


NOSTAND = ("water", "lava", "fence", "_wall", "cobweb", "fire", "pane", "iron_bars", "chain", "lantern", "end_rod", "potted",
           "lily_pad", "candle", "kelp", "seagrass", "vines", "cluster", "_bud", "lightning_rod", "azalea", "fern", "bush",
           "flower", "chorus", "rose", "lilac", "peony")


def standable(s):
    return s is not None and not passable(s) and not any(k in s.split("[")[0] for k in NOSTAND)


def steppable(s):
    return s is not None and ("_stairs" in s or "type=bottom" in s)


def walk(g, start):
    """Feet cells reachable from start (simple player model: walk, climb stairs/bottom slabs, drop)."""
    w, h, d = g.w, g.h, g.d
    seen, q = {start}, deque([start])
    while q:
        x, y, z = q.popleft()
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, nz = x + dx, z + dz
            if not (0 <= nx < w and 0 <= nz < d):
                continue
            ny = None
            here = g.get(nx, y, nz)
            if passable(here) and passable(g.get(nx, y + 1, nz)):
                ny = y
                while ny > 1 and not standable(g.get(nx, ny - 1, nz)) and passable(g.get(nx, ny - 1, nz)) and y - ny < 3:
                    ny -= 1
                if not standable(g.get(nx, ny - 1, nz)):
                    ny = None
            elif (steppable(here) or standable(here)) and passable(g.get(nx, y + 1, nz)) and passable(g.get(nx, y + 2, nz)) \
                    and passable(g.get(x, y + 2, z)):
                ny = y + 1  # 2.2.1: stairs/slabs and 1-block jump-ups onto any standable block (planters, pads, decor)
            if ny is not None and 1 <= ny < h - 1 and (nx, ny, nz) not in seen:
                seen.add((nx, ny, nz))
                q.append((nx, ny, nz))
    return seen


EMIT = {"sea_lantern": 15, "glowstone": 15, "shroomlight": 15, "ochre_froglight": 15, "verdant_froglight": 15,
        "pearlescent_froglight": 15, "lantern": 15, "soul_lantern": 10, "end_rod": 14, "jack_o_lantern": 15, "lava": 15,
        "lava_cauldron": 15, "magma_block": 3, "crying_obsidian": 10, "amethyst_cluster": 5, "medium_amethyst_bud": 2,
        "soul_fire": 10, "fire": 15, "chorus_flower": 0}
CLEAR_IDS = {"light", "lantern", "soul_lantern", "end_rod", "chain", "cobweb", "lily_pad", "water", "lava", "seagrass", "kelp",
             "kelp_plant", "sea_pickle", "lightning_rod", "azalea", "flowering_azalea", "fern", "dead_bush", "soul_fire", "fire",
             "iron_bars", "cave_vines", "cave_vines_plant", "chorus_plant", "chorus_flower", "cauldron", "water_cauldron",
             "lava_cauldron", "anvil", "grindstone", "heavy_core", "rose_bush", "lilac", "peony", "amethyst_cluster",
             "medium_amethyst_bud"}
CLEAR_END = ("_carpet", "_fence", "_wall", "_pane", "glass", "_leaves", "candle", "pink_petals", "_coral", "_trapdoor", "_button")


def emission(s):
    bid, _, props = s.partition("[")
    if bid.startswith("tcgshop:"):
        return 0
    n = bid[len(M):]
    if n == "light":
        return int(props.split("level=")[1].split(",")[0].rstrip("]")) if "level=" in props else 15
    if "copper_bulb" in n:
        return 15 if "lit=true" in props else 0
    if n.endswith("candle"):
        return 3 * int(props.split("candles=")[1][0]) if "lit=true" in props else 0
    if n == "sea_pickle":
        return 3 + 3 * int(props.split("pickles=")[1][0]) if "waterlogged=true" in props else 0
    if n.startswith("cave_vines"):
        return 14 if "berries=true" in props else 0
    return EMIT.get(n, 0)


def transparent(s):
    if s is None:
        return True
    bid = s.split("[")[0]
    if bid.startswith("tcgshop:"):
        return True
    n = bid[len(M):]
    return n in CLEAR_IDS or n.endswith(CLEAR_END) or n.startswith("potted_") or n == "flower_pot"


def light_map(g):
    w, h, d = g.w, g.h, g.d
    lv = {}
    q = deque()
    for c, s in g.cells.items():
        e = emission(s)
        if e > 0:
            lv[c] = e
            q.append(c)
    while q:
        c = q.popleft()
        v = lv[c] - 1
        if v <= 0:
            continue
        x, y, z = c
        for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            n = (x + dx, y + dy, z + dz)
            if not (0 <= n[0] < w and 0 <= n[1] < h and 0 <= n[2] < d):
                continue
            if not transparent(g.cells.get(n)):
                continue
            if lv.get(n, 0) < v:
                lv[n] = v
                q.append(n)
    return lv


def auto_light(g, L):
    """Invisible minecraft:light (15) on the darkest walkable cells until every one reaches LIGHT_TARGET."""
    for _ in range(80):
        cells = walk(g, (L.cx, 1, 0))
        lv = light_map(g)
        dark = sorted((lv.get(c, 0), c) for c in cells if c[2] > 0)
        if not dark or dark[0][0] >= LIGHT_TARGET:
            return
        for v, (x, y, z) in dark:
            if v >= LIGHT_TARGET:
                raise SystemExit("cannot light %s" % g.id)
            near = [(x, y, z), (x, y + 1, z)] + [(x + dx, y, z + dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))
                                                  if (x + dx, y, z + dz) in cells]
            spot = next((c for c in near if c not in g.cells and c not in L.npc), None)
            if spot:
                g.set(*spot, M + "light[level=15]")
                g.lights_added += 1
                break


# --------------------------------------------------------------------------------------------- output + checks
def to_json(g, gtype):
    palette, index = [], {}

    def pi(s):
        if s not in index:
            index[s] = len(palette)
            palette.append(s)
        return index[s]

    blocks = []
    for (x, y, z), s in sorted(g.cells.items(), key=lambda kv: (kv[0][1], kv[0][2], kv[0][0])):
        blocks += [x, y, z, pi(s)]
    clear = []
    for (x, y, z) in sorted(g.clear, key=lambda c: (c[1], c[2], c[0])):
        clear += [x, y, z]
    return {
        "v": 2, "id": g.id, "kind": "gym", "nameKey": "tcgshop.tcg_gym.gym." + gtype, "archetype": "gym", "theme": gtype,
        "focus": "arena", "size": [g.w, g.h, g.d], "anchor": list(g.anchor), "palette": palette, "blocks": blocks, "clear": clear,
        "foundation": pi(THEMES[gtype]["foundation"]), "markers": g.markers,
    }


def check(g, known):
    errs = []
    w, h, d = g.w, g.h, g.d
    if not (15 <= w <= 25 and 8 <= h <= 14 and 15 <= d <= 25):
        errs.append("size")
    cnt = {}
    for m in g.markers:
        cnt[m["type"]] = cnt.get(m["type"], 0) + 1
        x, y, z = m["pos"]
        if not (0 <= x < w and 0 <= y < h and 0 <= z < d):
            errs.append("marker out of bounds " + str(m))
        if m["type"] == "table" and not (g.get(x, y, z) or "").startswith("tcgshop:play_table"):
            errs.append("table marker without a play table " + str(m))
        if m["type"] in ("leader", "trainer") and (g.get(x, y, z) or g.get(x, y + 1, z)):
            errs.append("npc spot blocked " + str(m))
        if m["type"] == "door" and z != 0:
            errs.append("door not on the north face " + str(m))
    if cnt.get("leader") != 1 or not 2 <= cnt.get("trainer", 0) <= 3 or cnt.get("table", 0) < 1 + cnt.get("trainer", 0) \
            or cnt.get("door", 0) < 1:
        errs.append("markers " + str(cnt))
    for x in range(w):
        for z in range(d):
            if (x, 0, z) != g.anchor and (x, 0, z) not in g.cells:
                errs.append("hole in y=0 at %d,%d" % (x, z))
    if g.anchor in g.cells:
        errs.append("anchor cell holds a block")
    # 6-connectivity of every block to the y = 0 layer (the anchor block counts)
    seen = set(c for c in g.cells if c[1] == 0) | {g.anchor}
    q = deque(seen)
    while q:
        x, y, z = q.popleft()
        for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            n = (x + dx, y + dy, z + dz)
            if n in g.cells and n not in seen:
                seen.add(n)
                q.append(n)
    floating = [c for c in g.cells if c not in seen]
    if floating:
        errs.append("floating blocks %s" % floating[:5])
    # 2.2.1: table order as Java reads it (arena first by the leader, then trainer i's table by trainer i, Gyms.resolve
    # sorts the trainers by kind), chorus sculptures that vanilla keeps, no hidden y = 1 trench by the side walls
    tables = [m for m in g.markers if m["type"] == "table"]
    leader = next((m for m in g.markers if m["type"] == "leader"), None)
    trainers = sorted((m for m in g.markers if m["type"] == "trainer"), key=lambda m: m["kind"])

    def dist(a, b):
        return max(abs(a["pos"][k] - b["pos"][k]) for k in range(3))
    if not tables or tables[0]["text"] != "arena" or leader is None or dist(tables[0], leader) > 2:
        errs.append("first table marker is not the arena table by the leader")
    for i, m in enumerate(trainers):
        if i + 1 >= len(tables) or dist(tables[i + 1], m) > 3:
            errs.append("table %d is not by trainer %s" % (i + 1, m["kind"]))
    errs += chorus_errors(g.cells)
    for x in (1, w - 2):
        for z in range(1, d - 1):
            if (x, 1, z) not in g.cells:
                errs.append("open y = 1 cell by the side wall at %d,%d" % (x, z))
    # liquids must be closed on every side but the top
    for (x, y, z), s in g.cells.items():
        if s in (M + "water", M + "lava"):
            for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                n = g.get(x + dx, y + dy, z + dz)
                if n is None or passable(n):
                    errs.append("%s leaks at %s" % (s, (x, y, z)))
    # walkable: door -> every player spot (north of each table)
    reach = walk(g, (w // 2, 1, 0))
    for m in g.markers:
        if m["type"] == "table":
            x, y, z = m["pos"]
            if (x, y, z - 1) not in reach:
                errs.append("table %s not reachable" % m["pos"])
    lv = light_map(g)
    dark = [c for c in reach if c[2] > 0 and lv.get(c, 0) < LIGHT_TARGET]
    if dark:
        errs.append("dark cells %s" % dark[:4])
    if known is not None:
        for s in set(g.cells.values()):
            bid = s.split("[")[0]
            if bid.startswith("minecraft:") and bid[10:] not in known:
                errs.append("unknown block " + bid)
            if bid.startswith("tcgshop:") and not (PROJECT / "common/src/main/resources/assets/tcgshop/blockstates" / (bid[8:] + ".json")).exists():
                errs.append("unknown block " + bid)
    return errs, reach, lv


def known_blocks():
    for j in CLIENT_JARS:
        if j.exists():
            with zipfile.ZipFile(j) as z:
                return {n[len("assets/minecraft/blockstates/"):-5] for n in z.namelist() if n.startswith("assets/minecraft/blockstates/")}
    print("warning: 1.21.1 client jar not found, block ids not checked")
    return None


def write(path, obj, compact=False):
    path.parent.mkdir(parents=True, exist_ok=True)
    txt = json.dumps(obj, separators=(",", ":")) if compact else json.dumps(obj, indent=1)
    path.write_text(txt + "\n", encoding="utf-8", newline="\n")


def main():
    known = known_blocks()
    bad = 0
    for gtype in TYPES:
        g = build(gtype)
        errs, reach, lv = check(g, known)
        if errs:
            bad += 1
            print("FAIL", g.id, errs[:6])
        write(OUT / (g.id + ".json"), to_json(g, gtype), compact=True)
        vals = [lv.get(c, 0) for c in reach if c[2] > 0]
        print("%-14s %dx%dx%d blocks=%d palette=%d markers=%d light min=%d avg=%.1f hidden lights=%d" % (
            g.id, g.w, g.h, g.d, len(g.cells), len(set(g.cells.values())), len(g.markers), min(vals), sum(vals) / len(vals),
            g.lights_added))
    write(OUT / "index.json", ["gym_" + t for t in TYPES])
    for gtype in TYPES:
        write(DATA / "worldgen" / "structure" / ("tcg_gym_" + gtype + ".json"), {
            "type": "tcgshop:tcg_gym", "leader": gtype, "biomes": "#tcgshop:has_structure/tcg_gym", "step": "surface_structures",
            "spawn_overrides": {}, "terrain_adaptation": "beard_thin"})
    write(DATA / "worldgen" / "structure_set" / "tcg_gyms.json", {
        "structures": [{"structure": "tcgshop:tcg_gym_" + t, "weight": 1} for t in TYPES],
        "placement": {"type": "minecraft:random_spread", "spacing": 40, "separation": 16, "salt": 963201457}})
    write(DATA / "tags" / "worldgen" / "structure" / "tcg_gyms.json", {"replace": False, "values": ["tcgshop:tcg_gym_" + t for t in TYPES]})
    write(DATA / "tags" / "worldgen" / "biome" / "has_structure" / "tcg_gym.json", {"replace": False, "values": [
        "#minecraft:has_structure/village_plains", "#minecraft:has_structure/village_desert", "#minecraft:has_structure/village_savanna",
        "#minecraft:has_structure/village_snowy", "#minecraft:has_structure/village_taiga", "minecraft:plains", "minecraft:sunflower_plains",
        "minecraft:meadow", "minecraft:forest", "minecraft:birch_forest", "minecraft:flower_forest", "minecraft:cherry_grove", "minecraft:taiga",
        "minecraft:savanna", "minecraft:snowy_plains", "minecraft:desert",
        {"id": "#c:is_plains", "required": False}]})
    print("FAILED designs:", bad) if bad else print("15 gym designs written")
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
