package dev.tcgshop.pricing;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.PrintVariant;
import dev.masterball.api.card.Rarity;
import dev.masterball.api.card.RarityData;
import dev.masterball.api.pack.PackContents;
import dev.tcgshop.shop.sealed.SealedKind;
import dev.tcgshop.shop.sealed.SealedProducts;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;

/**
 * 2.1.1: the real-world (paper) price of a card or sealed product in USD, with an honest source, for the client option
 * "Show real-world price (USD)" (ClientSettings.showRealPrice, drawn by client.RealPriceClient).
 * <p>Pure lookup over the PriceService tables (no trend, no CobbleDollars, no in-game extras such as misprints, finishes,
 * signatures or counterfeits). Those tables are the server's: the client gets all of them in PriceSyncPayload on join
 * (cards_usd, sealed_usd, rarity medians, graded_usd), so this works the same on a dedicated server without any new packet.
 * <ul>
 *   <li>cards: {@link Source#MARKET} when the card has its own cards_usd entry (and its print variant has a real price or
 *       is the standard print), else {@link Source#ESTIMATE} (set/rarity median); Pocket cards are always
 *       {@link Source#POCKET} (there is no real market for them);</li>
 *   <li>graded slabs: {@link Source#GRADED} when graded_usd has that exact grade (7, 8, 9, 9.5, 10) and the copy is the
 *       standard print (graded_usd has no print variants), else the GradeModel estimate ({@link Source#ESTIMATE});</li>
 *   <li>packs, booster boxes and sealed products: {@link Source#SEALED} = the set's OWN raw sealed_usd value (server-fixed
 *       CobbleDollar prices and pack price links are in-game balancing and never change the real figure), else an
 *       estimate from the set's own pack price / pack contents ({@link Source#SEALED_ESTIMATE}); a box that the price
 *       script filled in as 36 packs (no box sale observed) is an estimate too; Pocket packs are {@link Source#POCKET}.</li>
 * </ul>
 */
public final class RealPrice {
    private RealPrice() {}

    /** 2.1.1: where the USD figure comes from (lang key suffix: tcgshop.real_price.src.&lt;key&gt;). */
    public enum Source {
        MARKET("market"), GRADED("graded"), ESTIMATE("estimate"), POCKET("pocket"), SEALED("sealed"),
        /** 2.1.1: a sealed figure derived from the set's pack price or pack contents (not an observed sale). */
        SEALED_ESTIMATE("sealed_estimate");
        public final String key;
        Source(String key) { this.key = key; }
    }

    /** 2.1.1: a USD figure and its source. */
    public record Info(double usd, Source source) {}

    private static final int[] GRADE_TENTHS = {70, 80, 90, 95, 100};
    private static final String[] GRADE_KEYS = {"7", "8", "9", "9.5", "10"};

    /** 2.1.1: the real-world price of a card, pack, booster box or sealed product, or null for anything else. */
    @Nullable
    public static Info of(ItemStack st) {
        if (st == null || st.isEmpty()) return null;
        if (CardInfo.isCard(st)) return card(st);
        if (st.is(dev.tcgshop.shop.TcgBlocks.BOOSTER_BOX_ITEM)) return box(st.getOrDefault(dev.tcgshop.shop.TcgBlocks.BOX_SET, "mew151"));
        if (SealedProducts.is(st)) {
            SealedKind k = SealedProducts.kind(st);
            String set = SealedProducts.set(st);
            return k == null || set == null ? null : sealed(set, k);
        }
        if (CardInfo.isPack(st)) return pack(CardInfo.setId(CardInfo.id(st)));
        return null;
    }

    /** 2.1.1: a card copy: its print variant and, for a slab, its grade (a cracked slab counts as the raw card). */
    public static Info card(ItemStack st) {
        ResourceLocation id = CardInfo.id(st);
        Rarity r = Rarity.of(id);
        boolean pocket = r.isPocket() || PackContents.isPocket(CardInfo.setId(id));
        int g = dev.tcgshop.grading.Grading.grade(st);
        if (g > 0) {
            PrintVariant pv = PrintVariant.of(st);
            // 2.1.1: graded_usd is per card only (standard print): a premium print's slab is an estimate from its own price
            if (!pocket && (pv == PrintVariant.STANDARD || pv == PrintVariant.UNLIMITED)) {
                Map<String, Double> graded = PriceService.gradedUsdView();
                for (int i = 0; i < GRADE_TENTHS.length; i++) {
                    if (GRADE_TENTHS[i] != g) continue;
                    Double v = graded.get(id + "|" + GRADE_KEYS[i]);
                    if (v != null && v > 0 && Double.isFinite(v)) return new Info(v, Source.GRADED);
                }
            }
            double est = PriceService.stackBaseUsd(st) * GradeModel.mult(PriceService.gradeM10(id, r), g);
            return new Info(est, pocket ? Source.POCKET : Source.ESTIMATE);
        }
        double usd = PriceService.stackBaseUsd(st);
        if (pocket) return new Info(usd, Source.POCKET);
        PrintVariant v = PrintVariant.of(st);
        boolean variantReal = v == PrintVariant.STANDARD || v == PrintVariant.UNLIMITED || RarityData.card(id).variantUsd().containsKey(v);
        return new Info(usd, PriceService.hasRealPrice(id) && variantReal ? Source.MARKET : Source.ESTIMATE);
    }

    /** 2.1.1: a sealed booster pack of the set (its own sealed_usd entry; fixed CD prices and pack links ignored). */
    public static Info pack(String set) {
        if (PackContents.isPocket(set)) return new Info(PriceService.sealedUsd(set, PriceService.Sealed.PACK), Source.POCKET);
        Double real = realSealed(set, "pack");
        if (real != null) return new Info(real, Source.SEALED);
        return new Info(packEstimateUsd(set), Source.SEALED_ESTIMATE);
    }

    /** 2.1.1: a booster box of the set (its own sealed_usd entry; a box synthesized as 36 packs is an estimate). */
    public static Info box(String set) {
        Double real = realSealed(set, "box");
        if (real != null && !synthBox(set, real)) return new Info(real, Source.SEALED);
        return new Info(real != null ? real : packEstimateUsd(set) * 36, Source.SEALED_ESTIMATE);
    }

    /** 2.1.1: a sealed product (ETB, collection box...) of the set. */
    public static Info sealed(String set, SealedKind kind) {
        Double real = realSealed(set, kind.key);
        if (real != null && !(kind.packs == 36 && synthBox(set, real))) return new Info(real, Source.SEALED);
        if (real != null) return new Info(real, Source.SEALED_ESTIMATE);
        double pack = packEstimateUsd(set); // the same shape as PriceService.sealedUsd(set, kind), minus the fixed CD prices
        double usd = kind.defaultUsd() * Math.max(0.25, Math.min(50, pack / PriceService.Sealed.PACK.defaultUsd));
        return new Info(Math.max(usd, pack * (kind.packs + (kind.promo ? 1 : 0))), Source.SEALED_ESTIMATE);
    }

    /** 2.1.1: the set's own raw sealed_usd value for that key, or null. */
    @Nullable
    private static Double realSealed(String set, String key) {
        Double v = PriceService.sealedUsdView().get(set + "|" + key);
        return v != null && v > 0 && Double.isFinite(v) ? v : null;
    }

    /**
     * 2.1.1: tools/fetch_prices.py fills a missing box price as round(pack x 36, 2) ("box from 36 packs when no box sold"):
     * such a box is not an observed sale (79 of 135 sets in the bundled data).
     */
    private static boolean synthBox(String set, double box) {
        Double pack = realSealed(set, "pack");
        return pack != null && Math.abs(box - Math.round(pack * 36 * 100) / 100.0) < 0.011;
    }

    /** 2.1.1: real-world pack estimate: the set's own pack, else its box / 36, else the pack contents' value + 10 %. */
    private static double packEstimateUsd(String set) {
        Double pack = realSealed(set, "pack");
        if (pack != null) return pack;
        Double box = realSealed(set, "box");
        if (box != null) return box / 36.0;
        double ev = PriceService.packExpectedUsd(set);
        return ev > 0 ? ev * PriceService.PACK_EV_MARKUP : PriceService.Sealed.PACK.defaultUsd;
    }

    /** 2.1.1: "$1,234.56" (cents below $1,000, whole dollars from there; never negative or NaN). */
    public static String formatUsd(double usd) {
        if (!Double.isFinite(usd) || usd < 0) usd = 0;
        return usd >= 1000 ? String.format(Locale.ROOT, "$%,.0f", usd) : String.format(Locale.ROOT, "$%.2f", usd);
    }
}
