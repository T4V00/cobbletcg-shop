package dev.tcgshop.world.tower;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 1.9.0 (Phase 5): the TCG Tower's gate bars: a see-through, unbreakable full block (strength -1, blast proof) that
 * seals windows and stairwells so floors can only be reached by the lift. Breaking is also vetoed inside the tower's
 * protected box (NpcShopProtection) and by the explosion / piston mixins (ProtectedBoxes kind TOWER).
 */
public class TowerGateBlock extends Block {
    public TowerGateBlock(Properties settings) {
        super(settings);
    }

    @Override
    protected boolean skipRendering(BlockState state, BlockState adjacent, Direction side) {
        return adjacent.is(this) || super.skipRendering(state, adjacent, side);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0f;
    }
}
