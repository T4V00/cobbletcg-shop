package dev.tcgshop.client.hud;

/**
 * 2.3.0: pure placement math of every HUD element (no Minecraft classes, so a selftest can check it). Everything is in
 * GUI pixels. An element is placed by one of 9 anchors (0 top-left, 1 top, 2 top-right, 3 left, 4 center, 5 right,
 * 6 bottom-left, 7 bottom, 8 bottom-right) plus a signed offset (+x right, +y down) from where the anchor puts it.
 */
public final class HudMath {
    private HudMath() {}

    public static final int ANCHORS = 9;
    /** Default gap to the screen edges and the snap distance of the layout editor. */
    public static final int MARGIN = 4, SNAP = 6;
    public static final double MIN_SCALE = 0.5, MAX_SCALE = 2.0, SCALE_STEP = 0.05;
    public static final int MAX_OFFSET = 4000;

    public static int col(int anchor) {
        return Math.floorMod(anchor, ANCHORS) % 3;
    }

    public static int row(int anchor) {
        return Math.floorMod(anchor, ANCHORS) / 3;
    }

    /** Left edge of an element {@code w} px wide (already scaled) on a screen {@code screenW} px wide, kept on screen. */
    public static int x(int screenW, int w, int anchor, int offX) {
        int base = col(anchor) * (screenW - w) / 2;
        return clamp(base + offX, 0, Math.max(0, screenW - w));
    }

    /** Top edge, same rules as {@link #x}. */
    public static int y(int screenH, int h, int anchor, int offY) {
        int base = row(anchor) * (screenH - h) / 2;
        return clamp(base + offY, 0, Math.max(0, screenH - h));
    }

    /**
     * Absolute top-left -> {anchor, offX, offY}: the anchor of the screen third the element's center is in, and the
     * offset from it, so the element keeps its place relative to that side when the window or GUI scale changes.
     */
    public static int[] toAnchor(int x, int y, int w, int h, int screenW, int screenH) {
        x = clamp(x, 0, Math.max(0, screenW - w));
        y = clamp(y, 0, Math.max(0, screenH - h));
        int cx = x + w / 2, cy = y + h / 2;
        int col = cx * 3 < screenW ? 0 : cx * 3 < screenW * 2 ? 1 : 2;
        int row = cy * 3 < screenH ? 0 : cy * 3 < screenH * 2 ? 1 : 2;
        int offX = x - col * (screenW - w) / 2, offY = y - row * (screenH - h) / 2;
        return new int[]{row * 3 + col, offX, offY};
    }

    /** Snaps a coordinate onto the margin line of either edge or onto the center line when it is within {@link #SNAP}. */
    public static int snap(int v, int size, int screen) {
        int[] lines = {MARGIN, (screen - size) / 2, screen - size - MARGIN, 0, screen - size};
        int best = v, bestD = SNAP + 1;
        for (int l : lines) {
            int d = Math.abs(v - l);
            if (d < bestD) {
                bestD = d;
                best = l;
            }
        }
        return best;
    }

    /** Default inward offset for an anchor (margin on the edge sides, 0 on the centered axis). */
    public static int defaultOffX(int anchor) {
        int c = col(anchor);
        return c == 0 ? MARGIN : c == 2 ? -MARGIN : 0;
    }

    public static int defaultOffY(int anchor) {
        int r = row(anchor);
        return r == 0 ? MARGIN : r == 2 ? -MARGIN : 0;
    }

    /**
     * Migration of the 2.2.1 objectives HUD: 4 corner anchors (0 TL, 1 TR, 2 BL, 3 BR) with inward offsets in HUD units
     * (GUI px / scale) -> {anchor, offX, offY} of this model.
     */
    public static int[] fromCorner(int corner, int offX, int offY, double scale) {
        boolean r = corner == 1 || corner == 3, b = corner == 2 || corner == 3;
        int ox = (int) Math.round(offX * scale), oy = (int) Math.round(offY * scale);
        return new int[]{(b ? 6 : 0) + (r ? 2 : 0), r ? -ox : ox, b ? -oy : oy};
    }

    public static double clampScale(double s) {
        if (!(s >= MIN_SCALE)) return s > 0 ? MIN_SCALE : 1.0; // NaN / negative -> 1
        return Math.min(MAX_SCALE, Math.round(s / SCALE_STEP) * SCALE_STEP);
    }

    public static int clampPct(int v) {
        return clamp(v, 0, 100);
    }

    /** Alpha of an ARGB color multiplied by {@code f} (0..1). */
    public static int alpha(int argb, float f) {
        int a = Math.round((argb >>> 24) * Math.max(0f, Math.min(1f, f)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    /** Alpha of a background color scaled from its default opacity to the configured one (both in percent). */
    public static int background(int argb, int pct, int defaultPct) {
        if (defaultPct <= 0) return argb;
        int a = Math.round((argb >>> 24) * (clampPct(pct) / (float) defaultPct));
        return (Math.min(255, a) << 24) | (argb & 0xFFFFFF);
    }

    public static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
