package dev.tcgshop.entity;

import dev.tcgshop.world.npcshop.NpcShopState;
import dev.tcgshop.world.npcshop.NpcShops;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * 1.9.0: the keeper of a village card shop. Invulnerable, stays behind the counter, never saved (entity type noSave:
 * NpcShops spawns one when a player comes near and removes it when nobody is around, see NpcShopState). Right-click
 * opens the shop's catalog in the Store window (sealed products, the Pokemon Center ETB, the Local Exclusive Pack and
 * the shop-stamped promos); purchases come back as StoreBuyPayload with this entity's id as the source.
 */
public class ShopkeeperEntity extends PathfinderMob implements TcgNpc {
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(ShopkeeperEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> EMOTE = SynchedEntityData.defineId(ShopkeeperEntity.class, EntityDataSerializers.INT);

    /** Shop id (NpcShopState) and the spot behind the counter. */
    public String shopId = "";
    public BlockPos home = BlockPos.ZERO;
    private int talkCooldown;

    public ShopkeeperEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 40.0).add(Attributes.MOVEMENT_SPEED, 0.22).add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, 1);
        builder.define(EMOTE, EMOTE_NONE);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    public void setup(String shopId, BlockPos home, int skin) {
        this.shopId = shopId;
        this.home = home.immutable();
        entityData.set(SKIN, skin);
    }

    public void setEmote(int e) {
        entityData.set(EMOTE, e);
    }

    @Override public String roleKey() { return "tcgshop.lcs.role.shopkeeper"; }
    @Override public String npcTitle() { return ""; }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return entityData.get(EMOTE); }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp) {
            getNavigation().stop();
            NpcShops.openKeeper(sp, this);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    /** StoreBuyPayload from the Store window this keeper opened. */
    public void buy(ServerPlayer p, int index, int qty) {
        NpcShops.keeperBuy(this, p, index, qty);
    }

    public boolean mayTalk() {
        if (talkCooldown > 0) return false;
        talkCooldown = 100;
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (talkCooldown > 0) talkCooldown--;
        if (tickCount % 20 != 0) return;
        if (NpcAttention.talking(this)) return; // 2.4.0: someone has its window open: no going home, no leaving
        ServerLevel w = (ServerLevel) level();
        NpcShopState.Shop s = NpcShopState.get(w).byId(shopId);
        // 1.9.0: an orphan (no shop, or the shop spawned another keeper) leaves at once
        if (s == null || !getUUID().equals(s.keeper)) { discard(); return; }
        if (distanceToSqr(home.getCenter()) > 2.5 * 2.5) {
            if (distanceToSqr(home.getCenter()) > 16 * 16) teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
            else if (getNavigation().isDone()) getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.7);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return source.isCreativePlayer() || source.is(DamageTypes.GENERIC_KILL) ? super.hurt(source, amount) : false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceSquared) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }
}
