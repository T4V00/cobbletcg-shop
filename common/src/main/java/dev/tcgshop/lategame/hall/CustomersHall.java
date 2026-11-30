package dev.tcgshop.lategame.hall;

import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.lategame.LateGameConfig;
import dev.tcgshop.shop.ShopZones;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C1) Customer's Hall rules (blocks: {@link HallBlock} / {@link HallPieceBlock}, registry: {@link HallRegistry}),
 * shared by both hall types (1.4.0 H: the 10x10 and the 11x10 wide hall, {@link HallShape}).
 * <ul>
 *   <li>A hall is placed only completely inside a shop the player manages (owner or partner). 1.4.0: a shop holds up to
 *       {@link LateGameConfig#hallMaxPerShop} halls (default 4, any mix of the two types). Halls left outside the area
 *       (the shop was moved or shrunk) don't count and can be replaced.</li>
 *   <li>A hall WORKS while its shop is active, its base is loaded and intact and all of it is still inside the shop's
 *       area (only the first hallMaxPerShop of a shop, in placement order, if the config was lowered later). Each working
 *       hall adds {@link LateGameConfig#hallArrivalBonus} to the shop's arrival chance, for up to
 *       {@link LateGameConfig#hallBonusMaxHalls} halls ({@link #arrivalMult}, ShopLife.spawnCustomers).</li>
 *   <li>1.4.0 (owner): with at least one working hall the halls are the shop's ONLY entrance (hallSpawnShare 1.0, the
 *       default): every arriving customer appears on a free floor tile of a random working hall ({@link #arrival}) and
 *       steps off it toward the shop. With every tile taken or the shop at capacity the customer waits: ShopLife defers
 *       the arrival and retries it later (never spawning outside). A share below 1.0 lets the rest walk in from outside
 *       as before. Shops without a hall keep the old behaviour; leaving is unchanged (doors / area edge).</li>
 *   <li>A shop's area can't be made smaller than its halls (ShopSizes.hallMin, {@link #sideNeeded}).</li>
 * </ul>
 */
public final class CustomersHall {
    private CustomersHall() {}

    /** Why a hall can't go somewhere. */
    public enum Problem { HEIGHT, BLOCKED, NOT_IN_SHOP, NOT_MANAGER, HAS_HALL, OCCUPIED }

    /**
     * Can a hall of that type with its base at base, facing facing, be placed by player? null = yes. The base block itself
     * is checked by the BlockItem. On the client the shop checks are skipped (the server has the zones and decides).
     */
    @Nullable
    public static Problem problem(Level world, HallShape shape, BlockPos base, Direction facing, @Nullable Player player, @Nullable BlockPlaceContext ctx) {
        for (int c = 0; c < shape.count(); c++) {
            BlockPos p = base.offset(shape.cellOffset(c, facing));
            if (p.getY() >= world.getMaxBuildHeight() || p.getY() < world.getMinBuildHeight()) return Problem.HEIGHT;
        }
        for (int c = 1; c < shape.count(); c++) {
            BlockState s = world.getBlockState(base.offset(shape.cellOffset(c, facing)));
            if (!(ctx != null ? s.canBeReplaced(ctx) : s.canBeReplaced())) return Problem.BLOCKED;
        }
        if (world instanceof ServerLevel sw) {
            ShopZones.Zone z = ShopZones.get(sw).at(base);
            if (z == null) return Problem.NOT_IN_SHOP;
            if (player == null || !z.canManage(player.getUUID())) return Problem.NOT_MANAGER;
            Problem sp = shopProblem(sw, z, shape, base, facing);
            if (sp != null) return sp;
        }
        CollisionContext cc = player == null ? CollisionContext.empty() : CollisionContext.of(player);
        HallPieceBlock pb = HallBlocks.piece(shape);
        for (int c = 1; c < shape.count(); c++)
            if (!world.isUnobstructed(pb.state(facing, c), base.offset(shape.cellOffset(c, facing)), cc)) return Problem.OCCUPIED;
        return null;
    }

    /**
     * The shop rules of a placement (after the manager check): all of the hall inside the shop, and the shop below its
     * maximum of halls (older halls left outside the area, e.g. the shop was moved, no longer count). null = fine.
     */
    @Nullable
    static Problem shopProblem(ServerLevel world, ShopZones.Zone z, HallShape shape, BlockPos base, Direction facing) {
        for (int c = 0; c < shape.count(); c++) if (!z.contains(base.offset(shape.cellOffset(c, facing)))) return Problem.NOT_IN_SHOP;
        if (counted(world, z) >= LateGameConfig.INSTANCE.hallMaxPerShop) return Problem.HAS_HALL;
        return null;
    }

    /** Tells the player why the hall doesn't fit (nothing for OCCUPIED, like vanilla). */
    public static void explain(Player player, HallShape shape, Problem p) {
        Component msg = switch (p) {
            case HEIGHT, BLOCKED -> Component.translatable("tcgshop.hall.err.room", shape.sideX, shape.sideZ, HallShape.PILLAR_BLOCKS + 1);
            case NOT_IN_SHOP -> Component.translatable("tcgshop.hall.err.not_in_shop");
            case NOT_MANAGER -> Component.translatable("tcgshop.hall.err.not_manager");
            case HAS_HALL -> Component.translatable("tcgshop.hall.err.has_hall", LateGameConfig.INSTANCE.hallMaxPerShop);
            case OCCUPIED -> null;
        };
        if (msg != null) player.displayClientMessage(msg.copy().withStyle(ChatFormatting.RED), false);
    }

    /** Is the registered hall's base still a hall block of its type (true when its chunk is not loaded: assumed intact)? */
    static boolean intact(ServerLevel world, @Nullable HallRegistry.Entry e) {
        if (e == null) return false;
        if (!world.isLoaded(e.base())) return true;
        BlockState s = world.getBlockState(e.base());
        return s.getBlock() instanceof HallBlock hb && hb.shape == e.shape() && s.getValue(HallBlock.FACING) == e.facing();
    }

    /** Is every block of the hall inside the shop's area (just the corners: the area is a box)? */
    static boolean inside(ShopZones.Zone z, HallRegistry.Entry e) {
        HallShape sh = e.shape();
        for (int[] c : new int[][]{{0, 0}, {sh.sideX - 1, 0}, {0, sh.sideZ - 1}, {sh.sideX - 1, sh.sideZ - 1}})
            if (!z.contains(e.base().offset(sh.offset(c[0], 0, c[1], e.facing())))) return false;
        return z.contains(e.base());
    }

    /** The shop's halls that count toward hallMaxPerShop: registered, intact (or not loaded) and all inside the area. */
    public static List<HallRegistry.Entry> countedList(ServerLevel world, ShopZones.Zone z) {
        List<HallRegistry.Entry> out = new ArrayList<>();
        if (z == null) return out;
        for (HallRegistry.Entry e : HallRegistry.get(world).of(z.id)) if (intact(world, e) && inside(z, e)) out.add(e);
        return out;
    }

    /** How many halls of the shop count toward hallMaxPerShop. */
    public static int counted(ServerLevel world, ShopZones.Zone z) {
        return countedList(world, z).size();
    }

    /**
     * The shop's working halls (active shop, base loaded and intact, all of it inside the area), in placement order: at
     * most hallMaxPerShop of them (a config lowered after the halls were placed leaves the newest ones idle).
     */
    public static List<HallRegistry.Entry> working(ServerLevel world, ShopZones.Zone z) {
        List<HallRegistry.Entry> out = new ArrayList<>();
        if (z == null || z.dormant) return out;
        int max = LateGameConfig.INSTANCE.hallMaxPerShop;
        for (HallRegistry.Entry e : countedList(world, z)) {
            if (out.size() >= max) break;
            if (world.isLoaded(e.base())) out.add(e);
        }
        return out;
    }

    /** Does the shop have at least one working hall? */
    public static boolean hasWorking(ServerLevel world, ShopZones.Zone z) {
        return !working(world, z).isEmpty();
    }

    /** Arrival chance multiplier of a shop: 1 + hallArrivalBonus per working hall (up to hallBonusMaxHalls), else 1. */
    public static double arrivalMult(ServerLevel world, ShopZones.Zone z) {
        int n = Math.min(working(world, z).size(), LateGameConfig.INSTANCE.hallBonusMaxHalls);
        return 1 + LateGameConfig.INSTANCE.hallArrivalBonus * n;
    }

    /**
     * Does this arriving customer come through the halls? The shop has a working hall and the hallSpawnShare roll passes
     * (always with the default share 1.0).
     */
    public static boolean viaHall(ServerLevel world, ShopZones.Zone z) {
        if (!hasWorking(world, z)) return false;
        double share = LateGameConfig.INSTANCE.hallSpawnShare;
        return share >= 1.0 || world.random.nextDouble() < share;
    }

    /** Where a hall customer appears (feet position), on which hall, and where they step to off it (null = no step). */
    public record Arrival(Vec3 pos, HallRegistry.Entry hall, @Nullable Vec3 step) {}

    /**
     * A free floor tile of a random working hall for an arriving customer, or null: no working hall or no free tile. A
     * tile is free when it is still a hall tile, has two blocks of free space above it, no fluid, and no customer on it
     * or on a tile next to it (so arrivals never stand on each other).
     */
    @Nullable
    public static Arrival arrival(ServerLevel world, ShopZones.Zone z) {
        List<HallRegistry.Entry> halls = new ArrayList<>(working(world, z));
        while (!halls.isEmpty()) {
            HallRegistry.Entry e = halls.remove(world.random.nextInt(halls.size()));
            HallShape sh = e.shape();
            for (int i = 0; i < 12; i++) {
                int lx = world.random.nextInt(sh.sideX), lz = world.random.nextInt(sh.sideZ);
                if (sh.corner(lx, lz) || lx == 0 || lx == sh.sideX - 1) continue; // pillars and the rope barrier columns
                BlockPos p = e.base().offset(sh.offset(lx, 0, lz, e.facing()));
                if (!world.isLoaded(p)) continue; // a hall across a chunk border: never force-load the other chunk
                BlockState s = world.getBlockState(p);
                if (!(s.getBlock() instanceof HallBlock) && !(s.getBlock() instanceof HallPieceBlock)) continue;
                if (!world.getBlockState(p.above()).getCollisionShape(world, p.above()).isEmpty()) continue;
                if (!world.getBlockState(p.above(2)).getCollisionShape(world, p.above(2)).isEmpty()) continue;
                if (!world.getFluidState(p.above()).isEmpty()) continue;
                if (!world.getEntitiesOfClass(CustomerEntity.class, new AABB(p.above()).inflate(1.0, 0.5, 1.0), CustomerEntity::isAlive).isEmpty()) continue;
                Vec3 pos = new Vec3(p.getX() + 0.5, p.getY() + HallShape.FLOOR_TOP, p.getZ() + 0.5);
                return new Arrival(pos, e, stepOff(z, e, lx, lz));
            }
        }
        return null;
    }

    /**
     * Where a customer who appeared on tile (lx, lz) walks first, off the hall toward the shop: two blocks past the hall's
     * edge on the side facing the shop's core (the far edge when the core is under the hall), in the same row / column
     * as the tile. null if that spot is outside the shop (they then simply start shopping from the tile).
     */
    @Nullable
    static Vec3 stepOff(ShopZones.Zone z, HallRegistry.Entry e, int lx, int lz) {
        HallShape sh = e.shape();
        int[] core = sh.local(e.base(), e.facing(), z.core.getX() + 0.5, z.core.getZ() + 0.5);
        int tx = core[0] < 0 ? -2 : core[0] > sh.sideX - 1 ? sh.sideX + 1 : lx;
        int tz = core[1] < 0 ? -2 : core[1] > sh.sideZ - 1 ? sh.sideZ + 1 : lz;
        if (tx == lx && tz == lz) tz = sh.sideZ + 1; // the core is under the hall: off the far edge, into the shop
        for (int[] t : new int[][]{{tx, tz}, {lx, sh.sideZ + 1}}) {
            BlockPos p = e.base().offset(sh.offset(t[0], 0, t[1], e.facing()));
            if (z.contains(p)) return Vec3.atBottomCenterOf(p);
        }
        return null;
    }

    /** Last arrival effect per hall base (rate limit; cleared when it grows). */
    private static final it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap EFFECT_AT = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
    /** Minimum ticks between two arrival effects of the same hall. */
    public static final int EFFECT_COOLDOWN = 40;

    /**
     * A customer just appeared on a hall: counts the day's arrival (Manager Glasses), sends them stepping off the hall
     * and, at most once every {@link #EFFECT_COOLDOWN} ticks per hall, a few particles and a soft chime.
     */
    public static void onArrival(ServerLevel world, ShopZones.Zone z, Arrival a, CustomerEntity c) {
        HallRegistry.get(world).countArrival(z.id, world.getDayTime() / 24000);
        if (a.step() != null) c.stepOffHall(a.step());
        if (!LateGameConfig.INSTANCE.hallArrivalEffects) return;
        long now = world.getGameTime(), key = a.hall().base().asLong();
        long last = EFFECT_AT.getOrDefault(key, Long.MIN_VALUE);
        if (last != Long.MIN_VALUE && now - last >= 0 && now - last < EFFECT_COOLDOWN) return;
        if (EFFECT_AT.size() > 512) EFFECT_AT.clear();
        EFFECT_AT.put(key, now);
        Vec3 p = a.pos();
        world.sendParticles(ParticleTypes.END_ROD, p.x, p.y + 0.3, p.z, 6, 0.3, 0.15, 0.3, 0.02);
        world.sendParticles(ParticleTypes.HAPPY_VILLAGER, p.x, p.y + 1.0, p.z, 4, 0.35, 0.4, 0.35, 0);
        world.playSound(null, p.x, p.y, p.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.6f, 1.2f + world.random.nextFloat() * 0.3f);
    }

    /** Selftest: is an arrival effect allowed for that hall at that tick (same rule as onArrival, without playing it)? */
    static boolean effectReady(long baseKey, long now) {
        long last = EFFECT_AT.getOrDefault(baseKey, Long.MIN_VALUE);
        return last == Long.MIN_VALUE || now - last < 0 || now - last >= EFFECT_COOLDOWN;
    }

    /** Selftest: records an arrival effect of that hall at that tick (as onArrival does when it plays one). */
    static void markEffect(long baseKey, long now) {
        EFFECT_AT.put(baseKey, now);
    }

    /** Selftest cleanup: forgets the hall's last arrival effect. */
    static void forgetEffect(long baseKey) {
        EFFECT_AT.remove(baseKey);
    }

    /**
     * Smallest even side that still holds ALL of the shop's halls (0 = no hall to keep: none registered, broken, or
     * already outside the area). A hall whose chunk is not loaded counts as intact.
     */
    public static int sideNeeded(ServerLevel world, ShopZones.Zone z) {
        int far = 0;
        boolean any = false;
        for (HallRegistry.Entry e : countedList(world, z)) {
            any = true;
            HallShape sh = e.shape();
            for (int[] c : new int[][]{{0, 0}, {sh.sideX - 1, 0}, {0, sh.sideZ - 1}, {sh.sideX - 1, sh.sideZ - 1}}) {
                BlockPos p = e.base().offset(sh.offset(c[0], 0, c[1], e.facing()));
                far = Math.max(far, Math.max(Math.abs(p.getX() - z.core.getX()), Math.abs(p.getZ() - z.core.getZ())));
            }
        }
        return any ? far * 2 : 0;
    }

    /** 1.4.0 (H): the Manager Glasses / phone data of the shop's halls (zone sync, owner and partners only). */
    public static void putInfo(CompoundTag ex, ServerLevel world, ShopZones.Zone z) {
        ex.putInt("halls", counted(world, z));
        ex.putInt("halls_working", working(world, z).size());
        ex.putInt("halls_max", LateGameConfig.INSTANCE.hallMaxPerShop);
        ex.putInt("hall_arrivals", HallRegistry.get(world).arrivalsOn(z.id, world.getDayTime() / 24000));
    }

    /** Right-click on the hall: whether it works for its shop (with the shop's hall count, e.g. "2/4"), and why not. */
    static void describe(ServerLevel world, ServerPlayer sp, BlockPos base) {
        ShopZones.Zone z = ShopZones.get(world).at(base);
        HallRegistry.Entry mine = null;
        if (z != null) for (HallRegistry.Entry e : HallRegistry.get(world).of(z.id)) if (e.base().equals(base)) mine = e;
        LateGameConfig c = LateGameConfig.INSTANCE;
        if (mine == null) {
            sp.displayClientMessage(Component.translatable("tcgshop.hall.info.idle").withStyle(ChatFormatting.YELLOW), false);
            return;
        }
        List<HallRegistry.Entry> work = working(world, z);
        String count = counted(world, z) + "/" + c.hallMaxPerShop;
        if (work.contains(mine)) {
            int bonusHalls = Math.min(work.size(), c.hallBonusMaxHalls);
            sp.displayClientMessage(Component.translatable("tcgshop.hall.info.working", z.ownerName, Math.round(c.hallArrivalBonus * bonusHalls * 100) + "%",
                    Math.round(c.hallSpawnShare * 100) + "%", count).withStyle(ChatFormatting.GOLD), false);
        } else if (intact(world, mine) && inside(z, mine) && !z.dormant) {
            sp.displayClientMessage(Component.translatable("tcgshop.hall.info.second", count).withStyle(ChatFormatting.YELLOW), false);
        } else {
            sp.displayClientMessage(Component.translatable("tcgshop.hall.info.idle").withStyle(ChatFormatting.YELLOW), false);
        }
    }
}
