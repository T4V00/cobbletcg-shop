"""1.7.0 (Phase 3) texts of the sealed products (shop/sealed): kind names, item / block names, tooltips, opening
messages, cosmetic extras and the two vaults.

Usage: python tools/gen_lang_17_sealed.py  (updates/inserts the keys in es_es.json and en_us.json)
"""
import json
from pathlib import Path

LANG = Path(__file__).resolve().parent.parent / "common/src/main/resources/assets/tcgshop/lang"

KINDS = {
    "etb": ("Caja de Entrenador Élite", "Elite Trainer Box"),
    "pc_etb": ("Caja de Entrenador Élite (Centro Pokémon)", "Pokémon Center Elite Trainer Box"),
    "booster_bundle": ("Lote de sobres", "Booster Bundle"),
    "half_box": ("Media caja de sobres", "Half Booster Box"),
    "tin": ("Lata", "Tin"),
    "mini_tin": ("Minilata", "Mini Tin"),
    "blister_1": ("Blíster de 1 sobre", "1-Pack Blister"),
    "blister_3": ("Blíster de 3 sobres", "3-Pack Blister"),
    "checklane": ("Blíster de caja", "Checklane Blister"),
    "sleeved_pack": ("Sobre enfundado", "Sleeved Booster"),
    "collection": ("Colección", "Collection Box"),
    "premium_collection": ("Colección prémium", "Premium Collection"),
    "spc": ("Colección Super Prémium", "Super-Premium Collection"),
    "upc": ("Colección Ultra Prémium", "Ultra-Premium Collection"),
    "build_battle": ("Caja Arma tu Mazo", "Build & Battle Box"),
    "deck": ("Mazo temático", "Theme Deck"),
}

FAMILIES = {
    "etb": ("Caja de Entrenador Élite", "Elite Trainer Box"),
    "bundle": ("Lote de sobres", "Booster Bundle"),
    "tin": ("Lata", "Tin"),
    "mini_tin": ("Minilata", "Mini Tin"),
    "blister": ("Blíster", "Blister"),
    "collection": ("Colección", "Collection Box"),
    "upc": ("Colección Ultra Prémium", "Ultra-Premium Collection"),
    "deck_box": ("Caja de mazo", "Deck Box"),
}

T = {
    "item.tcgshop.sealed_product": ("Producto sellado", "Sealed Product"),
    "item.tcgshop.sealed_product.named": ("%1$s: %2$s", "%1$s: %2$s"),
    "tcgshop.sealed.tip.packs": ("Contiene %s sobres sellados", "Holds %s sealed booster packs"),
    "tcgshop.sealed.tip.promo": ("+ una carta promocional", "+ a promo card"),
    "tcgshop.sealed.tip.deck": ("Contiene %s cartas del set", "Holds %s cards of the set"),
    "tcgshop.sealed.tip.open": ("Clic derecho al aire: abrir · sobre un bloque: colocar",
                                "Right-click in the air: open · on a block: place"),
    "tcgshop.sealed.opened": ("Abierto: %1$s (%2$s), %3$s sobres", "Opened: %1$s (%2$s), %3$s packs"),
    "tcgshop.sealed.promo": ("Carta promocional: %s", "Promo card: %s"),
    "tcgshop.sealed.cannot_open": ("Este producto no se puede abrir.", "This product can't be opened."),
    "tcgshop.sealed.extra.etb": ("También traía fundas, dados, contadores de daño y una guía del jugador.",
                                 "It also held sleeves, dice, damage counters and a player's guide."),
    "tcgshop.sealed.extra.upc": ("También traía una carta de metal, un tapete y fundas de lujo.",
                                 "It also held a metal card, a playmat and deluxe sleeves."),
    "tcgshop.sealed.extra.collection": ("También traía una carta gigante.", "It also held an oversized card."),
    "tcgshop.sealed.extra.build_battle": ("También traía un pack de evolución de 23 cartas.", "It also held a 23-card evolution pack."),
    "tcgshop.sealed.extra.deck": ("Un mazo listo para jugar (lista completa: próximamente).", "A ready-to-play deck (full list: coming soon)."),
    "tcgshop.sealed.extra.mini_tin": ("También traía una carta de arte y una moneda.", "It also held an art card and a coin."),
    "item.tcgshop.collectors_vault": ("Bóveda del Coleccionista", "Collector's Vault"),
    "item.tcgshop.pack_vault": ("Bóveda de Sobres", "Pack Vault"),
    "tcgshop.vault.collectors.tip": ("Una caja de sobres de cada set (o su mejor producto real)",
                                     "A booster box of every set (or its best real product)"),
    "tcgshop.vault.pack.tip": ("Un sobre sellado de cada set, Pocket incluido", "One sealed pack of every set, Pocket included"),
    "tcgshop.vault.tip.open": ("Clic derecho: abrir (lo que no quepa cae al suelo)", "Right-click: open (what doesn't fit drops)"),
    "tcgshop.vault.collectors.opened": ("¡Abriste la Bóveda del Coleccionista: %s productos!", "You opened the Collector's Vault: %s products!"),
    "tcgshop.vault.pack.opened": ("¡Abriste la Bóveda de Sobres: %s sobres!", "You opened the Pack Vault: %s packs!"),
}
for k, v in KINDS.items():
    T["tcgshop.sealed.kind." + k] = v
for k, v in FAMILIES.items():
    T["block.tcgshop.sealed_" + k] = v


def main():
    for f, i in (("es_es.json", 0), ("en_us.json", 1)):
        p = LANG / f
        d = json.loads(p.read_text(encoding="utf-8"))
        for k, v in T.items():
            d[k] = v[i]
        p.write_text(json.dumps(d, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(len(T), "texts")


if __name__ == "__main__":
    main()
