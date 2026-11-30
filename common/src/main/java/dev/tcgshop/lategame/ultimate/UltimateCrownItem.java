package dev.tcgshop.lategame.ultimate;

import dev.tcgshop.lategame.cards.CardItems;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * 1.3 (C3b item 72) the Ultimate Collector's Crown: the unique reward of the ultimate collection challenge. Its
 * tcgshop:crown_info = "owner name|number|day" says who earned it, as which completer of the server and on which day.
 * Cosmetic (no effect); it cannot burn.
 */
public class UltimateCrownItem extends Item {
    public UltimateCrownItem(Properties settings) {
        super(settings);
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable(getDescriptionId()).withColor(0xFFD34D).withStyle(ChatFormatting.BOLD);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        String info = stack.get(CardItems.CROWN_INFO);
        if (info != null) {
            String[] p = info.split("\\|");
            if (p.length >= 3) tip.add(Component.translatable("tcgshop.ultimate.crown.who", p[0], p[1], p[2]).withStyle(ChatFormatting.GOLD));
        }
        tip.add(Component.translatable("tcgshop.ultimate.crown.tip").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        tip.add(Component.translatable("tcgshop.milestone.trophy.cosmetic").withStyle(ChatFormatting.DARK_GRAY));
    }
}
