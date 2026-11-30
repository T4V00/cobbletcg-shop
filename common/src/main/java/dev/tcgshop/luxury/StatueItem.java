package dev.tcgshop.luxury;

import dev.tcgshop.pricing.PriceService;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;

/** Item for a luxury statue: name in its tier color, tier, size (1.2 footprint), catalog price and "cannot be resold". */
public class StatueItem extends BlockItem {
    public final StatueTier tier;

    public StatueItem(StatueBlock block, Properties settings) {
        super(block, settings);
        this.tier = block.tier;
    }

    @Override
    public Component getName(ItemStack stack) {
        MutableComponent t = Component.translatable(getDescriptionId()).withColor(tier.color);
        return tier == StatueTier.MASTERBALL ? t.withStyle(ChatFormatting.BOLD) : t;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        int n = tier.index(), max = StatueTier.values().length;
        String stars = "★".repeat(n) + "☆".repeat(max - n);
        tooltip.add(Component.literal(stars + " ").withColor(tier.color)
                .append(Component.translatable("tcgshop.lux.tip_tier", n, max).withStyle(ChatFormatting.GRAY)));
        tooltip.add(Component.translatable("tcgshop.lux.flavor." + tier.key).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        tooltip.add(tier.sizeTip().withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tcgshop.lux.tip_price", PriceService.format(tier.displayPrice())).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tcgshop.lux.tip_no_resale").withStyle(ChatFormatting.RED));
        if (tier.light > 0) tooltip.add(Component.translatable("tcgshop.lux.tip_glow").withStyle(ChatFormatting.LIGHT_PURPLE));
        // 1.1: in a shop it attracts customers and makes them buy more (the best statue of the shop counts)
        dev.tcgshop.EconomyConfig c = dev.tcgshop.EconomyConfig.INSTANCE;
        tooltip.add(Component.translatable("tcgshop.lux.tip_customers", Math.round(n * c.statueSpawnBonusPerTier * 100) + "%",
                Math.round(n * c.statueBuyBonusPerTier * 100) + "%").withStyle(ChatFormatting.AQUA));
    }

    @Override
    public InteractionResult place(BlockPlaceContext ctx) {
        InteractionResult r = super.place(ctx);
        if (r == InteractionResult.FAIL && ctx.getPlayer() != null && !ctx.getLevel().isClientSide && tier.cellCount() > 1) {
            // explain the real reason: someone else's zone or not enough room (if an entity is in the way, no message, like vanilla)
            BlockPlaceContext pc = updatePlacementContext(ctx);
            if (pc != null) {
                Direction facing = pc.getHorizontalDirection().getOpposite();
                StatueBlock.Problem p = StatueBlock.problem(pc.getLevel(), pc.getClickedPos(), facing, tier, pc.getPlayer(), pc, false);
                if (p != null) StatueBlock.explain(pc.getPlayer(), p, tier, pc.getClickedPos(), facing, false);
            }
        }
        return r;
    }
}
