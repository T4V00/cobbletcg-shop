package dev.tcgshop.lategame.hall;

import dev.tcgshop.lategame.LateGame;
import dev.tcgshop.pricing.PriceService;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;

/**
 * 1.3 (C1) Customer's Hall item: tooltip with what it does (the server's values, LateGame.clientInfo), its size (10x10
 * or, 1.4.0 H, 11x10 for the wide hall), its price and "cannot be resold". When a placement fails on the server the real
 * reason is told (room, shop, the shop's maximum of halls).
 */
public class HallItem extends BlockItem {
    /** 1.4.0 (H): this item's hall type. */
    public final HallShape shape;

    public HallItem(HallBlock block, Properties settings) {
        super(block, settings);
        this.shape = block.shape;
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable(getDescriptionId()).withColor(0xFFE8C25A).withStyle(ChatFormatting.BOLD);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        tooltip.add(Component.translatable("tcgshop.hall.tip.flavor").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        if (shape == HallShape.WIDE) tooltip.add(Component.translatable("tcgshop.hall.tip.wide").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        tooltip.add(Component.translatable("tcgshop.hall.tip.size", shape.sideX, shape.sideZ, HallShape.PILLAR_BLOCKS + 1).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tcgshop.hall.tip.where", LateGame.hallMax()).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tcgshop.hall.tip.effect", Math.round(LateGame.hallBonus() * 100) + "%", Math.round(LateGame.hallShare() * 100) + "%")
                .withStyle(ChatFormatting.AQUA));
        long price = LateGame.hallPrice();
        if (price > 0) tooltip.add(Component.translatable("tcgshop.lux.tip_price", PriceService.format(price)).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tcgshop.hall.tip.no_resale").withStyle(ChatFormatting.RED));
    }

    @Override
    public InteractionResult place(BlockPlaceContext ctx) {
        InteractionResult r = super.place(ctx);
        if (r == InteractionResult.FAIL && ctx.getPlayer() != null && !ctx.getLevel().isClientSide) {
            BlockPlaceContext pc = updatePlacementContext(ctx);
            if (pc != null) {
                Direction facing = pc.getHorizontalDirection();
                CustomersHall.Problem p = CustomersHall.problem(pc.getLevel(), shape, pc.getClickedPos(), facing, pc.getPlayer(), pc);
                if (p != null) CustomersHall.explain(pc.getPlayer(), shape, p);
            }
        }
        return r;
    }
}
