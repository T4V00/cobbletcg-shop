#!/usr/bin/env python3
"""
1.9.0 (Phase 5): validator for the design JSON v2 folders (research_2_0/phase5_contract.md):
data/tcgshop/tcgshop_village_shop, tcgshop_tower, tcgshop_gym, tcgshop_prefab.

Usage:  python -I -X utf8 tools/validate_designs.py [folder ...]     (default: every one of the four that exists)
Exit code 1 when any design has an error.

Checks
  common     index.json lists exactly the folder's designs, ids unique and equal to the file name, size / anchor /
             palette / blocks / clear well formed and in bounds, no duplicate cells, clear never overlaps a block,
             y = 0 solid except the anchor cell, no floating blocks (every block 6-connected to the y = 0 layer),
             palette strings parse and name real block states (ids, property names and values).
  village    9..15 x 6..16 x 9..15; keeper = 1, guard 2..3, door >= 1, sign >= 1, reinforce = 1 (outside, in bounds),
             display 1..6 with valid kinds, >= 1 COUNTER, exactly 1 SHOWCASE, >= 1 BOX_SHELF|BOX_PALLET, every display
             footprint (DisplayKind.partPos) in bounds, free of static blocks and standing on a solid floor; NPC spots
             free with head room; ids <archetype>_<theme>, focus known.
  tower      17..27 x 50..84, square; receptionist = 1, master floors 1..5, lift floors 0..5, arrive floors 1..6, prize = 1,
             door >= 1, tcgshop:tower_gate in the palette.
  gym        15..25 x 8..14 x 15..25; leader = 1, trainer 2..3, table >= 1 (a tcgshop:play_table block there), door >= 1.
  prefab     stone 18 x <=8 x 16, iron 30 x <=10 x 26, gold 36 x <=12 x 32; core = 1, display kinds valid, door >= 1.

Block states are checked against the vanilla data report (build/mc-reports/reports/blocks.json: generated once from
the Loom server jar with `java -DbundlerMainClass=net.minecraft.data.Main -jar server.jar --reports`); without Java or
the jar it falls back to the 1.21.1 client jar's blockstate files (ids and the property values they mention, warning).
tcgshop: ids are checked against assets/tcgshop/blockstates.
"""
import json
import re
import shutil
import subprocess
import sys
import zipfile
from collections import Counter
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
RES = PROJECT / "common" / "src" / "main" / "resources"
DATA = RES / "data" / "tcgshop"
FOLDERS = ["tcgshop_village_shop", "tcgshop_tower", "tcgshop_gym", "tcgshop_prefab"]
REPORT = PROJECT / "build" / "mc-reports" / "reports" / "blocks.json"
LOOM = Path.home() / ".gradle" / "caches" / "fabric-loom" / "1.21.1"

ARCHETYPES = {"kiosk", "cottage", "townhouse", "market", "barn", "lighthouse", "greenhouse", "traincar",
              "pagoda", "dome", "windmill", "arcade", "bigtop", "galleon"}
THEMES = {"oak", "sandstone", "spruce", "acacia", "cherry"}
FOCUSES = {"vintage", "modern", "pocket", "kids", "graded", "warehouse", "mixed"}
VILLAGE_DISPLAYS = {"COUNTER", "SHOWCASE", "BOX_SHELF", "BOX_PALLET", "PACK_SHELF", "CARD_WALL", "PEDESTAL",
                    "DISPLAY_CASE", "GONDOLA", "CARD_STAND"}
PREFAB_EXTRA = {"CASH_REGISTER", "PLAY_TABLE"}
DIRV = {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}


# ====================================================================================== block-state knowledge

def load_vanilla():
    """{"minecraft:id": {prop: [values]}} from the data report (generated on demand), or None."""
    if not REPORT.exists():
        jar = LOOM / "minecraft-server.jar"
        java = shutil.which("java")
        if jar.exists() and java:
            work = PROJECT / "build" / "mc-reports"
            work.mkdir(parents=True, exist_ok=True)
            print(f"[validate] generating the vanilla block report from {jar} ...")
            try:
                subprocess.run([java, "-DbundlerMainClass=net.minecraft.data.Main", "-jar", str(jar), "--reports",
                                "--output", str(work)], cwd=str(work), check=True, capture_output=True, timeout=600)
            except Exception as e:  # noqa: BLE001
                print(f"[validate] WARNING: could not generate the report: {e}")
    if REPORT.exists():
        rep = json.loads(REPORT.read_text(encoding="utf-8"))
        return {k: v.get("properties", {}) for k, v in rep.items()}
    return None


def load_client_blockstates():
    """Fallback: ids (and the property values their variants mention) from the client jar's blockstate files."""
    jar = LOOM / "minecraft-client.jar"
    if not jar.exists():
        return None
    out = {}
    with zipfile.ZipFile(jar) as z:
        for n in z.namelist():
            if n.startswith("assets/minecraft/blockstates/") and n.endswith(".json"):
                out["minecraft:" + n.rsplit("/", 1)[1][:-5]] = blockstate_props(json.loads(z.read(n)))
    return out


def blockstate_props(js):
    props = {}
    for key in js.get("variants", {}):
        for kv in key.split(","):
            if "=" in kv:
                k, v = kv.split("=", 1)
                props.setdefault(k, set()).add(v)
    for part in js.get("multipart", []):
        conds = part.get("when", {})
        for c in conds.get("OR", [conds]) if isinstance(conds, dict) else []:
            for k, v in c.items():
                if k == "OR":
                    continue
                for vv in str(v).split("|"):
                    props.setdefault(k, set()).add(vv)
    return {k: sorted(v) for k, v in props.items()}


def load_tcgshop():
    out = {}
    d = RES / "assets" / "tcgshop" / "blockstates"
    for f in d.glob("*.json"):
        try:
            out["tcgshop:" + f.stem] = blockstate_props(json.loads(f.read_text(encoding="utf-8")))
        except Exception:  # noqa: BLE001
            out["tcgshop:" + f.stem] = {}
    return out


def display_sizes():
    """DisplayKind name -> (w, h, d) parsed from shop/DisplayKind.java."""
    src = (PROJECT / "common" / "src" / "main" / "java" / "dev" / "tcgshop" / "shop" / "DisplayKind.java").read_text(encoding="utf-8")
    return {m.group(1): (int(m.group(2)), int(m.group(3)), int(m.group(4)))
            for m in re.finditer(r"^\s{4}([A-Z_]+)\((\d+),\s*(\d+),\s*(\d+),", src, re.M)}


STATE_RE = re.compile(r"^([a-z0-9_.-]+):([a-z0-9_/.-]+)(?:\[(.*)\])?$")


def parse_state(s):
    m = STATE_RE.match(s)
    if not m:
        return None
    props = {}
    if m.group(3):
        for kv in m.group(3).split(","):
            if "=" not in kv:
                return None
            k, v = kv.split("=", 1)
            props[k.strip()] = v.strip()
    return m.group(1) + ":" + m.group(2), props


NONFULL = ("stairs", "slab", "pane", "fence", "door", "trapdoor", "_wall", "carpet", "lantern", "torch", "potted",
           "flower_pot", "button", "rail", "ladder", "sign", "iron_bars", "petals", "air", "dirt_path", "pressure_plate",
           "leaves", "chain", "candle", "cactus", "end_rod", "snow")


def part_offset(facing, i, j, k):
    return {"south": (-i, j, -k), "west": (k, j, -i), "east": (-k, j, i)}.get(facing, (i, j, k))


# ====================================================================================== validation


class Result:
    def __init__(self):
        self.errors, self.warnings = [], []

    def err(self, where, msg):
        self.errors.append(f"{where}: {msg}")

    def warn(self, where, msg):
        self.warnings.append(f"{where}: {msg}")


def validate_file(path, folder, vanilla, tcg, sizes, res, stats):
    where = f"{folder}/{path.name}"
    try:
        d = json.loads(path.read_text(encoding="utf-8"))
    except Exception as e:  # noqa: BLE001
        res.err(where, f"bad JSON: {e}")
        return None
    did = d.get("id")
    if did != path.stem:
        res.err(where, f"id {did!r} != file name")
    if d.get("v") != 2:
        res.err(where, "v must be 2")
    kind = d.get("kind")
    expected_kind = {"tcgshop_village_shop": "village_shop", "tcgshop_tower": "tower", "tcgshop_gym": "gym",
                     "tcgshop_prefab": "prefab"}.get(folder)
    if kind != expected_kind:
        res.err(where, f"kind {kind!r}, expected {expected_kind!r}")
    for key in ("nameKey", "size", "anchor", "palette", "blocks", "clear", "markers"):
        if key not in d:
            res.err(where, f"missing {key}")
            return did
    w, h, dd = d["size"]
    ax, ay, az = d["anchor"]

    def inb(x, y, z):
        return 0 <= x < w and 0 <= y < h and 0 <= z < dd

    # palette
    pal = []
    for i, s in enumerate(d["palette"]):
        p = parse_state(s)
        if p is None:
            res.err(where, f"palette[{i}] does not parse: {s}")
            pal.append(("?", {}))
            continue
        bid, props = p
        known = (vanilla if bid.startswith("minecraft:") else tcg if bid.startswith("tcgshop:") else None)
        if known is None:
            res.err(where, f"palette[{i}] unknown namespace: {s}")
        elif bid not in known:
            res.err(where, f"palette[{i}] unknown block: {bid}")
        else:
            allowed = known[bid]
            for k, v in props.items():
                if k not in allowed:
                    if bid.startswith("minecraft:") and vanilla is not None and not FALLBACK:
                        res.err(where, f"palette[{i}] {bid} has no property {k}")
                    else:
                        res.warn(where, f"palette[{i}] {bid}: property {k} not seen in its blockstate file")
                elif v not in allowed[k]:
                    res.err(where, f"palette[{i}] {bid}[{k}={v}] not one of {allowed[k]}")
        pal.append(p)
    # blocks
    cells = {}
    b = d["blocks"]
    if len(b) % 4:
        res.err(where, "blocks length is not a multiple of 4")
    for i in range(0, len(b) - 3, 4):
        x, y, z, pi = b[i:i + 4]
        if not inb(x, y, z):
            res.err(where, f"block out of bounds {x},{y},{z}")
            continue
        if not (0 <= pi < len(pal)):
            res.err(where, f"bad palette index {pi} at {x},{y},{z}")
            continue
        if (x, y, z) in cells:
            res.err(where, f"duplicate block at {x},{y},{z}")
        cells[(x, y, z)] = pal[pi][0]
    clear = set()
    c = d["clear"]
    for i in range(0, len(c) - 2, 3):
        x, y, z = c[i:i + 3]
        if not inb(x, y, z):
            res.err(where, f"clear cell out of bounds {x},{y},{z}")
        if (x, y, z) in cells:
            res.err(where, f"clear cell {x},{y},{z} holds a block")
        clear.add((x, y, z))
    fpi = d.get("foundation", -1)
    if fpi is None or not (-1 <= fpi < len(pal)):
        res.err(where, f"bad foundation index {fpi}")
    # anchor
    if not inb(ax, ay, az):
        res.err(where, f"anchor out of bounds {ax},{ay},{az}")
    if kind in ("village_shop", "tower", "gym"):
        if ay != 0:
            res.err(where, "anchor must be on the y = 0 layer")
        if (ax, ay, az) in cells or (ax, ay, az) in clear:
            res.err(where, "anchor cell must be empty (the anchor block goes there)")
    # y = 0 solid
    holes = [(x, z) for x in range(w) for z in range(dd) if (x, 0, z) not in cells and (x, 0, z) != (ax, ay, az)]
    if holes:
        (res.warn if kind == "prefab" else res.err)(where, f"{len(holes)} holes in the y = 0 layer, e.g. {holes[:3]}")
    # floating blocks
    seen = {p for p in cells if p[1] == 0}
    seen.add((ax, ay, az))  # 1.9.0: the anchor block is solid too (it may hold a carpet above it)
    todo = list(seen)
    while todo:
        x, y, z = todo.pop()
        for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            q = (x + dx, y + dy, z + dz)
            if q in cells and q not in seen:
                seen.add(q)
                todo.append(q)
    floating = [p for p in cells if p not in seen]
    if floating:
        res.err(where, f"{len(floating)} floating blocks, e.g. {sorted(floating)[:4]}")
    # markers
    marks = d["markers"]
    by = Counter(m.get("type") for m in marks)

    def free(x, y, z):
        return inb(x, y, z) and (x, y, z) not in cells

    def solid(x, y, z):
        n = cells.get((x, y, z))
        return n is not None and not any(t in n for t in NONFULL)

    for m in marks:
        pos = m.get("pos")
        if not pos or len(pos) != 3 or not inb(*pos):
            res.err(where, f"marker {m.get('type')} out of bounds: {pos}")
        if m.get("facing") not in DIRV:
            res.err(where, f"marker {m.get('type')} at {pos} has bad facing {m.get('facing')!r}")
    ok_marks = [m for m in marks if m.get("pos") and len(m["pos"]) == 3 and inb(*m["pos"]) and m.get("facing") in DIRV]
    if kind == "village_shop":
        if not (9 <= w <= 15 and 6 <= h <= 16 and 9 <= dd <= 15):
            res.err(where, f"size {w}x{h}x{dd} outside 9..15 x 6..16 x 9..15")
        arche, _, theme = (did or "").partition("_")
        if arche not in ARCHETYPES or theme not in THEMES or d.get("archetype") != arche or d.get("theme") != theme:
            res.err(where, "id must be <archetype>_<theme> and match the archetype/theme fields")
        if d.get("focus") not in FOCUSES:
            res.err(where, f"focus {d.get('focus')!r} unknown")
        if d.get("nameKey") != f"tcgshop.lcs.design.{did}":
            res.err(where, "nameKey must be tcgshop.lcs.design.<id>")
        for t, lo, hi in (("keeper", 1, 1), ("guard", 2, 3), ("door", 1, 99), ("sign", 1, 99), ("reinforce", 1, 1),
                          ("display", 1, 6)):
            if not (lo <= by[t] <= hi):
                res.err(where, f"{by[t]} {t} markers (want {lo}..{hi})")
        disp = [m for m in ok_marks if m["type"] == "display"]
        kinds = Counter(m.get("kind") for m in disp)
        if kinds["COUNTER"] < 1:
            res.err(where, "no COUNTER display")
        if kinds["SHOWCASE"] != 1:
            res.err(where, f"{kinds['SHOWCASE']} SHOWCASE displays (want exactly 1)")
        if kinds["BOX_SHELF"] + kinds["BOX_PALLET"] < 1:
            res.err(where, "no BOX_SHELF or BOX_PALLET display")
        taken = {}
        for m in disp:
            k = m.get("kind")
            if k not in VILLAGE_DISPLAYS or k not in sizes:
                res.err(where, f"display kind {k!r} not allowed")
                continue
            x, y, z = m["pos"]
            sw, sh, sd = sizes[k]
            if not solid(x, y - 1, z):
                res.err(where, f"{k} at {m['pos']} does not stand on a solid block")
            for kk in range(sd):
                for j in range(sh):
                    for i in range(sw):
                        ox, oy, oz = part_offset(m["facing"], i, j, kk)
                        q = (x + ox, y + oy, z + oz)
                        if not free(*q):
                            res.err(where, f"{k} at {m['pos']} facing {m['facing']}: part {q} is blocked or out of bounds")
                        elif q in taken:
                            res.err(where, f"{k} at {m['pos']} overlaps {taken[q]}")
                        taken[q] = k
        for m in ok_marks:
            if m["type"] in ("keeper", "guard", "reinforce"):
                x, y, z = m["pos"]
                if not (free(x, y, z) or "carpet" in cells.get((x, y, z), "")) or not free(x, y + 1, z) \
                        or (x, y, z) in taken or (x, y + 1, z) in taken:
                    res.err(where, f"{m['type']} spot {m['pos']} has no room for an NPC")
            if m["type"] == "sign":
                x, y, z = m["pos"]
                dx, dz = DIRV[m["facing"]]
                if not free(x, y, z) or (x - dx, y, z - dz) not in cells:
                    res.err(where, f"sign at {m['pos']} needs an empty cell on a wall")
            if m["type"] == "door":
                n = cells.get(tuple(m["pos"]))
                if n is not None and not n.endswith("_door"):
                    res.err(where, f"door marker {m['pos']} sits on {n}")
        doors = [tuple(m["pos"]) for m in ok_marks if m["type"] == "door"]
        for m in ok_marks:
            if m["type"] == "reinforce" and doors and min(abs(m["pos"][0] - p[0]) + abs(m["pos"][2] - p[2]) for p in doors) > 3:
                res.err(where, f"reinforce spot {m['pos']} is not by a door")
        stats["displays"] += len(disp)
        stats["guards"] += by["guard"]
    elif kind == "tower":
        if not (17 <= w <= 27 and 50 <= h <= 84 and dd == w):
            res.err(where, f"size {w}x{h}x{dd} (want 17..27 x 50..84, square)")
        for t, lo, hi in (("receptionist", 1, 1), ("prize", 1, 1), ("door", 1, 99)):
            if not (lo <= by[t] <= hi):
                res.err(where, f"{by[t]} {t} markers (want {lo}..{hi})")
        for t, need in (("master", range(1, 6)), ("lift", range(0, 6)), ("arrive", range(1, 7))):
            have = {m.get("floor") for m in ok_marks if m["type"] == t}
            miss = [f for f in need if f not in have]
            if miss:
                res.err(where, f"{t} markers missing floors {miss}")
        if not any(p[0] == "tcgshop:tower_gate" for p in pal):
            res.err(where, "no tcgshop:tower_gate in the palette")
    elif kind == "gym":
        if not (15 <= w <= 25 and 8 <= h <= 14 and 15 <= dd <= 25):
            res.err(where, f"size {w}x{h}x{dd} outside 15..25 x 8..14 x 15..25")
        for t, lo, hi in (("leader", 1, 1), ("trainer", 2, 3), ("table", 1, 99), ("door", 1, 99)):
            if not (lo <= by[t] <= hi):
                res.err(where, f"{by[t]} {t} markers (want {lo}..{hi})")
        for m in ok_marks:
            if m["type"] == "table" and cells.get(tuple(m["pos"])) != "tcgshop:play_table":
                res.err(where, f"table marker {m['pos']} has no tcgshop:play_table block")
        # 2.2.1: table order as Java reads it (Gyms.tableFor): table 0 = the arena table (text "arena") within 2 blocks
        # of the leader, table i + 1 within 3 blocks of trainer i, trainers ordered by kind like Gyms.resolve
        tables = [m for m in ok_marks if m["type"] == "table"]
        leaders = [m for m in ok_marks if m["type"] == "leader"]
        trainers = sorted((m for m in ok_marks if m["type"] == "trainer"), key=lambda m: str(m.get("kind", "")))

        def near(a, b, r):
            return max(abs(a["pos"][k] - b["pos"][k]) for k in range(3)) <= r
        if tables and tables[0].get("text") != "arena":
            res.err(where, f"first table marker {tables[0]['pos']} is not the arena table (text {tables[0].get('text')!r})")
        if tables and leaders and not near(tables[0], leaders[0], 2):
            res.err(where, f"arena table {tables[0]['pos']} is more than 2 blocks from the leader {leaders[0]['pos']}")
        for i, m in enumerate(trainers):
            if i + 1 >= len(tables):
                res.err(where, f"no table marker {i + 1} for trainer {m.get('kind')!r}")
            elif not near(tables[i + 1], m, 3):
                res.err(where, f"table {i + 1} {tables[i + 1]['pos']} is more than 3 blocks from trainer "
                               f"{m.get('kind')!r} {m['pos']}")
    elif kind == "prefab":
        limits = {"stone": (18, 8, 16), "iron": (30, 10, 26), "gold": (36, 12, 32)}
        tier = next((t for t in limits if t in (did or "")), None)
        if tier is None:
            res.err(where, "prefab id must name its tier (stone/iron/gold)")
        else:
            lw, lh, ld = limits[tier]
            if not (w == lw and h <= lh and dd == ld):
                res.err(where, f"size {w}x{h}x{dd} (want {lw} x <={lh} x {ld})")
        for t, lo, hi in (("core", 1, 1), ("door", 1, 99)):
            if not (lo <= by[t] <= hi):
                res.err(where, f"{by[t]} {t} markers (want {lo}..{hi})")
        for m in ok_marks:
            if m["type"] == "display" and m.get("kind") not in sizes and m.get("kind") not in PREFAB_EXTRA:
                res.err(where, f"display kind {m.get('kind')!r} unknown")
    stats["blocks"] += len(cells)
    stats["designs"] += 1
    return did


FALLBACK = False


def main(argv):
    global FALLBACK
    folders = argv or [f for f in FOLDERS if (DATA / f).is_dir()]
    vanilla = load_vanilla()
    if vanilla is None:
        vanilla = load_client_blockstates()
        FALLBACK = True
        if vanilla is None:
            print("[validate] WARNING: no vanilla block list (no report, no client jar): minecraft ids are NOT checked")
        else:
            print("[validate] WARNING: using the client jar's blockstate files (property names only partly checked)")
    tcg = load_tcgshop()
    sizes = display_sizes()
    res = Result()
    total = 0
    for folder in folders:
        root = DATA / folder
        if not root.is_dir():
            res.err(folder, "folder missing")
            continue
        stats = Counter()
        files = sorted(p for p in root.glob("*.json") if p.name != "index.json")
        ids = []
        for p in files:
            did = validate_file(p, folder, vanilla if vanilla is not None else {}, tcg, sizes, res, stats)
            if did:
                ids.append(did)
        dup = [k for k, v in Counter(ids).items() if v > 1]
        if dup:
            res.err(folder, f"duplicate ids {dup}")
        idx = root / "index.json"
        if not idx.exists():
            res.err(folder, "index.json missing")
        else:
            listed = json.loads(idx.read_text(encoding="utf-8"))
            if sorted(listed) != sorted(ids) or len(set(listed)) != len(listed):
                res.err(folder, f"index.json does not match the files: missing {sorted(set(ids) - set(listed))}, "
                                f"extra {sorted(set(listed) - set(ids))}")
        total += stats["designs"]
        extra = f", {stats['displays']} displays, {stats['guards']} guard spots" if folder == "tcgshop_village_shop" else ""
        print(f"[validate] {folder}: {stats['designs']} designs, {stats['blocks']} static blocks{extra}")
    for wmsg in res.warnings[:40]:
        print("WARN  " + wmsg)
    for e in res.errors:
        print("ERROR " + e)
    print(f"[validate] {total} designs, {len(res.errors)} errors, {len(res.warnings)} warnings")
    return 1 if res.errors else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
