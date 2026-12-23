package dev.tcgshop.world.leveler;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 2.4.0: what the Ground Leveler may touch. Whitelist: only blocks world generation puts on the surface count as natural;
 * anything unknown is treated as built (BUILT) and left alone. Pure: no world access except the block entity flag.
 */
public final class LevelerRules {
    private LevelerRules() {}

    /** Common ore tag of both loaders (ores of other mods). */
    private static final TagKey<Block> ORES = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "ores"));

    public enum Kind {
        AIR, LIQUID,
        /** Plants, snow layers, leaves: removed, never counted as ground. */
        VEGETATION,
        /** A log or giant mushroom stem: natural only as part of a tree (GroundLeveler checks for leaves). */
        LOG,
        /** Natural ground (dirt, stone, sand, ores, ice...). */
        GROUND,
        /** Built, unknown, holding data or unbreakable: never touched. */
        BUILT
    }

    private static final Set<Block> GROUND = Set.of(Blocks.GRAVEL, Blocks.CLAY, Blocks.SANDSTONE, Blocks.RED_SANDSTONE, Blocks.SNOW_BLOCK,
            Blocks.POWDER_SNOW, Blocks.CALCITE, Blocks.DRIPSTONE_BLOCK, Blocks.POINTED_DRIPSTONE, Blocks.MAGMA_BLOCK, Blocks.SOUL_SAND, Blocks.SOUL_SOIL,
            Blocks.CRIMSON_NYLIUM, Blocks.WARPED_NYLIUM, Blocks.END_STONE, Blocks.BLACKSTONE, Blocks.NETHER_QUARTZ_ORE, Blocks.NETHER_GOLD_ORE,
            Blocks.GLOWSTONE, Blocks.SMOOTH_BASALT, Blocks.MUD, Blocks.MUDDY_MANGROVE_ROOTS, Blocks.MOSS_BLOCK);

    private static final Set<Block> PLANTS = Set.of(Blocks.SUGAR_CANE, Blocks.CACTUS, Blocks.PUMPKIN, Blocks.MELON, Blocks.BAMBOO, Blocks.BAMBOO_SAPLING,
            Blocks.MOSS_CARPET, Blocks.VINE, Blocks.GLOW_LICHEN, Blocks.BIG_DRIPLEAF, Blocks.BIG_DRIPLEAF_STEM, Blocks.SMALL_DRIPLEAF, Blocks.COCOA,
            Blocks.KELP, Blocks.KELP_PLANT, Blocks.SEAGRASS, Blocks.TALL_SEAGRASS, Blocks.SWEET_BERRY_BUSH, Blocks.HANGING_ROOTS, Blocks.SPORE_BLOSSOM,
            Blocks.CAVE_VINES, Blocks.CAVE_VINES_PLANT, Blocks.WEEPING_VINES, Blocks.WEEPING_VINES_PLANT, Blocks.TWISTING_VINES, Blocks.TWISTING_VINES_PLANT,
            Blocks.MANGROVE_ROOTS, Blocks.MANGROVE_PROPAGULE, Blocks.NETHER_WART_BLOCK, Blocks.WARPED_WART_BLOCK, Blocks.SHROOMLIGHT,
            Blocks.CHORUS_PLANT, Blocks.CHORUS_FLOWER, Blocks.SNOW, Blocks.FIRE, Blocks.SOUL_FIRE);

    public static Kind kind(BlockState s) {
        Block b = s.getBlock();
        if (s.isAir()) return Kind.AIR;
        if (b == Blocks.BEE_NEST) return Kind.BUILT; // holds bees: a block entity, never touched
        if (s.hasBlockEntity() || s.is(Blocks.LIGHT) || s.is(Blocks.STRUCTURE_VOID) || s.is(Blocks.BEDROCK)) return Kind.BUILT;
        if (b instanceof LiquidBlock || s.is(Blocks.BUBBLE_COLUMN)) return Kind.LIQUID;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
        if (id.getNamespace().equals("cobblemon")) { // wild Cobblemon plants and ores (its crops need no farmland)
            String c = id.getPath();
            if (c.endsWith("_apricorn") || c.endsWith("_mint") || c.equals("revival_herb") || c.equals("medicinal_leek") || c.equals("big_root")
                    || c.equals("energy_root")) return Kind.VEGETATION;
        }
        if (b instanceof CropBlock || b instanceof StemBlock || b instanceof AttachedStemBlock || s.is(Blocks.NETHER_WART)) return Kind.BUILT; // somebody's farm
        if (b instanceof LeavesBlock) return s.hasProperty(LeavesBlock.PERSISTENT) && s.getValue(LeavesBlock.PERSISTENT) ? Kind.BUILT : Kind.VEGETATION;
        if (s.is(BlockTags.LOGS)) return naturalLog(id.getPath()) ? Kind.LOG : Kind.BUILT;
        if (b instanceof HugeMushroomBlock) return Kind.VEGETATION;
        if (PLANTS.contains(b) || b instanceof BushBlock || b instanceof BambooStalkBlock || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS)) return Kind.VEGETATION;
        if (s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND)
                || s.is(BlockTags.ICE) || s.is(BlockTags.BADLANDS_TERRACOTTA) || s.is(BlockTags.COAL_ORES) || s.is(BlockTags.IRON_ORES)
                || s.is(BlockTags.COPPER_ORES) || s.is(BlockTags.GOLD_ORES) || s.is(BlockTags.REDSTONE_ORES) || s.is(BlockTags.LAPIS_ORES)
                || s.is(BlockTags.DIAMOND_ORES) || s.is(BlockTags.EMERALD_ORES) || s.is(ORES) || GROUND.contains(b)) return Kind.GROUND;
        return Kind.BUILT;
    }

    /** Stripped logs and bark blocks ("wood", "hyphae") are never generated in trees: a player put them there. */
    static boolean naturalLog(String path) {
        return !path.startsWith("stripped_") && !path.contains("_stripped") && !path.endsWith("_wood") && !path.endsWith("_hyphae");
    }

    /** kind() plus the block entity check of the real position. */
    public static Kind kindAt(BlockGetter w, BlockPos p) {
        BlockState s = w.getBlockState(p);
        return s.hasBlockEntity() ? Kind.BUILT : kind(s);
    }

    /** May this block be the finished surface? (what the area's own surface is made of; ores, ice and leaves may not). */
    static boolean surface(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.MUD)
                || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(Blocks.STONE) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.GRAVEL)
                || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.NETHERRACK) || s.is(Blocks.CRIMSON_NYLIUM) || s.is(Blocks.WARPED_NYLIUM)
                || s.is(Blocks.SOUL_SAND) || s.is(Blocks.SOUL_SOIL) || s.is(Blocks.BASALT) || s.is(Blocks.BLACKSTONE) || s.is(Blocks.END_STONE)
                || s.is(Blocks.TERRACOTTA);
    }

    /** What goes under the surface block (the first layers). Never a falling block. */
    static BlockState under(BlockState top) {
        Block b = top.getBlock();
        if (b == Blocks.SAND) return Blocks.SANDSTONE.defaultBlockState();
        if (b == Blocks.RED_SAND) return Blocks.RED_SANDSTONE.defaultBlockState();
        if (b == Blocks.STONE || b == Blocks.GRAVEL) return Blocks.STONE.defaultBlockState();
        if (b == Blocks.NETHERRACK || b == Blocks.CRIMSON_NYLIUM || b == Blocks.WARPED_NYLIUM) return Blocks.NETHERRACK.defaultBlockState();
        if (b == Blocks.SOUL_SAND || b == Blocks.SOUL_SOIL) return Blocks.SOUL_SOIL.defaultBlockState();
        if (b == Blocks.BASALT || b == Blocks.BLACKSTONE || b == Blocks.END_STONE || b == Blocks.TERRACOTTA || b == Blocks.MUD) return b.defaultBlockState();
        return Blocks.DIRT.defaultBlockState();
    }

    /** What goes deeper than the first three layers. */
    static BlockState deep(BlockState under, int y) {
        Block b = under.getBlock();
        if (b == Blocks.DIRT || b == Blocks.MUD || b == Blocks.SANDSTONE || b == Blocks.RED_SANDSTONE || b == Blocks.STONE || b == Blocks.TERRACOTTA)
            return (y < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
        return under;
    }

    /** Next size when the player cycles it. */
    static int nextSize(int size) {
        for (int i = 0; i < SIZES.length; i++) if (SIZES[i] == size) return SIZES[(i + 1) % SIZES.length];
        return SIZES[0];
    }

    /** Blocks per side (odd: the clicked block is the center). */
    public static final int[] SIZES = {9, 17, 25};
}
