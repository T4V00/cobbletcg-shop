package dev.tcgshop.world.prefab;

import dev.tcgshop.EconomyConfig;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.difficulty.Difficulty;
import dev.tcgshop.shop.DisplayKind;
import dev.tcgshop.shop.ShopCoreBlock;
import dev.tcgshop.shop.ShopCoreSelfTest;
import dev.tcgshop.shop.ShopDisplayBlock;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.ShopOpenClose;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.ShopTier;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.world.build.TickBuilder;
import dev.tcgshop.world.design.StructureDesign;
import dev.tcgshop.world.protect.ProtectedBoxes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * 1.9.0 selftest "prefabs": the 3 designs load and make sense (sizes, core marker at the anchor, doors, every fixture known,
 * its footprint free and inside the design, the building inside the tier's zone in every facing), the kit prices follow the
 * formula and reach the shop price list, the plan puts the door toward the player, the one-shop rule and the relocation
 * key, the TickBuilder retry / give-up rules (the queue the mansion now runs in), and a real stone build drained right
 * away: fixtures owned by the buyer, the site protected while it runs, then the core hand-over creating the Stone zone.
 * Everything it places is removed again. Returns a summary; FAIL lines are logged.
 */
public final class PrefabSelfTest {
    private PrefabSelfTest() {}

    private static int fails;

    private static void check(boolean ok, String what) {
        if (ok) return;
        fails++;
        TcgShop.LOGGER.error("[selftest] prefabs FAIL: {}", what);
    }

    public static String run(ServerLevel world, BlockPos base) {
        fails = 0;
        StringBuilder out = new StringBuilder();
        try {
            designs(out);
            prices(out);
            plan();
            oneShopRule(world, base);
            tickBuilder(world);
            build(world, base, out);
        } catch (Throwable t) {
            fails++;
            TcgShop.LOGGER.error("[selftest] prefabs FAIL: exception", t);
        }
        out.append(fails == 0 ? "OK" : fails + " FAIL");
        return out.toString();
    }

    // ------------------------------------------------------------------ designs

    private static void designs(StringBuilder out) {
        int[][] max = {{18, 8, 16}, {30, 10, 26}, {36, 12, 32}};
        for (PrefabShops.Kit k : PrefabShops.Kit.values()) {
            StructureDesign d = k.design();
            check(d != null, k + ": design missing");
            if (d == null) continue;
            int[] m = max[k.ordinal()];
            check("prefab".equals(d.kind), k + ": kind " + d.kind);
            check(d.w == m[0] && d.h <= m[1] && d.d == m[2], k + ": size " + d.w + "x" + d.h + "x" + d.d);
            List<StructureDesign.Marker> core = d.markers("core");
            check(core.size() == 1 && core.get(0).x() == d.ax && core.get(0).y() == d.ay && core.get(0).z() == d.az, k + ": core marker != anchor");
            check(!d.markers("door").isEmpty(), k + ": no door");
            Set<Long> statics = new HashSet<>();
            for (int i = 0; i + 3 < d.blocks.length; i += 4) statics.add(BlockPos.asLong(d.blocks[i], d.blocks[i + 1], d.blocks[i + 2]));
            check(!statics.contains(BlockPos.asLong(d.ax, d.ay, d.az)), k + ": a block on the core cell");
            Set<Long> taken = new HashSet<>();
            int n = 0;
            for (StructureDesign.Marker x : d.markers("display")) {
                n++;
                Block b = PrefabShops.fixtureBlock(x.kind());
                check(b != null, k + ": unknown fixture " + x.kind());
                List<BlockPos> cells = new ArrayList<>();
                if (b instanceof ShopDisplayBlock sdb) {
                    DisplayKind dk = sdb.kind;
                    for (int p = 0; p < dk.parts(); p++) cells.add(dk.partPos(new BlockPos(x.x(), x.y(), x.z()), x.facing(), p));
                } else cells.add(new BlockPos(x.x(), x.y(), x.z()));
                for (BlockPos c : cells) {
                    check(c.getX() >= 0 && c.getY() >= 1 && c.getZ() >= 0 && c.getX() < d.w && c.getY() < d.h && c.getZ() < d.d, k + ": " + x.kind() + " leaves the design at " + c);
                    check(!statics.contains(c.asLong()), k + ": " + x.kind() + " inside a block at " + c);
                    check(taken.add(c.asLong()), k + ": fixtures overlap at " + c);
                }
            }
            // the building stays inside the tier's zone (centred on the core) whatever the facing
            for (Direction f : Direction.Plane.HORIZONTAL) {
                BlockPos core0 = new BlockPos(1000, 70, -500);
                AABB b = d.box(core0, f), z = ShopZones.boxFor(core0, k.tier.size, k.tier.up);
                check(b.minX >= z.minX && b.maxX <= z.maxX && b.minZ >= z.minZ && b.maxZ <= z.maxZ && b.minY >= z.minY && b.maxY <= z.maxY,
                        k + ": building " + b + " leaves the zone " + z + " facing " + f);
            }
            out.append(k.design).append(' ').append(d.w).append('x').append(d.h).append('x').append(d.d).append(' ').append(n).append(" fixtures; ");
        }
    }

    private static void prices(StringBuilder out) {
        EconomyConfig def = new EconomyConfig();
        for (PrefabShops.Kit k : PrefabShops.Kit.values()) {
            long formula = PrefabShops.formulaPrice(k), cfg = k.configPrice(def);
            check(formula > 0 && Math.abs(formula - cfg) <= cfg * 0.02, k + ": formula " + formula + " vs default price " + cfg);
            long listed = ShopServer.priceOf(new ItemStack(PrefabShops.ITEMS.get(k)), 1.0);
            check(listed == Difficulty.cost(k.configPrice(EconomyConfig.INSTANCE)), k + ": shop price " + listed + " is not the configured one");
            out.append(k.design).append(" ").append(formula).append("/").append(listed).append("; ");
        }
    }

    private static void plan() {
        PrefabShops.Kit k = PrefabShops.Kit.STONE;
        StructureDesign d = k.design();
        if (d == null) return;
        BlockPos feet = new BlockPos(200, 64, 200);
        for (Direction f : Direction.Plane.HORIZONTAL) {
            PrefabService.Plan p = PrefabService.planInFrontOf(k, d, feet, f);
            BlockPos door = d.markerPos(p.core(), f, d.markers("door").get(0));
            check(door.distSqr(feet) < p.core().distSqr(feet), "facing " + f + ": the door is not toward the player");
            check(d.world(p.core(), f, 0, 0, 0).getY() == feet.getY() - 1, "facing " + f + ": the floor layer is not the ground block");
            BlockPos front = feet.relative(f, 2);
            AABB box = d.box(p.core(), f);
            check(box.contains(front.getX() + 0.5, box.minY + 0.5, front.getZ() + 0.5), "facing " + f + ": the building does not start 2 blocks ahead");
            check(!box.contains(feet.getX() + 0.5, box.minY + 0.5, feet.getZ() + 0.5), "facing " + f + ": the player stands inside the building");
        }
    }

    // ------------------------------------------------------------------ one shop per player / relocation

    private static void oneShopRule(ServerLevel w, BlockPos base) {
        UUID id = UUID.randomUUID();
        ServerPlayer sp = ShopCoreSelfTest.fakePlayer(w, id, "selftest_prefab");
        ShopZones zones = ShopZones.get(w);
        ShopZones.Zone a = new ShopZones.Zone(UUID.randomUUID(), id, "selftest_prefab", base.offset(-5200, 0, 5200), ShopTier.STONE.rank());
        boolean saved = EconomyConfig.INSTANCE.oneShopPerPlayer;
        zones.add(a);
        try {
            EconomyConfig.INSTANCE.oneShopPerPlayer = true;
            check(!ShopCoreBlock.mayOpenAnother(sp), "a second shop is allowed (one-shop rule)");
            check(PrefabService.relocatable(sp) == null, "an active shop counts as relocatable");
            zones.makeDormant(a, w.getGameTime());
            check(PrefabService.relocatable(sp) == null, "relocation without the linked core in the inventory");
            sp.getInventory().setItem(0, ShopOpenClose.linkedItem(a));
            check(a.id.equals(PrefabService.relocatable(sp)), "the dormant shop with its key is not relocatable");
        } finally {
            EconomyConfig.INSTANCE.oneShopPerPlayer = saved;
            zones.remove(a);
            zones.removeDormant(a);
        }
    }

    // ------------------------------------------------------------------ TickBuilder

    private static void tickBuilder(ServerLevel w) {
        int[] steps = {0}, retries = {0};
        boolean[] result = {false, false};
        TickBuilder.Job flaky = new TickBuilder.Job() {
            public String id() { return "selftest:flaky"; }
            public ServerLevel world() { return w; }
            public AABB box() { return new AABB(0, 0, 0, 1, 1, 1); }
            public boolean step(TickBuilder.Budget b) {
                if (++steps[0] <= 2) throw new IllegalStateException("selftest: planned failure");
                return true;
            }
            public void finish(boolean ok) { result[0] = true; result[1] = ok; }
            public void retry() { retries[0]++; }
        };
        TickBuilder.submit(flaky);
        TickBuilder.drain(w.getServer(), flaky.id(), 10);
        check(result[0] && result[1] && retries[0] == 2 && !TickBuilder.running(flaky.id()), "a job failing twice then working: finished=" + result[0] + " ok=" + result[1] + " retries=" + retries[0]);
        boolean[] gaveUp = {false, true};
        TickBuilder.Job broken = new TickBuilder.Job() {
            public String id() { return "selftest:broken"; }
            public ServerLevel world() { return w; }
            public AABB box() { return new AABB(0, 0, 0, 1, 1, 1); }
            public boolean step(TickBuilder.Budget b) { throw new IllegalStateException("selftest: always fails"); }
            public void finish(boolean ok) { gaveUp[0] = true; gaveUp[1] = ok; }
            public int maxAttempts() { return 3; }
        };
        TickBuilder.submit(broken);
        TickBuilder.drain(w.getServer(), broken.id(), 10);
        check(gaveUp[0] && !gaveUp[1] && !TickBuilder.running(broken.id()), "a job that always fails was not given up");
    }

    // ------------------------------------------------------------------ a real stone build

    private static void build(ServerLevel w, BlockPos base, StringBuilder out) {
        PrefabShops.Kit k = PrefabShops.Kit.STONE;
        StructureDesign d = k.design();
        if (d == null) return;
        UUID owner = UUID.randomUUID();
        BlockPos core = base.offset(48, 40, 48); // 1.9.0: high in the air: the foundations hang below without touching terrain
        AABB area = d.box(core, Direction.SOUTH).inflate(1, 13, 1);
        ShopZones zones = ShopZones.get(w);
        boolean saved = EconomyConfig.INSTANCE.oneShopPerPlayer;
        PrefabBuildState.Record r = null;
        try {
            long t0 = System.nanoTime();
            r = PrefabService.buildNow(w, k, core, owner, 2000);
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            check(r.built && !TickBuilder.running("prefab:" + r.id), "the stone build did not finish");
            check(PrefabBuildState.get(w).all().contains(r) && !r.coreDone, "an offline owner's building lost its pending core");
            check(ProtectedBoxes.intersects(w, new AABB(core), ProtectedBoxes.Kind.PREFAB_SITE), "the site is not protected before the hand-over");
            int fixtures = 0, owned = 0;
            for (StructureDesign.Marker m : d.markers("display")) {
                BlockPos p = d.markerPos(core, Direction.SOUTH, m);
                Block want = PrefabShops.fixtureBlock(m.kind());
                if (want != null && w.getBlockState(p).is(want)) fixtures++;
                if (w.getBlockEntity(p) instanceof ShopDisplayBlockEntity be && owner.equals(be.owner) && be.isEmpty()) owned++;
            }
            int displays = 0;
            for (StructureDesign.Marker m : d.markers("display")) if (PrefabShops.fixtureBlock(m.kind()) instanceof ShopDisplayBlock) displays++;
            check(fixtures == d.markers("display").size(), "fixtures placed " + fixtures + "/" + d.markers("display").size());
            check(owned == displays, "displays owned by the buyer and empty " + owned + "/" + displays);
            int wrong = 0;
            for (int i = 0; i + 3 < d.blocks.length; i += 4)
                if (w.getBlockState(d.world(core, Direction.SOUTH, d.blocks[i], d.blocks[i + 1], d.blocks[i + 2])).getBlock()
                        != d.state(d.blocks[i + 3], Direction.SOUTH).getBlock()) wrong++;
            check(wrong == 0, wrong + " design blocks missing after the build");
            // the hand-over (owner "joins"): Stone core + zone
            EconomyConfig.INSTANCE.oneShopPerPlayer = true;
            ServerPlayer sp = ShopCoreSelfTest.fakePlayer(w, owner, "selftest_prefab_owner");
            PrefabService.handOver(w, r, sp, true);
            ShopZones.Zone z = zones.byCore(core);
            check(z != null && z.owner.equals(owner) && z.tierInfo() == ShopTier.STONE, "no Stone zone at the core after the hand-over");
            check(w.getBlockState(core).getBlock() instanceof ShopCoreBlock, "no core block placed");
            check(!PrefabBuildState.get(w).all().contains(r), "the record stayed after the hand-over");
            if (z != null) zones.remove(z);
            out.append("stone build ").append(ms).append(" ms, ").append(fixtures).append(" fixtures; ");
        } finally {
            EconomyConfig.INSTANCE.oneShopPerPlayer = saved;
            if (r != null) {
                TickBuilder.cancel("prefab:" + r.id);
                PrefabBuildState.get(w).remove(r);
            }
            ShopZones.Zone left = zones.byCore(core);
            if (left != null) zones.remove(left);
            // fixture masters first: removing a part would make its master drop the fixture as an item
            for (StructureDesign.Marker fm : d.markers("display"))
                w.setBlock(d.markerPos(core, Direction.SOUTH, fm), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (int x = (int) area.minX; x < area.maxX; x++)
                for (int y = (int) area.minY; y < area.maxY; y++)
                    for (int zz = (int) area.minZ; zz < area.maxZ; zz++) {
                        m.set(x, y, zz);
                        if (!w.getBlockState(m).isAir())
                            w.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
                    }
        }
    }
}
