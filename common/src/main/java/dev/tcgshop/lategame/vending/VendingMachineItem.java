package dev.tcgshop.lategame.vending;

import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C2 item 3) the vending machine item: carries the id of its {@link VendingRegistry} record (custom data
 * "tcgshop_vending"), so its stock, earnings and upgrades follow it. On the server a placement is refused (with the
 * reason) outside a village, when that machine is already placed somewhere else, or (survival) when the placer is not
 * the machine's owner.
 */
public class VendingMachineItem extends BlockItem {
    static final String TAG = "tcgshop_vending";

    public VendingMachineItem(VendingMachineBlock block, Properties settings) {
        super(block, settings);
    }

    public static ItemStack linked(UUID id) {
        ItemStack st = new ItemStack(VendingBlocks.ITEM);
        CompoundTag t = new CompoundTag();
        t.putUUID(TAG, id);
        st.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        return st;
    }

    @Nullable
    public static UUID machineId(ItemStack st) {
        if (!st.is(VendingBlocks.ITEM)) return null;
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return null;
        CompoundTag t = cd.copyTag();
        return t.hasUUID(TAG) ? t.getUUID(TAG) : null;
    }

    @Override
    public InteractionResult place(BlockPlaceContext ctx) {
        if (ctx.getLevel() instanceof ServerLevel sw && ctx.getPlayer() instanceof ServerPlayer sp) {
            BlockPlaceContext pc = updatePlacementContext(ctx);
            if (pc == null) return InteractionResult.FAIL;
            UUID id = machineId(ctx.getItemInHand());
            VendingRegistry.Machine m = id == null ? null : VendingRegistry.get(sw.getServer()).byId(id);
            if (m != null && m.owner != null && !m.owner.equals(sp.getUUID()) && !sp.isCreative()) {
                // copies of the linked item (recall) can exist: they only work for the machine's owner
                sp.displayClientMessage(Component.translatable("tcgshop.vending.err.not_owner", m.ownerName).withStyle(ChatFormatting.RED), false);
                return InteractionResult.FAIL;
            }
            if (m != null && m.placed) {
                sp.displayClientMessage(Component.translatable("tcgshop.vending.err.already_placed", m.pos.getX(), m.pos.getY(), m.pos.getZ())
                        .withStyle(ChatFormatting.RED), false);
                return InteractionResult.FAIL;
            }
            if (!VendingMachines.inVillage(sw, pc.getClickedPos())) {
                sp.displayClientMessage(Component.translatable("tcgshop.vending.err.village").withStyle(ChatFormatting.RED), false);
                return InteractionResult.FAIL;
            }
        }
        return super.place(ctx);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        tooltip.add(Component.translatable("tcgshop.vending.tip.flavor").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        tooltip.add(Component.translatable("tcgshop.vending.tip.where").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tcgshop.vending.tip.use").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tcgshop.vending.tip.away").withStyle(ChatFormatting.AQUA));
        UUID id = machineId(stack);
        tooltip.add(id == null ? Component.translatable("tcgshop.vending.tip.new").withStyle(ChatFormatting.YELLOW)
                : Component.translatable("tcgshop.vending.tip.linked", id.toString().substring(0, 8)).withStyle(ChatFormatting.GOLD));
    }
}
