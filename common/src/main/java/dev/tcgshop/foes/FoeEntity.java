package dev.tcgshop.foes;

import dev.tcgshop.compat.TrainerBattle;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.entity.NpcIdentity;
import dev.tcgshop.entity.NpcLines;
import dev.tcgshop.entity.TcgNpc;
import dev.tcgshop.folk.TownsfolkEntity;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 2.7.0: somebody who came to hurt you ({@link FoeKind}): Team Rocket and the people Don pays, and the scalpers' gang.
 * They fight by hand and send Pokemon out ({@link FoeMons}). Sneak + use with a Pokemon able to fight = settle it in a
 * Pokemon battle instead: win and they are out, lose and they leave with some money. Never saved to the world.
 */
public class FoeEntity extends Monster implements TcgNpc, RangedAttackMob {
    private static final EntityDataAccessor<String> KIND = SynchedEntityData.defineId(FoeEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(FoeEntity.class, EntityDataSerializers.INT);

    private final FoeMons mons = new FoeMons(this);
    /** Who they were sent after, and the raid they belong to (null = a patrol). */
    @Nullable UUID mark;
    @Nullable Foes.Raid raid;
    private long stolen;
    @Nullable private UUID robbed;
    private int life = 20 * 60 * 5, leaving = -1, special = 80, quiet;
    private boolean dueling;

    public FoeEntity(EntityType<? extends Monster> type, Level w) {
        super(type, w);
        xpReward = 8;
        if (getNavigation() instanceof GroundPathNavigation g) g.setCanOpenDoors(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 24).add(Attributes.ATTACK_DAMAGE, 4).add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 40).add(Attributes.ARMOR, 4).add(Attributes.ATTACK_KNOCKBACK, 0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(KIND, FoeKind.ROCKET_GRUNT.key);
        b.define(SKIN, 1);
    }

    public FoeKind kind() { return FoeKind.byKey(entityData.get(KIND)); }

    public void setup(FoeKind k, @Nullable UUID mark) {
        FoeConfig c = FoeConfig.INSTANCE;
        this.mark = mark;
        entityData.set(KIND, k.key);
        entityData.set(SKIN, NpcIdentity.randomSkin(random));
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(k.health * c.healthMultiplier);
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(k.damage * c.damageMultiplier);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(k.speed);
        if (k == FoeKind.DON_ENFORCER) {
            getAttribute(Attributes.ATTACK_KNOCKBACK).setBaseValue(1.6);
            getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.7);
        }
        if (k.boss()) {
            getAttribute(Attributes.ARMOR).setBaseValue(10);
            getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.5);
            xpReward = 40;
        }
        setHealth(getMaxHealth());
        ItemStack hand = new ItemStack(k.weapon);
        if (k == FoeKind.ROCKET_SCIENTIST) hand = PotionContents.createItemStack(Items.SPLASH_POTION, Potions.POISON);
        // the damage is the kind's own: without this the weapon would add its bonus on top
        hand.set(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS, net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY);
        setItemSlot(EquipmentSlot.MAINHAND, hand);
        for (EquipmentSlot s : EquipmentSlot.values()) setDropChance(s, 0);
        setCustomName(Component.translatable("tcgshop.foe." + k.key));
        setCustomNameVisible(true);
        setPersistenceRequired();
        goalSelector.addGoal(3, k.ranged() ? new RangedAttackGoal(this, 1.0, k == FoeKind.ROCKET_SCIENTIST ? 60 : 32, 13f) : new MeleeAttackGoal(this, 1.15, true));
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new OpenDoorGoal(this, false));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12f));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this, FoeEntity.class).setAlertOthers());
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, e -> e instanceof ServerPlayer p && Foes.mayAttack(p)));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, TownsfolkEntity.class, 20, true, false, e -> e instanceof TownsfolkEntity t && t.armed()));
    }

    @Override public String roleKey() { return "tcgshop.role.foe." + entityData.get(KIND); }
    @Override public boolean showsRole() { return false; }
    @Override public String npcTitle() { return ""; }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return EMOTE_NONE; }
    @Override public boolean holdsForTalk() { return false; }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override protected boolean shouldDespawnInPeaceful() { return true; }

    /** Never one of their own, nor a Pokemon of their own; not somebody who is off limits right now. */
    @Override
    public boolean canAttack(LivingEntity t) {
        if (t instanceof FoeEntity f && f.kind().side == kind().side || t.getTags().contains("tcgshop_foe_mon")) return false;
        if (dueling || leaving >= 0 || t instanceof ServerPlayer p && !Foes.mayAttack(p)) return false;
        return super.canAttack(t);
    }

    public boolean out() { return !isAlive() || isRemoved() || leaving >= 0; }

    void shout(String cat, Object... args) {
        if (quiet > 0) return;
        quiet = 60;
        NpcLines.speak(this, Component.translatable("tcgshop.foe.line." + (kind().side == FoeKind.Side.DON ? "don." : "scalper.") + cat + "." + random.nextInt(3), args));
    }

    // ------------------------------------------------------------------ fighting

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel w) || !isAlive()) return;
        if (quiet > 0) quiet--;
        if (leaving >= 0) {
            if (leaving-- == 0) {
                w.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 16, 0.3, 0.6, 0.3, 0.02);
                discard();
            }
            return;
        }
        if (dueling) {
            getNavigation().stop();
            return;
        }
        LivingEntity t = getTarget();
        if (t instanceof ServerPlayer p && !Foes.mayAttack(p)) {
            setTarget(null);
            t = null;
        }
        if (t == null && mark != null && tickCount % 20 == 0 && !dueling && level().getPlayerByUUID(mark) instanceof ServerPlayer p && Foes.mayAttack(p) && distanceToSqr(p) < 48 * 48) setTarget(t = p);
        mons.tick(w, t);
        if (t == null) {
            if (--life <= 0) leave();
            return;
        }
        if (random.nextInt(400) == 0) shout("fight");
        if (--special <= 0) {
            special = 100 + random.nextInt(60);
            special(w, t);
        }
    }

    /** What makes each of them different. */
    private void special(ServerLevel w, LivingEntity t) {
        double d = distanceTo(t);
        switch (kind()) {
            case ROCKET_ELITE -> { // a smoke bomb, and out of it behind your back
                if (d > 18) return;
                Vec3 behind = t.position().subtract(t.getLookAngle().multiply(1, 0, 1).normalize().scale(2.2));
                w.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 0.8, getZ(), 24, 0.4, 0.6, 0.4, 0.02);
                if (w.noCollision(this, getDimensions(getPose()).makeBoundingBox(behind)) && w.getBlockState(net.minecraft.core.BlockPos.containing(behind).below()).isSolid()) {
                    teleportTo(behind.x, behind.y, behind.z);
                    playSound(SoundEvents.FIRE_EXTINGUISH, 0.8f, 1.2f);
                }
            }
            case DON_ENFORCER -> { // ground slam
                if (d > 4.5 || !onGround()) return;
                swing(InteractionHand.MAIN_HAND);
                w.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.2, getZ(), 6, 1.5, 0.1, 1.5, 0);
                playSound(SoundEvents.MACE_SMASH_GROUND, 1f, 0.8f);
                for (LivingEntity e : w.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(4, 1.5, 4), e -> e != this && canAttack(e) && (e instanceof Player || e == getTarget())))
                    if (e.hurt(damageSources().mobAttack(this), (float) (5 * FoeConfig.INSTANCE.damageMultiplier))) {
                        e.push(0, 0.55, 0);
                        e.hurtMarked = true;
                    }
            }
            case SCALPER_BOSS -> { // calls the gang on: everybody faster and stronger for a while
                shout("fight");
                playSound(SoundEvents.RAID_HORN.value(), 0.8f, 1.2f);
                for (FoeEntity f : w.getEntitiesOfClass(FoeEntity.class, getBoundingBox().inflate(20), f -> f.kind().side == kind().side)) {
                    f.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 0));
                    f.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 100, 0));
                }
            }
            case SCALPER_THUG, ROCKET_GRUNT -> { // a leap
                if (d < 3 || d > 8 || !onGround()) return;
                Vec3 v = t.position().subtract(position()).multiply(1, 0, 1).normalize().scale(0.7);
                setDeltaMovement(v.x, 0.38, v.z);
                hasImpulse = true;
            }
            default -> {}
        }
    }

    @Override
    public boolean doHurtTarget(Entity e) {
        boolean ok = super.doHurtTarget(e);
        if (ok && kind() == FoeKind.DON_COLLECTOR && e instanceof ServerPlayer p && CobbleDollarsBridge.isAvailable()) {
            long take = Math.min(FoeConfig.INSTANCE.stealMax, (long) (CobbleDollarsBridge.getBalance(p) * FoeConfig.INSTANCE.stealShare));
            if (take > 0 && (robbed == null || robbed.equals(p.getUUID())) && CobbleDollarsBridge.tryCharge(p, take)) {
                stolen += take;
                robbed = p.getUUID();
                p.displayClientMessage(Component.translatable("tcgshop.foe.stole", PriceService.format(take)).withStyle(ChatFormatting.RED), true);
            }
        }
        return ok;
    }

    @Override
    public void performRangedAttack(LivingEntity t, float power) {
        double dx = t.getX() - getX(), dz = t.getZ() - getZ(), flat = Math.sqrt(dx * dx + dz * dz);
        float mult = (float) FoeConfig.INSTANCE.damageMultiplier;
        switch (kind()) {
            case ROCKET_SCIENTIST -> {
                ThrownPotion pot = new ThrownPotion(level(), this);
                pot.setItem(PotionContents.createItemStack(Items.SPLASH_POTION, random.nextInt(3) == 0 ? Potions.HARMING : random.nextBoolean() ? Potions.POISON : Potions.SLOWNESS));
                pot.setXRot(pot.getXRot() + 20);
                pot.shoot(dx, t.getEyeY() - 1.1 - pot.getY() + flat * 0.2, dz, 0.75f, 8);
                playSound(SoundEvents.WITCH_THROW, 1f, 0.9f);
                level().addFreshEntity(pot);
            }
            case SCALPER_THROWER -> { // whatever is at hand
                BrickEntity b = new BrickEntity(dev.tcgshop.entity.TcgEntities.BRICK, level());
                b.setOwner(this);
                b.damage = 3 * mult;
                b.setPos(getX(), getEyeY() - 0.1, getZ());
                b.shoot(dx, t.getY(0.4) - b.getY() + flat * 0.12, dz, 1.3f, 5);
                playSound(SoundEvents.SNOWBALL_THROW, 1f, 0.7f);
                level().addFreshEntity(b);
            }
            default -> {
                Arrow a = new Arrow(level(), this, new ItemStack(Items.ARROW), getMainHandItem());
                a.setBaseDamage(1.6 * mult);
                a.pickup = AbstractArrow.Pickup.DISALLOWED;
                a.shoot(dx, t.getY(0.33) - a.getY() + flat * 0.2, dz, 1.6f, 9 - level().getDifficulty().getId() * 2);
                playSound(SoundEvents.SKELETON_SHOOT, 1f, 1f);
                level().addFreshEntity(a);
            }
        }
        swing(InteractionHand.MAIN_HAND);
    }

    // ------------------------------------------------------------------ a Pokemon battle instead

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || out()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer p && !dueling) duel(p);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    private void duel(ServerPlayer p) {
        int best = TrainerBattle.bestPartyLevel(p);
        List<String> team = new ArrayList<>();
        for (String s : kind().mons)
            if (team.size() < Math.max(2, kind().pokemon + 1)) team.add(s.substring(0, s.indexOf('/')) + " level=" + Math.max(8, Math.min(100, best + (kind().boss() ? 2 : -1))) + " uncatchable=yes");
        String err = TrainerBattle.start(p, this, kind().trainerName(), team, kind().boss() ? 4 : 2, (server, id, result, reason) -> {
            dueling = false;
            if (!isAlive()) return;
            ServerPlayer q = server.getPlayerList().getPlayer(id);
            if (result == TrainerBattle.Result.WIN) {
                shout("beaten");
                if (q != null) Foes.defeated(this, q);
            } else if (q != null) Foes.lostTo(q);
            leave();
        });
        if (err != null) {
            p.displayClientMessage(Component.translatable("tcgshop.foe.duel." + err).withStyle(ChatFormatting.RED), true);
            return;
        }
        dueling = true;
        setTarget(null);
        getNavigation().stop();
        mons.recall();
    }

    void leave() {
        if (leaving >= 0) return;
        leaving = 40;
        setTarget(null);
        getNavigation().stop();
        mons.recall();
    }

    @Override
    public boolean hurt(DamageSource s, float amount) {
        if (dueling || leaving >= 0) return s.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurt(s, amount);
        return super.hurt(s, amount);
    }

    @Override
    public void die(DamageSource s) {
        super.die(s);
        if (!(level() instanceof ServerLevel)) return;
        mons.recall();
        ServerPlayer by = s.getEntity() instanceof ServerPlayer p ? p : getKillCredit() instanceof ServerPlayer p ? p : null;
        if (by != null) Foes.defeated(this, by);
    }

    /** What the debt collector took goes back to whoever it belongs to, however he went down. */
    void giveBack() {
        if (stolen <= 0 || robbed == null || getServer() == null) return;
        ServerPlayer p = getServer().getPlayerList().getPlayer(robbed);
        if (p != null && CobbleDollarsBridge.add(p, stolen))
            p.sendSystemMessage(Component.translatable("tcgshop.foe.returned", PriceService.format(stolen)).withStyle(ChatFormatting.GREEN));
        stolen = 0;
    }

    @Override
    public void remove(RemovalReason r) {
        if (!level().isClientSide) mons.recall();
        super.remove(r);
    }
}
