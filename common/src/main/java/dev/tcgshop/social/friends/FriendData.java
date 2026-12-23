package dev.tcgshop.social.friends;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 2.0.0 (Phase 6): saved state of the friends features (data/tcgshop_friends2.dat in the Overworld): per-day counters
 * (trades, gifts, shares, wonder picks; reset when the in-game day changes), gifts waiting for an offline friend, each
 * player's recent pulls (Wonder Pick pool) and a capped trade / gift log.
 */
public final class FriendData extends SavedData {
    public static final String TRADES = "trades", GIFTS = "gifts", SHARES = "shares", WONDER = "wonder";
    /** Longest log kept (newest first). */
    public static final int MAX_LOG = 300;
    /** Most pending gifts kept per recipient (more would be refused at send time). */
    public static final int MAX_PENDING = 64;

    /** A gift waiting for its recipient to join. */
    public record Pending(String fromName, UUID from, ItemStack stack) {}

    private static final Factory<FriendData> TYPE = new Factory<>(FriendData::new, FriendData::read, null);

    /** player -> (counter -> value) for {@link #counterDay}. */
    final Map<UUID, Map<String, Integer>> counters = new HashMap<>();
    long counterDay = Long.MIN_VALUE;
    final Map<UUID, List<Pending>> pending = new HashMap<>();
    final Map<UUID, Deque<String>> recent = new HashMap<>();
    final List<CompoundTag> log = new ArrayList<>();

    public static FriendData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_friends2");
    }

    // ------------------------------------------------------------------ counters (in-game day)

    private void roll(long day) {
        if (day != counterDay) {
            counters.clear();
            counterDay = day;
            setDirty();
        }
    }

    public int count(UUID p, String key, long day) {
        roll(day);
        Map<String, Integer> m = counters.get(p);
        return m == null ? 0 : m.getOrDefault(key, 0);
    }

    /** true and counted when below the cap; false (nothing counted) at the cap. */
    public boolean tryUse(UUID p, String key, long day, int cap) {
        if (count(p, key, day) >= cap) return false;
        counters.computeIfAbsent(p, k -> new HashMap<>()).merge(key, 1, Integer::sum);
        setDirty();
        return true;
    }

    public int left(UUID p, String key, long day, int cap) {
        return Math.max(0, cap - count(p, key, day));
    }

    // ------------------------------------------------------------------ pending gifts

    public int pendingCount(UUID to) {
        List<Pending> l = pending.get(to);
        return l == null ? 0 : l.size();
    }

    public void addPending(UUID to, Pending g) {
        pending.computeIfAbsent(to, k -> new ArrayList<>()).add(g);
        setDirty();
    }

    /** Removes and returns everything waiting for that player. */
    public List<Pending> drainPending(UUID to) {
        List<Pending> l = pending.remove(to);
        if (l == null) return List.of();
        setDirty();
        return l;
    }

    // ------------------------------------------------------------------ recent pulls

    public void addPull(UUID p, String cardId, int cap) {
        Deque<String> d = recent.computeIfAbsent(p, k -> new ArrayDeque<>());
        d.addFirst(cardId);
        while (d.size() > cap) d.removeLast();
        setDirty();
    }

    /** Newest first (a copy). */
    public List<String> recentPulls(UUID p) {
        Deque<String> d = recent.get(p);
        return d == null ? List.of() : new ArrayList<>(d);
    }

    // ------------------------------------------------------------------ log

    public void log(CompoundTag e) {
        log.add(0, e);
        while (log.size() > MAX_LOG) log.remove(log.size() - 1);
        setDirty();
    }

    public List<CompoundTag> log() { return log; }

    // ------------------------------------------------------------------ persistence

    private static UUID uuid(String s) {
        try { return UUID.fromString(s); } catch (Exception e) { return null; }
    }

    static FriendData read(CompoundTag nbt, HolderLookup.Provider lookup) {
        FriendData d = new FriendData();
        d.counterDay = nbt.contains("day") ? nbt.getLong("day") : Long.MIN_VALUE;
        CompoundTag c = nbt.getCompound("counters");
        for (String k : c.getAllKeys()) {
            UUID u = uuid(k);
            if (u == null) continue;
            CompoundTag m = c.getCompound(k);
            Map<String, Integer> mm = new HashMap<>();
            for (String key : m.getAllKeys()) mm.put(key, m.getInt(key));
            d.counters.put(u, mm);
        }
        CompoundTag pg = nbt.getCompound("pending");
        for (String k : pg.getAllKeys()) {
            UUID u = uuid(k);
            if (u == null) continue;
            List<Pending> l = new ArrayList<>();
            for (Tag t : pg.getList(k, Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                ItemStack st = ItemStack.parseOptional(lookup, e.getCompound("st"));
                if (st.isEmpty()) continue;
                l.add(new Pending(e.getString("n"), e.hasUUID("u") ? e.getUUID("u") : new UUID(0, 0), st));
            }
            if (!l.isEmpty()) d.pending.put(u, l);
        }
        CompoundTag rc = nbt.getCompound("recent");
        for (String k : rc.getAllKeys()) {
            UUID u = uuid(k);
            if (u == null) continue;
            Deque<String> dq = new ArrayDeque<>();
            for (Tag t : rc.getList(k, Tag.TAG_STRING)) dq.addLast(t.getAsString());
            d.recent.put(u, dq);
        }
        for (Tag t : nbt.getList("log", Tag.TAG_COMPOUND)) d.log.add((CompoundTag) t);
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        nbt.putLong("day", counterDay);
        CompoundTag c = new CompoundTag();
        counters.forEach((u, m) -> {
            CompoundTag mm = new CompoundTag();
            m.forEach(mm::putInt);
            c.put(u.toString(), mm);
        });
        nbt.put("counters", c);
        CompoundTag pg = new CompoundTag();
        pending.forEach((u, l) -> {
            ListTag lt = new ListTag();
            for (Pending g : l) {
                if (g.stack().isEmpty()) continue;
                CompoundTag e = new CompoundTag();
                e.putString("n", g.fromName());
                e.putUUID("u", g.from());
                e.put("st", g.stack().save(lookup));
                lt.add(e);
            }
            if (!lt.isEmpty()) pg.put(u.toString(), lt);
        });
        nbt.put("pending", pg);
        CompoundTag rc = new CompoundTag();
        recent.forEach((u, dq) -> {
            ListTag lt = new ListTag();
            for (String s : dq) lt.add(StringTag.valueOf(s));
            rc.put(u.toString(), lt);
        });
        nbt.put("recent", rc);
        ListTag lg = new ListTag();
        lg.addAll(log);
        nbt.put("log", lg);
        return nbt;
    }
}
