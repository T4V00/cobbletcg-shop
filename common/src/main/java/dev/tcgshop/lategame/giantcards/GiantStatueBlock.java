package dev.tcgshop.lategame.giantcards;

import com.mojang.serialization.MapCodec;
import dev.masterball.api.card.CardInfo;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4a item 40) giant card statue pedestal: its owner (who placed it) right-clicks it with a graded slab to mount
 * it (shown several blocks tall above it by GiantStatueRenderer) and with an empty hand to take it back. Anybody else
 * reads what is on it. Only the owner (or a creative player) can break it; the slab then drops. Reputation:
 * GiantCards.repBonus.
 */
public class GiantStatueBlock extends BaseEntityBlock {
    public static final MapCodec<GiantStatueBlock> CODEC = simpleCodec(GiantStatueBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 6, 16), Block.box(2, 6, 2, 14, 12, 14), Block.box(6, 12, 6, 10, 16, 10));

    public GiantStatueBlock(Properties p) {
        super(p);
        registerDefaultState(getStateDefinition().any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new GiantStatueBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (world instanceof ServerLevel && placer instanceof ServerPlayer sp && world.getBlockEntity(pos) instanceof GiantStatueBlockEntity be) {
            be.owner = sp.getUUID();
            be.ownerName = sp.getGameProfile().getName();
            be.changed();
            sp.displayClientMessage(Component.translatable("tcgshop.giant.placed").withStyle(ChatFormatting.GOLD), false);
        }
    }

    private static boolean owns(Player p, GiantStatueBlockEntity be) {
        return be.owner == null || be.owner.equals(p.getUUID());
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!CardInfo.isCard(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(world.getBlockEntity(pos) instanceof GiantStatueBlockEntity be)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(world instanceof ServerLevel sw) || !(player instanceof ServerPlayer sp)) return ItemInteractionResult.SUCCESS;
        if (!owns(sp, be)) {
            sp.displayClientMessage(Component.translatable("tcgshop.giant.not_owner", be.ownerName).withStyle(ChatFormatting.RED), true);
            return ItemInteractionResult.CONSUME;
        }
        if (!Grading.isGraded(stack)) {
            sp.displayClientMessage(Component.translatable("tcgshop.giant.only_graded").withStyle(ChatFormatting.RED), true);
            return ItemInteractionResult.CONSUME;
        }
        if (!be.slab.isEmpty()) {
            sp.displayClientMessage(Component.translatable("tcgshop.giant.full").withStyle(ChatFormatting.YELLOW), true);
            return ItemInteractionResult.CONSUME;
        }
        be.slab = stack.split(1);
        be.changed();
        sw.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1f, 0.8f);
        sw.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7f, 1.4f);
        Vec3 c = pos.getCenter();
        sw.sendParticles(ParticleTypes.END_ROD, c.x, c.y + 1.5, c.z, 30, 0.5, 1.2, 0.5, 0.03);
        sp.displayClientMessage(Component.translatable("tcgshop.giant.mounted", be.slab.getHoverName(), Grading.format(Grading.grade(be.slab)),
                PriceService.format(PriceService.priceCd(be.slab))).withStyle(ChatFormatting.GOLD), true);
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(world.getBlockEntity(pos) instanceof GiantStatueBlockEntity be)) return InteractionResult.PASS;
        if (!(world instanceof ServerLevel sw) || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (!owns(sp, be)) {
            if (be.slab.isEmpty()) sp.displayClientMessage(Component.translatable("tcgshop.giant.of_empty", be.ownerName).withStyle(ChatFormatting.GOLD), true);
            else sp.displayClientMessage(Component.translatable("tcgshop.giant.of", be.ownerName, be.slab.getHoverName(),
                    Grading.format(Grading.grade(be.slab))).withStyle(ChatFormatting.GOLD), true);
            return InteractionResult.CONSUME;
        }
        if (be.slab.isEmpty()) {
            sp.displayClientMessage(Component.translatable("tcgshop.giant.hint").withStyle(ChatFormatting.GRAY), true);
            return InteractionResult.CONSUME;
        }
        ItemStack out = be.slab;
        be.slab = ItemStack.EMPTY;
        be.changed();
        sp.getInventory().placeItemBackInInventory(out);
        sw.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 1f, 1f);
        return InteractionResult.CONSUME;
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter world, BlockPos pos) {
        if (!player.isCreative() && world.getBlockEntity(pos) instanceof GiantStatueBlockEntity be && !owns(player, be)) return 0;
        return super.getDestroyProgress(state, player, world, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            if (world.getBlockEntity(pos) instanceof GiantStatueBlockEntity be && !be.slab.isEmpty())
                Containers.dropItemStack(world, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, be.slab.copy());
            if (world instanceof ServerLevel sw) GiantCards.remove(sw, pos);
        }
        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
