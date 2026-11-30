package dev.tcgshop.lategame.franchise.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C2 item 1) Empire app panel of the franchises (server: lategame.franchise.Franchises). Top: branches, expected
 * income per day, «Collect» (all tills). Tab «Branches»: each branch with its till, expected net per day, price policy and
 * manager buttons (a new manager costs its hiring fee, second click), «Upgrade» and «Sell». Tab «Open new»: the five
 * location tiers with price and base income.
 */
public final class FranchisePanel implements EmpirePanel {
    private static final String SYS = "franchises";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private int tab;
    private double scroll;

    @Override
    public void onEnter(CompoundTag data) {
        tab = data.getList("list", Tag.TAG_COMPOUND).isEmpty() ? 1 : 0;
        scroll = 0;
    }

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        ListTag list = d.getList("list", Tag.TAG_COMPOUND);
        long tills = d.getLong("tills"), wallet = d.getLong("wallet");
        String sum = list.size() + "/" + d.getInt("max") + " · " + PanelKit.money(d.getLong("daily")) + "/d";
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.franchise.summary", sum), x + 2, y + 4, PanelKit.TEXT, false);
        int bw = 96;
        PanelKit.button(ctx, sink, x + w - bw, y, bw, 15, Component.translatable("tcgshop.franchise.collect", PanelKit.money(tills)), mx, my,
                tills > 0, PanelKit.GREEN, y, y + 15, () -> PanelKit.act(SYS, "collect", null));
        PanelKit.tabs(ctx, sink, x, y + 18, w, new Component[]{Component.translatable("tcgshop.franchise.tab.branches", list.size()),
                Component.translatable("tcgshop.franchise.tab.open")}, tab, mx, my, i -> { tab = i; scroll = 0; });
        int top = y + 36, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int content = tab == 0 ? branches(ctx, d, list, x, top, w, bottom, mx, my, sink, wallet) : open(ctx, d, list.size(), x, top, w, bottom, mx, my, sink, wallet);
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, content, bottom - top);
    }

    private int branches(GuiGraphics ctx, CompoundTag d, ListTag list, int x, int top, int w, int bottom, int mx, int my, UpgradesPanel.Sink sink, long wallet) {
        if (list.isEmpty()) {
            PanelKit.wrap(ctx, Component.translatable("tcgshop.franchise.none"), x + 2, top + 2, w - 4, PanelKit.MUTED, bottom);
            return 0;
        }
        int ch = 64, gap = 4, maxLvl = d.getInt("maxLvl");
        for (int i = 0; i < list.size(); i++) {
            CompoundTag f = list.getCompound(i);
            int cy = top + i * (ch + gap) - (int) scroll;
            if (cy + ch < top || cy > bottom) continue;
            int id = f.getInt("id"), loc = f.getInt("loc"), lvl = f.getInt("lvl"), pol = f.getInt("pol"), mgr = f.getInt("mgr");
            PanelKit.card(ctx, x, cy, w, ch, 0x66FFC266);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(f.getString("name"), w - 60), x + 5, cy + 4, 0xFFFFFFFF, true);
            String lv = Component.translatable("tcgshop.franchise.level", lvl, maxLvl).getString();
            ctx.drawString(PanelKit.font(), lv, x + w - 5 - PanelKit.font().width(lv), cy + 4, PanelKit.GOLD, false);
            PanelKit.small(ctx, Component.translatable("tcgshop.franchise.loc." + loc), x + 5, cy + 14, w / 2, PanelKit.SOFT);
            long exp = f.getLong("exp");
            PanelKit.small(ctx, Component.translatable("tcgshop.franchise.row", PanelKit.money(f.getLong("till")), PanelKit.money(f.getLong("cap")),
                    (exp < 0 ? "-" : "") + PanelKit.money(Math.abs(exp))), x + w / 2 - 10, cy + 14, w / 2 + 5, exp >= 0 ? PanelKit.GOOD : PanelKit.BAD);
            // policy and manager chips
            int bx = x + 4, by = cy + 23, cw = (w - 8 - 5 * 2 - 6) / 6;
            for (int p = 0; p < 3; p++) {
                int pp = p;
                PanelKit.button(ctx, sink, bx, by, cw, 13, Component.translatable("tcgshop.franchise.pol." + p + ".short"), mx, my, p != pol,
                        p == pol ? PanelKit.PURPLE : 0xFF3A3F5C, top, bottom, () -> PanelKit.act(SYS, "policy", t -> { t.putInt("fid", id); t.putInt("v", pp); }));
                bx += cw + 2;
            }
            bx += 4;
            long[] hire = f.getLongArray("hire");
            for (int m = 0; m < 3; m++) {
                int mm = m;
                long fee = m < hire.length ? hire[m] : 0;
                if (m == mgr) PanelKit.button(ctx, sink, bx, by, cw, 13, Component.translatable("tcgshop.franchise.mgr." + m + ".short"), mx, my, false,
                        PanelKit.PURPLE, top, bottom, () -> {});
                else PanelKit.payButton(ctx, sink, arm, "mgr" + id + "_" + m, bx, by, cw, 13, Component.translatable("tcgshop.franchise.mgr." + m + ".short"),
                        fee, mx, my, wallet >= fee, 0xFF3A3F5C, top, bottom, () -> PanelKit.act(SYS, "manager", t -> { t.putInt("fid", id); t.putInt("v", mm); t.putLong("seen", fee); }));
                bx += cw + 2;
            }
            PanelKit.small(ctx, Component.translatable("tcgshop.franchise.wage", PanelKit.money(f.getLong("wage"))), x + 5, cy + 38, w - 10, PanelKit.MUTED);
            int half = (w - 12) / 2;
            long up = f.getLong("up"), sell = f.getLong("sell");
            if (up >= 0) PanelKit.payButton(ctx, sink, arm, "up" + id, x + 4, cy + 46, half, 15, Component.translatable("tcgshop.franchise.upgrade", PanelKit.money(up)),
                    up, mx, my, wallet >= up, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "upgrade", t -> { t.putInt("fid", id); t.putLong("seen", up); }));
            else PanelKit.button(ctx, sink, x + 4, cy + 46, half, 15, Component.translatable("tcgshop.franchise.max_level"), mx, my, false, PanelKit.ACCENT, top, bottom, () -> {});
            PanelKit.payButton(ctx, sink, arm, "sell" + id, x + 8 + half, cy + 46, half, 15, Component.translatable("tcgshop.franchise.sell", PanelKit.money(sell)),
                    sell, mx, my, true, 0xFF8A3A3A, top, bottom, () -> PanelKit.act(SYS, "sell", t -> { t.putInt("fid", id); t.putLong("seen", sell); }));
        }
        return list.size() * (ch + gap);
    }

    private int open(GuiGraphics ctx, CompoundTag d, int count, int x, int top, int w, int bottom, int mx, int my, UpgradesPanel.Sink sink, long wallet) {
        int yy = top - (int) scroll;
        Component info = Component.translatable("tcgshop.franchise.info", PanelKit.pct(d.getDouble("mult") - 1));
        int ih = PanelKit.wrapHeight(info, w - 4);
        PanelKit.wrap(ctx, info, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        yy += ih + 4;
        long[] prices = d.getLongArray("prices"), income = d.getLongArray("income");
        boolean full = count >= d.getInt("max");
        int rh = 30;
        for (int i = 0; i < Math.min(prices.length, income.length); i++) {
            int loc = i;
            long price = prices[i];
            PanelKit.card(ctx, x, yy, w, rh - 3, 0x553A6FD8);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.franchise.loc." + i).getString(), w - 110), x + 5, yy + 4, 0xFFFFFFFF, false);
            PanelKit.small(ctx, Component.translatable("tcgshop.franchise.loc_row", PanelKit.money(income[i])), x + 5, yy + 15, w - 110, PanelKit.SOFT);
            PanelKit.payButton(ctx, sink, arm, "open" + i, x + w - 100, yy + 5, 96, 16, Component.translatable("tcgshop.franchise.open", PanelKit.money(price)),
                    price, mx, my, !full && wallet >= price, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "open", t -> { t.putInt("loc", loc); t.putLong("seen", price); }));
            yy += rh;
        }
        if (full) {
            ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.franchise.err.max", d.getInt("max")).withStyle(ChatFormatting.RED), x + 2, yy + 2, PanelKit.WARN, false);
            yy += 12;
        }
        return yy + (int) scroll - top;
    }
}
