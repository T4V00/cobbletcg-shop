package dev.tcgshop.lategame.halloffame;

import com.mojang.serialization.MapCodec;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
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
 * 1.3 (C4a item 18) Hall of Fame statue: a marble-and-gold plinth (block model) with a statue of its owner on top
 * (HofStatueRenderer: the owner's skin on a player model, in the chosen finish). Placing it is refused inside a shop
 * zone, while the placer already has a statue standing and for a statue bound to another player (HallOfFame). The owner right-clicks it to change the
 * finish (natural, gold, bronze, marble) and sneak-right-clicks to change the pose; anybody else reads whose it is.
 * Only the owner (or a creative player) can break it; it drops itself.
 */
public class HofStatueBlock extends BaseEntityBlock {
    public static final MapCodec<HofStatueBlock> CODEC = simpleCodec(HofStatueBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 12, 16), Block.box(4, 12, 4, 12, 30, 12));
    private static final VoxelShape OUTLINE = Shapes.or(Block.box(0, 0, 0, 16, 12, 16), Block.box(3, 12, 3, 13, 16, 13));

    public HofStatueBlock(Properties p) {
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
        if (ctx.getLevel() instanceof ServerLevel sw && ctx.getPlayer() instanceof ServerPlayer sp) {
            if (ShopZones.get(sw).at(ctx.getClickedPos()) != null) {
                sp.displayClientMessage(Component.translatable("tcgshop.hof.err.in_shop").withStyle(ChatFormatting.RED), true);
                return null;
            }
            if (!HallOfFame.mayPlace(sw.getServer(), sp.getUUID(), ctx.getItemInHand())) {
                sp.displayClientMessage(Component.translatable("tcgshop.hof.err.not_yours").withStyle(ChatFormatting.RED), true);
                return null;
            }
            if (HallOfFame.standing(sw.getServer(), sp.getUUID()) != null) {
                sp.displayClientMessage(Component.translatable("tcgshop.hof.err.one").withStyle(ChatFormatting.RED), true);
                return null;
            }
        }
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HofStatueBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return OUTLINE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (world instanceof ServerLevel sw && placer instanceof ServerPlayer sp && world.getBlockEntity(pos) instanceof HofStatueBlockEntity be) {
            be.owner = sp.getUUID();
            be.ownerName = sp.getGameProfile().getName();
            be.changed();
            HallOfFame.placed(sw, pos, sp.getUUID(), be.ownerName);
            Vec3 c = pos.getCenter();
            sw.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, c.x, c.y + 1.2, c.z, 40, 0.5, 0.8, 0.5, 0.3);
            sw.playSound(null, pos, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.BLOCKS, 1f, 1f);
            sp.displayClientMessage(Component.translatable("tcgshop.hof.placed", dev.tcgshop.lategame.PeakConfig.INSTANCE.hofRep).withStyle(ChatFormatting.GOLD), false);
        }
    }

    private static boolean owns(Player p, HofStatueBlockEntity be) {
        return be.owner == null || be.owner.equals(p.getUUID());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(world.getBlockEntity(pos) instanceof HofStatueBlockEntity be)) return InteractionResult.PASS;
        if (!(world instanceof ServerLevel sw) || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (!owns(sp, be)) {
            sp.displayClientMessage(Component.translatable("tcgshop.hof.of", be.ownerName).withStyle(ChatFormatting.GOLD), true);
            return InteractionResult.CONSUME;
        }
        if (sp.isShiftKeyDown()) {
            be.pose = (be.pose + 1) % HofStatueBlockEntity.POSES;
            sp.displayClientMessage(Component.translatable("tcgshop.hof.pose." + be.pose).withStyle(ChatFormatting.GOLD), true);
        } else {
            be.finish = (be.finish + 1) % HofStatueBlockEntity.FINISHES;
            sp.displayClientMessage(Component.translatable("tcgshop.hof.finish." + be.finish).withStyle(ChatFormatting.GOLD), true);
        }
        be.changed();
        sw.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1f, 1.1f);
        return InteractionResult.CONSUME;
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter world, BlockPos pos) {
        if (!player.isCreative() && world.getBlockEntity(pos) instanceof HofStatueBlockEntity be && !owns(player, be)) return 0;
        return super.getDestroyProgress(state, player, world, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && world instanceof ServerLevel sw) HallOfFame.removed(sw, pos);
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
