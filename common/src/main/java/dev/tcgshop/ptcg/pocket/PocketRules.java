package dev.tcgshop.ptcg.pocket;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * 2.1.0: constants and helpers of the experimental Pocket format (engine key "pocket", sets A1 / A1a / P-A playable).
 * Mirrors engine/pocket/rules.ts; the engine stays the authority for legality.
 */
public final class PocketRules {
    public static final String FORMAT = "pocket";
    public static final int DECK_SIZE = 20, MAX_COPIES = 2, BENCH = 3, POINTS = 3, HAND_MAX = 10, ZONE_MIN = 1, ZONE_MAX = 3;
    /** 2.1.0: Energy Zone type keys (= engine ZONE_KEYS, same order). */
    public static final List<String> ZONE_TYPES = List.of("grass", "fire", "water", "lightning", "psychic", "fighting", "darkness", "metal");
    /** 2.1.0: masterball set ids whose cards can be played (every other tcgp_* set is collectible only). */
    public static final Set<String> PLAYABLE_SETS = Set.of("tcgp_a1", "tcgp_a1a", "tcgp_pa");
    private static final String PREFIX = "masterball:tcgp_";

    private PocketRules() {}

    public static boolean isPocket(@Nullable String format) {
        return FORMAT.equals(format);
    }

    /** 2.1.0: any Pocket collectible item id (masterball:tcgp_*). */
    public static boolean isPocketItem(String itemId) {
        return itemId != null && itemId.startsWith(PREFIX);
    }

    /** 2.1.0: a Pocket item of a playable set (masterball:tcgp_a1/cards/001 → tcgp_a1). */
    public static boolean isPlayableItem(String itemId) {
        if (!isPocketItem(itemId)) return false;
        int slash = itemId.indexOf('/');
        return slash > 0 && PLAYABLE_SETS.contains(itemId.substring("masterball:".length(), slash));
    }

    /** 2.1.0: zone keys kept: known, unique, at most ZONE_MAX, in the given order. */
    public static List<String> cleanZone(@Nullable List<String> zone) {
        if (zone == null) return List.of();
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (String z : zone) {
            if (z == null) continue;
            String k = z.toLowerCase(java.util.Locale.ROOT);
            if (ZONE_TYPES.contains(k) && !out.contains(k) && out.size() < ZONE_MAX) out.add(k);
        }
        return out;
    }
}
