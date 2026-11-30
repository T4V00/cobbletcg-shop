#!/usr/bin/env python3
"""1.2 texts, group C5 "statue overhaul": the bigger footprints (size tooltip, placement refusals), the pieces that
fill a statue's footprint (shown by block-info mods: same name as their statue) and the rebuild of pre-1.2 statues.
Code: luxury/StatueBlock.java, StatuePieceBlock.java, StatueItem.java, StatueTier.java; art: tools/gen_statue_assets.py.

Usage: python tools/gen_lang_13_statues.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

TIERS = ("bronze", "silver", "gold", "emerald", "diamond", "netherite", "masterball")

# key: (es_es, en_us)
T = {
    # tooltip (item and Furniture app): %1$s x %2$s = base width, %3$s = height
    "tcgshop.lux.tip_footprint": ("Base de %sx%s · %s bloques de alto", "%sx%s base · %s blocks tall"),
    # placement refused for lack of room (a block in the way or the build limit), same sizes
    "tcgshop.lux.no_room": ("No hay espacio: la estatua necesita un área libre de %sx%s y %s bloques de alto, "
                            "con el bloque que apuntas en el centro",
                            "Not enough room: the statue needs a free %sx%s area, %s blocks tall, centred on the block "
                            "you aim at"),
    # pre-1.2 statues: right-click to rebuild them at full size
    "tcgshop.lux.upgrade_no_room": ("Esta estatua es de una versión anterior. Para mostrarla en todo su tamaño necesita "
                                    "un área libre de %sx%s y %s bloques de alto a su alrededor",
                                    "This statue is from an older version. To show it at full size it needs a free %sx%s "
                                    "area, %s blocks tall, around it"),
    "tcgshop.lux.occupied": ("Hay alguien parado donde iría la estatua", "Someone is standing where the statue would go"),
    "tcgshop.lux.upgraded": ("¡%s ahora luce en todo su tamaño!", "%s now stands at its full size!"),
    # plain right-click on a pre-1.2 statue (empty hand): what it can become; %s = base width x2, height.
    # _owner: the player owns the place (shop zone or mansion) and can rebuild it there
    "tcgshop.lux.legacy_hint": ("Estatua de una versión anterior, todavía con su tamaño antiguo. Para verla en todo su "
                                "tamaño (base de %sx%s, %s bloques de alto), su dueño puede romperla y volver a colocarla",
                                "Statue from an older version, still at its old size. To see it at full size (%sx%s base, "
                                "%s blocks tall), its owner can break it and place it again"),
    "tcgshop.lux.legacy_hint_owner": ("Estatua de una versión anterior, todavía con su tamaño antiguo. Agáchate y haz clic "
                                      "derecho con la mano vacía para reconstruirla en todo su tamaño (base de %sx%s, %s "
                                      "bloques de alto)",
                                      "Statue from an older version, still at its old size. Sneak and right-click it with an "
                                      "empty hand to rebuild it at full size (%sx%s base, %s blocks tall)"),
    # sneak + right-click by someone who doesn't own the place
    "tcgshop.lux.upgrade_not_owner": ("Solo el dueño de esta tienda o mansión puede reconstruir esta estatua. Fuera de "
                                      "una tienda o mansión, rómpela y vuelve a colocarla",
                                      "Only the owner of this shop or mansion can rebuild this statue. Anywhere else, break "
                                      "it and place it again"),
}

# replaced by tip_footprint / no_room above (0.9 single-column statues); nothing reads them any more
DROP = ("tcgshop.lux.tip_size", "tcgshop.lux.no_space")


def load(path):
    raw = path.read_bytes()
    return json.loads(raw.decode("utf-8")), ("\r\n" if b"\r\n" in raw else "\n")


def main():
    pe, pn = LANG / "es_es.json", LANG / "en_us.json"
    es, eol_es = load(pe)
    en, eol_en = load(pn)
    for k, (a, b) in T.items():
        es[k], en[k] = a, b
    for k in DROP:
        es.pop(k, None)
        en.pop(k, None)
    # the footprint pieces carry their statue's name
    for t in TIERS:
        base = f"block.tcgshop.statue_{t}"
        es[base + "_piece"], en[base + "_piece"] = es[base], en[base]
    # keep each file's own line endings
    pe.write_text(json.dumps(es, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline=eol_es)
    pn.write_text(json.dumps(en, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline=eol_en)
    print(f"{len(T) + len(TIERS)} texts")


if __name__ == "__main__":
    main()
