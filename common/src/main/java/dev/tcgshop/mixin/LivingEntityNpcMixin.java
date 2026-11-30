package dev.tcgshop.mixin;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 1.2 (D9): foreign mobs can't pick the mod's NPCs as attack targets (LivingEntity#canAttack, used by TargetingConditions
 * and brain sensors) and their damage to them is ignored (LivingEntity#hurt: stray arrows, explosions, melee).
 * See dev.tcgshop.entity.NpcProtection.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityNpcMixin {
    @Inject(method = "canAttack(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private void tcgshop$npcNotAttackable(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
        if (dev.tcgshop.entity.NpcProtection.refuses((LivingEntity) (Object) this, target)) cir.setReturnValue(false);
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void tcgshop$npcNoMobDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (dev.tcgshop.entity.NpcProtection.blocksDamage((LivingEntity) (Object) this, source)) cir.setReturnValue(false);
    }
}
