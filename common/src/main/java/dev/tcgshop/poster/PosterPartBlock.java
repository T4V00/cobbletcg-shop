package dev.tcgshop.poster;

import dev.tcgshop.shop.TcgBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 2.0.0: an extra cell of a big poster. No item, no loot, invisible (the master's renderer draws the whole poster), no
 * collision, a thin wall shape so it can be clicked and broken. {@code PX}/{@code PY} = its offset from the master (to
 * the viewer's right / up). Using it uses the master; breaking it breaks the whole poster (one poster item drops).
 */
public class PosterPartBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty PX = IntegerProperty.create("px", 0, 2);
    public static final IntegerProperty PY = IntegerProperty.create("py", 0, 2);

    private static final VoxelShape NORTH = Block.box(0, 0, 15, 16, 16, 16), SOUTH = Block.box(0, 0, 0, 16, 16, 1),
            EAST = Block.box(0, 0, 0, 1, 16, 16), WEST = Block.box(15, 0, 0, 16, 16, 16);

    public PosterPartBlock(Properties p) {
        super(p);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(PX, 0).setValue(PY, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, PX, PY);
    }

    /** The master of a part at {@code pos}. */
    public static BlockPos master(BlockPos pos, BlockState state) {
        Direction right = PosterServer.right(state.getValue(FACING));
        return pos.relative(right, -state.getValue(PX)).below(state.getValue(PY));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> SOUTH;
            case EAST -> EAST;
            case WEST -> WEST;
            default -> NORTH;
        };
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos m = master(pos, state);
        if (!level.getBlockState(m).is(TcgBlocks.POSTER)) return InteractionResult.PASS;
        if (!level.isClientSide) PosterServer.use(level, m, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        // creative: the whole poster goes without a drop (survival drops it in onRemove)
        if (!level.isClientSide && player.isCreative()) {
            BlockPos m = master(pos, state);
            if (level.getBlockState(m).is(TcgBlocks.POSTER) && PosterServer.covers(level, m, pos, state)) level.removeBlock(m, false);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!level.isClientSide && !newState.is(this) && !PosterServer.quiet) {
            BlockPos m = master(pos, state);
            if (level.getBlockState(m).is(TcgBlocks.POSTER) && PosterServer.covers(level, m, pos, state)) level.destroyBlock(m, true);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(TcgBlocks.POSTER_ITEM);
    }
}
