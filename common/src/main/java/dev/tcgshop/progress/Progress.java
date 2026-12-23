package dev.tcgshop.progress;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 2.2.0: public API of the progression system (objectives in 6 chapters, an end goal, the objectives HUD).
 * <ul>
 *   <li>Producers record one-shot facts with {@link #mark} ("rctgym:&lt;region&gt;:&lt;trainerId&gt;", "rcthard:&lt;trainerId&gt;",
 *   "vevent:join", "vevent:win:pocket|standard", "catch:card", "call:answered"); objectives read them through metrics.</li>
 *   <li>Consumers (professor calls, ...) read {@link #snapshot} and listen to {@link #onObjectiveDone} / {@link #onChapterDone}.</li>
 * </ul>
 * Server thread only. Progress compiles against no optional part (gyms, calls, village events): those are reached by
 * reflection, softly.
 */
public final class Progress {
    /** Cobbleverse regions in order (RCT gym series). */
    public static final List<String> REGIONS = List.of("kanto", "johto", "hoenn", "sinnoh");
    /** Leaders per region in the Cobbleverse datapack. */
    public static final int LEADERS_PER_REGION = 8;

    private static final List<Consumer<ObjectiveDone>> OBJECTIVE_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<Consumer<ChapterDone>> CHAPTER_LISTENERS = new CopyOnWriteArrayList<>();
    private static boolean registered;

    private Progress() {}

    /** TcgShop init: payloads, config, listeners, join/tick hooks. Idempotent. */
    public static void register() {
        if (registered) return;
        registered = true;
        ProgressConfig.load();
        Net.INSTANCE.s2c(ProgressPayloads.Sync.ID, ProgressPayloads.Sync.CODEC);
        Net.INSTANCE.c2s(ProgressPayloads.Act.ID, ProgressPayloads.Act.CODEC);
        Net.INSTANCE.receive(ProgressPayloads.Act.ID, (p, player) -> player.server.execute(() -> ProgressTracker.act(player, p.data())));
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> ProgressTracker.onJoin(p)));
        PlayerEvents.LEAVE.register(ProgressTracker::onLeave);
        ServerEvents.TICK_END.register(ProgressTracker::tick);
        ServerEvents.STOPPED.register(s -> ProgressTracker.clear());
        ServerEvents.DATAPACK_RELOADED.register((server, ok) -> {
            for (ServerPlayer pl : server.getPlayerList().getPlayers()) refresh(pl);
        });
    }

    /** /tcgshop reload: config again and a fresh HUD for everyone. */
    public static void reload(MinecraftServer server) {
        ProgressConfig.load();
        if (server != null) for (ServerPlayer pl : server.getPlayerList().getPlayers()) ProgressTracker.syncNow(pl, null);
    }

    // ------------------------------------------------------------------ flags

    /**
     * One-shot fact about a player. Saved in ProgressState; re-evaluates + syncs if the player is online. Server thread
     * only. Idempotent (marking an existing flag does nothing).
     */
    public static void mark(ServerPlayer p, String flag) {
        if (p == null || flag == null || flag.isEmpty()) return;
        if (addFlag(p.server, p.getUUID(), flag)) refresh(p);
    }

    public static void markOffline(MinecraftServer server, UUID player, String flag) {
        if (server == null || player == null || flag == null || flag.isEmpty()) return;
        if (!addFlag(server, player, flag)) return;
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null) refresh(online);
    }

    private static boolean addFlag(MinecraftServer server, UUID player, String flag) {
        ProgressState st = ProgressState.get(server);
        ProgressState.P d = st.player(player);
        if (!d.flags.add(flag)) return false;
        if (flag.startsWith("rctgym:")) { // remember the region the player is working on (professor region, HUD)
            String[] parts = flag.split(":");
            if (parts.length >= 2 && REGIONS.contains(parts[1])) d.lastRegion = parts[1];
        }
        st.setDirty();
        ProgressTracker.invalidate(player);
        return true;
    }

    public static boolean has(MinecraftServer server, UUID player, String flag) {
        if (server == null || player == null) return false;
        ProgressState.P d = ProgressState.get(server).peek(player);
        return d != null && d.flags.contains(flag);
    }

    /** Number of flags starting with prefix (e.g. "rctgym:kanto:"). */
    public static int count(MinecraftServer server, UUID player, String prefix) {
        if (server == null || player == null) return 0;
        ProgressState.P d = ProgressState.get(server).peek(player);
        if (d == null) return 0;
        int n = 0;
        for (String f : d.flags) if (f.startsWith(prefix)) n++;
        return n;
    }

    // ------------------------------------------------------------------ evaluation / state

    /** Re-evaluate objectives now and sync the HUD (cheap; rate-limited to 4/s per player). */
    public static void refresh(ServerPlayer p) {
        if (p != null) ProgressTracker.requestRefresh(p);
    }

    /** Current state for this player (computed on demand, cached per tick). Never null. */
    public static Snapshot snapshot(ServerPlayer p) {
        return ProgressTracker.snapshot(p);
    }

    public static void onObjectiveDone(Consumer<ObjectiveDone> listener) {
        if (listener != null) OBJECTIVE_LISTENERS.add(listener);
    }

    public static void onChapterDone(Consumer<ChapterDone> listener) {
        if (listener != null) CHAPTER_LISTENERS.add(listener);
    }

    static void fire(ObjectiveDone e) {
        for (Consumer<ObjectiveDone> l : OBJECTIVE_LISTENERS) {
            try { l.accept(e); } catch (RuntimeException ex) { TcgShop.LOGGER.warn("2.2.0 progress: an objective listener failed", ex); }
        }
    }

    static void fire(ChapterDone e) {
        for (Consumer<ChapterDone> l : CHAPTER_LISTENERS) {
            try { l.accept(e); } catch (RuntimeException ex) { TcgShop.LOGGER.warn("2.2.0 progress: a chapter listener failed", ex); }
        }
    }

    public record ObjectiveDone(ServerPlayer player, String objectiveId, int chapter, long rewardCd) {}

    /** chapter = the completed chapter; for the end goal, chapter = CHAPTERS + 1 and endGoal = true. */
    public record ChapterDone(ServerPlayer player, int chapter, boolean endGoal) {}

    /**
     * chapter = 1..CHAPTERS (CHAPTERS+1 = end goal reached); next = id of the pinned/next objective ("" = all done);
     * done / total = required objectives done (skipped ones count as done) / all required objectives; completion 0..1;
     * region = current RCT region ("kanto".."sinnoh", "" if rctmod is absent);
     * stuckDays = in-game days since the last objective; dayJoined = in-game day the system first saw the player.
     * 2.3.0: the S/A/B/C/D pace grade was removed (the user did not want letter grades).
     */
    public record Snapshot(int chapter, String next, int done, int total, double completion,
                           String region, int stuckDays, long dayJoined, List<String> doneIds) {
        public static final Snapshot EMPTY = new Snapshot(1, "", 0, 0, 0, "", 0, 0, List.of());
    }

    // ------------------------------------------------------------------ soft links to optional parts

    /** Hard mode gyms on (dev.tcgshop.compat.rct.RctGyms.hardModeOn(), by reflection; false if that part is absent). */
    public static boolean hardModeActive() {
        return reflectBool("dev.tcgshop.compat.rct.RctGyms", "hardModeOn", false);
    }

    /** Village TCG events enabled (VillageEventsConfig.INSTANCE.enabled, by reflection; false if that part is absent). */
    public static boolean villageEventsActive() {
        try {
            Class<?> c = Class.forName("dev.tcgshop.world.npcshop.events.VillageEventsConfig");
            Object inst = c.getField("INSTANCE").get(null);
            try {
                return inst == null || c.getField("enabled").getBoolean(inst);
            } catch (NoSuchFieldException e) {
                return true; // no master switch: events are always on
            }
        } catch (ClassNotFoundException e) {
            return false;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return false;
        }
    }

    /** Is the Cobbleverse gym mod (Radical Cobblemon Trainers) installed? */
    public static boolean rctPresent() {
        return Platform.INSTANCE.isModLoaded("rctmod");
    }

    private static boolean reflectBool(String cls, String method, boolean def) {
        try {
            Object r = Class.forName(cls).getMethod(method).invoke(null);
            return r instanceof Boolean b ? b : def;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return def;
        }
    }
}
