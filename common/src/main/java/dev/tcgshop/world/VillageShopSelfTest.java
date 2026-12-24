package dev.tcgshop.world;

import dev.tcgshop.TcgShop;
import dev.tcgshop.shop.DisplayKind;
import dev.tcgshop.world.anchor.StructureAnchorBlockEntity;
import dev.tcgshop.world.design.StructureDesign;
import dev.tcgshop.world.protect.ProtectedBoxes;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.phys.AABB;

/**
 * 1.9.0 (Phase 5) selftest "village_shops" (/tcgshop debug selftest):
 * <ul>
 *   <li>the structure, its structure set (random_spread 17 / 6) and the structure tag are registered, index.json lists
 *       the 70 designs (14 archetypes x 5 themes) and every one loads;</li>
 *   <li>every design passes the Java side of tools/validate_designs.py (marker counts, display kinds and footprints
 *       through DisplayKind.offset, anchor cell, palette parsed);</li>
 *   <li>every design is built next to the test spot (all four facings in turn) with VillageShopPiece.place: the anchor
 *       block and its block entity are there and every static block came out as designed;</li>
 *   <li>with a test box registered in ProtectedBoxes: a mob can't destroy a wall (MobGriefProtectMixin), a TNT-sized
 *       blast inside breaks nothing (ExplosionProtectMixin) and a piston can't push into the box (PistonProtectMixin).</li>
 * </ul>
 * Everything it builds is put back afterwards. Returns a summary; problems are logged as FAIL lines.
 */
public final class VillageShopSelfTest {
    private VillageShopSelfTest() {}

    private static final String KIND = "selftest";
    private static final int FOUNDATION = 4;

    public static String run(ServerLevel world, BlockPos base) {
        List<String> fails = new ArrayList<>();
        // ---- registration
        var reg = world.registryAccess();
        Structure st = reg.registryOrThrow(Registries.STRUCTURE).get(VillageShops.VILLAGE_SHOP);
        if (st == null || st.type() != VillageShops.VILLAGE_SHOP_TYPE) fails.add("structure tcgshop:village_card_shop missing or of the wrong type");
        StructureSet set = reg.registryOrThrow(Registries.STRUCTURE_SET).get(VillageShops.VILLAGE_SHOP_SET);
        if (set == null) fails.add("structure set tcgshop:village_card_shop missing");
        else if (!(set.placement() instanceof RandomSpreadStructurePlacement rs) || rs.spacing() != 8 || rs.separation() != 3)
            fails.add("structure set tcgshop:village_card_shop is not random_spread 8/3");
        var tag = reg.registryOrThrow(Registries.STRUCTURE).getTag(VillageShops.VILLAGE_SHOPS_TAG);
        if (tag.isEmpty() || tag.get().stream().noneMatch(h -> h.is(VillageShops.VILLAGE_SHOP))) fails.add("structure tag village_card_shops lacks the shop");
        // ---- designs
        List<String> ids = StructureDesign.ids(VillageShopStructure.FOLDER);
        if (ids.size() != 70) fails.add("index.json lists " + ids.size() + " designs, want 70");
        for (String a : VillageShopStructure.ARCHETYPES)
            for (String t : VillageShopStructure.THEMES)
                if (!ids.contains(a + "_" + t)) fails.add("design " + a + "_" + t + " missing from index.json");
        int loaded = 0, placed = 0, blocks = 0;
        BlockPos spot = base.offset(48, 0, 0);
        boolean protTested = false;
        for (int i = 0; i < ids.size(); i++) {
            StructureDesign d = StructureDesign.get(VillageShopStructure.FOLDER, ids.get(i));
            if (d == null) {
                fails.add(ids.get(i) + ": does not load");
                continue;
            }
            loaded++;
            for (String p : validate(d)) fails.add(d.id + ": " + p);
            Direction facing = Direction.from2DDataValue(i % 4);
            try {
                blocks += buildAndCheck(world, d, spot, facing, fails, !protTested);
                protTested = true;
                placed++;
            } catch (RuntimeException e) {
                fails.add(d.id + ": placement threw " + e);
            }
        }
        String villages = villages(world, st, set, fails); // 2.7.1
        for (String f : fails) TcgShop.LOGGER.error("[selftest] village_shops FAIL: {}", f);
        return loaded + "/70 designs loaded, " + placed + " built (" + blocks + " blocks checked), protection "
                + (protTested ? "tested" : "NOT tested") + ", " + villages + ", " + (fails.isEmpty() ? "all ok" : fails.size() + " FAIL");
    }

    /**
     * 2.7.1: villages of this seed that get a shop beside them, without generating a chunk: every shop start near a village
     * is worked out and must be clear of its houses. At least 80 % of the villages must have one.
     */
    private static String villages(ServerLevel world, Structure shop, StructureSet shopSet, List<String> fails) {
        if (shop == null || shopSet == null || !(shopSet.placement() instanceof RandomSpreadStructurePlacement grid)) return "villages NOT tested";
        var reg = world.registryAccess();
        var src = world.getChunkSource();
        var gen = src.getGenerator();
        long seed = world.getSeed(), t0 = System.currentTimeMillis();
        List<String> sets = WorldLootConfig.INSTANCE.villageStructureSets;
        int found = 0, with = 0, touching = 0;
        long layouts = 0, layoutMax = 0;
        for (String name : sets) {
            StructureSet vs = reg.registryOrThrow(Registries.STRUCTURE_SET).get(net.minecraft.resources.ResourceLocation.parse(name));
            if (vs == null || !(vs.placement() instanceof RandomSpreadStructurePlacement pl)) continue;
            for (int i = 0; i < 900 && found < 80 && System.currentTimeMillis() - t0 < 12_000; i++) {
                var cp = pl.getPotentialStructureChunk(seed, (i % 30 - 15) * pl.spacing(), (i / 30 - 15) * pl.spacing());
                BlockPos village = new BlockPos(cp.getMiddleBlockX(), 0, cp.getMiddleBlockZ());
                var ctx = new Structure.GenerationContext(reg, gen, gen.getBiomeSource(), src.randomState(), world.getStructureManager(), seed, cp, world, b -> true);
                long a = System.nanoTime();
                List<BoundingBox> houses = VillageAdjacentPlacement.villagePieces(ctx, village, sets);
                a = (System.nanoTime() - a) / 1_000_000;
                layouts += a;
                layoutMax = Math.max(layoutMax, a);
                if (houses == null || houses.isEmpty()) continue;
                found++;
                boolean has = false;
                for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                    var sc = grid.getPotentialStructureChunk(seed, cp.x + dx * grid.spacing(), cp.z + dz * grid.spacing());
                    var start = shop.generate(reg, gen, gen.getBiomeSource(), src.randomState(), world.getStructureManager(), seed, sc, 0, world, shop.biomes()::contains);
                    if (!start.isValid()) continue;
                    BoundingBox b = start.getPieces().get(0).getBoundingBox();
                    if (VillageAdjacentPlacement.gap(houses, b.getCenter().getX(), b.getCenter().getZ(), 0, 0) > 60) continue; // another village's
                    has = true;
                    for (BoundingBox h : houses) if (h.intersects(b.minX(), b.minZ(), b.maxX(), b.maxZ())) { touching++; break; }
                }
                if (has) with++;
            }
        }
        if (touching > 0) fails.add(touching + " shops placed on a village house");
        if (found >= 10 && with < found * 0.8) fails.add("only " + with + " of " + found + " villages get a shop");
        return with + "/" + found + " villages with a shop (" + (System.currentTimeMillis() - t0) + " ms, layouts " + layouts + " ms, slowest " + layoutMax + ")";
    }

    /** The Java side of tools/validate_designs.py (village rules). */
    static List<String> validate(StructureDesign d) {
        List<String> out = new ArrayList<>();
        if (d.w < 9 || d.w > 15 || d.h < 6 || d.h > 16 || d.d < 9 || d.d > 15) out.add("size " + d.w + "x" + d.h + "x" + d.d);
        if (!"village_shop".equals(d.kind)) out.add("kind " + d.kind);
        if (!VillageShopStructure.ARCHETYPES.contains(d.archetype) || !VillageShopStructure.THEMES.contains(d.theme)) out.add("archetype/theme");
        LongOpenHashSet cells = new LongOpenHashSet();
        for (int i = 0; i + 3 < d.blocks.length; i += 4) cells.add(BlockPos.asLong(d.blocks[i], d.blocks[i + 1], d.blocks[i + 2]));
        for (int i = 0; i < d.palette.length; i++) if (d.palette[i].isAir()) out.add("palette[" + i + "] did not parse");
        if (d.ay != 0 || cells.contains(BlockPos.asLong(d.ax, d.ay, d.az)) || d.ax < 0 || d.ax >= d.w || d.az < 0 || d.az >= d.d)
            out.add("bad anchor cell");
        Map<String, Integer> count = new HashMap<>();
        for (StructureDesign.Marker m : d.markers()) count.merge(m.type(), 1, Integer::sum);
        int keeper = count.getOrDefault("keeper", 0), guards = count.getOrDefault("guard", 0), displays = count.getOrDefault("display", 0);
        if (keeper != 1) out.add(keeper + " keepers");
        if (guards < 2 || guards > 3) out.add(guards + " guards");
        if (count.getOrDefault("door", 0) < 1) out.add("no door");
        if (count.getOrDefault("sign", 0) < 1) out.add("no sign");
        if (count.getOrDefault("reinforce", 0) != 1) out.add("reinforce markers != 1");
        if (displays < 1 || displays > 6) out.add(displays + " displays");
        int counters = 0, showcases = 0, boxes = 0;
        LongOpenHashSet parts = new LongOpenHashSet();
        for (StructureDesign.Marker m : d.markers("display")) {
            DisplayKind k;
            try {
                k = DisplayKind.valueOf(m.kind());
            } catch (IllegalArgumentException e) {
                out.add("unknown display kind " + m.kind());
                continue;
            }
            if (k == DisplayKind.COUNTER) counters++;
            if (k == DisplayKind.SHOWCASE) showcases++;
            if (k == DisplayKind.BOX_SHELF || k == DisplayKind.BOX_PALLET) boxes++;
            for (int p = 0; p < k.parts(); p++) {
                int[] c = k.cell(p);
                BlockPos o = DisplayKind.offset(m.facing(), c[0], c[1], c[2]);
                int x = m.x() + o.getX(), y = m.y() + o.getY(), z = m.z() + o.getZ();
                long key = BlockPos.asLong(x, y, z);
                if (x < 0 || y < 0 || z < 0 || x >= d.w || y >= d.h || z >= d.d || cells.contains(key) || !parts.add(key))
                    out.add(k + " at " + m.x() + "," + m.y() + "," + m.z() + ": part " + x + "," + y + "," + z + " blocked");
            }
        }
        if (counters < 1) out.add("no COUNTER");
        if (showcases != 1) out.add(showcases + " SHOWCASE");
        if (boxes < 1) out.add("no BOX_SHELF/BOX_PALLET");
        return out;
    }

    /** Builds the design at `spot`, checks it, optionally tests the protection, then puts everything back. */
    private static int buildAndCheck(ServerLevel world, StructureDesign d, BlockPos spot, Direction facing, List<String> fails, boolean protection) {
        BoundingBox bb = d.boundingBox(spot, facing);
        // snapshot (a margin around for the blast, the foundation below)
        Map<BlockPos, BlockState> saved = new HashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(bb.minX() - 6, bb.minY() - FOUNDATION - 1, bb.minZ() - 6, bb.maxX() + 6, bb.maxY() + 6, bb.maxZ() + 6))
            saved.put(p.immutable(), world.getBlockState(p));
        int checked = 0;
        try {
            VillageShopPiece.place(world, BoundingBox.infinite(), d, spot, facing, KIND, 1234L, FOUNDATION);
            if (!world.getBlockState(spot).is(VillageShops.ANCHOR)) fails.add(d.id + ": no anchor block");
            else if (!(world.getBlockEntity(spot) instanceof StructureAnchorBlockEntity be) || !KIND.equals(be.kind()) || !d.id.equals(be.designId())
                    || be.facing() != facing || !VillageShopStructure.FOLDER.equals(be.folder()) || be.design() != d)
                fails.add(d.id + ": anchor block entity not filled");
            int wrong = 0;
            for (int i = 0; i + 3 < d.blocks.length; i += 4) {
                BlockPos q = d.world(spot, facing, d.blocks[i], d.blocks[i + 1], d.blocks[i + 2]);
                if (world.getBlockState(q) != d.state(d.blocks[i + 3], facing)) wrong++;
                checked++;
            }
            if (wrong > 0) fails.add(d.id + " facing " + facing + ": " + wrong + " static blocks differ from the design");
            if (protection) protection(world, d, spot, facing, bb, fails);
        } finally {
            for (Map.Entry<BlockPos, BlockState> e : saved.entrySet())
                if (world.getBlockState(e.getKey()) != e.getValue()) world.setBlock(e.getKey(), e.getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            AABB area = new AABB(bb.minX() - 8, bb.minY() - 8, bb.minZ() - 8, bb.maxX() + 9, bb.maxY() + 9, bb.maxZ() + 9);
            for (ItemEntity it : world.getEntitiesOfClass(ItemEntity.class, area)) it.discard();
        }
        return checked;
    }

    private static void protection(ServerLevel world, StructureDesign d, BlockPos spot, Direction facing, BoundingBox bb, List<String> fails) {
        AABB box = d.box(spot, facing);
        ProtectedBoxes.Provider prov = (level, area, out) -> {
            if (level == world && box.intersects(area)) out.add(new ProtectedBoxes.Box(ProtectedBoxes.Kind.NPC_SHOP, "selftest_" + d.id, box));
        };
        ProtectedBoxes.register(ProtectedBoxes.Kind.NPC_SHOP, prov);
        try {
            // a wall block (y = 2) of the design
            BlockPos wall = null;
            for (int i = 0; i + 3 < d.blocks.length && wall == null; i += 4)
                if (d.blocks[i + 1] == 2 && d.state(d.blocks[i + 3], facing).isSolidRender(world, BlockPos.ZERO)) wall = d.world(spot, facing, d.blocks[i], 2, d.blocks[i + 2]);
            if (wall == null) {
                fails.add(d.id + ": no solid wall block to test");
                return;
            }
            if (!ProtectedBoxes.protects(world, wall)) fails.add("ProtectedBoxes does not protect a registered box");
            // mob griefing
            Zombie z = EntityType.ZOMBIE.create(world);
            if (z != null) {
                z.moveTo(wall.getX() + 0.5, wall.getY(), wall.getZ() + 0.5, 0, 0);
                BlockState before = world.getBlockState(wall);
                boolean destroyed = world.destroyBlock(wall, false, z, 512);
                if (destroyed || world.getBlockState(wall) != before) fails.add("a mob destroyed a protected block (MobGriefProtectMixin)");
                z.discard();
            }
            // TNT-sized blast in the middle of the shop
            Map<BlockPos, BlockState> design = new HashMap<>();
            for (int i = 0; i + 3 < d.blocks.length; i += 4) {
                BlockPos q = d.world(spot, facing, d.blocks[i], d.blocks[i + 1], d.blocks[i + 2]);
                design.put(q, world.getBlockState(q));
            }
            BlockPos mid = d.world(spot, facing, d.w / 2, 2, d.d / 2);
            world.explode(null, mid.getX() + 0.5, mid.getY() + 0.5, mid.getZ() + 0.5, 4.0f, Level.ExplosionInteraction.TNT);
            int blown = 0;
            for (Map.Entry<BlockPos, BlockState> e : design.entrySet()) if (world.getBlockState(e.getKey()) != e.getValue()) blown++;
            if (blown > 0) fails.add("a blast inside broke " + blown + " protected blocks (ExplosionProtectMixin)");
            // piston outside pushing a block into the box
            int y = bb.minY() + 2, zMid = (bb.minZ() + bb.maxZ()) / 2;
            BlockPos piston = new BlockPos(bb.minX() - 2, y, zMid), pushed = piston.east();
            world.setBlock(pushed, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            if (world.getBlockState(pushed.east()).isAir() || world.getBlockState(pushed.east()).getPistonPushReaction() == net.minecraft.world.level.material.PushReaction.NORMAL) {
                if (new PistonStructureResolver(world, piston, Direction.EAST, true).resolve())
                    fails.add("a piston outside could push into a protected box (PistonProtectMixin)");
            }
        } finally {
            ProtectedBoxes.unregister(ProtectedBoxes.Kind.NPC_SHOP, prov);
        }
    }
}
