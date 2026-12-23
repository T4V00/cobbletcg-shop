#!/usr/bin/env python3
"""
2.0.0 (Phase 6) friends trading / sharing assets (contract row SOCIAL):

  * Advancements (parent tcgshop:root, criterion minecraft:impossible, granted by CardAdvancements.grant):
    social_trade_first, social_gift_first, social_wonder_pick.
  * Lang keys (en_us + es_es, LatAm Spanish) under tcgshop.social.*, tcgshop.msg.share.*, tcgshop.phone.trade,
    tcgshop.phone.wonder and advancement.tcgshop.social_*. Only missing keys are inserted, before the final "}"
    (CRLF kept, nothing else touched), so the script is idempotent and safe while other agents append theirs.

Usage:  python -I -X utf8 tools/gen_social_200_assets.py      (standard library only)
"""
import json
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
RES = PROJECT / "common" / "src" / "main" / "resources"
LANG = RES / "assets" / "tcgshop" / "lang"
ADV = RES / "data" / "tcgshop" / "advancement"

ADVANCEMENTS = [
    # id, icon, frame
    ("social_trade_first", "minecraft:emerald", "task"),
    ("social_gift_first", "minecraft:cake", "task"),
    ("social_wonder_pick", "minecraft:amethyst_shard", "task"),
]

# key: (English, Spanish LatAm)
L = {
    "tcgshop.phone.trade": ("Trade", "Intercambio"),
    "tcgshop.phone.wonder": ("Wonder Pick", "Elección Mágica"),
    "advancement.tcgshop.social_trade_first.title": ("Long-Distance Deal", "Trato a distancia"),
    "advancement.tcgshop.social_trade_first.desc": ("Complete a trade from the phone Trade app", "Completa un intercambio desde la app Intercambio del teléfono"),
    "advancement.tcgshop.social_gift_first.title": ("It's the Thought That Counts", "Lo que cuenta es la intención"),
    "advancement.tcgshop.social_gift_first.desc": ("Send cards to a friend as a gift", "Regala cartas a un amigo"),
    "advancement.tcgshop.social_wonder_pick.title": ("Wonder Pick", "Elección Mágica"),
    "advancement.tcgshop.social_wonder_pick.desc": ("Pick a card from a friend's recent pulls", "Elige una carta de los sobres recientes de un amigo"),
    # notices
    "tcgshop.social.n.title": ("Friends", "Amigos"),
    "tcgshop.social.n.no_phone": ("You need a TCG Phone in your inventory.", "Necesitas un Teléfono TCG en tu inventario."),
    "tcgshop.social.n.self": ("You can't do that with yourself.", "No puedes hacer eso contigo mismo."),
    "tcgshop.social.n.offline": ("That player is not online.", "Ese jugador no está conectado."),
    "tcgshop.social.n.too_far": ("Remote trading is off on this server: you must be within range.", "El intercambio a distancia está desactivado en este servidor: deben estar cerca."),
    "tcgshop.social.n.not_friend_far": ("You are not friends: you must be nearby (same dimension) to trade.", "No son amigos: deben estar cerca (misma dimensión) para intercambiar."),
    "tcgshop.social.n.busy_self": ("You are already in a trade.", "Ya estás en un intercambio."),
    "tcgshop.social.n.busy": ("%s is busy with another trade.", "%s está ocupado con otro intercambio."),
    "tcgshop.social.n.cap_trades": ("You reached today's limit of %s phone trades.", "Alcanzaste el límite de hoy de %s intercambios por teléfono."),
    "tcgshop.social.n.cap_them": ("%s has no phone trades left today.", "A %s no le quedan intercambios por teléfono hoy."),
    "tcgshop.social.n.cap_trades_any": ("One of you has no trades left today.", "A uno de ustedes no le quedan intercambios hoy."),
    "tcgshop.social.n.cap_gifts": ("You reached today's limit of %s gifts.", "Alcanzaste el límite de hoy de %s regalos."),
    "tcgshop.social.n.cap_shares": ("You reached today's limit of %s shares.", "Alcanzaste el límite de hoy de %s compartidos."),
    "tcgshop.social.n.cap_wonder": ("No Wonder Picks left today.", "No te quedan Elecciones Mágicas hoy."),
    "tcgshop.social.n.invite_sent": ("Trade invite sent to %s.", "Invitación de intercambio enviada a %s."),
    "tcgshop.social.n.accepted": ("%s accepted your trade.", "%s aceptó tu intercambio."),
    "tcgshop.social.n.declined": ("%s declined the trade.", "%s rechazó el intercambio."),
    "tcgshop.social.n.expired": ("That invite or offer is no longer valid.", "Esa invitación u oferta ya no es válida."),
    "tcgshop.social.n.trade_cancelled": ("%s cancelled the trade.", "%s canceló el intercambio."),
    "tcgshop.social.n.trade_left": ("%s left: trade cancelled.", "%s se fue: intercambio cancelado."),
    "tcgshop.social.n.trade_done": ("Trade with %s complete!", "¡Intercambio con %s completado!"),
    "tcgshop.social.n.changed": ("The offer changed: check it and confirm again.", "La oferta cambió: revísala y confirma de nuevo."),
    "tcgshop.social.n.too_many": ("Too many cards.", "Demasiadas cartas."),
    "tcgshop.social.n.bad_card": ("That card can't be used here.", "Esa carta no se puede usar aquí."),
    "tcgshop.social.n.not_owned": ("You don't have that card any more.", "Ya no tienes esa carta."),
    "tcgshop.social.n.no_binder": ("You need your General Binder for that.", "Necesitas tu Carpeta General para eso."),
    "tcgshop.social.n.friends_only": ("Graded or damaged cards can only be traded between friends.", "Las cartas calificadas o dañadas solo se intercambian entre amigos."),
    "tcgshop.social.n.friends_needed": ("Only possible with friends (phone Friends app).", "Solo es posible con amigos (app Amigos del teléfono)."),
    "tcgshop.social.n.gift_full": ("Your friend has too many gifts waiting.", "Tu amigo tiene demasiados regalos pendientes."),
    "tcgshop.social.n.gift_sent": ("Gift sent to %s (%s cards).", "Regalo enviado a %s (%s cartas)."),
    "tcgshop.social.n.gift_sent_offline": ("Gift for %s (%s cards): they get it when they join.", "Regalo para %s (%s cartas): lo recibirá al conectarse."),
    "tcgshop.social.n.gifts_waiting": ("You received %s gifted cards while you were away!", "¡Recibiste %s cartas de regalo mientras no estabas!"),
    "tcgshop.social.n.shared": ("Shared with %s.", "Compartido con %s."),
    "tcgshop.social.n.wonder_empty": ("%s has no recent pulls yet.", "%s todavía no tiene sobres recientes."),
    # common
    "tcgshop.social.accept": ("Accept", "Aceptar"),
    "tcgshop.social.decline": ("Decline", "Rechazar"),
    "tcgshop.social.gift_from": ("Gift from %s", "Regalo de %s"),
    "tcgshop.social.pick.share_card": ("Share this card with...", "Compartir esta carta con..."),
    "tcgshop.social.pick.share_page": ("Share this page with...", "Compartir esta página con..."),
    "tcgshop.social.pick.gift": ("Gift %s cards to...", "Regalar %s cartas a..."),
    "tcgshop.social.pick.none": ("No friends yet: add some in the phone Friends app.", "Aún no tienes amigos: agrégalos en la app Amigos del teléfono."),
    # Trade app
    "tcgshop.social.trade.title": ("Trade", "Intercambio"),
    "tcgshop.social.trade.left": ("%s/%s left today", "Quedan %s/%s hoy"),
    "tcgshop.social.trade.prepared": ("%s cards ready to offer", "%s cartas listas para ofrecer"),
    "tcgshop.social.trade.no_one": ("No friends or nearby players to trade with.", "No hay amigos ni jugadores cerca para intercambiar."),
    "tcgshop.social.trade.invite_from": ("%s wants to trade", "%s quiere intercambiar"),
    "tcgshop.social.trade.invite": ("Invite", "Invitar"),
    "tcgshop.social.trade.nearby": ("nearby", "cerca"),
    "tcgshop.social.trade.waiting": ("Waiting for %s to accept...", "Esperando a que %s acepte..."),
    "tcgshop.social.trade.done": ("Trade complete!", "¡Intercambio completado!"),
    "tcgshop.social.trade.you_got": ("You received:", "Recibiste:"),
    "tcgshop.social.trade.mine": ("My offer %s/%s", "Mi oferta %s/%s"),
    "tcgshop.social.trade.you_want": ("You asked for: %s", "Pediste: %s"),
    "tcgshop.social.trade.they_want": ("They ask for: %s", "Te piden: %s"),
    "tcgshop.social.trade.confirm": ("Confirm", "Confirmar"),
    "tcgshop.social.trade.waiting_them": ("Waiting...", "Esperando..."),
    "tcgshop.social.trade.confirmed": ("Confirmed", "Confirmado"),
    "tcgshop.social.trade.not_friends": ("Not friends: stay close, no graded cards.", "No son amigos: quédense cerca, sin cartas calificadas."),
    "tcgshop.social.trade.search": ("Search my cards...", "Buscar mis cartas..."),
    "tcgshop.social.trade.no_cards": ("No cards to offer.", "No hay cartas para ofrecer."),
    # Wonder Pick app
    "tcgshop.social.wonder.title": ("Wonder Pick", "Elección Mágica"),
    "tcgshop.social.wonder.left": ("%s/%s left today", "Quedan %s/%s hoy"),
    "tcgshop.social.wonder.hint": ("Pick 1 of 5 cards from a friend's recent pulls. They keep theirs!", "Elige 1 de 5 cartas de los sobres recientes de un amigo. ¡Él conserva las suyas!"),
    "tcgshop.social.wonder.no_friends": ("No friends yet.", "Aún no tienes amigos."),
    "tcgshop.social.wonder.pool": ("%s recent pulls", "%s sobres recientes"),
    "tcgshop.social.wonder.open": ("Pick", "Elegir"),
    "tcgshop.social.wonder.choose": ("%s's pulls: choose a card", "Sobres de %s: elige una carta"),
    "tcgshop.social.wonder.result": ("From %s's pulls: the gold one is yours!", "De los sobres de %s: ¡la dorada es tuya!"),
    # Messages
    "tcgshop.msg.share.card_body": ("%s shared a card with you: %s", "%s compartió una carta contigo: %s"),
    "tcgshop.msg.share.card_snippet": ("Shared card: %s", "Carta compartida: %s"),
    "tcgshop.msg.share.page_body": ("%s shared a binder page with you.", "%s compartió contigo una página de su carpeta."),
    "tcgshop.msg.share.page_body_named": ("%s shared a binder page with you: %s", "%s compartió contigo una página de su carpeta: %s"),
    "tcgshop.msg.share.page_snippet": ("Binder page from %s", "Página de carpeta de %s"),
    "tcgshop.msg.share.page_untitled": ("Binder page", "Página de carpeta"),
    "tcgshop.msg.share.page_info": ("%s cards, %s pockets", "%s cartas, %s fundas"),
    "tcgshop.msg.share.view_page": ("View page", "Ver página"),
    "tcgshop.msg.share.view": ("View", "Ver"),
    "tcgshop.msg.share.wish": ("Wishlist", "Deseados"),
    "tcgshop.msg.share.unwish": ("Unwish", "Quitar deseo"),
    "tcgshop.msg.share.make_offer": ("Make offer", "Hacer oferta"),
    "tcgshop.msg.share.gift_body": ("%s sent you a gift: %s cards (%s...)", "%s te envió un regalo: %s cartas (%s...)"),
    "tcgshop.msg.share.gift_snippet": ("Gift: %s cards (%s...)", "Regalo: %s cartas (%s...)"),
    "tcgshop.msg.share.gift_more": ("and %s more", "y %s más"),
    "tcgshop.msg.share.gift_filed": ("Already in your binder.", "Ya está en tu carpeta."),
    "tcgshop.msg.share.gift_on_join": ("Delivered when you joined.", "Entregado al conectarte."),
    "tcgshop.msg.share.trade_invite_body": ("%s invites you to trade cards.", "%s te invita a intercambiar cartas."),
}


def write_advancements():
    ADV.mkdir(parents=True, exist_ok=True)
    for aid, icon, frame in ADVANCEMENTS:
        data = {
            "display": {
                "icon": {"id": icon},
                "title": {"translate": f"advancement.tcgshop.{aid}.title"},
                "description": {"translate": f"advancement.tcgshop.{aid}.desc"},
                "frame": frame,
                "show_toast": True,
                "announce_to_chat": False,
                "hidden": False,
            },
            "criteria": {"done": {"trigger": "minecraft:impossible"}},
            "parent": "tcgshop:root",
        }
        (ADV / f"{aid}.json").write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")


def add_lang(path: Path, col: int):
    raw = path.read_bytes().decode("utf-8")
    existing = json.loads(raw)
    missing = [(k, v[col]) for k, v in L.items() if k not in existing]
    if not missing:
        return 0
    nl = "\r\n" if "\r\n" in raw else "\n"
    end = raw.rstrip()
    assert end.endswith("}"), path
    body = end[:-1].rstrip()
    if not body.endswith(",") and not body.endswith("{"):
        body += ","
    lines = [f'  {json.dumps(k, ensure_ascii=False)}: {json.dumps(v, ensure_ascii=False)}' for k, v in missing]
    out = body + nl + ("," + nl).join(lines) + nl + "}" + nl
    json.loads(out)  # still valid JSON
    path.write_bytes(out.encode("utf-8"))
    return len(missing)


if __name__ == "__main__":
    write_advancements()
    print("en_us:", add_lang(LANG / "en_us.json", 0), "keys added")
    print("es_es:", add_lang(LANG / "es_es.json", 1), "keys added")
