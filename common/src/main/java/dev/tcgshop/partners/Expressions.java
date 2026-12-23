package dev.tcgshop.partners;

/**
 * 2.3.0 (partners phase 4): expression rotation, pure. When a mood is needed the portrait picks among ALL the approved
 * cards (and fan art) of that mood instead of always the first one: deterministic for a seed (a call id + line number),
 * so the picture never flickers frame to frame, and never the card shown just before when there is another choice.
 */
public final class Expressions {
    private Expressions() {}

    /** Index 0..n-1 for this seed, never {@code avoid} when n &gt; 1 (-1 when n &lt;= 0). */
    public static int pick(int n, long seed, int avoid) {
        if (n <= 0) return -1;
        if (n == 1) return 0;
        int i = (int) Math.floorMod(mix(seed), (long) n);
        if (i == avoid) i = (i + 1 + (int) Math.floorMod(mix(seed ^ 0x5DEECE66DL), (long) (n - 1))) % n;
        return i;
    }

    /** The seed of a line of a call (or of any other screen: id = a per-screen number). */
    public static long seed(long id, int line) {
        return id * 0x9E3779B97F4A7C15L + line * 0xBF58476D1CE4E5B9L;
    }

    static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
