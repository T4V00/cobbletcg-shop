package dev.tcgshop.world;

import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/**
 * "Bankrupt Card Shop" (1.0): a small abandoned card shop, built in code by {@link BankruptShopPiece}.
 *
 * <p>Placement. The structure set (data/tcgshop/worldgen/structure_set/bankrupt_card_shop.json, random_spread)
 * proposes one candidate chunk per region. For each candidate this class looks for a village start of the
 * configured structure sets ({@link WorldLootConfig#villageStructureSets}, "minecraft:villages" by default) within
 * {@link #VILLAGE_SEARCH} blocks, computed from the village set's own random_spread placement and checked against
 * the biome at the village spot (so it is a village that really generates, as long as its jigsaw succeeds).
 * <ul>
 *   <li>Village found: with {@link WorldLootConfig#nearVillageChance} the shop is moved to the village's outskirts,
 *   {@code villageMinDistance..villageMaxDistance} blocks from the village start, on the side of the candidate
 *   chunk (up to 6 tries for flat, dry ground).</li>
 *   <li>No village: with {@link WorldLootConfig#standaloneChance} a lonely shop is built at the candidate chunk.</li>
 * </ul>
 * The shop always stays within {@link #MAX_OFFSET} blocks of the start chunk (structure references reach 8 chunks).
 * The biome tag tcgshop:has_structure/bankrupt_card_shop is checked by vanilla at the final position.
 * Note: /locate points at the start chunk, which can be up to ~6 chunks from the actual building.
 * 1.9.0: the placement code moved to {@link VillageAdjacentPlacement} (shared with the village card shops, Tower, Gyms).
 */
public class BankruptShopStructure extends Structure {
    public static final MapCodec<BankruptShopStructure> CODEC = simpleCodec(BankruptShopStructure::new);
    /** Max distance (blocks) from the candidate chunk to a village start that still counts as "nearby". */
    static final int VILLAGE_SEARCH = 112;
    /** Max offset (blocks, per axis) from the candidate chunk's center to the shop's center. */
    static final int MAX_OFFSET = VillageAdjacentPlacement.MAX_OFFSET;
    private static final int TRIES = 6;

    public BankruptShopStructure(StructureSettings config) {
        super(config);
    }

    @Override
    public StructureType<?> type() {
        return WorldLoot.BANKRUPT_SHOP_TYPE;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        WorldLootConfig c = WorldLootConfig.INSTANCE;
        if (!c.bankruptShopEnabled) return Optional.empty();
        // 1.9.0: the placement lives in VillageAdjacentPlacement (same numbers and random draws as before)
        VillageAdjacentPlacement.Rules rules = new VillageAdjacentPlacement.Rules(c.villageStructureSets, VILLAGE_SEARCH, c.nearVillageChance,
                c.standaloneChance, c.villageMinDistance, c.villageMaxDistance, 6, 6, c.maxSlope, TRIES, 0, null, 0);
        Optional<BlockPos> spot = VillageAdjacentPlacement.pick(ctx, rules);
        return spot.map(p -> position(ctx.random(), p.getX(), p.getY(), p.getZ()));
    }

    /** Shop centered on (x, z) with its floor at y; orientation and the layout seed are fixed here. */
    private static GenerationStub position(WorldgenRandom rnd, int x, int y, int z) {
        Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(rnd);
        long seed = rnd.nextLong();
        return new GenerationStub(new BlockPos(x, y, z), collector ->
                collector.addPiece(new BankruptShopPiece(seed, x - BankruptShopPiece.W / 2, y, z - BankruptShopPiece.D / 2, facing)));
    }
}
