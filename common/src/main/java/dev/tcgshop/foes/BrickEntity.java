package dev.tcgshop.foes;

import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/** 2.7.0: a brick thrown by a scalper. It only hurts what its thrower may attack. */
public class BrickEntity extends ThrowableItemProjectile {
    float damage = 3;

    public BrickEntity(EntityType<? extends BrickEntity> type, Level w) { super(type, w); }

    @Override protected Item getDefaultItem() { return Items.BRICK; }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (hit.getEntity() instanceof LivingEntity t && !(getOwner() instanceof FoeEntity f && !f.canAttack(t)))
            t.hurt(damageSources().mobProjectile(this, getOwner() instanceof LivingEntity l ? l : null), damage);
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (!(level() instanceof ServerLevel w)) return;
        w.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.BRICK)), getX(), getY(), getZ(), 8, 0.1, 0.1, 0.1, 0.05);
        playSound(SoundEvents.DECORATED_POT_HIT, 0.7f, 0.8f);
        discard();
    }
}
