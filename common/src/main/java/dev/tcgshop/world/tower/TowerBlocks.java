package dev.tcgshop.world.tower;

import dev.tcgshop.TcgShop;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

import java.util.List;
import java.util.Map;

/**
 * 1.9.0 (Phase 5): registrations of the TCG Tower (static, on class load from {@link Towers#register()}): the lift pad
 * (floor 0..5), the unbreakable gate bars, the vault's prize pedestal + its block entity, the Tower Map and the
 * structure type tcgshop:tcg_tower. The blocks are world-generation only (no block items). Models and textures:
 * tools/gen_tower.py.
 */
public final class TowerBlocks {
    private TowerBlocks() {}

    public static final TowerLiftBlock LIFT = Registry.register(BuiltInRegistries.BLOCK, id("tower_lift"), new TowerLiftBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_LIGHT_BLUE).strength(-1.0f, 3_600_000f).sound(SoundType.METAL).noLootTable()
            .pushReaction(PushReaction.BLOCK).lightLevel(s -> 10)));
    public static final TowerGateBlock GATE = Registry.register(BuiltInRegistries.BLOCK, id("tower_gate"), new TowerGateBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL).strength(-1.0f, 3_600_000f).sound(SoundType.METAL).noLootTable().noOcclusion()
            .pushReaction(PushReaction.BLOCK)));
    public static final TowerPrizeBlock PRIZE = Registry.register(BuiltInRegistries.BLOCK, id("tower_prize"), new TowerPrizeBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.GOLD).strength(-1.0f, 3_600_000f).sound(SoundType.GLASS).noLootTable().noOcclusion()
            .pushReaction(PushReaction.BLOCK).lightLevel(s -> 12)));
    public static final BlockEntityType<TowerPrizeBlockEntity> PRIZE_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("tower_prize"),
            BlockEntityType.Builder.of(TowerPrizeBlockEntity::new, PRIZE).build(null));

    public static final TowerMapItem TOWER_MAP = Registry.register(BuiltInRegistries.ITEM, id("tower_map"),
            new TowerMapItem(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON)));

    public static final StructureType<TowerStructure> STRUCTURE_TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE,
            id("tcg_tower"), (StructureType<TowerStructure>) () -> TowerStructure.CODEC);
    public static final ResourceKey<Structure> STRUCTURE = ResourceKey.create(Registries.STRUCTURE, id("tcg_tower"));

    /** Shop prices (ShopServer FIXED; itemPrices in tcgshop-economy.json override them). */
    public static final Map<Item, Long> PRICES = Map.of(TOWER_MAP, 8_000L);

    /** Creative tab entries. */
    public static List<Item> items() {
        return List.of(TOWER_MAP);
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path);
    }

    public static void init() {
        // class load = registration
    }
}
