package dev.tcgshop.client.binder;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.masterball.api.platform.Platform;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 2.0.0: when each card was last obtained, for the General Binder sort "recently obtained". Client side only: the times
 * come from collection syncs (a key whose count went up after the first sync of the session) and are kept in
 * config/tcgshop-binder-recent.json (at most {@link #MAX} keys, the oldest dropped). Keys are binder keys: a card id,
 * or "#" + signature for a print variant / graded copy. Render thread only.
 */
public final class RecentObtained {
    public static final int MAX = 2000;
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-binder-recent.json");
    private static final long SAVE_EVERY_MS = 5000;
    private static final Object IO_LOCK = new Object();

    private static final Map<String, Long> TIMES = new HashMap<>();
    private static boolean loaded, dirty;
    private static long lastSave;
    /** Bumped on every change (screens key their sort on it). */
    private static int version;

    private RecentObtained() {}

    public static int version() {
        return version;
    }

    /** Last time (epoch ms) this key's count went up, or 0. */
    public static long time(String key) {
        ensureLoaded();
        Long t = TIMES.get(key);
        return t == null ? 0 : t;
    }

    public static void note(String key, long now) {
        ensureLoaded();
        TIMES.put(key, now);
        dirty = true;
        version++;
        if (TIMES.size() > MAX + 200) prune();
    }

    /** Full sync: every key whose count is higher than before (only after the session's first sync). */
    public static void onSync(Map<String, Integer> before, Map<String, Integer> after, boolean hadSync) {
        if (!hadSync || after == null) return;
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Integer> e : after.entrySet()) {
            Integer v = e.getValue();
            if (v == null || v <= 0) continue;
            Integer old = before == null ? null : before.get(e.getKey());
            if (old == null || v > old) note(e.getKey(), now);
        }
    }

    /** Delta sync: put = the new counts of the changed keys. */
    public static void onDelta(Map<String, Integer> before, Map<String, Integer> put) {
        if (put == null || put.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Integer> e : put.entrySet()) {
            Integer v = e.getValue();
            if (v == null || v <= 0) continue;
            Integer old = before == null ? null : before.get(e.getKey());
            if (old == null || v > old) note(e.getKey(), now);
        }
    }

    /** Called from ClientCollection.tick: writes the file at most every few seconds, off the render thread. */
    public static void tick() {
        if (!dirty) return;
        long now = System.currentTimeMillis();
        if (now - lastSave < SAVE_EVERY_MS) return;
        saveAsync();
    }

    /** Writes pending changes now (binder closed). */
    public static void flush() {
        if (dirty) saveAsync();
    }

    private static void prune() {
        List<Map.Entry<String, Long>> l = new ArrayList<>(TIMES.entrySet());
        l.sort(Map.Entry.comparingByValue());
        int drop = l.size() - MAX;
        for (int i = 0; i < drop; i++) TIMES.remove(l.get(i).getKey());
    }

    private static void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        try {
            if (!Files.exists(FILE)) return;
            try (Reader r = Files.newBufferedReader(FILE)) {
                JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
                JsonObject times = o.has("times") && o.get("times").isJsonObject() ? o.getAsJsonObject("times") : new JsonObject();
                for (String k : times.keySet()) {
                    try { TIMES.put(k, times.get(k).getAsLong()); } catch (RuntimeException ignored) {}
                }
                if (TIMES.size() > MAX) prune();
            }
        } catch (Exception e) {
            dev.tcgshop.TcgShop.LOGGER.warn("Could not read {}: {}", FILE, e.toString());
        }
    }

    private static void saveAsync() {
        dirty = false;
        lastSave = System.currentTimeMillis();
        JsonObject o = new JsonObject();
        o.addProperty("v", 1);
        JsonObject times = new JsonObject();
        for (Map.Entry<String, Long> e : TIMES.entrySet()) times.addProperty(e.getKey(), e.getValue());
        o.add("times", times);
        String json = o.toString();
        net.minecraft.Util.ioPool().execute(() -> {
            synchronized (IO_LOCK) { // one writer at a time
                try (Writer w = Files.newBufferedWriter(FILE)) {
                    w.write(json);
                } catch (Exception e) {
                    dev.tcgshop.TcgShop.LOGGER.warn("Could not save {}: {}", FILE, e.toString());
                }
            }
        });
    }
}
