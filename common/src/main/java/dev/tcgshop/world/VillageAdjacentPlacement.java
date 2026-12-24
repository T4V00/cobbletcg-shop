package dev.tcgshop.world;

import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0 (Phase 5): "near a village" placement shared by the Bankrupt Card Shop, the village card shops, the TCG Tower
 * and the TCG Gyms (pulled out of BankruptShopStructure; same numbers and random draws for the bankrupt shop).
 * <p>
 * The structure set proposes one candidate chunk per region. {@link #pick} looks for a village start of the configured
 * sets ({@link WorldLootConfig#villageStructureSets}) within {@code villageSearch} blocks, computed from the village
 * set's own random_spread placement and checked against the biome at the village spot. With a village: roll
 * {@code nearVillageChance}, then up to {@code tries} spots {@code minDistance..maxDistance} blocks from the village start
 * on the candidate's side (+-60 degrees) with flat dry ground. Without one (or near chance 0): roll
 * {@code standaloneChance} and build at the candidate chunk. {@code minVillageDistance} > 0 rejects candidates with a
 * village that close (the Tower), {@code avoidSets} rejects spots within {@code avoidRadius} of those sets' starts (the
 * Gyms avoid the Cobbleverse gyms). The result always stays within {@link #MAX_OFFSET} blocks of the candidate chunk
 * (structure references reach 8 chunks). Worldgen safe: only noise heightmaps and placement math, no chunk access.
 */
public final class VillageAdjacentPlacement {
    private VillageAdjacentPlacement() {}

    /** Max offset (blocks, per axis) from the candidate chunk's center to the structure's center. */
    public static final int MAX_OFFSET = 96;

    public record Rules(List<String> villageSets, int villageSearch, double nearVillageChance, double standaloneChance, int minDistance,
                        int maxDistance, int halfW, int halfD, int maxSlope, int tries, int minVillageDistance,
                        @Nullable Predicate<ResourceLocation> avoidSets, int avoidRadius) {}

    /** Center x, ground y (the top solid block) and z of the structure, or empty (nothing builds for this candidate). */
    public static Optional<BlockPos> pick(Structure.GenerationContext ctx, Rules r) {
        return pick(ctx, r, null);
    }

    /**
     * 1.9.0: a candidate refused for a reason that does not depend on the footprint size (chance rolls, no spot in reach,
     * avoid sets). Several structures of one structure set (the 15 gyms) retry the same candidate with the same random
     * seed, so they would all redo the same rolls and scans; with a `doomTag` the first refusal is remembered and the
     * others return at once. Only refusals are cached, so the result never depends on what was generated before.
     */
    private record Doom(String tag, long seed, long chunk, Rules rules) {}

    private static final Map<Doom, Boolean> DOOMED = new ConcurrentHashMap<>();
    private static final int DOOM_CACHE_MAX = 4096;

    /** Same as pick(ctx, r), sharing size-independent refusals between callers with the same `doomTag` and rules. */
    public static Optional<BlockPos> pick(Structure.GenerationContext ctx, Rules r, @Nullable String doomTag) {
        Doom key = null;
        if (doomTag != null) {
            // the footprint and the predicate are left out of the key: callers sharing a tag share the avoid predicate
            Rules norm = new Rules(r.villageSets(), r.villageSearch(), r.nearVillageChance(), r.standaloneChance(), r.minDistance(),
                    r.maxDistance(), 0, 0, r.maxSlope(), r.tries(), r.minVillageDistance(), null, r.avoidRadius());
            key = new Doom(doomTag, ctx.seed(), ctx.chunkPos().toLong(), norm);
            if (DOOMED.containsKey(key)) return Optional.empty();
        }
        boolean[] sizeBound = {false};
        Optional<BlockPos> out = pick0(ctx, r, sizeBound);
        if (key != null && out.isEmpty() && !sizeBound[0]) {
            if (DOOMED.size() >= DOOM_CACHE_MAX) DOOMED.clear();
            DOOMED.put(key, Boolean.TRUE);
        }
        return out;
    }

    /** sizeBound[0] is set when a refusal came from the footprint (flatGround), which another size could pass. */
    private static Optional<BlockPos> pick0(Structure.GenerationContext ctx, Rules r, boolean[] sizeBound) {
        WorldgenRandom rnd = ctx.random();
        ChunkPos cp = ctx.chunkPos();
        int cx = cp.getMiddleBlockX(), cz = cp.getMiddleBlockZ();
        if (r.minVillageDistance() > 0 && nearestVillage(ctx, cx, cz, r.minVillageDistance(), r.villageSets()) != null) return Optional.empty();
        BlockPos village = r.nearVillageChance() > 0 ? nearestVillage(ctx, cx, cz, r.villageSearch(), r.villageSets()) : null;
        if (village != null) {
            if (rnd.nextDouble() >= r.nearVillageChance()) return Optional.empty();
            // towards the candidate chunk (or any side if the candidate is the village chunk itself)
            double base = (cx == village.getX() && cz == village.getZ()) ? rnd.nextDouble() * Math.PI * 2
                    : Math.atan2(cz - village.getZ(), cx - village.getX());
            List<BoundingBox> houses = villagePieces(ctx, village, r.villageSets()); // 2.7.1
            for (int i = 0; i < r.tries(); i++) {
                double ang = base + (rnd.nextDouble() - 0.5) * (Math.PI * 2 / 3); // +-60 degrees
                int dist = r.minDistance() + rnd.nextInt(Math.max(1, r.maxDistance() - r.minDistance() + 1));
                int x = village.getX() + (int) Math.round(Math.cos(ang) * dist);
                int z = village.getZ() + (int) Math.round(Math.sin(ang) * dist);
                if (Math.abs(x - cx) > MAX_OFFSET || Math.abs(z - cz) > MAX_OFFSET) continue;
                // 2.7.1: a spot on a village house used to be accepted here and the whole building was dropped later
                if (houses != null && gap(houses, x, z, r.halfW(), r.halfD()) < HOUSE_MARGIN) { sizeBound[0] = true; continue; }
                // 1.9.0: the cheap flat-ground test first, the avoid-set scan only for spots that pass it (same result)
                Integer y = flatGround(ctx, x, z, r.halfW(), r.halfD(), r.maxSlope());
                if (y == null) { sizeBound[0] = true; continue; }
                if (r.avoidSets() != null && nearStructureSet(ctx, x, z, r.avoidSets(), r.avoidRadius())) continue;
                return Optional.of(new BlockPos(x, y, z));
            }
            return Optional.empty();
        }
        if (rnd.nextDouble() >= r.standaloneChance()) return Optional.empty();
        Integer y = flatGround(ctx, cx, cz, r.halfW(), r.halfD(), r.maxSlope());
        if (y == null) { sizeBound[0] = true; return Optional.empty(); }
        if (r.avoidSets() != null && nearStructureSet(ctx, cx, cz, r.avoidSets(), r.avoidRadius())) return Optional.empty();
        return Optional.of(new BlockPos(cx, y, cz));
    }

    /** 2.7.1: free blocks kept between a village piece and our building. */
    private static final int HOUSE_MARGIN = 3;

    private record VillageKey(long seed, long chunk, List<String> sets) {}

    /** 2.7.1: layouts of the last villages looked at (several candidates and structures ask for the same one). */
    private static final Map<VillageKey, Optional<List<BoundingBox>>> LAYOUTS = new ConcurrentHashMap<>();

    /**
     * 2.7.1: the boxes of every piece (houses and streets) of the village starting in that chunk, or null when no village
     * really starts there. The layout is worked out like ChunkGenerator does it (same weighted pick, same seed), from
     * noise and placement math only, so it is safe during world generation and matches the village that gets built.
     */
    @Nullable
    public static List<BoundingBox> villagePieces(Structure.GenerationContext ctx, BlockPos village, List<String> villageSets) {
        VillageKey key = new VillageKey(ctx.seed(), new ChunkPos(village).toLong(), List.copyOf(villageSets));
        Optional<List<BoundingBox>> known = LAYOUTS.get(key);
        if (known == null) {
            known = Optional.ofNullable(layout(ctx, new ChunkPos(village), villageSets));
            if (LAYOUTS.size() >= 512) LAYOUTS.clear();
            LAYOUTS.put(key, known);
        }
        return known.orElse(null);
    }

    @Nullable
    private static List<BoundingBox> layout(Structure.GenerationContext ctx, ChunkPos cp, List<String> villageSets) {
        Registry<StructureSet> sets = ctx.registryAccess().registry(Registries.STRUCTURE_SET).orElse(null);
        if (sets == null) return null;
        for (String name : villageSets) {
            ResourceLocation id = name == null ? null : ResourceLocation.tryParse(name);
            StructureSet set = id == null ? null : sets.get(id);
            if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement pl)
                    || !pl.getPotentialStructureChunk(ctx.seed(), cp.x, cp.z).equals(cp)) continue;
            List<StructureSet.StructureSelectionEntry> left = new ArrayList<>(set.structures());
            WorldgenRandom rnd = new WorldgenRandom(new net.minecraft.world.level.levelgen.LegacyRandomSource(0L));
            rnd.setLargeFeatureSeed(ctx.seed(), cp.x, cp.z);
            int total = 0;
            for (StructureSet.StructureSelectionEntry e : left) total += e.weight();
            while (!left.isEmpty()) {
                int k = 0;
                if (left.size() > 1 || set.structures().size() > 1) {
                    int roll = rnd.nextInt(total);
                    for (StructureSet.StructureSelectionEntry e : left) {
                        roll -= e.weight();
                        if (roll < 0) break;
                        k++;
                    }
                }
                StructureSet.StructureSelectionEntry e = left.remove(k);
                total -= e.weight();
                Structure st = e.structure().value();
                StructureStart start;
                try {
                    start = st.generate(ctx.registryAccess(), ctx.chunkGenerator(), ctx.biomeSource(), ctx.randomState(), ctx.structureTemplateManager(),
                            ctx.seed(), cp, 0, ctx.heightAccessor(), st.biomes()::contains);
                } catch (RuntimeException ex) {
                    dev.tcgshop.TcgShop.LOGGER.warn("[worldgen] could not work out the village at {}: {}", cp, ex.toString());
                    return List.of(); // unknown layout: the check while building still protects the village
                }
                if (!start.isValid()) continue;
                List<BoundingBox> out = new ArrayList<>();
                start.getPieces().forEach(pc -> out.add(pc.getBoundingBox()));
                return out;
            }
        }
        return null;
    }

    /** 2.7.1: horizontal distance (blocks) between a footprint around (x, z) and the closest box (0 = they touch or overlap). */
    static int gap(List<BoundingBox> boxes, int x, int z, int halfW, int halfD) {
        int best = Integer.MAX_VALUE;
        for (BoundingBox b : boxes) {
            int dx = Math.max(0, Math.max(b.minX() - (x + halfW), (x - halfW) - b.maxX()));
            int dz = Math.max(0, Math.max(b.minZ() - (z + halfD), (z - halfD) - b.maxZ()));
            best = Math.min(best, Math.max(dx, dz));
        }
        return best;
    }

    /**
     * 2.7.1: the best spot beside a village: free of its houses and streets, dry and flat, the closest to them first.
     * Distances are blocks from the village start; the result stays within {@link #MAX_OFFSET} of (cx, cz).
     */
    public static Optional<BlockPos> besideVillage(Structure.GenerationContext ctx, BlockPos village, List<BoundingBox> houses, int half,
                                                   int minDistance, int maxDistance, int maxSlope) {
        WorldgenRandom rnd = ctx.random();
        int cx = ctx.chunkPos().getMiddleBlockX(), cz = ctx.chunkPos().getMiddleBlockZ();
        List<int[]> spots = new ArrayList<>();
        for (int i = 0; i < 240; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2;
            int dist = minDistance + rnd.nextInt(Math.max(1, maxDistance - minDistance + 1));
            int x = village.getX() + (int) Math.round(Math.cos(ang) * dist), z = village.getZ() + (int) Math.round(Math.sin(ang) * dist);
            if (Math.abs(x - cx) > MAX_OFFSET || Math.abs(z - cz) > MAX_OFFSET) continue;
            int gap = houses.isEmpty() ? dist : gap(houses, x, z, half, half);
            if (gap >= HOUSE_MARGIN) spots.add(new int[]{gap, x, z});
        }
        spots.sort(java.util.Comparator.comparingInt(s -> s[0]));
        for (int i = 0; i < Math.min(40, spots.size()); i++) {
            int[] s = spots.get(i);
            Integer y = flatGround(ctx, s[1], s[2], half, half, maxSlope);
            if (y != null) return Optional.of(new BlockPos(s[1], y, s[2]));
        }
        return Optional.empty();
    }

    /** Center of the closest village start (of those sets) within radius blocks of (x, z), or null. */
    @Nullable
    public static BlockPos nearestVillage(Structure.GenerationContext ctx, int x, int z, int radius, List<String> villageSets) {
        Registry<StructureSet> sets = ctx.registryAccess().registry(Registries.STRUCTURE_SET).orElse(null);
        if (sets == null) return null;
        BlockPos best = null;
        long bestD = (long) radius * radius;
        for (String key : villageSets) {
            ResourceLocation id = key == null ? null : ResourceLocation.tryParse(key);
            StructureSet set = id == null ? null : sets.get(id);
            if (set == null) continue;
            // 2.7.1: asks for the village that is really built there: guessing from the biome of one point missed a quarter of
            // the villages of data packs with many village kinds (Cobbleverse), and they got no shop, gym or anything else
            BlockPos p = nearestStart(ctx, set, x, z, bestD, start -> villagePieces(ctx, start, List.of(key)) != null);
            if (p != null) {
                bestD = (long) (p.getX() - x) * (p.getX() - x) + (long) (p.getZ() - z) * (p.getZ() - z);
                best = p;
            }
        }
        return best;
    }

    /**
     * 2.3.0: is this candidate chunk the closest candidate of its own structure set (`own`) to the village start? Used so
     * that a dense candidate grid gives each village exactly one attempt instead of several shops (or none). Ties go
     * to the lower chunk coordinates. Worldgen safe (placement math only).
     */
    public static boolean closestCandidate(Structure.GenerationContext ctx, net.minecraft.resources.ResourceKey<StructureSet> own, BlockPos village) {
        Registry<StructureSet> reg = ctx.registryAccess().registry(Registries.STRUCTURE_SET).orElse(null);
        StructureSet set = reg == null ? null : reg.get(own);
        if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement placement)) return true;
        int spacing = Math.max(1, placement.spacing());
        ChunkPos me = ctx.chunkPos();
        long myD = d2(me, village);
        int rx = Math.floorDiv(village.getX() >> 4, spacing), rz = Math.floorDiv(village.getZ() >> 4, spacing);
        int reach = 1 + (int) Math.ceil(Math.sqrt(myD) / 16.0 / spacing);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                ChunkPos c = placement.getPotentialStructureChunk(ctx.seed(), (rx + dx) * spacing, (rz + dz) * spacing);
                if (c.equals(me)) continue;
                long d = d2(c, village);
                if (d < myD || (d == myD && (c.x < me.x || (c.x == me.x && c.z < me.z)))) return false;
            }
        }
        return true;
    }

    private static long d2(ChunkPos c, BlockPos p) {
        long dx = c.getMiddleBlockX() - p.getX(), dz = c.getMiddleBlockZ() - p.getZ();
        return dx * dx + dz * dz;
    }

    /** Is a start of any structure set whose id matches `sets` within radius blocks of (x, z)? */
    public static boolean nearStructureSet(Structure.GenerationContext ctx, int x, int z, Predicate<ResourceLocation> sets, int radius) {
        Registry<StructureSet> reg = ctx.registryAccess().registry(Registries.STRUCTURE_SET).orElse(null);
        if (reg == null || radius <= 0) return false;
        long r2 = (long) radius * radius;
        for (var e : reg.entrySet()) {
            if (!sets.test(e.getKey().location())) continue;
            StructureSet set = e.getValue();
            if (nearestStart(ctx, set, x, z, r2, start -> setBiome(ctx, set, start.getX(), start.getZ())) != null) return true;
        }
        return false;
    }

    /** Closest potential start of a random_spread set within sqrt(maxD2) of (x, z) that passes `real`. */
    @Nullable
    private static BlockPos nearestStart(Structure.GenerationContext ctx, StructureSet set, int x, int z, long maxD2, Predicate<BlockPos> real) {
        if (!(set.placement() instanceof RandomSpreadStructurePlacement placement)) return null;
        int spacing = Math.max(1, placement.spacing());
        int reach = Math.max(1, (int) Math.ceil(Math.sqrt(maxD2) / 16.0 / spacing));
        int rx = Math.floorDiv(x >> 4, spacing), rz = Math.floorDiv(z >> 4, spacing);
        BlockPos best = null;
        long bestD = maxD2;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                ChunkPos start = placement.getPotentialStructureChunk(ctx.seed(), (rx + dx) * spacing, (rz + dz) * spacing);
                int vx = start.getMiddleBlockX(), vz = start.getMiddleBlockZ();
                long d2 = (long) (vx - x) * (vx - x) + (long) (vz - z) * (vz - z);
                if (d2 > bestD) continue;
                BlockPos at = new BlockPos(vx, 0, vz);
                if (!real.test(at)) continue;
                best = at;
                bestD = d2;
            }
        }
        return best;
    }

    /** Would one of the set's structures accept the biome at that spot? (what vanilla checks before building it) */
    private static boolean setBiome(Structure.GenerationContext ctx, StructureSet set, int x, int z) {
        int y = ctx.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
        Holder<Biome> biome = ctx.biomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z),
                ctx.randomState().sampler());
        for (StructureSet.StructureSelectionEntry e : set.structures())
            if (e.structure().value().biomes().contains(biome)) return true;
        return false;
    }

    /**
     * Ground level (y of the top solid block) if the footprint (2*halfW+1) x (2*halfD+1) around (x, z) is dry and flat
     * enough, else null. Samples the center and the four corners with the noise heightmaps (no chunk needed).
     */
    @Nullable
    public static Integer flatGround(Structure.GenerationContext ctx, int x, int z, int halfW, int halfD, int maxSlope) {
        ChunkGenerator gen = ctx.chunkGenerator();
        int[][] pts = {{0, 0}, {-halfW, -halfD}, {halfW, -halfD}, {-halfW, halfD}, {halfW, halfD}};
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE, sum = 0;
        for (int[] p : pts) {
            // 2.7.1: one column instead of two height lookups (each one sets up the whole terrain noise again)
            var column = gen.getBaseColumn(x + p[0], z + p[1], ctx.heightAccessor(), ctx.randomState());
            int floor = ctx.heightAccessor().getMaxBuildHeight();
            while (floor > ctx.heightAccessor().getMinBuildHeight() && column.getBlock(floor - 1).isAir()) floor--;
            if (floor > ctx.heightAccessor().getMinBuildHeight() && !Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(column.getBlock(floor - 1)))
                return null; // water (or lava) on top
            if (floor <= gen.getSeaLevel() - 2) return null; // dry pit far below the sea: odd spot for a building
            min = Math.min(min, floor);
            max = Math.max(max, floor);
            sum += floor;
            if (max - min > maxSlope) return null;
        }
        return Math.round(sum / (float) pts.length) - 1; // getBaseHeight = first free block above the ground
    }

    /**
     * postProcess guard: does a piece of any other structure (villages, Cobbleverse gyms and towers, Pokecenters, other
     * mods' buildings, our own other structures) cover a sampled point of the box? Only reads fixed structure data, and
     * only samples chunks every chunk of the box can reach in its WorldGenRegion, so all chunks of a piece get the same
     * answer (all or nothing).
     */
    public static boolean overlapsAnyStructure(WorldGenLevel world, StructureManager sm, BoundingBox box, Structure self) {
        return overlapsAnyStructure(world, sm, box, st -> st.getStructure() == self);
    }

    /**
     * Same, with `mine` telling which starts to ignore (the caller's own start).
     * 1.9.0: reads the sample chunk's structure references itself instead of StructureManager.startsForStructure: that
     * resolved every referenced start through getChunk(STRUCTURE_STARTS), and a reference can be 8 chunks from the
     * sample, which is 1 chunk off the decorated chunk, so 9 from the region centre: "Requested chunk unavailable".
     * References more than {@link #REF_REACH} chunks from the sample are skipped (the start then stays within 8 of every
     * chunk the region can decorate); the filter only depends on the sample, so the answer stays all-or-nothing.
     */
    public static boolean overlapsAnyStructure(WorldGenLevel world, StructureManager sm, BoundingBox box, Predicate<StructureStart> mine) {
        int[] xs = samples(box.minX(), box.maxX()), zs = samples(box.minZ(), box.maxZ());
        int[] ys = {box.minY(), Math.min(box.maxY(), box.minY() + 3)};
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x : xs) {
            for (int z : zs) {
                List<StructureStart> starts = startsNear(world, x >> 4, z >> 4);
                if (starts.isEmpty()) continue;
                for (int y : ys) {
                    p.set(x, y, z);
                    for (StructureStart st : starts)
                        if (!mine.test(st) && sm.structureHasPieceAt(p, st)) return true;
                }
            }
        }
        return false;
    }

    /** 1.9.0: max chessboard distance (chunks) from a sample chunk to a start we resolve (see overlapsAnyStructure). */
    private static final int REF_REACH = 7;

    /** 1.9.0: valid starts referenced by chunk (scx, scz) whose start chunk is within REF_REACH of it. */
    private static List<StructureStart> startsNear(WorldGenLevel world, int scx, int scz) {
        ChunkAccess ch = world.getChunk(scx, scz, ChunkStatus.STRUCTURE_REFERENCES);
        List<StructureStart> out = new ArrayList<>();
        for (Map.Entry<Structure, LongSet> e : ch.getAllReferences().entrySet()) {
            for (long ref : e.getValue()) {
                int sx = ChunkPos.getX(ref), sz = ChunkPos.getZ(ref);
                if (Math.max(Math.abs(sx - scx), Math.abs(sz - scz)) > REF_REACH) continue;
                StructureStart st = world.getChunk(sx, sz, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(e.getKey());
                if (st != null && st.isValid()) out.add(st);
            }
        }
        return out;
    }

    /**
     * 4 sample coordinates along one axis, kept inside the chunks that are within one chunk of every chunk the box covers
     * (a WorldGenRegion reaches one chunk around the chunk being decorated).
     */
    private static int[] samples(int min, int max) {
        int a = min >> 4, b = max >> 4;
        int lo = Math.max(a, b - 1), hi = Math.min(b, a + 1);
        int from = Math.max(min, lo << 4), to = Math.min(max, (hi << 4) + 15);
        if (from > to) { from = to = (min + max) >> 1; }
        return new int[]{from, from + (to - from) / 3, from + 2 * (to - from) / 3, to};
    }
}
