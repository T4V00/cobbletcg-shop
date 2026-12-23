package dev.tcgshop.world.plan;

import com.mojang.serialization.MapCodec;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.entity.TcgNpc;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 2.7.0: a small eye on a wall or ceiling that gives redstone power while somebody it cares about stands in front of it.
 * Works with vanilla doors and with everything of Create that takes redstone (sliding doors, gearshifts, clutches).
 * Use = who it looks for; sneak + use = how far it sees. It holds the signal for a second after the last person left.
 */
public class MotionSensorBlock extends DirectionalBlock {
    public enum Mode implements StringRepresentable {
        EVERYONE("everyone"), PLAYERS("players"), CUSTOMERS("customers"), FOES("foes"), POKEMON("pokemon");

        private final String key;

        Mode(String key) { this.key = key; }

        @Override public String getSerializedName() { return key; }

        boolean wants(Entity e) {
            if (!(e instanceof LivingEntity l) || !l.isAlive() || e.isSpectator() || e instanceof ArmorStand) return false;
            return switch (this) {
                case EVERYONE -> e instanceof Player || e instanceof TcgNpc || e instanceof AbstractVillager;
                case PLAYERS -> e instanceof Player;
                case CUSTOMERS -> e instanceof CustomerEntity;
                case FOES -> e instanceof Enemy;
                case POKEMON -> dev.tcgshop.compat.CobblemonWild.isPokemon(e);
            };
        }
    }

    public static final MapCodec<MotionSensorBlock> CODEC = simpleCodec(MotionSensorBlock::new);
    public static final EnumProperty<Mode> MODE = EnumProperty.create("mode", Mode.class);
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final IntegerProperty RANGE = IntegerProperty.create("range", 1, 3);
    private static final int[] BLOCKS = {0, 3, 5, 8};
    private static final int CHECK = 6, HOLD = 20;
    private static final VoxelShape[] SHAPES = new VoxelShape[6];

    static {
        SHAPES[Direction.UP.ordinal()] = box(5, 0, 5, 11, 3, 11);
        SHAPES[Direction.DOWN.ordinal()] = box(5, 13, 5, 11, 16, 11);
        SHAPES[Direction.NORTH.ordinal()] = box(5, 5, 13, 11, 11, 16);
        SHAPES[Direction.SOUTH.ordinal()] = box(5, 5, 0, 11, 11, 3);
        SHAPES[Direction.WEST.ordinal()] = box(13, 5, 5, 16, 11, 11);
        SHAPES[Direction.EAST.ordinal()] = box(0, 5, 5, 3, 11, 11);
    }

    public MotionSensorBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(MODE, Mode.EVERYONE).setValue(POWERED, false).setValue(RANGE, 1));
    }

    @Override protected MapCodec<? extends DirectionalBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, MODE, POWERED, RANGE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getClickedFace());
    }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter w, BlockPos p, CollisionContext c) {
        return SHAPES[s.getValue(FACING).ordinal()];
    }

    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }

    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.setValue(FACING, m.mirror(s.getValue(FACING))); }

    /** What it sees: `range` blocks ahead, a bit less to the sides, and down to the floor when it hangs over a door. */
    static AABB view(BlockState s, BlockPos p) {
        int r = BLOCKS[s.getValue(RANGE)];
        Direction f = s.getValue(FACING);
        double side = r * 0.75;
        AABB b = new AABB(p).expandTowards(f.getStepX() * r, f.getStepY() * r, f.getStepZ() * r);
        return switch (f.getAxis()) {
            case Y -> b.inflate(side, 0, side);
            case X -> b.inflate(0, 0, side).expandTowards(0, -Math.max(4, r), 0);
            case Z -> b.inflate(side, 0, 0).expandTowards(0, -Math.max(4, r), 0);
        };
    }

    static boolean sees(ServerLevel w, BlockState s, BlockPos p) {
        Mode m = s.getValue(MODE);
        return !w.getEntitiesOfClass(LivingEntity.class, view(s, p), m::wants).isEmpty();
    }

    @Override
    protected void onPlace(BlockState s, Level w, BlockPos p, BlockState old, boolean moved) {
        if (!w.isClientSide && !old.is(this)) w.scheduleTick(p, this, CHECK);
    }

    @Override
    protected void tick(BlockState s, ServerLevel w, BlockPos p, RandomSource r) {
        boolean now = sees(w, s, p);
        if (now != s.getValue(POWERED)) {
            w.setBlock(p, s.setValue(POWERED, now), Block.UPDATE_ALL);
            notifyAround(s, w, p);
        }
        w.scheduleTick(p, this, now ? HOLD : CHECK);
    }

    private void notifyAround(BlockState s, Level w, BlockPos p) {
        w.updateNeighborsAt(p, this);
        w.updateNeighborsAt(p.relative(s.getValue(FACING).getOpposite()), this);
    }

    @Override
    protected void onRemove(BlockState s, Level w, BlockPos p, BlockState next, boolean moved) {
        if (!moved && !s.is(next.getBlock()) && s.getValue(POWERED)) notifyAround(s, w, p);
        super.onRemove(s, w, p, next, moved);
    }

    @Override protected boolean isSignalSource(BlockState s) { return true; }

    @Override protected int getSignal(BlockState s, BlockGetter w, BlockPos p, Direction d) { return s.getValue(POWERED) ? 15 : 0; }

    @Override
    protected int getDirectSignal(BlockState s, BlockGetter w, BlockPos p, Direction d) {
        return s.getValue(POWERED) && s.getValue(FACING) == d ? 15 : 0;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState s, Level w, BlockPos p, Player pl, BlockHitResult hit) {
        if (!pl.mayBuild()) return InteractionResult.PASS;
        if (w.isClientSide) return InteractionResult.SUCCESS;
        BlockState n = pl.isShiftKeyDown() ? s.cycle(RANGE) : s.cycle(MODE);
        w.setBlock(p, n, Block.UPDATE_ALL);
        w.playSound(null, p, SoundEvents.COMPARATOR_CLICK, SoundSource.BLOCKS, 0.4f, pl.isShiftKeyDown() ? 0.7f : 1.1f);
        pl.displayClientMessage(Component.translatable("tcgshop.sensor.set", Component.translatable("tcgshop.sensor.mode." + n.getValue(MODE).getSerializedName()),
                BLOCKS[n.getValue(RANGE)]).withStyle(ChatFormatting.AQUA), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack st, Item.TooltipContext c, List<Component> tip, TooltipFlag f) {
        for (int i = 1; i <= 3; i++) tip.add(Component.translatable("tcgshop.sensor.tip" + i).withStyle(ChatFormatting.GRAY));
    }
}
