package dev.tcgshop.world.tower;

import com.mojang.serialization.MapCodec;
import dev.tcgshop.world.VillageAdjacentPlacement;
import dev.tcgshop.world.VillageShopPiece;
import dev.tcgshop.world.WorldLootConfig;
import dev.tcgshop.world.design.StructureDesign;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.List;
import java.util.Optional;

/**
 * 1.9.0 (Phase 5): the TCG Tower (tcgshop:tcg_tower), 17x17, about 56 high: lobby, five type floors and the vault.
 * Placement (VillageAdjacentPlacement): never near a village (WorldLootConfig.towerMinVillageDistance, 160 by default;
 * the structure set also keeps 10 chunks from minecraft:villages), built with towerChance on flat dry ground, away from
 * Cobbleverse structures. The building is the static JSON design tcgshop_tower/&lt;id&gt; placed by the shared
 * VillageShopPiece with anchor kind "tower"; NPCs, the vault card and the protected box come on the first visit
 * (Towers' anchor handler).
 */
public class TowerStructure extends Structure {
    public static final MapCodec<TowerStructure> CODEC = simpleCodec(TowerStructure::new);
    public static final String FOLDER = "tcgshop_tower", ANCHOR_KIND = "tower";
    /** Avoid Cobbleverse gyms / towers / leagues within this many blocks. */
    private static final int AVOID_RADIUS = 96;

    public TowerStructure(StructureSettings config) {
        super(config);
    }

    @Override
    public StructureType<?> type() {
        return TowerBlocks.STRUCTURE_TYPE;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        WorldLootConfig c = WorldLootConfig.INSTANCE;
        if (!c.towerEnabled) return Optional.empty();
        List<String> ids = StructureDesign.ids(FOLDER);
        if (ids.isEmpty()) return Optional.empty();
        WorldgenRandom rnd = ctx.random();
        String designId = ids.get(rnd.nextInt(ids.size()));
        StructureDesign d = StructureDesign.get(FOLDER, designId);
        if (d == null) return Optional.empty();
        int half = Math.max(d.w, d.d) / 2 + 1;
        VillageAdjacentPlacement.Rules rules = new VillageAdjacentPlacement.Rules(c.villageStructureSets, c.towerMinVillageDistance,
                0.0, c.towerChance, 0, 0, half, half, c.towerMaxSlope, 1, c.towerMinVillageDistance,
                id -> "cobbleverse".equals(id.getNamespace()), AVOID_RADIUS);
        Optional<BlockPos> at = VillageAdjacentPlacement.pick(ctx, rules);
        if (at.isEmpty()) return Optional.empty();
        BlockPos pos = at.get();
        Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(rnd);
        long seed = rnd.nextLong();
        // 1.9.0: the design's anchor cell is the footprint centre, so the anchor goes at the picked centre
        return Optional.of(new GenerationStub(pos, b -> b.addPiece(new VillageShopPiece(FOLDER, designId, ANCHOR_KIND, pos, facing, seed))));
    }
}
