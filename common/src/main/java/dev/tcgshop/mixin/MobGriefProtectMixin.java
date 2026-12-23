package dev.tcgshop.mixin;

import dev.tcgshop.world.protect.ProtectedBoxes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.9.0 (Phase 5): mobs (withers, ravagers, silverfish, modded diggers...) can't destroy blocks inside a protected box
 * (ProtectedBoxes: player shops, village card shops, TCG Towers and Gyms, prefab sites). Level#destroyBlock with a
 * non-player entity is cancelled (returns false, the block stays). Players and entity-less breaks are untouched; the
 * cost is one box lookup per mob-destroyed block. Server side only.
 */
@Mixin(Level.class)
public abstract class MobGriefProtectMixin {
    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z", at = @At("HEAD"), cancellable = true)
    private void tcgshop$protectBoxes(BlockPos pos, boolean drop, Entity entity, int recursionLeft, CallbackInfoReturnable<Boolean> cir) {
        if (entity == null || entity instanceof Player || !((Object) this instanceof ServerLevel sw)) return;
        if (ProtectedBoxes.protects(sw, pos)) cir.setReturnValue(false);
    }
}
