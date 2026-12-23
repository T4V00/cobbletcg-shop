package dev.tcgshop.pricing;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.masterball.api.pack.PackContents;
import dev.tcgshop.shop.sealed.SealedKind;
import dev.tcgshop.shop.sealed.SealedProducts;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;

/**
 * 2.1.1 selftest "real_price" (/tcgshop debug selftest): the real-world price lookup behind the client option
 * "Show real-world price (USD)" ({@link RealPrice}).
 * <ul>
 *   <li>USD formatting (cents, thousands, NaN / negative = $0.00);</li>
 *   <li>a card with its own cards_usd entry = MARKET at exactly that value; a card without one = ESTIMATE (> 0); a Pocket
 *       card = POCKET even though it has a (synthetic) table entry;</li>
 *   <li>a slab whose exact grade is in graded_usd = GRADED at that value; another grade = ESTIMATE;</li>
 *   <li>packs / booster boxes / sold sealed products: finite and > 0, SEALED exactly when sealed_usd has the key (and no
 *       server-fixed price), Pocket packs POCKET;</li>
 *   <li>anything else (a stone block) = null.</li>
 * </ul>
 */
public final class RealPriceSelfTest {
    private RealPriceSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("real_price: " + what);
    }

    public static String run() {
        check(RealPrice.formatUsd(12.5).equals("$12.50"), "format 12.5 = " + RealPrice.formatUsd(12.5));
        check(RealPrice.formatUsd(1234.4).equals("$1,234"), "format 1234.4 = " + RealPrice.formatUsd(1234.4));
        check(RealPrice.formatUsd(Double.NaN).equals("$0.00") && RealPrice.formatUsd(-3).equals("$0.00"), "format NaN / negative");
        check(RealPrice.of(new ItemStack(Items.STONE)) == null, "a stone has a real price");
        check(RealPrice.of(ItemStack.EMPTY) == null, "an empty stack has a real price");

        Map<String, Double> table = PriceService.cardUsdView();
        int market = 0, estimate = 0, pocket = 0, graded = 0, gradedEst = 0;
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            if (!CardInfo.isCard(id)) continue;
            Item it = BuiltInRegistries.ITEM.get(id);
            Rarity r = Rarity.of(id);
            boolean isPocket = r.isPocket() || PackContents.isPocket(CardInfo.setId(id));
            Double real = table.get(id.toString());
            if (isPocket && pocket < 20) {
                RealPrice.Info i = RealPrice.of(new ItemStack(it));
                check(i != null && i.source() == RealPrice.Source.POCKET, id + ": Pocket card source " + (i == null ? null : i.source()));
                check(Double.isFinite(i.usd()) && i.usd() > 0, id + ": Pocket estimate " + i.usd());
                pocket++;
            } else if (!isPocket && real != null && market < 50) {
                RealPrice.Info i = RealPrice.of(new ItemStack(it));
                check(i != null && i.source() == RealPrice.Source.MARKET, id + ": real card source " + (i == null ? null : i.source()));
                check(Math.abs(i.usd() - real) < 1e-9, id + ": real card " + i.usd() + " != table " + real);
                market++;
            } else if (!isPocket && real == null && estimate < 50) {
                RealPrice.Info i = RealPrice.of(new ItemStack(it));
                check(i != null && i.source() == RealPrice.Source.ESTIMATE, id + ": unpriced card source " + (i == null ? null : i.source()));
                check(Double.isFinite(i.usd()) && i.usd() > 0, id + ": estimate " + i.usd());
                estimate++;
            }
            if (!isPocket && graded < 10) {
                Double g10 = PriceService.gradedUsdView().get(id + "|10");
                if (g10 != null && g10 > 0) {
                    ItemStack slab = dev.tcgshop.grading.Grading.apply(new ItemStack(it), 100, 0);
                    RealPrice.Info i = RealPrice.of(slab);
                    check(i != null && i.source() == RealPrice.Source.GRADED && Math.abs(i.usd() - g10) < 1e-9,
                            id + ": Grade 10 " + (i == null ? null : i.source() + " " + i.usd()) + " != " + g10);
                    RealPrice.Info j = RealPrice.of(dev.tcgshop.grading.Grading.apply(new ItemStack(it), 85, 0));
                    check(j != null && j.source() == RealPrice.Source.ESTIMATE && Double.isFinite(j.usd()) && j.usd() > 0,
                            id + ": Grade 8.5 " + (j == null ? null : j.source() + " " + j.usd()));
                    graded++;
                }
            }
            if (!isPocket && real != null && gradedEst < 5 && !PriceService.hasRealGraded(id)) {
                RealPrice.Info i = RealPrice.of(dev.tcgshop.grading.Grading.apply(new ItemStack(it), 90, 0));
                check(i != null && i.source() == RealPrice.Source.ESTIMATE, id + ": Grade 9 without data " + (i == null ? null : i.source()));
                gradedEst++;
            }
        }
        check(market > 0, "no card with a real price");

        int packs = 0, packsReal = 0, boxes = 0, sealed = 0;
        Map<String, Double> sealedTable = PriceService.sealedUsdView();
        java.util.Set<String> sets = new java.util.LinkedHashSet<>();
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            if (!CardInfo.NS.equals(id.getNamespace()) || !id.getPath().contains("/sealed_")) continue;
            ItemStack st = new ItemStack(BuiltInRegistries.ITEM.get(id));
            if (!CardInfo.isPack(st)) continue;
            String set = CardInfo.setId(id);
            sets.add(set);
            RealPrice.Info i = RealPrice.of(st);
            check(i != null && Double.isFinite(i.usd()) && i.usd() > 0, id + ": pack " + (i == null ? null : i.usd()));
            if (PackContents.isPocket(set)) check(i.source() == RealPrice.Source.POCKET, id + ": Pocket pack source " + i.source());
            else {
                boolean has = sealedTable.containsKey(set + "|pack"); // 2.1.1: the set's own entry, whatever the CD balancing
                check((i.source() == RealPrice.Source.SEALED) == has, id + ": pack source " + i.source() + " but table entry " + has);
                if (has) packsReal++;
            }
            packs++;
        }
        for (String set : sets) {
            if (PackContents.isPocket(set)) continue;
            RealPrice.Info b = RealPrice.box(set);
            check(Double.isFinite(b.usd()) && b.usd() > 0, set + ": box " + b.usd());
            Double rb = sealedTable.get(set + "|box"), rp = sealedTable.get(set + "|pack"); // 2.1.1: a 36-pack box is no sale
            if (rb != null && rp != null && Math.abs(rb - Math.round(rp * 36 * 100) / 100.0) < 0.011)
                check(b.source() == RealPrice.Source.SEALED_ESTIMATE, set + ": synthesized box labelled " + b.source());
            boxes++;
            for (SealedKind k : SealedProducts.kindsFor(set)) {
                if (!SealedProducts.sold(k, set)) continue;
                RealPrice.Info i = RealPrice.of(SealedProducts.of(k, set));
                check(i != null && Double.isFinite(i.usd()) && i.usd() > 0, k.key + " of " + set + ": " + (i == null ? null : i.usd()));
                if (k.packs != 36) // 2.1.1: a 36-pack product may be a synthesized box (SEALED_ESTIMATE)
                    check((i.source() == RealPrice.Source.SEALED) == sealedTable.containsKey(set + "|" + k.key), k.key + " of " + set + ": source " + i.source());
                sealed++;
            }
        }
        check(packs > 0, "no pack items");
        return String.format("%d market / %d estimate / %d Pocket cards, %d graded (+%d estimated), %d packs (%d real), %d boxes, %d sealed products",
                market, estimate, pocket, graded, gradedEst, packs, packsReal, boxes, sealed);
    }
}
