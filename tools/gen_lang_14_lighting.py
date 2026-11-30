#!/usr/bin/env python3
"""1.4.0 texts, F7: the Lighting collection (30 ceiling lamps: 10 large, 10 medium, 10 small, 10 of them Pokemon-themed;
plus 10 other lighting pieces), sold in the "Lighting" category of the Furniture Seller / phone Furniture app.
Code: shop/LightingBlocks.java, LampBlock.java, LedStripBlock.java; art: tools/gen_lighting_assets.py.

Usage: python tools/gen_lang_14_lighting.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# id: (es name, en name, es tip, en tip)
PIECES = {
    # ---- large ceiling lamps
    "lamp_crystal_chandelier": ("Candelabro de Cristal", "Crystal Chandelier",
                                "Dos aros de latón con lágrimas de cristal, velas y un gran corazón de cristal.",
                                "Two brass rings with crystal drops, candle bulbs and a big crystal heart."),
    "lamp_brass_chandelier": ("Candelabro de Velas de Latón", "Brass Candle Chandelier",
                              "Columna torneada con ocho brazos, cada uno con su vela encendida.",
                              "A turned column with eight arms, each holding a lit candle."),
    "lamp_halo_ring": ("Lámpara Anillo Halo", "Halo Ring Light",
                       "Dos anillos de luz flotando sobre cables finos: moderna y enorme.",
                       "Two light rings floating on fine cables: modern and huge."),
    "lamp_art_deco_tiers": ("Candelabro Art Déco Escalonado", "Art Deco Tiered Chandelier",
                            "Tres pisos de cristal esmerilado con bandas doradas y remate.",
                            "Three tiers of frosted glass with gold bands and a finial."),
    "lamp_industrial_cluster": ("Racimo Colgante Industrial", "Industrial Pendant Cluster",
                                "Un riel negro con cinco bombillas Edison enjauladas a distintas alturas.",
                                "A black rail with five caged Edison bulbs at different heights."),
    "lamp_grand_paper_lantern": ("Gran Farol de Papel", "Grand Paper Lantern",
                                 "Un enorme farol redondo de papel de arroz con aros negros.",
                                 "A huge round rice-paper lantern with black rims."),
    "lamp_grand_dome": ("Gran Lámpara de Cúpula", "Grand Dome Pendant",
                        "Una cúpula negra gigante con borde de latón y luz cálida debajo.",
                        "A giant black dome with a brass rim and warm light beneath."),
    "lamp_master_ball_chandelier": ("Candelabro Master Ball", "Master Ball Chandelier",
                                    "Una gran esfera estilo Master Ball en un aro dorado con cuatro orbes de luz.",
                                    "A big Master Ball style globe in a gold ring with four glowing orbs."),
    "lamp_booster_chandelier": ("Candelabro de Sobres", "Booster Pack Chandelier",
                                "Ocho sobres luminosos colgando de un aro de latón alrededor de un núcleo cálido.",
                                "Eight glowing booster packs hanging from a brass ring around a warm core."),
    "lamp_dragon_chandelier": ("Candelabro Tipo Dragón", "Dragon-Type Chandelier",
                               "Cuerpo de escamas con cuernos, alas desplegadas y gemas que brillan.",
                               "A scaled body with horns, spread wings and glowing gems."),
    # ---- medium ceiling lamps
    "lamp_glass_globe": ("Colgante de Globo de Cristal", "Glass Globe Pendant",
                         "Un globo de cristal claro con casquillo de latón.", "A clear glass globe with a brass cap."),
    "lamp_brass_dome": ("Colgante de Cúpula de Latón", "Brass Dome Pendant",
                        "La clásica campana de latón sobre el mostrador.", "The classic brass dome over the counter."),
    "lamp_neon_ring": ("Colgante de Anillos de Neón", "Neon Ring Pendant",
                       "Dos anillos de neón rosa y cian: ideal para una tienda moderna.",
                       "Two pink and cyan neon rings: made for a modern shop."),
    "lamp_deco_fan": ("Colgante Abanico Art Déco", "Art Deco Fan Pendant",
                      "Abanicos escalonados de cristal esmerilado con marco dorado.",
                      "Stepped frosted glass fans with a gold frame."),
    "lamp_cage_pendant": ("Colgante de Jaula", "Cage Pendant",
                          "Bombilla Edison dentro de una jaula de hierro negro.", "An Edison bulb inside a black iron cage."),
    "lamp_paper_lantern": ("Farol de Papel Rojo", "Red Paper Lantern",
                           "Farol festivo de papel rojo con borla dorada.", "A festive red paper lantern with a gold tassel."),
    "lamp_poke_ball_pendant": ("Colgante Poké Ball", "Poké Ball Pendant",
                               "Una lámpara con forma de Poké Ball colgando de una cadena.",
                               "A Poké Ball shaped lamp hanging from a chain."),
    "lamp_great_ball_pendant": ("Colgante Super Ball", "Great Ball Pendant",
                                "Una lámpara con forma de Super Ball y casquillo cromado.",
                                "A Great Ball shaped lamp with a chrome cap."),
    "lamp_fire_lantern": ("Farol Tipo Fuego", "Fire-Type Lantern",
                          "Un farol de hierro con paneles de llamas que nunca se apagan.",
                          "An iron lantern with flame panels that never go out."),
    "lamp_water_drop": ("Lámpara Gota Tipo Agua", "Water-Type Drop Lamp",
                        "Una gran gota de agua luminosa con olas en su interior.",
                        "A big glowing water drop with waves inside."),
    # ---- small ceiling lamps
    "lamp_crystal_drop": ("Lágrima de Cristal", "Crystal Drop Light",
                          "Una pequeña lágrima de cristal tallado.", "A small cut-crystal drop."),
    "lamp_brass_bell": ("Campana de Latón", "Brass Bell Light", "Una campanita de latón con luz cálida.",
                        "A little brass bell with warm light."),
    "lamp_edison_bulb": ("Bombilla Edison", "Edison Bulb", "Una bombilla de filamento colgando de su cable.",
                         "A filament bulb hanging from its cord."),
    "lamp_scandi_cone": ("Cono Nórdico", "Nordic Cone Light", "Un cono blanco esbelto con detalle de cobre.",
                         "A slim white cone with a copper detail."),
    "lamp_frosted_cube": ("Cubo Esmerilado", "Frosted Cube Light", "Un cubo de cristal esmerilado con marco dorado.",
                          "A frosted glass cube with a gold frame."),
    "lamp_opal_orb": ("Orbe de Ópalo", "Opal Orb Light", "Un orbe lechoso con reflejos de ópalo.",
                      "A milky orb with opal shimmer."),
    "lamp_ultra_ball_pendant": ("Colgante Ultra Ball", "Ultra Ball Pendant", "Una pequeña lámpara con forma de Ultra Ball.",
                                "A small Ultra Ball shaped lamp."),
    "lamp_electric_bulb": ("Bombilla Tipo Eléctrico", "Electric-Type Bulb", "Una bombilla amarilla con dos rayos chispeantes.",
                           "A yellow bulb with two sparking bolts."),
    "lamp_grass_bud": ("Capullo Tipo Planta", "Grass-Type Bud Lamp", "Un capullo rosa luminoso entre hojas verdes.",
                       "A glowing pink bud between green leaves."),
    "lamp_psychic_orb": ("Orbe Tipo Psíquico", "Psychic-Type Orb", "Un orbe rosa hipnótico rodeado por un aro dorado inclinado.",
                         "A hypnotic pink orb circled by a tilted gold ring."),
    # ---- other forms
    "light_wall_sconce": ("Aplique de Pared", "Wall Sconce", "Un aplique de latón con tulipa esmerilada.",
                          "A brass sconce with a frosted shade."),
    "light_torchiere": ("Lámpara de Pie Torchiere", "Torchiere Floor Lamp", "Una lámpara de pie que ilumina hacia el techo.",
                        "A floor lamp that throws its light up to the ceiling."),
    "light_desk_lamp": ("Lámpara de Escritorio de Banquero", "Banker's Desk Lamp",
                        "La clásica lámpara de cristal verde para el mostrador o el escritorio.",
                        "The classic green glass lamp for the counter or the desk."),
    "light_led_strip": ("Tira LED", "LED Strip", "Una tira de luz fina para suelos, mostradores y estantes.",
                        "A thin light strip for floors, counters and shelves."),
    "light_neon_tube": ("Tubo de Neón", "Neon Tube", "Un tubo de neón rosa: varios seguidos forman una línea continua.",
                        "A pink neon tube: several in a row make one continuous line."),
    "light_track_spotlight": ("Foco de Riel", "Track Spotlight", "Un foco en riel apuntando a tus vitrinas.",
                              "A spotlight on a track, aimed at your displays."),
    "light_glow_tile": ("Baldosa Luminosa", "Glowing Floor Tile", "Una baldosa de suelo que brilla con luz fría.",
                        "A floor tile that glows with cool light."),
    "light_shelf_underlight": ("Luz Bajo Estante", "Shelf Under-Light", "Una barra de luz fina para debajo de estantes y repisas.",
                               "A thin light bar for under shelves and ledges."),
    "light_fairy_lights": ("Guirnalda de Luces", "Fairy Lights", "Dos hileras de bombillitas de colores para la pared.",
                           "Two strands of little coloured bulbs for the wall."),
    "light_card_lightbox": ("Caja de Luz para Cartas", "Card Light Box", "Un marco iluminado que hace brillar una carta en la pared.",
                            "A lit frame that makes a card shine on the wall."),
}

# key: (es_es, en_us)
T = {
    "tcgshop.lighting.kind.large": ("Lámpara de techo grande", "Large ceiling lamp"),
    "tcgshop.lighting.kind.medium": ("Lámpara de techo mediana", "Medium ceiling lamp"),
    "tcgshop.lighting.kind.small": ("Lámpara de techo pequeña", "Small ceiling lamp"),
    "tcgshop.lighting.kind.other": ("Iluminación", "Lighting"),
    "tcgshop.lighting.pokemon": ("Colección Pokémon", "Pokémon collection"),
    "tcgshop.lighting.mount.ceiling": ("Se cuelga del bloque de arriba.", "Hangs from the block above."),
    "tcgshop.lighting.mount.wall": ("Se fija en el lateral de un bloque.", "Mounts on the side of a block."),
    "tcgshop.lighting.mount.floor": ("Se apoya en el suelo, un mostrador o un estante.", "Stands on the floor, a counter or a shelf."),
    "tcgshop.lighting.mount.tile": ("Un bloque completo: úsalo como parte del suelo.", "A full block: use it as part of the floor."),
    "tcgshop.lighting.mount.strip": ("Coloca tiras una junto a otra: se unen solas.", "Lay strips side by side: they join up."),
}


def load(path):
    raw = path.read_bytes()
    return json.loads(raw.decode("utf-8")), ("\r\n" if b"\r\n" in raw else "\n")


def main():
    assert len(PIECES) == 40
    texts = dict(T)
    for pid, (es_name, en_name, es_tip, en_tip) in PIECES.items():
        texts[f"block.tcgshop.{pid}"] = (es_name, en_name)
        texts[f"block.tcgshop.{pid}.tip"] = (es_tip, en_tip)
    pe, pn = LANG / "es_es.json", LANG / "en_us.json"
    es, eol_es = load(pe)
    en, eol_en = load(pn)
    for k, (a, b) in texts.items():
        es[k], en[k] = a, b
    # keep each file's own line endings
    pe.write_text(json.dumps(es, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline=eol_es)
    pn.write_text(json.dumps(en, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline=eol_en)
    print(f"{len(texts)} texts")


if __name__ == "__main__":
    main()
