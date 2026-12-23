package dev.tcgshop.partners.games;

import java.util.List;

/**
 * 2.4.0 (partner games): the facts of one Pokemon species the puzzles compare. Types are lower-case ids ("" = no second
 * type), height in decimetres, weight in hectograms (Cobblemon's own units), stage = 1 + the number of pre-evolutions.
 */
public record Mon(String id, int dex, String t1, String t2, int gen, int stage, int height, int weight) {
    public Mon {
        id = id == null ? "" : id;
        t1 = t1 == null ? "" : t1;
        t2 = t2 == null ? "" : t2;
    }

    public boolean hasType(String t) {
        return t != null && !t.isEmpty() && (t.equals(t1) || t.equals(t2));
    }

    public boolean sharesType(Mon o) {
        return o != null && (hasType(o.t1) || hasType(o.t2));
    }

    public List<String> types() {
        return t2.isEmpty() ? List.of(t1) : List.of(t1, t2);
    }

    /** Last National Dex number of each generation. */
    private static final int[] GEN_END = {151, 251, 386, 493, 649, 721, 809, 905, 1025};

    public static int genOf(int dex) {
        for (int i = 0; i < GEN_END.length; i++) if (dex <= GEN_END[i]) return i + 1;
        return GEN_END.length;
    }

    /** The generation of a partner's home region (0 = unknown). */
    public static int genOfRegion(String region) {
        return switch (region == null ? "" : region) {
            case "kanto" -> 1;
            case "johto" -> 2;
            case "hoenn" -> 3;
            case "sinnoh" -> 4;
            case "unova" -> 5;
            case "kalos" -> 6;
            case "alola" -> 7;
            case "galar", "hisui" -> 8;
            case "paldea" -> 9;
            default -> 0;
        };
    }
}
