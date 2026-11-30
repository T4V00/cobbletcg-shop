package dev.tcgshop.lategame.peak;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4a) save data of the "shop at its peak" systems (Overworld, data/tcgshop_peak.dat, versioned with "v"):
 * <ul>
 *   <li>per shop (zone id): elite staff contracts, the running marketing campaign and its wave, pro security equipment,
 *       insurance cover and claims till, luxury themes, the VIP lounge and a celebration's customer buzz;</li>
 *   <li>the placed Hall of Fame statues and giant card statues ("dim|pos.asLong()" -> owner and contents).</li>
 * </ul>
 * Times are overworld game time (ticks). A world without the file has none of it; unknown keys of a newer build are
 * ignored (and dropped) by an older one, missing ones read as "nothing bought".
 */
public final class PeakState extends SavedData {
    public static final int VERSION = 2;
    public static final int ROLES = 3, CAMPAIGNS = 3, THEMES = 4;

    /** Everything bought for one shop. */
    public static final class ZonePeak {
        /** Bit i = elite role i hired (0 master cashier, 1 ex-cop guard, 2 chef janitor). */
        public int eliteHired;
        /** Game time until which each elite's wage is paid. */
        public final long[] eliteUntil = new long[ROLES];
        /** Running campaign (-1 = none), its end and the customers of its wave still to come. */
        public int campaign = -1;
        public long campaignUntil;
        public int waveLeft;
        public int cameras;
        public boolean lasers, vault;
        public long insuredUntil;
        /** Insurance payouts waiting to be collected, and everything ever paid out. */
        public long claims, claimsTotal;
        /** Bit i = theme i bought for this shop; theme = the active one (-1 = none). */
        public int themesOwned, theme = -1;
        public boolean vipBuilt;
        public long vipUntil;
        /** Celebration buzz: arrivals + buzz until buzzUntil. */
        public double buzz;
        public long buzzUntil;
        /** Money spent on this shop's peak systems (bookkeeping only: saved, but nothing reads it yet). */
        public long invested;

        CompoundTag write() {
            CompoundTag c = new CompoundTag();
            c.putInt("eh", eliteHired);
            c.putLongArray("eu", eliteUntil);
            c.putInt("cp", campaign);
            c.putLong("cu", campaignUntil);
            c.putInt("wl", waveLeft);
            c.putInt("cam", cameras);
            c.putBoolean("las", lasers);
            c.putBoolean("vau", vault);
            c.putLong("ins", insuredUntil);
            c.putLong("cl", claims);
            c.putLong("clt", claimsTotal);
            c.putInt("to", themesOwned);
            c.putInt("th", theme);
            c.putBoolean("vb", vipBuilt);
            c.putLong("vu", vipUntil);
            c.putDouble("bz", buzz);
            c.putLong("bu", buzzUntil);
            c.putLong("inv", invested);
            return c;
        }

        static ZonePeak read(CompoundTag c) {
            ZonePeak z = new ZonePeak();
            z.eliteHired = c.getInt("eh");
            long[] eu = c.getLongArray("eu");
            System.arraycopy(eu, 0, z.eliteUntil, 0, Math.min(eu.length, ROLES));
            z.campaign = c.contains("cp") ? Math.max(-1, Math.min(CAMPAIGNS - 1, c.getInt("cp"))) : -1;
            z.campaignUntil = c.getLong("cu");
            z.waveLeft = Math.max(0, c.getInt("wl"));
            z.cameras = Math.max(0, Math.min(3, c.getInt("cam")));
            z.lasers = c.getBoolean("las");
            z.vault = c.getBoolean("vau");
            z.insuredUntil = c.getLong("ins");
            z.claims = Math.max(0, c.getLong("cl"));
            z.claimsTotal = Math.max(0, c.getLong("clt"));
            z.themesOwned = c.getInt("to") & ((1 << THEMES) - 1);
            z.theme = c.contains("th") ? Math.max(-1, Math.min(THEMES - 1, c.getInt("th"))) : -1;
            if (z.theme >= 0 && (z.themesOwned & (1 << z.theme)) == 0) z.theme = -1;
            z.vipBuilt = c.getBoolean("vb");
            z.vipUntil = c.getLong("vu");
            z.buzz = Math.max(0, c.getDouble("bz"));
            z.buzzUntil = c.getLong("bu");
            z.invested = Math.max(0, c.getLong("inv"));
            return z;
        }
    }

    /** A placed statue (Hall of Fame or giant card). */
    public static final class Statue {
        public UUID owner;
        public String ownerName = "";
        /**
         * Giant card statue: grade of the mounted slab (CobbleGrade scale x10, 0 = empty), its market value when it was
         * mounted (fallback for statues saved before v2) and, since v2, a copy of the slab so it is re-priced live.
         */
        public int grade;
        public long value;
        public ItemStack slab = ItemStack.EMPTY;

        CompoundTag write(HolderLookup.Provider lookup) {
            CompoundTag c = new CompoundTag();
            c.putUUID("o", owner);
            c.putString("n", ownerName);
            c.putInt("g", grade);
            c.putLong("val", value);
            if (!slab.isEmpty()) c.put("slab", slab.save(lookup));
            return c;
        }

        @Nullable
        static Statue read(CompoundTag c, HolderLookup.Provider lookup) {
            if (!c.hasUUID("o")) return null;
            Statue s = new Statue();
            s.owner = c.getUUID("o");
            s.ownerName = c.getString("n");
            s.grade = c.getInt("g");
            s.value = Math.max(0, c.getLong("val"));
            if (c.contains("slab")) s.slab = ItemStack.parseOptional(lookup, c.getCompound("slab"));
            return s;
        }
    }

    private static final Factory<PeakState> TYPE = new Factory<>(PeakState::new, PeakState::load, null);
    final Map<UUID, ZonePeak> zones = new HashMap<>();
    /** "dim|pos" -> Hall of Fame statue / giant card statue. */
    final Map<String, Statue> hof = new HashMap<>(), giants = new HashMap<>();

    private PeakState() {}

    public static PeakState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_peak");
    }

    /** That shop's record (created on demand; call setDirty after changing it). */
    public ZonePeak zone(UUID zoneId) {
        return zones.computeIfAbsent(zoneId, k -> new ZonePeak());
    }

    /** Read-only lookup (null = nothing ever bought for that shop). */
    @Nullable
    public ZonePeak peek(UUID zoneId) {
        return zones.get(zoneId);
    }

    public Map<String, Statue> hof() {
        return hof;
    }

    public Map<String, Statue> giants() {
        return giants;
    }

    private static void readStatues(CompoundTag t, Map<String, Statue> into, HolderLookup.Provider lookup) {
        for (String k : t.getAllKeys()) {
            Statue s = Statue.read(t.getCompound(k), lookup);
            if (s != null) into.put(k, s);
        }
    }

    private static CompoundTag writeStatues(Map<String, Statue> m, HolderLookup.Provider lookup) {
        CompoundTag t = new CompoundTag();
        m.forEach((k, s) -> t.put(k, s.write(lookup)));
        return t;
    }

    private static PeakState load(CompoundTag nbt, HolderLookup.Provider lookup) {
        PeakState s = new PeakState();
        CompoundTag z = nbt.getCompound("zones");
        for (String k : z.getAllKeys()) {
            try {
                s.zones.put(UUID.fromString(k), ZonePeak.read(z.getCompound(k)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        readStatues(nbt.getCompound("hof"), s.hof, lookup);
        readStatues(nbt.getCompound("giants"), s.giants, lookup);
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        nbt.putInt("v", VERSION);
        CompoundTag z = new CompoundTag();
        zones.forEach((k, v) -> z.put(k.toString(), v.write()));
        nbt.put("zones", z);
        nbt.put("hof", writeStatues(hof, lookup));
        nbt.put("giants", writeStatues(giants, lookup));
        return nbt;
    }
}
