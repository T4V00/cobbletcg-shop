package dev.tcgshop.luxury;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 1.2 · One block of a big statue's footprint other than the base (one block type per tier, "statue_&lt;tier&gt;_piece").
 * CELL is the footprint cell (see {@link StatueTier#cellOffset}), so every piece knows where its base is. Each
 * piece draws its own slice of the statue (generated models) and has collision fitted to it. Breaking any piece
 * breaks the whole statue (the base drops the item); a piece whose base is gone removes itself. No item, no drops.
 */
public class StatuePieceBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** The cell range depends on the tier, but the property is needed inside Block's constructor: handed over here. */
    private static IntegerProperty pendingCell;

    public final StatueTier tier;
    private IntegerProperty cell;

    public static StatuePieceBlock create(StatueTier tier, Properties settings) {
        // IntegerProperty needs max > min: tiers with a single piece (bronze) get one unused, empty cell
        pendingCell = IntegerProperty.create("cell", 1, Math.max(2, tier.cellCount() - 1));
        try {
            return new StatuePieceBlock(tier, settings);
        } finally {
            pendingCell = null;
        }
    }

    private StatuePieceBlock(StatueTier tier, Properties settings) {
        super(settings);
        this.tier = tier;
        registerDefaultState(getStateDefinition().any().setValue(FACING, Direction.NORTH).setValue(cell, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        cell = pendingCell;
        builder.add(FACING, cell);
    }

    public IntegerProperty cellProperty() {
        return cell;
    }

    public int cell(BlockState state) {
        return state.getValue(cell);
    }

    /** This piece's state for that cell of a statue facing facing. */
    public BlockState state(Direction facing, int c) {
        return defaultBlockState().setValue(FACING, facing).setValue(cell, c);
    }

    /** Where the base of this piece's statue is. */
    public BlockPos basePos(BlockPos pos, BlockState state) {
        int c = cell(state);
        if (c >= tier.cellCount()) return pos; // padding cell (never placed)
        return pos.subtract(tier.cellOffset(c, state.getValue(FACING)));
    }

    /** Does the block at base really own this piece (same tier, a full-size statue, same facing)? */
    boolean ownedBy(BlockGetter world, BlockPos pos, BlockState state) {
        if (cell(state) >= tier.cellCount()) return false;
        BlockState bs = world.getBlockState(basePos(pos, state));
        return bs.getBlock() instanceof StatueBlock sb && sb.tier == tier && !StatueBlock.isLegacy(bs)
                && bs.getValue(StatueBlock.FACING) == state.getValue(FACING);
    }

    @Nullable
    private BlockPos ownBase(Level world, BlockPos pos, BlockState state) {
        return ownedBy(world, pos, state) ? basePos(pos, state) : null;
    }

    @Override
    public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        if (!world.isClientSide) {
            BlockPos base = ownBase(world, pos, state);
            // base in someone else's zone: not broken from here (StatueProtection already prevents it earlier; just in case)
            if (base != null && StatueProtection.canBuild(world, player, base)) {
                // breaking a piece = breaking the statue (in creative without dropping anything, like doors)
                if (player.isCreative()) world.setBlock(base, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                else world.destroyBlock(base, true, player);
            }
        }
        return super.playerWillDestroy(world, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        // removed without a player (commands, explosions...): break the base, which drops the statue
        if (!world.isClientSide && !state.is(newState.getBlock())) {
            BlockPos base = ownBase(world, pos, state);
            if (base != null) world.destroyBlock(base, true);
        }
        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor world,
                                     BlockPos pos, BlockPos neighborPos) {
        if (!ownedBy(world, pos, state)) return Blocks.AIR.defaultBlockState(); // orphaned
        return super.updateShape(state, direction, neighborState, world, pos, neighborPos);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader world, BlockPos pos, BlockState state) {
        return new ItemStack(LuxuryBlocks.item(tier));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return tier.cellShape(cell(state), state.getValue(FACING));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return tier.cellShape(cell(state), state.getValue(FACING));
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter world, BlockPos pos) {
        return true;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    /**
     * Structure blocks / schematics: the base turns like {@link StatueBlock#mirror} and this piece takes the cell that
     * sits at its mirrored position, so it still points at the base. The two biggest footprints are not exactly
     * mirror-symmetric: a piece with no twin cell keeps its number and becomes an orphan, which the base's repair
     * removes before it fills the missing cells (see {@link StatueBlock#repair}).
     */
    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        Direction f = state.getValue(FACING);
        Direction nf = mirror.getRotation(f).rotate(f);
        int c = cell(state);
        if (c < tier.cellCount()) {
            BlockPos o = tier.cellOffset(c, f);
            // LEFT_RIGHT flips z, FRONT_BACK flips x (like StructureTemplate.transform)
            BlockPos m = mirror == Mirror.FRONT_BACK ? new BlockPos(-o.getX(), o.getY(), o.getZ()) : new BlockPos(o.getX(), o.getY(), -o.getZ());
            int twin = tier.cellAt(m, nf);
            if (twin > 0) return state.setValue(FACING, nf).setValue(cell, twin);
        }
        return state.setValue(FACING, nf);
    }
}
