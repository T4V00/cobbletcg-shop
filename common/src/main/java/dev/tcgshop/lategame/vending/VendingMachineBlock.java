package dev.tcgshop.lategame.vending;

import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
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
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C2 item 3) the village card vending machine: two blocks tall (HALF), FACING = where its front looks (towards the
 * placing player), LOOKS = its looks level 0-4 (steel, painted, neon, chrome-gold, holo; set by VendingMachines from the
 * record). The record (stock, earnings, upgrades) is in {@link VendingRegistry}, found by the lower block's position.
 * Only its owner (or a creative player) can break it; breaking it in survival gives the linked item back with its stock
 * kept. Interactions: see {@link VendingMachines}.
 */
public class VendingMachineBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final IntegerProperty LOOKS = IntegerProperty.create("looks", 0, VendingMachines.LEVELS - 1);
    private static final VoxelShape LOWER = Shapes.or(Block.box(1, 0, 1, 15, 16, 15));
    private static final VoxelShape UPPER = Block.box(1, 0, 1, 15, 15, 15);

    public VendingMachineBlock(Properties settings) {
        super(settings);
        registerDefaultState(getStateDefinition().any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER).setValue(LOOKS, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF, LOOKS);
    }

    static BlockPos lowerPos(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        Level w = ctx.getLevel();
        if (pos.getY() >= w.getMaxBuildHeight() - 1 || !w.getBlockState(pos.above()).canBeReplaced(ctx)) return null;
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        world.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        if (!(world instanceof ServerLevel sw) || !(placer instanceof ServerPlayer sp)) return;
        VendingRegistry reg = VendingRegistry.get(sw.getServer());
        UUID id = VendingMachineItem.machineId(stack);
        VendingRegistry.Machine m = id == null ? null : reg.byId(id);
        if (m == null) { // an unlinked item (creative): a new machine for the placer
            m = VendingMachines.newMachine(sp);
            reg.add(m);
        }
        m.owner = sp.getUUID();
        m.ownerName = sp.getGameProfile().getName();
        reg.place(m, VendingMachines.dimOf(sw), pos);
        if (m.looks != state.getValue(LOOKS)) VendingMachines.syncLooks(sw.getServer(), m);
        sp.displayClientMessage(Component.translatable("tcgshop.vending.placed").withStyle(ChatFormatting.GOLD), false);
        sw.playSound(null, pos, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.4f, 1.6f);
        dev.tcgshop.lategame.empire.Empire.send(sp); // the client's copy of its machines (break progress, Empire app)
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        DoubleBlockHalf half = state.getValue(HALF);
        if (dir.getAxis() == Direction.Axis.Y && (half == DoubleBlockHalf.LOWER) == (dir == Direction.UP)) {
            boolean ok = neighbor.is(this) && neighbor.getValue(HALF) != half;
            if (!ok) return Blocks.AIR.defaultBlockState();
            if (neighbor.getValue(LOOKS) != state.getValue(LOOKS) || neighbor.getValue(FACING) != state.getValue(FACING))
                return state.setValue(LOOKS, neighbor.getValue(LOOKS)).setValue(FACING, neighbor.getValue(FACING));
        }
        return super.updateShape(state, dir, neighbor, world, pos, neighborPos);
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        if (state.getValue(HALF) == DoubleBlockHalf.LOWER) return true;
        BlockState below = world.getBlockState(pos.below());
        return below.is(this) && below.getValue(HALF) == DoubleBlockHalf.LOWER;
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter world, BlockPos pos) {
        if (player.isCreative() || isOwner(player, world, lowerPos(pos, state))) return super.getDestroyProgress(state, player, world, pos);
        return 0;
    }

    /**
     * Client copy of the player's placed machines ("dim|pos.asLong()" keys), from the Empire hub sync (EmpireClient.accept),
     * or null when unknown (no sync yet, vending not unlocked): then the client shows normal progress and the server decides.
     */
    @Nullable private static volatile java.util.Set<String> clientOwned;

    public static void setClientOwned(@Nullable java.util.Set<String> keys) {
        clientOwned = keys;
    }

    private static boolean isOwner(Player player, BlockGetter world, BlockPos lower) {
        if (!(world instanceof ServerLevel sw)) {
            java.util.Set<String> own = clientOwned;
            return own == null || !(world instanceof Level w) || own.contains(VendingRegistry.key(VendingMachines.dimOf(w), lower));
        }
        VendingRegistry.Machine m = VendingRegistry.get(sw.getServer()).at(VendingMachines.dimOf(sw), lower);
        return m == null || player.getUUID().equals(m.owner);
    }

    @Override
    public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        BlockPos lower = lowerPos(pos, state);
        if (world instanceof ServerLevel sw) {
            VendingRegistry.Machine m = VendingRegistry.get(sw.getServer()).at(VendingMachines.dimOf(sw), lower);
            if (m != null && !player.isCreative()) Block.popResource(world, lower, VendingMachineItem.linked(m.id));
            if (state.getValue(HALF) == DoubleBlockHalf.UPPER) { // break the lower half without drops
                BlockState ls = world.getBlockState(lower);
                if (ls.is(this)) world.setBlock(lower, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
        return super.playerWillDestroy(world, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClientSide && !state.is(newState.getBlock()) && state.getValue(HALF) == DoubleBlockHalf.LOWER && world instanceof ServerLevel sw)
            VendingRegistry.get(sw.getServer()).unplace(VendingMachines.dimOf(sw), pos);
        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (VendingMachines.keyOf(stack) == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(world instanceof ServerLevel sw) || !(player instanceof ServerPlayer sp)) return ItemInteractionResult.SUCCESS;
        VendingRegistry.Machine m = VendingRegistry.get(sw.getServer()).at(VendingMachines.dimOf(sw), lowerPos(pos, state));
        if (m == null || !sp.getUUID().equals(m.owner)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        VendingMachines.load(sp, m, stack);
        return ItemInteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(world instanceof ServerLevel sw) || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        VendingRegistry.Machine m = VendingRegistry.get(sw.getServer()).at(VendingMachines.dimOf(sw), lowerPos(pos, state));
        if (m == null) {
            sp.displayClientMessage(Component.translatable("tcgshop.vending.unlinked").withStyle(ChatFormatting.GRAY), true);
            return InteractionResult.CONSUME;
        }
        if (sp.getUUID().equals(m.owner)) VendingMachines.ownerUse(sp, m);
        else VendingMachines.customerUse(sp, m);
        return InteractionResult.CONSUME;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? LOWER : UPPER;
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
