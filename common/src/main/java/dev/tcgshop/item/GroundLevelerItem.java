package dev.tcgshop.item;

import dev.tcgshop.world.leveler.GroundLeveler;
import dev.tcgshop.world.leveler.LevelerRules;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * 2.4.0: the Ground Leveler (world.leveler.GroundLeveler). Use on the ground = preview, use again inside the outline = level
 * it; sneak + use = next size. Exactly 2 uses: the spent ones are kept in the DAMAGE component WITHOUT a max damage (like the
 * wall freshener's charges), so it is not "damageable" and no crafting grid, grindstone, anvil, Mending or Unbreaking can
 * repair it or stretch it.
 */
public class GroundLevelerItem extends Item {
    public static final int USES = 2;
    private static final String SIZE = "leveler_size";

    public GroundLevelerItem(Properties settings) {
        super(settings);
    }

    public static int usesLeft(ItemStack st) {
        Integer d = st.get(DataComponents.DAMAGE);
        return Math.max(0, Math.min(USES, USES - (d == null ? 0 : d)));
    }

    /** Sets the uses left; at 0 the tool is used up. */
    public static void setUses(ItemStack st, int left) {
        if (left <= 0) st.shrink(1);
        else if (left >= USES) st.remove(DataComponents.DAMAGE);
        else st.set(DataComponents.DAMAGE, USES - left);
    }

    public static int size(ItemStack st) {
        CustomData d = st.get(DataComponents.CUSTOM_DATA);
        int s = d == null || !d.contains(SIZE) ? 0 : d.copyTag().getInt(SIZE);
        for (int v : LevelerRules.SIZES) if (v == s) return s;
        return LevelerRules.SIZES[0];
    }

    public static void setSize(ItemStack st, int size) {
        CustomData.update(DataComponents.CUSTOM_DATA, st, t -> t.putInt(SIZE, size));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getPlayer() == null) return InteractionResult.PASS; // no dispensers or machines
        if (ctx.getPlayer() instanceof ServerPlayer sp) {
            if (sp.isSecondaryUseActive()) GroundLeveler.cycleSize(sp, ctx.getItemInHand());
            else GroundLeveler.click(sp, ctx.getItemInHand(), ctx.getClickedPos());
        }
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        if (!player.isSecondaryUseActive()) return InteractionResultHolder.pass(st);
        if (player instanceof ServerPlayer sp) GroundLeveler.cycleSize(sp, st);
        return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
    }

    @Override public boolean isEnchantable(ItemStack stack) { return false; }
    @Override public boolean isValidRepairItem(ItemStack stack, ItemStack with) { return false; }
    @Override public boolean isBarVisible(ItemStack stack) { return usesLeft(stack) < USES; }
    @Override public int getBarWidth(ItemStack stack) { return Math.round(13f * usesLeft(stack) / USES); }
    @Override public int getBarColor(ItemStack stack) { return 0xE8B730; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        int s = size(stack);
        tooltip.add(Component.translatable("item.tcgshop.ground_leveler.tip1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.tcgshop.ground_leveler.uses", usesLeft(stack), USES).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("item.tcgshop.ground_leveler.size", s, s).withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("item.tcgshop.ground_leveler.tip2").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.tcgshop.ground_leveler.tip3").withStyle(ChatFormatting.DARK_GRAY));
    }
}
