"""1.6.0 texts for the General Binder at catalog 2.0 scale (~250 sets, ~30k cards): set search box, collapsible series
headers in the set sidebar and the S / M / L cell size option (client/binder/GeneralBinderScreen, SetGroups).

Series names themselves come from the API lang (masterball.series.<key>).

Usage: python tools/gen_lang_16_binder.py  (updates/inserts the keys in es_es.json and en_us.json)
"""
import json
from pathlib import Path

LANG = Path(__file__).resolve().parent.parent / "common/src/main/resources/assets/tcgshop/lang"

T = {
    # set sidebar: search + series headers
    "tcgshop.binder.set_search": ("Buscar set...", "Search set..."),
    "tcgshop.binder.set_search_none": ("Ningún set coincide con la búsqueda.", "No set matches the search."),
    "tcgshop.binder.series_tip": ("Clic: abrir o cerrar esta serie · Mayús+clic: abrir solo esta (otra vez: abrirlas todas)",
                                  "Click: open or close this series · Shift+click: open only this one (again: open them all)"),

    # cell size (S / M / L), saved on this client
    "tcgshop.binder.cell_size": ("▦ %s", "▦ %s"),
    "tcgshop.binder.cell_size.0": ("P", "S"),
    "tcgshop.binder.cell_size.1": ("M", "M"),
    "tcgshop.binder.cell_size.2": ("G", "L"),
    "tcgshop.binder.cell_size_tip": ("Tamaño de las cartas: pequeño, mediano o grande. Clic: siguiente · Mayús+clic: anterior. Se recuerda.",
                                     "Card size: small, medium or large. Click: next · Shift+click: previous. It is remembered."),
}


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
