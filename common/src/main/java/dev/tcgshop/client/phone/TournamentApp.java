package dev.tcgshop.client.phone;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.social.Tournament;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * 1.2 phone «Tournaments» app (server: dev.tcgshop.social.Tournaments). Left: host button and the server's tournaments.
 * Right: the selected one (prize, fee, seats, Join / Leave / Start / Cancel, the bracket and «Play my match») or the
 * «Host a tournament» form (difficulty, 4 or 8 seats, money or a card from the General Binder, live fee preview).
 * Refreshed every 2 s while open; every action is validated by the server.
 */
public final class TournamentApp {
    private static final int SURF = 0xF0171A26, SURF2 = 0xF01F2333, LINE = 0xFF2C3149;
    private static final int GOLD = 0xFFFFD34D, ME = 0xFF4EE2EC, GOOD = 0xFF6BE07B, BAD = 0xFFFF6B6B, ACCENT = 0xFFE0A030;
    private static final long[] PRESETS = {1_000, 5_000, 10_000, 25_000, 50_000, 100_000, 500_000, 1_000_000};

    private double lastRequest;
    private double listScroll, cardScroll;
    private int selected = -1;
    private boolean creating;
    private int diff = 1, size = 4;
    private boolean cardPrize;
    private long money = 10_000;
    private String cardKey = "";
    private double cancelArmed = -10;

    private static double now() { return System.nanoTime() / 1e9; }

    public void onEnter() {
        listScroll = 0;
        lastRequest = now();
        act("tour_sync", null);
    }

    public void scroll(double mouseX, double v, int splitX) {
        if (mouseX < splitX) listScroll -= v * 20;
        else cardScroll -= v * 20;
    }

    private static void act(String a, java.util.function.Consumer<CompoundTag> fill) {
        CompoundTag d = new CompoundTag();
        d.putString("a", a);
        if (fill != null) fill.accept(d);
        PhoneClient.send(d);
    }

    private static ItemStack stack(CompoundTag t, String key) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !t.contains(key, Tag.TAG_COMPOUND)) return ItemStack.EMPTY;
        return ItemStack.parse(mc.level.registryAccess(), t.getCompound(key)).orElse(ItemStack.EMPTY);
    }

    private static String fmt(long v) { return PriceService.format(v); }

    private static void para(GuiGraphics ctx, Font tr, Component text, int x, int y, int w, int color, int maxY) {
        for (FormattedCharSequence line : tr.split(text, w)) {
            if (y + 9 > maxY) return;
            ctx.drawString(tr, line, x, y, color, false);
            y += 10;
        }
    }

    /** The app's x of the left/right split (for the scroll wheel). */
    public static int split(int x, int w) {
        return x + Mth.clamp(Math.round(w * 0.34f), 140, 200);
    }

    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mouseX, int mouseY, UpgradesPanel.Sink sink) {
        if (now() - lastRequest > 2) {
            lastRequest = now();
            act("tour_sync", null);
        }
        Font tr = Minecraft.getInstance().font;
        CompoundTag d = PhoneAppsClient.tourney;
        if (d == null) {
            Ui.text(ctx, Component.translatable("tcgshop.tour.ui.loading"), x, y + h / 2 - 5, w, 10, Ui.MUTED, false);
            return;
        }
        ListTag list = d.getList("list", Tag.TAG_COMPOUND);
        int mine = d.getInt("mine");
        if (selected < 0 && mine >= 0 && !creating) selected = mine;
        // ---------------------------------------------------------------- left: list
        int lw = split(x, w) - x;
        Ui.roundedGradient(ctx, x, y, lw, h, 8, SURF2, SURF);
        Ui.roundedOutline(ctx, x, y, lw, h, 8, LINE);
        boolean canHost = d.getBoolean("on") && mine < 0;
        Ui.button(ctx, x + 6, y + 6, lw - 12, 18, Component.translatable("tcgshop.tour.ui.host"), mouseX, mouseY, canHost, ACCENT);
        if (canHost) sink.add(x + 6, y + 6, lw - 12, 18, () -> {
            creating = true;
            selected = -1;
            if (cardPrize) act("tour_cards", null);
        });
        int top = y + 30, rowH = 30;
        ctx.enableScissor(x + 1, top, x + lw - 1, y + h - 2);
        int ry = top - (int) listScroll;
        if (list.isEmpty()) para(ctx, tr, Component.translatable("tcgshop.tour.ui.none"), x + 8, ry + 4, lw - 16, Ui.MUTED, y + h);
        for (int i = list.size() - 1; i >= 0; i--) { // newest first
            CompoundTag t = list.getCompound(i);
            int id = t.getInt("id");
            boolean sel = !creating && selected == id, hov = Ui.in(mouseX, mouseY, x + 4, ry, lw - 8, rowH - 2) && mouseY >= top;
            Ui.rounded(ctx, x + 4, ry, lw - 8, rowH - 2, 4, sel ? 0x664E8BE8 : hov ? 0x33FFFFFF : 0x1AFFFFFF);
            if (t.getInt("id") == mine) Ui.roundedOutline(ctx, x + 4, ry, lw - 8, rowH - 2, 4, ME);
            String st = t.getString("state");
            int stc = st.equals("OPEN") ? GOOD : st.equals("RUNNING") ? GOLD : st.equals("FINISHED") ? 0xFF9AA0B8 : BAD;
            ctx.drawString(tr, Ui.ellipsis(Component.translatable("tcgshop.tour.ui.of", t.getString("host")).getString(), lw - 20), x + 9, ry + 3, 0xFFFFFFFF, false);
            String line = Component.translatable("tcgshop.tour.diff." + Tournament.DIFFICULTIES[Mth.clamp(t.getInt("diff"), 0, 2)]).getString()
                    + " · " + t.getList("seats", Tag.TAG_COMPOUND).size() + "/" + t.getInt("size");
            ctx.drawString(tr, line, x + 9, ry + 15, 0xFF9AA0B8, false);
            Component sc = Component.translatable("tcgshop.tour.state." + st.toLowerCase(java.util.Locale.ROOT));
            ctx.drawString(tr, sc, x + lw - 9 - tr.width(sc), ry + 15, stc, false);
            if (hov) sink.add(x + 4, ry, lw - 8, rowH - 2, () -> { creating = false; selected = id; cardScroll = 0; });
            // 2.3.0: controller hotspot (the sink area only exists under the mouse, so the D-pad needs the row itself)
            if (ry >= top && ry + rowH - 2 <= y + h - 2) dev.tcgshop.client.gamepad.Hotspots.add(ctx, x + 4, ry, lw - 8, rowH - 2);
            ry += rowH;
        }
        ctx.disableScissor();
        int content = ry + (int) listScroll - top;
        listScroll = Mth.clamp(listScroll, 0, Math.max(0, content - (h - 32)));
        // ---------------------------------------------------------------- right
        int px = x + lw + 6, pw = w - lw - 6;
        Ui.roundedGradient(ctx, px, y, pw, h, 8, SURF2, SURF);
        Ui.roundedOutline(ctx, px, y, pw, h, 8, LINE);
        if (!d.getBoolean("on")) { para(ctx, tr, Component.translatable("tcgshop.tour.off"), px + 10, y + 10, pw - 20, BAD, y + h); return; }
        if (creating) { createForm(ctx, tr, d, px, y, pw, h, mouseX, mouseY, sink); return; }
        CompoundTag t = null;
        for (int i = 0; i < list.size(); i++) if (list.getCompound(i).getInt("id") == selected) t = list.getCompound(i);
        if (t == null) {
            ctx.drawString(tr, Component.translatable("tcgshop.tour.ui.how").withStyle(ChatFormatting.BOLD), px + 10, y + 8, GOLD, false);
            para(ctx, tr, Component.translatable("tcgshop.tour.ui.help", Math.round(d.getDouble("share") * 100)), px + 10, y + 22, pw - 20, 0xFFB8BED6, y + h - 4);
            return;
        }
        details(ctx, tr, d, t, px, y, pw, h, mouseX, mouseY, sink);
    }

    // ------------------------------------------------------------------ details

    private void details(GuiGraphics ctx, Font tr, CompoundTag d, CompoundTag t, int px, int y, int pw, int h, int mouseX, int mouseY, UpgradesPanel.Sink sink) {
        int id = t.getInt("id");
        String st = t.getString("state");
        boolean hostMe = t.getBoolean("hostMe");
        ListTag seats = t.getList("seats", Tag.TAG_COMPOUND);
        boolean in = false;
        for (int i = 0; i < seats.size(); i++) in |= seats.getCompound(i).getBoolean("me");
        ctx.drawString(tr, Component.translatable("tcgshop.tour.ui.of", t.getString("host")).withStyle(ChatFormatting.BOLD), px + 10, y + 7, 0xFFFFFFFF, true);
        Component diffC = Component.translatable("tcgshop.tour.diff." + Tournament.DIFFICULTIES[Mth.clamp(t.getInt("diff"), 0, 2)]);
        Component info = Component.translatable("tcgshop.tour.ui.info", diffC, t.getInt("size"));
        ctx.drawString(tr, info, px + pw - 10 - tr.width(info), y + 7, 0xFF9AA0B8, false);
        // prize and fee
        int iy = y + 20;
        Ui.rounded(ctx, px + 8, iy, pw - 16, 24, 5, 0x22FFFFFF);
        ItemStack card = stack(t, "item");
        int tx = px + 14;
        if (!card.isEmpty()) { ctx.renderItem(card, px + 12, iy + 4); tx = px + 32; }
        Component prize = t.getBoolean("card") ? Component.translatable("tcgshop.tour.ui.prize_card", card.getHoverName(), fmt(t.getLong("value")))
                : Component.translatable("tcgshop.tour.ui.prize_money", fmt(t.getLong("value")));
        ctx.drawString(tr, Ui.ellipsis(prize.getString(), pw - (tx - px) - 100), tx, iy + 8, GOLD, false);
        Component fee = Component.translatable("tcgshop.tour.ui.fee", fmt(t.getLong("fee")));
        ctx.drawString(tr, fee, px + pw - 14 - tr.width(fee), iy + 8, 0xFFE4E8F4, false);
        int by = y + h - 26, bw = Math.min(130, (pw - 30) / 2);
        switch (st) {
            case "OPEN" -> {
                ctx.drawString(tr, Component.translatable("tcgshop.tour.ui.seats", seats.size(), t.getInt("size"), t.getInt("left")), px + 10, iy + 30, 0xFFB8BED6, false);
                int sy = iy + 42;
                for (int i = 0; i < seats.size(); i++) {
                    CompoundTag s = seats.getCompound(i);
                    int cx = px + 10 + (i % 2) * ((pw - 20) / 2), cy = sy + (i / 2) * 12;
                    if (cy + 10 > by - 4) break;
                    ctx.drawString(tr, (i + 1) + ". " + s.getString("n"), cx, cy, s.getBoolean("me") ? ME : 0xFFE4E8F4, false);
                }
                int free = t.getInt("size") - seats.size();
                if (free > 0 && sy + ((seats.size() + 1) / 2) * 12 + 10 < by - 4)
                    ctx.drawString(tr, Component.translatable("tcgshop.tour.ui.ai_fill", free), px + 10, sy + ((seats.size() + 1) / 2) * 12 + 2, Ui.MUTED, false);
                if (hostMe) {
                    Ui.button(ctx, px + 10, by, bw, 18, Component.translatable("tcgshop.tour.ui.start"), mouseX, mouseY, true, 0xFF2E9C5A);
                    sink.add(px + 10, by, bw, 18, () -> act("tour_start", c -> c.putInt("id", id)));
                    boolean armed = now() - cancelArmed < 3;
                    Ui.button(ctx, px + pw - 10 - bw, by, bw, 18, Component.translatable(armed ? "tcgshop.tour.ui.cancel_confirm" : "tcgshop.tour.ui.cancel"), mouseX, mouseY, true, 0xFFB3262E);
                    sink.add(px + pw - 10 - bw, by, bw, 18, () -> {
                        if (now() - cancelArmed < 3) { act("tour_cancel", c -> c.putInt("id", id)); cancelArmed = -10; }
                        else cancelArmed = now();
                    });
                } else if (in) {
                    Ui.button(ctx, px + pw - 10 - bw, by, bw, 18, Component.translatable("tcgshop.tour.ui.leave", fmt(t.getLong("fee"))), mouseX, mouseY, true, 0xFFB3262E);
                    sink.add(px + pw - 10 - bw, by, bw, 18, () -> act("tour_leave", c -> c.putInt("id", id)));
                } else {
                    boolean can = d.getInt("mine") < 0 && seats.size() < t.getInt("size");
                    Ui.button(ctx, px + pw - 10 - bw, by, bw, 18, Component.translatable("tcgshop.tour.ui.join", fmt(t.getLong("fee"))), mouseX, mouseY, can, 0xFF2E9C5A);
                    if (can) sink.add(px + pw - 10 - bw, by, bw, 18, () -> act("tour_join", c -> c.putInt("id", id)));
                }
            }
            case "CANCELLED" -> {
                ctx.drawString(tr, Component.translatable("tcgshop.tour.state.cancelled").withStyle(ChatFormatting.BOLD), px + 10, iy + 32, BAD, false);
                if (!t.getString("why").isEmpty()) para(ctx, tr, Component.translatable(t.getString("why")), px + 10, iy + 44, pw - 20, 0xFFB8BED6, y + h);
                para(ctx, tr, Component.translatable("tcgshop.tour.ui.refunded"), px + 10, iy + 58, pw - 20, Ui.MUTED, y + h);
            }
            default -> { // RUNNING / FINISHED: the bracket
                boolean running = st.equals("RUNNING");
                int bottom = running && t.getInt("myDuel") >= 0 ? by - 4 : y + h - 6;
                bracket(ctx, tr, t, px + 8, iy + 30, pw - 16, bottom - iy - 30);
                if (running && t.getInt("myDuel") >= 0) {
                    CompoundTag du = t.getList("duels", Tag.TAG_COMPOUND).getCompound(t.getInt("myDuel"));
                    int me = -1;
                    for (int i = 0; i < seats.size(); i++) if (seats.getCompound(i).getBoolean("me")) me = i;
                    int opp = du.getInt("a") == me ? du.getInt("b") : du.getInt("a");
                    boolean myReady = du.getInt("a") == me ? du.getBoolean("ra") : du.getBoolean("rb");
                    String oppName = opp >= 0 && opp < seats.size() ? seats.getCompound(opp).getString("n") : "?";
                    int status = du.getInt("s");
                    Component label = status == Tournament.PLAYING ? Component.translatable("tcgshop.tour.ui.playing", oppName)
                            : myReady ? Component.translatable("tcgshop.tour.ui.waiting_opp", oppName, du.getInt("left"))
                            : Component.translatable("tcgshop.tour.ui.play", oppName, du.getInt("left"));
                    boolean can = status == Tournament.WAITING && !myReady;
                    Ui.button(ctx, px + 10, by, pw - 20, 18, label, mouseX, mouseY, can, 0xFF2E9C5A);
                    if (can) sink.add(px + 10, by, pw - 20, 18, () -> act("tour_play", null));
                }
            }
        }
    }

    /** Columns per round, the champion on the right; winners bright, losers dim, your seat in cyan. */
    private static void bracket(GuiGraphics ctx, Font tr, CompoundTag t, int x, int y, int w, int h) {
        ListTag seats = t.getList("seats", Tag.TAG_COMPOUND);
        ListTag rounds = t.getList("rounds", Tag.TAG_INT_ARRAY);
        int size = t.getInt("size"), cols = Integer.numberOfTrailingZeros(size) + 1;
        int colW = (w - (cols - 1) * 8) / cols, boxH = Math.min(14, Math.max(10, h / size - 2));
        boolean finished = t.getString("state").equals("FINISHED");
        for (int r = 0; r < cols; r++) {
            int n = size >> r;
            int[] ids = r < rounds.size() ? rounds.getIntArray(r) : new int[0];
            int[] next = r + 1 < rounds.size() ? rounds.getIntArray(r + 1) : null;
            int bx = x + r * (colW + 8);
            for (int i = 0; i < n; i++) {
                int cy = y + Math.round((i + 0.5f) * h / n);
                int by = cy - boxH / 2;
                String name = i < ids.length && ids[i] >= 0 && ids[i] < seats.size() ? seats.getCompound(ids[i]).getString("n") : "";
                boolean me = i < ids.length && ids[i] >= 0 && ids[i] < seats.size() && seats.getCompound(ids[i]).getBoolean("me");
                boolean ai = i < ids.length && ids[i] >= 0 && ids[i] < seats.size() && seats.getCompound(ids[i]).getBoolean("ai");
                boolean lost = next != null && i < ids.length && !contains(next, ids[i]);
                boolean champ = r == cols - 1 && finished && !name.isEmpty();
                int bg = champ ? 0xAA8A6A12 : name.isEmpty() ? 0x14FFFFFF : 0x2AFFFFFF;
                Ui.rounded(ctx, bx, by, colW, boxH, 3, bg);
                if (me) Ui.roundedOutline(ctx, bx, by, colW, boxH, 3, ME);
                if (!name.isEmpty()) {
                    String label = (ai ? "⚙ " : "") + name;
                    int col = champ ? GOLD : lost ? 0xFF6A7088 : me ? ME : 0xFFE4E8F4;
                    ctx.drawString(tr, Ui.ellipsis(label, colW - 6), bx + 3, by + (boxH - 8) / 2, col, false);
                }
                // connector to the next round
                if (r < cols - 1) {
                    int nx = bx + colW, ncy = y + Math.round((i / 2 + 0.5f) * h / (n / 2));
                    ctx.fill(nx, cy, nx + 4, cy + 1, 0x55FFFFFF);
                    ctx.fill(nx + 4, Math.min(cy, ncy), nx + 5, Math.max(cy, ncy) + 1, 0x55FFFFFF);
                    if (i % 2 == 0) ctx.fill(nx + 4, ncy, nx + 8, ncy + 1, 0x55FFFFFF);
                }
            }
        }
    }

    private static boolean contains(int[] a, int v) {
        for (int x : a) if (x == v) return true;
        return false;
    }

    // ------------------------------------------------------------------ create

    private void createForm(GuiGraphics ctx, Font tr, CompoundTag d, int px, int y, int pw, int h, int mouseX, int mouseY, UpgradesPanel.Sink sink) {
        ctx.drawString(tr, Component.translatable("tcgshop.tour.ui.host_title").withStyle(ChatFormatting.BOLD), px + 10, y + 7, GOLD, true);
        int cy = y + 20;
        // difficulty
        ctx.drawString(tr, Component.translatable("tcgshop.tour.ui.difficulty"), px + 10, cy + 4, 0xFF9AA0B8, false);
        int cx = px + 80, chipW = Math.max(46, (pw - 90) / 3 - 4);
        for (int i = 0; i < 3; i++) {
            int fi = i, xx = cx + i * (chipW + 4);
            Component lbl = Component.translatable("tcgshop.tour.diff." + Tournament.DIFFICULTIES[i]);
            Ui.chip(ctx, xx, cy, chipW, 14, lbl, diff == i, Ui.in(mouseX, mouseY, xx, cy, chipW, 14), ACCENT, 0);
            sink.add(xx, cy, chipW, 14, () -> diff = fi);
        }
        cy += 18;
        ctx.drawString(tr, Component.translatable("tcgshop.tour.ui.size"), px + 10, cy + 4, 0xFF9AA0B8, false);
        for (int i = 0; i < 2; i++) {
            int s = Tournament.SIZES[i], xx = cx + i * (chipW + 4);
            Ui.chip(ctx, xx, cy, chipW, 14, Component.translatable("tcgshop.tour.ui.players", s), size == s, Ui.in(mouseX, mouseY, xx, cy, chipW, 14), ACCENT, 0);
            sink.add(xx, cy, chipW, 14, () -> size = s);
        }
        cy += 18;
        ctx.drawString(tr, Component.translatable("tcgshop.tour.ui.prize"), px + 10, cy + 4, 0xFF9AA0B8, false);
        boolean eco = d.getBoolean("eco");
        if (!eco) cardPrize = true;
        for (int i = 0; i < 2; i++) {
            boolean isCard = i == 1, ok = isCard || eco;
            int xx = cx + i * (chipW + 4);
            Ui.chip(ctx, xx, cy, chipW, 14, Component.translatable(isCard ? "tcgshop.tour.ui.prize_kind.card" : "tcgshop.tour.ui.prize_kind.money"),
                    cardPrize == isCard, ok && Ui.in(mouseX, mouseY, xx, cy, chipW, 14), ACCENT, 0);
            if (ok) sink.add(xx, cy, chipW, 14, () -> {
                cardPrize = isCard;
                if (isCard) { cardScroll = 0; act("tour_cards", null); }
            });
        }
        cy += 20;
        long minPrize = d.getLong("minPrize"), maxPrize = d.getLong("maxPrize");
        long value;
        int formBottom = y + h - 44;
        if (!cardPrize) {
            money = Mth.clamp(money, minPrize, maxPrize);
            String mv = fmt(money);
            Ui.button(ctx, px + 10, cy, 18, 16, Component.literal("-"), mouseX, mouseY, money > minPrize, 0xFF5A6078);
            sink.add(px + 10, cy, 18, 16, () -> money = Math.max(minPrize, step(money, false)));
            Ui.rounded(ctx, px + 32, cy, 90, 16, 4, 0x33000000);
            Ui.text(ctx, Component.literal(mv).withStyle(ChatFormatting.BOLD), px + 32, cy, 90, 16, GOLD, true);
            Ui.button(ctx, px + 126, cy, 18, 16, Component.literal("+"), mouseX, mouseY, money < maxPrize, 0xFF5A6078);
            sink.add(px + 126, cy, 18, 16, () -> money = Math.min(maxPrize, step(money, true)));
            int qx = px + 152, qy = cy;
            for (long pr : PRESETS) {
                if (pr < minPrize || pr > maxPrize) continue;
                Component l = Component.literal(RankingApp.compact(pr));
                int cw = Ui.chipWidth(l);
                if (qx + cw > px + pw - 8) { qx = px + 152; qy += 16; }
                if (qy + 14 > formBottom) break;
                long v = pr;
                Ui.chip(ctx, qx, qy, cw, 13, l, money == pr, Ui.in(mouseX, mouseY, qx, qy, cw, 13), ACCENT, 0);
                sink.add(qx, qy, cw, 13, () -> money = v);
                qx += cw + 3;
            }
            value = money;
        } else {
            value = cardList(ctx, tr, d, px + 8, cy, pw - 16, formBottom - cy, mouseX, mouseY, sink);
        }
        // fee preview and host button
        ListTag rl = d.getList("rates", Tag.TAG_DOUBLE);
        double[] rates = new double[3];
        for (int i = 0; i < 3; i++) rates[i] = i < rl.size() ? rl.getDouble(i) : 0.2;
        long fee = eco ? Tournament.fee(value, diff, size, rates, d.getLong("minFee"), d.getLong("maxFee")) : 0;
        int fy = y + h - 40;
        Component fl = value > 0 ? Component.translatable("tcgshop.tour.ui.fee_preview", fmt(fee), fmt(fee * (size - 1)))
                : Component.translatable("tcgshop.tour.ui.pick_card");
        ctx.drawString(tr, Ui.ellipsis(fl.getString(), pw - 20), px + 10, fy, 0xFFE4E8F4, false);
        boolean tierOk = d.getBoolean("canTier");
        boolean ok = tierOk && value > 0 && (!cardPrize || value >= d.getLong("minCard"));
        int by = y + h - 26;
        Ui.button(ctx, px + 10, by, 70, 18, Component.translatable("tcgshop.tour.ui.back"), mouseX, mouseY, true, 0xFF5A6078);
        sink.add(px + 10, by, 70, 18, () -> creating = false);
        Component hostLbl = !tierOk ? Component.translatable("tcgshop.tour.ui.need_tier", Component.translatable("tcgshop.phoneup.tier." + dev.tcgshop.phone.PhoneTier.of(d.getInt("minTier")).key))
                : cardPrize && value > 0 && value < d.getLong("minCard") ? Component.translatable("tcgshop.tour.ui.card_cheap", fmt(d.getLong("minCard")))
                : Component.translatable("tcgshop.tour.ui.host_go");
        Ui.button(ctx, px + 86, by, pw - 96, 18, hostLbl, mouseX, mouseY, ok, 0xFF2E9C5A);
        if (ok) sink.add(px + 86, by, pw - 96, 18, () -> {
            act("tour_create", c -> {
                c.putInt("diff", diff);
                c.putInt("size", size);
                c.putBoolean("card", cardPrize);
                c.putLong("money", money);
                c.putString("key", cardKey);
            });
            creating = false;
            selected = -1;
        });
    }

    /** One step down / up through 1-2-5 money values. */
    static long step(long v, boolean up) {
        long base = 1;
        while (base * 10 <= v) base *= 10;
        long[] marks = {base, base * 2, base * 5, base * 10};
        if (up) {
            for (long m : marks) if (m > v) return m;
            return base * 20;
        }
        for (int i = marks.length - 1; i >= 0; i--) if (marks[i] < v) return marks[i];
        return Math.max(1, base / 2);
    }

    /** The General Binder cards that can be the prize; returns the selected card's value (0 = none). */
    private long cardList(GuiGraphics ctx, Font tr, CompoundTag d, int x, int y, int w, int h, int mouseX, int mouseY, UpgradesPanel.Sink sink) {
        CompoundTag cd = PhoneAppsClient.tourneyCards;
        if (cd == null) { ctx.drawString(tr, Component.translatable("tcgshop.tour.ui.loading"), x + 4, y + 4, Ui.MUTED, false); return 0; }
        ListTag cards = cd.getList("cards", Tag.TAG_COMPOUND);
        if (cards.isEmpty()) { para(ctx, tr, Component.translatable("tcgshop.tour.ui.no_cards"), x + 4, y + 4, w - 8, Ui.MUTED, y + h); return 0; }
        long value = 0;
        int cols = Math.max(1, w / 150), cw = w / cols, rowH = 20;
        ctx.enableScissor(x, y, x + w, y + h);
        int rows = (cards.size() + cols - 1) / cols;
        cardScroll = Mth.clamp(cardScroll, 0, Math.max(0, rows * rowH - h));
        for (int i = 0; i < cards.size(); i++) {
            CompoundTag c = cards.getCompound(i);
            String key = c.getString("key");
            long v = c.getLong("value");
            if (key.equals(cardKey)) value = v;
            int cx = x + (i % cols) * cw, cy = y + (i / cols) * rowH - (int) cardScroll;
            if (cy + rowH < y || cy > y + h) continue;
            boolean sel = key.equals(cardKey), hov = Ui.in(mouseX, mouseY, cx + 1, cy, cw - 2, rowH - 2) && mouseY >= y && mouseY < y + h;
            Ui.rounded(ctx, cx + 1, cy, cw - 2, rowH - 2, 3, sel ? 0x66E0A030 : hov ? 0x33FFFFFF : 0x18FFFFFF);
            ItemStack st = stack(c, "item");
            ctx.renderItem(st, cx + 2, cy + 1);
            ctx.drawString(tr, Ui.ellipsis(st.getHoverName().getString(), cw - 70), cx + 20, cy + 5, sel ? 0xFFFFFFFF : 0xFFD8DCF0, false);
            String vs = fmt(v);
            ctx.drawString(tr, vs, cx + cw - 4 - tr.width(vs), cy + 5, v >= d.getLong("minCard") ? GOLD : 0xFF8A7A4A, false);
            if (hov) sink.add(cx + 1, Math.max(cy, y), cw - 2, Math.min(rowH - 2, y + h - Math.max(cy, y)), () -> cardKey = key);
            if (cy >= y && cy + rowH - 2 <= y + h) dev.tcgshop.client.gamepad.Hotspots.add(ctx, cx + 1, cy, cw - 2, rowH - 2); // 2.3.0: controller
        }
        ctx.disableScissor();
        return value;
    }
}
