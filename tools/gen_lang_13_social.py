#!/usr/bin/env python3
"""1.2 texts, group D "phone and social": pack-opening spectators (chat Watch button, read-only view, opt-out option)
and phone tournaments (Tournaments app, chat invitations, matches, payouts and refunds).
Code: pack/PackSpectators.java, client/screen/PackSpectateScreen.java, client/options/ModOptionsScreen.java,
social/Tournaments.java, client/phone/TournamentApp.java, client/screen/PhoneScreen.java.

Usage: python tools/gen_lang_13_social.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    # ------------------------------------------------------------------ spectators
    "tcgshop.watch.notice": ("✦ %s está abriendo %s sobres.", "✦ %s is opening %s packs."),
    "tcgshop.watch.button": ("[Ver en vivo]", "[Watch]"),
    "tcgshop.watch.button_hint": ("Mira cómo %s abre sus sobres (solo mirar).", "Watch %s open their packs (view only)."),
    "tcgshop.watch.title": ("Mirando a %s", "Watching %s"),
    "tcgshop.watch.readonly": ("Solo mirar: las cartas son de quien abre los sobres.", "View only: the cards belong to whoever is opening."),
    "tcgshop.watch.live": ("EN VIVO", "LIVE"),
    "tcgshop.watch.stop": ("Dejar de mirar", "Stop watching"),
    "tcgshop.watch.waiting": ("Esperando a que %s prepare sus sobres…", "Waiting for %s to get their packs ready…"),
    "tcgshop.watch.tearing": ("%s está cortando los sobres", "%s is tearing the packs"),
    "tcgshop.watch.ruined": ("Sobre mal cortado: carta destruida", "Badly cut pack: card destroyed"),
    "tcgshop.watch.summary": ("Lo que sacó %s", "What %s pulled"),
    "tcgshop.watch.ended": ("%s terminó de abrir sobres", "%s finished opening packs"),
    "tcgshop.watch.end.done": ("La apertura terminó.", "The opening is over."),
    "tcgshop.watch.end.refused": ("Ahora prefiere abrir sus sobres sin público.", "They now prefer to open their packs without an audience."),
    "tcgshop.watch.end.left": ("Se desconectó.", "They disconnected."),
    "tcgshop.watch.off": ("Mirar aperturas está desactivado en este servidor.", "Watching pack openings is turned off on this server."),
    "tcgshop.watch.not_opening": ("Esa persona no está abriendo sobres ahora.", "That player is not opening packs right now."),
    "tcgshop.watch.self": ("No puedes mirarte a ti mismo.", "You can't watch yourself."),
    "tcgshop.watch.refused": ("Esa persona no permite que la miren abrir sobres.", "That player doesn't allow others to watch their openings."),
    "tcgshop.watch.too_far": ("Estás muy lejos para mirar (los amigos pueden mirar desde cualquier lugar).",
                              "You're too far away to watch (friends can watch from anywhere)."),
    "tcgshop.watch.full": ("Ya hay demasiada gente mirando esta apertura.", "Too many players are already watching this opening."),
    "tcgshop.watch.someone": ("%s te está mirando abrir sobres", "%s is watching you open packs"),
    "tcgshop.settings.allow_watch": ("Dejar que me miren abrir sobres", "Let others watch my openings"),
    "tcgshop.settings.allow_watch.tip": ("Si está activado, los jugadores cercanos y tus amigos reciben un aviso para ver tus aperturas en vivo "
                                         "(solo mirar, nunca reciben cartas).",
                                         "When on, nearby players and your friends get a notice to watch your openings live "
                                         "(view only, they never get any card)."),
    # ------------------------------------------------------------------ tournaments: app name, difficulty, states
    "tcgshop.phone.tourney": ("Torneos", "Tournaments"),
    "tcgshop.tour.title": ("Torneos", "Tournaments"),
    "tcgshop.tour.diff.easy": ("Fácil", "Easy"),
    "tcgshop.tour.diff.medium": ("Media", "Medium"),
    "tcgshop.tour.diff.hard": ("Difícil", "Hard"),
    "tcgshop.tour.state.open": ("Inscripción", "Open"),
    "tcgshop.tour.state.running": ("En juego", "Running"),
    "tcgshop.tour.state.finished": ("Terminado", "Finished"),
    "tcgshop.tour.state.cancelled": ("Cancelado", "Cancelled"),
    "tcgshop.tour.why.restart": ("El servidor se reinició: se devolvió todo.", "The server restarted: everything was refunded."),
    "tcgshop.tour.why.host_left": ("El organizador se desconectó antes de empezar.", "The host disconnected before the start."),
    "tcgshop.tour.why.host_cancel": ("El organizador lo canceló.", "The host cancelled it."),
    # ------------------------------------------------------------------ tournaments: chat
    "tcgshop.tour.off": ("Los torneos están desactivados en este servidor.", "Tournaments are turned off on this server."),
    "tcgshop.tour.already_in": ("Ya estás en un torneo.", "You're already in a tournament."),
    "tcgshop.tour.too_many": ("Ya hay demasiados torneos activos en el servidor. Prueba más tarde.",
                              "There are too many active tournaments on the server. Try again later."),
    "tcgshop.tour.no_card": ("No tienes esa carta en tu Carpeta General.", "You don't have that card in your General Binder."),
    "tcgshop.tour.card_too_cheap": ("La carta del premio debe valer al menos %s.", "The prize card must be worth at least %s."),
    "tcgshop.tour.prize_range": ("El premio en dinero debe estar entre %s y %s.", "The money prize must be between %s and %s."),
    "tcgshop.tour.created": ("¡Torneo creado! Dificultad %s, premio %s, inscripción %s. El premio queda guardado hasta el final.",
                             "Tournament created! %s difficulty, prize %s, entry fee %s. The prize is held until the end."),
    "tcgshop.tour.invite": ("★ %s organiza un torneo de JCC (%s, %s plazas). Premio: %s", "★ %s is hosting a TCG tournament (%s, %s seats). Prize: %s"),
    "tcgshop.tour.join_button": ("[Inscribirme por %s]", "[Join for %s]"),
    "tcgshop.tour.join_hint": ("Pagas la inscripción ahora; se te devuelve si el torneo se cancela.",
                               "You pay the entry fee now; it's refunded if the tournament is cancelled."),
    "tcgshop.tour.not_open": ("Ese torneo ya no acepta inscripciones.", "That tournament is no longer taking entries."),
    "tcgshop.tour.already_joined": ("Ya estás inscrito en ese torneo.", "You're already in that tournament."),
    "tcgshop.tour.full": ("Ese torneo ya está lleno.", "That tournament is already full."),
    "tcgshop.tour.joined": ("Te inscribiste en el torneo de %s (pagaste %s). ¡Suerte!", "You joined %s's tournament (paid %s). Good luck!"),
    "tcgshop.tour.someone_joined": ("%s se inscribió al torneo (%s/%s).", "%s joined the tournament (%s/%s)."),
    "tcgshop.tour.cant_leave": ("El torneo ya empezó: no puedes retirarte con reembolso.", "The tournament already started: you can't leave with a refund."),
    "tcgshop.tour.left": ("Saliste del torneo. Se te devolvieron %s.", "You left the tournament. %s refunded."),
    "tcgshop.tour.someone_left": ("%s salió del torneo (%s/%s).", "%s left the tournament (%s/%s)."),
    "tcgshop.tour.cant_cancel": ("Solo puedes cancelar el torneo antes de que empiece.", "You can only cancel the tournament before it starts."),
    "tcgshop.tour.started": ("¡Empieza el torneo de %s! %s jugadores y %s duelistas IA.", "%s's tournament begins! %s players and %s AI duelists."),
    "tcgshop.tour.cancelled": ("El torneo de %s se canceló: %s", "%s's tournament was cancelled: %s"),
    "tcgshop.tour.refund": ("Reembolso del torneo: %s", "Tournament refund: %s"),
    "tcgshop.tour.payout": ("Pago del torneo: %s", "Tournament payout: %s"),
    "tcgshop.tour.owed": ("Mientras no estabas te llegó del torneo: %s", "Waiting for you from a tournament: %s"),
    "tcgshop.tour.no_match": ("No tienes ninguna partida de torneo pendiente.", "You have no tournament match waiting."),
    "tcgshop.tour.ready_wait": ("Listo. Esperando a que %s también esté listo…", "Ready. Waiting for %s to be ready too…"),
    "tcgshop.tour.opp_ready": ("%s está listo para su partida de torneo contigo.", "%s is ready for your tournament match."),
    "tcgshop.tour.opp_offline": ("%s no está conectado. Si no vuelve a tiempo, ganas por incomparecencia.",
                                 "%s is offline. If they don't come back in time, you win by walkover."),
    "tcgshop.tour.cant_start": ("La partida no pudo empezar ahora. Inténtalo de nuevo en un momento.", "The match couldn't start right now. Try again in a moment."),
    "tcgshop.tour.match_ready": ("Tu partida de torneo contra %s está lista. Tienes %s s para empezarla.",
                                 "Your tournament match against %s is ready. You have %s s to start it."),
    "tcgshop.tour.match_ready_short": ("Tu partida contra %s está lista.", "Your match against %s is ready."),
    "tcgshop.tour.play_button": ("[Jugar]", "[Play]"),
    "tcgshop.tour.play_hint": ("Empieza tu partida (se juega en la pantalla de duelo).", "Start your match (played on the duel screen)."),
    "tcgshop.tour.walkover_win": ("%s no se presentó: pasas a la siguiente ronda.", "%s didn't show up: you advance to the next round."),
    "tcgshop.tour.walkover_loss": ("No empezaste tu partida a tiempo: %s pasa de ronda.", "You didn't start your match in time: %s advances."),
    "tcgshop.tour.round": ("Torneo: empieza la ronda %s de %s.", "Tournament: round %s of %s begins."),
    "tcgshop.tour.winner": ("★ ¡%s gana el torneo y se lleva %s!", "★ %s wins the tournament and takes %s!"),
    # ------------------------------------------------------------------ tournaments: app
    "tcgshop.tour.ui.loading": ("Cargando torneos…", "Loading tournaments…"),
    "tcgshop.tour.ui.host": ("+ Organizar torneo", "+ Host a tournament"),
    "tcgshop.tour.ui.none": ("No hay torneos ahora. ¡Organiza el primero!", "No tournaments right now. Host the first one!"),
    "tcgshop.tour.ui.of": ("Torneo de %s", "%s's tournament"),
    "tcgshop.tour.ui.how": ("Cómo funcionan", "How they work"),
    "tcgshop.tour.ui.help": ("Organiza un torneo de JCC de 4 u 8 plazas: elige la dificultad y el premio (dinero o una carta de tu Carpeta General). "
                             "El premio queda guardado desde que lo creas. Los demás pagan una inscripción según el premio y la dificultad; "
                             "las plazas vacías se llenan con duelistas IA. Eliminación directa: el ganador se lleva el premio "
                             "(si gana una IA, vuelve a ti) y tú recibes el %s%% de las inscripciones. Si se cancela antes de empezar, se devuelve todo.",
                             "Host a 4 or 8 seat TCG tournament: pick the difficulty and the prize (money or a card from your General Binder). "
                             "The prize is held from the moment you create it. Others pay an entry fee based on the prize and difficulty; "
                             "empty seats are filled with AI duelists. Single elimination: the winner takes the prize "
                             "(if an AI wins, it comes back to you) and you get %s%% of the entry fees. Cancelled before the start = everything refunded."),
    "tcgshop.tour.ui.info": ("%s · %s plazas", "%s · %s seats"),
    "tcgshop.tour.ui.prize_card": ("Premio: %s (%s)", "Prize: %s (%s)"),
    "tcgshop.tour.ui.prize_money": ("Premio: %s", "Prize: %s"),
    "tcgshop.tour.ui.fee": ("Inscripción: %s", "Entry: %s"),
    "tcgshop.tour.ui.seats": ("Inscritos %s/%s · empieza en %s s", "Entrants %s/%s · starts in %s s"),
    "tcgshop.tour.ui.ai_fill": ("+%s plazas para duelistas IA si nadie más se inscribe", "+%s seats for AI duelists if nobody else joins"),
    "tcgshop.tour.ui.start": ("Empezar ya", "Start now"),
    "tcgshop.tour.ui.cancel": ("Cancelar", "Cancel"),
    "tcgshop.tour.ui.cancel_confirm": ("¿Seguro? Clic otra vez", "Sure? Click again"),
    "tcgshop.tour.ui.leave": ("Salir (+%s)", "Leave (+%s)"),
    "tcgshop.tour.ui.join": ("Inscribirme (%s)", "Join (%s)"),
    "tcgshop.tour.ui.refunded": ("Las inscripciones y el premio se devolvieron.", "The entry fees and the prize were refunded."),
    "tcgshop.tour.ui.play": ("Jugar contra %s (%s s)", "Play against %s (%s s)"),
    "tcgshop.tour.ui.playing": ("Jugando contra %s…", "Playing against %s…"),
    "tcgshop.tour.ui.waiting_opp": ("Esperando a %s (%s s)", "Waiting for %s (%s s)"),
    "tcgshop.tour.ui.host_title": ("Organizar un torneo", "Host a tournament"),
    "tcgshop.tour.ui.difficulty": ("Dificultad", "Difficulty"),
    "tcgshop.tour.ui.size": ("Plazas", "Seats"),
    "tcgshop.tour.ui.players": ("%s jugadores", "%s players"),
    "tcgshop.tour.ui.prize": ("Premio", "Prize"),
    "tcgshop.tour.ui.prize_kind.money": ("Dinero", "Money"),
    "tcgshop.tour.ui.prize_kind.card": ("Carta", "Card"),
    "tcgshop.tour.ui.fee_preview": ("Inscripción: %s por jugador (hasta %s si se llena)", "Entry fee: %s per player (up to %s if full)"),
    "tcgshop.tour.ui.pick_card": ("Elige la carta del premio", "Pick the prize card"),
    "tcgshop.tour.ui.no_cards": ("Tu Carpeta General no tiene cartas para poner de premio (llévala contigo).",
                                 "Your General Binder has no cards to put up as a prize (carry it with you)."),
    "tcgshop.tour.ui.back": ("Volver", "Back"),
    "tcgshop.tour.ui.need_tier": ("Requiere teléfono %s", "Requires phone %s"),
    "tcgshop.tour.ui.card_cheap": ("La carta debe valer al menos %s", "The card must be worth at least %s"),
    "tcgshop.tour.ui.host_go": ("Organizar (el premio se aparta ahora)", "Host (the prize is set aside now)"),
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
