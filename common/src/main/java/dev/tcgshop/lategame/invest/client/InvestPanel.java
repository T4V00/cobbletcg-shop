package dev.tcgshop.lategame.invest.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.compete.client.CompeteClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.life.client.LifeClientKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C6 item 26) Empire app panel of investments (server: lategame.invest.Investments): how it works, the portfolio
 * (value, dividends till, realised profit) and the eight companies with their price, change since yesterday, this week's
 * event, a 14-day chart, your position and the buy / sell buttons.
 */
public final class InvestPanel implements EmpirePanel {
    private static final String SYS = "invest";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int top = y, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        long wallet = d.getLong("wallet");
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.invest.info", LifeClientKit.permille(d.getLong("fee"))), x, yy, w);
        PanelKit.kv(ctx, Component.translatable("tcgshop.invest.portfolio"), PanelKit.money(d.getLong("total")), x + 2, yy, w - 4, PanelKit.GOLD);
        yy += 11;
        long real = d.getLong("real");
        PanelKit.kv(ctx, Component.translatable("tcgshop.invest.realised"), (real < 0 ? "-" : "+") + PanelKit.money(Math.abs(real)), x + 2, yy, w - 4,
                real >= 0 ? PanelKit.GOOD : PanelKit.BAD);
        yy += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.invest.divs"), PanelKit.money(d.getLong("divs")), x + 2, yy, w - 4, PanelKit.SOFT);
        yy += 12;
        long till = d.getLong("till");
        PanelKit.button(ctx, sink, x + 2, yy, w - 4, 14, Component.translatable("tcgshop.invest.collect", PanelKit.money(till)), mx, my, till > 0, PanelKit.GREEN, top, bottom,
                () -> PanelKit.act(SYS, "collect", null));
        yy += 18;
        long[] price = d.getLongArray("price"), ev = d.getLongArray("event"), sh = d.getLongArray("sh"), cost = d.getLongArray("cost"), amounts = d.getLongArray("amounts"),
                div = d.getLongArray("div"), beta = d.getLongArray("beta");
        ListTag hist = d.getList("hist", Tag.TAG_LONG_ARRAY);
        for (int i = 0; i < price.length; i++) {
            boolean held = i < sh.length && sh[i] > 0;
            int ch = held ? 104 : 80;
            if (yy + ch + 4 >= top && yy <= bottom) {
                PanelKit.card(ctx, x, yy, w, ch, ev.length > i && ev[i] == 3 ? PanelKit.GOOD : ev.length > i && ev[i] > 0 ? PanelKit.BAD : PanelKit.PURPLE);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.invest.corp." + i).getString(), w - 10), x + 6, yy + 4, PanelKit.GOLD, false);
                long[] hv = i < hist.size() && hist.get(i) instanceof LongArrayTag la ? la.getAsLongArray() : new long[0];
                long prev = hv.length >= 2 ? hv[hv.length - 2] : price[i];
                double pct = prev <= 0 ? 0 : (price[i] - prev) * 100.0 / prev;
                String chg = (pct >= 0 ? "+" : "") + String.format(java.util.Locale.ROOT, "%.1f", pct) + "%";
                PanelKit.kv(ctx, Component.translatable("tcgshop.invest.price", Component.translatable("tcgshop.invest.sector", Component.translatable("masterball.set." + d.getList("sets", Tag.TAG_STRING).getString(i)))), PanelKit.money(price[i]) + "  " + chg,
                        x + 6, yy + 15, w - 12, pct >= 0 ? PanelKit.GOOD : PanelKit.BAD);
                PanelKit.small(ctx, Component.translatable("tcgshop.invest.row", CompeteClientKit.mult(i < beta.length ? beta[i] : 100),
                        String.format(java.util.Locale.ROOT, "%.2f%%", (i < div.length ? div[i] : 0) / 1000.0),
                        Component.translatable("tcgshop.invest.event." + (ev.length > i ? ev[i] : 0))), x + 6, yy + 26, w - 12, PanelKit.SOFT);
                LifeClientKit.spark(ctx, hv, x + 6, yy + 35, w - 12, 22, pct >= 0 ? PanelKit.GOOD : PanelKit.BAD);
                int ry = yy + 60;
                int c = i;
                ry = LifeClientKit.moneyRow(ctx, sink, arm, "b" + i, amounts, x + 4, ry, w - 8, mx, my, wallet, true, top, bottom,
                        a -> PanelKit.act(SYS, "buy", t -> { t.putInt("c", c); t.putLong("amount", a); }));
                if (held) {
                    long value = Math.round((double) sh[i] * price[i]);
                    long pl = value - (i < cost.length ? cost[i] : 0);
                    PanelKit.kv(ctx, Component.translatable("tcgshop.invest.held", sh[i]), PanelKit.money(value) + " (" + (pl < 0 ? "-" : "+") + PanelKit.money(Math.abs(pl)) + ")",
                            x + 6, ry, w - 12, pl >= 0 ? PanelKit.GOOD : PanelKit.BAD);
                    ry += 11;
                    int bw = (w - 12) / 3;
                    int[] pcts = {25, 50, 100};
                    for (int k = 0; k < 3; k++) {
                        int pc = pcts[k];
                        PanelKit.confirmButton(ctx, sink, arm, "s" + i + "_" + k, x + 4 + k * (bw + 2), ry, bw, 13, Component.translatable("tcgshop.invest.sell", pc + "%"), mx, my,
                                true, 0xFF8A3A3A, top, bottom, () -> PanelKit.act(SYS, "sell", t -> { t.putInt("c", c); t.putInt("pct", pc); }));
                    }
                }
            }
            yy += ch + 4;
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
