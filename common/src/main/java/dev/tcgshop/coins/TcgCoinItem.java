package dev.tcgshop.coins;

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

import java.util.List;

/**
 * 2.2.1: the collector coin item (see {@link TcgCoins}). Right-click: register it / make it your duel coin / flip it.
 * Sneak + right-click: open the Coin Case.
 */
public class TcgCoinItem extends Item {
    public TcgCoinItem(Properties settings) {
        super(settings);
    }

    @Override
    public Component getName(ItemStack stack) {
        CoinDesigns.Design d = TcgCoins.designOf(stack);
        return d == null ? super.getName(stack) : Component.translatable(d.nameKey());
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        CoinDesigns.Design d = TcgCoins.designOf(stack);
        return d != null && d.series() == CoinDesigns.Series.SHINY;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand) {
        ItemStack stack = user.getItemInHand(hand);
        if (!world.isClientSide && user instanceof ServerPlayer sp) {
            CoinDesigns.Design d = TcgCoins.designOf(stack);
            if (d == null) return InteractionResultHolder.fail(stack);
            if (sp.isShiftKeyDown()) TcgCoins.openCase(sp);
            else TcgCoins.use(sp, d);
            sp.getCooldowns().addCooldown(this, 8);
        }
        return InteractionResultHolder.sidedSuccess(stack, world.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CoinDesigns.Design d = TcgCoins.designOf(stack);
        if (d == null) return;
        tooltip.add(Component.translatable("tcgshop.tcg_coin.tip.series", Component.translatable(d.series().langKey())).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tcgshop.tcg_coin.src." + d.source()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        tooltip.add(Component.translatable("tcgshop.tcg_coin.tip.use").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tcgshop.tcg_coin.tip.case").withStyle(ChatFormatting.DARK_GRAY));
    }
}
