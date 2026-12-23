package dev.tcgshop.world;

import dev.tcgshop.TcgShop;
import dev.tcgshop.world.anchor.StructureAnchorBlock;
import dev.tcgshop.world.anchor.StructureAnchorBlockEntity;
import dev.tcgshop.world.protect.ProtectedBoxes;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * 1.9.0 (Phase 5): registrations of the world structures' shared parts (static, on class load, like WorldLoot): the
 * invisible structure anchor block + block entity (tcgshop:npc_shop_anchor), the village card shop structure type and
 * the generic design piece (tcgshop:design_piece, also used by the TCG Tower and the TCG Gyms).
 * {@link #register()} (TcgShop.init, right after WorldLoot.register) loads this class, the ProtectedBoxes registry (player
 * shop zones) and the explorer-map queue (StructureMaps).
 * <p>
 * Data: worldgen/structure + structure_set village_card_shop, biome tag has_structure/village_card_shop, structure tag
 * village_card_shops, designs tcgshop_village_shop/*.json (tools/gen_village_shops.py, tools/validate_designs.py).
 */
public final class VillageShops {
    private VillageShops() {}

    public static final StructureAnchorBlock ANCHOR = Registry.register(BuiltInRegistries.BLOCK, id("npc_shop_anchor"),
            new StructureAnchorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(-1.0f, 3_600_000f).noLootTable()
                    .noCollission().noOcclusion().noTerrainParticles().sound(SoundType.STONE).pushReaction(PushReaction.BLOCK)
                    .isValidSpawn((state, level, pos, type) -> false)));
    public static final BlockEntityType<StructureAnchorBlockEntity> ANCHOR_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
            id("npc_shop_anchor"), BlockEntityType.Builder.of(StructureAnchorBlockEntity::new, ANCHOR).build(null));

    public static final StructureType<VillageShopStructure> VILLAGE_SHOP_TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE,
            id("village_card_shop"), (StructureType<VillageShopStructure>) () -> VillageShopStructure.CODEC);
    public static final StructurePieceType DESIGN_PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE,
            id("design_piece"), (StructurePieceType.ContextlessType) VillageShopPiece::new);

    public static final ResourceKey<Structure> VILLAGE_SHOP = ResourceKey.create(Registries.STRUCTURE, id("village_card_shop"));
    public static final ResourceKey<StructureSet> VILLAGE_SHOP_SET = ResourceKey.create(Registries.STRUCTURE_SET, id("village_card_shop"));
    /** Structure tag of the village card shops (maps, /locate). */
    public static final TagKey<Structure> VILLAGE_SHOPS_TAG = TagKey.create(Registries.STRUCTURE, id("village_card_shops"));

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path);
    }

    public static void register() {
        // class load = the registrations above; ProtectedBoxes registers the player-shop provider when it loads
        ProtectedBoxes.init();
        StructureMaps.register();
    }
}
