package dev.tcgshop.client.progress;

/**
 * 2.2.0: pure layout math of the objectives HUD (no Minecraft classes, so the server selftest can check it). All
 * values are in HUD units: GUI pixels divided by the HUD scale.
 */
public final class HudLayout {
    private HudLayout() {}

    /** Panel width, left padding (after the 3 px accent bar), right padding, text width. */
    public static final int W = 170, PAD_L = 8, PAD_R = 6, CONTENT = W - PAD_L - PAD_R;
    /** 2.2.1: default gap between the panel and the screen edges it is anchored to (default: top-left, 4,4). */
    public static final int MARGIN = 4;
    /** 2.2.1: snap distance (HUD units) of the edit screen: closer than this to the margin line snaps onto it. */
    public static final int SNAP = 6;
    /** 2.2.1: corner anchors (offsets are measured inward from that corner). */
    public static final int TOP_LEFT = 0, TOP_RIGHT = 1, BOTTOM_LEFT = 2, BOTTOM_RIGHT = 3;
    /** Item icon size and the gap after it (title / subtitle start at PAD_L + ICON + ICON_GAP). */
    public static final int ICON = 16, ICON_GAP = 4;
    /** Text width beside the icon. */
    public static final int TEXT_BESIDE_ICON = CONTENT - ICON - ICON_GAP;
    public static final int LINE = 10, SMALL_LINE = 8;
    /** Description: at most 3 lines at full size; otherwise 4 lines at {@link #DESC_SMALL} scale. */
    public static final int DESC_LINES = 3, DESC_LINES_SMALL = 4;
    public static final float DESC_SMALL = 0.8f;
    /** Gap between the body and the details panel. */
    public static final int GAP = 3;

    /** Screen size in HUD units. */
    public static int units(int guiPixels, double hudScale) {
        return (int) Math.floor(guiPixels / Math.max(0.1, hudScale));
    }

    public static boolean right(int anchor) {
        return anchor == TOP_RIGHT || anchor == BOTTOM_RIGHT;
    }

    public static boolean bottom(int anchor) {
        return anchor == BOTTOM_LEFT || anchor == BOTTOM_RIGHT;
    }

    /** 2.2.1: left edge from the anchor + inward offset, clamped on screen. */
    public static int x(int screenUnitsW, int anchor, int offX) {
        int x = right(anchor) ? screenUnitsW - W - offX : offX;
        return Math.max(0, Math.min(x, screenUnitsW - W));
    }

    /** 2.2.1: top edge from the anchor + inward offset (bottom anchors use the body height), clamped so the body shows. */
    public static int y(int screenUnitsH, int anchor, int offY, int bodyH) {
        int y = bottom(anchor) ? screenUnitsH - bodyH - offY : offY;
        return Math.max(0, Math.min(y, screenUnitsH - Math.min(bodyH, screenUnitsH)));
    }

    /** 2.2.1: snaps a coordinate onto the margin line of either edge when it is within {@link #SNAP}. */
    public static int snap(int v, int size, int screen) {
        if (Math.abs(v - MARGIN) <= SNAP) return MARGIN;
        int far = screen - size - MARGIN;
        if (Math.abs(v - far) <= SNAP) return far;
        return v;
    }

    /**
     * 2.2.1: absolute top-left (x, y) -> {anchor, offX, offY}: the nearest corner (by the panel center) and the inward
     * offsets from it, so the HUD keeps its place relative to that corner when the window or GUI scale changes.
     */
    public static int[] toAnchor(int x, int y, int bodyH, int screenUnitsW, int screenUnitsH) {
        x = Math.max(0, Math.min(x, screenUnitsW - W));
        y = Math.max(0, Math.min(y, Math.max(0, screenUnitsH - bodyH)));
        boolean r = x + W / 2 > screenUnitsW / 2, b = y + bodyH / 2 > screenUnitsH / 2;
        int anchor = b ? (r ? BOTTOM_RIGHT : BOTTOM_LEFT) : (r ? TOP_RIGHT : TOP_LEFT);
        int offX = r ? screenUnitsW - W - x : x;
        int offY = b ? screenUnitsH - bodyH - y : y;
        return new int[]{anchor, Math.max(0, offX), Math.max(0, offY)};
    }

    /** 2.2.1: panel background alpha (0-255) for an opacity in percent. */
    public static int bgAlpha(int opacityPct) {
        return Math.round(Math.max(0, Math.min(100, opacityPct)) * 2.55f);
    }

    /**
     * Body height. header 12 (chapter row) + title block max(icon, title + subtitle) + description + progress row (bar 5,
     * gap 3, text 9 = 17, + 3) + optional key hint (SMALL_LINE + 2) + padding.
     */
    public static int bodyHeight(int titleLines, int subLines, int descLines, boolean smallDesc, boolean progressRow, boolean hint) {
        int h = 5;                                                    // top padding
        h += 12;                                                      // chapter row
        h += Math.max(ICON + 2, titleLines * LINE + subLines * 9 + 2);  // title + subtitle beside the icon
        h += descLines * (smallDesc ? SMALL_LINE : LINE) + (descLines > 0 ? 3 : 0);
        if (progressRow) h += 20;
        if (hint) h += SMALL_LINE + 2;
        return h + 3;                                                 // bottom padding
    }

    /** Room left for the details panel under the body (0 = none). */
    public static int detailsRoom(int screenUnitsH, int y, int bodyH) {
        return Math.max(0, screenUnitsH - y - bodyH - GAP - 4);
    }

    /** How many details lines of {@code lineH} fit in {@code room} with a fixed {@code chrome} (padding, headers). */
    public static int linesThatFit(int room, int chrome, int lineH) {
        return Math.max(0, (room - chrome) / Math.max(1, lineH));
    }

    /** Lines a text of n characters needs at a given width, with an average glyph advance (estimate for checks). */
    public static int estimateLines(int chars, int width, double avgAdvance) {
        if (chars <= 0) return 0;
        int perLine = Math.max(1, (int) Math.floor(width / avgAdvance));
        return (chars + perLine - 1) / perLine;
    }

    /** Does a description of n characters fit (3 lines at full size or 4 at the small scale)? Font-free estimate. */
    public static boolean descFits(int chars) {
        double adv = 5.6; // average advance of the default font for mixed-case text with spaces
        if (estimateLines(chars, CONTENT, adv) <= DESC_LINES) return true;
        return estimateLines(chars, (int) Math.floor(CONTENT / DESC_SMALL), adv) <= DESC_LINES_SMALL;
    }

    /** Pixels of the fill of a progress bar (0..w). */
    public static int fill(long cur, long tgt, int w) {
        if (tgt <= 0) return w;
        double f = Math.max(0, Math.min(1, cur / (double) tgt));
        return (int) Math.round(f * w);
    }
}
