package dev.tcgshop.world.tower;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 1.9.0 (Phase 5): TCG Towers of one dimension (SavedData "tcgshop_towers"). Per tower (id = the anchor's
 * structureId()): where it is, whether its vault was hydrated, who claimed the vault card, and per player a bitmask of
 * cleared floors (bit n-1 = floor n) plus the end of the loss cooldown (game time).
 */
public final class TowerState extends SavedData {
    public static final String NAME = "tcgshop_towers";
    public static final int FLOORS = 5, ALL = (1 << FLOORS) - 1;
    private static final Factory<TowerState> TYPE = new Factory<>(TowerState::new, TowerState::fromNbt, null);

    public static final class Progress {
        public int mask;
        public long lossUntil;
    }

    public static final class Tower {
        public final String id, designId;
        public final BlockPos anchor;
        public final Direction facing;
        public final long seed;
        public final AABB box;
        public boolean hydrated, prizeTaken;
        public final Set<UUID> claimed = new HashSet<>();
        final Map<UUID, Progress> players = new HashMap<>();

        Tower(String id, String designId, BlockPos anchor, Direction facing, long seed, AABB box) {
            this.id = id;
            this.designId = designId;
            this.anchor = anchor.immutable();
            this.facing = facing;
            this.seed = seed;
            this.box = box;
        }

        public Progress of(UUID p) { return players.computeIfAbsent(p, k -> new Progress()); }

        @Nullable public Progress peek(UUID p) { return players.get(p); }

        public int mask(UUID p) {
            Progress pr = players.get(p);
            return pr == null ? 0 : pr.mask;
        }

        public boolean contains(BlockPos p) {
            return p.getX() >= box.minX && p.getX() < box.maxX && p.getY() >= box.minY && p.getY() < box.maxY
                    && p.getZ() >= box.minZ && p.getZ() < box.maxZ;
        }
    }

    private final Map<String, Tower> towers = new LinkedHashMap<>();

    public static TowerState get(ServerLevel w) {
        return w.getDataStorage().computeIfAbsent(TYPE, NAME);
    }

    // ------------------------------------------------------------------ pure rules (selftest)

    public static boolean has(int mask, int floor) {
        return floor <= 0 || floor <= FLOORS && (mask & (1 << (floor - 1))) != 0;
    }

    public static int with(int mask, int floor) {
        return floor < 1 || floor > FLOORS ? mask : mask | (1 << (floor - 1));
    }

    public static boolean all(int mask) {
        return (mask & ALL) == ALL;
    }

    /** First floor not cleared yet (1..5), or 6 when all are. */
    public static int next(int mask) {
        for (int f = 1; f <= FLOORS; f++) if (!has(mask, f)) return f;
        return FLOORS + 1;
    }

    public static int count(int mask) {
        return Integer.bitCount(mask & ALL);
    }

    /** Vault rule: per_player = everyone who cleared all claims once; first_only = only while nobody took it. */
    public static boolean mayClaim(boolean firstOnly, boolean clearedAll, boolean claimedByMe, boolean taken) {
        if (!clearedAll || claimedByMe) return false;
        return !firstOnly || !taken;
    }

    // ------------------------------------------------------------------ towers

    public static boolean clearedAll(ServerLevel w, String towerId, UUID p) {
        Tower t = get(w).byId(towerId);
        return t != null && all(t.mask(p));
    }

    @Nullable public Tower byId(String id) { return towers.get(id); }

    public Collection<Tower> all() { return Collections.unmodifiableCollection(towers.values()); }

    /** The tower whose box contains pos (few towers per dimension: a plain scan). */
    @Nullable
    public Tower towerAt(BlockPos pos) {
        for (Tower t : towers.values()) if (t.contains(pos)) return t;
        return null;
    }

    public Tower add(String id, String designId, BlockPos anchor, Direction facing, long seed, AABB box) {
        Tower t = towers.get(id);
        if (t != null) return t;
        t = new Tower(id, designId, anchor, facing, seed, box);
        towers.put(id, t);
        setDirty();
        return t;
    }

    /** Selftest cleanup. */
    public void remove(String id) {
        if (towers.remove(id) != null) setDirty();
    }

    // ------------------------------------------------------------------ save

    private static TowerState fromNbt(CompoundTag nbt, HolderLookup.Provider lookup) {
        TowerState st = new TowerState();
        ListTag list = nbt.getList("towers", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            Direction f = Direction.byName(c.getString("facing"));
            ListTag b = c.getList("box", Tag.TAG_DOUBLE);
            if (b.size() != 6) continue;
            AABB box = new AABB(b.getDouble(0), b.getDouble(1), b.getDouble(2), b.getDouble(3), b.getDouble(4), b.getDouble(5));
            Tower t = new Tower(c.getString("id"), c.getString("design"), BlockPos.of(c.getLong("anchor")),
                    f == null || f.getAxis().isVertical() ? Direction.SOUTH : f, c.getLong("seed"), box);
            t.hydrated = c.getBoolean("hydrated");
            t.prizeTaken = c.getBoolean("prize_taken");
            ListTag cl = c.getList("claimed", Tag.TAG_STRING);
            for (int k = 0; k < cl.size(); k++) {
                try { t.claimed.add(UUID.fromString(cl.getString(k))); } catch (IllegalArgumentException ignored) { /* bad id */ }
            }
            CompoundTag ps = c.getCompound("players");
            for (String k : ps.getAllKeys()) {
                UUID u;
                try { u = UUID.fromString(k); } catch (IllegalArgumentException ex) { continue; }
                CompoundTag pc = ps.getCompound(k);
                Progress pr = new Progress();
                pr.mask = pc.getInt("mask") & ALL;
                pr.lossUntil = pc.getLong("loss_until");
                t.players.put(u, pr);
            }
            if (!t.id.isEmpty()) st.towers.put(t.id, t);
        }
        return st;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        ListTag list = new ListTag();
        for (Tower t : towers.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", t.id);
            c.putString("design", t.designId);
            c.putLong("anchor", t.anchor.asLong());
            c.putString("facing", t.facing.getName());
            c.putLong("seed", t.seed);
            ListTag b = new ListTag();
            for (double d : new double[]{t.box.minX, t.box.minY, t.box.minZ, t.box.maxX, t.box.maxY, t.box.maxZ})
                b.add(net.minecraft.nbt.DoubleTag.valueOf(d));
            c.put("box", b);
            c.putBoolean("hydrated", t.hydrated);
            c.putBoolean("prize_taken", t.prizeTaken);
            ListTag cl = new ListTag();
            for (UUID u : t.claimed) cl.add(StringTag.valueOf(u.toString()));
            c.put("claimed", cl);
            CompoundTag ps = new CompoundTag();
            t.players.forEach((u, pr) -> {
                if (pr.mask == 0 && pr.lossUntil == 0) return;
                CompoundTag pc = new CompoundTag();
                pc.putInt("mask", pr.mask);
                pc.putLong("loss_until", pr.lossUntil);
                ps.put(u.toString(), pc);
            });
            c.put("players", ps);
            list.add(c);
        }
        nbt.put("towers", list);
        return nbt;
    }
}
