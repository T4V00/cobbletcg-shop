package dev.tcgshop.cobblemon;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.masterball.api.platform.Net;
import dev.tcgshop.TcgShop;
import dev.tcgshop.collection.Titles;
import dev.tcgshop.compat.Cobblemon18Items;
import dev.tcgshop.compat.CobblemonMonInfo;
import dev.tcgshop.compat.CobblemonParty;
import dev.tcgshop.compat.CobblemonSpawn;
import dev.tcgshop.entity.CardPools;
import dev.tcgshop.entity.MonTraderEntity;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.trade.TradeMeter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): the Pokémon trader (mon_trader NPC). It visits the shop of an online player every
 * traderIntervalMinutes for traderStayMinutes and offers a FAIR set of cards (TradeMeter verdict FAIR on market values)
 * for one party Pokémon, valued from level, IVs, shiny and legendary. Exploit safety: the offer lives on the server
 * (the client only names the Pokémon), it is re-checked at accept time on the server thread (trader alive and near,
 * daily cap, Pokémon still in the party and tradeable, value not lower), and the cards are given only after
 * CobblemonParty.remove succeeded, in the same tick; the session is consumed first and every trade is logged.
 * Also: the species -> card index used by StarterPromo and CardLures.
 */
public final class MonTrades {
    private MonTrades() {}

    private static final long SESSION_TICKS = 20 * 60 * 5;
    private static final double MAX_DIST_SQ = 8 * 8;

    record Offer(long value, List<ResourceLocation> cards, long total) {}

    private record Session(UUID trader, long until, Map<UUID, Offer> offers) {}

    private record Live(UUID zone, long until) {}

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    /**
     * 2.0.0: the offers made to a player by one trader stay fixed for the whole visit (until the trader leaves, at most
     * {@link #OFFERS_KEEP_TICKS}): re-opening, closing or relogging never rerolls them (no fishing for the top of the
     * fair band or for wanted cards). Player -> (trader, until, offers by Pokémon UUID).
     */
    private static final Map<UUID, Session> OFFER_CACHE = new HashMap<>();
    private static final long OFFERS_KEEP_TICKS = 24_000L;
    /** Live traders: entity uuid -> shop and expiry (server tick count). */
    private static final Map<UUID, Live> LIVE = new LinkedHashMap<>();
    private static long nextVisit = -1;

    // ------------------------------------------------------------------ valuation (pure)

    /** Market value (CD) of a Pokémon for the trader. */
    public static long value(int level, int ivTotal, boolean shiny, boolean legendary) {
        MonConfig c = MonConfig.INSTANCE;
        return valueWith(c.traderBaseValue, c.traderShinyMult, c.traderLegendaryMult, level, ivTotal, shiny, legendary);
    }

    public static long valueWith(long base, double shinyMult, double legendaryMult, int level, int ivTotal, boolean shiny, boolean legendary) {
        double v = base * (1 + Math.max(1, Math.min(100, level)) / 25.0) * (1 + Math.max(0, Math.min(186, ivTotal)) / 186.0);
        if (shiny) v *= shinyMult;
        if (legendary) v *= legendaryMult;
        return Math.max(1, Math.round(Math.min(1e15, v)));
    }

    /**
     * Picks up to max cards (indices into prices) whose sum is FAIR for value (TradeMeter, give = value, get = sum), or an
     * empty list when none was found. Pure (selftest).
     */
    public static List<Integer> pickFair(long value, long[] prices, int max) {
        if (value <= 0 || prices == null || prices.length == 0) return List.of();
        long low = (long) Math.ceil(value / TradeMeter.FAIR_HIGH);
        List<Integer> picks = TradeMeter.autoFill(prices, new boolean[prices.length], low, max);
        long sum = 0;
        for (int i : picks) sum += prices[i];
        if (picks.isEmpty() || picks.size() > max || TradeMeter.verdict(value, sum, 0) != TradeMeter.Verdict.FAIR) return List.of();
        return picks;
    }

    // ------------------------------------------------------------------ species -> cards index

    private static volatile Map<String, List<Item>> bySpecies;

    /** Card items of that species (normalized key), registry order; empty when unknown. */
    public static List<Item> cardsOf(String species) {
        Map<String, List<Item>> m = bySpecies;
        if (m == null) {
            m = new HashMap<>();
            for (Item it : CardPools.cards()) {
                String sp = Titles.speciesOf(new ItemStack(it));
                if (sp != null) m.computeIfAbsent(MonProgress.norm(sp), k -> new ArrayList<>()).add(it);
            }
            bySpecies = m;
        }
        List<Item> l = m.get(MonProgress.norm(species));
        return l == null ? List.of() : l;
    }

    /** After a data reload (the species table may change). */
    static void clearIndex() { bySpecies = null; }

    static long price(Item it) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(it);
        return PriceService.priceCd(id, Rarity.of(id));
    }

    // ------------------------------------------------------------------ visits

    static void tick(MinecraftServer s) {
        if (s.getTickCount() % 100 != 23) return;
        long now = s.getTickCount();
        // expire live traders (their entity checks isLive itself every 5 s)
        LIVE.entrySet().removeIf(e -> e.getValue().until() <= now && !dev.tcgshop.entity.NpcAttention.talking(e.getKey())); // 2.4.0: a visit never ends mid-conversation
        SESSIONS.entrySet().removeIf(e -> e.getValue().until() <= now && !dev.tcgshop.entity.NpcAttention.talking(e.getValue().trader()));
        OFFER_CACHE.entrySet().removeIf(e -> e.getValue().until() <= now || !LIVE.containsKey(e.getValue().trader())); // 2.0.0
        MonConfig c = MonConfig.INSTANCE;
        if (!c.traderEnabled || !CobblemonSpawn.available() || c.traderMaxAlive <= 0) return;
        long interval = c.traderIntervalMinutes * 1200L;
        if (nextVisit < 0) nextVisit = now + interval / 2;
        if (now < nextVisit) return;
        nextVisit = now + interval;
        if (LIVE.size() >= c.traderMaxAlive) return;
        visit(s, c);
    }

    /** One visit: a random online player's loaded active shop without a trader gets one at its core. */
    private static void visit(MinecraftServer s, MonConfig c) {
        List<ServerPlayer> online = new ArrayList<>(s.getPlayerList().getPlayers());
        if (online.isEmpty()) return;
        Collections.shuffle(online, new java.util.Random(s.overworld().random.nextLong()));
        for (ServerPlayer p : online) {
            if (CobblemonParty.count(p) < 2) continue; // needs a Pokémon to spare
            ServerLevel w = p.serverLevel();
            for (ShopZones.Zone z : ShopZones.get(w).all()) {
                if (!z.owner.equals(p.getUUID()) || !w.isPositionEntityTicking(z.core) || hasTrader(z.id)) continue;
                if (spawn(w, z, s.getTickCount() + c.traderStayMinutes * 1200L) != null) {
                    p.displayClientMessage(Component.translatable("tcgshop.mon.trader.arrived").withStyle(ChatFormatting.AQUA), false);
                    return;
                }
            }
        }
    }

    private static boolean hasTrader(UUID zone) {
        for (Live l : LIVE.values()) if (l.zone().equals(zone)) return true;
        return false;
    }

    /** Spawns a trader at that shop (also used by the selftest / command). */
    @Nullable
    public static MonTraderEntity spawn(ServerLevel w, ShopZones.Zone z, long until) {
        Vec3 core = new Vec3(z.core.getX() + 0.5, z.core.getY(), z.core.getZ() + 0.5);
        Vec3 at = CobblemonSpawn.freeSpotNear(w, core.add(0, 1, 0), new Vec3(w.random.nextDouble() - 0.5, 0, w.random.nextDouble() - 0.5));
        if (at == null) return null;
        MonTraderEntity e = TcgEntities.MON_TRADER.create(w);
        if (e == null) return null;
        e.moveTo(at.x, at.y, at.z, w.random.nextFloat() * 360f, 0);
        e.setup(w.random.nextInt(64));
        if (!w.addFreshEntity(e)) return null;
        LIVE.put(e.getUUID(), new Live(z.id, until));
        return e;
    }

    public static boolean isLive(UUID trader) { return LIVE.containsKey(trader); }

    /** 2.1.1 (Closing Bell): the shop this trader is visiting, or null. */
    @Nullable
    public static UUID liveZone(UUID trader) {
        Live l = LIVE.get(trader);
        return l == null ? null : l.zone();
    }

    /** 2.1.1 (Closing Bell): the trader was sent away: his visit ends now (open trade windows answer "gone"). */
    public static void endVisit(UUID trader) {
        LIVE.remove(trader);
        OFFER_CACHE.entrySet().removeIf(e -> e.getValue().trader().equals(trader));
    }

    static void clear() {
        LIVE.clear();
        SESSIONS.clear();
        OFFER_CACHE.clear();
        nextVisit = -1;
    }

    static void forget(UUID player) { SESSIONS.remove(player); }

    // ------------------------------------------------------------------ open / accept

    /** Right-click on the trader: builds an offer for every party Pokémon and opens the trade screen. */
    public static void open(ServerPlayer p, MonTraderEntity trader) {
        if (!Net.INSTANCE.canSend(p, MonPayloads.Open.ID)) return;
        MinecraftServer s = p.getServer();
        MonConfig c = MonConfig.INSTANCE;
        if (!c.traderEnabled || !CobblemonSpawn.available()) {
            p.displayClientMessage(Component.translatable("tcgshop.mon.trader.off").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        RandomSource r = p.getRandom();
        Map<UUID, Offer> offers = new HashMap<>();
        // 2.0.0: reuse this visit's offers (same trader) instead of rolling new ones on every right-click
        Session prior = OFFER_CACHE.get(p.getUUID());
        if (prior != null && (!prior.trader().equals(trader.getUUID()) || prior.until() <= s.getTickCount())) prior = null;
        Map<UUID, Offer> kept = prior != null ? prior.offers() : new HashMap<>();
        ListTag mons = new ListTag();
        List<CobblemonMonInfo.Details> party = CobblemonMonInfo.party(p);
        for (CobblemonMonInfo.Details d : party) {
            CompoundTag m = new CompoundTag();
            m.putUUID("id", d.uuid());
            m.putString("species", d.info().species());
            m.putInt("level", d.info().level());
            m.putBoolean("shiny", d.info().shiny());
            long v = value(d.info().level(), d.ivTotal(), d.info().shiny(), d.legendary());
            m.putLong("value", v);
            String why = !d.tradeable() ? "untradeable" : party.size() < 2 ? "last" : "";
            Offer o = null;
            if (why.isEmpty()) {
                Offer old = kept.get(d.uuid());
                // 2.0.0: same Pokémon, same value -> same offer; a changed value (levelled up) gets a new one
                o = old != null && old.value() == v ? old : offer(v, r, c.traderMaxCards);
                if (o != null) kept.put(d.uuid(), o);
            }
            if (why.isEmpty() && o == null) why = "no_offer";
            m.putString("why", why);
            if (o != null) {
                offers.put(d.uuid(), o);
                ListTag cards = new ListTag();
                for (ResourceLocation id : o.cards()) {
                    CompoundTag ct = new CompoundTag();
                    ct.putString("id", id.toString());
                    ct.putLong("p", price(BuiltInRegistries.ITEM.get(id)));
                    cards.add(ct);
                }
                m.put("cards", cards);
                m.putLong("total", o.total());
                m.putString("verdict", TradeMeter.verdict(v, o.total(), 0).key);
            }
            mons.add(m);
        }
        SESSIONS.put(p.getUUID(), new Session(trader.getUUID(), s.getTickCount() + SESSION_TICKS, offers));
        if (prior == null) OFFER_CACHE.put(p.getUUID(), new Session(trader.getUUID(), s.getTickCount() + OFFERS_KEEP_TICKS, kept));
        CompoundTag out = new CompoundTag();
        out.putUUID("trader", trader.getUUID());
        out.putInt("left", left(s, p.getUUID()));
        out.put("mons", mons);
        Net.INSTANCE.send(p, new MonPayloads.Open(out));
    }

    @Nullable
    private static Offer offer(long value, RandomSource r, int max) {
        List<Item> all = CardPools.cards();
        if (all.isEmpty()) return null;
        long high = (long) Math.floor(value / TradeMeter.FAIR_LOW);
        for (int attempt = 0; attempt < 4; attempt++) {
            List<Item> cand = new ArrayList<>();
            List<Long> pr = new ArrayList<>();
            for (int i = 0; i < 600 && cand.size() < 300; i++) {
                Item it = all.get(r.nextInt(all.size()));
                long pc = price(it);
                if (pc <= 0 || pc > high) continue;
                cand.add(it);
                pr.add(pc);
            }
            long[] prices = new long[pr.size()];
            for (int i = 0; i < prices.length; i++) prices[i] = pr.get(i);
            List<Integer> picks = pickFair(value, prices, max);
            if (picks.isEmpty()) continue;
            List<ResourceLocation> ids = new ArrayList<>();
            long total = 0;
            for (int i : picks) {
                ids.add(BuiltInRegistries.ITEM.getKey(cand.get(i)));
                total += prices[i];
            }
            return new Offer(value, List.copyOf(ids), total);
        }
        return null;
    }

    private static int left(MinecraftServer s, UUID p) {
        MonProgress.Player pl = MonProgress.get(s).peek(p);
        long day = PhoneMessages.day(s);
        int used = pl != null && pl.tradeDay == day ? pl.tradesToday : 0;
        return Math.max(0, MonConfig.INSTANCE.traderTradesPerDay - used);
    }

    /** mon_trade_act: {a: "accept", trader, mon} or {a: "close"}. Server thread. */
    static void handle(MonPayloads.Act act, ServerPlayer p) {
        CompoundTag d = act.data();
        String a = d.getString("a");
        if (a.equals("close")) {
            SESSIONS.remove(p.getUUID());
            return;
        }
        if (!a.equals("accept") || !d.hasUUID("trader") || !d.hasUUID("mon")) return;
        String err = accept(p, d.getUUID("trader"), d.getUUID("mon"));
        if (err != null) p.displayClientMessage(Component.translatable("tcgshop.mon.trader.err." + err).withStyle(ChatFormatting.RED), false);
    }

    /** Returns null on success, else the error key suffix. */
    @Nullable
    static String accept(ServerPlayer p, UUID traderId, UUID mon) {
        MinecraftServer s = p.getServer();
        MonConfig c = MonConfig.INSTANCE;
        if (!c.traderEnabled || !CobblemonSpawn.available()) return "off";
        Session ses = SESSIONS.get(p.getUUID());
        if (ses == null || ses.until() <= s.getTickCount() && !dev.tcgshop.entity.NpcAttention.talking(traderId) || !ses.trader().equals(traderId)) return "expired";
        Entity t = p.serverLevel().getEntity(traderId);
        if (!(t instanceof MonTraderEntity) || !t.isAlive() || !isLive(traderId) || t.distanceToSqr(p) > MAX_DIST_SQ) return "gone";
        if (left(s, p.getUUID()) <= 0) return "cap";
        Offer o = ses.offers().get(mon);
        if (o == null) return "expired";
        CobblemonMonInfo.Details det = CobblemonMonInfo.details(p, mon);
        if (det == null) return "no_mon";
        if (!det.tradeable()) return "untradeable";
        if (value(det.info().level(), det.ivTotal(), det.info().shiny(), det.legendary()) < Math.round(o.value() * 0.9)) return "expired";
        List<ItemStack> give = new ArrayList<>();
        for (ResourceLocation id : o.cards()) {
            Item it = BuiltInRegistries.ITEM.get(id);
            if (!CardInfo.isCard(id) || it == null) return "expired";
            give.add(new ItemStack(it));
        }
        // consume the session BEFORE anything moves: a second packet can never trade twice
        SESSIONS.remove(p.getUUID());
        if (!CobblemonParty.remove(p, mon)) return "remove";
        // same tick: the Pokémon is gone, the cards are given
        for (ItemStack st : give) p.getInventory().placeItemBackInInventory(st);
        ItemStack prize = ItemStack.EMPTY;
        if (Cobblemon18Items.available() && p.getRandom().nextDouble() < c.traderPrizeChance) {
            List<ItemStack> pz = Cobblemon18Items.prizePool(p.getRandom(), 1);
            if (!pz.isEmpty()) {
                prize = pz.get(0);
                p.getInventory().placeItemBackInInventory(prize.copy());
            }
        }
        MonProgress mp = MonProgress.get(s);
        MonProgress.Player pl = mp.of(p.getUUID());
        long day = PhoneMessages.day(s);
        if (pl.tradeDay != day) {
            pl.tradeDay = day;
            pl.tradesToday = 0;
        }
        pl.tradesToday++;
        mp.setDirty();
        TcgShop.LOGGER.info("[mon_trade] {} traded {} (lv {}, shiny {}, value {}) for {} card(s) worth {}{}", p.getGameProfile().getName(),
                det.info().species(), det.info().level(), det.info().shiny(), o.value(), give.size(), o.total(),
                prize.isEmpty() ? "" : " + " + BuiltInRegistries.ITEM.getKey(prize.getItem()));
        p.displayClientMessage(Component.translatable("tcgshop.mon.trader.done", give.size(),
                Component.literal(PriceService.format(o.total())).withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.GREEN), false);
        if (!prize.isEmpty()) p.displayClientMessage(Component.translatable("tcgshop.mon.trader.prize", prize.getHoverName()).withStyle(ChatFormatting.AQUA), false);
        p.level().playSound(null, p.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8f, 1.1f);
        CompoundTag done = new CompoundTag();
        done.putBoolean("done", true);
        Net.INSTANCE.send(p, new MonPayloads.Open(done));
        return null;
    }

    /** For the selftest: how many traders are tracked. */
    static int liveCount() { return LIVE.size(); }
}
