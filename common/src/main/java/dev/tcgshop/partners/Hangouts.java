package dev.tcgshop.partners;

import java.util.List;

/**
 * 2.3.0 (partners phase 4): the daily hangouts of the phone "Partner" app, pure rules (the server side is
 * {@link PartnerHangouts}). One hangout per in-game day with the active partner, validated by the server:
 * <ul>
 *   <li>pack: pack-opening night (bond 10+): the next pack the player opens that day is watched; the partner reacts to
 *       the best pull in their own voice, +2 and +3 more when a pulled card matches one of their loved gift tags;</li>
 *   <li>duel: practice duel (bond 25+): a real TCG duel against the AI playing the partner's themed deck (partners.json
 *       "deck" = a TCG gym type, its deck A), +3 for playing and +2 more for a win; a duel that never starts refunds the day;</li>
 *   <li>photo: photo walk: a screenshot frame with their portrait and a discreet art credit, +2 once the photo is taken;</li>
 *   <li>shift: shop shift (bond 65+): customer arrivals in the player's shops x (1 + shiftArrivalBoost) for the rest of
 *       that in-game day, +3.</li>
 * </ul>
 */
public final class Hangouts {
    private Hangouts() {}

    public static final String PACK = "pack", DUEL = "duel", PHOTO = "photo", SHIFT = "shift";
    public static final List<String> KINDS = List.of(PACK, DUEL, PHOTO, SHIFT);

    /** Why a hangout cannot start ("" = it can). 2.3.0 (bond): CAPPED = today's bond is maxed (hard bond; the day is kept). */
    public static final String OK = "", UNKNOWN = "unknown", LOCKED = "locked", DONE = "done", CAPPED = "capped";

    public static final int PACK_BASE = 2, PACK_LOVED = 3, DUEL_BASE = 3, DUEL_WIN = 2, PHOTO_BASE = 2, SHIFT_BASE = 3;
    /** Lowest rarity tier (0..3) of a "great" pull. */
    public static final int GREAT_TIER = 2;
    /** Pull reactions (PartnerLines topics pull_&lt;r&gt;). */
    public static final String PULL_LOVED = "loved", PULL_GREAT = "great", PULL_OK = "ok";

    public static boolean known(String kind) {
        return kind != null && KINDS.contains(kind);
    }

    /** Bond needed to unlock a hangout. */
    public static int minBond(String kind) {
        return switch (kind == null ? "" : kind) {
            case PACK -> 10;
            case DUEL -> 25;
            case SHIFT -> Bond.BEST;
            default -> 0;
        };
    }

    /** Whether a hangout can start today: "" or the reason (unknown / locked / done). */
    public static String check(String kind, int bond, long hangoutDay, long today) {
        if (!known(kind)) return UNKNOWN;
        if (bond < minBond(kind)) return LOCKED;
        if (hangoutDay == today) return DONE;
        return OK;
    }

    /** Pack night reaction: loved (a card matched a loved tag), else great (best tier &gt;= GREAT_TIER), else ok. */
    public static String pullReaction(boolean loved, int bestTier) {
        return loved ? PULL_LOVED : bestTier >= GREAT_TIER ? PULL_GREAT : PULL_OK;
    }

    public static int pullPoints(boolean loved) {
        return PACK_BASE + (loved ? PACK_LOVED : 0);
    }

    /** Practice duel bond: played (outcome != -2) +3, won +2 more. */
    public static int duelPoints(boolean won) {
        return DUEL_BASE + (won ? DUEL_WIN : 0);
    }

    /** Shop shift arrival multiplier while the shift runs (boost clamped 0..2). */
    public static double shiftMult(boolean active, double boost) {
        return active ? 1 + Math.max(0, Math.min(2, boost)) : 1;
    }
}
