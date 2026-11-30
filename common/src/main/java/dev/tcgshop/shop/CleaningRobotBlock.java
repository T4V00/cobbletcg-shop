package dev.tcgshop.shop;

import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 1.3.5 (F2): the Cleaning Robot block (model and textures: tools/gen_robot_assets.py). The block itself only holds the
 * robot's saved state ({@link RobotEntity}: placer, next run as a wall-clock timestamp, messes cleaned) and shows it
 * (WORKING lights it up while it cleans; a click tells its status). All the logic (timer, one per shop, the 3-second
 * clean-up) lives in {@link CleaningRobot}, driven by the server tick so it never depends on block-entity ticking.
 */
public class CleaningRobotBlock extends BaseEntityBlock {
    public static final MapCodec<CleaningRobotBlock> CODEC = simpleCodec(CleaningRobotBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WORKING = BooleanProperty.create("working");

    private static final VoxelShape SHAPE = Shapes.or(Block.box(2, 0, 2, 14, 4, 14), Block.box(3, 4, 3, 13, 12, 13), Block.box(4, 12, 4, 12, 16, 12));

    public CleaningRobotBlock(Properties settings) {
        super(settings);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(WORKING, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, WORKING); }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) { return SHAPE; }

    /** Faces the player who places it. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new RobotEntity(pos, state); }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @org.jetbrains.annotations.Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(world, pos, state, placer, stack);
        if (world instanceof ServerLevel w && w.getBlockEntity(pos) instanceof RobotEntity be) CleaningRobot.placed(w, be, placer);
    }

    /** A click (empty hand or any item that does nothing here): its status, for anyone. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        if (world.isClientSide) return InteractionResult.SUCCESS;
        if (world.getBlockEntity(pos) instanceof RobotEntity be && player instanceof ServerPlayer sp) CleaningRobot.status(sp, be);
        return InteractionResult.SUCCESS;
    }

    // ------------------------------------------------------------------ block entity

    /** What the robot remembers (saved) plus what the client was last told (countdown display). */
    public static class RobotEntity extends BlockEntity {
        /** Who placed it (it only works in a shop this player owns or is a partner of). */
        @org.jetbrains.annotations.Nullable UUID owner;
        String ownerName = "";
        /** Wall-clock time (System.currentTimeMillis) of the next cleaning; 0 = not scheduled yet. */
        long nextRun;
        /** Wall-clock time it was placed (the oldest robot of a shop is the one that works). */
        long placedAt;
        /** Messes cleaned by this robot (curiosity; saved). */
        int cleaned;

        // ---- server only, not saved: the running 3-second job and the last state sent to clients
        transient CleaningRobot.Job job;
        transient int sentState = -1;
        transient long lastStep;

        // ---- client only: the countdown as last received
        long clientLeftMs;
        long clientAt;
        int clientState;

        public RobotEntity(BlockPos pos, BlockState state) { super(CleaningRobot.BE, pos, state); }

        public int cleaned() { return cleaned; }

        /** Client: milliseconds left before the next cleaning, counted down locally since the last update. */
        public long clientLeft() { return Math.max(0, clientLeftMs - (System.currentTimeMillis() - clientAt)); }

        /** Client: CleaningRobot.STATE_* as last received. */
        public int clientState() { return clientState; }

        @Override
        public void setLevel(Level level) {
            super.setLevel(level);
            CleaningRobot.track(this, level.isClientSide);
        }

        @Override
        public void setRemoved() {
            super.setRemoved();
            if (level != null) CleaningRobot.untrack(this, level.isClientSide);
        }

        @Override
        public void clearRemoved() {
            super.clearRemoved();
            if (level != null) CleaningRobot.track(this, level.isClientSide);
        }

        @Override
        protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
            super.saveAdditional(nbt, lookup);
            if (owner != null) nbt.putUUID("Owner", owner);
            nbt.putString("OwnerName", ownerName);
            nbt.putLong("NextRun", nextRun);
            nbt.putLong("PlacedAt", placedAt);
            nbt.putInt("Cleaned", cleaned);
        }

        @Override
        protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
            super.loadAdditional(nbt, lookup);
            if (nbt.contains("Left")) { // client update (getUpdateTag): the countdown, never saved
                clientLeftMs = Math.max(0, nbt.getLong("Left"));
                clientAt = System.currentTimeMillis();
                clientState = nbt.getInt("State");
                cleaned = nbt.getInt("Cleaned");
                ownerName = nbt.getString("OwnerName");
                return;
            }
            owner = nbt.hasUUID("Owner") ? nbt.getUUID("Owner") : null;
            ownerName = nbt.getString("OwnerName");
            nextRun = nbt.getLong("NextRun");
            placedAt = nbt.getLong("PlacedAt");
            cleaned = Math.max(0, nbt.getInt("Cleaned"));
        }

        /** What clients get: the time left (not the timestamp: their clock may differ) and the state. */
        @Override
        public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
            CompoundTag t = new CompoundTag();
            t.putLong("Left", CleaningRobot.leftMs(this, System.currentTimeMillis()));
            t.putInt("State", Math.max(0, sentState));
            t.putInt("Cleaned", cleaned);
            t.putString("OwnerName", ownerName);
            return t;
        }

        @Override
        public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    }

    // ------------------------------------------------------------------ item

    /** The item: placement is checked on the server (inside a shop you manage, one robot per shop). */
    public static class RobotItem extends BlockItem {
        public RobotItem(Block block, Item.Properties settings) { super(block, settings); }

        @Override
        public InteractionResult place(BlockPlaceContext ctx) {
            if (ctx.getLevel() instanceof ServerLevel w && ctx.getPlayer() instanceof ServerPlayer sp) {
                Component why = CleaningRobot.placeProblem(w, ctx.getClickedPos(), sp);
                if (why != null) {
                    sp.displayClientMessage(why, true);
                    return InteractionResult.FAIL;
                }
            }
            return super.place(ctx);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
            // no number: the interval is the server's config, not this client's (the goggles show the real countdown)
            tooltip.add(Component.translatable("block.tcgshop.cleaning_robot.tip").withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("block.tcgshop.cleaning_robot.tip2").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
