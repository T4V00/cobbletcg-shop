package dev.tcgshop.lategame.hall;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C1): which shop each Customer's Hall belongs to, per dimension (data/tcgshop_halls.dat). Versioned ("v"); a world
 * without the file simply has no halls.
 * <ul>
 *   <li>VERSION 1 (1.3): one hall per shop, a list of {zone, base, facing}.</li>
 *   <li>VERSION 2 (1.4.0 H): up to hallMaxPerShop halls per shop of either type: shop id -> list of {@link Entry} (base,
 *       facing, variant) in placement order, saved as the same flat list with a "variant" per entry ("normal" / "wide").
 *       The migration from VERSION 1 reads every old entry as a 10x10 ("normal") hall. Also kept per shop: the hall
 *       arrivals of the current day (the Manager Glasses show them), as {zone, day, n}.</li>
 * </ul>
 */
public final class HallRegistry extends SavedData {
    public static final int VERSION = 2;

    public record Entry(BlockPos base, Direction facing, HallShape shape) {
        /** 1.3 constructor: a 10x10 hall. */
        public Entry(BlockPos base, Direction facing) {
            this(base, facing, HallShape.NORMAL);
        }
    }

    private static final Factory<HallRegistry> TYPE = new Factory<>(HallRegistry::new, HallRegistry::load, null);
    private final Map<UUID, List<Entry>> halls = new HashMap<>();
    /** Hall arrivals per shop: {day, count} (only the current day matters). */
    private final Map<UUID, long[]> arrivals = new HashMap<>();

    private HallRegistry() {}

    public static HallRegistry get(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(TYPE, "tcgshop_halls");
    }

    /** The shop's halls in placement order (never null, unmodifiable). */
    public List<Entry> of(UUID zone) {
        List<Entry> l = halls.get(zone);
        return l == null ? List.of() : Collections.unmodifiableList(l);
    }

    /** The shop's first hall (the 1.3 single-hall view), or null. */
    @Nullable
    public Entry first(UUID zone) {
        List<Entry> l = halls.get(zone);
        return l == null || l.isEmpty() ? null : l.get(0);
    }

    /** 1.3 signature: registers a 10x10 hall. */
    public void put(UUID zone, BlockPos base, Direction facing) {
        put(zone, base, facing, HallShape.NORMAL);
    }

    /** Registers a hall of the shop (a hall already registered at that base, in any shop, is replaced). */
    public void put(UUID zone, BlockPos base, Direction facing, HallShape shape) {
        BlockPos b = base.immutable();
        removeQuiet(b, zone);
        halls.computeIfAbsent(zone, k -> new ArrayList<>()).add(new Entry(b, facing, shape));
        setDirty();
    }

    /** Forgets the hall whose base is at pos (it was removed). Returns the shop it belonged to, or null. */
    @Nullable
    public UUID removeAt(BlockPos base) {
        UUID found = removeQuiet(base, null);
        if (found != null) setDirty();
        return found;
    }

    /**
     * Removes the hall at that base from whichever shop has it. A shop left without halls also loses its arrival record
     * (so abandoned shops don't pile up in the file), except keepArrivals (the shop the hall is being put back into).
     */
    @Nullable
    private UUID removeQuiet(BlockPos base, @Nullable UUID keepArrivals) {
        UUID found = null;
        for (Iterator<Map.Entry<UUID, List<Entry>>> it = halls.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, List<Entry>> e = it.next();
            if (e.getValue().removeIf(x -> x.base().equals(base))) found = e.getKey();
            if (e.getValue().isEmpty()) {
                it.remove();
                if (!e.getKey().equals(keepArrivals)) arrivals.remove(e.getKey());
            }
        }
        return found;
    }

    /** Hall arrivals of the shop on that day (0 for another day). */
    public int arrivalsOn(UUID zone, long day) {
        long[] a = arrivals.get(zone);
        return a == null || a[0] != day ? 0 : (int) a[1];
    }

    /** Counts one hall arrival of the shop on that day (a new day starts again from 1). */
    public void countArrival(UUID zone, long day) {
        long[] a = arrivals.computeIfAbsent(zone, k -> new long[]{day, 0});
        if (a[0] != day) { a[0] = day; a[1] = 0; }
        a[1]++;
        setDirty();
    }

    /** Forgets everything about a shop (its halls and arrival count); selftest cleanup. */
    public void forgetZone(UUID zone) {
        if (halls.remove(zone) != null | arrivals.remove(zone) != null) setDirty();
    }

    /** Selftest: loads a registry from saved data (any version) without touching a world. */
    static HallRegistry loadForTest(CompoundTag nbt) {
        return load(nbt, null);
    }

    /** Selftest: a fresh registry not attached to a world. */
    static HallRegistry emptyForTest() {
        return new HallRegistry();
    }

    private static HallRegistry load(CompoundTag nbt, HolderLookup.Provider lookup) {
        HallRegistry r = new HallRegistry();
        int v = nbt.contains("v") ? nbt.getInt("v") : 1;
        ListTag l = nbt.getList("halls", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i);
            if (!c.hasUUID("zone")) continue;
            Direction f = Direction.byName(c.getString("facing"));
            if (f == null || f.getAxis().isVertical()) f = Direction.NORTH;
            // VERSION 1 (1.3) had no variant: every hall was a 10x10 one
            HallShape shape = v >= 2 ? HallShape.byKey(c.getString("variant")) : HallShape.NORMAL;
            BlockPos base = BlockPos.of(c.getLong("base"));
            r.removeQuiet(base, null); // a base can only hold one hall (hand-edited / duplicated data)
            r.halls.computeIfAbsent(c.getUUID("zone"), k -> new ArrayList<>()).add(new Entry(base, f, shape));
        }
        ListTag al = nbt.getList("arrivals", Tag.TAG_COMPOUND);
        for (int i = 0; i < al.size(); i++) {
            CompoundTag c = al.getCompound(i);
            // a shop without halls (abandoned, or all of them broken) keeps no arrival record
            if (c.hasUUID("zone") && r.halls.containsKey(c.getUUID("zone"))) r.arrivals.put(c.getUUID("zone"), new long[]{c.getLong("day"), Math.max(0, c.getInt("n"))});
        }
        return r;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        nbt.putInt("v", VERSION);
        ListTag l = new ListTag();
        halls.forEach((id, list) -> {
            for (Entry e : list) {
                CompoundTag c = new CompoundTag();
                c.putUUID("zone", id);
                c.putLong("base", e.base().asLong());
                c.putString("facing", e.facing().getName());
                c.putString("variant", e.shape().key);
                l.add(c);
            }
        });
        nbt.put("halls", l);
        ListTag al = new ListTag();
        arrivals.forEach((id, a) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("zone", id);
            c.putLong("day", a[0]);
            c.putInt("n", (int) Math.min(Integer.MAX_VALUE, a[1]));
            al.add(c);
        });
        nbt.put("arrivals", al);
        return nbt;
    }
}
