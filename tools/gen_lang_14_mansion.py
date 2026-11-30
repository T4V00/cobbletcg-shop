#!/usr/bin/env python3
"""1.4.0 texts, M: MasterBall Mansion overhaul (new design, chests with a welcome loot, full-size statues, the estate's
legendary resident, rebuilding an estate with the new design). Code: luxury/house (MansionDesign, MansionBuilder,
MansionService, MansionPokemon, MansionLoot, MansionState); config texts are in LuxuryConfig's _help.

Also refreshes the key tooltip lines that describe the estate (gen_lang_095_mansion.py wrote the 0.9.5 ones).

Usage: python tools/gen_lang_14_mansion.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    "tcgshop.mansion.tip_size": ("Finca de 100×100 con mansión, jardín, fuentes, piscina y un santuario legendario",
                                 "100×100 estate with mansion, garden, fountains, pool and a legendary shrine"),
    "tcgshop.mansion.flavor": ("Una finca entera en el bolsillo. Pokémon residentes incluidos... y uno legendario.",
                               "A whole estate in your pocket. Resident Pokémon included... and a legendary one."),
    # the estate's legendary arrived (%s = species name)
    "tcgshop.mansion.legendary_arrived": ("✦ ¡Un Pokémon legendario se ha mudado a tu Mansión MasterBall: %s! Vive en el santuario del jardín.",
                                          "✦ A legendary Pokémon has moved into your MasterBall Mansion: %s! It lives in the garden shrine."),
    # same, for an estate still on the pre-1.4.0 design (no shrine yet: it lives on the lawn)
    "tcgshop.mansion.legendary_arrived_old": ("✦ ¡Un Pokémon legendario se ha mudado a tu Mansión MasterBall: %s! Vive en el jardín; reconstruye la finca para darle un santuario.",
                                              "✦ A legendary Pokémon has moved into your MasterBall Mansion: %s! It lives in the garden; rebuild your estate to give it a shrine."),
    # estates built before 1.4.0
    "tcgshop.mansion.rebuild_hint": ("Tu finca tiene el diseño antiguo. Usa /tcgshop mansion rebuild para reconstruirla gratis con el nuevo diseño 1.4.0.",
                                     "Your estate still has the old design. Use /tcgshop mansion rebuild to rebuild it with the new 1.4.0 design for free."),
    # /tcgshop mansion: %1$s = position, %2$s = design, %3$s = legendary
    "tcgshop.mansion.info": ("Mansión MasterBall en %1$s · diseño: %2$s · legendario: %3$s",
                             "MasterBall Mansion at %1$s · design: %2$s · legendary: %3$s"),
    "tcgshop.mansion.info.design_new": ("1.4.0", "1.4.0"),
    "tcgshop.mansion.info.design_old": ("antiguo (0.9.5)", "old (0.9.5)"),
    "tcgshop.mansion.info.no_legendary": ("todavía ninguno", "none yet"),
    # /tcgshop mansion rebuild
    "tcgshop.mansion.rebuild.preview": ("Reconstruir tu Mansión MasterBall con el diseño actual: se despejará todo lo que no sea parte del diseño "
                                        "dentro de la finca (lo que ya coincide con él, como cofres, expositores y estatuas, se queda). "
                                        "Tus residentes y tu legendario se mudan a sus nuevos sitios.",
                                        "Rebuild your MasterBall Mansion with the current design: everything inside the estate that is not part "
                                        "of the design will be cleared (whatever already matches it, like chests, displays and statues, stays). "
                                        "Your residents and your legendary move to their new spots."),
    "tcgshop.mansion.rebuild.confirm": ("[Haz clic aquí o escribe /tcgshop mansion rebuild confirm en %s s para reconstruir]",
                                        "[Click here or type /tcgshop mansion rebuild confirm within %s s to rebuild]"),
    "tcgshop.mansion.rebuild.started": ("¡Empieza la reconstrucción de tu Mansión MasterBall! Quédate cerca hasta que termine.",
                                        "Rebuilding your MasterBall Mansion! Stay nearby until it is done."),
    "tcgshop.mansion.rebuild.err_none": ("No tienes ninguna Mansión MasterBall.", "You don't have a MasterBall Mansion."),
    "tcgshop.mansion.rebuild.err_expired": ("No hay ninguna reconstrucción esperando confirmación; usa antes /tcgshop mansion rebuild.",
                                            "No rebuild is waiting for confirmation; use /tcgshop mansion rebuild first."),
}


def apply(name, idx):
    path = LANG / name
    data = json.loads(path.read_text(encoding="utf-8"))
    for k, v in T.items():
        data[k] = v[idx]  # existing keys keep their position; new ones go at the end
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    apply("es_es.json", 0)
    apply("en_us.json", 1)
    es = json.loads((LANG / "es_es.json").read_text(encoding="utf-8"))
    en = json.loads((LANG / "en_us.json").read_text(encoding="utf-8"))
    assert set(es) == set(en), "es_es and en_us key sets differ: " + str(sorted(set(es) ^ set(en))[:10])
    print("gen_lang_14_mansion:", len(T), "keys")
