package dev.tcgshop.partners.games;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** 2.4.0 (partner games): which puzzle a day has, its seed and its difficulty (pure). */
public final class Daily {
    private Daily() {}

    public static final String WHO = "who", CLOSE = "close", HILO = "hilo", LETTERS = "letters";
    public static final List<String> KINDS = List.of(WHO, CLOSE, HILO, LETTERS);
    /** Total wins with a partner at which the puzzles get harder (level 0..4). */
    private static final int[] LEVELS = {4, 10, 20, 35};
    public static final int MAX_LEVEL = LEVELS.length;

    public static int level(int wins) {
        int l = 0;
        for (int need : LEVELS) if (wins >= need) l++;
        return l;
    }

    /** Stable per player and partner; the salt (the world seed) never leaves the server. */
    public static long base(long salt, UUID player, String partner) {
        return mix(mix(mix(salt, player.getMostSignificantBits()), player.getLeastSignificantBits()), partner.hashCode());
    }

    public static long seed(long base, long day) {
        return mix(base, day * 0x9E3779B97F4A7C15L);
    }

    static long mix(long a, long b) {
        long z = (a ^ Long.rotateLeft(b, 29)) + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** The day's puzzle: every block of four days has all four kinds, and the same kind never comes twice in a row. */
    public static String kind(long base, long day) {
        long block = Math.floorDiv(day, KINDS.size());
        return order(base, block).get((int) Math.floorMod(day, (long) KINDS.size()));
    }

    private static List<String> order(long base, long block) {
        List<String> cur = shuffled(base, block);
        // only the first and second place may be swapped, so the previous block's last kind is known without recursion
        if (cur.get(0).equals(shuffled(base, block - 1).get(KINDS.size() - 1))) Collections.swap(cur, 0, 1);
        return cur;
    }

    private static List<String> shuffled(long base, long block) {
        List<String> l = new ArrayList<>(KINDS);
        Collections.shuffle(l, new Random(seed(base, ~block)));
        return l;
    }

    // ------------------------------------------------------------------ picking the mystery Pokemon

    /** What a partner leans to: their types, the generation of their region (0 = none) and their signature species. */
    public record Lean(Set<String> types, int gen, Set<String> mons) {}

    private static final int[] BASE = {0, 1, 1, 2, 4}, TYPE = {3, 4, 5, 4, 4}, GEN = {6, 5, 3, 2, 1}, SIGNATURE = {6, 4, 2, 1, 1};

    public static int weight(Mon m, Lean lean, int level) {
        int l = Math.max(0, Math.min(MAX_LEVEL, level)), w = BASE[l];
        for (String t : m.types()) if (lean.types().contains(t)) { w += TYPE[l]; break; }
        if (m.gen() == lean.gen()) w += GEN[l];
        if (lean.mons().contains(m.id())) w += SIGNATURE[l];
        return w;
    }

    /** A weighted pick that avoids the recent answers when it can (null = an empty list). */
    public static Mon pick(List<Mon> pool, Lean lean, int level, List<String> recent, Random r) {
        if (pool.isEmpty()) return null;
        long total = 0;
        for (Mon m : pool) if (!recent.contains(m.id())) total += weight(m, lean, level);
        if (total <= 0) return pool.get(r.nextInt(pool.size()));
        long at = (long) (r.nextDouble() * total);
        for (Mon m : pool) {
            if (recent.contains(m.id())) continue;
            at -= weight(m, lean, level);
            if (at < 0) return m;
        }
        return pool.get(pool.size() - 1);
    }

    // ------------------------------------------------------------------ Six Letters

    public static final int MIN_LETTERS = 5, MAX_LETTERS = 8;
    /** Shortest and longest answers per level. */
    private static final int[][] LENGTHS = {{5, 6}, {5, 7}, {6, 7}, {6, 8}, {7, 8}};
    /** Species ids of 5-8 letters whose real name has a space, a hyphen or a sign (nobody would spell them like the id). */
    private static final Set<String> NOT_WORDS = Set.of("mrmime", "mimejr", "mrrime", "typenull", "jangmoo", "hakamoo", "kommoo",
            "tapukoko", "tapulele", "tapubulu", "tapufini", "porygonz", "nidoranf", "nidoranm", "wochien", "chienpao", "tinglu",
            "chiyu", "ironmoth");

    /** Can this species id be a word of the puzzle (as a guess or as the answer)? */
    public static boolean word(String id) {
        if (id == null || id.length() < MIN_LETTERS || id.length() > MAX_LETTERS || NOT_WORDS.contains(id)) return false;
        for (int i = 0; i < id.length(); i++) if (id.charAt(i) < 'a' || id.charAt(i) > 'z') return false;
        return true;
    }

    public static boolean answerLength(String id, int level) {
        int[] l = LENGTHS[Math.max(0, Math.min(MAX_LEVEL, level))];
        return id.length() >= l[0] && id.length() <= l[1];
    }

    // ------------------------------------------------------------------ Higher or Lower

    public static final int CHAIN = 7, LIVES = 2;
    /** Smallest price ratio between two neighbours per level (closer prices = harder). */
    private static final double[] RATIO = {2.0, 1.6, 1.35, 1.2, 1.08};

    /** CHAIN different indices of prices whose neighbours differ clearly, or null when the prices do not allow it. */
    public static int[] chain(long[] prices, int level, Random r) {
        if (prices.length < CHAIN) return null;
        double min = RATIO[Math.max(0, Math.min(MAX_LEVEL, level))], max = min * 12;
        for (int attempt = 0; attempt < 40; attempt++) {
            int[] out = new int[CHAIN];
            int n = 0;
            for (int t = 0; t < 1500 && n < CHAIN; t++) {
                int c = r.nextInt(prices.length);
                if (prices[c] <= 0) continue;
                boolean ok = true;
                for (int i = 0; i < n && ok; i++) ok = out[i] != c;
                if (ok && n > 0) {
                    double a = prices[out[n - 1]], b = prices[c], ratio = Math.max(a, b) / Math.min(a, b);
                    ok = ratio >= min && ratio <= max;
                }
                if (ok) out[n++] = c;
            }
            if (n == CHAIN) return out;
        }
        return null;
    }
}
