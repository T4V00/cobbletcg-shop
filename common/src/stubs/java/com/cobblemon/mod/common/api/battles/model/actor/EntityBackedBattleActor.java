// Compile-only outline of the Cobblemon 1.8 class (never packaged): just what compat/TrainerActor needs.
package com.cobblemon.mod.common.api.battles.model.actor;

public interface EntityBackedBattleActor<T extends net.minecraft.world.entity.LivingEntity> {
    T getEntity();

    net.minecraft.world.phys.Vec3 getInitialPos();
}
