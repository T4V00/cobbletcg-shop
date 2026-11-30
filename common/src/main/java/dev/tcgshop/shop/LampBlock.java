package dev.tcgshop.shop;

import com.mojang.serialization.MapCodec;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 1.4.0 (F7): a lamp of the Lighting collection ({@link LightingBlocks}). A plain facing block with a baked model (no block
 * entity, no ticking, no renderer): the ceiling ones hang from the block above (and drop when it goes), the wall ones
 * hang on the side of a block (back on the south side of the north-facing shape), the floor ones stand on anything.
 * The outline / collision never leaves its own block, even when a large lamp's model is bigger than one block.
 */
public class LampBlock extends HorizontalDirectionalBlock {
    /** Where it is fixed. */
    public enum Mount { CEILING, WALL, FLOOR }

    private final Mount mount;
    private final VoxelShape north;
    private final boolean walkThrough;
    private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);

    public LampBlock(Properties settings, Mount mount, VoxelShape north, boolean walkThrough) {
        super(settings);
        this.mount = mount;
        this.north = north;
        this.walkThrough = walkThrough;
        for (Direction d : Direction.Plane.HORIZONTAL) shapes.put(d, DecorPropBlock.rotate(north, d));
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return simpleCodec(p -> new LampBlock(p, mount, north, walkThrough));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }

    public Mount mount() { return mount; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return shapes.get(state.getValue(FACING));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return walkThrough ? Shapes.empty() : shapes.get(state.getValue(FACING));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState st;
        if (mount == Mount.WALL) {
            Direction face = ctx.getClickedFace();
            if (face.getAxis().isVertical()) face = ctx.getHorizontalDirection().getOpposite();
            st = defaultBlockState().setValue(FACING, face);
        } else {
            st = defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        }
        return st.canSurvive(ctx.getLevel(), ctx.getClickedPos()) ? st : null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        return switch (mount) {
            case CEILING -> Block.canSupportCenter(world, pos.above(), Direction.DOWN);
            case WALL -> {
                Direction f = state.getValue(FACING);
                BlockPos back = pos.relative(f.getOpposite());
                yield world.getBlockState(back).isFaceSturdy(world, back, f);
            }
            case FLOOR -> !world.getBlockState(pos.below()).isAir();
        };
    }

    /** The side its support is on. */
    private Direction support(BlockState state) {
        return switch (mount) {
            case CEILING -> Direction.UP;
            case WALL -> state.getValue(FACING).getOpposite();
            case FLOOR -> Direction.DOWN;
        };
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor world,
                                     BlockPos pos, BlockPos neighborPos) {
        if (direction == support(state) && !canSurvive(state, world, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, direction, neighborState, world, pos, neighborPos);
    }

    /**
     * The item of every Lighting piece: its size / kind, the Pokemon collection mark, a one-line description and how it
     * is fixed (the decoration value is added by the decor tooltip).
     */
    public static class LampItem extends BlockItem {
        private final String kind, mountKey;
        private final boolean pokemon;

        public LampItem(Block block, Item.Properties settings, String kind, String mountKey, boolean pokemon) {
            super(block, settings);
            this.kind = kind;
            this.mountKey = mountKey;
            this.pokemon = pokemon;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
            tooltip.add(Component.translatable("tcgshop.lighting.kind." + kind).withStyle(ChatFormatting.GOLD));
            if (pokemon) tooltip.add(Component.translatable("tcgshop.lighting.pokemon").withStyle(ChatFormatting.RED));
            tooltip.add(Component.translatable(getDescriptionId() + ".tip").withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("tcgshop.lighting.mount." + mountKey).withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
