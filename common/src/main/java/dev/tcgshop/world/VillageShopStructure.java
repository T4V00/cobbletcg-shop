package dev.tcgshop.world;

import com.mojang.serialization.MapCodec;
import dev.tcgshop.world.anchor.StructureAnchors;
import dev.tcgshop.world.design.StructureDesign;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/**
 * 1.9.0 (Phase 5): "Local Card Shops", 40 small village card shops (8 archetypes x 5 biome themes, designs in
 * data/tcgshop/tcgshop_village_shop from tools/gen_village_shops.py) built next to villages.
 * <p>
 * Placement ({@link VillageAdjacentPlacement#pick}, config/tcgshop-worldloot.json): a village start within
 * villageShopSearch (128) blocks of the candidate chunk (2.3.0: candidates every 8 chunks, only the one closest to the
 * village tries, 16 spots), then with villageShopNearChance (0.95, was 0.70) a spot
 * villageShopMinDistance..villageShopMaxDistance (36..64) blocks from it on flat dry ground; no village: villageShopStandaloneChance
 * (0). The archetype is drawn first (its footprint sizes the ground check), the theme follows the biome at the spot
 * ({@link #theme}), the front door faces the village. The piece builds static blocks plus the anchor
 * (kind {@link StructureAnchors#SHOP}); NpcShopHydrator fills it on the first visit.
 */
public class VillageShopStructure extends Structure {
    public static final MapCodec<VillageShopStructure> CODEC = simpleCodec(VillageShopStructure::new);
    public static final String FOLDER = "tcgshop_village_shop";
    public static final List<String> ARCHETYPES = List.of("kiosk", "cottage", "townhouse", "market", "barn", "lighthouse", "greenhouse", "traincar",
            "pagoda", "dome", "windmill", "arcade", "bigtop", "galleon") /* 2.7.0: the last six */;
    public static final List<String> THEMES = List.of("oak", "sandstone", "spruce", "acacia", "cherry");

    /** 2.7.1: farthest (blocks) a shop may be from the village start: big villages reach 116 blocks. */
    private static final int VILLAGE_REACH = 120;

    public VillageShopStructure(StructureSettings config) {
        super(config);
    }

    @Override
    public StructureType<?> type() {
        return VillageShops.VILLAGE_SHOP_TYPE;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        WorldLootConfig c = WorldLootConfig.INSTANCE;
        if (!c.villageShopsEnabled) return Optional.empty();
        WorldgenRandom rnd = ctx.random();
        String arche = ARCHETYPES.get(rnd.nextInt(ARCHETYPES.size()));
        StructureDesign size = StructureDesign.get(FOLDER, arche + "_oak");
        if (size == null) return Optional.empty();
        int half = (Math.max(size.w, size.d) + 1) / 2;
        // 2.3.0: the candidate grid is dense (spacing 8): only the candidate closest to its village tries, so each
        // village gets exactly one shop attempt (before, about half the villages had no candidate in reach at all)
        int cx = ctx.chunkPos().getMiddleBlockX(), cz = ctx.chunkPos().getMiddleBlockZ();
        BlockPos near = VillageAdjacentPlacement.nearestVillage(ctx, cx, cz, c.villageShopSearch, c.villageStructureSets);
        if (near != null && !VillageAdjacentPlacement.closestCandidate(ctx, VillageShops.VILLAGE_SHOP_SET, near)) return Optional.empty();
        Optional<BlockPos> spot;
        if (near != null) {
            // 2.7.1: the spot is chosen knowing where the houses are (before, about half the shops landed on one and were
            // dropped while building); a village too crowded or hilly for the drawn design gets the small kiosk
            if (rnd.nextDouble() >= c.villageShopNearChance) return Optional.empty();
            java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> houses =
                    VillageAdjacentPlacement.villagePieces(ctx, near, c.villageStructureSets);
            if (houses == null) return Optional.empty(); // no village really starts there
            int far = Math.min(VILLAGE_REACH, c.villageShopMaxDistance + 56);
            spot = VillageAdjacentPlacement.besideVillage(ctx, near, houses, half, c.villageShopMinDistance, far, c.villageShopMaxSlope);
            if (spot.isEmpty()) {
                StructureDesign small = StructureDesign.get(FOLDER, "kiosk_oak");
                if (small != null) {
                    arche = "kiosk";
                    size = small;
                    half = (Math.max(size.w, size.d) + 1) / 2;
                    spot = VillageAdjacentPlacement.besideVillage(ctx, near, houses, half, c.villageShopMinDistance, far, c.villageShopMaxSlope + 3);
                }
            }
            if (spot.isEmpty()) dev.tcgshop.TcgShop.LOGGER.info("[village shops] no room for a card shop beside the village at {} {}", near.getX(), near.getZ());
        } else {
        VillageAdjacentPlacement.Rules rules = new VillageAdjacentPlacement.Rules(c.villageStructureSets, c.villageShopSearch,
                c.villageShopNearChance, c.villageShopStandaloneChance, c.villageShopMinDistance, c.villageShopMaxDistance,
                half, half, c.villageShopMaxSlope, 16, 0, null, 0);
        spot = VillageAdjacentPlacement.pick(ctx, rules);
        }
        if (spot.isEmpty()) return Optional.empty();
        BlockPos center = spot.get();
        String theme = theme(biomeAt(ctx, center));
        StructureDesign d = StructureDesign.get(FOLDER, arche + "_" + theme);
        if (d == null) d = size;
        // the door faces the village: the design's +z (into the building) points away from it
        BlockPos village = VillageAdjacentPlacement.nearestVillage(ctx, center.getX(), center.getZ(), c.villageShopSearch + VillageAdjacentPlacement.MAX_OFFSET,
                c.villageStructureSets);
        Direction facing = village == null ? Direction.Plane.HORIZONTAL.getRandomDirection(rnd)
                : Direction.getNearest((double) (center.getX() - village.getX()), 0.0, (double) (center.getZ() - village.getZ()));
        if (!facing.getAxis().isHorizontal()) facing = Direction.SOUTH;
        long seed = rnd.nextLong();
        // anchor so that the design's footprint is centered on the spot
        BlockPos off = new BlockPos(d.ax - d.w / 2, 0, d.az - d.d / 2).rotate(StructureDesign.rotation(facing));
        BlockPos anchor = center.offset(off.getX(), 0, off.getZ());
        String id = d.id;
        Direction f = facing;
        return Optional.of(new GenerationStub(center, b -> b.addPiece(new VillageShopPiece(FOLDER, id, StructureAnchors.SHOP, anchor, f, seed))));
    }

    private static Holder<Biome> biomeAt(GenerationContext ctx, BlockPos p) {
        return ctx.biomeSource().getNoiseBiome(QuartPos.fromBlock(p.getX()), QuartPos.fromBlock(p.getY()), QuartPos.fromBlock(p.getZ()),
                ctx.randomState().sampler());
    }

    /**
     * Biome -> design theme: desert / badlands = sandstone, savanna = acacia, taiga / snowy / cold = spruce,
     * cherry / jungle / swamp / mangrove / bamboo = cherry, anything else = oak. Biome ids are matched by name too, so
     * modded biomes ("..._taiga", "..._desert") get a fitting theme.
     */
    public static String theme(Holder<Biome> biome) {
        String path = biome.unwrapKey().map(k -> k.location().getPath()).orElse("");
        if (biome.is(BiomeTags.IS_BADLANDS) || path.contains("desert") || path.contains("badlands") || path.contains("mesa") || path.contains("dune"))
            return "sandstone";
        if (biome.is(BiomeTags.IS_SAVANNA) || path.contains("savanna") || path.contains("outback")) return "acacia";
        // 1.9.0: cherry first: "cherry_grove" contains "grove" (the snowy vanilla grove is spruce)
        if (path.contains("cherry") || path.contains("blossom") || path.contains("sakura")) return "cherry";
        if (biome.is(BiomeTags.IS_TAIGA) || path.contains("taiga") || path.contains("snow") || path.contains("frozen") || path.contains("ice")
                || path.contains("grove") || path.contains("tundra") || biome.value().getBaseTemperature() < 0.15f)
            return "spruce";
        if (biome.is(BiomeTags.IS_JUNGLE) || path.contains("cherry") || path.contains("jungle") || path.contains("swamp") || path.contains("mangrove")
                || path.contains("bamboo") || path.contains("blossom") || path.contains("sakura"))
            return "cherry";
        return "oak";
    }
}
