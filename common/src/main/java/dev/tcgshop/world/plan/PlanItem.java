package dev.tcgshop.world.plan;

import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.world.design.StructureDesign;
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

/** 2.7.0: a building plan ({@link BuildingPlans}). Use = outline; sneak + use within 10 s = it gets built. */
public class PlanItem extends Item {
    public final BuildingPlans.Plan plan;

    public PlanItem(BuildingPlans.Plan plan, Properties p) {
        super(p);
        this.plan = plan;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level w, Player user, InteractionHand hand) {
        ItemStack st = user.getItemInHand(hand);
        if (w.isClientSide) return InteractionResultHolder.success(st);
        if (user instanceof ServerPlayer sp) PlanService.onUse(sp, hand, plan);
        return InteractionResultHolder.consume(st);
    }

    @Override
    public void appendHoverText(ItemStack st, TooltipContext ctx, List<Component> tip, TooltipFlag type) {
        tip.add(Component.translatable("item.tcgshop.plan_" + plan.id() + ".tip").withStyle(ChatFormatting.AQUA));
        StructureDesign d = plan.design();
        if (d != null) tip.add(Component.translatable("tcgshop.plan.tip_size", d.w, d.d, d.h - 1).withStyle(ChatFormatting.GRAY));
        if (plan.resident() != null) tip.add(Component.translatable("tcgshop.plan.tip_resident").withStyle(ChatFormatting.GRAY));
        if (!plan.available()) tip.add(Component.translatable("tcgshop.plan.err_create").withStyle(ChatFormatting.RED));
        tip.add(Component.translatable("tcgshop.plan.tip_use1").withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("tcgshop.plan.tip_use2").withStyle(ChatFormatting.GRAY));
        long price = ShopServer.priceOf(st, 1.0);
        if (price > 1) tip.add(Component.translatable("tcgshop.prefab.tip_price", PriceService.format(price)).withStyle(ChatFormatting.GOLD));
    }
}
