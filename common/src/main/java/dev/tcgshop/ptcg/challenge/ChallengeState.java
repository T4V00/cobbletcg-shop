package dev.tcgshop.ptcg.challenge;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 1.8.0: PvE challenge progress (overworld SavedData "tcgshop_challenges"): per player the clears of each challenge,
 * the run in progress, Challenger win streak / best streak / challengers beaten, and rewards owed while offline.
 */
public final class ChallengeState extends SavedData {
    private static final Factory<ChallengeState> TYPE = new Factory<>(ChallengeState::new, ChallengeState::fromNbt, null);

    /** A run in progress. token: changes with every game so a stale hook is ignored. */
    public static final class Run {
        public String def = "";
        public int stage, game, wins, losses, token;
        public long fee;
        /** Challenger runs: the week and the challenger id. */
        public long week = -1;
        public String challenger = "";
        /**
         * A game is being played. 1.8.0: saved, so a game cut by a server stop or crash (no LEAVE, no result) is counted
         * as a loss when the player next joins instead of being replayed for free.
         */
        public boolean playing;
        /** 1.8.0: a game of this run got a result (win, loss, draw or aborted after it started): the entry fee is no longer refunded. */
        public boolean started;
        /** Server tick at which the next game starts by itself (0 = waits for the player). */
        public transient long nextAt;

        /** 1.8.0: nothing happened yet in this run (no game reached a result): the entry fee can still be refunded. */
        public boolean untouched() {
            return !started && stage == 0 && game == 0 && wins == 0 && losses == 0;
        }

        CompoundTag save() {
            CompoundTag c = new CompoundTag();
            c.putString("def", def);
            c.putInt("stage", stage);
            c.putInt("game", game);
            c.putInt("wins", wins);
            c.putInt("losses", losses);
            c.putInt("token", token);
            c.putLong("fee", fee);
            c.putLong("week", week);
            c.putString("challenger", challenger);
            if (playing) c.putBoolean("playing", true); // 1.8.0
            if (started) c.putBoolean("started", true);
            return c;
        }

        static Run load(CompoundTag c) {
            Run r = new Run();
            r.def = c.getString("def");
            r.stage = c.getInt("stage");
            r.game = c.getInt("game");
            r.wins = c.getInt("wins");
            r.losses = c.getInt("losses");
            r.token = c.getInt("token");
            r.fee = c.getLong("fee");
            r.week = c.contains("week") ? c.getLong("week") : -1;
            r.challenger = c.getString("challenger");
            r.playing = c.getBoolean("playing"); // 1.8.0: a game cut by a stop / crash (settled as a loss on join)
            r.started = c.getBoolean("started");
            return r;
        }
    }

    public static final class Player {
        /** Clears per challenge id. */
        public final Map<String, Integer> clears = new LinkedHashMap<>();
        /** Week of the last clear per challenge (event challenges pay once per week). */
        public final Map<String, Long> clearedWeek = new HashMap<>();
        @Nullable public Run run;
        public int streak, bestStreak, challengerWins;
        public long challengerWeek = -1;
        /** Ids of the ladder's challengers beaten at least once. */
        public final Set<String> beaten = new LinkedHashSet<>();
        /** Challenge ids whose rewards are owed (cleared while offline); 1.8.0: also "refund|&lt;amount&gt;" entry fees owed back. */
        public final Set<String> owed = new LinkedHashSet<>();

        public int clears(String id) { return clears.getOrDefault(id, 0); }
    }

    private final Map<UUID, Player> players = new HashMap<>();

    public static ChallengeState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_challenges");
    }

    public Player of(UUID id) {
        return players.computeIfAbsent(id, k -> new Player());
    }

    @Nullable
    public Player peek(UUID id) { return players.get(id); }

    public Map<UUID, Player> all() { return players; }

    /** Challenger win streak (for the Ranking app). */
    public int streak(UUID id) {
        Player p = players.get(id);
        return p == null ? 0 : p.streak;
    }

    public int bestStreak(UUID id) {
        Player p = players.get(id);
        return p == null ? 0 : p.bestStreak;
    }

    private static ChallengeState fromNbt(CompoundTag nbt, HolderLookup.Provider lookup) {
        ChallengeState st = new ChallengeState();
        CompoundTag ps = nbt.getCompound("players");
        for (String k : ps.getAllKeys()) {
            UUID id;
            try { id = UUID.fromString(k); } catch (IllegalArgumentException ex) { continue; }
            CompoundTag c = ps.getCompound(k);
            Player p = new Player();
            CompoundTag cl = c.getCompound("clears");
            for (String d : cl.getAllKeys()) p.clears.put(d, cl.getInt(d));
            CompoundTag cw = c.getCompound("cleared_week");
            for (String d : cw.getAllKeys()) p.clearedWeek.put(d, cw.getLong(d));
            if (c.contains("run")) p.run = Run.load(c.getCompound("run"));
            p.streak = c.getInt("streak");
            p.bestStreak = c.getInt("best_streak");
            p.challengerWins = c.getInt("challenger_wins");
            p.challengerWeek = c.contains("challenger_week") ? c.getLong("challenger_week") : -1;
            ListTag b = c.getList("beaten", Tag.TAG_STRING);
            for (int i = 0; i < b.size(); i++) p.beaten.add(b.getString(i));
            ListTag o = c.getList("owed", Tag.TAG_STRING);
            for (int i = 0; i < o.size(); i++) p.owed.add(o.getString(i));
            st.players.put(id, p);
        }
        return st;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        CompoundTag ps = new CompoundTag();
        players.forEach((k, p) -> {
            CompoundTag c = new CompoundTag();
            CompoundTag cl = new CompoundTag();
            p.clears.forEach(cl::putInt);
            c.put("clears", cl);
            CompoundTag cw = new CompoundTag();
            p.clearedWeek.forEach(cw::putLong);
            c.put("cleared_week", cw);
            if (p.run != null) c.put("run", p.run.save());
            c.putInt("streak", p.streak);
            c.putInt("best_streak", p.bestStreak);
            c.putInt("challenger_wins", p.challengerWins);
            c.putLong("challenger_week", p.challengerWeek);
            ListTag b = new ListTag();
            for (String s : p.beaten) b.add(StringTag.valueOf(s));
            c.put("beaten", b);
            ListTag o = new ListTag();
            for (String s : p.owed) o.add(StringTag.valueOf(s));
            c.put("owed", o);
            ps.put(k.toString(), c);
        });
        nbt.put("players", ps);
        return nbt;
    }
}
