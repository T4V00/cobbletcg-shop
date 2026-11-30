package dev.tcgshop.pack;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.network.PackWatchPayloads;
import dev.tcgshop.shop.SocialServer;
import dev.tcgshop.social.SocialConfig;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.2 pack-opening spectators. When a player opens packs ({@link PackOpener}), players in range (and friends anywhere)
 * get a chat notice with a Watch button; watching opens a read-only copy of the same reveal on their screen
 * (PackSpectateScreen), synced to the opener's progress, which the opener's client reports ({@link PackWatchPayloads.Act}):
 * which pack was just torn (PACKS), then the card being revealed (REVEAL) and the summary. Box-Opening Gloves openings
 * ({@link #onDirectOpening}) show their best pulls as a summary.
 *
 * <p>Nothing here gives, takes or moves a card: the sessions hold copies of the cards only to draw them, and the
 * spectator's client can do nothing but close the view. Openers can refuse to be watched (mod options, sent as PREF).
 */
public final class PackSpectators {
    private PackSpectators() {}

    /** Reveal progress reports accepted per opener per second (the rest are dropped; pack tears are bounded per group). */
    static final int MAX_REPORTS_PER_SECOND = 12;
    /** A session with no activity for this long (ticks) ends. */
    static final int IDLE_END = 20 * 60 * 3;
    /** A Box-Opening Gloves summary stays watchable this long (ticks). */
    static final int DIRECT_SHOW = 20 * 60;
    /** Watchers of an opening that just ended rejoin the same opener's next opening within this time (ticks). */
    static final int REATTACH_WINDOW = 20 * 60;
    /** Best pulls shown for a Box-Opening Gloves opening. */
    public static final int DIRECT_BEST = 10;

    /** What spectators see of one opener. */
    static final class Session {
        final UUID opener;
        String name;
        int group;
        List<ResourceLocation> ripped = List.of();
        List<Integer> tiers = List.of();
        List<List<ItemStack>> cards = List.of();
        List<List<Long>> prices = List.of();
        List<Boolean> damaged = List.of();
        /** PACKS phase: which packs the opener has already torn (sent in the damaged slot of FULL until the cut). */
        boolean[] cut = new boolean[0];
        /** FULL subtitle (translation key, "" = none): set for a Box-Opening Gloves summary. */
        String subtitle = "";
        int phase = PackWatchPayloads.PREPARING, pack, card;
        long lastActivity, reportSecond;
        int reports;
        final Set<UUID> watchers = new LinkedHashSet<>();

        Session(UUID opener, String name) {
            this.opener = opener;
            this.name = name;
        }

        void ready(List<ResourceLocation> ripped, List<Integer> tiers) {
            group++;
            this.ripped = List.copyOf(ripped);
            this.tiers = List.copyOf(tiers);
            cards = List.of();
            prices = List.of();
            damaged = List.of();
            cut = new boolean[ripped.size()];
            subtitle = "";
            phase = PackWatchPayloads.PACKS;
            pack = card = 0;
        }

        /** Keeps COPIES of the cards (to draw them only). */
        void reveal(List<List<ItemStack>> cards, List<List<Long>> prices, List<Boolean> damaged) {
            List<List<ItemStack>> c = new ArrayList<>();
            for (List<ItemStack> l : cards) {
                List<ItemStack> k = new ArrayList<>();
                for (ItemStack st : l) k.add(st.copy());
                c.add(k);
            }
            this.cards = c;
            List<List<Long>> p = new ArrayList<>();
            for (List<Long> l : prices) p.add(List.copyOf(l));
            this.prices = p;
            this.damaged = List.copyOf(damaged);
            phase = PackWatchPayloads.REVEAL;
            pack = card = 0;
        }

        int cutCount() {
            int n = 0;
            for (boolean b : cut) if (b) n++;
            return n;
        }

        /**
         * The opener's report, clamped to what exists. PACKS: pack = the pack just torn (card becomes the number torn so
         * far); REVEAL / SUMMARY: the card shown. false = nothing changed (stale or repeated report).
         */
        boolean progress(int phase, int pack, int card) {
            int ph = Math.max(PackWatchPayloads.PREPARING, Math.min(PackWatchPayloads.CLOSED, phase));
            if (ph == PackWatchPayloads.PACKS) {
                if (!cards.isEmpty() || cut.length == 0) return false; // already cut: a late tear report
                int pk = Math.max(0, Math.min(cut.length - 1, pack));
                if (cut[pk] || pk >= tiers.size() || tiers.get(pk) == null || tiers.get(pk) <= 0) return false;
                cut[pk] = true;
                this.phase = ph;
                this.pack = pk;
                this.card = cutCount();
                return true;
            }
            if (cards.isEmpty() && (ph == PackWatchPayloads.REVEAL || ph == PackWatchPayloads.SUMMARY)) return false; // not cut yet
            int pk = cards.isEmpty() ? 0 : Math.max(0, Math.min(cards.size() - 1, pack));
            int cd = cards.isEmpty() ? 0 : Math.max(0, Math.min(Math.max(0, cards.get(pk).size() - 1), card));
            if (ph == this.phase && pk == this.pack && cd == this.card) return false;
            this.phase = ph;
            this.pack = pk;
            this.card = cd;
            return true;
        }

        PackWatchPayloads.State full() {
            List<Boolean> flags = damaged;
            if (cards.isEmpty()) { // before the cut the damaged slot carries the torn packs
                flags = new ArrayList<>();
                for (boolean b : cut) flags.add(b);
            }
            return new PackWatchPayloads.State(PackWatchPayloads.FULL, name, phase, pack, card, group, ripped, tiers, cards, prices, flags, subtitle);
        }
    }

    /** Watchers of an opening that ended because the opener closed it (they may rejoin the next one). */
    record Recent(String name, Set<UUID> watchers, long at) {}

    static final Map<UUID, Session> SESSIONS = new HashMap<>();
    /** watcher -> opener. */
    static final Map<UUID, UUID> WATCHING = new HashMap<>();
    /** Openers who refused to be watched (mod options). */
    static final Set<UUID> REFUSED = new java.util.HashSet<>();
    /** opener -> server tick of their last chat notice (survives the session: review fix for the notice cooldown). */
    static final Map<UUID, Long> LAST_NOTICE = new HashMap<>();
    /** opener -> watchers of their last opening (review fix: they follow the next opening without a new notice). */
    static final Map<UUID, Recent> RECENT = new HashMap<>();

    public static void register() {
        Net.INSTANCE.s2c(PackWatchPayloads.State.ID, PackWatchPayloads.State.CODEC);
        Net.INSTANCE.c2s(PackWatchPayloads.Act.ID, PackWatchPayloads.Act.CODEC);
        Net.INSTANCE.receive(PackWatchPayloads.Act.ID, (p, player) -> player.server.execute(() -> onAct(p, player)));
        PlayerEvents.LEAVE.register(PackSpectators::onLeave);
        ServerEvents.TICK_END.register(s -> { if (s.getTickCount() % 100 == 13) tick(s); });
        ServerEvents.STOPPED.register(s -> { SESSIONS.clear(); WATCHING.clear(); REFUSED.clear(); LAST_NOTICE.clear(); RECENT.clear(); });
    }

    /**
     * May that player watch that opener? Range 0 = anyone online; otherwise the same dimension within range, or
     * friends anywhere when the config allows it.
     */
    public static boolean eligible(boolean sameLevel, double distSq, boolean friends, SocialConfig c) {
        if (!c.spectateEnabled) return false;
        if (friends && c.spectateFriendsAnywhere) return true;
        if (c.spectateRange <= 0) return true;
        return sameLevel && distSq <= (double) c.spectateRange * c.spectateRange;
    }

    private static boolean eligible(ServerPlayer watcher, ServerPlayer opener) {
        if (watcher == opener) return false;
        boolean same = watcher.level() == opener.level();
        return eligible(same, same ? watcher.distanceToSqr(opener) : Double.MAX_VALUE,
                SocialServer.areFriends(opener.getServer(), opener.getUUID(), watcher.getUUID()), SocialConfig.INSTANCE);
    }

    /** Cooldown check of the chat notice, per opener. true = may notify now (and records it). */
    static boolean noticeDue(UUID opener, long now, int cooldownSeconds) {
        Long last = LAST_NOTICE.get(opener);
        if (last != null && now >= last && now - last < cooldownSeconds * 20L) return false;
        LAST_NOTICE.put(opener, now);
        return true;
    }

    // ------------------------------------------------------------------ opener (PackOpener)

    /** Session of that opener, created (with the watchers of their last opening re-attached) when there is none. */
    private static Session sessionFor(ServerPlayer p, long now) {
        Session s = SESSIONS.get(p.getUUID());
        if (s == null) {
            s = new Session(p.getUUID(), p.getName().getString());
            SESSIONS.put(p.getUUID(), s);
            reattach(p, s, now);
        }
        s.name = p.getName().getString();
        return s;
    }

    private static void reattach(ServerPlayer opener, Session s, long now) {
        Recent r = RECENT.remove(opener.getUUID());
        if (r == null || now - r.at() > REATTACH_WINDOW) return;
        int max = SocialConfig.INSTANCE.spectateMaxWatchers;
        for (UUID w : r.watchers()) {
            ServerPlayer wp = opener.getServer().getPlayerList().getPlayer(w);
            if (wp == null || WATCHING.containsKey(w) || s.watchers.size() >= max || !eligible(wp, opener)
                    || !Net.INSTANCE.canSend(wp, PackWatchPayloads.State.ID)) continue;
            s.watchers.add(w);
            WATCHING.put(w, opener.getUUID());
        }
    }

    /** A group is ready to be cut: (re)starts the session and sends the notice. */
    static void onGroupReady(ServerPlayer p, List<ResourceLocation> ripped, List<Integer> tiers) {
        SocialConfig c = SocialConfig.INSTANCE;
        if (!c.spectateEnabled || REFUSED.contains(p.getUUID())) return;
        long now = p.getServer().getTickCount();
        Session s = sessionFor(p, now);
        s.ready(ripped, tiers);
        s.lastActivity = now;
        broadcast(p.getServer(), s, s.full());
        int packs = 0;
        for (Integer t : tiers) if (t != null && t > 0) packs++;
        if (packs >= c.spectateNoticeMinPacks && noticeDue(p.getUUID(), now, c.spectateNoticeCooldown)) notice(p, s, packs);
    }

    /** The group was cut: spectators get the cards (copies) and follow the reveal. */
    static void onGroupReveal(ServerPlayer p, List<List<ItemStack>> cards, List<List<Long>> prices, List<Boolean> damaged) {
        Session s = SESSIONS.get(p.getUUID());
        if (s == null) return;
        s.reveal(cards, prices, damaged);
        s.lastActivity = p.getServer().getTickCount();
        broadcast(p.getServer(), s, s.full());
    }

    /**
     * Review fix: a Box-Opening Gloves opening (PackOpener.openDirect, no opening screen) is watchable too, as a summary
     * of its best pulls (copies), shown for {@link #DIRECT_SHOW} ticks; the notice follows the same rules.
     */
    public static void onDirectOpening(ServerPlayer p, String set, int packs, int godPacks, List<ItemStack> best, List<Long> bestPrices) {
        onDirectOpening(p, set, packs, godPacks, best, bestPrices, "tcgshop.watch.box");
    }

    /**
     * 1.3 (C3b): the same summary with its own subtitle (translation key): a sealed case opening calls it after every
     * box with the best pulls of the case so far, a premium pack with its cards.
     */
    public static void onDirectOpening(ServerPlayer p, String set, int packs, int godPacks, List<ItemStack> best, List<Long> bestPrices, String subtitle) {
        SocialConfig c = SocialConfig.INSTANCE;
        if (!c.spectateEnabled || REFUSED.contains(p.getUUID()) || packs <= 0 || best.isEmpty()) return;
        ResourceLocation rid = CardInfo.rippedOf(set, godPacks > 0 ? 3 : 1);
        if (rid == null) return;
        long now = p.getServer().getTickCount();
        Session s = sessionFor(p, now);
        s.ready(List.of(rid), List.of(godPacks > 0 ? 3 : 1));
        List<Long> pr = new ArrayList<>();
        for (int i = 0; i < best.size(); i++) pr.add(i < bestPrices.size() ? bestPrices.get(i) : 0L);
        s.reveal(List.of(best), List.of(pr), List.of(false));
        s.phase = PackWatchPayloads.SUMMARY;
        s.subtitle = subtitle;
        s.lastActivity = now - (IDLE_END - DIRECT_SHOW); // the idle sweep ends it after DIRECT_SHOW
        broadcast(p.getServer(), s, s.full());
        if (packs >= c.spectateNoticeMinPacks && noticeDue(p.getUUID(), now, c.spectateNoticeCooldown)) notice(p, s, packs);
    }

    private static void notice(ServerPlayer opener, Session s, int packs) {
        MutableComponent watch = Component.translatable("tcgshop.watch.button").withStyle(st -> st.withColor(ChatFormatting.GREEN).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcgshop watch " + s.name))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("tcgshop.watch.button_hint", opener.getDisplayName()))));
        Component msg = Component.translatable("tcgshop.watch.notice", opener.getDisplayName(), packs).withStyle(ChatFormatting.AQUA)
                .append(Component.literal("  ")).append(watch);
        for (ServerPlayer o : opener.getServer().getPlayerList().getPlayers()) {
            if (o == opener || s.watchers.contains(o.getUUID()) || !eligible(o, opener)) continue;
            o.displayClientMessage(msg, false);
        }
    }

    // ------------------------------------------------------------------ actions

    static void onAct(PackWatchPayloads.Act a, ServerPlayer p) {
        switch (a.kind()) {
            case PackWatchPayloads.PREF -> setAllowed(p, a.flag());
            case PackWatchPayloads.MY_PROGRESS -> {
                Session s = SESSIONS.get(p.getUUID());
                if (s == null) return;
                long now = p.getServer().getTickCount();
                if (now / 20 != s.reportSecond) { s.reportSecond = now / 20; s.reports = 0; }
                // tears are bounded (each pack once per group), so a fast multi-pack cut is never dropped
                if (++s.reports > MAX_REPORTS_PER_SECOND && a.phase() != PackWatchPayloads.CLOSED && a.phase() != PackWatchPayloads.PACKS) return;
                s.lastActivity = now;
                if (a.phase() >= PackWatchPayloads.CLOSED) { end(p.getServer(), s, "tcgshop.watch.end.done", true); return; }
                if (s.progress(a.phase(), a.pack(), a.card()))
                    broadcast(p.getServer(), s, PackWatchPayloads.State.progress(s.name, s.phase, s.pack, s.card, s.group));
            }
            // flag = the client names the opener it stopped watching (card = hash of the name): a late UNWATCH from an old
            // view never cancels a newer watch
            case PackWatchPayloads.UNWATCH -> unwatch(p.getUUID(), a.flag() ? Integer.valueOf(a.card()) : null);
            default -> {}
        }
    }

    static void setAllowed(ServerPlayer p, boolean allow) {
        if (allow) REFUSED.remove(p.getUUID());
        else {
            REFUSED.add(p.getUUID());
            RECENT.remove(p.getUUID());
            Session s = SESSIONS.get(p.getUUID());
            if (s != null) end(p.getServer(), s, "tcgshop.watch.end.refused", false);
        }
    }

    /** 1.3 (C3b): may this player's openings be watched now (spectating on, not refused in the mod options)? */
    public static boolean watchable(ServerPlayer p) {
        return SocialConfig.INSTANCE.spectateEnabled && !REFUSED.contains(p.getUUID());
    }

    /** Result keys of {@link #watch}. */
    static final String OK = "ok";

    /** Starts watching that opener. Returns OK or the translation key of why not. */
    static String watch(ServerPlayer watcher, @Nullable ServerPlayer opener) {
        SocialConfig c = SocialConfig.INSTANCE;
        if (!c.spectateEnabled) return "tcgshop.watch.off";
        if (opener == null) return "tcgshop.watch.not_opening";
        if (opener == watcher) return "tcgshop.watch.self";
        if (REFUSED.contains(opener.getUUID())) return "tcgshop.watch.refused";
        Session s = SESSIONS.get(opener.getUUID());
        if (s == null) return "tcgshop.watch.not_opening";
        if (!eligible(watcher, opener)) return tooFarKey(c);
        if (!s.watchers.contains(watcher.getUUID()) && s.watchers.size() >= c.spectateMaxWatchers) return "tcgshop.watch.full";
        if (!Net.INSTANCE.canSend(watcher, PackWatchPayloads.State.ID)) return "tcgshop.watch.not_opening";
        unwatch(watcher.getUUID(), null);
        s.watchers.add(watcher.getUUID());
        WATCHING.put(watcher.getUUID(), opener.getUUID());
        Net.INSTANCE.send(watcher, s.full());
        opener.displayClientMessage(Component.translatable("tcgshop.watch.someone", watcher.getDisplayName()).withStyle(ChatFormatting.GRAY), true);
        opener.playNotifySound(SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 0.4f, 1.6f);
        return OK;
    }

    /** Too far: the hint about friends only when friends really can watch from anywhere. */
    static String tooFarKey(SocialConfig c) {
        return c.spectateFriendsAnywhere ? "tcgshop.watch.too_far" : "tcgshop.watch.too_far_plain";
    }

    /** Stops watching. openerHash = only if the opener's name has that hash (null = whoever it is). */
    static void unwatch(UUID watcher, @Nullable Integer openerHash) {
        UUID opener = WATCHING.get(watcher);
        if (opener != null) {
            Session s = SESSIONS.get(opener);
            if (openerHash == null || s == null || s.name.hashCode() == openerHash) {
                WATCHING.remove(watcher);
                if (s != null) s.watchers.remove(watcher);
            }
        }
        for (Recent r : RECENT.values()) if (openerHash == null || r.name().hashCode() == openerHash) r.watchers().remove(watcher);
    }

    private static void end(MinecraftServer server, Session s, String reason, boolean rememberWatchers) {
        broadcast(server, s, PackWatchPayloads.State.end(s.name, reason));
        if (rememberWatchers && !s.watchers.isEmpty())
            RECENT.put(s.opener, new Recent(s.name, new LinkedHashSet<>(s.watchers), server.getTickCount()));
        for (UUID w : s.watchers) WATCHING.remove(w, s.opener);
        s.watchers.clear();
        SESSIONS.remove(s.opener);
    }

    private static void broadcast(MinecraftServer server, Session s, PackWatchPayloads.State st) {
        for (Iterator<UUID> it = s.watchers.iterator(); it.hasNext(); ) {
            UUID w = it.next();
            ServerPlayer p = server.getPlayerList().getPlayer(w);
            if (p == null) { it.remove(); WATCHING.remove(w); continue; }
            if (Net.INSTANCE.canSend(p, PackWatchPayloads.State.ID)) Net.INSTANCE.send(p, st);
        }
    }

    private static void onLeave(ServerPlayer p) {
        unwatch(p.getUUID(), null);
        Session s = SESSIONS.get(p.getUUID());
        if (s != null && p.getServer() != null) end(p.getServer(), s, "tcgshop.watch.end.left", false);
        REFUSED.remove(p.getUUID()); // the client sends its choice again on the next opening
        LAST_NOTICE.remove(p.getUUID());
        RECENT.remove(p.getUUID());
    }

    private static void tick(MinecraftServer server) {
        long now = server.getTickCount();
        for (Session s : new ArrayList<>(SESSIONS.values()))
            if (now - s.lastActivity > IDLE_END || server.getPlayerList().getPlayer(s.opener) == null) end(server, s, "tcgshop.watch.end.done", false);
        RECENT.values().removeIf(r -> now - r.at() > REATTACH_WINDOW || r.watchers().isEmpty());
    }

    /**
     * Server selftest (no players needed): eligibility rules, progress clamping, pack tears, copies of the cards (a
     * spectator can never hold or change the real stacks), the notice cooldown across sessions and the watcher registry.
     * Returns a summary; throws on failure.
     */
    public static String selfTest() {
        SocialConfig c = new SocialConfig();
        c.spectateRange = 32;
        c.spectateFriendsAnywhere = true;
        check(eligible(true, 10 * 10, false, c), "near player");
        check(!eligible(true, 40 * 40, false, c), "far player");
        check(!eligible(false, Double.MAX_VALUE, false, c), "other dimension");
        check(eligible(false, Double.MAX_VALUE, true, c), "friend anywhere");
        check(tooFarKey(c).equals("tcgshop.watch.too_far"), "too-far hint mentions friends");
        c.spectateFriendsAnywhere = false;
        check(!eligible(false, Double.MAX_VALUE, true, c), "friend anywhere turned off");
        check(tooFarKey(c).equals("tcgshop.watch.too_far_plain"), "too-far hint without friends");
        c.spectateRange = 0;
        check(eligible(false, Double.MAX_VALUE, false, c), "range 0 = anyone");
        c.spectateEnabled = false;
        check(!eligible(true, 1, true, c), "spectating turned off");

        Session s = new Session(UUID.randomUUID(), "Tester");
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("tcgshop", "test_pack");
        s.ready(List.of(id, id, id), List.of(1, 2, 0));
        check(s.phase == PackWatchPayloads.PACKS && s.group == 1, "ready -> PACKS");
        check(!s.progress(PackWatchPayloads.REVEAL, 2, 4) || s.phase == PackWatchPayloads.PACKS, "no reveal before the cut");
        check(s.phase == PackWatchPayloads.PACKS, "still PACKS before the cut");
        // tears: each pack once, a failed pack (tier 0) never, and the FULL state carries them
        check(s.progress(PackWatchPayloads.PACKS, 1, 0) && s.pack == 1 && s.card == 1, "tear of pack 2");
        check(!s.progress(PackWatchPayloads.PACKS, 1, 0), "the same pack is torn only once");
        check(!s.progress(PackWatchPayloads.PACKS, 2, 0), "a failed pack is never torn");
        check(s.progress(PackWatchPayloads.PACKS, 99, 0) == false && s.cutCount() == 1, "out of range clamps to the failed last pack");
        check(s.progress(PackWatchPayloads.PACKS, -5, 0) && s.card == 2, "tear of pack 1 (clamped)");
        PackWatchPayloads.State torn = s.full();
        check(torn.damaged().size() == 3 && torn.damaged().get(0) && torn.damaged().get(1) && !torn.damaged().get(2), "FULL carries the torn packs");
        ItemStack a = new ItemStack(net.minecraft.world.item.Items.PAPER, 1), b = new ItemStack(net.minecraft.world.item.Items.PAPER, 1);
        List<List<ItemStack>> cards = List.of(List.of(a, b), List.of(b), List.of());
        s.reveal(cards, List.of(List.of(10L, 20L), List.of(30L), List.of()), List.of(false, true, false));
        check(!s.progress(PackWatchPayloads.PACKS, 0, 0) && s.phase == PackWatchPayloads.REVEAL, "a late tear after the cut is ignored");
        check(s.cards.get(0).get(0) != a && s.cards.get(0).get(1) != b, "the session keeps copies, not the real stacks");
        a.setCount(0); // the real stack is used up: the spectator copy must not change (nor can it change the real one)
        check(s.cards.get(0).get(0).getCount() == 1, "copy independent from the real stack");
        check(s.progress(PackWatchPayloads.REVEAL, 99, 99) && s.pack == 2 && s.card == 0, "pack/card clamped to what exists");
        check(s.progress(PackWatchPayloads.REVEAL, 0, 7) && s.pack == 0 && s.card == 1, "card clamped inside the pack");
        check(!s.progress(PackWatchPayloads.REVEAL, 0, 1), "same progress = no update");
        PackWatchPayloads.State full = s.full();
        check(full.cards().size() == 3 && full.damaged().get(1), "full state carries the whole group");
        s.ready(List.of(id), List.of(3));
        check(s.group == 2 && s.cards.isEmpty() && s.phase == PackWatchPayloads.PACKS && s.cutCount() == 0, "next group resets the cards and tears");

        UUID opener = UUID.randomUUID(), w1 = UUID.randomUUID(), w2 = UUID.randomUUID();
        // the notice cooldown lives per opener, outside the session: closing and reopening does not reset it
        try {
            check(noticeDue(opener, 1_000, 45), "first notice");
            check(!noticeDue(opener, 1_000 + 20 * 10, 45), "no second notice within the cooldown");
            check(noticeDue(opener, 1_000 + 20 * 45, 45), "notice again after the cooldown");
        } finally {
            LAST_NOTICE.remove(opener);
        }
        Session reg = new Session(opener, "Opener");
        SESSIONS.put(opener, reg);
        try {
            reg.watchers.add(w1);
            reg.watchers.add(w2);
            WATCHING.put(w1, opener);
            WATCHING.put(w2, opener);
            unwatch(w2, "Someone else".hashCode());
            check(reg.watchers.contains(w2) && WATCHING.containsKey(w2), "an UNWATCH naming another opener is ignored");
            unwatch(w1, "Opener".hashCode());
            check(!reg.watchers.contains(w1) && !WATCHING.containsKey(w1) && reg.watchers.contains(w2), "unwatch removes only that watcher");
            unwatch(w1, null); // twice: harmless
            RECENT.put(opener, new Recent("Opener", new LinkedHashSet<>(List.of(w1, w2)), 0));
            unwatch(w1, null);
            check(!RECENT.get(opener).watchers().contains(w1) && RECENT.get(opener).watchers().contains(w2), "a closed view is not re-attached");
        } finally {
            SESSIONS.remove(opener);
            RECENT.remove(opener);
            WATCHING.remove(w1);
            WATCHING.remove(w2);
        }
        return "eligibility 9 cases, clamping, tears, copies, notice cooldown and registry OK";
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("pack spectators: " + what);
    }

    /** /tcgshop watch <player> | stop. */
    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("watch")
                .then(Commands.literal("stop").executes(ctx -> {
                    unwatch(ctx.getSource().getPlayerOrException().getUUID(), null);
                    return 1;
                }))
                .then(Commands.argument("player", StringArgumentType.word()).executes(ctx -> {
                    ServerPlayer w = ctx.getSource().getPlayerOrException();
                    ServerPlayer o = w.getServer().getPlayerList().getPlayerByName(StringArgumentType.getString(ctx, "player"));
                    String r = watch(w, o);
                    if (!r.equals(OK)) w.displayClientMessage(Component.translatable(r).withStyle(ChatFormatting.RED), false);
                    return r.equals(OK) ? 1 : 0;
                }));
    }
}
