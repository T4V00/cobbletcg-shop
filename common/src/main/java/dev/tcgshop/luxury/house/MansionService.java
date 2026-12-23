package dev.tcgshop.luxury.house;

import dev.masterball.api.platform.event.ServerEvents;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.tcgshop.TcgShop;
import dev.tcgshop.luxury.LuxuryBlocks;
import dev.tcgshop.luxury.LuxuryConfig;
import dev.tcgshop.luxury.StatueBlock;
import dev.tcgshop.luxury.StatuePartBlock;
import dev.tcgshop.luxury.StatuePieceBlock;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * Logic of the MasterBall Mansion Key: particle preview, sneak-to-confirm, safety
 * checks, construction start ({@link MansionBuilder}) and test commands.
 * <p>
 * Rules: only in open-sky worlds (neither Nether nor End), standing on the ground, with height for the foundations and the
 * roof, inside the world border and outside spawn protection, without overlapping other players' shops (ShopZones) or another
 * mansion. Overlapping your own shop is allowed, with a warning (it would destroy it). The terrain is flattened (warning).
 * <p>
 * 1.4.0 (M): {@code /tcgshop mansion} shows the owner's estate (design, legendary) and {@code /tcgshop mansion rebuild}
 * (+ {@code confirm}) rebuilds a finished estate with the current design, through the same pre-build checks as a new
 * one (non-empty chests and other players' statues / displays refuse it); the estate's own design statues don't count
 * as "a statue in the way". The op command {@code /tcgshop debug mansion resume <owner>} also builds the current design.
 */
public final class MansionService {
    /** Seconds to confirm after the preview. */
    public static final int CONFIRM_SECONDS = 10;
    private static final int MAX_JOBS = 4;
    /** Ticks between two previews by the same player (each one samples a lot of terrain). */
    private static final int PREVIEW_COOLDOWN = 50;

    private record Pending(MansionPlan plan, ResourceKey<Level> world, long expires) {}

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static final Map<UUID, Long> LAST_PREVIEW = new HashMap<>();
    /** Rebuilds waiting for "/tcgshop mansion rebuild confirm": player -> (record id, expiry tick). */
    private record PendingRebuild(UUID record, long expires) {}

    private static final Map<UUID, PendingRebuild> PENDING_REBUILD = new HashMap<>();
    /** Seconds to confirm a rebuild. */
    public static final int REBUILD_CONFIRM_SECONDS = 30;
    private static final DustParticleOptions OUTLINE = new DustParticleOptions(new Vector3f(1.0f, 0.78f, 0.25f), 1.6f);

    private MansionService() {}

    /** Server hooks (called from LuxuryBlocks.register). */
    public static void register() {
        dev.tcgshop.world.build.TickBuilder.register(); // 1.9.0: the shared build queue runs the mansion builds
        ServerEvents.TICK_END.register(server -> {
            tickPreviews(server);
            MansionPokemon.tick(server);
        });
        ServerEvents.STARTED.register(server -> {
            MansionPokemon.installHooks();
            MansionBuilder.resumeAll(server);
        });
        ServerEvents.STOPPING.register(server -> {
            MansionBuilder.clear();
            PENDING.clear();
            LAST_PREVIEW.clear();
            PENDING_REBUILD.clear();
            MansionPokemon.clear();
        });
        MansionLoot.register();
        ServerEvents.ENTITY_LOAD.register((entity, world) -> MansionPokemon.onLoad(entity));
    }

    // ------------------------------------------------------------------ key

    /** Right-click with the key (server). */
    public static void onKeyUse(ServerPlayer player, InteractionHand hand) {
        ServerLevel world = player.serverLevel();
        long now = world.getServer().getTickCount();
        Pending p = PENDING.get(player.getUUID());
        if (player.isShiftKeyDown() && p != null) {
            PENDING.remove(player.getUUID());
            if (now > p.expires || !p.world.equals(world.dimension())) {
                player.displayClientMessage(Component.translatable("tcgshop.mansion.err_expired").withStyle(ChatFormatting.RED), false);
                return;
            }
            confirm(player, hand, p.plan);
            return;
        }
        preview(player);
    }

    private static void preview(ServerPlayer player) {
        ServerLevel world = player.serverLevel();
        if (!player.onGround()) {
            player.displayClientMessage(Component.translatable("tcgshop.mansion.err_ground").withStyle(ChatFormatting.RED), true);
            return;
        }
        long now = world.getServer().getTickCount();
        Long last = LAST_PREVIEW.get(player.getUUID());
        if (last != null && now >= last && now - last < PREVIEW_COOLDOWN) {
            player.displayClientMessage(Component.translatable("tcgshop.mansion.err_cooldown").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        LAST_PREVIEW.put(player.getUUID(), now);
        MansionPlan plan = MansionPlan.inFrontOf(player.blockPosition(), player.getDirection());
        List<Component> warnings = new ArrayList<>();
        Component err = check(player, world, plan, warnings, false, false);
        if (err != null) {
            player.displayClientMessage(err.copy().withStyle(ChatFormatting.RED), false);
            PENDING.remove(player.getUUID());
            return;
        }
        PENDING.put(player.getUUID(), new Pending(plan, world.dimension(), world.getServer().getTickCount() + CONFIRM_SECONDS * 20L));
        player.displayClientMessage(Component.translatable("tcgshop.mansion.preview").withStyle(ChatFormatting.GOLD), false);
        for (Component w : warnings) player.displayClientMessage(warning(w), false);
        player.displayClientMessage(Component.translatable("tcgshop.mansion.confirm_hint", CONFIRM_SECONDS).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), false);
        player.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.8f, 1.2f);
        showOutline(player, plan);
    }

    private static void confirm(ServerPlayer player, InteractionHand hand, MansionPlan plan) {
        ItemStack st = player.getItemInHand(hand);
        if (!st.is(LuxuryBlocks.MANSION_KEY)) return;
        ServerLevel world = player.serverLevel();
        Component err = check(player, world, plan, new ArrayList<>(), false, true);
        if (err != null) {
            player.displayClientMessage(err.copy().withStyle(ChatFormatting.RED), false);
            return;
        }
        if (!start(world, player, plan)) return;
        if (!player.isCreative()) st.shrink(1); // the key is only consumed if construction has started
        player.displayClientMessage(Component.translatable("tcgshop.mansion.started").withStyle(ChatFormatting.GOLD), false);
        player.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1.0f);
        if (player.getServer() != null)
            player.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("tcgshop.mansion.announce", player.getDisplayName())
                    .withStyle(ChatFormatting.LIGHT_PURPLE), false);
    }

    /** Registers the mansion and queues the construction job. false (with a message) if not possible. */
    static boolean start(ServerLevel world, ServerPlayer owner, MansionPlan plan) {
        if (MansionBuilder.busy(owner.getUUID())) {
            owner.displayClientMessage(Component.translatable("tcgshop.mansion.err_busy").withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (MansionBuilder.queued() >= MAX_JOBS) {
            owner.displayClientMessage(Component.translatable("tcgshop.mansion.err_queue").withStyle(ChatFormatting.RED), false);
            return false;
        }
        MansionState.Record r = new MansionState.Record(UUID.randomUUID(), owner.getUUID(), owner.getName().getString(),
                plan.origin, plan.facing, world.getRandom().nextLong());
        r.createdDay = world.getDayTime() / 24000L;
        r.attempts = 1;
        r.designVersion = MansionDesign.VERSION;
        // 1.4.0: the estate's legendary is decided now (from the seed) and stored; it spawns when the build is done
        if (LuxuryConfig.INSTANCE.mansionLegendary && dev.tcgshop.compat.CobblemonActors.available()) r.legendary = MansionPokemon.pickFor(r.seed);
        MansionDesign design;
        try {
            design = MansionDesign.generate(r.seed);
        } catch (Throwable t) {
            TcgShop.LOGGER.error("[mansion] design failed", t);
            owner.displayClientMessage(Component.translatable("tcgshop.mansion.failed").withStyle(ChatFormatting.RED), false);
            return false;
        }
        MansionState.get(world).add(r);
        MansionBuilder.start(world, r, design);
        TcgShop.LOGGER.info("[mansion] {} starts a mansion at {} facing {} ({} blocks)", r.ownerName, plan.origin,
                plan.facing.getSerializedName(), design.blockCount());
        return true;
    }

    /**
     * Safety checks. null = allowed; otherwise, the reason. warnings receives the warnings (terrain, water, own
     * shop). force = skip the shop and mansion checks (test command only).
     */
    @Nullable
    static Component check(ServerPlayer player, ServerLevel world, MansionPlan plan, List<Component> warnings, boolean force, boolean loadChunks) {
        return check(player, world, plan, warnings, force, loadChunks, null, null);
    }

    /**
     * Same checks; self / design = rebuilding that estate with that design: the estate doesn't overlap itself and its
     * own statues (the 0.9.5 design's, or the current design's standing exactly as designed) are not "in the way".
     */
    @Nullable
    static Component check(ServerPlayer player, ServerLevel world, MansionPlan plan, List<Component> warnings, boolean force, boolean loadChunks,
                           @Nullable MansionState.Record self, @Nullable MansionDesign design) {
        if (world.dimensionType().hasCeiling() || !world.dimensionType().hasSkyLight() || world.dimension() == Level.END)
            return Component.translatable("tcgshop.mansion.err_dimension");
        AABB box = plan.box();
        if (box.minY < world.getMinBuildHeight() || box.maxY > world.getMaxBuildHeight())
            return Component.translatable("tcgshop.mansion.err_height", MansionDesign.Y_MAX + 1, -MansionDesign.Y_MIN);
        // world border and protections (from other mods too): probe grid every 14 blocks at most
        WorldBorder border = world.getWorldBorder();
        for (int lz : PROBE)
            for (int lx : PROBE) {
                BlockPos p = plan.world(lx, 0, lz);
                if (!border.isWithinBounds(p) || !world.mayInteract(player, p)) return Component.translatable("tcgshop.mansion.err_border");
            }
        // spawn protection: the whole square against the box (it fits between two probes if the radius is small)
        MinecraftServer server = world.getServer();
        int radius = server.getSpawnProtectionRadius();
        BlockPos spawn = world.getSharedSpawnPos();
        if (radius > 0 && server.isUnderSpawnProtection(world, spawn, player)
                && spawn.getX() - radius < box.maxX && spawn.getX() + radius >= box.minX
                && spawn.getZ() - radius < box.maxZ && spawn.getZ() + radius >= box.minZ)
            return Component.translatable("tcgshop.mansion.err_border");
        List<AABB> ownZones = new ArrayList<>();
        if (!force) {
            for (ShopZones.Zone z : ShopZones.get(world).all()) {
                if (!z.box().intersects(box)) continue;
                if (z.owner.equals(player.getUUID())) {
                    ownZones.add(z.box());
                    warnings.add(Component.translatable("tcgshop.mansion.warn_own_shop").withStyle(ChatFormatting.RED));
                } else return Component.translatable("tcgshop.mansion.err_shop", z.ownerName);
            }
            for (MansionState.Record other : MansionState.get(world).all())
                if (other != self && other.box().intersects(box)) return Component.translatable("tcgshop.mansion.err_mansion", other.ownerName);
            if (MansionBuilder.overlapsJob(world, box)) return Component.translatable("tcgshop.mansion.err_mansion", "?");
            // 1.9.0: never over a village card shop, the TCG Tower or a TCG gym
            if (dev.tcgshop.world.protect.ProtectedBoxes.intersects(world, box, dev.tcgshop.world.protect.ProtectedBoxes.Kind.NPC_SHOP,
                    dev.tcgshop.world.protect.ProtectedBoxes.Kind.TOWER, dev.tcgshop.world.protect.ProtectedBoxes.Kind.GYM))
                return Component.translatable("tcgshop.prefab.err_protected");
            if (!dev.tcgshop.compat.FtbChunksCompat.canEditBox(player, box)) return Component.translatable("tcgshop.compat.ftb.claimed"); // 2.1.0: FTB Chunks claims
        }
        // what construction would erase without a trace: displays, non-empty chests and luxury statues
        int x0 = (int) box.minX, x1 = (int) box.maxX - 1, y0 = (int) box.minY, y1 = (int) box.maxY - 1, z0 = (int) box.minZ, z1 = (int) box.maxZ - 1;
        int unloaded = 0, ownDisplays = 0;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                // the preview does not load chunks (no lag spikes); confirming does, once
                LevelChunk ch = loadChunks ? world.getChunk(cx, cz) : world.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) {
                    unloaded++;
                    continue;
                }
                if (force) continue;
                for (BlockEntity be : ch.getBlockEntities().values()) {
                    BlockPos bp = be.getBlockPos();
                    if (!inside(bp, x0, y0, z0, x1, y1, z1)) continue;
                    if (be instanceof ShopDisplayBlockEntity d) {
                        boolean mine = d.owner != null ? d.owner.equals(player.getUUID()) : (d.isEmpty() || inAny(ownZones, bp));
                        if (!mine) return Component.translatable("tcgshop.mansion.err_display", bp.toShortString());
                        if (!d.isEmpty()) ownDisplays++;
                        continue;
                    }
                    if (be instanceof RandomizableContainerBlockEntity l && l.getLootTable() != null) continue; // unopened natural chest
                    if (be instanceof Container inv && !inv.isEmpty())
                        return Component.translatable("tcgshop.mansion.err_container", bp.toShortString());
                }
                BlockPos statue = findStatue(ch, x0, y0, z0, x1, y1, z1, self == null ? null : ownStatue(self, plan, design));
                if (statue != null) return Component.translatable("tcgshop.mansion.err_statue", statue.toShortString());
            }
        if (unloaded > 0) warnings.add(Component.translatable("tcgshop.mansion.warn_unloaded"));
        if (ownDisplays > 0) warnings.add(Component.translatable("tcgshop.mansion.warn_own_displays", ownDisplays).withStyle(ChatFormatting.RED));
        // samples 1 in every 9 columns (loaded chunks only): terrain to flatten, water, overhangs above the
        // roof (anything past Y_MAX is not cleared) and gaps below the foundations
        int solid = 0, water = 0, overhang = 0, hollow = 0;
        int roof = plan.origin.getY() + MansionDesign.Y_MAX;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int z = 1; z < MansionDesign.D; z += 3)
            for (int x = 1; x < MansionDesign.W; x += 3) {
                plan.world(x, 0, z, m);
                if (!world.getChunkSource().hasChunk(m.getX() >> 4, m.getZ() >> 4)) continue;
                if (world.getHeight(Heightmap.Types.WORLD_SURFACE, m.getX(), m.getZ()) - 1 > roof) overhang++;
                for (int y = 0; y <= 30; y++) {
                    plan.world(x, y, z, m);
                    var s = world.getBlockState(m);
                    if (s.isAir()) continue;
                    if (!s.getFluidState().isEmpty()) water++;
                    else solid++;
                }
                boolean firm = false;
                for (int y = -1; y >= MansionDesign.Y_MIN && !firm; y--) {
                    plan.world(x, y, z, m);
                    firm = world.getBlockState(m).isRedstoneConductor(world, m);
                }
                if (!firm) hollow++;
            }
        if (solid > 0) warnings.add(Component.translatable("tcgshop.mansion.warn_terrain", solid * 9));
        if (water > 0) warnings.add(Component.translatable("tcgshop.mansion.warn_water"));
        if (overhang > 0) warnings.add(Component.translatable("tcgshop.mansion.warn_overhang", MansionDesign.Y_MAX).withStyle(ChatFormatting.RED));
        if (hollow > 8) warnings.add(Component.translatable("tcgshop.mansion.warn_hollow"));
        return null;
    }

    /** Local probes every 14 blocks at most (smaller than any default spawn protection). */
    private static final int[] PROBE = {0, 14, 28, 42, 56, 70, 84, 98, MansionDesign.W - 1};

    private static boolean inside(BlockPos p, int x0, int y0, int z0, int x1, int y1, int z1) {
        return p.getX() >= x0 && p.getX() <= x1 && p.getY() >= y0 && p.getY() <= y1 && p.getZ() >= z0 && p.getZ() <= z1;
    }

    private static boolean inAny(List<AABB> boxes, BlockPos p) {
        for (AABB b : boxes) if (b.contains(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)) return true;
        return false;
    }

    private static boolean isStatueBlock(net.minecraft.world.level.block.state.BlockState s) {
        return s.getBlock() instanceof StatueBlock || s.getBlock() instanceof StatuePieceBlock || s.getBlock() instanceof StatuePartBlock;
    }

    /**
     * First luxury statue of that chunk with any block inside the box (checks each section's palette before scanning
     * it): its base, or the block itself if it belongs to no statue. Pieces count too: a 1.2 statue reaches 2 blocks
     * out and 5 up from its base, and clearing one piece would break (drop) the whole statue even with its base outside
     * the box. Public for the statue selftest.
     */
    @Nullable
    public static BlockPos findStatue(LevelChunk ch, int x0, int y0, int z0, int x1, int y1, int z1) {
        return findStatue(ch, x0, y0, z0, x1, y1, z1, null);
    }

    /** Same, skipping the statues whose base the predicate calls the estate's own (base position, base state). */
    @Nullable
    static BlockPos findStatue(LevelChunk ch, int x0, int y0, int z0, int x1, int y1, int z1, @Nullable BiPredicate<BlockPos, BlockState> own) {
        LevelChunkSection[] secs = ch.getSections();
        int bx = ch.getPos().getMinBlockX(), bz = ch.getPos().getMinBlockZ();
        for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
            int idx = ch.getSectionIndexFromSectionY(sy);
            if (idx < 0 || idx >= secs.length) continue;
            LevelChunkSection sec = secs[idx];
            if (sec == null || sec.hasOnlyAir() || !sec.getStates().maybeHas(MansionService::isStatueBlock)) continue;
            for (int y = 0; y < 16; y++)
                for (int z = 0; z < 16; z++)
                    for (int x = 0; x < 16; x++) {
                        var s = sec.getBlockState(x, y, z);
                        if (!isStatueBlock(s)) continue;
                        BlockPos p = new BlockPos(bx + x, (sy << 4) + y, bz + z);
                        if (!inside(p, x0, y0, z0, x1, y1, z1)) continue;
                        BlockPos base = StatueBlock.baseOf(ch.getLevel(), p, s);
                        if (base != null && own != null && own.test(base, ch.getLevel().getBlockState(base))) continue;
                        return base != null ? base : p;
                    }
        }
        return null;
    }

    /** The estate's own statues for a rebuild: the 0.9.5 design's (older estates) or the design's, standing as designed. */
    static BiPredicate<BlockPos, BlockState> ownStatue(MansionState.Record rec, MansionPlan plan, @Nullable MansionDesign design) {
        return (base, state) -> {
            if (rec.designVersion < MansionDesign.VERSION && MansionBuilder.ownOldStatue(plan, base, state)) return true;
            if (design == null) return false;
            int[] l = plan.local(base);
            MansionDesign.Deco d = design.decoAt(l[0], l[1], l[2]);
            return d != null && d.statue() >= 0 && state == MansionBuilder.rotated(plan, d.state());
        };
    }

    // ------------------------------------------------------------------ rebuild with the current design

    /** The player's finished estate (the latest one), with its world. */
    @Nullable
    private static Found ownEstate(MinecraftServer server, UUID owner) {
        Found f = null;
        for (ServerLevel w : server.getAllLevels())
            for (MansionState.Record r : MansionState.get(w).all())
                if (r.owner.equals(owner)) f = new Found(w, r);
        return f;
    }

    /** /tcgshop mansion [rebuild [confirm]] (any player, for their own estate). */
    public static LiteralArgumentBuilder<CommandSourceStack> playerNode() {
        return Commands.literal("mansion")
                .executes(ctx -> info(ctx.getSource().getPlayerOrException()))
                .then(Commands.literal("rebuild")
                        .executes(ctx -> rebuildPreview(ctx.getSource().getPlayerOrException()))
                        .then(Commands.literal("confirm").executes(ctx -> rebuildConfirm(ctx.getSource().getPlayerOrException()))));
    }

    private static int info(ServerPlayer p) {
        Found f = ownEstate(p.getServer(), p.getUUID());
        if (f == null) {
            p.displayClientMessage(Component.translatable("tcgshop.mansion.rebuild.err_none").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        MansionState.Record r = f.rec;
        Component design = Component.translatable(r.designVersion >= MansionDesign.VERSION ? "tcgshop.mansion.info.design_new" : "tcgshop.mansion.info.design_old");
        Component legend = r.legendary == null || r.legendary.isEmpty() ? Component.translatable("tcgshop.mansion.info.no_legendary")
                : MansionPokemon.speciesName(r.legendary).withStyle(ChatFormatting.LIGHT_PURPLE);
        p.displayClientMessage(Component.translatable("tcgshop.mansion.info", r.origin.toShortString(), design, legend).withStyle(ChatFormatting.GOLD), false);
        if (r.done && r.designVersion < MansionDesign.VERSION)
            p.displayClientMessage(Component.translatable("tcgshop.mansion.rebuild_hint").withStyle(ChatFormatting.YELLOW), false);
        return 1;
    }

    private static int rebuildPreview(ServerPlayer p) {
        Found f = ownEstate(p.getServer(), p.getUUID());
        if (f == null || !f.rec.done) {
            p.displayClientMessage(Component.translatable(f == null ? "tcgshop.mansion.rebuild.err_none" : "tcgshop.mansion.err_busy").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (MansionBuilder.running(f.rec) || MansionBuilder.busy(p.getUUID())) {
            p.displayClientMessage(Component.translatable("tcgshop.mansion.err_busy").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        // same gate as the key preview: each check scans ~49 chunks and samples a lot of terrain. The confirm needs a
        // pending preview (consumed on use), so it is rate-limited by this too.
        long now = p.getServer().getTickCount();
        Long last = LAST_PREVIEW.get(p.getUUID());
        if (last != null && now >= last && now - last < PREVIEW_COOLDOWN) {
            p.displayClientMessage(Component.translatable("tcgshop.mansion.err_cooldown").withStyle(ChatFormatting.GRAY), true);
            return 0;
        }
        LAST_PREVIEW.put(p.getUUID(), now);
        MansionDesign design = MansionDesign.generate(f.rec.seed);
        List<Component> warnings = new ArrayList<>();
        Component err = check(p, f.world, f.rec.plan(), warnings, false, false, f.rec, design);
        if (err != null) {
            p.displayClientMessage(err.copy().withStyle(ChatFormatting.RED), false);
            return 0;
        }
        PENDING_REBUILD.put(p.getUUID(), new PendingRebuild(f.rec.id, p.getServer().getTickCount() + REBUILD_CONFIRM_SECONDS * 20L));
        p.displayClientMessage(Component.translatable("tcgshop.mansion.rebuild.preview").withStyle(ChatFormatting.GOLD), false);
        for (Component w : warnings) p.displayClientMessage(warning(w), false);
        p.displayClientMessage(Component.translatable("tcgshop.mansion.rebuild.confirm", REBUILD_CONFIRM_SECONDS).withStyle(s -> s
                .withColor(ChatFormatting.GREEN).withBold(true)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/tcgshop mansion rebuild confirm"))), false);
        return 1;
    }

    private static int rebuildConfirm(ServerPlayer p) {
        PendingRebuild pr = PENDING_REBUILD.remove(p.getUUID());
        Found f = ownEstate(p.getServer(), p.getUUID());
        if (pr == null || f == null || !f.rec.id.equals(pr.record) || p.getServer().getTickCount() > pr.expires) {
            p.displayClientMessage(Component.translatable("tcgshop.mansion.rebuild.err_expired").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (!f.rec.done || MansionBuilder.running(f.rec) || MansionBuilder.busy(p.getUUID())) {
            p.displayClientMessage(Component.translatable("tcgshop.mansion.err_busy").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (MansionBuilder.queued() >= MAX_JOBS) {
            p.displayClientMessage(Component.translatable("tcgshop.mansion.err_queue").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        MansionDesign design = MansionDesign.generate(f.rec.seed);
        Component err = check(p, f.world, f.rec.plan(), new ArrayList<>(), false, true, f.rec, design);
        if (err != null) {
            p.displayClientMessage(err.copy().withStyle(ChatFormatting.RED), false);
            return 0;
        }
        rebuild(f.world, f.rec, design);
        p.displayClientMessage(Component.translatable("tcgshop.mansion.rebuild.started").withStyle(ChatFormatting.GOLD), false);
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1.0f);
        return 1;
    }

    /**
     * Queues a rebuild of a finished estate with that design (checks already done by the caller). rec.designVersion
     * keeps the old generation until the build reaches its last phase (so a resume still recognises the old statues);
     * remapHomes already targets the current design.
     */
    static void rebuild(ServerLevel world, MansionState.Record rec, MansionDesign design) {
        if (rec.designVersion != MansionDesign.VERSION) MansionPokemon.remapHomes(rec, design, rec.plan());
        rec.done = false;
        rec.attempts = 1;
        MansionState.get(world).setDirty();
        MansionBuilder.start(world, rec, design);
        TcgShop.LOGGER.info("[mansion] {} rebuilds the mansion at {} with design {}", rec.ownerName, rec.origin, MansionDesign.VERSION);
    }

    // ------------------------------------------------------------------ preview

    private static void tickPreviews(MinecraftServer server) {
        if (PENDING.isEmpty() || server.getTickCount() % 10 != 0) return;
        long now = server.getTickCount();
        for (Iterator<Map.Entry<UUID, Pending>> it = PENDING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Pending> e = it.next();
            Pending p = e.getValue();
            ServerPlayer pl = server.getPlayerList().getPlayer(e.getKey());
            if (pl == null || now > p.expires || !pl.serverLevel().dimension().equals(p.world)) {
                if (pl != null && now > p.expires) pl.displayClientMessage(Component.translatable("tcgshop.mansion.err_expired").withStyle(ChatFormatting.GRAY), true);
                it.remove();
                continue;
            }
            showOutline(pl, p.plan);
        }
    }

    /** Outline of the estate (every 2 blocks) and the gate marked in green, only for that player. */
    private static void showOutline(ServerPlayer pl, MansionPlan plan) {
        ServerLevel w = pl.serverLevel();
        int W = MansionDesign.W, D = MansionDesign.D;
        for (int i = 0; i < W; i += 2) {
            dot(pl, w, plan.world(i, 1, 0), false);
            dot(pl, w, plan.world(i, 1, D - 1), false);
        }
        for (int i = 0; i < D; i += 2) {
            dot(pl, w, plan.world(0, 1, i), false);
            dot(pl, w, plan.world(W - 1, 1, i), false);
        }
        for (int x = 45; x <= 54; x++) dot(pl, w, plan.world(x, 1, 0), true);
    }

    private static void dot(ServerPlayer pl, ServerLevel w, BlockPos p, boolean gate) {
        double x = p.getX() + 0.5, y = p.getY() + 0.2, z = p.getZ() + 0.5;
        if (gate) w.sendParticles(pl, ParticleTypes.HAPPY_VILLAGER, true, x, y, z, 1, 0.1, 0.3, 0.1, 0);
        else w.sendParticles(pl, OUTLINE, true, x, y, z, 1, 0, 0, 0, 0);
    }

    // ------------------------------------------------------------------ tests

    /** Warning in yellow, except those that already carry their color (severe ones are red). */
    private static Component warning(Component w) {
        return w.getStyle().getColor() != null ? w : w.copy().withStyle(ChatFormatting.YELLOW);
    }

    /**
     * /tcgshop debug mansion [force|dry]: builds in front of the player without a key (op).
     * /tcgshop debug mansion list | resume &lt;owner&gt; | remove &lt;owner&gt;: list, put back under construction (repairs whatever
     * is missing) or delete a mansion's record (the blocks stay).
     */
    public static LiteralArgumentBuilder<CommandSourceStack> debugNode() {
        return Commands.literal("mansion")
                .executes(ctx -> debugBuild(ctx.getSource(), false))
                .then(Commands.literal("force").executes(ctx -> debugBuild(ctx.getSource(), true)))
                .then(Commands.literal("list").executes(ctx -> debugList(ctx.getSource())))
                .then(Commands.literal("resume").then(Commands.argument("owner", StringArgumentType.word())
                        .executes(ctx -> debugResume(ctx.getSource(), StringArgumentType.getString(ctx, "owner")))))
                .then(Commands.literal("remove").then(Commands.argument("owner", StringArgumentType.word())
                        .executes(ctx -> debugRemove(ctx.getSource(), StringArgumentType.getString(ctx, "owner")))))
                .then(Commands.literal("dry").executes(ctx -> {
                    int n = selfTest(ctx.getSource().getServer());
                    ctx.getSource().sendSuccess(() -> Component.literal("[mansion] design OK: " + n + " blocks"), false);
                    return 1;
                }));
    }

    private static int debugBuild(CommandSourceStack src, boolean force) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = src.getPlayerOrException();
        ServerLevel world = player.serverLevel();
        MansionPlan plan = MansionPlan.inFrontOf(player.blockPosition(), player.getDirection());
        List<Component> warnings = new ArrayList<>();
        Component err = check(player, world, plan, warnings, force, true);
        if (err != null) {
            src.sendFailure(err);
            return 0;
        }
        for (Component w : warnings) player.displayClientMessage(warning(w), false);
        if (!start(world, player, plan)) return 0;
        src.sendSuccess(() -> Component.translatable("tcgshop.mansion.started").withStyle(ChatFormatting.GOLD), true);
        return 1;
    }

    private record Found(ServerLevel world, MansionState.Record rec) {}

    /** That owner's mansion (name or UUID): the latest unfinished one first, otherwise the latest. */
    @Nullable
    private static Found find(MinecraftServer server, String who) {
        Found unfinished = null, any = null;
        for (ServerLevel w : server.getAllLevels())
            for (MansionState.Record r : MansionState.get(w).all()) {
                if (!who.equalsIgnoreCase(r.ownerName) && !who.equalsIgnoreCase(r.owner.toString())) continue;
                any = new Found(w, r);
                if (!r.done) unfinished = any;
            }
        return unfinished != null ? unfinished : any;
    }

    private static int debugList(CommandSourceStack src) {
        int n = 0;
        for (ServerLevel w : src.getServer().getAllLevels())
            for (MansionState.Record r : MansionState.get(w).all()) {
                n++;
                String line = "[mansion] " + r.ownerName + " in " + w.dimension().location() + " " + r.origin.toShortString()
                        + " (" + r.facing.getSerializedName() + ") " + (MansionBuilder.running(r) ? "BUILDING" : r.done ? "finished" : "UNFINISHED")
                        + ", attempts " + r.attempts;
                src.sendSuccess(() -> Component.literal(line), false);
            }
        if (n == 0) src.sendSuccess(() -> Component.literal("[mansion] no mansions registered"), false);
        return n;
    }

    private static int debugResume(CommandSourceStack src, String who) {
        Found f = find(src.getServer(), who);
        if (f == null) {
            src.sendFailure(Component.literal("[mansion] no mansion found for " + who));
            return 0;
        }
        if (!MansionBuilder.requeue(f.world, f.rec)) {
            src.sendFailure(Component.literal("[mansion] " + f.rec.ownerName + "'s build is already running"));
            return 0;
        }
        src.sendSuccess(() -> Component.literal("[mansion] " + f.rec.ownerName + "'s build at " + f.rec.origin.toShortString() + " is back in the queue"), true);
        return 1;
    }

    private static int debugRemove(CommandSourceStack src, String who) {
        Found f = find(src.getServer(), who);
        if (f == null) {
            src.sendFailure(Component.literal("[mansion] no mansion found for " + who));
            return 0;
        }
        MansionBuilder.cancel(f.rec);
        MansionState.get(f.world).remove(f.rec);
        src.sendSuccess(() -> Component.literal("[mansion] record of " + f.rec.ownerName + "'s mansion at " + f.rec.origin.toShortString()
                + " deleted (the blocks and residents stay)"), true);
        return 1;
    }

    /**
     * Dry run of the generator (selftest "mansion"): generates the estate headlessly and checks that it makes sense.
     * 1.4.0 (M): counts, no design conflict, every statue full-size with its whole footprint free in all four plan
     * rotations, chests / barrels with every loot kind and their loot tables loaded and modest, no dark spot left,
     * resident and legendary spots open, the legendary pick deterministic per estate (and kept across a save), and old
     * save records reading as the 0.9.5 design. Throws on failure.
     */
    public static int selfTest(MinecraftServer server) {
        long t0 = System.nanoTime();
        MansionDesign d = MansionDesign.generateFresh(12345L);
        long genMs = (System.nanoTime() - t0) / 1_000_000L;
        int n = d.blockCount();
        int deco = d.decor().size();
        TcgShop.LOGGER.info("[selftest] mansion: {} blocks ({} decoration, {} residents, {} statues, {} hidden lights; furnies={}, cobblemon={}, plushies={}) in {} ms",
                n, deco, d.residents.size(), d.statues.size(), d.hiddenLights, d.furnies, d.cobblemon, d.plush, genMs);
        if (n < 25_000) throw new IllegalStateException("the mansion has too few blocks: " + n);
        if (deco < 800) throw new IllegalStateException("the mansion has too little decoration: " + deco);
        if (d.conflicts != 0) throw new IllegalStateException(d.conflicts + " design blocks were thrown into a statue's footprint");
        if (MansionDesign.generateFresh(12345L).blockCount() != n) throw new IllegalStateException("the design is not deterministic");
        // orientation: local south points where the player is facing; local() inverts world()
        MansionPlan p = MansionPlan.inFrontOf(BlockPos.ZERO, net.minecraft.core.Direction.EAST);
        if (p.world(50, 0, 99).getX() <= p.world(50, 0, 0).getX()) throw new IllegalStateException("wrong estate orientation");
        // statues: full size, whole footprint inside its reserved box and free, in every plan rotation
        if (d.statues.size() < 9) throw new IllegalStateException("only " + d.statues.size() + " statues");
        for (net.minecraft.core.Direction f : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            MansionPlan plan = new MansionPlan(new BlockPos(1000, 64, -2000), f);
            int[] back = plan.local(plan.world(17, 3, 81));
            if (back[0] != 17 || back[1] != 3 || back[2] != 81) throw new IllegalStateException("MansionPlan.local is not world's inverse (" + f + ")");
            for (MansionDesign.StatueSpec s : d.statues) {
                MansionDesign.Deco base = d.decoAt(s.x(), s.y(), s.z());
                if (base == null || base.statue() != s.index()) throw new IllegalStateException("statue " + s.index() + " has no base");
                BlockState ws = MansionBuilder.rotated(plan, base.state());
                net.minecraft.core.Direction wf = plan.dir(s.facing());
                if (StatueBlock.isLegacy(ws) || ws.getValue(StatueBlock.FACING) != wf)
                    throw new IllegalStateException("statue " + s.index() + " is legacy or faces the wrong way when facing " + f);
                BlockPos wb = plan.world(s.x(), s.y(), s.z());
                for (int c = 0; c < s.tier().cellCount(); c++) {
                    int[] l = plan.local(wb.offset(s.tier().cellOffset(c, wf)));
                    if (!d.inStatueBox(l[0], l[1], l[2]))
                        throw new IllegalStateException(s.tier().key + " statue at " + s.x() + "," + s.y() + "," + s.z() + ": cell " + c + " leaves its box when facing " + f);
                    if (c > 0 && (d.cell(l[0], l[1], l[2]) != MansionDesign.AIR || d.decoAt(l[0], l[1], l[2]) != null))
                        throw new IllegalStateException(s.tier().key + " statue at " + s.x() + "," + s.y() + "," + s.z() + ": cell " + c + " overlaps the design when facing " + f);
                }
            }
        }
        // chests, barrels and the welcome loot
        int chests = 0, doubles = 0, barrels = 0, looted = 0;
        java.util.Set<String> kinds = new java.util.TreeSet<>();
        for (MansionDesign.Deco x : d.decor()) {
            if (x.state().getBlock() instanceof net.minecraft.world.level.block.ChestBlock) {
                chests++;
                if (x.state().getValue(net.minecraft.world.level.block.ChestBlock.TYPE) == net.minecraft.world.level.block.state.properties.ChestType.LEFT) doubles++;
            }
            if (x.state().is(net.minecraft.world.level.block.Blocks.BARREL)) barrels++;
            if (x.loot() != null) {
                looted++;
                kinds.add(x.loot());
            }
        }
        if (chests < 12 || doubles < 4 || barrels < 6 || looted < 10 || !kinds.containsAll(MansionLoot.KINDS))
            throw new IllegalStateException("chests " + chests + " (" + doubles + " double), barrels " + barrels + ", with loot " + looted + ", kinds " + kinds);
        if (server != null) {
            ServerLevel w = server.overworld();
            for (String k : MansionLoot.KINDS) {
                var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,
                        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "chests/mansion_" + k));
                var table = server.reloadableRegistries().getLootTable(key);
                if (table == net.minecraft.world.level.storage.loot.LootTable.EMPTY) throw new IllegalStateException("loot table " + key.location() + " is missing");
                int items = 0, stacks = 0;
                for (int r = 0; r < 200; r++) {
                    var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(w)
                            .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, w.getSharedSpawnPos().getCenter())
                            .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);
                    for (ItemStack st : table.getRandomItems(params)) {
                        stacks++;
                        items += st.getCount();
                        String ns = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getNamespace();
                        if (ns.contains("cobbledollar")) throw new IllegalStateException(key.location() + " gives money items: " + st);
                    }
                }
                if (stacks < 200 || stacks > 200 * 8) throw new IllegalStateException(key.location() + ": " + stacks + " stacks in 200 rolls (wanted 1-8 per chest)");
                TcgShop.LOGGER.info("[selftest] mansion loot {}: {} stacks / {} items in 200 chests", k, stacks, items);
            }
        }
        // lighting: no spot left where a hostile mob could spawn
        int dark = d.darkSpots();
        if (dark != 0 || d.unlit != 0) throw new IllegalStateException(dark + " dark spots left in the estate (" + d.unlit + " could not be lit)");
        // residents and the legendary stand in open cells over a floor; the fast-travel arrival is free
        for (MansionDesign.ResidentSpec r : d.residents) {
            int x = (int) Math.floor(r.x()), y = (int) Math.floor(r.y()), z = (int) Math.floor(r.z());
            if (d.cell(x, y, z) > MansionDesign.AIR) throw new IllegalStateException("resident " + r.species() + " is inside a block");
        }
        double[] ls = MansionDesign.LEGENDARY_SPOT;
        int lx = (int) Math.floor(ls[0]), ly = (int) Math.floor(ls[1]), lz = (int) Math.floor(ls[2]);
        for (int dy = 0; dy <= 3; dy++)
            if (d.cell(lx, ly + dy, lz) > MansionDesign.AIR || (d.decoAt(lx, ly + dy, lz) != null
                    && !d.decoAt(lx, ly + dy, lz).state().is(net.minecraft.world.level.block.Blocks.LIGHT)))
                throw new IllegalStateException("the legendary's shrine spot is blocked at +" + dy);
        if (d.cell(lx, ly - 1, lz) <= MansionDesign.AIR) throw new IllegalStateException("the legendary's shrine has no floor");
        if (d.cell(50, 0, 4) > MansionDesign.AIR || d.cell(50, 1, 4) > MansionDesign.AIR) throw new IllegalStateException("the fast-travel arrival is blocked");
        // the legendary pick: same seed -> same species whatever the list order; varied across estates; kept by a save
        List<String> list = new ArrayList<>(MansionPokemon.defaultLegendaries());
        List<String> shuffled = new ArrayList<>(list);
        java.util.Collections.shuffle(shuffled, new java.util.Random(7));
        java.util.Set<String> picked = new java.util.HashSet<>();
        for (long seed = 0; seed < 300; seed++) {
            String a = MansionPokemon.pick(seed * 7919L, list);
            if (!a.equals(MansionPokemon.pick(seed * 7919L, shuffled)) || !a.equals(MansionPokemon.pick(seed * 7919L, list)))
                throw new IllegalStateException("the legendary pick is not deterministic for seed " + seed);
            picked.add(a);
        }
        if (picked.size() < 25) throw new IllegalStateException("the legendary pick is not varied: " + picked.size() + " species");
        MansionState.Record rec = new MansionState.Record(UUID.randomUUID(), UUID.randomUUID(), "selftest", new BlockPos(5, 64, 5),
                net.minecraft.core.Direction.WEST, 424242L);
        rec.legendary = MansionPokemon.pick(rec.seed, list);
        rec.designVersion = MansionDesign.VERSION;
        rec.statueMask = 0b1011;
        rec.lootGiven = true;
        rec.legendaryId = UUID.randomUUID();
        MansionState.Record back = MansionState.copy(rec);
        if (back == null || !rec.legendary.equals(back.legendary) || back.designVersion != rec.designVersion || back.statueMask != rec.statueMask
                || !back.lootGiven || !rec.legendaryId.equals(back.legendaryId))
            throw new IllegalStateException("the mansion record lost its 1.4.0 data in a save");
        if (!MansionPokemon.pick(back.seed, list).equals(back.legendary)) throw new IllegalStateException("the legendary rerolled after a save");
        // a record saved by an older version reads as the 0.9.5 design with nothing handed over
        net.minecraft.nbt.CompoundTag old = rec.write();
        for (String k : new String[]{"design", "statue_mask", "loot_given", "legendary", "legendary_id", "legendary_told"}) old.remove(k);
        MansionState.Record o = MansionState.readTag(old);
        if (o == null || o.designVersion != 0 || o.statueMask != 0 || o.lootGiven || !o.legendary.isEmpty() || o.legendaryId != null)
            throw new IllegalStateException("an old mansion record does not read as the 0.9.5 design");
        if (!java.util.Arrays.equals(MansionDesign.legendarySpot(0), MansionDesign.LEGENDARY_SPOT_V0)) throw new IllegalStateException("old estates use the wrong legendary spot");
        TcgShop.LOGGER.info("[selftest] mansion: {} chests ({} double), {} barrels, {} with welcome loot; {} legendaries in 300 estates; {} for this server's estates",
                chests, doubles, barrels, looted, picked.size(), MansionPokemon.candidates().size() + " candidates");
        return n;
    }

    /** For future use: does this player have a pending preview? */
    public static boolean hasPending(Player p) {
        return PENDING.containsKey(p.getUUID());
    }
}
