#!/usr/bin/env python3
"""
2.3.0: how many shiny cards (cobblemon.ShinyCards.isShiny, ported below) are reachable through the species index
(data/tcgshop/tcgshop_species/cards.json -> MonTrades.cardsOf), i.e. mapped to a real Cobblemon species. Lists the
shiny cards that are still unmapped and why.

Usage: python tools/check_shiny_species.py [--before old_cards.json] [cobblemon.jar]
"""
import json
import sys
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import fetch_prices as fp  # noqa: E402
import gen_card_species as gen  # noqa: E402

# same set as ShinyCards.SHINY_RARITIES
SHINY_RARITIES = {"shiny_rare", "shiny_ultra_rare", "shiny_rare_gx", "shiny_rare_v", "shiny_rare_vmax", "pocket_shiny_1",
                  "pocket_shiny_2", "shining", "gold_star", "radiant_rare"}


def is_shiny(rarity, name, number):
    """Port of ShinyCards.isShiny(Rarity, String, String)."""
    if rarity in SHINY_RARITIES:
        return True
    if name is not None:
        n = name.strip()
        if n.startswith("Shining ") or n.startswith("Radiant ") or n.endswith(" Radiant"):
            return True
        if "\u2606" in n:
            return True
        if n.endswith(" Star") and not n.endswith(" Prism Star") and n != "Prism Star" and not n.endswith("Rising Star"):
            return True
    if number is not None:
        no = number.strip()
        if len(no) > 2 and (no.startswith("SH") or no.startswith("SL")) and no[2].isdigit():
            return True
    return False


def reachable(index, cards, species_norms):
    return [c for c in cards if c[0] in index and gen.norm(index[c[0]]) in species_norms]


def main():
    args = sys.argv[1:]
    before = None
    if "--before" in args:
        i = args.index("--before")
        before = json.loads(Path(args[i + 1]).read_text(encoding="utf-8"))
        del args[i:i + 2]
    species = gen.species_table(gen.find_jar(args[0] if args else None))
    names = sorted(species, key=len, reverse=True)
    species_norms = {gen.norm(v) for v in species.values()}

    catalog = fp.load_catalog(fp.API_CATALOG)
    lang = json.loads(fp.API_LANG.read_text(encoding="utf-8"))
    rar = json.loads(fp.API_RARITY.read_text(encoding="utf-8"))["cards"]
    shiny = []  # (id, catalog name, display name, rarity, set)
    for c in fp.load_cards(catalog, lang):
        raw = catalog[c["set"]]["cards"][c["leaf"]]
        r = (rar.get(f"{c['set']}/{c['leaf']}") or {}).get("r", "unknown")
        name = raw.get("n") or c["leaf"]
        if is_shiny(r, name, str(raw.get("no") or "")):
            shiny.append((c["id"], name, c["name"], r, c["set"]))

    index = json.loads(gen.OUT.read_text(encoding="utf-8"))
    if before is not None:
        print(f"before: {len(reachable(before, shiny, species_norms))}/{len(shiny)} shiny cards reachable")
    ok = reachable(index, shiny, species_norms)
    print(f"after:  {len(ok)}/{len(shiny)} shiny cards reachable "
          f"({len({gen.norm(index[c[0]]) for c in ok})} species have at least one)")
    ok_ids = {c[0] for c in ok}
    missing = [c for c in shiny if c[0] not in ok_ids]
    for cid, name, disp, r, _ in missing:
        if cid in index:
            why = f"mapped to '{index[cid]}', not a Cobblemon species"
        elif gen.NOT_POKEMON.search(disp):
            why = "Trainer / Tool card named after a Pokemon"
        elif gen.match(disp, species, names) is None:
            why = "no Cobblemon species in the display name"
        else:
            why = "matches now: re-run gen_card_species.py"
        print(f"  unmapped {cid}  n='{name}' shown='{disp}' rarity={r}: {why}")
    print("unmapped by set:", Counter(c[4] for c in missing).most_common())


if __name__ == "__main__":
    main()
