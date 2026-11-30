package dev.tcgshop.pricing;

import dev.masterball.api.card.Rarity;
import dev.masterball.api.item.CardItems;
import dev.tcgshop.collection.BinderData;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/**
 * 1.4.0 (O, B6) selftest "price_caches" (/tcgshop debug selftest): the pricing memos give what the old code gave.
 * <ul>
 *   <li>PriceService.groupDots (format without NumberFormat) against the old NumberFormat formatter, edge values included;</li>
 *   <li>PriceService.baseUsd (memoized per id and revision) against the uncached formula for every card, twice;</li>
 *   <li>StandardPrices.unitCd, Ranking.binderValue, CardMuseum.setValue and MasterSets.masterValue (revision-keyed memos)
 *       against the uncached versions, then again after a market day change (the memos must be rebuilt) and after
 *       going back to the real day.</li>
 * </ul>
 */
public final class PriceCacheSelfTest {
    private PriceCacheSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("price_caches: " + what);
    }

    public static String run() {
        // formatting
        long[] edge = {0, 1, -1, 7, 12, 999, -999, 1000, -1000, 9999, 12345, 123456, 999_999, 1_000_000, -1234567, 98_765_432_100L,
                Long.MAX_VALUE, Long.MIN_VALUE, Long.MIN_VALUE + 1, Integer.MAX_VALUE, Integer.MIN_VALUE};
        int formats = 0;
        for (long v : edge) {
            check(PriceService.groupDots(v).equals(PriceService.groupDotsOld(v)), "format differs for " + v + ": " + PriceService.groupDots(v) + " vs " + PriceService.groupDotsOld(v));
            formats++;
        }
        java.util.Random r = new java.util.Random(2026);
        for (int k = 0; k < 2000; k++) {
            long v = k % 2 == 0 ? r.nextLong() : r.nextLong() % 10_000_000L;
            check(PriceService.groupDots(v).equals(PriceService.groupDotsOld(v)), "format differs for " + v);
            formats++;
        }

        // base USD memo
        int cards = 0;
        for (int pass = 0; pass < 2; pass++) {
            cards = 0;
            for (Item i : CardItems.cards()) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(i);
                Rarity rar = Rarity.of(id);
                check(Double.compare(PriceService.baseUsd(id, rar), PriceService.baseUsdUncached(id, rar)) == 0, "base USD differs for " + id);
                cards++;
            }
        }
        check(cards > 0, "no card items");

        // revision-keyed standard prices, before / after a market day change / back
        long day = PriceService.marketDay();
        String[] phases = {"today", "next day", "back"};
        long[] days = {day, day + 1, day};
        int units = 0, sets = 0, masters = 0;
        long valueToday = -1, valueNext = -1;
        try {
            for (int ph = 0; ph < phases.length; ph++) {
                PriceService.setMarketDay(days[ph]);
                Map<String, Integer> counts = new HashMap<>();
                int n = 0;
                for (Item i : CardItems.cards()) {
                    String id = BuiltInRegistries.ITEM.getKey(i).toString();
                    check(StandardPrices.unitCd(id) == StandardPrices.unitCdUncached(id), "unit price differs for " + id + " (" + phases[ph] + ")");
                    if (n++ % 3 == 0) counts.put(id, 1 + n % 4);
                    units++;
                }
                counts.put("tcgshop:not_a_card", 2); // unknown keys are worth 0 in both
                counts.put("not a valid id", 1);
                List<BinderData> binders = List.of(new BinderData(new UUID(0, 42), "selftest", counts, Set.of()));
                for (int pass = 0; pass < 2; pass++) { // the second pass reads the memo
                    long cached = dev.tcgshop.phone.Ranking.binderValue(binders), plain = dev.tcgshop.phone.Ranking.binderValueUncached(binders);
                    check(cached == plain, "binder value differs (" + phases[ph] + "): " + cached + " vs " + plain);
                    if (ph == 0) valueToday = cached;
                    if (ph == 1) valueNext = cached;
                }
                for (Map.Entry<String, Set<String>> e : dev.tcgshop.advancement.CardAdvancements.setCards().entrySet()) {
                    for (int pass = 0; pass < 2; pass++)
                        check(dev.tcgshop.lategame.museum.CardMuseum.setValue(e.getKey(), e.getValue()) == dev.tcgshop.lategame.museum.CardMuseum.setValue(e.getValue()),
                                "museum set value differs for " + e.getKey() + " (" + phases[ph] + ")");
                    sets++;
                }
                for (String set : dev.tcgshop.lategame.cards.CardsKit.sets(1)) {
                    for (int pass = 0; pass < 2; pass++)
                        check(dev.tcgshop.lategame.mastersets.MasterSets.masterValue(set) == dev.tcgshop.lategame.mastersets.MasterSets.masterValueUncached(set),
                                "master set value differs for " + set + " (" + phases[ph] + ")");
                    masters++;
                }
            }
        } finally {
            PriceService.setMarketDay(day);
        }
        return formats + " formats, " + cards + " base prices, " + units + " unit prices, " + sets + " museum sets, " + masters
                + " master sets (memo = uncached; binder value today " + valueToday + ", next day " + valueNext + ")";
    }
}
