package dev.tcgshop.lategame.buyout.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C2 item 2) Empire app panel «Buy out Don Cobbledome» (server: lategame.buyout.DonBuyout): progress and the six
 * pieces in order with price and permanent bonus; only the next piece can be bought (second click pays).
 */
public final class BuyoutPanel implements EmpirePanel {
    private static final String SYS = "buyout";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    static Component bonus(int i, CompoundTag b) {
        return switch (i) {
            case 2 -> Component.translatable("tcgshop.buyout.bonus.2", PanelKit.pct(b.getDouble("2")), b.getInt("2s"));
            case 5 -> Component.translatable("tcgshop.buyout.bonus.5", PanelKit.pct(b.getDouble("5")));
            default -> Component.translatable("tcgshop.buyout.bonus." + i, PanelKit.pct(b.getDouble(String.valueOf(i))));
        };
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int n = d.getInt("n");
        long[] prices = d.getLongArray("prices"), days = d.getLongArray("days");
        CompoundTag b = d.getCompound("bonus");
        long wallet = d.getLong("wallet");
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.buyout.progress", n, prices.length), x + 2, y + 2, PanelKit.GOLD, false);
        Ui.progress(ctx, x + 2, y + 13, w - 4, 5, prices.length == 0 ? 0 : n / (float) prices.length, PanelKit.GOLD);
        int top = y + 22, bottom = y + h, rh = 40;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        if (n >= prices.length) {
            int hh = PanelKit.wrapHeight(Component.translatable("tcgshop.buyout.done"), w - 4);
            PanelKit.wrap(ctx, Component.translatable("tcgshop.buyout.done"), x + 2, yy, w - 4, PanelKit.GOOD, Integer.MAX_VALUE);
            yy += hh + 4;
        }
        for (int i = 0; i < prices.length; i++) {
            boolean owned = i < n, next = i == n;
            long price = prices[i];
            PanelKit.card(ctx, x, yy, w, rh - 4, owned ? 0xAA6BE07B : next ? 0xAAFFD34D : 0x553A3F5C);
            ctx.drawString(PanelKit.font(), Ui.ellipsis((i + 1) + ". " + Component.translatable("tcgshop.buyout.piece." + i).getString(), w - 104), x + 5, yy + 4,
                    owned ? PanelKit.GOOD : next ? 0xFFFFFFFF : PanelKit.MUTED, false);
            PanelKit.small(ctx, bonus(i, b), x + 5, yy + 15, w - 108, PanelKit.SOFT);
            PanelKit.small(ctx, Component.literal(PanelKit.money(price)), x + 5, yy + 25, w - 108, PanelKit.GOLD);
            int bx = x + w - 100;
            if (owned) {
                Component got = i < days.length ? Component.translatable("tcgshop.buyout.owned_day", days[i]) : Component.translatable("tcgshop.buyout.owned");
                Ui.text(ctx, got, bx, yy + 12, 96, 10, PanelKit.GOOD, false);
            } else if (next) {
                int idx = i;
                PanelKit.payButton(ctx, sink, arm, "piece" + i, bx, yy + 9, 96, 16, Component.translatable("tcgshop.buyout.buy"), price, mx, my, wallet >= price,
                        PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "buy", t -> { t.putInt("piece", idx); t.putLong("seen", price); }));
            } else Ui.text(ctx, Component.translatable("tcgshop.buyout.locked"), bx, yy + 12, 96, 10, PanelKit.MUTED, false);
            yy += rh;
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
