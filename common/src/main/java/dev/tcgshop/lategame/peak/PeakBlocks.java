package dev.tcgshop.lategame.peak;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.giantcards.GiantStatueBlock;
import dev.tcgshop.lategame.giantcards.GiantStatueBlockEntity;
import dev.tcgshop.lategame.halloffame.HofStatueBlock;
import dev.tcgshop.lategame.halloffame.HofStatueBlockEntity;
import dev.tcgshop.lategame.luxury.GoldPlatingItem;
import dev.tcgshop.lategame.luxury.LuxDecorBlock;
import dev.tcgshop.shop.DecorScore;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * 1.3 (C4a) blocks and items of the "shop at its peak" systems. Static registrations run when {@link #init()} loads
 * the class (LateGame.init):
 * <ul>
 *   <li>luxury cosmetics (lategame.luxury): lux_gold_floor, lux_marble_floor, lux_velvet_carpet, lux_neon_sign (animated,
 *       glowing), lux_velvet_rope, lux_vip_entrance and the gold_plating kit (turns a register gold);</li>
 *   <li>vip_sofa (lategame.vip): the VIP lounge's sofa, the lounge works with one inside the shop;</li>
 *   <li>hall_of_fame_statue (lategame.halloffame): your statue on a marble plinth, with its block entity;</li>
 *   <li>giant_card_statue (lategame.giantcards): the pedestal that shows a graded slab huge, with its block entity.</li>
 * </ul>
 * Decoration points of the cosmetic blocks come from PeakConfig (DecorScore.register, refreshed on reload).
 * Models and textures: tools/gen_peak_14_assets.py.
 */
public final class PeakBlocks {
    private PeakBlocks() {}

    private static BlockBehaviour.Properties stone(MapColor c) {
        return BlockBehaviour.Properties.of().mapColor(c).strength(1.8f, 6f).sound(SoundType.STONE).requiresCorrectToolForDrops();
    }

    private static BlockBehaviour.Properties deco(MapColor c, SoundType s) {
        return BlockBehaviour.Properties.of().mapColor(c).strength(1.0f, 4f).sound(s).noOcclusion();
    }

    public static final Block LUX_GOLD_FLOOR = block("lux_gold_floor", new Block(stone(MapColor.GOLD)));
    public static final Block LUX_MARBLE_FLOOR = block("lux_marble_floor", new Block(stone(MapColor.QUARTZ)));
    public static final CarpetBlock LUX_VELVET_CARPET = block("lux_velvet_carpet",
            new CarpetBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(0.1f).sound(SoundType.WOOL)));
    public static final LuxDecorBlock LUX_NEON_SIGN = block("lux_neon_sign", new LuxDecorBlock(deco(MapColor.COLOR_MAGENTA, SoundType.GLASS)
            .lightLevel(s -> 13), LuxDecorBlock.Kind.WALL));
    public static final LuxDecorBlock LUX_VELVET_ROPE = block("lux_velvet_rope", new LuxDecorBlock(deco(MapColor.GOLD, SoundType.METAL), LuxDecorBlock.Kind.ROPE));
    public static final LuxDecorBlock LUX_VIP_ENTRANCE = block("lux_vip_entrance", new LuxDecorBlock(deco(MapColor.COLOR_RED, SoundType.WOOL)
            .lightLevel(s -> 6), LuxDecorBlock.Kind.ENTRANCE));
    public static final LuxDecorBlock VIP_SOFA = block("vip_sofa", new LuxDecorBlock(deco(MapColor.COLOR_PURPLE, SoundType.WOOL), LuxDecorBlock.Kind.SOFA));

    public static final HofStatueBlock HOF_STATUE = block("hall_of_fame_statue", new HofStatueBlock(BlockBehaviour.Properties.of().mapColor(MapColor.QUARTZ)
            .strength(3.0f, 1200f).sound(SoundType.STONE).noOcclusion().pushReaction(PushReaction.BLOCK)));
    public static final GiantStatueBlock GIANT_STATUE = block("giant_card_statue", new GiantStatueBlock(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD)
            .strength(3.0f, 1200f).sound(SoundType.STONE).noOcclusion().pushReaction(PushReaction.BLOCK).lightLevel(s -> 5)));

    public static final BlockItem LUX_GOLD_FLOOR_ITEM = item("lux_gold_floor", new BlockItem(LUX_GOLD_FLOOR, new Item.Properties().rarity(Rarity.RARE)));
    public static final BlockItem LUX_MARBLE_FLOOR_ITEM = item("lux_marble_floor", new BlockItem(LUX_MARBLE_FLOOR, new Item.Properties().rarity(Rarity.RARE)));
    public static final BlockItem LUX_VELVET_CARPET_ITEM = item("lux_velvet_carpet", new BlockItem(LUX_VELVET_CARPET, new Item.Properties().rarity(Rarity.RARE)));
    public static final BlockItem LUX_NEON_SIGN_ITEM = item("lux_neon_sign", new BlockItem(LUX_NEON_SIGN, new Item.Properties().rarity(Rarity.EPIC)));
    public static final BlockItem LUX_VELVET_ROPE_ITEM = item("lux_velvet_rope", new BlockItem(LUX_VELVET_ROPE, new Item.Properties().rarity(Rarity.RARE)));
    public static final BlockItem LUX_VIP_ENTRANCE_ITEM = item("lux_vip_entrance", new BlockItem(LUX_VIP_ENTRANCE, new Item.Properties().rarity(Rarity.EPIC)));
    public static final GoldPlatingItem GOLD_PLATING = item("gold_plating", new GoldPlatingItem(new Item.Properties().stacksTo(16).rarity(Rarity.EPIC)));
    public static final BlockItem VIP_SOFA_ITEM = item("vip_sofa", new BlockItem(VIP_SOFA, new Item.Properties().stacksTo(16).rarity(Rarity.EPIC)));
    public static final BlockItem HOF_STATUE_ITEM = item("hall_of_fame_statue", new BlockItem(HOF_STATUE, new Item.Properties().stacksTo(1).fireResistant()
            .rarity(Rarity.EPIC)));
    public static final BlockItem GIANT_STATUE_ITEM = item("giant_card_statue", new BlockItem(GIANT_STATUE, new Item.Properties().stacksTo(16).rarity(Rarity.EPIC)));

    public static final BlockEntityType<HofStatueBlockEntity> HOF_STATUE_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("hall_of_fame_statue"),
            BlockEntityType.Builder.of(HofStatueBlockEntity::new, HOF_STATUE).build(null));
    public static final BlockEntityType<GiantStatueBlockEntity> GIANT_STATUE_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("giant_card_statue"),
            BlockEntityType.Builder.of(GiantStatueBlockEntity::new, GIANT_STATUE).build(null));

    /** The luxury cosmetic bundles in PeakConfig order (luxItemPrice / luxItemCount / luxPoints). */
    public static List<Item> luxItems() {
        return List.of(LUX_GOLD_FLOOR_ITEM, LUX_MARBLE_FLOOR_ITEM, LUX_VELVET_CARPET_ITEM, LUX_NEON_SIGN_ITEM, LUX_VELVET_ROPE_ITEM, LUX_VIP_ENTRANCE_ITEM, GOLD_PLATING);
    }

    /** Creative tab entries. */
    public static List<Item> items() {
        return List.of(LUX_GOLD_FLOOR_ITEM, LUX_MARBLE_FLOOR_ITEM, LUX_VELVET_CARPET_ITEM, LUX_NEON_SIGN_ITEM, LUX_VELVET_ROPE_ITEM, LUX_VIP_ENTRANCE_ITEM,
                GOLD_PLATING, VIP_SOFA_ITEM, HOF_STATUE_ITEM, GIANT_STATUE_ITEM);
    }

    /** Decoration points of the blocks (PeakConfig; called on load and on /tcgshop reload). */
    public static void registerDecor() {
        var c = dev.tcgshop.lategame.PeakConfig.INSTANCE;
        List<Item> lux = luxItems();
        for (int i = 0; i < 6; i++) DecorScore.register(BuiltInRegistries.ITEM.getKey(lux.get(i)), c.luxPoints[i]);
        DecorScore.register(id("vip_sofa"), c.vipSofaPoints);
        DecorScore.register(id("giant_card_statue"), c.giantPoints);
        DecorScore.register(id("hall_of_fame_statue"), 0); // stands in town: no shop decoration
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path);
    }

    private static <T extends Block> T block(String path, T b) {
        return Registry.register(BuiltInRegistries.BLOCK, id(path), b);
    }

    private static <T extends Item> T item(String path, T item) {
        return Registry.register(BuiltInRegistries.ITEM, id(path), item);
    }

    public static void init() {
        // class load = registration
    }
}
