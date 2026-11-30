package dev.tcgshop.lategame.convention.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.compete.client.CompeteClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 1.3 (C5 item 19) Empire app panel of TCG conventions (server: lategame.convention.Conventions): how it works, the
 * shop picker, the running convention (time left, visitors, hype, quality, the tournament and its next round) or the
 * three convention sizes with what they bring and cost at that shop.
 */
public final class ConventionsPanel implements EmpirePanel {
    private static final String SYS = "conventions";
    private static final ItemStack[] ICONS = {new ItemStack(Items.WHITE_BANNER), new ItemStack(Items.YELLOW_BANNER), new ItemStack(Items.MAGENTA_BANNER)};
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private final PeakClientKit.ShopPicker picker = new PeakClientKit.ShopPicker();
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
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.conv.info"), x, yy, w);
        CompoundTag s = picker.render(ctx, sink, d, x, yy, w, mx, my, top, bottom);
        yy += 20;
        if (s != null) {
            long now = PeakClientKit.now(d);
            int cv = s.getInt("cv");
            Component left = cv >= 0 ? PeakClientKit.left(now, s.getLong("cu")) : null;
            if (cv >= 0 && left != null) yy = running(ctx, sink, d, s, cv, left, x, yy, w, mx, my, top, bottom);
            else yy = sizes(ctx, sink, d, s, now, x, yy, w, mx, my, top, bottom);
        } else yy += 20;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }

    private int running(GuiGraphics ctx, UpgradesPanel.Sink sink, CompoundTag d, CompoundTag s, int cv, Component left, int x, int yy, int w, int mx, int my,
                        int top, int bottom) {
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.conv.running", Component.translatable("tcgshop.conv.size." + cv), left), x, yy, w);
        int came = s.getInt("came"), rest = s.getInt("left");
        yy = CompeteClientKit.meter(ctx, Component.translatable("tcgshop.conv.visitors"), came + " / " + (came + rest), (came + rest) == 0 ? 1 : came / (float) (came + rest),
                x, yy, w, PanelKit.CYAN);
        yy = CompeteClientKit.meter(ctx, Component.translatable("tcgshop.conv.quality"), s.getInt("q") + "%", s.getInt("q") / 100f, x, yy, w, PanelKit.GOOD);
        PanelKit.kv(ctx, Component.translatable("tcgshop.conv.hype"), "+" + s.getInt("hype") + "%", x + 2, yy, w - 4, PanelKit.GOLD);
        yy += 12;
        if (s.getBoolean("closed")) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.conv.closed_now"), x, yy, w, PanelKit.WARN);
        yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.conv.payout_hint"), x, yy, w, PanelKit.SOFT);
        yy += 2;
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.conv.tour_title"), x, yy, w);
        int won = s.getInt("tw");
        boolean over = s.getBoolean("to");
        int tf = s.getInt("tf");
        long[] prize = d.getLongArray("prize");
        long pz = cv < prize.length ? prize[cv] * tf / 100 : 0;
        yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.conv.tour_info", d.getInt("hypeWin"), PanelKit.money(pz)), x, yy, w, PanelKit.SOFT);
        if (over) yy = CompeteClientKit.text(ctx, Component.translatable(won >= 3 ? "tcgshop.conv.tour_champ" : "tcgshop.conv.tour_out", won), x, yy, w,
                won >= 3 ? PanelKit.GOOD : PanelKit.BAD);
        else {
            boolean playing = d.getBoolean("playing");
            PanelKit.button(ctx, sink, x + 4, yy, w - 8, 16, Component.translatable("tcgshop.conv.play", won + 1, s.getString("rival")), mx, my, !playing,
                    PanelKit.GREEN, top, bottom, () -> PanelKit.act(SYS, "play", a -> a.putUUID("zone", s.getUUID("id"))));
            yy += 20;
            if (playing) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.compete.playing"), x, yy, w, PanelKit.WARN);
        }
        return yy;
    }

    private int sizes(GuiGraphics ctx, UpgradesPanel.Sink sink, CompoundTag d, CompoundTag s, long now, int x, int yy, int w, int mx, int my, int top, int bottom) {
        Component cool = PeakClientKit.left(now, s.getLong("next"));
        if (cool != null) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.conv.cooldown", cool), x, yy, w, PanelKit.WARN);
        if (s.getBoolean("closed")) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.conv.closed"), x, yy, w, PanelKit.WARN);
        yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.conv.quality_now", s.getInt("q")), x, yy, w, PanelKit.SOFT);
        long[] prices = s.getLongArray("prices"), rent = d.getLongArray("rent"), ticket = d.getLongArray("ticket"), arr = d.getLongArray("arrivals");
        int[] hours = d.getIntArray("hours"), vis = d.getIntArray("visitors"), stands = d.getIntArray("stands");
        int tf = s.getInt("tf");
        long wallet = d.getLong("wallet");
        for (int i = 0; i < 3 && i < prices.length; i++) {
            if (yy + 56 >= top && yy <= bottom) {
                PanelKit.card(ctx, x, yy, w, 54, 0x553A3F5C);
                ctx.renderItem(ICONS[i], x + 4, yy + 4);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.conv.size." + i).getString(), w - 30), x + 24, yy + 4, PanelKit.GOLD, false);
                PanelKit.small(ctx, Component.translatable("tcgshop.conv.row", i < hours.length ? hours[i] : 0, i < vis.length ? vis[i] : 0,
                        CompeteClientKit.mult(i < arr.length ? arr[i] : 100)), x + 24, yy + 14, w - 28, PanelKit.SOFT);
                PanelKit.small(ctx, Component.translatable("tcgshop.conv.row2", PanelKit.money(i < ticket.length ? ticket[i] * tf / 100 : 0), i < stands.length ? stands[i] : 0,
                        PanelKit.money(i < rent.length ? rent[i] * tf / 100 : 0)), x + 24, yy + 23, w - 28, PanelKit.SOFT);
                long price = prices[i];
                int size = i;
                PanelKit.payButton(ctx, sink, arm, "host" + i, x + 4, yy + 35, w - 8, 15, Component.translatable("tcgshop.conv.host", PanelKit.money(price)), price, mx, my,
                        wallet >= price && cool == null && !s.getBoolean("closed"), PanelKit.ACCENT, top, bottom,
                        () -> PanelKit.act(SYS, "host", a -> { a.putUUID("zone", s.getUUID("id")); a.putInt("size", size); a.putLong("seen", price); }));
            }
            yy += 58;
        }
        return yy;
    }
}
