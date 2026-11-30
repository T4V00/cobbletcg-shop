package dev.tcgshop.lategame.island;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * 1.3 (C6 item 68) procedural design of the private island (original, generated here; no NBT files). Coordinates are
 * relative to the centre at the water surface (y = 0 is the top water layer). Two stages, both deterministic from the
 * seed so an interrupted build resumes exactly:
 * <ol>
 *   <li>columns ({@link #column}): a round island with a wavy shore (radius {@link #R}, shore noise), a sand beach that
 *       slopes into the sea, sandstone below, a grassy interior with gentle hills and a flat 53 x 53 plaza of smooth
 *       sandstone in the middle (cut-sandstone border, chiseled grid lines every 8 blocks) where your whales-only shop
 *       goes;</li>
 *   <li>decorations ({@link #decor}): sixteen leaning palm trees with drooping fronds and coconuts, a lighthouse
 *       (white / red bands, a glass lantern room with a glowing top), a wooden dock with lantern posts and a bell, a
 *       path from the plaza to the dock, lamp posts on the plaza corners and flowers on the grass.</li>
 * </ol>
 */
public final class IslandDesign {
    public static final int R = 52, PLAZA = 26, SIDE = 2 * R + 1;
    /** Plaza floor height (you stand at PLAZA_Y + 1). */
    public static final int PLAZA_Y = 2;

    private final long seed;
    private final double[] shore = new double[64];

    public IslandDesign(long seed) {
        this.seed = seed;
        Random r = new Random(seed);
        double[] k = new double[8];
        for (int i = 0; i < 8; i++) k[i] = r.nextDouble() * 2 - 1;
        for (int i = 0; i < 64; i++) {
            double a = i / 64.0 * Math.PI * 2;
            shore[i] = 2.2 * Math.sin(a * 3 + k[0] * 3) + 1.4 * Math.sin(a * 5 + k[1] * 3) + 0.9 * Math.sin(a * 9 + k[2] * 3);
        }
    }

    public static int columns() {
        return SIDE * SIDE;
    }

    /** Distance from the centre where the land ends at that angle. */
    double edge(double ang) {
        double f = (ang / (Math.PI * 2) + 1) % 1 * 64;
        int i = (int) f;
        double t = f - i;
        return R - 5 + shore[i % 64] * (1 - t) + shore[(i + 1) % 64] * t;
    }

    double hill(int dx, int dz) {
        return 0.9 * Math.sin(dx * 0.19 + seed % 7) * Math.cos(dz * 0.17 - seed % 5) + 0.6 * Math.sin((dx + dz) * 0.11 + seed % 3);
    }

    static boolean plaza(int dx, int dz) {
        return Math.abs(dx) <= PLAZA && Math.abs(dz) <= PLAZA;
    }

    /** Surface height of that column (Integer.MIN_VALUE = open water). */
    public int surface(int dx, int dz) {
        double r = Math.sqrt(dx * dx + dz * dz);
        double e = edge(Math.atan2(dz, dx));
        if (plaza(dx, dz)) return PLAZA_Y;
        if (r > e) return Integer.MIN_VALUE;
        if (r > e - 3) return 0; // wet beach at the waterline
        if (r > e - 7) return 1;
        double toPlaza = Math.max(0, Math.max(Math.abs(dx), Math.abs(dz)) - PLAZA);
        int h = PLAZA_Y + (int) Math.round(Math.max(0, hill(dx, dz)) * Math.min(1, toPlaza / 6.0));
        return Math.min(h, r > e - 10 ? 2 : 4);
    }

    /** Block of a column at height y (relative), from the sea floor up to the surface. */
    public BlockState column(int dx, int dz, int y, int top) {
        double r = Math.sqrt(dx * dx + dz * dz);
        double e = edge(Math.atan2(dz, dx));
        boolean beach = !plaza(dx, dz) && r > e - 7;
        if (y < top - 4) return Blocks.SANDSTONE.defaultBlockState();
        if (y < top) return beach || plaza(dx, dz) ? Blocks.SAND.defaultBlockState() : Blocks.DIRT.defaultBlockState();
        if (plaza(dx, dz)) {
            if (Math.abs(dx) == PLAZA || Math.abs(dz) == PLAZA) return Blocks.CUT_SANDSTONE.defaultBlockState();
            if (Math.abs(dx) % 8 == 0 || Math.abs(dz) % 8 == 0) return Blocks.CHISELED_SANDSTONE.defaultBlockState();
            return Blocks.SMOOTH_SANDSTONE.defaultBlockState();
        }
        if (beach) return Blocks.SAND.defaultBlockState();
        return Blocks.GRASS_BLOCK.defaultBlockState();
    }

    public record Deco(BlockPos at, BlockState state) {}

    /** The decorations in placing order (relative positions). */
    public List<Deco> decor() {
        List<Deco> out = new ArrayList<>();
        Random r = new Random(seed ^ 0x5DEECE66DL);
        // path from the plaza's south edge to the dock
        int dockStart = (int) Math.floor(edge(Math.PI / 2)) - 4;
        for (int z = PLAZA + 1; z <= dockStart; z++)
            for (int x = -1; x <= 1; x++) {
                int top = surface(x, z);
                if (top >= 1) out.add(new Deco(new BlockPos(x, top, z), Blocks.DIRT_PATH.defaultBlockState()));
            }
        // dock (planks over the water, posts with lanterns, a bell at the end)
        int dockEnd = dockStart + 18;
        for (int z = dockStart; z <= dockEnd; z++) {
            for (int x = -1; x <= 1; x++) out.add(new Deco(new BlockPos(x, 1, z), Blocks.SPRUCE_PLANKS.defaultBlockState()));
            if ((z - dockStart) % 4 == 0)
                for (int x : new int[]{-2, 2}) {
                    for (int y = -3; y <= 1; y++) out.add(new Deco(new BlockPos(x, y, z), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState()));
                    out.add(new Deco(new BlockPos(x, 2, z), Blocks.SPRUCE_FENCE.defaultBlockState()));
                    out.add(new Deco(new BlockPos(x, 3, z), Blocks.LANTERN.defaultBlockState()));
                }
        }
        out.add(new Deco(new BlockPos(0, 2, dockEnd), Blocks.SPRUCE_FENCE.defaultBlockState()));
        out.add(new Deco(new BlockPos(0, 3, dockEnd), Blocks.BELL.defaultBlockState().setValue(BlockStateProperties.BELL_ATTACHMENT,
                net.minecraft.world.level.block.state.properties.BellAttachType.FLOOR)));
        // lamp posts on the plaza corners
        for (int sx : new int[]{-1, 1})
            for (int sz : new int[]{-1, 1}) {
                int x = sx * (PLAZA - 1), z = sz * (PLAZA - 1);
                for (int y = PLAZA_Y + 1; y <= PLAZA_Y + 3; y++) out.add(new Deco(new BlockPos(x, y, z), Blocks.STRIPPED_BIRCH_LOG.defaultBlockState()));
                out.add(new Deco(new BlockPos(x, PLAZA_Y + 4, z), Blocks.GOLD_BLOCK.defaultBlockState()));
                out.add(new Deco(new BlockPos(x, PLAZA_Y + 5, z), Blocks.LANTERN.defaultBlockState()));
            }
        // palms
        for (int i = 0; i < 16; i++) {
            double ang = i / 16.0 * Math.PI * 2 + r.nextDouble() * 0.25;
            if (Math.abs(ang % (Math.PI * 2) - Math.PI / 2) < 0.18) continue; // keep the path free
            double rr = 31 + r.nextDouble() * Math.max(1, edge(ang) - 41);
            int x = (int) Math.round(Math.cos(ang) * rr), z = (int) Math.round(Math.sin(ang) * rr);
            if (plaza(x, z)) continue;
            int top = surface(x, z);
            if (top == Integer.MIN_VALUE) continue;
            palm(out, x, top + 1, z, ang + (r.nextDouble() - 0.5), 6 + r.nextInt(3), r);
        }
        // lighthouse on the north-west shore
        double la = Math.PI * 1.25;
        double lr = edge(la) - 5;
        lighthouse(out, (int) Math.round(Math.cos(la) * lr), (int) Math.round(Math.sin(la) * lr));
        // flowers and grass on the meadow
        BlockState[] flowers = {Blocks.POPPY.defaultBlockState(), Blocks.DANDELION.defaultBlockState(), Blocks.AZURE_BLUET.defaultBlockState(),
                Blocks.OXEYE_DAISY.defaultBlockState(), Blocks.CORNFLOWER.defaultBlockState(), Blocks.SHORT_GRASS.defaultBlockState(), Blocks.SHORT_GRASS.defaultBlockState()};
        for (int x = -R; x <= R; x++)
            for (int z = -R; z <= R; z++) {
                if (plaza(x, z) || Math.abs(x) <= 2 && z > PLAZA) continue;
                int top = surface(x, z);
                if (top < 2 || column(x, z, top, top).getBlock() != Blocks.GRASS_BLOCK) continue;
                long h = (x * 73856093L) ^ (z * 19349663L) ^ seed;
                if (Math.floorMod(h, 100) < 7) out.add(new Deco(new BlockPos(x, top + 1, z), flowers[(int) Math.floorMod(h >> 8, flowers.length)]));
            }
        return out;
    }

    private static void palm(List<Deco> out, int x, int y, int z, double lean, int height, Random r) {
        double dx = Math.cos(lean), dz = Math.sin(lean);
        int cx = x, cz = z;
        BlockState log = Blocks.JUNGLE_LOG.defaultBlockState();
        for (int k = 0; k < height; k++) {
            if (k >= 3 && k % 3 == 0) {
                cx = x + (int) Math.round(dx * k / 3.0);
                cz = z + (int) Math.round(dz * k / 3.0);
            }
            out.add(new Deco(new BlockPos(cx, y + k, cz), log));
        }
        int ty = y + height;
        BlockState leaf = Blocks.JUNGLE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        out.add(new Deco(new BlockPos(cx, ty, cz), leaf));
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int s = 1; s <= 3; s++) out.add(new Deco(new BlockPos(cx + d.getStepX() * s, ty - (s == 3 ? 1 : 0), cz + d.getStepZ() * s), leaf));
            out.add(new Deco(new BlockPos(cx + d.getStepX() * 4, ty - 2, cz + d.getStepZ() * 4), leaf));
        }
        for (int[] q : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            out.add(new Deco(new BlockPos(cx + q[0], ty, cz + q[1]), leaf));
            out.add(new Deco(new BlockPos(cx + q[0] * 2, ty - 1, cz + q[1] * 2), leaf));
        }
        // coconuts: cocoa pods hanging on the trunk under the crown
        for (Direction d : Direction.Plane.HORIZONTAL)
            if (r.nextInt(3) == 0)
                out.add(new Deco(new BlockPos(cx + d.getStepX(), ty - 1, cz + d.getStepZ()), Blocks.COCOA.defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, d.getOpposite()).setValue(BlockStateProperties.AGE_2, 2)));
    }

    private void lighthouse(List<Deco> out, int x0, int z0) {
        int top = Math.max(1, surface(x0, z0));
        for (int y = top + 1; y <= top + 14; y++)
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++) {
                    int d2 = dx * dx + dz * dz;
                    if (d2 > 5) continue;
                    boolean wall = d2 >= 4;
                    BlockState band = ((y - top - 1) / 3) % 2 == 0 ? Blocks.WHITE_CONCRETE.defaultBlockState() : Blocks.RED_CONCRETE.defaultBlockState();
                    if (wall) out.add(new Deco(new BlockPos(x0 + dx, y, z0 + dz), (y - top) % 5 == 3 && (dx == 0 || dz == 0) ? Blocks.GLASS_PANE.defaultBlockState() : band));
                    else if (y == top + 1) out.add(new Deco(new BlockPos(x0 + dx, y, z0 + dz), Blocks.SMOOTH_STONE.defaultBlockState()));
                }
        // doorway facing the island's centre (east or west side of the tower)
        int door = x0 < 0 ? 2 : -2;
        out.add(new Deco(new BlockPos(x0 + door, top + 1, z0), Blocks.AIR.defaultBlockState()));
        out.add(new Deco(new BlockPos(x0 + door, top + 2, z0), Blocks.AIR.defaultBlockState()));
        int ly = top + 15;
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 > 5) continue;
                out.add(new Deco(new BlockPos(x0 + dx, ly, z0 + dz), Blocks.SMOOTH_STONE_SLAB.defaultBlockState()));
                if (d2 >= 4) {
                    out.add(new Deco(new BlockPos(x0 + dx, ly + 1, z0 + dz), Blocks.YELLOW_STAINED_GLASS.defaultBlockState()));
                    out.add(new Deco(new BlockPos(x0 + dx, ly + 2, z0 + dz), Blocks.YELLOW_STAINED_GLASS.defaultBlockState()));
                }
            }
        out.add(new Deco(new BlockPos(x0, ly + 1, z0), Blocks.SEA_LANTERN.defaultBlockState()));
        out.add(new Deco(new BlockPos(x0, ly + 2, z0), Blocks.GLOWSTONE.defaultBlockState()));
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) out.add(new Deco(new BlockPos(x0 + dx, ly + 3, z0 + dz), Blocks.RED_CONCRETE.defaultBlockState()));
        out.add(new Deco(new BlockPos(x0, ly + 4, z0), Blocks.LIGHTNING_ROD.defaultBlockState()));
        out.add(new Deco(new BlockPos(x0 + door + Integer.signum(door), top + 1, z0 + 1), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false)));
    }
}
