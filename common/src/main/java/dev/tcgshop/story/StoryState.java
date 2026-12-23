package dev.tcgshop.story;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 2.3.0: the story per player (overworld data/tcgshop_story.dat) plus the world's Fair Market flag.
 * <ul>
 *   <li>mode: {@link StoryLogic#UNDECIDED} / ON / OFF;</li>
 *   <li>detected + legacy: the first time the story saw the player, whether they had played before it existed;</li>
 *   <li>prologue: Prof. Oak's opening call was seen (or skipped);</li>
 *   <li>whatsNew: the update whose What's New screen was answered ("" = none);</li>
 *   <li>act: the last act announced; beats: one-time story beats already delivered (Oak calls / texts, Don's messages);</li>
 *   <li>champion: real ms of the Title Match win (0 = not yet), epilogueAt: when Oak's last call is due;</li>
 *   <li>lastTry: real ms of the last Title Match start (the retry wait).</li>
 * </ul>
 */
public final class StoryState extends SavedData {
    public static final class Entry {
        public int mode = StoryLogic.UNDECIDED;
        public boolean detected, legacy, prologue;
        /** 2.4.0: the story was rewritten; an entry without this mark heard the old prologue (story.Story#detect). */
        public boolean retold;
        /** 2.5.0: "The Reserve": the whole story is new; an entry without this mark heard an older one. */
        public boolean reserve;
        /** 2.6.0: "Don and Team Rocket", the story as it is now. */
        public boolean rocket;
        public String whatsNew = "";
        public int act = -1;
        public final Set<String> beats = new LinkedHashSet<>();
        public long champion, epilogueAt, lastTry;
        public int titleTries, titleLosses;

        public CompoundTag write() {
            CompoundTag c = new CompoundTag();
            c.putInt("mode", mode);
            c.putBoolean("det", detected);
            c.putBoolean("leg", legacy);
            c.putBoolean("pro", prologue);
            c.putBoolean("v24", retold);
            c.putBoolean("v25", reserve);
            c.putBoolean("v26", rocket);
            c.putString("wn", whatsNew);
            c.putInt("act", act);
            ListTag b = new ListTag();
            for (String s : beats) b.add(StringTag.valueOf(s));
            c.put("beats", b);
            c.putLong("champ", champion);
            c.putLong("epi", epilogueAt);
            c.putLong("try", lastTry);
            c.putInt("tries", titleTries);
            c.putInt("lost", titleLosses);
            return c;
        }

        public static Entry read(CompoundTag c) {
            Entry e = new Entry();
            e.mode = Math.max(StoryLogic.UNDECIDED, Math.min(StoryLogic.OFF, c.getInt("mode")));
            e.detected = c.getBoolean("det");
            e.legacy = c.getBoolean("leg");
            e.prologue = c.getBoolean("pro");
            e.retold = c.getBoolean("v24");
            e.reserve = c.getBoolean("v25");
            e.rocket = c.getBoolean("v26");
            e.whatsNew = c.getString("wn");
            e.act = c.contains("act") ? c.getInt("act") : -1;
            ListTag b = c.getList("beats", Tag.TAG_STRING);
            for (int i = 0; i < b.size(); i++) e.beats.add(b.getString(i));
            e.champion = c.getLong("champ");
            e.epilogueAt = c.getLong("epi");
            e.lastTry = c.getLong("try");
            e.titleTries = c.getInt("tries");
            e.titleLosses = c.getInt("lost");
            return e;
        }
    }

    private static final Factory<StoryState> TYPE = new Factory<>(StoryState::new, StoryState::fromNbt, null);

    private final Map<UUID, Entry> players = new HashMap<>();
    /** The world's Fair Market (on after the first Title Match won) and who / when opened it. */
    public boolean fairMarket;
    public String fairBy = "";
    public long fairDay = -1;

    public static StoryState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_story");
    }

    public Entry entry(UUID player) {
        return players.computeIfAbsent(player, k -> new Entry());
    }

    public @Nullable Entry existing(UUID player) {
        return players.get(player);
    }

    public void purge(UUID player) {
        if (players.remove(player) != null) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("v", 1);
        CompoundTag all = new CompoundTag();
        for (Map.Entry<UUID, Entry> e : players.entrySet()) all.put(e.getKey().toString(), e.getValue().write());
        tag.put("players", all);
        tag.putBoolean("fair", fairMarket);
        tag.putString("fairBy", fairBy);
        tag.putLong("fairDay", fairDay);
        return tag;
    }

    private static StoryState fromNbt(CompoundTag tag, HolderLookup.Provider registries) {
        StoryState s = new StoryState();
        CompoundTag all = tag.getCompound("players");
        for (String k : all.getAllKeys()) {
            try {
                s.players.put(UUID.fromString(k), Entry.read(all.getCompound(k)));
            } catch (IllegalArgumentException ignored) {
                // a broken key is skipped
            }
        }
        s.fairMarket = tag.getBoolean("fair");
        s.fairBy = tag.getString("fairBy");
        s.fairDay = tag.contains("fairDay") ? tag.getLong("fairDay") : -1;
        return s;
    }

    /** Selftest: an entry's NBT round trip. */
    public static Entry roundTrip(Entry e) {
        return Entry.read(e.write());
    }
}
