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
 * 1.3 (C3b) config/tcgshop-collecting.json: the money values of the second block of collecting systems of the Empire
 * app (FEATURES_1_3.md items 10, 11, 12, 43, 44, 52, 63, 72): sealed cases, master sets, pop bounties, premium slab
 * finishes, the Wall of Fame, premium packs with error cards, the bounty board and the ultimate collection challenge.
 * Their unlock prices stay in config/tcgshop-lategame.json (empireUnlockPrices), like every Empire system.
 * <p>
 * {@link #version} is the schema version: a file without it (or older) is migrated by {@link #sanitize()} (missing
 * values keep their defaults, arrays of the wrong length are padded with the defaults / cut, nothing set is changed)
 * and written back with the current version. All amounts are CobbleDollars; one in-game day = 24000 ticks.
 */
public class CollectingConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-collecting.json");
    public static final int VERSION = 1;
    public static final long MAX = LateGameConfig.MAX_PRICE;

    public static CollectingConfig INSTANCE = new CollectingConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int version = VERSION;

    // ---------------------------------------------------------------- sealed cases (item 10)
    public boolean casesEnabled = true;
    /** [6-box case, 12-box case]: price = boxes x the box's market price x this. */
    public double[] casePriceMult = {1.10, 1.15};
    /** [6-box case, 12-box case]: extra god packs ("case toppers") sealed in each case. */
    public int[] caseToppers = {1, 3};
    /** Ticks between two boxes of the case opening. */
    public int caseBoxTicks = 50;
    /** true = the start of a case opening is announced to the whole server with a «Watch» button. */
    public boolean announceCases = true;

    // ---------------------------------------------------------------- master sets (item 11)
    public boolean masterSetsEnabled = true;
    /** Reward of a master set = masterRewardBase + masterRewardShare x the master set's market value. */
    public long masterRewardBase = 50_000_000L;
    public double masterRewardShare = 0.5;
    public boolean announceMasterSets = true;

    // ---------------------------------------------------------------- pop bounties (item 12)
    public boolean popBountiesEnabled = true;
    /** Scouts [rookie, pro, legend]: commission (share of the target's value, kept), days of the hunt and daily success chance. */
    public double[] popCommission = {0.25, 0.50, 1.00};
    public int[] popDays = {10, 6, 3};
    public double[] popDailyChance = {0.18, 0.30, 0.55};
    /** Hunts running at the same time per player. */
    public int popMaxActive = 5;

    // ---------------------------------------------------------------- premium slab finishes (item 43)
    public boolean finishesEnabled = true;
    /** Finishes [gold, holographic, black diamond]: value multiplier, fixed fee, fee share of the slab's value, lowest grade (tenths). */
    public double[] finishMult = {1.35, 1.80, 3.00};
    public long[] finishFeeBase = {50_000_000L, 500_000_000L, 5_000_000_000L};
    public double[] finishFeeShare = {0.25, 0.60, 1.60};
    public int[] finishMinGrade = {80, 90, 100};

    // ---------------------------------------------------------------- Wall of Fame (item 44)
    public boolean wallEnabled = true;
    /** Price of one Wall of Fame frame (3 slabs), bought in the Empire app. */
    public long wallFramePrice = 250_000_000L;
    /** Reputation points per Grade 10 slab on a Wall of Fame inside one of your shops, and the most per shop. */
    public int wallRepPerSlab = 3;
    public int wallRepMax = 24;

    // ---------------------------------------------------------------- error cards / premium packs (item 52)
    public boolean errorPacksEnabled = true;
    /** Premium pack price = the set's pack market price x premiumPackMult, at least premiumPackMin. */
    public double premiumPackMult = 150;
    public long premiumPackMin = 5_000_000L;
    /** Chance of each card of a premium pack to come out as an error card. */
    public double errorChancePerCard = 0.012;
    /**
     * Error types [miscut, ink smear, missing holo, off-center, double print, wrong back, upside-down back, blank back]:
     * weight of the type, value multiplier range and a fixed value added before the multiplier.
     */
    public double[] errorWeight = {30, 24, 16, 14, 7, 4, 3, 2};
    public double[] errorMultMin = {2.0, 1.8, 3.0, 1.5, 5.0, 8.0, 7.0, 12.0};
    public double[] errorMultMax = {5.0, 4.0, 8.0, 3.0, 12.0, 25.0, 18.0, 40.0};
    public long[] errorFlat = {250_000L, 200_000L, 400_000L, 150_000L, 800_000L, 2_000_000L, 1_500_000L, 4_000_000L};
    public boolean announceErrors = true;

    // ---------------------------------------------------------------- bounty board (item 63)
    public boolean bountiesEnabled = true;
    /** Price of one Bounty Board block, bought in the Empire app. */
    public long bountyBoardPrice = 25_000_000L;
    /** Reward choices as multiples of the card's market value. */
    public double[] bountyRewardMults = {1.0, 1.25, 1.5, 2.0};
    /** Posting fee (kept) = this share of the reward, at least bountyPostFeeMin. */
    public double bountyPostFeeShare = 0.05;
    public long bountyPostFeeMin = 100_000L;
    /** Days a bounty stays open (then the reward comes back). */
    public int bountyDays = 14;
    public int bountyMaxActive = 8;
    /** NPC hunters: daily chance = bountyNpcChance x (reward multiple)^3, at most bountyNpcMaxChance. */
    public double bountyNpcChance = 0.05;
    public double bountyNpcMaxChance = 0.6;

    // ---------------------------------------------------------------- ultimate collection challenge (item 72)
    public boolean ultimateEnabled = true;
    /** Money paid with the Ultimate Collector's Crown. */
    public long ultimateReward = 100_000_000_000L;
    /** Sets with fewer cards than this are not part of the challenge. */
    public int ultimateMinSetCards = 1;
    public boolean announceUltimate = true;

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
        CollectingConfig def = new CollectingConfig();
        if (version < 1) version = 1; // version 0 = written before the field existed (none shipped; kept for the pattern)
        version = VERSION;
        casePriceMult = fixD(casePriceMult, def.casePriceMult, 0.01, 100);
        caseToppers = fixI(caseToppers, def.caseToppers, 0, 36);
        caseBoxTicks = Math.max(5, Math.min(1200, caseBoxTicks));

        masterRewardBase = l(masterRewardBase, 0);
        masterRewardShare = d(masterRewardShare, 0.5, 0, 100);

        popCommission = fixD(popCommission, def.popCommission, 0, 100);
        popDays = fixI(popDays, def.popDays, 1, 365);
        popDailyChance = fixD(popDailyChance, def.popDailyChance, 0, 1);
        popMaxActive = Math.max(1, Math.min(50, popMaxActive));

        finishMult = fixD(finishMult, def.finishMult, 1, 1000);
        finishFeeBase = fixL(finishFeeBase, def.finishFeeBase);
        finishFeeShare = fixD(finishFeeShare, def.finishFeeShare, 0, 1000);
        finishMinGrade = fixI(finishMinGrade, def.finishMinGrade, 10, 100);

        wallFramePrice = l(wallFramePrice, 0);
        wallRepPerSlab = Math.max(0, Math.min(30, wallRepPerSlab));
        wallRepMax = Math.max(0, Math.min(60, wallRepMax));

        premiumPackMult = d(premiumPackMult, 150, 1, 1_000_000);
        premiumPackMin = l(premiumPackMin, 0);
        errorChancePerCard = d(errorChancePerCard, 0.012, 0, 1);
        errorWeight = fixD(errorWeight, def.errorWeight, 0, 1_000_000);
        errorMultMin = fixD(errorMultMin, def.errorMultMin, 1, 10_000);
        errorMultMax = fixD(errorMultMax, def.errorMultMax, 1, 10_000);
        for (int i = 0; i < errorMultMax.length; i++) errorMultMax[i] = Math.max(errorMultMin[i], errorMultMax[i]);
        errorFlat = fixL(errorFlat, def.errorFlat);

        bountyBoardPrice = l(bountyBoardPrice, 0);
        bountyRewardMults = fixD(bountyRewardMults, def.bountyRewardMults, 0.1, 100);
        bountyPostFeeShare = d(bountyPostFeeShare, 0.05, 0, 10);
        bountyPostFeeMin = l(bountyPostFeeMin, 0);
        bountyDays = Math.max(1, Math.min(365, bountyDays));
        bountyMaxActive = Math.max(1, Math.min(50, bountyMaxActive));
        bountyNpcChance = d(bountyNpcChance, 0.05, 0, 1);
        bountyNpcMaxChance = d(bountyNpcMaxChance, 0.6, 0, 1);

        ultimateReward = l(ultimateReward, 0);
        ultimateMinSetCards = Math.max(1, Math.min(1000, ultimateMinSetCards));
        writeHelp();
    }

    private void writeHelp() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("aplicar", "Edit this file and use /tcgshop reload (operator) or restart the server. Every amount is in CobbleDollars; a day is one in-game day (24000 ticks). "
                + "Unlock prices of these systems are in tcgshop-lategame.json (empireUnlockPrices: cases, mastersets, popbounty, finishes, walloffame, errorpacks, bounties, ultimate).");
        h.put("version", "Schema version of this file (managed by the mod, do not edit).");
        h.put("casesEnabled", "false = Sealed cases are hidden from the Empire app and can no longer be bought (cases already bought can still be opened).");
        h.put("casePriceMult", "[6-box case, 12-box case]: price = number of boxes x today's market price of one booster box of the set x this.");
        h.put("caseToppers", "[6-box case, 12-box case]: extra god packs sealed in the case, opened after its boxes (each one is a god pack of the set).");
        h.put("caseBoxTicks", "The case opening opens one box every this many ticks (50 = 2.5 seconds), with its best pull shown to you and to the players around you; "
                + "spectators (/tcgshop watch) see the best pulls of the whole case grow box by box. A General Binder is needed (thousands of cards go straight into it). "
                + "Logging out pauses the opening and it goes on when you come back; the opening in progress is saved after every box, so a restart or crash never loses the rest of the case.");
        h.put("announceCases", "true = the start of a case opening is announced to the whole server with a «Watch» button (spectating follows the usual spectator rules).");
        h.put("masterSetsEnabled", "false = Master sets are hidden from the Empire app and no rewards can be claimed.");
        h.put("masterRewardBase", "A master set is one copy of every card of a set in every print variant that card really has and its packs can give (standard, reverse holo, "
                + "the Poké Ball / Master Ball and other ball prints of common and rare cards, 1st edition, Shadowless; the Base Set 4th print is not required; a set without packs only needs the standard prints). Graded copies count. The cards are not taken, but claiming seals one copy of every print: sealed copies keep their value and can be sold or traded, yet never count for a master set again (for anyone). Reward (once per set and player) = masterRewardBase + masterRewardShare x the master set's market value at the moment you claim it.");
        h.put("masterRewardShare", "See masterRewardBase.");
        h.put("announceMasterSets", "true = completed master sets are announced to the whole server.");
        h.put("popBountiesEnabled", "false = Pop bounties are hidden from the Empire app and no new hunts can be started (running hunts still finish).");
        h.put("popCommission", "Scouts [rookie, pro, legend]: hiring one costs the target slab's market value (standard print at the grade asked, today's market) plus this share of it as commission. "
                + "When the hunt succeeds you get a slab of that card at the grade asked or better; when it fails the value part is paid back and the commission is kept.");
        h.put("popDays", "Scouts [rookie, pro, legend]: in-game days the hunt lasts at most.");
        h.put("popDailyChance", "Scouts [rookie, pro, legend]: chance per in-game day that the scout finds the slab. Days pass for hunts of offline players too.");
        h.put("popMaxActive", "Most hunts one player can have running at the same time.");
        h.put("finishesEnabled", "false = Premium slab finishes are hidden from the Empire app (slabs that already have a finish keep it and its value).");
        h.put("finishMult", "Finishes [gold-plated, holographic, black diamond]: the slab's value is multiplied by this.");
        h.put("finishFeeBase", "Finishes [gold-plated, holographic, black diamond]: fee = finishFeeBase + finishFeeShare x the slab's value without any finish. "
                + "A slab can have one finish; applying a better one replaces it (the fee is the full fee of the new one).");
        h.put("finishFeeShare", "See finishFeeBase.");
        h.put("finishMinGrade", "Finishes [gold-plated, holographic, black diamond]: lowest grade of a slab that can get it, in tenths (80 = 8.0, 100 = 10).");
        h.put("wallEnabled", "false = the Wall of Fame is hidden from the Empire app, new frames cannot be bought and walls add no reputation (slabs on them stay there).");
        h.put("wallFramePrice", "Price of one Wall of Fame frame (a wall block that shows three slabs), bought in the Empire app. It only accepts CobbleGrade 10 slabs (any grading brand).");
        h.put("wallRepPerSlab", "Reputation points every Grade 10 slab on a Wall of Fame adds to the shop it hangs in (the frame must be inside the shop and belong to the shop's owner).");
        h.put("wallRepMax", "Most reputation points the Walls of Fame add to one shop.");
        h.put("errorPacksEnabled", "false = Premium packs are hidden from the Empire app and can no longer be bought (premium packs already bought can still be opened).");
        h.put("premiumPackMult", "Premium pack price = the set's sealed pack market price x this, at least premiumPackMin. A premium pack opens like a normal pack of its set, "
                + "but each card has errorChancePerCard of being an error card (misprint). Error cards only come from premium packs.");
        h.put("premiumPackMin", "See premiumPackMult.");
        h.put("errorChancePerCard", "Chance of each card of a premium pack to be an error card.");
        h.put("errorWeight", "Error types [miscut, ink smear, missing holo, off-center, double print, wrong back, upside-down back, blank back]: how often each type comes out (relative weights).");
        h.put("errorMultMin", "Error types (same order): the error card's value = (normal value + errorFlat) x a multiplier drawn between errorMultMin and errorMultMax when the card is pulled. "
                + "The multiplier and the fixed part are stored on the card, so a later change of this file does not change error cards already pulled.");
        h.put("errorMultMax", "See errorMultMin.");
        h.put("errorFlat", "See errorMultMin.");
        h.put("announceErrors", "true = error cards pulled are announced to the whole server.");
        h.put("bountiesEnabled", "false = the Bounty board is hidden from the Empire app and no new bounties can be posted (open bounties can still be delivered and expire normally).");
        h.put("bountyBoardPrice", "Price of one Bounty Board block (bought in the Empire app). Any player can use any Bounty Board to see every open bounty of the server and deliver a matching card from their inventory.");
        h.put("bountyRewardMults", "Reward choices when posting a bounty, as multiples of the card's market value (at the grade asked). The reward is taken from your wallet when you post it and paid to whoever brings the card.");
        h.put("bountyPostFeeShare", "Posting fee (not refunded) = this share of the reward, at least bountyPostFeeMin.");
        h.put("bountyPostFeeMin", "See bountyPostFeeShare.");
        h.put("bountyDays", "In-game days a bounty stays open. Then it expires and the reward comes back to you (the posting fee does not).");
        h.put("bountyMaxActive", "Most open bounties per player.");
        h.put("bountyNpcChance", "NPC hunters: every in-game day each open bounty has bountyNpcChance x (reward multiple)^3 chance (at most bountyNpcMaxChance) of being filled by an NPC, who brings the card and takes the reward.");
        h.put("bountyNpcMaxChance", "See bountyNpcChance.");
        h.put("ultimateEnabled", "false = the Ultimate collection challenge is hidden from the Empire app and its reward cannot be claimed.");
        h.put("ultimateReward", "The challenge: own a Grade 10 slab of the top card (the most valuable card at its standard print) of every set. You keep the slabs, but claiming seals one Grade 10 slab of each top card: a sealed slab keeps its value and can be sold or traded, yet never counts for the challenge again (for anyone). "
                + "Reward, once per player: this money and a unique, numbered Ultimate Collector's Crown.");
        h.put("ultimateMinSetCards", "Sets with fewer cards than this are left out of the challenge.");
        h.put("announceUltimate", "true = completing the challenge is announced to the whole server.");
        _help = h;
    }

    public static void load() {
        CollectingConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, CollectingConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new CollectingConfig();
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
