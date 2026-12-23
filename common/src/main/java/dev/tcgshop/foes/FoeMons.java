package dev.tcgshop.foes;

import dev.tcgshop.compat.CobblemonActors;
import dev.tcgshop.compat.TempPokemon;
import dev.tcgshop.compat.TrainerBattle;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * 2.7.0: the Pokemon a {@link FoeEntity} sends at you. They are temporary wild Pokemon that cannot be caught; the foe
 * drives them: they chase its target, hit it up close, and now and then use a move from a distance, with the effect of
 * their style (fire, poison, shock, ice, dark, drain). You can fight them by hand or start a normal Pokemon battle with
 * them, and they stop attacking while they are in one. When their trainer falls they are called back.
 */
final class FoeMons {
    private static final class Mon {
        final Mob body;
        final String style;
        int bite = 20, move;

        Mon(Mob body, String style, int move) {
            this.body = body;
            this.style = style;
            this.move = move;
        }
    }

    private final FoeEntity foe;
    private final List<Mon> out = new ArrayList<>();
    private int left = -1, next = 20;

    FoeMons(FoeEntity foe) { this.foe = foe; }

    int alive() { return out.size(); }

    boolean owns(Entity e) {
        for (Mon m : out) if (m.body == e) return true;
        return false;
    }

    void tick(ServerLevel w, LivingEntity target) {
        out.removeIf(m -> {
            if (m.body.isAlive() && !m.body.isRemoved()) return false;
            TempPokemon.release(m.body);
            return true;
        });
        if (left < 0) left = FoeConfig.INSTANCE.pokemon && CobblemonActors.available() ? foe.kind().pokemon : 0;
        if (target == null) return;
        if (left > 0 && --next <= 0 && out.isEmpty() && foe.distanceToSqr(target) < 20 * 20) {
            left--;
            next = 100;
            send(w, target);
        }
        for (Mon m : out) drive(w, m, target);
    }

    private void send(ServerLevel w, LivingEntity target) {
        String[] pick = foe.kind().mons.get(foe.getRandom().nextInt(foe.kind().mons.size())).split("/");
        int level = target instanceof ServerPlayer p ? Math.max(8, TrainerBattle.bestPartyLevel(p) - 2) : 25;
        Entity e = CobblemonActors.create(w, pick[0], Math.min(100, level));
        if (!(e instanceof Mob mob)) return;
        Vec3 dir = target.position().subtract(foe.position()).multiply(1, 0, 1);
        Vec3 at = foe.position().add(dir.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : dir.normalize().scale(1.6));
        if (!w.noCollision(mob.getType().getDimensions().makeBoundingBox(at))) at = foe.position();
        mob.moveTo(at.x, at.y, at.z, foe.getYRot(), 0);
        mob.addTag("tcgshop_foe_mon");
        TempPokemon.mark(mob);
        CobblemonActors.noSpawnCap(mob);
        if (!w.addFreshEntity(mob)) {
            TempPokemon.release(mob);
            return;
        }
        foe.swing(net.minecraft.world.InteractionHand.OFF_HAND);
        foe.shout("send", mob.getDisplayName());
        w.sendParticles(ParticleTypes.FLASH, at.x, at.y + 0.6, at.z, 1, 0, 0, 0, 0);
        w.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 0.6, at.z, 24, 0.4, 0.4, 0.4, 0.1);
        w.playSound(null, mob.blockPosition(), SoundEvents.ENDER_PEARL_THROW, SoundSource.HOSTILE, 0.8f, 1.2f);
        CobblemonActors.cry(mob);
        out.add(new Mon(mob, pick.length > 1 ? pick[1] : "hit", 50 + foe.getRandom().nextInt(40)));
    }

    private void drive(ServerLevel w, Mon m, LivingEntity target) {
        if (!target.isAlive() || CobblemonActors.isBattling(m.body) || target instanceof ServerPlayer p && !Foes.mayAttack(p)) return;
        double d = m.body.distanceTo(target), reach = 1.4 + m.body.getBbWidth() / 2 + target.getBbWidth() / 2;
        if (d > 40) { // left behind: back to its trainer
            m.body.teleportTo(foe.getX(), foe.getY(), foe.getZ());
            return;
        }
        m.body.getLookControl().setLookAt(target, 30, 30);
        if (d > reach) {
            if (foe.tickCount % 5 == 0) m.body.getNavigation().moveTo(target, 1.35);
            if (m.body.getNavigation().isDone() && m.body.onGround()) { // some species have lazy brains: a hop towards the target
                Vec3 v = target.position().subtract(m.body.position()).multiply(1, 0, 1).normalize().scale(0.32);
                m.body.setDeltaMovement(v.x, m.body.horizontalCollision ? 0.42 : 0.12, v.z);
                m.body.hasImpulse = true;
            }
        }
        if (--m.bite <= 0 && d <= reach && m.body.hasLineOfSight(target)) {
            m.bite = 26 + foe.getRandom().nextInt(10);
            hit(w, m, target, 3f);
        } else if (--m.move <= 0 && d > 3 && d < 14 && m.body.hasLineOfSight(target)) {
            m.move = 80 + foe.getRandom().nextInt(50);
            Vec3 a = m.body.getEyePosition(), b = target.getEyePosition().subtract(0, 0.4, 0);
            for (int i = 0, n = Mth.ceil(d * 3); i <= n; i++) {
                Vec3 q = a.lerp(b, i / (double) n);
                w.sendParticles(particle(m.style), q.x, q.y, q.z, 1, 0.04, 0.04, 0.04, 0);
            }
            CobblemonActors.cry(m.body);
            hit(w, m, target, 2f);
        }
    }

    private static ParticleOptions particle(String style) {
        return switch (style) {
            case "fire" -> ParticleTypes.FLAME;
            case "poison" -> ParticleTypes.ITEM_SLIME;
            case "shock" -> ParticleTypes.ELECTRIC_SPARK;
            case "ice" -> ParticleTypes.SNOWFLAKE;
            case "dark" -> ParticleTypes.SQUID_INK;
            case "drain" -> ParticleTypes.DAMAGE_INDICATOR;
            default -> ParticleTypes.CRIT;
        };
    }

    /** The damage counts as the trainer's: whoever dies of it was killed by that foe. */
    private void hit(ServerLevel w, Mon m, LivingEntity t, float base) {
        float dmg = (float) (base * FoeConfig.INSTANCE.pokemonDamageMultiplier);
        if (dmg <= 0 || !t.hurt(w.damageSources().mobAttack(foe), dmg)) return;
        w.sendParticles(particle(m.style), t.getX(), t.getY() + 1, t.getZ(), 10, 0.3, 0.4, 0.3, 0.05);
        switch (m.style) {
            case "fire" -> t.igniteForSeconds(3);
            case "poison" -> t.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0), foe);
            case "shock" -> t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1), foe);
            case "ice" -> t.setTicksFrozen(Math.min(t.getTicksRequiredToFreeze() + 60, t.getTicksFrozen() + 120));
            case "dark" -> t.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0), foe);
            case "drain" -> m.body.heal(2);
            default -> t.knockback(0.5, m.body.getX() - t.getX(), m.body.getZ() - t.getZ());
        }
    }

    void recall() {
        for (Mon m : out) {
            if (m.body.level() instanceof ServerLevel w && !m.body.isRemoved()) {
                BlockPos b = m.body.blockPosition();
                w.sendParticles(ParticleTypes.ELECTRIC_SPARK, m.body.getX(), m.body.getY() + 0.5, m.body.getZ(), 20, 0.3, 0.4, 0.3, 0.1);
                w.playSound(null, b, SoundEvents.ENDER_EYE_DEATH, SoundSource.HOSTILE, 0.7f, 1.3f);
                if (!CobblemonActors.isBattling(m.body)) m.body.discard();
                else m.body.kill();
            }
            TempPokemon.release(m.body);
        }
        out.clear();
        left = 0;
    }
}
