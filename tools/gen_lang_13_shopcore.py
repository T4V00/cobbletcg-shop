#!/usr/bin/env python3
"""1.2 texts, items D5 / D9 "shopcore": reselling an old shop core after removing a shop (the dormant shop's key, the
"[Abandon it]" chat path, stale links unlinked), the direct paid upgrade (status window, phone Shop app, chat button) and
nothing player-facing for D9 (hostile mobs ignore the NPCs; config help only, in EconomyConfig).
Code: shop/CoreUpgrade.java, shop/CoreResale.java, shop/ShopOpenClose.java, shop/CardSales.java, shop/ShopCoreBlock.java,
client/screen/ShopStatusScreen.java, client/screen/PhoneScreen.java.

Usage: python tools/gen_lang_13_shopcore.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    # ------------------------------------------------------------------ direct upgrade
    "tcgshop.core_upgrade.offer": ("Mejorar a %s por %s", "Upgrade to %s for %s"),
    "tcgshop.core_upgrade.short": ("Mejorar a %s · %s", "Upgrade to %s · %s"),
    "tcgshop.core_upgrade.confirm": ("¿Seguro? Pagar %s", "Sure? Pay %s"),
    "tcgshop.core_upgrade.button": ("[Mejorar]", "[Upgrade]"),
    "tcgshop.core_upgrade.button_hover": ("La tienda pasa a %s en el mismo lugar: área de %s×%s bloques. Conservas todo: caja, "
                                          "personal, reseñas, socios y estadísticas. No necesitas un bloque de tienda.",
                                          "The shop becomes %s right where it is: a %s×%s block area. You keep everything: till, "
                                          "staff, reviews, partners and stats. No shop block needed."),
    "tcgshop.core_upgrade.tip_math": ("Precio del nuevo bloque %s, menos %s de crédito por tu bloque actual.",
                                      "New shop block %s, minus %s credit for your current block."),
    "tcgshop.core_upgrade.paid": ("Pagaste %s por la mejora.", "You paid %s for the upgrade."),
    "tcgshop.core_upgrade.no_money": ("No te alcanza: la mejora cuesta %s y tienes %s.",
                                      "Not enough money: the upgrade costs %s and you have %s."),
    "tcgshop.core_upgrade.price_changed": ("El precio de la mejora cambió: ahora cuesta %s. No se te cobró nada; vuelve a intentarlo.",
                                           "The upgrade price changed: it now costs %s. Nothing was charged; try again."),
    "tcgshop.core_upgrade.block.max_tier": ("Tu tienda ya es del nivel más alto.", "Your shop is already the top tier."),
    "tcgshop.core_upgrade.block.overlap": ("No se puede mejorar: el área de %1$s×%2$s chocaría con otra tienda. Deja más espacio alrededor.",
                                           "Can't upgrade: the %1$s×%2$s area would overlap another shop. Leave more room around it."),
    "tcgshop.core_upgrade.block.dormant": ("Esta tienda está inactiva: coloca su bloque para restaurarla antes de mejorarla.",
                                           "This shop is dormant: place its shop block to restore it before upgrading."),
    "tcgshop.core_upgrade.block.disabled": ("El servidor desactivó la mejora directa: usa un bloque de tienda de nivel superior.",
                                            "The server turned direct upgrades off: use a higher-tier shop block instead."),
    "tcgshop.core_upgrade.block.not_manager": ("Solo el dueño o un socio puede mejorar esta tienda.",
                                               "Only the owner or a partner can upgrade this shop."),
    "tcgshop.core_upgrade.block.not_higher": ("Tiene que ser un nivel mayor que %3$s.", "It has to be a higher tier than %3$s."),
    # ------------------------------------------------------------------ old core of a dormant shop: the way out
    "tcgshop.core_sell.locked": ("Ese bloque es la llave de tu tienda inactiva (%s, %s×%s, caja: %s) y no se puede vender mientras exista.",
                                 "That shop block is the key of your dormant shop (%s, %s×%s, till: %s) and can't be sold while it exists."),
    "tcgshop.core_sell.locked_how": ("Colócalo para restaurar la tienda, o abandónala y el bloque quedará libre para vender:",
                                     "Place it to restore the shop, or abandon the shop and the block becomes free to sell:"),
    "tcgshop.core_sell.dormant_in_way": ("Todavía tienes una tienda inactiva (%s, %s×%s, caja: %s) que cuenta para tu límite. "
                                         "Coloca su bloque vinculado para restaurarla, o:",
                                         "You still own a dormant shop (%s, %s×%s, till: %s) that counts toward your limit. "
                                         "Place its linked shop block to restore it, or:"),
    "tcgshop.core_sell.abandon_button": ("[Abandonarla]", "[Abandon it]"),
    "tcgshop.core_sell.abandon_hover": ("Pide confirmación. Se te pagan los %s de la caja y la tienda se borra para siempre.",
                                        "Asks for confirmation. The %s in its till is paid to you and the shop is deleted for good."),
    "tcgshop.core_sell.abandon_ask": ("¿Abandonar tu tienda inactiva %s? Se te pagan los %s de la caja y se borra para siempre "
                                      "(reputación, reseñas, personal y misiones). Su bloque vinculado pasa a ser un bloque normal que puedes vender.",
                                      "Abandon your dormant %s shop? The %s in its till is paid to you and it is deleted for good "
                                      "(reputation, reviews, staff and missions). Its linked block becomes a plain shop block you can sell."),
    "tcgshop.core_sell.confirm": ("[Sí, abandonarla]", "[Yes, abandon it]"),
    "tcgshop.core_sell.unlinked": ("Tu antiguo bloque de tienda ahora es un bloque normal: puedes venderlo (teléfono o Mayorista) o colocarlo como una tienda nueva.",
                                   "Your old shop block is now a plain one: you can sell it (phone or Wholesaler) or place it as a new shop."),
    # ------------------------------------------------------------------ sell grid tooltips (1.1 keys, reworded)
    "tcgshop.sell.core_locked_tip": ("Vinculado a tu tienda inactiva: haz clic para ver cómo liberarlo (restaurarla o abandonarla)",
                                     "Linked to your dormant shop: click it to see how to free it (restore or abandon the shop)"),
}

REMOVE = []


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
