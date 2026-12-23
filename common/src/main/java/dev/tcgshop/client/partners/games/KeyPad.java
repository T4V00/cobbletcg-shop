package dev.tcgshop.client.partners.games;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.partners.games.GamesLayout.Rect;
import dev.tcgshop.partners.games.Clues;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.function.IntConsumer;

/** 2.4.0 (partner games): the on-screen keyboard (mouse and controller). Known letters show their colour and a shape. */
final class KeyPad {
    private KeyPad() {}

    static final int BACK = 8, ENTER = 13;
    private static final String[] ROWS = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
    /** Mark of a letter that has not been tried. */
    static final byte UNKNOWN = -1;

    /** marks = per letter a..z ({@link #UNKNOWN} = not tried) or null; press gets a letter, BACK or ENTER. */
    static void draw(GameScreen s, GuiGraphics g, Rect r, int mx, int my, byte[] marks, boolean enabled, IntConsumer press) {
        int gap = 2, rh = r.h() / ROWS.length, kw = (r.w() - gap * 9) / 10;
        for (int row = 0; row < ROWS.length; row++) {
            String l = ROWS[row];
            int w = l.length() * kw + (l.length() - 1) * gap, x = r.x() + (r.w() - w) / 2, y = r.y() + row * rh;
            if (row == 2) {
                int side = x - gap - r.x();
                key(s, g, new Rect(r.x(), y, side, rh - 2), Component.literal("OK"), mx, my, enabled, 0xFF2F9E5B, () -> press.accept(ENTER));
                key(s, g, new Rect(r.right() - side, y, side, rh - 2), Component.literal("\u2190"), mx, my, enabled, 0xFF8A5A5A, () -> press.accept(BACK));
            }
            for (int i = 0; i < l.length(); i++) {
                char c = l.charAt(i);
                byte m = marks == null ? UNKNOWN : marks[c - 'a'];
                Rect k = new Rect(x + i * (kw + gap), y, kw, rh - 2);
                key(s, g, k, Component.literal(String.valueOf(Character.toUpperCase(c))), mx, my, enabled,
                        m == UNKNOWN ? 0xFF5B6482 : m == Clues.MISS ? 0xFF252A38 : Board.color(m), () -> press.accept(c));
                if (m == Clues.MATCH) g.fill(k.x() + 3, k.bottom() - 3, k.right() - 3, k.bottom() - 2, 0xFFFFFFFF); // full line = placed
                else if (m == Clues.PARTIAL) g.fill(k.x() + kw / 2 - 1, k.bottom() - 3, k.x() + kw / 2 + 1, k.bottom() - 2, 0xFFFFFFFF); // dot = elsewhere
            }
        }
    }

    private static void key(GameScreen s, GuiGraphics g, Rect r, Component label, int mx, int my, boolean enabled, int color, Runnable press) {
        Ui.button(g, r.x(), r.y(), r.w(), r.h(), label, mx, my, true, color);
        if (enabled) s.press(r, press);
    }
}
