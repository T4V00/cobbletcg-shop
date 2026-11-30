package dev.tcgshop.lategame.life.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C6) drawing helpers shared by the "lifestyle and Cobblemon" panels (on top of PanelKit / PeakClientKit /
 * CompeteClientKit): percentages sent as per-mille, a row of small money buttons and a sparkline.
 */
public final class LifeClientKit {
    private LifeClientKit() {}

    /** "2%" / "2.5%" for 20 / 25 per-mille. */
    public static String permille(long v) {
        return v % 10 == 0 ? (v / 10) + "%" : (v / 10.0) + "%";
    }

    /** A row of equal paying buttons (one per amount, labels = compact money); returns the y below it. */
    public static int moneyRow(GuiGraphics ctx, UpgradesPanel.Sink sink, PanelKit.Arm arm, String key, long[] amounts, int x, int y, int w, int mx, int my,
                               long wallet, boolean enabled, int top, int bottom, java.util.function.LongConsumer act) {
        int n = Math.max(1, amounts.length), gap = 2, bw = (w - gap * (n - 1)) / n;
        for (int i = 0; i < amounts.length; i++) {
            long a = amounts[i];
            PanelKit.payButton(ctx, sink, arm, key + i, x + i * (bw + gap), y, bw, 14, Component.literal(PanelKit.money(a)), a, mx, my,
                    enabled && wallet >= a, PanelKit.ACCENT, top, bottom, () -> act.accept(a));
        }
        return y + 17;
    }

    /** A small line chart of values in a box (w x h). */
    public static void spark(GuiGraphics ctx, long[] v, int x, int y, int w, int h, int color) {
        Ui.rounded(ctx, x, y, w, h, 3, 0xFF15182A);
        if (v.length < 2) return;
        long min = Long.MAX_VALUE, max = Long.MIN_VALUE;
        for (long a : v) {
            min = Math.min(min, a);
            max = Math.max(max, a);
        }
        double span = Math.max(1, max - min);
        int prevY = -1;
        for (int i = 0; i < v.length; i++) {
            int px = x + 2 + (int) Math.round((w - 5) * i / (double) (v.length - 1));
            int py = y + h - 3 - (int) Math.round((h - 6) * (v[i] - min) / span);
            if (prevY >= 0) {
                int pxPrev = x + 2 + (int) Math.round((w - 5) * (i - 1) / (double) (v.length - 1));
                ctx.fill(pxPrev, Math.min(prevY, py), pxPrev + 1, Math.max(prevY, py) + 1, color);
                ctx.fill(pxPrev, py, px + 1, py + 1, color);
            }
            prevY = py;
        }
    }
}
