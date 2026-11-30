#!/usr/bin/env python3
"""1.2 texts, group B "staff and shop access": the janitor (hire, upgrades, lines), guards fighting hostile mobs, up to
five cashiers and five guards per shop, and shop partners (phone Shop app, Partners tab).
Code: entity/JanitorEntity.java, shop/JanitorUpgrades.java, entity/EmployeeEntity.java, shop/ShopServer.java,
shop/ShopZones.java, client/screen/PhoneScreen.java, shop/ShopProtection.java.

Usage: python tools/gen_lang_13_staff.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    # ------------------------------------------------------------------ roles and hiring
    "entity.tcgshop.janitor": ("Conserje", "Janitor"),
    "tcgshop.role.janitor": ("Conserje", "Janitor"),
    "tcgshop.role.janitors": ("Conserjes", "Janitors"),
    "tcgshop.role.cashiers": ("Cajeros", "Cashiers"),
    "tcgshop.staff.hired_janitor": ("Has contratado a %s como conserje.", "You hired %s as janitor."),
    "tcgshop.staff.cashier_max": ("Ya tienes %s cajeros, el máximo que permite el nivel de esta tienda.",
                                  "You already have %s cashiers, the most this shop's tier allows."),
    "tcgshop.staff.guard_max": ("Ya tienes %s guardias, el máximo que permite el nivel de esta tienda.",
                                "You already have %s guards, the most this shop's tier allows."),
    "tcgshop.staff.janitor_max": ("Ya tienes %s conserjes, el máximo que permite el nivel de esta tienda.",
                                  "You already have %s janitors, the most this shop's tier allows."),
    "tcgshop.staff.janitor_off": ("Los conserjes están desactivados en este servidor.", "Janitors are turned off on this server."),
    "tcgshop.phone.crew_off": ("No disponible", "Not available"),
    "tcgshop.phone.staff_tip2": ("Cajeros (de día, hasta 5; los que no tienen caja propia ayudan en la más cercana), guardias (día y noche, "
                                 "hasta 5) y conserjes (limpian la tienda). Las tiendas de nivel bajo permiten menos. Los sueldos salen de la caja cada día.",
                                 "Cashiers (day shift, up to 5; the ones without a register of their own help at the nearest one), guards "
                                 "(day and night, up to 5) and janitors (they clean the shop). Lower shop tiers allow fewer. Wages come out of the till every day."),
    "tcgshop.phone.staff_tip_upgrades": ("Mejora a tus cajeros, guardias y conserjes en la pestaña Mejoras.",
                                         "Upgrade your cashiers, guards and janitors in the Upgrades tab."),
    # ------------------------------------------------------------------ janitor upgrades
    "tcgshop.phone.up.janitors": ("Conserjes", "Janitors"),
    "tcgshop.phone.up.need_janitor": ("Contrata un conserje para comprarlas", "Hire a janitor to buy these"),
    "tcgshop.janup.stat.speed": ("Rapidez", "Speed"),
    "tcgshop.janup.stat.range": ("Alcance", "Range"),
    "tcgshop.janup.effect.speed.0": ("Limpia un desastre en 3 s", "Cleans a mess in 3 s"),
    "tcgshop.janup.effect.speed.1": ("Limpia en 2,2 s y camina más rápido", "Cleans in 2.2 s and walks faster"),
    "tcgshop.janup.effect.speed.2": ("Limpia en 1,6 s y camina aún más rápido", "Cleans in 1.6 s and walks even faster"),
    "tcgshop.janup.effect.speed.3": ("Limpia en 1,1 s, casi corre", "Cleans in 1.1 s, almost runs"),
    "tcgshop.janup.effect.range.0": ("Cubre el centro de la tienda", "Covers the middle of the shop"),
    "tcgshop.janup.effect.range.1": ("Cubre la mitad de la tienda y trapea mejor", "Covers half the shop and mops better"),
    "tcgshop.janup.effect.range.2": ("Cubre casi toda la tienda", "Covers most of the shop"),
    "tcgshop.janup.effect.range.3": ("Toda la tienda y sus aleros; trapea a fondo", "The whole shop and its eaves; mops thoroughly"),
    "tcgshop.janup.no_janitor": ("Primero contrata un conserje.", "Hire a janitor first."),
    "tcgshop.janup.maxed": ("%s ya está al máximo.", "%s is already maxed."),
    "tcgshop.janup.bought": ("Mejora de conserjes: %s nivel %s/%s por %s.", "Janitor upgrade: %s level %s/%s for %s."),
    "tcgshop.janup.thanks.0": ("¡Con esto la tienda va a quedar reluciente!", "With this the shop will be spotless!"),
    "tcgshop.janup.thanks.1": ("¡Gracias, jefe! Así da gusto trapear.", "Thanks, boss! Mopping is a joy like this."),
    "tcgshop.janup.thanks.2": ("Ni una mancha se me va a escapar.", "Not a single stain will get past me."),
    "tcgshop.janup.thanks.3": ("¡Equipo nuevo! Ahora sí, a darle.", "New gear! Now we're talking."),
    # ------------------------------------------------------------------ guards vs mobs (%s = the mob)
    "tcgshop.guard.mob.0": ("¡%s en la tienda! Yo me encargo.", "%s in the shop! I've got it."),
    "tcgshop.guard.mob.1": ("¡Fuera de aquí, %s!", "Out of here, %s!"),
    "tcgshop.guard.mob.2": ("Nadie asusta a los clientes en mi turno.", "Nobody scares the customers on my shift."),
    "tcgshop.guard.mob.3": ("¡Atrás! Esta tienda está protegida.", "Back off! This shop is protected."),
    "tcgshop.guard.mob.4": ("Calma todos, no es más que: %s.", "Stay calm, everyone, it's just a %s."),
    "tcgshop.guard.mob.5": ("¡%s neutralizado en tres, dos…!", "%s going down in three, two…!"),
    # ------------------------------------------------------------------ janitor lines
    "tcgshop.npc.janitor.0": ("¡Cuidado, piso mojado!", "Careful, wet floor!"),
    "tcgshop.npc.janitor.1": ("Una tienda limpia vende más, eso lo sabe todo el mundo.", "A clean shop sells more, everybody knows that."),
    "tcgshop.npc.janitor.2": ("¿Necesita algo? Yo aquí, dejando todo brillante.", "Need something? I'm just making everything shine."),
    "tcgshop.npc.janitor.3": ("Los Pokémon son lindos, pero lo que dejan en el piso… no tanto.", "Pokémon are cute, but what they leave on the floor… not so much."),
    "tcgshop.npc.janitor.4": ("Llevo veinte años trapeando y nunca vi tantas cartas juntas.", "Twenty years mopping and I've never seen so many cards in one place."),
    "tcgshop.npc.janitor.5": ("Si ve una mancha, avíseme.", "If you see a stain, let me know."),
    "tcgshop.npc.janitor.6": ("Mi trapeador y yo somos inseparables.", "My mop and I are inseparable."),
    "tcgshop.npc.janitor.7": ("¿Sabía que el polvo también se acumula en las vitrinas?", "Did you know dust builds up on the display cases too?"),
    "tcgshop.npc.janitor.8": ("Hoy el piso está tan limpio que se puede ver el reflejo.", "The floor is so clean today you can see your reflection."),
    "tcgshop.npc.janitor.9": ("No pise ahí, que acabo de pasar el trapeador.", "Don't step there, I just mopped it."),
    "tcgshop.npc.janitor.10": ("Un buen aromatizante hace milagros, créame.", "A good air freshener works miracles, trust me."),
    "tcgshop.npc.janitor.11": ("Mientras haya clientes, yo tengo trabajo.", "As long as there are customers, I have work."),
    "tcgshop.npc.janitor_poop.0": ("¡Ay, no! Otra sorpresa en el piso…", "Oh no! Another surprise on the floor…"),
    "tcgshop.npc.janitor_poop.1": ("Voy, voy, que nadie lo pise.", "Coming, coming, nobody step on it."),
    "tcgshop.npc.janitor_poop.2": ("¿Quién trajo a su Pokémon sin entrenarlo?", "Who brought their Pokémon without training it?"),
    "tcgshop.npc.janitor_poop.3": ("Esto es trabajo para mi trapeador.", "This is a job for my mop."),
    "tcgshop.npc.janitor_poop.4": ("Respire por la boca y siga comprando, yo me encargo.", "Breathe through your mouth and keep shopping, I've got this."),
    "tcgshop.npc.janitor_poop.5": ("Un día de estos voy a poner un cartel de \"prohibido\".", "One of these days I'll put up a \"no\" sign."),
    "tcgshop.npc.janitor_poop.6": ("Tranquilos, en un segundo desaparece.", "Relax, it'll be gone in a second."),
    "tcgshop.npc.janitor_poop.7": ("¡Uf! Bueno, a trabajar.", "Phew! Well, back to work."),
    "tcgshop.npc.janitor_graffiti.0": ("¿Quién pintó la pared? ¡Si estaba impecable!", "Who painted the wall? It was spotless!"),
    "tcgshop.npc.janitor_graffiti.1": ("Arte urbano… en la tienda no, gracias.", "Street art… not in the shop, thanks."),
    "tcgshop.npc.janitor_graffiti.2": ("Esto sale con un poco de esfuerzo.", "This comes off with a bit of elbow grease."),
    "tcgshop.npc.janitor_graffiti.3": ("Voy a dejar esa pared como nueva.", "I'll leave that wall as good as new."),
    "tcgshop.npc.janitor_graffiti.4": ("Si atrapo al artista, lo pongo a limpiar.", "If I catch the artist, they're cleaning it."),
    "tcgshop.npc.janitor_graffiti.5": ("Ni siquiera está bien dibujado.", "It's not even well drawn."),
    "tcgshop.npc.janitor_graffiti.6": ("Un graffiti más, un graffiti menos.", "One more graffiti, one less graffiti."),
    "tcgshop.npc.janitor_graffiti.7": ("A ver, a frotar.", "Right, time to scrub."),
    "tcgshop.npc.janitor_done.0": ("¡Listo! Como si nada.", "Done! Like it never happened."),
    "tcgshop.npc.janitor_done.1": ("Limpiecito.", "Squeaky clean."),
    "tcgshop.npc.janitor_done.2": ("Otro desastre menos.", "One less mess."),
    "tcgshop.npc.janitor_done.3": ("Así me gusta, todo en orden.", "That's how I like it, all in order."),
    "tcgshop.npc.janitor_done.4": ("Brillante, como una carta holográfica.", "Shiny, like a holo card."),
    "tcgshop.npc.janitor_done.5": ("¿Ven? Nada que un buen trapeador no arregle.", "See? Nothing a good mop can't fix."),
    "tcgshop.npc.janitor_done.6": ("Ahora sí, a seguir comprando.", "There, now keep shopping."),
    "tcgshop.npc.janitor_done.7": ("Trabajo terminado.", "Job done."),
    # ------------------------------------------------------------------ lucky mop (%s = the pack)
    "tcgshop.poop.lucky": ("¡Qué suerte! Entre la suciedad apareció un sobre: %s", "Lucky you! A pack turned up in the mess: %s"),
    # ------------------------------------------------------------------ partners
    "tcgshop.phone.tab.partners": ("Socios", "Partners"),
    "tcgshop.phone.partners_title": ("Socios (%s/%s)", "Partners (%s/%s)"),
    "tcgshop.phone.partners_hint": ("Los socios tienen los mismos permisos que el dueño en esta tienda: abrir y cerrar, la caja, el personal, "
                                    "las mejoras, los precios, construir y las vitrinas. Mientras un socio esté cerca, la tienda recibe clientes.",
                                    "Partners have the owner's permissions in this shop: open and close, the till, staff, upgrades, prices, "
                                    "building and the displays. While a partner is around, the shop gets customers."),
    "tcgshop.phone.partners_owner_only": ("Solo el dueño puede agregar o quitar socios, abandonar la tienda y usar o romper su bloque de tienda.",
                                          "Only the owner can add or remove partners, abandon the shop and use or break its shop block."),
    "tcgshop.phone.partner_role_owner": ("Dueño", "Owner"),
    "tcgshop.phone.partner_role": ("Socio", "Partner"),
    "tcgshop.phone.partner_role_you": ("Socio (tú)", "Partner (you)"),
    "tcgshop.phone.partners_none": ("Todavía no hay socios.", "No partners yet."),
    "tcgshop.phone.partner_remove": ("Quitar", "Remove"),
    "tcgshop.phone.partner_leave": ("Salir", "Leave"),
    "tcgshop.phone.partners_add": ("Agregar socio (jugadores conectados)", "Add a partner (online players)"),
    "tcgshop.phone.partners_nobody_online": ("No hay otros jugadores conectados.", "No other players online."),
    "tcgshop.phone.partner_add": ("Agregar", "Add"),
    "tcgshop.phone.partners_you_are": ("Eres socio de la tienda de %s.", "You are a partner in %s's shop."),
    "tcgshop.partner.off": ("Los socios están desactivados en este servidor.", "Partners are turned off on this server."),
    "tcgshop.partner.max": ("Esta tienda ya tiene %s socios, el máximo.", "This shop already has %s partners, the most allowed."),
    "tcgshop.partner.added": ("%s ahora es socio de tu tienda.", "%s is now a partner in your shop."),
    "tcgshop.partner.you_added": ("%s te agregó como socio de su tienda (%s). Ábrela en la app Tienda del teléfono.",
                                  "%s added you as a partner in their shop (%s). Open it in the phone's Shop app."),
    "tcgshop.partner.removed": ("%s ya no es socio de tu tienda.", "%s is no longer a partner in your shop."),
    "tcgshop.partner.you_removed": ("Ya no eres socio de la tienda de %s.", "You are no longer a partner in %s's shop."),
    "tcgshop.partner.left": ("Dejaste de ser socio de la tienda de %s.", "You left %s's shop as a partner."),
    "tcgshop.partner.left_owner": ("%s dejó de ser socio de tu tienda.", "%s is no longer a partner in your shop (they left)."),
    "tcgshop.partner.owner_only": ("Solo el dueño de la tienda puede hacer eso.", "Only the shop's owner can do that."),
    "tcgshop.partner.core_owner_only": ("Solo %s, el dueño, puede romper el bloque de la tienda.", "Only %s, the owner, can break the shop block."),
    "tcgshop.partner.abandon_owner_only": ("Solo %s, el dueño, puede abandonar esta tienda.", "Only %s, the owner, can abandon this shop."),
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
