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
 * 1.3 (C2) config/tcgshop-empire.json: the money values of the Empire systems (franchises, buying out Don Cobbledome,
 * village vending machines, distribution contracts, prestige, noble titles, trillionaire milestones). Their unlock prices
 * stay in config/tcgshop-lategame.json (empireUnlockPrices).
 * <p>
 * {@link #version} is the schema version: a file without it (or older) is migrated by {@link #sanitize()} (missing
 * values keep their defaults, arrays of the wrong length are padded with the defaults / cut, nothing set is changed)
 * and written back with the current version. All amounts are CobbleDollars; one in-game day = 24000 ticks.
 */
public class EmpireConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-empire.json");
    public static final int VERSION = 1;
    public static final long MAX = LateGameConfig.MAX_PRICE;

    public static EmpireConfig INSTANCE = new EmpireConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int version = VERSION;
    /** One phone notice per system and day with what it earned (online players). */
    public boolean dailyNotices = true;
    /** Days of missed processing caught up at most (server off, /time set). */
    public int maxCatchUpDays = 7;

    // ---------------------------------------------------------------- franchises (item 1)
    public boolean franchisesEnabled = true;
    public int franchiseMax = 12;
    /** Location tiers: village kiosk, town street, city mall, capital flagship, global megastore. */
    public long[] franchisePrices = {150_000_000L, 750_000_000L, 4_000_000_000L, 25_000_000_000L, 150_000_000_000L};
    public long[] franchiseDailyIncome = {1_200_000L, 6_750_000L, 40_000_000L, 275_000_000L, 1_800_000_000L};
    /** Price policies: budget, fair, premium (income multiplier and daily volatility). */
    public double[] franchisePolicyIncome = {0.90, 1.00, 1.15};
    public double[] franchisePolicyVolatility = {0.05, 0.12, 0.25};
    /** Managers: trainee, veteran, star (income efficiency and daily wage as a share of the location price). */
    public double[] franchiseManagerEfficiency = {0.80, 1.00, 1.25};
    public double[] franchiseManagerWage = {0.0008, 0.002, 0.004};
    /** Hiring a manager costs this many days of their wage. */
    public int franchiseHireDays = 5;
    public int franchiseMaxLevel = 10;
    /** Income per level above 1 (0.25 = +25%). */
    public double franchiseLevelBonus = 0.25;
    /** Upgrade to level L+1 costs location price x this x L. */
    public double franchiseUpgradeCost = 0.35;
    /** A branch's till holds at most this many days of its income (it stops filling until collected). */
    public int franchiseTillDays = 14;
    /** Share of the invested money (price + upgrades) paid back when a branch is sold. */
    public double franchiseSellRefund = 0.40;

    // ---------------------------------------------------------------- buying out Don Cobbledome (item 2)
    public boolean buyoutEnabled = true;
    /** Pieces in order: corner shops, wholesale warehouse, distribution network, the Cobbledome, media empire, his title. */
    public long[] buyoutPrices = {5_000_000_000L, 40_000_000_000L, 250_000_000_000L, 1_500_000_000_000L, 8_000_000_000_000L, 40_000_000_000_000L};
    public double buyoutFranchiseBonus = 0.10;
    public double buyoutVendingBonus = 0.15;
    public double buyoutContractBonus = 0.20;
    public int buyoutContractSlots = 2;
    public double buyoutArrivalBonus = 0.05;
    public double buyoutMediaBonus = 0.10;
    public double buyoutTitleBonus = 0.10;
    /** Share of the money paid for the pieces counted in the Ranking capital. */
    public double buyoutAssetShare = 0.50;
    public boolean announceBuyout = true;

    // ---------------------------------------------------------------- village vending machines (item 3)
    public boolean vendingEnabled = true;
    public long vendingMachinePrice = 25_000_000L;
    public int vendingMaxMachines = 8;
    public boolean vendingRequireVillage = true;
    /** Without a village structure, this many villagers within 32 blocks also count as a village (0 = off). */
    public int vendingVillagersInstead = 3;
    /** Capacity levels 0-4 (packs; a sealed box takes 1 slot) and the price of levels 1-4. */
    public int[] vendingCapacity = {32, 64, 128, 256, 512};
    public long[] vendingCapacityCost = {10_000_000L, 50_000_000L, 250_000_000L, 1_000_000_000L};
    /** Security levels 0-4: chance per in-game day of a break-in, and the price of levels 1-4. */
    public double[] vendingTheftChance = {0.12, 0.07, 0.04, 0.02, 0.005};
    public long[] vendingSecurityCost = {8_000_000L, 40_000_000L, 200_000_000L, 800_000_000L};
    /** Looks levels 0-4: sales multiplier (and the machine's look), and the price of levels 1-4. */
    public double[] vendingLooksSales = {1.0, 1.3, 1.7, 2.2, 3.0};
    public long[] vendingLooksCost = {12_000_000L, 60_000_000L, 300_000_000L, 1_200_000_000L};
    /** Expected sales per real minute of a machine at looks 0 and markup 1.0 while its owner is away. */
    public double vendingSalesPerMinute = 3.0;
    /** A sealed booster box sells this many times less often than a pack. */
    public double vendingBoxRarity = 6.0;
    /** The owner counts as away when offline, in another dimension or farther than this (blocks). */
    public int vendingAwayDistance = 48;
    public double vendingMarkupMin = 1.0, vendingMarkupMax = 5.0, vendingMarkupDefault = 1.5;
    /** Sales multiplier at the maximum markup (linear from 1 at the minimum markup). */
    public double vendingDemandAtMax = 0.15;
    /** A break-in takes this share of the stock and of the uncollected earnings. */
    public double vendingTheftStockLoss = 0.20, vendingTheftCashLoss = 0.30;

    // ---------------------------------------------------------------- distribution contracts (item 4)
    public boolean contractsEnabled = true;
    public int contractSlots = 4;
    /** Offers of the day (from the Ranking's fictional shops, ranks 2-100). */
    public int contractOffers = 6;
    /** Signing fee, daily income and stock to keep, as shares of the partner's Ranking capital on the signing day. */
    public double contractFeeShare = 0.02, contractDailyShare = 0.001, contractStockShare = 0.0004;
    public long contractMinFee = 10_000_000L, contractMinDaily = 400_000L, contractMinStock = 250_000L;
    public int contractDays = 30;
    /** Days without enough stock before the partner cancels the contract. */
    public int contractMaxStrikes = 3;

    // ---------------------------------------------------------------- prestige (item 5)
    public boolean prestigeEnabled = true;
    public int prestigeMaxLevel = 10;
    /** Empire value needed for prestige 1, multiplied by prestigeGrowth for each next one. */
    public long prestigeRequirement = 5_000_000_000L;
    /** Fee for prestige 1, multiplied by prestigeGrowth for each next one. */
    public long prestigeFee = 1_000_000_000L;
    public double prestigeGrowth = 4.0;
    /** Share of the franchises' invested money paid out when the empire is sold. */
    public double prestigeSaleShare = 0.30;
    /** Permanent Empire income bonus per prestige level. */
    public double prestigeIncomeBonus = 0.10;
    public boolean announcePrestige = true;

    // ---------------------------------------------------------------- noble titles (item 39)
    public boolean noblesEnabled = true;
    /** Baron, Viscount, Count, Marquis, Duke, Archduke, Emperor of the TCG (bought in this order). */
    public long[] noblePrices = {1_000_000_000L, 5_000_000_000L, 25_000_000_000L, 120_000_000_000L, 600_000_000_000L,
            3_000_000_000_000L, 15_000_000_000_000L};
    public boolean announceNobles = true;

    // ---------------------------------------------------------------- trillionaire milestones (item 71)
    public boolean milestonesEnabled = true;
    public long[] milestoneCapitals = {1_000_000_000_000L, 10_000_000_000_000L, 100_000_000_000_000L};
    public boolean announceMilestones = true;
    public boolean milestoneFireworks = true;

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

    private void sanitize() {
        EmpireConfig def = new EmpireConfig();
        if (version < 1) version = 1; // version 0 = written before the field existed (none shipped; kept for the pattern)
        version = VERSION;
        maxCatchUpDays = Math.max(0, Math.min(60, maxCatchUpDays));
        franchiseMax = Math.max(0, Math.min(100, franchiseMax));
        franchisePrices = fixL(franchisePrices, def.franchisePrices);
        for (int i = 0; i < franchisePrices.length; i++) franchisePrices[i] = Math.max(1, franchisePrices[i]);
        franchiseDailyIncome = fixL(franchiseDailyIncome, def.franchiseDailyIncome);
        franchisePolicyIncome = fixD(franchisePolicyIncome, def.franchisePolicyIncome, 0, 10);
        franchisePolicyVolatility = fixD(franchisePolicyVolatility, def.franchisePolicyVolatility, 0, 0.9);
        franchiseManagerEfficiency = fixD(franchiseManagerEfficiency, def.franchiseManagerEfficiency, 0, 10);
        franchiseManagerWage = fixD(franchiseManagerWage, def.franchiseManagerWage, 0, 1);
        franchiseHireDays = Math.max(0, Math.min(365, franchiseHireDays));
        franchiseMaxLevel = Math.max(1, Math.min(50, franchiseMaxLevel));
        franchiseLevelBonus = d(franchiseLevelBonus, 0.25, 0, 10);
        franchiseUpgradeCost = d(franchiseUpgradeCost, 0.35, 0, 100);
        franchiseTillDays = Math.max(1, Math.min(365, franchiseTillDays));
        franchiseSellRefund = d(franchiseSellRefund, 0.40, 0, 1);

        buyoutPrices = fixL(buyoutPrices, def.buyoutPrices);
        for (int i = 0; i < buyoutPrices.length; i++) buyoutPrices[i] = Math.max(1, buyoutPrices[i]);
        buyoutFranchiseBonus = d(buyoutFranchiseBonus, 0.10, 0, 10);
        buyoutVendingBonus = d(buyoutVendingBonus, 0.15, 0, 10);
        buyoutContractBonus = d(buyoutContractBonus, 0.20, 0, 10);
        buyoutContractSlots = Math.max(0, Math.min(20, buyoutContractSlots));
        buyoutArrivalBonus = d(buyoutArrivalBonus, 0.05, 0, 1);
        buyoutMediaBonus = d(buyoutMediaBonus, 0.10, 0, 10);
        buyoutTitleBonus = d(buyoutTitleBonus, 0.10, 0, 10);
        buyoutAssetShare = d(buyoutAssetShare, 0.50, 0, 1);

        vendingMachinePrice = Math.max(1, Math.min(MAX, vendingMachinePrice));
        vendingMaxMachines = Math.max(0, Math.min(100, vendingMaxMachines));
        vendingVillagersInstead = Math.max(0, Math.min(50, vendingVillagersInstead));
        vendingCapacity = fixI(vendingCapacity, def.vendingCapacity, 1, 100_000);
        for (int i = 1; i < vendingCapacity.length; i++) vendingCapacity[i] = Math.max(vendingCapacity[i - 1], vendingCapacity[i]);
        vendingCapacityCost = fixL(vendingCapacityCost, def.vendingCapacityCost);
        vendingTheftChance = fixD(vendingTheftChance, def.vendingTheftChance, 0, 1);
        vendingSecurityCost = fixL(vendingSecurityCost, def.vendingSecurityCost);
        vendingLooksSales = fixD(vendingLooksSales, def.vendingLooksSales, 0, 100);
        vendingLooksCost = fixL(vendingLooksCost, def.vendingLooksCost);
        vendingSalesPerMinute = d(vendingSalesPerMinute, 3.0, 0, 1000);
        vendingBoxRarity = d(vendingBoxRarity, 6.0, 1, 1000);
        vendingAwayDistance = Math.max(0, Math.min(100_000, vendingAwayDistance));
        vendingMarkupMin = d(vendingMarkupMin, 1.0, 0.1, 100);
        vendingMarkupMax = d(vendingMarkupMax, 5.0, vendingMarkupMin, 100);
        vendingMarkupDefault = d(vendingMarkupDefault, 1.5, vendingMarkupMin, vendingMarkupMax);
        vendingDemandAtMax = d(vendingDemandAtMax, 0.15, 0, 10);
        vendingTheftStockLoss = d(vendingTheftStockLoss, 0.20, 0, 1);
        vendingTheftCashLoss = d(vendingTheftCashLoss, 0.30, 0, 1);

        contractSlots = Math.max(0, Math.min(50, contractSlots));
        contractOffers = Math.max(0, Math.min(20, contractOffers));
        contractFeeShare = d(contractFeeShare, 0.02, 0, 10);
        contractDailyShare = d(contractDailyShare, 0.001, 0, 1);
        contractStockShare = d(contractStockShare, 0.0004, 0, 10);
        contractMinFee = Math.max(0, Math.min(MAX, contractMinFee));
        contractMinDaily = Math.max(0, Math.min(MAX, contractMinDaily));
        contractMinStock = Math.max(0, Math.min(MAX, contractMinStock));
        contractDays = Math.max(1, Math.min(3650, contractDays));
        contractMaxStrikes = Math.max(1, Math.min(365, contractMaxStrikes));

        prestigeMaxLevel = Math.max(0, Math.min(100, prestigeMaxLevel));
        prestigeRequirement = Math.max(0, Math.min(MAX, prestigeRequirement));
        prestigeFee = Math.max(0, Math.min(MAX, prestigeFee));
        prestigeGrowth = d(prestigeGrowth, 4.0, 1, 100);
        prestigeSaleShare = d(prestigeSaleShare, 0.30, 0, 1);
        prestigeIncomeBonus = d(prestigeIncomeBonus, 0.10, 0, 10);

        noblePrices = fixL(noblePrices, def.noblePrices);
        for (int i = 0; i < noblePrices.length; i++) noblePrices[i] = Math.max(1, noblePrices[i]);
        milestoneCapitals = fixL(milestoneCapitals, def.milestoneCapitals);
        for (int i = 0; i < milestoneCapitals.length; i++) milestoneCapitals[i] = Math.max(1, milestoneCapitals[i]);
        writeHelp();
    }

    private void writeHelp() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("aplicar", "Edit this file and use /tcgshop reload (operator) or restart the server. Every amount is in CobbleDollars; a day is one in-game day (24000 ticks). "
                + "Unlock prices of these systems are in tcgshop-lategame.json (empireUnlockPrices).");
        h.put("version", "Schema version of this file (managed by the mod, do not edit).");
        h.put("dailyNotices", "true = online players get phone notices of the daily payouts: Franchises once per in-game day with what their branches earned, "
                + "Contracts on the days a contract paid or was not covered. Vending machines send no daily notice (only a message after a break-in, "
                + "which is always sent); their earnings are shown in the Empire app.");
        h.put("maxCatchUpDays", "In-game days that are paid at most when several passed at once (server stopped, /time set). Going back in time pays nothing.");
        h.put("franchisesEnabled", "false = the Franchises system is hidden from the Empire app (players who unlocked it keep it and their branches keep earning).");
        h.put("franchiseMax", "Most branches one player can own.");
        h.put("franchisePrices", "Price of a new branch per location tier: [village kiosk, town street shop, city mall store, capital flagship, global megastore].");
        h.put("franchiseDailyIncome", "Base income per in-game day of a level-1 branch per location tier (same order). Real income = base x manager efficiency x price policy "
                + "x (1 + franchiseLevelBonus x (level - 1)) x (1 +/- the policy's volatility, random each day) x the Empire income bonus (Don Cobbledome pieces, prestige), "
                + "minus the manager's wage. It goes to the branch's till; collect it from the Empire app.");
        h.put("franchisePolicyIncome", "Income multiplier of the price policies [budget, fair, premium].");
        h.put("franchisePolicyVolatility", "Daily random swing of the price policies [budget, fair, premium] (0.25 = income varies up to +/-25% each day).");
        h.put("franchiseManagerEfficiency", "Income multiplier of the managers [trainee, veteran, star].");
        h.put("franchiseManagerWage", "Daily wage of the managers [trainee, veteran, star] as a share of the branch's location price (0.002 = 0.2% per day). Paid from the branch's income every day (it can make a day negative: the till never goes below 0).");
        h.put("franchiseHireDays", "Changing a branch's manager costs this many days of the new manager's wage (paid from the wallet).");
        h.put("franchiseMaxLevel", "Highest branch level.");
        h.put("franchiseLevelBonus", "Extra income per level above 1 (0.25 = +25% per level).");
        h.put("franchiseUpgradeCost", "Upgrading a branch from level L to L+1 costs its location price x this x L.");
        h.put("franchiseTillDays", "A branch's till holds at most this many days of its location's base income x its level multiplier; above that the branch stops filling it until you collect.");
        h.put("franchiseSellRefund", "Share of the money invested in a branch (price + upgrades; hiring fees do not count) paid back when you sell it, together with its till.");
        h.put("buyoutEnabled", "false = the Buy out Don Cobbledome system is hidden from the Empire app (pieces already bought keep their bonuses).");
        h.put("buyoutPrices", "Price of each piece, bought in this order: [his corner shops, the wholesale warehouse, his distribution network, the Cobbledome, his media empire, his title].");
        h.put("buyoutFranchiseBonus", "Corner shops: permanent franchise income bonus (0.10 = +10%).");
        h.put("buyoutVendingBonus", "Wholesale warehouse: permanent vending machine sales bonus (more money per pack sold).");
        h.put("buyoutContractBonus", "Distribution network: permanent distribution contract income bonus...");
        h.put("buyoutContractSlots", "...and this many extra contract slots.");
        h.put("buyoutArrivalBonus", "The Cobbledome: extra customer arrival chance in every shop you own (0.05 = +5%).");
        h.put("buyoutMediaBonus", "Media empire: permanent bonus on ALL Empire income (franchises, vending machines, contracts).");
        h.put("buyoutTitleBonus", "His title (the last piece): another bonus on all Empire income, the noble title \"Don of the TCG\" and the #1 spot of the Ranking for good (above Don Cobbledome whatever your capital).");
        h.put("buyoutAssetShare", "Share of the money paid for the pieces that counts in your Ranking capital as assets.");
        h.put("announceBuyout", "true = every piece bought is announced to the whole server.");
        h.put("vendingEnabled", "false = the Vending machines system is hidden from the Empire app and new machines are not sold (placed ones keep working).");
        h.put("vendingMachinePrice", "Price of one vending machine (given as an item; place it in a village).");
        h.put("vendingMaxMachines", "Most machines one player can buy.");
        h.put("vendingRequireVillage", "true = a machine can only be placed inside a village (the area of a village structure) or next to vendingVillagersInstead villagers.");
        h.put("vendingVillagersInstead", "Without a village structure, this many villagers within 32 blocks also make a valid spot (0 = only real villages).");
        h.put("vendingCapacity", "Packs a machine holds per capacity level 0-4 (a sealed booster box takes one slot).");
        h.put("vendingCapacityCost", "Price of capacity levels 1-4.");
        h.put("vendingTheftChance", "Chance per in-game day of a break-in per security level 0-4.");
        h.put("vendingSecurityCost", "Price of security levels 1-4.");
        h.put("vendingLooksSales", "Sales multiplier per looks level 0-4 (each level also changes the machine's look: steel, painted, neon, chrome-gold, holo).");
        h.put("vendingLooksCost", "Price of looks levels 1-4.");
        h.put("vendingSalesPerMinute", "Expected sales per real minute of a machine with looks 0 at the minimum markup, only while its owner is away. "
                + "Multiplied by the looks and the demand of its markup. Checked once per minute (the chunk does not need to be loaded).");
        h.put("vendingBoxRarity", "A sealed booster box sells this many times less often than a pack.");
        h.put("vendingAwayDistance", "The owner counts as away when offline, in another dimension or farther than this many blocks from the machine.");
        h.put("vendingMarkupMin", "Lowest markup the owner can set (x the market price).");
        h.put("vendingMarkupMax", "Highest markup.");
        h.put("vendingMarkupDefault", "Markup of a new machine.");
        h.put("vendingDemandAtMax", "Sales multiplier at the highest markup (it goes down linearly from 1 at the lowest markup).");
        h.put("vendingTheftStockLoss", "Share of the stock a break-in takes.");
        h.put("vendingTheftCashLoss", "Share of the uncollected earnings a break-in takes.");
        h.put("contractsEnabled", "false = the Distribution contracts system is hidden from the Empire app (signed contracts keep running).");
        h.put("contractSlots", "Contracts one player can have at the same time (Don Cobbledome's distribution network adds buyoutContractSlots).");
        h.put("contractOffers", "Offers shown per in-game day (fictional shops of the Ranking, ranks 2-100, chosen from the world seed and the day).");
        h.put("contractFeeShare", "Signing fee as a share of the partner's Ranking capital on that day.");
        h.put("contractDailyShare", "Daily income as a share of the partner's capital (fixed when signed).");
        h.put("contractStockShare", "Display stock you must keep as a share of the partner's capital (fixed when signed). Your display stock = the market value of what is on the displays of your active shops, as last seen by the shops.");
        h.put("contractMinFee", "Lowest signing fee.");
        h.put("contractMinDaily", "Lowest daily income.");
        h.put("contractMinStock", "Lowest stock to keep.");
        h.put("contractDays", "Length of a contract in in-game days.");
        h.put("contractMaxStrikes", "Each day your display stock does not cover a contract (they are covered in signing order) it pays nothing and gets a strike; at this many strikes the partner cancels it.");
        h.put("prestigeEnabled", "false = the Prestige system is hidden from the Empire app (levels already reached keep their bonus).");
        h.put("prestigeMaxLevel", "Highest prestige level.");
        h.put("prestigeRequirement", "Empire value (money invested in your franchises: prices + upgrades, plus the signing fees of your running contracts) needed for prestige 1; x prestigeGrowth for each next level.");
        h.put("prestigeFee", "Fee of prestige 1, paid from the wallet after the sale; x prestigeGrowth for each next level.");
        h.put("prestigeGrowth", "Multiplier of the requirement and the fee per prestige level.");
        h.put("prestigeSaleShare", "Selling the empire: share of the money invested in your franchises paid to you; their tills are paid too. Franchises and contracts are gone; vending machines, Don Cobbledome pieces, noble titles and milestones stay.");
        h.put("prestigeIncomeBonus", "Permanent Empire income bonus per prestige level (franchises, vending machines, contracts).");
        h.put("announcePrestige", "true = every prestige is announced to the whole server.");
        h.put("noblesEnabled", "false = the Noble titles system is hidden from the Empire app (titles already bought are still shown).");
        h.put("noblePrices", "Price of each title, bought in this order: [Baron, Viscount, Count, Marquis, Duke, Archduke, Emperor of the TCG]. The chosen one is shown above your name.");
        h.put("announceNobles", "true = every title bought is announced to the whole server.");
        h.put("milestonesEnabled", "false = trillionaire milestones are not checked any more (reached ones keep their rewards).");
        h.put("milestoneCapitals", "Ranking capital of the three milestones [1T, 10T, 100T]. Reaching one (once per player): server announcement, fireworks, a trophy and a badge next to your name.");
        h.put("announceMilestones", "true = milestones are announced to the whole server.");
        h.put("milestoneFireworks", "true = fireworks are launched around the player when a milestone is reached.");
        _help = h;
    }

    public static void load() {
        EmpireConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, EmpireConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new EmpireConfig();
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
