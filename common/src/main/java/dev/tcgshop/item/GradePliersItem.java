package dev.tcgshop.item;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.grading.Grading;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * 1.2: Grade-Breaking Pliers. Cracks the slab of a graded card below Grade 5.0: the card loses its grade and certificate
 * and becomes "partially damaged" (Grading.crack), ready for the Card Restorer (phone, CobbleGrade app). Two ways to use it:
 * <ul>
 *   <li>hold the pliers in one hand and the slab in the other, then use the pliers;</li>
 *   <li>in any inventory screen, pick up the pliers and right-click the slab with them.</li>
 * </ul>
 * Each crack costs one use (durability {@link #USES}); slabs of Grade 5.0 or more are refused. Everything happens on the
 * server (no randomness, the old certificate only lived on the cracked stack), so there is nothing to duplicate.
 */
public class GradePliersItem extends Item {
    public static final int USES = 24; // 1.3.5: x3 (owner, 2026-11-29; was 8)

    public GradePliersItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack pliers = player.getItemInHand(hand);
        InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack slab = player.getItemInHand(other);
        if (!CardInfo.isCard(slab)) {
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("tcgshop.pliers.how").withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.pass(pliers);
        }
        if (level.isClientSide) return InteractionResultHolder.success(pliers);
        if (!check(player, slab)) return InteractionResultHolder.fail(pliers);
        ItemStack cracked = Grading.crack(slab);
        slab.shrink(1);
        if (slab.isEmpty()) player.setItemInHand(other, cracked);
        else player.getInventory().placeItemBackInInventory(cracked);
        done(player, pliers, cracked);
        return InteractionResultHolder.consume(pliers);
    }

    /** Inventory: right-click a slab while carrying the pliers. */
    @Override
    public boolean overrideStackedOnOther(ItemStack pliers, Slot slot, ClickAction action, Player player) {
        if (action != ClickAction.SECONDARY) return false;
        ItemStack slab = slot.getItem();
        if (!CardInfo.isCard(slab) || !slot.allowModification(player)) return false;
        // the server cracks it and syncs the slot; the creative inventory screen is client-authoritative instead (it never
        // sends this click to the server, it pushes the changed slots itself), so there the client cracks it
        if (player.level().isClientSide && !creativeScreen(player)) return true;
        if (!check(player, slab)) return true;
        ItemStack cracked = Grading.crack(slab);
        if (slab.getCount() <= 1) slot.set(cracked);
        else {
            slab.shrink(1);
            slot.setChanged();
            player.getInventory().placeItemBackInInventory(cracked);
        }
        done(player, pliers, cracked);
        return true;
    }

    /**
     * Is the player in the creative inventory screen? Its menu (client only) is the one menu besides the player's own
     * inventory menu that has container id 0; every server-backed container has a positive id.
     */
    private static boolean creativeScreen(Player player) {
        return player.getAbilities().instabuild && player.containerMenu != player.inventoryMenu && player.containerMenu.containerId == 0;
    }

    /** Can this card be cracked? Tells the player why not. */
    private static boolean check(Player player, ItemStack slab) {
        if (Grading.canCrack(slab)) return true;
        String key = Grading.isDamaged(slab) ? "tcgshop.pliers.already" : Grading.isGraded(slab) ? "tcgshop.pliers.too_high" : "tcgshop.pliers.not_graded";
        player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.RED), true);
        return false;
    }

    private static void done(Player player, ItemStack pliers, ItemStack cracked) {
        Player hear = player.level().isClientSide ? player : null; // client (creative screen): play it for the local player
        player.level().playSound(hear, player.blockPosition(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.5f, 1.6f);
        player.displayClientMessage(Component.translatable("tcgshop.pliers.cracked", cracked.getHoverName(),
                Grading.format(Grading.damagedFrom(cracked))).withStyle(ChatFormatting.GOLD), false);
        // one use; manual damage so it also works on a stack carried by the cursor (not in an equipment slot)
        if (!player.getAbilities().instabuild) {
            int dmg = pliers.getDamageValue() + 1;
            if (dmg >= pliers.getMaxDamage()) {
                pliers.shrink(1);
                player.level().playSound(hear, player.blockPosition(), SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
            } else pliers.setDamageValue(dmg);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tcgshop.pliers.tip1").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tcgshop.pliers.tip2").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.translatable("tcgshop.pliers.uses", stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage()).withStyle(ChatFormatting.DARK_AQUA));
    }
}
