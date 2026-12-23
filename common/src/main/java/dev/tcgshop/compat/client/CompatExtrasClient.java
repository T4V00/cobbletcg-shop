package dev.tcgshop.compat.client;

import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.client.ShopClient;
import dev.tcgshop.compat.CompatExtras;
import dev.tcgshop.entity.TcgNpc;
import dev.tcgshop.shop.ShopCoreBlock;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.ShopTier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 2.1.0: client half of the optional extras. {@link #init()} logs the render mods it sees (see
 * release/RENDER_COMPAT_2.1.0.md); {@link #blockLines} / {@link #entityLines} build the Jade / WTHIT tooltip lines from
 * what the client already has (synced shop zones, display block entities, NPC tracked data) plus the optional server data
 * written by {@link CompatExtras#blockData} / {@link CompatExtras#entityData} (village card shops, home display owners).
 * Never throws: a broken line just disappears.
 */
public final class CompatExtrasClient {
    private CompatExtrasClient() {}

    private static boolean logged;

    /** 2.1.0: called once from TcgShopClient.init(). */
    public static void init() {
        if (logged) return;
        logged = true;
        try {
            StringBuilder sb = new StringBuilder();
            for (String id : new String[]{"sodium", "embeddium", "iris", "oculus", "immediatelyfast", "jade", "wthit"})
                if (Platform.INSTANCE.isModLoaded(id)) sb.append(' ').append(id);
            if (!sb.isEmpty()) TcgShop.LOGGER.info("[compat] 2.1.0 client extras, detected:{}", sb);
        } catch (Throwable t) {
            TcgShop.LOGGER.debug("[compat] client extras detection failed", t);
        }
    }

    /** 2.1.0: tooltip lines for a block of the mod (shop core, displays / cases). {@code server} may be null or empty. */
    public static List<Component> blockLines(BlockPos pos, BlockState state, @Nullable BlockEntity be, @Nullable CompoundTag server) {
        List<Component> out = new ArrayList<>();
        try {
            CompoundTag t = server != null && server.contains(CompatExtras.KEY) ? server.getCompound(CompatExtras.KEY) : new CompoundTag();
            if (be instanceof ShopDisplayBlockEntity d) {
                int filled = 0, n = d.getContainerSize();
                for (int i = 0; i < n; i++) if (!d.getItem(i).isEmpty()) filled++;
                out.add(Component.translatable("tcgshop.compat.tip.display", filled, n).withStyle(ChatFormatting.GRAY));
                if (t.contains(CompatExtras.OWNER))
                    out.add(Component.translatable("tcgshop.compat.tip.owner", t.getString(CompatExtras.OWNER)).withStyle(ChatFormatting.GRAY));
            }
            ShopClient.ZoneInfo z = ShopClient.zoneAt(Vec3.atCenterOf(pos));
            if (z != null) {
                out.add(Component.translatable("tcgshop.compat.tip.shop_of", z.ownerName()).withStyle(ChatFormatting.GOLD));
                if (state.getBlock() instanceof ShopCoreBlock) {
                    out.add(Component.translatable("tcgshop.compat.tip.tier",
                            Component.translatable("tcgshop.shop.tier." + ShopTier.byRank(z.tier()).key)).withStyle(ChatFormatting.GRAY));
                    double stars = z.avgStars();
                    if (stars > 0) out.add(Component.translatable("tcgshop.compat.tip.stars",
                            String.format(Locale.ROOT, "%.1f", stars)).withStyle(ChatFormatting.YELLOW));
                }
                out.add(openLine(!z.closed()));
            }
            village(out, t);
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** 2.1.0: tooltip lines for a mod NPC (role, the shop it stands in). Empty for any other entity. */
    public static List<Component> entityLines(Entity e, @Nullable CompoundTag server) {
        List<Component> out = new ArrayList<>();
        if (!(e instanceof TcgNpc npc)) return out;
        try {
            String role = npc.roleKey();
            if (role != null && !role.isEmpty())
                out.add(Component.translatable("tcgshop.compat.tip.role", Component.translatable(role)).withStyle(ChatFormatting.AQUA));
            ShopClient.ZoneInfo z = ShopClient.zoneAt(e.position());
            if (z != null) {
                out.add(Component.translatable("tcgshop.compat.tip.shop_of", z.ownerName()).withStyle(ChatFormatting.GOLD));
                out.add(openLine(!z.closed()));
            }
            CompoundTag t = server != null && server.contains(CompatExtras.KEY) ? server.getCompound(CompatExtras.KEY) : new CompoundTag();
            village(out, t);
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static Component openLine(boolean open) {
        return open ? Component.translatable("tcgshop.compat.tip.open").withStyle(ChatFormatting.GREEN)
                : Component.translatable("tcgshop.compat.tip.closed").withStyle(ChatFormatting.RED);
    }

    private static void village(List<Component> out, CompoundTag t) {
        if (!t.contains(CompatExtras.VSHOP)) return;
        String key = t.getString(CompatExtras.VSHOP);
        Component name = Component.translatable(key.isEmpty() ? "tcgshop.lcs.sign.default" : key);
        out.add(Component.translatable("tcgshop.compat.tip.village", name).withStyle(ChatFormatting.GOLD));
        if (t.getBoolean(CompatExtras.VCLOSED))
            out.add(Component.translatable("tcgshop.compat.tip.village_closed").withStyle(ChatFormatting.RED));
    }
}
