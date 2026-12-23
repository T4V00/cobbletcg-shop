package dev.tcgshop.world.leveler;

import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.FtbChunksCompat;
import dev.tcgshop.item.GroundLevelerItem;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.lategame.park.ParkIndex;
import dev.tcgshop.luxury.house.MansionState;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.world.build.TickBuilder;
import dev.tcgshop.world.leveler.LevelerRules.Kind;
import dev.tcgshop.world.protect.ProtectedBoxes;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * 2.4.0: the Ground Leveler's work. First use = checks + outline; second use inside the outline (10 s) = start. The area is a
 * square around the used block and ends up flat at that block's height: natural ground and plants up to {@link #HEAD} blocks
 * above are removed (trees up to {@link #TREE}), holes up to {@link #DEPTH} deep are filled, and the top layer is the surface
 * block most of the area already has. Everything built, unknown or holding data (LevelerRules) refuses the whole job, and a
 * block of that sort placed while it runs is skipped. Nothing drops.
 * <p>
 * The work runs in TickBuilder (block and time budget per tick). Every cell is decided from what the world holds at that
 * moment, so a job resumed after a restart (LevelerState) just starts over and skips what is done. A use is spent when the
 * job is queued and given back when the job cannot be finished.
 */
public final class GroundLeveler {
    private GroundLeveler() {}

    public static final int HEAD = 24, TREE = 40, DEPTH = 16;
    private static final int PREVIEW_TICKS = 200, HOLD_TICKS = 8, MAX_QUEUED = 6;
    /** Neighbours hear about it (leaves decay, fluids move) but nothing drops. */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS;
    private static final DustParticleOptions OUTLINE = new DustParticleOptions(new Vector3f(0.35f, 0.85f, 1f), 1.4f);

    /** What a job would do. error = the reason it may not (everything else is then meaningless). */
    record Plan(@Nullable Component error, BlockState top, int dig, int fill, int turf, long[] logs) {
        static Plan no(String key, Object... args) {
            return new Plan(Component.translatable(key, args), Blocks.AIR.defaultBlockState(), 0, 0, 0, new long[0]);
        }
    }

    private static final class Preview {
        ServerLevel world;
        BlockPos center;
        int size;
        long until;
    }

    private static final Map<UUID, Preview> PREVIEWS = new HashMap<>();
    private static final Map<UUID, Long> LAST_CLICK = new HashMap<>();

    public static void register() {
        TickBuilder.register();
        ServerEvents.STARTED.register(server -> {
            for (ServerLevel w : server.getAllLevels())
                for (LevelerState.Record r : List.copyOf(LevelerState.get(w).jobs())) TickBuilder.submit(new Job(w, r));
        });
        ServerEvents.STOPPED.register(server -> {
            PREVIEWS.clear();
            LAST_CLICK.clear();
        });
        ServerEvents.TICK_END.register(GroundLeveler::tick);
        PlayerEvents.JOIN.register(GroundLeveler::giveOwed);
        PlayerEvents.LEAVE.register(p -> {
            PREVIEWS.remove(p.getUUID());
            LAST_CLICK.remove(p.getUUID());
        });
    }

    // ------------------------------------------------------------------ the tool

    private static void say(ServerPlayer p, ChatFormatting color, boolean bar, String key, Object... args) {
        p.displayClientMessage(Component.translatable(key, args).withStyle(color), bar);
    }

    public static void cycleSize(ServerPlayer p, ItemStack st) {
        if (held(p)) return;
        int size = LevelerRules.nextSize(GroundLevelerItem.size(st));
        GroundLevelerItem.setSize(st, size);
        PREVIEWS.remove(p.getUUID());
        say(p, ChatFormatting.AQUA, true, "tcgshop.leveler.size", size, size);
        p.playNotifySound(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.4f, 1.4f);
    }

    /** true = this click is only the use button being held down (vanilla repeats it every 4 ticks). */
    private static boolean held(ServerPlayer p) {
        long now = p.getServer().getTickCount();
        Long last = LAST_CLICK.put(p.getUUID(), now);
        return last != null && now >= last && now - last < HOLD_TICKS;
    }

    public static void click(ServerPlayer p, ItemStack st, BlockPos clicked) {
        if (held(p)) return;
        if (!mayUse(p)) {
            say(p, ChatFormatting.RED, true, "tcgshop.leveler.err_mode");
            return;
        }
        ServerLevel w = p.serverLevel();
        int size = GroundLevelerItem.size(st);
        long now = w.getServer().getTickCount();
        Preview v = PREVIEWS.get(p.getUUID());
        boolean confirm = v != null && v.world == w && v.size == size && now <= v.until
                && Math.abs(clicked.getX() - v.center.getX()) <= size / 2 && Math.abs(clicked.getZ() - v.center.getZ()) <= size / 2;
        BlockPos center = confirm ? v.center : ground(w, clicked);
        Plan plan = center == null ? Plan.no("tcgshop.leveler.err_ground") : plan(p, w, center, size);
        if (plan.error != null) {
            PREVIEWS.remove(p.getUUID());
            p.displayClientMessage(plan.error.copy().withStyle(ChatFormatting.RED), false);
            p.playNotifySound(SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.6f, 1f);
            return;
        }
        if (!confirm) {
            Preview n = new Preview();
            n.world = w;
            n.center = center;
            n.size = size;
            n.until = now + PREVIEW_TICKS;
            PREVIEWS.put(p.getUUID(), n);
            outline(p, n);
            say(p, ChatFormatting.AQUA, false, "tcgshop.leveler.preview", size, size, center.getY(), plan.dig, plan.fill);
            say(p, ChatFormatting.GRAY, false, "tcgshop.leveler.preview2");
            p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.4f, 0.8f);
            return;
        }
        PREVIEWS.remove(p.getUUID());
        start(w, p.getUUID(), center, size, plan);
        if (!p.isCreative()) GroundLevelerItem.setUses(st, GroundLevelerItem.usesLeft(st) - 1); // only now: the job is queued and saved
        say(p, ChatFormatting.GREEN, false, "tcgshop.leveler.started");
        w.playSound(null, center, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 1.2f, 0.7f);
    }

    static boolean mayUse(ServerPlayer p) {
        GameType m = p.gameMode.getGameModeForPlayer();
        return m != GameType.ADVENTURE && m != GameType.SPECTATOR && p.mayBuild() && p.isAlive();
    }

    static LevelerState.Record start(ServerLevel w, UUID owner, BlockPos center, int size, Plan plan) {
        LevelerState.Record r = new LevelerState.Record(UUID.randomUUID(), owner, center.immutable(), size, plan.top.getBlock(), plan.logs, new int[]{1});
        LevelerState.get(w).add(r);
        TickBuilder.submit(new Job(w, r));
        TcgShop.LOGGER.info("[leveler] {} levels {}x{} at {} in {}", owner, size, size, center.toShortString(), w.dimension().location());
        return r;
    }

    /** The ground block under the used one (through plants and trunks), or null. */
    @Nullable
    static BlockPos ground(ServerLevel w, BlockPos clicked) {
        BlockPos.MutableBlockPos m = clicked.mutable();
        for (int i = 0; i < TREE && m.getY() > w.getMinBuildHeight(); i++) {
            Kind k = LevelerRules.kindAt(w, m);
            if (k == Kind.GROUND || k == Kind.BUILT) return m.immutable();
            m.move(Direction.DOWN);
        }
        return null;
    }

    // ------------------------------------------------------------------ checks

    static AABB box(BlockPos c, int size) {
        int h = size / 2;
        return new AABB(c.getX() - h, c.getY() - DEPTH, c.getZ() - h, c.getX() + h + 1, c.getY() + HEAD + 1, c.getZ() + h + 1);
    }

    /** Everything that may refuse a job; then what it would do. */
    static Plan plan(ServerPlayer p, ServerLevel w, BlockPos c, int size) {
        AABB box = box(c, size);
        if (box.minY <= w.getMinBuildHeight() || c.getY() + TREE + 1 >= w.getMaxBuildHeight()) return Plan.no("tcgshop.leveler.err_height");
        int x0 = (int) box.minX, x1 = (int) box.maxX - 1, z0 = (int) box.minZ, z1 = (int) box.maxZ - 1;
        for (int cx = x0 - 1 >> 4; cx <= x1 + 1 >> 4; cx++)
            for (int cz = z0 - 1 >> 4; cz <= z1 + 1 >> 4; cz++)
                if (!w.getChunkSource().hasChunk(cx, cz)) return Plan.no("tcgshop.leveler.err_unloaded");
        for (LevelerState.Record r : allJobs(w.getServer())) if (r.owner().equals(p.getUUID())) return Plan.no("tcgshop.leveler.err_busy");
        if (TickBuilder.queued() >= MAX_QUEUED) return Plan.no("tcgshop.leveler.err_queue");
        // world border, other mods' protections, spawn protection
        for (int x = x0; ; x = Math.min(x + 4, x1)) {
            for (int z = z0; ; z = Math.min(z + 4, z1)) {
                BlockPos q = new BlockPos(x, c.getY(), z);
                if (!w.getWorldBorder().isWithinBounds(q) || !w.mayInteract(p, q)) return Plan.no("tcgshop.leveler.err_border");
                if (z == z1) break;
            }
            if (x == x1) break;
        }
        MinecraftServer server = w.getServer();
        int radius = server.getSpawnProtectionRadius();
        BlockPos spawn = w.getSharedSpawnPos();
        if (radius > 0 && server.isUnderSpawnProtection(w, spawn, p) && spawn.getX() - radius <= x1 && spawn.getX() + radius >= x0
                && spawn.getZ() - radius <= z1 && spawn.getZ() + radius >= z0) return Plan.no("tcgshop.leveler.err_border");
        // shops, mansions, builds, parks, protected structures, claims
        for (ShopZones.Zone z : ShopZones.get(w).all())
            if (!z.canManage(p.getUUID()) && z.box().intersects(box)) return Plan.no("tcgshop.leveler.err_shop", z.ownerName);
        for (MansionState.Record m : MansionState.get(w).all()) if (m.box().intersects(box)) return Plan.no("tcgshop.leveler.err_protected");
        if (TickBuilder.overlapsJob(w, box)) return Plan.no("tcgshop.leveler.err_busy_here");
        String dim = ParkIndex.dimId(w);
        for (ParkIndex.Zone pz : ParkIndex.all(server))
            if (pz.dim().equals(dim) && pz.box(w.getMinBuildHeight(), w.getMaxBuildHeight()).intersects(box)) return Plan.no("tcgshop.leveler.err_protected");
        for (ProtectedBoxes.Box b : ProtectedBoxes.near(w, box))
            if (b.kind() != ProtectedBoxes.Kind.SHOP_ZONE) return Plan.no("tcgshop.leveler.err_protected"); // shop zones: checked above
        if (!FtbChunksCompat.canEditBox(p, box)) return Plan.no("tcgshop.compat.ftb.claimed");
        // generated structures (villages, temples...): only the pieces near the surface being worked on count
        AABB surf = new AABB(box.minX, c.getY() - 2, box.minZ, box.maxX, box.maxY, box.maxZ);
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++)
                for (StructureStart s : w.structureManager().startsForStructure(new ChunkPos(cx, cz), st -> true))
                    for (StructurePiece piece : s.getPieces())
                        if (AABB.of(piece.getBoundingBox()).intersects(surf)) return Plan.no("tcgshop.leveler.err_structure");
        for (Entity e : w.getEntities((Entity) null, box, e -> e instanceof HangingEntity || e instanceof ArmorStand || e instanceof VehicleEntity))
            return Plan.no("tcgshop.leveler.err_entity", e.getDisplayName(), e.blockPosition().toShortString());
        return scan(w, c, size);
    }

    static List<LevelerState.Record> allJobs(MinecraftServer s) {
        List<LevelerState.Record> out = new ArrayList<>();
        for (ServerLevel w : s.getAllLevels()) out.addAll(LevelerState.get(w).jobs());
        return out;
    }

    /** Reads the area: what is in the way, what would be removed / filled, the surface block and the tree logs. */
    static Plan scan(ServerLevel w, BlockPos c, int size) {
        int h = size / 2, y0 = c.getY(), dig = 0, fill = 0, turf = 0;
        Map<Block, Integer> surfaces = new HashMap<>();
        LongOpenHashSet logs = new LongOpenHashSet();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = c.getX() - h; x <= c.getX() + h; x++)
            for (int z = c.getZ() - h; z <= c.getZ() + h; z++) {
                boolean surfaced = false;
                Kind above = Kind.AIR;
                for (int y = y0 + TREE; y >= y0 - DEPTH; y--) {
                    BlockState s = w.getBlockState(m.set(x, y, z));
                    Kind k = LevelerRules.kindAt(w, m);
                    if (y > y0 + HEAD) { // only trees are cut this high; what else is there stays
                        if (k == Kind.LOG) logs.add(m.asLong());
                        above = k;
                        continue;
                    }
                    if (y == y0 + HEAD) {
                        if (k == Kind.GROUND && above == Kind.GROUND) return Plan.no("tcgshop.leveler.err_tall", HEAD);
                        if (above == Kind.LIQUID) return Plan.no("tcgshop.leveler.err_water");
                    }
                    if (k == Kind.LOG) logs.add(m.asLong());
                    if (k == Kind.GROUND && !surfaced && y < y0 + HEAD) {
                        surfaced = true;
                        if (LevelerRules.surface(s)) surfaces.merge(s.getBlock(), 1, Integer::sum);
                    }
                    if (k == Kind.BUILT) return Plan.no("tcgshop.leveler.err_built", s.getBlock().getName(), m.toShortString());
                    if (y > y0) {
                        if (k != Kind.AIR) dig++;
                    } else if (y < y0) {
                        if (k == Kind.GROUND) break;
                        fill++;
                        if (y == y0 - DEPTH) return Plan.no("tcgshop.leveler.err_deep", DEPTH, m.toShortString());
                    } else if (k != Kind.GROUND) fill++;
                }
            }
        BlockPos bad = checkTrees(w, logs);
        if (bad != null) return Plan.no("tcgshop.leveler.err_built", w.getBlockState(bad).getBlock().getName(), bad.toShortString());
        Block top = surfaces.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElseGet(() -> biomeTop(w, c));
        BlockState t = top.defaultBlockState();
        for (int x = c.getX() - h; x <= c.getX() + h; x++)
            for (int z = c.getZ() - h; z <= c.getZ() + h; z++) {
                BlockState s = w.getBlockState(m.set(x, y0, z));
                if (LevelerRules.kind(s) == Kind.GROUND && !s.is(top)) turf++;
            }
        if (dig == 0 && fill == 0) return Plan.no("tcgshop.leveler.err_level");
        return new Plan(null, t, dig, fill, turf, logs.toLongArray());
    }

    private static Block biomeTop(ServerLevel w, BlockPos c) {
        if (w.dimension() == Level.END) return Blocks.END_STONE;
        if (w.dimensionType().ultraWarm()) return Blocks.NETHERRACK;
        var b = w.getBiome(c);
        if (b.is(BiomeTags.IS_BADLANDS)) return Blocks.RED_SAND;
        if (b.is(Biomes.DESERT) || b.is(BiomeTags.IS_BEACH)) return Blocks.SAND;
        if (b.is(Biomes.MUSHROOM_FIELDS)) return Blocks.MYCELIUM;
        return Blocks.GRASS_BLOCK;
    }

    /**
     * Logs are natural only as part of a tree: each connected group must touch natural leaves (or Nether fungus tops) and no
     * built block. Returns a log that is not, or null.
     */
    @Nullable
    static BlockPos checkTrees(ServerLevel w, LongOpenHashSet logs) {
        LongOpenHashSet seen = new LongOpenHashSet();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (long start : logs.toLongArray()) {
            if (!seen.add(start)) continue;
            LongArrayFIFOQueue q = new LongArrayFIFOQueue();
            q.enqueue(start);
            boolean leafy = false;
            int n = 0;
            while (!q.isEmpty() && n++ < 512) { // the tree may reach out of the area: follow it a bit, but only our cells are cut
                BlockPos at = BlockPos.of(q.dequeueLong());
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) continue;
                            m.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
                            if (!w.getChunkSource().hasChunk(m.getX() >> 4, m.getZ() >> 4)) continue;
                            BlockState s = w.getBlockState(m);
                            Kind k = LevelerRules.kindAt(w, m);
                            if (k == Kind.LOG) {
                                if (seen.add(m.asLong())) q.enqueue(m.asLong());
                            } else if (k == Kind.BUILT && Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 1 && !s.is(Blocks.BEE_NEST)) return at;
                            else if (s.getBlock() instanceof LeavesBlock || s.is(Blocks.NETHER_WART_BLOCK) || s.is(Blocks.WARPED_WART_BLOCK)
                                    || s.is(Blocks.SHROOMLIGHT)) leafy = true;
                        }
            }
            if (!leafy) return BlockPos.of(start);
        }
        return null;
    }

    // ------------------------------------------------------------------ preview

    private static void tick(MinecraftServer server) {
        if (PREVIEWS.isEmpty()) return;
        long now = server.getTickCount();
        if (now % 10 != 0) return;
        PREVIEWS.entrySet().removeIf(e -> {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null || now > e.getValue().until || p.level() != e.getValue().world) return true;
            outline(p, e.getValue());
            return false;
        });
    }

    private static void outline(ServerPlayer p, Preview v) {
        int h = v.size / 2;
        double x0 = v.center.getX() - h, z0 = v.center.getZ() - h, y = v.center.getY() + 1.15;
        for (int i = 0; i <= v.size; i++) {
            dot(p, v.world, x0 + i, y, z0);
            dot(p, v.world, x0 + i, y, z0 + v.size);
            if (i == 0 || i == v.size) continue;
            dot(p, v.world, x0, y, z0 + i);
            dot(p, v.world, x0 + v.size, y, z0 + i);
        }
        for (int i = 1; i <= 4; i++)
            for (int c = 0; c < 4; c++) dot(p, v.world, x0 + (c & 1) * v.size, y + i * 0.6, z0 + (c >> 1) * v.size);
    }

    private static void dot(ServerPlayer p, ServerLevel w, double x, double y, double z) {
        w.sendParticles(p, OUTLINE, true, x, y, z, 1, 0, 0, 0, 0);
    }

    // ------------------------------------------------------------------ the job

    private static final class Job implements TickBuilder.Job {
        final ServerLevel w;
        final LevelerState.Record r;
        final LongOpenHashSet logs;
        final BlockState top, under;
        /** 0 dams, 1 clear, 2 fill, 3 wait for fluids, then 0-2 once more (pass 1), done. */
        int phase, pass, cursor, waited;
        boolean wet;

        Job(ServerLevel w, LevelerState.Record r) {
            this.w = w;
            this.r = r;
            logs = new LongOpenHashSet(r.logs());
            top = r.top().defaultBlockState();
            under = LevelerRules.under(top);
        }

        @Override public String id() { return "leveler:" + r.id(); }
        @Override public ServerLevel world() { return w; }
        @Override public AABB box() { return GroundLeveler.box(r.center(), r.size()); }
        @Override public int maxAttempts() { return Math.max(1, 4 - r.attempts()[0]); }

        @Override
        public void retry() {
            r.attempts()[0]++;
            LevelerState.get(w).setDirty();
            phase = pass = cursor = waited = 0;
        }

        private void next(int p) {
            phase = p;
            cursor = 0;
        }

        @Override
        public boolean step(TickBuilder.Budget b) {
            int size = r.size(), layer = size * size, x0 = r.center().getX() - size / 2, z0 = r.center().getZ() - size / 2, y0 = r.center().getY();
            int sets = 0, checks = 0, max = b.maxSets();
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            if (phase == 2) lift(x0, z0, size, y0);
            while (sets < max && checks < max * 12) {
                if ((++checks & 63) == 0 && b.timeUp()) break;
                int c = cursor++;
                switch (phase) {
                    case 0 -> { // dams: rim cells next to outside fluid (the outside lake stays where it is)
                        if (c >= layer * HEAD) { next(1); continue; }
                        int x = c % size, z = c / size % size;
                        if (x != 0 && z != 0 && x != size - 1 && z != size - 1) continue;
                        m.set(x0 + x, y0 + 1 + c / layer, z0 + z);
                        if (dam(m, x, z, size) && open(m)) sets += set(m, damBlock(y0));
                    }
                    case 1 -> { // clear, top to bottom
                        if (c >= layer * TREE) { next(2); return false; } // the next step starts by lifting whoever stands in a hole
                        int x = c % size, z = c / size % size, y = TREE - c / layer;
                        m.set(x0 + x, y0 + y, z0 + z);
                        BlockState s = w.getBlockState(m);
                        if (s.isAir()) continue;
                        Kind k = LevelerRules.kindAt(w, m);
                        if (k == Kind.BUILT || k == Kind.LOG && !logs.contains(m.asLong())) continue;
                        if (y > HEAD && k != Kind.LOG && !(s.getBlock() instanceof LeavesBlock)) continue;
                        if (!s.getFluidState().isEmpty()) wet = true;
                        if (y <= HEAD && (x == 0 || z == 0 || x == size - 1 || z == size - 1) && dam(m, x, z, size)) {
                            wet = true;
                            if (!s.is(damBlock(y0).getBlock())) sets += set(m, damBlock(y0));
                            continue;
                        }
                        sets += set(m, Blocks.AIR.defaultBlockState());
                    }
                    case 2 -> { // one column: the hole from its floor up, then the surface block
                        if (c >= layer) {
                            if (pass > 0) return true;
                            next(3);
                            continue;
                        }
                        sets += column(m, x0 + c % size, z0 + c / size, y0);
                    }
                    default -> { // let water, lava and falling sand settle, then one more pass over everything
                        if (++waited < (wet ? 60 : 10)) return false;
                        pass = 1;
                        next(0);
                    }
                }
            }
            return false;
        }

        private int column(BlockPos.MutableBlockPos m, int x, int z, int y0) {
            int y = y0 - 1, sets = 0;
            while (y > y0 - DEPTH && open(m.set(x, y, z))) y--;
            for (y++; y < y0; y++) sets += set(m.set(x, y, z), y >= y0 - 3 ? under : LevelerRules.deep(under, y));
            m.set(x, y0, z);
            Kind k = LevelerRules.kindAt(w, m);
            if (k == Kind.BUILT || k == Kind.LOG && !logs.contains(m.asLong()) || w.getBlockState(m).is(top.getBlock())) return sets;
            return sets + set(m, top);
        }

        /** Air, fluid, plants and approved logs: may be replaced by ground. */
        private boolean open(BlockPos p) {
            Kind k = LevelerRules.kindAt(w, p);
            return k == Kind.AIR || k == Kind.LIQUID || k == Kind.VEGETATION || k == Kind.LOG && logs.contains(p.asLong());
        }

        private BlockState damBlock(int y0) {
            return LevelerRules.deep(under, y0);
        }

        private boolean dam(BlockPos p, int x, int z, int size) {
            return x == 0 && fluid(p.west()) || x == size - 1 && fluid(p.east()) || z == 0 && fluid(p.north()) || z == size - 1 && fluid(p.south());
        }

        /** First pass: only sources (what flows out of the area dries up by itself). Second pass: whatever still flows in. */
        private boolean fluid(BlockPos p) {
            FluidState f = w.getFluidState(p);
            return !f.isEmpty() && (pass > 0 || f.isSource());
        }

        private int set(BlockPos p, BlockState s) {
            return w.setBlock(p, s, FLAGS) ? 1 : 0;
        }

        /** Nobody is buried: living beings standing in a hole that is being filled are put on top of it. */
        private void lift(int x0, int z0, int size, int y0) {
            AABB hole = new AABB(x0, y0 - DEPTH, z0, x0 + size, y0 + 1, z0 + size);
            for (LivingEntity e : w.getEntitiesOfClass(LivingEntity.class, hole, e -> !e.isSpectator())) {
                BlockPos.MutableBlockPos m = e.blockPosition().mutable();
                boolean open = m.getY() <= y0;
                while (open && m.getY() <= y0) {
                    open = open(m);
                    m.move(Direction.UP);
                }
                if (open) e.teleportTo(e.getX(), y0 + 1.0, e.getZ());
            }
        }

        @Override
        public void finish(boolean ok) {
            LevelerState st = LevelerState.get(w);
            st.remove(r.id());
            ServerPlayer p = w.getServer().getPlayerList().getPlayer(r.owner());
            if (ok) {
                if (p != null) {
                    say(p, ChatFormatting.GREEN, false, "tcgshop.leveler.done", r.size(), r.size());
                    p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.2f);
                }
                return;
            }
            TcgShop.LOGGER.error("[leveler] job at {} of {} given up; its use is returned", r.center().toShortString(), r.owner());
            st.owe(r.owner());
            if (p != null) giveOwed(p);
        }
    }

    /** Returns the uses of jobs that could not be finished: onto a used tool, or as a tool with that many uses. */
    static void giveOwed(ServerPlayer p) {
        int n = 0;
        for (ServerLevel w : p.getServer().getAllLevels()) n += LevelerState.get(w).takeOwed(p.getUUID());
        if (n <= 0) return;
        say(p, ChatFormatting.GOLD, false, "tcgshop.leveler.refund");
        for (int i = 0; i < p.getInventory().getContainerSize() && n > 0; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!st.is(TcgItems.GROUND_LEVELER)) continue;
            int add = Math.min(n, GroundLevelerItem.USES - GroundLevelerItem.usesLeft(st));
            GroundLevelerItem.setUses(st, GroundLevelerItem.usesLeft(st) + add);
            n -= add;
        }
        while (n > 0) {
            ItemStack st = new ItemStack(TcgItems.GROUND_LEVELER);
            int uses = Math.min(n, GroundLevelerItem.USES);
            GroundLevelerItem.setUses(st, uses);
            n -= uses;
            p.getInventory().placeItemBackInInventory(st);
        }
    }
}
