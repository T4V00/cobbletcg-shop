package dev.tcgshop.world.anchor;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0 (Phase 5): what a structure anchor of one kind does every 40 ticks (StructureAnchors.register). Handlers do the
 * hydration (idempotent), spawn and despawn their NPCs and register their protected boxes.
 */
@FunctionalInterface
public interface AnchorHandler {
    /**
     * @param nearest the nearest non-spectator player within 96 blocks of the anchor, or null
     * @param distSq  that player's squared distance (Double.MAX_VALUE when null)
     */
    void tick(ServerLevel level, BlockPos anchor, StructureAnchorBlockEntity be, @Nullable ServerPlayer nearest, double distSq);
}
