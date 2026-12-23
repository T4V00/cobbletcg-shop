package dev.tcgshop.world.gym;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 1.9.0 (Phase 5b): TCG Gym progress (overworld SavedData "tcgshop_tcg_gyms").
 * <ul>
 *   <li>gyms: every gym building seen so far (hydrated on its first visit): id (= the anchor's structureId), dimension,
 *   leader type, anchor, facing and the protected box.</li>
 *   <li>per player: badges (leader types), trainers beaten ("gymId#index"), gyms found, the leader retry cooldowns,
 *   the Champion of Champions flag and rewards owed while offline.</li>
 * </ul>
 */
public final class GymState extends SavedData {
    private static final Factory<GymState> TYPE = new Factory<>(GymState::new, GymState::fromNbt, null);

    public static final class Gym {
        public final String id, dim, type;
        public final BlockPos anchor;
        public final Direction facing;
        public final AABB box;

        public Gym(String id, String dim, String type, BlockPos anchor, Direction facing, AABB box) {
            this.id = id;
            this.dim = dim;
            this.type = type;
            this.anchor = anchor.immutable();
            this.facing = facing;
            this.box = box;
        }

        public BlockPos center() { return BlockPos.containing(box.getCenter()); }
    }

    public static final class Player {
        public final Set<String> badges = new LinkedHashSet<>(), beaten = new LinkedHashSet<>(), found = new LinkedHashSet<>();
        public final Map<String, Long> retryUntil = new HashMap<>();
        public final List<String> owed = new ArrayList<>();
        public boolean champion;
        public int championRuns;
    }

    private final Map<String, Gym> gyms = new LinkedHashMap<>();
    private final Map<UUID, Player> players = new HashMap<>();
    /** Gyms by dimension (protection lookups); rebuilt when a gym is added. */
    private final Map<String, List<Gym>> byDim = new HashMap<>();

    public static GymState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_tcg_gyms");
    }

    public Player of(UUID id) {
        return players.computeIfAbsent(id, k -> new Player());
    }

    @Nullable
    public Player peek(UUID id) { return players.get(id); }

    @Nullable
    public Gym gym(String id) { return gyms.get(id); }

    public Collection<Gym> gyms() { return gyms.values(); }

    public List<Gym> gymsIn(String dim) {
        List<Gym> l = byDim.get(dim);
        return l == null ? List.of() : l;
    }

    /** Registers a gym on its first visit (idempotent). */
    public Gym addGym(Gym g) {
        Gym old = gyms.get(g.id);
        if (old != null) return old;
        gyms.put(g.id, g);
        byDim.computeIfAbsent(g.dim, k -> new ArrayList<>()).add(g);
        setDirty();
        return g;
    }

    /**
     * 2.2.1: forgets a gym (staging rebuilds at the same anchor): its record, protected box and the per-player progress
     * tied to that building (trainers beaten there, found). Badges and cooldowns are per leader type and stay.
     */
    public boolean removeGym(String id) {
        Gym old = gyms.remove(id);
        if (old == null) return false;
        List<Gym> l = byDim.get(old.dim);
        if (l != null) {
            l.remove(old);
            if (l.isEmpty()) byDim.remove(old.dim);
        }
        String prefix = id + "#";
        for (Player p : players.values()) {
            p.beaten.removeIf(k -> k.startsWith(prefix));
            p.found.remove(id);
        }
        setDirty();
        return true;
    }

    // ------------------------------------------------------------------ NBT

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        ListTag gl = new ListTag();
        for (Gym g : gyms.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", g.id);
            c.putString("dim", g.dim);
            c.putString("type", g.type);
            c.putLong("anchor", g.anchor.asLong());
            c.putString("facing", g.facing.getName());
            c.putIntArray("box", new int[]{(int) g.box.minX, (int) g.box.minY, (int) g.box.minZ, (int) g.box.maxX, (int) g.box.maxY, (int) g.box.maxZ});
            gl.add(c);
        }
        nbt.put("gyms", gl);
        CompoundTag pl = new CompoundTag();
        for (Map.Entry<UUID, Player> e : players.entrySet()) {
            Player p = e.getValue();
            CompoundTag c = new CompoundTag();
            c.put("badges", strings(p.badges));
            c.put("beaten", strings(p.beaten));
            c.put("found", strings(p.found));
            c.put("owed", strings(p.owed));
            CompoundTag r = new CompoundTag();
            for (Map.Entry<String, Long> re : p.retryUntil.entrySet()) r.putLong(re.getKey(), re.getValue());
            c.put("retry", r);
            c.putBoolean("champion", p.champion);
            c.putInt("championRuns", p.championRuns);
            pl.put(e.getKey().toString(), c);
        }
        nbt.put("players", pl);
        return nbt;
    }

    private static ListTag strings(Collection<String> s) {
        ListTag l = new ListTag();
        for (String x : s) l.add(StringTag.valueOf(x));
        return l;
    }

    private static void read(ListTag l, Collection<String> into) {
        for (int i = 0; i < l.size(); i++) into.add(l.getString(i));
    }

    static GymState fromNbt(CompoundTag nbt, HolderLookup.Provider lookup) {
        GymState s = new GymState();
        ListTag gl = nbt.getList("gyms", Tag.TAG_COMPOUND);
        for (int i = 0; i < gl.size(); i++) {
            CompoundTag c = gl.getCompound(i);
            int[] b = c.getIntArray("box");
            if (b.length != 6) continue;
            Direction f = Direction.byName(c.getString("facing"));
            Gym g = new Gym(c.getString("id"), c.getString("dim"), c.getString("type"), BlockPos.of(c.getLong("anchor")),
                    f == null || f.getAxis().isVertical() ? Direction.SOUTH : f, new AABB(b[0], b[1], b[2], b[3], b[4], b[5]));
            s.gyms.put(g.id, g);
            s.byDim.computeIfAbsent(g.dim, k -> new ArrayList<>()).add(g);
        }
        CompoundTag pl = nbt.getCompound("players");
        for (String k : pl.getAllKeys()) {
            UUID id;
            try { id = UUID.fromString(k); } catch (IllegalArgumentException ex) { continue; }
            CompoundTag c = pl.getCompound(k);
            Player p = new Player();
            read(c.getList("badges", Tag.TAG_STRING), p.badges);
            read(c.getList("beaten", Tag.TAG_STRING), p.beaten);
            read(c.getList("found", Tag.TAG_STRING), p.found);
            read(c.getList("owed", Tag.TAG_STRING), p.owed);
            CompoundTag r = c.getCompound("retry");
            for (String t : r.getAllKeys()) p.retryUntil.put(t, r.getLong(t));
            p.champion = c.getBoolean("champion");
            p.championRuns = c.getInt("championRuns");
            s.players.put(id, p);
        }
        return s;
    }
}
