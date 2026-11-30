package dev.tcgshop.shop;

import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.entity.TcgEntities;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * 1.2 (C3 + C4) selftest "big_doors", on a floating floor above spawn (everything is removed again). For every
 * storefront shutter (the 3x2 triple door and the 3x4, 3x5, 5x5 and 5x6 ones):
 *  · placement from the item (real BlockItem path) as one multiblock, and the refusals: a block in the way, no floor
 *    under an edge, someone standing there, the build height, someone else's shop;
 *  · every cell knows its main part, only the main part has the animation block entity and drops the item;
 *  · iron-door rules: a door but not a wooden / mob-interactable one, no hand use, an NPC call never opens or closes it;
 *  · the shop's door detection counts it once (its main part); customers can't walk or path through it closed;
 *  · redstone opens every cell (no collision, customers path through), redstone off closes it again, never on someone;
 *  · the roll animation: MOVING on every cell, a 0.5-1 s roll from the synced clock, the same progress for a late
 *    joiner (update tag loaded into a fresh block entity), a reversed roll starts from where the panel is, and the
 *    server clears MOVING once the roll is over;
 *  · the roll's end (MOVING off) is cosmetic: an observer watching the door fires on the real open / close only;
 *  · the clock can't be broken by hand-made data: From is clamped, a clock that disagrees with the block is reset and
 *    the roll ends at once, and only operators may put block entity data on the item;
 *  · the refusal texts give each door's own size (big doors: width x height, floor blocks);
 *  · breaking any cell removes the whole door; the assets (blockstate variant for every state, models, textures).
 */
public final class BigDoorSelfTest {
    private BigDoorSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException(what);
    }

    public static void run(ServerLevel w, BlockPos near) {
        String assets = assetChecks();
        catalogChecks();
        BlockPos origin = near.offset(0, 90, 0);
        ShopZones zones = ShopZones.get(w);
        ShopZones.Zone z = new ShopZones.Zone(UUID.randomUUID(), UUID.randomUUID(), "selftest", origin, ShopTier.STONE.rank());
        zones.add(z);
        List<Entity> spawned = new ArrayList<>();
        List<String> out = new ArrayList<>();
        try {
            for (WideDoorBlock door : CleanBlocks.DOORS) {
                clear(w, origin, 12, 8);
                floor(w, origin, 12);
                out.add(doorChecks(w, z, origin, door, spawned));
            }
        } finally {
            for (Entity e : spawned) if (!e.isRemoved()) e.discard();
            clear(w, origin, 12, 8);
            for (int dx = -12; dx <= 12; dx++)
                for (int dz = -12; dz <= 12; dz++) w.setBlock(origin.offset(dx, 0, dz), Blocks.AIR.defaultBlockState(), 2 | 16);
            zones.remove(z);
        }
        TcgShop.LOGGER.info("[selftest] big_doors: {}; assets {}", String.join("; ", out), assets);
    }

    /** The new doors are on sale in the furniture catalog ("shop" category) at a fixed price and give no decoration. */
    private static void catalogChecks() {
        check(CleanBlocks.DOORS.size() == 5, "expected the triple door and four big shutters");
        for (WideDoorBlock door : CleanBlocks.DOORS) {
            Item it = door.asItem();
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(it);
            check(it instanceof BlockItem && CleanBlocks.CATALOG.contains(it), id + " is not sold by the Furniture Seller");
            check(CleanBlocks.isCatalog(id) && "shop".equals(FurnitureShop.category(id)), id + " is not in the furniture app's shop category");
            check(CleanBlocks.PRICES.get(it) != null && FurnitureShop.basePrice(id) > 0, id + " has no price");
            check(DecorScore.points(id) == 0, id + " must not count as decor");
            check(door.animTicks() >= 10 && door.animTicks() <= 20, id + " rolls in " + door.animTicks() + " ticks (0.5-1 s expected)");
        }
    }

    private static String doorChecks(ServerLevel w, ShopZones.Zone z, BlockPos o, WideDoorBlock door, List<Entity> spawned) {
        String name = door.width() + "x" + door.height();
        int hw = door.halfWidth(), h = door.height();
        Direction east = WideDoorBlock.side(Direction.NORTH); // LEFT -> RIGHT of a north-facing door
        BlockPos main = o.above();
        // a wall along X at z = o.z with the doorway in the middle
        for (int dx = -8; dx <= 8; dx++)
            for (int dy = 1; dy <= h + 1; dy++)
                if (Math.abs(dx) > hw || dy == h + 1) w.setBlockAndUpdate(o.offset(dx, dy, 0), Blocks.STONE.defaultBlockState());
        // ---- placement refusals
        check(door.problem(w, main, Direction.NORTH, null) == null, name + ": a free doorway refused the door: " + door.problem(w, main, Direction.NORTH, null));
        BlockPos corner = main.relative(east, hw).above(h - 1);
        w.setBlockAndUpdate(corner, Blocks.STONE.defaultBlockState());
        boolean triple = door.width() == 3 && h == 2;
        String noRoom = triple ? "tcgshop.wide_door.no_room" : "tcgshop.big_door.no_room";
        String noFloor = triple ? "tcgshop.wide_door.no_floor" : "tcgshop.big_door.no_floor";
        check(noRoom.equals(door.problem(w, main, Direction.NORTH, null)), name + ": a block in the top corner was ignored (" + door.problem(w, main, Direction.NORTH, null) + ")");
        // the refusal text carries this door's size (the triple door's texts are fixed)
        var roomArgs = ((net.minecraft.network.chat.contents.TranslatableContents) door.problemMessage(noRoom).getContents()).getArgs();
        var floorArgs = ((net.minecraft.network.chat.contents.TranslatableContents) door.problemMessage(noFloor).getContents()).getArgs();
        check(triple ? roomArgs.length == 0 && floorArgs.length == 0
                        : roomArgs.length == 2 && roomArgs[0].equals(door.width()) && roomArgs[1].equals(h) && floorArgs.length == 1 && floorArgs[0].equals(door.width()),
                name + ": the refusal texts do not give the door's size");
        w.setBlockAndUpdate(corner, Blocks.AIR.defaultBlockState());
        BlockPos under = main.relative(east, -hw).below();
        w.setBlockAndUpdate(under, Blocks.AIR.defaultBlockState());
        check(noFloor.equals(door.problem(w, main, Direction.NORTH, null)), name + ": a missing floor under the edge was ignored");
        w.setBlockAndUpdate(under, Blocks.STONE.defaultBlockState());
        BlockPos high = new BlockPos(main.getX(), w.getMaxBuildHeight() - h + 1, main.getZ());
        check(noRoom.equals(door.problem(w, high, Direction.NORTH, null)), name + ": a door through the build limit was allowed");
        CustomerEntity c = TcgEntities.CUSTOMER.create(w);
        if (c == null) throw new IllegalStateException("no customer type");
        BlockPos edge = main.relative(east, hw);
        c.moveTo(edge.getX() + 0.5, edge.getY(), edge.getZ() + 0.5, 0, 0);
        w.addFreshEntity(c);
        spawned.add(c);
        check("tcgshop.wide_door.occupied".equals(door.problem(w, main, Direction.NORTH, null)), name + ": placing the door over a customer was allowed");
        c.discard();
        // ---- placement from the item: one multiblock
        ItemStack stack = new ItemStack(door.asItem());
        BlockPlaceContext ctx = new BlockPlaceContext(w, null, InteractionHand.MAIN_HAND, stack,
                new BlockHitResult(Vec3.atCenterOf(main.below()).add(0, 0.5, 0), Direction.UP, main.below(), false));
        // nobody's own shop here (no player): the selftest shop is someone else's, so the item is refused...
        check(!((BlockItem) stack.getItem()).place(ctx).consumesAction() && w.getBlockState(main).isAir(), name + ": placed inside someone else's shop");
        // ...and placed once that shop is gone
        ShopZones.get(w).remove(z);
        InteractionResult placed;
        try {
            placed = ((BlockItem) stack.getItem()).place(ctx);
        } finally {
            ShopZones.get(w).add(z);
        }
        check(placed.consumesAction(), name + ": the item did not place the door (" + placed + ")");
        List<BlockPos> cells = door.cells(main, Direction.NORTH);
        check(cells.size() == door.width() * h, name + ": wrong cell count");
        for (BlockPos p : cells) {
            BlockState ps = w.getBlockState(p);
            check(ps.is(door), name + ": door part missing at " + p);
            check(WideDoorBlock.mainPos(ps, p).equals(main), name + ": part " + p + " does not know its main part");
            check(WideDoorBlock.isMainPart(ps) == p.equals(main), name + ": wrong main part at " + p);
            check(DecorScore.isSecondaryPart(ps) == !p.equals(main), name + ": decoration would count part " + p);
            check(ps.is(BlockTags.DOORS) && !ps.is(BlockTags.WOODEN_DOORS) && !ps.is(BlockTags.MOB_INTERACTABLE_DOORS),
                    name + ": must be a door but not a wooden / mob-interactable one");
            check(!ps.getValue(DoorBlock.OPEN) && !ps.getValue(WideDoorBlock.MOVING), name + ": a freshly placed door is open or rolling");
            check((w.getBlockEntity(p) instanceof WideDoorBlock.DoorEntity) == p.equals(main), name + ": animation block entity at the wrong part " + p);
        }
        check(!DoorBlock.isWoodenDoor(w.getBlockState(main)) && !door.type().canOpenByHand(), name + ": can be opened by hand");
        check(WideDoorBlock.partsOf(w.getBlockState(corner), corner).equals(cells), name + ": the parts seen from the top corner differ");
        // ---- shop detection: one door, its main part
        List<BlockPos> doors = ShopLife.shopDoors(w, z);
        check(doors.contains(main) && doors.stream().filter(cells::contains).count() == 1, name + ": must count as exactly one shop door: " + doors);
        // ---- loot: only the main part drops the item
        List<ItemStack> drops = Block.getDrops(w.getBlockState(main), w, main, w.getBlockEntity(main));
        check(drops.size() == 1 && drops.get(0).is(door.asItem()), name + ": the main part drops " + drops);
        check(Block.getDrops(w.getBlockState(corner), w, corner, null).isEmpty(), name + ": a side part drops something");
        // ---- closed: iron-door rules, NPCs blocked
        check(door.useWithoutItem(w.getBlockState(main), w, main, null, null) == InteractionResult.PASS, name + ": a right-click was handled");
        CustomerEntity npc = TcgEntities.CUSTOMER.create(w);
        if (npc == null) throw new IllegalStateException("no customer type");
        door.setOpen(npc, w, w.getBlockState(main), main, true);
        check(!w.getBlockState(main).getValue(DoorBlock.OPEN), name + ": an NPC opened the shutter");
        check(!ShopLife.passableDoor(w, main), name + ": a closed shutter counts as passable");
        check(walk(npc, main) < main.getZ() + 1, name + ": a customer walked through the closed door (z " + npc.getZ() + ")");
        npc.moveTo(main.getX() + 0.5, main.getY(), main.getZ() - 4.5, 0, 0);
        npc.setOnGround(true);
        check(!crosses(npc.getNavigation().createPath(main.offset(0, 0, 4), 0), main, hw), name + ": customers plan a path through the closed door");
        // ---- redstone opens every part, with the roll animation
        // an observer in front of the top right cell, watching it (positive control on open, silent at the roll's end)
        BlockPos obs = main.relative(east, hw).above(h - 1).north();
        w.setBlock(obs, Blocks.OBSERVER.defaultBlockState().setValue(net.minecraft.world.level.block.ObserverBlock.FACING, Direction.SOUTH), 2 | 16);
        check(!w.getBlockTicks().hasScheduledTick(obs, Blocks.OBSERVER), name + ": the observer fired on its own placement");
        BlockPos torch = main.relative(east, -hw - 1); // wall cell next to the lower left part
        long t0 = w.getGameTime();
        w.setBlockAndUpdate(torch, Blocks.REDSTONE_BLOCK.defaultBlockState());
        check(w.getBlockTicks().hasScheduledTick(obs, Blocks.OBSERVER), name + ": an observer did not see the door open");
        w.getBlockTicks().clearArea(new net.minecraft.world.level.levelgen.structure.BoundingBox(obs));
        for (BlockPos p : cells) {
            BlockState ps = w.getBlockState(p);
            check(ps.getValue(DoorBlock.OPEN) && ps.getValue(DoorBlock.POWERED), name + ": redstone did not open part " + p);
            check(ps.getValue(WideDoorBlock.MOVING), name + ": part " + p + " is not rolling");
            check(ps.getCollisionShape(w, p, CollisionContext.empty()).isEmpty(), name + ": an open part still has collision at " + p);
        }
        WideDoorBlock.DoorEntity be = (WideDoorBlock.DoorEntity) w.getBlockEntity(main);
        check(be != null && be.target && be.toggleTick == t0 && be.from == 0f, name + ": the roll clock did not start (" + (be == null ? null : be.toggleTick + "/" + be.from) + ")");
        int ticks = door.animTicks();
        check(be.progress(t0, 0) == 0f && Math.abs(be.progress(t0 + ticks / 2, ticks % 2 == 0 ? 0 : 0.5f) - 0.5f) < 1e-3
                && be.progress(t0 + ticks, 0) == 1f, name + ": the roll does not go 0 -> 0.5 -> 1 (" + be.progress(t0 + ticks / 2, 0) + ")");
        check(ShopLife.passableDoor(w, main), name + ": an open shutter is not passable");
        Path path = npc.getNavigation().createPath(main.offset(0, 0, 4), 0);
        check(path != null && path.canReach() && crosses(path, main, hw), name + ": customers find no path through the open door");
        check(walk(npc, main) > main.getZ() + 1.5, name + ": a customer could not walk through the open door (z " + npc.getZ() + ")");
        door.setOpen(npc, w, w.getBlockState(main), main, false);
        check(w.getBlockState(main).getValue(DoorBlock.OPEN), name + ": an NPC closed the powered shutter");
        // late joiner: the update tag (sent with the chunk) gives the same roll; a reversed roll starts where the panel is
        check(be.getUpdatePacket() != null, name + ": no block entity update packet");
        CompoundTag tag = be.getUpdateTag(w.registryAccess());
        WideDoorBlock.DoorEntity late = new WideDoorBlock.DoorEntity(main, w.getBlockState(main));
        late.loadWithComponents(tag, w.registryAccess());
        for (int k = 0; k <= ticks; k += 3)
            check(late.progress(t0 + k, 0.5f) == be.progress(t0 + k, 0.5f), name + ": a late joiner sees another roll at tick " + k);
        long half = t0 + ticks / 2;
        late.toggle(half, false);
        float mid = late.progress(half, 0);
        check(!late.target && Math.abs(mid - be.progress(half, 0)) < 1e-4 && late.progress(half + ticks / 4, 0) < mid
                && late.progress(half + ticks, 0) == 0f, name + ": a reversed roll does not start from the current position");
        // the server ends the roll: MOVING off on every part, still open
        be.serverTick(w, main, w.getBlockState(main), t0 + ticks - 1);
        check(w.getBlockState(main).getValue(WideDoorBlock.MOVING), name + ": the roll ended early");
        be.serverTick(w, main, w.getBlockState(main), t0 + ticks);
        for (BlockPos p : cells) {
            BlockState ps = w.getBlockState(p);
            check(!ps.getValue(WideDoorBlock.MOVING) && ps.getValue(DoorBlock.OPEN), name + ": part " + p + " did not settle open");
        }
        check(!w.getBlockTicks().hasScheduledTick(obs, Blocks.OBSERVER), name + ": the end of the roll (cosmetic) fired the observer a second time");
        w.setBlock(obs, Blocks.AIR.defaultBlockState(), 2 | 16);
        // the eased roll (renderer) starts and ends where the linear clock does, slower at the start, level at the middle
        check(be.easedProgress(t0, 0) == 0f && be.easedProgress(t0 + ticks, 0) == 1f
                && be.easedProgress(t0 + 1, 0) < be.progress(t0 + 1, 0) && Math.abs(be.easedProgress(t0 + ticks / 2, ticks % 2 == 0 ? 0 : 0.5f) - 0.5f) < 1e-3,
                name + ": the eased roll does not ease in and out");
        be.toggleTick -= 1000; // no game time passes during the test: make the finished opening roll lie in the past
        // ---- never closes on someone: a customer in the doorway keeps it open until they leave
        CustomerEntity stand = TcgEntities.CUSTOMER.create(w);
        if (stand == null) throw new IllegalStateException("no customer type");
        BlockPos left = main.relative(east, -hw);
        stand.moveTo(left.getX() + 0.5, left.getY(), left.getZ() + 0.5, 0, 0);
        w.addFreshEntity(stand);
        spawned.add(stand);
        w.setBlockAndUpdate(torch, Blocks.STONE.defaultBlockState());
        check(w.getBlockState(main).getValue(DoorBlock.OPEN) && WideDoorBlock.closePending(w, main), name + ": the door closed on a customer standing in it");
        stand.discard();
        long t1 = w.getGameTime();
        w.getBlockState(main).tick(w, main, w.random); // the retry: the doorway is clear now
        for (BlockPos p : cells) {
            BlockState ps = w.getBlockState(p);
            check(!ps.getValue(DoorBlock.OPEN) && ps.getValue(WideDoorBlock.MOVING), name + ": part " + p + " did not close (rolling) once the doorway was clear");
            check(!ps.getCollisionShape(w, p, CollisionContext.empty()).isEmpty(), name + ": a closed part has no collision at " + p);
        }
        check(!be.target && be.toggleTick == t1 && be.from == 1f, name + ": the closing roll did not start from the top");
        check(!ShopLife.passableDoor(w, main) && ShopLife.shopDoors(w, z).contains(main), name + ": a closed shutter is passable or no longer a shop door");
        check(walk(npc, main) < main.getZ() + 1, name + ": a customer walked through the closed door again (z " + npc.getZ() + ")");
        be.serverTick(w, main, w.getBlockState(main), t1 + ticks);
        for (BlockPos p : cells) check(!w.getBlockState(p).getValue(WideDoorBlock.MOVING), name + ": part " + p + " did not settle closed");
        // ---- hand-made clock data can't leave the door rolling forever
        CompoundTag bad = new CompoundTag();
        bad.putLong("Toggle", 0);
        bad.putFloat("From", Float.NaN);
        bad.putBoolean("Target", true);
        WideDoorBlock.DoorEntity odd = new WideDoorBlock.DoorEntity(main, w.getBlockState(main));
        odd.loadWithComponents(bad, w.registryAccess());
        check(odd.from == 0f, name + ": a NaN From was kept (" + odd.from + ")");
        bad.putFloat("From", 1e9f);
        odd.loadWithComponents(bad, w.registryAccess());
        check(odd.from == 1f, name + ": a huge From was kept (" + odd.from + ")");
        check(be.onlyOpCanSetNbt(), name + ": non-operators may put clock data on the item");
        // a clock aimed the other way than the (closed) block, with MOVING set: the next server tick ends the roll
        long tb = w.getGameTime();
        be.toggleTick = tb;
        be.from = 0.5f;
        be.target = true;
        for (BlockPos p : cells) w.setBlock(p, w.getBlockState(p).setValue(WideDoorBlock.MOVING, true), 2 | 16);
        be.serverTick(w, main, w.getBlockState(main), tb + 1);
        check(!be.target && be.from == 0f && be.toggleTick == Long.MIN_VALUE, name + ": a clock against the block's state was not reset");
        for (BlockPos p : cells) check(!w.getBlockState(p).getValue(WideDoorBlock.MOVING) && !w.getBlockState(p).getValue(DoorBlock.OPEN),
                name + ": part " + p + " kept rolling on a bogus clock");
        // and one that started in the future
        be.toggleTick = tb + 100000;
        be.from = 1f;
        for (BlockPos p : cells) w.setBlock(p, w.getBlockState(p).setValue(WideDoorBlock.MOVING, true), 2 | 16);
        be.serverTick(w, main, w.getBlockState(main), tb + 1);
        check(be.toggleTick == Long.MIN_VALUE && !w.getBlockState(main).getValue(WideDoorBlock.MOVING), name + ": a clock from the future kept the door rolling");
        // ---- breaking any part removes the whole door
        w.destroyBlock(corner, false);
        for (BlockPos p : cells) check(!w.getBlockState(p).is(door), name + ": a door part was left over at " + p);
        check(!(w.getBlockEntity(main) instanceof WideDoorBlock.DoorEntity), name + ": the animation block entity was left over");
        return name + " OK (" + cells.size() + " parts, roll " + ticks + " ticks, path " + path.getNodeCount() + " nodes)";
    }

    /** Walks a customer from 2.5 blocks in front of the door towards it and through; returns where it ended (z). */
    private static double walk(CustomerEntity c, BlockPos main) {
        c.moveTo(main.getX() + 0.5, main.getY(), main.getZ() - 2.5, 0, 0);
        for (int i = 0; i < 25; i++) c.move(MoverType.SELF, new Vec3(0, -0.05, 0.2));
        return c.getZ();
    }

    /** Does the path step on the lower cells of the door whose main part is at main (door facing north)? */
    private static boolean crosses(@org.jetbrains.annotations.Nullable Path path, BlockPos main, int hw) {
        if (path == null) return false;
        for (int i = 0; i < path.getNodeCount(); i++) {
            var n = path.getNode(i);
            if (n.z == main.getZ() && n.y == main.getY() && Math.abs(n.x - main.getX()) <= hw) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ assets

    /**
     * Every state of every shutter matches a blockstate variant, every variant's model exists and every texture it
     * uses exists, plus the renderer's panel sprite and the item model (read from the classpath; skipped when the
     * assets are not there).
     */
    private static String assetChecks() {
        ClassLoader cl = BigDoorSelfTest.class.getClassLoader();
        if (cl.getResource("assets/tcgshop/blockstates/wide_door.json") == null) return "not on the classpath (skipped)";
        int states = 0;
        java.util.Set<String> models = new java.util.HashSet<>();
        for (WideDoorBlock door : CleanBlocks.DOORS) {
            String id = BuiltInRegistries.BLOCK.getKey(door).getPath();
            com.google.gson.JsonObject bs = json(cl, "assets/tcgshop/blockstates/" + id + ".json");
            var variants = bs.getAsJsonObject("variants");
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
            for (BlockState s : door.getStateDefinition().getPossibleStates()) {
                Map<String, String> sv = new HashMap<>();
                for (Property<?> pr : s.getProperties()) sv.put(pr.getName(), valueName(s, pr));
                int hit = -1;
                for (int i = 0; i < keys.size() && hit < 0; i++) {
                    boolean all = true;
                    for (var kv : keys.get(i).entrySet()) if (!kv.getValue().equals(sv.get(kv.getKey()))) { all = false; break; }
                    if (all) hit = i;
                }
                check(hit >= 0, id + ": no blockstate variant for " + sv);
                // resting closed cells show the panel, everything else the frame
                boolean panel = targets.get(hit).contains("_c");
                check(panel == (!s.getValue(DoorBlock.OPEN) && !s.getValue(WideDoorBlock.MOVING)), id + ": wrong model " + targets.get(hit) + " for " + sv);
                models.add(targets.get(hit));
                states++;
            }
            String panel = "assets/tcgshop/textures/block/wide_door_panel_" + door.width() + "x" + door.height() + ".png";
            check(cl.getResource(panel) != null, id + ": no panel texture for the renderer");
            // the panel is not square: its .mcmeta must give the whole image as the one frame (else the atlas drops it)
            var anim = json(cl, panel + ".mcmeta").getAsJsonObject("animation");
            check(anim != null && anim.get("width").getAsInt() == door.width() * 16 && anim.get("height").getAsInt() == door.height() * 16,
                    id + ": the panel's frame size is wrong");
            check(cl.getResource("assets/tcgshop/models/item/" + id + ".json") != null, id + ": no item model");
        }
        int textures = 0;
        for (String m : models) {
            com.google.gson.JsonObject mo = json(cl, "assets/tcgshop/models/" + m.substring("tcgshop:".length()) + ".json");
            if (!mo.has("textures")) continue;
            for (var t : mo.getAsJsonObject("textures").entrySet()) {
                String tex = t.getValue().getAsString();
                if (tex.startsWith("#")) continue;
                check(cl.getResource("assets/tcgshop/textures/" + tex.substring("tcgshop:".length()) + ".png") != null, m + ": missing texture " + tex);
                textures++;
            }
        }
        return states + " states, " + models.size() + " models, " + textures + " texture uses";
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

    // ------------------------------------------------------------------ area

    private static void floor(ServerLevel w, BlockPos o, int r) {
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) w.setBlockAndUpdate(o.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
    }

    private static void clear(ServerLevel w, BlockPos o, int r, int up) {
        for (int dy = up; dy >= 1; dy--)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) w.setBlock(o.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 2 | 16);
    }
}
