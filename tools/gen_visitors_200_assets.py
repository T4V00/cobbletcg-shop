#!/usr/bin/env python3
"""2.0.0 (Phase 6, NPCS_EVENTS): generates the visitors / new events assets.

Writes (idempotent, re-runnable):
  - data/tcgshop/tcgshop_events/<8 ids>.json            (new events)
  - data/tcgshop/advancement/visitor_signed_card.json, visitor_kecleon.json
  - data/tcgshop/tags/item/fix/graffiti.json            (mop)
  - assets/tcgshop/models/block/incident_graffiti.json  + blockstate variant kind=graffiti
  - assets/tcgshop/textures/block/incident_graffiti.png (original 16x16 paint splats, stdlib PNG writer)
  - lang keys (en_us + es_es, CRLF, appended before the final '}', only keys not present yet)
Only the standard library. Run from anywhere: paths are relative to this file.
"""
import json
import os
import random
import struct
import zlib

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "common", "src", "main", "resources")
DATA = os.path.join(ROOT, "data", "tcgshop")
ASSETS = os.path.join(ROOT, "assets", "tcgshop")


def write_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(obj, indent=2, ensure_ascii=False) + "\n")


# ---------------------------------------------------------------------------------------------------- events

EVENTS = {
    "prerelease_weekend": {
        "_comment": "2.0.0 (Phase 6): prerelease weekend: the newest set and packs sell better, whales come, and a Card Artist visits the shop to sign cards.",
        "category": "positive",
        "tier": "uncommon",
        "template": "prerelease",
        "duration": "day",
        "conditions": {"rep": [20, 100], "minDisplays": 2},
        "effects": [
            {"type": "modifier", "spawnMult": 1.15, "moodStart": 1, "typeW": {"whale": 1.5},
             "buy": [{"filter": "newest_set", "mult": 1.35}, {"filter": "packs", "mult": 1.15}]},
            {"type": "npc", "npc": "card_artist", "count": 1, "delay": [600, 3000], "stay": 8000},
        ],
        "review": {"tag": "fun_event", "chance": 0.3, "mood": 1},
        "notify": {"lines": "v_prerelease", "count": 6, "chance": 0.35},
    },
    "mass_outbreak": {
        "_comment": "2.0.0 (Phase 6): a mass outbreak of one species nearby (a wild Pokemon seen near the shop, else any species with cards): its cards sell better.",
        "category": "positive",
        "tier": "uncommon",
        "template": "outbreak",
        "duration": {"ticks": [8000, 12000]},
        "pickSpecies": {"from": "nearby"},
        "effects": [
            {"type": "modifier", "spawnMult": 1.1, "buy": [{"filter": "species:@pick", "mult": 1.4}]},
        ],
        "review": {"tag": "fun_event", "chance": 0.2, "mood": 1},
        "notify": {"lines": "v_outbreak", "count": 6, "chance": 0.3},
    },
    "pikachu_fan_meetup": {
        "_comment": "2.0.0 (Phase 6): Pikachu fan meetup: Pikachu-line cards are in demand; sometimes a Pikachu tags along.",
        "category": "positive",
        "tier": "common",
        "template": "pikachu_fans",
        "duration": {"ticks": [6000, 9000]},
        "conditions": {"time": [1000, 12000]},
        "effects": [
            {"type": "modifier", "spawnMult": 1.15, "moodStart": 1,
             "buy": [{"filter": "species:pikachu", "mult": 1.5}, {"filter": "species:raichu", "mult": 1.3},
                     {"filter": "species:pichu", "mult": 1.3}]},
        ],
        "variants": [
            {"key": "meetup", "weight": 3},
            {"key": "mascot", "weight": 1, "effects": [
                {"type": "actor", "species": "pikachu", "level": [5, 15], "behaviour": "wander", "pet": True, "feed": True,
                 "particles": "happy", "reward": {"onFeed": {"charity": 1}}}]},
        ],
        "review": {"tag": "pkmn_cute", "chance": 0.35, "mood": 1},
        "notify": {"lines": "v_fanmeet", "count": 6, "chance": 0.35},
    },
    "regional_announcement": {
        "_comment": "2.0.0 (Phase 6): a regional championship is announced: players chase the newest cards and drop old ones; a Retired Pro stops by to share a deck recipe.",
        "category": "neutral",
        "tier": "uncommon",
        "template": "regional_news",
        "duration": "day",
        "effects": [
            {"type": "modifier", "buy": [{"filter": "newest_set", "mult": 1.2}, {"filter": "old_sets", "mult": 0.9}]},
            {"type": "npc", "npc": "retired_pro", "count": 1, "delay": [600, 2400], "stay": 6000},
        ],
        "review": {"tag": "fun_event", "chance": 0.15, "mood": 0},
        "notify": {"lines": "v_regional", "count": 6, "chance": 0.3},
    },
    "shiny_sighting": {
        "_comment": "2.0.0 (Phase 6): a shiny Pokemon outside the shop: customers walk out to look at it. Shoo it away or feed it a berry.",
        "category": "negative",
        "tier": "rare",
        "template": "shiny",
        "duration": {"ticks": [5000, 8000]},
        "conditions": {"time": [1000, 12000]},
        "effects": [
            {"type": "actor", "species": ["eevee", "pikachu", "ralts", "growlithe", "vulpix", "teddiursa"], "level": [5, 20],
             "behaviour": "outside", "shiny": True, "resolve": ["shoo", "feed"], "shooHits": 3,
             "leaveCustomers": {"chance": 0.35, "every": 1200}},
        ],
        "review": {"tag": "crowd", "chance": 0.4, "mood": -1, "fixedChance": 0.3},
        "notify": {"lines": "v_shiny", "count": 6, "chance": 0.35},
    },
    "ditto_impostor": {
        "_comment": "2.0.0 (Phase 6): a Ditto disguised as merchandise: some display slots look wrong and nobody buys from them. Shoo it or defeat it.",
        "category": "negative",
        "tier": "uncommon",
        "template": "ditto",
        "duration": {"ticks": [5000, 8000]},
        "conditions": {"minDisplays": 2},
        "effects": [
            {"type": "actor", "species": "ditto", "level": [10, 25], "behaviour": "goto_display", "disable": "slots",
             "disableCount": [2, 4], "resolve": ["shoo", "battle"], "shooHits": 4, "reviewTag": "pkmn_thief"},
        ],
        "review": {"tag": "broken", "chance": 0.4, "mood": -1, "fixedChance": 0.3},
        "notify": {"lines": "v_ditto", "count": 6, "chance": 0.3},
    },
    "kecleon_shoplifter": {
        "_comment": "2.0.0 (Phase 6): an invisible Kecleon sneaks to a display and 'takes' an item. It shows itself when you get within 5 blocks: beat it in a trainer battle (sneak + use) or chase it off.",
        "category": "negative",
        "tier": "rare",
        "template": "kecleon",
        "duration": {"ticks": [6000, 9000]},
        "conditions": {"minDisplays": 2},
        "effects": [
            {"type": "actor", "species": "kecleon", "level": [15, 30], "behaviour": "goto_display", "hidden": True, "revealRadius": 5,
             "resolve": ["battle", "shoo"], "shooHits": 8, "theft": {"maxValue": 1500, "guardSeconds": [30, 60]},
             "reviewTag": "pkmn_thief",
             "trainer": {"name": "tcgshop.visitor.trainer.kecleon", "team": ["kecleon level=+2"], "skill": 3, "advancement": "visitor_kecleon"}},
        ],
        "review": {"tag": "theft", "chance": 0.5, "mood": -2, "fixedChance": 0.3},
        "notify": {"lines": "v_kecleon", "count": 6, "chance": 0.3},
    },
    "smeargle_graffiti": {
        "_comment": "2.0.0 (Phase 6): a Smeargle paints the shop floor. Mop the paint off (or let the cleaning robot do it) and shoo the artist away.",
        "category": "negative",
        "tier": "uncommon",
        "template": "smeargle",
        "duration": {"ticks": [5000, 8000]},
        "effects": [
            {"type": "actor", "species": "smeargle", "level": [10, 25], "behaviour": "wander", "resolve": ["shoo", "feed", "battle"],
             "shooHits": 2, "particles": "happy"},
            {"type": "incident", "kind": "graffiti", "count": [3, 5], "near": "floor"},
        ],
        "review": {"tag": "dirt", "chance": 0.5, "mood": -1, "fixedChance": 0.25},
        "notify": {"lines": "v_graffiti", "count": 6, "chance": 0.3},
    },
}

ADVANCEMENTS = {
    "visitor_signed_card": ("minecraft:writable_book", "goal", False),
    "visitor_kecleon": ("minecraft:spyglass", "challenge", False),
}

# ---------------------------------------------------------------------------------------------------- lang

EN = {}
ES = {}


def L(key, en, es):
    EN[key] = en
    ES[key] = es


# entities and roles
for k, en, es in [("retired_pro", "Retired Pro", "Pro retirado"), ("card_artist", "Card Artist", "Artista de cartas"),
                  ("binder_kid", "Kid with a Binder", "Niño con carpeta"), ("officer", "Officer", "Oficial")]:
    L("entity.tcgshop." + k, en, es)
L("tcgshop.role.retired_pro", "Retired Pro", "Pro retirado")
L("tcgshop.role.card_artist", "Card Artist", "Artista de cartas")
L("tcgshop.role.binder_kid", "Collector Kid", "Niño coleccionista")
L("tcgshop.role.officer.guard", "Officer", "Oficial")

# general
L("tcgshop.visitor.offer_expired", "That offer expired. Talk to them again.", "Esa oferta expiró. Vuelve a hablarle.")
L("tcgshop.visitor.too_far", "You walked away; the offer is off.", "Te alejaste; la oferta se canceló.")
L("tcgshop.visitor.changed", "Your inventory changed; nothing was traded.", "Tu inventario cambió; no se intercambió nada.")
L("tcgshop.visitor.retired_pro.arrived", "A Retired Pro is visiting nearby. Talk to them for a deck recipe!",
  "Un Pro retirado anda de visita cerca. ¡Habla con él para conseguir una receta de mazo!")
L("tcgshop.visitor.card_artist.arrived", "A Card Artist is visiting nearby. Bring a card to get it signed!",
  "Una Artista de cartas anda de visita cerca. ¡Llévale una carta para que te la firme!")
L("tcgshop.visitor.binder_kid.arrived", "A kid with a binder is looking for trades nearby.",
  "Un niño con su carpeta anda buscando intercambios cerca.")
L("tcgshop.visitor.signed_tooltip", "Signed by %s", "Firmada por %s")
L("tcgshop.visitor.revealed", "A hidden %s appears!", "¡Aparece un %s oculto!")
L("tcgshop.visitor.trainer_retry", "It is still catching its breath. Try again in %s s.", "Todavía está recuperando el aliento. Inténtalo de nuevo en %s s.")
L("tcgshop.visitor.trainer_lost", "%s won the battle and keeps lurking. Try again in 30 seconds.",
  "%s ganó la batalla y sigue merodeando. Inténtalo de nuevo en 30 segundos.")
L("tcgshop.visitor.trainer.kecleon", "Sneaky Kecleon", "Kecleon escurridizo")

# Retired Pro
L("tcgshop.visitor.retired_pro.sender", "Retired Pro", "Pro retirado")
L("tcgshop.visitor.retired_pro.msg", "Here is a list I won a few events with back in the day: %s (%s cards). Build it, then make it yours.",
  "Te paso una lista con la que gané varios torneos en mis tiempos: %s (%s cartas). Ármala y luego hazla tuya.")
L("tcgshop.visitor.retired_pro.sent", "The Retired Pro sent the %s recipe to your phone (Messages).",
  "El Pro retirado envió la receta de %s a tu teléfono (Mensajes).")
tips = [
    ("Count your energy before you count your attackers.", "Cuenta tu energía antes de contar tus atacantes."),
    ("Four copies of your draw supporter. Always.", "Cuatro copias de tu partidario de robo. Siempre."),
    ("Play around the knockout you can see coming.", "Juega pensando en el knockout que ves venir."),
    ("A deck that sets up every game beats a deck that wins big once.", "Un mazo que arma su juego cada partida le gana a uno que gana en grande una sola vez."),
    ("Your bench is a promise. Don't make promises you can't keep.", "Tu banca es una promesa. No hagas promesas que no puedas cumplir."),
    ("Mulligans happen. Panic is optional.", "Los mulligans pasan. El pánico es opcional."),
    ("Watch the prize count, not the damage count.", "Fíjate en los premios, no en el daño."),
    ("Test against the deck you fear most, not the one you like.", "Prueba contra el mazo que más temes, no contra el que te gusta."),
]
for i, (en, es) in enumerate(tips):
    L("tcgshop.visitor.retired_pro.tip.%d" % i, en, es)
for i, (en, es) in enumerate([
    ("Here, take %s. I won't be needing it anymore.", "Toma, %s. Ya no lo voy a necesitar."),
    ("%s: it's in your phone. Don't tell anyone where you got it.", "%s: ya está en tu teléfono. No le digas a nadie de dónde lo sacaste."),
    ("I sent you %s. Practice it ten games before you change a card.", "Te mandé %s. Practícalo diez partidas antes de cambiar una carta."),
]):
    L("tcgshop.visitor.retired_pro.give.%d" % i, en, es)

# Card Artist
lines = {
    "bring": [("Hold the card you want signed in your hand.", "Sostén en la mano la carta que quieres que firme."),
              ("I only sign cards, sweetie. Show me one!", "Solo firmo cartas, cariño. ¡Muéstrame una!"),
              ("Bring me a card and I'll make it one of a kind.", "Tráeme una carta y la haré única.")],
    "already": [("That one already has a signature. One is plenty.", "Esa ya tiene una firma. Con una basta."),
                ("Signed already! I don't sign twice.", "¡Ya está firmada! No firmo dos veces.")],
    "slab": [("I can't sign through a slab, or on a damaged card.", "No puedo firmar a través de una funda sellada ni sobre una carta dañada."),
             ("Graded or damaged cards stay as they are.", "Las cartas calificadas o dañadas se quedan como están.")],
    "fake": [("Hmm... that card isn't genuine. I won't sign it.", "Mmm... esa carta no es auténtica. No la voy a firmar."),
             ("My name doesn't go on fakes.", "Mi nombre no va en falsificaciones.")],
    "hot": [("Isn't someone looking for that card? No thanks.", "¿No anda alguien buscando esa carta? No, gracias."),
            ("I don't sign stolen goods.", "No firmo mercancía robada.")],
    "tired": [("My hand is tired, that's enough signing for today.", "Tengo la mano cansada, ya firmé suficiente por hoy."),
              ("Come back tomorrow, I'm out of ink!", "¡Vuelve mañana, me quedé sin tinta!")],
    "decline": [("Maybe another time.", "Quizás en otra ocasión."), ("No worries, the offer stands while I'm here.", "Tranquilo, la oferta sigue mientras esté aquí.")],
    "done": [("There! Take good care of it.", "¡Listo! Cuídala mucho."), ("One of a kind now.", "Ahora es única."),
             ("Signed with love. Don't sell it too fast!", "Firmada con cariño. ¡No la vendas tan rápido!")],
}
for cat, ls in lines.items():
    for i, (en, es) in enumerate(ls):
        L("tcgshop.visitor.card_artist.%s.%d" % (cat, i), en, es)
L("tcgshop.visitor.card_artist.offer_title", "%s offers to sign your card", "%s ofrece firmar tu carta")
L("tcgshop.visitor.card_artist.offer", "Sign %s for %s? Market value %s -> about %s once signed.",
  "¿Firmar %s por %s? Valor de mercado %s -> cerca de %s ya firmada.")
L("tcgshop.visitor.card_artist.no_money", "You need %s to pay the artist.", "Necesitas %s para pagarle a la artista.")
L("tcgshop.visitor.card_artist.signed", "%s was signed (fee %s).", "%s fue firmada (tarifa %s).")

# Kid with a binder
lines = {
    "done_today": [("Mom says two trades a day is enough.", "Mi mamá dice que dos intercambios al día son suficientes."),
                   ("I'm done trading for today! See you tomorrow.", "¡Ya terminé de intercambiar por hoy! Nos vemos mañana.")],
    "need": [("Got any commons or uncommons on you? I trade up!", "¿Traes comunes o infrecuentes? ¡Te los cambio por algo mejor!"),
             ("I need at least two common cards from you.", "Necesito al menos dos cartas comunes tuyas.")],
    "nothing": [("Hmm, nothing in my binder matches those. Sorry!", "Mmm, nada en mi carpeta cuadra con esas. ¡Perdón!"),
                ("Bring different commons and I'll look again.", "Trae otras comunes y vuelvo a buscar.")],
    "offer": [("Ooh, I have a good one for those!", "¡Uy, tengo una buena por esas!"), ("Wanna trade? It's totally fair!", "¿Cambiamos? ¡Es súper justo!"),
              ("Look what I've got in my binder!", "¡Mira lo que tengo en mi carpeta!")],
    "decline": [("Aww, okay.", "Ay, bueno."), ("Maybe next time!", "¡Quizás la próxima!")],
    "prices": [("Prices changed, it's not fair anymore. Let's try again.", "Los precios cambiaron, ya no es justo. Intentemos otra vez."),
               ("Wait, that's not even now. Ask me again!", "Espera, ya no está parejo. ¡Pregúntame de nuevo!")],
    "thanks": [("Yes! Thank you!", "¡Sí! ¡Gracias!"), ("Best trade ever!", "¡El mejor intercambio del mundo!"),
               ("Wait till my friends see these!", "¡Espera a que mis amigos vean esto!")],
}
for cat, ls in lines.items():
    for i, (en, es) in enumerate(ls):
        L("tcgshop.visitor.binder_kid.%s.%d" % (cat, i), en, es)
L("tcgshop.visitor.binder_kid.offer_title", "Trade up with the kid?", "¿Intercambiar con el niño?")
L("tcgshop.visitor.binder_kid.offer", "Give %s (%s) for %s (%s)? The trade is fair by market value.",
  "¿Dar %s (%s) por %s (%s)? El intercambio es justo según el valor de mercado.")
L("tcgshop.visitor.binder_kid.traded", "You traded %s cards for %s.", "Intercambiaste %s cartas por %s.")

# Officer
for i, (en, es) in enumerate([("Police! Nobody moves!", "¡Policía! ¡Nadie se mueva!"), ("We got the call. Where are they?", "Recibimos el llamado. ¿Dónde están?"),
                              ("Officer on scene!", "¡Oficial en la escena!")]):
    L("tcgshop.visitor.officer.arrive.%d" % i, en, es)
for i, (en, es) in enumerate([("Stop right there!", "¡Alto ahí!"), ("You can't outrun the law!", "¡No puedes escapar de la ley!"),
                              ("Drop the cards!", "¡Suelta las cartas!")]):
    L("tcgshop.visitor.officer.chase.%d" % i, en, es)
for i, (en, es) in enumerate([("Just keeping the peace.", "Solo mantengo el orden."), ("Nice shop. Keep your receipts.", "Bonita tienda. Guarde sus boletas."),
                              ("Move along, citizen.", "Circule, ciudadano."), ("Any trouble, call us.", "Cualquier problema, llámenos.")]):
    L("tcgshop.visitor.officer.talk.%d" % i, en, es)
L("tcgshop.visitor.officer.heist", "The alarm worked: %s officer(s) arrived to stop the heist!", "¡La alarma funcionó: llegaron %s oficial(es) a detener el atraco!")

# Pelipper courier
L("tcgshop.visitor.pelipper.order", "A Pelipper courier drops by with %s.", "Un Pelipper mensajero pasa a dejar %s.")
L("tcgshop.visitor.pelipper.shipment", "A Pelipper courier brings news: your shipment arrived.", "Un Pelipper mensajero trae noticias: tu envío llegó.")

# deck_recipe message (phone)
L("tcgshop.visitor.recipe.snippet", "Deck recipe: %s", "Receta de mazo: %s")
L("tcgshop.visitor.recipe.size", "%s cards · %s", "%s cartas · %s")
L("tcgshop.visitor.recipe.open", "Open in Deck Builder", "Abrir en el constructor de mazos")
for f, en, es in [("standard", "Standard", "Estándar"), ("expanded", "Expanded", "Expandido"), ("unlimited", "Unlimited", "Ilimitado"),
                  ("glc", "Gym Leader Challenge", "Desafío Líder de Gimnasio"), ("retro", "Retro", "Retro")]:
    L("tcgshop.visitor.recipe.format." + f, en, es)

# advancements
L("advancement.tcgshop.visitor_signed_card.title", "Autograph Session", "Sesión de autógrafos")
L("advancement.tcgshop.visitor_signed_card.desc", "Have a visiting Card Artist sign one of your cards", "Haz que una Artista de cartas de visita firme una de tus cartas")
L("advancement.tcgshop.visitor_kecleon.title", "Now You See Me", "Ahora me ves")
L("advancement.tcgshop.visitor_kecleon.desc", "Beat the hidden Kecleon shoplifter in a trainer battle", "Derrota en batalla al Kecleon ladrón invisible")

# incident
L("tcgshop.incident.need.graffiti", "You need a mop to scrub the paint off.", "Necesitas un trapeador para quitar la pintura.")

# events
EV = {
    "prerelease_weekend": (
        ("Prerelease Weekend", "Fin de semana de preestreno"),
        ("The newest set and packs sell better, big collectors come, and a Card Artist may visit to sign cards.",
         "El set más nuevo y los sobres se venden mejor, llegan grandes coleccionistas y puede pasar una Artista de cartas a firmar."),
        ("Prerelease weekend! Everyone wants the newest set.", "¡Fin de semana de preestreno! Todos quieren el set más nuevo."), None, None),
    "mass_outbreak": (
        ("Mass Outbreak", "Aparición masiva"),
        ("A mass outbreak of one species nearby: its cards sell better for a while.",
         "Una aparición masiva de una especie cerca: sus cartas se venden mejor por un rato."),
        ("Reports of a mass outbreak near your shop!", "¡Reportan una aparición masiva cerca de tu tienda!"), None,
        ("It's a %s outbreak! Their cards are in demand.", "¡Es una aparición masiva de %s! Sus cartas están muy pedidas.")),
    "pikachu_fan_meetup": (
        ("Pikachu Fan Meetup", "Encuentro de fans de Pikachu"),
        ("Pikachu fans meet at your shop: Pikachu, Pichu and Raichu cards sell better.",
         "Los fans de Pikachu se juntan en tu tienda: las cartas de Pikachu, Pichu y Raichu se venden mejor."),
        ("Pikachu fans are gathering at your shop!", "¡Los fans de Pikachu se están juntando en tu tienda!"), None, None),
    "regional_announcement": (
        ("Regional Championship Announced", "Anuncian campeonato regional"),
        ("Players chase the newest cards and drop old ones; a Retired Pro may stop by with a deck recipe.",
         "Los jugadores buscan las cartas más nuevas y dejan las viejas; puede pasar un Pro retirado con una receta de mazo."),
        ("A regional championship was announced! Players are tuning their decks.", "¡Anunciaron un campeonato regional! Los jugadores afinan sus mazos."), None, None),
    "shiny_sighting": (
        ("Shiny Sighting", "Avistamiento shiny"),
        ("A shiny Pokémon outside draws your customers out of the shop.", "Un Pokémon shiny afuera saca a tus clientes de la tienda."),
        ("A shiny Pokémon was spotted outside! Customers are leaving to see it.", "¡Vieron un Pokémon shiny afuera! Los clientes salen a verlo."),
        ("Shoo the shiny Pokémon away or feed it a berry.", "Ahuyenta al Pokémon shiny o dale una baya."), None),
    "ditto_impostor": (
        ("Ditto Impostor", "Ditto impostor"),
        ("A Ditto disguised as merchandise blocks some display slots.", "Un Ditto disfrazado de mercancía bloquea algunos espacios de las vitrinas."),
        ("Something on your displays looks... squishy.", "Algo en tus vitrinas se ve... blandito."),
        ("Shoo the Ditto (hit it) or defeat it in battle (sneak + use).", "Ahuyenta al Ditto (golpéalo) o derrótalo en batalla (agachado + usar)."), None),
    "kecleon_shoplifter": (
        ("Kecleon Shoplifter", "Kecleon ladrón"),
        ("An invisible Kecleon sneaks to a display and takes an item. Get close to reveal it.",
         "Un Kecleon invisible se cuela hasta una vitrina y se lleva un artículo. Acércate para descubrirlo."),
        ("Items keep vanishing from a display... is something invisible in your shop?",
         "Desaparecen cosas de una vitrina... ¿hay algo invisible en tu tienda?"),
        ("Walk near the displays to reveal it, then beat it in a trainer battle (sneak + use) or chase it off.",
         "Camina cerca de las vitrinas para descubrirlo y luego derrótalo en batalla (agachado + usar) o espántalo."), None),
    "smeargle_graffiti": (
        ("Smeargle Graffiti", "Grafiti de Smeargle"),
        ("A Smeargle paints your shop floor. Customers don't love the art.", "Un Smeargle pinta el piso de tu tienda. A los clientes no les encanta el arte."),
        ("A Smeargle is painting your floor!", "¡Un Smeargle está pintando tu piso!"),
        ("Mop the paint off and shoo the Smeargle away.", "Limpia la pintura con el trapeador y ahuyenta al Smeargle."), None),
}
for eid, (name, desc, start, fix, pick) in EV.items():
    k = "tcgshop.event." + eid
    L(k + ".name", *name)
    L(k + ".desc", *desc)
    L(k + ".start", *start)
    if fix:
        L(k + ".fix", *fix)
    if pick:
        L(k + ".pick", *pick)

EVLINES = {
    "v_prerelease": [("I came for the new set!", "¡Vine por el set nuevo!"), ("Prerelease packs, finally!", "¡Sobres del preestreno, por fin!"),
                     ("Is the artist signing today?", "¿La artista está firmando hoy?"), ("I'm opening everything right here.", "Voy a abrir todo aquí mismo."),
                     ("The new chase cards look amazing.", "Las cartas buscadas nuevas se ven increíbles."), ("Best weekend of the season!", "¡El mejor fin de semana de la temporada!")],
    "v_outbreak": [("Did you see how many are out there?", "¿Viste cuántos hay allá afuera?"), ("Outbreak season! I need their cards.", "¡Temporada de aparición! Necesito sus cartas."),
                   ("My whole team is that species now.", "Ahora todo mi equipo es de esa especie."), ("I caught three on the way here.", "Atrapé tres de camino aquí."),
                   ("Their cards are flying off the shelves.", "Sus cartas se agotan volando."), ("Got any of those? Everyone's asking.", "¿Tienes de esas? Todos están preguntando.")],
    "v_fanmeet": [("Pika pika!", "¡Pika pika!"), ("I collect every Pikachu card ever printed.", "Colecciono todas las cartas de Pikachu que existen."),
                  ("Look at my Pikachu hat!", "¡Mira mi gorro de Pikachu!"), ("Any Pichu cards today?", "¿Hay cartas de Pichu hoy?"),
                  ("Raichu deserves more love.", "Raichu merece más cariño."), ("This meetup is the best.", "Este encuentro es lo máximo.")],
    "v_regional": [("Regionals! I need to fix my list.", "¡El regional! Tengo que arreglar mi lista."), ("Is the meta changing?", "¿Está cambiando el meta?"),
                   ("I'm selling my old cards for new ones.", "Estoy vendiendo mis cartas viejas por nuevas."), ("I heard a former champion is around.", "Escuché que anda por aquí un excampeón."),
                   ("Time to practice every night.", "Hora de practicar todas las noches."), ("Who's going to regionals?", "¿Quién va al regional?")],
    "v_shiny": [("A shiny! Outside! Come on!", "¡Un shiny! ¡Afuera! ¡Vamos!"), ("Did you see its color?", "¿Viste su color?"),
                ("I have to get a picture.", "Tengo que sacarle una foto."), ("Is that really a shiny?", "¿De verdad es un shiny?"),
                ("Everyone ran outside...", "Todos salieron corriendo..."), ("I'll shop later, the shiny first!", "¡Compro después, primero el shiny!")],
    "v_ditto": [("That card just... blinked.", "Esa carta... parpadeó."), ("Why is this display smiling?", "¿Por qué esta vitrina sonríe?"),
                ("I'm not buying anything that wobbles.", "No compro nada que se tambalee."), ("Is that merchandise purple?", "¿Esa mercancía es morada?"),
                ("Something here is not what it seems.", "Algo aquí no es lo que parece."), ("The shelf just moved!", "¡El estante se movió!")],
    "v_kecleon": [("Did that card just disappear?", "¿Esa carta acaba de desaparecer?"), ("I feel like I'm being watched.", "Siento que alguien me mira."),
                  ("Something brushed past my leg!", "¡Algo me rozó la pierna!"), ("That display was full a second ago.", "Esa vitrina estaba llena hace un segundo."),
                  ("Is there a ghost in here?", "¿Hay un fantasma aquí?"), ("Keep an eye on your cards.", "Cuida tus cartas.")],
    "v_graffiti": [("Is this paint fresh?", "¿Esta pintura está fresca?"), ("Nice art, wrong canvas.", "Lindo arte, lienzo equivocado."),
                   ("My shoes are blue now.", "Ahora mis zapatos son azules."), ("Who painted the floor?", "¿Quién pintó el piso?"),
                   ("It smells like paint in here.", "Huele a pintura aquí."), ("Careful, it's slippery!", "¡Cuidado, resbala!")],
}
for fam, ls in EVLINES.items():
    for i, (en, es) in enumerate(ls):
        L("tcgshop.evline.%s.%d" % (fam, i), en, es)


def append_lang(path, entries):
    with open(path, "rb") as f:
        raw = f.read()
    text = raw.decode("utf-8")
    existing = json.loads(text)
    new = [(k, v) for k, v in entries.items() if k not in existing]
    if not new:
        return 0
    body = text.rstrip()
    assert body.endswith("}"), path
    body = body[:-1].rstrip()
    lines = [""] if body.endswith("{") else [","]
    out = ",\r\n".join("  " + json.dumps(k, ensure_ascii=False) + ": " + json.dumps(v, ensure_ascii=False) for k, v in new)
    sep = "\r\n" if body.endswith("{") else ",\r\n"
    result = body + sep + out + "\r\n}\r\n"
    json.loads(result)  # still valid
    with open(path, "wb") as f:
        f.write(result.encode("utf-8"))
    return len(new)


# ---------------------------------------------------------------------------------------------------- PNG (original art)

def png(path, w, h, pixels):
    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    raw = b"".join(b"\x00" + bytes(v for px in pixels[y * w:(y + 1) * w] for v in px) for y in range(h))
    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)


def graffiti_texture():
    """16x16 paint splats and a squiggle stroke in three colors on a transparent floor overlay."""
    rnd = random.Random(200_6)
    w = h = 16
    px = [(0, 0, 0, 0)] * (w * h)
    colors = [(230, 70, 160), (60, 170, 235), (250, 200, 40)]
    for (cx, cy, r), col in zip([(4, 5, 3.2), (11, 10, 3.6), (10, 3, 2.2)], colors):
        for y in range(h):
            for x in range(w):
                d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
                if d <= r + rnd.uniform(-0.6, 0.5):
                    shade = 1.0 - 0.15 * (d / max(r, 1))
                    px[y * w + x] = tuple(int(c * shade) for c in col) + (235,)
        for _ in range(4):  # drips / droplets
            a = rnd.uniform(0, 6.283)
            dx, dy = int(round(cx + (r + 1.5) * __import__("math").cos(a))), int(round(cy + (r + 1.5) * __import__("math").sin(a)))
            if 0 <= dx < w and 0 <= dy < h:
                px[dy * w + dx] = col + (220,)
    # a squiggle stroke across
    import math
    for x in range(1, 15):
        y = int(round(8 + 2.5 * math.sin(x * 0.9)))
        for yy in (y, y + 1):
            if 0 <= yy < h:
                px[yy * w + x] = (40, 220, 120, 240)
    return px


# ---------------------------------------------------------------------------------------------------- main

def main():
    for eid, obj in EVENTS.items():
        write_json(os.path.join(DATA, "tcgshop_events", eid + ".json"), obj)
    for aid, (icon, frame, hidden) in ADVANCEMENTS.items():
        write_json(os.path.join(DATA, "advancement", aid + ".json"), {
            "display": {"icon": {"id": icon}, "title": {"translate": "advancement.tcgshop.%s.title" % aid},
                        "description": {"translate": "advancement.tcgshop.%s.desc" % aid}, "frame": frame,
                        "show_toast": True, "announce_to_chat": False, "hidden": hidden},
            "criteria": {"done": {"trigger": "minecraft:impossible"}},
            "parent": "tcgshop:root"})
    write_json(os.path.join(DATA, "tags", "item", "fix", "graffiti.json"), {"replace": False, "values": ["tcgshop:mop"]})
    write_json(os.path.join(ASSETS, "models", "block", "incident_graffiti.json"), {
        "parent": "minecraft:block/block", "ambientocclusion": False,
        "textures": {"particle": "tcgshop:block/incident_graffiti", "t": "tcgshop:block/incident_graffiti"},
        "elements": [{"from": [0, 0, 0], "to": [16, 0.25, 16], "faces": {
            "up": {"uv": [0, 0, 16, 16], "texture": "#t"}, "down": {"uv": [0, 0, 16, 16], "texture": "#t", "cullface": "down"}}}]})
    png(os.path.join(ASSETS, "textures", "block", "incident_graffiti.png"), 16, 16, graffiti_texture())
    # blockstate: add the kind=graffiti variant (text insert, the rest of the file untouched)
    bs = os.path.join(ASSETS, "blockstates", "incident.json")
    with open(bs, "rb") as f:
        text = f.read().decode("utf-8")
    if '"kind=graffiti"' not in text:
        nl = "\r\n" if "\r\n" in text else "\n"
        body = text.rstrip()
        assert body.endswith("}")
        body = body[:-1].rstrip()
        assert body.endswith("}")
        body = body[:-1].rstrip()  # end of "variants" object
        variants = []
        for y in (0, 90, 180, 270):
            v = '      {' + nl + '        "model": "tcgshop:block/incident_graffiti"' + ((',' + nl + '        "y": %d' % y) if y else '') + nl + '      }'
            variants.append(v)
        block = ',' + nl + '    "kind=graffiti": [' + nl + (',' + nl).join(variants) + nl + '    ]' + nl + '  }' + nl + '}' + nl
        out = body + block
        json.loads(out)
        with open(bs, "wb") as f:
            f.write(out.encode("utf-8"))
    n_en = append_lang(os.path.join(ASSETS, "lang", "en_us.json"), EN)
    n_es = append_lang(os.path.join(ASSETS, "lang", "es_es.json"), ES)
    assert set(EN) == set(ES)
    print("events %d, advancements %d, lang en +%d es +%d" % (len(EVENTS), len(ADVANCEMENTS), n_en, n_es))


if __name__ == "__main__":
    main()
