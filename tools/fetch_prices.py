#!/usr/bin/env python3
"""
Real-price generator for MasterBall Traders Co. (1.6.0 rewrite: catalog v2 + TCGdex join).

Sources (all free, no key):
  - TCGdex REST api.tcgdex.net/v2/en (MIT data): per card `variants_detailed[]` with `thirdParty.tcgplayer`
    (TCGplayer productId) and `pricing.cardmarket` (EUR). This is the join key between our catalog and TCGplayer.
  - tcgcsv.com: daily public mirror of the TCGplayer API. `/tcgplayer/3/{groupId}/prices` gives marketPrice /
    lowPrice per productId and subTypeName (Normal, Holofoil, Reverse Holofoil, 1st Edition...).
  - flibustier/pokemon-tcg-pocket-database (MIT) `rarities.json`: points per Pocket rarity (synthetic prices).

Price of each card, first hit wins:
  1. TCGdex join: the card's standard variant (normal/holo, no special foil or 1st edition stamp) -> its tcgplayer
     productId -> tcgcsv marketPrice of a matching subType (fallback lowPrice).
  2. Same productId, price embedded in TCGdex `pricing.tcgplayer` (when tcgcsv has no row for it).
  3. Legacy tcgcsv match inside the set's TCGplayer groups (number + name, then unique name, promo groups for
     ETB/UPC promos): the pre-1.6.0 algorithm, kept for cards TCGdex can't join (folded subsets, promos).
  4. Cardmarket via TCGdex `pricing.cardmarket`: trend (fallback avg30), EUR -> USD with EUR_USD below.
  Pocket sets (catalog `"pocket": true`): synthetic price by rarity (no real market), see POCKET_*.
  Cards with no price at all use the runtime fallback (set+rarity median, then global median, then Rarity.baseUsd).

Catalog: masterball-api data/masterball/cards/catalog.json. Catalog v2 (Phase 2 contract) gives every set a `tcgdex`
id; older catalogs are joined through LEGACY_TCGDEX / name matching, so the script works on both.

Output (format unchanged, keyed by "masterball:<set>/cards/<leaf>"):
  { "source": "...", "generated": "YYYY-MM-DD",
    "cards_usd":  { "masterball:paldeanevolved/cards/pal269": 92.5, ... },
    "sealed_usd": { "paldeanevolved": {"pack": 4.9, "box": 210.0, "etb": 55.0, "booster_bundle": 28.0, ...}, ... },
                  # 1.7.0: legacy pack/box/etb plus every catalog product key the set lists (see build_sealed)
    "rarity_median_usd": { "*": {"common": 0.19, ...}, "<set>": {...} },
    "stats": {...} }            # informative only, ignored by the mod
  Optional (--write-variants): print-variant prices ("v": reverse_holo, first_edition, poke_ball...) written into
  masterball-api data/masterball/rarity/cards.json for cards that already have an entry.

Usage:
  python tools/fetch_prices.py                        # writes the bundled snapshot (tcgshop_prices/cards.json)
  python tools/fetch_prices.py --out prices.json --compact          # GitHub Action (rolling "prices" release)
  python tools/fetch_prices.py --offline              # cache only (no network)
  python tools/fetch_prices.py --sealed-only          # 1.7.0: rewrite sealed_usd only, cards_usd untouched
Cache: masterball-api/tools/cache/prices (override with --cache). Standard library only.
"""
import argparse
import collections
import concurrent.futures
import datetime
import hashlib
import json
import math
import os
import re
import statistics
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
TCGSHOP = HERE.parent
API = TCGSHOP.parent / "masterball-api"
OUT = TCGSHOP / "common/src/main/resources/data/tcgshop/tcgshop_prices/cards.json"
API_CATALOG = API / "common/src/main/resources/data/masterball/cards/catalog.json"
API_LANG = API / "common/src/main/resources/assets/masterball/lang/en_us.json"
API_RARITY = API / "common/src/main/resources/data/masterball/rarity/cards.json"
DEFAULT_CACHE = API / "tools/cache/prices"

TCGCSV = "https://tcgcsv.com/tcgplayer/3"  # category 3 = Pokémon
TCGDEX = "https://api.tcgdex.net/v2/en"
POCKET_RARITIES_URL = "https://raw.githubusercontent.com/flibustier/pokemon-tcg-pocket-database/main/dist/rarities.json"
UA = {"User-Agent": "masterball-price-tool/2.0 (+https://github.com/T4V00/masterball-api)"}

# 1.6.0: Cardmarket prices are EUR. Constant rate (approx. the 2025-2026 EUR/USD average, ~1.16 USD per EUR);
# only used for the Cardmarket fallback (a few % of cards), so a fixed value keeps the output reproducible.
EUR_USD = 1.16

DAY = 86400
TTL_TCGCSV = 20 * 3600       # tcgcsv refreshes once a day (~20:00 UTC)
TTL_TCGDEX_SETS = 3 * DAY    # set card lists rarely change
TTL_POCKET = 30 * DAY

# 1.6.0: legacy catalog set id -> TCGdex set ids (main set first, then folded subsets). Only used when the catalog
# has no "tcgdex" field (catalog v1); every other legacy set matches TCGdex by name. Subsets folded into a main set
# (Trainer Gallery, Galarian Gallery, Shiny Vault, Classic Collection) are also found by SUBSET_SUFFIXES.
LEGACY_TCGDEX = {
    "ani30": ["30th", "30th-c"], "celebr25": ["cel25", "cel25cc"], "ffire": ["xy2"], "grising": ["sm2"],
    "hsilver": ["hgss1"], "mew151": ["sv03.5"], "paldeanevolved": ["sv02"], "pflames": ["me02"],
    "rclash": ["swsh2"], "rsapphire": ["ex1"], "sfable": ["sv06.5"], "silvertempest": ["swsh12"],
    "sstorm": ["ex2"], "unleashed": ["hgss2"], "hfates": ["sm115", "sma"],
}
SUBSET_SUFFIXES = ("tg", "gg", "sv", "c", "cc", "-c")

# Legacy tcgcsv matching (pre-1.6.0 algorithm, kept as the fallback for cards TCGdex can't join).
PROMO_GROUP_NAME = re.compile(r"(Promo|Black Star)", re.I)
SUFFIXES = r"(ETB|UPC|PROMO|PC|IR|SIR|SR|HR|UR|ACE|BS|BSP|TR|GC|NEO|RAINBOW|GOLD|FA|TG|GG|SV)"
PROMO_RE = re.compile(r"\s+(Promo\s+)?(ETB|UPC|PC|Promo)\s*$", re.I)

# Preferred subType of each card: normal/holo (and Unlimited in old sets) before reverse holo or 1st edition.
SUB_RANK = {"Normal": 0, "Holofoil": 0, "Unlimited": 0, "Unlimited Holofoil": 0,
            "Reverse Holofoil": 1, "1st Edition": 2, "1st Edition Holofoil": 2}
# TCGdex pricing.tcgplayer keys -> tcgcsv subTypeName
TCGDEX_SUBTYPE = {"normal": "Normal", "holofoil": "Holofoil", "reverse-holofoil": "Reverse Holofoil",
                  "1st-edition": "1st Edition", "1st-edition-holofoil": "1st Edition Holofoil",
                  "unlimited": "Unlimited", "unlimited-holofoil": "Unlimited Holofoil"}
# Which subTypes price each print-variant kind (first group with a value wins; max within the group)
KIND_SUBTYPES = {
    "base": [("Normal", "Holofoil", "Unlimited", "Unlimited Holofoil")],
    "reverse_holo": [("Reverse Holofoil",)],
    "first_edition": [("1st Edition Holofoil", "1st Edition")],
}
OTHER_KIND_SUBTYPES = [("Holofoil", "Normal", "Unlimited Holofoil", "Unlimited"), ("Reverse Holofoil",)]
# TCGdex variant foil -> our print-variant key (data/masterball/rarity/cards.json "v")
FOIL_KIND = {"pokeball": "poke_ball", "masterball": "master_ball", "duskball": "dusk_ball", "loveball": "love_ball",
             "quickball": "quick_ball", "friendball": "friend_ball"}

# 1.6.0: Pocket has no market. Price by rarity from rarities.json "points" (fallback values below):
# usd = POCKET_BASE_USD * (points / 35) ** POCKET_EXP, so a one-diamond common is ~0.10 USD and a crown ~60 USD.
POCKET_BASE_USD = 0.10
POCKET_EXP = 1.5
POCKET_CODE_KEY = {"C": "pocket_diamond_1", "U": "pocket_diamond_2", "R": "pocket_diamond_3",
                   "RR": "pocket_diamond_4", "AR": "pocket_star_1", "SR": "pocket_star_2", "SAR": "pocket_star_2",
                   "IM": "pocket_star_3", "S": "pocket_shiny_1", "SSR": "pocket_shiny_2", "UR": "pocket_crown"}
POCKET_POINTS_FALLBACK = {"C": 35, "U": 70, "R": 150, "RR": 500, "AR": 400, "SR": 1250, "SAR": 1250, "IM": 1500,
                          "S": 1000, "SSR": 1350, "UR": 2500}

# 1.7.0: sealed products are classified into the catalog product keys (Phase 3 contract). PRODUCT_RULES is a copy of
# masterball-api tools/gen_catalog_v2.py (the rules that built catalog "products"), so prices use the same buckets.
PRODUCT_RULES = [  # first match wins; None = not a product we track
    (re.compile(r"\bCase\b|\bDisplay\b|Code Card|\[Set of \d|Art Bundle|Bundle of|Jumbo|Binder|Portfolio|Sleeves|"
                r"Deck Box|Playmat|Card Sleeve|Pin\b|Coin\b|Dice\b|Figure|Plush", re.I), None),
    (re.compile(r"Pok[eé]mon Center Elite Trainer Box", re.I), "pc_etb"),
    (re.compile(r"Elite Trainer Box", re.I), "etb"),
    (re.compile(r"Half Booster Box", re.I), "half_box"),
    (re.compile(r"Booster Box", re.I), "booster_box"),
    (re.compile(r"Booster Bundle", re.I), "booster_bundle"),
    (re.compile(r"Build (&|and) Battle", re.I), "build_battle"),
    (re.compile(r"Sleeved Booster", re.I), "sleeved_pack"),
    (re.compile(r"Checklane", re.I), "checklane"),
    (re.compile(r"3[- ]Pack Blister|Three Pack Blister|3 Booster Blister", re.I), "blister_3"),
    (re.compile(r"Blister", re.I), "blister_1"),
    (re.compile(r"Mini Tin", re.I), "mini_tin"),
    (re.compile(r"\bTins?\b", re.I), "tin"),
    (re.compile(r"Ultra[- ]Premium Collection", re.I), "upc"),
    (re.compile(r"Super[- ]Premium Collection|Special Premium Collection", re.I), "spc"),
    (re.compile(r"Premium Collection", re.I), "premium_collection"),
    (re.compile(r"Advent|Holiday Calendar", re.I), "calendar"),
    (re.compile(r"Theme Deck|Battle Deck|Trainer Kit|Starter|League Battle|\bDeck\b", re.I), "deck"),
    (re.compile(r"Collection|\bBox\b", re.I), "collection"),
    (re.compile(r"Booster Pack|Booster$|\bPack\b", re.I), "booster_pack"),
]
# 1.7.0: extra exclusions for pricing only: multi-product bundles, Japanese, graded, retailer multi-packs and items
# the catalog rules would bucket into the wrong key (a 2-pack blister is not a 1-pack blister, a "Collection Pack" is
# not a collection box, a Build & Battle Stadium is not a Build & Battle Box, hanger boxes / posters / stickers are
# not collection boxes, master cartons are cases).
SEALED_PRICE_SKIP = re.compile(
    r"Japanese|\bJP\b|\b(PSA|CGC|BGS|SGC)\b|Graded|Set of|Bundle of|\bSet \[|\d-Pack\b(?! Blister)|Carton|"
    r"\b2[- ]Pack Blister|Collection Pack|Battle Stadium|Hanger|Fun Pack|Poster|Sticker|Costco|Sam's Club|Walmart|Target Exclusive", re.I)
# 1.7.0: catalog product keys (contract order) and booster packs inside, for the sanity ratio against the pack price
SEALED_KEYS = {"booster_pack": 1, "booster_box": 36, "half_box": 18, "etb": 9, "pc_etb": 11, "booster_bundle": 6,
               "tin": 4, "mini_tin": 2, "blister_1": 1, "blister_3": 3, "checklane": 1, "sleeved_pack": 1,
               "collection": 4, "premium_collection": 7, "spc": 12, "upc": 16, "build_battle": 4, "deck": 0}
# legacy key (pre-1.7.0 sealed_usd) -> catalog key of the same product
SEALED_LEGACY = {"pack": "booster_pack", "box": "booster_box", "etb": "etb"}
SEALED_RATIO = (0.25, 12.0)   # price / (packs x pack price) outside this: misclassified or freak listing, skipped
SEALED_LOW_ONLY_MAX = 2000.0  # lowPrice-only rows (no sales) above this are asking prices, not market: skipped


def log(*a):
    print(*a, file=sys.stderr, flush=True)


# ------------------------------------------------------------------------------------------------ HTTP + cache

class Http:
    def __init__(self, cache, offline=False):
        self.cache = Path(cache)
        self.cache.mkdir(parents=True, exist_ok=True)
        self.offline = offline
        self.requests = 0

    @staticmethod
    def _safe(name):
        return re.sub(r"[^A-Za-z0-9._-]", lambda m: "_%02x" % ord(m.group()), name)

    def json(self, rel, url, ttl):
        """Parsed JSON of url, cached at cache/rel. Fresh cache (age < ttl) is used as is; a failed download
        falls back to a stale cache. Returns None for 404 / no data."""
        f = self.cache / rel
        if f.exists() and (self.offline or time.time() - f.stat().st_mtime < ttl):
            try:
                return json.loads(f.read_text(encoding="utf-8"))
            except ValueError:
                pass
        if self.offline:
            return None
        for attempt in range(4):
            try:
                self.requests += 1
                with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60) as r:
                    raw = r.read()
                data = json.loads(raw)
                f.parent.mkdir(parents=True, exist_ok=True)
                tmp = f.with_suffix(f.suffix + ".tmp")
                tmp.write_bytes(raw)
                os.replace(tmp, f)
                return data
            except urllib.error.HTTPError as e:
                if e.code == 404:
                    return None
                log(f"  {url}: HTTP {e.code} (retry {attempt + 1})")
            except Exception as e:  # noqa: BLE001
                log(f"  {url}: {e} (retry {attempt + 1})")
            time.sleep(1.5 * 2 ** attempt)
        if f.exists():
            log(f"  {url}: using stale cache")
            return json.loads(f.read_text(encoding="utf-8"))
        return None

    # tcgcsv
    def tcgcsv(self, path):
        d = self.json(f"tcgcsv/{self._safe(path)}.json", f"{TCGCSV}/{path}", TTL_TCGCSV)
        return (d or {}).get("results") or []

    # TCGdex
    def tcgdex_sets(self):
        return self.json("tcgdex/sets_en.json", f"{TCGDEX}/sets", DAY) or []

    def tcgdex_set(self, set_id):
        return self.json(f"tcgdex/sets/{self._safe(set_id)}.json",
                         f"{TCGDEX}/sets/{urllib.parse.quote(set_id, safe='')}", TTL_TCGDEX_SETS)

    def tcgdex_card(self, card_id, ttl):
        return self.json(f"tcgdex/cards/{self._safe(card_id)}.json",
                         f"{TCGDEX}/cards/{urllib.parse.quote(card_id, safe='')}", ttl)

    def tcgdex_card_age(self, card_id):
        f = self.cache / f"tcgdex/cards/{self._safe(card_id)}.json"
        return time.time() - f.stat().st_mtime if f.exists() else None


# ------------------------------------------------------------------------------------------------ names / numbers

def norm(s):
    s = (s or "").lower().replace("é", "e").replace("’", "'")
    s = re.sub(r"\bmega\s+", "m ", s)
    s = re.sub(r"\(.*?\)", "", s)
    return re.sub(r"[^a-z0-9]", "", s)


def clean_name(name):
    """'Iono SIR' -> 'Iono'; 'Tsareena Radiant' -> 'Radiant Tsareena'."""
    n = re.sub(rf"\s+\b{SUFFIXES}\b\s*$", "", name.strip(), flags=re.I)
    n = re.sub(rf"\s+\b{SUFFIXES}\b\s*$", "", n, flags=re.I)
    m = re.match(r"^(.*)\s+Radiant$", n)
    if m:
        n = "Radiant " + m.group(1)
    return n.strip()


def num_key(token):
    """'TG05/TG30' -> 'TG5'; '025' -> '25'; 'H32' -> 'H32'; 'ONE' -> 'ONE'; 'Promo UPC' -> None."""
    if not token:
        return None
    t = str(token).split("/")[0].strip().upper()
    m = re.match(r"^([A-Z]*)0*(\d+)([A-Z]?)$", t)
    if m:
        return m.group(1) + m.group(2) + m.group(3)
    return t if re.fullmatch(r"[A-Z!?]{1,5}", t) else None


def sanitize_leaf(local_id):
    return re.sub(r"[^a-z0-9_]", "", str(local_id).lower())


def name_ok(ours, theirs):
    a, b = norm(clean_name(PROMO_RE.sub("", ours or ""))), norm(theirs)
    if not a or not b:
        return False
    return a.startswith(b) or b.startswith(a) or a in b or b in a or a.startswith(b[:max(4, len(b) - 2)])


def row_value(row):
    v = row.get("marketPrice") or row.get("lowPrice")
    return v if isinstance(v, (int, float)) and v > 0 else None


def pick(rows_by_sub, groups):
    """rows_by_sub: subTypeName -> value. First subtype group with a value wins (max within the group)."""
    for g in groups:
        vals = [rows_by_sub[s] for s in g if rows_by_sub.get(s)]
        if vals:
            return max(vals)
    return None


# ------------------------------------------------------------------------------------------------ catalog

def load_catalog(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))["sets"]


def load_cards(catalog, lang):
    """Every catalog card: id, set, leaf, number, display name, promo flag, pocket flag."""
    out = []
    for set_id, s in catalog.items():
        for leaf, c in s["cards"].items():
            disp = lang.get(f"item.masterball.{set_id}.cards.{leaf}", c.get("n") or leaf)
            name = re.sub(r"\s*\([^()]*\)$", "", disp).strip()  # strips the trailing " (BS 4)"
            no = str(c.get("no") or "")
            d = re.search(r"\d+", no)
            out.append({"id": f"masterball:{set_id}/cards/{leaf}", "set": set_id, "leaf": leaf, "code": s.get("code", ""),
                        "no": no, "num": int(d.group()) if d else 0, "name": name, "t": c.get("t"),
                        "pocket": bool(s.get("pocket")),
                        "promo": bool(PROMO_RE.search(name)) or bool(re.search(r"\b(ETB|UPC|DCK|Promo)\b", no))})
    return out


def load_rarities(path, cards):
    """card id -> rarity key (rarity/cards.json "r", fallback the catalog "t")."""
    rar = {}
    if Path(path).exists():
        for k, v in json.loads(Path(path).read_text(encoding="utf-8"))["cards"].items():
            s, leaf = k.split("/", 1)
            rar[f"masterball:{s}/cards/{leaf}"] = v.get("r")
    return {c["id"]: rar.get(c["id"]) or c["t"] or "unknown" for c in cards}


def tcgdex_sets_for(catalog, tcgdex_sets):
    """catalog set id -> [TCGdex set ids] (main first). Catalog v2 has "tcgdex"; v1 goes by LEGACY_TCGDEX / name."""
    def nn(s):
        return re.sub(r"[^a-z0-9]", "", (s or "").lower().replace("&", "and"))
    known = {t["id"] for t in tcgdex_sets}
    by_name = {nn(t["name"]): t["id"] for t in tcgdex_sets}
    claimed = {s.get("tcgdex") for s in catalog.values() if s.get("tcgdex")}
    out = {}
    for set_id, s in catalog.items():
        if s.get("pocket"):
            continue
        main = s.get("tcgdex")
        legacy = list(LEGACY_TCGDEX.get(set_id) or [])
        ids = [main] + [t for t in legacy if t != main and t not in claimed] if main else legacy
        if not ids and by_name.get(nn(s.get("name"))):
            ids = [by_name[nn(s["name"])]]
        if not ids:
            continue
        # legacy sets fold their subsets (Trainer Gallery TG01, Shiny Vault SV1...) into the main set; a subset that
        # has its own catalog set (catalog v2 new sets) is left to that set
        for t in sorted(known):
            if t not in ids and t not in claimed and any(t == ids[0] + suf for suf in SUBSET_SUFFIXES):
                ids.append(t)
        out[set_id] = [i for i in ids if i in known]
    return out


# ------------------------------------------------------------------------------------------------ TCGdex join

def variant_kind(v):
    """Print-variant key of a TCGdex variants_detailed entry ('base', 'reverse_holo', 'first_edition',
    'poke_ball', 'shadowless'...) or None for variants we don't model (jumbo, stamped promos, cosmos foil...)."""
    if (v.get("size") or "standard") != "standard":
        return None
    stamps = v.get("stamp") or []
    if isinstance(stamps, str):
        stamps = [stamps]
    foil, typ, sub = v.get("foil"), v.get("type"), v.get("subtype")
    if "1st-edition" in stamps:
        return "first_edition"
    if foil:
        return FOIL_KIND.get(str(foil).replace("-", "").replace("_", "").lower())
    if sub == "shadowless":
        return "shadowless"
    if sub not in (None, "unlimited"):  # red-cheek Pikachu, 1999-2000 copyright...: rare misprints, not modelled
        return None
    if typ == "reverse":
        return "reverse_holo"
    if typ in ("normal", "holo"):
        # stamped prints (set logo, prerelease...) only count as the standard print when the card has nothing else
        # (e.g. every 30th Celebration card carries the anniversary stamp), see join_card
        return "stamped" if stamps else "base"
    return None


def join_card(detail, prices_by_pid):
    """-> (base_usd, source, variants {kind: usd}, cardmarket_eur, pids)"""
    variants, pids = {}, set()
    by_kind = collections.defaultdict(list)
    for v in detail.get("variants_detailed") or []:
        k = variant_kind(v)
        if not k:
            continue
        by_kind[k].append(v)
        pid = (v.get("thirdParty") or {}).get("tcgplayer")
        if pid:
            pids.add(int(pid))
    if "base" not in by_kind and "stamped" in by_kind:  # only stamped prints: the stamped one is the standard
        by_kind["base"] = by_kind.pop("stamped")
    # Older sets (DP, XY, SM, SWSH1, SV1...) have no thirdParty on the variants, only one productId in the card's
    # pricing.tcgplayer: use it for the standard and reverse prints that lack their own.
    top = {row.get("productId") for row in ((detail.get("pricing") or {}).get("tcgplayer") or {}).values()
           if isinstance(row, dict) and row.get("productId")}
    card_pid = int(next(iter(top))) if len(top) == 1 else None
    if card_pid:
        pids.add(card_pid)

    def pid_of(v, kind):
        pid = (v.get("thirdParty") or {}).get("tcgplayer")
        return int(pid) if pid else (card_pid if kind in ("base", "reverse_holo") else None)

    def kind_price(kind, use_embedded):
        groups = KIND_SUBTYPES.get(kind, OTHER_KIND_SUBTYPES)
        for v in by_kind.get(kind, []):  # TCGdex lists the set's own print first: the first one with a price wins
            pid = pid_of(v, kind)
            subs = {}
            if use_embedded:
                tp = (v.get("pricing") or {}).get("tcgplayer") or {}
                if not tp and kind == "base":
                    tp = (detail.get("pricing") or {}).get("tcgplayer") or {}
                for key, row in tp.items():
                    if isinstance(row, dict) and key in TCGDEX_SUBTYPE and (not pid or row.get("productId") in (None, pid)):
                        val = row_value(row)
                        if val:
                            subs[TCGDEX_SUBTYPE[key]] = val
            elif pid:
                for row in prices_by_pid.get(int(pid), []):
                    val = row_value(row)
                    if val:
                        subs[row.get("subTypeName") or "Normal"] = val
            if kind == "base" and v.get("type") == "holo" and "Reverse Holofoil" in subs \
                    and not any(s in subs for s in ("Holofoil", "Unlimited Holofoil")):
                # a holo print whose product only sells Normal + Reverse Holofoil is the set's regular card: TCGdex
                # joined the wrong product (seen on Trainer Gallery cards); let the legacy match price it
                continue
            p = pick(subs, groups)
            if p:
                return p
        return None

    base, source = kind_price("base", False), "tcgplayer"
    if base is None:
        base, source = kind_price("base", True), "tcgdex_tcgplayer"
    for kind in by_kind:
        if kind in ("base", "stamped"):
            continue
        p = kind_price(kind, False) or kind_price(kind, True)
        if p:
            variants[kind] = round(p, 2)

    cm = None
    for v in by_kind.get("base", []):
        cm = cm or cardmarket_eur((v.get("pricing") or {}).get("cardmarket"))
    cm = cm or cardmarket_eur((detail.get("pricing") or {}).get("cardmarket"))
    return (round(base, 2) if base else None), (source if base else None), variants, cm, pids


def cardmarket_eur(cm):
    if not isinstance(cm, dict):
        return None
    for k in ("trend", "avg30", "trend-holo", "avg30-holo"):
        v = cm.get(k)
        if isinstance(v, (int, float)) and v >= 0.02:
            return float(v)
    return None


# ------------------------------------------------------------------------------------------------ legacy tcgcsv

def legacy_price(prices, pid):
    """Market price (real sales). No sales: the cheapest listing, never the average listing price."""
    best = {}
    for p in prices.get(pid, []):
        v = row_value(p)
        if v:
            best.setdefault(SUB_RANK.get(p.get("subTypeName"), 1), []).append(v)
    if not best:
        return None
    return max(best[min(best)])


def sealed_key(name, set_name=""):
    """1.7.0: catalog product key of a TCGplayer sealed product name, or None (skipped / untracked). The set name is
    stripped first ("Legendary Collection Booster Pack" is a pack, not a collection) unless nothing is left to match."""
    if SEALED_PRICE_SKIP.search(name):
        return None
    names = [name]
    if set_name:
        names.insert(0, re.sub(re.escape(set_name), "", name, flags=re.I).strip())
    for n in names:
        for rx, kind in PRODUCT_RULES:
            if rx.search(n):
                return kind if kind in SEALED_KEYS else None
    return None


def sealed_row_price(rows):
    """1.7.0: (usd, from_market) of one sealed product: marketPrice (real sales) of its cheapest subType, else
    lowPrice. The minimum across subTypes keeps unlimited prints over 1st edition ones."""
    market = [r["marketPrice"] for r in rows if isinstance(r.get("marketPrice"), (int, float)) and r["marketPrice"] > 0]
    if market:
        return min(market), True
    low = [r["lowPrice"] for r in rows if isinstance(r.get("lowPrice"), (int, float)) and r["lowPrice"] > 0]
    return (min(low), False) if low else (None, False)


def build_sealed(catalog, set_groups, products_of_group, prices_by_pid, old_sealed, report):
    """1.7.0: sealed_usd {set: {key: usd}} for every catalog product key the set really has (catalog "products").
    Median per (set, key) of its products' prices (market sales first; asking prices only when nothing sold).
    Legacy "pack" / "box" / "etb" keep their old value (the shop and BoosterBox already price from them); their catalog
    twins (booster_pack / booster_box / etb) reuse it, and a new number more than 3x away is only logged."""
    out = {}
    for set_id, s in sorted(catalog.items()):
        if s.get("pocket"):
            continue
        listed = [k for k in (s.get("products") or []) if k in SEALED_KEYS]
        found = collections.defaultdict(lambda: {"m": [], "l": []})  # key -> market / low-only prices
        for gid in set_groups.get(set_id) or []:
            for p in products_of_group(gid):
                if any(e.get("name") == "Number" for e in p.get("extendedData", [])):
                    continue  # a card
                key = sealed_key(p["name"], s.get("name") or "")
                if key is None:
                    continue
                usd, market = sealed_row_price(prices_by_pid.get(p["productId"], []))
                if usd is None:
                    continue
                if not market and usd > SEALED_LOW_ONLY_MAX:
                    report["skipped"].append(f"{set_id} {key}: '{p['name']}' asking {usd:.2f} (no sales)")
                    continue
                found[key]["m" if market else "l"].append((usd, p["name"]))
        new = {}
        for key, d in found.items():
            vals = d["m"] or d["l"]
            new[key] = (statistics.median(v for v, _ in vals), vals)
        old = dict(old_sealed.get(set_id) or {})
        got = {k: v for k, v in old.items() if k in SEALED_LEGACY}  # legacy keys: untouched
        pack = got.get("pack") or (new["booster_pack"][0] if "booster_pack" in new else None)
        for legacy, key in SEALED_LEGACY.items():
            if legacy in got and key in new:
                a, b = got[legacy], new[key][0]
                if a > 0 and (b / a > 3 or a / b > 3):
                    report["legacy_diff"].append(f"{set_id} {legacy}={a:.2f} kept, new {key} median {b:.2f}")
        for key in listed:
            if key in ("booster_pack", "booster_box", "etb"):
                legacy = {"booster_pack": "pack", "booster_box": "box", "etb": "etb"}[key]
                if legacy in got:
                    got[key] = got[legacy]
                    continue
            if key not in new:
                continue
            usd, vals = new[key]
            packs = SEALED_KEYS[key]
            if pack and packs:
                r = usd / (packs * pack)
                if r < SEALED_RATIO[0] or r > SEALED_RATIO[1]:
                    report["skipped"].append(f"{set_id} {key}: median {usd:.2f} = {r:.2f}x of {packs} packs at "
                                             f"{pack:.2f} ({', '.join(n for _, n in vals[:3])})")
                    continue
            got[key] = usd
        # missing legacy keys (new sets): fill from the real prices, box from 36 packs when no box sold (pre-1.7.0 rule)
        if "pack" not in got and "booster_pack" in got:
            got["pack"] = got["booster_pack"]
        if "box" not in got and ("booster_box" in got or "pack" in got):
            got["box"] = got.get("booster_box") or got["pack"] * 36
        extra = sorted(k for k in new if k not in listed)
        if extra:
            report["unlisted"].append(f"{set_id}: {', '.join(extra)}")
        if got:
            out[set_id] = {k: round(v, 2) for k, v in sorted(got.items())}
    return out


def sealed_coverage(catalog, sealed):
    """1.7.0: {key: (sets listing it, sets with a price)} over physical sets."""
    cov = {}
    for key in SEALED_KEYS:
        sets = [k for k, s in catalog.items() if not s.get("pocket") and key in (s.get("products") or [])]
        cov[key] = (len(sets), sum(1 for k in sets if key in (sealed.get(k) or {})))
    return cov


def log_sealed_report(catalog, sealed, report):
    for title, rows in (("Legacy pack/box/etb kept, new number >3x away", report["legacy_diff"]),
                        ("Sealed prices skipped (outliers)", report["skipped"]),
                        ("Priced but not in catalog products (not written)", report["unlisted"])):
        log(f"\n{title}: {len(rows)}")
        for r in rows:
            log("   " + r)
    log("\nSealed coverage (sets listing the key -> sets with a price):")
    for key, (n, priced) in sealed_coverage(catalog, sealed).items():
        log(f"   {key:<20} {priced:>4}/{n:<4}")


# ------------------------------------------------------------------------------------------------ Pocket

def pocket_table(http):
    data = http.json("pocket/rarities.json", POCKET_RARITIES_URL, TTL_POCKET) or {}
    points = dict(POCKET_POINTS_FALLBACK)
    for code, r in data.items():
        if isinstance(r, dict) and isinstance(r.get("points"), (int, float)) and r["points"] > 0:
            points[code] = r["points"]
    table = {}
    for code, key in POCKET_CODE_KEY.items():
        usd = round(POCKET_BASE_USD * (points[code] / 35.0) ** POCKET_EXP, 2)
        table[key] = max(table.get(key, 0), usd)
    return table


def stable_spread(card_id, width=0.5):
    """Stable per-card factor (~0.78x .. 1.28x) so synthetic prices are not all identical."""
    h = int(hashlib.sha1(card_id.encode("utf-8")).hexdigest()[:8], 16) / 0xFFFFFFFF
    return math.exp((h - 0.5) * width)


# ------------------------------------------------------------------------------------------------ main

def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("jar", nargs="?", help="(ignored, kept for old command lines)")
    ap.add_argument("--cache", default=str(DEFAULT_CACHE), help="download cache folder")
    ap.add_argument("--catalog", default=str(API_CATALOG))
    ap.add_argument("--lang", default=str(API_LANG))
    ap.add_argument("--rarity", default=str(API_RARITY))
    ap.add_argument("--out", default=str(OUT), help="output file (default: the bundled snapshot)")
    ap.add_argument("--compact", action="store_true", help="no indentation (release asset)")
    ap.add_argument("--offline", action="store_true", help="use the cache only")
    ap.add_argument("--no-tcgdex", action="store_true", help="skip the TCGdex join (legacy matching only)")
    ap.add_argument("--tcgdex-ttl-days", type=float, default=7,
                    help="re-download TCGdex card details older than this (productIds rarely change)")
    ap.add_argument("--fallback-ttl-days", type=float, default=1,
                    help="cards priced from TCGdex/Cardmarket data are refreshed this often")
    ap.add_argument("--workers", type=int, default=8)
    ap.add_argument("--sets", help="comma-separated catalog set ids (testing)")
    ap.add_argument("--write-variants", action="store_true",
                    help="also write print-variant prices (\"v\") into masterball-api rarity/cards.json")
    ap.add_argument("--sealed-only", action="store_true",
                    help="1.7.0: only recompute sealed_usd in the existing --out file (cards_usd untouched)")
    args = ap.parse_args()
    http = Http(args.cache, args.offline)

    catalog = load_catalog(args.catalog)
    if args.sets:
        keep = set(args.sets.split(","))
        catalog = {k: v for k, v in catalog.items() if k in keep}
    lang = json.loads(Path(args.lang).read_text(encoding="utf-8")) if Path(args.lang).exists() else {}
    cards = load_cards(catalog, lang)
    rarity_of = load_rarities(args.rarity, cards)
    v2 = any("tcgdex" in s for s in catalog.values())
    log(f"{len(cards)} cards in {len(catalog)} sets (catalog {'v2' if v2 else 'v1'})")

    # ---- tcgcsv: prices of every group (a TCGdex productId can live in any group), products of the needed ones
    groups = {g["groupId"]: g for g in http.tcgcsv("groups")}
    log(f"tcgcsv: {len(groups)} groups")
    prices_by_pid, group_of_pid = {}, {}
    for gid in sorted(groups):
        for pr in http.tcgcsv(f"{gid}/prices"):
            prices_by_pid.setdefault(pr["productId"], []).append(pr)
            group_of_pid[pr["productId"]] = gid

    # 1.7.0: previous output (legacy sealed keys are kept from it)
    prev = json.loads(Path(args.out).read_text(encoding="utf-8")) if Path(args.out).exists() else {}
    sealed_report = {"legacy_diff": [], "skipped": [], "unlisted": []}
    if args.sealed_only:
        if not prev:
            sys.exit(f"--sealed-only needs an existing {args.out}")
        set_groups = {k: list(s.get("tcg_groups") or []) for k, s in catalog.items()}
        sealed = build_sealed(catalog, set_groups, lambda g: http.tcgcsv(f"{g}/products"), prices_by_pid,
                              prev.get("sealed_usd") or {}, sealed_report)
        if args.sets:  # partial run: keep the other sets
            sealed = {**(prev.get("sealed_usd") or {}), **sealed}
        prev["sealed_usd"] = dict(sorted(sealed.items()))
        text = json.dumps(prev, ensure_ascii=False, separators=(",", ":")) if args.compact else \
            json.dumps(prev, indent=1, ensure_ascii=False)
        tmp = Path(str(args.out) + ".tmp")
        tmp.write_text(text, encoding="utf-8")
        os.replace(tmp, args.out)
        log_sealed_report(catalog, sealed, sealed_report)
        log(f"Sealed: {len(sealed)} sets   HTTP requests: {http.requests}   -> {args.out}")
        return

    # ---- TCGdex join
    result, source_of, variants_of, cm_of = {}, {}, {}, {}
    stats = collections.Counter()
    joined_pids = collections.defaultdict(collections.Counter)  # set -> group counter (sealed group inference)
    if not args.no_tcgdex:
        tsets = http.tcgdex_sets()
        set_map = tcgdex_sets_for(catalog, tsets)
        unmapped = sorted(k for k, s in catalog.items() if not s.get("pocket") and not set_map.get(k))
        if unmapped:
            log("No TCGdex set for:", ", ".join(unmapped))
        want = {}  # catalog card id -> TCGdex card id
        for set_id, tids in set_map.items():
            briefs = []
            for t in tids:
                d = http.tcgdex_set(t) or {}
                briefs += d.get("cards") or []
            by_num, by_leaf = collections.defaultdict(list), {}
            for b in briefs:
                k = num_key(b.get("localId"))
                if k:
                    by_num[k].append(b)
                by_leaf.setdefault(sanitize_leaf(b.get("localId", "")), b)
            for c in (c for c in cards if c["set"] == set_id):
                if c["promo"]:
                    continue
                cand = by_num.get(num_key(c["no"]) or "", [])
                hit = next((b for b in cand if name_ok(c["name"], b.get("name"))), None)
                if hit is None and catalog[set_id].get("tcgdex"):  # v2: leaf = sanitized localId
                    b = by_leaf.get(c["leaf"])
                    if b is not None and name_ok(c["name"], b.get("name")):
                        hit = b
                if hit is None:
                    stats["tcgdex_no_match" if not cand else "tcgdex_name_mismatch"] += 1
                    continue
                want[c["id"]] = hit["id"]
        log(f"TCGdex: {len(want)} cards joined by number + name, fetching details...")

        tcg_ttl = args.tcgdex_ttl_days * DAY
        fb_ttl = args.fallback_ttl_days * DAY

        def fetch(item):
            cid, tid = item
            d = http.tcgdex_card(tid, tcg_ttl)
            if d is not None:
                b, src, _v, _cm, _p = join_card(d, prices_by_pid)
                age = http.tcgdex_card_age(tid)
                if (b is None or src != "tcgplayer") and age is not None and age > fb_ttl and not args.offline:
                    d = http.tcgdex_card(tid, 0) or d  # its price comes from TCGdex itself: keep it fresh
            return cid, d

        done = 0
        with concurrent.futures.ThreadPoolExecutor(max(1, args.workers)) as ex:
            for cid, d in ex.map(fetch, sorted(want.items())):
                done += 1
                if done % 1000 == 0:
                    log(f"  {done}/{len(want)}")
                if not d:
                    stats["tcgdex_detail_missing"] += 1
                    continue
                base, src, var, cm, pids = join_card(d, prices_by_pid)
                if var:
                    variants_of[cid] = var
                if cm:
                    cm_of[cid] = cm
                for p in pids:
                    if p in group_of_pid:
                        joined_pids[cid.split(":")[1].split("/")[0]][group_of_pid[p]] += 1
                if base:
                    result[cid], source_of[cid] = base, src

    # ---- legacy tcgcsv matching (sets with TCGplayer groups) for what the join didn't price
    by_set = collections.defaultdict(list)
    for c in cards:
        by_set[c["set"]].append(c)

    promo_index, promo_prices = collections.defaultdict(list), {}
    for g in groups.values():
        if PROMO_GROUP_NAME.search(g["name"]) and g.get("publishedOn", "") >= "2019":
            for p in http.tcgcsv(f"{g['groupId']}/products"):
                promo_index[norm(p["name"])].append(p["productId"])
            for pid in (p for p in prices_by_pid if group_of_pid.get(p) == g["groupId"]):
                promo_prices[pid] = prices_by_pid[pid]

    set_groups = {}
    for set_id, s in sorted(catalog.items()):
        if s.get("pocket"):
            continue
        gids = list(s.get("tcg_groups") or [])
        if not gids and joined_pids.get(set_id):  # v2 sets without tcg_groups: the groups their cards live in
            gids = [g for g, n in joined_pids[set_id].most_common(2) if n >= 5]
        set_groups[set_id] = gids
        prods = []
        for gid in gids:
            prods += http.tcgcsv(f"{gid}/products")
        by_num, by_name = collections.defaultdict(list), collections.defaultdict(list)
        for p in prods:  # 1.7.0: sealed products are priced by build_sealed() below
            ed = {e["name"]: e["value"] for e in p.get("extendedData", [])}
            num = ed.get("Number")
            if num:
                d = re.match(r"^[A-Z]*0*(\d+)", num)
                if d:
                    by_num[int(d.group(1))].append(p)
                by_name[norm(p["name"])].append(p)
        for c in by_set.get(set_id, []):
            if c["id"] in result:
                continue
            base = norm(clean_name(PROMO_RE.sub("", c["name"])))
            price = None
            if not c["promo"]:
                for p in by_num.get(c["num"], []):
                    pn = norm(p["name"])
                    if pn.startswith(base) or base.startswith(pn[:max(4, len(pn) - 2)]) or base in pn:
                        price = legacy_price(prices_by_pid, p["productId"])
                        if price:
                            break
                if price is None:
                    same = [p for k, ps in by_name.items() if k.startswith(base) for p in ps]
                    if len(same) == 1:
                        price = legacy_price(prices_by_pid, same[0]["productId"])
            else:
                vals = [legacy_price(promo_prices, pid) for k, pids in promo_index.items() if k.startswith(base)
                        for pid in pids]
                vals = [v for v in vals if v]
                price = min(vals) if vals else None
            if price:
                result[c["id"]], source_of[c["id"]] = round(price, 2), "tcgcsv_legacy"
    sealed = build_sealed(catalog, set_groups, lambda g: http.tcgcsv(f"{g}/products"), prices_by_pid,
                          prev.get("sealed_usd") or {}, sealed_report)

    # ---- Cardmarket fallback
    for c in cards:
        if c["id"] not in result and c["id"] in cm_of:
            result[c["id"]], source_of[c["id"]] = round(cm_of[c["id"]] * EUR_USD, 2), "cardmarket"

    # ---- medians (real prices only, physical sets)
    buckets, global_buckets = collections.defaultdict(list), collections.defaultdict(list)
    for cid, usd in result.items():
        r = rarity_of.get(cid, "unknown")
        buckets[(cid.split(":")[1].split("/")[0], r)].append(usd)
        global_buckets[r].append(usd)
    estimates = collections.defaultdict(dict)
    for (set_id, r), vals in buckets.items():
        if len(vals) >= 3:
            estimates[set_id][r] = round(statistics.median(vals), 2)
    estimates["*"] = {r: round(statistics.median(v), 2) for r, v in global_buckets.items()}

    # ---- Pocket: synthetic by rarity
    pocket_sets = [k for k, s in catalog.items() if s.get("pocket")]
    if pocket_sets:
        table = pocket_table(http)
        estimates["*"].update(table)
        for c in cards:
            if not c["pocket"]:
                continue
            usd = table.get(rarity_of.get(c["id"]))
            if usd:
                result[c["id"]], source_of[c["id"]] = round(usd * stable_spread(c["id"]), 2), "pocket_synthetic"
            else:
                stats["pocket_unknown_rarity"] += 1

    # ---- output
    src_count = collections.Counter(source_of.values())
    physical = [c for c in cards if not c["pocket"]]
    priced_physical = sum(1 for c in physical if c["id"] in result)
    out = {
        "source": "TCGplayer market price via tcgcsv.com, joined through TCGdex; Cardmarket fallback (EUR x %.2f); "
                  "Pocket synthetic by rarity" % EUR_USD,
        "generated": datetime.date.today().isoformat(),
        "cards_usd": dict(sorted(result.items())),
        "sealed_usd": dict(sorted(sealed.items())),
        "rarity_median_usd": dict(sorted(estimates.items())),
        "stats": {"catalog_cards": len(cards), "physical_cards": len(physical), "physical_priced": priced_physical,
                  "pocket_sets": len(pocket_sets), "sources": dict(sorted(src_count.items())), **dict(stats)},
    }
    Path(args.out).parent.mkdir(parents=True, exist_ok=True)
    text = json.dumps(out, ensure_ascii=False, separators=(",", ":")) if args.compact else \
        json.dumps(out, indent=1, ensure_ascii=False)
    tmp = Path(str(args.out) + ".tmp")
    tmp.write_text(text, encoding="utf-8")
    os.replace(tmp, args.out)

    if args.write_variants:
        rp = Path(args.rarity)
        data = json.loads(rp.read_text(encoding="utf-8"))
        n = 0
        for cid, var in variants_of.items():
            key = cid.split(":", 1)[1].replace("/cards/", "/")
            e = data["cards"].get(key)
            if e is not None:
                e["v"] = dict(sorted(var.items()))
                n += 1
        rp.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        log(f"Variant prices written for {n} cards -> {rp}")

    log(f"\nPriced physical: {priced_physical}/{len(physical)} ({100 * priced_physical / max(1, len(physical)):.1f}%)"
        f"  sources: {dict(src_count)}")
    log_sealed_report(catalog, sealed, sealed_report)
    log(f"Sealed: {len(sealed)} sets   HTTP requests: {http.requests}   -> {args.out}")
    if stats:
        log("Join stats:", dict(stats))
    misses = [c for c in physical if c["id"] not in result]
    if misses:
        log(f"No price ({len(misses)}, the mod uses the set/rarity median):")
        for c in misses[:30]:
            log(f"   {c['set']} {c['no']} {c['name']}")


if __name__ == "__main__":
    main()
