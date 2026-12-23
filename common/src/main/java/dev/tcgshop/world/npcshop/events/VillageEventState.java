package dev.tcgshop.world.npcshop.events;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * 2.2.0: the village shop events of the whole server (SavedData "tcgshop_village_events", kept in the Overworld):
 * the current or last event of each shop, the Village Cups each player won per format, money waiting for players who
 * were offline when they were paid, who visited each shop (they get the announcements) and the day of each player's last
 * phone announcement (one per day at most).
 */
public final class VillageEventState extends SavedData {
    private static final Factory<VillageEventState> TYPE = new Factory<>(VillageEventState::new, VillageEventState::fromNbt, null);

    /** shop id -> its current or last event. */
    final Map<String, VillageEvent> events = new LinkedHashMap<>();
    /** player -> Village Cups won, indexed like {@link VillageEventsConfig#FORMATS}. */
    final Map<UUID, int[]> cups = new HashMap<>();
    /** player -> CobbleDollars waiting (paid while offline or without the bank). */
    final Map<UUID, Long> pending = new HashMap<>();
    /** shop id -> players who came near it. */
    final Map<String, Set<UUID>> visitors = new HashMap<>();
    /** player -> Minecraft day of their last phone announcement. */
    final Map<UUID, Long> lastPhoneDay = new HashMap<>();

    public static VillageEventState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_village_events");
    }

    @Nullable
    public VillageEvent event(String shopId) { return events.get(shopId); }

    void put(VillageEvent ev) {
        events.put(ev.shopId, ev);
        setDirty();
    }

    /** true = first time this player is recorded near this shop. */
    boolean visit(String shopId, UUID player) {
        if (!visitors.computeIfAbsent(shopId, k -> new HashSet<>()).add(player)) return false;
        setDirty();
        return true;
    }

    boolean visited(String shopId, UUID player) {
        Set<UUID> v = visitors.get(shopId);
        return v != null && v.contains(player);
    }

    public int cups(UUID player, String format) {
        int[] a = cups.get(player);
        int i = formatIndex(format);
        return a == null || i < 0 ? 0 : a[i];
    }

    void addCup(UUID player, String format) {
        int i = formatIndex(format);
        if (i < 0) return;
        cups.computeIfAbsent(player, k -> new int[VillageEventsConfig.FORMATS.length])[i]++;
        setDirty();
    }

    void addPending(UUID player, long amount) {
        if (amount <= 0) return;
        pending.merge(player, amount, Long::sum);
        setDirty();
    }

    long takePending(UUID player) {
        Long v = pending.remove(player);
        if (v != null) setDirty();
        return v == null ? 0 : v;
    }

    static int formatIndex(String format) {
        for (int i = 0; i < VillageEventsConfig.FORMATS.length; i++) if (VillageEventsConfig.FORMATS[i].equals(format)) return i;
        return -1;
    }

    // ------------------------------------------------------------------ save

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        ListTag ev = new ListTag();
        for (VillageEvent e : events.values()) ev.add(e.save());
        nbt.put("events", ev);
        CompoundTag c = new CompoundTag();
        for (Map.Entry<UUID, int[]> e : cups.entrySet()) c.putIntArray(e.getKey().toString(), e.getValue());
        nbt.put("cups", c);
        CompoundTag p = new CompoundTag();
        for (Map.Entry<UUID, Long> e : pending.entrySet()) p.putLong(e.getKey().toString(), e.getValue());
        nbt.put("pending", p);
        CompoundTag v = new CompoundTag();
        for (Map.Entry<String, Set<UUID>> e : visitors.entrySet()) {
            ListTag l = new ListTag();
            for (UUID u : e.getValue()) l.add(StringTag.valueOf(u.toString()));
            v.put(e.getKey(), l);
        }
        nbt.put("visitors", v);
        CompoundTag d = new CompoundTag();
        for (Map.Entry<UUID, Long> e : lastPhoneDay.entrySet()) d.putLong(e.getKey().toString(), e.getValue());
        nbt.put("phoneDay", d);
        return nbt;
    }

    static VillageEventState fromNbt(CompoundTag nbt, HolderLookup.Provider lookup) {
        VillageEventState st = new VillageEventState();
        ListTag ev = nbt.getList("events", Tag.TAG_COMPOUND);
        for (int i = 0; i < ev.size(); i++) {
            VillageEvent e = VillageEvent.load(ev.getCompound(i));
            if (e != null) st.events.put(e.shopId, e);
        }
        CompoundTag c = nbt.getCompound("cups");
        for (String k : c.getAllKeys()) {
            UUID u = uuid(k);
            if (u == null) continue;
            int[] a = new int[VillageEventsConfig.FORMATS.length], src = c.getIntArray(k);
            System.arraycopy(src, 0, a, 0, Math.min(a.length, src.length));
            st.cups.put(u, a);
        }
        CompoundTag p = nbt.getCompound("pending");
        for (String k : p.getAllKeys()) {
            UUID u = uuid(k);
            if (u != null && p.getLong(k) > 0) st.pending.put(u, p.getLong(k));
        }
        CompoundTag v = nbt.getCompound("visitors");
        for (String k : v.getAllKeys()) {
            ListTag l = v.getList(k, Tag.TAG_STRING);
            Set<UUID> set = new HashSet<>();
            for (int i = 0; i < l.size(); i++) {
                UUID u = uuid(l.getString(i));
                if (u != null) set.add(u);
            }
            st.visitors.put(k, set);
        }
        CompoundTag d = nbt.getCompound("phoneDay");
        for (String k : d.getAllKeys()) {
            UUID u = uuid(k);
            if (u != null) st.lastPhoneDay.put(u, d.getLong(k));
        }
        return st;
    }

    @Nullable
    private static UUID uuid(String s) {
        try { return UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }
}
