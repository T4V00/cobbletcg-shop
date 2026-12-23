#!/usr/bin/env python3
"""
2.7.0: shared kit for hand-made building designs (design JSON v2): a cell grid with the block-state helpers of
gen_village_shops.py, roofs, checks, export, and a quick isometric preview (needs numpy; average texture colours).
Frame: authored facing SOUTH, +z = from the street into the building, front wall at low z, y = 0 floor, walk level y = 1.
"""
import io
import json
import re
import struct
import sys
import zipfile
import zlib
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import gen_village_shops as gv  # noqa: E402

S, fam, DIRV, OPP, CCW = gv.S, gv.fam, gv.DIRV, gv.OPP, gv.CCW
PROJECT = HERE.parent
DATA = PROJECT / "common/src/main/resources/data/tcgshop"
MODS = PROJECT.parents[2] / "COBBLEVERSE - Pokemon Adventure [Cobblemon] (1)" / "mods"


def P(s):
    """'minecraft:oak_stairs[facing=east]' or 'oak_planks' -> state tuple."""
    m = re.match(r"^([a-z0-9_:./-]+)(?:\[(.*)\])?$", s)
    return S(m.group(1), **dict(kv.split("=") for kv in m.group(2).split(","))) if m.group(2) else S(m.group(1))


def st(s):
    return P(s) if isinstance(s, str) else s


class Build:
    def __init__(self, id_, w, h, d):
        self.id, self.w, self.h, self.d = id_, w, h, d
        self.cells, self.markers = {}, []
        self.foundation = "stone_bricks"
        self.anchor = (w // 2, 0, 0)

    def inb(self, x, y, z):
        return 0 <= x < self.w and 0 <= y < self.h and 0 <= z < self.d

    def put(self, x, y, z, s):
        if not self.inb(x, y, z):
            raise ValueError(f"{self.id}: out of bounds {x},{y},{z} {s}")
        if s is None:
            self.cells.pop((x, y, z), None)
        else:
            self.cells[(x, y, z)] = st(s)

    def soft(self, x, y, z, s):
        if self.inb(x, y, z) and (x, y, z) not in self.cells:
            self.put(x, y, z, s)

    def get(self, x, y, z):
        return self.cells.get((x, y, z))

    def box(self, x0, y0, z0, x1, y1, z1, s):
        s = st(s) if s is not None else None
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.put(x, y, z, s)

    def ring(self, x0, z0, x1, z1, y0, y1, s):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.put(x, y, z0, s); self.put(x, y, z1, s)
            for z in range(z0, z1 + 1):
                self.put(x0, y, z, s); self.put(x1, y, z, s)

    def posts(self, pts, y0, y1, s):
        for x, z in pts:
            self.box(x, y0, z, x, y1, z, s)

    def door(self, x, z, wood, out="north", hinge="left", y=1, mark=True):
        f = OPP[out]
        for i, half in enumerate(("lower", "upper")):
            self.put(x, y + i, z, S(wood + "_door", facing=f, half=half, hinge=hinge, open="false", powered="false"))
        if mark:
            self.mark("door", x, y, z, out)

    def mark(self, typ, x, y, z, facing="north", kind="", floor=0, text=""):
        self.markers.append({"type": typ, "pos": [x, y, z], "facing": facing, "kind": kind, "floor": floor, "text": text})

    def stair(self, x, y, z, f, facing, half="bottom"):
        self.put(x, y, z, S(f + "_stairs", facing=facing, half=half, shape="straight"))

    def slab(self, x, y, z, f, typ="bottom"):
        self.put(x, y, z, S(f + "_slab", type=typ))

    def lantern(self, x, y, z, hanging=True, kind="lantern"):
        self.put(x, y, z, S(kind, hanging=str(hanging).lower(), waterlogged="false"))

    def bed(self, x, y, z, color, facing):
        """foot at x,z; the head one step towards facing"""
        dx, dz = DIRV[facing]
        self.put(x, y, z, S(color + "_bed", facing=facing, part="foot", occupied="false"))
        self.put(x + dx, y, z + dz, S(color + "_bed", facing=facing, part="head", occupied="false"))

    def gable(self, x0, z0, x1, z1, y, f, ridge="x", fill=None, full=None):
        """Gable roof over the rectangle (already including the overhang); returns the top y."""
        full = full or f + "_planks"
        a0, a1 = (z0, z1) if ridge == "x" else (x0, x1)
        lo, hi, yy = a0, a1, y
        rng = range(x0, x1 + 1) if ridge == "x" else range(z0, z1 + 1)
        while lo <= hi:
            for r in rng:
                if lo == hi:
                    self.put(*((r, yy, lo) if ridge == "x" else (lo, yy, r)), S(f + "_slab", type="bottom") if hi - lo == 0 else full)
                else:
                    if ridge == "x":
                        self.stair(r, yy, lo, f, "south"); self.stair(r, yy, hi, f, "north")
                    else:
                        self.stair(lo, yy, r, f, "east"); self.stair(hi, yy, r, f, "west")
            if fill:
                ends, inset = fill[1], range(lo + 1, hi)
                for e in ends:
                    for a in inset:
                        p = (e, yy, a) if ridge == "x" else (a, yy, e)
                        if p not in self.cells:
                            self.put(*p, fill[0])
            lo += 1; hi -= 1; yy += 1
        return yy - 1

    def hip(self, x0, z0, x1, z1, y, f, top=None, steps=99):
        """Hip roof; stops after `steps` rings and closes with `top` (full block)."""
        i = 0
        while x0 <= x1 and z0 <= z1:
            if i >= steps or x1 - x0 < 1 or z1 - z0 < 1:
                self.box(x0, y, z0, x1, y, z1, top or S(f + "_slab", type="bottom"))
                return y
            for x in range(x0, x1 + 1):
                self.stair(x, y, z0, f, "south"); self.stair(x, y, z1, f, "north")
            for z in range(z0, z1 + 1):
                self.stair(x0, y, z, f, "east"); self.stair(x1, y, z, f, "west")
            self.stair(x0, y, z0, f, "south"); self.stair(x1, y, z0, f, "south")
            self.stair(x0, y, z1, f, "north"); self.stair(x1, y, z1, f, "north")
            x0 += 1; z0 += 1; x1 -= 1; z1 -= 1; y += 1; i += 1
        return y - 1

    # -------------------------------------------------------------- finish
    def finish(self):
        c = self.cells
        for (x, y, z), s in list(c.items()):
            n = s[0]
            nb = lambda d: c.get((x + DIRV[d][0], y, z + DIRV[d][1]))  # noqa: E731
            if n.endswith("pane") or n.endswith("_bars") or n == "iron_bars":
                c[(x, y, z)] = gv.with_props(s, waterlogged="false", **{d: gv.connects_pane(nb(d)) for d in DIRV})
            elif n.endswith("_fence"):
                c[(x, y, z)] = gv.with_props(s, waterlogged="false", **{d: gv.connects_fence(n, nb(d), d) for d in DIRV})
            elif n.endswith("_wall") and not n.endswith("sign"):
                con = {d: gv.connects_pane(nb(d)) or (nb(d) is not None and nb(d)[0].endswith(("_wall", "_gate"))) for d in DIRV}
                up = c.get((x, y + 1, z))
                line = (con["north"] and con["south"] and not con["east"] and not con["west"]) or \
                       (con["east"] and con["west"] and not con["north"] and not con["south"])
                c[(x, y, z)] = gv.with_props(s, up=not line or up is not None, waterlogged="false",
                                             **{d: ("tall" if up is not None and up[0].endswith("_wall") else "low") if con[d] else "none" for d in DIRV})
        for (x, y, z), s in list(c.items()):
            if s[0].endswith("_stairs"):
                c[(x, y, z)] = gv.with_props(s, waterlogged="false", shape=gv.stair_shape(self, x, y, z, s))
            elif s[0].endswith("_leaves"):
                c[(x, y, z)] = gv.with_props(s, persistent="true")

    def floating(self):
        seen = {p for p in self.cells if p[1] == 0} | {self.anchor}
        todo = list(seen)
        while todo:
            x, y, z = todo.pop()
            for q in ((x + 1, y, z), (x - 1, y, z), (x, y + 1, z), (x, y - 1, z), (x, y, z + 1), (x, y, z - 1)):
                if q in self.cells and q not in seen:
                    seen.add(q); todo.append(q)
        return [p for p in self.cells if p not in seen]

    def export(self, kind, name_key, archetype="", theme="", focus="", anchor_empty=False, clear_all=True):
        self.finish()
        if anchor_empty:
            self.cells.pop(self.anchor, None)
        pal, index, blocks = [], {}, []

        def pi(s):
            k = gv.sstr(s)
            if k not in index:
                index[k] = len(pal); pal.append(k)
            return index[k]

        for p in sorted(self.cells, key=lambda q: (q[1], q[2], q[0])):
            blocks += [*p, pi(self.cells[p])]
        clear = []
        if clear_all:
            for y in range(1, self.h):
                for z in range(self.d):
                    for x in range(self.w):
                        if (x, y, z) not in self.cells and (x, y, z) != tuple(self.anchor):
                            clear += [x, y, z]
        return {"v": 2, "id": self.id, "kind": kind, "nameKey": name_key, "archetype": archetype, "theme": theme, "focus": focus,
                "size": [self.w, self.h, self.d], "anchor": list(self.anchor), "palette": pal, "blocks": blocks, "clear": clear,
                "foundation": pi(st(self.foundation)) if self.foundation else -1, "markers": self.markers}


# ====================================================================================== state check (all namespaces)

_STATES = None
_JARS = None


def jars():
    global _JARS
    if _JARS is None:
        _JARS = {"minecraft": zipfile.ZipFile(Path.home() / ".gradle/caches/fabric-loom/1.21.1/minecraft-client.jar")}
        for ns, pat in (("create", "create-1.21.1-*.jar"), ("cobblemon", "Cobblemon-fabric-*.jar")):
            f = [p for p in MODS.iterdir() if p.match(pat)]
            if f:
                _JARS[ns] = zipfile.ZipFile(f[0])
    return _JARS


def read_asset(ns, path):
    if ns == "tcgshop":
        p = PROJECT / "common/src/main/resources/assets/tcgshop" / path
        return p.read_bytes() if p.exists() else None
    try:
        return jars()[ns].read(f"assets/{ns}/{path}")
    except KeyError:
        return None


def check_states(design):
    """Errors for block states that do not exist (vanilla report; other mods by their blockstate file)."""
    global _STATES
    import validate_designs as vd
    if _STATES is None:
        _STATES = vd.load_vanilla()
    bad = []
    for s in design["palette"]:
        bid, props = vd.parse_state(s)
        ns, path = bid.split(":")
        if ns == "minecraft":
            k = _STATES.get(bid)
            if k is None:
                bad.append("unknown " + bid); continue
            bad += [f"{bid}[{a}={b}]" for a, b in props.items() if a not in k or b not in k[a]]
        elif read_asset(ns, f"blockstates/{path}.json") is None:
            bad.append("unknown " + bid)
    return bad


# ====================================================================================== isometric preview

_COL = {}


def _png(data):
    import numpy as np
    w, h, bd, ct = struct.unpack(">IIBB", data[16:26])
    pos, idat, plte, trns = 8, b"", None, None
    while pos < len(data):
        ln, = struct.unpack(">I", data[pos:pos + 4]); t = data[pos + 4:pos + 8]; body = data[pos + 8:pos + 8 + ln]
        idat += body if t == b"IDAT" else b""
        plte = body if t == b"PLTE" else plte
        trns = body if t == b"tRNS" else trns
        pos += 12 + ln
    raw = zlib.decompress(idat)
    ch = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ct]
    stride = (w * ch * bd + 7) // 8
    bpp = max(1, ch * bd // 8)
    out, prev = [], bytearray(stride)
    for y in range(h):
        f = raw[y * (stride + 1)]; line = bytearray(raw[y * (stride + 1) + 1:(y + 1) * (stride + 1)])
        for i in range(stride):
            a = line[i - bpp] if i >= bpp else 0
            b = prev[i]; c = prev[i - bpp] if i >= bpp else 0
            if f == 1: line[i] = (line[i] + a) & 255
            elif f == 2: line[i] = (line[i] + b) & 255
            elif f == 3: line[i] = (line[i] + (a + b) // 2) & 255
            elif f == 4:
                p = a + b - c; pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                line[i] = (line[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        out.append(bytes(line)); prev = line
    px = []
    for line in out:
        if bd < 8:
            vals = [(line[i * bd // 8] >> (8 - bd - (i * bd) % 8)) & ((1 << bd) - 1) for i in range(w)]
        else:
            vals = [line[i * ch:(i + 1) * ch] for i in range(w)]
        for v in vals:
            if ct == 3:
                i = v if bd < 8 else v[0]
                px.append((*plte[i * 3:i * 3 + 3], trns[i] if trns and i < len(trns) else 255))
            elif ct == 0:
                g = v * 255 // ((1 << bd) - 1) if bd < 8 else v[0]; px.append((g, g, g, 255))
            elif ct == 4: px.append((v[0], v[0], v[0], v[1]))
            elif ct == 2: px.append((*v, 255))
            else: px.append(tuple(v))
    return np.array(px, dtype=float).reshape(h, w, 4)


def _tex(ref):
    ns, path = ref.split(":") if ":" in ref else ("minecraft", ref)
    d = read_asset(ns, f"textures/{path}.png")
    if not d:
        return (200, 60, 200), 1
    a = _png(d)
    a = a[:a.shape[1]] if a.shape[0] > a.shape[1] else a
    al = a[..., 3:4] / 255
    s = al.sum()
    return (tuple((a[..., :3] * al).sum((0, 1)) / s) if s > 0 else (0, 0, 0)), float(al.mean())


def colours(name):
    """(top rgb, side rgb, coverage) of a block id."""
    if name in _COL:
        return _COL[name]
    ns, path = name.split(":") if ":" in name else ("minecraft", name)
    tex = {}
    try:
        bs = json.loads(read_asset(ns, f"blockstates/{path}.json"))
        v = next(iter(bs["variants"].values())) if "variants" in bs else bs["multipart"][0]["apply"]
        m = (v[0] if isinstance(v, list) else v)["model"]
        for _ in range(8):
            mns, mp = m.split(":") if ":" in m else ("minecraft", m)
            j = json.loads(read_asset(mns, f"models/{mp}.json"))
            for k, t in j.get("textures", {}).items():
                tex.setdefault(k, t if isinstance(t, str) else t.get("sprite", ""))
            if "parent" not in j: break
            m = j["parent"]
    except Exception:  # noqa: BLE001
        pass

    def res(*keys):
        for k in keys:
            t, i = tex.get(k), 0
            while t and t.startswith("#") and i < 6:
                t, i = tex.get(t[1:]), i + 1
            if t and not t.startswith("#"):
                return t
        return next((t for t in tex.values() if t and not t.startswith("#")), None)

    top, side = res("up", "top", "end", "all", "texture", "particle"), res("side", "north", "front", "all", "wall", "texture", "pane", "particle")
    tint = (0.5, 0.75, 0.35) if any(t in path for t in ("leaves", "grass", "fern", "vine")) and "cherry" not in path and "azalea" not in path else (1, 1, 1)
    c1, c2 = _tex(top) if top else ((180, 180, 180), 1), _tex(side) if side else ((180, 180, 180), 1)
    if path == "water": c1 = c2 = ((60, 100, 220), 0.6); tint = (1, 1, 1)
    if path == "grass_block": c2 = ((130, 100, 70), 1)
    sc = (1, 1, 1) if path == "grass_block" else tint
    r = (tuple(a * b for a, b in zip(c1[0], tint)), tuple(a * b for a, b in zip(c2[0], sc)), c2[1])
    _COL[name] = r
    return r


def render(b, path, size=10, flip=False, cut=None):
    """Isometric picture seen from the street, front-left (flip = front-right). cut: hide everything above that y."""
    import numpy as np
    s = size; hs = s // 2
    cells = {p: v for p, v in b.cells.items() if cut is None or p[1] <= cut}
    W, D, H = b.w, b.d, b.h
    img = np.full(((W + D) * hs + H * s + 3 * s, (W + D) * s + 2 * s, 3), (150, 185, 220), dtype=float)
    ys, xs = np.mgrid[0:2 * s + 1, 0:2 * s]
    fx = np.abs(xs - s + .5) / s
    top = ys < s  # rhombus of the top face
    top = (np.abs(ys - hs + .5) / hs + fx) <= 1.02
    left = (~top) & (xs < s) & (ys >= xs * .5 + hs - 1) & (ys <= xs * .5 + hs + s)
    right = (~top) & (xs >= s) & (ys >= (2 * s - xs) * .5 + hs - 1) & (ys <= (2 * s - xs) * .5 + hs + s)
    full = lambda q: (n := cells.get(q)) is not None and gv.is_full(n) and "glass" not in n[0]  # noqa: E731
    order = sorted(cells, key=lambda p: ((-p[2]) + ((-(W - 1 - p[0])) if flip else (-p[0])), p[1]))
    for (x, y, z) in order:
        n = cells[(x, y, z)]
        name = n[0]; pr = dict(n[1])
        if name in ("air",) or "light[" in name: continue
        side = x + 1 if flip else x - 1
        if full((x, y + 1, z)) and full((side, y, z)) and full((x, y, z - 1)): continue
        ct, cs, cov = colours(name)
        gx = W - 1 - x if flip else x
        # seen from -x, -z looking in: +x runs to the left, +z to the right; the front (north) face is the left half
        px = ((W - 1 - gx) + z) * s
        py = ((W - 1 - gx) + (D - 1 - z)) * hs + (H - 1 - y) * s + s
        a = 1.0
        if "glass" in name or name.endswith("pane"): a = 0.45
        elif name == "water" or cov < .5: a = 0.75
        mask_t, mask_l, mask_r = top, left, right
        dy = 0
        if name.endswith("_slab") and pr.get("type") == "bottom" or name.endswith("snow"): dy = hs
        if "carpet" in name or "pressure_plate" in name or name in ("rail", "pink_petals", "snow"): dy = s - 1
        thin = any(t in name for t in ("fence", "lantern", "torch", "chain", "_wall", "rod", "flower", "tulip", "poppy", "dandelion", "bars", "button", "sapling", "candle", "head", "skull")) and "terracotta" not in name
        reg = img[py:py + 2 * s + 1, px:px + 2 * s]
        if reg.shape[:2] != top.shape: continue
        for m, c, sh in ((mask_t, ct, 1.0), (mask_l, cs, .84), (mask_r, cs, .62)):
            mm = m
            if thin: mm = m & (np.abs(xs - s) < s * .35)
            if dy: mm = np.roll(m, dy, 0) if m is mask_t else (m & (ys >= hs + dy))
            if name.endswith("_stairs") and m is not mask_t: sh *= .95
            reg[mm] = reg[mm] * (1 - a) + np.array(c) * sh * a
        if not thin and a == 1 and not dy:  # faint edges
            for m in (mask_l, mask_r):
                e = m & ((ys + (xs // 2 if m is mask_l else (2 * s - xs) // 2)) % s == 0)
                reg[e] *= .97
    g = np.clip(img, 0, 255).astype("uint8")
    used = np.where((np.abs(img - (150, 185, 220)).sum(2) > 1))
    y0, y1, x0, x1 = max(0, used[0].min() - 6), used[0].max() + 6, max(0, used[1].min() - 6), used[1].max() + 6
    g = g[y0:y1, x0:x1]
    if path:
        save(path, g)
    return g


def save(path, g):
    h, w = g.shape[:2]
    raw = b"".join(b"\0" + g[y].tobytes() for y in range(h))
    ch = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))  # noqa: E731
    Path(path).write_bytes(b"\x89PNG\r\n\x1a\n" + ch(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + ch(b"IDAT", zlib.compress(raw, 6)) + ch(b"IEND", b""))


def sheet(images, path, cols=4, pad=8):
    import numpy as np
    rows = [images[i:i + cols] for i in range(0, len(images), cols)]
    cw = max(i.shape[1] for i in images) + pad
    rh = [max(i.shape[0] for i in r) + pad for r in rows]
    out = np.full((sum(rh), cw * cols, 3), 255, dtype="uint8")
    y = 0
    for r, h in zip(rows, rh):
        for k, im in enumerate(r):
            out[y + h - pad - im.shape[0]:y + h - pad, k * cw:k * cw + im.shape[1]] = im
        y += h
    save(path, out)
