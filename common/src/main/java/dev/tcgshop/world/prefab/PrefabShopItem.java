package dev.tcgshop.world.prefab;

import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopServer;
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
 * 1.9.0: a Shop Kit. Use = particle preview of the building in front of you; sneak + use within 10 s = it gets built
 * ({@link PrefabService}). The kit is only used up when the build starts.
 */
public class PrefabShopItem extends Item {
    public final PrefabShops.Kit kit;

    public PrefabShopItem(PrefabShops.Kit kit, Properties settings) {
        super(settings);
        this.kit = kit;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand) {
        ItemStack st = user.getItemInHand(hand);
        if (world.isClientSide) return InteractionResultHolder.success(st);
        if (user instanceof ServerPlayer sp) PrefabService.onUse(sp, hand, kit);
        return InteractionResultHolder.consume(st);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        tooltip.add(Component.translatable("tcgshop.prefab.tip_kind." + kit.design).withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tcgshop.prefab.tip_zone", Component.translatable("tcgshop.shop.tier." + kit.tier.key),
                kit.tier.size, kit.tier.size).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tcgshop.prefab.tip_use1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tcgshop.prefab.tip_use2").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tcgshop.prefab.tip_rule").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        long price = ShopServer.priceOf(stack, 1.0);
        if (price > 0) tooltip.add(Component.translatable("tcgshop.prefab.tip_price", PriceService.format(price)).withStyle(ChatFormatting.GOLD));
    }
}
