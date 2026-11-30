package dev.tcgshop.lategame.island.client;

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
 * 1.3 (C6 item 68) Empire app panel of the private island (server: lategame.island.PrivateIsland): how it works, the
 * "build it here" button (with its requirements), the build progress, the island's location, whether a shop of yours
 * stands on it, its current customer effects and the three upgrades.
 */
public final class IslandPanel implements EmpirePanel {
    private static final String SYS = "island";
    private static final ItemStack[] ICONS = {new ItemStack(Items.OAK_BOAT), new ItemStack(Items.ELYTRA), new ItemStack(Items.NETHER_STAR)};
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
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.island.info", CompeteClientKit.mult(d.getLong("arr")), CompeteClientKit.mult(d.getLong("ceil"))), x, yy, w);
        long[] upPrice = d.getLongArray("upPrice"), upArr = d.getLongArray("upArr"), upCeil = d.getLongArray("upCeil");
        if (!d.getBoolean("has")) {
            yy = CompeteClientKit.note(ctx, Component.translatable("tcgshop.island.where", d.getLong("water") + "%"), x, yy, w, PanelKit.CYAN, PanelKit.TEXT);
            long price = d.getLong("price");
            PanelKit.payButton(ctx, sink, arm, "build", x + 2, yy, w - 4, 16, Component.translatable("tcgshop.island.build", PanelKit.money(price)), price, mx, my,
                    wallet >= price, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "build", a -> a.putLong("seen", price)));
            yy += 20;
        } else if (!d.getBoolean("done")) {
            yy = CompeteClientKit.meter(ctx, Component.translatable("tcgshop.island.progress"), d.getInt("pct") + "%", d.getInt("pct") / 100f, x, yy, w, PanelKit.CYAN);
            yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.island.stay"), x, yy, w, PanelKit.SOFT);
        } else {
            yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.island.at", d.getInt("x"), d.getInt("z")), x, yy, w);
            yy = CompeteClientKit.text(ctx, Component.translatable(d.getBoolean("shopOn") ? "tcgshop.island.shop_on" : "tcgshop.island.shop_off"), x, yy, w,
                    d.getBoolean("shopOn") ? PanelKit.GOOD : PanelKit.WARN);
            int up = d.getInt("up");
            long arr = d.getLong("arr"), ceil = d.getLong("ceil");
            for (int i = 0; i < 3; i++) if ((up & (1 << i)) != 0) {
                arr = Math.round(arr * (i < upArr.length ? upArr[i] : 100) / 100.0);
                ceil += i < upCeil.length ? upCeil[i] : 0;
            }
            PanelKit.kv(ctx, Component.translatable("tcgshop.island.now_arr"), CompeteClientKit.mult(arr), x + 2, yy, w - 4, PanelKit.TEXT);
            yy += 11;
            PanelKit.kv(ctx, Component.translatable("tcgshop.island.now_ceil"), CompeteClientKit.mult(ceil), x + 2, yy, w - 4, PanelKit.TEXT);
            yy += 14;
            for (int i = 0; i < 3 && i < upPrice.length; i++) {
                boolean own = (up & (1 << i)) != 0;
                if (yy + 44 >= top && yy <= bottom) {
                    PanelKit.card(ctx, x, yy, w, 40, own ? PanelKit.GOOD : 0x55B36BFF);
                    ctx.renderItem(ICONS[i], x + 4, yy + 4);
                    ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.island.up." + i).getString(), w - 30), x + 24, yy + 4, PanelKit.GOLD, false);
                    PanelKit.small(ctx, Component.translatable("tcgshop.island.updesc." + i, CompeteClientKit.mult(i < upArr.length ? upArr[i] : 100),
                            "+" + CompeteClientKit.mult(i < upCeil.length ? upCeil[i] : 0).substring(1)), x + 24, yy + 14, w - 28, PanelKit.SOFT);
                    long price = upPrice[i];
                    int u = i;
                    if (own) PanelKit.small(ctx, Component.translatable("tcgshop.island.owned"), x + 6, yy + 27, w - 12, PanelKit.GOOD);
                    else PanelKit.payButton(ctx, sink, arm, "u" + i, x + 4, yy + 23, w - 8, 14, Component.translatable("tcgshop.island.buy_up", PanelKit.money(price)), price, mx, my,
                            wallet >= price, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "upgrade", a -> { a.putInt("u", u); a.putLong("seen", price); }));
                }
                yy += 44;
            }
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
