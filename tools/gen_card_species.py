#!/usr/bin/env python3
"""
Links each MasterBall Traders card to its Pokémon (per-species titles and achievements, MonTrades.cardsOf, catch cards).

Reads the Cobblemon species names (data/cobblemon/species/**.json) and each card's name from the masterball-api
catalog + lang ("Iono", "Mew ex", "Erika's Oddish", "Mega Rayquaza EX", "Shining Charizard", "Rayquaza ☆").
Looks for the longest species name contained in the card name (Trainer / Energy cards have no species).

2.3.0: the file had gone stale (68 of the catalog's sets: no Shining Fates, TCG Pocket, Neo / EX / DP / Call of Legends
shiny cards...), so most shiny catch cards (cobblemon.ShinyCards) were unreachable through MonTrades.cardsOf. Changes:
 - load_cards() now takes the catalog + lang (fetch_prices signature); every catalog set is scanned;
 - shiny / variant prefixes and suffixes are stripped first ("Shining ", "Radiant ", "Dark ", "Light ", regional forms,
   " ☆", " Star", " δ", ex/EX/GX/V/VMAX/VSTAR/BREAK/LV.X/Prime...). Only the lang (display) name is read: the catalog "n"
   of some sets is misaligned (Perfect Order por089-por123 list other cards' Pokémon: "Energy Recycler" n = "Aromatisse");
 - a species only matches on whole words ("Aaron's Collection" is not Aron, "Natural Cure" is not Natu), so names that
   span words still work ("Mr. Mime", "Farfetch'd", "Nidoran ♀", "Tapu Koko");
 - MERGE by default: every mapping already in the file is kept as it is (other systems count on them; FIXES aside);
   only cards without one are added. --fresh rebuilds from scratch.

Writes common/src/main/resources/data/tcgshop/tcgshop_species/cards.json  ->  {"masterball:...": "pikachu", ...}
(value = Cobblemon species "name" lowercased, spaces -> "_": "mr._mime", "ho-oh"; MonProgress.norm reads it as "mrmime").
Usage: python tools/gen_card_species.py [cobblemon.jar] [--fresh]
       (jar default: the instance's mods/Cobblemon-*.jar; cards: catalog from ../masterball-api)
"""
import json
import re
import sys
import zipfile
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = HERE.parent / "common/src/main/resources/data/tcgshop/tcgshop_species/cards.json"

# 2.3.0: words dropped before matching (they never name the Pokémon)
PREFIXES = ("Mega ", "M ", "Radiant ", "Shining ", "Dark ", "Light ", "Alolan ", "Galarian ", "Hisuian ", "Paldean ",
            "Primal ", "Shadow ", "Origin Forme ", "Black ", "White ")
SUFFIX_RE = re.compile(r"(\s|-)+(ex|EX|GX|V|VMAX|VSTAR|V-UNION|BREAK|LV\.?\s?X|Prime|Legend|LEGEND|Star|☆|δ|Radiant|"
                       r"G|GL|FB|C|4|E4|Prism Star|◇|TAG TEAM)\s*$")


# 2.3.0: Trainer / Tool cards named after a Pokémon (they are not that Pokémon's card)
NOT_POKEMON = re.compile(r"( Spirit Link$|^Rotom (Dex|Phone|Bike)\b|^Eevee Bag$)")
# 2.3.0: the only kept mapping that was plainly wrong (old plain substring match: "Dark Raichu" -> Darkrai)
FIXES = {"masterball:trocket/cards/tr083": "raichu"}


def norm(s):
    return re.sub(r"[^a-z0-9]", "", s.lower().replace("é", "e").replace("♀", "f").replace("♂", "m"))


# 2.3.0: catalog names sometimes glue the mechanic to the Pokémon ("Wailordex", "VenomothGX", "MegaRayquaza EX",
# "CharizardTag Team GX"): those words are split there too (extra word boundaries only ever add matches)
GLUED_END = re.compile(r"^(.{3,}?)(ex|gx|vmax|vstar|v|break|lvx|tag)$")
GLUED_START = re.compile(r"^(mega)(.{3,})$")


def words(s):
    """2.3.0: lowercase alphanumeric words of a card name (♀/♂ -> f/m, so "Nidoran ♀" -> nidoran f)."""
    s = s.lower().replace("é", "e").replace("♀", " f").replace("♂", " m")
    out = []
    for w in re.findall(r"[a-z0-9]+", s):
        m = GLUED_START.match(w)
        if m:
            out.append(m.group(1))
            w = m.group(2)
        m = GLUED_END.match(w)
        out.extend([m.group(1), m.group(2)] if m else [w])
    return out


def clean(name):
    """2.3.0: the card name without shiny / variant / mechanic words around the Pokémon."""
    n = name.strip()
    changed = True
    while changed:
        changed = False
        for p in PREFIXES:
            if n.startswith(p) and len(n) > len(p):
                n, changed = n[len(p):].strip(), True
        m = SUFFIX_RE.search(n)
        if m and m.start() > 0:
            n, changed = n[:m.start()].strip(), True
    return n


def species_table(jar):
    cob = zipfile.ZipFile(jar)
    species = {}  # normalized name -> value written to the file
    for n in cob.namelist():
        if re.match(r"^data/cobblemon/species/[^/]+/[^/]+\.json$", n):
            try:
                d = json.loads(cob.read(n))
            except Exception:
                continue
            name = d.get("name")
            if name:
                species[norm(name)] = name.lower().replace(" ", "_")
    return species


def match(name, species, names):
    """Longest species that covers whole words of the name (None when there is none)."""
    if NOT_POKEMON.search(name):
        return None
    w = words(clean(name))
    if not w:
        return None
    text = "".join(w)
    starts, ends, pos = set(), set(), 0
    for x in w:
        starts.add(pos)
        pos += len(x)
        ends.add(pos)
    for s in names:
        if len(s) < 3:
            continue
        i = text.find(s)
        while i >= 0:
            if i in starts and i + len(s) in ends:
                return species[s]
            i = text.find(s, i + 1)
    return None


def find_jar(arg):
    if arg:
        return arg
    mods = HERE.parent.parent.parent / "mods"
    jars = sorted(mods.glob("Cobblemon-*.jar"))
    if not jars:
        sys.exit("cobblemon jar not found: pass its path")
    return str(jars[-1])


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    fresh = "--fresh" in sys.argv
    species = species_table(find_jar(args[0] if args else None))
    names = sorted(species, key=len, reverse=True)

    sys.path.insert(0, str(HERE))
    import fetch_prices as fp  # MasterBall Traders API catalog
    catalog = fp.load_catalog(fp.API_CATALOG)
    lang = json.loads(fp.API_LANG.read_text(encoding="utf-8")) if fp.API_LANG.exists() else {}
    prev = {} if fresh or not OUT.exists() else json.loads(OUT.read_text(encoding="utf-8"))

    out = dict(prev)
    added = differ = 0
    for c in fp.load_cards(catalog, lang):
        sp = match(c["name"], species, names)
        if sp is None:
            continue
        if c["id"] in prev:
            if prev[c["id"]] != sp:
                differ += 1  # kept as it was
            continue
        out[c["id"]] = sp
        added += 1
    for k, v in FIXES.items():
        if k in out:
            out[k] = v
    OUT.parent.mkdir(parents=True, exist_ok=True)
    text = json.dumps(dict(sorted(out.items())), indent=0).replace("\n", "\r\n")
    OUT.write_bytes(text.encode("utf-8"))
    cnt = Counter(out.values())
    print(f"{len(out)} cards with a species ({len(prev)} kept, {added} added, {differ} kept although the match differs), "
          f"{len(cnt)} species. Top: {cnt.most_common(8)}")


if __name__ == "__main__":
    main()
