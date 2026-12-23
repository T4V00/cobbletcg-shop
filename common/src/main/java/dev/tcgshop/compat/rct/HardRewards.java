package dev.tcgshop.compat.rct;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 2.2.0: Hard Mode rewards (overworld SavedData "tcgshop_rct_hard"). paid = the leaders each player was already paid
 * for (the $50,000 + Gym Leader Card come ONCE per leader per player); owed = CobbleDollars that could not be paid at
 * the time (no CobbleDollars bank), paid on the next join.
 */
public final class HardRewards extends SavedData {
    private static final Factory<HardRewards> TYPE = new Factory<>(HardRewards::new, HardRewards::load, null);
    public static final String NAME = "tcgshop_rct_hard";

    final Map<UUID, Set<String>> paid = new HashMap<>();
    final Map<UUID, Long> owed = new HashMap<>();

    public static HardRewards get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, NAME);
    }

    /** True the FIRST time this player claims this leader (then it is recorded); false on every later call. */
    public boolean claim(UUID player, String trainerId) {
        boolean fresh = paid.computeIfAbsent(player, k -> new LinkedHashSet<>()).add(trainerId);
        if (fresh) setDirty();
        return fresh;
    }

    public boolean claimed(UUID player, String trainerId) {
        Set<String> s = paid.get(player);
        return s != null && s.contains(trainerId);
    }

    /** Leaders (of the 32) this player was paid for. */
    public int count(UUID player) {
        Set<String> s = paid.get(player);
        if (s == null) return 0;
        int n = 0;
        for (String id : s) if (RctGyms.isLeader(id)) n++;
        return n;
    }

    public void addOwed(UUID player, long amount) {
        if (amount <= 0) return;
        owed.merge(player, amount, Long::sum);
        setDirty();
    }

    public long peekOwed(UUID player) {
        return owed.getOrDefault(player, 0L);
    }

    /** Returns and clears what this player is owed. */
    public long takeOwed(UUID player) {
        Long v = owed.remove(player);
        if (v != null) setDirty();
        return v == null ? 0 : v;
    }

    // ------------------------------------------------------------------ NBT

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        return write(nbt);
    }

    CompoundTag write(CompoundTag nbt) {
        CompoundTag ps = new CompoundTag();
        for (Map.Entry<UUID, Set<String>> e : paid.entrySet()) {
            ListTag l = new ListTag();
            for (String s : e.getValue()) l.add(StringTag.valueOf(s));
            ps.put(e.getKey().toString(), l);
        }
        nbt.put("paid", ps);
        CompoundTag ow = new CompoundTag();
        for (Map.Entry<UUID, Long> e : owed.entrySet()) ow.putLong(e.getKey().toString(), e.getValue());
        nbt.put("owed", ow);
        nbt.putInt("version", 1);
        return nbt;
    }

    static HardRewards load(CompoundTag nbt, HolderLookup.Provider lookup) {
        return read(nbt);
    }

    static HardRewards read(CompoundTag nbt) {
        HardRewards r = new HardRewards();
        CompoundTag ps = nbt.getCompound("paid");
        for (String k : ps.getAllKeys()) {
            UUID id;
            try { id = UUID.fromString(k); } catch (IllegalArgumentException e) { continue; }
            Set<String> s = new LinkedHashSet<>();
            for (Tag t : ps.getList(k, Tag.TAG_STRING)) s.add(t.getAsString());
            if (!s.isEmpty()) r.paid.put(id, s);
        }
        CompoundTag ow = nbt.getCompound("owed");
        for (String k : ow.getAllKeys()) {
            try {
                long v = ow.getLong(k);
                if (v > 0) r.owed.put(UUID.fromString(k), v);
            } catch (IllegalArgumentException ignored) {
                // bad key
            }
        }
        return r;
    }
}
