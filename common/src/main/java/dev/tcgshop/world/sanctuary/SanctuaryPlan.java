package dev.tcgshop.world.sanctuary;

import dev.tcgshop.world.tower.TowerBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 2.6.0: Don Cobbledome's second house, block by block. Pure data for a seed: local coordinates, x 0..W-1, y 0..H-1 (walking
 * level y = 2), z 0..D-1. Under the ground, in a closed shell, with a small house and a spiral stair above it.
 * <pre>
 *   stair (z 2..6) - Long Hall (x 24..36, z 9..97) - end gate - the desk with the lever (z 100..114)
 *   left of the hall:  Glass Room, Low Room, Yard      right: Tank, Garden, Treasury      (30 blocks each)
 * </pre>
 * Rooms open one after the other: solving a room's lock opens the next one, the fifth opens the desk.
 */
public final class SanctuaryPlan {
    public static final int W = 61, H = 12, D = 118, WALK = 2, TOP = 10;
    public static final int GLASS = 0, TANK = 1, LOW = 2, GARDEN = 3, YARD = 4, TREASURY = 5, HALL = 6, DESK = 7, ROOMS = 8;
    public static final int LOCKS = 5;

    /** A glass cell: its room, the floor cell in the middle, its front blocks (opened by the lever) and where it looks. */
    public record Cell(int room, BlockPos mid, List<BlockPos> front, Direction look, String species) {}

    /** Species per room, in cell order (story/v2/5_SANCTUARY.md). */
    public static final String[][] SPECIES = {
            {"altaria", "pidgeot", "noctowl", "swellow", "hawlucha", "braviary", "talonflame", "corviknight", "butterfree", "beautifly", "masquerain", "heracross", "volcarona", "scizor", "drifblim", "tropius"},
            {"gyarados", "milotic", "lapras", "starmie", "kingdra", "gorebyss", "azumarill", "lanturn", "mantine", "politoed", "clawitzer", "walrein", "toxapex", "primarina", "greninja", "inteleon"},
            {"metagross", "steelix", "aggron", "weavile", "mismagius", "spiritomb", "chandelure", "armaldo", "cradily", "aegislash", "dhelmise", "malamar", "sableye", "corsola", "bellibolt", "lycanroc"},
            {"gardevoir", "gallade", "roserade", "lilligant", "whimsicott", "florges", "lurantis", "serperior", "alakazam", "reuniclus", "grimmsnarl", "vileplume", "decidueye", "venusaur", "sceptile", "bellossom"},
            {"charizard", "dragonite", "salamence", "kommoo", "haxorus", "hydreigon", "goodra", "dragalge", "flygon", "noivern", "druddigon", "luxray", "ampharos", "nidoqueen", "stantler", "breloom"},
            {},
            {"lopunny", "espeon", "umbreon", "sylveon", "lucario", "houndoom", "vaporeon", "jolteon", "flareon", "rapidash", "furfrou", "arcanine", "absol", "zoroark", "persian", "mightyena"},
            {"krabby", "ninetales", "ponyta", "growlithe"}};

    private final BlockState[] b = new BlockState[W * H * D];
    public final List<Cell> cells = new ArrayList<>();
    /** Room doors (0..5) and the desk's gate (index 6): closed with gate blocks. */
    public final List<List<BlockPos>> doors = new ArrayList<>();
    public final List<BlockPos> chests = new ArrayList<>();
    public final List<BlockPos> hints = new ArrayList<>(); // lectern per lock room
    public final List<BlockPos> seals = new ArrayList<>(); // lamp per lock over the desk's gate
    public final List<BlockPos> plates = new ArrayList<>(); // the wall of legends
    // lock 0: buttons in the order they must be pressed (one to four candles)
    public final List<BlockPos> candleButtons = new ArrayList<>();
    // lock 1: a 3x3 wall of bulbs
    public final List<BlockPos> bulbs = new ArrayList<>();
    // lock 2: the floor grid and the path (grid index = row * LOW_W + column)
    public static final int LOW_W = 15, LOW_D = 9;
    public final BlockPos lowOrigin, lowStart;
    public final List<Integer> path = new ArrayList<>();
    // lock 3: four singing bulbs and the button that plays the tune
    public final List<BlockPos> tones = new ArrayList<>();
    public final BlockPos toneStart, guard, lever, entry;

    private static BlockPos at(int x, int y, int z) { return new BlockPos(x, y, z); }

    private int i(int x, int y, int z) { return (y * D + z) * W + x; }

    public BlockState get(int x, int y, int z) { return b[i(x, y, z)]; }

    private void set(int x, int y, int z, BlockState s) {
        if (x >= 0 && y >= 0 && z >= 0 && x < W && y < H && z < D) b[i(x, y, z)] = s;
    }

    private void set(BlockPos p, BlockState s) { set(p.getX(), p.getY(), p.getZ(), s); }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) set(x, y, z, s);
    }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), SHELL = Blocks.POLISHED_DEEPSLATE.defaultBlockState(),
            LAMP = Blocks.SEA_LANTERN.defaultBlockState(), PANE = Blocks.GLASS.defaultBlockState();

    /** Floor, trim and wall of a room. */
    private static BlockState[] style(int room) {
        return switch (room) {
            case GLASS -> st(Blocks.SMOOTH_QUARTZ, Blocks.LIGHT_BLUE_TERRACOTTA, Blocks.QUARTZ_BRICKS);
            case TANK -> st(Blocks.PRISMARINE_BRICKS, Blocks.DARK_PRISMARINE, Blocks.PRISMARINE);
            case LOW -> st(Blocks.DEEPSLATE_TILES, Blocks.POLISHED_BLACKSTONE, Blocks.DEEPSLATE_BRICKS);
            case GARDEN -> st(Blocks.MOSS_BLOCK, Blocks.STRIPPED_OAK_WOOD, Blocks.MOSSY_STONE_BRICKS);
            case YARD -> st(Blocks.CUT_SANDSTONE, Blocks.RED_TERRACOTTA, Blocks.SMOOTH_SANDSTONE);
            case TREASURY -> st(Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.GOLD_BLOCK, Blocks.GILDED_BLACKSTONE);
            case DESK -> st(Blocks.DARK_OAK_PLANKS, Blocks.STRIPPED_DARK_OAK_WOOD, Blocks.SMOOTH_QUARTZ);
            default -> st(Blocks.POLISHED_ANDESITE, Blocks.SMOOTH_QUARTZ, Blocks.CALCITE);
        };
    }

    private static BlockState[] st(Block a, Block b, Block c) {
        return new BlockState[]{a.defaultBlockState(), b.defaultBlockState(), c.defaultBlockState()};
    }

    public SanctuaryPlan(long seed) {
        Random r = new Random(seed ^ 0x5A9C_7A2BL);
        java.util.Arrays.fill(b, SHELL);
        for (int n = 0; n < 7; n++) doors.add(new ArrayList<>());

        // the Long Hall
        BlockState[] h = style(HALL);
        carve(24, 9, 36, 97, h);
        fill(29, 1, 9, 31, 1, 97, Blocks.RED_CONCRETE.defaultBlockState());
        for (int z = 12; z < 97; z += 8) {
            set(30, TOP + 1, z, LAMP);
            set(30, TOP - 1, z, glow(12));
        }
        int[] hz = {10, 14, 30, 34, 44, 60, 70, 90};
        for (int n = 0; n < 8; n++) {
            cell(HALL, 24, hz[n], Direction.EAST, h, n * 2);
            cell(HALL, 34, hz[n], Direction.WEST, h, n * 2 + 1);
        }

        // the six rooms: left z 9 / 39 / 69 = Glass, Low, Yard; right = Tank, Garden, Treasury
        int[][] at = {{2, 9}, {38, 9}, {2, 39}, {38, 39}, {2, 69}, {38, 69}};
        for (int room = 0; room < 6; room++) room(room, at[room][0], at[room][1]);

        // stair foot and the way into the hall
        fill(28, WALK, 2, 32, TOP, 6, AIR);
        fill(29, 1, 2, 31, 1, 8, Blocks.RED_CONCRETE.defaultBlockState());
        fill(29, WALK, 7, 31, WALK + 3, 8, AIR);
        entry = at(30, WALK, 6);

        // the desk
        BlockState[] d = style(DESK);
        carve(18, 100, 42, 114, d);
        for (int x = 22; x <= 38; x += 8) for (int z = 103; z <= 111; z += 8) {
            set(x, TOP + 1, z, LAMP);
            set(x, TOP - 3, z, glow(13));
        }
        for (int x = 29; x <= 31; x++) for (int y = WALK; y <= WALK + 3; y++) for (int z = 98; z <= 99; z++) gate(6, x, y, z);
        cell(DESK, 18, 101, Direction.EAST, d, 0);
        cell(DESK, 18, 105, Direction.EAST, d, 1);
        cell(DESK, 40, 101, Direction.WEST, d, 2);
        cell(DESK, 40, 105, Direction.WEST, d, 3);
        for (int k = 0; k < LOCKS; k++) {
            seals.add(at(28 + k, WALK + 5, 98));
            set(28 + k, WALK + 5, 98, Blocks.WAXED_COPPER_BULB.defaultBlockState());
            set(28 + k, WALK + 5, 97, AIR);
        }
        fill(28, WALK, 109, 32, WALK, 109, Blocks.DARK_OAK_PLANKS.defaultBlockState());
        set(28, WALK + 1, 109, Blocks.LANTERN.defaultBlockState());
        set(30, WALK, 110, Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
        set(30, 1, 104, Blocks.GOLD_BLOCK.defaultBlockState());
        set(30, WALK, 104, Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState());
        lever = at(30, WALK + 1, 104);
        set(lever, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR).setValue(LeverBlock.FACING, Direction.NORTH));
        // the wall of plates nobody ever stood behind
        for (int n = 0; n < Math.min(36, dev.tcgshop.story.Legends.GROUPS.size()); n++) {
            BlockPos p = at(21 + (n % 18), WALK + 4 - (n / 18) * 2, 114);
            plates.add(p);
            set(p, Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.NORTH));
        }

        // ---------------------------------------------------------------- the locks
        // 0 Glass Room: four plinths with one to four candles and a button each
        int gx = at[GLASS][0], gz = at[GLASS][1];
        List<Integer> order = new ArrayList<>(List.of(0, 1, 2, 3));
        java.util.Collections.shuffle(order, r);
        BlockPos[] byCandles = new BlockPos[4];
        for (int k = 0; k < 4; k++) {
            int x = gx + 6 + (k % 2) * 8, z = gz + 9 + (k / 2) * 8, n = order.get(k) + 1;
            set(x, WALK, z, Blocks.QUARTZ_PILLAR.defaultBlockState());
            set(x, WALK + 1, z, Blocks.WHITE_CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, n).setValue(CandleBlock.LIT, true));
            byCandles[n - 1] = at(x, WALK, z - 1);
            set(x, WALK, z - 1, Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.WALL).setValue(ButtonBlock.FACING, Direction.NORTH));
        }
        candleButtons.addAll(List.of(byCandles));

        // 1 Tank: nine bulbs on a slab of stone, scrambled with real moves so it can always be solved
        int tx = at[TANK][0] + 9, tz = at[TANK][1] + 13;
        fill(tx - 1, WALK, tz + 1, tx + 3, WALK + 4, tz + 1, Blocks.DARK_PRISMARINE.defaultBlockState());
        boolean[] lit = new boolean[9];
        java.util.Arrays.fill(lit, true);
        List<Integer> moves = new ArrayList<>(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8));
        java.util.Collections.shuffle(moves, r);
        for (int k = 0; k < 4; k++) press(lit, moves.get(k));
        for (int k = 0; k < 9; k++) {
            BlockPos p = at(tx + k % 3, WALK + 1 + k / 3, tz + 1);
            bulbs.add(p);
            set(p, Blocks.WAXED_COPPER_BULB.defaultBlockState().setValue(CopperBulbBlock.LIT, lit[k]));
        }

        // 2 Low Room: a floor that remembers one way across; the ceiling shows it
        int lx = at[LOW][0], lz = at[LOW][1];
        lowOrigin = at(lx + 3, 1, lz + 15);
        lowStart = at(lx + 10, WALK, lz + 8);
        int col = 2 + r.nextInt(LOW_W - 4);
        path.add(col);
        for (int row = 1; row < LOW_D; row++) {
            path.add(row * LOW_W + col);
            if (row % 2 == 1 && row < LOW_D - 1) { // walk sideways on every other row
                int to = r.nextInt(LOW_W), step = Integer.signum(to - col);
                if (step == 0) step = col > LOW_W / 2 ? -1 : 1;
                int n = Math.max(2, Math.abs(to - col));
                for (int k = 0; k < n && col + step >= 0 && col + step < LOW_W; k++) {
                    col += step;
                    path.add(row * LOW_W + col);
                }
            }
        }
        for (int k = 0; k < LOW_W * LOW_D; k++) {
            int x = lowOrigin.getX() + k % LOW_W, z = lowOrigin.getZ() + k / LOW_W;
            set(x, 1, z, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
            set(x, TOP + 1, z, path.contains(k) ? LAMP : Blocks.POLISHED_BLACKSTONE.defaultBlockState());
        }
        int last = path.get(path.size() - 1);
        set(lowOrigin.getX() + last % LOW_W, 1, lowOrigin.getZ() + last / LOW_W, Blocks.GOLD_BLOCK.defaultBlockState());

        // 3 Garden: four bulbs that sing
        int ax = at[GARDEN][0], az = at[GARDEN][1];
        for (int k = 0; k < 4; k++) {
            BlockPos p = at(ax + 4 + k * 4, WALK + 1, az + 16);
            set(p.below(), Blocks.STRIPPED_OAK_WOOD.defaultBlockState());
            set(p, Blocks.WAXED_COPPER_BULB.defaultBlockState());
            tones.add(p);
        }
        set(ax + 10, WALK, az + 10, Blocks.STRIPPED_OAK_WOOD.defaultBlockState());
        toneStart = at(ax + 10, WALK + 1, az + 10);
        set(toneStart, Blocks.OAK_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.FLOOR));
        for (int k = 0; k < 10; k++) {
            int x = ax + 4 + r.nextInt(13), z = az + 19 + r.nextInt(4);
            set(x, WALK, z, (k % 2 == 0 ? Blocks.FLOWERING_AZALEA : Blocks.AZALEA).defaultBlockState());
        }

        // 4 Yard: the last guard stands here
        guard = at(at[YARD][0] + 10, WALK, at[YARD][1] + 16);

        // the Treasury: chests around a gold floor
        int cx = at[TREASURY][0], cz = at[TREASURY][1];
        for (int k = 0; k < 6; k++) chest(cx + 5 + (k % 3) * 5, cz + 9 + (k / 3) * 9, Direction.NORTH);

        // lecterns (Don's notes) and one chest in every lock room
        for (int room = 0; room < LOCKS; room++) {
            boolean left = at[room][0] == 2;
            int x = at[room][0] + (left ? 16 : 4), z = at[room][1] + 11;
            hints.add(at(x, WALK, z));
            set(x, WALK, z, Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.FACING, left ? Direction.EAST : Direction.WEST));
            chest(at[room][0] + (left ? 4 : 16), at[room][1] + 5, left ? Direction.EAST : Direction.WEST);
        }
        chest(26, 112, Direction.NORTH);
        chest(34, 112, Direction.NORTH);
    }

    /** One move of the bulb wall: the bulb and its neighbours change. */
    public static void press(boolean[] lit, int k) {
        int x = k % 3, y = k / 3;
        int[][] n = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : n) {
            int a = x + d[0], c = y + d[1];
            if (a >= 0 && a < 3 && c >= 0 && c < 3) lit[c * 3 + a] = !lit[c * 3 + a];
        }
    }

    private void chest(int x, int z, Direction f) {
        chests.add(at(x, WALK, z));
        set(x, WALK, z, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, f));
    }

    private void gate(int door, int x, int y, int z) {
        doors.get(door).add(at(x, y, z));
        set(x, y, z, TowerBlocks.GATE.defaultBlockState());
    }

    private void carve(int x0, int z0, int x1, int z1, BlockState[] s) {
        fill(x0 - 1, 1, z0 - 1, x1 + 1, TOP, z1 + 1, s[2]);
        fill(x0, 1, z0, x1, 1, z1, s[0]);
        fill(x0, WALK, z0, x1, TOP, z1, AIR);
    }

    /** A side room 21 x 27 with sixteen cells (the Treasury has none) and its door to the hall. */
    private void room(int room, int x0, int z0) {
        BlockState[] s = style(room);
        carve(x0, z0, x0 + 20, z0 + 26, s);
        for (int x = x0 + 5; x <= x0 + 15; x += 5) for (int z = z0 + 6; z <= z0 + 20; z += 7) {
            if (room != LOW || z < z0 + 14) set(x, TOP + 1, z, LAMP);
            set(x, TOP - 4, z, glow(room == LOW ? 8 : 14));
        }
        boolean left = x0 < 24;
        int wall = left ? x0 + 21 : x0 - 1;
        for (int y = WALK; y <= WALK + 3; y++) for (int z = z0 + 12; z <= z0 + 14; z++) gate(room, wall, y, z);
        if (room == TREASURY) return;
        int n = 0;
        for (int k = 0; k < 5; k++) {
            cell(room, x0 + 1 + k * 4, z0, Direction.SOUTH, s, n++);
            cell(room, x0 + 1 + k * 4, z0 + 24, Direction.NORTH, s, n++);
        }
        for (int k = 0; k < 4; k++) cell(room, left ? x0 : x0 + 18, z0 + 6 + k * 4, left ? Direction.EAST : Direction.WEST, s, n++);
        cell(room, left ? x0 + 18 : x0, z0 + 6, left ? Direction.WEST : Direction.EAST, s, n++);
        cell(room, left ? x0 + 18 : x0, z0 + 18, left ? Direction.WEST : Direction.EAST, s, n);
    }

    /** A 3x3 cell with its corner at x, z: walls around it, a lamp in the ceiling and a glass front. */
    private void cell(int room, int x, int z, Direction look, BlockState[] s, int index) {
        for (int y = WALK; y <= TOP; y++) for (int a = -1; a <= 3; a++) for (int c = -1; c <= 3; c++) {
            boolean in = a >= 0 && a < 3 && c >= 0 && c < 3;
            if (in && y <= WALK + 4) continue;
            // the walls only go as far as the front of the cell
            if (!in && (look == Direction.EAST && a == 3 || look == Direction.WEST && a == -1 || look == Direction.SOUTH && c == 3 || look == Direction.NORTH && c == -1)) continue;
            BlockState old = x + a >= 0 && z + c >= 0 && x + a < W && z + c < D ? get(x + a, y, z + c) : SHELL;
            if (old.isAir()) set(x + a, y, z + c, s[1]);
        }
        fill(x, 1, z, x + 2, 1, z + 2, s[0]);
        set(x + 1, WALK + 5, z + 1, LAMP);
        List<BlockPos> front = new ArrayList<>();
        for (int k = 0; k < 3; k++) for (int y = WALK; y <= WALK + 4; y++) {
            BlockPos p = switch (look) {
                case EAST -> at(x + 2, y, z + k);
                case WEST -> at(x, y, z + k);
                case SOUTH -> at(x + k, y, z + 2);
                default -> at(x + k, y, z);
            };
            front.add(p);
            set(p, PANE);
        }
        cells.add(new Cell(room, at(x + 1, WALK, z + 1), List.copyOf(front), look, SPECIES[room][index]));
    }

    /** Light without a block to see: the lamps alone leave the floor too dark. */
    private static BlockState glow(int level) {
        return Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, level);
    }
}
