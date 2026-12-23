package dev.tcgshop.compat;

import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * 2.1.0: FTB Chunks (and through it FTB Teams) claim awareness, by reflection only: no compile dependency, fails soft
 * (absent / API changed = "no claim", "may edit") and warns once. Verified against ftb-chunks-neoforge 2101.1.24,
 * ftb-teams 2101.1.12 and ftb-library 2101.1.40 (same API on Fabric):
 * {@code FTBChunksAPI.api().isManagerLoaded()/getManager()}, {@code ClaimedChunkManager.getChunk(ChunkDimPos)} and
 * {@code shouldPreventInteraction(Entity, InteractionHand, BlockPos, Protection, Entity)},
 * {@code ClaimedChunk.getTeamData().getTeam()}, {@code Team.getOwner()}, {@code Protection.EDIT_BLOCK},
 * {@code new ChunkDimPos(Level, BlockPos)}.
 * <p>The mod's own protection code does not call this yet: the lead wires the hooks (shop core placement, prefab sites).</p>
 */
public final class FtbChunksCompat {
    private FtbChunksCompat() {}

    private static boolean tried, ok, warned;
    private static Method api, managerLoaded, getManager, getChunk, preventInteraction, getTeamData, getTeam, getOwner;
    private static Constructor<?> chunkDimPos;
    private static Object editBlock;

    /** 2.1.0: FTB Chunks is installed and its API could be linked. */
    public static boolean present() {
        return init();
    }

    private static synchronized boolean init() {
        if (tried) return ok;
        tried = true;
        try {
            if (!Platform.INSTANCE.isModLoaded("ftbchunks")) return ok = false;
            Class<?> apiCls = Class.forName("dev.ftb.mods.ftbchunks.api.FTBChunksAPI");
            api = apiCls.getMethod("api");
            Class<?> apiItf = Class.forName("dev.ftb.mods.ftbchunks.api.FTBChunksAPI$API");
            managerLoaded = apiItf.getMethod("isManagerLoaded");
            getManager = apiItf.getMethod("getManager");
            Class<?> cdp = Class.forName("dev.ftb.mods.ftblibrary.math.ChunkDimPos");
            chunkDimPos = cdp.getConstructor(Level.class, BlockPos.class);
            Class<?> mgr = Class.forName("dev.ftb.mods.ftbchunks.api.ClaimedChunkManager");
            getChunk = mgr.getMethod("getChunk", cdp);
            Class<?> prot = Class.forName("dev.ftb.mods.ftbchunks.api.Protection");
            preventInteraction = mgr.getMethod("shouldPreventInteraction", Entity.class, InteractionHand.class, BlockPos.class, prot, Entity.class);
            editBlock = prot.getField("EDIT_BLOCK").get(null);
            getTeamData = Class.forName("dev.ftb.mods.ftbchunks.api.ClaimedChunk").getMethod("getTeamData");
            getTeam = Class.forName("dev.ftb.mods.ftbchunks.api.ChunkTeamData").getMethod("getTeam");
            getOwner = Class.forName("dev.ftb.mods.ftbteams.api.Team").getMethod("getOwner");
            ok = true;
            TcgShop.LOGGER.info("[compat] FTB Chunks linked (claim-aware shops)");
        } catch (Throwable t) {
            ok = false;
            warn("link", t);
        }
        return ok;
    }

    private static void warn(String what, Throwable t) {
        if (warned) return;
        warned = true;
        TcgShop.LOGGER.warn("[compat] FTB Chunks {} failed, claims are ignored: {}", what, t.toString());
    }

    @Nullable
    private static Object manager() throws Exception {
        Object a = api.invoke(null);
        if (a == null || !(Boolean) managerLoaded.invoke(a)) return null;
        return getManager.invoke(a);
    }

    /**
     * 2.1.0: owner of the FTB claim at {@code pos} (the owner of the claiming team; for a personal team, the player), or
     * null if unclaimed, FTB Chunks is absent or anything fails.
     */
    @Nullable
    public static UUID claimOwner(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !init()) return null;
        try {
            Object m = manager();
            if (m == null) return null;
            Object chunk = getChunk.invoke(m, chunkDimPos.newInstance(level, pos));
            if (chunk == null) return null;
            Object data = getTeamData.invoke(chunk);
            Object team = data == null ? null : getTeam.invoke(data);
            return team == null ? null : (UUID) getOwner.invoke(team);
        } catch (Throwable t) {
            warn("claimOwner", t);
            return null;
        }
    }

    /**
     * 2.1.0: may {@code p} edit blocks at {@code pos} as far as FTB Chunks is concerned (its own rules: team members,
     * allies, bypass, fake players)? True when unclaimed, FTB Chunks is absent or anything fails (fail soft).
     */
    public static boolean canEdit(ServerPlayer p, BlockPos pos) {
        if (p == null || pos == null || !init()) return true;
        try {
            Object m = manager();
            if (m == null) return true;
            return !(Boolean) preventInteraction.invoke(m, p, InteractionHand.MAIN_HAND, pos, editBlock, null);
        } catch (Throwable t) {
            warn("canEdit", t);
            return true;
        }
    }

    /**
     * 2.1.0: {@link #canEdit} for every chunk an area touches (checked at the box's floor, one position per chunk), e.g. a
     * new shop zone or a prefab site. True when FTB Chunks is absent.
     */
    public static boolean canEditBox(ServerPlayer p, AABB box) {
        if (p == null || box == null || !init()) return true;
        int x0 = ((int) Math.floor(box.minX)) >> 4, x1 = ((int) Math.floor(box.maxX - 1e-6)) >> 4;
        int z0 = ((int) Math.floor(box.minZ)) >> 4, z1 = ((int) Math.floor(box.maxZ - 1e-6)) >> 4;
        int y = (int) Math.floor(box.minY);
        if ((long) (x1 - x0 + 1) * (z1 - z0 + 1) > 1024) return true; // 2.1.0: absurd areas are not ours to judge
        for (int cx = x0; cx <= x1; cx++)
            for (int cz = z0; cz <= z1; cz++)
                if (!canEdit(p, new BlockPos((cx << 4) + 8, y, (cz << 4) + 8))) return false;
        return true;
    }
}
