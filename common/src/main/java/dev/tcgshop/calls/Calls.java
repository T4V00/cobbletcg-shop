package dev.tcgshop.calls;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.partners.PartnerBond;
import dev.tcgshop.partners.Partners;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.progress.Progress;
import dev.tcgshop.scene.SceneRunner;
import dev.tcgshop.scene.Scenes;
import dev.tcgshop.shop.ShopTier;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 2.2.0: Professor video calls (BW2 Xtransceiver style), server side. Public API (contract §1.2):
 * {@link #request(ServerPlayer, String, int, String...)} and {@link #hasAnyPhone(ServerPlayer)}.
 * <p>
 * Calls come from: chapter / end-goal milestones (Progress listeners), key moments found by a staggered scan every
 * 100 ticks (first shop, first Cobbleverse badge, a finished region, a Netherite shop, first village event win, first
 * card from a capture), advice when a player is stuck, the welcome call after the first phone, external requests (gyms,
 * village events) and the player's own calls (2.4.0: Calls app, «Call back»). A call rings only while the player carries a
 * TCG Phone or a Basic Phone; unanswered or declined calls leave a phone message with a «Call back» button.
 */
public final class Calls {
    private Calls() {}

    private static boolean registered;
    private static long nextCallId = 1;
    private static final Map<UUID, CallQueue.Line> LINES = new HashMap<>();
    /** Players whose key moments are re-scanned on the next tick (an objective was just done). */
    private static final java.util.Set<UUID> RESCAN = new java.util.HashSet<>();
    /** 2.3.0: players who pressed «Decide later» in the partner picker this session (the welcome call stops waiting). */
    private static final java.util.Set<UUID> PARTNER_SKIPPED = new java.util.HashSet<>();

    /** 2.4.0: check-in calls to Prof. Oak while somebody else is the partner (call ids): he is on the line, no partner bond. */
    private static final java.util.Set<Long> OAK_CALLS = new java.util.HashSet<>();

    static final int SCAN_TICKS = 100;
    /** Key moments: one-time key -> script (checked in this order; one new call per scan). */
    private static final String[] MOMENTS = {"netherite_shop", "region_complete_sinnoh", "region_complete_hoenn", "region_complete_johto",
            "region_complete_kanto", "first_rct_badge", "vevent_won", "first_shop", "catch_card_first"};

    // ------------------------------------------------------------------ API (contract §1.2)

    /** TcgShop init: config, sounds, payloads, events, commands. Idempotent. */
    public static void register() {
        if (registered) return;
        registered = true;
        CallsConfig.load();
        CallSounds.init();
        Net.INSTANCE.s2c(CallPayloads.Ring.ID, CallPayloads.Ring.CODEC);
        Net.INSTANCE.s2c(CallPayloads.State.ID, CallPayloads.State.CODEC);
        Net.INSTANCE.c2s(CallPayloads.Act.ID, CallPayloads.Act.CODEC);
        Net.INSTANCE.receive(CallPayloads.Act.ID, (p, player) -> player.server.execute(() -> handle(player, p.data())));
        dev.tcgshop.story.Story.register(); // 2.3.0: story mode (prologue, What's New, Oak's story calls, Don, the finale)
        ServerEvents.TICK_END.register(Calls::tick);
        ServerEvents.STOPPED.register(s -> { LINES.clear(); RESCAN.clear(); PARTNER_SKIPPED.clear(); OAK_CALLS.clear(); PartnerBond.clear();
            dev.tcgshop.partners.PartnerHangouts.clear(); }); // 2.3.0 (phase 4; story phase 3)
        dev.tcgshop.partners.PartnerReactions.register(); // 2.3.0 (phase 5): partner texts (before the pack night's pull listener)
        dev.tcgshop.pack.PullEvents.register(dev.tcgshop.partners.PartnerHangouts::onPull); // 2.3.0 (phase 4): pack-opening night
        PlayerEvents.JOIN.register(Calls::syncPartner); // 2.3.0: the client also asks (partner_sync) if this one is lost
        PlayerEvents.LEAVE.register(p -> {
            PARTNER_SKIPPED.remove(p.getUUID()); // 2.3.0
            PartnerBond.forget(p.getUUID()); // 2.3.0 (phase 3)
            dev.tcgshop.partners.PartnerHangouts.forget(p.getUUID()); // 2.3.0 (phase 4)
            SceneRunner.forget(p.getUUID()); // 2.4.0
            CallQueue.Line l = LINES.remove(p.getUUID());
            if (l != null && l.lastCallMs() > 0) {
                CallState st = CallState.get(p.server);
                st.entry(p.getUUID()).lastCallMs = l.lastCallMs();
                st.setDirty();
            }
        });
        try {
            Progress.onChapterDone(Calls::onChapterDone);
            Progress.onObjectiveDone(d -> { if (d.player() != null) RESCAN.add(d.player().getUUID()); });
        } catch (Throwable t) {
            TcgShop.LOGGER.warn("[calls] progress listeners unavailable: {}", t.toString());
        }
        ServerEvents.COMMANDS.register((d, access, env) -> d.register(Commands.literal("tcgshop").then(Commands.literal("call")
                .then(Commands.literal("answer").then(Commands.argument("id", LongArgumentType.longArg())
                        .executes(ctx -> { act(ctx.getSource().getPlayerOrException(), "answer", LongArgumentType.getLong(ctx, "id")); return 1; })))
                .then(Commands.literal("decline").then(Commands.argument("id", LongArgumentType.longArg())
                        .executes(ctx -> { act(ctx.getSource().getPlayerOrException(), "decline", LongArgumentType.getLong(ctx, "id")); return 1; })))
                .then(Commands.literal("back").executes(ctx -> callBack(ctx.getSource().getPlayerOrException(), -1) ? 1 : 0))
                .then(Commands.literal("test").requires(src -> src.hasPermission(2))
                        .then(Commands.argument("script", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(CallScripts.IDS, b))
                                .executes(ctx -> test(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "script")))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(ctx -> test(EntityArgument.getPlayer(ctx, "player"), StringArgumentType.getString(ctx, "script"))))))
                .then(Commands.literal("scene").requires(src -> src.hasPermission(2)) // 2.4.0: /tcgshop call scene iono arc1
                        .then(Commands.argument("owner", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(Scenes.owners(), b))
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Scenes.of(StringArgumentType.getString(c, "owner")).keySet(), b))
                                        .executes(ctx -> ringNow(ctx.getSource().getPlayerOrException(), SceneRunner.SCRIPT,
                                                StringArgumentType.getString(ctx, "owner"), StringArgumentType.getString(ctx, "id")) ? 1 : 0))))
                .then(Commands.literal("stats").requires(src -> src.hasPermission(2))
                        .then(Commands.argument("player", EntityArgument.player()).executes(ctx -> {
                            ServerPlayer t = EntityArgument.getPlayer(ctx, "player");
                            CallState.Entry e = CallState.get(t.server).entry(t.getUUID());
                            ctx.getSource().sendSuccess(() -> Component.translatable("tcgshop.call.cmd.stats", t.getGameProfile().getName(),
                                    e.answered, e.missed, e.declined, e.placed, e.asked, String.join(", ", e.fired)), false);
                            return 1;
                        })))
                .then(Commands.literal("reset").requires(src -> src.hasPermission(2))
                        .then(Commands.argument("player", EntityArgument.player()).executes(ctx -> {
                            ServerPlayer t = EntityArgument.getPlayer(ctx, "player");
                            CallState.get(t.server).purge(t.getUUID());
                            CallQueue.clear(line(t.getUUID()));
                            syncPartner(t); // 2.3.0: the partner was forgotten too
                            ctx.getSource().sendSuccess(() -> Component.translatable("tcgshop.call.cmd.reset", t.getGameProfile().getName()), true);
                            return 1;
                        }))))));
    }

    /**
     * Queues a professor call. scriptId = a key of {@link CallScripts#IDS}; priority 0 advice, 1 progress, 2 milestone
     * (rings even inside the cooldown); args fill the %s placeholders of the script lines (plain strings; a translation
     * key is translated by the client). False if calls are off, the script is unknown, the player has no phone, or a
     * call of the same script / an equal or higher priority is already waiting.
     */
    public static boolean request(ServerPlayer p, String scriptId, int priority, String... args) {
        if (p == null || !CallsConfig.INSTANCE.enabled || !CallScripts.valid(scriptId) || !hasAnyPhone(p)) return false;
        if (!dev.tcgshop.story.Story.allowsCall(p, scriptId)) return false; // 2.3.0: story off / prologue not seen yet: no calls
        return offer(p, scriptId, priority, false, args);
    }

    /**
     * 2.3.0 (story phase 3): a short reaction call from the active partner (PartnerReactions#react). args = topic, extra
     * context tags (comma separated, may be ""), then the line args. Without {@code wait} it only rings when nothing else is
     * ringing, active or waiting (true = it rings at once); with {@code wait} it queues behind the others like a progress
     * call. False = no call (the caller sends a text instead).
     */
    public static boolean reactCall(ServerPlayer p, boolean wait, String... args) {
        if (p == null || !CallsConfig.INSTANCE.enabled || !hasAnyPhone(p) || partnerOf(p).isEmpty()) return false;
        if (silent(p)) return false; // 2.4.0: silent mode: the partner texts instead
        if (!dev.tcgshop.story.Story.allowsCall(p, dev.tcgshop.partners.PartnerLines.REACT_SCRIPT)) return false;
        CallQueue.Line l = line(p.getUUID());
        boolean idle = !l.busy() && l.queued() == null && l.backlog().isEmpty();
        if (!wait && !idle) return false;
        return offer(p, dev.tcgshop.partners.PartnerLines.REACT_SCRIPT, wait ? CallQueue.PROGRESS : CallQueue.MILESTONE, false, args);
    }

    /** TCG Phone or Basic Phone anywhere in the inventory (main, hotbar, off-hand). */
    public static boolean hasAnyPhone(ServerPlayer p) {
        return p != null && p.getInventory().contains(st -> st.is(TcgItems.TCG_PHONE) || st.is(TcgItems.BASIC_PHONE));
    }

    // ------------------------------------------------------------------ queue + ring

    private static final java.util.Set<String> SCAN_FAILED = new java.util.HashSet<>(); // 2.4.1

    /** 2.7.0: is this player on the phone, or is it ringing? */
    public static boolean busy(UUID id) {
        CallQueue.Line l = peek(id);
        return l != null && l.busy();
    }

    static CallQueue.Line line(UUID id) {
        return LINES.computeIfAbsent(id, k -> new CallQueue.Line());
    }

    private static boolean offer(ServerPlayer p, String script, int priority, boolean direct, String... args) {
        return offer(p, script, priority, direct, false, args);
    }

    /** 2.4.0: oak = the player calls Prof. Oak himself, whoever the partner is. */
    private static boolean offer(ServerPlayer p, String script, int priority, boolean direct, boolean oak, String... args) {
        String region = "";
        try {
            region = Progress.snapshot(p).region();
        } catch (Throwable ignored) {
            // progress unavailable: Prof. Oak
        }
        // 2.3.0: a chosen legacy professor (oak/elm/birch/rowan) calls with their own lines; other partners use the
        // region professor's script as the base; 2.3.0 phase 2: the client swaps in the partner's own lines (PartnerLines)
        // 2.3.0 (story): Prof. Oak places every story call himself
        String prof = oak || dev.tcgshop.story.StoryLogic.storyScript(script) ? "oak" : profOf(partnerOf(p), region);
        CallQueue.Call c = new CallQueue.Call(nextCallId++, script, prof, CallScripts.priority(priority), args, direct);
        CallQueue.Line l = line(p.getUUID());
        if (l.lastCallMs() <= Long.MIN_VALUE / 8) { // first use this session: the saved cooldown clock
            long saved = CallState.get(p.server).entry(p.getUUID()).lastCallMs;
            if (saved > 0) l.lastCallMs(saved);
        }
        if (!CallQueue.offer(l, c)) return false;
        if (oak) OAK_CALLS.add(c.id()); // 2.4.0
        return true;
    }

    /** 2.4.0: is Prof. Oak on the line instead of the partner? (story calls, and the player's calls to him). */
    private static boolean oakCall(@Nullable CallQueue.Call c) {
        return c != null && (dev.tcgshop.story.StoryLogic.storyScript(c.script()) || OAK_CALLS.contains(c.id()));
    }

    private static void tick(MinecraftServer server) {
        CallsConfig cfg = CallsConfig.INSTANCE;
        long now = System.currentTimeMillis();
        int t = server.getTickCount();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            UUID id = p.getUUID();
            CallQueue.Line l = LINES.get(id);
            if (l != null && l.ringing() != null) {
                CallQueue.Call r = l.ringing();
                if (!cfg.enabled || !hasAnyPhone(p)) { // calls turned off / the phone was dropped: the ring just stops
                    CallQueue.clear(l);
                    sendState(p, "stop", r.id());
                } else {
                    CallQueue.Call missed = CallQueue.timeout(l, now);
                    if (missed != null) {
                        sendState(p, "missed", missed.id());
                        missed(p, missed, CallState.MISSED);
                    } else if (t % 24 == 0) { // the buzz is heard by the players around (the owner hears the client's own)
                        p.serverLevel().playSound(p, p.getX(), p.getY(), p.getZ(), CallSounds.VIBRATE, SoundSource.PLAYERS, 0.5f, 1.0f);
                    }
                }
            }
            if (!cfg.enabled) continue;
            boolean rescan = RESCAN.remove(id);
            if (rescan || (t + (id.hashCode() & 0x7FFFFFFF)) % SCAN_TICKS == 0) {
                try {
                    scan(p);
                } catch (Throwable e) {
                    if (SCAN_FAILED.add(e.toString())) TcgShop.LOGGER.warn("[calls] scan failed for {}", p.getGameProfile().getName(), e); // 2.4.1: once each, no longer hidden
                }
                l = LINES.get(id);
            }
            if (l != null && CallQueue.canRing(l, now, cfg.minMinutesBetweenCalls * 60_000L) && !p.isDeadOrDying()) {
                // 2.4.0 (silent mode): it does not ring: a message with «Call back» and an entry in Recents, nothing else
                CallQueue.Call quiet = silent(p) && hasAnyPhone(p) ? CallQueue.silence(l, now) : null;
                if (quiet != null) missed(p, quiet, CallState.SILENCED);
                else ring(p, l, now);
            }
        }
    }

    private static void ring(ServerPlayer p, CallQueue.Line l, long now) {
        if (!hasAnyPhone(p) || !Net.INSTANCE.canSend(p, CallPayloads.Ring.ID)) {
            CallQueue.Call q = l.queued();
            List<CallQueue.Call> waiting = l.backlog(); // 2.2.0: the waiting milestones are kept too
            CallQueue.clear(l);
            if (q != null && q.priority() >= CallQueue.MILESTONE) pend(p, q.script());
            for (CallQueue.Call w : waiting) if (w.priority() >= CallQueue.MILESTONE) pend(p, w.script());
            return;
        }
        int ringTicks = CallsConfig.INSTANCE.ringSeconds * 20;
        CallQueue.Call c = CallQueue.startRing(l, now, ringTicks * 50L);
        if (c == null) return;
        CompoundTag ctx = context(p);
        Scenes.Scene scene = SceneRunner.sceneOf(c);
        if (scene != null) { // 2.4.0: a branching conversation: the lines follow when the player answers
            String face = SceneRunner.faceOf(scene);
            ctx.putBoolean("scene", true);
            ctx.putString("face", face);
            ctx.putString("partner", Partners.find(face) != null ? face : "");
            if (scene.owner().equals(Scenes.STORY)) ctx.putString("prof", "oak");
        } else {
            if (oakCall(c)) { // 2.3.0 (story): Prof. Oak on the video feed, whoever the partner is
                ctx.putString("partner", storyCaller());
                ctx.putString("prof", "oak");
            }
            // 2.3.0 (story phase 3): the server picks every line variant (never heard / never the same twice in a row)
            ctx.put("lv", dev.tcgshop.partners.Dialogue.forCall(p, c, callerOf(p, c)));
        }
        Net.INSTANCE.send(p, new CallPayloads.Ring(CallPayloads.ringTag(c, ringTicks, ctx)));
        if (!c.direct()) {
            MutableComponent prof = Component.translatable(callerKey(callerOf(p, c), c.prof())); // 2.3.0: the partner's name
            MutableComponent answer = Component.translatable("tcgshop.call.chat.answer").withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcgshop call answer " + c.id()))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("tcgshop.call.chat.answer.hover"))));
            MutableComponent decline = Component.translatable("tcgshop.call.chat.decline").withStyle(s -> s.withColor(ChatFormatting.RED)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcgshop call decline " + c.id())));
            p.sendSystemMessage(Component.translatable("tcgshop.call.chat.ringing", prof.withStyle(ChatFormatting.AQUA))
                    .withStyle(ChatFormatting.GRAY).append(" ").append(answer).append(" ").append(decline));
        }
    }

    private static void sendState(ServerPlayer p, String a, long id) {
        if (Net.INSTANCE.canSend(p, CallPayloads.State.ID)) Net.INSTANCE.send(p, new CallPayloads.State(CallPayloads.act(a, id)));
    }

    /** A milestone that could not ring (no phone): delivered by the next scan once the player carries a phone. */
    private static void pend(ServerPlayer p, String script) {
        CallState st = CallState.get(p.server);
        if (st.entry(p.getUUID()).fired.add("pending:" + script)) st.setDirty();
    }

    // ------------------------------------------------------------------ triggers

    private static void onChapterDone(Progress.ChapterDone d) {
        if (d == null || d.player() == null || !CallsConfig.INSTANCE.enabled || !CallsConfig.INSTANCE.callOnChapter) return;
        ServerPlayer p = d.player();
        String script = d.endGoal() ? "end_goal" : "chapter_" + d.chapter() + "_done";
        // 2.3.0 (story): with the story on (or not decided yet) Prof. Oak frames the chapter in the story; story off = no call
        if (dev.tcgshop.story.Story.enabled()) {
            if (dev.tcgshop.story.Story.mode(p.server, p.getUUID()) == dev.tcgshop.story.StoryLogic.OFF) return;
            if (d.endGoal()) return; // 2.5.0: Oak's last call belongs after the match (story.Story, "story_end_goal")
            script = dev.tcgshop.story.StoryLogic.chapterScript(d.chapter(), false);
        }
        if (!CallScripts.valid(script)) return;
        CallState st = CallState.get(p.server);
        CallState.Entry e = st.entry(p.getUUID());
        if (!e.fired.add("milestone:" + script)) return; // each milestone call happens once
        st.setDirty();
        if (!request(p, script, CallQueue.MILESTONE, String.valueOf(d.chapter()))) pend(p, script);
    }

    /** Whether a key moment is true right now. */
    private static boolean moment(ServerPlayer p, String key) {
        MinecraftServer s = p.server;
        UUID id = p.getUUID();
        return switch (key) {
            case "first_shop" -> ShopZones.highestOwned(s, id) != null;
            case "netherite_shop" -> ShopZones.highestOwned(s, id) == ShopTier.NETHERITE;
            case "first_rct_badge" -> safeCount(s, id, "rctgym:") >= 1;
            case "vevent_won" -> safeCount(s, id, "vevent:win:") >= 1;
            case "catch_card_first" -> safeHas(s, id, "catch:card");
            default -> key.startsWith("region_complete_") && safeCount(s, id, "rctgym:" + key.substring("region_complete_".length()) + ":") >= 8;
        };
    }

    private static String[] momentArgs(String key) {
        if (key.startsWith("region_complete_")) return new String[]{"tcgshop.call.region." + key.substring("region_complete_".length())};
        return new String[0];
    }

    /** Every 100 ticks per player (staggered) and right after an objective is done. */
    private static void scan(ServerPlayer p) {
        CallsConfig cfg = CallsConfig.INSTANCE;
        if (!hasAnyPhone(p)) return;
        if (dev.tcgshop.story.Story.prologueAgain(p)) return; // 2.6.1: they hung up on the first call: it rings once more
        // 2.3.0 (story): getting a phone does nothing by itself; calls start after the prologue (first phone open), never
        // with the story off (the Professor app still answers when the player dials)
        if (!dev.tcgshop.story.Story.active(p)) return;
        CallState st = CallState.get(p.server);
        CallState.Entry e = st.entry(p.getUUID());
        long gameTime = p.serverLevel().getGameTime();
        if (e.phoneSince < 0) {
            e.phoneSince = gameTime;
            st.setDirty();
        }
        if (!e.baselined) { // an existing save: what is already true never calls
            for (String k : MOMENTS) if (moment(p, k)) e.fired.add(k);
            e.baselined = true;
            st.setDirty();
        }
        // milestones that could not ring earlier (no phone back then)
        for (String f : List.copyOf(e.fired)) {
            if (!f.startsWith("pending:")) continue;
            String script = f.substring("pending:".length());
            if (CallScripts.valid(script) && offer(p, script, CallQueue.MILESTONE, false)) {
                e.fired.remove(f);
                st.setDirty();
            }
            return;
        }
        // 2.5.0: whoever the player rang hears about Don Cobbledome before anything else happens
        if (!e.silent && SceneRunner.donPending(p, partnerOf(p)) && canTalk(p, partnerOf(p))) {
            if (donCall(p, partnerOf(p), false) || !DON_RANG.containsKey(p.getUUID() + ":" + partnerOf(p))) return; // after a hang-up the rest goes on
        }
        // 2.3.0 (story phase 3): a missed story call rings again after a while until it is heard
        // 2.4.0: silent mode: it waits, without nagging, until silent mode is off
        if (cfg.storyRetryMinutes > 0 && !e.storyPending.isEmpty() && !e.silent) {
            long nowMs = System.currentTimeMillis();
            List<Map.Entry<String, Long>> waiting = new java.util.ArrayList<>(e.storyPending.entrySet());
            waiting.sort(Map.Entry.comparingByKey()); // 2.5.0: the chapters ring in order
            for (Map.Entry<String, Long> sp : waiting) {
                if (!CallScripts.valid(sp.getKey())) {
                    e.storyPending.remove(sp.getKey());
                    st.setDirty();
                    continue;
                }
                if (nowMs - sp.getValue() < cfg.storyRetryMinutes * 60_000L) {
                    if (sp.getKey().startsWith("story_ch_")) break; // the next chapter waits until this one was heard
                    continue;
                }
                if (offer(p, sp.getKey(), CallQueue.PROGRESS, false)) {
                    e.storyPending.put(sp.getKey(), nowMs);
                    st.setDirty();
                }
                break;
            }
        }
        if (cfg.introCall && !e.fired.contains("intro")) {
            // 2.3.0: the welcome call waits for the partner picker (a partner chosen, «Decide later», or 4x the delay as a
            // safety net for players who carry a phone but never open it)
            long since = gameTime - e.phoneSince;
            boolean waitPartner = partnerOf(p).isEmpty() && !PARTNER_SKIPPED.contains(p.getUUID()) && since < cfg.introDelaySeconds * 80L;
            if (!waitPartner && since >= cfg.introDelaySeconds * 20L && offer(p, "intro", CallQueue.PROGRESS, false)) {
                e.fired.add("intro");
                st.setDirty();
            }
            return; // nothing else before the welcome call
        }
        // 2.3.0 (phase 3): bond perks of the active partner (themed pack, daily check-in call)
        // 2.3.0 (phase 4): + rewards of 65 / 85 / 100 and the birthday call (a milestone: it rings even inside the cooldown)
        PartnerBond.perks(p, st, e, () -> cfg.plainCalls && offer(p, "checkin", CallQueue.ADVICE, false, PartnerBond.DAILY_ARG),
                () -> offer(p, "checkin", CallQueue.MILESTONE, false, dev.tcgshop.partners.PartnerRewards.BIRTHDAY_ARG));
        dev.tcgshop.partners.PartnerReactions.periodic(p, st, e); // 2.3.0 (phase 5): former partners text now and then
        CallQueue.Line wl = line(p.getUUID());
        if (!wl.busy() && wl.queued() == null && System.currentTimeMillis() - wl.lastCallMs() >= cfg.minMinutesBetweenCalls * 60_000L) {
            String[] w = SceneRunner.nextWholesaler(p); // 2.4.0: very rarely, the Wholesaler
            if (w != null && offer(p, SceneRunner.SCRIPT, CallQueue.PROGRESS, false, w)) {
                SceneRunner.wholesalerCalled(p);
                return;
            }
        }
        // 2.4.0: a partner with conversations calls when there is something to talk about; the one-way calls about
        // progress stay only for players without such a partner (config plainCalls = the old behaviour for everyone)
        String partner = partnerOf(p);
        if (!cfg.plainCalls && Scenes.has(partner)) {
            CallQueue.Line l = line(p.getUUID());
            if (!l.busy() && l.queued() == null && System.currentTimeMillis() - l.lastCallMs() >= cfg.minMinutesBetweenCalls * 60_000L) {
                String[] next = SceneRunner.nextFor(p, partner, e.bondOf(partner));
                if (next != null) offer(p, SceneRunner.SCRIPT, CallQueue.PROGRESS, false, next);
            }
            return;
        }
        if (cfg.callOnObjectives) {
            for (String k : MOMENTS) {
                if (e.fired.contains(k) || !moment(p, k)) continue;
                if (offer(p, k, CallQueue.PROGRESS, false, momentArgs(k))) {
                    e.fired.add(k);
                    st.setDirty();
                }
                break; // one new moment per scan; the next one waits its turn
            }
        }
        if (cfg.adviceCalls) {
            Progress.Snapshot snap = Progress.snapshot(p);
            long day = p.serverLevel().getDayTime() / 24000L;
            if (snap.stuckDays() >= cfg.stuckDays && !snap.next().isEmpty()
                    && (snap.done() != e.lastStuckDone || day - e.lastStuckDay >= cfg.stuckDays * 2L)) {
                String script = CallScripts.stuckScript(snap.next());
                if (offer(p, script, CallQueue.ADVICE, false)) {
                    e.lastStuckDone = snap.done();
                    e.lastStuckDay = day;
                    st.setDirty();
                }
            }
        }
    }

    private static int safeCount(MinecraftServer s, UUID id, String prefix) {
        try {
            return Progress.count(s, id, prefix);
        } catch (Throwable t) {
            return 0;
        }
    }

    private static boolean safeHas(MinecraftServer s, UUID id, String flag) {
        try {
            return Progress.has(s, id, flag);
        } catch (Throwable t) {
            return false;
        }
    }

    // ------------------------------------------------------------------ client actions

    private static void handle(ServerPlayer p, CompoundTag d) {
        String a = d.getString("a");
        long id = d.getLong("id");
        switch (a) {
            case "answer", "decline" -> act(p, a, id);
            case "hangup" -> { // 2.3.0 (phase 3): done = ended with «Goodbye» (finish bond)
                CallQueue.Line l = LINES.get(p.getUUID());
                CallQueue.Call c = l == null ? null : l.active();
                if (CallQueue.cancelDial(l, id)) { // 2.4.1: closed before they picked up
                    OAK_CALLS.remove(id);
                    return;
                }
                act(p, a, id);
                if (c != null && c.id() == id) SceneRunner.onHangup(p, c, d.getBoolean("done")); // 2.4.0
                if (d.getBoolean("done") && c != null && c.id() == id && !oakCall(c) && SceneRunner.sceneOf(c) == null)
                    PartnerBond.onFinished(p, c); // 2.3.0 (story): Oak's story calls give the partner no bond
                if (l == null || l.active() == null) OAK_CALLS.remove(id); // 2.4.0
            }
            case "scene_pick" -> SceneRunner.pick(p, id, d.getInt("n"), d.getInt("i")); // 2.4.0
            case "gift" -> PartnerBond.gift(p, d.getInt("slot")); // 2.3.0 (phase 3)
            case "hangout" -> dev.tcgshop.partners.PartnerHangouts.start(p, d.getString("k")); // 2.3.0 (phase 4)
            case "story" -> dev.tcgshop.story.Story.handle(p, d); // 2.3.0 (story): prologue / What's New / Settings / Title Match
            case "hangout_done" -> dev.tcgshop.partners.PartnerHangouts.done(p, d.getString("k"));
            case "asked" -> {
                CallQueue.Line l = LINES.get(p.getUUID());
                if (l == null || l.active() == null || l.active().id() != id) return;
                CallState st = CallState.get(p.server);
                CallState.Entry e = st.entry(p.getUUID());
                if (e.asked < Integer.MAX_VALUE) e.asked++;
                st.setDirty();
            }
            case "dial" -> dial(p);
            case "partner" -> setPartner(p, d.getString("p")); // 2.3.0
            case "partner_skip" -> PARTNER_SKIPPED.add(p.getUUID()); // 2.3.0: «Decide later» (this session)
            case "partner_sync" -> syncPartner(p); // 2.3.0
            // 2.4.0: Calls app
            case "phone_sync" -> PhoneContacts.sync(p);
            case "silent" -> setSilent(p, d.getBoolean("on"));
            case "contact" -> contact(p, d.getString("k"));
            case "recent" -> recent(p, d.getLong("n"));
            case "recents_seen" -> {
                CallState st = CallState.get(p.server);
                CallState.Entry e = st.entry(p.getUUID());
                if (e.seenRec == e.nextRec - 1) return;
                e.seenRec = e.nextRec - 1;
                st.setDirty();
                PhoneContacts.sync(p);
            }
            case "callback" -> callBack(p, d.contains("msg") ? d.getLong("msg") : -1);
            default -> {}
        }
    }

    private static void act(ServerPlayer p, String a, long id) {
        CallQueue.Line l = line(p.getUUID());
        long now = System.currentTimeMillis();
        CallState st = CallState.get(p.server);
        CallState.Entry e = st.entry(p.getUUID());
        switch (a) {
            case "answer" -> {
                CallQueue.Call c = CallQueue.answer(l, id, now);
                if (c == null) { // late click (it already stopped ringing)
                    if (l.active() == null || l.active().id() != id) sendState(p, "stop", id);
                    return;
                }
                e.answered++;
                e.lastCallMs = now;
                // 2.6.1: a story conversation stays pending until its last line was heard: hanging up, leaving the game or a crash
                // in the middle must not lose it (SceneRunner takes it off the list)
                if (dev.tcgshop.story.StoryLogic.storyScript(c.script()) && SceneRunner.sceneOf(c) != null && !c.script().startsWith(SceneRunner.PROLOGUE))
                    e.storyPending.put(c.script(), now);
                else e.storyPending.remove(c.script()); // 2.3.0 (story phase 3): heard at last
                st.setDirty();
                try {
                    Progress.mark(p, "call:answered");
                } catch (Throwable ignored) {
                    // progress unavailable
                }
                // chat [Answer]: the client opens the call screen when it sees the state
                sendState(p, "answered", id);
                if (!c.direct()) logCall(p, CallState.IN, whoOf(p, c), c.script(), java.util.Arrays.asList(c.args())); // 2.4.0
                if (SceneRunner.sceneOf(c) != null) SceneRunner.onAnswered(p, c); // 2.4.0: a conversation gives its bond at the end
                else if (!oakCall(c)) PartnerBond.onAnswered(p, c); // 2.3.0 (phase 3; calls to Prof. Oak: none)
            }
            case "decline" -> {
                CallQueue.Call c = CallQueue.decline(l, id, now);
                if (c == null) return;
                e.declined++;
                st.setDirty();
                sendState(p, "stop", id);
                missed(p, c, CallState.DECLINED);
            }
            case "hangup" -> {
                if (CallQueue.hangup(l, id, now) != null) {
                    e.lastCallMs = now;
                    st.setDirty();
                }
            }
            default -> {}
        }
    }

    /** Missed or declined: a phone message with «Call back» (and a chat line), remembered for /tcgshop call back. */
    private static void missed(ServerPlayer p, CallQueue.Call c, String how) { // 2.4.0: how = CallState.MISSED / DECLINED / SILENCED
        boolean declined = how.equals(CallState.DECLINED), quiet = how.equals(CallState.SILENCED);
        CallState st = CallState.get(p.server);
        CallState.Entry e = st.entry(p.getUUID());
        if (!declined) e.missed++;
        if (c.direct()) { st.setDirty(); return; } // the player's own call: nothing to call back
        if (PhoneContacts.onlyCallsYou(callerOf(p, c))) { // 2.7.1: nobody calls Don Cobbledome back: he rings again himself
            dev.tcgshop.story.Story.donMissed(p, SceneRunner.sceneOf(c));
            st.setDirty();
            logCall(p, how, whoOf(p, c), c.script(), new ArrayList<>(java.util.Arrays.asList(c.args())));
            if (!quiet) p.sendSystemMessage(Component.translatable(declined ? "tcgshop.call.chat.declined" : "tcgshop.call.chat.missed",
                    Component.translatable(callerKey(callerOf(p, c), c.prof()))).withStyle(ChatFormatting.GRAY));
            return;
        }
        e.missedScript = c.script();
        e.missedProf = c.prof();
        e.missedArgs = new ArrayList<>(java.util.Arrays.asList(c.args()));
        // 2.3.0 (story phase 3): a story call stays pending (it rings again later, CallsConfig#storyRetryMinutes)
        if (dev.tcgshop.story.StoryLogic.storyScript(c.script())) e.storyPending.put(c.script(), System.currentTimeMillis());
        st.setDirty();
        logCall(p, how, whoOf(p, c), c.script(), e.missedArgs); // 2.4.0
        if (!CallsConfig.INSTANCE.missedCallMessage) return;
        String callerKey = callerKey(callerOf(p, c), c.prof()); // 2.3.0
        Component profName = Component.translatable(callerKey);
        // 2.3.0 (story phase 3): a partner (or Prof. Oak on a story call) texts in their own words instead of the notice
        String bodyKey = declined ? "tcgshop.call.declined.body" : quiet ? "tcgshop.call.silenced.body" : "tcgshop.call.missed.body";
        Component body = Component.translatable(bodyKey, profName);
        dev.tcgshop.partners.Partners.Partner caller = Partners.find(callerOf(p, c));
        if (caller != null && CallsConfig.INSTANCE.missedCallTexts) {
            try {
                body = dev.tcgshop.partners.Dialogue.text(p.server, p.getUUID(), p, caller, List.of(dev.tcgshop.partners.PartnerLines.MISSED_CALL),
                        dev.tcgshop.partners.Dialogue.generic(dev.tcgshop.partners.PartnerLines.MISSED_CALL), declined ? java.util.Set.of("declined") : java.util.Set.of(),
                        bodyKey, profName);
            } catch (Throwable t) {
                TcgShop.LOGGER.debug("[calls] missed-call line failed: {}", t.toString());
            }
        }
        CompoundTag extra = new CompoundTag();
        extra.putString("script", c.script());
        extra.putString("prof", c.prof());
        extra.putString("partner", callerOf(p, c)); // 2.3.0: the call-back card shows the partner (Oak for story calls)
        ListTag args = new ListTag();
        for (String s : c.args()) args.add(StringTag.valueOf(s));
        extra.put("args", args);
        try {
            PhoneMessages.sendFull(p.server, p.getUUID(), callerKey, "", null, "", body, false, "call_back", extra);
        } catch (Throwable t) {
            TcgShop.LOGGER.debug("[calls] missed-call message failed: {}", t.toString());
        }
        if (quiet) return; // 2.4.0: silent mode: the message is all there is
        MutableComponent back = Component.translatable("tcgshop.call.chat.call_back").withStyle(s -> s.withColor(ChatFormatting.AQUA).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcgshop call back"))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("tcgshop.call.chat.call_back.hover"))));
        p.sendSystemMessage(Component.translatable(declined ? "tcgshop.call.chat.declined" : "tcgshop.call.chat.missed", profName)
                .withStyle(ChatFormatting.GRAY).append(" ").append(back));
    }

    // ------------------------------------------------------------------ 2.4.0: Calls app (contacts, recents, silent mode)

    /** Is silent mode on? (no call rings; texts still arrive). */
    public static boolean silent(ServerPlayer p) {
        CallState.Entry e = CallState.get(p.server).existing(p.getUUID());
        return e != null && e.silent;
    }

    /** Turns silent mode on or off. A call that is ringing right now stops and is logged as silenced. */
    public static void setSilent(ServerPlayer p, boolean on) {
        CallState st = CallState.get(p.server);
        CallState.Entry e = st.entry(p.getUUID());
        if (e.silent != on) {
            e.silent = on;
            st.setDirty();
            CallQueue.Line l = LINES.get(p.getUUID());
            CallQueue.Call r = l == null ? null : l.ringing();
            if (on && r != null && !r.direct() && CallQueue.decline(l, r.id(), System.currentTimeMillis()) != null) {
                sendState(p, "stop", r.id());
                missed(p, r, CallState.SILENCED);
            }
        }
        PhoneContacts.sync(p);
    }

    /** Adds a call to the player's Recents. type = a CallState kind, who = see {@link CallState.Rec}. */
    public static void logCall(ServerPlayer p, String type, String who, String script, List<String> args) {
        CallState st = CallState.get(p.server);
        st.entry(p.getUUID()).log(type, who, script, args, System.currentTimeMillis());
        st.setDirty();
        PhoneContacts.sync(p);
    }

    private static String whoOf(ServerPlayer p, CallQueue.Call c) {
        return PhoneContacts.face(callerOf(p, c), c.prof());
    }

    /** A contact of the Calls app was tapped ({@link PhoneContacts#KEYS}). */
    static void contact(ServerPlayer p, String key) {
        PhoneContacts.State s = PhoneContacts.state(p, key);
        if (!s.ready()) { // the app showed an old state
            sendState(p, "refused", 0);
            PhoneContacts.sync(p);
            return;
        }
        switch (key) {
            case PhoneContacts.PARTNER -> dial(p, false);
            case PhoneContacts.OAK -> dial(p, true);
            case PhoneContacts.WHOLESALER -> dialWholesaler(p);
            default -> npcCall(p, key);
        }
    }

    /** The NPCs that come to the player: the checked daily calls of PhoneUpgrades, with the result as a notice in the phone. */
    private static void npcCall(ServerPlayer p, String key) {
        boolean furniture = key.equals(PhoneContacts.FURNITURE);
        if (furniture) dev.tcgshop.phone.PhoneUpgrades.callFurniture(p);
        else dev.tcgshop.phone.PhoneUpgrades.call(p, key);
        boolean ok = dev.tcgshop.phone.PhoneUpgrades.callUsed(p, furniture); // only a call that worked is used up
        dev.tcgshop.phone.PhoneApps.notice(p, ok ? "success" : "error", "tcgshop.phone.contact." + key,
                ok ? "tcgshop.calls.notice.coming" : "tcgshop.calls.notice.failed");
        if (ok) logCall(p, CallState.OUT, "npc:" + key, "", List.of());
        else PhoneContacts.sync(p);
    }

    private static void noCallBack(ServerPlayer p) {
        sendState(p, "refused", 0);
        p.displayClientMessage(Component.translatable("tcgshop.call.no_call_back").withStyle(ChatFormatting.GRAY), true);
    }

    /** Recents: calls back (a call that was not answered is replayed; the others ring the same contact again). */
    static void recent(ServerPlayer p, long id) {
        CallState.Rec r = CallState.get(p.server).entry(p.getUUID()).rec(id);
        if (r == null) return;
        if (PhoneContacts.onlyCallsYou(r.who)) { // they call you, never the other way round (2.7.1: a missed call neither)
            noCallBack(p);
            return;
        }
        if (r.unanswered() && !r.returned && CallScripts.valid(r.script)) {
            if (!callBack(p, r.script, r.args)) sendState(p, "refused", 0);
            return;
        }
        String key = r.who.startsWith("npc:") ? r.who.substring(4)
                : r.who.equals(PhoneContacts.who(p, PhoneContacts.OAK)) && !r.who.equals(PhoneContacts.who(p, PhoneContacts.PARTNER)) ? PhoneContacts.OAK
                : PhoneContacts.PARTNER;
        contact(p, key);
    }

    /** The Calls app (2.2.0: the Professor app): a check-in call placed by the player. */
    private static void dial(ServerPlayer p) { dial(p, false); }

    private static void dial(ServerPlayer p, boolean oak) {
        CallsConfig cfg = CallsConfig.INSTANCE;
        if (!cfg.enabled || !cfg.professorApp || !hasAnyPhone(p)) {
            sendState(p, "refused", 0);
            return;
        }
        CallQueue.Line l = line(p.getUUID());
        freeLine(p, l);
        CallQueue.Call in = l.ringing(); // 2.4.1: they are calling right now: calling them is picking up
        if (in != null && whoOf(p, in).equals(PhoneContacts.who(p, oak ? PhoneContacts.OAK : PhoneContacts.PARTNER))) {
            act(p, "answer", in.id());
            return;
        }
        long now = System.currentTimeMillis(), cool = cfg.dialCooldownSeconds * 1000L, wait = CallQueue.dialWait(l, now, cool);
        if (!CallQueue.tryDial(l, now, cool)) {
            refuse(p, l.busy() ? 0 : wait);
            return;
        }
        String partner = oak ? "" : partnerOf(p); // 2.4.0: they have something to tell you, or it is a short check-in
        String[] next = null;
        try {
            if (!partner.isEmpty()) next = SceneRunner.nextFor(p, partner, CallState.get(p.server).entry(p.getUUID()).bondOf(partner));
        } catch (RuntimeException e) { // 2.4.1: never a dead line: they still pick up for a check-in
            TcgShop.LOGGER.warn("[calls] choosing a conversation with {} failed", partner, e);
        }
        if (next != null ? offer(p, SceneRunner.SCRIPT, CallQueue.PROGRESS, true, next) : offer(p, "checkin", CallQueue.PROGRESS, true, oak)) {
            CallState st = CallState.get(p.server);
            st.entry(p.getUUID()).placed++;
            st.setDirty();
            logCall(p, CallState.OUT, PhoneContacts.who(p, oak ? PhoneContacts.OAK : PhoneContacts.PARTNER), "", List.of()); // 2.4.0
            ring(p, l, System.currentTimeMillis());
        } else { // 2.4.1: always an answer
            CallQueue.undoDial(l);
            refuse(p, 0);
        }
    }

    /** 2.4.1: a call the player placed cannot go out; waitMs > 0 = they called a moment ago (the app shows the seconds). */
    private static void refuse(ServerPlayer p, long waitMs) {
        CompoundTag t = CallPayloads.act("refused", 0);
        t.putInt("s", (int) ((waitMs + 999) / 1000));
        if (Net.INSTANCE.canSend(p, CallPayloads.State.ID)) Net.INSTANCE.send(p, new CallPayloads.State(t));
    }

    /**
     * 2.4.1: the player is placing a call from the phone, so no call of theirs can still be on screen: one the server
     * believes to be going on (its hang-up got lost) ends here instead of keeping the line busy.
     */
    private static void freeLine(ServerPlayer p, CallQueue.Line l) {
        CallQueue.Call a = l.active();
        if (a != null && CallQueue.hangup(l, a.id(), System.currentTimeMillis()) != null) {
            SceneRunner.onHangup(p, a, true); // their hang-up got lost: a conversation that was at its end counts
            OAK_CALLS.remove(a.id());
        }
        if (l.ringing() != null && l.ringing().direct()) CallQueue.cancelDial(l, l.ringing().id());
    }

    /**
     * 2.4.0: the player calls the Wholesaler. Very rarely they have something to say; else it is the daily phone call that brings
     * them over (PhoneUpgrades checks the tier and the cooldown); without it nobody picks up.
     */
    public static void dialWholesaler(ServerPlayer p) {
        CallsConfig cfg = CallsConfig.INSTANCE;
        if (!cfg.enabled || !hasAnyPhone(p)) {
            sendState(p, "refused", 0);
            return;
        }
        CallQueue.Line l = line(p.getUUID());
        freeLine(p, l); // 2.4.1
        String[] next = SceneRunner.nextWholesaler(p);
        if (next == null && PhoneContacts.visitReady(p)) {
            npcCall(p, PhoneContacts.WHOLESALER);
            return;
        }
        if (next == null || !CallQueue.tryDial(l, System.currentTimeMillis(), 0L) || !offer(p, SceneRunner.SCRIPT, CallQueue.PROGRESS, true, next)) {
            sendState(p, "refused", 0);
            PhoneContacts.State s = PhoneContacts.state(p, PhoneContacts.WHOLESALER); // 2.7.3: and why
            p.displayClientMessage((switch (s.why()) {
                case "tier" -> Component.translatable("tcgshop.contact.wholesaler.no_answer.tier", dev.tcgshop.phone.PhoneUpgrades.tierName(s.tier()));
                case "today" -> Component.translatable("tcgshop.contact.wholesaler.no_answer.today", dev.tcgshop.phone.PhoneUpgrades.minutes(s.left()));
                default -> Component.translatable("tcgshop.contact.wholesaler.no_answer");
            }).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        SceneRunner.wholesalerCalled(p);
        logCall(p, CallState.OUT, "npc:" + PhoneContacts.WHOLESALER, "", List.of());
        ring(p, l, System.currentTimeMillis());
    }

    /** «Call back» (chat button, phone message, /tcgshop call back): replays the last missed call at once. */
    private static boolean callBack(ServerPlayer p, long msgId) {
        CallState.Entry e = CallState.get(p.server).entry(p.getUUID());
        String script = e.missedScript;
        List<String> args = e.missedArgs;
        if (msgId >= 0) {
            PhoneMessages.Msg m = PhoneMessages.find(p.server, p.getUUID(), msgId);
            if (m != null && "call_back".equals(m.kind)) {
                script = m.extra.getString("script");
                args = new ArrayList<>();
                ListTag l = m.extra.getList("args", Tag.TAG_STRING);
                for (int i = 0; i < l.size(); i++) args.add(l.getString(i));
            }
        }
        return callBack(p, script, args);
    }

    /** 2.4.0: replays that call now (also from Recents). */
    private static boolean callBack(ServerPlayer p, String script, List<String> args) {
        CallsConfig cfg = CallsConfig.INSTANCE;
        if (!cfg.enabled || !hasAnyPhone(p)) {
            p.displayClientMessage(Component.translatable(cfg.enabled ? "tcgshop.call.need_phone" : "tcgshop.call.disabled").withStyle(ChatFormatting.RED), true);
            return false;
        }
        Scenes.Scene was = SceneRunner.sceneOf(script, args); // 2.7.1: also the messages and missed calls of older saves
        if (was != null && PhoneContacts.onlyCallsYou(SceneRunner.faceOf(was))) {
            noCallBack(p);
            return false;
        }
        CallState st = CallState.get(p.server);
        CallState.Entry e = st.entry(p.getUUID());
        if (SceneRunner.SCRIPT.equals(script) && (args.size() < 2 || Scenes.find(args.get(0), args.get(1)) == null // 2.4.0: had since then
                || dev.tcgshop.scene.SceneState.get(p.server).entry(p.getUUID()).seen.containsKey(args.get(0) + "/" + args.get(1)))) {
            dial(p);
            return true;
        }
        if (!CallScripts.valid(script)) {
            p.displayClientMessage(Component.translatable("tcgshop.call.nothing_to_call_back").withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        CallQueue.Line l = line(p.getUUID());
        freeLine(p, l); // 2.4.1
        if (!CallQueue.tryDial(l, System.currentTimeMillis(), Math.min(5_000L, cfg.dialCooldownSeconds * 1000L))) {
            p.displayClientMessage(Component.translatable("tcgshop.call.busy").withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        if (!offer(p, script, CallQueue.PROGRESS, true, args.toArray(new String[0]))) return false;
        e.missedScript = "";
        e.missedArgs = new ArrayList<>();
        e.placed++;
        e.returned(script); // 2.4.0
        logCall(p, CallState.OUT, l.queued() != null ? whoOf(p, l.queued()) : PhoneContacts.who(p, PhoneContacts.PARTNER), "", List.of());
        ring(p, l, System.currentTimeMillis());
        return true;
    }

    /** 2.4.0: rings now, whatever else the line was doing (the prologue on the first phone open, admin tests). */
    public static boolean ringNow(ServerPlayer p, String script, String... args) {
        if (!CallsConfig.INSTANCE.enabled || !CallScripts.valid(script) || !hasAnyPhone(p)) return false;
        CallQueue.Line l = line(p.getUUID());
        if (l.active() != null) return false;
        CallQueue.Call r = CallQueue.clear(l);
        if (r != null) sendState(p, "stop", r.id());
        if (!offer(p, script, CallQueue.MILESTONE, false, args)) return false;
        ring(p, l, System.currentTimeMillis());
        return true;
    }

    private static int test(ServerPlayer p, String script) {
        if (!CallScripts.valid(script)) return 0;
        String[] args = switch (script) {
            case "hard_gym_beaten" -> new String[]{"tcgshop.leader.kanto_brock"};
            case "vevent_announce" -> new String[]{"Local Card Shop", "pocket"};
            case "react" -> new String[]{"react_badge", "", "tcgshop.leader.kanto_brock"}; // 2.3.0 (story phase 3)
            default -> script.startsWith("region_complete_") ? momentArgs(script)
                    : script.startsWith("chapter_") ? new String[]{script.substring(8, 9)} : new String[0];
        };
        CallQueue.Line l = line(p.getUUID());
        CallQueue.Call r = CallQueue.clear(l);
        if (r != null) sendState(p, "stop", r.id());
        if (!hasAnyPhone(p)) {
            p.displayClientMessage(Component.translatable("tcgshop.call.need_phone").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (offer(p, script, CallQueue.MILESTONE, false, args)) ring(p, l, System.currentTimeMillis());
        return 1;
    }

    // ------------------------------------------------------------------ dialogue context

    private static Field hardField;
    private static Class<?> hardClass;
    private static boolean hardResolved;

    /** Hard-mode gyms switch of the gyms part, read by reflection (calls must not compile-depend on it). */
    public static boolean hardModeOn() { // 2.3.0 (story phase 3): public for the dialogue context
        try {
            if (!hardResolved) {
                hardResolved = true;
                Class<?> c = Class.forName("dev.tcgshop.compat.rct.HardGymsConfig");
                hardClass = c;
                for (String n : new String[]{"enabled", "hardMode", "enable", "active"}) {
                    try {
                        Field f = c.getField(n);
                        if (f.getType() == boolean.class) { hardField = f; break; }
                    } catch (NoSuchFieldException ignored) {
                        // next name
                    }
                }
            }
            if (hardField == null || hardClass == null) return false;
            Object inst = hardClass.getField("INSTANCE").get(null);
            return inst != null && hardField.getBoolean(inst);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * The progress snapshot the client's dialogue uses for placeholders and question conditions: ch, next, done, total,
     * pct, region, stuck, days, end, rct, hard, badges, rbadges, hardWins, vwins, money, shop, answered, name.
     */
    public static CompoundTag context(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        MinecraftServer s = p.server;
        UUID id = p.getUUID();
        String region = "";
        try {
            Progress.Snapshot snap = Progress.snapshot(p);
            region = snap.region() == null ? "" : snap.region();
            t.putInt("ch", snap.chapter());
            t.putString("next", snap.next() == null ? "" : snap.next());
            t.putInt("done", snap.done());
            t.putInt("total", snap.total());
            t.putDouble("pct", snap.completion());
            t.putInt("stuck", snap.stuckDays());
            long day = p.serverLevel().getDayTime() / 24000L;
            t.putLong("days", Math.max(0, day - snap.dayJoined()));
            t.putBoolean("end", snap.chapter() > 6 || ((snap.next() == null || snap.next().isEmpty()) && snap.done() >= snap.total() && snap.total() > 0));
        } catch (Throwable e) {
            t.putInt("ch", 1);
            t.putString("next", "");
        }
        t.putString("region", region);
        String partner = partnerOf(p); // 2.3.0
        t.putString("prof", profOf(partner, region));
        t.putString("partner", partner);
        t.putInt("bond", partner.isEmpty() ? 0 : CallState.get(s).entry(id).bondOf(partner)); // 2.3.0 (phase 3): ringtone tier
        boolean rct = Platform.INSTANCE.isModLoaded("rctmod");
        t.putBoolean("rct", rct);
        t.putBoolean("hard", rct && hardModeOn());
        t.putInt("badges", safeCount(s, id, "rctgym:"));
        t.putInt("rbadges", region.isEmpty() ? 0 : safeCount(s, id, "rctgym:" + region + ":"));
        t.putInt("hardWins", safeCount(s, id, "rcthard:"));
        t.putInt("vwins", safeCount(s, id, "vevent:win:"));
        try {
            t.putLong("money", CobbleDollarsBridge.isAvailable() ? CobbleDollarsBridge.getBalance(p) : -1);
        } catch (Throwable e) {
            t.putLong("money", -1);
        }
        try {
            ShopTier best = ShopZones.highestOwned(s, id);
            t.putString("shop", best == null ? "" : best.name().toLowerCase(java.util.Locale.ROOT));
            t.putInt("shopRank", best == null ? -1 : best.ordinal());
        } catch (Throwable e) {
            t.putString("shop", "");
            t.putInt("shopRank", -1);
        }
        t.putInt("answered", CallState.get(s).entry(id).answered);
        t.putString("name", p.getGameProfile().getName());
        return t;
    }

    // ------------------------------------------------------------------ 2.3.0: partners

    /** The player's chosen partner if it still exists in partners.json, else "" (not chosen: the region professor calls). */
    public static String partnerOf(ServerPlayer p) {
        if (!dev.tcgshop.story.Story.active(p)) return ""; // 2.3.0 (story): story off = no partner (the professor answers)
        String id = CallState.get(p.server).entry(p.getUUID()).partner;
        return id != null && !id.isEmpty() && Partners.find(id) != null ? id : "";
    }

    /** 2.3.0 (story): the partner id a call shows: Prof. Oak's for story calls, else the player's partner. */
    static String callerOf(ServerPlayer p, CallQueue.Call c) {
        Scenes.Scene s = SceneRunner.sceneOf(c); // 2.4.0: a partner, "wholesaler", "don", "wren" or Prof. Oak
        if (s != null) return SceneRunner.faceOf(s);
        return oakCall(c) ? storyCaller() : partnerOf(p);
    }

    /** 2.3.0 (story): Prof. Oak's partner id when partners.json has him ("" = the legacy professor look). */
    static String storyCaller() {
        return Partners.find("oak") != null ? "oak" : "";
    }

    /** The professor whose script lines a call uses: a legacy professor partner, else the region's professor. */
    public static String profOf(String partner, String region) {
        return partner != null && CallScripts.PROFS.contains(partner) ? partner : CallScripts.profFor(region);
    }

    /** Lang key of the caller's name: the partner if chosen, else the professor. */
    public static String callerKey(String partner, String prof) {
        return partner == null || partner.isEmpty() ? "tcgshop.prof." + prof : SceneRunner.nameKey(partner); // 2.4.0: + the contacts
    }

    /** S2C {a: "partner", p, all, on}: the player's partner and whether every partner is selectable. */
    public static void syncPartner(ServerPlayer p) {
        if (p == null || !Net.INSTANCE.canSend(p, CallPayloads.State.ID)) return;
        CompoundTag t = CallPayloads.act("partner", 0);
        t.putString("p", partnerOf(p));
        t.putBoolean("all", CallsConfig.INSTANCE.allPartners);
        t.putBoolean("on", CallsConfig.INSTANCE.enabled);
        PartnerBond.writeSync(p, t); // 2.3.0 (phase 3)
        dev.tcgshop.partners.PartnerHangouts.writeSync(p, t); // 2.3.0 (phase 4)
        dev.tcgshop.story.Story.write(p, t); // 2.3.0 (story): mode, prologue, What's New, act, champion, Fair Market
        Net.INSTANCE.send(p, new CallPayloads.State(t));
        PhoneContacts.sync(p); // 2.4.0: the partner contact follows
    }

    /** 2.5.0: can a call about Don Cobbledome reach this player (now or later)? */
    public static boolean canTalk(ServerPlayer p, String partner) {
        return CallsConfig.INSTANCE.enabled && hasAnyPhone(p) && Scenes.find(partner, Scenes.DON) != null;
    }

    /** When the call about Don Cobbledome last rang (player + partner), so that hanging up does not make it ring at once. */
    private static final java.util.Map<String, Long> DON_RANG = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long DON_FIRST_MS = 6_000L;

    /** 2.5.0: the call about Don Cobbledome, until it was heard to the end. own = the player places it. */
    private static boolean donCall(ServerPlayer p, String partner, boolean own) {
        if (!canTalk(p, partner) || !SceneRunner.donPending(p, partner)) return false;
        CallQueue.Line l = line(p.getUUID());
        long now = System.currentTimeMillis();
        if (l.busy()) return false; // the scan rings later
        String k = p.getUUID() + ":" + partner;
        int retry = CallsConfig.INSTANCE.storyRetryMinutes; // 0 = missed calls never ring again
        Long rang = DON_RANG.get(k);
        if (!own && (rang != null && (retry <= 0 || now - rang < retry * 60_000L) || now - l.lastCallMs() < DON_FIRST_MS)) return false;
        if (!offer(p, SceneRunner.SCRIPT, own ? CallQueue.PROGRESS : CallQueue.MILESTONE, own, partner, Scenes.DON)) return false;
        DON_RANG.put(k, now);
        if (own) {
            logCall(p, CallState.OUT, PhoneContacts.who(p, PhoneContacts.PARTNER), "", List.of());
            ring(p, l, now);
        }
        return true;
    }

    /** C2S from the picker: a known, selectable id becomes the partner (anything else just re-syncs the current one). */
    private static void setPartner(ServerPlayer p, String id) {
        if (id == null || !Partners.selectable(id) || !dev.tcgshop.story.Story.active(p)) { // 2.3.0 (story): no partners with the story off
            syncPartner(p);
            return;
        }
        CallState st = CallState.get(p.server);
        CallState.Entry e = st.entry(p.getUUID());
        if (!id.equals(e.partner)) {
            e.partner = id;
            dev.tcgshop.partners.PartnerReactions.onSwitch(p.server, e); // 2.3.0 (phase 5): former partners wait a while
            st.setDirty();
        }
        PARTNER_SKIPPED.remove(p.getUUID());
        syncPartner(p);
        dev.tcgshop.partners.games.PartnerGames.sync(p); // 2.4.0
        dev.tcgshop.story.Story.warned(p, id); // 2.5.0: what they say when they hear they are on the list
        donCall(p, id, true); // 2.5.0: the pick is a call: the player tells them everything, they say who Don Cobbledome is
        p.displayClientMessage(Component.translatable("tcgshop.partner.chosen", Component.translatable(Partners.nameKey(id)))
                .withStyle(ChatFormatting.AQUA), true);
    }

    /** Selftest hook: the live line of a player (null if none). */
    static @Nullable CallQueue.Line peek(UUID id) {
        return LINES.get(id);
    }

    /** Selftest hook: drops a (fake) player's live line. */
    static void forget(UUID id) {
        LINES.remove(id);
        RESCAN.remove(id);
    }
}
