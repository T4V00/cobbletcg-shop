package dev.tcgshop.entity;

import dev.tcgshop.world.tower.TowerConfig;
import dev.tcgshop.world.tower.Towers;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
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
 * 1.9.0 (Phase 5): a TCG Tower NPC. floor 0 = the lobby receptionist (rules and your progress); floors 1..5 = the
 * Floor Masters (right-click: a choice in chat between a TCG duel and, with Cobblemon, a Pokemon battle; see
 * {@link Towers}). Invulnerable, never moves, never saved (entity type noSave): Towers spawns them when a player comes
 * near the tower and they leave by themselves when nobody is within 96 blocks for TowerConfig.npcDespawnSeconds.
 */
public class TowerMasterEntity extends PathfinderMob implements TcgNpc {
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(TowerMasterEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FLOOR = SynchedEntityData.defineId(TowerMasterEntity.class, EntityDataSerializers.INT);
    private static final int CHECK_EVERY = 100;

    private String towerId = "";
    private int absentTicks;

    public TowerMasterEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
        setInvulnerable(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, 0.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, 0);
        builder.define(FLOOR, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 10f));
        goalSelector.addGoal(2, new RandomLookAroundGoal(this));
    }

    /** Called by Towers before adding it. */
    public void setup(String towerId, int floor, Component name, int skin) {
        this.towerId = towerId;
        entityData.set(FLOOR, floor);
        entityData.set(SKIN, skin);
        setCustomName(name);
        setCustomNameVisible(true);
        setPersistenceRequired();
    }

    public String towerId() { return towerId; }

    public int floor() { return entityData.get(FLOOR); }

    // 1.9.0: the receptionist wears the cashier look, Floor Masters the card expert's (NpcSkins keys on the last part)
    @Override public String roleKey() { return floor() == 0 ? "tcgshop.tower.role.cashier" : "tcgshop.tower.role.card_expert"; }
    @Override public String npcTitle() { return ""; }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return EMOTE_NONE; }
    @Override public boolean wantsAttention() { return floor() > 0; }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel w) || tickCount % CHECK_EVERY != 0) return;
        if (NpcAttention.talking(this)) { absentTicks = 0; return; } // 2.4.0: not mid-conversation
        if (towerId.isEmpty()) { discard(); return; } // summoned by hand
        // 1.9.0: leave when nobody is around (Towers respawns them on the next visit)
        // 1.9.0: measured from the tower's anchor, like the anchor handler that respawns them (an upper-floor master used
        // to measure from 40+ blocks higher, despawn and get respawned at once, over and over)
        double rx = getX(), ry = getY(), rz = getZ();
        dev.tcgshop.world.tower.TowerState.Tower t = dev.tcgshop.world.tower.TowerState.get(w).byId(towerId);
        if (t != null) { rx = t.anchor.getX() + 0.5; ry = t.anchor.getY() + 0.5; rz = t.anchor.getZ() + 0.5; }
        if (w.getNearestPlayer(rx, ry, rz, 96, e -> !e.isSpectator()) == null) {
            if ((absentTicks += CHECK_EVERY) >= TowerConfig.INSTANCE.npcDespawnSeconds * 20) discard();
        } else absentTicks = 0;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp) {
            if (sp.distanceToSqr(this) > 8 * 8) sp.displayClientMessage(Component.translatable("tcgshop.duelist.too_far").withStyle(ChatFormatting.GRAY), true);
            else Towers.interact(sp, this);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override public boolean removeWhenFarAway(double distanceSquared) { return false; }

    @Override public boolean isPushable() { return false; }

    @Override protected void pushEntities() {}
}
