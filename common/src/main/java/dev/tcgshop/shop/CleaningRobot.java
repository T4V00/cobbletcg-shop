package dev.tcgshop.shop;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.events.incident.IncidentModule;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;

/**
 * 1.3.5 (F2): the Cleaning Robot (50,000,000 at the Furniture Seller / phone Furniture app, category "shop").
 * <ul>
 *   <li><b>Where:</b> placed inside a shop its placer owns or is a partner of ({@link #placeProblem}); it keeps working only
 *       while that is true (a removed partner's robot goes idle).</li>
 *   <li><b>One per shop:</b> a second robot can't be placed in a shop that already has one loaded; if two still end up in the
 *       same shop (e.g. one was in an unloaded chunk, or the zone grew over another), only the oldest one (placed first)
 *       works and the other shows "spare" in its status. Buying several is allowed (one per shop).</li>
 *   <li><b>Timer:</b> every {@link CleanConfig#robotIntervalSeconds} REAL seconds (default 600 = 10 minutes), measured with
 *       the wall clock (System.currentTimeMillis) and driven by the server tick event, so /tick rate / freeze, lag and the
 *       day speed never change it. The next run is a saved timestamp on the robot: after a restart (or a chunk reload) it
 *       resumes from it, running at once when it is already due.</li>
 *   <li><b>Cleaning:</b> within 3 seconds (done by 2.5 s) it cleans EVERYTHING dirty in the whole zone, no pathing and no
 *       reach: every tracked dropping and graffiti (the ones in unloaded chunks are just forgotten: an untracked one removes
 *       itself on its next random tick), stray dropping / graffiti blocks nobody tracks, every floor-mess event incident
 *       (puddle, dirt, droppings, mess: counted as fixed, how = "robot"), then grime and bad smell go to 0 and every smelly
 *       customer inside is freshened. Lights, particles at each mess and sounds while it works.</li>
 *   <li><b>Display:</b> the block entity sends clients the time left (not the timestamp: clocks differ) and its state; the
 *       Manager Goggles show the countdown above the robot and in the goggles panel (client/render/CleaningRobotClient).</li>
 * </ul>
 */
public final class CleaningRobot {
    public static final int STATE_READY = 0, STATE_WORKING = 1, STATE_NO_SHOP = 2, STATE_SPARE = 3, STATE_DORMANT = 4;
    /** Everything is cleaned by this many ms after the start (the spec allows 3 s). */
    private static final long CLEAN_MS = 2_500L;

    public static final CleaningRobotBlock BLOCK = Registry.register(BuiltInRegistries.BLOCK, id(),
            new CleaningRobotBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(2.5f, 6f).sound(SoundType.METAL)
                    .noOcclusion().pushReaction(PushReaction.BLOCK).lightLevel(s -> s.getValue(CleaningRobotBlock.WORKING) ? 11 : 3)));
    public static final Item ITEM = Registry.register(BuiltInRegistries.ITEM, id(),
            new CleaningRobotBlock.RobotItem(BLOCK, new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    public static final BlockEntityType<CleaningRobotBlock.RobotEntity> BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(),
            BlockEntityType.Builder.of(CleaningRobotBlock.RobotEntity::new, BLOCK).build(null));

    /** Loaded robots (server / client), tracked from the block entity's setLevel / setRemoved. */
    private static final Set<CleaningRobotBlock.RobotEntity> SERVER = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Set<CleaningRobotBlock.RobotEntity> CLIENT = Collections.newSetFromMap(new IdentityHashMap<>());
    /**
     * 1.5.0: the server tick's copy of SERVER (same order as a fresh copy), rebuilt only after SERVER changed instead of a
     * new list every tick. Never mutated in place, so a robot (un)tracked during the loop is still safe and seen next tick.
     */
    private static CleaningRobotBlock.RobotEntity[] serverSnap = new CleaningRobotBlock.RobotEntity[0];
    private static boolean serverDirty;

    private CleaningRobot() {}

    private static ResourceLocation id() {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "cleaning_robot");
    }

    /** From CleanBlocks.init (TcgShop.init): registers the robot (class load) and its server tick. */
    public static void init() {
        ServerEvents.TICK_END.register(CleaningRobot::tick);
        ServerEvents.STOPPED.register(s -> {
            SERVER.clear();
            serverSnap = new CleaningRobotBlock.RobotEntity[0]; // 1.5.0: the tick copy must not keep the stopped world alive
            serverDirty = false;
        });
    }

    // ------------------------------------------------------------------ catalog / price

    /** Is this the robot (sold by the Furniture Seller / phone app at {@link #price})? */
    public static boolean isCatalog(ResourceLocation id) {
        return id != null && id.equals(id());
    }

    public static boolean isRobot(Item it) {
        return it == ITEM;
    }

    /** The robot's price (CleanConfig.robotPrice; a fixed itemPrices entry in tcgshop-economy.json overrides it). */
    public static long price() {
        return CleanConfig.INSTANCE.robotPrice;
    }

    // ------------------------------------------------------------------ tracking

    static void track(CleaningRobotBlock.RobotEntity be, boolean client) {
        if ((client ? CLIENT : SERVER).add(be) && !client) serverDirty = true; // 1.5.0: the server tick copy is rebuilt
    }

    /** Only from the side's own set (server thread / render thread: the two sets are never touched across threads). */
    static void untrack(CleaningRobotBlock.RobotEntity be, boolean client) {
        if ((client ? CLIENT : SERVER).remove(be) && !client) serverDirty = true;
        if (!client && SERVER.isEmpty()) serverSnap = new CleaningRobotBlock.RobotEntity[0]; // 1.5.0: don't keep removed ones (and their level) alive
    }

    /**
     * Client: the robots loaded in the current client level (render thread only). Entries of any other level are dropped:
     * a dimension change / world switch discards the old ClientLevel without calling setRemoved on its block entities.
     */
    public static java.util.Collection<CleaningRobotBlock.RobotEntity> clientRobots(@org.jetbrains.annotations.Nullable net.minecraft.world.level.Level current) {
        CLIENT.removeIf(b -> b.isRemoved() || b.getLevel() == null || b.getLevel() != current);
        return Collections.unmodifiableSet(CLIENT); // 1.4.0 (O, B6): a read-only view (same order), no copy; don't hold it across ticks
    }

    /** Client: forget every robot (on disconnect, render thread). */
    public static void clearClient() {
        CLIENT.clear();
    }

    // ------------------------------------------------------------------ placing

    private static long intervalMs() {
        return CleanConfig.INSTANCE.robotIntervalSeconds * 1000L;
    }

    /** Why the robot can't be placed there (null = it can). */
    @org.jetbrains.annotations.Nullable
    static Component placeProblem(ServerLevel w, BlockPos pos, ServerPlayer p) {
        ShopZones.Zone z = ShopZones.get(w).at(pos); // active shops only: a dormant shop (no core) is not a valid place
        if (z == null) return Component.translatable("tcgshop.robot.need_shop").withStyle(ChatFormatting.RED);
        if (!z.canManage(p.getUUID()) && !(p.isCreative() && p.hasPermissions(2)))
            return Component.translatable("tcgshop.robot.not_yours").withStyle(ChatFormatting.RED);
        for (CleaningRobotBlock.RobotEntity o : SERVER)
            if (!o.isRemoved() && o.getLevel() == w && z.contains(o.getBlockPos()))
                return Component.translatable("tcgshop.robot.one_per_shop").withStyle(ChatFormatting.RED);
        return null;
    }

    static void placed(ServerLevel w, CleaningRobotBlock.RobotEntity be, @org.jetbrains.annotations.Nullable LivingEntity placer) {
        long now = System.currentTimeMillis();
        if (placer != null) {
            be.owner = placer.getUUID();
            be.ownerName = placer.getName().getString();
            // a creative op placing it in a shop they don't manage: it works for that shop's owner
            ShopZones.Zone z = ShopZones.get(w).at(be.getBlockPos());
            if (z != null && !z.canManage(placer.getUUID())) {
                be.owner = z.owner;
                be.ownerName = z.ownerName == null ? "" : z.ownerName;
            }
        }
        be.placedAt = now;
        be.nextRun = now + intervalMs();
        be.sentState = -1;
        be.setChanged();
        if (placer instanceof ServerPlayer sp)
            sp.displayClientMessage(Component.translatable("tcgshop.robot.placed", clock(intervalMs())).withStyle(ChatFormatting.AQUA), false);
        w.playSound(null, be.getBlockPos(), SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.6f, 1.8f);
    }

    // ------------------------------------------------------------------ state

    /** Milliseconds left before the next cleaning. */
    static long leftMs(CleaningRobotBlock.RobotEntity be, long now) {
        if (be.job != null) return 0;
        return be.nextRun <= 0 ? intervalMs() : Math.max(0, be.nextRun - now);
    }

    private static int state(ServerLevel w, CleaningRobotBlock.RobotEntity be, @org.jetbrains.annotations.Nullable ShopZones.Zone z) {
        if (be.job != null) return STATE_WORKING;
        if (z == null) { // ShopZones.at sees active shops only: a dormant one (core picked up) is in dormant()
            for (ShopZones.Zone d : ShopZones.get(w).dormant())
                if (d.contains(be.getBlockPos()) && be.owner != null && d.canManage(be.owner)) return STATE_DORMANT;
            return STATE_NO_SHOP;
        }
        if (be.owner == null || !z.canManage(be.owner)) return STATE_NO_SHOP;
        if (z.dormant) return STATE_DORMANT;
        return primary(w, z) == be ? STATE_READY : STATE_SPARE;
    }

    /** The robot that works in z: the oldest working-eligible one loaded there. */
    private static CleaningRobotBlock.RobotEntity primary(ServerLevel w, ShopZones.Zone z) {
        CleaningRobotBlock.RobotEntity best = null;
        for (CleaningRobotBlock.RobotEntity o : SERVER) {
            if (o.isRemoved() || o.getLevel() != w || o.owner == null || !z.contains(o.getBlockPos()) || !z.canManage(o.owner)) continue;
            if (best == null || o.placedAt < best.placedAt
                    || (o.placedAt == best.placedAt && o.getBlockPos().asLong() < best.getBlockPos().asLong())) best = o;
        }
        return best;
    }

    /** A click on the robot: its status. */
    static void status(ServerPlayer p, CleaningRobotBlock.RobotEntity be) {
        if (!(be.getLevel() instanceof ServerLevel w)) return;
        ShopZones.Zone z = ShopZones.get(w).at(be.getBlockPos());
        int st = state(w, be, z);
        Component msg = switch (st) {
            case STATE_WORKING -> Component.translatable("tcgshop.robot.status_working").withStyle(ChatFormatting.AQUA);
            case STATE_NO_SHOP -> Component.translatable("tcgshop.robot.status_no_shop", be.ownerName).withStyle(ChatFormatting.RED);
            case STATE_SPARE -> Component.translatable("tcgshop.robot.status_spare").withStyle(ChatFormatting.YELLOW);
            case STATE_DORMANT -> Component.translatable("tcgshop.robot.status_dormant").withStyle(ChatFormatting.YELLOW);
            default -> Component.translatable("tcgshop.robot.status", clock(leftMs(be, System.currentTimeMillis())), be.cleaned)
                    .withStyle(ChatFormatting.AQUA);
        };
        p.displayClientMessage(msg, true);
    }

    /** "m:ss" (or "h:mm:ss") of a duration, rounded up to the second. */
    public static String clock(long ms) {
        long s = (Math.max(0, ms) + 999) / 1000;
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, sec) : String.format(java.util.Locale.ROOT, "%d:%02d", m, sec);
    }

    // ------------------------------------------------------------------ server tick (every tick, wall clock)

    /** 1.5.0: SERVER as the tick walks it: copied only when the set changed (was a new ArrayList every tick). */
    private static CleaningRobotBlock.RobotEntity[] tickCopy() {
        if (serverDirty) {
            serverSnap = SERVER.toArray(new CleaningRobotBlock.RobotEntity[0]);
            serverDirty = false;
        }
        return serverSnap;
    }

    /** 1.5.0, for the selftest: the tick copy equals a fresh copy of SERVER (same entries, same order). */
    static boolean tickCopyMatches() {
        return java.util.Arrays.asList(tickCopy()).equals(new ArrayList<>(SERVER));
    }

    private static void tick(MinecraftServer server) {
        if (SERVER.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (CleaningRobotBlock.RobotEntity be : tickCopy()) {
            if (be.isRemoved() || !(be.getLevel() instanceof ServerLevel w) || w.getServer() != server) continue;
            try {
                if (be.job != null) stepJob(w, be, now);
                else if (now - be.lastStep >= 500 || now < be.lastStep) {
                    be.lastStep = now;
                    evaluate(w, be, now);
                }
            } catch (Exception e) {
                be.job = null;
                be.nextRun = now + intervalMs(); // don't retry (and log) the same failure every 0.5 s
                be.setChanged();
                be.sentState = -1;
                try {
                    setWorking(w, be, false);
                } catch (Exception ignored) {
                }
                TcgShop.LOGGER.error("[robot] cleaning robot at {} failed", be.getBlockPos(), e);
            }
        }
    }

    private static void evaluate(ServerLevel w, CleaningRobotBlock.RobotEntity be, long now) {
        long iv = intervalMs();
        // not scheduled yet, or further away than one interval (shorter interval in the config, clock set back): reschedule
        if (be.nextRun <= 0 || be.nextRun - now > iv) {
            be.nextRun = now + iv;
            be.setChanged();
            be.sentState = -1; // clients get the new time left
        }
        // a job lost mid-way (chunk unload, server stop) leaves WORKING=true saved: switch the light off
        if (be.job == null && be.getBlockState().is(BLOCK) && be.getBlockState().getValue(CleaningRobotBlock.WORKING)) setWorking(w, be, false);
        ShopZones.Zone z = ShopZones.get(w).at(be.getBlockPos());
        int st = state(w, be, z);
        if (now >= be.nextRun) {
            if (st == STATE_READY) {
                start(w, be, z, now);
                st = STATE_WORKING;
            } else { // idle robots don't pile up a cleaning: the countdown simply starts over
                be.nextRun = now + iv;
                be.setChanged();
                be.sentState = -1;
            }
        }
        if (st != be.sentState) {
            be.sentState = st;
            sendUpdate(w, be);
        }
    }

    private static void sendUpdate(ServerLevel w, CleaningRobotBlock.RobotEntity be) {
        BlockState s = be.getBlockState();
        w.sendBlockUpdated(be.getBlockPos(), s, s, 3);
    }

    private static void setWorking(ServerLevel w, CleaningRobotBlock.RobotEntity be, boolean on) {
        BlockState s = w.getBlockState(be.getBlockPos());
        if (s.is(BLOCK) && s.getValue(CleaningRobotBlock.WORKING) != on) w.setBlock(be.getBlockPos(), s.setValue(CleaningRobotBlock.WORKING, on), 3);
    }

    // ------------------------------------------------------------------ the 3-second clean-up

    private static final int POOP = 0, GRAFFITI = 1, INCIDENT = 2, STRAY = 3;

    /** One running clean-up: what to clean (position -> kind) and how far it got. */
    static final class Job {
        final UUID zone;
        final long start;
        final List<long[]> targets = new ArrayList<>();
        int done, cleaned;

        Job(UUID zone, long start) {
            this.zone = zone;
            this.start = start;
        }
    }

    private static void start(ServerLevel w, CleaningRobotBlock.RobotEntity be, ShopZones.Zone z, long now) {
        Job job = new Job(z.id, now);
        Map<Long, Integer> t = new LinkedHashMap<>();
        for (long l : new ArrayList<>(z.poops)) t.put(l, POOP);
        for (long l : new ArrayList<>(z.graffiti)) t.putIfAbsent(l, GRAFFITI);
        for (BlockPos p : IncidentModule.floorDirtSpots(w, z)) t.putIfAbsent(p.asLong(), INCIDENT);
        for (long l : strays(w, z)) t.putIfAbsent(l, STRAY);
        t.forEach((pos, kind) -> job.targets.add(new long[]{pos, kind}));
        be.job = job;
        setWorking(w, be, true);
        BlockPos at = be.getBlockPos();
        w.playSound(null, at, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.8f, 1.7f);
        w.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 16, 0.35, 0.3, 0.35, 0.05);
        notify(w, z, Component.translatable("tcgshop.robot.started").withStyle(ChatFormatting.AQUA));
    }

    /** Droppings / graffiti blocks in the zone that nobody tracks (loaded chunks only; palette check skips clean sections). */
    private static List<Long> strays(ServerLevel w, ShopZones.Zone z) {
        List<Long> out = new ArrayList<>();
        AABB b = z.box();
        int x0 = (int) Math.floor(b.minX), x1 = (int) Math.ceil(b.maxX) - 1, y0 = (int) Math.floor(b.minY), y1 = (int) Math.ceil(b.maxY) - 1;
        int z0 = (int) Math.floor(b.minZ), z1 = (int) Math.ceil(b.maxZ) - 1;
        Predicate<BlockState> mess = s -> s.is(CleanBlocks.POOP) || s.is(CleanBlocks.GRAFFITI);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                LevelChunk ch = w.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) continue;
                for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                    int idx = ch.getSectionIndexFromSectionY(sy);
                    if (idx < 0 || idx >= ch.getSections().length) continue;
                    LevelChunkSection sec = ch.getSection(idx);
                    if (sec.hasOnlyAir() || !sec.maybeHas(mess)) continue;
                    int ax = Math.max(x0, cx << 4), bx = Math.min(x1, (cx << 4) + 15);
                    int ay = Math.max(y0, sy << 4), by = Math.min(y1, (sy << 4) + 15);
                    int az = Math.max(z0, cz << 4), bz = Math.min(z1, (cz << 4) + 15);
                    for (int x = ax; x <= bx; x++)
                        for (int y = ay; y <= by; y++)
                            for (int zz = az; zz <= bz; zz++)
                                if (mess.test(sec.getBlockState(x & 15, y & 15, zz & 15))) out.add(m.set(x, y, zz).asLong());
                }
            }
        return out;
    }

    private static void stepJob(ServerLevel w, CleaningRobotBlock.RobotEntity be, long now) {
        Job job = be.job;
        ShopZones.Zone z = ShopZones.get(w).byId(job.zone);
        if (z == null) { // the shop vanished mid-job
            be.job = null;
            setWorking(w, be, false);
            be.nextRun = now + intervalMs();
            be.setChanged();
            be.sentState = -1;
            return;
        }
        double frac = now < job.start ? 1 : Math.min(1, (now - job.start) / (double) CLEAN_MS);
        int want = (int) Math.ceil(frac * job.targets.size());
        while (job.done < Math.min(want, job.targets.size())) {
            long[] t = job.targets.get(job.done++);
            if (clean(w, z, BlockPos.of(t[0]), (int) t[1], job.cleaned < 12)) job.cleaned++;
        }
        BlockPos at = be.getBlockPos();
        if (w.getGameTime() % 4 == 0)
            w.sendParticles(ParticleTypes.BUBBLE_POP, at.getX() + 0.5, at.getY() + 0.9, at.getZ() + 0.5, 4, 0.4, 0.3, 0.4, 0.02);
        if (frac >= 1 && job.done >= job.targets.size()) finish(w, be, z, job, now);
    }

    /** Cleans one mess (true = something was cleaned). fx = particles and sound (only the first few, not to spam). */
    private static boolean clean(ServerLevel w, ShopZones.Zone z, BlockPos p, int kind, boolean fx) {
        boolean loaded = w.hasChunkAt(p);
        boolean did;
        switch (kind) {
            case POOP -> {
                if (loaded) {
                    did = w.getBlockState(p).is(CleanBlocks.POOP);
                    Cleanliness.removePoop(w, z, p);
                } else { // never load chunks: forget it (the untracked block removes itself on a random tick)
                    did = z.poops.remove(p.asLong());
                    z.naturalPoops.remove(p.asLong());
                }
            }
            case GRAFFITI -> {
                if (loaded) {
                    did = w.getBlockState(p).is(CleanBlocks.GRAFFITI);
                    Cleanliness.removeGraffiti(w, z, p);
                } else did = z.graffiti.remove(p.asLong());
            }
            case INCIDENT -> did = loaded && IncidentModule.fixByRobot(w, p);
            default -> {
                BlockState s = loaded ? w.getBlockState(p) : null;
                did = s != null && (s.is(CleanBlocks.POOP) || s.is(CleanBlocks.GRAFFITI));
                if (did) w.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        if (did && loaded) {
            w.sendParticles(ParticleTypes.POOF, p.getX() + 0.5, p.getY() + 0.3, p.getZ() + 0.5, 6, 0.25, 0.15, 0.25, 0.01);
            w.sendParticles(ParticleTypes.BUBBLE_POP, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.02);
            if (fx) w.playSound(null, p, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 0.7f, 1.2f + w.random.nextFloat() * 0.4f);
        }
        return did;
    }

    private static void finish(ServerLevel w, CleaningRobotBlock.RobotEntity be, ShopZones.Zone z, Job job, long now) {
        int fresh = 0;
        for (CustomerEntity c : w.getEntitiesOfClass(CustomerEntity.class, z.box(), c -> c.isAlive() && c.isSmelly() && z.contains(c.blockPosition()))) {
            c.deodorize(null, false);
            fresh++;
        }
        boolean wasDirty = z.smell > 0 || z.grime > 0;
        z.smell = 0;
        z.grime = 0;
        Cleanliness.prune(w, z);
        z.floorDirt = IncidentModule.floorDirt(w, z);
        ShopZones.get(w).setDirty();
        be.cleaned += job.cleaned;
        be.job = null;
        be.nextRun = now + intervalMs();
        be.setChanged();
        setWorking(w, be, false);
        be.sentState = STATE_READY;
        sendUpdate(w, be);
        BlockPos at = be.getBlockPos();
        w.playSound(null, at, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0f, 1.4f);
        w.playSound(null, at, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.5f, 1.9f);
        w.sendParticles(ParticleTypes.HAPPY_VILLAGER, at.getX() + 0.5, at.getY() + 1.1, at.getZ() + 0.5, 10, 0.4, 0.3, 0.4, 0.02);
        Component msg = job.cleaned > 0 || fresh > 0 || wasDirty
                ? Component.translatable("tcgshop.robot.done", job.cleaned, clock(intervalMs())).withStyle(ChatFormatting.GREEN)
                : Component.translatable("tcgshop.robot.done_clean", clock(intervalMs())).withStyle(ChatFormatting.GREEN);
        for (ServerPlayer p : notify(w, z, msg)) ShopServer.syncZones(p); // the goggles' cleanliness bar
    }

    /** Action-bar message to the shop's managers in or near it; returns them. */
    private static List<ServerPlayer> notify(ServerLevel w, ShopZones.Zone z, Component msg) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : w.players()) {
            if (!z.canManage(p.getUUID())) continue;
            if (!z.contains(p.blockPosition()) && p.distanceToSqr(z.core.getCenter()) > 64 * 64) continue;
            p.displayClientMessage(msg, true);
            out.add(p);
        }
        return out;
    }
}
