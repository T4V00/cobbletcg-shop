package dev.tcgshop.visitors;

import dev.masterball.api.card.CardInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): signed print variant made by the Card Artist. Stored in the stack's CUSTOM_DATA under {@link #KEY}
 * (the parody artist's name). A signed copy is worth {@code VisitorsConfig.signedValueMult} x its value,
 * the premium capped at the signing fee for that value (2.0.0) (PriceService.priceCd wraps its return with {@link #adjustValue}). Reads are allocation-free (hot price path).
 */
public final class SignedCards {
    private SignedCards() {}

    public static final String KEY = "tcgshop_signed";
    /** Longest stored artist name. */
    public static final int MAX_NAME = 32;

    public static boolean isSigned(ItemStack st) {
        if (st == null || st.isEmpty()) return false;
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        return cd != null && cd.contains(KEY);
    }

    /** The artist who signed it, or null. */
    @Nullable
    @SuppressWarnings("deprecation")
    public static String artist(ItemStack st) {
        if (!isSigned(st)) return null;
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        String a = cd == null ? "" : cd.getUnsafe().getString(KEY);
        return a.isEmpty() ? "?" : a;
    }

    /** A signed copy of the card (count kept). Not a card, or already signed: an unchanged copy. */
    public static ItemStack sign(ItemStack card, String artist) {
        ItemStack out = card.copy();
        if (!CardInfo.isCard(out) || isSigned(out)) return out;
        String name = artist == null || artist.isBlank() ? "?" : artist.length() > MAX_NAME ? artist.substring(0, MAX_NAME) : artist;
        CustomData.update(DataComponents.CUSTOM_DATA, out, (CompoundTag t) -> t.putString(KEY, name));
        return out;
    }

    /**
     * The value of a signed copy (x signedValueMult, rounded); any other stack keeps cd. 2.0.0: the premium is capped
     * at the Card Artist's fee for that value, so signing can never add more value than it cost (no sign-and-sell profit
     * on a capped fee).
     */
    public static long adjustValue(ItemStack st, long cd) {
        if (cd <= 0 || !isSigned(st)) return cd;
        double m = VisitorsConfig.INSTANCE.signedValueMult;
        double premium = Math.min(cd * (m - 1), (double) CardArtist.fee(cd));
        double v = cd + Math.max(0, premium);
        return v >= Long.MAX_VALUE ? Long.MAX_VALUE : Math.round(v);
    }

    /** Signature suffix a binder can use to keep signed copies as their own entry ("" for unsigned cards). */
    public static String signatureSuffix(ItemStack st) {
        String a = artist(st);
        return a == null ? "" : "|g" + a;
    }
}
