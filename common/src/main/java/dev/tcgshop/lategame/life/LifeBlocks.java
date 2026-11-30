package dev.tcgshop.lategame.life;

import dev.tcgshop.TcgShop;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/**
 * 1.3 (C6) blocks and items of the "lifestyle and Cobblemon" systems. Static registrations run when {@link #init()}
 * loads the class (LateGame.init):
 * <ul>
 *   <li>shuttle_stop (lategame.travel): the fast travel arrival point of the shop it stands in;</li>
 *   <li>high_roller_table (lategame.highroller): the felt table of the high-roller room (its games are played near one);</li>
 *   <li>membership_card (lategame.membership): the VIP member's card (cosmetic: tier and name in the tooltip).</li>
 * </ul>
 * Models and textures: tools/gen_life_14_assets.py.
 */
public final class LifeBlocks {
    private LifeBlocks() {}

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path);
    }

    public static final LifeDecorBlock SHUTTLE_STOP = Registry.register(BuiltInRegistries.BLOCK, id("shuttle_stop"),
            new LifeDecorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(2.0f, 6f).sound(SoundType.METAL).noOcclusion()
                    .lightLevel(s -> 7), LifeDecorBlock.Kind.STOP));
    public static final LifeDecorBlock HIGH_ROLLER_TABLE = Registry.register(BuiltInRegistries.BLOCK, id("high_roller_table"),
            new LifeDecorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.0f, 6f).sound(SoundType.WOOD).noOcclusion(),
                    LifeDecorBlock.Kind.TABLE));

    public static final BlockItem SHUTTLE_STOP_ITEM = Registry.register(BuiltInRegistries.ITEM, id("shuttle_stop"),
            new BlockItem(SHUTTLE_STOP, new Item.Properties().stacksTo(16).rarity(Rarity.RARE)) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
                    tip.add(Component.translatable("tcgshop.travel.stop.tip").withStyle(ChatFormatting.GRAY));
                }
            });
    public static final BlockItem HIGH_ROLLER_TABLE_ITEM = Registry.register(BuiltInRegistries.ITEM, id("high_roller_table"),
            new BlockItem(HIGH_ROLLER_TABLE, new Item.Properties().stacksTo(16).rarity(Rarity.EPIC)) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
                    tip.add(Component.translatable("tcgshop.highroller.table.tip").withStyle(ChatFormatting.GRAY));
                }
            });

    private static final int[] CARD_COLORS = {0xFFC9D1E0, 0xFFFFD34D, 0xFFE0E0E0};

    public static final Item MEMBER_CARD = Registry.register(BuiltInRegistries.ITEM, id("membership_card"),
            new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)) {
                @Override
                public Component getName(ItemStack stack) {
                    int t = tier(stack);
                    return Component.translatable("tcgshop.member.card.name", Component.translatable("tcgshop.member.tier." + t)).withColor(CARD_COLORS[t]);
                }

                @Override
                public boolean isFoil(ItemStack stack) {
                    return tier(stack) >= 1;
                }

                @Override
                public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
                    CustomData d = stack.get(DataComponents.CUSTOM_DATA);
                    CompoundTag t = d == null ? new CompoundTag() : d.copyTag();
                    if (t.contains("name")) tip.add(Component.translatable("tcgshop.member.card.holder", t.getString("name")).withStyle(ChatFormatting.GOLD));
                    tip.add(Component.translatable("tcgshop.member.card.tip").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                }
            });

    static int tier(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        int t = d == null ? 0 : d.copyTag().getInt("tier");
        return Math.max(0, Math.min(2, t));
    }

    /** Creative tab entries. */
    public static List<Item> items() {
        return List.of(SHUTTLE_STOP_ITEM, HIGH_ROLLER_TABLE_ITEM, MEMBER_CARD);
    }

    public static void init() {
        // class load = registration
    }
}
