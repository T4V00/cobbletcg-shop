#!/usr/bin/env python3
"""1.3.5 texts, F5: the Pokemon Repeller (50,000,000 at the Furniture Seller / phone Furniture app). Keeps wild Cobblemon
Pokemon out of its shop and a margin around it (shoos them away, despawns stuck ones, removes new spawns).
Code: shop/PokemonRepeller.java, shop/PokemonRepellerBlock.java, compat/CobblemonWild.java; art: tools/gen_repeller_assets.py.

Usage: python tools/gen_lang_14_repeller.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    "block.tcgshop.pokemon_repeller": ("Repelente de Pokémon", "Pokémon Repeller"),
    # no number: the margin is the server's config (the client's own config may differ)
    "block.tcgshop.pokemon_repeller.tip": ("Mantiene a los Pokémon salvajes fuera de tu tienda y sus alrededores: los aleja "
                                           "y evita que aparezcan nuevos.",
                                           "Keeps wild Pokémon out of your shop and its surroundings: it sends them away "
                                           "and stops new ones from spawning."),
    "block.tcgshop.pokemon_repeller.tip2": ("Colócalo dentro de una tienda tuya (o de la que eres socio). Uno por tienda. "
                                            "Nunca toca Pokémon con dueño, en combate ni con nombre. Requiere Cobblemon.",
                                            "Place it inside a shop you own (or are a partner of). One per shop. "
                                            "Never touches owned, battling or named Pokémon. Needs Cobblemon."),
    # placing; placed: %s = margin in blocks
    "tcgshop.repeller.need_shop": ("El repelente de Pokémon solo funciona dentro de una tienda.",
                                   "The Pokémon repeller only works inside a shop."),
    "tcgshop.repeller.not_yours": ("Solo puedes colocarlo en una tienda tuya o de la que eres socio.",
                                   "You can only place it in a shop you own or are a partner of."),
    "tcgshop.repeller.one_per_shop": ("Esta tienda ya tiene un repelente de Pokémon.", "This shop already has a Pokémon repeller."),
    "tcgshop.repeller.placed": ("¡Repelente activado! Los Pokémon salvajes no entrarán en la tienda ni a %s bloques de ella.",
                                "Repeller on! Wild Pokémon will stay out of the shop and %s blocks around it."),
    "tcgshop.repeller.placed_idle": ("Repelente colocado, pero Cobblemon no está instalado: no hay Pokémon que alejar.",
                                     "Repeller placed, but Cobblemon is not installed: there are no Pokémon to keep away."),
    # status (click on it); %1$s = margin, %2$s = Pokémon sent away, %3$s = Pokémon removed; no_shop: %s = placer
    "tcgshop.repeller.status": ("Repelente activo: tienda + %s bloques protegidos (%s Pokémon alejados, %s retirados).",
                                "Repeller active: shop + %s blocks protected (%s Pokémon sent away, %s removed)."),
    "tcgshop.repeller.status_no_shop": ("Repelente en pausa: debe estar dentro de una tienda de %s (dueño o socio).",
                                        "Repeller idle: it must be inside a shop %s owns or is a partner of."),
    "tcgshop.repeller.status_spare": ("Repelente en pausa: otro repelente ya protege esta tienda.",
                                      "Repeller idle: another repeller already protects this shop."),
    "tcgshop.repeller.status_dormant": ("Repelente en pausa: la tienda no tiene núcleo.", "Repeller idle: the shop has no core."),
    "tcgshop.repeller.status_disabled": ("Repelente en pausa: el servidor lo tiene desactivado.",
                                         "Repeller idle: it is turned off on this server."),
    "tcgshop.repeller.status_no_cobblemon": ("Repelente sin nada que hacer: Cobblemon no está instalado.",
                                             "Repeller has nothing to do: Cobblemon is not installed."),
}


def load(path):
    raw = path.read_bytes()
    return json.loads(raw.decode("utf-8")), ("\r\n" if b"\r\n" in raw else "\n")


def main():
    pe, pn = LANG / "es_es.json", LANG / "en_us.json"
    es, eol_es = load(pe)
    en, eol_en = load(pn)
    for k, (a, b) in T.items():
        es[k], en[k] = a, b
    # keep each file's own line endings
    pe.write_text(json.dumps(es, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline=eol_es)
    pn.write_text(json.dumps(en, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline=eol_en)
    print(f"{len(T)} texts")


if __name__ == "__main__":
    main()
