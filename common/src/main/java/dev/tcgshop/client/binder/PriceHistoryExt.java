package dev.tcgshop.client.binder;

import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.Locale;

import static dev.tcgshop.client.screen.Draw.withAlpha;

/**
 * 2.0.0: CardZoom extension (order 200): the card's price over the last 30 market days (PriceService.priceCdOnDay),
 * shown only when the series has more than one distinct value. The series and its labels are computed once per card,
 * market day and price revision; drawing it allocates nothing.
 */
public final class PriceHistoryExt implements CardZoom.Extension {
    private static final int DAYS = 30, H = 58;

    private final long[] values = new long[DAYS];
    private String key;
    private long day = Long.MIN_VALUE;
    private int rev = Integer.MIN_VALUE, cat = Integer.MIN_VALUE;
    private boolean varies;
    private long min, max;
    private Component label;
    private String minText, maxText;
    private int color;

    private void ensure(Catalog.Card c) {
        long d = PriceService.marketDay();
        int r = PriceService.revision(), v = Catalog.version();
        if (c.key().equals(key) && d == day && r == rev && v == cat) return;
        key = c.key();
        day = d;
        rev = r;
        cat = v;
        min = Long.MAX_VALUE;
        max = Long.MIN_VALUE;
        for (int i = 0; i < DAYS; i++) {
            long p = PriceService.priceCdOnDay(c.id(), c.rarity(), Math.max(0, d - (DAYS - 1) + i));
            values[i] = p;
            min = Math.min(min, p);
            max = Math.max(max, p);
        }
        varies = max > min;
        double ch = values[0] == 0 ? 0 : (values[DAYS - 1] - values[0]) * 100.0 / values[0];
        color = values[DAYS - 1] >= values[0] ? 0xFF6BE07B : 0xFFFF6B6B;
        label = Component.translatable("tcgshop.binderui.price_history").append(String.format(Locale.ROOT, "  %+.1f%%", ch));
        minText = PriceService.format(min);
        maxText = PriceService.format(max);
    }

    @Override
    public int height(Catalog.Card card, boolean owned, CardZoom.Context ctx, int width) {
        ensure(card);
        return varies ? H : 0;
    }

    @Override
    public void render(GuiGraphics g, Catalog.Card card, boolean owned, CardZoom.Context ctx, int x, int y, int w, int mouseX, int mouseY, UpgradesPanel.Sink sink) {
        ensure(card);
        if (!varies) return;
        var font = Ui.font();
        Ui.round(g, x, y, w, H, 0xCC12141F);
        g.drawString(font, label, x + 5, y + 4, color, false);
        g.drawString(font, maxText, x + w - 5 - font.width(maxText), y + 4, Ui.MUTED, false);
        int gx = x + 5, gy = y + 15, gw = w - 10, gh = H - 28;
        for (int k = 1; k < 3; k++) g.fill(gx, gy + gh * k / 3, gx + gw, gy + gh * k / 3 + 1, 0x14FFFFFF);
        long span = Math.max(1, max - min);
        int prevX = -1, prevY = -1;
        int fillCol = withAlpha(color, 0.15f);
        for (int i = 0; i < DAYS; i++) {
            int px = gx + i * (gw - 1) / (DAYS - 1);
            int py = gy + gh - 1 - (int) ((values[i] - min) * (gh - 2) / span);
            g.fill(px, py + 1, px + 1, gy + gh, fillCol);
            if (prevX >= 0) {
                int steps = Math.max(1, Math.abs(px - prevX));
                for (int s = 0; s <= steps; s++) {
                    int lx = prevX + (px - prevX) * s / steps, ly = prevY + (py - prevY) * s / steps;
                    g.fill(lx, ly, lx + 1, ly + 2, color);
                }
            }
            prevX = px;
            prevY = py;
        }
        g.drawString(font, minText, x + w - 5 - font.width(minText), y + H - 10, Ui.MUTED, false);
        if (Ui.in(mouseX, mouseY, gx, gy, gw, gh)) { // the day under the mouse
            int i = Math.max(0, Math.min(DAYS - 1, (mouseX - gx) * (DAYS - 1) / Math.max(1, gw - 1)));
            int px = gx + i * (gw - 1) / (DAYS - 1);
            g.fill(px, gy, px + 1, gy + gh, 0x66FFFFFF);
            g.drawString(font, PriceService.format(values[i]), x + 5, y + H - 10, 0xFFFFD34D, false);
        }
    }
}
