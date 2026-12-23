package dev.tcgshop.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * 2.0.0 (Phase 6): the Officer. Two jobs (visitors.Officers):
 * <ul>
 *   <li>village card shop reinforcements: a guard of that shop (shopId set), so theft.LcsGuards drives it exactly like the
 *       other guards (chases the thief, stands down after a lost Cobblemon battle, goes back to the station);</li>
 *   <li>your own shop's heist alarm or an event patrol (zone set, no shopId): it only ever targets the shop's thieves
 *       (armed or not), never a player, and leaves when its time is up.</li>
 * </ul>
 * Never saved (entity type noSave).
 */
public class OfficerEntity extends LcsGuardEntity {
    /** Heist / patrol mode: the player shop it protects (null = LCS reinforcement). */
    @Nullable public UUID zoneId;
    /** Ticks left in heist / patrol mode. */
    public int patrolTicks;

    public OfficerEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
    }

    /** Last segment = NpcSkins "guard" set (the uniform). */
    @Override public String roleKey() { return "tcgshop.role.officer.guard"; }

    public boolean patrolMode() { return zoneId != null; }

    /** In patrol mode only a shop thief may be the target: players (Wanted or not) are ignored, and a live thief is kept. */
    @Override
    public void setTarget(@Nullable LivingEntity target) {
        if (zoneId != null) {
            if (target instanceof Player) return;
            LivingEntity cur = getTarget();
            if (target == null && cur instanceof CustomerEntity c && c.isAlive() && !c.isRemoved()) return;
        }
        super.setTarget(target);
    }

    @Override
    public void tick() {
        super.tick();
        if (zoneId == null || !(level() instanceof ServerLevel w) || isRemoved()) return;
        if ((tickCount + getId()) % 10 == 0) dev.tcgshop.visitors.Officers.patrolThink(this, w);
        if (dev.tcgshop.entity.NpcAttention.talking(this)) return; // 2.4.0: does not leave mid-conversation
        if (--patrolTicks <= 0 && !(getTarget() instanceof CustomerEntity)) dev.tcgshop.visitors.Officers.dismiss(this, w);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (zoneId == null) return super.mobInteract(player, hand);
        if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp && random.nextInt(2) == 0)
            NpcLines.speak(this, Component.translatable("tcgshop.visitor.officer.talk." + random.nextInt(4)));
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag nbt) {
        super.addAdditionalSaveData(nbt);
        if (zoneId != null) nbt.putUUID("PatrolZone", zoneId);
        nbt.putInt("PatrolTicks", patrolTicks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag nbt) {
        super.readAdditionalSaveData(nbt);
        zoneId = nbt.hasUUID("PatrolZone") ? nbt.getUUID("PatrolZone") : null;
        patrolTicks = nbt.getInt("PatrolTicks");
    }
}
