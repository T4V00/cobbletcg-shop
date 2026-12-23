package dev.tcgshop.duel.quests;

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

/** 1.8.0 (Phase 4): duel quests, first win of the day, duel pass and season rewards per player (SavedData "tcgshop_quests"). */
public final class QuestState extends SavedData {
    private static final Factory<QuestState> TYPE = new Factory<>(QuestState::new, QuestState::load, null);

    public static final class P {
        /** Real day / week the quest progress belongs to; progress per quest slot; done bits per slot. */
        public long day = -1, week = -1;
        public final int[] daily = new int[QuestDefs.DAILY], weekly = new int[QuestDefs.WEEKLY];
        public int dailyDone, weeklyDone;
        /** Real day of the last first-win pack; day and count of Easy AI matches counted. */
        public long firstWinDay = -1, easyDay = -1;
        public int easyCount;
        /** Duel pass of a season: XP and the tiers already paid. */
        public int passSeason = -1, passXp, passTier;
        /** Season of the last decided League match, the League rank after it and the counted League matches in it. */
        public int rankSeason = -1, rank, rankedPlayed;
        /** Last season whose rank reward was settled. */
        public int paidSeason = -1;
        /** 1.8.0 anti-abuse: the season's distinct League PvP opponents and League wins against the AI (counted matches only). */
        public final Set<UUID> seasonOpps = new LinkedHashSet<>();
        public int seasonAiWins;
        /** 1.8.0 anti-abuse: real day of the PvP counters and the opponent of each PvP match counted that day. */
        public long pvpDay = -1;
        public final java.util.List<UUID> pvpOpps = new java.util.ArrayList<>();
        /** Pass cosmetics already granted (later seasons pay a pack instead). */
        public final Set<String> cosmetics = new LinkedHashSet<>();
    }

    private final Map<UUID, P> players = new HashMap<>();

    public static QuestState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_quests");
    }

    public P player(UUID id) {
        return players.computeIfAbsent(id, k -> new P());
    }

    private static QuestState load(CompoundTag nbt, HolderLookup.Provider lookup) {
        QuestState s = new QuestState();
        CompoundTag all = nbt.getCompound("players");
        for (String k : all.getAllKeys()) {
            UUID id;
            try { id = UUID.fromString(k); } catch (IllegalArgumentException ex) { continue; }
            CompoundTag c = all.getCompound(k);
            P p = new P();
            p.day = c.getLong("day");
            p.week = c.getLong("week");
            int[] d = c.getIntArray("daily"), w = c.getIntArray("weekly");
            System.arraycopy(d, 0, p.daily, 0, Math.min(d.length, p.daily.length));
            System.arraycopy(w, 0, p.weekly, 0, Math.min(w.length, p.weekly.length));
            p.dailyDone = c.getInt("daily_done");
            p.weeklyDone = c.getInt("weekly_done");
            p.firstWinDay = c.getLong("first_win");
            p.easyDay = c.getLong("easy_day");
            p.easyCount = c.getInt("easy_count");
            p.passSeason = c.getInt("pass_season");
            p.passXp = c.getInt("pass_xp");
            p.passTier = c.getInt("pass_tier");
            p.rankSeason = c.getInt("rank_season");
            p.rank = c.getInt("rank");
            p.rankedPlayed = c.getInt("ranked_played");
            p.paidSeason = c.getInt("paid_season");
            ListTag cos = c.getList("cosmetics", Tag.TAG_STRING);
            for (int i = 0; i < cos.size(); i++) p.cosmetics.add(cos.getString(i));
            // 1.8.0 anti-abuse counters
            readUuids(c.getList("season_opps", Tag.TAG_STRING), p.seasonOpps);
            p.seasonAiWins = c.getInt("season_ai_wins");
            p.pvpDay = c.contains("pvp_day") ? c.getLong("pvp_day") : -1;
            readUuids(c.getList("pvp_opps", Tag.TAG_STRING), p.pvpOpps);
            s.players.put(id, p);
        }
        return s;
    }

    private static void readUuids(ListTag l, java.util.Collection<UUID> out) {
        for (int i = 0; i < l.size(); i++) {
            try { out.add(UUID.fromString(l.getString(i))); } catch (IllegalArgumentException ignored) { /* bad entry */ }
        }
    }

    private static ListTag writeUuids(java.util.Collection<UUID> in) {
        ListTag l = new ListTag();
        for (UUID u : in) l.add(StringTag.valueOf(u.toString()));
        return l;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        CompoundTag all = new CompoundTag();
        players.forEach((k, p) -> {
            CompoundTag c = new CompoundTag();
            c.putLong("day", p.day);
            c.putLong("week", p.week);
            c.putIntArray("daily", p.daily);
            c.putIntArray("weekly", p.weekly);
            c.putInt("daily_done", p.dailyDone);
            c.putInt("weekly_done", p.weeklyDone);
            c.putLong("first_win", p.firstWinDay);
            c.putLong("easy_day", p.easyDay);
            c.putInt("easy_count", p.easyCount);
            c.putInt("pass_season", p.passSeason);
            c.putInt("pass_xp", p.passXp);
            c.putInt("pass_tier", p.passTier);
            c.putInt("rank_season", p.rankSeason);
            c.putInt("rank", p.rank);
            c.putInt("ranked_played", p.rankedPlayed);
            c.putInt("paid_season", p.paidSeason);
            ListTag cos = new ListTag();
            for (String s : p.cosmetics) cos.add(StringTag.valueOf(s));
            c.put("cosmetics", cos);
            c.put("season_opps", writeUuids(p.seasonOpps)); // 1.8.0
            c.putInt("season_ai_wins", p.seasonAiWins);
            c.putLong("pvp_day", p.pvpDay);
            c.put("pvp_opps", writeUuids(p.pvpOpps));
            all.put(k.toString(), c);
        });
        nbt.put("players", all);
        return nbt;
    }
}
