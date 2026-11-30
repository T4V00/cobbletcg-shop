package dev.tcgshop.lategame.park;

import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C7) the park structures. Each one is a block item (its ticket booth) that builds a design from
 * data/tcgshop/tcgshop_park/&lt;id&gt;.json when placed (ParkDesign). {@link #ride} = an attraction with riders, tickets,
 * condition, breakdowns, an operator and upgrades; {@link #stand} = a food stand, souvenir shop, food court, gift shop or
 * hotel (sells to the visitors); {@link #decor} = a decoration or themed-zone landmark (rating and visitor bonus, no
 * staff). The index into the ParkConfig arrays is {@link #ordinal()} for structures, {@link #rideIndex} for ride arrays,
 * {@link #standIndex} for stand arrays and {@link #decorIndex} for decoration arrays. New kinds are added at the END
 * (save data stores the id, never the ordinal; config arrays of an older file are padded with the new defaults).
 * <p>
 * C7 part 2 added the god-pack drop tower, the grading-house haunted ride, the holo river log flume, the holo arcade
 * hall, the grand food court, the gift emporium, the grand hotel, three decorations and the four themed-zone landmarks.
 * {@link #theme} = the themed zone the structure belongs to (0 Thrill Peaks, 1 Grader's Hollow, 2 Splash Lagoon,
 * 3 Collector's Row, -1 none); {@link #landmark} = the themed zone this landmark unlocks (-1 = not a landmark).
 */
public enum ParkKind {
    GATE("gate", -1, -1, -1, -1, -1, "minecraft:gold_block"),
    SLIDE("slide", 0, -1, -1, 0, -1, "minecraft:pink_concrete"),
    COASTER("coaster", 1, -1, -1, 0, -1, "minecraft:purpur_block"),
    WHEEL("wheel", 2, -1, -1, 2, -1, "minecraft:light_blue_concrete"),
    CAROUSEL("carousel", 3, -1, -1, 2, -1, "minecraft:magenta_concrete"),
    FOOD("food", -1, 0, -1, 3, -1, "minecraft:cake"),
    SOUVENIR("souvenir", -1, 1, -1, 3, -1, "minecraft:amethyst_shard"),
    // ---- C7 part 2
    DROP("drop", 4, -1, -1, 0, -1, "minecraft:lightning_rod"),
    HAUNTED("haunted", 5, -1, -1, 1, -1, "minecraft:jack_o_lantern"),
    WATER("water", 6, -1, -1, 2, -1, "minecraft:prismarine"),
    ARCADE("arcade", 7, -1, -1, 1, -1, "minecraft:redstone_lamp"),
    FOODCOURT("foodcourt", -1, 2, -1, 3, -1, "minecraft:pumpkin_pie"),
    GIFTSHOP("giftshop", -1, 3, -1, 3, -1, "minecraft:chiseled_bookshelf"),
    HOTEL("hotel", -1, 4, -1, 3, -1, "minecraft:quartz_block"),
    FOUNTAIN("fountain", -1, -1, 0, -1, -1, "minecraft:water_bucket"),
    STATUE("statue", -1, -1, 1, -1, -1, "minecraft:gold_ingot"),
    GARDEN("garden", -1, -1, 2, -1, -1, "minecraft:flowering_azalea"),
    ZONE_THRILL("zone_thrill", -1, -1, 3, 0, 0, "minecraft:amethyst_cluster"),
    ZONE_SPOOKY("zone_spooky", -1, -1, 4, 1, 1, "minecraft:soul_lantern"),
    ZONE_SPLASH("zone_splash", -1, -1, 5, 2, 2, "minecraft:heart_of_the_sea"),
    ZONE_MARKET("zone_market", -1, -1, 6, 3, 3, "minecraft:clock");

    /** Themed zones: lang key "tcgshop.park.theme.&lt;id&gt;". */
    public static final String[] THEMES = {"thrill", "spooky", "splash", "market"};
    /** Stand indices that count as a food outlet / a shop for the rating; the hotel is its own. */
    public static final int STAND_HOTEL = 4;

    public final String id;
    public final int rideIndex, standIndex, decorIndex, theme, landmark;
    public final String icon;

    ParkKind(String id, int rideIndex, int standIndex, int decorIndex, int theme, int landmark, String icon) {
        this.id = id;
        this.rideIndex = rideIndex;
        this.standIndex = standIndex;
        this.decorIndex = decorIndex;
        this.theme = theme;
        this.landmark = landmark;
        this.icon = icon;
    }

    public boolean ride() {
        return rideIndex >= 0;
    }

    public boolean stand() {
        return standIndex >= 0;
    }

    public boolean decor() {
        return decorIndex >= 0;
    }

    /** Food outlet for the rating (food stand, food court). */
    public boolean food() {
        return this == FOOD || this == FOODCOURT;
    }

    /** Shop for the rating (souvenir shop, gift emporium). */
    public boolean shop() {
        return this == SOUVENIR || this == GIFTSHOP;
    }

    /** Lang key of the name ("tcgshop.park.kind.<id>"). */
    public String nameKey() {
        return "tcgshop.park.kind." + id;
    }

    public long price() {
        long[] p = ParkConfig.INSTANCE.structurePrices;
        return ordinal() < p.length ? p[ordinal()] : 0;
    }

    public int maxPerPark() {
        int[] m = ParkConfig.INSTANCE.maxPerKind;
        return ordinal() < m.length ? m[ordinal()] : 1;
    }

    /** Extra visitors this structure draws (share, ParkConfig.visitorDraw). */
    public double draw() {
        double[] v = ParkConfig.INSTANCE.visitorDraw;
        return ordinal() < v.length ? v[ordinal()] : 0;
    }

    @Nullable
    public static ParkKind byId(String id) {
        return id == null ? null : BY_ID.get(id); // 1.4.0 (O): a map instead of a values() copy + scan per call
    }

    /** The scan behind {@link #byId} (the selftest compares both). */
    public static ParkKind byIdUncached(String id) {
        for (ParkKind k : values()) if (k.id.equals(id)) return k;
        return null;
    }

    private static final java.util.Map<String, ParkKind> BY_ID;

    static {
        java.util.Map<String, ParkKind> m = new java.util.HashMap<>();
        for (ParkKind k : values()) m.putIfAbsent(k.id, k); // the first one wins, as in the scan
        BY_ID = java.util.Map.copyOf(m);
    }

    /** The rides in config order. */
    public static ParkKind[] rides() {
        return byIndex(0);
    }

    /** The stands in config order. */
    public static ParkKind[] stands() {
        return byIndex(1);
    }

    /** Count of rides / stands / decorations (the length of their config arrays). */
    public static int rideCount() { return rides().length; }

    public static int standCount() { return stands().length; }

    public static int decorCount() { return byIndex(2).length; }

    private static ParkKind[] byIndex(int what) {
        int n = 0;
        for (ParkKind k : values()) n = Math.max(n, 1 + (what == 0 ? k.rideIndex : what == 1 ? k.standIndex : k.decorIndex));
        ParkKind[] out = new ParkKind[n];
        for (ParkKind k : values()) {
            int i = what == 0 ? k.rideIndex : what == 1 ? k.standIndex : k.decorIndex;
            if (i >= 0) out[i] = k;
        }
        return out;
    }

    /** The stand kind with that stand index, or null. */
    @Nullable
    public static ParkKind stand(int index) {
        ParkKind[] s = stands();
        return index >= 0 && index < s.length ? s[index] : null;
    }

    /** The landmark structure of a themed zone, or null. */
    @Nullable
    public static ParkKind landmarkOf(int theme) {
        for (ParkKind k : values()) if (k.landmark == theme) return k;
        return null;
    }
}
