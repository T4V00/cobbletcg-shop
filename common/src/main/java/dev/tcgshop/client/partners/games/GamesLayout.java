package dev.tcgshop.client.partners.games;

import dev.tcgshop.partners.games.Daily;

/**
 * 2.4.0 (partner games): where everything goes, from the GUI size alone (no client classes: PartnerGamesSelfTest checks
 * 320x240 to 854x480). The partner has a column on the left, the game the rest.
 */
public final class GamesLayout {
    private GamesLayout() {}

    public record Rect(int x, int y, int w, int h) {
        public int right() { return x + w; }

        public int bottom() { return y + h; }

        public boolean has(double mx, double my) {
            return mx >= x && my >= y && mx < x + w && my < y + h;
        }

        public boolean inside(Rect o) {
            return x >= o.x && y >= o.y && right() <= o.right() && bottom() <= o.bottom();
        }

        public boolean overlaps(Rect o) {
            return x < o.right() && o.x < right() && y < o.bottom() && o.y < bottom();
        }
    }

    public static final int TITLE = 18, INPUT = 16, KEY_ROWS = 3, SUGGESTIONS = 5, SUGGESTION_H = 13;

    public record Frame(Rect panel, Rect close, Rect side, Rect portrait, Rect bubble, Rect stats, Rect game) {}

    public static Frame frame(int width, int height) {
        int pw = Math.min(width - 8, 440), ph = Math.min(height - 8, 270);
        Rect panel = new Rect((width - pw) / 2, (height - ph) / 2, pw, ph);
        int sideW = pw >= 400 ? 108 : 80, top = panel.y() + TITLE + 2, h = ph - TITLE - 8;
        Rect side = new Rect(panel.x() + 6, top, sideW, h);
        Rect portrait = new Rect(side.x() + 1, top + 1, sideW - 2, (sideW - 2) * 3 / 4);
        Rect stats = new Rect(side.x(), side.bottom() - 32, sideW, 32);
        int by = portrait.bottom() + 16;
        Rect bubble = new Rect(side.x(), by, sideW, stats.y() - 4 - by);
        int gx = side.right() + 6;
        return new Frame(panel, new Rect(panel.right() - 18, panel.y() + 3, 13, 13), side, portrait, bubble, stats,
                new Rect(gx, top, panel.right() - 6 - gx, h));
    }

    /** The typing line at the bottom of the game area: the field, the on-screen keyboard switch and the OK button. */
    public record Input(Rect field, Rect keys, Rect ok) {}

    public static Input input(Rect g) {
        int y = g.bottom() - INPUT;
        Rect ok = new Rect(g.right() - 30, y, 30, INPUT), keys = new Rect(ok.x() - 25, y, 22, INPUT);
        return new Input(new Rect(g.x(), y, keys.x() - 3 - g.x(), INPUT), keys, ok);
    }

    /** The on-screen keyboard that opens over the board, right above the typing line. */
    public static Rect pad(Rect g) {
        int h = KEY_ROWS * 15 + 2;
        return new Rect(g.x(), g.bottom() - INPUT - 3 - h, g.w(), h);
    }

    /** The suggestion list: above the typing line, or above the keyboard while it is open. */
    public static Rect suggestions(Rect g, int n, boolean pad) {
        int bottom = (pad ? pad(g).y() : g.bottom() - INPUT) - 2, h = n * SUGGESTION_H + 2;
        return new Rect(g.x(), bottom - h, Math.min(g.w(), 150), h);
    }

    // ------------------------------------------------------------------ Who's That

    public static final int WHO_HEAD = 11;

    public record Who(Rect table, int nameW, int cellW, int rowH) {
        public Rect cell(int row, int col) { // col 0 = the name
            int x = col == 0 ? table.x() : table.x() + nameW + (col - 1) * cellW;
            return new Rect(x, table.y() + WHO_HEAD + row * rowH, col == 0 ? nameW : cellW, rowH);
        }
    }

    public static Who who(Rect g, int rows, int cells) {
        int cellW = Math.min(36, (g.w() - 52) / cells);
        int rowH = Math.min(24, (g.h() - INPUT - 4 - WHO_HEAD) / rows);
        return new Who(new Rect(g.x(), g.y(), g.w(), WHO_HEAD + rows * rowH), g.w() - cellW * cells, cellW, rowH);
    }

    // ------------------------------------------------------------------ Close-up

    /** The art window of a card (fractions of its image): never the name above it nor the text below it. */
    public static final float ART_U = 0.09f, ART_V = 0.125f, ART_W = 0.82f, ART_H = 0.375f, CARD_ASPECT = 0.716f;
    private static final float[] FIRST = {0.30f, 0.26f, 0.22f, 0.18f, 0.15f};

    public record Close(Rect picture, Rect guesses) {}

    public static Close close(Rect g) {
        int bottom = g.bottom() - INPUT - 4 - 14;
        float aspect = ART_W * CARD_ASPECT / ART_H;
        int h = bottom - 3 - g.y(), w = Math.min(g.w(), Math.round(h * aspect));
        h = Math.min(h, Math.round(w / aspect));
        return new Close(new Rect(g.x() + (g.w() - w) / 2, g.y(), w, h), new Rect(g.x(), bottom, g.w(), 14));
    }

    /** {u, v, width, height} of the visible part (fractions of the card image) after that many misses. */
    public static float[] window(float focusX, float focusY, int level, float misses, int tries) {
        float first = FIRST[Math.max(0, Math.min(Daily.MAX_LEVEL, level))];
        float t = Math.max(0, Math.min(1, misses / Math.max(1, tries)));
        float share = first + (1 - first) * t * t * 0.55f + (1 - first) * t * 0.45f; // slow at first
        float w = ART_W * share, h = ART_H * share;
        float u = Math.max(ART_U, Math.min(ART_U + ART_W - w, focusX - w / 2));
        float v = Math.max(ART_V, Math.min(ART_V + ART_H - h, focusY - h / 2));
        return new float[]{u, v, w, h};
    }

    // ------------------------------------------------------------------ Higher or Lower

    public record Hilo(Rect top, Rect left, Rect right, Rect lower, Rect higher) {
        public static final int PRICE = 13;
    }

    public static Hilo hilo(Rect g) {
        Rect top = new Rect(g.x(), g.y(), g.w(), 13);
        int by = g.bottom() - 20, room = by - 4 - Hilo.PRICE - (top.bottom() + 3);
        int w = Math.min((g.w() - 28) / 2, Math.round(room * CARD_ASPECT)), h = Math.round(w / CARD_ASPECT);
        int cy = top.bottom() + 3 + (room - h) / 2, mid = g.x() + g.w() / 2, bw = Math.min(110, (g.w() - 8) / 2);
        return new Hilo(top, new Rect(mid - 12 - w, cy, w, h), new Rect(mid + 12, cy, w, h),
                new Rect(mid - 4 - bw, by, bw, 18), new Rect(mid + 4, by, bw, 18));
    }

    // ------------------------------------------------------------------ Six Letters

    public record Letters(int x, int y, int tile, int gap, Rect hint, Rect pad) {
        public Rect at(int row, int col) {
            return new Rect(x + col * (tile + gap), y + row * (tile + gap), tile, tile);
        }
    }

    public static Letters letters(Rect g, int length, int rows) {
        Rect pad = new Rect(g.x(), g.bottom() - KEY_ROWS * 17, g.w(), KEY_ROWS * 17);
        Rect hint = new Rect(g.x(), pad.y() - 13, g.w(), 11);
        int gap = 2, tile = Math.min(26, Math.min((g.w() - gap * (length - 1)) / length, (hint.y() - 2 - g.y() - gap * (rows - 1)) / rows));
        int w = length * tile + (length - 1) * gap;
        return new Letters(g.x() + (g.w() - w) / 2, g.y(), tile, gap, hint, pad);
    }

    // ------------------------------------------------------------------ result, quiz, practice

    /** The result card: a picture, three lines, and a row of buttons. */
    public record Result(Rect card, Rect picture, Rect text, Rect[] buttons) {}

    public static Result result(Rect g, int buttons, boolean tall) {
        int w = Math.min(g.w(), 250), h = Math.min(g.h(), 176);
        Rect card = new Rect(g.x() + (g.w() - w) / 2, g.y() + (g.h() - h) / 2, w, h);
        int ph = h - 22 - 24 - 6, pw = tall ? Math.round(ph * CARD_ASPECT) : Math.min(72, ph);
        Rect pic = new Rect(card.x() + 8, card.y() + 22 + (tall ? 0 : (ph - pw) / 2), pw, tall ? ph : pw);
        Rect[] b = new Rect[buttons];
        int gap = 4, bw = (w - 12 - gap * (buttons - 1)) / Math.max(1, buttons);
        for (int i = 0; i < buttons; i++) b[i] = new Rect(card.x() + 6 + i * (bw + gap), card.bottom() - 23, bw, 17);
        return new Result(card, pic, new Rect(pic.right() + 8, card.y() + 24, card.right() - 8 - pic.right() - 8, ph - 2), b);
    }

    public record QuizBox(Rect pips, Rect question, Rect[] answers) {}

    public static QuizBox quiz(Rect g, int answers) {
        Rect pips = new Rect(g.x(), g.y(), g.w(), 14);
        int bh = 20, top = g.bottom() - answers * (bh + 4) + 4;
        Rect[] a = new Rect[answers];
        for (int i = 0; i < answers; i++) a[i] = new Rect(g.x(), top + i * (bh + 4), g.w(), bh);
        return new QuizBox(pips, new Rect(g.x(), pips.bottom() + 3, g.w(), top - 5 - pips.bottom() - 3), a);
    }

    /** Four tiles in a 2 x 2 grid. */
    public static Rect tile(Rect g, int i) {
        int w = (g.w() - 6) / 2, h = (g.h() - 6 - 14) / 2;
        return new Rect(g.x() + (i % 2) * (w + 6), g.y() + 14 + (i / 2) * (h + 6), w, h);
    }

    public record Favours(Rect ask, Rect goal, Rect list) {}

    public static Favours favours(Rect g, int count) {
        int listH = 12 + count * 15;
        Rect list = new Rect(g.x(), g.bottom() - listH, g.w(), listH), goal = new Rect(g.x(), list.y() - 34, g.w(), 30);
        return new Favours(new Rect(g.x(), g.y(), g.w(), goal.y() - 4 - g.y()), goal, list);
    }
}
