package dev.tcgshop.world.design;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0 (Phase 5): a structure design, design JSON v2 (research_2_0/phase5_contract.md), read from the mod jar:
 * data/tcgshop/&lt;folder&gt;/&lt;id&gt;.json with data/tcgshop/&lt;folder&gt;/index.json listing the ids. Folders:
 * tcgshop_village_shop (tools/gen_village_shops.py), tcgshop_tower, tcgshop_gym, tcgshop_prefab. Checked by
 * tools/validate_designs.py.
 * <p>
 * Frame (ParkDesign convention): authored facing SOUTH, +z = from the street into the building, the front / door wall at
 * low z; y = 0 is the solid sub-floor (except the anchor cell), the walkable floor is y = 1. For another facing everything
 * turns around the anchor like a vanilla template ({@link #rotation}): positions with BlockPos.rotate, block states with
 * BlockState.rotate. Marker facings are given in the authored frame ({@link #markerFacing} turns them).
 * <p>
 * Thread safe: the cache is a ConcurrentHashMap and a design is immutable once built, so worldgen threads may read it.
 * A data pack cannot change a design (jar only), so a structure saved with a design id keeps building the same way.
 */
public final class StructureDesign {
    public final String folder, id, kind, nameKey, archetype, theme, focus;
    public final int w, h, d, ax, ay, az;
    public final BlockState[] palette;
    /** Static blocks: x, y, z, palette index. */
    public final int[] blocks;
    /** Cells that become air: x, y, z. */
    public final int[] clear;
    /** Palette index of the block filled under the y = 0 layer down to solid ground, or -1. */
    public final int foundation;

    public record Marker(String type, int x, int y, int z, Direction facing, String kind, int floor, String text) {}

    private final List<Marker> markers;

    private static final Map<String, Optional<StructureDesign>> CACHE = new ConcurrentHashMap<>();
    private static final Map<String, List<String>> INDEX = new ConcurrentHashMap<>();

    /** 2.7.0: palette entries this game does not know (placed as air); empty for a design that is fine here. */
    public final List<String> unknown = new ArrayList<>();

    private StructureDesign(String folder, JsonObject o) {
        this.folder = folder;
        id = str(o, "id");
        kind = str(o, "kind");
        nameKey = str(o, "nameKey");
        archetype = str(o, "archetype");
        theme = str(o, "theme");
        focus = str(o, "focus");
        int[] size = ints(o.get("size")), anchor = ints(o.get("anchor"));
        w = size[0];
        h = size[1];
        d = size[2];
        ax = anchor[0];
        ay = anchor[1];
        az = anchor[2];
        JsonArray pal = o.getAsJsonArray("palette");
        palette = new BlockState[pal.size()];
        for (int i = 0; i < pal.size(); i++) palette[i] = parse(pal.get(i).getAsString(), unknown);
        blocks = ints(o.get("blocks"));
        clear = ints(o.get("clear"));
        foundation = o.has("foundation") ? o.get("foundation").getAsInt() : -1;
        List<Marker> ms = new ArrayList<>();
        if (o.has("markers")) for (JsonElement e : o.getAsJsonArray("markers")) {
            JsonObject m = e.getAsJsonObject();
            int[] p = ints(m.get("pos"));
            Direction f = Direction.byName(m.has("facing") ? m.get("facing").getAsString() : "north");
            if (f == null || f.getAxis().isVertical()) f = Direction.NORTH;
            ms.add(new Marker(str(m, "type"), p[0], p[1], p[2], f, str(m, "kind"), m.has("floor") ? m.get("floor").getAsInt() : 0, str(m, "text")));
        }
        markers = Collections.unmodifiableList(ms);
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    private static int[] ints(@Nullable JsonElement e) {
        if (e == null || !e.isJsonArray()) return new int[0];
        JsonArray a = e.getAsJsonArray();
        int[] out = new int[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsInt();
        return out;
    }

    private static BlockState parse(String s, List<String> unknown) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), s, false).blockState();
        } catch (Exception e) {
            TcgShop.LOGGER.warn("[design] bad block state {} ({})", s, e.getMessage());
            unknown.add(s);
            return Blocks.AIR.defaultBlockState();
        }
    }

    // ---------------------------------------------------------------- loading

    /** The design (loaded once from the mod jar); null if the file is missing or broken. */
    @Nullable
    public static StructureDesign get(String folder, String id) {
        if (folder == null || id == null || folder.isEmpty() || id.isEmpty()) return null;
        return CACHE.computeIfAbsent(folder + "/" + id, k -> Optional.ofNullable(load(folder, id))).orElse(null);
    }

    @Nullable
    private static StructureDesign load(String folder, String id) {
        String path = "data/tcgshop/" + folder + "/" + id + ".json";
        try (InputStream in = StructureDesign.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                TcgShop.LOGGER.error("[design] missing design {}", path);
                return null;
            }
            return new StructureDesign(folder, JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (Exception e) {
            TcgShop.LOGGER.error("[design] could not read design {}", path, e);
            return null;
        }
    }

    /** Design ids of a folder, from data/tcgshop/&lt;folder&gt;/index.json (cached; empty when missing). */
    public static List<String> ids(String folder) {
        return INDEX.computeIfAbsent(folder, f -> {
            String path = "data/tcgshop/" + f + "/index.json";
            List<String> out = new ArrayList<>();
            try (InputStream in = StructureDesign.class.getClassLoader().getResourceAsStream(path)) {
                if (in != null) for (JsonElement e : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray())
                    out.add(e.getAsString());
                else TcgShop.LOGGER.error("[design] missing index {}", path);
            } catch (Exception e) {
                TcgShop.LOGGER.error("[design] could not read index {}", path, e);
            }
            return Collections.unmodifiableList(out);
        });
    }

    // ---------------------------------------------------------------- geometry

    /** Rotation that turns the authored design (forward = south) to face `facing` (same as ParkDesign.rotation). */
    public static Rotation rotation(Direction facing) {
        return switch (facing) {
            case WEST -> Rotation.CLOCKWISE_90;
            case NORTH -> Rotation.CLOCKWISE_180;
            case EAST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    /** World position of design cell (x, y, z) when the anchor cell sits at `anchor`. */
    public BlockPos world(BlockPos anchor, Direction facing, int x, int y, int z) {
        return anchor.offset(new BlockPos(x - ax, y - ay, z - az).rotate(rotation(facing)));
    }

    public BlockState state(int pi, Direction facing) {
        BlockState s = pi >= 0 && pi < palette.length ? palette[pi] : Blocks.AIR.defaultBlockState();
        return s.rotate(rotation(facing));
    }

    /** World box of the whole design grid (max exclusive). */
    public AABB box(BlockPos anchor, Direction facing) {
        BoundingBox b = boundingBox(anchor, facing);
        return new AABB(b.minX(), b.minY(), b.minZ(), b.maxX() + 1, b.maxY() + 1, b.maxZ() + 1);
    }

    /** World bounding box of the whole design grid (inclusive, like structure pieces). */
    public BoundingBox boundingBox(BlockPos anchor, Direction facing) {
        BlockPos a = world(anchor, facing, 0, 0, 0), b = world(anchor, facing, w - 1, h - 1, d - 1);
        return new BoundingBox(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
    }

    /** All markers (authored frame). */
    public List<Marker> markers() {
        return markers;
    }

    /** Markers of one type ("keeper", "guard", "display"...), in file order. */
    public List<Marker> markers(String type) {
        List<Marker> out = new ArrayList<>();
        for (Marker m : markers) if (m.type().equals(type)) out.add(m);
        return out;
    }

    public BlockPos markerPos(BlockPos anchor, Direction facing, Marker m) {
        return world(anchor, facing, m.x(), m.y(), m.z());
    }

    public Direction markerFacing(Direction facing, Marker m) {
        return rotation(facing).rotate(m.facing());
    }
}
