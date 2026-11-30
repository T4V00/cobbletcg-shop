package dev.tcgshop.lategame.hall;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 1.3 (C1) Customer's Hall footprint, per hall type (1.4.0 H): a marble floor (one block per tile, 3 px high) with a
 * 3-block pillar and a lantern on each corner. Local coordinates: lx 0..sideX-1 to the right of the player who placed it,
 * lz 0..sideZ-1 away from them, ly 0 = floor. Two types share every rule:
 * <ul>
 *   <li>{@link #NORMAL}: 10 wide x 10 deep, the base block (cell 0) is the front tile at lx 4 (4 tiles to the left,
 *       5 to the right). Its numbering is the 1.3 one and must never change (placed halls store their cell numbers).</li>
 *   <li>{@link #WIDE}: 11 wide x 10 deep, the base is the exact centre of the front row (lx 5: 5 tiles each side), so
 *       it sits symmetrically in front of a door in a building with an odd-width front.</li>
 * </ul>
 * Cell table of a type: cell 0 = base, then every other floor tile row by row (lz 0..sideZ-1, lx 0..sideX-1), then the
 * pillar blocks (corner by corner, ly 1..{@link #PILLAR_BLOCKS}). The art (tools/gen_hall_assets.py) uses the same
 * numbering: floor cell c of a type has its own model ("customers_hall/c&lt;c&gt;" or "customers_hall_wide/c&lt;c&gt;"), the
 * pillar cells share "customers_hall/column" and "customers_hall/capital"; the blockstate rotates them like the hall.
 */
public final class HallShape {
    public static final int PILLAR_BLOCKS = 2, BASE_LZ = 0;

    /** The 1.3 hall: 10x10, base at lx 4. */
    public static final HallShape NORMAL = new HallShape("normal", 10, 10, 4);
    /** 1.4.0 (H): the wide hall: 11x10, base at the centre of the front row (lx 5). */
    public static final HallShape WIDE = new HallShape("wide", 11, 10, 5);

    public enum Kind { FLOOR, CORNER, COLUMN, CAPITAL }

    /** Saved name of the type (HallRegistry "variant"). */
    public final String key;
    public final int sideX, sideZ, baseLx;
    /** Cell table: {lx, ly, lz}; cell 0 is the base. */
    private final int[][] cells;

    private HallShape(String key, int sideX, int sideZ, int baseLx) {
        this.key = key;
        this.sideX = sideX;
        this.sideZ = sideZ;
        this.baseLx = baseLx;
        List<int[]> l = new ArrayList<>();
        l.add(new int[]{baseLx, 0, BASE_LZ});
        for (int z = 0; z < sideZ; z++)
            for (int x = 0; x < sideX; x++)
                if (x != baseLx || z != BASE_LZ) l.add(new int[]{x, 0, z});
        for (int[] c : new int[][]{{0, 0}, {sideX - 1, 0}, {0, sideZ - 1}, {sideX - 1, sideZ - 1}})
            for (int y = 1; y <= PILLAR_BLOCKS; y++) l.add(new int[]{c[0], y, c[1]});
        cells = l.toArray(new int[0][]);
    }

    /** Type by its saved name (unknown / empty = {@link #NORMAL}: halls saved before 1.4.0). */
    public static HallShape byKey(String key) {
        return WIDE.key.equals(key) ? WIDE : NORMAL;
    }

    public int count() {
        return cells.length;
    }

    /** Number of floor tiles (sideX * sideZ). */
    public int floorTiles() {
        return sideX * sideZ;
    }

    public int lx(int c) { return cells[c][0]; }

    public int ly(int c) { return cells[c][1]; }

    public int lz(int c) { return cells[c][2]; }

    public boolean corner(int lx, int lz) {
        return (lx == 0 || lx == sideX - 1) && (lz == 0 || lz == sideZ - 1);
    }

    public Kind kind(int c) {
        int y = ly(c);
        if (y == 1) return Kind.COLUMN;
        if (y >= 2) return Kind.CAPITAL;
        return corner(lx(c), lz(c)) ? Kind.CORNER : Kind.FLOOR;
    }

    /** World offset of a local position from the base, for a hall facing `facing` (the direction it spreads forward). */
    public BlockPos offset(int lx, int ly, int lz, Direction facing) {
        Direction right = facing.getClockWise();
        int dx = lx - baseLx, dz = lz - BASE_LZ;
        return new BlockPos(right.getStepX() * dx + facing.getStepX() * dz, ly, right.getStepZ() * dx + facing.getStepZ() * dz);
    }

    public BlockPos cellOffset(int c, Direction facing) {
        return offset(lx(c), ly(c), lz(c), facing);
    }

    /** Local {lx, lz} of a world position, for a hall with its base at base facing facing (inverse of {@link #offset}). */
    public int[] local(BlockPos base, Direction facing, double x, double z) {
        Direction right = facing.getClockWise();
        double dx = x - (base.getX() + 0.5), dz = z - (base.getZ() + 0.5);
        int lx = (int) Math.round(dx * right.getStepX() + dz * right.getStepZ()) + baseLx;
        int lz = (int) Math.round(dx * facing.getStepX() + dz * facing.getStepZ()) + BASE_LZ;
        return new int[]{lx, lz};
    }

    /** Cell index at a local position (-1 = not part of the hall). */
    public int cellAt(int lx, int ly, int lz) {
        for (int c = 0; c < cells.length; c++) if (cells[c][0] == lx && cells[c][1] == ly && cells[c][2] == lz) return c;
        return -1;
    }

    // ---------------------------------------------------------------- collision (all centred: no rotation needed)
    public static final VoxelShape FLOOR = Block.box(0, 0, 0, 16, 3, 16);
    public static final VoxelShape CORNER = Shapes.or(FLOOR, Block.box(2, 3, 2, 14, 8, 14), Block.box(4, 8, 4, 12, 16, 12));
    public static final VoxelShape COLUMN = Block.box(4, 0, 4, 12, 16, 12);
    public static final VoxelShape CAPITAL = Shapes.or(Block.box(2, 0, 2, 14, 4, 14), Block.box(5, 4, 5, 11, 11, 11), Block.box(7, 11, 7, 9, 13, 9));

    public VoxelShape shape(int c) {
        return switch (kind(c)) {
            case FLOOR -> FLOOR;
            case CORNER -> CORNER;
            case COLUMN -> COLUMN;
            case CAPITAL -> CAPITAL;
        };
    }

    /** Height of the floor's walking surface above the tile's block (3 px). */
    public static final double FLOOR_TOP = 3 / 16.0;
}
