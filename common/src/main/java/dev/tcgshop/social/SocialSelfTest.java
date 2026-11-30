package dev.tcgshop.social;

import dev.tcgshop.TcgShop;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 1.2 group D selftest (/tcgshop debug selftest, steps "pack_spectate" and "tournaments"): pack-opening spectators,
 * tournament fees, escrow payout / refund math (money in = money out, never a second payout or a duplicated card
 * prize), save round trip and brackets of 4 and 8 played with AI only, through the real server-side runner. Uses fake
 * offline players: their payouts land in the owed ledger, which is checked and then cleaned up.
 */
public final class SocialSelfTest {
    private SocialSelfTest() {}

    public static void spectators() {
        TcgShop.LOGGER.info("[selftest] pack_spectate: {}", dev.tcgshop.pack.PackSpectators.selfTest());
    }

    public static void tournaments(ServerLevel w) {
        MinecraftServer server = w.getServer();
        double[] rates = {0.25, 0.18, 0.10};
        // ---- fees
        check(Tournament.fee(10_000, 0, 4, rates, 100, 5_000_000) == 2_500, "easy 4-seat fee");
        check(Tournament.fee(10_000, 0, 8, rates, 100, 5_000_000) == 1_250, "easy 8-seat fee");
        check(Tournament.fee(10_000, 2, 4, rates, 100, 5_000_000) == 1_000, "hard 4-seat fee");
        check(Tournament.fee(10_000, 1, 4, rates, 100, 5_000_000) == 1_800, "medium 4-seat fee");
        check(Tournament.fee(100, 2, 8, rates, 100, 5_000_000) == 100, "minimum fee");
        check(Tournament.fee(1_000_000_000L, 0, 4, rates, 100, 5_000_000) == 5_000_000, "maximum fee");
        check(Tournament.fee(-50, 0, 4, rates, 0, 10) == 0, "negative prize");

        // ---- settlement: a player (not the host) wins a money prize
        UUID host = UUID.randomUUID(), p1 = UUID.randomUUID(), p2 = UUID.randomUUID(), p3 = UUID.randomUUID();
        Tournament t = money(host, 20_000, 4, 0);
        t.seats.add(seat(p1, 5_000));
        t.seats.add(seat(p2, 5_000));
        t.seats.add(seat(p3, 5_000));
        t.winner = 2;
        Tournament.Settlement s = t.settle(0.8);
        check(s.money().getOrDefault(p2, 0L) == 20_000, "winner gets the prize");
        check(s.money().getOrDefault(host, 0L) == 12_000, "host gets 80 % of the fees");
        check(s.house() == 3_000, "house cut");
        check(s.paidOut() + s.house() == t.escrowMoney(), "settle conserves the escrow");
        check(!s.money().containsKey(p1) && !s.money().containsKey(p3), "losers get nothing back");
        // an AI winner sends the prize back to the host, but the host gets no fee share: the entrants get it back
        t.seats.add(Tournament.Seat.bot("Bot", 1));
        t.winner = 4;
        s = t.settle(0.8);
        check(s.money().getOrDefault(host, 0L) == 20_000 && s.paidOut() + s.house() == t.escrowMoney(), "AI winner: prize back to the host, no fee share");
        check(s.money().getOrDefault(p1, 0L) == 4_000 && s.money().getOrDefault(p3, 0L) == 4_000 && s.house() == 3_000, "AI winner: 80 % of each fee refunded");
        // odd fees: floor for the host, the cent-like remainder is the house's (never more than the escrow)
        Tournament odd = money(host, 1_000, 4, 0);
        odd.seats.add(seat(p1, 333));
        odd.seats.add(seat(p2, 333));
        odd.winner = 0;
        s = odd.settle(0.7);
        check(s.money().get(host) == 1_000 + 466 && s.house() == 200 && s.paidOut() + s.house() == odd.escrowMoney(), "odd fee split");
        // refund: every fee back, prize to the host, nothing for the house
        Tournament.Settlement r = t.refund();
        check(r.money().get(p1) == 5_000 && r.money().get(p2) == 5_000 && r.money().get(p3) == 5_000, "fees refunded");
        check(r.money().get(host) == 20_000 && r.house() == 0 && r.paidOut() == t.escrowMoney(), "refund conserves the escrow");
        // card prize: goes to the winner once; after it left escrow nobody can get it again
        Tournament c = new Tournament();
        c.host = host;
        c.cardPrize = true;
        c.prizeCard = new ItemStack(Items.PAPER);
        c.prizeValue = 4_000;
        c.seats.add(seat(host, 0));
        c.seats.add(seat(p1, 1_000));
        c.winner = 1;
        check(p1.equals(c.settle(0.8).cardTo()) && host.equals(c.refund().cardTo()), "card prize routing");
        c.released = true;
        check(c.settle(0.8).cardTo() == null && c.refund().cardTo() == null, "a released card prize is never paid twice");

        // ---- save round trip
        Tournament back = Tournament.read(t.write(server.registryAccess()), server.registryAccess());
        check(back.seats.size() == t.seats.size() && back.feesHeld() == t.feesHeld() && back.prizeMoney == t.prizeMoney && back.host.equals(host), "save round trip");
        Tournament cb = Tournament.read(c.write(server.registryAccess()), server.registryAccess());
        check(cb.prizeCard.is(Items.PAPER) && cb.released, "card prize saved");

        // ---- pure bracket progression (AI only)
        Random rnd = new Random(7);
        for (int size : Tournament.SIZES) {
            Tournament b = money(UUID.randomUUID(), 5_000, size, 1);
            b.seats.clear();
            b.begin(rnd, List.of(Tournaments.AI_NAMES), 1, 0, 100, 0);
            check(b.seats.size() == size && b.humans() == 0 && b.duels.size() == size / 2, "bracket " + size + " filled");
            int rounds = 0;
            while (b.state == Tournament.State.RUNNING && rounds < 10) {
                for (Tournament.Duel d : b.duels) b.decide(d, rnd.nextBoolean() ? d.a : d.b, false);
                b.advance(0, 100, 0);
                rounds++;
            }
            check(b.state == Tournament.State.FINISHED && rounds == b.totalRounds() && b.winner >= 0, "bracket " + size + " finished in " + rounds);
            for (int k = 0; k < b.rounds.size(); k++) check(b.rounds.get(k).length == size >> k, "round " + k + " size");
        }

        // ---- the real server runner: all-AI bracket, a walkover and a cancel, payouts into the owed ledger
        Tournaments data = Tournaments.get(server);
        SocialConfig cfg = SocialConfig.INSTANCE;
        int oldAi = cfg.tournamentAiMatchSeconds;
        List<UUID> fake = new ArrayList<>(List.of(host, p1, p2, p3));
        try {
            cfg.tournamentAiMatchSeconds = 0;
            long now = server.overworld().getGameTime();
            // 8 seats, nobody but AI duelists: decided and paid in one pass
            UUID h2 = UUID.randomUUID();
            fake.add(h2);
            Tournament ai = money(h2, 7_000, 8, 2);
            ai.seats.clear();
            ai.begin(new Random(3), List.of(Tournaments.AI_NAMES), 2, now, 0, 0);
            data.process(server, ai);
            check(ai.state == Tournament.State.FINISHED, "AI-only bracket finished by the runner");
            check(data.owedMoney.getOrDefault(h2, 0L) == 7_000, "AI won: the prize went back to the (offline) host");
            check(ai.escrowMoney() == 0, "escrow empty after the payout");
            data.cancel(server, ai, "tcgshop.tour.why.host_cancel"); // finished: must do nothing
            check(data.owedMoney.getOrDefault(h2, 0L) == 7_000, "no refund after the end");

            // 4 seats: an offline player who never starts their match loses by walkover; fees split host / house
            UUID h3 = UUID.randomUUID(), pl = UUID.randomUUID();
            fake.add(h3);
            fake.add(pl);
            Tournament wo = money(h3, 3_000, 4, 0);
            wo.seats.clear();
            wo.seats.add(seat(pl, 750));
            wo.begin(new Random(5), List.of(Tournaments.AI_NAMES), 0, now, 0, 0);
            long escrow = wo.escrowMoney();
            data.process(server, wo);
            check(wo.state == Tournament.State.FINISHED, "walkover bracket finished");
            check(wo.winner != wo.seatOf(pl), "the no-show player did not win");
            long hostGot = data.owedMoney.getOrDefault(h3, 0L), plGot = data.owedMoney.getOrDefault(pl, 0L);
            long woBack = (long) Math.floor(750 * cfg.tournamentHostFeeShare); // an AI won: the host's share goes back to the entrant
            check(hostGot == 3_000 && plGot == woBack, "walkover payouts");
            check(hostGot + plGot + (750 - woBack) == escrow, "walkover conserves the escrow");

            // a player who leaves while ready is no longer ready: the side that stays online and ready gets the walkover
            UUID ra = UUID.randomUUID(), rb = UUID.randomUUID();
            Tournament rt = money(ra, 1_000, 4, 0);
            rt.seats.add(seat(rb, 250));
            rt.state = Tournament.State.RUNNING;
            Tournament.Duel rd = new Tournament.Duel();
            rd.a = 0;
            rd.b = 1;
            rd.readyA = rd.readyB = true;
            rt.duels.add(rd);
            data.clearReady(rt, rb);
            check(rd.readyA && !rd.readyB, "leaving clears only the leaver's ready flag");
            rd.status = Tournament.PLAYING;
            rd.readyA = true;
            data.clearReady(rt, ra);
            check(rd.readyA, "a match already playing is left alone");

            // cancel before the start: everyone refunded once
            UUID h4 = UUID.randomUUID(), q1 = UUID.randomUUID(), q2 = UUID.randomUUID();
            fake.add(h4);
            fake.add(q1);
            fake.add(q2);
            Tournament open = money(h4, 9_000, 4, 1);
            open.seats.add(seat(q1, 1_620));
            open.seats.add(seat(q2, 1_620));
            data.cancel(server, open, "tcgshop.tour.why.host_cancel");
            data.cancel(server, open, "tcgshop.tour.why.host_cancel"); // twice: nothing more
            check(open.state == Tournament.State.CANCELLED, "cancelled");
            check(data.owedMoney.getOrDefault(q1, 0L) == 1_620 && data.owedMoney.getOrDefault(q2, 0L) == 1_620, "fees refunded once");
            check(data.owedMoney.getOrDefault(h4, 0L) == 9_000 && open.escrowMoney() == 0, "prize returned once");

            // a card prize cancelled while its host is offline waits in the ledger as ONE card
            UUID h5 = UUID.randomUUID();
            fake.add(h5);
            Tournament cardT = new Tournament();
            cardT.host = h5;
            cardT.cardPrize = true;
            cardT.prizeCard = new ItemStack(Items.PAPER);
            cardT.prizeValue = 500;
            cardT.seats.add(seat(h5, 0));
            data.cancel(server, cardT, "tcgshop.tour.why.restart");
            data.cancel(server, cardT, "tcgshop.tour.why.restart");
            check(data.owedCards.getOrDefault(h5, List.of()).size() == 1 && cardT.released, "card prize returned once");
        } finally {
            cfg.tournamentAiMatchSeconds = oldAi;
            for (UUID u : fake) { data.owedMoney.remove(u); data.owedCards.remove(u); }
            data.setDirty();
        }
        TcgShop.LOGGER.info("[selftest] tournaments: fees, settle/refund conservation, card escrow, save, brackets 4/8, runner (AI-only, walkover, leaver not ready, cancel), AI winner fee refund OK");
    }

    private static Tournament money(UUID host, long prize, int size, int diff) {
        Tournament t = new Tournament();
        t.host = host;
        t.hostName = "Host";
        t.size = size;
        t.difficulty = diff;
        t.prizeMoney = prize;
        t.prizeValue = prize;
        t.seats.add(seat(host, 0));
        return t;
    }

    private static Tournament.Seat seat(UUID u, long paid) {
        Tournament.Seat s = new Tournament.Seat();
        s.player = u;
        s.name = u.toString().substring(0, 6);
        s.paid = paid;
        return s;
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("tournaments: " + what);
    }
}
