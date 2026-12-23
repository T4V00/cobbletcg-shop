package dev.tcgshop.compat;

import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.world.npcshop.NpcShopState;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * 2.1.0: optional integrations that need no compile dependency at runtime: Jade / WTHIT tooltips (plugins in
 * {@code compat/tooltip/}, discovered by those mods themselves) and FTB Chunks claims ({@link FtbChunksCompat}).
 *
 * <p>The tooltip plugins are thin adapters: the server half of the data lives here ({@link #blockData} /
 * {@link #entityData}, plain NBT under {@link #KEY}) and the client half in {@code compat.client.CompatExtrasClient}, so
 * both tooltip mods show the same lines and the selftest can check the data without either mod installed. Everything is
 * read-only.</p>
 */
public final class CompatExtras {
    private CompatExtras() {}

    /** 2.1.0: root key of the server data the tooltip mods send to the client. */
    public static final String KEY = "tcgshop";
    /** 2.1.0: keys inside {@link #KEY}: village shop name key ("" = the default sign name), closed flag, home display owner name. */
    public static final String VSHOP = "vshop", VCLOSED = "vclosed", OWNER = "owner";

    private static boolean logged;

    /** 2.1.0: called once from TcgShop.init(); only logs which integrations are active (the plugins register themselves). */
    public static void register() {
        if (logged) return;
        logged = true;
        try {
            StringBuilder sb = new StringBuilder();
            if (jade()) sb.append(" Jade");
            if (wthit()) sb.append(" WTHIT");
            if (FtbChunksCompat.present()) sb.append(" FTB-Chunks");
            if (Platform.INSTANCE.isModLoaded("ftbteams")) sb.append(" FTB-Teams");
            if (!sb.isEmpty()) TcgShop.LOGGER.info("[compat] 2.1.0 extras active:{}", sb);
        } catch (Throwable t) {
            TcgShop.LOGGER.debug("[compat] extras detection failed", t);
        }
    }

    public static boolean jade() {
        return Platform.INSTANCE.isModLoaded("jade");
    }

    public static boolean wthit() {
        return Platform.INSTANCE.isModLoaded("wthit");
    }

    /**
     * 2.1.0: server data for a looked-at block of the mod (a display / case): the village card shop it belongs to and,
     * for home displays, the owner's name. Writes nothing when there is nothing to show. Never throws.
     */
    public static void blockData(CompoundTag out, ServerLevel level, BlockPos pos, @Nullable BlockEntity be) {
        try {
            CompoundTag t = new CompoundTag();
            villageShop(t, level, pos);
            if (be instanceof ShopDisplayBlockEntity d && d.owner != null && d.isHome()) {
                String name = playerName(level, d.owner);
                if (name != null) t.putString(OWNER, name);
            }
            if (!t.isEmpty()) out.put(KEY, t);
        } catch (Throwable ignored) {
        }
    }

    /** 2.1.0: server data for a looked-at mod NPC (village card shop keepers / guards: the shop they serve). Never throws. */
    public static void entityData(CompoundTag out, ServerLevel level, Entity entity) {
        try {
            CompoundTag t = new CompoundTag();
            villageShop(t, level, entity.blockPosition());
            if (!t.isEmpty()) out.put(KEY, t);
        } catch (Throwable ignored) {
        }
    }

    private static void villageShop(CompoundTag t, ServerLevel level, BlockPos pos) {
        NpcShopState st = NpcShopState.get(level);
        NpcShopState.Shop s = st == null ? null : st.shopAt(pos);
        if (s == null) return;
        t.putString(VSHOP, s.nameKey == null ? "" : s.nameKey);
        if (st.isClosed(s.id, level.getGameTime())) t.putBoolean(VCLOSED, true);
    }

    @Nullable
    private static String playerName(ServerLevel level, UUID id) {
        var online = level.getServer().getPlayerList().getPlayer(id);
        if (online != null) return online.getGameProfile().getName();
        var cache = level.getServer().getProfileCache();
        return cache == null ? null : cache.get(id).map(com.mojang.authlib.GameProfile::getName).orElse(null);
    }
}
