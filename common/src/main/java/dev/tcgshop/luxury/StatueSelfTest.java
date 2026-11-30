package dev.tcgshop.luxury;

import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.luxury.house.MansionService;
import dev.tcgshop.shop.ShopCoreSelfTest;
import dev.tcgshop.shop.DecorScore;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.shop.ShopSeats;
import dev.tcgshop.shop.ShopTier;
import dev.tcgshop.shop.ShopZones;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * 1.2 (C5 statue overhaul) selftest "statues", on a floating floor above spawn (everything is removed again):
 *  · sizes: every tier strictly bigger than the one before (footprint and/or height), 2 up to 6 blocks tall, 1x1 up
 *    to 5x5, the footprint inside its box with the base at the bottom centre, collision in every cell;
 *  · assets: every state of every statue, piece and legacy part block has a blockstate variant whose model exists,
 *    every texture those models use exists (animated ones with their .mcmeta), every element inside -16..32, item models;
 *  · placement from the item (real BlockItem path) as one multiblock: every cell is a piece that knows its base;
 *    the refusals: a block in any cell (top and outer corner), the build height, someone else's shop over one cell,
 *    a customer standing in a cell;
 *  · all 4 facings (rotated footprints), breaking by the top piece, an outer piece or the base: the whole statue goes
 *    and drops exactly one statue item;
 *  · old saves: block data without the new LEGACY value decodes as a legacy statue (both NBT paths), old parts decode,
 *    a legacy statue works as before (old shapes, parts, breaks as one unit), the mansion's way of placing statues,
 *    a legacy statue can't be rebuilt while its new footprint is blocked and is rebuilt in place (no drop) once free;
 *  · bonuses: decor points / best statue tier of a shop count a big statue once (never its pieces), the shop's statue
 *    list holds only the base, and a statue-pack drop spot lands outside the footprint;
 *  · hazards: every statue block is solid for fluids (water/lava can't wash a thin piece away and take the statue with
 *    it) and wither / dragon immune;
 *  · structure pastes: every tier mirrored both ways (and pasted piece by piece, base last) is repaired by its base
 *    into a complete statue, with no drop;
 *  · legacy rebuild as a player: a block in hand passes, a plain right-click only hints, sneak + right-click is refused
 *    outside the player's own place and for another player in their shop, and rebuilds in the player's own shop;
 *  · the mansion's pre-build check sees a statue whose base is outside the box but a piece (or a legacy part) is inside.
 */
public final class StatueSelfTest {
    private StatueSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException(what);
    }

    public static void run(ServerLevel w, BlockPos near) {
        List<String> out = new ArrayList<>();
        out.add(sizeChecks());
        out.add(assetChecks());
        out.add(legacyDecode(w));
        out.add(hazardChecks());
        BlockPos origin = near.offset(0, 112, 0);
        List<Entity> spawned = new ArrayList<>();
        try {
            check(ShopZones.get(w).at(origin) == null, "the test area is inside a shop");
            int broken = 0;
            for (StatueTier t : StatueTier.values()) {
                reset(w, origin);
                placeFromItem(w, origin, t, spawned);
                for (Direction f : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
                    reset(w, origin);
                    broken += placeAndBreak(w, origin, t, f);
                }
                reset(w, origin);
                legacyStatue(w, origin, t);
            }
            out.add("placement + refusals + 4 facings OK (" + broken + " breaks, one item each)");
            out.add(mirrorChecks(w, origin));
            reset(w, origin);
            out.add(rebuildAsPlayer(w, origin));
            reset(w, origin);
            out.add(mansionCheck(w, origin));
            reset(w, origin);
            out.add(bonusChecks(w, origin, spawned));
        } finally {
            for (Entity e : spawned) if (!e.isRemoved()) e.discard();
            reset(w, origin);
            for (int dx = -R; dx <= R; dx++)
                for (int dz = -R; dz <= R; dz++) w.setBlock(origin.offset(dx, -1, dz), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        TcgShop.LOGGER.info("[selftest] statues: {}", String.join("; ", out));
    }

    // ------------------------------------------------------------------ sizes

    private static String sizeChecks() {
        StringBuilder sb = new StringBuilder();
        StatueTier prev = null;
        for (StatueTier t : StatueTier.values()) {
            check(t.heightBlocks() >= 2 && t.heightBlocks() <= 6 && t.radius() >= 0 && t.radius() <= 2, t + ": size out of range");
            if (prev != null) {
                check(t.width() >= prev.width() && t.heightBlocks() >= prev.heightBlocks()
                        && (t.width() > prev.width() || t.heightBlocks() > prev.heightBlocks()) && t.cellCount() > prev.cellCount(),
                        t + " is not bigger than " + prev);
            }
            prev = t;
            BlockPos o = t.cellOffset(0, Direction.NORTH);
            check(o.equals(BlockPos.ZERO), t + ": cell 0 is not the base");
            Set<BlockPos> seen = new HashSet<>();
            int top = 0;
            for (int c = 0; c < t.cellCount(); c++) {
                BlockPos p = t.cellOffset(c, Direction.NORTH);
                check(seen.add(p), t + ": duplicate cell " + p);
                check(Math.abs(p.getX()) <= t.radius() && Math.abs(p.getZ()) <= t.radius() && p.getY() >= 0 && p.getY() < t.heightBlocks(),
                        t + ": cell " + p + " outside the footprint");
                check(!t.cellShape(c, Direction.NORTH).isEmpty(), t + ": cell " + c + " has no shape");
                top = Math.max(top, p.getY());
                // rotating the cell keeps it a cell of the rotated footprint (same set for all facings)
                BlockPos e = t.cellOffset(c, Direction.EAST);
                check(e.getX() == -p.getZ() && e.getZ() == p.getX() && e.getY() == p.getY(), t + ": east rotation of cell " + c);
                check(t.cellOffset(c, Direction.WEST).equals(new BlockPos(p.getZ(), p.getY(), -p.getX())), t + ": west rotation");
            }
            check(top == t.heightBlocks() - 1, t + ": the top cell is at " + top + " (height " + t.heightBlocks() + ")");
            // the bottom of the wide tiers is the full stepped base
            if (t.radius() > 0)
                for (int dx = -t.radius(); dx <= t.radius(); dx++)
                    for (int dz = -t.radius(); dz <= t.radius(); dz++)
                        check(seen.contains(new BlockPos(dx, 0, dz)), t + ": the base step misses " + dx + "," + dz);
            sb.append(t.key).append(' ').append(t.width()).append('x').append(t.width()).append('x').append(t.heightBlocks())
                    .append('(').append(t.cellCount()).append(") ");
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------------ assets

    private static String assetChecks() {
        ClassLoader cl = StatueSelfTest.class.getClassLoader();
        if (cl.getResource("assets/tcgshop/blockstates/statue_part.json") == null) return "assets not on the classpath (skipped)";
        int states = 0, elements = 0;
        Set<String> models = new HashSet<>();
        List<Block> blocks = new ArrayList<>(LuxuryBlocks.BLOCKS.values());
        blocks.addAll(LuxuryBlocks.PIECES.values());
        blocks.add(LuxuryBlocks.STATUE_PART);
        for (Block b : blocks) {
            String id = BuiltInRegistries.BLOCK.getKey(b).getPath();
            var variants = json(cl, "assets/tcgshop/blockstates/" + id + ".json").getAsJsonObject("variants");
            List<Map<String, String>> keys = new ArrayList<>();
            List<String> targets = new ArrayList<>();
            for (var e : variants.entrySet()) {
                Map<String, String> kv = new HashMap<>();
                for (String part : e.getKey().split(",")) {
                    String[] p = part.split("=");
                    kv.put(p[0], p[1]);
                }
                keys.add(kv);
                targets.add(e.getValue().getAsJsonObject().get("model").getAsString());
            }
            for (BlockState s : b.getStateDefinition().getPossibleStates()) {
                Map<String, String> sv = new HashMap<>();
                for (Property<?> pr : s.getProperties()) sv.put(pr.getName(), valueName(s, pr));
                int hit = -1;
                for (int i = 0; i < keys.size() && hit < 0; i++) {
                    boolean all = keys.get(i).size() == sv.size();
                    for (var kv : keys.get(i).entrySet()) if (!kv.getValue().equals(sv.get(kv.getKey()))) { all = false; break; }
                    if (all) hit = i;
                }
                check(hit >= 0, id + ": no blockstate variant for " + sv);
                String m = targets.get(hit);
                if (b instanceof StatueBlock) check(m.endsWith("_legacy") == StatueBlock.isLegacy(s), id + ": wrong model " + m + " for " + sv);
                models.add(m);
                states++;
            }
        }
        for (StatueTier t : StatueTier.values()) {
            models.add("tcgshop:item/" + t.blockName());
            // every real cell has its own model; the base cell draws something
            for (int c = 0; c < t.cellCount(); c++) check(cl.getResource("assets/tcgshop/models/block/statue/" + t.key + "_c" + c + ".json") != null, t + ": no model for cell " + c);
            check(json(cl, "assets/tcgshop/models/block/statue/" + t.key + "_c0.json").has("elements"), t + ": the base cell draws nothing");
        }
        int textures = 0;
        for (String m : models) {
            var mo = json(cl, "assets/tcgshop/models/" + m.substring("tcgshop:".length()) + ".json");
            if (mo.has("textures"))
                for (var t : mo.getAsJsonObject("textures").entrySet()) {
                    String tex = t.getValue().getAsString();
                    if (tex.startsWith("#")) continue;
                    String path = "assets/tcgshop/textures/" + tex.substring("tcgshop:".length()) + ".png";
                    check(cl.getResource(path) != null, m + ": missing texture " + tex);
                    if (tex.contains("glow") || tex.contains("flame")) check(cl.getResource(path + ".mcmeta") != null, tex + ": animated texture without .mcmeta");
                    textures++;
                }
            if (mo.has("elements"))
                for (var el : mo.getAsJsonArray("elements")) {
                    for (String k : new String[]{"from", "to"})
                        for (var v : el.getAsJsonObject().getAsJsonArray(k)) {
                            double d = v.getAsDouble();
                            check(d >= -16 && d <= 32, m + ": element outside -16..32");
                        }
                    elements++;
                }
        }
        return states + " states, " + models.size() + " models (" + elements + " elements), " + textures + " texture uses";
    }

    private static <T extends Comparable<T>> String valueName(BlockState s, Property<T> p) {
        return p.getName(s.getValue(p));
    }

    private static com.google.gson.JsonObject json(ClassLoader cl, String path) {
        try (var in = cl.getResourceAsStream(path)) {
            check(in != null, "missing " + path);
            return com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(path + ": " + e);
        }
    }

    // ------------------------------------------------------------------ old saves: decoding

    private static String legacyDecode(ServerLevel w) {
        var blocks = w.holderLookup(Registries.BLOCK);
        int n = 0;
        for (StatueTier t : StatueTier.values()) {
            CompoundTag tag = new CompoundTag();
            tag.putString("Name", TcgShop.MOD_ID + ":" + t.blockName());
            CompoundTag props = new CompoundTag();
            props.putString("facing", "east"); // a pre-1.2 save: no "legacy" value
            tag.put("Properties", props);
            BlockState a = NbtUtils.readBlockState(blocks, tag);
            BlockState b = BlockState.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow(); // the chunk palette path
            for (BlockState s : new BlockState[]{a, b}) {
                check(s.getBlock() == LuxuryBlocks.BLOCKS.get(t), t + ": old data decoded as " + s);
                check(StatueBlock.isLegacy(s) && s.getValue(StatueBlock.FACING) == Direction.EAST, t + ": old data must decode as a legacy statue: " + s);
            }
            n++;
        }
        CompoundTag part = new CompoundTag();
        part.putString("Name", TcgShop.MOD_ID + ":statue_part");
        CompoundTag pp = new CompoundTag();
        pp.putString("facing", "south");
        pp.putString("level", "2");
        pp.putString("tier", "7");
        part.put("Properties", pp);
        BlockState ps = NbtUtils.readBlockState(blocks, part);
        check(ps.is(LuxuryBlocks.STATUE_PART) && ps.getValue(StatuePartBlock.LEVEL) == 2 && ps.getValue(StatuePartBlock.TIER) == 7
                && ps.getValue(StatuePartBlock.FACING) == Direction.SOUTH, "an old statue part decoded as " + ps);
        // a full-size statue round-trips (the new value is saved)
        BlockState full = LuxuryBlocks.BLOCKS.get(StatueTier.GOLD).defaultBlockState().setValue(StatueBlock.LEGACY, false).setValue(StatueBlock.FACING, Direction.WEST);
        check(NbtUtils.readBlockState(blocks, NbtUtils.writeBlockState(full)) == full, "a full-size statue does not survive saving");
        StatuePieceBlock pb = LuxuryBlocks.PIECES.get(StatueTier.MASTERBALL);
        BlockState piece = pb.state(Direction.EAST, StatueTier.MASTERBALL.cellCount() - 1);
        check(NbtUtils.readBlockState(blocks, NbtUtils.writeBlockState(piece)) == piece, "a statue piece does not survive saving");
        return n + " old statues + old part decode as legacy";
    }

    // ------------------------------------------------------------------ placement

    private static final int R = 7, UP = 8;

    private static void reset(ServerLevel w, BlockPos o) {
        for (int dy = UP; dy >= 0; dy--)
            for (int dx = -R; dx <= R; dx++)
                for (int dz = -R; dz <= R; dz++) w.setBlock(o.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 2 | 16);
        for (int dx = -R; dx <= R; dx++)
            for (int dz = -R; dz <= R; dz++) w.setBlock(o.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 2 | 16);
        for (ItemEntity e : w.getEntitiesOfClass(ItemEntity.class, area(o))) e.discard();
    }

    private static AABB area(BlockPos o) {
        return new AABB(o.getX() - R - 2, o.getY() - 2, o.getZ() - R - 2, o.getX() + R + 3, o.getY() + UP + 3, o.getZ() + R + 3);
    }

    private static int drops(ServerLevel w, BlockPos o, StatueTier t) {
        int n = 0;
        for (ItemEntity e : w.getEntitiesOfClass(ItemEntity.class, area(o))) {
            if (e.getItem().is(LuxuryBlocks.item(t))) n += e.getItem().getCount();
            else check(false, t + ": unexpected drop " + e.getItem());
            e.discard();
        }
        return n;
    }

    /** Every footprint cell holds the right block, and nothing else of the statue is in the area. */
    private static void checkPlaced(ServerLevel w, BlockPos base, StatueTier t, Direction f) {
        BlockState bs = w.getBlockState(base);
        check(bs.is(LuxuryBlocks.BLOCKS.get(t)) && !StatueBlock.isLegacy(bs) && bs.getValue(StatueBlock.FACING) == f, t + " " + f + ": base is " + bs);
        StatuePieceBlock pb = LuxuryBlocks.PIECES.get(t);
        Set<BlockPos> cells = new HashSet<>();
        for (int c = 0; c < t.cellCount(); c++) {
            BlockPos p = base.offset(t.cellOffset(c, f));
            cells.add(p);
            BlockState s = w.getBlockState(p);
            if (c > 0) {
                check(s.is(pb) && pb.cell(s) == c && s.getValue(StatuePieceBlock.FACING) == f, t + " " + f + ": cell " + c + " holds " + s);
                check(DecorScore.points(BuiltInRegistries.BLOCK.getKey(s.getBlock())) == 0, t + ": pieces must not be decoration");
            }
            check(base.equals(StatueBlock.baseOf(w, p, s)), t + " " + f + ": cell " + c + " does not know its base");
            check(!s.getShape(w, p).isEmpty() && !s.getCollisionShape(w, p, CollisionContext.empty()).isEmpty(), t + " " + f + ": cell " + c + " has no shape");
        }
        for (int dy = 0; dy <= UP; dy++)
            for (int dx = -R; dx <= R; dx++)
                for (int dz = -R; dz <= R; dz++) {
                    BlockPos p = base.offset(dx, dy, dz);
                    BlockState s = w.getBlockState(p);
                    if (!s.isAir() && !s.is(Blocks.STONE)) check(cells.contains(p), t + " " + f + ": stray block " + s + " at " + p);
                }
    }

    private static int placeAndBreak(ServerLevel w, BlockPos base, StatueTier t, Direction f) {
        StatueBlock b = LuxuryBlocks.BLOCKS.get(t);
        check(StatueBlock.problem(w, base, f, t, null, null, false) == null, t + " " + f + ": no room on an empty floor?");
        BlockState st = b.defaultBlockState().setValue(StatueBlock.FACING, f).setValue(StatueBlock.LEGACY, false);
        w.setBlockAndUpdate(base, st);
        b.setPlacedBy(w, base, st, null, ItemStack.EMPTY);
        checkPlaced(w, base, t, f);
        // break: NORTH by its top piece, EAST by an outer bottom piece, SOUTH by the base, WEST by a middle piece
        int last = t.cellCount() - 1;
        int cell = switch (f) {
            case NORTH -> last;
            case EAST -> outerBottom(t);
            case SOUTH -> 0;
            default -> Math.max(1, last / 2);
        };
        BlockPos at = base.offset(t.cellOffset(cell, f));
        w.destroyBlock(at, true);
        for (int c = 0; c < t.cellCount(); c++)
            check(w.getBlockState(base.offset(t.cellOffset(c, f))).isAir(), t + " " + f + ": cell " + c + " left after breaking cell " + cell);
        check(drops(w, base, t) == 1, t + " " + f + ": breaking cell " + cell + " must drop exactly one statue");
        return 1;
    }

    private static int outerBottom(StatueTier t) {
        int best = t.cellCount() - 1, far = -1;
        for (int c = 1; c < t.cellCount(); c++) {
            BlockPos p = t.cellOffset(c, Direction.NORTH);
            int d = Math.abs(p.getX()) + Math.abs(p.getZ());
            if (p.getY() == 0 && d > far) { far = d; best = c; }
        }
        return best;
    }

    private static InteractionResult useItem(ServerLevel w, BlockPos base, StatueTier t) {
        ItemStack stack = new ItemStack(LuxuryBlocks.item(t));
        BlockPlaceContext ctx = new BlockPlaceContext(w, null, InteractionHand.MAIN_HAND, stack,
                new BlockHitResult(Vec3.atCenterOf(base.below()).add(0, 0.5, 0), Direction.UP, base.below(), false));
        return ((BlockItem) stack.getItem()).place(ctx);
    }

    /** The real item path (no player: the statue faces south) and its refusals. */
    private static void placeFromItem(ServerLevel w, BlockPos base, StatueTier t, List<Entity> spawned) {
        Direction f = Direction.SOUTH; // no player: the context says north, the statue faces the "player"
        int last = t.cellCount() - 1;
        // a block in the top cell, then in an outer bottom cell
        for (int cell : new int[]{last, outerBottom(t)}) {
            BlockPos q = base.offset(t.cellOffset(cell, f));
            w.setBlock(q, Blocks.STONE.defaultBlockState(), 2 | 16);
            check(StatueBlock.problem(w, base, f, t, null, null, false) == StatueBlock.Problem.BLOCKED, t + ": a block in cell " + cell + " was not seen");
            check(!useItem(w, base, t).consumesAction() && w.getBlockState(base).isAir(), t + ": placed over a block in cell " + cell);
            w.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        // the build height
        BlockPos high = new BlockPos(base.getX(), w.getMaxBuildHeight() - 1, base.getZ());
        check(StatueBlock.problem(w, high, f, t, null, null, false) == StatueBlock.Problem.HEIGHT, t + ": the build height was not seen");
        // someone else's shop over one outer cell only
        BlockPos far = base.offset(t.cellOffset(outerBottom(t), f));
        ShopZones.Zone zone = new ShopZones.Zone(UUID.randomUUID(), UUID.randomUUID(), "selftest-statues", far.offset(0, 0, 0), ShopTier.WOOD.rank());
        ShopZones.get(w).add(zone);
        try {
            check(StatueBlock.problem(w, base, f, t, null, null, false) == StatueBlock.Problem.ZONE, t + ": someone else's shop over a cell was not seen");
            check(StatueProtection.blockingStatue(w, null, base, t, f) == zone, t + ": the zone check missed the shop");
            check(!useItem(w, base, t).consumesAction() && w.getBlockState(base).isAir(), t + ": placed into someone else's shop");
        } finally {
            ShopZones.get(w).remove(zone);
        }
        // a customer standing in an upper (or outer) cell
        CustomerEntity c = TcgEntities.CUSTOMER.create(w);
        check(c != null, "no customer type");
        BlockPos spot = base.offset(t.cellOffset(t.radius() > 0 ? outerBottom(t) : last, f));
        c.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0, 0);
        w.addFreshEntity(c);
        spawned.add(c);
        check(StatueBlock.problem(w, base, f, t, null, null, false) == StatueBlock.Problem.OCCUPIED, t + ": a customer in the footprint was not seen");
        check(!useItem(w, base, t).consumesAction(), t + ": placed on a customer");
        c.discard();
        // free: placed as one multiblock
        InteractionResult r = useItem(w, base, t);
        check(r.consumesAction(), t + ": the item did not place the statue (" + r + ")");
        checkPlaced(w, base, t, f);
        w.destroyBlock(base.offset(t.cellOffset(last, f)), true);
        check(w.getBlockState(base).isAir() && drops(w, base, t) == 1, t + ": item-placed statue did not break as one unit");
    }

    // ------------------------------------------------------------------ old saves: behaviour and rebuild

    private static void legacyStatue(ServerLevel w, BlockPos base, StatueTier t) {
        StatueBlock b = LuxuryBlocks.BLOCKS.get(t);
        Direction f = Direction.EAST;
        // like a pre-1.2 world: the base without the new value and its old parts above
        BlockState old = b.defaultBlockState().setValue(StatueBlock.FACING, f);
        check(StatueBlock.isLegacy(old), t + ": the default state must be legacy (old saves)");
        buildLegacy(w, base, t, old);
        check(w.getBlockState(base).getShape(w, base).equals(t.legacyBaseShape(f)), t + ": a legacy statue lost its old shape");
        check(DecorScore.points(BuiltInRegistries.BLOCK.getKey(b)) > 0 && StatueBlock.footprintRadius(old) == 0, t + ": legacy decor / footprint");
        if (t.legacyParts > 0) {
            BlockPos top = base.above(t.legacyParts);
            check(base.equals(StatueBlock.baseOf(w, top, w.getBlockState(top))), t + ": a legacy part does not know its base");
            w.destroyBlock(top, true); // breaks as one unit, like before
            for (int i = 0; i <= t.legacyParts; i++) check(w.getBlockState(base.above(i)).isAir(), t + ": legacy statue left a block at +" + i);
        } else {
            w.destroyBlock(base, true);
            check(w.getBlockState(base).isAir(), t + ": legacy statue not broken");
        }
        check(drops(w, base, t) == 1, t + ": a legacy statue must drop exactly one statue");
        // the mansion places the default state + setPlacedBy: a legacy statue with its parts
        BlockState def = b.defaultBlockState().setValue(StatueBlock.FACING, f);
        w.setBlockAndUpdate(base, def);
        b.setPlacedBy(w, base, def, null, new ItemStack(b));
        for (int i = 1; i <= t.legacyParts; i++)
            check(w.getBlockState(base.above(i)).is(LuxuryBlocks.STATUE_PART), t + ": mansion-style placement lost part " + i);
        // rebuild at full size: refused while a new cell is blocked (nothing changes), then done in place, no drop
        if (t.cellCount() > 1 + t.legacyParts) {
            BlockPos q = base.offset(t.cellOffset(outerBottom(t), f));
            if (t.radius() == 0) q = base.above(t.heightBlocks() - 1);
            w.setBlock(q, Blocks.STONE.defaultBlockState(), 2 | 16);
            check(b.upgradeLegacy(w, base, w.getBlockState(base), null) == StatueBlock.Problem.BLOCKED, t + ": rebuilt over a block");
            check(StatueBlock.isLegacy(w.getBlockState(base)), t + ": a refused rebuild changed the statue");
            for (int i = 1; i <= t.legacyParts; i++) check(w.getBlockState(base.above(i)).is(LuxuryBlocks.STATUE_PART), t + ": a refused rebuild removed part " + i);
            w.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        check(b.upgradeLegacy(w, base, w.getBlockState(base), null) == null, t + ": the legacy statue was not rebuilt");
        checkPlaced(w, base, t, f);
        check(drops(w, base, t) == 0, t + ": rebuilding dropped something");
        w.destroyBlock(base, true);
        check(drops(w, base, t) == 1, t + ": a rebuilt statue must break as one unit");
    }

    private static void buildLegacy(ServerLevel w, BlockPos base, StatueTier t, BlockState old) {
        w.setBlock(base, old, Block.UPDATE_ALL);
        for (int i = 1; i <= t.legacyParts; i++)
            w.setBlock(base.above(i), StatueBlock.partState(t, old.getValue(StatueBlock.FACING), i), Block.UPDATE_ALL);
    }

    // ------------------------------------------------------------------ hazards, structure pastes, rebuild rights

    private static String hazardChecks() {
        List<Block> blocks = new ArrayList<>(LuxuryBlocks.BLOCKS.values());
        blocks.addAll(LuxuryBlocks.PIECES.values());
        blocks.add(LuxuryBlocks.STATUE_PART);
        int states = 0;
        for (Block b : blocks)
            for (BlockState s : b.getStateDefinition().getPossibleStates()) {
                // FlowingFluid.canHoldFluid: a block that doesn't block motion is replaced by flowing water / lava
                check(s.blocksMotion(), s + " can be washed away by fluids");
                check(s.is(BlockTags.WITHER_IMMUNE) && s.is(BlockTags.DRAGON_IMMUNE), s + " is not wither / dragon immune");
                states++;
            }
        return states + " statue block states solid for fluids, wither and dragon immune";
    }

    /** Mirrored (both ways) pastes of every tier, pieces first and base last like a structure, repaired by the base. */
    private static String mirrorChecks(ServerLevel w, BlockPos base) {
        int pastes = 0, fixed = 0;
        for (StatueTier t : StatueTier.values()) {
            StatueBlock b = LuxuryBlocks.BLOCKS.get(t);
            for (Direction f : new Direction[]{Direction.NORTH, Direction.EAST})
                for (Mirror m : new Mirror[]{Mirror.LEFT_RIGHT, Mirror.FRONT_BACK}) {
                    reset(w, base);
                    BlockState st = b.defaultBlockState().setValue(StatueBlock.FACING, f).setValue(StatueBlock.LEGACY, false);
                    w.setBlockAndUpdate(base, st);
                    b.setPlacedBy(w, base, st, null, ItemStack.EMPTY);
                    Direction nf = m.getRotation(f).rotate(f);
                    StatuePieceBlock pb = LuxuryBlocks.PIECES.get(t);
                    List<BlockPos> offsets = new ArrayList<>();
                    List<BlockState> states = new ArrayList<>();
                    for (int c = 0; c < t.cellCount(); c++) {
                        BlockPos o = t.cellOffset(c, f);
                        BlockPos mo = m == Mirror.FRONT_BACK ? new BlockPos(-o.getX(), o.getY(), o.getZ()) : new BlockPos(o.getX(), o.getY(), -o.getZ());
                        BlockState ms = w.getBlockState(base.offset(o)).mirror(m);
                        // a mirrored piece with a twin cell still points at the base
                        if (c > 0 && t.cellAt(mo, nf) > 0)
                            check(pb.basePos(base.offset(mo), ms).equals(base), t + " " + f + " " + m + ": mirrored cell " + c + " lost its base");
                        offsets.add(mo);
                        states.add(ms);
                    }
                    reset(w, base);
                    for (int c = t.cellCount() - 1; c >= 0; c--) w.setBlock(base.offset(offsets.get(c)), states.get(c), Block.UPDATE_CLIENTS);
                    BlockState nb = w.getBlockState(base);
                    check(nb.is(b) && nb.getValue(StatueBlock.FACING) == nf, t + " " + f + " " + m + ": mirrored base is " + nb);
                    check(w.getBlockTicks().hasScheduledTick(base, b), t + " " + f + " " + m + ": a pasted base did not schedule its repair");
                    fixed += b.repair(w, base, nb);
                    checkPlaced(w, base, t, nf);
                    check(drops(w, base, t) == 0, t + " " + f + " " + m + ": the paste or its repair dropped something");
                    w.destroyBlock(base, true);
                    check(drops(w, base, t) == 1, t + " " + f + " " + m + ": a repaired statue must break as one unit");
                    pastes++;
                }
        }
        reset(w, base);
        return pastes + " mirrored pastes repaired (" + fixed + " blocks put right)";
    }

    /** The real right-click path on a legacy statue, as players: who may rebuild it, and the hint. */
    private static String rebuildAsPlayer(ServerLevel w, BlockPos base) {
        StatueTier t = StatueTier.GOLD;
        StatueBlock b = LuxuryBlocks.BLOCKS.get(t);
        Direction f = Direction.EAST;
        ServerPlayer owner = ShopCoreSelfTest.fakePlayer(w, UUID.randomUUID(), "statue-owner");
        ServerPlayer visitor = ShopCoreSelfTest.fakePlayer(w, UUID.randomUUID(), "statue-visitor");
        buildLegacy(w, base, t, b.defaultBlockState().setValue(StatueBlock.FACING, f));
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(base), Direction.UP, base, false);
        // a block in hand: nothing happens (the block can still be placed against the statue)
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE));
        check(w.getBlockState(base).useWithoutItem(w, owner, hit) == InteractionResult.PASS, "a legacy statue swallowed a click with a block in hand");
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        // empty hand, not sneaking: only the hint
        check(w.getBlockState(base).useWithoutItem(w, owner, hit).consumesAction() && StatueBlock.isLegacy(w.getBlockState(base)), "the hint click changed the statue");
        // out in the open nobody owns the place: refused
        owner.setShiftKeyDown(true);
        visitor.setShiftKeyDown(true);
        check(!StatueBlock.mayRebuild(w, owner, base), "anyone may rebuild a legacy statue out in the open");
        w.getBlockState(base).useWithoutItem(w, owner, hit);
        check(StatueBlock.isLegacy(w.getBlockState(base)), "a legacy statue out in the open was rebuilt by a player");
        check(b.upgradeLegacy(w, base, w.getBlockState(base), owner) == StatueBlock.Problem.NOT_OWNER, "rebuild outside the player's place not refused");
        ShopZones.Zone zone = new ShopZones.Zone(UUID.randomUUID(), owner.getUUID(), "statue-owner", base.below(), ShopTier.STONE.rank());
        ShopZones.get(w).add(zone);
        try {
            // someone else in the owner's shop: refused
            w.getBlockState(base).useWithoutItem(w, visitor, hit);
            check(StatueBlock.isLegacy(w.getBlockState(base)), "a visitor rebuilt a statue in someone else's shop");
            // the shop's owner: rebuilt in place, no drop
            check(StatueBlock.mayRebuild(w, owner, base), "the shop owner may not rebuild their statue");
            check(w.getBlockState(base).useWithoutItem(w, owner, hit).consumesAction(), "the owner's rebuild click was not handled");
            checkPlaced(w, base, t, f);
            check(drops(w, base, t) == 0, "the owner's rebuild dropped something");
            // a full-size statue ignores clicks
            check(w.getBlockState(base).useWithoutItem(w, owner, hit) == InteractionResult.PASS, "a full-size statue reacted to a click");
        } finally {
            ShopZones.get(w).remove(zone);
        }
        w.destroyBlock(base, true);
        check(drops(w, base, t) == 1, "the rebuilt statue must break as one unit");
        return "rebuild rights OK (block in hand passes, hint, open ground / visitor refused, shop owner rebuilds)";
    }

    /** MansionService's "statue in the way" check sees pieces and legacy parts whose base is outside the box. */
    private static String mansionCheck(ServerLevel w, BlockPos base) {
        StatueTier t = StatueTier.MASTERBALL;
        StatueBlock b = LuxuryBlocks.BLOCKS.get(t);
        BlockState st = b.defaultBlockState().setValue(StatueBlock.FACING, Direction.NORTH).setValue(StatueBlock.LEGACY, false);
        w.setBlockAndUpdate(base, st);
        b.setPlacedBy(w, base, st, null, ItemStack.EMPTY);
        BlockPos top = base.offset(t.cellOffset(t.cellCount() - 1, Direction.NORTH));
        BlockPos side = base.offset(t.cellOffset(outerBottom(t), Direction.NORTH));
        for (BlockPos p : new BlockPos[]{top, side}) {
            check(!p.equals(base), "test cell is the base");
            BlockPos found = MansionService.findStatue(w.getChunkAt(p), p.getX(), p.getY(), p.getZ(), p.getX(), p.getY(), p.getZ());
            check(base.equals(found), "the mansion check missed a statue piece at " + p + " (found " + found + ")");
        }
        BlockPos clear = base.offset(t.radius() + 1, 0, 0);
        check(MansionService.findStatue(w.getChunkAt(clear), clear.getX(), clear.getY(), clear.getZ(), clear.getX(), clear.getY() + 3, clear.getZ()) == null,
                "the mansion check sees a statue next to the box");
        w.destroyBlock(base, true);
        drops(w, base, t);
        // a legacy statue with only its top part in the box
        StatueTier g = StatueTier.GOLD;
        buildLegacy(w, base, g, LuxuryBlocks.BLOCKS.get(g).defaultBlockState());
        BlockPos part = base.above(g.legacyParts);
        check(base.equals(MansionService.findStatue(w.getChunkAt(part), part.getX(), part.getY(), part.getZ(), part.getX(), part.getY(), part.getZ())),
                "the mansion check missed a legacy statue part");
        w.destroyBlock(base, true);
        drops(w, base, g);
        return "mansion check sees statue pieces and legacy parts";
    }

    // ------------------------------------------------------------------ bonuses

    private static String bonusChecks(ServerLevel w, BlockPos o, List<Entity> spawned) {
        StatueTier t = StatueTier.MASTERBALL;
        StatueBlock b = LuxuryBlocks.BLOCKS.get(t);
        ShopZones.Zone z = new ShopZones.Zone(UUID.randomUUID(), UUID.randomUUID(), "selftest-statues", o.below(), ShopTier.STONE.rank());
        ShopZones.get(w).add(z);
        try {
            BlockState st = b.defaultBlockState().setValue(StatueBlock.FACING, Direction.NORTH).setValue(StatueBlock.LEGACY, false);
            w.setBlockAndUpdate(o, st);
            b.setPlacedBy(w, o, st, null, ItemStack.EMPTY);
            checkPlaced(w, o, t, Direction.NORTH);
            ShopLife.preview(w, z);
            int pts10 = z.factors.getOrDefault("m_decor_pts", 0);
            int expect10 = DecorScore.points(BuiltInRegistries.BLOCK.getKey(b)) * 10;
            check(pts10 == expect10, "a " + t.cellCount() + "-block statue must count once as decor: " + pts10 + " vs " + expect10);
            check(DecorScore.zoneStatue(z) == t.index(), "the shop's best statue tier: " + DecorScore.zoneStatue(z));
            List<BlockPos> statues = ShopSeats.statues(w, z);
            check(statues.size() == 1 && statues.get(0).equals(o), "the shop's statue list must hold only the base: " + statues);
            for (BlockPos d : ShopSeats.decor(w, z)) check(!(w.getBlockState(d).getBlock() instanceof StatuePieceBlock), "a statue piece is listed as decor to look at");
            // a pack drop lands outside the 5x5 footprint, on the customer's side
            CustomerEntity c = TcgEntities.CUSTOMER.create(w);
            check(c != null, "no customer type");
            c.moveTo(o.getX() + 4.5, o.getY(), o.getZ() + 0.5, 0, 0);
            w.addFreshEntity(c);
            spawned.add(c);
            Vec3 at = StatuePacks.dropSpot(w, z, o, StatueBlock.footprintRadius(st), c);
            BlockPos ap = BlockPos.containing(at);
            check(!(w.getBlockState(ap).getBlock() instanceof StatuePieceBlock) && Math.abs(ap.getX() - o.getX()) > t.radius(), "pack drop spot inside the statue: " + ap);
            c.discard();
            return "decor counted once (" + pts10 / 10 + " pts, tier " + DecorScore.zoneStatue(z) + "), statue list = base, pack spot " + (ap.getX() - o.getX()) + " blocks out";
        } finally {
            ShopZones.get(w).remove(z);
        }
    }
}
