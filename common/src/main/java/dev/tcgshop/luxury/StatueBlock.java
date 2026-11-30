package dev.tcgshop.luxury;

import dev.tcgshop.shop.ShopZones;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Base of a luxury statue (the bottom centre block). Faces the player when placed.
 * <p>
 * 1.2 (statue overhaul): a statue fills a whole footprint, from 1x1x2 (bronze) to 5x5x6 (MasterBall), generated with
 * the art ({@link StatueTier#cellOffset}). Placement needs every block of it to be free, inside the world, out of
 * other people's shops and clear of players and mobs; the other blocks become {@link StatuePieceBlock} pieces that
 * draw their slice of the statue and break the whole statue. Collision stays within each block.
 * <p>
 * Old saves: statues placed before 1.2 have no LEGACY value in the world data, so they load with the default state
 * LEGACY=true and keep their old model and footprint (the base plus 0-2 {@link StatuePartBlock} blocks above). A plain
 * right-click with an empty hand tells the player this; the owner of the place (the shop zone's owner or partner, or
 * the mansion's owner: statues have no recorded owner) can sneak + right-click with an empty hand to rebuild it at full
 * size once the bigger footprint is free. Anyone else can only break it and place it again (as it always could where it
 * is not protected). Its bonuses never change (they depend only on the tier). New placements are always LEGACY=false.
 * <p>
 * Structure blocks / schematics: a full-size base placed by code checks its footprint on the next tick (see
 * {@link #repair}), so pieces placed in any order, mirrored or lost on the way are put right.
 */
public class StatueBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** Pre-1.2 statue (old small footprint). Default true: world data from before 1.2 has no such value. */
    public static final BooleanProperty LEGACY = BooleanProperty.create("legacy");
    public final StatueTier tier;

    /** Why a full-size statue can't go somewhere. */
    public enum Problem { HEIGHT, BLOCKED, ZONE, OCCUPIED, NOT_OWNER }

    public StatueBlock(StatueTier tier, Properties settings) {
        super(settings);
        this.tier = tier;
        registerDefaultState(getStateDefinition().any().setValue(FACING, Direction.NORTH).setValue(LEGACY, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LEGACY);
    }

    public static boolean isLegacy(BlockState state) {
        return state.getValue(LEGACY);
    }

    /** Footprint radius of this placed statue (legacy ones are 1 block wide). */
    public static int footprintRadius(BlockState state) {
        return state.getBlock() instanceof StatueBlock sb && !isLegacy(state) ? sb.tier.radius() : 0;
    }

    public StatuePieceBlock piece() {
        return LuxuryBlocks.PIECES.get(tier);
    }

    /** Base of the statue that the block at pos (base, 1.2 piece or legacy part) belongs to, or null. */
    @Nullable
    public static BlockPos baseOf(BlockGetter world, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof StatueBlock) return pos;
        if (state.getBlock() instanceof StatuePieceBlock pb) return pb.ownedBy(world, pos, state) ? pb.basePos(pos, state) : null;
        if (state.getBlock() instanceof StatuePartBlock) {
            BlockPos b = pos.below(state.getValue(StatuePartBlock.LEVEL));
            BlockState bs = world.getBlockState(b);
            return bs.getBlock() instanceof StatueBlock && isLegacy(bs) ? b : null;
        }
        return null;
    }

    /**
     * Can a full-size statue of that tier stand with its base at base, facing facing? null = yes. The base block itself
     * is checked by the caller (BlockItem). upgrading: the legacy parts of the statue already standing there count as free.
     * ctx (optional) makes "replaceable" follow the placing item like vanilla.
     */
    @Nullable
    public static Problem problem(Level world, BlockPos base, Direction facing, StatueTier tier, @Nullable Player player,
                                  @Nullable BlockPlaceContext ctx, boolean upgrading) {
        for (int c = 1; c < tier.cellCount(); c++) {
            BlockPos p = base.offset(tier.cellOffset(c, facing));
            if (p.getY() >= world.getMaxBuildHeight() || p.getY() < world.getMinBuildHeight()) return Problem.HEIGHT;
        }
        for (int c = 1; c < tier.cellCount(); c++) {
            BlockPos p = base.offset(tier.cellOffset(c, facing));
            BlockState s = world.getBlockState(p);
            boolean free = ctx != null ? s.canBeReplaced(ctx) : s.canBeReplaced();
            if (!free && upgrading && s.getBlock() instanceof StatuePartBlock && base.equals(baseOf(world, p, s))) free = true;
            if (!free) return Problem.BLOCKED;
        }
        // no block may land in someone else's shop zone (ShopProtection only checks the base)
        if (StatueProtection.blockingStatue(world, player, base, tier, facing) != null) return Problem.ZONE;
        // nor inside a player or a mob (BlockItem only checks entities against the base)
        CollisionContext sc = player == null ? CollisionContext.empty() : CollisionContext.of(player);
        StatuePieceBlock pb = LuxuryBlocks.PIECES.get(tier);
        for (int c = 1; c < tier.cellCount(); c++)
            if (!world.isUnobstructed(pb.state(facing, c), base.offset(tier.cellOffset(c, facing)), sc)) return Problem.OCCUPIED;
        return null;
    }

    /** Tells the player why the statue doesn't fit (nothing for OCCUPIED placement, like vanilla). */
    static void explain(Player player, Problem p, StatueTier tier, BlockPos base, Direction facing, boolean upgrading) {
        switch (p) {
            case ZONE -> {
                ShopZones.Zone z = StatueProtection.blockingStatue(player.level(), player, base, tier, facing);
                if (z != null) StatueProtection.sendProtected(player, z);
            }
            case HEIGHT, BLOCKED -> player.displayClientMessage(Component.translatable(upgrading ? "tcgshop.lux.upgrade_no_room" : "tcgshop.lux.no_room",
                    tier.width(), tier.width(), tier.heightBlocks()).withStyle(ChatFormatting.RED), true);
            case OCCUPIED -> {
                if (upgrading) player.displayClientMessage(Component.translatable("tcgshop.lux.occupied").withStyle(ChatFormatting.RED), true);
            }
            case NOT_OWNER -> player.displayClientMessage(Component.translatable("tcgshop.lux.upgrade_not_owner").withStyle(ChatFormatting.RED), true);
        }
    }

    /** Legacy upper part of the statue of that tier, facing facing. */
    static BlockState partState(StatueTier tier, Direction facing, int level) {
        return LuxuryBlocks.STATUE_PART.defaultBlockState()
                .setValue(StatuePartBlock.FACING, facing)
                .setValue(StatuePartBlock.LEVEL, level)
                .setValue(StatuePartBlock.TIER, tier.index());
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        if (problem(ctx.getLevel(), ctx.getClickedPos(), facing, tier, ctx.getPlayer(), ctx, false) != null) return null;
        return defaultBlockState().setValue(FACING, facing).setValue(LEGACY, false);
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(world, pos, state, placer, stack);
        if (world.isClientSide) return;
        if (isLegacy(state)) { // only code places legacy statues now (e.g. the mansion's trophy room)
            for (int i = 1; i <= tier.legacyParts; i++)
                if (world.getBlockState(pos.above(i)).canBeReplaced())
                    world.setBlock(pos.above(i), partState(tier, state.getValue(FACING), i), Block.UPDATE_ALL);
            return;
        }
        placePieces(world, pos, state);
    }

    /** Fills the footprint with pieces (never over a block that isn't replaceable). */
    void placePieces(Level world, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        StatuePieceBlock pb = piece();
        for (int c = 1; c < tier.cellCount(); c++) {
            BlockPos p = pos.offset(tier.cellOffset(c, facing));
            if (world.getBlockState(p).canBeReplaced()) world.setBlock(p, pb.state(facing, c), Block.UPDATE_ALL);
        }
    }

    /**
     * Who may rebuild the legacy statue at pos. Statues keep no owner, so it is the owner of the place: whoever manages
     * the shop zone around the base, or the owner of the mansion it stands in (creative operators always). Out in the
     * open nobody may: the statue can only be broken and placed again there.
     */
    public static boolean mayRebuild(Level world, Player player, BlockPos pos) {
        if (player.isCreative() && player.hasPermissions(2)) return true;
        return world instanceof ServerLevel sw && ownsPlace(sw, player.getUUID(), pos);
    }

    /** Does that player own the place at pos (manages its shop zone, or owns the mansion there)? */
    static boolean ownsPlace(ServerLevel world, UUID player, BlockPos pos) {
        ShopZones.Zone z = ShopZones.get(world).at(pos);
        if (z != null) return z.canManage(player);
        var m = dev.tcgshop.luxury.house.MansionState.get(world).overlapping(new AABB(pos).deflate(0.01));
        return m != null && m.owner.equals(player);
    }

    /**
     * Rebuilds a legacy statue at full size where it stands (same base, same facing), if the bigger footprint is free.
     * player null = server code (no ownership check). Returns null when done, else the problem (nothing changes then).
     */
    @Nullable
    public Problem upgradeLegacy(Level world, BlockPos pos, BlockState state, @Nullable Player player) {
        if (!isLegacy(state)) return null;
        if (player != null && !mayRebuild(world, player, pos)) return Problem.NOT_OWNER;
        if (!StatueProtection.canBuild(world, player, pos)) return Problem.ZONE;
        Direction facing = state.getValue(FACING);
        Problem p = problem(world, pos, facing, tier, player, null, true);
        if (p != null) return p;
        BlockState now = state.setValue(LEGACY, false);
        world.setBlock(pos, now, Block.UPDATE_ALL); // same block: onRemove keeps everything
        // the old parts go silently (the base is not legacy any more, so they don't break it)
        for (int i = 1; i <= 2; i++) {
            BlockPos q = pos.above(i);
            BlockState s = world.getBlockState(q);
            if (s.is(LuxuryBlocks.STATUE_PART) && s.getValue(StatuePartBlock.LEVEL) == i && s.getValue(StatuePartBlock.TIER) == tier.index())
                world.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        }
        placePieces(world, pos, now);
        return null;
    }

    /**
     * Legacy statues only, and only with an empty main hand (a block in hand still places against them): a plain
     * right-click shows the hint, sneak + right-click rebuilds the statue at full size (owner of the place only).
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        if (!isLegacy(state) || !player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (world.isClientSide) return InteractionResult.SUCCESS;
        if (!player.isSecondaryUseActive()) {
            boolean mine = mayRebuild(world, player, pos);
            player.displayClientMessage(Component.translatable(mine ? "tcgshop.lux.legacy_hint_owner" : "tcgshop.lux.legacy_hint",
                    tier.width(), tier.width(), tier.heightBlocks()).withStyle(ChatFormatting.YELLOW), true);
            return InteractionResult.CONSUME;
        }
        Problem p = upgradeLegacy(world, pos, state, player);
        if (p == null) {
            world.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1.0f, 1.0f);
            player.displayClientMessage(Component.translatable("tcgshop.lux.upgraded", getName()).withStyle(ChatFormatting.GOLD), true);
        } else {
            explain(player, p, tier, pos, state.getValue(FACING), true);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !world.isClientSide) {
            Direction facing = state.getValue(FACING);
            if (isLegacy(state)) {
                // remove the parts above (they drop nothing: the base already drops the statue)
                for (int i = 1; i <= tier.legacyParts; i++) {
                    BlockPos p = pos.above(i);
                    BlockState s = world.getBlockState(p);
                    if (s.is(LuxuryBlocks.STATUE_PART) && s.getValue(StatuePartBlock.LEVEL) == i)
                        world.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                }
            } else {
                StatuePieceBlock pb = piece();
                for (int c = 1; c < tier.cellCount(); c++) {
                    BlockPos p = pos.offset(tier.cellOffset(c, facing));
                    BlockState s = world.getBlockState(p);
                    if (s.is(pb) && pb.cell(s) == c && s.getValue(StatuePieceBlock.FACING) == facing)
                        world.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
        }
        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    protected void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean moved) {
        super.onPlace(state, world, pos, oldState, moved);
        // a full-size base put down by code (structure block, schematic...): check its footprint next tick. Placing it
        // from the item fills the footprint right away (setPlacedBy), so the check then finds nothing to do.
        if (!world.isClientSide && !isLegacy(state) && !oldState.is(this)) world.scheduleTick(pos, this, 1);
    }

    @Override
    protected void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        if (!isLegacy(state)) repair(world, pos, state);
    }

    /**
     * Puts a full-size statue's footprint right: removes the pieces of this tier inside its box that belong to no
     * statue (left over from a mirrored or partial paste) and fills every missing cell that is free. Returns the
     * number of blocks changed.
     */
    int repair(Level world, BlockPos pos, BlockState state) {
        if (isLegacy(state)) return 0;
        StatuePieceBlock pb = piece();
        int r = tier.radius(), changed = 0;
        for (int dy = 0; dy < tier.heightBlocks(); dy++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    BlockPos p = pos.offset(dx, dy, dz);
                    BlockState s = world.getBlockState(p);
                    if (s.is(pb) && !pb.ownedBy(world, p, s)) {
                        world.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                        changed++;
                    }
                }
        Direction facing = state.getValue(FACING);
        for (int c = 1; c < tier.cellCount(); c++) {
            BlockPos p = pos.offset(tier.cellOffset(c, facing));
            BlockState s = world.getBlockState(p);
            if (s.is(pb) && pb.cell(s) == c && s.getValue(StatuePieceBlock.FACING) == facing) continue;
            if (s.canBeReplaced()) {
                world.setBlock(p, pb.state(facing, c), Block.UPDATE_ALL);
                changed++;
            }
        }
        return changed;
    }

    /** High tiers: glints, flames, portal motes... from the emitters generated with the art. */
    @Override
    public void animateTick(BlockState state, Level world, BlockPos pos, RandomSource random) {
        if (isLegacy(state)) return;
        float[][] em = tier.emitters();
        if (em.length == 0) return;
        int tries = switch (tier) {
            case GOLD -> random.nextInt(4) == 0 ? 1 : 0;
            case EMERALD -> random.nextInt(3) == 0 ? 1 : 0;
            case DIAMOND -> random.nextInt(2) == 0 ? 1 : 0;
            case NETHERITE -> 1;
            case MASTERBALL -> 2;
            default -> random.nextInt(6) == 0 ? 1 : 0;
        };
        int q = StatueTier.quarter(state.getValue(FACING));
        for (int n = 0; n < tries; n++) {
            float[] e = em[random.nextInt(em.length)];
            double x = e[0], z = e[2];
            for (int k = 0; k < q; k++) { // 90° clockwise around the base block's centre: (x, z) -> (16 - z, x)
                double t = x;
                x = 16 - z;
                z = t;
            }
            double px = pos.getX() + x / 16.0 + (random.nextDouble() - 0.5) * 0.15;
            double py = pos.getY() + e[1] / 16.0 + (random.nextDouble() - 0.5) * 0.1;
            double pz = pos.getZ() + z / 16.0 + (random.nextDouble() - 0.5) * 0.15;
            String kind = StatueShapes.KINDS[Math.max(0, Math.min(StatueShapes.KINDS.length - 1, (int) e[3]))];
            ParticleOptions type = switch (kind) {
                case "flame" -> ParticleTypes.SMALL_FLAME;
                case "soul" -> ParticleTypes.SOUL_FIRE_FLAME;
                case "portal" -> ParticleTypes.REVERSE_PORTAL;
                case "spark" -> ParticleTypes.ELECTRIC_SPARK;
                case "happy" -> ParticleTypes.HAPPY_VILLAGER;
                case "magenta" -> ParticleTypes.WITCH;
                default -> ParticleTypes.END_ROD;
            };
            double vy = switch (kind) {
                case "flame", "soul" -> 0.012;
                case "portal" -> 0.02;
                default -> 0.004;
            };
            world.addParticle(type, px, py, pz, (random.nextDouble() - 0.5) * 0.01, vy, (random.nextDouble() - 0.5) * 0.01);
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        Direction f = state.getValue(FACING);
        return isLegacy(state) ? tier.legacyBaseShape(f) : tier.cellShape(0, f);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter world, BlockPos pos) {
        return true;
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
