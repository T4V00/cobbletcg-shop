package dev.tcgshop.visitors;

import dev.tcgshop.entity.NpcIdentity;
import dev.tcgshop.entity.TcgNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * 2.0.0 (Phase 6): base of the visiting NPCs (Retired Pro, Card Artist, Kid with a binder). Invulnerable, slow stroll
 * around its home spot, never saved (entity types are noSave): the visit lives in {@link Visitors} (SavedData), which
 * respawns it while the visit lasts and removes it when it ends. Right-click = {@link #talk}. All checks are cheap and
 * run every 20 ticks.
 */
public abstract class VisitorMob extends PathfinderMob implements TcgNpc {
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(VisitorMob.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> EMOTE = SynchedEntityData.defineId(VisitorMob.class, EntityDataSerializers.INT);

    /** Visit id in {@link Visitors} (-1 = summoned by hand: it vanishes). */
    public long visitId = -1;
    public BlockPos home = BlockPos.ZERO;
    private int talkCooldown, leaveTicks = -1;

    protected VisitorMob(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, 0.22).add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    /** "retired_pro" | "card_artist" | "binder_kid". */
    public abstract String kind();

    /** The player right-clicked it (server, main hand). */
    protected abstract void talk(ServerPlayer p);

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, 0);
        builder.define(EMOTE, EMOTE_NONE);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.5, 0.02f));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    /** Called once by Visitors before it is added: visit, home, skin and name (fixed per visit seed). */
    public void setup(long visitId, BlockPos home, long seed) {
        this.visitId = visitId;
        this.home = home.immutable();
        RandomSource r = RandomSource.create(seed);
        entityData.set(SKIN, NpcIdentity.randomSkin(r));
        setCustomName(Component.literal(NpcIdentity.randomName(r)));
        setCustomNameVisible(true);
        setInvulnerable(true);
    }

    public void setEmote(int e) {
        if (entityData.get(EMOTE) != e) entityData.set(EMOTE, e);
    }

    @Override public String roleKey() { return "tcgshop.role." + kind(); }
    @Override public String npcTitle() { return ""; }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return entityData.get(EMOTE); }
    @Override public boolean wantsAttention() { return leaveTicks < 0; }

    /** Line from tcgshop.visitor.&lt;kind&gt;.&lt;cat&gt;.&lt;n&gt; (n random below count), spoken in a bubble. */
    public void say(String cat, int count, Object... args) {
        int n = Math.max(1, count);
        dev.tcgshop.entity.NpcLines.speak(this, Component.translatable("tcgshop.visitor." + kind() + "." + cat + "." + random.nextInt(n), args));
    }

    /** Leaves after a short goodbye (the visit is closed by Visitors). */
    public void leaveSoon() {
        if (leaveTicks < 0) leaveTicks = 60;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel w)) return;
        if (dev.tcgshop.entity.ClosingBell.tick(this)) return; // 2.1.1: rung out: its visit is over, walking away
        if (talkCooldown > 0) talkCooldown--;
        if (dev.tcgshop.entity.NpcAttention.talking(this)) return; // 2.4.0: someone has its window open: the visit does not end
        if (leaveTicks >= 0) {
            getNavigation().stop();
            if (--leaveTicks <= 0) vanish(w);
            return;
        }
        if ((tickCount + getId()) % 20 != 0) return;
        if (!Visitors.stillVisiting(w, this)) { vanish(w); return; }
        double d2 = distanceToSqr(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
        if (d2 > 24 * 24) teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
        else if (d2 > 8 * 8 && getNavigation().isDone()) getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.6);
    }

    /** Disappears with a puff (the visit stays recorded until Visitors closes it). */
    public void vanish(ServerLevel w) {
        w.sendParticles(ParticleTypes.POOF, getX(), getY() + 1, getZ(), 12, 0.3, 0.6, 0.3, 0.03);
        discard();
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp && leaveTicks < 0 && talkCooldown <= 0) {
            talkCooldown = 10;
            getNavigation().stop();
            getLookControl().setLookAt(sp, 30f, 30f);
            if (visitId < 0) { vanish((ServerLevel) level()); return InteractionResult.SUCCESS; }
            talk(sp);
            level().playSound(null, blockPosition(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.5f, 1.3f);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return source.isCreativePlayer() || source.is(DamageTypes.GENERIC_KILL) ? super.hurt(source, amount) : false;
    }

    @Override public boolean removeWhenFarAway(double distanceSquared) { return false; }

    @Override public boolean isPushable() { return false; }

    @Override
    public void addAdditionalSaveData(CompoundTag nbt) {
        super.addAdditionalSaveData(nbt);
        nbt.putInt("NpcSkin", npcSkin()); // only used by moves between dimensions (the types are never saved to disk)
        nbt.putLong("Visit", visitId);
        nbt.putLong("Home", home.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag nbt) {
        super.readAdditionalSaveData(nbt);
        entityData.set(SKIN, nbt.getInt("NpcSkin"));
        visitId = nbt.contains("Visit") ? nbt.getLong("Visit") : -1;
        home = BlockPos.of(nbt.getLong("Home"));
    }
}
