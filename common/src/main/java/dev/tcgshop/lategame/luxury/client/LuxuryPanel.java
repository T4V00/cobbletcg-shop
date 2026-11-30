package dev.tcgshop.lategame.luxury.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.PeakBlocks;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 1.3 (C4a item 16) Empire app panel of Luxury themes (server: lategame.luxury.LuxuryThemes). Tab «Themes»: the shop
 * picker and the four themes (decoration points, buy / switch on / switch off). Tab «Cosmetics»: the cosmetic bundles
 * with their size, decoration points per piece and price.
 */
public final class LuxuryPanel implements EmpirePanel {
    private static final String SYS = "luxury";
    private static final ItemStack[] THEME_ICONS = {new ItemStack(Items.GOLD_BLOCK), new ItemStack(Items.RED_WOOL), new ItemStack(Items.MAGENTA_STAINED_GLASS),
            new ItemStack(Items.AMETHYST_CLUSTER)};
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private final PeakClientKit.ShopPicker picker = new PeakClientKit.ShopPicker();
    private int tab;
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        PanelKit.tabs(ctx, sink, x, y, w, new Component[]{Component.translatable("tcgshop.lux.tab.themes"), Component.translatable("tcgshop.lux.tab.items")}, tab, mx, my,
                i -> { tab = i; scroll = 0; });
        int top = y + 18, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        long wallet = d.getLong("wallet");
        if (tab == 0) {
            yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.lux.info_themes"), x, yy, w);
            CompoundTag s = picker.render(ctx, sink, d, x, yy, w, mx, my, top, bottom);
            yy += 20;
            if (s != null) {
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.lux.decor_now", s.getInt("decor") + "%").getString(), w - 4), x + 2, yy, PanelKit.MUTED, false);
                yy += 12;
                long[] price = d.getLongArray("themePrice");
                int[] pts = d.getIntArray("themePoints");
                int owned = s.getInt("owned"), active = s.getInt("theme");
                for (int t = 0; t < 4 && t < price.length; t++) {
                    if (yy + 40 >= top && yy <= bottom) {
                        boolean own = (owned & (1 << t)) != 0, on = active == t;
                        PanelKit.card(ctx, x, yy, w, 38, on ? 0xAAFFD34D : own ? 0x886BE07B : 0x553A3F5C);
                        ctx.renderItem(THEME_ICONS[t], x + 4, yy + 4);
                        ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.lux.theme." + t).getString(), w - 30), x + 24, yy + 4, PanelKit.GOLD, false);
                        PanelKit.small(ctx, Component.translatable("tcgshop.lux.theme_row." + t, t < pts.length ? pts[t] : 0), x + 24, yy + 14, w - 28, PanelKit.SOFT);
                        int th = t;
                        if (on) PanelKit.button(ctx, sink, x + 4, yy + 21, w - 8, 15, Component.translatable("tcgshop.lux.theme_off"), mx, my, true, 0xFF3A3F5C, top, bottom,
                                () -> PanelKit.act(SYS, "off", a -> a.putUUID("zone", s.getUUID("id"))));
                        else if (own) PanelKit.button(ctx, sink, x + 4, yy + 21, w - 8, 15, Component.translatable("tcgshop.lux.theme_on"), mx, my, true, PanelKit.GREEN, top, bottom,
                                () -> PanelKit.act(SYS, "theme", a -> { a.putUUID("zone", s.getUUID("id")); a.putInt("theme", th); }));
                        else {
                            long p = price[t];
                            PanelKit.payButton(ctx, sink, arm, "theme" + t, x + 4, yy + 21, w - 8, 15, Component.translatable("tcgshop.lux.theme_buy", PanelKit.money(p)), p, mx, my,
                                    wallet >= p, PanelKit.ACCENT, top, bottom,
                                    () -> PanelKit.act(SYS, "theme", a -> { a.putUUID("zone", s.getUUID("id")); a.putInt("theme", th); a.putLong("seen", p); }));
                        }
                    }
                    yy += 42;
                }
            } else yy += 20;
        } else {
            yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.lux.info_items"), x, yy, w);
            long[] price = d.getLongArray("itemPrice");
            int[] count = d.getIntArray("itemCount"), pts = d.getIntArray("itemPoints");
            List<Item> items = PeakBlocks.luxItems();
            for (int i = 0; i < items.size() && i < price.length; i++) {
                if (yy + 40 >= top && yy <= bottom) {
                    ItemStack st = new ItemStack(items.get(i));
                    PanelKit.card(ctx, x, yy, w, 38, 0x553A3F5C);
                    ctx.renderItem(st, x + 4, yy + 4);
                    ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.lux.bundle", i < count.length ? count[i] : 1, st.getHoverName()).getString(), w - 30),
                            x + 24, yy + 4, PanelKit.GOLD, false);
                    PanelKit.small(ctx, Component.translatable(i == 6 ? "tcgshop.lux.points_plating" : "tcgshop.lux.points", i < pts.length ? pts[i] : 0), x + 24, yy + 14, w - 28,
                            PanelKit.SOFT);
                    long p = price[i];
                    int item = i;
                    PanelKit.payButton(ctx, sink, arm, "item" + i, x + 4, yy + 21, w - 8, 15, Component.translatable("tcgshop.lux.buy", PanelKit.money(p)), p, mx, my,
                            wallet >= p, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "buy", a -> { a.putInt("item", item); a.putLong("seen", p); }));
                }
                yy += 42;
            }
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
