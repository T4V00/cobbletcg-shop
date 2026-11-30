package dev.tcgshop.lategame.milestones;

import dev.tcgshop.TcgShop;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;

/**
 * 1.3 (C2 item 71) the trillionaire trophies (cosmetic, one per milestone): trillion_trophy_1t (gold), _10t (diamond),
 * _100t (holographic). Registered when {@link #init()} loads the class (LateGame.init). Models and textures:
 * tools/gen_empire_assets.py.
 */
public final class MilestoneItems {
    private MilestoneItems() {}

    public static final String[] KEYS = {"1t", "10t", "100t"};
    public static final List<Item> TROPHIES;

    static {
        Item[] items = new Item[KEYS.length];
        for (int i = 0; i < KEYS.length; i++) {
            int tier = i;
            items[i] = Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "trillion_trophy_" + KEYS[i]),
                    new Item(new Item.Properties().stacksTo(1).fireResistant().rarity(i == 0 ? Rarity.RARE : Rarity.EPIC)) {
                        @Override
                        public Component getName(ItemStack stack) {
                            return Component.translatable(getDescriptionId()).withColor(tier == 0 ? 0xFFFFD34D : tier == 1 ? 0xFF4EE2EC : 0xFFC98BFF)
                                    .withStyle(ChatFormatting.BOLD);
                        }

                        @Override
                        public boolean isFoil(ItemStack stack) {
                            return tier == 2;
                        }

                        @Override
                        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
                            tip.add(Component.translatable("tcgshop.milestone.trophy.tip." + tier).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                            tip.add(Component.translatable("tcgshop.milestone.trophy.cosmetic").withStyle(ChatFormatting.DARK_GRAY));
                        }
                    });
        }
        TROPHIES = List.of(items);
    }

    public static void init() {
        // class load = registration
    }
}
