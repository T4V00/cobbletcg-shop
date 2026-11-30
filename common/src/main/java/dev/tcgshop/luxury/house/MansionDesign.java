package dev.tcgshop.luxury.house;

import dev.masterball.api.platform.Platform;
import dev.tcgshop.luxury.LuxuryBlocks;
import dev.tcgshop.luxury.StatueBlock;
import dev.tcgshop.luxury.StatueTier;
import dev.tcgshop.shop.ShopDisplayBlock;
import dev.tcgshop.shop.TcgBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * Procedural design of the MasterBall Mansion estate (100x100), without NBT files. LOCAL coordinates: x 0..99 from
 * west to east, z 0..99 from north to south (the gate is at z = 0 and faces north), y relative to the ground (y = -1 is the grass
 * layer; you walk at y = 0). Oriented blocks are stored facing local directions and
 * {@link MansionBuilder} rotates them according to {@link MansionPlan}.
 * <p>
 * Two layers:
 *  · structure ({@link #cells}): walls, floors, roof, paths... placed bottom to top;
 *  · decoration ({@link #decor}, in insertion order): furniture, carpets, lamps, plants, water, beds, doors, chests,
 *    statues... placed afterwards, once everything that supports them exists.
 * CobbleFurnies furniture, Pokéblocks plushies and Cobblemon blocks by registry id: if the mod is missing, a
 * vanilla (or our own) equivalent is used, or the piece is skipped. No copyrighted art: only blocks from the installed mods.
 * <p>
 * 1.4.0 (M) overhaul. Weak spots of the 0.9.5 design and what replaced them:
 *  · flat walls (one plane of quartz with bare panes) → pilasters every 8 blocks, a plinth, a black string course and a
 *    quartz cornice standing out from the wall, sills and lintels on every window, two first-floor balconies;
 *  · one uniform stepped roof → corner turrets with spires, lit dormers on the front and back slopes, two chimneys,
 *    the Poké Ball tower kept;
 *  · rooms with a single floor material, a lantern grid as the only light and half of them nearly empty → per-room
 *    floors (parquet, borders, inlays), a themed layout for every room (fireplace living room, Pokémon Center, chef's
 *    kitchen with a cellar, collector's gallery, master suite, office, game room...), our own 1.4.0 lamps (chandeliers,
 *    pendants, sconces, torchieres, spotlights) and an automatic pass that hides a light in every spot that would
 *    still be dark (no mob spawns anywhere inside the estate, see {@link #hideDarkSpots});
 *  · fallbacks that looked wrong without CobbleFurnies (TVs and upper cabinets vanished, floor lamps became lanterns on
 *    the floor, the four "statue_*" furniture ids don't exist and showed up as decorated pots) → our own poster as the
 *    TV, trapdoor cabinets, our torchiere / desk lamp, and real luxury statues;
 *  · bare garden (random flowers and one hedge) → formal parterres, avenue hedges, benches, a garden shed, a gazebo,
 *    cherry and apricorn trees and the legendary shrine;
 *  · statues placed as pre-1.2 (LEGACY) blocks, too close to each other and to the furniture, and dropped as items
 *    whenever the builder cleared them on a rebuild → full-size statues ({@link #statue}) whose whole footprint box
 *    (any facing, so any plan rotation) is reserved and kept clear, with a walkable margin, and a builder that keeps or
 *    silently replaces its own statues (see {@link MansionBuilder});
 *  · no storage → 12+ chests (several double) and barrels with a one-time welcome loot ({@link Deco#loot}).
 */
public final class MansionDesign {
    public static final int W = 100, D = 100, Y_MIN = -8, Y_MAX = 40, H = Y_MAX - Y_MIN + 1;
    /** Special values of {@link #cells}: don't touch (subsoil) and air (cleared). */
    public static final short KEEP = 0, AIR = 1;
    /** Design generation: 0 = the original 0.9.5 estate (records saved before 1.4.0), 2 = the 1.4.0 overhaul. */
    public static final int VERSION = 2;

    /**
     * A decoration piece. hook = call Block.setPlacedBy (multi-block statues and displays); statue = index in
     * {@link #statues} for a statue base (-1 otherwise); loot = welcome loot kind ("bedroom"...) for a container, or null.
     */
    public record Deco(int x, int y, int z, BlockState state, boolean hook, int statue, @Nullable String loot) {
        Deco(int x, int y, int z, BlockState state, boolean hook) {
            this(x, y, z, state, hook, -1, null);
        }
    }

    /** A luxury statue of the design: base (local), tier and local facing. */
    public record StatueSpec(int index, int x, int y, int z, StatueTier tier, Direction facing) {}

    /** Resident Pokémon: species, local position, level, radius it may wander and whether it stays still (no AI). */
    public record ResidentSpec(String species, double x, double y, double z, int level, int radius, boolean still) {}

    /** Where the estate's legendary lives: the shrine of the 1.4.0 design, or an open lawn of the 0.9.5 one. */
    public static final double[] LEGENDARY_SPOT = {88.5, 0, 86.5}, LEGENDARY_SPOT_V0 = {84.5, 0, 82.5};
    /** Radius the legendary may wander from its spot. */
    public static final int LEGENDARY_RADIUS = 5;
    /** Statues of the 0.9.5 design (legacy blocks in the trophy room): local x, y, z and tier. */
    public static final int[][] OLD_STATUES = {{69, 1, 40, 0}, {69, 1, 44, 1}, {69, 1, 48, 2}};

    public static double[] legendarySpot(int designVersion) {
        return designVersion >= VERSION ? LEGENDARY_SPOT : LEGENDARY_SPOT_V0;
    }

    final short[] cells = new short[W * D * H];
    final List<BlockState> palette = new ArrayList<>();
    private final Map<BlockState, Short> index = new HashMap<>();
    private final LinkedHashMap<Integer, Deco> decoMap = new LinkedHashMap<>();
    /** Statue footprint boxes (nothing else may go there) and their walkable margins (no decoration). */
    private final BitSet reserved = new BitSet(W * D * H), clear = new BitSet(W * D * H);
    public final List<ResidentSpec> residents = new ArrayList<>();
    public final List<StatueSpec> statues = new ArrayList<>();
    /** Design mistakes found while generating (a block thrown into a statue box): the selftest wants 0. */
    public int conflicts;
    /** Hidden light blocks added by {@link #hideDarkSpots} and spots it could not light. */
    public int hiddenLights, unlit;

    public final boolean furnies, cobblemon, plush;
    private final Random rnd;

    // ------------------------------------------------------------------ base palette
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState QUARTZ = Blocks.QUARTZ_BLOCK.defaultBlockState();
    private static final BlockState SMOOTH_QUARTZ = Blocks.SMOOTH_QUARTZ.defaultBlockState();
    private static final BlockState QUARTZ_BRICKS = Blocks.QUARTZ_BRICKS.defaultBlockState();
    private static final BlockState PILLAR = Blocks.QUARTZ_PILLAR.defaultBlockState();
    private static final BlockState CHISELED = Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState();
    private static final BlockState STONE_BRICKS = Blocks.STONE_BRICKS.defaultBlockState();
    private static final BlockState MOSSY = Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
    private static final BlockState RED = Blocks.RED_CONCRETE.defaultBlockState();
    private static final BlockState WHITE = Blocks.WHITE_CONCRETE.defaultBlockState();
    private static final BlockState BLACK = Blocks.BLACK_CONCRETE.defaultBlockState();
    private static final BlockState PURPLE = Blocks.PURPLE_CONCRETE.defaultBlockState();
    private static final BlockState ROOF = Blocks.RED_NETHER_BRICKS.defaultBlockState();
    private static final BlockState ROOF_STAIRS = Blocks.RED_NETHER_BRICK_STAIRS.defaultBlockState();
    private static final BlockState DARK_PLANKS = Blocks.DARK_OAK_PLANKS.defaultBlockState();
    private static final BlockState SPRUCE_PLANKS = Blocks.SPRUCE_PLANKS.defaultBlockState();
    private static final BlockState PATH = Blocks.POLISHED_DIORITE.defaultBlockState();
    private static final BlockState PATH_EDGE = Blocks.POLISHED_ANDESITE.defaultBlockState();
    private static final BlockState GLASS = Blocks.GLASS_PANE.defaultBlockState();
    private static final BlockState FENCE = Blocks.DARK_OAK_FENCE.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState LANTERN = Blocks.LANTERN.defaultBlockState();
    private static final BlockState HANGING = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
    private static final BlockState BLACKSTONE = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
    private static final BlockState BRICKS = Blocks.BRICKS.defaultBlockState();
    private static final BlockState QUARTZ_SLAB = Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState();
    private static final BlockState QUARTZ_STAIRS = Blocks.QUARTZ_STAIRS.defaultBlockState();

    private static final String F = "cobblefurnies:", PB = "pokeblocks:", CM = "cobblemon:", OWN = "tcgshop:";

    private MansionDesign(long seed) {
        this.furnies = Platform.INSTANCE.isModLoaded("cobblefurnies");
        this.cobblemon = Platform.INSTANCE.isModLoaded("cobblemon");
        this.plush = Platform.INSTANCE.isModLoaded("pokeblocks");
        this.rnd = new Random(seed);
        palette.add(null); // KEEP
        palette.add(Blocks.AIR.defaultBlockState()); // AIR
        index.put(Blocks.AIR.defaultBlockState(), AIR);
    }

    /** The last designs generated (a preview and its confirmation, a resume...): never modified after generation. */
    private static final LinkedHashMap<Long, MansionDesign> CACHE = new LinkedHashMap<>(4, 0.75f, true);

    /** Generates the whole estate (deterministic for a seed); the last two are kept, as generating takes a moment. */
    public static MansionDesign generate(long seed) {
        synchronized (CACHE) {
            MansionDesign d = CACHE.get(seed);
            if (d != null) return d;
        }
        MansionDesign d = generateFresh(seed);
        synchronized (CACHE) {
            CACHE.put(seed, d);
            while (CACHE.size() > 2) CACHE.remove(CACHE.keySet().iterator().next());
        }
        return d;
    }

    /** Generates the estate without the cache (selftest). */
    public static MansionDesign generateFresh(long seed) {
        MansionDesign d = new MansionDesign(seed);
        d.build();
        return d;
    }

    // ------------------------------------------------------------------ access (MansionBuilder)

    public static int idx(int x, int y, int z) {
        return ((y - Y_MIN) * D + z) * W + x;
    }

    public short cell(int x, int y, int z) {
        return cells[idx(x, y, z)];
    }

    @Nullable
    public BlockState stateOf(short v) {
        return v <= AIR ? (v == AIR ? palette.get(AIR) : null) : palette.get(v);
    }

    public Collection<Deco> decor() {
        return decoMap.values();
    }

    /** The decoration piece at that local cell, or null. */
    @Nullable
    public Deco decoAt(int x, int y, int z) {
        return in(x, y, z) ? decoMap.get(idx(x, y, z)) : null;
    }

    /** Is that local cell inside a statue's reserved footprint box? */
    public boolean inStatueBox(int x, int y, int z) {
        return in(x, y, z) && reserved.get(idx(x, y, z));
    }

    /** Structure blocks (not counting air or subsoil) + decoration pieces: for the dry run. */
    public int blockCount() {
        int n = 0;
        for (short c : cells) if (c > AIR) n++;
        return n + decoMap.size();
    }

    // ------------------------------------------------------------------ block utilities

    @Nullable
    static BlockState block(String id) {
        ResourceLocation i = ResourceLocation.tryParse(id.contains(":") ? id : "minecraft:" + id);
        if (i == null || !BuiltInRegistries.BLOCK.containsKey(i)) return null;
        Block b = BuiltInRegistries.BLOCK.get(i);
        return b == Blocks.AIR ? null : b.defaultBlockState();
    }

    /** Sets a property by name and text value (if the block has it and the value is valid). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    @Nullable
    static BlockState prop(@Nullable BlockState s, String name, String value) {
        if (s == null) return null;
        for (Property<?> p : s.getProperties()) {
            if (!p.getName().equals(name)) continue;
            Optional<?> v = p.getValue(value);
            if (v.isPresent()) return s.setValue((Property) p, (Comparable) v.get());
        }
        return s;
    }

    /** Orients a block ("facing" property, if it has one). */
    @Nullable
    static BlockState face(@Nullable BlockState s, Direction d) {
        return prop(s, "facing", d.getSerializedName());
    }

    /** Maximum value of an integer property (e.g. an apricorn's age: ripe). */
    @Nullable
    static BlockState maxInt(@Nullable BlockState s, String name) {
        if (s == null) return null;
        for (Property<?> p : s.getProperties())
            if (p instanceof IntegerProperty ip && p.getName().equals(name)) {
                int max = ip.getPossibleValues().stream().mapToInt(Integer::intValue).max().orElse(0);
                return s.setValue(ip, max);
            }
        return s;
    }

    /** CobbleFurnies furniture (if the mod is present) or the fallback (may be null = nothing is placed). */
    @Nullable
    private BlockState furn(String path, @Nullable BlockState fallback) {
        if (furnies) {
            BlockState s = block(F + path);
            if (s != null) return s;
        }
        return fallback;
    }

    @Nullable
    private BlockState cob(String path, @Nullable BlockState fallback) {
        if (cobblemon) {
            BlockState s = block(CM + path);
            if (s != null) return s;
        }
        return fallback;
    }

    /** One of our own blocks by path (the 1.4.0 lamps...), or the fallback if it isn't registered. */
    private static BlockState own(String path, BlockState fallback) {
        BlockState s = block(OWN + path);
        return s != null ? s : fallback;
    }

    @Nullable
    private BlockState doll(String species) {
        return plush ? block(PB + "pokedoll_" + species) : null;
    }

    private static BlockState stairs(BlockState s, Direction tall) {
        return s.setValue(StairBlock.FACING, tall).setValue(StairBlock.HALF, Half.BOTTOM);
    }

    /** Upside-down stairs (cornices, lintels): the tall side against facing. */
    private static BlockState topStairs(BlockState s, Direction tall) {
        return s.setValue(StairBlock.FACING, tall).setValue(StairBlock.HALF, Half.TOP);
    }

    private static BlockState slab(BlockState s, SlabType t) {
        return s.setValue(SlabBlock.TYPE, t);
    }

    private static BlockState leaves(BlockState s) {
        return s.hasProperty(LeavesBlock.PERSISTENT) ? s.setValue(LeavesBlock.PERSISTENT, true) : prop(s, "persistent", "true");
    }

    // ------------------------------------------------------------------ canvas writing

    private short id(BlockState s) {
        Short v = index.get(s);
        if (v != null) return v;
        short n = (short) palette.size();
        palette.add(s);
        index.put(s, n);
        return n;
    }

    private static boolean in(int x, int y, int z) {
        return x >= 0 && x < W && z >= 0 && z < D && y >= Y_MIN && y <= Y_MAX;
    }

    private void set(int x, int y, int z, @Nullable BlockState s) {
        if (s == null || !in(x, y, z)) return;
        int i = idx(x, y, z);
        if (reserved.get(i)) { // a statue's footprint: never built over
            if (!s.isAir()) conflicts++;
            return;
        }
        cells[i] = s.isAir() ? AIR : id(s);
        decoMap.remove(i); // structure overrides an earlier decoration in the same spot
    }

    private void air(int x, int y, int z) {
        if (in(x, y, z) && !reserved.get(idx(x, y, z))) {
            cells[idx(x, y, z)] = AIR;
            decoMap.remove(idx(x, y, z));
        }
    }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, @Nullable BlockState s) {
        if (s == null) return;
        for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
            for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
                for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) set(x, y, z, s);
    }

    private void fillAir(int x0, int y0, int z0, int x1, int y1, int z1) {
        for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
            for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
                for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) air(x, y, z);
    }

    /** Decoration (null = nothing). The spot is left as air in the structure; if there was already decoration there, it is replaced. */
    private void deco(int x, int y, int z, @Nullable BlockState s) {
        deco(x, y, z, s, false, null);
    }

    private void deco(int x, int y, int z, @Nullable BlockState s, boolean hook) {
        deco(x, y, z, s, hook, null);
    }

    private void deco(int x, int y, int z, @Nullable BlockState s, boolean hook, @Nullable String loot) {
        if (s == null || !in(x, y, z)) return;
        int i = idx(x, y, z);
        if (reserved.get(i)) { conflicts++; return; } // inside a statue
        if (clear.get(i)) return; // the walkable margin around a statue stays free
        cells[i] = AIR;
        decoMap.put(i, new Deco(x, y, z, s, hook, -1, loot));
    }

    private boolean hasDeco(int x, int y, int z) {
        return in(x, y, z) && decoMap.containsKey(idx(x, y, z));
    }

    /** Free for decoration: air, no decoration, not part of a statue or its margin. */
    private boolean isAir(int x, int y, int z) {
        if (!in(x, y, z)) return false;
        int i = idx(x, y, z);
        return cells[i] == AIR && !decoMap.containsKey(i) && !reserved.get(i) && !clear.get(i);
    }

    private boolean solidAt(int x, int y, int z) {
        return in(x, y, z) && cells[idx(x, y, z)] > AIR;
    }

    /** Two-tall block (tall plant, PC...): lower and upper half with the "half"/"part" property. */
    private void deco2(int x, int y, int z, @Nullable BlockState s, String prop, String lower, String upper) {
        if (s == null) return;
        deco(x, y, z, prop(s, prop, lower));
        deco(x, y + 1, z, prop(s, prop, upper));
    }

    /** Seat: furniture facing front or, without CobbleFurnies, wooden stairs (which sit the other way round). */
    private void seat(int x, int y, int z, String furniesId, BlockState stairsFallback, Direction front) {
        BlockState f = furnies ? block(F + furniesId) : null;
        deco(x, y, z, f != null ? face(f, front) : stairs(stairsFallback, front.getOpposite()));
    }

    /** Plain bench (garden): stairs, the person sitting on it looks toward front. */
    private void bench(int x0, int z0, int x1, int z1, Direction front) {
        for (int z = z0; z <= z1; z++)
            for (int x = x0; x <= x1; x++) deco(x, 0, z, stairs(Blocks.SPRUCE_STAIRS.defaultBlockState(), front.getOpposite()));
    }

    /** Oriented furniture (or its equivalent). */
    private void piece(int x, int y, int z, String furniesId, @Nullable BlockState fallback, Direction front) {
        deco(x, y, z, face(furn(furniesId, fallback), front));
    }

    /** TV: CobbleFurnies' or, without it, one of our posters (a framed card picture that reads as a screen). */
    private void tv(int x, int y, int z, Direction front) {
        piece(x, y, z, "tv", TcgBlocks.POSTER.defaultBlockState(), front);
    }

    /** Wall cabinet: CobbleFurnies' or a closed spruce trapdoor fixed to the top of the block. */
    private void upperCabinet(int x, int y, int z, Direction front) {
        BlockState trap = Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.HALF, Half.TOP);
        piece(x, y, z, "white_upper_cabinet", trap, front);
    }

    private void table(int x0, int z0, int x1, int z1, int y, String furniesId) {
        BlockState t = furn(furniesId, slab(Blocks.DARK_OAK_SLAB.defaultBlockState(), SlabType.TOP));
        for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) deco(x, y, z, t);
    }

    /** Floor lamp: CobbleFurnies' lamp of that colour or our 1.4.0 torchiere. */
    private void lamp(int x, int y, int z, String color) {
        BlockState l = furn(color + "_lamp", null);
        if (l != null) deco(x, y, z, prop(prop(l, "mount_type", "floor"), "lit", "true"));
        else deco(x, y, z, own("light_torchiere", LANTERN));
    }

    /** Our torchiere (1.4.0 lighting). */
    private void torchiere(int x, int y, int z) {
        deco(x, y, z, own("light_torchiere", LANTERN));
    }

    /** Our desk lamp, on top of a desk / nightstand (needs a block under it). */
    private void deskLamp(int x, int y, int z, Direction front) {
        deco(x, y, z, face(own("light_desk_lamp", LANTERN), front));
    }

    /** Our wall sconce: fixed to the wall behind it (the side opposite to front). */
    private void sconce(int x, int y, int z, Direction front) {
        if (!solidAt(x - front.getStepX(), y, z - front.getStepZ())) return;
        deco(x, y, z, face(own("light_wall_sconce", LANTERN), front));
    }

    /** One of our ceiling lamps (needs the ceiling right above), or a hanging lantern. */
    private void ceilingLamp(int x, int y, int z, String lampId) {
        if (!solidAt(x, y + 1, z)) return;
        deco(x, y, z, own(lampId, HANGING));
    }

    private void plant(int x, int y, int z) {
        BlockState p = furn("potted_pothos", Blocks.POTTED_FERN.defaultBlockState());
        deco(x, y, z, face(p, Direction.SOUTH));
    }

    private void tallPlant(int x, int y, int z, String furniesId) {
        BlockState p = furnies ? block(F + furniesId) : null;
        if (p != null) deco2(x, y, z, p, "half", "lower", "upper");
        else deco(x, y, z, Blocks.POTTED_AZALEA.defaultBlockState());
    }

    private void bed(int x, int y, int footZ, Direction towardHead, BlockState bed) {
        int hx = x + towardHead.getStepX(), hz = footZ + towardHead.getStepZ();
        deco(x, y, footZ, bed.setValue(BedBlock.FACING, towardHead).setValue(BedBlock.PART, BedPart.FOOT));
        deco(hx, y, hz, bed.setValue(BedBlock.FACING, towardHead).setValue(BedBlock.PART, BedPart.HEAD));
    }

    private void door(int x, int y, int z, Direction facing, DoorHingeSide hinge) {
        BlockState d = Blocks.DARK_OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, facing).setValue(DoorBlock.HINGE, hinge);
        deco(x, y, z, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        deco(x, y + 1, z, d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private void carpet(int x0, int z0, int x1, int z1, int y, String inner, String border) {
        for (int z = z0; z <= z1; z++)
            for (int x = x0; x <= x1; x++) {
                boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
                String c = edge ? border : inner;
                BlockState s = furn(c + "_poke_wool_carpet", block(c + "_carpet"));
                if (isAir(x, y, z)) deco(x, y, z, s);
            }
    }

    /** Ceiling lamps in a grid (y = lamp height, right under the ceiling): our lamp of that id, or lanterns. */
    private void hangGrid(int x0, int z0, int x1, int z1, int y, int step, String lampId) {
        BlockState lamp = own(lampId, HANGING);
        for (int z = z0 + step / 2; z <= z1; z += step)
            for (int x = x0 + step / 2; x <= x1; x += step)
                if (isAir(x, y, z) && solidAt(x, y + 1, z)) deco(x, y, z, lamp);
    }

    /** Single chest (welcome loot kind or null). */
    private void chest(int x, int y, int z, Direction facing, @Nullable String loot) {
        deco(x, y, z, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing).setValue(ChestBlock.TYPE, ChestType.SINGLE), false, loot);
    }

    /**
     * Double chest: the LEFT half at (x, z) (it holds the loot) and the RIGHT half next to it, toward facing's
     * clockwise side (where vanilla's {@code ChestBlock.getConnectedDirection} looks for it).
     */
    private void doubleChest(int x, int y, int z, Direction facing, @Nullable String loot) {
        Direction side = facing.getClockWise();
        BlockState c = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing);
        deco(x, y, z, c.setValue(ChestBlock.TYPE, ChestType.LEFT), false, loot);
        deco(x + side.getStepX(), y, z + side.getStepZ(), c.setValue(ChestBlock.TYPE, ChestType.RIGHT));
    }

    private void barrel(int x, int y, int z, Direction facing, @Nullable String loot) {
        deco(x, y, z, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, facing), false, loot);
    }

    /**
     * One of our multi-block displays (home pedestal, showcase...): the master with the hook (it places the other
     * parts and gets the owner) plus every other part as its own decoration entry, so the builder knows those cells
     * belong to the design (it keeps them on a rebuild instead of clearing them and breaking the display).
     */
    private void display(int x, int y, int z, ShopDisplayBlock b, Direction facing) {
        BlockState s = face(b.defaultBlockState(), facing).setValue(ShopDisplayBlock.PART, 0);
        deco(x, y, z, s, true);
        BlockPos m = new BlockPos(x, y, z);
        for (int p = 1; p < b.kind.parts(); p++) {
            BlockPos q = b.kind.partPos(m, facing, p);
            deco(q.getX(), q.getY(), q.getZ(), s.setValue(ShopDisplayBlock.PART, p));
        }
    }

    /**
     * A full-size luxury statue (never LEGACY) facing facing. Its whole WxWxH box is reserved, so the footprint stays
     * free in any facing (and so in every plan rotation, which maps the box onto itself), and a one-block margin around
     * its lowest two layers is kept free of decoration. Anything already built in the box counts as a conflict.
     */
    private void statue(int x, int y, int z, StatueTier t, Direction facing) {
        int r = t.radius(), h = t.heightBlocks();
        for (int dy = 0; dy < h; dy++)
            for (int dz = -r; dz <= r; dz++)
                for (int dx = -r; dx <= r; dx++) {
                    int px = x + dx, py = y + dy, pz = z + dz;
                    if (!in(px, py, pz)) { conflicts++; continue; }
                    int i = idx(px, py, pz);
                    if (cells[i] > AIR || decoMap.containsKey(i) || reserved.get(i)) conflicts++;
                    cells[i] = AIR;
                    decoMap.remove(i);
                    reserved.set(i);
                }
        for (int dy = 0; dy < Math.min(2, h); dy++)
            for (int dz = -r - 1; dz <= r + 1; dz++)
                for (int dx = -r - 1; dx <= r + 1; dx++) {
                    int px = x + dx, py = y + dy, pz = z + dz;
                    if (in(px, py, pz) && !reserved.get(idx(px, py, pz))) {
                        clear.set(idx(px, py, pz));
                        decoMap.remove(idx(px, py, pz));
                    }
                }
        BlockState s = LuxuryBlocks.BLOCKS.get(t).defaultBlockState().setValue(StatueBlock.FACING, facing).setValue(StatueBlock.LEGACY, false);
        int n = statues.size();
        statues.add(new StatueSpec(n, x, y, z, t, facing));
        decoMap.put(idx(x, y, z), new Deco(x, y, z, s, true, n, null));
    }

    /** Colour of a ball motif at point (du, dv) of a disc of radius r (dv < 0 = top half). null = outside. */
    @Nullable
    private static BlockState ball(double du, double dv, double r, BlockState top) {
        double d = Math.sqrt(du * du + dv * dv);
        if (d > r) return null;
        if (d > r - 0.9) return BLACK;
        double btn = Math.max(1.3, r * 0.34);
        if (d <= btn * 0.55) return WHITE;
        if (d <= btn) return BLACK;
        if (Math.abs(dv) <= Math.max(0.6, r * 0.12)) return BLACK;
        return dv < 0 ? top : WHITE;
    }

    @Nullable
    private static BlockState ball(double du, double dv, double r) {
        return ball(du, dv, r, RED);
    }

    /** Poké Ball (or other ball) medallion on the floor (layer y), centered at (cx, cz) (block-edge coordinates). */
    private void floorBall(double cx, double cz, double r, int y, BlockState top) {
        for (int z = (int) Math.floor(cz - r); z <= (int) Math.ceil(cz + r); z++)
            for (int x = (int) Math.floor(cx - r); x <= (int) Math.ceil(cx + r); x++) {
                BlockState s = ball(x + 0.5 - cx, z + 0.5 - cz, r, top);
                if (s != null) set(x, y, z, s);
            }
    }

    private void floorBall(double cx, double cz, double r, int y) {
        floorBall(cx, cz, r, y, RED);
    }

    // ------------------------------------------------------------------ design

    private void build() {
        // ground: grass across the whole estate (y = -1); the rest of the subsoil is kept (foundations fill gaps)
        fill(0, -1, 0, W - 1, -1, D - 1, GRASS);
        fillAir(0, 0, 0, W - 1, Y_MAX, D - 1);

        gardenWall();
        paths();
        fountain(20, 16);
        fountain(79, 16);
        parterre(28, 3, 40, 11, new String[]{"red_tulip", "white_tulip", "pink_tulip", "orange_tulip"});
        parterre(59, 3, 71, 11, new String[]{"allium", "azure_bluet", "cornflower", "oxeye_daisy"});
        pool();
        house();
        shed();
        gazebo();
        shrine();
        hedgesAndBeds();
        benches();
        trees();
        gardenLamps();
        flowers();
        residentsPlan();
        hideDarkSpots();
    }

    private void gardenWall() {
        for (int i = 0; i < W; i++) {
            wallColumn(i, 0);
            wallColumn(i, D - 1);
        }
        for (int i = 1; i < D - 1; i++) {
            wallColumn(0, i);
            wallColumn(W - 1, i);
        }
        // gate: 10-wide opening with pillars, black/red lintel (Poké Ball band) and lanterns
        fillAir(45, 0, 0, 54, 4, 0);
        fill(45, -1, 0, 54, -1, 0, PATH);
        fill(44, 0, 0, 44, 6, 0, PILLAR);
        fill(55, 0, 0, 55, 6, 0, PILLAR);
        fill(45, 5, 0, 54, 5, 0, BLACK);
        fill(44, 6, 0, 55, 6, 0, RED);
        fill(44, 7, 0, 55, 7, 0, slab(Blocks.RED_NETHER_BRICK_SLAB.defaultBlockState(), SlabType.BOTTOM));
        set(49, 5, 0, WHITE);
        set(50, 5, 0, WHITE);
        deco(47, 4, 0, HANGING);
        deco(52, 4, 0, HANGING);
        set(44, 7, 0, CHISELED);
        set(55, 7, 0, CHISELED);
        deco(44, 8, 0, LANTERN);
        deco(55, 8, 0, LANTERN);
    }

    private void wallColumn(int x, int z) {
        boolean post = (x % 9 == 0 && (z == 0 || z == D - 1)) || (z % 9 == 0 && (x == 0 || x == W - 1));
        if (post) {
            fill(x, 0, z, x, 3, z, PILLAR);
            set(x, 4, z, CHISELED);
            deco(x, 5, z, LANTERN);
        } else {
            for (int y = 0; y <= 2; y++) set(x, y, z, rnd.nextInt(100) < 15 ? MOSSY : STONE_BRICKS);
            set(x, 3, z, slab(Blocks.STONE_BRICK_SLAB.defaultBlockState(), SlabType.BOTTOM));
        }
    }

    private void paths() {
        // avenue from the gate to the portico
        for (int z = 1; z <= 25; z++)
            for (int x = 46; x <= 53; x++) set(x, -1, z, x == 46 || x == 53 ? PATH_EDGE : PATH);
        // plaza with the large Poké Ball medallion
        floorBall(50.0, 16.0, 7.0, -1);
        // cross path to the fountains; side paths (kept clear of the house's pilasters and turrets) to the back garden
        fill(25, -1, 15, 42, -1, 16, PATH_EDGE);
        fill(57, -1, 15, 74, -1, 16, PATH_EDGE);
        fill(17, -1, 21, 18, -1, 80, PATH_EDGE);
        fill(81, -1, 21, 82, -1, 86, PATH_EDGE);
        fill(17, -1, 76, 27, -1, 77, PATH_EDGE);
        fill(72, -1, 76, 82, -1, 77, PATH_EDGE);
        // back exit from the dining room to the pool; garden shed; gazebo
        fill(29, -1, 72, 30, -1, 75, PATH_EDGE);
        fill(9, -1, 31, 16, -1, 31, PATH_EDGE);
        // low hedges along the first stretch of the avenue
        BlockState hedge = leaves(Blocks.AZALEA_LEAVES.defaultBlockState());
        for (int z = 1; z <= 9; z++) {
            if (z == 4) continue; // lamp posts
            set(44, 0, z, hedge);
            set(55, 0, z, hedge);
        }
        // avenue lamp posts
        for (int z : new int[]{4, 23}) {
            lampPost(45, z);
            lampPost(54, z);
        }
    }

    /** Garden lamp post: blackstone wall base, two fence posts and a lantern on top. */
    private void lampPost(int x, int z) {
        set(x, 0, z, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
        set(x, 1, z, FENCE);
        set(x, 2, z, FENCE);
        deco(x, 3, z, LANTERN);
    }

    /** Round fountain with a 3x3x3 Poké Ball on top of the central pillar and lanterns on the rim. */
    private void fountain(int cx, int cz) {
        BlockState floor = furn("pool_ceramic", Blocks.PRISMARINE_BRICKS.defaultBlockState());
        for (int z = cz - 5; z <= cz + 5; z++)
            for (int x = cx - 5; x <= cx + 5; x++) {
                double d = Math.sqrt((x - cx) * (x - cx) + (z - cz) * (z - cz));
                if (d > 4.6) continue;
                if (d > 3.5) {
                    set(x, -1, z, STONE_BRICKS);
                    set(x, 0, z, SMOOTH_QUARTZ);
                } else if (d < 1) {
                    fill(x, -2, z, x, 1, z, PILLAR);
                } else {
                    set(x, -2, z, floor);
                    deco(x, -1, z, WATER);
                    deco(x, 0, z, WATER);
                }
            }
        // the ball: white at the bottom, black band with a white button on each face and red on top
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++) {
                boolean cross = dx == 0 || dz == 0;
                if (cross) set(cx + dx, 2, cz + dz, WHITE);
                set(cx + dx, 3, cz + dz, (Math.abs(dx) + Math.abs(dz) == 1) ? WHITE : BLACK);
                if (cross) set(cx + dx, 4, cz + dz, RED);
            }
        set(cx, 3, cz, BLACK);
        for (int[] c : new int[][]{{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) deco(cx + c[0], 1, cz + c[1], LANTERN);
    }

    /**
     * Formal parterre: hedge border with an opening in the middle of each side, crossing paths and four flower beds
     * (one flower each, on coarse dirt so the grass doesn't creep in), and an urn with a flowering azalea in the centre.
     */
    private void parterre(int x0, int z0, int x1, int z1, String[] flowers) {
        BlockState hedge = leaves(Blocks.AZALEA_LEAVES.defaultBlockState());
        BlockState hedge2 = leaves(Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState());
        int cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
        for (int z = z0; z <= z1; z++)
            for (int x = x0; x <= x1; x++) {
                boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
                if (edge) {
                    if (x == cx || z == cz) set(x, -1, z, PATH_EDGE); // openings
                    else set(x, 0, z, ((x + z) % 4 == 0) ? hedge2 : hedge);
                    continue;
                }
                if (x == cx || z == cz) {
                    set(x, -1, z, PATH_EDGE);
                    continue;
                }
                set(x, -1, z, Blocks.COARSE_DIRT.defaultBlockState());
                int q = (x < cx ? 0 : 1) + (z < cz ? 0 : 2);
                deco(x, 0, z, block(flowers[q]));
            }
        set(cx, 0, cz, CHISELED);
        deco(cx, 1, cz, Blocks.POTTED_FLOWERING_AZALEA.defaultBlockState());
    }

    private void pool() {
        BlockState ceramic = furn("pool_ceramic", Blocks.LIGHT_BLUE_CONCRETE.defaultBlockState());
        // terrace
        fill(28, -1, 76, 71, -1, 95, SMOOTH_QUARTZ);
        // basin: floor at y = -4, walls up to y = -2, water from y = -3 to y = -1
        fill(31, -4, 79, 68, -2, 92, ceramic);
        for (int z = 80; z <= 91; z++)
            for (int x = 32; x <= 67; x++) {
                for (int y = -3; y <= -1; y++) deco(x, y, z, WATER);
            }
        floorBall(50.0, 86.0, 5.0, -4);
        // lights in the walls
        for (int x = 34; x <= 66; x += 6) {
            set(x, -2, 79, Blocks.SEA_LANTERN.defaultBlockState());
            set(x, -2, 92, Blocks.SEA_LANTERN.defaultBlockState());
        }
        for (int z = 82; z <= 90; z += 4) {
            set(31, -2, z, Blocks.SEA_LANTERN.defaultBlockState());
            set(68, -2, z, Blocks.SEA_LANTERN.defaultBlockState());
        }
        // entry steps (submerged)
        BlockState step = stairs(QUARTZ_STAIRS, Direction.NORTH).setValue(StairBlock.WATERLOGGED, true);
        for (int x = 48; x <= 51; x++) {
            deco(x, -2, 80, step);
            deco(x, -3, 81, step);
            deco(x, -3, 80, QUARTZ);
        }
        // loungers facing the pool and Poké Ball parasols
        for (int x : new int[]{33, 36, 39, 60, 63, 66}) seat(x, 0, 77, "light_blue_armchair", QUARTZ_STAIRS, Direction.SOUTH);
        for (int x : new int[]{42, 57}) {
            fill(x, 0, 77, x, 2, 77, FENCE);
            for (int dz = -1; dz <= 1; dz++)
                for (int dx = -1; dx <= 1; dx++)
                    set(x + dx, 3, 77 + dz, ((dx + dz) & 1) == 0 ? Blocks.RED_WOOL.defaultBlockState() : Blocks.WHITE_WOOL.defaultBlockState());
        }
        for (int[] c : new int[][]{{28, 76}, {71, 76}, {28, 95}, {71, 95}}) tallPlant(c[0], 0, c[1], "mini_topiary");
        // planters along the far edge and lanterns on the long sides
        for (int x = 34; x <= 66; x += 8) plant(x, 0, 95);
        for (int z = 80; z <= 92; z += 6) {
            deco(29, 0, z, LANTERN);
            deco(70, 0, z, LANTERN);
        }
    }

    // ------------------------------------------------------------------ the house

    private static final int X0 = 20, X1 = 79, Z0 = 32, Z1 = 71;

    private void house() {
        // floors (ground floor at y = 0, first floor at y = 7) and ceiling (y = 13)
        fill(X0, 0, Z0, X1, 0, Z1, STONE_BRICKS);
        fill(X0 + 1, 7, Z0 + 1, X1 - 1, 7, Z1 - 1, DARK_PLANKS);
        floors();
        shell();
        partitions();
        facade();
        roof();
        dormers();
        chimneys();
        turrets();
        portico();
        balconies();
        cellar();
        hall();
        pokemonCenter();
        livingRoom();
        diningRoom();
        kitchen();
        collectorsRoom();
        masterBedroom();
        blueBedroom();
        greenBedroom();
        office();
        gameRoom();
        landing();
    }

    private void floors() {
        // entrance hall: smooth quartz with a black border, a diorite inner border and the medallion
        fill(41, 0, 33, 58, 0, 50, SMOOTH_QUARTZ);
        for (int x = 41; x <= 58; x++) {
            set(x, 0, 33, BLACKSTONE);
            set(x, 0, 50, BLACKSTONE);
        }
        for (int z = 33; z <= 50; z++) {
            set(41, 0, z, BLACKSTONE);
            set(58, 0, z, BLACKSTONE);
        }
        for (int x = 43; x <= 56; x++) {
            set(x, 0, 34, PATH);
            set(x, 0, 49, PATH);
        }
        floorBall(50.0, 40.0, 5.0, 0);
        // Pokémon Center: white with a red border
        fill(41, 0, 51, 58, 0, 70, WHITE);
        for (int x = 41; x <= 58; x++) set(x, 0, 70, RED);
        for (int z = 51; z <= 70; z++) {
            set(41, 0, z, RED);
            set(58, 0, z, RED);
        }
        // living room: dark oak / spruce parquet in 2x2 squares
        for (int z = 33; z <= 52; z++)
            for (int x = 21; x <= 39; x++) set(x, 0, z, (((x >> 1) + (z >> 1)) & 1) == 0 ? DARK_PLANKS : SPRUCE_PLANKS);
        // dining room: spruce with a dark oak border
        fill(21, 0, 54, 39, 0, 70, SPRUCE_PLANKS);
        for (int x = 21; x <= 39; x++) {
            set(x, 0, 54, DARK_PLANKS);
            set(x, 0, 70, DARK_PLANKS);
        }
        for (int z = 54; z <= 70; z++) {
            set(21, 0, z, DARK_PLANKS);
            set(39, 0, z, DARK_PLANKS);
        }
        // collector's gallery: deepslate tiles framed in blackstone bricks
        fill(60, 0, 33, 78, 0, 52, Blocks.DEEPSLATE_TILES.defaultBlockState());
        for (int x = 60; x <= 78; x++) {
            set(x, 0, 33, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
            set(x, 0, 52, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
        }
        BlockState kf = furn("kitchen_floor", null);
        for (int z = 54; z <= 70; z++)
            for (int x = 60; x <= 78; x++) set(x, 0, z, kf != null ? kf : ((x + z) & 1) == 0 ? SMOOTH_QUARTZ : BLACKSTONE);
        // first floor: one wood per room, a quartz landing with a red border
        fill(21, 7, 33, 39, 7, 52, Blocks.CHERRY_PLANKS.defaultBlockState()); // master suite
        fill(21, 7, 54, 39, 7, 70, Blocks.BIRCH_PLANKS.defaultBlockState()); // blue bedroom
        fill(60, 7, 33, 78, 7, 42, Blocks.JUNGLE_PLANKS.defaultBlockState()); // green bedroom
        fill(60, 7, 54, 78, 7, 70, SPRUCE_PLANKS); // game room
        fill(41, 7, 51, 58, 7, 70, SMOOTH_QUARTZ); // landing
        for (int x = 41; x <= 58; x++) set(x, 7, 70, RED);
        for (int z = 52; z <= 70; z++) {
            set(41, 7, z, RED);
            set(58, 7, z, RED);
        }
        // double-height void over the entrance hall
        fillAir(41, 7, 33, 58, 7, 50);
    }

    private void shell() {
        for (int x = X0; x <= X1; x++) {
            wallColumnHouse(x, Z0, true, x);
            wallColumnHouse(x, Z1, true, x);
        }
        for (int z = Z0 + 1; z < Z1; z++) {
            wallColumnHouse(X0, z, false, z);
            wallColumnHouse(X1, z, false, z);
        }
        // main door (double) and dining room back door
        door(49, 1, Z0, Direction.SOUTH, DoorHingeSide.LEFT);
        door(50, 1, Z0, Direction.SOUTH, DoorHingeSide.RIGHT);
        set(49, 3, Z0, GLASS);
        set(50, 3, Z0, GLASS);
        door(29, 1, Z1, Direction.NORTH, DoorHingeSide.RIGHT);
        door(30, 1, Z1, Direction.NORTH, DoorHingeSide.LEFT);
        // Poké Ball mural on the back facade (Pokémon Center)
        for (int y = 1; y <= 6; y++)
            for (int x = 46; x <= 53; x++) {
                BlockState s = ball(x + 0.5 - 50.0, -(y + 0.5 - 4.0), 3.6);
                if (s != null) set(x, y, Z1, s);
            }
    }

    /** Exterior wall column: plinth, white, black band at y = 7, white and windows. */
    private void wallColumnHouse(int x, int z, boolean longWall, int along) {
        int base = longWall ? X0 : Z0;
        boolean corner = (x == X0 || x == X1) && (z == Z0 || z == Z1);
        int m = (along - base) % 8;
        boolean pillar = corner || m == 0 || along == (longWall ? X1 : Z1);
        boolean window = !pillar && m >= 3 && m <= 5;
        set(x, 0, z, STONE_BRICKS);
        for (int y = 1; y <= 12; y++) {
            BlockState s = y == 7 ? BLACK : pillar ? PILLAR : QUARTZ;
            set(x, y, z, s);
        }
        if (!window) return;
        boolean front = z == Z0 && longWall;
        boolean lower = !(front && x >= 47 && x <= 52) && !(!longWall && z == 53);
        boolean upper = !(front && x >= 42 && x <= 57) && !(!longWall && z == 53);
        if (lower) for (int y = 2; y <= 4; y++) set(x, y, z, GLASS);
        if (upper) for (int y = 9; y <= 11; y++) set(x, y, z, GLASS);
    }

    /**
     * Facade depth: pilasters standing one block out of every wall pillar, a plinth ledge, a black string course at the
     * floor band, a quartz cornice under the eaves and sills / lintels on every window. Skips the portico tower, the
     * back mural and the corners (turrets).
     */
    private void facade() {
        for (int x = X0 + 2; x <= X1 - 2; x++) {
            if (x < 42 || x > 57) facadeCell(x, Z0 - 1, x - X0, Direction.SOUTH, true);
            if (x < 45 || x > 54) facadeCell(x, Z1 + 1, x - X0, Direction.NORTH, true);
        }
        for (int z = Z0 + 2; z <= Z1 - 2; z++) {
            facadeCell(X0 - 1, z, z - Z0, Direction.EAST, z != 53);
            facadeCell(X1 + 1, z, z - Z0, Direction.WEST, z != 53);
        }
    }

    private void facadeCell(int ox, int oz, int along, Direction inward, boolean windows) {
        int m = along % 8;
        if (m == 0) { // pilaster
            set(ox, 0, oz, STONE_BRICKS);
            fill(ox, 1, oz, ox, 11, oz, PILLAR);
            set(ox, 12, oz, CHISELED);
            return;
        }
        set(ox, 0, oz, slab(QUARTZ_SLAB, SlabType.BOTTOM));
        set(ox, 7, oz, topStairs(Blocks.POLISHED_BLACKSTONE_STAIRS.defaultBlockState(), inward));
        set(ox, 12, oz, topStairs(QUARTZ_STAIRS, inward));
        if (windows && m >= 3 && m <= 5) {
            set(ox, 1, oz, slab(QUARTZ_SLAB, SlabType.TOP));
            set(ox, 5, oz, topStairs(QUARTZ_STAIRS, inward));
            set(ox, 8, oz, slab(QUARTZ_SLAB, SlabType.TOP));
        }
    }

    private void partitions() {
        for (int y = 1; y <= 12; y++) {
            for (int z = 33; z <= 70; z++) {
                set(40, y, z, QUARTZ);
                set(59, y, z, QUARTZ);
            }
            for (int x = 21; x <= 39; x++) set(x, y, 53, QUARTZ);
            for (int x = 60; x <= 78; x++) set(x, y, 53, QUARTZ);
        }
        // first floor, east: the green bedroom (north) and the office (south)
        for (int y = 8; y <= 12; y++) for (int x = 60; x <= 78; x++) set(x, y, 43, QUARTZ);
        fillAir(69, 8, 43, 70, 10, 43);
        // doorways 2 wide and 3 tall (ground and first floor)
        fillAir(40, 1, 42, 40, 3, 43);
        fillAir(59, 1, 42, 59, 3, 43);
        fillAir(29, 1, 53, 30, 3, 53);
        fillAir(69, 1, 53, 70, 3, 53);
        fillAir(40, 1, 61, 40, 3, 62);
        fillAir(59, 1, 61, 59, 3, 62);
        fillAir(40, 8, 51, 40, 10, 52);
        fillAir(59, 8, 51, 59, 10, 52);
        fillAir(40, 8, 61, 40, 10, 62);
        fillAir(59, 8, 61, 59, 10, 62);
        // Pokémon Center pillars under the landing
        fill(41, 1, 51, 41, 6, 51, PILLAR);
        fill(58, 1, 51, 58, 6, 51, PILLAR);
    }

    private void roof() {
        // quartz interior ceiling and stepped red roof (rings of stairs going inward)
        fill(X0, 13, Z0, X1, 13, Z1, SMOOTH_QUARTZ);
        for (int k = 0; k <= 6; k++) {
            int x0 = X0 - 1 + k, x1 = X1 + 1 - k, z0 = Z0 - 1 + k, z1 = Z1 + 1 - k, y = 13 + k;
            if (k >= 1) fill(x0 + 1, y, z0 + 1, x1 - 1, y, z1 - 1, ROOF);
            for (int x = x0; x <= x1; x++) {
                set(x, y, z0, stairs(ROOF_STAIRS, Direction.SOUTH));
                set(x, y, z1, stairs(ROOF_STAIRS, Direction.NORTH));
            }
            for (int z = z0 + 1; z < z1; z++) {
                set(x0, y, z, stairs(ROOF_STAIRS, Direction.EAST));
                set(x1, y, z, stairs(ROOF_STAIRS, Direction.WEST));
            }
        }
        fill(X0 + 6, 20, Z0 + 6, X1 - 6, 20, Z1 - 6, slab(Blocks.RED_NETHER_BRICK_SLAB.defaultBlockState(), SlabType.BOTTOM));
        // gold cresting along the ridge
        for (int x = X0 + 8; x <= X1 - 8; x += 6) set(x, 20, (Z0 + Z1) / 2, Blocks.GOLD_BLOCK.defaultBlockState());
    }

    /** Small gabled dormers on the front and back slopes, with a warm light behind the glass. */
    private void dormers() {
        for (int a : new int[]{24, 32, 64, 72}) {
            dormer(a, Z0 + 1, Direction.SOUTH);
            dormer(a, Z1 - 1, Direction.NORTH);
        }
    }

    /** Dormer 3 wide from x = a, its face at z = faceZ, the roof body going toward inward. */
    private void dormer(int a, int faceZ, Direction inward) {
        int s = inward.getStepZ();
        for (int y = 14; y <= 16; y++) {
            set(a, y, faceZ, PILLAR);
            set(a + 2, y, faceZ, PILLAR);
            set(a + 1, y, faceZ, y == 15 ? GLASS : QUARTZ);
            for (int k = 1; k <= 3; k++) fill(a, y, faceZ + s * k, a + 2, y, faceZ + s * k, QUARTZ);
        }
        set(a + 1, 15, faceZ + s, Blocks.GLOWSTONE.defaultBlockState());
        for (int k = 0; k <= 3; k++) {
            int z = faceZ + s * k;
            set(a, 17, z, stairs(ROOF_STAIRS, Direction.EAST));
            set(a + 2, 17, z, stairs(ROOF_STAIRS, Direction.WEST));
            set(a + 1, 17, z, ROOF);
            set(a + 1, 18, z, slab(Blocks.RED_NETHER_BRICK_SLAB.defaultBlockState(), SlabType.BOTTOM));
        }
    }

    /** Two brick chimneys with a lit campfire on top (smoke rising over the roof). */
    private void chimneys() {
        BlockState fire = Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true);
        BlockState cap = slab(Blocks.STONE_BRICK_SLAB.defaultBlockState(), SlabType.BOTTOM);
        for (int[] c : new int[][]{{29, 46}, {69, 57}}) {
            fill(c[0], 14, c[1], c[0] + 1, 23, c[1] + 1, BRICKS);
            set(c[0] + 1, 24, c[1], cap);
            set(c[0], 24, c[1] + 1, cap);
            set(c[0] + 1, 24, c[1] + 1, cap);
            deco(c[0], 24, c[1], fire);
        }
    }

    /** Corner turrets: 3x3 quartz brick towers with pillar edges, a black band and a red spire with a gold finial. */
    private void turrets() {
        for (int[] c : new int[][]{{X0, Z0}, {X1, Z0}, {X0, Z1}, {X1, Z1}}) {
            int cx = c[0], cz = c[1];
            for (int y = 0; y <= 15; y++)
                for (int dz = -1; dz <= 1; dz++)
                    for (int dx = -1; dx <= 1; dx++) {
                        boolean edge = dx != 0 && dz != 0;
                        BlockState s = y == 7 ? BLACK : y == 15 ? CHISELED : edge ? PILLAR : QUARTZ_BRICKS;
                        set(cx + dx, y, cz + dz, s);
                    }
            set(cx, 16, cz - 1, stairs(ROOF_STAIRS, Direction.SOUTH));
            set(cx, 16, cz + 1, stairs(ROOF_STAIRS, Direction.NORTH));
            set(cx - 1, 16, cz, stairs(ROOF_STAIRS, Direction.EAST));
            set(cx + 1, 16, cz, stairs(ROOF_STAIRS, Direction.WEST));
            for (int[] k : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}})
                set(cx + k[0], 16, cz + k[1], slab(Blocks.RED_NETHER_BRICK_SLAB.defaultBlockState(), SlabType.BOTTOM));
            set(cx, 16, cz, ROOF);
            set(cx, 17, cz, ROOF);
            set(cx, 18, cz, Blocks.GOLD_BLOCK.defaultBlockState());
            deco(cx, 19, cz, Blocks.END_ROD.defaultBlockState());
        }
    }

    private void portico() {
        // open portico in front of the door and tower with the Poké Ball emblem
        fill(43, 0, 26, 56, 0, 31, QUARTZ_BRICKS);
        for (int x = 45; x <= 54; x++) set(x, 0, 25, stairs(QUARTZ_STAIRS, Direction.SOUTH));
        for (int[] c : new int[][]{{43, 26}, {46, 26}, {53, 26}, {56, 26}, {43, 31}, {56, 31}})
            fill(c[0], 1, c[1], c[0], 6, c[1], PILLAR);
        fill(43, 7, 26, 56, 21, 31, QUARTZ);
        fill(43, 7, 26, 56, 7, 31, BLACK); // the black band also wraps around the tower
        for (int x = 43; x <= 56; x++) {
            set(x, 21, 26, CHISELED);
            set(x, 21, 31, CHISELED);
        }
        for (int y = 9; y <= 20; y++)
            for (int x = 44; x <= 55; x++) {
                BlockState s = ball(x + 0.5 - 50.0, -(y + 0.5 - 15.0), 6.0);
                if (s != null) set(x, y, 26, s);
            }
        // tower's small roof
        for (int j = 0; j <= 3; j++) {
            int x0 = 42 + j, x1 = 57 - j, z0 = 25 + j, z1 = 32 - j, y = 22 + j;
            if (z1 - z0 >= 2) fill(x0 + 1, y, z0 + 1, x1 - 1, y, z1 - 1, ROOF);
            for (int x = x0; x <= x1; x++) {
                set(x, y, z0, stairs(ROOF_STAIRS, Direction.SOUTH));
                set(x, y, z1, stairs(ROOF_STAIRS, Direction.NORTH));
            }
            for (int z = z0 + 1; z < z1; z++) {
                set(x0, y, z, stairs(ROOF_STAIRS, Direction.EAST));
                set(x1, y, z, stairs(ROOF_STAIRS, Direction.WEST));
            }
        }
        set(49, 26, 28, Blocks.GOLD_BLOCK.defaultBlockState());
        set(50, 26, 28, Blocks.GOLD_BLOCK.defaultBlockState());
        set(49, 26, 29, Blocks.GOLD_BLOCK.defaultBlockState());
        set(50, 26, 29, Blocks.GOLD_BLOCK.defaultBlockState());
        for (int x : new int[]{45, 50, 54}) deco(x, 6, 28, HANGING);
        // planters between the columns
        for (int x : new int[]{44, 55}) tallPlant(x, 1, 29, "mini_topiary");
    }

    /** Front balconies of the master suite (x = 32) and the green bedroom (x = 64): a door, a quartz deck and a railing. */
    private void balconies() {
        for (int bx : new int[]{32, 64}) {
            fill(bx - 2, 7, 29, bx + 2, 7, 31, SMOOTH_QUARTZ);
            fillAir(bx - 1, 8, 30, bx + 1, 10, 31);
            for (int x = bx - 2; x <= bx + 2; x++) set(x, 8, 29, FENCE);
            for (int z = 30; z <= 31; z++) {
                set(bx - 2, 8, z, FENCE);
                set(bx + 2, 8, z, FENCE);
            }
            set(bx - 2, 6, 31, topStairs(QUARTZ_STAIRS, Direction.SOUTH));
            set(bx + 2, 6, 31, topStairs(QUARTZ_STAIRS, Direction.SOUTH));
            door(bx, 8, Z0, Direction.SOUTH, DoorHingeSide.LEFT);
            deco(bx - 2, 9, 29, LANTERN);
            deco(bx + 2, 9, 29, LANTERN);
            plant(bx + 1, 8, 30);
        }
    }

    /**
     * Storage cellar under the kitchen (x 60-78, z 54-70, walk y -4..-1), reached by stairs from the kitchen's
     * north-west corner: barrels, chests with the welcome loot, shelves and a small workshop.
     */
    private void cellar() {
        fill(59, -6, 53, 79, -1, 71, STONE_BRICKS);
        fillAir(60, -4, 54, 78, -1, 70);
        // stone floor pattern
        for (int z = 54; z <= 70; z++)
            for (int x = 60; x <= 78; x++) if (((x + z) & 3) == 0) set(x, -5, z, Blocks.POLISHED_ANDESITE.defaultBlockState());
        // stairs going down northward from the kitchen floor (y = 0) to the cellar floor (walk y = -4)
        fillAir(61, 0, 54, 62, 0, 57);
        BlockState st = stairs(Blocks.STONE_BRICK_STAIRS.defaultBlockState(), Direction.SOUTH);
        for (int k = 0; k <= 4; k++) {
            int z = 58 - k, y = -k;
            for (int x = 61; x <= 62; x++) {
                set(x, y, z, st);
                if (y - 1 >= -4) fill(x, -4, z, x, y - 1, z, STONE_BRICKS);
            }
        }
        // barrels as wine racks along the north wall (two rows), two of them with loot
        for (int x = 64; x <= 71; x++)
            for (int y = -4; y <= -3; y++) barrel(x, y, 54, Direction.SOUTH, (x == 65 && y == -4) || (x == 70 && y == -4) ? "storage" : null);
        // double chests along the east wall
        for (int z : new int[]{58, 62, 66}) doubleChest(78, -4, z, Direction.WEST, "storage");
        // shelves along the south wall, workshop in the middle
        for (int x = 63; x <= 70; x++)
            for (int y = -4; y <= -3; y++) deco(x, y, 70, face(Blocks.CHISELED_BOOKSHELF.defaultBlockState(), Direction.NORTH));
        deco(67, -4, 62, Blocks.CRAFTING_TABLE.defaultBlockState());
        deco(69, -4, 62, Blocks.SMITHING_TABLE.defaultBlockState());
        deco(71, -4, 62, face(Blocks.LOOM.defaultBlockState(), Direction.SOUTH));
        barrel(60, -4, 64, Direction.UP, null);
        barrel(60, -4, 65, Direction.UP, null);
        barrel(60, -3, 64, Direction.UP, null);
        hangGrid(60, 54, 78, 70, -1, 5, "lamp_edison_bulb");
    }

    private void hall() {
        // 6-wide staircase going up southward to the landing (the last step, at y = 7, is already the landing)
        BlockState st = stairs(Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.SOUTH);
        for (int k = 0; k <= 6; k++) {
            int z = 45 + k, y = 1 + k;
            for (int x = 47; x <= 52; x++) {
                if (k > 0) fill(x, 1, z, x, y - 1, z, DARK_PLANKS);
                set(x, y, z, st);
            }
            fill(46, 1, z, 46, y, z, QUARTZ);
            fill(53, 1, z, 53, y, z, QUARTZ);
            set(46, y + 1, z, FENCE);
            set(53, y + 1, z, FENCE);
        }
        // gold statues flanking the entrance, facing the middle of the hall
        statue(44, 1, 36, StatueTier.GOLD, Direction.EAST);
        statue(55, 1, 36, StatueTier.GOLD, Direction.WEST);
        // chandeliers under the high ceiling and sconces on both levels
        ceilingLamp(45, 12, 39, "lamp_crystal_chandelier");
        ceilingLamp(54, 12, 39, "lamp_crystal_chandelier");
        ceilingLamp(49, 12, 41, "lamp_master_ball_chandelier");
        for (int z : new int[]{36, 47}) {
            sconce(41, 4, z, Direction.EAST);
            sconce(58, 4, z, Direction.WEST);
        }
        for (int z : new int[]{38, 46}) {
            sconce(41, 10, z, Direction.EAST);
            sconce(58, 10, z, Direction.WEST);
        }
        // red carpet from the door to the medallion
        for (int x = 49; x <= 50; x++)
            for (int z = 33; z <= 34; z++) deco(x, 1, z, block("red_carpet"));
        // sitting areas on the sides with a small table, floor lamps, plants and plushies
        for (int z = 44; z <= 46; z++) {
            seat(42, 1, z, "red_sofa", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.EAST);
            seat(57, 1, z, "red_sofa", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.WEST);
        }
        table(44, 45, 44, 45, 1, "white_table");
        table(55, 45, 55, 45, 1, "white_table");
        torchiere(41, 1, 40);
        torchiere(58, 1, 40);
        torchiere(41, 1, 48);
        torchiere(58, 1, 48);
        plant(41, 1, 33);
        plant(58, 1, 33);
        plant(41, 1, 50);
        plant(58, 1, 50);
        deco(42, 1, 47, doll("eevee"));
        deco(57, 1, 47, doll("pikachu") != null ? doll("pikachu") : doll("mimikyu"));
    }

    private void pokemonCenter() {
        // red counter with the healing machine and the PC
        fill(45, 1, 65, 54, 1, 65, RED);
        BlockState heal = face(cob("healing_machine", Blocks.BREWING_STAND.defaultBlockState()), Direction.NORTH);
        deco(49, 1, 65, heal);
        BlockState pc = cob("pc", null);
        if (pc != null) deco2(51, 1, 65, face(pc, Direction.NORTH), "part", "bottom", "top");
        else deco(51, 1, 65, face(Blocks.LECTERN.defaultBlockState(), Direction.NORTH));
        seat(47, 1, 67, "pink_stool", QUARTZ_STAIRS, Direction.NORTH);
        // waiting room
        for (int x = 43; x <= 46; x++) seat(x, 1, 57, "red_sofa", QUARTZ_STAIRS, Direction.SOUTH);
        for (int x = 53; x <= 56; x++) seat(x, 1, 57, "red_sofa", QUARTZ_STAIRS, Direction.SOUTH);
        table(44, 59, 45, 59, 1, "white_table");
        table(54, 59, 55, 59, 1, "white_table");
        plant(42, 1, 69);
        plant(57, 1, 69);
        plant(42, 1, 53);
        plant(57, 1, 53);
        deco(56, 1, 67, doll("happiny"));
        // card posters on the back wall
        for (int x : new int[]{43, 56}) deco(x, 3, 70, face(TcgBlocks.POSTER.defaultBlockState(), Direction.NORTH));
        hangGrid(41, 51, 58, 70, 6, 6, "lamp_poke_ball_pendant");
    }

    private void livingRoom() {
        // fireplace in the middle of the west wall: brick surround, campfire behind iron bars, candles on the mantel
        for (int y = 1; y <= 3; y++) {
            set(21, y, 41, BRICKS);
            set(21, y, 45, BRICKS);
            set(21, y, 42, BRICKS);
            set(21, y, 44, BRICKS);
        }
        set(21, 2, 43, Blocks.AIR.defaultBlockState());
        set(21, 3, 43, BRICKS);
        fill(21, 4, 41, 21, 4, 45, DARK_PLANKS);
        fill(21, 5, 43, 21, 6, 43, BRICKS);
        deco(21, 1, 43, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true));
        deco(22, 1, 43, Blocks.IRON_BARS.defaultBlockState());
        BlockState candles = Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 3).setValue(BlockStateProperties.LIT, true);
        deco(21, 5, 41, candles);
        deco(21, 5, 45, candles);
        deco(21, 5, 42, doll("snorlax"));
        // bookshelves on both sides of the fireplace
        for (int z = 34; z <= 39; z++) fill(21, 1, z, 21, 3, z, Blocks.BOOKSHELF.defaultBlockState());
        for (int z = 47; z <= 51; z++) fill(21, 1, z, 21, 3, z, Blocks.BOOKSHELF.defaultBlockState());
        // sofa facing the fire, two armchairs and a coffee table on a rug
        for (int z = 41; z <= 45; z++) seat(27, 1, z, "red_sofa", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.WEST);
        seat(24, 1, 40, "red_armchair", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.SOUTH);
        seat(24, 1, 46, "red_armchair", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.NORTH);
        table(25, 42, 25, 44, 1, "dark_oak_table");
        // TV corner on the south wall
        tv(32, 1, 52, Direction.NORTH);
        for (int x = 31; x <= 34; x++) seat(x, 1, 48, "red_sofa", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.SOUTH);
        lamp(35, 1, 52, "red");
        lamp(35, 1, 48, "brown");
        // card frames on the east wall
        for (int z : new int[]{37, 48}) deco(39, 2, z, face(TcgBlocks.HOME_FRAME.defaultBlockState(), Direction.WEST), true);
        carpet(23, 38, 29, 48, 1, "red", "white");
        plant(39, 1, 33);
        plant(21, 1, 52);
        plant(39, 1, 51);
        deco(22, 1, 40, doll("eevee"));
        deco(36, 1, 38, doll("munchlax"));
        ceilingLamp(26, 6, 43, "lamp_brass_chandelier");
        sconce(39, 4, 40, Direction.WEST);
        sconce(39, 4, 46, Direction.WEST);
        hangGrid(21, 33, 39, 52, 6, 6, "lamp_brass_bell");
    }

    private void diningRoom() {
        table(26, 61, 34, 62, 1, "dark_oak_table");
        for (int x = 26; x <= 34; x += 2) {
            seat(x, 1, 60, "dark_oak_chair", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.SOUTH);
            seat(x, 1, 63, "dark_oak_chair", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.NORTH);
        }
        seat(25, 1, 61, "dark_oak_chair", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.EAST);
        seat(35, 1, 62, "dark_oak_chair", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.WEST);
        // sideboards along the west wall with plants on top
        for (int z = 56; z <= 68; z += 2) piece(21, 1, z, "dark_oak_cabinet", Blocks.CHISELED_BOOKSHELF.defaultBlockState(), Direction.EAST);
        carpet(24, 59, 36, 64, 1, "brown", "red");
        tallPlant(38, 1, 55, "bonsai_plant");
        tallPlant(38, 1, 69, "bonsai_plant");
        tallPlant(22, 1, 69, "bonsai_plant");
        deco(37, 1, 66, doll("bulbasaur"));
        ceilingLamp(28, 6, 61, "lamp_brass_chandelier");
        ceilingLamp(33, 6, 62, "lamp_brass_chandelier");
        sconce(21, 4, 57, Direction.EAST);
        sconce(21, 4, 67, Direction.EAST);
        hangGrid(21, 54, 39, 70, 6, 6, "lamp_crystal_drop");
    }

    private void kitchen() {
        // railing around the cellar stairs
        for (int z = 54; z <= 57; z++) {
            set(60, 1, z, FENCE);
            set(63, 1, z, FENCE);
        }
        BlockState cab = furn("white_cabinetry", SMOOTH_QUARTZ);
        for (int x = 63; x <= 76; x++) deco(x, 1, 70, face(cab, Direction.NORTH));
        piece(68, 1, 70, "white_sink", Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3), Direction.NORTH);
        piece(71, 1, 70, "white_stove", Blocks.SMOKER.defaultBlockState(), Direction.NORTH);
        piece(72, 1, 70, "white_stove", Blocks.SMOKER.defaultBlockState(), Direction.NORTH);
        piece(61, 1, 70, "light_fridge", Blocks.IRON_BLOCK.defaultBlockState(), Direction.NORTH);
        piece(60, 1, 70, "light_freezer", Blocks.IRON_BLOCK.defaultBlockState(), Direction.NORTH);
        for (int x = 63; x <= 67; x++) upperCabinet(x, 3, 70, Direction.NORTH);
        for (int x = 73; x <= 76; x++) upperCabinet(x, 3, 70, Direction.NORTH);
        for (int z = 56; z <= 66; z++) deco(78, 1, z, face(cab, Direction.WEST));
        // pantry chest by the east counter
        doubleChest(78, 1, 68, Direction.WEST, "kitchen");
        // island with stools
        for (int x = 66; x <= 71; x++) {
            deco(x, 1, 64, face(cab, Direction.NORTH));
            seat(x, 1, 63, "white_stool", QUARTZ_STAIRS, Direction.SOUTH);
        }
        // breakfast table
        table(65, 58, 66, 58, 1, "white_table");
        seat(64, 1, 58, "white_chair", Blocks.BIRCH_STAIRS.defaultBlockState(), Direction.EAST);
        seat(67, 1, 58, "white_chair", Blocks.BIRCH_STAIRS.defaultBlockState(), Direction.WEST);
        barrel(76, 1, 54, Direction.UP, null);
        barrel(77, 1, 54, Direction.UP, null);
        deco(62, 1, 69, doll("snorlax"));
        plant(64, 1, 54);
        hangGrid(60, 54, 78, 70, 6, 6, "lamp_frosted_cube");
    }

    /**
     * The collector's gallery: five statues (bronze to diamond) with room around each, home pedestals and showcases
     * along the walls, a red runner from the hall door and a spotlight above every statue.
     */
    private void collectorsRoom() {
        statue(64, 1, 37, StatueTier.BRONZE, Direction.SOUTH);
        statue(64, 1, 48, StatueTier.SILVER, Direction.NORTH);
        statue(73, 1, 37, StatueTier.GOLD, Direction.SOUTH);
        statue(73, 1, 48, StatueTier.EMERALD, Direction.NORTH);
        statue(76, 1, 42, StatueTier.DIAMOND, Direction.WEST);
        for (int x = 60; x <= 73; x++) for (int z = 42; z <= 43; z++) deco(x, 1, z, block("red_carpet"));
        for (int z : new int[]{35, 38, 47, 50}) display(61, 1, z, TcgBlocks.HOME_PEDESTAL, Direction.EAST);
        for (int x : new int[]{62, 64, 66, 68, 70, 72, 74, 76}) display(x, 1, 33, TcgBlocks.HOME_SHOWCASE, Direction.SOUTH);
        for (int x : new int[]{62, 64, 66, 73, 75, 77}) display(x, 1, 52, TcgBlocks.HOME_SHOWCASE, Direction.NORTH);
        doubleChest(78, 1, 47, Direction.WEST, "collector");
        for (StatueSpec s : statues) if (s.y() == 1 && s.x() >= 60) ceilingLamp(s.x(), 6, s.z(), "light_track_spotlight");
        hangGrid(60, 33, 78, 52, 6, 6, "lamp_great_ball_pendant");
    }

    private void masterBedroom() {
        int y = 8;
        bed(26, y, 34, Direction.NORTH, Blocks.RED_BED.defaultBlockState());
        bed(27, y, 34, Direction.NORTH, Blocks.WHITE_BED.defaultBlockState());
        piece(25, y, 33, "dark_oak_nightstand", Blocks.SPRUCE_PLANKS.defaultBlockState(), Direction.SOUTH);
        piece(28, y, 33, "dark_oak_nightstand", Blocks.SPRUCE_PLANKS.defaultBlockState(), Direction.SOUTH);
        deskLamp(25, y + 1, 33, Direction.SOUTH);
        deskLamp(28, y + 1, 33, Direction.SOUTH);
        doubleChest(27, y, 35, Direction.SOUTH, "bedroom"); // at the foot of the bed
        carpet(24, 36, 30, 40, y, "white", "red");
        for (int z = 44; z <= 47; z++) {
            piece(21, y, z, "dark_oak_cabinet", Blocks.CHISELED_BOOKSHELF.defaultBlockState(), Direction.EAST);
            piece(21, y + 1, z, "dark_oak_cabinet", null, Direction.EAST);
        }
        piece(38, y, 45, "poke_ball_desk", slab(Blocks.DARK_OAK_SLAB.defaultBlockState(), SlabType.TOP), Direction.WEST);
        seat(37, y, 45, "poke_ball_chair", QUARTZ_STAIRS, Direction.EAST);
        deskLamp(38, y + 1, 44, Direction.WEST);
        piece(38, y, 44, "poke_ball_desk", slab(Blocks.DARK_OAK_SLAB.defaultBlockState(), SlabType.TOP), Direction.WEST);
        tv(30, y, 52, Direction.NORTH);
        for (int x = 29; x <= 31; x++) seat(x, y, 48, "red_sofa", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.SOUTH);
        deco(24, y, 33, doll("eevee"));
        deco(29, y, 33, doll("mimikyu"));
        plant(39, y, 33);
        plant(21, y, 52);
        torchiere(34, y, 52);
        ceilingLamp(27, 12, 38, "lamp_halo_ring");
        hangGrid(21, 33, 39, 52, 12, 6, "lamp_opal_orb");
    }

    private void blueBedroom() {
        int y = 8;
        bed(25, y, 69, Direction.SOUTH, Blocks.BLUE_BED.defaultBlockState());
        bed(33, y, 69, Direction.SOUTH, Blocks.LIGHT_BLUE_BED.defaultBlockState());
        chest(25, y, 68, Direction.NORTH, "bedroom");
        chest(33, y, 68, Direction.NORTH, "bedroom");
        piece(29, y, 70, "blue_drawer", Blocks.SPRUCE_PLANKS.defaultBlockState(), Direction.NORTH);
        deskLamp(29, y + 1, 70, Direction.NORTH);
        piece(21, y, 58, "blue_drawer", Blocks.CHISELED_BOOKSHELF.defaultBlockState(), Direction.EAST);
        piece(21, y, 60, "blue_drawer", Blocks.CHISELED_BOOKSHELF.defaultBlockState(), Direction.EAST);
        carpet(24, 62, 34, 65, y, "light_blue", "blue");
        table(37, 57, 37, 57, y, "blue_table");
        seat(36, y, 57, "blue_chair", Blocks.SPRUCE_STAIRS.defaultBlockState(), Direction.EAST);
        deco(22, y, 70, doll("squirtle"));
        deco(37, y, 70, doll("wartortle"));
        deco(38, y, 55, doll("blastoise"));
        deco(22, y, 55, doll("wooper"));
        hangGrid(21, 54, 39, 70, 12, 6, "lamp_water_drop");
    }

    private void greenBedroom() {
        int y = 8;
        bed(72, y, 34, Direction.NORTH, Blocks.GREEN_BED.defaultBlockState());
        bed(73, y, 34, Direction.NORTH, Blocks.LIME_BED.defaultBlockState());
        piece(71, y, 33, "dark_oak_nightstand", Blocks.SPRUCE_PLANKS.defaultBlockState(), Direction.SOUTH);
        piece(74, y, 33, "dark_oak_nightstand", Blocks.SPRUCE_PLANKS.defaultBlockState(), Direction.SOUTH);
        deskLamp(71, y + 1, 33, Direction.SOUTH);
        deskLamp(74, y + 1, 33, Direction.SOUTH);
        doubleChest(73, y, 35, Direction.SOUTH, "bedroom");
        carpet(66, 35, 70, 40, y, "lime", "green");
        table(62, 38, 62, 38, y, "green_table");
        seat(61, y, 38, "green_armchair", Blocks.JUNGLE_STAIRS.defaultBlockState(), Direction.EAST);
        seat(63, y, 38, "green_armchair", Blocks.JUNGLE_STAIRS.defaultBlockState(), Direction.WEST);
        piece(78, y, 36, "green_drawer", Blocks.CHISELED_BOOKSHELF.defaultBlockState(), Direction.WEST);
        piece(78, y, 38, "green_drawer", Blocks.CHISELED_BOOKSHELF.defaultBlockState(), Direction.WEST);
        deco(70, y, 33, doll("bulbasaur"));
        deco(75, y, 33, doll("ivysaur"));
        deco(77, y, 41, doll("venusaur"));
        deco(60, y, 34, doll("rowlet"));
        tallPlant(60, y, 41, "bonsai_plant");
        hangGrid(60, 33, 78, 42, 12, 5, "lamp_grass_bud");
    }

    /** The owner's office: desk with a lamp, bookcases, filing barrels, chests and card frames. */
    private void office() {
        int y = 8;
        for (int z = 44; z <= 52; z++) fill(78, y, z, 78, y + 2, z, Blocks.BOOKSHELF.defaultBlockState());
        for (int z = 47; z <= 49; z++)
            piece(75, y, z, z == 48 ? "poke_ball_desk" : "dark_oak_desk", slab(Blocks.DARK_OAK_SLAB.defaultBlockState(), SlabType.TOP), Direction.WEST);
        seat(76, y, 48, "poke_ball_chair", QUARTZ_STAIRS, Direction.WEST);
        deskLamp(75, y + 1, 47, Direction.WEST);
        seat(73, y, 47, "brown_armchair", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.EAST);
        seat(73, y, 49, "brown_armchair", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.EAST);
        for (int x = 61; x <= 66; x++) barrel(x, y, 44, Direction.SOUTH, x == 62 ? "office" : null);
        chest(67, y, 44, Direction.SOUTH, "office");
        doubleChest(62, y, 52, Direction.NORTH, "office");
        for (int x : new int[]{66, 68, 70}) deco(x, y + 1, 52, face(TcgBlocks.HOME_FRAME.defaultBlockState(), Direction.NORTH), true);
        deco(64, y, 48, face(Blocks.LECTERN.defaultBlockState(), Direction.EAST));
        carpet(68, 45, 74, 51, y, "gray", "black");
        plant(77, y, 44);
        plant(60, y, 44);
        hangGrid(60, 44, 78, 52, 12, 5, "lamp_scandi_cone");
    }

    private void gameRoom() {
        int y = 8;
        for (int z = 55; z <= 69; z++) fill(78, y, z, 78, y + 2, z, Blocks.BOOKSHELF.defaultBlockState());
        // card play tables with chairs
        for (int x : new int[]{70, 74}) {
            deco(x, y, 57, face(TcgBlocks.PLAY_TABLE.defaultBlockState(), Direction.SOUTH));
            seat(x, y, 56, "orange_chair", Blocks.ACACIA_STAIRS.defaultBlockState(), Direction.SOUTH);
            seat(x, y, 58, "orange_chair", Blocks.ACACIA_STAIRS.defaultBlockState(), Direction.NORTH);
        }
        // billiards table: planks with green cloth
        fill(66, y, 63, 70, y, 65, DARK_PLANKS);
        for (int x = 66; x <= 70; x++) for (int z = 63; z <= 65; z++) deco(x, y + 1, z, block("green_carpet"));
        // TV corner
        tv(63, y, 54, Direction.SOUTH);
        for (int x = 61; x <= 65; x++) seat(x, y, 58, "orange_sofa", Blocks.ACACIA_STAIRS.defaultBlockState(), Direction.NORTH);
        lamp(60, y, 58, "orange");
        lamp(66, y, 58, "orange");
        deco(60, y, 69, Blocks.JUKEBOX.defaultBlockState());
        for (int z : new int[]{56, 66}) deco(60, y + 1, z, face(TcgBlocks.POSTER.defaultBlockState(), Direction.EAST));
        for (int x : new int[]{64, 68, 72}) deco(x, y + 1, 70, face(TcgBlocks.POSTER.defaultBlockState(), Direction.NORTH));
        deco(61, y, 55, doll("charmander"));
        deco(77, y, 70, doll("gengar"));
        deco(60, y, 66, doll("gastly"));
        hangGrid(60, 54, 78, 70, 12, 6, "lamp_neon_ring");
    }

    private void landing() {
        int y = 8;
        for (int x = 42; x <= 46; x++) set(x, y, 51, FENCE);
        for (int x = 53; x <= 57; x++) set(x, y, 51, FENCE);
        statue(42, y, 56, StatueTier.SILVER, Direction.EAST);
        statue(57, y, 56, StatueTier.SILVER, Direction.WEST);
        statue(42, y, 68, StatueTier.BRONZE, Direction.EAST);
        statue(57, y, 68, StatueTier.BRONZE, Direction.WEST);
        carpet(45, 58, 54, 66, y, "red", "white");
        for (int x = 46; x <= 53; x++) seat(x, y, 67, "red_sofa", Blocks.DARK_OAK_STAIRS.defaultBlockState(), Direction.NORTH);
        seat(44, y, 62, "white_armchair", QUARTZ_STAIRS, Direction.EAST);
        seat(55, y, 62, "white_armchair", QUARTZ_STAIRS, Direction.WEST);
        table(48, 61, 51, 62, y, "white_table");
        tv(49, y, 56, Direction.SOUTH);
        tv(50, y, 56, Direction.SOUTH);
        torchiere(45, y, 68);
        torchiere(54, y, 68);
        deco(47, y, 70, doll("snorlax"));
        deco(52, y, 70, doll("lapras") != null ? doll("lapras") : doll("kyogre"));
        ceilingLamp(49, 12, 63, "lamp_booster_chandelier");
        hangGrid(41, 51, 58, 70, 12, 6, "lamp_electric_bulb");
    }

    // ------------------------------------------------------------------ garden buildings

    /** Garden shed (x 2-8, z 28-34): spruce walls, log corners, gable roof, tools, barrels and a chest. */
    private void shed() {
        BlockState planks = SPRUCE_PLANKS, log = Blocks.SPRUCE_LOG.defaultBlockState();
        fill(3, -1, 29, 7, -1, 33, planks);
        for (int y = 0; y <= 3; y++) {
            for (int x = 2; x <= 8; x++) {
                set(x, y, 28, planks);
                set(x, y, 34, planks);
            }
            for (int z = 29; z <= 33; z++) {
                set(2, y, z, planks);
                set(8, y, z, planks);
            }
            for (int[] c : new int[][]{{2, 28}, {8, 28}, {2, 34}, {8, 34}}) set(c[0], y, c[1], log);
        }
        for (int y = 1; y <= 2; y++) {
            set(5, y, 28, GLASS);
            set(5, y, 34, GLASS);
        }
        fill(3, 4, 29, 7, 4, 33, planks); // loft floor (ceiling of the shed)
        BlockState st = Blocks.SPRUCE_STAIRS.defaultBlockState();
        for (int j = 0; j <= 3; j++) {
            int y = 4 + j;
            for (int x = 1; x <= 9; x++) {
                set(x, y, 27 + j, stairs(st, Direction.SOUTH));
                set(x, y, 35 - j, stairs(st, Direction.NORTH));
            }
            for (int z = 28 + j; z <= 34 - j; z++) {
                set(2, y, z, planks);
                set(8, y, z, planks);
            }
        }
        for (int x = 1; x <= 9; x++) set(x, 8, 31, slab(Blocks.SPRUCE_SLAB.defaultBlockState(), SlabType.BOTTOM));
        door(8, 0, 31, Direction.WEST, DoorHingeSide.LEFT);
        doubleChest(3, 0, 30, Direction.EAST, "shed");
        barrel(3, 0, 33, Direction.UP, null);
        barrel(4, 0, 33, Direction.UP, null);
        deco(7, 0, 29, Blocks.COMPOSTER.defaultBlockState());
        deco(7, 0, 33, Blocks.CRAFTING_TABLE.defaultBlockState());
        deco(5, 3, 31, HANGING);
        deco(9, 2, 30, face(own("light_wall_sconce", LANTERN), Direction.EAST));
    }

    /** Gazebo in the west garden (x 8-16, z 76-84): four quartz posts, benches and a deepslate roof with a gold finial. */
    private void gazebo() {
        int cx = 12, cz = 80;
        for (int z = cz - 4; z <= cz + 4; z++)
            for (int x = cx - 4; x <= cx + 4; x++) set(x, -1, z, Blocks.SMOOTH_STONE.defaultBlockState());
        for (int[] c : new int[][]{{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) fill(cx + c[0], 0, cz + c[1], cx + c[0], 3, cz + c[1], PILLAR);
        BlockState tile = Blocks.DEEPSLATE_TILES.defaultBlockState(), tileSt = Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState();
        for (int j = 0; j <= 3; j++) {
            int x0 = cx - 4 + j, x1 = cx + 4 - j, z0 = cz - 4 + j, z1 = cz + 4 - j, y = 4 + j;
            if (x1 - x0 >= 2) fill(x0 + 1, y, z0 + 1, x1 - 1, y, z1 - 1, tile);
            for (int x = x0; x <= x1; x++) {
                set(x, y, z0, stairs(tileSt, Direction.SOUTH));
                set(x, y, z1, stairs(tileSt, Direction.NORTH));
            }
            for (int z = z0 + 1; z < z1; z++) {
                set(x0, y, z, stairs(tileSt, Direction.EAST));
                set(x1, y, z, stairs(tileSt, Direction.WEST));
            }
        }
        set(cx, 8, cz, Blocks.GOLD_BLOCK.defaultBlockState());
        deco(cx, 9, cz, LANTERN);
        deco(cx, 3, cz, HANGING);
        bench(cx - 2, cz - 3, cx + 2, cz - 3, Direction.SOUTH);
        bench(cx - 2, cz + 3, cx + 2, cz + 3, Direction.NORTH);
        fill(cx + 5, -1, cz, cx + 6, -1, cz, PATH_EDGE);
    }

    /**
     * The legendary's shrine in the south-east garden (centre 88, 86): a Master Ball floor medallion inside a gold ring
     * and a blackstone circle, seven quartz pillars with lanterns (the west side stays open toward the path) and a ring
     * of flowers. The legendary lives on the medallion ({@link #LEGENDARY_SPOT}).
     */
    private void shrine() {
        double cx = 88.5, cz = 86.5;
        for (int z = 78; z <= 95; z++)
            for (int x = 79; x <= 98; x++) {
                double d = Math.hypot(x + 0.5 - cx, z + 0.5 - cz);
                if (d > 7.2) continue;
                BlockState s = d <= 4.6 ? ball(x + 0.5 - cx, z + 0.5 - cz, 4.6, PURPLE)
                        : d <= 5.6 ? Blocks.GOLD_BLOCK.defaultBlockState() : Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
                set(x, -1, z, s);
            }
        for (int[] c : new int[][]{{6, 0}, {0, -6}, {0, 6}, {4, 4}, {4, -4}, {-4, 4}, {-4, -4}}) {
            int x = 88 + c[0], z = 86 + c[1];
            fill(x, 0, z, x, 3, z, PILLAR);
            set(x, 4, z, CHISELED);
            deco(x, 5, z, LANTERN);
        }
        String[] fl = {"allium", "blue_orchid", "lily_of_the_valley"};
        for (int z = 76; z <= 97; z++)
            for (int x = 77; x <= 98; x++) {
                double d = Math.hypot(x + 0.5 - cx, z + 0.5 - cz);
                if (d > 7.2 && d <= 8.4 && isAir(x, 0, z) && cell(x, -1, z) == id(GRASS)) deco(x, 0, z, block(fl[(x + z) % fl.length]));
            }
    }

    // ------------------------------------------------------------------ garden

    private void hedgesAndBeds() {
        BlockState hedge = leaves(Blocks.AZALEA_LEAVES.defaultBlockState());
        BlockState hedge2 = leaves(Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState());
        for (int x = 21; x <= 78; x++) {
            if (x >= 42 && x <= 57) continue; // portico
            set(x, 0, 28, (x % 4 == 0) ? hedge2 : hedge);
        }
        // flower beds along the facade
        String[] fl = {"poppy", "dandelion", "azure_bluet", "oxeye_daisy", "cornflower", "allium", "red_tulip", "white_tulip", "pink_tulip"};
        for (int z = 29; z <= 30; z++)
            for (int x = 21; x <= 78; x++) {
                if (x >= 42 && x <= 57) continue;
                if (isAir(x, 0, z)) deco(x, 0, z, block(fl[rnd.nextInt(fl.length)]));
            }
    }

    /** Benches looking at the fountains. */
    private void benches() {
        bench(19, 10, 21, 10, Direction.SOUTH);
        bench(78, 10, 80, 10, Direction.SOUTH);
        bench(14, 15, 14, 17, Direction.EAST);
        bench(85, 15, 85, 17, Direction.WEST);
    }

    private void trees() {
        // cherry trees in the front garden, apricorn (or oak) trees elsewhere; all clear of paths, ranch and residents
        int[][] cherry = {{8, 6}, {91, 6}, {8, 24}, {91, 24}};
        int[][] fruit = {{5, 46}, {5, 64}, {4, 90}, {20, 94}, {92, 32}, {96, 44}, {92, 68}, {84, 70}, {95, 95}};
        BlockState cLog = Blocks.CHERRY_LOG.defaultBlockState(), cLeaf = leaves(Blocks.CHERRY_LEAVES.defaultBlockState());
        for (int[] p : cherry) tree(p[0], p[1], cLog, cLeaf, null);
        String[] colors = {"red", "yellow", "green", "blue", "pink", "black", "white"};
        BlockState log = cob("apricorn_log", Blocks.OAK_LOG.defaultBlockState());
        BlockState leaf = leaves(cob("apricorn_leaves", Blocks.OAK_LEAVES.defaultBlockState()));
        for (int i = 0; i < fruit.length; i++)
            tree(fruit[i][0], fruit[i][1], log, leaf, maxInt(cob(colors[i % colors.length] + "_apricorn", null), "age"));
    }

    private void tree(int cx, int cz, BlockState log, BlockState leaf, @Nullable BlockState fruit) {
        fill(cx, 0, cz, cx, 5, cz, log);
        double[] radius = {2.2, 2.8, 2.8, 2.0, 1.2};
        for (int l = 0; l < radius.length; l++) {
            int y = 3 + l;
            double r = radius[l];
            for (int dz = -3; dz <= 3; dz++)
                for (int dx = -3; dx <= 3; dx++) {
                    if (dx * dx + dz * dz > r * r || (dx == 0 && dz == 0 && y <= 5)) continue;
                    if (isAir(cx + dx, y, cz + dz)) set(cx + dx, y, cz + dz, leaf);
                }
        }
        // ripe apricorns hanging on the sides (only with Cobblemon)
        if (fruit == null) return;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int fx = cx + d.getStepX() * 3, fz = cz + d.getStepZ() * 3;
            if (isAir(fx, 3, fz) && solidAt(fx - d.getStepX(), 3, fz - d.getStepZ()))
                deco(fx, 3, fz, face(fruit, d.getOpposite())); // faces the leaf that holds it
        }
    }

    /** Lamp posts in a grid across the whole garden (the hidden-light pass covers whatever they miss). */
    private void gardenLamps() {
        short grass = id(GRASS);
        for (int z = 5; z <= 95; z += 12)
            for (int x = 7; x <= 92; x += 12) {
                if (cell(x, -1, z) != grass) continue;
                if (!isAir(x, 0, z) || !isAir(x, 1, z) || !isAir(x, 2, z) || !isAir(x, 3, z)) continue;
                lampPost(x, z);
            }
    }

    private void flowers() {
        String[] fl = {"poppy", "dandelion", "azure_bluet", "oxeye_daisy", "cornflower", "allium", "red_tulip", "white_tulip",
                "pink_tulip", "orange_tulip", "lily_of_the_valley"};
        short grass = id(GRASS);
        for (int z = 1; z < D - 1; z++)
            for (int x = 1; x < W - 1; x++) {
                if (cell(x, -1, z) != grass || !isAir(x, 0, z)) continue;
                int roll = rnd.nextInt(100);
                if (roll < 5) deco(x, 0, z, block(fl[rnd.nextInt(fl.length)]));
                else if (roll < 9) deco(x, 0, z, block("short_grass"));
            }
    }

    private void residentsPlan() {
        // garden (same species and spots as the 0.9.5 design, so a rebuild only moves them a little if at all)
        residents.add(new ResidentSpec("pikachu", 41.5, 0, 12.5, 25, 8, false));
        residents.add(new ResidentSpec("eevee", 58.5, 0, 12.5, 25, 8, false));
        residents.add(new ResidentSpec("snorlax", 14.5, 0, 42.5, 40, 2, true));
        residents.add(new ResidentSpec("bulbasaur", 85.5, 0, 42.5, 20, 8, false));
        residents.add(new ResidentSpec("squirtle", 26.5, 0, 22.5, 20, 6, false));
        residents.add(new ResidentSpec("charmander", 73.5, 0, 22.5, 20, 6, false));
        residents.add(new ResidentSpec("jigglypuff", 12.5, 0, 78.5, 20, 8, false));
        residents.add(new ResidentSpec("psyduck", 29.5, 0, 94.5, 20, 5, false));
        residents.add(new ResidentSpec("lapras", 50.5, -3, 86.5, 40, 5, false));
        // inside the house
        residents.add(new ResidentSpec("chansey", 49.5, 1, 67.5, 30, 2, false));
        residents.add(new ResidentSpec("togepi", 55.5, 1, 61.5, 10, 3, false));
        residents.add(new ResidentSpec("meowth", 30.5, 1, 46.5, 20, 4, false));
    }

    // ------------------------------------------------------------------ lighting audit

    /** Light level of the hidden light blocks. */
    private static final int HIDDEN_LIGHT = 12;
    private static final Direction[] DIRS = Direction.values();

    private byte[] passCache;

    /** Does block light go through that cell? Opaque structure, subsoil and opaque decoration stop it. */
    private boolean passes(int i) {
        if (reserved.get(i)) return true; // statue pieces: no occlusion
        Deco d = decoMap.get(i);
        if (d != null) return !d.state().canOcclude();
        short c = cells[i];
        if (c == AIR) return true;
        if (c == KEEP) return false;
        if (passCache == null || passCache.length < palette.size()) passCache = new byte[palette.size() + 64];
        byte v = passCache[c];
        if (v == 0) {
            v = palette.get(c).canOcclude() ? (byte) 2 : (byte) 1;
            passCache[c] = v;
        }
        return v == 1;
    }

    private int emission(int i) {
        Deco d = decoMap.get(i);
        if (d != null) return d.state().getLightEmission();
        short c = cells[i];
        return c > AIR ? palette.get(c).getLightEmission() : 0;
    }

    /** Growable int list (one per light level while flooding). */
    private static final class IntList {
        int[] a = new int[256];
        int n;

        void add(int v) {
            if (n == a.length) a = java.util.Arrays.copyOf(a, n * 2);
            a[n++] = v;
        }
    }

    /**
     * Floods light from the cells queued in buckets[level], highest level first: a cell is final the first time it is
     * reached (every later level is lower), so each improvement is processed once and nothing can overflow.
     */
    private void flood(byte[] light, IntList[] buckets) {
        for (int l = 15; l >= 2; l--) {
            IntList b = buckets[l];
            for (int k = 0; k < b.n; k++) {
                int i = b.a[k];
                if (light[i] != l) continue; // stale entry: the cell was raised since
                int x = i % W, z = (i / W) % D, y = i / (W * D) + Y_MIN, nl = l - 1;
                for (Direction dir : DIRS) {
                    int nx = x + dir.getStepX(), ny = y + dir.getStepY(), nz = z + dir.getStepZ();
                    if (!in(nx, ny, nz)) continue;
                    int n = idx(nx, ny, nz);
                    if (light[n] >= nl || !passes(n)) continue;
                    light[n] = (byte) nl;
                    buckets[nl].add(n);
                }
            }
            b.n = 0;
        }
        buckets[1].n = 0;
        buckets[0].n = 0;
    }

    private static IntList[] buckets() {
        IntList[] b = new IntList[16];
        for (int l = 0; l < 16; l++) b[l] = new IntList();
        return b;
    }

    /** Block light of the whole design (flood fill from every light source, -1 per step). */
    private byte[] lightMap() {
        byte[] light = new byte[cells.length];
        IntList[] b = buckets();
        for (int i = 0; i < cells.length; i++) {
            int e = Math.min(15, emission(i));
            if (e > 0) {
                light[i] = (byte) e;
                b[e].add(i);
            }
        }
        flood(light, b);
        return light;
    }

    /** Can a mob stand in that cell (no collision there, nothing liquid, not a statue)? */
    private boolean openCell(int i) {
        if (reserved.get(i)) return false;
        Deco d = decoMap.get(i);
        if (d != null) {
            BlockState s = d.state();
            if (!s.getFluidState().isEmpty() || s.getLightEmission() > 0) return false;
            try {
                return s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
            } catch (Throwable t) {
                return false;
            }
        }
        return cells[i] == AIR;
    }

    private Boolean[] floorCache;

    /** Is that cell a block a hostile mob could spawn on (see {@link #fullTop})? */
    private boolean spawnFloor(int i) {
        if (reserved.get(i)) return false;
        BlockState s;
        Deco d = decoMap.get(i);
        if (d != null) s = d.state();
        else if (cells[i] > AIR) s = palette.get(cells[i]);
        else return false;
        if (d == null) {
            if (floorCache == null || floorCache.length < palette.size()) floorCache = new Boolean[palette.size() + 64];
            Boolean v = floorCache[cells[i]];
            if (v == null) floorCache[cells[i]] = v = fullTop(s);
            return v;
        }
        return fullTop(s);
    }

    /**
     * Vanilla's own spawn-floor rule (BlockState.isValidSpawn, as a zombie): a sturdy top face, so top slabs and
     * upside-down stairs (cornices, sills, lintels) count too; glass, leaves, barriers... never do.
     */
    private static boolean fullTop(BlockState s) {
        try {
            return s.isValidSpawn(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, net.minecraft.world.entity.EntityType.ZOMBIE)
                    && !(s.getBlock() instanceof LeavesBlock);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Is the cell at (x, y, z) a dark spot where a hostile mob could spawn (on a full block, 2 free cells, light 0)? */
    private boolean dark(byte[] light, int x, int y, int z) {
        if (y - 1 < Y_MIN || y + 1 > Y_MAX) return false;
        int i = idx(x, y, z);
        return light[i] == 0 && openCell(i) && openCell(idx(x, y + 1, z)) && spawnFloor(idx(x, y - 1, z));
    }

    /** Number of dark spots left in the design (selftest: 0). */
    public int darkSpots() {
        byte[] light = lightMap();
        int n = 0;
        for (int y = Y_MIN + 1; y < Y_MAX; y++)
            for (int z = 0; z < D; z++)
                for (int x = 0; x < W; x++) if (dark(light, x, y, z)) n++;
        return n;
    }

    /**
     * Last pass: every spot that is still dark (a full block under two free cells with block light 0, inside the walls,
     * the garden, the cellar, the roof...) gets an invisible light block (vanilla {@code minecraft:light}, level
     * {@value #HIDDEN_LIGHT}), so no hostile mob ever spawns inside the estate. The visible lamps do almost all the
     * work; this only fills what they miss (tree shade, corners).
     */
    private void hideDarkSpots() {
        byte[] light = lightMap();
        IntList[] b = buckets();
        BlockState hidden = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, HIDDEN_LIGHT);
        for (int y = Y_MIN + 1; y < Y_MAX; y++)
            for (int z = 0; z < D; z++)
                for (int x = 0; x < W; x++) {
                    if (!dark(light, x, y, z)) continue;
                    int at = -1;
                    for (int k = 0; k <= 2 && at < 0; k++) { // the spot itself, or one / two cells above it
                        if (y + k > Y_MAX) break;
                        int c = idx(x, y + k, z);
                        if (cells[c] == AIR && !decoMap.containsKey(c) && !reserved.get(c)) at = c;
                    }
                    if (at < 0) {
                        unlit++;
                        continue;
                    }
                    int ax = at % W, az = (at / W) % D, ay = at / (W * D) + Y_MIN;
                    clear.clear(at); // an invisible light may sit in a statue's margin
                    decoMap.put(at, new Deco(ax, ay, az, hidden, false));
                    hiddenLights++;
                    if (light[at] < HIDDEN_LIGHT) {
                        light[at] = (byte) HIDDEN_LIGHT;
                        b[HIDDEN_LIGHT].add(at);
                        flood(light, b);
                    }
                }
    }
}
