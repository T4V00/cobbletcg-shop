package dev.tcgshop.scene;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 2.4.0: what the people on the phone remember of a player (overworld data/tcgshop_scenes.dat). */
public final class SceneState extends SavedData {
    public static final class Entry {
        /** "iono.told_name", "story.stance_open". */
        public final Set<String> flags = new LinkedHashSet<>();
        /** Finished scenes ("iono/arc1") -> in-game day, in the order they happened. */
        public final Map<String, Long> seen = new LinkedHashMap<>();
        /** What the player answered in a finished scene (lang keys), for the journal. */
        public final Map<String, List<String>> answers = new HashMap<>();
        /** trust, spar, mischief per partner. */
        public final Map<String, int[]> axes = new HashMap<>();
        /** The route a partner took (trust / spar / mischief), once decided. */
        public final Map<String, String> route = new HashMap<>();
        /** In-game day of the last conversation per owner, and of the last arc / route scene. */
        public final Map<String, Long> talked = new HashMap<>(), arcDay = new HashMap<>();
        /** In-game day the bond of a partner last cooled. */
        public final Map<String, Long> cooled = new HashMap<>();
        /** Silent-phone and wholesaler clocks (real ms of the last wholesaler call). */
        public long wholesalerMs;

        /** 2.6.1: every conversation of the partners was written anew. What they said before is gone, so they can be heard; who
         *  was told about Don Cobbledome and whom his people visited stays. */
        static final int VERSION = 261;

        void newTalks() {
            seen.keySet().removeIf(k -> partner(k, '/') && !k.endsWith("/" + Scenes.DON) && !k.endsWith("/" + Scenes.TURN));
            answers.keySet().removeIf(k -> partner(k, '/'));
            flags.removeIf(f -> partner(f, '.') && !f.endsWith(".told"));
            arcDay.clear();
        }

        private static boolean partner(String key, char sep) {
            int i = key.indexOf(sep);
            String owner = i < 0 ? key : key.substring(0, i);
            return !owner.equals(Scenes.STORY) && !owner.equals(Scenes.WHOLESALER);
        }

        public int[] axes(String owner) {
            return axes.computeIfAbsent(owner, k -> new int[3]);
        }

        public CompoundTag write() {
            CompoundTag t = new CompoundTag();
            t.putInt("v", VERSION);
            t.put("flags", list(flags));
            ListTag s = new ListTag();
            for (Map.Entry<String, Long> e : seen.entrySet()) {
                CompoundTag c = new CompoundTag();
                c.putString("k", e.getKey());
                c.putLong("d", e.getValue());
                List<String> a = answers.get(e.getKey());
                if (a != null && !a.isEmpty()) c.put("a", list(a));
                s.add(c);
            }
            t.put("seen", s);
            CompoundTag ax = new CompoundTag();
            axes.forEach((k, v) -> ax.putIntArray(k, v));
            t.put("axes", ax);
            CompoundTag r = new CompoundTag();
            route.forEach(r::putString);
            t.put("route", r);
            t.put("talked", longs(talked));
            t.put("arc", longs(arcDay));
            t.put("cool", longs(cooled));
            t.putLong("wh", wholesalerMs);
            return t;
        }

        public static Entry read(CompoundTag t) {
            Entry e = new Entry();
            e.flags.addAll(strings(t.getList("flags", Tag.TAG_STRING)));
            ListTag s = t.getList("seen", Tag.TAG_COMPOUND);
            for (int i = 0; i < s.size(); i++) {
                CompoundTag c = s.getCompound(i);
                e.seen.put(c.getString("k"), c.getLong("d"));
                if (c.contains("a")) e.answers.put(c.getString("k"), strings(c.getList("a", Tag.TAG_STRING)));
            }
            CompoundTag ax = t.getCompound("axes");
            for (String k : ax.getAllKeys()) {
                int[] v = ax.getIntArray(k);
                if (v.length == 3) e.axes.put(k, v.clone());
            }
            CompoundTag r = t.getCompound("route");
            for (String k : r.getAllKeys()) e.route.put(k, r.getString(k));
            longs(t.getCompound("talked"), e.talked);
            longs(t.getCompound("arc"), e.arcDay);
            longs(t.getCompound("cool"), e.cooled);
            e.wholesalerMs = t.getLong("wh");
            if (t.getInt("v") < VERSION) e.newTalks();
            return e;
        }

        private static ListTag list(Iterable<String> in) {
            ListTag l = new ListTag();
            for (String x : in) l.add(StringTag.valueOf(x));
            return l;
        }

        private static List<String> strings(ListTag l) {
            List<String> out = new ArrayList<>();
            for (int i = 0; i < l.size(); i++) out.add(l.getString(i));
            return out;
        }

        private static CompoundTag longs(Map<String, Long> m) {
            CompoundTag t = new CompoundTag();
            m.forEach(t::putLong);
            return t;
        }

        private static void longs(CompoundTag t, Map<String, Long> m) {
            for (String k : t.getAllKeys()) m.put(k, t.getLong(k));
        }
    }

    private static final Factory<SceneState> TYPE = new Factory<>(SceneState::new, SceneState::fromNbt, null);
    private final Map<UUID, Entry> players = new HashMap<>();

    public static SceneState get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_scenes");
    }

    public Entry entry(UUID u) {
        return players.computeIfAbsent(u, k -> new Entry());
    }

    public @Nullable Entry existing(UUID u) {
        return players.get(u);
    }

    public void purge(UUID u) {
        if (players.remove(u) != null) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        players.forEach((k, v) -> all.put(k.toString(), v.write()));
        tag.put("players", all);
        return tag;
    }

    private static SceneState fromNbt(CompoundTag tag, HolderLookup.Provider registries) {
        SceneState s = new SceneState();
        CompoundTag all = tag.getCompound("players");
        for (String k : all.getAllKeys()) {
            try {
                s.players.put(UUID.fromString(k), Entry.read(all.getCompound(k)));
            } catch (IllegalArgumentException ignored) {
                // a broken key is skipped
            }
        }
        return s;
    }
}
