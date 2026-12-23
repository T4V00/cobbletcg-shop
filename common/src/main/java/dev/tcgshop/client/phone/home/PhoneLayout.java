package dev.tcgshop.client.phone.home;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0: the phone home screen layout (pages, dock, folders, custom icons) and the phone's client options, as stored in
 * the "home" object of {@code config/tcgshop-phone-client.json}. Pure Java + Gson (NO client classes), so
 * {@link PhoneLayoutSelfTest} runs it on a server.
 * <p>
 * Slots hold an app key, {@code folder:<id>} or "" (empty). Page 0 has {@link #PAGE0_SLOTS} slots (the widgets sit above
 * it), the others {@link #PAGE_SLOTS}; the dock has {@link #DOCK} app keys (no folders).
 * <p>
 * 2.4.0 (version 2):
 * <ul>
 *   <li>The {@link #FIXED} apps always sit on page 0 or in the dock: they cannot be removed, put in a folder or moved to
 *       another page.</li>
 *   <li>A folder may hold folders, one level deep ("folder:" entries in {@link Folder#apps}). Default folders carry a
 *       {@link Folder#def} name (translated by the client until the player renames them) and are created on demand by
 *       {@link #placeDefault} following {@link #TREE}.</li>
 *   <li>Locked apps leave the pages for the {@link #locked} list ({@link #applyLocks}); an app unlocked during play goes
 *       to its default folder and is {@link #fresh} ("new" dot) until it is opened.</li>
 *   <li>{@link #migrate} turns any saved object (missing, old, garbage) into a valid layout for the apps registered now.
 *       A version 1 layout gets the default tree once and keeps the player's dock and named folders. Nothing is lost: an
 *       app that is not placed, locked or removed by the player goes to its default place.</li>
 * </ul>
 */
public final class PhoneLayout {
    public static final int VERSION = 2, PAGE0_SLOTS = 12, PAGE_SLOTS = 16, DOCK = 4, FOLDER_MAX = 9, MAX_PAGES = 10, NAME_MAX = 20;
    /** 2.4.0: always on page 0 (or in the dock). */
    public static final List<String> FIXED = List.of("market", "shop", "collection", "messages", "calls");
    public static final List<String> DEFAULT_DOCK = List.of("market", "shop", "collection", "messages");
    /** The default dock of version 1 (a player who never changed it gets the new one). */
    private static final List<String> OLD_DOCK = List.of("market", "shop", "collection", "prices");
    /** 2.4.0: apps that became part of another one (old layouts and custom icons follow it). */
    public static final Map<String, String> ALIAS = Map.of("prof_call", "calls", "furncall", "calls");
    public static final List<String> NOTIFY = List.of("messages", "shop", "social", "events", "system");
    public static final String FOLDER = "folder:";
    /** 2.4.0: the locked page's order: the player's own, nearest to unlock first, by name. */
    public static final int SORT_OWN = 0, SORT_NEAR = 1, SORT_NAME = 2;
    /** 2.4.0: folder of the apps without a default place. */
    public static final String MORE = "more";

    /** 2.4.0: default place of every app, in display order: "" = directly on page 0, "folder" or "folder/subfolder". */
    private static final Map<String, String> TREE = new LinkedHashMap<>();

    static {
        for (String k : FIXED) TREE.put(k, "");
        TREE.put("info", "");
        tree("business", "sell", "displays", "stats", "loans");
        tree("business/growth", "empire", "park", "helpers");
        tree("trainer", "gyms", "league", "tourney");
        tree("trainer/progress", "titles", "advancements", "ranking");
        tree("cards", "prices", "grade", "art");
        tree("cards/swaps", "trade", "wonder");
        tree("people", "partner_app", "friends");
        tree("settings", "settings", "upgrades");
    }

    private static void tree(String path, String... keys) {
        for (String k : keys) TREE.put(k, path);
    }

    /** 2.4.0: sets the default place of an add-on app ({@code AppDef.Builder.folder}). Fixed apps cannot be changed. */
    public static void defaultFolder(String key, String path) {
        if (!isFixed(key) && path != null && path.matches("[a-z0-9_]{1,16}(/[a-z0-9_]{1,16})?|")) TREE.put(key, path);
    }

    /** 2.4.0: default place of an app ("" = page 0, "folder", "folder/subfolder"). */
    public static String defaultPath(String key) { return TREE.getOrDefault(key, MORE); }

    public static boolean isFixed(String key) { return FIXED.contains(key); }

    /** A place on the home screen: a page slot, a dock slot or a slot inside a folder. */
    public record Loc(int kind, int page, int index, String folder) {
        public static final int PAGE = 0, DOCK_SLOT = 1, IN_FOLDER = 2;

        public static Loc page(int page, int index) { return new Loc(PAGE, page, index, ""); }

        public static Loc dock(int index) { return new Loc(DOCK_SLOT, 0, index, ""); }

        public static Loc folder(String id, int index) { return new Loc(IN_FOLDER, 0, index, id); }
    }

    public static final class Folder {
        /** The player's name ("" = the default name). */
        public String name;
        /** 2.4.0: default folder name ("business"; lang tcgshop.phonehome.folder.<def>), "" = made by the player. */
        public final String def;
        /** App keys and (2.4.0, top-level folders only) {@code folder:<id>} subfolders. */
        public final List<String> apps = new ArrayList<>();

        Folder(String name, String def) {
            this.name = name;
            this.def = def;
        }
    }

    public final List<List<String>> pages = new ArrayList<>();
    public final List<String> dock = new ArrayList<>();
    public final Map<String, Folder> folders = new LinkedHashMap<>();
    public final Map<String, IconSpec> icons = new LinkedHashMap<>();
    /** 2.4.0: apps the player took off the home screen (they stay in the App Library). */
    public final Set<String> removed = new LinkedHashSet<>();
    /** 2.4.0: apps still locked, in the player's order (they are on the "Not unlocked" page only). */
    public final List<String> locked = new ArrayList<>();
    /** 2.4.0: where a locked app was before ("p:page:slot", "d:slot", "f:folder:slot", "-" = removed). */
    private final Map<String, String> origin = new LinkedHashMap<>();
    /** 2.4.0: apps unlocked and not opened yet ("new" dot). */
    public final Set<String> fresh = new LinkedHashSet<>();
    public int lockedSort = SORT_NEAR;
    public boolean labels = true, haptics = true, clock24 = false, dataSaver = false;
    public final Map<String, Boolean> notify = new LinkedHashMap<>();

    private PhoneLayout() {
        for (String c : NOTIFY) notify.put(c, true);
    }

    public static int capacity(int page) { return page == 0 ? PAGE0_SLOTS : PAGE_SLOTS; }

    public static boolean isFolder(String slot) { return slot.startsWith(FOLDER); }

    public static String folderId(String slot) { return slot.substring(FOLDER.length()); }

    // ------------------------------------------------------------------ migration

    /**
     * A valid layout from a saved "home" object (null, an older version or garbage are all fine) for the apps registered
     * now ({@code registryKeys}, registration order).
     */
    public static PhoneLayout migrate(@Nullable JsonObject home, List<String> registryKeys) {
        PhoneLayout l = new PhoneLayout();
        Set<String> reg = new LinkedHashSet<>(registryKeys);
        if (home != null) {
            l.labels = bool(home, "labels", true);
            l.haptics = bool(home, "haptics", true);
            l.clock24 = bool(home, "clock24", false);
            l.dataSaver = bool(home, "dataSaver", false);
            JsonObject n = obj(home, "notify");
            for (String c : NOTIFY) l.notify.put(c, n == null || bool(n, c, true));
            // custom icons of registered apps only
            JsonObject ic = obj(home, "icons");
            if (ic != null) for (Map.Entry<String, JsonElement> e : ic.entrySet()) {
                String k = reg.contains(e.getKey()) ? e.getKey() : ALIAS.getOrDefault(e.getKey(), "");
                if (!reg.contains(k) || l.icons.containsKey(k)) continue;
                IconSpec s = IconSpec.fromJson(e.getValue());
                if (!s.isDefault()) l.icons.put(k, s);
            }
        }
        l.pages.add(blank(0));
        if (home == null || arr(home, "pages") == null) l.readDock(DEFAULT_DOCK, reg);
        else if (num(home, "v", 0) < 2) l.readOld(home, reg);
        else l.read(home, reg);
        l.placeMissing(reg);
        l.cleanFolders();
        l.trimEmptyPages();
        return l;
    }

    private void readDock(List<String> keys, Set<String> reg) {
        for (int i = 0; i < DOCK; i++) {
            String k = i < keys.size() ? keys.get(i) : "";
            dock.add(k != null && reg.contains(k) && !dock.contains(k) ? k : "");
        }
    }

    /** 2.4.0: a version 1 layout: its dock and its named folders are kept, everything else follows the default tree. */
    private void readOld(JsonObject home, Set<String> reg) {
        JsonArray dk = arr(home, "dock");
        List<String> old = strings(dk);
        old.replaceAll(k -> ALIAS.getOrDefault(k, k));
        readDock(dk == null || old.equals(OLD_DOCK) ? DEFAULT_DOCK : old, reg);
        Set<String> used = placed();
        List<Folder> own = new ArrayList<>();
        JsonObject fo = obj(home, "folders");
        Set<String> seen = new HashSet<>();
        if (fo != null) for (JsonElement pg : arr(home, "pages")) for (String slot : strings(pg.isJsonArray() ? pg.getAsJsonArray() : null)) {
            if (!isFolder(slot) || !seen.add(slot)) continue;
            JsonObject f = obj(fo, folderId(slot));
            String name = f == null ? null : str(f.get("name"));
            if (name == null || clip(name).isEmpty()) continue;
            Folder folder = new Folder(clip(name), "");
            for (String k : strings(arr(f, "apps")))
                if (reg.contains(k) && !isFixed(k) && !used.contains(k) && !folder.apps.contains(k) && folder.apps.size() < FOLDER_MAX) folder.apps.add(k);
            if (folder.apps.size() < 2) continue; // nothing left to group
            used.addAll(folder.apps);
            own.add(folder);
        }
        // the default tree takes the first slots, the player's folders follow it
        for (String k : inTreeOrder(reg)) if (!used.contains(k)) placeDefault(k);
        for (Folder f : own) {
            String id = newFolderId();
            folders.put(id, f);
            if (!firstFree(0, FOLDER + id) && !append(FOLDER + id)) folders.remove(id); // no room: its apps go to their default place
        }
    }

    /** 2.4.0: a version 2 layout. Whatever is invalid is dropped here and placed again by {@link #placeMissing}. */
    private void read(JsonObject home, Set<String> reg) {
        Set<String> used = new HashSet<>();
        readDock(strings(arr(home, "dock")), reg);
        used.addAll(dock);
        JsonObject fo = obj(home, "folders");
        JsonArray pg = arr(home, "pages");
        pages.clear();
        for (int p = 0; p < pg.size() && p < MAX_PAGES; p++) {
            List<String> page = blank(p);
            List<String> src = strings(pg.get(p).isJsonArray() ? pg.get(p).getAsJsonArray() : null);
            for (int i = 0; i < src.size() && i < page.size(); i++) {
                String k = src.get(i);
                if (isFolder(k)) k = readFolder(folderId(k), fo, reg, used, true) ? k : "";
                else if (!reg.contains(k) || isFixed(k) && p > 0 || !used.add(k)) k = "";
                page.set(i, k);
            }
            pages.add(page);
        }
        if (pages.isEmpty()) pages.add(blank(0));
        for (String k : strings(arr(home, "locked"))) if (reg.contains(k) && !isFixed(k) && used.add(k)) locked.add(k);
        JsonObject or = obj(home, "lockedFrom");
        if (or != null) for (String k : locked) {
            String at = str(or.get(k));
            if (at != null) origin.put(k, at);
        }
        lockedSort = Math.max(SORT_OWN, Math.min(SORT_NAME, num(home, "lockedSort", SORT_NEAR)));
        for (String k : strings(arr(home, "removed"))) if (reg.contains(k) && !isFixed(k) && !used.contains(k)) removed.add(k);
        for (String k : strings(arr(home, "fresh"))) if (reg.contains(k) && !locked.contains(k)) fresh.add(k);
    }

    /** Reads one saved folder (each only once) and, at the top level, its subfolders. False: unusable. */
    private boolean readFolder(String id, @Nullable JsonObject saved, Set<String> reg, Set<String> used, boolean top) {
        JsonObject f = saved == null || !validId(id) || folders.containsKey(id) ? null : obj(saved, id);
        if (f == null) return false;
        String name = str(f.get("name")), def = str(f.get("def"));
        Folder folder = new Folder(name == null ? "" : clip(name), def != null && validId(def) && findDefault(def) == null ? def : "");
        folders.put(id, folder);
        for (String k : strings(arr(f, "apps"))) {
            if (folder.apps.size() >= FOLDER_MAX) break;
            if (isFolder(k)) {
                if (top && readFolder(folderId(k), saved, reg, used, false)) folder.apps.add(k);
            } else if (reg.contains(k) && !isFixed(k) && used.add(k)) folder.apps.add(k);
        }
        if (folder.apps.isEmpty()) folders.remove(id);
        return !folder.apps.isEmpty();
    }

    /** 2.4.0: every registered app that is nowhere goes to its default place. */
    private void placeMissing(Set<String> reg) {
        Set<String> have = placed();
        have.addAll(locked);
        for (String k : inTreeOrder(reg)) if (!have.contains(k) && !removed.contains(k)) placeDefault(k);
    }

    private static List<String> inTreeOrder(Set<String> reg) {
        List<String> out = new ArrayList<>();
        for (String k : TREE.keySet()) if (reg.contains(k)) out.add(k);
        for (String k : reg) if (!TREE.containsKey(k)) out.add(k);
        return out;
    }

    // ------------------------------------------------------------------ 2.4.0: default places

    /** Puts an app in its default folder (made again if it is gone), or on page 0 for the fixed and top-level ones. */
    public void placeDefault(String key) {
        removed.remove(key);
        if (isFixed(key)) {
            placeFixed(key);
            return;
        }
        String path = defaultPath(key);
        if (path.isEmpty()) {
            if (!firstFree(0, key)) append(key);
            return;
        }
        String[] seg = path.split("/");
        String top = ensureFolder(seg[0], null);
        if (top != null && seg.length > 1) {
            String sub = ensureFolder(seg[1], top);
            if (sub != null && folders.get(sub).apps.size() < FOLDER_MAX) {
                folders.get(sub).apps.add(key);
                return;
            }
        }
        if (top != null && folders.get(top).apps.size() < FOLDER_MAX) folders.get(top).apps.add(key);
        else append(key);
    }

    private void placeFixed(String key) {
        if (firstFree(0, key)) return;
        for (int i = 0; i < dock.size(); i++) if (dock.get(i).isEmpty()) {
            dock.set(i, key);
            return;
        }
        List<String> page = pages.get(0); // full: the last thing that may leave page 0 makes room
        for (int i = page.size() - 1; i >= 0; i--) if (!isFixed(page.get(i))) {
            String out = page.get(i);
            page.set(i, key);
            append(out);
            return;
        }
    }

    /** The id of the default folder with that name (made at the end of page 0 or of its parent), or null: no room. */
    @Nullable
    private String ensureFolder(String def, @Nullable String parent) {
        String id = findDefault(def);
        if (id != null) return id;
        if (parent != null && (parentOf(parent) != null || folders.get(parent).apps.size() >= FOLDER_MAX)) return null;
        id = folders.containsKey(def) ? newFolderId() : def;
        folders.put(id, new Folder("", def));
        if (parent != null) folders.get(parent).apps.add(FOLDER + id);
        else if (!firstFree(0, FOLDER + id) && !append(FOLDER + id)) {
            folders.remove(id);
            return null;
        }
        return id;
    }

    @Nullable
    private String findDefault(String def) {
        for (Map.Entry<String, Folder> e : folders.entrySet()) if (e.getValue().def.equals(def)) return e.getKey();
        return null;
    }

    private boolean firstFree(int page, String slot) {
        int i = pages.get(page).indexOf("");
        if (i < 0) return false;
        pages.get(page).set(i, slot);
        return true;
    }

    // ------------------------------------------------------------------ 2.4.0: locked apps

    /**
     * Moves the apps in {@code now} (registration order) to the locked list and gives the ones no longer locked their
     * place back: where they were if the slot is still there, else their default folder. {@code live} = unlocked while
     * playing (a "new" dot); false = the state of another world was loaded. True: something changed.
     */
    public boolean applyLocks(Set<String> now, boolean live) {
        boolean changed = false;
        for (String k : now) {
            if (isFixed(k) || locked.contains(k)) continue;
            Loc at = find(k);
            if (at != null) {
                origin.put(k, encode(at));
                set(at, "");
            } else if (removed.remove(k)) origin.put(k, "-");
            locked.add(k);
            fresh.remove(k);
            changed = true;
        }
        for (int i = locked.size() - 1; i >= 0; i--) { // backwards: the exact opposite of the order they left in
            String k = locked.get(i);
            if (now.contains(k)) continue;
            locked.remove(i);
            String from = origin.remove(k);
            if ("-".equals(from) && !live) removed.add(k);
            else {
                if (!restore(k, from)) placeDefault(k);
                if (live) fresh.add(k);
            }
            changed = true;
        }
        if (changed) cleanFolders();
        return changed;
    }

    private static String encode(Loc at) {
        return switch (at.kind) {
            case Loc.PAGE -> "p:" + at.page + ":" + at.index;
            case Loc.DOCK_SLOT -> "d:" + at.index;
            default -> "f:" + at.folder + ":" + at.index;
        };
    }

    private boolean restore(String key, @Nullable String from) {
        if (from == null) return false;
        String[] s = from.split(":");
        try {
            if (s[0].equals("f") && s.length == 3) {
                Folder f = folders.get(s[1]);
                if (f == null || f.apps.size() >= FOLDER_MAX) return false;
                f.apps.add(Math.max(0, Math.min(f.apps.size(), Integer.parseInt(s[2]))), key);
                return true;
            }
            Loc at = s[0].equals("p") && s.length == 3 ? Loc.page(Integer.parseInt(s[1]), Integer.parseInt(s[2]))
                    : s[0].equals("d") && s.length == 2 ? Loc.dock(Integer.parseInt(s[1])) : null;
            if (at == null || !valid(at) || !get(at).isEmpty()) return false;
            set(at, key);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** The locked apps in the chosen order; {@code near} = 0..1, how close an app is to being unlocked. */
    public List<String> lockedView(ToDoubleFunction<String> near, Function<String, String> name) {
        List<String> out = new ArrayList<>(locked);
        if (lockedSort == SORT_NEAR) out.sort(Comparator.comparingDouble((String k) -> -near.applyAsDouble(k)));
        else if (lockedSort == SORT_NAME) out.sort(Comparator.comparing(name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    /** Moves a locked app up or down in the order shown ({@code view}), which becomes the player's own order. */
    public boolean moveLocked(List<String> view, String key, int dir) {
        int i = view.indexOf(key), j = i + dir;
        if (i < 0 || j < 0 || j >= view.size() || view.size() != locked.size() || !locked.containsAll(view)) return false;
        List<String> order = new ArrayList<>(view);
        java.util.Collections.swap(order, i, j);
        locked.clear();
        locked.addAll(order);
        lockedSort = SORT_OWN;
        return true;
    }

    /** Whether a slot is, or holds, an app with the "new" dot. */
    public boolean isFresh(String slot) {
        if (fresh.isEmpty()) return false;
        if (!isFolder(slot)) return fresh.contains(slot);
        for (String k : leaves(folderId(slot))) if (fresh.contains(k)) return true;
        return false;
    }

    private static List<String> blank(int page) {
        List<String> p = new ArrayList<>();
        for (int i = 0; i < capacity(page); i++) p.add("");
        return p;
    }

    /** Puts an app (or folder) in the first free slot of the last page that has one (a new page when all are full). False: no room. */
    public boolean append(String key) {
        int last = 0, end = 0; // the last page holding something, and the slot after its last app
        for (int p = pages.size() - 1; p >= 0 && end == 0; p--) {
            List<String> page = pages.get(p);
            for (int i = page.size() - 1; i >= 0; i--) if (!page.get(i).isEmpty()) { last = p; end = i + 1; break; }
        }
        List<String> lastPage = pages.get(last);
        if (end < lastPage.size()) {
            lastPage.set(end, key);
            return true;
        }
        if (last + 1 < pages.size()) { // an empty page already follows it
            pages.get(last + 1).set(0, key);
            return true;
        }
        if (pages.size() >= MAX_PAGES) { // full phone: any free slot anywhere
            for (List<String> page : pages) for (int i = 0; i < page.size(); i++) if (page.get(i).isEmpty()) {
                page.set(i, key);
                return true;
            }
            return false;
        }
        List<String> np = blank(pages.size());
        np.set(0, key);
        pages.add(np);
        return true;
    }

    /** Drops empty pages after page 0. */
    public void trimEmptyPages() {
        for (int p = pages.size() - 1; p >= 1; p--) {
            boolean empty = true;
            for (String s : pages.get(p)) if (!s.isEmpty()) { empty = false; break; }
            if (empty) pages.remove(p);
        }
    }

    // ------------------------------------------------------------------ queries

    public String get(Loc at) {
        return switch (at.kind) {
            case Loc.PAGE -> at.page >= 0 && at.page < pages.size() && at.index >= 0 && at.index < pages.get(at.page).size() ? pages.get(at.page).get(at.index) : "";
            case Loc.DOCK_SLOT -> at.index >= 0 && at.index < dock.size() ? dock.get(at.index) : "";
            default -> {
                Folder f = folders.get(at.folder);
                yield f != null && at.index >= 0 && at.index < f.apps.size() ? f.apps.get(at.index) : "";
            }
        };
    }

    private boolean valid(Loc at) {
        return switch (at.kind) {
            case Loc.PAGE -> at.page >= 0 && at.page < pages.size() && at.index >= 0 && at.index < pages.get(at.page).size();
            case Loc.DOCK_SLOT -> at.index >= 0 && at.index < dock.size();
            default -> folders.containsKey(at.folder) && at.index >= 0 && at.index <= folders.get(at.folder).apps.size() && at.index < FOLDER_MAX;
        };
    }

    private void set(Loc at, String v) {
        switch (at.kind) {
            case Loc.PAGE -> pages.get(at.page).set(at.index, v);
            case Loc.DOCK_SLOT -> dock.set(at.index, v);
            default -> {
                List<String> apps = folders.get(at.folder).apps;
                if (v.isEmpty()) { if (at.index < apps.size()) apps.remove(at.index); }
                else if (at.index < apps.size()) apps.set(at.index, v);
                else apps.add(v);
            }
        }
    }

    /** Every app on the home screen (pages, folders, subfolders, dock); not the locked or removed ones. */
    public Set<String> placed() {
        Set<String> out = new LinkedHashSet<>(dock);
        for (List<String> p : pages) for (String s : p) {
            if (isFolder(s)) out.addAll(leaves(folderId(s)));
            else out.add(s);
        }
        out.remove("");
        return out;
    }

    /** 2.4.0: the apps of a folder and of its subfolders, in order. */
    public List<String> leaves(String id) {
        List<String> out = new ArrayList<>();
        Folder f = folders.get(id);
        if (f != null) for (String s : f.apps) {
            if (!isFolder(s)) out.add(s);
            else {
                Folder sub = folders.get(folderId(s));
                if (sub != null) for (String k : sub.apps) if (!isFolder(k)) out.add(k);
            }
        }
        return out;
    }

    /** 2.4.0: the folder that holds this one, or null (it is on a page). */
    @Nullable
    public String parentOf(String id) {
        for (Map.Entry<String, Folder> e : folders.entrySet()) if (e.getValue().apps.contains(FOLDER + id)) return e.getKey();
        return null;
    }

    /** 2.4.0: where an app or folder slot is, or null. */
    @Nullable
    public Loc find(String slot) {
        for (int i = 0; i < dock.size(); i++) if (dock.get(i).equals(slot)) return Loc.dock(i);
        for (int p = 0; p < pages.size(); p++) {
            int i = pages.get(p).indexOf(slot);
            if (i >= 0) return Loc.page(p, i);
        }
        for (Map.Entry<String, Folder> e : folders.entrySet()) {
            int i = e.getValue().apps.indexOf(slot);
            if (i >= 0) return Loc.folder(e.getKey(), i);
        }
        return null;
    }

    // ------------------------------------------------------------------ edits (edit mode)

    /** 2.4.0: may this app or folder go into that folder? (fixed apps never; folders only one level deep). */
    public boolean canEnter(String item, String folder) {
        if (item.isEmpty() || isFixed(item) || !folders.containsKey(folder)) return false;
        if (!isFolder(item)) return true;
        Folder f = folders.get(folderId(item));
        if (f == null || folderId(item).equals(folder) || parentOf(folder) != null) return false;
        for (String s : f.apps) if (isFolder(s)) return false;
        return true;
    }

    private boolean canPlace(String item, Loc to) {
        return switch (to.kind) {
            case Loc.PAGE -> !isFixed(item) || to.page == 0;
            case Loc.DOCK_SLOT -> !isFolder(item);
            default -> canEnter(item, to.folder);
        };
    }

    /**
     * Moves what is at {@code from} to {@code to}; what was at {@code to} goes to {@code from} (a swap). Into a folder with
     * room it is inserted there instead. Folders cannot go into the dock; fixed apps stay on page 0 and in the dock.
     * False: nothing changed.
     */
    public boolean move(Loc from, Loc to) {
        if (from.equals(to) || !valid(from) || !valid(to)) return false;
        String a = get(from), b = get(to);
        if (a.isEmpty()) return false;
        if (from.kind == Loc.IN_FOLDER && to.kind == Loc.IN_FOLDER && from.folder.equals(to.folder)) {
            List<String> apps = folders.get(from.folder).apps; // reorder inside one folder
            apps.remove(from.index);
            apps.add(Math.min(to.index, apps.size()), a);
            return true;
        }
        if (!canPlace(a, to)) return false;
        if (to.kind == Loc.IN_FOLDER && folders.get(to.folder).apps.size() < FOLDER_MAX) {
            List<String> apps = folders.get(to.folder).apps;
            set(from, "");
            apps.add(Math.min(to.index, apps.size()), a);
        } else if (b.isEmpty()) {
            if (to.kind == Loc.IN_FOLDER) return false; // full
            set(from, ""); // out of a folder: the folder closes the gap
            set(to, a);
        } else {
            if (!canPlace(b, from)) return false;
            set(to, a);
            set(from, b);
        }
        cleanFolders();
        return true;
    }

    /** 2.4.0: would {@link #merge} work? */
    public boolean canMerge(Loc from, Loc onto) {
        if (from.equals(onto) || !valid(from) || !valid(onto) || onto.kind == Loc.DOCK_SLOT) return false;
        String a = get(from), b = get(onto);
        if (a.isEmpty() || b.isEmpty() || a.equals(b) || isFixed(a)) return false;
        if (isFolder(b)) return canEnter(a, folderId(b)) && folders.get(folderId(b)).apps.size() < FOLDER_MAX;
        return !isFolder(a) && !isFixed(b) && (onto.kind == Loc.PAGE || parentOf(onto.folder) == null);
    }

    /**
     * Drops what is at {@code from} onto {@code onto}: an app onto an app = a new folder holding both (in the target's
     * slot; 2.4.0: inside a folder, a subfolder), anything onto a folder = added to it. False: not possible.
     */
    public boolean merge(Loc from, Loc onto) {
        if (!canMerge(from, onto)) return false;
        String a = get(from), b = get(onto);
        if (isFolder(b)) {
            Folder f = folders.get(folderId(b));
            set(from, "");
            f.apps.add(a);
        } else {
            String id = newFolderId();
            Folder f = new Folder("", "");
            f.apps.add(b);
            f.apps.add(a);
            folders.put(id, f);
            set(onto, FOLDER + id);
            set(from, "");
        }
        cleanFolders();
        return true;
    }

    /** Takes an app off the home screen (it stays in the App Library). Not for folders and fixed apps. */
    public boolean remove(Loc at) {
        if (!valid(at)) return false;
        String a = get(at);
        if (a.isEmpty() || isFolder(a) || isFixed(a)) return false;
        set(at, "");
        removed.add(a);
        fresh.remove(a);
        cleanFolders();
        return true;
    }

    /** Adds a page at the end (edit mode, dragging past the last page). False at {@link #MAX_PAGES}. */
    public boolean addPage() {
        if (pages.size() >= MAX_PAGES) return false;
        pages.add(blank(pages.size()));
        return true;
    }

    public void renameFolder(String id, String name) {
        Folder f = folders.get(id);
        if (f != null) f.name = clip(name);
    }

    public void setIcon(String key, @Nullable IconSpec spec) {
        if (spec == null || spec.isDefault()) icons.remove(key);
        else icons.put(key, spec);
    }

    public IconSpec icon(String key) {
        IconSpec s = icons.get(key);
        return s == null ? IconSpec.DEFAULT : s;
    }

    public boolean notify(String category) {
        Boolean b = notify.get(category);
        return b == null || b;
    }

    /**
     * Empty folders disappear; a folder with one entry becomes that entry, unless it is a default folder or the player
     * named it (2.4.0).
     */
    private void cleanFolders() {
        for (List<String> page : pages) for (int i = 0; i < page.size(); i++) {
            if (!isFolder(page.get(i))) continue;
            Folder f = folders.get(folderId(page.get(i)));
            if (f != null) for (int k = f.apps.size() - 1; k >= 0; k--) { // subfolders first
                if (!isFolder(f.apps.get(k))) continue;
                String v = simplified(f.apps.get(k));
                if (v.isEmpty()) f.apps.remove(k);
                else f.apps.set(k, v);
            }
            page.set(i, simplified(page.get(i)));
        }
        Set<String> used = new HashSet<>();
        for (List<String> page : pages) for (String s : page) {
            if (!isFolder(s)) continue;
            used.add(folderId(s));
            for (String k : folders.get(folderId(s)).apps) if (isFolder(k)) used.add(folderId(k));
        }
        folders.keySet().retainAll(used);
    }

    private String simplified(String slot) {
        Folder f = folders.get(folderId(slot));
        if (f == null || f.apps.isEmpty()) return "";
        return f.apps.size() == 1 && f.def.isEmpty() && f.name.isEmpty() ? f.apps.get(0) : slot;
    }

    private String newFolderId() {
        for (int i = 1; ; i++) if (!folders.containsKey("f" + i)) return "f" + i;
    }

    // ------------------------------------------------------------------ JSON

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("v", VERSION);
        JsonArray pg = new JsonArray();
        for (List<String> p : pages) {
            JsonArray a = new JsonArray();
            p.forEach(a::add);
            pg.add(a);
        }
        o.add("pages", pg);
        JsonArray dk = new JsonArray();
        dock.forEach(dk::add);
        o.add("dock", dk);
        JsonObject fo = new JsonObject();
        for (Map.Entry<String, Folder> e : folders.entrySet()) {
            JsonObject f = new JsonObject();
            f.addProperty("name", e.getValue().name);
            if (!e.getValue().def.isEmpty()) f.addProperty("def", e.getValue().def);
            JsonArray a = new JsonArray();
            e.getValue().apps.forEach(a::add);
            f.add("apps", a);
            fo.add(e.getKey(), f);
        }
        o.add("folders", fo);
        JsonObject ic = new JsonObject();
        for (Map.Entry<String, IconSpec> e : icons.entrySet()) ic.add(e.getKey(), e.getValue().toJson());
        o.add("icons", ic);
        o.add("locked", array(locked)); // 2.4.0
        JsonObject or = new JsonObject();
        origin.forEach(or::addProperty);
        o.add("lockedFrom", or);
        o.addProperty("lockedSort", lockedSort);
        o.add("removed", array(removed));
        o.add("fresh", array(fresh));
        o.addProperty("labels", labels);
        o.addProperty("haptics", haptics);
        o.addProperty("clock24", clock24);
        o.addProperty("dataSaver", dataSaver);
        JsonObject n = new JsonObject();
        for (String c : NOTIFY) n.addProperty(c, notify(c));
        o.add("notify", n);
        return o;
    }

    private static JsonArray array(Iterable<String> l) {
        JsonArray a = new JsonArray();
        l.forEach(a::add);
        return a;
    }

    /** The strings of an array, "" for anything else (positions are kept); a new list. */
    private static List<String> strings(@Nullable JsonArray a) {
        List<String> out = new ArrayList<>();
        if (a != null) for (JsonElement e : a) {
            String s = str(e);
            out.add(s == null ? "" : s);
        }
        return out;
    }

    private static int num(JsonObject o, String k, int def) {
        try {
            return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsInt() : def;
        } catch (RuntimeException ex) {
            return def;
        }
    }

    private static boolean validId(String id) {
        return id.length() <= 16 && id.matches("[a-z0-9_]+");
    }

    private static String clip(String s) {
        String t = s.replaceAll("[\\p{Cntrl}§]", "").trim();
        return t.length() > NAME_MAX ? t.substring(0, NAME_MAX) : t;
    }

    @Nullable
    private static String str(@Nullable JsonElement e) {
        try {
            return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    @Nullable
    private static JsonArray arr(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : null;
    }

    @Nullable
    private static JsonObject obj(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonObject() ? o.getAsJsonObject(k) : null;
    }

    private static boolean bool(JsonObject o, String k, boolean def) {
        try {
            return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsBoolean() : def;
        } catch (RuntimeException ex) {
            return def;
        }
    }
}
