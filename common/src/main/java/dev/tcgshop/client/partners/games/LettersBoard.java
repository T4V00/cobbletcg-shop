package dev.tcgshop.client.partners.games;

import dev.tcgshop.TcgSounds;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.partners.games.GamesLayout.Rect;
import dev.tcgshop.partners.games.Clues;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.Arrays;

/** 2.4.0 (partner games): Six Letters: a Pokemon name letter by letter; colour and shape tell the same. */
final class LettersBoard extends Board {
    private static final double EACH = 0.2;
    private String text = "";

    LettersBoard(PuzzleScreen s) {
        super(s);
    }

    private int length() {
        return Math.max(1, Math.min(12, round.getInt("len")));
    }

    @Override
    void update(CompoundTag r, boolean fresh) {
        sounded = -1;
        super.update(r, fresh);
    }

    @Override
    void counted() {
        text = "";
    }

    @Override
    double duration() {
        return length() * EACH + 0.4;
    }

    @Override
    void draw(GuiGraphics g, Rect area, int mx, int my, double t) {
        int n = length(), max = Math.max(1, round.getInt("max"));
        GamesLayout.Letters l = GamesLayout.letters(area, n, max);
        ListTag gs = guesses();
        byte[] keys = new byte[26];
        Arrays.fill(keys, KeyPad.UNKNOWN);
        for (int row = 0; row < max; row++) {
            CompoundTag q = row < gs.size() ? gs.getCompound(row) : null;
            String word = q != null ? q.getString("v") : row == gs.size() && !over() ? text : "";
            byte[] marks = q == null ? null : Clues.clean(q.getByteArray("m"), n);
            int dx = q == null && row == gs.size() ? shake() : 0;
            for (int c = 0; c < n; c++) {
                Rect at = l.at(row, c);
                Rect r = new Rect(at.x() + dx, at.y(), at.w(), at.h());
                String ch = c < word.length() ? word.substring(c, c + 1).toUpperCase(java.util.Locale.ROOT) : "";
                Runnable plain = () -> {
                    Ui.rounded(g, r.x(), r.y(), r.w(), r.h(), 3, ch.isEmpty() ? 0x24FFFFFF : 0xFF3B4460);
                    Ui.roundedOutline(g, r.x(), r.y(), r.w(), r.h(), 3, ch.isEmpty() ? 0x40FFFFFF : 0xFF7F8AAB);
                    Ui.text(g, Component.literal(ch), r.x(), r.y(), r.w(), r.h(), GameScreen.INK, true);
                };
                if (marks == null) {
                    plain.run();
                    continue;
                }
                byte m = marks[c];
                flipSound(row, c, EACH, m);
                float p = flip(row, c, EACH);
                turning(g, r, p, plain, () -> {
                    Ui.rounded(g, r.x(), r.y(), r.w(), r.h(), 3, color(m));
                    Ui.text(g, Component.literal(ch), r.x(), r.y() - 1, r.w(), r.h(), 0xFFFFFFFF, true);
                    if (m == Clues.MATCH) g.fill(r.x() + 4, r.bottom() - 4, r.right() - 4, r.bottom() - 3, 0xFFFFFFFF);
                    else if (m == Clues.PARTIAL) g.fill(r.x() + r.w() / 2 - 1, r.bottom() - 4, r.x() + r.w() / 2 + 1, r.bottom() - 2, 0xFFFFFFFF);
                });
                int k = c < word.length() ? word.charAt(c) - 'a' : -1;
                if (p >= 1 && k >= 0 && k < 26 && rank(m) > rank(keys[k])) keys[k] = m;
            }
        }
        String hint = round.getString("hint");
        Component below = hint.isEmpty() ? Component.translatable("tcgshop.pgames.letters.legend")
                : Component.translatable("tcgshop.pgames.letters.hint", Component.translatable("cobblemon.type." + hint));
        Ui.text(g, below, l.hint().x(), l.hint().y(), l.hint().w(), l.hint().h(), hint.isEmpty() ? GameScreen.SOFT : Ui.GOLD, false);
        KeyPad.draw(s, g, l.pad(), mx, my, keys, ready(), this::press);
    }

    private static int rank(byte m) {
        return m == Clues.MATCH ? 3 : m == Clues.PARTIAL ? 2 : m == Clues.MISS ? 1 : 0;
    }

    private void press(int c) {
        if (c == KeyPad.BACK) {
            if (!text.isEmpty()) text = text.substring(0, text.length() - 1);
        } else if (c == KeyPad.ENTER) {
            if (text.length() == length()) s.guess(text);
            else s.refuse("short");
        } else if (text.length() < length()) {
            text += (char) c;
            s.play(TcgSounds.PHONE_TAP, 1.2f, 0.35f);
        }
    }

    @Override
    boolean key(int key) {
        if (!ready()) return false;
        if (key == GLFW.GLFW_KEY_BACKSPACE) press(KeyPad.BACK);
        else if (GameScreen.enter(key)) press(KeyPad.ENTER);
        else return false;
        return true;
    }

    @Override
    boolean typed(char c) {
        char l = Character.toLowerCase(c);
        if (!ready() || l < 'a' || l > 'z') return false;
        press(l);
        return true;
    }
}
