#!/usr/bin/env python3
"""1.2 texts, group A "customers and checkout": the "do I own this card?" badge on every card offered to the player
(deal window, Wandering Collector, player trades, unique collector, mystery box reveal, player-to-player offers in chat)
and the smell spray / wall freshener freshening every smelly customer in the shop every 3 s.
Code: client/screen/OwnedBadge.java, client/screen/BoxOpenScreen.java, shop/SocialServer.java,
item/DeodorantSprayItem.java, shop/WallFreshenerBlock.java, shop/Cleanliness.java.

Usage: python tools/gen_lang_13_customers.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    # ------------------------------------------------------------------ owned / missing badge
    "tcgshop.owned.have": ("La tienes x%s", "Owned x%s"),
    "tcgshop.owned.missing": ("Te falta", "Missing"),
    "tcgshop.owned.line_have": ("En tu colección: %s", "In your collection: %s"),
    "tcgshop.owned.line_missing": ("Aún no está en tu colección", "Not in your collection yet"),
    "tcgshop.owned.new_card": ("¡Nueva para tu colección!", "New for your collection!"),
    "tcgshop.owned.had_before": ("Ya tenías %s", "You already had %s"),
    # ------------------------------------------------------------------ smell: spray cloud and fresheners
    "tcgshop.smell.cloud_customers": ("Tu rocío refrescó a %s clientes apestosos", "Your spray freshened %s smelly customers"),
    "item.tcgshop.deodorant_spray.cloud": ("En tu tienda deja una nube que refresca a todos los clientes apestosos cada 3 s durante un rato.",
                                           "In your shop it leaves a cloud that freshens every smelly customer every 3 s for a while."),
    "block.tcgshop.wall_freshener.tip": ("Se cuelga en la pared. Dentro de tu tienda suelta un rocío cada 30 s que quita mal olor, mugre y grafitis "
                                         "cercanos, y cada 3 s refresca a todos los clientes apestosos.",
                                         "Hangs on a wall. Inside your shop it puffs every 30 s, removing bad smell, grime and nearby graffiti, "
                                         "and freshens every smelly customer every 3 s."),
}


def main():
    pe, pn = LANG / "es_es.json", LANG / "en_us.json"
    es = json.loads(pe.read_text(encoding="utf-8"))
    en = json.loads(pn.read_text(encoding="utf-8"))
    for k, (a, b) in T.items():
        es[k], en[k] = a, b
    pe.write_text(json.dumps(es, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    pn.write_text(json.dumps(en, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"{len(T)} texts")


if __name__ == "__main__":
    main()
