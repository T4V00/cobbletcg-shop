package dev.tcgshop.compat.rct;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.economy.CobbleDollarsBridge;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * 2.2.0: Hard Mode for the 32 Cobbleverse gym leaders (Radical Cobblemon Trainers). Entry point ({@link #register} from
 * TcgShop init).
 *
 * <p>How: a runtime patch of RCT's live data, no datapack override (world datapacks are ordered per save and could not
 * reliably override COBBLEVERSE-RCT-DP on both loaders). For every leader with a valid Hard Mode team
 * ({@link HardTeams}), {@link #apply} remembers the original TrainerTeam + maxTrainerDefeats, puts the hard team into
 * TrainerMobData.trainerTeam (RCT reads the battle format and rules from there at battle start), registers it in the
 * rctapi TrainerRegistry (RCT takes the Pokémon from there) and, when allowed, raises maxTrainerDefeats to 2 so a
 * leader beaten in normal mode can be fought once more in Hard Mode (the badge loot only drops on the first defeat).
 * Off = the originals are put back the same way. Every team keeps the leader's original max level, so RCT's level cap
 * is unchanged; a leader whose datapack team no longer matches our table is skipped.
 *
 * <p>When: after server start and every data reload RCT reloads its trainers (asynchronously); we poll until it is
 * done, and a 5 s watchdog re-applies whenever RCT replaced its data on its own. Idempotent.
 *
 * <p>Rewards: an rctapi BATTLE_ENDED listener. Any leader beaten -> Progress flag "rctgym:&lt;region&gt;:&lt;id&gt;"; a leader
 * beaten while it fought with its Hard Mode team -> once per player: $50,000 (owed if the bank is missing), that
 * leader's Gym Leader Card, "rcthard:&lt;id&gt;", advancements, a title, a server announcement and a professor call.
 */
public final class HardGyms {
    private HardGyms() {}

    /** Original data of one patched TrainerMobData (identity key). */
    private record Orig(Object team, int maxDefeats, boolean hadDialog, @Nullable Object dialog) {}

    private static final Map<Object, Orig> ORIG = new IdentityHashMap<>();
    /** Every Hard Mode TrainerTeam object we ever put into RCT (identity), to recognise a patched TrainerMobData. */
    private static final Set<Object> HARD_TEAMS = Collections.newSetFromMap(new IdentityHashMap<>());
    /** TrainerNPC (rctapi) -> leader id, for every NPC we registered (weak: RCT drops them on reload). */
    private static final Map<Object, String> NPC_IDS = Collections.synchronizedMap(new WeakHashMap<>());
    /** The TrainerNPCs that fight with a Hard Mode team. */
    private static final Set<Object> HARD_NPCS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    /** Leaders currently fighting with their Hard Mode team. */
    private static final Set<String> PATCHED = new LinkedHashSet<>();
    /** Leaders that could not be patched in this load and why (cleared on reload). */
    private static final Map<String, String> FAILED = new LinkedHashMap<>();
    /** Players who joined: RCT import + owed money after a short delay (RCT loads its player data on join too). */
    private static final Map<UUID, Integer> JOIN_QUEUE = new HashMap<>();

    @Nullable private static MinecraftServer server;
    private static volatile boolean applyRequested;
    private static int pollTicks, tickCounter;
    private static boolean registered, listening, waitWarned;

    static final String DIALOG_KEY = "on_battle_start";
    static final ResourceLocation ADV_FIRST = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "rcthard/first");
    static final ResourceLocation ADV_ALL = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "rcthard/all");

    public static void register() {
        if (registered) return;
        registered = true;
        HardGymsConfig.load();
        RctItems.init();
        ServerEvents.STARTED.register(s -> {
            server = s;
            HardTeams.invalidate();
            FAILED.clear();
            requestApply();
            listen();
        });
        ServerEvents.DATAPACK_RELOADED.register((s, ok) -> {
            HardTeams.invalidate();
            FAILED.clear();
            requestApply();
        });
        ServerEvents.STOPPED.register(s -> {
            server = null;
            ORIG.clear();
            HARD_TEAMS.clear();
            NPC_IDS.clear();
            HARD_NPCS.clear();
            PATCHED.clear();
            FAILED.clear();
            JOIN_QUEUE.clear();
            HardTeams.invalidate();
        });
        ServerEvents.TICK_END.register(HardGyms::tick);
        PlayerEvents.JOIN.register(p -> JOIN_QUEUE.put(p.getUUID(), 40));
        ServerEvents.COMMANDS.register((d, ctx, sel) -> d.register(Commands.literal("tcghardgyms")
                .executes(c -> status(c.getSource()))
                .then(Commands.literal("status").executes(c -> status(c.getSource())))
                .then(Commands.literal("list").executes(c -> list(c.getSource())))
                .then(Commands.literal("on").requires(s -> s.hasPermission(2)).executes(c -> toggle(c.getSource(), true)))
                .then(Commands.literal("off").requires(s -> s.hasPermission(2)).executes(c -> toggle(c.getSource(), false)))
                .then(Commands.literal("card").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("leader", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(RctGyms.leaders().stream().map(RctGyms.Leader::trainerId), b))
                                .executes(c -> giveCard(c.getSource(), StringArgumentType.getString(c, "leader")))))));
    }

    /** 2.2.0: config reload: re-read the team files (bagFullRestores is baked into them) and retry failed leaders. */
    static void onConfigReload() {
        HardTeams.invalidate();
        synchronized (HardGyms.class) {
            FAILED.clear();
        }
    }

    /** Re-apply soon (config reload, data reload, toggle). Safe from any thread. */
    public static void requestApply() {
        applyRequested = true;
        pollTicks = 0;
        waitWarned = false;
    }

    private static void tick(MinecraftServer s) {
        tickCounter++;
        if (!JOIN_QUEUE.isEmpty()) {
            Iterator<Map.Entry<UUID, Integer>> it = JOIN_QUEUE.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, Integer> e = it.next();
                int left = e.getValue() - 1;
                if (left > 0) {
                    e.setValue(left);
                    continue;
                }
                it.remove();
                ServerPlayer p = s.getPlayerList().getPlayer(e.getKey());
                if (p != null) onJoin(p);
            }
        }
        if (applyRequested) {
            if (tickCounter % 20 != 0) return;
            if (tryApply(s)) {
                applyRequested = false;
            } else if ((pollTicks += 20) >= 20 * 60 && !waitWarned) {
                waitWarned = true; // keep polling, but say it once
                if (HardGymsConfig.INSTANCE.enabled) // 2.2.0: no warning while Hard Mode is off
                    TcgShop.LOGGER.warn("[tcgshop] Hard Mode gyms: RCT trainers still not loaded after 60 s ({})", RctReflect.failure());
            }
            return;
        }
        // watchdog: RCT may reload its trainers by itself (e.g. its own reload command); re-patch when needed
        if (tickCounter % 100 == 0 && (HardGymsConfig.INSTANCE.enabled || !PATCHED.isEmpty())) tryApply(s);
    }

    /** One apply attempt. False = RCT not ready yet (retry later). True = done (or nothing to do). */
    static boolean tryApply(MinecraftServer s) {
        if (s == null || !RctReflect.available()) return true; // rctmod absent: nothing to patch, no exception
        Object mgr = RctReflect.trainerManager();
        if (mgr == null || RctReflect.isLoading(mgr)) return false;
        if (RctReflect.mobData(mgr, RctGyms.leaders().get(0).trainerId()) == null) {
            // 2.2.0: RCT finished loading but has no Cobbleverse leaders (no / renamed COBBLEVERSE-RCT-DP): done, say why
            synchronized (HardGyms.class) {
                FAILED.put("*", "Cobbleverse RCT datapack not found (no trainer " + RctGyms.leaders().get(0).trainerId() + ")");
            }
            PATCHED.clear();
            return true;
        }
        synchronized (HardGyms.class) {
            FAILED.remove("*");
        }
        return apply(s, mgr, HardGymsConfig.INSTANCE.enabled);
    }

    /** Patch (on) or restore (off) every leader. Server thread. */
    static synchronized boolean apply(MinecraftServer s, Object mgr, boolean on) {
        Object registry = RctReflect.registry();
        if (registry == null) return false;
        HardGymsConfig cfg = HardGymsConfig.INSTANCE;
        Set<Object> live = Collections.newSetFromMap(new IdentityHashMap<>());
        int changed = 0;
        for (RctGyms.Leader l : RctGyms.leaders()) {
            String id = l.trainerId();
            Object data = RctReflect.mobData(mgr, id);
            if (data == null) {
                PATCHED.remove(id);
                continue;
            }
            live.add(data);
            try {
                Object cur = RctReflect.team(data);
                boolean patched = cur != null && HARD_TEAMS.contains(cur);
                Object hard = on && !cfg.excluded(id) && !FAILED.containsKey(id) ? HardTeams.team(s, id) : null;
                if (hard != null) {
                    if (patched && cur == hard) {
                        PATCHED.add(id);
                        continue;
                    }
                    if (!patched) {
                        // safety: the hard team must keep the ORIGINAL max level, or RCT's level cap would move
                        int origMax = cur == null ? 0 : RctReflect.maxLevel(cur);
                        if (origMax != l.levelCap()) {
                            FAILED.put(id, "original team max level " + origMax + " != " + l.levelCap() + " (datapack changed?)");
                            TcgShop.LOGGER.warn("[tcgshop] Hard Mode: {} left in normal mode: {}", id, FAILED.get(id));
                            continue;
                        }
                        Map<String, Object> dialog = RctReflect.dialog(data);
                        boolean had = dialog != null && dialog.containsKey(DIALOG_KEY);
                        ORIG.put(data, new Orig(cur, RctReflect.maxDefeats(data), had, had ? dialog.get(DIALOG_KEY) : null));
                    }
                    Orig o = ORIG.get(data);
                    HARD_TEAMS.add(hard);
                    RctReflect.setTeam(data, hard);
                    if (o != null) RctReflect.setMaxDefeats(data, cfg.allowRematchAfterNormalWin ? Math.max(o.maxDefeats(), 2) : o.maxDefeats());
                    setDialog(data, cfg.hardDialog ? RctReflect.dialogLine("tcgshop.rcthard.dialog." + id) : null, o, true);
                    try {
                        Object npc = RctReflect.registerNpc(registry, id, hard);
                        if (npc != null) {
                            NPC_IDS.put(npc, id);
                            HARD_NPCS.add(npc);
                        }
                        PATCHED.add(id);
                        changed++;
                    } catch (Throwable t) {
                        FAILED.put(id, "RCT rejected the team: " + t.getMessage());
                        TcgShop.LOGGER.warn("[tcgshop] Hard Mode: RCT rejected the team of {}, keeping the normal one", id, t);
                        restore(registry, data, id, o);
                    }
                } else if (patched) {
                    restore(registry, data, id, ORIG.get(data));
                    changed++;
                } else {
                    PATCHED.remove(id);
                    // remember the NPC of an unpatched leader too (battle end -> "rctgym:" flag)
                    Object npc = RctReflect.trainerById(registry, id);
                    if (npc != null) NPC_IDS.put(npc, id);
                }
            } catch (Throwable t) {
                FAILED.put(id, t.getClass().getSimpleName() + ": " + t.getMessage());
                TcgShop.LOGGER.warn("[tcgshop] Hard Mode: could not patch {}", id, t);
            }
        }
        ORIG.keySet().removeIf(k -> !live.contains(k)); // TrainerMobData objects RCT has thrown away
        if (changed > 0)
            TcgShop.LOGGER.info("[tcgshop] Hard Mode gyms {}: {} / {} leaders in Hard Mode", on ? "ON" : "OFF", PATCHED.size(), RctGyms.leaders().size());
        return true;
    }

    private static void restore(Object registry, Object data, String id, @Nullable Orig o) {
        PATCHED.remove(id);
        if (o == null) {
            TcgShop.LOGGER.warn("[tcgshop] Hard Mode: lost the original team of {} (it returns with the next data reload)", id);
            return;
        }
        try {
            RctReflect.setTeam(data, o.team());
            RctReflect.setMaxDefeats(data, o.maxDefeats());
            setDialog(data, null, o, false);
            Object npc = RctReflect.registerNpc(registry, id, o.team());
            if (npc != null) NPC_IDS.put(npc, id);
        } catch (Throwable t) {
            TcgShop.LOGGER.warn("[tcgshop] Hard Mode: could not restore {}", id, t);
        }
    }

    /** hard = put our line (when not null); !hard = put the original back (or remove ours). Immutable maps: skipped. */
    private static void setDialog(Object data, @Nullable Object line, @Nullable Orig o, boolean hard) {
        Map<String, Object> dialog = RctReflect.dialog(data);
        if (dialog == null) return;
        try {
            if (hard && line != null) {
                dialog.put(DIALOG_KEY, line);
            } else if (o != null && o.hadDialog()) {
                dialog.put(DIALOG_KEY, o.dialog());
            } else {
                dialog.remove(DIALOG_KEY);
            }
        } catch (UnsupportedOperationException ignored) {
            // immutable: keep RCT's line
        }
    }

    // ------------------------------------------------------------------ battles

    private static void listen() {
        if (listening || !RctReflect.available()) return;
        boolean a = RctReflect.listen(false, state -> {
            RctReflect.Battle b = RctReflect.battle(state);
            MinecraftServer s = server;
            if (b != null && s != null) s.execute(() -> onStarted(b));
        });
        boolean e = RctReflect.listen(true, state -> {
            RctReflect.Battle b = RctReflect.battle(state);
            MinecraftServer s = server;
            if (b != null && s != null) s.execute(() -> onEnded(b));
        });
        listening = a && e;
    }

    @Nullable
    private static String leaderOf(Object trainer) {
        if (!RctReflect.isNpc(trainer)) return null;
        String id = NPC_IDS.get(trainer);
        if (id == null) id = RctReflect.mobTrainerId(RctReflect.npcEntity(trainer));
        return RctGyms.isLeader(id) ? id : null;
    }

    private static void onStarted(RctReflect.Battle b) {
        List<Object> all = new ArrayList<>(b.side1());
        all.addAll(b.side2());
        for (Object t : all) {
            String id = leaderOf(t);
            if (id == null || !HARD_NPCS.contains(t)) continue;
            RctGyms.Leader l = RctGyms.byId(id);
            for (Object o : all) {
                ServerPlayer p = RctReflect.player(o);
                if (p == null || server == null) continue;
                boolean claimed = HardRewards.get(server).claimed(p.getUUID(), id);
                MutableComponent msg = claimed
                        ? Component.translatable("tcgshop.rcthard.already_claimed", Component.translatable(l.nameKey()))
                        : Component.translatable("tcgshop.rcthard.started", money(HardGymsConfig.INSTANCE.rewardCd));
                p.displayClientMessage(msg.withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD), true);
                if (ablePokemon(p) < 2)
                    p.sendSystemMessage(Component.translatable("tcgshop.rcthard.need_two").withStyle(ChatFormatting.RED));
            }
        }
    }

    private static void onEnded(RctReflect.Battle b) {
        if (b.forced() || server == null) return;
        for (Object loser : b.losers()) {
            leagueWin(b, loser); // 2.3.0 (story): Elite Four / Champion wins
            String id = leaderOf(loser);
            if (id == null) continue;
            RctGyms.Leader l = RctGyms.byId(id);
            boolean hard = HARD_NPCS.contains(loser);
            for (Object w : b.winners()) {
                ServerPlayer p = RctReflect.player(w);
                if (p == null) continue;
                String flag = "rctgym:" + l.region() + ":" + id;
                boolean fresh = !has(p, flag); // 2.3.0 (story phase 3): a new badge = the partner reacts
                mark(p, flag);
                if (fresh) reactBadge(p, l);
                if (hard) onHardWin(p, l);
            }
        }
    }

    /**
     * 2.3.0 (story): a lost battle of a region's Elite Four member or Champion records "rcte4:&lt;region&gt;:&lt;id&gt;" /
     * "rctchamp:&lt;region&gt;" for every winning player (StoryLeague).
     */
    private static void leagueWin(RctReflect.Battle b, Object loser) {
        try {
            if (!RctReflect.isNpc(loser)) return;
            String id = NPC_IDS.get(loser);
            if (id == null) id = RctReflect.mobTrainerId(RctReflect.npcEntity(loser));
            List<String> flags = dev.tcgshop.story.StoryLeague.flags(id);
            if (flags.isEmpty()) return;
            dev.tcgshop.story.StoryLeague.Member m = dev.tcgshop.story.StoryLeague.byId(id);
            for (Object w : b.winners()) {
                ServerPlayer p = RctReflect.player(w);
                if (p == null) continue;
                for (String f : flags) {
                    boolean fresh = !has(p, f);
                    mark(p, f);
                    // 2.3.0 (story phase 3): the partner reacts to a new Elite Four win (Champions: Story's reaction beat)
                    if (fresh && m != null && !m.champion()) {
                        try {
                            dev.tcgshop.partners.PartnerReactions.onEliteFour(p, m.region(), m.trainerId());
                        } catch (Throwable ignored) {
                            // partners unavailable
                        }
                    }
                }
            }
        } catch (Throwable t) {
            TcgShop.LOGGER.debug("[tcgshop] story: league win not recorded", t);
        }
    }

    /** The first-time Hard Mode reward of one leader (once per player). Also used by the selftest (dry). */
    static void onHardWin(ServerPlayer p, RctGyms.Leader l) {
        MinecraftServer s = p.server;
        HardRewards rewards = HardRewards.get(s);
        HardGymsConfig cfg = HardGymsConfig.INSTANCE;
        Component leader = Component.translatable(l.nameKey());
        if (!rewards.claim(p.getUUID(), l.trainerId())) {
            p.sendSystemMessage(Component.translatable("tcgshop.rcthard.won_again", leader).withStyle(ChatFormatting.GRAY));
            return;
        }
        long amount = cfg.rewardCd;
        boolean owed = false;
        if (amount > 0 && !(CobbleDollarsBridge.isAvailable() && CobbleDollarsBridge.add(p, amount))) {
            rewards.addOwed(p.getUUID(), amount);
            owed = true;
        }
        if (cfg.leaderCards) {
            ItemStack card = RctItems.card(l, p.getGameProfile().getName(), p.level().getDayTime() / 24000L + 1, true);
            if (!p.getInventory().add(card)) p.drop(card, false);
        }
        mark(p, "rcthard:" + l.trainerId());
        award(p, ADV_FIRST);
        int done = rewards.count(p.getUUID());
        p.sendSystemMessage(Component.translatable("tcgshop.rcthard.reward", leader, money(amount)).withStyle(ChatFormatting.GOLD));
        if (owed) p.sendSystemMessage(Component.translatable("tcgshop.rcthard.reward_owed", money(amount)).withStyle(ChatFormatting.YELLOW));
        p.sendSystemMessage(Component.translatable("tcgshop.rcthard.progress", done, RctGyms.leaders().size()).withStyle(ChatFormatting.GRAY));
        try {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 60, 20));
            p.connection.send(new ClientboundSetTitleTextPacket(Component.translatable("tcgshop.rcthard.title").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.translatable("tcgshop.rcthard.subtitle", leader).withStyle(ChatFormatting.LIGHT_PURPLE)));
        } catch (Throwable ignored) {
            // no connection (fake player / selftest)
        }
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
        if (done >= RctGyms.leaders().size()) {
            award(p, ADV_ALL);
            s.getPlayerList().broadcastSystemMessage(Component.translatable("tcgshop.rcthard.all_done", p.getDisplayName())
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        } else if (cfg.announce) {
            s.getPlayerList().broadcastSystemMessage(Component.translatable("tcgshop.rcthard.announce", p.getDisplayName(), leader)
                    .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        }
        try {
            dev.tcgshop.calls.Calls.request(p, "hard_gym_beaten", 2, l.nameKey());
        } catch (Throwable ignored) {
            // calls off / absent: the reward stands
        }
    }

    private static void onJoin(ServerPlayer p) {
        try {
            for (String id : RctGyms.defeated(p)) {
                RctGyms.Leader l = RctGyms.byId(id);
                if (l != null) mark(p, "rctgym:" + l.region() + ":" + id);
            }
            // 2.3.0 (story): Elite Four and Champions beaten before the story tracked them
            if (RctGyms.available()) for (String id : RctReflect.defeatedIds(p))
                for (String f : dev.tcgshop.story.StoryLeague.flags(id)) mark(p, f);
        } catch (Throwable t) {
            TcgShop.LOGGER.debug("[tcgshop] Hard Mode: RCT defeat import failed", t);
        }
        payOwed(p);
    }

    /** Pays what a player is owed once the bank works. True when something was paid. */
    static boolean payOwed(ServerPlayer p) {
        HardRewards r = HardRewards.get(p.server);
        long o = r.peekOwed(p.getUUID());
        if (o <= 0 || !CobbleDollarsBridge.isAvailable() || !CobbleDollarsBridge.add(p, o)) return false;
        r.takeOwed(p.getUUID());
        p.sendSystemMessage(Component.translatable("tcgshop.rcthard.owed_paid", money(o)).withStyle(ChatFormatting.GOLD));
        return true;
    }

    /** 2.3.0 (story phase 3): whether a progress flag is already recorded (false if progress is unavailable). */
    private static boolean has(ServerPlayer p, String flag) {
        try {
            return dev.tcgshop.progress.Progress.has(p.server, p.getUUID(), flag);
        } catch (Throwable t) {
            return true; // unknown: no reaction
        }
    }

    /** 2.3.0 (story phase 3): the partner's reaction to a new Cobbleverse badge. */
    private static void reactBadge(ServerPlayer p, RctGyms.Leader l) {
        try {
            int total = dev.tcgshop.progress.Progress.count(p.server, p.getUUID(), "rctgym:");
            int region = dev.tcgshop.progress.Progress.count(p.server, p.getUUID(), "rctgym:" + l.region() + ":");
            dev.tcgshop.partners.PartnerReactions.onRctBadge(p, l.region(), l.trainerId(), total, region);
        } catch (Throwable ignored) {
            // partners / progress unavailable
        }
    }

    private static void mark(ServerPlayer p, String flag) {
        try {
            dev.tcgshop.progress.Progress.mark(p, flag);
        } catch (Throwable t) {
            TcgShop.LOGGER.debug("[tcgshop] Progress flag {} not recorded", flag, t);
        }
    }

    private static void award(ServerPlayer p, ResourceLocation id) {
        try {
            AdvancementHolder adv = p.server.getAdvancements().get(id);
            if (adv == null) return;
            for (String crit : adv.value().criteria().keySet()) p.getAdvancements().award(adv, crit);
        } catch (Throwable ignored) {
            // advancement data missing: not fatal
        }
    }

    static String money(long v) {
        return String.format(java.util.Locale.ROOT, "$%,d", v);
    }

    /** Pokémon in the party that can still fight (6 when it cannot be read: no false warning). */
    static int ablePokemon(ServerPlayer p) {
        try {
            Object party = Class.forName("com.cobblemon.mod.common.util.PlayerExtensionsKt").getMethod("party", ServerPlayer.class).invoke(null, p);
            int n = 0;
            for (Object pk : (Iterable<?>) party) {
                if (pk == null) continue;
                Object fainted = pk.getClass().getMethod("isFainted").invoke(pk);
                if (!(fainted instanceof Boolean f && f)) n++;
            }
            return n;
        } catch (Throwable t) {
            return 6;
        }
    }

    // ------------------------------------------------------------------ status (also for the selftest / other parts)

    public static int patchedCount() {
        return PATCHED.size();
    }

    public static Set<String> patched() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(PATCHED));
    }

    public static Map<String, String> failed() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(FAILED));
    }

    // ------------------------------------------------------------------ /tcghardgyms

    private static int status(CommandSourceStack src) {
        MinecraftServer s = src.getServer();
        HardGymsConfig cfg = HardGymsConfig.INSTANCE;
        src.sendSuccess(() -> Component.translatable("tcgshop.rcthard.cmd.header").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        src.sendSuccess(() -> Component.translatable(cfg.enabled ? "tcgshop.rcthard.cmd.on" : "tcgshop.rcthard.cmd.off")
                .withStyle(cfg.enabled ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
        if (!RctReflect.available()) {
            src.sendSuccess(() -> Component.translatable("tcgshop.rcthard.cmd.no_rct", RctReflect.failure()).withStyle(ChatFormatting.RED), false);
            return 1;
        }
        int ready = HardTeams.validCount(s);
        src.sendSuccess(() -> Component.translatable("tcgshop.rcthard.cmd.teams", ready, RctGyms.leaders().size(), PATCHED.size()), false);
        if (src.hasPermission(2)) {
            Map<String, String> bad = new LinkedHashMap<>(HardTeams.invalid(s));
            bad.putAll(FAILED);
            for (Map.Entry<String, String> e : bad.entrySet())
                src.sendSuccess(() -> Component.literal(" - " + e.getKey() + ": " + e.getValue()).withStyle(ChatFormatting.RED), false);
        }
        ServerPlayer p = src.getPlayer();
        if (p != null) {
            int done = HardRewards.get(s).count(p.getUUID());
            src.sendSuccess(() -> Component.translatable("tcgshop.rcthard.progress", done, RctGyms.leaders().size()).withStyle(ChatFormatting.AQUA), false);
        }
        if (!cfg.enabled) src.sendSuccess(() -> Component.translatable("tcgshop.rcthard.config_hint").withStyle(ChatFormatting.DARK_GRAY), false);
        return 1;
    }

    private static int list(CommandSourceStack src) {
        ServerPlayer p = src.getPlayer();
        HardRewards r = HardRewards.get(src.getServer());
        Set<String> normal = p == null ? Set.of() : RctGyms.defeated(p);
        String region = "";
        for (RctGyms.Leader l : RctGyms.leaders()) {
            if (!l.region().equals(region)) {
                region = l.region();
                String rg = region;
                src.sendSuccess(() -> Component.translatable("tcgshop.rcthard.region." + rg).withStyle(ChatFormatting.GOLD), false);
            }
            boolean hard = p != null && r.claimed(p.getUUID(), l.trainerId());
            boolean beat = normal.contains(l.trainerId());
            MutableComponent line = Component.literal(hard ? " \u2605 " : beat ? " \u2714 " : " \u00b7 ")
                    .withStyle(hard ? ChatFormatting.LIGHT_PURPLE : beat ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY)
                    .append(Component.translatable("tcgshop.rcthard.cmd.line", Component.translatable(l.nameKey()),
                            Component.translatable("tcgshop.rcthard.type." + l.type()), l.levelCap()).withStyle(ChatFormatting.WHITE));
            src.sendSuccess(() -> line, false);
        }
        src.sendSuccess(() -> Component.translatable("tcgshop.rcthard.cmd.legend").withStyle(ChatFormatting.DARK_GRAY), false);
        return 1;
    }

    private static int toggle(CommandSourceStack src, boolean on) {
        HardGymsConfig.INSTANCE.enabled = on;
        HardGymsConfig.save();
        requestApply();
        src.sendSuccess(() -> Component.translatable(on ? "tcgshop.rcthard.cmd.turned_on" : "tcgshop.rcthard.cmd.turned_off")
                .withStyle(on ? ChatFormatting.GREEN : ChatFormatting.YELLOW), true);
        if (!RctReflect.available())
            src.sendSuccess(() -> Component.translatable("tcgshop.rcthard.cmd.no_rct", RctReflect.failure()).withStyle(ChatFormatting.RED), false);
        return 1;
    }

    private static int giveCard(CommandSourceStack src, String id) {
        RctGyms.Leader l = RctGyms.byId(id);
        ServerPlayer p = src.getPlayer();
        if (l == null || p == null) {
            src.sendFailure(Component.translatable("tcgshop.rcthard.cmd.unknown", id));
            return 0;
        }
        ItemStack card = RctItems.card(l, p.getGameProfile().getName(), p.level().getDayTime() / 24000L + 1, true);
        if (!p.getInventory().add(card)) p.drop(card, false);
        return 1;
    }
}
