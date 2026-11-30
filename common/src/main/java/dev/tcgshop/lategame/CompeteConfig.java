package dev.tcgshop.lategame;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 1.3 (C5) config/tcgshop-compete.json: the money values of the "events and competition" systems of the Empire app
 * (FEATURES_1_3.md items 19, 20, 21, 22, 58, 60, 61, 64): TCG conventions, official leagues, sponsored PvP, the
 * Cobbledome arena, the world championship, celebrity visits, the rivalry with Don Cobbledome and gang wars against the
 * thieves. Their unlock prices stay in config/tcgshop-lategame.json (empireUnlockPrices), like every Empire system.
 * <p>
 * {@link #version} is the schema version: a file without it (or older) is migrated by {@link #sanitize()} (missing
 * values keep their defaults, arrays of the wrong length are padded with the defaults / cut, nothing set is changed)
 * and written back with the current version. All amounts are CobbleDollars; one in-game day = 24000 ticks and one
 * in-game hour = 1000 ticks of game time; "days" of the daily processing are phone days (overworld day counter).
 */
public class CompeteConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-compete.json");
    public static final int VERSION = 1;
    public static final long MAX = LateGameConfig.MAX_PRICE;

    public static CompeteConfig INSTANCE = new CompeteConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int version = VERSION;

    // ---------------------------------------------------------------- TCG conventions (item 19)
    public boolean convEnabled = true;
    /** [Local expo, Regional convention, World TCG Expo]: base price, x (1 + convTierScale x the shop's tier rank). */
    public long[] convPrice = {2_000_000_000L, 12_000_000_000L, 60_000_000_000L};
    public double convTierScale = 0.10;
    public int[] convHours = {16, 24, 24};
    /** Convention visitors that walk in (one every few seconds while the shop is open, has room and is run). */
    public int[] convVisitors = {24, 48, 96};
    public double[] convArrivals = {1.5, 2.0, 2.5};
    /** Exhibitor stands, the rent each filled stand pays and the ticket each visitor who came pays (all x the tier factor). */
    public int[] convStands = {6, 12, 24};
    public long[] convStandRent = {150_000_000L, 400_000_000L, 1_000_000_000L};
    public long[] convTicket = {50_000_000L, 150_000_000L, 400_000_000L};
    /** Convention tournament: hype per round won (3 rounds) and the prize for winning the final (x the tier factor). */
    public double convHypePerWin = 0.10;
    public long[] convTournamentPrize = {500_000_000L, 4_000_000_000L, 20_000_000_000L};
    public int convCooldownDays = 3;
    /** Conventions from this size up (0-2, 3 = never) are announced to the whole server. */
    public int convAnnounceFrom = 1;

    // ---------------------------------------------------------------- official leagues (item 20)
    public boolean leagueEnabled = true;
    /** Divisions [Regional, National, Continental, Masters, Legends]: weekly entry fee and the League rating needed. */
    public long[] leagueFee = {100_000_000L, 1_000_000_000L, 10_000_000_000L, 100_000_000_000L, 1_000_000_000_000L};
    public int[] leagueMinRating = {0, 1100, 1250, 1400, 1550};
    public int leagueWeekDays = 7;
    /** Points of a League win against the house by level [easy, normal, hard, champion] and of a League win against a player. */
    public int[] leagueAiPoints = {1, 2, 4, 6};
    public int leaguePvpPoints = 8;
    public int leagueMaxWinsPerDay = 8;
    /** Lowest house level [0 easy ... 3 champion] whose League wins score in each division. */
    public int[] leagueAiMinLevel = {0, 1, 2, 2, 3};
    /** Most points League wins against the house add in one week, as a multiple of the division's leagueNpcMean. */
    public double leagueAiPointsCap = 1.0;
    /** Average weekly points of the NPC entrants of each division and how many of them play. */
    public int[] leagueNpcMean = {8, 14, 22, 32, 45};
    public int leagueNpcCount = 11;
    /** Prize by final place (1st, 2nd...) as a multiple of the entry fee; places beyond the list win nothing. */
    public double[] leaguePrizeMult = {6.0, 3.0, 1.8, 1.2, 1.0, 0.6};
    /** Reputation in every shop of yours during the next week by final place (1st...), + leagueRepDivision per division above Regional. */
    public int[] leagueRep = {6, 4, 3, 2, 1};
    public int leagueRepDivision = 1;

    // ---------------------------------------------------------------- sponsored PvP (item 21)
    public boolean sponsorEnabled = true;
    /** Stakes a player can put on their next PvP match. */
    public long[] sponsorStakes = {10_000_000L, 100_000_000L, 1_000_000_000L, 10_000_000_000L, 100_000_000_000L};
    /** Share of the pot the house keeps. */
    public double sponsorHouseCut = 0.05;
    public int sponsorStakeHours = 24;
    /** Prize pools: sizes, organiser fee share, prizes per pool, days a pool runs, prizes one winner can take from one pool. */
    public long[] sponsorPools = {1_000_000_000L, 10_000_000_000L, 100_000_000_000L};
    public double sponsorPoolFee = 0.20;
    public int sponsorPrizes = 10, sponsorPoolDays = 7, sponsorPrizesPerWinner = 2;
    /** Reputation in every shop of the sponsor while the pool runs, by pool size. */
    public int[] sponsorRep = {3, 5, 8};

    // ---------------------------------------------------------------- Cobbledome arena (item 22)
    public boolean arenaEnabled = true;
    /** Shows [Pro showdown, Exhibition match, Grand gala]: hosting cost, base audience. */
    public long[] arenaCost = {500_000_000L, 1_500_000_000L, 6_000_000_000L};
    public int[] arenaAudience = {20_000, 40_000, 80_000};
    /** Ticket prices [cheap, normal, premium] and the share of the possible audience that pays each. */
    public long[] arenaTicket = {50_000L, 120_000L, 300_000L};
    public double[] arenaTicketDraw = {1.0, 0.8, 0.5};
    /** Concessions each spectator buys. */
    public long arenaConcession = 20_000L;
    /** Seat levels 0-3: capacity of each and price of levels 1-3. */
    public int[] arenaSeats = {25_000, 40_000, 60_000, 90_000};
    public long[] arenaSeatPrice = {2_000_000_000L, 8_000_000_000L, 30_000_000_000L};
    public long arenaScreenPrice = 5_000_000_000L, arenaBoxesPrice = 10_000_000_000L;
    public double arenaScreenHype = 0.20, arenaBoxesShare = 0.15;
    /** Revenue x this when you win / lose the match of an Exhibition or a Grand gala. */
    public double[] arenaWinMult = {1.0, 1.5, 2.0};
    public double[] arenaLoseMult = {1.0, 0.7, 0.6};
    /** Revenue share kept when you do not play your match within arenaNoShowHours. */
    public double arenaNoShowMult = 0.3;
    public int arenaNoShowHours = 2, arenaShowHours = 2, arenaCooldownHours = 24;
    public int arenaRep = 3, arenaRepDays = 2;

    // ---------------------------------------------------------------- world championship (item 58)
    public boolean worldsEnabled = true;
    /** Phone days of one championship year and the days at its end when the championship is played. */
    public int worldsYearDays = 120, worldsOpenDays = 7;
    public long worldsFee = 250_000_000_000L;
    public int worldsMinRating = 1400;
    /** AI level of each round [easy 0 .. champion 3]. */
    public int[] worldsLevels = {1, 2, 2, 3, 3};
    /** Prize as a multiple of the fee by rounds won (0..5). */
    public double[] worldsPrizeMult = {0, 0.25, 0.5, 1.0, 2.0, 6.0};
    /** Reputation in every shop of the world champion until the next championship. */
    public int worldsRep = 6;

    // ---------------------------------------------------------------- celebrity visits (item 60)
    public boolean celebEnabled = true;
    /** Celebrities [streamer, DJ, professor, world champion, pop idol, legendary collector]: base price, x (1 + celebTierScale x tier rank). */
    public long[] celebPrice = {300_000_000L, 1_000_000_000L, 3_000_000_000L, 8_000_000_000L, 20_000_000_000L, 50_000_000_000L};
    public double celebTierScale = 0.10;
    public int celebHours = 24;
    /** Fans that come during the visit, customer arrivals x, whale weight x and reputation while the celebrity is in town. */
    public int[] celebCrowd = {12, 20, 28, 40, 60, 80};
    public double[] celebArrivals = {1.4, 1.6, 1.8, 2.0, 2.5, 3.0};
    public double[] celebWhales = {1.0, 1.2, 1.5, 1.8, 2.0, 3.0};
    public int[] celebRep = {2, 3, 4, 5, 6, 8};
    public int celebAnnounceFrom = 2;

    // ---------------------------------------------------------------- rivalry with Don Cobbledome (item 61)
    public boolean rivalryEnabled = true;
    /** true = Don Cobbledome starts sabotaging every player who reached the late game (unlocking only opens the war room). */
    public boolean rivalryAutoStart = true;
    /** Heat (0-100) added each day, + this per Don Cobbledome piece you bought; chance of a sabotage a day = heat / 100 x rivalrySabotageMax. */
    public int rivalryHeatDaily = 6, rivalryHeatPerPiece = 2;
    public double rivalrySabotageMax = 0.5;
    public double priceWarCut = 0.35;
    public int priceWarHours = 24;
    public int stockRaidItems = 6;
    public double stockRaidPay = 0.6;
    public int poachHours = 24, poachRetentionDays = 20;
    public double poachRetentionRate = 0.0005;
    public int smearRep = 5, smearDays = 2;
    /** Defences [legal team, security contract, loyalty contracts]: price per block = max(base, capital x rate). */
    public long[] rivalryDefenseBase = {300_000_000L, 500_000_000L, 400_000_000L};
    public double[] rivalryDefenseRate = {0.002, 0.003, 0.002};
    public int rivalryDefenseDays = 7, rivalryDefenseMaxDays = 60;
    /** Counterattacks [ad blitz, steal his customers, expose him]: price = max(base, capital x rate) and the heat each removes. */
    public long[] rivalryAttackBase = {500_000_000L, 300_000_000L, 2_000_000_000L};
    public double[] rivalryAttackRate = {0.001, 0.0005, 0.003};
    public int[] rivalryAttackHeat = {20, 15, 50};
    public double rivalryBlitzBonus = 0.30;
    public int rivalryBlitzHours = 12, rivalryStealWave = 12, rivalryExposeDays = 3, rivalryExposeRep = 3;

    // ---------------------------------------------------------------- gang wars (item 64)
    public boolean gangEnabled = true;
    public int gangStartStrength = 50, gangRebuildStrength = 35, gangDailyGrowth = 3, gangGrowEscape = 2, gangCaughtHit = 1;
    /** Thief arrivals x (gangThiefBase + gangThiefScale x strength / 100) at your shops; x gangBrokenThieves while the gang is dismantled. */
    public double gangThiefBase = 0.6, gangThiefScale = 0.8, gangBrokenThieves = 0.5;
    public int gangBrokenDays = 7;
    /** Security companies [patrol, task force, black ops]: price per block = max(base, capital x rate), raids a day, power, strength removed. */
    public long[] gangPriceBase = {500_000_000L, 2_000_000_000L, 8_000_000_000L};
    public double[] gangPriceRate = {0.0005, 0.002, 0.006};
    public int[] gangRaids = {1, 2, 3};
    public int[] gangPower = {20, 45, 80};
    public int[] gangHit = {6, 10, 15};
    /** Share of the gang's stash (what escaped thieves took from you) recovered per successful raid, and the bounty of one. */
    public double[] gangRecover = {0.15, 0.25, 0.40};
    public long[] gangBounty = {50_000_000L, 250_000_000L, 1_000_000_000L};
    public long gangBossBounty = 10_000_000_000L;
    public int gangBlockDays = 7, gangMaxDays = 60;

    // ---------------------------------------------------------------- helpers

    private static long[] fixL(long[] v, long[] def) {
        long[] o = Arrays.copyOf(def, def.length);
        if (v != null) for (int i = 0; i < Math.min(v.length, o.length); i++) o[i] = Math.max(0, Math.min(MAX, v[i]));
        return o;
    }

    private static int[] fixI(int[] v, int[] def, int min, int max) {
        int[] o = Arrays.copyOf(def, def.length);
        if (v != null) for (int i = 0; i < Math.min(v.length, o.length); i++) o[i] = Math.max(min, Math.min(max, v[i]));
        return o;
    }

    private static double[] fixD(double[] v, double[] def, double min, double max) {
        double[] o = Arrays.copyOf(def, def.length);
        if (v != null) for (int i = 0; i < Math.min(v.length, o.length); i++) o[i] = Double.isNaN(v[i]) ? def[i] : Math.max(min, Math.min(max, v[i]));
        return o;
    }

    /** Variable-length list (at least one entry; missing = the defaults). */
    private static double[] listD(double[] v, double[] def, double min, double max) {
        if (v == null || v.length == 0) return def.clone();
        double[] o = new double[Math.min(32, v.length)];
        for (int i = 0; i < o.length; i++) o[i] = Double.isNaN(v[i]) ? 0 : Math.max(min, Math.min(max, v[i]));
        return o;
    }

    private static int[] listI(int[] v, int[] def, int min, int max) {
        if (v == null || v.length == 0) return def.clone();
        int[] o = new int[Math.min(32, v.length)];
        for (int i = 0; i < o.length; i++) o[i] = Math.max(min, Math.min(max, v[i]));
        return o;
    }

    private static double d(double v, double def, double min, double max) {
        return Double.isNaN(v) ? def : Math.max(min, Math.min(max, v));
    }

    private static long l(long v, long min) {
        return Math.max(min, Math.min(MAX, v));
    }

    private static int i(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private void sanitize() {
        CompeteConfig def = new CompeteConfig();
        if (version < 1) version = 1; // version 0 = written before the field existed (none shipped; kept for the pattern)
        version = VERSION;
        convPrice = fixL(convPrice, def.convPrice);
        convTierScale = d(convTierScale, 0.10, 0, 10);
        convHours = fixI(convHours, def.convHours, 1, 24 * 7);
        convVisitors = fixI(convVisitors, def.convVisitors, 0, 512);
        convArrivals = fixD(convArrivals, def.convArrivals, 1, 20);
        convStands = fixI(convStands, def.convStands, 0, 256);
        convStandRent = fixL(convStandRent, def.convStandRent);
        convTicket = fixL(convTicket, def.convTicket);
        convHypePerWin = d(convHypePerWin, 0.10, 0, 5);
        convTournamentPrize = fixL(convTournamentPrize, def.convTournamentPrize);
        convCooldownDays = i(convCooldownDays, 0, 365);
        convAnnounceFrom = i(convAnnounceFrom, 0, 3);

        leagueFee = fixL(leagueFee, def.leagueFee);
        leagueMinRating = fixI(leagueMinRating, def.leagueMinRating, 0, 5000);
        leagueWeekDays = i(leagueWeekDays, 1, 90);
        leagueAiPoints = fixI(leagueAiPoints, def.leagueAiPoints, 0, 100);
        leaguePvpPoints = i(leaguePvpPoints, 0, 100);
        leagueMaxWinsPerDay = i(leagueMaxWinsPerDay, 0, 1000);
        leagueAiMinLevel = fixI(leagueAiMinLevel, def.leagueAiMinLevel, 0, 4);
        leagueAiPointsCap = d(leagueAiPointsCap, def.leagueAiPointsCap, 0, 100);
        leagueNpcMean = fixI(leagueNpcMean, def.leagueNpcMean, 0, 10000);
        leagueNpcCount = i(leagueNpcCount, 0, 63);
        leaguePrizeMult = listD(leaguePrizeMult, def.leaguePrizeMult, 0, 1000);
        leagueRep = listI(leagueRep, def.leagueRep, 0, 30);
        leagueRepDivision = i(leagueRepDivision, 0, 10);

        sponsorStakes = listL(sponsorStakes, def.sponsorStakes);
        sponsorHouseCut = d(sponsorHouseCut, 0.05, 0, 0.9);
        sponsorStakeHours = i(sponsorStakeHours, 1, 24 * 30);
        sponsorPools = fixL(sponsorPools, def.sponsorPools);
        sponsorPoolFee = d(sponsorPoolFee, 0.20, 0, 0.9);
        sponsorPrizes = i(sponsorPrizes, 1, 1000);
        sponsorPoolDays = i(sponsorPoolDays, 1, 365);
        sponsorPrizesPerWinner = i(sponsorPrizesPerWinner, 1, 1000);
        sponsorRep = fixI(sponsorRep, def.sponsorRep, 0, 30);

        arenaCost = fixL(arenaCost, def.arenaCost);
        arenaAudience = fixI(arenaAudience, def.arenaAudience, 0, 10_000_000);
        arenaTicket = fixL(arenaTicket, def.arenaTicket);
        arenaTicketDraw = fixD(arenaTicketDraw, def.arenaTicketDraw, 0, 1);
        arenaConcession = l(arenaConcession, 0);
        arenaSeats = fixI(arenaSeats, def.arenaSeats, 0, 10_000_000);
        arenaSeatPrice = fixL(arenaSeatPrice, def.arenaSeatPrice);
        arenaScreenPrice = l(arenaScreenPrice, 0);
        arenaBoxesPrice = l(arenaBoxesPrice, 0);
        arenaScreenHype = d(arenaScreenHype, 0.20, 0, 5);
        arenaBoxesShare = d(arenaBoxesShare, 0.15, 0, 5);
        arenaWinMult = fixD(arenaWinMult, def.arenaWinMult, 0, 20);
        arenaLoseMult = fixD(arenaLoseMult, def.arenaLoseMult, 0, 20);
        arenaNoShowMult = d(arenaNoShowMult, 0.3, 0, 1);
        arenaNoShowHours = i(arenaNoShowHours, 1, 24 * 7);
        arenaShowHours = i(arenaShowHours, 1, 24 * 7);
        arenaCooldownHours = i(arenaCooldownHours, 0, 24 * 30);
        arenaRep = i(arenaRep, 0, 30);
        arenaRepDays = i(arenaRepDays, 0, 60);

        worldsYearDays = i(worldsYearDays, 2, 3650);
        worldsOpenDays = i(worldsOpenDays, 1, worldsYearDays - 1);
        worldsFee = l(worldsFee, 0);
        worldsMinRating = i(worldsMinRating, 0, 5000);
        worldsLevels = listI(worldsLevels, def.worldsLevels, 0, 3);
        double[] pm = new double[worldsLevels.length + 1];
        for (int k = 0; k < pm.length; k++)
            pm[k] = worldsPrizeMult != null && k < worldsPrizeMult.length && !Double.isNaN(worldsPrizeMult[k]) ? Math.max(0, Math.min(1000, worldsPrizeMult[k]))
                    : k < def.worldsPrizeMult.length ? def.worldsPrizeMult[k] : def.worldsPrizeMult[def.worldsPrizeMult.length - 1];
        worldsPrizeMult = pm;
        worldsRep = i(worldsRep, 0, 30);

        celebPrice = fixL(celebPrice, def.celebPrice);
        celebTierScale = d(celebTierScale, 0.10, 0, 10);
        celebHours = i(celebHours, 1, 24 * 7);
        celebCrowd = fixI(celebCrowd, def.celebCrowd, 0, 512);
        celebArrivals = fixD(celebArrivals, def.celebArrivals, 1, 20);
        celebWhales = fixD(celebWhales, def.celebWhales, 1, 20);
        celebRep = fixI(celebRep, def.celebRep, 0, 30);
        celebAnnounceFrom = i(celebAnnounceFrom, 0, 6);

        rivalryHeatDaily = i(rivalryHeatDaily, 0, 100);
        rivalryHeatPerPiece = i(rivalryHeatPerPiece, 0, 100);
        rivalrySabotageMax = d(rivalrySabotageMax, 0.5, 0, 1);
        priceWarCut = d(priceWarCut, 0.35, 0, 0.95);
        priceWarHours = i(priceWarHours, 1, 24 * 7);
        stockRaidItems = i(stockRaidItems, 0, 64);
        stockRaidPay = d(stockRaidPay, 0.6, 0, 1);
        poachHours = i(poachHours, 1, 24 * 7);
        poachRetentionDays = i(poachRetentionDays, 0, 365);
        poachRetentionRate = d(poachRetentionRate, 0.0005, 0, 1);
        smearRep = i(smearRep, 0, 30);
        smearDays = i(smearDays, 0, 60);
        rivalryDefenseBase = fixL(rivalryDefenseBase, def.rivalryDefenseBase);
        rivalryDefenseRate = fixD(rivalryDefenseRate, def.rivalryDefenseRate, 0, 1);
        rivalryDefenseDays = i(rivalryDefenseDays, 1, 365);
        rivalryDefenseMaxDays = i(rivalryDefenseMaxDays, rivalryDefenseDays, 3650);
        rivalryAttackBase = fixL(rivalryAttackBase, def.rivalryAttackBase);
        rivalryAttackRate = fixD(rivalryAttackRate, def.rivalryAttackRate, 0, 1);
        rivalryAttackHeat = fixI(rivalryAttackHeat, def.rivalryAttackHeat, 0, 100);
        rivalryBlitzBonus = d(rivalryBlitzBonus, 0.30, 0, 10);
        rivalryBlitzHours = i(rivalryBlitzHours, 1, 24 * 7);
        rivalryStealWave = i(rivalryStealWave, 0, 128);
        rivalryExposeDays = i(rivalryExposeDays, 0, 60);
        rivalryExposeRep = i(rivalryExposeRep, 0, 30);

        gangStartStrength = i(gangStartStrength, 1, 100);
        gangRebuildStrength = i(gangRebuildStrength, 1, 100);
        gangDailyGrowth = i(gangDailyGrowth, 0, 100);
        gangGrowEscape = i(gangGrowEscape, 0, 100);
        gangCaughtHit = i(gangCaughtHit, 0, 100);
        gangThiefBase = d(gangThiefBase, 0.6, 0, 5);
        gangThiefScale = d(gangThiefScale, 0.8, 0, 5);
        gangBrokenThieves = d(gangBrokenThieves, 0.5, 0, 1);
        gangBrokenDays = i(gangBrokenDays, 0, 365);
        gangPriceBase = fixL(gangPriceBase, def.gangPriceBase);
        gangPriceRate = fixD(gangPriceRate, def.gangPriceRate, 0, 1);
        gangRaids = fixI(gangRaids, def.gangRaids, 0, 24);
        gangPower = fixI(gangPower, def.gangPower, 1, 1000);
        gangHit = fixI(gangHit, def.gangHit, 0, 100);
        gangRecover = fixD(gangRecover, def.gangRecover, 0, 1);
        gangBounty = fixL(gangBounty, def.gangBounty);
        gangBossBounty = l(gangBossBounty, 0);
        gangBlockDays = i(gangBlockDays, 1, 365);
        gangMaxDays = i(gangMaxDays, gangBlockDays, 3650);
        writeHelp();
    }

    private static long[] listL(long[] v, long[] def) {
        if (v == null || v.length == 0) return def.clone();
        long[] o = new long[Math.min(16, v.length)];
        for (int k = 0; k < o.length; k++) o[k] = Math.max(1, Math.min(MAX, v[k]));
        return o;
    }

    private void writeHelp() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("aplicar", "Edit this file and use /tcgshop reload (operator) or restart the server. Every amount is in CobbleDollars; an hour is 1000 ticks of game time, "
                + "a day of the daily processing is one phone day (the overworld day counter). Unlock prices of these systems are in tcgshop-lategame.json (empireUnlockPrices: "
                + "conventions, leagues, sponsorpvp, arena, worlds, celebrities, rivalry, gangwar). Money paid out while you are offline waits and reaches your wallet when you join.");
        h.put("version", "Schema version of this file (managed by the mod, do not edit).");
        h.put("convEnabled", "false = TCG conventions are hidden from the Empire app; a running convention still ends and pays out.");
        h.put("convPrice", "Base price of [Local expo, Regional convention, World TCG Expo] in one of your shops. The tier factor (1 + convTierScale x the shop's tier rank: "
                + "Paper 0 ... Netherite 11) multiplies the price, the stand rent, the tickets and the tournament prize alike.");
        h.put("convTierScale", "See convPrice.");
        h.put("convHours", "In-game hours each convention lasts. One convention per shop at a time.");
        h.put("convVisitors", "Convention visitors (shown as such above their heads) that walk in one every few seconds while the shop is open, has room and you, a partner "
                + "or your general manager run it. Visitors who never got in pay no ticket.");
        h.put("convArrivals", "Normal customer arrivals x this while it runs.");
        h.put("convStands", "Exhibitor stands of each size. At the end, round(stands x quality) of them pay convStandRent each.");
        h.put("convStandRent", "See convStands.");
        h.put("convTicket", "Ticket each convention visitor who came in pays, x quality. Revenue = (visitors x ticket x quality + filled stands x rent) x (1 + hype), paid "
                + "when the convention ends. Quality = 0.25 + 0.55 x reputation / 100 + 0.20 x cleanliness / 100 at the end (at most 1).");
        h.put("convHypePerWin", "The convention tournament (3 rounds against AI duelists: normal, hard, champion) is played from the Empire app while the convention runs; "
                + "every round won adds this hype; a lost round ends your run. Winning the final also pays convTournamentPrize.");
        h.put("convTournamentPrize", "See convHypePerWin.");
        h.put("convCooldownDays", "Days a shop must wait after a convention ends before hosting another.");
        h.put("convAnnounceFrom", "Conventions from this size up (0 = Local expo, 1 = Regional, 2 = World TCG Expo, 3 = never) are announced to the whole server.");
        h.put("leagueEnabled", "false = official leagues are hidden from the Empire app; running weeks still end and pay out.");
        h.put("leagueFee", "Weekly entry fee of each division [Regional, National, Continental, Masters, Legends]. One division per week; entering later in the week costs the same.");
        h.put("leagueMinRating", "TCG League rating needed to enter each division.");
        h.put("leagueWeekDays", "Phone days of one league week (weeks are counted from day 0). Standings close when the week ends.");
        h.put("leagueAiPoints", "While entered, each League (ranked) win against the house scores this by level [easy, normal, hard, champion]. Friendly matches, tournaments "
                + "and other hooked matches do not count.");
        h.put("leaguePvpPoints", "Points of a League win against another player (it must reach the PvP house bonus minimum turns and minutes, and only one win a day "
                + "against the same opponent counts).");
        h.put("leagueMaxWinsPerDay", "Most wins that score points per phone day (0 = none).");
        h.put("leagueAiMinLevel", "Lowest house level (0 easy, 1 normal, 2 hard, 3 champion, 4 = no house win scores) whose League wins score points in each "
                + "division [Regional, National, Continental, Masters, Legends]. Wins below it do not score and do not use up the daily wins.");
        h.put("leagueAiPointsCap", "Most points League wins against the house can add in one week, as a multiple of the division's leagueNpcMean (1.0 = the average "
                + "NPC entrant). Beyond it only wins against players score, so the top places need PvP wins. 0 = house wins never score.");
        h.put("leagueNpcMean", "Average weekly points of the NPC entrants of each division (each gets 45%-175% of it, fixed by the world seed and the week).");
        h.put("leagueNpcCount", "NPC entrants in each division (the players who entered that division that week play against them and each other).");
        h.put("leaguePrizeMult", "Prize by final place as a multiple of the entry fee (first value = 1st place). Ties: the player ranks above the NPCs.");
        h.put("leagueRep", "Reputation in all your shops during the next week by final place, + leagueRepDivision per division above Regional. 1st place also gets a league medal.");
        h.put("leagueRepDivision", "See leagueRep.");
        h.put("sponsorEnabled", "false = sponsored PvP is hidden from the Empire app; stakes and pools already placed are still settled or refunded.");
        h.put("sponsorStakes", "Stakes you can put on your next player-vs-player match (League or friendly challenge; tournaments excluded). The money is held; if your "
                + "opponent staked too, the smaller stake is matched: the winner takes both matched stakes minus sponsorHouseCut. Unmatched money, draws, "
                + "aborted matches and stakes older than sponsorStakeHours are refunded. Stakes cannot be placed or taken back "
                + "while you are in a match or in the League queue, and do not expire then.");
        h.put("sponsorHouseCut", "See sponsorStakes.");
        h.put("sponsorStakeHours", "See sponsorStakes.");
        h.put("sponsorPools", "Prize pools you can fund. sponsorPoolFee of it is the organiser's fee (spent); the rest is split into sponsorPrizes prizes paid to the winners of "
                + "League PvP matches (not you; same minimum length as the PvP house bonus; at most sponsorPrizesPerWinner per winner and pool), each announced. "
                + "After sponsorPoolDays what is left is refunded. While it runs your shops get sponsorRep reputation. One pool per player.");
        h.put("sponsorPoolFee", "See sponsorPools.");
        h.put("sponsorPrizes", "See sponsorPools.");
        h.put("sponsorPoolDays", "See sponsorPools.");
        h.put("sponsorPrizesPerWinner", "See sponsorPools.");
        h.put("sponsorRep", "See sponsorPools (by pool size).");
        h.put("arenaEnabled", "false = the Cobbledome arena is hidden from the Empire app. Hosting needs the Cobbledome piece of the Don Cobbledome buyout.");
        h.put("arenaCost", "Hosting cost of [Pro showdown (two NPC pros, nothing to play), Exhibition match (you play a hard AI pro), Grand gala (you play the champion-level "
                + "Dome champion)].");
        h.put("arenaAudience", "Base audience of each show, x hype (0.7 + up to 0.3 from your League rating 1000-1700 + arenaScreenHype with the big screen) x the ticket's "
                + "draw, never above the seat capacity.");
        h.put("arenaTicket", "Ticket prices [cheap, normal, premium] you can choose.");
        h.put("arenaTicketDraw", "Share of the possible audience that comes at each ticket price.");
        h.put("arenaConcession", "Concessions each spectator buys. Revenue = spectators x (ticket + concessions) x (1 + arenaBoxesShare with VIP boxes) x the match result.");
        h.put("arenaSeats", "Seat capacity of seat levels 0-3.");
        h.put("arenaSeatPrice", "Price of seat levels 1, 2 and 3 (bought in order).");
        h.put("arenaScreenPrice", "Giant screen: + arenaScreenHype hype.");
        h.put("arenaBoxesPrice", "VIP boxes: revenue + arenaBoxesShare.");
        h.put("arenaScreenHype", "See arenaScreenPrice.");
        h.put("arenaBoxesShare", "See arenaBoxesPrice.");
        h.put("arenaWinMult", "Revenue x this when you win your match (same order as arenaCost; the showdown has no match).");
        h.put("arenaLoseMult", "Revenue x this when you lose it.");
        h.put("arenaNoShowMult", "Revenue share kept when you do not start your match within arenaNoShowHours in-game hours (draws and aborted matches can be replayed until then).");
        h.put("arenaNoShowHours", "See arenaNoShowMult.");
        h.put("arenaShowHours", "In-game hours a Pro showdown takes before it pays.");
        h.put("arenaCooldownHours", "In-game hours between two shows (counted from when one is booked).");
        h.put("arenaRep", "Reputation in every shop of yours for arenaRepDays days after a show.");
        h.put("arenaRepDays", "See arenaRep.");
        h.put("worldsEnabled", "false = the world championship is hidden from the Empire app.");
        h.put("worldsYearDays", "Phone days of one championship year (year 1 = days 0 .. worldsYearDays - 1). The championship is played during its last worldsOpenDays days.");
        h.put("worldsOpenDays", "See worldsYearDays.");
        h.put("worldsFee", "Entry fee of one year's championship (register any time before it closes; needs worldsMinRating League rating).");
        h.put("worldsMinRating", "See worldsFee.");
        h.put("worldsLevels", "AI level of each round [0 easy, 1 normal, 2 hard, 3 champion]; a lost round ends your run, draws and aborted matches can be replayed.");
        h.put("worldsPrizeMult", "Prize as a multiple of the fee by rounds won (0 .. number of rounds), paid when your run ends or the championship closes. "
                + "Winning every round makes you world champion: a trophy, a server announcement and worldsRep reputation in every shop until the next championship.");
        h.put("worldsRep", "See worldsPrizeMult.");
        h.put("celebEnabled", "false = celebrity visits are hidden from the Empire app and cannot be booked; a visit already running ends normally "
                + "(its fans, arrivals, whales and reputation last until it ends).");
        h.put("celebPrice", "Base price of inviting each celebrity to one of your shops [Pip the Pack Streamer, DJ Foilwave, Professor Holo, Lyra Vance, Mimi Sparkle, "
                + "Mr. Mint], x (1 + celebTierScale x the shop's tier rank).");
        h.put("celebTierScale", "See celebPrice.");
        h.put("celebHours", "In-game hours a visit lasts. The celebrity walks in (shown above the head) and fans keep coming over the visit while the shop is open, has room and is run.");
        h.put("celebCrowd", "Fans that come during the visit.");
        h.put("celebArrivals", "Normal customer arrivals x this during the visit.");
        h.put("celebWhales", "Weight of whales among arriving customers x this during the visit.");
        h.put("celebRep", "Reputation of that shop during the visit.");
        h.put("celebAnnounceFrom", "Celebrities from this one up (0-5, 6 = never) are announced to the whole server.");
        h.put("rivalryEnabled", "false = the rivalry is hidden from the Empire app and Don Cobbledome stops sabotaging.");
        h.put("rivalryAutoStart", "true = Don Cobbledome starts sabotaging every player who reached the late game; unlocking the system opens the war room (defences and "
                + "counterattacks). Players who have not unlocked it get a price war instead of a poaching (the retention bonus is paid in the war room). "
                + "false = only players who unlocked it are sabotaged. It ends for good once you buy his title (last piece of the buyout).");
        h.put("rivalryHeatDaily", "Heat (0-100) added every day, + rivalryHeatPerPiece per Don Cobbledome piece you own.");
        h.put("rivalryHeatPerPiece", "See rivalryHeatDaily.");
        h.put("rivalrySabotageMax", "Chance of one sabotage a day = heat / 100 x this. Sabotages: price war, buying your stock, poaching an employee, smear campaign.");
        h.put("priceWarCut", "Price war: customer arrivals at one of your shops x (1 - this) for priceWarHours in-game hours (blocked by the legal team).");
        h.put("priceWarHours", "See priceWarCut.");
        h.put("stockRaidItems", "Buying your stock: his buyers take up to this many of the priciest items on the displays of one of your loaded shops and pay stockRaidPay "
                + "of their market value into its register (blocked by the security contract; an unloaded shop gets a price war instead).");
        h.put("stockRaidPay", "See stockRaidItems.");
        h.put("poachHours", "Poaching: he makes one of your employees an offer; unless you pay a retention bonus = max(the employee's daily wage x poachRetentionDays, "
                + "your Ranking capital x poachRetentionRate) in the war room within poachHours in-game hours, the employee leaves for good (blocked by loyalty contracts).");
        h.put("poachRetentionDays", "See poachHours.");
        h.put("poachRetentionRate", "See poachHours.");
        h.put("smearRep", "Smear campaign: - this reputation in all your shops for smearDays days (blocked by the legal team).");
        h.put("smearDays", "See smearRep.");
        h.put("rivalryDefenseBase", "Defences [legal team, security contract, loyalty contracts], bought rivalryDefenseDays days at a time (up to rivalryDefenseMaxDays ahead): "
                + "price = max(base, your Ranking capital x rivalryDefenseRate).");
        h.put("rivalryDefenseRate", "See rivalryDefenseBase.");
        h.put("rivalryDefenseDays", "See rivalryDefenseBase.");
        h.put("rivalryDefenseMaxDays", "See rivalryDefenseBase.");
        h.put("rivalryAttackBase", "Counterattacks [ad blitz (arrivals + rivalryBlitzBonus in all your shops for rivalryBlitzHours), steal his customers (rivalryStealWave "
                + "customers walk into the chosen shop), expose him (no sabotage for rivalryExposeDays days and + rivalryExposeRep reputation meanwhile)]: "
                + "price = max(base, capital x rivalryAttackRate); each removes rivalryAttackHeat heat.");
        h.put("rivalryAttackRate", "See rivalryAttackBase.");
        h.put("rivalryAttackHeat", "See rivalryAttackBase.");
        h.put("rivalryBlitzBonus", "See rivalryAttackBase.");
        h.put("rivalryBlitzHours", "See rivalryAttackBase.");
        h.put("rivalryStealWave", "See rivalryAttackBase.");
        h.put("rivalryExposeDays", "See rivalryAttackBase.");
        h.put("rivalryExposeRep", "See rivalryAttackBase.");
        h.put("gangEnabled", "false = gang wars are hidden from the Empire app and the gang stops changing your thief arrivals.");
        h.put("gangStartStrength", "Strength (0-100) of the thieves' gang that targets your shops when you unlock gang wars, and of a new gang after one is dismantled (gangRebuildStrength).");
        h.put("gangRebuildStrength", "See gangStartStrength.");
        h.put("gangDailyGrowth", "Strength the gang gains every day; + gangGrowEscape for every thief that escapes one of your shops with loot; - gangCaughtHit "
                + "for every thief caught, but catches never bring it below 1: only raids can dismantle the gang.");
        h.put("gangGrowEscape", "See gangDailyGrowth.");
        h.put("gangCaughtHit", "See gangDailyGrowth.");
        h.put("gangThiefBase", "Thief arrivals at your shops x (gangThiefBase + gangThiefScale x strength / 100) once unlocked (strength 50 = x1.0).");
        h.put("gangThiefScale", "See gangThiefBase.");
        h.put("gangBrokenThieves", "Thief arrivals x this for gangBrokenDays days after you dismantle a gang (strength 0).");
        h.put("gangBrokenDays", "See gangBrokenThieves.");
        h.put("gangPriceBase", "Security companies [patrol, task force, black ops] hired gangBlockDays days at a time (up to gangMaxDays ahead): price = max(base, capital x gangPriceRate). "
                + "Only the best company with days left raids.");
        h.put("gangPriceRate", "See gangPriceBase.");
        h.put("gangRaids", "Raids a day of each company. A raid succeeds with chance power / (power + strength).");
        h.put("gangPower", "See gangRaids.");
        h.put("gangHit", "Strength a successful raid removes.");
        h.put("gangRecover", "Share of the gang's stash (the market value escaped thieves took from your shops, minus what theft insurance already paid you) a successful raid recovers and pays you, plus gangBounty.");
        h.put("gangBounty", "See gangRecover.");
        h.put("gangBossBounty", "Paid when a raid brings the gang to 0 (dismantled), together with what is left of its stash.");
        h.put("gangBlockDays", "See gangPriceBase.");
        h.put("gangMaxDays", "See gangPriceBase.");
        _help = h;
    }

    public static void load() {
        CompeteConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, CompeteConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new CompeteConfig();
        c.sanitize();
        INSTANCE = c;
        if (!broken) save();
    }

    public static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer w = Files.newBufferedWriter(FILE)) { GSON.toJson(INSTANCE, w); }
        } catch (Exception e) {
            TcgShop.LOGGER.warn("Could not save {}", FILE, e);
        }
    }
}
