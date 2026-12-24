package dev.tcgshop.lategame.auction;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.grading.GradingService;
import dev.tcgshop.lategame.CollectorsConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C3 item 6) Grail auction house: one auction house for the whole server (AuctionState).
 * <p>
 * <b>Catalogue</b>: every auctionWeekDays in-game days (game time, so only while the server runs) a new catalogue of
 * auctionLots lots is drawn from the auctionPool most valuable cards (standard print, today's market): auctionGradedShare
 * of them as CobbleGrade 10 slabs (fresh certificate), the rest raw. Their ends are spread evenly over the week. A
 * catalogue is only drawn while at least one player has the system unlocked.
 * <p>
 * <b>Bidding</b>: opening bid = market x auctionStartShare; every new bid is at least the current one x (1 +
 * auctionIncrement), rounded up to two significant figures. A player's bid holds bid x (1 + auctionPremium) of their
 * wallet; when outbid, that hold is owed back (paid as soon as they are online). Every lot has auctionNpcMin..Max NPC
 * billionaires with a secret highest bid (market x auctionNpcValueMin..Max). In the last auctionLiveTicks of a lot it is
 * LIVE: every second, with auctionLiveChance, one NPC who is not leading and can still pay raises the bid (sometimes by
 * more than the minimum); before that they only look every auctionIdleTicks. A player bid in the last
 * auctionExtendTicks pushes the end back to now + auctionExtendTicks.
 * <p>
 * <b>End</b>: the leader wins. A player gets the card (inventory, or kept until they are online), a phone message and
 * (announceAuctions) a server announcement; their hold is the price paid. An NPC win or a lot without bids just goes to
 * the results.
 * <p>
 * Panel: "bid" (lid, amount = the bid the player confirmed; refused when it is no longer enough).
 */
public final class GrailAuctions implements EmpireSystem {
    public static final String ID = "auctions";
    /** Original fictional NPC billionaires. */
    static final String[] NPCS = {"Cornelius Gildcrest", "Victoria Holloway-Mint", "Baron Ferdinand Foil", "Lady Opaline Graves",
            "Augustus Sleeve", "Countess Seraphina Slab", "Maximilian Packard", "Dame Beatrix Topload", "Rupert Vanderhollow",
            "Isadora Mintworth", "Ezekiel Goldbinder", "Octavia Sterling-Rare", "Sir Percival Holocrest", "Madame Celeste Prism",
            "Lord Bartholomew Gem", "Wilhelmina Vaultmore"};
    private static final int MAX_HISTORY = 8, MAX_RESULTS = 12;

    private static CollectorsConfig c() {
        return CollectorsConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 30; }
    @Override public long defaultUnlockPrice() { return 500_000_000L; }
    @Override public String icon() { return "minecraft:bell"; }
    @Override public boolean enabled() { return c().auctionsEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(s -> { if (s.getTickCount() % 20 == 11) tick(s); });
    }

    static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    // ---------------------------------------------------------------- money helpers

    /** v rounded UP to two significant figures (12,345 -> 13,000). */
    static long niceUp(long v) {
        if (v <= 100) return Math.max(1, v);
        long p = 1;
        while (v / p >= 100) p *= 10;
        long r = (v + p - 1) / p * p;
        return r < 0 ? Long.MAX_VALUE / 4 : r;
    }

    /** Lowest bid accepted now (the opening bid while nobody has bid). */
    static long nextMin(AuctionState.Lot l) {
        if (l.bid <= 0) return Math.max(1, l.start);
        return niceUp(EmpireKit.sat(l.bid, Math.max(1, EmpireKit.mul(l.bid, c().auctionIncrement))));
    }

    /** What a bid of that amount holds from the wallet (bid + buyer's premium). */
    static long hold(long amount) {
        return EmpireKit.sat(amount, EmpireKit.mul(amount, c().auctionPremium));
    }

    // ---------------------------------------------------------------- ticking

    private static void tick(MinecraftServer server) {
        AuctionState st = AuctionState.get(server);
        long now = now(server);
        boolean dirty = false;
        // 2.7.2: a week without a single lot (worlds where 1.3-2.7.1 drew an empty catalogue) gets a new catalogue at once
        if (c().auctionsEnabled && (now >= st.nextAt || st.lots.isEmpty() && server.getTickCount() % 200 == 11) && anyUnlocked(server)
                && draw(server, st, now)) dirty = true;
        Random r = new Random(server.overworld().getSeed() ^ now * 0x9E3779B97F4A7C15L);
        for (AuctionState.Lot l : st.lots) {
            if (l.done) continue;
            if (now >= l.ends) {
                finish(server, st, l);
                dirty = true;
                continue;
            }
            if (npcTurn(server, st, l, now, r)) dirty = true;
        }
        if (server.getTickCount() % 100 == 11 && payOut(server, st)) dirty = true;
        if (dirty) st.setDirty();
    }

    private static boolean anyUnlocked(MinecraftServer server) {
        boolean[] any = {false};
        Empire.forEachUnlocked(server, ID, (u, d) -> any[0] = true);
        return any[0];
    }

    /** The most valuable cards of the catalogue (standard print, today's market), best first. */
    private static List<ItemStack> pool() {
        List<ItemStack> all = new ArrayList<>();
        for (CardCatalog.SetInfo s : CardCatalog.sets()) {
            if (s.pocket() || !CardCatalog.isObtainable(s.id())) continue;
            for (CardCatalog.CardDef d : s.cards().values()) {
                ResourceLocation id = ResourceLocation.fromNamespaceAndPath(CardInfo.NS, s.id() + "/cards/" + d.leaf());
                Item it = CardInfo.item(id);
                if (it == null) continue;
                ItemStack card = new ItemStack(it);
                if (CardInfo.isCard(card)) all.add(card);
            }
        }
        // 1.4.0 (O, B6): each card is priced once (not inside the comparator); the stable sort on the same keys gives the same order
        record Priced(ItemStack stack, long price) {}
        List<Priced> priced = new ArrayList<>(all.size());
        for (ItemStack st : all) priced.add(new Priced(st, PriceService.priceCd(st)));
        priced.sort(Comparator.comparingLong(Priced::price).reversed());
        all.clear();
        for (Priced pr : priced) all.add(pr.stack());
        return all.size() > c().auctionPool ? new ArrayList<>(all.subList(0, c().auctionPool)) : all;
    }

    /** Draws the next catalogue (finished lots of the previous one are dropped; their results stay); false = no cards to sell. */
    static boolean draw(MinecraftServer server, AuctionState st, long now) {
        long week = (long) c().auctionWeekDays * 24_000L;
        List<ItemStack> pool = pool();
        if (pool.isEmpty()) {
            if (now >= st.nextAt) TcgShop.LOGGER.warn("[auctions] no cards to put up for auction");
            return false;
        }
        st.lots.removeIf(l -> l.done);
        st.nextAt = now + week;
        Random r = new Random(server.overworld().getSeed() ^ now * 0xC2B2AE3D27D4EB4FL ^ st.nextLot);
        Set<Integer> used = new HashSet<>();
        int lots = c().auctionLots;
        for (int k = 0; k < lots; k++) {
            int pick = r.nextInt(pool.size());
            for (int tries = 0; tries < 20 && used.contains(pick) && used.size() < pool.size(); tries++) pick = r.nextInt(pool.size());
            used.add(pick);
            ItemStack card = pool.get(pick).copy();
            boolean graded = r.nextDouble() < c().auctionGradedShare;
            if (graded) card = Grading.apply(card, 100, GradingService.nextCert(server));
            AuctionState.Lot l = new AuctionState.Lot();
            l.id = st.nextLot++;
            l.card = card;
            l.graded = graded;
            l.market = Math.max(1, PriceService.priceCd(card));
            l.start = niceUp(Math.max(1, EmpireKit.mul(l.market, c().auctionStartShare)));
            l.ends = now + week * (k + 1) / lots;
            int n = c().auctionNpcMin + (c().auctionNpcMax > c().auctionNpcMin ? r.nextInt(c().auctionNpcMax - c().auctionNpcMin + 1) : 0);
            List<String> names = new ArrayList<>(List.of(NPCS));
            java.util.Collections.shuffle(names, r);
            for (int i = 0; i < Math.min(n, names.size()); i++) {
                AuctionState.Npc x = new AuctionState.Npc();
                x.name = names.get(i);
                x.max = EmpireKit.mul(l.market, c().auctionNpcValueMin + r.nextDouble() * (c().auctionNpcValueMax - c().auctionNpcValueMin));
                x.eager = 0.5 + r.nextDouble();
                l.npcs.add(x);
            }
            st.lots.add(l);
        }
        TcgShop.LOGGER.info("[auctions] new catalogue: {} lots, next one at game time {}", lots, st.nextAt);
        return true;
    }

    /** One NPC check of an open lot; true = an NPC bid. */
    private static boolean npcTurn(MinecraftServer server, AuctionState st, AuctionState.Lot l, long now, Random r) {
        boolean live = l.ends - now <= c().auctionLiveTicks;
        double chance;
        if (live) chance = c().auctionLiveChance;
        else {
            if (Math.floorMod(now / 20, Math.max(1, c().auctionIdleTicks / 20)) != 0) return false;
            chance = c().auctionIdleChance;
        }
        if (r.nextDouble() >= chance) return false;
        long min = nextMin(l);
        List<AuctionState.Npc> can = new ArrayList<>();
        double w = 0;
        for (AuctionState.Npc x : l.npcs)
            if (x.max >= min && !(l.leader == null && x.name.equals(l.leaderName) && l.bid > 0)) { can.add(x); w += x.eager; }
        if (can.isEmpty()) return false;
        double pick = r.nextDouble() * w;
        AuctionState.Npc who = can.get(can.size() - 1);
        for (AuctionState.Npc x : can) { pick -= x.eager; if (pick < 0) { who = x; break; } }
        long amount = min;
        if (r.nextDouble() < 0.25) { // a jump bid: up to three more steps
            long a = min;
            for (int i = r.nextInt(3) + 1; i > 0; i--) a = niceUp(EmpireKit.sat(a, Math.max(1, EmpireKit.mul(a, c().auctionIncrement))));
            amount = Math.min(who.max, a);
        }
        outbid(server, st, l, null, who.name, amount);
        return true;
    }

    /** Sets a new leader; the previous player leader's hold is owed back to them. */
    private static void outbid(MinecraftServer server, AuctionState st, AuctionState.Lot l, @Nullable UUID player, String name, long amount) {
        if (l.leader != null && !l.leader.equals(player) && l.escrow > 0) {
            UUID prev = l.leader;
            AuctionState.Player pp = st.of(prev);
            pp.credit = EmpireKit.sat(pp.credit, l.escrow);
            ServerPlayer sp = server.getPlayerList().getPlayer(prev);
            if (sp != null) {
                PhoneApps.notice(sp, "error", "tcgshop.empire.sys.auctions.name", "tcgshop.auction.outbid", name, PriceService.format(amount),
                        PhoneApps.KEY_ARG + l.card.getItem().getDescriptionId());
                sp.playNotifySound(SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 0.8f, 0.7f);
            }
            l.escrow = 0;
        }
        l.leader = player;
        l.leaderName = name;
        l.bid = amount;
        l.history.add(0, new AuctionState.Bid(name, amount, player == null));
        while (l.history.size() > MAX_HISTORY) l.history.remove(l.history.size() - 1);
    }

    private static void finish(MinecraftServer server, AuctionState st, AuctionState.Lot l) {
        l.done = true;
        String id = CardInfo.id(l.card).toString();
        int grade = Grading.grade(l.card);
        if (l.bid <= 0) {
            addResult(st, new AuctionState.Result(id, grade, "", true, 0));
            return;
        }
        if (l.leader == null) {
            addResult(st, new AuctionState.Result(id, grade, l.leaderName, true, l.bid));
            return;
        }
        AuctionState.Player w = st.of(l.leader);
        w.prizes.add(l.card.copy());
        w.won++;
        w.spent = EmpireKit.sat(w.spent, l.escrow);
        EmpireKit.addCost(server, l.leader, l.escrow); // the hold is now really spent (outbid holds come back and never count)
        addResult(st, new AuctionState.Result(id, grade, l.leaderName, false, l.bid));
        Component card = l.card.getHoverName();
        EmpireKit.message(server, l.leader, Component.translatable("tcgshop.auction.won_msg", card, PriceService.format(l.bid), PriceService.format(l.escrow)));
        if (c().announceAuctions)
            EmpireKit.broadcast(server, Component.translatable("tcgshop.auction.announce", l.leaderName, card, PriceService.format(l.bid))
                    .withStyle(ChatFormatting.GOLD));
        ServerPlayer sp = server.getPlayerList().getPlayer(l.leader);
        if (sp != null) sp.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.9f, 1.1f);
        TcgShop.LOGGER.info("[auctions] lot {} ({}) won by {} for {} (held {})", l.id, id, l.leaderName, l.bid, l.escrow);
        l.escrow = 0;
    }

    private static void addResult(AuctionState st, AuctionState.Result r) {
        st.results.add(0, r);
        while (st.results.size() > MAX_RESULTS) st.results.remove(st.results.size() - 1);
    }

    /** Online players: pays the money owed back and delivers won lots. */
    private static boolean payOut(MinecraftServer server, AuctionState st) {
        boolean dirty = false;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            AuctionState.Player pp = st.peek(p.getUUID());
            if (pp == null) continue;
            if (pp.credit > 0 && CobbleDollarsBridge.isAvailable() && CobbleDollarsBridge.add(p, pp.credit)) {
                PhoneApps.notice(p, "info", "tcgshop.empire.sys.auctions.name", "tcgshop.auction.refunded", PriceService.format(pp.credit));
                pp.credit = 0;
                dirty = true;
            }
            if (!pp.prizes.isEmpty()) {
                for (ItemStack prize : pp.prizes) {
                    PhoneApps.notice(p, "success", "tcgshop.empire.sys.auctions.name", "tcgshop.auction.delivered", PhoneApps.KEY_ARG + prize.getItem().getDescriptionId());
                    dev.tcgshop.advancement.CardAdvancements.noteObtained(p, prize); // 1.3.5: a lot won from the game counts for the set reward
                    p.getInventory().placeItemBackInInventory(prize.copy());
                }
                pp.prizes.clear();
                dirty = true;
            }
        }
        return dirty;
    }

    // ---------------------------------------------------------------- queries

    /** Held bids of lots the player leads + money owed back + market value of lots won and not delivered yet. */
    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        AuctionState st = AuctionState.get(server);
        long v = 0;
        for (AuctionState.Lot l : st.lots) if (!l.done && player.equals(l.leader)) v = EmpireKit.sat(v, l.escrow);
        AuctionState.Player pp = st.peek(player);
        if (pp != null) {
            v = EmpireKit.sat(v, pp.credit);
            for (ItemStack s : pp.prizes) v = EmpireKit.sat(v, PriceService.priceCd(s));
        }
        return v;
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer server = p.getServer();
        AuctionState st = AuctionState.get(server);
        long now = now(server);
        ListTag lots = new ListTag();
        for (AuctionState.Lot l : st.lots) {
            CompoundTag t = new CompoundTag();
            t.putInt("id", l.id);
            t.put("card", l.card.save(p.registryAccess()));
            t.putLong("market", l.market);
            t.putLong("bid", l.bid);
            t.putLong("next", nextMin(l));
            t.putLong("left", Math.max(0, l.ends - now));
            t.putBoolean("live", !l.done && l.ends - now <= c().auctionLiveTicks);
            t.putBoolean("done", l.done || now >= l.ends);
            t.putBoolean("graded", l.graded);
            t.putString("leader", l.leaderName);
            t.putBoolean("mine", p.getUUID().equals(l.leader));
            t.putLong("escrow", p.getUUID().equals(l.leader) ? l.escrow : 0);
            t.putInt("bidders", l.npcs.size());
            ListTag h = new ListTag();
            for (AuctionState.Bid b : l.history) {
                CompoundTag x = new CompoundTag();
                x.putString("n", b.name());
                x.putLong("a", b.amount());
                x.putBoolean("npc", b.npc());
                h.add(x);
            }
            t.put("hist", h);
            lots.add(t);
        }
        out.put("lots", lots);
        ListTag res = new ListTag();
        for (AuctionState.Result r : st.results) {
            CompoundTag x = new CompoundTag();
            x.putString("card", r.card());
            x.putInt("grade", r.grade());
            x.putString("winner", r.winner());
            x.putBoolean("npc", r.npc());
            x.putLong("price", r.price());
            res.add(x);
        }
        out.put("results", res);
        out.putLong("nextIn", Math.max(0, st.nextAt - now));
        out.putDouble("premium", c().auctionPremium);
        out.putDouble("inc", c().auctionIncrement);
        out.putLong("extend", c().auctionExtendTicks);
        out.putBoolean("enabled", c().auctionsEnabled);
        AuctionState.Player pp = st.peek(p.getUUID());
        out.putLong("credit", pp == null ? 0 : pp.credit);
        out.putInt("prizes", pp == null ? 0 : pp.prizes.size());
        out.putInt("won", pp == null ? 0 : pp.won);
        out.putLong("spent", pp == null ? 0 : pp.spent);
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        if (!"bid".equals(a.getString("op"))) return;
        MinecraftServer server = p.getServer();
        AuctionState st = AuctionState.get(server);
        long now = now(server);
        AuctionState.Lot l = st.lot(a.getInt("lid"));
        if (l == null || !l.open(now)) {
            PhoneApps.notice(p, "error", "tcgshop.empire.sys.auctions.name", "tcgshop.auction.err.closed");
            Empire.send(p);
            return;
        }
        long amount = a.getLong("amount"), min = nextMin(l);
        if (amount < min || amount > CollectorsConfig.MAX) {
            PhoneApps.notice(p, "error", "tcgshop.empire.sys.auctions.name", "tcgshop.auction.err.low", PriceService.format(min));
            Empire.send(p);
            return;
        }
        boolean leading = p.getUUID().equals(l.leader);
        long hold = hold(amount), extra = leading ? Math.max(0, hold - l.escrow) : hold;
        if (!EmpireKit.hold(p, extra, "tcgshop.empire.sys.auctions.name")) { // a cost only once the lot is won (finish)
            Empire.send(p);
            return;
        }
        long kept = leading ? l.escrow : 0;
        outbid(server, st, l, p.getUUID(), p.getGameProfile().getName(), amount);
        l.escrow = EmpireKit.sat(kept, extra);
        if (c().auctionExtendTicks > 0 && l.ends - now < c().auctionExtendTicks) l.ends = now + c().auctionExtendTicks;
        st.setDirty();
        PhoneApps.notice(p, "success", "tcgshop.empire.sys.auctions.name", "tcgshop.auction.bid_ok", PriceService.format(amount), PriceService.format(l.escrow));
        p.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.8f, 1.4f);
        TcgShop.LOGGER.info("[auctions] {} bid {} on lot {} (holds {})", p.getGameProfile().getName(), amount, l.id, l.escrow);
        Empire.send(p);
    }
}
