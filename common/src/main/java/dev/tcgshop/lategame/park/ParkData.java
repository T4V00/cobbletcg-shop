package dev.tcgshop.lategame.park;

import dev.tcgshop.lategame.EmpireKit;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C7) one player's park, as views over its persistent compound (Empire.data(player, "themepark"), saved in
 * data/tcgshop_empire.dat; {@link #VERSION} in "v"). Nothing is cached: the compound is the only state, so it is always
 * what gets saved. Keys:
 * <pre>
 *   v, zone {dim, x, z, y, lvl}, till, closed, entry, food, souv, mech, masc, paths, lamps, inv, next,
 *   day, dV dI dC (today: visitors, income, costs), yV yI yC (yesterday), tV tI tC (totals), frac, rating, bankrupt,
 *   list [{id, k, dim, x, y, z, f, cond, broken, rep, lv[4], op, closed, tk, riders, inc, occ, pop, born}]
 *   (version 2, C7 part 2) s2 s3 s4 (prices of the other stand types), pup [6] (park upgrade levels), th [4] (themed
 *   zone levels), fest {i, left} (running festival, ticks left), festCd (cooldown ticks), ev {i, left} (random event),
 *   lastEv (last event index, for the app)
 * </pre>
 * Version 1 data (C7 part 1) needs no conversion: every version 2 key is optional and reads as 0 / none.
 * The economic formulas (popularity, rating, entry factor...) live here so the simulation (ParkSim), the app sync
 * (ParkNet) and the help texts describe the same thing; every number comes from ParkConfig.
 */
public final class ParkData {
    public static final int VERSION = 2;
    public static final int TRACKS = 4, CAPACITY = 0, THEMING = 1, MAINTENANCE = 2, LIGHTS = 3;

    public final CompoundTag t;

    public ParkData(CompoundTag t) {
        this.t = t;
        if (!t.contains("v") || t.getInt("v") < VERSION) t.putInt("v", VERSION); // 1 -> 2: only new optional keys
    }

    private static ParkConfig c() {
        return ParkConfig.INSTANCE;
    }

    // ---------------------------------------------------------------- zone

    public boolean hasZone() {
        return t.contains("zone", Tag.TAG_COMPOUND);
    }

    public CompoundTag zone() {
        return t.getCompound("zone");
    }

    public int zoneLevel() {
        return Math.max(0, Math.min(c().zoneSides.length - 1, zone().getInt("lvl")));
    }

    public int side() {
        return c().zoneSides[zoneLevel()];
    }

    // ---------------------------------------------------------------- money and stats

    public long till() { return t.getLong("till"); }

    public void addTill(long v) { t.putLong("till", EmpireKit.sat(till(), v)); }

    public boolean closed() { return t.getBoolean("closed"); }

    public long invested() { return t.getLong("inv"); }

    public void invest(long v) { if (v > 0) t.putLong("inv", EmpireKit.sat(invested(), v)); }

    public int mechanics() { return Math.max(0, Math.min(c().maxMechanics, t.getInt("mech"))); }

    public int mascots() { return Math.max(0, Math.min(c().maxMascots, t.getInt("masc"))); }

    public int paths() { return Math.max(0, t.getInt("paths")); }

    public int lamps() { return Math.max(0, t.getInt("lamps")); }

    public double rating() { return t.getDouble("rating"); }

    public long entryPrice() {
        return t.contains("entry") ? Math.max(0, Math.min(entryMax(), t.getLong("entry"))) : c().entryTicket;
    }

    public static long entryMax() {
        return EmpireKit.mul(c().entryFair, 4);
    }

    /** Sale price of a stand type (ParkConfig STANDS order: 0 food, 1 souvenir, 2 food court, 3 gift emporium, 4 hotel). */
    public long standPrice(int s) {
        if (s < 0 || s >= c().standPrice.length) return 0;
        String k = standKey(s);
        long def = c().standPrice[s];
        return t.contains(k) ? clampPrice(t.getLong(k), def) : def;
    }

    /** Save key of a stand type's price ("food" and "souv" from version 1, "s&lt;i&gt;" for the others). */
    public static String standKey(int s) {
        return s == 0 ? "food" : s == 1 ? "souv" : "s" + s;
    }

    public static long clampPrice(long v, long def) {
        return Math.max(Math.max(1, def / 4), Math.min(EmpireKit.mul(def, 4), v));
    }

    public void addStat(String k, long v) {
        t.putLong("d" + k, EmpireKit.sat(t.getLong("d" + k), v));
        t.putLong("t" + k, EmpireKit.sat(t.getLong("t" + k), v));
    }

    // ---------------------------------------------------------------- structures

    public ListTag list() {
        if (!t.contains("list", Tag.TAG_LIST)) t.put("list", new ListTag());
        return t.getList("list", Tag.TAG_COMPOUND);
    }

    public List<Struct> structures() {
        ListTag l = list();
        List<Struct> out = new ArrayList<>(l.size());
        for (int i = 0; i < l.size(); i++) {
            Struct s = new Struct(l.getCompound(i));
            if (s.kind() != null) out.add(s);
        }
        return out;
    }

    @Nullable
    public Struct byId(int id) {
        for (Struct s : structures()) if (s.id() == id) return s;
        return null;
    }

    public int count(ParkKind k) {
        int n = 0;
        for (Struct s : structures()) if (s.kind() == k) n++;
        return n;
    }

    public Struct add(ParkKind k, String dim, BlockPos pos, Direction facing, long born) {
        int id = t.getInt("next") + 1;
        t.putInt("next", id);
        CompoundTag e = new CompoundTag();
        e.putInt("id", id);
        e.putString("k", k.id);
        e.putString("dim", dim);
        e.putInt("x", pos.getX());
        e.putInt("y", pos.getY());
        e.putInt("z", pos.getZ());
        e.putString("f", facing.getName());
        e.putDouble("cond", 100);
        e.putIntArray("lv", new int[TRACKS]);
        e.putLong("born", born);
        list().add(e);
        return new Struct(e);
    }

    public void remove(int id) {
        ListTag l = list();
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getInt("id") == id) { l.remove(i); return; }
    }

    /** One placed structure. */
    public static final class Struct {
        public final CompoundTag e;

        public Struct(CompoundTag e) { this.e = e; }

        public int id() { return e.getInt("id"); }

        @Nullable public ParkKind kind() { return ParkKind.byId(e.getString("k")); }

        public String dim() { return e.getString("dim"); }

        public BlockPos pos() { return new BlockPos(e.getInt("x"), e.getInt("y"), e.getInt("z")); }

        public Direction facing() {
            Direction d = Direction.byName(e.getString("f"));
            return d == null || d.getAxis().isVertical() ? Direction.SOUTH : d;
        }

        public double cond() { return Math.max(0, Math.min(100, e.getDouble("cond"))); }

        public void setCond(double v) { e.putDouble("cond", Math.max(0, Math.min(100, v))); }

        public boolean broken() { return e.getBoolean("broken"); }

        public int level(int track) {
            int[] lv = e.getIntArray("lv");
            return track < lv.length ? Math.max(0, Math.min(c().upgradeMaxLevel, lv[track])) : 0;
        }

        public void setLevel(int track, int v) {
            int[] lv = e.getIntArray("lv");
            if (lv.length < TRACKS) lv = java.util.Arrays.copyOf(lv, TRACKS);
            lv[track] = v;
            e.putIntArray("lv", lv);
        }

        public boolean operator() { return e.getBoolean("op"); }

        public boolean closedByOwner() { return e.getBoolean("closed"); }

        public long ticket() {
            ParkKind k = kind();
            if (k == null || !k.ride()) return 0;
            long def = c().rideTicket[k.rideIndex];
            return e.contains("tk") ? clampPrice(e.getLong("tk"), def) : def;
        }

        /** Running = a ride that is open, not broken and has its operator (stands always run). */
        public boolean running() {
            ParkKind k = kind();
            if (k == null) return false;
            if (!k.ride()) return true;
            return !broken() && operator() && !closedByOwner();
        }
    }

    // ---------------------------------------------------------------- formulas

    /** Riders per cycle (capacity upgrades included). */
    public static double perCycle(Struct s) {
        ParkKind k = s.kind();
        if (k == null || !k.ride()) return 0;
        return c().rideCapacity[k.rideIndex] * (1 + s.level(CAPACITY) * c().upgradeEffect[CAPACITY]);
    }

    /** Riders per in-game hour (one in-game hour = 1000 ticks = 50 real seconds). */
    public static double perHour(Struct s) {
        ParkKind k = s.kind();
        if (k == null || !k.ride()) return 0;
        return perCycle(s) * 50.0 / c().rideCycleSeconds[k.rideIndex];
    }

    /** Ticket factor of a ride: 1 / square root of (ticket / default ticket), between 0.5 and 2 (1 for anything else). */
    public static double ticketFactor(Struct s) {
        ParkKind k = s.kind();
        if (k == null || !k.ride()) return 1;
        double def = c().rideTicket[k.rideIndex];
        double ratio = def <= 0 ? 1 : s.ticket() / def;
        return Math.max(0.5, Math.min(2.0, 1 / Math.sqrt(Math.max(0.0625, ratio))));
    }

    /** Popularity in this park: {@link #popularity} x the structure's themed zone factor ({@link #themeMult}). */
    public double pop(Struct s, boolean night) {
        return pop(s, night, null);
    }

    /** 1.4.0 (O, B6): {@link #pop(Struct, boolean)} with the landmark flags precomputed by {@link #landmarks} (null = look them up). */
    public double pop(Struct s, boolean night, @Nullable boolean[] lm) {
        double p = popularity(s, night);
        ParkKind k = s.kind();
        return p <= 0 || k == null ? p : p * themeMult(k, lm);
    }

    /** Popularity 0-100+ (0 when not running), without the park-wide factors. */
    public static double popularity(Struct s, boolean night) {
        ParkKind k = s.kind();
        if (k == null || !k.ride() || !s.running()) return 0;
        double p = c().rideAppeal[k.rideIndex] * (1 + s.level(THEMING) * c().upgradeEffect[THEMING]) * (0.4 + 0.6 * s.cond() / 100) * ticketFactor(s);
        if (night) p *= Math.min(1.2, 0.7 + s.level(LIGHTS) * c().upgradeEffect[LIGHTS]);
        return p;
    }

    /** Wear per cycle after the maintenance upgrade. */
    public static double wear(Struct s) {
        ParkKind k = s.kind();
        if (k == null || !k.ride()) return 0;
        return c().rideWear[k.rideIndex] * Math.max(0.1, 1 - s.level(MAINTENANCE) * c().upgradeEffect[MAINTENANCE]);
    }

    public static double breakChance(Struct s) {
        return c().breakChance * (1 + 3 * (100 - s.cond()) / 100);
    }

    /** Price of the next level of a track (0 = maxed). */
    public static long upgradePrice(Struct s, int track) {
        ParkKind k = s.kind();
        int lv = s.level(track);
        if (k == null || lv >= c().upgradeMaxLevel) return 0;
        return Math.max(1, EmpireKit.mul(k.price(), c().upgradeCost[track] * (lv + 1)));
    }

    public static long serviceCost(Struct s) {
        ParkKind k = s.kind();
        return k == null ? 0 : EmpireKit.mul(k.price(), c().serviceShare * (100 - s.cond()) / 100);
    }

    public static long manualRepairCost(Struct s) {
        ParkKind k = s.kind();
        return k == null ? 0 : EmpireKit.mul(k.price(), c().manualRepairShare);
    }

    public static long partsCost(Struct s) {
        ParkKind k = s.kind();
        return k == null ? 0 : EmpireKit.mul(k.price(), c().repairPartsShare);
    }

    /** Daily costs: upkeep of every structure + wages (operators of placed rides, mechanics, mascots). */
    public long dailyUpkeep() {
        long v = 0;
        for (Struct s : structures()) {
            ParkKind k = s.kind();
            if (k != null) v = EmpireKit.sat(v, EmpireKit.mul(k.price(), c().upkeepShare));
        }
        return v;
    }

    public long dailyWages() {
        long v = 0;
        for (Struct s : structures()) if (s.operator()) v = EmpireKit.sat(v, c().operatorWage);
        v = EmpireKit.sat(v, c().mechanicWage * mechanics());
        return EmpireKit.sat(v, c().mascotWage * mascots());
    }

    /** Park rating 0-5 stars (see the "rating" help text). */
    public double computeRating(boolean night) {
        List<Struct> all = structures();
        return computeRating(night, all, landmarks(all));
    }

    /**
     * 1.4.0 (O, B6): {@link #computeRating(boolean)} over an already built {@link #structures()} list and its
     * {@link #landmarks} flags (the old code rebuilt both for every running ride). Same formula.
     */
    public double computeRating(boolean night, List<Struct> all, @Nullable boolean[] lm) {
        boolean gate = false, food = false, souv = false;
        double rides = 0;
        int broken = 0, noOp = 0;
        java.util.Set<ParkKind> kinds = new java.util.HashSet<>();
        for (Struct s : all) {
            ParkKind k = s.kind();
            if (k == null) continue;
            if (k == ParkKind.GATE) gate = true;
            if (k.food()) food = true;
            if (k.shop()) souv = true;
            if (!k.ride()) continue;
            if (s.broken()) broken++;
            else if (!s.operator()) noOp++;
            if (s.running()) {
                rides += pop(s, night, lm) / 100 * 0.7;
                kinds.add(k);
            }
        }
        if (!gate) return 0;
        double r = 0.3 + Math.min(2.2, rides) + Math.min(0.6, 0.15 * kinds.size()) + (food ? 0.3 : 0) + (souv ? 0.3 : 0)
                + 0.5 * Math.min(1, paths() / (double) c().pathTarget) + 0.4 * Math.min(1, lamps() / (double) c().lampTarget)
                + c().mascotRating * mascots() + decorRating() + c().showsRating * parkUpgrade(ParkConfig.SHOWS) - 0.6 * broken - 0.3 * noOp;
        return Math.max(0, Math.min(5, r));
    }

    /** Entry price factor of the visitor count (fair price grows with the rating). */
    public double entryFactor(double rating) {
        double fair = c().entryFair * (0.5 + 0.5 * rating / 5);
        return Math.max(0.1, Math.min(1.3, 1.6 - 0.6 * entryPrice() / Math.max(1, fair)));
    }

    public double nightFactor() {
        double f = c().nightMult + (c().nightLitMult - c().nightMult) * Math.min(1, lamps() / (double) c().lampTarget);
        return Math.min(1.5, f + parkUpgrade(ParkConfig.SHOWS) * c().parkUpgradeEffect[ParkConfig.SHOWS]);
    }

    /** Share of visitors buying at that stand type at the current price (themed zone and heatwave included). */
    public double buyShare(int stand) {
        double def = c().standPrice[stand];
        double ratio = def <= 0 ? 1 : standPrice(stand) / def;
        double share = c().standBuyShare[stand] * Math.max(0.2, Math.min(2, Math.pow(Math.max(0.0625, ratio), -0.7)));
        ParkKind k = ParkKind.stand(stand);
        if (k != null) {
            share *= themeMult(k);
            if (k.food() && event() == ParkConfig.EVENT_HEAT) share *= c().heatwaveMult;
        }
        return Math.min(1, share);
    }

    // ---------------------------------------------------------------- C7 part 2: decorations, themes, park upgrades, festivals, events

    /** Level of a park upgrade (ParkConfig.MARKETING ... MEGAPARK). */
    public int parkUpgrade(int track) {
        int[] a = t.getIntArray("pup");
        return track >= 0 && track < a.length ? Math.max(0, Math.min(c().parkUpgradeMax, a[track])) : 0;
    }

    public void setParkUpgrade(int track, int level) {
        int[] a = java.util.Arrays.copyOf(t.getIntArray("pup"), ParkConfig.PARK_UPGRADE_COUNT);
        a[track] = level;
        t.putIntArray("pup", a);
    }

    /** Price of the next level of a park upgrade (0 = maxed). */
    public long parkUpgradePrice(int track) {
        int lv = parkUpgrade(track);
        if (track < 0 || track >= ParkConfig.PARK_UPGRADE_COUNT || lv >= c().parkUpgradeMax) return 0;
        return Math.max(1, EmpireKit.mul(c().parkUpgradeBase[track], Math.pow(c().parkUpgradeGrowth[track], lv)));
    }

    /** Bought level of a themed zone (0 Thrill Peaks, 1 Grader's Hollow, 2 Splash Lagoon, 3 Collector's Row). */
    public int themeLevel(int theme) {
        int[] a = t.getIntArray("th");
        return theme >= 0 && theme < a.length ? Math.max(0, Math.min(c().themeMaxLevel, a[theme])) : 0;
    }

    public void setThemeLevel(int theme, int level) {
        int[] a = java.util.Arrays.copyOf(t.getIntArray("th"), ParkKind.THEMES.length);
        a[theme] = level;
        t.putIntArray("th", a);
    }

    /** Price of the next level of a themed zone (0 = maxed). */
    public long themePrice(int theme) {
        int lv = themeLevel(theme);
        if (lv >= Math.min(c().themeMaxLevel, c().themePrices.length)) return 0;
        return Math.max(1, c().themePrices[lv]);
    }

    /** Is the themed zone's landmark placed in the park (its levels only work then)? */
    public boolean landmark(int theme) {
        ParkKind k = ParkKind.landmarkOf(theme);
        return k != null && count(k) > 0;
    }

    /**
     * Themed zone factor of a structure: x (1 + level x themeEffect) while its landmark stands, x festivalThemeMult while a
     * festival of its zone runs, x heatwaveMult for Splash Lagoon during a heatwave (1 for structures of no zone).
     */
    public double themeMult(ParkKind k) {
        return themeMult(k, null);
    }

    /**
     * 1.4.0 (O, B6): the landmark flag of every themed zone ({@link #landmark}) from one structure list, so a
     * simulation step doesn't rebuild the list for every structure. Valid while the list is not edited.
     */
    public static boolean[] landmarks(List<Struct> all) {
        boolean[] lm = new boolean[ParkKind.THEMES.length];
        for (int th = 0; th < lm.length; th++) {
            ParkKind k = ParkKind.landmarkOf(th);
            if (k == null) continue;
            for (Struct s : all) if (s.kind() == k) { lm[th] = true; break; }
        }
        return lm;
    }

    /** {@link #themeMult(ParkKind)} with precomputed landmark flags (null, or a theme outside them = look it up). */
    public double themeMult(ParkKind k, @Nullable boolean[] lm) {
        if (k.theme < 0) return 1;
        boolean placed = lm != null && k.theme < lm.length ? lm[k.theme] : landmark(k.theme);
        double m = placed ? 1 + themeLevel(k.theme) * c().themeEffect : 1;
        int f = festival();
        if (f >= 0 && c().festivalTheme[f] == k.theme) m *= c().festivalThemeMult[f];
        if (k.theme == 2 && event() == ParkConfig.EVENT_HEAT) m *= c().heatwaveMult;
        return m;
    }

    /** Stars from the placed decorations and landmarks (at most decorRatingCap). */
    public double decorRating() {
        double r = 0;
        for (Struct s : structures()) {
            ParkKind k = s.kind();
            if (k != null && k.decor() && k.decorIndex < c().decorRating.length) r += c().decorRating[k.decorIndex];
        }
        return Math.min(c().decorRatingCap, r);
    }

    /** The park's draw: 1 + the visitorDraw of every placed structure (rides only while running). */
    public double draw() {
        double v = 1;
        for (Struct s : structures()) {
            ParkKind k = s.kind();
            if (k == null || k.ride() && !s.running()) continue;
            v += k.draw();
        }
        return v;
    }

    /** Running festival index, or -1. */
    public int festival() {
        if (!t.contains("fest", Tag.TAG_COMPOUND)) return -1;
        int i = t.getCompound("fest").getInt("i");
        return i >= 0 && i < c().festivalPrices.length ? i : -1;
    }

    /** Ticks left of the running festival / of the random event / of the festival cooldown. */
    public long festivalLeft() { return t.getCompound("fest").getLong("left"); }

    public long festivalCooldown() { return Math.max(0, t.getLong("festCd")); }

    /** Running random event index (ParkConfig.EVENT_*), or -1. */
    public int event() {
        if (!t.contains("ev", Tag.TAG_COMPOUND)) return -1;
        int i = t.getCompound("ev").getInt("i");
        return i >= 0 && i < c().eventHours.length ? i : -1;
    }

    public long eventLeft() { return t.getCompound("ev").getLong("left"); }

    /**
     * Visitors multiplier on top of rating x entry x night: draw x (1 + marketing x eff + monorail x eff) x the festival's
     * visitors x the event's (rain / viral post / safety certificate).
     */
    public double visitorMult() {
        double m = draw() * (1 + parkUpgrade(ParkConfig.MARKETING) * c().parkUpgradeEffect[ParkConfig.MARKETING]
                + parkUpgrade(ParkConfig.MONORAIL) * c().parkUpgradeEffect[ParkConfig.MONORAIL]);
        int f = festival();
        if (f >= 0) m *= c().festivalVisitors[f];
        switch (event()) {
            case ParkConfig.EVENT_RAIN -> m *= c().rainVisitors;
            case ParkConfig.EVENT_VIRAL -> m *= c().viralVisitors;
            case ParkConfig.EVENT_INSPECTION -> m *= c().inspectionPassVisitors;
            default -> {}
        }
        return m;
    }

    /** Spending multiplier of ride tickets and stands (the running festival's). */
    public double spendMult() {
        int f = festival();
        return f >= 0 ? c().festivalSpend[f] : 1;
    }

    /** Mega-park status: x on all park income. */
    public double incomeMult() {
        return 1 + parkUpgrade(ParkConfig.MEGAPARK) * c().parkUpgradeEffect[ParkConfig.MEGAPARK];
    }

    /** Fast pass: x on ride ticket income. */
    public double rideIncomeMult() {
        return 1 + parkUpgrade(ParkConfig.FASTPASS) * c().parkUpgradeEffect[ParkConfig.FASTPASS];
    }

    /** Resort wing: x on hotel guests per hour. */
    public double hotelCapMult() {
        return 1 + parkUpgrade(ParkConfig.RESORT) * c().parkUpgradeEffect[ParkConfig.RESORT];
    }

    /** Ranking capital of the park. */
    public long assetValue() {
        return EmpireKit.sat(EmpireKit.mul(invested(), c().assetShare), Math.max(0, till()));
    }
}
