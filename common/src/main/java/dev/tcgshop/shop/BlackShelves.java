package dev.tcgshop.shop;

import dev.tcgshop.TcgShop;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * 1.2 (group C): the "Noir" collection, 20 elegant black display shelves (black lacquer, brass and gold trim, smoked glass,
 * warm LED strips). Each is an ordinary shop display ({@link ShopDisplayBlock}: same inventory, buying, stocking, slot
 * hit-testing and selftest) with its own {@link DisplayKind} NOIR_* layout. They are sold by the Furniture Seller and the
 * phone's Furniture app (category "shop", like {@link CleanBlocks#CATALOG}; FurnitureShop treats both lists as the mod's
 * own catalog), give decoration points ({@link DecorScore}) and are listed in the creative tab.
 * Default prices go into ShopServer's fixed prices (overridable in config/tcgshop-economy.json "itemPrices").
 * Models, textures, blockstates and loot tables: tools/gen_black_shelves.py.
 */
public final class BlackShelves {
    /** One shelf: registry id, layout, default price, decoration points, block light (LED strips) and sound. */
    public record Def(String id, DisplayKind kind, long price, int points, int light, SoundType sound) {}

    public static final List<Def> DEFS = List.of(
            new Def("noir_wall_shelf", DisplayKind.NOIR_WALL_SHELF, 14_000L, 2, 5, SoundType.WOOD),
            new Def("noir_plinth", DisplayKind.NOIR_PLINTH, 16_000L, 2, 6, SoundType.STONE),
            new Def("noir_floating_trio", DisplayKind.NOIR_FLOATING_TRIO, 22_000L, 3, 6, SoundType.WOOD),
            new Def("noir_jewel_case", DisplayKind.NOIR_JEWEL_CASE, 26_000L, 3, 5, SoundType.GLASS),
            new Def("noir_corner_etagere", DisplayKind.NOIR_CORNER_ETAGERE, 28_000L, 3, 7, SoundType.WOOD),
            new Def("noir_pack_tower", DisplayKind.NOIR_PACK_TOWER, 30_000L, 3, 7, SoundType.WOOD),
            new Def("noir_easel", DisplayKind.NOIR_EASEL, 32_000L, 3, 5, SoundType.WOOD),
            new Def("noir_tall_vitrine", DisplayKind.NOIR_TALL_VITRINE, 38_000L, 4, 9, SoundType.GLASS),
            new Def("noir_box_tower", DisplayKind.NOIR_BOX_TOWER, 40_000L, 3, 7, SoundType.WOOD),
            new Def("noir_counter_case", DisplayKind.NOIR_COUNTER_CASE, 45_000L, 4, 6, SoundType.GLASS),
            new Def("noir_tiered_stand", DisplayKind.NOIR_TIERED_STAND, 48_000L, 4, 6, SoundType.WOOD),
            new Def("noir_card_gallery", DisplayKind.NOIR_CARD_GALLERY, 52_000L, 4, 6, SoundType.WOOD),
            new Def("noir_pyramid_stand", DisplayKind.NOIR_PYRAMID_STAND, 55_000L, 4, 6, SoundType.STONE),
            new Def("noir_pedestal", DisplayKind.NOIR_PEDESTAL, 60_000L, 5, 8, SoundType.STONE),
            new Def("noir_box_cabinet", DisplayKind.NOIR_BOX_CABINET, 64_000L, 4, 7, SoundType.WOOD),
            new Def("noir_double_vitrine", DisplayKind.NOIR_DOUBLE_VITRINE, 72_000L, 5, 9, SoundType.GLASS),
            new Def("noir_slab_cabinet", DisplayKind.NOIR_SLAB_CABINET, 78_000L, 5, 8, SoundType.GLASS),
            new Def("noir_pack_wall", DisplayKind.NOIR_PACK_WALL, 85_000L, 5, 7, SoundType.WOOD),
            new Def("noir_island", DisplayKind.NOIR_ISLAND, 95_000L, 5, 7, SoundType.WOOD),
            new Def("noir_grand_gallery", DisplayKind.NOIR_GRAND_GALLERY, 140_000L, 7, 7, SoundType.WOOD));

    private static final List<ShopDisplayBlock> BLOCK_LIST = new ArrayList<>();
    private static final List<Item> ITEM_LIST = new ArrayList<>();
    private static final Map<Item, Long> PRICE_MAP = new LinkedHashMap<>();
    /** Registered blocks / items in {@link #DEFS} order (the catalog order), and their default prices. */
    public static final List<ShopDisplayBlock> BLOCKS = Collections.unmodifiableList(BLOCK_LIST);
    public static final List<Item> ITEMS = Collections.unmodifiableList(ITEM_LIST);
    public static final Map<Item, Long> PRICES = Collections.unmodifiableMap(PRICE_MAP);

    static {
        // registered while TcgBlocks builds the display block entity type (TcgBlocks.DISPLAY_BE -> with(...)):
        // nothing here may read TcgBlocks fields
        for (Def d : DEFS) {
            int light = d.light();
            BlockBehaviour.Properties p = BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5f, 6f).sound(d.sound())
                    .noOcclusion().pushReaction(PushReaction.BLOCK).lightLevel(st -> light);
            ShopDisplayBlock b = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, d.id()),
                    new ShopDisplayBlock(d.kind(), p));
            Rarity r = d.price() >= 80_000 ? Rarity.EPIC : d.price() >= 40_000 ? Rarity.RARE : Rarity.UNCOMMON;
            Item it = Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, d.id()),
                    new NoirItem(b, new Item.Properties().rarity(r)));
            BLOCK_LIST.add(b);
            ITEM_LIST.add(it);
            PRICE_MAP.put(it, d.price());
        }
    }

    private BlackShelves() {}

    /** `base` followed by every Noir shelf block (for the shared display block entity type). */
    public static Block[] with(Block... base) {
        Block[] out = new Block[base.length + BLOCK_LIST.size()];
        System.arraycopy(base, 0, out, 0, base.length);
        for (int i = 0; i < BLOCK_LIST.size(); i++) out[base.length + i] = BLOCK_LIST.get(i);
        return out;
    }

    /** Call from TcgShop.init (after TcgBlocks): gives every shelf its decoration points. */
    public static void init() {
        for (Def d : DEFS) DecorScore.register(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, d.id()), d.points());
    }

    /** 1.2: the Noir glass cases, which count as showcases for the shop's display missions. */
    public static boolean isShowcase(DisplayKind k) {
        return k == DisplayKind.NOIR_TALL_VITRINE || k == DisplayKind.NOIR_DOUBLE_VITRINE || k == DisplayKind.NOIR_JEWEL_CASE
                || k == DisplayKind.NOIR_COUNTER_CASE || k == DisplayKind.NOIR_SLAB_CABINET;
    }

    /** Is this one of the Noir shelves (sold by the Furniture Seller / app)? */
    public static boolean isCatalog(ResourceLocation id) {
        return id != null && TcgShop.MOD_ID.equals(id.getNamespace()) && BuiltInRegistries.ITEM.containsKey(id)
                && PRICE_MAP.containsKey(BuiltInRegistries.ITEM.get(id));
    }

    /** Item of a Noir shelf: tooltip with its description, slot count, size and the collection. */
    public static class NoirItem extends BlockItem {
        public NoirItem(Block block, Properties settings) {
            super(block, settings);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
            super.appendHoverText(stack, context, tooltip, type);
            if (getBlock() instanceof ShopDisplayBlock b) {
                tooltip.add(Component.translatable("tcgshop.noir.tip.collection").withStyle(ChatFormatting.GOLD));
                tooltip.add(Component.translatable(getDescriptionId() + ".tip").withStyle(ChatFormatting.GRAY));
                tooltip.add(Component.translatable("tcgshop.noir.tip.slots", b.slots(), b.kind.w, b.kind.h).withStyle(ChatFormatting.DARK_GRAY));
            }
        }
    }

    // ------------------------------------------------------------------ self-test

    /**
     * /tcgshop debug selftest "black_shelves" (1.2): 20 distinct layouts; catalog (shop category, price, buyback below
     * every purchase price, fixed price), decoration points; each one placed in the four facings (all parts, inventory
     * size, outline on every part), stocked, then broken from its last part (whole structure gone, item and product
     * dropped); and the client assets (blockstate -> part models -> textures) all resolve from the mod's resources.
     * Returns a short summary.
     */
    public static String selfTest(net.minecraft.server.level.ServerLevel w, net.minecraft.core.BlockPos base) {
        List<String> bad = new ArrayList<>();
        java.util.Set<DisplayKind> kinds = java.util.EnumSet.noneOf(DisplayKind.class);
        for (Def d : DEFS) kinds.add(d.kind());
        if (DEFS.size() != 20 || kinds.size() != 20) bad.add("expected 20 shelves with 20 different layouts, got " + DEFS.size() + " / " + kinds.size());
        for (DisplayKind k : DisplayKind.values()) if (k.noir() && !kinds.contains(k)) bad.add(k + " has no shelf");
        int placed = 0, slots = 0;
        // 1.2 review: the Noir glass cases count as showcases (display missions); the pedestal has its own kind
        int showcases = 0;
        for (Def d : DEFS) if (isShowcase(d.kind())) showcases++;
        if (showcases != 5 || isShowcase(DisplayKind.NOIR_PEDESTAL)) bad.add("Noir showcase classification: " + showcases);
        net.minecraft.core.Direction[] facings = {net.minecraft.core.Direction.NORTH, net.minecraft.core.Direction.EAST,
                net.minecraft.core.Direction.SOUTH, net.minecraft.core.Direction.WEST};
        for (int n = 0; n < DEFS.size(); n++) {
            Def d = DEFS.get(n);
            ShopDisplayBlock b = BLOCK_LIST.get(n);
            Item it = ITEM_LIST.get(n);
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(it);
            // catalog, prices and decoration
            if (!isCatalog(id) || !"shop".equals(FurnitureShop.category(id))) bad.add(id + " not in the furniture catalog (shop)");
            long basePrice = FurnitureShop.basePrice(id);
            if (basePrice != d.price() && (dev.tcgshop.EconomyConfig.INSTANCE.itemPrices == null || !dev.tcgshop.EconomyConfig.INSTANCE.itemPrices.containsKey(id.toString())))
                bad.add(id + " price " + basePrice + " != " + d.price());
            long sell = FurnitureShop.sellPrice(id, FurnitureShop.KIND_SELLER);
            long cheapest = Math.min(FurnitureShop.buyPrice(id, FurnitureShop.KIND_SELLER), Math.min(FurnitureShop.buyPrice(id, FurnitureShop.KIND_PHONE),
                    FurnitureShop.buyPrice(id, FurnitureShop.KIND_WHOLESALER)));
            if (sell >= cheapest) bad.add(id + " buyback " + sell + " >= price " + cheapest);
            if (ShopServer.priceOf(new ItemStack(it), 1.0) <= 0) bad.add(id + " has no fixed price");
            if (DecorScore.points(id) < 2 || DecorScore.points(new ItemStack(it)) != DecorScore.points(id)) bad.add(id + " gives no decoration");
            if (!b.shopOnly() || b.isRgb()) bad.add(id + " must be a plain shop display");
            if (b.defaultBlockState().getLightEmission() != d.light()) bad.add(id + " light " + b.defaultBlockState().getLightEmission());
            if (d.kind().parts() > 16) bad.add(id + " has more than 16 parts");
            slots += b.slots();
            // placing, stocking and breaking, in every facing
            for (net.minecraft.core.Direction f : facings) {
                net.minecraft.core.BlockPos master = base; // cleared after each placement
                placed++;
                net.minecraft.world.level.block.state.BlockState st = b.defaultBlockState().setValue(ShopDisplayBlock.FACING, f);
                w.setBlockAndUpdate(master, st);
                b.setPlacedBy(w, master, st, null, ItemStack.EMPTY);
                boolean whole = true;
                for (int p = 0; p < d.kind().parts(); p++) {
                    net.minecraft.core.BlockPos pp = d.kind().partPos(master, f, p);
                    net.minecraft.world.level.block.state.BlockState ps = w.getBlockState(pp);
                    if (!ps.is(b) || ps.getValue(ShopDisplayBlock.PART) != p || ps.getValue(ShopDisplayBlock.FACING) != f) whole = false;
                    else if (ps.getShape(w, pp).isEmpty()) bad.add(id + " " + f + " part " + p + " has no outline");
                }
                if (!whole) bad.add(id + " " + f + ": parts missing");
                // 1.2 review: only the master part scores decoration (a multi-block shelf counts once)
                for (int p = 0; p < d.kind().parts(); p++) {
                    net.minecraft.world.level.block.state.BlockState ps = w.getBlockState(d.kind().partPos(master, f, p));
                    if (ps.is(b) && DecorScore.isSecondaryPart(ps) != (p != 0)) bad.add(id + " " + f + " part " + p + " decor counting wrong");
                }
                if (!(w.getBlockEntity(master) instanceof ShopDisplayBlockEntity be) || be.getContainerSize() != b.slots()) {
                    bad.add(id + " " + f + ": no inventory");
                    for (int p = d.kind().parts() - 1; p >= 0; p--) w.removeBlock(d.kind().partPos(master, f, p), false);
                    continue;
                }
                be.setItem(b.slots() - 1, new ItemStack(net.minecraft.world.item.Items.PAPER));
                net.minecraft.core.BlockPos last = d.kind().partPos(master, f, d.kind().parts() - 1);
                net.minecraft.world.phys.AABB area = new net.minecraft.world.phys.AABB(master).inflate(6);
                w.destroyBlock(last, true);
                for (int p = 0; p < d.kind().parts(); p++)
                    if (w.getBlockState(d.kind().partPos(master, f, p)).is(b)) { bad.add(id + " " + f + ": part " + p + " left after breaking"); break; }
                List<net.minecraft.world.entity.item.ItemEntity> drops = w.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, area);
                boolean shelf = false, product = false;
                for (var e : drops) {
                    if (e.getItem().is(it)) shelf = true;
                    if (e.getItem().is(net.minecraft.world.item.Items.PAPER)) product = true;
                    e.discard();
                }
                if (!shelf || !product) bad.add(id + " " + f + ": breaking dropped shelf=" + shelf + " product=" + product);
            }
        }
        String assets = assetCheck(bad);
        if (!bad.isEmpty())
            throw new IllegalStateException(bad.size() + " black shelf checks failed, e.g. " + bad.subList(0, Math.min(8, bad.size())));
        return DEFS.size() + " shelves, " + slots + " slots, " + placed + " placements, " + assets;
    }

    /**
     * Every Noir blockstate variant points to a model that exists, every model's face textures are defined and every
     * texture file exists (read from the mod's resources on the classpath; the dedicated server never loads them).
     */
    private static String assetCheck(List<String> bad) {
        ClassLoader cl = BlackShelves.class.getClassLoader();
        if (cl.getResource("assets/tcgshop/blockstates/wide_door.json") == null) return "assets not on the classpath (skipped)";
        java.util.Set<String> models = new java.util.HashSet<>(), textures = new java.util.HashSet<>();
        for (Def d : DEFS) {
            com.google.gson.JsonObject bs = json(cl, "assets/tcgshop/blockstates/" + d.id() + ".json", bad);
            if (bs == null) continue;
            var variants = bs.getAsJsonObject("variants");
            for (var f : new String[]{"north", "east", "south", "west"})
                for (int p = 0; p < d.kind().parts(); p++) {
                    var v = variants.getAsJsonObject("facing=" + f + ",part=" + p);
                    if (v == null) { bad.add(d.id() + ": no variant " + f + "/" + p); continue; }
                    models.add(v.get("model").getAsString());
                }
            models.add("tcgshop:item/" + d.id());
        }
        for (String m : models) {
            com.google.gson.JsonObject mo = json(cl, "assets/tcgshop/models/" + m.substring("tcgshop:".length()) + ".json", bad);
            if (mo == null) continue;
            var tex = mo.getAsJsonObject("textures");
            for (var el : mo.getAsJsonArray("elements"))
                for (var face : el.getAsJsonObject().getAsJsonObject("faces").entrySet()) {
                    String key = face.getValue().getAsJsonObject().get("texture").getAsString().substring(1);
                    if (!tex.has(key)) bad.add(m + ": face texture #" + key + " undefined");
                }
            for (var t : tex.entrySet()) textures.add(t.getValue().getAsString());
        }
        for (String t : textures) {
            if (!t.startsWith("tcgshop:")) { bad.add("foreign texture " + t); continue; }
            if (cl.getResource("assets/tcgshop/textures/" + t.substring("tcgshop:".length()) + ".png") == null) bad.add("missing texture " + t);
        }
        return models.size() + " models / " + textures.size() + " textures resolved";
    }

    @org.jetbrains.annotations.Nullable
    private static com.google.gson.JsonObject json(ClassLoader cl, String path, List<String> bad) {
        try (java.io.InputStream in = cl.getResourceAsStream(path)) {
            if (in == null) { bad.add("missing " + path); return null; }
            return com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            bad.add("unreadable " + path + ": " + e);
            return null;
        }
    }
}
