package dev.tcgshop.progress;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * 2.2.0: the objectives table (data/tcgshop/progress/objectives.json, read from the mod jar on both sides): 6 chapters,
 * ~35 objectives, the end goal. Immutable after parsing; {@link #get()} loads it once (a broken file logs an error and
 * leaves an empty table, so the rest of the mod keeps working).
 */
public final class Objectives {
    public static final String PATH = "data/tcgshop/progress/objectives.json";

    /** A chapter: id 1..N in order, lang key suffix, icon item id, accent color (ARGB). */
    public record Chapter(int id, String key, String icon, int color) {}

    /**
     * One objective. metric = a {@link ProgressMetrics} name ("balance", "adv:tcgshop:first_sale", "flag:x", "count:x");
     * target reached when metric >= target. requires = objective ids that must be done before this one can complete.
     * optional = never blocks its chapter nor the end goal. needs = "" or a condition ("mod:rctmod", "feature:hardmode")
     * that, when false, skips the objective (counted as done, greyed out; hidden if optional). hint = topic for calls.
     */
    public record Objective(String id, int chapter, String metric, long target, long reward, List<String> requires,
                            boolean optional, String hint, String needs, String icon) {}

    public record EndGoal(String id, List<Integer> requiresChapters, long reward, String icon) {}

    /** The whole table; every list is unmodifiable. */
    public record Data(int version, List<Chapter> chapters, List<Objective> objectives, EndGoal endGoal, Map<String, Objective> byId) {
        public int chapterCount() { return chapters.size(); }

        @Nullable
        public Objective find(String id) { return id == null ? null : byId.get(id); }

        @Nullable
        public Chapter chapter(int id) {
            for (Chapter c : chapters) if (c.id() == id) return c;
            return null;
        }

        /** Objectives of one chapter, file order. */
        public List<Objective> inChapter(int chapter) {
            List<Objective> out = new ArrayList<>();
            for (Objective o : objectives) if (o.chapter() == chapter) out.add(o);
            return out;
        }
    }

    public static final Data EMPTY = new Data(0, List.of(), List.of(), new EndGoal("legend", List.of(), 0, ""), Map.of());

    private static volatile Data data;

    private Objectives() {}

    /** The table from the jar (parsed once). */
    public static Data get() {
        Data d = data;
        if (d == null) {
            synchronized (Objectives.class) {
                d = data;
                if (d == null) data = d = loadJar();
            }
        }
        return d;
    }

    private static Data loadJar() {
        try (InputStream in = Objectives.class.getClassLoader().getResourceAsStream(PATH)) {
            if (in == null) {
                TcgShop.LOGGER.error("2.2.0 progress: {} is missing from the jar; the objectives are disabled", PATH);
                return EMPTY;
            }
            try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return parse(JsonParser.parseReader(r).getAsJsonObject());
            }
        } catch (Exception e) {
            TcgShop.LOGGER.error("2.2.0 progress: could not read {}; the objectives are disabled", PATH, e);
            return EMPTY;
        }
    }

    /** Parses and validates a table (throws IllegalArgumentException with the reason). */
    public static Data parse(String json) {
        return parse(JsonParser.parseString(json).getAsJsonObject());
    }

    public static Data parse(JsonObject root) {
        int version = root.has("version") ? root.get("version").getAsInt() : 1;
        List<Chapter> chapters = new ArrayList<>();
        for (JsonElement e : arr(root, "chapters")) {
            JsonObject o = e.getAsJsonObject();
            chapters.add(new Chapter(o.get("id").getAsInt(), str(o, "key", ""), str(o, "icon", "minecraft:paper"), color(str(o, "color", "#FFD34D"))));
        }
        chapters.sort((a, b) -> Integer.compare(a.id(), b.id()));
        for (int i = 0; i < chapters.size(); i++)
            if (chapters.get(i).id() != i + 1) throw new IllegalArgumentException("chapter ids must be 1.." + chapters.size() + " without gaps");
        List<Objective> objectives = new ArrayList<>();
        Map<String, Objective> byId = new LinkedHashMap<>();
        for (JsonElement e : arr(root, "objectives")) {
            JsonObject o = e.getAsJsonObject();
            List<String> req = new ArrayList<>();
            for (JsonElement r : arr(o, "requires")) req.add(r.getAsString());
            Objective ob = new Objective(str(o, "id", ""), o.get("chapter").getAsInt(), str(o, "metric", ""),
                    Math.max(1, o.has("target") ? o.get("target").getAsLong() : 1), Math.max(0, o.has("reward") ? o.get("reward").getAsLong() : 0),
                    List.copyOf(req), o.has("optional") && o.get("optional").getAsBoolean(), str(o, "hint", ""), str(o, "needs", ""), str(o, "icon", ""));
            if (ob.id().isEmpty() || !ob.id().matches("[a-z0-9_]+")) throw new IllegalArgumentException("bad objective id '" + ob.id() + "'");
            if (byId.containsKey(ob.id())) throw new IllegalArgumentException("duplicate objective id " + ob.id());
            if (ob.chapter() < 1 || ob.chapter() > chapters.size()) throw new IllegalArgumentException(ob.id() + ": chapter " + ob.chapter() + " does not exist");
            if (ob.metric().isEmpty()) throw new IllegalArgumentException(ob.id() + ": no metric");
            byId.put(ob.id(), ob);
            objectives.add(ob);
        }
        for (Objective ob : objectives) for (String r : ob.requires()) {
            Objective dep = byId.get(r);
            if (dep == null) throw new IllegalArgumentException(ob.id() + " requires unknown " + r);
            if (dep.chapter() > ob.chapter()) throw new IllegalArgumentException(ob.id() + " requires " + r + " of a later chapter");
            if (dep.optional() && !ob.optional()) throw new IllegalArgumentException(ob.id() + " requires the optional " + r);
        }
        checkCycles(objectives, byId);
        JsonObject eg = root.has("end_goal") ? root.getAsJsonObject("end_goal") : new JsonObject();
        List<Integer> reqCh = new ArrayList<>();
        for (JsonElement r : arr(eg, "requires_chapters")) reqCh.add(r.getAsInt());
        if (reqCh.isEmpty()) for (Chapter c : chapters) reqCh.add(c.id());
        for (int c : reqCh) if (c < 1 || c > chapters.size()) throw new IllegalArgumentException("end goal requires unknown chapter " + c);
        EndGoal end = new EndGoal(str(eg, "id", "legend"), List.copyOf(reqCh), Math.max(0, eg.has("reward") ? eg.get("reward").getAsLong() : 0), str(eg, "icon", ""));
        for (Chapter c : chapters) {
            boolean any = false;
            for (Objective o : objectives) if (o.chapter() == c.id() && !o.optional()) any = true;
            if (!any) throw new IllegalArgumentException("chapter " + c.id() + " has no required objective");
        }
        return new Data(version, List.copyOf(chapters), List.copyOf(objectives), end, Collections.unmodifiableMap(byId));
    }

    private static void checkCycles(List<Objective> all, Map<String, Objective> byId) {
        for (Objective start : all) {
            Set<String> seen = new HashSet<>();
            List<String> stack = new ArrayList<>(start.requires());
            while (!stack.isEmpty()) {
                String id = stack.remove(stack.size() - 1);
                if (id.equals(start.id())) throw new IllegalArgumentException("requirement cycle through " + start.id());
                if (seen.add(id)) {
                    Objective o = byId.get(id);
                    if (o != null) stack.addAll(o.requires());
                }
            }
        }
    }

    private static JsonArray arr(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }

    private static String str(JsonObject o, String key, String def) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : def;
    }

    /** "#RRGGBB" / "#AARRGGBB" -> ARGB (opaque if no alpha). */
    static int color(String hex) {
        try {
            String h = hex.startsWith("#") ? hex.substring(1) : hex;
            long v = Long.parseLong(h, 16);
            return h.length() <= 6 ? (int) (0xFF000000L | v) : (int) v;
        } catch (NumberFormatException e) {
            return 0xFFFFD34D;
        }
    }
}
