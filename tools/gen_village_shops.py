#!/usr/bin/env python3
"""
1.9.0 (Phase 5): the 70 "Local Card Shop" designs of the village card shops (structure tcgshop:village_card_shop).

Writes common/src/main/resources/data/tcgshop/tcgshop_village_shop/<archetype>_<theme>.json (design JSON v2, see
research_2_0/phase5_contract.md) plus index.json, then runs tools/validate_designs.py on the folder.

14 archetypes x 5 biome themes (2.7.0 added the last six):
  kiosk       corner card shop: flat roof or low hip, striped awning, big shop windows
  cottage     hobby store: gable roof over a front porch, chimney or roof terrace
  townhouse   collector boutique: two storeys, balcony, cornice, staircase to an upstairs lounge
  market      market stall hall: arcade on posts, low hip roof, stall canopies inside
  barn        box warehouse / tournament barn: gambrel roof, hay loft, braced front
  lighthouse  museum shop: round striped tower, gallery deck and a lantern room
  greenhouse  game cafe: glass hall on a timber frame, stepped glass roof, planters and cafe tables
  traincar    pawn and trade car: a railway carriage on a station platform, curved roof, wheel hubs
  pagoda      two swept roofs with upturned corners over a square hall
  dome        round observatory shop under a striped half sphere with a glass slit
  windmill    a mill whose tower grows out of the shop, cloth sails on the front
  arcade      dark box with a stepped neon marquee
  bigtop      striped festival tent on a timber floor
  galleon     a beached trading ship: shop in the hull, cabin, mast and sail
themes (biome palettes): oak (plains), sandstone (desert/badlands), spruce (taiga/snowy), acacia (savanna),
cherry (cherry/jungle/swamp/mangrove). Each theme also swaps roof shapes and details (flat sandstone roofs with
crenels, upturned cherry eaves, chimneys and stone plinths in spruce, thatch ridges in acacia, half-timber in oak).

Frame (ParkDesign convention): authored facing SOUTH, +z = from the street into the building, front/door wall at low z,
y = 0 = solid sub-floor (except the anchor cell), walkable floor at y = 1. Only static blocks without block entities;
displays, keeper, guards and the sign are markers that NpcShopHydrator turns into fixtures and NPCs on the first visit.

Usage:  python -I -X utf8 tools/gen_village_shops.py      (standard library only; deterministic)
"""
import json
import subprocess
import sys
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
OUT = PROJECT / "common" / "src" / "main" / "resources" / "data" / "tcgshop" / "tcgshop_village_shop"

ARCHETYPES = ["kiosk", "cottage", "townhouse", "market", "barn", "lighthouse", "greenhouse", "traincar",
              "pagoda", "dome", "windmill", "arcade", "bigtop", "galleon"]  # 2.7.0: the last six
THEMES = ["oak", "sandstone", "spruce", "acacia", "cherry"]

# focus per design (each archetype gets 5 different focuses; all 7 focuses are used)
FOCUS = {
    "kiosk": ["pocket", "kids", "vintage", "mixed", "modern"],
    "cottage": ["kids", "vintage", "mixed", "pocket", "graded"],
    "townhouse": ["graded", "modern", "vintage", "mixed", "pocket"],
    "market": ["mixed", "warehouse", "kids", "modern", "vintage"],
    "barn": ["warehouse", "mixed", "modern", "kids", "graded"],
    "lighthouse": ["vintage", "graded", "pocket", "warehouse", "mixed"],
    "greenhouse": ["kids", "pocket", "graded", "vintage", "modern"],
    "traincar": ["vintage", "warehouse", "mixed", "kids", "pocket"],
    "pagoda": ["graded", "vintage", "pocket", "mixed", "modern"],
    "dome": ["modern", "graded", "vintage", "pocket", "kids"],
    "windmill": ["mixed", "kids", "warehouse", "vintage", "graded"],
    "arcade": ["pocket", "modern", "kids", "graded", "mixed"],
    "bigtop": ["kids", "mixed", "modern", "warehouse", "vintage"],
    "galleon": ["warehouse", "vintage", "graded", "modern", "pocket"],
}

# display sets per focus (order = placement priority; the first three are required by the contract)
DISPLAYS = {
    "vintage": ["COUNTER", "SHOWCASE", "BOX_SHELF", "CARD_WALL", "DISPLAY_CASE"],
    "modern": ["COUNTER", "SHOWCASE", "BOX_SHELF", "GONDOLA", "PACK_SHELF"],
    "pocket": ["COUNTER", "SHOWCASE", "BOX_PALLET", "CARD_STAND", "PACK_SHELF", "CARD_STAND"],
    "kids": ["COUNTER", "SHOWCASE", "BOX_PALLET", "PACK_SHELF", "CARD_STAND"],
    "graded": ["COUNTER", "SHOWCASE", "BOX_SHELF", "DISPLAY_CASE", "PEDESTAL", "PEDESTAL"],
    "warehouse": ["COUNTER", "SHOWCASE", "BOX_PALLET", "BOX_SHELF", "BOX_PALLET", "BOX_SHELF"],
    "mixed": ["COUNTER", "SHOWCASE", "BOX_SHELF", "PACK_SHELF", "DISPLAY_CASE", "CARD_STAND"],
}
REQUIRED = 3

# DisplayKind sizes (w, h); depth is 1 for every kind used here (shop/DisplayKind.java)
SIZES = {"COUNTER": (2, 1), "SHOWCASE": (1, 3), "BOX_SHELF": (3, 2), "BOX_PALLET": (2, 2), "PACK_SHELF": (3, 3),
         "CARD_WALL": (3, 3), "PEDESTAL": (1, 3), "DISPLAY_CASE": (3, 1), "GONDOLA": (3, 2), "CARD_STAND": (2, 2)}
WALL_KINDS = {"BOX_SHELF", "PACK_SHELF", "CARD_WALL", "SHOWCASE"}

DIRV = {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}
OPP = {"north": "south", "south": "north", "east": "west", "west": "east"}
CCW = {"north": "west", "west": "south", "south": "east", "east": "north"}

# ====================================================================================== names (en, es)
NAMES = {
    "kiosk_oak": ("Meadow Corner Cards", "Cartas de la Esquina del Prado"),
    "kiosk_sandstone": ("Dune Corner Kiosk", "Quiosco de la Duna"),
    "kiosk_spruce": ("Pinecone Card Corner", "Rincón de Cartas Piñón"),
    "kiosk_acacia": ("Savanna Snap Kiosk", "Quiosco Chasquido de la Sabana"),
    "kiosk_cherry": ("Petal Pack Kiosk", "Quiosco de Sobres Pétalo"),
    "cottage_oak": ("Hearthside Hobby Cottage", "Cabaña de Pasatiempos Junto al Fogón"),
    "cottage_sandstone": ("Sunbaked Hobby House", "Casa de Pasatiempos Tostada al Sol"),
    "cottage_spruce": ("Frostpine Hobby Lodge", "Refugio de Pasatiempos Pino Helado"),
    "cottage_acacia": ("Baobab Hobby Hut", "Choza de Pasatiempos Baobab"),
    "cottage_cherry": ("Blossom Hobby Cottage", "Cabaña de Pasatiempos Flor de Cerezo"),
    "townhouse_oak": ("Mint Condition Boutique", "Boutique Estado Impecable"),
    "townhouse_sandstone": ("Oasis Collector's Boutique", "Boutique del Coleccionista Oasis"),
    "townhouse_spruce": ("Northwind Collectibles", "Coleccionables Viento del Norte"),
    "townhouse_acacia": ("Golden Hour Collectibles", "Coleccionables Hora Dorada"),
    "townhouse_cherry": ("Sakura Slab Boutique", "Boutique de Gradeadas Sakura"),
    "market_oak": ("Village Green Card Market", "Mercado de Cartas de la Plaza Verde"),
    "market_sandstone": ("Bazaar of a Thousand Packs", "Bazar de los Mil Sobres"),
    "market_spruce": ("Timberline Trading Hall", "Salón de Intercambio Límite del Bosque"),
    "market_acacia": ("Sunset Swap Market", "Mercado de Trueque del Atardecer"),
    "market_cherry": ("Lantern Row Card Market", "Mercado de Cartas Calle de Faroles"),
    "barn_oak": ("Red Barn Box Depot", "Depósito de Cajas Granero Rojo"),
    "barn_sandstone": ("Caravan Box Warehouse", "Almacén de Cajas de la Caravana"),
    "barn_spruce": ("Lumberjack Tournament Barn", "Granero de Torneos del Leñador"),
    "barn_acacia": ("Ranch House Booster Barn", "Granero de Sobres del Rancho"),
    "barn_cherry": ("Orchard Tournament Hall", "Salón de Torneos del Huerto"),
    "lighthouse_oak": ("Beacon Point Card Museum", "Museo de Cartas Punta Faro"),
    "lighthouse_sandstone": ("Mirage Tower Museum Shop", "Tienda Museo Torre Espejismo"),
    "lighthouse_spruce": ("Polar Light Card Museum", "Museo de Cartas Luz Polar"),
    "lighthouse_acacia": ("Lionsrock Lighthouse Shop", "Tienda del Faro Roca del León"),
    "lighthouse_cherry": ("Moonpetal Tower Museum", "Museo Torre Pétalo de Luna"),
    "greenhouse_oak": ("Sprout & Shuffle Cafe", "Café Brote y Barajeo"),
    "greenhouse_sandstone": ("Cactus Bloom Game Cafe", "Café de Juegos Flor de Cactus"),
    "greenhouse_spruce": ("Evergreen Game Conservatory", "Invernadero de Juegos Siempreverde"),
    "greenhouse_acacia": ("Savanna Glasshouse Cafe", "Café Invernadero de la Sabana"),
    "greenhouse_cherry": ("Hanami Game Cafe", "Café de Juegos Hanami"),
    "traincar_oak": ("Whistle Stop Traders", "Comerciantes de la Parada Silbato"),
    "traincar_sandstone": ("Desert Express Pawn & Trade", "Empeño y Trueque Expreso del Desierto"),
    "traincar_spruce": ("Snowline Rail Traders", "Comerciantes Ferroviarios Línea de Nieve"),
    "traincar_acacia": ("Safari Line Swap Car", "Vagón de Trueque Línea Safari"),
    "traincar_cherry": ("Blossom Express Card Car", "Vagón de Cartas Expreso Florido"),
    "pagoda_oak": ("Quiet Bell Card Pagoda", "Pagoda de Cartas Campana Serena"),
    "pagoda_sandstone": ("Sunstone Card Pagoda", "Pagoda de Cartas Piedra del Sol"),
    "pagoda_spruce": ("Snowbell Card Pagoda", "Pagoda de Cartas Campanilla de Nieve"),
    "pagoda_acacia": ("Ember Roof Card Pagoda", "Pagoda de Cartas Techo de Brasa"),
    "pagoda_cherry": ("Falling Petal Card Pagoda", "Pagoda de Cartas Pétalo que Cae"),
    "dome_oak": ("Skylight Card Observatory", "Observatorio de Cartas Claraboya"),
    "dome_sandstone": ("Desert Star Observatory", "Observatorio Estrella del Desierto"),
    "dome_spruce": ("Northern Dome Cards", "Cartas Domo del Norte"),
    "dome_acacia": ("Copper Moon Observatory", "Observatorio Luna de Cobre"),
    "dome_cherry": ("Spring Sky Card Dome", "Domo de Cartas Cielo de Primavera"),
    "windmill_oak": ("Old Mill Card Shop", "Tienda de Cartas del Viejo Molino"),
    "windmill_sandstone": ("Hot Wind Mill Cards", "Cartas Molino Viento Caliente"),
    "windmill_spruce": ("Pine Mill Traders", "Comerciantes del Molino de Pino"),
    "windmill_acacia": ("Tall Grass Mill Cards", "Cartas Molino Hierba Alta"),
    "windmill_cherry": ("Pink Mill Card Shop", "Tienda de Cartas del Molino Rosa"),
    "arcade_oak": ("Extra Turn Arcade", "Arcade Turno Extra"),
    "arcade_sandstone": ("Neon Dune Arcade", "Arcade Duna de Neón"),
    "arcade_spruce": ("Cold Glow Arcade", "Arcade Brillo Frío"),
    "arcade_acacia": ("Sundown Arcade", "Arcade Puesta de Sol"),
    "arcade_cherry": ("Bubblegum Arcade", "Arcade Chicle"),
    "bigtop_oak": ("Traveling Card Fair", "Feria Ambulante de Cartas"),
    "bigtop_sandstone": ("Oasis Card Fair", "Feria de Cartas del Oasis"),
    "bigtop_spruce": ("Winter Card Fair", "Feria de Cartas de la Nieve"),
    "bigtop_acacia": ("Golden Tent Card Fair", "Feria de Cartas Carpa Dorada"),
    "bigtop_cherry": ("Garden Card Fair", "Feria de Cartas del Jardín"),
    "galleon_oak": ("The Dry Dock Cards", "Cartas del Dique Seco"),
    "galleon_sandstone": ("The Sand Galleon", "El Galeón de Arena"),
    "galleon_spruce": ("The Icebound Trader", "El Mercante Atrapado en el Hielo"),
    "galleon_acacia": ("The Grassland Galleon", "El Galeón de la Pradera"),
    "galleon_cherry": ("The Blossom Galleon", "El Galeón Florido"),
}

# ====================================================================================== block families / themes

STONE_FAMILIES = {
    "cobblestone": ("cobblestone", "cobblestone_stairs", "cobblestone_slab"),
    "stone_brick": ("stone_bricks", "stone_brick_stairs", "stone_brick_slab"),
    "mossy_stone_brick": ("mossy_stone_bricks", "mossy_stone_brick_stairs", "mossy_stone_brick_slab"),
    "sandstone": ("sandstone", "sandstone_stairs", "sandstone_slab"),
    "smooth_sandstone": ("smooth_sandstone", "smooth_sandstone_stairs", "smooth_sandstone_slab"),
    "red_sandstone": ("red_sandstone", "red_sandstone_stairs", "red_sandstone_slab"),
    "deepslate_tile": ("deepslate_tiles", "deepslate_tile_stairs", "deepslate_tile_slab"),
    "mud_brick": ("mud_bricks", "mud_brick_stairs", "mud_brick_slab"),
    "brick": ("bricks", "brick_stairs", "brick_slab"),
    "polished_andesite": ("polished_andesite", "polished_andesite_stairs", "polished_andesite_slab"),
    "polished_granite": ("polished_granite", "polished_granite_stairs", "polished_granite_slab"),
}


def fam(name):
    if name in STONE_FAMILIES:
        f, s, sl = STONE_FAMILIES[name]
        return {"full": f, "stairs": s, "slab": sl}
    return {"full": name + "_planks", "stairs": name + "_stairs", "slab": name + "_slab"}


THEME = {
    "oak": dict(wood="oak", log="oak_log", strip="stripped_oak_log", wall="white_terracotta", wall2="oak_planks",
                base=fam("cobblestone"), roof=fam("spruce"), floor="spruce_planks", floor2="oak_planks",
                accent="red", accent2="white", glass="glass_pane", tint="glass_pane", gblock="glass",
                yard="grass_block", path="dirt_path", plants=["poppy", "dandelion", "short_grass", "cornflower"],
                potted=["potted_red_tulip", "potted_oxeye_daisy", "potted_poppy"], leaves="oak_leaves",
                light="lantern", foundation="cobblestone", band="red_terracotta"),
    "sandstone": dict(wood="jungle", log="cut_sandstone", strip="chiseled_sandstone", wall="smooth_sandstone",
                      wall2="cut_sandstone", base=fam("sandstone"), roof=fam("smooth_sandstone"),
                      floor="smooth_sandstone", floor2="birch_planks", accent="cyan", accent2="orange",
                      glass="glass_pane", tint="white_stained_glass_pane", gblock="white_stained_glass",
                      yard="sand", path="cut_sandstone", plants=["dead_bush"],
                      potted=["potted_cactus", "potted_dead_bush"], leaves="jungle_leaves",
                      light="lantern", foundation="sandstone", band="cyan_terracotta"),
    "spruce": dict(wood="spruce", log="spruce_log", strip="stripped_spruce_log", wall="spruce_planks",
                   wall2="stripped_spruce_log", base=fam("cobblestone"), roof=fam("dark_oak"),
                   floor="dark_oak_planks", floor2="spruce_planks", accent="blue", accent2="white",
                   glass="glass_pane", tint="light_blue_stained_glass_pane", gblock="light_blue_stained_glass",
                   yard="podzol", path="coarse_dirt", plants=["fern", "sweet_berry_bush"],
                   potted=["potted_fern", "potted_spruce_sapling"], leaves="spruce_leaves",
                   light="lantern", foundation="cobblestone", band="blue_terracotta"),
    "acacia": dict(wood="acacia", log="acacia_log", strip="stripped_acacia_log", wall="terracotta",
                   wall2="orange_terracotta", base=fam("mud_brick"), roof=fam("acacia"),
                   floor="acacia_planks", floor2="packed_mud", accent="yellow", accent2="orange",
                   glass="glass_pane", tint="yellow_stained_glass_pane", gblock="yellow_stained_glass",
                   yard="grass_block", path="dirt_path", plants=["short_grass", "dead_bush", "short_grass"],
                   potted=["potted_acacia_sapling", "potted_dead_bush"], leaves="acacia_leaves",
                   light="lantern", foundation="mud_bricks", band="yellow_terracotta"),
    "cherry": dict(wood="cherry", log="cherry_log", strip="stripped_cherry_log", wall="calcite",
                   wall2="cherry_planks", base=fam("stone_brick"), roof=fam("deepslate_tile"),
                   floor="bamboo_mosaic", floor2="cherry_planks", accent="pink", accent2="white",
                   glass="glass_pane", tint="pink_stained_glass_pane", gblock="pink_stained_glass",
                   yard="grass_block", path="gravel", plants=["pink_petals", "pink_tulip", "pink_petals"],
                   potted=["potted_cherry_sapling", "potted_pink_tulip"], leaves="cherry_leaves",
                   light="pearlescent_froglight", foundation="stone_bricks", band="pink_terracotta"),
}

# ====================================================================================== block states


def S(name, **props):
    return (name, tuple(sorted((k, str(v).lower()) for k, v in props.items())))


def sname(st):
    return st[0]


def sprops(st):
    return dict(st[1])


def with_props(st, **kw):
    p = sprops(st)
    p.update({k: str(v).lower() for k, v in kw.items()})
    return (st[0], tuple(sorted(p.items())))


def sstr(st):
    name, props = st
    full = name if ":" in name else "minecraft:" + name
    return full + ("[" + ",".join(f"{k}={v}" for k, v in props) + "]" if props else "")


NONFULL = ("stairs", "slab", "pane", "fence", "door", "trapdoor", "_wall", "carpet", "lantern", "torch", "potted",
           "flower_pot", "button", "rail", "ladder", "sign", "iron_bars", "petals", "poppy", "dandelion", "tulip",
           "daisy", "cornflower", "short_grass", "fern", "dead_bush", "sapling", "candle", "chain", "rod", "leaves",
           "air", "dirt_path", "azalea", "pressure_plate", "cauldron", "anvil", "composter", "bell", "snow", "cactus",
           "sweet_berry", "lectern", "grindstone", "stonecutter", "end_rod", "scaffolding")
WALKABLE = ("carpet", "pressure_plate", "petals", "short_grass", "poppy", "dandelion", "tulip", "cornflower", "rail",
            "fern", "dead_bush")


def is_full(st):
    if st is None:
        return False
    n = st[0]
    return not any(t in n for t in NONFULL)


def walk_through(st):
    return st is None or any(t in st[0] for t in WALKABLE)


# ====================================================================================== builder


class Design:
    def __init__(self, arche, theme, w, h, d):
        self.arche, self.theme, self.w, self.h, self.d = arche, theme, w, h, d
        self.id = f"{arche}_{theme}"
        self.focus = FOCUS[arche][THEMES.index(theme)]
        self.T = THEME[theme]
        self.cells = {}
        self.markers = []
        self.inside = set()        # (x, z) interior floor cells of the ground floor
        self.reserved = set()      # (x, z) cells kept free (door approach, stairs landing...)
        self.doors = []            # (x, z, outward_dir)
        self.ceil = 5              # first ceiling y over the ground floor
        self.sign = None           # (x, y, z) sign marker (outside, facing north)
        self.occupied = set()      # (x, y, z) display parts
        self.fronts = set()        # (x, z) cells in front of displays (aisles)
        self.anchor = None

    def inb(self, x, y, z):
        return 0 <= x < self.w and 0 <= y < self.h and 0 <= z < self.d

    def put(self, x, y, z, st):
        if not self.inb(x, y, z):
            raise ValueError(f"{self.id}: block out of bounds {x},{y},{z} {st}")
        if st is None:
            self.cells.pop((x, y, z), None)
        else:
            self.cells[(x, y, z)] = st

    def get(self, x, y, z):
        return self.cells.get((x, y, z))

    def box(self, x0, y0, z0, x1, y1, z1, st):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.put(x, y, z, st)

    def ring(self, x0, z0, x1, z1, y0, y1, st):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.put(x, y, z0, st)
                self.put(x, y, z1, st)
            for z in range(z0, z1 + 1):
                self.put(x0, y, z, st)
                self.put(x1, y, z, st)

    def marker(self, typ, x, y, z, facing="north", kind="", floor=0, text=""):
        self.markers.append({"type": typ, "pos": [x, y, z], "facing": facing, "kind": kind, "floor": floor, "text": text})

    # ---------------------------------------------------------------- common parts
    def door(self, x, z, out="north", wood=None, hinge="left"):
        wood = wood or self.T["wood"]
        facing = OPP[out]  # as if placed by a player walking in from the street
        self.put(x, 1, z, S(wood + "_door", facing=facing, half="lower", hinge=hinge, open="false", powered="false"))
        self.put(x, 2, z, S(wood + "_door", facing=facing, half="upper", hinge=hinge, open="false", powered="false"))
        self.doors.append((x, z, out))
        self.marker("door", x, 1, z, facing=out)
        dx, dz = DIRV[out]
        for k in (1, 2):  # keep the approach inside free
            self.reserved.add((x - dx * k, z - dz * k))

    def pane(self, x, y, z, glass=None):
        self.put(x, y, z, S(glass or self.T["glass"]))

    def hang(self, x, y, z):
        light = self.T["light"]
        if light == "lantern":
            self.put(x, y, z, S("lantern", hanging="true"))
        else:
            self.put(x, y, z, S(light, axis="y"))

    def stairs(self, fam_, facing, half="bottom"):
        return S(fam_["stairs"], facing=facing, half=half, shape="straight")

    def slab(self, fam_, typ="bottom"):
        return S(fam_["slab"], type=typ)

    def plant(self, x, z, i=0):
        """A plant on the yard at y = 1 (only where the yard block can hold it)."""
        p = self.T["plants"][i % len(self.T["plants"])]
        if p == "pink_petals":
            self.put(x, 1, z, S("pink_petals", facing=["north", "east", "south", "west"][i % 4], flower_amount=1 + i % 4))
        elif p == "sweet_berry_bush":
            self.put(x, 1, z, S("sweet_berry_bush", age=2))
        else:
            self.put(x, 1, z, S(p))

    def potted(self, x, y, z, i=0):
        self.put(x, y, z, S(self.T["potted"][i % len(self.T["potted"])]))

    def leaves(self):
        return S(self.T["leaves"], persistent="true")


# ====================================================================================== archetypes


def yard(b, z_rows):
    """y = 0 everywhere: yard, with a path from the door(s) to the street."""
    T = b.T
    for x in range(b.w):
        for z in range(b.d):
            if (x, 0, z) not in b.cells:
                b.put(x, 0, z, S(T["yard"]) if T["yard"] != "podzol" else S("podzol", snowy="false"))
    for (x, z, out) in b.doors:
        if out != "north":
            continue
        for zz in range(0, z):
            if b.get(x, 0, zz) and sname(b.get(x, 0, zz)) in (T["yard"], "podzol"):
                b.put(x, 0, zz, S(T["path"]))


def kiosk(theme):
    b = Design("kiosk", theme, 9, 7, 9)
    T = b.T
    # floor and walls (x 0..8, z 1..8), interior x 1..7, z 2..7
    b.box(0, 0, 1, 8, 0, 8, S(T["floor"]))
    b.ring(0, 1, 8, 8, 1, 1, S(T["base"]["full"]))
    b.ring(0, 1, 8, 8, 2, 4, S(T["wall"]))
    for (x, z) in ((0, 1), (8, 1), (0, 8), (8, 8)):
        b.box(x, 1, z, x, 4, z, S(T["log"], axis="y") if theme != "sandstone" else S(T["log"]))
    # big shop windows either side of the door, small side windows
    for x in (1, 2, 3, 5, 6, 7):
        for y in (2, 3):
            b.pane(x, y, 1)
    for z in (4, 5):
        for y in (2, 3):
            b.pane(0, y, z)
            b.pane(8, y, z)
    b.door(4, 1)
    # sign band over the windows
    for x in range(1, 8):
        b.put(x, 4, 1, S(T["band"] if x % 2 else T["accent2"] + "_terracotta"))
    b.sign = (4, 3, 0)
    # roof
    if theme in ("oak", "sandstone"):
        b.box(0, 5, 1, 8, 5, 8, S(T["roof"]["full"] if theme == "oak" else T["base"]["full"]))
        for x in range(9):
            for z in (1, 8):
                b.put(x, 6, z, b.slab(T["base"]) if theme == "oak" or x % 2 == 0 else None)
        for z in range(2, 8):
            for x in (0, 8):
                b.put(x, 6, z, b.slab(T["base"]) if theme == "oak" or z % 2 == 0 else None)
    else:
        b.box(0, 5, 1, 8, 5, 8, S(T["roof"]["full"]))
        for x in range(9):
            b.put(x, 5, 1, b.stairs(T["roof"], "south"))
            b.put(x, 5, 8, b.stairs(T["roof"], "north"))
        for z in range(1, 9):
            b.put(0, 5, z, b.stairs(T["roof"], "east"))
            b.put(8, 5, z, b.stairs(T["roof"], "west"))
        b.box(1, 6, 2, 7, 6, 7, b.slab(T["roof"]))
        if theme == "cherry":  # upturned corner eaves
            for (x, z, f) in ((0, 1, "north"), (8, 1, "north"), (0, 8, "south"), (8, 8, "south")):
                b.put(x, 6, z, b.stairs(T["roof"], f, "top"))
    # striped awning over the windows
    for x in range(1, 8):
        b.put(x, 4, 0, S((T["accent"] if x % 2 else T["accent2"]) + "_wool"))
    # flowers / potted plants by the door
    b.plant(1, 0, 0)
    b.plant(7, 0, 1)
    b.inside = {(x, z) for x in range(1, 8) for z in range(2, 8)}
    b.ceil = 5
    b.lights = [(2, 4, 4), (6, 4, 4), (4, 4, 6)]
    return b


def cottage(theme):
    b = Design("cottage", theme, 11, 10, 10)
    T = b.T
    # building x 0..10, z 2..8; porch z 0..1
    b.box(0, 0, 2, 10, 0, 8, S(T["floor"]))
    b.box(0, 0, 1, 10, 0, 1, S(T["wood"] + "_planks"))
    b.ring(0, 2, 10, 8, 1, 1, S(T["base"]["full"]))
    b.ring(0, 2, 10, 8, 2, 4, S(T["wall"]))
    frame = S(T["log"], axis="y") if theme != "sandstone" else S(T["log"])
    for x in (0, 5, 10):
        for z in (2, 8):
            if x == 5 and z == 2:
                continue
            b.box(x, 1, z, x, 4, z, frame)
    if theme == "oak":  # half-timber beams
        for x in range(0, 11):
            b.put(x, 4, 2, S(T["strip"], axis="x"))
            b.put(x, 4, 8, S(T["strip"], axis="x"))
    for x in (2, 3, 7, 8):
        for y in (2, 3):
            b.pane(x, y, 2)
            b.pane(x, y, 8)
    for z in (4, 6):
        for y in (2, 3):
            b.pane(0, y, z)
            b.pane(10, y, z)
    b.door(5, 2)
    b.sign = (5, 3, 1)
    # ceiling (attic floor)
    b.box(1, 5, 3, 9, 5, 7, S(T["wood"] + "_planks"))
    R = T["roof"]
    if theme == "sandstone":
        # flat roof with a crenellated parapet and a shaded roof terrace
        b.box(0, 5, 1, 10, 5, 8, S(T["wall2"]))
        for x in range(11):
            for z in (1, 8):
                b.put(x, 6, z, S(T["base"]["full"]) if x % 2 == 0 else b.slab(T["base"]))
        for z in range(2, 8):
            for x in (0, 10):
                b.put(x, 6, z, S(T["base"]["full"]) if z % 2 == 0 else b.slab(T["base"]))
        for (x, z) in ((3, 4), (7, 4), (3, 7), (7, 7)):
            b.box(x, 6, z, x, 7, z, S(T["wood"] + "_fence"))
        b.box(3, 8, 4, 7, 8, 7, b.slab(fam(T["wood"])))
    else:
        # gable roof, ridge along x; overhang over the porch (z 1) and the back (z 9)
        for x in range(11):
            for (y, zf, zb) in ((5, 1, 9), (6, 2, 8), (7, 3, 7), (8, 4, 6)):
                b.put(x, y, zf, b.stairs(R, "south"))
                b.put(x, y, zb, b.stairs(R, "north"))
            b.put(x, 8, 5, S(R["full"]) if theme != "acacia" else S("hay_block", axis="x"))
            b.put(x, 9, 5, b.slab(R) if theme != "acacia" else None)
            # gable ends (x 0 and 10) are filled up to the roof
        for x in (0, 10):
            for (y, z0, z1) in ((5, 2, 8), (6, 3, 7), (7, 4, 6)):
                for z in range(z0, z1 + 1):
                    b.put(x, y, z, S(T["wall"]) if theme != "oak" else S(T["wall2"]))
            b.pane(x, 6, 5)
        if theme == "cherry":  # upturned ridge ends
            b.put(0, 9, 5, b.stairs(R, "east", "top"))
            b.put(10, 9, 5, b.stairs(R, "west", "top"))
        if theme in ("spruce", "oak"):  # chimney through the back slope
            for y in range(5, 10):
                b.put(8, y, 7, S("bricks" if theme == "oak" else "cobblestone"))
    # porch posts and a bench
    for x in (1, 9):
        b.box(x, 1, 1, x, 4, 1, S(T["wood"] + "_fence"))
    if theme == "sandstone":
        for x in (1, 9):
            b.put(x, 5, 1, S(T["wall2"]))
    b.put(2, 1, 1, b.stairs(fam(T["wood"]), "south"))
    b.put(8, 1, 1, b.stairs(fam(T["wood"]), "south"))
    for i, x in enumerate((0, 2, 3, 7, 8, 10)):
        b.plant(x, 0, i)
    b.inside = {(x, z) for x in range(1, 10) for z in range(3, 8)}
    b.ceil = 5
    b.lights = [(3, 4, 5), (7, 4, 5)]
    return b


def townhouse(theme):
    b = Design("townhouse", theme, 9, 10, 11)
    T = b.T
    # building x 0..8, z 1..10; ground y 1..4, floor y 5, upper y 6..8, roof y 9 (sandstone: roof y 8 + crenels y 9)
    b.box(0, 0, 1, 8, 0, 10, S(T["floor"]))
    b.ring(0, 1, 8, 10, 1, 1, S(T["base"]["full"]))
    b.ring(0, 1, 8, 10, 2, 4, S(T["wall"]))
    top = 8 if theme == "sandstone" else 9
    upper = S(T["wall2"]) if theme in ("oak", "acacia", "cherry") else S(T["wall"])
    b.ring(0, 1, 8, 10, 5, top - 1, upper)
    if theme == "acacia":  # terracotta stripes
        b.ring(0, 1, 8, 10, 6, 6, S("orange_terracotta"))
        b.ring(0, 1, 8, 10, 3, 3, S("orange_terracotta"))
    frame = S(T["log"], axis="y") if theme != "sandstone" else S(T["log"])
    for (x, z) in ((0, 1), (8, 1), (0, 10), (8, 10)):
        b.box(x, 1, z, x, top - 1, z, frame)
    if theme in ("oak", "cherry"):  # half-timber upper floor
        for x in range(9):
            b.put(x, 5, 1, S(T["strip"], axis="x"))
            b.put(x, 5, 10, S(T["strip"], axis="x"))
        for z in range(1, 11):
            b.put(0, 5, z, S(T["strip"], axis="z"))
            b.put(8, 5, z, S(T["strip"], axis="z"))
    # upstairs floor
    b.box(1, 5, 2, 7, 5, 9, S(T["floor2"]))
    # ground floor windows and door
    for x in (1, 2, 3, 5, 6, 7):
        for y in (2, 3):
            b.pane(x, y, 1)
    for z in (4, 7):
        for y in (2, 3):
            b.pane(0, y, z)
            b.pane(8, y, z)
    b.door(4, 1)
    b.sign = (4, 3, 0)
    # upper windows, balcony door
    for x in (2, 6):
        for y in (6, 7):
            b.pane(x, y, 1)
    b.put(4, 6, 1, S(T["wood"] + "_door", facing="north", half="lower", hinge="left", open="false", powered="false"))
    b.put(4, 7, 1, S(T["wood"] + "_door", facing="north", half="upper", hinge="left", open="false", powered="false"))
    for z in (3, 5, 8):
        b.pane(0, 7, z)
        b.pane(8, 7, z)
    # balcony over the door
    for x in range(2, 7):
        b.put(x, 5, 0, b.slab(T["base"], "top"))
        b.put(x, 6, 0, S(T["wood"] + "_fence"))
    # roof + cornice
    R = T["roof"]
    b.box(0, top, 1, 8, top, 10, S(R["full"]))
    for x in range(9):
        b.put(x, top - 1, 0, b.stairs(R, "south", "top"))
    if theme == "sandstone":
        for x in range(9):
            for z in (1, 10):
                b.put(x, 9, z, S(T["base"]["full"]) if x % 2 == 0 else None)
        for z in range(2, 10):
            for x in (0, 8):
                b.put(x, 9, z, S(T["base"]["full"]) if z % 2 == 1 else None)
    # staircase along the east wall: y 1..5 rising to the north, hole in the upstairs floor above it
    for i, (y, z) in enumerate(((1, 8), (2, 7), (3, 6), (4, 5), (5, 4))):
        b.put(7, y, z, b.stairs(fam(T["wood"]), "north"))
    b.put(7, 5, 5, None)
    b.put(7, 5, 6, None)
    b.put(6, 6, 5, S(T["wood"] + "_fence"))
    b.put(6, 6, 6, S(T["wood"] + "_fence"))
    b.put(7, 6, 7, S(T["wood"] + "_fence"))
    for z in range(4, 9):
        b.reserved.add((7, z))
    # upstairs lounge: two play tables (fence + pressure plate), stools, bookshelves, a rug
    for (x, z) in ((3, 4), (3, 8)):
        b.put(x, 6, z, S(T["wood"] + "_fence"))
        b.put(x, 7, z, S(T["wood"] + "_pressure_plate"))
        b.put(x - 1, 6, z, b.stairs(fam(T["wood"]), "east"))
        b.put(x + 1, 6, z, b.stairs(fam(T["wood"]), "west"))
    for z in (2, 9):
        b.put(1, 6, z, S("bookshelf"))
    for x in range(2, 5):
        for z in range(5, 8):
            b.put(x, 6, z, S(T["accent"] + "_carpet"))
    b.put(1, 6, 6, S(T["light"], axis="y") if T["light"] != "lantern" else S("lantern", hanging="false"))
    b.put(1, 6, 5, S(T["wood"] + "_planks"))
    b.put(1, 7, 5, S("lantern", hanging="false"))
    b.plant(0, 0, 0)
    b.plant(8, 0, 1)
    b.inside = {(x, z) for x in range(1, 8) for z in range(2, 10)}
    b.ceil = 5
    b.lights = [(2, 4, 3), (2, 4, 8), (5, 4, 6)]
    return b


def market(theme):
    b = Design("market", theme, 13, 8, 11)
    T = b.T
    # walls x 1..11, z 2..9; arcade porch z 0..1; overhang x 0 / 12 and z 10
    b.box(1, 0, 2, 11, 0, 9, S(T["floor"]))
    b.box(1, 0, 0, 11, 0, 1, S(T["path"] if T["path"] not in ("gravel", "coarse_dirt") else T["base"]["full"]))
    b.ring(1, 2, 11, 9, 1, 1, S(T["base"]["full"]))
    b.ring(1, 2, 11, 9, 2, 4, S(T["wall"]))
    frame = S(T["log"], axis="y") if theme != "sandstone" else S(T["log"])
    for x in (1, 6, 11):
        for z in (2, 9):
            if (x, z) != (6, 2):
                b.box(x, 1, z, x, 4, z, frame)
    for x in (2, 3, 4, 8, 9, 10):
        for y in (2, 3):
            b.pane(x, y, 2)
    for z in (4, 7):
        for y in (2, 3):
            b.pane(1, y, z)
            b.pane(11, y, z)
    b.door(6, 2)
    b.sign = (6, 3, 1)
    # arcade posts at z 0
    for x in (1, 4, 8, 11):
        b.box(x, 1, 0, x, 4, 0, frame)
    R = T["roof"]
    if theme == "sandstone":
        # flat roof, crenellated parapet and a stepped dome over the middle
        b.box(0, 5, 0, 12, 5, 10, S(T["wall2"]))
        for x in range(13):
            for z in (0, 10):
                b.put(x, 6, z, S(T["base"]["full"]) if x % 2 == 0 else None)
        for z in range(1, 10):
            for x in (0, 12):
                b.put(x, 6, z, S(T["base"]["full"]) if z % 2 == 0 else None)
        b.box(4, 6, 3, 8, 6, 7, S(T["wall"]))
        b.box(5, 7, 4, 7, 7, 6, S(T["band"]))
        for x in range(4, 9):
            b.put(x, 7, 3, b.stairs(T["base"], "south"))
            b.put(x, 7, 7, b.stairs(T["base"], "north"))
        for z in range(4, 7):
            b.put(4, 7, z, b.stairs(T["base"], "east"))
            b.put(8, 7, z, b.stairs(T["base"], "west"))
        b.put(6, 7, 5, S(T["log"]))
    else:
        b.box(1, 5, 1, 11, 5, 9, S(R["full"]))
        for x in range(13):
            b.put(x, 5, 0, b.stairs(R, "south"))
            b.put(x, 5, 10, b.stairs(R, "north"))
        for z in range(0, 11):
            b.put(0, 5, z, b.stairs(R, "east"))
            b.put(12, 5, z, b.stairs(R, "west"))
        b.box(2, 6, 2, 10, 6, 8, S(R["full"]))
        for x in range(1, 12):
            b.put(x, 6, 1, b.stairs(R, "south"))
            b.put(x, 6, 9, b.stairs(R, "north"))
        for z in range(1, 10):
            b.put(1, 6, z, b.stairs(R, "east"))
            b.put(11, 6, z, b.stairs(R, "west"))
        for x in range(2, 11):
            b.put(x, 7, 2, b.stairs(R, "south"))
            b.put(x, 7, 8, b.stairs(R, "north"))
        for z in range(2, 9):
            b.put(2, 7, z, b.stairs(R, "east"))
            b.put(10, 7, z, b.stairs(R, "west"))
        b.box(3, 7, 3, 9, 7, 7, b.slab(R))
        if theme == "cherry":  # upturned eaves at the four corners
            for (x, z, f) in ((0, 0, "north"), (12, 0, "north"), (0, 10, "south"), (12, 10, "south")):
                b.put(x, 6, z, b.stairs(R, f, "top"))
        if theme == "acacia":
            b.box(3, 7, 5, 9, 7, 5, S("hay_block", axis="x"))
    # stall canopies inside along both side walls (y 4, clear of every display)
    for z in range(3, 9):
        c = T["accent"] if z % 2 else T["accent2"]
        b.put(2, 4, z, S(c + "_wool"))
        b.put(10, 4, z, S(c + "_wool"))
    # crates and plants in the arcade
    b.put(2, 1, 0, S("hay_block", axis="y") if theme in ("acacia", "oak") else S(T["wood"] + "_planks"))
    b.put(10, 1, 0, S(T["wood"] + "_planks"))
    b.potted(10, 2, 0, 1)
    b.potted(2, 2, 0, 0)
    b.inside = {(x, z) for x in range(2, 11) for z in range(3, 9)}
    b.ceil = 5
    b.lights = [(4, 4, 5), (8, 4, 5), (6, 4, 7)]
    return b


def barn(theme):
    b = Design("barn", theme, 13, 10, 12)
    T = b.T
    # walls x 1..11, z 1..11; interior x 2..10, z 2..10; loft floor y 5; gambrel roof y 5..9
    body = S(T["band"]) if theme in ("oak", "spruce") else S(T["wall"])
    if theme == "spruce":
        body = S("spruce_planks")
    if theme == "oak":
        body = S("red_terracotta")
    b.box(1, 0, 1, 11, 0, 11, S(T["floor2"] if theme != "sandstone" else T["floor"]))
    b.ring(1, 1, 11, 11, 1, 1, S(T["base"]["full"]))
    b.ring(1, 1, 11, 11, 2, 4, body)
    frame = S(T["strip"], axis="y") if theme != "sandstone" else S(T["log"])
    for (x, z) in ((1, 1), (11, 1), (1, 11), (11, 11), (1, 6), (11, 6)):
        b.box(x, 1, z, x, 4, z, frame)
    # braced front: white trim X panels either side of the door
    trim = S(T["strip"], axis="y") if theme != "sandstone" else S(T["wall2"])
    for x in (3, 4, 8, 9):
        b.put(x, 2, 1, trim if x in (3, 9) else body)
        b.put(x, 3, 1, trim if x in (4, 8) else body)
    for z in (3, 4, 8, 9):
        for y in (2, 3):
            b.pane(1, y, z)
            b.pane(11, y, z)
    b.door(6, 1)
    # a wide barn door frame
    for y in (1, 2, 3):
        b.put(5, y, 1, S(T["log"], axis="y") if theme != "sandstone" else S(T["log"]))
        b.put(7, y, 1, S(T["log"], axis="y") if theme != "sandstone" else S(T["log"]))
    b.put(6, 3, 1, S(T["wood"] + "_planks"))
    b.sign = (6, 4, 0)
    R = T["roof"]
    profile = {5: [(0, "S", "east"), (1, "F", None), (11, "F", None), (12, "S", "west")],
               6: [(1, "S", "east"), (2, "F", None), (10, "F", None), (11, "S", "west")],
               7: [(2, "S", "east"), (3, "S", "east"), (9, "S", "west"), (10, "S", "west")],
               8: [(4, "S", "east"), (5, "S", "east"), (6, "F", None), (7, "S", "west"), (8, "S", "west")],
               9: [(6, "H", None)]}
    for z in range(1, 12):
        for y, row in profile.items():
            for (x, t, f) in row:
                if t == "S":
                    b.put(x, y, z, b.stairs(R, f))
                elif t == "F":
                    b.put(x, y, z, S(R["full"]))
                else:
                    b.put(x, y, z, b.slab(R) if theme != "acacia" else S("hay_block", axis="z"))
    gable = {5: range(2, 11), 6: range(3, 10), 7: range(4, 9)}
    for z in (1, 11):
        for y, xs in gable.items():
            for x in xs:
                b.put(x, y, z, body)
        b.put(6, 7, z, S(T["wood"] + "_trapdoor", facing="north" if z == 1 else "south", half="bottom", open="true",
                         powered="false"))
        b.put(6, 6, z, S(T["accent2"] + "_terracotta") if theme != "spruce" else S("white_terracotta"))
    # loft floor and hay
    b.box(2, 5, 2, 10, 5, 10, S(T["wood"] + "_planks"))
    for (x, z) in ((2, 2), (3, 2), (2, 3), (10, 10), (9, 10), (10, 9), (10, 2)):
        b.put(x, 6, z, S("hay_block", axis="y"))
    b.put(2, 7, 2, S("hay_block", axis="x"))
    if theme == "cherry":  # blossom tree stump by the door
        b.put(0, 1, 0, S("cherry_log", axis="y"))
        b.put(0, 2, 0, b.leaves())
    if theme == "sandstone":
        for x in (0, 12):
            b.put(x, 1, 0, S("cut_sandstone"))
            b.potted(x, 2, 0, 0)
    for i, x in enumerate((2, 3, 9, 10)):
        b.plant(x, 0, i)
    b.inside = {(x, z) for x in range(2, 11) for z in range(2, 11)}
    b.ceil = 5
    b.lights = [(4, 4, 4), (8, 4, 4), (4, 4, 8), (8, 4, 8)]
    return b


def lighthouse(theme):
    b = Design("lighthouse", theme, 11, 10, 12)
    T = b.T
    cx, cz = 5, 6

    def inside(x, z, r2=26.0):
        return (x - cx) ** 2 + (z - cz) ** 2 <= r2

    disk = {(x, z) for x in range(11) for z in range(12) if inside(x, z)}
    wall = {(x, z) for (x, z) in disk if any((x + dx, z + dz) not in disk for dx, dz in DIRV.values())}
    interior = disk - wall
    stripes = {"oak": ("white_terracotta", "blue_terracotta"), "sandstone": ("smooth_sandstone", "cut_sandstone"),
               "spruce": ("white_terracotta", "red_terracotta"), "acacia": ("orange_terracotta", "yellow_terracotta"),
               "cherry": ("calcite", "pink_terracotta")}[theme]
    for (x, z) in disk:
        b.put(x, 0, z, S(T["floor"]))
        b.put(x, 7, z, S(T["base"]["full"]) if (x, z) in wall else S(T["floor2"]))
    for (x, z) in wall:
        b.put(x, 1, z, S(T["base"]["full"]))
        for y in range(2, 7):
            b.put(x, y, z, S(stripes[0] if (y // 2) % 2 else stripes[1]))
    # windows on four sides
    for (x, z) in ((0, 6), (10, 6), (5, 11)):
        for y in (3, 4):
            b.pane(x, y, z)
    for (x, z) in ((2, 2), (8, 2)):
        b.pane(x, 4, z)
    b.door(5, 1)
    b.sign = (5, 3, 0)
    # gallery railing on the deck, lantern room and cap
    for (x, z) in wall:
        b.put(x, 8, z, S(T["wood"] + "_fence") if theme != "sandstone" else b.slab(T["base"]))
    room = {(x, z) for (x, z) in disk if (x - cx) ** 2 + (z - cz) ** 2 <= 5}
    rwall = {(x, z) for (x, z) in room if any((x + dx, z + dz) not in room for dx, dz in DIRV.values())}
    for (x, z) in rwall:
        b.put(x, 8, z, S(T["gblock"]) if theme != "sandstone" else S("glass"))
    b.put(cx, 8, cz, S("sea_lantern"))
    R = T["roof"]
    for (x, z) in room:
        if (x, z) in rwall:
            dx, dz = x - cx, z - cz
            if abs(dx) >= abs(dz):
                f = "east" if dx < 0 else "west"
            else:
                f = "south" if dz < 0 else "north"
            b.put(x, 9, z, b.stairs(R, f) if theme != "sandstone" else S(T["base"]["full"]))
        else:
            b.put(x, 9, z, S(R["full"]) if theme != "sandstone" else S("chiseled_sandstone"))
    for (x, z) in room - rwall:
        if (x, z) != (cx, cz):
            b.put(x, 8, z, None)
    # hanging chains with lights from the deck
    for (x, z) in ((3, 5), (7, 5), (5, 8)):
        b.put(x, 6, z, S("chain", axis="y"))
        b.hang(x, 5, z)
    # rocks and plants around the base
    b.put(0, 1, 0, S(T["base"]["full"]))
    b.put(10, 1, 0, S(T["base"]["full"]))
    b.potted(0, 2, 0, 0)
    b.potted(10, 2, 0, 1)
    for i, (x, z) in enumerate(((1, 0), (9, 0), (0, 11), (10, 11))):
        if (x, z) not in disk:
            b.plant(x, z, i)
    b.inside = set(interior)
    b.ceil = 7
    b.lights = []
    return b


def greenhouse(theme):
    b = Design("greenhouse", theme, 13, 8, 11)
    T = b.T
    # building x 0..12, z 1..10; glass walls on a stone course; stepped glass roof y 5..7, ridge along x
    b.box(0, 0, 1, 12, 0, 10, S(T["floor"]))
    b.ring(0, 1, 12, 10, 1, 1, S(T["base"]["full"]))
    tint = T["tint"]
    b.ring(0, 1, 12, 10, 2, 4, S(tint))
    frame = S(T["log"], axis="y") if theme != "sandstone" else S(T["log"])
    for x in (0, 4, 8, 12):
        for z in (1, 10):
            b.box(x, 1, z, x, 4, z, frame)
    for z in (4, 7):
        b.box(0, 1, z, 0, 4, z, frame)
        b.box(12, 1, z, 12, 4, z, frame)
    for x in range(13):
        b.put(x, 4, 1, S(T["strip"], axis="x") if theme != "sandstone" else S(T["wall2"]))
    b.door(6, 1, wood=T["wood"])
    b.put(5, 2, 1, S(T["strip"], axis="y") if theme != "sandstone" else S(T["wall2"]))
    b.put(7, 2, 1, S(T["strip"], axis="y") if theme != "sandstone" else S(T["wall2"]))
    b.put(5, 3, 1, S(T["band"]))
    b.put(6, 3, 1, S(T["band"]))
    b.put(7, 3, 1, S(T["band"]))
    b.sign = (6, 3, 0)
    roof_glass = S(T["gblock"])
    b.box(0, 5, 1, 12, 5, 10, roof_glass)
    b.box(0, 6, 3, 12, 6, 8, roof_glass)
    b.box(0, 7, 5, 12, 7, 6, roof_glass)
    for x in (0, 4, 8, 12):  # timber rafters
        for (y, z0, z1) in ((5, 1, 10), (6, 3, 8), (7, 5, 6)):
            for z in range(z0, z1 + 1):
                b.put(x, y, z, S(T["strip"], axis="z") if theme != "sandstone" else S(T["wall2"]))
    # planter bed along the west wall and the front corners
    for z in range(2, 10):
        b.put(1, 1, z, S("moss_block") if theme != "sandstone" else S("sand"))
        if z % 2 == 0:
            b.put(1, 2, z, S("flowering_azalea") if theme != "sandstone" else S("dead_bush"))
        else:
            b.put(1, 2, z, b.leaves() if theme != "sandstone" else None)
    for x in (2, 3):
        b.put(x, 1, 2, S("moss_block") if theme != "sandstone" else S("sand"))
        b.put(x, 2, 2, b.leaves() if theme != "sandstone" else S("dead_bush"))
    b.put(11, 1, 2, S("moss_block") if theme != "sandstone" else S("sand"))
    b.put(11, 2, 2, S("flowering_azalea") if theme != "sandstone" else S("dead_bush"))
    b.put(10, 1, 2, S("composter", level=4))
    # yard: a small herb bed
    for i, x in enumerate((1, 2, 3, 9, 10, 11)):
        b.plant(x, 0, i)
    b.inside = {(x, z) for x in range(2, 12) for z in range(2, 10)}
    b.ceil = 5
    b.lights = [(3, 4, 5), (9, 4, 5), (6, 4, 8)]
    b.cafe = True
    return b


def traincar(theme):
    b = Design("traincar", theme, 9, 7, 15)
    T = b.T
    # platform y 0; car x 1..7, z 1..14; interior x 2..6, z 2..13; curved roof y 5..6
    b.box(0, 0, 0, 8, 0, 14, S(T["base"]["full"]))
    b.box(1, 0, 1, 7, 0, 14, S(T["floor2"]))
    car = {"oak": "green_terracotta", "sandstone": "white_terracotta", "spruce": "red_terracotta",
           "acacia": "brown_terracotta", "cherry": "pink_terracotta"}[theme]
    trim = S(T["wood"] + "_planks")
    b.ring(1, 1, 7, 14, 1, 1, S("polished_blackstone"))
    b.ring(1, 1, 7, 14, 2, 4, S(car))
    for z in range(1, 15):
        b.put(1, 4, z, trim)
        b.put(7, 4, z, trim)
    for z in range(3, 13, 2):
        for y in (2, 3):
            b.pane(1, y, z)
            b.pane(7, y, z)
    for y in (2, 3):
        b.pane(2, y, 1)
        b.pane(6, y, 1)
        b.pane(3, y, 14)
        b.pane(5, y, 14)
    b.door(4, 1)
    b.sign = (4, 3, 0)
    R = T["roof"]
    for z in range(1, 15):
        b.put(1, 5, z, b.stairs(R, "east"))
        b.put(7, 5, z, b.stairs(R, "west"))
        b.box(2, 5, z, 6, 5, z, S(R["full"]))
        b.put(2, 6, z, b.stairs(R, "east"))
        b.put(6, 6, z, b.stairs(R, "west"))
        b.box(3, 6, z, 5, 6, z, b.slab(R))
    # wheel hubs on the outside of the undercarriage
    for z in (2, 4, 11, 13):
        b.put(0, 1, z, S("polished_blackstone_button", face="wall", facing="west", powered="false"))
        b.put(8, 1, z, S("polished_blackstone_button", face="wall", facing="east", powered="false"))
    # station: lamp posts and a bench
    for (x, z) in ((0, 0), (8, 0)):
        b.box(x, 1, z, x, 2, z, S(T["wood"] + "_fence"))
        b.put(x, 3, z, S("lantern", hanging="false"))
    b.put(0, 1, 7, b.stairs(fam(T["wood"]), "east"))
    b.put(0, 1, 8, b.stairs(fam(T["wood"]), "east"))
    b.put(8, 1, 7, b.stairs(fam(T["wood"]), "west"))
    b.put(8, 1, 8, b.stairs(fam(T["wood"]), "west"))
    if theme == "cherry":
        b.potted(8, 1, 10, 0)
    b.inside = {(x, z) for x in range(2, 7) for z in range(2, 14)}
    b.ceil = 5
    b.lights = [(4, 4, 4), (4, 4, 8), (4, 4, 12)]
    return b


# ====================================================================================== 2.7.0: six new archetypes


def base_block(b, x0, z0, x1, z1, h=4):
    """Floor, plinth and walls of a rectangular shop; corner posts of the theme's log."""
    T = b.T
    b.box(x0, 0, z0, x1, 0, z1, S(T["floor"]))
    b.ring(x0, z0, x1, z1, 1, 1, S(T["base"]["full"]))
    b.ring(x0, z0, x1, z1, 2, h, S(T["wall"]))
    for (x, z) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
        b.box(x, 1, z, x, h, z, post(b))


def post(b):
    return S(b.T["log"], axis="y") if b.theme != "sandstone" else S(b.T["log"])


def swept(b, x0, z0, x1, z1, y, rings, lift=True):
    """Roof rings with upturned corners; the ring inside each eave is full so everything hangs together."""
    R = b.T["roof"]
    for i in range(rings):
        for x in range(x0, x1 + 1):
            b.put(x, y, z0, b.stairs(R, "south"))
            b.put(x, y, z1, b.stairs(R, "north"))
        for z in range(z0 + 1, z1):
            b.put(x0, y, z, b.stairs(R, "east"))
            b.put(x1, y, z, b.stairs(R, "west"))
        if lift and i == 0:
            for (x, z) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
                b.put(x, y + 1, z, b.slab(R))
        if x1 - x0 > 2 and z1 - z0 > 2:
            b.ring(x0 + 1, z0 + 1, x1 - 1, z1 - 1, y, y, S(R["full"]))
        x0, z0, x1, z1, y = x0 + 1, z0 + 1, x1 - 1, z1 - 1, y + 1
    return x0, z0, x1, z1, y


def pagoda(theme):
    b = Design("pagoda", theme, 13, 14, 13)
    T = b.T
    base_block(b, 2, 2, 10, 10)
    for (x, z) in ((5, 2), (7, 2), (5, 10), (7, 10), (2, 6), (10, 6)):
        b.box(x, 1, z, x, 4, z, post(b))
    for x in (3, 4, 8, 9):
        for y in (2, 3):
            b.pane(x, y, 2, T["tint"])
            b.pane(x, y, 10, T["tint"])
    for z in (4, 8):
        for y in (2, 3):
            b.pane(2, y, z, T["tint"])
            b.pane(10, y, z, T["tint"])
    b.door(6, 2)
    b.sign = (6, 3, 1)
    b.box(2, 5, 2, 10, 5, 10, S(T["wood"] + "_planks"))
    swept(b, 0, 0, 12, 12, 5, 3)
    b.box(3, 7, 3, 9, 7, 9, S(T["wood"] + "_planks"))
    b.ring(4, 4, 8, 8, 8, 9, S(T["wall"]))
    for (x, z) in ((4, 4), (8, 4), (4, 8), (8, 8)):
        b.box(x, 8, z, x, 9, z, post(b))
    for a in (5, 6, 7):
        for (x, z) in ((a, 4), (a, 8), (4, a), (8, a)):
            b.pane(x, 9, z, T["tint"])
    b.box(3, 10, 3, 9, 10, 9, S(T["wood"] + "_planks"))
    x0, z0, x1, z1, y = swept(b, 2, 2, 10, 10, 10, 3)
    b.box(x0, y, z0, x1, y, z1, b.slab(T["roof"]))
    b.box(x0, y - 1, z0, x1, y - 1, z1, S(T["roof"]["full"]))
    for (x, z) in ((3, 0), (9, 0)):
        b.box(x, 1, z, x, 4, z, S(T["wood"] + "_fence"))
    for i, x in enumerate((0, 1, 11, 12)):
        b.plant(x, 1, i)
    b.inside = {(x, z) for x in range(3, 10) for z in range(3, 10)}
    b.lights = [(4, 4, 6), (8, 4, 6), (6, 4, 8)]
    return b


def dome(theme):
    b = Design("dome", theme, 13, 12, 14)
    T = b.T
    cx, cz = 6, 7
    disk = {(x, z) for x in range(13) for z in range(14) if (x - cx) ** 2 + (z - cz) ** 2 <= 37}
    wall = {c for c in disk if any((c[0] + dx, c[1] + dz) not in disk for dx, dz in DIRV.values())}
    for (x, z) in disk:
        b.put(x, 0, z, S(T["floor"] if (x - cx) ** 2 + (z - cz) ** 2 > 9 else T["floor2"]))
    for (x, z) in wall:
        b.put(x, 1, z, S(T["base"]["full"]))
        for y in (2, 3, 4):
            b.put(x, y, z, S(T["wall"]))
        b.put(x, 5, z, S(T["band"]))
    # half sphere of striped panels with a glass slit, like an observatory
    for y in range(6, 12):
        r2 = 38.5 - ((y - 5) * 1.04) ** 2
        if r2 <= 0:
            continue
        n2 = 38.5 - ((y - 4) * 1.04) ** 2
        for x in range(13):
            for z in range(14):
                d = (x - cx) ** 2 + (z - cz) ** 2
                if d > r2 or d <= n2 - 13 and y < 11:
                    continue
                slit = abs(x - cx) <= 1 and z < cz
                b.put(x, y, z, S(T["gblock"]) if slit else S(T["roof"]["full"]) if x != cx or z < cz else S(T["accent"] + "_terracotta"))
    for (x, z) in ((0, 7), (12, 7), (0, 6), (12, 6), (0, 8), (12, 8)):
        for y in (2, 3):
            b.pane(x, y, z)
    zf = min(z for (x, z) in wall if x == cx)
    b.door(cx, zf)
    b.sign = (cx, 3, zf - 1)
    for x in (cx - 1, cx + 1):
        for y in (2, 3):
            b.pane(x, y, zf)
    # the door hood
    for i, x in enumerate((0, 1, 11, 12)):
        b.plant(x, 0, i)
    b.inside = disk - wall
    b.lights = []
    b.ceil = 6
    for (x, z) in ((3, 7), (9, 7), (6, 10)):  # standing lamps on the wall line are safer than a hanging one under a dome
        pass
    return b


def windmill(theme):
    b = Design("windmill", theme, 13, 16, 13)
    T = b.T
    base_block(b, 2, 3, 10, 11)
    for x in (3, 4, 8, 9):
        for y in (2, 3):
            b.pane(x, y, 3)
    for z in (6, 8):
        for y in (2, 3):
            b.pane(2, y, z)
            b.pane(10, y, z)
    b.door(6, 3)
    b.sign = (6, 3, 2)
    b.box(2, 5, 3, 10, 5, 11, S(T["wood"] + "_planks"))
    for x in range(1, 12):
        b.put(x, 5, 2, b.stairs(T["roof"], "south"))
        b.put(x, 5, 12, b.stairs(T["roof"], "north"))
    for z in range(3, 12):
        b.put(1, 5, z, b.stairs(T["roof"], "east"))
        b.put(11, 5, z, b.stairs(T["roof"], "west"))
    # the tower tapers, a cap on top
    b.ring(3, 4, 9, 10, 6, 8, S(T["wall"]))
    for (x, z) in ((3, 4), (9, 4), (3, 10), (9, 10)):
        b.box(x, 6, z, x, 8, z, post(b))
    b.box(3, 9, 4, 9, 9, 10, S(T["wood"] + "_planks"))
    b.ring(4, 5, 8, 9, 10, 12, S(T["wall2"]))
    b.pane(6, 7, 10)
    b.pane(3, 7, 7)
    b.pane(9, 7, 7)
    b.box(4, 13, 5, 8, 13, 9, S(T["roof"]["full"]))
    b.box(5, 14, 6, 7, 14, 8, S(T["roof"]["full"]))
    b.put(6, 15, 7, b.slab(T["roof"]))
    for x in range(3, 10):
        b.put(x, 13, 4, b.stairs(T["roof"], "south", "top"))
        b.put(x, 13, 10, b.stairs(T["roof"], "north", "top"))
    # sails: a hub, four arms of fence with cloth, in the plane z = 1
    hy = 10
    for z in (2, 3, 4):
        b.put(6, hy, z, S(T["strip"], axis="z") if theme != "sandstone" else S(T["strip"]))
    b.put(6, hy, 1, S(T["wood"] + "_planks"))
    for i in range(1, 6):
        for (dx, dy) in ((1, 0), (0, 1), (-1, 0), (0, -1)):
            x, y = 6 + dx * i, hy + dy * i
            if not b.inb(x, y, 1) or y < 5:
                continue
            b.put(x, y, 1, S(T["wood"] + "_planks"))
            if i > 1:
                x2, y2 = x - dy, y + dx  # cloth on the trailing side, the same way round on every arm
                if b.inb(x2, y2, 1) and y2 >= 5:
                    b.put(x2, y2, 1, S((T["accent"] if i % 2 else "white") + "_wool"))
    for i, x in enumerate((1, 3, 9, 11)):
        b.plant(x, 0, i)
    b.inside = {(x, z) for x in range(3, 10) for z in range(4, 11)}
    b.lights = [(4, 4, 7), (8, 4, 7), (6, 4, 9)]
    return b


def arcade(theme):
    b = Design("arcade", theme, 13, 10, 12)
    T = b.T
    dark, glow = "black_concrete", {"oak": "ochre_froglight", "sandstone": "sea_lantern", "spruce": "sea_lantern", "acacia": "shroomlight", "cherry": "pearlescent_froglight"}[theme]
    g = S(glow, axis="y") if "frog" in glow else S(glow)
    ac = S(T["accent"] + "_concrete")
    b.box(1, 0, 2, 11, 0, 11, S("polished_blackstone"))
    for x in range(1, 12):
        for z in range(2, 12):
            if (x + z) % 3 == 0:
                b.put(x, 0, z, S(T["accent"] + "_terracotta"))
    b.ring(1, 2, 11, 11, 1, 4, S(dark))
    b.ring(1, 2, 11, 11, 1, 1, S(T["accent"] + "_terracotta"))
    b.box(1, 5, 2, 11, 5, 11, S(dark))
    for x in (2, 3, 4, 8, 9, 10):
        for y in (1, 2, 3):
            b.pane(x, y, 2, T["accent"] + "_stained_glass_pane")
    for z in (5, 8):
        for y in (2, 3):
            b.pane(1, y, z, T["accent"] + "_stained_glass_pane")
            b.pane(11, y, z, T["accent"] + "_stained_glass_pane")
    b.door(6, 2)
    b.sign = (6, 3, 1)
    # neon frame and a stepped marquee
    for x in range(1, 12):
        b.put(x, 5, 1, g if x % 2 else ac)
        b.put(x, 6, 2, S(dark))
        b.put(x, 6, 11, S(dark))
    for x in (1, 11):
        b.box(x, 1, 1, x, 4, 1, ac)
        for z in range(2, 12):
            b.put(x, 6, z, S(dark))
    for (y, a, c) in ((7, 3, 9), (8, 4, 8), (9, 5, 7)):
        for x in range(a, c + 1):
            b.put(x, y, 2, g if x in (a, c) else ac)
    b.box(3, 6, 2, 9, 6, 2, ac)
    b.put(6, 8, 2, g)
    b.put(6, 7, 2, g)
    for x in (3, 9):  # roof units
        b.box(x, 6, 7, x + 0, 6, 8, S("light_gray_concrete"))
    for i, x in enumerate((0, 12)):
        b.put(x, 0, 1, S(T["yard"]) if T["yard"] != "podzol" else S("podzol", snowy="false"))
        b.plant(x, 1, i)
    b.inside = {(x, z) for x in range(2, 11) for z in range(3, 11)}
    b.lights = []
    for (x, z) in ((4, 5), (8, 5), (4, 9), (8, 9), (6, 7)):
        b.put(x, 5, z, g)
    return b


def bigtop(theme):
    """A striped festival tent on a timber floor."""
    b = Design("bigtop", theme, 13, 12, 13)
    T = b.T
    a, c = S(T["accent"] + "_wool"), S(T["accent2"] + "_wool")
    for x in range(1, 12):
        for z in range(1, 12):
            if (x, z) not in ((1, 1), (11, 1), (1, 11), (11, 11)):
                b.put(x, 0, z, S(T["floor2"]))
    ringc = [(x, z) for x in range(1, 12) for z in range(1, 12) if max(abs(x - 6), abs(z - 6), (abs(x - 6) + abs(z - 6)) * .72) >= 4.6
             and (x, z) not in ((1, 1), (11, 1), (1, 11), (11, 11)) and max(abs(x - 6), abs(z - 6), (abs(x - 6) + abs(z - 6)) * .72) <= 5.8]
    stripe = lambda x, z: a if (x + z) % 2 else c  # noqa: E731
    for (x, z) in ringc:
        for y in range(1, 5):
            b.put(x, y, z, stripe(x, z))
    for i, r in enumerate((5.8, 5.0, 4.2, 3.3, 2.4, 1.5)):
        for x in range(13):
            for z in range(13):
                d = max(abs(x - 6), abs(z - 6), (abs(x - 6) + abs(z - 6)) * .72)
                if d <= r and d > r - 1.9 and b.inb(x, 5 + i, z):
                    if (x, z) in ((1, 1), (11, 1), (1, 11), (11, 11)):
                        continue
                    b.put(x, 5 + i, z, stripe(x, z) if i % 2 == 0 else (a if abs(x - 6) > abs(z - 6) else c))
    b.box(6, 10, 6, 6, 10, 6, a)
    b.put(6, 11, 6, S(T["wood"] + "_fence"))
    b.door(6, 1)
    for x in (5, 7):
        b.box(x, 1, 1, x, 3, 1, post(b))
    b.put(6, 3, 1, S(T["wood"] + "_planks"))
    b.sign = (6, 3, 0)
    for (x, z) in ((1, 6), (11, 6), (6, 11), (3, 1), (9, 1)):
        for y in (2, 3):
            b.pane(x, y, z)
    for i, x in enumerate((0, 1, 11, 12)):
        b.plant(x, 0, i)
    b.inside = {(x, z) for x in range(2, 11) for z in range(2, 11)} - set(ringc)
    b.ceil = 5
    b.lights = []
    return b


def galleon(theme):
    """A beached trading ship: the shop is in the hull, a mast with a striped sail above."""
    b = Design("galleon", theme, 11, 16, 15)
    T = b.T
    pl, dk_ = S(T["wood"] + "_planks"), S(T["strip"], axis="z") if theme != "sandstone" else S("stripped_jungle_log", axis="z")
    def half(z):  # half width of the hull at depth z
        return {0: 0, 1: 2, 2: 3, 3: 4}.get(z, 4 if z < 13 else 4)
    for z in range(1, 15):
        w = 4 if z >= 3 else half(z)
        for x in range(5 - w, 5 + w + 1):
            edge = abs(x - 5) == w or z == 14 or (z <= 3 and abs(x - 5) > half(z - 1))
            b.put(x, 0, z, S(T["floor"]))
            if edge:
                for y in range(1, 5):
                    b.put(x, y, z, S(T["band"]) if y == 3 else pl if y != 1 else dk_)
    # flare of the hull and the deck
    for z in range(3, 15):
        for x in (0, 10):
            b.put(x, 4, z, S(T["wood"] + "_stairs", facing="east" if x == 0 else "west", half="top", shape="straight"))
            b.put(x, 5, z, S(T["wood"] + "_fence") if z % 3 else pl)
    for z in range(1, 15):
        w = 4 if z >= 3 else half(z)
        for x in range(5 - w, 5 + w + 1):
            b.put(x, 5, z, pl)
    for (x, z) in ((3, 1), (4, 1), (6, 1), (7, 1), (2, 2), (8, 2), (1, 3), (9, 3)):
        b.put(x, 6, z, S(T["wood"] + "_fence"))
    b.box(5, 5, 0, 5, 5, 0, dk_)
    b.put(5, 6, 0, dk_)
    # the shop door is in the bow
    for x in (4, 5, 6):
        for y in range(1, 5):
            b.put(x, y, 1, pl)
    b.put(5, 1, 2, None)
    b.put(5, 2, 2, None)
    b.door(5, 1)
    b.sign = (5, 3, 0)
    for z in (5, 6, 9, 10):
        b.pane(1, 2, z)
        b.pane(9, 2, z)
    # cabin at the stern
    b.ring(2, 10, 8, 14, 6, 8, S(T["wall"]))
    for x in (4, 5, 6):
        b.pane(x, 7, 14)
    b.put(5, 6, 10, S(T["wood"] + "_door", facing="south", half="lower", hinge="left", open="false", powered="false"))
    b.put(5, 7, 10, S(T["wood"] + "_door", facing="south", half="upper", hinge="left", open="false", powered="false"))
    b.box(1, 9, 9, 9, 9, 14, S(T["roof"]["full"]))
    for x in range(1, 10):
        b.put(x, 10, 14, S(T["wood"] + "_fence"))
    b.put(2, 10, 14, S("lantern", hanging="false"))
    b.put(8, 10, 14, S("lantern", hanging="false"))
    # mast and sail
    b.box(5, 6, 6, 5, 15, 6, S(T["wood"] + "_log", axis="y") if T["wood"] != "bamboo" else pl)
    b.box(1, 14, 6, 9, 14, 6, dk_)
    for y in range(8, 14):
        z = 5 if y in (8, 13) else 4
        for x in range(1, 10):
            b.put(x, y, z, S((T["accent"] if (y // 2) % 2 else T["accent2"]) + "_wool"))
    b.box(1, 14, 5, 9, 14, 5, dk_)
    b.box(1, 13, 5, 9, 13, 5, S(T["accent2"] + "_wool"))
    b.box(1, 12, 5, 9, 12, 5, S(T["accent2"] + "_wool"))
    b.box(1, 8, 5, 9, 8, 5, S(T["accent2"] + "_wool"))
    b.box(1, 9, 5, 9, 9, 5, S(T["accent2"] + "_wool"))
    for i, x in enumerate((0, 1, 9, 10)):
        b.plant(x, 1, i)
    b.inside = {(x, z) for x in range(2, 9) for z in range(4, 14)} | {(x, 3) for x in range(3, 8)} | {(x, 2) for x in range(4, 7)}
    b.inside = {c for c in b.inside if b.get(c[0], 1, c[1]) is None}
    b.lights = [(3, 4, 6), (7, 4, 6), (3, 4, 11), (7, 4, 11)]
    return b


BUILDERS = {"kiosk": kiosk, "cottage": cottage, "townhouse": townhouse, "market": market, "barn": barn,
            "lighthouse": lighthouse, "greenhouse": greenhouse, "traincar": traincar,
            "pagoda": pagoda, "dome": dome, "windmill": windmill, "arcade": arcade, "bigtop": bigtop, "galleon": galleon}

# ====================================================================================== interior: displays and NPCs


def offset(facing, i):
    return {"north": (i, 0), "south": (-i, 0), "west": (0, -i), "east": (0, i)}[facing]


def parts(kind, x, z, facing):
    w, h = SIZES[kind]
    out = []
    for i in range(w):
        dx, dz = offset(facing, i)
        for j in range(h):
            out.append((x + dx, 1 + j, z + dz))
    return out


def free(b, x, y, z):
    return (x, y, z) not in b.cells and (x, y, z) not in b.occupied


def walkable(b, x, z):
    if (x, z) not in b.inside and not any((x, z) == (dx, dz) for (dx, dz, _) in b.doors):
        return False
    if (x, 1, z) in b.occupied or (x, 2, z) in b.occupied:
        return False
    a, c = b.get(x, 1, z), b.get(x, 2, z)
    door = a is not None and a[0].endswith("_door")
    return (walk_through(a) or door) and (c is None or door)


def reach(b):
    """Cells reachable on foot from inside the front door."""
    seen = set()
    todo = []
    for (x, z, out) in b.doors:
        dx, dz = DIRV[out]
        todo.append((x - dx, z - dz))
    while todo:
        c = todo.pop()
        if c in seen or not walkable(b, *c):
            continue
        seen.add(c)
        for dx, dz in DIRV.values():
            todo.append((c[0] + dx, c[1] + dz))
    return seen


def centre(b):
    xs = [x for x, _ in b.inside]
    zs = [z for _, z in b.inside]
    return (min(xs) + max(xs)) / 2, (min(zs) + max(zs)) / 2, min(xs), max(xs), min(zs), max(zs)


def try_place(b, kind, keeper=False):
    cx, cz, x0, x1, z0, z1 = centre(b)
    w, h = SIZES[kind]
    best = None
    for facing in ("north", "east", "west", "south"):
        fdx, fdz = DIRV[facing]
        for (x, z) in sorted(b.inside):
            ps = parts(kind, x, z, facing)
            ok = True
            for (px, py, pz) in ps:
                if (px, pz) not in b.inside or (px, pz) in b.reserved or (px, pz) in b.fronts \
                        or not free(b, px, py, pz) or (px, py + 1, pz) in b.occupied:
                    ok = False
                    break
                if py == 1 and not is_full(b.get(px, 0, pz)):
                    ok = False
                    break
            if not ok:
                continue
            base = [p for p in ps if p[1] == 1]
            fronts = [(px + fdx, pz + fdz) for (px, _, pz) in base]
            if any(f not in b.inside or f in b.reserved or not walkable(b, *f) for f in fronts):
                continue
            backs = [(px - fdx, pz - fdz) for (px, _, pz) in base]
            if kind == "GONDOLA" and any(bk not in b.inside or not walkable(b, *bk) for bk in backs):
                continue
            if kind in WALL_KINDS and any(b.get(bx, 1, bz) is None for (bx, bz) in backs):
                continue
            kc = None
            if keeper:
                kc = backs[0]
                if kc not in b.inside or kc in b.reserved or not walkable(b, *kc) or b.get(kc[0], 1, kc[1]) is not None:
                    continue
            # score: where this kind looks best
            mx = sum(p[0] for p in base) / len(base)
            mz = sum(p[2] for p in base) / len(base)
            if kind == "SHOWCASE":
                score = abs(mx - cx) * 2 + (z1 - mz) * 3 + (0 if facing == "north" else 4)
            elif kind == "COUNTER":
                score = (z1 - mz) * 2 + abs(mx - cx) + (0 if facing == "north" else 6)
            elif kind in WALL_KINDS:
                score = min(abs(mx - x0), abs(mx - x1)) + abs(mz - cz) * 0.6 + (0 if facing in ("east", "west") else 2)
            else:
                score = abs(mx - cx) + abs(mz - cz) * 0.8 + (0 if facing == "north" else 1)
            # walkway must stay connected: every front, guard spot and the keeper's counter stay reachable
            for p in ps:
                b.occupied.add(p)
            saved = set(b.fronts)
            b.fronts.update(fronts)
            if kc:
                b.reserved.add(kc)
            r = reach(b)
            good = all(f in r for f in b.fronts)
            for p in ps:
                b.occupied.discard(p)
            b.fronts = saved
            if kc:
                b.reserved.discard(kc)
            if not good:
                continue
            cand = (score, facing, x, z, kc, fronts)
            if best is None or cand[:4] < best[:4]:
                best = cand
    if best is None:
        return False
    score, facing, x, z, kc, fronts = best
    for p in parts(kind, x, z, facing):
        b.occupied.add(p)
    b.fronts.update(fronts)
    b.marker("display", x, 1, z, facing=facing, kind=kind)
    if kc:
        b.reserved.add(kc)
        b.marker("keeper", kc[0], 1, kc[1], facing=facing)
    return True


def furnish(b):
    want = DISPLAYS[b.focus]
    placed = 0
    for i, kind in enumerate(want):
        if placed >= 6:
            break
        ok = try_place(b, kind, keeper=(kind == "COUNTER"))
        if not ok and i < REQUIRED:
            raise RuntimeError(f"{b.id}: no room for required display {kind}")
        placed += ok
    # guards: just inside the door (both sides) and, in bigger shops, in front of the showcase
    r = reach(b)
    spots = []
    (dx_, dz_, out) = b.doors[0]
    ox, oz = DIRV[out]
    inner = (dx_ - ox, dz_ - oz)
    lat = (1, 0) if ox == 0 else (0, 1)
    cand = [(inner[0] + lat[0] * k - ox * s, inner[1] + lat[1] * k - oz * s) for s in (0, 1, 2) for k in (-1, 1, -2, 2)]
    sc = [m for m in b.markers if m["type"] == "display" and m["kind"] == "SHOWCASE"][0]
    sx, sz = sc["pos"][0] + DIRV[sc["facing"]][0], sc["pos"][2] + DIRV[sc["facing"]][1]
    cand += [(sx + a, sz + c) for a, c in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, 1), (1, -1), (-1, -1))]
    keeper = [tuple(m["pos"][0::2]) for m in b.markers if m["type"] == "keeper"]
    want_guards = 3 if len(b.inside) >= 48 else 2
    for c in cand:
        if len(spots) >= want_guards:
            break
        if c in r and c not in spots and c not in keeper and c != inner and c not in b.fronts:
            spots.append(c)
    for c in cand:
        if len(spots) >= 2:
            break
        if c in r and c not in spots and c not in keeper:
            spots.append(c)
    if len(spots) < 2:
        raise RuntimeError(f"{b.id}: no room for 2 guards")
    for (x, z) in spots:
        b.marker("guard", x, 1, z, facing=out)
        b.reserved.add((x, z))
    # reinforcements arrive in front of the door, outside
    b.marker("reinforce", dx_ + ox, 1, dz_ + oz, facing=OPP[out])
    sx_, sy_, sz_ = b.sign
    b.marker("sign", sx_, sy_, sz_, facing="north", text=b.id)


def decorate(b):
    """Static decor in what the displays left free: corner blocks (the anchor goes under one), rugs, cafe tables, lights."""
    T = b.T
    r = reach(b)
    must = set(b.fronts) | {tuple(m["pos"][0::2]) for m in b.markers if m["type"] in ("guard", "keeper")}

    def safe_block(x, z, st):
        if (x, z) not in b.inside or (x, z) in b.reserved or (x, z) in must or any((x, y, z) in b.occupied for y in (1, 2, 3)):
            return False
        if b.get(x, 1, z) is not None or b.get(x, 2, z) is not None:
            return False
        b.put(x, 1, z, st)
        rr = reach(b)
        if not all(c in rr for c in must if c in r):
            b.put(x, 1, z, None)
            return False
        return True

    corner_decor = [S("bookshelf"), S(T["wood"] + "_planks"), S("crafting_table"), S("loom", facing="north"),
                    S("cartography_table")]
    _, _, x0, x1, z0, z1 = centre(b)
    corners = sorted(b.inside, key=lambda c: (-(abs(c[0] - (x0 + x1) / 2) + abs(c[1] - (z0 + z1) / 2)), c[1], c[0]))
    placed = []
    for c in corners:
        if len(placed) >= 3:
            break
        st = corner_decor[len(placed) % len(corner_decor)]
        if safe_block(c[0], c[1], st):
            placed.append(c)
            # a potted plant on top of the corner block
            if b.get(c[0], 2, c[1]) is None and (c[0], 2, c[1]) not in b.occupied and b.get(c[0], 3, c[1]) is None:
                b.potted(c[0], 2, c[1], len(placed))
    if not placed:
        raise RuntimeError(f"{b.id}: no corner for the anchor")
    ax, az = placed[0]
    b.anchor = (ax, 0, az)
    # cafe tables (greenhouse): fence + pressure plate with stair seats
    if getattr(b, "cafe", False):
        for (x, z) in sorted(b.inside, key=lambda c: (abs(c[0] - (x0 + x1) / 2), c[1])):
            if safe_block(x, z, S(T["wood"] + "_fence")):
                b.put(x, 2, z, S(T["wood"] + "_pressure_plate"))
                break
    # a rug down the middle aisle
    rug = T["accent"] + "_carpet"
    for (x, z, out) in b.doors[:1]:
        ox, oz = DIRV[out]
        cx_, cz_ = x - ox, z - oz
        for _ in range(6):
            if (cx_, cz_) in b.inside and b.get(cx_, 1, cz_) is None and not any((cx_, y, cz_) in b.occupied for y in (1, 2)):
                b.put(cx_, 1, cz_, S(rug))
            cx_, cz_ = cx_ - ox, cz_ - oz
    # hanging lights under the ceiling (never above a display part)
    for (x, y, z) in b.lights:
        if b.get(x, y + 1, z) is not None and b.get(x, y, z) is None and (x, y, z) not in b.occupied:
            b.hang(x, y, z)


# ====================================================================================== post-processing


def neighbor(b, x, y, z, d):
    dx, dz = DIRV[d]
    return b.get(x + dx, y, z + dz)


def connects_pane(st):
    return st is not None and (st[0].endswith("pane") or st[0] == "iron_bars" or st[0].endswith("_wall") or is_full(st))


def connects_fence(me, st, d):
    if st is None:
        return False
    n = st[0]
    if n.endswith("_fence") and not n.startswith("nether") and not me.startswith("nether"):
        return True
    if n.endswith("_fence_gate"):
        f = sprops(st).get("facing")
        return f in (CCW[d], OPP[CCW[d]])
    return is_full(st)


def stair_shape(b, x, y, z, st):
    p = sprops(st)
    f, half = p["facing"], p["half"]

    def stair_at(d):
        s = neighbor(b, x, y, z, d)
        return s if s is not None and s[0].endswith("_stairs") else None

    def can_take(d):
        s = neighbor(b, x, y, z, d)
        if s is None or not s[0].endswith("_stairs"):
            return True
        q = sprops(s)
        return q["facing"] != f or q["half"] != half

    a = stair_at(f)
    if a is not None and sprops(a)["half"] == half:
        f2 = sprops(a)["facing"]
        if DIRV[f2][0] * DIRV[f][0] == 0 and DIRV[f2][1] * DIRV[f][1] == 0 and f2 not in (f, OPP[f]) and can_take(OPP[f2]):
            return "outer_left" if f2 == CCW[f] else "outer_right"
    c = stair_at(OPP[f])
    if c is not None and sprops(c)["half"] == half:
        f3 = sprops(c)["facing"]
        if f3 not in (f, OPP[f]) and can_take(f3):
            return "inner_left" if f3 == CCW[f] else "inner_right"
    return "straight"


def postprocess(b):
    for (x, y, z), st in list(b.cells.items()):
        n = st[0]
        if n.endswith("pane") or n == "iron_bars":
            b.cells[(x, y, z)] = with_props(st, **{d: connects_pane(neighbor(b, x, y, z, d)) for d in DIRV})
        elif n.endswith("_fence"):
            b.cells[(x, y, z)] = with_props(st, **{d: connects_fence(n, neighbor(b, x, y, z, d), d) for d in DIRV})
    for (x, y, z), st in list(b.cells.items()):
        if st[0].endswith("_stairs"):
            b.cells[(x, y, z)] = with_props(st, shape=stair_shape(b, x, y, z, st))


def export(b):
    ax, ay, az = b.anchor
    b.cells.pop((ax, ay, az), None)
    pal = []
    index = {}

    def pi(st):
        s = sstr(st)
        if s not in index:
            index[s] = len(pal)
            pal.append(s)
        return index[s]

    blocks = []
    for (x, y, z) in sorted(b.cells, key=lambda c: (c[1], c[2], c[0])):
        blocks += [x, y, z, pi(b.cells[(x, y, z)])]
    clear = []
    for y in range(1, b.h):
        for z in range(b.d):
            for x in range(b.w):
                if (x, y, z) not in b.cells:
                    clear += [x, y, z]
    foundation = pi(S(b.T["foundation"]))
    order = {"keeper": 0, "guard": 1, "door": 2, "reinforce": 3, "sign": 4, "display": 5}
    markers = sorted(b.markers, key=lambda m: order.get(m["type"], 9))
    return {"v": 2, "id": b.id, "kind": "village_shop", "nameKey": f"tcgshop.lcs.design.{b.id}", "archetype": b.arche,
            "theme": b.theme, "focus": b.focus, "size": [b.w, b.h, b.d], "anchor": [ax, ay, az], "palette": pal,
            "blocks": blocks, "clear": clear, "foundation": foundation, "markers": markers}


def build(arche, theme):
    b = BUILDERS[arche](theme)
    yard(b, 1)
    furnish(b)
    decorate(b)
    postprocess(b)
    return export(b)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    ids = []
    for arche in ARCHETYPES:
        for theme in THEMES:
            d = build(arche, theme)
            ids.append(d["id"])
            (OUT / f"{d['id']}.json").write_text(json.dumps(d, separators=(",", ":")) + "\n", encoding="utf-8", newline="\n")
            kinds = [m["kind"] for m in d["markers"] if m["type"] == "display"]
            print(f"{d['id']:22s} {d['focus']:9s} {d['size']} blocks={len(d['blocks']) // 4:4d} palette={len(d['palette']):3d} "
                  f"guards={sum(m['type'] == 'guard' for m in d['markers'])} displays={kinds}")
    (OUT / "index.json").write_text(json.dumps(ids, indent=1) + "\n", encoding="utf-8", newline="\n")
    print(f"{len(ids)} designs written to {OUT}")
    v = PROJECT / "tools" / "validate_designs.py"
    if v.exists():
        sys.exit(subprocess.call([sys.executable, "-I", "-X", "utf8", str(v), "tcgshop_village_shop"]))


if __name__ == "__main__":
    main()
