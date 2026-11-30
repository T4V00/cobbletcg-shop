package dev.tcgshop.lategame.marketing.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 1.3 (C4a item 14) Empire app panel of Marketing (server: lategame.marketing.Marketing): how it works, the shop
 * picker, the running campaign (time left, wave still to come) and the three campaigns with their effect and price.
 */
public final class MarketingPanel implements EmpirePanel {
    private static final String SYS = "marketing";
    private static final ItemStack[] ICONS = {new ItemStack(Items.OAK_SIGN), new ItemStack(Items.JUKEBOX), new ItemStack(Items.PAINTING)};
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
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.marketing.info"), x, yy, w);
        CompoundTag s = picker.render(ctx, sink, d, x, yy, w, mx, my, top, bottom);
        yy += 20;
        if (s != null) {
            long now = PeakClientKit.now(d);
            int cp = s.getInt("cp");
            Component left = cp >= 0 ? PeakClientKit.left(now, s.getLong("cu")) : null;
            Component run = left == null ? Component.translatable("tcgshop.marketing.none")
                    : Component.translatable("tcgshop.marketing.running", Component.translatable("tcgshop.marketing.type." + cp), left, s.getInt("wave"));
            yy = PanelKit.wrap(ctx, run, x + 2, yy, w - 4, left == null ? PanelKit.MUTED : PanelKit.GOOD, Integer.MAX_VALUE) + 2;
            if (s.getBoolean("closed")) yy = PanelKit.wrap(ctx, Component.translatable("tcgshop.marketing.closed"), x + 2, yy, w - 4, PanelKit.WARN, Integer.MAX_VALUE) + 2;
            long[] prices = s.getLongArray("prices"), arr = d.getLongArray("arrivals"), wh = d.getLongArray("whales");
            int[] hours = d.getIntArray("hours"), waves = d.getIntArray("waves");
            long wallet = d.getLong("wallet");
            for (int i = 0; i < 3 && i < prices.length; i++) {
                if (yy + 44 >= top && yy <= bottom) {
                    PanelKit.card(ctx, x, yy, w, 42, cp == i && left != null ? 0xAA6BE07B : 0x553A3F5C);
                    ctx.renderItem(ICONS[i], x + 4, yy + 4);
                    ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.marketing.type." + i).getString(), w - 30), x + 24, yy + 4, PanelKit.GOLD, false);
                    PanelKit.small(ctx, Component.translatable("tcgshop.marketing.row", i < hours.length ? hours[i] : 0, PeakClientKit.mult(i < arr.length ? arr[i] : 100),
                            i < waves.length ? waves[i] : 0, PeakClientKit.mult(i < wh.length ? wh[i] : 100)), x + 24, yy + 14, w - 28, PanelKit.SOFT);
                    long price = prices[i];
                    int type = i;
                    PanelKit.payButton(ctx, sink, arm, "launch" + i, x + 4, yy + 24, w - 8, 15,
                            Component.translatable(cp == i && left != null ? "tcgshop.marketing.relaunch" : "tcgshop.marketing.launch", PanelKit.money(price)), price, mx, my,
                            wallet >= price, PanelKit.ACCENT, top, bottom,
                            () -> PanelKit.act(SYS, "launch", a -> { a.putUUID("zone", s.getUUID("id")); a.putInt("type", type); a.putLong("seen", price); }));
                }
                yy += 46;
            }
        } else yy += 20;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
