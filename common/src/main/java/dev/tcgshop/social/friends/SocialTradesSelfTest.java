package dev.tcgshop.social.friends;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.TcgShop;
import dev.tcgshop.collection.BinderSlots;
import dev.tcgshop.social.SocialConfig;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * 2.0.0 (Phase 6) selftest "social_trades" (/tcgshop debug selftest): TradeCore property test (10,000 random
 * interleavings of offer / change / confirm (current or stale revision) / cancel / disconnect / item moved away on two
 * fake holders: no card is ever duplicated or lost, a stale confirmation never commits, a failed take rolls everything
 * back), the daily caps, pending gift delivery (save round trip, giver mark) and Wonder Pick (a deal never changes the
 * friend's pool). Runs on fresh FriendData instances and fake holders: no player or world data is touched.
 */
public final class SocialTradesSelfTest {
    private SocialTradesSelfTest() {}

    private static int fails;

    private static void check(boolean ok, String what) {
        if (!ok) {
            fails++;
            TcgShop.LOGGER.error("[selftest] social_trades FAIL: {}", what);
        }
    }

    public static String run(ServerLevel world, BlockPos base) {
        fails = 0;
        List<String> ids = sampleCards(6);
        check(ids.size() >= 3, "at least 3 card items registered (got " + ids.size() + ")");
        if (ids.size() < 3) return "FAIL (no cards)";
        int commits = property(ids, 10_000);
        failedTakeRollsBack(ids);
        caps();
        pendingGifts(world, ids);
        wonder(ids);
        config();
        return (fails == 0 ? "OK" : fails + " FAIL") + " (10000 interleavings, " + commits + " commits)";
    }

    private static List<String> sampleCards(int n) {
        List<String> out = new ArrayList<>();
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            if (!CardInfo.isCard(id)) continue;
            out.add(id.toString());
            if (out.size() >= n) break;
        }
        return out;
    }

    // ------------------------------------------------------------------ fake holder

    /** Inventory of 6 slots (card id or null) + a binder of id -> count. Everything as ids: easy to count. */
    static final class Fake implements TradeCore.Holder {
        final String[] inv = new String[6];
        final Map<String, Integer> binder = new HashMap<>();
        final Map<TradeCore.Entry, Integer> took = new java.util.IdentityHashMap<>();

        static String id(ItemStack st) { return CardInfo.id(st).toString(); }

        @Override
        public boolean take(TradeCore.Entry e) {
            String want = id(e.stack());
            if (e.inventory()) {
                int s = e.slot(), at = -1;
                if (s >= 0 && s < inv.length && want.equals(inv[s])) at = s;
                else for (int i = 0; i < inv.length; i++) if (want.equals(inv[i])) { at = i; break; }
                if (at < 0) return false;
                inv[at] = null;
                took.put(e, at);
                return true;
            }
            int n = binder.getOrDefault(e.binderKey(), 0);
            if (n <= 0) return false;
            if (n == 1) binder.remove(e.binderKey()); else binder.put(e.binderKey(), n - 1);
            return true;
        }

        @Override
        public void give(ItemStack st) {
            binder.merge(id(st), 1, Integer::sum);
        }

        @Override
        public void undo(TradeCore.Entry e) {
            if (e.inventory()) {
                Integer at = took.remove(e);
                if (at != null && inv[at] == null) inv[at] = id(e.stack());
                else binder.merge(id(e.stack()), 1, Integer::sum); // slot taken meanwhile: still kept by the holder
                return;
            }
            binder.merge(e.binderKey(), 1, Integer::sum);
        }

        void count(Map<String, Integer> into) {
            for (String s : inv) if (s != null) into.merge(s, 1, Integer::sum);
            binder.forEach((k, v) -> into.merge(k, v, Integer::sum));
        }

        /** What this holder could offer right now (like RemoteTrades.resolveAll). */
        List<TradeCore.Entry> offer(Random r, int max) {
            List<TradeCore.Entry> all = new ArrayList<>();
            for (int i = 0; i < inv.length; i++) if (inv[i] != null) all.add(new TradeCore.Entry("inv:" + i, BinderSlots.stackFor(inv[i], 1)));
            binder.forEach((k, v) -> { for (int i = 0; i < v; i++) all.add(new TradeCore.Entry("binder:" + k, BinderSlots.stackFor(k, 1))); });
            java.util.Collections.shuffle(all, r);
            int n = Math.min(all.size(), 1 + r.nextInt(max));
            return new ArrayList<>(all.subList(0, n));
        }
    }

    private static Map<String, Integer> totals(Fake a, Fake b, Map<String, Integer> outside) {
        Map<String, Integer> t = new HashMap<>(outside);
        a.count(t);
        b.count(t);
        t.values().removeIf(v -> v == 0);
        return t;
    }

    // ------------------------------------------------------------------ property test

    private static int property(List<String> ids, int runs) {
        Random r = new Random(0x5EED_2000L);
        int commits = 0;
        for (int run = 0; run < runs && fails < 20; run++) {
            Fake[] h = {new Fake(), new Fake()};
            for (Fake f : h) {
                for (int i = 0; i < f.inv.length; i++) if (r.nextInt(3) > 0) f.inv[i] = ids.get(r.nextInt(ids.size()));
                for (int i = 0; i < 4; i++) f.binder.merge(ids.get(r.nextInt(ids.size())), 1 + r.nextInt(2), Integer::sum);
            }
            Map<String, Integer> outside = new HashMap<>();
            Map<String, Integer> start = totals(h[0], h[1], outside);
            TradeCore.Table t = new TradeCore.Table(5);
            boolean over = false;
            for (int step = 0; step < 24 && !over; step++) {
                int op = r.nextInt(100), side = r.nextInt(2);
                if (op < 35) { // offer / change
                    List<TradeCore.Entry> o = h[side].offer(r, 5);
                    int before = t.rev();
                    if (t.set(side, o)) check(t.rev() > before && !t.ok(0) && !t.ok(1), "a change voids both confirmations");
                } else if (op < 70) { // confirm, sometimes with a stale revision
                    boolean stale = r.nextInt(4) == 0 && t.rev() > 0;
                    int rev = stale ? t.rev() - 1 : t.rev();
                    boolean both = t.confirm(side, rev);
                    if (stale) check(!both, "a stale confirmation never commits");
                    if (both) {
                        List<TradeCore.Entry> ea = List.copyOf(t.side(0)), eb = List.copyOf(t.side(1));
                        Map<String, Integer> a0 = new HashMap<>(), b0 = new HashMap<>();
                        h[0].count(a0);
                        h[1].count(b0);
                        TradeCore.Result res = TradeCore.swap(h[0], ea, h[1], eb);
                        Map<String, Integer> a1 = new HashMap<>(), b1 = new HashMap<>();
                        h[0].count(a1);
                        h[1].count(b1);
                        if (res == TradeCore.Result.OK) {
                            commits++;
                            over = true;
                            // A lost exactly ea and got exactly eb
                            Map<String, Integer> expect = new HashMap<>(a0);
                            for (TradeCore.Entry e : ea) expect.merge(Fake.id(e.stack()), -1, Integer::sum);
                            for (TradeCore.Entry e : eb) expect.merge(Fake.id(e.stack()), 1, Integer::sum);
                            expect.values().removeIf(v -> v == 0);
                            check(expect.equals(a1), "side A got exactly the other side's offer");
                        } else {
                            check(a0.equals(a1) && b0.equals(b1), "a failed swap changes nothing (" + res + ")");
                            t.changed();
                        }
                    }
                } else if (op < 85) { // an offered card moves away (dropped, put in a chest, sold...)
                    Fake f = h[side];
                    int i = r.nextInt(f.inv.length);
                    if (f.inv[i] != null) {
                        if (r.nextBoolean()) { outside.merge(f.inv[i], 1, Integer::sum); f.inv[i] = null; }
                        else { int j = r.nextInt(f.inv.length); String tmp = f.inv[j]; f.inv[j] = f.inv[i]; f.inv[i] = tmp; } // moved inside
                    } else if (!f.binder.isEmpty()) {
                        String k = f.binder.keySet().iterator().next();
                        int n = f.binder.get(k);
                        if (n == 1) f.binder.remove(k); else f.binder.put(k, n - 1);
                        outside.merge(k, 1, Integer::sum);
                    }
                } else over = true; // cancel or disconnect: nothing moved before a commit
                check(totals(h[0], h[1], outside).equals(start), "cards conserved (run " + run + ", step " + step + ")");
            }
        }
        return commits;
    }

    private static void failedTakeRollsBack(List<String> ids) {
        Fake a = new Fake(), b = new Fake();
        a.inv[0] = ids.get(0);
        a.binder.put(ids.get(1), 2);
        b.inv[0] = ids.get(2);
        List<TradeCore.Entry> ea = List.of(new TradeCore.Entry("inv:0", BinderSlots.stackFor(ids.get(0), 1)),
                new TradeCore.Entry("binder:" + ids.get(1), BinderSlots.stackFor(ids.get(1), 1)));
        List<TradeCore.Entry> eb = List.of(new TradeCore.Entry("inv:0", BinderSlots.stackFor(ids.get(2), 1)),
                new TradeCore.Entry("binder:" + ids.get(0), BinderSlots.stackFor(ids.get(0), 1))); // B does not have this one
        TradeCore.Result res = TradeCore.swap(a, ea, b, eb);
        check(res == TradeCore.Result.B_FAILED, "missing card on B fails the swap");
        check(ids.get(0).equals(a.inv[0]) && a.binder.getOrDefault(ids.get(1), 0) == 2 && ids.get(2).equals(b.inv[0]) && b.binder.isEmpty(),
                "both sides rolled back");
        check(TradeCore.swap(a, List.of(), b, eb) == TradeCore.Result.EMPTY, "an empty side never swaps");
        TradeCore.Table t = new TradeCore.Table(2);
        check(!t.set(0, List.of(ea.get(0), ea.get(1), ea.get(0))), "more than max cards refused");
        check(!t.set(0, List.of(ea.get(0), ea.get(0))), "the same inventory slot twice refused");
    }

    // ------------------------------------------------------------------ caps, gifts, wonder pick

    private static void caps() {
        FriendData fd = new FriendData();
        UUID p = UUID.randomUUID();
        int ok = 0;
        for (int i = 0; i < 8; i++) if (fd.tryUse(p, FriendData.TRADES, 10, 5)) ok++;
        check(ok == 5, "5 trades per day (got " + ok + ")");
        check(fd.left(p, FriendData.TRADES, 10, 5) == 0, "none left");
        check(fd.left(p, FriendData.GIFTS, 10, 3) == 3, "counters are separate");
        check(fd.left(p, FriendData.TRADES, 11, 5) == 5, "a new day resets the counters");
        CompoundTag save = fd.save(new CompoundTag(), null);
        FriendData back = FriendData.read(save, null);
        check(back.left(p, FriendData.TRADES, 11, 5) == 5, "counters round trip");
    }

    private static void pendingGifts(ServerLevel world, List<String> ids) {
        FriendData fd = new FriendData();
        UUID to = UUID.randomUUID(), from = UUID.randomUUID();
        for (int i = 0; i < 3; i++) fd.addPending(to, new FriendData.Pending("Giver", from, Gifts.mark(BinderSlots.stackFor(ids.get(i), 1), "Giver")));
        check(fd.pendingCount(to) == 3, "3 gifts pending");
        CompoundTag save = fd.save(new CompoundTag(), world.registryAccess());
        FriendData back = FriendData.read(save, world.registryAccess());
        check(back.pendingCount(to) == 3, "pending gifts survive a save");
        List<FriendData.Pending> got = back.drainPending(to);
        check(got.size() == 3 && back.pendingCount(to) == 0, "delivered once, then nothing pending");
        check(back.drainPending(to).isEmpty(), "a second join delivers nothing");
        boolean marked = true, same = true;
        for (int i = 0; i < got.size(); i++) {
            ItemStack st = got.get(i).stack();
            CustomData cd = st.get(DataComponents.CUSTOM_DATA);
            marked &= cd != null && "Giver".equals(cd.copyTag().getString(Gifts.GIFT_FROM));
            same &= Fake.id(st).equals(ids.get(i));
        }
        check(marked, "gifts carry the giver's name");
        check(same, "gifts arrive as the same cards");
    }

    private static void wonder(List<String> ids) {
        FriendData fd = new FriendData();
        UUID friend = UUID.randomUUID(), me = UUID.randomUUID();
        for (int i = 0; i < 30; i++) fd.addPull(friend, ids.get(i % ids.size()), 20);
        List<String> pool = fd.recentPulls(friend);
        check(pool.size() == 20, "pool capped at wonderPickPool");
        List<String> before = List.copyOf(pool);
        List<String> hand = WonderPick.deal(pool, WonderPick.seed(me, friend, 3));
        check(hand.size() == WonderPick.HAND, "5 cards dealt");
        check(pool.containsAll(hand), "dealt from the pool");
        check(new java.util.HashSet<>(hand).size() == Math.min(WonderPick.HAND, new java.util.HashSet<>(pool).size()), "distinct cards first");
        check(hand.equals(WonderPick.deal(pool, WonderPick.seed(me, friend, 3))), "same deal for the same friend and day (no reroll)");
        check(fd.recentPulls(friend).equals(before) && pool.equals(before), "a deal never takes from the friend's pool");
        check(WonderPick.deal(List.of(ids.get(0)), 1).size() == 1, "a small pool deals what it has");
    }

    private static void config() {
        SocialConfig c = new SocialConfig();
        check(c.phoneTradesPerDay == 5 && c.phoneTradeMaxCards == 5 && c.phoneTradeNearbyRange == 12 && c.giftsPerDay == 3
                && c.sharesPerDay == 30 && c.wonderPicksPerDay == 1 && c.wonderPickPool == 20 && c.remoteTradesEnabled, "SocialConfig v2 defaults");
        check(SocialConfig.VERSION >= 2, "SocialConfig version 2");
    }
}
