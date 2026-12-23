package dev.tcgshop.world.npcshop.events;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.entity.NpcLines;
import dev.tcgshop.entity.ShopkeeperEntity;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.ptcg.PtcgDuels;
import dev.tcgshop.shop.BoosterBox;
import dev.tcgshop.world.npcshop.NpcShopConfig;
import dev.tcgshop.world.npcshop.NpcShopState;
import dev.tcgshop.world.npcshop.NpcShops;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import org.jetbrains.annotations.Nullable;

/**
 * 2.2.0: competitive TCG events at the village card shops ("Pocket Cup", "Standard Open", "Expanded Masters").
 *
 * <ul>
 *   <li>Rotation: {@link VillageEvent#plan} (pure). Checked for every hydrated shop every 10 s (server tick) and on
 *       the shop's own anchor tick, so an event opens even while nobody is near and shows at once when someone is.</li>
 *   <li>Announcement: chat for players within announceRadius, a phone message + a professor call (Calls API, if
 *       present) for the players who visited that shop; the shop sign shows the event; the keeper calls out to players
 *       who come close.</li>
 *   <li>Entry: talking to the keeper opens the event card ({@code VillageEventScreen}) while an event is live (sneak to
 *       go straight to the Store); [Register &amp; Play] charges the fee and starts round 1 against the AI
 *       ({@link PtcgDuels#startAi}, Mode.CHALLENGE: friendly, no rating) at a free play table nearby or on the phone
 *       screen. 3 rounds, best of 1, one loss eliminates (one Last Chance per event).</li>
 *   <li>Prizes: paid once per player per event by wins; the champion also gets a sealed booster box and the Village Cup
 *       trophy. Money for offline players waits in {@link VillageEventState} and is paid on join.</li>
 * </ul>
 * Shared hooks: {@link #onShopTick} (NpcShops.tick) and {@link #onKeeper} (NpcShops.openKeeper).
 */
public final class VillageEvents {
    private VillageEvents() {}

    /** Ticks between two rotation sweeps of all shops. */
    private static final int SWEEP_TICKS = 200;
    /** The keeper calls out to players this close (blocks). */
    private static final int CALL_RADIUS = 12;
    /** An event card answer is accepted this long after the card was opened (ticks). */
    private static final long CARD_TTL = 20 * 60 * 5;

    /** Players whose next openKeeper goes straight to the Store (the card's [Shop] button). */
    private static final Set<UUID> BYPASS = new HashSet<>();
    /** eventId|player: the keeper already called out to this player for this event (not saved). */
    private static final Set<String> GREETED = new HashSet<>();
    /** shop id -> game time of its next visitor scan. */
    private static final Map<String, Long> VISIT_SCAN = new HashMap<>();
    /** player -> (keeper entity id, game time) of the event card they were shown (answers must match it). */
    private static final Map<UUID, long[]> CARDS = new HashMap<>();
    /** 2.2.0: events replaced by the next window while someone was still in a match (their result settles here; not saved). */
    private static final Map<String, VillageEvent> RETIRED = new HashMap<>();
    private static int sweepTimer;
    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        VillageEventsConfig.load();
        Net.INSTANCE.s2c(VillageEventPayloads.Open.ID, VillageEventPayloads.Open.CODEC);
        Net.INSTANCE.c2s(VillageEventPayloads.Act.ID, VillageEventPayloads.Act.CODEC);
        Net.INSTANCE.receive(VillageEventPayloads.Act.ID, (pl, player) -> player.server.execute(() -> act(player, pl.data())));
        ServerEvents.TICK_END.register(VillageEvents::serverTick);
        PlayerEvents.JOIN.register(VillageEvents::onJoin);
        PlayerEvents.LEAVE.register(p -> {
            BYPASS.remove(p.getUUID());
            CARDS.remove(p.getUUID());
        });
        ServerEvents.STOPPING.register(s -> {
            BYPASS.clear();
            GREETED.clear();
            VISIT_SCAN.clear();
            CARDS.clear();
            RETIRED.clear();
            sweepTimer = 0;
        });
    }

    /** Minecraft day of the server (Overworld day time / 24000). */
    public static long day(MinecraftServer server) {
        return Math.floorDiv(server.overworld().getDayTime(), 24000L);
    }

    static Component shopName(String nameKey) {
        return Component.translatable(nameKey == null || nameKey.isEmpty() ? "tcgshop.lcs.sign.default" : nameKey);
    }

    static Component formatName(String format) {
        return Component.translatable("tcgshop.vevent.format." + format);
    }

    static ChatFormatting formatColor(String format) {
        return switch (format) {
            case "pocket" -> ChatFormatting.AQUA;
            case "expanded" -> ChatFormatting.LIGHT_PURPLE;
            default -> ChatFormatting.GOLD;
        };
    }

    // ------------------------------------------------------------------ rotation

    private static void serverTick(MinecraftServer server) {
        if (++sweepTimer < SWEEP_TICKS) return;
        sweepTimer = 0;
        try {
            sweep(server);
        } catch (RuntimeException e) {
            TcgShop.LOGGER.warn("[village events] sweep failed: {}", e.toString());
        }
    }

    /** Opens, replaces and ends the events of every hydrated village shop. */
    static void sweep(MinecraftServer server) {
        VillageEventsConfig c = VillageEventsConfig.INSTANCE;
        VillageEventState st = VillageEventState.get(server);
        long day = day(server);
        for (ServerLevel lvl : server.getAllLevels()) {
            NpcShopState ns = NpcShopState.get(lvl);
            if (ns.all().isEmpty()) continue;
            for (NpcShopState.Shop s : new ArrayList<>(ns.all())) if (s.hydrated) update(server, lvl, st, s, day, c);
        }
    }

    /** Brings one shop's event up to date with its plan for today. Returns the live event or null. */
    @Nullable
    static VillageEvent update(MinecraftServer server, ServerLevel lvl, VillageEventState st, NpcShopState.Shop s, long day, VillageEventsConfig c) {
        VillageEvent cur = st.event(s.id);
        VillageEvent.Plan plan = VillageEvent.plan(s.id, s.seed, day, c);
        if (cur != null && !cur.ended && (plan == null || !plan.id().equals(cur.id))) finish(server, st, cur);
        if (plan != null && (cur == null || !cur.id.equals(plan.id()))) {
            if (cur != null && cur.entrants.values().stream().anyMatch(e -> e.inMatch)) RETIRED.put(cur.id, cur); // its running matches still settle
            VillageEvent ev = VillageEvent.of(s.id, plan);
            ev.dim = lvl.dimension().location().toString();
            ev.anchor = s.anchor.asLong();
            ev.nameKey = s.nameKey;
            ev.opponents.addAll(VillageOpponents.pick(plan.format(), s.seed ^ (plan.window() * 0x9E3779B97F4A7C15L), c.levels));
            st.put(ev);
            announce(server, lvl, st, s, ev, day, c);
            return ev;
        }
        return cur != null && cur.live(day) ? cur : null;
    }

    /** Ends an event: everyone not in a match is paid what they won (a running match settles when it ends). */
    static void finish(MinecraftServer server, VillageEventState st, VillageEvent ev) {
        if (ev.ended) return;
        ev.ended = true;
        st.setDirty();
        for (Map.Entry<UUID, VillageEvent.Entry> e : new ArrayList<>(ev.entrants.entrySet()))
            if (!e.getValue().paidOut && !e.getValue().inMatch) payout(server, st, ev, e.getKey(), e.getValue(), true);
    }

    // ------------------------------------------------------------------ announcements

    private static void announce(MinecraftServer server, ServerLevel lvl, VillageEventState st, NpcShopState.Shop s, VillageEvent ev, long day,
                                 VillageEventsConfig c) {
        ev.announced = true;
        st.setDirty();
        Component name = shopName(s.nameKey).copy().withStyle(ChatFormatting.GOLD);
        Component fmt = formatName(ev.format).copy().withStyle(formatColor(ev.format), ChatFormatting.BOLD);
        String fee = PriceService.format(c.fee(ev.format)), top = PriceService.format(c.prize(ev.format, VillageEvent.ROUNDS));
        BlockPos a = s.anchor;
        if (c.announceRadius > 0) {
            double r2 = (double) c.announceRadius * c.announceRadius;
            Component line = Component.translatable("tcgshop.vevent.announce.chat", name, fmt, Component.literal(fee).withStyle(ChatFormatting.YELLOW),
                    Component.literal(top).withStyle(ChatFormatting.GREEN)).withStyle(ChatFormatting.WHITE);
            for (ServerPlayer p : lvl.players()) {
                if (p.isSpectator() || p.distanceToSqr(a.getCenter()) > r2) continue;
                p.displayClientMessage(Component.literal("\u2605 ").withStyle(formatColor(ev.format)).append(line), false);
                p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.7f, 1.3f);
            }
        }
        if (!c.phoneAnnouncements) return;
        java.util.Set<UUID> who = st.visitors.get(s.id);
        if (who == null) return;
        Component body = Component.translatable("tcgshop.vevent.announce.phone", formatName(ev.format), shopName(s.nameKey), a.getX(), a.getZ(), fee, top);
        for (UUID u : new ArrayList<>(who)) {
            Long last = st.lastPhoneDay.get(u);
            if (last != null && last == day) continue;
            st.lastPhoneDay.put(u, day);
            st.setDirty();
            try {
                PhoneMessages.send(server, u, "tcgshop.vevent.sender", body, true);
            } catch (RuntimeException e) {
                TcgShop.LOGGER.debug("[village events] phone message failed: {}", e.toString());
            }
            ServerPlayer p = server.getPlayerList().getPlayer(u);
            if (p != null && activeEvent(st, u, day) == null)
                Bridges.call(p, "vevent_announce", 0, s.nameKey.isEmpty() ? "tcgshop.lcs.sign.default" : s.nameKey, ev.format);
        }
    }

    /** A live event in which this player still has a run going (registered, not paid), or null. */
    @Nullable
    static VillageEvent activeEvent(VillageEventState st, UUID player, long day) {
        for (VillageEvent ev : st.events.values()) {
            VillageEvent.Entry e = ev.entrants.get(player);
            if (e != null && !e.paidOut && ev.live(day)) return ev;
        }
        return null;
    }

    // ------------------------------------------------------------------ shop hooks (NpcShops)

    /**
     * NpcShops.tick hook (every 40 ticks per loaded shop anchor, after hydration): keeps the event up to date, records
     * visitors, writes the sign line and lets the keeper call out to players who come close.
     */
    public static void onShopTick(ServerLevel level, NpcShopState.Shop s, @Nullable ServerPlayer nearest, double distSq) {
        if (!s.hydrated) return;
        try {
            MinecraftServer server = level.getServer();
            VillageEventsConfig c = VillageEventsConfig.INSTANCE;
            VillageEventState st = VillageEventState.get(server);
            long now = level.getGameTime(), day = day(server);
            if (nearest != null && now >= VISIT_SCAN.getOrDefault(s.id, 0L)) {
                VISIT_SCAN.put(s.id, now + 200);
                double r = NpcShopConfig.INSTANCE.hydrateRadius;
                for (ServerPlayer p : level.players())
                    if (!p.isSpectator() && p.distanceToSqr(s.anchor.getCenter()) <= r * r) st.visit(s.id, p.getUUID());
            }
            VillageEvent ev = update(server, level, st, s, day, c);
            boolean closed = s.crimeSceneUntil > now;
            sign(level, st, s, closed ? null : ev, st.event(s.id), closed);
            if (ev == null || closed || s.alarmed() || nearest == null || distSq > (double) CALL_RADIUS * CALL_RADIUS) return;
            ShopkeeperEntity k = s.keeper != null && level.getEntity(s.keeper) instanceof ShopkeeperEntity sk && sk.isAlive() ? sk : null;
            if (k == null) return;
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator() || p.distanceToSqr(k) > (double) CALL_RADIUS * CALL_RADIUS) continue;
                VillageEvent.Entry e = ev.entrants.get(p.getUUID());
                if (e != null && e.paidOut) continue;
                if (!GREETED.add(ev.id + "|" + p.getUUID())) continue;
                if (GREETED.size() > 4096) GREETED.clear();
                if (k.mayTalk()) NpcLines.speak(k, Component.translatable("tcgshop.vevent.keeper.call." + level.random.nextInt(4), formatName(ev.format)));
                p.displayClientMessage(Component.translatable(e == null ? "tcgshop.vevent.hint.talk" : "tcgshop.vevent.hint.continue", formatName(ev.format)
                        .copy().withStyle(formatColor(ev.format))).withStyle(ChatFormatting.YELLOW), true);
            }
        } catch (RuntimeException e) {
            TcgShop.LOGGER.debug("[village events] shop tick failed for {}: {}", s.id, e.toString());
        }
    }

    /** Line 3 of the shop's first sign shows the live event; cleared once it ends (never while the crime scene sign shows). */
    private static void sign(ServerLevel level, VillageEventState st, NpcShopState.Shop s, @Nullable VillageEvent live, @Nullable VillageEvent last, boolean closed) {
        if (closed) return;
        if (live == null && (last == null || !last.signed)) return;
        for (BlockPos p : s.signs) {
            if (!level.isLoaded(p) || !(level.getBlockEntity(p) instanceof SignBlockEntity sign)) continue;
            Component want = live == null ? Component.empty()
                    : Component.translatable("tcgshop.vevent.sign." + live.format).withStyle(live.format.equals("pocket") ? ChatFormatting.DARK_AQUA
                    : live.format.equals("expanded") ? ChatFormatting.DARK_PURPLE : ChatFormatting.DARK_RED);
            if (!want.equals(sign.getFrontText().getMessage(2, false))) {
                SignText t = sign.getFrontText().setMessage(2, want);
                sign.setText(t, true);
                sign.setChanged();
                level.sendBlockUpdated(p, sign.getBlockState(), sign.getBlockState(), Block.UPDATE_ALL);
            }
            boolean signed = live != null;
            VillageEvent ev = live != null ? live : last;
            if (ev.signed != signed) {
                ev.signed = signed;
                st.setDirty();
            }
            return; // the first sign only (the others keep the shop's name)
        }
    }

    /**
     * NpcShops.openKeeper hook (after the keeper's refusal checks): while an event is live, the event card opens instead
     * of the Store. Returns true when it did. Sneaking, the card's [Shop] button and a finished run go to the Store.
     */
    public static boolean onKeeper(ServerPlayer p, ShopkeeperEntity k, NpcShopState.Shop s) {
        if (BYPASS.remove(p.getUUID())) return false;
        try {
            if (p.isShiftKeyDown()) return false;
            MinecraftServer server = p.getServer();
            if (server == null) return false;
            VillageEventState st = VillageEventState.get(server);
            long day = day(server);
            VillageEvent ev = update(server, p.serverLevel(), st, s, day, VillageEventsConfig.INSTANCE);
            if (ev == null) return false;
            VillageEvent.Entry e = ev.entrants.get(p.getUUID());
            if (e != null && e.paidOut) {
                p.displayClientMessage(Component.translatable("tcgshop.vevent.hint.done", formatName(ev.format)).withStyle(ChatFormatting.GRAY), true);
                return false;
            }
            if (!Net.INSTANCE.canSend(p, VillageEventPayloads.Open.ID)) return false; // no add-on on the client: the Store as before
            if (e == null && k.mayTalk()) NpcLines.speak(k, Component.translatable("tcgshop.vevent.keeper.welcome." + p.getRandom().nextInt(3), formatName(ev.format)));
            sendCard(p, k, s, ev);
            return true;
        } catch (RuntimeException ex) {
            TcgShop.LOGGER.warn("[village events] keeper hook failed: {}", ex.toString());
            return false;
        }
    }

    /** The event card data (VillageEventScreen). */
    static CompoundTag cardData(ServerPlayer p, ShopkeeperEntity k, NpcShopState.Shop s, VillageEvent ev, VillageEventState st, VillageEventsConfig c) {
        CompoundTag t = new CompoundTag();
        t.putInt("k", k.getId());
        t.putString("shop", s.nameKey.isEmpty() ? "tcgshop.lcs.sign.default" : s.nameKey);
        t.putString("keeper", k.getName().getString());
        t.putString("fmt", ev.format);
        MinecraftServer server = p.server;
        long left = ev.endDay * 24000L - server.overworld().getDayTime();
        t.putLong("left", Math.max(0, left));
        t.putLong("fee", c.fee(ev.format));
        t.putLong("retryFee", c.lastChanceFee(ev.format));
        t.putBoolean("lastChance", c.lastChance);
        t.putBoolean("box", c.boxPrize);
        t.putLongArray("prizes", new long[]{c.prize(ev.format, 1), c.prize(ev.format, 2), c.prize(ev.format, 3)});
        ListTag opp = new ListTag();
        for (VillageEvent.Opponent o : ev.opponents) {
            CompoundTag x = new CompoundTag();
            x.putString("n", o.name());
            x.putString("dn", o.deckName());
            x.putInt("l", o.level());
            opp.add(x);
        }
        t.put("opp", opp);
        VillageEvent.Entry e = ev.entrants.get(p.getUUID());
        t.putBoolean("reg", e != null);
        if (e != null) {
            t.putInt("wins", e.wins);
            t.putBoolean("lost", e.lost);
            t.putBoolean("retried", e.retried);
            t.putBoolean("paidOut", e.paidOut);
            t.putBoolean("inMatch", e.inMatch || PtcgDuels.busy(p.getUUID()));
        }
        int[] cups = new int[VillageEventsConfig.FORMATS.length];
        for (int i = 0; i < cups.length; i++) cups[i] = st.cups(p.getUUID(), VillageEventsConfig.FORMATS[i]);
        t.putIntArray("cups", cups);
        t.putInt("entrants", ev.entrants.size());
        t.putBoolean("table", PtcgDuels.freeTableNear(p, CALL_RADIUS) != null);
        t.putBoolean("bank", CobbleDollarsBridge.isAvailable());
        t.putLong("balance", CobbleDollarsBridge.getBalance(p));
        return t;
    }

    static void sendCard(ServerPlayer p, ShopkeeperEntity k, NpcShopState.Shop s, VillageEvent ev) {
        CARDS.put(p.getUUID(), new long[]{k.getId(), p.serverLevel().getGameTime()});
        VillageEventPayloads.Open payload = new VillageEventPayloads.Open(cardData(p, k, s, ev, VillageEventState.get(p.server), VillageEventsConfig.INSTANCE));
        if (Net.INSTANCE.canSend(p, payload.type())) Net.INSTANCE.send(p, payload);
    }

    // ------------------------------------------------------------------ card actions (c2s)

    static void act(ServerPlayer p, CompoundTag d) {
        String a = d.getString("a");
        ServerLevel w = p.serverLevel();
        Entity ent = w.getEntity(d.getInt("k"));
        if (!(ent instanceof ShopkeeperEntity k) || !k.isAlive() || k.distanceToSqr(p) > 8 * 8) return;
        long[] card = CARDS.get(p.getUUID());
        if (card == null || card[0] != k.getId() || w.getGameTime() - card[1] > CARD_TTL) return; // only answers to a card the keeper opened
        NpcShopState.Shop s = NpcShopState.get(w).byId(k.shopId);
        if (s == null) return;
        if ("shop".equals(a)) {
            CARDS.remove(p.getUUID());
            BYPASS.add(p.getUUID());
            try {
                NpcShops.openKeeper(p, k);
            } finally {
                BYPASS.remove(p.getUUID());
            }
            return;
        }
        MinecraftServer server = p.server;
        VillageEventsConfig c = VillageEventsConfig.INSTANCE;
        VillageEventState st = VillageEventState.get(server);
        long day = day(server);
        if (s.crimeSceneUntil > w.getGameTime() || s.alarmed() || dev.tcgshop.theft.Wanted.isBanned(server, p.getUUID(), s.id)) return;
        VillageEvent ev = update(server, w, st, s, day, c);
        if (ev == null) {
            p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.not_live").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        UUID u = p.getUUID();
        VillageEvent.Entry e = ev.entrants.get(u);
        switch (a) {
            case "register" -> {
                if (e != null) break;
                if (busy(p)) return;
                long fee = c.fee(ev.format);
                if (!charge(p, fee)) return;
                e = ev.register(u, fee);
                if (e == null) { // cannot happen (checked above); never keep the money
                    CobbleDollarsBridge.add(p, fee);
                    return;
                }
                st.setDirty();
                Bridges.mark(p, "vevent:join");
                p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.registered", formatName(ev.format).copy().withStyle(formatColor(ev.format)),
                        shopName(s.nameKey).copy().withStyle(ChatFormatting.GOLD), Component.literal(PriceService.format(fee)).withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.GREEN), false);
                startRound(p, k, s, ev, e, st);
                return;
            }
            case "play" -> {
                if (e == null || !e.canPlay() || busy(p)) break;
                e.pendingFee = 0;
                e.pendingKind = 0;
                startRound(p, k, s, ev, e, st);
                return;
            }
            case "retry" -> {
                if (e == null || !e.canRetry(c.lastChance) || busy(p)) break;
                long fee = c.lastChanceFee(ev.format);
                if (!charge(p, fee)) return;
                VillageEvent.retry(e, fee, c.lastChance);
                st.setDirty();
                p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.retry", Component.literal(PriceService.format(fee)).withStyle(ChatFormatting.YELLOW))
                        .withStyle(ChatFormatting.LIGHT_PURPLE), false);
                startRound(p, k, s, ev, e, st);
                return;
            }
            case "cashout" -> {
                if (e == null || !e.lost || e.paidOut || e.inMatch) break;
                payout(server, st, ev, u, e, false);
                CARDS.remove(u);
                return;
            }
            default -> { return; }
        }
        sendCard(p, k, s, ev); // refused / stale: show the card as it is now
    }

    private static boolean busy(ServerPlayer p) {
        if (!PtcgDuels.busy(p.getUUID())) return false;
        p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.busy").withStyle(ChatFormatting.RED), true);
        return true;
    }

    private static boolean charge(ServerPlayer p, long fee) {
        if (fee <= 0) return true;
        if (!CobbleDollarsBridge.isAvailable()) {
            p.displayClientMessage(Component.translatable("tcgshop.sell.no_bank").withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!CobbleDollarsBridge.tryCharge(p, fee)) {
            p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.no_money", PriceService.format(fee)).withStyle(ChatFormatting.RED), true);
            return false;
        }
        return true;
    }

    /** Starts the entrant's next round (the hook settles it; a start failure comes back as NOT_STARTED and refunds). */
    private static void startRound(ServerPlayer p, ShopkeeperEntity k, NpcShopState.Shop s, VillageEvent ev, VillageEvent.Entry e, VillageEventState st) {
        int round = e.wins + 1;
        VillageEvent.Opponent o = ev.opponent(round);
        int level = o != null ? o.level() : VillageEventsConfig.INSTANCE.level(round);
        String name = o != null ? o.name() : Component.translatable("tcgshop.ptcg.ai_name." + PtcgDuels.LEVELS[Math.max(0, Math.min(4, level))]).getString();
        String deck = o == null || o.deckId().isEmpty() ? null : o.deckId();
        e.inMatch = true;
        st.setDirty();
        CARDS.remove(p.getUUID());
        MinecraftServer server = p.server;
        UUID who = p.getUUID();
        String shopId = s.id, eventId = ev.id;
        if (k.mayTalk()) NpcLines.speak(k, Component.translatable("tcgshop.vevent.keeper.round." + Math.min(3, round), name));
        p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.round", round, VillageEvent.ROUNDS, Component.literal(name).withStyle(ChatFormatting.WHITE),
                Component.literal(o == null || o.deckName().isEmpty() ? "?" : o.deckName()).withStyle(ChatFormatting.AQUA),
                Component.translatable("tcgshop.ptcg.ai_name." + PtcgDuels.LEVELS[Math.max(0, Math.min(4, level))]).withStyle(ChatFormatting.RED))
                .withStyle(ChatFormatting.GRAY), false);
        BlockPos table = PtcgDuels.freeTableNear(p, CALL_RADIUS);
        PtcgDuels.startAi(p, table, PtcgDuels.Mode.CHALLENGE, level, name, ev.format, deck,
                (winner, outcome) -> onMatchEnd(server, shopId, eventId, who, round, name, winner, outcome));
    }

    /** PtcgDuels.startAi hook: maps the engine result to an entrant outcome. */
    static int outcomeOf(UUID player, @Nullable UUID winner, int outcome) {
        if (winner != null) return player.equals(winner) ? VillageEvent.WIN : VillageEvent.LOSS;
        return switch (outcome) {
            case 1 -> VillageEvent.LOSS; // decided, the AI won (conceding / leaving included)
            case -2 -> VillageEvent.NOT_STARTED;
            default -> VillageEvent.NO_RESULT;
        };
    }

    private static void onMatchEnd(MinecraftServer server, String shopId, String eventId, UUID who, int round, String opponent, @Nullable UUID winner, int outcome) {
        try {
            settleMatch(server, VillageEventState.get(server), shopId, eventId, who, round, opponent, outcomeOf(who, winner, outcome), VillageEventsConfig.INSTANCE);
        } catch (RuntimeException e) {
            TcgShop.LOGGER.warn("[village events] match result failed for {}: {}", who, e.toString());
        }
    }

    /** Applies a match result to the entrant and pays what it calls for. Returns the step (selftest), or null when ignored. */
    @Nullable
    static VillageEvent.Step settleMatch(MinecraftServer server, VillageEventState st, String shopId, String eventId, UUID who, int round, String opponent,
                                         int result, VillageEventsConfig c) {
        VillageEvent ev = st.event(shopId);
        if (ev == null || !ev.id.equals(eventId)) ev = RETIRED.get(eventId);
        if (ev == null) return null;
        VillageEvent.Entry e = ev.entrants.get(who);
        if (e == null) return null;
        VillageEvent.Result r = VillageEvent.apply(e, result, c.lastChance);
        if (r.step() == VillageEvent.Step.IGNORED) return null;
        st.setDirty();
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        Component fmt = formatName(ev.format).copy().withStyle(formatColor(ev.format));
        switch (r.step()) {
            case CONTINUE -> {
                if (p != null) {
                    p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.win", round, e.wins, VillageEvent.ROUNDS).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), false);
                    if (!ev.ended) p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.next", e.wins + 1,
                            Component.literal(PriceService.format(c.prize(ev.format, e.wins))).withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.GRAY), false);
                    p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.4f);
                }
            }
            case CHAMPION -> { /* payout below */ }
            case ELIMINATED -> {
                if (p != null) p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.lose", round, Component.literal(opponent).withStyle(ChatFormatting.WHITE))
                        .withStyle(ChatFormatting.RED), false);
            }
            case RETRY_OFFERED -> {
                if (p != null) {
                    p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.lose", round, Component.literal(opponent).withStyle(ChatFormatting.WHITE))
                            .withStyle(ChatFormatting.RED), false);
                    if (!ev.ended) p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.lose_retry",
                            Component.literal(PriceService.format(c.lastChanceFee(ev.format))).withStyle(ChatFormatting.LIGHT_PURPLE),
                            Component.literal(PriceService.format(c.prize(ev.format, e.wins))).withStyle(ChatFormatting.YELLOW)).withStyle(ChatFormatting.GRAY), false);
                }
            }
            case REPLAY -> {
                if (p != null) p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.draw", round).withStyle(ChatFormatting.YELLOW), false);
            }
            case REFUNDED -> {
                payMoney(server, st, who, r.refund());
                if (r.removeEntry()) ev.entrants.remove(who);
                if (p != null) p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.refund",
                        Component.literal(PriceService.format(r.refund())).withStyle(ChatFormatting.YELLOW), fmt).withStyle(ChatFormatting.GRAY), false);
                if (r.removeEntry()) return r.step();
            }
            default -> { }
        }
        boolean payNow = r.step() == VillageEvent.Step.CHAMPION || r.step() == VillageEvent.Step.ELIMINATED || ev.ended;
        if (payNow && !e.paidOut && !e.inMatch) payout(server, st, ev, who, e, ev.ended && r.step() != VillageEvent.Step.CHAMPION);
        if (ev.ended && ev.entrants.values().stream().noneMatch(x -> x.inMatch)) RETIRED.remove(ev.id);
        return r.step();
    }

    // ------------------------------------------------------------------ payouts

    /** Pays an entrant once (money by wins; champion: cup, box, trophy, progress flag). fromEnd = paid because the event ended. */
    static void payout(MinecraftServer server, VillageEventState st, VillageEvent ev, UUID who, VillageEvent.Entry e, boolean fromEnd) {
        VillageEventsConfig c = VillageEventsConfig.INSTANCE;
        long amount = VillageEvent.settle(e, ev.format, c);
        if (amount < 0) return;
        st.setDirty();
        boolean champ = e.champion();
        if (amount > 0) payMoney(server, st, who, amount);
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        Component fmt = formatName(ev.format).copy().withStyle(formatColor(ev.format), ChatFormatting.BOLD);
        Component shop = shopName(ev.nameKey).copy().withStyle(ChatFormatting.GOLD);
        Component money = Component.literal(PriceService.format(amount)).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD);
        if (champ) {
            st.addCup(who, ev.format);
            ItemStack trophy = trophy(ev, p != null ? p.getName().getString() : "", day(server));
            if (!trophy.isEmpty()) dev.tcgshop.lategame.compete.CompeteHub.give(server, who, trophy);
            String set = c.boxPrize ? boxSet(RandomSource.create(ev.id.hashCode() * 31L + who.hashCode())) : null;
            if (set != null) dev.tcgshop.lategame.compete.CompeteHub.give(server, who, BoosterBox.of(set));
            dev.tcgshop.coins.TcgCoins.giveChampion(server, who, p); // 2.2.1: the Champion's Gold collector coin
            if (p != null) {
                int before = 0;
                try {
                    before = dev.tcgshop.progress.Progress.count(server, who, "vevent:win:");
                } catch (Throwable ignored) {
                    // progress unavailable
                }
                Bridges.mark(p, "vevent:win:" + ev.format);
                try { // 2.3.0 (story phase 3): the partner hears about it (the very first win has its own call)
                    if (before > 0) dev.tcgshop.partners.PartnerReactions.onVillageEvent(p, ev.format, before + 1);
                } catch (Throwable ignored) {
                    // partners unavailable
                }
                p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.champion", fmt, shop).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
                p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.prize", money).withStyle(ChatFormatting.YELLOW), false);
                if (set != null) {
                    CardCatalog.SetInfo info = CardCatalog.set(set);
                    p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.prize_box", Component.literal(info == null ? set : info.name())
                            .withStyle(ChatFormatting.AQUA)).withStyle(ChatFormatting.YELLOW), false);
                } else p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.prize_trophy").withStyle(ChatFormatting.YELLOW), false);
                p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
                p.connection.send(new ClientboundSetTitleTextPacket(Component.translatable("tcgshop.vevent.title.champion").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)));
                p.connection.send(new ClientboundSetSubtitleTextPacket(formatName(ev.format).copy().withStyle(formatColor(ev.format))));
                p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
                celebrate(server, ev, p);
            }
            return;
        }
        if (p == null) return;
        if (fromEnd) p.displayClientMessage(Component.translatable(amount > 0 ? "tcgshop.vevent.msg.ended_payout" : "tcgshop.vevent.msg.ended", fmt, shop, money)
                .withStyle(ChatFormatting.GRAY), false);
        else if (amount > 0) p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.prize", money).withStyle(ChatFormatting.YELLOW), false);
        else p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.no_prize").withStyle(ChatFormatting.GRAY), false);
        if (amount > 0) p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.1f);
    }

    /** Players near the shop hear about a new champion; the keeper cheers. */
    private static void celebrate(MinecraftServer server, VillageEvent ev, ServerPlayer champion) {
        ServerLevel lvl = null;
        for (ServerLevel l : server.getAllLevels()) if (l.dimension().location().toString().equals(ev.dim)) lvl = l;
        if (lvl == null) return;
        BlockPos a = BlockPos.of(ev.anchor);
        int r = Math.max(48, VillageEventsConfig.INSTANCE.announceRadius);
        Component line = Component.translatable("tcgshop.vevent.announce.champion", champion.getDisplayName(), formatName(ev.format).copy().withStyle(formatColor(ev.format)),
                shopName(ev.nameKey).copy().withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.YELLOW);
        for (ServerPlayer p : lvl.players()) if (p != champion && p.distanceToSqr(a.getCenter()) <= (double) r * r) p.displayClientMessage(line, false);
        NpcShopState.Shop s = NpcShopState.get(lvl).byId(ev.shopId);
        if (s != null && s.keeper != null && lvl.getEntity(s.keeper) instanceof ShopkeeperEntity k && k.isAlive()) {
            NpcLines.speak(k, Component.translatable("tcgshop.vevent.keeper.champion." + lvl.random.nextInt(3), champion.getDisplayName()));
        }
    }

    /** Money now when the player is online and the bank works, else it waits for their next join. */
    static void payMoney(MinecraftServer server, VillageEventState st, UUID who, long amount) {
        if (amount <= 0) return;
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        if (p != null && CobbleDollarsBridge.isAvailable() && CobbleDollarsBridge.add(p, amount)) return;
        st.addPending(who, amount);
    }

    private static void onJoin(ServerPlayer p) {
        try {
            VillageEventState st = VillageEventState.get(p.server);
            if (!st.pending.containsKey(p.getUUID()) || !CobbleDollarsBridge.isAvailable()) return;
            long v = st.takePending(p.getUUID());
            if (v <= 0) return;
            if (!CobbleDollarsBridge.add(p, v)) {
                st.addPending(p.getUUID(), v);
                return;
            }
            p.displayClientMessage(Component.translatable("tcgshop.vevent.msg.pending", Component.literal(PriceService.format(v)).withStyle(ChatFormatting.GREEN))
                    .withStyle(ChatFormatting.YELLOW), false);
        } catch (RuntimeException e) {
            TcgShop.LOGGER.warn("[village events] pending payout failed for {}: {}", p.getName().getString(), e.toString());
        }
    }

    /** The Village Cup trophy: the League medal item renamed and engraved (its own tooltip hidden, our lore shown). */
    static ItemStack trophy(VillageEvent ev, String playerName, long day) {
        Item medal = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "league_medal"));
        if (medal == null || medal == net.minecraft.world.item.Items.AIR) return ItemStack.EMPTY;
        ItemStack st = new ItemStack(medal);
        Style plain = Style.EMPTY.withItalic(false);
        st.set(DataComponents.CUSTOM_NAME, Component.translatable("tcgshop.vevent.trophy.name", formatName(ev.format))
                .withStyle(plain.withColor(formatColor(ev.format)).withBold(true)));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.translatable("tcgshop.vevent.trophy.shop", shopName(ev.nameKey)).withStyle(plain.withColor(ChatFormatting.GOLD)));
        MutableComponent who = Component.translatable("tcgshop.vevent.trophy.who", playerName, day + 1);
        lore.add(who.withStyle(plain.withColor(ChatFormatting.GRAY)));
        lore.add(Component.translatable("tcgshop.vevent.trophy.tip").withStyle(plain.withColor(ChatFormatting.DARK_GRAY).withItalic(true)));
        st.set(DataComponents.LORE, new ItemLore(lore));
        st.set(DataComponents.HIDE_ADDITIONAL_TOOLTIP, Unit.INSTANCE);
        st.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        CompoundTag tag = new CompoundTag();
        tag.putString("vevent", ev.format);
        tag.putString("event", ev.id);
        st.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return st;
    }

    /** A random in-print set with a sold booster box (Scarlet & Violet / Mega era first), or null. */
    @Nullable
    static String boxSet(RandomSource r) {
        List<String> modern = new ArrayList<>(), rest = new ArrayList<>();
        for (CardCatalog.SetInfo si : CardCatalog.sets()) {
            if (si.pocket()) continue;
            if (!si.products().contains("booster_box")) continue;
            ("sv".equals(si.series()) || "me".equals(si.series()) ? modern : rest).add(si.id());
        }
        for (List<String> l : List.of(modern, rest)) {
            List<String> pick = new ArrayList<>(l);
            Collections.shuffle(pick, new java.util.Random(r.nextLong()));
            for (String set : pick) if (CardCatalog.isObtainable(set) && BoosterBox.sold(set)) return set;
        }
        return null;
    }

    // ------------------------------------------------------------------ soft links to Progress / Calls (2.2.0 parts)

    /**
     * Progress ({@code dev.tcgshop.progress.Progress.mark}) and Calls ({@code dev.tcgshop.calls.Calls.request}) are other
     * 2.2.0 parts: reached by reflection on our own classes (no Minecraft names involved), resolved once, so this part
     * compiles and runs whatever is present, and a failure never breaks an event.
     */
    static final class Bridges {
        private static Method mark, request;
        private static boolean resolved;

        private static synchronized void resolve() {
            if (resolved) return;
            resolved = true;
            try {
                mark = Class.forName("dev.tcgshop.progress.Progress").getMethod("mark", ServerPlayer.class, String.class);
            } catch (ReflectiveOperationException | LinkageError e) {
                TcgShop.LOGGER.debug("[village events] Progress not present: {}", e.toString());
            }
            try {
                request = Class.forName("dev.tcgshop.calls.Calls").getMethod("request", ServerPlayer.class, String.class, int.class, String[].class);
            } catch (ReflectiveOperationException | LinkageError e) {
                TcgShop.LOGGER.debug("[village events] Calls not present: {}", e.toString());
            }
        }

        static void mark(ServerPlayer p, String flag) {
            resolve();
            if (mark == null) return;
            try {
                mark.invoke(null, p, flag);
            } catch (Throwable t) {
                TcgShop.LOGGER.debug("[village events] Progress.mark({}) failed: {}", flag, t.toString());
            }
        }

        static boolean call(ServerPlayer p, String script, int priority, String... args) {
            resolve();
            if (request == null) return false;
            try {
                return Boolean.TRUE.equals(request.invoke(null, p, script, priority, args));
            } catch (Throwable t) {
                TcgShop.LOGGER.debug("[village events] Calls.request({}) failed: {}", script, t.toString());
                return false;
            }
        }

        /** Selftest: whether the two links resolved (absent parts are fine). */
        static String describe() {
            resolve();
            return "progress=" + (mark != null) + " calls=" + (request != null);
        }
    }
}
