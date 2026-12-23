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
 * 1.3 (C4b) config/tcgshop-staff.json: the money values and tunables of the late-game staff systems of the Empire app
 * (FEATURES_1_3.md items 46-50 and 54): the staff training academy, staff happiness, the general manager, the night
 * shift, delivery drones and the card expert (with the counterfeit sellers it catches). Their unlock prices stay in
 * config/tcgshop-lategame.json (empireUnlockPrices), like every Empire system.
 * <p>
 * {@link #version} is the schema version: a file without it (or older) is migrated by {@link #sanitize()} (missing values
 * keep their defaults, arrays of the wrong length are padded with the defaults / cut, nothing set is changed) and written
 * back with the current version. All amounts are CobbleDollars; one in-game day = 24000 ticks of game time.
 */
public class StaffConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-staff.json");
    public static final int VERSION = 1;
    public static final long MAX = LateGameConfig.MAX_PRICE;
    /** Academy levels (the arrays below have one value per level 1..LEVELS). */
    public static final int LEVELS = 5;

    public static StaffConfig INSTANCE = new StaffConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int version = VERSION;

    // ---------------------------------------------------------------- staff training academy (item 46)
    public boolean academyEnabled = true;
    /** Price of the course to reach level 1..5. */
    public long[] trainPrice = {50_000_000L, 200_000_000L, 750_000_000L, 2_500_000_000L, 8_000_000_000L};
    /** In-game days the course to level 1..5 takes. */
    public int[] trainDays = {1, 2, 3, 5, 7};
    /** Work speed + this share per level. */
    public double trainWorkPerLevel = 0.08;
    /** Courses that can run at the same time in one shop. */
    public int academySeats = 2;

    // ---------------------------------------------------------------- staff happiness (item 47)
    public boolean happinessEnabled = true;
    public long breakRoomPrice = 1_500_000_000L;
    /** Break room: work speed + this share, morale + this per paid day, raise requests this many days later, asked raises - this many points. */
    public double breakRoomWork = 0.05;
    public int breakRoomMorale = 3, breakRoomRaiseDays = 2, breakRoomRaiseCut = 1;
    /** Uniforms [smart, premium, designer]: price, work speed + share, raise requests days later, asked raises - points. */
    public long[] uniformPrice = {300_000_000L, 1_200_000_000L, 5_000_000_000L};
    public double[] uniformWork = {0.03, 0.06, 0.10};
    public int[] uniformRaiseDays = {1, 2, 3};
    public int[] uniformRaiseCut = {0, 1, 2};
    /** Bonus: price per employee, morale gained at once, work speed + share and how many days that lasts. */
    public long bonusPerStaff = 25_000_000L;
    public int bonusMorale = 30;
    public double bonusWork = 0.08;
    public int bonusDays = 3;

    // ---------------------------------------------------------------- general manager (item 48)
    public boolean managerEnabled = true;
    /** One-time hiring fee per shop (includes the first managerBlockDays days of salary). */
    public long managerHire = 10_000_000_000L;
    public long managerWage = 250_000_000L;
    public int managerBlockDays = 7, managerMaxDays = 60;
    /** Seconds between two rounds of restocking / repricing. */
    public int managerRoundSeconds = 20;
    /** Most items moved from the stockroom to the displays per round. */
    public int managerMovesPerRound = 24;
    /** Price policies the manager can use: markup over market in percent. */
    public int[] managerMarkups = {-10, 0, 10, 25, 50};
    /** Distance (blocks from the core) inside which an owner or partner counts as "in the shop". */
    public int managerAwayRange = 96;

    // ---------------------------------------------------------------- night shift (item 49)
    public boolean nightEnabled = true;
    public long nightLicence = 750_000_000L;
    /** Every night the shift runs: this per hired employee (cashiers, guards, janitors) ... */
    public long nightStaffWage = 15_000_000L;
    /** ... plus lighting: base + this per block of the shop's floor area (size x size). */
    public long nightLightBase = 20_000_000L;
    public long nightLightPerBlock = 20_000L;
    /** At night while the shift runs: customer arrivals x this; share of arrivals that are night owls. */
    public double nightArrivals = 1.35, nightOwlShare = 0.35;
    /** Night owls: extra products they look at and extra checkout tip chance. */
    public int nightOwlBrowses = 2;
    public double nightOwlTip = 0.12;

    // ---------------------------------------------------------------- delivery drones (item 50)
    public boolean dronesEnabled = true;
    public long droneHubPrice = 2_000_000_000L;
    public long dronePrice = 400_000_000L;
    public int maxDrones = 8;
    /** Range upgrade levels 1..4: price; ranges of levels 0..4 in blocks. */
    public long[] droneRangePrice = {500_000_000L, 1_500_000_000L, 4_000_000_000L, 10_000_000_000L};
    public int[] droneRange = {64, 128, 256, 512, 1024};
    /** Speed upgrade levels 1..4: price; speeds of levels 0..4 in blocks per second. */
    public long[] droneSpeedPrice = {500_000_000L, 1_500_000_000L, 4_000_000_000L, 10_000_000_000L};
    public double[] droneSpeed = {4, 6, 9, 13, 18};
    /** Seconds between two order checks per shop, and the order chance of one check (x (1 + droneOrderPerRange x range level)). */
    public int droneOrderSeconds = 30;
    public double droneOrderChance = 0.35, droneOrderPerRange = 0.2;
    /** Phone customers only order products priced at most this many times their market value. */
    public double droneMaxMarkup = 1.3;
    /** Delivery fee = price x droneFeePct x (distance / 64), at most price x droneFeeMax. */
    public double droneFeePct = 0.03, droneFeeMax = 0.5;

    // ---------------------------------------------------------------- card expert and counterfeit sellers (item 54)
    public boolean expertEnabled = true;
    public long expertHire = 1_500_000_000L;
    public long expertWage = 40_000_000L;
    public int expertBlockDays = 7, expertMaxDays = 60;
    /** Chance to see through a counterfeit seller in sight: base + this per academy level (at most 0.98). */
    public double expertDetect = 0.55, expertDetectPerLevel = 0.08;
    /** Sight range in blocks: base + this per academy level. */
    public int expertSight = 12, expertSightPerLevel = 2;
    public boolean counterfeitsEnabled = true;
    /** Only in shops whose owner reached the late game. */
    public boolean counterfeitLateGameOnly = true;
    /** 2.2.0: counterfeit sellers only visit owners who own a Netherite shop (replaces counterfeitLateGameOnly while true). */
    public boolean counterfeitNetheriteOnly = true;
    /** Share of card sellers who bring a counterfeit (only cards worth at least counterfeitMinValue). */
    public double counterfeitChance = 0.20;
    public long counterfeitMinValue = 25_000L;
    /** A counterfeiter's prices x this (never under the normal sell floor). */
    public double counterfeitPriceMult = 0.85;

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
        StaffConfig def = new StaffConfig();
        if (version < 1) version = 1; // version 0 = written before the field existed (none shipped; kept for the pattern)
        version = VERSION;
        trainPrice = fixL(trainPrice, def.trainPrice);
        trainDays = fixI(trainDays, def.trainDays, 1, 365);
        trainWorkPerLevel = d(trainWorkPerLevel, 0.08, 0, 1);
        academySeats = Math.max(1, Math.min(20, academySeats));

        breakRoomPrice = l(breakRoomPrice, 0);
        breakRoomWork = d(breakRoomWork, 0.05, 0, 2);
        breakRoomMorale = Math.max(0, Math.min(100, breakRoomMorale));
        breakRoomRaiseDays = Math.max(0, Math.min(60, breakRoomRaiseDays));
        breakRoomRaiseCut = Math.max(0, Math.min(50, breakRoomRaiseCut));
        uniformPrice = fixL(uniformPrice, def.uniformPrice);
        uniformWork = fixD(uniformWork, def.uniformWork, 0, 2);
        uniformRaiseDays = fixI(uniformRaiseDays, def.uniformRaiseDays, 0, 60);
        uniformRaiseCut = fixI(uniformRaiseCut, def.uniformRaiseCut, 0, 50);
        bonusPerStaff = l(bonusPerStaff, 0);
        bonusMorale = Math.max(0, Math.min(100, bonusMorale));
        bonusWork = d(bonusWork, 0.08, 0, 2);
        bonusDays = Math.max(1, Math.min(60, bonusDays));

        managerHire = l(managerHire, 0);
        managerWage = l(managerWage, 0);
        managerBlockDays = Math.max(1, Math.min(365, managerBlockDays));
        managerMaxDays = Math.max(managerBlockDays, Math.min(3650, managerMaxDays));
        managerRoundSeconds = Math.max(5, Math.min(600, managerRoundSeconds));
        managerMovesPerRound = Math.max(1, Math.min(512, managerMovesPerRound));
        if (managerMarkups == null || managerMarkups.length == 0) managerMarkups = def.managerMarkups.clone();
        if (managerMarkups.length > 8) managerMarkups = Arrays.copyOf(managerMarkups, 8);
        for (int i = 0; i < managerMarkups.length; i++) managerMarkups[i] = Math.max(-90, Math.min(500, managerMarkups[i]));
        managerAwayRange = Math.max(16, Math.min(512, managerAwayRange));

        nightLicence = l(nightLicence, 0);
        nightStaffWage = l(nightStaffWage, 0);
        nightLightBase = l(nightLightBase, 0);
        nightLightPerBlock = l(nightLightPerBlock, 0);
        nightArrivals = d(nightArrivals, 1.35, 0.1, 10);
        nightOwlShare = d(nightOwlShare, 0.35, 0, 1);
        nightOwlBrowses = Math.max(0, Math.min(10, nightOwlBrowses));
        nightOwlTip = d(nightOwlTip, 0.12, 0, 1);

        droneHubPrice = l(droneHubPrice, 0);
        dronePrice = l(dronePrice, 0);
        maxDrones = Math.max(1, Math.min(32, maxDrones));
        droneRangePrice = fixL(droneRangePrice, def.droneRangePrice);
        droneRange = fixI(droneRange, def.droneRange, 16, 100_000);
        droneSpeedPrice = fixL(droneSpeedPrice, def.droneSpeedPrice);
        droneSpeed = fixD(droneSpeed, def.droneSpeed, 0.5, 200);
        droneOrderSeconds = Math.max(5, Math.min(3600, droneOrderSeconds));
        droneOrderChance = d(droneOrderChance, 0.35, 0, 1);
        droneOrderPerRange = d(droneOrderPerRange, 0.2, 0, 5);
        droneMaxMarkup = d(droneMaxMarkup, 1.3, 0.1, 100);
        droneFeePct = d(droneFeePct, 0.03, 0, 10);
        droneFeeMax = d(droneFeeMax, 0.5, 0, 100);

        expertHire = l(expertHire, 0);
        expertWage = l(expertWage, 0);
        expertBlockDays = Math.max(1, Math.min(365, expertBlockDays));
        expertMaxDays = Math.max(expertBlockDays, Math.min(3650, expertMaxDays));
        expertDetect = d(expertDetect, 0.55, 0, 1);
        expertDetectPerLevel = d(expertDetectPerLevel, 0.08, 0, 1);
        expertSight = Math.max(2, Math.min(64, expertSight));
        expertSightPerLevel = Math.max(0, Math.min(16, expertSightPerLevel));
        counterfeitChance = d(counterfeitChance, 0.20, 0, 1);
        counterfeitMinValue = l(counterfeitMinValue, 1);
        counterfeitPriceMult = d(counterfeitPriceMult, 0.85, 0.1, 2);
        writeHelp();
    }

    private void writeHelp() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("aplicar", "Edit this file and use /tcgshop reload (operator) or restart the server. Every amount is in CobbleDollars; a day is one in-game day "
                + "(24000 ticks). Unlock prices of these systems are in tcgshop-lategame.json (empireUnlockPrices: academy, happiness, gmanager, nightshift, drones, "
                + "cardexpert). Everything bought here is per shop and only the shop's owner can buy it, from the Empire app.");
        h.put("version", "Schema version of this file (managed by the mod, do not edit).");
        h.put("academyEnabled", "false = the Staff academy is hidden from the Empire app, no new course starts and trained levels stop counting (they are kept).");
        h.put("trainPrice", "Price of the course that takes one employee (cashier, guard, janitor or card expert) to level 1, 2, 3, 4 and 5. Levels are per employee and "
                + "permanent while they work for you; an employee who is fired, quits or falls loses them.");
        h.put("trainDays", "In-game days each course takes (same order). The employee keeps working while studying; the new level counts when the course ends.");
        h.put("trainWorkPerLevel", "Work speed + this share per level (e.g. 0.08 = +8% per level, +40% at level 5): cashiers walk and ring up faster, guards chase faster, "
                + "janitors walk and clean faster. For a card expert each level adds expertDetectPerLevel and expertSightPerLevel instead.");
        h.put("academySeats", "Courses that can run at the same time in one shop.");
        h.put("happinessEnabled", "false = Staff happiness is hidden from the Empire app and its bonuses stop (what was bought is kept).");
        h.put("breakRoomPrice", "One-time price of a shop's staff break room.");
        h.put("breakRoomWork", "Break room: every employee of the shop works this share faster.");
        h.put("breakRoomMorale", "Break room: extra morale every paid day (on top of the normal daily recovery).");
        h.put("breakRoomRaiseDays", "Break room: every raise request comes this many days later.");
        h.put("breakRoomRaiseCut", "Break room: every raise request is this many percentage points smaller (never below 1%).");
        h.put("uniformPrice", "Uniforms [smart, premium, designer]: one-time price. A better set replaces the one the shop has (no refund).");
        h.put("uniformWork", "Work speed + this share with each set.");
        h.put("uniformRaiseDays", "Raise requests come this many days later with each set.");
        h.put("uniformRaiseCut", "Raise requests are this many percentage points smaller with each set.");
        h.put("bonusPerStaff", "A cash bonus for the whole staff of a shop costs this per employee (cashiers, guards, janitors).");
        h.put("bonusMorale", "Morale every employee gains at once from a bonus (0-100).");
        h.put("bonusWork", "Work speed + this share for bonusDays in-game days after a bonus (a new bonus restarts the period, it does not stack).");
        h.put("bonusDays", "See bonusWork.");
        h.put("managerEnabled", "false = the General manager is hidden from the Empire app and stops working (paid days are kept).");
        h.put("managerHire", "One-time hiring fee per shop; it includes the first managerBlockDays days of salary.");
        h.put("managerWage", "Daily salary, paid in advance from the Empire app, managerBlockDays days at a time, up to managerMaxDays ahead.");
        h.put("managerBlockDays", "Days of salary bought with one click.");
        h.put("managerMaxDays", "Most days of salary that can be paid in advance.");
        h.put("managerRoundSeconds", "The manager works only while the shop is open, its area is loaded and neither you nor a partner is within managerAwayRange blocks of the "
                + "core. Then: customers keep coming as if you were there (hagglers, sellers and collectors who want a deal shop like normal customers, since the manager "
                + "does not haggle), the manager takes payments at the register like a cashier (day and night), and every managerRoundSeconds seconds restocks and reprices.");
        h.put("managerMovesPerRound", "Restocking: the manager moves up to this many items per round from the chests, barrels and shulker boxes inside the shop to the displays: "
                + "it tops up slots of the same product and refills slots it saw holding a product that has sold out (and, if you turn it on in the app, fills other "
                + "empty slots with the most valuable card, pack or box of the stockroom). What a slot held is remembered from the manager's own rounds, not across restarts.");
        h.put("managerMarkups", "Price policies to choose from in the Empire app: each display price = market x (1 + markup / 100). A price within 1% of that is left alone. "
                + "Policy 'Off' leaves your prices as they are.");
        h.put("managerAwayRange", "See managerRoundSeconds.");
        h.put("nightEnabled", "false = the Night shift is hidden from the Empire app and no night shift runs.");
        h.put("nightLicence", "One-time price of a shop's night-shift licence.");
        h.put("nightStaffWage", "Each night the shift is on, at dusk (from day time 12000) the shop's till pays this per hired employee (cashiers, guards, janitors) plus the lighting. Without enough "
                + "money in the till that night's shift does not run.");
        h.put("nightLightBase", "Lighting cost of one night: base + nightLightPerBlock per block of the shop's floor area (size x size).");
        h.put("nightLightPerBlock", "See nightLightBase.");
        h.put("nightArrivals", "While the night shift runs (dusk to dawn): cashiers keep working, customer arrivals x this, and nightOwlShare of the arrivals are night owls.");
        h.put("nightOwlShare", "See nightArrivals.");
        h.put("nightOwlBrowses", "Night owls look at this many more products ...");
        h.put("nightOwlTip", "... and get + this checkout tip chance.");
        h.put("dronesEnabled", "false = Delivery drones are hidden from the Empire app and no phone order is taken (orders in flight still finish).");
        h.put("droneHubPrice", "One-time price of a shop's drone hub; it comes with the first drone.");
        h.put("dronePrice", "Price of each drone; each drone carries one order at a time. At most maxDrones per shop.");
        h.put("maxDrones", "See dronePrice.");
        h.put("droneRangePrice", "Range upgrades 1-4: price.");
        h.put("droneRange", "Delivery range of range levels 0-4 (blocks): customers live 16 blocks up to this far away. A longer range brings more orders and bigger delivery fees.");
        h.put("droneSpeedPrice", "Speed upgrades 1-4: price.");
        h.put("droneSpeed", "Flying speed of speed levels 0-4 (blocks per second). A trip there and back takes 2 x distance / speed; a drone is free again when it is back.");
        h.put("droneOrderSeconds", "Every droneOrderSeconds seconds a shop that is open, loaded and has a free drone gets a phone order with chance droneOrderChance x (1 + "
                + "droneOrderPerRange x range level). The customer orders one product from your displays (it is taken off the display at once); you are paid the display "
                + "price plus the delivery fee into the till when the drone arrives.");
        h.put("droneOrderChance", "See droneOrderSeconds.");
        h.put("droneOrderPerRange", "See droneOrderSeconds.");
        h.put("droneMaxMarkup", "Phone customers only order products whose display price is at most this many times their market value.");
        h.put("droneFeePct", "Delivery fee = price x droneFeePct x (distance / 64), at most price x droneFeeMax.");
        h.put("droneFeeMax", "See droneFeePct.");
        h.put("expertEnabled", "false = the Card expert is hidden from the Empire app and stops working (paid days are kept).");
        h.put("expertHire", "One-time hiring fee per shop; it includes the first expertBlockDays days of wages.");
        h.put("expertWage", "Daily wage, paid in advance from the Empire app, expertBlockDays days at a time, up to expertMaxDays ahead.");
        h.put("expertBlockDays", "Days of wages bought with one click.");
        h.put("expertMaxDays", "Most days of wages that can be paid in advance.");
        h.put("expertDetect", "The card expert patrols the shop like a guard. A counterfeit seller who comes within its sight is checked once: with chance expertDetect + "
                + "expertDetectPerLevel x its academy level (at most 98%) it is caught and thrown out before you can buy the fake.");
        h.put("expertDetectPerLevel", "See expertDetect.");
        h.put("expertSight", "Sight range of the card expert (blocks) + expertSightPerLevel per academy level; it also needs a clear line of sight.");
        h.put("expertSightPerLevel", "See expertSight.");
        h.put("counterfeitsEnabled", "false = no customer ever brings a counterfeit card.");
        h.put("counterfeitLateGameOnly", "true = counterfeit sellers only visit shops whose owner reached the late game. Ignored while "
                + "counterfeitNetheriteOnly is true.");
        h.put("counterfeitNetheriteOnly", "2.2.0: true (default) = counterfeit sellers only visit the shops of owners who own at least one Netherite "
                + "shop (any dimension); this replaces counterfeitLateGameOnly as the only gate (the late-game rule is not checked then). Upgrading "
                + "to Netherite warns first and needs a second confirm (status window button, or a second right-click with a Netherite core within "
                + "10 seconds). false = the old counterfeitLateGameOnly rule applies.");
        h.put("counterfeitChance", "Share of customers selling you one ungraded card worth at least counterfeitMinValue whose card is a fake. Nothing shows it in the deal; once "
                + "bought, the card is marked Counterfeit, is worth 1 CobbleDollar and is refused for grading.");
        h.put("counterfeitMinValue", "See counterfeitChance.");
        h.put("counterfeitPriceMult", "A counterfeiter's asking price and lowest price x this (a bargain that is too good to be true), never under the normal sell floor.");
        _help = h;
    }

    public static void load() {
        StaffConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, StaffConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new StaffConfig();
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
