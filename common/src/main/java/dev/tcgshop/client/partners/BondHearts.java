package dev.tcgshop.client.partners;

import dev.tcgshop.partners.Bond;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 2.3.0 (partners phase 3): the bond as 5 pixel hearts (half steps, {@link Bond#halfHearts}) and, optionally, the tier
 * name. Fill-only drawing (no textures).
 */
public final class BondHearts {
    private BondHearts() {}

    private static final String[] HEART = {".XX.XX.", "XXXXXXX", "XXXXXXX", ".XXXXX.", "..XXX..", "...X..."};
    public static final int FULL = 0xFFFF5C9A, EMPTY = 0xFF4A3442, EDGE = 0xFF2A1020;
    /** Width of the 5 hearts row. */
    public static final int WIDTH = 5 * 9 - 2;

    /** Draws the hearts at (x, y) (6 px tall) and, with label, the tier name after them; returns the total width. */
    public static int draw(GuiGraphics g, Font font, int x, int y, int pts, boolean label) {
        int half = Bond.halfHearts(pts);
        for (int h = 0; h < 5; h++) {
            int hx = x + h * 9;
            int fill = half - h * 2; // 2 = full, 1 = half, <= 0 empty
            for (int r = 0; r < HEART.length; r++) {
                for (int c = 0; c < 7; c++) {
                    if (HEART[r].charAt(c) != 'X') continue;
                    boolean on = fill >= 2 || (fill == 1 && c < 4);
                    g.fill(hx + c, y + r, hx + c + 1, y + r + 1, on ? FULL : EMPTY);
                }
            }
        }
        if (!label) return WIDTH;
        Component t = tierName(pts);
        g.drawString(font, t, x + WIDTH + 5, y - 1, 0xFFFFC0DA, false);
        return WIDTH + 5 + font.width(t);
    }

    public static Component tierName(int pts) {
        return Component.translatable("tcgshop.bond.tier." + Bond.tier(pts));
    }
}
