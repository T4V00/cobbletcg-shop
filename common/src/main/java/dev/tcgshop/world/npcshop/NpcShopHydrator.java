package dev.tcgshop.world.npcshop;

import dev.tcgshop.TcgShop;
import dev.tcgshop.shop.DisplayKind;
import dev.tcgshop.shop.ShopDisplayBlock;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.TcgBlocks;
import dev.tcgshop.world.anchor.StructureAnchorBlockEntity;
import dev.tcgshop.world.design.StructureDesign;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0: turns a worldgen village shop (static blocks + the invisible anchor) into a working shop the first time a
 * player comes near: at most {@link #MAX_FIXTURES} shop displays from the design's "display" markers, owned by
 * {@link NpcShopState#NPC_SHOP_UUID}, stocked by {@link NpcShopStock}; the keeper's catalog; the sign. Display block
 * entities are never placed during worldgen (they span chunk borders), only here, on the server thread, with every
 * chunk of the shop loaded. Restocking refills the same fixtures.
 */
public final class NpcShopHydrator {
    private NpcShopHydrator() {}

    public static final String FOLDER = "tcgshop_village_shop";
    public static final int MAX_FIXTURES = 6;

    /** A shop record for an anchor (markers resolved, not hydrated yet). */
    public static NpcShopState.Shop create(BlockPos anchor, StructureAnchorBlockEntity be) {
        return create(be.structureId(), be.designId(), anchor, be.facing(), be.seed());
    }

    /** Same from plain values (the selftest builds shops without an anchor block). */
    public static NpcShopState.Shop create(String id, String designId, BlockPos anchor, Direction facing, long seed) {
        StructureDesign d = StructureDesign.get(FOLDER, designId);
        AABB box = d != null ? d.box(anchor, facing) : new AABB(anchor).inflate(7);
        NpcShopState.Shop s = new NpcShopState.Shop(id, designId, anchor, facing, box, seed);
        s.archetype = ShopExclusives.archetypeOf(designId);
        s.focus = "mixed";
        if (d == null) {
            TcgShop.LOGGER.warn("[npcshop] {} at {}: design {} is missing", s.id, anchor.toShortString(), designId);
            s.keeperPos = anchor.above();
            return s;
        }
        s.nameKey = d.nameKey == null ? "" : d.nameKey;
        s.archetype = d.archetype == null || d.archetype.isEmpty() ? ShopExclusives.archetypeOf(d.id) : d.archetype;
        s.theme = d.theme == null ? "" : d.theme;
        s.focus = d.focus == null ? "mixed" : d.focus;
        for (StructureDesign.Marker m : d.markers("keeper")) { s.keeperPos = d.markerPos(anchor, facing, m); break; }
        for (StructureDesign.Marker m : d.markers("guard")) s.guardSpots.add(d.markerPos(anchor, facing, m));
        for (StructureDesign.Marker m : d.markers("door")) s.doors.add(d.markerPos(anchor, facing, m));
        for (StructureDesign.Marker m : d.markers("sign")) s.signs.add(d.markerPos(anchor, facing, m));
        if (!s.doors.isEmpty()) s.door = s.doors.get(0);
        s.reinforce = s.door;
        for (StructureDesign.Marker m : d.markers("reinforce")) { s.reinforce = d.markerPos(anchor, facing, m); break; }
        if (s.keeperPos == null) s.keeperPos = anchor.above();
        return s;
    }

    /** Is every chunk the shop's box touches loaded? */
    public static boolean loaded(ServerLevel w, NpcShopState.Shop s) {
        int x0 = Mth.floor(s.box.minX), z0 = Mth.floor(s.box.minZ), x1 = Mth.floor(s.box.maxX) - 1, z1 = Mth.floor(s.box.maxZ) - 1;
        int y = s.anchor.getY();
        return w.isLoaded(new BlockPos(x0, y, z0)) && w.isLoaded(new BlockPos(x1, y, z0)) && w.isLoaded(new BlockPos(x0, y, z1)) && w.isLoaded(new BlockPos(x1, y, z1));
    }

    /** Places the fixtures, stocks them and rolls the keeper's catalog. false = postponed (chunks not loaded / no design). */
    public static boolean hydrate(ServerLevel w, NpcShopState state, NpcShopState.Shop s) {
        if (s.hydrated) return true;
        if (!loaded(w, s)) return false;
        StructureDesign d = StructureDesign.get(FOLDER, s.designId);
        s.displays.clear();
        if (d != null) {
            int n = 0;
            for (StructureDesign.Marker m : d.markers("display")) {
                if (n >= MAX_FIXTURES) break; // 1.9.0: entity / FPS budget: never more than six fixtures
                DisplayKind kind = kindOf(m.kind());
                ShopDisplayBlock block = kind == null ? null : blockFor(kind);
                if (block == null) continue;
                BlockPos master = d.markerPos(s.anchor, s.facing, m);
                Direction f = d.markerFacing(s.facing, m);
                if (f.getAxis().isVertical()) f = s.facing;
                if (place(w, block, master, f)) {
                    s.displays.add(master.immutable());
                    n++;
                }
            }
        } else TcgShop.LOGGER.warn("[npcshop] {}: design {} missing, hydrated without fixtures", s.id, s.designId);
        s.hydrated = true;
        s.restocks = 0;
        stockAll(w, s);
        s.nextRestock = NpcShopStock.nextRestock(w.getGameTime(), NpcShopConfig.INSTANCE.restockDays);
        updateSigns(w, s);
        state.setDirty();
        return true;
    }

    /** New stock on every fixture and a new keeper catalog. */
    public static void restock(ServerLevel w, NpcShopState state, NpcShopState.Shop s) {
        if (!loaded(w, s)) return;
        s.restocks++;
        stockAll(w, s);
        s.nextRestock = NpcShopStock.nextRestock(w.getGameTime(), NpcShopConfig.INSTANCE.restockDays);
        state.setDirty();
    }

    private static void stockAll(ServerLevel w, NpcShopState.Shop s) {
        s.offers.clear();
        s.offers.addAll(NpcShopStock.rollOffers(s, NpcShopStock.random(s, s.restocks * 8)));
        // 2.1.1: roll every fixture first, then make sure the shop shows at least MIN_SINGLES loose cards (shops whose
        // fixtures rolled only sealed products had nothing a player could pick up as a single); restocks apply it too
        List<ShopDisplayBlockEntity> bes = new java.util.ArrayList<>();
        List<DisplayKind> kinds = new java.util.ArrayList<>();
        List<List<NpcShopStock.Slot>> rolls = new java.util.ArrayList<>();
        for (int i = 0; i < s.displays.size(); i++) {
            if (w.getBlockEntity(s.displays.get(i)) instanceof ShopDisplayBlockEntity be && be.getBlockState().getBlock() instanceof ShopDisplayBlock b) {
                bes.add(be);
                kinds.add(b.kind);
                rolls.add(roll(be, s, NpcShopStock.random(s, s.restocks * 8 + 1 + i)));
            }
        }
        NpcShopStock.ensureSingles(kinds, rolls, NpcShopStock.random(s, s.restocks * 8 + 7), NpcShopStock.MIN_SINGLES);
        for (int i = 0; i < bes.size(); i++) apply(bes.get(i), rolls.get(i));
    }

    /** 2.1.1: a fixture's rolled stock, padded with empty slots to exactly its size. */
    static List<NpcShopStock.Slot> roll(ShopDisplayBlockEntity be, NpcShopState.Shop s, RandomSource r) {
        List<NpcShopStock.Slot> out = new java.util.ArrayList<>();
        if (be.getBlockState().getBlock() instanceof ShopDisplayBlock b) out.addAll(NpcShopStock.rollDisplay(s, b.kind, be.getContainerSize(), r));
        while (out.size() > be.getContainerSize()) out.remove(out.size() - 1);
        while (out.size() < be.getContainerSize()) out.add(new NpcShopStock.Slot(ItemStack.EMPTY, 0));
        return out;
    }

    /** Replaces the whole content of an NPC display. */
    static void stock(ShopDisplayBlockEntity be, NpcShopState.Shop s, RandomSource r) {
        if (!(be.getBlockState().getBlock() instanceof ShopDisplayBlock)) return;
        apply(be, roll(be, s, r));
    }

    /** 2.1.1: puts a rolled stock on an NPC display (the old body of stock). */
    static void apply(ShopDisplayBlockEntity be, List<NpcShopStock.Slot> slots) {
        be.owner = NpcShopState.NPC_SHOP_UUID;
        for (int i = 0; i < be.getContainerSize(); i++) {
            NpcShopStock.Slot sl = i < slots.size() ? slots.get(i) : null;
            ItemStack st = sl == null ? ItemStack.EMPTY : sl.stack();
            be.setItem(i, st);
            if (!st.isEmpty()) be.setPrice(i, sl.price());
        }
        be.changed();
    }

    /** Places one fixture (all its parts) when its footprint is free; an NPC display already there is reused. */
    static boolean place(ServerLevel w, ShopDisplayBlock block, BlockPos master, Direction f) {
        DisplayKind kind = block.kind;
        if (w.getBlockEntity(master) instanceof ShopDisplayBlockEntity old && NpcShopState.NPC_SHOP_UUID.equals(old.owner)) return true;
        for (int p = 0; p < kind.parts(); p++) {
            BlockPos c = kind.partPos(master, f, p);
            if (!w.getBlockState(c).canBeReplaced()) {
                TcgShop.LOGGER.warn("[npcshop] no room for {} at {} (part {} blocked)", kind, master.toShortString(), p);
                return false;
            }
        }
        BlockState st = block.defaultBlockState().setValue(ShopDisplayBlock.FACING, f);
        w.setBlock(master, st.setValue(ShopDisplayBlock.PART, 0), Block.UPDATE_ALL);
        for (int p = 1; p < kind.parts(); p++) w.setBlock(kind.partPos(master, f, p), st.setValue(ShopDisplayBlock.PART, p), Block.UPDATE_ALL);
        if (w.getBlockEntity(master) instanceof ShopDisplayBlockEntity be) {
            be.owner = NpcShopState.NPC_SHOP_UUID;
            be.changed();
            return true;
        }
        return false;
    }

    @Nullable
    static DisplayKind kindOf(@Nullable String name) {
        if (name == null) return null;
        try {
            return DisplayKind.valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The plain shop display block of a kind (the ten kinds the designs may use). */
    @Nullable
    public static ShopDisplayBlock blockFor(DisplayKind kind) {
        return switch (kind) {
            case COUNTER -> TcgBlocks.COUNTER_DISPLAY;
            case SHOWCASE -> TcgBlocks.SHOWCASE;
            case BOX_SHELF -> TcgBlocks.BOX_SHELF;
            case BOX_PALLET -> TcgBlocks.BOX_PALLET;
            case PACK_SHELF -> TcgBlocks.PACK_SHELF;
            case CARD_WALL -> TcgBlocks.CARD_WALL;
            case PEDESTAL -> TcgBlocks.PEDESTAL;
            case DISPLAY_CASE -> TcgBlocks.DISPLAY_CASE;
            case GONDOLA -> TcgBlocks.GONDOLA;
            case CARD_STAND -> TcgBlocks.CARD_STAND;
            default -> null;
        };
    }

    /**
     * 1.9.0: the designs only carry a "sign" marker (no sign block), so the sign is placed here: a wall sign of the
     * theme's wood facing the marker's way, when the cell is free and the wall behind holds it (else a standing sign).
     */
    static void placeSigns(ServerLevel w, NpcShopState.Shop s) {
        StructureDesign d = StructureDesign.get(FOLDER, s.designId);
        if (d == null) return;
        for (StructureDesign.Marker m : d.markers("sign")) {
            BlockPos p = d.markerPos(s.anchor, s.facing, m);
            if (!w.isLoaded(p) || w.getBlockEntity(p) instanceof SignBlockEntity || !w.getBlockState(p).canBeReplaced()) continue;
            Direction f = d.markerFacing(s.facing, m);
            if (f.getAxis().isVertical()) f = s.facing;
            String wood = switch (s.theme) {
                case "spruce", "acacia", "cherry", "birch", "jungle", "dark_oak", "mangrove", "bamboo", "crimson", "warped" -> s.theme;
                case "sandstone" -> "birch";
                default -> "oak";
            };
            Block wall = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(wood + "_wall_sign"));
            Block standing = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(wood + "_sign"));
            if (!(wall instanceof WallSignBlock)) wall = Blocks.OAK_WALL_SIGN;
            if (!(standing instanceof StandingSignBlock)) standing = Blocks.OAK_SIGN;
            BlockState st = wall.defaultBlockState().setValue(WallSignBlock.FACING, f);
            if (!st.canSurvive(w, p)) {
                st = standing.defaultBlockState().setValue(StandingSignBlock.ROTATION, RotationSegment.convertToSegment(f));
                if (!st.canSurvive(w, p)) continue;
            }
            w.setBlock(p, st, Block.UPDATE_ALL);
        }
    }

    /** Front text of the sign markers: the shop's name, and "crime scene" while closed. */
    static void updateSigns(ServerLevel w, NpcShopState.Shop s) {
        placeSigns(w, s); // 1.9.0: the sign block itself comes from here (not from the design)
        boolean closed = s.crimeSceneUntil > w.getGameTime();
        for (BlockPos p : s.signs) {
            if (!w.isLoaded(p) || !(w.getBlockEntity(p) instanceof SignBlockEntity sign)) continue;
            Component name = s.nameKey.isEmpty() ? Component.translatable("tcgshop.lcs.sign.default") : Component.translatable(s.nameKey);
            SignText t = new SignText()
                    .setMessage(0, Component.translatable("tcgshop.lcs.sign.top"))
                    .setMessage(1, name)
                    .setMessage(2, closed ? Component.translatable("tcgshop.lcs.sign.crime") : Component.empty())
                    .setMessage(3, closed ? Component.translatable("tcgshop.lcs.sign.closed") : Component.translatable("tcgshop.lcs.sign.open"));
            sign.setText(t, true);
            sign.setWaxed(true);
            sign.setChanged();
            w.sendBlockUpdated(p, sign.getBlockState(), sign.getBlockState(), Block.UPDATE_ALL);
        }
    }
}
