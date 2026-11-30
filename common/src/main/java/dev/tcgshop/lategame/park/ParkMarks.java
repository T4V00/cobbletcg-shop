package dev.tcgshop.lategame.park;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 1.3 (C7) where every park path and park lamp (lower half) of a dimension stands, inside a park or not
 * (saved data "tcgshop_park_marks" of that level). Kept by ParkPathBlock / ParkLampBlock through ParkRules.count, so
 * a park zone that is created or grown recounts the paths and lamps already standing in it ({@link #count}) instead
 * of starting from 0. Save format "v" = {@link #VERSION}; a missing file just means no marks yet (paths placed before
 * this existed keep counting through the old per-park counters until they are replaced).
 */
public final class ParkMarks extends SavedData {
    public static final int VERSION = 1;
    private static final Factory<ParkMarks> TYPE = new Factory<>(ParkMarks::new, ParkMarks::load, null);

    private final Set<Long> paths = new HashSet<>();
    private final Set<Long> lamps = new HashSet<>();

    public static ParkMarks get(ServerLevel w) {
        return w.getDataStorage().computeIfAbsent(TYPE, "tcgshop_park_marks");
    }

    private Set<Long> set(String key) {
        return key.equals("lamps") ? lamps : paths;
    }

    /** key = "paths" or "lamps". */
    public void mark(String key, BlockPos pos, boolean present) {
        boolean changed = present ? set(key).add(pos.asLong()) : set(key).remove(pos.asLong());
        if (changed) setDirty();
    }

    /** Marks of that kind inside the square zone (all heights). */
    public int count(String key, ParkIndex.Zone z) {
        int n = 0;
        for (long l : set(key)) if (z.contains(BlockPos.getX(l), BlockPos.getZ(l))) n++;
        return n;
    }

    /** Marks of that kind inside zone `now` but not inside zone `before` (the ring a grown zone added). */
    public int countAdded(String key, ParkIndex.Zone before, ParkIndex.Zone now) {
        int n = 0;
        for (long l : set(key)) {
            int x = BlockPos.getX(l), z = BlockPos.getZ(l);
            if (now.contains(x, z) && !before.contains(x, z)) n++;
        }
        return n;
    }

    private static ParkMarks load(CompoundTag nbt, HolderLookup.Provider lookup) {
        ParkMarks m = new ParkMarks();
        for (long l : nbt.getLongArray("paths")) m.paths.add(l);
        for (long l : nbt.getLongArray("lamps")) m.lamps.add(l);
        return m;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        nbt.putInt("v", VERSION);
        nbt.putLongArray("paths", paths.stream().mapToLong(Long::longValue).toArray());
        nbt.putLongArray("lamps", lamps.stream().mapToLong(Long::longValue).toArray());
        return nbt;
    }
}
