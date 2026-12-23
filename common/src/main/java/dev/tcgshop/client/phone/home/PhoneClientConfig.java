package dev.tcgshop.client.phone.home;

import dev.tcgshop.client.phone.PhoneWallpaper;

/**
 * 2.0.0: the phone's client-only options and home layout, kept in the "home" object of
 * {@code config/tcgshop-phone-client.json} (the file PhoneWallpaper writes; its wallpaper fields are unchanged). The
 * layout is migrated lazily, the first time it is needed after every app has registered, and again if apps are added
 * later.
 */
public final class PhoneClientConfig {
    private PhoneClientConfig() {}

    private static PhoneLayout layout;
    private static int appsSeen = -1;

    /** The current layout (migrated against the registered apps). */
    public static PhoneLayout layout() {
        if (PhoneAppRegistry.keys().isEmpty()) BuiltinApps.register(); // never migrate against an empty registry (it would drop everything)
        int n = PhoneAppRegistry.keys().size();
        if (layout == null || n != appsSeen) {
            boolean had = layout != null;
            layout = read(had ? layout.toJson() : PhoneWallpaper.home());
            appsSeen = n;
            if (!had || !layout.toJson().equals(PhoneWallpaper.home())) save();
        }
        return layout;
    }

    /** 2.4.0: never fails: a saved layout that cannot be read at all gives the default one. */
    private static PhoneLayout read(@org.jetbrains.annotations.Nullable com.google.gson.JsonObject saved) {
        try {
            return PhoneLayout.migrate(saved, PhoneAppRegistry.keys());
        } catch (RuntimeException e) {
            dev.tcgshop.TcgShop.LOGGER.warn("Phone home layout could not be read, using the default one", e);
            return PhoneLayout.migrate(null, PhoneAppRegistry.keys());
        }
    }

    /** 2.4.0: the two apps of a Basic Phone, never saved (the full phone's layout stays as it is meanwhile). */
    private static final PhoneLayout BASIC = PhoneLayout.migrate(null, java.util.List.of("market"));

    static {
        BASIC.pages.get(0).set(0, "market");
        BASIC.pages.get(0).set(1, "upgrades");
        BASIC.dock.set(0, "");
    }

    /** 2.4.0: the layout the home screen shows: the player's, or the two apps of a Basic Phone. */
    static PhoneLayout shown() { return dev.tcgshop.client.phone.PhoneClient.basic ? BASIC : layout(); }

    /** 2.4.0: the lock state of this world was applied once; from then on an app that unlocks gets a "new" dot. */
    private static boolean locksKnown;
    private static final java.util.Set<String> LOCKED = new java.util.LinkedHashSet<>();

    /** 2.4.0: moves apps to and from the "Not unlocked" page; the home screen calls it every frame (cheap when nothing changed). */
    static boolean syncLocks() {
        if (!dev.tcgshop.client.phone.PhoneClient.synced || dev.tcgshop.client.phone.PhoneClient.basic) return false;
        PhoneLayout l = layout();
        LOCKED.clear();
        for (AppDef a : PhoneAppRegistry.all()) if (AppLocks.locked(a)) LOCKED.add(a.key());
        boolean changed = l.applyLocks(LOCKED, locksKnown);
        locksKnown = true;
        if (changed) save();
        return changed;
    }

    /** 2.4.0: left the world: the next one's locks are not news. */
    static void forgetLocks() { locksKnown = false; }

    /** 2.4.0: the app was opened: no "new" dot any more. */
    public static void opened(String key) {
        if (layout().fresh.remove(key)) save();
    }

    /** Writes the layout and options (with the wallpaper) to the client config file. */
    public static void save() {
        if (layout != null) PhoneWallpaper.saveHome(layout.toJson());
    }

    /** Back to the default layout (custom icons and options are kept). */
    public static void resetLayout() {
        PhoneLayout old = layout();
        com.google.gson.JsonObject o = old.toJson();
        o.remove("pages");
        o.remove("dock");
        o.remove("folders");
        o.remove("removed"); // 2.4.0
        o.remove("locked");
        o.remove("lockedFrom");
        o.remove("fresh");
        layout = read(o);
        locksKnown = false; // the locked apps go back to their page without counting as news
        save();
    }

    /** Forgets the loaded layout (the file is read again on next use). */
    public static void reload() {
        layout = null;
        appsSeen = -1;
    }

    public static boolean labels() { return layout().labels; }

    public static boolean haptics() { return layout().haptics; }

    public static boolean clock24() { return layout().clock24; }

    public static boolean dataSaver() { return layout().dataSaver; }

    /** Whether notices of that category (messages|shop|social|events|system) are shown. */
    public static boolean notify(String category) { return layout().notify(category); }
}
