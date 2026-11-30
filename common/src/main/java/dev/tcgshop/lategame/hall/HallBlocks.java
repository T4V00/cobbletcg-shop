package dev.tcgshop.lategame.hall;

import dev.tcgshop.TcgShop;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * 1.3 (C1) registration of the Customer's Hall: "customers_hall" (base block + its item) and "customers_hall_piece"
 * (the other 107 blocks, no item). 1.4.0 (H): the 11x10 wide hall, "customers_hall_wide" (base + item) and
 * "customers_hall_wide_piece" (the other 117 blocks). Static registrations run when {@link #init()} loads the class
 * (LateGame.init, called from TcgShop.init next to the other blocks).
 */
public final class HallBlocks {
    private HallBlocks() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "customers_hall");
    /** 1.4.0 (H): the wide hall's id (block and item). */
    public static final ResourceLocation WIDE_ID = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "customers_hall_wide");

    public static final HallBlock BASE;
    public static final HallPieceBlock PIECE;
    public static final HallItem ITEM;
    public static final HallBlock WIDE_BASE;
    public static final HallPieceBlock WIDE_PIECE;
    public static final HallItem WIDE_ITEM;

    static {
        BASE = Registry.register(BuiltInRegistries.BLOCK, ID, new HallBlock(settings(), HallShape.NORMAL));
        PIECE = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "customers_hall_piece"),
                new HallPieceBlock(settings().noLootTable().lightLevel(s -> lanternLight(HallShape.NORMAL, s.getValue(HallPieceBlock.CELL)))));
        ITEM = Registry.register(BuiltInRegistries.ITEM, ID, new HallItem(BASE, new Item.Properties().stacksTo(1).fireResistant()
                .rarity(net.minecraft.world.item.Rarity.EPIC)));
        WIDE_BASE = Registry.register(BuiltInRegistries.BLOCK, WIDE_ID, new HallBlock(settings(), HallShape.WIDE));
        WIDE_PIECE = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "customers_hall_wide_piece"),
                new HallPieceBlock.Wide(settings().noLootTable().lightLevel(s -> lanternLight(HallShape.WIDE, s.getValue(HallPieceBlock.Wide.WIDE_CELL)))));
        WIDE_ITEM = Registry.register(BuiltInRegistries.ITEM, WIDE_ID, new HallItem(WIDE_BASE, new Item.Properties().stacksTo(1).fireResistant()
                .rarity(net.minecraft.world.item.Rarity.EPIC)));
    }

    /** The corner lanterns (pillar capitals) give full light; everything else none. */
    private static int lanternLight(HallShape shape, int cell) {
        return shape.kind(cell) == HallShape.Kind.CAPITAL ? 15 : 0;
    }

    /** 1.4.0 (H): the piece block of a hall type. */
    public static HallPieceBlock piece(HallShape shape) {
        return shape == HallShape.WIDE ? WIDE_PIECE : PIECE;
    }

    /** 1.4.0 (H): the base block of a hall type. */
    public static HallBlock base(HallShape shape) {
        return shape == HallShape.WIDE ? WIDE_BASE : BASE;
    }

    /** 1.4.0 (H): the item of a hall type. */
    public static HallItem item(HallShape shape) {
        return shape == HallShape.WIDE ? WIDE_ITEM : ITEM;
    }

    /** 1.4.0 (H): is this id one of the hall items (10x10 or wide)? */
    public static boolean isHallId(@org.jetbrains.annotations.Nullable ResourceLocation id) {
        return ID.equals(id) || WIDE_ID.equals(id);
    }

    /** 1.4.0 (H): the hall type of a hall item id (the 10x10 one for anything else). */
    public static HallShape shapeOf(@org.jetbrains.annotations.Nullable ResourceLocation id) {
        return WIDE_ID.equals(id) ? HallShape.WIDE : HallShape.NORMAL;
    }

    /**
     * Marble and gold: very high blast resistance, no pistons, forceSolidOn (the 3 px floor would otherwise count as
     * replaceable by flowing water, which would break the whole hall).
     */
    private static BlockBehaviour.Properties settings() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.QUARTZ).strength(3.0f, 1200f).sound(SoundType.STONE)
                .noOcclusion().forceSolidOn().pushReaction(PushReaction.BLOCK);
    }

    public static void init() {
        // class load = registration
    }
}
