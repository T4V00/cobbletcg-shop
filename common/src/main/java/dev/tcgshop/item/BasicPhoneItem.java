package dev.tcgshop.item;

import dev.tcgshop.shop.ShopServer;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * 2.1.1: Basic Phone. Opens the same phone screen as the TCG Phone, which (when no TCG Phone is carried) runs in basic
 * mode: only the Market and the upgrade into the TCG Phone (dev.tcgshop.phone.BasicPhone). A plain 2D item: it does not
 * count as a TCG Phone anywhere else (friends, loans, quick sell, Empire, Park... keep requiring TCG_PHONE).
 */
public class BasicPhoneItem extends Item {
    public BasicPhoneItem(Properties settings) {
        super(settings);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand) {
        if (user instanceof ServerPlayer sp) { // the same as PhoneItem.use (the sync inside openStore carries "basic")
            ShopServer.syncZones(sp);
            dev.tcgshop.collection.CollectionService.sync(sp);
            ShopServer.openStore(sp, -1, ShopServer.phoneCatalog(), ShopServer.PHONE_FACTOR);
            world.playSound(null, user.blockPosition(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 0.5f, 1.5f);
        }
        return InteractionResultHolder.sidedSuccess(user.getItemInHand(hand), world.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        tooltip.add(Component.translatable("item.tcgshop.basic_phone.tip").withStyle(ChatFormatting.GRAY));
        // 2.1.1: no craft hint: the in-phone paid upgrade (or the Market) is the only way to a TCG Phone
        tooltip.add(Component.translatable("item.tcgshop.basic_phone.tip2").withStyle(ChatFormatting.DARK_GRAY));
    }
}
