package dev.tcgshop.shop;

import dev.tcgshop.TcgShop;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 1.4.0 (F7): the Lighting collection. 30 ceiling lamps (10 large, 10 medium, 10 small; 10 of the 30 Pokemon-themed) and
 * 10 other lighting pieces (wall sconce, torchiere, desk lamp, connecting LED strip, neon tube, track spotlight, glow
 * floor tile, shelf under-light, fairy lights, card light box).
 * <p>
 * Built to be cheap: plain baked block models ({@link LampBlock}, {@link LedStripBlock}, a full-cube glow tile), solid
 * render layer with opaque textures, glowing parts as unshaded ("shade": false) faces (no emissive model wrapper, no
 * block entity, no ticking, no renderer, no particles). Large lamps may have models bigger than one block (up to 3 wide,
 * 2 tall), but their outline and collision stay inside their own block.
 * <p>
 * Sold by the Furniture Seller, the Wholesaler and the phone's Furniture app in the "lighting" category
 * ({@link FurnitureShop#category}); default prices go into ShopServer's fixed prices (overridable in
 * config/tcgshop-economy.json "itemPrices"); each piece gives decoration points ({@link DecorScore}) by size / price.
 * Light level: config/tcgshop-lighting.json ({@link LightingConfig}). Models, textures, blockstates, loot tables and
 * tags: tools/gen_lighting_assets.py; texts: tools/gen_lang_14_lighting.py.
 */
public final class LightingBlocks {
    /** Size / kind of a piece: the three ceiling lamp sizes and the other forms. */
    public enum Kind {
        LARGE("large"), MEDIUM("medium"), SMALL("small"), OTHER("other");
        public final String key;
        Kind(String key) { this.key = key; }
    }

    /** Special block types among the other forms. */
    public enum Type { LAMP, STRIP, TILE }

    /**
     * One piece: registry id, kind, Pokemon-themed, default price, decoration points, design light level (ceiling lamps
     * use {@link LightingConfig#ceilingLampLight}), sound, mount, north-facing outline and walk-through.
     */
    public record Def(String id, Kind kind, boolean pokemon, long price, int points, int light, SoundType sound,
                      LampBlock.Mount mount, VoxelShape north, boolean walkThrough, Type type) {}

    private static VoxelShape box(double x0, double y0, double z0, double x1, double y1, double z1) {
        return Block.box(x0, y0, z0, x1, y1, z1);
    }

    // own-block outlines of the ceiling sizes (large models go beyond their block; the outline does not)
    private static final VoxelShape LARGE_SHAPE = Shapes.or(box(7, 8, 7, 9, 16, 9), box(1, 0, 1, 15, 8, 15));
    private static final VoxelShape MEDIUM_SHAPE = Shapes.or(box(7, 9, 7, 9, 16, 9), box(2, 0, 2, 14, 9, 14));
    private static final VoxelShape SMALL_SHAPE = Shapes.or(box(7.5, 10, 7.5, 8.5, 16, 8.5), box(4.5, 2, 4.5, 11.5, 10, 11.5));

    private static Def ceiling(String id, Kind kind, boolean pokemon, long price, int points, SoundType sound) {
        VoxelShape shape = kind == Kind.LARGE ? LARGE_SHAPE : kind == Kind.MEDIUM ? MEDIUM_SHAPE : SMALL_SHAPE;
        return new Def(id, kind, pokemon, price, points, 15, sound, LampBlock.Mount.CEILING, shape, false, Type.LAMP);
    }

    private static Def other(String id, long price, int points, int light, SoundType sound, LampBlock.Mount mount, VoxelShape north,
                             boolean walkThrough, Type type) {
        return new Def(id, Kind.OTHER, false, price, points, light, sound, mount, north, walkThrough, type);
    }

    public static final List<Def> DEFS = List.of(
            // ---- 10 large ceiling lamps (2 Pokemon; the booster chandelier is TCG-themed, not Pokemon-themed)
            ceiling("lamp_crystal_chandelier", Kind.LARGE, false, 38_000L, 5, SoundType.GLASS),
            ceiling("lamp_brass_chandelier", Kind.LARGE, false, 30_000L, 4, SoundType.LANTERN),
            ceiling("lamp_halo_ring", Kind.LARGE, false, 26_000L, 4, SoundType.METAL),
            ceiling("lamp_art_deco_tiers", Kind.LARGE, false, 34_000L, 4, SoundType.LANTERN),
            ceiling("lamp_industrial_cluster", Kind.LARGE, false, 22_000L, 4, SoundType.METAL),
            ceiling("lamp_grand_paper_lantern", Kind.LARGE, false, 24_000L, 4, SoundType.WOOL),
            ceiling("lamp_grand_dome", Kind.LARGE, false, 28_000L, 4, SoundType.METAL),
            ceiling("lamp_master_ball_chandelier", Kind.LARGE, true, 65_000L, 5, SoundType.GLASS),
            ceiling("lamp_booster_chandelier", Kind.LARGE, false, 52_000L, 5, SoundType.LANTERN),
            ceiling("lamp_dragon_chandelier", Kind.LARGE, true, 58_000L, 5, SoundType.METAL),
            // ---- 10 medium ceiling lamps (4 Pokemon)
            ceiling("lamp_glass_globe", Kind.MEDIUM, false, 8_000L, 3, SoundType.GLASS),
            ceiling("lamp_brass_dome", Kind.MEDIUM, false, 7_500L, 3, SoundType.LANTERN),
            ceiling("lamp_neon_ring", Kind.MEDIUM, false, 9_500L, 3, SoundType.GLASS),
            ceiling("lamp_deco_fan", Kind.MEDIUM, false, 10_000L, 3, SoundType.LANTERN),
            ceiling("lamp_cage_pendant", Kind.MEDIUM, false, 7_000L, 3, SoundType.METAL),
            ceiling("lamp_paper_lantern", Kind.MEDIUM, false, 7_000L, 3, SoundType.WOOL),
            ceiling("lamp_poke_ball_pendant", Kind.MEDIUM, true, 14_000L, 3, SoundType.GLASS),
            ceiling("lamp_great_ball_pendant", Kind.MEDIUM, true, 15_000L, 3, SoundType.GLASS),
            ceiling("lamp_fire_lantern", Kind.MEDIUM, true, 13_000L, 3, SoundType.LANTERN),
            ceiling("lamp_water_drop", Kind.MEDIUM, true, 13_000L, 3, SoundType.GLASS),
            // ---- 10 small ceiling lamps (4 Pokemon)
            ceiling("lamp_crystal_drop", Kind.SMALL, false, 4_500L, 2, SoundType.GLASS),
            ceiling("lamp_brass_bell", Kind.SMALL, false, 3_500L, 2, SoundType.LANTERN),
            ceiling("lamp_edison_bulb", Kind.SMALL, false, 2_800L, 2, SoundType.GLASS),
            ceiling("lamp_scandi_cone", Kind.SMALL, false, 3_200L, 2, SoundType.METAL),
            ceiling("lamp_frosted_cube", Kind.SMALL, false, 3_800L, 2, SoundType.GLASS),
            ceiling("lamp_opal_orb", Kind.SMALL, false, 4_000L, 2, SoundType.GLASS),
            ceiling("lamp_ultra_ball_pendant", Kind.SMALL, true, 6_500L, 2, SoundType.GLASS),
            ceiling("lamp_electric_bulb", Kind.SMALL, true, 5_800L, 2, SoundType.GLASS),
            ceiling("lamp_grass_bud", Kind.SMALL, true, 5_800L, 2, SoundType.GRASS),
            ceiling("lamp_psychic_orb", Kind.SMALL, true, 6_000L, 2, SoundType.GLASS),
            // ---- 10 other forms of lighting (north-facing shapes; wall ones have their back on the south side)
            other("light_wall_sconce", 4_200L, 2, 14, SoundType.LANTERN, LampBlock.Mount.WALL,
                    Shapes.or(box(6, 3, 14, 10, 11, 16), box(5, 8, 9, 11, 14, 15)), false, Type.LAMP),
            other("light_torchiere", 6_000L, 2, 15, SoundType.LANTERN, LampBlock.Mount.FLOOR,
                    Shapes.or(box(4, 0, 4, 12, 2, 12), box(7, 2, 7, 9, 13, 9), box(3, 13, 3, 13, 16, 13)), false, Type.LAMP),
            other("light_desk_lamp", 3_500L, 2, 13, SoundType.LANTERN, LampBlock.Mount.FLOOR,
                    Shapes.or(box(4, 0, 5, 12, 2, 13), box(7, 2, 8, 9, 9, 10), box(3, 8, 3, 13, 12, 11)), false, Type.LAMP),
            other("light_led_strip", 800L, 1, 10, SoundType.GLASS, LampBlock.Mount.FLOOR, Shapes.empty(), true, Type.STRIP),
            other("light_neon_tube", 5_500L, 2, 11, SoundType.GLASS, LampBlock.Mount.WALL, box(0, 5, 13, 16, 11, 16), true, Type.LAMP),
            other("light_track_spotlight", 7_500L, 2, 15, SoundType.METAL, LampBlock.Mount.CEILING,
                    Shapes.or(box(1, 14, 6, 15, 16, 10), box(5, 6, 3, 11, 14, 11)), false, Type.LAMP),
            other("light_glow_tile", 1_500L, 1, 12, SoundType.GLASS, LampBlock.Mount.FLOOR, Shapes.block(), false, Type.TILE),
            other("light_shelf_underlight", 2_000L, 1, 12, SoundType.GLASS, LampBlock.Mount.CEILING, box(1, 14, 5, 15, 16, 11), true, Type.LAMP),
            other("light_fairy_lights", 2_400L, 2, 10, SoundType.GLASS, LampBlock.Mount.WALL, box(0, 4, 14, 16, 15, 16), true, Type.LAMP),
            other("light_card_lightbox", 9_000L, 3, 12, SoundType.GLASS, LampBlock.Mount.WALL, box(2, 1, 14, 14, 15, 16), false, Type.LAMP));

    private static final List<Block> BLOCK_LIST = new ArrayList<>();
    private static final List<Item> ITEM_LIST = new ArrayList<>();
    private static final Map<Item, Long> PRICE_MAP = new LinkedHashMap<>();
    private static final Set<ResourceLocation> IDS = new HashSet<>();
    /** Registered blocks / items in {@link #DEFS} order (the catalog order), and their default prices. */
    public static final List<Block> BLOCKS = Collections.unmodifiableList(BLOCK_LIST);
    public static final List<Item> ITEMS = Collections.unmodifiableList(ITEM_LIST);
    public static final Map<Item, Long> PRICES = Collections.unmodifiableMap(PRICE_MAP);

    static {
        LightingConfig.load(); // block light is baked into the block states at registration
        for (Def d : DEFS) {
            int light = lightOf(d);
            BlockBehaviour.Properties p = BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(d.type() == Type.TILE ? 1.5f : 0.8f, 6f)
                    .sound(d.sound()).pushReaction(PushReaction.DESTROY).lightLevel(st -> light);
            if (d.type() != Type.TILE) p = p.noOcclusion();
            if (d.walkThrough()) p = p.noCollission();
            Block b = switch (d.type()) {
                case STRIP -> new LedStripBlock(p);
                case TILE -> new Block(p);
                default -> new LampBlock(p, d.mount(), d.north(), d.walkThrough());
            };
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, d.id());
            Registry.register(BuiltInRegistries.BLOCK, id, b);
            Rarity r = d.price() >= 50_000 ? Rarity.EPIC : d.kind() == Kind.LARGE ? Rarity.RARE : d.pokemon() || d.kind() == Kind.MEDIUM ? Rarity.UNCOMMON : Rarity.COMMON;
            String mount = d.type() == Type.TILE ? "tile" : d.type() == Type.STRIP ? "strip" : d.mount().name().toLowerCase(java.util.Locale.ROOT);
            Item it = Registry.register(BuiltInRegistries.ITEM, id, new LampBlock.LampItem(b, new Item.Properties().rarity(r), d.kind().key, mount, d.pokemon()));
            BLOCK_LIST.add(b);
            ITEM_LIST.add(it);
            PRICE_MAP.put(it, d.price());
            IDS.add(id);
        }
    }

    private LightingBlocks() {}

    /** The light level a piece gives with the current config. */
    private static int lightOf(Def d) {
        LightingConfig c = LightingConfig.INSTANCE;
        return d.mount() == LampBlock.Mount.CEILING && d.kind() != Kind.OTHER ? c.ceilingLampLight : Math.min(d.light(), c.otherLightMax);
    }

    /** Call from TcgShop.init (after TcgBlocks): registers the collection (class load) and gives every piece its decoration points. */
    public static void init() {
        for (Def d : DEFS) DecorScore.register(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, d.id()), d.points());
    }

    /** Is this one of the Lighting pieces (sold by the Furniture Seller / Wholesaler / phone app, "lighting" category)? */
    public static boolean isCatalog(@Nullable ResourceLocation id) {
        return id != null && IDS.contains(id);
    }

    // ------------------------------------------------------------------ self-test

    /**
     * /tcgshop debug selftest "lighting" (1.4.0 F7): 40 pieces (10 large / 10 medium / 10 small ceiling lamps, 10 of the 30
     * Pokemon-themed, 10 other forms); catalog (lighting category, price, buyback below every purchase price, fixed price),
     * decoration points and light; every lamp placed on its support in the four facings and dropped when the support goes;
     * LED strips joining; and the client assets (blockstate -> models -> textures, element bounds) resolve from the mod's
     * resources. Returns a short summary.
     */
    public static String selfTest(ServerLevel w, BlockPos base) {
        List<String> bad = new ArrayList<>();
        int large = 0, medium = 0, small = 0, others = 0, poke = 0, placed = 0;
        for (Def d : DEFS) {
            switch (d.kind()) {
                case LARGE -> large++;
                case MEDIUM -> medium++;
                case SMALL -> small++;
                default -> others++;
            }
            if (d.pokemon()) poke++;
        }
        if (large != 10 || medium != 10 || small != 10 || others != 10 || poke != 10)
            bad.add("expected 10/10/10 lamps + 10 forms, 10 Pokemon; got " + large + "/" + medium + "/" + small + " + " + others + ", " + poke);
        if (new HashSet<>(ITEM_LIST).size() != DEFS.size() || IDS.size() != DEFS.size()) bad.add("duplicate ids");
        Direction[] facings = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        for (int n = 0; n < DEFS.size(); n++) {
            Def d = DEFS.get(n);
            Block b = BLOCK_LIST.get(n);
            Item it = ITEM_LIST.get(n);
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(it);
            if (!isCatalog(id) || !FurnitureShop.ownCatalog(id) || !"lighting".equals(FurnitureShop.category(id)))
                bad.add(id + " not in the furniture catalog (lighting)");
            long basePrice = FurnitureShop.basePrice(id);
            if (basePrice != d.price() && (dev.tcgshop.EconomyConfig.INSTANCE.itemPrices == null || !dev.tcgshop.EconomyConfig.INSTANCE.itemPrices.containsKey(id.toString())))
                bad.add(id + " price " + basePrice + " != " + d.price());
            long sell = FurnitureShop.sellPrice(id, FurnitureShop.KIND_SELLER);
            long cheapest = Math.min(FurnitureShop.buyPrice(id, FurnitureShop.KIND_SELLER), Math.min(FurnitureShop.buyPrice(id, FurnitureShop.KIND_PHONE),
                    FurnitureShop.buyPrice(id, FurnitureShop.KIND_WHOLESALER)));
            if (sell >= cheapest) bad.add(id + " buyback " + sell + " >= price " + cheapest);
            if (ShopServer.priceOf(new ItemStack(it), 1.0) <= 0) bad.add(id + " has no fixed price");
            if (DecorScore.points(id) != d.points() || DecorScore.points(new ItemStack(it)) != d.points()) bad.add(id + " decoration points");
            if (b.defaultBlockState().getLightEmission() != lightOf(d) || lightOf(d) <= 0) bad.add(id + " light " + b.defaultBlockState().getLightEmission());
            if (b.defaultBlockState().hasBlockEntity()) bad.add(id + " must not have a block entity");
            // placing on its support, then removing the support
            if (b instanceof LampBlock lamp) {
                for (Direction f : facings) {
                    BlockPos pos = base, sup = switch (lamp.mount()) {
                        case CEILING -> pos.above();
                        case WALL -> pos.relative(f.getOpposite());
                        case FLOOR -> pos.below();
                    };
                    w.setBlockAndUpdate(sup, Blocks.STONE.defaultBlockState());
                    BlockState st = b.defaultBlockState().setValue(LampBlock.FACING, f);
                    if (!st.canSurvive(w, pos)) { bad.add(id + " " + f + " cannot hang on stone"); w.removeBlock(sup, false); continue; }
                    w.setBlockAndUpdate(pos, st);
                    placed++;
                    VoxelShape outline = w.getBlockState(pos).getShape(w, pos);
                    if (outline.isEmpty()) bad.add(id + " " + f + " has no outline");
                    else if (outline.min(Direction.Axis.X) < 0 || outline.min(Direction.Axis.Y) < 0 || outline.min(Direction.Axis.Z) < 0
                            || outline.max(Direction.Axis.X) > 1 || outline.max(Direction.Axis.Y) > 1 || outline.max(Direction.Axis.Z) > 1)
                        bad.add(id + " " + f + " outline leaves its block");
                    w.removeBlock(sup, false);
                    if (w.getBlockState(pos).is(b)) { bad.add(id + " " + f + " stays without its support"); w.removeBlock(pos, false); }
                    for (var e : w.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(3))) e.discard();
                }
            }
        }
        // LED strips join their neighbours (and let go when one is removed)
        Block strip = BLOCK_LIST.get(indexOf("light_led_strip"));
        BlockPos a = base, c = base.east();
        w.setBlockAndUpdate(a.below(), Blocks.STONE.defaultBlockState());
        w.setBlockAndUpdate(c.below(), Blocks.STONE.defaultBlockState());
        w.setBlockAndUpdate(a, strip.defaultBlockState());
        w.setBlockAndUpdate(c, strip.defaultBlockState().setValue(LedStripBlock.WEST, true));
        if (!w.getBlockState(a).getValue(LedStripBlock.EAST)) bad.add("LED strip did not join its neighbour");
        w.removeBlock(c, false);
        if (w.getBlockState(a).getValue(LedStripBlock.EAST)) bad.add("LED strip still joined after the neighbour went");
        w.removeBlock(a, false);
        w.removeBlock(a.below(), false);
        w.removeBlock(c.below(), false);
        String assets = assetCheck(bad);
        if (!bad.isEmpty())
            throw new IllegalStateException(bad.size() + " lighting checks failed, e.g. " + bad.subList(0, Math.min(8, bad.size())));
        return DEFS.size() + " pieces, " + placed + " placements, " + assets;
    }

    private static int indexOf(String id) {
        for (int i = 0; i < DEFS.size(); i++) if (DEFS.get(i).id().equals(id)) return i;
        throw new IllegalStateException("no lighting piece " + id);
    }

    /**
     * Every blockstate (variants or multipart) points to models that exist, every face texture is defined, every element
     * stays inside the model limits (-16..32) and every texture file exists (from the mod's resources on the classpath).
     */
    private static String assetCheck(List<String> bad) {
        ClassLoader cl = LightingBlocks.class.getClassLoader();
        if (cl.getResource("assets/tcgshop/blockstates/wide_door.json") == null) return "assets not on the classpath (skipped)";
        Set<String> models = new HashSet<>(), textures = new HashSet<>();
        for (Def d : DEFS) {
            com.google.gson.JsonObject bs = json(cl, "assets/tcgshop/blockstates/" + d.id() + ".json", bad);
            if (bs != null) {
                if (bs.has("variants")) {
                    for (var v : bs.getAsJsonObject("variants").entrySet()) models.add(v.getValue().getAsJsonObject().get("model").getAsString());
                } else if (bs.has("multipart")) {
                    for (var part : bs.getAsJsonArray("multipart"))
                        models.add(part.getAsJsonObject().getAsJsonObject("apply").get("model").getAsString());
                } else bad.add(d.id() + ": empty blockstate");
            }
            models.add("tcgshop:item/" + d.id());
            if (cl.getResource("data/tcgshop/loot_table/blocks/" + d.id() + ".json") == null) bad.add(d.id() + ": no loot table");
        }
        for (String m : models) {
            com.google.gson.JsonObject mo = json(cl, "assets/tcgshop/models/" + m.substring("tcgshop:".length()) + ".json", bad);
            if (mo == null) continue;
            if (!mo.has("elements")) {
                String parent = mo.has("parent") ? mo.get("parent").getAsString() : "";
                if (parent.startsWith("tcgshop:") && cl.getResource("assets/tcgshop/models/" + parent.substring("tcgshop:".length()) + ".json") == null)
                    bad.add(m + ": missing parent " + parent);
                if (mo.has("textures")) for (var t : mo.getAsJsonObject("textures").entrySet()) textures.add(t.getValue().getAsString());
                continue;
            }
            var tex = mo.getAsJsonObject("textures");
            for (var el : mo.getAsJsonArray("elements")) {
                var e = el.getAsJsonObject();
                for (String k : new String[]{"from", "to"})
                    for (var v : e.getAsJsonArray(k)) if (v.getAsDouble() < -16 || v.getAsDouble() > 32) bad.add(m + ": element out of bounds");
                for (var face : e.getAsJsonObject("faces").entrySet()) {
                    String key = face.getValue().getAsJsonObject().get("texture").getAsString().substring(1);
                    if (!tex.has(key)) bad.add(m + ": face texture #" + key + " undefined");
                }
            }
            for (var t : tex.entrySet()) textures.add(t.getValue().getAsString());
        }
        for (String t : textures) {
            if (!t.startsWith("tcgshop:")) { bad.add("foreign texture " + t); continue; }
            if (cl.getResource("assets/tcgshop/textures/" + t.substring("tcgshop:".length()) + ".png") == null) bad.add("missing texture " + t);
        }
        return models.size() + " models / " + textures.size() + " textures resolved";
    }

    @Nullable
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
