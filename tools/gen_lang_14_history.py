#!/usr/bin/env python3
"""1.3.5 texts, F4: the shop sales history (every sale and every buy of a shop) and the phone Shop app «History» tab
(filters sales / buys / all and today / 7 days / all time, totals, paged list).
Code: shop/SalesHistory.java, client/phone/SalesHistoryPanel.java, client/screen/PhoneScreen.java.

Usage: python tools/gen_lang_14_history.py  (idempotent: re-running just rewrites the same keys)
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
LANG = HERE.parent / "common/src/main/resources/assets/tcgshop/lang"

# key: (es_es, en_us)
T = {
    "tcgshop.phone.tab.history": ("Historial", "History"),
    # filters
    "tcgshop.history.f.all": ("Todo", "All"),
    "tcgshop.history.f.sales": ("Ventas", "Sales"),
    "tcgshop.history.f.buys": ("Compras", "Buys"),
    "tcgshop.history.p.today": ("Hoy", "Today"),
    "tcgshop.history.p.week": ("7 días", "7 days"),
    "tcgshop.history.p.all": ("Siempre", "All time"),
    "tcgshop.history.refresh": ("Actualizar", "Refresh"),
    # totals
    "tcgshop.history.t.revenue": ("Ingresos", "Revenue"),
    "tcgshop.history.t.spent": ("Gastado", "Spent"),
    "tcgshop.history.t.net": ("Neto", "Net"),
    "tcgshop.history.t.sales": ("Ventas", "Sales"),
    "tcgshop.history.t.buys": ("Compras", "Buys"),
    "tcgshop.history.t.avg": ("Venta media", "Average sale"),
    "tcgshop.history.t.avg_buy": ("Compra media", "Average buy"),
    "tcgshop.history.t.best": ("Mejor venta", "Best sale"),
    "tcgshop.history.summary": ("%s ventas · %s compras · venta media %s", "%s sales · %s buys · average sale %s"),
    "tcgshop.history.best_tip": ("Mejor venta: %s por %s", "Best sale: %s for %s"),
    "tcgshop.history.kept": ("Se guardan hasta %s líneas por tienda (las más antiguas se borran). Hay %s.",
                             "Up to %s lines are kept per shop (the oldest are dropped). %s stored."),
    # list
    "tcgshop.history.loading": ("Cargando historial…", "Loading history…"),
    "tcgshop.history.empty": ("Aún no hay nada. Cada venta y cada compra de esta tienda aparecerá aquí.",
                              "Nothing here yet. Every sale and every purchase of this shop will show up here."),
    "tcgshop.history.empty_filter": ("Ninguna venta ni compra coincide con estos filtros.", "No sales or buys match these filters."),
    "tcgshop.history.page": ("Página %s / %s", "Page %s / %s"),
    "tcgshop.history.prev": ("‹ Anterior", "‹ Prev"),
    "tcgshop.history.next": ("Siguiente ›", "Next ›"),
    "tcgshop.history.sale_tag": ("VENTA", "SALE"),
    "tcgshop.history.buy_tag": ("COMPRA", "BUY"),
    "tcgshop.history.grade": ("Grado %s", "Grade %s"),
    "tcgshop.history.customer": ("Cliente", "Customer"),
    "tcgshop.history.supplier": ("Proveedor", "Supplier"),
    "tcgshop.history.buyer": ("Comprador: %s", "Buyer: %s"),
    "tcgshop.history.seller": ("Vendedor: %s", "Seller: %s"),
    "tcgshop.history.rung": ("Cobrado por: %s", "Rung up by: %s"),
    "tcgshop.history.bought_by": ("Comprado por: %s", "Bought by: %s"),
    "tcgshop.history.when": ("Día %s · %s", "Day %s · %s"),
    "tcgshop.history.price": ("Precio: %s", "Price: %s"),
    # who rang it up (%s = name, may be empty)
    "tcgshop.history.clerk.cashier": ("Cajero %s", "Cashier %s"),
    "tcgshop.history.clerk.night": ("Cajero nocturno %s", "Night cashier %s"),
    "tcgshop.history.clerk.manager": ("Gerente %s", "Manager %s"),
    "tcgshop.history.clerk.owner": ("Dueño %s", "Owner %s"),
    "tcgshop.history.clerk.partner": ("Socio %s", "Partner %s"),
    "tcgshop.history.clerk.self": ("Autoservicio", "Self-service"),
    "tcgshop.history.clerk.drone": ("Dron de reparto", "Delivery drone"),
    "tcgshop.history.clerk.shop": ("Tienda", "Shop"),
    # how
    "tcgshop.history.via.register": ("Cobro en caja", "Register checkout"),
    "tcgshop.history.via.deal": ("Trato con el cliente", "Deal with the customer"),
    "tcgshop.history.via.haggle": ("Regateo cerrado por un cajero", "Haggle closed by a cashier"),
    "tcgshop.history.via.direct": ("Compra directa en un expositor", "Direct buy from a display"),
    "tcgshop.history.via.delivery": ("Entrega con dron (incluye la tarifa)", "Drone delivery (fee included)"),
    "tcgshop.history.via.seller": ("Comprado a un vendedor", "Bought from a seller"),
    "tcgshop.history.via.supplier": ("Stock comprado al proveedor", "Stock bought from the supplier"),
}


def load(path):
    raw = path.read_bytes()
    return json.loads(raw.decode("utf-8")), ("\r\n" if b"\r\n" in raw else "\n")


def main():
    pe, pn = LANG / "es_es.json", LANG / "en_us.json"
    es, eol_es = load(pe)
    en, eol_en = load(pn)
    for k, (a, b) in T.items():
        es[k], en[k] = a, b
    # keep each file's own line endings
    pe.write_text(json.dumps(es, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline=eol_es)
    pn.write_text(json.dumps(en, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline=eol_en)
    print(f"{len(T)} texts")


if __name__ == "__main__":
    main()
