package dev.tcgshop.world.leveler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 2.4.0: Ground Leveler jobs of a world that are not finished (data/tcgshop_levelers.dat), so one cut short by a server stop
 * goes on at the next start, and the uses owed to players whose job could not be finished.
 */
public final class LevelerState extends SavedData {
    /** A started job. logs = the tree logs approved when it started (without their leaves they would look like a player's). */
    public record Record(UUID id, UUID owner, BlockPos center, int size, Block top, long[] logs, int[] attempts) {
        CompoundTag write() {
            CompoundTag c = new CompoundTag();
            c.putUUID("id", id);
            c.putUUID("owner", owner);
            c.putLong("center", center.asLong());
            c.putInt("size", size);
            c.putString("top", BuiltInRegistries.BLOCK.getKey(top).toString());
            c.putLongArray("logs", logs);
            c.putInt("attempts", attempts[0]);
            return c;
        }

        static Record read(CompoundTag c) {
            if (!c.hasUUID("id") || !c.hasUUID("owner")) return null;
            ResourceLocation t = ResourceLocation.tryParse(c.getString("top"));
            Block top = t == null || !BuiltInRegistries.BLOCK.containsKey(t) ? net.minecraft.world.level.block.Blocks.GRASS_BLOCK : BuiltInRegistries.BLOCK.get(t);
            return new Record(c.getUUID("id"), c.getUUID("owner"), BlockPos.of(c.getLong("center")), c.getInt("size"), top, c.getLongArray("logs"),
                    new int[]{c.getInt("attempts")});
        }
    }

    private static final Factory<LevelerState> TYPE = new Factory<>(LevelerState::new, LevelerState::fromNbt, null);
    private final List<Record> jobs = new ArrayList<>();
    private final Map<UUID, Integer> owed = new HashMap<>();

    public static LevelerState get(ServerLevel w) {
        return w.getDataStorage().computeIfAbsent(TYPE, "tcgshop_levelers");
    }

    public List<Record> jobs() {
        return jobs;
    }

    void add(Record r) {
        jobs.add(r);
        setDirty();
    }

    void remove(UUID id) {
        if (jobs.removeIf(r -> r.id().equals(id))) setDirty();
    }

    void owe(UUID player) {
        owed.merge(player, 1, Integer::sum);
        setDirty();
    }

    int takeOwed(UUID player) {
        Integer n = owed.remove(player);
        if (n != null) setDirty();
        return n == null ? 0 : n;
    }

    static LevelerState fromNbt(CompoundTag nbt, HolderLookup.Provider lookup) {
        LevelerState s = new LevelerState();
        ListTag l = nbt.getList("jobs", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            Record r = Record.read(l.getCompound(i));
            if (r != null) s.jobs.add(r);
        }
        CompoundTag o = nbt.getCompound("owed");
        for (String k : o.getAllKeys()) {
            try {
                s.owed.put(UUID.fromString(k), o.getInt(k));
            } catch (IllegalArgumentException ignored) {
                // not a player id
            }
        }
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        ListTag l = new ListTag();
        for (Record r : jobs) l.add(r.write());
        nbt.put("jobs", l);
        CompoundTag o = new CompoundTag();
        owed.forEach((k, v) -> o.putInt(k.toString(), v));
        nbt.put("owed", o);
        return nbt;
    }
}
