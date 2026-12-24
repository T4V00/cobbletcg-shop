package dev.tcgshop.story;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallQueue;
import dev.tcgshop.calls.CallState;
import dev.tcgshop.calls.Calls;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.progress.Progress;
import dev.tcgshop.progress.ProgressState;
import dev.tcgshop.scene.SceneState;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EntityType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 2.3.0: the story mode, server side (ROADMAP_STORY.md, phases 1-2).
 * <ul>
 *   <li>Getting a phone does nothing. The first time the player opens it the client asks {@link StoryLogic#onPhoneOpen}
 *       (from the state synced with the partner sync, see {@link #write}): new players get Prof. Oak's prologue, players
 *       from older versions a What's New screen with the choice (story on, or keep playing without it).</li>
 *   <li>Gates: {@link #active} = story on and its prologue seen. Calls (except the Professor app the player dials
 *       themselves), partner calls, hangouts, gifts and reactions only run while it is true. With the config switch off
 *       everything behaves like before 2.3.0.</li>
 *   <li>Beats (every 100 ticks per player, staggered): Prof. Oak's story calls (League champions, the League's credentials,
 *       Ender Dragon, Wither, the finale's invitation, the epilogue), his short texts (first Nether / End visit) and Don
 *       Cobbledome's cold messages (noticed you, rivalry heat, each buyout piece, the press after the Dragon / Wither, the
 *       credentials, before the finale). Chapter-complete calls become Oak's story calls (calls.Calls#onChapterDone).</li>
 *   <li>The finale ({@link TitleMatch}) and the {@link FairMarket}.</li>
 * </ul>
 */
public final class Story {
    private Story() {}

    private static boolean registered;
    static final int SCAN_TICKS = 100;
    /** Phone contact of Don Cobbledome's messages, and the message kind the client draws with his silhouette. */
    public static final String DON_SENDER = "tcgshop.story.don.sender", DON_KIND = "cobbledome";
    public static final String OAK_SENDER = "tcgshop.prof.oak";
    public static final String CHAMPION_FLAG = "story:champion";
    public static final String TITLE_KEY = "story|champion";

    /** Prof. Oak's story calls, checked in this order (one new call per scan). */
    static final List<String> OAK_CALLS;
    /** Don Cobbledome's messages, in this order (one per scan, at most one every DON_GAP_MS). */
    static final List<String> DON_BEATS;
    /** Prof. Oak's short texts. */
    static final List<String> OAK_TEXTS = List.of("oak_nether", "oak_end");
    /** 2.6.0: the card raffles every victim had won (Team Rocket behind them); the third one is the player's own "prize". */
    static final List<String> RAFFLE_TEXTS = List.of("raffle_1", "raffle_2", "raffle_3");
    public static final String RAFFLE_SENDER = "tcgshop.contact.raffle";
    /**
     * 2.3.0 (story phase 3): the partner's reaction beats (PartnerReactions#storyBeat), each once: an act finished, the late
     * game, each of Don's buyout pieces, each region's Champion, the Ender Dragon, the Wither, the first Nether / End
     * visit, the Title Match won and the Fair Market. "pr:base" marks a player whose already-true beats were recorded
     * silently (no flood for a save that had the story before these existed).
     */
    public static final List<String> PR_BEATS; // public for the dialogue selftest
    static final String PR_BASE = "pr:base";
    private static final long DON_GAP_MS = 90_000L;
    private static final Map<UUID, Long> LAST_DON = new HashMap<>();

    static {
        List<String> oak = new ArrayList<>();
        oak.addAll(List.of("story_oak_first", "story_don_auction", "story_case_5", "story_giovanni", "story_case_10")); // 2.6.0: in the order of the plot
        for (String r : StoryLeague.REGIONS) oak.add("story_league_" + r);
        oak.addAll(List.of("story_dragon", "story_wither", "story_credentials", "story_don_call", "story_finale", "story_champion", "story_epilogue", "story_second_house"));
        oak.add("story_end_goal"); // 2.5.0: the very last one
        OAK_CALLS = List.copyOf(oak);
        List<String> don = new ArrayList<>(List.of("don_noticed", "don_league", "don_late", "don_heat_1", "don_heat_2", "don_heat_3"));
        for (int i = 0; i < 6; i++) don.add("don_piece_" + i);
        don.addAll(List.of("don_dragon", "don_wither", "don_credentials", "don_finale"));
        DON_BEATS = List.copyOf(don);
        List<String> pr = new ArrayList<>();
        for (int i = 1; i <= 4; i++) pr.add("pr:act_" + i);
        pr.add("pr:nether");
        pr.add("pr:end");
        for (String r : StoryLeague.REGIONS) pr.add("pr:champ_" + r);
        pr.add("pr:lategame");
        for (int i = 0; i < 6; i++) pr.add("pr:piece_" + i);
        pr.add("pr:dragon");
        pr.add("pr:wither");
        pr.add("pr:champion");
        pr.add("pr:fairmarket");
        PR_BEATS = List.copyOf(pr);
    }

    // ------------------------------------------------------------------ init

    /** Called from Calls.register (the calls own the phone link). Idempotent. */
    public static void register() {
        if (registered) return;
        registered = true;
        StoryConfig.load();
        ServerEvents.STARTED.register(FairMarket::refresh);
        ServerEvents.STOPPED.register(s -> { FairMarket.clear(); LAST_DON.clear(); TitleMatch.clear(); StoryFoes.clear(); });
        dev.tcgshop.compat.CobblemonHooks.onCapture(c -> StoryEcho.caught(c.player(), c.species())); // 2.6.0
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> detect(p)));
        PlayerEvents.LEAVE.register(p -> LAST_DON.remove(p.getUUID()));
        ServerEvents.TICK_END.register(Story::tick);
        ServerEvents.COMMANDS.register((d, access, env) -> d.register(Commands.literal("tcgshop").then(Commands.literal("story")
                .then(Commands.literal("titlematch").executes(ctx -> TitleMatch.start(ctx.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource().getPlayerOrException(), ctx.getSource().getPlayerOrException()))
                        .then(Commands.argument("player", EntityArgument.player()).requires(src -> src.hasPermission(2))
                                .executes(ctx -> status(ctx.getSource().getPlayer(), EntityArgument.getPlayer(ctx, "player")))))
                .then(Commands.literal("set").requires(src -> src.hasPermission(2))
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("mode", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("on", "off", "undecided"), b))
                                        .executes(ctx -> set(EntityArgument.getPlayer(ctx, "player"), StringArgumentType.getString(ctx, "mode"))))))
                .then(Commands.literal("reset").requires(src -> src.hasPermission(2))
                        .then(Commands.argument("player", EntityArgument.player()).executes(ctx -> {
                            ServerPlayer t = EntityArgument.getPlayer(ctx, "player");
                            StoryState.get(t.server).purge(t.getUUID());
                            detect(t);
                            Calls.syncPartner(t);
                            ctx.getSource().sendSuccess(() -> Component.translatable("tcgshop.story.cmd.reset", t.getGameProfile().getName()), true);
                            return 1;
                        })))
                .then(Commands.literal("beat").requires(src -> src.hasPermission(2))
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("beat", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(allBeats().stream().filter(x -> !x.equals(PR_BASE)).map(x -> x.replace(':', '_')).toList(), b))
                                        .executes(ctx -> testBeat(EntityArgument.getPlayer(ctx, "player"), StringArgumentType.getString(ctx, "beat")))))))));
    }

    static List<String> allBeats() {
        List<String> all = new ArrayList<>(OAK_CALLS);
        all.addAll(DON_BEATS);
        all.addAll(OAK_TEXTS);
        all.addAll(RAFFLE_TEXTS);
        all.add("don_lost");
        all.add("don_lost_again");
        all.add("don_lost_battle");
        all.add("don_after");
        all.addAll(PR_BEATS); // 2.3.0 (story phase 3)
        return all;
    }

    // ------------------------------------------------------------------ gates (public API)

    /** The story system is switched on in the config. */
    public static boolean enabled() {
        return StoryConfig.INSTANCE.enabled;
    }

    /** The player's mode ({@link StoryLogic#UNDECIDED} for a player the story has not seen). */
    public static int mode(MinecraftServer s, UUID u) {
        StoryState.Entry e = s == null || u == null ? null : StoryState.get(s).existing(u);
        return e == null ? StoryLogic.UNDECIDED : e.mode;
    }

    /**
     * Story calls, partner calls / texts / hangouts / gifts run for this player: the story is on and the prologue was seen
     * (always true with the story switched off in the config: everything works like before 2.3.0).
     */
    public static boolean active(@Nullable MinecraftServer s, @Nullable UUID u) {
        if (!enabled()) return true;
        if (s == null || u == null) return false;
        try {
            StoryState.Entry e = StoryState.get(s).existing(u);
            return e != null && StoryLogic.active(true, e.mode, e.prologue);
        } catch (Throwable t) {
            return true; // no world data yet: never block the older features
        }
    }

    public static boolean active(@Nullable ServerPlayer p) {
        return p != null && active(p.server, p.getUUID());
    }

    /** May this call ring for the player? Story scripts need the story (and its prologue); other calls follow {@link #active}. */
    public static boolean allowsCall(ServerPlayer p, String script) {
        if (script.startsWith("story_prologue")) return enabled(); // 2.4.0: it is what turns the story on
        if (StoryLogic.storyScript(script)) return enabled() && active(p);
        return active(p);
    }

    /** The player won the Title Match (TCG Champion). */
    public static boolean champion(MinecraftServer s, UUID u) {
        try {
            return Progress.has(s, u, CHAMPION_FLAG);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Titles the story gives (collection.Titles): "story|champion" for the TCG Champion. */
    public static List<String> titles(ServerPlayer p) {
        if (p == null) return List.of();
        StoryState.Entry e = StoryState.get(p.server).existing(p.getUUID());
        return champion(p.server, p.getUUID()) || e != null && e.beats.contains(OLD_CHAMPION) ? List.of(TITLE_KEY) : List.of();
    }

    // ------------------------------------------------------------------ first sight + sync

    /** The first time the story sees a player: whether they played before the story existed (read once). */
    static void detect(ServerPlayer p) {
        if (p == null || p.isRemoved()) return;
        StoryState st = StoryState.get(p.server);
        StoryState.Entry e = st.entry(p.getUUID());
        if (!e.retold) {
            e.retold = true;
            if (e.detected && e.prologue) { // 2.4.0: they know the story as it was before; What's New offers the new beginning
                e.prologue = false;
                e.legacy = true;
                e.beats.clear();
            }
            st.setDirty();
        }
        if (!e.rocket) { // 2.6.0: everybody hears the new story from the start; money, shops, badges, bonds and the title stay
            e.rocket = e.reserve = true;
            if (e.detected) { // whether or not the 2.4.0 step above already reset the prologue
                e.prologue = false;
                e.legacy = true;
                boolean won = e.beats.contains(OLD_CHAMPION) || champion(p.server, p.getUUID());
                e.beats.clear();
                if (won) { // the ending is a new one: it can be played again, and the title is not taken away
                    e.beats.add(OLD_CHAMPION);
                    ProgressState.P pr = ProgressState.get(p.server).peek(p.getUUID());
                    if (pr != null && pr.flags.remove(CHAMPION_FLAG)) ProgressState.get(p.server).setDirty();
                    e.champion = e.epilogueAt = 0;
                }
                e.lastTry = 0;
                e.titleLosses = 0;
                SceneState sc = SceneState.get(p.server);
                sc.entry(p.getUUID()).flags.removeIf(f -> f.startsWith("story."));
                sc.entry(p.getUUID()).seen.keySet().removeIf(k -> k.startsWith("story/"));
                sc.setDirty();
                CallState cs = CallState.get(p.server);
                cs.entry(p.getUUID()).storyPending.clear();
                cs.setDirty();
            }
            st.setDirty();
        }
        if (e.detected) return;
        e.detected = true;
        try {
            e.legacy = StoryLogic.legacy(signals(p));
        } catch (Throwable t) {
            TcgShop.LOGGER.debug("[story] old-save detection failed for {}: {}", p.getGameProfile().getName(), t.toString());
            e.legacy = false;
        }
        st.setDirty();
        TcgShop.LOGGER.info("[story] first sight of {}: {}", p.getGameProfile().getName(), e.legacy ? "played before 2.3.0" : "new player");
    }

    private static StoryLogic.Signals signals(ServerPlayer p) {
        MinecraftServer s = p.server;
        UUID id = p.getUUID();
        ProgressState.P pr = ProgressState.get(s).peek(id);
        int done = pr == null ? 0 : pr.done.size(), flags = pr == null ? 0 : pr.flags.size();
        int shops = 0;
        try {
            shops = dev.tcgshop.shop.ShopZones.ownedBy(s, id).size();
        } catch (Throwable ignored) {
            // shops unavailable
        }
        long packs = 0;
        try {
            packs = dev.tcgshop.collection.CollectionService.playerData(p).packsOpened;
        } catch (Throwable ignored) {
            // collection unavailable
        }
        CallState.Entry c = CallState.get(s).existing(id);
        int wins = 0;
        try {
            var le = dev.tcgshop.duel.League.get(s).entry(id, null);
            wins = le.wins + le.aiWins;
        } catch (Throwable ignored) {
            // league unavailable
        }
        return new StoryLogic.Signals(done, flags, shops, packs, c != null && c.phoneSince >= 0, c != null && c.fired.contains("intro"),
                c != null && c.partner != null && !c.partner.isEmpty(), c == null ? 0 : c.answered, Calls.hasAnyPhone(p), wins);
    }

    /** Calls.syncPartner: the story part of the S2C partner sync ("story" compound). */
    public static void write(ServerPlayer p, CompoundTag out) {
        CompoundTag t = new CompoundTag();
        t.putBoolean("en", enabled());
        StoryState.Entry e = StoryState.get(p.server).entry(p.getUUID());
        t.putInt("m", e.mode);
        t.putBoolean("lg", e.legacy);
        t.putBoolean("pr", e.prologue);
        t.putString("wn", e.whatsNew);
        t.putInt("act", Math.max(0, e.act));
        t.putBoolean("ch", champion(p.server, p.getUUID()));
        t.putBoolean("fm", FairMarket.active());
        t.putBoolean("fo", finaleOpen(p));
        out.put("story", t);
    }

    // ------------------------------------------------------------------ client actions (calls Act {a: "story", op})

    public static void handle(ServerPlayer p, CompoundTag d) {
        if (p == null) return;
        String op = d.getString("op");
        StoryState st = StoryState.get(p.server);
        StoryState.Entry e = st.entry(p.getUUID());
        if (!e.detected) detect(p);
        switch (op) {
            case "title" -> { TitleMatch.start(p); return; }
            case "prologue" -> { // 2.4.0: the phone was opened for the first time: it rings
                if (!enabled() || e.prologue || e.mode == StoryLogic.OFF) return;
                Calls.ringNow(p, e.legacy ? dev.tcgshop.scene.SceneRunner.PROLOGUE_LEGACY : dev.tcgshop.scene.SceneRunner.PROLOGUE);
                return;
            }
            case "prologue_done" -> {
                if (!enabled()) return;
                prologueDone(p, e);
            }
            case "start" -> { // What's New: «Start the story» (the adapted prologue plays next, then prologue_done)
                if (!enabled()) return;
                e.mode = StoryLogic.ON;
                e.whatsNew = StoryLogic.VERSION;
            }
            case "keep" -> { // What's New: «Keep playing without it»
                e.mode = StoryLogic.OFF;
                e.whatsNew = StoryLogic.VERSION;
            }
            case "on" -> { // Settings > Story: on (the prologue plays at the next phone open if it was never seen)
                if (!enabled()) return;
                e.mode = StoryLogic.ON;
                if (e.prologue) baseline(p, e);
            }
            case "off" -> e.mode = StoryLogic.OFF;
            case "whatsnew_seen" -> e.whatsNew = StoryLogic.VERSION;
            default -> { return; }
        }
        st.setDirty();
        Calls.syncPartner(p);
    }

    private static void prologueDone(ServerPlayer p, StoryState.Entry e) {
        e.mode = StoryLogic.ON;
        boolean first = !e.prologue;
        e.prologue = true;
        e.whatsNew = StoryLogic.VERSION;
        if (first) baseline(p, e);
        // the old welcome call is not needed any more: the prologue was Oak's call
        CallState cs = CallState.get(p.server);
        CallState.Entry ce = cs.entry(p.getUUID());
        if (ce.fired.add("intro")) cs.setDirty();
        if (first && e.legacy && dev.tcgshop.calls.CallsConfig.INSTANCE.storyRetryMinutes > 0) { // 2.5.0: joining in the middle: the calls of the finished chapters come one after another
            long now = System.currentTimeMillis(), retry = dev.tcgshop.calls.CallsConfig.INSTANCE.storyRetryMinutes * 60_000L;
            int i = 1, n = chapter(p), badges = tcgBadges(p.server, p.getUUID()); // 2.6.0: the calls between the chapters keep their place
            for (String b : CATCH_UP) {
                boolean want = b.startsWith("story_ch_") ? Integer.parseInt(b.substring(9)) < n
                        : switch (b) { case "story_oak_first" -> n >= 2; case "story_don_auction" -> n >= 4; default -> n >= 4 && badges >= 5; };
                if (!want) continue;
                ce.storyPending.put(b, now - retry + CATCH_UP_MS * i++);
                e.beats.add(b);
            }
            cs.setDirty();
        }
        if (first) warned(p, ce.partner);
    }

    private static final long CATCH_UP_MS = 90_000L;
    private static final List<String> CATCH_UP = List.of("story_oak_first", "story_ch_1", "story_ch_2", "story_ch_3", "story_don_auction", "story_case_5", "story_ch_4", "story_ch_5", "story_ch_6");
    /** Beat: they had beaten Don Cobbledome in an older version of the story. */
    static final String OLD_CHAMPION = "old_champion";

    /** 2.5.0: chapters the player finished before they heard the new beginning still have to ring. */
    private static boolean catchingUp(ServerPlayer p) {
        if (dev.tcgshop.calls.CallsConfig.INSTANCE.storyRetryMinutes <= 0) return false; // missed calls never ring again: nothing to wait for
        CallState.Entry ce = CallState.get(p.server).existing(p.getUUID());
        return ce != null && ce.storyPending.keySet().stream().anyMatch(CATCH_UP::contains);
    }

    /** 2.5.0: the story is on and the player heard Don Cobbledome's call: they hold the list. */
    public static boolean onList(ServerPlayer p) {
        if (p == null || !enabled()) return false;
        StoryState.Entry e = StoryState.get(p.server).existing(p.getUUID());
        return e != null && e.mode == StoryLogic.ON && e.prologue;
    }

    public static int chapterOf(ServerPlayer p) {
        return chapter(p);
    }

    static int chapter(ServerPlayer p) {
        try {
            return Progress.snapshot(p).chapter();
        } catch (Throwable t) {
            return 1;
        }
    }

    /**
     * 2.5.0: the player rang somebody from Don Cobbledome's list. They talk about it in a call (scene "don"); this text is
     * only for players that cannot be called (calls switched off, no phone at hand). Once per person.
     */
    public static void warned(ServerPlayer p, @Nullable String partner) {
        if (partner == null || partner.isEmpty() || !enabled() || dev.tcgshop.partners.Partners.find(partner) == null) return;
        StoryState st = StoryState.get(p.server);
        StoryState.Entry e = st.entry(p.getUUID());
        if (e.mode != StoryLogic.ON || !e.prologue || Calls.canTalk(p, partner) || !e.beats.add("list:" + partner)) return;
        st.setDirty();
        PhoneMessages.send(p.server, p.getUUID(), dev.tcgshop.partners.Partners.nameKey(partner), Component.translatable("tcgshop.story.list." + partner), false);
    }

    /** 2.4.0: a story conversation reached its end. */
    public static void onScene(ServerPlayer p, String id) {
        if (id.equals("second_house")) dev.tcgshop.world.sanctuary.Sanctuary.unlock(p); // 2.6.0: Looker's delivery sheet
        if (!id.startsWith("prologue")) return;
        StoryState st = StoryState.get(p.server);
        prologueDone(p, st.entry(p.getUUID()));
        st.setDirty();
    }

    /** 2.6.1: a call that was cut short rings again after this long the first time (then every storyRetryMinutes). */
    static final long HUNG_UP_MS = 120_000L, PROLOGUE_AGAIN_MS = 20_000L;
    /** Players who hung up on Don Cobbledome's first call -> when he rings back (real ms). */
    private static final java.util.Map<UUID, Long> PROLOGUE_AT = new java.util.concurrent.ConcurrentHashMap<>();

    /** 2.6.1: he rings back once. True = there is nothing else to do for this player now. */
    public static boolean prologueAgain(ServerPlayer p) {
        Long at = PROLOGUE_AT.get(p.getUUID());
        if (at == null) return false;
        StoryState.Entry e = StoryState.get(p.server).entry(p.getUUID());
        if (!enabled() || e.prologue || e.mode == StoryLogic.OFF) {
            PROLOGUE_AT.remove(p.getUUID());
            return false;
        }
        if (System.currentTimeMillis() < at || Calls.silent(p)) return true;
        if (Calls.ringNow(p, e.legacy ? dev.tcgshop.scene.SceneRunner.PROLOGUE_LEGACY : dev.tcgshop.scene.SceneRunner.PROLOGUE)) PROLOGUE_AT.remove(p.getUUID());
        return true;
    }

    /** 2.7.1: a call from Don Cobbledome was missed or declined. It cannot be called back, so he rings again soon by himself. */
    public static void donMissed(ServerPlayer p, @Nullable dev.tcgshop.scene.Scenes.Scene s) {
        if (s == null) return;
        StoryState st = StoryState.get(p.server);
        boolean first = st.entry(p.getUUID()).beats.add("missed:" + s.id());
        st.setDirty();
        if (s.id().startsWith("prologue")) {
            PROLOGUE_AT.put(p.getUUID(), System.currentTimeMillis() + (first ? PROLOGUE_AGAIN_MS : HUNG_UP_MS));
            return;
        }
        int retry = dev.tcgshop.calls.CallsConfig.INSTANCE.storyRetryMinutes;
        CallState cs = CallState.get(p.server);
        cs.entry(p.getUUID()).storyPending.put("story_" + s.id(), System.currentTimeMillis() - Math.max(0, retry) * 60_000L + hungUpWait(first, retry));
        cs.setDirty();
    }

    /** 2.6.1: how long until a story call the player hung up on rings again (0 = calls never ring again). */
    public static long hungUpWait(boolean firstTime, int retryMinutes) {
        long retry = Math.max(0, retryMinutes) * 60_000L;
        return firstTime ? Math.min(HUNG_UP_MS, retry) : retry;
    }

    /**
     * 2.4.0: the player hung up in the middle. 2.6.1: Don Cobbledome rings back once; hanging up on him again counts as heard
     * (his text says what was on the line). Everybody else sends a text and rings again: soon the first time, then like a missed call.
     */
    public static void onSceneAborted(ServerPlayer p, String id, String face) {
        StoryState st = StoryState.get(p.server);
        boolean first = st.entry(p.getUUID()).beats.add("hung:" + id);
        st.setDirty();
        if (id.startsWith("prologue")) {
            if (first) {
                PROLOGUE_AT.put(p.getUUID(), System.currentTimeMillis() + PROLOGUE_AGAIN_MS);
                return;
            }
            onScene(p, id);
            Calls.syncPartner(p);
            don(p.server, p.getUUID(), "hung_up"); // 2.5.0
            return;
        }
        int retry = dev.tcgshop.calls.CallsConfig.INSTANCE.storyRetryMinutes;
        CallState cs = CallState.get(p.server);
        cs.entry(p.getUUID()).storyPending.put("story_" + id, System.currentTimeMillis() - Math.max(0, retry) * 60_000L + hungUpWait(first, retry));
        cs.setDirty();
        if (!first) return; // one text is enough
        String key = "tcgshop.story.hung_up." + (dev.tcgshop.partners.Dialogue.exists("tcgshop.story.hung_up." + face) ? face : "oak");
        if (face.equals("don")) donKey(p.server, p.getUUID(), key);
        else PhoneMessages.send(p.server, p.getUUID(), dev.tcgshop.scene.SceneRunner.nameKey(face), Component.translatable(key), false);
    }

    /** 2.4.0: facts for the scenes. */
    /** 2.6.0: a story call that belongs to a moment: it rings now, or as soon as they can answer (no phone on them, for example). */
    public static void callOrKeep(ServerPlayer p, String script) {
        if (dev.tcgshop.calls.Calls.request(p, script, dev.tcgshop.calls.CallQueue.MILESTONE)) return;
        CallState cs = CallState.get(p.server);
        cs.entry(p.getUUID()).storyPending.put(script, 0L);
        cs.setDirty();
    }

    public static boolean heard(ServerPlayer p, String scene) {
        SceneState.Entry e = SceneState.get(p.server).existing(p.getUUID());
        return e != null && e.seen.containsKey("story/" + scene);
    }

    public static int leagueChampions(ServerPlayer p) {
        int n = 0;
        for (String r : StoryLeague.REGIONS) if (safeHas(p.server, p.getUUID(), StoryLeague.CHAMP_FLAG + r)) n++;
        return n;
    }

    public static boolean advancement(ServerPlayer p, String id) {
        return adv(p, id);
    }

    // ------------------------------------------------------------------ beats

    /** What a scan needs to decide the beats (read once per scan). */
    record Ctx(int chapter, int tcgBadges, int champions, int pieces, int heat, boolean lateGame, boolean finaleOpen, boolean champion,
               int dragon, int wither, boolean nether, boolean end, List<String> regions) {}

    private static Ctx ctx(ServerPlayer p) {
        MinecraftServer s = p.server;
        UUID u = p.getUUID();
        int chapter = 1;
        try {
            chapter = Progress.snapshot(p).chapter();
        } catch (Throwable ignored) {
            // progress unavailable
        }
        int badges = tcgBadges(s, u);
        List<String> regions = new ArrayList<>();
        for (String r : StoryLeague.REGIONS) if (safeHas(s, u, StoryLeague.CHAMP_FLAG + r)) regions.add(r);
        int pieces = 0, heat = 0;
        boolean late = false;
        try {
            pieces = dev.tcgshop.lategame.buyout.DonBuyout.pieces(s, u);
            CompoundTag rv = dev.tcgshop.lategame.empire.Empire.peekData(s, u, "rivalry");
            heat = rv == null ? 0 : rv.getInt("heat");
            late = dev.tcgshop.lategame.LateGame.reached(s, u);
        } catch (Throwable ignored) {
            // late game unavailable
        }
        boolean champ = champion(s, u);
        boolean open = StoryLogic.finaleOpen(StoryLogic.willPlay(chapter), badges);
        return new Ctx(chapter, badges, regions.size(), pieces, heat, late, open, champ, kills(p, EntityType.ENDER_DRAGON),
                kills(p, EntityType.WITHER), adv(p, "minecraft:story/enter_the_nether"), adv(p, "minecraft:story/enter_the_end"), regions);
    }

    static int tcgBadges(MinecraftServer s, UUID u) {
        try {
            var g = dev.tcgshop.world.gym.GymState.get(s).peek(u);
            return g == null ? 0 : g.badges.size();
        } catch (Throwable t) {
            return 0;
        }
    }

    /** TCG Gym badges of a player (the League's credentials need all 15). */
    public static int tcgBadgesOf(ServerPlayer p) {
        return p == null ? 0 : tcgBadges(p.server, p.getUUID());
    }

    /** The Title Match is open for this player (Cobbledome owned + 15 TCG badges, not champion yet). */
    public static boolean finaleOpen(ServerPlayer p) {
        try {
            return !champion(p.server, p.getUUID()) && StoryLogic.finaleOpen(StoryLogic.willPlay(chapter(p)), tcgBadges(p.server, p.getUUID()));
        } catch (Throwable t) {
            return false;
        }
    }

    /** Vanilla statistic: how many of this mob the player killed (Ender Dragon, Wither). */
    static int kills(ServerPlayer p, EntityType<?> type) {
        try {
            return p.getStats().getValue(Stats.ENTITY_KILLED.get(type));
        } catch (Throwable t) {
            return 0;
        }
    }

    private static boolean adv(ServerPlayer p, String id) {
        try {
            return dev.tcgshop.advancement.CardAdvancements.isDone(p, id);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean safeHas(MinecraftServer s, UUID u, String flag) {
        try {
            return Progress.has(s, u, flag);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Is a beat's condition true now? */
    static boolean due(String beat, Ctx c, StoryState.Entry e, long nowMs) {
        if (beat.startsWith("pr:")) return prDue(beat.substring(3), c); // 2.3.0 (story phase 3)
        if (beat.startsWith("story_league_")) return c.regions().contains(beat.substring("story_league_".length()));
        if (beat.startsWith("don_piece_")) {
            try {
                return c.pieces() > Integer.parseInt(beat.substring("don_piece_".length()));
            } catch (NumberFormatException ex) {
                return false;
            }
        }
        return switch (beat) {
            case "story_oak_first" -> e.beats.contains(TOLD) || c.chapter() >= 2;
            case "story_don_auction" -> c.chapter() >= 4 && e.beats.contains("story_oak_first");
            case "story_case_5" -> c.tcgBadges() >= 5 && c.chapter() >= 4 && e.beats.contains("story_oak_first");
            case "story_giovanni" -> e.beats.contains(StoryFoes.PROTON_BEATEN) && c.chapter() >= 5;
            case "story_case_10" -> c.tcgBadges() >= 10 && c.chapter() >= 5 && e.beats.contains("story_case_5");
            case "story_credentials", "don_credentials" -> c.tcgBadges() >= StoryLogic.CREDENTIAL_BADGES && c.chapter() > 6 && e.beats.contains("story_case_10");
            case "story_finale", "don_finale" -> c.finaleOpen() && !c.champion() && e.beats.contains("story_don_call");
            case "story_dragon", "don_dragon" -> c.dragon() > 0;
            case "story_wither", "don_wither" -> c.wither() > 0;
            case "story_champion" -> c.champion();
            case "story_epilogue" -> c.champion() && e.beats.contains("story_champion") && e.epilogueAt > 0 && nowMs >= e.epilogueAt;
            case "story_don_call" -> c.finaleOpen() && !c.champion() && e.beats.contains("story_credentials");
            case "story_second_house" -> c.champion() && c.dragon() > 0 && c.lateGame() && e.beats.contains("story_epilogue") && nowMs >= e.epilogueAt + 8 * 60_000L;
            case "story_end_goal" -> c.champion() && e.beats.contains("story_epilogue") && nowMs >= e.epilogueAt + 20 * 60_000L;
            case "raffle_1" -> c.chapter() >= 2;
            case "raffle_2" -> c.chapter() >= 3;
            case "raffle_3" -> c.chapter() >= 4;
            case "don_noticed" -> c.chapter() >= 2; // 2.4.0: he sees the old number in use early
            case "don_league" -> c.champions() >= 1;
            case "don_late" -> c.lateGame();
            case "don_heat_1" -> c.heat() >= 35;
            case "don_heat_2" -> c.heat() >= 65;
            case "don_heat_3" -> c.heat() >= 90;
            case "oak_nether" -> c.nether();
            case "oak_end" -> c.end();
            default -> false;
        };
    }

    /** 2.3.0 (story phase 3): is a partner reaction beat true? */
    static boolean prDue(String b, Ctx c) {
        try {
            if (b.startsWith("act_")) return StoryLogic.act(c.chapter(), c.finaleOpen(), c.champion()) > Integer.parseInt(b.substring(4));
            if (b.startsWith("piece_")) return c.pieces() > Integer.parseInt(b.substring(6));
        } catch (NumberFormatException ex) {
            return false;
        }
        if (b.startsWith("champ_")) return c.regions().contains(b.substring(6));
        return switch (b) {
            case "lategame" -> c.lateGame();
            case "nether" -> c.nether();
            case "end" -> c.end();
            case "dragon" -> c.dragon() > 0;
            case "wither" -> c.wither() > 0;
            case "champion" -> c.champion();
            case "fairmarket" -> c.champion() && FairMarket.active();
            default -> false;
        };
    }

    /** Story start: what is already true is remembered without a call / message (no flood), except the finale's invitation. */
    static void baseline(ServerPlayer p, StoryState.Entry e) {
        Ctx c;
        try {
            c = ctx(p);
        } catch (Throwable t) {
            return;
        }
        long now = System.currentTimeMillis();
        String current = "story_ch_" + c.chapter(); // 2.4.0: joining in the middle: the call of the chapter they are in still comes
        for (String b : allBeats()) if (!StoryLogic.replayOnStart(b) && !b.equals(current) && due(b, c, e, now)) e.beats.add(b);
        e.beats.add(PR_BASE); // 2.3.0 (story phase 3)
        StoryEcho.baseline(p, e); // 2.6.0
        e.act = StoryLogic.act(c.chapter(), c.finaleOpen(), c.champion());
    }

    private static void tick(MinecraftServer server) {
        if (!enabled()) return;
        int t = server.getTickCount();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if ((t + (p.getUUID().hashCode() & 0x7FFFFFFF) + 37) % SCAN_TICKS != 0) continue;
            try {
                scan(p);
            } catch (Throwable ex) {
                TcgShop.LOGGER.debug("[story] scan failed for {}: {}", p.getGameProfile().getName(), ex.toString());
            }
        }
    }

    private static void scan(ServerPlayer p) {
        StoryState st = StoryState.get(p.server);
        StoryState.Entry e = st.entry(p.getUUID());
        if (!e.detected) detect(p);
        if (e.mode != StoryLogic.ON || !e.prologue) return;
        Ctx c = ctx(p);
        long now = System.currentTimeMillis();
        if (c.champion() && e.champion <= 0) { // won while the result could not reach them (offline at the very end)
            e.champion = now;
            e.epilogueAt = now + StoryConfig.INSTANCE.epilogueDelayMinutes * 60_000L;
            st.setDirty();
        }
        int act = StoryLogic.act(c.chapter(), c.finaleOpen(), c.champion());
        if (act != e.act) {
            e.act = act;
            st.setDirty();
            Calls.syncPartner(p); // the client's act (HUD titles)
        }
        if (!e.beats.contains(TOLD) && SceneState.get(p.server).entry(p.getUUID()).seen.keySet().stream().anyMatch(k -> k.endsWith("/" + dev.tcgshop.scene.Scenes.DON))) {
            e.beats.add(TOLD); // 2.6.0: somebody on the list knows about the call
            st.setDirty();
        }
        if (heard(p, "ch_4")) StoryFoes.proton(p, e, now); // 2.6.0: he comes for the winning ticket
        gyms(p, st, e, now); // 2.6.0: what the TCG gym leaders know
        boolean catchUp = catchingUp(p); // 2.5.0: the plot waits until the earlier chapters were heard
        if (!catchUp && Calls.hasAnyPhone(p)) {
            for (String b : OAK_CALLS) {
                if (e.beats.contains(b) || !due(b, c, e, now)) continue;
                if (Calls.request(p, b, CallQueue.MILESTONE)) {
                    e.beats.add(b);
                    st.setDirty();
                }
                break; // one new call per scan
            }
        }
        if (StoryConfig.INSTANCE.oakTexts) {
            for (String b : OAK_TEXTS) {
                if (e.beats.contains(b) || !due(b, c, e, now)) continue;
                e.beats.add(b);
                st.setDirty();
                PhoneMessages.send(p.server, p.getUUID(), OAK_SENDER, Component.translatable("tcgshop.story.oak_text." + b), false);
                break;
            }
        }
        if (!catchUp) for (String b : RAFFLE_TEXTS) { // 2.6.0
            if (e.beats.contains(b) || !due(b, c, e, now)) continue;
            e.beats.add(b);
            st.setDirty();
            PhoneMessages.send(p.server, p.getUUID(), RAFFLE_SENDER, Component.translatable("tcgshop.story.raffle." + b, p.getGameProfile().getName()), false);
            break;
        }
        // 2.3.0 (story phase 3): the partner's reactions to the story's moments (one per scan; the bus spaces them out)
        if (!e.beats.contains(PR_BASE)) {
            for (String b : PR_BEATS) if (due(b, c, e, now)) e.beats.add(b);
            e.beats.add(PR_BASE);
            st.setDirty();
        } else {
            for (String b : PR_BEATS) {
                if (e.beats.contains(b) || !due(b, c, e, now)) continue;
                e.beats.add(b);
                st.setDirty();
                try {
                    dev.tcgshop.partners.PartnerReactions.storyBeat(p, b);
                } catch (Throwable ex) {
                    TcgShop.LOGGER.debug("[story] partner reaction {} failed: {}", b, ex.toString());
                }
                break;
            }
        }
        StoryEcho.scan(p, e); // 2.6.0
        if (StoryConfig.INSTANCE.donMessages) {
            Long last = LAST_DON.get(p.getUUID());
            if (last == null || now - last >= DON_GAP_MS) {
                for (String b : DON_BEATS) {
                    if (e.beats.contains(b) || !due(b, c, e, now)) continue;
                    e.beats.add(b);
                    st.setDirty();
                    LAST_DON.put(p.getUUID(), now);
                    don(p.server, p.getUUID(), b);
                    break;
                }
            }
        }
    }

    /** Beat: a partner heard about Don Cobbledome's call. */
    static final String TOLD = "told";
    private static final Map<UUID, Long> LAST_GYM = new HashMap<>();

    /** Each TCG gym leader the player has beaten sends what they know (also the ones beaten before the story), a few minutes apart. */
    private static void gyms(ServerPlayer p, StoryState st, StoryState.Entry e, long now) {
        var g = dev.tcgshop.world.gym.GymState.get(p.server).peek(p.getUUID());
        if (g == null || g.badges.isEmpty()) return;
        Long last = LAST_GYM.get(p.getUUID());
        if (last != null && now - last < 2 * 60_000L) return;
        int have = 0;
        String next = null;
        for (String t : g.badges) {
            if (e.beats.contains("gym:" + t)) have++;
            else if (next == null) next = t;
        }
        if (next == null) return;
        e.beats.add("gym:" + next);
        st.setDirty();
        LAST_GYM.put(p.getUUID(), now);
        StoryEcho.gym(p, e, next, have + 1);
    }

    /** One of Don Cobbledome's messages ("tcgshop.story.don.&lt;beat&gt;"; multi-part beats add .2, .3 as separate lines). */
    public static void don(MinecraftServer s, UUID u, String beat, Object... args) {
        donKey(s, u, "tcgshop.story.don." + beat, args);
    }

    static void donKey(MinecraftServer s, UUID u, String key, Object... args) {
        if (s == null || u == null) return;
        CompoundTag extra = new CompoundTag();
        extra.putString("beat", key);
        PhoneMessages.sendFull(s, u, DON_SENDER, "", null, "", Component.translatable(key, args), false, DON_KIND, extra);
    }

    // ------------------------------------------------------------------ commands

    private static int status(@Nullable ServerPlayer to, ServerPlayer t) {
        StoryState.Entry e = StoryState.get(t.server).entry(t.getUUID());
        String mode = switch (e.mode) {
            case StoryLogic.ON -> "on";
            case StoryLogic.OFF -> "off";
            default -> "undecided";
        };
        Component msg = Component.translatable("tcgshop.story.cmd.status", t.getGameProfile().getName(), mode, e.prologue ? "yes" : "no",
                e.legacy ? "yes" : "no", Math.max(0, e.act), e.beats.size(), champion(t.server, t.getUUID()) ? "yes" : "no",
                FairMarket.active() ? "on" : "off");
        if (to != null) to.sendSystemMessage(msg);
        else TcgShop.LOGGER.info(msg.getString());
        return 1;
    }

    private static int set(ServerPlayer t, String mode) {
        StoryState st = StoryState.get(t.server);
        StoryState.Entry e = st.entry(t.getUUID());
        e.mode = switch (mode) {
            case "on" -> StoryLogic.ON;
            case "off" -> StoryLogic.OFF;
            default -> StoryLogic.UNDECIDED;
        };
        if (e.mode == StoryLogic.UNDECIDED) e.prologue = false;
        st.setDirty();
        Calls.syncPartner(t);
        t.displayClientMessage(Component.translatable("tcgshop.story.cmd.set", mode).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    /** Operator test: plays one beat now (Oak's call, Oak's text or Don's message) without remembering it. */
    private static int testBeat(ServerPlayer t, String beat) {
        if (beat.startsWith("pr_")) { // 2.3.0 (story phase 3): a partner reaction beat (the bus's limits apply)
            dev.tcgshop.partners.PartnerReactions.storyBeat(t, "pr:" + beat.substring(3));
            return 1;
        }
        if (beat.startsWith("story_")) return Calls.request(t, beat, CallQueue.MILESTONE) ? 1 : 0;
        if (beat.startsWith("oak_")) {
            PhoneMessages.send(t.server, t.getUUID(), OAK_SENDER, Component.translatable("tcgshop.story.oak_text." + beat), false);
            return 1;
        }
        if (beat.startsWith("raffle_")) {
            PhoneMessages.send(t.server, t.getUUID(), RAFFLE_SENDER, Component.translatable("tcgshop.story.raffle." + beat, t.getGameProfile().getName()), false);
            return 1;
        }
        if (beat.startsWith("don_")) {
            don(t.server, t.getUUID(), beat);
            return 1;
        }
        return 0;
    }

    // ------------------------------------------------------------------ finale

    /** TitleMatch: the player won. Champion flag, Fair Market, Oak's call, Don's last word, the epilogue timer. */
    static void crown(ServerPlayer p) {
        MinecraftServer s = p.server;
        StoryState st = StoryState.get(s);
        StoryState.Entry e = st.entry(p.getUUID());
        try {
            Progress.mark(p, CHAMPION_FLAG);
        } catch (Throwable t) {
            TcgShop.LOGGER.warn("[story] champion flag not recorded: {}", t.toString());
        }
        long now = System.currentTimeMillis();
        e.champion = now;
        e.epilogueAt = now + StoryConfig.INSTANCE.epilogueDelayMinutes * 60_000L;
        e.act = StoryLogic.ACT_EPILOGUE;
        e.beats.add("story_finale");
        e.beats.add("don_finale");
        st.setDirty();
        boolean opened = FairMarket.activate(s, p.getGameProfile().getName());
        s.getPlayerList().broadcastSystemMessage(Component.translatable("tcgshop.story.champion.broadcast", p.getDisplayName())
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        if (opened && StoryConfig.INSTANCE.fairMarketEnabled)
            s.getPlayerList().broadcastSystemMessage(Component.translatable("tcgshop.story.fair.broadcast").withStyle(ChatFormatting.GREEN), false);
        // Oak's champion call rings from the next scan (story_champion beat), the epilogue some minutes after it
        if (StoryConfig.INSTANCE.donMessages) don(s, p.getUUID(), "don_after");
        try {
            dev.tcgshop.progress.Progress.refresh(p);
        } catch (Throwable ignored) {
            // progress unavailable
        }
        Calls.syncPartner(p);
    }
}
