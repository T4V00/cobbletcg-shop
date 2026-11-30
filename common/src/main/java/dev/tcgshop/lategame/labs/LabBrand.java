package dev.tcgshop.lategame.labs;

import com.mojang.serialization.Codec;
import dev.tcgshop.TcgShop;
import dev.tcgshop.grading.Grading;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C3 item 7) certificate brand of a player's own grading company. A slab graded in a player's lab carries the
 * usual tcgshop:grade + tcgshop:grade_cert (so it is valued, stored and traded exactly like a CobbleGrade slab of that
 * grade) plus tcgshop:grade_brand = "name|CODE|rrggbb": its name shows "[CODE 9.5]" instead of "[CG 9.5]" and its tooltip
 * the brand name in the brand colour instead of "CobbleGrade".
 */
public final class LabBrand {
    private LabBrand() {}

    public static final DataComponentType<String> BRAND = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "grade_brand"),
            DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());

    /** Original preset brands (index 1..); index 0 is "<player> Grading". */
    static final String[] NAMES = {"", "Apex Slab Co.", "Prism Grading Guild", "Royal Gem Authority", "Mintline Labs", "Titan Card Certification",
            "Aurora Grading House", "Crown Certified", "Vault Seal Grading", "Holo Standard", "Summit Card Lab", "Obsidian Grade Works", "Celestial Slabs"};
    static final String[] CODES = {"", "ASC", "PGG", "RGA", "MTL", "TCC", "AGH", "CRC", "VSG", "HOS", "SCL", "OGW", "CEL"};
    /** Brand colours (RGB). */
    static final int[] COLORS = {0xFFC233, 0x43D9A0, 0x5AA9FF, 0xFF6B9D, 0xB07CFF, 0xFF9F43, 0xE4E8F4, 0x4EE2EC};

    public static void init() {}

    static int brands() {
        return NAMES.length;
    }

    /** Name of brand i for that player (0 = their own name). */
    static String name(int i, String player) {
        i = Math.floorMod(i, NAMES.length);
        return i == 0 ? player + " Grading" : NAMES[i];
    }

    static String code(int i, String player) {
        i = Math.floorMod(i, NAMES.length);
        if (i != 0) return CODES[i];
        StringBuilder b = new StringBuilder();
        for (char ch : player.toUpperCase(Locale.ROOT).toCharArray()) if (Character.isLetterOrDigit(ch) && b.length() < 3) b.append(ch);
        if (b.isEmpty()) b.append("PG");
        return b.append('G').toString();
    }

    static int color(int i) {
        return COLORS[Math.floorMod(i, COLORS.length)];
    }

    /** Marks a slab (Grading.apply result) with the brand: name "[CODE x]" and the brand component. */
    static ItemStack brand(ItemStack slab, ItemStack raw, String name, String code, int rgb) {
        int g = Grading.grade(slab);
        slab.set(BRAND, name.replace('|', '/') + "|" + code + "|" + String.format(Locale.ROOT, "%06x", rgb & 0xFFFFFF));
        Component original = Grading.plain(raw).getHoverName();
        slab.set(net.minecraft.core.component.DataComponents.ITEM_NAME, Component.empty().append(original)
                .append(Component.literal(" [" + code + " " + Grading.format(g) + "]").withColor(Grading.color(g) & 0xFFFFFF)));
        return slab;
    }

    /** Tooltip grade line of a branded slab ("<brand> 9.5 · GEM MINT"), or null for any other card. */
    @Nullable
    public static Component tooltip(ItemStack st, int g) {
        String v = st.isEmpty() ? null : st.get(BRAND);
        if (v == null || g <= 0) return null;
        String[] p = v.split("\\|");
        int rgb = 0xFFFFFF;
        try {
            if (p.length > 2) rgb = Integer.parseInt(p[2], 16);
        } catch (NumberFormatException ignored) {
        }
        return Component.literal(p[0] + " ").withStyle(ChatFormatting.BOLD).withColor(rgb)
                .append(Component.literal(Grading.format(g) + " · ").withColor(Grading.color(g) & 0xFFFFFF))
                .append(Component.translatable(Grading.labelKey(g)).withColor(Grading.color(g) & 0xFFFFFF));
    }
}
