package dev.tcgshop.shop;

import dev.tcgshop.client.binder.RectMerger;
import dev.tcgshop.client.binder.TrackedSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 1.4.0 (O, B2) selftest "gui_caches" (/tcgshop debug selftest): the pure helpers behind the GUI screen caches.
 * <ul>
 *   <li>{@link TrackedSet}: every way of changing the set (add, remove, clear, removeIf, retainAll, removeAll, addAll, the
 *       iterator's remove) changes its modification counter, so a cache keyed on it can never miss a change (the General
 *       Binder's «New» list and selection totals);</li>
 *   <li>{@link RectMerger}: thousands of random fill sequences (touching, overlapping, reversed and empty rectangles,
 *       translucent colors) give exactly the same pixels when composited in software with and without merging, and
 *       a run of touching fills collapses into one (the Personal Binder patterns).</li>
 * </ul>
 * The client-only caches (catalog, card names, ellipsis, price lists, baked binder styles, row texts) key on revisions,
 * identities and generations and cannot run on a dedicated server.
 */
public final class GuiCacheSelfTest {
    private GuiCacheSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("gui_caches: " + what);
    }

    public static String run() {
        int setChecks = trackedSet();
        int[] merge = rectMerger();
        return setChecks + " set mutations, " + merge[0] + " fill sequences (" + merge[1] + " fills -> " + merge[2] + " quads)";
    }

    private static int trackedSet() {
        TrackedSet<String> s = new TrackedSet<>();
        int n = 0, m = s.mods();
        s.add("a"); check(s.mods() != m, "add"); m = s.mods(); n++;
        s.add("a"); check(s.mods() == m, "add of a present element must not count"); n++;
        s.addAll(List.of("b", "c", "d")); check(s.mods() != m, "addAll"); m = s.mods(); n++;
        s.remove("b"); check(s.mods() != m, "remove"); m = s.mods(); n++;
        s.remove("zz"); check(s.mods() == m, "remove of a missing element must not count"); n++;
        s.removeIf(e -> e.equals("c")); check(s.mods() != m, "removeIf"); m = s.mods(); n++;
        s.add("e");
        m = s.mods();
        s.retainAll(List.of("a", "d")); check(s.mods() != m && s.size() == 2, "retainAll"); m = s.mods(); n++;
        s.removeAll(List.of("d")); check(s.mods() != m, "removeAll"); m = s.mods(); n++;
        s.add("f");
        m = s.mods();
        var it = s.iterator();
        it.next();
        it.remove(); check(s.mods() != m, "iterator remove"); m = s.mods(); n++;
        s.clear(); check(s.mods() != m && s.isEmpty(), "clear"); m = s.mods(); n++;
        s.clear(); check(s.mods() == m, "clear of an empty set must not count"); n++;
        // insertion order is kept (the selection is sent in that order)
        s.add("x"); s.add("y"); s.add("z");
        check(String.join(",", s).equals("x,y,z"), "insertion order");
        return n;
    }

    private static final int W = 48, H = 24;

    private static int[] rectMerger() {
        Random rnd = new Random(0x5EED_B2L);
        int sequences = 0, fills = 0, quads = 0;
        int[] colors = {0x30FFFFFF, 0x22000000, 0xFFB3262E, 0x80FF8800};
        for (int round = 0; round < 3000; round++) {
            List<int[]> raw = new ArrayList<>();
            int n = 1 + rnd.nextInt(40);
            int[] prev = null;
            for (int i = 0; i < n; i++) {
                int[] r;
                int kind = rnd.nextInt(6);
                if (prev != null && kind <= 2) { // continue the previous fill: touching, overlapping or with a gap
                    int x1 = kind == 0 ? prev[2] : kind == 1 ? prev[2] - 1 - rnd.nextInt(2) : prev[2] + 1;
                    r = new int[]{x1, prev[1], x1 + 1 + rnd.nextInt(4), prev[3], rnd.nextInt(5) == 0 ? colors[rnd.nextInt(colors.length)] : prev[4]};
                } else {
                    int x1 = rnd.nextInt(W), y1 = rnd.nextInt(H);
                    r = new int[]{x1, y1, x1 + rnd.nextInt(7) - 1, y1 + rnd.nextInt(3), colors[rnd.nextInt(colors.length)]}; // may be reversed or empty
                }
                raw.add(r);
                prev = new int[]{Math.min(r[0], r[2]), Math.min(r[1], r[3]), Math.max(r[0], r[2]), Math.max(r[1], r[3]), r[4]};
            }
            int[] a = canvas(), b = canvas();
            for (int[] r : raw) paint(a, r[0], r[1], r[2], r[3], r[4]);
            RectMerger m = new RectMerger((x1, y1, x2, y2, c) -> paint(b, x1, y1, x2, y2, c));
            for (int[] r : raw) m.fill(r[0], r[1], r[2], r[3], r[4]);
            m.flush();
            for (int i = 0; i < a.length; i++) check(a[i] == b[i], "sequence " + round + ": pixel " + (i % W) + "," + (i / W) + " differs");
            check(m.sent() <= m.received(), "more quads than fills");
            sequences++;
            fills += m.received();
            quads += m.sent();
        }
        // a run of touching same-row fills (a wave segment) is one quad
        RectMerger run = new RectMerger((x1, y1, x2, y2, c) -> {});
        for (int i = 0; i < 20; i += 2) run.fill(i, 5, i + 2, 6, 0x30FFFFFF);
        run.flush();
        check(run.received() == 10 && run.sent() == 1, "touching run not merged: " + run.sent());
        return new int[]{sequences, fills, quads};
    }

    private static int[] canvas() {
        int[] c = new int[W * H];
        java.util.Arrays.fill(c, 0xFF203040);
        return c;
    }

    /** Software "fill": GuiGraphics.fill's normalization, then source-over blending per channel (8-bit, rounded). */
    private static void paint(int[] px, int x1, int y1, int x2, int y2, int argb) {
        if (x1 > x2) { int t = x1; x1 = x2; x2 = t; }
        if (y1 > y2) { int t = y1; y1 = y2; y2 = t; }
        int a = argb >>> 24;
        for (int y = Math.max(0, y1); y < Math.min(H, y2); y++)
            for (int x = Math.max(0, x1); x < Math.min(W, x2); x++) {
                int d = px[y * W + x], out = 0xFF000000;
                for (int sh = 0; sh <= 16; sh += 8) {
                    int s = (argb >> sh) & 0xFF, t = (d >> sh) & 0xFF;
                    out |= ((s * a + t * (255 - a) + 127) / 255) << sh;
                }
                px[y * W + x] = out;
            }
    }
}
