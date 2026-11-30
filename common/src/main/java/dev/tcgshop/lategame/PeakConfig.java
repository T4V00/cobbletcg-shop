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
 * 1.3 (C4a) config/tcgshop-peak.json: the money values of the "shop at its peak" systems of the Empire app
 * (FEATURES_1_3.md items 13-18, 40, 45): elite staff, marketing campaigns, pro security, luxury themes and cosmetics,
 * the VIP lounge, the Hall of Fame statue, giant card statues and celebrations. Their unlock prices stay in
 * config/tcgshop-lategame.json (empireUnlockPrices), like every Empire system.
 * <p>
 * {@link #version} is the schema version: a file without it (or older) is migrated by {@link #sanitize()} (missing
 * values keep their defaults, arrays of the wrong length are padded with the defaults / cut, nothing set is changed)
 * and written back with the current version. All amounts are CobbleDollars; one in-game day = 24000 ticks and one
 * in-game hour = 1000 ticks of game time.
 */
public class PeakConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-peak.json");
    public static final int VERSION = 1;
    public static final long MAX = LateGameConfig.MAX_PRICE;

    public static PeakConfig INSTANCE = new PeakConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int version = VERSION;

    // ---------------------------------------------------------------- elite staff (item 13)
    public boolean eliteEnabled = true;
    /** One-time hiring fee per shop of [master cashier, ex-cop guard, chef janitor]. */
    public long[] eliteHire = {1_500_000_000L, 2_500_000_000L, 1_000_000_000L};
    /** Daily wage of each (same order), always paid in advance in blocks of eliteBlockDays days. */
    public long[] eliteWage = {30_000_000L, 50_000_000L, 20_000_000L};
    public int eliteBlockDays = 7, eliteMaxDays = 60;
    /** Master cashier: checkout time x this (on top of the cashier upgrades) and + this tip chance. */
    public double eliteCashierService = 0.5, eliteCashierTip = 0.06;
    /** Ex-cop guard: thief arrivals x this. */
    public double eliteGuardThieves = 0.7;
    /** Chef janitor: cleaning time x this, walking speed x this, extra grime and smell removed per mopping pass. */
    public double eliteJanitorClean = 0.4, eliteJanitorSpeed = 1.3;
    public int eliteJanitorPass = 3;

    // ---------------------------------------------------------------- marketing campaigns (item 14)
    public boolean marketingEnabled = true;
    /** [billboards, radio, TV]: base price, x (1 + campaignTierScale x the shop's tier rank). */
    public long[] campaignPrice = {150_000_000L, 800_000_000L, 4_000_000_000L};
    public double campaignTierScale = 0.15;
    /** In-game hours each campaign lasts. */
    public int[] campaignHours = {12, 24, 48};
    /** Customer arrival multiplier while it runs. */
    public double[] campaignArrivals = {1.5, 2.2, 3.0};
    /** Customers of the opening wave (walk in one by one while the shop has room). */
    public int[] campaignWave = {4, 8, 16};
    /** Whale weight multiplier among arrivals while it runs. */
    public double[] campaignWhales = {1.0, 1.5, 2.5};

    // ---------------------------------------------------------------- pro security (item 15)
    public boolean securityEnabled = true;
    /** Security camera levels 1-3. */
    public long[] cameraPrice = {300_000_000L, 900_000_000L, 2_700_000_000L};
    /** Per camera level: thief arrivals - this share; quiet thieves spotted + this chance. */
    public double cameraThieves = 0.12, cameraSpot = 0.08;
    public long laserPrice = 1_500_000_000L;
    /** Laser grid: the chance a grabbed thief slips free x this. */
    public double laserSlip = 0.5;
    public long vaultPrice = 4_000_000_000L;
    /** Armoured vault: share of the EXTRA items (beyond the first) robbers and heist crews can still grab. */
    public double vaultExtraItems = 0.25;
    /** Theft insurance: premium per block of insuranceDays days = max(insuranceMin, insuranceRate x the shop's stock value). */
    public double insuranceRate = 0.02;
    public long insuranceMin = 25_000_000L;
    public int insuranceDays = 7, insuranceMaxDays = 60;
    /** Share of the market value of what escaping thieves take that the insurance pays into the claims till. */
    public double insuranceCover = 0.8;

    // ---------------------------------------------------------------- luxury themes and cosmetics (item 16)
    public boolean luxuryEnabled = true;
    /** Themes [Gold Rush, Royal Velvet, Neon Nights, Crystal Palace] bought per shop. */
    public long[] themePrice = {400_000_000L, 1_500_000_000L, 5_000_000_000L, 20_000_000_000L};
    /** Decoration points the shop's active theme adds. */
    public int[] themePoints = {12, 20, 30, 45};
    /** Cosmetic bundles [gold floor, marble floor, velvet carpet, neon sign, velvet ropes, VIP entrance, gold plating]: price. */
    public long[] luxItemPrice = {20_000_000L, 15_000_000L, 10_000_000L, 50_000_000L, 20_000_000L, 80_000_000L, 250_000_000L};
    /** Items per bundle (same order). */
    public int[] luxItemCount = {16, 16, 16, 1, 4, 1, 1};
    /** Decoration points of one placed piece (same order; the last one is a gold-plated register). */
    public int[] luxPoints = {1, 1, 1, 5, 3, 6, 6};

    // ---------------------------------------------------------------- VIP lounge (item 17)
    public boolean vipEnabled = true;
    public long vipBuildPrice = 2_000_000_000L;
    /** Daily upkeep, paid in advance in blocks of vipBlockDays days. */
    public long vipUpkeep = 40_000_000L;
    public int vipBlockDays = 7, vipMaxDays = 60;
    public long vipSofaPrice = 100_000_000L;
    public int vipSofaPoints = 4;
    /** While the lounge works: whale arrivals x this, extra items each whale looks at, price ceiling x this. */
    public double vipWhaleArrivals = 1.6;
    public int vipWhaleBrowses = 2;
    public double vipWhaleCeiling = 1.3;
    /** Extra checkout tip chance of whales and extra share of the price they tip. */
    public double vipWhaleTip = 0.25, vipWhaleTipPct = 0.10;

    // ---------------------------------------------------------------- Hall of Fame statue (item 18)
    public boolean hofEnabled = true;
    public long hofStatuePrice = 8_000_000_000L;
    /** Price of a replacement statue (only while you have none standing and none in your inventory). */
    public long hofReplacePrice = 1_000_000_000L;
    /** Reputation added to every shop of yours while your statue stands outside your shops. */
    public int hofRep = 8;

    // ---------------------------------------------------------------- giant card statues (item 40)
    public boolean giantEnabled = true;
    public long giantPrice = 1_000_000_000L;
    /** Reputation of a mounted slab in your shop by grade [below 9, 9.x, 10]; at most giantRepMax per shop. */
    public int[] giantRep = {1, 2, 4};
    public int giantRepMax = 12;
    /** Decoration points of a giant statue pedestal. */
    public int giantPoints = 10;

    // ---------------------------------------------------------------- celebrations (item 45)
    public boolean celebrateEnabled = true;
    /** Shows [Sparkle show, Grand show, Legendary gala]: price of one charge. */
    public long[] showPrice = {50_000_000L, 500_000_000L, 5_000_000_000L};
    public int[] showRockets = {8, 24, 64};
    public int[] showSeconds = {3, 10, 30};
    /** When it happens inside one of your shops: customer arrivals + this share for showBuzzHours in-game hours. */
    public double[] showBuzz = {0.25, 0.5, 1.0};
    public int[] showBuzzHours = {2, 4, 8};
    /** Shows from this one up (0-2) are announced to the whole server. */
    public int showAnnounceFrom = 1;
    public int maxCharges = 99;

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
        PeakConfig def = new PeakConfig();
        if (version < 1) version = 1; // version 0 = written before the field existed (none shipped; kept for the pattern)
        version = VERSION;
        eliteHire = fixL(eliteHire, def.eliteHire);
        eliteWage = fixL(eliteWage, def.eliteWage);
        eliteBlockDays = Math.max(1, Math.min(365, eliteBlockDays));
        eliteMaxDays = Math.max(eliteBlockDays, Math.min(3650, eliteMaxDays));
        eliteCashierService = d(eliteCashierService, 0.5, 0.05, 1);
        eliteCashierTip = d(eliteCashierTip, 0.06, 0, 1);
        eliteGuardThieves = d(eliteGuardThieves, 0.7, 0, 1);
        eliteJanitorClean = d(eliteJanitorClean, 0.4, 0.05, 1);
        eliteJanitorSpeed = d(eliteJanitorSpeed, 1.3, 1, 3);
        eliteJanitorPass = Math.max(0, Math.min(50, eliteJanitorPass));

        campaignPrice = fixL(campaignPrice, def.campaignPrice);
        campaignTierScale = d(campaignTierScale, 0.15, 0, 10);
        campaignHours = fixI(campaignHours, def.campaignHours, 1, 24 * 30);
        campaignArrivals = fixD(campaignArrivals, def.campaignArrivals, 1, 20);
        campaignWave = fixI(campaignWave, def.campaignWave, 0, 64);
        campaignWhales = fixD(campaignWhales, def.campaignWhales, 1, 20);

        cameraPrice = fixL(cameraPrice, def.cameraPrice);
        cameraThieves = d(cameraThieves, 0.12, 0, 0.33);
        cameraSpot = d(cameraSpot, 0.08, 0, 0.33);
        laserPrice = l(laserPrice, 0);
        laserSlip = d(laserSlip, 0.5, 0, 1);
        vaultPrice = l(vaultPrice, 0);
        vaultExtraItems = d(vaultExtraItems, 0.25, 0, 1);
        insuranceRate = d(insuranceRate, 0.02, 0, 10);
        insuranceMin = l(insuranceMin, 0);
        insuranceDays = Math.max(1, Math.min(365, insuranceDays));
        insuranceMaxDays = Math.max(insuranceDays, Math.min(3650, insuranceMaxDays));
        insuranceCover = d(insuranceCover, 0.8, 0, 1);

        themePrice = fixL(themePrice, def.themePrice);
        themePoints = fixI(themePoints, def.themePoints, 0, 1000);
        luxItemPrice = fixL(luxItemPrice, def.luxItemPrice);
        luxItemCount = fixI(luxItemCount, def.luxItemCount, 1, 64);
        luxPoints = fixI(luxPoints, def.luxPoints, 0, 100);

        vipBuildPrice = l(vipBuildPrice, 0);
        vipUpkeep = l(vipUpkeep, 0);
        vipBlockDays = Math.max(1, Math.min(365, vipBlockDays));
        vipMaxDays = Math.max(vipBlockDays, Math.min(3650, vipMaxDays));
        vipSofaPrice = l(vipSofaPrice, 0);
        vipSofaPoints = Math.max(0, Math.min(100, vipSofaPoints));
        vipWhaleArrivals = d(vipWhaleArrivals, 1.6, 1, 20);
        vipWhaleBrowses = Math.max(0, Math.min(10, vipWhaleBrowses));
        vipWhaleCeiling = d(vipWhaleCeiling, 1.3, 1, 5);
        vipWhaleTip = d(vipWhaleTip, 0.25, 0, 1);
        vipWhaleTipPct = d(vipWhaleTipPct, 0.10, 0, 1);

        hofStatuePrice = l(hofStatuePrice, 0);
        hofReplacePrice = l(hofReplacePrice, 0);
        hofRep = Math.max(0, Math.min(30, hofRep));

        giantPrice = l(giantPrice, 0);
        giantRep = fixI(giantRep, def.giantRep, 0, 30);
        giantRepMax = Math.max(0, Math.min(30, giantRepMax));
        giantPoints = Math.max(0, Math.min(100, giantPoints));

        showPrice = fixL(showPrice, def.showPrice);
        showRockets = fixI(showRockets, def.showRockets, 1, 256);
        showSeconds = fixI(showSeconds, def.showSeconds, 1, 120);
        showBuzz = fixD(showBuzz, def.showBuzz, 0, 10);
        showBuzzHours = fixI(showBuzzHours, def.showBuzzHours, 0, 24 * 7);
        showAnnounceFrom = Math.max(0, Math.min(3, showAnnounceFrom));
        maxCharges = Math.max(1, Math.min(9999, maxCharges));
        writeHelp();
    }

    private void writeHelp() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("aplicar", "Edit this file and use /tcgshop reload (operator) or restart the server. Every amount is in CobbleDollars; a day is one in-game day (24000 ticks), "
                + "an hour is 1000 ticks of game time. Unlock prices of these systems are in tcgshop-lategame.json (empireUnlockPrices: elite, marketing, prosecurity, luxury, "
                + "viplounge, halloffame, giantcards, celebrations). Everything bought here is per shop unless said otherwise, and only the shop's owner can buy it.");
        h.put("version", "Schema version of this file (managed by the mod, do not edit).");
        h.put("eliteEnabled", "false = Elite staff is hidden from the Empire app and every elite bonus stops (paid days are kept).");
        h.put("eliteHire", "One-time hiring fee per shop of [master cashier, ex-cop guard, chef janitor]. An elite only works while the shop also has a normal employee "
                + "of that role hired (cashier / guard / janitor) and its wage is paid.");
        h.put("eliteWage", "Daily wage of each elite (same order). Wages are paid in advance from the Empire app, eliteBlockDays days at a time, up to eliteMaxDays ahead.");
        h.put("eliteBlockDays", "Days of wages bought with one click.");
        h.put("eliteMaxDays", "Most days of wages that can be paid in advance.");
        h.put("eliteCashierService", "Master cashier: the time cashiers need to ring a customer up x this (on top of the Speed upgrade).");
        h.put("eliteCashierTip", "Master cashier: + this checkout tip chance.");
        h.put("eliteGuardThieves", "Ex-cop guard: thief arrivals x this. On top of that the guard notices every theft and grabbed thieves never slip free.");
        h.put("eliteJanitorClean", "Chef janitor: the time janitors need to clean one mess x this.");
        h.put("eliteJanitorSpeed", "Chef janitor: janitors walk this much faster.");
        h.put("eliteJanitorPass", "Chef janitor: extra grime and extra smell removed by every mopping pass.");
        h.put("marketingEnabled", "false = Marketing is hidden from the Empire app and running campaigns stop working.");
        h.put("campaignPrice", "Base price of [billboards, radio, TV]. The real price is base x (1 + campaignTierScale x the shop's tier rank: Paper 0 ... Netherite 11).");
        h.put("campaignTierScale", "See campaignPrice.");
        h.put("campaignHours", "In-game hours each campaign lasts. One campaign per shop at a time; a new one replaces the old one.");
        h.put("campaignArrivals", "Customer arrival chance x this while it runs (people still only come while you or a partner are near and the shop has room).");
        h.put("campaignWave", "Customers that come right away when it starts: they walk in one every few seconds while the shop has room (lost if the shop is closed or full for the whole campaign).");
        h.put("campaignWhales", "Weight of whales among arriving customers x this while it runs.");
        h.put("securityEnabled", "false = Pro security is hidden from the Empire app and its equipment stops working (insurance days are kept).");
        h.put("cameraPrice", "Price of security camera levels 1, 2 and 3 (bought in order).");
        h.put("cameraThieves", "Per camera level: thief arrivals x (1 - this).");
        h.put("cameraSpot", "Per camera level: + this chance that the guard notices a quiet thief the moment it steals (only with a guard).");
        h.put("laserPrice", "Laser grid: every theft trips the alarm (the thief glows and is slowed, as with a theft detector) and the chance a grabbed thief slips free is x laserSlip.");
        h.put("laserSlip", "See laserPrice.");
        h.put("vaultPrice", "Armoured vault: armed robbers only grab vaultExtraItems of the extra items they would take, and heist crews empty only that share of the filled display slots (the priciest; rounded down; the first item still goes). Pickpockets, shoplifters and pros are not affected.");
        h.put("vaultExtraItems", "See vaultPrice.");
        h.put("insuranceRate", "Theft insurance premium per block of insuranceDays days = max(insuranceMin, insuranceRate x the shop's displayed stock value). "
                + "While insured, every thief that escapes pays insuranceCover of the market value it took into the shop's claims till (collect it in the Empire app).");
        h.put("insuranceMin", "See insuranceRate.");
        h.put("insuranceDays", "Days of cover bought with one click.");
        h.put("insuranceMaxDays", "Most days of cover that can be bought in advance.");
        h.put("insuranceCover", "See insuranceRate.");
        h.put("luxuryEnabled", "false = Luxury themes are hidden from the Empire app and the themes' decoration points stop counting (placed cosmetic blocks keep their own points).");
        h.put("themePrice", "Price of each theme [Gold Rush, Royal Velvet, Neon Nights, Crystal Palace] per shop. One theme is active per shop; themes already bought for that shop can be switched for free.");
        h.put("themePoints", "Decoration points the active theme adds to the shop's decoration score (same order).");
        h.put("luxItemPrice", "Price of each cosmetic bundle [gold floor, marble floor, velvet carpet, neon sign, velvet ropes, VIP entrance, gold plating kit] (into the inventory).");
        h.put("luxItemCount", "Items in each bundle (same order).");
        h.put("luxPoints", "Decoration points of one placed piece (same order; the last value is for a gold-plated register: right-click a register of your shop with a gold plating kit). "
                + "Repeated copies count less, as for all decoration.");
        h.put("vipEnabled", "false = the VIP lounge is hidden from the Empire app and lounges stop working (paid days are kept).");
        h.put("vipBuildPrice", "Building the VIP lounge of one shop (includes one VIP sofa into the inventory).");
        h.put("vipUpkeep", "Daily upkeep of a lounge, paid in advance vipBlockDays days at a time, up to vipMaxDays ahead.");
        h.put("vipBlockDays", "See vipUpkeep.");
        h.put("vipMaxDays", "See vipUpkeep.");
        h.put("vipSofaPrice", "Price of one more VIP sofa.");
        h.put("vipSofaPoints", "Decoration points of a placed VIP sofa.");
        h.put("vipWhaleArrivals", "A lounge works while it is built, its upkeep is paid and at least one VIP sofa stands inside the shop. Then whale arrivals x this...");
        h.put("vipWhaleBrowses", "...each whale looks at this many more items...");
        h.put("vipWhaleCeiling", "...the price over market a whale still buys at x this...");
        h.put("vipWhaleTip", "...+ this checkout tip chance for whales...");
        h.put("vipWhaleTipPct", "...and their tips are this share of the price bigger.");
        h.put("hofEnabled", "false = the Hall of Fame is hidden from the Empire app and statues add no reputation.");
        h.put("hofStatuePrice", "Your Hall of Fame statue (into the inventory). One per player. It must stand outside every shop zone (in town); "
                + "while it stands, every shop you own gets hofRep reputation points. Your skin is shown when the game knows it (you are online or in the tab list).");
        h.put("hofReplacePrice", "Price of a new statue when yours was lost (only while none is standing and none is in your inventory).");
        h.put("hofRep", "See hofStatuePrice.");
        h.put("giantEnabled", "false = Giant card statues are hidden from the Empire app and add no reputation.");
        h.put("giantPrice", "Price of one giant card statue pedestal. Right-click it with a graded slab to put the slab on top, shown huge; right-click with an empty hand to take it back.");
        h.put("giantRep", "Reputation a mounted slab adds to the shop it stands in (only your own shops) by grade [below 9, 9.0-9.9, 10]; at most giantRepMax per shop. "
                + "The mounted slabs' market value counts in your Ranking capital.");
        h.put("giantRepMax", "See giantRep.");
        h.put("giantPoints", "Decoration points of a pedestal.");
        h.put("celebrateEnabled", "false = Celebrations are hidden from the Empire app and no show is launched (charges are kept).");
        h.put("showPrice", "Price of one charge of each show [Sparkle show, Grand show, Legendary gala]. A charge is used when you press Launch, or automatically when you open a "
                + "god pack / reach a trillionaire milestone (choose the show for each in the Empire app).");
        h.put("showRockets", "Firework rockets of each show, launched around you over showSeconds seconds.");
        h.put("showSeconds", "See showRockets.");
        h.put("showBuzz", "A show inside one of your shops: customer arrivals + this share there for showBuzzHours in-game hours (the stronger one wins).");
        h.put("showBuzzHours", "See showBuzz.");
        h.put("showAnnounceFrom", "Shows from this one up (0 = Sparkle, 1 = Grand, 2 = Legendary, 3 = never) are announced to the whole server.");
        h.put("maxCharges", "Most charges of one show you can hold.");
        _help = h;
    }

    public static void load() {
        PeakConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, PeakConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new PeakConfig();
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
