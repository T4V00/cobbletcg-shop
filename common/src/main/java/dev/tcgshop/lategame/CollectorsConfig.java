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
 * 1.3 (C3) config/tcgshop-collectors.json: the money values of the collecting systems of the Empire app (grail auction
 * house, your own grading company, the restoration lab and the card museum; FEATURES_1_3.md items 6-9). Their unlock
 * prices stay in config/tcgshop-lategame.json (empireUnlockPrices), like every Empire system.
 * <p>
 * {@link #version} is the schema version: a file without it (or older) is migrated by {@link #sanitize()} (missing
 * values keep their defaults, arrays of the wrong length are padded with the defaults / cut, nothing set is changed)
 * and written back with the current version. All amounts are CobbleDollars; one in-game day = 24000 ticks.
 */
public class CollectorsConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-collectors.json");
    public static final int VERSION = 1;
    public static final long MAX = LateGameConfig.MAX_PRICE;

    public static CollectorsConfig INSTANCE = new CollectorsConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int version = VERSION;

    // ---------------------------------------------------------------- grail auction house (item 6)
    public boolean auctionsEnabled = true;
    /** Length of one auction week in in-game days; a new catalogue of lots starts every week. */
    public int auctionWeekDays = 7;
    /** Lots per week (their ends are spread over the week). */
    public int auctionLots = 4;
    /** Share of the lots that are Grade 10 slabs (the rest are raw rare cards). */
    public double auctionGradedShare = 0.6;
    /** Lots are drawn from this many most valuable cards of the catalogue. */
    public int auctionPool = 250;
    /** Opening bid = market value x this. */
    public double auctionStartShare = 0.8;
    /** Smallest raise as a share of the current bid. */
    public double auctionIncrement = 0.05;
    /** Buyer's premium on top of the hammer price (held with the bid, refunded if outbid). */
    public double auctionPremium = 0.10;
    /** NPC billionaires per lot (min, max) and their highest bid as a multiple of the market value (min, max). */
    public int auctionNpcMin = 3, auctionNpcMax = 6;
    public double auctionNpcValueMin = 1.0, auctionNpcValueMax = 2.2;
    /** Last part of a lot (ticks) in which NPCs bid live (every second, auctionLiveChance each). */
    public int auctionLiveTicks = 6000;
    public double auctionLiveChance = 0.22;
    /** Before the live part: one NPC check every auctionIdleTicks with this chance. */
    public int auctionIdleTicks = 1200;
    public double auctionIdleChance = 0.5;
    /** A bid this close to the end (ticks) pushes the end back to now + this. */
    public int auctionExtendTicks = 600;
    public boolean announceAuctions = true;

    // ---------------------------------------------------------------- your own grading company (item 7)
    public boolean gradingLabEnabled = true;
    /** Fee per card graded in your lab: fixed + share of the card's value, then x (1 - level discount). */
    public long gradingLabFeeBase = 2_000L;
    public double gradingLabFeePct = 0.02;
    /** Fee discount per lab level above 1 (0.05 = -5% per level). */
    public double gradingLabLevelDiscount = 0.05;
    public int gradingLabMaxLevel = 10;
    /** Upgrade from level L to L+1 costs gradingLabUpgradeBase x gradingLabUpgradeGrowth^(L-1). */
    public long gradingLabUpgradeBase = 300_000_000L;
    public double gradingLabUpgradeGrowth = 1.8;
    /** NPC customers' cards graded per in-game day per lab level, and what each one pays you. */
    public int gradingLabNpcCards = 100;
    public long gradingLabNpcFee = 50_000L;
    /** Daily running cost per lab level (staff, machines). */
    public long gradingLabUpkeep = 1_000_000L;
    /** Renown points per card you grade yourself / per NPC card (renown 0-100 raises NPC demand); daily decay share. */
    public double gradingLabRenownOwn = 0.05, gradingLabRenownNpc = 0.002, gradingLabRenownDecay = 0.01;
    /** Changing the brand (name or colour) after the first choice costs this. */
    public long gradingLabRebrandCost = 50_000_000L;

    // ---------------------------------------------------------------- restoration lab (item 8)
    public boolean restorationLabEnabled = true;
    /** Restorer fee multiplier for the lab's owner at level 1, and the extra discount per level above 1. */
    public double restorationLabFee = 0.5, restorationLabLevelDiscount = 0.04;
    /** Restoration time reduction per level above 1 (0.08 = -8% per level), never below restorationLabMinTime. */
    public double restorationLabTimeCut = 0.08, restorationLabMinTime = 0.25;
    /** Chance per level of a second restoration roll keeping the better grade (capped at restorationLabMaxSecondRoll). */
    public double restorationLabSecondRoll = 0.06, restorationLabMaxSecondRoll = 0.6;
    public int restorationLabMaxLevel = 10;
    public long restorationLabUpgradeBase = 200_000_000L;
    public double restorationLabUpgradeGrowth = 1.8;
    /** NPC restoration jobs per in-game day per level, what each pays, and the daily running cost per level. */
    public int restorationLabNpcJobs = 20;
    public long restorationLabNpcFee = 120_000L;
    public long restorationLabUpkeep = 600_000L;

    // ---------------------------------------------------------------- shared by both labs
    /** A lab's till holds at most this many days of its expected NPC income. */
    public int labTillDays = 14;
    /** Share of the money invested in a lab (upgrades; the unlock price not included) counted in the Ranking capital. */
    public double labAssetShare = 0.5;

    // ---------------------------------------------------------------- card museum (item 9)
    public boolean museumEnabled = true;
    /** Wings bought in order: price, exhibit slots and base visitors per exhibit per in-game day. */
    public long[] museumWingPrices = {400_000_000L, 1_500_000_000L, 6_000_000_000L, 25_000_000_000L, 100_000_000_000L, 400_000_000_000L};
    public int[] museumWingSlots = {3, 3, 4, 4, 5, 6};
    public int[] museumWingVisitors = {60, 150, 400, 1_100, 3_000, 8_000};
    /** Ticket policies [popular, standard, exclusive]: entry price and visitor multiplier. */
    public long[] museumTickets = {8_000L, 20_000L, 50_000L};
    public double[] museumTicketDemand = {1.4, 1.0, 0.6};
    /** Putting up an exhibit costs this share of the set's market value (at least museumCurationMin). */
    public double museumCurationShare = 0.10;
    public long museumCurationMin = 5_000_000L;
    /** Set value for a x1 visitor factor; factor = sqrt(value / this), within [museumSetFactorMin, museumSetFactorMax]. */
    public long museumSetValueRef = 10_000_000L;
    public double museumSetFactorMin = 0.5, museumSetFactorMax = 3.0;
    /** Daily upkeep of each wing as a share of its price. */
    public double museumUpkeepShare = 0.0015;
    public int museumTillDays = 14;
    /** Renown target = this x complete exhibits + museumRenownPerWing x wings (max 100); renown moves museumRenownRate of the gap a day. */
    public double museumRenownPerExhibit = 8, museumRenownPerWing = 2, museumRenownRate = 0.10;
    /** Reputation points added to every shop you own at 100 renown (scaled down linearly). */
    public int museumShopRep = 6;
    /** Share of the money paid for wings counted in the Ranking capital. */
    public double museumAssetShare = 0.5;
    /** Online owners: exhibits are checked against the cards they own every this many ticks. */
    public int museumCheckTicks = 6000;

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

    private static double d(double v, double def, double min, double max) {
        return Double.isNaN(v) ? def : Math.max(min, Math.min(max, v));
    }

    private static long l(long v, long min) {
        return Math.max(min, Math.min(MAX, v));
    }

    private void sanitize() {
        CollectorsConfig def = new CollectorsConfig();
        if (version < 1) version = 1; // version 0 = written before the field existed (none shipped; kept for the pattern)
        version = VERSION;
        auctionWeekDays = Math.max(1, Math.min(60, auctionWeekDays));
        auctionLots = Math.max(1, Math.min(20, auctionLots));
        auctionGradedShare = d(auctionGradedShare, 0.6, 0, 1);
        auctionPool = Math.max(1, Math.min(10_000, auctionPool));
        auctionStartShare = d(auctionStartShare, 0.8, 0.01, 10);
        auctionIncrement = d(auctionIncrement, 0.05, 0.001, 1);
        auctionPremium = d(auctionPremium, 0.10, 0, 1);
        auctionNpcMin = Math.max(0, Math.min(20, auctionNpcMin));
        auctionNpcMax = Math.max(auctionNpcMin, Math.min(20, auctionNpcMax));
        auctionNpcValueMin = d(auctionNpcValueMin, 1.0, 0.01, 100);
        auctionNpcValueMax = d(auctionNpcValueMax, 2.2, auctionNpcValueMin, 100);
        auctionLiveTicks = Math.max(200, Math.min(240_000, auctionLiveTicks));
        auctionLiveChance = d(auctionLiveChance, 0.22, 0, 1);
        auctionIdleTicks = Math.max(20, Math.min(240_000, auctionIdleTicks));
        auctionIdleChance = d(auctionIdleChance, 0.5, 0, 1);
        auctionExtendTicks = Math.max(0, Math.min(24_000, auctionExtendTicks));

        gradingLabFeeBase = l(gradingLabFeeBase, 0);
        gradingLabFeePct = d(gradingLabFeePct, 0.02, 0, 10);
        gradingLabLevelDiscount = d(gradingLabLevelDiscount, 0.05, 0, 0.1);
        gradingLabMaxLevel = Math.max(1, Math.min(50, gradingLabMaxLevel));
        gradingLabUpgradeBase = l(gradingLabUpgradeBase, 1);
        gradingLabUpgradeGrowth = d(gradingLabUpgradeGrowth, 1.8, 1, 100);
        gradingLabNpcCards = Math.max(0, Math.min(1_000_000, gradingLabNpcCards));
        gradingLabNpcFee = l(gradingLabNpcFee, 0);
        gradingLabUpkeep = l(gradingLabUpkeep, 0);
        gradingLabRenownOwn = d(gradingLabRenownOwn, 0.05, 0, 100);
        gradingLabRenownNpc = d(gradingLabRenownNpc, 0.002, 0, 100);
        gradingLabRenownDecay = d(gradingLabRenownDecay, 0.01, 0, 1);
        gradingLabRebrandCost = l(gradingLabRebrandCost, 0);

        restorationLabFee = d(restorationLabFee, 0.5, 0, 1);
        restorationLabLevelDiscount = d(restorationLabLevelDiscount, 0.04, 0, 0.1);
        restorationLabTimeCut = d(restorationLabTimeCut, 0.08, 0, 0.5);
        restorationLabMinTime = d(restorationLabMinTime, 0.25, 0.01, 1);
        restorationLabSecondRoll = d(restorationLabSecondRoll, 0.06, 0, 1);
        restorationLabMaxSecondRoll = d(restorationLabMaxSecondRoll, 0.6, 0, 1);
        restorationLabMaxLevel = Math.max(1, Math.min(50, restorationLabMaxLevel));
        restorationLabUpgradeBase = l(restorationLabUpgradeBase, 1);
        restorationLabUpgradeGrowth = d(restorationLabUpgradeGrowth, 1.8, 1, 100);
        restorationLabNpcJobs = Math.max(0, Math.min(1_000_000, restorationLabNpcJobs));
        restorationLabNpcFee = l(restorationLabNpcFee, 0);
        restorationLabUpkeep = l(restorationLabUpkeep, 0);

        labTillDays = Math.max(1, Math.min(365, labTillDays));
        labAssetShare = d(labAssetShare, 0.5, 0, 1);

        museumWingPrices = fixL(museumWingPrices, def.museumWingPrices);
        for (int i = 0; i < museumWingPrices.length; i++) museumWingPrices[i] = Math.max(1, museumWingPrices[i]);
        museumWingSlots = fixI(museumWingSlots, def.museumWingSlots, 1, 50);
        museumWingVisitors = fixI(museumWingVisitors, def.museumWingVisitors, 0, 100_000_000);
        museumTickets = fixL(museumTickets, def.museumTickets);
        museumTicketDemand = fixD(museumTicketDemand, def.museumTicketDemand, 0, 100);
        museumCurationShare = d(museumCurationShare, 0.10, 0, 100);
        museumCurationMin = l(museumCurationMin, 0);
        museumSetValueRef = l(museumSetValueRef, 1);
        museumSetFactorMin = d(museumSetFactorMin, 0.5, 0, 100);
        museumSetFactorMax = d(museumSetFactorMax, 3.0, museumSetFactorMin, 100);
        museumUpkeepShare = d(museumUpkeepShare, 0.0015, 0, 1);
        museumTillDays = Math.max(1, Math.min(365, museumTillDays));
        museumRenownPerExhibit = d(museumRenownPerExhibit, 8, 0, 100);
        museumRenownPerWing = d(museumRenownPerWing, 2, 0, 100);
        museumRenownRate = d(museumRenownRate, 0.10, 0, 1);
        museumShopRep = Math.max(0, Math.min(30, museumShopRep));
        museumAssetShare = d(museumAssetShare, 0.5, 0, 1);
        museumCheckTicks = Math.max(200, Math.min(240_000, museumCheckTicks));
        writeHelp();
    }

    private void writeHelp() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("aplicar", "Edit this file and use /tcgshop reload (operator) or restart the server. Every amount is in CobbleDollars; a day is one in-game day (24000 ticks). "
                + "Unlock prices of these systems are in tcgshop-lategame.json (empireUnlockPrices: auctions, gradinglab, restorelab, museum).");
        h.put("version", "Schema version of this file (managed by the mod, do not edit).");
        h.put("auctionsEnabled", "false = the Grail auction house is hidden from the Empire app and no new lots are put up (running lots still finish and pay out).");
        h.put("auctionWeekDays", "In-game days of one auction week. Each week a new catalogue of lots is drawn (the same for every player of the server); their ends are spread evenly over the week.");
        h.put("auctionLots", "Lots per week.");
        h.put("auctionGradedShare", "Share of the lots that are Grade 10 slabs (certified by CobbleGrade); the rest are raw (ungraded) copies of rare cards.");
        h.put("auctionPool", "Lots are drawn at random from this many most valuable cards of the catalogue (standard print, today's market).");
        h.put("auctionStartShare", "Opening bid = the lot's market value x this.");
        h.put("auctionIncrement", "Each new bid must be at least the current bid x (1 + this), rounded up to two significant figures.");
        h.put("auctionPremium", "Buyer's premium: bidding X holds X x (1 + this) of your wallet. When you are outbid the whole amount comes back to you (paid when you are online); "
                + "when you win it is the price of the lot. Held bids count in your Ranking capital.");
        h.put("auctionNpcMin", "Fewest NPC billionaires bidding on one lot.");
        h.put("auctionNpcMax", "Most NPC billionaires bidding on one lot.");
        h.put("auctionNpcValueMin", "Each NPC billionaire has a secret highest bid of the lot's market value x a random number between auctionNpcValueMin and auctionNpcValueMax; they never bid above it.");
        h.put("auctionNpcValueMax", "See auctionNpcValueMin.");
        h.put("auctionLiveTicks", "Last part of every lot, in ticks (6000 = 5 minutes), in which it is LIVE: every second each check has auctionLiveChance of one NPC raising the bid.");
        h.put("auctionLiveChance", "Chance per second, during the live part, that an NPC who is not leading and can still afford it raises the bid.");
        h.put("auctionIdleTicks", "Before the live part, NPCs only check the lot once every this many ticks...");
        h.put("auctionIdleChance", "...with this chance of one of them bidding.");
        h.put("auctionExtendTicks", "A player bid placed this close to the end (ticks) pushes the end back to now + this, so nobody wins by bidding in the last second. NPC bids do not extend it.");
        h.put("announceAuctions", "true = lots won by players are announced to the whole server.");
        h.put("gradingLabEnabled", "false = your own grading company is hidden from the Empire app (players who unlocked it keep it, and their lab keeps earning).");
        h.put("gradingLabFeeBase", "Your lab grades cards from your inventory instantly (no waiting): fee per card = gradingLabFeeBase + gradingLabFeePct x the card's market value, "
                + "x (1 - gradingLabLevelDiscount x (level - 1)). The grade odds are the same as CobbleGrade's (and the server difficulty's second roll applies the same way).");
        h.put("gradingLabFeePct", "See gradingLabFeeBase.");
        h.put("gradingLabLevelDiscount", "Fee discount per lab level above 1 (at most 0.1 per level).");
        h.put("gradingLabMaxLevel", "Highest lab level.");
        h.put("gradingLabUpgradeBase", "Upgrading the lab from level L to L+1 costs gradingLabUpgradeBase x gradingLabUpgradeGrowth^(L-1).");
        h.put("gradingLabUpgradeGrowth", "See gradingLabUpgradeBase.");
        h.put("gradingLabNpcCards", "NPC customers send your lab this many cards per in-game day per level at full demand; demand = 0.5 + renown/100 (renown 0-100), and a random 0.85-1.15.");
        h.put("gradingLabNpcFee", "What your lab earns per NPC card graded. The day's income minus the upkeep goes into the lab's till (never below 0; collect it in the Empire app).");
        h.put("gradingLabUpkeep", "Daily running cost of the lab per level.");
        h.put("gradingLabRenownOwn", "Renown points the lab gains per card you grade there yourself.");
        h.put("gradingLabRenownNpc", "Renown points per NPC card graded.");
        h.put("gradingLabRenownDecay", "Share of the renown lost every in-game day.");
        h.put("gradingLabRebrandCost", "Choosing the lab's brand the first time is free; changing its name or colour later costs this. Slabs already made keep the brand they were graded with.");
        h.put("restorationLabEnabled", "false = the Restoration lab is hidden from the Empire app and its bonuses (cheaper, faster restores and the second roll) stop applying.");
        h.put("restorationLabFee", "Owning the restorer: Card Restorer fees (CobbleGrade app, Restore tab) x restorationLabFee x (1 - restorationLabLevelDiscount x (level - 1)).");
        h.put("restorationLabLevelDiscount", "See restorationLabFee (at most 0.1 per level).");
        h.put("restorationLabTimeCut", "Restoration time x (1 - restorationLabTimeCut x (level - 1)), never below restorationLabMinTime (applied when the order is sent).");
        h.put("restorationLabMinTime", "See restorationLabTimeCut.");
        h.put("restorationLabSecondRoll", "Chance per level that a restoration is rolled a second time and keeps the better grade (checked when the order is collected; "
                + "never more than restorationLabMaxSecondRoll). The result is still never below the grade the slab had when it was cracked.");
        h.put("restorationLabMaxSecondRoll", "See restorationLabSecondRoll.");
        h.put("restorationLabMaxLevel", "Highest Restoration lab level.");
        h.put("restorationLabUpgradeBase", "Upgrading from level L to L+1 costs restorationLabUpgradeBase x restorationLabUpgradeGrowth^(L-1).");
        h.put("restorationLabUpgradeGrowth", "See restorationLabUpgradeBase.");
        h.put("restorationLabNpcJobs", "NPC restoration jobs per in-game day per level (x a random 0.85-1.15).");
        h.put("restorationLabNpcFee", "What each NPC restoration job pays into the lab's till.");
        h.put("restorationLabUpkeep", "Daily running cost of the Restoration lab per level.");
        h.put("labTillDays", "Each lab's till holds at most this many days of its expected net income; above that it stops filling until you collect.");
        h.put("labAssetShare", "Share of the money spent on lab upgrades counted in your Ranking capital (tills count fully).");
        h.put("museumEnabled", "false = the Card museum is hidden from the Empire app and adds no shop reputation (wings and exhibits already there keep filling the till).");
        h.put("museumWingPrices", "Price of each wing, bought in this order: [East wing, West wing, Holo gallery, Grail vault, Hall of legends, Crown pavilion].");
        h.put("museumWingSlots", "Exhibit slots of each wing (same order).");
        h.put("museumWingVisitors", "Base visitors per exhibit per in-game day in each wing. Visitors = base x set factor x (0.5 + renown/100) x the ticket's visitor multiplier x a random 0.85-1.15; "
                + "income = visitors x the ticket price, minus the wings' upkeep, into the museum's till.");
        h.put("museumTickets", "Entry price of the ticket policies [popular, standard, exclusive].");
        h.put("museumTicketDemand", "Visitor multiplier of the ticket policies (same order).");
        h.put("museumCurationShare", "Putting a complete set on display costs this share of the set's market value (one standard copy of each card), at least museumCurationMin. "
                + "Your cards are not taken: the set must stay complete in what you own (the General Binder and Personal Binder of your own that you carry, and your inventory); while you are online it is checked "
                + "every museumCheckTicks ticks, and an incomplete exhibit earns nothing until it is complete again. Days that pass while you are offline are run when you log in, right after a fresh check.");
        h.put("museumCurationMin", "See museumCurationShare.");
        h.put("museumSetValueRef", "Set factor of an exhibit = sqrt(set market value / this), kept within museumSetFactorMin..museumSetFactorMax.");
        h.put("museumSetFactorMin", "See museumSetValueRef.");
        h.put("museumSetFactorMax", "See museumSetValueRef.");
        h.put("museumUpkeepShare", "Daily upkeep of each wing as a share of its price.");
        h.put("museumTillDays", "The museum's till holds at most this many days of its expected income.");
        h.put("museumRenownPerExhibit", "Renown target = museumRenownPerExhibit x complete exhibits + museumRenownPerWing x wings (max 100). Every in-game day renown moves museumRenownRate of the way toward it.");
        h.put("museumRenownPerWing", "See museumRenownPerExhibit.");
        h.put("museumRenownRate", "See museumRenownPerExhibit.");
        h.put("museumShopRep", "Reputation points the museum adds to every shop you own at renown 100 (renown 50 = half, rounded).");
        h.put("museumAssetShare", "Share of the money paid for wings counted in your Ranking capital (the till counts fully).");
        h.put("museumCheckTicks", "How often (ticks) the exhibits of online owners are checked against the cards they own.");
        _help = h;
    }

    public static void load() {
        CollectorsConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, CollectorsConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new CollectorsConfig();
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
