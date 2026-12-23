package dev.tcgshop.entity;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 1.9.0: an NPC that hunts a thief with {@link CollectorHunt.HuntGoal} (walk and hit, dig, bridge, pillar, elytra flight).
 * The robbed Wandering Collector ({@link TraderEntity}) and the Local Card Shop guards ({@link LcsGuardEntity}) implement it.
 * The hunter decides whom it hunts (its target); the goal only chases. Block edits are recorded in {@link #huntEdits()}
 * and put back by {@link CollectorHunt#restore} (or by the owner of the list, see LcsGuards).
 */
public interface Hunter {
    /** The mob itself. */
    PathfinderMob hunterMob();

    /** Whom it chases right now (null = nobody). */
    @Nullable LivingEntity huntTarget();

    /** Is the hunt on (the goal runs only while this is true and there is a target)? */
    boolean isHunting();

    /** Ticks it stands still (just arrived after following a teleport). */
    int stunTicks();

    void setStunTicks(int t);

    boolean isHuntFlying();

    /** Starts / ends the elytra flight (the mob's travel() steers it while flying). */
    void setHuntFlying(boolean f);

    /** Blocks it broke or placed (put back later). */
    List<CollectorHunt.Edit> huntEdits();

    /** Most block edits it may make in one hunt (0 = none). */
    int maxHuntEdits();

    /** 1.9.0: edits made so far in this hunt (restores do not reset it). */
    int huntEditsMade();

    void setHuntEditsMade(int n);

    /** May it put on an elytra to follow a flying target (NpcConfig.collectorElytra must allow it too)? */
    default boolean mayUseElytra() { return true; }

    /** Speed multiplier of its walking chase (on top of its speed attribute and effects). */
    default double huntSpeed() { return CollectorTheft.CHASE_SPEED; }
}
