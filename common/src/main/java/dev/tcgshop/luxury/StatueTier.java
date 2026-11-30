package dev.tcgshop.luxury;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The 7 luxury statue tiers (v0.9): each one 10 times more expensive than the previous, bigger and of better material.
 * Default prices can be changed in config/tcgshop-luxury.json (see {@link LuxuryConfig}).
 * <p>
 * 1.2 sizes (statue overhaul): every tier is clearly bigger than the one before, from a 1x1 trophy 2 blocks tall to a
 * 5x5 monument 6 blocks tall. The footprint (which blocks of the WxWxH box the statue really fills), the collision
 * of each block and the particle emitters are generated with the art by tools/gen_statue_assets.py into
 * {@link StatueShapes}. The base is the bottom centre block; every other block of the footprint is a
 * {@link StatuePieceBlock} that knows its cell and breaks the whole statue.
 * <p>
 * Legacy (pre-1.2) statues keep their old footprint: the base plus 0-2 {@link StatuePartBlock} blocks above
 * ({@link #legacyParts}), with the old shapes below, until their owner upgrades them (see {@link StatueBlock}).
 */
public enum StatueTier {
    // key, default price, name color, legacy parts above, light, rarity, legacy shapes (base, part 1, part 2)
    BRONZE("bronze", 1_000L, 0xCD7F32, 0, 0, Rarity.UNCOMMON,
            Block.box(4.5, 0, 4.5, 11.5, 9, 11.5), null, null),
    SILVER("silver", 10_000L, 0xD4D9E0, 0, 0, Rarity.UNCOMMON,
            Shapes.or(Block.box(3, 0, 3, 13, 3.5, 13), Block.box(5.5, 3.5, 5.5, 10.5, 16, 10.5)),
            null, null),
    GOLD("gold", 100_000L, 0xFFD24A, 1, 4, Rarity.RARE,
            Shapes.or(Block.box(2, 0, 2, 14, 3, 14), Block.box(4.5, 3, 4.5, 11.5, 16, 11.5)),
            Block.box(3.5, 0, 3.5, 12.5, 8, 12.5), null),
    EMERALD("emerald", 1_000_000L, 0x3FE08A, 1, 6, Rarity.RARE,
            Shapes.or(Block.box(1, 0, 1, 15, 4.5, 15), Block.box(5, 4.5, 5, 11, 16, 11)),
            Block.box(2, 0, 5.5, 14, 12, 10.5), null),
    DIAMOND("diamond", 10_000_000L, 0x6FF0F7, 1, 8, Rarity.EPIC,
            Shapes.or(Block.box(0, 0, 0, 16, 4.5, 16), Block.box(4, 4.5, 4, 12, 16, 12)),
            Block.box(2, 0, 2, 14, 16, 14), null),
    NETHERITE("netherite", 100_000_000L, 0xC08CFF, 1, 11, Rarity.EPIC,
            Shapes.or(Block.box(0, 0, 0, 16, 7, 16), Block.box(3, 7, 3, 13, 16, 13)),
            Block.box(4, 0, 4, 12, 16, 12), null),
    MASTERBALL("masterball", 1_000_000_000L, 0xD15CFF, 2, 15, Rarity.EPIC,
            Shapes.or(Block.box(0, 0, 0, 16, 7, 16), Block.box(4, 7, 4, 12, 16, 12)),
            Shapes.or(Block.box(4, 0, 4, 12, 8, 12), Block.box(2, 8, 2, 14, 16, 14)),
            Shapes.or(Block.box(0, 0, 0, 16, 10, 16), Block.box(5, 10, 5, 11, 16, 11)));

    public final String key;
    public final long defaultPrice;
    public final int color;
    /** Legacy (pre-1.2) statues: invisible {@link StatuePartBlock} blocks above the base (0, 1 or 2). */
    public final int legacyParts;
    /** Light level it emits (high tiers glow). */
    public final int light;
    public final Rarity rarity;
    /** Legacy shapes per orientation: index = clockwise quarter turns from north (N, E, S, W). */
    private final VoxelShape[] legacyBaseShapes, legacyPart1Shapes, legacyPart2Shapes;
    /** 1.2 footprint: radius (0 = 1x1, 1 = 3x3, 2 = 5x5) and height in blocks. */
    private final int radius, height;
    /** 1.2 footprint cells facing north: {dx, dy, dz} from the base; cell 0 is the base itself. */
    private final int[][] cells;
    /** Collision / outline of every cell, per orientation: [cell][quarter]. */
    private final VoxelShape[][] cellShapes;
    /** Particle emitters facing north: {x, y, z (pixels from the base block's corner), kind (StatueShapes.KINDS)}. */
    private final float[][] emitters;
    /** Price sent by the server (for the client tooltip); -1 = use the local config. */
    public long clientPrice = -1;

    StatueTier(String key, long defaultPrice, int color, int legacyParts, int light, Rarity rarity, VoxelShape baseShape,
               @Nullable VoxelShape part1, @Nullable VoxelShape part2) {
        this.key = key;
        this.defaultPrice = defaultPrice;
        this.color = color;
        this.legacyParts = legacyParts;
        this.light = light;
        this.rarity = rarity;
        this.legacyBaseShapes = rotations(baseShape);
        this.legacyPart1Shapes = rotations(part1 == null ? Shapes.empty() : part1);
        this.legacyPart2Shapes = rotations(part2 == null ? Shapes.empty() : part2);
        int i = ordinal();
        this.radius = StatueShapes.RADIUS[i];
        this.height = StatueShapes.HEIGHT[i];
        String[] cs = StatueShapes.CELLS[i].split(";");
        String[] bs = StatueShapes.BOXES[i].split("\\|", -1);
        if (bs.length != cs.length) throw new IllegalStateException("StatueShapes: " + key + " has " + cs.length + " cells but " + bs.length + " shapes");
        this.cells = new int[cs.length][];
        this.cellShapes = new VoxelShape[cs.length][];
        for (int c = 0; c < cs.length; c++) {
            String[] v = cs[c].split(",");
            cells[c] = new int[]{Integer.parseInt(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2])};
            VoxelShape s = Shapes.empty();
            String b = bs[c];
            for (int k = 0; k + 6 <= b.length(); k += 6) // 6 digits per box, in 2 px units
                s = Shapes.or(s, Block.box(2 * d(b, k), 2 * d(b, k + 1), 2 * d(b, k + 2), 2 * d(b, k + 3), 2 * d(b, k + 4), 2 * d(b, k + 5)));
            cellShapes[c] = rotations(s.optimize());
        }
        String es = StatueShapes.EMITTERS[i];
        String[] em = es.isEmpty() ? new String[0] : es.split(";");
        this.emitters = new float[em.length][];
        for (int e = 0; e < em.length; e++) {
            String[] v = em[e].split(",");
            emitters[e] = new float[]{Float.parseFloat(v[0]), Float.parseFloat(v[1]), Float.parseFloat(v[2]), Float.parseFloat(v[3])};
        }
    }

    private static int d(String s, int i) {
        return s.charAt(i) - '0';
    }

    /** The 4 orientations of a shape defined facing north (like the model, which the blockstate rotates with y). */
    private static VoxelShape[] rotations(VoxelShape north) {
        VoxelShape[] out = new VoxelShape[4];
        out[0] = north;
        for (int q = 1; q < 4; q++) {
            VoxelShape r = Shapes.empty();
            for (AABB b : out[q - 1].toAabbs()) // 90° clockwise around the center: (x, z) -> (1 - z, x)
                r = Shapes.or(r, Shapes.box(1 - b.maxZ, b.minY, b.minX, 1 - b.minZ, b.maxY, b.maxX));
            out[q] = r.optimize();
        }
        return out;
    }

    static int quarter(Direction facing) {
        return switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    /** 1..7 */
    public int index() { return ordinal() + 1; }

    public String blockName() { return "statue_" + key; }

    /** Registry name of the blocks that fill the rest of the 1.2 footprint. */
    public String pieceName() { return "statue_" + key + "_piece"; }

    /** Total height in blocks of a (1.2) statue. */
    public int heightBlocks() { return height; }

    /** Footprint radius in blocks: 0 = 1x1, 1 = 3x3, 2 = 5x5. */
    public int radius() { return radius; }

    /** Footprint width in blocks (1, 3 or 5). */
    public int width() { return 2 * radius + 1; }

    /** Height of a legacy (pre-1.2) statue: the base plus its parts. */
    public int legacyHeight() { return 1 + legacyParts; }

    /** Blocks in the 1.2 footprint, the base included (cell 0). */
    public int cellCount() { return cells.length; }

    /** Offset from the base of a footprint cell, for a statue facing facing. */
    public BlockPos cellOffset(int cell, Direction facing) {
        int[] c = cells[cell];
        int dx = c[0], dz = c[2];
        for (int q = quarter(facing); q > 0; q--) { // 90° clockwise: (dx, dz) -> (-dz, dx)
            int t = dx;
            dx = -dz;
            dz = t;
        }
        return new BlockPos(dx, c[1], dz);
    }

    /** The footprint cell at that offset from the base of a statue facing facing, or -1 if it is not part of the footprint. */
    public int cellAt(BlockPos offset, Direction facing) {
        for (int c = 0; c < cells.length; c++) if (cellOffset(c, facing).equals(offset)) return c;
        return -1;
    }

    /** Collision / outline of a footprint cell (0 = base) facing facing; empty for an unknown cell. */
    public VoxelShape cellShape(int cell, Direction facing) {
        return cell >= 0 && cell < cellShapes.length ? cellShapes[cell][quarter(facing)] : Shapes.empty();
    }

    /** Particle emitters (pixels from the base block's corner + kind), facing north. */
    float[][] emitters() { return emitters; }

    /** Shape of a legacy base facing facing. */
    public VoxelShape legacyBaseShape(Direction facing) {
        return legacyBaseShapes[quarter(facing)];
    }

    /** Shape of the legacy part at that level (1 or 2) facing facing. */
    public VoxelShape legacyPartShape(int level, Direction facing) {
        return (level >= 2 ? legacyPart2Shapes : legacyPart1Shapes)[quarter(facing)];
    }

    /** Tooltip line with the size: "WxW base, H blocks tall". */
    public MutableComponent sizeTip() {
        return Component.translatable("tcgshop.lux.tip_footprint", width(), width(), heightBlocks());
    }

    /** Real price (server): the configured one. This is what gets charged. */
    public long price() {
        return LuxuryConfig.INSTANCE.price(this);
    }

    /** Price to show on the client: the last one the server sent (catalog) or, failing that, the local config. */
    public long displayPrice() {
        return clientPrice > 0 ? clientPrice : price();
    }

    @Nullable
    public static StatueTier byIndex(int i) {
        return i >= 1 && i <= values().length ? values()[i - 1] : null;
    }

    @Nullable
    public static StatueTier byKey(String key) {
        for (StatueTier t : values()) if (t.key.equals(key)) return t;
        return null;
    }
}
