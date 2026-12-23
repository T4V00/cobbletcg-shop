package dev.tcgshop.world.anchor;

import dev.tcgshop.TcgShop;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0 (Phase 5): anchor kind -> handler. Kinds: "shop" (village card shops, NPCSHOP), "tower" (TOWER), "gym" (GYMS).
 * An anchor whose kind has no handler only ticks its (cheap) timer.
 */
public final class StructureAnchors {
    private StructureAnchors() {}

    /** Anchor kind of the village card shops. */
    public static final String SHOP = "shop";

    private static final Map<String, AnchorHandler> HANDLERS = new ConcurrentHashMap<>();

    public static void register(String kind, AnchorHandler h) {
        AnchorHandler old = HANDLERS.put(kind, h);
        if (old != null && old != h) TcgShop.LOGGER.warn("[anchor] handler for kind '{}' replaced", kind);
    }

    @Nullable
    public static AnchorHandler handler(String kind) {
        return HANDLERS.get(kind);
    }
}
