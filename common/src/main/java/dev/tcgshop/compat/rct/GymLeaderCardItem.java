package dev.tcgshop.compat.rct;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.Locale;

/** 2.2.0: the Gym Leader Card item (see {@link RctItems}). A foil trophy with the leader's name, title, region and badge. */
public class GymLeaderCardItem extends Item {
    public GymLeaderCardItem(Properties settings) {
        super(settings);
    }

    @Override
    public Component getName(ItemStack stack) {
        RctGyms.Leader l = RctItems.leaderOf(stack);
        if (l == null) return super.getName(stack);
        return Component.translatable("item.tcgshop.gym_leader_card.named", Component.translatable(l.nameKey()));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        RctGyms.Leader l = RctItems.leaderOf(stack);
        if (l == null) {
            tooltip.add(Component.translatable("tcgshop.rcthard.card.unknown").withStyle(ChatFormatting.GRAY));
            return;
        }
        tooltip.add(Component.translatable(l.titleKey()).withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
        tooltip.add(Component.translatable("tcgshop.rcthard.card.region",
                Component.translatable("tcgshop.rcthard.region." + l.region()), l.order()).withStyle(ChatFormatting.GRAY));
        String badgeKey = "item." + l.badgeItem().replace(':', '.');
        tooltip.add(Component.translatable("tcgshop.rcthard.card.badge",
                Component.translatableWithFallback(badgeKey, pretty(l.badgeItem()))).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tcgshop.rcthard.card.type",
                Component.translatable("tcgshop.rcthard.type." + l.type()), l.levelCap()).withStyle(ChatFormatting.DARK_GRAY));
        CompoundTag meta = stack.get(RctItems.GYM_LEADER_META);
        if (meta == null || meta.getBoolean("hard"))
            tooltip.add(Component.translatable("tcgshop.rcthard.card.hard").withStyle(ChatFormatting.LIGHT_PURPLE));
        if (meta != null && meta.contains("player"))
            tooltip.add(Component.translatable("tcgshop.rcthard.card.won", meta.getString("player"), meta.getLong("day"))
                    .withStyle(ChatFormatting.DARK_AQUA));
    }

    /** "cobbleversebadges:kanto_boulder_badge" -> "Kanto Boulder Badge" (when CobbleverseBadges is not installed). */
    static String pretty(String id) {
        String p = id.substring(id.indexOf(':') + 1);
        StringBuilder b = new StringBuilder();
        for (String w : p.split("_")) {
            if (w.isEmpty()) continue;
            if (!b.isEmpty()) b.append(' ');
            b.append(w.substring(0, 1).toUpperCase(Locale.ROOT)).append(w.substring(1));
        }
        return b.toString();
    }
}
