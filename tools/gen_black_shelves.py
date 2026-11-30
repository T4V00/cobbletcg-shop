#!/usr/bin/env python3
"""1.2 group C: the "Noir" collection, 20 elegant black display shelves (black lacquer, brass / gold trim, smoked glass,
warm LED strips). Writes original textures, multi-element block models (sliced per part like gen_furniture_models.py),
blockstates, item models and loot tables.

Every fixture is a multi-block shop display (shop/BlackShelves.java, slot layouts in shop/DisplayKind.java NOIR_*).
Coordinates are structure pixels: x in [0, 16W], y in [0, 16H], z in [0, 16D], z = 0 is the front (north), exactly like
DisplayKind (x grows towards the customer's left). The products are drawn by ShopRenderers on top of the model, so each
fixture leaves room where its DisplayKind slots are (noted per fixture: slot x / y / z in blocks = pixels / 16).

Usage: python tools/gen_black_shelves.py  (rewrites only the noir_* files under common/src/main/resources; it also checks
that every model texture and every blockstate model it wrote exists)
"""
import importlib.util
import json
import math
import random
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("gfm", HERE / "gen_furniture_models.py")
gfm = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gfm)

ROOT, A = gfm.ROOT, gfm.A
png, hexc, T = gfm.png, gfm.hexc, gfm.T
box, slice_model, item_of, write = gfm.box, gfm.slice_model, gfm.item_of, gfm.write


# ---------------------------------------------------------------- textures (original, procedural, 32x32)

N = 32


def clamp(v):
    return max(0, min(255, int(round(v))))


def img(fill, n=N):
    return [[fill(x, y) for x in range(n)] for y in range(n)]


def rgb(r, g, b, a=255):
    return (clamp(r), clamp(g), clamp(b), clamp(a))


def tex_lacquer():
    """Deep piano-black lacquer with a soft diagonal gloss band."""
    rnd = random.Random(101)

    def f(x, y):
        v = 15 + rnd.random() * 2.5
        v += 20 * math.exp(-(((x + y) - 22) / 5.5) ** 2) + 8 * math.exp(-(((x + y) - 44) / 3.0) ** 2)
        return rgb(v, v, v + 3)
    return img(f)


def tex_lacquer_panel():
    """Lacquer panel with a raised bevel (light top-left, dark bottom-right) and a recessed field."""
    rnd = random.Random(102)

    def f(x, y):
        v = 14 + rnd.random() * 2
        if x == 0 or y == 0:
            v = 34
        elif x == N - 1 or y == N - 1:
            v = 6
        elif x == 1 or y == 1:
            v = 26
        elif x == N - 2 or y == N - 2:
            v = 9
        elif x in (4, N - 5) and 4 <= y <= N - 5 or y in (4, N - 5) and 4 <= x <= N - 5:
            v = 8 if (x == 4 or y == 4) else 24  # inner groove
        else:
            v += 12 * math.exp(-(((x + y) - 26) / 6.0) ** 2)
        return rgb(v, v, v + 3)
    return img(f)


def tex_fluted():
    """Black lacquer with vertical flutes (columns of the gallery walls)."""
    def f(x, y):
        ph = x % 8
        v = [10, 16, 24, 30, 28, 22, 15, 9][ph]
        v += 5 * math.exp(-((y - 10) / 7.0) ** 2)
        return rgb(v, v, v + 3)
    return img(f)


def tex_brass():
    """Brushed brass: horizontal grain and a vertical sheen."""
    rnd = random.Random(103)
    rows = [0.92 + rnd.random() * 0.12 for _ in range(N)]

    def f(x, y):
        k = rows[y] * (0.9 + 0.22 * math.exp(-((y - 11) / 6.0) ** 2)) * (0.97 + rnd.random() * 0.05)
        return rgb(178 * k, 138 * k, 66 * k)
    return img(f)


def tex_gold():
    """Polished gold trim with a bright specular line."""
    rnd = random.Random(104)

    def f(x, y):
        k = 0.85 + 0.35 * math.exp(-((y - 9) / 3.5) ** 2) + 0.12 * math.exp(-((x - y) / 4.0) ** 2) + rnd.random() * 0.04
        r, g, b = 226 * k, 184 * k, 86 * k
        if (x * 7 + y * 3) % 61 == 0:
            r, g, b = 255, 246, 210
        return rgb(r, g, b)
    return img(f)


def tex_glass():
    """Smoked glass: light frame line, faint body, two diagonal glints."""
    def f(x, y):
        if x in (0, N - 1) or y in (0, N - 1):
            return (150, 150, 160, 150)
        d = x + y
        if d in (12, 13, 14) or d in (19, 20):
            return (235, 235, 245, 105)
        if x - y in (17, 18):
            return (235, 235, 245, 70)
        return (26, 28, 36, 70)
    return img(f)


def tex_led():
    """Warm white LED strip: bright core, amber falloff, diffuser dots."""
    def f(x, y):
        d = abs(y - 15.5) / 16.0
        k = 1.0 - d * 0.5
        r, g, b = 255 * k, (242 - 40 * d) * k, (206 - 90 * d) * k
        if x % 4 == 1 and abs(y - 15.5) < 3:
            r, g, b = 255, 252, 236
        return rgb(r, g, b)
    return img(f)


def tex_velvet():
    rnd = random.Random(105)

    def f(x, y):
        v = 15 + rnd.random() * 7 + (2 if (x + 2 * y) % 5 == 0 else 0)
        return rgb(v + 2, v, v + 4)
    return img(f)


def tex_marble():
    """Black marble with thin gold and grey veins."""
    rnd = random.Random(106)

    def f(x, y):
        n = math.sin(x * 0.35 + 2.2 * math.sin(y * 0.21) + 0.6 * math.sin((x + y) * 0.13))
        m = math.sin(y * 0.41 - 1.7 * math.sin(x * 0.19))
        v = 20 + rnd.random() * 4
        if abs(n) < 0.06:
            return rgb(196, 160, 82)
        if abs(m) < 0.05:
            return rgb(92, 92, 98)
        if abs(n) < 0.16:
            v += 10
        return rgb(v, v, v + 4)
    return img(f)


def tex_mirror():
    """Dark smoked mirror backing with soft reflection streaks."""
    def f(x, y):
        v = 34 + 26 * math.exp(-(((x - y) - 6) / 3.0) ** 2) + 14 * math.exp(-(((x - y) + 10) / 2.0) ** 2)
        return rgb(v, v + 1, v + 6)
    return img(f)


TEX = {"noir_lacquer": tex_lacquer, "noir_lacquer_panel": tex_lacquer_panel, "noir_fluted": tex_fluted,
       "noir_brass": tex_brass, "noir_gold": tex_gold, "noir_glass": tex_glass, "noir_led": tex_led,
       "noir_velvet": tex_velvet, "noir_marble": tex_marble, "noir_mirror": tex_mirror}

TEXTURES = {"lac": "tcgshop:block/noir_lacquer", "panel": "tcgshop:block/noir_lacquer_panel", "flute": "tcgshop:block/noir_fluted",
            "brass": "tcgshop:block/noir_brass", "gold": "tcgshop:block/noir_gold", "glass": "tcgshop:block/noir_glass",
            "led": "tcgshop:block/noir_led", "velvet": "tcgshop:block/noir_velvet", "marble": "tcgshop:block/noir_marble",
            "mirror": "tcgshop:block/noir_mirror", "particle": "tcgshop:block/noir_lacquer"}


# ---------------------------------------------------------------- element helpers (pixel coordinates)

def B(frm, to, tex, faces=None):
    return box([round(v, 4) for v in frm], [round(v, 4) for v in to], tex, faces=faces)


def glass_front(x0, y0, x1, y1, z, t=0.3):
    """Vertical glass pane facing north/south at depth z."""
    return B([x0, y0, z], [x1, y1, z + t], "#glass", faces=("north", "south"))


def glass_side(z0, y0, z1, y1, x, t=0.3):
    """Vertical glass pane facing east/west at x."""
    return B([x, y0, z0], [x + t, y1, z1], "#glass", faces=("east", "west"))


def glass_flat(x0, z0, x1, z1, y, t=0.3):
    """Horizontal glass shelf / lid."""
    return B([x0, y, z0], [x1, y + t, z1], "#glass", faces=("up", "down"))


def led_x(x0, x1, y, z, t=0.5):
    """LED strip along x (center line at y, z)."""
    h = t / 2
    return B([x0, y - h, z - h], [x1, y + h, z + h], "#led")


def led_y(y0, y1, x, z, t=0.5):
    h = t / 2
    return B([x - h, y0, z - h], [x + h, y1, z + h], "#led")


def trim_x(x0, x1, y0, y1, z0, z1, tex="#brass"):
    return B([x0, y0, z0], [x1, y1, z1], tex)


def plinth(X, z0, z1, h=2.0, inset=0.5):
    """Marble-topped lacquer plinth with a brass kick line."""
    return [B([inset, 0, z0 + inset], [X - inset, h, z1 - inset], {"*": "#lac", "up": "#marble"}),
            B([inset - 0.2, 0.3, z0 + inset - 0.2], [X - inset + 0.2, 0.7, z0 + inset], "#brass")]


def crown(X, z0, z1, y, h=2.0, over=0.6):
    """Top cornice: lacquer slab with an overhang and a gold edge."""
    return [B([-over, y, z0 - over], [X + over, y + h, z1], {"*": "#lac", "up": "#panel"}),
            B([-over - 0.2, y + h * 0.35, z0 - over - 0.2], [X + over + 0.2, y + h * 0.65, z0 - over], "#gold")]


def post(x, z, y0, y1, s=1.4, tex="#lac"):
    return B([x, y0, z], [x + s, y1, z + s], tex)


# ---------------------------------------------------------------- the 20 fixtures
# Each returns (W, H, D, elements, light). Slots refer to DisplayKind.NOIR_*.

def noir_wall_shelf():
    """2x1 floating wall shelf. Slots: x .38/1.0/1.62, y .58, z .6, size .62 (leaning cards; tags hang at z .53)."""
    X = 32
    e = [B([0.5, 1, 14], [X - 0.5, 15, 16], {"*": "#lac", "north": "#panel"}),           # back plate
         B([0.5, 1.4, 8.9], [X - 0.5, 3.0, 14], {"*": "#lac", "up": "#marble"}),         # shelf board
         trim_x(0.3, X - 0.3, 1.2, 3.1, 8.7, 8.9, "#gold"),                               # gold front lip
         B([0.5, 13.4, 9], [X - 0.5, 15, 14], {"*": "#lac", "down": "#panel"}),          # top canopy
         trim_x(0.3, X - 0.3, 13.2, 15.2, 8.6, 9, "#brass"),
         led_x(1, X - 1, 13.1, 11.5, 0.5),                                                  # LED under the canopy
         led_x(1, X - 1, 1.15, 10, 0.4)]                                                    # under-shelf glow
    for x in (0.2, X - 1.4):                                                                 # brass end brackets
        e.append(B([x, 1, 8.4], [x + 1.2, 15.2, 15], {"*": "#lac", "north": "#gold", "up": "#gold", "down": "#gold"}))
    for x in (8, 24):                                                                        # small brass shelf pins
        e.append(B([x - 0.5, 3.6, 12.5], [x + 0.5, 6, 13.5], "#brass"))
    return 2, 1, 1, e, 5


def cubby(ox, oy=0.0):
    """One floating cubby (1x1): lacquer box, velvet back, LED at the top, brass bezel."""
    return [B([ox + 1, oy + 1, 15], [ox + 15, oy + 15, 16], "#velvet"),
            B([ox + 1, oy + 1, 9], [ox + 15, oy + 1.5, 15], {"*": "#lac", "up": "#marble"}),
            B([ox + 1, oy + 14.2, 9], [ox + 15, oy + 15, 15], "#lac"),
            B([ox + 1, oy + 1.5, 9], [ox + 1.8, oy + 14.2, 15], "#lac"),
            B([ox + 14.2, oy + 1.5, 9], [ox + 15, oy + 14.2, 15], "#lac"),
            trim_x(ox + 0.8, ox + 15.2, oy + 0.8, oy + 1.4, 8.6, 9.2, "#gold"),
            trim_x(ox + 0.8, ox + 15.2, oy + 14.6, oy + 15.2, 8.6, 9.2, "#gold"),
            B([ox + 0.8, oy + 1.4, 8.6], [ox + 1.4, oy + 14.6, 9.2], "#gold"),
            B([ox + 14.6, oy + 1.4, 8.6], [ox + 15.2, oy + 14.6, 9.2], "#gold"),
            led_x(ox + 2.4, ox + 13.6, oy + 13.95, 10.5, 0.5)]


def noir_floating_trio():
    """3x1 three floating cubbies on a lacquer rail. Slots: x .5/1.5/2.5, y .5, z .78, size .70 (wall-hung)."""
    e = []
    for i in range(3):
        e += cubby(16 * i)
    e += [B([15, 6, 14.5], [17, 10, 16], "#brass"), B([31, 6, 14.5], [33, 10, 16], "#brass")]  # joints
    return 3, 1, 1, e, 6


def noir_card_gallery():
    """3x2 framed card wall. Slots: x .5/1.5/2.5, y 1.5/.5, z .82, size .72 (wall-hung)."""
    X, Y = 48, 32
    e = [B([0, 0, 14], [X, Y, 16], {"*": "#lac", "north": "#panel"}),
         trim_x(-0.4, X + 0.4, -0.4, 0.8, 13.4, 16, "#gold"), trim_x(-0.4, X + 0.4, Y - 0.8, Y + 0.4, 13.4, 16, "#gold"),
         B([-0.4, 0.8, 13.4], [0.8, Y - 0.8, 16], "#gold"), B([X - 0.8, 0.8, 13.4], [X + 0.4, Y - 0.8, 16], "#gold")]
    for i in range(3):
        for j in range(2):
            cx, cy = 16 * i + 8, 16 * j + 8
            e.append(B([cx - 6, cy - 7.4, 13.2], [cx + 6, cy + 7.4, 14], "#velvet"))       # mat
            e.append(B([cx - 6.6, cy - 8, 12.8], [cx + 6.6, cy - 7.4, 14], "#brass"))      # frame
            e.append(B([cx - 6.6, cy + 7.4, 12.8], [cx + 6.6, cy + 8, 14], "#brass"))
            e.append(B([cx - 6.6, cy - 7.4, 12.8], [cx - 6, cy + 7.4, 14], "#brass"))
            e.append(B([cx + 6, cy - 7.4, 12.8], [cx + 6.6, cy + 7.4, 14], "#brass"))
    for i in range(3):                                                                       # picture lights on top
        cx = 16 * i + 8
        e.append(B([cx - 0.5, Y - 1.6, 12], [cx + 0.5, Y + 0.6, 14], "#brass"))
        e.append(B([cx - 4, Y - 2.4, 9.6], [cx + 4, Y - 1.4, 12], "#gold"))
        e.append(led_x(cx - 3.6, cx + 3.6, Y - 2.5, 10.8, 0.4))
    return 3, 2, 1, e, 6


def noir_grand_gallery():
    """4x3 grand fluted gallery wall. Slots: 5 x 3, x .4..3.6, y 2.4/1.45/.5, z .8, size .7 (wall-hung)."""
    X, Y = 64, 48
    e = [B([0, 0, 14], [X, Y, 16], {"*": "#lac", "north": "#flute"}),
         B([-0.6, -0.0, 11], [X + 0.6, 2, 16], {"*": "#lac", "up": "#marble"}),             # base skirting
         trim_x(-0.8, X + 0.8, 2, 2.5, 10.6, 16, "#gold")]
    e += crown(X, 11, 16, Y - 2.4, 2.4, 0.8)
    e.append(led_x(0.5, X - 0.5, Y - 2.9, 12.6, 0.6))                                      # LED cove under the cornice
    for top in (31.0, 16.2):                                                                 # brass row rails (between rows)
        e.append(trim_x(1, X - 1, top - 0.6, top, 12.4, 14, "#brass"))
    for x in (12.8, 25.6, 38.4, 51.2):                                                       # slim column dividers
        e.append(B([x - 0.4, 2.5, 13.2], [x + 0.4, Y - 2.4, 14], "#gold"))
    for xs in (0, X - 1.6):                                                                  # side pilasters
        e.append(B([xs, 2.5, 12], [xs + 1.6, Y - 2.4, 16], {"*": "#lac", "north": "#panel"}))
    return 4, 3, 1, e, 7


def noir_tall_vitrine():
    """1x3 tall glass vitrine. Slots: x .5, y 2.47/1.79/1.11/.43, z .5, size .56."""
    e = plinth(16, 0, 16, 2.0, 0.4)
    e += [B([1.2, 2, 14.6], [14.8, 44, 15.4], "#mirror")]                                   # mirror back
    for x, z in ((0.5, 0.5), (14.1, 0.5), (14.1, 14.1), (0.5, 14.1)):
        e.append(post(x, z, 2, 44.5, 1.4))
    e += [glass_front(1.9, 2, 14.1, 44.5, 0.9), glass_side(1.9, 2, 14.1, 44.5, 0.9), glass_side(1.9, 2, 14.1, 44.5, 14.8)]
    for base in (0.83, 1.51, 2.19):                                                         # glass shelves under the cards
        y = base * 16 - 0.5
        e.append(glass_flat(1.9, 7.0, 14.1, 14.6, y, 0.4))                                   # behind the price tags (z .43)
        e.append(B([1.9, y - 0.4, 13.8], [14.1, y, 14.6], "#brass"))                        # brass back rail
        e.append(B([1.9, y - 0.4, 7.0], [2.5, y, 14.6], "#brass"))
        e.append(B([13.5, y - 0.4, 7.0], [14.1, y, 14.6], "#brass"))
    e += crown(16, 0.5, 15.5, 44.5, 3.0, 0.3)
    e.append(led_x(2, 14, 44.2, 3, 0.5))
    e += [led_y(2, 44.5, 1.6, 2.2, 0.4), led_y(2, 44.5, 14.4, 2.2, 0.4)]
    return 1, 3, 1, e, 9


def noir_double_vitrine():
    """2x3 double-door vitrine. Slots: x .5/1.5, y 2.3/1.45/.6, z .55, size .70."""
    X = 32
    e = plinth(X, 0, 16, 2.6, 0.4)
    e += [B([1, 2.6, 14.6], [X - 1, 45, 15.6], "#velvet"),
          B([0.3, 2.6, 0.3], [1.7, 45, 15.7], {"*": "#lac", "north": "#panel"}),
          B([X - 1.7, 2.6, 0.3], [X - 0.3, 45, 15.7], {"*": "#lac", "north": "#panel"}),
          B([15.3, 2.6, 0.3], [16.7, 45, 2], "#lac"),                                       # center mullion
          glass_front(1.7, 2.6, 15.3, 45, 1.0), glass_front(16.7, 2.6, X - 1.7, 45, 1.0),
          glass_side(1.7, 2.6, 14.6, 45, 0.4), glass_side(1.7, 2.6, 14.6, 45, X - 0.7),
          B([14.2, 20, 0.2], [14.8, 27, 0.9], "#gold"), B([17.2, 20, 0.2], [17.8, 27, 0.9], "#gold")]  # handles
    for y in (17.0, 30.6):                                                                   # shelves (card bottoms 1.1 / 1.95)
        e.append(B([1.7, y - 0.8, 8.0], [X - 1.7, y, 14.6], {"*": "#lac", "up": "#marble"}))  # behind the tags (z .48)
        e.append(trim_x(1.7, X - 1.7, y - 0.8, y, 7.8, 8.0, "#gold"))
        e.append(led_x(2, X - 2, y - 1.05, 9, 0.4))
    e += crown(X, 0.3, 15.7, 45, 3.0, 0.4)
    e.append(led_x(2, X - 2, 44.7, 3, 0.5))
    return 2, 3, 1, e, 9


def noir_pack_tower():
    """1x3 narrow pack tower. Slots: x .28/.72, y 2.45/1.75/1.05/.38, z .45, size .55."""
    e = plinth(16, 1, 16, 1.6, 0.4)
    e += [B([0.4, 1.6, 14.4], [15.6, 46, 15.8], {"*": "#lac", "north": "#velvet"}),
          B([0.2, 1.6, 1], [1.4, 46, 15.8], {"*": "#lac", "north": "#gold"}),
          B([14.6, 1.6, 1], [15.8, 46, 15.8], {"*": "#lac", "north": "#gold"}),
          B([7.6, 1.6, 9], [8.4, 46, 14.4], "#brass")]                                     # central divider
    for base in (0.38, 1.05, 1.75, 2.45):
        y = (base - 0.55 / 2) * 16 - 0.6                                                     # ledge just under the packs
        e.append(B([1.4, y - 0.8, 6.5], [14.6, y, 14.4], {"*": "#lac", "up": "#marble"}))  # behind the tags (z .38)
        e.append(trim_x(1.4, 14.6, y - 0.8, y + 0.9, 6.3, 6.5, "#brass"))                   # brass retaining lip
        e.append(led_x(1.6, 14.4, y - 1.1, 7.5, 0.4))
    e += crown(16, 1, 15.8, 46, 2.0, 0.3)
    return 1, 3, 1, e, 7


def noir_pack_wall():
    """3x3 booster pack wall. Slots: 5 x 3, x .32..2.68, y 2.42/1.47/.52, z .42, size .72, tilt 8."""
    X, Y = 48, 48
    e = [B([0, 0, 14], [X, Y, 16], {"*": "#lac", "north": "#velvet"}),
         B([0, 0, 1], [1.4, Y, 14], {"*": "#lac", "north": "#gold"}),
         B([X - 1.4, 0, 1], [X, Y, 14], {"*": "#lac", "north": "#gold"}),
         B([1.4, 0, 1], [X - 1.4, 1.2, 14], {"*": "#lac", "up": "#marble"})]
    for top in (2.0, 17.2, 32.4):
        e.append(B([1.4, top - 1, 6.0], [X - 1.4, top, 14], {"*": "#lac", "up": "#marble"}))  # behind the tags (z .35)
        e.append(trim_x(1.4, X - 1.4, top - 1, top + 0.9, 5.8, 6.0, "#brass"))
        e.append(led_x(1.6, X - 1.6, top - 1.3, 7.2, 0.5))
    for x in (9.9, 19.3, 28.7, 38.1):                                                         # thin gold dividers
        e.append(B([x - 0.25, 1.2, 12], [x + 0.25, Y - 2.5, 14], "#gold"))
    e += crown(X, 1, 16, Y - 2.5, 2.5, 0.4)
    e.append(led_x(1.5, X - 1.5, Y - 2.8, 3, 0.5))
    return 3, 3, 1, e, 7


def noir_box_cabinet():
    """3x2 booster box cabinet. Box slots: x .5/1.5/2.5, bases y .1/1.08, z .5, size .9."""
    X, Y = 48, 32
    e = [B([0, 0, 0.5], [1.2, Y, 16], {"*": "#lac", "north": "#gold"}),
         B([X - 1.2, 0, 0.5], [X, Y, 16], {"*": "#lac", "north": "#gold"}),
         B([15.6, 1.6, 1], [16.4, 30, 16], "#lac"), B([31.6, 1.6, 1], [32.4, 30, 16], "#lac"),
         B([1.2, 0, 15], [X - 1.2, Y, 16], "#mirror"),
         B([1.2, 0, 0.5], [X - 1.2, 1.6, 15], {"*": "#lac", "up": "#marble"}),
         B([1.2, 16.0, 0.5], [X - 1.2, 17.2, 15], {"*": "#lac", "up": "#marble"}),
         trim_x(1.2, X - 1.2, 16.0, 17.2, 0.2, 0.5, "#brass"), trim_x(1.2, X - 1.2, 0.2, 1.6, 0.2, 0.5, "#brass"),
         B([-0.4, 30, 0], [X + 0.4, Y, 16], {"*": "#lac", "up": "#panel"}),
         trim_x(-0.6, X + 0.6, 30.6, 31.4, -0.2, 0, "#gold"),
         led_x(1.5, X - 1.5, 29.7, 2, 0.5), led_x(1.5, X - 1.5, 15.85, 2, 0.4)]
    return 3, 2, 1, e, 7


def noir_box_tower():
    """1x3 booster box tower. Box slots: x .5, bases y .1/1.08/2.06, z .5, size .88."""
    e = [post(0.2, 0.4, 0, 47, 1.3), post(14.5, 0.4, 0, 47, 1.3), post(0.2, 14.3, 0, 47, 1.3), post(14.5, 14.3, 0, 47, 1.3),
         B([1.5, 0, 15], [14.5, 47, 15.6], "#mirror"),
         B([0.2, 0, 0.4], [15.8, 1.6, 15.6], {"*": "#lac", "up": "#marble"})]
    for y in (17.2, 32.9):
        e.append(B([1.5, y - 1.2, 0.6], [14.5, y, 15], {"*": "#lac", "up": "#marble"}))
        e.append(trim_x(1.5, 14.5, y - 1.2, y, 0.3, 0.6, "#gold"))
        e.append(led_x(1.8, 14.2, y - 1.45, 2, 0.4))
    e += [glass_side(1.7, 1.6, 14.3, 47, 0.5), glass_side(1.7, 1.6, 14.3, 47, 15.2)]
    e += crown(16, 0.4, 15.6, 46.5, 1.5, 0.3)
    e.append(led_x(1.8, 14.2, 46.2, 2, 0.4))
    return 1, 3, 1, e, 7


def glass_counter(X, top=10.0, legs=False, lid=16.0):
    """Glass-topped counter (LYING slots just above `top`)."""
    e = []
    if legs:
        for x, z in ((1, 1.5), (X - 2.4, 1.5), (X - 2.4, 13.1), (1, 13.1)):
            e.append(B([x, 0, z], [x + 1.4, top - 5.2, z + 1.4], "#brass"))
            e.append(B([x - 0.3, 0, z - 0.3], [x + 1.7, 0.6, z + 1.7], "#gold"))
        e.append(B([0.4, top - 5.2, 0.6], [X - 0.4, top, 15.4], {"*": "#lac", "north": "#panel", "south": "#panel", "up": "#velvet"}))
        e.append(trim_x(0.2, X - 0.2, top - 5.5, top - 4.9, 0.4, 15.6, "#gold"))
    else:
        e += plinth(X, 0, 16, 1.6, 0.6)
        e.append(B([0.3, 1.6, 0.6], [X - 0.3, top, 15.6], {"*": "#lac", "north": "#panel", "up": "#velvet"}))
        e.append(trim_x(0.1, X - 0.1, top - 1.6, top - 1.0, 0.4, 15.8, "#gold"))
        e.append(led_x(0.6, X - 0.6, top - 3.0, 0.45, 0.45))
    e.append(trim_x(0, X, top, top + 0.6, 0.3, 15.7, "#brass"))
    e += [glass_front(0.6, top + 0.6, X - 0.6, lid - 0.6, 0.5), glass_front(0.6, top + 0.6, X - 0.6, lid - 0.6, 15.2),
          glass_side(0.8, top + 0.6, 15.2, lid - 0.6, 0.3), glass_side(0.8, top + 0.6, 15.2, lid - 0.6, X - 0.6),
          glass_flat(0.6, 0.6, X - 0.6, 15.4, lid - 0.6, 0.3)]
    for x, z in ((0.2, 0.2), (X - 0.8, 0.2), (X - 0.8, 15.2), (0.2, 15.2)):                     # gold corner posts
        e.append(B([x, top + 0.6, z], [x + 0.6, lid, z + 0.6], "#gold"))
    e.append(trim_x(0.2, X - 0.2, lid - 0.5, lid, 0.2, 0.8, "#gold"))
    e.append(trim_x(0.2, X - 0.2, lid - 0.5, lid, 15.2, 15.8, "#gold"))
    return e


def noir_counter_case():
    """3x1 glass counter case. Lying slots: 5 x, y .63, z .5, size .7."""
    return 3, 1, 1, glass_counter(48, 9.6), 6


def noir_jewel_case():
    """2x1 jewel case on brass legs. Lying slots: x .4/1.0/1.6, y .8, z .5, size .62."""
    return 2, 1, 1, glass_counter(32, 12.4, legs=True), 5


def step_block(x0, x1, y0, y1, z0, z1):
    return [B([x0, y0, z0], [x1, y1, z1], {"*": "#lac", "up": "#marble", "north": "#panel"}),
            trim_x(x0 - 0.1, x1 + 0.1, y1 - 0.5, y1 + 0.1, z0 - 0.2, z0, "#gold"),
            led_x(x0 + 0.4, x1 - 0.4, y0 + 0.6, z0 - 0.15, 0.3)]


def noir_tiered_stand():
    """2x2 three-step stand. Slots: rows (y, z) (.5,.3) (1.0,.55) (1.5,.78), x .38/1.0/1.62, size .58, tilt 12.
    Each step starts just behind the price tags of its row (tag z = slot z - .07)."""
    X = 32
    e = plinth(X, 0, 16, 1.2, 0.2)
    e += step_block(1.0, X - 1.0, 1.2, 3.2, 4.0, 16)                                            # row 1 bottom ~ .21
    e += step_block(1.0, X - 1.0, 3.2, 11.2, 8.0, 16)                                           # row 2 bottom ~ .71
    e += step_block(1.0, X - 1.0, 11.2, 19.2, 12.0, 16)                                         # row 3 bottom ~ 1.21
    e += [B([1.0, 19.2, 14.2], [X - 1.0, 30, 16], {"*": "#lac", "north": "#velvet"}),         # backboard
          trim_x(0, X, 30, 31, 13.4, 16, "#gold"), led_x(0.6, X - 0.6, 29.6, 13.5, 0.5)]
    for x in (0, X - 1.0):
        e.append(B([x, 1.2, 1], [x + 1.0, 21, 16], {"*": "#lac", "north": "#gold", "up": "#gold"}))  # lacquer cheeks, gold edge
    return 2, 2, 1, e, 6


def noir_pyramid_stand():
    """3x2 pyramid (3-2-1). Slots: row1 y .45 z .28 x .75/1.5/2.25; row2 y 1.0 z .52 x 1.125/1.875; row3 y 1.55 z .76 x 1.5."""
    X = 48
    e = plinth(X, 0, 16, 1.2, 0.4)
    e += step_block(2, 46, 1.2, 2.4, 3.6, 15.5)                                                # row 1 bottom ~ .16
    e += step_block(9, 39, 2.4, 11.2, 7.4, 15.5)                                              # row 2 bottom ~ .71
    e += step_block(16, 32, 11.2, 20.0, 11.2, 15.5)                                           # row 3 bottom ~ 1.26
    e += [B([19, 20.0, 13.6], [29, 21.0, 15.5], "#gold"),                                      # top crest behind row 3
          B([20, 21.0, 14.2], [28, 30, 15.5], {"*": "#lac", "north": "#panel"}),
          B([19.6, 30, 13.9], [28.4, 30.8, 15.8], "#gold"),
          led_x(20.4, 27.6, 29.6, 14.05, 0.3)]
    return 3, 2, 1, e, 6


def noir_corner_etagere():
    """1x3 corner etagere (quarter-round tiers in the back-left). Slots: x .5, y 2.3/1.45/.6, z .45, size .62, tilt 8."""
    e = plinth(16, 0, 16, 1.4, 0.3)
    e += [B([14, 1.4, 14], [16, 46, 16], "#lac"),                                             # corner post (back right)
          B([0.2, 1.4, 14.6], [14, 46, 15.8], {"*": "#lac", "north": "#mirror"}),
          B([14.6, 1.4, 1.4], [15.8, 46, 14], {"*": "#lac", "west": "#mirror"})]
    for y in (4.6, 18.2, 31.8):                                                               # shelves with a rounded front-left corner
        e.append(B([4.0, y - 0.9, 6.4], [14.6, y, 14.6], {"*": "#lac", "up": "#marble"}))      # behind the tags (z .38)
        for x0, z0 in ((2.6, 7.2), (1.6, 8.6), (1.0, 10.4), (0.7, 12.4)):                      # stepped quarter round
            e.append(B([x0, y - 0.9, z0], [4.0, y, 14.6], {"*": "#lac", "up": "#marble"}))
        e.append(trim_x(4.0, 14.6, y - 0.9, y, 6.2, 6.4, "#gold"))                             # gold edge
        e.append(led_x(4.4, 14.2, y - 1.15, 7.2, 0.35))
    e += [B([0.4, 1.4, 0.4], [1.6, 46, 1.6], "#brass")]                                        # slim front post
    e += crown(16, 0.4, 16, 46, 2.0, 0.2)
    return 1, 3, 1, e, 7


def noir_pedestal():
    """1x2 column pedestal with glass dome. Spinning slot: y 1.38, size .86."""
    e = [B([1.5, 0, 1.5], [14.5, 1.6, 14.5], {"*": "#lac", "up": "#marble"}),
         B([2.2, 1.6, 2.2], [13.8, 2.2, 13.8], "#gold"),
         B([3, 2.2, 3], [13, 13, 13], {"*": "#flute", "up": "#lac", "down": "#lac"}),
         B([2.4, 12.4, 2.4], [13.6, 13, 13.6], "#gold"),
         B([1.6, 13, 1.6], [14.4, 15, 14.4], {"*": "#lac", "up": "#marble"}),
         trim_x(1.4, 14.6, 14, 14.6, 1.4, 1.6, "#brass"),
         B([4, 15, 4], [12, 15.4, 12], "#velvet"),
         glass_front(1.8, 15, 14.2, 30.6, 1.6), glass_front(1.8, 15, 14.2, 30.6, 14.1),
         glass_side(1.9, 15, 14.1, 30.6, 1.6), glass_side(1.9, 15, 14.1, 30.6, 14.1),
         glass_flat(1.8, 1.8, 14.2, 14.2, 30.6, 0.3),
         B([1.4, 30.6, 1.4], [14.6, 31.4, 14.6], "#gold"),
         B([6, 31.4, 6], [10, 32, 10], "#lac")]
    for x, z in ((1.5, 1.5), (13.9, 1.5), (13.9, 13.9), (1.5, 13.9)):
        e.append(B([x, 15, z], [x + 0.6, 30.6, z + 0.6], "#brass"))
    e += [led_x(2, 14, 15.6, 2.2, 0.4)]
    return 1, 2, 1, e, 8


def noir_plinth():
    """1x1 low plinth with a brass turntable. Spinning slot: y .68, size .5."""
    e = [B([1, 0, 1], [15, 1.2, 15], {"*": "#lac", "up": "#marble"}),
         trim_x(0.8, 15.2, 0.3, 0.8, 0.8, 1, "#gold"),
         B([2, 1.2, 2], [14, 5.2, 14], {"*": "#lac", "north": "#panel", "south": "#panel", "east": "#panel", "west": "#panel"}),
         B([1.6, 5.2, 1.6], [14.4, 6, 14.4], "#gold"),
         B([3.2, 6, 3.2], [12.8, 6.6, 12.8], "#brass"),
         B([7.4, 6.6, 7.4], [8.6, 7, 8.6], "#lac"),
         led_x(2.2, 13.8, 4.6, 1.8, 0.4)]
    return 1, 1, 1, e, 6


def noir_island():
    """3x2 double-sided island gondola. Slots like GONDOLA: rows y 1.42/.5 at z .27 (front) and .73 (back)."""
    X = 48
    e = [B([0.4, 0, 0.6], [X - 0.4, 0.6, 15.4], {"*": "#lac", "up": "#marble"}),
         trim_x(0.2, X - 0.2, 0.2, 0.7, 0.4, 0.6, "#gold"), trim_x(0.2, X - 0.2, 0.2, 0.7, 15.4, 15.6, "#gold"),
         B([0.6, 1.2, 7], [X - 0.6, 29.5, 9], {"*": "#lac", "north": "#velvet", "south": "#velvet"}),
         B([0, 0, 6.6], [1.2, 32, 9.4], {"*": "#lac", "east": "#gold", "west": "#gold"}),
         B([X - 1.2, 0, 6.6], [X, 32, 9.4], {"*": "#lac", "east": "#gold", "west": "#gold"}),
         B([0.4, 29.5, 6.2], [X - 0.4, 32, 9.8], {"*": "#lac", "up": "#panel"})]
    for z0, z1, front in ((3.6, 7, True), (9, 12.4, False)):                                  # shelves behind the tags (z .2 / .8)
        for top in (1.6, 16.3):
            e.append(B([1.2, top - 1.0, z0], [X - 1.2, top, z1], {"*": "#lac", "up": "#marble"}))
            lz = (z0 - 0.2, z0) if front else (z1, z1 + 0.2)
            e.append(trim_x(1.2, X - 1.2, top - 1.0, top + 0.6, lz[0], lz[1], "#brass"))
        e.append(led_x(1.4, X - 1.4, 15.1, (z0 + 1.0) if front else (z1 - 1.0), 0.4))
    e += [led_x(1, X - 1, 30.75, 6.0, 0.4), led_x(1, X - 1, 30.75, 10.0, 0.4)]
    return 3, 2, 1, e, 7


def noir_slab_cabinet():
    """2x3 graded slab cabinet. Slots: x .35/1.0/1.65, y 2.5/1.85/1.2/.55, z .5, size .55."""
    X = 32
    e = plinth(X, 0, 16, 1.6, 0.4)
    e += [B([0.2, 1.6, 0.6], [1.6, 46, 16], {"*": "#lac", "north": "#gold"}),
          B([X - 1.6, 1.6, 0.6], [X - 0.2, 46, 16], {"*": "#lac", "north": "#gold"}),
          B([1.6, 1.6, 14.6], [X - 1.6, 46, 15.8], "#velvet"),
          glass_front(1.6, 1.6, X - 1.6, 46, 0.7)]
    for base in (0.55, 1.2, 1.85, 2.5):                                                        # slab rails under each row
        y = (base - 0.55 / 2) * 16 - 0.2
        e.append(B([1.6, y - 0.7, 7.3], [X - 1.6, y, 14.6], {"*": "#lac", "up": "#marble"}))  # behind the tags (z .43)
        e.append(trim_x(1.6, X - 1.6, y - 0.7, y + 0.4, 7.1, 7.3, "#brass"))
    for x in (10.8, 21.2):
        e.append(B([x - 0.3, 1.6, 13.6], [x + 0.3, 46, 14.6], "#gold"))
    e += crown(X, 0.6, 16, 46, 2.0, 0.4)
    e += [led_x(2, X - 2, 45.7, 2.6, 0.5), led_y(2, 45.5, 2.2, 1.6, 0.4), led_y(2, 45.5, X - 2.2, 1.6, 0.4)]
    return 2, 3, 1, e, 8


def noir_easel():
    """2x2 lacquer easel for two hero cards. Slots: x .5/1.5, y 1.15, z .45, size 1.0, tilt 14."""
    X = 32
    e = [B([0.5, 0, 2.5], [X - 0.5, 1.4, 13.5], {"*": "#lac", "up": "#marble"}),
         trim_x(0.3, X - 0.3, 0.3, 0.9, 2.3, 2.5, "#gold"),
         B([1.2, 1.4, 9.5], [X - 1.2, 26.5, 11.5], {"*": "#lac", "north": "#velvet"}),     # backboard
         B([0.4, 1.4, 9], [1.8, 30, 12], "#lac"), B([X - 1.8, 1.4, 9], [X - 0.4, 30, 12], "#lac"),
         B([15.3, 1.4, 9.3], [16.7, 27.5, 11.8], "#brass"),
         B([0.4, 26.5, 8.6], [X - 0.4, 28, 12.4], {"*": "#lac", "up": "#panel"}),
         trim_x(0.2, X - 0.2, 28, 28.6, 8.4, 12.6, "#gold"),
         B([0.8, 9.2, 6.5], [X - 0.8, 10.4, 9.5], {"*": "#lac", "up": "#marble"}),          # card ledge (card bottom ~ .65), behind the tags
         trim_x(0.6, X - 0.6, 9.2, 11.0, 6.3, 6.5, "#gold"),
         led_x(1.5, X - 1.5, 26.25, 8.9, 0.4), led_x(1.5, X - 1.5, 9.0, 7.2, 0.35)]
    for x in (3, X - 4.4):                                                                      # back legs
        e.append(B([x, 0, 12], [x + 1.4, 26.5, 13.4], "#brass"))
    return 2, 2, 1, e, 5


FIXTURES = {"noir_wall_shelf": noir_wall_shelf, "noir_floating_trio": noir_floating_trio, "noir_card_gallery": noir_card_gallery,
            "noir_grand_gallery": noir_grand_gallery, "noir_tall_vitrine": noir_tall_vitrine, "noir_double_vitrine": noir_double_vitrine,
            "noir_pack_tower": noir_pack_tower, "noir_pack_wall": noir_pack_wall, "noir_box_cabinet": noir_box_cabinet,
            "noir_box_tower": noir_box_tower, "noir_counter_case": noir_counter_case, "noir_jewel_case": noir_jewel_case,
            "noir_tiered_stand": noir_tiered_stand, "noir_pyramid_stand": noir_pyramid_stand, "noir_corner_etagere": noir_corner_etagere,
            "noir_pedestal": noir_pedestal, "noir_plinth": noir_plinth, "noir_island": noir_island,
            "noir_slab_cabinet": noir_slab_cabinet, "noir_easel": noir_easel}


def used_textures(elements):
    keys = {fv["texture"].lstrip("#") for el in elements for fv in el["faces"].values()}
    keys.add("particle")
    return {k: TEXTURES[k] for k in sorted(keys)}


def check_model(path, m):
    """Every face texture variable is defined and every texture file exists; coordinates stay within [-16, 32]."""
    tex = m["textures"]
    for el in m["elements"]:
        for c in el["from"] + el["to"]:
            assert -16 <= c <= 32, (path, el)
        for fv in el["faces"].values():
            key = fv["texture"].lstrip("#")
            assert key in tex, (path, key)
    for v in tex.values():
        ns, p = v.split(":")
        assert ns == "tcgshop" and (A / f"textures/{p}.png").exists(), (path, v)


def main():
    for name, fn in TEX.items():
        png(A / f"textures/block/{name}.png", fn())
    count = elements = 0
    for name, fn in FIXTURES.items():
        W, H, D, els, light = fn()
        assert W * H * D <= 16, name
        t = used_textures(els)
        parts = slice_model(t, els, W, H, D)
        assert len(parts) == W * H * D, name
        v = {}
        for f, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
            for p in range(16):
                d = {"model": f"tcgshop:block/{name}_p{p if p in parts else 0}"}
                if y:
                    d["y"] = y
                v[f"facing={f},part={p}"] = d
        for p, m in parts.items():
            check_model(f"{name}_p{p}", m)
            write(A / f"models/block/{name}_p{p}.json", m)
        write(A / f"blockstates/{name}.json", {"variants": v})
        for d in v.values():
            assert (A / ("models/block/" + d["model"].split("/")[-1] + ".json")).exists(), d
        im = item_of(t, els, W, H, D)
        check_model(name + " item", im)
        write(A / f"models/item/{name}.json", im)
        write(ROOT / f"data/tcgshop/loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [
            {"type": "minecraft:item", "name": f"tcgshop:{name}"}], "conditions": [{"condition": "minecraft:survives_explosion"},
            {"condition": "minecraft:block_state_property", "block": f"tcgshop:{name}", "properties": {"part": "0"}}]}]})
        count += 1
        elements += len(els)
    print("noir shelves generated:", count, "| elements:", elements, "| textures:", len(TEX))


if __name__ == "__main__":
    main()
