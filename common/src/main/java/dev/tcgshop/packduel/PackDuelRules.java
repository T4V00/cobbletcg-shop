package dev.tcgshop.packduel;

import java.util.List;

/**
 * 2.4.0 · Pack Challenger: the numbers (no game classes; PackDuelSelfTest runs them). A pack's market value becomes a
 * difficulty from 0 to 1 on a logarithmic scale, and that one number decides everything about the team.
 */
public final class PackDuelRules {
    private PackDuelRules() {}

    /**
     * What the player will face. level / size: the team. ivs: guaranteed perfect IVs of each Pokémon (0-6). ai: Cobblemon
     * battle AI skill (0-5). items: how many of them hold an item. tier: 0 everyday Pokémon, 1 evolved ones, 2
     * competitive sets.
     */
    public record Plan(double difficulty, int level, int size, int ivs, int ai, int items, int tier) {}

    /** Knobs from the config. */
    public record Curve(int offsetLow, int offsetHigh, int floorHigh, int maxSize, int maxAi) {}

    /** 0 at easyValue or less, 1 at hardValue or more, even steps per multiplication of the price in between. */
    public static double difficulty(long value, double easyValue, double hardValue) {
        if (!(easyValue > 0) || !(hardValue > easyValue)) return 0.5;
        double d = Math.log(Math.max(1, value) / easyValue) / Math.log(hardValue / easyValue);
        return Math.max(0, Math.min(1, d));
    }

    /**
     * Lowest level a team for this difficulty may have, whatever the player brings: an expensive pack is never won with
     * (or against) a handful of level 5 Pokémon.
     */
    public static int floorLevel(double d, Curve c) { return (int) Math.round(c.floorHigh() * Math.pow(clamp(d), 1.3)); }

    /** bestLevel: the best level in the player's party. party: how many Pokémon they carry (only matters for easy packs). */
    public static Plan plan(double difficulty, int bestLevel, int party, Curve c) {
        double d = clamp(difficulty);
        int level = (int) Math.round(bestLevel + c.offsetLow() + (c.offsetHigh() - c.offsetLow()) * d);
        level = Math.max(1, Math.min(100, Math.max(level, floorLevel(d, c))));
        int size = (int) Math.round(2 + 4 * Math.min(1, d / 0.75));
        if (d < 0.35) size = Math.min(size, Math.max(2, party)); // cheap pack: never more Pokémon than you carry
        size = Math.max(1, Math.min(Math.min(6, c.maxSize()), size));
        int ivs = (int) Math.round(6 * Math.pow(d, 0.8));
        int ai = Math.max(0, Math.min(c.maxAi(), 1 + (int) Math.round(4 * d)));
        int items = d < 0.25 ? 0 : (int) Math.round(size * Math.min(1, d / 0.7));
        int tier = d < 0.3 ? 0 : d < 0.6 ? 1 : 2;
        return new Plan(d, level, size, ivs, ai, items, tier);
    }

    /** 1 (easy) to 5 (brutal), for the window. */
    public static int stars(double d) { return 1 + (int) Math.min(4, Math.floor(clamp(d) * 5)); }

    /** Could this player reasonably be offered a pack of this difficulty? (the level floor is at most 12 above their best) */
    public static boolean offered(double d, int bestLevel, Curve c) { return floorLevel(d, c) <= bestLevel + 12; }

    /**
     * Picks an index with probability proportional to value^-bias: bias 0 = all alike, 1 = a pack ten times as expensive
     * is ten times as rare. roll in [0, 1). -1 when there is nothing to pick.
     */
    public static int pick(List<Long> values, double bias, double roll) {
        double sum = 0;
        for (long v : values) sum += weight(v, bias);
        if (!(sum > 0)) return -1;
        double at = Math.max(0, Math.min(1, roll)) * sum;
        int last = -1;
        for (int i = 0; i < values.size(); i++) {
            double w = weight(values.get(i), bias);
            if (w <= 0) continue;
            last = i;
            if ((at -= w) < 0) return i;
        }
        return last;
    }

    /** Weight of a pack of that value; 0 for a pack without a price. */
    public static double weight(long value, double bias) { return value <= 0 ? 0 : Math.pow(value, -Math.max(0, bias)); }

    /**
     * The form of an evolution line at that level: "weedle>kakuna@7>beedrill@10" at 8 = "kakuna". A plain species is
     * itself.
     */
    public static String evolve(String line, int level) {
        String out = "";
        for (String step : line.split(">")) {
            int at = step.indexOf('@');
            if (at >= 0 && level < Integer.parseInt(step.substring(at + 1).trim())) break;
            out = (at < 0 ? step : step.substring(0, at)).trim();
        }
        return out;
    }

    /**
     * Do the terms the player accepted still stand? A stronger party raises the level: they see the new numbers first.
     */
    public static boolean sameTerms(int shownLevel, int shownSize, Plan now) {
        return now.level() <= shownLevel + 1 && now.size() <= shownSize;
    }

    private static double clamp(double d) { return Double.isNaN(d) ? 0 : Math.max(0, Math.min(1, d)); }
}
