package dev.tcgshop.world.leveler;

import dev.tcgshop.TcgShop;
import dev.tcgshop.item.GroundLevelerItem;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.shop.TcgBlocks;
import dev.tcgshop.world.build.TickBuilder;
import dev.tcgshop.world.leveler.LevelerRules.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 2.4.0 selftest "ground_leveler": what counts as natural, the two uses, the saved job, and a real 9x9 job high above the
 * spawn on a little hill with a hole, a tree and a pond (then a chest in the way, which must refuse it). The site is a
 * floating platform and is cleared again.
 */
public final class LevelerSelfTest {
    private LevelerSelfTest() {}

    public static String run(ServerLevel w, BlockPos base) {
        List<String> bad = new ArrayList<>();
        try {
            rules(bad);
            item(w, bad);
            state(w, bad);
            live(w, base, bad);
        } catch (Throwable t) {
            TcgShop.LOGGER.error("[selftest] ground_leveler", t);
            bad.add(t.toString());
        }
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] ground_leveler FAIL: {}", b);
        return bad.isEmpty() ? "OK (rules, uses, saved job, 9x9 hill leveled)" : "FAIL (" + bad.size() + "): " + String.join("; ", bad);
    }

    private static void kinds(List<String> bad, Kind want, Block... blocks) {
        for (Block b : blocks) if (LevelerRules.kind(b.defaultBlockState()) != want)
            bad.add(BuiltInRegistries.BLOCK.getKey(b) + " is " + LevelerRules.kind(b.defaultBlockState()) + ", expected " + want);
    }

    private static void rules(List<String> bad) {
        kinds(bad, Kind.GROUND, Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE, Blocks.DEEPSLATE, Blocks.SAND, Blocks.GRAVEL, Blocks.NETHERRACK, Blocks.END_STONE,
                Blocks.IRON_ORE, Blocks.TERRACOTTA, Blocks.SNOW_BLOCK, Blocks.ICE);
        kinds(bad, Kind.VEGETATION, Blocks.SHORT_GRASS, Blocks.POPPY, Blocks.OAK_LEAVES, Blocks.SUGAR_CANE, Blocks.SNOW, Blocks.VINE, Blocks.CACTUS);
        kinds(bad, Kind.LOG, Blocks.OAK_LOG, Blocks.CRIMSON_STEM);
        kinds(bad, Kind.LIQUID, Blocks.WATER, Blocks.LAVA);
        kinds(bad, Kind.BUILT, Blocks.BEDROCK, Blocks.OAK_PLANKS, Blocks.COBBLESTONE, Blocks.CHEST, Blocks.TORCH, Blocks.WHEAT, Blocks.FARMLAND, Blocks.DIRT_PATH,
                Blocks.STRIPPED_OAK_LOG, Blocks.OAK_WOOD, Blocks.STONE_BRICKS, Blocks.GLASS, Blocks.WHITE_WOOL, Blocks.BEE_NEST, Blocks.SPAWNER, Blocks.OBSIDIAN,
                Blocks.LIGHT, Blocks.END_PORTAL_FRAME, TcgBlocks.DISPLAY_CASE);
        if (LevelerRules.kind(Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true)) != Kind.BUILT) bad.add("placed leaves count as natural");
        if (LevelerRules.nextSize(9) != 17 || LevelerRules.nextSize(17) != 25 || LevelerRules.nextSize(25) != 9 || LevelerRules.nextSize(3) != 9) bad.add("sizes do not cycle");
        for (Block b : new Block[]{Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL, Blocks.GRASS_BLOCK, Blocks.STONE, Blocks.SOUL_SAND, Blocks.CRIMSON_NYLIUM})
            if (LevelerRules.under(b.defaultBlockState()).getBlock() instanceof net.minecraft.world.level.block.FallingBlock) bad.add("falling filler under " + b);
    }

    private static void item(ServerLevel w, List<String> bad) {
        ItemStack st = new ItemStack(TcgItems.GROUND_LEVELER);
        if (GroundLevelerItem.usesLeft(st) != 2) bad.add("a new tool has " + GroundLevelerItem.usesLeft(st) + " uses");
        if (st.isDamageableItem() || st.isEnchantable() || st.getItem().isValidRepairItem(st, st)) bad.add("the tool can be repaired or enchanted");
        GroundLevelerItem.setSize(st, 25);
        GroundLevelerItem.setUses(st, 1);
        if (GroundLevelerItem.usesLeft(st) != 1 || GroundLevelerItem.size(st) != 25) bad.add("uses / size not kept");
        GroundLevelerItem.setUses(st, 0);
        if (!st.isEmpty()) bad.add("not used up after 2 uses");
        var r = w.getServer().getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "ground_leveler")).orElse(null);
        if (r == null || !r.value().getResultItem(w.registryAccess()).is(TcgItems.GROUND_LEVELER)) bad.add("recipe ground_leveler missing");
        if (dev.tcgshop.shop.ShopServer.priceOf(new ItemStack(TcgItems.GROUND_LEVELER), 1.0) <= 0) bad.add("no price");
    }

    private static void state(ServerLevel w, List<String> bad) {
        LevelerState s = new LevelerState();
        UUID owner = UUID.randomUUID();
        s.add(new LevelerState.Record(UUID.randomUUID(), owner, new BlockPos(5, 70, -9), 17, Blocks.SAND, new long[]{1, 2, 3}, new int[]{2}));
        s.owe(owner);
        LevelerState r = LevelerState.fromNbt(s.save(new CompoundTag(), w.registryAccess()), w.registryAccess());
        if (r.jobs().size() != 1) {
            bad.add("job not saved");
            return;
        }
        LevelerState.Record x = r.jobs().get(0);
        if (!x.owner().equals(owner) || !x.center().equals(new BlockPos(5, 70, -9)) || x.size() != 17 || x.top() != Blocks.SAND || x.logs().length != 3 || x.attempts()[0] != 2)
            bad.add("job changed by saving");
        if (r.takeOwed(owner) != 1 || r.takeOwed(owner) != 0) bad.add("owed use not given back exactly once");
    }

    private static void live(ServerLevel w, BlockPos base, List<String> bad) {
        BlockPos c = new BlockPos(base.getX(), Math.min(w.getMaxBuildHeight() - 60, 240), base.getZ());
        int lo = 6;
        for (int cx = c.getX() - lo >> 4; cx <= c.getX() + lo >> 4; cx++) for (int cz = c.getZ() - lo >> 4; cz <= c.getZ() + lo >> 4; cz++) w.getChunk(cx, cz);
        try {
            for (int x = -lo; x <= lo; x++) for (int z = -lo; z <= lo; z++) {
                for (int y = -6; y < 0; y++) put(w, c.offset(x, y, z), Blocks.DIRT.defaultBlockState());
                put(w, c.offset(x, 0, z), Blocks.GRASS_BLOCK.defaultBlockState());
            }
            for (int x = -4; x <= -2; x++) for (int z = -4; z <= 0; z++) for (int y = 1; y <= 3; y++) put(w, c.offset(x, y, z), Blocks.STONE.defaultBlockState()); // hill
            for (int y = 0; y >= -3; y--) put(w, c.offset(3, y, 3), Blocks.AIR.defaultBlockState()); // hole
            for (int x = 0; x <= 1; x++) put(w, c.offset(x, 0, -3), Blocks.WATER.defaultBlockState()); // pond
            for (int y = 1; y <= 4; y++) put(w, c.offset(3, y, -2), Blocks.OAK_LOG.defaultBlockState()); // tree
            BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState();
            for (int x = 2; x <= 4; x++) for (int z = -3; z <= -1; z++) for (int y = 4; y <= 5; y++)
                if (w.isEmptyBlock(c.offset(x, y, z))) put(w, c.offset(x, y, z), leaves);
            put(w, c.offset(0, 1, 2), Blocks.CHEST.defaultBlockState());
            if (GroundLeveler.scan(w, c, 9).error() == null) bad.add("a chest in the way did not refuse the job");
            put(w, c.offset(0, 1, 2), Blocks.OAK_LOG.defaultBlockState());
            if (GroundLeveler.scan(w, c, 9).error() == null) bad.add("a log without a tree did not refuse the job");
            put(w, c.offset(0, 1, 2), Blocks.AIR.defaultBlockState());
            GroundLeveler.Plan plan = GroundLeveler.scan(w, c, 9);
            if (plan.error() != null) {
                bad.add("hill refused: " + plan.error().getString());
                return;
            }
            if (!plan.top().is(Blocks.GRASS_BLOCK) || plan.logs().length != 4 || plan.fill() < 6 || plan.dig() < 45) bad.add("plan " + plan.top() + ", " + plan.logs().length
                    + " logs, dig " + plan.dig() + ", fill " + plan.fill());
            LevelerState.Record r = GroundLeveler.start(w, UUID.randomUUID(), c, 9, plan);
            TickBuilder.drain(w.getServer(), "leveler:" + r.id(), 20_000);
            if (TickBuilder.running("leveler:" + r.id())) bad.add("job not finished");
            if (LevelerState.get(w).jobs().contains(r)) bad.add("finished job still saved");
            int wrong = 0;
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
                if (!w.getBlockState(c.offset(x, 0, z)).is(Blocks.GRASS_BLOCK)) wrong++;
                for (int y = 1; y <= 6; y++) if (!w.isEmptyBlock(c.offset(x, y, z))) wrong++;
                for (int y = -3; y < 0; y++) if (w.isEmptyBlock(c.offset(x, y, z))) wrong++;
            }
            if (wrong > 0) bad.add(wrong + " cells not level");
            if (GroundLeveler.scan(w, c, 9).error() == null) bad.add("level ground may be leveled again");
        } finally {
            for (int y = 10; y >= -6; y--) for (int x = -lo; x <= lo; x++) for (int z = -lo; z <= lo; z++) put(w, c.offset(x, y, z), Blocks.AIR.defaultBlockState());
        }
    }

    private static void put(ServerLevel w, BlockPos p, BlockState s) {
        w.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }
}
