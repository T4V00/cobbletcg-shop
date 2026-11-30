#!/usr/bin/env python3
"""1.2 texts, group D review fixes: pack spectators (too-far hint without the friends note when friends can't watch
from anywhere, packs torn counter, Box-Opening Gloves summary), tournaments (invite range on joining, matches at a
play table, AI winner: fee share refunded to the entrants). Code: pack/PackSpectators.java,
client/screen/PackSpectateScreen.java, social/Tournaments.java, social/Tournament.java.

Usage: python tools/gen_lang_13_fixd.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    "tcgshop.watch.too_far_plain": ("Estás muy lejos para mirar esta apertura.", "You're too far away to watch this opening."),
    "tcgshop.watch.tearing_n": ("%s está cortando los sobres (%s/%s)", "%s is tearing the packs (%s/%s)"),
    "tcgshop.watch.box": ("Lo mejor de una apertura de cajas con los Guantes abrecajas",
                          "Best pulls of a box opening with the Box-Opening Gloves"),
    "tcgshop.tour.too_far": ("Estás muy lejos del organizador para inscribirte (tiene que estar a menos de %s bloques).",
                             "You're too far from the host to join (you must be within %s blocks)."),
    "tcgshop.tour.at_table": ("Tu partida del torneo se juega en la mesa de juego que tienes al lado.",
                              "Your tournament match is played at the play table next to you."),
    "tcgshop.tour.ui.help": ("Organiza un torneo de JCC de 4 u 8 plazas: elige la dificultad y el premio (dinero o una carta de tu Carpeta General). "
                             "El premio queda guardado desde que lo creas. Los demás pagan una inscripción según el premio y la dificultad; "
                             "las plazas vacías se llenan con duelistas IA. Eliminación directa: el ganador se lleva el premio y tú recibes "
                             "el %s%% de las inscripciones. Si gana una IA, el premio vuelve a ti, pero esa parte de las inscripciones se les "
                             "devuelve a los jugadores. Si estás junto a una mesa de juego libre al pulsar Jugar, la partida se juega en ella. "
                             "Si se cancela antes de empezar, se devuelve todo.",
                             "Host a 4 or 8 seat TCG tournament: pick the difficulty and the prize (money or a card from your General Binder). "
                             "The prize is held from the moment you create it. Others pay an entry fee based on the prize and difficulty; "
                             "empty seats are filled with AI duelists. Single elimination: the winner takes the prize and you get %s%% of "
                             "the entry fees. If an AI wins, the prize comes back to you, but that share of the fees is refunded to the players. "
                             "Standing next to a free play table when you press Play plays the match there. Cancelled before the start = everything refunded."),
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
