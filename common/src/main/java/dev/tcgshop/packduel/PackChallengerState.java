package dev.tcgshop.packduel;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 2.4.0 · Pack Challenger: what survives a restart. When the next one may come to each player (epoch milliseconds, so
 * sleeping or /time does not shorten it) and packs won that could not be handed over yet (the winner was dead).
 */
public final class PackChallengerState extends SavedData {
    private static final Factory<PackChallengerState> TYPE = new Factory<>(PackChallengerState::new, PackChallengerState::fromNbt, null);

    private final Map<UUID, Long> next = new HashMap<>();
    private final Map<UUID, List<String>> owed = new HashMap<>();

    public static PackChallengerState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_packchallengers");
    }

    boolean ready(UUID player) {
        Long at = next.get(player);
        return at == null || System.currentTimeMillis() >= at;
    }

    /** Never shortens a running cooldown. */
    public void cooldown(UUID player, int seconds) {
        next.merge(player, System.currentTimeMillis() + seconds * 1000L, Math::max);
        setDirty();
    }

    boolean clearCooldown(UUID player) {
        setDirty();
        return next.remove(player) != null;
    }

    void owe(UUID player, String pack) {
        owed.computeIfAbsent(player, u -> new ArrayList<>()).add(pack);
        setDirty();
    }

    boolean owesAnything() { return !owed.isEmpty(); }

    /** The packs owed to that player, taken off the books. */
    List<String> take(UUID player) {
        List<String> l = owed.remove(player);
        if (l == null) return List.of();
        setDirty();
        return l;
    }

    static PackChallengerState fromNbt(CompoundTag nbt, HolderLookup.Provider lookup) {
        PackChallengerState s = new PackChallengerState();
        CompoundTag n = nbt.getCompound("next"), o = nbt.getCompound("owed");
        long now = System.currentTimeMillis();
        for (String k : n.getAllKeys()) {
            UUID u = uuid(k);
            if (u != null && n.getLong(k) > now) s.next.put(u, n.getLong(k));
        }
        for (String k : o.getAllKeys()) {
            UUID u = uuid(k);
            List<String> l = new ArrayList<>();
            for (Tag t : o.getList(k, Tag.TAG_STRING)) l.add(t.getAsString());
            if (u != null && !l.isEmpty()) s.owed.put(u, l);
        }
        return s;
    }

    private static UUID uuid(String s) {
        try { return UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        CompoundTag n = new CompoundTag(), o = new CompoundTag();
        next.forEach((u, t) -> n.putLong(u.toString(), t));
        owed.forEach((u, l) -> {
            ListTag lt = new ListTag();
            for (String s : l) lt.add(StringTag.valueOf(s));
            o.put(u.toString(), lt);
        });
        nbt.put("next", n);
        nbt.put("owed", o);
        return nbt;
    }
}
