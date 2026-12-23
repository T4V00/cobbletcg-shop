package dev.tcgshop.scene;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 2.4.0: the branching conversations (data/tcgshop/scenes/&lt;owner&gt;.json, compiled from tools/scenes by tools/scenes.py;
 * the text lives in the lang files of the "tcgscenes" namespace). Owners: the partners, "story" and "wholesaler". Read
 * from the jar once; a broken or missing file leaves that owner without scenes (calls then use the plain check-in).
 */
public final class Scenes {
    private Scenes() {}

    public static final String DIR = "data/tcgshop/scenes/", STORY = "story", WHOLESALER = "wholesaler", END = "end", START = "start";
    public static final List<String> ARCS = List.of("arc1", "arc2", "arc3", "arc4", "arc5");
    public static final String ROUTE = "route_", MOMENT = "m_";
    /** 2.5.0: a partner hears about Don Cobbledome's call and says who he is; and the day he comes for that partner. */
    public static final String DON = "don", TURN = "m_turn";

    /** show = species put in front of the camera ("" = none); mood "" = keep the last one. */
    public record Line(String key, String mood, String show, List<String> when) {}

    public record Choice(String key, String to, List<String> when, List<String> effects) {}

    public record Node(List<Line> lines, List<Choice> choices, List<String> texts, String next) {}

    public record Scene(String owner, String id, String title, List<String> when, Map<String, Node> nodes) {
        public String key() { return owner + "/" + id; }

        public boolean moment() { return id.startsWith(MOMENT); }
    }

    private static volatile Map<String, Map<String, Scene>> data;

    private static Map<String, Map<String, Scene>> all() {
        Map<String, Map<String, Scene>> d = data;
        if (d == null) {
            synchronized (Scenes.class) {
                d = data;
                if (d == null) data = d = load();
            }
        }
        return d;
    }

    public static java.util.Set<String> owners() {
        return all().keySet();
    }

    /** The owner's scenes in file order (empty = none). */
    public static Map<String, Scene> of(@Nullable String owner) {
        return owner == null ? Map.of() : all().getOrDefault(owner, Map.of());
    }

    public static boolean has(@Nullable String owner) {
        return !of(owner).isEmpty();
    }

    public static @Nullable Scene find(@Nullable String owner, @Nullable String id) {
        return id == null ? null : of(owner).get(id);
    }

    private static Map<String, Map<String, Scene>> load() {
        Map<String, Map<String, Scene>> out = new LinkedHashMap<>();
        JsonElement index = read("index.json");
        if (index == null || !index.isJsonArray()) {
            TcgShop.LOGGER.error("[scenes] {}index.json is missing", DIR);
            return out;
        }
        for (JsonElement o : index.getAsJsonArray()) {
            String owner = o.getAsString();
            try {
                JsonElement f = read(owner + ".json");
                if (f != null) out.put(owner, parse(owner, f.getAsJsonObject()));
            } catch (RuntimeException e) {
                TcgShop.LOGGER.error("[scenes] {} is broken: {}", owner, e.toString());
            }
        }
        return out;
    }

    private static @Nullable JsonElement read(String name) {
        try (InputStream in = Scenes.class.getClassLoader().getResourceAsStream(DIR + name)) {
            return in == null ? null : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (Exception e) {
            TcgShop.LOGGER.error("[scenes] cannot read {}: {}", name, e.toString());
            return null;
        }
    }

    static Map<String, Scene> parse(String owner, JsonObject f) {
        Map<String, Scene> out = new LinkedHashMap<>();
        for (JsonElement el : f.getAsJsonArray("scenes")) {
            JsonObject s = el.getAsJsonObject();
            Map<String, Node> nodes = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> n : s.getAsJsonObject("nodes").entrySet()) {
                JsonObject o = n.getValue().getAsJsonObject();
                List<Line> lines = new ArrayList<>();
                for (JsonElement l : array(o, "lines")) {
                    JsonObject x = l.getAsJsonObject();
                    lines.add(new Line(x.get("k").getAsString(), str(x, "mood"), str(x, "show"), strings(x, "if")));
                }
                List<Choice> choices = new ArrayList<>();
                for (JsonElement c : array(o, "choices")) {
                    JsonObject x = c.getAsJsonObject();
                    choices.add(new Choice(x.get("k").getAsString(), x.get("to").getAsString(), strings(x, "if"), strings(x, "fx")));
                }
                String next = str(o, "next");
                nodes.put(n.getKey(), new Node(List.copyOf(lines), List.copyOf(choices), strings(o, "texts"), next.isEmpty() ? END : next));
            }
            Scene sc = new Scene(owner, s.get("id").getAsString(), s.get("title").getAsString(), strings(s, "when"), nodes);
            if (nodes.containsKey(START)) out.put(sc.id(), sc);
        }
        return java.util.Collections.unmodifiableMap(out);
    }

    private static JsonArray array(JsonObject o, String k) {
        return o.has(k) ? o.getAsJsonArray(k) : new JsonArray();
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) ? o.get(k).getAsString() : "";
    }

    private static List<String> strings(JsonObject o, String k) {
        List<String> l = new ArrayList<>();
        for (JsonElement e : array(o, k)) l.add(e.getAsString());
        return List.copyOf(l);
    }
}
