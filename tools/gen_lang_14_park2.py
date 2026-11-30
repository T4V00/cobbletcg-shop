#!/usr/bin/env python3
"""1.3 C7 part 2: the THEME PARK expansion (en_us + es_es), FEATURES_1_3.md item 67. Run AFTER gen_lang_14_park.py and
gen_lang_14_parkfix.py (it overrides "how", the licence text and the Empire info).

What each text describes, and where the code does it (defaults from config/tcgshop-park.json, ParkConfig):
  * new structures (ParkKind, designs from tools/gen_park_14_plus.py): rides drop tower 12B (2 per park), haunted ride
    8B (2), log flume 25B (2), arcade hall 3B (3); stands food court 2B (3), gift emporium 3B (3), hotel 60B (2);
    decorations fountain 2B (4), trophy statue 10B (2), topiary garden 750M (6); landmarks 5B each (1).
  * draw (ParkData.draw): 1 + visitorDraw of each placed structure (rides only while running): drop +30%, haunted +25%,
    flume +35%, arcade +15%, food court +10%, gift emporium +8%, hotel +40%, fountain +5%, statue +10%, garden +3%,
    landmarks +10%; part 1 structures 0.
  * decorations (ParkData.decorRating): stars 0.15 / 0.25 / 0.10, landmarks 0.20, all together at most 0.6.
  * themed zones (ParkData.themeMult): Thrill Peaks (slide, coaster, drop), Grader's Hollow (haunted, arcade), Splash
    Lagoon (wheel, carousel, flume), Collector's Row (food, souvenir, food court, gift emporium, hotel); levels 1-3 for
    5B / 25B / 125B, need the landmark placed and work only while it stands; x (1 + 0.12 x level) on the zone's ride
    popularity and stand buy share.
  * park upgrades (ParkNet park_pup, ParkData): 5 levels, price base x growth^level: marketing 1B x4 (+15% visitors),
    monorail 5B x3 (+20% visitors), fast pass 1B x3 (+10% ride ticket income), night shows 2B x3 (+0.08 night factor,
    +0.1 stars), resort wing 10B x3 (+50% hotel guests per hour), mega-park 100B x4 (+40% all income).
  * hotel (a stand type): 10M a night, 8% of visitors book, 10 guests per in-game hour per hotel.
  * festivals (ParkNet park_fest, ParkSim.timers): Holo Night 150M 12 h x1.3 visitors x1.1 spending; Spooky Grading 1B
    24 h x1.3 / x1.15, Grader's Hollow x1.6; Summer Splash 4B 24 h x1.35 / x1.2, Splash Lagoon x1.6; God Pack Week 30B
    72 h x1.6 / x1.3, Thrill Peaks x1.5; Grand Champion Parade 250B 48 h x2 / x1.5, Collector's Row x1.5; one at a time,
    24 h cooldown; paid from the wallet (not counted in the till's costs, not money put into the park).
  * random events (ParkSim.events): ~0.75 a day while open: rain 3 h x0.5 visitors, heatwave 6 h (Splash Lagoon x1.5,
    food stands and food court buy share x1.5), viral post 8 h x1.5 visitors, inspection (rides' average condition < 50:
    fine 0.2% of the money put into the park from the till; else safety certificate 24 h x1.1 visitors).
Run:  python -I -X utf8 tools/gen_lang_14_park2.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common" / "src" / "main" / "resources" / "assets" / "tcgshop" / "lang"

NAMES_EN = {
    "drop": ("God-Pack Drop Tower", "A 38-block tower clad in holo-foil bands under a golden crown holding a giant god pack. Four seat benches climb to the top, hang there for a breath and drop. The park's biggest thrill."),
    "haunted": ("Grading-House Haunted Ride", "A crooked two-storey mansion with a giant graded-card slab over the door and a graveyard yard. Coffin carts roll through the house and the tombstones while ghost cards circle the roof."),
    "water": ("Holo River Log Flume", "A prismarine water channel with a roofed station, a conveyor lift, an elevated run and a 45-degree drop into a splash pool. Boats float, climb, plunge and splash."),
    "arcade": ("Holo Arcade Hall", "A black neon hall whose marquee lights chase colours: arcade cabinets, a dance floor, air hockey, a claw machine and a prize counter. A giant gold token spins on the roof."),
    "foodcourt": ("Grand Food Court", "A mosaic plaza with four striped kiosks, tables under umbrellas and a pergola of lanterns. A giant pumpkin pie spins in the middle. Sells meals to your visitors."),
    "giftshop": ("Gift Emporium", "A two-storey shop wrapped like a gift: gold ribbon, a bow on the roof, display windows and a balcony. A giant booster box spins over the bow. Sells big souvenirs."),
    "hotel": ("Grand Holo Hotel", "A 36-block tower with a gold canopy, a lobby with chandeliers, a window grid that glows at night, a star-crowned top and a rooftop pool. Visitors book rooms for the night and it draws many more tourists."),
    "fountain": ("Holo Card Fountain", "Two quartz basins with water jets and a holo card spinning on top. A decoration: rating stars and a few more visitors."),
    "statue": ("Champion's Trophy Statue", "A golden trophy cup taller than a house on a stepped plinth, with a holo card rising from it. A decoration: rating stars and more visitors."),
    "garden": ("Topiary Garden", "Hedges, flower beds shaped like card suits, topiaries and a pink-domed gazebo. A decoration; its park paths and lamps count toward your park's rating."),
    "zone_thrill": ("Thrill Peaks Spire", "A cluster of giant amethyst crystals with holo shards orbiting it. The landmark of the Thrill Peaks zone: unlocks its theme levels."),
    "zone_spooky": ("Grader's Hollow Gate", "Two twisted dead trees bent into an arch, soul lanterns and drifting ghosts. The landmark of the Grader's Hollow zone: unlocks its theme levels."),
    "zone_splash": ("Splash Lagoon Lighthouse", "A red-and-white lighthouse on a rocky island in a pond, its beam sweeping around. The landmark of the Splash Lagoon zone: unlocks its theme levels."),
    "zone_market": ("Collector's Row Clock Tower", "A brick clock tower whose four clocks show the time of day, with a bell and a copper roof. The landmark of the Collector's Row zone: unlocks its theme levels."),
}
NAMES_ES = {
    "drop": ("Torre de Caída God-Pack", "Una torre de 38 bloques forrada con franjas holográficas bajo una corona dorada que sostiene un sobre divino gigante. Cuatro bancas de asientos suben hasta arriba, se quedan colgando un instante y caen. La mayor emoción del parque."),
    "haunted": ("Casa Embrujada del Grading", "Una mansión torcida de dos pisos con un slab gigante de carta calificada sobre la puerta y un cementerio en el patio. Carritos-ataúd recorren la casa y las tumbas mientras cartas fantasma rodean el techo."),
    "water": ("Troncos del Río Holo", "Un canal de agua de prismarina con estación techada, subida con banda, un tramo elevado y una caída de 45 grados a una alberca de chapuzón. Las lanchas flotan, suben, se desploman y salpican."),
    "arcade": ("Salón Arcade Holo", "Un salón negro con neones y una marquesina de luces que cambian de color: maquinitas, pista de baile, hockey de mesa, máquina de peluches y mostrador de premios. Una ficha dorada gigante gira en el techo."),
    "foodcourt": ("Gran Patio de Comidas", "Una plaza de mosaico con cuatro kioscos a rayas, mesas con sombrillas y una pérgola de faroles. Un pay de calabaza gigante gira en el centro. Vende comidas a tus visitantes."),
    "giftshop": ("Emporio de Regalos", "Una tienda de dos pisos envuelta como regalo: listón dorado, un moño en el techo, aparadores y un balcón. Una caja de sobres gigante gira sobre el moño. Vende recuerdos grandes."),
    "hotel": ("Gran Hotel Holo", "Una torre de 36 bloques con marquesina dorada, un lobby con candelabros, ventanas que brillan de noche, una corona con estrella y una alberca en la azotea. Los visitantes reservan cuartos para la noche y atrae a muchos más turistas."),
    "fountain": ("Fuente de la Carta Holo", "Dos fuentes de cuarzo con chorros de agua y una carta holográfica girando arriba. Una decoración: estrellas de calificación y algunos visitantes más."),
    "statue": ("Estatua del Trofeo del Campeón", "Una copa dorada más alta que una casa sobre un pedestal escalonado, con una carta holográfica que sale de ella. Una decoración: estrellas de calificación y más visitantes."),
    "garden": ("Jardín de Topiarios", "Setos, jardineras con forma de palos de cartas, topiarios y un quiosco de cúpula rosa. Una decoración; sus caminos y faroles de parque cuentan para la calificación de tu parque."),
    "zone_thrill": ("Aguja de Picos Extremos", "Un racimo de cristales de amatista gigantes con fragmentos holográficos girando alrededor. El emblema de la zona Picos Extremos: desbloquea sus niveles temáticos."),
    "zone_spooky": ("Portal de la Hondonada del Grader", "Dos árboles secos y retorcidos que forman un arco, faroles de almas y fantasmas flotando. El emblema de la zona Hondonada del Grader: desbloquea sus niveles temáticos."),
    "zone_splash": ("Faro de la Laguna Chapuzón", "Un faro rojo y blanco en un islote rocoso dentro de un estanque, con su haz de luz girando. El emblema de la zona Laguna Chapuzón: desbloquea sus niveles temáticos."),
    "zone_market": ("Torre del Reloj de la Calle del Coleccionista", "Una torre de ladrillo cuyos cuatro relojes marcan la hora del día, con campana y techo de cobre. El emblema de la zona Calle del Coleccionista: desbloquea sus niveles temáticos."),
}

EN = {
    "tcgshop.park.tab.upgrades": "Upgrades",
    "tcgshop.park.tab.events": "Events",
    # themed zones
    "tcgshop.park.theme.thrill": "Thrill Peaks",
    "tcgshop.park.theme.spooky": "Grader's Hollow",
    "tcgshop.park.theme.splash": "Splash Lagoon",
    "tcgshop.park.theme.market": "Collector's Row",
    "tcgshop.park.theme.thrill.rides": "card slides, roller coasters, drop towers",
    "tcgshop.park.theme.spooky.rides": "haunted rides, arcade halls",
    "tcgshop.park.theme.splash.rides": "Ferris wheels, carousels, log flumes",
    "tcgshop.park.theme.market.rides": "food stands, souvenir shops, food courts, gift emporiums, hotels",
    "tcgshop.park.theme.desc": "Boosts %s: x%s now",
    "tcgshop.park.theme.need": "Place the %s in your park to buy and use its levels.",
    "tcgshop.park.theme_done": "%s is now theme level %s.",
    "tcgshop.park.err.landmark": "Place the %s in your park first: it unlocks this themed zone.",
    # park upgrades
    "tcgshop.park.up.park": "Park upgrades",
    "tcgshop.park.up.themes": "Themed zones",
    "tcgshop.park.up.max": "Max level",
    "tcgshop.park.up.info": "Each level of a themed zone multiplies its rides' popularity and its stands' buy share by (1 + %s x level), only while its landmark stands in your park; festivals of that zone and heatwaves (Splash Lagoon) multiply them further. Park upgrades and theme levels are paid from your wallet and count as money put into the park (Ranking value).",
    "tcgshop.park.pup.0": "Marketing campaign",
    "tcgshop.park.pup.1": "Monorail station",
    "tcgshop.park.pup.2": "VIP Fast Pass",
    "tcgshop.park.pup.3": "Night shows",
    "tcgshop.park.pup.4": "Resort wing",
    "tcgshop.park.pup.5": "Mega-park status",
    "tcgshop.park.pup.desc.0": "Billboards and ads: visitors %s per level.",
    "tcgshop.park.pup.desc.1": "Tourists ride in from the city: visitors %s per level.",
    "tcgshop.park.pup.desc.2": "Fast pass sales: every ride ticket earns %s per level.",
    "tcgshop.park.pup.desc.3": "Fireworks: night visitors %s (of the daytime number) and +%s stars per level.",
    "tcgshop.park.pup.desc.4": "More rooms: hotel guests per hour %s per level (needs a hotel).",
    "tcgshop.park.pup.desc.5": "Famous worldwide: all park income (entry, rides, stands) %s per level.",
    "tcgshop.park.pup_done": "%s upgraded to level %s.",
    # festivals and events
    "tcgshop.park.ev.now": "Happening now",
    "tcgshop.park.ev.festivals": "Festivals",
    "tcgshop.park.ev.cooldown": "Next festival possible in %s in-game hours",
    "tcgshop.park.ev.last": "Last random event: %s",
    "tcgshop.park.ev.info": "Random events (about %s per in-game day, one at a time, while the park is open): rain (fewer visitors), a heatwave (Splash Lagoon rides, food stands and the food court sell more), a viral post (more visitors) and safety inspections: if your rides' average condition is too low you pay a fine from the till, otherwise a safety certificate brings more visitors for a day. A festival is paid up front from your wallet (a cost, not money put into the park), lasts the in-game hours shown, only one runs at a time, and the next one can start after a cooldown.",
    "tcgshop.park.now.fest": "%s (%s h left)",
    "tcgshop.park.now.event": "%s (%s h left)",
    "tcgshop.park.now.none": "Nothing special",
    "tcgshop.park.fest.0": "Holo Night Festival",
    "tcgshop.park.fest.1": "Spooky Grading Fest",
    "tcgshop.park.fest.2": "Summer Splash",
    "tcgshop.park.fest.3": "God Pack Week",
    "tcgshop.park.fest.4": "Grand Champion Parade",
    "tcgshop.park.fest.desc": "%s h · visitors %s · spending %s",
    "tcgshop.park.fest.theme_bonus": "%s %s",
    "tcgshop.park.fest.start": "Start %s",
    "tcgshop.park.fest_started": "%s started! It lasts %s in-game hours.",
    "tcgshop.park.notice.fest_end": "%s is over.",
    "tcgshop.park.err.fest_running": "A festival is already running.",
    "tcgshop.park.err.fest_cooldown": "Your visitors need a break: the next festival can start in %s in-game hours.",
    "tcgshop.park.event.0": "Rain",
    "tcgshop.park.event.1": "Heatwave",
    "tcgshop.park.event.2": "Viral post",
    "tcgshop.park.event.3": "Safety certificate",
    "tcgshop.park.event.4": "Failed inspection",
    "tcgshop.park.notice.event.0": "It's raining over your park: fewer visitors for %s in-game hours.",
    "tcgshop.park.notice.event.1": "Heatwave! Splash Lagoon rides and food sell more for %s in-game hours.",
    "tcgshop.park.notice.event.2": "A famous trainer posted about your park: more visitors for %s in-game hours!",
    "tcgshop.park.notice.event.3": "Safety inspection passed: your certificate brings more visitors for %s in-game hours.",
    "tcgshop.park.notice.inspection_fail": "Safety inspection failed (average ride condition %s%%): fined %s from the park till.",
    # overview, prices, cards, tooltips, booth info
    "tcgshop.park.ov.draw": "Draw of your attractions",
    "tcgshop.park.ov.vmult": "Visitor multiplier (draw, upgrades, events)",
    "tcgshop.park.ov.decor": "Stars from decorations",
    "tcgshop.park.ov.income_mult": "Income multiplier (all · rides)",
    "tcgshop.park.ov.rides_mult": "rides",
    "tcgshop.park.ov.happening": "Now",
    "tcgshop.park.decor_card": "+%s visitors",
    "tcgshop.park.price.stand": "%s price",
    "tcgshop.park.price.stand_hint2": "%s of visitors buy · %s placed · %s/h",
    "tcgshop.park.price.none_placed": "None placed yet",
    "tcgshop.park.tip.decor": "Decoration: +%s stars to your park's rating",
    "tcgshop.park.tip.landmark": "Landmark of %s: unlocks its theme levels",
    "tcgshop.park.tip.draw": "Draws %s more visitors",
    "tcgshop.park.tip.theme": "Themed zone: %s",
    "tcgshop.park.info.decor": "Decoration · +%s stars · draws %s more visitors",
    "tcgshop.park.info.landmark": "%s · theme level %s",
    # updated part 1 texts
    "tcgshop.park.how": "Every 10 seconds (0.2 in-game hours) the park is updated. Visitors per in-game hour = %1$s x your stars, fewer at night unless the park has enough lamps (night shows help), fewer when the entry ticket is above the fair price, and x your visitor multiplier: the draw of your big attractions, hotels and decorations, the marketing and monorail upgrades, festivals and random events. Every visitor pays the entry ticket, wants about %2$s rides (spread over your running rides by popularity, which themed zones raise) and may buy at your food stands, souvenir shops, food courts, gift emporiums and hotels. A ride serves at most its riders per hour: the rest of the demand is lost (shown as \"Lost\"). Rides only run with an operator; each cycle wears them and may break them (more often when worn). Mechanics repair broken rides on their own, or you repair them at once. Income goes into the park till and upkeep, wages and parts come out of it; if the till drops below zero the park closes until you deposit money. Rating: gate 0.3 + rides (by popularity, up to 2.2) + 0.15 per different ride (up to 0.6) + food 0.3 + shop 0.3 + paths (up to 0.5) + lamps (up to 0.4) + %4$s per mascot + decorations (up to 0.6) + night shows, - 0.6 per broken ride and - 0.3 per ride without operator. While you are offline the park runs at %3$s of its visitors, income and costs. Tourists appear while a player is near the park: they are the visible part of your visitors, the money is counted for all of them.",
    "tcgshop.park.licence.text": "A building licence for %s lets you build a card-themed theme park: a giant card slide, a pack-opening roller coaster, a booster Ferris wheel, a holo-foil carousel, a god-pack drop tower, a haunted grading house, a log flume, an arcade hall, food stands and courts, gift shops, a grand hotel, fountains, statues, gardens and four themed zones.",
    "tcgshop.empire.sys.themepark.info": "The building licence of your own TCG theme park. After buying it, open the new Park app on your phone: create your park zone, buy the entrance gate, rides, stands, a hotel, decorations, paths and lamps there and place them. Tourists pay the entry and ride tickets and buy food, souvenirs and hotel nights; rides need operators, wear out, break down and can be upgraded; themed zones, park upgrades and festivals make it bigger. The licence is yours only (shop partners do not share it).",
}

ES = {
    "tcgshop.park.tab.upgrades": "Mejoras",
    "tcgshop.park.tab.events": "Eventos",
    "tcgshop.park.theme.thrill": "Picos Extremos",
    "tcgshop.park.theme.spooky": "Hondonada del Grader",
    "tcgshop.park.theme.splash": "Laguna Chapuzón",
    "tcgshop.park.theme.market": "Calle del Coleccionista",
    "tcgshop.park.theme.thrill.rides": "toboganes de cartas, montañas rusas, torres de caída",
    "tcgshop.park.theme.spooky.rides": "casas embrujadas, salones arcade",
    "tcgshop.park.theme.splash.rides": "ruedas de la fortuna, carruseles, troncos del río",
    "tcgshop.park.theme.market.rides": "puestos de comida, tiendas de recuerdos, patios de comidas, emporios de regalos, hoteles",
    "tcgshop.park.theme.desc": "Impulsa %s: x%s ahora",
    "tcgshop.park.theme.need": "Coloca la estructura %s en tu parque para comprar y usar sus niveles.",
    "tcgshop.park.theme_done": "%s ahora tiene nivel temático %s.",
    "tcgshop.park.err.landmark": "Primero coloca la estructura %s en tu parque: desbloquea esta zona temática.",
    "tcgshop.park.up.park": "Mejoras del parque",
    "tcgshop.park.up.themes": "Zonas temáticas",
    "tcgshop.park.up.max": "Nivel máximo",
    "tcgshop.park.up.info": "Cada nivel de una zona temática multiplica la popularidad de sus juegos y la parte de visitantes que compra en sus puestos por (1 + %s x nivel), solo mientras su emblema esté en tu parque; los festivales de esa zona y las olas de calor (Laguna Chapuzón) los multiplican todavía más. Las mejoras del parque y los niveles temáticos se pagan de tu cartera y cuentan como dinero invertido en el parque (valor en el Ranking).",
    "tcgshop.park.pup.0": "Campaña de publicidad",
    "tcgshop.park.pup.1": "Estación de monorriel",
    "tcgshop.park.pup.2": "Fast Pass VIP",
    "tcgshop.park.pup.3": "Shows nocturnos",
    "tcgshop.park.pup.4": "Ala de resort",
    "tcgshop.park.pup.5": "Estatus de megaparque",
    "tcgshop.park.pup.desc.0": "Espectaculares y anuncios: visitantes %s por nivel.",
    "tcgshop.park.pup.desc.1": "Llegan turistas desde la ciudad: visitantes %s por nivel.",
    "tcgshop.park.pup.desc.2": "Venta de pases rápidos: cada boleto de juego deja %s por nivel.",
    "tcgshop.park.pup.desc.3": "Fuegos artificiales: visitantes de noche %s (del número de día) y +%s estrellas por nivel.",
    "tcgshop.park.pup.desc.4": "Más cuartos: huéspedes del hotel por hora %s por nivel (necesita un hotel).",
    "tcgshop.park.pup.desc.5": "Famoso en todo el mundo: todos los ingresos del parque (entrada, juegos, puestos) %s por nivel.",
    "tcgshop.park.pup_done": "%s mejorado a nivel %s.",
    "tcgshop.park.ev.now": "Pasando ahora",
    "tcgshop.park.ev.festivals": "Festivales",
    "tcgshop.park.ev.cooldown": "El próximo festival se puede hacer en %s horas del juego",
    "tcgshop.park.ev.last": "Último evento al azar: %s",
    "tcgshop.park.ev.info": "Eventos al azar (unos %s por día del juego, uno a la vez, mientras el parque está abierto): lluvia (menos visitantes), ola de calor (los juegos de Laguna Chapuzón, los puestos de comida y el patio de comidas venden más), una publicación viral (más visitantes) e inspecciones de seguridad: si el estado promedio de tus juegos es muy bajo pagas una multa de la caja; si no, un certificado de seguridad trae más visitantes durante un día. Un festival se paga por adelantado de tu cartera (es un gasto, no dinero invertido en el parque), dura las horas del juego indicadas, solo puede haber uno a la vez y el siguiente puede empezar después de un tiempo de espera.",
    "tcgshop.park.now.fest": "%s (quedan %s h)",
    "tcgshop.park.now.event": "%s (quedan %s h)",
    "tcgshop.park.now.none": "Nada especial",
    "tcgshop.park.fest.0": "Festival Noche Holo",
    "tcgshop.park.fest.1": "Fiesta Tenebrosa del Grading",
    "tcgshop.park.fest.2": "Chapuzón de Verano",
    "tcgshop.park.fest.3": "Semana del God Pack",
    "tcgshop.park.fest.4": "Gran Desfile de Campeones",
    "tcgshop.park.fest.desc": "%s h · visitantes %s · gasto %s",
    "tcgshop.park.fest.theme_bonus": "%s %s",
    "tcgshop.park.fest.start": "Iniciar %s",
    "tcgshop.park.fest_started": "¡Empezó: %s! Dura %s horas del juego.",
    "tcgshop.park.notice.fest_end": "Terminó: %s.",
    "tcgshop.park.err.fest_running": "Ya hay un festival en curso.",
    "tcgshop.park.err.fest_cooldown": "Tus visitantes necesitan un descanso: el próximo festival puede empezar en %s horas del juego.",
    "tcgshop.park.event.0": "Lluvia",
    "tcgshop.park.event.1": "Ola de calor",
    "tcgshop.park.event.2": "Publicación viral",
    "tcgshop.park.event.3": "Certificado de seguridad",
    "tcgshop.park.event.4": "Inspección reprobada",
    "tcgshop.park.notice.event.0": "Está lloviendo sobre tu parque: menos visitantes durante %s horas del juego.",
    "tcgshop.park.notice.event.1": "¡Ola de calor! Los juegos de Laguna Chapuzón y la comida venden más durante %s horas del juego.",
    "tcgshop.park.notice.event.2": "Un entrenador famoso publicó sobre tu parque: ¡más visitantes durante %s horas del juego!",
    "tcgshop.park.notice.event.3": "Pasaste la inspección de seguridad: tu certificado trae más visitantes durante %s horas del juego.",
    "tcgshop.park.notice.inspection_fail": "Reprobaste la inspección de seguridad (estado promedio de los juegos %s%%): multa de %s de la caja del parque.",
    "tcgshop.park.ov.draw": "Atracción de tus juegos",
    "tcgshop.park.ov.vmult": "Multiplicador de visitantes (atracción, mejoras, eventos)",
    "tcgshop.park.ov.decor": "Estrellas por decoraciones",
    "tcgshop.park.ov.income_mult": "Multiplicador de ingresos (todo · juegos)",
    "tcgshop.park.ov.rides_mult": "juegos",
    "tcgshop.park.ov.happening": "Ahora",
    "tcgshop.park.decor_card": "+%s visitantes",
    "tcgshop.park.price.stand": "Precio: %s",
    "tcgshop.park.price.stand_hint2": "Compra el %s · %s colocados · %s/h",
    "tcgshop.park.price.none_placed": "Todavía no hay ninguno",
    "tcgshop.park.tip.decor": "Decoración: +%s estrellas a la calificación de tu parque",
    "tcgshop.park.tip.landmark": "Emblema de %s: desbloquea sus niveles temáticos",
    "tcgshop.park.tip.draw": "Atrae %s más visitantes",
    "tcgshop.park.tip.theme": "Zona temática: %s",
    "tcgshop.park.info.decor": "Decoración · +%s estrellas · atrae %s más visitantes",
    "tcgshop.park.info.landmark": "%s · nivel temático %s",
    "tcgshop.park.how": "El parque se actualiza cada 10 segundos (0.2 horas del juego). Visitantes por hora del juego = %1$s x tus estrellas, menos de noche si el parque no tiene suficientes faroles (los shows nocturnos ayudan), menos si la entrada cuesta más que el precio justo, y x tu multiplicador de visitantes: la atracción de tus juegos grandes, hoteles y decoraciones, las mejoras de publicidad y monorriel, los festivales y los eventos al azar. Cada visitante paga la entrada, quiere subirse a unos %2$s juegos (repartidos entre tus juegos en marcha según su popularidad, que las zonas temáticas aumentan) y puede comprar en tus puestos de comida, tiendas de recuerdos, patios de comidas, emporios de regalos y hoteles. Un juego atiende como máximo a sus pasajeros por hora: el resto de la demanda se pierde (se ve como \"Perdidos\"). Los juegos solo funcionan con un operador; cada vuelta los desgasta y puede descomponerlos (más seguido cuando están gastados). Los mecánicos reparan solos los juegos descompuestos, o tú los reparas al instante. Los ingresos entran a la caja del parque y de ahí salen el mantenimiento, los sueldos y las piezas; si la caja queda por debajo de cero, el parque cierra hasta que deposites dinero. Calificación: portal 0.3 + juegos (según su popularidad, hasta 2.2) + 0.15 por cada juego distinto (hasta 0.6) + comida 0.3 + tienda 0.3 + caminos (hasta 0.5) + faroles (hasta 0.4) + %4$s por mascota + decoraciones (hasta 0.6) + shows nocturnos, - 0.6 por juego descompuesto y - 0.3 por juego sin operador. Mientras no estés conectado, el parque funciona al %3$s de sus visitantes, ingresos y gastos. Los turistas aparecen cuando hay un jugador cerca del parque: son la parte visible de tus visitantes, pero el dinero se cuenta por todos.",
    "tcgshop.park.licence.text": "Una licencia de construcción por %s te deja levantar un parque temático de cartas: un tobogán de cartas gigante, una montaña rusa abre-sobres, una rueda de la fortuna booster, un carrusel holográfico, una torre de caída God-Pack, una casa embrujada del grading, unos troncos del río, un salón arcade, puestos y patios de comida, tiendas de regalos, un gran hotel, fuentes, estatuas, jardines y cuatro zonas temáticas.",
    "tcgshop.empire.sys.themepark.info": "La licencia de construcción de tu propio parque temático TCG. Después de comprarla, abre la nueva app Parque de tu teléfono: crea la zona de tu parque, compra ahí el portal de entrada, los juegos, los puestos, un hotel, decoraciones, caminos y faroles, y colócalos. Los turistas pagan la entrada y los boletos de los juegos y compran comida, recuerdos y noches de hotel; los juegos necesitan operadores, se desgastan, se descomponen y se pueden mejorar; las zonas temáticas, las mejoras del parque y los festivales lo hacen más grande. La licencia es solo tuya (los socios de tus tiendas no la comparten).",
}

for k, (name, tip) in NAMES_EN.items():
    EN[f"block.tcgshop.park_{k}"] = name
    EN[f"tcgshop.park.kind.{k}"] = name
    EN[f"tcgshop.park.kind.{k}.tip"] = tip
for k, (name, tip) in NAMES_ES.items():
    ES[f"block.tcgshop.park_{k}"] = name
    ES[f"tcgshop.park.kind.{k}"] = name
    ES[f"tcgshop.park.kind.{k}.tip"] = tip

assert EN.keys() == ES.keys(), set(EN) ^ set(ES)

for f, d in (("en_us.json", EN), ("es_es.json", ES)):
    p = R / f
    raw = p.read_bytes().decode("utf-8")
    crlf = "\r\n" in raw
    j = json.loads(raw)
    j.update(d)
    out = json.dumps(j, ensure_ascii=False, indent=2) + "\n"
    if crlf:
        out = out.replace("\n", "\r\n")
    p.write_bytes(out.encode("utf-8"))
print("ok", len(EN), "keys")
