package dev.tcgshop.lategame.staff;

import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.entity.NpcIdentity;
import dev.tcgshop.entity.NpcLines;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.entity.TcgNpc;
import dev.tcgshop.shop.RegisterSpots;
import dev.tcgshop.shop.ShopZones;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4b) the late-game staff NPCs, one per shop and role, present while their contract is paid (spawned by
 * StaffHub.ensureNpcs, gone when it ends):
 * <ul>
 *   <li>{@link #MANAGER}: the general manager. Waits at the first cash register (or by the core) and walks to the display
 *       it just restocked (GeneralManager.round). Carries a clipboard (writable book).</li>
 *   <li>{@link #EXPERT}: the card expert. Patrols the shop floor like a guard, looking through its loupe (spyglass), checks
 *       every counterfeit seller in sight once (CardExpert.check) and, when it sees through one, walks up to it and throws
 *       it out (CardExpert.expose).</li>
 * </ul>
 * They cannot be hurt (like the other staff), stay inside the zone (back to their spot if they cannot walk back in 30 s)
 * and use generated skins "manager_*" / "card_expert_*" (tools/gen_npc_skins.py).
 */
public class LateStaffEntity extends PathfinderMob implements TcgNpc {
    public static final int MANAGER = 0, EXPERT = 1;

    private static final EntityDataAccessor<Integer> ROLE = SynchedEntityData.defineId(LateStaffEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> TITLE = SynchedEntityData.defineId(LateStaffEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(LateStaffEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> EMOTE = SynchedEntityData.defineId(LateStaffEntity.class, EntityDataSerializers.INT);
    /** Lines the NPCs say when you talk to them (tcgshop.lstaff.say.<role>.<n>). */
    public static final int TALK_LINES = 8;

    private UUID zoneId;
    private BlockPos home = BlockPos.ZERO;
    private int talkCooldown, outsideTicks, chaseTicks;
    /** Manager: the display it walks to. Expert: the seller it caught. */
    @Nullable private BlockPos walkTarget;
    @Nullable private CustomerEntity caught;

    public LateStaffEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
        setPersistenceRequired();
        if (getNavigation() instanceof GroundPathNavigation nav) {
            nav.setCanOpenDoors(true);
            nav.setCanPassDoors(true);
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 30.0).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FOLLOW_RANGE, 32.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ROLE, MANAGER);
        builder.define(TITLE, "");
        builder.define(SKIN, 0);
        builder.define(EMOTE, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 6f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    public int role() { return entityData.get(ROLE); }
    public UUID zoneId() { return zoneId; }

    @Override public String roleKey() { return role() == EXPERT ? "tcgshop.role.card_expert" : "tcgshop.role.manager"; }
    @Override public String npcTitle() { return entityData.get(TITLE); }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return entityData.get(EMOTE); }

    // ------------------------------------------------------------------ spawn

    static void spawnFor(ServerLevel w, ShopZones.Zone z, int role, String name) {
        LateStaffEntity e = TcgEntities.LATE_STAFF.create(w);
        if (e == null) return;
        e.zoneId = z.id;
        e.entityData.set(ROLE, role);
        e.entityData.set(SKIN, NpcIdentity.randomSkin(w.random));
        e.entityData.set(TITLE, NpcIdentity.randomTitle(w.random, 0.35f));
        e.setCustomName(Component.literal(name == null || name.isEmpty() ? NpcIdentity.randomName(w.random) : name));
        e.setCustomNameVisible(true);
        e.home = homeSpot(w, z, role);
        e.moveTo(e.home.getX() + 0.5, e.home.getY(), e.home.getZ() + 0.5, 0, 0);
        e.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(role == EXPERT ? Items.SPYGLASS : Items.WRITABLE_BOOK));
        e.setDropChance(EquipmentSlot.MAINHAND, 0f);
        w.addFreshEntity(e);
    }

    /** Manager: behind the first register; expert: next to the core. */
    private static BlockPos homeSpot(ServerLevel w, ShopZones.Zone z, int role) {
        if (role == MANAGER) {
            List<RegisterSpots.RegInfo> regs = RegisterSpots.registers(w, z);
            if (!regs.isEmpty()) {
                BlockPos post = RegisterSpots.cashierPost(w, regs.get(0).pos());
                if (post != null && z.contains(post)) return post.immutable();
            }
        }
        BlockPos base = z.core.above().relative(net.minecraft.core.Direction.WEST, role == MANAGER ? 2 : 3);
        BlockPos f = RegisterSpots.floorNear(w, base);
        return (f != null && z.contains(f) ? f : z.core.above()).immutable();
    }

    /** GeneralManager: the manager of that shop walks to pos (a display it just restocked). */
    static void walkTo(ServerLevel w, ShopZones.Zone z, int role, BlockPos pos) {
        for (LateStaffEntity e : w.getEntitiesOfClass(LateStaffEntity.class, z.box().inflate(16), e -> z.id.equals(e.zoneId) && e.role() == role)) {
            e.walkTarget = pos.immutable();
            e.chaseTicks = 0;
        }
    }

    // ------------------------------------------------------------------ behavior

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide || tickCount % 10 != 0) return;
        ServerLevel w = (ServerLevel) level();
        ShopZones.Zone z = zoneId == null ? null : ShopZones.get(w).byId(zoneId);
        if (z == null || !StaffHub.npcWanted(w.getServer(), z, role())) { discard(); return; }
        if (tickCount % 200 == 0 && duplicate(w, z)) { discard(); return; }
        if (talkCooldown > 0) talkCooldown -= 10;
        if (dev.tcgshop.entity.NpcAttention.talking(this)) return; // 2.4.0: someone has its window open: no walking or teleport back
        if (!z.contains(blockPosition()) && caught == null) {
            outsideTicks += 10;
            if (outsideTicks >= 20 * 30) {
                BlockPos h = RegisterSpots.standable(w, home) ? home : z.core.above();
                teleportTo(h.getX() + 0.5, h.getY(), h.getZ() + 0.5);
                getNavigation().stop();
                outsideTicks = 0;
            } else if (getNavigation().isDone() || tickCount % 40 == 0) walk(home, 0.9);
            return;
        }
        outsideTicks = 0;
        if (role() == EXPERT) expertTick(w, z);
        else managerTick(w, z);
    }

    private boolean duplicate(ServerLevel w, ShopZones.Zone z) {
        return !w.getEntitiesOfClass(LateStaffEntity.class, z.box().inflate(64),
                e -> e != this && e.isAlive() && z.id.equals(e.zoneId) && e.role() == role() && e.getId() < getId()).isEmpty();
    }

    private void managerTick(ServerLevel w, ShopZones.Zone z) {
        if (walkTarget != null) {
            chaseTicks += 10;
            if (distanceToSqr(walkTarget.getCenter()) < 2.6 * 2.6 || chaseTicks > 200) {
                getNavigation().stop();
                getLookControl().setLookAt(walkTarget.getX() + 0.5, walkTarget.getY() + 0.5, walkTarget.getZ() + 0.5);
                swing(InteractionHand.MAIN_HAND);
                walkTarget = null;
            } else if (getNavigation().isDone() || tickCount % 40 == 0) walk(walkTarget, 0.8);
            return;
        }
        if (distanceToSqr(home.getCenter()) > 1.5 * 1.5 && (getNavigation().isDone() || tickCount % 60 == 0)) walk(home, 0.7);
    }

    private void expertTick(ServerLevel w, ShopZones.Zone z) {
        if (caught != null) {
            chaseTicks += 10;
            if (!caught.isAlive() || !caught.isCounterfeitSeller() || chaseTicks > 20 * 20) { caught = null; entityData.set(EMOTE, EMOTE_NONE); return; }
            getLookControl().setLookAt(caught);
            if (distanceToSqr(caught) < 3 * 3 || chaseTicks > 20 * 12) { // close enough (or it keeps walking away): out it goes
                getNavigation().stop();
                CardExpert.expose(w, z, this, caught);
                caught = null;
                entityData.set(EMOTE, EMOTE_NONE);
            } else if (getNavigation().isDone() || tickCount % 20 == 0) getNavigation().moveTo(caught, 1.1);
            return;
        }
        if (tickCount % 20 == 0) {
            StaffState.ZoneStaff zs = StaffState.get(w.getServer()).peek(z.id);
            int sight = zs == null ? StaffHub.c().expertSight : CardExpert.sight(zs);
            for (CustomerEntity c : w.getEntitiesOfClass(CustomerEntity.class, getBoundingBox().inflate(sight),
                    c -> c.isCounterfeitSeller() && !c.fakeChecked() && z.contains(c.blockPosition()))) {
                if (distanceToSqr(c) > (double) sight * sight || !hasLineOfSight(c)) continue;
                if (CardExpert.check(w, z, c)) {
                    caught = c;
                    chaseTicks = 0;
                    entityData.set(EMOTE, EMOTE_ANGRY);
                    announce(Component.translatable("tcgshop.lstaff.say.spotted." + random.nextInt(4)));
                    return;
                }
            }
        }
        // patrol like a guard: a random spot on the shop's floor now and then
        if (getNavigation().isDone() && random.nextInt(6) == 0) {
            int half = Math.max(1, z.size() / 2 - 1);
            int x = z.core.getX() + random.nextInt(half * 2 + 1) - half, zz = z.core.getZ() + random.nextInt(half * 2 + 1) - half;
            BlockPos f = RegisterSpots.floorNear(w, new BlockPos(x, z.core.getY() + 1, zz));
            if (f == null) f = RegisterSpots.floorNear(w, new BlockPos(x, z.core.getY(), zz));
            if (f != null && z.contains(f)) walk(f, 0.75);
        }
    }

    private void walk(BlockPos p, double speed) {
        getNavigation().moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, speed);
    }

    /** A line to nearby players, signed by this NPC. */
    public void announce(Component msg) {
        NpcLines.speak(this, msg);
    }

    // ------------------------------------------------------------------ misc

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer && hand == InteractionHand.MAIN_HAND && talkCooldown <= 0) {
            talkCooldown = 60;
            announce(Component.translatable("tcgshop.lstaff.say." + (role() == EXPERT ? "expert" : "manager") + "." + random.nextInt(TALK_LINES)));
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return source.isCreativePlayer() || source.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL) ? super.hurt(source, amount) : false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceSquared) { return false; }

    @Override
    public void addAdditionalSaveData(CompoundTag nbt) {
        super.addAdditionalSaveData(nbt);
        if (zoneId != null) nbt.putUUID("Zone", zoneId);
        nbt.putInt("Role", role());
        nbt.putLong("Home", home.asLong());
        nbt.putString("NpcTitle", npcTitle());
        nbt.putInt("NpcSkin", npcSkin());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag nbt) {
        super.readAdditionalSaveData(nbt);
        if (nbt.hasUUID("Zone")) zoneId = nbt.getUUID("Zone");
        entityData.set(ROLE, nbt.getInt("Role") == EXPERT ? EXPERT : MANAGER);
        home = BlockPos.of(nbt.getLong("Home"));
        entityData.set(TITLE, nbt.getString("NpcTitle"));
        entityData.set(SKIN, nbt.getInt("NpcSkin"));
    }
}
