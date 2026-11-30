package dev.tcgshop.grading;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.masterball.api.pack.PackContents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.collection.BinderData;
import dev.tcgshop.pricing.GradeModel;
import dev.tcgshop.pricing.PriceService;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/**
 * 1.2 selftests of the grading group (/tcgshop debug selftest):
 * <ul>
 *   <li>"grading_odds" (X4): 200,000 grades of a recent card and of an old print follow the owner's whole-grade tables
 *       (Grading.MODERN_WHOLE / OLD_WHOLE, each whole grade within 0.6 points), every decimal g.0-g.9 of a whole grade
 *       is equally likely, Grade 10 is always exactly 10.0 and nothing falls outside 1.0-10.0;</li>
 *   <li>"pack_hits" (D7): the API's per-pack chances (Special Illustration 1 %, Hyper 1 %, god pack 1 %), exact and by
 *       simulating 300,000 sealed packs of a modern set;</li>
 *   <li>"restorer" (D6 + X4): only slabs below 5.0 crack, a cracked card loses grade and certificate, is worth less than
 *       an ungraded card and files apart in the binder; 100,000 restorations (recent and old prints) are never below the
 *       cracked grade and, at 5.0 or more, follow the same whole-grade table as normal grading; restoring gives a clean
 *       slab.</li>
 * </ul>
 */
public final class GradingSelfTest {
    private GradingSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException(what);
    }

    /** A card from a recent set (2024 or later), else any card after Grading.OLD_YEAR. */
    static ResourceLocation recentCard() {
        ResourceLocation fallback = null;
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            if (!CardInfo.isCard(id)) continue;
            int y = GradeModel.year(id);
            if (y >= 2024 && y <= GradeModel.CURRENT_YEAR) return id;
            if (fallback == null && y > Grading.OLD_YEAR) fallback = id;
        }
        if (fallback == null) throw new IllegalStateException("no card newer than " + Grading.OLD_YEAR);
        return fallback;
    }

    /**
     * X4: rolls n grades of that card and returns the share of each whole grade (index 0 = Grade 10, 1 = 9.x ... 9 = 1.x,
     * like the owner's tables) plus [10] the mean grade. Throws if a roll is outside 1.0-10.0.
     */
    static double[] wholeShares(ResourceLocation card, int n, long seed) {
        RandomSource r = RandomSource.create(seed);
        double[] b = new double[11];
        for (int i = 0; i < n; i++) {
            int g = Grading.roll(r, card);
            check(g >= 10 && g <= 100, "grading_odds: roll " + g + " outside 1.0-10.0");
            b[10 - Math.min(10, g / 10)]++;
            b[10] += g / 10.0;
        }
        for (int i = 0; i < 11; i++) b[i] /= n;
        return b;
    }

    /** The table that card rolls on (OLD_WHOLE for old prints, else MODERN_WHOLE). */
    static double[] table(ResourceLocation card) { return Grading.isOldPrint(card) ? Grading.OLD_WHOLE : Grading.MODERN_WHOLE; }

    /** Checks the whole-grade shares of n rolls of that card against its owner table (tolerance in percentage points). */
    public static void checkWholeTable(String test, ResourceLocation card, int n, long seed, double tolPts) {
        double[] b = wholeShares(card, n, seed), t = table(card);
        double sum = 0;
        for (double v : t) sum += v;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            double want = t[i] / sum;
            sb.append(' ').append(10 - i).append(i == 0 ? "" : ".x").append('=').append(pct(b[i])).append('%');
            check(Math.abs(b[i] - want) * 100 <= tolPts, test + ": " + card + " Grade " + (10 - i) + " came out " + pct(b[i]) + "% (table " + pct(want) + "%)");
        }
        TcgShop.LOGGER.info("[selftest] {}: {} ({}, {} table):{} · mean {}", test, card, GradeModel.year(card), Grading.isOldPrint(card) ? "old" : "modern",
                sb, String.format(Locale.ROOT, "%.2f", b[10]));
    }

    /** An old print (OLD_YEAR or earlier), preferring a Base-era card. */
    public static ResourceLocation oldCard() {
        ResourceLocation id = null;
        for (ResourceLocation k : BuiltInRegistries.ITEM.keySet())
            if (CardInfo.isCard(k) && GradeModel.year(k) > 1990 && GradeModel.year(k) <= 2003) { id = k; break; }
        if (id == null) for (ResourceLocation k : BuiltInRegistries.ITEM.keySet())
            if (CardInfo.isCard(k) && Grading.isOldPrint(k)) { id = k; break; }
        check(id != null && Grading.isOldPrint(id), "no old print found");
        return id;
    }

    public static void gradingOdds() {
        // the owner's tables: 10 entries each (Grade 10 down to 1), adding up to 100 %
        for (double[] t : new double[][]{Grading.MODERN_WHOLE, Grading.OLD_WHOLE}) {
            check(t.length == 10, "grading_odds: table with " + t.length + " entries");
            double sum = 0;
            for (double v : t) { check(v >= 0, "grading_odds: negative odds"); sum += v; }
            check(Math.abs(sum - 100) < 1e-6, "grading_odds: table adds up to " + sum);
        }
        ResourceLocation recent = recentCard(), old = oldCard();
        check(!Grading.isOldPrint(recent), "grading_odds: " + recent + " counted as an old print");
        checkWholeTable("grading_odds", recent, 200_000, 552L, 0.6);
        checkWholeTable("grading_odds", old, 200_000, 553L, 0.6);
        // decimals: inside every whole grade 1-9 each tenth is equally likely; Grade 10 is only ever exactly 10.0
        int[] hist = new int[101];
        RandomSource r = RandomSource.create(554L);
        int n = 400_000;
        for (int k = 0; k < n; k++) hist[Grading.decimalize(r, 1 + r.nextInt(10))]++;
        for (int g = 0; g < 10; g++) check(hist[g] == 0, "grading_odds: decimalize gave " + g);
        int per = n / 10; // expected rolls per whole grade
        for (int w = 1; w <= 9; w++) {
            double exp = per / 10.0, tol = 5 * Math.sqrt(exp) + 10;
            for (int d = 0; d < 10; d++) {
                int c = hist[w * 10 + d];
                check(Math.abs(c - exp) <= tol, "grading_odds: Grade " + w + "." + d + " came out " + c + " times (expected ~" + (int) exp + ")");
            }
        }
        check(Math.abs(hist[100] - per) <= 5 * Math.sqrt(per) + 10, "grading_odds: Grade 10 came out " + hist[100] + " times (expected ~" + per + ")");
        check(Grading.decimalize(r, 10) == 100 && Grading.decimalize(r, 0) / 10 == 1 && Grading.decimalize(r, 11) == 100, "grading_odds: decimalize clamps");
        TcgShop.LOGGER.info("[selftest] grading_odds: decimals uniform inside every whole grade 1-9, Grade 10 always 10.0");
    }

    public static void packHits() {
        // per OPENED pack, god packs included (D7: "per opened pack")
        double sir = PackContents.packHitChance(Rarity.Family.SPECIAL_ILLUSTRATION_RARE, true);
        double hyper = PackContents.packHitChance(Rarity.Family.HYPER_RARE, true);
        check(Math.abs(sir - 0.01) < 1e-9, "pack_hits: exact SIR chance per pack " + sir);
        check(Math.abs(hyper - 0.01) < 1e-9, "pack_hits: exact Hyper chance per pack " + hyper);
        check(Math.abs(PackContents.GOD_CHANCE - 0.01) < 1e-12, "pack_hits: god chance " + PackContents.GOD_CHANCE);
        check(PackContents.LUCK_SIR > 0 && PackContents.LUCK_HYPER > 0, "pack_hits: luck weights " + PackContents.LUCK_SIR + " / " + PackContents.LUCK_HYPER);
        // simulation on a modern set that has every family (a few candidates, the first one with SIR and Hyper cards)
        String set = null;
        for (String s : new String[]{"mew151", "sv1", "obf", "paf", "prismaticevolutions", "drivals", "sv2"}) {
            boolean hasSir = false, hasHyper = false;
            RandomSource probe = RandomSource.create(1);
            for (int k = 0; k < 400 && !(hasSir && hasHyper); k++)
                for (ItemStack c : PackContents.open(s, 2, probe)) {
                    Rarity.Family f = Rarity.of(c).family;
                    hasSir |= f == Rarity.Family.SPECIAL_ILLUSTRATION_RARE;
                    hasHyper |= f == Rarity.Family.HYPER_RARE;
                }
            if (hasSir && hasHyper) { set = s; break; }
        }
        check(set != null, "pack_hits: no modern set with Special Illustration and Hyper Rares found");
        int n = 300_000, sirPacks = 0, hyperPacks = 0, god = 0;
        RandomSource r = RandomSource.create(20261128L);
        for (int k = 0; k < n; k++) {
            int tier = PackContents.rollTier(r);
            if (tier == 3) god++; // god packs count too: the targets are per opened pack
            boolean s = false, h = false;
            for (ItemStack c : PackContents.open(set, tier, r)) {
                Rarity.Family f = Rarity.of(c).family;
                s |= f == Rarity.Family.SPECIAL_ILLUSTRATION_RARE;
                h |= f == Rarity.Family.HYPER_RARE;
            }
            if (s) sirPacks++;
            if (h) hyperPacks++;
        }
        double exp = n * 0.01, tol = 5 * Math.sqrt(exp) + 10;
        TcgShop.LOGGER.info("[selftest] pack_hits: {} sealed packs of {}: SIR {}% · Hyper {}% · god {}% (targets 1 / 1 / 1, god packs included; luck weights SIR {} Hyper {}; without god packs SIR {}% Hyper {}%)",
                n, set, pct(sirPacks / (double) n), pct(hyperPacks / (double) n), pct(god / (double) n),
                String.format(Locale.ROOT, "%.3f", PackContents.LUCK_SIR), String.format(Locale.ROOT, "%.3f", PackContents.LUCK_HYPER),
                pct(PackContents.packHitChance(Rarity.Family.SPECIAL_ILLUSTRATION_RARE, false)), pct(PackContents.packHitChance(Rarity.Family.HYPER_RARE, false)));
        check(Math.abs(sirPacks - exp) <= tol, "pack_hits: " + sirPacks + " packs with a SIR in " + n + " (expected ~" + exp + ")");
        check(Math.abs(hyperPacks - exp) <= tol, "pack_hits: " + hyperPacks + " packs with a Hyper in " + n + " (expected ~" + exp + ")");
        check(Math.abs(god - exp) <= tol, "pack_hits: " + god + " god packs in " + n + " (expected ~" + exp + ")");
    }

    public static void restorer() {
        ResourceLocation id = recentCard();
        ItemStack raw = new ItemStack(BuiltInRegistries.ITEM.get(id));
        // the <5 restriction
        check(!Grading.canCrack(raw), "restorer: an ungraded card can be cracked");
        check(!Grading.canCrack(Grading.apply(raw, 50, 1)), "restorer: a Grade 5.0 slab can be cracked");
        check(!Grading.canCrack(Grading.apply(raw, 87, 2)), "restorer: a Grade 8.7 slab can be cracked");
        ItemStack slab = Grading.apply(raw, 43, 777_001);
        check(Grading.canCrack(slab), "restorer: a Grade 4.3 slab cannot be cracked");
        ItemStack cracked = Grading.crack(slab);
        check(Grading.isDamaged(cracked) && Grading.damagedFrom(cracked) == 43, "restorer: cracked card lost its damage mark");
        check(!Grading.isGraded(cracked) && Grading.cert(cracked) == 0 && !cracked.has(Grading.CERT), "restorer: cracked card kept its grade / certificate");
        check(!Grading.canCrack(cracked), "restorer: a damaged card can be cracked again");
        long pRaw = PriceService.priceCd(raw), pDmg = PriceService.priceCd(cracked), pSlab1 = PriceService.priceCd(Grading.apply(raw, 10, 3));
        check(pRaw <= 0 || (pDmg < pRaw && pDmg <= pSlab1), "restorer: damaged card worth " + pDmg + " vs ungraded " + pRaw + " / Grade 1 slab " + pSlab1);
        check(BinderData.isSpecial(cracked) && !BinderData.signature(cracked).equals(BinderData.signature(raw)), "restorer: damaged card would merge with plain copies in the binder");
        ItemStack plain = Grading.plain(cracked);
        check(!Grading.isDamaged(plain) && plain.getHoverName().getString().equals(raw.getHoverName().getString()), "restorer: plain() did not clean the card");
        ItemStack restored = Grading.apply(cracked, 61, 777_002);
        check(!Grading.isDamaged(restored) && Grading.grade(restored) == 61 && Grading.cert(restored) == 777_002
                && !restored.getHoverName().getString().contains(net.minecraft.network.chat.Component.translatable("tcgshop.damaged.suffix").getString()),
                "restorer: restored slab is not clean");
        check(Grading.restoreFee(10_000) > Grading.RESTORE_BASE_FEE, "restorer: fee does not scale with value");
        // X4: never below the cracked grade; at 5.0+ the same whole-grade table as normal grading
        restoreOdds("restorer", id);
        // anvil names: never hide the grade / damage name
        ItemStack renamed = slab.copy();
        renamed.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Fake [CG 9.9]"));
        ItemStack crackedRenamed = Grading.crack(renamed);
        check(!crackedRenamed.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)
                && crackedRenamed.getHoverName().getString().contains(net.minecraft.network.chat.Component.translatable("tcgshop.damaged.suffix").getString()),
                "restorer: a renamed slab keeps its custom name after cracking");
        ItemStack renamedRaw = raw.copy();
        renamedRaw.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Fake [CG 9.9]"));
        check(Grading.apply(renamedRaw, 72, 777_003).getHoverName().getString().contains("[CG 7.2]")
                && !Grading.apply(crackedRenamed, 72, 777_004).has(net.minecraft.core.component.DataComponents.CUSTOM_NAME),
                "restorer: a renamed card hides its real grade");
        // damaged cards never count as newly obtained (stats, collection, set completion)
        check(Grading.isGradedOrDamaged(cracked) && Grading.isGradedOrDamaged(slab) && !Grading.isGradedOrDamaged(raw), "restorer: isGradedOrDamaged");
        restorerOld();
    }

    /** Old prints (OLD_YEAR or earlier) restore on their own table (OLD_WHOLE), same "never worse" rule. */
    private static void restorerOld() {
        restoreOdds("restorer_old", oldCard());
    }

    /**
     * 100,000 restorations of that card from random crackable grades (1.0-4.9): none comes back below its cracked grade
     * or above 10.0, and the share of every whole grade from 5 to 10 matches the card's owner table within 0.6 points
     * (the "never worse" floor only lifts results below 5.0).
     */
    private static void restoreOdds(String test, ResourceLocation id) {
        int n = 100_000, below = 0, floored = 0;
        int[] whole = new int[11];
        RandomSource r = RandomSource.create(test.hashCode() * 31L + 5151L);
        for (int k = 0; k < n; k++) {
            int from = 10 + r.nextInt(Grading.CRACK_BELOW - 10); // any crackable grade 1.0-4.9
            int g = Grading.rollRestored(r, id, from);
            if (g < from || g > 100) below++;
            if (g == from) floored++;
            whole[Math.min(10, g / 10)]++;
        }
        double[] t = table(id);
        double sum = 0;
        for (double v : t) sum += v;
        StringBuilder sb = new StringBuilder();
        for (int w = 10; w >= 5; w--) {
            double got = whole[w] / (double) n, want = t[10 - w] / sum;
            sb.append(' ').append(w).append('=').append(pct(got)).append('%');
            check(Math.abs(got - want) * 100 <= 0.6, test + ": Grade " + w + " in " + pct(got) + "% of restorations (table " + pct(want) + "%)");
        }
        TcgShop.LOGGER.info("[selftest] {}: {} ({}): {} restorations:{} · kept the cracked grade {} · below the cracked grade {}",
                test, id, GradeModel.year(id), n, sb, floored, below);
        check(below == 0, test + ": " + below + " restorations came back below the cracked grade or above 10.0");
    }

    private static String pct(double x) { return String.format(Locale.ROOT, "%.2f", 100 * x); }
}
