package dev.tcgshop.client.partners.games;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.partners.games.GamesLayout.Rect;
import dev.tcgshop.partners.games.Clues;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** 2.4.0 (partner games): Who's That: one row of clue cells per guess. */
final class WhoBoard extends Board {
    private static final String[] COLUMNS = {"type", "type2", "gen", "stage", "height", "weight"};
    private static final double EACH = 0.17;
    private final NameInput input;

    WhoBoard(PuzzleScreen s, String names) {
        super(s);
        input = new NameInput(s, names, id -> s.guess(id));
    }

    @Override
    void update(CompoundTag r, boolean fresh) {
        sounded = -1;
        super.update(r, fresh);
        for (var g : guesses()) input.used(((CompoundTag) g).getString("v"));
    }

    @Override
    void counted() {
        input.clear();
    }

    @Override
    double duration() {
        return Clues.CELLS * EACH + 0.35;
    }

    @Override
    void draw(GuiGraphics g, Rect area, int mx, int my, double t) {
        ListTag gs = guesses();
        int max = Math.max(1, round.getInt("max"));
        GamesLayout.Who w = GamesLayout.who(area, max, Clues.CELLS);
        for (int c = 0; c < Clues.CELLS; c++) {
            Rect cell = w.cell(0, c + 1);
            Rect head = new Rect(cell.x(), area.y(), cell.w(), GamesLayout.WHO_HEAD);
            Ui.text(g, Component.translatable("tcgshop.pgames.col." + COLUMNS[c]), head.x(), head.y(), head.w(), head.h(), GameScreen.SOFT, false);
            if (head.has(mx, my)) s.tip(Component.translatable("tcgshop.pgames.col." + COLUMNS[c] + ".tip"));
        }
        for (int row = 0; row < max; row++) {
            CompoundTag q = row < gs.size() ? gs.getCompound(row) : null;
            Rect n = w.cell(row, 0);
            Ui.rounded(g, n.x(), n.y() + 1, n.w() - 2, n.h() - 2, 3, q == null ? 0x30FFFFFF : 0xFF313A54);
            if (q != null) Ui.text(g, GameScreen.species(q.getString("v")), n.x(), n.y() + 1, n.w() - 2, n.h() - 2, GameScreen.INK, false);
            byte[] marks = q == null ? null : Clues.clean(q.getByteArray("m"), Clues.CELLS);
            for (int c = 0; c < Clues.CELLS; c++) {
                Rect cell = w.cell(row, c + 1);
                Rect in = new Rect(cell.x() + 1, cell.y() + 1, cell.w() - 2, cell.h() - 2);
                if (q == null) {
                    Ui.rounded(g, in.x(), in.y(), in.w(), in.h(), 3, 0x18FFFFFF);
                    continue;
                }
                int col = c;
                byte m = marks[c];
                flipSound(row, c, EACH, m);
                float p = flip(row, c, EACH);
                turning(g, in, p, () -> Ui.rounded(g, in.x(), in.y(), in.w(), in.h(), 3, 0xFF3B4460), () -> {
                    Ui.rounded(g, in.x(), in.y(), in.w(), in.h(), 3, color(m));
                    int half = in.h() / 2;
                    Ui.text(g, Component.literal(value(q, col)), in.x(), in.y() + 1, in.w(), half, 0xFFFFFFFF, true);
                    Ui.text(g, Component.literal(symbol(m)), in.x(), in.y() + half, in.w(), half, 0xFFFFFFFF, false);
                });
                if (p >= 1 && in.has(mx, my)) s.tip(Component.translatable("tcgshop.pgames.clue." + m, full(q, c)));
            }
        }
        input.draw(g, area, mx, my, t, shake(), ready());
    }

    private static String type(String t) {
        return t.isEmpty() ? Component.translatable("tcgshop.pgames.no_type").getString() : Component.translatable("cobblemon.type." + t).getString();
    }

    /** A short value for the cell: types by their first three letters. */
    private static String value(CompoundTag q, int col) {
        return switch (col) {
            case 0, 1 -> {
                String t = q.getString(col == 0 ? "t1" : "t2");
                String n = t.isEmpty() ? "\u2014" : type(t);
                yield n.substring(0, Math.min(3, n.length())).toUpperCase(Locale.ROOT);
            }
            case 2 -> String.valueOf(q.getInt("g"));
            case 3 -> String.valueOf(q.getInt("s"));
            case 4 -> size(q.getInt("h"));
            default -> size(q.getInt("w"));
        };
    }

    private static Component full(CompoundTag q, int col) {
        return switch (col) {
            case 0, 1 -> Component.literal(type(q.getString(col == 0 ? "t1" : "t2")));
            case 2 -> Component.translatable("tcgshop.pgames.value.gen", q.getInt("g"));
            case 3 -> Component.translatable("tcgshop.pgames.value.stage", q.getInt("s"));
            case 4 -> Component.literal(size(q.getInt("h")) + " m");
            default -> Component.literal(size(q.getInt("w")) + " kg");
        };
    }

    /** Tenths as "1.7"; without the decimal from 100 up. */
    private static String size(int tenths) {
        return tenths >= 1000 ? String.valueOf(Math.round(tenths / 10f)) : tenths / 10 + "." + tenths % 10;
    }

    @Override
    boolean key(int key) {
        return ready() && input.key(key);
    }

    @Override
    boolean typed(char c) {
        return ready() && input.typed(c);
    }
}
