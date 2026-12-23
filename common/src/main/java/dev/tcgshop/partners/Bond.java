package dev.tcgshop.partners;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 2.3.0 (partners phase 3): the bond math, pure (no Minecraft state) so both sides and the selftest share it.
 * <p>
 * Bond is 0..100 per partner, shown as 5 hearts (20 points each, half hearts at 10). Cozy: no decay, no fail state.
 * Earning: answering their call +1, finishing it with «Goodbye» +1, a bond chat reply 0..3 (the partners.json score),
 * one gift per in-game day (loved +5, liked +3, neutral +1, disliked 0). Calls give bond on at most
 * {@link #CALLS_PER_DAY} calls per in-game day, so dialling the partner over and over does not farm it.
 * <p>
 * Tiers ({@link #TIERS}): 10 daily check-in calls + their own ringtone, 25 a booster pack every few days, 45 the partner
 * sleeve + phone wallpaper + title; 2.3.0 (phase 4): 65 a sealed box on each bond anniversary + the shop shift hangout,
 * 85 the partner visits your shop as a customer, 100 their signed reward card + a pack every week (PartnerRewards). A tier's one-time rewards are claimed once ("&lt;partner&gt;:&lt;tier&gt;" in
 * CallState), so dropping and regaining points never pays twice.
 * <p>
 * 2.3.0 (bond, hard mode, config bondHard): reaching 100 takes at least ~45 in-game days of perfect daily play. Every
 * positive gain (calls, gifts, hangouts) is scaled by the band the bond is in ({@link #DEFAULT_GAIN_PERCENT}: 100 % below
 * 25 down to 20 % at 95+; the rest under one point carries over) and then limited by a DAILY cap per partner that falls
 * with the band ({@link #DEFAULT_DAILY_CAPS}: 3 / 3 / 2 / 1 / 1 points, and at 95-99 one point every
 * {@link #DEFAULT_SLOW_DAYS} days). Birthdays double the gains (as before) and the cap (95+: one point that day). Losses
 * are never scaled or capped, and nobody loses points when the rules change. The per-partner day ledger lives in
 * {@code CallState.Entry#reactDay} under {@link #LEDGER} keys ({@link #ledgerGot} / {@link #ledgerAdd}).
 */
public final class Bond {
    private Bond() {}

    public static final int MAX = 100;
    public static final int[] TIERS = {10, 25, 45, 65, 85, 100};
    /** Tier thresholds of the rewards this phase delivers. */
    public static final int RINGTONE = 10, CHECKIN = 10, PACKS = 25, COSMETICS = 45;
    /**
     * Tiers whose rewards arrive in a later phase. 2.3.0 (phase 4): empty, every tier is delivered now (65 / 85 / 100 by
     * {@link PartnerRewards}, also for players who passed them before phase 4: their claim key was never written).
     */
    public static final Set<Integer> LATER = Set.of();
    /** 2.3.0 (phase 4): 65 = anniversary box + shop shift, 85 = shop visit, 100 = signed reward card + weekly pack. */
    public static final int BEST = 65, TRUSTED = 85, MAX_TIER = 100;

    /** 2.3.0 (phase 4): bond gains are doubled on the partner's birthday (losses never are). */
    public static int birthdayDelta(int delta, boolean birthday) {
        return birthday && delta > 0 ? (int) Math.min(MAX, delta * 2L) : delta;
    }

    public static final int ANSWER = 1, FINISH = 1;
    public static final int CALLS_PER_DAY = 3;
    /** Points per heart (5 hearts = 100). */
    public static final int HEART = 20;

    /** The partner's own ringtone plays (Acquaintance and up); below it the default professor melody rings. */
    public static boolean ringtone(int bond) {
        return bond >= RINGTONE;
    }

    /** Clamped sum. */
    public static int add(int pts, int delta) {
        long v = (long) pts + delta;
        return (int) Math.max(0, Math.min(MAX, v));
    }

    /** Index of the highest tier reached (-1 = below the first). */
    public static int tierIndex(int pts) {
        int t = -1;
        for (int i = 0; i < TIERS.length; i++) if (pts >= TIERS[i]) t = i;
        return t;
    }

    /** The highest threshold reached (0 = none). */
    public static int tier(int pts) {
        int i = tierIndex(pts);
        return i < 0 ? 0 : TIERS[i];
    }

    /** The next threshold above pts (-1 = max bond). */
    public static int next(int pts) {
        for (int t : TIERS) if (pts < t) return t;
        return -1;
    }

    /** Thresholds crossed going from before to after (ascending; empty when nothing new or going down). */
    public static List<Integer> crossed(int before, int after) {
        List<Integer> out = new ArrayList<>();
        for (int t : TIERS) if (before < t && after >= t) out.add(t);
        return out;
    }

    /** Thresholds reached at pts whose claim key is not in claimed yet (the idempotent reward rule). */
    public static List<Integer> unclaimed(String partner, int pts, Set<String> claimed) {
        List<Integer> out = new ArrayList<>();
        for (int t : TIERS) if (pts >= t && !claimed.contains(claimKey(partner, t))) out.add(t);
        return out;
    }

    public static String claimKey(String partner, int tier) {
        return partner + ":" + tier;
    }

    /** Hearts in half steps: 0..10 (10 = five full hearts). */
    public static int halfHearts(int pts) {
        return Math.max(0, Math.min(10, pts / (HEART / 2)));
    }

    // ------------------------------------------------------------------ 2.3.0 (bond): hard mode

    /** Lower bounds of the gain bands 1..5 (band 0 = below 25; band 5 = 95..99, the slow band). */
    public static final int[] BANDS = {25, 45, 65, 85, 95};
    public static final int SLOW_BAND = 5;
    /** Default daily caps of bands 0..4 (0-24, 25-44, 45-64, 65-84, 85-94); band 5 = 1 point every SLOW_DAYS days. */
    public static final int[] DEFAULT_DAILY_CAPS = {3, 3, 2, 1, 1};
    /** Default gain scale (percent) of bands 0..5. */
    public static final int[] DEFAULT_GAIN_PERCENT = {100, 75, 50, 35, 25, 20};
    public static final int DEFAULT_SLOW_DAYS = 3;

    /** The gain band of a bond value: 0 (below 25) .. 5 (95-99; 100 is band 5 too, but nothing is gained there). */
    public static int band(int pts) {
        int b = 0;
        for (int t : BANDS) if (pts >= t) b++;
        return b;
    }

    /** Points a partner's bond may still grow on one day at pts (band 5: 1, gated by {@link #slowOpen}); 0 at max bond. */
    public static int dailyCap(int pts, int[] caps, boolean birthday) {
        if (pts >= MAX) return 0;
        int b = band(pts);
        if (b >= SLOW_BAND) return 1;
        int c = caps != null && b < caps.length ? Math.max(0, caps[b]) : DEFAULT_DAILY_CAPS[b];
        return birthday ? c * 2 : c;
    }

    /** Gain scale (percent) of the band pts is in. */
    public static int gainPercent(int pts, int[] pct) {
        int b = band(pts);
        return pct != null && b < pct.length ? Math.max(0, pct[b]) : DEFAULT_GAIN_PERCENT[b];
    }

    /** The 95-99 band grows one point every {@code slowDays} days (lastSlow &lt; 0 = never yet; a birthday opens it). */
    public static boolean slowOpen(long lastSlow, long today, int slowDays, boolean birthday) {
        return birthday || lastSlow < 0 || today < lastSlow || today - lastSlow >= Math.max(1, slowDays);
    }

    /**
     * One positive gain under the hard rules. points = whole points to add; frac = hundredths carried to the next gain
     * (0..99); capped = some of it was cut by the daily cap / slow band; slow = a point of the 95-99 band was used.
     */
    public record Gain(int points, long frac, boolean capped, boolean slow) {}

    /**
     * Applies a raw gain (already doubled on a birthday) at bond pts: scaled by the band of pts, plus the carried
     * {@code frac} hundredths, then cut point by point at the daily cap (earnedToday counts this partner's points of the
     * day, every band) and the slow band (one point, only when {@code slowOpen}). Whole points over the cap are lost; the
     * remainder under one point is kept. 2.3.0 (bond fix): a gain cut by the cap never lowers the hundredths already carried
     * (before, a point formed from the carry and then cut took the carry with it).
     */
    public static Gain hardGain(int pts, int raw, long frac, int earnedToday, boolean birthday, boolean slowOpen, int[] caps, int[] pct) {
        long carry = Math.max(0, Math.min(99, frac));
        if (raw <= 0 || pts >= MAX) return new Gain(0, carry, false, false);
        long budget = carry + (long) raw * gainPercent(pts, pct);
        int whole = (int) Math.min(MAX, budget / 100);
        long rest = budget % 100;
        int given = 0;
        boolean capped = false, slow = false;
        while (given < whole) {
            int at = pts + given;
            if (at >= MAX) break;
            if (earnedToday + given >= dailyCap(at, caps, birthday)) {
                capped = true;
                break;
            }
            if (band(at) >= SLOW_BAND) {
                if (!slowOpen || slow) {
                    capped = true;
                    break;
                }
                slow = true;
            }
            given++;
        }
        return new Gain(given, capped ? Math.max(rest, carry) : rest, capped, slow);
    }

    /**
     * 2.3.0 (bond): the progress a gain really made, in hundredths of a point (whole points x 100 plus the change of the carried
     * hundredths); never negative. Below one point (85+: 25 % of a 1-point gain = 25) it still counts and is shown.
     */
    public static int progress(Gain g, long carryBefore) {
        long carry = Math.max(0, Math.min(99, carryBefore));
        return (int) Math.max(0, Math.min(MAX * 100L, g.points() * 100L + g.frac() - carry));
    }

    /** 2.3.0 (bond): "+0.25", "+0.5", "+1" (hundredths of a point as the player reads them; always a dot). */
    public static String progressText(int hundredths) {
        int h = Math.max(0, hundredths), whole = h / 100, rest = h % 100;
        if (rest == 0) return "+" + whole;
        return "+" + whole + "." + (rest % 10 == 0 ? String.valueOf(rest / 10) : (rest < 10 ? "0" : "") + rest);
    }

    /**
     * 2.3.0 (bond): whole points this partner's bond may still grow today under the hard rules: the daily cap of the band pts
     * is in, minus the day's points so far (every band); at 95-99 the one point only while the slow gate is open. 0 at max
     * bond too (nothing to gain there; {@link #capBlocks} tells the two apart).
     */
    public static int capLeft(int pts, int earnedToday, boolean birthday, boolean slowOpen, int[] caps) {
        if (pts >= MAX) return 0;
        if (band(pts) >= SLOW_BAND && !slowOpen) return 0;
        return Math.max(0, dailyCap(pts, caps, birthday) - Math.max(0, earnedToday));
    }

    /**
     * 2.3.0 (bond): a gift or a hangout must wait (the item, the day's gift and the hangout day are kept): the bond could still
     * grow (below max) but today's cap is used up. At max bond nothing is blocked: gifts and hangouts never gave more there.
     */
    public static boolean capBlocks(int pts, int capLeft) {
        return pts < MAX && capLeft <= 0;
    }

    /** Ticks of one in-game day. */
    public static final long DAY_TICKS = 24000L;

    /**
     * 2.3.0 (bond): the in-game day number the partner systems use: the world clock (time of day) / 24,000, or, when the
     * doDaylightCycle game rule is off (the clock never moves), the world's total game time / 24,000, so the daily bond
     * cap, gifts, hangouts and the 95-99 slow band still reset.
     */
    public static long dayOf(long dayTime, long gameTime, boolean daylightCycle) {
        return Math.max(0, daylightCycle ? dayTime : gameTime) / DAY_TICKS;
    }

    /** Key prefix of the per-partner day ledger in CallState.Entry#reactDay ("bond:day:id", "bond:got:id", ...). */
    public static final String LEDGER = "bond:";

    public static String ledgerKey(String part, String partner) {
        return LEDGER + part + ":" + partner;
    }

    /** Points this partner already gained on {@code today} (0 when the ledger is from another day). */
    public static int ledgerGot(Map<String, Long> ledger, String partner, long today) {
        Long d = ledger.get(ledgerKey("day", partner));
        if (d == null || d != today) return 0;
        return (int) Math.max(0, Math.min(MAX, ledger.getOrDefault(ledgerKey("got", partner), 0L)));
    }

    /** Records a gain: points of the day, the carried hundredths, the day a 95+ point was used. */
    public static void ledgerAdd(Map<String, Long> ledger, String partner, long today, Gain g) {
        int got = ledgerGot(ledger, partner, today) + g.points();
        ledger.put(ledgerKey("day", partner), today);
        ledger.put(ledgerKey("got", partner), (long) got);
        ledger.put(ledgerKey("frac", partner), g.frac());
        if (g.slow()) ledger.put(ledgerKey("slow", partner), today);
    }

    public static long ledgerFrac(Map<String, Long> ledger, String partner) {
        return ledger.getOrDefault(ledgerKey("frac", partner), 0L);
    }

    public static long ledgerSlow(Map<String, Long> ledger, String partner) {
        return ledger.getOrDefault(ledgerKey("slow", partner), -1L);
    }

    /**
     * Days of play to go from 0 to 100 when every day brings the same raw gains (the selftest's balance check); every =
     * play one day out of this many; -1 = never within 5,000 days.
     */
    public static int daysToMax(int[] rawPerDay, int every, int[] caps, int[] pct, int slowDays) {
        int pts = 0;
        long frac = 0, lastSlow = -1;
        for (int day = 0; day < 5000; day++) {
            if (pts >= MAX) return day;
            if (day % Math.max(1, every) != 0) continue;
            int got = 0;
            for (int raw : rawPerDay) {
                Gain g = hardGain(pts, raw, frac, got, false, slowOpen(lastSlow, day, slowDays, false), caps, pct);
                pts += g.points();
                got += g.points();
                frac = g.frac();
                if (g.slow()) lastSlow = day;
            }
        }
        return pts >= MAX ? 5000 : -1;
    }

    /** Bond points of a gift reaction. */
    public static int giftPoints(String reaction) {
        return switch (reaction == null ? "" : reaction) {
            case GiftTags.LOVED -> 5;
            case GiftTags.LIKED -> 3;
            case GiftTags.NEUTRAL -> 1;
            default -> 0;
        };
    }

    /** Whether call bond is still available today: calls counted on day {@code countDay}, {@code count} of them. */
    public static boolean callBondLeft(long countDay, int count, long today) {
        return countDay != today || count < CALLS_PER_DAY;
    }

    /** A periodic reward is due: never given (last &lt; 0) or every {@code every} days since the last one. */
    public static boolean due(long last, long today, int every) {
        return last < 0 || today - last >= Math.max(1, every);
    }
}
