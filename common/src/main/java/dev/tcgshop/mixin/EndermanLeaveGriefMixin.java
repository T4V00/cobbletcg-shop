package dev.tcgshop.mixin;

import dev.tcgshop.world.protect.ProtectedBoxes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.EnderMan;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.9.0 (Phase 5): endermen never take or leave blocks next to a protected box. Both goals pick their block within
 * 2 blocks (take: x/z +-2, y 0..2; leave: x/z +-1, y 0..1) and act in the same tick canUse() turns true, so canUse()
 * answers false when the enderman's box grown by 3 touches a protected box. canUse() is only true on a random 1-in-20
 * roll, so the lookup is rare. One mixin per goal (EndermanGriefMixin is the twin): the shadowed "enderman"
 * field has a different intermediary name in each inner class, so a shared multi-target mixin cannot remap it.
 */
@Mixin(targets = "net.minecraft.world.entity.monster.EnderMan$EndermanLeaveBlockGoal")
public abstract class EndermanLeaveGriefMixin {
    @Shadow @Final private EnderMan enderman;

    @Inject(method = "canUse", at = @At("RETURN"), cancellable = true)
    private void tcgshop$protectBoxes(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() || !(enderman.level() instanceof ServerLevel sw)) return;
        if (ProtectedBoxes.intersects(sw, enderman.getBoundingBox().inflate(3))) cir.setReturnValue(false);
    }
}
