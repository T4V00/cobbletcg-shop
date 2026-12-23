package dev.tcgshop.bandolier;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 2.3.0: the Ball Bandolier item (see {@link BallBandolier}). Right-click: open it. Sneak + right-click: ground pickup
 * on / off. In an inventory it works like a bundle for balls: click it with balls on the cursor to store them, or
 * right-click a ball stack while holding the bandolier on the cursor.
 */
public class BallBandolierItem extends Item {
    public BallBandolierItem(Properties settings) {
        super(settings);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand) {
        ItemStack stack = user.getItemInHand(hand);
        if (!world.isClientSide && user instanceof ServerPlayer sp) {
            if (sp.isShiftKeyDown()) BallBandolier.toggleAuto(sp, stack);
            else BallBandolier.sendState(sp, stack, true);
        }
        return InteractionResultHolder.sidedSuccess(stack, world.isClientSide);
    }

    /** Balls on the cursor clicked onto the bandolier (left or right click) go in, up to the cap. */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack me, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess access) {
        if (!BallBandolier.accepts(other) || !slot.allowModification(player)) return false;
        String id = BallBandolier.key(other.getItem());
        BandolierData d = BallBandolier.data(me);
        int n = BandolierMath.acceptable(d.count(id), action == ClickAction.SECONDARY ? 1 : other.getCount(), BallBandolier.cap());
        if (n <= 0) {
            player.playSound(SoundEvents.BUNDLE_INSERT, 0.5f, 0.5f);
            return true; // full: keep the balls on the cursor, never swap them into the bandolier's slot
        }
        other.shrink(n);
        me.set(BallBandolier.DATA, d.add(id, n, BallBandolier.cap()));
        player.playSound(SoundEvents.BUNDLE_INSERT, 0.8f, 0.8f + player.level().getRandom().nextFloat() * 0.4f);
        return true;
    }

    /** The bandolier on the cursor right-clicked onto a ball stack takes that stack. */
    @Override
    public boolean overrideStackedOnOther(ItemStack me, Slot slot, ClickAction action, Player player) {
        if (action != ClickAction.SECONDARY) return false;
        ItemStack other = slot.getItem();
        if (!BallBandolier.accepts(other) || !slot.allowModification(player)) return false;
        String id = BallBandolier.key(other.getItem());
        BandolierData d = BallBandolier.data(me);
        int n = BandolierMath.acceptable(d.count(id), other.getCount(), BallBandolier.cap());
        if (n <= 0) return true;
        ItemStack took = slot.safeTake(other.getCount(), n, player);
        if (took.isEmpty()) return true;
        me.set(BallBandolier.DATA, d.add(id, took.getCount(), BallBandolier.cap()));
        player.playSound(SoundEvents.BUNDLE_INSERT, 0.8f, 0.8f + player.level().getRandom().nextFloat() * 0.4f);
        return true;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return BallBandolier.data(stack).total() > 0;
    }

    /** The bar shows how full the fullest ball type is (green -> gold when one is at the cap). */
    @Override
    public int getBarWidth(ItemStack stack) {
        int top = 0;
        for (int v : BallBandolier.data(stack).balls().values()) top = Math.max(top, v);
        return Math.min(13, Math.round(13f * top / Math.max(1, BallBandolier.cap())));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return getBarWidth(stack) >= 13 ? 0xFFC83D : 0x5CC8FF;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        BandolierData d = BallBandolier.data(stack);
        long total = d.total();
        if (total <= 0) tooltip.add(Component.translatable("tcgshop.bandolier.tip.empty").withStyle(ChatFormatting.GRAY));
        else {
            tooltip.add(Component.translatable("tcgshop.bandolier.tip.total", total, d.balls().size()).withStyle(ChatFormatting.GOLD));
            List<Map.Entry<String, Integer>> top = new ArrayList<>(d.balls().entrySet());
            top.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
            for (int i = 0; i < Math.min(3, top.size()); i++) {
                Item it = BallBandolier.item(top.get(i).getKey());
                Component name = it == null ? Component.literal(top.get(i).getKey()) : it.getDescription();
                tooltip.add(Component.translatable("tcgshop.bandolier.tip.line", top.get(i).getValue(), name).withStyle(ChatFormatting.GRAY));
            }
            if (top.size() > 3) tooltip.add(Component.translatable("tcgshop.bandolier.tip.more", top.size() - 3).withStyle(ChatFormatting.DARK_GRAY));
        }
        tooltip.add(Component.translatable(d.autoPickup() ? "tcgshop.bandolier.tip.auto_on" : "tcgshop.bandolier.tip.auto_off")
                .withStyle(d.autoPickup() ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tcgshop.bandolier.tip.use").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tcgshop.bandolier.tip.cursor").withStyle(ChatFormatting.DARK_GRAY));
    }
}
