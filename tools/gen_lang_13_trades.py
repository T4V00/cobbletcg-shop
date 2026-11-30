#!/usr/bin/env python3
"""1.2 texts, group D items 3 and 4: the collector / trade screens overhaul (filter bar, fairness meter, confirmation
summary, zoom, undo, auto-fill, wants and haves) and the staff raise requests (Messages app Accept / Decline /
Counter-offer, chat lines, notices).
Code: trade/CardFilter.java, trade/TradeMeter.java, client/screen/CardFilterBar.java, CardZoom.java, TradeSummary.java,
TraderScreen.java, TradeScreen.java, UniqueCollectorScreen.java; shop/StaffRaises.java, client/phone/MessagesApp.java.

Usage: python tools/gen_lang_13_trades.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    # ------------------------------------------------------------------ filter bar
    "tcgshop.tfilter.search": ("Buscar", "Search"),
    "tcgshop.tfilter.search_hint": ("Nombre, set, rareza...", "Name, set, rarity..."),
    "tcgshop.tfilter.sort": ("Orden: %s", "Sort: %s"),
    "tcgshop.tfilter.sort.default": ("Normal", "Default"),
    "tcgshop.tfilter.sort.price_desc": ("Precio ↓", "Price ↓"),
    "tcgshop.tfilter.sort.price_asc": ("Precio ↑", "Price ↑"),
    "tcgshop.tfilter.sort.rarity": ("Rareza", "Rarity"),
    "tcgshop.tfilter.sort.name": ("Nombre", "Name"),
    "tcgshop.tfilter.sort.set": ("Set", "Set"),
    "tcgshop.tfilter.sort.newest": ("Más nuevas", "Newest"),
    "tcgshop.tfilter.filters": ("Filtros", "Filters"),
    "tcgshop.tfilter.filters_n": ("Filtros (%s)", "Filters (%s)"),
    "tcgshop.tfilter.title": ("Filtros", "Filters"),
    "tcgshop.tfilter.owned": ("Colección", "Collection"),
    "tcgshop.tfilter.graded": ("Gradeada", "Graded"),
    "tcgshop.tfilter.grade": ("Grado", "Grade"),
    "tcgshop.tfilter.rarity": ("Rareza", "Rarity"),
    "tcgshop.tfilter.set": ("Set", "Set"),
    "tcgshop.tfilter.kind": ("Tipo", "Type"),
    "tcgshop.tfilter.variant": ("Impresión", "Print"),
    "tcgshop.tfilter.price": ("Precio", "Price"),
    "tcgshop.tfilter.any": ("Cualquiera", "Any"),
    "tcgshop.tfilter.reset": ("Limpiar", "Reset"),
    "tcgshop.tfilter.close": ("Cerrar", "Close"),
    "tcgshop.tfilter.opt.any": ("Todas", "Any"),
    "tcgshop.tfilter.opt.owned": ("Las tengo", "Owned"),
    "tcgshop.tfilter.opt.missing": ("Me faltan", "Missing"),
    "tcgshop.tfilter.opt.dupes": ("Repetidas", "Duplicates"),
    "tcgshop.tfilter.opt.graded_only": ("Gradeadas", "Graded"),
    "tcgshop.tfilter.opt.raw": ("Sin gradear", "Ungraded"),
    "tcgshop.tfilter.opt.pokemon": ("Pokémon", "Pokémon"),
    "tcgshop.tfilter.opt.trainer": ("Entrenador", "Trainer"),
    "tcgshop.tfilter.opt.energy": ("Energía", "Energy"),
    "tcgshop.trader.filter.none": ("Ninguna carta coincide con estos filtros.", "No cards match these filters."),
    # ------------------------------------------------------------------ meter and summary
    "tcgshop.tmeter.refused": ("Muy poco: no lo acepta", "Too little: refused"),
    "tcgshop.tmeter.good_you": ("Bueno para ti", "Good for you"),
    "tcgshop.tmeter.fair": ("Justo", "Fair"),
    "tcgshop.tmeter.good_them": ("Bueno para el otro", "Good for them"),
    "tcgshop.tmeter.you_side": ("Ganas tú", "You win"),
    "tcgshop.tmeter.them_side": ("Gana el otro", "They win"),
    "tcgshop.tsum.title": ("Revisa el intercambio", "Review the trade"),
    "tcgshop.tsum.you_get": ("Recibes", "You get"),
    "tcgshop.tsum.you_give": ("Entregas", "You give"),
    "tcgshop.tsum.confirm": ("Confirmar", "Confirm"),
    "tcgshop.tsum.back": ("Volver", "Back"),
    "tcgshop.tsum.more": ("y %s más...", "and %s more..."),
    "tcgshop.tsum.nothing": ("Nada", "Nothing"),
    "tcgshop.tsum.money": ("Su oferta en efectivo", "His cash offer"),
    "tcgshop.zoom.set": ("%s · n.º %s", "%s · #%s"),
    "tcgshop.zoom.grade": ("Grado %s", "Grade %s"),
    "tcgshop.zoom.value": ("Valor: %s", "Value: %s"),
    "tcgshop.zoom.close": ("Haz clic o pulsa Esc para cerrar.", "Click or press Esc to close."),
    "tcgshop.zoom.hint": ("Clic derecho: ampliar", "Right-click: zoom"),
    # ------------------------------------------------------------------ Wandering Collector screen
    "tcgshop.trader.you_get": ("Recibes %s · %s", "You get %s · %s"),
    "tcgshop.trader.you_give": ("Entregas %s · %s", "You give %s · %s"),
    "tcgshop.trader.undo": ("Deshacer", "Undo"),
    "tcgshop.trader.clear": ("Vaciar", "Clear"),
    "tcgshop.trader.autofill": ("Autollenar", "Auto-fill"),
    "tcgshop.trader.autofill_tip": ("Elige entre tus cartas visibles la oferta más barata que él acepta, usando primero tus repetidas.",
                                    "Picks, among your visible cards, the cheapest offer he accepts, using your duplicates first."),
    "tcgshop.trader.autofill_none": ("Tus cartas visibles no alcanzan para este trato.", "Your visible cards are not enough for this deal."),
    "tcgshop.trader.take_max": ("Tu teléfono permite %s de sus cartas por trato.", "Your phone allows %s of his cards per deal."),
    "tcgshop.trader.hidden_sel": ("%s elegidas ocultas", "%s picked, hidden"),
    "tcgshop.trader.glance.wants": ("Le encanta tu: %s", "He loves your: %s"),
    "tcgshop.trader.glance.wants_none": ("Hoy no busca ninguna carta tuya en especial.", "Today he isn't after any card of yours in particular."),
    "tcgshop.trader.glance.has": ("Su puesto: %s cartas · te faltan %s · mejor: %s", "His stall: %s cards · %s you're missing · best: %s"),
    "tcgshop.trader.talk_note": ("Intentarás convencerlo: %s", "You'll try to talk him into it: %s"),
    "tcgshop.trade.confirm_note": ("%s también tiene que confirmar.", "%s has to confirm too."),
    # ------------------------------------------------------------------ staff raise requests
    "tcgshop.msg.sender.staff": ("Tu personal", "Your staff"),
    "tcgshop.raise.role.cashier": ("cajero", "cashier"),
    "tcgshop.raise.role.guard": ("guardia", "guard"),
    "tcgshop.raise.role.janitor": ("conserje", "janitor"),
    "tcgshop.raise.msg.body": ("Hola, jefe. Soy %1$s, tu %2$s en la tienda de %3$s. He trabajado duro y quisiera pedirte un aumento "
                               "del %4$s%%: mi sueldo pasaría de %5$s a %6$s al día. ¿Qué dices?",
                               "Hi boss, it's %1$s, your %2$s at %3$s's shop. I've been working hard and I'd like to ask for a %4$s%% "
                               "raise: my wage would go from %5$s to %6$s a day. What do you say?"),
    "tcgshop.raise.snippet": ("%s pide un aumento del %s%%", "%s asks for a %s%% raise"),
    "tcgshop.raise.row.who": ("Empleado", "Employee"),
    "tcgshop.raise.row.days": ("Antigüedad", "Seniority"),
    "tcgshop.raise.row.morale": ("Ánimo", "Morale"),
    "tcgshop.raise.row.wage": ("Sueldo", "Wage"),
    "tcgshop.raise.row.counter": ("Contraoferta", "Counter-offer"),
    "tcgshop.raise.expires": ("Responde antes de que termine el día %s", "Answer before the end of day %s"),
    "tcgshop.raise.accept": ("Aceptar", "Accept"),
    "tcgshop.raise.counter": ("Contraoferta", "Counter"),
    "tcgshop.raise.decline": ("Rechazar", "Decline"),
    "tcgshop.raise.counter_tip": ("Ofrécele la mitad (%s%%). Con tu carisma lo aceptaría con un %s%% de probabilidad; si no, cuenta "
                                  "como un rechazo (aunque le baja menos el ánimo).",
                                  "Offer half (%s%%). With your charisma there's a %s%% chance they accept; if not, it counts as a "
                                  "decline (with a smaller morale hit)."),
    "tcgshop.raise.state.accepted": ("Aumento aceptado para %s", "Raise accepted for %s"),
    "tcgshop.raise.state.declined": ("Rechazaste el aumento de %s", "You declined %s's raise"),
    "tcgshop.raise.state.countered": ("%s aceptó tu contraoferta", "%s accepted your counter-offer"),
    "tcgshop.raise.state.counter_refused": ("%s rechazó tu contraoferta", "%s turned down your counter-offer"),
    "tcgshop.raise.state.quit": ("%s renunció", "%s quit"),
    "tcgshop.raise.state.expired": ("Ignoraste la petición de %s", "You ignored %s's request"),
    "tcgshop.raise.state.gone": ("%s ya no trabaja en la tienda", "%s no longer works at the shop"),
    "tcgshop.raise.state_by.accepted": ("%s aceptó un aumento del %s%%", "%s accepted a %s%% raise"),
    "tcgshop.raise.state_by.declined": ("%s lo rechazó", "%s declined it"),
    "tcgshop.raise.state_by.countered": ("%s negoció un aumento del %s%%", "%s negotiated a %s%% raise"),
    "tcgshop.raise.state_by.counter_refused": ("%s hizo una contraoferta y fue rechazada", "%s made a counter-offer and it was turned down"),
    "tcgshop.raise.state_by.quit": ("%s lo rechazó y el empleado renunció", "%s declined it and the employee quit"),
    "tcgshop.raise.chat.accepted": ("%1$s recibió un aumento del %3$s%% (lo aprobó %2$s). ¡Está feliz!",
                                    "%1$s got a %3$s%% raise (approved by %2$s). They're happy!"),
    "tcgshop.raise.chat.declined": ("%2$s rechazó el aumento de %1$s. Se le nota desanimado.",
                                    "%2$s declined %1$s's raise. They look discouraged."),
    "tcgshop.raise.chat.countered": ("%1$s aceptó la contraoferta de %2$s: un aumento del %3$s%%.",
                                     "%1$s accepted %2$s's counter-offer: a %3$s%% raise."),
    "tcgshop.raise.chat.counter_refused": ("%1$s rechazó la contraoferta de %2$s y se quedó sin aumento.",
                                           "%1$s turned down %2$s's counter-offer and got no raise."),
    "tcgshop.raise.chat.quit": ("%1$s se cansó de los rechazos y renunció a la tienda.", "%1$s got tired of being turned down and quit the shop."),
    "tcgshop.raise.chat.expired": ("Nadie respondió la petición de aumento de %1$s. Se siente ignorado.",
                                   "Nobody answered %1$s's raise request. They feel ignored."),
    "tcgshop.raise.notice.accepted.title": ("Aumento aprobado", "Raise approved"),
    "tcgshop.raise.notice.accepted": ("Su sueldo sube desde mañana.", "Their wage goes up from tomorrow."),
    "tcgshop.raise.notice.countered.title": ("Contraoferta aceptada", "Counter-offer accepted"),
    "tcgshop.raise.notice.countered": ("Aceptó la mitad del aumento.", "They accepted half the raise."),
    "tcgshop.raise.notice.declined.title": ("Aumento rechazado", "Raise declined"),
    "tcgshop.raise.notice.declined": ("Le bajó el ánimo: si lo rechazas varias veces seguidas, podría renunciar.",
                                      "Their morale dropped: decline them several times in a row and they may quit."),
    "tcgshop.raise.notice.counter_refused.title": ("Contraoferta rechazada", "Counter-offer turned down"),
    "tcgshop.raise.notice.counter_refused": ("No aceptó tu contraoferta; cuenta como un rechazo.", "They didn't take it; it counts as a decline."),
    "tcgshop.raise.notice.quit.title": ("Renunció", "They quit"),
    "tcgshop.raise.notice.quit": ("Después de tantos rechazos, dejó la tienda.", "After so many declines, they left the shop."),
    "tcgshop.raise.notice.stale.title": ("Ya no es válida", "No longer valid"),
    "tcgshop.raise.notice.stale": ("Esta petición ya fue respondida o el empleado ya no está.", "This request was already answered or the employee is gone."),
    "tcgshop.raise.notice.denied.title": ("Sin permiso", "Not allowed"),
    "tcgshop.raise.notice.denied": ("Solo el dueño o un socio de esa tienda puede responder.", "Only that shop's owner or a partner can answer."),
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
