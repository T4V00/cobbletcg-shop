package dev.tcgshop.lategame.park;

import dev.tcgshop.entity.NpcIdentity;
import dev.tcgshop.entity.NpcLines;
import dev.tcgshop.entity.TcgNpc;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C7) the park's people (spawned by ParkCrowd only while a player is near the park; never saved: entity type
 * with noSave, so they vanish with their chunk and are spawned again):
 * <ul>
 *   <li>{@link #TOURIST}: arrives at the entrance gate, walks to a few running rides (picked by popularity), waits in
 *       the queue, rides (hidden for the ride's cycle, then steps out at the exit with a happy line), may stop at a food
 *       stand or the souvenir shop, then leaves through the gate. They are the visible part of the visitors ParkSim
 *       counts (the money is computed for every visitor, seen or not).</li>
 *   <li>{@link #OPERATOR}: stands next to the booth of the ride it runs.</li>
 *   <li>{@link #MECHANIC}: waits by the gate and walks to a broken ride, working on it until it is repaired.</li>
 *   <li>{@link #MASCOT}: a costumed entertainer that wanders between the attractions.</li>
 * </ul>
 * They cannot be hurt (except by creative players / /kill), stay in the park and talk when right-clicked.
 * Generated skins: tourist_*, park_operator_*, park_mechanic_*, park_mascot_* (tools/gen_npc_skins.py).
 */
public class ParkNpcEntity extends PathfinderMob implements TcgNpc {
    public static final int TOURIST = 0, OPERATOR = 1, MECHANIC = 2, MASCOT = 3;
    private static final String[] ROLE_KEYS = {"tcgshop.role.tourist", "tcgshop.role.park_operator", "tcgshop.role.park_mechanic", "tcgshop.role.park_mascot"};
    private static final EntityDataAccessor<Integer> ROLE = SynchedEntityData.defineId(ParkNpcEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(ParkNpcEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> EMOTE = SynchedEntityData.defineId(ParkNpcEntity.class, EntityDataSerializers.INT);
    /** Lines per category (tcgshop.park.say.<cat>.<n>). */
    public static final int LINES = 6;

    /** One stop of a tourist's visit. */
    record Stop(BlockPos pos, @Nullable BlockPos exit, int structId, int rideTicks, boolean stand, boolean leave) {}

    @Nullable UUID owner;
    int structId = -1;
    BlockPos home = BlockPos.ZERO;
    final Deque<Stop> plan = new ArrayDeque<>();
    private int stopTicks, waitTicks, rideTicks, talkCooldown, life;
    private boolean riding;
    @Nullable private BlockPos workTarget;

    public ParkNpcEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, 0.28).add(Attributes.FOLLOW_RANGE, 96.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ROLE, TOURIST);
        builder.define(SKIN, 0);
        builder.define(EMOTE, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 6f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    public int role() { return entityData.get(ROLE); }

    @Nullable public UUID owner() { return owner; }

    @Override public String roleKey() { return ROLE_KEYS[Math.max(0, Math.min(3, role()))]; }
    @Override public String npcTitle() { return ""; }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return entityData.get(EMOTE); }

    static ParkNpcEntity create(ServerLevel w, UUID owner, int role, BlockPos at) {
        ParkNpcEntity e = new ParkNpcEntity(dev.tcgshop.entity.TcgEntities.PARK_NPC, w);
        e.owner = owner;
        e.entityData.set(ROLE, role);
        e.entityData.set(SKIN, NpcIdentity.randomSkin(w.random));
        e.home = at.immutable();
        if (role != TOURIST) {
            e.setCustomName(Component.literal(NpcIdentity.randomName(w.random)));
            e.setCustomNameVisible(true);
        }
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, w.random.nextFloat() * 360, 0);
        return e;
    }

    // ------------------------------------------------------------------ behaviour

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide || tickCount % 10 != 0) return;
        ServerLevel w = (ServerLevel) level();
        if (!riding && dev.tcgshop.entity.NpcAttention.talking(this)) return; // 2.4.0: someone is talking to it: the visit does not run out
        life += 10;
        if (owner == null || !ParkCrowd.active(owner, w.getGameTime())) { discard(); return; }
        if (talkCooldown > 0) talkCooldown -= 10;
        switch (role()) {
            case TOURIST -> touristTick(w);
            case OPERATOR -> stay(home, 1.2);
            case MECHANIC -> mechanicTick(w);
            default -> wander(w, 0.6);
        }
    }

    private void touristTick(ServerLevel w) {
        if (life > 20 * 60 * 6) { discard(); return; } // nobody stays longer than six minutes
        if (riding) {
            rideTicks -= 10;
            if (rideTicks > 0) return;
            riding = false;
            setInvisible(false);
            Stop s = plan.peekFirst();
            BlockPos out = s != null && s.exit() != null ? s.exit() : blockPosition();
            BlockPos ground = ParkCrowd.ground(w, out);
            if (ground != null) teleportTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
            plan.pollFirst();
            entityData.set(EMOTE, EMOTE_LOVE);
            waitTicks = 40;
            if (random.nextInt(3) == 0) NpcLines.speak(this, Component.translatable("tcgshop.park.say.ride." + random.nextInt(LINES)));
            return;
        }
        if (waitTicks > 0) {
            waitTicks -= 10;
            if (waitTicks <= 0) entityData.set(EMOTE, EMOTE_NONE);
            return;
        }
        Stop s = plan.peekFirst();
        if (s == null) { discard(); return; }
        stopTicks += 10;
        double dist = distanceToSqr(s.pos().getCenter());
        if (dist < 2.5 * 2.5) {
            getNavigation().stop();
            if (s.leave()) { discard(); return; }
            if (s.stand()) {
                plan.pollFirst();
                stopTicks = 0;
                swing(InteractionHand.MAIN_HAND);
                entityData.set(EMOTE, EMOTE_MONEY);
                waitTicks = 60;
                return;
            }
            // queue a moment, then ride (hidden for the ride's cycle)
            if (stopTicks < 60) return;
            ParkData p = ThemePark.park(w.getServer(), owner);
            ParkData.Struct st = p.byId(s.structId());
            if (st == null || !st.running()) {
                plan.pollFirst();
                stopTicks = 0;
                entityData.set(EMOTE, EMOTE_ANGRY);
                waitTicks = 40;
                if (random.nextInt(2) == 0) NpcLines.speak(this, Component.translatable("tcgshop.park.say.closed." + random.nextInt(LINES)));
                return;
            }
            riding = true;
            rideTicks = s.rideTicks();
            stopTicks = 0;
            setInvisible(true);
            return;
        }
        if (stopTicks > 20 * 60) { // could not get there in a minute: skip the stop
            plan.pollFirst();
            stopTicks = 0;
            return;
        }
        if (getNavigation().isDone() || tickCount % 60 == 0) getNavigation().moveTo(s.pos().getX() + 0.5, s.pos().getY(), s.pos().getZ() + 0.5, 0.75);
    }

    private void mechanicTick(ServerLevel w) {
        if (tickCount % 100 == 0) workTarget = ParkCrowd.brokenRide(w, owner);
        if (workTarget != null) {
            if (distanceToSqr(workTarget.getCenter()) < 3 * 3) {
                getNavigation().stop();
                getLookControl().setLookAt(workTarget.getX() + 0.5, workTarget.getY() + 1, workTarget.getZ() + 0.5);
                if (tickCount % 20 == 0) swing(InteractionHand.MAIN_HAND);
                entityData.set(EMOTE, EMOTE_THINK);
            } else if (getNavigation().isDone() || tickCount % 60 == 0) {
                getNavigation().moveTo(workTarget.getX() + 0.5, workTarget.getY(), workTarget.getZ() + 0.5, 0.9);
            }
            return;
        }
        entityData.set(EMOTE, EMOTE_NONE);
        stay(home, 3);
    }

    private void stay(BlockPos p, double radius) {
        if (distanceToSqr(p.getCenter()) > radius * radius) {
            if (distanceToSqr(p.getCenter()) > 48 * 48) teleportTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
            else if (getNavigation().isDone() || tickCount % 60 == 0) getNavigation().moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0.7);
        }
    }

    private void wander(ServerLevel w, double speed) {
        if (getNavigation().isDone() && random.nextInt(8) == 0) {
            BlockPos t = ParkCrowd.wanderSpot(w, owner, random);
            if (t != null) getNavigation().moveTo(t.getX() + 0.5, t.getY(), t.getZ() + 0.5, speed);
            entityData.set(EMOTE, random.nextInt(3) == 0 ? EMOTE_LOVE : EMOTE_NONE);
        }
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer && hand == InteractionHand.MAIN_HAND && talkCooldown <= 0 && !riding) {
            talkCooldown = 60;
            String cat = switch (role()) {
                case OPERATOR -> "operator";
                case MECHANIC -> "mechanic";
                case MASCOT -> "mascot";
                default -> "tourist";
            };
            NpcLines.speak(this, Component.translatable("tcgshop.park.say." + cat + "." + random.nextInt(LINES)));
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return source.isCreativePlayer() || source.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL) ? super.hurt(source, amount) : false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceSquared) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return !riding;
    }

    @Override
    public boolean isPickable() {
        return !riding && super.isPickable();
    }
}
