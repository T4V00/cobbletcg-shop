package dev.tcgshop.world.anchor;

import com.mojang.serialization.MapCodec;
import dev.tcgshop.world.VillageShops;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 1.9.0 (Phase 5): tcgshop:npc_shop_anchor, the one block entity a village card shop / TCG Tower / TCG Gym places during
 * world generation (in the sub-floor, under a static block). Invisible, no collision, no item, unbreakable, no loot.
 * Its block entity remembers the design and calls the kind's {@link AnchorHandler} every 40 ticks.
 */
public class StructureAnchorBlock extends BaseEntityBlock {
    public static final MapCodec<StructureAnchorBlock> CODEC = simpleCodec(StructureAnchorBlock::new);

    public StructureAnchorBlock(Properties settings) {
        super(settings);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) { return Shapes.empty(); }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) { return Shapes.empty(); }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter world, BlockPos pos) { return true; }

    @Override
    public ItemStack getCloneItemStack(LevelReader world, BlockPos pos, BlockState state) { return ItemStack.EMPTY; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new StructureAnchorBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState state, BlockEntityType<T> type) {
        return world.isClientSide ? null : createTickerHelper(type, VillageShops.ANCHOR_BE,
                (w, p, s, be) -> be.serverTick((ServerLevel) w, p));
    }
}
