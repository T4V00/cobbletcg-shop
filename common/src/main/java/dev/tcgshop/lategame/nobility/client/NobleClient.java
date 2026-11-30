package dev.tcgshop.lategame.nobility.client;

import dev.tcgshop.lategame.nobility.NobleTitles;
import dev.tcgshop.lategame.prestige.Prestige;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C2) client copy of every online player's badge line (NobleTitles sync, PhonePayloads.Apps k = "nobles"): the
 * shown noble title, the prestige rank and the trillionaire milestone badge. PlayerEntityRendererMixin draws
 * {@link #line} above the player's name (above their TCG title when they have one).
 */
public final class NobleClient {
    private NobleClient() {}

    /** uuid -> {title, prestige, milestone}. */
    private static final Map<UUID, int[]> LINES = new HashMap<>();
    private static final Map<UUID, Component> CACHE = new HashMap<>();
    private static final int[] BADGE_COLORS = {0xFFD34D, 0x4EE2EC, 0xC98BFF};

    public static void accept(CompoundTag d) {
        if (d.getBoolean("full")) LINES.clear();
        CACHE.clear();
        ListTag l = d.getList("l", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag e = l.getCompound(i);
            if (!e.hasUUID("u")) continue;
            int[] v = {e.getInt("t"), e.getInt("p"), e.getInt("m"), e.contains("f") ? e.getInt("f") : -1};
            if (v[0] < 0 && v[1] <= 0 && v[2] <= 0 && v[3] < 0) LINES.remove(e.getUUID("u"));
            else LINES.put(e.getUUID("u"), v);
        }
    }

    public static void reset() {
        LINES.clear();
        CACHE.clear();
    }

    /** The badge line of that player, or null (nothing to show). */
    @Nullable
    public static Component line(UUID player) {
        int[] v = LINES.get(player);
        if (v == null) return null;
        return CACHE.computeIfAbsent(player, k -> build(v));
    }

    static Component build(int[] v) {
        MutableComponent out = Component.empty();
        boolean any = false;
        if (v[1] > 0) {
            out.append(Component.literal("✦" + v[1] + " ").append(Component.translatable("tcgshop.prestige.rank." + Math.min(v[1], Prestige.RANK_NAMES)))
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
            any = true;
        }
        if (v[0] >= 0 && v[0] <= NobleTitles.DON) {
            if (any) out.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY));
            out.append(Component.translatable(v[0] == NobleTitles.DON ? "tcgshop.noble.don" : "tcgshop.noble." + v[0])
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
            any = true;
        }
        if (v.length > 3 && v[3] >= 0 && v[3] < 5) { // 1.3 (C6): philanthropy rank (charity foundations)
            if (any) out.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY));
            out.append(Component.literal("♥ ").append(Component.translatable("tcgshop.charity.rank." + v[3])).withStyle(ChatFormatting.LIGHT_PURPLE));
            any = true;
        }
        if (v[2] > 0) {
            if (any) out.append(Component.literal(" "));
            out.append(Component.literal("◆".repeat(Math.min(3, v[2]))).withColor(BADGE_COLORS[Math.min(3, v[2]) - 1]));
        }
        return out;
    }
}
