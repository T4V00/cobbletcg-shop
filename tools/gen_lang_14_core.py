#!/usr/bin/env python3
"""1.3 C1 core changes: restorer speeds, TCG match rewards, difficulty modes (en_us + es_es).

What each text describes, and where the code does it:
  * grade.service.restore_economy / restore_express, restore.speed, restore.sent_speed: grading/Grading restorer speeds
    (RESTORE_SPEEDS; times EconomyConfig.restoreEconomyHours / restoreHours / restoreExpressHours, fee x
    restoreSpeedFeeMult, default 72 h x0.7 / 48 h x1 / 12 h x2), picked in PhoneScreen's «Restore» tab and stored in
    the order's service number (GradingService.restore).
  * restore.intro: the same restorer rules as before (X4 roll, never below the cracked grade) plus the speed choice.
  * difficulty.grade_note.easy / hard: lategame/difficulty/Difficulty.gradeLuck: that % of graded or restored cards
    are rolled twice, keeping the better (Easy) or worse (Hard) grade (GradingService.gradeOrder). Shown in the Odds
    tab only when the server is not on normal.
  * duel.pvp_bonus(.limit/.same_opponent/.short), league.help.pvp.penalty, league.help.pvp.bonus:
    PtcgDuels.payHouseBonus: the winner of a League match between two players gets EconomyConfig.pvpHouseBonus
    (raised, never lowered, by the difficulty: Difficulty.prize) for each player's first pvpHouseBonusDailyWins such
    wins of each real day (UTC), at most pvpHouseBonusPerOpponent of them against the same opponent, and only when the
    match reached pvpHouseBonusMinTurns turns and lasted pvpHouseBonusMinMinutes real minutes; friendly challenges and
    tournament matches pay nothing. A win that does not pay it tells the winner why.
  * duel.reward_limit, league.help.ai.limit: PtcgDuels.payHousePrize: the prize for beating the house (friendly or
    League vs the AI; not the Wandering Duelist nor tournaments) is paid for each player's first
    EconomyConfig.houseDuelDailyWins such wins of each real day (UTC); later wins pay nothing (0 = no limit).
Merges the keys below into en_us.json / es_es.json, keeping the files' line endings.
Usage: python tools/gen_lang_14_core.py
"""
import json
from pathlib import Path

R = Path(__file__).resolve().parent.parent / "common/src/main/resources/assets/tcgshop/lang"

EN = {
    "tcgshop.grade.service.restore_economy": "Card Restorer · Economy",
    "tcgshop.grade.service.restore_express": "Card Restorer · Express",
    # %1$s = speed name, %2$s = how long it takes, %3$s = fee multiplier ("x0.7")
    "tcgshop.restore.speed": "%1$s · %2$s · %3$s",
    # %1$s = cards, %2$s = speed name, %3$s = total fee
    "tcgshop.restore.sent_speed": "%1$s card(s) sent to the Card Restorer (%2$s) for %3$s. Collect them in CobbleGrade → My orders.",
    "tcgshop.restore.intro": "Card Restorer: send partially damaged cards (cracked with the Grade-Breaking Pliers) to be restored and graded again with a new certificate. Pick a speed below: Economy is slower and cheaper, Express is fast and costs more (each button shows its time and fee multiplier). The new Grade is rolled exactly like normal grading (the odds of the Odds tab: the newer-sets table, or the old-sets table for sets from %s or earlier, with a random decimal). If that roll is below the Grade the slab had, the card keeps its old Grade instead: never worse. Only cards in your inventory or off hand.",
    # %s = chance in %
    "tcgshop.difficulty.grade_note.easy": "This server plays on Easy: %s%% of graded and restored cards are rolled twice and keep the better Grade, so your real odds are a bit better than this table.",
    "tcgshop.difficulty.grade_note.hard": "This server plays on Hard: %s%% of graded and restored cards are rolled twice and keep the worse Grade (a restoration still never ends below its old Grade), so your real odds are a bit worse than this table.",
    # %1$s = bonus, %2$s = bonus wins today, %3$s = daily limit
    "tcgshop.duel.pvp_bonus": "League win! The house pays you a bonus of %1$s (%2$s/%3$s today).",
    # %s = daily limit
    "tcgshop.duel.pvp_bonus.limit": "No house bonus this time: you already got %s League bonuses today (the count resets at 00:00 UTC).",
    # %s = bonus wins per day against the same player
    "tcgshop.duel.pvp_bonus.same_opponent": "No house bonus this time: you already got %s bonus win(s) against this player today. Beat other players to keep earning it.",
    # %1$s = minimum turns, %2$s = minimum minutes
    "tcgshop.duel.pvp_bonus.short": "No house bonus this time: the match was too short (it needs at least %1$s turns and %2$s minutes).",
    # %s = paid wins per day
    "tcgshop.duel.reward_limit": "You beat the house! You already collected today's %s house prizes, so this win pays nothing (the count resets at 00:00 UTC).",
    "tcgshop.league.help.ai.limit": "Daily limit: the house pays its prize for each player's first %s wins against the house per day (friendly and League together; resets at 00:00 UTC). Later wins still count, but pay nothing.",
    "tcgshop.league.help.pvp.penalty": "Losing a League match against another player costs %s.",
    # %1$s = bonus, %2$s = paid wins per day, %3$s = of them against the same opponent, %4$s = min turns, %5$s = min minutes
    "tcgshop.league.help.pvp.bonus": "House bonus: the winner of a League match against another player gets %1$s from the house, for each player's first %2$s such wins per day (resets at 00:00 UTC), at most %3$s of them against the same opponent, and only if the match reached %4$s turns and lasted %5$s minutes. Friendly challenges and tournament matches don't pay it.",
}
ES = {
    "tcgshop.grade.service.restore_economy": "Restaurador de cartas · Económico",
    "tcgshop.grade.service.restore_express": "Restaurador de cartas · Exprés",
    "tcgshop.restore.speed": "%1$s · %2$s · %3$s",
    "tcgshop.restore.sent_speed": "%1$s carta(s) enviadas al Restaurador de cartas (%2$s) por %3$s. Recógelas en CobbleGrade → Mis pedidos.",
    "tcgshop.restore.intro": "Restaurador de cartas: manda cartas parcialmente dañadas (rotas con las Pinzas Rompe-Grado) para que las restauren y las gradeen otra vez con un certificado nuevo. Elige una velocidad abajo: Económico tarda más y sale más barato, Exprés es rápido y cuesta más (cada botón muestra su tiempo y su multiplicador de precio). El Grado nuevo se sortea igual que en un gradeo normal (las probabilidades de la pestaña Probabilidades: la tabla de sets nuevos, o la de sets viejos para sets de %s o antes, con un decimal al azar). Si esa tirada queda por debajo del Grado que tenía el slab, la carta conserva su Grado anterior: nunca sale peor. Sólo cartas de tu inventario o de tu mano secundaria.",
    "tcgshop.difficulty.grade_note.easy": "Este servidor juega en Fácil: el %s%% de las cartas gradeadas y restauradas se sortean dos veces y se quedan con el mejor Grado, así que tus probabilidades reales son un poco mejores que esta tabla.",
    "tcgshop.difficulty.grade_note.hard": "Este servidor juega en Difícil: el %s%% de las cartas gradeadas y restauradas se sortean dos veces y se quedan con el peor Grado (una restauración nunca baja de su Grado anterior), así que tus probabilidades reales son un poco peores que esta tabla.",
    "tcgshop.duel.pvp_bonus": "¡Victoria de Liga! La casa te paga un bono de %1$s (%2$s/%3$s hoy).",
    "tcgshop.duel.pvp_bonus.limit": "Esta vez no hay bono de la casa: ya cobraste %s bonos de Liga hoy (el conteo se reinicia a las 00:00 UTC).",
    "tcgshop.duel.pvp_bonus.same_opponent": "Esta vez no hay bono de la casa: ya cobraste %s victoria(s) con bono contra este jugador hoy. Gánale a otros jugadores para seguir cobrándolo.",
    "tcgshop.duel.pvp_bonus.short": "Esta vez no hay bono de la casa: la partida fue demasiado corta (necesita al menos %1$s turnos y %2$s minutos).",
    "tcgshop.duel.reward_limit": "¡Le ganaste a la casa! Ya cobraste los %s premios de la casa de hoy, así que esta victoria no paga nada (el conteo se reinicia a las 00:00 UTC).",
    "tcgshop.league.help.ai.limit": "Límite diario: la casa paga su premio en las primeras %s victorias contra la casa de cada jugador por día (amistosas y de Liga juntas; se reinicia a las 00:00 UTC). Las victorias siguientes cuentan igual, pero no pagan nada.",
    "tcgshop.league.help.pvp.penalty": "Perder una partida de Liga contra otro jugador cuesta %s.",
    "tcgshop.league.help.pvp.bonus": "Bono de la casa: quien gana una partida de Liga contra otro jugador recibe %1$s de la casa, en las primeras %2$s victorias de ese tipo de cada jugador por día (se reinicia a las 00:00 UTC), con un máximo de %3$s contra el mismo rival, y sólo si la partida llegó a %4$s turnos y duró %5$s minutos. Los desafíos amistosos y las partidas de torneo no lo pagan.",
}

assert EN.keys() == ES.keys()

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
