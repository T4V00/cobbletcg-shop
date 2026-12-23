package dev.tcgshop.compat;

import dev.tcgshop.TcgShop;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * 1.9.0 (Phase 5b): soft compat with Xaero's Minimap (client only, reflection only, no compile dependency). Adds a
 * waypoint to the current world's current waypoint set and saves it. Tested against the 24.x+ "hud" API
 * (xaero.hud.minimap.BuiltInHudModules.MINIMAP -> MinimapSession -> MinimapWorldManager -> MinimapWorld ->
 * WaypointSet.add(Waypoint)). Without Xaero, or with an API it does not know, it does nothing (one debug log line).
 */
public final class XaeroWaypoints {
    private XaeroWaypoints() {}

    private static Boolean present;
    private static boolean warned;

    public static boolean available() {
        if (present == null) {
            try {
                Class.forName("xaero.hud.minimap.BuiltInHudModules", false, XaeroWaypoints.class.getClassLoader());
                present = true;
            } catch (Throwable t) {
                present = false;
            }
        }
        return present;
    }

    /**
     * Adds a waypoint (client thread). initials: 1-2 letters shown on the minimap; argb: the closest of Xaero's 16
     * colours is used. Duplicates (same name and position) are skipped.
     */
    public static void add(int x, int y, int z, String name, String initials, int argb) {
        if (!available()) return;
        try {
            // 1.9.0: methods are looked up on the public API types (the runtime classes may be package-private)
            Class<?> mods = Class.forName("xaero.hud.minimap.BuiltInHudModules");
            Class<?> hudModule = Class.forName("xaero.hud.module.HudModule");
            Class<?> sessionClass = Class.forName("xaero.hud.minimap.module.MinimapSession");
            Class<?> managerClass = Class.forName("xaero.hud.minimap.world.MinimapWorldManager");
            Class<?> worldClass = Class.forName("xaero.hud.minimap.world.MinimapWorld");
            Class<?> setClass = Class.forName("xaero.hud.minimap.waypoint.set.WaypointSet");
            Class<?> ioClass = Class.forName("xaero.hud.minimap.world.io.MinimapWorldManagerIO");
            Class<?> wpClass = Class.forName("xaero.common.minimap.waypoints.Waypoint");
            Object module = mods.getField("MINIMAP").get(null);
            Object session = hudModule.getMethod("getCurrentSession").invoke(module);
            if (session == null) return;
            Object manager = sessionClass.getMethod("getWorldManager").invoke(session);
            Object world = manager == null ? null : managerClass.getMethod("getCurrentWorld").invoke(manager);
            if (world == null) return;
            Object set = worldClass.getMethod("getCurrentWaypointSet").invoke(world);
            if (set == null) return;
            if (exists(setClass, set, wpClass, x, z, name)) return;
            Constructor<?> ctor = wpClass.getConstructor(int.class, int.class, int.class, String.class, String.class, int.class);
            Object wp = ctor.newInstance(x, y, z, name, initials, colorIndex(argb));
            setClass.getMethod("add", wpClass).invoke(set, wp);
            Object io = sessionClass.getMethod("getWorldManagerIO").invoke(session);
            if (io != null) ioClass.getMethod("saveWorld", worldClass).invoke(io, world);
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                TcgShop.LOGGER.debug("[gyms] Xaero waypoint skipped: {}", t.toString());
            }
        }
    }

    private static boolean exists(Class<?> setClass, Object set, Class<?> wpClass, int x, int z, String name) {
        try {
            Object list = setClass.getMethod("getWaypoints").invoke(set);
            if (!(list instanceof Iterable<?> it)) return false;
            Method gx = wpClass.getMethod("getX"), gz = wpClass.getMethod("getZ"), gn = wpClass.getMethod("getName");
            for (Object w : it)
                if (((Number) gx.invoke(w)).intValue() == x && ((Number) gz.invoke(w)).intValue() == z && name.equals(gn.invoke(w))) return true;
        } catch (Throwable ignored) {
            // older API: no duplicate check
        }
        return false;
    }

    /** Xaero's 16 waypoint colours are the chat colours 0..15: the nearest one by RGB distance. */
    static int colorIndex(int argb) {
        int[] rgb = {0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA, 0x555555, 0x5555FF, 0x55FF55, 0x55FFFF,
                0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};
        int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255, best = 0;
        long bd = Long.MAX_VALUE;
        for (int i = 0; i < rgb.length; i++) {
            int dr = r - ((rgb[i] >> 16) & 255), dg = g - ((rgb[i] >> 8) & 255), db = b - (rgb[i] & 255);
            long dd = (long) dr * dr + (long) dg * dg + (long) db * db;
            if (dd < bd) { bd = dd; best = i; }
        }
        return best;
    }
}
