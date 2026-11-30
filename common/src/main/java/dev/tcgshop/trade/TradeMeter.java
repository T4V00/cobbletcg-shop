package dev.tcgshop.trade;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 1.2: the "fair / good for you / good for them" meter of the trade screens, and the Wandering Collector screen's
 * auto-fill. Pure (client and server; tested by CardFilterSelfTest). Values are market values: give = what you hand over,
 * get = what you receive. The collector's own acceptance rule (TraderEntity.MIN_RATIO, talk options) is unchanged; this
 * only describes the offer.
 */
public final class TradeMeter {
    private TradeMeter() {}

    public enum Verdict {
        /** Below the other side's minimum (the collector refuses). */
        REFUSED("refused"),
        /** You give clearly less than you get. */
        GOOD_FOR_YOU("good_you"),
        FAIR("fair"),
        /** You give clearly more than you get. */
        GOOD_FOR_THEM("good_them");

        public final String key;

        Verdict(String key) { this.key = key; }
    }

    /** Fair band around an even trade: from 95 % to 110 % of what you get. */
    public static final double FAIR_LOW = 0.95, FAIR_HIGH = 1.10;

    /** minRatio = the least the other side accepts (give / get), 0 = no minimum (player trades). */
    public static Verdict verdict(long give, long get, double minRatio) {
        if (get <= 0) return give > 0 ? Verdict.GOOD_FOR_THEM : Verdict.FAIR;
        double r = give / (double) get;
        if (minRatio > 0 && r < minRatio - 1e-9) return Verdict.REFUSED;
        if (r < FAIR_LOW) return Verdict.GOOD_FOR_YOU;
        if (r <= FAIR_HIGH) return Verdict.FAIR;
        return Verdict.GOOD_FOR_THEM;
    }

    /**
     * Needle position 0..1 (0.5 = even): log2 of give / get, clamped to [-1, 1] (half or double), so "good for you" is on
     * the left and "good for them" on the right.
     */
    public static float needle(long give, long get) {
        if (give <= 0 && get <= 0) return 0.5f;
        if (get <= 0) return 1f;
        if (give <= 0) return 0f;
        double x = Math.log(give / (double) get) / Math.log(2);
        return (float) ((Math.max(-1, Math.min(1, x)) + 1) / 2);
    }

    /** Least value you must give for the collector to accept, for cards worth get together. */
    public static long minimumGive(long get, double minRatio) {
        return (long) Math.ceil(get * minRatio - 1e-9);
    }

    /**
     * Auto-fill: picks up to max of the candidate cards (values; preferred = duplicates, used first) so their sum reaches
     * target while giving away as little as possible. Greedy: whenever one card alone covers what is missing, the cheapest
     * such card closes it (preferred ones first); otherwise the most valuable remaining card is added. First duplicates,
     * topped up with the other cards; if that cannot reach the target within max cards (the duplicates used up the limit),
     * it starts over with every card, duplicates only winning ties. Returns the indices picked (in picking order); the
     * caller checks whether the sum reaches the target.
     */
    public static List<Integer> autoFill(long[] values, boolean[] preferred, long target, int max) {
        if (values == null || target <= 0 || max <= 0) return new ArrayList<>();
        List<Integer> picks = new ArrayList<>();
        boolean[] used = new boolean[values.length];
        long sum = greedy(values, preferred, used, picks, 0, target, max, 1); // duplicates only
        sum = greedy(values, preferred, used, picks, sum, target, max, 0); // then the rest
        if (sum < target) { // the duplicates took the slots: every card, duplicates as a tie-break
            List<Integer> again = new ArrayList<>();
            long s2 = greedy(values, preferred, new boolean[values.length], again, 0, target, max, 2);
            if (s2 > sum) { picks = again; sum = s2; }
        }
        // drop cards that turned out unnecessary (a later big card may cover what earlier small ones did), cheapest first
        List<Integer> order = new ArrayList<>(picks);
        order.sort(Comparator.comparingLong(i -> values[i]));
        for (int i : order) {
            if (sum - values[i] >= target) { picks.remove(Integer.valueOf(i)); sum -= values[i]; }
        }
        return picks;
    }

    /** One greedy run; mode 1 = preferred cards only, 0 = any card, 2 = any card with preferred ones winning ties. Returns the new sum. */
    private static long greedy(long[] values, boolean[] preferred, boolean[] used, List<Integer> picks, long sum, long target, int max, int mode) {
        while (sum < target && picks.size() < max) {
            long missing = target - sum;
            int closer = -1, biggest = -1;
            for (int i = 0; i < values.length; i++) {
                if (used[i] || values[i] <= 0) continue;
                boolean pref = preferred != null && i < preferred.length && preferred[i];
                if (mode == 1 && !pref) continue;
                if (values[i] >= missing && (closer < 0 || values[i] < values[closer] || mode == 2 && values[i] == values[closer] && pref)) closer = i;
                if (biggest < 0 || values[i] > values[biggest] || mode == 2 && values[i] == values[biggest] && pref) biggest = i;
            }
            int pick = closer >= 0 ? closer : biggest;
            if (pick < 0) break;
            used[pick] = true;
            picks.add(pick);
            sum += values[pick];
        }
        return sum;
    }
}
