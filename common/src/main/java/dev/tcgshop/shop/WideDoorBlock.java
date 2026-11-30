package dev.tcgshop.shop;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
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
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 1.1 (cleanliness update): the storefront shutter, a door 3 blocks wide and 2 high that opens and closes as one piece
 * (it rolls up into a housing at the top). Six parts: LEFT / CENTER / RIGHT x lower / upper; the lower CENTER is the
 * "main" part (the one that drops the item and that the shop's door detection uses, {@link #isMainPart}).
 * <p>
 * 1.2: it behaves like an iron door. It is a {@link DoorBlock} of the IRON block set (minecraft:doors, NOT wooden_doors),
 * so a hand right-click does nothing, the vanilla door goal and villager door AI never touch it and pathfinding treats it
 * as {@code DOOR_IRON_CLOSED} (a wall) while closed: only redstone opens it. Every open / close / redstone change applies
 * to all parts. Open, it has no
 * collision at all (nobody bumps their head on the housing), and it refuses to close while anyone stands in it, so a
 * customer can never get stuck inside the panel; a close refused that way (redstone off) is retried every
 * second until the doorway is clear ({@link #tick}). Breaking any part removes the whole door.
 * <p>
 * It is placed from the center: it needs every cell free (no block, nobody standing there), a solid floor under the
 * lower ones, and none of the cells in someone else's shop (ShopProtection also checks every part on break).
 * <p>
 * 1.2 (C3): the geometry is per block ({@link #width} x {@link #height}); {@link BigDoorBlock} adds the 3x4, 3x5, 5x5
 * and 5x6 shutters with the same rules. Cells are addressed by an offset along {@link #side} from the center column
 * ({@link #offsetOf}) and a row counted from the floor ({@link #rowOf}).
 * <p>
 * 1.2 (C4): opening and closing animate. The logical state (OPEN: collision, pathfinding, NPC passage) flips at once;
 * the main part's {@link DoorEntity} remembers when it flipped and from which position, and every part gets
 * {@link #MOVING} until the roll is over. While MOVING the block models show only the frame (floor rail and housing)
 * and the client's ShopDoorRenderer draws the rolling panel from that synced timestamp, so all nearby players (also
 * ones that join while it moves: the chunk carries the block entity) see the same motion. At rest the panel is a
 * normal block model again.
 */
public class WideDoorBlock extends DoorBlock implements EntityBlock {
    public static final MapCodec<WideDoorBlock> CODEC = simpleCodec(WideDoorBlock::new);
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    /** 1.2 (C4): the panel is rolling (the block model shows only the frame; the renderer draws the panel). */
    public static final BooleanProperty MOVING = BooleanProperty.create("moving");

    public enum Part implements StringRepresentable {
        LEFT(-1), CENTER(0), RIGHT(1);

        /** Offset along {@link #side} from the center column. */
        public final int offset;

        Part(int offset) { this.offset = offset; }

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }

        public static Part of(int offset) { return offset < 0 ? LEFT : offset > 0 ? RIGHT : CENTER; }
    }

    // closed panel (same side as a vanilla door with that facing), open rail at the floor and roll housing at the top
    private static final VoxelShape CLOSED_N = Block.box(0, 0, 13, 16, 16, 16), CLOSED_S = Block.box(0, 0, 0, 16, 16, 3),
            CLOSED_W = Block.box(13, 0, 0, 16, 16, 16), CLOSED_E = Block.box(0, 0, 0, 3, 16, 16);
    private static final VoxelShape RAIL_N = Block.box(0, 0, 13, 16, 1, 16), RAIL_S = Block.box(0, 0, 0, 16, 1, 3),
            RAIL_W = Block.box(13, 0, 0, 16, 1, 16), RAIL_E = Block.box(0, 0, 0, 3, 1, 16);
    private static final VoxelShape ROLL_N = Block.box(0, 12, 11, 16, 16, 16), ROLL_S = Block.box(0, 12, 0, 16, 16, 5),
            ROLL_W = Block.box(11, 12, 0, 16, 16, 16), ROLL_E = Block.box(0, 12, 0, 5, 16, 16);
    private static final VoxelShape TOP_N = Shapes.or(CLOSED_N, ROLL_N), TOP_S = Shapes.or(CLOSED_S, ROLL_S),
            TOP_W = Shapes.or(CLOSED_W, ROLL_W), TOP_E = Shapes.or(CLOSED_E, ROLL_E);

    private final int width, height;

    public WideDoorBlock(Properties settings) {
        this(settings, 3, 2);
    }

    protected WideDoorBlock(Properties settings, int width, int height) {
        super(BlockSetType.IRON, settings); // 1.2: iron semantics (canOpenByHand = false)
        this.width = width;
        this.height = height;
        registerDefaultState(withCell(defaultBlockState(), 0, 0).setValue(MOVING, false));
    }

    @Override
    public MapCodec<? extends DoorBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(MOVING);
        addCellProperties(builder);
    }

    /** The properties that address a cell (runs inside the Block constructor: must not read instance fields). */
    protected void addCellProperties(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART);
    }

    // ------------------------------------------------------------------ geometry

    /** Cells across (odd) and rows high. */
    public int width() { return width; }

    public int height() { return height; }

    /** Cells on each side of the center column. */
    public int halfWidth() { return width / 2; }

    /** Offset of this cell along {@link #side} from the center column (-halfWidth..halfWidth). */
    public int offsetOf(BlockState s) { return s.getValue(PART).offset; }

    /** Row of this cell, 0 = on the floor. */
    public int rowOf(BlockState s) { return s.getValue(HALF) == DoubleBlockHalf.UPPER ? 1 : 0; }

    /** The state of the cell at (offset, row), keeping facing / open / powered / moving. */
    public BlockState withCell(BlockState base, int offset, int row) {
        return base.setValue(PART, Part.of(offset)).setValue(HALF, row == 0 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
    }

    /** 1.2 (C4): how long a full roll (closed to open or back) takes, in ticks (0.7 s for the triple door, 1 s at most). */
    public int animTicks() { return Math.min(20, 10 + 2 * height); }

    /** Direction from the LEFT part to the RIGHT part. */
    public static Direction side(Direction facing) { return facing.getClockWise(); }

    /** The lower center part of the door this state belongs to. */
    public static BlockPos mainPos(BlockState state, BlockPos pos) {
        WideDoorBlock b = (WideDoorBlock) state.getBlock();
        return pos.relative(side(state.getValue(FACING)), -b.offsetOf(state)).below(b.rowOf(state));
    }

    /** The six positions of a 3x2 door whose main (lower center) part is at main. */
    public static List<BlockPos> parts(BlockPos main, Direction facing) {
        return cells(main, facing, 3, 2);
    }

    /** Every position of the door this state (at pos) belongs to. */
    public static List<BlockPos> partsOf(BlockState state, BlockPos pos) {
        return ((WideDoorBlock) state.getBlock()).cells(mainPos(state, pos), state.getValue(FACING));
    }

    /** Every position of a door of this block whose main part is at main (row by row from the floor, left to right). */
    public List<BlockPos> cells(BlockPos main, Direction facing) {
        return cells(main, facing, width, height);
    }

    private static List<BlockPos> cells(BlockPos main, Direction facing, int w, int h) {
        List<BlockPos> out = new ArrayList<>(w * h);
        Direction s = side(facing);
        for (int dy = 0; dy < h; dy++)
            for (int o = -(w / 2); o <= w / 2; o++) out.add(main.relative(s, o).above(dy));
        return out;
    }

    /** Vanilla doors are all "main"; of a wide door only the lower center counts (one door, not one per cell). */
    public static boolean isMainPart(BlockState s) {
        return !(s.getBlock() instanceof WideDoorBlock b) || (b.offsetOf(s) == 0 && b.rowOf(s) == 0);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        Direction f = state.getValue(FACING);
        int row = rowOf(state);
        boolean top = row == height - 1;
        if (!state.getValue(OPEN)) return top ? pick(f, TOP_N, TOP_S, TOP_W, TOP_E) : pick(f, CLOSED_N, CLOSED_S, CLOSED_W, CLOSED_E);
        if (row == 0) return pick(f, RAIL_N, RAIL_S, RAIL_W, RAIL_E);
        return top ? pick(f, ROLL_N, ROLL_S, ROLL_W, ROLL_E) : Shapes.empty();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        if (state.getValue(OPEN)) return Shapes.empty();
        Direction f = state.getValue(FACING);
        return pick(f, CLOSED_N, CLOSED_S, CLOSED_W, CLOSED_E);
    }

    private static VoxelShape pick(Direction f, VoxelShape n, VoxelShape s, VoxelShape w, VoxelShape e) {
        return switch (f) {
            case SOUTH -> s;
            case WEST -> w;
            case EAST -> e;
            default -> n;
        };
    }

    // ------------------------------------------------------------------ placing and breaking

    /** The 3x2 box of a door whose main part is at main. */
    public static AABB doorBox(BlockPos main, Direction facing) {
        return box(main, facing, 3, 2);
    }

    /** The whole box of a door of this block whose main part is at main. */
    public AABB box(BlockPos main, Direction facing) {
        return box(main, facing, width, height);
    }

    private static AABB box(BlockPos main, Direction facing, int w, int h) {
        Direction s = side(facing);
        BlockPos a = main.relative(s, -(w / 2)), b = main.relative(s, w / 2).above(h - 1);
        return new AABB(Math.min(a.getX(), b.getX()), a.getY(), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()) + 1, b.getY() + 1, Math.max(a.getZ(), b.getZ()) + 1);
    }

    /** The first shop (other than the player's own) that any of these cells lies in, or null. Ops in creative pass. */
    @Nullable
    public static ShopZones.Zone foreignZone(net.minecraft.server.level.ServerLevel w, @Nullable Player player, List<BlockPos> cells) {
        if (player != null && player.isCreative() && player.hasPermissions(2)) return null;
        ShopZones zones = ShopZones.get(w);
        for (BlockPos p : cells) {
            ShopZones.Zone z = zones.at(p);
            if (z != null && (player == null || !z.canManage(player.getUUID()))) return z;
        }
        return null;
    }

    /** Why the 3x2 shutter can't go there (a lang key), or null when it can. */
    @Nullable
    public static String placementProblem(Level w, BlockPos main, Direction facing, @Nullable BlockPlaceContext ctx) {
        return CleanBlocks.WIDE_DOOR.problem(w, main, facing, ctx);
    }

    /** The lang key prefix of this door's size-specific refusals: the triple door's fixed texts, or the big doors' ones. */
    private String refusalPrefix() {
        return width == 3 && height == 2 ? "tcgshop.wide_door." : "tcgshop.big_door.";
    }

    /** Why a door of this block can't go there (a lang key), or null when it can. */
    @Nullable
    public String problem(Level w, BlockPos main, Direction facing, @Nullable BlockPlaceContext ctx) {
        String noRoom = refusalPrefix() + "no_room", noFloor = refusalPrefix() + "no_floor";
        if (main.getY() + height - 1 >= w.getMaxBuildHeight()) return noRoom;
        for (BlockPos p : cells(main, facing)) {
            if (!w.getWorldBorder().isWithinBounds(p)) return noRoom;
            BlockState st = w.getBlockState(p);
            if (!p.equals(main) && !(ctx != null ? st.canBeReplaced(ctx) : st.canBeReplaced())) return noRoom;
            if (p.getY() == main.getY() && !w.getBlockState(p.below()).isFaceSturdy(w, p.below(), Direction.UP)) return noFloor;
        }
        // nobody may stand in any of the cells (the closed panels would trap them)
        if (!w.getEntitiesOfClass(Entity.class, box(main, facing), e -> e.isAlive() && !e.isSpectator() && e.blocksBuilding).isEmpty())
            return "tcgshop.wide_door.occupied";
        return null;
    }

    /** The message for a {@link #problem} key: the big doors' room / floor texts take this door's size (width, height). */
    public net.minecraft.network.chat.MutableComponent problemMessage(String key) {
        if (key.equals("tcgshop.big_door.no_room")) return net.minecraft.network.chat.Component.translatable(key, width, height);
        if (key.equals("tcgshop.big_door.no_floor")) return net.minecraft.network.chat.Component.translatable(key, width);
        return net.minecraft.network.chat.Component.translatable(key);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level w = ctx.getLevel();
        BlockPos main = ctx.getClickedPos();
        Direction facing = ctx.getHorizontalDirection();
        String why = problem(w, main, facing, ctx);
        if (why == null && w instanceof net.minecraft.server.level.ServerLevel sw) {
            ShopZones.Zone z = foreignZone(sw, ctx.getPlayer(), cells(main, facing));
            if (z != null) {
                if (ctx.getPlayer() != null) ctx.getPlayer().displayClientMessage(net.minecraft.network.chat.Component.translatable("tcgshop.shop.protected", z.ownerName)
                        .withStyle(net.minecraft.ChatFormatting.RED), true);
                return null;
            }
        }
        if (why != null) {
            if (!w.isClientSide && ctx.getPlayer() != null)
                ctx.getPlayer().displayClientMessage(problemMessage(why).withStyle(net.minecraft.ChatFormatting.YELLOW), true);
            return null;
        }
        boolean powered = false;
        for (BlockPos p : cells(main, facing)) powered |= w.hasNeighborSignal(p);
        return withCell(defaultBlockState().setValue(FACING, facing), 0, 0).setValue(POWERED, powered).setValue(OPEN, powered).setValue(MOVING, false);
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        Direction s = side(state.getValue(FACING));
        for (int dy = 0; dy < height; dy++)
            for (int o = -halfWidth(); o <= halfWidth(); o++) {
                if (dy == 0 && o == 0) continue;
                world.setBlock(pos.relative(s, o).above(dy), withCell(state, o, dy), 3);
            }
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        if (rowOf(state) > 0) return world.getBlockState(pos.below()).is(this);
        return world.getBlockState(pos.below()).isFaceSturdy(world, pos.below(), Direction.UP);
    }

    /** Any missing sibling (above/below, left/right) or a missing floor removes this part, so the door goes as a whole. */
    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState other, LevelAccessor world, BlockPos pos, BlockPos otherPos) {
        Direction facing = state.getValue(FACING), s = side(facing);
        int off = offsetOf(state), row = rowOf(state);
        if (dir == Direction.UP) return row >= height - 1 || sibling(state, other, off, row + 1) ? state : Blocks.AIR.defaultBlockState();
        if (dir == Direction.DOWN) {
            if (row > 0) return sibling(state, other, off, row - 1) ? state : Blocks.AIR.defaultBlockState();
            return canSurvive(state, world, pos) ? state : Blocks.AIR.defaultBlockState();
        }
        if (dir == s && off < halfWidth()) return sibling(state, other, off + 1, row) ? state : Blocks.AIR.defaultBlockState();
        if (dir == s.getOpposite() && off > -halfWidth()) return sibling(state, other, off - 1, row) ? state : Blocks.AIR.defaultBlockState();
        return state;
    }

    private boolean sibling(BlockState self, BlockState other, int offset, int row) {
        return other.is(this) && other.getValue(FACING) == self.getValue(FACING) && offsetOf(other) == offset && rowOf(other) == row;
    }

    /**
     * Survival: the item always comes from the main part (the loot table only drops there), so breaking another part
     * drops the main one first; creative: nothing drops. The other parts then vanish through updateShape.
     */
    @Override
    public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        if (!world.isClientSide) {
            BlockPos main = mainPos(state, pos);
            if (!main.equals(pos)) {
                BlockState ms = world.getBlockState(main);
                if (ms.is(this)) {
                    if (!player.isCreative()) Block.dropResources(ms, world, main, world.getBlockEntity(main), player, player.getMainHandItem());
                    world.setBlock(main, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
        }
        // skip DoorBlock's half handling (ours covers every part)
        spawnDestroyParticles(world, player, pos, state);
        if (state.is(net.minecraft.tags.BlockTags.GUARDED_BY_PIGLINS)) net.minecraft.world.entity.monster.piglin.PiglinAi.angerNearbyPiglins(player, false);
        world.gameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Context.of(player, state));
        return state;
    }

    // ------------------------------------------------------------------ opening as one

    /** 1.2: like an iron door, a hand never opens or closes it (redstone only). */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        return InteractionResult.PASS;
    }

    /**
     * Programmatic open / close of the whole door (no entity: commands, selftests). 1.2: any call made on behalf of an
     * entity (a mob's door goal, a raid, another mod's AI) is ignored, so no NPC can ever open or close it.
     */
    @Override
    public void setOpen(@Nullable Entity entity, Level world, BlockState state, BlockPos pos, boolean open) {
        if (entity != null) return;
        if (!state.is(this) || state.getValue(OPEN) == open) return;
        if (open) cancelClose(world, mainPos(state, pos));
        if (!open && blocked(world, state, pos, null)) { // someone is still in the doorway: stays open, closes once they are out
            scheduleClose(world, mainPos(state, pos));
            return;
        }
        setAll(world, state, pos, open, state.getValue(POWERED), entity);
    }

    // ------------------------------------------------------------------ closing later (doorway busy)

    /** Doors (main part) that were asked to close while someone stood in them, per level. */
    private static final java.util.Map<Level, java.util.Set<Long>> PENDING_CLOSE = new java.util.WeakHashMap<>();

    private void scheduleClose(Level world, BlockPos main) {
        if (world.isClientSide) return;
        PENDING_CLOSE.computeIfAbsent(world, k -> new java.util.HashSet<>()).add(main.asLong());
        world.scheduleTick(main, this, 20);
    }

    private static void cancelClose(Level world, BlockPos main) {
        java.util.Set<Long> s = PENDING_CLOSE.get(world);
        if (s != null) s.remove(main.asLong());
    }

    /** Selftest: forgets every pending close of a level, as a server restart does (the scheduled tick survives). */
    public static void forgetPending(Level world) {
        PENDING_CLOSE.remove(world);
    }

    /** Is a close of the door at main waiting for the doorway to clear? (selftest) */
    public static boolean closePending(Level world, BlockPos main) {
        java.util.Set<Long> s = PENDING_CLOSE.get(world);
        return s != null && s.contains(main.asLong());
    }

    /**
     * Retries a refused close every second until nobody stands in the doorway (unless it was opened again meanwhile).
     * It does not depend on the in-memory pending set alone: that set is lost when the server stops or the level object
     * changes, while the scheduled tick is saved with the chunk. So an open, unpowered door with no redstone signal on any
     * part closes here even when no close is remembered (otherwise it would stay open with no hand use to close it).
     */
    @Override
    protected void tick(BlockState state, net.minecraft.server.level.ServerLevel world, BlockPos pos, net.minecraft.util.RandomSource random) {
        if (!state.is(this) || !isMainPart(state) || !state.getValue(OPEN) || state.getValue(POWERED)) { cancelClose(world, pos); return; }
        boolean signal = false;
        for (BlockPos p : cells(pos, state.getValue(FACING))) signal |= world.hasNeighborSignal(p);
        if (signal) { // powered again but the state missed it: keep it open and in sync with redstone
            cancelClose(world, pos);
            setAll(world, state, pos, true, true, null);
            return;
        }
        if (blocked(world, state, pos, null)) { world.scheduleTick(pos, this, 20); return; }
        cancelClose(world, pos);
        setAll(world, state, pos, false, false, null);
    }

    @Override
    protected void neighborChanged(BlockState state, Level world, BlockPos pos, Block block, BlockPos fromPos, boolean moving) {
        if (world.isClientSide || block == this) return;
        BlockPos main = mainPos(state, pos);
        boolean powered = false;
        for (BlockPos p : cells(main, state.getValue(FACING))) powered |= world.hasNeighborSignal(p);
        if (powered == state.getValue(POWERED)) return;
        boolean stuck = !powered && state.getValue(OPEN) && blocked(world, state, pos, null); // never closes on someone...
        if (powered) cancelClose(world, main);
        setAll(world, state, pos, powered || stuck, powered, null);
        if (stuck) scheduleClose(world, main); // ...but closes as soon as the doorway is clear
    }

    /** Is a living entity standing in the doorway (any of the parts, plus a little margin)? */
    public static boolean blocked(Level world, BlockState state, BlockPos pos, @Nullable Entity ignore) {
        AABB box = ((WideDoorBlock) state.getBlock()).box(mainPos(state, pos), state.getValue(FACING)).inflate(0.05);
        return !world.getEntitiesOfClass(LivingEntity.class, box, e -> e != ignore && e.isAlive() && !e.isSpectator()).isEmpty();
    }

    private void setAll(Level world, BlockState state, BlockPos pos, boolean open, boolean powered, @Nullable Entity who) {
        boolean changed = state.getValue(OPEN) != open;
        BlockPos main = mainPos(state, pos);
        // 1.2 (C4): the roll starts from wherever the panel is now (a door reversed halfway goes back from there). On the
        // server getBlockEntity also creates the missing block entity of a door placed before 1.2.
        if (changed && world.getBlockEntity(main) instanceof DoorEntity be) be.toggle(world.getGameTime(), open);
        for (BlockPos p : cells(main, state.getValue(FACING))) {
            BlockState s = world.getBlockState(p);
            if (!s.is(this)) continue;
            BlockState ns = s.setValue(OPEN, open).setValue(POWERED, powered);
            if (changed) ns = ns.setValue(MOVING, true);
            world.setBlock(p, ns, Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
        }
        if (!changed) return;
        world.playSound(who instanceof Player pl ? pl : null, soundPos(main, state.getValue(FACING)), open ? dev.tcgshop.TcgSounds.SHUTTER_OPEN : dev.tcgshop.TcgSounds.SHUTTER_CLOSE,
                SoundSource.BLOCKS, 0.8f + 0.05f * width, rollPitch(open) + world.getRandom().nextFloat() * 0.06f);
        world.gameEvent(who, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, main);
    }

    /** The middle of the door (where its sounds come from). */
    private BlockPos soundPos(BlockPos main, Direction facing) {
        return main.above(height / 2);
    }

    /** Bigger shutters roll with a deeper sound. */
    private float rollPitch(boolean open) {
        return (open ? 1.25f : 1.1f) - 0.05f * (height - 2) - 0.03f * (width - 3);
    }

    /**
     * End of the roll (server, from the main part's block entity): the frame models become the resting panel again.
     * MOVING is purely visual, so clearing it skips neighbour shape updates (UPDATE_KNOWN_SHAPE): an observer next to the
     * door fires once per toggle (the real OPEN change), not a second time when the roll ends.
     */
    void finishRoll(Level world, BlockPos main, BlockState state) {
        boolean any = false;
        for (BlockPos p : cells(main, state.getValue(FACING))) {
            BlockState s = world.getBlockState(p);
            if (s.is(this) && s.getValue(MOVING)) {
                world.setBlock(p, s.setValue(MOVING, false), Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE | Block.UPDATE_KNOWN_SHAPE);
                any = true;
            }
        }
        if (any) world.playSound(null, main, dev.tcgshop.TcgSounds.SHUTTER_STOP, SoundSource.BLOCKS, 0.7f,
                (state.getValue(OPEN) ? 1.2f : 0.9f) - 0.04f * (height - 2));
    }

    // ------------------------------------------------------------------ animation block entity (main part only)

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isMainPart(state) ? new DoorEntity(pos, state) : null;
    }

    @SuppressWarnings("unchecked")
    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState state, BlockEntityType<T> type) {
        if (world.isClientSide || type != CleanBlocks.DOOR_BE || !isMainPart(state)) return null;
        return (BlockEntityTicker<T>) (BlockEntityTicker<DoorEntity>) (w, p, s, be) -> be.serverTick(w, p, s, w.getGameTime());
    }

    /**
     * 1.2 (C4): the main part's animation clock. {@code toggleTick} is the game time of the last open / close,
     * {@code from} the panel position then (0 = closed, 1 = rolled up) and {@code target} where it is going. Synced to
     * clients with the chunk and with every change (getUpdatePacket), so the client renderer can draw the same roll.
     */
    public static class DoorEntity extends BlockEntity {
        public long toggleTick = Long.MIN_VALUE;
        public float from;
        public boolean target;
        /** Client only: a roll started locally because the state changed before the synced data arrived. */
        public boolean local;
        /** Client only (ShopDoorRenderer): the panel was drawn while rolling, and when the roll was seen to end. */
        public boolean drawn;
        public long restTick = Long.MIN_VALUE;

        public DoorEntity(BlockPos pos, BlockState state) {
            super(CleanBlocks.DOOR_BE, pos, state);
            target = state.hasProperty(OPEN) && state.getValue(OPEN);
            from = target ? 1 : 0;
        }

        /** Ticks for a full roll of this door. */
        public int animTicks() {
            return getBlockState().getBlock() instanceof WideDoorBlock b ? b.animTicks() : 14;
        }

        /** Panel position at game time now (+ partial tick): 0 = closed, 1 = fully rolled up. */
        public float progress(long now, float partial) {
            float end = target ? 1 : 0;
            if (toggleTick == Long.MIN_VALUE) return end;
            float moved = (float) (now - toggleTick + partial) / animTicks();
            if (moved <= 0) return from;
            return target ? Math.min(1, from + moved) : Math.max(0, from - moved);
        }

        /**
         * The panel position as drawn (ShopDoorRenderer): the same roll as {@link #progress}, eased in and out
         * (smoothstep over the stretch from {@code from} to the target), so the panel starts and stops softly. It begins
         * and ends exactly where {@link #progress} does, so the server's settle time and a reversed roll are unchanged.
         */
        public float easedProgress(long now, float partial) {
            float end = target ? 1 : 0, span = Math.abs(end - from);
            float p = progress(now, partial);
            if (span < 1e-4f) return p;
            float t = Math.max(0, Math.min(1, Math.abs(p - from) / span));
            return from + (end - from) * (t * t * (3 - 2 * t));
        }

        /** Is the roll over at game time now? */
        public boolean settled(long now) {
            return progress(now, 0) == (target ? 1 : 0);
        }

        /** Starts a roll towards open / closed at game time now, from the current position. */
        public void toggle(long now, boolean open) {
            float p = progress(now, 0);
            from = p;
            target = open;
            toggleTick = now;
            local = false;
            setChanged();
            if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }

        /**
         * Server: ends the roll (clears MOVING on every part) once it is over. A clock that can't belong to this roll
         * (aimed the other way than the block's OPEN, started in the future, or running longer than a full roll; e.g.
         * hand-made block entity data) is reset to the resting position and synced, and the roll ends at once.
         */
        public void serverTick(Level w, BlockPos pos, BlockState state, long now) {
            if (!(state.getBlock() instanceof WideDoorBlock door) || !state.getValue(MOVING)) return;
            boolean open = state.getValue(OPEN);
            boolean bogus = toggleTick != Long.MIN_VALUE && (target != open || toggleTick > now || toggleTick < now - animTicks());
            if (bogus) rest(open);
            else if (toggleTick != Long.MIN_VALUE && !settled(now)) return;
            door.finishRoll(w, pos, state);
        }

        /** Drops any roll: the panel rests fully open / closed (synced to clients). */
        private void rest(boolean open) {
            target = open;
            from = open ? 1 : 0;
            toggleTick = Long.MIN_VALUE;
            local = false;
            setChanged();
            if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }

        /** Its data only matters to the animation, and nobody but an operator may set it from an item. */
        @Override
        public boolean onlyOpCanSetNbt() { return true; }

        @Override
        protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
            super.saveAdditional(nbt, lookup);
            nbt.putLong("Toggle", toggleTick);
            nbt.putFloat("From", from);
            nbt.putBoolean("Target", target);
        }

        @Override
        protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
            super.loadAdditional(nbt, lookup);
            if (nbt.contains("Toggle")) toggleTick = nbt.getLong("Toggle");
            if (nbt.contains("From")) { // a position between closed (0) and rolled up (1), never NaN
                float f = nbt.getFloat("From");
                from = Float.isNaN(f) ? 0 : Math.max(0, Math.min(1, f));
            }
            if (nbt.contains("Target")) target = nbt.getBoolean("Target");
            local = false;
        }

        @Override
        public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

        @Override
        public CompoundTag getUpdateTag(HolderLookup.Provider lookup) { return saveWithoutMetadata(lookup); }
    }

    // ------------------------------------------------------------------ rotation / mirror (structures)

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        BlockState r = state.rotate(mirror.getRotation(state.getValue(FACING)));
        return withCell(r, -offsetOf(state), rowOf(state));
    }
}
