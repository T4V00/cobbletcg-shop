package dev.tcgshop.entity;

import dev.tcgshop.cobblemon.MonTrades;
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
import net.minecraft.world.entity.Entity;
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
 * 2.0.0 (Phase 6): the Pokémon trader (mon_trader). Visits a player's shop for a while (MonTrades schedules it), never
 * saved (noSave), invulnerable, stands still. Right-click: MonTrades.open (fair cards for a party Pokémon). Leaves on its
 * own when MonTrades no longer lists it (checked every 5 s).
 */
public class MonTraderEntity extends PathfinderMob implements TcgNpc {
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(MonTraderEntity.class, EntityDataSerializers.INT);

    public MonTraderEntity(EntityType<? extends PathfinderMob> type, Level world) {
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
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(2, new RandomLookAroundGoal(this));
    }

    public void setup(int skin) {
        entityData.set(SKIN, skin);
        setCustomName(Component.translatable("entity.tcgshop.mon_trader").withStyle(ChatFormatting.AQUA));
        setCustomNameVisible(true);
    }

    /** Last segment = NpcSkins role ("trader" skin set). */
    @Override public String roleKey() { return "tcgshop.mon.role.trader"; }
    @Override public String npcTitle() { return ""; }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return EMOTE_NONE; }

    @Override
    public void tick() {
        super.tick();
        if (ClosingBell.tick(this)) return; // 2.1.1: rung out: walking away (no longer live in MonTrades)
        if (level() instanceof ServerLevel && tickCount % 100 == 37 && !MonTrades.isLive(getUUID()) && !NpcAttention.talking(this)) discard(); // 2.4.0: not mid-conversation
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp) MonTrades.open(sp, this);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override public boolean hurt(DamageSource source, float amount) { return false; }

    @Override public boolean removeWhenFarAway(double distanceSquared) { return false; }

    @Override public boolean isPushable() { return false; }

    @Override protected void doPush(Entity e) {}
}
