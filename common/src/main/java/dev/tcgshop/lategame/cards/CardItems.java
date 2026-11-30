package dev.tcgshop.lategame.cards;

import com.mojang.serialization.Codec;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.bounty.BountyBoardBlock;
import dev.tcgshop.lategame.cases.SealedCaseItem;
import dev.tcgshop.lategame.misprint.PremiumPackItem;
import dev.tcgshop.lategame.ultimate.UltimateCrownItem;
import dev.tcgshop.lategame.walloffame.WallOfFameBlock;
import dev.tcgshop.lategame.walloffame.WallOfFameBlockEntity;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * 1.3 (C3b) registration of the card-chase items and blocks. Static registrations run when {@link #init()} loads the
 * class (LateGame.init):
 * <ul>
 *   <li>sealed_case_6 / sealed_case_12 (lategame.cases): a sealed case of 6 or 12 booster boxes; its set is the
 *       booster box's tcgshop:box_set component.</li>
 *   <li>premium_pack (lategame.misprint): a premium pack of the set in tcgshop:premium_set, the only source of error cards.</li>
 *   <li>ultimate_crown (lategame.ultimate): the unique reward of the ultimate collection challenge (tcgshop:crown_info =
 *       "owner name|number|day").</li>
 *   <li>wall_of_fame (lategame.walloffame): wall frame for three Grade 10 slabs, with its block entity.</li>
 *   <li>bounty_board (lategame.bounty): the wall board where any player sees and fills the server's bounties.</li>
 * </ul>
 * Models and textures: tools/gen_cards_14_assets.py.
 */
public final class CardItems {
    private CardItems() {}

    public static final DataComponentType<String> PREMIUM_SET = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "premium_set"),
            DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
    /** Case toppers (extra god packs) sealed in a case when it was bought. */
    public static final DataComponentType<Integer> CASE_TOPPERS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "case_toppers"),
            DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    public static final DataComponentType<String> CROWN_INFO = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "crown_info"),
            DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());

    public static final SealedCaseItem SEALED_CASE_6 = item("sealed_case_6", new SealedCaseItem(0, new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)
            .component(dev.tcgshop.shop.TcgBlocks.BOX_SET, "mew151")));
    public static final SealedCaseItem SEALED_CASE_12 = item("sealed_case_12", new SealedCaseItem(1, new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)
            .component(dev.tcgshop.shop.TcgBlocks.BOX_SET, "mew151")));
    public static final PremiumPackItem PREMIUM_PACK = item("premium_pack", new PremiumPackItem(new Item.Properties().stacksTo(16).rarity(Rarity.EPIC)
            .component(PREMIUM_SET, "mew151")));
    public static final UltimateCrownItem ULTIMATE_CROWN = item("ultimate_crown", new UltimateCrownItem(new Item.Properties().stacksTo(1).fireResistant()
            .rarity(Rarity.EPIC)));

    public static final WallOfFameBlock WALL_OF_FAME = Registry.register(BuiltInRegistries.BLOCK, id("wall_of_fame"),
            new WallOfFameBlock(BlockBehaviour.Properties.of().mapColor(MapColor.GOLD).strength(2.5f, 1200f).sound(SoundType.WOOD)
                    .noOcclusion().pushReaction(PushReaction.BLOCK).lightLevel(s -> 7)));
    public static final BlockItem WALL_OF_FAME_ITEM = item("wall_of_fame", new BlockItem(WALL_OF_FAME, new Item.Properties().stacksTo(16).rarity(Rarity.EPIC)));
    public static final BlockEntityType<WallOfFameBlockEntity> WALL_OF_FAME_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("wall_of_fame"),
            BlockEntityType.Builder.of(WallOfFameBlockEntity::new, WALL_OF_FAME).build(null));

    public static final BountyBoardBlock BOUNTY_BOARD = Registry.register(BuiltInRegistries.BLOCK, id("bounty_board"),
            new BountyBoardBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.0f, 6f).sound(SoundType.WOOD).noOcclusion()));
    public static final BlockItem BOUNTY_BOARD_ITEM = item("bounty_board", new BlockItem(BOUNTY_BOARD, new Item.Properties().stacksTo(16).rarity(Rarity.RARE)));

    /** Creative tab entries (1.4.0: without the premium pack while packs are hidden, see PackVisibility). */
    public static List<Item> items() {
        if (dev.masterball.api.item.PackVisibility.hidden())
            return List.of(SEALED_CASE_6, SEALED_CASE_12, ULTIMATE_CROWN, WALL_OF_FAME_ITEM, BOUNTY_BOARD_ITEM);
        return List.of(SEALED_CASE_6, SEALED_CASE_12, PREMIUM_PACK, ULTIMATE_CROWN, WALL_OF_FAME_ITEM, BOUNTY_BOARD_ITEM);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path);
    }

    private static <T extends Item> T item(String path, T item) {
        return Registry.register(BuiltInRegistries.ITEM, id(path), item);
    }

    public static void init() {
        // class load = registration
        // 1.4.0 (P): the premium pack is a booster pack: hidden from creative and recipe viewers with the API packs
        // unless showPacksInCreativeAndRecipeViewers is on (config/masterball-api.json).
        dev.masterball.api.item.PackVisibility.registerPack(PREMIUM_PACK);
    }
}
