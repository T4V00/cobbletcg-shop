package dev.tcgshop.mixin;

import dev.tcgshop.world.protect.ProtectedBoxes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.BreakDoorGoal;
import net.minecraft.world.entity.ai.goal.DoorInteractGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.9.0 (Phase 5): zombies breaking doors (BreakDoorGoal removes the door with Level#removeBlock, which
 * MobGriefProtectMixin's destroyBlock hook never sees) don't start or keep breaking a door inside a protected box.
 */
@Mixin(BreakDoorGoal.class)
public abstract class BreakDoorProtectMixin extends DoorInteractGoal {
    private BreakDoorProtectMixin(Mob mob) {
        super(mob);
    }

    @Inject(method = {"canUse", "canContinueToUse"}, at = @At("RETURN"), cancellable = true)
    private void tcgshop$protectDoors(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() || !(mob.level() instanceof ServerLevel sw)) return;
        if (ProtectedBoxes.protects(sw, doorPos)) cir.setReturnValue(false);
    }
}
