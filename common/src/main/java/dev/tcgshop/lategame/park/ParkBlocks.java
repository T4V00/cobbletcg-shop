package dev.tcgshop.lategame.park;

import dev.tcgshop.TcgShop;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * 1.3 (C7) blocks and items of the theme park. Static registrations run when {@link #init()} loads the class
 * (LateGame.init): one ticket-booth block + item per {@link ParkKind} ("park_gate", "park_slide", "park_coaster",
 * "park_wheel", "park_carousel", "park_food", "park_souvenir"; the item builds the structure), their shared block
 * entity "park_core", the park path and the two-block park lamp. Models and textures: tools/gen_park_14_assets.py.
 */
public final class ParkBlocks {
    private ParkBlocks() {}

    public static final Map<ParkKind, ParkCoreBlock> CORES = new EnumMap<>(ParkKind.class);
    public static final Map<ParkKind, ParkStructureItem> ITEMS = new EnumMap<>(ParkKind.class);

    static {
        for (ParkKind k : ParkKind.values()) {
            ParkCoreBlock b = Registry.register(BuiltInRegistries.BLOCK, id("park_" + k.id), new ParkCoreBlock(k, BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE).strength(3.0f, 1200f).sound(SoundType.WOOD).noOcclusion().noLootTable()
                    .pushReaction(PushReaction.BLOCK).lightLevel(s -> 9)));
            CORES.put(k, b);
            ITEMS.put(k, Registry.register(BuiltInRegistries.ITEM, id("park_" + k.id), new ParkStructureItem(b, k,
                    new Item.Properties().stacksTo(1).fireResistant().rarity(k.ride() || k == ParkKind.GATE ? Rarity.EPIC : Rarity.RARE))));
        }
    }

    public static final BlockEntityType<ParkCoreBlockEntity> CORE_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("park_core"),
            BlockEntityType.Builder.of(ParkCoreBlockEntity::new, CORES.values().toArray(new Block[0])).build(null));

    public static final ParkPathBlock PATH = Registry.register(BuiltInRegistries.BLOCK, id("park_path"), new ParkPathBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.TERRACOTTA_ORANGE).strength(1.5f, 6f).sound(SoundType.STONE)));
    public static final ParkLampBlock LAMP = Registry.register(BuiltInRegistries.BLOCK, id("park_lamp"), new ParkLampBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_GREEN).strength(1.5f, 6f).sound(SoundType.LANTERN).noOcclusion().pushReaction(PushReaction.DESTROY)
            .lightLevel(s -> s.getValue(ParkLampBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER ? 15 : 0)));
    public static final ParkPlainItem PATH_ITEM = Registry.register(BuiltInRegistries.ITEM, id("park_path"), new ParkPlainItem(PATH, new Item.Properties().rarity(Rarity.UNCOMMON)));
    public static final ParkPlainItem LAMP_ITEM = Registry.register(BuiltInRegistries.ITEM, id("park_lamp"), new ParkPlainItem(LAMP, new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON)));

    /** Creative tab entries. */
    public static List<Item> items() {
        List<Item> l = new ArrayList<>(ITEMS.values());
        l.add(PATH_ITEM);
        l.add(LAMP_ITEM);
        return l;
    }

    public static Block[] coreBlocks() {
        return CORES.values().toArray(new Block[0]);
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path);
    }

    public static void init() {
        // class load = registration
    }

    /** Path / lamp item: tooltip says it needs the park licence and only counts inside your own park. */
    public static class ParkPlainItem extends BlockItem {
        public ParkPlainItem(Block block, Properties settings) {
            super(block, settings);
        }

        @Override
        public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext context, List<net.minecraft.network.chat.Component> tooltip,
                                    net.minecraft.world.item.TooltipFlag type) {
            String key = getBlock() == PATH ? "tcgshop.park.tip.path" : "tcgshop.park.tip.lamp";
            tooltip.add(net.minecraft.network.chat.Component.translatable(key).withStyle(net.minecraft.ChatFormatting.GRAY));
            tooltip.add(net.minecraft.network.chat.Component.translatable("tcgshop.park.tip.licence").withStyle(net.minecraft.ChatFormatting.DARK_PURPLE));
        }

        @Override
        public net.minecraft.world.InteractionResult place(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            // no player (another mod's placer / automation) = nobody holds a licence, same rule as ParkRules.placeProblem
            if (!ctx.getLevel().isClientSide && (ctx.getPlayer() == null || !ParkRules.mayUse(ctx.getPlayer()))) {
                if (ctx.getPlayer() != null) ParkRules.tellNoLicence(ctx.getPlayer());
                return net.minecraft.world.InteractionResult.FAIL;
            }
            return super.place(ctx);
        }
    }
}
