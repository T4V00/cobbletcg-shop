package dev.tcgshop.bandolier;

import java.util.Map;
import java.util.TreeMap;

/**
 * 2.3.0: the pure storage math of the Ball Bandolier (no Minecraft classes, so the selftest runs anywhere). Every count
 * is clamped to [0, cap]: deposits never go past the cap, withdrawals never below zero, and huge or negative requests
 * (a tampered payload) can not overflow or create balls.
 */
public final class BandolierMath {
    private BandolierMath() {}

    /** How many of {@code offered} fit on top of {@code stored} with that cap (0..offered). */
    public static int acceptable(int stored, int offered, int cap) {
        if (offered <= 0 || cap <= 0) return 0;
        long room = (long) cap - Math.max(0, stored);
        if (room <= 0) return 0;
        return (int) Math.min(room, offered);
    }

    /** How many can be taken out when asking for {@code wanted} with {@code stored} inside (0..stored). */
    public static int withdrawable(int stored, int wanted) {
        if (stored <= 0 || wanted <= 0) return 0;
        return Math.min(stored, wanted);
    }

    /**
     * A copy of the map with {@code delta} added to that id, clamped to [0, max(cap, old count)] (a count above a lowered
     * cap is kept, never cut); a zero count removes the entry.
     */
    public static TreeMap<String, Integer> with(Map<String, Integer> balls, String id, long delta, int cap) {
        TreeMap<String, Integer> out = new TreeMap<>(balls == null ? Map.of() : balls);
        int old = Math.max(0, out.getOrDefault(id, 0));
        long now = delta > Long.MAX_VALUE - old ? Long.MAX_VALUE : old + delta; // saturating: no overflow
        int v = (int) Math.max(0, Math.min(Math.max(old, Math.max(0, cap)), now));
        if (v <= 0) out.remove(id);
        else out.put(id, v);
        return out;
    }

    /** Sanitises a stored map (broken data): drops blank ids and non-positive counts. Counts above the cap are kept. */
    public static TreeMap<String, Integer> clean(Map<String, Integer> balls) {
        TreeMap<String, Integer> out = new TreeMap<>();
        if (balls == null) return out;
        for (Map.Entry<String, Integer> e : balls.entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank() || e.getValue() == null) continue;
            if (e.getValue() > 0) out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    /** Total balls (long: many types x a large cap never overflows). */
    public static long total(Map<String, Integer> balls) {
        long t = 0;
        if (balls != null) for (Integer v : balls.values()) if (v != null && v > 0) t += v;
        return t;
    }
}
