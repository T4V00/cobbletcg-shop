#!/usr/bin/env python3
"""1.2 texts, group C "blocks": the storefront shutter now works like an iron door (redstone only, NPCs can't open it)
and the 20 elegant black "Noir" shelves (names, one-line descriptions, tooltip lines).
Code: shop/WideDoorBlock.java, shop/BlackShelves.java, shop/DisplayKind.java (NOIR_*); art: tools/gen_black_shelves.py.

Usage: python tools/gen_lang_13_blocks.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    # ------------------------------------------------------------------ storefront shutter (iron-door rules)
    "block.tcgshop.wide_door.tip": ("Cortina de 3 bloques de ancho y 2 de alto. Como una puerta de hierro: solo se abre con redstone "
                                    "(palanca, botón, placa) y los NPC no pueden abrirla.",
                                    "A shutter 3 blocks wide and 2 high. Like an iron door: only redstone opens it (lever, button, "
                                    "pressure plate) and NPCs can't open it."),
    "block.tcgshop.wide_door.tip2": ("Se coloca desde el centro: necesita 3x2 espacios libres y 3 bloques sólidos de piso. Si está cerrada, "
                                     "los clientes entran por otra puerta.",
                                     "Placed from the center: needs 3x2 free spaces and 3 solid floor blocks. While it's closed, "
                                     "customers come in through another door."),
    # ------------------------------------------------------------------ Noir shelves: tooltips
    "tcgshop.noir.tip.collection": ("Colección Noir · laca negra, latón y vidrio", "Noir collection · black lacquer, brass and glass"),
    "tcgshop.noir.tip.slots": ("%s espacios para productos · %s×%s bloques", "%s product slots · %s×%s blocks"),
    # ------------------------------------------------------------------ Noir shelves: names and descriptions
    "block.tcgshop.noir_wall_shelf": ("Repisa flotante Noir", "Noir Floating Shelf"),
    "block.tcgshop.noir_wall_shelf.tip": ("Repisa de pared con labio dorado y luz LED bajo el dosel.",
                                          "Wall shelf with a gold lip and an LED strip under the canopy."),
    "block.tcgshop.noir_plinth": ("Plinto giratorio Noir", "Noir Turntable Plinth"),
    "block.tcgshop.noir_plinth.tip": ("Plinto bajo de mármol negro con un plato de latón que gira el producto.",
                                      "Low black marble plinth with a brass turntable that spins the product."),
    "block.tcgshop.noir_floating_trio": ("Trío de nichos Noir", "Noir Cubby Trio"),
    "block.tcgshop.noir_floating_trio.tip": ("Tres nichos flotantes de laca con fondo de terciopelo y marco dorado.",
                                             "Three floating lacquer cubbies with velvet backs and gold bezels."),
    "block.tcgshop.noir_jewel_case": ("Joyero Noir", "Noir Jewel Case"),
    "block.tcgshop.noir_jewel_case.tip": ("Vitrina de vidrio ahumado sobre patas de latón, para tus cartas más finas.",
                                          "Smoked glass case on brass legs, for your finest cards."),
    "block.tcgshop.noir_corner_etagere": ("Esquinero Noir", "Noir Corner Etagere"),
    "block.tcgshop.noir_corner_etagere.tip": ("Repisas con esquina redondeada y espejo ahumado; hecho para las esquinas.",
                                              "Shelves with a rounded corner and a smoked mirror; made for corners."),
    "block.tcgshop.noir_pack_tower": ("Torre de sobres Noir", "Noir Pack Tower"),
    "block.tcgshop.noir_pack_tower.tip": ("Columna angosta con cuatro repisas iluminadas para sobres.",
                                          "Narrow column with four lit ledges for booster packs."),
    "block.tcgshop.noir_easel": ("Atril Noir", "Noir Easel"),
    "block.tcgshop.noir_easel.tip": ("Atril de laca para dos cartas estrella, con repisa de mármol.",
                                     "Lacquer easel for two hero cards, with a marble ledge."),
    "block.tcgshop.noir_tall_vitrine": ("Vitrina alta Noir", "Noir Tall Vitrine"),
    "block.tcgshop.noir_tall_vitrine.tip": ("Vitrina de vidrio con cuatro repisas, fondo de espejo y luces LED.",
                                            "Glass vitrine with four shelves, a mirror back and LED lights."),
    "block.tcgshop.noir_box_tower": ("Torre de cajas Noir", "Noir Box Tower"),
    "block.tcgshop.noir_box_tower.tip": ("Tres cajas de sobres apiladas entre cristal y laca negra.",
                                         "Three booster boxes stacked between glass and black lacquer."),
    "block.tcgshop.noir_counter_case": ("Mostrador vitrina Noir", "Noir Counter Case"),
    "block.tcgshop.noir_counter_case.tip": ("Mostrador de vidrio con cinco cartas sobre terciopelo y zócalo de mármol.",
                                            "Glass counter with five cards on velvet and a marble plinth."),
    "block.tcgshop.noir_tiered_stand": ("Gradería Noir", "Noir Tiered Stand"),
    "block.tcgshop.noir_tiered_stand.tip": ("Tres escalones de laca y mármol, tres cartas por fila.",
                                            "Three lacquer and marble steps, three cards per row."),
    "block.tcgshop.noir_card_gallery": ("Galería de cartas Noir", "Noir Card Gallery"),
    "block.tcgshop.noir_card_gallery.tip": ("Seis cartas enmarcadas en latón, con lámparas de cuadro.",
                                            "Six cards in brass frames, with picture lights."),
    "block.tcgshop.noir_pyramid_stand": ("Pirámide Noir", "Noir Pyramid Stand"),
    "block.tcgshop.noir_pyramid_stand.tip": ("Exhibidor escalonado 3-2-1 coronado en dorado.",
                                             "Stepped 3-2-1 display with a gold crest."),
    "block.tcgshop.noir_pedestal": ("Pedestal de columna Noir", "Noir Column Pedestal"),
    "block.tcgshop.noir_pedestal.tip": ("Columna acanalada con cúpula de vidrio; el producto gira dentro.",
                                        "Fluted column with a glass dome; the product spins inside."),
    "block.tcgshop.noir_box_cabinet": ("Gabinete de cajas Noir", "Noir Box Cabinet"),
    "block.tcgshop.noir_box_cabinet.tip": ("Seis cajas de sobres sobre repisas de mármol con fondo de espejo.",
                                           "Six booster boxes on marble shelves with a mirror back."),
    "block.tcgshop.noir_double_vitrine": ("Vitrina doble Noir", "Noir Double Vitrine"),
    "block.tcgshop.noir_double_vitrine.tip": ("Vitrina de dos puertas con manijas doradas y seis cartas.",
                                              "Two-door vitrine with gold handles and six cards."),
    "block.tcgshop.noir_slab_cabinet": ("Gabinete de slabs Noir", "Noir Slab Cabinet"),
    "block.tcgshop.noir_slab_cabinet.tip": ("Doce cartas graduadas tras vidrio, en rieles de latón.",
                                            "Twelve graded cards behind glass, on brass rails."),
    "block.tcgshop.noir_pack_wall": ("Muro de sobres Noir", "Noir Pack Wall"),
    "block.tcgshop.noir_pack_wall.tip": ("Quince sobres en repisas de mármol con labios de latón y luces LED.",
                                         "Fifteen packs on marble shelves with brass lips and LED lights."),
    "block.tcgshop.noir_island": ("Isla Noir", "Noir Island"),
    "block.tcgshop.noir_island.tip": ("Góndola de dos caras en laca negra: ocho productos por lado.",
                                      "Double-sided black lacquer gondola: eight products per side."),
    "block.tcgshop.noir_grand_gallery": ("Gran galería Noir", "Noir Grand Gallery"),
    "block.tcgshop.noir_grand_gallery.tip": ("Muro acanalado de 4x3 bloques con cornisa, luz de cornisa y quince cartas.",
                                             "4x3 fluted wall with a cornice, cove lighting and fifteen cards."),
}

# keys no longer used: the hand right-click that showed "tcgshop.wide_door.blocked" is gone (the shutter is redstone-only)
REMOVE = ["tcgshop.wide_door.blocked"]


def main():
    pe, pn = LANG / "es_es.json", LANG / "en_us.json"
    es = json.loads(pe.read_text(encoding="utf-8"))
    en = json.loads(pn.read_text(encoding="utf-8"))
    for k, (a, b) in T.items():
        es[k], en[k] = a, b
    for k in REMOVE:
        es.pop(k, None)
        en.pop(k, None)
    pe.write_text(json.dumps(es, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    pn.write_text(json.dumps(en, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"{len(T)} texts")


if __name__ == "__main__":
    main()
