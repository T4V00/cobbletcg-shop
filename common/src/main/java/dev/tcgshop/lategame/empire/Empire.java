package dev.tcgshop.lategame.empire;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.lategame.LateGameConfig;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.phone.PhonePayloads;
import dev.tcgshop.phone.Ranking;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 late game and the phone's «Empire» app (hub of the late-game systems).
 * <p>
 * <b>Late game</b>: the first time a player's Ranking capital (Ranking.refresh, every minute and whenever the Ranking
 * app asks) reaches {@link LateGameConfig#lateGameCapital} (default 100,000,000) the late game starts for that player for
 * good (a later drop in capital does not lock it again): phone notice, chat line, and (announceLateGame) a server-wide
 * message. Saved in {@link EmpireState}.
 * <p>
 * <b>Registry</b>: every late-game system registers an {@link EmpireSystem} here ({@link #register}). The hub lists the
 * enabled ones with their unlock price (config/tcgshop-lategame.json empireUnlockPrices); a system is unlocked once per
 * player by paying that price from the wallet, only during the late game, and the price the player saw must still be
 * the current one (a reloaded config is never charged silently). Unlocked systems get their own panel data and
 * actions (see EmpireSystem). Their {@link EmpireSystem#assetValue} counts in the Ranking capital (Ranking.parts).
 * <p>
 * Network: PhonePayloads.Act a = "empire" (sync), "emp_unlock" (sys, price), "emp_act" (sys + the system's fields);
 * answer PhonePayloads.Apps k = "empire". 1.4.0: a = "emp_sys" (sys) refreshes one open system, answer k = "emp_sys".
 */
public final class Empire {
    private Empire() {}

    private static final List<EmpireSystem> SYSTEMS = new ArrayList<>();
    private static final Map<UUID, Integer> LAST_ASK = new HashMap<>();
    /** 1.4.0 (O, B6): the same cooldown for the single-system request "emp_sys" (its own kind). */
    private static final Map<UUID, Integer> LAST_SYS_ASK = new HashMap<>();
    /** Least ticks between two hub syncs requested by one player. */
    public static final int ASK_COOLDOWN = 10;

    // ---------------------------------------------------------------- registry

    /** Adds a late-game system to the hub (call from LateGame.registerSystems, before the config loads). */
    public static synchronized void register(EmpireSystem s) {
        if (s == null || s.id() == null || !s.id().matches("[a-z0-9_]+")) throw new IllegalArgumentException("bad Empire system id");
        for (EmpireSystem o : SYSTEMS) if (o.id().equals(s.id())) throw new IllegalStateException("Empire system registered twice: " + s.id());
        SYSTEMS.add(s);
        SYSTEMS.sort(Comparator.comparingInt(EmpireSystem::order).thenComparing(EmpireSystem::id));
    }

    /** Every registered system, in hub order. */
    public static List<EmpireSystem> systems() {
        return Collections.unmodifiableList(SYSTEMS);
    }

    @Nullable
    public static EmpireSystem byId(String id) {
        for (EmpireSystem s : SYSTEMS) if (s.id().equals(id)) return s;
        return null;
    }

    public static long unlockPrice(EmpireSystem s) {
        return LateGameConfig.INSTANCE.unlockPrice(s.id(), s.defaultUnlockPrice());
    }

    // ---------------------------------------------------------------- player state

    /** Has this player reached the late game? */
    public static boolean reached(MinecraftServer server, UUID player) {
        EmpireState.Player p = EmpireState.get(server).peek(player);
        return p != null && p.reached;
    }

    public static boolean unlocked(MinecraftServer server, UUID player, String systemId) {
        EmpireState.Player p = EmpireState.get(server).peek(player);
        return p != null && p.unlocked.contains(systemId);
    }

    /** The system's persistent compound for that player (created empty). Call {@link #dirty} after changing it. */
    public static CompoundTag data(MinecraftServer server, UUID player, String systemId) {
        EmpireState.Player p = EmpireState.get(server).of(player);
        if (!p.systems.contains(systemId, net.minecraft.nbt.Tag.TAG_COMPOUND)) p.systems.put(systemId, new CompoundTag());
        return p.systems.getCompound(systemId);
    }

    /**
     * 1.3 C2: runs the action for every player (online or not) who unlocked that system, with the system's persistent
     * compound (created empty). Call {@link #dirty} after changing anything.
     */
    public static void forEachUnlocked(MinecraftServer server, String systemId, java.util.function.BiConsumer<UUID, CompoundTag> action) {
        EmpireState st = EmpireState.get(server);
        for (Map.Entry<UUID, EmpireState.Player> e : new ArrayList<>(st.players().entrySet())) {
            EmpireState.Player p = e.getValue();
            if (!p.unlocked.contains(systemId)) continue;
            if (!p.systems.contains(systemId, net.minecraft.nbt.Tag.TAG_COMPOUND)) p.systems.put(systemId, new CompoundTag());
            action.accept(e.getKey(), p.systems.getCompound(systemId));
        }
    }

    /** 1.3 (C5): every player (online or not) who reached the late game, with whether they unlocked that system. */
    public static void forEachReached(MinecraftServer server, String systemId, java.util.function.BiConsumer<UUID, Boolean> action) {
        EmpireState st = EmpireState.get(server);
        for (Map.Entry<UUID, EmpireState.Player> e : new ArrayList<>(st.players().entrySet()))
            if (e.getValue().reached) action.accept(e.getKey(), e.getValue().unlocked.contains(systemId));
    }

    /** 1.3 C2: the system's compound for that player if it exists (read-only use; null = never written). */
    @Nullable
    public static CompoundTag peekData(MinecraftServer server, UUID player, String systemId) {
        EmpireState.Player p = EmpireState.get(server).peek(player);
        return p == null || !p.systems.contains(systemId, net.minecraft.nbt.Tag.TAG_COMPOUND) ? null : p.systems.getCompound(systemId);
    }

    public static void dirty(MinecraftServer server) {
        EmpireState.get(server).setDirty();
    }

    /** Ranking capital added by the player's unlocked systems (Ranking.parts). */
    public static long assetValue(MinecraftServer server, UUID player) {
        EmpireState.Player p = EmpireState.get(server).peek(player);
        if (p == null || p.unlocked.isEmpty()) return 0;
        long v = 0;
        for (EmpireSystem s : SYSTEMS) {
            if (!p.unlocked.contains(s.id())) continue;
            long a = Math.max(0, s.assetValue(server, player));
            v = a > Long.MAX_VALUE - v ? Long.MAX_VALUE : v + a;
        }
        return v;
    }

    // ---------------------------------------------------------------- late-game stage

    /** Ranking.refresh hook: starts the late game the first time the capital reaches the threshold. */
    public static void onCapital(ServerPlayer sp, long capital) {
        MinecraftServer server = sp.getServer();
        if (server == null) return;
        for (EmpireSystem s : SYSTEMS) { // 1.3 C2: systems that watch the capital (milestones...)
            try {
                s.onCapital(sp, capital);
            } catch (Exception e) {
                TcgShop.LOGGER.error("[empire] onCapital of {} failed", s.id(), e);
            }
        }
        if (capital < LateGameConfig.INSTANCE.lateGameCapital) return;
        EmpireState st = EmpireState.get(server);
        EmpireState.Player p = st.of(sp.getUUID());
        if (p.reached) return;
        p.reached = true;
        p.reachedDay = PhoneMessages.day(server);
        p.reachedCapital = capital;
        st.setDirty();
        String cap = PriceService.format(LateGameConfig.INSTANCE.lateGameCapital);
        PhoneApps.notice(sp, "success", "tcgshop.empire.notice.title", "tcgshop.empire.notice.reached", cap);
        sp.displayClientMessage(Component.translatable("tcgshop.empire.reached", cap).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        sp.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 0.9f);
        if (LateGameConfig.INSTANCE.announceLateGame)
            server.getPlayerList().broadcastSystemMessage(Component.translatable("tcgshop.empire.announce", sp.getDisplayName(), cap)
                    .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        TcgShop.LOGGER.info("[empire] {} reached the late game ({} capital)", sp.getGameProfile().getName(), capital);
        send(sp);
    }

    // ---------------------------------------------------------------- network

    private static boolean hasPhone(ServerPlayer p) {
        return p.getInventory().contains(st -> st.is(TcgItems.TCG_PHONE));
    }

    /** Client actions (PhoneApps.handle forwards "empire" and "emp_*"). */
    public static void handle(ServerPlayer p, CompoundTag d) {
        if (!hasPhone(p)) return;
        switch (d.getString("a")) {
            case "empire" -> {
                int now = p.getServer().getTickCount();
                Integer last = LAST_ASK.get(p.getUUID());
                if (last != null && now >= last && now - last < ASK_COOLDOWN) return;
                LAST_ASK.put(p.getUUID(), now);
                send(p);
            }
            case "emp_sys" -> { // 1.4.0 (O, B6): an open system panel refreshes only its own entry
                int now = p.getServer().getTickCount();
                Integer last = LAST_SYS_ASK.get(p.getUUID());
                if (last != null && now >= last && now - last < ASK_COOLDOWN) return;
                LAST_SYS_ASK.put(p.getUUID(), now);
                sendSystem(p, d.getString("sys"));
            }
            case "emp_unlock" -> unlock(p, d.getString("sys"), d.getLong("price"));
            case "emp_act" -> {
                EmpireSystem s = byId(d.getString("sys"));
                if (s == null || !unlocked(p.getServer(), p.getUUID(), s.id())) return;
                s.handle(p, d);
            }
            default -> {}
        }
    }

    /** Pays and unlocks a system for the player (late game only; seenPrice must be the current price). */
    static void unlock(ServerPlayer p, String id, long seenPrice) {
        MinecraftServer server = p.getServer();
        EmpireSystem s = byId(id);
        if (s == null || !s.enabled()) { send(p); return; }
        if (!reached(server, p.getUUID())) {
            PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.locked", PriceService.format(LateGameConfig.INSTANCE.lateGameCapital));
            return;
        }
        if (unlocked(server, p.getUUID(), id)) { send(p); return; }
        long price = unlockPrice(s);
        if (price != seenPrice) {
            PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
            send(p);
            return;
        }
        if (price > 0) {
            if (!CobbleDollarsBridge.isAvailable()) {
                PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.shop.no_cobbledollars");
                return;
            }
            if (!CobbleDollarsBridge.tryCharge(p, price)) {
                PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.money", PriceService.format(price));
                return;
            }
            dev.tcgshop.shop.ShopZones.get(p.serverLevel()).addCost(p.getUUID(), price);
        }
        EmpireState st = EmpireState.get(server);
        st.of(p.getUUID()).unlocked.add(id);
        st.setDirty();
        try {
            s.onUnlock(p);
        } catch (Exception e) {
            TcgShop.LOGGER.error("[empire] onUnlock of {} failed", id, e);
        }
        PhoneApps.notice(p, "success", "tcgshop.empire.title", "tcgshop.empire.unlocked", PhoneApps.KEY_ARG + "tcgshop.empire.sys." + id + ".name",
                PriceService.format(price));
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.2f);
        TcgShop.LOGGER.info("[empire] {} unlocked {} for {}", p.getGameProfile().getName(), id, price);
        send(p);
    }

    /** Hub sync: stage, capital progress and every enabled (or already unlocked) system with its price and panel data. */
    public static void send(ServerPlayer p) {
        if (!Net.INSTANCE.canSend(p, PhonePayloads.Apps.ID)) return;
        MinecraftServer server = p.getServer();
        EmpireState.Player st = EmpireState.get(server).peek(p.getUUID());
        CompoundTag d = new CompoundTag();
        d.putString("k", "empire");
        header(p, st, d);
        ListTag l = new ListTag();
        for (EmpireSystem s : SYSTEMS) {
            CompoundTag c = entry(p, st, s);
            if (c != null) l.add(c);
        }
        d.put("systems", l);
        Net.INSTANCE.send(p, new PhonePayloads.Apps(d));
    }

    /** The hub fields of the sync (stage, capital progress, wallet). */
    private static void header(ServerPlayer p, @Nullable EmpireState.Player st, CompoundTag d) {
        MinecraftServer server = p.getServer();
        boolean reached = st != null && st.reached;
        d.putBoolean("reached", reached);
        if (reached) d.putLong("reachedDay", st.reachedDay);
        d.putLong("day", PhoneMessages.day(server));
        d.putLong("capital", Ranking.lastCapital(server, p.getUUID()));
        d.putLong("threshold", LateGameConfig.INSTANCE.lateGameCapital);
        d.putLong("wallet", CobbleDollarsBridge.isAvailable() ? Math.max(0, CobbleDollarsBridge.getBalance(p)) : -1);
    }

    /** One system's entry of the hub sync, or null when it is not listed (disabled and not unlocked). */
    @Nullable
    private static CompoundTag entry(ServerPlayer p, @Nullable EmpireState.Player st, EmpireSystem s) {
        boolean un = st != null && st.unlocked.contains(s.id());
        if (!s.enabled() && !un) return null;
        CompoundTag c = new CompoundTag();
        c.putString("id", s.id());
        c.putString("icon", s.icon());
        c.putLong("price", unlockPrice(s));
        c.putBoolean("unlocked", un);
        c.putBoolean("enabled", s.enabled());
        if (un) {
            CompoundTag data = new CompoundTag();
            try {
                s.writeSync(p, data);
            } catch (Exception e) {
                TcgShop.LOGGER.error("[empire] writeSync of {} failed", s.id(), e);
            }
            c.put("data", data);
        }
        return c;
    }

    /**
     * 1.4.0 (O, B6): answer to "emp_sys": the hub fields plus only that system's entry (the same tag {@link #send}
     * builds for it), PhonePayloads.Apps k = "emp_sys". No "entry" = the system is not listed any more. The client
     * replaces that one entry of its last hub sync (EmpireClient.acceptSystem).
     */
    public static void sendSystem(ServerPlayer p, String id) {
        if (!Net.INSTANCE.canSend(p, PhonePayloads.Apps.ID)) return;
        EmpireState.Player st = EmpireState.get(p.getServer()).peek(p.getUUID());
        CompoundTag d = new CompoundTag();
        d.putString("k", "emp_sys");
        d.putString("sys", id);
        header(p, st, d);
        EmpireSystem s = byId(id);
        CompoundTag c = s == null ? null : entry(p, st, s);
        if (c != null) d.put("entry", c);
        Net.INSTANCE.send(p, new PhonePayloads.Apps(d));
    }

    public static void registerEvents() {
        PlayerEvents.LEAVE.register(p -> { LAST_ASK.remove(p.getUUID()); LAST_SYS_ASK.remove(p.getUUID()); });
        ServerEvents.STOPPED.register(s -> { LAST_ASK.clear(); LAST_SYS_ASK.clear(); });
    }
}
