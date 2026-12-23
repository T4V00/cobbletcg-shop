package dev.tcgshop.luxury.house;

import dev.tcgshop.TcgShop;
import dev.tcgshop.luxury.LuxuryConfig;
import dev.tcgshop.luxury.StatueBlock;
import dev.tcgshop.luxury.StatuePartBlock;
import dev.tcgshop.luxury.StatuePieceBlock;
import dev.tcgshop.luxury.StatueTier;
import dev.tcgshop.shop.ShopDisplayBlock;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.world.build.TickBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Mansion construction, spread over many ticks (in-memory queue, one build is handled at a time):
 *  0. clear, top to bottom, whatever is in the way above the ground, and dig out the design's explicit AIR cells below
 *     it (the cellar and its stairwell; the subsoil is left alone) (without neighbor updates: nothing falls or breaks);
 *  1. foundations: fill gaps under the estate with dirt/stone (up to 7 blocks deep);
 *  2. structure bottom to top (with shape updates: stairs, fences and glass panes connect);
 *  3. decoration in design order (furniture, carpets, lanterns, water, beds, doors...);
 *  4. resident Pokémon;  5. done.
 * Each tick places at most {@code mansionBlocksPerTick} blocks and spends at most ~10 ms (less if the server is already
 * under load). The estate's chunks are kept loaded with a dedicated ticket while the build lasts. A block that
 * fails (a block from another mod that throws when placed...) is logged and skipped: it does not stop the build. If something
 * serious brings down the whole build, it is put back in the queue (from the start, skipping what is already fine) without
 * waiting for a restart. If the server stops midway nothing bad happens: the build is marked unfinished in {@link MansionState}
 * and resumes on the next startup. At most {@link #MAX_ATTEMPTS} attempts; after that, an op can use
 * {@code /tcgshop debug mansion resume|remove <dueño>}.
 * <p>
 * 1.9.0: the queue, per-tick budget, chunk tickets and retries now live in {@link TickBuilder} (shared with the prefab
 * shops); this class keeps its phases, records and public API and runs as a TickBuilder job.
 * <p>
 * 1.4.0 (M), rebuilds and resumes are safe for what the design itself placed:
 *  · phase 0 keeps every block that already matches the design's decoration (a chest keeps its contents, a display its
 *    cards, a statue stays whole) and the pieces of a statue that matches the design;
 *  · a luxury statue in the way is never cleared piece by piece (that used to break it and drop a free statue item):
 *    the 0.9.5 design's own statues of an estate rebuilt with the new design are removed silently (the new design
 *    brings its own), anything else is broken whole and dropped as its item;
 *  · each design statue is handed over once ({@link MansionState.Record#statueMask}): if the owner later takes one
 *    away, a rebuild doesn't make a new one;
 *  · chests and barrels get the welcome loot ({@code tcgshop:chests/mansion_<kind>}, rolled right away so a full chest
 *    blocks a later rebuild like any other) only on the owner's first build ({@link MansionState#hadLoot}).
 */
public final class MansionBuilder {
    /** Build attempts (serious failures + resumes on startup) before giving up. */
    public static final int MAX_ATTEMPTS = 5;
    /** Failed blocks in a build before treating it as broken (something is very wrong if that many fail). */
    private static final int MAX_BLOCK_ERRORS = 2000;
    /** Edge foundations go down until they reach solid ground, at most this many blocks below Y_MIN. */
    static final int EDGE_FILL_EXTRA = 24;
    /** 1.9.0: the mansion builds queued in TickBuilder (for busy / running / the MAX_JOBS limit). */
    private static final List<Job> JOBS = new ArrayList<>();

    private MansionBuilder() {}

    /** 1.9.0: a mansion build is a TickBuilder job (the shared queue owns the tick loop, budget and chunk tickets). */
    private static final class Job implements TickBuilder.Job {
        final ServerLevel world;
        final MansionState.Record rec;
        final MansionDesign design;
        final MansionPlan plan;
        List<MansionDesign.Deco> decor;
        final Map<BlockState, BlockState> rotated = new HashMap<>();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int phase, cursor, lastPct = -1, errors;
        /** Design generation the estate had before this job (0.9.5 statues to replace) and the loot decision. */
        final int fromVersion;
        boolean lootPending;
        /** Record attempts when the job was queued: TickBuilder gives up after MAX_ATTEMPTS - this + 1 failures. */
        final int startAttempts;

        Job(ServerLevel world, MansionState.Record rec, MansionDesign design) {
            this(world, rec, design, rec.designVersion);
        }

        Job(ServerLevel world, MansionState.Record rec, MansionDesign design, int fromVersion) {
            this.world = world;
            this.rec = rec;
            this.design = design;
            this.plan = rec.plan();
            this.fromVersion = fromVersion;
            this.startAttempts = rec.attempts;
            reset();
        }

        /** Fresh cursors (a new job used to be created on retry; 1.9.0: the same job starts over). */
        void reset() {
            decor = new ArrayList<>(design.decor());
            phase = 0;
            cursor = 0;
            lastPct = -1;
            errors = 0;
            // rec.designVersion is only bumped when the build reaches phase 4: until then it keeps the generation the
            // estate had, so a resume after a restart still knows which old statues are the estate's own
            lootPending = LuxuryConfig.INSTANCE.mansionChestLoot && !rec.lootGiven && !hadLoot(world.getServer(), rec.owner);
        }

        @Override
        public String id() {
            return "mansion:" + rec.id;
        }

        @Override
        public ServerLevel world() {
            return world;
        }

        @Override
        public AABB box() {
            return plan.box();
        }

        @Override
        public boolean step(TickBuilder.Budget b) {
            return MansionBuilder.step(this, b);
        }

        @Override
        public void finish(boolean ok) {
            if (!ok) TcgShop.LOGGER.error("[mansion] {}'s build gave up after {} attempts", rec.ownerName, rec.attempts);
            MansionBuilder.finish(this, ok);
        }

        @Override
        public int maxAttempts() {
            return MAX_ATTEMPTS - startAttempts + 1;
        }

        /** Serious failure: the build goes back into the queue (at the end) without waiting for a restart. */
        @Override
        public void retry() {
            rec.attempts++;
            MansionState.get(world).setDirty();
            reset();
            TcgShop.LOGGER.warn("[mansion] {}'s build goes back into the queue (attempt {})", rec.ownerName, rec.attempts);
            ServerPlayer owner = world.getServer().getPlayerList().getPlayer(rec.owner);
            if (owner != null) owner.displayClientMessage(Component.translatable("tcgshop.mansion.retrying", rec.attempts).withStyle(ChatFormatting.YELLOW), false);
        }
    }

    /** Has that owner's mansion (in any world) already had the welcome loot? */
    static boolean hadLoot(MinecraftServer server, java.util.UUID owner) {
        for (ServerLevel w : server.getAllLevels()) if (MansionState.get(w).hadLoot(owner)) return true;
        return false;
    }

    /** Does that player have a build in progress? */
    public static boolean busy(java.util.UUID owner) {
        for (Job j : JOBS) if (j.rec.owner.equals(owner)) return true;
        return false;
    }

    public static int queued() {
        return JOBS.size();
    }

    /** Adds the build to the queue. */
    static void start(ServerLevel world, MansionState.Record rec, MansionDesign design) {
        Job j = new Job(world, rec, design);
        JOBS.add(j);
        TickBuilder.register(); // 1.9.0: idempotent; the shared queue ticks every build
        TickBuilder.submit(j);
    }

    /** On server stop: the queue is forgotten (chunk tickets go away with the server; TickBuilder clears itself). */
    static void clear() {
        JOBS.clear();
    }

    /** On startup: resumes builds that were left unfinished. */
    static void resumeAll(MinecraftServer server) {
        for (ServerLevel w : server.getAllLevels()) {
            MansionState st = MansionState.get(w);
            for (MansionState.Record r : st.all()) {
                if (r.done || r.attempts >= MAX_ATTEMPTS) continue;
                r.attempts++;
                st.setDirty();
                try {
                    start(w, r, MansionDesign.generate(r.seed));
                    TcgShop.LOGGER.info("[mansion] resuming {}'s build at {} (attempt {})", r.ownerName, r.origin, r.attempts);
                } catch (Throwable t) {
                    TcgShop.LOGGER.error("[mansion] could not resume {}'s build", r.ownerName, t);
                }
            }
        }
    }

    /** Op command: re-queues that record's build (repairs whatever is missing). false if it is already running. */
    static boolean requeue(ServerLevel world, MansionState.Record rec) {
        if (running(rec)) return false;
        MansionDesign design = MansionDesign.generate(rec.seed);
        if (rec.designVersion != MansionDesign.VERSION) MansionPokemon.remapHomes(rec, design, rec.plan());
        rec.done = false;
        rec.attempts = 1;
        MansionState.get(world).setDirty();
        start(world, rec, design);
        return true;
    }

    /** Op command: removes that record's build from the queue (if it was running). */
    static void cancel(MansionState.Record rec) {
        for (Iterator<Job> it = JOBS.iterator(); it.hasNext(); ) {
            Job j = it.next();
            if (!j.rec.id.equals(rec.id)) continue;
            it.remove();
            TickBuilder.cancel(j.id()); // releases its chunk tickets
        }
    }

    static boolean running(MansionState.Record rec) {
        for (Job j : JOBS) if (j.rec.id.equals(rec.id)) return true;
        return false;
    }

    private static void finish(Job job, boolean ok) {
        JOBS.remove(job);
        MansionState st = MansionState.get(job.world);
        if (ok) job.rec.done = true;
        st.setDirty();
        ServerPlayer owner = job.world.getServer().getPlayerList().getPlayer(job.rec.owner);
        if (owner == null) return;
        if (ok) {
            owner.displayClientMessage(Component.translatable("tcgshop.mansion.done").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
            owner.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
        } else {
            owner.displayClientMessage(Component.translatable("tcgshop.mansion.failed").withStyle(ChatFormatting.RED), false);
        }
    }

    /** One tick of work. true = build finished. */
    private static boolean step(Job job, TickBuilder.Budget budget) {
        int maxSets = budget.maxSets(), maxChecks = maxSets * 12;
        long deadline = budget.deadlineNanos();
        int sets = 0, checks = 0;
        ServerLevel w = job.world;
        final int layer = MansionDesign.W * MansionDesign.D;
        int iter = 0;
        while (sets < maxSets && checks < maxChecks) {
            if ((++iter & 63) == 0 && System.nanoTime() > deadline) break;
            try {
            switch (job.phase) {
                case 0 -> { // clear, top to bottom: above the ground, and the design's explicit AIR cells below it (cellar)
                    int total = MansionDesign.H * layer;
                    if (job.cursor >= total) { next(job); continue; }
                    int c = job.cursor++;
                    int y = MansionDesign.Y_MAX - c / layer, rem = c % layer, z = rem / MansionDesign.W, x = rem % MansionDesign.W;
                    checks++;
                    short v = job.design.cell(x, y, z);
                    if (v > MansionDesign.AIR) continue; // structure goes there: replaced later
                    if (y < 0 && v != MansionDesign.AIR) continue; // subsoil (KEEP): left alone
                    job.plan.world(x, y, z, job.pos);
                    BlockState cur = w.getBlockState(job.pos);
                    if (!cur.isAir()) {
                        if (keep(job, x, y, z, cur)) continue; // already what the design wants there
                        if (isStatue(cur)) {
                            clearStatue(job, job.pos.immutable(), cur);
                            sets++;
                            if (w.getBlockState(job.pos).isAir()) continue;
                        }
                        w.setBlock(job.pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                        sets++;
                    }
                }
                case 1 -> { // foundations: fill gaps under the grass layer
                    if (job.cursor >= layer) { next(job); continue; }
                    int c = job.cursor++;
                    int z = c / MansionDesign.W, x = c % MansionDesign.W;
                    boolean firm = false;
                    for (int y = -2; y >= MansionDesign.Y_MIN; y--) {
                        checks++;
                        if (job.design.cell(x, y, z) != MansionDesign.KEEP) continue; // placed by the structure
                        job.plan.world(x, y, z, job.pos);
                        int r = fillCell(w, job.pos, y >= -4 ? Blocks.DIRT : Blocks.STONE);
                        if (r < 0) { firm = true; break; }
                        sets += r;
                    }
                    // edges: over a ravine, a cliff or a cave keep going down to solid ground so that
                    // the estate isn't left hanging with its sides exposed
                    boolean edge = x == 0 || z == 0 || x == MansionDesign.W - 1 || z == MansionDesign.D - 1;
                    if (!firm && edge) {
                        for (int y = MansionDesign.Y_MIN - 1; y >= MansionDesign.Y_MIN - EDGE_FILL_EXTRA; y--) {
                            checks++;
                            job.plan.world(x, y, z, job.pos);
                            if (job.pos.getY() < w.getMinBuildHeight()) break;
                            int r = fillCell(w, job.pos, Blocks.STONE);
                            if (r < 0) break;
                            sets += r;
                        }
                    }
                }
                case 2 -> { // structure, bottom to top
                    int total = MansionDesign.H * layer;
                    if (job.cursor >= total) { next(job); continue; }
                    int c = job.cursor++;
                    int y = MansionDesign.Y_MIN + c / layer, rem = c % layer, z = rem / MansionDesign.W, x = rem % MansionDesign.W;
                    short v = job.design.cell(x, y, z);
                    if (v <= MansionDesign.AIR) continue;
                    checks++;
                    BlockState target = rotate(job, job.design.stateOf(v));
                    job.plan.world(x, y, z, job.pos);
                    BlockState cur = w.getBlockState(job.pos);
                    if (cur != target) {
                        if (isStatue(cur)) clearStatue(job, job.pos.immutable(), cur); // whole, never piece by piece
                        w.setBlock(job.pos, target, Block.UPDATE_CLIENTS);
                        sets++;
                    }
                }
                case 3 -> { // decoration
                    if (job.cursor >= job.decor.size()) { next(job); continue; }
                    MansionDesign.Deco d = job.decor.get(job.cursor++);
                    checks++;
                    BlockState target = rotate(job, d.state());
                    BlockPos p = job.plan.world(d.x(), d.y(), d.z());
                    job.pos.set(p); // for the log if it fails
                    BlockState cur = w.getBlockState(p);
                    if (d.statue() >= 0) { // a design statue: handed over once, never rebuilt after the owner took it
                        int bit = 1 << d.statue();
                        if (cur == target) {
                            w.scheduleTick(p, target.getBlock(), 1); // StatueBlock.repair fills any missing piece
                        } else if ((job.rec.statueMask & bit) == 0 && cur.canBeReplaced()) {
                            w.setBlock(p, target, Block.UPDATE_CLIENTS);
                            sets++;
                            placedHook(job, p, target);
                        } else continue;
                        if ((job.rec.statueMask & bit) == 0) {
                            job.rec.statueMask |= bit;
                            MansionState.get(w).setDirty();
                        }
                        continue;
                    }
                    if (cur == target) continue;
                    w.setBlock(p, target, Block.UPDATE_CLIENTS);
                    sets++;
                    if (d.hook()) placedHook(job, p, target);
                    if (d.loot() != null && job.lootPending) fillLoot(job, p, d.loot());
                }
                case 4 -> { // residents (a failure here doesn't break the build: the house is already done)
                    if (job.rec.designVersion != MansionDesign.VERSION) { // before the legendary: it goes to the new shrine
                        job.rec.designVersion = MansionDesign.VERSION;
                        MansionState.get(w).setDirty();
                    }
                    if (job.lootPending && !job.rec.lootGiven) {
                        job.rec.lootGiven = true;
                        MansionState.get(w).markLoot(job.rec.owner);
                        MansionState.get(w).setDirty();
                    }
                    if (LuxuryConfig.INSTANCE.mansionPokemon && !job.rec.residentsSpawned) {
                        job.rec.residentsSpawned = true; // before trying: never repeats in a loop
                        MansionState.get(w).setDirty();
                        try {
                            int n = MansionPokemon.spawn(w, job.rec, job.design, job.plan);
                            if (n > 0) TcgShop.LOGGER.info("[mansion] {} resident Pokémon on {}'s estate", n, job.rec.ownerName);
                        } catch (Throwable t) {
                            TcgShop.LOGGER.error("[mansion] could not spawn {}'s residents", job.rec.ownerName, t);
                        }
                    }
                    try {
                        MansionPokemon.spawnLegendary(w, job.rec); // the chunks are still ticketed here
                    } catch (Throwable t) {
                        TcgShop.LOGGER.error("[mansion] could not spawn {}'s legendary", job.rec.ownerName, t);
                    }
                    next(job);
                }
                default -> {
                    return true;
                }
            }
            } catch (Throwable t) {
                // a specific block failed: log it and continue (the cursor already advanced)
                job.errors++;
                if (job.errors <= 20)
                    TcgShop.LOGGER.warn("[mansion] phase {}: block at {} failed ({}); skipping", job.phase, job.pos.toShortString(), t.toString());
                if (job.errors >= MAX_BLOCK_ERRORS) throw new IllegalStateException("too many failed blocks: " + job.errors, t);
            }
        }
        progress(job);
        return job.phase >= 5;
    }

    /**
     * Foundations: fills that cell if it is empty. -1 = solid ground already (the column stops), 0 = left untouched (block with
     * data: a chest or similar is never overwritten), 1 = filled.
     */
    private static int fillCell(ServerLevel w, BlockPos pos, Block fill) {
        BlockState cur = w.getBlockState(pos);
        if (cur.isRedstoneConductor(w, pos)) return -1;
        if (w.getBlockEntity(pos) != null) return 0;
        w.setBlock(pos, fill.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        return 1;
    }

    // ------------------------------------------------------------------ 1.4.0: keeping the design's own blocks

    private static boolean isStatue(BlockState s) {
        return s.getBlock() instanceof StatueBlock || s.getBlock() instanceof StatuePieceBlock || s.getBlock() instanceof StatuePartBlock;
    }

    /**
     * Phase 0: does the block already in the world at that local cell stay? Yes when it is exactly the design's
     * decoration for that cell, or a piece of a design statue that is standing correctly.
     */
    private static boolean keep(Job job, int x, int y, int z, BlockState cur) {
        MansionDesign.Deco d = job.design.decoAt(x, y, z);
        if (d != null && cur == rotate(job, d.state())) return true;
        if (cur.getBlock() instanceof StatuePieceBlock && job.design.inStatueBox(x, y, z)) {
            BlockPos base = StatueBlock.baseOf(job.world, job.pos, cur);
            return base != null && designStatueAt(job, base, job.world.getBlockState(base));
        }
        return false;
    }

    /** Is there, at that world base, exactly the statue the design puts there (tier, facing, full size)? */
    private static boolean designStatueAt(Job job, BlockPos base, BlockState state) {
        int[] l = job.plan.local(base);
        MansionDesign.Deco d = job.design.decoAt(l[0], l[1], l[2]);
        return d != null && d.statue() >= 0 && state == rotate(job, d.state());
    }

    /**
     * Phase 0 found a luxury statue block in the way. Never cleared piece by piece (a piece removed without a player
     * breaks its base, which drops the statue): the whole statue goes at once. A statue of the 0.9.5 design (same tier
     * at one of its spots) on an estate rebuilt from that design is the estate's own and goes silently (the new design
     * brings its own statues); anything else is broken whole and dropped as its item, never lost.
     */
    static void clearStatue(Job job, BlockPos pos, BlockState state) {
        ServerLevel w = job.world;
        BlockPos base = StatueBlock.baseOf(w, pos, state);
        if (base == null) { // orphaned piece / part: nothing to drop
            w.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            return;
        }
        BlockState bs = w.getBlockState(base);
        if (job.fromVersion < MansionDesign.VERSION && ownOldStatue(job.plan, base, bs))
            w.setBlock(base, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
        else
            w.destroyBlock(base, true);
        if (!w.getBlockState(pos).isAir()) w.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
    }

    /** Is that statue base one of the 0.9.5 design's statues (same tier at the same local spot)? */
    static boolean ownOldStatue(MansionPlan plan, BlockPos base, BlockState bs) {
        if (!(bs.getBlock() instanceof StatueBlock sb)) return false;
        int[] l = plan.local(base);
        for (int[] o : MansionDesign.OLD_STATUES)
            if (o[0] == l[0] && o[1] == l[1] && o[2] == l[2] && StatueTier.values()[o[3]] == sb.tier) return true;
        return false;
    }

    /** Rolls the welcome loot table of that kind into the container just placed (first build per owner only). */
    private static void fillLoot(Job job, BlockPos p, String kind) {
        try {
            if (!(job.world.getBlockEntity(p) instanceof RandomizableContainerBlockEntity be)) return;
            ResourceKey<LootTable> key = ResourceKey.create(Registries.LOOT_TABLE,
                    ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "chests/mansion_" + kind));
            be.setLootTable(key, job.rec.seed ^ p.asLong());
            be.unpackLootTable(null);
            be.setChanged();
            // marked given at the first filled container, not at the end: an interrupted build that is resumed or
            // retried later never refills (and re-places) what the owner already emptied
            if (!job.rec.lootGiven) {
                job.rec.lootGiven = true;
                MansionState st = MansionState.get(job.world);
                st.markLoot(job.rec.owner);
                st.setDirty();
            }
        } catch (Throwable t) {
            TcgShop.LOGGER.warn("[mansion] welcome loot {} at {} failed: {}", kind, p.toShortString(), t.toString());
        }
    }

    private static void next(Job job) {
        job.phase++;
        job.cursor = 0;
    }

    /** Statues and displays: upper parts (onPlaced) and owner = the estate's owner. */
    private static void placedHook(Job job, BlockPos p, BlockState state) {
        ServerPlayer owner = job.world.getServer().getPlayerList().getPlayer(job.rec.owner);
        try {
            state.getBlock().setPlacedBy(job.world, p, state, owner, new ItemStack(state.getBlock()));
        } catch (Throwable t) {
            TcgShop.LOGGER.warn("[mansion] onPlaced of {} failed: {}", state.getBlock(), t.toString());
        }
        if (state.getBlock() instanceof ShopDisplayBlock) {
            ShopDisplayBlockEntity be = ShopDisplayBlock.masterEntity(job.world, state, p);
            if (be != null) {
                be.owner = job.rec.owner;
                be.changed();
            }
        }
    }

    /** State rotated to the world orientation (cached). */
    private static BlockState rotate(Job job, BlockState s) {
        return job.rotated.computeIfAbsent(s, k -> rotated(job.plan, k));
    }

    /** A design state turned to the world orientation of that plan (uncached; the pre-build check and selftest use it). */
    static BlockState rotated(MansionPlan plan, BlockState k) {
        BlockState r = k.rotate(plan.rotation);
        Direction f = facingOf(k);
        // furniture from other mods that doesn't implement rotate(): force its "facing"
        if (f != null) r = MansionDesign.face(r, plan.dir(f));
        return r;
    }

    @Nullable
    private static Direction facingOf(BlockState s) {
        for (Property<?> p : s.getProperties())
            if (p.getName().equals("facing") && s.getValue(p) instanceof Direction d && d.getAxis().isHorizontal()) return d;
        return null;
    }

    private static void progress(Job job) {
        int layer = MansionDesign.W * MansionDesign.D;
        double[] weight = {0.25, 0.05, 0.5, 0.18, 0.02};
        double done = 0;
        for (int i = 0; i < Math.min(job.phase, 5); i++) done += weight[i];
        if (job.phase < 5) {
            int total = switch (job.phase) {
                case 0 -> MansionDesign.H * layer;
                case 1 -> layer;
                case 2 -> MansionDesign.H * layer;
                case 3 -> Math.max(1, job.decor.size());
                default -> 1;
            };
            done += weight[job.phase] * Math.min(1.0, job.cursor / (double) total);
        }
        int pct = (int) Math.floor(done * 100);
        if (pct / 5 == job.lastPct / 5 && job.lastPct >= 0) return;
        job.lastPct = pct;
        ServerPlayer owner = job.world.getServer().getPlayerList().getPlayer(job.rec.owner);
        if (owner != null) owner.displayClientMessage(Component.translatable("tcgshop.mansion.progress", pct).withStyle(ChatFormatting.GOLD), true);
    }

    /** Is there a build in progress that overlaps that box? 1.9.0: any TickBuilder build (mansions and prefab shops). */
    static boolean overlapsJob(ServerLevel w, AABB box) {
        return TickBuilder.overlapsJob(w, box);
    }
}
