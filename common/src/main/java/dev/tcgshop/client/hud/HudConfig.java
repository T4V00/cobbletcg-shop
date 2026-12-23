package dev.tcgshop.client.hud;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.masterball.api.platform.Platform;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 2.3.0: client-only HUD layout (config/tcgshop-hud.json): per element visibility, scale, opacity, background opacity,
 * anchor and offset, plus "hide all" and the editor snapping. The 2.2.1 objectives HUD values of tcgshop-progress.json
 * (hudEnabled, hudScale, hudAnchor, hudOffX/Y, hudOpacity) are copied here once; that file keeps them untouched (it is
 * shared with the server side, which still reads its own copy).
 */
public final class HudConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-hud.json");

    private static HudConfig instance;

    public String _help = "HUD layout of MasterBall Traders. Easier in game: Options (Y) > HUD. anchor: 0 top-left, 1 top, 2 top-right, "
            + "3 left, 4 center, 5 right, 6 bottom-left, 7 bottom, 8 bottom-right; offX/offY: GUI pixels from there (+ right / down); "
            + "scale 0.5-2.0; opacity and background 0-100 (background -1 = not used by that element).";
    /** Hides every on-screen HUD element of the mod at once (speech bubbles and the controller highlight keep theirs). */
    public boolean hideAll = false;
    /** Layout editor: snap onto edges, centers and the margin while dragging. */
    public boolean snap = true;
    /** Layout editor: draw a 3x3 thirds grid. */
    public boolean grid = true;
    /** The objectives HUD values were copied from tcgshop-progress.json. */
    public boolean migratedProgress = false;
    public Map<String, Entry> elements = new LinkedHashMap<>();

    public static final class Entry {
        public boolean shown = true;
        public double scale = 1.0;
        public int opacity = 100;
        public int background = -1;
        public int anchor = 0;
        public int offX = 0, offY = 0;

        public Entry copy() {
            Entry e = new Entry();
            e.shown = shown;
            e.scale = scale;
            e.opacity = opacity;
            e.background = background;
            e.anchor = anchor;
            e.offX = offX;
            e.offY = offY;
            return e;
        }

        public void set(Entry o) {
            shown = o.shown;
            scale = o.scale;
            opacity = o.opacity;
            background = o.background;
            anchor = o.anchor;
            offX = o.offX;
            offY = o.offY;
        }

        public static Entry defaults(HudElements.Element el) {
            Entry e = new Entry();
            e.anchor = el.defAnchor();
            e.offX = el.defOffX();
            e.offY = el.defOffY();
            e.background = el.defBg();
            return e;
        }

        void clamp(HudElements.Element el) {
            scale = HudMath.clampScale(scale);
            opacity = HudMath.clampPct(opacity);
            background = el.defBg() < 0 ? -1 : HudMath.clampPct(background < 0 ? el.defBg() : background);
            anchor = Math.floorMod(anchor, HudMath.ANCHORS);
            offX = HudMath.clamp(offX, -HudMath.MAX_OFFSET, HudMath.MAX_OFFSET);
            offY = HudMath.clamp(offY, -HudMath.MAX_OFFSET, HudMath.MAX_OFFSET);
        }
    }

    public static HudConfig get() {
        if (instance == null) load();
        return instance;
    }

    public static Entry entry(String id) {
        HudConfig c = get();
        Entry e = c.elements.get(id);
        if (e == null) {
            HudElements.Element el = HudElements.get(id);
            c.elements.put(id, e = Entry.defaults(el));
        }
        return e;
    }

    public static void load() {
        HudConfig c = null;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) {
                c = GSON.fromJson(r, HudConfig.class);
            }
        } catch (Exception e) {
            dev.tcgshop.TcgShop.LOGGER.warn("Could not read {}", FILE, e);
        }
        if (c == null) c = new HudConfig();
        if (c.elements == null) c.elements = new LinkedHashMap<>();
        // every element present, in the registry order, with sane values
        Map<String, Entry> ordered = new LinkedHashMap<>();
        for (HudElements.Element el : HudElements.ALL) {
            Entry e = c.elements.get(el.id());
            if (e == null) e = Entry.defaults(el);
            e.clamp(el);
            ordered.put(el.id(), e);
        }
        c.elements = ordered;
        boolean dirty = !Files.exists(FILE);
        if (!c.migratedProgress) {
            migrateProgress(c);
            dirty = true;
        }
        instance = c;
        if (dirty) save();
    }

    /** Copies the 2.2.1 objectives HUD values of tcgshop-progress.json (as the client loaded it) once. */
    private static void migrateProgress(HudConfig c) {
        c.migratedProgress = true;
        try {
            dev.tcgshop.progress.ProgressConfig p = dev.tcgshop.progress.ProgressConfig.INSTANCE;
            Entry e = c.elements.get(HudElements.OBJECTIVES);
            e.shown = p.hudEnabled;
            e.scale = HudMath.clampScale(p.hudScale);
            e.background = HudMath.clampPct(p.hudOpacity);
            int[] a = HudMath.fromCorner(p.hudAnchor, p.hudOffX, p.hudOffY, e.scale);
            e.anchor = a[0];
            e.offX = a[1];
            e.offY = a[2];
        } catch (Throwable t) {
            dev.tcgshop.TcgShop.LOGGER.warn("Could not migrate the objectives HUD settings", t);
        }
    }

    public static void save() {
        if (instance == null) return;
        try (Writer w = Files.newBufferedWriter(FILE)) {
            GSON.toJson(instance, w);
        } catch (Exception e) {
            dev.tcgshop.TcgShop.LOGGER.warn("Could not save {}", FILE, e);
        }
    }

    /** Deep copy of every entry (the editors restore it on Cancel). */
    public static Map<String, Entry> snapshot() {
        Map<String, Entry> out = new LinkedHashMap<>();
        get().elements.forEach((k, v) -> out.put(k, v.copy()));
        return out;
    }

    public static void restore(Map<String, Entry> snap, boolean hideAll) {
        HudConfig c = get();
        snap.forEach((k, v) -> entry(k).set(v));
        c.hideAll = hideAll;
    }

    public static void reset(String id) {
        entry(id).set(Entry.defaults(HudElements.get(id)));
    }

    public static void resetAll() {
        for (HudElements.Element el : HudElements.ALL) reset(el.id());
        get().hideAll = false;
    }
}
