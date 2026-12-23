"""2.7.0: texts (en, es) of the plans, the sensor, the attackers and the neighbours -> lang_fragments/zzzz_270.json"""
import json, sys
from pathlib import Path
H = Path(__file__).resolve().parent
sys.path.insert(0, str(H))
import gen_village_shops as gv
en, es = {}, {}
def t(k, a, b): en[k], es[k] = a, b
def many(p, rows):
    for i, (a, b) in enumerate(rows): t(f"{p}.{i}", a, b)

for i, (a, b) in gv.NAMES.items():
    if i.split("_")[0] in ("pagoda", "dome", "windmill", "arcade", "bigtop", "galleon"): t(f"tcgshop.lcs.design.{i}", a, b)

# ---- plans
for i, a, b, ta, tb in [
 ("cabin", "Log Cabin", "Cabaña de troncos", "A small furnished cabin with a fireplace", "Una cabaña pequeña amueblada, con chimenea"),
 ("family_house", "Family House", "Casa familiar", "Two floors, a kitchen and bedrooms", "Dos pisos, cocina y dormitorios"),
 ("modern_villa", "Modern Villa", "Villa moderna", "White walls, big windows and a pool", "Paredes blancas, ventanales y piscina"),
 ("blossom_house", "Blossom House", "Casa de los cerezos", "A quiet house with a curved roof and a garden", "Una casa tranquila de techo curvo con jardín"),
 ("cafe", "Café", "Cafetería", "Counter, tables and a terrace", "Barra, mesas y terraza"),
 ("flower_shop", "Flower Shop", "Floristería", "A glass front full of flowers", "Un frente de vidrio lleno de flores"),
 ("ramen_stand", "Noodle Stand", "Puesto de fideos", "A few stools under paper lanterns", "Unos taburetes bajo faroles de papel"),
 ("berry_stand", "Berry Stand", "Puesto de bayas", "A striped awning and crates of fruit", "Un toldo a rayas y cajas de fruta"),
 ("trainer_clinic", "Trainer Clinic", "Clínica de entrenadores", "With a healing machine and a PC inside", "Con máquina curativa y PC adentro"),
 ("supply_store", "Trainer Supply Store", "Tienda de suministros", "Shelves and a counter for travelling trainers", "Estantes y mostrador para entrenadores de viaje"),
 ("mini_stadium", "Small Stadium", "Estadio pequeño", "A battle field with stands and floodlights", "Un campo de batalla con gradas y reflectores"),
 ("battle_court", "Battle Court", "Cancha de batalla", "An open field marked for two trainers", "Un campo abierto marcado para dos entrenadores"),
 ("day_care", "Day Care", "Guardería", "A cottage with a fenced meadow and a pond", "Una casita con prado cercado y estanque"),
 ("star_fountain", "Star Fountain", "Fuente de la estrella", "A round fountain for a plaza", "Una fuente redonda para una plaza"),
 ("statue_owl", "Owl Wool Statue", "Estatua de lana: búho", "A big owl made of wool", "Un gran búho hecho de lana"),
 ("statue_cat", "Cat Wool Statue", "Estatua de lana: gato", "A sitting cat made of wool", "Un gato sentado hecho de lana"),
 ("statue_whale", "Whale Wool Statue", "Estatua de lana: ballena", "A blue whale made of wool", "Una ballena azul hecha de lana"),
 ("statue_dragon", "Dragon Wool Statue", "Estatua de lana: dragón", "A small winged dragon made of wool", "Un pequeño dragón con alas hecho de lana"),
 ("statue_robot", "Robot Statue", "Estatua: robot", "A friendly robot of grey blocks", "Un robot simpático de bloques grises"),
 ("statue_toadstool", "Toadstool Wool Statue", "Estatua de lana: hongo", "A red mushroom with white spots", "Un hongo rojo con manchas blancas"),
 ("statue_trophy", "Trophy Statue", "Estatua: trofeo", "A golden cup on a black base", "Una copa dorada sobre una base negra"),
 ("statue_booster", "Booster Pack Statue", "Estatua: sobre de cartas", "A giant booster pack", "Un sobre de cartas gigante"),
 ("auto_glass_doors", "Automatic Glass Doors", "Puertas automáticas de vidrio", "A shopfront that opens for whoever walks up", "Una entrada que se abre cuando alguien se acerca"),
 ("auto_brass_gate", "Automatic Brass Gate", "Portón automático de latón", "A heavy double door with sensors on both sides", "Una puerta doble pesada con sensores a ambos lados"),
 ("lifting_gate", "Lifting Gate", "Compuerta elevadiza", "A castle gate that a motor raises for you", "Una puerta de castillo que un motor levanta para ti"),
 ("power_house", "Water Power House", "Casa de energía hidráulica", "Water wheels that turn a shaft for your machines", "Ruedas de agua que mueven un eje para tus máquinas"),
 ("windmill", "Working Windmill", "Molino en funcionamiento", "Its sails turn and grind", "Sus aspas giran y muelen"),
 ("clock_tower", "Clock Tower", "Torre del reloj", "A tower with a clock that keeps time", "Una torre con un reloj que da la hora"),
 ("workshop", "Create Workshop", "Taller de Create", "Presses, a basin and storage, ready to be powered", "Prensas, un cuenco y almacén, listos para recibir energía")]:
    t(f"item.tcgshop.plan_{i}", "Plan: " + a, "Plano: " + b); t(f"item.tcgshop.plan_{i}.tip", ta, tb)
t("tcgshop.plan.tip_size", "Size: %sx%s, %s high", "Tamaño: %sx%s, %s de alto")
t("tcgshop.plan.tip_resident", "Somebody moves in when it is finished", "Alguien se muda ahí cuando está terminado")
t("tcgshop.plan.err_create", "This building needs the Create mod", "Esta construcción necesita el mod Create")
t("tcgshop.plan.tip_use1", "Use: see its outline in front of you", "Usar: ver el contorno frente a ti")
t("tcgshop.plan.tip_use2", "Sneak + use within 10 s: build it", "Agachado + usar en 10 s: construirlo")
t("tcgshop.plan.failed", "This plan could not be read", "No se pudo leer este plano")
t("tcgshop.plan.started", "The builders have started. Stay close by", "La obra empezó. Quédate cerca")
t("tcgshop.plan.done", "Your building is finished!", "¡Tu construcción está terminada!")
t("tcgshop.plan.err_core", "Your shop's core is in the way", "El núcleo de tu tienda está en medio")
t("tcgshop.cat.buildings", "Buildings", "Edificios")
t("advancement.tcgshop.build_plan.title", "Under construction", "En obras")
t("advancement.tcgshop.build_plan.desc", "Finish a building from a plan", "Termina una construcción hecha con un plano")

# ---- sensor
t("block.tcgshop.motion_sensor", "Motion Sensor", "Sensor de movimiento")
t("tcgshop.sensor.set", "Looks for: %s. Range: %s blocks", "Busca: %s. Alcance: %s bloques")
for k, a, b in (("everyone", "people", "personas"), ("players", "players only", "solo jugadores"), ("customers", "customers only", "solo clientes"), ("foes", "monsters and attackers", "monstruos y atacantes"), ("pokemon", "Pokémon", "Pokémon")): t("tcgshop.sensor.mode." + k, a, b)
t("tcgshop.sensor.tip1", "Gives redstone power while somebody is in front of it", "Da señal de redstone mientras haya alguien enfrente")
t("tcgshop.sensor.tip2", "Opens vanilla doors and Create's sliding doors", "Abre puertas normales y las puertas corredizas de Create")
t("tcgshop.sensor.tip3", "Use: who it looks for. Sneak + use: range", "Usar: a quién busca. Agachado + usar: alcance")

# ---- attackers
for k, a, b in (("rocket_grunt", "Rocket Grunt", "Recluta Rocket"), ("rocket_poacher", "Rocket Poacher", "Cazador furtivo Rocket"), ("rocket_scientist", "Rocket Scientist", "Científico Rocket"),
  ("don_enforcer", "Don's Enforcer", "Matón de Don"), ("don_collector", "Don's Debt Collector", "Cobrador de Don"), ("rocket_elite", "Rocket Elite", "Élite Rocket"),
  ("scalper_thug", "Scalper Thug", "Matón revendedor"), ("scalper_thrower", "Scalper Brick Thrower", "Revendedor lanzaladrillos"), ("scalper_boss", "Scalper Boss", "Jefe de los revendedores")):
    t("tcgshop.foe." + k, a, b); t("tcgshop.role.foe." + k, a, b)
many("tcgshop.foe.line.don.send", [("Go, %s!", "¡Ve, %s!"), ("%s, they're all yours.", "%s, ahí tienes tu presa."), ("Let's see you handle %s.", "A ver qué haces contra %s.")])
many("tcgshop.foe.line.don.fight", [("Don pays by the job, so let's be quick.", "Don paga por trabajo, así que rápido."), ("Nothing personal. Orders are orders.", "No es personal. Órdenes son órdenes."), ("You should have stayed out of this.", "No debiste meterte en esto.")])
many("tcgshop.foe.line.don.arrive", [("That's the one. Spread out!", "Ahí está. ¡Sepárense!"), ("Don says hello.", "Don te manda saludos."), ("Hand over the Pokémon and nobody gets hurt.", "Entrega los Pokémon y nadie sale herido.")])
many("tcgshop.foe.line.don.beaten", [("Fall back! Fall back!", "¡Retirada! ¡Retirada!"), ("The boss isn't going to like this.", "Al jefe no le va a gustar esto."), ("He's not paying me enough for this.", "No me paga lo suficiente para esto.")])
many("tcgshop.foe.line.scalper.send", [("%s, get their bag!", "¡%s, a por su mochila!"), ("Your turn, %s!", "¡Te toca, %s!"), ("Bite first, %s. We'll haggle later.", "Primero muerde, %s. Luego regateamos.")])
many("tcgshop.foe.line.scalper.fight", [("Those packs are worth triple tomorrow!", "¡Esos sobres valen el triple mañana!"), ("Drop the cards and walk away!", "¡Suelta las cartas y vete!"), ("One per customer? Not today!", "¿Uno por cliente? ¡Hoy no!")])
many("tcgshop.foe.line.scalper.arrive", [("Grab everything that's sealed!", "¡Agarren todo lo que esté sellado!"), ("There's the one with the cards!", "¡Ahí está quien tiene las cartas!"), ("First come, first served!", "¡El que llega primero se lo lleva!")])
many("tcgshop.foe.line.scalper.beaten", [("Fine! Retail price it is!", "¡Está bien! ¡Precio de lista!"), ("My back! My stock!", "¡Mi espalda! ¡Mi mercancía!"), ("I'll buy somewhere else, then.", "Entonces compro en otro lado.")])
t("tcgshop.foe.stole", "The debt collector grabbed %s! Beat him to get it back", "¡El cobrador te quitó %s! Véncelo para recuperarlo")
t("tcgshop.foe.returned", "You got your %s back", "Recuperaste tus %s")
t("tcgshop.foe.reward", "You picked up %s", "Recogiste %s")
t("tcgshop.foe.lost_battle", "They won the battle and left with %s", "Ganaron la batalla y se fueron con %s")
t("tcgshop.foe.duel.no_pokemon", "You have no Pokémon able to battle", "No tienes Pokémon en condiciones de luchar")
t("tcgshop.foe.duel.busy", "You are already in a battle", "Ya estás en una batalla")
t("tcgshop.foe.duel.failed", "The battle could not start", "La batalla no pudo empezar")
t("tcgshop.foe.raid.wave", "%s (wave %s of %s)", "%s (oleada %s de %s)")
for s, bar, w, won, lost in (
 ("don", ("Don's people", "La gente de Don"), ("Don's people are coming for you! Get ready", "¡La gente de Don viene por ti! Prepárate"), ("You drove Don's people off!", "¡Echaste a la gente de Don!"), ("Don's people have gone", "La gente de Don se fue")),
 ("scalpers", ("Scalper horde", "Horda de revendedores"), ("A horde of scalpers is after your cards! Get ready", "¡Una horda de revendedores quiere tus cartas! Prepárate"), ("The scalpers ran and left their stock behind!", "¡Los revendedores huyeron y dejaron su mercancía!"), ("The scalpers have moved on", "Los revendedores se fueron a otra parte"))):
    for k, v in (("bar", bar), ("warning", w), ("won", won), ("lost", lost)): t(f"tcgshop.foe.raid.{s}.{k}", *v)
t("advancement.tcgshop.foes_don.title", "Wrong person to rob", "Se equivocaron de víctima")
t("advancement.tcgshop.foes_don.desc", "Fight off a raid by Don's people", "Rechaza un ataque de la gente de Don")
t("advancement.tcgshop.foes_scalpers.title", "Out of stock", "Agotado")
t("advancement.tcgshop.foes_scalpers.desc", "Fight off a horde of scalpers", "Rechaza una horda de revendedores")
t("entity.tcgshop.foe", "Attacker", "Atacante"); t("entity.tcgshop.townsfolk", "Neighbor", "Vecino"); t("entity.tcgshop.thrown_brick", "Brick", "Ladrillo")

# ---- neighbours
F = {
"farmer": ("Farmer", "Granjero/a", [
 ("The wheat is late, but the Miltank don't care.", "El trigo viene tarde, pero a los Miltank les da igual."),
 ("Something ate half my carrots. It left a very small footprint.", "Algo se comió la mitad de mis zanahorias. Dejó una huella muy chiquita."),
 ("Keep water within four blocks of your crops and they'll do the rest.", "Ten agua a cuatro bloques de tus cultivos y ellos hacen el resto."),
 ("Up before the sun again. The sun has it easy.", "Otra vez de pie antes que el sol. Qué fácil la tiene el sol.")]),
"fisher": ("Fisher", "Pescador/a", [
 ("Nothing all morning, then three bites at once.", "Nada en toda la mañana y de pronto tres picadas."),
 ("People laugh at Magikarp. I've seen what they turn into.", "La gente se ríe de Magikarp. Yo he visto en qué se convierten."),
 ("They bite better in the rain. I dry off later.", "Pican mejor con lluvia. Ya me secaré."),
 ("I once pulled up a boot. Good boot. I'm wearing it.", "Una vez saqué una bota. Buena bota. Es esta.")]),
"miner": ("Miner", "Minero/a", [
 ("If you hear lava, stop digging. If you don't, dig slower.", "Si oyes lava, deja de picar. Si no la oyes, pica más despacio."),
 ("Diamonds sit deep. So do most of my regrets.", "Los diamantes están muy abajo. Mis herramientas perdidas, también."),
 ("A Geodude moved into my tunnel. We split the shift.", "Un Geodude se mudó a mi túnel. Nos repartimos el turno."),
 ("Never dig straight down. Everybody says it, nobody listens.", "Nunca piques justo debajo de ti. Todos lo dicen, nadie hace caso.")]),
"lumberjack": ("Lumberjack", "Leñador/a", [
 ("I plant two for every one I cut. The forest and I are even.", "Planto dos por cada uno que corto. El bosque y yo estamos a mano."),
 ("Knock first. There's always a Pineco up there.", "Toca antes de cortar. Siempre hay un Pineco allá arriba."),
 ("Dark oaks need four saplings together. Took me years.", "El roble oscuro necesita cuatro brotes juntos. Me tomó años."),
 ("You learn a lot about people from how they stack wood.", "Se aprende mucho de la gente por cómo apila la leña.")]),
"hunter": ("Hunter", "Cazador/a", [
 ("I track. I don't always catch.", "Yo rastreo. No siempre atrapo."),
 ("There were bootprints by the river. Not from around here.", "Había huellas de botas junto al río. No son de por aquí."),
 ("Go around the herd, never through it.", "Rodea la manada, nunca la cruces."),
 ("A Growlithe would make this job half the work.", "Con un Growlithe este trabajo sería la mitad.")]),
"watchman": ("Watch", "Guardia", [
 ("Quiet shift. I like them quiet.", "Turno tranquilo. Así me gustan."),
 ("If they come with bricks in their hands, they're not builders.", "Si vienen con ladrillos en la mano, no son albañiles."),
 ("Stay near the lamps after dark.", "De noche quédate cerca de los faroles."),
 ("I'll hold the road. You look after your team.", "Yo cuido el camino. Tú cuida de tu equipo.")]),
"mercenary": ("Mercenary", "Mercenario/a", [
 ("I turned down Don's money once. Best sleep of my life.", "Una vez rechacé el dinero de Don. Nunca dormí mejor."),
 ("A good shield is cheaper than a good doctor.", "Un buen escudo sale más barato que un buen médico."),
 ("Hit the one who throws things first.", "Primero encárgate del que tira cosas."),
 ("I'm between jobs. It's a nice place to be.", "Estoy entre un trabajo y otro. Se está bien aquí.")]),
"knight": ("Knight", "Caballero/Dama", [
 ("The armor is heavy. The helmet is worse.", "La armadura pesa. El casco es peor."),
 ("I swore to protect this road. It's mostly Bidoof.", "Juré proteger este camino. Casi todo son Bidoof."),
 ("My partner was an Aegislash, long ago. It knew more than I did.", "Hace mucho mi compañero fue un Aegislash. Sabía más que yo."),
 ("Courage is easier with company.", "Con compañía es más fácil ser valiente.")]),
"sailor": ("Sailor", "Marinero/a", [
 ("Land doesn't move enough. It makes me dizzy.", "La tierra se mueve muy poco. Me marea."),
 ("A Lapras once followed us for three nights. Never asked for anything.", "Un Lapras nos siguió tres noches. Nunca pidió nada."),
 ("Carry a boat. You always need one an hour after you leave it.", "Lleva un bote. Siempre te hace falta después de dejarlo."),
 ("Red sky, calm water. Usually.", "Cielo rojo, mar en calma. Casi siempre.")]),
"cook": ("Cook", "Cocinero/a", [
 ("A campfire cooks four things at once and never complains.", "Una fogata cocina cuatro cosas a la vez y nunca se queja."),
 ("The secret is berries. The other secret is more berries.", "El secreto son las bayas. El otro secreto, más bayas."),
 ("A Munchlax found my kitchen. I need a new kitchen.", "Un Munchlax encontró mi cocina. Necesito otra cocina."),
 ("Eat before a long walk, not after.", "Come antes de una caminata larga, no después.")]),
"medic": ("Medic", "Médico/a", [
 ("Drink milk if you get poisoned. It works on nearly everything.", "Si te envenenan, toma leche. Sirve para casi todo."),
 ("Half my patients say they only wanted to pet it.", "La mitad de mis pacientes dice que solo quería acariciarlo."),
 ("Heal your Pokémon before you need to.", "Cura a tus Pokémon antes de que haga falta."),
 ("Chansey does the hard part. I carry the bag.", "Chansey hace lo difícil. Yo cargo el maletín.")]),
"elder": ("Village Elder", "Anciano/a", [
 ("This was all trees. Then it was a field. Now it's you people.", "Todo esto eran árboles. Luego un campo. Ahora son ustedes."),
 ("My first partner was a Hoothoot. It's still louder than me.", "Mi primer compañero fue un Hoothoot. Todavía hace más ruido que yo."),
 ("The young ones run everywhere. They arrive at the same time as me.", "Los jóvenes corren a todas partes. Llegan a la vez que yo."),
 ("Sit a while. The road isn't going anywhere.", "Siéntate un rato. El camino no se va a ir.")]),
"kid": ("Kid", "Niño/a", [
 ("When I grow up I'm going to have six Snorlax!", "¡Cuando sea grande voy a tener seis Snorlax!"),
 ("I'm not lost. I'm exploring.", "No me perdí. Estoy explorando."),
 ("Is it true that Voltorb look like the balls? That's so mean.", "¿Es verdad que los Voltorb parecen Poké Balls? Qué maldad."),
 ("I traded my sandwich for a Caterpie. Best day ever.", "Cambié mi sándwich por un Caterpie. El mejor día de mi vida.")]),
"traveller": ("Traveler", "Viajero/a", [
 ("I left home to see the sea. I keep finding mountains.", "Salí de casa para ver el mar. Solo encuentro montañas."),
 ("Two villages back they were still talking about the thefts.", "Dos aldeas atrás todavía hablaban de los robos."),
 ("I sleep where the lanterns are. It hasn't failed me yet.", "Duermo donde hay faroles. Todavía no me ha fallado."),
 ("Write down where your bed is. Trust me.", "Anota dónde está tu cama. Hazme caso.")]),
"bard": ("Bard", "Bardo", [
 ("I had a song about a Jigglypuff. Nobody has heard the end.", "Tenía una canción sobre un Jigglypuff. Nadie ha oído el final."),
 ("What rhymes with Cofagrigus? I've got nothing.", "¿Qué rima con Cofagrigus? No se me ocurre nada."),
 ("Tell me something you did. I'll make it sound better.", "Cuéntame algo que hiciste. Yo hago que suene mejor."),
 ("The echo in the caves is my best audience.", "El eco de las cuevas es mi mejor público.")]),
"herbalist": ("Herbalist", "Herbolario/a", [
 ("The bitter ones work. That's how you know.", "Las amargas funcionan. Así se reconocen."),
 ("Oddish are not herbs. I have told people this.", "Los Oddish no son hierbas. Ya se lo he dicho a la gente."),
 ("Sweet berry bushes have thorns. Walk around them.", "Los arbustos de bayas dulces tienen espinas. Rodéalos."),
 ("Glow berries grow in caves. Light and lunch in one.", "Las bayas luminosas crecen en cuevas. Luz y almuerzo en uno.")]),
"postman": ("Mail Carrier", "Cartero/a", [
 ("Pelipper took half my route. The uphill half, thankfully.", "Pelipper se quedó con media ruta. Por suerte, la de subida."),
 ("Letters for everyone but me. That's the job.", "Cartas para todos menos para mí. Así es el trabajo."),
 ("You see who's away when the box fills up.", "Se sabe quién no está cuando el buzón se llena."),
 ("Rain, snow, one angry Granbull. It still gets there.", "Lluvia, nieve, un Granbull furioso. Igual llega.")]),
"blacksmith": ("Blacksmith", "Herrero/a", [
 ("Put a name on a good tool. You'll take better care of it.", "Ponle nombre a una buena herramienta. La cuidarás mejor."),
 ("Mending and patience. That's the whole trade.", "Reparación y paciencia. Ese es todo el oficio."),
 ("A Magcargo keeps the forge hot. It hates being thanked.", "Un Magcargo mantiene caliente la forja. No le gusta que le den las gracias."),
 ("Bring it to me before it breaks, not after.", "Tráemelo antes de que se rompa, no después.")]),
"monk": ("Monk", "Monje/Monja", [
 ("I came up here for silence. Then the Chimecho moved in.", "Vine aquí por el silencio. Luego llegaron los Chimecho."),
 ("Breathe in. Breathe out. Check your pockets.", "Inhala. Exhala. Revisa tus bolsillos."),
 ("A Medicham can hold still longer than I can. I've tried.", "Un Medicham aguanta quieto más que yo. Lo he intentado."),
 ("You don't have to win every battle to learn from it.", "No hace falta ganar una batalla para aprender de ella.")]),
"photographer": ("Photographer", "Fotógrafo/a", [
 ("Stand still. No, the Butterfree. You can move.", "No te muevas. No, tú sí. Le hablo al Butterfree."),
 ("The good light lasts five minutes. I'm usually eating.", "La buena luz dura cinco minutos. Yo casi siempre estoy comiendo."),
 ("I have forty pictures of a tail. Just the tail.", "Tengo cuarenta fotos de una cola. Solo la cola."),
 ("From up high everything looks calm.", "Desde lo alto todo parece tranquilo.")]),
"beekeeper": ("Beekeeper", "Apicultor/a", [
 ("Smoke under the hive and nobody gets stung.", "Humo debajo de la colmena y nadie sale picado."),
 ("Combee and bees share the flowers. People could learn.", "Combee y abejas comparten las flores. La gente podría aprender."),
 ("Honey cures poison. Tastes better than medicine, too.", "La miel cura el veneno. Y sabe mejor que la medicina."),
 ("I met a Vespiquen. I bowed. It seemed right.", "Conocí a una Vespiquen. Hice una reverencia. Me pareció lo correcto.")]),
"archaeologist": ("Archaeologist", "Arqueólogo/a", [
 ("Brush, don't dig. The past breaks easily.", "Usa el pincel, no la pala. El pasado se rompe fácil."),
 ("Suspicious sand is only suspicious until you brush it.", "La arena sospechosa lo es hasta que la cepillas."),
 ("I found a fossil and a sandwich. Both very old.", "Encontré un fósil y un sándwich. Los dos muy viejos."),
 ("Somebody drew Unown on these walls. Or they drew themselves.", "Alguien dibujó Unown en estos muros. O se dibujaron solos.")]),
"explorer": ("Explorer", "Explorador/a", [
 ("The map ends there. That's the good part.", "El mapa termina ahí. Esa es la mejor parte."),
 ("Three torches left. I've gone home with less.", "Me quedan tres antorchas. He vuelto a casa con menos."),
 ("If a cave has Zubat, it has a ceiling. Look up.", "Si una cueva tiene Zubat, tiene techo. Mira arriba."),
 ("Mark your turns. Always the same side.", "Marca las vueltas. Siempre del mismo lado.")]),
"florist": ("Florist", "Florista", [
 ("Bone meal and a little talking. They grow either way.", "Harina de hueso y un poco de charla. Crecen igual."),
 ("That one is a Sunflora. I only noticed when it paid.", "Esa es una Sunflora. Me di cuenta cuando se despidió."),
 ("Tall flowers can be copied with bone meal. Try it.", "Las flores altas se duplican con harina de hueso. Pruébalo."),
 ("Somebody ordered black roses. I didn't ask.", "Alguien pidió rosas negras. No pregunté.")]),
"storekeeper": ("Storekeeper", "Tendero/a", [
 ("Everybody wants rope the day after they needed it.", "Todos quieren cuerda el día después de necesitarla."),
 ("I count the shelves twice. The Meowth counts them once.", "Yo cuento los estantes dos veces. El Meowth, una."),
 ("Torches first, then food, then everything else.", "Primero antorchas, luego comida, luego lo demás."),
 ("I'm only minding the place. Look around.", "Solo cuido el lugar. Mira con calma.")]),
"rancher": ("Rancher", "Ranchero/a", [
 ("The Mareep are restless. Storm coming, or a shearing.", "Los Mareep están inquietos. O viene tormenta o toca esquilar."),
 ("A Tauros doesn't stop because you ask nicely.", "Un Tauros no se detiene porque se lo pidas bien."),
 ("Close the gate behind you. Please. Every time.", "Cierra la puerta al salir. Por favor. Siempre."),
 ("They all have names. I only mix up the twins.", "Todos tienen nombre. Solo confundo a los gemelos.")]),
}
def fem(b):
    """'Granjero/a' -> ('Granjero', 'Granjera')"""
    if b.endswith("/a"): return b[:-2], (b[:-3] if b[-3] == "o" else b[:-2]) + "a"
    return tuple(b.split("/")) if "/" in b else (b, b)
for r, (a, b, rows) in F.items():
    m, w = fem(b)
    t("tcgshop.folk." + r, a, m); t("tcgshop.folk." + r + ".f", a, w); t("tcgshop.role.folk." + r, a, m)
    assert len(rows) == 4, r
    many("tcgshop.folk.line." + r, rows)
many("tcgshop.folk.tip", [
 ("Always carry a bed. Sleep, and the night is over.", "Lleva siempre una cama. Si duermes, la noche se acaba."),
 ("Water beats Fire, Fire beats Grass, Grass beats Water. Start there.", "Agua gana a Fuego, Fuego gana a Planta, Planta gana a Agua. Empieza por ahí."),
 ("Ground moves do nothing to anything that flies.", "Los ataques de Tierra no le hacen nada a lo que vuela."),
 ("Electric attacks don't touch Ground types. Remember it when it matters.", "Los ataques eléctricos no afectan al tipo Tierra. Que no se te olvide."),
 ("Weaken it before you throw the ball. Just not too much.", "Debilítalo antes de lanzar la Poké Ball. Pero sin pasarte."),
 ("A sleeping Pokémon is easier to catch than an angry one.", "Un Pokémon dormido es más fácil de atrapar que uno furioso."),
 ("Healing machines are free to use where you find one. Use them.", "Si encuentras una máquina curativa, úsala. Para eso está."),
 ("Some Pokémon only come out at night. Others, only near water.", "Algunos Pokémon solo salen de noche. Otros, solo cerca del agua."),
 ("Some only evolve when they trust you. Take them for a walk.", "Algunos solo evolucionan cuando confían en ti. Llévalos de paseo."),
 ("A shield stops arrows and bricks. Bricks, mostly, these days.", "Un escudo detiene flechas y ladrillos. Últimamente, sobre todo ladrillos."),
 ("Sneak up to an attacker and talk to them: they'll settle it with a Pokémon battle.", "Agáchate y habla con un atacante: aceptará resolverlo en una batalla Pokémon."),
 ("Knock out their trainer and their Pokémon go back too.", "Si vences al entrenador, sus Pokémon también se retiran."),
 ("The debt collector gives the money back if you beat him.", "Si vences al cobrador, recuperas tu dinero."),
 ("The one in the white coat throws poison. Drink milk.", "El de la bata blanca lanza veneno. Toma leche."),
 ("The big one slams the ground. Step back when he plants his feet.", "El grandote golpea el suelo. Aléjate cuando plante los pies."),
 ("When their boss blows the horn, they all get faster.", "Cuando su jefe toca el cuerno, todos se vuelven más rápidos."),
 ("The wholesaler sells whole buildings now. On paper. You unfold it and there it is.", "El mayorista ahora vende edificios enteros. En plano. Lo abres y listo."),
 ("Check the outline of a plan before you agree to it. Then sneak and use it again.", "Mira el contorno de un plano antes de aceptar. Luego agáchate y úsalo otra vez."),
 ("Some people move in once a building is finished. Good neighbors.", "Hay gente que se muda cuando un edificio está terminado. Buenos vecinos."),
 ("A motion sensor and an iron door. That's my whole security system.", "Un sensor de movimiento y una puerta de hierro. Ese es todo mi sistema de seguridad."),
 ("Monsters don't appear where there's light. Put up torches.", "Los monstruos no aparecen donde hay luz. Pon antorchas."),
 ("Creepers hate cats. Everyone should have a cat.", "Los creepers les temen a los gatos. Todos deberían tener un gato."),
 ("Dropped something in lava? Let it go. It already did.", "¿Se te cayó algo en la lava? Déjalo ir. Ya se fue."),
 ("Carry a bucket of water. It puts you out and it breaks your fall.", "Lleva un balde de agua. Te apaga y te amortigua la caída."),
 ("Villagers pay in emeralds for the oddest things. Paper, sticks, rotten flesh.", "Los aldeanos pagan esmeraldas por cosas raras. Papel, palos, carne podrida."),
 ("Fifteen bookshelves around an enchanting table. Not one more.", "Quince estanterías alrededor de la mesa de encantamientos. Ni una más."),
 ("A compass points to where you first woke up, not to your bed.", "La brújula apunta a donde apareciste por primera vez, no a tu cama."),
 ("Coal is for beginners. A bucket of lava burns much longer.", "El carbón es para empezar. Un balde de lava dura mucho más."),
 ("Don't sleep in the Nether. Please don't ask how I know.", "No duermas en el Nether. No preguntes cómo lo sé."),
 ("Endermen don't like being stared at. Look at their feet.", "A los enderman no les gusta que los miren. Mírales los pies."),
 ("A lightning rod is cheaper than a new roof.", "Un pararrayos es más barato que un techo nuevo."),
 ("Six different Pokémon beat six strong ones of the same type.", "Seis Pokémon distintos valen más que seis fuertes del mismo tipo."),
 ("Not every wild Pokémon wants a fight. Some just live there.", "No todo Pokémon salvaje quiere pelear. Algunos solo viven ahí."),
 ("If you hear music in the forest, don't follow it hungry.", "Si oyes música en el bosque, no la sigas con hambre."),
 ("Put your valuables in a chest before you go looking for trouble.", "Guarda lo valioso en un cofre antes de buscar problemas."),
 ("If you fall somewhere, your things wait there for a few minutes. Hurry.", "Si caes en algún lado, tus cosas esperan ahí unos minutos. Date prisa.")])
many("tcgshop.folk.line.gift", [("Here, I have more than I need.", "Ten, me sobra."), ("Take this for the road.", "Llévate esto para el camino."), ("It isn't much, but it's yours.", "No es mucho, pero es tuyo."), ("You look like you could use this.", "Creo que esto te va a servir.")])
many("tcgshop.folk.line.night", [("You're out late.", "Andas fuera muy tarde."), ("I heard something behind the barn. Probably a Murkrow. Probably.", "Oí algo detrás del granero. Seguro un Murkrow. Seguro."), ("Stay close to the light.", "No te alejes de la luz."), ("The Hoothoot say it's early. The Hoothoot are wrong.", "Los Hoothoot dicen que es temprano. Se equivocan."), ("At night the road belongs to someone else.", "De noche el camino es de otros.")])
many("tcgshop.folk.line.rain", [("The Lotad are having a better day than me.", "Los Lotad la están pasando mejor que yo."), ("I just washed these clothes.", "Acabo de lavar esta ropa."), ("At least the crops are happy.", "Al menos los cultivos están contentos."), ("If you see a Castform, tell it to change its mind.", "Si ves un Castform, dile que cambie de idea."), ("Don't stand under the tall tree if it thunders.", "Si truena, no te pares bajo el árbol alto.")])
many("tcgshop.folk.line.danger", [("Behind you!", "¡Detrás de ti!"), ("They're not from around here!", "¡Esos no son de aquí!"), ("Everyone inside!", "¡Todos adentro!"), ("Somebody stop them!", "¡Que alguien los detenga!")])
many("tcgshop.folk.line.shop", [("You're the one with the card shop, right? My cousin won't stop talking about it.", "Tú tienes la tienda de cartas, ¿no? En mi familia no hablan de otra cosa."), ("I don't collect cards. I just like the pictures.", "Yo no colecciono cartas. Solo me gustan los dibujos."), ("Watch your shop. There are people buying everything to sell it dearer.", "Cuida tu tienda. Hay gente que lo compra todo para revenderlo más caro."), ("I walked past your shop. Nice and bright.", "Pasé por tu tienda. Muy bien iluminada.")])
(H / "lang_fragments/zzzz_270.json").write_text(json.dumps({"en": en, "es": es, "remove": []}, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
print(len(en))
