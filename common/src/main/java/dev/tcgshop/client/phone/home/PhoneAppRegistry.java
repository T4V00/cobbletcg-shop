package dev.tcgshop.client.phone.home;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0: every phone app by key (client only). Built-ins are registered first by {@link BuiltinApps} (today's order),
 * add-on apps from their client inits. Registration happens during client init only (render thread afterwards reads it).
 */
public final class PhoneAppRegistry {
    private PhoneAppRegistry() {}

    private static final Map<String, AppDef> APPS = new LinkedHashMap<>();
    private static List<AppDef> all = List.of();
    private static final List<String> KEYS = new ArrayList<>();

    /** Client init only; a duplicate key throws IllegalStateException. */
    public static synchronized void register(AppDef def) {
        if (!BuiltinApps.isBuiltin(def.key())) BuiltinApps.register(); // built-ins always come first, whatever the init order
        if (APPS.containsKey(def.key())) throw new IllegalStateException("Duplicate phone app: " + def.key());
        if (def.panel() == null && def.tap() == null && !BuiltinApps.isBuiltin(def.key()))
            throw new IllegalStateException("Phone app " + def.key() + " needs a panel or a tap");
        APPS.put(def.key(), def);
        all = Collections.unmodifiableList(new ArrayList<>(APPS.values()));
        KEYS.add(def.key());
    }

    @Nullable
    public static AppDef get(String key) { return APPS.get(key); }

    /** Registration order (built-ins first). */
    public static List<AppDef> all() { return all; }

    /** Keys in registration order (do not modify). */
    public static List<String> keys() { return KEYS; }

    /** Apps shown right now (a new list). */
    public static List<AppDef> visible() {
        List<AppDef> out = new ArrayList<>();
        for (AppDef a : all) if (visible(a)) out.add(a);
        return out;
    }

    /** Whether an app is shown (a failing supplier hides it). */
    public static boolean visible(AppDef a) {
        // 2.1.1: a Basic Phone shows only its apps (Market + Upgrades); the layout keeps every other app's slot
        if (dev.tcgshop.client.phone.PhoneClient.basic && !dev.tcgshop.phone.BasicPhone.allows(a.key())) return false;
        try {
            return a.visible().getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }
}
