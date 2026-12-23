package dev.tcgshop.world.tower;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 1.9.0 (Phase 5): the TCG Tower's lift pad. floor = the floor it stands on (0 = lobby). Stepping on it takes a player
 * up to the next floor's arrival spot once the floor it stands on is cleared (the lobby's is always open); sneaking
 * onto it takes them one floor down. Unbreakable, placed by world generation only. Right-click tells the rule.
 */
public class TowerLiftBlock extends Block {
    public static final IntegerProperty FLOOR = IntegerProperty.create("floor", 0, 5);

    public TowerLiftBlock(Properties settings) {
        super(settings);
        registerDefaultState(getStateDefinition().any().setValue(FLOOR, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FLOOR);
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (!level.isClientSide && entity instanceof ServerPlayer sp && !sp.isSpectator())
            Towers.onLift(sp, pos, state.getValue(FLOOR), sp.isShiftKeyDown(), false);
        super.stepOn(level, pos, state, entity);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer sp) Towers.onLift(sp, pos, state.getValue(FLOOR), sp.isShiftKeyDown(), true);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource r) {
        if (r.nextInt(4) == 0)
            level.addParticle(ParticleTypes.END_ROD, pos.getX() + 0.2 + r.nextDouble() * 0.6, pos.getY() + 1.05, pos.getZ() + 0.2 + r.nextDouble() * 0.6, 0, 0.03, 0);
    }
}
