package dev.tcgshop.shop;

import dev.tcgshop.TcgShop;
import dev.tcgshop.phone.PhoneMessages;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * 1.2 group D selftest "staff_raises": the raise request math (size grows with seniority, tier, revenue and skill, caps
 * per request and in total, interval bounds, wages with raises, counter-offer half and chance, morale work factor, quit
 * chance), then the whole flow on a selftest shop with offline fake owner / partner: a request reaches both inboxes,
 * accepting raises the wage for good and closes both copies, a second answer is stale, a counter-offer, declines lower
 * morale and the second decline in a row (forced roll) makes the employee quit, an ignored request expires, a fired
 * employee's record and request are dropped, and the records survive a save round trip. Everything is removed again.
 */
public final class StaffRaisesSelfTest {
    private StaffRaisesSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("staff_raises: " + what);
    }

    private static final StaffRaises.Params P = new StaffRaises.Params(7, 3, 3, 12, 60, 25, 4, 60, 0.6, 0.15, 2, 0.35, 0.45, 2);

    public static void run(ServerLevel w, BlockPos near) {
        pure();
        String flow = flow(w, near);
        TcgShop.LOGGER.info("[selftest] staff_raises: math ok; {}", flow);
    }

    static void pure() {
        // size
        int fresh = StaffRaises.askPct(0, 0, 0, 4_000, 0, 10, 0, P);
        check(fresh == 3, "a new employee in a small shop asks the base 3 % (got " + fresh + ")");
        int senior = StaffRaises.askPct(60, 0, 0, 4_000, 0, 10, 0, P);
        check(senior == 7, "60 days of seniority add +4 (got " + senior + ")");
        check(StaffRaises.askPct(0, 9, 0, 4_000, 0, 10, 0, P) == 6, "tier rank 9 adds +3");
        check(StaffRaises.askPct(0, 0, 4_000 * 5, 4_000, 0, 10, 0, P) == 4, "5x revenue adds +1");
        check(StaffRaises.askPct(0, 0, 4_000 * 20, 4_000, 0, 10, 0, P) == 5, "20x revenue adds +2");
        check(StaffRaises.askPct(0, 0, 0, 4_000, 10, 10, 0, P) == 6, "fully upgraded adds +3");
        check(StaffRaises.askPct(400, 11, 10_000_000, 4_000, 10, 10, 0, P) == 12, "capped at raiseMaxPct");
        check(StaffRaises.askPct(400, 11, 10_000_000, 4_000, 10, 10, 55, P) == 5, "never beyond the total cap");
        check(StaffRaises.askPct(0, 0, 0, 4_000, 0, 10, 60, P) == 0, "nothing left to ask at the total cap");
        // more skilled asks more, never less
        for (int sk = 0; sk < 10; sk++)
            check(StaffRaises.askPct(20, 4, 0, 4_000, sk + 1, 10, 0, P) >= StaffRaises.askPct(20, 4, 0, 4_000, sk, 10, 0, P), "skill monotonic");
        // frequency
        check(StaffRaises.intervalDays(0, 0, 10, P) == 7, "base interval");
        check(StaffRaises.intervalDays(40, 10, 10, P) == 4, "skilled + senior ask sooner");
        StaffRaises.Params tight = new StaffRaises.Params(3, 3, 3, 12, 60, 25, 4, 60, 0.6, 0.15, 2, 0.35, 0.45, 2);
        check(StaffRaises.intervalDays(40, 10, 10, tight) == 3, "never under the minimum interval");
        // wages
        check(StaffRaises.wageOf(4_000, 0) == 4_000 && StaffRaises.wageOf(4_000, 5) == 4_200 && StaffRaises.wageOf(3_000, 60) == 4_800, "wageOf");
        // counter-offer
        check(StaffRaises.counterPct(5) == 3 && StaffRaises.counterPct(1) == 1 && StaffRaises.counterPct(12) == 6, "counter = half rounded up");
        check(Math.abs(StaffRaises.counterChance(1, P) - 0.35) < 1e-9 && Math.abs(StaffRaises.counterChance(20, P) - 0.80) < 1e-9, "counter chance by charisma");
        check(StaffRaises.counterChance(10, P) > StaffRaises.counterChance(5, P), "more charisma, better counter");
        // morale
        check(StaffRaises.workFactor(100, P) == 1 && StaffRaises.workFactor(60, P) == 1, "no slowdown above the threshold");
        check(Math.abs(StaffRaises.workFactor(0, P) - 0.6) < 1e-9 && Math.abs(StaffRaises.workFactor(30, P) - 0.8) < 1e-9, "slowdown below it");
        check(StaffRaises.quitChance(1, P) == 0 && Math.abs(StaffRaises.quitChance(2, P) - 0.15) < 1e-9
                && Math.abs(StaffRaises.quitChance(3, P) - 0.30) < 1e-9 && StaffRaises.quitChance(50, P) == 0.9, "quit chance grows, capped at 90 %");
        // accept / decline on a record
        StaffRaises.Mood m = new StaffRaises.Mood();
        m.pendingPct = 5;
        m.pendingId = 7;
        m.morale = 50;
        m.declines = 1;
        StaffRaises.accept(m, 5, 10, 7, P, 15);
        check(m.bonusPct == 5 && m.morale == 65 && m.declines == 0 && !m.pending() && m.nextAskDay == 17, "accept");
        m.bonusPct = 58;
        StaffRaises.accept(m, 12, 20, 7, P, 15);
        check(m.bonusPct == 60, "accept stops at the total cap");
        m.bonusPct = 80; // the cap was lowered after this raise: kept, not cut
        StaffRaises.accept(m, 5, 30, 7, P, 15);
        check(m.bonusPct == 80, "a raise above a lowered cap is kept");
        StaffRaises.Mood d = new StaffRaises.Mood();
        check(!StaffRaises.decline(d, 1, 7, P, 0.0, 1.0) && d.morale == 75 && d.declines == 1, "first decline: morale -25, never quits");
        check(StaffRaises.decline(d, 2, 7, P, 0.10, 1.0) && d.declines == 2, "second decline in a row can quit (roll under 15 %)");
        StaffRaises.Mood d2 = new StaffRaises.Mood();
        StaffRaises.decline(d2, 1, 7, P, 0.0, 0.5);
        check(d2.morale == 87, "a refused counter-offer costs half the morale (got " + d2.morale + ")");
        check(!StaffRaises.decline(d2, 2, 7, P, 0.99, 1.0), "a high roll never quits");
        // save round trip
        StaffRaises.Mood r = StaffRaises.Mood.read(d.write());
        check(r.morale == d.morale && r.declines == d.declines && r.bonusPct == d.bonusPct && r.nextAskDay == d.nextAskDay, "Mood save round trip");
    }

    static String flow(ServerLevel w, BlockPos near) {
        MinecraftServer server = w.getServer();
        ShopZones zones = ShopZones.get(w);
        UUID owner = UUID.randomUUID(), partner = UUID.randomUUID(), stranger = UUID.randomUUID();
        BlockPos core = near.offset(40, 140, 40);
        ShopZones.Zone z = new ShopZones.Zone(UUID.randomUUID(), owner, "selftest-raises", core, ShopTier.DIAMOND.rank());
        boolean oldRaises = dev.tcgshop.EconomyConfig.INSTANCE.staffRaises;
        int oldPartners = dev.tcgshop.EconomyConfig.INSTANCE.maxPartners;
        dev.tcgshop.EconomyConfig.INSTANCE.staffRaises = true;
        if (oldPartners <= 0) dev.tcgshop.EconomyConfig.INSTANCE.maxPartners = 8;
        zones.add(z);
        try {
            z.partners.put(partner, "selftest-partner");
            z.addCashier("Selftest Ana");
            z.addGuard("Selftest Bruno");
            z.janitors.add("Selftest Cleo");
            long day = PhoneMessages.day(server);
            long base = ShopServer.dailyWages(z);
            check(base == ShopServer.CASHIER_WAGE + ShopServer.GUARD_WAGE + ShopServer.JANITOR_WAGE, "wages without raises");
            // first day: records appear, nobody asks yet
            StaffRaises.daily(server, z, day, w.random);
            check(z.staffMood.size() == 3, "a record per employee");
            check(z.staffMood.values().stream().noneMatch(StaffRaises.Mood::pending), "nobody asks on the first day");
            // Ana's turn: a request reaches the owner and the partner
            StaffRaises.Mood ana = z.staffMood.get(StaffRaises.key(StaffRaises.ROLE_CASHIER, "Selftest Ana"));
            for (StaffRaises.Mood m : z.staffMood.values()) m.nextAskDay = day + 100;
            ana.nextAskDay = day;
            ana.hiredDay = day - 30;
            StaffRaises.daily(server, z, day, w.random);
            check(ana.pending() && ana.pendingPct >= 3, "Ana asked for a raise");
            PhoneMessages.Msg mo = request(server, owner), mp = request(server, partner);
            check(mo != null && mp != null && mo.extra.getLong("rid") == ana.pendingId && mp.extra.getLong("rid") == ana.pendingId, "the owner and the partner got it");
            // only one open request per shop
            StaffRaises.Mood bruno = z.staffMood.get(StaffRaises.key(StaffRaises.ROLE_GUARD, "Selftest Bruno"));
            bruno.nextAskDay = day;
            StaffRaises.daily(server, z, day, w.random);
            check(!bruno.pending(), "one open request per shop at a time");
            // a stranger cannot answer
            check(StaffRaises.answer(server, stranger, "x", 1, mo.id, "accept", 0.5).isEmpty(), "a stranger has no such message");
            // the partner accepts
            int asked = ana.pendingPct;
            check(StaffRaises.answer(server, partner, "selftest-partner", 1, mp.id, "accept", 0.5).equals(StaffRaises.ST_ACCEPTED), "partner accepts");
            check(ana.bonusPct == asked && !ana.pending(), "the raise is permanent");
            check(ShopServer.dailyWages(z) == base - ShopServer.CASHIER_WAGE + StaffRaises.wageOf(ShopServer.CASHIER_WAGE, asked), "wages include the raise");
            check(StaffRaises.ST_ACCEPTED.equals(mo.extra.getString("st")) && StaffRaises.ST_ACCEPTED.equals(mp.extra.getString("st")), "both copies closed");
            check(StaffRaises.answer(server, owner, "selftest-owner", 1, mo.id, "decline", 0.0).equals("stale"), "a second answer is stale");
            // Bruno: counter-offer at charisma 20 with a roll under 80 % succeeds with half the raise
            bruno.nextAskDay = day;
            StaffRaises.daily(server, z, day, w.random);
            check(bruno.pending(), "Bruno asked");
            int bAsked = bruno.pendingPct;
            PhoneMessages.Msg bm = request(server, owner);
            check(StaffRaises.answer(server, owner, "selftest-owner", 20, bm.id, "counter", 0.5).equals(StaffRaises.ST_COUNTERED), "counter accepted");
            check(bruno.bonusPct == StaffRaises.counterPct(bAsked), "counter raise = half");
            // Cleo: two declines in a row with a forced low roll -> she quits
            StaffRaises.Mood cleo = z.staffMood.get(StaffRaises.key(StaffRaises.ROLE_JANITOR, "Selftest Cleo"));
            cleo.nextAskDay = day;
            StaffRaises.daily(server, z, day, w.random);
            PhoneMessages.Msg c1 = request(server, owner);
            check(StaffRaises.answer(server, owner, "selftest-owner", 1, c1.id, "decline", 0.0).equals(StaffRaises.ST_DECLINED), "first decline");
            check(cleo.morale < 100 && cleo.declines == 1 && StaffRaises.workFactor(z, StaffRaises.ROLE_JANITOR, "Selftest Cleo") <= 1, "morale fell");
            cleo.nextAskDay = day;
            StaffRaises.daily(server, z, day, w.random);
            PhoneMessages.Msg c2 = request(server, owner);
            check(StaffRaises.answer(server, owner, "selftest-owner", 1, c2.id, "decline", 0.0).equals(StaffRaises.ST_QUIT), "second decline: she quits");
            check(z.janitors.isEmpty() && !z.staffMood.containsKey(StaffRaises.key(StaffRaises.ROLE_JANITOR, "Selftest Cleo")), "she left the shop");
            // an ignored request expires (= a decline)
            ana.nextAskDay = day;
            StaffRaises.daily(server, z, day, w.random);
            check(ana.pending(), "Ana asked again");
            PhoneMessages.Msg ign = request(server, owner);
            StaffRaises.daily(server, z, ana.pendingExp + 1, w.random);
            check(!ana.pending() && ana.declines == 1 && StaffRaises.ST_EXPIRED.equals(ign.extra.getString("st")), "ignored request expired");
            // a fired employee: record and request dropped
            bruno.nextAskDay = day;
            for (StaffRaises.Mood m : z.staffMood.values()) if (m != bruno) m.nextAskDay = day + 100;
            StaffRaises.daily(server, z, day, w.random);
            PhoneMessages.Msg bg = request(server, owner);
            check(bruno.pending() && bg != null, "Bruno asked again");
            z.removeGuard(0);
            StaffRaises.daily(server, z, day, w.random);
            check(!z.staffMood.containsKey(StaffRaises.key(StaffRaises.ROLE_GUARD, "Selftest Bruno")) && StaffRaises.ST_GONE.equals(bg.extra.getString("st")), "fired: record and request dropped");
            // zone save round trip keeps the records
            ShopZones.Zone rz = ShopZones.Zone.read(z.write());
            StaffRaises.Mood ra = rz.staffMood.get(StaffRaises.key(StaffRaises.ROLE_CASHIER, "Selftest Ana"));
            check(ra != null && ra.bonusPct == ana.bonusPct && ra.declines == ana.declines, "zone save keeps the records");
            String extra = reviewFixes(server, w, z, owner, partner, day);
            return "asked +" + asked + "% accepted by partner, counter +" + bruno.bonusPct + "%, janitor quit after 2 declines, expiry and firing ok; " + extra;
        } finally {
            zones.remove(z);
            PhoneMessages.purge(server, owner);
            PhoneMessages.purge(server, partner);
            dev.tcgshop.EconomyConfig.INSTANCE.staffRaises = oldRaises;
            dev.tcgshop.EconomyConfig.INSTANCE.maxPartners = oldPartners;
        }
    }

    /**
     * Group E review fixes: names unique per role, a fired employee's record is dropped at once (no raise inherited by a
     * same-name hire), a removed partner's copy closes, requests expire on closed days and a late answer counts as ignored.
     */
    private static String reviewFixes(MinecraftServer server, ServerLevel w, ShopZones.Zone z, UUID owner, UUID partner, long day) {
        check(StaffRaises.taken(z, StaffRaises.ROLE_CASHIER, "Selftest Ana") && !StaffRaises.taken(z, StaffRaises.ROLE_GUARD, "Selftest Ana"), "names taken per role");
        for (int i = 0; i < 20; i++) check(!StaffRaises.taken(z, StaffRaises.ROLE_CASHIER, StaffRaises.uniqueName(z, StaffRaises.ROLE_CASHIER, w.random)), "unique hire name");
        // fired with a big raise, then a new hire with the same name before the next paid day: a fresh record
        z.addCashier("Selftest Dora");
        StaffRaises.daily(server, z, day, w.random);
        String dk = StaffRaises.key(StaffRaises.ROLE_CASHIER, "Selftest Dora");
        StaffRaises.Mood dora = z.staffMood.get(dk);
        check(dora != null, "Dora has a record");
        dora.bonusPct = 40;
        dora.declines = 1;
        String fired = z.removeCashier(z.lastCashierSlot());
        StaffRaises.forget(server, z, StaffRaises.ROLE_CASHIER, fired);
        check("Selftest Dora".equals(fired) && !z.staffMood.containsKey(dk), "fired: record dropped at once");
        z.addCashier("Selftest Dora");
        StaffRaises.daily(server, z, day, w.random);
        dora = z.staffMood.get(dk);
        check(dora != null && dora.bonusPct == 0 && dora.declines == 0, "a same-name hire starts fresh");
        // a removed partner's copy is closed when they try to answer
        for (StaffRaises.Mood m : z.staffMood.values()) { m.nextAskDay = day + 100; }
        check(z.staffMood.values().stream().noneMatch(StaffRaises.Mood::pending), "no open request before Dora's");
        dora.nextAskDay = day;
        StaffRaises.daily(server, z, day, w.random);
        check(dora.pending(), "Dora asked");
        PhoneMessages.Msg dO = request(server, owner), dP = request(server, partner);
        check(dO != null && dP != null, "both got Dora's request");
        z.partners.remove(partner);
        check(StaffRaises.answer(server, partner, "selftest-partner", 1, dP.id, "accept", 0.5).equals("denied")
                && StaffRaises.ST_GONE.equals(dP.extra.getString("st")) && dO.extra.getString("st").isEmpty(), "removed partner: their copy closed, the owner's still open");
        // closed day: the daily wage step does not run, the expiry does
        z.closed = true;
        dora.declines = 0;
        StaffRaises.expireOverdue(server, z, dora.pendingExp + 1, w.random);
        check(!dora.pending() && !dO.extra.getString("st").isEmpty(), "a request expires on a closed day too");
        z.closed = false;
        // a late answer counts as ignored (no raise)
        if (z.staffMood.containsKey(dk)) {
            dora.declines = 0;
            dora.nextAskDay = day;
            StaffRaises.daily(server, z, day, w.random);
            check(dora.pending(), "Dora asked again");
            PhoneMessages.Msg late = request(server, owner);
            dora.pendingExp = day - 1;
            String res = StaffRaises.answer(server, owner, "selftest-owner", 1, late.id, "accept", 0.5);
            check((res.equals(StaffRaises.ST_EXPIRED) || res.equals(StaffRaises.ST_QUIT)) && !dora.pending() && dora.bonusPct == 0, "late answer = ignored (" + res + ")");
        }
        // pay tag for the phone: each employee's real wage
        net.minecraft.nbt.CompoundTag pay = StaffRaises.payTag(z);
        StaffRaises.Mood ana = z.staffMood.get(StaffRaises.key(StaffRaises.ROLE_CASHIER, "Selftest Ana"));
        check(ana == null || pay.getCompound(StaffRaises.key(StaffRaises.ROLE_CASHIER, "Selftest Ana")).getLong("w") == StaffRaises.wageOf(ShopServer.CASHIER_WAGE, ana.bonusPct),
                "phone pay tag has the raised wage");
        return "unique names, fire/rehire, removed partner, closed-day expiry, late answer ok";
    }

    /** The newest pending raise request in that inbox. */
    private static PhoneMessages.Msg request(MinecraftServer server, UUID who) {
        for (PhoneMessages.Msg m : PhoneMessages.inbox(server, who))
            if (StaffRaises.KIND.equals(m.kind) && m.extra.getString("st").isEmpty()) return m;
        return null;
    }
}
