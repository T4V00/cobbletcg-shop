package dev.tcgshop.lategame.life;

import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C6) a facing block of the lifestyle systems (models from tools/gen_life_14_assets.py, front = north before the
 * blockstate's y rotation):
 * <ul>
 *   <li>STOP: the Shuttle stop, a yellow post with a route sign and a small canopy. Placing it inside one of your
 *       shops makes it that shop's fast travel arrival point (FastTravel.onStopPlaced);</li>
 *   <li>TABLE: the High-roller table, green felt with a gold rail on a carved pedestal.</li>
 * </ul>
 * Using it with an empty hand explains what it does.
 */
public class LifeDecorBlock extends HorizontalDirectionalBlock {
    public enum Kind { STOP, TABLE }

    private final Kind kind;
    private final VoxelShape[] shapes = new VoxelShape[4];

    public LifeDecorBlock(Properties p, Kind kind) {
        super(p);
        this.kind = kind;
        registerDefaultState(getStateDefinition().any().setValue(FACING, Direction.NORTH));
        for (Direction d : Direction.Plane.HORIZONTAL) shapes[d.get2DDataValue()] = rotate(shapeNorth(), d);
    }

    private VoxelShape shapeNorth() {
        return switch (kind) {
            case STOP -> Shapes.or(Block.box(6, 0, 6, 10, 24, 10), Block.box(1, 14, 7, 15, 22, 9), Block.box(0, 0, 4, 16, 1, 12));
            case TABLE -> Shapes.or(Block.box(0, 12, 0, 16, 15, 16), Block.box(4, 0, 4, 12, 12, 12));
        };
    }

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
            for (int i = 0; i < turns; i++) {
                double nx0 = 1 - z1, nx1 = 1 - z0, nz0 = x0, nz1 = x1;
                x0 = nx0; x1 = nx1; z0 = nz0; z1 = nz1;
            }
            out = Shapes.or(out, Shapes.box(x0, b.minY, z0, x1, b.maxY, z1));
        }
        return out.optimize();
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return simpleCodec(p -> new LifeDecorBlock(p, kind));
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
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return shapes[state.getValue(FACING).get2DDataValue()];
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(world, pos, state, placer, stack);
        if (kind == Kind.STOP && world instanceof ServerLevel sw && placer instanceof ServerPlayer sp)
            dev.tcgshop.lategame.travel.FastTravel.onStopPlaced(sw, pos, sp);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        if (!world.isClientSide)
            player.displayClientMessage(Component.translatable(kind == Kind.STOP ? "tcgshop.travel.stop.use" : "tcgshop.highroller.table.use")
                    .withStyle(ChatFormatting.GOLD), true);
        return InteractionResult.sidedSuccess(world.isClientSide);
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
