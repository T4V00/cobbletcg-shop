package dev.tcgshop.lategame.hall;

import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.lategame.LateGameConfig;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.shop.ShopTier;
import dev.tcgshop.shop.ShopZones;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 1.4.0 (H) selftest "halls" (/tcgshop debug selftest), high above spawn in a temporary Diamond shop (everything is
 * removed again):
 * <ul>
 *   <li>shapes: cell counts of both types (10x10 = 108 cells, 11x10 = 118), the base cell, the wide base exactly centred
 *       on the front row (5 tiles each side) in every facing, cell table / offset / local round trips, the piece blocks'
 *       cell property ranges, ids / items / prices of both types;</li>
 *   <li>registry: the VERSION 1 (1.3, one 10x10 hall per shop) migration, a VERSION 2 round trip with mixed types and
 *       the day's arrival count;</li>
 *   <li>world: both types placed through the real block path (every cell, the registry entry), up to hallMaxPerShop
 *       halls per shop and the refusal of one more (HAS_HALL), the bonus per working hall capped by hallBonusMaxHalls,
 *       ShopSizes' side keeping every hall inside, a free arrival tile (never a pillar or rope column) with its step off
 *       the hall into the shop, the arrival effect's rate limit, the waiting line giving up after QUEUE_TICKS, and
 *       breaking a piece removes that hall (blocks and registry) only.</li>
 * </ul>
 */
public final class HallSelfTest {
    private HallSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException(what);
    }

    public static void run(ServerLevel w, BlockPos near) {
        String shapes = shapeChecks();
        String reg = registryChecks();
        String world = worldChecks(w, near);
        TcgShop.LOGGER.info("[selftest] halls: shapes {}; registry {}; world {}", shapes, reg, world);
    }

    // ---------------------------------------------------------------- shapes

    private static String shapeChecks() {
        check(HallShape.NORMAL.sideX == 10 && HallShape.NORMAL.sideZ == 10 && HallShape.NORMAL.baseLx == 4, "the 10x10 hall changed");
        check(HallShape.WIDE.sideX == 11 && HallShape.WIDE.sideZ == 10, "the wide hall is not 11x10");
        check(HallShape.WIDE.baseLx == 5 && HallShape.WIDE.baseLx == HallShape.WIDE.sideX - 1 - HallShape.WIDE.baseLx, "the wide hall's base is not centred");
        for (HallShape sh : new HallShape[]{HallShape.NORMAL, HallShape.WIDE}) {
            int want = sh.floorTiles() + 4 * HallShape.PILLAR_BLOCKS;
            check(sh.count() == want, sh.key + ": " + sh.count() + " cells instead of " + want);
            check(sh.lx(0) == sh.baseLx && sh.ly(0) == 0 && sh.lz(0) == 0, sh.key + ": cell 0 is not the base");
            Set<Long> seen = new HashSet<>();
            int floors = 0, corners = 0, columns = 0, capitals = 0;
            for (int c = 0; c < sh.count(); c++) {
                check(seen.add(BlockPos.asLong(sh.lx(c), sh.ly(c), sh.lz(c))), sh.key + ": cell " + c + " repeated");
                check(sh.cellAt(sh.lx(c), sh.ly(c), sh.lz(c)) == c, sh.key + ": cellAt(" + c + ")");
                switch (sh.kind(c)) {
                    case FLOOR -> floors++;
                    case CORNER -> corners++;
                    case COLUMN -> columns++;
                    case CAPITAL -> capitals++;
                }
            }
            check(corners == 4 && columns == 4 && capitals == 4 && floors == sh.floorTiles() - 4, sh.key + ": cell kinds " + floors + "/" + corners + "/" + columns + "/" + capitals);
            for (Direction f : Direction.Plane.HORIZONTAL) {
                check(sh.offset(sh.baseLx, 0, 0, f).equals(BlockPos.ZERO), sh.key + " " + f + ": base offset");
                for (int c = 0; c < sh.count(); c++) {
                    BlockPos o = sh.cellOffset(c, f);
                    int[] l = sh.local(BlockPos.ZERO, f, o.getX() + 0.5, o.getZ() + 0.5);
                    check(l[0] == sh.lx(c) && l[1] == sh.lz(c), sh.key + " " + f + ": local(" + c + ")");
                }
            }
            HallPieceBlock pb = HallBlocks.piece(sh);
            check(pb.shape() == sh && HallBlocks.base(sh).shape == sh && HallBlocks.item(sh).shape == sh, sh.key + ": block / item types");
            check(pb.cellProperty().getPossibleValues().size() == sh.count() - 1, sh.key + ": piece cell values " + pb.cellProperty().getPossibleValues().size());
            check(pb.state(Direction.EAST, sh.count() - 1).getValue(pb.cellProperty()) == sh.count() - 1, sh.key + ": last piece cell");
        }
        // the wide hall is symmetric about its base: the two front corners are mirror images in every facing
        HallShape wd = HallShape.WIDE;
        for (Direction f : Direction.Plane.HORIZONTAL) {
            BlockPos l = wd.offset(0, 0, 0, f), r = wd.offset(wd.sideX - 1, 0, 0, f);
            check(l.getX() + r.getX() == 0 && l.getZ() + r.getZ() == 0 && Math.abs(l.getX() - r.getX()) + Math.abs(l.getZ() - r.getZ()) == 10,
                    "wide " + f + ": front corners not 5 tiles each side");
        }
        check(HallPieceBlock.CELL.getPossibleValues().size() == 107, "the 1.3 piece cell property changed");
        check(BuiltInRegistries.BLOCK.getKey(HallBlocks.BASE).equals(HallBlocks.ID) && BuiltInRegistries.BLOCK.getKey(HallBlocks.WIDE_BASE).equals(HallBlocks.WIDE_ID), "hall ids");
        check(BuiltInRegistries.BLOCK.getKey(HallBlocks.PIECE).getPath().equals("customers_hall_piece")
                && BuiltInRegistries.BLOCK.getKey(HallBlocks.WIDE_PIECE).getPath().equals("customers_hall_wide_piece"), "piece ids");
        check(dev.tcgshop.luxury.LuxuryShop.isHall(HallBlocks.ID) && dev.tcgshop.luxury.LuxuryShop.isHall(HallBlocks.WIDE_ID), "both halls are exclusives");
        check(dev.tcgshop.luxury.LuxuryShop.priceOf(HallBlocks.WIDE_ID) == dev.tcgshop.luxury.LuxuryShop.priceOf(HallBlocks.ID), "the wide hall has another price");
        if (LateGameConfig.INSTANCE.hallEnabled)
            check(dev.tcgshop.luxury.LuxuryShop.catalog().contains(HallBlocks.WIDE_ID), "the wide hall is not sold");
        return "108/118 cells, wide base centred";
    }

    // ---------------------------------------------------------------- registry

    private static String registryChecks() {
        UUID a = new UUID(1, 1), b = new UUID(2, 2);
        BlockPos pa = new BlockPos(10, 64, -20), pb = new BlockPos(-300, 70, 45);
        // VERSION 1 (1.3): one hall per shop, no variant
        CompoundTag v1 = new CompoundTag();
        v1.putInt("v", 1);
        ListTag l = new ListTag();
        l.add(entry(a, pa, "east", null));
        l.add(entry(b, pb, "west", null));
        v1.put("halls", l);
        HallRegistry r = HallRegistry.loadForTest(v1);
        check(r.of(a).size() == 1 && r.of(b).size() == 1, "v1 migration: entries per shop");
        HallRegistry.Entry ea = r.first(a), eb = r.first(b);
        check(ea != null && ea.base().equals(pa) && ea.facing() == Direction.EAST && ea.shape() == HallShape.NORMAL, "v1 migration: shop A's hall " + ea);
        check(eb != null && eb.base().equals(pb) && eb.facing() == Direction.WEST && eb.shape() == HallShape.NORMAL, "v1 migration: shop B's hall " + eb);
        // a v1 file can't hold a variant: even a stray "wide" tag reads as the 10x10 hall it was
        CompoundTag v1w = new CompoundTag();
        v1w.putInt("v", 1);
        ListTag lw = new ListTag();
        lw.add(entry(a, pa, "north", "wide"));
        v1w.put("halls", lw);
        check(HallRegistry.loadForTest(v1w).first(a).shape() == HallShape.NORMAL, "v1 migration: variant read from a v1 file");
        // VERSION 2: several halls per shop, both types, in order; and the day's arrivals
        r.put(a, pa.offset(12, 0, 0), Direction.SOUTH, HallShape.WIDE);
        r.put(a, pa.offset(0, 0, 12), Direction.NORTH, HallShape.NORMAL);
        r.put(b, pa.offset(0, 0, 12), Direction.NORTH, HallShape.WIDE); // same base again: moves to shop B
        r.countArrival(a, 7);
        r.countArrival(a, 7);
        CompoundTag saved = r.save(new CompoundTag(), null);
        check(saved.getInt("v") == HallRegistry.VERSION && HallRegistry.VERSION == 2, "saved version " + saved.getInt("v"));
        HallRegistry back = HallRegistry.loadForTest(saved);
        List<HallRegistry.Entry> la = back.of(a), lb = back.of(b);
        check(la.size() == 2 && la.get(0).base().equals(pa) && la.get(1).shape() == HallShape.WIDE && la.get(1).facing() == Direction.SOUTH, "v2 round trip, shop A: " + la);
        check(lb.size() == 2 && lb.get(1).shape() == HallShape.WIDE && lb.get(1).base().equals(pa.offset(0, 0, 12)), "v2 round trip, shop B: " + lb);
        check(back.arrivalsOn(a, 7) == 2 && back.arrivalsOn(a, 8) == 0 && back.arrivalsOn(b, 7) == 0, "arrival count round trip");
        check(a.equals(back.removeAt(pa)) && back.of(a).size() == 1 && back.removeAt(pa) == null, "removeAt per hall");
        check(back.arrivalsOn(a, 7) == 2, "arrival count lost while the shop still has a hall");
        // the shop's last hall goes: its arrival record goes with it; and a saved record of a shop without halls is skipped
        check(a.equals(back.removeAt(pa.offset(12, 0, 0))) && back.of(a).isEmpty() && back.arrivalsOn(a, 7) == 0, "arrival record kept after the last hall");
        CompoundTag stray = back.save(new CompoundTag(), null);
        ListTag al = new ListTag();
        CompoundTag rec = new CompoundTag();
        rec.putUUID("zone", a);
        rec.putLong("day", 7);
        rec.putInt("n", 3);
        al.add(rec);
        stray.put("arrivals", al);
        HallRegistry strayBack = HallRegistry.loadForTest(stray);
        check(strayBack.arrivalsOn(a, 7) == 0 && strayBack.of(b).size() == 2, "arrival record of a shop without halls loaded");
        return "v1 -> v2 migration, v2 round trip, arrival records pruned";
    }

    private static CompoundTag entry(UUID zone, BlockPos base, String facing, String variant) {
        CompoundTag c = new CompoundTag();
        c.putUUID("zone", zone);
        c.putLong("base", base.asLong());
        c.putString("facing", facing);
        if (variant != null) c.putString("variant", variant);
        return c;
    }

    // ---------------------------------------------------------------- world

    private static String worldChecks(ServerLevel w, BlockPos near) {
        int y = Math.min(near.getY() + 140, w.getMaxBuildHeight() - 12);
        BlockPos origin = new BlockPos(near.getX(), y, near.getZ());
        ShopZones zones = ShopZones.get(w);
        ShopZones.Zone z = new ShopZones.Zone(UUID.randomUUID(), UUID.randomUUID(), "selftest", origin, ShopTier.DIAMOND.rank());
        zones.add(z);
        HallRegistry reg = HallRegistry.get(w);
        LateGameConfig cfg = LateGameConfig.INSTANCE;
        int oldMax = cfg.hallMaxPerShop, oldBonusMax = cfg.hallBonusMaxHalls;
        List<BlockPos> bases = new ArrayList<>();
        List<CustomerEntity> spawned = new ArrayList<>();
        try {
            cfg.hallMaxPerShop = 4;
            cfg.hallBonusMaxHalls = 4;
            clear(w, origin);
            // four halls in the four quadrants of the shop: 10x10 north, wide east, 10x10 south, wide west
            Object[][] plan = {
                    {HallShape.NORMAL, Direction.NORTH, origin.offset(-6, 0, -2)},
                    {HallShape.WIDE, Direction.EAST, origin.offset(2, 0, -10)},
                    {HallShape.NORMAL, Direction.SOUTH, origin.offset(6, 0, 2)},
                    {HallShape.WIDE, Direction.WEST, origin.offset(-2, 0, 10)},
            };
            for (Object[] p : plan) {
                HallShape sh = (HallShape) p[0];
                Direction f = (Direction) p[1];
                BlockPos base = (BlockPos) p[2];
                check(CustomersHall.problem(w, sh, base, f, null, null) == CustomersHall.Problem.NOT_MANAGER, sh.key + " " + f + ": a hall without a manager was allowed");
                CustomersHall.Problem sp = CustomersHall.shopProblem(w, z, sh, base, f);
                check(sp == null, sh.key + " " + f + ": refused inside the shop (" + sp + ") with " + CustomersHall.counted(w, z) + " halls");
                place(w, sh, base, f);
                bases.add(base);
                for (int c = 0; c < sh.count(); c++) {
                    BlockState s = w.getBlockState(base.offset(sh.cellOffset(c, f)));
                    boolean ok = c == 0 ? s.getBlock() == HallBlocks.base(sh) && s.getValue(HallBlock.FACING) == f
                            : s.getBlock() == HallBlocks.piece(sh) && HallBlocks.piece(sh).cell(s) == c && s.getValue(HallPieceBlock.FACING) == f;
                    check(ok, sh.key + " " + f + ": cell " + c + " is " + s);
                }
                if (sh == HallShape.WIDE) { // the base sits in the middle of the front row
                    BlockPos l = base.offset(sh.offset(0, 0, 0, f)), r = base.offset(sh.offset(sh.sideX - 1, 0, 0, f));
                    check(l.distManhattan(base) == 5 && r.distManhattan(base) == 5, "wide " + f + ": base not centred in the world");
                }
            }
            check(CustomersHall.counted(w, z) == 4 && CustomersHall.working(w, z).size() == 4, "4 halls placed, " + CustomersHall.working(w, z).size() + " working");
            check(reg.of(z.id).size() == 4 && reg.of(z.id).get(1).shape() == HallShape.WIDE, "registry after placing");
            BlockPos fifth = origin.offset(-14, 0, -14);
            check(CustomersHall.shopProblem(w, z, HallShape.NORMAL, fifth, Direction.NORTH) == CustomersHall.Problem.HAS_HALL, "a fifth hall was allowed");
            double bonus = cfg.hallArrivalBonus;
            check(Math.abs(CustomersHall.arrivalMult(w, z) - (1 + 4 * bonus)) < 1e-9, "arrival bonus of 4 halls: " + CustomersHall.arrivalMult(w, z));
            cfg.hallBonusMaxHalls = 2;
            check(Math.abs(CustomersHall.arrivalMult(w, z) - (1 + 2 * bonus)) < 1e-9, "hallBonusMaxHalls 2 ignored");
            cfg.hallBonusMaxHalls = 4;
            cfg.hallMaxPerShop = 3; // lowered after placing: the newest hall goes idle, still counted
            check(CustomersHall.working(w, z).size() == 3 && !CustomersHall.working(w, z).contains(reg.of(z.id).get(3)), "hallMaxPerShop 3: working halls");
            cfg.hallMaxPerShop = 4;
            // ShopSizes keeps every hall inside
            int need = CustomersHall.sideNeeded(w, z);
            int far = 0;
            for (HallRegistry.Entry e : reg.of(z.id)) {
                HallShape sh = e.shape();
                for (int c = 0; c < sh.count(); c++) {
                    BlockPos p = e.base().offset(sh.cellOffset(c, e.facing()));
                    far = Math.max(far, Math.max(Math.abs(p.getX() - origin.getX()), Math.abs(p.getZ() - origin.getZ())));
                }
            }
            check(need == far * 2 && need > 0, "side needed " + need + " instead of " + far * 2);
            // an arrival tile: on a hall floor, never a pillar corner or a rope column, with a step off the hall inside the shop
            for (int i = 0; i < 20; i++) {
                CustomersHall.Arrival a = CustomersHall.arrival(w, z);
                check(a != null, "no free arrival tile on 4 empty halls");
                HallShape sh = a.hall().shape();
                int[] lc = sh.local(a.hall().base(), a.hall().facing(), a.pos().x, a.pos().z);
                check(lc[0] > 0 && lc[0] < sh.sideX - 1 && lc[1] >= 0 && lc[1] < sh.sideZ, "arrival tile " + lc[0] + "," + lc[1] + " of a " + sh.key + " hall");
                check(Math.abs(a.pos().y - (a.hall().base().getY() + HallShape.FLOOR_TOP)) < 1e-6, "arrival height");
                if (a.step() != null) {
                    int[] st = sh.local(a.hall().base(), a.hall().facing(), a.step().x, a.step().z);
                    check(st[0] < 0 || st[0] >= sh.sideX || st[1] < 0 || st[1] >= sh.sideZ, "step target on the hall itself");
                    check(z.contains(BlockPos.containing(a.step())), "step target outside the shop");
                }
            }
            // a customer standing on a tile blocks it and its neighbours
            CustomersHall.Arrival a0 = CustomersHall.arrival(w, z);
            CustomerEntity c = dev.tcgshop.entity.TcgEntities.CUSTOMER.create(w);
            if (c != null && a0 != null) {
                c.moveTo(a0.pos().x, a0.pos().y, a0.pos().z, 0, 0);
                c.setNoAi(true);
                w.addFreshEntity(c);
                spawned.add(c);
                for (int i = 0; i < 40; i++) {
                    CustomersHall.Arrival a = CustomersHall.arrival(w, z);
                    check(a == null || a.pos().distanceToSqr(a0.pos()) > 2.1, "an arrival tile next to a waiting customer");
                }
            }
            // the arrival effect is rate-limited per hall
            long key = bases.get(0).asLong(), now = w.getGameTime();
            try {
                CustomersHall.forgetEffect(key);
                check(CustomersHall.effectReady(key, now), "effect of a fresh hall not ready");
                CustomersHall.markEffect(key, now);
                check(!CustomersHall.effectReady(key, now + 1), "a second arrival effect inside the cooldown");
                check(!CustomersHall.effectReady(key, now + CustomersHall.EFFECT_COOLDOWN - 1), "the cooldown ends early");
                check(CustomersHall.effectReady(key, now + CustomersHall.EFFECT_COOLDOWN), "the cooldown never ends");
            } finally {
                CustomersHall.forgetEffect(key);
            }
            // the waiting line: an old entry gives up (overflow) instead of appearing outside
            ShopLife.testQueueHallWait(z, CustomerEntity.Type.REGULAR, w.getGameTime() - ShopLife.QUEUE_TICKS - 5);
            check(ShopLife.hallWaitingCount(z) == 1, "hall waiting line");
            ShopLife.testRetryHallWait(w, z);
            check(ShopLife.hallWaitingCount(z) == 0, "an expired hall arrival kept waiting");
            // a waiting unique customer is seen (FixedCustomers.roll skips them); nobody runs this test shop, so the
            // line is dropped instead of bringing them in
            int fid = dev.tcgshop.entity.FixedCustomers.COUNT - 1;
            boolean wasWaiting = ShopLife.isFixedWaiting(fid);
            ShopLife.testQueueHallWait(z, dev.tcgshop.entity.FixedCustomers.def(fid).type(), fid, w.getGameTime());
            check(ShopLife.isFixedWaiting(fid), "a waiting unique customer is not seen");
            ShopLife.testRetryHallWait(w, z);
            check(ShopLife.hallWaitingCount(z) == 0, "the line of a shop nobody runs kept waiting");
            check(ShopLife.isFixedWaiting(fid) == wasWaiting, "the dropped unique customer is still waiting");
            // breaking a piece removes that hall only (blocks and registry)
            HallRegistry.Entry second = reg.of(z.id).get(1);
            BlockPos piece = second.base().offset(second.shape().cellOffset(second.shape().count() - 1, second.facing()));
            w.destroyBlock(piece, false);
            for (int k = 0; k < second.shape().count(); k++)
                check(!(w.getBlockState(second.base().offset(second.shape().cellOffset(k, second.facing()))).getBlock() instanceof HallPieceBlock)
                        && !(w.getBlockState(second.base().offset(second.shape().cellOffset(k, second.facing()))).getBlock() instanceof HallBlock), "broken hall left cell " + k);
            check(reg.of(z.id).size() == 3 && !reg.of(z.id).contains(second) && CustomersHall.counted(w, z) == 3, "registry after breaking one hall");
            check(CustomersHall.shopProblem(w, z, HallShape.WIDE, second.base(), second.facing()) == null, "the freed slot can't be used again");
            return "4 halls (2 types), max + bonus caps, side " + need + ", arrival tiles, waiting line, break";
        } finally {
            cfg.hallMaxPerShop = oldMax;
            cfg.hallBonusMaxHalls = oldBonusMax;
            for (CustomerEntity e : spawned) if (!e.isRemoved()) e.discard();
            // bases first (their pieces go without drops), then whatever is left; the item the broken hall dropped
            for (HallRegistry.Entry e : new ArrayList<>(reg.of(z.id)))
                w.setBlock(e.base(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            clear(w, origin);
            for (net.minecraft.world.entity.item.ItemEntity it : w.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(origin).inflate(24, 8, 24), x -> x.getItem().getItem() instanceof HallItem))
                it.discard();
            reg.forgetZone(z.id);
            ShopLife.forgetZone(z.id);
            zones.remove(z);
        }
    }

    private static void place(ServerLevel w, HallShape sh, BlockPos base, Direction f) {
        HallBlock b = HallBlocks.base(sh);
        BlockState st = b.defaultBlockState().setValue(HallBlock.FACING, f);
        w.setBlock(base, st, Block.UPDATE_ALL);
        b.setPlacedBy(w, base, st, null, ItemStack.EMPTY);
    }

    /** Removes everything in the test area (halls drop nothing: removed without drops). */
    private static void clear(ServerLevel w, BlockPos o) {
        for (int dx = -22; dx <= 22; dx++)
            for (int dz = -22; dz <= 22; dz++)
                for (int dy = 0; dy <= 3; dy++) {
                    BlockPos p = o.offset(dx, dy, dz);
                    if (!w.getBlockState(p).isAir()) w.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_KNOWN_SHAPE);
                }
    }
}
