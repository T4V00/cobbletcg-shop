package dev.tcgshop.lategame.compete.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C5) drawing helpers shared by the "events and competition" panels (on top of PanelKit / PeakClientKit): wrapped
 * paragraphs that return the next y, section headers and meters.
 */
public final class CompeteClientKit {
    private CompeteClientKit() {}

    /** Wrapped text at (x, y); returns the y below it plus a 2 px gap. */
    public static int text(GuiGraphics ctx, Component c, int x, int y, int w, int color) {
        return PanelKit.wrap(ctx, c, x + 2, y, w - 4, color, Integer.MAX_VALUE) + 2;
    }

    /** Bold gold section title; returns the y below it. */
    public static int header(GuiGraphics ctx, Component c, int x, int y, int w) {
        ctx.drawString(PanelKit.font(), Ui.ellipsis(c.copy().withStyle(ChatFormatting.BOLD).getString(), w - 4), x + 2, y, PanelKit.GOLD, false);
        return y + 12;
    }

    /** A labelled meter (0-1) on one 18 px row: label left, value right, bar below. */
    public static int meter(GuiGraphics ctx, Component label, String value, float f, int x, int y, int w, int color) {
        PanelKit.kv(ctx, label, value, x + 2, y, w - 4, PanelKit.TEXT);
        Ui.progress(ctx, x + 2, y + 10, w - 4, 5, Math.max(0, Math.min(1, f)), color);
        return y + 18;
    }

    /** Height of a wrapped text block as drawn by {@link #text}. */
    public static int height(Component c, int w) {
        return PanelKit.wrapHeight(c, w - 4) + 2;
    }

    /** A card with wrapped lines inside; returns the y below it plus a gap. */
    public static int note(GuiGraphics ctx, Component c, int x, int y, int w, int outline, int color) {
        int h = PanelKit.wrapHeight(c, w - 12) + 8;
        PanelKit.card(ctx, x, y, w, h, outline);
        PanelKit.wrap(ctx, c, x + 6, y + 4, w - 12, color, Integer.MAX_VALUE);
        return y + h + 4;
    }

    /** "x1.5" for 150 hundredths. */
    public static String mult(long hundredths) {
        return dev.tcgshop.lategame.peak.client.PeakClientKit.mult(hundredths);
    }
}
