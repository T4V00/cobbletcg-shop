package dev.tcgshop.partners;

import dev.masterball.api.card.CardInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

/**
 * 2.3.0 (partners phase 4): the max-bond reward, the partner's most valuable card (partners.json "reward") as a SIGNED
 * print: CUSTOM_DATA {@link #KEY} = "&lt;partner id&gt;|&lt;player name&gt;". The binder and the zoom view draw a gold
 * signature and "To &lt;player&gt;"; the value is the normal market value x (1 + signedPremium) (PriceService); it is
 * its own binder entry (CardExtras) and is never bought by NPCs (phone quick sell, Wholesaler, shop customers). Reads are
 * allocation-light (hot price path).
 */
public final class PartnerSigned {
    private PartnerSigned() {}

    public static final String KEY = "tcgshop_partner_signed";
    public static final int MAX_NAME = 32;

    public static boolean isSigned(@Nullable ItemStack st) {
        if (st == null || st.isEmpty()) return false;
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        return cd != null && cd.contains(KEY);
    }

    @SuppressWarnings("deprecation")
    private static String raw(ItemStack st) {
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        return cd == null ? "" : cd.getUnsafe().getString(KEY);
    }

    /** The partner id who signed it, or null. */
    @Nullable
    public static String partner(ItemStack st) {
        if (!isSigned(st)) return null;
        String v = raw(st);
        int bar = v.indexOf('|');
        return bar < 0 ? v : v.substring(0, bar);
    }

    /** The player it is dedicated to ("To &lt;player&gt;"), or null. */
    @Nullable
    public static String to(ItemStack st) {
        if (!isSigned(st)) return null;
        String v = raw(st);
        int bar = v.indexOf('|');
        return bar < 0 ? "" : v.substring(bar + 1);
    }

    /** A signed copy (count 1). Not a card or already signed: an unchanged copy. */
    public static ItemStack sign(ItemStack card, String partner, String player) {
        ItemStack out = card.copyWithCount(1);
        if (!CardInfo.isCard(out) || isSigned(out)) return out;
        String p = partner == null ? "" : partner.replace("|", "");
        String who = player == null ? "" : player.replace("|", "");
        if (who.length() > MAX_NAME) who = who.substring(0, MAX_NAME);
        String v = p + "|" + who;
        CustomData.update(DataComponents.CUSTOM_DATA, out, (CompoundTag t) -> t.putString(KEY, v));
        return out;
    }

    /** Value of a signed copy: cd x (1 + premium); any other stack keeps cd. */
    public static long adjustValue(ItemStack st, long cd) {
        if (cd <= 0 || !isSigned(st)) return cd;
        return premium(cd, dev.tcgshop.calls.CallsConfig.INSTANCE.signedPremium);
    }

    /** Pure: cd x (1 + premium), premium clamped 0..5, never overflowing. */
    public static long premium(long cd, double premium) {
        double v = cd * (1 + Math.max(0, Math.min(5, premium)));
        return v >= 9.0e18 ? Long.MAX_VALUE : Math.max(cd, Math.round(v));
    }

    /** Binder signature suffix ("" for every other card). */
    public static String signatureSuffix(ItemStack st) {
        return isSigned(st) ? "|p" + raw(st) : "";
    }
}
