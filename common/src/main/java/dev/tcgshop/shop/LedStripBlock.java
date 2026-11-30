package dev.tcgshop.shop;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 1.4.0 (F7): the connecting LED strip of the Lighting collection. A 1-pixel strip lying on the floor or on top of a
 * shelf / counter that joins the strips next to it (north / east / south / west, like a fence, with a multipart baked
 * model: no block entity, no renderer). Walk-through.
 */
public class LedStripBlock extends Block {
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH, EAST = BlockStateProperties.EAST,
            SOUTH = BlockStateProperties.SOUTH, WEST = BlockStateProperties.WEST;
    private static final VoxelShape[] SHAPES = new VoxelShape[16];

    static {
        VoxelShape center = Block.box(6, 0, 6, 10, 1, 10);
        VoxelShape n = Block.box(6.5, 0, 0, 9.5, 1, 6), s = Block.box(6.5, 0, 10, 9.5, 1, 16);
        VoxelShape e = Block.box(10, 0, 6.5, 16, 1, 9.5), w = Block.box(0, 0, 6.5, 6, 1, 9.5);
        for (int i = 0; i < 16; i++) {
            VoxelShape sh = center;
            if ((i & 1) != 0) sh = Shapes.or(sh, n);
            if ((i & 2) != 0) sh = Shapes.or(sh, e);
            if ((i & 4) != 0) sh = Shapes.or(sh, s);
            if ((i & 8) != 0) sh = Shapes.or(sh, w);
            SHAPES[i] = sh.optimize();
        }
    }

    public LedStripBlock(Properties settings) {
        super(settings);
        registerDefaultState(stateDefinition.any().setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false).setValue(WEST, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() { return simpleCodec(LedStripBlock::new); }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(NORTH, EAST, SOUTH, WEST); }

    private static BooleanProperty side(Direction d) {
        return switch (d) {
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            default -> NORTH;
        };
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        int i = (state.getValue(NORTH) ? 1 : 0) | (state.getValue(EAST) ? 2 : 0) | (state.getValue(SOUTH) ? 4 : 0) | (state.getValue(WEST) ? 8 : 0);
        return SHAPES[i];
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState st = defaultBlockState();
        if (!st.canSurvive(ctx.getLevel(), ctx.getClickedPos())) return null;
        for (Direction d : Direction.Plane.HORIZONTAL)
            st = st.setValue(side(d), ctx.getLevel().getBlockState(ctx.getClickedPos().relative(d)).getBlock() instanceof LedStripBlock);
        return st;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        return !world.getBlockState(pos.below()).isAir();
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor world,
                                     BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.DOWN) return canSurvive(state, world, pos) ? state : Blocks.AIR.defaultBlockState();
        if (direction.getAxis().isHorizontal()) return state.setValue(side(direction), neighborState.getBlock() instanceof LedStripBlock);
        return state;
    }
}
