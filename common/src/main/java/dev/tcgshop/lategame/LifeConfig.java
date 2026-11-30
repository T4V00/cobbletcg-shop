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
 * 1.3 (C6) config/tcgshop-life.json: the money values of the "lifestyle and Cobblemon" systems of the Empire app
 * (FEATURES_1_3.md items 23-28, 65, 66, 68): the Pokémon ranch, the fast travel network, the VIP membership, investments,
 * charity foundations, the high-roller room and the lottery, shop mascots, the Pokémon delivery service and the private
 * island. Their unlock prices stay in config/tcgshop-lategame.json (empireUnlockPrices), like every Empire system.
 * <p>
 * {@link #version} is the schema version: a file without it (or older) is migrated by {@link #sanitize()} (missing
 * values keep their defaults, arrays of the wrong length are padded with the defaults / cut, nothing set is changed)
 * and written back with the current version. All amounts are CobbleDollars; "days" are phone days (the overworld day
 * counter) and one in-game hour = 1000 ticks of game time.
 */
public class LifeConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-life.json");
    public static final int VERSION = 1;
    public static final long MAX = LateGameConfig.MAX_PRICE;

    public static LifeConfig INSTANCE = new LifeConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int version = VERSION;

    // ---------------------------------------------------------------- Pokémon ranch (item 23)
    public boolean ranchEnabled = true;
    /** Habitats [Meadow, Forest, Lake, Cave, Volcano, Sky garden]: building price (level 1). */
    public long[] ranchHabitatPrice = {500_000_000L, 1_000_000_000L, 2_000_000_000L, 4_000_000_000L, 8_000_000_000L, 20_000_000_000L};
    /** Upgrade from level L to L + 1 costs habitat price x ranchUpgradeMult x L. */
    public double ranchUpgradeMult = 1.5;
    /** Resident slots at habitat level 1, 2 and 3. */
    public int[] ranchSlots = {2, 4, 6};
    /** Daily chance that a new resident moves into a habitat with a free slot. */
    public double ranchMoveInChance = 0.35;
    /** Inviting a resident at once costs habitat price x this. */
    public double ranchInviteCost = 0.10;
    /** Chance (by habitat level 1-3) that a moving-in resident is uncommon, and that it is rare. */
    public double[] ranchUncommonChance = {0.25, 0.35, 0.45};
    public double[] ranchRareChance = {0.04, 0.08, 0.14};
    /** Visitors a day brought by a [common, uncommon, rare] resident and the ticket each visitor pays in that habitat. */
    public int[] ranchVisitors = {20, 45, 100};
    public long[] ranchTicket = {200_000L, 300_000L, 450_000L, 700_000L, 1_000_000L, 1_600_000L};
    /** Chance a [common, uncommon, rare] resident brings a small item each day. */
    public double[] ranchItemChance = {0.25, 0.40, 0.60};
    /** Items residents of each habitat bring (ids; unknown ids are skipped, so Cobblemon items fall back to the vanilla ones). */
    public String[][] ranchItems = {
            {"cobblemon:oran_berry", "cobblemon:pecha_berry", "cobblemon:exp_candy_xs", "minecraft:sweet_berries", "minecraft:wheat", "minecraft:honeycomb"},
            {"cobblemon:sitrus_berry", "cobblemon:revival_herb", "cobblemon:exp_candy_s", "minecraft:apple", "minecraft:oak_sapling", "minecraft:brown_mushroom"},
            {"cobblemon:rawst_berry", "cobblemon:mystic_water", "cobblemon:exp_candy_s", "minecraft:prismarine_shard", "minecraft:lily_pad", "minecraft:cod"},
            {"cobblemon:hard_stone", "cobblemon:exp_candy_m", "cobblemon:ever_stone", "minecraft:amethyst_shard", "minecraft:raw_iron", "minecraft:lapis_lazuli"},
            {"cobblemon:charcoal_stick", "cobblemon:fire_stone", "cobblemon:exp_candy_m", "minecraft:blaze_powder", "minecraft:magma_cream", "minecraft:gold_nugget"},
            {"cobblemon:sharp_beak", "cobblemon:moon_stone", "cobblemon:exp_candy_l", "minecraft:feather", "minecraft:glow_berries", "minecraft:emerald"}};
    /** Extra customer arrivals at all your shops for every resident (the ranch makes you famous), up to ranchArrivalMax. */
    public double ranchArrivalPerResident = 0.005;
    public double ranchArrivalMax = 0.10;
    /** The ranch till holds at most this many days of ticket income. */
    public int ranchTillDays = 7;
    /** Ranch item baskets keep at most this many items (the oldest are dropped). */
    public int ranchBasketMax = 256;
    /** true = with Cobblemon installed, every resident also appears as a real (uncatchable) Pokémon on your mansion's lawn. */
    public boolean ranchSpawnPokemon = true;

    // ---------------------------------------------------------------- fast travel (item 24)
    public boolean travelEnabled = true;
    /** Trip price = (travelBase + travelPerBlock x horizontal distance [+ travelCrossDim]) x the network level's multiplier. */
    public long travelBase = 250_000L;
    public long travelPerBlock = 500L;
    public long travelCrossDim = 5_000_000L;
    /** Network levels [Shuttle bus, Helicopter, Private jet]: upgrade price (the bus comes with the unlock), price multiplier, cooldown and boarding seconds. */
    public long[] travelLevelPrice = {0L, 2_000_000_000L, 15_000_000_000L};
    public double[] travelLevelMult = {1.0, 0.6, 0.3};
    public int[] travelCooldown = {120, 45, 10};
    public int[] travelBoarding = {5, 3, 1};
    /** Price of one Shuttle stop block (the arrival point of the shop it stands in). */
    public long travelStopPrice = 5_000_000L;

    // ---------------------------------------------------------------- VIP membership (item 25)
    public boolean memberEnabled = true;
    /** Tiers [Silver, Gold, Black]: fee of one membership period. */
    public long[] memberFee = {50_000_000L, 500_000_000L, 5_000_000_000L};
    public int memberDays = 30;
    /** At most this many days can be paid ahead. */
    public int memberMaxDays = 90;
    /** Cashback on purchases (Furniture Seller / phone Furniture app, grading and restoration fees; not other players' shop displays). */
    public double[] memberCashback = {0.02, 0.04, 0.07};
    /** Extra paid on quick-sells of cards (phone / Wholesaler). */
    public double[] memberSellBonus = {0.02, 0.04, 0.06};
    /** Discount on fast travel trips (1 = free). */
    public double[] memberTravelDiscount = {0.20, 0.40, 1.0};
    /** Free lottery tickets for every draw while the membership is active. */
    public int[] memberLotteryTickets = {1, 3, 10};

    // ---------------------------------------------------------------- investments (item 26)
    public boolean investEnabled = true;
    /** The 8 fictional companies: share price at market multiplier 1 and beta (how strongly they follow / amplify their set's market wave). */
    public long[] investBasePrice = {12_000L, 45_000L, 8_000L, 3_500L, 20_000L, 30_000L, 150_000L, 60_000L};
    public double[] investBeta = {1.2, 1.6, 1.0, 0.8, 2.2, 1.0, 1.8, 2.6};
    /** Daily dividend as a share of the position's market value (0 = none). */
    public double[] investDividend = {0.0008, 0.0005, 0.0012, 0.0015, 0.0, 0.0010, 0.0006, 0.0};
    /** Fee on every buy and sell. */
    public double investFee = 0.01;
    /** Weekly events of each company: chance of a crash (x0.5), a scandal (x0.25) and a boom (x1.8) for that week. */
    public double investCrashChance = 0.10;
    public double investScandalChance = 0.04;
    public double investBoomChance = 0.10;
    /** Buy buttons (CobbleDollars). */
    public long[] investAmounts = {10_000_000L, 100_000_000L, 1_000_000_000L, 10_000_000_000L, 100_000_000_000L};

    // ---------------------------------------------------------------- charity (item 27)
    public boolean charityEnabled = true;
    /** Donation buttons. */
    public long[] charityAmounts = {10_000_000L, 100_000_000L, 1_000_000_000L, 10_000_000_000L, 100_000_000_000L};
    /** Total donated for each philanthropy rank [Patron, Benefactor, Philanthropist, Grand philanthropist, Saint of the TCG]. */
    public long[] charityRanks = {1_000_000_000L, 10_000_000_000L, 100_000_000_000L, 1_000_000_000_000L, 10_000_000_000_000L};
    /** Reputation in every shop of yours by rank. */
    public int[] charityRankRep = {1, 2, 3, 4, 6};
    /** Donating this much to one foundation makes you its patron: +charityPatronRep reputation in every shop for each foundation you sponsor. */
    public long charityPatronGoal = 5_000_000_000L;
    public int charityPatronRep = 1;
    /** Announce new ranks to the whole server. */
    public boolean charityAnnounce = true;

    // ---------------------------------------------------------------- high-roller room + lottery (item 28)
    public boolean highRollerEnabled = true;
    /** Price of one High-roller table block (the games are played within highRollerRange blocks of one). */
    public long highRollerTablePrice = 50_000_000L;
    public int highRollerRange = 6;
    /** Bet buttons and the largest bet. */
    public long[] highRollerStakes = {1_000_000L, 10_000_000L, 100_000_000L, 1_000_000_000L, 10_000_000_000L};
    public long highRollerMaxBet = 10_000_000_000L;
    /** Baccarat: commission on a winning banker bet and the tie payout (x:1). */
    public double baccaratCommission = 0.05;
    public int baccaratTiePays = 8;
    public boolean lotteryEnabled = true;
    public int lotteryDays = 7;
    public long lotteryTicket = 1_000_000L;
    public int lotteryMaxTickets = 1000;
    /** Starting jackpot of every draw, share of ticket sales added to it, and the NPC tickets of each draw (an NPC win rolls the jackpot over). */
    public long lotterySeed = 1_000_000_000L;
    public double lotteryPotShare = 0.80;
    public int lotteryNpcTickets = 2000;

    // ---------------------------------------------------------------- shop mascots (item 65)
    public boolean mascotEnabled = true;
    /** Mascots [Meowth, Pikachu, Alakazam, Growlithe, Kecleon, Psyduck, Sableye, Gholdengo]: adoption price. */
    public long[] mascotPrice = {200_000_000L, 300_000_000L, 600_000_000L, 300_000_000L, 500_000_000L, 250_000_000L, 400_000_000L, 2_000_000_000L};
    /** Care for one period costs adoption price x mascotCarePerDay x mascotCareDays; effects only while care is paid. */
    public double mascotCarePerDay = 0.01;
    public int mascotCareDays = 7;
    public int mascotMaxDays = 28;
    /**
     * Customer weight multipliers of each mascot over the types [regular, picky, whale, thief, haggler, seller, trader]
     * (1 = no change).
     */
    public double[][] mascotWeights = {
            {1, 1, 1.6, 1, 1, 1, 1},
            {1.4, 1, 1, 1, 1, 1, 1},
            {1, 1.6, 1.1, 1, 1, 1, 1},
            {1, 1, 1, 0.6, 1, 1, 1},
            {1, 1, 1, 1, 1, 1, 1.6},
            {1, 1, 1, 1, 1.6, 1, 1},
            {1, 1, 1, 1, 1, 1.6, 1},
            {1, 1, 1.35, 1.2, 1, 1.35, 1}};
    /** Extra customer arrivals of each mascot. */
    public double[] mascotArrivals = {1.0, 1.05, 1.0, 1.0, 1.0, 1.0, 1.0, 1.05};
    /** true = with Cobblemon installed, the mascot appears as a real (uncatchable) Pokémon near the shop's core. */
    public boolean mascotSpawnPokemon = true;

    // ---------------------------------------------------------------- Pokémon delivery (item 66)
    public boolean deliveryEnabled = true;
    /** Couriers [Pidgeot courier, Dragonite express, Latios jet]: hire price, daily wage, items per trip, trip hours, route bonus. */
    public long[] deliveryHire = {300_000_000L, 3_000_000_000L, 25_000_000_000L};
    public long[] deliveryWage = {2_000_000L, 15_000_000L, 100_000_000L};
    public int[] deliveryCapacity = {64, 256, 1024};
    public int[] deliveryHours = {12, 6, 2};
    public double[] deliveryRouteBonus = {0.05, 0.10, 0.18};
    public int deliveryMaxCouriers = 6;
    /** Shipments one courier may start per phone day. */
    public int deliveryTripsPerDay = 1;
    /** Sealed products delivered to a branch sell at market value x this by the branch's location tier. */
    public double[] deliveryMarkup = {1.05, 1.10, 1.20, 1.35, 1.50};

    // ---------------------------------------------------------------- private island (item 68)
    public boolean islandEnabled = true;
    public long islandPrice = 25_000_000_000L;
    /** Share of the island's footprint that must be water at sea level where it is built. */
    public double islandWaterShare = 0.70;
    /** Blocks placed per tick while the island is built. */
    public int islandBlocksPerTick = 3000;
    /** Shop on your island: customer arrivals x this, and whales accept prices up to x this more. */
    public double islandArrivals = 0.6;
    public double islandCeiling = 1.5;
    /** Upgrades [Yacht marina, Helipad, Five-star resort]: price, arrival multiplier and extra price ceiling. */
    public long[] islandUpgradePrice = {10_000_000_000L, 40_000_000_000L, 150_000_000_000L};
    public double[] islandUpgradeArrivals = {1.3, 1.0, 1.6};
    public double[] islandUpgradeCeiling = {0.0, 0.0, 0.3};
    /** Ranking capital the island counts as: share of the money put into it. */
    public double islandAssetShare = 0.5;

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

    private static long[] listL(long[] v, long[] def) {
        if (v == null || v.length == 0) return def.clone();
        long[] o = new long[Math.min(8, v.length)];
        for (int k = 0; k < o.length; k++) o[k] = Math.max(1, Math.min(MAX, v[k]));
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
        LifeConfig def = new LifeConfig();
        if (version < 1) version = 1; // version 0 = written before the field existed (none shipped; kept for the pattern)
        version = VERSION;
        ranchHabitatPrice = fixL(ranchHabitatPrice, def.ranchHabitatPrice);
        ranchUpgradeMult = d(ranchUpgradeMult, def.ranchUpgradeMult, 0, 100);
        ranchSlots = fixI(ranchSlots, def.ranchSlots, 1, 16);
        ranchMoveInChance = d(ranchMoveInChance, def.ranchMoveInChance, 0, 1);
        ranchInviteCost = d(ranchInviteCost, def.ranchInviteCost, 0, 10);
        ranchUncommonChance = fixD(ranchUncommonChance, def.ranchUncommonChance, 0, 1);
        ranchRareChance = fixD(ranchRareChance, def.ranchRareChance, 0, 1);
        ranchVisitors = fixI(ranchVisitors, def.ranchVisitors, 0, 100_000);
        ranchTicket = fixL(ranchTicket, def.ranchTicket);
        ranchItemChance = fixD(ranchItemChance, def.ranchItemChance, 0, 1);
        if (ranchItems == null || ranchItems.length != 6) {
            String[][] o = def.ranchItems.clone();
            if (ranchItems != null) for (int k = 0; k < Math.min(6, ranchItems.length); k++) if (ranchItems[k] != null) o[k] = ranchItems[k];
            ranchItems = o;
        }
        for (int k = 0; k < 6; k++) if (ranchItems[k] == null) ranchItems[k] = def.ranchItems[k];
        ranchArrivalPerResident = d(ranchArrivalPerResident, def.ranchArrivalPerResident, 0, 1);
        ranchArrivalMax = d(ranchArrivalMax, def.ranchArrivalMax, 0, 5);
        ranchTillDays = i(ranchTillDays, 1, 365);
        ranchBasketMax = i(ranchBasketMax, 1, 4096);

        travelBase = l(travelBase, 0);
        travelPerBlock = l(travelPerBlock, 0);
        travelCrossDim = l(travelCrossDim, 0);
        travelLevelPrice = fixL(travelLevelPrice, def.travelLevelPrice);
        travelLevelMult = fixD(travelLevelMult, def.travelLevelMult, 0, 10);
        travelCooldown = fixI(travelCooldown, def.travelCooldown, 0, 86_400);
        travelBoarding = fixI(travelBoarding, def.travelBoarding, 0, 60);
        travelStopPrice = l(travelStopPrice, 0);

        memberFee = fixL(memberFee, def.memberFee);
        memberDays = i(memberDays, 1, 365);
        memberMaxDays = i(memberMaxDays, memberDays, 3650);
        memberCashback = fixD(memberCashback, def.memberCashback, 0, 0.09); // below the 10% the Furniture Seller keeps on a buy-back
        memberSellBonus = fixD(memberSellBonus, def.memberSellBonus, 0, 0.10);
        memberTravelDiscount = fixD(memberTravelDiscount, def.memberTravelDiscount, 0, 1);
        memberLotteryTickets = fixI(memberLotteryTickets, def.memberLotteryTickets, 0, 1000);

        investBasePrice = fixL(investBasePrice, def.investBasePrice);
        for (int k = 0; k < investBasePrice.length; k++) investBasePrice[k] = Math.max(10, investBasePrice[k]);
        investBeta = fixD(investBeta, def.investBeta, 0, 5);
        investDividend = fixD(investDividend, def.investDividend, 0, 0.05);
        investFee = d(investFee, def.investFee, 0, 0.5);
        investCrashChance = d(investCrashChance, def.investCrashChance, 0, 1);
        investScandalChance = d(investScandalChance, def.investScandalChance, 0, 1);
        investBoomChance = d(investBoomChance, def.investBoomChance, 0, 1);
        investAmounts = listL(investAmounts, def.investAmounts);

        charityAmounts = listL(charityAmounts, def.charityAmounts);
        charityRanks = fixL(charityRanks, def.charityRanks);
        for (int k = 1; k < charityRanks.length; k++) charityRanks[k] = Math.max(charityRanks[k], charityRanks[k - 1]);
        charityRankRep = fixI(charityRankRep, def.charityRankRep, 0, 30);
        charityPatronGoal = l(charityPatronGoal, 1);
        charityPatronRep = i(charityPatronRep, 0, 10);

        highRollerTablePrice = l(highRollerTablePrice, 0);
        highRollerRange = i(highRollerRange, 1, 32);
        highRollerStakes = listL(highRollerStakes, def.highRollerStakes);
        highRollerMaxBet = l(highRollerMaxBet, 1);
        baccaratCommission = d(baccaratCommission, def.baccaratCommission, 0, 0.5);
        baccaratTiePays = i(baccaratTiePays, 1, 100);
        lotteryDays = i(lotteryDays, 1, 365);
        lotteryTicket = l(lotteryTicket, 1);
        lotteryMaxTickets = i(lotteryMaxTickets, 1, 1_000_000);
        lotterySeed = l(lotterySeed, 0);
        lotteryPotShare = d(lotteryPotShare, def.lotteryPotShare, 0, 1);
        lotteryNpcTickets = i(lotteryNpcTickets, 0, 10_000_000);

        mascotPrice = fixL(mascotPrice, def.mascotPrice);
        mascotCarePerDay = d(mascotCarePerDay, def.mascotCarePerDay, 0, 1);
        mascotCareDays = i(mascotCareDays, 1, 365);
        mascotMaxDays = i(mascotMaxDays, mascotCareDays, 3650);
        double[][] mw = new double[8][];
        for (int k = 0; k < 8; k++) mw[k] = fixD(mascotWeights != null && k < mascotWeights.length ? mascotWeights[k] : null, def.mascotWeights[k], 0, 20);
        mascotWeights = mw;
        mascotArrivals = fixD(mascotArrivals, def.mascotArrivals, 0, 10);

        deliveryHire = fixL(deliveryHire, def.deliveryHire);
        deliveryWage = fixL(deliveryWage, def.deliveryWage);
        deliveryCapacity = fixI(deliveryCapacity, def.deliveryCapacity, 1, 1_000_000);
        deliveryHours = fixI(deliveryHours, def.deliveryHours, 0, 24 * 30);
        deliveryRouteBonus = fixD(deliveryRouteBonus, def.deliveryRouteBonus, 0, 5);
        deliveryMaxCouriers = i(deliveryMaxCouriers, 0, 64);
        deliveryTripsPerDay = i(deliveryTripsPerDay, 1, 100);
        deliveryMarkup = fixD(deliveryMarkup, def.deliveryMarkup, 0, 10);

        islandPrice = l(islandPrice, 0);
        islandWaterShare = d(islandWaterShare, def.islandWaterShare, 0, 1);
        islandBlocksPerTick = i(islandBlocksPerTick, 100, 100_000);
        islandArrivals = d(islandArrivals, def.islandArrivals, 0, 10);
        islandCeiling = d(islandCeiling, def.islandCeiling, 0.5, 10);
        islandUpgradePrice = fixL(islandUpgradePrice, def.islandUpgradePrice);
        islandUpgradeArrivals = fixD(islandUpgradeArrivals, def.islandUpgradeArrivals, 0, 10);
        islandUpgradeCeiling = fixD(islandUpgradeCeiling, def.islandUpgradeCeiling, 0, 10);
        islandAssetShare = d(islandAssetShare, def.islandAssetShare, 0, 1);
        writeHelp();
    }

    private void writeHelp() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("aplicar", "Edit this file and use /tcgshop reload (operator) or restart the server. Unlock prices of these Empire systems are in tcgshop-lategame.json (empireUnlockPrices).");
        h.put("version", "Schema version of this file (managed by the mod, do not edit).");
        h.put("ranchEnabled", "false = the Pokémon ranch is hidden from the Empire app and stops working (no new residents, income, items or ranch Pokémon; ranch Pokémon already spawned are removed).");
        h.put("ranchHabitatPrice", "Price of each habitat [Meadow, Forest, Lake, Cave, Volcano, Sky garden] at your mansion (level 1). You need a finished MasterBall Mansion to build habitats.");
        h.put("ranchUpgradeMult", "Upgrading a habitat from level L to L + 1 (max 3) costs its price x ranchUpgradeMult x L.");
        h.put("ranchSlots", "Resident slots of a habitat at level 1, 2 and 3.");
        h.put("ranchMoveInChance", "Every day each habitat with a free slot gets a new resident with this chance. The species comes from that habitat's list: uncommon with ranchUncommonChance, rare with ranchRareChance (by habitat level), common otherwise.");
        h.put("ranchInviteCost", "Inviting a resident at once (instead of waiting) costs the habitat price x this.");
        h.put("ranchUncommonChance", "See ranchMoveInChance.");
        h.put("ranchRareChance", "See ranchMoveInChance.");
        h.put("ranchVisitors", "Visitors a day each [common, uncommon, rare] resident brings. Each pays the habitat's ranchTicket into the ranch till (x a random 0.85-1.15 swing a day).");
        h.put("ranchTicket", "Ranch ticket of each habitat. See ranchVisitors.");
        h.put("ranchItemChance", "Every day a [common, uncommon, rare] resident brings one small item from its habitat's ranchItems list with this chance, into the ranch basket (collected from the app).");
        h.put("ranchItems", "Item ids each habitat's residents bring. Ids of mods that are not installed are skipped (a resident whose list has no known item brings nothing).");
        h.put("ranchArrivalPerResident", "Customer arrivals at every shop of yours +this per resident, at most ranchArrivalMax (0.005 = +0.5%, max +10%).");
        h.put("ranchArrivalMax", "See ranchArrivalPerResident.");
        h.put("ranchTillDays", "The ranch till keeps at most this many days of the ranch's expected ticket income; collect it from the app.");
        h.put("ranchBasketMax", "Most items the ranch basket keeps (new ones are dropped while it is full).");
        h.put("ranchSpawnPokemon", "true = with Cobblemon installed, every resident also appears as a real Pokémon on your mansion's lawn (uncatchable, invulnerable, cannot be battled, stays near its habitat). They only appear while that part of the world is loaded.");
        h.put("travelEnabled", "false = fast travel is hidden from the Empire app and no trips can be booked.");
        h.put("travelBase", "Trip price = (travelBase + travelPerBlock x horizontal distance in blocks, + travelCrossDim to another dimension) x the network level's travelLevelMult, minus the VIP membership's travel discount.");
        h.put("travelPerBlock", "See travelBase.");
        h.put("travelCrossDim", "See travelBase.");
        h.put("travelLevelPrice", "Network levels [Shuttle bus, Helicopter, Private jet]: price of each upgrade (the bus comes with the unlock).");
        h.put("travelLevelMult", "Trip price multiplier of each network level.");
        h.put("travelCooldown", "Seconds between two trips at each network level.");
        h.put("travelBoarding", "Seconds you wait at boarding at each network level; moving away more than 2 blocks or taking damage cancels the trip (nothing is charged until you leave).");
        h.put("travelStopPrice", "Price of a Shuttle stop block. Placed inside one of your shops, it is that shop's arrival point (otherwise you arrive next to the shop's core).");
        h.put("memberEnabled", "false = the VIP membership is hidden from the Empire app; its perks stop working.");
        h.put("memberFee", "Fee of one memberDays period of each tier [Silver, Gold, Black]. Periods can be paid up to memberMaxDays ahead; with auto-renew on, the next period is charged when the membership runs out while you are online (if the wallet has the money; otherwise auto-renew turns off). Changing tier starts a new period of the new tier (days left of the old one are lost).");
        h.put("memberDays", "See memberFee.");
        h.put("memberMaxDays", "See memberFee.");
        h.put("memberCashback", "Share of what a member pays at the Furniture Seller / phone Furniture app and for grading and restoration fees that comes back into the wallet (at most 0.09). Purchases at other players' shop displays get no cashback (the money goes to a player, so it would create money between two players).");
        h.put("memberSellBonus", "Extra share a member is paid on quick-sells of cards (phone and Wholesaler; at most 0.10).");
        h.put("memberTravelDiscount", "Discount on fast travel trips (1 = free).");
        h.put("memberLotteryTickets", "Free tickets of every lottery draw a member gets (given when the draw opens or when the membership starts, up to lotteryMaxTickets).");
        h.put("investEnabled", "false = no new shares can be bought and the system is no longer offered to players who have not unlocked it (shares already bought keep their value, pay dividends and can still be sold).");
        h.put("investBasePrice", "Share price of each of the 8 fictional companies at market multiplier 1. Each company follows the market wave of one card set (the same wave that moves that set's card prices) raised to its investBeta, so prices rise and fall with the in-game market.");
        h.put("investBeta", "See investBasePrice: 1 = moves like the set's cards, 2 = twice as strongly (more risk).");
        h.put("investDividend", "Daily dividend of each company as a share of your position's market value, into the investments till.");
        h.put("investFee", "Fee on every buy and sell (0.01 = 1%).");
        h.put("investCrashChance", "Every 7 days each company may have one event for the whole week: a crash (price x0.5), a scandal (x0.25) or a boom (x1.8), with these chances.");
        h.put("investScandalChance", "See investCrashChance.");
        h.put("investBoomChance", "See investCrashChance.");
        h.put("investAmounts", "Buy buttons of the investments panel.");
        h.put("charityEnabled", "false = charity is hidden from the Empire app; ranks, titles and reputation already earned stay.");
        h.put("charityAmounts", "Donation buttons. Donations count as costs of your shops (Ranking profit).");
        h.put("charityRanks", "Total donated for each philanthropy rank [Patron, Benefactor, Philanthropist, Grand philanthropist, Saint of the TCG]. Each rank is a permanent title (shown above your name if you choose), unlocks an aura cosmetic and gives charityRankRep reputation in every shop of yours.");
        h.put("charityRankRep", "See charityRanks.");
        h.put("charityPatronGoal", "Donating this much in total to one foundation makes you its patron: +charityPatronRep reputation in every shop of yours for each foundation you sponsor (5 foundations).");
        h.put("charityPatronRep", "See charityPatronGoal.");
        h.put("charityAnnounce", "true = the whole server is told when a player reaches a philanthropy rank.");
        h.put("highRollerEnabled", "false = the high-roller room is hidden from the Empire app; no new bets (the lottery has its own switch).");
        h.put("highRollerTablePrice", "Price of a High-roller table block. Baccarat and Sic Bo of the high-roller room can only be played within highRollerRange blocks of a placed table.");
        h.put("highRollerRange", "See highRollerTablePrice.");
        h.put("highRollerStakes", "Bet buttons of the high-roller room; bets above highRollerMaxBet are refused.");
        h.put("highRollerMaxBet", "See highRollerStakes.");
        h.put("baccaratCommission", "Baccarat (punto banco, real drawing rules, cards from an endless 8-deck shoe): player pays 1:1, banker pays 1:1 minus this commission, tie pays baccaratTiePays:1 (player / banker bets are returned on a tie). With the defaults the house edge is about 1.2% on player, 1.1% on banker and 14% on tie.");
        h.put("baccaratTiePays", "See baccaratCommission.");
        h.put("lotteryEnabled", "false = no lottery tickets are sold and no draws happen (tickets of a running draw are refunded at once).");
        h.put("lotteryDays", "A draw every lotteryDays phone days. Tickets cost lotteryTicket (at most lotteryMaxTickets per player per draw) and need the high-roller room unlocked; VIP members get free tickets. The jackpot is lotterySeed + lotteryPotShare of the ticket money + what rolled over. lotteryNpcTickets NPC tickets take part in every draw: if one of them wins, the jackpot rolls over to the next draw.");
        h.put("lotteryTicket", "See lotteryDays.");
        h.put("lotteryMaxTickets", "See lotteryDays.");
        h.put("lotterySeed", "See lotteryDays.");
        h.put("lotteryPotShare", "See lotteryDays.");
        h.put("lotteryNpcTickets", "See lotteryDays.");
        h.put("mascotEnabled", "false = shop mascots are hidden from the Empire app and their effects stop (mascot Pokémon are removed).");
        h.put("mascotPrice", "Adoption price of each mascot [Meowth, Pikachu, Alakazam, Growlithe, Kecleon, Psyduck, Sableye, Gholdengo]. One mascot per shop; adopting another one replaces it.");
        h.put("mascotCarePerDay", "Care costs adoption price x mascotCarePerDay a day, paid mascotCareDays days at a time (up to mascotMaxDays ahead; the first period is included in the adoption). The mascot only works while its care is paid.");
        h.put("mascotCareDays", "See mascotCarePerDay.");
        h.put("mascotMaxDays", "See mascotCarePerDay.");
        h.put("mascotWeights", "For each mascot, multipliers of the arrival weight of each customer type [regular, picky, whale, thief, haggler, seller, trader] at its shop (1 = no change).");
        h.put("mascotArrivals", "Customer arrival multiplier of each mascot at its shop.");
        h.put("mascotSpawnPokemon", "true = with Cobblemon installed, the mascot appears as a real Pokémon near the shop's core (uncatchable, invulnerable, cannot be battled, stays within 6 blocks) while that part of the world is loaded.");
        h.put("deliveryEnabled", "false = the Pokémon delivery service is hidden from the Empire app and stops (no route income, wages or new shipments; shipments on the way still arrive).");
        h.put("deliveryHire", "Couriers [Pidgeot courier, Dragonite express, Latios jet]: hire price (up to deliveryMaxCouriers couriers; firing one refunds nothing).");
        h.put("deliveryWage", "Daily wage of each courier, paid from the delivery till (a courier whose wage cannot be paid brings no route bonus that day).");
        h.put("deliveryCapacity", "Sealed products (packs and booster boxes) one courier carries per trip.");
        h.put("deliveryHours", "In-game hours of one delivery trip.");
        h.put("deliveryRouteBonus", "A courier assigned to a route between two of your franchises carries their surplus packs: every day it earns this share of both branches' base daily income (location income x level) into the delivery till.");
        h.put("deliveryMaxCouriers", "See deliveryHire.");
        h.put("deliveryMarkup", "Sealed products you ship to a franchise are sold there on arrival at their wholesale value (market price x the lower of wholesalerBuyFactor and phoneBuyFactor in tcgshop-economy.json, what they cost you to buy) x this, by the branch's location tier, into the delivery till. A shipment can only go to one end of the courier's route.");
        h.put("deliveryTripsPerDay", "Shipments one courier may start per phone day (1-100).");
        h.put("islandEnabled", "false = the private island is hidden from the Empire app and no new islands are built (islands already built keep their whales-only shop).");
        h.put("islandPrice", "Price of the private island. It is built around you (radius 52) when you stand on the ocean in the overworld: at least islandWaterShare of its footprint must be water at sea level, away from shops, mansions and other islands.");
        h.put("islandWaterShare", "See islandPrice.");
        h.put("islandBlocksPerTick", "Blocks placed per server tick while an island is being built.");
        h.put("islandArrivals", "A shop of yours whose core stands on your island only gets whales (no other customer types and no unique customers); its arrival chance is x islandArrivals (x the upgrades) and its whales accept prices up to islandCeiling (+ the resort's extra) times their usual ceiling.");
        h.put("islandCeiling", "See islandArrivals.");
        h.put("islandUpgradePrice", "Island upgrades [Yacht marina, Helipad, Five-star resort]: price, arrival multiplier (islandUpgradeArrivals) and extra whale price ceiling (islandUpgradeCeiling). The helipad makes fast travel to the island free.");
        h.put("islandUpgradeArrivals", "See islandUpgradePrice.");
        h.put("islandUpgradeCeiling", "See islandUpgradePrice.");
        h.put("islandAssetShare", "Your island counts in the Ranking capital as this share of the money put into it (price + upgrades).");
        _help = h;
    }

    public static void load() {
        LifeConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, LifeConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new LifeConfig();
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
