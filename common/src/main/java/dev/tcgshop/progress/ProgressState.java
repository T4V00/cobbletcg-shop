package dev.tcgshop.progress;

import java.util.HashMap;
import java.util.LinkedHashSet;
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

/**
 * 2.2.0: per-player progression save (SavedData "tcgshop_progress"): one-shot flags written by other systems
 * ({@link Progress#mark}), completed objectives, completed chapters, the end goal, pace data and unpaid rewards.
 */
public final class ProgressState extends SavedData {
    private static final Factory<ProgressState> TYPE = new Factory<>(ProgressState::new, ProgressState::load, null);
    public static final String NAME = "tcgshop_progress";

    public static final class P {
        /** One-shot facts ("rctgym:kanto:kanto_brock", "vevent:win:pocket", "catch:card", ...). */
        public final Set<String> flags = new LinkedHashSet<>();
        /** Completed objective ids (and the end goal id once reached). */
        public final Set<String> done = new LinkedHashSet<>();
        /** Completed chapters (kept even if a skipped objective later becomes active). */
        public final Set<Integer> chapters = new LinkedHashSet<>();
        /** In-game day of the last completed objective / of the first time the system saw the player (-1 = not yet). */
        public long lastDoneDay = -1, joinedDay = -1;
        /** Objective pinned by the player ("" = automatic next objective). */
        public String pinned = "";
        /** Highest chapter whose completion was already announced (0 = none). */
        public int chapterNotified;
        /** First evaluation done (objectives already met then were imported, see ProgressConfig.retroRewards). */
        public boolean seeded;
        /** Rewards that could not be paid yet (CobbleDollars missing or refused); retried on the next evaluation. */
        public long owed;
        /** Region of the last Cobbleverse gym beaten ("" = none). */
        public String lastRegion = "";
    }

    private final Map<UUID, P> players = new HashMap<>();

    public static ProgressState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, NAME);
    }

    public P player(UUID id) {
        return players.computeIfAbsent(id, k -> new P());
    }

    /** null if this player has no record yet. */
    public P peek(UUID id) {
        return players.get(id);
    }

    public void reset(UUID id) {
        players.remove(id);
        setDirty();
    }

    // ------------------------------------------------------------------ NBT

    public static CompoundTag write(P p) {
        CompoundTag c = new CompoundTag();
        c.put("flags", strings(p.flags));
        c.put("done", strings(p.done));
        c.putIntArray("chapters", p.chapters.stream().mapToInt(Integer::intValue).toArray());
        c.putLong("last_done", p.lastDoneDay);
        c.putLong("joined", p.joinedDay);
        c.putString("pinned", p.pinned);
        c.putInt("ch_notified", p.chapterNotified);
        c.putBoolean("seeded", p.seeded);
        c.putLong("owed", p.owed);
        c.putString("region", p.lastRegion);
        return c;
    }

    public static P read(CompoundTag c) {
        P p = new P();
        readStrings(c.getList("flags", Tag.TAG_STRING), p.flags);
        readStrings(c.getList("done", Tag.TAG_STRING), p.done);
        for (int ch : c.getIntArray("chapters")) p.chapters.add(ch);
        p.lastDoneDay = c.contains("last_done") ? c.getLong("last_done") : -1;
        p.joinedDay = c.contains("joined") ? c.getLong("joined") : -1;
        p.pinned = c.getString("pinned");
        p.chapterNotified = c.getInt("ch_notified");
        p.seeded = c.getBoolean("seeded");
        p.owed = Math.max(0, c.getLong("owed"));
        p.lastRegion = c.getString("region");
        return p;
    }

    private static ProgressState load(CompoundTag nbt, HolderLookup.Provider lookup) {
        ProgressState s = new ProgressState();
        CompoundTag all = nbt.getCompound("players");
        for (String k : all.getAllKeys()) {
            try {
                s.players.put(UUID.fromString(k), read(all.getCompound(k)));
            } catch (IllegalArgumentException ignored) { /* bad key */ }
        }
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        CompoundTag all = new CompoundTag();
        players.forEach((k, p) -> all.put(k.toString(), write(p)));
        nbt.put("players", all);
        return nbt;
    }

    private static ListTag strings(Set<String> in) {
        ListTag l = new ListTag();
        for (String s : in) l.add(StringTag.valueOf(s));
        return l;
    }

    private static void readStrings(ListTag l, Set<String> out) {
        for (int i = 0; i < l.size(); i++) {
            String s = l.getString(i);
            if (!s.isEmpty()) out.add(s);
        }
    }
}
