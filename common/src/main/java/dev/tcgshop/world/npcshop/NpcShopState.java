package dev.tcgshop.world.npcshop;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0: the village card shops of one dimension (SavedData "tcgshop_npc_shops"). A shop is recorded the first time a
 * player comes within 96 blocks of its anchor (NpcShops' anchor handler) and hydrated (fixtures + stock) within
 * NpcShopConfig.hydrateRadius. Keeper and guards are never saved (noSave entity types): only their UUIDs live here,
 * and the handler spawns them again when needed. The overworld's instance also holds the per-player visit sets.
 */
public final class NpcShopState extends SavedData {
    /** Owner sentinel of the NPC shops' displays: money paid there goes nowhere. */
    public static final UUID NPC_SHOP_UUID = UUID.nameUUIDFromBytes("tcgshop:npc_shop".getBytes(StandardCharsets.UTF_8));

    /** One shopkeeper offer: "sealed:<kind>:<set>", "box:<set>", "lep" or "promo:<card id>"; price factor in permille; copies left (-1 = unlimited). */
    public static final class Offer {
        public final String spec;
        public final int factorPermille;
        public int left;

        public Offer(String spec, int factorPermille, int left) {
            this.spec = spec;
            this.factorPermille = factorPermille;
            this.left = left;
        }
    }

    public static final class Shop {
        public final String id, designId;
        public final BlockPos anchor;
        public final Direction facing;
        public final AABB box;
        public final long seed;
        public boolean hydrated;
        public long nextRestock, alarmSince, crimeSceneUntil;
        @Nullable public UUID alarmThief, keeper;
        public final List<UUID> guards = new ArrayList<>();
        public BlockPos door, reinforce;
        public final List<BlockPos> guardSpots = new ArrayList<>();
        // 1.9.0: extra data (not part of the shared contract)
        public String nameKey = "", archetype = "", theme = "", focus = "";
        public int restocks;
        @Nullable public BlockPos keeperPos;
        public final List<BlockPos> doors = new ArrayList<>(), signs = new ArrayList<>(), displays = new ArrayList<>();
        public final List<Offer> offers = new ArrayList<>();
        /** Game time a player was last within the despawn radius (not saved). */
        public transient long lastSeen;

        public Shop(String id, String designId, BlockPos anchor, Direction facing, AABB box, long seed) {
            this.id = id;
            this.designId = designId;
            this.anchor = anchor.immutable();
            this.facing = facing;
            this.box = box;
            this.seed = seed;
            this.door = anchor;
            this.reinforce = anchor;
        }

        /** Inside the shop's box (min inclusive, max exclusive) grown by `grow` blocks. */
        public boolean contains(BlockPos p, int grow) {
            return p.getX() >= box.minX - grow && p.getX() < box.maxX + grow && p.getY() >= box.minY - grow && p.getY() < box.maxY + grow
                    && p.getZ() >= box.minZ - grow && p.getZ() < box.maxZ + grow;
        }

        public boolean alarmed() { return alarmSince > 0; }

        CompoundTag save() {
            CompoundTag c = new CompoundTag();
            c.putString("id", id);
            c.putString("design", designId);
            c.putLong("anchor", anchor.asLong());
            c.putString("facing", facing.getSerializedName());
            c.putIntArray("box", new int[]{Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ), Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ)});
            c.putLong("seed", seed);
            c.putBoolean("hydrated", hydrated);
            c.putLong("nextRestock", nextRestock);
            c.putLong("alarmSince", alarmSince);
            c.putLong("crimeUntil", crimeSceneUntil);
            if (alarmThief != null) c.putUUID("thief", alarmThief);
            if (keeper != null) c.putUUID("keeper", keeper);
            ListTag g = new ListTag();
            for (UUID u : guards) g.add(StringTag.valueOf(u.toString()));
            c.put("guards", g);
            c.putLong("door", door.asLong());
            c.putLong("reinforce", reinforce.asLong());
            c.put("guardSpots", posList(guardSpots));
            c.putString("name", nameKey);
            c.putString("arch", archetype);
            c.putString("theme", theme);
            c.putString("focus", focus);
            c.putInt("restocks", restocks);
            if (keeperPos != null) c.putLong("keeperPos", keeperPos.asLong());
            c.put("doors", posList(doors));
            c.put("signs", posList(signs));
            c.put("displays", posList(displays));
            ListTag o = new ListTag();
            for (Offer of : offers) {
                CompoundTag t = new CompoundTag();
                t.putString("s", of.spec);
                t.putInt("f", of.factorPermille);
                t.putInt("l", of.left);
                o.add(t);
            }
            c.put("offers", o);
            return c;
        }

        static Shop load(CompoundTag c) {
            int[] b = c.getIntArray("box");
            BlockPos anchor = BlockPos.of(c.getLong("anchor"));
            AABB box = b.length == 6 ? new AABB(b[0], b[1], b[2], b[3], b[4], b[5]) : new AABB(anchor);
            Direction f = Direction.byName(c.getString("facing"));
            Shop s = new Shop(c.getString("id"), c.getString("design"), anchor, f == null || f.getAxis().isVertical() ? Direction.SOUTH : f, box, c.getLong("seed"));
            s.hydrated = c.getBoolean("hydrated");
            s.nextRestock = c.getLong("nextRestock");
            s.alarmSince = c.getLong("alarmSince");
            s.crimeSceneUntil = c.getLong("crimeUntil");
            s.alarmThief = c.hasUUID("thief") ? c.getUUID("thief") : null;
            s.keeper = c.hasUUID("keeper") ? c.getUUID("keeper") : null;
            ListTag g = c.getList("guards", Tag.TAG_STRING);
            for (int i = 0; i < g.size(); i++) {
                try { s.guards.add(UUID.fromString(g.getString(i))); } catch (IllegalArgumentException ignored) {}
            }
            s.door = c.contains("door") ? BlockPos.of(c.getLong("door")) : anchor;
            s.reinforce = c.contains("reinforce") ? BlockPos.of(c.getLong("reinforce")) : s.door;
            readPos(c.getList("guardSpots", Tag.TAG_LONG), s.guardSpots);
            s.nameKey = c.getString("name");
            s.archetype = c.getString("arch");
            s.theme = c.getString("theme");
            s.focus = c.getString("focus");
            s.restocks = c.getInt("restocks");
            s.keeperPos = c.contains("keeperPos") ? BlockPos.of(c.getLong("keeperPos")) : null;
            readPos(c.getList("doors", Tag.TAG_LONG), s.doors);
            readPos(c.getList("signs", Tag.TAG_LONG), s.signs);
            readPos(c.getList("displays", Tag.TAG_LONG), s.displays);
            ListTag o = c.getList("offers", Tag.TAG_COMPOUND);
            for (int i = 0; i < o.size(); i++) {
                CompoundTag t = o.getCompound(i);
                s.offers.add(new Offer(t.getString("s"), t.getInt("f"), t.getInt("l")));
            }
            return s;
        }

        private static ListTag posList(List<BlockPos> l) {
            ListTag t = new ListTag();
            for (BlockPos p : l) t.add(LongTag.valueOf(p.asLong()));
            return t;
        }

        private static void readPos(ListTag t, List<BlockPos> out) {
            for (int i = 0; i < t.size(); i++) if (t.get(i) instanceof LongTag lt) out.add(BlockPos.of(lt.getAsLong()));
        }
    }

    private static final Factory<NpcShopState> TYPE = new Factory<>(NpcShopState::new, NpcShopState::fromNbt, null);

    private final Map<String, Shop> shops = new LinkedHashMap<>();
    /** Chunk (ChunkPos.asLong) -> shops whose box grown by 1 touches it. Rebuilt from {@link #shops}, never saved. */
    private final Map<Long, List<Shop>> byChunk = new HashMap<>();
    /** Overworld instance only: shop ids each player has visited (any dimension). */
    private final Map<UUID, Set<String>> visits = new HashMap<>();
    /** The level this state belongs to (set by {@link #get}); used by the alarm effects. */
    @Nullable private transient ServerLevel level;

    public static NpcShopState get(ServerLevel w) {
        NpcShopState s = w.getDataStorage().computeIfAbsent(TYPE, "tcgshop_npc_shops");
        s.level = w;
        return s;
    }

    // ------------------------------------------------------------------ lookups

    @Nullable
    public Shop shopAt(BlockPos pos) {
        List<Shop> l = byChunk.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (l == null) return null;
        for (Shop s : l) if (s.contains(pos, 1)) return s;
        return null;
    }

    public boolean isShopBlock(BlockPos pos) {
        List<Shop> l = byChunk.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (l == null) return false;
        for (Shop s : l) if (s.contains(pos, 0)) return true;
        return false;
    }

    /** Shops whose box intersects the area (for the ProtectedBoxes provider; walks only the chunks the area covers). */
    public void collect(AABB area, List<Shop> out) {
        int x0 = Mth.floor(area.minX) >> 4, x1 = Mth.floor(area.maxX) >> 4, z0 = Mth.floor(area.minZ) >> 4, z1 = Mth.floor(area.maxZ) >> 4;
        if ((long) (x1 - x0 + 1) * (z1 - z0 + 1) > 4096) { // huge area: walk the (few) shops instead
            for (Shop s : shops.values()) if (s.box.intersects(area)) out.add(s);
            return;
        }
        for (int cx = x0; cx <= x1; cx++)
            for (int cz = z0; cz <= z1; cz++) {
                List<Shop> l = byChunk.get(ChunkPos.asLong(cx, cz));
                if (l == null) continue;
                for (Shop s : l) if (s.box.intersects(area) && !out.contains(s)) out.add(s);
            }
    }

    @Nullable
    public Shop byId(String id) { return shops.get(id); }

    public Collection<Shop> all() { return Collections.unmodifiableCollection(shops.values()); }

    /** Records a shop (first sight). Replaces nothing: an existing id is returned unchanged. */
    public Shop add(Shop s) {
        Shop old = shops.get(s.id);
        if (old != null) return old;
        shops.put(s.id, s);
        index(s);
        setDirty();
        return s;
    }

    /** Selftest cleanup. */
    void remove(String id) {
        Shop s = shops.remove(id);
        if (s == null) return;
        byChunk.values().forEach(l -> l.remove(s));
        byChunk.values().removeIf(List::isEmpty);
        setDirty();
    }

    private void index(Shop s) {
        int x0 = (Mth.floor(s.box.minX) - 1) >> 4, x1 = (Mth.floor(s.box.maxX) + 1) >> 4;
        int z0 = (Mth.floor(s.box.minZ) - 1) >> 4, z1 = (Mth.floor(s.box.maxZ) + 1) >> 4;
        for (int cx = x0; cx <= x1; cx++)
            for (int cz = z0; cz <= z1; cz++) byChunk.computeIfAbsent(ChunkPos.asLong(cx, cz), k -> new ArrayList<>(1)).add(s);
    }

    // ------------------------------------------------------------------ alarm / crime scene / guards

    /** Idempotent: the keeper shouts, the doors open and the guards are spawned if absent. */
    public void raiseAlarm(String shopId, UUID thief, long gameTime) {
        Shop s = shops.get(shopId);
        if (s == null) return;
        boolean fresh = !s.alarmed() || !thief.equals(s.alarmThief);
        if (!s.alarmed()) s.alarmSince = Math.max(1, gameTime);
        s.alarmThief = thief;
        setDirty();
        if (level != null) NpcShops.onAlarm(level, s, fresh);
    }

    public void clearAlarm(String shopId) {
        Shop s = shops.get(shopId);
        if (s == null || !s.alarmed()) return;
        s.alarmSince = 0;
        s.alarmThief = null;
        setDirty();
        if (level != null) NpcShops.onAlarmCleared(level, s);
    }

    /** No sales, keeper gone, a "crime scene" sign until that game time. */
    public void setCrimeScene(String shopId, long untilGameTime) {
        Shop s = shops.get(shopId);
        if (s == null) return;
        s.crimeSceneUntil = untilGameTime;
        setDirty();
        if (level != null) NpcShops.onCrimeScene(level, s);
    }

    public boolean isClosed(String shopId, long gameTime) {
        Shop s = shops.get(shopId);
        return s != null && s.crimeSceneUntil > gameTime;
    }

    public void addGuard(String shopId, UUID guard) {
        Shop s = shops.get(shopId);
        if (s == null || s.guards.contains(guard)) return;
        s.guards.add(guard);
        setDirty();
    }

    public void removeGuard(String shopId, UUID guard) {
        Shop s = shops.get(shopId);
        if (s != null && s.guards.remove(guard)) setDirty();
    }

    // ------------------------------------------------------------------ visits (overworld instance)

    /** Records a visit; returns the player's new number of visited shops, or -1 if this one was already visited. */
    public int visit(UUID player, String shopId) {
        Set<String> v = visits.computeIfAbsent(player, k -> new HashSet<>());
        if (!v.add(shopId)) return -1;
        setDirty();
        return v.size();
    }

    public int visited(UUID player) {
        Set<String> v = visits.get(player);
        return v == null ? 0 : v.size();
    }

    // ------------------------------------------------------------------ save

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        ListTag l = new ListTag();
        for (Shop s : shops.values()) l.add(s.save());
        nbt.put("shops", l);
        CompoundTag v = new CompoundTag();
        for (Map.Entry<UUID, Set<String>> e : visits.entrySet()) {
            ListTag ids = new ListTag();
            for (String id : e.getValue()) ids.add(StringTag.valueOf(id));
            v.put(e.getKey().toString(), ids);
        }
        nbt.put("visits", v);
        return nbt;
    }

    private static NpcShopState fromNbt(CompoundTag nbt, HolderLookup.Provider lookup) {
        NpcShopState st = new NpcShopState();
        ListTag l = nbt.getList("shops", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            Shop s = Shop.load(l.getCompound(i));
            if (s.id.isEmpty() || st.shops.containsKey(s.id)) continue;
            st.shops.put(s.id, s);
            st.index(s);
        }
        CompoundTag v = nbt.getCompound("visits");
        for (String k : v.getAllKeys()) {
            try {
                UUID u = UUID.fromString(k);
                ListTag ids = v.getList(k, Tag.TAG_STRING);
                Set<String> set = new HashSet<>();
                for (int i = 0; i < ids.size(); i++) set.add(ids.getString(i));
                st.visits.put(u, set);
            } catch (IllegalArgumentException ignored) {}
        }
        return st;
    }
}
