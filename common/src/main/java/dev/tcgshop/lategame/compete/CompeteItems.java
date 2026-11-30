package dev.tcgshop.lategame.compete;

import dev.tcgshop.TcgShop;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;

/**
 * 1.3 (C5) the competition trophies (cosmetic): world_champion_trophy (world championship, item 58: engraved with the
 * year and the champion's name) and league_medal (1st place of an official league week, item 20: division and week).
 * The engraving is kept in the stack's custom data ("year" / "div" + "week" and "name"). Registered when {@link #init()}
 * loads the class (LateGame.init). Models and textures: tools/gen_compete_14_assets.py.
 */
public final class CompeteItems {
    private CompeteItems() {}

    public static final Item WORLD_TROPHY = Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "world_champion_trophy"),
            new Item(new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC)) {
                @Override
                public Component getName(ItemStack stack) {
                    return Component.translatable(getDescriptionId()).withColor(0xFFFFD34D).withStyle(ChatFormatting.BOLD);
                }

                @Override
                public boolean isFoil(ItemStack stack) {
                    return true;
                }

                @Override
                public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
                    CompoundTag t = tag(stack);
                    if (t.contains("year")) tip.add(Component.translatable("tcgshop.worlds.trophy.year", t.getInt("year"), t.getString("name")).withStyle(ChatFormatting.GOLD));
                    tip.add(Component.translatable("tcgshop.worlds.trophy.tip").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                    tip.add(Component.translatable("tcgshop.compete.cosmetic").withStyle(ChatFormatting.DARK_GRAY));
                }
            });

    public static final Item LEAGUE_MEDAL = Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "league_medal"),
            new Item(new Item.Properties().stacksTo(16).rarity(Rarity.RARE)) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
                    CompoundTag t = tag(stack);
                    if (t.contains("div"))
                        tip.add(Component.translatable("tcgshop.league.medal.line", Component.translatable("tcgshop.league.div." + t.getInt("div")), t.getLong("week") + 1,
                                t.getString("name")).withStyle(ChatFormatting.GOLD));
                    tip.add(Component.translatable("tcgshop.league.medal.tip").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                    tip.add(Component.translatable("tcgshop.compete.cosmetic").withStyle(ChatFormatting.DARK_GRAY));
                }
            });

    static CompoundTag tag(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d == null ? new CompoundTag() : d.copyTag();
    }

    /** An engraved trophy / medal. */
    public static ItemStack engraved(Item item, CompoundTag engraving) {
        ItemStack st = new ItemStack(item);
        st.set(DataComponents.CUSTOM_DATA, CustomData.of(engraving));
        return st;
    }

    public static void init() {
        // class load = registration
    }
}
