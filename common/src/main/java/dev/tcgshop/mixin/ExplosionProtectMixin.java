package dev.tcgshop.mixin;

import dev.tcgshop.world.protect.ProtectedBoxes;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * 1.5.0 (Phase 1, D9): creepers, TNT, ghasts, beds, wind charges... never break or trigger blocks inside an active shop
 * zone (ShopZones.at, the same zones ShopProtection guards against players). 1.9.0: any ProtectedBoxes box. Runs at the start of finalizeExplosion,
 * after explode() filled toBlow (and after the loaders' detonate events), so the block breaking, the fire placement and
 * the client packet (ServerLevel.explode sends getToBlow() afterwards) all skip them. Server side only: the client gets
 * the already filtered list. Entity damage and knockback are unchanged.
 */
@Mixin(Explosion.class)
public abstract class ExplosionProtectMixin {
    @Shadow @Final private Level level;
    @Shadow @Final private ObjectArrayList<BlockPos> toBlow;

    @Inject(method = "finalizeExplosion", at = @At("HEAD"))
    private void tcgshop$protectShops(boolean spawnParticles, CallbackInfo ci) {
        if (toBlow.isEmpty() || !(level instanceof ServerLevel sw)) return;
        // 1.5.0: bounds of the blast first, so an explosion far from every shop costs one pass and no allocation per block
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : toBlow) {
            x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
        }
        AABB blast = new AABB(x0, y0, z0, x1 + 1, y1 + 1, z1 + 1);
        // 1.9.0: every protected box (player shops, village card shops, towers, gyms, prefab sites), not only shop zones
        List<ProtectedBoxes.Box> near = ProtectedBoxes.near(sw, blast);
        if (near.isEmpty()) return;
        toBlow.removeIf(p -> tcgshop$inside(near, p));
    }

    /** Same bounds test as ShopZones.Zone.contains (min inclusive, max exclusive). */
    @Unique
    private static boolean tcgshop$inside(List<ProtectedBoxes.Box> boxes, BlockPos p) {
        for (ProtectedBoxes.Box b : boxes) if (b.contains(p)) return true;
        return false;
    }
}
