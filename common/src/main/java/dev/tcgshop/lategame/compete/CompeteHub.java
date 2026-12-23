package dev.tcgshop.lategame.compete;

import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.events.VisitorSpec;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.arena.CobbledomeArena;
import dev.tcgshop.lategame.celebrity.Celebrities;
import dev.tcgshop.lategame.convention.Conventions;
import dev.tcgshop.lategame.gangwar.GangWars;
import dev.tcgshop.lategame.league.OfficialLeagues;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.lategame.rivalry.DonRivalry;
import dev.tcgshop.lategame.sponsor.SponsoredPvp;
import dev.tcgshop.lategame.worlds.WorldChampionship;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.phone.Ranking;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.ptcg.PtcgDuels;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.shop.ShopZones;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C5) "events and competition": the hooks the shop and duel code call (ShopLife arrivals / whales / thieves /
 * reputation, CustomerEntity thief escapes and catches, PtcgDuels match ends) and the helpers shared by the systems of
 * this block (lategame.convention, league, sponsor, arena, worlds, celebrity, rivalry, gangwar): payouts that wait for
 * offline players, items handed over on the next join, the visitor waves and the AI matches played from the phone
 * ({@link AiMatch}). Every hook returns the neutral value (1 / 0) for a shop or player with nothing running, so a world
 * without these systems plays exactly as before.
 */
public final class CompeteHub {
    private CompeteHub() {}

    @Nullable private static MinecraftServer server;

    public static void register() {
        ServerEvents.STARTED.register(s -> server = s);
        ServerEvents.STOPPED.register(s -> { server = null; AiMatch.clear(); });
        ServerEvents.TICK_END.register(s -> {
            if (s.getTickCount() % 60 == 31) waves(s);
            if (s.getTickCount() % 200 == 113) process(s);
        });
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> deliver(p)));
        PtcgDuels.addListener(e -> {
            OfficialLeagues.onMatch(e);
            SponsoredPvp.onMatch(e);
        });
    }

    @Nullable
    public static MinecraftServer server() {
        return server;
    }

    /** Overworld game time (the clock of every duration of these systems). */
    public static long now(MinecraftServer s) {
        return ShopPeak.now(s);
    }

    /** Ranking capital of the player as last computed (the scale of the capital-based prices). */
    public static long capital(MinecraftServer s, UUID player) {
        return Math.max(0, Ranking.lastCapital(s, player));
    }

    /** max(base, capital x rate): prices that grow with the empire. */
    public static long scaled(MinecraftServer s, UUID player, long base, double rate) {
        return Math.max(base, EmpireKit.mul(capital(s, player), rate));
    }

    // ---------------------------------------------------------------- hooks (shop code)

    /** Customer arrival multiplier of a shop: convention, celebrity visit, price war (Don Cobbledome) and your ad blitz. */
    public static double arrivalMult(ServerLevel world, ShopZones.Zone z) {
        MinecraftServer s = world.getServer();
        double m = DonRivalry.arrivalMult(s, z);
        CompeteState.ZoneCompete zc = CompeteState.get(s).peek(z.id);
        if (zc == null) return m;
        return m * Conventions.arrivalMult(s, zc) * Celebrities.arrivalMult(s, zc);
    }

    /** Whale weight multiplier of a shop (celebrity visit). */
    public static double whaleMult(@Nullable MinecraftServer s, @Nullable ShopZones.Zone z) {
        if (s == null || z == null) return 1;
        CompeteState.ZoneCompete zc = CompeteState.get(s).peek(z.id);
        return zc == null ? 1 : Celebrities.whaleMult(s, zc);
    }

    /** Thief weight multiplier of a shop (the gang of gang wars). */
    public static double thiefMult(@Nullable MinecraftServer s, @Nullable ShopZones.Zone z) {
        if (s == null || z == null) return 1;
        return GangWars.thiefMult(s, z.owner);
    }

    /** Reputation factors of a shop: puts them into factors and returns their sum. */
    public static int repFactors(ServerLevel world, ShopZones.Zone z, Map<String, Integer> factors) {
        MinecraftServer s = world.getServer();
        int sum = 0;
        sum += put(factors, "league", OfficialLeagues.repBonus(s, z.owner));
        sum += put(factors, "sponsor", SponsoredPvp.repBonus(s, z.owner));
        sum += put(factors, "arena", CobbledomeArena.repBonus(s, z.owner));
        sum += put(factors, "worlds", WorldChampionship.repBonus(s, z.owner));
        sum += put(factors, "rivalry", DonRivalry.repBonus(s, z.owner));
        CompeteState.ZoneCompete zc = CompeteState.get(s).peek(z.id);
        if (zc != null) sum += put(factors, "celebrity", Celebrities.repBonus(s, zc));
        return sum;
    }

    private static int put(Map<String, Integer> f, String k, int v) {
        if (v != 0) f.put(k, v);
        return v;
    }

    /** A thief escaped from that shop with goods worth value (market, minus what the theft insurance already covered). */
    public static void onThiefEscaped(ServerLevel world, ShopZones.Zone z, long value) {
        GangWars.onEscape(world.getServer(), z.owner, value);
    }

    /** A thief was caught in that shop. */
    public static void onThiefCaught(ServerLevel world, ShopZones.Zone z) {
        GangWars.onCaught(world.getServer(), z.owner);
    }

    // ---------------------------------------------------------------- payouts and deliveries

    /** Turns "@@key" arguments (PhoneApps.KEY_ARG) into translatable components for a stored phone message. */
    static Object[] msgArgs(Object... args) {
        Object[] o = new Object[args.length];
        for (int i = 0; i < args.length; i++)
            o[i] = args[i] instanceof String s && s.startsWith(PhoneApps.KEY_ARG) ? Component.translatable(s.substring(PhoneApps.KEY_ARG.length())) : args[i];
        return o;
    }

    /**
     * Pays amount to the player and tells them (bodyKey with args): online = into the wallet and a phone notice;
     * offline (or no wallet right now) = it waits and is paid when they join, with a message in the phone inbox.
     */
    public static void payout(MinecraftServer s, UUID player, long amount, String titleKey, String bodyKey, Object... args) {
        ServerPlayer p = s.getPlayerList().getPlayer(player);
        if (amount > 0 && (p == null || !CobbleDollarsBridge.isAvailable() || !CobbleDollarsBridge.add(p, amount))) {
            CompeteState st = CompeteState.get(s);
            st.till.merge(player, amount, EmpireKit::sat);
            st.setDirty();
            EmpireKit.message(s, player, Component.translatable(bodyKey, msgArgs(args)));
            if (p != null) PhoneApps.noticeCat(p, "events", "info", titleKey, "tcgshop.compete.held", PriceService.format(amount));
            return;
        }
        if (p != null) PhoneApps.noticeCat(p, "events", amount > 0 ? "success" : "info", titleKey, bodyKey, args);
        else EmpireKit.message(s, player, Component.translatable(bodyKey, msgArgs(args)));
    }

    /** Tells the player (phone notice when online, inbox message otherwise). 2.0.0: category "events" (notification filter). */
    public static void tell(MinecraftServer s, UUID player, String kind, String titleKey, String bodyKey, Object... args) {
        ServerPlayer p = s.getPlayerList().getPlayer(player);
        if (p != null) PhoneApps.noticeCat(p, "events", kind, titleKey, bodyKey, args);
        else EmpireKit.message(s, player, Component.translatable(bodyKey, msgArgs(args)));
    }

    /** Hands an item to the player (into the inventory, or waiting for the next join while offline). */
    public static void give(MinecraftServer s, UUID player, ItemStack stack) {
        if (stack.isEmpty()) return;
        ServerPlayer p = s.getPlayerList().getPlayer(player);
        if (p != null) {
            p.getInventory().placeItemBackInInventory(stack.copy());
            return;
        }
        CompeteState st = CompeteState.get(s);
        st.items.computeIfAbsent(player, k -> new ArrayList<>()).add(stack.copy());
        st.setDirty();
    }

    /** On join: pays the money and hands over the items that waited. */
    static void deliver(ServerPlayer p) {
        CompeteState st = CompeteState.get(p.server);
        Long t = st.till.get(p.getUUID());
        if (t != null && t > 0 && CobbleDollarsBridge.isAvailable() && CobbleDollarsBridge.add(p, t)) {
            st.till.remove(p.getUUID());
            st.setDirty();
            PhoneApps.noticeCat(p, "events", "success", "tcgshop.empire.title", "tcgshop.compete.till_paid", PriceService.format(t));
        }
        List<ItemStack> l = st.items.remove(p.getUUID());
        if (l != null) {
            for (ItemStack i : l) p.getInventory().placeItemBackInInventory(i);
            st.setDirty();
        }
    }

    /** Money waiting for that player (shown in the panels). */
    public static long waiting(MinecraftServer s, UUID player) {
        Long t = CompeteState.get(s).till.get(player);
        return t == null ? 0 : t;
    }

    // ---------------------------------------------------------------- visitor waves (every 3 s)

    /** Is the shop open and run right now (owner / partner within 96 blocks, or the general manager)? */
    @Nullable
    public static ServerLevel running(MinecraftServer s, UUID zoneId) {
        ShopZones.Zone z = ShopPeak.find(s, zoneId);
        if (z == null || z.closed) return null;
        ServerLevel w = ShopPeak.levelOf(s, z);
        if (w == null) return null;
        if (ShopZones.presentManager(w, z, 96) == null && !dev.tcgshop.lategame.staff.StaffHub.managerRuns(w, z)) return null;
        return w;
    }

    /** An event visitor (shown with titleKey above the head). */
    public static VisitorSpec visitor(CustomerEntity.Type type, String titleKey, String lines, int linesCount, int browses, int purchases, double buyMult, double priceCap,
                                      double patience) {
        VisitorSpec v = new VisitorSpec();
        v.type = type;
        v.titleKey = titleKey;
        v.lines = lines;
        v.linesCount = linesCount;
        v.browses = browses;
        v.purchases = purchases;
        v.buyMult = buyMult;
        v.priceCap = priceCap;
        v.patienceMult = patience;
        v.moodStart = 1;
        return v;
    }

    private static void waves(MinecraftServer s) {
        CompeteState st = CompeteState.get(s);
        if (st.zones.isEmpty()) return;
        long now = now(s);
        for (Map.Entry<UUID, CompeteState.ZoneCompete> e : new ArrayList<>(st.zones.entrySet())) {
            CompeteState.ZoneCompete zc = e.getValue();
            boolean conv = zc.conv >= 0 && zc.convUntil > now && zc.convLeft > 0;
            boolean celeb = zc.celeb >= 0 && zc.celebUntil > now && (!zc.celebIn || zc.celebLeft > 0);
            if (!conv && !celeb && zc.stealLeft <= 0) continue;
            ServerLevel w = running(s, e.getKey());
            if (w == null) continue;
            ShopZones.Zone z = ShopPeak.find(s, e.getKey());
            if (z == null) continue;
            try {
                if (conv && Conventions.wave(w, z, zc, now)) st.setDirty();
                if (celeb && Celebrities.wave(w, z, zc, now)) st.setDirty();
                if (zc.stealLeft > 0 && ShopLife.forceSpawnCustomer(w, z, w.random.nextDouble() < 0.15 ? "WHALE" : "REGULAR")) {
                    zc.stealLeft--;
                    st.setDirty();
                }
            } catch (Exception ex) {
                TcgShop.LOGGER.error("[compete] wave at {} failed", e.getKey(), ex);
            }
        }
    }

    // ---------------------------------------------------------------- periodic processing (every 10 s)

    private static void process(MinecraftServer s) {
        Runnable[] steps = {
                () -> Conventions.process(s),
                () -> Celebrities.process(s),
                () -> CobbledomeArena.process(s),
                () -> OfficialLeagues.process(s),
                () -> SponsoredPvp.process(s),
                () -> WorldChampionship.process(s),
                () -> DonRivalry.process(s),
                () -> GangWars.process(s),
        };
        for (Runnable r : steps) {
            try {
                r.run();
            } catch (Exception ex) {
                TcgShop.LOGGER.error("[compete] periodic processing failed", ex);
            }
        }
        CompeteState.get(s).prune(now(s));
    }

    // ---------------------------------------------------------------- AI matches played from the phone

    /**
     * A friendly match against a named AI duelist started from an Empire panel (convention tournament, arena show,
     * world championship round). Played at a free play table within 12 blocks when there is one, otherwise on the phone
     * duel screen; nothing is paid by the duel code (the system pays). One at a time per player.
     */
    public static final class AiMatch {
        private AiMatch() {}

        private static final Set<UUID> PLAYING = new HashSet<>();

        /** Result: 1 = the player won, 0 = lost (conceding and leaving included), -1 = no result (draw, aborted or never started). */
        public interface Result { void accept(UUID player, int result); }

        public static boolean playing(UUID player) {
            return PLAYING.contains(player);
        }

        static void clear() {
            PLAYING.clear();
        }

        /** false = it could not start (the player was told why). */
        public static boolean start(ServerPlayer p, String npcName, int level, Result result) {
            if (PLAYING.contains(p.getUUID()) || PtcgDuels.busy(p.getUUID())) {
                PhoneApps.noticeCat(p, "events", "error", "tcgshop.empire.title", "tcgshop.compete.err.busy");
                return false;
            }
            BlockPos table = PtcgDuels.freeTableNear(p, 12);
            UUID who = p.getUUID();
            boolean ok = PtcgDuels.startTournamentAi(p, table, npcName, Math.max(0, Math.min(3, level)), (u, outcome) -> {
                PLAYING.remove(who);
                result.accept(who, outcome == 1 ? 1 : outcome == 0 ? 0 : -1);
            });
            if (ok) PLAYING.add(who);
            return ok;
        }
    }
}
