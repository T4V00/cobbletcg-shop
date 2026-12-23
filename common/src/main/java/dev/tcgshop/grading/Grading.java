package dev.tcgshop.grading;

import com.mojang.serialization.Codec;
import dev.tcgshop.TcgShop;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/**
 * CobbleGrade: professional card grading. The grade goes from 1.0 to 10.0 in steps of 0.1 and is stored on the card
 * (tcgshop:grade component in tenths, 10..100) together with a certificate number. The grade multiplies the card's
 * market value. Odds: the owner's whole-grade tables (MODERN_WHOLE / OLD_WHOLE), each whole grade 1-9 spread evenly
 * over its ten decimals (decimalize). The Band tables below (ODDS, NEW_ODDS, RESTORE_HIGH) are 1.1/1.2 legacy and are
 * not used for grading any more.
 */
public final class Grading {
    public static final DataComponentType<Integer> GRADE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "grade"),
            DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    public static final DataComponentType<Integer> CERT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "grade_cert"),
            DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    /**
     * 1.2: "Partially damaged" card (its slab was cracked with the Grade-Breaking Pliers). The value is the grade the slab
     * had (tenths, 10..49): the Card Restorer never returns it below that grade. A damaged card has no GRADE / CERT.
     */
    public static final DataComponentType<Integer> DAMAGED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "damaged"),
            DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());

    /** Grade bands (tenths, both inclusive) and their probability in %. Within each band, every tenth is equally likely (legacy tables). */
    public record Band(int from, int to, double percent) {}

    public static final Band[] ODDS = {
    new Band(100, 100, 0.1),
    new Band(95, 99, 0.9),
    new Band(90, 94, 3),
    new Band(80, 89, 8),
    new Band(70, 79, 13),
    new Band(50, 69, 30),
    new Band(30, 49, 25),
    new Band(10, 29, 20)
};

    /**
     * Legacy (not used for grading since the owner's whole-grade tables). 1.2: grade bands of NEWER prints (after OLD_YEAR). Targets: ~15 % below 5.0, ~50 % at 5.0-5.5, ~30 % at 5.6-8.9 and
     * ~5 % at 9.0 or more (Grade 10 about 0.3 % on a brand-new card, less on older ones), average about 5.6. The Grade 10
     * band is scaled by the card's age (see roll); the other bands share the rest in these proportions.
     */
    public static final Band[] NEW_ODDS = {
    new Band(100, 100, 0.3),
    new Band(95, 99, 1.2),
    new Band(90, 94, 3.5),
    new Band(80, 89, 3),
    new Band(70, 79, 7),
    new Band(56, 69, 20),
    new Band(50, 55, 50),
    new Band(30, 49, 10),
    new Band(10, 29, 5)
};

    /**
     * Legacy (rollRestored no longer uses it). 1.2 Card Restorer: the "boosted" result table of NEWER prints, used with RESTORE_HIGH_CHANCE (50 %). Every result is
     * 5.1 or more and it sits far above the normal odds: 95 % of it is 5.6+ and 20 % is 9.0+, so overall a restoration
     * gives about 47.5 % at 5.6+ (normal grading ~35 %), 30 % at 7.0+ (~15 %) and 10 % at 9.0+ (~5 %), mean about 5.7.
     * Normal grading of a fresh card gives 5.1+ more often (~77 %) because most of it is 5.1-5.5; the restorer trades that
     * crowded middle for the top grades, where the value is. The other half is never below the cracked grade (rollRestored).
     */
    public static final Band[] RESTORE_HIGH = {
    new Band(100, 100, 1),
    new Band(95, 99, 6),
    new Band(90, 94, 13),
    new Band(80, 89, 18),
    new Band(70, 79, 22),
    new Band(56, 69, 35),
    new Band(51, 55, 5)
};
    /** Legacy, not used by rollRestored any more (EconomyConfig.restoreHighChance is still read so old configs load). */
    public static double RESTORE_HIGH_CHANCE = 0.5;
    /**
     * Legacy, not used by rollRestored any more (EconomyConfig.restoreHighChanceOld). 1.2 design notes:
     * Old prints keep their own rules: normal grading gives them 5.1+ only ~10 % of the time (the 4.9/5.0/5.1 cluster), so
     * 15 % is still a boost, and inside the boosted result every grade from 5.6 up keeps the OLD_HIGH_FACTOR penalty (~91 %
     * lands at 5.1-5.5; overall ~1.3 % at 5.6+, normal old grading ~0.35 %). A 50 % old-card restore would turn "grade, crack, restore" into a money printer (old cards have the
     * highest Grade multipliers).
     */
    public static double RESTORE_HIGH_CHANCE_OLD = 0.15;
    /** Only slabs below this grade (tenths) can be cracked with the pliers. */
    public static final int CRACK_BELOW = 50;
    /** Value of a partially damaged card as a fraction of the ungraded card (EconomyConfig.damagedValueFactor; below any slab's x0.40). */
    public static double DAMAGED_VALUE = 0.35;

    /** Services: Minecraft days/hours it takes and cost per card (fixed + % of the card's value). */
    public enum Service {
        ECONOMY("economy", 72_000, 2_500, 0.03),
        STANDARD("standard", 24_000, 6_000, 0.06),
        EXPRESS("express", 2_000, 15_000, 0.10);

        public final String key;
        public final long ticks;
        public long baseFee; // EconomyConfig
        public double pct;

        Service(String key, long ticks, long baseFee, double pct) {
            this.key = key;
            this.ticks = ticks;
            this.baseFee = baseFee;
            this.pct = pct;
        }

        public long fee(long cardValue) { return baseFee + Math.round(cardValue * pct); }

        public static Service of(int i) { return values()[Math.floorMod(i, values().length)]; }
    }

    public static final int MAX_PER_ORDER = 20;

    /**
     * 1.2 Card Restorer: an order whose service is RESTORE_SERVICE restores partially damaged cards (rollRestored) instead
     * of grading them. Fee per card = RESTORE_BASE_FEE + RESTORE_PCT of the undamaged card's value; takes RESTORE_TICKS.
     * All three come from EconomyConfig (restoreBaseFee, restoreValuePct, restoreHours).
     */
    public static final int RESTORE_SERVICE = 3;
    public static long RESTORE_BASE_FEE = 12_000;
    public static double RESTORE_PCT = 0.35;
    public static long RESTORE_TICKS = 48_000;

    public static long restoreFee(long undamagedValue) { return RESTORE_BASE_FEE + Math.round(Math.max(0, undamagedValue) * RESTORE_PCT); }

    /**
     * 1.3 (C1) restorer speeds, index 0 = economy, 1 = standard, 2 = express (same keys as the grading services). An order
     * stores its speed in its service number: RESTORE_SERVICE (3) = standard (every 1.2 order), 4 = economy, 5 = express.
     * Times and fee multipliers come from EconomyConfig (restoreEconomyHours / restoreHours / restoreExpressHours,
     * restoreSpeedFeeMult).
     */
    public static final int RESTORE_ECONOMY_SERVICE = 4, RESTORE_EXPRESS_SERVICE = 5;
    public static final String[] RESTORE_SPEEDS = {"economy", "standard", "express"};
    public static long[] RESTORE_SPEED_TICKS = {72_000, 48_000, 12_000};
    public static double[] RESTORE_SPEED_FEE = {0.7, 1.0, 2.0};

    public static boolean isRestore(int service) { return service >= RESTORE_SERVICE && service <= RESTORE_EXPRESS_SERVICE; }

    public static int restoreSpeedClamp(int speed) { return Math.max(0, Math.min(2, speed)); }

    /** Service number stored in an order for that restorer speed. */
    public static int restoreServiceOf(int speed) {
        return switch (restoreSpeedClamp(speed)) { case 0 -> RESTORE_ECONOMY_SERVICE; case 2 -> RESTORE_EXPRESS_SERVICE; default -> RESTORE_SERVICE; };
    }

    /** Restorer speed (0-2) of a restore order's service number. */
    public static int restoreSpeedOf(int service) {
        return service == RESTORE_ECONOMY_SERVICE ? 0 : service == RESTORE_EXPRESS_SERVICE ? 2 : 1;
    }

    public static long restoreTicks(int speed) { return RESTORE_SPEED_TICKS[restoreSpeedClamp(speed)]; }

    /** Restorer fee of one card at that speed: restoreFee(value) x the speed's multiplier. */
    public static long restoreFee(long undamagedValue, int speed) {
        return Math.max(0, Math.round(restoreFee(undamagedValue) * RESTORE_SPEED_FEE[restoreSpeedClamp(speed)]));
    }

    /** 1.2: inventory slots the Card Restorer takes cards from: the main inventory (0-35) and the off hand (40). */
    public static boolean restoreSlot(int slot) { return (slot >= 0 && slot < 36) || slot == RESTORE_OFFHAND_SLOT; }

    public static final int RESTORE_OFFHAND_SLOT = 40;

    /** Lang key suffix of an order's service (tcgshop.grade.service.*), the restorer included. */
    public static String serviceKey(int service) {
        if (service == RESTORE_ECONOMY_SERVICE) return "restore_economy"; // 1.3 restorer speeds
        if (service == RESTORE_EXPRESS_SERVICE) return "restore_express";
        return service == RESTORE_SERVICE ? "restore" : Service.of(service).key;
    }

    private Grading() {}

    public static void init() {}

    public static int grade(ItemStack st) {
        return st.isEmpty() ? 0 : st.getOrDefault(GRADE, 0);
    }

    public static boolean isGraded(ItemStack st) { return grade(st) > 0; }

    public static int cert(ItemStack st) { return st.getOrDefault(CERT, 0); }

    /** 1.2: is it a partially damaged card (cracked slab)? */
    public static boolean isDamaged(ItemStack st) { return !st.isEmpty() && st.getOrDefault(DAMAGED, 0) > 0; }

    /**
     * 1.2: a graded slab or a partially damaged (cracked) card. Neither counts as a newly obtained card for stats,
     * collection credit, set completion or advancements: the card was already counted before it was graded.
     */
    public static boolean isGradedOrDamaged(ItemStack st) { return isGraded(st) || isDamaged(st); }

    /** 1.2: the grade the slab had before it was cracked (tenths), 0 if the card is not damaged. */
    public static int damagedFrom(ItemStack st) { return st.isEmpty() ? 0 : st.getOrDefault(DAMAGED, 0); }

    /** 1.2: can these pliers crack that card? Only a graded card below Grade 5.0. */
    public static boolean canCrack(ItemStack st) {
        return dev.masterball.api.card.CardInfo.isCard(st) && isGraded(st) && grade(st) < CRACK_BELOW;
    }

    /**
     * 1.2: cracks a slab: a copy of one card without grade, certificate or graded name, marked partially damaged with the
     * grade it had. The old certificate is gone for good (it only lived on this stack).
     */
    public static ItemStack crack(ItemStack slab) {
        int g = Math.max(10, Math.min(CRACK_BELOW - 1, grade(slab)));
        ItemStack out = plain(slab);
        out.set(DAMAGED, g);
        out.set(DataComponents.ITEM_NAME, Component.empty().append(out.getHoverName()).append(Component.literal(" "))
                .append(Component.translatable("tcgshop.damaged.suffix").withStyle(ChatFormatting.DARK_RED)));
        return out;
    }

    /**
     * One copy of the card without grade, certificate, damage or the names they add (print variant and the rest kept).
     * An anvil name (CUSTOM_NAME) is dropped too: it would hide the "[Damaged]" / "[CG x]" name and could fake a grade.
     * 1.3: a grading-lab brand (LabBrand.BRAND) belongs to the slab and is dropped too.
     */
    public static ItemStack plain(ItemStack card) {
        ItemStack out = card.copyWithCount(1);
        out.remove(GRADE);
        out.remove(CERT);
        out.remove(DAMAGED);
        out.remove(dev.tcgshop.lategame.labs.LabBrand.BRAND);
        out.remove(dev.tcgshop.lategame.cards.CardExtras.FINISH); // 1.3 (C3b): a premium finish belongs to the slab (an error card keeps its misprint)
        out.remove(DataComponents.CUSTOM_NAME);
        Component proto = out.getItem().components().get(DataComponents.ITEM_NAME);
        if (proto != null) out.set(DataComponents.ITEM_NAME, proto);
        else out.remove(DataComponents.ITEM_NAME);
        return out;
    }

    /** 1.2: is that card an old print (OLD_YEAR or earlier), graded and restored with the old rules? */
    public static boolean isOldPrint(net.minecraft.resources.ResourceLocation card) {
        return dev.tcgshop.pricing.GradeModel.year(card) <= OLD_YEAR;
    }

    /** Legacy 1.2 restorer chance of that card (RESTORE_HIGH_CHANCE, or RESTORE_HIGH_CHANCE_OLD for old prints); not used by rollRestored. */
    public static double restoreHighChance(net.minecraft.resources.ResourceLocation card) {
        return isOldPrint(card) ? RESTORE_HIGH_CHANCE_OLD : RESTORE_HIGH_CHANCE;
    }

    /**
     * Card Restorer: grade of a restored card (tenths). The card gets a fresh roll(r, card) (the owner's whole-grade table
     * of its print era plus a random decimal); if that roll is below the grade the slab had when it was cracked, the card
     * keeps the cracked grade instead, so a restoration is never worse than before. RESTORE_HIGH_CHANCE(_OLD) and the
     * RESTORE_HIGH table are no longer used here.
     */
    public static int rollRestored(RandomSource r, net.minecraft.resources.ResourceLocation card, int crackedFrom) {
        return Math.max(Math.max(10, Math.min(CRACK_BELOW - 1, crackedFrom)), roll(r, card)); // never worse than before
    }

    /** Weighted pick over bands (tenths equally likely inside a band); the Grade 10 band is multiplied by g10Scale. */
    private static int pick(RandomSource r, Band[] bands, double g10Scale) { return pick(r, bands, g10Scale, 101, 1); }

    /** Same, and every band starting at penaltyFrom or above is also multiplied by penalty. */
    private static int pick(RandomSource r, Band[] bands, double g10Scale, int penaltyFrom, double penalty) {
        double total = 0;
        for (Band b : bands) total += b.percent * (b.from >= 100 ? g10Scale : 1) * (b.from >= penaltyFrom ? penalty : 1);
        double x = r.nextDouble() * total;
        for (Band b : bands) {
            double w = b.percent * (b.from >= 100 ? g10Scale : 1) * (b.from >= penaltyFrom ? penalty : 1);
            if (x < w) return b.from + (int) Math.min(b.to - b.from, Math.floor(x / w * (b.to - b.from + 1)));
            x -= w;
        }
        return bands[bands.length - 1].from;
    }

    /**
     * Random grade for that card (tenths, 10..100). The owner's tables are the only grade system: a whole grade is picked
     * from MODERN_WHOLE (prints after OLD_YEAR) or OLD_WHOLE (OLD_YEAR or earlier), then decimalize gives it its decimal.
     * The card's age inside an era does not change the odds.
     */
    public static int roll(RandomSource r, net.minecraft.resources.ResourceLocation card) {
        return dev.tcgshop.cobblemon.ShopHelpers.gradeRoll(r, card, decimalize(r, pickWhole(r, isOldPrint(card) ? OLD_WHOLE : MODERN_WHOLE))); // 2.0.0: Psychic helper reroll
    }

    /**
     * X4: turns a whole grade into tenths with a decimal. Whole grade g from 1 to 9 becomes g.0 to g.9, every tenth
     * equally likely (so the whole-grade tables keep their exact totals); Grade 10 stays exactly 10.0.
     */
    public static int decimalize(RandomSource r, int whole) {
        int g = Math.max(1, Math.min(10, whole));
        return g >= 10 ? 100 : g * 10 + r.nextInt(10);
    }

    /** Owner's grade odds in % for whole grades 10, 9, 8 ... 1: modern prints (2017 and later). */
    public static final double[] MODERN_WHOLE = {43, 34, 14, 4, 2, 1, 0.7, 0.4, 0.3, 0.6};
    /** Owner's grade odds in % for whole grades 10, 9, 8 ... 1: old prints (2016 or earlier). */
    public static final double[] OLD_WHOLE = {9, 20, 24, 18, 12, 7, 4, 2, 1, 3};

    /** Picks a whole grade (10 down to 1) from a 10-entry % table. */
    public static int pickWhole(RandomSource r, double[] table) {
        double total = 0;
        for (double v : table) total += v;
        double x = r.nextDouble() * total;
        for (int i = 0; i < table.length; i++) { x -= table[i]; if (x < 0) return 10 - i; }
        return 10 - (table.length - 1);
    }

    /** Prints from this year or earlier are "old prints": they roll OLD_WHOLE instead of MODERN_WHOLE. */
    public static final int OLD_YEAR = 2016;
    /** Legacy 1.1 old-print penalty (results >= 5.0 kept 0.5 % of their weight). No longer used by roll. */
    public static final double OLD_HIGH_FACTOR = 0.005;
    /** Legacy 1.1 old-print 4.9/5.0/5.1 cluster. No longer used by roll. */
    public static final double OLD_CLUSTER_CHANCE = 0.30;
    // 1.2: newer prints no longer use the 1.1 NEW_HIGH_FROM = 56 / NEW_HIGH_FACTOR = 0.05 penalty (results averaged below
    // 5.0, too harsh); they roll the NEW_ODDS table instead.
    public static final int OLD_CLUSTER_FROM = 49, OLD_CLUSTER_TO = 51;

    /**
     * Generic roll without identifying the card: the MODERN_WHOLE table with decimals. To grade real cards, always use
     * roll(RandomSource, ResourceLocation) (old prints use OLD_WHOLE).
     */
    public static int roll(RandomSource r) {
        return decimalize(r, pickWhole(r, MODERN_WHOLE));
    }

    /** Fraction of the jump up to Grade 10 reached at Grade g: ((grade-1)/9)^3 (0 at Grade 1, 1 at Grade 10). */
    public static double multiplier(int g) {
        double v = Math.max(1, Math.min(10, g / 10.0));
        return Math.pow((v - 1) / 9.0, 3);
    }

    public static String format(int g) {
        if (g >= 100) return "10";
        return g >= 0 ? FORMAT[g] : formatUncached(g); // 1.4.0 (O): no String.format per slot and frame
    }

    /** The formula behind {@link #format} (the table is built from it; the selftest compares both). */
    public static String formatUncached(int g) {
        return g >= 100 ? "10" : String.format(Locale.ROOT, "%.1f", g / 10.0);
    }

    /** 1.4.0 (O): grades 0..99 pre-formatted ("0.0" .. "9.9"). */
    private static final String[] FORMAT = new String[100];

    static {
        for (int g = 0; g < FORMAT.length; g++) FORMAT[g] = formatUncached(g);
    }

    /** Grade name (GEM MINT, MINT, NM...). */
    public static String labelKey(int g) {
        if (g >= 100) return "tcgshop.grade.label.10";
        if (g >= 95) return "tcgshop.grade.label.95";
        return "tcgshop.grade.label." + Math.max(1, g / 10);
    }

    public static int color(int g) {
        if (g >= 100) return 0xFFFFC233;
        if (g >= 90) return 0xFF43D9A0;
        if (g >= 80) return 0xFF5AA9FF;
        if (g >= 60) return 0xFFB8BCC8;
        if (g >= 40) return 0xFFFF9F43;
        return 0xFFFF5A5A;
    }

    /** Applies the grade to a copy of the card (name with the grade, certificate). */
    public static ItemStack apply(ItemStack card, int grade, int cert) {
        if (isDamaged(card) || isGraded(card)) card = plain(card); // 1.2: a restored card drops its damage mark and old name
        else if (card.has(DataComponents.CUSTOM_NAME)) { card = card.copy(); card.remove(DataComponents.CUSTOM_NAME); } // 1.2: the "[CG x]" name always shows
        ItemStack out = card.copyWithCount(1);
        Component original = card.getHoverName();
        out.set(GRADE, grade);
        out.set(CERT, cert);
        MutableComponent name = Component.empty().append(original).append(Component.literal(" [CG " + format(grade) + "]")
                .withColor(color(grade) & 0xFFFFFF));
        out.set(DataComponents.ITEM_NAME, name);
        return out;
    }

    public static Component tooltip(int g) {
        return Component.literal("CobbleGrade " + format(g) + " · ").withStyle(ChatFormatting.BOLD).withColor(color(g) & 0xFFFFFF)
                .append(Component.translatable(labelKey(g)).withColor(color(g) & 0xFFFFFF));
    }
}
