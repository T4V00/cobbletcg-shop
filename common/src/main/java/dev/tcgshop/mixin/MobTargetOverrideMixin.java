package dev.tcgshop.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 1.2 (D9): vanilla mobs that override Mob#setTarget and react before calling super (EnderMan: scream, CREEPY state and
 * speed boost; ZombifiedPiglin: anger sound) would still do that with one of the mod's NPCs as the target, because
 * MobTargetMixin only filters the base method. The same filter runs here, at the head of their overrides.
 * (Creeper and Fox also override it but do nothing target-specific before super.) Modded mobs whose override never calls
 * super are still covered by LivingEntity#canAttack / #hurt (LivingEntityNpcMixin).
 */
@Mixin({EnderMan.class, ZombifiedPiglin.class})
public abstract class MobTargetOverrideMixin {
    @ModifyVariable(method = "setTarget", at = @At("HEAD"), argsOnly = true)
    private LivingEntity tcgshop$protectNpcsOverride(LivingEntity target) {
        return dev.tcgshop.entity.NpcProtection.filterTarget((Mob) (Object) this, target);
    }
}
