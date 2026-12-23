package dev.tcgshop.client.screen;

import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.client.binder.Catalog;
import dev.tcgshop.client.binder.ClientCollection;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.network.UiPayloads;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Binder Market: sell several cards at once straight from your General Binder (quick sell), offer a
 * card to another player at your price, mark favorites (protected: never sold by mistake), filter by expansion,
 * rarity, value and quantity, sort, and view the transaction history and the total value of your collection.
 */
public class BinderMarketScreen extends Screen {
    private CompoundTag data;
    private final Set<String> fav = new HashSet<>();
    private final Set<String> sel = new HashSet<>();
    /** 1.4.0 (O, A1-13): bumped on every change of sel (keys the bottom bar's totals). */
    private int selMods;
    private final List<int[]> rects = new ArrayList<>();
    private final List<Runnable> acts = new ArrayList<>();
    /** Visible rows (for drag selection) and whether the drag checks or unchecks. */
    private final List<Object[]> rowHits = new ArrayList<>();
    private Boolean dragAdd;
    private EditBox search;
    private boolean history, keepOne = true, confirm, offering, onlyFav;
    private int setIdx = -1, rarityIdx = -1, valueBand, qtyBand, sort;
    private double scroll;
    // offer
    private int offerTo, offerQty = 1;
    private long offerPrice;

    private static final long[][] BANDS = {{0, Long.MAX_VALUE}, {0, 999}, {1000, 9_999}, {10_000, 99_999}, {100_000, Long.MAX_VALUE}};
    private static final String[] BAND_KEYS = {"all", "lt1k", "1k10k", "10k100k", "gt100k"};

    public BinderMarketScreen(CompoundTag d) {
        super(Component.translatable("tcgshop.bm2.title"));
        update(d);
    }

    public void update(CompoundTag d) {
        data = d;
        fav.clear();
        for (Tag e : d.getList("fav", Tag.TAG_STRING)) fav.add(e.getAsString());
        favVersion++;
        confirm = false;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        String prev = search == null ? "" : search.getValue();
        search = new EditBox(font, width - 168, 30, 150, 14, Component.translatable("tcgshop.binder.search"));
        search.setHint(Component.translatable("tcgshop.binder.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(prev);
        search.setResponder(s -> scroll = 0);
        addWidget(search);
    }

    private static void act(CompoundTag d) {
        ClientPlatform.INSTANCE.send(new UiPayloads.Act("binder", d));
    }

    private double rate() { return data.contains("rate") ? data.getDouble("rate") : 0.5; }

    /** A list row; {@code name} is the card's resolved hover name (resolved once per rebuild, not every frame). */
    private record Row(Catalog.Card card, int count, long unit, String name) {}

    /** Bumped whenever the favorite set changes (it is part of the filter when "only favorites" is on). */
    private int favVersion;
    // 1.2 (X1): per-frame caches. The owned-card pass (unit prices, names, total value) is rebuilt only when the Binder
    // sync (ClientCollection.revision / counts identity) or the price table (PriceService.revision) changes, or at most
    // every 10 s as a safety net for other price inputs; the filtered + sorted row list additionally on filter / search.
    private long ownedKey, ownedAt;
    private boolean ownedBuilt;
    private final Map<String, Row> owned = new LinkedHashMap<>();
    private long ownedTotal;
    private int ownedCount;
    private String rowsKey;
    private List<Row> rowsCache = List.of();
    /** 1.4.0 (O, A1-13): bumped whenever the owned rows were rebuilt. */
    private int ownedGen;
    /** 1.4.0 (O, A1-13): bottom bar totals and what they were computed from. */
    private int barSelMods = -1, barFav = -1, barOwned = -1, barData, barN, barFavSel;
    private boolean barKeep;
    private long barPay;
    private Row barSingle;
    /** 1.4.0 (O, A1-13): per row: set name, market / quick-sell / total price strings (row instances live until ownedGen changes). */
    private final Map<Row, String[]> rowText = new java.util.IdentityHashMap<>();
    private int rowTextOwned = -1, rowTextGen;
    private double rowTextRate = Double.NaN;
    private String rowTextSuffix;

    private void refreshOwned() {
        long key = ((long) ClientCollection.revision * 31 + System.identityHashCode(ClientCollection.counts)) * 31
                + PriceService.revision();
        long now = System.currentTimeMillis();
        if (ownedBuilt && key == ownedKey && now - ownedAt < 10_000 && now >= ownedAt) return;
        owned.clear();
        long total = 0;
        int n = 0;
        for (Map.Entry<String, Integer> e : ClientCollection.counts.entrySet()) {
            if (e.getValue() <= 0) continue;
            Catalog.Card c = Catalog.card(e.getKey());
            if (c == null) continue;
            long unit = PriceService.priceCd(c.stack());
            owned.put(c.key(), new Row(c, e.getValue(), unit, c.stack().getHoverName().getString()));
            total += unit * e.getValue();
            n += e.getValue();
        }
        ownedBuilt = true;
        ownedKey = key;
        ownedAt = now;
        ownedGen++;
        ownedTotal = total;
        ownedCount = n;
        rowsKey = null; // the row list depends on these rows
    }

    /** Unit price of an owned card from the cache, or a fresh price for a card not in it. */
    private Row ownedRow(String k, Catalog.Card c, int count) {
        Row r = owned.get(k);
        if (r != null && r.count == count) return r;
        long unit = r != null ? r.unit : PriceService.priceCd(c.stack());
        return new Row(c, count, unit, r != null ? r.name : c.stack().getHoverName().getString());
    }

    private List<Row> rows() {
        refreshOwned();
        String q = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        String key = setIdx + "|" + rarityIdx + "|" + onlyFav + "|" + favVersion + "|" + qtyBand + "|" + valueBand + "|" + sort + "|" + q;
        if (key.equals(rowsKey)) return rowsCache;
        List<Row> out = new ArrayList<>();
        List<Catalog.CardSet> sets = Catalog.sets();
        for (Row r : owned.values()) {
            Catalog.Card c = r.card;
            if (setIdx >= 0 && setIdx < sets.size() && !sets.get(setIdx).id().equals(c.set())) continue;
            if (rarityIdx >= 0 && c.rarity().family != Rarity.Family.values()[rarityIdx]) continue;
            if (onlyFav && !fav.contains(c.key())) continue;
            if (qtyBand == 1 && r.count < 2) continue;
            if (qtyBand == 2 && r.count < 5) continue;
            if (r.unit < BANDS[valueBand][0] || r.unit > BANDS[valueBand][1]) continue;
            if (!q.isEmpty() && !r.name.toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(r);
        }
        Comparator<Row> cmp = switch (sort) {
            case 1 -> Comparator.comparingInt((Row r) -> r.count).reversed();
            case 2 -> Comparator.comparing((Row r) -> r.name);
            case 3 -> Comparator.comparingLong((Row r) -> r.unit * r.count).reversed();
            default -> Comparator.comparingLong((Row r) -> r.unit).reversed();
        };
        out.sort(cmp);
        rowsKey = key;
        rowsCache = java.util.Collections.unmodifiableList(out);
        return rowsCache;
    }

    private int sellQty(Row r) {
        return keepOne ? r.count - 1 : r.count;
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        rects.clear();
        acts.clear();
        rowHits.clear();
        ctx.fillGradient(0, 0, width, height, 0xE0101420, 0xF0080A10);
        int x = 14, w = width - 28;
        Draw.scaledCentered(ctx, Component.translatable("tcgshop.bm2.title").withStyle(ChatFormatting.BOLD), width / 2f, 8, 1.3f, 0xFFFFFFFF);
        // total collection value
        refreshOwned();
        ctx.drawString(font, Component.translatable("tcgshop.bm2.value", PriceService.format(ownedTotal), ownedCount), x, 10, Ui.GOLD);
        tab(ctx, x, 28, Component.translatable("tcgshop.bm2.tab_cards"), !history, mx, my, () -> history = false);
        tab(ctx, x + 84, 28, Component.translatable("tcgshop.bm2.tab_history"), history, mx, my, () -> history = true);
        if (!data.getBoolean("binder")) {
            Ui.text(ctx, Component.translatable("tcgshop.binder.need"), 0, height / 2, width, 10, 0xFFFF7A5C, false);
            return;
        }
        if (history) { renderHistory(ctx, x, 50, w, height - 64); return; }
        search.render(ctx, mx, my, delta);
        Hotspots.add(ctx, search.getX(), search.getY(), search.getWidth(), search.getHeight()); // 2.3.0
        // filters
        int fy = 48, fx = x;
        List<Catalog.CardSet> sets = Catalog.sets();
        Component setLabel = setIdx < 0 ? Component.translatable("tcgshop.bm2.f_all_sets") : sets.get(setIdx).name();
        fx = chip(ctx, fx, fy, Component.translatable("tcgshop.bm2.f_set", setLabel), mx, my, () -> setIdx = setIdx + 1 >= sets.size() ? -1 : setIdx + 1, () -> setIdx = setIdx - 1 < -1 ? sets.size() - 1 : setIdx - 1);
        Component rl = rarityIdx < 0 ? Component.translatable("tcgshop.bm2.f_all") : Rarity.Family.values()[rarityIdx].displayName();
        fx = chip(ctx, fx, fy, Component.translatable("tcgshop.bm2.f_rarity", rl), mx, my, () -> rarityIdx = rarityIdx + 1 >= Rarity.Family.values().length ? -1 : rarityIdx + 1, () -> rarityIdx = rarityIdx - 1 < -1 ? Rarity.Family.values().length - 1 : rarityIdx - 1);
        fx = chip(ctx, fx, fy, Component.translatable("tcgshop.bm2.f_value", Component.translatable("tcgshop.bm2.band." + BAND_KEYS[valueBand])), mx, my, () -> valueBand = (valueBand + 1) % BANDS.length, () -> valueBand = (valueBand + BANDS.length - 1) % BANDS.length);
        fx = chip(ctx, fx, fy, Component.translatable("tcgshop.bm2.f_qty", Component.translatable("tcgshop.bm2.qty." + qtyBand)), mx, my, () -> qtyBand = (qtyBand + 1) % 3, () -> qtyBand = (qtyBand + 2) % 3);
        fx = chip(ctx, fx, fy, Component.translatable("tcgshop.bm2.sort." + sort), mx, my, () -> sort = (sort + 1) % 4, () -> sort = (sort + 3) % 4);
        chip(ctx, fx, fy, Component.translatable(onlyFav ? "tcgshop.bm2.f_fav_on" : "tcgshop.bm2.f_fav_off"), mx, my, () -> onlyFav = !onlyFav, () -> onlyFav = !onlyFav);
        // list
        List<Row> rows = rows();
        int ly = 66, lh = height - ly - 52, rowH = 16;
        scroll = Mth.clamp(scroll, 0, Math.max(0, rows.size() * rowH - lh));
        Ui.round(ctx, x, ly - 2, w, lh + 4, 0x66000000);
        ctx.enableScissor(x, ly, x + w, ly + lh);
        int colQty = x + w - 300, colUnit = x + w - 250, colSell = x + w - 170, colTot = x + w - 90;
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            int y = ly + i * rowH - (int) scroll;
            if (y + rowH < ly || y > ly + lh) continue;
            String key = r.card.key();
            boolean on = sel.contains(key), isFav = fav.contains(key), hover = Ui.in(mx, my, x, y, w, rowH) && Ui.in(mx, my, x, ly, w, lh);
            if (on) ctx.fill(x, y, x + w, y + rowH, 0x553A6FD8);
            else if (hover) ctx.fill(x, y, x + w, y + rowH, 0x22FFFFFF);
            // checkbox
            Ui.round(ctx, x + 4, y + 3, 10, 10, on ? 0xFF3A6FD8 : 0xFF2A2F44);
            if (on) ctx.drawString(font, "✔", x + 5, y + 4, 0xFFFFFFFF, false);
            // favorite
            ctx.drawString(font, isFav ? "★" : "☆", x + 18, y + 4, isFav ? 0xFFFFD34D : 0xFF6A7090, false);
            // 2.3.0: controller targets for the visible part of the row and its star, whether or not the cursor is over the
            // list (the click areas below are only added while it is, so the D-pad could never reach a row otherwise)
            int vy = Math.max(y, ly), vh = Math.min(y + rowH, ly + lh) - vy;
            if (vh > 0) {
                Hotspots.add(ctx, x, vy, w, vh);
                Hotspots.add(ctx, x + 16, vy, 12, vh);
            }
            if (Ui.in(mx, my, x, ly, w, lh)) {
                rects.add(new int[]{x, Math.max(y, ly), w, rowH});
                acts.add(() -> { if (!sel.remove(key)) sel.add(key); selMods++; confirm = false; dragAdd = sel.contains(key); });
                int hy = Math.max(y, ly);
                rowHits.add(new Object[]{x, hy, w, Math.min(y + rowH, ly + lh) - hy, key});
                rects.add(new int[]{x + 16, Math.max(y, ly), 12, rowH}); // the star goes on top of the row
                acts.add(() -> { CompoundTag d = new CompoundTag(); d.putString("a", "fav"); d.putString("id", key); act(d); if (!fav.remove(key)) fav.add(key); favVersion++; });
            }
            String name = Ui.ellipsis(r.name, colQty - x - 150);
            ctx.drawString(font, name, x + 32, y + 4, r.card.rarity().color | 0xFF000000, false);
            String[] txt = rowText(r);
            ctx.drawString(font, txt[0], colQty - 118, y + 4, 0xFF8A90A8, false);
            ctx.drawString(font, "×" + r.count, colQty, y + 4, r.count > 1 ? 0xFF8BE08B : 0xFFCCCCCC, false);
            ctx.drawString(font, txt[1], colUnit, y + 4, Ui.GOLD, false);
            ctx.drawString(font, txt[2], colSell, y + 4, isFav ? 0xFF6A7090 : 0xFFFF9F6B, false);
            ctx.drawString(font, txt[3], colTot, y + 4, 0xFFDDE3F0, false);
        }
        ctx.disableScissor();
        // column header
        ctx.drawString(font, Component.translatable("tcgshop.bm2.col_qty"), colQty, ly - 11, 0xFF8A90A8, false);
        ctx.drawString(font, Component.translatable("tcgshop.bm2.col_market"), colUnit, ly - 11, 0xFF8A90A8, false);
        ctx.drawString(font, Component.translatable("tcgshop.bm2.col_quick", Math.round(rate() * 100)), colSell, ly - 11, 0xFF8A90A8, false);
        ctx.drawString(font, Component.translatable("tcgshop.bm2.col_total"), colTot, ly - 11, 0xFF8A90A8, false);
        if (rows.isEmpty()) Ui.text(ctx, Component.translatable("tcgshop.bm2.empty"), x, ly + lh / 2, w, 10, Ui.MUTED, false);
        bottomBar(ctx, x, height - 46, w, rows, mx, my);
    }

    /** The bottom bar's totals of the selection (cached by bottomBar). */
    private void sumSelection() {
        int n = 0;
        long pay = 0;
        Row single = null;
        int favSel = 0;
        for (String k : sel) {
            Catalog.Card c = Catalog.card(k);
            int count = ClientCollection.count(k);
            if (c == null || count <= 0) continue;
            if (fav.contains(k)) { favSel++; continue; }
            Row r = ownedRow(k, c, count);
            int q = sellQty(r);
            if (q <= 0) continue;
            n += q;
            pay += Math.max(1, Math.round(r.unit * rate())) * q;
            single = sel.size() == 1 ? r : null;
        }
        if (sel.size() == 1 && single == null) {
            String k = sel.iterator().next();
            Catalog.Card c = Catalog.card(k);
            if (c != null && ClientCollection.count(k) > 0) single = ownedRow(k, c, ClientCollection.count(k));
        }
        barN = n;
        barPay = pay;
        barSingle = single;
        barFavSel = favSel;
    }

    /**
     * 1.4.0 (O, A1-13): a row's set name and its three prices as drawn (translated / formatted once per row while the owned
     * rows, the quick-sell rate, the currency suffix and the language / fonts stay the same).
     */
    private String[] rowText(Row r) {
        int gen = dev.tcgshop.client.render.RenderCaches.gen();
        double rate = rate();
        String suffix = dev.tcgshop.TcgShopConfig.INSTANCE.currencySuffix;
        if (rowTextOwned != ownedGen || rowTextGen != gen || rate != rowTextRate || !java.util.Objects.equals(suffix, rowTextSuffix)) {
            rowText.clear();
            rowTextOwned = ownedGen;
            rowTextGen = gen;
            rowTextRate = rate;
            rowTextSuffix = suffix;
        }
        String[] t = rowText.get(r);
        if (t == null) {
            long sellUnit = Math.max(1, Math.round(r.unit * rate));
            t = new String[]{Ui.ellipsis(Component.translatable("masterball.set." + r.card.set()).getString(), 110), PriceService.format(r.unit),
                    PriceService.format(sellUnit), PriceService.format(r.unit * r.count)};
            rowText.put(r, t);
        }
        return t;
    }

    private void bottomBar(GuiGraphics ctx, int x, int y, int w, List<Row> rows, int mx, int my) {
        Ui.roundGradient(ctx, x, y, w, 40, 0xF01F2333, 0xF0171A26);
        // the selection (whether or not it is still in the filtered list); 1.4.0 (O, A1-13): summed again only when the
        // selection, the favorites, the owned rows (sync / prices), keep-one or the screen data (rate) changed
        if (barSelMods != selMods || barFav != favVersion || barOwned != ownedGen || barKeep != keepOne || barData != System.identityHashCode(data)) {
            sumSelection();
            barSelMods = selMods;
            barFav = favVersion;
            barOwned = ownedGen;
            barKeep = keepOne;
            barData = System.identityHashCode(data);
        }
        int n = barN;
        long pay = barPay;
        Row single = barSingle;
        int favSel = barFavSel;
        ctx.drawString(font, Component.translatable("tcgshop.bm2.selected", sel.size(), n, PriceService.format(pay)), x + 8, y + 6, 0xFFFFFFFF, false);
        if (favSel > 0) ctx.drawString(font, Component.translatable("tcgshop.bm2.fav_protected", favSel), x + 8, y + 18, 0xFFFFD34D, false);
        Ui.button(ctx, x + 8, y + 22, 112, 14, Component.translatable(keepOne ? "tcgshop.bm2.keep_one_on" : "tcgshop.bm2.keep_one_off"), mx, my, true, 0xFF39415E);
        rects.add(new int[]{x + 8, y + 22, 112, 14});
        acts.add(() -> { keepOne = !keepOne; confirm = false; });
        Ui.button(ctx, x + 124, y + 22, 90, 14, Component.translatable("tcgshop.bm2.select_all"), mx, my, true, 0xFF39415E);
        rects.add(new int[]{x + 124, y + 22, 90, 14});
        acts.add(() -> { if (sel.isEmpty()) for (Row r : rows) sel.add(r.card.key()); else sel.clear(); selMods++; confirm = false; });
        // sell
        final int fn = n;
        Component sellLabel = confirm ? Component.translatable("tcgshop.bm2.confirm_sell", PriceService.format(pay)) : Component.translatable("tcgshop.bm2.sell");
        int bw = 150;
        Ui.button(ctx, x + w - bw - 8, y + 6, bw, 28, sellLabel, mx, my, n > 0, confirm ? 0xFFB0442A : 0xFF2E8A4A);
        if (n > 0) {
            rects.add(new int[]{x + w - bw - 8, y + 6, bw, 28});
            acts.add(() -> {
                if (!confirm) { confirm = true; return; }
                CompoundTag d = new CompoundTag();
                d.putString("a", "sell");
                ListTag items = new ListTag();
                for (String k : sel) {
                    if (fav.contains(k)) continue;
                    int count = ClientCollection.count(k);
                    int q = keepOne ? count - 1 : count;
                    if (q <= 0) continue;
                    CompoundTag it = new CompoundTag();
                    it.putString("id", k);
                    it.putInt("q", q);
                    items.add(it);
                }
                d.put("items", items);
                act(d);
                sel.clear();
                selMods++;
                confirm = false;
            });
        }
        // offer to a player (one card)
        ListTag online = data.getList("online", Tag.TAG_COMPOUND);
        int ox = x + w - bw - 8 - 168;
        if (single != null && !online.isEmpty()) {
            if (!offering) {
                Ui.button(ctx, ox, y + 6, 160, 28, Component.translatable("tcgshop.bm2.offer"), mx, my, true, 0xFF8E44AD);
                Row s0 = single;
                rects.add(new int[]{ox, y + 6, 160, 28});
                acts.add(() -> { offering = true; offerQty = 1; offerPrice = Math.max(1, s0.unit); offerTo = 0; });
            } else offerPanel(ctx, x, y - 64, w, single, online, mx, my);
        } else offering = false;
    }

    private void offerPanel(GuiGraphics ctx, int x, int y, int w, Row r, ListTag online, int mx, int my) {
        int pw = 330, px = x + w - pw - 8;
        Ui.roundGradient(ctx, px, y, pw, 60, 0xF02A1F3A, 0xF01A1426);
        Ui.outline(ctx, px, y, pw, 60, 0xFF8E44AD);
        offerTo = Math.floorMod(offerTo, online.size());
        CompoundTag to = online.getCompound(offerTo);
        int bx = px + 6;
        ctx.drawString(font, Component.translatable("tcgshop.bm2.offer_to"), bx, y + 6, 0xFFDDD0F0, false);
        bx += font.width(Component.translatable("tcgshop.bm2.offer_to")) + 4;
        bx = small(ctx, bx, y + 3, "◀", mx, my, () -> offerTo--);
        String nm = to.getString("n");
        ctx.drawString(font, nm, bx + 2, y + 6, 0xFFFFFFFF, false);
        bx += font.width(nm) + 6;
        small(ctx, bx, y + 3, "▶", mx, my, () -> offerTo++);
        int qx = px + 200;
        ctx.drawString(font, Component.translatable("tcgshop.bm2.offer_qty"), qx, y + 6, 0xFFDDD0F0, false);
        qx += font.width(Component.translatable("tcgshop.bm2.offer_qty")) + 4;
        qx = small(ctx, qx, y + 3, "-", mx, my, () -> offerQty = Math.max(1, offerQty - 1));
        ctx.drawString(font, String.valueOf(offerQty), qx + 2, y + 6, 0xFFFFFFFF, false);
        small(ctx, qx + 14, y + 3, "+", mx, my, () -> offerQty = Math.min(Math.min(64, r.count), offerQty + 1));
        int py = y + 22;
        ctx.drawString(font, Component.translatable("tcgshop.bm2.offer_price"), px + 6, py + 3, 0xFFDDD0F0, false);
        int b2 = px + 6 + font.width(Component.translatable("tcgshop.bm2.offer_price")) + 4;
        b2 = small(ctx, b2, py, "-10%", mx, my, () -> offerPrice = Math.max(1, Math.round(offerPrice * 0.9)));
        b2 = small(ctx, b2, py, "-1%", mx, my, () -> offerPrice = Math.max(1, offerPrice - Math.max(1, offerPrice / 100)));
        String ps = PriceService.format(offerPrice);
        ctx.drawString(font, Component.literal(ps).withStyle(ChatFormatting.BOLD), b2 + 2, py + 3, Ui.GOLD, false);
        b2 += font.width(ps) + 8;
        b2 = small(ctx, b2, py, "+1%", mx, my, () -> offerPrice += Math.max(1, offerPrice / 100));
        b2 = small(ctx, b2, py, "+10%", mx, my, () -> offerPrice = Math.round(offerPrice * 1.1) + 1);
        small(ctx, b2, py, Component.translatable("tcgshop.bm2.offer_market").getString(), mx, my, () -> offerPrice = Math.max(1, r.unit * offerQty));
        Ui.button(ctx, px + pw - 168, y + 42, 100, 14, Component.translatable("tcgshop.bm2.offer_send"), mx, my, true, 0xFF8E44AD);
        rects.add(new int[]{px + pw - 168, y + 42, 100, 14});
        UUID target = to.getUUID("u");
        acts.add(() -> {
            CompoundTag d = new CompoundTag();
            d.putString("a", "offer");
            d.putString("id", r.card.key());
            d.putInt("q", offerQty);
            d.putLong("price", offerPrice);
            d.putUUID("to", target);
            act(d);
            offering = false;
        });
        Ui.button(ctx, px + pw - 62, y + 42, 56, 14, Component.translatable("tcgshop.bm2.cancel"), mx, my, true, 0xFF39324A);
        rects.add(new int[]{px + pw - 62, y + 42, 56, 14});
        acts.add(() -> offering = false);
        ctx.drawString(font, Component.translatable("tcgshop.bm2.offer_note"), px + 6, y + 45, 0xFF8A80A0, false);
    }

    private void renderHistory(GuiGraphics ctx, int x, int y, int w, int h) {
        ListTag hist = data.getList("hist", Tag.TAG_COMPOUND);
        Ui.round(ctx, x, y, w, h, 0x66000000);
        if (hist.isEmpty()) { Ui.text(ctx, Component.translatable("tcgshop.bm2.no_history"), x, y + h / 2, w, 10, Ui.MUTED, false); return; }
        SimpleDateFormat f = new SimpleDateFormat("dd/MM HH:mm", Locale.ROOT);
        int ry = y + 6;
        for (int i = 0; i < hist.size() && ry < y + h - 12; i++) {
            CompoundTag e = hist.getCompound(i);
            Catalog.Card c = Catalog.card(e.getString("c"));
            String name = c == null ? e.getString("c") : c.stack().getHoverName().getString();
            String k = e.getString("k");
            int col = k.equals("offer_bought") ? 0xFF6BC5FF : 0xFF8BE08B;
            ctx.drawString(font, f.format(new Date(e.getLong("t"))), x + 8, ry, 0xFF8A90A8, false);
            ctx.drawString(font, Component.translatable("tcgshop.bm2.h." + k, e.getInt("q"), Ui.ellipsis(name, 200), PriceService.format(e.getLong("p")), e.getString("w")), x + 80, ry, col, false);
            ry += 12;
        }
    }

    private void tab(GuiGraphics ctx, int x, int y, Component label, boolean on, int mx, int my, Runnable r) {
        Ui.chip(ctx, x, y, 80, 14, label, on, Ui.in(mx, my, x, y, 80, 14), 0xFF3A6FD8, 0);
        rects.add(new int[]{x, y, 80, 14});
        acts.add(r);
    }

    /** Filter: left click advances, right click goes back (here: click = advance; the second runnable is for the wheel). */
    private int chip(GuiGraphics ctx, int x, int y, Component label, int mx, int my, Runnable next, Runnable prev) {
        int w = font.width(label) + 12;
        boolean hover = Ui.in(mx, my, x, y, w, 13);
        Ui.round(ctx, x, y, w, 13, hover ? 0xFF39415E : 0xFF262B3E);
        ctx.drawString(font, label, x + 6, y + 3, 0xFFDDE3F0, false);
        Hotspots.add(ctx, x, y, w, 13); // 2.3.0
        rects.add(new int[]{x, y, w, 13});
        acts.add(() -> { next.run(); scroll = 0; });
        return x + w + 4;
    }

    private int small(GuiGraphics ctx, int x, int y, String label, int mx, int my, Runnable r) {
        int w = font.width(label) + 8;
        Ui.button(ctx, x, y, w, 13, Component.literal(label), mx, my, true, 0xFF39415E);
        rects.add(new int[]{x, y, w, 13});
        acts.add(r);
        return x + w + 3;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (search != null && search.mouseClicked(mouseX, mouseY, button)) { setFocused(search); return true; }
        if (search != null) search.setFocused(false);
        dragAdd = null;
        // top to bottom: the last ones added (bar/offer buttons) take priority
        for (int i = rects.size() - 1; i >= 0; i--) {
            int[] r = rects.get(i);
            if (Ui.in(mouseX, mouseY, r[0], r[1], r[2], r[3])) {
                acts.get(i).run();
                if (minecraft != null && minecraft.player != null) minecraft.player.playSound(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 0.35f, 1.3f);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** Quick selection: holding the button on a card and dragging over others checks (or unchecks) them all. */
    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (button == 0 && dragAdd != null && !history) {
            for (Object[] r : rowHits) {
                if (!Ui.in(mouseX, mouseY, (int) r[0], (int) r[1], (int) r[2], (int) r[3])) continue;
                String key = (String) r[4];
                if (dragAdd) sel.add(key); else sel.remove(key);
                selMods++;
                confirm = false;
                break;
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragAdd = null;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** 2.3.0: Page Up / Page Down (controller LB / RB) switch between the Cards and History tabs. */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN) {
            history = !history;
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
        scroll -= v * 24;
        return true;
    }

    @SuppressWarnings("unused")
    private static Map<String, Integer> copy(Map<String, Integer> m) { return new LinkedHashMap<>(m); }
}
