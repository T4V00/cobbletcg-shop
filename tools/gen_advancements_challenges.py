#!/usr/bin/env python3
"""1.8.0 (Phase 4) PvE challenges + the weekly Challenger.

Writes, from one source of truth:
  - data/tcgshop/challenges/<id>.json   (8 gyms, Elite Four + Champion, Team Rocket raid, Fossil Week, rule challenges)
  - data/tcgshop/challenges/challengers.json   (the ladder of 10 challengers)
  - data/tcgshop/advancement/<id>.json  (granted by code with CardAdvancements.grant; same format as gen_advancements.py)
and, with --lang OUT_DIR, the en_us / es_es lang lines (OUT_DIR/en_us.txt, OUT_DIR/es_es.txt) to append to the
CRLF lang files by hand (the lang files are shared, so this script never rewrites them).

Deck slots list pool deck ids (data/tcgshop/ptcg_decks/<format>/<id>.json) tried in order; when none exists the
engine picks a deck by format and level (ChallengeRegistry.resolveDeck). Opponent names are original characters.

Usage: python tools/gen_advancements_challenges.py [--lang OUT_DIR]
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / "common/src/main/resources/data/tcgshop"
ADV = ROOT / "advancement"
CH = ROOT / "challenges"

# ---------------------------------------------------------------- gyms
# type, order, colour, leader (en name), trainer deck slots, leader deck slots, leader script, icon, es type name
# 1.8.0: every slot names a pool deck that exists in data/tcgshop/ptcg_decks/<format> (the selftest fails otherwise)
GYMS = [
    ("grass", 1, "#3FA34D", "Ivy", [["festival_lead", "teal_mask_ogerpon"]], [["hydrapple", "mega_venusaur", "venusaur"]], "festival_lead", "minecraft:oak_sapling", "Planta"),
    ("fire", 2, "#E0402A", "Cinder", [["talonflame_dusknoir", "charizard"]], [["ethans_typhlosion", "typhlosion", "charizard"]], "generic", "minecraft:blaze_powder", "Fuego"),
    ("water", 3, "#2E86DE", "Marina", [["greninja"]], [["greninja", "mega_sharpedo"]], "generic", "minecraft:heart_of_the_sea", "Agua"),
    ("lightning", 4, "#F5C542", "Volta", [["iron_hands"]], [["miraidon"]], "generic", "minecraft:lightning_rod", "Rayo"),
    ("psychic", 5, "#B04BC9", "Sable", [["gardevoir", "slowking"]], [["alakazam", "gardevoir"]], "alakazam", "minecraft:amethyst_shard", "Psíquico"),
    ("fighting", 6, "#B8622A", "Rocco", [["terapagos", "mega_lucario"]], [["mega_lucario", "lucario"]], "generic", "minecraft:iron_sword", "Lucha"),
    ("darkness", 7, "#2A2A3A", "Nyx", [["rockets_honchkrow", "honchkrow"]], [["zoroark", "ns_zoroark"]], "zoroark", "minecraft:wither_rose", "Oscuro"),
    ("metal", 8, "#8E99A8", "Ferris", [["archaludon"]], [["excadrill", "archaludon"]], "excadrill", "minecraft:iron_block", "Metálico"),
]
GYM_FEE = [1500, 2000, 2500, 3000, 4000, 5000, 6000, 7500]
GYM_MONEY = [6000, 8000, 10000, 12000, 15000, 18000, 22000, 26000]
GYM_POINTS = [6, 7, 8, 9, 11, 12, 14, 16]

# ---------------------------------------------------------------- the ladder
# id, name, sex, species, script, 3 deck slots, en epithet, es epithet
CHALLENGERS = [
    ("kael", "Kael", "m", "dragapult", "dragapult", [["dragapult", "dragapult_ex"], ["basic_box", "kangaskhan_box", "mega_kangaskhan"], ["slowking"]], "the Dragapult Master", "el Maestro Dragapult"),
    ("rina", "Rina", "f", "kangaskhan", "basic_box", [["basic_box", "kangaskhan_box", "mega_kangaskhan"], ["dragapult", "dragapult_ex"], ["zoroark", "ns_zoroark"]], "Queen of the Basic Box", "la Reina de la Caja Básica"),
    ("orin", "Orin", "m", "slowking", "slowking", [["slowking"], ["alakazam"], ["excadrill", "mega_excadrill"]], "the Seeker of Inspiration", "el Buscador de Inspiración"),
    ("vesper", "Vesper", "f", "zoroark", "zoroark", [["zoroark", "ns_zoroark"], ["dragapult", "dragapult_ex"], ["crustle", "crustle_stall"]], "the Night Joker", "la Bromista Nocturna"),
    ("juno", "Juno", "f", "alakazam", "alakazam", [["alakazam"], ["festival_lead", "dipplin"], ["basic_box", "kangaskhan_box"]], "the Powerful Hand", "la Mano Poderosa"),
    ("brask", "Brask", "m", "excadrill", "excadrill", [["excadrill", "mega_excadrill"], ["zoroark", "ns_zoroark"], ["hydrapple"]], "the Iron Driller", "el Perforador de Hierro"),
    ("selka", "Selka", "f", "crustle", "crustle", [["crustle", "crustle_stall"], ["slowking"], ["dragapult", "dragapult_ex"]], "the Unbreakable Wall", "el Muro Irrompible"),
    ("tamsin", "Tamsin", "f", "dipplin", "festival_lead", [["festival_lead", "dipplin"], ["excadrill", "mega_excadrill"], ["alakazam"]], "the Festival Lead", "la Reina del Festival"),
    ("corvin", "Corvin", "m", "hydrapple", "generic", [["hydrapple"], ["basic_box", "kangaskhan_box"], ["slowking"]], "the Orchard Titan", "el Titán del Huerto"),
    ("aurelia", "Aurelia", "f", "rayquaza", "generic", [["mega_rayquaza", "rayquaza"], ["dragapult", "dragapult_ex"], ["zoroark", "ns_zoroark"]], "the Sky Sovereign", "la Soberana del Cielo"),
]


def gyms():
    out = {}
    prev = None
    for i, (t, order, color, leader, tdecks, ldecks, script, icon, es_t) in enumerate(GYMS):
        cid = f"gym_{t}"
        out[cid] = {
            "type": "gym", "order": order, "format": "standard", "best_of": 1, "fee": GYM_FEE[i], "color": color, "icon": icon,
            "requires": [prev] if prev else [],
            "stages": [
                {"name": f"tcgshop.challenge.{cid}.trainer", "level": 1 if i < 4 else 2, "script": "generic", "decks": tdecks},
                {"name": f"tcgshop.challenge.{cid}.leader", "level": 2 if i < 4 else 3, "script": script, "decks": ldecks},
            ],
            "rewards": {"money": GYM_MONEY[i], "points": GYM_POINTS[i], "cosmetics": [f"sleeve:gym_{t}"],
                        "advancement": f"challenge_{cid}", "sealed": 0, "repeat_money": GYM_MONEY[i] // 4},
        }
        prev = cid
    return out


def others():
    return {
        "elite_four": {
            "type": "elite_four", "order": 1, "format": "standard", "best_of": 1, "fee": 20000, "color": "#4B2A7A", "icon": "minecraft:totem_of_undying",
            "requires": ["gym_metal"],
            "stages": [
                {"name": "tcgshop.challenge.elite_four.e1", "level": 3, "script": "slowking", "decks": [["slowking"]]},
                {"name": "tcgshop.challenge.elite_four.e2", "level": 3, "script": "crustle", "decks": [["crustle", "crustle_stall"]]},
                {"name": "tcgshop.challenge.elite_four.e3", "level": 3, "script": "basic_box", "decks": [["basic_box", "kangaskhan_box", "mega_kangaskhan"]]},
                {"name": "tcgshop.challenge.elite_four.e4", "level": 3, "script": "zoroark", "decks": [["zoroark", "ns_zoroark"]]},
                {"name": "tcgshop.challenge.elite_four.champion", "level": 4, "script": "dragapult", "decks": [["dragapult", "dragapult_ex"]]},
            ],
            "rewards": {"money": 80000, "points": 40, "cosmetics": ["playmat:elite_four", "binder_cover:champion"],
                        "advancement": "challenge_elite_four", "sealed": 1, "repeat_money": 15000},
        },
        "rocket_raid": {
            "type": "rocket", "order": 1, "format": "standard", "best_of": 1, "fee": 5000, "color": "#D62828", "icon": "minecraft:red_banner",
            "stages": [
                {"name": "tcgshop.challenge.rocket_raid.grunt", "level": 1, "script": "generic", "decks": [["rockets_honchkrow", "honchkrow"]]},
                {"name": "tcgshop.challenge.rocket_raid.admin", "level": 2, "script": "excadrill", "decks": [["excadrill", "mega_excadrill"]]},
                {"name": "tcgshop.challenge.rocket_raid.boss", "level": 3, "script": "generic", "decks": [["rockets_mewtwo", "rockets_honchkrow"]]},
            ],
            "rewards": {"money": 25000, "points": 15, "cosmetics": ["phone_frame:rocket", "sleeve:rocket"],
                        "advancement": "challenge_rocket_raid", "sealed": 0, "repeat_money": 5000},
        },
        "fossil_week": {
            "type": "fossil", "order": 1, "format": "retro", "best_of": 1, "fee": 3000, "color": "#A07840", "icon": "minecraft:bone_block",
            "rules": ["event_week:4:0"],
            "stages": [
                {"name": "tcgshop.challenge.fossil_week.digger", "level": 1, "script": "generic", "decks": [["retro_raindance", "raindance"]]},
                {"name": "tcgshop.challenge.fossil_week.keeper", "level": 2, "script": "generic", "decks": [["retro_haymaker", "haymaker"]]},
                {"name": "tcgshop.challenge.fossil_week.curator", "level": 3, "script": "generic", "decks": [["retro_archaludon_2025", "retro_terapagos_2025"]]},
            ],
            "rewards": {"money": 15000, "points": 10, "cosmetics": ["binder_cover:fossil", "playmat:fossil"],
                        "advancement": "challenge_fossil_week", "sealed": 0, "repeat_money": 4000},
        },
        "type_trial": {
            "type": "rule", "order": 1, "format": "standard", "best_of": 3, "fee": 4000, "color": "#F26B3A", "icon": "minecraft:fire_charge",
            "rules": ["type:fire"],
            "stages": [{"name": "tcgshop.challenge.type_trial.judge", "level": 2, "script": "generic",
                        "decks": [["dragapult", "dragapult_ex"], ["hydrapple"], ["basic_box", "kangaskhan_box"]]}],
            "rewards": {"money": 12000, "points": 10, "cosmetics": [], "advancement": "challenge_type_trial", "sealed": 0, "repeat_money": 3000},
        },
        "mono_cup": {
            "type": "rule", "order": 2, "format": "standard", "best_of": 1, "fee": 6000, "color": "#3A6FD8", "icon": "minecraft:white_dye",
            "rules": ["mono_type:water"],
            "stages": [
                {"name": "tcgshop.challenge.mono_cup.r1", "level": 2, "script": "generic", "decks": [["greninja"]]},
                {"name": "tcgshop.challenge.mono_cup.r2", "level": 2, "script": "alakazam", "decks": [["alakazam"]]},
                {"name": "tcgshop.challenge.mono_cup.final", "level": 3, "script": "excadrill", "decks": [["excadrill", "mega_excadrill"]]},
            ],
            "rewards": {"money": 20000, "points": 14, "cosmetics": ["sleeve:mono_cup"], "advancement": "challenge_mono_cup", "sealed": 0, "repeat_money": 5000},
        },
        "retro_rumble": {
            "type": "rule", "order": 3, "format": "retro", "best_of": 3, "fee": 5000, "color": "#6E8C94", "icon": "minecraft:clock",
            "stages": [{"name": "tcgshop.challenge.retro_rumble.veteran", "level": 3, "script": "generic",
                        "decks": [["retro_haymaker"], ["retro_raindance"], ["retro_charizard_2025", "retro_gardevoir_2025"]]}],
            "rewards": {"money": 18000, "points": 12, "cosmetics": ["playmat:retro"], "advancement": "challenge_retro_rumble", "sealed": 0, "repeat_money": 4000},
        },
        "glc_gauntlet": {
            "type": "rule", "order": 4, "format": "glc", "best_of": 1, "fee": 5000, "color": "#1F7A70", "icon": "minecraft:book",
            "stages": [
                {"name": "tcgshop.challenge.glc_gauntlet.r1", "level": 2, "script": "generic", "decks": [["glc_fighting"], ["glc_fire"], ["glc_lightning"]]},
                {"name": "tcgshop.challenge.glc_gauntlet.r2", "level": 3, "script": "generic", "decks": [["glc_water"], ["glc_psychic"], ["glc_grass"]]},
            ],
            "rewards": {"money": 16000, "points": 12, "cosmetics": ["phone_frame:glc"], "advancement": "challenge_glc_gauntlet", "sealed": 0, "repeat_money": 4000},
        },
        "expanded_trial": {
            "type": "rule", "order": 5, "format": "expanded", "best_of": 3, "fee": 8000, "color": "#1F4E9C", "icon": "minecraft:bookshelf",
            "stages": [{"name": "tcgshop.challenge.expanded_trial.master", "level": 3, "script": "generic",
                        "decks": [["exp_regidrago", "regidrago"], ["exp_snorlax_stall", "snorlax_stall"], ["exp_lugia_archeops", "lugia_archeops"]]}],
            "rewards": {"money": 24000, "points": 16, "cosmetics": ["sleeve:expanded"], "advancement": "challenge_expanded_trial", "sealed": 0, "repeat_money": 6000},
        },
    }


def ladder():
    return {
        "format": "standard", "level": 4, "fee": 15000, "week_offset": 0,
        "rewards": {"money": 60000, "points": 40, "sealed_sets": ["ani30", "mfb"], "cosmetics": ["sleeve:challenger"],
                    "advancement": "challenger_ribbon", "ladder_advancement": "challenger_ladder",
                    "ladder_cosmetics": ["phone_frame:challenger_ladder"]},
        "challengers": [{"id": cid, "name": name, "sex": sex, "species": sp, "script": script,
                         "decks": decks, "cosmetic": f"playmat:ch_{cid}"}
                        for cid, name, sex, sp, script, decks, _en, _es in CHALLENGERS],
    }


# ---------------------------------------------------------------- advancements: id, parent, icon, frame, en title, en desc, es title, es desc
def advs():
    out = []
    prev = "duel_house_win"
    for i, (t, order, color, leader, *_rest) in enumerate(GYMS):
        icon, es_t = _rest[-2], _rest[-1]
        en_t = t.capitalize()
        out.append((f"challenge_gym_{t}", prev, icon, "goal" if i == 7 else "task",
                    f"{en_t} Badge", f"Beat Leader {leader} at the {en_t} Gym challenge",
                    f"Medalla {es_t}", f"Vence a la Líder {leader} en el desafío del Gimnasio {es_t}" if leader in ("Ivy", "Marina", "Volta", "Sable", "Nyx")
                    else f"Vence al Líder {leader} en el desafío del Gimnasio {es_t}"))
        prev = f"challenge_gym_{t}"
    out += [
        ("challenge_elite_four", "challenge_gym_metal", "minecraft:totem_of_undying", "challenge", "Hall of Fame",
         "Beat the Elite Four and the Champion in one run", "Salón de la Fama", "Vence al Alto Mando y a la Campeona en una sola racha"),
        ("challenge_rocket_raid", "duel_house_win", "minecraft:red_banner", "goal", "Raid Repelled",
         "Stop the Team Rocket raid: grunt, admin and boss", "Asalto repelido", "Detén el asalto del Team Rocket: recluta, comandante y jefe"),
        ("challenge_fossil_week", "duel_house_win", "minecraft:bone_block", "goal", "Living Fossil",
         "Clear the Fossil Week challenge (open one week in four)", "Fósil viviente", "Supera el desafío de la Semana Fósil (abierto una semana de cada cuatro)"),
        ("challenge_type_trial", "duel_house_win", "minecraft:fire_charge", "task", "Trial by Fire",
         "Win the Type Trial with a deck that runs Fire Energy", "Prueba de fuego", "Gana la Prueba de Tipo con un mazo que use Energía Fuego"),
        ("challenge_mono_cup", "challenge_type_trial", "minecraft:white_dye", "goal", "One Type to Rule",
         "Win the Mono Cup with a Water-only deck", "Un solo tipo", "Gana la Copa Monotipo con un mazo solo de Agua"),
        ("challenge_retro_rumble", "duel_house_win", "minecraft:clock", "task", "Old School",
         "Win the Retro Rumble with a Retro-legal deck", "De la vieja escuela", "Gana el Combate Retro con un mazo legal en Retro"),
        ("challenge_glc_gauntlet", "duel_house_win", "minecraft:book", "task", "Singleton Spirit",
         "Clear the GLC Gauntlet", "Espíritu singleton", "Supera el Desafío GLC"),
        ("challenge_expanded_trial", "duel_house_win", "minecraft:bookshelf", "task", "Expanded Horizons",
         "Win the Expanded Trial", "Horizontes ampliados", "Gana la Prueba Expandida"),
        ("challenger_ribbon", "duelist_win", "minecraft:nether_star", "challenge", "Challenger Ribbon",
         "Beat the weekly Challenger in a best-of-3", "Cinta del Retador", "Vence al Retador de la semana al mejor de 3"),
        ("challenger_ladder", "challenger_ribbon", "minecraft:dragon_egg", "challenge", "Top of the Ladder",
         "Beat all 10 challengers of the ladder", "Cima de la escalera", "Vence a los 10 retadores de la escalera"),
    ]
    return out


# ---------------------------------------------------------------- lang
def lang():
    en, es = {}, {}

    def k(key, e, s):
        en[key] = e
        es[key] = s

    k("entity.tcgshop.challenger", "Challenger", "Retador")
    k("tcgshop.role.challenger.trader", "Challenger", "Retador")
    k("tcgshop.league.tab.challenges", "Challenges", "Desafíos")
    k("tcgshop.msg.sender.challenges", "League Challenges", "Desafíos de la Liga")
    # cosmetics (kinds, generic texts and names)
    k("tcgshop.cos.granted", "New %s: %s", "Nuevo %s: %s")
    k("tcgshop.cos.kind.coin", "coin", "moneda")
    k("tcgshop.cos.kind.board", "background", "fondo")
    k("tcgshop.cos.kind.sleeve", "sleeve", "funda")
    k("tcgshop.cos.kind.playmat", "playmat", "tapete")
    k("tcgshop.cos.kind.binder_cover", "binder cover", "portada de carpeta")
    k("tcgshop.cos.kind.phone_frame", "phone frame", "marco de teléfono")
    k("tcgshop.cos.rule.challenge", "Clear a challenge", "Supera un desafío")
    k("tcgshop.cos.rule.pass", "Duel pass reward", "Recompensa del pase de duelo")
    names = {
        "sleeve.classic": ("Classic Sleeves", "Fundas clásicas"), "playmat.classic": ("Classic Playmat", "Tapete clásico"),
        "binder_cover.classic": ("Classic Cover", "Portada clásica"), "phone_frame.classic": ("Classic Frame", "Marco clásico"),
        "playmat.elite_four": ("Elite Four Playmat", "Tapete del Alto Mando"), "binder_cover.champion": ("Champion's Cover", "Portada de Campeón"),
        "phone_frame.rocket": ("Rocket Frame", "Marco Rocket"), "sleeve.rocket": ("Rocket Sleeves", "Fundas Rocket"),
        "binder_cover.fossil": ("Amber Cover", "Portada de Ámbar"), "playmat.fossil": ("Dig Site Playmat", "Tapete de Excavación"),
        "sleeve.mono_cup": ("Mono Cup Sleeves", "Fundas Copa Monotipo"), "playmat.retro": ("Retro Playmat", "Tapete Retro"),
        "phone_frame.glc": ("GLC Frame", "Marco GLC"), "sleeve.expanded": ("Expanded Sleeves", "Fundas Expandido"),
        "sleeve.challenger": ("Challenger Ribbon Sleeves", "Fundas Cinta del Retador"), "phone_frame.challenger_ladder": ("Ladder Crown Frame", "Marco Corona de la Escalera"),
        "sleeve.pass_bronze": ("Bronze Pass Sleeves", "Fundas Pase Bronce"), "playmat.pass_silver": ("Silver Pass Playmat", "Tapete Pase Plata"),
        "binder_cover.pass_gold": ("Gold Pass Cover", "Portada Pase Oro"), "phone_frame.pass_platinum": ("Platinum Pass Frame", "Marco Pase Platino"),
        "sleeve.pass_master": ("Master Pass Sleeves", "Fundas Pase Maestro"),
    }
    for t, *_r in GYMS:
        es_t = _r[-1]
        names[f"sleeve.gym_{t}"] = (f"{t.capitalize()} Badge Sleeves", f"Fundas Medalla {es_t}")
    for cid, name, *_r in CHALLENGERS:
        names[f"playmat.ch_{cid}"] = (f"{name}'s Playmat", f"Tapete de {name}")
    for key, (e, s) in names.items():
        k(f"tcgshop.cos.{key}", e, s)
    # challenge names, descriptions and opponents
    for i, (t, order, color, leader, *_r) in enumerate(GYMS):
        es_t = _r[-1]
        fem = leader in ("Ivy", "Marina", "Volta", "Sable", "Nyx")
        k(f"tcgshop.challenge.gym_{t}.name", f"{t.capitalize()} Gym", f"Gimnasio {es_t}")
        k(f"tcgshop.challenge.gym_{t}.desc", f"Badge {i + 1} of 8: a gym trainer, then Leader {leader}.",
          f"Medalla {i + 1} de 8: un entrenador del gimnasio y luego {'la Líder' if fem else 'el Líder'} {leader}.")
        k(f"tcgshop.challenge.gym_{t}.trainer", f"{t.capitalize()} Gym Trainer", f"Entrenador del Gimnasio {es_t}")
        k(f"tcgshop.challenge.gym_{t}.leader", f"Leader {leader}", f"Líder {leader}")
    for key, (e, s) in {
        "elite_four.name": ("Elite Four + Champion", "Alto Mando + Campeona"),
        "elite_four.desc": ("Five matches in a row; one loss ends the run.", "Cinco duelos seguidos; una derrota termina la racha."),
        "elite_four.e1": ("Elite Mira", "Alto Mando Mira"), "elite_four.e2": ("Elite Garrick", "Alto Mando Garrick"),
        "elite_four.e3": ("Elite Ondine", "Alto Mando Ondine"), "elite_four.e4": ("Elite Draven", "Alto Mando Draven"),
        "elite_four.champion": ("Champion Solene", "Campeona Solene"),
        "rocket_raid.name": ("Team Rocket Raid", "Asalto del Team Rocket"),
        "rocket_raid.desc": ("A grunt, an admin and the boss want your binder.", "Un recluta, un comandante y el jefe quieren tu carpeta."),
        "rocket_raid.grunt": ("Rocket Grunt", "Recluta Rocket"), "rocket_raid.admin": ("Rocket Admin Vex", "Comandante Rocket Vex"),
        "rocket_raid.boss": ("Rocket Boss", "Jefe Rocket"),
        "fossil_week.name": ("Fossil Week", "Semana Fósil"),
        "fossil_week.desc": ("Retro decks from the dig site. Open one week in four.", "Mazos retro del yacimiento. Abierto una semana de cada cuatro."),
        "fossil_week.digger": ("Digger Pell", "Excavador Pell"), "fossil_week.keeper": ("Amber Keeper Oda", "Guardiana del Ámbar Oda"),
        "fossil_week.curator": ("Curator Basalt", "Conservador Basalt"),
        "type_trial.name": ("Type Trial: Fire", "Prueba de Tipo: Fuego"),
        "type_trial.desc": ("Best of 3. Wins only count with Fire Energy in your deck.", "Al mejor de 3. Solo cuentan las victorias con Energía Fuego en tu mazo."),
        "type_trial.judge": ("Trial Judge Ember", "Jueza Ember"),
        "mono_cup.name": ("Mono Cup: Water", "Copa Monotipo: Agua"),
        "mono_cup.desc": ("Three rounds. Your deck may only run Water (and Colorless) Energy.", "Tres rondas. Tu mazo solo puede usar Energía Agua (e Incolora)."),
        "mono_cup.r1": ("Cup Round 1", "Ronda 1 de la Copa"), "mono_cup.r2": ("Cup Round 2", "Ronda 2 de la Copa"), "mono_cup.final": ("Cup Final", "Final de la Copa"),
        "retro_rumble.name": ("Retro Rumble", "Combate Retro"),
        "retro_rumble.desc": ("Best of 3 in the Retro format against a veteran.", "Al mejor de 3 en formato Retro contra un veterano."),
        "retro_rumble.veteran": ("Veteran Hollis", "Veterano Hollis"),
        "glc_gauntlet.name": ("GLC Gauntlet", "Desafío GLC"),
        "glc_gauntlet.desc": ("Two rounds of Gym Leader Challenge: singleton, one type, no Rule Box.", "Dos rondas de Gym Leader Challenge: una copia, un tipo, sin Regla."),
        "glc_gauntlet.r1": ("GLC Round 1", "Ronda GLC 1"), "glc_gauntlet.r2": ("GLC Round 2", "Ronda GLC 2"),
        "expanded_trial.name": ("Expanded Trial", "Prueba Expandida"),
        "expanded_trial.desc": ("Best of 3 in Expanded against three classic decks.", "Al mejor de 3 en Expandido contra tres mazos clásicos."),
        "expanded_trial.master": ("Expanded Master Quill", "Maestro Expandido Quill"),
        "challenger.name": ("Challenger %s", "Retador %s"),
        "opponent": ("Challenger", "Rival"),
    }.items():
        k(f"tcgshop.challenge.{key}", e, s)
    for t, es_t in [("grass", "Planta"), ("fire", "Fuego"), ("water", "Agua"), ("lightning", "Rayo"), ("psychic", "Psíquico"),
                    ("fighting", "Lucha"), ("darkness", "Oscuro"), ("metal", "Metálico"), ("dragon", "Dragón"), ("colorless", "Incoloro"), ("fairy", "Hada")]:
        k(f"tcgshop.challenge.type.{t}", t.capitalize(), es_t)
    # run messages
    for key, (e, s) in {
        "started": ("Challenge started: %s (fee %s).", "Desafío iniciado: %s (cuota %s)."),
        "game": ("Stage %s/%s, game %s against %s (score %s-%s).", "Fase %s/%s, partida %s contra %s (marcador %s-%s)."),
        "score": ("Score %s-%s (best of %s). Next game soon.", "Marcador %s-%s (al mejor de %s). La siguiente partida empieza pronto."),
        "stage_won": ("Stage %s of %s cleared! Next: %s.", "¡Fase %s de %s superada! Siguiente: %s."),
        "failed": ("Challenge lost: %s. Try again with a new run.", "Desafío perdido: %s. Vuelve a intentarlo con una nueva racha."),
        "cleared": ("Challenge cleared: %s!", "¡Desafío superado: %s!"),
        "rewards": ("Rewards: %s", "Recompensas: %s"),
        "reward.points": ("+%s League points", "+%s puntos de Liga"),
        "no_repeat": ("Cleared again. Repeat rewards are paid once a week.", "Superado otra vez. Las recompensas repetidas se pagan una vez por semana."),
        "replay": ("Draw or aborted game: it will be replayed.", "Empate o partida anulada: se volverá a jugar."),
        "refunded": ("The first game could not start: your fee was refunded.", "La primera partida no pudo empezar: se te devolvió la cuota."),
        "paused": ("Your challenge is waiting.", "Tu desafío está en pausa."),
        "next_button": ("Next game", "Siguiente partida"),
        "next_hint": ("Start the next game of your challenge now", "Empieza ya la siguiente partida de tu desafío"),
        "waiting_table": ("Your last match is still closing; the next game starts in a moment.", "Tu última partida aún se está cerrando; la siguiente empieza en un momento."),
        "playing": ("A game of your challenge is being played.", "Se está jugando una partida de tu desafío."),
        "no_run": ("You have no challenge in progress.", "No tienes ningún desafío en curso."),
        "abandoned": ("Challenge abandoned (the fee is not refunded).", "Desafío abandonado (la cuota no se devuelve)."),
        "gone": ("That challenge no longer exists; the run was closed.", "Ese desafío ya no existe; la racha se cerró."),
        "unknown": ("Unknown challenge.", "Desafío desconocido."),
        "find_challenger": ("The Challenger must be found in the world.", "Al Retador hay que encontrarlo por el mundo."),
        "rule_type": ("That win does not count: your deck had no %s Energy. The game will be replayed.", "Esa victoria no cuenta: tu mazo no tenía Energía %s. La partida se repetirá."),
        "rule_mono": ("That win does not count: your deck must only run %s Energy. The game will be replayed.", "Esa victoria no cuenta: tu mazo solo puede usar Energía %s. La partida se repetirá."),
        "msg.cleared": ("You cleared %s. Well played!", "Has superado %s. ¡Bien jugado!"),
        "msg.failed": ("You lost the run of %s. The fee stays with the League.", "Perdiste la racha de %s. La cuota se queda en la Liga."),
        "why.locked": ("Locked", "Bloqueado"),
        "why.closed": ("Not this week", "No esta semana"),
        "why.run": ("You already have a challenge in progress.", "Ya tienes un desafío en curso."),
        "why.busy": ("You are already in a match.", "Ya estás en una partida."),
        "why.no_bank": ("Challenges need CobbleDollars.", "Los desafíos necesitan CobbleDollars."),
        "why.money": ("You need %s for the entry fee.", "Necesitas %s para la cuota de entrada."),
    }.items():
        k(f"tcgshop.challenge.{key}", e, s)
    # League tab
    for key, (e, s) in {
        "challenger": ("This week: %s, %s", "Esta semana: %s, %s"),
        "no_challenger": ("No Challenger this week.", "No hay Retador esta semana."),
        "streak": ("Streak %s (best %s) · ladder %s/%s", "Racha %s (mejor %s) · escalera %s/%s"),
        "beaten_week": ("You beat this week's Challenger. A new one comes next week.", "Venciste al Retador de esta semana. La semana que viene llega otro."),
        "find": ("Find him in the world · fee %s · prize %s", "Encuéntralo por el mundo · cuota %s · premio %s"),
        "run": ("In progress: %s", "En curso: %s"),
        "run_score": ("Stage %s/%s · %s-%s (Bo%s) · vs %s", "Fase %s/%s · %s-%s (Bo%s) · vs %s"),
        "continue": ("Continue", "Continuar"), "playing": ("Playing", "Jugando"), "abandon": ("Abandon", "Abandonar"),
        "start": ("Start", "Empezar"), "empty": ("No challenges loaded.", "No hay desafíos cargados."),
        "info": ("%s · %s · %s stages · Bo%s · fee %s", "%s · %s · %s fases · Bo%s · cuota %s"),
        "reward": ("Reward: %s, +%s pts %s", "Premio: %s, +%s pts %s"),
        "reward_repeat": ("Repeat reward: %s (once a week)", "Premio repetido: %s (una vez por semana)"),
        "type.gym": ("Gym", "Gimnasio"), "type.elite_four": ("Elite Four", "Alto Mando"), "type.rocket": ("Raid", "Asalto"),
        "type.fossil": ("Event", "Evento"), "type.rule": ("Special rules", "Reglas especiales"), "type.challenger": ("Challenger", "Retador"),
        "format.standard": ("Standard", "Estándar"), "format.expanded": ("Expanded", "Expandido"), "format.unlimited": ("Unlimited", "Ilimitado"),
        "format.glc": ("GLC", "GLC"), "format.retro": ("Retro", "Retro"),
    }.items():
        k(f"tcgshop.challenges.{key}", e, s)
    # the Challenger NPC
    for cid, name, sex, sp, script, decks, ep_en, ep_es in CHALLENGERS:
        k(f"tcgshop.challenger.{cid}.epithet", ep_en, ep_es)
    for key, (e, s) in {
        "arrived": ("A Challenger has appeared nearby: %s!", "¡Un Retador ha aparecido cerca: %s!"),
        "header": ("%s, %s, challenges you!", "¡%s, %s, te desafía!"),
        "terms": ("Best of %s against top decks at Challenger level. Entry fee: %s.", "Al mejor de %s contra mazos top a nivel Retador. Cuota de entrada: %s."),
        "prize": ("Win: %s, +%s League points, a sealed theme deck and %s.", "Si ganas: %s, +%s puntos de Liga, un mazo temático sellado y %s."),
        "streak": ("Your Challenger streak: %s (best %s).", "Tu racha de Retador: %s (mejor %s)."),
        "accept": ("Accept", "Aceptar"), "decline": ("Decline", "Rechazar"),
        "none": ("No Challenger is waiting for your answer.", "Ningún Retador espera tu respuesta."),
        "already": ("You already beat this week's Challenger.", "Ya venciste al Retador de esta semana."),
        "cmd.failed": ("No spot for the Challenger here (or one is already nearby).", "No hay sitio para el Retador aquí (o ya hay uno cerca)."),
        "cmd.spawned": ("%s has appeared.", "%s ha aparecido."),
    }.items():
        k(f"tcgshop.challenger.{key}", e, s)
    lines = {
        "arrive": [("Word is the best duelists come through here.", "Dicen que por aquí pasan los mejores duelistas."),
                   ("I travel the ladder. Who wants to climb it?", "Recorro la escalera. ¿Quién quiere subirla?"),
                   ("One week, one town, one challenge.", "Una semana, un pueblo, un desafío.")],
        "greet": [("You look like you carry a deck.", "Pareces llevar un mazo encima."),
                  ("Care for a real match?", "¿Te apetece un duelo de verdad?"),
                  ("Best of three. No excuses.", "Al mejor de tres. Sin excusas.")],
        "offer": [("Three games, three of my best decks.", "Tres partidas, tres de mis mejores mazos."),
                  ("Pay the fee and show me your list.", "Paga la cuota y enséñame tu lista."),
                  ("Beat me twice and the ribbon is yours.", "Gáname dos veces y la cinta es tuya.")],
        "accept": [("Shuffle up.", "Baraja."), ("Let's see what you've got.", "Veamos de qué eres capaz."),
                   ("Good luck. You'll need it.", "Suerte. La vas a necesitar.")],
        "decline": [("Come back when you're ready.", "Vuelve cuando estés listo."), ("Maybe next time.", "Quizá la próxima vez.")],
        "won": [("Good games. Study the matchup.", "Buenas partidas. Estudia el enfrentamiento."),
                ("The ladder is steep.", "La escalera es empinada."), ("Close, but not this week.", "Cerca, pero no esta semana.")],
        "lost": [("Well played. You earned it.", "Bien jugado. Te lo has ganado."),
                 ("I'll remember that list.", "Recordaré esa lista."), ("Take the ribbon, champ.", "Llévate la cinta, campeón.")],
        "beaten": [("You already beat me this week.", "Ya me ganaste esta semana."),
                   ("Next week someone tougher comes.", "La semana que viene viene alguien más duro.")],
        "leave": [("My week here is over.", "Mi semana aquí ha terminado."), ("On to the next town.", "Al siguiente pueblo.")],
    }
    for cat, ls in lines.items():
        for i, (e, s) in enumerate(ls):
            k(f"tcgshop.challenger.line.{cat}.{i}", e, s)
    for aid, _p, _i, _f, te, de, ts, ds in advs():
        k(f"advancement.tcgshop.{aid}.title", te, ts)
        k(f"advancement.tcgshop.{aid}.desc", de, ds)
    return en, es


def dump(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")


def main():
    CH.mkdir(parents=True, exist_ok=True)
    ADV.mkdir(parents=True, exist_ok=True)
    defs = {**gyms(), **others()}
    for cid, d in defs.items():
        dump(CH / f"{cid}.json", d)
    dump(CH / "challengers.json", ladder())
    for aid, parent, icon, frame, *_t in advs():
        dump(ADV / f"{aid}.json", {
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
        })
    print(len(defs), "challenges,", len(CHALLENGERS), "challengers,", len(advs()), "advancements")
    if "--lang" in sys.argv:
        out = Path(sys.argv[sys.argv.index("--lang") + 1])
        out.mkdir(parents=True, exist_ok=True)
        en, es = lang()
        for name, d in (("en_us", en), ("es_es", es)):
            lines = [f"  {json.dumps(k2, ensure_ascii=False)}: {json.dumps(v, ensure_ascii=False)}" for k2, v in d.items()]
            (out / f"{name}.txt").write_text(",\r\n".join(lines), encoding="utf-8", newline="")
        print(len(en), "lang keys ->", out)


if __name__ == "__main__":
    main()
