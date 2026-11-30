package dev.tcgshop.client.binder;

/**
 * 1.4.0 (O, A1-02): joins consecutive solid fills that continue each other on the same rows into one rectangle before they
 * reach the GUI batch. Only the fill submitted right before can be extended, and only when the new one has the same color,
 * the same top and bottom, and starts exactly where the previous one ends (touching, never overlapping): the covered pixels
 * and the blending order are exactly those of the separate fills, with several times fewer quads (wave segments, scale arcs).
 * Empty fills draw nothing and are dropped. Call {@link #flush} before drawing anything else and at the end.
 * Pure Java (no client classes): GuiCacheSelfTest compares merged and unmerged sequences pixel by pixel on a server.
 */
public final class RectMerger {
    /** Where the merged fills go (x1 &lt; x2, y1 &lt; y2). */
    @FunctionalInterface
    public interface Sink {
        void fill(int x1, int y1, int x2, int y2, int color);
    }

    private final Sink sink;
    private boolean pending;
    private int px1, py1, px2, py2, pc;
    private int in, out;

    public RectMerger(Sink sink) {
        this.sink = sink;
    }

    public void fill(int x1, int y1, int x2, int y2, int color) {
        if (x1 > x2) { int t = x1; x1 = x2; x2 = t; } // same normalization as GuiGraphics.fill
        if (y1 > y2) { int t = y1; y1 = y2; y2 = t; }
        if (x1 == x2 || y1 == y2) return; // no pixels
        in++;
        if (pending && color == pc && y1 == py1 && y2 == py2 && x1 == px2) {
            px2 = x2;
            return;
        }
        flush();
        pending = true;
        px1 = x1;
        py1 = y1;
        px2 = x2;
        py2 = y2;
        pc = color;
    }

    public void flush() {
        if (!pending) return;
        pending = false;
        out++;
        sink.fill(px1, py1, px2, py2, pc);
    }

    /** Fills received (non-empty) and rectangles sent, for the selftest. */
    public int received() { return in; }

    public int sent() { return out; }
}
