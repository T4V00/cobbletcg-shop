package dev.tcgshop.lategame.staff;

import com.mojang.serialization.Codec;
import dev.tcgshop.TcgShop;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C4b item 54) counterfeit cards: tcgshop:counterfeit = the name of the customer who sold it. The mark is put on the
 * card only when you buy it from a counterfeit seller (CustomerEntity.acceptDeal); during the deal the card looks like any
 * other (the deal window gets the plain card), so only a card expert on patrol (CardExpert) can see through it.
 * A counterfeit is worth 1 CobbleDollar (PriceService.priceCd, {@link #adjustValue}), is refused for grading
 * (GradingService) and is its own binder entry (BinderData via CardExtras.isSpecial / signatureSuffix).
 */
public final class Counterfeits {
    private Counterfeits() {}

    public static final DataComponentType<String> COUNTERFEIT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "counterfeit"),
            DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
    public static final int COLOR = 0xFF8A8A;

    public static void init() {
        // class load = registration (LateGame.init)
    }

    public static boolean is(ItemStack st) {
        return !st.isEmpty() && st.has(COUNTERFEIT);
    }

    /** A copy of the card marked as counterfeit (sold by seller). */
    public static ItemStack mark(ItemStack card, String seller) {
        ItemStack out = card.copyWithCount(1);
        out.set(COUNTERFEIT, seller == null ? "" : seller);
        return out;
    }

    /** PriceService.priceCd: a counterfeit is worth 1. */
    public static long adjustValue(ItemStack st, long cd) {
        return is(st) ? 1 : cd;
    }

    /** BinderData signature suffix ("" for every other card). */
    public static String signatureSuffix(ItemStack st) {
        String v = st.isEmpty() ? null : st.get(COUNTERFEIT);
        return v == null ? "" : "|c" + v;
    }

    /** Tooltip lines right under the name. */
    public static void tooltip(ItemStack st, List<Component> lines) {
        if (!is(st)) return;
        int pos = Math.min(lines.size(), 1);
        lines.add(pos, Component.translatable("tcgshop.fake.tooltip").withColor(COLOR & 0xFFFFFF).withStyle(ChatFormatting.BOLD));
        String who = st.get(COUNTERFEIT);
        lines.add(Math.min(pos + 1, lines.size()), (who == null || who.isEmpty() ? Component.translatable("tcgshop.fake.tooltip_desc")
                : Component.translatable("tcgshop.fake.tooltip_from", who)).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }
}
