package dev.tcgshop.lategame.cards;

import com.mojang.serialization.Codec;
import dev.tcgshop.TcgShop;
import dev.tcgshop.grading.Grading;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C3b items 43 and 52) the two value-changing marks a card can carry (plus the claim seal, {@link #CLAIM_SEAL}, which
 * does not change the value):
 * <ul>
 *   <li>tcgshop:slab_finish = "key|mult": a premium slab finish (gold-plated, holographic, black diamond) bought in the
 *       Empire app (SlabFinishes). It belongs to the slab: cracking the slab (Grading.plain) drops it. The slab's value
 *       is multiplied by mult.</li>
 *   <li>tcgshop:misprint = "type|mult|flat": an error card pulled from a premium pack (ErrorPacks). It belongs to the
 *       printed card and stays when the card is graded or cracked. Value = (normal value + flat) x mult.</li>
 * </ul>
 * Multiplier and fixed part are stored on the stack when it is made, so client and server always agree and a later
 * config change never re-prices cards that already exist. Both make the card a "special" binder entry (BinderData) with
 * its own signature suffix, so they never merge with plain copies. Value: {@link #adjustValue} (PriceService.priceCd).
 */
public final class CardExtras {
    private CardExtras() {}

    public static final DataComponentType<String> FINISH = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "slab_finish"),
            DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
    public static final DataComponentType<String> MISPRINT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "misprint"),
            DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
    /**
     * tcgshop:claim_seal = "kind=player;kind=player": the copies a one-time collection reward was claimed with
     * ({@link #SEAL_MASTER}: one copy of every print of a master set, MasterSets; {@link #SEAL_ULTIMATE}: the Grade 10
     * slabs of the ultimate challenge, UltimateChallenge). A sealed copy keeps its value and can be sold or traded, but
     * never counts for that reward again, for anyone. It belongs to the printed card: grading and cracking keep it.
     */
    public static final DataComponentType<String> CLAIM_SEAL = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "claim_seal"),
            DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
    public static final String SEAL_MASTER = "master", SEAL_ULTIMATE = "ultimate";

    /** Finish keys (index = config order) and their colours. */
    public static final String[] FINISHES = {"gold", "holo", "black_diamond"};
    public static final int[] FINISH_COLORS = {0xFFFFC233, 0xFFC98BFF, 0xFF4EE2EC};
    /** Error types (index = config order). */
    public static final String[] ERRORS = {"miscut", "ink_smear", "missing_holo", "off_center", "double_print", "wrong_back", "upside_down", "blank_back"};
    public static final int ERROR_COLOR = 0xFFFF5A5A;

    public static void init() {
        // class load = registration (LateGame.init)
    }

    // ---------------------------------------------------------------- finish

    /** Index of the slab's finish in {@link #FINISHES}, or -1. */
    public static int finish(ItemStack st) {
        String v = st.isEmpty() ? null : st.get(FINISH);
        if (v == null) return -1;
        String k = v.split("\\|")[0];
        for (int i = 0; i < FINISHES.length; i++) if (FINISHES[i].equals(k)) return i;
        return -1;
    }

    public static double finishMult(ItemStack st) {
        return part(st.isEmpty() ? null : st.get(FINISH), 1, 1);
    }

    /** Puts a finish on a slab (replacing any other one). */
    public static ItemStack applyFinish(ItemStack slab, int finish, double mult) {
        slab.set(FINISH, FINISHES[Math.max(0, Math.min(FINISHES.length - 1, finish))] + "|" + String.format(Locale.ROOT, "%.4f", Math.max(1, mult)));
        return slab;
    }

    // ---------------------------------------------------------------- misprint

    /** Index of the card's error type in {@link #ERRORS}, or -1. */
    public static int misprint(ItemStack st) {
        String v = st.isEmpty() ? null : st.get(MISPRINT);
        if (v == null) return -1;
        String k = v.split("\\|")[0];
        for (int i = 0; i < ERRORS.length; i++) if (ERRORS[i].equals(k)) return i;
        return -1;
    }

    public static boolean isMisprint(ItemStack st) {
        return !st.isEmpty() && st.has(MISPRINT);
    }

    public static double misprintMult(ItemStack st) {
        return part(st.isEmpty() ? null : st.get(MISPRINT), 1, 1);
    }

    public static long misprintFlat(ItemStack st) {
        return Math.max(0, Math.round(part(st.isEmpty() ? null : st.get(MISPRINT), 2, 0)));
    }

    /** Marks the card as an error card of that type (a copy of one card). */
    public static ItemStack makeMisprint(ItemStack card, int type, double mult, long flat) {
        ItemStack out = card.copyWithCount(1);
        out.set(MISPRINT, ERRORS[Math.max(0, Math.min(ERRORS.length - 1, type))] + "|" + String.format(Locale.ROOT, "%.4f", Math.max(1, mult)) + "|" + Math.max(0, flat));
        return out;
    }

    // ---------------------------------------------------------------- claim seal

    /** Was a reward of that kind already claimed with this copy? */
    public static boolean sealed(ItemStack st, String kind) {
        return sealedBy(st, kind) != null;
    }

    /** Name of the player who claimed a reward of that kind with this copy, or null. */
    @Nullable
    public static String sealedBy(ItemStack st, String kind) {
        String v = st.isEmpty() ? null : st.get(CLAIM_SEAL);
        if (v == null) return null;
        for (String part : v.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).equals(kind)) return part.substring(eq + 1);
        }
        return null;
    }

    /** Seals the copy for that kind of reward (claimed by who); returns it. */
    public static ItemStack seal(ItemStack st, String kind, String who) {
        if (sealed(st, kind)) return st;
        String v = st.get(CLAIM_SEAL);
        String part = kind + "=" + who.replace(";", "").replace("=", "");
        st.set(CLAIM_SEAL, v == null || v.isEmpty() ? part : v + ";" + part);
        return st;
    }

    // ---------------------------------------------------------------- shared

    private static double part(@Nullable String v, int idx, double def) {
        if (v == null) return def;
        String[] p = v.split("\\|");
        if (p.length <= idx) return def;
        try {
            double d = Double.parseDouble(p[idx]);
            return Double.isNaN(d) || Double.isInfinite(d) ? def : d;
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** PriceService.priceCd: the card's value with its error and its finish. */
    public static long adjustValue(ItemStack st, long cd) {
        if (st.isEmpty() || (!st.has(MISPRINT) && !st.has(FINISH))) return cd;
        double v = cd;
        if (st.has(MISPRINT)) v = (v + misprintFlat(st)) * Math.max(1, misprintMult(st));
        if (st.has(FINISH) && Grading.isGraded(st)) v *= Math.max(1, finishMult(st));
        return v >= 9.0e18 ? Long.MAX_VALUE : Math.max(1, Math.round(v));
    }

    /** BinderData.isSpecial: an error card is kept as its own stack (a finished slab is graded, so special already). */
    public static boolean isSpecial(ItemStack st) {
        return isMisprint(st) || (!st.isEmpty() && (st.has(FINISH) || st.has(CLAIM_SEAL)))
                || dev.tcgshop.lategame.staff.Counterfeits.is(st) // 1.3 (C4b): a counterfeit is its own entry
                || dev.tcgshop.visitors.SignedCards.isSigned(st) // 2.0.0: a signed card is its own entry
                || dev.tcgshop.partners.PartnerSigned.isSigned(st); // 2.3.0: a partner-signed card too
    }

    /** BinderData.signature suffix ("" for every other card, so older keys never change). */
    public static String signatureSuffix(ItemStack st) {
        if (st.isEmpty()) return "";
        String s = "";
        String m = st.get(MISPRINT);
        if (m != null) s += "|e" + m;
        String f = st.get(FINISH);
        if (f != null) s += "|f" + f;
        String c = st.get(CLAIM_SEAL);
        if (c != null) s += "|s" + c;
        s += dev.tcgshop.lategame.staff.Counterfeits.signatureSuffix(st); // 1.3 (C4b)
        s += dev.tcgshop.visitors.SignedCards.signatureSuffix(st); // 2.0.0: signed by the Card Artist
        s += dev.tcgshop.partners.PartnerSigned.signatureSuffix(st); // 2.3.0: signed by a partner (max bond)
        return s;
    }

    /** Tooltip lines (after the grade lines): the error and the finish with their value multiplier. */
    public static void tooltip(ItemStack st, List<Component> lines) {
        int pos = Math.min(lines.size(), Grading.isGraded(st) ? 3 : 1);
        int e = misprint(st);
        if (e >= 0) {
            lines.add(pos++, Component.translatable("tcgshop.misprint.tooltip", Component.translatable("tcgshop.misprint.type." + ERRORS[e]),
                    mult(misprintMult(st))).withColor(ERROR_COLOR & 0xFFFFFF).withStyle(ChatFormatting.BOLD));
            lines.add(pos++, Component.translatable("tcgshop.misprint.desc." + ERRORS[e]).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }
        int f = finish(st);
        if (f >= 0 && Grading.isGraded(st))
            lines.add(pos++, Component.translatable("tcgshop.finish.tooltip", Component.translatable("tcgshop.finish." + FINISHES[f]), mult(finishMult(st)))
                    .withColor(FINISH_COLORS[f] & 0xFFFFFF).withStyle(ChatFormatting.BOLD));
        for (String kind : new String[]{SEAL_MASTER, SEAL_ULTIMATE}) {
            String who = sealedBy(st, kind);
            if (who != null) lines.add(Math.min(pos++, lines.size()), Component.translatable("tcgshop.seal." + kind, who).withStyle(ChatFormatting.DARK_AQUA));
        }
    }

    public static String mult(double m) {
        String s = String.format(Locale.ROOT, "%.2f", m);
        if (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
        return "x" + s;
    }
}
