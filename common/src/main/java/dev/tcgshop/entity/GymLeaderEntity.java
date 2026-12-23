package dev.tcgshop.entity;

import dev.tcgshop.world.gym.Gyms;
import net.minecraft.ChatFormatting;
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
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * 1.9.0 (Phase 5b): a TCG Gym leader standing behind the arena's play table. Spawned and removed by the gym's anchor
 * handler (Gyms), never saved (noSave): it vanishes when its gym no longer lists it. Invulnerable, does not move.
 * Right-click: Gyms.onNpcUse (trainers first, then the best-of-3 offer, or the Champion of Champions with 15 badges).
 * {@link GymTrainerEntity} reuses everything with the trainer role.
 */
public class GymLeaderEntity extends PathfinderMob implements TcgNpc {
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(GymLeaderEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> TITLE = SynchedEntityData.defineId(GymLeaderEntity.class, EntityDataSerializers.STRING);

    private String gymId = "", type = "";
    private int index = -1;

    public GymLeaderEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
        setInvulnerable(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, 0.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, 0);
        builder.define(TITLE, "");
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 10f));
        goalSelector.addGoal(2, new RandomLookAroundGoal(this));
    }

    /** Called by Gyms before adding it: gym id, leader type, trainer index (-1 = the leader), name and skin. */
    public void setup(String gymId, String type, int index, String name, int skin) {
        this.gymId = gymId;
        this.type = type;
        this.index = index;
        setCustomName(Component.literal(name).withStyle(index < 0 ? ChatFormatting.GOLD : ChatFormatting.AQUA));
        setCustomNameVisible(true);
        entityData.set(SKIN, skin);
    }

    public String gymId() { return gymId; }

    public String gymType() { return type; }

    /** Trainer index (0..2), or -1 for the leader. */
    public int trainerIndex() { return index; }

    /** Last segment = NpcSkins role ("manager" set for leaders). */
    @Override public String roleKey() { return "tcgshop.tcg_gym.role.leader.manager"; }
    @Override public String npcTitle() { return entityData.get(TITLE); }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return EMOTE_NONE; }

    @Override
    public void tick() {
        super.tick();
        // 1.9.0: cheap self-check every 5 s; the gym handler owns the NPC (a stale one after a reload just leaves)
        if (level() instanceof ServerLevel && tickCount % 100 == 17 && !Gyms.isLiveNpc(gymId, getUUID()) && !NpcAttention.talking(this)) discard(); // 2.4.0: not mid-conversation
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp) Gyms.onNpcUse(sp, this);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override public boolean hurt(DamageSource source, float amount) { return false; }

    @Override public boolean removeWhenFarAway(double distanceSquared) { return false; }

    @Override public boolean isPushable() { return false; }

    @Override protected void doPush(net.minecraft.world.entity.Entity e) {}
}
