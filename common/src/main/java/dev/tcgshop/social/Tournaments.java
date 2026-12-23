package dev.tcgshop.social;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.phone.PhoneConfig;
import dev.tcgshop.phone.PhonePayloads;
import dev.tcgshop.phone.PhoneUpgrades;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.ptcg.PtcgDuels;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * 1.2 phone tournaments, server side (saved in data/tcgshop_tournaments.dat). See {@link Tournament} for the bracket and
 * the escrow math. Everything that moves money or cards happens here, on the server thread:
 * <ul>
 *   <li>create: the prize is taken from the host at once (money charged, or one card out of their General Binder) and
 *       kept in the saved tournament until it is paid or returned. The host takes seat 1 (no fee).</li>
 *   <li>join / leave (before the start): the fee is charged / refunded. A player who disconnects before the start is
 *       refunded and loses the seat; the host leaving cancels the tournament.</li>
 *   <li>matches: AI vs AI is decided after a short pause; a player vs an AI duelist or another player plays a friendly
 *       real-TCG match (PtcgDuels hooks) started from the app or the chat button. Not starting in time = walkover.</li>
 *   <li>end: {@link Tournament#settle}; cancel and server restarts: {@link Tournament#refund}. Payouts for offline
 *       players wait in {@link #owed} and are delivered when they join.</li>
 * </ul>
 * Client actions arrive through PhonePayloads.Act ("tour_*"); the app data goes back as PhonePayloads.Apps k = "tourney".
 */
public final class Tournaments extends SavedData {
    private static final Factory<Tournaments> TYPE = new Factory<>(Tournaments::new, Tournaments::load, null);
    /** Finished / cancelled tournaments stay listed this long (ticks). */
    static final int KEEP_ENDED = 20 * 60 * 5;
    private static final int SYNC_COOLDOWN = 10;
    /** Review fix: the prize card list (scans and prices the whole binder) at most every 2 s per player. */
    private static final int CARDS_COOLDOWN = 40;
    /** Review fix: phone actions (each ends with a full app sync) at most one every 5 ticks per player. */
    private static final int ACT_COOLDOWN = 5;
    /** Play-table search radius around the player who presses Play. */
    private static final int TABLE_RADIUS = 4;
    private static final Map<UUID, Integer> LAST_SYNC = new HashMap<>();
    private static final Map<UUID, Integer> LAST_CARDS = new HashMap<>();
    private static final Map<UUID, Integer> LAST_ACT = new HashMap<>();
    private static final Random RND = new Random();

    /** Original AI duelist names (bracket fillers). */
    static final String[] AI_NAMES = {"Rook Halden", "Mira Voss", "Tobias Fenn", "Lena Marsh", "Cass Orrin", "Juno Pike", "Dex Calloway",
            "Nadia Rowe", "Silas Brandt", "Ivy Kestrel", "Bram Okafor", "Pia Lindqvist", "Otis Varga", "Wren Ashcombe", "Hale Mercer",
            "Kit Navarro", "Sol Reyes", "Edda Bloom", "Ansel Crane", "Tamsin Hale"};

    final List<Tournament> list = new ArrayList<>();
    int nextId = 1;
    /** Money and cards waiting for players who were offline when they were paid or refunded. */
    final Map<UUID, Long> owedMoney = new HashMap<>();
    final Map<UUID, List<ItemStack>> owedCards = new HashMap<>();

    private Tournaments() {}

    public static Tournaments get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_tournaments");
    }

    // ------------------------------------------------------------------ save

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        tag.putInt("next", nextId);
        ListTag l = new ListTag();
        for (Tournament t : list) l.add(t.write(lookup));
        tag.put("list", l);
        ListTag o = new ListTag();
        java.util.Set<UUID> who = new java.util.HashSet<>(owedMoney.keySet());
        who.addAll(owedCards.keySet());
        for (UUID u : who) {
            CompoundTag c = new CompoundTag();
            c.putUUID("u", u);
            c.putLong("m", owedMoney.getOrDefault(u, 0L));
            ListTag cards = new ListTag();
            for (ItemStack st : owedCards.getOrDefault(u, List.of())) if (!st.isEmpty()) cards.add(st.save(lookup));
            c.put("c", cards);
            o.add(c);
        }
        tag.put("owed", o);
        return tag;
    }

    private static Tournaments load(CompoundTag tag, HolderLookup.Provider lookup) {
        Tournaments d = new Tournaments();
        d.nextId = Math.max(1, tag.getInt("next"));
        ListTag l = tag.getList("list", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) d.list.add(Tournament.read(l.getCompound(i), lookup));
        ListTag o = tag.getList("owed", Tag.TAG_COMPOUND);
        for (int i = 0; i < o.size(); i++) {
            CompoundTag c = o.getCompound(i);
            if (!c.hasUUID("u")) continue;
            UUID u = c.getUUID("u");
            if (c.getLong("m") > 0) d.owedMoney.put(u, c.getLong("m"));
            ListTag cards = c.getList("c", Tag.TAG_COMPOUND);
            for (int k = 0; k < cards.size(); k++) {
                ItemStack st = ItemStack.parseOptional(lookup, cards.getCompound(k));
                if (!st.isEmpty()) d.owedCards.computeIfAbsent(u, x -> new ArrayList<>()).add(st);
            }
        }
        return d;
    }

    // ------------------------------------------------------------------ lifecycle

    public static void register() {
        SocialConfig.load();
        ServerEvents.TICK_END.register(s -> { if (s.getTickCount() % 20 == 7) tick(s); });
        ServerEvents.STARTED.register(Tournaments::onStarted);
        ServerEvents.STOPPED.register(s -> { LAST_SYNC.clear(); LAST_CARDS.clear(); LAST_ACT.clear(); });
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> deliverOwed(p)));
        PlayerEvents.LEAVE.register(Tournaments::onLeave);
    }

    /** A restart interrupts every open or running tournament: everything is refunded (players get it when they join). */
    private static void onStarted(MinecraftServer server) {
        Tournaments d = get(server);
        for (Tournament t : new ArrayList<>(d.list)) if (t.active()) d.cancel(server, t, "tcgshop.tour.why.restart");
        d.list.removeIf(t -> !t.active());
        d.setDirty();
    }

    private static void onLeave(ServerPlayer p) {
        LAST_SYNC.remove(p.getUUID());
        LAST_CARDS.remove(p.getUUID());
        LAST_ACT.remove(p.getUUID());
        MinecraftServer server = p.getServer();
        if (server == null) return;
        Tournaments d = get(server);
        for (Tournament t : new ArrayList<>(d.list)) {
            if (t.state == Tournament.State.RUNNING) {
                d.clearReady(t, p.getUUID()); // review fix: leaving is no longer "ready" for a walkover
                continue;
            }
            if (t.state != Tournament.State.OPEN) continue;
            if (t.host.equals(p.getUUID())) d.cancel(server, t, "tcgshop.tour.why.host_left");
            else if (t.seatOf(p.getUUID()) >= 0) d.removeSeat(server, t, p.getUUID(), true);
        }
    }

    /** That player is no longer ready on their waiting duel (they left). */
    void clearReady(Tournament t, UUID u) {
        int s = t.seatOf(u);
        if (s < 0) return;
        for (Tournament.Duel d : t.duels) {
            if (d.status != Tournament.WAITING) continue;
            if (d.a == s && d.readyA) { d.readyA = false; setDirty(); }
            if (d.b == s && d.readyB) { d.readyB = false; setDirty(); }
        }
    }

    /** true = too soon after the last time (and records now otherwise). */
    private static boolean cooling(Map<UUID, Integer> map, ServerPlayer p, int cooldown) {
        int tick = p.getServer().getTickCount();
        Integer last = map.get(p.getUUID());
        if (last != null && tick >= last && tick - last < cooldown) return true;
        map.put(p.getUUID(), tick);
        return false;
    }

    /**
     * May that player see / join that tournament? Always when they are in it; otherwise, with tournamentInviteRange > 0,
     * only within that range of the (online) host in the same dimension.
     */
    static boolean inRange(ServerPlayer p, Tournament t) {
        int range = SocialConfig.INSTANCE.tournamentInviteRange;
        if (range <= 0 || t.host.equals(p.getUUID()) || t.seatOf(p.getUUID()) >= 0) return true;
        ServerPlayer h = p.getServer().getPlayerList().getPlayer(t.host);
        return h != null && h.level() == p.level() && h.distanceToSqr(p) <= (double) range * range;
    }

    private static long now(MinecraftServer s) {
        return s.overworld().getGameTime();
    }

    @Nullable
    Tournament byId(int id) {
        for (Tournament t : list) if (t.id == id) return t;
        return null;
    }

    /** The open or running tournament that player is in (as host or entrant), or null. */
    @Nullable
    Tournament activeOf(UUID u) {
        for (Tournament t : list) if (t.active() && (t.host.equals(u) || t.seatOf(u) >= 0)) return t;
        return null;
    }

    int activeCount() {
        int n = 0;
        for (Tournament t : list) if (t.active()) n++;
        return n;
    }

    // ------------------------------------------------------------------ actions (phone)

    /** PhonePayloads.Act "tour_*" (PhoneApps.handle). */
    public static void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer server = p.getServer();
        Tournaments d = get(server);
        switch (a.getString("a")) {
            case "tour_sync" -> { sync(p, false); return; }
            case "tour_cards" -> { if (!cooling(LAST_CARDS, p, CARDS_COOLDOWN)) sendCards(p); return; }
            default -> {}
        }
        if (cooling(LAST_ACT, p, ACT_COOLDOWN)) return; // flood guard: the action and its forced sync are dropped
        switch (a.getString("a")) {
            case "tour_create" -> d.create(p, a.getInt("diff"), a.getInt("size"), a.getBoolean("card"), a.getLong("money"), a.getString("key"));
            case "tour_join" -> d.join(p, a.getInt("id"));
            case "tour_leave" -> d.leave(p, a.getInt("id"));
            case "tour_start" -> d.startByHost(p, a.getInt("id"));
            case "tour_cancel" -> d.cancelByHost(p, a.getInt("id"));
            case "tour_play" -> d.play(p);
            default -> {}
        }
        sync(p, true);
    }

    /** /tcgshop tourney join|leave|play (chat buttons). */
    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("tourney")
                .then(Commands.literal("join").then(Commands.argument("id", IntegerArgumentType.integer(1)).executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    get(p.getServer()).join(p, IntegerArgumentType.getInteger(ctx, "id"));
                    return 1;
                })))
                .then(Commands.literal("leave").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    Tournaments d = get(p.getServer());
                    Tournament t = d.activeOf(p.getUUID());
                    if (t != null) d.leave(p, t.id);
                    return 1;
                }))
                .then(Commands.literal("play").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    get(p.getServer()).play(p);
                    return 1;
                }));
    }

    private static void say(ServerPlayer p, ChatFormatting color, String key, Object... args) {
        p.displayClientMessage(Component.translatable(key, args).withStyle(color), false);
    }

    private static Component money(long v) {
        return Component.literal(PriceService.format(v)).withStyle(ChatFormatting.GOLD);
    }

    static Component diffName(int d) {
        return Component.translatable("tcgshop.tour.diff." + Tournament.DIFFICULTIES[Math.max(0, Math.min(2, d))]);
    }

    static Component prizeText(Tournament t) {
        return t.cardPrize ? t.prizeCard.getHoverName().copy().withStyle(ChatFormatting.AQUA).append(Component.literal(" (" + PriceService.format(t.prizeValue) + ")").withStyle(ChatFormatting.GOLD))
                : money(t.prizeValue);
    }

    /** May host: tournaments on, phone tier and no other tournament. */
    private boolean canHost(ServerPlayer p) {
        SocialConfig c = SocialConfig.INSTANCE;
        if (!c.tournamentsEnabled) { say(p, ChatFormatting.RED, "tcgshop.tour.off"); return false; }
        if (PhoneConfig.INSTANCE.enabled && PhoneUpgrades.level(p) < c.tournamentMinTier) {
            say(p, ChatFormatting.RED, "tcgshop.phoneup.requires", PhoneUpgrades.tierName(c.tournamentMinTier));
            return false;
        }
        if (activeOf(p.getUUID()) != null) { say(p, ChatFormatting.RED, "tcgshop.tour.already_in"); return false; }
        if (activeCount() >= c.tournamentMaxActive) { say(p, ChatFormatting.RED, "tcgshop.tour.too_many"); return false; }
        return true;
    }

    void create(ServerPlayer p, int diff, int size, boolean card, long amount, String key) {
        if (!canHost(p)) return;
        SocialConfig c = SocialConfig.INSTANCE;
        MinecraftServer server = p.getServer();
        diff = Math.max(0, Math.min(2, diff));
        size = size >= 8 ? 8 : 4;
        Tournament t = new Tournament();
        t.host = p.getUUID();
        t.hostName = p.getName().getString();
        t.difficulty = diff;
        t.size = size;
        t.cardPrize = card;
        if (card) {
            ItemStack preview = CollectionService.prizeCandidates(p).get(key);
            if (preview == null) { say(p, ChatFormatting.RED, "tcgshop.tour.no_card"); return; }
            long value = PriceService.priceCd(preview);
            if (value < c.tournamentMinCardPrize) { say(p, ChatFormatting.RED, "tcgshop.tour.card_too_cheap", money(c.tournamentMinCardPrize)); return; }
            ItemStack taken = CollectionService.takeOwnedCopy(p, key); // escrow: the copy leaves the binder now
            if (taken.isEmpty()) { say(p, ChatFormatting.RED, "tcgshop.tour.no_card"); return; }
            t.prizeCard = taken.copyWithCount(1); // takeOwnedCopy always hands out exactly one copy
            t.prizeValue = value;
        } else {
            if (!CobbleDollarsBridge.isAvailable()) { say(p, ChatFormatting.RED, "tcgshop.sell.no_bank"); return; }
            if (amount < c.tournamentMinPrize || amount > c.tournamentMaxPrize) {
                say(p, ChatFormatting.RED, "tcgshop.tour.prize_range", money(c.tournamentMinPrize), money(c.tournamentMaxPrize));
                return;
            }
            if (!CobbleDollarsBridge.tryCharge(p, amount)) { say(p, ChatFormatting.RED, "tcgshop.shop.no_money", PriceService.format(amount)); return; }
            t.prizeMoney = amount;
            t.prizeValue = amount;
        }
        t.fee = CobbleDollarsBridge.isAvailable() ? Tournament.fee(t.prizeValue, diff, size, c.tournamentFeeRate, c.tournamentMinFee, c.tournamentMaxFee) : 0;
        t.id = nextId++;
        t.deadline = now(server) + c.tournamentRegistrationSeconds * 20L;
        t.seats.add(Tournament.Seat.human(p.getUUID(), t.hostName, 0));
        list.add(t);
        setDirty();
        TcgShop.LOGGER.info("[tournament] #{} hosted by {}: {} {} seats, prize {} ({}), fee {}", t.id, t.hostName, Tournament.DIFFICULTIES[diff], size,
                card ? t.prizeCard.getHoverName().getString() : "money", t.prizeValue, t.fee);
        say(p, ChatFormatting.GREEN, "tcgshop.tour.created", diffName(diff), prizeText(t), money(t.fee));
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.3f);
        invite(server, p, t);
    }

    /** Chat invitation with a Join button to the players in range (everyone online with range 0). */
    private void invite(MinecraftServer server, ServerPlayer host, Tournament t) {
        int range = SocialConfig.INSTANCE.tournamentInviteRange;
        MutableComponent join = Component.translatable("tcgshop.tour.join_button", PriceService.format(t.fee)).withStyle(s -> s
                .withColor(ChatFormatting.GREEN).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcgshop tourney join " + t.id))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("tcgshop.tour.join_hint"))));
        Component msg = Component.translatable("tcgshop.tour.invite", host.getDisplayName(), diffName(t.difficulty), t.size, prizeText(t))
                .withStyle(ChatFormatting.LIGHT_PURPLE);
        for (ServerPlayer o : server.getPlayerList().getPlayers()) {
            if (o == host) continue;
            if (range > 0 && (o.level() != host.level() || o.distanceToSqr(host) > (double) range * range)) continue;
            o.displayClientMessage(msg, false);
            o.displayClientMessage(Component.literal("   ").append(join), false);
            o.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.6f, 1.2f);
        }
    }

    void join(ServerPlayer p, int id) {
        Tournament t = byId(id);
        if (t == null || t.state != Tournament.State.OPEN) { say(p, ChatFormatting.RED, "tcgshop.tour.not_open"); return; }
        if (t.seatOf(p.getUUID()) >= 0) { say(p, ChatFormatting.GRAY, "tcgshop.tour.already_joined"); return; }
        if (!inRange(p, t)) { say(p, ChatFormatting.RED, "tcgshop.tour.too_far", SocialConfig.INSTANCE.tournamentInviteRange); return; }
        if (activeOf(p.getUUID()) != null) { say(p, ChatFormatting.RED, "tcgshop.tour.already_in"); return; }
        if (t.seats.size() >= t.size) { say(p, ChatFormatting.RED, "tcgshop.tour.full"); return; }
        if (t.fee > 0) {
            if (!CobbleDollarsBridge.isAvailable()) { say(p, ChatFormatting.RED, "tcgshop.sell.no_bank"); return; }
            if (!CobbleDollarsBridge.tryCharge(p, t.fee)) { say(p, ChatFormatting.RED, "tcgshop.shop.no_money", PriceService.format(t.fee)); return; }
        }
        t.seats.add(Tournament.Seat.human(p.getUUID(), p.getName().getString(), t.fee));
        setDirty();
        say(p, ChatFormatting.GREEN, "tcgshop.tour.joined", t.hostName, money(t.fee));
        notifyAll(p.getServer(), t, "tcgshop.tour.someone_joined", p.getName().getString(), t.seats.size(), t.size);
        if (t.seats.size() >= t.size) start(p.getServer(), t); // full: starts at once
    }

    void leave(ServerPlayer p, int id) {
        Tournament t = byId(id);
        if (t == null) return;
        if (t.state != Tournament.State.OPEN) { say(p, ChatFormatting.RED, "tcgshop.tour.cant_leave"); return; }
        if (t.host.equals(p.getUUID())) { cancel(p.getServer(), t, "tcgshop.tour.why.host_cancel"); return; }
        if (t.seatOf(p.getUUID()) >= 0) removeSeat(p.getServer(), t, p.getUUID(), false);
    }

    /** Before the start: gives the seat back and refunds its fee. */
    void removeSeat(MinecraftServer server, Tournament t, UUID u, boolean disconnected) {
        int s = t.seatOf(u);
        if (s < 0 || t.state != Tournament.State.OPEN || u.equals(t.host)) return;
        Tournament.Seat seat = t.seats.remove(s);
        credit(server, u, seat.paid, ItemStack.EMPTY, "tcgshop.tour.refund");
        setDirty();
        ServerPlayer p = server.getPlayerList().getPlayer(u);
        if (p != null && !disconnected) say(p, ChatFormatting.YELLOW, "tcgshop.tour.left", money(seat.paid));
        notifyAll(server, t, "tcgshop.tour.someone_left", seat.name, t.seats.size(), t.size);
    }

    void startByHost(ServerPlayer p, int id) {
        Tournament t = byId(id);
        if (t == null || t.state != Tournament.State.OPEN || !t.host.equals(p.getUUID())) return;
        start(p.getServer(), t);
    }

    void cancelByHost(ServerPlayer p, int id) {
        Tournament t = byId(id);
        if (t == null || !t.host.equals(p.getUUID())) return;
        if (t.state != Tournament.State.OPEN) { say(p, ChatFormatting.RED, "tcgshop.tour.cant_cancel"); return; }
        cancel(p.getServer(), t, "tcgshop.tour.why.host_cancel");
    }

    void start(MinecraftServer server, Tournament t) {
        if (t.state != Tournament.State.OPEN) return;
        SocialConfig c = SocialConfig.INSTANCE;
        t.begin(RND, List.of(AI_NAMES), c.tournamentAiLevel[t.difficulty], now(server), c.tournamentMatchStartSeconds * 20, c.tournamentAiMatchSeconds * 20);
        setDirty();
        notifyAll(server, t, "tcgshop.tour.started", t.hostName, t.humans(), t.size - t.humans());
        process(server, t);
    }

    /** Cancels and refunds everything (fees to the entrants, prize to the host). */
    void cancel(MinecraftServer server, Tournament t, String why) {
        if (!t.active()) return;
        Tournament.Settlement s = t.refund();
        t.state = Tournament.State.CANCELLED;
        t.cancelReason = why;
        t.endedAt = now(server);
        pay(server, t, s, "tcgshop.tour.refund");
        for (Tournament.Seat x : t.seats) x.paid = 0; // the escrow is empty now: never refunded twice
        t.prizeMoney = 0;
        setDirty();
        notifyAll(server, t, "tcgshop.tour.cancelled", t.hostName, Component.translatable(why));
        TcgShop.LOGGER.info("[tournament] #{} cancelled ({}): refunded {}", t.id, why, s.paidOut());
    }

    // ------------------------------------------------------------------ matches

    /** The player starts (or gets ready for) their current match. */
    void play(ServerPlayer p) {
        Tournament t = activeOf(p.getUUID());
        int di = t == null ? -1 : t.duelOf(p.getUUID());
        if (t == null || di < 0) { say(p, ChatFormatting.GRAY, "tcgshop.tour.no_match"); return; }
        Tournament.Duel d = t.duels.get(di);
        if (d.status != Tournament.WAITING) return;
        int me = t.seatOf(p.getUUID()), opp = d.a == me ? d.b : d.a;
        MinecraftServer server = p.getServer();
        int round = t.rounds.size(), attempt = ++d.attempt, tid = t.id;
        Tournament.Seat os = t.seats.get(opp);
        if (os.ai()) {
            int level = t.aiLevelFor(opp, SocialConfig.INSTANCE.tournamentHardFinalChampion);
            UUID who = p.getUUID();
            net.minecraft.core.BlockPos table = PtcgDuels.freeTableNear(p, TABLE_RADIUS); // next to a free play table: played there
            if (PtcgDuels.startTournamentAi(p, table, os.name, level, (u, outcome) -> server.execute(() -> onAiResult(server, tid, round, di, attempt, who, outcome)))) {
                d.status = Tournament.PLAYING;
                d.playingSince = now(server);
                setDirty();
                if (table != null) say(p, ChatFormatting.AQUA, "tcgshop.tour.at_table");
            }
            return;
        }
        if (d.a == me) d.readyA = true;
        else d.readyB = true;
        setDirty();
        ServerPlayer op = server.getPlayerList().getPlayer(os.player);
        if (!(d.readyA && d.readyB)) {
            say(p, ChatFormatting.AQUA, "tcgshop.tour.ready_wait", os.name);
            if (op != null) say(op, ChatFormatting.AQUA, "tcgshop.tour.opp_ready", p.getName().getString());
            return;
        }
        if (op == null) { say(p, ChatFormatting.YELLOW, "tcgshop.tour.opp_offline", os.name); return; }
        ServerPlayer a = d.a == me ? p : op, b = d.a == me ? op : p;
        // both next to the same free play table: the game is played there (board on the table, result for bystanders)
        net.minecraft.core.BlockPos table = PtcgDuels.freeTableNear(p, TABLE_RADIUS);
        if (table != null && (op.level() != p.level() || op.distanceToSqr(table.getCenter()) > 12 * 12)) table = null;
        if (PtcgDuels.startTournamentPvp(a, b, table, (winner, outcome) -> server.execute(() -> onPvpResult(server, tid, round, di, attempt, winner, outcome)))) {
            d.status = Tournament.PLAYING;
            d.playingSince = now(server);
            setDirty();
            if (table != null) { say(p, ChatFormatting.AQUA, "tcgshop.tour.at_table"); say(op, ChatFormatting.AQUA, "tcgshop.tour.at_table"); }
        } else {
            say(p, ChatFormatting.YELLOW, "tcgshop.tour.cant_start");
            if (d.a == me) d.readyA = false; else d.readyB = false;
        }
    }

    @Nullable
    private Tournament.Duel liveDuel(int tid, int round, int di, int attempt) {
        Tournament t = byId(tid);
        if (t == null || t.state != Tournament.State.RUNNING || t.rounds.size() != round || di >= t.duels.size()) return null;
        Tournament.Duel d = t.duels.get(di);
        return d.status == Tournament.PLAYING && d.attempt == attempt ? d : null;
    }

    void onAiResult(MinecraftServer server, int tid, int round, int di, int attempt, UUID player, int outcome) {
        Tournament.Duel d = liveDuel(tid, round, di, attempt);
        Tournament t = byId(tid);
        if (d == null || t == null) return;
        int me = t.seatOf(player), opp = d.a == me ? d.b : d.a;
        if (me < 0) return;
        switch (outcome) {
            case 1 -> t.decide(d, me, false);
            case 0 -> t.decide(d, opp, false);
            case -1 -> retry(server, t, d, () -> t.decide(d, opp, true));
            default -> { // never started: back to waiting, at least 30 s left to fix the deck
                d.status = Tournament.WAITING;
                d.deadline = Math.max(d.deadline, now(server) + 600);
            }
        }
        setDirty();
        process(server, t);
    }

    void onPvpResult(MinecraftServer server, int tid, int round, int di, int attempt, @Nullable UUID winner, int outcome) {
        Tournament.Duel d = liveDuel(tid, round, di, attempt);
        Tournament t = byId(tid);
        if (d == null || t == null) return;
        int w = winner == null ? -1 : t.seatOf(winner);
        if (outcome == 1 && (w == d.a || w == d.b)) t.decide(d, w, false);
        else if (outcome == -1 || outcome == 1) retry(server, t, d, () -> t.decide(d, RND.nextBoolean() ? d.a : d.b, true));
        else {
            d.status = Tournament.WAITING;
            d.readyA = d.readyB = false;
            d.deadline = Math.max(d.deadline, now(server) + 600);
        }
        setDirty();
        process(server, t);
    }

    /** A draw / aborted game: replay it (fresh start window), or after two decide it with the fallback. */
    private void retry(MinecraftServer server, Tournament t, Tournament.Duel d, Runnable fallback) {
        d.retries++;
        if (d.retries >= 2) { fallback.run(); return; }
        d.status = Tournament.WAITING;
        d.readyA = d.readyB = false;
        d.notified = false;
        d.deadline = now(server) + SocialConfig.INSTANCE.tournamentMatchStartSeconds * 20L;
    }

    /** Runs the bracket: AI duels, deadlines, walkovers, the next round and the end. */
    void process(MinecraftServer server, Tournament t) {
        if (t.state != Tournament.State.RUNNING) return;
        SocialConfig c = SocialConfig.INSTANCE;
        long now = now(server);
        for (int guard = 0; guard < 8 && t.state == Tournament.State.RUNNING; guard++) {
            for (int i = 0; i < t.duels.size(); i++) {
                Tournament.Duel d = t.duels.get(i);
                if (d.status == Tournament.DONE) continue;
                Tournament.Seat sa = t.seats.get(d.a), sb = t.seats.get(d.b);
                if (sa.ai() && sb.ai()) {
                    if (now >= d.deadline) t.decide(d, RND.nextBoolean() ? d.a : d.b, false);
                    continue;
                }
                if (d.status == Tournament.PLAYING) {
                    // the game ended without telling us (should not happen): after 15 s idle, give a new start window.
                    // busy() also covers a start still checking the decks (PtcgDuels.starting), so a slow deck check is
                    // never taken for a dead game (review fix)
                    boolean any = (!sa.ai() && PtcgDuels.busy(sa.player)) || (!sb.ai() && PtcgDuels.busy(sb.player));
                    if (!any && now - d.playingSince > 300) {
                        d.status = Tournament.WAITING;
                        d.attempt++;
                        d.readyA = d.readyB = false;
                        d.deadline = now + c.tournamentMatchStartSeconds * 20L;
                    }
                    continue;
                }
                if (!d.notified) {
                    d.notified = true;
                    tellMatch(server, t, d);
                }
                if (now < d.deadline) continue;
                // walkover: the side that was ready (or the AI) advances; "ready" only counts while online (review fix:
                // pressing Play and logging out never wins a coin flip against a present, ready player)
                boolean ra = !sa.ai() && d.readyA && server.getPlayerList().getPlayer(sa.player) != null;
                boolean rb = !sb.ai() && d.readyB && server.getPlayerList().getPlayer(sb.player) != null;
                if (sa.ai() || sb.ai()) t.decide(d, sa.ai() ? d.a : d.b, true);
                else if (ra != rb) t.decide(d, ra ? d.a : d.b, true);
                else t.decide(d, RND.nextBoolean() ? d.a : d.b, true);
                tellWalkover(server, t, d);
            }
            if (!t.roundDone()) break;
            boolean done = t.advance(now, c.tournamentMatchStartSeconds * 20, c.tournamentAiMatchSeconds * 20);
            setDirty();
            if (done) { finish(server, t); break; }
            notifyAll(server, t, "tcgshop.tour.round", t.rounds.size(), t.totalRounds());
        }
    }

    private void tellMatch(MinecraftServer server, Tournament t, Tournament.Duel d) {
        for (int side = 0; side < 2; side++) {
            Tournament.Seat me = t.seats.get(side == 0 ? d.a : d.b), opp = t.seats.get(side == 0 ? d.b : d.a);
            ServerPlayer p = me.ai() ? null : server.getPlayerList().getPlayer(me.player);
            if (p == null) continue;
            MutableComponent play = Component.translatable("tcgshop.tour.play_button").withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcgshop tourney play"))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("tcgshop.tour.play_hint"))));
            p.displayClientMessage(Component.translatable("tcgshop.tour.match_ready", opp.name, SocialConfig.INSTANCE.tournamentMatchStartSeconds)
                    .withStyle(ChatFormatting.GOLD).append(Component.literal("  ")).append(play), false);
            p.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.8f, 1.4f);
            PhoneApps.noticeCat(p, "events", "info", "tcgshop.tour.title", "tcgshop.tour.match_ready_short", opp.name);
            sync(p, true);
        }
    }

    private void tellWalkover(MinecraftServer server, Tournament t, Tournament.Duel d) {
        Tournament.Seat w = t.seats.get(d.winner), l = t.seats.get(d.winner == d.a ? d.b : d.a);
        for (Tournament.Seat s : new Tournament.Seat[]{w, l}) {
            ServerPlayer p = s.ai() ? null : server.getPlayerList().getPlayer(s.player);
            if (p != null) say(p, ChatFormatting.YELLOW, s == w ? "tcgshop.tour.walkover_win" : "tcgshop.tour.walkover_loss", s == w ? l.name : w.name);
        }
    }

    /** The end: pays the escrow out ({@link Tournament#settle}) and tells everyone in it. */
    void finish(MinecraftServer server, Tournament t) {
        Tournament.Settlement s = t.settle(SocialConfig.INSTANCE.tournamentHostFeeShare);
        pay(server, t, s, "tcgshop.tour.payout");
        for (Tournament.Seat x : t.seats) x.paid = 0;
        t.prizeMoney = 0;
        setDirty();
        Tournament.Seat w = t.seats.get(t.winner);
        notifyAll(server, t, "tcgshop.tour.winner", w.name, prizeText(t));
        ServerPlayer wp = w.ai() ? null : server.getPlayerList().getPlayer(w.player);
        if (wp != null) {
            wp.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.9f, 1f);
            dev.tcgshop.advancement.CardAdvancements.grant(wp, "duel_win");
        }
        TcgShop.LOGGER.info("[tournament] #{} won by {} (paid out {}, house {})", t.id, w.name, s.paidOut(), s.house());
    }

    // ------------------------------------------------------------------ money and cards

    /** Hands a settlement out (the card prize included). */
    private void pay(MinecraftServer server, Tournament t, Tournament.Settlement s, String key) {
        for (Map.Entry<UUID, Long> e : s.money().entrySet()) credit(server, e.getKey(), e.getValue(), ItemStack.EMPTY, key);
        if (s.cardTo() != null && !t.prizeCard.isEmpty() && !t.released) {
            t.released = true; // left escrow (the stack stays only to show it in the app)
            credit(server, s.cardTo(), 0, t.prizeCard.copy(), key);
        }
    }

    /** Pays a player now (online) or keeps it for when they join. */
    void credit(MinecraftServer server, UUID u, long amount, ItemStack card, String key) {
        ServerPlayer p = server.getPlayerList().getPlayer(u);
        if (amount > 0) {
            if (p != null && CobbleDollarsBridge.add(p, amount)) say(p, ChatFormatting.GOLD, key, money(amount));
            else owedMoney.merge(u, amount, Long::sum);
        }
        if (!card.isEmpty()) {
            if (p != null) giveCard(p, card, key);
            else owedCards.computeIfAbsent(u, x -> new ArrayList<>()).add(card.copy());
        }
        setDirty();
    }

    private static void giveCard(ServerPlayer p, ItemStack card, String key) {
        if (!(CollectionService.hasCardStorage(p) && CollectionService.store(p, List.of(card.copy())))) p.getInventory().placeItemBackInInventory(card.copy());
        say(p, ChatFormatting.GOLD, key, card.getHoverName());
    }

    private static void deliverOwed(ServerPlayer p) {
        Tournaments d = get(p.getServer());
        UUID u = p.getUUID();
        Long m = d.owedMoney.get(u);
        if (m != null && m > 0 && CobbleDollarsBridge.add(p, m)) {
            d.owedMoney.remove(u);
            say(p, ChatFormatting.GOLD, "tcgshop.tour.owed", money(m));
        }
        List<ItemStack> cards = d.owedCards.remove(u);
        if (cards != null) for (ItemStack st : cards) giveCard(p, st, "tcgshop.tour.owed");
        d.setDirty();
    }

    // ------------------------------------------------------------------ tick

    private static void tick(MinecraftServer server) {
        Tournaments d = get(server);
        if (d.list.isEmpty()) return;
        long now = now(server);
        for (Tournament t : new ArrayList<>(d.list)) {
            if (t.state == Tournament.State.OPEN && now >= t.deadline) d.start(server, t);
            else if (t.state == Tournament.State.RUNNING) d.process(server, t);
        }
        for (Iterator<Tournament> it = d.list.iterator(); it.hasNext(); ) {
            Tournament t = it.next();
            if (!t.active() && now - t.endedAt > KEEP_ENDED) { it.remove(); d.setDirty(); }
        }
    }

    private void notifyAll(MinecraftServer server, Tournament t, String key, Object... args) {
        java.util.Set<UUID> who = new java.util.HashSet<>();
        who.add(t.host);
        for (Tournament.Seat s : t.seats) if (s.player != null) who.add(s.player);
        for (UUID u : who) {
            ServerPlayer p = server.getPlayerList().getPlayer(u);
            if (p == null) continue;
            p.displayClientMessage(Component.translatable(key, args).withStyle(ChatFormatting.LIGHT_PURPLE), false);
            sync(p, true);
        }
    }

    // ------------------------------------------------------------------ app data

    /** Sends the Tournaments app data (force = skip the request cooldown, for pushes from the server). */
    public static void sync(ServerPlayer p, boolean force) {
        if (!Net.INSTANCE.canSend(p, PhonePayloads.Apps.ID)) return;
        int tick = p.getServer().getTickCount();
        Integer last = LAST_SYNC.get(p.getUUID());
        if (!force && last != null && tick >= last && tick - last < SYNC_COOLDOWN) return;
        LAST_SYNC.put(p.getUUID(), tick);
        Net.INSTANCE.send(p, new PhonePayloads.Apps(build(p)));
    }

    static CompoundTag build(ServerPlayer p) {
        MinecraftServer server = p.getServer();
        Tournaments d = get(server);
        SocialConfig c = SocialConfig.INSTANCE;
        long now = now(server);
        CompoundTag o = new CompoundTag();
        o.putString("k", "tourney");
        o.putBoolean("on", c.tournamentsEnabled);
        o.putBoolean("eco", CobbleDollarsBridge.isAvailable());
        ListTag rates = new ListTag();
        for (double r : c.tournamentFeeRate) rates.add(DoubleTag.valueOf(r));
        o.put("rates", rates);
        o.putLong("minFee", c.tournamentMinFee);
        o.putLong("maxFee", c.tournamentMaxFee);
        o.putLong("minPrize", c.tournamentMinPrize);
        o.putLong("maxPrize", c.tournamentMaxPrize);
        o.putLong("minCard", c.tournamentMinCardPrize);
        o.putDouble("share", c.tournamentHostFeeShare);
        o.putInt("minTier", c.tournamentMinTier);
        o.putBoolean("canTier", !PhoneConfig.INSTANCE.enabled || PhoneUpgrades.level(p) >= c.tournamentMinTier);
        Tournament mine = d.activeOf(p.getUUID());
        o.putInt("mine", mine == null ? -1 : mine.id);
        ListTag l = new ListTag();
        for (Tournament t : d.list) {
            if (!inRange(p, t)) continue; // tournamentInviteRange: only the tournaments of hosts nearby
            CompoundTag e = new CompoundTag();
            e.putInt("id", t.id);
            e.putString("host", t.hostName);
            e.putBoolean("hostMe", t.host.equals(p.getUUID()));
            e.putInt("diff", t.difficulty);
            e.putInt("size", t.size);
            e.putBoolean("card", t.cardPrize);
            e.putLong("value", t.prizeValue);
            if (t.cardPrize && !t.prizeCard.isEmpty()) e.put("item", t.prizeCard.save(server.registryAccess()));
            e.putLong("fee", t.fee);
            e.putString("state", t.state.name());
            e.putInt("left", (int) Math.max(0, (t.deadline - now) / 20));
            e.putString("why", t.cancelReason);
            e.putInt("winner", t.winner);
            ListTag seats = new ListTag();
            for (Tournament.Seat s : t.seats) {
                CompoundTag sc = new CompoundTag();
                sc.putString("n", s.name);
                sc.putBoolean("ai", s.ai());
                sc.putBoolean("me", p.getUUID().equals(s.player));
                seats.add(sc);
            }
            e.put("seats", seats);
            ListTag rounds = new ListTag();
            for (int[] r : t.rounds) rounds.add(new IntArrayTag(r));
            e.put("rounds", rounds);
            ListTag duels = new ListTag();
            for (Tournament.Duel du : t.duels) {
                CompoundTag dc = new CompoundTag();
                dc.putInt("a", du.a);
                dc.putInt("b", du.b);
                dc.putInt("w", du.winner);
                dc.putInt("s", du.status);
                dc.putBoolean("ra", du.readyA);
                dc.putBoolean("rb", du.readyB);
                dc.putBoolean("wo", du.walkover);
                dc.putInt("left", (int) Math.max(0, (du.deadline - now) / 20));
                duels.add(dc);
            }
            e.put("duels", duels);
            e.putInt("myDuel", t.duelOf(p.getUUID()));
            l.add(e);
        }
        o.put("list", l);
        return o;
    }

    /** The host's General Binder cards that can be the prize (most valuable first, at most 80). */
    static void sendCards(ServerPlayer p) {
        if (!Net.INSTANCE.canSend(p, PhonePayloads.Apps.ID)) return;
        List<Map.Entry<String, ItemStack>> all = new ArrayList<>(CollectionService.prizeCandidates(p).entrySet());
        Map<String, Long> val = new HashMap<>();
        for (Map.Entry<String, ItemStack> e : all) val.put(e.getKey(), PriceService.priceCd(e.getValue()));
        all.sort((x, y) -> Long.compare(val.get(y.getKey()), val.get(x.getKey())));
        ListTag l = new ListTag();
        for (int i = 0; i < Math.min(80, all.size()); i++) {
            Map.Entry<String, ItemStack> e = all.get(i);
            CompoundTag c = new CompoundTag();
            c.putString("key", e.getKey());
            c.put("item", e.getValue().save(p.getServer().registryAccess()));
            c.putLong("value", val.get(e.getKey()));
            l.add(c);
        }
        CompoundTag o = new CompoundTag();
        o.putString("k", "tourney_cards");
        o.put("cards", l);
        Net.INSTANCE.send(p, new PhonePayloads.Apps(o));
    }
}
