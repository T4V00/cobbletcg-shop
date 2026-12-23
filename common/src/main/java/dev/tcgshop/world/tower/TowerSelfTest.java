package dev.tcgshop.world.tower;

import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.TrainerBattle;
import dev.tcgshop.duel.Cosmetics;
import dev.tcgshop.ptcg.PtcgDuels;
import dev.tcgshop.ptcg.challenge.ChallengeRegistry;
import dev.tcgshop.world.design.StructureDesign;
import dev.tcgshop.world.protect.ProtectedBoxes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 1.9.0 selftest "tower": the floor table (levels, forced deck, rewards, teams), every tower design and its markers,
 * the cleared-floor bitmask, the loss cooldown, the vault claim rule, the lift's floor detection, the unbreakable gate /
 * lift / prize blocks (placed at base and removed), the prize block entity round trip, the protected box, the cosmetic
 * and the advancements. Logs a FAIL line per problem; returns a summary.
 */
public final class TowerSelfTest {
    private TowerSelfTest() {}

    public static String run(ServerLevel world, BlockPos base) {
        List<String> bad = new ArrayList<>();
        floorTable(bad);
        designs(bad);
        bitmask(bad);
        cooldownAndPrize(bad);
        blocks(world, base, bad);
        box(world, base, bad);
        if (!Cosmetics.exists(TowerRewards.COSMETIC)) bad.add("cosmetic " + TowerRewards.COSMETIC + " missing");
        for (String a : new String[]{"tower_floor_1", "tower_conqueror", "tower_prize"})
            if (world.getServer().getAdvancements().get(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, a)) == null) bad.add("advancement " + a + " missing");
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] tower FAIL: {}", b);
        return bad.isEmpty() ? "OK" : "FAIL (" + bad.size() + "): " + String.join("; ", bad);
    }

    private static void floorTable(List<String> bad) {
        TowerConfig d = new TowerConfig(); // defaults, whatever the server's file says
        if (!java.util.Arrays.equals(d.tcgLevels, new int[]{2, 2, 2, 3, 3})) bad.add("tcg levels " + java.util.Arrays.toString(d.tcgLevels));
        for (int lv : d.tcgLevels) if (lv < 0 || lv >= PtcgDuels.LEVELS.length) bad.add("tcg level out of range " + lv);
        if (d.tcgForcedDecks.length != 5 || d.tcgForcedDecks[2].isBlank()) bad.add("floor 3 has no forced meta deck");
        for (String f : d.tcgForcedDecks)
            if (!f.isBlank() && ChallengeRegistry.resolveDeck(d.tcgFormat, List.of(f)) == null) bad.add("forced deck " + d.tcgFormat + "/" + f + " not in the pool");
        if (!java.util.Arrays.equals(d.floorRewards, new long[]{2_000, 4_000, 7_000, 12_000, 20_000})) bad.add("floor rewards");
        if (!java.util.Arrays.equals(d.pokemonTeamSizes, new int[]{3, 4, 5, 6, 6})) bad.add("team sizes");
        if (!java.util.Arrays.equals(d.pokemonLevelBonus, new int[]{0, 2, 4, 6, 8})) bad.add("level bonus");
        if (!java.util.Arrays.equals(d.pokemonSkill, new int[]{3, 4, 5, 5, 5})) bad.add("skill");
        if (d.cooldownTicks() != 12_000) bad.add("cooldown ticks " + d.cooldownTicks());
        if (!TowerConfig.PER_PLAYER.equals(d.towerPrizeMode)) bad.add("default prize mode " + d.towerPrizeMode);
        if (Towers.THEMES.length != 6 || Towers.NAMES.length != 6 || Towers.POOLS.size() != 6) bad.add("theme / name / pool tables");
        for (int f = 1; f <= 5; f++) {
            List<String> pool = Towers.POOLS.get(f);
            if (pool.size() < 6) bad.add("floor " + f + " pool has " + pool.size() + " (< 6)");
            for (String s : pool) if (s.contains("level=") || s.indexOf('|') < 0 || s.indexOf(' ') < 0) bad.add("pool spec " + s);
            // 1.9.0: the biggest team of the floor, built the way a battle builds it, parses back with the asked level
            List<String> team = TrainerBattle.teamFromPool(pool, net.minecraft.util.RandomSource.create(f), d.pokemonTeamSizes[f - 1], 57);
            if (team.size() != d.pokemonTeamSizes[f - 1]) bad.add("floor " + f + " team size " + team.size());
            java.util.Set<String> species = new java.util.HashSet<>();
            for (String s : team) {
                TrainerBattle.Spec sp = TrainerBattle.parseSpec(s);
                if (sp.level() != 57 || sp.evs().size() != 2 || !species.add(sp.species())) bad.add("floor " + f + " team spec " + s);
            }
        }
        // team level: party +bonus, clamped to the configured window (uses the live config, defaults expected)
        TowerConfig live = TowerConfig.INSTANCE;
        TowerConfig.INSTANCE = d;
        try {
            if (Towers.teamLevel(50, 5) != 58) bad.add("team level 50+8 = " + Towers.teamLevel(50, 5));
            if (Towers.teamLevel(98, 4) != 100) bad.add("team level cap = " + Towers.teamLevel(98, 4));
            if (Towers.teamLevel(1, 1) != 10) bad.add("team level floor = " + Towers.teamLevel(1, 1));
        } finally {
            TowerConfig.INSTANCE = live;
        }
    }

    private static void designs(List<String> bad) {
        List<String> ids = StructureDesign.ids(TowerStructure.FOLDER);
        if (ids.isEmpty()) bad.add("no tower designs in " + TowerStructure.FOLDER);
        for (String id : ids) {
            StructureDesign d = StructureDesign.get(TowerStructure.FOLDER, id);
            if (d == null) { bad.add("design " + id + " does not load"); continue; }
            if (d.w < 17 || d.w > 27 || d.d != d.w || d.h < 50 || d.h > 84) bad.add(id + ": size " + d.w + "x" + d.h + "x" + d.d);
            if (d.markers("receptionist").size() != 1) bad.add(id + ": receptionist markers " + d.markers("receptionist").size());
            if (d.markers("prize").size() != 1) bad.add(id + ": prize markers " + d.markers("prize").size());
            if (d.markers("door").isEmpty()) bad.add(id + ": no door");
            floors(bad, id, d, "master", 1, 5);
            floors(bad, id, d, "lift", 0, 5);
            floors(bad, id, d, "arrive", 1, 6);
            boolean gate = false;
            for (BlockState s : d.palette) if (s.is(TowerBlocks.GATE)) gate = true;
            if (!gate) bad.add(id + ": no tower_gate in the palette");
            // every lift marker is a lift block of that floor
            for (StructureDesign.Marker m : d.markers("lift")) {
                boolean found = false;
                for (int i = 0; i + 3 < d.blocks.length; i += 4)
                    if (d.blocks[i] == m.x() && d.blocks[i + 1] == m.y() && d.blocks[i + 2] == m.z()) {
                        BlockState s = d.palette[d.blocks[i + 3]];
                        found = s.is(TowerBlocks.LIFT) && s.getValue(TowerLiftBlock.FLOOR) == m.floor();
                    }
                if (!found) bad.add(id + ": lift marker " + m.floor() + " is not a tower_lift[floor=" + m.floor() + "]");
            }
            // walk levels rise floor by floor (the lift's floor detection relies on it)
            int last = Integer.MIN_VALUE;
            for (int f = 0; f <= 5; f++) {
                StructureDesign.Marker m = null;
                for (StructureDesign.Marker x : d.markers("lift")) if (x.floor() == f) m = x;
                if (m == null) continue;
                if (m.y() <= last) bad.add(id + ": lift " + f + " not above lift " + (f - 1));
                last = m.y();
            }
        }
    }

    private static void floors(List<String> bad, String id, StructureDesign d, String type, int from, int to) {
        boolean[] seen = new boolean[to + 1];
        for (StructureDesign.Marker m : d.markers(type)) {
            if (m.floor() < from || m.floor() > to) bad.add(id + ": " + type + " marker on floor " + m.floor());
            else if (seen[m.floor()]) bad.add(id + ": two " + type + " markers on floor " + m.floor());
            else seen[m.floor()] = true;
        }
        for (int f = from; f <= to; f++) if (!seen[f]) bad.add(id + ": no " + type + " marker on floor " + f);
    }

    private static void bitmask(List<String> bad) {
        int m = 0;
        if (!TowerState.has(m, 0)) bad.add("floor 0 must always be open");
        if (TowerState.has(m, 1) || TowerState.next(m) != 1 || TowerState.all(m)) bad.add("empty mask");
        m = TowerState.with(m, 1);
        m = TowerState.with(m, 2);
        if (!TowerState.has(m, 2) || TowerState.has(m, 3) || TowerState.next(m) != 3 || TowerState.count(m) != 2) bad.add("mask after 1,2 = " + m);
        if (TowerState.with(m, 0) != m || TowerState.with(m, 6) != m) bad.add("out-of-range floors change the mask");
        for (int f = 3; f <= 5; f++) m = TowerState.with(m, f);
        if (!TowerState.all(m) || m != TowerState.ALL || TowerState.next(m) != 6 || TowerState.count(m) != 5) bad.add("full mask = " + m);
        if (TowerState.with(m, 3) != m) bad.add("clearing twice changes the mask");
        int[] walk = {1, 9, 17, 25, 33, 41, 49};
        int[][] cases = {{1, 0}, {8, 0}, {9, 1}, {16, 1}, {33, 4}, {48, 5}, {49, 6}, {60, 6}, {-5, 0}};
        for (int[] c : cases) if (Towers.floorAt(walk, c[0]) != c[1]) bad.add("floorAt y=" + c[0] + " = " + Towers.floorAt(walk, c[0]) + " (want " + c[1] + ")");
    }

    private static void cooldownAndPrize(List<String> bad) {
        // per_player: everyone who cleared claims once; first_only: only while nobody took it
        if (TowerState.mayClaim(false, false, false, false)) bad.add("claim without clearing");
        if (!TowerState.mayClaim(false, true, false, true)) bad.add("per_player claim after someone else");
        if (TowerState.mayClaim(false, true, true, false)) bad.add("per_player double claim");
        if (!TowerState.mayClaim(true, true, false, false)) bad.add("first_only first claim");
        if (TowerState.mayClaim(true, true, false, true)) bad.add("first_only second claimer");
        // the vault card: seeded, a card, worth the configured window (the cached pool scan runs once)
        ItemStack a = TowerRewards.rollPrize(42L), b = TowerRewards.rollPrize(42L);
        if (a.isEmpty()) bad.add("no vault card candidates (prices not loaded?)");
        else {
            if (!ItemStack.isSameItem(a, b)) bad.add("vault card not seeded");
            if (!dev.masterball.api.card.CardInfo.isCard(a)) bad.add("vault prize is not a card: " + a);
            Long v = TowerRewards.valueOf(a);
            TowerConfig c = TowerConfig.INSTANCE;
            if (v == null || v > c.prizeMaxValue) bad.add("vault card value " + v + " over " + c.prizeMaxValue);
        }
    }

    private static void blocks(ServerLevel world, BlockPos base, List<String> bad) {
        BlockPos gp = base.offset(3, 0, 3), lp = gp.east(), pp = lp.east();
        BlockState[] old = {world.getBlockState(gp), world.getBlockState(lp), world.getBlockState(pp)};
        try {
            world.setBlock(gp, TowerBlocks.GATE.defaultBlockState(), 3);
            world.setBlock(lp, TowerBlocks.LIFT.defaultBlockState().setValue(TowerLiftBlock.FLOOR, 5), 3);
            world.setBlock(pp, TowerBlocks.PRIZE.defaultBlockState().setValue(TowerPrizeBlock.FACING, Direction.EAST), 3);
            for (BlockPos p : new BlockPos[]{gp, lp, pp}) {
                BlockState s = world.getBlockState(p);
                if (s.getDestroySpeed(world, p) >= 0) bad.add(s.getBlock() + " is breakable");
                if (s.getBlock().getExplosionResistance() < 3_000_000f) bad.add(s.getBlock() + " is not blast proof");
            }
            if (world.getBlockState(lp).getValue(TowerLiftBlock.FLOOR) != 5) bad.add("lift floor property");
            if (!(world.getBlockEntity(pp) instanceof TowerPrizeBlockEntity be)) bad.add("prize block has no block entity");
            else {
                be.setup("selftest", new ItemStack(Items.DIAMOND));
                CompoundTag tag = be.saveWithoutMetadata(world.registryAccess());
                TowerPrizeBlockEntity copy = new TowerPrizeBlockEntity(pp, world.getBlockState(pp));
                copy.loadWithComponents(tag, world.registryAccess());
                if (!copy.card().is(Items.DIAMOND) || !"selftest".equals(copy.towerId())) bad.add("prize block entity round trip");
                be.clearCard();
                if (!be.card().isEmpty()) bad.add("prize clearCard");
            }
        } finally {
            world.setBlock(pp, old[2].is(TowerBlocks.PRIZE) ? Blocks.AIR.defaultBlockState() : old[2], 3);
            world.setBlock(lp, old[1].is(TowerBlocks.LIFT) ? Blocks.AIR.defaultBlockState() : old[1], 3);
            world.setBlock(gp, old[0].is(TowerBlocks.GATE) ? Blocks.AIR.defaultBlockState() : old[0], 3);
        }
    }

    private static void box(ServerLevel world, BlockPos base, List<String> bad) {
        TowerState st = TowerState.get(world);
        String id = "selftest_" + UUID.randomUUID();
        AABB box = new AABB(base.getX() - 8, base.getY() - 1, base.getZ() - 8, base.getX() + 9, base.getY() + 55, base.getZ() + 9);
        try {
            TowerState.Tower t = st.add(id, "selftest", base, Direction.SOUTH, 42L, box);
            if (!ProtectedBoxes.protects(world, base)) bad.add("tower box not protected (ProtectedBoxes TOWER provider)");
            ProtectedBoxes.Box b = ProtectedBoxes.at(world, base.above(10));
            if (b == null || b.kind() != ProtectedBoxes.Kind.TOWER || !id.equals(b.id())) bad.add("ProtectedBoxes.at inside the tower = " + b);
            if (st.towerAt(base.above(3)) != t) bad.add("towerAt");
            if (st.towerAt(base.offset(20, 0, 0)) != null) bad.add("towerAt outside");
            UUID p = UUID.randomUUID();
            if (TowerState.clearedAll(world, id, p)) bad.add("clearedAll for a new player");
            TowerState.Progress pr = t.of(p);
            for (int f = 1; f <= 5; f++) pr.mask = TowerState.with(pr.mask, f);
            if (!TowerState.clearedAll(world, id, p)) bad.add("clearedAll after five floors");
            // loss cooldown: 10 minutes of game time
            long now = world.getGameTime();
            pr.lossUntil = now + new TowerConfig().cooldownTicks();
            if (pr.lossUntil - now != 12_000) bad.add("cooldown window");
            if (Towers.boxOf(world, id) == null) bad.add("boxOf");
        } finally {
            st.remove(id);
        }
        if (st.byId(id) != null) bad.add("selftest tower not removed");
    }
}
