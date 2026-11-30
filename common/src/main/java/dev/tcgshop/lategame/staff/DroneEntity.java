package dev.tcgshop.lategame.staff;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 1.3 (C4b item 50) a delivery drone in flight, only the visible part of a trip (Drones keeps the real delivery in
 * StaffState): flies from one point to another in a given number of ticks, then disappears. It is never saved (after a
 * restart the trips go on in the save data), cannot be hit and ignores blocks. CARRY = a parcel hangs under it (outbound).
 */
public class DroneEntity extends Entity {
    private static final EntityDataAccessor<Boolean> CARRY = SynchedEntityData.defineId(DroneEntity.class, EntityDataSerializers.BOOLEAN);

    private Vec3 from = Vec3.ZERO, to = Vec3.ZERO;
    private int duration = 1, age;

    public DroneEntity(EntityType<? extends DroneEntity> type, Level world) {
        super(type, world);
        noPhysics = true;
        setNoGravity(true);
    }

    /** Spawns a drone flying from -> to in ticks (at least 10). */
    public static void launch(ServerLevel w, Vec3 from, Vec3 to, int ticks, boolean carry) {
        DroneEntity d = dev.tcgshop.entity.TcgEntities.DRONE.create(w);
        if (d == null) return;
        d.from = from;
        d.to = to;
        d.duration = Math.max(10, ticks);
        d.entityData.set(CARRY, carry);
        d.moveTo(from.x, from.y, from.z, yaw(from, to), 0);
        w.addFreshEntity(d);
    }

    private static float yaw(Vec3 a, Vec3 b) {
        return (float) (-Mth.atan2(b.x - a.x, b.z - a.z) * (180 / Math.PI));
    }

    public boolean carrying() {
        return entityData.get(CARRY);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(CARRY, true);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        age++;
        double t = Math.min(1, age / (double) duration);
        double e = t * t * (3 - 2 * t); // smooth start and stop
        Vec3 p = from.lerp(to, e).add(0, Math.sin(age * 0.25) * 0.08, 0);
        setYRot(yaw(from, to));
        setPos(p.x, p.y, p.z);
        if (age >= duration) discard();
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag nbt) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag nbt) {}
}
