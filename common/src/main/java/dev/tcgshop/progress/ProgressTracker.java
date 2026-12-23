package dev.tcgshop.progress;

import dev.masterball.api.platform.Net;
import dev.tcgshop.TcgShop;
import dev.tcgshop.TcgSounds;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.progress.Objectives.Data;
import dev.tcgshop.progress.Objectives.Objective;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;

/**
 * 2.2.0: server side of the progression: evaluates players (on join, every {@link ProgressConfig#evalTicks} ticks
 * staggered per player, and on {@link Progress#refresh} at most 4 times a second), pays rewards (or keeps them owed),
 * announces objectives / chapters / the end goal, fires the {@link Progress} events and syncs the HUD.
 */
public final class ProgressTracker {
    private ProgressTracker() {}

    /** Minimum milliseconds between two evaluations triggered by refresh() (4 per second). */
    static final long REFRESH_MS = 250;

    private static final Map<UUID, Long> LAST_EVAL = new HashMap<>();
    private static final Set<UUID> PENDING = new LinkedHashSet<>();
    private static final Map<UUID, CompoundTag> LAST_SENT = new HashMap<>();
    private static final Map<UUID, Object[]> SNAPSHOTS = new HashMap<>(); // uuid -> {Integer tick, Snapshot}
    /** Toasts of objectives completed before the last one in the same pass (sent with the next sync as "toastMore"). */
    private static final Map<UUID, ListTag> EXTRA_TOASTS = new HashMap<>();

    static void clear() {
        LAST_EVAL.clear();
        PENDING.clear();
        LAST_SENT.clear();
        SNAPSHOTS.clear();
        EXTRA_TOASTS.clear();
    }

    static void onLeave(ServerPlayer p) {
        UUID id = p.getUUID();
        LAST_EVAL.remove(id);
        PENDING.remove(id);
        LAST_SENT.remove(id);
        SNAPSHOTS.remove(id);
        EXTRA_TOASTS.remove(id);
    }

    static void invalidate(UUID player) {
        SNAPSHOTS.remove(player);
    }

    static void onJoin(ServerPlayer p) {
        LAST_SENT.remove(p.getUUID());
        evaluate(p, true);
    }

    static void requestRefresh(ServerPlayer p) {
        SNAPSHOTS.remove(p.getUUID());
        Long last = LAST_EVAL.get(p.getUUID());
        if (last == null || System.currentTimeMillis() - last >= REFRESH_MS) evaluate(p, false);
        else PENDING.add(p.getUUID());
    }

    static void tick(MinecraftServer server) {
        if (!ProgressConfig.INSTANCE.enabled) return;
        int every = ProgressConfig.INSTANCE.evalTicks;
        int t = server.getTickCount();
        long now = System.currentTimeMillis();
        if (!PENDING.isEmpty()) {
            for (UUID id : new ArrayList<>(PENDING)) {
                Long last = LAST_EVAL.get(id);
                if (last != null && now - last < REFRESH_MS) continue;
                PENDING.remove(id);
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p != null) evaluate(p, false);
            }
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (Math.floorMod(t, every) == Math.floorMod(p.getUUID().hashCode(), every)) evaluate(p, false);
        }
    }

    static long today(MinecraftServer server) {
        return server.overworld().getDayTime() / 24000L;
    }

    /** Objectives skipped for this player (their condition is false: mod missing, feature off). */
    static Predicate<Objective> skipped(ServerPlayer p) {
        Map<String, Boolean> memo = new HashMap<>();
        return o -> !memo.computeIfAbsent(o.needs(), n -> ProgressMetrics.condition(n, p));
    }

    // ------------------------------------------------------------------ evaluation

    /** Evaluates one player now: completes objectives, pays, announces, fires events, syncs. */
    static void evaluate(ServerPlayer p, boolean forceSync) {
        if (!ProgressConfig.INSTANCE.enabled || p.hasDisconnected()) return;
        Data data = Objectives.get();
        if (data.objectives().isEmpty()) return;
        LAST_EVAL.put(p.getUUID(), System.currentTimeMillis());
        PENDING.remove(p.getUUID());
        MinecraftServer server = p.server;
        ProgressState st = ProgressState.get(server);
        ProgressState.P d = st.player(p.getUUID());
        long day = today(server);
        if (d.joinedDay < 0) { d.joinedDay = day; d.lastDoneDay = day; st.setDirty(); }
        Predicate<Objective> skipped = skipped(p);
        Map<String, Long> values = new HashMap<>();
        if (ProgressLogic.migrateBeatDon(data, d, skipped)) st.setDirty(); // 2.2.2: Don Cobbledome is the true end goal
        boolean seeding = !d.seeded;
        ProgressLogic.Pass pass;
        try {
            pass = ProgressLogic.evaluate(data, d, skipped, o -> values.computeIfAbsent(o.metric(), m -> ProgressMetrics.value(p, m)));
        } catch (RuntimeException e) {
            TcgShop.LOGGER.warn("2.2.0 progress: evaluation failed for {}", p.getName().getString(), e);
            return;
        }
        if (seeding) { d.seeded = true; st.setDirty(); }
        String toast = "";
        long toastRew = 0;
        int toastCh = 0;
        if (pass.changed()) {
            st.setDirty();
            SNAPSHOTS.remove(p.getUUID());
            if (!pass.completed().isEmpty()) d.lastDoneDay = day;
            if (seeding) {
                // 2.2.0: objectives already met the first time the system sees a player are imported quietly (no events)
                long paid = 0;
                if (ProgressConfig.INSTANCE.retroRewards) for (Objective o : pass.completed()) paid += pay(p, d, ProgressConfig.INSTANCE.scaled(o.reward()));
                if (!pass.completed().isEmpty() && ProgressConfig.INSTANCE.chatMessages) {
                    MutableComponent m = Component.translatable("tcgshop.progress.msg.imported", pass.completed().size()).withStyle(ChatFormatting.AQUA);
                    if (paid > 0) m.append(Component.literal(" +" + PriceService.format(paid)).withStyle(ChatFormatting.GOLD));
                    p.displayClientMessage(prefix().append(m), false);
                }
                for (int c : pass.chapters()) d.chapterNotified = Math.max(d.chapterNotified, c);
                if (pass.endGoal()) d.chapterNotified = data.chapterCount() + 1;
            } else {
                ListTag more = new ListTag();
                for (Objective o : pass.completed()) {
                    long rew = pay(p, d, ProgressConfig.INSTANCE.scaled(o.reward()));
                    announceObjective(p, o, rew);
                    if (!toast.isEmpty() && more.size() < 3) { // 2.2.0: earlier completions of the same pass get their own toast
                        CompoundTag e = new CompoundTag();
                        e.putString("id", toast);
                        e.putLong("rew", toastRew);
                        more.add(e);
                    }
                    toast = o.id();
                    toastRew = rew;
                    Progress.fire(new Progress.ObjectiveDone(p, o.id(), o.chapter(), rew));
                }
                if (!more.isEmpty()) EXTRA_TOASTS.put(p.getUUID(), more);
                for (int c : pass.chapters()) {
                    if (c > d.chapterNotified) {
                        d.chapterNotified = c;
                        announceChapter(p, data, c);
                    }
                    toastCh = c;
                    Progress.fire(new Progress.ChapterDone(p, c, false));
                }
                if (pass.endGoal()) {
                    d.chapterNotified = data.chapterCount() + 1;
                    endGoal(p, d, data);
                    toastCh = data.chapterCount() + 1;
                    Progress.fire(new Progress.ChapterDone(p, data.chapterCount() + 1, true));
                }
            }
        }
        payOwed(p, d, st);
        syncNow(p, forceSync || pass.changed() ? new String[]{toast, Long.toString(toastRew), Integer.toString(toastCh)} : null, values, forceSync);
    }

    /** /tcgshop progress complete: marks one objective done (normal flow: reward, messages, events). */
    static boolean forceComplete(ServerPlayer p, String id) {
        Data data = Objectives.get();
        Objective o = data.find(id);
        if (o == null) return false;
        ProgressState st = ProgressState.get(p.server);
        ProgressState.P d = st.player(p.getUUID());
        if (!d.seeded) evaluate(p, false);
        if (!d.done.add(o.id())) return false;
        st.setDirty();
        SNAPSHOTS.remove(p.getUUID());
        d.lastDoneDay = today(p.server);
        long rew = pay(p, d, ProgressConfig.INSTANCE.scaled(o.reward()));
        announceObjective(p, o, rew);
        Progress.fire(new Progress.ObjectiveDone(p, o.id(), o.chapter(), rew));
        LAST_SENT.remove(p.getUUID());
        evaluate(p, true); // chapters / end goal unlocked by it
        sendToast(p, o.id(), rew, 0);
        return true;
    }

    // ------------------------------------------------------------------ rewards / announcements

    /** Pays now if possible, else adds to the owed amount. Returns the amount credited to the player (paid or owed). */
    private static long pay(ServerPlayer p, ProgressState.P d, long amount) {
        if (amount <= 0) return 0;
        if (CobbleDollarsBridge.isAvailable() && CobbleDollarsBridge.add(p, amount)) return amount;
        d.owed += amount;
        return amount;
    }

    private static void payOwed(ServerPlayer p, ProgressState.P d, ProgressState st) {
        if (d.owed <= 0 || !CobbleDollarsBridge.isAvailable()) return;
        long owed = d.owed;
        d.owed = 0; // first: a failure below can never pay twice
        st.setDirty();
        if (!CobbleDollarsBridge.add(p, owed)) { d.owed = owed; return; }
        if (ProgressConfig.INSTANCE.chatMessages)
            p.displayClientMessage(prefix().append(Component.translatable("tcgshop.progress.msg.owed_paid",
                    Component.literal(PriceService.format(owed)).withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.YELLOW)), false);
    }

    static MutableComponent prefix() {
        return Component.literal("✦ ").withStyle(ChatFormatting.GOLD);
    }

    public static MutableComponent title(String id) {
        return Component.translatable("tcgshop.progress.obj." + id + ".title");
    }

    public static MutableComponent chapterName(int c) {
        return Component.translatable("tcgshop.progress.ch." + c);
    }

    private static void announceObjective(ServerPlayer p, Objective o, long rew) {
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.55f, 1.5f);
        if (!ProgressConfig.INSTANCE.chatMessages) return;
        MutableComponent m = Component.translatable("tcgshop.progress.msg.done", title(o.id()).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD))
                .withStyle(ChatFormatting.GREEN);
        if (rew > 0) m.append(Component.literal("  +" + PriceService.format(rew)).withStyle(ChatFormatting.GOLD));
        m.withStyle(s -> s.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                Component.translatable("tcgshop.progress.obj." + o.id() + ".desc").withStyle(ChatFormatting.GRAY))));
        p.displayClientMessage(prefix().append(m), false);
    }

    private static void announceChapter(ServerPlayer p, Data data, int c) {
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.1f);
        if (!ProgressConfig.INSTANCE.chatMessages) return;
        p.displayClientMessage(prefix().append(Component.translatable("tcgshop.progress.msg.chapter", c,
                chapterName(c).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD)).withStyle(ChatFormatting.LIGHT_PURPLE)), false);
        if (c < data.chapterCount())
            p.displayClientMessage(Component.literal("   ").append(Component.translatable("tcgshop.progress.msg.chapter_next", c + 1,
                    chapterName(c + 1).withStyle(ChatFormatting.AQUA))).withStyle(ChatFormatting.GRAY), false);
    }

    private static void endGoal(ServerPlayer p, ProgressState.P d, Data data) {
        // 2.2.2: a save reopened by the beat_don migration already got this reward once
        long rew = d.flags.contains(ProgressLogic.LEGEND_PAID) ? 0 : pay(p, d, ProgressConfig.INSTANCE.scaled(data.endGoal().reward()));
        CardAdvancements.grant(p, "progress/legend");
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 0.9f);
        p.playNotifySound(TcgSounds.UI_COINS, SoundSource.PLAYERS, 1f, 1f);
        fireworks(p);
        MutableComponent m = Component.translatable("tcgshop.progress.msg.end", Component.translatable("tcgshop.progress.end.title")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)).withStyle(ChatFormatting.YELLOW);
        if (rew > 0) m.append(Component.literal("  +" + PriceService.format(rew)).withStyle(ChatFormatting.GOLD));
        p.displayClientMessage(prefix().append(m), false);
        p.displayClientMessage(Component.literal("   ").append(Component.translatable("tcgshop.progress.msg.end_free")).withStyle(ChatFormatting.GRAY), false);
        // everyone else on the server hears about it
        Component all = prefix().append(Component.translatable("tcgshop.progress.msg.end_broadcast", p.getDisplayName(),
                Component.translatable("tcgshop.progress.end.title").withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.YELLOW));
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) if (o != p) o.displayClientMessage(all, false);
    }

    private static void fireworks(ServerPlayer p) {
        try {
            ServerLevel level = p.serverLevel();
            int[][] palettes = {{0xFFD34D, 0xFFFFFF}, {0xFF6B6B, 0xFFD34D}, {0x5AA9FF, 0xC77DFF}, {0x6BD38A, 0xFFD34D}, {0xC77DFF, 0xFF6B6B}};
            for (int i = 0; i < palettes.length; i++) {
                ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
                FireworkExplosion.Shape shape = i % 2 == 0 ? FireworkExplosion.Shape.LARGE_BALL : FireworkExplosion.Shape.STAR;
                rocket.set(DataComponents.FIREWORKS, new Fireworks(1 + (i % 2), List.of(new FireworkExplosion(shape,
                        IntList.of(palettes[i]), IntList.of(0xFFFFFF), true, true))));
                double a = i * (Math.PI * 2 / palettes.length);
                level.addFreshEntity(new FireworkRocketEntity(level, p.getX() + Math.cos(a) * 3, p.getY() + 0.5, p.getZ() + Math.sin(a) * 3, rocket));
            }
        } catch (RuntimeException e) {
            TcgShop.LOGGER.debug("2.2.0 progress: end goal fireworks failed", e);
        }
    }

    // ------------------------------------------------------------------ snapshot

    static Progress.Snapshot snapshot(ServerPlayer p) {
        if (p == null || p.server == null) return Progress.Snapshot.EMPTY;
        int tick = p.server.getTickCount();
        Object[] c = SNAPSHOTS.get(p.getUUID());
        if (c != null && (Integer) c[0] == tick) return (Progress.Snapshot) c[1];
        Progress.Snapshot s;
        try {
            s = compute(p);
        } catch (RuntimeException e) {
            TcgShop.LOGGER.warn("2.2.0 progress: snapshot failed for {}", p.getName().getString(), e);
            s = Progress.Snapshot.EMPTY;
        }
        SNAPSHOTS.put(p.getUUID(), new Object[]{tick, s});
        return s;
    }

    private static Progress.Snapshot compute(ServerPlayer p) {
        Data data = Objectives.get();
        ProgressState.P d = ProgressState.get(p.server).player(p.getUUID());
        Predicate<Objective> skipped = skipped(p);
        int cur = ProgressLogic.currentChapter(data, d, skipped);
        int done = 0, total = 0;
        for (Objective o : data.objectives()) {
            if (o.optional()) continue;
            total++;
            if (ProgressLogic.satisfied(d, o, skipped)) done++;
        }
        long day = today(p.server);
        long joined = d.joinedDay < 0 ? day : d.joinedDay;
        long last = d.lastDoneDay < 0 ? joined : d.lastDoneDay;
        List<String> doneIds = new ArrayList<>();
        for (Objective o : data.objectives()) if (d.done.contains(o.id())) doneIds.add(o.id());
        return new Progress.Snapshot(cur, ProgressLogic.next(data, d, skipped), done, total, total == 0 ? 0 : done / (double) total,
                region(p, d), (int) Math.max(0, Math.min(Integer.MAX_VALUE, day - last)), joined, List.copyOf(doneIds));
    }

    /** Current RCT region: the region of the last gym beaten while unfinished, else the first unfinished one ("" without rctmod). */
    static String region(ServerPlayer p, ProgressState.P d) {
        if (!Progress.rctPresent()) return "";
        if (Progress.REGIONS.contains(d.lastRegion) && Progress.count(p.server, p.getUUID(), "rctgym:" + d.lastRegion + ":") < Progress.LEADERS_PER_REGION)
            return d.lastRegion;
        for (String r : Progress.REGIONS)
            if (Progress.count(p.server, p.getUUID(), "rctgym:" + r + ":") < Progress.LEADERS_PER_REGION) return r;
        return Progress.REGIONS.get(Progress.REGIONS.size() - 1);
    }

    // ------------------------------------------------------------------ sync

    static void syncNow(ServerPlayer p, String[] toast) {
        syncNow(p, toast, new HashMap<>(), true);
    }

    /** Sends the HUD data (skipped when it did not change since the last send, unless forced or with a toast). */
    private static void syncNow(ServerPlayer p, String[] toast, Map<String, Long> values, boolean force) {
        if (!Net.INSTANCE.canSend(p, ProgressPayloads.Sync.ID)) return;
        CompoundTag data;
        try {
            data = syncData(p, values);
        } catch (RuntimeException e) {
            TcgShop.LOGGER.warn("2.2.0 progress: sync failed for {}", p.getName().getString(), e);
            return;
        }
        boolean hasToast = toast != null && (!toast[0].isEmpty() || !"0".equals(toast[2]));
        CompoundTag prev = LAST_SENT.get(p.getUUID());
        if (!force && !hasToast && data.equals(prev)) return;
        LAST_SENT.put(p.getUUID(), data.copy());
        if (hasToast) {
            data.putString("toast", toast[0]);
            data.putLong("toastRew", Long.parseLong(toast[1]));
            data.putInt("toastCh", Integer.parseInt(toast[2]));
            ListTag more = EXTRA_TOASTS.remove(p.getUUID());
            if (more != null) data.put("toastMore", more);
        }
        Net.INSTANCE.send(p, new ProgressPayloads.Sync(data));
    }

    private static void sendToast(ServerPlayer p, String id, long rew, int ch) {
        syncNow(p, new String[]{id, Long.toString(rew), Integer.toString(ch)});
    }

    /**
     * The HUD data. Keys: ch (current chapter, chs + 1 = end goal reached), chs, id (next objective, "" none), metric,
     * cur, tgt, rew, opt, blocked, pinned, done, total, pct, grade, region, stuck, chDone (int array), end, endRew, chRew
     * (rewards left in the chapter), owed, optDone/optTotal, list (objectives of the chapter shown: id, d done, s
     * skipped, o optional), off (system disabled). Toast keys (toast, toastRew, toastCh, toastMore [{id, rew}]) are added by syncNow.
     */
    static CompoundTag syncData(ServerPlayer p, Map<String, Long> values) {
        CompoundTag o = new CompoundTag();
        Data data = Objectives.get();
        if (!ProgressConfig.INSTANCE.enabled || data.objectives().isEmpty()) {
            o.putBoolean("off", true);
            return o;
        }
        ProgressState.P d = ProgressState.get(p.server).player(p.getUUID());
        Predicate<Objective> skipped = skipped(p);
        Progress.Snapshot s = snapshot(p);
        int n = data.chapterCount();
        o.putInt("ch", s.chapter());
        o.putInt("chs", n);
        o.putString("id", s.next());
        Objective next = data.find(s.next());
        if (next != null) {
            long cur = values.computeIfAbsent(next.metric(), m -> ProgressMetrics.value(p, m));
            o.putString("metric", next.metric());
            o.putLong("cur", cur);
            o.putLong("tgt", next.target());
            o.putLong("rew", ProgressConfig.INSTANCE.scaled(next.reward()));
            o.putBoolean("opt", next.optional());
            o.putBoolean("blocked", !ProgressLogic.requiresDone(data, d, next, skipped));
            o.putBoolean("pinned", next.id().equals(d.pinned));
        }
        o.putInt("done", s.done());
        o.putInt("total", s.total());
        o.putDouble("pct", s.completion());
        o.putString("region", s.region());
        o.putInt("stuck", s.stuckDays());
        o.putIntArray("chDone", d.chapters.stream().mapToInt(Integer::intValue).sorted().toArray());
        boolean end = ProgressLogic.endReached(data, d);
        o.putBoolean("end", end);
        o.putLong("endRew", d.flags.contains(ProgressLogic.LEGEND_PAID) ? 0 : ProgressConfig.INSTANCE.scaled(data.endGoal().reward())); // 2.2.2: already paid once
        o.putLong("owed", d.owed);
        long chRew = 0;
        ListTag list = new ListTag();
        int optDone = 0, optTotal = 0;
        for (Objective ob : data.objectives()) {
            boolean sk = skipped.test(ob), dn = d.done.contains(ob.id());
            if (ob.optional() && !sk) { optTotal++; if (dn) optDone++; }
            boolean shown = s.chapter() <= n ? ob.chapter() == s.chapter() : ob.optional();
            if (!shown || (ob.optional() && sk)) continue;
            CompoundTag e = new CompoundTag();
            e.putString("id", ob.id());
            if (dn) e.putBoolean("d", true);
            if (sk) e.putBoolean("s", true);
            if (ob.optional()) e.putBoolean("o", true);
            list.add(e);
            if (!dn && !sk) chRew += ProgressConfig.INSTANCE.scaled(ob.reward());
        }
        o.put("list", list);
        o.putLong("chRew", chRew);
        o.putInt("optDone", optDone);
        o.putInt("optTotal", optTotal);
        return o;
    }

    // ------------------------------------------------------------------ client actions

    static void act(ServerPlayer p, CompoundTag a) {
        switch (a.getString("a")) {
            case "sync" -> {
                LAST_SENT.remove(p.getUUID());
                requestRefresh(p);
            }
            case "pin" -> pin(p, a.getString("id"));
            default -> { }
        }
    }

    /** Pins an open objective ("" or an unknown / closed id = automatic). Returns true if the pin was set. */
    static boolean pin(ServerPlayer p, String id) {
        Data data = Objectives.get();
        ProgressState st = ProgressState.get(p.server);
        ProgressState.P d = st.player(p.getUUID());
        Objective o = data.find(id);
        Predicate<Objective> skipped = skipped(p);
        boolean ok = o != null && ProgressLogic.open(data, d, o, ProgressLogic.currentChapter(data, d, skipped), skipped);
        d.pinned = ok ? o.id() : "";
        st.setDirty();
        SNAPSHOTS.remove(p.getUUID());
        syncNow(p, null);
        return ok;
    }

    /** Clickable "pin" chat component used by the command summary. */
    static MutableComponent pinButton(String id) {
        return Component.literal(" ").append(Component.translatable("tcgshop.progress.cmd.pin")).withStyle(s -> s.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcgshop progress pin " + id))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("tcgshop.progress.cmd.pin_hover"))));
    }
}
