package dev.tcgshop.lategame.misprint;

import dev.masterball.api.card.CardCatalog;
import dev.tcgshop.lategame.cards.CardItems;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * 1.3 (C3b item 52) a premium pack of one set (tcgshop:premium_set): right-click opens it at once (ErrorPacks.open). It
 * holds a normal pack of the set, and each card may come out as an error card (misprint), the only way to get one.
 */
public class PremiumPackItem extends Item {
    public PremiumPackItem(Properties settings) {
        super(settings);
    }

    public static String set(ItemStack st) {
        return st.getOrDefault(CardItems.PREMIUM_SET, "mew151");
    }

    @Override
    public Component getName(ItemStack stack) {
        CardCatalog.SetInfo s = CardCatalog.set(set(stack));
        return Component.translatable("item.tcgshop.premium_pack.named", s == null ? set(stack) : s.name()).withColor(0xFFD34D);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tcgshop.errorpacks.tip").withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("tcgshop.errorpacks.tip_open").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand) {
        ItemStack st = user.getItemInHand(hand);
        if (!world.isClientSide && user instanceof ServerPlayer sp) ErrorPacks.open(sp, st);
        return InteractionResultHolder.sidedSuccess(st, world.isClientSide);
    }
}
