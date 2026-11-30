package dev.tcgshop.lategame.park.client;

import dev.tcgshop.client.binder.StylePainter;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.RankingApp;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.park.ParkBlocks;
import dev.tcgshop.lategame.park.ParkKind;
import dev.tcgshop.lategame.park.ParkStructureItem;
import dev.tcgshop.pricing.PriceService;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C7) the phone's «Park» app (server side: ParkNet). Without the licence it only shows the licence offer (late game
 * progress, price, a buy button that needs a second click; the purchase is the Empire unlock of "themepark"). With it:
 * <ul>
 *   <li>left card: the park's stars, status (open / closed / out of money / offline share), the till with Collect and
 *       Deposit buttons, open / close;</li>
 *   <li>Overview: today / yesterday / totals, visitors per hour now, costs, paths and lamps, how the park works;</li>
 *   <li>Rides: every placed structure; rides with condition, popularity, riders per hour, lost queue, operator, open /
 *       close, repair / service, ticket price and the four upgrade tracks;</li>
 *   <li>Build: the park zone (create here, show the border, grow, remove while empty) and the park shop (structures,
 *       path and lamp bundles);</li>
 *   <li>Staff: mechanics and mascots (hire / let go), operators and the daily wages;</li>
 *   <li>Prices: entry ticket (with the fair price at your rating) and every stand type's price.</li>
 *   <li>Upgrades (C7 part 2): the six park upgrades and the four themed zones (levels need the zone's landmark);</li>
 *   <li>Events (C7 part 2): the running festival / random event, the festivals to start and the random events.</li>
 * </ul>
 * Paying buttons need a second click (PanelKit.payButton) and send the price the player saw.
 */
public final class ParkApp {
    public static final int COLOR = 0xFFD9467A;
    private static final int SURF = 0xF0171A26, SURF2 = 0xF01F2333, LINE = 0xFF2C3149;
    private static final String[] TABS = {"overview", "rides", "build", "staff", "prices", "upgrades", "events"};

    private final PanelKit.Arm arm = new PanelKit.Arm();
    private int tab;
    private double scroll, lastRequest;

    private static double now() { return System.nanoTime() / 1e9; }

    public void onEnter() {
        scroll = 0;
        lastRequest = now();
        ParkClient.request();
    }

    public void scroll(double v) {
        scroll -= v * 24;
    }

    private static String money(long v) {
        return RankingApp.compact(v);
    }

    private static Component kindName(String id) {
        return Component.translatable("tcgshop.park.kind." + id);
    }

    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        sinkRef = sink;
        if (now() - lastRequest > 4) {
            lastRequest = now();
            ParkClient.request();
        }
        CompoundTag d = ParkClient.data;
        if (d == null) {
            Ui.text(ctx, Component.translatable("tcgshop.stats.loading"), x, y + h / 2 - 5, w, 10, Ui.MUTED, false);
            return;
        }
        if (!d.getBoolean("enabled") && !d.getBoolean("licensed")) {
            card(ctx, x, y, w, h);
            PanelKit.wrap(ctx, Component.translatable("tcgshop.park.disabled"), x + 10, y + 10, w - 20, PanelKit.SOFT, y + h - 4);
            return;
        }
        if (!d.getBoolean("licensed")) {
            licence(ctx, d, x, y, w, h, mx, my, sink);
            return;
        }
        int lw = Mth.clamp(Math.round(w * 0.34f), 140, 200);
        left(ctx, d, x, y, lw, h, mx, my, sink);
        int rx = x + lw + 8, rw = w - lw - 8;
        card(ctx, rx, y, rw, h);
        Component[] labels = new Component[TABS.length];
        for (int i = 0; i < TABS.length; i++) labels[i] = Component.translatable("tcgshop.park.tab." + TABS[i]);
        PanelKit.tabs(ctx, sink, rx + 6, y + 5, rw - 12, labels, tab, mx, my, i -> { tab = i; scroll = 0; });
        int py = y + 24, ph = h - 28;
        switch (TABS[tab]) {
            case "overview" -> overview(ctx, d, rx + 8, py, rw - 16, ph);
            case "rides" -> rides(ctx, d, rx + 6, py, rw - 12, ph, mx, my, sink);
            case "build" -> build(ctx, d, rx + 6, py, rw - 12, ph, mx, my, sink);
            case "staff" -> staff(ctx, d, rx + 8, py, rw - 16, ph, mx, my, sink);
            case "upgrades" -> upgrades(ctx, d, rx + 6, py, rw - 12, ph, mx, my);
            case "events" -> events(ctx, d, rx + 6, py, rw - 12, ph, mx, my);
            default -> prices(ctx, d, rx + 8, py, rw - 16, ph, mx, my, sink);
        }
    }

    private static void card(GuiGraphics ctx, int x, int y, int w, int h) {
        Ui.roundedGradient(ctx, x, y, w, h, 8, SURF2, SURF);
        Ui.roundedOutline(ctx, x, y, w, h, 8, LINE);
    }

    // ---------------------------------------------------------------- licence offer

    private void licence(GuiGraphics ctx, CompoundTag d, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        card(ctx, x, y, w, h);
        ferris(ctx, x + 34, y + 36, 22, now());
        ctx.renderItem(new ItemStack(ParkBlocks.ITEMS.get(ParkKind.COASTER)), x + w - 40, y + 14);
        Ui.text(ctx, Component.translatable("tcgshop.park.licence.title").withStyle(ChatFormatting.BOLD), x, y + 8, w, 10, PanelKit.GOLD, true);
        long price = d.getLong("price"), wallet = d.getLong("wallet");
        int ty = PanelKit.wrap(ctx, Component.translatable("tcgshop.park.licence.text", PriceService.format(price)), x + 70, y + 24, w - 124, PanelKit.TEXT, y + h - 44);
        ty = Math.max(ty + 4, y + 66);
        PanelKit.wrap(ctx, Component.translatable("tcgshop.park.licence.what"), x + 12, ty, w - 24, PanelKit.SOFT, y + h - 44);
        boolean reached = d.getBoolean("reached");
        boolean can = reached && wallet >= price;
        int bw = Math.min(220, w - 20), bx = x + (w - bw) / 2, by = y + h - 26;
        if (!reached) {
            long cap = d.getLong("capital"), thr = Math.max(1, d.getLong("threshold"));
            Ui.progress(ctx, x + 20, by - 18, w - 40, 6, (float) Math.min(1, cap / (double) thr), PanelKit.PURPLE);
            Ui.text(ctx, Component.translatable("tcgshop.park.licence.need_late", money(cap), money(thr)), x, by - 30, w, 10, PanelKit.WARN, false);
        } else if (!can) Ui.text(ctx, Component.translatable("tcgshop.empire.need_money"), x, by - 12, w, 10, PanelKit.WARN, false);
        PanelKit.payButton(ctx, sink, arm, "licence", bx, by, bw, 18, Component.translatable("tcgshop.park.licence.buy", PriceService.format(price)), price, mx, my,
                can, COLOR, y, y + h, () -> ParkClient.send("park_licence", t -> t.putLong("price", price)));
    }

    /** A small drawn Ferris wheel (turns slowly). */
    private static void ferris(GuiGraphics ctx, int cx, int cy, int r, double t) {
        StylePainter.circle(ctx, cx, cy, r + 3, 0x33FFD34D);
        for (int k = 0; k < 8; k++) {
            double a = t * 0.6 + k * Math.PI / 4;
            int gx = cx + (int) Math.round(Math.cos(a) * r), gy = cy + (int) Math.round(Math.sin(a) * r);
            for (int s = 0; s <= r; s += 2) {
                int sx = cx + (int) Math.round(Math.cos(a) * s), sy = cy + (int) Math.round(Math.sin(a) * s);
                ctx.fill(sx, sy, sx + 1, sy + 1, 0xFFE4E8F4);
            }
            int col = new int[]{0xFFE23A3A, 0xFF2E6EE2, 0xFF2EA052, 0xFFECB828}[k % 4];
            ctx.fill(gx - 3, gy, gx + 3, gy + 6, col);
            ctx.fill(gx - 3, gy, gx + 3, gy + 1, 0xFFC9D2DE);
        }
        ctx.fill(cx - 2, cy - 2, cx + 2, cy + 2, 0xFFFFD34D);
        ctx.fill(cx - 1, cy, cx - r / 2, cy + r + 6, 0xFFE4E8F4);
        ctx.fill(cx + 1, cy, cx + r / 2, cy + r + 6, 0xFFE4E8F4);
    }

    // ---------------------------------------------------------------- left card

    private void left(GuiGraphics ctx, CompoundTag d, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        card(ctx, x, y, w, h);
        Ui.text(ctx, Component.translatable("tcgshop.park.your_park").withStyle(ChatFormatting.BOLD), x, y + 6, w, 10, PanelKit.GOLD, true);
        double rating = d.getDouble("rating");
        stars(ctx, x + w / 2 - 34, y + 20, rating);
        Ui.text(ctx, Component.literal(String.format(Locale.ROOT, "%.1f / 5", rating)), x, y + 33, w, 10, PanelKit.SOFT, false);
        String state = !d.contains("zone") ? "no_zone" : d.getBoolean("closed") ? "closed" : d.getBoolean("bankrupt") ? "bankrupt"
                : d.getBoolean("asleep") ? "asleep" : rating <= 0 ? "no_gate" : "open";
        int sc = state.equals("open") ? PanelKit.GOOD : PanelKit.WARN;
        Ui.text(ctx, Component.translatable("tcgshop.park.status." + state), x, y + 45, w, 10, sc, false);
        int ly = y + 60;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.till"), money(d.getLong("till")), x + 8, ly, w - 16, d.getLong("till") >= 0 ? PanelKit.GOLD : PanelKit.BAD);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.today"), money(d.getLong("dI") - d.getLong("dC")), x + 8, ly, w - 16,
                d.getLong("dI") >= d.getLong("dC") ? PanelKit.GOOD : PanelKit.BAD);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.visitors_today"), String.valueOf(d.getLong("dV")), x + 8, ly, w - 16, PanelKit.TEXT);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.empire.wallet"), money(d.getLong("wallet")), x + 8, ly, w - 16, PanelKit.TEXT);
        int by = y + h - 64;
        long till = d.getLong("till");
        PanelKit.button(ctx, sink, x + 8, by, w - 16, 16, Component.translatable("tcgshop.park.collect", money(Math.max(0, till))), mx, my, till > 0,
                PanelKit.GREEN, y, y + h, () -> ParkClient.send("park_collect", null));
        int bw3 = (w - 16 - 6) / 3;
        long[] dep = {10_000_000L, 100_000_000L, 1_000_000_000L};
        for (int i = 0; i < 3; i++) {
            long amt = dep[i];
            int bx = x + 8 + i * (bw3 + 3);
            PanelKit.button(ctx, sink, bx, by + 20, bw3, 14, Component.literal("+" + money(amt)), mx, my, d.getLong("wallet") >= amt, 0xFF3A3F5C, y, y + h,
                    () -> ParkClient.send("park_deposit", t -> t.putLong("amount", amt)));
        }
        boolean closed = d.getBoolean("closed");
        PanelKit.confirmButton(ctx, sink, arm, "openclose", x + 8, by + 38, w - 16, 16,
                Component.translatable(closed ? "tcgshop.park.open_park" : "tcgshop.park.close_park"), mx, my, d.contains("zone"),
                closed ? PanelKit.GREEN : 0xFF7A2A3A, y, y + h, () -> ParkClient.send("park_open", null));
    }

    private static void stars(GuiGraphics ctx, int x, int y, double rating) {
        for (int i = 0; i < 5; i++) {
            double f = Mth.clamp(rating - i, 0, 1);
            int sx = x + i * 14;
            star(ctx, sx, y, 0xFF3A3F5C, 1);
            if (f > 0) star(ctx, sx, y, 0xFFFFD34D, f);
        }
    }

    private static void star(GuiGraphics ctx, int x, int y, int col, double fill) {
        int[] rows = {1, 1, 3, 11, 9, 7, 7, 9, 3};
        int maxX = x + (int) Math.round(12 * fill);
        for (int r = 0; r < rows.length; r++) {
            int half = rows[r] / 2;
            int x0 = x + 6 - half, x1 = Math.min(x + 6 + half + 1, maxX);
            if (r == 8) { // two feet
                ctx.fill(x + 1, y + r, Math.min(x + 4, maxX), y + r + 1, col);
                ctx.fill(x + 8, y + r, Math.min(x + 11, maxX), y + r + 1, col);
                continue;
            }
            if (x1 > x0) ctx.fill(x0, y + r, x1, y + r + 1, col);
        }
    }

    // ---------------------------------------------------------------- overview

    private void overview(GuiGraphics ctx, CompoundTag d, int x, int y, int w, int h) {
        int top = y, bottom = y + h;
        Component how = Component.translatable("tcgshop.park.how", String.format(Locale.ROOT, "%.1f", d.getDouble("vps")),
                String.format(Locale.ROOT, "%.1f", d.getDouble("rpv")), Math.round(d.getDouble("offlineShare") * 100) + "%",
                String.format(Locale.ROOT, "%.2f", d.getDouble("mascRating")));
        int content = 285 + PanelKit.wrapHeight(how, w);
        scroll = PanelKit.clampScroll(scroll, content, h);
        ctx.enableScissor(x - 2, top, x + w + 2, bottom);
        int ly = y - (int) scroll;
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.park.ov.money").withStyle(ChatFormatting.BOLD), x, ly, PanelKit.GOLD, false);
        ly += 12;
        int cw = (w - 8) / 3;
        String[] cols = {"today", "yesterday", "total"};
        String[] pre = {"d", "y", "t"};
        for (int i = 0; i < 3; i++) {
            int cx = x + i * (cw + 4);
            PanelKit.card(ctx, cx, ly, cw, 44, PanelKit.PURPLE);
            PanelKit.small(ctx, Component.translatable("tcgshop.park.ov." + cols[i]), cx + 4, ly + 3, cw - 8, PanelKit.MUTED);
            PanelKit.small(ctx, Component.translatable("tcgshop.park.ov.visitors", d.getLong(pre[i] + "V")), cx + 4, ly + 13, cw - 8, PanelKit.TEXT);
            PanelKit.small(ctx, Component.translatable("tcgshop.park.ov.income", money(d.getLong(pre[i] + "I"))), cx + 4, ly + 22, cw - 8, PanelKit.GOOD);
            PanelKit.small(ctx, Component.translatable("tcgshop.park.ov.costs", money(d.getLong(pre[i] + "C"))), cx + 4, ly + 31, cw - 8, PanelKit.BAD);
        }
        ly += 50;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.per_hour"), String.format(Locale.ROOT, "%.1f", d.getDouble("visitorsHour")), x, ly, w, PanelKit.TEXT);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.upkeep"), money(d.getLong("upkeep")), x, ly, w, PanelKit.BAD);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.wages"), money(d.getLong("wages")), x, ly, w, PanelKit.BAD);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.paths"), d.getInt("paths") + " / " + d.getInt("pathTarget"), x, ly, w, PanelKit.TEXT);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.lamps"), d.getInt("lamps") + " / " + d.getInt("lampTarget"), x, ly, w, PanelKit.TEXT);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.time"), Component.translatable(d.getBoolean("night") ? "tcgshop.park.ov.night" : "tcgshop.park.ov.day").getString(),
                x, ly, w, PanelKit.TEXT);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.invested"), money(d.getLong("invested")), x, ly, w, PanelKit.TEXT);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.asset"), money(d.getLong("asset")), x, ly, w, PanelKit.GOLD);
        ly += 11;
        // C7 part 2: the park-wide multipliers
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.draw"), "x" + f2(d.getDouble("draw")), x, ly, w, PanelKit.CYAN);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.vmult"), "x" + f2(d.getDouble("vMult")), x, ly, w, PanelKit.CYAN);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.decor"), "+" + f2(d.getDouble("decorRating")) + " / " + f2(d.getDouble("decorCap")), x, ly, w, PanelKit.TEXT);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.income_mult"), "x" + f2(d.getDouble("allMult")) + " · " + Component.translatable("tcgshop.park.ov.rides_mult").getString()
                + " x" + f2(d.getDouble("rideMult") * d.getDouble("spend") * d.getDouble("allMult")), x, ly, w, PanelKit.GOOD);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.happening"), happening(d).getString(), x, ly, w, PanelKit.GOLD);
        ly += 16;
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.park.ov.how").withStyle(ChatFormatting.BOLD), x, ly, PanelKit.GOLD, false);
        ly += 12;
        PanelKit.wrap(ctx, how, x, ly, w, PanelKit.SOFT, Integer.MAX_VALUE);
        ctx.disableScissor();
    }

    // ---------------------------------------------------------------- rides

    private void rides(GuiGraphics ctx, CompoundTag d, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        if (l.isEmpty()) {
            PanelKit.wrap(ctx, Component.translatable("tcgshop.park.no_structures"), x + 4, y + 4, w - 8, PanelKit.SOFT, y + h);
            return;
        }
        int top = y, bottom = y + h;
        int total = 0;
        for (int i = 0; i < l.size(); i++) total += (isRide(l.getCompound(i)) ? 92 : 30) + 4;
        scroll = PanelKit.clampScroll(scroll, total, h);
        ctx.enableScissor(x, top, x + w, bottom);
        int cy = y - (int) scroll;
        java.util.List<Runnable> later = new java.util.ArrayList<>();
        for (int i = 0; i < l.size(); i++) {
            CompoundTag e = l.getCompound(i);
            boolean ride = isRide(e);
            int ch = ride ? 92 : 30;
            if (cy + ch >= top && cy <= bottom) {
                if (ride) rideCard(ctx, d, e, x, cy, w, ch, mx, my, later, top, bottom);
                else {
                    PanelKit.card(ctx, x, cy, w, ch, PanelKit.PURPLE);
                    ParkKind k = ParkKind.byId(e.getString("k"));
                    if (k != null) ctx.renderItem(new ItemStack(ParkBlocks.ITEMS.get(k)), x + 4, cy + 7);
                    ctx.drawString(PanelKit.font(), kindName(e.getString("k")), x + 24, cy + 5, PanelKit.TEXT, false);
                    PanelKit.small(ctx, Component.translatable("tcgshop.park.at", e.getInt("x"), e.getInt("y"), e.getInt("z")), x + 24, cy + 17, w - 120, PanelKit.MUTED);
                    String inc = money(e.getLong("inc"));
                    if (k != null && k.decor()) PanelKit.small(ctx, Component.translatable("tcgshop.park.decor_card", ParkStructureItem.num(ParkStructureItem.clientCfg, "draw", k.ordinal(), Math.round(k.draw() * 100)) + "%"), x + w - 100, cy + 17, 96, PanelKit.CYAN);
                    else PanelKit.small(ctx, Component.translatable("tcgshop.park.earned", inc), x + w - 100, cy + 17, 96, PanelKit.GOOD);
                }
            }
            cy += ch + 4;
        }
        ctx.disableScissor();
        for (Runnable r : later) r.run();
    }

    private static boolean isRide(CompoundTag e) {
        ParkKind k = ParkKind.byId(e.getString("k"));
        return k != null && k.ride();
    }

    private void rideCard(GuiGraphics ctx, CompoundTag d, CompoundTag e, int x, int y, int w, int h, int mx, int my, java.util.List<Runnable> later, int top, int bottom) {
        boolean broken = e.getBoolean("broken"), op = e.getBoolean("op"), closed = e.getBoolean("closed");
        int outline = broken ? PanelKit.BAD : !op || closed ? PanelKit.WARN : PanelKit.GOOD;
        PanelKit.card(ctx, x, y, w, h, outline);
        String kid = e.getString("k");
        ParkKind k = ParkKind.byId(kid);
        if (k != null) ctx.renderItem(new ItemStack(ParkBlocks.ITEMS.get(k)), x + 4, y + 4);
        ctx.drawString(PanelKit.font(), kindName(kid).copy().withStyle(ChatFormatting.BOLD), x + 24, y + 4, PanelKit.TEXT, false);
        String st = broken ? (e.contains("rep") ? "repairing" : "broken") : !op ? "no_operator" : closed ? "closed" : "running";
        Component stc = Component.translatable("tcgshop.park.state." + st);
        int sw = PanelKit.font().width(stc);
        ctx.drawString(PanelKit.font(), stc, x + w - sw - 6, y + 4, outline, false);
        PanelKit.small(ctx, Component.translatable("tcgshop.park.at", e.getInt("x"), e.getInt("y"), e.getInt("z")), x + 24, y + 14, w - 30, PanelKit.MUTED);
        // condition bar + numbers
        double cond = e.getDouble("cond");
        PanelKit.small(ctx, Component.translatable("tcgshop.park.cond", Math.round(cond)), x + 6, y + 23, 70, PanelKit.SOFT);
        Ui.progress(ctx, x + 6, y + 31, 66, 4, (float) (cond / 100), cond > 60 ? PanelKit.GOOD : cond > 30 ? PanelKit.WARN : PanelKit.BAD);
        PanelKit.small(ctx, Component.translatable("tcgshop.park.pop", Math.round(e.getDouble("pop"))), x + 80, y + 23, 80, PanelKit.SOFT);
        PanelKit.small(ctx, Component.translatable("tcgshop.park.per_hour", Math.round(e.getDouble("perHour"))), x + 80, y + 31, 90, PanelKit.SOFT);
        PanelKit.small(ctx, Component.translatable("tcgshop.park.queue", Math.round(e.getDouble("q"))), x + 168, y + 23, w - 172, PanelKit.SOFT);
        PanelKit.small(ctx, Component.translatable("tcgshop.park.earned", money(e.getLong("inc"))), x + 168, y + 31, w - 172, PanelKit.GOOD);
        int sid = e.getInt("id");
        // row 1: operator, open/close, repair or service, ticket
        int by = y + 40, bh = 14;
        int bw = (w - 12 - 9) / 4;
        long opHire = d.getLong("opHire");
        int bx = x + 6;
        if (op) addButton(ctx, later, bx, by, bw, bh, Component.translatable("tcgshop.park.op_fire"), mx, my, true, 0xFF7A2A3A, top, bottom, "op_fire" + sid,
                true, 0, () -> ParkClient.send("park_ride", t -> { t.putInt("sid", sid); t.putString("op", "fire"); }));
        else addButton(ctx, later, bx, by, bw, bh, Component.translatable("tcgshop.park.op_hire", money(opHire)), mx, my, true, PanelKit.GREEN, top, bottom,
                "op_hire" + sid, false, opHire, () -> ParkClient.send("park_ride", t -> { t.putInt("sid", sid); t.putString("op", "hire"); t.putLong("price", opHire); }));
        bx += bw + 3;
        addButton(ctx, later, bx, by, bw, bh, Component.translatable(closed ? "tcgshop.park.ride_open" : "tcgshop.park.ride_close"), mx, my, true, 0xFF3A3F5C, top, bottom,
                "tog" + sid, false, 0, () -> ParkClient.send("park_ride", t -> { t.putInt("sid", sid); t.putString("op", "toggle"); }));
        bx += bw + 3;
        if (broken) {
            long cost = e.getLong("repair");
            addButton(ctx, later, bx, by, bw, bh, Component.translatable("tcgshop.park.repair", money(cost)), mx, my, true, PanelKit.ACCENT, top, bottom, "rep" + sid,
                    false, cost, () -> ParkClient.send("park_ride", t -> { t.putInt("sid", sid); t.putString("op", "repair"); t.putLong("price", cost); }));
        } else {
            long cost = e.getLong("service");
            addButton(ctx, later, bx, by, bw, bh, Component.translatable("tcgshop.park.service", money(cost)), mx, my, cost > 0, PanelKit.ACCENT, top, bottom, "srv" + sid,
                    false, cost, () -> ParkClient.send("park_ride", t -> { t.putInt("sid", sid); t.putString("op", "service"); t.putLong("price", cost); }));
        }
        bx += bw + 3;
        long tk = e.getLong("tk"), step = Math.max(1, e.getLong("tkDef") / 10);
        addButton(ctx, later, bx, by, 12, bh, Component.literal("-"), mx, my, true, 0xFF3A3F5C, top, bottom, "tk-" + sid, false, 0,
                () -> ParkClient.send("park_ride", t -> { t.putInt("sid", sid); t.putString("op", "ticket"); t.putLong("value", tk - step); }));
        Ui.text(ctx, Component.literal(money(tk)), bx + 12, by + 3, bw - 24, 10, PanelKit.GOLD, false);
        addButton(ctx, later, bx + bw - 12, by, 12, bh, Component.literal("+"), mx, my, true, 0xFF3A3F5C, top, bottom, "tk+" + sid, false, 0,
                () -> ParkClient.send("park_ride", t -> { t.putInt("sid", sid); t.putString("op", "ticket"); t.putLong("value", tk + step); }));
        // row 2: upgrades
        int[] lv = e.getIntArray("lv");
        long[] up = e.getLongArray("up");
        int uy = by + 18, uw = (w - 12 - 9) / 4;
        for (int tr = 0; tr < 4 && tr < lv.length && tr < up.length; tr++) {
            int track = tr;
            long price = up[tr];
            int ux = x + 6 + tr * (uw + 3);
            Component label = price > 0 ? Component.translatable("tcgshop.park.track_short." + tr, lv[tr], money(price))
                    : Component.translatable("tcgshop.park.track_max." + tr, lv[tr]);
            addButton(ctx, later, ux, uy, uw, 14, label, mx, my, price > 0, 0xFF4A3590, top, bottom, "up" + tr + "_" + sid, false, price,
                    () -> ParkClient.send("park_ride", t -> { t.putInt("sid", sid); t.putString("op", "up"); t.putInt("track", track); t.putLong("price", price); }));
        }
        PanelKit.small(ctx, Component.translatable("tcgshop.park.track_hint"), x + 6, uy + 18, w - 12, PanelKit.MUTED);
    }

    /** Draws a button now and adds its click area later (outside the scissor), clipped to [top, bottom). */
    private void addButton(GuiGraphics ctx, java.util.List<Runnable> later, int x, int y, int w, int h, Component label, int mx, int my, boolean enabled, int color,
                           int top, int bottom, String key, boolean confirm, long price, Runnable action) {
        boolean pay = price > 0, needsSecond = pay || confirm;
        boolean armed = enabled && needsSecond && arm.armed(key);
        Component l = armed ? (pay ? Component.translatable("tcgshop.empire.kit.again", money(price)) : Component.translatable("tcgshop.empire.kit.sure")) : label;
        Ui.button(ctx, x, y, w, h, Component.literal(Ui.ellipsis(l.getString(), w - 4)), mx, my, enabled, armed ? PanelKit.ARMED : color);
        if (!enabled) return;
        later.add(() -> PanelKit.clipped(sinkRef, x, y, w, h, top, bottom, () -> { if (!needsSecond || arm.click(key)) action.run(); }));
    }

    /** The sink of the current frame (set in render before the tabs draw). */
    private UpgradesPanel.Sink sinkRef;

    // ---------------------------------------------------------------- build

    private void build(GuiGraphics ctx, CompoundTag d, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        int top = y, bottom = y + h;
        ListTag shop = d.getList("shop", Tag.TAG_COMPOUND);
        int zoneH = 50;
        int total = zoneH + 6 + shop.size() * 30;
        scroll = PanelKit.clampScroll(scroll, total, h);
        ctx.enableScissor(x, top, x + w, bottom);
        java.util.List<Runnable> later = new java.util.ArrayList<>();
        int cy = y - (int) scroll;
        // zone
        PanelKit.card(ctx, x, cy, w, zoneH, PanelKit.CYAN);
        if (!d.contains("zone")) {
            long price = d.getLong("createPrice");
            int side = d.getInt("firstSide");
            PanelKit.wrap(ctx, Component.translatable("tcgshop.park.zone.none", side, side), x + 6, cy + 4, w - 12, PanelKit.SOFT, cy + 30);
            int fy = cy;
            Component lbl = Component.translatable("tcgshop.park.zone.create", side, side, price > 0 ? money(price) : Component.translatable("tcgshop.park.free").getString());
            addButton(ctx, later, x + 6, fy + 31, w - 12, 15, lbl, mx, my, true, PanelKit.GREEN, top, bottom, "zone", false, price,
                    () -> ParkClient.send("park_zone", t -> t.putLong("price", price)));
        } else {
            CompoundTag z = d.getCompound("zone");
            int side = z.getInt("side");
            ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.park.zone.info", side, side, z.getInt("x"), z.getInt("z")), x + 6, cy + 4, PanelKit.TEXT, false);
            PanelKit.small(ctx, Component.literal(z.getString("dim")), x + 6, cy + 15, w - 12, PanelKit.MUTED);
            int bw = (w - 12 - 6) / 3, fy = cy + 28;
            addButton(ctx, later, x + 6, fy, bw, 15, Component.translatable("tcgshop.park.zone.border"), mx, my, true, 0xFF3A3F5C, top, bottom, "border", false, 0,
                    () -> ParkClient.send("park_border", null));
            if (z.contains("nextSide")) {
                long np = z.getLong("nextPrice");
                int ns = z.getInt("nextSide");
                addButton(ctx, later, x + 9 + bw, fy, bw, 15, Component.translatable("tcgshop.park.zone.grow", ns, money(np)), mx, my, true, PanelKit.ACCENT, top, bottom,
                        "grow", false, Math.max(1, np), () -> ParkClient.send("park_grow", t -> t.putLong("price", np)));
            } else Ui.text(ctx, Component.translatable("tcgshop.park.zone.max"), x + 9 + bw, fy + 3, bw, 10, PanelKit.MUTED, false);
            boolean empty = d.getList("list", Tag.TAG_COMPOUND).isEmpty();
            addButton(ctx, later, x + 12 + 2 * bw, fy, bw, 15, Component.translatable("tcgshop.park.zone.remove"), mx, my, empty, 0xFF7A2A3A, top, bottom, "rmzone",
                    true, 0, () -> ParkClient.send("park_move", null));
        }
        cy += zoneH + 6;
        long wallet = d.getLong("wallet");
        for (int i = 0; i < shop.size(); i++) {
            CompoundTag e = shop.getCompound(i);
            String item = e.getString("item");
            long price = e.getLong("price");
            int count = e.getInt("count"), placed = e.getInt("placed"), max = e.getInt("max");
            if (cy + 26 >= top && cy <= bottom) {
                PanelKit.card(ctx, x, cy, w, 26, PanelKit.PURPLE);
                ParkKind k = ParkKind.byId(item);
                ItemStack icon = k != null ? new ItemStack(ParkBlocks.ITEMS.get(k)) : new ItemStack(item.equals("path") ? ParkBlocks.PATH_ITEM : ParkBlocks.LAMP_ITEM);
                ctx.renderItem(icon, x + 4, cy + 5);
                Component name = k != null ? kindName(item) : Component.translatable("tcgshop.park.bundle." + item, count);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(name.getString(), w - 120), x + 24, cy + 4, PanelKit.TEXT, false);
                Component sub = k != null ? Component.translatable("tcgshop.park.placed_of", placed, max) : Component.translatable("tcgshop.park.in_park", placed);
                PanelKit.small(ctx, sub, x + 24, cy + 15, w - 120, PanelKit.MUTED);
                int bw = 86, bx = x + w - bw - 4, fy = cy + 5;
                addButton(ctx, later, bx, fy, bw, 16, Component.translatable("tcgshop.park.buy", money(price)), mx, my, wallet >= price, PanelKit.ACCENT, top, bottom,
                        "buy_" + item, false, Math.max(1, price), () -> ParkClient.send("park_buy", t -> { t.putString("item", item); t.putLong("price", price); }));
            }
            cy += 30;
        }
        ctx.disableScissor();
        for (Runnable r : later) r.run();
    }

    // ---------------------------------------------------------------- staff

    private void staff(GuiGraphics ctx, CompoundTag d, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        java.util.List<Runnable> later = new java.util.ArrayList<>();
        int top = y, bottom = y + h;
        int ly = y;
        String[][] roles = {{"mech", "mechHire", "mechWage", "maxMech"}, {"masc", "mascHire", "mascWage", "maxMasc"}};
        for (String[] r : roles) {
            String role = r[0];
            int n = d.getInt(role), max = d.getInt(r[3]);
            long hire = d.getLong(r[1]), wage = d.getLong(r[2]);
            PanelKit.card(ctx, x, ly, w, 44, PanelKit.PURPLE);
            ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.park.staff." + role).withStyle(ChatFormatting.BOLD), x + 6, ly + 4, PanelKit.TEXT, false);
            ctx.drawString(PanelKit.font(), n + " / " + max, x + w - 40, ly + 4, PanelKit.GOLD, false);
            Component desc = role.equals("mech") ? Component.translatable("tcgshop.park.staff.mech_desc", String.format(Locale.ROOT, "%.1f", d.getDouble("repairHours")))
                    : Component.translatable("tcgshop.park.staff.masc_desc", String.format(Locale.ROOT, "%.2f", d.getDouble("mascRating")));
            PanelKit.small(ctx, desc, x + 6, ly + 15, w - 12, PanelKit.SOFT);
            PanelKit.small(ctx, Component.translatable("tcgshop.park.staff.wage", money(wage)), x + 6, ly + 24, w - 12, PanelKit.MUTED);
            int bw = 90;
            addButton(ctx, later, x + w - 2 * bw - 9, ly + 26, bw, 14, Component.translatable("tcgshop.park.staff.fire"), mx, my, n > 0, 0xFF7A2A3A, top, bottom,
                    "fire_" + role, true, 0, () -> ParkClient.send("park_staff", t -> { t.putString("role", role); t.putInt("delta", -1); }));
            addButton(ctx, later, x + w - bw - 6, ly + 26, bw, 14, Component.translatable("tcgshop.park.staff.hire", money(hire)), mx, my, n < max, PanelKit.GREEN, top, bottom,
                    "hire_" + role, false, Math.max(1, hire), () -> ParkClient.send("park_staff", t -> { t.putString("role", role); t.putInt("delta", 1); t.putLong("price", hire); }));
            ly += 48;
        }
        int ops = 0, rides = 0;
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) if (isRide(l.getCompound(i))) { rides++; if (l.getCompound(i).getBoolean("op")) ops++; }
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.staff.ops"), ops + " / " + rides, x, ly, w, PanelKit.TEXT);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.staff.op_cost"), money(d.getLong("opHire")) + " + " + money(d.getLong("opWage")) + "/d", x, ly, w, PanelKit.MUTED);
        ly += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.ov.wages"), money(d.getLong("wages")), x, ly, w, PanelKit.BAD);
        ly += 14;
        PanelKit.wrap(ctx, Component.translatable("tcgshop.park.staff.info"), x, ly, w, PanelKit.SOFT, bottom);
        for (Runnable r : later) r.run();
    }

    // ---------------------------------------------------------------- prices

    private void prices(GuiGraphics ctx, CompoundTag d, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        java.util.List<Runnable> later = new java.util.ArrayList<>();
        int top = y, bottom = y + h, ly = y;
        long entry = d.getLong("entry"), def = d.getLong("entryDef");
        // every stand type (C7 part 2: food court, gift emporium and hotel too); scrolls when they do not fit
        ListTag stands = d.getList("stands", Tag.TAG_COMPOUND);
        Component info = Component.translatable("tcgshop.park.price.info");
        int content = 40 * (1 + stands.size()) + 4 + PanelKit.wrapHeight(info, w);
        scroll = PanelKit.clampScroll(scroll, content, h);
        ctx.enableScissor(x - 2, top, x + w + 2, bottom);
        ly = y - (int) scroll;
        ly = priceRow(ctx, later, "entry", Component.translatable("tcgshop.park.price.entry"), entry, Math.max(1, def / 10), 0, d.getLong("entryMax"),
                Component.translatable("tcgshop.park.price.entry_hint", money(d.getLong("entryFair")), Math.round(d.getDouble("entryFactor") * 100) + "%"), x, ly, w, mx, my, top, bottom);
        for (int i = 0; i < stands.size(); i++) {
            CompoundTag e = stands.getCompound(i);
            long v = e.getLong("price"), sdef = e.getLong("def");
            String kid = e.getString("k");
            Component label = Component.translatable("tcgshop.park.price.stand", kindName(kid));
            Component hint = e.getInt("n") > 0 ? Component.translatable("tcgshop.park.price.stand_hint2", Math.round(e.getDouble("share") * 100) + "%", e.getInt("n"),
                    Math.round(e.getDouble("perHour") * e.getInt("n"))) : Component.translatable("tcgshop.park.price.none_placed");
            ly = priceRow(ctx, later, e.getString("which"), label, v, Math.max(1, sdef / 10), Math.max(1, sdef / 4), sdef * 4, hint, x, ly, w, mx, my, top, bottom);
        }
        PanelKit.wrap(ctx, info, x, ly + 2, w, PanelKit.SOFT, Integer.MAX_VALUE);
        ctx.disableScissor();
        for (Runnable r : later) r.run();
    }

    private static String f2(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    private static String hours(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    /** What is going on now: festival, random event, or nothing. */
    private static Component happening(CompoundTag d) {
        int f = d.getInt("fest"), ev = d.getInt("ev");
        if (f >= 0) return Component.translatable("tcgshop.park.now.fest", Component.translatable("tcgshop.park.fest." + f), hours(d.getDouble("festLeft")));
        if (ev >= 0) return Component.translatable("tcgshop.park.now.event", Component.translatable("tcgshop.park.event." + ev), hours(d.getDouble("evLeft")));
        return Component.translatable("tcgshop.park.now.none");
    }

    // ---------------------------------------------------------------- upgrades (C7 part 2)

    private void upgrades(GuiGraphics ctx, CompoundTag d, int x, int y, int w, int h, int mx, int my) {
        int top = y, bottom = y + h;
        ListTag pup = d.getList("pup", Tag.TAG_COMPOUND), th = d.getList("themes", Tag.TAG_COMPOUND);
        int total = 12 + pup.size() * 34 + 16 + th.size() * 34 + 40;
        scroll = PanelKit.clampScroll(scroll, total, h);
        java.util.List<Runnable> later = new java.util.ArrayList<>();
        ctx.enableScissor(x, top, x + w, bottom);
        int cy = y - (int) scroll;
        long wallet = d.getLong("wallet");
        int max = d.getInt("pupMax");
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.park.up.park").withStyle(ChatFormatting.BOLD), x + 2, cy, PanelKit.GOLD, false);
        cy += 12;
        for (int i = 0; i < pup.size(); i++) {
            CompoundTag e = pup.getCompound(i);
            int lv = e.getInt("lv");
            long price = e.getLong("price");
            double eff = e.getDouble("eff");
            if (cy + 30 >= top && cy <= bottom) {
                PanelKit.card(ctx, x, cy, w, 30, PanelKit.PURPLE);
                ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.park.pup." + i).withStyle(ChatFormatting.BOLD), x + 6, cy + 4, PanelKit.TEXT, false);
                ctx.drawString(PanelKit.font(), lv + " / " + max, x + w - 132, cy + 4, PanelKit.GOLD, false);
                Component desc = i == 3 ? Component.translatable("tcgshop.park.pup.desc.3", PanelKit.pct(eff), f2(d.getDouble("showsRating")))
                        : Component.translatable("tcgshop.park.pup.desc." + i, PanelKit.pct(eff));
                PanelKit.small(ctx, desc, x + 6, cy + 16, w - 112, PanelKit.SOFT);
                int idx = i;
                Component label = price > 0 ? Component.translatable("tcgshop.park.buy", money(price)) : Component.translatable("tcgshop.park.up.max");
                addButton(ctx, later, x + w - 94, cy + 8, 88, 15, label, mx, my, price > 0 && wallet >= price, PanelKit.ACCENT, top, bottom, "pup" + i, false,
                        Math.max(1, price), () -> ParkClient.send("park_pup", t -> { t.putInt("track", idx); t.putLong("price", price); }));
            }
            cy += 34;
        }
        cy += 4;
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.park.up.themes").withStyle(ChatFormatting.BOLD), x + 2, cy, PanelKit.GOLD, false);
        cy += 12;
        int tmax = d.getInt("themeMax");
        for (int i = 0; i < th.size(); i++) {
            CompoundTag e = th.getCompound(i);
            int lv = e.getInt("lv");
            long price = e.getLong("price");
            boolean lm = e.getBoolean("landmark");
            if (cy + 30 >= top && cy <= bottom) {
                PanelKit.card(ctx, x, cy, w, 30, lm ? PanelKit.CYAN : 0xFF3A3F5C);
                ParkKind lk = ParkKind.byId(e.getString("lmk"));
                if (lk != null) ctx.renderItem(new ItemStack(ParkBlocks.ITEMS.get(lk)), x + 4, cy + 7);
                ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.park.theme." + e.getString("id")).withStyle(ChatFormatting.BOLD), x + 24, cy + 4, PanelKit.TEXT, false);
                ctx.drawString(PanelKit.font(), lv + " / " + tmax, x + w - 132, cy + 4, PanelKit.GOLD, false);
                Component desc = lm ? Component.translatable("tcgshop.park.theme.desc", Component.translatable("tcgshop.park.theme." + e.getString("id") + ".rides"), "x" + f2(e.getDouble("mult")))
                        : Component.translatable("tcgshop.park.theme.need", lk == null ? Component.empty() : kindName(lk.id));
                PanelKit.small(ctx, desc, x + 24, cy + 16, w - 130, lm ? PanelKit.SOFT : PanelKit.WARN);
                int idx = i;
                Component label = price > 0 ? Component.translatable("tcgshop.park.buy", money(price)) : Component.translatable("tcgshop.park.up.max");
                addButton(ctx, later, x + w - 94, cy + 8, 88, 15, label, mx, my, lm && price > 0 && wallet >= price, PanelKit.ACCENT, top, bottom, "theme" + i, false,
                        Math.max(1, price), () -> ParkClient.send("park_theme", t -> { t.putInt("theme", idx); t.putLong("price", price); }));
            }
            cy += 34;
        }
        PanelKit.wrap(ctx, Component.translatable("tcgshop.park.up.info", PanelKit.pct(d.getDouble("themeEffect"))), x + 2, cy, w - 4, PanelKit.MUTED, Integer.MAX_VALUE);
        ctx.disableScissor();
        for (Runnable r : later) r.run();
    }

    // ---------------------------------------------------------------- events (C7 part 2)

    /** Why no festival can start now (the server refuses the same states in ParkNet.festival), or null. */
    @org.jetbrains.annotations.Nullable
    private static Component festBlock(CompoundTag d) {
        if (!d.contains("zone")) return null;
        if (d.getBoolean("closed")) return Component.translatable("tcgshop.park.err.fest_closed");
        if (d.getBoolean("bankrupt")) return Component.translatable("tcgshop.park.err.fest_bankrupt");
        if (d.getDouble("rating") <= 0) return Component.translatable("tcgshop.park.err.fest_no_stars");
        return null;
    }

    private void events(GuiGraphics ctx, CompoundTag d, int x, int y, int w, int h, int mx, int my) {
        int top = y, bottom = y + h;
        ListTag fests = d.getList("fests", Tag.TAG_COMPOUND);
        Component info = Component.translatable("tcgshop.park.ev.info", f2(d.getDouble("evChance")));
        int total = 46 + 14 + fests.size() * 34 + 6 + PanelKit.wrapHeight(info, w - 4);
        scroll = PanelKit.clampScroll(scroll, total, h);
        java.util.List<Runnable> later = new java.util.ArrayList<>();
        ctx.enableScissor(x, top, x + w, bottom);
        int cy = y - (int) scroll;
        // now
        int f = d.getInt("fest"), ev = d.getInt("ev");
        PanelKit.card(ctx, x, cy, w, 40, f >= 0 ? PanelKit.GOLD : ev >= 0 ? PanelKit.CYAN : 0xFF3A3F5C);
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.park.ev.now").withStyle(ChatFormatting.BOLD), x + 6, cy + 4, PanelKit.TEXT, false);
        PanelKit.small(ctx, happening(d), x + 6, cy + 16, w - 12, PanelKit.GOLD);
        Component sub;
        if (f >= 0 && ev >= 0) sub = Component.translatable("tcgshop.park.now.event", Component.translatable("tcgshop.park.event." + ev), hours(d.getDouble("evLeft")));
        else if (f < 0 && festBlock(d) != null) sub = festBlock(d);
        else if (d.getDouble("festCd") > 0) sub = Component.translatable("tcgshop.park.ev.cooldown", hours(d.getDouble("festCd")));
        else if (d.getInt("lastEv") >= 0) sub = Component.translatable("tcgshop.park.ev.last", Component.translatable("tcgshop.park.event." + d.getInt("lastEv")));
        else sub = Component.empty();
        PanelKit.small(ctx, sub, x + 6, cy + 27, w - 12, PanelKit.MUTED);
        cy += 46;
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.park.ev.festivals").withStyle(ChatFormatting.BOLD), x + 2, cy, PanelKit.GOLD, false);
        cy += 14;
        long wallet = d.getLong("wallet");
        boolean can = f < 0 && d.getDouble("festCd") <= 0 && d.contains("zone") && festBlock(d) == null;
        for (int i = 0; i < fests.size(); i++) {
            CompoundTag e = fests.getCompound(i);
            long price = e.getLong("price");
            if (cy + 30 >= top && cy <= bottom) {
                PanelKit.card(ctx, x, cy, w, 30, f == i ? PanelKit.GOLD : PanelKit.PURPLE);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.park.fest." + i).getString(), w - 104), x + 6, cy + 4, PanelKit.TEXT, false);
                int theme = e.getInt("theme");
                String themeTxt = theme >= 0 && theme < ParkKind.THEMES.length ? " · " + Component.translatable("tcgshop.park.fest.theme_bonus",
                        Component.translatable("tcgshop.park.theme." + ParkKind.THEMES[theme]), "x" + f2(e.getDouble("tm"))).getString() : "";
                PanelKit.small(ctx, Component.literal(Component.translatable("tcgshop.park.fest.desc", e.getInt("hours"), "x" + f2(e.getDouble("vis")),
                        "x" + f2(e.getDouble("spend"))).getString() + themeTxt), x + 6, cy + 16, w - 108, PanelKit.SOFT);
                int idx = i;
                addButton(ctx, later, x + w - 94, cy + 8, 88, 15, Component.translatable("tcgshop.park.fest.start", money(price)), mx, my, can && wallet >= price,
                        PanelKit.ACCENT, top, bottom, "fest" + i, false, Math.max(1, price),
                        () -> ParkClient.send("park_fest", t -> { t.putInt("fest", idx); t.putLong("price", price); }));
            }
            cy += 34;
        }
        cy += 2;
        PanelKit.wrap(ctx, info, x + 2, cy, w - 4, PanelKit.MUTED, Integer.MAX_VALUE);
        ctx.disableScissor();
        for (Runnable r : later) r.run();
    }

    private int priceRow(GuiGraphics ctx, java.util.List<Runnable> later, String which, Component label, long v, long step, long min, long max, Component hint,
                         int x, int y, int w, int mx, int my, int top, int bottom) {
        PanelKit.card(ctx, x, y, w, 36, PanelKit.PURPLE);
        ctx.drawString(PanelKit.font(), label, x + 6, y + 4, PanelKit.TEXT, false);
        PanelKit.small(ctx, hint, x + 6, y + 15, w - 120, PanelKit.MUTED);
        int bx = x + w - 112;
        addButton(ctx, later, bx, y + 8, 16, 16, Component.literal("-"), mx, my, v > min, 0xFF3A3F5C, top, bottom, which + "-", false, 0,
                () -> ParkClient.send("park_price", t -> { t.putString("which", which); t.putLong("value", Math.max(min, v - step)); }));
        Ui.text(ctx, Component.literal(PriceService.format(v)), bx + 16, y + 12, 72, 10, PanelKit.GOLD, false);
        addButton(ctx, later, bx + 88, y + 8, 16, 16, Component.literal("+"), mx, my, v < max, 0xFF3A3F5C, top, bottom, which + "+", false, 0,
                () -> ParkClient.send("park_price", t -> { t.putString("which", which); t.putLong("value", Math.min(max, v + step)); }));
        return y + 40;
    }
}
