package dev.tcgshop.world.gym;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.tcgshop.world.VillageAdjacentPlacement;
import dev.tcgshop.world.VillageShopPiece;
import dev.tcgshop.world.WorldLootConfig;
import dev.tcgshop.world.design.StructureDesign;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.Optional;

/**
 * 1.9.0 (Phase 5b): a TCG Gym (tcgshop:tcg_gym_&lt;type&gt;, one structure per leader; codec field "leader"). Placed like
 * the village card shops (VillageAdjacentPlacement: tcgGymNearChance next to a village, tcgGymStandaloneChance alone,
 * tcgGymMinDistance..MaxDistance blocks from the village start, flat dry ground) and never within tcgGymAvoidRadius of
 * a Cobbleverse structure. The building is the static design tcgshop_gym/gym_&lt;type&gt; placed by the shared
 * VillageShopPiece with anchor kind "gym"; NPCs and the protected box come on the first visit (Gyms' anchor handler).
 */
public class GymStructure extends Structure {
    public static final MapCodec<GymStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(settingsCodec(i),
            Codec.STRING.fieldOf("leader").forGetter(s -> s.leader)).apply(i, GymStructure::new));

    private final String leader;

    public GymStructure(StructureSettings config, String leader) {
        super(config);
        this.leader = leader;
    }

    public String leader() { return leader; }

    @Override
    public StructureType<?> type() {
        return Gyms.STRUCTURE_TYPE;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        WorldLootConfig c = WorldLootConfig.INSTANCE;
        if (!c.tcgGymsEnabled || GymLeaders.byType(leader) == null) return Optional.empty();
        String designId = Gyms.designId(leader);
        StructureDesign d = StructureDesign.get(Gyms.FOLDER, designId);
        if (d == null) return Optional.empty();
        int half = Math.max(d.w, d.d) / 2 + 1;
        VillageAdjacentPlacement.Rules rules = new VillageAdjacentPlacement.Rules(c.villageStructureSets, c.villageShopSearch,
                c.tcgGymNearChance, c.tcgGymStandaloneChance, c.tcgGymMinDistance, c.tcgGymMaxDistance, half, half, c.tcgGymMaxSlope, 6, 0,
                id -> "cobbleverse".equals(id.getNamespace()), c.tcgGymAvoidRadius);
        // 1.9.0: "tcg_gym" shares size-independent refusals between the 15 gyms of the one structure set (same seed per try)
        Optional<BlockPos> at = VillageAdjacentPlacement.pick(ctx, rules, "tcg_gym");
        if (at.isEmpty()) return Optional.empty();
        WorldgenRandom rnd = ctx.random();
        BlockPos center = at.get();
        Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(rnd);
        long seed = rnd.nextLong();
        // 1.9.0: pick() gives the footprint centre at ground level; the design's anchor cell is not the centre, so offset
        // it (rotated like the design) to keep the building centred on the checked ground
        BlockPos off = new BlockPos(d.ax - d.w / 2, d.ay, d.az - d.d / 2).rotate(StructureDesign.rotation(facing));
        BlockPos anchor = center.offset(off);
        return Optional.of(new GenerationStub(center, b -> b.addPiece(new VillageShopPiece(Gyms.FOLDER, designId, Gyms.ANCHOR_KIND, anchor, facing, seed))));
    }
}
