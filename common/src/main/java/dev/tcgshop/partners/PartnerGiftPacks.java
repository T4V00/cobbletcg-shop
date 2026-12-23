package dev.tcgshop.partners;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

/**
 * 2.3.0: booster packs (and the anniversary booster boxes) a partner gives you are GIFTS: they can be opened, never sold.
 * The mark is CUSTOM_DATA {@link #KEY} = the partner id, so a gift pack only stacks with identical gift packs from the
 * same partner. A gift box keeps the mark while placed (BoosterBox.BoxEntity) and passes it to the 36 packs inside.
 * Refused by every sale path: shop displays (placing by hand, hoppers and the General Manager), customers, vending
 * machines, Poké Delivery, phone quick sell and the Wholesaler. Tooltip: "Gift from &lt;partner&gt; — can't be sold".
 */
public final class PartnerGiftPacks {
    private PartnerGiftPacks() {}

    public static final String KEY = "tcgshop_partner_gift";

    /** Marks the stack as a gift of that partner (in place) and returns it. */
    public static ItemStack mark(ItemStack st, String partner) {
        if (st == null || st.isEmpty()) return st;
        String id = partner == null || partner.isEmpty() ? "?" : partner;
        CustomData.update(DataComponents.CUSTOM_DATA, st, (CompoundTag t) -> t.putString(KEY, id));
        return st;
    }

    public static boolean isGift(@Nullable ItemStack st) {
        if (st == null || st.isEmpty()) return false;
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        return cd != null && cd.contains(KEY);
    }

    /** The partner id who gave it, or null for any other stack. */
    @Nullable
    @SuppressWarnings("deprecation")
    public static String partner(@Nullable ItemStack st) {
        if (!isGift(st)) return null;
        return st.get(DataComponents.CUSTOM_DATA).getUnsafe().getString(KEY);
    }

    /** The partner's display name (translated on the client), or the raw id for an unknown partner. */
    public static Component partnerName(String id) {
        return Partners.find(id) != null ? Component.translatable(Partners.nameKey(id)) : Component.literal(id);
    }

    /** The tooltip line "Gift from &lt;partner&gt; — can't be sold", or null for any other stack. */
    @Nullable
    public static Component tooltip(ItemStack st) {
        String p = partner(st);
        if (p == null) return null;
        return Component.translatable("tcgshop.gift_pack.tooltip", partnerName(p)).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC);
    }

    /** Refuses selling a gift: tells the player why and returns true. Any other stack: false, no message. */
    public static boolean refuse(ServerPlayer p, ItemStack st) {
        String id = partner(st);
        if (id == null) return false;
        p.displayClientMessage(Component.translatable("tcgshop.gift_pack.no_sell", partnerName(id)).withStyle(ChatFormatting.LIGHT_PURPLE), false);
        return true;
    }
}
