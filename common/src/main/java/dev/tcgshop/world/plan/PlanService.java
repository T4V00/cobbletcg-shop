package dev.tcgshop.world.plan;

import dev.tcgshop.TcgShop;
import dev.tcgshop.folk.Townsfolk;
import dev.tcgshop.lategame.park.ParkIndex;
import dev.tcgshop.luxury.house.MansionState;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.world.build.TickBuilder;
import dev.tcgshop.world.design.StructureDesign;
import dev.tcgshop.world.protect.ProtectedBoxes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * 2.7.0: puts a building plan into the world, the way the Shop Kits do it (world.prefab.PrefabService): outline first,
 * sneak + use to confirm, the same protections, a {@link TickBuilder} job that survives a restart. Differences: any
 * dimension without a ceiling, no shop core, and your own shop's ground is allowed as long as its core and displays are
 * not in the way. When the build ends the windmill's bearing is started and a neighbour may move in.
 */
public final class PlanService {
    private PlanService() {}

    static final int DEPTH = 12;
    private static final int CONFIRM_TICKS = 200, COOLDOWN = 20, MAX_JOBS = 6, PER_PLAYER = 2;
    private static final DustParticleOptions OUTLINE = new DustParticleOptions(new Vector3f(1.0f, 0.75f, 0.25f), 1.4f);

    /** anchor: the design's anchor cell (middle of its front row, floor layer). */
    record Spot(BuildingPlans.Plan plan, BlockPos anchor, Direction facing) {}

    private record Pending(Spot spot, ResourceKey<Level> world, long expires) {}

    private record Wake(ServerLevel world, BlockPos pos, int at) {}

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static final Map<UUID, Long> LAST = new HashMap<>();
    private static final Map<String, Job> JOBS = new HashMap<>();
    private static final List<Wake> WAKES = new ArrayList<>();

    static void clear() {
        PENDING.clear();
        LAST.clear();
        JOBS.clear();
        WAKES.clear();
    }

    static Spot inFrontOf(BuildingPlans.Plan plan, StructureDesign d, BlockPos feet, Direction facing) {
        BlockPos target = feet.below().relative(facing, 2);
        BlockPos off = new BlockPos(d.w / 2 - d.ax, -d.ay, -d.az).rotate(StructureDesign.rotation(facing));
        return new Spot(plan, target.subtract(off), facing);
    }

    // ------------------------------------------------------------------ use

    static void onUse(ServerPlayer p, InteractionHand hand, BuildingPlans.Plan plan) {
        long now = p.server.getTickCount();
        Pending q = PENDING.get(p.getUUID());
        if (p.isShiftKeyDown() && q != null && q.spot.plan == plan) {
            PENDING.remove(p.getUUID());
            if (now > q.expires || !q.world.equals(p.level().dimension())) say(p, "tcgshop.prefab.err_expired", ChatFormatting.RED);
            else confirm(p, hand, q.spot);
            return;
        }
        if (!plan.available()) {
            say(p, "tcgshop.plan.err_create", ChatFormatting.RED);
            return;
        }
        if (!p.onGround()) {
            p.displayClientMessage(Component.translatable("tcgshop.prefab.err_ground").withStyle(ChatFormatting.RED), true);
            return;
        }
        Long last = LAST.get(p.getUUID());
        if (last != null && now >= last && now - last < COOLDOWN) return;
        LAST.put(p.getUUID(), now);
        StructureDesign d = plan.design();
        if (d == null) {
            say(p, "tcgshop.plan.failed", ChatFormatting.RED);
            return;
        }
        Spot spot = inFrontOf(plan, d, p.blockPosition(), p.getDirection());
        List<Component> warnings = new ArrayList<>();
        Component err = check(p, p.serverLevel(), spot, d, warnings, false);
        if (err != null) {
            PENDING.remove(p.getUUID());
            p.displayClientMessage(err.copy().withStyle(ChatFormatting.RED), false);
            return;
        }
        PENDING.put(p.getUUID(), new Pending(spot, p.level().dimension(), now + CONFIRM_TICKS));
        p.displayClientMessage(Component.translatable("tcgshop.prefab.preview", Component.translatable("item.tcgshop.plan_" + plan.id())).withStyle(ChatFormatting.AQUA), false);
        for (Component w : warnings) p.displayClientMessage(w.copy().withStyle(ChatFormatting.YELLOW), false);
        p.displayClientMessage(Component.translatable("tcgshop.prefab.confirm_hint", CONFIRM_TICKS / 20).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), false);
        p.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.8f, 1.2f);
        outline(p, spot, d);
    }

    private static void say(ServerPlayer p, String key, ChatFormatting c) {
        p.displayClientMessage(Component.translatable(key).withStyle(c), false);
    }

    private static void confirm(ServerPlayer p, InteractionHand hand, Spot spot) {
        ItemStack st = p.getItemInHand(hand);
        StructureDesign d = spot.plan.design();
        if (!(st.getItem() instanceof PlanItem it) || it.plan != spot.plan || d == null) return;
        ServerLevel w = p.serverLevel();
        Component err = check(p, w, spot, d, new ArrayList<>(), true);
        if (err == null && (JOBS.size() >= MAX_JOBS || JOBS.values().stream().filter(j -> j.rec.owner.equals(p.getUUID())).count() >= PER_PLAYER))
            err = Component.translatable("tcgshop.prefab.err_queue");
        if (err != null) {
            p.displayClientMessage(err.copy().withStyle(ChatFormatting.RED), false);
            return;
        }
        Rec r = new Rec(UUID.randomUUID(), p.getUUID(), spot.plan.id(), spot.anchor, spot.facing);
        r.attempts = 1;
        State.get(w).add(r);
        st.consume(1, p); // only once the build has started
        submit(w, r, d);
        say(p, "tcgshop.plan.started", ChatFormatting.AQUA);
        TcgShop.LOGGER.info("[plan] {} builds {} at {} facing {}", p.getScoreboardName(), r.plan, r.anchor.toShortString(), r.facing.getSerializedName());
    }

    // ------------------------------------------------------------------ checks

    @Nullable
    static Component check(ServerPlayer p, ServerLevel w, Spot spot, StructureDesign d, List<Component> warnings, boolean load) {
        if (w.dimensionType().hasCeiling()) return Component.translatable("tcgshop.prefab.err_dimension");
        AABB box = d.box(spot.anchor, spot.facing);
        if (box.minY < w.getMinBuildHeight() || box.maxY > w.getMaxBuildHeight()) return Component.translatable("tcgshop.prefab.err_height");
        WorldBorder border = w.getWorldBorder();
        for (double x = box.minX; x < box.maxX + 7; x += 8)
            for (double z = box.minZ; z < box.maxZ + 7; z += 8) {
                BlockPos q = BlockPos.containing(Math.min(x, box.maxX - 1), spot.anchor.getY(), Math.min(z, box.maxZ - 1));
                if (!border.isWithinBounds(q) || !w.mayInteract(p, q)) return Component.translatable("tcgshop.prefab.err_border");
            }
        MinecraftServer server = w.getServer();
        int radius = server.getSpawnProtectionRadius();
        BlockPos spawn = w.getSharedSpawnPos();
        if (radius > 0 && server.isUnderSpawnProtection(w, spawn, p) && spawn.getX() - radius < box.maxX && spawn.getX() + radius >= box.minX
                && spawn.getZ() - radius < box.maxZ && spawn.getZ() + radius >= box.minZ) return Component.translatable("tcgshop.prefab.err_border");
        Set<String> own = new HashSet<>();
        for (ShopZones.Zone z : ShopZones.get(w).all()) {
            if (!z.box().intersects(box)) continue;
            if (!z.canManage(p.getUUID())) return Component.translatable("tcgshop.prefab.err_shop", z.ownerName);
            if (box.contains(z.core.getCenter())) return Component.translatable("tcgshop.plan.err_core");
            own.add(z.id.toString());
        }
        for (MansionState.Record m : MansionState.get(w).all())
            if (m.box().intersects(box)) return Component.translatable("tcgshop.prefab.err_mansion", m.ownerName);
        if (TickBuilder.overlapsJob(w, box)) return Component.translatable("tcgshop.prefab.err_building");
        String dim = ParkIndex.dimId(w);
        for (ParkIndex.Zone pz : ParkIndex.all(server))
            if (pz.dim().equals(dim) && pz.box(w.getMinBuildHeight(), w.getMaxBuildHeight()).intersects(box)) return Component.translatable("tcgshop.prefab.err_park");
        for (ProtectedBoxes.Box b : ProtectedBoxes.near(w, box))
            if (b.kind() != ProtectedBoxes.Kind.SHOP_ZONE || !own.contains(b.id())) return Component.translatable("tcgshop.prefab.err_protected");
        if (!dev.tcgshop.compat.FtbChunksCompat.canEditBox(p, box)) return Component.translatable("tcgshop.compat.ftb.claimed");
        // what the build would erase
        int x0 = (int) box.minX, x1 = (int) box.maxX - 1, z0 = (int) box.minZ, z1 = (int) box.maxZ - 1;
        int unloaded = 0;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                LevelChunk ch = load ? w.getChunk(cx, cz) : w.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) {
                    unloaded++;
                    continue;
                }
                for (BlockEntity be : ch.getBlockEntities().values()) {
                    BlockPos q = be.getBlockPos();
                    if (!box.contains(q.getCenter())) continue;
                    if (be instanceof ShopDisplayBlockEntity) return Component.translatable("tcgshop.prefab.err_display", q.toShortString());
                    if (be instanceof RandomizableContainerBlockEntity l && l.getLootTable() != null) continue; // unopened natural chest
                    if (be instanceof Container inv && !inv.isEmpty()) return Component.translatable("tcgshop.prefab.err_container", q.toShortString());
                }
            }
        if (unloaded > 0) warnings.add(Component.translatable("tcgshop.prefab.warn_unloaded"));
        int solid = 0;
        for (int x = 0; x < d.w; x += 2)
            for (int z = 0; z < d.d; z += 2) {
                BlockPos c = d.world(spot.anchor, spot.facing, x, 1, z);
                if (!w.getChunkSource().hasChunk(c.getX() >> 4, c.getZ() >> 4)) continue;
                for (int y = 1; y < d.h; y++) {
                    BlockPos q = d.world(spot.anchor, spot.facing, x, y, z);
                    if (!w.getBlockState(q).isAir() && w.getFluidState(q).isEmpty()) solid++;
                }
            }
        if (solid > 0) warnings.add(Component.translatable("tcgshop.prefab.warn_terrain", solid * 4));
        return null;
    }

    // ------------------------------------------------------------------ saved builds

    static final class Rec {
        final UUID id, owner;
        final String plan;
        final BlockPos anchor;
        final Direction facing;
        int attempts;

        Rec(UUID id, UUID owner, String plan, BlockPos anchor, Direction facing) {
            this.id = id;
            this.owner = owner;
            this.plan = plan;
            this.anchor = anchor;
            this.facing = facing;
        }
    }

    /** data/tcgshop_plans.dat of each dimension: builds that have not finished yet. */
    static final class State extends SavedData {
        private static final Factory<State> TYPE = new Factory<>(State::new, State::read, null);
        final List<Rec> recs = new ArrayList<>();

        static State get(ServerLevel w) { return w.getDataStorage().computeIfAbsent(TYPE, "tcgshop_plans"); }

        void add(Rec r) {
            recs.add(r);
            setDirty();
        }

        void remove(Rec r) {
            recs.remove(r);
            setDirty();
        }

        static State read(CompoundTag t, HolderLookup.Provider l) {
            State s = new State();
            for (Tag e : t.getList("builds", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) e;
                Direction f = Direction.byName(c.getString("facing"));
                if (!c.hasUUID("id") || !c.hasUUID("owner") || f == null || f.getAxis().isVertical()) continue;
                Rec r = new Rec(c.getUUID("id"), c.getUUID("owner"), c.getString("plan"), BlockPos.of(c.getLong("at")), f);
                r.attempts = c.getInt("attempts");
                s.recs.add(r);
            }
            return s;
        }

        @Override
        public CompoundTag save(CompoundTag t, HolderLookup.Provider l) {
            ListTag out = new ListTag();
            for (Rec r : recs) {
                CompoundTag c = new CompoundTag();
                c.putUUID("id", r.id);
                c.putUUID("owner", r.owner);
                c.putString("plan", r.plan);
                c.putLong("at", r.anchor.asLong());
                c.putString("facing", r.facing.getSerializedName());
                c.putInt("attempts", r.attempts);
                out.add(c);
            }
            t.put("builds", out);
            return t;
        }
    }

    static void submit(ServerLevel w, Rec r, StructureDesign d) {
        Job j = new Job(w, r, d);
        JOBS.put(j.id(), j);
        TickBuilder.submit(j);
    }

    static void resumeAll(MinecraftServer server) {
        for (ServerLevel w : server.getAllLevels()) {
            State st = State.get(w);
            for (Rec r : new ArrayList<>(st.recs)) {
                BuildingPlans.Plan plan = BuildingPlans.byId(r.plan);
                StructureDesign d = plan == null ? null : plan.design();
                if (d == null || r.attempts >= 5) {
                    st.remove(r);
                    continue;
                }
                r.attempts++;
                st.setDirty();
                submit(w, r, d);
            }
        }
    }

    // ------------------------------------------------------------------ the build

    /** Phases: 0 clear, 1 foundations, 2 blocks bottom to top. */
    static final class Job implements TickBuilder.Job {
        final ServerLevel w;
        final Rec rec;
        final StructureDesign d;
        final int[] order;
        final Set<Long> statics = new HashSet<>();
        int phase, cursor, errors, lastPct = -1;

        Job(ServerLevel w, Rec rec, StructureDesign d) {
            this.w = w;
            this.rec = rec;
            this.d = d;
            int n = d.blocks.length / 4;
            Integer[] idx = new Integer[n];
            for (int i = 0; i < n; i++) {
                idx[i] = i;
                statics.add(BlockPos.asLong(d.blocks[i * 4], d.blocks[i * 4 + 1], d.blocks[i * 4 + 2]));
            }
            Arrays.sort(idx, (a, b) -> Integer.compare(d.blocks[a * 4 + 1], d.blocks[b * 4 + 1]));
            order = new int[n];
            for (int i = 0; i < n; i++) order[i] = idx[i];
        }

        @Override public String id() { return "plan:" + rec.id; }

        @Override public ServerLevel world() { return w; }

        @Override public AABB box() { return d.box(rec.anchor, rec.facing).expandTowards(0, -DEPTH, 0); }

        @Override
        public void retry() {
            phase = cursor = errors = 0;
            lastPct = -1;
        }

        @Override
        public boolean step(TickBuilder.Budget b) {
            int sets = 0, checks = 0, iter = 0, max = b.maxSets(), layer = d.w * d.d;
            BlockPos a = rec.anchor;
            Direction f = rec.facing;
            while (phase < 3 && sets < max && checks < max * 8) {
                if ((++iter & 63) == 0 && b.timeUp()) break;
                BlockPos at = a;
                try {
                    if (phase == 0) {
                        if (cursor >= (d.h - 1) * layer) { next(); continue; }
                        int c = cursor++, y = d.h - 1 - c / layer, rem = c % layer, z = rem / d.w, x = rem % d.w;
                        checks++;
                        if (statics.contains(BlockPos.asLong(x, y, z))) continue;
                        at = d.world(a, f, x, y, z);
                        if (w.getBlockState(at).isAir()) continue;
                        w.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                        sets++;
                    } else if (phase == 1) {
                        if (cursor >= layer) { next(); continue; }
                        int c = cursor++, z = c / d.w, x = c % d.w;
                        if (d.foundation < 0 || !statics.contains(BlockPos.asLong(x, 0, z))) continue;
                        BlockState fill = d.state(d.foundation, f);
                        for (int y = -1; y >= -DEPTH; y--) {
                            checks++;
                            at = d.world(a, f, x, y, z);
                            if (at.getY() < w.getMinBuildHeight() || w.getBlockState(at).isRedstoneConductor(w, at)) break;
                            if (w.getBlockEntity(at) != null) continue;
                            w.setBlock(at, fill, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                            sets++;
                        }
                    } else {
                        if (cursor >= order.length) { next(); continue; }
                        int i = order[cursor++] * 4;
                        checks++;
                        BlockState target = d.state(d.blocks[i + 3], f);
                        at = d.world(a, f, d.blocks[i], d.blocks[i + 1], d.blocks[i + 2]);
                        if (w.getBlockState(at) == target) continue;
                        w.setBlock(at, target, Block.UPDATE_CLIENTS);
                        sets++;
                    }
                } catch (Throwable t) {
                    if (++errors <= 20) TcgShop.LOGGER.warn("[plan] {} phase {}: block at {} failed ({}); skipping", rec.plan, phase, at.toShortString(), t.toString());
                    if (errors >= 500) throw new IllegalStateException("too many failed blocks", t);
                }
            }
            double done = phase == 0 ? 0.3 * cursor / Math.max(1, (d.h - 1) * layer) : phase == 1 ? 0.3 : phase == 2 ? 0.35 + 0.65 * cursor / Math.max(1, order.length) : 1;
            int pct = (int) (done * 100);
            if (lastPct < 0 || pct / 5 != lastPct / 5) {
                lastPct = pct;
                ServerPlayer o = w.getServer().getPlayerList().getPlayer(rec.owner);
                if (o != null) o.displayClientMessage(Component.translatable("tcgshop.prefab.progress", pct).withStyle(ChatFormatting.AQUA), true);
            }
            return phase >= 3;
        }

        private void next() {
            phase++;
            cursor = 0;
        }

        @Override
        public void finish(boolean ok) {
            JOBS.remove(id());
            State.get(w).remove(rec);
            BuildingPlans.Plan plan = BuildingPlans.byId(rec.plan);
            for (StructureDesign.Marker m : d.markers("windmill"))
                WAKES.add(new Wake(w, d.markerPos(rec.anchor, rec.facing, m), w.getServer().getTickCount() + 40));
            settle();
            if (ok && plan != null && plan.resident() != null && PlanConfig.INSTANCE.residents) moveIn(plan.resident());
            ServerPlayer o = w.getServer().getPlayerList().getPlayer(rec.owner);
            if (o == null) return;
            say(o, ok ? "tcgshop.plan.done" : "tcgshop.prefab.done_partial", ok ? ChatFormatting.GOLD : ChatFormatting.YELLOW);
            if (ok) dev.tcgshop.advancement.CardAdvancements.grant(o, "build_plan");
            if (ok) o.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1f);
        }

        /** Water starts to flow and redstone looks around once everything stands. */
        private void settle() {
            for (int i = 0; i + 3 < d.blocks.length; i += 4) {
                BlockState s = d.palette[d.blocks[i + 3]];
                if (s.getFluidState().isEmpty() && !s.isSignalSource()) continue;
                BlockPos at = d.world(rec.anchor, rec.facing, d.blocks[i], d.blocks[i + 1], d.blocks[i + 2]);
                if (!s.getFluidState().isEmpty()) w.scheduleTick(at, w.getFluidState(at).getType(), 5);
                w.updateNeighborsAt(at, w.getBlockState(at).getBlock());
            }
        }

        /** Somebody moves in: on the first free spot near the middle of the ground floor. */
        private void moveIn(String role) {
            BlockPos best = null;
            double bd = 1e9;
            for (int x = 1; x < d.w - 1; x++)
                for (int z = 2; z < d.d - 1; z++) {
                    if (!statics.contains(BlockPos.asLong(x, 0, z)) || statics.contains(BlockPos.asLong(x, 1, z)) || statics.contains(BlockPos.asLong(x, 2, z))) continue;
                    boolean roof = false;
                    for (int y = 3; y < d.h && !roof; y++) roof = statics.contains(BlockPos.asLong(x, y, z));
                    double q = Math.hypot(x - d.w / 2.0, z - d.d * 0.6) + (roof ? 0 : 50);
                    if (q < bd) {
                        bd = q;
                        best = d.world(rec.anchor, rec.facing, x, 1, z);
                    }
                }
            if (best != null) Townsfolk.moveIn(w, best, role);
        }
    }

    // ------------------------------------------------------------------ tick: outlines and bearings

    static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        if (!WAKES.isEmpty()) WAKES.removeIf(k -> {
            if (now < k.at) return false;
            startBearing(k.world, k.pos);
            return true;
        });
        if (PENDING.isEmpty() || now % 10 != 0) return;
        for (Iterator<Map.Entry<UUID, Pending>> it = PENDING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Pending> e = it.next();
            Pending q = e.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            StructureDesign d = q.spot.plan.design();
            if (p == null || d == null || now > q.expires || !p.level().dimension().equals(q.world)) it.remove();
            else outline(p, q.spot, d);
        }
    }

    /** Create's windmill bearing puts its sails together only when somebody clicks it: do that once. No compile-time dependency. */
    static boolean startBearing(ServerLevel w, BlockPos pos) {
        BlockEntity be = w.getBlockEntity(pos);
        if (be == null) return false;
        try {
            be.getClass().getMethod("assemble").invoke(be);
            return true;
        } catch (ReflectiveOperationException | LinkageError t) {
            TcgShop.LOGGER.warn("[plan] the windmill at {} has to be started by hand: {}", pos.toShortString(), t.toString());
            return false;
        }
    }

    private static void outline(ServerPlayer p, Spot s, StructureDesign d) {
        for (int y : new int[]{1, d.h - 1}) {
            for (int i = 0; i < d.w; i += 2) {
                dot(p, d.world(s.anchor, s.facing, i, y, 0), false);
                dot(p, d.world(s.anchor, s.facing, i, y, d.d - 1), false);
            }
            for (int i = 0; i < d.d; i += 2) {
                dot(p, d.world(s.anchor, s.facing, 0, y, i), false);
                dot(p, d.world(s.anchor, s.facing, d.w - 1, y, i), false);
            }
        }
        for (StructureDesign.Marker m : d.markers("door")) dot(p, d.markerPos(s.anchor, s.facing, m), true);
    }

    private static void dot(ServerPlayer p, BlockPos b, boolean door) {
        double x = b.getX() + 0.5, y = b.getY() + 0.2, z = b.getZ() + 0.5;
        if (door) p.serverLevel().sendParticles(p, ParticleTypes.HAPPY_VILLAGER, true, x, y, z, 2, 0.1, 0.3, 0.1, 0);
        else p.serverLevel().sendParticles(p, OUTLINE, true, x, y, z, 1, 0, 0, 0, 0);
    }

    /** Selftest: builds a plan right now, facing south. */
    static boolean buildNow(ServerLevel w, BuildingPlans.Plan plan, BlockPos anchor, UUID owner, int maxTicks) {
        StructureDesign d = plan.design();
        if (d == null) return false;
        Rec r = new Rec(UUID.randomUUID(), owner, plan.id(), anchor, Direction.SOUTH);
        r.attempts = 1;
        State.get(w).add(r);
        submit(w, r, d);
        TickBuilder.drain(w.getServer(), "plan:" + r.id, maxTicks);
        return !JOBS.containsKey("plan:" + r.id);
    }
}
