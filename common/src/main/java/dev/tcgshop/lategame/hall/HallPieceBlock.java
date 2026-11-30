package dev.tcgshop.lategame.hall;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C1) one block of a Customer's Hall other than its base: CELL is its {@link HallShape} cell, so each piece knows
 * where the base is and draws its own tile (generated model per cell). Breaking a piece breaks the whole hall (the base
 * drops the item); a piece whose base is gone turns into air. No item, no drops.
 * <p>1.4.0 (H): one piece block per hall type. The 10x10 piece keeps its 1.3 id and {@link #CELL} property (1-107);
 * the wide piece ({@link Wide}) has its own cell property (1-117). Block state properties are built in the Block
 * constructor, before any field of this class is set, so the property comes from the virtual {@link #cellProperty()}
 * (a static constant of each class) and the type from {@link #shape()}.
 */
public class HallPieceBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** The 10x10 hall's cell property (1.3, unchanged). */
    public static final IntegerProperty CELL = IntegerProperty.create("cell", 1, HallShape.NORMAL.count() - 1);

    public HallPieceBlock(Properties settings) {
        super(settings);
        registerDefaultState(getStateDefinition().any().setValue(FACING, Direction.NORTH).setValue(cellProperty(), 1));
    }

    /** This type's cell property (called from the Block constructor: must only return a static constant). */
    public IntegerProperty cellProperty() {
        return CELL;
    }

    /** This type's footprint. */
    public HallShape shape() {
        return HallShape.NORMAL;
    }

    /** 1.4.0 (H): the 11x10 hall's piece block ("customers_hall_wide_piece"). */
    public static class Wide extends HallPieceBlock {
        public static final IntegerProperty WIDE_CELL = IntegerProperty.create("cell", 1, HallShape.WIDE.count() - 1);

        public Wide(Properties settings) {
            super(settings);
        }

        @Override
        public IntegerProperty cellProperty() {
            return WIDE_CELL;
        }

        @Override
        public HallShape shape() {
            return HallShape.WIDE;
        }
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, cellProperty());
    }

    public BlockState state(Direction facing, int cell) {
        return defaultBlockState().setValue(FACING, facing).setValue(cellProperty(), cell);
    }

    public int cell(BlockState state) {
        return state.getValue(cellProperty());
    }

    /** Base position of a piece (state must be a state of a HallPieceBlock). */
    public static BlockPos basePos(BlockPos pos, BlockState state) {
        HallPieceBlock pb = (HallPieceBlock) state.getBlock();
        return pos.subtract(pb.shape().cellOffset(pb.cell(state), state.getValue(FACING)));
    }

    /** Is the base of this piece really there (same type, same facing)? */
    static boolean owned(BlockGetter world, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof HallPieceBlock pb)) return false;
        BlockState b = world.getBlockState(basePos(pos, state));
        return b.getBlock() instanceof HallBlock hb && hb.shape == pb.shape() && b.getValue(HallBlock.FACING) == state.getValue(FACING);
    }

    @Nullable
    private static BlockPos ownBase(BlockGetter world, BlockPos pos, BlockState state) {
        return owned(world, pos, state) ? basePos(pos, state) : null;
    }

    @Override
    public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        if (!world.isClientSide) {
            BlockPos base = ownBase(world, pos, state);
            if (base != null) {
                if (player.isCreative()) world.setBlock(base, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                else world.destroyBlock(base, true, player);
            }
        }
        return super.playerWillDestroy(world, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClientSide && !state.is(newState.getBlock())) {
            BlockPos base = ownBase(world, pos, state);
            if (base != null) world.destroyBlock(base, true); // removed without a player (commands, explosions...): the hall drops
        }
        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        if (!owned(world, pos, state)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, direction, neighborState, world, pos, neighborPos);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        if (world instanceof ServerLevel sw && player instanceof ServerPlayer sp) {
            BlockPos base = ownBase(world, pos, state);
            if (base != null) CustomersHall.describe(sw, sp, base);
        }
        return InteractionResult.sidedSuccess(world.isClientSide);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader world, BlockPos pos, BlockState state) {
        return new ItemStack(HallBlocks.item(shape()));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return shape().shape(cell(state));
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
