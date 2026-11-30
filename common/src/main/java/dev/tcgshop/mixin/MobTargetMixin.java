package dev.tcgshop.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 1.2 (D9): a foreign mob that tries to target one of the mod's NPCs gets no target instead (dev.tcgshop.entity.NpcProtection).
 * Every target goal, revenge (HurtByTargetGoal) and other mods' AI end in Mob#setTarget.
 */
@Mixin(Mob.class)
public abstract class MobTargetMixin {
    @ModifyVariable(method = "setTarget", at = @At("HEAD"), argsOnly = true)
    private LivingEntity tcgshop$protectNpcs(LivingEntity target) {
        return dev.tcgshop.entity.NpcProtection.filterTarget((Mob) (Object) this, target);
    }
}
