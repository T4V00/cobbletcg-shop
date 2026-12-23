package dev.tcgshop.partners;

/**
 * 2.3.0 (partners phase 5): the partner picker's layout as pure math (screen size in GUI pixels -> panel, tabs, grid), so
 * the selftest can check every GUI scale 1-4 with the 32-partner roster. The portrait size is the largest one (36..68 px)
 * that shows the biggest group without scrolling; when none does (tiny windows), the classic size is used and the grid
 * scrolls. Columns are spread over the grid width (colW), rows are {@code cell + 2} high.
 */
public record PickerLayout(int px, int py, int pw, int ph, boolean showSub, int tabsY, int gx, int gy, int gw, int gh, int barY,
                           int cell, int cols, int colW) {
    /** Height of the "you can change it later in Settings" row above the bottom bar. */
    public static final int HINT_H = 10;
    public static final int MIN_CELL = 36, MAX_CELL = 68;

    /** Layout of a width x height screen (GUI pixels) whose biggest group has {@code most} partners. */
    public static PickerLayout of(int width, int height, int most) {
        int pw = Math.min(width - 12, 440), ph = Math.min(height - 12, 300);
        int px = (width - pw) / 2, py = (height - ph) / 2;
        boolean showSub = ph >= 190;
        int tabsY = py + (showSub ? 30 : 18);
        int gx = px + 8, gy = tabsY + 20, gw = Math.max(1, pw - 16);
        int barY = py + ph - 26;
        int gh = Math.max(20, barY - 4 - HINT_H - gy);
        int n = Math.max(1, most);
        int cell = -1;
        for (int c = MAX_CELL; c >= MIN_CELL; c--) { // the biggest portraits that show the whole group
            int cols = Math.max(1, gw / c);
            if (((n + cols - 1) / cols) * (c + 2) <= gh) {
                cell = c;
                break;
            }
        }
        if (cell < 0) cell = Math.max(MIN_CELL, Math.min(MAX_CELL, Math.min(gw / 4, gh))); // scrolls
        int cols = Math.max(1, gw / cell);
        return new PickerLayout(px, py, pw, ph, showSub, tabsY, gx, gy, gw, gh, barY, cell, cols, gw / cols);
    }

    public int rowH() {
        return cell + 2;
    }

    public int rows(int n) {
        return (Math.max(0, n) + cols - 1) / cols;
    }

    public int maxScroll(int n) {
        return Math.max(0, rows(n) * rowH() - gh);
    }

    /** Portrait radius. */
    public int radius() {
        return Math.max(12, (cell - 16) / 2);
    }

    /** A scroll offset (0..maxScroll) that shows item i whole, changing the current one as little as possible. */
    public double scrollTo(int i, int n, double scroll) {
        if (i < 0) return scroll;
        int top = (i / cols) * rowH();
        double s = scroll;
        if (top + rowH() > s + gh) s = top + rowH() - gh;
        if (top < s) s = top; // a row taller than the grid (tiny windows) shows its top
        return Math.max(0, Math.min(maxScroll(n), s));
    }

    /** Width of one of the {@code tabs} group tabs (4 px gaps, at most 96). */
    public int tabW(int tabs) {
        int t = Math.max(1, tabs);
        return Math.min(96, (pw - 16 - 4 * (t - 1)) / t);
    }
}
