package dev.tcgshop.entity;

import dev.tcgshop.theft.LcsGuards;
import dev.tcgshop.theft.TheftConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 1.9.0 (Phase 5): a village card shop (LCS) guard. Stands at its post in the shop; when the shop is robbed it hunts the
 * thief with the robbed collector's AI ({@link CollectorHunt.HuntGoal} through {@link Hunter}: dig, bridge, pillar, elytra),
 * one guard per shop carries a crossbow (no pillar or moat cheese), and it attacks Wanted players near its post.
 * Stats from config/tcgshop-theft.json (220 HP, 14 damage, armor 16/4, knockback resistance 0.8, speed 0.30 + Speed I,
 * follow 96), health and damage x the difficulty factor. Never saved (entity type noSave): the shop's state lives in
 * NpcShopState / TheftCase, and the shop respawns its guards. All decisions are in theft.LcsGuards (every 10 ticks).
 */
public class LcsGuardEntity extends PathfinderMob implements TcgNpc, Hunter {
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(LcsGuardEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> ANGRY = SynchedEntityData.defineId(LcsGuardEntity.class, EntityDataSerializers.BOOLEAN);
    /** Uniform color (dyed leather). */
    public static final int UNIFORM = 0x22304F;
    /** Armor the leather uniform adds (1 + 3 + 2 + 1); the configured armor includes it. */
    private static final double UNIFORM_ARMOR = 7;
    /** What the netherite sword adds to the attack (vanilla modifier); the configured damage includes it. */
    private static final double SWORD_BONUS = 7;

    // ---- set by LcsGuards
    public String shopId = "";
    @Nullable public BlockPos post;
    public boolean crossbow, reinforcement;
    /** Won a Cobblemon battle against it: it stops chasing for the rest of this case. */
    public boolean standDown;
    /** It is chasing the thief of its shop's open case (else: a Wanted player near its post, or nobody). */
    public boolean chasingThief;
    /** Ticks left before a reinforcement goes back to the station (-1 = staying). */
    public int leaveTicks = -1;
    /** Player -> game time before which they can't challenge it again (lost a battle). */
    public final Map<UUID, Long> retryAfter = new HashMap<>();
    public String guardName = "";

    private int stunTicks, editsMade, shotCooldown;
    private boolean huntFlying, tracked;

    public LcsGuardEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
        xpReward = 20;
    }

    /** 1.9.0: hurt while its shop had an open case: only then does it drop XP (no XP farm out of idle guards). */
    private boolean caseFight;
    /** 1.9.0: tickCount before which it does not path back to its post again (that path did not reach). */
    public int postRepathAt;

    /** 1.9.0: pathfinding range (A* budget and search box): guardFollowRange (96) only decides who it still chases. */
    public static final double PATH_RANGE = 48;

    @Override
    protected int getBaseExperienceReward() {
        return caseFight ? super.getBaseExperienceReward() : 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 220).add(Attributes.MOVEMENT_SPEED, 0.30)
                .add(Attributes.ATTACK_DAMAGE, 7).add(Attributes.FOLLOW_RANGE, PATH_RANGE).add(Attributes.ARMOR, 9)
                .add(Attributes.ARMOR_TOUGHNESS, 4).add(Attributes.KNOCKBACK_RESISTANCE, 0.8);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, 0);
        builder.define(ANGRY, false);
    }

    @Override public String roleKey() { return "tcgshop.theft.role.guard"; }
    @Override public String npcTitle() { return ""; }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return entityData.get(ANGRY) ? EMOTE_ANGRY : EMOTE_NONE; }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(2, new CollectorHunt.HuntGoal(this));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    /** Called once by LcsGuards.spawn: its shop, post, weapon, stats and look. */
    public void setup(String shopId, BlockPos post, boolean crossbow) {
        this.shopId = shopId == null ? "" : shopId;
        this.post = post.immutable();
        this.crossbow = crossbow;
        guardName = NpcIdentity.randomName(random);
        setCustomName(Component.literal(guardName));
        setCustomNameVisible(true);
        entityData.set(SKIN, NpcIdentity.randomSkin(random));
        applyStats();
        if (getNavigation() instanceof net.minecraft.world.entity.ai.navigation.GroundPathNavigation nav) {
            nav.setCanOpenDoors(true);
            nav.setCanPassDoors(true);
        }
    }

    /** Stats from TheftConfig x the difficulty factor, uniform and weapon. */
    public void applyStats() {
        TheftConfig c = TheftConfig.INSTANCE;
        double scale = c.guardScale();
        double hp = Math.max(1, c.guardHealth * scale), dmg = Math.max(1, c.guardDamage * scale);
        base(Attributes.MAX_HEALTH, hp);
        base(Attributes.ARMOR, Math.max(0, c.guardArmor - UNIFORM_ARMOR));
        base(Attributes.ARMOR_TOUGHNESS, c.guardToughness);
        base(Attributes.KNOCKBACK_RESISTANCE, c.guardKnockbackResistance);
        base(Attributes.MOVEMENT_SPEED, c.guardSpeed);
        base(Attributes.FOLLOW_RANGE, Math.min(PATH_RANGE, c.guardFollowRange)); // 1.9.0: was the full chase range (96): huge A* per repath
        base(Attributes.ATTACK_DAMAGE, Math.max(1, crossbow ? dmg : dmg - SWORD_BONUS));
        setHealth(getMaxHealth());
        Item[] uniform = {Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS};
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < 4; i++) {
            ItemStack st = new ItemStack(uniform[i]);
            st.set(DataComponents.DYED_COLOR, new DyedItemColor(UNIFORM, false));
            setItemSlot(slots[i], st);
            setDropChance(slots[i], 0f);
        }
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(crossbow ? Items.CROSSBOW : Items.NETHERITE_SWORD));
        setDropChance(EquipmentSlot.MAINHAND, 0f);
        addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, MobEffectInstance.INFINITE_DURATION, 0, false, false));
    }

    private void base(Holder<Attribute> attr, double v) {
        AttributeInstance i = getAttribute(attr);
        if (i != null) i.setBaseValue(v);
    }

    public void setAngry(boolean on) {
        if (entityData.get(ANGRY) != on) entityData.set(ANGRY, on);
    }

    // ------------------------------------------------------------------ Hunter

    @Override public PathfinderMob hunterMob() { return this; }
    @Override @Nullable public LivingEntity huntTarget() { return getTarget(); }
    @Override public boolean isHunting() { return !standDown && leaveTicks < 0 && getTarget() != null; }
    @Override public int stunTicks() { return stunTicks; }
    @Override public void setStunTicks(int t) { stunTicks = t; }
    @Override public boolean isHuntFlying() { return huntFlying; }
    @Override public List<CollectorHunt.Edit> huntEdits() { return LcsGuards.edits(this); }
    /** Block edits only while chasing the thief of an open case (never for Wanted-on-sight scuffles). */
    @Override public int maxHuntEdits() { return chasingThief ? TheftConfig.INSTANCE.guardMaxBlockEdits : 0; }
    @Override public int huntEditsMade() { return editsMade; }
    @Override public void setHuntEditsMade(int n) { editsMade = n; }
    @Override public boolean mayUseElytra() { return chasingThief && TheftConfig.INSTANCE.guardElytra; }
    @Override public double huntSpeed() { return TheftConfig.INSTANCE.guardChaseSpeed; }

    @Override
    public void setHuntFlying(boolean on) {
        if (on == huntFlying) return;
        huntFlying = on;
        if (on) {
            CollectorHunt.equipElytra(this, true);
            getNavigation().stop();
            setDeltaMovement(getDeltaMovement().add(0, 0.6, 0));
            playSound(SoundEvents.ARMOR_EQUIP_ELYTRA.value(), 1f, 1f);
        } else {
            // back to the uniform jacket
            ItemStack st = new ItemStack(Items.LEATHER_CHESTPLATE);
            st.set(DataComponents.DYED_COLOR, new DyedItemColor(UNIFORM, false));
            setItemSlot(EquipmentSlot.CHEST, st);
            setDropChance(EquipmentSlot.CHEST, 0f);
        }
        setNoGravity(on);
        setSharedFlag(7, on);
        fallDistance = 0;
    }

    /** A new case for its shop: fresh edit budget. */
    public void resetHunt() {
        editsMade = 0;
        stunTicks = 0;
        standDown = false;
        chasingThief = false;
        retryAfter.clear();
        if (huntFlying) setHuntFlying(false);
    }

    @Override
    public void travel(Vec3 input) {
        if (huntFlying && !level().isClientSide) { // steered by CollectorHunt.HuntGoal (same as the collector)
            CollectorHunt.equipElytra(this, true);
            setSharedFlag(7, true);
            move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(0.96));
            fallDistance = 0;
            return;
        }
        super.travel(input);
    }

    // ------------------------------------------------------------------ ticking

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel w) || !isAlive()) return;
        if (!tracked) {
            tracked = true;
            LcsGuards.track(this);
        }
        if (leaveTicks >= 0) {
            getNavigation().stop();
            setTarget(null);
            if (!dev.tcgshop.entity.NpcAttention.talking(this) && --leaveTicks <= 0) LcsGuards.leave(this);
            return;
        }
        if ((tickCount + getId()) % 10 == 0) LcsGuards.think(this, w);
        if (crossbow) shootTick();
    }

    /** The crossbow guard shoots at a target 3..24 blocks away in sight. */
    private void shootTick() {
        if (shotCooldown > 0) shotCooldown--;
        LivingEntity t = getTarget();
        if (t == null || !isHunting() || stunTicks > 0 || shotCooldown > 0) return;
        double d2 = distanceToSqr(t);
        if (d2 < 3 * 3 || d2 > 24 * 24 || !getSensing().hasLineOfSight(t)) return;
        TheftConfig c = TheftConfig.INSTANCE;
        shotCooldown = c.guardShotCooldownTicks;
        ItemStack bow = getMainHandItem().is(Items.CROSSBOW) ? getMainHandItem() : new ItemStack(Items.CROSSBOW);
        Arrow arrow = new Arrow(level(), this, new ItemStack(Items.ARROW), bow);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        double dx = t.getX() - getX(), dz = t.getZ() - getZ();
        double dy = t.getY(0.33) - arrow.getY();
        double h = Math.sqrt(dx * dx + dz * dz);
        float velocity = 1.6f;
        arrow.shoot(dx, dy + h * 0.2, dz, velocity, 6f);
        arrow.setBaseDamage(c.guardArrowDamage * c.guardScale() / velocity);
        getLookControl().setLookAt(t, 30f, 30f);
        level().addFreshEntity(arrow);
        playSound(SoundEvents.CROSSBOW_SHOOT, 1f, 1f / (getRandom().nextFloat() * 0.4f + 0.8f));
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp) LcsGuards.interact(this, sp);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public boolean hurt(DamageSource src, float amount) {
        // the thief hitting a guard that stood down: it takes the chase up again
        if (standDown && !level().isClientSide && src.getEntity() instanceof ServerPlayer) standDown = false;
        if (!caseFight && !shopId.isEmpty() && level() instanceof ServerLevel w
                && dev.tcgshop.theft.TheftCase.get(w.getServer()).get(dev.tcgshop.theft.TheftCase.shopVictim(shopId)) != null) caseFight = true;
        return super.hurt(src, amount);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return !chasingThief && super.causeFallDamage(distance, multiplier, source); // pillars and flights
    }

    @Override
    public boolean removeWhenFarAway(double distanceSquared) {
        return false;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide) LcsGuards.untrack(this);
        super.remove(reason);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag nbt) {
        super.addAdditionalSaveData(nbt);
        nbt.putInt("NpcSkin", npcSkin()); // only used by moves between dimensions (the type is never saved to disk)
        nbt.putString("Shop", shopId);
        if (post != null) nbt.putLong("Post", post.asLong());
        nbt.putBoolean("Crossbow", crossbow);
        nbt.putBoolean("Reinforcement", reinforcement);
        nbt.putString("GuardName", guardName);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag nbt) {
        super.readAdditionalSaveData(nbt);
        entityData.set(SKIN, nbt.getInt("NpcSkin"));
        shopId = nbt.getString("Shop");
        post = nbt.contains("Post") ? BlockPos.of(nbt.getLong("Post")) : null;
        crossbow = nbt.getBoolean("Crossbow");
        reinforcement = nbt.getBoolean("Reinforcement");
        guardName = nbt.getString("GuardName");
    }
}
