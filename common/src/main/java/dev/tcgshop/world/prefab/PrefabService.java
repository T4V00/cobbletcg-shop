package dev.tcgshop.world.prefab;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.park.ParkIndex;
import dev.tcgshop.luxury.house.MansionState;
import dev.tcgshop.shop.CoreUpgrade;
import dev.tcgshop.shop.ShopCoreBlock;
import dev.tcgshop.shop.ShopDisplayBlock;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.ShopOpenClose;
import dev.tcgshop.shop.ShopTier;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.shop.TcgBlocks;
import dev.tcgshop.world.build.TickBuilder;
import dev.tcgshop.world.design.StructureDesign;
import dev.tcgshop.world.protect.ProtectedBoxes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * 1.9.0 (Phase 5): the Shop Kit flow, modelled on MansionService. Use = particle outline of the building in front of the
 * player (door toward them); sneak-use within 10 s = confirm. Checks: open-sky world, build height, world border and other
 * mods' protections, spawn protection, the tier's zone free of other shops, mansions (and mansion / prefab builds), parks
 * and protected structures (ProtectedBoxes), nothing in the way that a build would erase (non-empty containers, other
 * players' displays), and the one-shop rule. A player who may not open another shop can RELOCATE: pick up the old core
 * first (the shop goes dormant and its core item is linked to it), keep it in the inventory, and use the kit; that linked
 * core is used up and the dormant shop moves into the new building (upgraded to the kit's tier when that is higher).
 * <p>
 * The build is a {@link TickBuilder} job: clear the box, foundations, structure bottom to top, then the fixtures (owned by
 * the buyer, empty). Then the tier's core is placed and the zone created through {@link ShopCoreBlock#createZoneFor}. If
 * the owner is offline at that moment the hand-over happens when they next join ({@link PrefabBuildState}). An unfinished
 * build resumes when the server starts.
 */
public final class PrefabService {
    private PrefabService() {}

    public static final int CONFIRM_SECONDS = 10;
    private static final int PREVIEW_COOLDOWN = 40;
    /** Most prefab builds queued at once (server-wide). */
    private static final int MAX_JOBS = 4;
    /** Foundations go down at most this many blocks under the floor layer. */
    private static final int FOUNDATION_DEPTH = 12;
    private static final DustParticleOptions OUTLINE = new DustParticleOptions(new Vector3f(0.35f, 0.85f, 1.0f), 1.4f);

    /** A previewed placement: the core position and facing of the design (the design's anchor = the core). */
    record Plan(PrefabShops.Kit kit, BlockPos core, Direction facing) {}

    private record Pending(Plan plan, ResourceKey<Level> world, long expires, @Nullable UUID relocate) {}

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static final Map<UUID, Long> LAST_PREVIEW = new HashMap<>();
    /** Builds in this server run (job id -> job). */
    private static final Map<String, Job> JOBS = new HashMap<>();

    static void clear() {
        PENDING.clear();
        LAST_PREVIEW.clear();
        JOBS.clear();
    }

    // ------------------------------------------------------------------ plan

    /** The building in front of the player: its front (door) 2 blocks ahead, centred on them, floor layer = the ground block. */
    static Plan planInFrontOf(PrefabShops.Kit kit, StructureDesign d, BlockPos feet, Direction facing) {
        BlockPos target = feet.below().relative(facing, 2);
        BlockPos off = new BlockPos(d.w / 2 - d.ax, -d.ay, -d.az).rotate(StructureDesign.rotation(facing));
        return new Plan(kit, target.subtract(off), facing);
    }

    static AABB zoneBox(Plan p) {
        return ShopZones.boxFor(p.core, p.kit.tier.size, p.kit.tier.up);
    }

    // ------------------------------------------------------------------ use

    /** Right-click with a kit (server). */
    public static void onUse(ServerPlayer player, InteractionHand hand, PrefabShops.Kit kit) {
        ServerLevel world = player.serverLevel();
        long now = world.getServer().getTickCount();
        Pending p = PENDING.get(player.getUUID());
        if (player.isShiftKeyDown() && p != null) {
            PENDING.remove(player.getUUID());
            if (now > p.expires || !p.world.equals(world.dimension()) || p.plan.kit != kit) {
                player.displayClientMessage(Component.translatable("tcgshop.prefab.err_expired").withStyle(ChatFormatting.RED), false);
                return;
            }
            confirm(player, hand, p.plan);
            return;
        }
        preview(player, kit);
    }

    private static void preview(ServerPlayer player, PrefabShops.Kit kit) {
        ServerLevel world = player.serverLevel();
        if (!player.onGround()) {
            player.displayClientMessage(Component.translatable("tcgshop.prefab.err_ground").withStyle(ChatFormatting.RED), true);
            return;
        }
        long now = world.getServer().getTickCount();
        Long last = LAST_PREVIEW.get(player.getUUID());
        if (last != null && now >= last && now - last < PREVIEW_COOLDOWN) {
            player.displayClientMessage(Component.translatable("tcgshop.prefab.err_cooldown").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        LAST_PREVIEW.put(player.getUUID(), now);
        StructureDesign d = kit.design();
        if (d == null) {
            player.displayClientMessage(Component.translatable("tcgshop.prefab.failed").withStyle(ChatFormatting.RED), false);
            return;
        }
        Plan plan = planInFrontOf(kit, d, player.blockPosition(), player.getDirection());
        List<Component> warnings = new ArrayList<>();
        UUID[] relocate = new UUID[1];
        Component err = check(player, world, plan, d, warnings, false, relocate);
        if (err != null) {
            player.displayClientMessage(err.copy().withStyle(ChatFormatting.RED), false);
            PENDING.remove(player.getUUID());
            return;
        }
        PENDING.put(player.getUUID(), new Pending(plan, world.dimension(), now + CONFIRM_SECONDS * 20L, relocate[0]));
        player.displayClientMessage(Component.translatable("tcgshop.prefab.preview", Component.translatable("item.tcgshop.prefab_shop_" + kit.design))
                .withStyle(ChatFormatting.AQUA), false);
        if (relocate[0] != null) player.displayClientMessage(Component.translatable("tcgshop.prefab.relocate_note").withStyle(ChatFormatting.YELLOW), false);
        for (Component w : warnings) player.displayClientMessage(w.copy().withStyle(ChatFormatting.YELLOW), false);
        player.displayClientMessage(Component.translatable("tcgshop.prefab.confirm_hint", CONFIRM_SECONDS).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), false);
        player.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.8f, 1.2f);
        showOutline(player, plan, d);
    }

    private static void confirm(ServerPlayer player, InteractionHand hand, Plan plan) {
        ItemStack st = player.getItemInHand(hand);
        if (!(st.getItem() instanceof PrefabShopItem it) || it.kit != plan.kit) return;
        ServerLevel world = player.serverLevel();
        StructureDesign d = plan.kit.design();
        if (d == null) return;
        UUID[] relocate = new UUID[1];
        Component err = check(player, world, plan, d, new ArrayList<>(), true, relocate);
        if (err != null) {
            player.displayClientMessage(err.copy().withStyle(ChatFormatting.RED), false);
            return;
        }
        if (JOBS.size() >= MAX_JOBS) {
            player.displayClientMessage(Component.translatable("tcgshop.prefab.err_queue").withStyle(ChatFormatting.RED), false);
            return;
        }
        // relocation: the dormant shop's linked core is the key; it is used up now (the shop moves into the building)
        if (relocate[0] != null && !takeLinkedCore(player, relocate[0])) {
            player.displayClientMessage(Component.translatable("tcgshop.prefab.err_one_shop").withStyle(ChatFormatting.RED), false);
            return;
        }
        PrefabBuildState.Record r = new PrefabBuildState.Record(UUID.randomUUID(), player.getUUID(), player.getName().getString(),
                plan.kit.design, plan.core, plan.facing);
        r.attempts = 1;
        r.relocate = relocate[0];
        PrefabBuildState.get(world).add(r);
        if (!player.isCreative()) st.shrink(1); // the kit is only consumed once the build has started
        submit(world, r, d);
        player.displayClientMessage(Component.translatable("tcgshop.prefab.started").withStyle(ChatFormatting.AQUA), false);
        player.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1.0f);
        TcgShop.LOGGER.info("[prefab] {} builds a {} shop at {} facing {}", r.ownerName, r.tier, r.core.toShortString(), r.facing.getSerializedName());
    }

    // ------------------------------------------------------------------ checks

    /**
     * Safety checks. null = allowed, otherwise the reason. relocate[0] receives the dormant shop to move in (when the
     * one-shop rule would refuse a new shop and the player carries that shop's linked core). loadChunks: the confirm loads
     * the chunks once to look for things in the way; the preview only looks at loaded ones.
     */
    @Nullable
    static Component check(ServerPlayer player, ServerLevel world, Plan plan, StructureDesign d, List<Component> warnings, boolean loadChunks, UUID[] relocate) {
        if (world.dimensionType().hasCeiling() || !world.dimensionType().hasSkyLight() || world.dimension() == Level.END)
            return Component.translatable("tcgshop.prefab.err_dimension");
        AABB box = d.box(plan.core, plan.facing);
        AABB zone = zoneBox(plan);
        if (box.minY - FOUNDATION_DEPTH < world.getMinBuildHeight() || box.maxY > world.getMaxBuildHeight() || zone.maxY > world.getMaxBuildHeight())
            return Component.translatable("tcgshop.prefab.err_height");
        // world border and protections (other mods too): probe the zone every 8 blocks
        WorldBorder border = world.getWorldBorder();
        for (double x = zone.minX; x < zone.maxX + 7; x += 8)
            for (double z = zone.minZ; z < zone.maxZ + 7; z += 8) {
                BlockPos p = BlockPos.containing(Math.min(x, zone.maxX - 1), plan.core.getY(), Math.min(z, zone.maxZ - 1));
                if (!border.isWithinBounds(p) || !world.mayInteract(player, p)) return Component.translatable("tcgshop.prefab.err_border");
            }
        MinecraftServer server = world.getServer();
        int radius = server.getSpawnProtectionRadius();
        BlockPos spawn = world.getSharedSpawnPos();
        if (radius > 0 && server.isUnderSpawnProtection(world, spawn, player)
                && spawn.getX() - radius < zone.maxX && spawn.getX() + radius >= zone.minX
                && spawn.getZ() - radius < zone.maxZ && spawn.getZ() + radius >= zone.minZ)
            return Component.translatable("tcgshop.prefab.err_border");
        // other shops, mansions, builds, parks and protected structures
        for (ShopZones.Zone z : ShopZones.get(world).all())
            if (z.box().intersects(zone)) return Component.translatable("tcgshop.prefab.err_shop", z.ownerName);
        for (MansionState.Record m : MansionState.get(world).all())
            if (m.box().intersects(zone)) return Component.translatable("tcgshop.prefab.err_mansion", m.ownerName);
        if (TickBuilder.overlapsJob(world, zone)) return Component.translatable("tcgshop.prefab.err_building");
        String dim = ParkIndex.dimId(world);
        for (ParkIndex.Zone pz : ParkIndex.all(server))
            if (pz.dim().equals(dim) && pz.box(world.getMinBuildHeight(), world.getMaxBuildHeight()).intersects(zone))
                return Component.translatable("tcgshop.prefab.err_park");
        if (ProtectedBoxes.intersects(world, zone)) return Component.translatable("tcgshop.prefab.err_protected");
        if (!dev.tcgshop.compat.FtbChunksCompat.canEditBox(player, zone)) return Component.translatable("tcgshop.compat.ftb.claimed"); // 2.1.0: FTB Chunks claims
        // the one-shop rule (and the shop cap): a new shop, or the relocation of the dormant one whose core they carry
        relocate[0] = null;
        if (!ShopCoreBlock.mayOpenAnother(player) || !ShopCoreBlock.belowShopCap(player)) {
            UUID r = relocatable(player);
            if (r == null) {
                player.displayClientMessage(Component.translatable("tcgshop.prefab.relocate_hint").withStyle(ChatFormatting.GRAY), false);
                return Component.translatable("tcgshop.prefab.err_one_shop");
            }
            relocate[0] = r;
        }
        // what the build would erase: other players' displays, non-empty containers
        int x0 = (int) box.minX, x1 = (int) box.maxX - 1, y0 = (int) box.minY, y1 = (int) box.maxY - 1, z0 = (int) box.minZ, z1 = (int) box.maxZ - 1;
        int unloaded = 0;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                LevelChunk ch = loadChunks ? world.getChunk(cx, cz) : world.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) {
                    unloaded++;
                    continue;
                }
                for (BlockEntity be : ch.getBlockEntities().values()) {
                    BlockPos bp = be.getBlockPos();
                    if (bp.getX() < x0 || bp.getX() > x1 || bp.getY() < y0 || bp.getY() > y1 || bp.getZ() < z0 || bp.getZ() > z1) continue;
                    if (be instanceof ShopDisplayBlockEntity sd) {
                        if (!sd.isEmpty() || (sd.owner != null && !sd.owner.equals(player.getUUID())))
                            return Component.translatable("tcgshop.prefab.err_display", bp.toShortString());
                        continue;
                    }
                    if (be instanceof RandomizableContainerBlockEntity l && l.getLootTable() != null) continue; // unopened natural chest
                    if (be instanceof Container inv && !inv.isEmpty()) return Component.translatable("tcgshop.prefab.err_container", bp.toShortString());
                }
            }
        if (unloaded > 0) warnings.add(Component.translatable("tcgshop.prefab.warn_unloaded"));
        // terrain to clear (1 in 4 columns, loaded chunks only)
        int solid = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = 0; x < d.w; x += 2)
            for (int z = 0; z < d.d; z += 2) {
                BlockPos c = d.world(plan.core, plan.facing, x, 1, z);
                if (!world.getChunkSource().hasChunk(c.getX() >> 4, c.getZ() >> 4)) continue;
                for (int y = 1; y < d.h; y++) {
                    m.set(d.world(plan.core, plan.facing, x, y, z));
                    if (!world.getBlockState(m).isAir() && world.getFluidState(m).isEmpty()) solid++;
                }
            }
        if (solid > 0) warnings.add(Component.translatable("tcgshop.prefab.warn_terrain", solid * 4));
        return null;
    }

    /** The player's dormant shop they may move into a kit building (they carry its linked core), or null. */
    @Nullable
    static UUID relocatable(ServerPlayer player) {
        for (ShopZones.Zone z : ShopOpenClose.dormantOf(player.getServer(), player.getUUID())) {
            if (!ShopCoreBlock.mayOpenAnother(player, z.id) || !ShopCoreBlock.belowShopCap(player, z.id)) continue;
            if (linkedSlot(player, z.id) >= 0) return z.id;
        }
        return null;
    }

    private static int linkedSlot(ServerPlayer player, UUID zone) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            CompoundTag l = inv.getItem(i).get(TcgBlocks.SHOP_LINK);
            if (l != null && l.hasUUID("zone") && l.getUUID("zone").equals(zone)) return i;
        }
        return -1;
    }

    private static boolean takeLinkedCore(ServerPlayer player, UUID zone) {
        int slot = linkedSlot(player, zone);
        if (slot < 0) return false;
        player.getInventory().getItem(slot).shrink(1);
        player.getInventory().setChanged();
        return true;
    }

    // ------------------------------------------------------------------ build

    static void submit(ServerLevel world, PrefabBuildState.Record r, StructureDesign d) {
        Job j = new Job(world, r, d);
        JOBS.put(j.id(), j);
        TickBuilder.register();
        TickBuilder.submit(j);
    }

    /** Server start: unfinished builds go back into the queue (at most 5 attempts). */
    static void resumeAll(MinecraftServer server) {
        for (ServerLevel w : server.getAllLevels()) {
            PrefabBuildState st = PrefabBuildState.get(w);
            for (PrefabBuildState.Record r : new ArrayList<>(st.all())) {
                if (r.built) continue; // waiting for the owner to join (core hand-over)
                if (r.attempts >= 5) continue;
                PrefabShops.Kit k = PrefabShops.Kit.byKey(r.tier);
                StructureDesign d = k == null ? null : k.design();
                if (d == null) continue;
                r.attempts++;
                st.setDirty();
                submit(w, r, d);
                TcgShop.LOGGER.info("[prefab] resuming {}'s {} shop at {} (attempt {})", r.ownerName, r.tier, r.core.toShortString(), r.attempts);
            }
        }
    }

    /** ProtectedBoxes provider (PREFAB_SITE): the zone of every build whose core has not been handed over yet. */
    static void collectSites(ServerLevel level, AABB area, List<ProtectedBoxes.Box> out) {
        PrefabBuildState st = PrefabBuildState.get(level);
        if (st.all().isEmpty()) return;
        for (PrefabBuildState.Record r : st.all()) {
            if (r.coreDone) continue;
            PrefabShops.Kit k = PrefabShops.Kit.byKey(r.tier);
            if (k == null) continue;
            AABB b = ShopZones.boxFor(r.core, k.tier.size, k.tier.up);
            if (b.intersects(area)) out.add(new ProtectedBoxes.Box(ProtectedBoxes.Kind.PREFAB_SITE, "prefab:" + r.id, b));
        }
    }

    /** One prefab building as a TickBuilder job: 0 clear, 1 foundations, 2 structure, 3 fixtures. */
    static final class Job implements TickBuilder.Job {
        final ServerLevel world;
        final PrefabBuildState.Record rec;
        final StructureDesign design;
        final int startAttempts;
        /** Static block indices into design.blocks (x, y, z, pi), sorted bottom to top. */
        final int[] order;
        /** Design cells holding a static block (packed local keys). */
        final java.util.Set<Long> statics = new java.util.HashSet<>();
        final List<StructureDesign.Marker> fixtures;
        /** World cells of the design's fixtures: a fixture already standing there is kept by the clear (a resumed build). */
        final java.util.Set<Long> fixtureCells = new java.util.HashSet<>();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int phase, cursor, lastPct = -1, errors;

        Job(ServerLevel world, PrefabBuildState.Record rec, StructureDesign design) {
            this.world = world;
            this.rec = rec;
            this.design = design;
            this.startAttempts = rec.attempts;
            int n = design.blocks.length / 4;
            Integer[] idx = new Integer[n];
            for (int i = 0; i < n; i++) {
                idx[i] = i;
                statics.add(BlockPos.asLong(design.blocks[i * 4], design.blocks[i * 4 + 1], design.blocks[i * 4 + 2]));
            }
            java.util.Arrays.sort(idx, (a, b) -> Integer.compare(design.blocks[a * 4 + 1], design.blocks[b * 4 + 1]));
            order = new int[n];
            for (int i = 0; i < n; i++) order[i] = idx[i];
            fixtures = design.markers("display");
            for (StructureDesign.Marker m : fixtures) {
                BlockPos p = design.markerPos(rec.core, rec.facing, m);
                if (PrefabShops.fixtureBlock(m.kind()) instanceof ShopDisplayBlock sdb) {
                    Direction mf = design.markerFacing(rec.facing, m);
                    for (int i = 0; i < sdb.kind.parts(); i++) fixtureCells.add(sdb.kind.partPos(p, mf, i).asLong());
                } else fixtureCells.add(p.asLong());
            }
        }

        @Override
        public String id() {
            return "prefab:" + rec.id;
        }

        @Override
        public ServerLevel world() {
            return world;
        }

        @Override
        public AABB box() {
            return design.box(rec.core, rec.facing).inflate(0, FOUNDATION_DEPTH, 0);
        }

        @Override
        public int maxAttempts() {
            return 5 - startAttempts + 1;
        }

        @Override
        public void retry() {
            rec.attempts++;
            PrefabBuildState.get(world).setDirty();
            phase = 0;
            cursor = 0;
            errors = 0;
            lastPct = -1;
        }

        @Override
        public boolean step(TickBuilder.Budget b) {
            return PrefabService.step(this, b);
        }

        @Override
        public void finish(boolean ok) {
            JOBS.remove(id());
            if (!ok) TcgShop.LOGGER.error("[prefab] {}'s {} shop at {} gave up after {} attempts; handing the core over anyway",
                    rec.ownerName, rec.tier, rec.core.toShortString(), rec.attempts);
            rec.built = true; // a failed build still gets its shop (the player paid for the kit)
            PrefabBuildState.get(world).setDirty();
            ServerPlayer owner = world.getServer().getPlayerList().getPlayer(rec.owner);
            if (owner != null) handOver(world, rec, owner, ok);
        }
    }

    private static boolean step(Job job, TickBuilder.Budget budget) {
        StructureDesign d = job.design;
        ServerLevel w = job.world;
        BlockPos core = job.rec.core;
        Direction f = job.rec.facing;
        int maxSets = budget.maxSets(), maxChecks = maxSets * 8, sets = 0, checks = 0, iter = 0;
        final int layer = d.w * d.d;
        while (sets < maxSets && checks < maxChecks) {
            if ((++iter & 63) == 0 && budget.timeUp()) break;
            try {
                switch (job.phase) {
                    case 0 -> { // clear everything that is not a static design block, top to bottom (y >= 1)
                        int total = (d.h - 1) * layer;
                        if (job.cursor >= total) { next(job); continue; }
                        int c = job.cursor++;
                        int y = d.h - 1 - c / layer, rem = c % layer, z = rem / d.w, x = rem % d.w;
                        checks++;
                        if (job.statics.contains(BlockPos.asLong(x, y, z))) continue;
                        job.pos.set(d.world(core, f, x, y, z));
                        BlockState cur = w.getBlockState(job.pos);
                        if (cur.isAir()) continue;
                        // 1.9.0: our own fixture from an interrupted run stays (removing a part would drop the whole fixture)
                        if (job.fixtureCells.contains(job.pos.asLong()) && isFixture(cur)) continue;
                        w.setBlock(job.pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                        sets++;
                    }
                    case 1 -> { // foundations under the floor layer, down to solid ground
                        if (job.cursor >= layer) { next(job); continue; }
                        int c = job.cursor++;
                        int z = c / d.w, x = c % d.w;
                        if (d.foundation < 0 || !job.statics.contains(BlockPos.asLong(x, 0, z))) continue;
                        BlockState fill = d.state(d.foundation, f);
                        for (int y = -1; y >= -FOUNDATION_DEPTH; y--) {
                            checks++;
                            job.pos.set(d.world(core, f, x, y, z));
                            if (job.pos.getY() < w.getMinBuildHeight()) break;
                            BlockState cur = w.getBlockState(job.pos);
                            if (cur.isRedstoneConductor(w, job.pos)) break;
                            if (w.getBlockEntity(job.pos) != null) continue;
                            w.setBlock(job.pos, fill, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                            sets++;
                        }
                    }
                    case 2 -> { // structure, bottom to top (shape updates on: doors, stairs and panes settle)
                        if (job.cursor >= job.order.length) { next(job); continue; }
                        int i = job.order[job.cursor++] * 4;
                        checks++;
                        BlockState target = d.state(d.blocks[i + 3], f);
                        job.pos.set(d.world(core, f, d.blocks[i], d.blocks[i + 1], d.blocks[i + 2]));
                        if (w.getBlockState(job.pos) == target) continue;
                        w.setBlock(job.pos, target, Block.UPDATE_CLIENTS);
                        sets++;
                    }
                    case 3 -> { // fixtures: owned by the buyer, empty
                        if (job.cursor >= job.fixtures.size()) { next(job); continue; }
                        StructureDesign.Marker m = job.fixtures.get(job.cursor++);
                        checks++;
                        Block b = PrefabShops.fixtureBlock(m.kind());
                        if (b == null) continue;
                        BlockPos p = d.markerPos(core, f, m);
                        job.pos.set(p);
                        BlockState target = b.defaultBlockState();
                        if (target.hasProperty(BlockStateProperties.HORIZONTAL_FACING))
                            target = target.setValue(BlockStateProperties.HORIZONTAL_FACING, d.markerFacing(f, m));
                        if (w.getBlockState(p) == target) continue; // already there (a resumed build)
                        w.setBlock(p, target, Block.UPDATE_ALL);
                        sets++;
                        placedHook(job, p, target);
                    }
                    default -> {
                        return true;
                    }
                }
            } catch (Throwable t) {
                job.errors++;
                if (job.errors <= 20)
                    TcgShop.LOGGER.warn("[prefab] phase {}: block at {} failed ({}); skipping", job.phase, job.pos.toShortString(), t.toString());
                if (job.errors >= 500) throw new IllegalStateException("too many failed blocks: " + job.errors, t);
            }
        }
        progress(job);
        return job.phase >= 4;
    }

    private static boolean isFixture(BlockState s) {
        Block b = s.getBlock();
        return b instanceof ShopDisplayBlock || b == TcgBlocks.CASH_REGISTER || b == TcgBlocks.PLAY_TABLE;
    }

    private static void next(Job job) {
        job.phase++;
        job.cursor = 0;
    }

    /** Multi-block parts (setPlacedBy) and the owner of the display. */
    private static void placedHook(Job job, BlockPos p, BlockState state) {
        ServerPlayer owner = job.world.getServer().getPlayerList().getPlayer(job.rec.owner);
        try {
            state.getBlock().setPlacedBy(job.world, p, state, owner, new ItemStack(state.getBlock()));
        } catch (Throwable t) {
            TcgShop.LOGGER.warn("[prefab] onPlaced of {} failed: {}", state.getBlock(), t.toString());
        }
        if (state.getBlock() instanceof ShopDisplayBlock) {
            ShopDisplayBlockEntity be = ShopDisplayBlock.masterEntity(job.world, state, p);
            if (be != null) {
                be.owner = job.rec.owner;
                be.changed();
            }
        }
    }

    private static void progress(Job job) {
        double[] weight = {0.3, 0.05, 0.55, 0.1};
        double done = 0;
        for (int i = 0; i < Math.min(job.phase, 4); i++) done += weight[i];
        if (job.phase < 4) {
            int total = switch (job.phase) {
                case 0 -> (job.design.h - 1) * job.design.w * job.design.d;
                case 1 -> job.design.w * job.design.d;
                case 2 -> Math.max(1, job.order.length);
                default -> Math.max(1, job.fixtures.size());
            };
            done += weight[job.phase] * Math.min(1.0, job.cursor / (double) total);
        }
        int pct = (int) Math.floor(done * 100);
        if (job.lastPct >= 0 && pct / 5 == job.lastPct / 5) return;
        job.lastPct = pct;
        ServerPlayer owner = job.world.getServer().getPlayerList().getPlayer(job.rec.owner);
        if (owner != null) owner.displayClientMessage(Component.translatable("tcgshop.prefab.progress", pct).withStyle(ChatFormatting.AQUA), true);
    }

    // ------------------------------------------------------------------ core hand-over

    /** Owner joined: buildings finished while they were away get their core now. */
    static void onJoin(ServerPlayer p) {
        if (!p.isAlive() || p.getServer() == null) return;
        for (ServerLevel w : p.getServer().getAllLevels()) {
            PrefabBuildState st = PrefabBuildState.get(w);
            for (PrefabBuildState.Record r : new ArrayList<>(st.all()))
                if (r.owner.equals(p.getUUID()) && r.built && !r.coreDone) handOver(w, r, p, true);
        }
    }

    /**
     * The building is up: place the tier's core and create the zone (or move the dormant shop in). Whatever cannot be done
     * ends with the matching core item in the owner's inventory, so a kit is never lost.
     */
    static void handOver(ServerLevel w, PrefabBuildState.Record r, ServerPlayer owner, boolean ok) {
        PrefabShops.Kit kit = PrefabShops.Kit.byKey(r.tier);
        PrefabBuildState st = PrefabBuildState.get(w);
        r.coreDone = true; // first: the site box stops protecting, so the new zone may take its place
        st.remove(r);
        if (kit == null) return;
        ShopTier tier = kit.tier;
        boolean placed = false;
        ShopOpenClose.Found dormant = r.relocate == null ? null : ShopOpenClose.find(w.getServer(), r.relocate);
        if (dormant != null && dormant.zone().dormant && dormant.zone().owner.equals(owner.getUUID())) {
            ShopZones.Zone z = dormant.zone();
            ShopCoreBlock block = TcgBlocks.CORES.get(z.tierInfo());
            w.setBlock(r.core, block.defaultBlockState(), Block.UPDATE_ALL);
            if (ShopOpenClose.tryRestore(w, r.core, owner, block, ShopOpenClose.linkedItem(z)) == ShopOpenClose.Restore.RESTORED) {
                placed = true;
                ShopTier from = z.tierInfo();
                ShopZones zones = ShopZones.get(w);
                if (tier.rank() > from.rank() && CoreUpgrade.check(zones, z, tier) == null) {
                    CoreUpgrade.apply(w, zones, z, tier, owner);
                    give(owner, new ItemStack(TcgBlocks.CORE_ITEMS.get(from))); // like an item upgrade: the old core comes back
                } else {
                    give(owner, new ItemStack(TcgBlocks.CORE_ITEMS.get(tier))); // the kit's own core was not needed
                }
            } else {
                w.setBlock(r.core, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                give(owner, ShopOpenClose.linkedItem(z)); // their key back
            }
        } else if (!ShopCoreBlock.mayOpenAnother(owner) || !ShopCoreBlock.belowShopCap(owner)) {
            owner.displayClientMessage(Component.translatable("tcgshop.prefab.core_given").withStyle(ChatFormatting.YELLOW), false);
            give(owner, new ItemStack(TcgBlocks.CORE_ITEMS.get(tier)));
        } else {
            w.setBlock(r.core, TcgBlocks.CORES.get(tier).defaultBlockState(), Block.UPDATE_ALL);
            if (ShopCoreBlock.createZoneFor(w, r.core, owner, tier) != null) placed = true;
            else {
                w.setBlock(r.core, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                owner.displayClientMessage(Component.translatable("tcgshop.prefab.core_given").withStyle(ChatFormatting.YELLOW), false);
                give(owner, new ItemStack(TcgBlocks.CORE_ITEMS.get(tier)));
            }
        }
        owner.displayClientMessage(Component.translatable(ok ? "tcgshop.prefab.done" : "tcgshop.prefab.done_partial")
                .withStyle(ok ? ChatFormatting.GOLD : ChatFormatting.YELLOW, ChatFormatting.BOLD), false);
        if (placed) owner.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
    }

    private static void give(ServerPlayer p, ItemStack st) {
        if (!st.isEmpty()) p.getInventory().placeItemBackInInventory(st);
    }

    // ------------------------------------------------------------------ preview

    static void tickPreviews(MinecraftServer server) {
        if (PENDING.isEmpty() || server.getTickCount() % 10 != 0) return;
        long now = server.getTickCount();
        for (Iterator<Map.Entry<UUID, Pending>> it = PENDING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Pending> e = it.next();
            Pending p = e.getValue();
            ServerPlayer pl = server.getPlayerList().getPlayer(e.getKey());
            if (pl == null || now > p.expires || !pl.serverLevel().dimension().equals(p.world)) {
                if (pl != null && now > p.expires) pl.displayClientMessage(Component.translatable("tcgshop.prefab.err_expired").withStyle(ChatFormatting.GRAY), true);
                it.remove();
                continue;
            }
            StructureDesign d = p.plan.kit.design();
            if (d != null) showOutline(pl, p.plan, d);
        }
    }

    /** Outline of the footprint (every 2 blocks) and the doors in green, only for that player. */
    private static void showOutline(ServerPlayer pl, Plan plan, StructureDesign d) {
        ServerLevel w = pl.serverLevel();
        for (int i = 0; i < d.w; i += 2) {
            dot(pl, w, d.world(plan.core, plan.facing, i, 1, 0), false);
            dot(pl, w, d.world(plan.core, plan.facing, i, 1, d.d - 1), false);
        }
        for (int i = 0; i < d.d; i += 2) {
            dot(pl, w, d.world(plan.core, plan.facing, 0, 1, i), false);
            dot(pl, w, d.world(plan.core, plan.facing, d.w - 1, 1, i), false);
        }
        for (StructureDesign.Marker m : d.markers("door")) dot(pl, w, d.markerPos(plan.core, plan.facing, m), true);
    }

    private static void dot(ServerPlayer pl, ServerLevel w, BlockPos p, boolean door) {
        double x = p.getX() + 0.5, y = p.getY() + 0.2, z = p.getZ() + 0.5;
        if (door) w.sendParticles(pl, ParticleTypes.HAPPY_VILLAGER, true, x, y, z, 1, 0.1, 0.3, 0.1, 0);
        else w.sendParticles(pl, OUTLINE, true, x, y, z, 1, 0, 0, 0, 0);
    }

    // ------------------------------------------------------------------ selftest hooks

    /** Selftest: builds a kit at core facing south for owner, right now (drains the queue), without the item flow. */
    static PrefabBuildState.Record buildNow(ServerLevel w, PrefabShops.Kit kit, BlockPos core, UUID owner, int maxTicks) {
        StructureDesign d = kit.design();
        PrefabBuildState.Record r = new PrefabBuildState.Record(UUID.randomUUID(), owner, "selftest", kit.design, core, Direction.SOUTH);
        r.attempts = 1;
        PrefabBuildState.get(w).add(r);
        submit(w, r, d);
        TickBuilder.drain(w.getServer(), "prefab:" + r.id, maxTicks);
        return r;
    }
}
