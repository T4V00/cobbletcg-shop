package dev.tcgshop.entity;

import dev.tcgshop.compat.TrainerBattle;
import dev.tcgshop.story.StoryFoes;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** 2.6.0: somebody of the story who wants a Pokemon battle ({@link StoryFoes}). Never saved, cannot be hurt. */
public class StoryFoeEntity extends PathfinderMob implements TcgNpc {
    private static final EntityDataAccessor<String> WHO = SynchedEntityData.defineId(StoryFoeEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> BUSY = SynchedEntityData.defineId(StoryFoeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final int MALE = 2 << 12;

    @Nullable private UUID owner;
    private int absent, leaving = -1, idleBusy;

    public StoryFoeEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
        setInvulnerable(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, 0.25).add(Attributes.FOLLOW_RANGE, 48).add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    public void setup(String who, @Nullable UUID owner) {
        this.owner = owner;
        entityData.set(WHO, who);
        setPersistenceRequired();
        setCustomName(who.equals(StoryFoes.GUARD) ? Component.translatable("tcgshop.story.foe.guard.name") : Component.literal(who.equals(StoryFoes.DON) ? "Don Cobbledome" : "Proton"));
        setCustomNameVisible(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(WHO, StoryFoes.GUARD);
        b.define(BUSY, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 16f));
    }

    public String who() { return entityData.get(WHO); }

    public @Nullable UUID owner() { return owner; }

    public boolean busy() { return entityData.get(BUSY) || leaving >= 0; }

    public void setBusy(boolean b) { entityData.set(BUSY, b); }

    public void leave() { leaveIn(60); }

    public void leaveIn(int ticks) { leaving = ticks; }

    @Override
    public String roleKey() {
        return "tcgshop.role.foe." + who() + switch (who()) {
            case StoryFoes.DON -> ".manager";
            case StoryFoes.PROTON -> ".black_market";
            default -> ".guard";
        };
    }

    @Override public String npcTitle() { return ""; }
    @Override public int npcSkin() { return MALE | (who().equals(StoryFoes.DON) ? 1 : who().equals(StoryFoes.PROTON) ? 3 : 5); }
    @Override public int emote() { return EMOTE_NONE; }
    @Override public boolean wantsAttention() { return !busy(); }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel w)) return;
        if (leaving >= 0) {
            if (leaving-- == 0) {
                w.sendParticles(ParticleTypes.POOF, getX(), getY() + 1, getZ(), 12, 0.3, 0.6, 0.3, 0.02);
                discard();
            }
            return;
        }
        if (entityData.get(BUSY)) { // the end of a battle always comes through TrainerBattle; this only covers a lost one
            idleBusy = w.players().stream().anyMatch(p -> TrainerBattle.active(p.getUUID()) && distanceToSqr(p) < 64 * 64) ? 0 : idleBusy + 1;
            if (idleBusy > 200) { idleBusy = 0; setBusy(false); }
            return;
        }
        Player near = null;
        for (Player p : w.players()) if (StoryFoes.near(this, p) && (near == null || distanceToSqr(p) < distanceToSqr(near))) near = p;
        if (near == null) {
            if (++absent > 600) discard();
            return;
        }
        absent = 0;
        if (who().equals(StoryFoes.GUARD)) return;
        if (distanceToSqr(near) > 5 * 5) {
            if (tickCount % 10 == 0) getNavigation().moveTo(near, 1.1);
        } else getNavigation().stop();
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp) StoryFoes.interact(sp, this);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override public boolean removeWhenFarAway(double d) { return false; }

    @Override public boolean isPushable() { return false; }

    @Override protected void pushEntities() {}
}
