package dev.tcgshop.client.layout;

/**
 * 2.1.1: pure layout math shared by the binder screens and the phone (no Minecraft classes, so the "ui_layout" selftest
 * can run it on a server). Every method takes widths that the caller measured with font.width; nothing here draws.
 *
 * <p>Conventions: a width of 0 in a returned array means "dropped" (not enough room even at the minimum width); the
 * caller then skips that control. Item 0 is always the most important one (kept last when dropping).
 */
public final class UiLayout {
    private UiLayout() {}

    // ------------------------------------------------------------------ rows of controls

    /**
     * 2.1.1: widths for a row of controls in {@code avail} pixels with {@code gap} between them. Every control starts at
     * its preferred width; when they do not fit, the slack (pref - min) is taken away in proportion; when even the
     * minimum widths do not fit, controls are dropped from the end (highest index) until the rest fits.
     */
    public static int[] fitWidths(int avail, int gap, int[] pref, int[] min) {
        int n = pref.length;
        int[] w = new int[n];
        for (int keep = n; keep >= 1; keep--) {
            int sumMin = gap * (keep - 1), sumPref = gap * (keep - 1);
            for (int i = 0; i < keep; i++) {
                sumMin += Math.min(min[i], pref[i]);
                sumPref += pref[i];
            }
            if (sumMin > avail) continue;
            int over = Math.max(0, sumPref - avail), slack = sumPref - sumMin;
            int taken = 0;
            for (int i = 0; i < keep; i++) {
                int mi = Math.min(min[i], pref[i]), s = pref[i] - mi;
                int cut = slack == 0 ? 0 : (int) Math.ceil((double) over * s / slack);
                cut = Math.min(cut, Math.min(s, over - taken));
                w[i] = pref[i] - cut;
                taken += cut;
            }
            return w;
        }
        return w; // nothing fits
    }

    /**
     * 2.1.1: right-aligned row (a top bar's right side): item 0 ends at {@code right}, item 1 to its left and so on, never
     * crossing {@code left}. Returns {x0, w0, x1, w1, ...}; a dropped item has w = 0 and x = -1.
     */
    public static int[] packRight(int left, int right, int gap, int[] pref, int[] min) {
        int[] w = fitWidths(right - left, gap, pref, min);
        int[] out = new int[w.length * 2];
        int x = right;
        for (int i = 0; i < w.length; i++) {
            if (w[i] <= 0) { out[i * 2] = -1; continue; }
            x -= w[i];
            out[i * 2] = x;
            out[i * 2 + 1] = w[i];
            x -= gap;
        }
        return out;
    }

    /**
     * 2.1.1: x of a box of width w centred on {@code center} but kept inside [lo, hi]; Integer.MIN_VALUE when the box is
     * wider than the room (the caller shrinks it to hi - lo or hides it).
     */
    public static int centerClamp(int center, int w, int lo, int hi) {
        if (w > hi - lo) return Integer.MIN_VALUE;
        int x = center - w / 2;
        return Math.max(lo, Math.min(x, hi - w));
    }

    // ------------------------------------------------------------------ phone

    /** 2.1.1: the phone's landscape screen area {sw, sh} for a GUI size (same formula as PhoneScreen.layout() at p = 1). */
    public static int[] phoneLandscape(int width, int height) {
        int lW = Math.min(width - 16, 620), lH = Math.min(height - 16, Math.max(250, Math.round(lW * 0.56f)));
        return new int[]{lW - 14, lH - 14};
    }

    /** Side rail: top offset from the screen top (sy) and the space kept free under it. */
    public static final int RAIL_TOP = 41, RAIL_BOTTOM = 10, RAIL_ROW_MAX = 18, RAIL_ROW_MIN = 11;

    /** 2.1.1: side rail width for a phone screen width (as before: a quarter, at most 104). */
    public static int railW(int sw) {
        return Math.min(104, sw / 4);
    }

    /**
     * 2.1.1: row height of a side rail with n sections so that all of them fit above the bottom margin (the League rail
     * has 10 tabs and the Shop / Market ones 9: at 18 px only 8 fitted at a GUI height of 240 and the rest vanished).
     */
    public static int railRowH(int sh, int n) {
        int avail = sh - RAIL_TOP - RAIL_BOTTOM;
        return Math.max(RAIL_ROW_MIN, Math.min(RAIL_ROW_MAX, avail / Math.max(1, n)));
    }

    /** 2.1.1: how many of n rail rows of height rowH are drawn (all of them unless the screen is tiny). */
    public static int railVisible(int sh, int n, int rowH) {
        return Math.min(n, Math.max(0, (sh - RAIL_TOP - RAIL_BOTTOM) / Math.max(1, rowH)));
    }

    // ------------------------------------------------------------------ binders

    /**
     * 2.1.1: the General Binder panel for a GUI size: {pw, ph, sideW, detW, gridW} (same numbers as
     * GeneralBinderScreen.init(), which now calls this).
     */
    public static int[] generalBinder(int width, int height) {
        int capW = clamp(Math.round(width * 0.88f), 700, 1400), capH = clamp(Math.round(height * 0.9f), 420, 840);
        int pw = Math.min(width - 10, capW), ph = Math.min(height - 10, capH);
        int sideW = Math.min(pw >= 1000 ? 180 : 150, pw / 5);
        int detW = Math.min(pw >= 1000 ? 160 : 140, pw / 5);
        int gridX = 8 + sideW + 8, detX = pw - detW - 8;
        int gridW = detX - 8 - gridX;
        return new int[]{pw, ph, sideW, detW, gridW};
    }

    /**
     * 2.1.1: the Personal Binder book {bookX, bookY, bookW, bookH} beside a drawer of drawerW at x = 8. The page arrows
     * sit 24 px left of the book and 6 + 18 px right of it: the old width budget (width - drawerW - 46) let the right
     * arrow fall off the screen whenever the book was width-limited (GUI 320 to 427 wide).
     */
    public static int[] personalBook(int width, int height, int drawerW) {
        int availW = Math.max(60, width - drawerW - 64);
        int bookH = Math.max(40, Math.min(height - 70, Math.round(availW / 1.45f)));
        int bookW = Math.round(bookH * 1.45f);
        int bookX = 8 + drawerW + 24 + (availW - bookW) / 2;
        int bookY = (height - bookH) / 2 - 4;
        return new int[]{bookX, bookY, bookW, bookH};
    }

    /**
     * 2.1.1: height of the big card in a detail column: its natural height, or less so that the text under it (belowH)
     * ends above {@code limit}; 0 (no card) when less than minH would be left.
     */
    public static int detailCardH(int natural, int top, int limit, int belowH, int minH) {
        int h = Math.min(natural, limit - top - belowH);
        return h < minH ? 0 : h;
    }

    /**
     * 2.1.1: scale (minScale..1) of a grid of n swatches (baseW x baseH plus labelH under each, gapX between columns) so
     * that every row fits in availW x availH. Returns minScale when even that does not fit (the caller clips).
     */
    public static float swatchScale(int n, int availW, int availH, int baseW, int baseH, int gapX, int labelH, float minScale) {
        for (float s = 1f; s >= minScale - 1e-4f; s -= 0.05f) {
            int w = Math.round(baseW * s), h = Math.round(baseH * s);
            int cols = Math.max(1, (availW + gapX) / (w + gapX));
            int rows = (n + cols - 1) / cols;
            if (rows * (h + labelH) <= availH) return s;
        }
        return minScale;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
