package dev.tcgshop.lategame.celebrity.client;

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
 * 1.3 (C5 item 60) Empire app panel of celebrity visits (server: lategame.celebrity.Celebrities): how it works, the shop
 * picker, the running visit (who, time left, whether they arrived, fans) or the six celebrities with their crowd, effects
 * and price at that shop.
 */
public final class CelebritiesPanel implements EmpirePanel {
    private static final String SYS = "celebrities";
    private static final ItemStack[] ICONS = {new ItemStack(Items.SPYGLASS), new ItemStack(Items.MUSIC_DISC_CAT), new ItemStack(Items.WRITABLE_BOOK),
            new ItemStack(Items.GOLDEN_SWORD), new ItemStack(Items.PINK_TULIP), new ItemStack(Items.DIAMOND)};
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
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.celeb.info", d.getInt("hours")), x, yy, w);
        CompoundTag s = picker.render(ctx, sink, d, x, yy, w, mx, my, top, bottom);
        yy += 20;
        if (s != null) {
            long now = PeakClientKit.now(d);
            int ce = s.getInt("ce");
            Component left = ce >= 0 ? PeakClientKit.left(now, s.getLong("cu")) : null;
            if (ce >= 0 && left != null) {
                Component name = Component.translatable("tcgshop.celeb.name." + ce);
                yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.celeb.visiting", name, left), x, yy, w);
                yy = CompeteClientKit.text(ctx, Component.translatable(s.getBoolean("in") ? "tcgshop.celeb.in" : "tcgshop.celeb.coming", name), x, yy, w,
                        s.getBoolean("in") ? PanelKit.GOOD : PanelKit.WARN);
                int came = s.getInt("came"), rest = s.getInt("left");
                yy = CompeteClientKit.meter(ctx, Component.translatable("tcgshop.celeb.fans"), came + " / " + (came + rest), came + rest == 0 ? 1 : came / (float) (came + rest),
                        x, yy, w, PanelKit.PURPLE);
                if (s.getBoolean("closed")) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.conv.closed_now"), x, yy, w, PanelKit.WARN);
            } else {
                if (s.getBoolean("closed")) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.conv.closed"), x, yy, w, PanelKit.WARN);
                long[] prices = s.getLongArray("prices"), arr = d.getLongArray("arrivals"), wh = d.getLongArray("whales");
                int[] crowd = d.getIntArray("crowd"), rep = d.getIntArray("rep");
                long wallet = d.getLong("wallet");
                for (int i = 0; i < 6 && i < prices.length; i++) {
                    if (yy + 56 >= top && yy <= bottom) {
                        PanelKit.card(ctx, x, yy, w, 54, 0x55B36BFF);
                        ctx.renderItem(ICONS[i], x + 4, yy + 4);
                        ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.celeb.name." + i).getString(), w - 30), x + 24, yy + 4, PanelKit.GOLD, false);
                        PanelKit.small(ctx, Component.translatable("tcgshop.celeb.desc." + i), x + 24, yy + 14, w - 28, PanelKit.SOFT);
                        PanelKit.small(ctx, Component.translatable("tcgshop.celeb.row", i < crowd.length ? crowd[i] : 0, CompeteClientKit.mult(i < arr.length ? arr[i] : 100),
                                CompeteClientKit.mult(i < wh.length ? wh[i] : 100), i < rep.length ? rep[i] : 0), x + 24, yy + 23, w - 28, PanelKit.TEXT);
                        long price = prices[i];
                        int who = i;
                        PanelKit.payButton(ctx, sink, arm, "inv" + i, x + 4, yy + 35, w - 8, 15, Component.translatable("tcgshop.celeb.invite", PanelKit.money(price)), price, mx, my,
                                wallet >= price && !s.getBoolean("closed"), PanelKit.ACCENT, top, bottom,
                                () -> PanelKit.act(SYS, "invite", a -> { a.putUUID("zone", s.getUUID("id")); a.putInt("who", who); a.putLong("seen", price); }));
                    }
                    yy += 58;
                }
            }
        } else yy += 20;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
