package dev.tcgshop.lategame.auction;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.CollectorsConfig;
import dev.tcgshop.ptcg.PtcgCards;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * 2.7.2 selftest "auctions": a catalogue drawn on a state of its own has every lot with a real, valuable card (1.3-2.7.1
 * looked the cards up without "/cards/" and never found one), and the duel card map covers the sets of API 1.0+.
 */
public final class AuctionSelfTest {
    private AuctionSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("auctions: " + what);
    }

    public static void run(ServerLevel w) {
        MinecraftServer server = w.getServer();
        AuctionState st = new AuctionState();
        long now = GrailAuctions.now(server), t0 = System.nanoTime();
        check(GrailAuctions.draw(server, st, now), "no catalogue was drawn");
        long ms = (System.nanoTime() - t0) / 1_000_000;
        check(st.lots.size() == CollectorsConfig.INSTANCE.auctionLots, st.lots.size() + " lots");
        check(st.nextAt > now, "no next catalogue");
        for (AuctionState.Lot l : st.lots) {
            check(CardInfo.isCard(l.card), "a lot is not a card: " + l.card);
            check(l.open(now) && l.ends <= st.nextAt, "lot " + l.id + " ends at " + l.ends);
            check(l.market > 1 && l.start > 0 && !l.npcs.isEmpty(), "lot " + l.id + " has no value or bidders");
            check(l.graded == dev.tcgshop.grading.Grading.isGraded(l.card), "lot " + l.id + " grade");
            AuctionState.Lot r = AuctionState.Lot.read(l.write(w.registryAccess()), w.registryAccess());
            check(CardInfo.id(r.card).equals(CardInfo.id(l.card)) && r.ends == l.ends && r.npcs.size() == l.npcs.size(), "lot " + l.id + " save");
        }
        String[][] map = {{"bw3/cards/92", "N NVI"}, {"bw5/cards/96", "N DEX"}, {"sm12/cards/200", "N's Resolve CEC"}, {"jtogether/cards/jtg153", "N's PP Up JTG"},
                {"svp/cards/189", "N's Zorua SVP"}, {"mep/cards/031", "N's Zekrom MEP"}, {"ascended/cards/asc296", "N's Zekrom M2a"}};
        for (String[] m : map) check(m[1].equals(PtcgCards.engineName("masterball:" + m[0])), m[0] + " plays as " + PtcgCards.engineName("masterball:" + m[0]));
        check(PtcgCards.mapped() > 15_000, "only " + PtcgCards.mapped() + " cards play in duels");
        TcgShop.LOGGER.info("[selftest] auctions: {} lots in {} ms (best {}); {} cards play in duels", st.lots.size(), ms, st.lots.get(0).card.getHoverName().getString(), PtcgCards.mapped());
    }
}
