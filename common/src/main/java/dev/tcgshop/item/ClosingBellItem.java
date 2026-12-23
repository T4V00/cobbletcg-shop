package dev.tcgshop.item;

import dev.tcgshop.entity.ClosingBell;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;

/**
 * 2.1.1: the Closing Bell. Right-click ONE customer or visiting NPC with it and it leaves: it walks 64-96 blocks away
 * and vanishes where nobody sees it (entity.ClosingBell). 3 s cooldown. Used through mixin.ClosingBellMixin (before
 * the NPC's own right-click); NPCs it does not work on (staff, guards, shopkeepers, masters, leaders...) get the click
 * as usual.
 */
public class ClosingBellItem extends Item {
    public ClosingBellItem(Properties settings) {
        super(settings);
    }

    /**
     * The bell in {@code hand} used on an NPC (both sides). Returns the result that replaces the NPC's own interaction,
     * or null when the bell does not apply (not the bell, or an NPC class it ignores).
     */
    @Nullable
    public static InteractionResult useOnNpc(Mob npc, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.is(TcgItems.CLOSING_BELL)) {
            // an NPC that was rung out does no more business (deal windows, trades, talk) on its way out
            return !player.level().isClientSide && ClosingBell.isLeaving(npc) ? InteractionResult.CONSUME : null;
        }
        if (!ClosingBell.eligibleClass(npc.getClass())) return null;
        if (player.level().isClientSide) return InteractionResult.SUCCESS; // arm swing; the server decides
        if (!(player instanceof ServerPlayer sp) || player.isSpectator()) return InteractionResult.CONSUME;
        if (sp.getCooldowns().isOnCooldown(stack.getItem())) return InteractionResult.CONSUME;
        if (ClosingBell.ring(sp, npc)) sp.getCooldowns().addCooldown(stack.getItem(), ClosingBell.COOLDOWN_TICKS);
        else sp.getCooldowns().addCooldown(stack.getItem(), 10); // a refusal: no click spam
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        tooltip.add(Component.translatable("item.tcgshop.closing_bell.tip1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.tcgshop.closing_bell.tip2").withStyle(ChatFormatting.DARK_GRAY));
    }
}
