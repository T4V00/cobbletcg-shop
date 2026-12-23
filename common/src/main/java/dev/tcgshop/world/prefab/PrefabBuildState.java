package dev.tcgshop.world.prefab;

import java.util.ArrayList;
import java.util.List;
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
 * 1.9.0: prefab shop builds of a world (data/tcgshop_prefab_builds.dat): who ordered which kit where, and how far it got,
 * so a build interrupted by a server stop resumes on the next start ({@link PrefabService#resumeAll}) and a finished
 * building whose owner was offline gets its core and zone when the owner next joins. Finished records are dropped once
 * the core is handed over (the shop then lives in ShopZones).
 */
public class PrefabBuildState extends SavedData {
    public static final class Record {
        public final UUID id, owner;
        public String ownerName;
        /** Kit tier key (stone / iron / gold) = design id. */
        public final String tier;
        /** Shop core position (the design's anchor) and the facing the design was built with. */
        public final BlockPos core;
        public final Direction facing;
        /** Building done (blocks and fixtures); waiting for the core hand-over when coreDone is false. */
        public boolean built;
        public boolean coreDone;
        public int attempts;
        /** Relocation: the owner's dormant shop that becomes this building's shop (its linked core was used up), or null. */
        @Nullable public UUID relocate;

        public Record(UUID id, UUID owner, String ownerName, String tier, BlockPos core, Direction facing) {
            this.id = id;
            this.owner = owner;
            this.ownerName = ownerName;
            this.tier = tier;
            this.core = core;
            this.facing = facing;
        }

        CompoundTag write() {
            CompoundTag c = new CompoundTag();
            c.putUUID("id", id);
            c.putUUID("owner", owner);
            c.putString("name", ownerName);
            c.putString("tier", tier);
            c.putLong("core", core.asLong());
            c.putString("facing", facing.getSerializedName());
            c.putBoolean("built", built);
            c.putBoolean("core_done", coreDone);
            c.putInt("attempts", attempts);
            if (relocate != null) c.putUUID("relocate", relocate);
            return c;
        }

        @Nullable
        static Record read(CompoundTag c) {
            if (!c.hasUUID("id") || !c.hasUUID("owner")) return null;
            Direction f = Direction.byName(c.getString("facing"));
            Record r = new Record(c.getUUID("id"), c.getUUID("owner"), c.getString("name"), c.getString("tier"),
                    BlockPos.of(c.getLong("core")), f == null || f.getAxis().isVertical() ? Direction.SOUTH : f);
            r.built = c.getBoolean("built");
            r.coreDone = c.getBoolean("core_done");
            r.attempts = c.getInt("attempts");
            if (c.hasUUID("relocate")) r.relocate = c.getUUID("relocate");
            return r;
        }
    }

    private static final Factory<PrefabBuildState> TYPE = new Factory<>(PrefabBuildState::new, PrefabBuildState::fromNbt, null);
    private final List<Record> records = new ArrayList<>();

    public static PrefabBuildState get(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(TYPE, "tcgshop_prefab_builds");
    }

    public List<Record> all() {
        return records;
    }

    public void add(Record r) {
        records.add(r);
        setDirty();
    }

    public void remove(Record r) {
        records.remove(r);
        setDirty();
    }

    /** Selftest: a record survives a save. */
    @Nullable
    static Record copy(Record r) {
        return Record.read(r.write());
    }

    private static PrefabBuildState fromNbt(CompoundTag nbt, HolderLookup.Provider lookup) {
        PrefabBuildState s = new PrefabBuildState();
        ListTag l = nbt.getList("builds", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            Record r = Record.read(l.getCompound(i));
            if (r != null) s.records.add(r);
        }
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        ListTag l = new ListTag();
        for (Record r : records) l.add(r.write());
        nbt.put("builds", l);
        return nbt;
    }
}
