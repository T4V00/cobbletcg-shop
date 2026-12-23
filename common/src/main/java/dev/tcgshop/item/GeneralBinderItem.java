package dev.tcgshop.item;

import dev.tcgshop.binder.BinderServer;
import dev.tcgshop.collection.BinderTag;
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
 * General Binder: a single inventory with all your cards. Right click or key (G).
 * The first time you open it, it becomes bound to your name: it is unique and nobody else can open it.
 */
public class GeneralBinderItem extends Item {
    public GeneralBinderItem(Properties settings) {
        super(settings);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand) {
        if (user instanceof ServerPlayer sp) {
            // 2.2.1: Accessories' "use to equip" can move the binder into a belt/charm slot before this runs,
            // leaving the hand empty: then open the binder the player carries (inventory or accessory slot).
            ItemStack held = user.getItemInHand(hand);
            BinderServer.openGeneral(sp, held.is(this) ? held : null);
        }
        return InteractionResultHolder.sidedSuccess(user.getItemInHand(hand), world.isClientSide);
    }

    /** 1.3.5 (F1): drop cards from the cursor onto this binder in an inventory to file them at once (binder.QuickStore). */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, net.minecraft.world.inventory.Slot slot,
                                            net.minecraft.world.inventory.ClickAction action, Player player, net.minecraft.world.entity.SlotAccess access) {
        return dev.tcgshop.binder.QuickStore.stackedOnBinder(stack, other, slot, action, player, access);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        BinderTag tag = stack.get(TcgItems.BINDER_TAG);
        if (tag != null) tooltip.add(Component.translatable("tcgshop.binder.owner", tag.ownerName()).withStyle(ChatFormatting.GOLD));
        else tooltip.add(Component.translatable("tcgshop.binder.unbound").withStyle(ChatFormatting.GREEN));
        tooltip.add(Component.translatable("item.tcgshop.general_binder.tip1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.tcgshop.general_binder.tip2").withStyle(ChatFormatting.DARK_GRAY));
    }
}
