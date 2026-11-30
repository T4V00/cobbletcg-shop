package dev.tcgshop.trade;

import dev.tcgshop.TcgShop;
import java.util.ArrayList;
import java.util.List;

/**
 * 1.2 group D selftest "trade_filters": the card picker filters of the trade screens (search with accents and several
 * words, set, rarity family, kind, price range, owned / missing, duplicates, graded / ungraded and grade range, print
 * variant, every sort), the saved state round trip (and broken text), the kind heuristic, the fairness meter and the
 * Wandering Collector auto-fill (reaches the minimum with duplicates first, never more than the limit, gives as little as
 * it can).
 */
public final class CardFilterSelfTest {
    private CardFilterSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("trade_filters: " + what);
    }

    private static CardFilter.Facts card(String name, String set, String setName, int rank, String family, int kind, long price, int owned,
                                         int grade, String variant, int year, int number, int order) {
        String rarity = rank == 16 ? "special_illustration_rare" : rank == 14 ? "shiny_ultra_rare" : family; // a few exact rarities for the rarity filter
        return new CardFilter.Facts(name, family + " " + variant, set, setName, rank, family, kind, price, owned, grade, variant, year, number, order, rarity);
    }

    public static void run() {
        List<CardFilter.Facts> all = new ArrayList<>();
        all.add(card("Pikachu", "sv1", "Scarlet & Violet", 1, "common", CardFilter.KIND_POKEMON, 120, 0, 0, "standard", 2023, 25, 0));
        all.add(card("Charizard ex", "obf", "Obsidian Flames", 14, "ultra_rare", CardFilter.KIND_POKEMON, 95_000, 1, 0, "standard", 2023, 125, 1));
        all.add(card("Flabébé", "sv1", "Scarlet & Violet", 1, "common", CardFilter.KIND_POKEMON, 50, 3, 0, "reverse_holo", 2023, 90, 2));
        all.add(card("Ultra Ball", "base", "Base Set", 2, "rare", CardFilter.KIND_TRAINER, 4_000, 2, 0, "first_edition", 1999, 80, 3));
        all.add(card("Charizard", "base", "Base Set", 8, "rare", CardFilter.KIND_POKEMON, 900_000, 0, 85, "shadowless", 1999, 4, 4));
        all.add(card("Fire Energy", "sv1", "Scarlet & Violet", 0, "common", CardFilter.KIND_ENERGY, 10, 5, 0, "standard", 2023, 230, 5));
        all.add(card("Mew", "sv1", "Scarlet & Violet", 16, "special_illustration_rare", CardFilter.KIND_POKEMON, 40_000, 0, 42, "standard", 2024, 151, 6));

        CardFilter f = new CardFilter();
        check(f.apply(all, x -> x).size() == all.size(), "no filter shows everything in order");
        f.query = "charizard";
        check(names(f, all).equals("Charizard ex,Charizard"), "search by name");
        f.query = "CHAR base";
        check(names(f, all).equals("Charizard"), "several words, case-insensitive, set name");
        f.query = "flabebe";
        check(names(f, all).equals("Flabébé"), "accents ignored");
        f.query = "reverse";
        check(names(f, all).equals("Flabébé"), "search finds the variant text");
        f = new CardFilter();
        f.set = "base";
        check(names(f, all).equals("Ultra Ball,Charizard"), "set");
        f = new CardFilter();
        f.family = "common";
        check(names(f, all).equals("Pikachu,Flabébé,Fire Energy"), "rarity family");
        f = new CardFilter();
        f.rarity = "special_illustration_rare";
        check(names(f, all).equals("Mew") && f.activeCount() == 1, "exact rarity");
        f.family = "special_illustration_rare";
        f.rarity = "shiny_ultra_rare";
        check(names(f, all).isEmpty(), "exact rarity within a family");
        f = new CardFilter();
        f.kind = CardFilter.KIND_TRAINER;
        check(names(f, all).equals("Ultra Ball"), "kind");
        f = new CardFilter();
        f.priceMin = 100;
        f.priceMax = 50_000;
        check(names(f, all).equals("Pikachu,Ultra Ball,Mew"), "price range (inclusive)");
        f = new CardFilter();
        f.owned = CardFilter.OWN_MISSING;
        check(names(f, all).equals("Pikachu,Charizard,Mew"), "missing");
        f.owned = CardFilter.OWN_OWNED;
        check(names(f, all).equals("Charizard ex,Flabébé,Ultra Ball,Fire Energy"), "owned");
        f = new CardFilter();
        f.dupes = true;
        check(names(f, all).equals("Flabébé,Ultra Ball,Fire Energy"), "duplicates only");
        f = new CardFilter();
        f.graded = CardFilter.GRADED_ONLY;
        check(names(f, all).equals("Charizard,Mew"), "graded only");
        f.graded = CardFilter.GRADED_RAW;
        check(f.apply(all, x -> x).size() == 5, "ungraded only");
        f = new CardFilter();
        f.gradeMin = 50;
        check(names(f, all).equals("Charizard"), "grade range implies graded");
        f.gradeMin = 10;
        f.gradeMax = 49;
        check(names(f, all).equals("Mew"), "grade range upper bound");
        f = new CardFilter();
        f.variant = "shadowless";
        check(names(f, all).equals("Charizard"), "print variant");
        // combined
        f = new CardFilter();
        f.set = "sv1";
        f.owned = CardFilter.OWN_OWNED;
        f.priceMax = 100;
        check(names(f, all).equals("Flabébé,Fire Energy") && f.activeCount() == 3, "combined filters and their count");
        // sorts
        f = new CardFilter();
        f.sort = CardFilter.SORT_PRICE_DESC;
        check(names(f, all).startsWith("Charizard,Charizard ex,Mew"), "price high-low");
        f.sort = CardFilter.SORT_PRICE_ASC;
        check(names(f, all).startsWith("Fire Energy,Flabébé,Pikachu"), "price low-high");
        f.sort = CardFilter.SORT_RARITY;
        check(names(f, all).startsWith("Mew,Charizard ex,Charizard"), "rarity");
        f.sort = CardFilter.SORT_NAME;
        check(names(f, all).startsWith("Charizard,Charizard ex,Fire Energy,Flabébé,Mew"), "name");
        f.sort = CardFilter.SORT_SET;
        check(names(f, all).startsWith("Charizard,Ultra Ball,Charizard ex"), "set (then number)");
        f.sort = CardFilter.SORT_NEWEST;
        check(names(f, all).startsWith("Mew,Charizard ex"), "newest");
        // saved state
        f = new CardFilter();
        f.query = "a;b=c";
        f.set = "sv1";
        f.family = "rare";
        f.rarity = "holo_rare";
        f.kind = 2;
        f.priceMin = 10;
        f.priceMax = 900;
        f.owned = 2;
        f.dupes = true;
        f.graded = 1;
        f.gradeMin = 30;
        f.gradeMax = 90;
        f.variant = "reverse_holo";
        f.sort = 6;
        CardFilter r = CardFilter.decode(f.encode());
        check(r.query.equals("abc") && r.set.equals("sv1") && r.family.equals("rare") && r.rarity.equals("holo_rare") && r.kind == 2 && r.priceMin == 10 && r.priceMax == 900
                && r.owned == 2 && r.dupes && r.graded == 1 && r.gradeMin == 30 && r.gradeMax == 90 && r.variant.equals("reverse_holo") && r.sort == 6, "encode / decode");
        CardFilter bad = CardFilter.decode("k=99;o=x;gl=500;gh=1;pl=-7;zz=1;;=;o2=-3");
        check(bad.kind == 3 && bad.owned == 0 && bad.gradeMin == 10 && bad.gradeMax == 100 && bad.priceMin == -1 && bad.sort == 0, "broken text falls back");
        r.reset();
        check(r.activeCount() == 0 && r.query.isEmpty() && r.sort == 6, "reset keeps the sort only");
        // kind heuristic
        check(CardFilter.kindOf("Fire Energy") == CardFilter.KIND_ENERGY && CardFilter.kindOf("Double Turbo Energy") == CardFilter.KIND_ENERGY
                && CardFilter.kindOf("Lightning Energy SVE") == CardFilter.KIND_ENERGY, "energy");
        check(CardFilter.kindOf("Professor's Research") == CardFilter.KIND_TRAINER && CardFilter.kindOf("Poké Ball") == CardFilter.KIND_TRAINER
                && CardFilter.kindOf("Boss's Orders") == CardFilter.KIND_TRAINER, "trainers");
        check(CardFilter.kindOf("Misty's Psyduck") == CardFilter.KIND_POKEMON && CardFilter.kindOf("Charizard ex") == CardFilter.KIND_POKEMON
                && CardFilter.kindOf("Pikachu") == CardFilter.KIND_POKEMON, "pokemon");

        // fairness meter (collector minimum 0.85)
        check(TradeMeter.verdict(80, 100, 0.85) == TradeMeter.Verdict.REFUSED, "below the minimum");
        check(TradeMeter.verdict(85, 100, 0.85) == TradeMeter.Verdict.GOOD_FOR_YOU, "at the minimum = good for you");
        check(TradeMeter.verdict(100, 100, 0.85) == TradeMeter.Verdict.FAIR && TradeMeter.verdict(110, 100, 0.85) == TradeMeter.Verdict.FAIR, "fair band");
        check(TradeMeter.verdict(150, 100, 0.85) == TradeMeter.Verdict.GOOD_FOR_THEM, "good for them");
        check(TradeMeter.verdict(10, 100, 0) == TradeMeter.Verdict.GOOD_FOR_YOU, "player trades have no minimum");
        check(TradeMeter.verdict(0, 0, 0.85) == TradeMeter.Verdict.FAIR && TradeMeter.verdict(5, 0, 0) == TradeMeter.Verdict.GOOD_FOR_THEM, "empty sides");
        check(TradeMeter.needle(100, 100) == 0.5f && TradeMeter.needle(50, 100) == 0f && TradeMeter.needle(400, 100) == 1f
                && TradeMeter.needle(70, 100) < 0.5f, "needle");
        check(TradeMeter.minimumGive(1_000, 0.85) == 850 && TradeMeter.minimumGive(999, 0.85) == 850, "minimum give");

        // auto-fill
        long[] v = {500, 300, 2_000, 800, 100};
        boolean[] dup = {false, true, false, true, true};
        List<Integer> p = TradeMeter.autoFill(v, dup, 850, 5);
        check(sum(v, p) >= 850 && p.stream().allMatch(i -> dup[i]), "duplicates first when they suffice: " + p);
        p = TradeMeter.autoFill(v, dup, 1_500, 5);
        check(sum(v, p) >= 1_500, "falls back to the other cards: " + p);
        check(sum(v, TradeMeter.autoFill(v, null, 450, 5)) == 500, "the cheapest single card that covers it");
        check(TradeMeter.autoFill(v, dup, 100_000, 2).size() <= 2, "never more than the limit");
        check(TradeMeter.autoFill(v, dup, 0, 3).isEmpty() && TradeMeter.autoFill(new long[0], null, 10, 3).isEmpty(), "nothing to do");
        List<Integer> lean = TradeMeter.autoFill(new long[]{100, 100, 100, 1_000}, null, 1_000, 4);
        check(sum(new long[]{100, 100, 100, 1_000}, lean) == 1_000, "unneeded cards dropped: " + lean);
        // duplicates filling the give limit must not hide a valid offer (giveMax 1: a 10 duplicate vs a 200 card, target 100)
        List<Integer> one = TradeMeter.autoFill(new long[]{10, 200}, new boolean[]{true, false}, 100, 1);
        check(one.size() == 1 && one.get(0) == 1, "duplicates that cannot reach the target give way within the limit: " + one);
        List<Integer> two = TradeMeter.autoFill(new long[]{40, 30, 90, 500}, new boolean[]{true, true, false, false}, 120, 2);
        check(two.size() <= 2 && sum(new long[]{40, 30, 90, 500}, two) >= 120, "limit 2 with weak duplicates: " + two);
        // player trades: a confirmation only counts for the cards the player saw (TradeManager.sameOffer)
        net.minecraft.world.item.ItemStack a = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.PAPER);
        net.minecraft.world.item.ItemStack b = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.MAP);
        check(TradeManager.sameOffer(a, a.copy()) && !TradeManager.sameOffer(a, b) && !TradeManager.sameOffer(a, net.minecraft.world.item.ItemStack.EMPTY),
                "a swapped card is not the one confirmed");
        TcgShop.LOGGER.info("[selftest] trade_filters: {} filter / sort checks, meter and auto-fill ok", 39);
    }

    private static String names(CardFilter f, List<CardFilter.Facts> all) {
        StringBuilder b = new StringBuilder();
        for (CardFilter.Facts x : f.apply(all, y -> y)) {
            if (b.length() > 0) b.append(',');
            b.append(x.name());
        }
        return b.toString();
    }

    private static long sum(long[] v, List<Integer> p) {
        long s = 0;
        for (int i : p) s += v[i];
        return s;
    }
}
