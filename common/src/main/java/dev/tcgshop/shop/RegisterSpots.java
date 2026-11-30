package dev.tcgshop.shop;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;

/**
 * 1.1 (staff update): where people stand around a cash register.
 *
 * Before, the queue always formed on the side the register's FACING points to, at the register's own height, and the
 * cashier stood on the other side. But FACING points at whoever placed the block, so a register placed from behind the
 * counter put the queue behind the counter (on the cashier's side), and a register standing on a counter put every
 * queue spot in mid-air: none of them counted as "standable", the whole queue collapsed onto one spot and only the
 * customer who happened to reach it could be served. Here the customer side is the more open one (the counter's back is
 * usually a narrow aisle against a wall) and every spot is moved down to the floor (a register on a counter, slabs,
 * carpets).
 *
 * 1.2 (checkout update): the queue never climbs. Spots are only searched at the register's level or below (a counter in
 * front of a floor register no longer turns its top into "the floor"), and {@link #noStand} tells the customers'
 * pathfinding (CustomerEntity.ShopNodeEvaluator) which cells are the register, shop furniture or the top of the
 * register's own counter, so they walk around them and pay from the floor, up to ~1.5 blocks away.
 *
 * The register's counter is found by shape, never by height alone: the solid blocks connected to the register (the block
 * it stands on, the blocks beside it) at the same height, within 4 blocks, leaving out anything that is part of a 3x3
 * solid area (a raised floor, a stage or a platform is a floor, not a counter). Every register's queue spots are always
 * allowed, so a second register on a raised section keeps its queue.
 */
public final class RegisterSpots {
    private RegisterSpots() {}

    /** Can a person stand at p (two free blocks with something solid underneath)? */
    public static boolean standable(ServerLevel w, BlockPos p) {
        BlockState below = w.getBlockState(p.below());
        return !w.getBlockState(p).blocksMotion() && !w.getBlockState(p.above()).blocksMotion()
                && (below.blocksMotion() || below.isFaceSturdy(w, p.below(), Direction.UP));
    }

    /** The standable spot at p's column closest to p's height (same height, then 1-2 below, then 1 above), or null. */
    @Nullable
    public static BlockPos floorNear(ServerLevel w, BlockPos p) {
        for (int dy : new int[]{0, -1, -2, 1}) {
            BlockPos q = p.offset(0, dy, 0);
            if (standable(w, q)) return q.immutable();
        }
        return null;
    }

    /** 1.2: like floorNear but never above p (same height, then 1-2 below): queue spots never climb onto a counter. */
    @Nullable
    private static BlockPos queueFloor(ServerLevel w, BlockPos p) {
        for (int dy : new int[]{0, -1, -2}) {
            BlockPos q = p.offset(0, dy, 0);
            if (standable(w, q) && !onFurniture(w, q)) return q.immutable();
        }
        return null;
    }

    /** 1.2: is q in or right on top of shop furniture with a collision box (register, displays, play table, detector)? */
    public static boolean onFurniture(BlockGetter w, BlockPos q) {
        return furniture(w, q) || furniture(w, q.below());
    }

    private static boolean furniture(BlockGetter w, BlockPos q) {
        BlockState s = w.getBlockState(q);
        Block b = s.getBlock();
        return b instanceof ShopFurniture && !(b instanceof DecorBlocks.PosterBlock) && !s.getCollisionShape(w, q).isEmpty();
    }

    // ------------------------------------------------------------------ 1.2: where customers may not stand

    /**
     * A register, the floor level its customers stand on (its front spot's height) and the cells (feet positions, as
     * BlockPos longs) customers may not stand in because they are the top of this register's counter.
     */
    public record RegInfo(BlockPos pos, int floorY, Set<Long> blocked) {}

    /**
     * size: the zone size the list was built for (a core upgrade grows the zone: rebuilt at once); complete: every chunk
     * of the zone was loaded (an incomplete list is kept only 1 s, and registersNear does not trust it).
     */
    private record Cached(long at, int size, boolean complete, List<RegInfo> regs) {}
    private static final Map<UUID, Cached> CACHE = new HashMap<>();

    /**
     * The registers of a shop and their customer floor level, from the block entities of its loaded chunks (never loads
     * chunks). Cached for 5 s per shop: the pathfinding asks for it on every path.
     */
    public static List<RegInfo> registers(ServerLevel w, ShopZones.Zone z) {
        return cached(w, z).regs();
    }

    private static Cached cached(ServerLevel w, ShopZones.Zone z) {
        long now = w.getGameTime();
        Cached c = CACHE.get(z.id);
        if (c != null && c.size() == z.size() && now >= c.at() && now - c.at() < (c.complete() ? 100 : 20)) return c;
        boolean complete = true;
        List<RegInfo> out = new ArrayList<>();
        int half = z.size() / 2;
        int cx0 = (z.core.getX() - half) >> 4, cx1 = (z.core.getX() + half) >> 4, cz0 = (z.core.getZ() - half) >> 4, cz1 = (z.core.getZ() + half) >> 4;
        for (int cx = cx0; cx <= cx1; cx++)
            for (int cz = cz0; cz <= cz1; cz++) {
                LevelChunk ch = w.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) { complete = false; continue; }
                for (BlockEntity be : ch.getBlockEntities().values())
                    if (z.contains(be.getBlockPos()) && be.getBlockState().is(TcgBlocks.CASH_REGISTER)) {
                        BlockPos reg = be.getBlockPos().immutable();
                        Layout l = layout(w, reg);
                        out.add(new RegInfo(reg, l.floorY(), l.tops()));
                    }
            }
        // every register's queue stays walkable, whatever another register's counter rule says (a register on a raised
        // section next to a floor register)
        if (!out.isEmpty()) {
            Set<Long> queue = new HashSet<>();
            for (RegInfo r : out) {
                // 1.4.0 (O, B3): one line per register (queueSpot(k) is always a prefix of the full line), kept for the
                // checkout's queueSpotCached as well
                List<BlockPos> line = line(w, r.pos());
                LINES.put(new LineKey(w.dimension(), r.pos().asLong()), new Line(now, line));
                for (int k = 0; k < 6; k++) queue.add(line.get(Math.min(k, line.size() - 1)).asLong());
            }
            List<RegInfo> fixed = new ArrayList<>(out.size());
            for (RegInfo r : out) {
                Set<Long> b = new HashSet<>(r.blocked());
                b.removeAll(queue);
                fixed.add(new RegInfo(r.pos(), r.floorY(), Set.copyOf(b)));
            }
            out = fixed;
        }
        if (CACHE.size() > 256) CACHE.clear();
        Cached made = new Cached(now, z.size(), complete, List.copyOf(out));
        CACHE.put(z.id, made);
        return made;
    }

    /** Forgets the cached registers and queue lines (a register placed, broken or turned; the selftest). */
    public static void invalidate() {
        CACHE.clear();
        LINES.clear();
    }

    /**
     * 1.4.0 (O, B3): the shop's registers within {@code |dx|, |dz| <= hr} and {@code |dy| <= vr} of {@code from}, in the
     * order {@code BlockPos.withinManhattan(from, hr, vr, hr)} visits them (Manhattan distance, then x, then y, then +z
     * before -z), from the cached {@link #registers} list instead of a block-by-block search of up to ~100k positions
     * (CustomerEntity.nearestRegister, EmployeeEntity.registerOf). Each one is checked to still be a register.
     */
    public static List<BlockPos> registersNear(ServerLevel w, ShopZones.Zone z, BlockPos from, int hr, int vr) {
        Cached c = cached(w, z);
        // some chunk of the zone was not loaded, so the cached list may miss registers there: the live block search
        // (which loads those chunks, like it always did), so a cashier spawned at a big shop's core finds every register
        if (!c.complete()) {
            List<BlockPos> live = new ArrayList<>();
            for (BlockPos p : BlockPos.withinManhattan(from, hr, vr, hr))
                if (z.contains(p) && w.getBlockState(p).is(TcgBlocks.CASH_REGISTER)) live.add(p.immutable());
            return live;
        }
        List<RegInfo> regs = c.regs();
        if (regs.isEmpty()) return List.of();
        List<BlockPos> out = new ArrayList<>(regs.size());
        for (RegInfo r : regs) {
            BlockPos p = r.pos();
            if (Math.abs(p.getX() - from.getX()) > hr || Math.abs(p.getY() - from.getY()) > vr || Math.abs(p.getZ() - from.getZ()) > hr) continue;
            if (!z.contains(p) || !w.getBlockState(p).is(TcgBlocks.CASH_REGISTER)) continue;
            out.add(p);
        }
        if (out.size() > 1) out.sort(manhattanOrder(from));
        return out;
    }

    /** 1.4.0 (O, B3): BlockPos.withinManhattan's visiting order around a center. */
    static java.util.Comparator<BlockPos> manhattanOrder(BlockPos c) {
        return (a, b) -> {
            int ax = a.getX() - c.getX(), ay = a.getY() - c.getY(), az = a.getZ() - c.getZ();
            int bx = b.getX() - c.getX(), by = b.getY() - c.getY(), bz = b.getZ() - c.getZ();
            int da = Math.abs(ax) + Math.abs(ay) + Math.abs(az), db = Math.abs(bx) + Math.abs(by) + Math.abs(bz);
            if (da != db) return Integer.compare(da, db);
            if (ax != bx) return Integer.compare(ax, bx);
            if (ay != by) return Integer.compare(ay, by);
            return Integer.compare(bz, az); // +z is visited before its mirror -z
        };
    }

    /** 1.4.0 (O, B3): a register's full queue line (up to 12 spots) and when it was worked out. */
    private record Line(long at, List<BlockPos> spots) {}
    private record LineKey(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, long pos) {}
    private static final Map<LineKey, Line> LINES = new HashMap<>();

    /**
     * 1.4.0 (O, B3): {@link #queueSpot} for the customers in line (asked every 5 ticks by each of them): the register's
     * full line is worked out once and kept for 5 s, like the register list ({@link #registers}) the queue already
     * follows; spot k is the same as queueSpot(k) would give (the line for k is always a prefix of the full line).
     * Cleared by {@link #invalidate} (a register placed, broken or turned).
     */
    public static BlockPos queueSpotCached(ServerLevel w, BlockPos reg, int k) {
        long now = w.getGameTime();
        LineKey key = new LineKey(w.dimension(), reg.asLong());
        Line l = LINES.get(key);
        if (l == null || now - l.at() >= 100 || now < l.at()) {
            if (LINES.size() > 1024) LINES.clear();
            l = new Line(now, line(w, reg));
            LINES.put(key, l);
        }
        List<BlockPos> line = l.spots();
        return line.get(Math.min(k, line.size() - 1));
    }

    /** 1.4.0 (O, B3): for the selftest: is a queue line cached for that register? */
    static boolean lineCached(ServerLevel w, BlockPos reg) { return LINES.containsKey(new LineKey(w.dimension(), reg.asLong())); }

    /**
     * 1.2: may a customer NOT stand with its feet in cell (x, y, z)? True for the register itself and anything on top of it,
     * any shop furniture (and its top), and the top of a register's own counter (see {@link #layout}): the counter pieces
     * a register stands on, and the counter pieces beside a register standing on the floor. A raised floor, a step or a
     * platform near a register is never part of it, and no register's queue spot ever is.
     */
    public static boolean noStand(BlockGetter w, BlockPos.MutableBlockPos m, int x, int y, int z, List<RegInfo> regs) {
        if (onFurniture(w, m.set(x, y, z))) return true;
        long key = BlockPos.asLong(x, y, z);
        for (RegInfo r : regs) if (r.blocked().contains(key)) return true;
        return false;
    }

    // ------------------------------------------------------------------ 1.2: the register's own counter

    /** How far (X/Z) from the register its counter is followed. */
    private static final int RUN_R = 4;
    /** Grid margin around the run area, so the 3x3 "floor area" test can look past its edge. */
    private static final int PAD = 2;
    private static final int GRID = 2 * (RUN_R + PAD) + 1;

    /** Motion-blocking cells at height y around reg ([i][j] = reg.x - RUN_R - PAD + i, reg.z - RUN_R - PAD + j). */
    private static boolean[][] solidGrid(BlockGetter w, BlockPos reg, int y) {
        boolean[][] g = new boolean[GRID][GRID];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int x0 = reg.getX() - RUN_R - PAD, z0 = reg.getZ() - RUN_R - PAD;
        for (int i = 0; i < GRID; i++)
            for (int j = 0; j < GRID; j++) g[i][j] = w.getBlockState(m.set(x0 + i, y, z0 + j)).blocksMotion();
        return g;
    }

    /** Is grid cell (i, j) inside a 3x3 all-solid square (a floor, stage or platform rather than a counter)? */
    private static boolean area(boolean[][] g, int i, int j) {
        for (int a = i - 2; a <= i; a++)
            for (int b = j - 2; b <= j; b++) {
                if (a < 0 || b < 0 || a + 2 >= GRID || b + 2 >= GRID) continue;
                boolean all = true;
                for (int u = a; u <= a + 2 && all; u++)
                    for (int v = b; v <= b + 2; v++) if (!g[u][v]) { all = false; break; }
                if (all) return true;
            }
        return false;
    }

    /**
     * The counter run at height y: solid blocks connected (sideways, same height) to the seed cells, within RUN_R of the
     * register, leaving out floor areas. Returned as BlockPos longs of the blocks themselves.
     */
    private static Set<Long> counterRun(BlockGetter w, BlockPos reg, int y, List<BlockPos> seeds) {
        boolean[][] g = solidGrid(w, reg, y);
        int x0 = reg.getX() - RUN_R - PAD, z0 = reg.getZ() - RUN_R - PAD;
        Set<Long> out = new HashSet<>();
        boolean[][] seen = new boolean[GRID][GRID];
        ArrayDeque<int[]> todo = new ArrayDeque<>();
        for (BlockPos s : seeds) {
            int i = s.getX() - x0, j = s.getZ() - z0;
            if (s.getY() == y && i >= 0 && j >= 0 && i < GRID && j < GRID) todo.add(new int[]{i, j});
        }
        while (!todo.isEmpty()) {
            int[] c = todo.poll();
            int i = c[0], j = c[1];
            if (i < PAD || j < PAD || i >= GRID - PAD || j >= GRID - PAD || seen[i][j]) continue;
            seen[i][j] = true;
            if (!g[i][j] || area(g, i, j)) continue;
            out.add(BlockPos.asLong(x0 + i, y, z0 + j));
            todo.add(new int[]{i + 1, j});
            todo.add(new int[]{i - 1, j});
            todo.add(new int[]{i, j + 1});
            todo.add(new int[]{i, j - 1});
        }
        return out;
    }

    /** The pay spot, the customers' floor level and the feet cells on top of the register's own counter. */
    private record Layout(@Nullable BlockPos front, int floorY, Set<Long> tops) {}

    private static Layout layout(ServerLevel w, BlockPos reg) {
        // the register's support block's run (it stands on a counter) and the pieces beside it (it stands on the floor)
        Set<Long> support = counterRun(w, reg, reg.getY() - 1, List.of(reg.below()));
        List<BlockPos> sides = new ArrayList<>(4);
        for (Direction d : Direction.Plane.HORIZONTAL) sides.add(reg.relative(d));
        Set<Long> beside = counterRun(w, reg, reg.getY(), sides);
        BlockPos f = pickFront(w, reg, support, beside);
        int floorY = f == null ? reg.getY() : Math.min(reg.getY(), f.getY());
        Set<Long> tops = new HashSet<>();
        // a support run only counts when its top is above the customers' floor (a narrow floor strip is not a counter)
        if (reg.getY() - 1 >= floorY) for (long b : support) tops.add(BlockPos.offset(b, Direction.UP));
        for (long b : beside) tops.add(BlockPos.offset(b, Direction.UP));
        if (f != null) tops.remove(f.asLong());
        return new Layout(f, floorY, Set.copyOf(tops));
    }

    /**
     * The first floor spot on the customer side (1-3 blocks out), skipping a spot that stands on the register's own counter
     * when lower floor follows further out (a 2-deep counter, the inner corner of an L counter).
     */
    @Nullable
    private static BlockPos pickFront(ServerLevel w, BlockPos reg, Set<Long> support, Set<Long> beside) {
        Direction d = customerSide(w, reg);
        BlockPos[] spots = new BlockPos[3];
        for (int k = 1; k <= 3; k++) spots[k - 1] = queueFloor(w, reg.relative(d, k));
        for (int k = 0; k < 3; k++) {
            BlockPos p = spots[k];
            if (p == null) continue;
            long under = p.below().asLong();
            if (support.contains(under) || beside.contains(under)) {
                boolean lower = false;
                for (int q = k + 1; q < 3; q++) if (spots[q] != null && spots[q].getY() < p.getY()) lower = true;
                if (lower) continue;
            }
            return p;
        }
        return null;
    }

    private static Direction facing(ServerLevel w, BlockPos reg) {
        BlockState s = w.getBlockState(reg);
        return s.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? s.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
    }

    /** Free floor cells in a 3-wide, 5-deep area on side d of the register (how open that side is). */
    private static int openness(ServerLevel w, BlockPos reg, Direction d) {
        int n = 0;
        Direction side = d.getClockWise();
        for (int k = 1; k <= 5; k++)
            for (int s = -1; s <= 1; s++)
                if (floorNear(w, reg.relative(d, k).relative(side, s)) != null) n++;
        return n;
    }

    /** The side customers queue on: the register's facing, unless the opposite side is clearly more open. */
    public static Direction customerSide(ServerLevel w, BlockPos reg) {
        Direction f = facing(w, reg);
        int a = openness(w, reg, f), b = openness(w, reg, f.getOpposite());
        return b > a + 1 ? f.getOpposite() : f;
    }

    /** Where the first customer stands to pay (the floor in front of the register on the customer side), or null. */
    @Nullable
    public static BlockPos front(ServerLevel w, BlockPos reg) {
        return layout(w, reg).front();
    }

    /** Where a cashier works: behind the register (the side away from the customers), on the floor. */
    public static BlockPos cashierPost(ServerLevel w, BlockPos reg) {
        Direction back = customerSide(w, reg).getOpposite();
        BlockPos p = floorNear(w, reg.relative(back));
        if (p == null) p = floorNear(w, reg.relative(back, 2));
        if (p == null) p = floorNear(w, reg.relative(back.getClockWise()));
        if (p == null) p = floorNear(w, reg.relative(back.getCounterClockWise()));
        return p != null ? p : reg.above().immutable();
    }

    /** Is p on the customers' side of the register (never behind the counter with the cashier)? */
    private static boolean ahead(BlockPos p, BlockPos reg, Direction d) {
        return (p.getX() - reg.getX()) * d.getStepX() + (p.getZ() - reg.getZ()) * d.getStepZ() >= 1;
    }

    /**
     * The queue: spot 0 at the counter, the rest one behind another moving away from the register (turning to a side at
     * walls and furniture); when the line is blocked it keeps filling the free floor around it, so two customers never
     * share a spot. Up to 12 spots; spot k beyond the end returns the last one.
     */
    public static BlockPos queueSpot(ServerLevel w, BlockPos reg, int k) {
        List<BlockPos> line = line(w, reg, k);
        return line.get(Math.min(k, line.size() - 1));
    }

    /** 1.4.0 (O, B3): the full queue line (what queueSpot walks for k = 11; every shorter line is a prefix of it). */
    private static List<BlockPos> line(ServerLevel w, BlockPos reg) {
        return List.copyOf(line(w, reg, 11));
    }

    /** The queue line built until it has more than k spots (or 12, or it is blocked); a one-spot line without a front. */
    private static List<BlockPos> line(ServerLevel w, BlockPos reg, int k) {
        BlockPos first = front(w, reg);
        if (first == null) return List.of(reg.relative(customerSide(w, reg)).immutable());
        Direction d = customerSide(w, reg);
        List<BlockPos> line = new ArrayList<>();
        line.add(first);
        BlockPos cur = first;
        Direction[] prefs = {d, d.getClockWise(), d.getCounterClockWise()};
        while (line.size() <= k && line.size() < 12) {
            BlockPos next = null;
            for (Direction dir : prefs) {
                BlockPos n = queueFloor(w, cur.relative(dir));
                if (n != null && Math.abs(n.getY() - cur.getY()) <= 1 && !line.contains(n) && ahead(n, reg, d)) { next = n; break; }
            }
            if (next == null) { // blocked: any free floor next to the line (closest to its end first)
                outer:
                for (int i = line.size() - 1; i >= 0; i--)
                    for (Direction dir : Direction.Plane.HORIZONTAL) {
                        BlockPos n = queueFloor(w, line.get(i).relative(dir));
                        if (n != null && Math.abs(n.getY() - line.get(i).getY()) <= 1 && !line.contains(n) && ahead(n, reg, d)) { next = n; break outer; }
                    }
            }
            if (next == null) break;
            line.add(next);
            cur = next;
        }
        return line;
    }
}
