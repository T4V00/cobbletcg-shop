package dev.tcgshop.entity;

import dev.tcgshop.delivery.Deliveries;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 2.4.0: a Wholesaler's courier with one phone order (delivery.Deliveries, which moves it with {@link #drive}). It walks to
 * the buyer, says one line and leaves. It carries nothing itself, is never saved, cannot be hurt, pushed, led or ridden
 * away, sells nothing and is no customer. /kill simply removes it (the order sends another one).
 */
public class CourierEntity extends PathfinderMob implements TcgNpc {
    private static final EntityDataAccessor<String> TITLE = SynchedEntityData.defineId(CourierEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(CourierEntity.class, EntityDataSerializers.INT);
    /** Hands over within this many blocks (sideways / up and down: the buyer may be flying or up a ladder). */
    private static final double REACH = 3.0, REACH_Y = 6.0;
    private static final int LEAVE_TICKS = 70;

    @Nullable private UUID buyer;
    private int leaving = -1, stuck, orphan;
    private Vec3 last = Vec3.ZERO;

    public CourierEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
        setPersistenceRequired();
        if (getNavigation() instanceof GroundPathNavigation g) {
            g.setCanOpenDoors(true);
            g.setCanPassDoors(true);
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 30.0).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FOLLOW_RANGE, 48)
                .add(Attributes.STEP_HEIGHT, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(TITLE, "");
        builder.define(SKIN, 1);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new net.minecraft.world.entity.ai.goal.OpenDoorGoal(this, true));
    }

    /** Who it is for, with a name and a look none of the other couriers has. */
    public void prepare(UUID buyer, Set<String> takenNames) {
        this.buyer = buyer;
        NpcIdentity.Rolled id = NpcIdentity.roll(random);
        for (int i = 0; i < 12 && takenNames.contains(id.name()); i++) id = NpcIdentity.roll(random);
        setCustomName(Component.literal(id.name()));
        setCustomNameVisible(true);
        entityData.set(SKIN, id.skin());
        entityData.set(TITLE, NpcIdentity.randomTitle(random, 0.3f));
    }

    @Nullable public UUID buyer() { return buyer; }
    @Override public String roleKey() { return "tcgshop.role.wholesaler"; }
    @Override public String npcTitle() { return entityData.get(TITLE); }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return EMOTE_NONE; }
    @Override public boolean holdsForTalk() { return false; }

    /** Called every 10 ticks while the order is on its way. true = close enough to hand it over now. */
    public boolean drive(ServerPlayer p, boolean busy) {
        orphan = 0;
        double dx = getX() - p.getX(), dz = getZ() - p.getZ(), flat = Math.sqrt(dx * dx + dz * dz), dy = Math.abs(getY() - p.getY());
        boolean close = flat <= REACH && dy <= REACH_Y;
        getLookControl().setLookAt(p, 30f, 30f);
        if (close) {
            getNavigation().stop();
            stuck = 0;
            return !busy;
        }
        if (busy && flat <= 5 && dy <= 2) { // waits a few steps away
            getNavigation().stop();
            return false;
        }
        stuck = position().distanceToSqr(last) < 0.25 ? stuck + 1 : 0;
        last = position();
        if (flat > 28 || dy > 12 || stuck >= 6) {
            stuck = 0;
            BlockPos at = Deliveries.spot((ServerLevel) level(), p.blockPosition(), 2, 6);
            if (at == null) at = Deliveries.spot((ServerLevel) level(), p.blockPosition(), 0, 2);
            if (at != null) {
                puff();
                teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
                puff();
            }
        }
        getNavigation().moveTo(p, 1.15);
        return false;
    }

    /** Job done: a few steps away and gone. */
    public void leave() {
        leaving = LEAVE_TICKS;
        Vec3 away = buyer != null && level().getPlayerByUUID(buyer) instanceof ServerPlayer p ? DefaultRandomPos.getPosAway(this, 14, 5, p.position()) : null;
        if (away != null) getNavigation().moveTo(away.x, away.y, away.z, 1.2);
    }

    /** Gone at once (called off). */
    public void vanish() {
        if (isRemoved()) return;
        puff();
        discard();
    }

    private void puff() {
        if (level() instanceof ServerLevel w) {
            w.sendParticles(ParticleTypes.POOF, getX(), getY() + 1, getZ(), 12, 0.3, 0.6, 0.3, 0.02);
            w.playSound(null, blockPosition(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.NEUTRAL, 0.3f, 1.4f);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (leaving > 0 && --leaving == 0) vanish();
        else if (leaving < 0 && ++orphan > 200) vanish(); // nobody moves it: its order is gone (or it was summoned)
    }

    // ---- nothing can be done to it

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    /** /kill and the void: removed, without a death (no drops, no lost shop reputation). */
    @Override
    public void kill() {
        discard();
    }

    @Override
    protected void onBelowWorld() {
        discard();
    }

    @Override public boolean isPushable() { return false; }
    @Override protected void doPush(Entity entity) {}
    @Override public void push(double x, double y, double z) {}
    @Override public boolean isPushedByFluid() { return false; }
    @Override public boolean canBeLeashed() { return false; }
    @Override public boolean canUsePortal(boolean allowPassengers) { return false; }
    @Override public boolean startRiding(Entity vehicle, boolean force) { return false; }
    @Override public boolean removeWhenFarAway(double distanceSquared) { return false; }
    @Override public boolean canBeAffected(net.minecraft.world.effect.MobEffectInstance effect) { return false; }
    @Override public boolean ignoreExplosion(net.minecraft.world.level.Explosion explosion) { return true; }
}
