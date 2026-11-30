package dev.tcgshop.lategame.hall;

import dev.tcgshop.shop.ShopZones;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C1) Customer's Hall, base block (front tile, cell 0 of its {@link HallShape}). FACING = the direction the hall
 * spreads forward (where the placing player looked). Placement needs the whole footprint (10x10x3, or 11x10x3 for the
 * 1.4.0 wide type) free and every floor tile inside one shop the player manages, which must still have room for another
 * hall (CustomersHall.problem, up to hallMaxPerShop); the other blocks become this type's {@link HallPieceBlock}s.
 * Breaking any block of the hall breaks all of it and the base drops the hall item (in creative nothing drops). A plain
 * right-click on any tile tells whether the hall is working for its shop.
 */
public class HallBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** 1.4.0 (H): this block's hall type (10x10 or 11x10). */
    public final HallShape shape;

    public HallBlock(Properties settings, HallShape shape) {
        super(settings);
        this.shape = shape;
        registerDefaultState(getStateDefinition().any().setValue(FACING, Direction.NORTH));
    }

    /** 1.4.0 (H): the piece block of this type. */
    public HallPieceBlock piece() {
        return HallBlocks.piece(shape);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection();
        if (CustomersHall.problem(ctx.getLevel(), shape, ctx.getClickedPos(), facing, ctx.getPlayer(), ctx) != null) return null;
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(world, pos, state, placer, stack);
        if (!(world instanceof ServerLevel sw)) return;
        Direction facing = state.getValue(FACING);
        HallPieceBlock pb = piece();
        for (int c = 1; c < shape.count(); c++) {
            BlockPos p = pos.offset(shape.cellOffset(c, facing));
            if (sw.getBlockState(p).canBeReplaced()) sw.setBlock(p, pb.state(facing, c), Block.UPDATE_ALL);
        }
        ShopZones.Zone z = ShopZones.get(sw).at(pos);
        if (z != null) {
            HallRegistry.get(sw).put(z.id, pos, facing, shape);
            dev.tcgshop.shop.ShopServer.syncZones(sw.getServer()); // the glasses' hall count and the size screen's minimum (batched at tick end)
            if (placer instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable("tcgshop.hall.placed", Math.round(dev.tcgshop.lategame.LateGameConfig.INSTANCE.hallArrivalBonus * 100) + "%",
                                CustomersHall.counted(sw, z), dev.tcgshop.lategame.LateGameConfig.INSTANCE.hallMaxPerShop)
                        .withStyle(ChatFormatting.GOLD), false);
                dev.tcgshop.TcgShop.LOGGER.info("[hall] {} placed a Customer's Hall ({}) in shop {} at {}", sp.getGameProfile().getName(), shape.key, z.id, pos.toShortString());
            }
        }
        sw.playSound(null, pos, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.BLOCKS, 0.6f, 1.1f);
    }

    @Override
    protected void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClientSide && !state.is(newState.getBlock())) {
            Direction facing = state.getValue(FACING);
            HallPieceBlock own = piece();
            for (int c = 1; c < shape.count(); c++) {
                BlockPos p = pos.offset(shape.cellOffset(c, facing));
                BlockState s = world.getBlockState(p);
                if (s.getBlock() == own && own.cell(s) == c && s.getValue(HallPieceBlock.FACING) == facing)
                    world.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            }
            if (world instanceof ServerLevel sw && HallRegistry.get(sw).removeAt(pos) != null)
                dev.tcgshop.shop.ShopServer.syncZones(sw.getServer()); // the glasses' hall count and the size screen's minimum (batched at tick end)
        }
        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        if (world instanceof ServerLevel sw && player instanceof ServerPlayer sp) CustomersHall.describe(sw, sp, pos);
        return InteractionResult.sidedSuccess(world.isClientSide);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return shape.shape(0);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter world, BlockPos pos) {
        return true;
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
