package dev.tcgshop.world.protect;

import dev.tcgshop.shop.ShopZones;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0 (Phase 5): every protected area of a level, collected from the owners' providers: player shops (SHOP_ZONE,
 * registered here), village card shops (NPC_SHOP), TCG Towers (TOWER), TCG Gyms (GYM) and prefab shops being built
 * (PREFAB_SITE). Used by the explosion, piston, mob-grief and enderman mixins, CollectorHunt, MansionService,
 * ShopCoreBlock and WanderingDuelists. Server side only.
 * <p>
 * Providers must be cheap (a scan of an in-memory list, no chunk access): {@link #protects} runs for every block a mob
 * destroys and every explosion. Boxes: min inclusive, max exclusive (the ShopZones.Zone.contains test).
 */
public final class ProtectedBoxes {
    private ProtectedBoxes() {}

    public enum Kind { SHOP_ZONE, NPC_SHOP, TOWER, GYM, PREFAB_SITE, SANCTUARY }

    /** A protected box; id unique per level (shop zone UUID, structure id...). */
    public record Box(Kind kind, String id, AABB box) {
        public boolean contains(BlockPos p) {
            return p.getX() >= box.minX && p.getX() < box.maxX && p.getY() >= box.minY && p.getY() < box.maxY
                    && p.getZ() >= box.minZ && p.getZ() < box.maxZ;
        }
    }

    /** Adds the boxes of its kind that intersect `area` to `out`. */
    @FunctionalInterface
    public interface Provider {
        void collect(ServerLevel level, AABB area, List<Box> out);
    }

    private static final Map<Kind, List<Provider>> PROVIDERS = new EnumMap<>(Kind.class);

    static {
        for (Kind k : Kind.values()) PROVIDERS.put(k, new CopyOnWriteArrayList<>());
        // 1.9.0: player shops (the zones ShopProtection, the explosion and piston mixins always guarded)
        register(Kind.SHOP_ZONE, (level, area, out) -> {
            for (ShopZones.Zone z : ShopZones.get(level).all()) {
                AABB b = z.box();
                if (b.intersects(area)) out.add(new Box(Kind.SHOP_ZONE, z.id.toString(), b));
            }
        });
    }

    /** Loads the class (and so the player-shop provider). */
    public static void init() {}

    /** Called from the owner's register() (several providers per kind are allowed). */
    public static void register(Kind kind, Provider p) {
        PROVIDERS.get(kind).add(p);
    }

    /** Removes a provider again (selftests). */
    public static void unregister(Kind kind, Provider p) {
        PROVIDERS.get(kind).remove(p);
    }

    /** Every box intersecting `area` (any kind). */
    public static List<Box> near(ServerLevel level, AABB area) {
        List<Box> out = new ArrayList<>(2);
        for (Kind k : Kind.values()) collect(level, area, k, out);
        return out;
    }

    private static void collect(ServerLevel level, AABB area, Kind k, List<Box> out) {
        for (Provider p : PROVIDERS.get(k)) {
            try {
                p.collect(level, area, out);
            } catch (RuntimeException e) {
                dev.tcgshop.TcgShop.LOGGER.warn("[protect] {} provider failed: {}", k, e.toString());
            }
        }
    }

    /** The box holding this position, or null. */
    @Nullable
    public static Box at(ServerLevel level, BlockPos pos) {
        for (Box b : near(level, new AABB(pos))) if (b.contains(pos)) return b;
        return null;
    }

    public static boolean protects(ServerLevel level, BlockPos pos) {
        return at(level, pos) != null;
    }

    /** Does any box of these kinds (no kinds = any kind) intersect `area`? */
    public static boolean intersects(ServerLevel level, AABB area, Kind... kinds) {
        List<Box> out = new ArrayList<>(2);
        if (kinds.length == 0) {
            for (Kind k : Kind.values()) {
                collect(level, area, k, out);
                if (!out.isEmpty()) return true;
            }
            return false;
        }
        for (Kind k : kinds) {
            collect(level, area, k, out);
            if (!out.isEmpty()) return true;
        }
        return false;
    }
}
