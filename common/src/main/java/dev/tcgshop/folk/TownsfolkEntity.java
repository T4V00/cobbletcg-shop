package dev.tcgshop.folk;

import dev.tcgshop.entity.NpcIdentity;
import dev.tcgshop.entity.NpcLines;
import dev.tcgshop.entity.TcgNpc;
import dev.tcgshop.foes.FoeEntity;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * 2.7.0: a neighbour or somebody on the road ({@link FolkRole}). They sell nothing and want nothing: they chat, give
 * advice ({@link FolkLines}) and hand you something small once a day. The armed ones fight monsters and attackers, and
 * defend themselves; the others run. Only somebody who moved into a building ({@link #settle}) is saved with the world.
 */
public class TownsfolkEntity extends PathfinderMob implements TcgNpc {
    private static final EntityDataAccessor<String> ROLE = SynchedEntityData.defineId(TownsfolkEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(TownsfolkEntity.class, EntityDataSerializers.INT);

    private int life = 20 * 60 * 12, chat = 200, last = -1;
    @Nullable private BlockPos home;
    /** Minecraft day of the last gift per player. */
    private final Map<UUID, Long> gifts = new HashMap<>();

    public TownsfolkEntity(EntityType<? extends PathfinderMob> type, Level w) {
        super(type, w);
        if (getNavigation() instanceof GroundPathNavigation g) g.setCanOpenDoors(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 24).add(Attributes.MOVEMENT_SPEED, 0.27).add(Attributes.ATTACK_DAMAGE, 5)
                .add(Attributes.FOLLOW_RANGE, 24);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(ROLE, FolkRole.FARMER.key);
        b.define(SKIN, 1);
    }

    public FolkRole role() { return FolkRole.byKey(entityData.get(ROLE)); }

    public boolean armed() { return role().armed; }

    public void setup(FolkRole r) {
        entityData.set(SKIN, NpcIdentity.randomSkin(random));
        dress(r);
        setHealth(getMaxHealth());
    }

    private void dress(FolkRole r) {
        entityData.set(ROLE, r.key);
        if (r == FolkRole.KID) getAttribute(Attributes.SCALE).setBaseValue(0.68);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(r.armed ? 36 : 24);
        getAttribute(Attributes.ARMOR).setBaseValue(r == FolkRole.KNIGHT || r == FolkRole.WATCHMAN ? 12 : r.armed ? 6 : 0);
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(r.hand));
        setDropChance(EquipmentSlot.MAINHAND, 0);
        setCustomName(Component.translatable("tcgshop.folk." + r.key + (NpcIdentity.sexOf(npcSkin(), null) == NpcIdentity.Sex.FEMALE ? ".f" : "")));
        setCustomNameVisible(true);
        goalSelector.getAvailableGoals().removeIf(g -> g.getPriority() == 1 || g.getPriority() == 2);
        targetSelector.removeAllGoals(g -> true);
        if (r.armed) {
            goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.2, true));
            targetSelector.addGoal(1, new HurtByTargetGoal(this));
            targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Mob.class, 10, true, false,
                    e -> e instanceof FoeEntity f && !f.out() || e instanceof Enemy && !(e instanceof Creeper) && !(e instanceof TcgNpc) && !dev.tcgshop.compat.CobblemonWild.isPokemon(e)));
        } else {
            goalSelector.addGoal(1, new PanicGoal(this, 1.5));
            goalSelector.addGoal(2, new AvoidEntityGoal<>(this, Mob.class, 9f, 1.1, 1.4, e -> e instanceof Enemy && (!(e instanceof TcgNpc) || e instanceof FoeEntity)));
        }
    }

    /** Lives here from now on. */
    public void settle(BlockPos at) {
        home = at.immutable();
        restrictTo(home, 10);
        setPersistenceRequired();
    }

    public boolean settled() { return home != null; }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(3, new OpenDoorGoal(this, true));
        goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 0.8));
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.65));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    @Override public String roleKey() { return "tcgshop.role.folk." + entityData.get(ROLE); }
    @Override public boolean showsRole() { return false; }
    @Override public String npcTitle() { return ""; }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return EMOTE_NONE; }
    @Override public boolean holdsForTalk() { return getTarget() == null; }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public boolean shouldBeSaved() { return home != null && super.shouldBeSaved(); }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel w) || !isAlive()) return;
        if (tickCount % 100 == 0 && getHealth() < getMaxHealth()) heal(1);
        if (chat > 0) chat--;
        else if (random.nextInt(300) == 0 && getTarget() == null && w.getNearestPlayer(this, 7) instanceof ServerPlayer p) {
            chat = 900;
            speak(p);
        }
        if (home == null && --life <= 0 && getTarget() == null) {
            Player near = w.getNearestPlayer(this, 32);
            if (near == null || life < -2400 && !near.hasLineOfSight(this)) discard(); // walks off when nobody looks
        }
    }

    private void speak(ServerPlayer p) {
        String k = FolkLines.pick(this, p, last);
        last = k.hashCode();
        NpcLines.speak(this, Component.translatable(k));
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || getTarget() != null) return InteractionResult.PASS;
        if (player instanceof ServerPlayer p) {
            getNavigation().stop();
            getLookControl().setLookAt(p);
            chat = 600;
            long day = dev.tcgshop.phone.PhoneMessages.day(p.server);
            FolkRole r = role();
            if (r.gift != null && FolkConfig.INSTANCE.gifts && random.nextInt(3) == 0 && gifts.getOrDefault(p.getUUID(), -1L) != day && Townsfolk.mayGift(p, day)) {
                gifts.put(p.getUUID(), day);
                p.getInventory().placeItemBackInInventory(new ItemStack(r.gift, r.giftCount));
                NpcLines.speak(this, Component.translatable("tcgshop.folk.line.gift." + random.nextInt(FolkLines.GIFT)));
                playSound(SoundEvents.ITEM_PICKUP, 0.5f, 1f);
                ((ServerLevel) level()).sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 1.2, getZ(), 6, 0.3, 0.4, 0.3, 0);
            } else speak(p);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    /** Whoever hurts one of them has the armed ones around to answer to. */
    @Override
    public boolean hurt(DamageSource s, float amount) {
        boolean ok = super.hurt(s, amount);
        if (ok && s.getEntity() instanceof LivingEntity by && by != this && !(by instanceof TownsfolkEntity) && !(by instanceof Player q && (q.isCreative() || q.isSpectator())))
            for (TownsfolkEntity t : level().getEntitiesOfClass(TownsfolkEntity.class, getBoundingBox().inflate(16), t -> t.armed() && t.getTarget() == null && t.canAttack(by))) t.setTarget(by);
        return ok;
    }

    @Override
    public boolean canAttack(LivingEntity t) { return !(t instanceof TownsfolkEntity) && super.canAttack(t); }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putString("Role", entityData.get(ROLE));
        t.putInt("NpcSkin", npcSkin());
        if (home != null) t.putLong("Home", home.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("NpcSkin")) entityData.set(SKIN, t.getInt("NpcSkin"));
        if (t.contains("Role")) dress(FolkRole.byKey(t.getString("Role")));
        if (t.contains("Home")) settle(BlockPos.of(t.getLong("Home")));
    }
}
