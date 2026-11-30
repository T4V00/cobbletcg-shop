package dev.tcgshop.shop;

import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.entity.TcgEntities;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * 1.2 (group A: customers and checkout) selftest "checkout": builds a floating shop floor near spawn and runs the real
 * customer AI tick by tick (no players, no cashier: the owner's register rings them up on its own):
 *  · "no stand" cells: the register, a counter top next to a register on a counter and beside a floor register;
 *  · three customers pay at a register on the floor, on a counter, on the floor in line with counter pieces, and on the
 *    back row of a 2-deep counter (one of them starting behind the counter, so it has to walk around it): all pay, NONE
 *    ever stands on the register or the counter, each pays within ~1.5 blocks of the register (from the floor past the
 *    front row on the 2-deep counter) and heads out right away (state LEAVE at once, walking away);
 *  · raised floor: a floor register with counter pieces next to a raised platform holding a second register: the
 *    platform and the second register's queue stay walkable, the first register's counter does not;
 *  · smell: a wall freshener sweep freshens every smelly customer inside the shop (not one outside) using one charge of
 *    the fullest can, nothing when nobody smells, and the deodorant spray's cloud freshens them with no freshener at all.
 * Everything it creates is removed again.
 */
public final class CheckoutSelfTest {
    private CheckoutSelfTest() {}

    private enum Layout { FLOOR, COUNTER, FLOOR_IN_COUNTER, DEEP_COUNTER }

    public static void run(ServerLevel w, BlockPos near) {
        BlockPos origin = near.offset(0, 85, 0);
        List<Entity> spawned = new ArrayList<>();
        ShopZones zones = ShopZones.get(w);
        ShopZones.Zone z = new ShopZones.Zone(UUID.randomUUID(), UUID.randomUUID(), "selftest-checkout", origin, ShopTier.STONE.rank());
        zones.add(z);
        try {
            StringBuilder log = new StringBuilder();
            List<String> problems = new ArrayList<>();
            for (Layout l : Layout.values()) { // every layout runs, then all problems are reported together
                Result r = checkoutRun(w, z, origin, l, spawned);
                log.append(l).append(": paid ").append(r.paid).append("/3, worst reach ").append(String.format(java.util.Locale.ROOT, "%.2f", r.maxReach))
                        .append(", slowest pay ").append(r.slowest).append(" ticks, left ").append(r.leftOk).append("/3; ");
                if (r.climbed != null) problems.add(l + ": a customer stood on the register or the counter: " + r.climbed);
                if (r.paid < 3) problems.add(l + ": only " + r.paid + "/3 customers paid");
                // the 2-deep counter's pay spot is 2 blocks out (past the front row): it pays within 1 block of that spot
                double maxOk = l == Layout.DEEP_COUNTER ? 3.0 : CustomerEntity.CHECKOUT_REACH + 0.6;
                if (r.maxReach > maxOk) problems.add(l + ": paid too far from the register: " + r.maxReach);
                if (r.leftOk < 3) problems.add(l + ": a customer did not head out right after paying");
            }
            TcgShop.LOGGER.info("[selftest] checkout: {}", log);
            if (!problems.isEmpty()) throw new IllegalStateException(String.join(" | ", problems));
            TcgShop.LOGGER.info("[selftest] checkout: raised floor {}", raisedRun(w, z, origin));
            String smell = smellRun(w, z, origin, spawned);
            TcgShop.LOGGER.info("[selftest] checkout: smell {}", smell);
        } finally {
            for (Entity e : spawned) if (!e.isRemoved()) e.discard();
            clear(w, origin, 13);
            zones.remove(z);
            RegisterSpots.invalidate();
            Cleanliness.reset();
        }
    }

    private record Result(int paid, double maxReach, int slowest, int leftOk, String climbed) {}

    /** Builds the layout, queues 3 customers and ticks them until they paid and walked off. */
    private static Result checkoutRun(ServerLevel w, ShopZones.Zone z, BlockPos o, Layout layout, List<Entity> spawned) {
        clear(w, o, 13);
        floor(w, o, 13);
        RegisterSpots.invalidate(); // the game time does not move during the selftest: the 5 s cache would keep the last layout
        boolean onCounter = layout == Layout.COUNTER || layout == Layout.DEEP_COUNTER;
        BlockPos reg = o.offset(0, onCounter ? 2 : 1, -2);
        if (onCounter)
            for (int dx = -3; dx <= 3; dx++) w.setBlockAndUpdate(o.offset(dx, 1, -2), Blocks.SMOOTH_STONE.defaultBlockState());
        if (layout == Layout.DEEP_COUNTER) // a second row on the customer side: the register stands on the back row
            for (int dx = -3; dx <= 3; dx++) w.setBlockAndUpdate(o.offset(dx, 1, -1), Blocks.SMOOTH_STONE.defaultBlockState());
        if (layout == Layout.FLOOR_IN_COUNTER)
            for (int dx = -3; dx <= 3; dx++) if (dx != 0) w.setBlockAndUpdate(o.offset(dx, 1, -2), Blocks.SMOOTH_STONE.defaultBlockState());
        w.setBlockAndUpdate(reg, TcgBlocks.CASH_REGISTER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
        // pure "no stand" checks for this layout
        List<RegisterSpots.RegInfo> regs = RegisterSpots.registers(w, z);
        if (regs.size() != 1) throw new IllegalStateException(layout + ": registers found " + regs.size());
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        if (!RegisterSpots.noStand(w, m, reg.getX(), reg.getY(), reg.getZ(), regs)) throw new IllegalStateException(layout + ": the register cell is standable");
        if (!RegisterSpots.noStand(w, m, reg.getX(), reg.getY() + 1, reg.getZ(), regs)) throw new IllegalStateException(layout + ": the register top is standable");
        if (layout != Layout.FLOOR && !RegisterSpots.noStand(w, m, o.getX() + 2, o.getY() + 2, o.getZ() - 2, regs))
            throw new IllegalStateException(layout + ": the counter top is standable");
        if (layout == Layout.DEEP_COUNTER) for (int dx : new int[]{0, 2})
            if (!RegisterSpots.noStand(w, m, o.getX() + dx, o.getY() + 2, o.getZ() - 1, regs))
                throw new IllegalStateException(layout + ": the front row's top is standable at dx " + dx);
        if (RegisterSpots.noStand(w, m, o.getX() + 2, o.getY() + 1, o.getZ() + 3, regs))
            throw new IllegalStateException(layout + ": the shop floor is a no-stand cell");
        BlockPos front = RegisterSpots.front(w, reg);
        if (front == null || front.getY() != o.getY() + 1) throw new IllegalStateException(layout + ": the pay spot is not on the floor: " + front);
        if (RegisterSpots.noStand(w, m, front.getX(), front.getY(), front.getZ(), regs)) throw new IllegalStateException(layout + ": the pay spot is a no-stand cell");
        for (int k = 0; k < 3; k++) {
            BlockPos q = RegisterSpots.queueSpot(w, reg, k);
            if (q.getY() != o.getY() + 1) throw new IllegalStateException(layout + ": queue spot " + k + " is not on the floor: " + q);
        }

        List<CustomerEntity> queue = new ArrayList<>();
        double[][] starts = layout == Layout.FLOOR ? new double[][]{{-3, 6}, {0, 7}, {3, 6}} : new double[][]{{0, -5}, {-3, 6}, {3, 6}};
        for (double[] s : starts) {
            CustomerEntity c = TcgEntities.CUSTOMER.create(w);
            if (c == null) throw new IllegalStateException("no customer type");
            c.moveTo(o.getX() + 0.5 + s[0], o.getY() + 1, o.getZ() + 0.5 + s[1], 0, 0);
            c.debugCheckout(z, new ItemStack(Items.PAPER), 100, reg);
            w.addFreshEntity(c);
            spawned.add(c);
            queue.add(c);
        }
        int n = queue.size();
        int[] paidAt = new int[n];
        double[] reach = new double[n], startDist = new double[n];
        boolean[] leftOk = new boolean[n];
        java.util.Arrays.fill(paidAt, -1);
        String climbed = null;
        double top = o.getY() + 1.45; // the floor's top is o.y + 1: a register top is o.y + 1.69, a counter top o.y + 2
        int t;
        for (t = 0; t < 2400; t++) {
            for (int i = 0; i < n; i++) {
                CustomerEntity c = queue.get(i);
                if (c.isRemoved()) continue;
                w.tickNonPassenger(c);
                if (c.isRemoved()) continue;
                if (climbed == null && (c.getY() > top || c.onCounter(w, z)))
                    climbed = "customer " + i + " at " + String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f", c.getX(), c.getY(), c.getZ()) + " (" + c.debugState() + ")";
                if (paidAt[i] < 0 && !c.debugInQueue()) {
                    paidAt[i] = t;
                    double dx = reg.getX() + 0.5 - c.getX(), dz = reg.getZ() + 0.5 - c.getZ();
                    reach[i] = Math.sqrt(dx * dx + dz * dz);
                    startDist[i] = reach[i];
                    if (!c.debugLeaving()) TcgShop.LOGGER.info("[selftest] checkout: customer {} did not leave after paying: {}", i, c.debugState());
                    leftOk[i] = c.debugLeaving(); // must be on its way out on the very tick it paid (no chair, no second browse)
                }
                if (paidAt[i] >= 0 && leftOk[i] && t - paidAt[i] == 200) {
                    double dx = reg.getX() + 0.5 - c.getX(), dz = reg.getZ() + 0.5 - c.getZ();
                    if (Math.sqrt(dx * dx + dz * dz) < startDist[i] + 4) {
                        TcgShop.LOGGER.info("[selftest] checkout: customer {} lingered after paying: {}", i, c.debugState());
                        leftOk[i] = false;
                    }
                }
            }
            boolean done = true;
            for (int i = 0; i < n; i++) if (paidAt[i] < 0 || (leftOk[i] && t - paidAt[i] < 200 && !queue.get(i).isRemoved())) done = false;
            if (done) break;
        }
        int paid = 0, ok = 0, slowest = 0;
        double maxReach = 0;
        for (int i = 0; i < n; i++) {
            if (paidAt[i] >= 0) { paid++; slowest = Math.max(slowest, paidAt[i]); maxReach = Math.max(maxReach, reach[i]); }
            if (leftOk[i]) ok++;
        }
        if (paid < n || climbed != null)
            for (int i = 0; i < n; i++) TcgShop.LOGGER.info("[selftest] checkout: {} customer {} {}", layout, i, queue.get(i).debugState());
        for (CustomerEntity c : queue) c.discard();
        return new Result(paid, maxReach, slowest, ok, climbed);
    }

    /**
     * Register A on the floor with counter pieces beside it; right next to it a raised 5x7 platform (one block up) with
     * register B on it. A's counter top is no-stand; the platform, B's pay spot and B's queue are not (before, any solid
     * block within 4 blocks of A with its top above A's floor was a wall).
     */
    private static String raisedRun(ServerLevel w, ShopZones.Zone z, BlockPos o) {
        clear(w, o, 13);
        floor(w, o, 13);
        for (int dx = -3; dx <= 3; dx++) if (dx != 0) w.setBlockAndUpdate(o.offset(dx, 1, -2), Blocks.SMOOTH_STONE.defaultBlockState());
        for (int dx = 3; dx <= 7; dx++)
            for (int dz = -4; dz <= 2; dz++) w.setBlockAndUpdate(o.offset(dx, 1, dz), Blocks.STONE.defaultBlockState());
        BlockPos a = o.offset(0, 1, -2), b = o.offset(4, 2, -2);
        for (BlockPos r : new BlockPos[]{a, b})
            w.setBlockAndUpdate(r, TcgBlocks.CASH_REGISTER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
        RegisterSpots.invalidate();
        List<RegisterSpots.RegInfo> regs = RegisterSpots.registers(w, z);
        if (regs.size() != 2) throw new IllegalStateException("raised floor: registers found " + regs.size());
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        if (!RegisterSpots.noStand(w, m, o.getX() - 2, o.getY() + 2, o.getZ() - 2, regs))
            throw new IllegalStateException("raised floor: register A's counter top is standable");
        BlockPos fb = RegisterSpots.front(w, b);
        if (fb == null || fb.getY() != o.getY() + 2) throw new IllegalStateException("raised floor: B's pay spot is not on the platform: " + fb);
        int checked = 0;
        for (int k = 0; k < 3; k++) {
            BlockPos q = RegisterSpots.queueSpot(w, b, k);
            if (RegisterSpots.noStand(w, m, q.getX(), q.getY(), q.getZ(), regs))
                throw new IllegalStateException("raised floor: B's queue spot " + k + " " + q + " is a no-stand cell");
            checked++;
        }
        for (int dx = 3; dx <= 7; dx++)
            for (int dz = -1; dz <= 2; dz++)
                if (RegisterSpots.noStand(w, m, o.getX() + dx, o.getY() + 2, o.getZ() + dz, regs))
                    throw new IllegalStateException("raised floor: platform cell " + dx + "," + dz + " is a no-stand cell");
        BlockPos fa = RegisterSpots.front(w, a);
        if (fa == null || fa.getY() != o.getY() + 1) throw new IllegalStateException("raised floor: A's pay spot is not on the floor: " + fa);
        return "A's counter blocked, platform and B's " + checked + " queue spots walkable";
    }

    /** Fresheners and the spray cloud freshen every smelly customer inside the shop. */
    private static String smellRun(ServerLevel w, ShopZones.Zone z, BlockPos o, List<Entity> spawned) {
        clear(w, o, 13);
        floor(w, o, 13);
        Cleanliness.reset();
        List<CustomerEntity> in = new ArrayList<>();
        for (int i = 0; i < 3; i++) in.add(smelly(w, z, o.offset(-4 + i * 4, 1, 3), spawned));
        CustomerEntity out = smelly(w, z, o.offset(z.size() / 2 + 4, 1, 0), spawned); // outside the shop
        // nothing to clean with: nobody is freshened
        if (Cleanliness.deodorizeTick(w, z) != 0 || !in.get(0).isSmelly()) throw new IllegalStateException("customers freshened without a freshener or spray");
        // two fresheners on a wall: the fullest one pays one charge per sweep
        BlockPos fa = o.offset(-2, 2, -4), fb = o.offset(2, 2, -4);
        for (BlockPos f : new BlockPos[]{fa, fb}) {
            w.setBlockAndUpdate(f.south(), Blocks.STONE.defaultBlockState()); // the wall behind (the freshener faces north)
            w.setBlockAndUpdate(f, CleanBlocks.WALL_FRESHENER.defaultBlockState().setValue(WallFreshenerBlock.FACING, Direction.NORTH));
        }
        if (!(w.getBlockEntity(fa) instanceof WallFreshenerBlock.FreshenerEntity a) || !(w.getBlockEntity(fb) instanceof WallFreshenerBlock.FreshenerEntity b))
            throw new IllegalStateException("no freshener block entity");
        a.setCharges(50);
        b.setCharges(100);
        int cleaned = Cleanliness.deodorizeTick(w, z);
        for (CustomerEntity c : in) if (c.isSmelly()) throw new IllegalStateException("a smelly customer inside the shop was not freshened");
        if (!out.isSmelly()) throw new IllegalStateException("a customer outside the shop was freshened");
        int cost = CleanConfig.INSTANCE.freshenerCustomerCharge;
        if (cleaned != 3 || a.charges() != 50 || b.charges() != 100 - cost)
            throw new IllegalStateException("freshener sweep: cleaned " + cleaned + ", charges " + a.charges() + "/" + b.charges());
        // nobody smells any more: no charge used
        Cleanliness.deodorizeTick(w, z);
        if (b.charges() != 100 - cost || a.charges() != 50) throw new IllegalStateException("a sweep with nobody smelly used charges");
        // the spray cloud, with no freshener at all
        w.removeBlock(fa, false);
        w.removeBlock(fb, false);
        for (CustomerEntity c : in) c.debugSmelly();
        int cloud = 0;
        if (CleanConfig.INSTANCE.sprayCloudSeconds > 0) {
            Cleanliness.sprayCloud(w, z);
            cloud = Cleanliness.deodorizeTick(w, z);
            if (cloud != 3) throw new IllegalStateException("the spray cloud freshened " + cloud + "/3 customers");
        }
        return "freshener sweep " + cleaned + "/3 for " + cost + " charge(s), spray cloud " + cloud + "/3, outside untouched";
    }

    private static CustomerEntity smelly(ServerLevel w, ShopZones.Zone z, BlockPos at, List<Entity> spawned) {
        CustomerEntity c = TcgEntities.CUSTOMER.create(w);
        if (c == null) throw new IllegalStateException("no customer type");
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        c.debugCheckout(z, new ItemStack(Items.PAPER), 100, null);
        c.debugSmelly();
        w.addFreshEntity(c);
        spawned.add(c);
        return c;
    }

    private static void floor(ServerLevel w, BlockPos o, int r) {
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) w.setBlockAndUpdate(o.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
    }

    private static void clear(ServerLevel w, BlockPos o, int r) {
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++)
                for (int dy = 0; dy <= 4; dy++) w.setBlockAndUpdate(o.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
    }
}
