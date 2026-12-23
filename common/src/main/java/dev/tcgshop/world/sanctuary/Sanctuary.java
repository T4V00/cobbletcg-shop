package dev.tcgshop.world.sanctuary;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.calls.CallQueue;
import dev.tcgshop.calls.Calls;
import dev.tcgshop.compat.CobblemonActors;
import dev.tcgshop.compat.TempPokemon;
import dev.tcgshop.story.Legends;
import dev.tcgshop.story.StoryFoes;
import dev.tcgshop.world.TrashLoot;
import dev.tcgshop.world.build.TickBuilder;
import dev.tcgshop.world.protect.ProtectedBoxes;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 2.6.0: The Sanctuary, Don Cobbledome's second house. Optional, after the story: Looker's last find (scene second_house)
 * picks a place thousands of blocks away and hands over the delivery sheet that points to it. The house is built there
 * over some seconds while nobody is near (TickBuilder), only on ground nobody has lived on. Five locks, opened in order,
 * then the lever: every cell opens, the Pokemon walk out and leave with Prof. Oak's help. They can never be caught or
 * battled: they are actors (never saved, no loot), put behind the glass again whenever somebody comes near.
 */
public final class Sanctuary {
    private Sanctuary() {}

    public static final Item SHEET = Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "delivery_sheet"),
            new DeliverySheetItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    private static final String JOB = "sanctuary";
    private static final int NEAR = 44, LEAVE_TICKS = 20 * 75;

    private static SanctuaryPlan plan;
    private static long planSeed;
    private static final Map<Integer, Entity> INSIDE = new HashMap<>();
    /** Server tick the lever was pulled (the doors open room by room), -1 = not now. */
    private static int leverAt = -1;
    private static int opened;
    // lock 0 / 3 progress (not saved: a restart starts the puzzle again)
    private static int candleNext, toneRound, toneNext;
    private static final List<Integer> TUNE = new ArrayList<>();
    private static int tuneAt = -1;
    private static int tries;

    public static void register() {
        ProtectedBoxes.register(ProtectedBoxes.Kind.SANCTUARY, (level, area, out) -> {
            if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
            SanctuaryState s = SanctuaryState.get(level.getServer());
            if (!s.placed) return;
            BlockPos o = s.origin;
            AABB rooms = new AABB(o.getX(), o.getY(), o.getZ(), o.getX() + SanctuaryPlan.W, o.getY() + SanctuaryPlan.H, o.getZ() + SanctuaryPlan.D);
            AABB house = new AABB(o.getX() + 24, o.getY() + SanctuaryPlan.H, o.getZ(), o.getX() + 37, s.ground + 9, o.getZ() + 11);
            if (rooms.intersects(area)) out.add(new ProtectedBoxes.Box(ProtectedBoxes.Kind.SANCTUARY, "sanctuary", rooms));
            if (house.intersects(area)) out.add(new ProtectedBoxes.Box(ProtectedBoxes.Kind.SANCTUARY, "sanctuary_house", house));
        });
        PlayerEvents.BREAK_BLOCK.register((level, player, pos, state, be) -> !(level instanceof ServerLevel w) || free(player) || !inside(w, pos));
        PlayerEvents.USE_BLOCK.register((player, level, hand, hit) -> {
            if (!(level instanceof ServerLevel w) || !(player instanceof ServerPlayer p)) return InteractionResult.PASS;
            boolean in = inside(w, hit.getBlockPos());
            if (in && hand == InteractionHand.MAIN_HAND && !player.isSpectator()) {
                InteractionResult r = click(w, p, hit.getBlockPos());
                if (r != InteractionResult.PASS) return r;
            }
            if (free(player)) return InteractionResult.PASS;
            Item held = player.getItemInHand(hand).getItem();
            if ((in || inside(w, hit.getBlockPos().relative(hit.getDirection()))) && !(w.getBlockEntity(hit.getBlockPos()) instanceof Container)
                    && (held instanceof BlockItem || held instanceof BucketItem || held instanceof net.minecraft.world.item.DiggerItem
                    || held instanceof net.minecraft.world.item.FlintAndSteelItem || held instanceof net.minecraft.world.item.FireChargeItem)) return InteractionResult.FAIL;
            return InteractionResult.PASS;
        });
        ServerEvents.STARTED.register(s -> {
            reset();
            tries = 0;
            SanctuaryState st = SanctuaryState.get(s);
            if (st.chosen && !st.built) submit(s);
        });
        ServerEvents.STOPPING.register(s -> clearMons());
        ServerEvents.TICK_END.register(Sanctuary::tick);
        ServerEvents.COMMANDS.register((d, access, env) -> d.register(Commands.literal("tcgshop").then(Commands.literal("sanctuary").requires(x -> x.hasPermission(2))
                .then(Commands.literal("here").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    choose(p.server, p.blockPosition().getX() - 30, p.blockPosition().getZ() + 4);
                    return 1;
                }))
                .then(Commands.literal("sheet").executes(c -> {
                    unlock(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("solve").then(Commands.argument("lock", IntegerArgumentType.integer(0, 4)).executes(c -> {
                    solve(c.getSource().getServer().overworld(), IntegerArgumentType.getInteger(c, "lock"), c.getSource().getPlayer());
                    return 1;
                }))))));
    }

    private static boolean free(Player p) {
        return p.isCreative() && p.hasPermissions(2);
    }

    private static boolean inside(ServerLevel w, BlockPos p) {
        return w.dimension() == net.minecraft.world.level.Level.OVERWORLD && SanctuaryState.get(w.getServer()).guards(p);
    }

    private static void reset() {
        plan = null;
        INSIDE.clear();
        leverAt = -1;
        opened = candleNext = toneRound = toneNext = 0;
        TUNE.clear();
        tuneAt = -1;
    }

    static SanctuaryPlan plan(SanctuaryState s) {
        if (plan == null || planSeed != s.seed) {
            plan = new SanctuaryPlan(s.seed);
            planSeed = s.seed;
        }
        return plan;
    }

    // ------------------------------------------------------------------ the way there

    /** Scene second_house was heard: the sheet, and a place if the world has none yet. */
    public static void unlock(ServerPlayer p) {
        SanctuaryState s = SanctuaryState.get(p.server);
        if (!s.chosen) pick(p.server, p.serverLevel().dimension() == net.minecraft.world.level.Level.OVERWORLD ? p.blockPosition() : p.server.overworld().getSharedSpawnPos());
        ItemStack st = new ItemStack(SHEET);
        if (!p.getInventory().contains(st) && !p.getInventory().add(st)) p.drop(st, false);
    }

    /** Dry land 3000 to 4500 blocks away, by biome only (no chunk is touched here). */
    private static BlockPos home;

    /** Asks the generator (nothing is loaded): level ground above the water where the house and its door will be. */
    private static boolean flat(ServerLevel w, int ox, int oz) {
        var gen = w.getChunkSource().getGenerator();
        var rs = w.getChunkSource().randomState();
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = 20; x <= 40; x += 10) for (int z = 0; z <= 24; z += 12) {
            int h = gen.getBaseHeight(ox + x, oz + z, Heightmap.Types.OCEAN_FLOOR_WG, w, rs);
            lo = Math.min(lo, h);
            hi = Math.max(hi, h);
        }
        return hi - lo <= 6 && lo >= gen.getSeaLevel();
    }

    private static void pick(MinecraftServer server, BlockPos from) {
        ServerLevel w = server.overworld();
        RandomSource r = w.random;
        int x = 0, z = 0;
        if (tries > 0 && home != null) from = home; // a second look starts where the first one did, not ever further away
        home = from;
        for (int n = 0; n < 60; n++) {
            double a = r.nextDouble() * Math.PI * 2, far = 3000 + r.nextInt(1500);
            x = from.getX() + (int) (Math.cos(a) * far);
            z = from.getZ() + (int) (Math.sin(a) * far);
            if (!w.getWorldBorder().isWithinBounds(new BlockPos(x, 64, z))) continue;
            boolean dry = true;
            for (int k = 0; k < 9 && dry; k++) {
                var bi = w.getUncachedNoiseBiome((x + (k % 3 - 1) * 24) >> 2, 16, (z + (k / 3 - 1) * 48) >> 2);
                dry = !bi.is(BiomeTags.IS_OCEAN) && !bi.is(BiomeTags.IS_RIVER) && !bi.is(BiomeTags.IS_BEACH);
            }
            if (dry && (n > 40 || flat(w, x - 30, z - 4)) && !ProtectedBoxes.intersects(w, new AABB(x - 80, w.getMinBuildHeight(), z - 80, x + 80, w.getMaxBuildHeight(), z + 80))) break;
        }
        choose(server, x - 30, z - 4);
    }

    static void choose(MinecraftServer server, int x, int z) {
        SanctuaryState s = SanctuaryState.get(server);
        clearMons();
        reset();
        s.chosen = true;
        s.placed = s.built = s.released = s.guardBeaten = false;
        s.solved = 0;
        s.seed = server.overworld().random.nextLong();
        s.origin = new BlockPos(x, 0, z);
        s.setDirty();
        submit(server);
    }

    private static void submit(MinecraftServer server) {
        TickBuilder.submit(new Build(server.overworld(), SanctuaryState.get(server)));
    }

    static void point(ServerPlayer p) {
        SanctuaryState s = SanctuaryState.get(p.server);
        if (!s.chosen || p.serverLevel().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            p.displayClientMessage(Component.translatable("tcgshop.sanctuary.sheet.blank").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        double dx = s.origin.getX() + 30.5 - p.getX(), dz = s.origin.getZ() + 4.5 - p.getZ(), dist = Math.sqrt(dx * dx + dz * dz);
        String dir = Direction.getNearest(dx, 0, dz).getName();
        if (dist < 24) p.displayClientMessage(Component.translatable("tcgshop.sanctuary.sheet.here").withStyle(ChatFormatting.GOLD), true);
        else {
            int round = dist > 1000 ? 500 : 50;
            p.displayClientMessage(Component.translatable("tcgshop.sanctuary.sheet.far", Component.translatable("tcgshop.sanctuary.dir." + dir),
                    (int) (Math.round(dist / round) * round)).withStyle(ChatFormatting.GOLD), true);
        }
        Vec3 d = new Vec3(dx, 0, dz).normalize();
        for (int k = 2; k < 14; k++) p.serverLevel().sendParticles(p, ParticleTypes.END_ROD, true, p.getX() + d.x * k, p.getEyeY() - 0.2, p.getZ() + d.z * k, 1, 0, 0, 0, 0);
        p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.8f);
    }

    // ------------------------------------------------------------------ building

    private static final class Build implements TickBuilder.Job {
        final ServerLevel w;
        final SanctuaryState s;
        int at, waited;
        boolean give;

        Build(ServerLevel w, SanctuaryState s) {
            this.w = w;
            this.s = s;
        }

        @Override public String id() { return JOB; }
        @Override public ServerLevel world() { return w; }
        @Override public AABB box() {
            return new AABB(s.origin.getX(), w.getMinBuildHeight(), s.origin.getZ(), s.origin.getX() + SanctuaryPlan.W, w.getMaxBuildHeight(), s.origin.getZ() + SanctuaryPlan.D);
        }
        @Override public void retry() { at = waited = 0; }

        @Override
        public boolean step(TickBuilder.Budget b) {
            int ox = s.origin.getX(), oz = s.origin.getZ();
            if (!s.placed) {
                long lived = 0;
                for (int cx = ox >> 4; cx <= (ox + SanctuaryPlan.W - 1) >> 4; cx++) for (int cz = oz >> 4; cz <= (oz + SanctuaryPlan.D - 1) >> 4; cz++) {
                    var c = w.getChunkSource().getChunkNow(cx, cz);
                    if (c == null) return waited++ > 20 * 300 && fail(); // still generating
                    lived = Math.max(lived, c.getInhabitedTime());
                }
                boolean mine = w.getPlayers(p -> p.hasPermissions(2) && p.distanceToSqr(ox + 30, p.getY(), oz + 4) < 40 * 40).size() > 0; // the test command
                boolean wet = false; // a lake the biomes did not tell about
                for (int x = 24; x <= 36; x += 6) for (int z = 0; z <= 15; z += 5)
                    wet |= w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ox + x, oz + z) > w.getHeight(Heightmap.Types.OCEAN_FLOOR, ox + x, oz + z) + 1;
                if ((lived > 20 * 60 * 5 && !mine || wet || steep(w, ox, oz) && !mine) && tries++ < 6) { // somebody has been living here, or water, or a cliff: another place
                    give = true;
                    return true;
                }
                int g = w.getHeight(Heightmap.Types.OCEAN_FLOOR, ox + 30, oz + 4);
                for (int x = 24; x <= 36; x += 6) for (int z = 0; z <= 10; z += 5) g = Math.max(g, w.getHeight(Heightmap.Types.OCEAN_FLOOR, ox + x, oz + z));
                int low = g;
                for (int x = 0; x < SanctuaryPlan.W; x += 10) for (int z = 0; z < SanctuaryPlan.D; z += 9) low = Math.min(low, w.getHeight(Heightmap.Types.OCEAN_FLOOR, ox + x, oz + z));
                s.origin = new BlockPos(ox, Math.max(w.getMinBuildHeight() + 2, Math.min(low - SanctuaryPlan.H - 4, g - 24)), oz);
                s.ground = Math.max(g, s.origin.getY() + SanctuaryPlan.H + 2); // a flat world has no room below: the house stands on the roof
                s.placed = true;
                s.setDirty();
            }
            SanctuaryPlan pl = plan(s);
            int total = SanctuaryPlan.W * SanctuaryPlan.H * SanctuaryPlan.D, sets = 0;
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (; at < total; at++) {
                if (sets >= b.maxSets() || (at & 63) == 0 && b.timeUp()) return false;
                int x = at % SanctuaryPlan.W, z = at / SanctuaryPlan.W % SanctuaryPlan.D, y = at / (SanctuaryPlan.W * SanctuaryPlan.D);
                BlockState st = pl.get(x, y, z);
                m.set(ox + x, s.origin.getY() + y, oz + z);
                if (w.getBlockState(m) == st) continue;
                w.setBlock(m, st, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
                sets++;
            }
            house(w, s);
            fillChests(w, s, pl);
            signs(w, s, pl);
            return true;
        }

        private static boolean steep(ServerLevel w, int ox, int oz) {
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (int x = 20; x <= 40; x += 5) for (int z = 0; z <= 24; z += 6) {
                int h = w.getHeight(Heightmap.Types.OCEAN_FLOOR, ox + x, oz + z);
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
            return hi - lo > 9;
        }

        private boolean fail() {
            throw new IllegalStateException("the ground did not load");
        }

        @Override
        public void finish(boolean ok) {
            if (give) {
                pick(w.getServer(), s.origin);
                return;
            }
            if (!ok) return; // submitted again on the next start
            s.built = true;
            s.setDirty();
            TcgShop.LOGGER.info("[sanctuary] built at {} (ground {})", s.origin.toShortString(), s.ground);
        }
    }

    private static final int[][] RING = {{0, 0}, {1, 0}, {2, 0}, {3, 0}, {4, 0}, {4, 1}, {4, 2}, {4, 3}, {4, 4}, {3, 4}, {2, 4}, {1, 4}, {0, 4}, {0, 3}, {0, 2}, {0, 1}};

    /** The spiral stair (5x5 around a pillar) and the small house over it, one gate post knocked flat. */
    private static void house(ServerLevel w, SanctuaryState s) {
        int x0 = s.origin.getX() + 28, z0 = s.origin.getZ() + 2, bottom = s.origin.getY() + SanctuaryPlan.WALK, g = s.ground;
        int fl = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        BlockState wall = Blocks.DEEPSLATE_BRICKS.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        for (int y = s.origin.getY() + SanctuaryPlan.TOP; y < g; y++) for (int x = -1; x <= 5; x++) for (int z = -1; z <= 5; z++)
            w.setBlock(new BlockPos(x0 + x, y, z0 + z), x < 0 || z < 0 || x > 4 || z > 4 ? wall : air, fl);
        for (int y = bottom; y < g; y++) for (int x = 1; x <= 3; x++) for (int z = 1; z <= 3; z++)
            w.setBlock(new BlockPos(x0 + x, y, z0 + z), (y - bottom) % 5 == 2 && (x + z) % 2 == 1 ? Blocks.SEA_LANTERN.defaultBlockState() : Blocks.POLISHED_DEEPSLATE.defaultBlockState(), fl);
        // the last step ends level with the ground; the first one is beside the way into the hall
        int steps = g - bottom;
        for (int k = 0; k < steps; k++) {
            int[] c = RING[(11 + k) % 16], n = RING[(12 + k) % 16];
            Direction up = Direction.getNearest(n[0] - c[0], 0, n[1] - c[1]);
            w.setBlock(new BlockPos(x0 + c[0], bottom + k, z0 + c[1]), Blocks.DEEPSLATE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, up), fl);
        }
        // the house: 13 x 11, open stair well in the middle
        int hx = s.origin.getX() + 24, hz = s.origin.getZ();
        for (int x = -4; x < 17; x++) for (int z = -4; z < 24; z++) for (int y = g - 6; y < g + 20; y++) { // no trees against the walls or before the door
            BlockPos p = new BlockPos(hx + x, y, hz + z);
            BlockState t = w.getBlockState(p);
            if (t.is(net.minecraft.tags.BlockTags.LEAVES) || t.is(net.minecraft.tags.BlockTags.LOGS)) w.setBlock(p, air, fl);
        }
        for (int x = 0; x < 13; x++) for (int z = 0; z < 11; z++) {
            boolean edge = x == 0 || z == 0 || x == 12 || z == 10, well = x >= 4 && x <= 8 && z >= 2 && z <= 6;
            for (int y = g - 6; y < g; y++) if (!(x >= 3 && x <= 9 && z >= 1 && z <= 7) && w.getBlockState(new BlockPos(hx + x, y, hz + z)).canBeReplaced())
                w.setBlock(new BlockPos(hx + x, y, hz + z), wall, fl);
            if (!well) w.setBlock(new BlockPos(hx + x, g - 1, hz + z), Blocks.DARK_OAK_PLANKS.defaultBlockState(), fl);
            for (int y = g; y < g + 9; y++) {
                boolean door = z == 10 && x >= 5 && x <= 7 && y < g + 3, win = edge && (y == g + 1 || y == g + 2) && (x % 4 == 2 || z % 4 == 2) && !door;
                BlockState st = y < g + 5 ? edge && !door ? win ? Blocks.GRAY_STAINED_GLASS.defaultBlockState() : Blocks.SMOOTH_QUARTZ.defaultBlockState() : air
                        : y == g + 5 ? Blocks.DEEPSLATE_TILES.defaultBlockState() : air;
                w.setBlock(new BlockPos(hx + x, y, hz + z), st, fl);
            }
        }
        for (int[] c : new int[][]{{2, 2}, {10, 2}, {2, 8}, {10, 8}}) w.setBlock(new BlockPos(hx + c[0], g + 5, hz + c[1]), Blocks.SEA_LANTERN.defaultBlockState(), fl);
        // lived in, on purpose: from a window it has to pass for somebody's weekend house (all of it against the walls)
        var west = net.minecraft.core.Direction.WEST;
        BlockState chair = Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, west);
        Object[][] things = {
                {1, 0, 3, Blocks.BOOKSHELF.defaultBlockState()}, {1, 1, 3, Blocks.BOOKSHELF.defaultBlockState()}, {1, 0, 4, Blocks.BOOKSHELF.defaultBlockState()},
                {1, 0, 5, Blocks.BOOKSHELF.defaultBlockState()}, {1, 1, 5, Blocks.BOOKSHELF.defaultBlockState()}, {1, 1, 4, Blocks.LANTERN.defaultBlockState()},
                {1, 0, 7, chair}, {1, 0, 8, chair}, {1, 0, 9, Blocks.POTTED_FERN.defaultBlockState()},
                {11, 0, 3, Blocks.SMOOTH_QUARTZ.defaultBlockState()}, {11, 0, 4, Blocks.FURNACE.defaultBlockState().setValue(net.minecraft.world.level.block.FurnaceBlock.FACING, west)},
                {11, 0, 5, Blocks.SMOOTH_QUARTZ.defaultBlockState()}, {11, 1, 3, Blocks.POTTED_WHITE_TULIP.defaultBlockState()}, {11, 1, 5, Blocks.LANTERN.defaultBlockState()},
                {11, 0, 8, Blocks.BARREL.defaultBlockState()}, {11, 0, 9, Blocks.BARREL.defaultBlockState()}, {11, 1, 9, Blocks.POTTED_FERN.defaultBlockState()},
                {4, 0, 9, Blocks.POTTED_AZALEA.defaultBlockState()}, {8, 0, 9, Blocks.POTTED_AZALEA.defaultBlockState()}};
        for (Object[] t : things) w.setBlock(new BlockPos(hx + (int) t[0], g + (int) t[1], hz + (int) t[2]), (BlockState) t[3], fl);
        for (int x = 5; x <= 7; x++) for (int z = 8; z <= 9; z++) w.setBlock(new BlockPos(hx + x, g, hz + z), Blocks.RED_CARPET.defaultBlockState(), fl); // the same red as downstairs
        for (int x = 0; x < 13; x++) if (x < 5 || x > 8) { // the fence and the gate Looker met with his van
            BlockPos p = new BlockPos(hx + x, w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, hx + x, hz + 14), hz + 14);
            w.setBlock(p, Blocks.IRON_BARS.defaultBlockState(), 3);
        }
        w.setBlock(new BlockPos(hx + 9, w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, hx + 9, hz + 16), hz + 16), Blocks.DAMAGED_ANVIL.defaultBlockState(), 3);
        walk(w, s, hx + 5, hz + 11, fl);
    }

    /** From the door to the terrain, however high or low it is there: three wide, a step at a time. */
    private static void walk(ServerLevel w, SanctuaryState s, int x0, int z0, int fl) {
        BlockState brick = Blocks.DEEPSLATE_BRICKS.defaultBlockState(), step = Blocks.DEEPSLATE_BRICK_STAIRS.defaultBlockState();
        int cur = s.ground;
        for (int i = 0; i < 48; i++) {
            int z = z0 + i, h = w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x0 + 1, z), next = Math.max(cur - 1, Math.min(cur + 1, h));
            for (int x = x0; x < x0 + 3; x++) {
                for (int y = Math.min(cur, next); y < Math.max(cur, next) + 4; y++) w.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), fl);
                int top = Math.min(cur, next) - 1;
                w.setBlock(new BlockPos(x, top, z), brick, fl);
                for (int y = top - 1; y > top - 40; y--) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!w.getBlockState(p).canBeReplaced()) break;
                    w.setBlock(p, brick, fl);
                }
                if (next != cur) w.setBlock(new BlockPos(x, top + 1, z), step.setValue(StairBlock.FACING, next < cur ? Direction.NORTH : Direction.SOUTH), fl);
            }
            cur = next;
            if (i >= 3 && h == next) break;
        }
        int roof = s.origin.getY() + SanctuaryPlan.H, lx = s.origin.getX() - 1, lz = z0 + 3; // only where the roof is above the terrain (flat worlds)
        for (int y = w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lx, lz); y < roof; y++)
            w.setBlock(new BlockPos(lx, y, lz), Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, Direction.WEST), fl);
    }

    private static void signs(ServerLevel w, SanctuaryState s, SanctuaryPlan pl) {
        for (int n = 0; n < pl.plates.size(); n++) {
            if (!(w.getBlockEntity(s.origin.offset(pl.plates.get(n))) instanceof SignBlockEntity sign)) continue;
            Component[] l = Legends.plate(n);
            sign.setText(new SignText(l, l, net.minecraft.world.item.DyeColor.YELLOW, true), true);
            sign.setWaxed(true);
            sign.setChanged();
        }
    }

    private static void fillChests(ServerLevel w, SanctuaryState s, SanctuaryPlan pl) {
        RandomSource r = RandomSource.create(s.seed);
        for (int n = 0; n < pl.chests.size(); n++) {
            if (!(w.getBlockEntity(s.origin.offset(pl.chests.get(n))) instanceof Container c)) continue;
            boolean rich = n < 6 || n >= pl.chests.size() - 2; // Treasury and desk
            List<ItemStack> l = loot(w, r, rich);
            for (int k = 0; k < l.size() && k < 27; k++) c.setItem((k * 7 + 3) % 27, l.get(k));
        }
    }

    static List<ItemStack> loot(ServerLevel w, RandomSource r, boolean rich) {
        List<ItemStack> l = new ArrayList<>();
        for (int k = 0; k < (rich ? 6 : 3); k++) {
            ItemStack p = TrashLoot.randomPack(r);
            if (!p.isEmpty()) l.add(p.copyWithCount(1 + r.nextInt(rich ? 4 : 2)));
        }
        l.add(new ItemStack(Items.DIAMOND, (rich ? 6 : 2) + r.nextInt(rich ? 9 : 4)));
        l.add(new ItemStack(Items.EMERALD, 8 + r.nextInt(17)));
        l.add(new ItemStack(Items.EXPERIENCE_BOTTLE, 8 + r.nextInt(25)));
        if (rich) {
            l.add(new ItemStack(Items.NETHERITE_INGOT, 1 + r.nextInt(3)));
            l.add(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 1 + r.nextInt(2)));
            if (r.nextInt(3) == 0) l.add(new ItemStack(Items.TOTEM_OF_UNDYING));
        } else l.add(new ItemStack(Items.GOLDEN_APPLE, 1 + r.nextInt(3)));
        w.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getTag(EnchantmentTags.TREASURE).ifPresent(t ->
                l.add(EnchantmentHelper.enchantItem(r, new ItemStack(Items.BOOK), rich ? 40 : 30, t.stream())));
        String[] mon = rich ? new String[]{"master_ball", "ability_patch", "gold_bottle_cap", "rare_candy", "max_revive"} : new String[]{"rare_candy", "ultra_ball", "exp_candy_xl", "max_revive"};
        for (String id : mon) BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("cobblemon", id)).ifPresent(i ->
                l.add(new ItemStack(i, id.equals("master_ball") || id.equals("ability_patch") || id.equals("gold_bottle_cap") ? 1 : 3 + r.nextInt(8))));
        return l;
    }

    // ------------------------------------------------------------------ clicks

    private static void say(ServerPlayer p, String key, ChatFormatting c, Object... a) {
        p.displayClientMessage(Component.translatable("tcgshop.sanctuary." + key, a).withStyle(c), true);
    }

    private static void bulb(ServerLevel w, BlockPos p, boolean lit) {
        BlockState st = w.getBlockState(p);
        if (st.getBlock() instanceof CopperBulbBlock) w.setBlock(p, st.setValue(CopperBulbBlock.LIT, lit), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static InteractionResult click(ServerLevel w, ServerPlayer p, BlockPos pos) {
        SanctuaryState s = SanctuaryState.get(w.getServer());
        if (!s.built) return InteractionResult.PASS;
        SanctuaryPlan pl = plan(s);
        BlockPos at = pos.subtract(s.origin);
        int h = pl.hints.indexOf(at);
        if (h >= 0) {
            p.sendSystemMessage(Component.translatable("tcgshop.sanctuary.hint." + h).withStyle(ChatFormatting.ITALIC, ChatFormatting.GOLD));
            w.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1f, 1f);
            return InteractionResult.SUCCESS;
        }
        if (at.equals(pl.lever)) {
            if (s.released) return InteractionResult.FAIL;
            release(w, s, p);
            return InteractionResult.PASS; // the lever moves too
        }
        int c = pl.candleButtons.indexOf(at);
        if (c >= 0) {
            if (s.has(0)) return InteractionResult.PASS;
            if (c == candleNext) {
                candleNext++;
                w.playSound(null, pos, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 1f, 0.7f + 0.2f * c);
                if (candleNext >= 4) solve(w, 0, p);
            } else {
                candleNext = 0;
                wrong(w, p, pos);
            }
            return InteractionResult.PASS;
        }
        int k = pl.bulbs.indexOf(at);
        if (k >= 0) {
            if (s.has(1)) return InteractionResult.SUCCESS;
            boolean[] lit = new boolean[9];
            for (int n = 0; n < 9; n++) lit[n] = w.getBlockState(s.origin.offset(pl.bulbs.get(n))).getOptionalValue(CopperBulbBlock.LIT).orElse(false);
            SanctuaryPlan.press(lit, k);
            boolean all = true;
            for (int n = 0; n < 9; n++) {
                bulb(w, s.origin.offset(pl.bulbs.get(n)), lit[n]);
                all &= lit[n];
            }
            w.playSound(null, pos, SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 1f, 1f);
            if (all) solve(w, 1, p);
            return InteractionResult.SUCCESS;
        }
        if (at.equals(pl.toneStart)) {
            if (!s.has(3) && tuneAt < 0) playTune(w);
            return InteractionResult.PASS;
        }
        int t = pl.tones.indexOf(at);
        if (t >= 0) {
            if (s.has(3) || tuneAt >= 0) return InteractionResult.SUCCESS;
            if (TUNE.isEmpty()) { say(p, "tune.start", ChatFormatting.GRAY); return InteractionResult.SUCCESS; }
            tone(w, pos, t);
            if (TUNE.get(toneNext) != t) {
                toneRound = toneNext = 0;
                TUNE.clear();
                wrong(w, p, pos);
            } else if (++toneNext >= TUNE.size()) {
                toneNext = 0;
                if (++toneRound >= 3) solve(w, 3, p);
                else {
                    say(p, "tune.next", ChatFormatting.GREEN, toneRound, 3);
                    playTune(w);
                }
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    private static void wrong(ServerLevel w, ServerPlayer p, BlockPos pos) {
        w.playSound(null, pos, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 1f, 0.5f);
        say(p, "wrong", ChatFormatting.RED);
    }

    private static final float[] PITCH = {0.7f, 0.94f, 1.19f, 1.41f};

    private static void tone(ServerLevel w, BlockPos p, int t) {
        w.playSound(null, p, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.BLOCKS, 1.5f, PITCH[t]);
        w.sendParticles(ParticleTypes.NOTE, p.getX() + 0.5, p.getY() + 1.3, p.getZ() + 0.5, 3, 0.2, 0.1, 0.2, 1);
    }

    /** Three rounds: three, four and five notes. */
    private static void playTune(ServerLevel w) {
        if (TUNE.size() != 3 + toneRound) {
            if (TUNE.isEmpty()) toneRound = 0;
            while (TUNE.size() < 3 + toneRound) TUNE.add(w.random.nextInt(4));
        }
        toneNext = 0;
        tuneAt = w.getServer().getTickCount() + 15;
    }

    /** The lock is open: its seal lights up and the next door opens. */
    static void solve(ServerLevel w, int lock, @org.jetbrains.annotations.Nullable ServerPlayer p) {
        SanctuaryState s = SanctuaryState.get(w.getServer());
        if (!s.built || s.has(lock)) return;
        s.solved |= 1 << lock;
        s.setDirty();
        SanctuaryPlan pl = plan(s);
        bulb(w, s.origin.offset(pl.seals.get(lock)), true);
        int next = 0; // the first lock not solved decides how far the doors are open
        while (next < SanctuaryPlan.LOCKS && s.has(next)) next++;
        for (int d = 0; d <= next && d < SanctuaryPlan.LOCKS; d++) open(w, s, pl.doors.get(d));
        if (next >= SanctuaryPlan.LOCKS) open(w, s, pl.doors.get(6));
        for (ServerPlayer q : near(w, s)) {
            q.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.6f, 1.3f);
            q.displayClientMessage(Component.translatable(next >= SanctuaryPlan.LOCKS ? "tcgshop.sanctuary.all_locks" : "tcgshop.sanctuary.lock",
                    Integer.bitCount(s.solved), SanctuaryPlan.LOCKS).withStyle(ChatFormatting.GOLD), true);
        }
    }

    private static void open(ServerLevel w, SanctuaryState s, List<BlockPos> l) {
        for (BlockPos p : l) {
            BlockPos a = s.origin.offset(p);
            if (w.getBlockState(a).isAir()) continue;
            w.setBlock(a, Blocks.AIR.defaultBlockState(), 3);
            w.sendParticles(ParticleTypes.CLOUD, a.getX() + 0.5, a.getY() + 0.5, a.getZ() + 0.5, 2, 0.2, 0.2, 0.2, 0.02);
        }
        if (!l.isEmpty()) w.playSound(null, s.origin.offset(l.get(0)), SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.5f, 0.6f);
    }

    private static List<ServerPlayer> near(ServerLevel w, SanctuaryState s) {
        AABB b = s.box().inflate(6);
        return w.getPlayers(p -> b.contains(p.position()));
    }

    // ------------------------------------------------------------------ the lever

    private static void release(ServerLevel w, SanctuaryState s, ServerPlayer p) {
        s.released = true;
        s.setDirty();
        leverAt = w.getServer().getTickCount();
        opened = 0;
        for (ServerPlayer q : near(w, s)) {
            q.playNotifySound(SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.2f, 0.7f);
            q.displayClientMessage(Component.translatable("tcgshop.sanctuary.released").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
            CardAdvancements.grant(q, "sanctuary");
            dev.tcgshop.story.StoryEcho.freed(q);
        }
        dev.tcgshop.story.Story.callOrKeep(p, "story_sanctuary");
    }

    private static void releasing(ServerLevel w, SanctuaryState s) {
        SanctuaryPlan pl = plan(s);
        int age = w.getServer().getTickCount() - leverAt;
        while (opened < pl.cells.size() && opened * 3 <= age) { // from the desk outwards: about fifteen seconds
            int n = pl.cells.size() - 1 - opened++;
            SanctuaryPlan.Cell c = pl.cells.get(n);
            open(w, s, c.front());
            if (INSIDE.get(n) == null && CobblemonActors.hooksOk()) put(w, s, pl, n); // the rooms nobody was near: they leave too
            Entity e = INSIDE.get(n);
            if (e instanceof Mob m && !e.isRemoved()) {
                m.setNoAi(false);
                CobblemonActors.cry(e);
                Vec3 v = Vec3.atCenterOf(s.origin.offset(c.mid()).relative(c.look(), 5));
                m.getNavigation().moveTo(v.x, v.y, v.z, 1.0);
            }
        }
        if (age == 40) open(w, s, pl.doors.get(SanctuaryPlan.TREASURY));
        if (age % 60 == 30) for (Entity e : INSIDE.values()) { // out of the rooms, along the hall, towards the stair
            if (!(e instanceof Mob m) || m.isNoAi() || e.isRemoved()) continue;
            double x = e.getX() - s.origin.getX(), z = e.getZ() - s.origin.getZ();
            boolean hall = x > 23 && x < 38;
            double tz = hall ? Math.max(9 + e.getId() % 6, z - 18) : Math.min(2, (int) Math.max(0, z - 9) / 30) * 30 + 21;
            m.getNavigation().moveTo(s.origin.getX() + 29.5 + e.getId() % 3, s.origin.getY() + SanctuaryPlan.WALK, s.origin.getZ() + tz + 0.5, 1.15);
        }
        if (age > LEAVE_TICKS && age % 6 == 0) { // Oak sees them home, one after the other
            for (var it = INSIDE.entrySet().iterator(); it.hasNext(); ) {
                Entity e = it.next().getValue();
                it.remove();
                if (e.isRemoved()) continue;
                w.sendParticles(ParticleTypes.END_ROD, e.getX(), e.getY() + 0.8, e.getZ(), 24, 0.4, 0.8, 0.4, 0.06);
                w.playSound(null, e.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1f, 1.2f);
                drop(e);
                break;
            }
            if (INSIDE.isEmpty()) leverAt = -1;
        }
    }

    // ------------------------------------------------------------------ every tick

    private static void tick(MinecraftServer server) {
        int t = server.getTickCount();
        if (tuneAt < 0 && leverAt < 0 && t % 5 != 0) return;
        SanctuaryState s = SanctuaryState.get(server);
        if (!s.built) return;
        ServerLevel w = server.overworld();
        SanctuaryPlan pl = plan(s);
        if (tuneAt >= 0 && t >= tuneAt) {
            int step = t - tuneAt, n = step / 12;
            if (step % 12 == 0 && n < TUNE.size()) {
                BlockPos p = s.origin.offset(pl.tones.get(TUNE.get(n)));
                bulb(w, p, true);
                tone(w, p, TUNE.get(n));
            } else if (step % 12 == 8 && n < TUNE.size()) bulb(w, s.origin.offset(pl.tones.get(TUNE.get(n))), false);
            if (n >= TUNE.size()) tuneAt = -1;
        }
        if (leverAt >= 0) {
            releasing(w, s);
            return;
        }
        if (t % 5 != 0) return;
        List<ServerPlayer> in = near(w, s);
        if (s.released) { // a restart in the middle of it: whatever is still closed opens
            if (t % 100 == 0 && !in.isEmpty() && !w.getBlockState(s.origin.offset(pl.cells.get(0).front().get(0))).isAir()) leverAt = t;
            return;
        }
        for (ServerPlayer p : in) if (!s.has(2)) lowRoom(w, s, pl, p);
        if (t % 40 != 0) return;
        if (in.isEmpty()) {
            if (!INSIDE.isEmpty()) clearMons();
            return;
        }
        if (s.solved == 0) open1(w, s, pl);
        if (!s.has(4) && s.has(3)) guard(w, s, pl, in);
        spawn(w, s, pl, in);
        if (s.has(4) || !s.has(3)) strays(w, s); // never while the guard has his team out
    }

    /** The first room is open from the start. */
    private static void open1(ServerLevel w, SanctuaryState s, SanctuaryPlan pl) {
        if (!w.getBlockState(s.origin.offset(pl.doors.get(0).get(0))).isAir()) open(w, s, pl.doors.get(0));
    }

    private static void lowRoom(ServerLevel w, SanctuaryState s, SanctuaryPlan pl, ServerPlayer p) {
        if (p.isSpectator() || !p.onGround()) return;
        BlockPos l = p.blockPosition().subtract(s.origin).subtract(pl.lowOrigin);
        if (l.getX() < 0 || l.getZ() < 0 || l.getX() >= SanctuaryPlan.LOW_W || l.getZ() >= SanctuaryPlan.LOW_D || l.getY() < 0 || l.getY() > 2) return;
        int k = l.getZ() * SanctuaryPlan.LOW_W + l.getX();
        if (!pl.path.contains(k)) {
            BlockPos b = s.origin.offset(pl.lowStart);
            w.sendParticles(ParticleTypes.SMOKE, p.getX(), p.getY(), p.getZ(), 20, 0.3, 0.2, 0.3, 0.02);
            p.teleportTo(w, b.getX() + 0.5, b.getY(), b.getZ() + 0.5, 0, 0);
            wrong(w, p, b);
        } else if (k == pl.path.get(pl.path.size() - 1)) solve(w, 2, p);
        else w.sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX(), p.getY() + 0.1, p.getZ(), 1, 0.2, 0, 0.2, 0);
    }

    private static void guard(ServerLevel w, SanctuaryState s, SanctuaryPlan pl, List<ServerPlayer> in) {
        if (s.guardBeaten || !CobblemonActors.available()) {
            solve(w, 4, null);
            return;
        }
        BlockPos g = s.origin.offset(pl.guard);
        if (in.stream().anyMatch(p -> p.distanceToSqr(Vec3.atCenterOf(g)) < 40 * 40)) StoryFoes.guard(w, g);
    }

    /** StoryFoes: the guard lost. */
    public static void guardBeaten(ServerPlayer p) {
        SanctuaryState s = SanctuaryState.get(p.server);
        s.guardBeaten = true;
        s.setDirty();
        solve(p.server.overworld(), 4, p);
    }

    // ------------------------------------------------------------------ the Pokemon

    /** Models much longer than their hit box. */
    private static final java.util.Map<String, Float> LONG = java.util.Map.of("steelix", 0.8f, "gyarados", 1.1f, "milotic", 1.1f, "dragalge", 1.3f, "salamence", 1.3f, "noivern", 1.3f, "charizard", 1.4f, "flygon", 1.4f);

    private static void spawn(ServerLevel w, SanctuaryState s, SanctuaryPlan pl, List<ServerPlayer> in) {
        if (!CobblemonActors.hooksOk()) return; // they would be saved with the world
        int made = 0;
        List<Integer> order = new ArrayList<>(); // the ones somebody is about to look at come first
        for (int n = 0; n < pl.cells.size(); n++) order.add(n);
        java.util.function.ToDoubleFunction<Integer> away = n -> {
            double d = Double.MAX_VALUE;
            for (ServerPlayer p : in) d = Math.min(d, p.distanceToSqr(Vec3.atCenterOf(s.origin.offset(pl.cells.get(n).mid()))));
            return d;
        };
        order.sort(java.util.Comparator.comparingDouble(away));
        for (int n : order) {
            SanctuaryPlan.Cell c = pl.cells.get(n);
            Vec3 v = stand(s, c);
            Entity e = INSIDE.get(n);
            boolean near = false;
            for (ServerPlayer p : in) near |= p.distanceToSqr(v) < NEAR * NEAR;
            if (e != null && !e.isRemoved()) {
                if (!near) {
                    drop(e);
                    INSIDE.remove(n);
                }
                continue;
            }
            if (!near || made >= 10) continue;
            if (put(w, s, pl, n)) made++;
        }
    }

    private static boolean put(ServerLevel w, SanctuaryState s, SanctuaryPlan pl, int n) {
            SanctuaryPlan.Cell c = pl.cells.get(n);
            Vec3 v = stand(s, c);
            Entity e = CobblemonActors.createShiny(w, c.species(), 60, LONG.getOrDefault(c.species(), 1.9f), 4.4f);
            if (e == null) return false;
            TempPokemon.mark(e);
            e.setInvulnerable(true);
            e.moveTo(v.x, v.y, v.z, c.look().toYRot(), 0);
            e.setYHeadRot(c.look().toYRot());
            e.setYBodyRot(c.look().toYRot());
            if (e instanceof Mob m) {
                m.setNoAi(true);
                m.setPersistenceRequired();
            }
            CobblemonActors.noSpawnCap(e);
            CobblemonActors.setUnbattleable(e, true);
            if (w.addFreshEntity(e)) INSIDE.put(n, e);
            else TempPokemon.release(e);
            return true;
    }

    private static Vec3 stand(SanctuaryState s, SanctuaryPlan.Cell c) {
        return Vec3.atBottomCenterOf(s.origin.offset(c.mid())).subtract(c.look().getStepX() * 0.5, 0, c.look().getStepZ() * 0.5); // the glass takes the front row
    }

    /** Wild Pokemon and monsters that appeared between the rooms: only the hundred live here. */
    private static void strays(ServerLevel w, SanctuaryState s) {
        BlockPos o = s.origin;
        AABB rooms = new AABB(o.getX(), o.getY(), o.getZ(), o.getX() + SanctuaryPlan.W, o.getY() + SanctuaryPlan.H, o.getZ() + SanctuaryPlan.D);
        for (Mob m : w.getEntitiesOfClass(Mob.class, rooms)) {
            if (m instanceof net.minecraft.world.entity.monster.Enemy ? m.hasCustomName() || m.isPersistenceRequired()
                    : !(m instanceof net.minecraft.world.entity.OwnableEntity own) || own.getOwnerUUID() != null || CobblemonActors.pokemonOf(m) == null
                    || TempPokemon.isTemp(m) || CobblemonActors.isBattling(m) || INSIDE.containsValue(m)) continue;
            m.discard();
        }
    }

    private static void drop(Entity e) {
        e.discard();
        TempPokemon.release(e);
    }

    private static void clearMons() {
        for (Entity e : INSIDE.values()) if (!e.isRemoved()) drop(e);
        INSIDE.clear();
    }

    // ------------------------------------------------------------------ selftest

    static TickBuilder.Job testJob(ServerLevel w, int x, int z) {
        SanctuaryState s = SanctuaryState.get(w.getServer());
        clearMons();
        reset();
        tries = 99; // whatever is here
        s.chosen = true;
        s.placed = s.built = s.released = s.guardBeaten = false;
        s.solved = 0;
        s.seed = 4242;
        s.origin = new BlockPos(x, 0, z);
        return new Build(w, s);
    }

    /** All of the lever's work at once, without anybody there. */
    static void testRelease(ServerLevel w) {
        SanctuaryState s = SanctuaryState.get(w.getServer());
        s.released = true;
        for (SanctuaryPlan.Cell c : plan(s).cells) open(w, s, c.front());
        open(w, s, plan(s).doors.get(SanctuaryPlan.TREASURY));
    }

    static void testRestore(MinecraftServer server, net.minecraft.nbt.CompoundTag before) {
        SanctuaryState s = SanctuaryState.get(server), old = SanctuaryState.load(before, server.registryAccess());
        clearMons();
        reset();
        tries = 0;
        s.chosen = old.chosen;
        s.placed = old.placed;
        s.built = old.built;
        s.released = old.released;
        s.guardBeaten = old.guardBeaten;
        s.solved = old.solved;
        s.seed = old.seed;
        s.origin = old.origin;
        s.ground = old.ground;
        s.setDirty();
    }
}
