package dev.tcgshop.shop.sealed;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * 1.7.0: the one sealed product item ({kind, set} in {@link SealedProducts#DATA}). Right-click in the air opens it;
 * right-click on a block places its family's block (like a booster box), so it can be displayed or opened there.
 * Not a BlockItem: the block depends on the stack's kind.
 */
public class SealedProductItem extends Item {
    public SealedProductItem(Properties settings) {
        super(settings);
    }

    @Override
    public Component getName(ItemStack stack) {
        SealedKind k = SealedProducts.kind(stack);
        String set = SealedProducts.set(stack);
        if (k == null || set == null) return super.getName(stack);
        return Component.translatable("item.tcgshop.sealed_product.named", Component.translatable(k.langKey()),
                Component.translatableWithFallback("masterball.set." + set, set));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        SealedKind k = SealedProducts.kind(stack);
        if (k == null) return;
        if (k.packs > 0) tip.add(Component.translatable("tcgshop.sealed.tip.packs", k.packs).withStyle(ChatFormatting.GRAY));
        if (k.promo) tip.add(Component.translatable("tcgshop.sealed.tip.promo").withStyle(ChatFormatting.LIGHT_PURPLE));
        if (k == SealedKind.DECK) tip.add(Component.translatable("tcgshop.sealed.tip.deck", SealedProducts.DECK_CARDS).withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("tcgshop.sealed.tip.open").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand) {
        ItemStack st = user.getItemInHand(hand);
        // 2.1.1: a hot (stolen, still hunted / voided) product can't be opened: that would launder it into clean cards
        if (!world.isClientSide && user instanceof ServerPlayer sp && dev.tcgshop.entity.CollectorTheft.refuseHot(sp, st))
            return InteractionResultHolder.fail(st);
        if (!world.isClientSide && user instanceof ServerPlayer sp) SealedProducts.open(sp, st);
        return InteractionResultHolder.sidedSuccess(st, world.isClientSide);
    }

    /** Places the product's family block (server side; the client only swings). */
    @Override
    public InteractionResult useOn(UseOnContext uctx) {
        ItemStack stack = uctx.getItemInHand();
        SealedKind k = SealedProducts.kind(stack);
        if (k == null) return InteractionResult.PASS;
        SealedBlock block = SealedProducts.BLOCKS.get(k.family);
        BlockPlaceContext ctx = new BlockPlaceContext(uctx);
        if (block == null || !ctx.canPlace()) return InteractionResult.FAIL;
        Level world = ctx.getLevel();
        if (world.isClientSide) return InteractionResult.SUCCESS;
        // 2.1.1: nor placed (the placed block drops a clean product)
        if (ctx.getPlayer() instanceof ServerPlayer hp && dev.tcgshop.entity.CollectorTheft.refuseHot(hp, stack)) return InteractionResult.FAIL;
        BlockPos pos = ctx.getClickedPos();
        Player player = ctx.getPlayer();
        BlockState state = block.getStateForPlacement(ctx);
        if (state == null || !state.canSurvive(world, pos)
                || !world.isUnobstructed(state, pos, player == null ? CollisionContext.empty() : CollisionContext.of(player)))
            return InteractionResult.FAIL;
        if (!world.setBlock(pos, state, 11)) return InteractionResult.FAIL;
        block.setPlacedBy(world, pos, state, player, stack);
        SoundType sound = state.getSoundType();
        world.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1f) / 2f, sound.getPitch() * 0.8f);
        world.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(player, state));
        stack.consume(1, player);
        return InteractionResult.CONSUME;
    }
}
