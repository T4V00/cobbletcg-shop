package dev.tcgshop.mixin;

import dev.tcgshop.world.protect.ProtectedBoxes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * 1.5.0 (Phase 1, D9): pistons can't push or pull blocks into, out of, or across an active shop zone, nor break blocks
 * inside one. Hooked on PistonStructureResolver.resolve(), the single check PistonBaseBlock runs both before scheduling
 * an extension (checkIfExtend) and inside moveBlocks (extend and sticky retract): a refused move looks exactly like a
 * vanilla "too heavy / immovable" push, so the piston simply doesn't move the blocks. A piston inside a shop moving blocks
 * that all stay inside the same shop is allowed (owners' own redstone keeps working).
 * Server side only (the client has no zones); a refused sticky retraction is still broadcast to clients by vanilla, so
 * the touched positions are re-sent to them to undo the client's local pull.
 */
@Mixin(PistonStructureResolver.class)
public abstract class PistonProtectMixin {
    @Shadow @Final private Level level;
    @Shadow @Final private BlockPos pistonPos;
    @Shadow @Final private boolean extending;
    @Shadow @Final private Direction pushDirection;
    @Shadow @Final private Direction pistonDirection;
    @Shadow @Final private List<BlockPos> toPush;
    @Shadow @Final private List<BlockPos> toDestroy;

    @Inject(method = "resolve", at = @At("RETURN"), cancellable = true)
    private void tcgshop$protectShops(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() || !(level instanceof ServerLevel sw)) return;
        // 1.5.0: only zones within push range of the piston (12 blocks + head + destination) can be involved
        // 1.9.0: every protected box (player shops, village card shops, towers, gyms, prefab sites); "home" = same box id
        AABB reach = new AABB(pistonPos).inflate(PistonStructureResolver.MAX_PUSH_DEPTH + 3);
        List<ProtectedBoxes.Box> near = ProtectedBoxes.near(sw, reach);
        if (near.isEmpty()) return;
        ProtectedBoxes.Box home = tcgshop$zoneOf(near, pistonPos);
        boolean refuse = extending && !java.util.Objects.equals(tcgshop$zoneOf(near, pistonPos.relative(pistonDirection)), home);
        for (int i = 0; !refuse && i < toPush.size(); i++) {
            BlockPos p = toPush.get(i);
            refuse = !java.util.Objects.equals(tcgshop$zoneOf(near, p), home) || !java.util.Objects.equals(tcgshop$zoneOf(near, p.relative(pushDirection)), home);
        }
        for (int i = 0; !refuse && i < toDestroy.size(); i++) refuse = !java.util.Objects.equals(tcgshop$zoneOf(near, toDestroy.get(i)), home);
        if (!refuse) return;
        if (!extending) { // 1.5.0: vanilla already told the clients to retract: send them the real blocks back
            var chunks = sw.getChunkSource();
            for (BlockPos p : toPush) { chunks.blockChanged(p); chunks.blockChanged(p.relative(pushDirection)); }
            for (BlockPos p : toDestroy) chunks.blockChanged(p);
        }
        cir.setReturnValue(false);
    }

    /** The box holding this position (same id = same shop / structure), or null outside every box. */
    @Unique
    @Nullable
    private static ProtectedBoxes.Box tcgshop$zoneOf(List<ProtectedBoxes.Box> boxes, BlockPos p) {
        for (ProtectedBoxes.Box b : boxes) if (b.contains(p)) return b;
        return null;
    }
}
