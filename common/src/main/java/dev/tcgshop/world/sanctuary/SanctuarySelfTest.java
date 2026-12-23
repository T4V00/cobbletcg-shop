package dev.tcgshop.world.sanctuary;

import dev.tcgshop.compat.CobblemonActors;
import dev.tcgshop.story.Legends;
import dev.tcgshop.world.build.TickBuilder;
import dev.tcgshop.world.protect.ProtectedBoxes;
import dev.tcgshop.world.tower.TowerBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 2.6.0 selftest "sanctuary": the plan for many seeds (cells, doors, every lock can be solved), then a real one built in the world. */
public final class SanctuarySelfTest {
    private SanctuarySelfTest() {}

    private static int checks;

    private static void check(boolean ok, String what, List<String> fails) {
        checks++;
        if (!ok) fails.add(what);
    }

    /** Cells reachable on foot from the entry; gates count as open when `open`. */
    private static Set<BlockPos> walk(SanctuaryPlan p, Set<BlockPos> openDoors) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        q.add(p.entry);
        seen.add(p.entry);
        while (!q.isEmpty()) {
            BlockPos a = q.poll();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos b = a.relative(d);
                if (b.getX() < 0 || b.getZ() < 0 || b.getX() >= SanctuaryPlan.W || b.getZ() >= SanctuaryPlan.D || seen.contains(b)) continue;
                if (!pass(p, b, openDoors) || !pass(p, b.above(), openDoors) || pass(p, b.below(), Set.of())) continue;
                seen.add(b);
                q.add(b);
            }
        }
        return seen;
    }

    private static boolean pass(SanctuaryPlan p, BlockPos b, Set<BlockPos> open) {
        BlockState s = p.get(b.getX(), b.getY(), b.getZ());
        return s.isAir() || open.contains(b);
    }

    private static boolean reach(Set<BlockPos> w, BlockPos target) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (w.contains(target.relative(d)) || w.contains(target.below().relative(d))) return true;
        return w.contains(target);
    }

    private static void plan(long seed, List<String> fails) {
        SanctuaryPlan p = new SanctuaryPlan(seed);
        String t = "seed " + seed + ": ";
        check(p.cells.size() == 100, t + "100 cells, " + p.cells.size(), fails);
        Set<String> sp = new HashSet<>();
        for (var c : p.cells) {
            sp.add(c.species());
            check(p.get(c.mid().getX(), c.mid().getY(), c.mid().getZ()).isAir(), t + "cell of " + c.species() + " is free", fails);
            int glass = 0;
            for (BlockPos f : c.front()) if (p.get(f.getX(), f.getY(), f.getZ()).is(Blocks.GLASS)) glass++;
            check(glass == 15, t + "front of " + c.species() + " " + glass, fails);
            BlockPos out = c.mid().relative(c.look(), 2);
            check(p.get(out.getX(), out.getY(), out.getZ()).isAir() && p.get(out.getX(), out.getY() + 1, out.getZ()).isAir(), t + "you can stand before " + c.species(), fails);
        }
        check(sp.size() == 100, t + "100 different Pokemon", fails);

        // the way: each lock is reachable with the doors of the locks before it, and not before
        List<BlockPos> goals = List.of(p.candleButtons.get(0), p.bulbs.get(4), p.lowStart, p.toneStart.below(), p.guard);
        Set<BlockPos> open = new HashSet<>();
        for (int k = 0; k < SanctuaryPlan.LOCKS; k++) {
            check(!reach(walk(p, open), goals.get(k)), t + "lock " + k + " is behind its door", fails);
            open.addAll(p.doors.get(k));
            Set<BlockPos> w = walk(p, open);
            check(reach(w, goals.get(k)) || k == 1 && w.contains(p.bulbs.get(4).north().below()) || k == 1 && w.contains(p.bulbs.get(4).north().below(2)), t + "lock " + k + " can be reached", fails);
            check(reach(w, p.hints.get(k)), t + "note " + k + " can be read", fails);
            check(!reach(w, p.lever), t + "the lever waits for all locks", fails);
        }
        open.addAll(p.doors.get(6));
        check(reach(walk(p, open), p.lever), t + "the lever can be reached", fails);
        for (BlockPos b : p.candleButtons) check(reach(walk(p, open), b), t + "button", fails);
        open.addAll(p.doors.get(SanctuaryPlan.TREASURY));
        for (BlockPos b : p.chests) check(reach(walk(p, open), b), t + "chest at " + b.toShortString(), fails);
        check(p.chests.size() == 13, t + "13 chests, " + p.chests.size(), fails);

        // the bulb wall has an answer (all 512 sets of moves)
        boolean[] start = new boolean[9];
        for (int k = 0; k < 9; k++) {
            BlockPos b = p.bulbs.get(k);
            start[k] = p.get(b.getX(), b.getY(), b.getZ()).getValue(CopperBulbBlock.LIT);
        }
        boolean solved = false, lit = true;
        for (boolean x : start) lit &= x;
        for (int m = 0; m < 512 && !solved; m++) {
            boolean[] l = start.clone();
            for (int k = 0; k < 9; k++) if ((m >> k & 1) != 0) SanctuaryPlan.press(l, k);
            solved = true;
            for (boolean x : l) solved &= x;
        }
        check(solved && !lit, t + "bulb wall", fails);

        // the floor: one unbroken path from the first row to the last
        check(p.path.get(0) < SanctuaryPlan.LOW_W && p.path.get(p.path.size() - 1) >= SanctuaryPlan.LOW_W * (SanctuaryPlan.LOW_D - 1), t + "path ends", fails);
        for (int k = 1; k < p.path.size(); k++) {
            int a = p.path.get(k - 1), b = p.path.get(k), dx = Math.abs(a % SanctuaryPlan.LOW_W - b % SanctuaryPlan.LOW_W), dz = Math.abs(a / SanctuaryPlan.LOW_W - b / SanctuaryPlan.LOW_W);
            check(dx + dz == 1, t + "path step " + k, fails);
        }
    }

    public static String run(ServerLevel world, BlockPos base) {
        List<String> fails = new ArrayList<>();
        checks = 0;
        for (long s = 1; s <= 40; s++) plan(s * 7919, fails);
        for (var g : Legends.GROUPS.entrySet()) for (String s : g.getValue()) check(g.getKey().equals(Legends.group("cobblemon:" + s)), "group of " + s, fails);
        if (CobblemonActors.available()) {
            for (String[] r : SanctuaryPlan.SPECIES) for (String s : r) {
                Entity e = CobblemonActors.createShiny(world, s, 60, 1.9f, 4.4f);
                check(e != null, "shiny " + s, fails);
                if (e == null) continue;
                check(e.getBbWidth() <= 2.05f && e.getBbHeight() <= 4.6f, s + " fits its room: " + e.getBbWidth() + " x " + e.getBbHeight(), fails);
                e.discard();
            }
        }

        // a real one, far from everything; the world's own (if any) is put back
        SanctuaryState st = SanctuaryState.get(world.getServer());
        var before = st.save(new net.minecraft.nbt.CompoundTag(), world.registryAccess());
        try {
            int x = base.getX() + 600, z = base.getZ() + 600;
            for (int cx = x >> 4; cx <= (x + SanctuaryPlan.W) >> 4; cx++) for (int cz = z >> 4; cz <= (z + SanctuaryPlan.D) >> 4; cz++) world.getChunk(cx, cz);
            TickBuilder.Job job = Sanctuary.testJob(world, x, z);
            boolean done = false;
            for (int n = 0; n < 2000 && !done; n++) done = job.step(new TickBuilder.Budget(1_000_000, System.nanoTime() + 5_000_000_000L));
            check(done, "built", fails);
            job.finish(done);
            SanctuaryPlan p = Sanctuary.plan(st);
            BlockPos o = st.origin;
            int items = 0, packs = 0;
            for (BlockPos c : p.chests) {
                if (!(world.getBlockEntity(o.offset(c)) instanceof Container ct)) { fails.add("chest missing " + c.toShortString()); continue; }
                int here = 0;
                for (int k = 0; k < ct.getContainerSize(); k++) if (!ct.getItem(k).isEmpty()) {
                    here++;
                    if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(ct.getItem(k).getItem()).getPath().contains("booster")
                            || dev.tcgshop.world.TrashLoot.isPack(ct.getItem(k))) packs++;
                }
                items += here;
                check(here >= 6, "chest " + c.toShortString() + " holds " + here, fails);
            }
            check(packs >= p.chests.size(), "booster packs in the chests: " + packs + " of " + items, fails);
            check(world.getBlockEntity(o.offset(p.plates.get(0))) instanceof SignBlockEntity sg && !sg.getFrontText().getMessage(3, false).getString().isEmpty(), "plates are engraved", fails);
            check(p.plates.size() == Legends.GROUPS.size(), "a plate for every group", fails);
            check(ProtectedBoxes.protects(world, o.offset(p.lever)), "protected", fails);

            // the stair: from the ground to the hall, one step at a time
            int cx = o.getX() + 30, cz = o.getZ() + 4;
            check(!world.getBlockState(new BlockPos(cx + 2, st.ground - 1, cz + 3)).isAir() && world.getBlockState(new BlockPos(cx, st.ground + 1, cz + 6)).isAir(), "house floor and door", fails);
            Set<BlockPos> seen = new HashSet<>();
            ArrayDeque<BlockPos> q = new ArrayDeque<>();
            BlockPos first = o.offset(p.entry);
            q.add(first);
            seen.add(first);
            boolean up = false;
            while (!q.isEmpty() && !up && seen.size() < 60_000) {
                BlockPos a = q.poll();
                if (a.getY() >= st.ground && a.getZ() >= o.getZ() + 11) up = true;
                for (Direction d : Direction.Plane.HORIZONTAL) for (int dy = -1; dy <= 1; dy++) {
                    BlockPos b = a.relative(d).above(dy);
                    if (seen.contains(b) || !free(world, b) || !free(world, b.above()) || free(world, b.below()) || dy > 0 && !free(world, a.above(2))) continue;
                    seen.add(b);
                    q.add(b);
                }
            }
            check(up, "you can walk from the hall up and out of the door", fails);

            for (int k = 0; k < SanctuaryPlan.LOCKS; k++) {
                Sanctuary.solve(world, k, null);
                check(st.has(k) && world.getBlockState(o.offset(p.seals.get(k))).getValue(CopperBulbBlock.LIT), "seal " + k, fails);
                List<BlockPos> next = p.doors.get(k + 1 < SanctuaryPlan.LOCKS ? k + 1 : 6);
                check(world.getBlockState(o.offset(next.get(0))).isAir(), "door after lock " + k, fails);
            }
            check(world.getBlockState(o.offset(p.doors.get(SanctuaryPlan.TREASURY).get(0))).is(TowerBlocks.GATE), "the treasury waits for the lever", fails);
            Sanctuary.testRelease(world);
            check(world.getBlockState(o.offset(p.cells.get(0).front().get(0))).isAir() && world.getBlockState(o.offset(p.cells.get(99).front().get(14))).isAir(), "every cell opens", fails);
            check(world.getBlockState(o.offset(p.doors.get(SanctuaryPlan.TREASURY).get(0))).isAir(), "the treasury opens", fails);
        } catch (Throwable t) {
            dev.tcgshop.TcgShop.LOGGER.warn("[selftest] sanctuary", t);
            fails.add("exception " + t);
        } finally {
            Sanctuary.testRestore(world.getServer(), before);
        }
        return fails.isEmpty() ? "OK (" + checks + " checks)" : "FAIL " + fails.size() + ": " + String.join("; ", fails.subList(0, Math.min(12, fails.size())));
    }

    private static boolean free(ServerLevel w, BlockPos b) {
        var c = w.getBlockState(b).getCollisionShape(w, b);
        return c.isEmpty() || c.max(net.minecraft.core.Direction.Axis.Y) <= 0.0625; // a carpet is walked over
    }
}
