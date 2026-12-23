package dev.tcgshop.shop.sealed;

import com.mojang.serialization.MapCodec;
import dev.tcgshop.shop.ShopZones;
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
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 1.7.0: a placed sealed product (one block per model family). The block entity keeps {kind, set}; the model is drawn
 * by the block entity renderer, tinted with the set's colour. Right-click opens it (shop managers only inside a shop).
 * 1.7.0: any removal (survival break, water/lava, explosion, /setblock, machines) gives the product back exactly once,
 * from {@link #onRemove}; opening it or a creative break flag the block entity first so nothing drops.
 */
public class SealedBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public final SealedKind.Family family;
    private final VoxelShape shapeNs, shapeEw;

    public SealedBlock(SealedKind.Family family, Properties settings) {
        super(settings);
        this.family = family;
        double[] b = bounds(family);
        this.shapeNs = Block.box(b[0], b[1], b[2], b[3], b[4], b[5]);
        this.shapeEw = Block.box(b[2], b[1], b[0], b[5], b[4], b[3]);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    /**
     * Outer bounds of the family's model in pixels (x0, y0, z0, x1, y1, z1), facing north; must match
     * tools/gen_sealed_17_assets.py. Symmetric in x and z around the centre so the east/west shape is a swap.
     */
    public static double[] bounds(SealedKind.Family f) {
        return switch (f) {
            case ETB -> new double[]{2.5, 0, 3.5, 13.5, 8, 12.5};
            case BUNDLE -> new double[]{3.5, 0, 4.5, 12.5, 6, 11.5};
            case TIN -> new double[]{3.5, 0, 4.5, 12.5, 10, 11.5};
            case MINI_TIN -> new double[]{5, 0, 6, 11, 2.5, 10};
            case BLISTER -> new double[]{4, 0, 6, 12, 13, 10};
            case COLLECTION -> new double[]{2, 0, 4, 14, 9, 12};
            case UPC -> new double[]{1, 0, 2, 15, 10.5, 14};
            case DECK_BOX -> new double[]{5, 0, 6, 11, 8, 10};
        };
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(s -> new SealedBlock(family, s));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? shapeNs : shapeEw;
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SealedBlockEntity(pos, state);
    }

    /** Right-click: opens the product into the player's inventory and removes the block. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        if (world instanceof ServerLevel sw && player instanceof ServerPlayer sp && world.getBlockEntity(pos) instanceof SealedBlockEntity be) {
            ShopZones.Zone z = ShopZones.get(sw).at(pos);
            if (z != null && !z.canManage(player.getUUID())) {
                player.displayClientMessage(Component.translatable("tcgshop.box.not_yours").withStyle(ChatFormatting.RED), true);
                return InteractionResult.FAIL;
            }
            SealedKind kind = SealedKind.byKey(be.kind);
            if (kind == null || be.set.isEmpty()) return InteractionResult.FAIL;
            if (SealedProducts.openFor(sp, kind, be.set)) {
                be.noDrop = true; // 1.7.0: opened, the product is gone
                world.removeBlock(pos, false);
            }
        }
        return InteractionResult.sidedSuccess(world.isClientSide);
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (world.getBlockEntity(pos) instanceof SealedBlockEntity be) {
            SealedKind k = SealedProducts.kind(stack);
            String set = SealedProducts.set(stack);
            be.kind = k == null ? SealedKind.ETB.key : k.key;
            be.set = set == null ? "mew151" : set;
            be.setChanged();
            world.sendBlockUpdated(pos, state, state, 3);
        }
    }

    /** 1.7.0: a creative break gives nothing; a survival break drops from {@link #onRemove} like every other removal. */
    @Override
    public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        if (!world.isClientSide && player.isCreative() && world.getBlockEntity(pos) instanceof SealedBlockEntity be) be.noDrop = true;
        return super.playerWillDestroy(world, pos, state, player);
    }

    /**
     * 1.7.0: the block was replaced by another block (any cause): drops the product once, unless the block entity was
     * flagged (opened / creative). The block entity is still there: super removes it.
     */
    @Override
    protected void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClientSide && !state.is(newState.getBlock()) && world.getBlockEntity(pos) instanceof SealedBlockEntity be && !be.noDrop) {
            be.noDrop = true;
            ItemStack drop = be.stack();
            if (!drop.isEmpty()) popResource(world, pos, drop);
        }
        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader world, BlockPos pos, BlockState state) {
        if (world.getBlockEntity(pos) instanceof SealedBlockEntity be) {
            ItemStack st = be.stack();
            if (!st.isEmpty()) return st;
        }
        return new ItemStack(SealedProducts.ITEM);
    }
}
