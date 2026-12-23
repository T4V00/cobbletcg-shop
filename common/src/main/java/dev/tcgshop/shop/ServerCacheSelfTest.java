package dev.tcgshop.shop;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * 1.4.0 (O, B3) selftest "server_caches" (/tcgshop debug selftest): the server-side shop AI caches and scans give what the
 * old code gave.
 * <ul>
 *   <li>DecorScore's per-state memo equals fresh facts for every block's default state, and DecorScore.register (config
 *       load / reload) clears it;</li>
 *   <li>the seat-word digit strip equals the old regex; the scan orders equal BlockPos.betweenClosed / withinManhattan;</li>
 *   <li>the NPC card / sealed pack pools equal a fresh registry scan;</li>
 *   <li>in a test shop: the section-based door search equals the old block-by-block search (more than 8 doors, so the
 *       first-8 cut is checked), the cached register search equals withinManhattan (registers at tied distances), the
 *       cached queue lines equal the live ones, and placing or breaking a register drops the cached lines.</li>
 * </ul>
 * Everything it builds is removed again.
 */
public final class ServerCacheSelfTest {
    private ServerCacheSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("server_caches: " + what);
    }

    public static String run(ServerLevel w, BlockPos near) {
        int states = decorMemo();
        int words = digits();
        int orders = orders();
        check(dev.tcgshop.entity.CardPools.matchesFreshScan(), "the NPC card / pack pools differ from a fresh registry scan");
        tickCopies();
        String world = inWorld(w, near.offset(0, 95, 0));
        return states + " memoized states, " + words + " seat words, " + orders + " order checks, card pools ("
                + dev.tcgshop.entity.CardPools.cards().size() + " cards) ok, machine tick copies ok, " + world;
    }

    /**
     * 1.5.0: the repeller / robot server ticks walk a copy kept until their set changes: it must equal a fresh copy before,
     * after tracking a (level-less, so the ticks skip it) machine and after untracking it again.
     */
    private static void tickCopies() {
        check(PokemonRepeller.tickCopyMatches(), "the repeller tick copy differs from the tracked set");
        PokemonRepellerBlock.RepellerEntity r = new PokemonRepellerBlock.RepellerEntity(BlockPos.ZERO, PokemonRepeller.BLOCK.defaultBlockState());
        PokemonRepeller.track(r);
        try {
            check(PokemonRepeller.tickCopyMatches(), "the repeller tick copy missed a tracked machine");
        } finally {
            PokemonRepeller.untrack(r);
        }
        check(PokemonRepeller.tickCopyMatches(), "the repeller tick copy kept an untracked machine");
        check(CleaningRobot.tickCopyMatches(), "the robot tick copy differs from the tracked set");
        CleaningRobotBlock.RobotEntity b = new CleaningRobotBlock.RobotEntity(BlockPos.ZERO, CleaningRobot.BLOCK.defaultBlockState());
        CleaningRobot.track(b, false);
        try {
            check(CleaningRobot.tickCopyMatches(), "the robot tick copy missed a tracked machine");
        } finally {
            CleaningRobot.untrack(b, false);
        }
        check(CleaningRobot.tickCopyMatches(), "the robot tick copy kept an untracked machine");
    }

    private static int decorMemo() {
        BlockState any = TcgBlocks.PLAY_TABLE.defaultBlockState();
        DecorScore.info(any);
        check(DecorScore.infoCount() > 0, "the memo did not keep a state");
        dev.tcgshop.lategame.peak.PeakBlocks.registerDecor(); // re-registers the configured values (as /tcgshop reload does)
        check(DecorScore.infoCount() == 0, "DecorScore.register did not clear the per-state memo");
        int n = 0;
        for (Block b : BuiltInRegistries.BLOCK) {
            BlockState s = b.defaultBlockState();
            DecorScore.StateInfo a = DecorScore.info(s), f = DecorScore.infoUncached(s);
            check(a.id.equals(f.id) && a.air == f.air && a.vanilla == f.vanilla && a.airOrVanilla == f.airOrVanilla && a.stairs == f.stairs
                    && a.playTable == f.playTable && a.secondaryPart == f.secondaryPart && a.points == f.points && a.seat == f.seat
                    && a.doll == f.doll && a.furnitureBlock == f.furnitureBlock && a.plushBlock == f.plushBlock && a.ownDecor == f.ownDecor
                    && a.statue == f.statue, "memoized facts differ for " + s);
            if (!f.airOrVanilla) {
                check(f.points == DecorScore.points(f.id), "memoized points differ for " + s);
                check(f.secondaryPart == DecorScore.isSecondaryPart(s), "memoized secondary part differs for " + s);
            }
            n++;
        }
        return n;
    }

    private static int digits() {
        String[] words = {"chair", "chair2", "chair12", "2", "", "sofa_3", "stool9x", "x0", "bench007", "a1b2"};
        int n = 0;
        for (String s : words) {
            check(ShopSeats.stripDigits(s).equals(s.replaceAll("\\d+$", "")), "digit strip differs for '" + s + "'");
            n++;
        }
        for (String p : new String[]{"oak_chair2", "bar_stools", "toadstool", "red_sofa_left", "botanist_workbench", "x/loveseat_3", "seat_"})
            check(ShopSeats.seatWord(p) == oldSeatWord(p), "seatWord differs for " + p);
        return n;
    }

    private static boolean oldSeatWord(String path) {
        java.util.Set<String> seatWords = java.util.Set.of("chair", "armchair", "stool", "sofa", "couch", "bench", "seat", "loveseat", "ottoman");
        int slash = path.lastIndexOf('/');
        for (String w : path.substring(slash + 1).split("_")) {
            w = w.replaceAll("\\d+$", "");
            if (seatWords.contains(w) || (w.endsWith("s") && seatWords.contains(w.substring(0, w.length() - 1)))) return true;
        }
        return false;
    }

    private static int orders() {
        Random r = new Random(1404);
        int n = 0;
        for (int round = 0; round < 20; round++) {
            BlockPos c = new BlockPos(r.nextInt(64) - 32, r.nextInt(20) + 60, r.nextInt(64) - 32);
            List<BlockPos> walk = new ArrayList<>();
            for (BlockPos p : BlockPos.withinManhattan(c, 5, 3, 5)) if (r.nextInt(9) == 0) walk.add(p.immutable());
            List<BlockPos> sorted = new ArrayList<>(walk);
            java.util.Collections.shuffle(sorted, r);
            sorted.sort(RegisterSpots.manhattanOrder(c));
            check(sorted.equals(walk), "the withinManhattan order differs around " + c);
            List<BlockPos> box = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(c.getX() - 9, c.getY() - 3, c.getZ() - 9, c.getX() + 20, c.getY() + 4, c.getZ() + 17))
                if (r.nextInt(13) == 0) box.add(p.immutable());
            List<BlockPos> sorted2 = new ArrayList<>(box);
            java.util.Collections.shuffle(sorted2, r);
            sorted2.sort(ShopSeats.SCAN_ORDER);
            check(sorted2.equals(box), "the betweenClosed order differs around " + c);
            n += 2;
        }
        return n;
    }

    /** The old block-by-block door search (1.3.5). */
    private static List<BlockPos> oldDoors(ServerLevel world, ShopZones.Zone z) {
        List<BlockPos> out = new ArrayList<>();
        int half = z.size() / 2;
        for (BlockPos p : BlockPos.betweenClosed(z.core.getX() - half, z.core.getY() - 2, z.core.getZ() - half, z.core.getX() + half, z.core.getY() + 3, z.core.getZ() + half)) {
            BlockState s = world.getBlockState(p);
            if ((s.is(net.minecraft.tags.BlockTags.WOODEN_DOORS) || s.getBlock() instanceof WideDoorBlock)
                    && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && WideDoorBlock.isMainPart(s))
                out.add(p.immutable());
            if (out.size() >= 8) break;
        }
        return out;
    }

    private static String inWorld(ServerLevel w, BlockPos core) {
        ShopZones zones = ShopZones.get(w);
        ShopZones.Zone z = new ShopZones.Zone(UUID.randomUUID(), UUID.randomUUID(), "selftest-server-caches", core, ShopTier.STONE.rank());
        zones.add(z);
        int half = z.size() / 2;
        List<BlockPos> placed = new ArrayList<>();
        try {
            for (int dx = -half; dx <= half; dx++)
                for (int dz = -half; dz <= half; dz++) {
                    w.setBlock(core.offset(dx, 0, dz), Blocks.STONE.defaultBlockState(), 2 | 16);
                    placed.add(core.offset(dx, 0, dz));
                }
            // doors: 11 of them on two heights and both sides of chunk borders (the search keeps the first 8)
            Random r = new Random(77);
            int doors = 0;
            for (int i = 0; i < 40 && doors < 11; i++) {
                BlockPos p = core.offset(r.nextInt(half * 2 - 1) - half + 1, 1 + (i % 3 == 0 ? 1 : 0), r.nextInt(half * 2 - 1) - half + 1);
                if (!w.getBlockState(p).isAir() || !w.getBlockState(p.above()).isAir()) continue;
                BlockState low = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.from2DDataValue(i % 4));
                w.setBlock(p, low, 2 | 16);
                w.setBlock(p.above(), low.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2 | 16);
                placed.add(p);
                placed.add(p.above());
                doors++;
            }
            List<BlockPos> now = ShopLife.shopDoors(w, z), old = oldDoors(w, z);
            check(now.equals(old), "the door search differs: " + now + " vs " + old);
            check(now.size() == Math.min(8, doors), "the door search found " + now.size() + " of " + doors + " doors");
            // registers at tied Manhattan distances around a center
            BlockPos c = core.offset(1, 1, -1);
            BlockPos[] regs = {c.offset(3, 0, 0), c.offset(-3, 0, 0), c.offset(0, 0, 3), c.offset(0, 0, -3), c.offset(2, 0, 1), c.offset(-1, 0, 2)};
            for (BlockPos p : regs) {
                if (!w.getBlockState(p).isAir()) { w.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16); w.setBlock(p.above(), Blocks.AIR.defaultBlockState(), 2 | 16); }
                w.setBlockAndUpdate(p, TcgBlocks.CASH_REGISTER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
                placed.add(p);
            }
            List<BlockPos> brute = new ArrayList<>();
            for (BlockPos p : BlockPos.withinManhattan(c, half + 2, 4, half + 2))
                if (z.contains(p) && w.getBlockState(p).is(TcgBlocks.CASH_REGISTER)) brute.add(p.immutable());
            List<BlockPos> cached = RegisterSpots.registersNear(w, z, c, half + 2, 4);
            check(cached.equals(brute), "the register search order differs: " + cached + " vs " + brute);
            List<BlockPos> fromCore = new ArrayList<>();
            for (BlockPos p : BlockPos.withinManhattan(z.core, half, 4, half))
                if (z.contains(p) && w.getBlockState(p).is(TcgBlocks.CASH_REGISTER)) fromCore.add(p.immutable());
            check(RegisterSpots.registersNear(w, z, z.core, half, 4).equals(fromCore), "the cashier register order differs");
            // queue lines: cached = live for every spot; a register placed / broken drops them
            int spots = 0;
            for (BlockPos reg : regs)
                for (int k = 0; k < 14; k++) {
                    check(RegisterSpots.queueSpotCached(w, reg, k).equals(RegisterSpots.queueSpot(w, reg, k)), "queue spot " + k + " of " + reg + " differs");
                    spots++;
                }
            check(RegisterSpots.lineCached(w, regs[0]), "the queue line was not cached");
            w.setBlockAndUpdate(regs[5], Blocks.AIR.defaultBlockState());
            check(!RegisterSpots.lineCached(w, regs[0]), "breaking a register kept the cached queue lines");
            check(!RegisterSpots.registersNear(w, z, c, half + 2, 4).contains(regs[5]), "a broken register is still found");
            RegisterSpots.queueSpotCached(w, regs[0], 0);
            w.setBlockAndUpdate(regs[5], TcgBlocks.CASH_REGISTER.defaultBlockState());
            check(!RegisterSpots.lineCached(w, regs[0]), "placing a register kept the cached queue lines");
            check(RegisterSpots.registersNear(w, z, c, half + 2, 4).contains(regs[5]), "a new register is not found at once");
            return doors + " doors, " + regs.length + " registers, " + spots + " queue spots";
        } finally {
            for (int i = placed.size() - 1; i >= 0; i--) w.setBlock(placed.get(i), Blocks.AIR.defaultBlockState(), 2 | 16);
            zones.remove(z);
            RegisterSpots.invalidate();
        }
    }
}
