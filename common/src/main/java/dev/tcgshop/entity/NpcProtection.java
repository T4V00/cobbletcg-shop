package dev.tcgshop.entity;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import org.jetbrains.annotations.Nullable;

/**
 * 1.2 (D9): hostile mobs never attack the mod's NPCs. Every tcgshop NPC (customers, staff, collectors, traders,
 * Wholesaler, Furniture Seller, Mayor, Engineer, scalpers, duelists, beggar, event actors...) implements {@link TcgNpc}.
 * A mob that is not one of the mod's own NPCs and not a player's pet may neither pick one as its target nor hurt it:
 *  · {@code Mob#setTarget} (mixin MobTargetMixin) turns such a target into "no target": covers every goal, revenge
 *    (HurtByTargetGoal) and other mods' AI, which all end in setTarget;
 *  · {@code LivingEntity#canAttack} (mixin LivingEntityNpcMixin) answers false, so TargetingConditions (nearest-target
 *    goals, brain sensors of piglins / hoglins / modded mobs) never even pick one;
 *  · {@code LivingEntity#hurt} (same mixin) drops damage whose causing entity is such a mob (stray arrows, explosions).
 * The mod's own NPCs keep fighting each other where the game wants it (guards vs thieves, scalper brawls, collectors
 * chasing thieves), and players and their tamed pets are not restricted.
 * Before 1.2 every vanilla monster was given a NearestAttackableTargetGoal for Scalpers (TcgEntities), and a Scalper or a
 * guard hitting a mob made it retaliate against them (HurtByTargetGoal), which then spread to any NPC near the fight.
 */
public final class NpcProtection {
    private NpcProtection() {}

    /** Config switch (EconomyConfig.npcsIgnoredByMobs). */
    public static boolean enabled = true;

    /** Is this entity one of the mod's NPCs? */
    public static boolean isNpc(@Nullable Entity e) {
        return e instanceof TcgNpc;
    }

    /** May this attacker not target / hurt this target? (a foreign, non-pet mob against a tcgshop NPC) */
    public static boolean refuses(@Nullable Entity attacker, @Nullable Entity target) {
        if (!enabled || !isNpc(target) || !(attacker instanceof Mob) || isNpc(attacker)) return false;
        return !(attacker instanceof OwnableEntity o && o.getOwnerUUID() != null); // a player's pet follows its owner's orders
    }

    /** setTarget filter: the target to really set (null when refused). */
    @Nullable
    public static LivingEntity filterTarget(Mob self, @Nullable LivingEntity target) {
        return refuses(self, target) ? null : target;
    }

    /** hurt filter: true = this damage to target must be ignored. */
    public static boolean blocksDamage(LivingEntity target, DamageSource source) {
        if (!isNpc(target)) return false;
        Entity cause = source.getEntity();
        Entity direct = source.getDirectEntity();
        return refuses(cause, target) || (cause == null && refuses(direct, target));
    }
}
