package dev.tcgshop.lategame.luxury;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4a) a facing decoration block of the luxury themes and the VIP lounge (models from tools/gen_peak_14_assets.py,
 * front = north before the blockstate's y rotation):
 * <ul>
 *   <li>WALL: the neon sign, a thin panel hung on the wall it is placed against;</li>
 *   <li>ROPE: a gold stanchion post with a velvet rope;</li>
 *   <li>ENTRANCE: a red-carpet runner framed by two gold posts (walk-through, only the posts block);</li>
 *   <li>SOFA: the VIP lounge's velvet sofa.</li>
 * </ul>
 */
public class LuxDecorBlock extends HorizontalDirectionalBlock {
    public enum Kind { WALL, ROPE, ENTRANCE, SOFA }

    private final Kind kind;
    private final VoxelShape[] shapes = new VoxelShape[4];
    private final VoxelShape[] collide = new VoxelShape[4];

    public LuxDecorBlock(Properties p, Kind kind) {
        super(p);
        this.kind = kind;
        registerDefaultState(getStateDefinition().any().setValue(FACING, Direction.NORTH));
        for (Direction d : Direction.Plane.HORIZONTAL) {
            shapes[d.get2DDataValue()] = rotate(shapeNorth(false), d);
            collide[d.get2DDataValue()] = rotate(shapeNorth(true), d);
        }
    }

    public Kind kind() {
        return kind;
    }

    private VoxelShape shapeNorth(boolean collision) {
        return switch (kind) {
            case WALL -> Block.box(0, 2, 14, 16, 14, 16);
            case ROPE -> Shapes.or(Block.box(6, 0, 6, 10, 15, 10), Block.box(0, 9, 7, 16, 12, 9));
            case ENTRANCE -> collision ? Shapes.or(Block.box(0, 0, 6, 2.5, 16, 10), Block.box(13.5, 0, 6, 16, 16, 10))
                    : Shapes.or(Block.box(0, 0, 0, 16, 1, 16), Block.box(0, 0, 6, 2.5, 16, 10), Block.box(13.5, 0, 6, 16, 16, 10));
            case SOFA -> Shapes.or(Block.box(0, 0, 1, 16, 8, 15), Block.box(0, 8, 11, 16, 16, 15));
        };
    }

    /** The north shape turned to face d (same rotation as the blockstate's y). */
    private static VoxelShape rotate(VoxelShape north, Direction d) {
        VoxelShape out = Shapes.empty();
        int turns = switch (d) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
        for (var b : north.toAabbs()) {
            double x0 = b.minX, z0 = b.minZ, x1 = b.maxX, z1 = b.maxZ;
            for (int i = 0; i < turns; i++) { // 90 degrees clockwise seen from above: (x, z) -> (1 - z, x)
                double nx0 = 1 - z1, nx1 = 1 - z0, nz0 = x0, nz1 = x1;
                x0 = nx0; x1 = nx1; z0 = nz0; z1 = nz1;
            }
            out = Shapes.or(out, Shapes.box(x0, b.minY, z0, x1, b.maxY, z1));
        }
        return out.optimize();
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return simpleCodec(p -> new LuxDecorBlock(p, kind));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        if (kind == Kind.WALL) {
            Direction face = ctx.getClickedFace();
            return defaultBlockState().setValue(FACING, face.getAxis().isHorizontal() ? face : ctx.getHorizontalDirection().getOpposite());
        }
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return shapes[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return kind == Kind.WALL ? Shapes.empty() : collide[state.getValue(FACING).get2DDataValue()];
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
