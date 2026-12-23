package dev.tcgshop.duel.quests;

import org.jetbrains.annotations.Nullable;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * 1.8.0 (Phase 4, item 18): the pure rules of the duel incentives, with no server state so the selftest can check them:
 * daily / weekly quest rotation (the same for every player, deterministic per real UTC day / week), what a finished
 * match adds to each quest, the anti-abuse filter, the 30-tier duel pass curve and its rewards, and the monthly season.
 */
public final class QuestDefs {
    private QuestDefs() {}

    /** 1.8.0: quest kinds. arg = energy type (WIN_TYPE), minimum AI level index (WIN_LEVEL), format key (WIN_FORMAT), minimum turns (LONG_GAME). */
    public enum Kind { PLAY, WIN, WIN_TYPE, WIN_LEVEL, WIN_RANKED, WIN_PVP, WIN_FORMAT, LONG_GAME, PRIZES } // 1.8.0: PRIZES = Prize cards taken (MatchEnd.prizesTaken)

    public record Quest(Kind kind, String arg, int target, int xp, long money) {
        public String key() { return kind.name().toLowerCase(Locale.ROOT); }
    }

    /** 1.8.0: what one finished match looked like for one seat (built from PtcgDuels.MatchEnd). types may be empty (unknown / seat 1). */
    public record MatchView(boolean won, boolean ai, boolean ranked, int level, int turns, @Nullable String format, List<String> types, int prizes) {
        /** 1.8.0: without the Prize count (0). */
        public MatchView(boolean won, boolean ai, boolean ranked, int level, int turns, @Nullable String format, List<String> types) {
            this(won, ai, ranked, level, turns, format, types, 0);
        }
    }

    public static final int DAILY = 3, WEEKLY = 3;
    /** 1.8.0 anti-abuse: matches shorter than this (instant concedes) give no XP or quest progress. */
    public static int MIN_TURNS = 3;
    /** 1.8.0 anti-abuse: a loss (and any PvP match) only counts with at least this many turns and real minutes (concede loops). */
    public static int LOSS_MIN_TURNS = 8, LOSS_MIN_MINUTES = 3;
    /** 1.8.0 anti-abuse: casual (not League) AI matches at Easy or Normal that count per player and real day. */
    public static int EASY_DAILY = 5;
    /** 1.8.0 anti-abuse: highest AI level the casual daily cap applies to (0 = Easy, 1 = Normal). */
    public static int CASUAL_CAP_LEVEL = 1;
    /** 1.8.0 anti-abuse: PvP matches against the same opponent that count per player and real day. */
    public static int PVP_PER_OPPONENT = 2;
    /** 1.8.0: League matches needed in a season to get its rank reward. */
    public static int SEASON_MIN_MATCHES = 3;
    /** 1.8.0 anti-abuse: different League opponents needed in a season (each League win against the AI counts as one). */
    public static int SEASON_MIN_OPPONENTS = 3;

    public static final String[] TYPES = {"fire", "water", "grass", "lightning", "psychic", "fighting", "darkness", "metal"};
    public static final String[] WEEKLY_FORMATS = {"expanded", "glc", "retro"};

    // ------------------------------------------------------------------ calendar (real UTC dates)

    public static long today() { return LocalDate.now(ZoneOffset.UTC).toEpochDay(); }

    /** 1.8.0: week index with weeks starting on Monday (epoch day 0 was a Thursday). */
    public static long weekOf(long epochDay) { return Math.floorDiv(epochDay + 3, 7); }

    /** 1.8.0: the monthly season id (year * 12 + month - 1) of an epoch day. */
    public static int seasonOf(long epochDay) {
        LocalDate d = LocalDate.ofEpochDay(epochDay);
        return d.getYear() * 12 + d.getMonthValue() - 1;
    }

    /** 1.8.0: "2026-12" for a season id. */
    public static String seasonName(int season) {
        return String.format(Locale.ROOT, "%04d-%02d", Math.floorDiv(season, 12), Math.floorMod(season, 12) + 1);
    }

    /** 1.8.0: days left in the season of that day, counting that day. */
    public static int seasonDaysLeft(long epochDay) {
        LocalDate d = LocalDate.ofEpochDay(epochDay);
        return d.lengthOfMonth() - d.getDayOfMonth() + 1;
    }

    // ------------------------------------------------------------------ rotation

    private static List<Quest> dailyTemplates(Random r) {
        List<Quest> t = new ArrayList<>();
        t.add(new Quest(Kind.PLAY, "", 3, 60, 1_000));
        t.add(new Quest(Kind.WIN, "", 2, 60, 1_500));
        t.add(new Quest(Kind.WIN_TYPE, TYPES[r.nextInt(TYPES.length)], 1, 70, 1_500));
        t.add(new Quest(Kind.WIN_LEVEL, "2", 1, 80, 2_000));
        t.add(new Quest(Kind.LONG_GAME, "12", 1, 50, 1_000));
        t.add(new Quest(Kind.WIN_RANKED, "", 1, 70, 2_000));
        t.add(new Quest(Kind.PRIZES, "", 8, 60, 1_200)); // 1.8.0: replaces the "KO an ex" idea (MatchEnd has Prize counts, not KOs)
        return t;
    }

    private static List<Quest> weeklyTemplates(Random r) {
        List<Quest> t = new ArrayList<>();
        t.add(new Quest(Kind.PLAY, "", 15, 200, 8_000));
        t.add(new Quest(Kind.WIN, "", 8, 220, 10_000));
        t.add(new Quest(Kind.WIN_TYPE, TYPES[r.nextInt(TYPES.length)], 3, 220, 10_000));
        boolean champ = r.nextInt(3) == 0; // 1.8.0: beat the Champion once, or Hard+ four times
        t.add(new Quest(Kind.WIN_LEVEL, champ ? "3" : "2", champ ? 1 : 4, 250, 15_000));
        t.add(new Quest(Kind.WIN_RANKED, "", 5, 220, 12_000));
        t.add(new Quest(Kind.WIN_PVP, "", 2, 250, 12_000));
        t.add(new Quest(Kind.WIN_FORMAT, WEEKLY_FORMATS[r.nextInt(WEEKLY_FORMATS.length)], 2, 220, 10_000));
        t.add(new Quest(Kind.PRIZES, "", 30, 220, 10_000)); // 1.8.0
        return t;
    }

    private static List<Quest> pick(List<Quest> templates, Random r, int n) {
        List<Quest> pool = new ArrayList<>(templates), out = new ArrayList<>();
        while (out.size() < n && !pool.isEmpty()) out.add(pool.remove(r.nextInt(pool.size())));
        return out;
    }

    /** 1.8.0: the 3 daily quests of a real day: the same for every player and every call (java.util.Random is fixed by spec). */
    public static List<Quest> daily(long epochDay) {
        Random r = new Random(epochDay * 0x9E3779B97F4A7C15L ^ 0x7C9D1L);
        return pick(dailyTemplates(r), r, DAILY);
    }

    /** 1.8.0: the 3 weekly quests of a week index ({@link #weekOf}). */
    public static List<Quest> weekly(long week) {
        Random r = new Random(week * 0xC2B2AE3D27D4EB4FL ^ 0x3EE7L);
        return pick(weeklyTemplates(r), r, WEEKLY);
    }

    // ------------------------------------------------------------------ progress

    /** 1.8.0: twinleaf energy names vary ("dark" / "darkness", "electric"); the quest keys use these. */
    public static String normType(String t) {
        String s = t == null ? "" : t.toLowerCase(Locale.ROOT).trim();
        return switch (s) {
            case "dark" -> "darkness";
            case "electric", "lightening" -> "lightning";
            case "steel" -> "metal";
            default -> s;
        };
    }

    /** 1.8.0: how much one match adds to a quest (0 or 1; PRIZES: the Prize cards taken). */
    public static int progress(Quest q, MatchView v) {
        return switch (q.kind()) {
            case PLAY -> 1;
            case WIN -> v.won() ? 1 : 0;
            case WIN_TYPE -> {
                if (!v.won()) yield 0;
                for (String t : v.types()) if (normType(t).equals(q.arg())) yield 1;
                yield 0;
            }
            case WIN_LEVEL -> v.won() && v.ai() && v.level() >= parse(q.arg(), 2) ? 1 : 0;
            case WIN_RANKED -> v.won() && v.ranked() ? 1 : 0;
            case WIN_PVP -> v.won() && !v.ai() ? 1 : 0;
            case WIN_FORMAT -> v.won() && v.format() != null && v.format().equalsIgnoreCase(q.arg()) ? 1 : 0;
            case LONG_GAME -> v.turns() >= parse(q.arg(), 12) ? 1 : 0;
            case PRIZES -> Math.max(0, Math.min(6, v.prizes()));
        };
    }

    private static int parse(String s, int def) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return def; }
    }

    /**
     * 1.8.0 anti-abuse: null = the match counts for that seat; otherwise the lang key of why not. Rules: a winner and at
     * least MIN_TURNS turns; a loss needs LOSS_MIN_TURNS turns and LOSS_MIN_MINUTES real minutes; casual AI matches at
     * Easy / Normal count EASY_DAILY times a day (casualToday = already counted); a PvP match needs LOSS_MIN_TURNS turns and
     * LOSS_MIN_MINUTES minutes either way and counts PVP_PER_OPPONENT times a day against the same opponent (vsOpponentToday).
     */
    @Nullable
    public static String refuse(int winnerSeat, int seat, int turns, long minutes, boolean ai, boolean ranked, int level, int casualToday, int vsOpponentToday) {
        if (winnerSeat < 0) return "tcgshop.quests.no_result";
        if (turns < MIN_TURNS) return "tcgshop.quests.too_short";
        boolean won = winnerSeat == seat;
        if (ai) {
            if (!won && (turns < LOSS_MIN_TURNS || minutes < LOSS_MIN_MINUTES)) return "tcgshop.quests.loss_short";
            if (!ranked && level <= CASUAL_CAP_LEVEL && casualToday >= EASY_DAILY) return "tcgshop.quests.easy_cap";
            return null;
        }
        if (turns < LOSS_MIN_TURNS || minutes < LOSS_MIN_MINUTES) return "tcgshop.quests.pvp_short";
        if (vsOpponentToday >= PVP_PER_OPPONENT) return "tcgshop.quests.pvp_opponent";
        return null;
    }

    /** 1.8.0 anti-abuse: does a counted casual AI match use up the daily cap? */
    public static boolean casualCapped(boolean ai, boolean ranked, int level) {
        return ai && !ranked && level <= CASUAL_CAP_LEVEL;
    }

    /**
     * 1.8.0 anti-abuse: the first-win-of-the-day pack: an AI win at Normal or higher, or a League PvP win that passes the
     * PvP house-bonus rules (turns, minutes, first win against that opponent today). Friendly PvP wins never pay it.
     */
    public static boolean firstWinEligible(boolean won, boolean ai, boolean ranked, int level, int turns, long minutes, int vsOpponentToday) {
        if (!won) return false;
        if (ai) return level >= 1;
        return ranked && turns >= dev.tcgshop.ptcg.PtcgDuels.PVP_HOUSE_BONUS_MIN_TURNS && minutes >= dev.tcgshop.ptcg.PtcgDuels.PVP_HOUSE_BONUS_MIN_MINUTES
                && vsOpponentToday <= Math.max(1, dev.tcgshop.ptcg.PtcgDuels.PVP_HOUSE_BONUS_PER_OPPONENT);
    }

    /** 1.8.0: pass XP of a counted match (before the Dex bonus). */
    public static int matchXp(MatchView v) {
        int xp = 20;
        if (v.won()) xp += v.ai() ? 20 + 5 * Math.max(0, v.level()) : 40;
        return xp;
    }

    // ------------------------------------------------------------------ duel pass

    public static final int MAX_TIER = 30;
    /** 1.8.0: Dex bonus: pass XP per party species you own cards of, at most DEX_MAX species. */
    public static int DEX_XP = 5, DEX_MAX = 6;

    /** 1.8.0: XP needed to go from tier t-1 to t (t = 1..30): 150, 160, ... 440 (8,850 in all). */
    public static int tierCost(int t) { return 150 + 10 * (t - 1); }

    /** 1.8.0: total XP needed to reach tier t. */
    public static int cumulative(int t) {
        int s = 0;
        for (int i = 1; i <= Math.min(t, MAX_TIER); i++) s += tierCost(i);
        return s;
    }

    /** 1.8.0: the tier reached with that much XP (0..30). */
    public static int tierFor(int xp) {
        int t = 0;
        while (t < MAX_TIER && xp >= cumulative(t + 1)) t++;
        return t;
    }

    public enum RewardKind { MONEY, PACK, COSMETIC }

    public record Reward(RewardKind kind, long money, String cosmetic) {}

    /** 1.8.0: duel pass cosmetics of tiers 5, 10, 15, 20 and 30 (Cosmetics keys, Rule.PASS entries of duel/Cosmetics). */
    public static final String[] PASS_COSMETICS = {"sleeve:pass_bronze", "playmat:pass_silver", "binder_cover:pass_gold",
            "phone_frame:pass_platinum", "sleeve:pass_master"};
    /** 1.8.0: tier 25 pays this instead of a cosmetic. */
    public static final long TIER_25_MONEY = 25_000;

    /** 1.8.0: the free reward of a tier: tiers 5/10/15/20/30 a cosmetic, 25 a big CobbleDollar prize, 3/8/13... a sealed pack, the rest CobbleDollars. */
    public static Reward reward(int tier) {
        if (tier == 25) return new Reward(RewardKind.MONEY, TIER_25_MONEY, "");
        if (tier == MAX_TIER) return new Reward(RewardKind.COSMETIC, 0, PASS_COSMETICS[PASS_COSMETICS.length - 1]);
        if (tier % 5 == 0) return new Reward(RewardKind.COSMETIC, 0, PASS_COSMETICS[Math.min(PASS_COSMETICS.length - 1, tier / 5 - 1)]);
        if (tier % 5 == 3) return new Reward(RewardKind.PACK, 0, "");
        return new Reward(RewardKind.MONEY, 1_000L + 250L * tier, "");
    }

    // ------------------------------------------------------------------ season rewards (League rank 0..5 at season end)

    public static final long[] SEASON_MONEY = {5_000, 12_000, 25_000, 50_000, 100_000, 200_000};
    public static final int[] SEASON_PACKS = {1, 1, 2, 3, 4, 6};

    public static long seasonMoney(int rank) { return SEASON_MONEY[Math.max(0, Math.min(SEASON_MONEY.length - 1, rank))]; }

    public static int seasonPacks(int rank) { return SEASON_PACKS[Math.max(0, Math.min(SEASON_PACKS.length - 1, rank))]; }
}
