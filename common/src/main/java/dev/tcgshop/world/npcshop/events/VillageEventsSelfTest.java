package dev.tcgshop.world.npcshop.events;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/**
 * 2.2.0: selftest "village_events" (pure; touches no world state, needs no engine, Cobblemon or CobbleDollars):
 * rotation math (deterministic, event and format shares), fee / prize tables per format, VillageEventState NBT round
 * trip, entrant transitions (register → win / lose → Last Chance → refund on a match that never started → champion),
 * one payout per player per event through the real match hook path (fake outcome sequence, offline fake player: the
 * money lands in the pending map), the hook outcome mapping, opponents resolving to pool decks for Standard / Pocket /
 * Expanded, the trophy stack, and every lang key in en_us and es_es.
 */
public final class VillageEventsSelfTest {
    private VillageEventsSelfTest() {}

    public static String run(ServerLevel world, BlockPos base) {
        try {
            StringBuilder out = new StringBuilder();
            String r;
            if (!(r = rotation()).startsWith("ok")) return "FAIL rotation: " + r;
            out.append(r);
            if (!(r = tables()).startsWith("ok")) return "FAIL tables: " + r;
            if (!(r = nbt(world)).startsWith("ok")) return "FAIL nbt: " + r;
            if (!(r = transitions()).startsWith("ok")) return "FAIL transitions: " + r;
            if (!(r = hookPaysOnce(world.getServer())).startsWith("ok")) return "FAIL hook: " + r;
            if (!(r = opponents()).startsWith("ok")) return "FAIL opponents: " + r;
            out.append(" · ").append(r);
            if (!(r = trophy()).startsWith("ok")) return "FAIL trophy: " + r;
            if (!(r = lang()).startsWith("ok")) return "FAIL lang: " + r;
            out.append(" · ").append(r).append(" · ").append(VillageEvents.Bridges.describe());
            return "ok " + out;
        } catch (Throwable t) {
            dev.tcgshop.TcgShop.LOGGER.error("[selftest] village_events crashed", t);
            return "FAIL " + t;
        }
    }

    // ------------------------------------------------------------------ rotation

    static String rotation() {
        VillageEventsConfig c = VillageEventsConfig.defaults();
        int seeds = 2000, days = 90, live = 0, total = 0, events = 0, pocket = 0, expanded = 0, standard = 0;
        for (int s = 0; s < seeds; s++) {
            long seed = s * 0x5DEECE66DL + 11;
            String id = "shop" + s;
            VillageEvent.Plan prev = null;
            for (long day = 0; day < days; day++) {
                VillageEvent.Plan a = VillageEvent.plan(id, seed, day, c), b = VillageEvent.plan(id, seed, day, c);
                if (a == null ? b != null : !a.equals(b)) return "FAIL not deterministic at seed " + s + " day " + day;
                total++;
                if (a == null) continue;
                live++;
                if (day < a.startDay() || day >= a.endDay() || a.endDay() - a.startDay() != c.durationDays) return "FAIL days " + a;
                if (Math.floorDiv(a.startDay(), (long) c.everyDays) != a.window()) return "FAIL start outside its window " + a;
                if (prev == null || !prev.id().equals(a.id())) {
                    events++;
                    switch (a.format()) {
                        case "pocket" -> pocket++;
                        case "expanded" -> expanded++;
                        case "standard" -> standard++;
                        default -> { return "FAIL format " + a.format(); }
                    }
                }
                prev = a;
            }
        }
        double liveShare = live / (double) total, want = c.eventChance * c.durationDays / c.everyDays;
        if (Math.abs(liveShare - want) > 0.02) return "FAIL live share " + liveShare + " want " + want;
        double ex = expanded / (double) events, po = pocket / (double) events, st = standard / (double) events;
        double wantPo = (1 - c.expandedShare) * c.pocketShare;
        if (Math.abs(ex - c.expandedShare) > 0.02 || Math.abs(po - wantPo) > 0.025 || Math.abs(st - (1 - c.expandedShare - wantPo)) > 0.025)
            return "FAIL format shares exp " + ex + " pocket " + po + " std " + st;
        // disabled = nothing; next() finds a coming event; a window plan is stable
        VillageEventsConfig off = VillageEventsConfig.defaults();
        off.enabled = false;
        if (VillageEvent.plan("x", 1, 5, off) != null) return "FAIL disabled config still plans";
        VillageEvent.Plan n = VillageEvent.next("x", 42, 10, c);
        if (n == null || n.endDay() <= 10) return "FAIL next " + n;
        // the plan of a day inside a window equals the window plan
        VillageEvent.Plan w = VillageEvent.windowPlan("x", 42, n.window(), c);
        if (w == null || !w.equals(n)) return "FAIL window plan " + w + " vs " + n;
        return String.format(java.util.Locale.ROOT, "ok %d events, live %.3f, std/pocket/exp %.2f/%.2f/%.2f", events, liveShare, st, po, ex);
    }

    // ------------------------------------------------------------------ tables

    static String tables() {
        VillageEventsConfig c = VillageEventsConfig.defaults();
        if (c.fee("standard") != 25_000 || c.fee("pocket") != 15_000 || c.fee("expanded") != 35_000) return "FAIL fees " + c.fees;
        long[][] want = {{15_000, 60_000, 300_000}, {9_000, 36_000, 180_000}, {19_500, 78_000, 390_000}};
        for (int f = 0; f < 3; f++)
            for (int wins = 1; wins <= 3; wins++)
                if (c.prize(VillageEventsConfig.FORMATS[f], wins) != want[f][wins - 1])
                    return "FAIL prize " + VillageEventsConfig.FORMATS[f] + " " + wins + " = " + c.prize(VillageEventsConfig.FORMATS[f], wins);
        if (c.prize("standard", 0) != 0) return "FAIL prize for 0 wins";
        if (c.lastChanceFee("standard") != 12_500 || c.lastChanceFee("pocket") != 7_500) return "FAIL last chance fee";
        if (c.level(1) != 3 || c.level(2) != 3 || c.level(3) != 4) return "FAIL levels";
        // they pay a lot: the champion's prize is well above the fee in every format
        for (String f : VillageEventsConfig.FORMATS) if (c.prize(f, 3) < 8 * c.fee(f)) return "FAIL champion prize too low in " + f;
        return "ok";
    }

    // ------------------------------------------------------------------ NBT

    static String nbt(ServerLevel world) {
        VillageEventState st = new VillageEventState();
        VillageEvent ev = new VillageEvent("shopA@7", "shopA", "pocket", 7, 21, 22);
        ev.dim = "minecraft:overworld";
        ev.nameKey = "tcgshop.lcs.name.test";
        ev.anchor = new BlockPos(10, 64, -20).asLong();
        ev.announced = true;
        ev.signed = true;
        ev.opponents.add(new VillageEvent.Opponent("Mira", "pk_mewtwo_gardevoir", "Mewtwo ex / Gardevoir", 3));
        ev.opponents.add(new VillageEvent.Opponent("Kai", "", "", 3));
        ev.opponents.add(new VillageEvent.Opponent("Lena", "pk_pikachu_zebstrika", "Pikachu ex / Zebstrika", 4));
        UUID a = new UUID(1, 2), b = new UUID(3, 4);
        VillageEvent.Entry ea = ev.register(a, 15_000);
        ea.wins = 2;
        ea.lost = true;
        ea.retried = true;
        ea.inMatch = true; // not saved
        VillageEvent.Entry eb = ev.register(b, 15_000);
        eb.paidOut = true;
        eb.prize = 9_000;
        st.put(ev);
        st.addCup(a, "expanded");
        st.addCup(a, "expanded");
        st.addPending(b, 123_456);
        st.visit("shopA", a);
        st.lastPhoneDay.put(a, 21L);
        CompoundTag t1 = st.save(new CompoundTag(), world.registryAccess());
        VillageEventState back = VillageEventState.fromNbt(t1.copy(), world.registryAccess());
        CompoundTag t2 = back.save(new CompoundTag(), world.registryAccess());
        if (!t1.equals(t2)) return "FAIL round trip differs";
        VillageEvent ev2 = back.event("shopA");
        if (ev2 == null || !ev2.id.equals("shopA@7") || ev2.opponents.size() != 3 || !"Lena".equals(ev2.opponents.get(2).name())) return "FAIL event fields";
        VillageEvent.Entry ea2 = ev2.entrants.get(a);
        if (ea2 == null || ea2.wins != 2 || !ea2.lost || !ea2.retried || ea2.inMatch) return "FAIL entry fields (inMatch must not survive a restart)";
        if (back.cups(a, "expanded") != 2 || back.cups(a, "pocket") != 0 || back.pending.getOrDefault(b, 0L) != 123_456 || !back.visited("shopA", a))
            return "FAIL player maps";
        // an old / partial tag loads with defaults
        VillageEventState empty = VillageEventState.fromNbt(new CompoundTag(), world.registryAccess());
        if (!empty.events.isEmpty() || !empty.cups.isEmpty()) return "FAIL empty tag";
        return "ok";
    }

    // ------------------------------------------------------------------ entrant transitions

    static String transitions() {
        VillageEvent ev = new VillageEvent("s@1", "s", "standard", 1, 3, 4);
        UUID p = new UUID(5, 6);
        VillageEvent.Entry e = ev.register(p, 25_000);
        if (e == null || ev.register(p, 25_000) != null) return "FAIL double registration";
        // not in a match: results are ignored
        if (VillageEvent.apply(e, VillageEvent.WIN, true).step() != VillageEvent.Step.IGNORED || e.wins != 0) return "FAIL result without a match";
        e.inMatch = true;
        if (VillageEvent.apply(e, VillageEvent.WIN, true).step() != VillageEvent.Step.CONTINUE || e.wins != 1 || e.inMatch) return "FAIL win 1";
        e.inMatch = true;
        if (VillageEvent.apply(e, VillageEvent.NO_RESULT, true).step() != VillageEvent.Step.REPLAY || e.wins != 1 || e.lost) return "FAIL draw";
        e.inMatch = true;
        if (VillageEvent.apply(e, VillageEvent.LOSS, true).step() != VillageEvent.Step.RETRY_OFFERED || !e.lost || e.canPlay()) return "FAIL loss 1";
        if (!VillageEvent.retry(e, 12_500, true) || e.lost || !e.retried || e.paid != 37_500) return "FAIL retry";
        if (VillageEvent.retry(e, 12_500, true)) return "FAIL second retry while still in";
        e.inMatch = true;
        VillageEvent.Result rf = VillageEvent.apply(e, VillageEvent.NOT_STARTED, true);
        if (rf.step() != VillageEvent.Step.REFUNDED || rf.refund() != 12_500 || rf.removeEntry() || !e.lost || e.retried || e.paid != 25_000)
            return "FAIL last chance refund " + rf;
        if (!VillageEvent.retry(e, 12_500, true)) return "FAIL retry after refund";
        e.inMatch = true;
        if (VillageEvent.apply(e, VillageEvent.WIN, true).step() != VillageEvent.Step.CONTINUE || e.wins != 2) return "FAIL win 2";
        e.inMatch = true;
        if (VillageEvent.apply(e, VillageEvent.WIN, true).step() != VillageEvent.Step.CHAMPION || !e.champion() || e.canPlay()) return "FAIL champion";
        VillageEventsConfig c = VillageEventsConfig.defaults();
        if (VillageEvent.settle(e, ev.format, c) != 300_000 || VillageEvent.settle(e, ev.format, c) != -1) return "FAIL champion paid once";
        // a second loss after the Last Chance eliminates
        VillageEvent.Entry f = ev.register(new UUID(7, 8), 25_000);
        f.inMatch = true;
        VillageEvent.apply(f, VillageEvent.LOSS, true);
        VillageEvent.retry(f, 12_500, true);
        f.inMatch = true;
        if (VillageEvent.apply(f, VillageEvent.LOSS, true).step() != VillageEvent.Step.ELIMINATED || f.canRetry(true)) return "FAIL second loss";
        if (VillageEvent.settle(f, ev.format, c) != 0) return "FAIL 0-win prize";
        // the first match never started: full refund and the registration is undone
        VillageEvent.Entry g = ev.register(new UUID(9, 10), 25_000);
        g.inMatch = true;
        VillageEvent.Result rg = VillageEvent.apply(g, VillageEvent.NOT_STARTED, true);
        if (rg.step() != VillageEvent.Step.REFUNDED || rg.refund() != 25_000 || !rg.removeEntry()) return "FAIL entry refund " + rg;
        // no Last Chance configured: a loss eliminates at once
        VillageEvent.Entry h = ev.register(new UUID(11, 12), 25_000);
        h.inMatch = true;
        if (VillageEvent.apply(h, VillageEvent.LOSS, false).step() != VillageEvent.Step.ELIMINATED || VillageEvent.retry(h, 1, false)) return "FAIL no last chance";
        // hook outcome mapping (PtcgDuels.startAi PvpMatchHook)
        UUID me = new UUID(1, 1), other = new UUID(2, 2);
        if (VillageEvents.outcomeOf(me, me, 1) != VillageEvent.WIN || VillageEvents.outcomeOf(me, null, 1) != VillageEvent.LOSS
                || VillageEvents.outcomeOf(me, other, 1) != VillageEvent.LOSS || VillageEvents.outcomeOf(me, null, -1) != VillageEvent.NO_RESULT
                || VillageEvents.outcomeOf(me, null, -2) != VillageEvent.NOT_STARTED) return "FAIL outcome mapping";
        return "ok";
    }

    /** The real settle path with a fake outcome sequence pays exactly once (offline fake player: pending money). */
    static String hookPaysOnce(MinecraftServer server) {
        VillageEventsConfig c = VillageEventsConfig.defaults();
        c.lastChance = false;
        VillageEventState st = new VillageEventState(); // a private instance: the world's state is never touched
        VillageEvent ev = new VillageEvent("test@1", "test", "standard", 1, 0, Long.MAX_VALUE / 48_000L);
        st.put(ev);
        UUID who = UUID.nameUUIDFromBytes("tcgshop:selftest:vevent".getBytes(StandardCharsets.UTF_8));
        if (server.getPlayerList().getPlayer(who) != null) return "FAIL fake player online";
        VillageEvent.Entry e = ev.register(who, 25_000);
        int[] seq = {VillageEvent.WIN, VillageEvent.WIN, VillageEvent.WIN /* duplicate: no match running */, VillageEvent.LOSS, VillageEvent.LOSS};
        boolean[] running = {true, true, false, true, false};
        int round = 1;
        for (int i = 0; i < seq.length; i++) {
            e.inMatch = running[i];
            VillageEvent.Step s = VillageEvents.settleMatch(server, st, "test", "test@1", who, round, "Bot", seq[i], c);
            if (s == VillageEvent.Step.CONTINUE) round++;
        }
        long expected = VillageEventsConfig.INSTANCE.prize("standard", 2);
        long got = st.pending.getOrDefault(who, 0L);
        if (!e.paidOut || e.wins != 2 || got != expected) return "FAIL paid " + got + " want " + expected + " (wins " + e.wins + ")";
        VillageEvents.finish(server, st, ev); // the event ends: nothing more
        if (st.pending.getOrDefault(who, 0L) != expected) return "FAIL paid again at the end";
        // a match result for a replaced event is ignored
        if (VillageEvents.settleMatch(server, st, "test", "other@2", who, 1, "Bot", VillageEvent.WIN, c) != null) return "FAIL stale event id";
        // an entrant still playing when the event ends is paid by the hook afterwards (once)
        VillageEvent ev2 = new VillageEvent("test@2", "test2", "pocket", 2, 0, 1);
        st.put(ev2);
        UUID who2 = new UUID(77, 78);
        VillageEvent.Entry e2 = ev2.register(who2, 15_000);
        e2.inMatch = true;
        VillageEvents.finish(server, st, ev2);
        if (e2.paidOut) return "FAIL paid during a running match";
        VillageEvents.settleMatch(server, st, "test2", "test@2", who2, 1, "Bot", VillageEvent.WIN, c);
        long want2 = VillageEventsConfig.INSTANCE.prize("pocket", 1);
        if (!e2.paidOut || st.pending.getOrDefault(who2, 0L) != want2) return "FAIL late result after the end " + st.pending.get(who2);
        return "ok";
    }

    // ------------------------------------------------------------------ opponents

    static String opponents() {
        StringBuilder sb = new StringBuilder("ok decks");
        for (String f : VillageEventsConfig.FORMATS) {
            List<VillageOpponents.DeckRef> pool = VillageOpponents.pool(f);
            if (pool.size() < 3) return "FAIL pool of " + f + " has " + pool.size();
            Set<String> ids = new HashSet<>();
            int best = Integer.MAX_VALUE;
            for (VillageOpponents.DeckRef d : pool) {
                if (d.id().startsWith("gym_")) return "FAIL gym deck in pool " + d.id();
                if (!ids.add(d.id())) return "FAIL duplicate " + d.id();
                best = Math.min(best, d.tier());
            }
            for (long seed = 0; seed < 50; seed++) {
                List<VillageEvent.Opponent> o = VillageOpponents.pick(f, seed * 977, new int[]{3, 3, 4});
                if (o.size() != 3) return "FAIL pick size";
                Set<String> picked = new HashSet<>();
                for (VillageEvent.Opponent x : o) {
                    if (!ids.contains(x.deckId())) return "FAIL unknown deck " + x.deckId() + " in " + f;
                    if (!picked.add(x.deckId())) return "FAIL repeated deck " + x.deckId();
                    if (x.name().isBlank() || x.deckName().isBlank()) return "FAIL empty name";
                }
                if (o.get(2).level() != 4 || o.get(0).level() != 3) return "FAIL levels";
                int finalTier = -1;
                for (VillageOpponents.DeckRef d : pool) if (d.id().equals(o.get(2).deckId())) finalTier = d.tier();
                if (finalTier != best) return "FAIL final deck tier " + finalTier + " best " + best;
                if (!o.equals(VillageOpponents.pick(f, seed * 977, new int[]{3, 3, 4}))) return "FAIL pick not deterministic";
            }
            sb.append(' ').append(f).append('=').append(pool.size());
        }
        if (dev.tcgshop.ptcg.DeckPools.poolFiles() <= 0) return "FAIL DeckPools reads no deck files";
        return sb.toString();
    }

    // ------------------------------------------------------------------ trophy

    static String trophy() {
        VillageEvent ev = new VillageEvent("t@1", "t", "expanded", 1, 3, 4);
        ItemStack st = VillageEvents.trophy(ev, "Tester", 3);
        if (st.isEmpty()) return "FAIL no league_medal item";
        if (!st.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME) || !st.has(net.minecraft.core.component.DataComponents.LORE)
                || !st.has(net.minecraft.core.component.DataComponents.HIDE_ADDITIONAL_TOOLTIP)) return "FAIL trophy components";
        return "ok";
    }

    // ------------------------------------------------------------------ lang

    static final String[] KEYS = {
            "tcgshop.vevent.title", "tcgshop.vevent.format.standard", "tcgshop.vevent.format.pocket", "tcgshop.vevent.format.expanded",
            "tcgshop.vevent.rules.standard", "tcgshop.vevent.rules.pocket", "tcgshop.vevent.rules.expanded", "tcgshop.vevent.hosted",
            "tcgshop.vevent.ends", "tcgshop.vevent.ends_soon", "tcgshop.vevent.pill.pocket", "tcgshop.vevent.pill.tcg", "tcgshop.vevent.entrants",
            "tcgshop.vevent.bracket", "tcgshop.vevent.round_label", "tcgshop.vevent.deck_unknown", "tcgshop.vevent.prizes", "tcgshop.vevent.prize.w3",
            "tcgshop.vevent.prize.w2", "tcgshop.vevent.prize.w1", "tcgshop.vevent.prize.extras", "tcgshop.vevent.prize.extras_trophy",
            "tcgshop.vevent.fee", "tcgshop.vevent.retry_fee", "tcgshop.vevent.balance", "tcgshop.vevent.state.open", "tcgshop.vevent.state.progress",
            "tcgshop.vevent.state.in_match", "tcgshop.vevent.state.retry", "tcgshop.vevent.state.champion", "tcgshop.vevent.state.out",
            "tcgshop.vevent.record", "tcgshop.vevent.hint.deck.pocket", "tcgshop.vevent.hint.deck.paper", "tcgshop.vevent.hint.table",
            "tcgshop.vevent.hint.phone", "tcgshop.vevent.hint.elim", "tcgshop.vevent.hint.elim_no_retry", "tcgshop.vevent.hint.sneak",
            "tcgshop.vevent.hint.talk", "tcgshop.vevent.hint.continue", "tcgshop.vevent.hint.done", "tcgshop.vevent.btn.register",
            "tcgshop.vevent.btn.play", "tcgshop.vevent.btn.retry", "tcgshop.vevent.btn.cashout", "tcgshop.vevent.btn.shop", "tcgshop.vevent.btn.close",
            "tcgshop.vevent.sender", "tcgshop.vevent.sign.standard", "tcgshop.vevent.sign.pocket", "tcgshop.vevent.sign.expanded",
            "tcgshop.vevent.announce.chat", "tcgshop.vevent.announce.phone", "tcgshop.vevent.announce.champion",
            "tcgshop.vevent.keeper.call.0", "tcgshop.vevent.keeper.call.1", "tcgshop.vevent.keeper.call.2", "tcgshop.vevent.keeper.call.3",
            "tcgshop.vevent.keeper.welcome.0", "tcgshop.vevent.keeper.welcome.1", "tcgshop.vevent.keeper.welcome.2",
            "tcgshop.vevent.keeper.round.1", "tcgshop.vevent.keeper.round.2", "tcgshop.vevent.keeper.round.3",
            "tcgshop.vevent.keeper.champion.0", "tcgshop.vevent.keeper.champion.1", "tcgshop.vevent.keeper.champion.2",
            "tcgshop.vevent.msg.not_live", "tcgshop.vevent.msg.registered", "tcgshop.vevent.msg.retry", "tcgshop.vevent.msg.busy",
            "tcgshop.vevent.msg.no_money", "tcgshop.vevent.msg.round", "tcgshop.vevent.msg.win", "tcgshop.vevent.msg.next", "tcgshop.vevent.msg.lose",
            "tcgshop.vevent.msg.lose_retry", "tcgshop.vevent.msg.draw", "tcgshop.vevent.msg.refund", "tcgshop.vevent.msg.champion",
            "tcgshop.vevent.msg.prize", "tcgshop.vevent.msg.prize_box", "tcgshop.vevent.msg.prize_trophy", "tcgshop.vevent.msg.ended_payout",
            "tcgshop.vevent.msg.ended", "tcgshop.vevent.msg.no_prize", "tcgshop.vevent.msg.pending", "tcgshop.vevent.title.champion",
            "tcgshop.vevent.trophy.name", "tcgshop.vevent.trophy.shop", "tcgshop.vevent.trophy.who", "tcgshop.vevent.trophy.tip",
            // existing keys this part uses
            "tcgshop.lcs.sign.default", "tcgshop.sell.no_bank", "tcgshop.ptcg.ai_name.champion", "tcgshop.ptcg.ai_name.challenger",
            "tcgshop.ptcg.format.standard", "tcgshop.ptcg.format.pocket", "tcgshop.ptcg.format.expanded"};

    static String lang() {
        for (String file : new String[]{"en_us", "es_es"}) {
            JsonObject o;
            try (InputStream in = VillageEventsSelfTest.class.getResourceAsStream("/assets/tcgshop/lang/" + file + ".json")) {
                if (in == null) return "FAIL missing " + file;
                o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (Exception e) {
                return "FAIL reading " + file + ": " + e;
            }
            for (String k : KEYS) if (!o.has(k)) return "FAIL " + file + " lacks " + k;
        }
        return "ok " + KEYS.length + " keys x2";
    }
}
