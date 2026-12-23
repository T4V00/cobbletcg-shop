package dev.tcgshop.entity;

import dev.tcgshop.shop.CleanBlocks;
import dev.tcgshop.shop.Cleanliness;
import dev.tcgshop.shop.GraffitiBlock;
import dev.tcgshop.shop.JanitorUpgrades;
import dev.tcgshop.shop.PoopBlock;
import dev.tcgshop.shop.RegisterSpots;
import dev.tcgshop.shop.ShopZones;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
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
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 1.2: the janitor, a staff member hired from the phone (Shop app, Staff tab) like cashiers and guards, paid a daily wage
 * from the till (ShopServer.payWages). Works every hour the shop exists (also while it is closed: cleaning after hours),
 * never while it is dormant. Every half second, if it has no job, it picks the worst mess within its reach
 * (JanitorUpgrades.reach, measured from the core) that it can actually get to:
 *  1. big piles of droppings (two passes), then small droppings, then graffiti on the walls; a mess with a customer
 *     right next to it counts one step worse; ties go to the closest one. Several janitors never take the same mess.
 *  2. X2: it plans where to stand (a floor spot up to 3 blocks around the mess from which the mop reaches it with
 *     nothing solid in between, checked with the pathfinder), so droppings on counters, in low gaps or graffiti high on
 *     a wall are cleaned too; it opens wooden doors; with no progress for 5 s it re-plans, and a mess it still cannot
 *     reach is left alone for 30 s while it cleans the others.
 *  3. while the shop still has grime or a bad smell, it mops the floor here and there: every pass removes a little of both.
 * Otherwise it strolls around the shop. It carries a mop, cannot be hurt (like cashiers) and walks only inside the zone
 * (if it ends up outside and cannot walk back within 30 s, it steps back to its home spot).
 * Slot = index in ShopZones.Zone.janitors; generated skins "janitor_<f|m>_<n>" (tools/gen_npc_skins.py).
 */
public class JanitorEntity extends PathfinderMob implements TcgNpc {
    private static final EntityDataAccessor<String> TITLE = SynchedEntityData.defineId(JanitorEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(JanitorEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> EMOTE = SynchedEntityData.defineId(JanitorEntity.class, EntityDataSerializers.INT);

    private UUID zoneId;
    private int slot;
    private BlockPos home = BlockPos.ZERO;
    private int talkCooldown;
    /** Current job: the mess it walks to (null = mopping / strolling), how long it has worked on it, what it is. */
    @Nullable
    private BlockPos target;
    private boolean targetGraffiti;
    /** X2: where it stands to clean the target (checked with the pathfinder), and the stuck watch while it walks there. */
    @Nullable
    private BlockPos standSpot;
    private int work, mopTicks, mopWork, mopPasses, stuckTicks, replans, outsideTicks;
    private double bestDist = Double.MAX_VALUE;
    @Nullable
    private BlockPos mopSpot;
    /** X2: messes it could not get to (pos -> game time it may try again); not saved, a reload simply retries them. */
    private final Map<Long, Long> skip = new HashMap<>();
    /** Messes cleaned by this janitor (selftest / curiosity; saved). */
    private int cleaned;

    public JanitorEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
        setPersistenceRequired();
        if (getNavigation() instanceof GroundPathNavigation nav) { // X2: like customers, it opens the shop's wooden doors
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
        builder.define(TITLE, "");
        builder.define(SKIN, 0);
        builder.define(EMOTE, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true)); // X2: back rooms behind a door are no longer out of reach
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 6f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    public UUID zoneId() { return zoneId; }
    public int slot() { return slot; }
    public int cleaned() { return cleaned; }

    @Override public String roleKey() { return "tcgshop.role.janitor"; }
    @Override public String npcTitle() { return entityData.get(TITLE); }
    @Override public int npcSkin() { return entityData.get(SKIN); }
    @Override public int emote() { return entityData.get(EMOTE); }

    // ------------------------------------------------------------------ hire / fire

    public static void spawnFor(ServerLevel world, ShopZones.Zone z, int slot) {
        JanitorEntity e = TcgEntities.JANITOR.create(world);
        if (e == null) return;
        e.zoneId = z.id;
        e.slot = slot;
        e.entityData.set(SKIN, NpcIdentity.randomSkin(world.random)); // the skin's sex follows the name
        e.entityData.set(TITLE, NpcIdentity.randomTitle(world.random, 0.25f));
        String name = slot < z.janitors.size() && !z.janitors.get(slot).isEmpty() ? z.janitors.get(slot) : NpcIdentity.randomName(world.random);
        e.setCustomName(Component.literal(name));
        e.setCustomNameVisible(true);
        BlockPos base = z.core.above().relative(net.minecraft.core.Direction.SOUTH, 1 + slot);
        BlockPos f = RegisterSpots.floorNear(world, base);
        e.home = (f != null && z.contains(f) ? f : z.core.above()).immutable();
        e.moveTo(e.home.getX() + 0.5, e.home.getY(), e.home.getZ() + 0.5, 0, 0);
        e.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(dev.tcgshop.item.TcgItems.MOP));
        e.setDropChance(EquipmentSlot.MAINHAND, 0f);
        world.addFreshEntity(e);
    }

    /** slot -1 = every janitor of the shop. */
    public static void removeFor(ServerLevel world, ShopZones.Zone z, int slot) {
        for (JanitorEntity e : world.getEntitiesOfClass(JanitorEntity.class, z.box().inflate(64), e -> z.id.equals(e.zoneId) && (slot < 0 || e.slot == slot)))
            e.discard();
    }

    /** A janitor at slot removed left: the janitors after it move down one slot and keep their look (like EmployeeEntity.shiftGuardSlots). */
    public static void shiftSlots(ServerLevel world, ShopZones.Zone z, int removed) {
        for (JanitorEntity e : world.getEntitiesOfClass(JanitorEntity.class, z.box().inflate(64), e -> z.id.equals(e.zoneId) && e.slot > removed)) {
            e.slot--;
            if (e.slot < z.janitors.size()) e.setCustomName(Component.literal(z.janitors.get(e.slot)));
        }
    }

    /** Spawns every hired janitor slot that has nobody around (ShopServer.shiftTick, with the same loaded-chunk safety as guards). */
    public static void spawnMissing(ServerLevel world, ShopZones.Zone z) {
        List<JanitorEntity> present = world.getEntitiesOfClass(JanitorEntity.class, z.box().inflate(48), e -> z.id.equals(e.zoneId) && e.isAlive());
        for (int s = 0; s < z.janitorCount(); s++) {
            final int sl = s;
            if (present.stream().noneMatch(e -> e.slot == sl)) spawnFor(world, z, s);
        }
    }

    // ------------------------------------------------------------------ behavior

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide || tickCount % 10 != 0) return;
        ServerLevel world = (ServerLevel) level();
        ShopZones.Zone z = zoneId == null ? null : ShopZones.get(world).byId(zoneId);
        if (z == null || slot >= z.janitorCount()) { discard(); return; }
        if (tickCount % 200 == 0 && duplicate(world, z)) { discard(); return; }
        if (talkCooldown > 0) talkCooldown -= 10;
        if (NpcAttention.talking(this)) return; // 2.4.0: someone has its window open: mops later
        work(world, z);
    }

    private boolean duplicate(ServerLevel world, ShopZones.Zone z) {
        return !world.getEntitiesOfClass(JanitorEntity.class, z.box().inflate(64),
                e -> e != this && e.isAlive() && z.id.equals(e.zoneId) && e.slot == slot && e.getId() < getId()).isEmpty();
    }

    /** Eye-to-mess distance the janitor cleans from (a mop handle's length), and the tighter one used to choose where to stand. */
    private static final double CLEAN_REACH = 3.0, PLAN_REACH = 2.6;
    /** Stand spots tried with the pathfinder per mess, and how far (blocks) around the mess they are looked for. */
    private static final int MAX_PATH_TRIES = 6, STAND_RADIUS = 3;
    /** Ticks without getting closer before re-planning; re-plans before giving the mess up for a while. */
    private static final int STUCK_TICKS = 100, MAX_REPLANS = 2;
    /** How long (ticks) a mess it could not reach is left alone before trying it again. */
    private static final long SKIP_TICKS = 20 * 30;

    /** One half-second step of the janitor's routine (also driven tick by tick by the selftest). */
    private void work(ServerLevel world, ShopZones.Zone z) {
        if (z.dormant) { // a dormant shop has nobody to clean for: wait
            dropTarget();
            getNavigation().stop();
            return;
        }
        int[] lv = JanitorUpgrades.levels(world.getServer(), z.id);
        // 1.2: low morale = slower (never stopped: kept above a floor so the janitor always finishes the job)
        double morale = Math.max(0.2, dev.tcgshop.shop.StaffRaises.workFactor(z, dev.tcgshop.shop.StaffRaises.ROLE_JANITOR, getName().getString()));
        double speed = JanitorUpgrades.walkSpeed(lv) * morale * dev.tcgshop.lategame.peak.ShopPeak.janitorSpeed(world.getServer(), z); // 1.3 (C4a): chef janitor
        if (!z.contains(blockPosition()) && target == null) { // wandered out (pushed, door): back inside
            outsideTicks += 10;
            if (outsideTicks >= 20 * 30) { // could not walk back in 30 s (closed door, fell): steps back home
                BlockPos h = RegisterSpots.standable(world, home) ? home : z.core.above();
                teleportTo(h.getX() + 0.5, h.getY(), h.getZ() + 0.5);
                getNavigation().stop();
                outsideTicks = 0;
            } else if (getNavigation().isDone() || tickCount % 40 == 0) moveTo(home, speed);
            return;
        }
        outsideTicks = 0;
        if (target != null && !stillDirty(world, z, target, targetGraffiti)) dropTarget();
        if (target == null) pickTarget(world, z, lv);
        if (target != null) {
            mopSpot = null;
            if (!reaches(world, getEyePosition(), target, CLEAN_REACH)) {
                approach(world, z, speed);
                work = 0;
                return;
            }
            getNavigation().stop();
            getLookControl().setLookAt(target.getX() + 0.5, target.getY() + 0.3, target.getZ() + 0.5);
            work += 10;
            if (work % 20 == 0) swing(InteractionHand.MAIN_HAND);
            if (work < JanitorUpgrades.cleanTicks(lv) * dev.tcgshop.lategame.peak.ShopPeak.janitorClean(world.getServer(), z) / morale) return; // 1.3 (C4a): chef janitor
            work = 0;
            if (clean(world, z, target, targetGraffiti)) dropTarget(); // a big pile keeps it on the spot for its second pass
            return;
        }
        if (z.grime > 0 || z.smell > 0) { mop(world, z, lv, speed); return; }
        mopSpot = null;
        entityData.set(EMOTE, EMOTE_NONE);
        if (getNavigation().isDone() && random.nextInt(8) == 0) {
            BlockPos spot = randomFloor(world, z, Math.max(2, z.size() / 2 - 1));
            if (spot != null) moveTo(spot, 0.7);
        }
    }

    /** Walks to the chosen stand spot; re-plans when it makes no progress and gives the mess up for a while if it still can't. */
    private void approach(ServerLevel world, ShopZones.Zone z, double speed) {
        if (standSpot == null) { giveUp(world); return; }
        if (getNavigation().isDone() || tickCount % 40 == 0) pathTo(standSpot, speed);
        double d = distanceToSqr(standSpot.getX() + 0.5, standSpot.getY(), standSpot.getZ() + 0.5);
        if (d < bestDist - 0.25) { bestDist = d; stuckTicks = 0; return; }
        stuckTicks += 10;
        if (stuckTicks < STUCK_TICKS) return;
        stuckTicks = 0;
        bestDist = Double.MAX_VALUE;
        if (++replans > MAX_REPLANS) { giveUp(world); return; }
        standSpot = standFor(world, z, target); // the room changed, or the way was blocked: another spot
        if (standSpot == null) giveUp(world);
    }

    /** The current mess is out of reach for now: leave it SKIP_TICKS and let the next pick choose another one. */
    private void giveUp(ServerLevel world) {
        if (target != null) skip.put(target.asLong(), world.getGameTime() + SKIP_TICKS);
        dropTarget();
        getNavigation().stop();
    }

    private void dropTarget() {
        target = null;
        standSpot = null;
        work = 0;
        stuckTicks = 0;
        replans = 0;
        bestDist = Double.MAX_VALUE;
    }

    /**
     * The worst mess within reach of the shop's core that it can actually get to: a big pile first, then a dropping,
     * then graffiti; one with a customer right next to it counts one step worse. Ties go to the closest one.
     */
    private void pickTarget(ServerLevel world, ShopZones.Zone z, int[] lv) {
        int reach = JanitorUpgrades.reach(lv, z.size());
        long now = world.getGameTime();
        skip.values().removeIf(t -> t <= now || t - now > SKIP_TICKS);
        dropTarget();
        if (z.poops.isEmpty() && z.graffiti.isEmpty()) return;
        List<CustomerEntity> customers = world.getEntitiesOfClass(CustomerEntity.class, z.box(),
                c -> c.isAlive() && c.type() != CustomerEntity.Type.THIEF && z.contains(c.blockPosition()));
        List<Mess> found = new ArrayList<>();
        // 1.4.0 (O, B3): the messes other janitors of the shop are on, asked once (it was one entity query per mess)
        java.util.Set<Long> claimed = claimedTargets(world, z);
        for (long l : z.poops) {
            BlockPos p = BlockPos.of(l);
            if (!inReach(z, p, reach) || skip.containsKey(l) || claimed.contains(p.asLong())) continue;
            BlockState st = world.getBlockState(p);
            if (!st.is(CleanBlocks.POOP)) continue;
            found.add(new Mess(p, false, (st.getValue(PoopBlock.BIG) ? 3 : 2) + (crowded(customers, p) ? 1 : 0), distanceToSqr(p.getCenter())));
        }
        for (long l : z.graffiti) {
            BlockPos p = BlockPos.of(l);
            if (!inReach(z, p, reach) || skip.containsKey(l) || claimed.contains(p.asLong()) || !world.getBlockState(p).is(CleanBlocks.GRAFFITI)) continue;
            found.add(new Mess(p, true, 1 + (crowded(customers, p) ? 1 : 0), distanceToSqr(p.getCenter())));
        }
        if (found.isEmpty()) return;
        found.sort((a, b) -> a.badness() != b.badness() ? Integer.compare(b.badness(), a.badness()) : Double.compare(a.dist(), b.dist()));
        int tries = 0;
        for (Mess m : found) {
            if (tries++ >= 3) break; // a few per step at most (pathfinding): the rest are tried on the next steps
            BlockPos stand = standFor(world, z, m.pos());
            if (stand == null) { skip.put(m.pos().asLong(), now + SKIP_TICKS); continue; }
            target = m.pos().immutable();
            targetGraffiti = m.graffiti();
            standSpot = stand;
            if (talkCooldown <= 0 && random.nextFloat() < 0.3f) {
                talkCooldown = 300;
                NpcLines.sayNear(this, m.graffiti() ? "janitor_graffiti" : "janitor_poop");
            }
            return;
        }
    }

    private record Mess(BlockPos pos, boolean graffiti, int badness, double dist) {}

    private static boolean crowded(List<CustomerEntity> customers, BlockPos p) {
        for (CustomerEntity c : customers) if (c.blockPosition().distSqr(p) <= 3 * 3) return true;
        return false;
    }

    /**
     * Where to stand to clean the mess at p: where it is now if it already reaches it; otherwise the standable floor
     * spot inside the zone, up to STAND_RADIUS blocks around the mess (a dropping on a counter or in a low gap, graffiti
     * high on a wall or behind furniture), from which it reaches the mess and that the pathfinder can really get to.
     * Closest to the mess first. Null = no way to it for now.
     */
    @Nullable
    private BlockPos standFor(ServerLevel world, ShopZones.Zone z, BlockPos p) {
        if (reaches(world, getEyePosition(), p, PLAN_REACH)) return blockPosition().immutable();
        List<BlockPos> spots = new ArrayList<>();
        for (int dx = -STAND_RADIUS; dx <= STAND_RADIUS; dx++)
            for (int dz = -STAND_RADIUS; dz <= STAND_RADIUS; dz++)
                for (int dy = -3; dy <= 1; dy++) {
                    BlockPos q = p.offset(dx, dy, dz);
                    if (!z.contains(q) || !RegisterSpots.standable(world, q)) continue;
                    if (!reaches(world, new Vec3(q.getX() + 0.5, q.getY() + getEyeHeight(), q.getZ() + 0.5), p, PLAN_REACH)) continue;
                    spots.add(q.immutable());
                }
        spots.sort((a, b) -> Double.compare(a.distSqr(p), b.distSqr(p)));
        int tries = 0;
        for (BlockPos q : spots) {
            if (tries++ >= MAX_PATH_TRIES) break;
            Path path = getNavigation().createPath(q, 0);
            if (path != null && path.canReach()) return q;
        }
        return null;
    }

    /**
     * Can the mop reach the mess at p from that eye position: within `reach` of its center, at most 2.6 blocks away
     * sideways, with nothing solid in between. The ray may only stop on the mess itself or on the one block it sits on:
     * the floor under a dropping or the wall behind a graffiti (any other wall next to the mess, e.g. a thin wall with
     * the mess on its far side, blocks it).
     */
    private boolean reaches(ServerLevel world, Vec3 eye, BlockPos p, double reach) {
        Vec3 c = p.getCenter();
        if (eye.distanceToSqr(c) > reach * reach) return false;
        double hx = eye.x - c.x, hz = eye.z - c.z;
        if (hx * hx + hz * hz > 2.6 * 2.6) return false;
        BlockHitResult hit = world.clip(new ClipContext(eye, c, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (hit.getType() == HitResult.Type.MISS) return true;
        BlockPos h = hit.getBlockPos();
        if (h.equals(p)) return true;
        BlockState st = world.getBlockState(p);
        BlockPos support = st.is(CleanBlocks.GRAFFITI) ? p.relative(st.getValue(GraffitiBlock.FACING).getOpposite()) : p.below();
        return h.equals(support);
    }

    private static boolean inReach(ShopZones.Zone z, BlockPos p, int reach) {
        return Math.abs(p.getX() - z.core.getX()) <= reach && Math.abs(p.getZ() - z.core.getZ()) <= reach;
    }

    /** The messes (BlockPos longs) another janitor of the shop is already on (pickTarget reads the set for every mess). */
    private java.util.Set<Long> claimedTargets(ServerLevel world, ShopZones.Zone z) {
        java.util.Set<Long> out = new java.util.HashSet<>();
        for (JanitorEntity e : world.getEntitiesOfClass(JanitorEntity.class, z.box().inflate(8), e -> e != this && z.id.equals(e.zoneId) && e.target != null))
            out.add(e.target.asLong());
        return out;
    }

    private static boolean stillDirty(ServerLevel world, ShopZones.Zone z, BlockPos p, boolean graffiti) {
        return graffiti ? z.graffiti.contains(p.asLong()) && world.getBlockState(p).is(CleanBlocks.GRAFFITI)
                : z.poops.contains(p.asLong()) && world.getBlockState(p).is(CleanBlocks.POOP);
    }

    /** One finished pass on the mess. Returns whether it is gone (false = a big pile, now small: one more pass). */
    private boolean clean(ServerLevel world, ShopZones.Zone z, BlockPos p, boolean graffiti) {
        double x = p.getX() + 0.5, y = p.getY() + 0.2, zz = p.getZ() + 0.5;
        if (graffiti) {
            world.sendParticles(ParticleTypes.CLOUD, x, p.getY() + 0.5, zz, 6, 0.3, 0.3, 0.3, 0.01);
            world.playSound(null, p, SoundEvents.BRUSH_GENERIC, SoundSource.NEUTRAL, 0.7f, 1.2f);
            Cleanliness.removeGraffiti(world, z, p);
            z.graffiti.remove(p.asLong()); // (removeGraffiti forgets it in the zone found at p: make sure it is this one's)
        } else {
            BlockState st = world.getBlockState(p);
            world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), x, y, zz, 8, 0.3, 0.05, 0.3, 0.05);
            world.playSound(null, p, SoundEvents.WET_GRASS_BREAK, SoundSource.NEUTRAL, 0.7f, 0.9f + random.nextFloat() * 0.3f);
            if (st.getValue(PoopBlock.BIG)) { // a big pile takes two passes, like with the player's mop
                world.setBlock(p, st.setValue(PoopBlock.BIG, false), 3);
                return false;
            }
            Cleanliness.removePoop(world, z, p);
            z.poops.remove(p.asLong());
            world.sendParticles(ParticleTypes.POOF, x, y + 0.2, zz, 4, 0.25, 0.1, 0.25, 0.01);
            z.grime = Math.max(0, z.grime - 1);
        }
        cleaned++;
        ShopZones.get(world).setDirty();
        if (talkCooldown <= 0 && random.nextFloat() < 0.25f) {
            talkCooldown = 300;
            NpcLines.sayNear(this, "janitor_done");
        }
        return true;
    }

    /**
     * Grime / smell left and nothing to pick up: mops the floor at a few spots, three passes per spot, one pass every
     * 3 seconds of actual mopping (walking there never eats into them). A spot it cannot get to within 8 s is mopped
     * from wherever it stands.
     */
    private void mop(ServerLevel world, ShopZones.Zone z, int[] lv, double speed) {
        if (mopSpot == null) {
            mopSpot = randomFloor(world, z, Math.max(2, Math.min(z.size() / 2 - 1, JanitorUpgrades.reach(lv, z.size()))));
            mopTicks = 0;
            mopWork = 0;
            mopPasses = 0;
            if (mopSpot == null) mopSpot = blockPosition().immutable(); // no free floor found: mops right here
        }
        mopTicks += 10;
        if (mopWork == 0 && distanceToSqr(mopSpot.getX() + 0.5, mopSpot.getY(), mopSpot.getZ() + 0.5) > 1.5 * 1.5 && mopTicks < 160) {
            if (getNavigation().isDone() || tickCount % 40 == 0) moveTo(mopSpot, speed);
            return;
        }
        getNavigation().stop();
        mopWork += 10;
        if (mopWork % 20 == 0) swing(InteractionHand.MAIN_HAND);
        if (mopWork % 60 != 0) return;
        int chef = dev.tcgshop.lategame.peak.ShopPeak.janitorPass(world.getServer(), z); // 1.3 (C4a): chef janitor
        z.grime = Math.max(0, z.grime - JanitorUpgrades.grimePerPass(lv) - chef);
        z.smell = Math.max(0, z.smell - JanitorUpgrades.smellPerPass(lv) - chef);
        ShopZones.get(world).setDirty();
        BlockPos at = blockPosition();
        world.sendParticles(ParticleTypes.SPLASH, at.getX() + 0.5, at.getY() + 0.05, at.getZ() + 0.5, 8, 0.4, 0.02, 0.4, 0.05);
        world.playSound(null, at, SoundEvents.BRUSH_GENERIC, SoundSource.NEUTRAL, 0.5f, 1.1f);
        if (++mopPasses >= 3) mopSpot = null; // three passes per spot, then the next one
    }

    /** A random floor spot inside the zone within `half` blocks of the core (or null). */
    @Nullable
    private BlockPos randomFloor(ServerLevel world, ShopZones.Zone z, int half) {
        for (int i = 0; i < 6; i++) {
            int x = z.core.getX() + random.nextInt(half * 2 + 1) - half, zz = z.core.getZ() + random.nextInt(half * 2 + 1) - half;
            BlockPos f = RegisterSpots.floorNear(world, new BlockPos(x, z.core.getY() + 1, zz));
            if (f == null) f = RegisterSpots.floorNear(world, new BlockPos(x, z.core.getY(), zz));
            if (f != null && z.contains(f)) return f;
        }
        return null;
    }

    private void moveTo(BlockPos p, double speed) {
        getNavigation().moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, speed);
    }

    /** Walks onto exactly that block (accuracy 0), or as close as the pathfinder gets. */
    private void pathTo(BlockPos p, double speed) {
        Path path = getNavigation().createPath(p, 0);
        if (path != null) getNavigation().moveTo(path, speed);
        else moveTo(p, speed);
    }

    /** Selftest: one routine step right now (the entity's own tick only runs it every 10 ticks). */
    public void debugWork(ServerLevel world, ShopZones.Zone z) { work(world, z); }

    /** Selftest only: what this janitor is doing. */
    public String debugState() {
        return "at=" + blockPosition().toShortString() + " target=" + (target == null ? "-" : target.toShortString())
                + " stand=" + (standSpot == null ? "-" : standSpot.toShortString()) + " work=" + work + " cleaned=" + cleaned
                + " skipped=" + skip.size() + " replans=" + replans + " navDone=" + getNavigation().isDone();
    }

    // ------------------------------------------------------------------ misc

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer sp && hand == InteractionHand.MAIN_HAND && talkCooldown <= 0) {
            talkCooldown = 60;
            NpcLines.say(this, sp, "janitor");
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
        nbt.putInt("Slot", slot);
        nbt.putLong("Home", home.asLong());
        nbt.putString("NpcTitle", npcTitle());
        nbt.putInt("NpcSkin", npcSkin());
        nbt.putInt("Cleaned", cleaned);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag nbt) {
        super.readAdditionalSaveData(nbt);
        if (nbt.hasUUID("Zone")) zoneId = nbt.getUUID("Zone");
        slot = nbt.getInt("Slot");
        home = BlockPos.of(nbt.getLong("Home"));
        entityData.set(TITLE, nbt.getString("NpcTitle"));
        entityData.set(SKIN, nbt.getInt("NpcSkin"));
        cleaned = nbt.getInt("Cleaned");
    }

    /** Chat message to nearby players, signed by the janitor. */
    public void announce(Component msg) {
        NpcLines.speak(this, msg);
    }
}
