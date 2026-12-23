package dev.tcgshop.poster;

import dev.tcgshop.TcgShop;
import dev.tcgshop.shop.DecorBlocks;
import dev.tcgshop.shop.TcgBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

/**
 * 2.0.0 selftest "posters": PosterData NBT round trip and lenient load of garbage, edit validation (bad enums, sizes,
 * yaw, file names with folders, species, aspects all rejected; a good edit accepted), the legacy DecorEntity ->
 * PosterBlockEntity upgrade (same set), and the multiblock (grow to 3x2, shrink to 2x1, a blocked cell refuses a
 * resize without changing anything, breaking a part breaks the whole poster and its parts). Registry entries and
 * the poster_first advancement exist. Logs a FAIL line per problem.
 */
public final class PosterSelfTest {
    private PosterSelfTest() {}

    public static String run(ServerLevel world, BlockPos base) {
        List<String> bad = new ArrayList<>();
        try {
            data(bad);
            validation(bad);
            registry(world, bad);
            BlockPos o = base.offset(31, 18, -27);
            clear(world, o);
            try {
                legacy(world, o, bad);
                clear(world, o);
                multiblock(world, o, bad);
            } finally {
                clear(world, o);
                for (ItemEntity it : world.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(6))) it.discard();
            }
        } catch (RuntimeException e) {
            bad.add("exception " + e);
        }
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] posters FAIL: {}", b);
        return bad.isEmpty() ? "OK (NBT, validation, legacy upgrade, multiblock)" : "FAIL " + bad.size() + " (first: " + bad.get(0) + ")";
    }

    private static void data(List<String> bad) {
        PosterData d = new PosterData();
        d.kind = "mon";
        d.species = "pikachu";
        d.aspects.add("shiny");
        d.png = "my art.png";
        d.bg = "png:sky.png";
        d.shape = "circle";
        d.frame = "neon";
        d.type = "holo";
        d.w = 3;
        d.h = 2;
        d.yaw = 45;
        PosterData r = new PosterData();
        r.load(d.toTag());
        if (!r.equals(d)) bad.add("NBT round trip: " + d.toTag() + " -> " + r.toTag());
        PosterData legacy = new PosterData();
        CompoundTag old = new CompoundTag();
        old.putString("Set", "sv1");
        legacy.load(old); // a pre-2.0 DecorEntity tag (Set only)
        if (!legacy.kind.equals("pack") || !legacy.set.equals("sv1") || legacy.w != 1 || legacy.h != 1) bad.add("old Set-only tag: " + legacy.toTag());
        CompoundTag junk = new CompoundTag();
        junk.putString("Kind", "virus");
        junk.putInt("W", 99);
        junk.putInt("H", -4);
        junk.putString("Png", "../../secret.png");
        junk.putString("Bg", "png:C:/x.png");
        junk.putString("Frame", "lava");
        PosterData j = new PosterData();
        j.load(junk);
        if (!j.kind.equals("pack") || j.w != 3 || j.h != 1 || !j.png.isEmpty() || !j.bg.equals("none") || !j.frame.equals("gold"))
            bad.add("lenient load of junk: " + j.toTag());
    }

    private static CompoundTag good() {
        PosterData d = new PosterData();
        d.kind = "mon";
        d.species = "bulbasaur";
        d.shape = "card";
        d.frame = "pokeball";
        d.type = "canvas";
        d.bg = "grass";
        d.w = 2;
        d.h = 3;
        return d.toTag();
    }

    private static void validation(List<String> bad) {
        String[] err = new String[1];
        if (PosterData.parseEdit(good(), err) == null) bad.add("a good edit was rejected: " + err[0]);
        Object[][] cases = {
                {"Kind", "virus"}, {"Shape", "star"}, {"Frame", "lava"}, {"Type", "3d"}, {"W", 4}, {"H", 0}, {"Yaw", 999},
                {"Species", "Bad Species!"}, {"Species", ""}, {"Bg", "png:../x.png"}, {"Bg", "png:a/b.png"}, {"Bg", "lava"},
        };
        for (Object[] c : cases) {
            CompoundTag t = good();
            if (c[1] instanceof Integer i) t.putInt((String) c[0], i);
            else t.putString((String) c[0], (String) c[1]);
            if (PosterData.parseEdit(t, err) != null) bad.add("edit accepted with " + c[0] + "=" + c[1]);
        }
        CompoundTag png = good();
        png.putString("Kind", "png");
        for (String f : new String[]{"../evil.png", "a/b.png", "c:\\x.png", "x.exe", "", "x".repeat(70) + ".png"}) {
            png.putString("Png", f);
            if (PosterData.parseEdit(png, err) != null) bad.add("png edit accepted with file '" + f + "'");
        }
        png.putString("Png", "my art (1).png");
        if (PosterData.parseEdit(png, err) == null) bad.add("png edit rejected a plain name: " + err[0]);
        CompoundTag many = good();
        ListTag a = new ListTag();
        for (int i = 0; i < 6; i++) a.add(StringTag.valueOf("a" + i));
        many.put("Aspects", a);
        if (PosterData.parseEdit(many, err) != null) bad.add("edit accepted with 6 aspects");
    }

    private static void registry(ServerLevel world, List<String> bad) {
        ResourceLocation part = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "poster_part");
        if (BuiltInRegistries.BLOCK.get(part) != PosterBlocks.PART) bad.add("block poster_part not registered");
        if (BuiltInRegistries.ITEM.containsKey(part)) bad.add("poster_part must not have an item");
        if (BuiltInRegistries.BLOCK_ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "poster")) != PosterBlocks.BE)
            bad.add("block entity type poster not registered");
        if (!PosterBlocks.BE.isValid(TcgBlocks.POSTER.defaultBlockState())) bad.add("poster BE not valid for the poster block");
        if (!TcgBlocks.DECOR_BE.isValid(TcgBlocks.POSTER.defaultBlockState())) bad.add("DECOR_BE must still accept posters (old saves)");
        if (world.getServer().getAdvancements().get(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "poster_first")) == null)
            bad.add("advancement poster_first missing");
    }

    private static void legacy(ServerLevel world, BlockPos o, List<String> bad) {
        BlockState st = TcgBlocks.POSTER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        world.setBlockAndUpdate(o, st);
        if (!(world.getBlockEntity(o) instanceof PosterBlockEntity)) bad.add("a new poster has no PosterBlockEntity");
        world.removeBlockEntity(o);
        DecorBlocks.DecorEntity old = new DecorBlocks.DecorEntity(o, st);
        old.set = "base1";
        world.setBlockEntity(old);
        if (!(world.getBlockEntity(o) instanceof DecorBlocks.DecorEntity)) {
            bad.add("could not set up an old DecorEntity poster");
            return;
        }
        PosterBlockEntity up = PosterServer.upgradeLegacy(world, o);
        if (up == null || world.getBlockEntity(o) != up) bad.add("legacy upgrade did not install a PosterBlockEntity");
        else if (!up.data.kind.equals("pack") || !up.data.set.equals("base1")) bad.add("legacy upgrade lost the set: " + up.data.toTag());
        if (PosterServer.upgradeLegacy(world, o) != up) bad.add("a second upgrade replaced the block entity again");
    }

    private static void multiblock(ServerLevel world, BlockPos o, List<String> bad) {
        Direction f = Direction.NORTH;
        world.setBlockAndUpdate(o, TcgBlocks.POSTER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, f));
        if (!(world.getBlockEntity(o) instanceof PosterBlockEntity be)) {
            bad.add("multiblock: no PosterBlockEntity");
            return;
        }
        PosterData big = be.data.copy();
        big.w = 3;
        big.h = 2;
        String r = PosterServer.apply(world, o, be, big, null);
        if (r != null) bad.add("grow to 3x2 failed: " + r);
        for (int dx = 0; dx < 3; dx++)
            for (int dy = 0; dy < 2; dy++) {
                if (dx == 0 && dy == 0) continue;
                BlockPos c = PosterServer.cell(o, f, dx, dy);
                if (!PosterServer.isOwnPart(world.getBlockState(c), c, o)) bad.add("3x2: no part at " + dx + "," + dy);
            }
        PosterData small = be.data.copy();
        small.w = 2;
        small.h = 1;
        r = PosterServer.apply(world, o, be, small, null);
        if (r != null) bad.add("shrink to 2x1 failed: " + r);
        if (!world.getBlockState(o).is(TcgBlocks.POSTER)) bad.add("shrinking broke the master");
        if (!world.getBlockState(PosterServer.cell(o, f, 2, 0)).isAir() || !world.getBlockState(PosterServer.cell(o, f, 0, 1)).isAir())
            bad.add("shrink left old parts behind");
        if (!PosterServer.isOwnPart(world.getBlockState(PosterServer.cell(o, f, 1, 0)), PosterServer.cell(o, f, 1, 0), o)) bad.add("2x1: part missing");
        // a blocked cell: the resize is refused and nothing changes
        BlockPos blocked = PosterServer.cell(o, f, 2, 2);
        world.setBlockAndUpdate(blocked, Blocks.STONE.defaultBlockState());
        PosterData huge = be.data.copy();
        huge.w = 3;
        huge.h = 3;
        r = PosterServer.apply(world, o, be, huge, null);
        if (!"no_space".equals(r)) bad.add("resize into a stone block was not refused (" + r + ")");
        if (be.data.w != 2 || be.data.h != 1 || !world.getBlockState(PosterServer.cell(o, f, 1, 1)).isAir()) bad.add("a refused resize changed something");
        world.setBlockAndUpdate(blocked, Blocks.AIR.defaultBlockState());
        // breaking the part breaks everything
        world.destroyBlock(PosterServer.cell(o, f, 1, 0), false);
        if (!world.getBlockState(o).isAir()) bad.add("breaking a part left the master");
        int drops = 0;
        for (ItemEntity it : world.getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(4)))
            if (it.getItem().is(TcgBlocks.POSTER_ITEM)) drops += it.getItem().getCount();
        if (drops != 1) bad.add("breaking a 2x1 poster dropped " + drops + " posters (expected 1)");
    }

    private static void clear(ServerLevel world, BlockPos o) {
        for (int dx = -4; dx <= 4; dx++)
            for (int dy = -1; dy <= 4; dy++)
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = o.offset(dx, dy, dz);
                    if (!world.getBlockState(p).isAir()) world.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
    }
}
