package dev.tcgshop.lategame.museum.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C3 item 9) Empire app panel of the Card museum (server: lategame.museum.CardMuseum). Top: renown, reputation
 * it adds to your shops, the till and «Collect». Tab «Wings»: ticket policy, then every wing bought with its exhibits
 * (set, visitors per day, complete or not, «Remove» with a second click) and the next wing to buy. Tab «New exhibit»:
 * the complete sets you own that are not on display, with their value and curation fee, and «Check my sets».
 */
public final class MuseumPanel implements EmpirePanel {
    private static final String SYS = "museum";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private int tab;
    private double scroll;

    @Override
    public void onEnter(CompoundTag data) {
        tab = data.getInt("wings") > 0 && data.getList("list", Tag.TAG_COMPOUND).isEmpty() ? 1 : 0;
        scroll = 0;
    }

    /** 0.5, 1.4, 3: a multiplier without trailing zeros. */
    static String num(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.format(java.util.Locale.ROOT, "%.2f", v).replaceAll("0+$", "");
    }

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        double ren = d.getDouble("renown");
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.museum.summary", Math.round(ren), d.getInt("rep"), d.getInt("repMax")), x + 2, y + 2, PanelKit.TEXT, false);
        Ui.progress(ctx, x + 2, y + 12, w - 104, 3, (float) (ren / 100.0), PanelKit.CYAN);
        long till = d.getLong("till");
        int bw = 96;
        PanelKit.button(ctx, sink, x + w - bw, y, bw, 15, Component.translatable("tcgshop.museum.collect", PanelKit.money(till)), mx, my, till > 0, PanelKit.GREEN, y, y + 15,
                () -> PanelKit.act(SYS, "collect", null));
        ListTag cands = d.getList("cands", Tag.TAG_COMPOUND);
        PanelKit.tabs(ctx, sink, x, y + 18, w, new Component[]{Component.translatable("tcgshop.museum.tab.wings", d.getInt("wings")),
                Component.translatable("tcgshop.museum.tab.new", cands.size())}, tab, mx, my, i -> { tab = i; scroll = 0; });
        int top = y + 36, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int content = tab == 0 ? wings(ctx, d, x, top, w, bottom, mx, my, sink) : exhibits(ctx, d, cands, x, top, w, bottom, mx, my, sink);
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, content, bottom - top);
    }

    private int wings(GuiGraphics ctx, CompoundTag d, int x, int top, int w, int bottom, int mx, int my, UpgradesPanel.Sink sink) {
        int yy = top - (int) scroll, kw = w - 10;
        long wallet = d.getLong("wallet");
        // business line
        PanelKit.card(ctx, x, yy, w, 52, 0x553A6FD8);
        int ky = yy + 5;
        long exp = d.getLong("exp");
        PanelKit.kv(ctx, Component.translatable("tcgshop.museum.expected"), (exp < 0 ? "-" : "") + PanelKit.money(Math.abs(exp)), x + 5, ky, kw, exp >= 0 ? PanelKit.GOOD : PanelKit.BAD);
        ky += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.museum.last_day"), Component.translatable("tcgshop.museum.last_day_v", d.getLong("lastVis"),
                (d.getLong("last") < 0 ? "-" : "") + PanelKit.money(Math.abs(d.getLong("last")))).getString(), x + 5, ky, kw, PanelKit.TEXT);
        ky += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.museum.upkeep"), PanelKit.money(d.getLong("upkeep")), x + 5, ky, kw, PanelKit.WARN);
        ky += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.museum.totals"), d.getLong("visitors") + " · " + PanelKit.money(d.getLong("earned")), x + 5, ky, kw, PanelKit.MUTED);
        yy += 56;
        // ticket policy
        long[] tickets = d.getLongArray("tickets");
        int pol = d.getInt("pol"), cw = (w - 4) / 3;
        for (int p = 0; p < 3; p++) {
            int pp = p;
            String price = p < tickets.length ? PanelKit.money(tickets[p]) : "?";
            PanelKit.button(ctx, sink, x + p * (cw + 2), yy, cw, 15, Component.translatable("tcgshop.museum.pol." + p, price), mx, my, p != pol,
                    p == pol ? PanelKit.PURPLE : 0xFF3A3F5C, top, bottom, () -> PanelKit.act(SYS, "policy", t -> t.putInt("v", pp)));
        }
        yy += 19;
        // wings and their exhibits
        int wings = d.getInt("wings"), max = d.getInt("wingMax");
        int[] slots = d.getIntArray("slots"), vis = d.getIntArray("vis");
        long[] prices = d.getLongArray("prices");
        ListTag list = d.getList("list", Tag.TAG_COMPOUND);
        for (int wi = 0; wi < wings; wi++) {
            int used = 0;
            for (int i = 0; i < list.size(); i++) if (list.getCompound(i).getInt("wing") == wi) used++;
            int slotN = wi < slots.length ? slots[wi] : 0, rows = Math.max(1, used);
            int hh = 16 + rows * 22;
            PanelKit.card(ctx, x, yy, w, hh, 0x88FFD34D);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.museum.wing." + wi).getString(), w - 90), x + 5, yy + 4, PanelKit.GOLD, false);
            String occ = Component.translatable("tcgshop.museum.slots", used, slotN).getString();
            ctx.drawString(PanelKit.font(), occ, x + w - 5 - PanelKit.font().width(occ), yy + 4, PanelKit.SOFT, false);
            int ry = yy + 15;
            if (used == 0) PanelKit.small(ctx, Component.translatable("tcgshop.museum.wing_empty"), x + 8, ry + 6, w - 16, PanelKit.MUTED);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag ex = list.getCompound(i);
                if (ex.getInt("wing") != wi) continue;
                boolean ok = ex.getBoolean("ok");
                String set = ex.getString("set");
                Ui.rounded(ctx, x + 4, ry, w - 8, 20, 3, ok ? 0x33FFFFFF : 0x33FF6B6B);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(ex.getString("name"), w - 90), x + 8, ry + 2, ok ? 0xFFFFFFFF : PanelKit.BAD, false);
                Component sub = ok ? Component.translatable("tcgshop.museum.exhibit_row", ex.getLong("vis"), PanelKit.money(ex.getLong("value")),
                        String.format(java.util.Locale.ROOT, "%.2f", ex.getDouble("factor"))) : Component.translatable("tcgshop.museum.exhibit_bad");
                PanelKit.small(ctx, sub, x + 8, ry + 12, w - 90, ok ? PanelKit.SOFT : PanelKit.WARN);
                PanelKit.confirmButton(ctx, sink, arm, "rm" + set, x + w - 76, ry + 3, 70, 14, Component.translatable("tcgshop.museum.remove"), mx, my, true, 0xFF8A3A3A,
                        top, bottom, () -> PanelKit.act(SYS, "remove", t -> t.putString("set", set)));
                ry += 22;
            }
            yy += hh + 4;
        }
        if (wings < max && wings < prices.length) {
            long price = prices[wings];
            PanelKit.card(ctx, x, yy, w, 34, 0x553A6FD8);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.museum.wing." + wings).getString(), w - 110), x + 5, yy + 4, 0xFFFFFFFF, false);
            PanelKit.small(ctx, Component.translatable("tcgshop.museum.wing_row", wings < slots.length ? slots[wings] : 0, wings < vis.length ? vis[wings] : 0),
                    x + 5, yy + 16, w - 110, PanelKit.SOFT);
            PanelKit.payButton(ctx, sink, arm, "wing" + wings, x + w - 100, yy + 8, 96, 16, Component.translatable("tcgshop.museum.buy_wing", PanelKit.money(price)), price, mx, my,
                    wallet >= price, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "wing", t -> t.putLong("seen", price)));
            yy += 38;
        } else {
            PanelKit.small(ctx, Component.translatable("tcgshop.museum.all_wings"), x + 2, yy, w - 4, PanelKit.GOOD);
            yy += 10;
        }
        ListTag dem = d.getList("demand", Tag.TAG_DOUBLE);
        Component info = Component.translatable("tcgshop.museum.info", PanelKit.money(d.getLong("ref")), num(d.getDouble("fMin")), num(d.getDouble("fMax")),
                num(dem.getDouble(0)), num(dem.getDouble(1)), num(dem.getDouble(2)), d.getInt("tillDays"), Math.round(d.getDouble("rate") * 100) + "%",
                num(d.getDouble("perEx")), num(d.getDouble("perWing")), dev.tcgshop.client.ClientGrading.duration(d.getLong("check")));
        PanelKit.wrap(ctx, info, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        yy += PanelKit.wrapHeight(info, w - 4);
        return yy + (int) scroll - top;
    }

    private int exhibits(GuiGraphics ctx, CompoundTag d, ListTag cands, int x, int top, int w, int bottom, int mx, int my, UpgradesPanel.Sink sink) {
        int yy = top - (int) scroll;
        long wallet = d.getLong("wallet");
        boolean room = d.getInt("free") >= 0;
        Component intro = Component.translatable(d.getInt("wings") == 0 ? "tcgshop.museum.need_wing" : room ? "tcgshop.museum.new_intro" : "tcgshop.museum.err.full",
                Math.round(d.getDouble("curShare") * 100) + "%", PanelKit.money(d.getLong("curMin")));
        PanelKit.wrap(ctx, intro, x + 2, yy, w - 4, room ? PanelKit.SOFT : PanelKit.WARN, Integer.MAX_VALUE);
        yy += PanelKit.wrapHeight(intro, w - 4) + 3;
        PanelKit.button(ctx, sink, x, yy, w, 14, Component.translatable("tcgshop.museum.check"), mx, my, true, 0xFF3A3F5C, top, bottom, () -> PanelKit.act(SYS, "check", null));
        yy += 18;
        if (cands.isEmpty()) {
            PanelKit.wrap(ctx, Component.translatable("tcgshop.museum.no_sets"), x + 2, yy, w - 4, PanelKit.MUTED, Integer.MAX_VALUE);
            return yy + 24 + (int) scroll - top;
        }
        for (int i = 0; i < cands.size(); i++, yy += 34) {
            if (yy + 32 < top || yy > bottom) continue;
            CompoundTag c = cands.getCompound(i);
            String set = c.getString("set");
            long fee = c.getLong("fee");
            PanelKit.card(ctx, x, yy, w, 30, 0x666BE07B);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(c.getString("name"), w - 110), x + 5, yy + 4, 0xFFFFFFFF, false);
            PanelKit.small(ctx, Component.translatable("tcgshop.museum.cand_row", c.getInt("cards"), PanelKit.money(c.getLong("value"))), x + 5, yy + 16, w - 110, PanelKit.SOFT);
            PanelKit.payButton(ctx, sink, arm, "ex" + set, x + w - 100, yy + 7, 96, 16, Component.translatable("tcgshop.museum.exhibit", PanelKit.money(fee)), fee, mx, my,
                    room && wallet >= fee, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "exhibit", t -> { t.putString("set", set); t.putLong("seen", fee); }));
        }
        return yy + (int) scroll - top;
    }
}
