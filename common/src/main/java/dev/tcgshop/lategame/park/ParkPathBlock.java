package dev.tcgshop.lategame.park;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 1.3 (C7) park path: a paving block. Every path block inside a park counts toward that park's rating (ParkData
 * "paths", up to ParkConfig.pathTarget); placing / removing one updates the count (ParkRules.countPath).
 */
public class ParkPathBlock extends Block {
    public ParkPathBlock(Properties settings) {
        super(settings);
    }

    @Override
    protected void onPlace(BlockState state, Level world, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, world, pos, old, moved);
        if (world instanceof ServerLevel sw && !old.is(this)) ParkRules.countPath(sw, pos, 1);
    }

    @Override
    protected void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (world instanceof ServerLevel sw && !newState.is(this)) ParkRules.countPath(sw, pos, -1);
        super.onRemove(state, world, pos, newState, moved);
    }
}
