package dev.tcgshop.lategame.compete;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C5) save data of the "events and competition" systems that belong to a shop or wait for an offline player
 * (Overworld, data/tcgshop_compete.dat, versioned with "v"):
 * <ul>
 *   <li>per shop (zone id): the running TCG convention (size, end, visitors still to come and those who came, hype and
 *       the convention tournament), the celebrity visit, Don Cobbledome's price war and the customers you stole from him;</li>
 *   <li>per player: money waiting to be paid (paid out while offline) and items waiting to be handed over (trophies,
 *       medals).</li>
 * </ul>
 * The per-player state of each system (league entries, stakes, pools, arena, championship, rivalry, gang) lives in its
 * Empire compound (EmpireState). Times are overworld game time. A world without the file has none of it; unknown keys
 * are ignored, missing ones read as "nothing running".
 */
public final class CompeteState extends SavedData {
    public static final int VERSION = 1;

    /** Everything running at one shop. */
    public static final class ZoneCompete {
        /** Convention size (-1 = none), start / end, visitors still to come, visitors who came, hype and the tournament. */
        public int conv = -1;
        public long convStart, convUntil;
        public int convLeft, convCame;
        public double hype;
        /** Tournament rounds won (0-3) and whether the run ended (lost or won the final). */
        public int tourWon;
        public boolean tourOver;
        /** Game time from which this shop may host a convention again. */
        public long convNext;
        /** Owner who paid the convention (the shop may change hands meanwhile) and what was paid. */
        @Nullable public UUID convOwner;
        public long convPaid;
        /** Celebrity visit (-1 = none), its end, fans still to come / who came, and whether the celebrity walked in. */
        public int celeb = -1;
        public long celebStart, celebUntil;
        public int celebLeft, celebCame;
        public boolean celebIn;
        /** Don Cobbledome's price war at this shop until then. */
        public long priceWarUntil;
        /** Customers stolen from Don Cobbledome still to walk in. */
        public int stealLeft;

        boolean idle(long now) {
            return conv < 0 && celeb < 0 && priceWarUntil <= now && stealLeft <= 0 && convNext <= now;
        }

        CompoundTag write() {
            CompoundTag c = new CompoundTag();
            c.putInt("cv", conv);
            c.putLong("cs", convStart);
            c.putLong("cu", convUntil);
            c.putInt("cl", convLeft);
            c.putInt("cc", convCame);
            c.putDouble("hy", hype);
            c.putInt("tw", tourWon);
            c.putBoolean("to", tourOver);
            c.putLong("cn", convNext);
            if (convOwner != null) c.putUUID("co", convOwner);
            c.putLong("cp", convPaid);
            c.putInt("ce", celeb);
            c.putLong("es", celebStart);
            c.putLong("eu", celebUntil);
            c.putInt("el", celebLeft);
            c.putInt("ec", celebCame);
            c.putBoolean("ei", celebIn);
            c.putLong("pw", priceWarUntil);
            c.putInt("sl", stealLeft);
            return c;
        }

        static ZoneCompete read(CompoundTag c) {
            ZoneCompete z = new ZoneCompete();
            z.conv = c.contains("cv") ? Math.max(-1, Math.min(2, c.getInt("cv"))) : -1;
            z.convStart = c.getLong("cs");
            z.convUntil = c.getLong("cu");
            z.convLeft = Math.max(0, c.getInt("cl"));
            z.convCame = Math.max(0, c.getInt("cc"));
            z.hype = Math.max(0, c.getDouble("hy"));
            z.tourWon = Math.max(0, Math.min(3, c.getInt("tw")));
            z.tourOver = c.getBoolean("to");
            z.convNext = c.getLong("cn");
            if (c.hasUUID("co")) z.convOwner = c.getUUID("co");
            z.convPaid = Math.max(0, c.getLong("cp"));
            z.celeb = c.contains("ce") ? Math.max(-1, Math.min(5, c.getInt("ce"))) : -1;
            z.celebStart = c.getLong("es");
            z.celebUntil = c.getLong("eu");
            z.celebLeft = Math.max(0, c.getInt("el"));
            z.celebCame = Math.max(0, c.getInt("ec"));
            z.celebIn = c.getBoolean("ei");
            z.priceWarUntil = c.getLong("pw");
            z.stealLeft = Math.max(0, c.getInt("sl"));
            return z;
        }
    }

    private static final Factory<CompeteState> TYPE = new Factory<>(CompeteState::new, CompeteState::load, null);
    final Map<UUID, ZoneCompete> zones = new HashMap<>();
    /** Money waiting for an offline player. */
    final Map<UUID, Long> till = new HashMap<>();
    /** Items waiting for an offline player. */
    final Map<UUID, List<ItemStack>> items = new HashMap<>();

    private CompeteState() {}

    public static CompeteState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_compete");
    }

    /** That shop's record (created on demand; call setDirty after changing it). */
    public ZoneCompete zone(UUID zoneId) {
        return zones.computeIfAbsent(zoneId, k -> new ZoneCompete());
    }

    @Nullable
    public ZoneCompete peek(UUID zoneId) {
        return zones.get(zoneId);
    }

    /** Every shop with a record (read and change in place; call setDirty after changing one). */
    public Map<UUID, ZoneCompete> zones() {
        return zones;
    }

    /** Drops the records with nothing left to remember. */
    void prune(long now) {
        if (zones.values().removeIf(z -> z.idle(now))) setDirty();
    }

    private static CompeteState load(CompoundTag nbt, HolderLookup.Provider lookup) {
        CompeteState s = new CompeteState();
        CompoundTag z = nbt.getCompound("zones");
        for (String k : z.getAllKeys()) {
            try {
                s.zones.put(UUID.fromString(k), ZoneCompete.read(z.getCompound(k)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        CompoundTag t = nbt.getCompound("till");
        for (String k : t.getAllKeys()) {
            try {
                long v = t.getLong(k);
                if (v > 0) s.till.put(UUID.fromString(k), v);
            } catch (IllegalArgumentException ignored) {
            }
        }
        CompoundTag it = nbt.getCompound("items");
        for (String k : it.getAllKeys()) {
            try {
                List<ItemStack> l = new ArrayList<>();
                ListTag lt = it.getList(k, Tag.TAG_COMPOUND);
                for (int i = 0; i < lt.size(); i++) {
                    ItemStack st = ItemStack.parseOptional(lookup, lt.getCompound(i));
                    if (!st.isEmpty()) l.add(st);
                }
                if (!l.isEmpty()) s.items.put(UUID.fromString(k), l);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        nbt.putInt("v", VERSION);
        CompoundTag z = new CompoundTag();
        zones.forEach((k, v) -> z.put(k.toString(), v.write()));
        nbt.put("zones", z);
        CompoundTag t = new CompoundTag();
        till.forEach((k, v) -> { if (v > 0) t.putLong(k.toString(), v); });
        nbt.put("till", t);
        CompoundTag it = new CompoundTag();
        items.forEach((k, l) -> {
            ListTag lt = new ListTag();
            for (ItemStack st : l) if (!st.isEmpty()) lt.add(st.save(lookup));
            if (!lt.isEmpty()) it.put(k.toString(), lt);
        });
        nbt.put("items", it);
        return nbt;
    }
}
