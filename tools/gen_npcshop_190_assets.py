#!/usr/bin/env python3
"""1.9.0 (Phase 5) village card shop assets (world/npcshop), all original and generated here (no copyrighted art):

  - item models + 16x16 textures: local_exclusive_pack, loyalty_card
  - the 40 shop cosmetics (ShopExclusives.cosmetics(), "lcs_<archetype>_<theme>"): sleeve / playmat / binder cover
    textures through tools/gen_cosmetics_18.py's procedural painters (phone frames are drawn in code, no texture)
  - advancements lcs_visit_1 (parent tcgshop:root) -> lcs_visit_10 -> lcs_visit_25 -> lcs_visit_40 (minecraft:impossible,
    granted with CardAdvancements.grant)
  - lang: --lang OUT_DIR writes en_us.txt / es_es.txt; --apply inserts the missing keys into the CRLF lang files right
    before the final "}" (existing keys are never touched, so re-running is safe)

Usage:  python -I -X utf8 tools/gen_npcshop_190_assets.py [--lang OUT_DIR] [--apply]
"""
import importlib.util
import json
import sys
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
RES = PROJECT / "common" / "src" / "main" / "resources"
ASSETS = RES / "assets" / "tcgshop"
DATA = RES / "data" / "tcgshop"

_spec = importlib.util.spec_from_file_location("gen_cosmetics_18", Path(__file__).resolve().parent / "gen_cosmetics_18.py")
gc = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(gc)

# ------------------------------------------------------------------ table (mirror of ShopExclusives.java)
ARCHETYPES = ["kiosk", "cottage", "townhouse", "market", "barn", "lighthouse", "greenhouse", "traincar"]
THEMES = ["oak", "sandstone", "spruce", "acacia", "cherry"]
THEME_COLOR = [0xFF9C6B3A, 0xFFD9C27E, 0xFF4E3A26, 0xFFC2622E, 0xFFE8A0B4]
ARCH_TRIM = [0xFFF2C14E, 0xFF6FB36F, 0xFF3A6FD8, 0xFFD94B4B, 0xFFF4F6FA, 0xFF2E86DE, 0xFF3FA34D, 0xFF2B2B33]
KIND = {"kiosk": "sleeve", "barn": "sleeve", "cottage": "playmat", "lighthouse": "playmat",
        "townhouse": "binder_cover", "greenhouse": "binder_cover", "market": "phone_frame", "traincar": "phone_frame"}
THEME_EMBLEM = {"oak": "leaf", "sandstone": "star4", "spruce": "hex", "acacia": "flame", "cherry": "spiral"}
THEME_PATTERN = {"oak": "dots", "sandstone": "strata", "spruce": "grid", "acacia": "stripes", "cherry": "waves"}
THEME_MOTIF = {"oak": "lattice", "sandstone": "amber", "spruce": "pinstripe", "acacia": "lattice", "cherry": "amber"}

ARCH_EN = {"kiosk": "Kiosk", "cottage": "Cottage", "townhouse": "Townhouse", "market": "Market", "barn": "Barn",
           "lighthouse": "Lighthouse", "greenhouse": "Greenhouse", "traincar": "Train Car"}
ARCH_ES = {"kiosk": "Quiosco", "cottage": "Cabaña", "townhouse": "Casona", "market": "Mercado", "barn": "Granero",
           "lighthouse": "Faro", "greenhouse": "Invernadero", "traincar": "Vagón"}
THEME_EN = {"oak": "Oak", "sandstone": "Sandstone", "spruce": "Spruce", "acacia": "Acacia", "cherry": "Cherry"}
THEME_ES = {"oak": "Roble", "sandstone": "Arenisca", "spruce": "Abeto", "acacia": "Acacia", "cherry": "Cerezo"}
KIND_EN = {"sleeve": "Sleeves", "playmat": "Playmat", "binder_cover": "Cover", "phone_frame": "Frame"}
KIND_ES = {"sleeve": "Fundas", "playmat": "Tapete", "binder_cover": "Portada", "phone_frame": "Marco"}


def cosmetics():
    out = []
    for a, arch in enumerate(ARCHETYPES):
        for t, theme in enumerate(THEMES):
            out.append((KIND[arch], f"lcs_{arch}_{theme}", arch, theme, THEME_COLOR[t], ARCH_TRIM[a]))
    return out


# ------------------------------------------------------------------ item textures (16x16)

def pack_texture():
    img = gc.Img(16, 16)
    foil_a, foil_b = (122, 62, 168), (58, 30, 96)
    gold, cream = (242, 193, 78), (255, 244, 208)
    for y in range(16):
        for x in range(3, 13):
            if y in (0, 15) and x % 2 == 0:  # crimped ends
                continue
            c = gc.mix(foil_a, foil_b, y / 15)
            c = gc.shade(c, 1.18 if (x + y) % 5 == 0 else 1.0)  # foil glints
            if x in (3, 12):
                c = gc.shade(c, 0.7)
            if y in (1, 14):
                c = gold
            img.put(x, y, c)
    # a little shop front: roof, wall, door (original pictogram)
    for x in range(5, 11):
        img.put(x, 5, gold)
    for x in range(6, 10):
        img.put(x, 4, gold)
    for y in range(6, 11):
        for x in range(5, 11):
            img.put(x, y, cream)
    for y in range(8, 11):
        img.put(7, y, (156, 107, 58))
        img.put(8, y, (156, 107, 58))
    img.put(6, 7, (110, 180, 230))
    img.put(9, 7, (110, 180, 230))
    return img


def loyalty_texture():
    img = gc.Img(16, 16)
    paper, band, ink, edge = (250, 246, 232), (58, 111, 216), (217, 75, 75), (150, 140, 120)
    for y in range(3, 13):
        for x in range(1, 15):
            if (x, y) in ((1, 3), (14, 3), (1, 12), (14, 12)):
                continue
            c = paper
            if y in (3, 4):
                c = band
            if x in (1, 14) or y == 12:
                c = gc.mix(c, edge, 0.5)
            img.put(x, y, c)
    for i, x in enumerate((3, 6, 9, 12)):
        for y in (7, 10):
            img.put(x, y, ink if (i + (y == 10)) % 3 != 2 else (200, 196, 182))
    return img


def item_model(name):
    return {"parent": "minecraft:item/generated", "textures": {"layer0": f"tcgshop:item/{name}"}}


# ------------------------------------------------------------------ advancements

ADVS = [
    # id, parent, icon, frame, en title, en desc, es title, es desc
    ("lcs_visit_1", "root", "minecraft:oak_sign", "task", "Local Card Shop", "Visit a village card shop",
     "Tienda de barrio", "Visita una tienda de cartas de un pueblo"),
    ("lcs_visit_10", "lcs_visit_1", "minecraft:filled_map", "task", "Shop Hopper", "Visit 10 different village card shops",
     "De tienda en tienda", "Visita 10 tiendas de cartas de pueblo distintas"),
    ("lcs_visit_25", "lcs_visit_10", "minecraft:compass", "goal", "Regional Regular", "Visit 25 different village card shops",
     "Cliente de toda la región", "Visita 25 tiendas de cartas de pueblo distintas"),
    ("lcs_visit_40", "lcs_visit_25", "minecraft:recovery_compass", "challenge", "Every Corner Store",
     "Visit 40 different village card shops", "Todas las tiendas de la esquina", "Visita 40 tiendas de cartas de pueblo distintas"),
]


def advancement(aid, parent, icon, frame):
    return {
        "display": {
            "icon": {"id": icon},
            "title": {"translate": f"advancement.tcgshop.{aid}.title"},
            "description": {"translate": f"advancement.tcgshop.{aid}.desc"},
            "frame": frame,
            "show_toast": True,
            "announce_to_chat": frame == "challenge",
            "hidden": False,
        },
        "criteria": {"done": {"trigger": "minecraft:impossible"}},
        "parent": f"tcgshop:{parent}",
    }


# ------------------------------------------------------------------ lang

def lang():
    en, es = {}, {}

    def k(key, e, s):
        en[key] = e
        es[key] = s

    k("entity.tcgshop.shopkeeper", "Shopkeeper", "Tendero")
    k("tcgshop.lcs.role.shopkeeper", "Shopkeeper", "Tendero")
    k("item.tcgshop.local_exclusive_pack", "Local Exclusive Pack", "Sobre Exclusivo Local")
    k("item.tcgshop.loyalty_card", "Loyalty Stamp Card", "Tarjeta de Sellos")
    k("tcgshop.lcs.stamp_lore", "Stamped at %s", "Sellado en %s")
    k("tcgshop.lcs.pack.tip", "5 cards; the odds depend on the shop that sold it", "5 cartas; las probabilidades dependen de la tienda que lo vendió")
    k("tcgshop.lcs.pack.unstamped", "Not from a village shop", "No viene de una tienda de pueblo")
    k("tcgshop.lcs.pack.empty", "This pack is empty.", "Este sobre está vacío.")
    k("tcgshop.lcs.pack.opened", "Local Exclusive Pack: %1$s cards, best pull: %2$s", "Sobre Exclusivo Local: %1$s cartas, mejor carta: %2$s")
    k("tcgshop.lcs.loyalty.new", "You got a Loyalty Stamp Card! Collect %s stamps in village card shops for a free Local Exclusive Pack.",
      "¡Recibiste una Tarjeta de Sellos! Junta %s sellos en tiendas de cartas de pueblo y llévate un Sobre Exclusivo Local gratis.")
    k("tcgshop.lcs.loyalty.stamp", "Stamp %1$s/%2$s", "Sello %1$s/%2$s")
    k("tcgshop.lcs.loyalty.full", "Your stamp card is full: here is a free Local Exclusive Pack!", "Tu tarjeta está llena: ¡aquí tienes un Sobre Exclusivo Local gratis!")
    k("tcgshop.lcs.loyalty.tip", "Stamps: %1$s/%2$s", "Sellos: %1$s/%2$s")
    k("tcgshop.lcs.loyalty.tip2", "One stamp per purchase in any village card shop", "Un sello por compra en cualquier tienda de cartas de pueblo")
    k("tcgshop.lcs.closed", "This display is not for sale.", "Esta vitrina no está a la venta.")
    k("tcgshop.lcs.disabled", "Village card shops are closed on this server.", "Las tiendas de cartas de pueblo están cerradas en este servidor.")
    k("tcgshop.lcs.crime_scene", "Closed: this shop is a crime scene.", "Cerrado: esta tienda es una escena del crimen.")
    k("tcgshop.lcs.alarm_no_sale", "The alarm is ringing: nothing is sold right now!", "¡La alarma está sonando: ahora no se vende nada!")
    k("tcgshop.lcs.banned", "You are banned from this shop.", "Tienes prohibida la entrada a esta tienda.")
    k("tcgshop.lcs.protected", "This building is protected.", "Este edificio está protegido.")
    k("tcgshop.lcs.sign.default", "Local Card Shop", "Tienda local")
    k("tcgshop.lcs.sign.top", "~ Card Shop ~", "~ Tienda TCG ~")
    k("tcgshop.lcs.sign.open", "Open", "Abierto")
    k("tcgshop.lcs.sign.closed", "CLOSED", "CERRADO")
    k("tcgshop.lcs.sign.crime", "Crime scene", "Zona acordonada")
    k("tcgshop.lcs.welcome", "Welcome to %1$s! (village card shops visited: %2$s)", "¡Bienvenido a %1$s! (tiendas de pueblo visitadas: %2$s)")
    k("tcgshop.lcs.sold_out", "Sold out until the next restock.", "Agotado hasta el próximo reabastecimiento.")
    k("tcgshop.lcs.catalog_changed", "The shop restocked: here is the new catalog.", "La tienda se reabasteció: este es el nuevo catálogo.")
    k("tcgshop.lcs.keeper.refuse", "Not today, friend.", "Hoy no, amigo.")
    for i, (e, s) in enumerate([("Welcome! Fresh stock this week.", "¡Bienvenido! Esta semana llegó mercancía nueva."),
                                 ("Looking for anything special?", "¿Buscas algo en especial?"),
                                 ("Our promos are stamped right here in town.", "Nuestras promos se sellan aquí mismo, en el pueblo."),
                                 ("Ask me about the Local Exclusive Pack!", "¡Pregúntame por el Sobre Exclusivo Local!")]):
        k(f"tcgshop.lcs.keeper.hello.{i}", e, s)
    for i, (e, s) in enumerate([("Thanks! Come back soon.", "¡Gracias! Vuelve pronto."),
                                ("Good pick!", "¡Buena elección!"),
                                ("Don't forget your stamp card.", "No olvides tu tarjeta de sellos."),
                                ("May your pulls be shiny!", "¡Que te salgan cartas brillantes!")]):
        k(f"tcgshop.lcs.keeper.thanks.{i}", e, s)
    for i, (e, s) in enumerate([("Thief! Guards, stop them!", "¡Ladrón! ¡Guardias, deténganlo!"),
                                ("Hey! Put that card back!", "¡Oye! ¡Devuelve esa carta!"),
                                ("Alarm! Lock the doors... no wait, open them!", "¡Alarma! ¡Cierren las puertas... no, ábranlas!")]):
        k(f"tcgshop.lcs.keeper.alarm.{i}", e, s)
    for kind, cid, arch, theme, _m, _t in cosmetics():
        k(f"tcgshop.cos.{kind}.{cid}", f"{THEME_EN[theme]} {ARCH_EN[arch]} {KIND_EN[kind]}",
          f"{KIND_ES[kind]} {ARCH_ES[arch]} de {THEME_ES[theme]}")
    for aid, _p, _i, _f, te, de, ts, ds in ADVS:
        k(f"advancement.tcgshop.{aid}.title", te, ts)
        k(f"advancement.tcgshop.{aid}.desc", de, ds)
    return en, es


def apply_lang(path, d):
    with open(path, encoding="utf-8", newline="") as f:  # newline="": keep the file's CRLF untouched
        text = f.read()
    present = json.loads(text)
    add = {k: v for k, v in d.items() if k not in present}
    if not add:
        return 0
    end = text.rstrip().rfind("}")
    head = text[:end].rstrip()
    lines = [f"  {json.dumps(k, ensure_ascii=False)}: {json.dumps(v, ensure_ascii=False)}" for k, v in add.items()]
    new = head + ",\r\n" + ",\r\n".join(lines) + "\r\n}\r\n"
    json.loads(new)  # must stay valid JSON
    path.write_text(new, encoding="utf-8", newline="")
    return len(add)


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")


def main():
    gc.write_png(ASSETS / "textures" / "item" / "local_exclusive_pack.png", pack_texture())
    gc.write_png(ASSETS / "textures" / "item" / "loyalty_card.png", loyalty_texture())
    for name in ("local_exclusive_pack", "loyalty_card"):
        dump(ASSETS / "models" / "item" / f"{name}.json", item_model(name))
    n = 0
    out = ASSETS / "textures" / "gui" / "cosmetics"
    for kind, cid, arch, theme, m, t in cosmetics():
        main_c, trim_c = gc._c(m), gc._c(t)
        if kind == "sleeve":
            gc.SLEEVE_EMBLEM[cid] = THEME_EMBLEM[theme]
            img = gc.sleeve(cid, main_c, trim_c)
        elif kind == "playmat":
            gc.PLAYMAT_PATTERN[cid] = THEME_PATTERN[theme]
            img = gc.playmat(cid, main_c, trim_c)
        elif kind == "binder_cover":
            gc.COVER_MOTIF[cid] = THEME_MOTIF[theme]
            img = gc.binder_cover(cid, main_c, trim_c)
        else:
            continue  # phone frames: drawn in code from their colours
        gc.write_png(out / kind / f"{cid}.png", img)
        n += 1
    for aid, parent, icon, frame, *_r in ADVS:
        dump(DATA / "advancement" / f"{aid}.json", advancement(aid, parent, icon, frame))
    print("2 items,", n, "cosmetic textures,", len(ADVS), "advancements")
    en, es = lang()
    if "--lang" in sys.argv:
        o = Path(sys.argv[sys.argv.index("--lang") + 1])
        o.mkdir(parents=True, exist_ok=True)
        for name, d in (("en_us", en), ("es_es", es)):
            lines = [f"  {json.dumps(k2, ensure_ascii=False)}: {json.dumps(v, ensure_ascii=False)}" for k2, v in d.items()]
            (o / f"{name}.txt").write_text(",\r\n".join(lines), encoding="utf-8", newline="")
        print(len(en), "lang keys ->", o)
    if "--apply" in sys.argv:
        for name, d in (("en_us", en), ("es_es", es)):
            added = apply_lang(ASSETS / "lang" / f"{name}.json", d)
            print(name, "+", added, "keys")


if __name__ == "__main__":
    main()
