package dev.tcgshop.lategame.park;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.LateGameConfig;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 1.3 (C7) config/tcgshop-park.json: every money value and tuning number of the theme park (FEATURES_1_3.md item 67).
 * The building licence itself is the Empire system "themepark": its price (default 100,000,000) is in
 * config/tcgshop-lategame.json empireUnlockPrices, like every Empire system.
 * <p>
 * Arrays of the structures follow {@link ParkKind} order ({@link #STRUCTS}); arrays of the rides only {@link #RIDES},
 * of the stands {@link #STANDS}, of the decorations {@link #DECOR}. Upgrade tracks: [capacity, theming, maintenance,
 * lights]; park upgrades {@link #PARK_UPGRADES}; festivals {@link #FESTIVALS}. {@link #version} is the schema version:
 * missing values keep their defaults, arrays of the wrong length are padded with the defaults / cut (so a version 1
 * file, written before C7 part 2, gets the new structures' defaults appended), and the file is written back. Amounts
 * are CobbleDollars; one in-game hour = 1000 ticks, one in-game day = 24000 ticks.
 */
public class ParkConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-park.json");
    public static final int VERSION = 2;

    static final String STRUCTS = "[gate, card slide, roller coaster, Ferris wheel, carousel, food stand, souvenir shop, god-pack drop tower, grading-house haunted ride, "
            + "holo river log flume, holo arcade hall, grand food court, gift emporium, grand hotel, holo card fountain, champion's trophy statue, topiary garden, "
            + "Thrill Peaks spire, Grader's Hollow gate, Splash Lagoon lighthouse, Collector's Row clock tower]";
    static final String RIDES = "[card slide, roller coaster, Ferris wheel, carousel, drop tower, haunted ride, log flume, arcade hall]";
    static final String STANDS = "[food stand, souvenir shop, food court, gift emporium, hotel]";
    static final String DECOR = "[fountain, trophy statue, topiary garden, Thrill Peaks spire, Grader's Hollow gate, Splash Lagoon lighthouse, Collector's Row clock tower]";
    static final String PARK_UPGRADES = "[marketing, monorail, fast pass, night shows, resort wing, mega-park status]";
    static final String FESTIVALS = "[Holo Night Festival, Spooky Grading Fest, Summer Splash, God Pack Week, Grand Champion Parade]";
    public static final int PARK_UPGRADE_COUNT = 6, MARKETING = 0, MONORAIL = 1, FASTPASS = 2, SHOWS = 3, RESORT = 4, MEGAPARK = 5;
    public static final int EVENT_RAIN = 0, EVENT_HEAT = 1, EVENT_VIRAL = 2, EVENT_INSPECTION = 3;
    public static final long MAX = LateGameConfig.MAX_PRICE;

    public static ParkConfig INSTANCE = new ParkConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int version = VERSION;

    public boolean enabled = true;

    // ---------------------------------------------------------------- park zone
    /** Side of the square park zone at each size level (the first one comes with the zone). */
    public int[] zoneSides = {64, 96, 128, 192, 256};
    /** Price of each size level (index 0 = creating the zone). */
    public long[] zonePrices = {0L, 50_000_000L, 200_000_000L, 750_000_000L, 2_500_000_000L};
    /** Seconds the zone border is shown after creating / growing it or pressing "Show border". */
    public int borderSeconds = 30;

    // ---------------------------------------------------------------- structures (ParkKind order)
    /** Price of each structure item [gate, slide, coaster, wheel, carousel, food, souvenir]. */
    public long[] structurePrices = {75_000_000L, 300_000_000L, 4_000_000_000L, 1_500_000_000L, 600_000_000L, 25_000_000L, 40_000_000L,
            12_000_000_000L, 8_000_000_000L, 25_000_000_000L, 3_000_000_000L, 2_000_000_000L, 3_000_000_000L, 60_000_000_000L,
            2_000_000_000L, 10_000_000_000L, 750_000_000L, 5_000_000_000L, 5_000_000_000L, 5_000_000_000L, 5_000_000_000L};
    /** Upkeep a day of each placed structure, as a share of its price. */
    public double upkeepShare = 0.004;
    /** Most placed structures of each kind per park (the gate is always 1). */
    public int[] maxPerKind = {1, 3, 2, 2, 3, 6, 6, 2, 2, 2, 3, 3, 3, 2, 4, 2, 6, 1, 1, 1, 1};
    /** Extra visitors each placed structure draws (share; rides only while running). */
    public double[] visitorDraw = {0, 0, 0, 0, 0, 0, 0, 0.30, 0.25, 0.35, 0.15, 0.10, 0.08, 0.40, 0.05, 0.10, 0.03, 0.10, 0.10, 0.10, 0.10};
    /** Price per design block that was missing when a structure was taken down, paid when it is placed again. */
    public long rebuildBlockPrice = 250_000L;
    /** Bundles of paths and lamps: price and count. */
    public long pathBundlePrice = 2_000_000L;
    public int pathBundleCount = 64;
    public long lampBundlePrice = 8_000_000L;
    public int lampBundleCount = 8;

    // ---------------------------------------------------------------- rides (RIDES order)
    /** Riders per cycle at capacity level 0. */
    public int[] rideCapacity = {8, 24, 32, 16, 16, 24, 24, 40};
    /** Real seconds of one ride cycle (also the animation's pace). */
    public int[] rideCycleSeconds = {30, 60, 90, 45, 40, 60, 60, 60};
    /** Default ticket price of each ride (the owner can set 0.25x to 4x of it). */
    public long[] rideTicket = {150_000L, 400_000L, 250_000L, 150_000L, 2_500_000L, 1_500_000L, 3_000_000L, 500_000L};
    /** Appeal of each ride (0-100): the base of its popularity. */
    public int[] rideAppeal = {55, 95, 80, 65, 98, 85, 90, 70};
    /** Condition lost per ride cycle (0-100 scale) at maintenance level 0. */
    public double[] rideWear = {0.25, 0.45, 0.30, 0.25, 0.50, 0.30, 0.35, 0.20};
    /** Chance per cycle that a ride breaks down at condition 100; it grows to x4 at condition 0. */
    public double breakChance = 0.004;

    // ---------------------------------------------------------------- upgrades [capacity, theming, maintenance, lights]
    public int upgradeMaxLevel = 5;
    /** Upgrade from level L to L + 1 costs the structure's price x upgradeCost[track] x (L + 1). */
    public double[] upgradeCost = {0.30, 0.20, 0.15, 0.10};
    /** Per level: capacity +x riders per cycle (share), popularity +x (share), wear -x (share), night popularity +x (share). */
    public double[] upgradeEffect = {0.20, 0.08, 0.12, 0.10};

    // ---------------------------------------------------------------- stands (STANDS order)
    /** Default sale price of each stand type (the owner can set 0.25x to 4x); the hotel's is one night. */
    public long[] standPrice = {40_000L, 120_000L, 150_000L, 600_000L, 10_000_000L};
    /** Share of visitors that buy at each stand type (at the default price, the park has one). */
    public double[] standBuyShare = {0.65, 0.35, 0.35, 0.25, 0.08};
    /** Customers one stand can serve per in-game hour (hotel: guests checking in per hour). */
    public int[] standPerHour = {60, 40, 120, 80, 10};

    // ---------------------------------------------------------------- decorations and themed zones (DECOR order)
    /** Stars each decoration / landmark adds to the rating (all of them together at most decorRatingCap). */
    public double[] decorRating = {0.15, 0.25, 0.10, 0.20, 0.20, 0.20, 0.20};
    public double decorRatingCap = 0.6;
    /** Themed zones [Thrill Peaks, Grader's Hollow, Splash Lagoon, Collector's Row]: most levels and the price of each level. */
    public int themeMaxLevel = 3;
    public long[] themePrices = {5_000_000_000L, 25_000_000_000L, 125_000_000_000L};
    /** Per theme level: popularity of that zone's rides and buy share of its stands +x (share). */
    public double themeEffect = 0.12;

    // ---------------------------------------------------------------- park upgrades (PARK_UPGRADES order)
    public int parkUpgradeMax = 5;
    /** Level L + 1 of a park upgrade costs parkUpgradeBase x parkUpgradeGrowth ^ L. */
    public long[] parkUpgradeBase = {1_000_000_000L, 5_000_000_000L, 1_000_000_000L, 2_000_000_000L, 10_000_000_000L, 100_000_000_000L};
    public double[] parkUpgradeGrowth = {4, 3, 3, 3, 3, 4};
    /** Per level: visitors +x, visitors +x, ride ticket income +x, night factor +x, hotel rooms +x, all income +x (shares). */
    public double[] parkUpgradeEffect = {0.15, 0.20, 0.10, 0.08, 0.50, 0.40};
    /** Night shows: stars per level. */
    public double showsRating = 0.1;

    // ---------------------------------------------------------------- festivals (FESTIVALS order)
    public long[] festivalPrices = {150_000_000L, 1_000_000_000L, 4_000_000_000L, 30_000_000_000L, 250_000_000_000L};
    /** In-game hours each festival lasts. */
    public int[] festivalHours = {12, 24, 24, 72, 48};
    /** Visitors x and spending (ride tickets, stands) x while it runs. */
    public double[] festivalVisitors = {1.3, 1.3, 1.35, 1.6, 2.0};
    public double[] festivalSpend = {1.1, 1.15, 1.2, 1.3, 1.5};
    /** Themed zone whose rides get festivalThemeMult popularity and stands buy share (-1 = none). */
    public int[] festivalTheme = {-1, 1, 2, 0, 3};
    public double[] festivalThemeMult = {1.0, 1.6, 1.6, 1.5, 1.5};
    /** In-game hours after a festival before the next one can start. */
    public int festivalCooldownHours = 24;

    // ---------------------------------------------------------------- random park events
    public boolean randomEvents = true;
    /** Average random events per in-game day (rain, heatwave, viral post, safety inspection). */
    public double eventChancePerDay = 0.75;
    /** In-game hours of [rain, heatwave, viral post, passed inspection]. */
    public int[] eventHours = {3, 6, 8, 24};
    public double rainVisitors = 0.5;
    public double heatwaveMult = 1.5;
    public double viralVisitors = 1.5;
    public double inspectionMinCondition = 50;
    public double inspectionFineShare = 0.002;
    public double inspectionPassVisitors = 1.1;

    // ---------------------------------------------------------------- visitors
    /** Visitors per in-game hour per star of rating (5 stars = x5). */
    public double visitorsPerStarHour = 9.0;
    /** Default entry ticket and the entry price the visitors call fair at 5 stars (half of it at 0 stars). */
    public long entryTicket = 100_000L;
    public long entryFair = 150_000L;
    /** Rides one visitor wants to take on average. */
    public double ridesPerVisitor = 2.4;
    /** Night (in-game 19:00-05:00) visitor multiplier without lamps; enough lamps (lampTarget) raise it to nightLitMult. */
    public double nightMult = 0.35;
    public double nightLitMult = 0.85;
    /** Paths and lamps that give the full rating bonus. */
    public int pathTarget = 300;
    public int lampTarget = 40;
    /** While the owner is offline the park runs at this share (visitors and costs). 0 = closed while offline. */
    public double offlineShare = 0.5;
    /** Most tourists walking around at once (only while a player is near the park). */
    public int maxTourists = 24;
    /** A player within this many blocks of the park centre makes the tourists and staff appear. */
    public int crowdRange = 160;

    // ---------------------------------------------------------------- staff
    /** Ride operator: hiring fee and daily wage (every ride needs one to run). */
    public long operatorHire = 5_000_000L;
    public long operatorWage = 2_500_000L;
    /** Mechanics: hiring fee, daily wage, most per park, in-game hours to repair a breakdown. */
    public long mechanicHire = 10_000_000L;
    public long mechanicWage = 4_000_000L;
    public int maxMechanics = 6;
    public double repairHours = 2.0;
    /** Mascot entertainers: hiring fee, daily wage, most per park, rating bonus each. */
    public long mascotHire = 15_000_000L;
    public long mascotWage = 3_000_000L;
    public int maxMascots = 4;
    public double mascotRating = 0.12;
    /** Parts of a mechanic's repair / of a manual repair (share of the ride's price); a manual repair is instant. */
    public double repairPartsShare = 0.002;
    public double manualRepairShare = 0.006;
    /** A full service (condition back to 100) costs the ride's price x serviceShare x the condition missing / 100. */
    public double serviceShare = 0.01;

    // ---------------------------------------------------------------- misc
    /** The park counts in the Ranking capital as this share of the money put into it (items, zone, upgrades) + its till. */
    public double assetShare = 0.5;
    /** The till may go this far below zero (unpaid costs) before the park closes until you deposit money. */
    public long tillFloor = 0L;
    /** Daily summary in the phone. */
    public boolean dailyNotices = true;

    public static int kinds() {
        return ParkKind.values().length;
    }

    // ---------------------------------------------------------------- sanitize

    private static long[] fixL(long[] v, long[] def) {
        long[] o = def.clone();
        if (v != null) for (int k = 0; k < Math.min(v.length, o.length); k++) o[k] = Math.max(0, Math.min(MAX, v[k]));
        return o;
    }

    private static int[] fixI(int[] v, int[] def, int min, int max) {
        int[] o = def.clone();
        if (v != null) for (int k = 0; k < Math.min(v.length, o.length); k++) o[k] = Math.max(min, Math.min(max, v[k]));
        return o;
    }

    private static double[] fixD(double[] v, double[] def, double min, double max) {
        double[] o = def.clone();
        if (v != null) for (int k = 0; k < Math.min(v.length, o.length); k++) o[k] = Double.isNaN(v[k]) ? def[k] : Math.max(min, Math.min(max, v[k]));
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
        ParkConfig def = new ParkConfig();
        if (version < 1) version = 1; // version 0 = written before the field existed (none shipped; kept for the pattern)
        // version 1 -> 2 (C7 part 2): the structure / ride / stand arrays got the new structures' entries appended; the
        // fix* helpers below pad shorter arrays with the defaults, so the values the owner already edited are kept
        version = VERSION;
        zoneSides = fixI(zoneSides, def.zoneSides, 32, 512);
        for (int k = 1; k < zoneSides.length; k++) zoneSides[k] = Math.max(zoneSides[k], zoneSides[k - 1]);
        zonePrices = fixL(zonePrices, def.zonePrices);
        borderSeconds = i(borderSeconds, 1, 600);
        structurePrices = fixL(structurePrices, def.structurePrices);
        upkeepShare = d(upkeepShare, def.upkeepShare, 0, 1);
        maxPerKind = fixI(maxPerKind, def.maxPerKind, 0, 64);
        maxPerKind[0] = Math.min(1, maxPerKind[0]);
        for (ParkKind k : ParkKind.values()) if (k.landmark >= 0) maxPerKind[k.ordinal()] = Math.min(1, maxPerKind[k.ordinal()]);
        visitorDraw = fixD(visitorDraw, def.visitorDraw, 0, 10);
        decorRating = fixD(decorRating, def.decorRating, 0, 5);
        decorRatingCap = d(decorRatingCap, def.decorRatingCap, 0, 5);
        themeMaxLevel = i(themeMaxLevel, 0, 3);
        themePrices = fixL(themePrices, def.themePrices);
        themeEffect = d(themeEffect, def.themeEffect, 0, 2);
        parkUpgradeMax = i(parkUpgradeMax, 0, 10);
        parkUpgradeBase = fixL(parkUpgradeBase, def.parkUpgradeBase);
        parkUpgradeGrowth = fixD(parkUpgradeGrowth, def.parkUpgradeGrowth, 1, 100);
        parkUpgradeEffect = fixD(parkUpgradeEffect, def.parkUpgradeEffect, 0, 10);
        showsRating = d(showsRating, def.showsRating, 0, 1);
        festivalPrices = fixL(festivalPrices, def.festivalPrices);
        festivalHours = fixI(festivalHours, def.festivalHours, 1, 24 * 30);
        festivalVisitors = fixD(festivalVisitors, def.festivalVisitors, 0, 20);
        festivalSpend = fixD(festivalSpend, def.festivalSpend, 0, 20);
        festivalTheme = fixI(festivalTheme, def.festivalTheme, -1, ParkKind.THEMES.length - 1);
        festivalThemeMult = fixD(festivalThemeMult, def.festivalThemeMult, 0, 20);
        festivalCooldownHours = i(festivalCooldownHours, 0, 24 * 30);
        eventChancePerDay = d(eventChancePerDay, def.eventChancePerDay, 0, 24);
        eventHours = fixI(eventHours, def.eventHours, 1, 24 * 30);
        rainVisitors = d(rainVisitors, def.rainVisitors, 0, 1);
        heatwaveMult = d(heatwaveMult, def.heatwaveMult, 1, 10);
        viralVisitors = d(viralVisitors, def.viralVisitors, 1, 10);
        inspectionMinCondition = d(inspectionMinCondition, def.inspectionMinCondition, 0, 100);
        inspectionFineShare = d(inspectionFineShare, def.inspectionFineShare, 0, 1);
        inspectionPassVisitors = d(inspectionPassVisitors, def.inspectionPassVisitors, 1, 10);
        rebuildBlockPrice = l(rebuildBlockPrice, 0);
        pathBundlePrice = l(pathBundlePrice, 0);
        pathBundleCount = i(pathBundleCount, 1, 64);
        lampBundlePrice = l(lampBundlePrice, 0);
        lampBundleCount = i(lampBundleCount, 1, 64);
        rideCapacity = fixI(rideCapacity, def.rideCapacity, 1, 1000);
        rideCycleSeconds = fixI(rideCycleSeconds, def.rideCycleSeconds, 5, 3600);
        rideTicket = fixL(rideTicket, def.rideTicket);
        rideAppeal = fixI(rideAppeal, def.rideAppeal, 1, 100);
        rideWear = fixD(rideWear, def.rideWear, 0, 100);
        breakChance = d(breakChance, def.breakChance, 0, 0.25);
        upgradeMaxLevel = i(upgradeMaxLevel, 0, 10);
        upgradeCost = fixD(upgradeCost, def.upgradeCost, 0, 100);
        upgradeEffect = fixD(upgradeEffect, def.upgradeEffect, 0, 1);
        upgradeEffect[2] = Math.min(upgradeEffect[2], 0.9 / Math.max(1, upgradeMaxLevel)); // wear never reaches 0
        standPrice = fixL(standPrice, def.standPrice);
        standBuyShare = fixD(standBuyShare, def.standBuyShare, 0, 1);
        standPerHour = fixI(standPerHour, def.standPerHour, 1, 100_000);
        visitorsPerStarHour = d(visitorsPerStarHour, def.visitorsPerStarHour, 0, 10_000);
        entryTicket = l(entryTicket, 0);
        entryFair = l(entryFair, 1);
        ridesPerVisitor = d(ridesPerVisitor, def.ridesPerVisitor, 0, 50);
        nightMult = d(nightMult, def.nightMult, 0, 2);
        nightLitMult = d(nightLitMult, def.nightLitMult, 0, 2);
        pathTarget = i(pathTarget, 1, 100_000);
        lampTarget = i(lampTarget, 1, 100_000);
        offlineShare = d(offlineShare, def.offlineShare, 0, 1);
        maxTourists = i(maxTourists, 0, 200);
        crowdRange = i(crowdRange, 32, 512);
        operatorHire = l(operatorHire, 0);
        operatorWage = l(operatorWage, 0);
        mechanicHire = l(mechanicHire, 0);
        mechanicWage = l(mechanicWage, 0);
        maxMechanics = i(maxMechanics, 0, 64);
        repairHours = d(repairHours, def.repairHours, 0.05, 240);
        mascotHire = l(mascotHire, 0);
        mascotWage = l(mascotWage, 0);
        maxMascots = i(maxMascots, 0, 32);
        mascotRating = d(mascotRating, def.mascotRating, 0, 1);
        repairPartsShare = d(repairPartsShare, def.repairPartsShare, 0, 1);
        manualRepairShare = d(manualRepairShare, def.manualRepairShare, 0, 1);
        serviceShare = d(serviceShare, def.serviceShare, 0, 1);
        assetShare = d(assetShare, def.assetShare, 0, 1);
        tillFloor = Math.max(-MAX, Math.min(0, tillFloor));
        writeHelp();
    }

    private void writeHelp() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("aplicar", "Edit this file and use /tcgshop reload (operator) or restart the server. The park building licence is the Empire system \"themepark\": "
                + "its price is in tcgshop-lategame.json (empireUnlockPrices.themepark, default 100,000,000). Without the licence a player has no park: "
                + "no park items in the Park app, park blocks cannot be placed or used, no tourists and no park costs. Partners of your shops do not share it.");
        h.put("version", "Schema version of this file (managed by the mod, do not edit).");
        h.put("enabled", "false = the theme park is hidden from the Empire app, no licences are sold, parks stop (no visitors, income or costs) and park items cannot be placed.");
        h.put("zoneSides", "Side in blocks of the square park zone at each size level. The zone is created from the Park app, centred on you, in any dimension, away from shops and other parks; "
                + "it can be moved only while nothing is built in it. Growing it keeps its centre.");
        h.put("zonePrices", "Price of each size level: index 0 = creating the zone (it comes with the licence when 0), the next ones = growing to that size.");
        h.put("borderSeconds", "Seconds the zone border is shown with particles after creating or growing it, or after \"Show border\".");
        h.put("structurePrices", "Price of each park item " + STRUCTS + ", "
                + "bought from the Park app into your inventory. Placing one builds the whole structure in front of you (it must fit inside your park, on free ground: "
                + "grass, dirt, sand, stone, leaves and plants are cleared; anything else blocks it). Breaking its ticket booth (the block you placed) takes the structure "
                + "down and gives the item back with its upgrades and condition. The blocks of a built structure cannot be broken by anyone in survival (the owner included); "
                + "the booths, paths and lamps of a park only by its owner. Other blocks inside a park zone are not protected.");
        h.put("upkeepShare", "Daily upkeep of every placed structure = its price x upkeepShare, paid from the park till.");
        h.put("maxPerKind", "Most placed structures of each kind in one park (same order as structurePrices; the gate and each themed-zone landmark are always at most 1).");
        h.put("visitorDraw", "Extra visitors each placed structure draws (same order as structurePrices, a share: 0.30 = +30%). The park's draw = 1 + the sum of every "
                + "placed structure's visitorDraw (rides only while they run); it multiplies the visitors per hour (see visitorsPerStarHour).");
        h.put("rebuildBlockPrice", "Design blocks missing when a structure is taken down (blown up, pushed away by a piston...) are written on the item it drops; "
                + "placing it again rebuilds them for rebuildBlockPrice each, from the wallet (the item cannot be placed without that money). 0 = free.");
        h.put("pathBundlePrice", "Park paths are sold in bundles of pathBundleCount for pathBundlePrice. Paths and lamps count only inside your own park.");
        h.put("pathBundleCount", "See pathBundlePrice.");
        h.put("lampBundlePrice", "Park lamps (two blocks tall, light 15) are sold in bundles of lampBundleCount for lampBundlePrice.");
        h.put("lampBundleCount", "See lampBundlePrice.");
        h.put("rideCapacity", "Riders per cycle of each ride " + RIDES + " at capacity level 0 (+upgradeEffect[0] per capacity level).");
        h.put("rideCycleSeconds", "Real seconds of one cycle of each ride. A ride's riders per in-game hour = capacity x 50 / rideCycleSeconds (one in-game hour = 50 real seconds).");
        h.put("rideTicket", "Default ticket price of each ride. In the app you can set each ride's ticket from 0.25x to 4x of it; above 1x fewer visitors ride it, below 1x more: its ticket factor 1 / price ratio^0.5 (between 0.5 and 2) multiplies "
                + "both its popularity (its share of the visitors' rides) and the riders who want it.");
        h.put("rideAppeal", "Base popularity of each ride (0-100). Popularity = appeal x (1 + theming level x upgradeEffect[1]) x (0.4 + 0.6 x condition / 100) x the ticket factor "
                + "x its themed zone factor (see themeEffect); visitors pick rides by popularity.");
        h.put("rideWear", "Condition (0-100) a ride loses per cycle, x (1 - maintenance level x upgradeEffect[2]).");
        h.put("breakChance", "Chance per cycle that a ride breaks down at condition 100 (x1 + 3 x the condition missing / 100, so x4 at 0). A broken ride stops until a mechanic "
                + "repairs it (repairHours, parts paid from the till) or you repair it at once in the app; each broken ride costs 0.6 stars.");
        h.put("upgradeMaxLevel", "Highest level of each upgrade track [capacity, theming, maintenance, lights].");
        h.put("upgradeCost", "Upgrading a track from level L to L + 1 costs the structure's price x upgradeCost[track] x (L + 1).");
        h.put("upgradeEffect", "Per level: capacity +x riders per cycle, theming +x popularity, maintenance -x wear (at most 0.9 in total), lights +x of the ride's popularity at night (and its lights animate).");
        h.put("standPrice", "Default sale price of each stand type " + STANDS + " (the hotel's is one night); settable from 0.25x to 4x in the app.");
        h.put("standBuyShare", "Share of visitors who buy at each stand type " + STANDS + " when the park has one, at the default price (x 1 / price ratio^0.7 otherwise, "
                + "x its themed zone factor, food stands and the food court x heatwaveMult during a heatwave).");
        h.put("standPerHour", "Customers one stand of each type " + STANDS + " serves per in-game hour (hotel: guests checking in, x the resort wing); more stands serve more.");
        h.put("decorRating", "Stars each decoration / landmark " + DECOR + " adds to the park rating while placed; all of them together add at most decorRatingCap.");
        h.put("decorRatingCap", "See decorRating.");
        h.put("themeMaxLevel", "Themed zones [Thrill Peaks: card slide, roller coaster, drop tower; Grader's Hollow: haunted ride, arcade hall; Splash Lagoon: Ferris wheel, carousel, log flume; "
                + "Collector's Row: food stand, souvenir shop, food court, gift emporium, hotel]. A zone's levels can be bought in the app (Upgrades tab) once its landmark "
                + "(spire, gate, lighthouse, clock tower) stands in your park, and they only work while it stands there. themeMaxLevel = most levels.");
        h.put("themePrices", "Price of theme level 1, 2, 3 (each zone separately, from the wallet).");
        h.put("themeEffect", "Per theme level: popularity of that zone's rides and buy share of its stands x (1 + level x themeEffect).");
        h.put("parkUpgradeMax", "Park upgrades " + PARK_UPGRADES + " (Upgrades tab, from the wallet): most levels of each.");
        h.put("parkUpgradeBase", "Level L + 1 of a park upgrade costs parkUpgradeBase x parkUpgradeGrowth ^ L (L = the level you have).");
        h.put("parkUpgradeGrowth", "See parkUpgradeBase.");
        h.put("parkUpgradeEffect", "Per level: marketing visitors +x, monorail visitors +x (both added: visitors x (1 + marketing x eff + monorail x eff)), fast pass every ride ticket's income +x, "
                + "night shows night factor +x (and showsRating stars), resort wing hotel guests per hour +x, mega-park status all park income (entry, rides, stands) +x.");
        h.put("showsRating", "Stars each night shows level adds to the park rating.");
        h.put("festivalPrices", "Festivals " + FESTIVALS + ": started from the app (Events tab) for their price from the wallet, one at a time, festivalCooldownHours after the last one ended.");
        h.put("festivalHours", "In-game hours each festival lasts (it counts down while the park simulation runs).");
        h.put("festivalVisitors", "Visitors x this while the festival runs.");
        h.put("festivalSpend", "Income from ride tickets and stands x this while the festival runs.");
        h.put("festivalTheme", "Themed zone (0 Thrill Peaks, 1 Grader's Hollow, 2 Splash Lagoon, 3 Collector's Row, -1 none) whose rides' popularity and stands' buy share get festivalThemeMult.");
        h.put("festivalThemeMult", "See festivalTheme.");
        h.put("festivalCooldownHours", "In-game hours after a festival ends before the next one can start.");
        h.put("randomEvents", "true = random park events happen while the park is open: rain (visitors x rainVisitors), heatwave (Splash Lagoon rides and food x heatwaveMult), "
                + "a viral post (visitors x viralVisitors) and a safety inspection (rides' average condition below inspectionMinCondition: a fine of the money put into the park x "
                + "inspectionFineShare from the till; otherwise a safety certificate: visitors x inspectionPassVisitors).");
        h.put("eventChancePerDay", "Average random events per in-game day (one at a time).");
        h.put("eventHours", "In-game hours of [rain, heatwave, viral post, safety certificate].");
        h.put("rainVisitors", "See randomEvents.");
        h.put("heatwaveMult", "See randomEvents.");
        h.put("viralVisitors", "See randomEvents.");
        h.put("inspectionMinCondition", "See randomEvents.");
        h.put("inspectionFineShare", "See randomEvents.");
        h.put("inspectionPassVisitors", "See randomEvents.");
        h.put("visitorsPerStarHour", "Visitors per in-game hour = visitorsPerStarHour x the park rating (0-5 stars) x the entry price factor x the night factor x the difficulty's income "
                + "multiplier x the park's draw (visitorDraw) x (1 + marketing and monorail levels x their parkUpgradeEffect) x the running festival and event "
                + "(x offlineShare while you are offline). Every visitor pays the entry ticket.");
        h.put("entryTicket", "Default entry ticket (settable from 0 to 4x entryFair in the app).");
        h.put("entryFair", "Entry price the visitors call fair at 5 stars (half of it at 0 stars). Entry factor = 1.6 - 0.6 x entry / fair price, between 0.1 and 1.3.");
        h.put("ridesPerVisitor", "Rides each visitor wants on average. Rides serve at most their riders per hour; the rest of the demand is lost (it shows as the queue).");
        h.put("nightMult", "Visitors at night (19:00-05:00) x nightMult without lamps, rising to nightLitMult with lampTarget lamps in the park; each night shows level adds "
                + "parkUpgradeEffect[3] (at most 1.5 in total).");
        h.put("nightLitMult", "See nightMult.");
        h.put("pathTarget", "Rating: paths give up to +0.5 stars (full at pathTarget path blocks) and lamps up to +0.4 (full at lampTarget lamps).");
        h.put("lampTarget", "See pathTarget and nightMult.");
        h.put("offlineShare", "While you are offline your park keeps running at this share of visitors, income and costs (0 = it closes while you are offline).");
        h.put("maxTourists", "Most tourist NPCs walking in a park at once. Tourists only appear while a player is within crowdRange blocks of the park; "
                + "they are the visible part of the visitors (the income is computed for every visitor, seen or not).");
        h.put("crowdRange", "See maxTourists. Ride operators, mechanics and mascots appear under the same rule.");
        h.put("operatorHire", "Every ride needs its own operator to run: hiring fee and daily wage (paid from the till).");
        h.put("operatorWage", "See operatorHire.");
        h.put("mechanicHire", "Mechanics repair broken rides on their own (one ride each at a time, repairHours in-game hours, parts = ride price x repairPartsShare from the till): hiring fee.");
        h.put("mechanicWage", "Daily wage of a mechanic.");
        h.put("maxMechanics", "Most mechanics per park.");
        h.put("repairHours", "In-game hours a mechanic needs to repair a broken ride.");
        h.put("mascotHire", "Mascot entertainers: hiring fee; each adds mascotRating stars to the park rating.");
        h.put("mascotWage", "Daily wage of a mascot.");
        h.put("maxMascots", "Most mascots per park.");
        h.put("mascotRating", "See mascotHire.");
        h.put("repairPartsShare", "See mechanicHire.");
        h.put("manualRepairShare", "\"Repair now\" in the app fixes a broken ride at once for its price x manualRepairShare (from the wallet).");
        h.put("serviceShare", "\"Service\" in the app restores a ride's condition to 100 for its price x serviceShare x the condition missing / 100 (from the wallet).");
        h.put("assetShare", "The park counts in the Ranking capital as this share of the money spent on it (items, zone growth, upgrades, hiring) plus its till.");
        h.put("tillFloor", "Income goes into the park till and costs (upkeep, wages, parts) come out of it. When the till would go below tillFloor (0 or less) the park closes "
                + "(no visitors) until you deposit money from the app.");
        h.put("dailyNotices", "true = a daily summary of your park (visitors, income, costs) in the phone.");
        _help = h;
    }

    public static void load() {
        ParkConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, ParkConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new ParkConfig();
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
