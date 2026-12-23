package dev.tcgshop.calls;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 2.2.0: the call dialogue data, shared by the client (the call screen) and the selftest (no client classes here).
 * <ul>
 *   <li>assets/tcgshop/calls/scripts.json: {@code {"<scriptId>": {"prof": "auto|oak|elm|birch|rowan", "lines": [keys],
 *       "mood": "smile|neutral|thinking"}}}.</li>
 *   <li>assets/tcgshop/calls/qa.json: {@code {"version": 1, "menu": [question ids], "questions": {"<id>": {"label": key,
 *       "show": cond, "bye": bool, "followup": id, "answers": [{"if": cond, "lines": [keys], "args": [tokens],
 *       "mood": ...}]}}}}. The first answer whose condition holds is used.</li>
 * </ul>
 * Conditions: terms joined by {@code &}; a term is {@code key}, {@code !key} (truthy / falsy) or {@code key<op>value}
 * with op one of {@code >= <= != = > <}; values are numbers or plain strings; keys are the call context
 * ({@link Calls#context}). Arg tokens ({@link #TOKENS}) are resolved by the client into components.
 */
public final class CallDialog {
    private CallDialog() {}

    /** Placeholders an answer may ask for (resolved on the client). */
    public static final Set<String> TOKENS = Set.of("next_title", "next_sub", "next_desc", "region", "prof", "name",
            "done", "total", "pct", "badges", "rbadges", "hardWins", "vwins", "money", "shop", "ch", "ch_name", "stuck", "days",
            "answered", "left");

    public static final Set<String> MOODS = Set.of("neutral", "smile", "thinking");

    public record Script(String id, String prof, List<String> lines, String mood) {}

    public record Answer(Cond cond, List<String> lines, List<String> args, String mood) {}

    public record Question(String id, String label, Cond show, List<Answer> answers, String followup, boolean bye) {
        /** The first answer whose condition holds (null if none: the selftest refuses such files). */
        public @Nullable Answer pick(CompoundTag ctx) {
            for (Answer a : answers) if (a.cond().test(ctx)) return a;
            return null;
        }
    }

    public record Data(Map<String, Script> scripts, List<String> menu, Map<String, Question> questions) {
        public static final Data EMPTY = new Data(Map.of(), List.of(), Map.of());
    }

    // ------------------------------------------------------------------ conditions

    /** A parsed condition (empty = always true). */
    public record Cond(String source, List<Term> terms) {
        public static final Cond ALWAYS = new Cond("", List.of());

        public boolean test(CompoundTag ctx) {
            for (Term t : terms) if (!t.test(ctx)) return false;
            return true;
        }
    }

    public record Term(String key, String op, String value, boolean negate) {
        boolean test(CompoundTag ctx) {
            Tag t = ctx == null ? null : ctx.get(key);
            if (op.isEmpty()) {
                boolean truthy = t != null && (t instanceof NumericTag n ? n.getAsDouble() != 0 : !t.getAsString().isEmpty());
                return negate != truthy;
            }
            String sv = t == null ? "" : t.getAsString();
            Double a = t instanceof NumericTag n ? Double.valueOf(n.getAsDouble()) : num(sv);
            Double b = num(value);
            boolean r;
            if (a != null && b != null) {
                double x = a, y = b;
                r = switch (op) {
                    case ">=" -> x >= y;
                    case "<=" -> x <= y;
                    case ">" -> x > y;
                    case "<" -> x < y;
                    case "!=" -> x != y;
                    default -> x == y;
                };
            } else {
                r = switch (op) {
                    case "!=" -> !sv.equalsIgnoreCase(value);
                    case "=" -> sv.equalsIgnoreCase(value);
                    default -> false; // ordering needs numbers
                };
            }
            return negate != r;
        }
    }

    private static @Nullable Double num(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static final String[] OPS = {">=", "<=", "!=", "=", ">", "<"};

    /** Parses a condition; throws IllegalArgumentException on a malformed term. */
    public static Cond parseCond(@Nullable String src) {
        if (src == null || src.isBlank()) return Cond.ALWAYS;
        List<Term> terms = new ArrayList<>();
        for (String raw : src.split("&")) {
            String t = raw.trim();
            if (t.isEmpty()) throw new IllegalArgumentException("empty term in '" + src + "'");
            boolean neg = t.startsWith("!") && !t.startsWith("!=");
            if (neg) t = t.substring(1).trim();
            String op = "", key = t, value = "";
            for (String o : OPS) {
                int i = t.indexOf(o);
                if (i > 0) {
                    op = o;
                    key = t.substring(0, i).trim();
                    value = t.substring(i + o.length()).trim();
                    break;
                }
            }
            if (key.isEmpty() || !key.matches("[A-Za-z_][A-Za-z0-9_]*")) throw new IllegalArgumentException("bad key in '" + src + "'");
            terms.add(new Term(key, op, value, neg));
        }
        return new Cond(src, List.copyOf(terms));
    }

    // ------------------------------------------------------------------ parsing

    public static Data parse(JsonObject scripts, JsonObject qa) {
        Map<String, Script> s = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : scripts.entrySet()) {
            if (!e.getValue().isJsonObject()) continue;
            JsonObject o = e.getValue().getAsJsonObject();
            s.put(e.getKey(), new Script(e.getKey(), str(o, "prof", "auto"), strings(o.get("lines")), mood(str(o, "mood", "neutral"))));
        }
        List<String> menu = strings(qa.get("menu"));
        Map<String, Question> q = new LinkedHashMap<>();
        JsonObject qs = qa.has("questions") && qa.get("questions").isJsonObject() ? qa.getAsJsonObject("questions") : new JsonObject();
        for (Map.Entry<String, JsonElement> e : qs.entrySet()) {
            if (!e.getValue().isJsonObject()) continue;
            JsonObject o = e.getValue().getAsJsonObject();
            List<Answer> answers = new ArrayList<>();
            if (o.has("answers") && o.get("answers").isJsonArray()) {
                for (JsonElement a : o.getAsJsonArray("answers")) {
                    if (!a.isJsonObject()) continue;
                    JsonObject ao = a.getAsJsonObject();
                    answers.add(new Answer(parseCond(str(ao, "if", "")), strings(ao.get("lines")), strings(ao.get("args")), mood(str(ao, "mood", "neutral"))));
                }
            }
            q.put(e.getKey(), new Question(e.getKey(), str(o, "label", "tcgshop.call.q." + e.getKey()), parseCond(str(o, "show", "")),
                    List.copyOf(answers), str(o, "followup", ""), o.has("bye") && o.get("bye").getAsBoolean()));
        }
        return new Data(Collections.unmodifiableMap(s), List.copyOf(menu), Collections.unmodifiableMap(q));
    }

    /** Reads both files from the jar (selftest; the client reads them through the resource manager). */
    public static Data loadBuiltin() throws Exception {
        return parse(readJar("/assets/tcgshop/calls/scripts.json"), readJar("/assets/tcgshop/calls/qa.json"));
    }

    public static JsonObject readJar(String path) throws Exception {
        try (InputStream in = CallDialog.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("missing " + path);
            try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(r).getAsJsonObject();
            }
        }
    }

    private static String mood(String m) {
        return MOODS.contains(m) ? m : "neutral";
    }

    private static String str(JsonObject o, String k, String def) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : def;
    }

    private static List<String> strings(@Nullable JsonElement e) {
        List<String> out = new ArrayList<>();
        if (e instanceof JsonArray a) for (JsonElement x : a) if (x.isJsonPrimitive()) out.add(x.getAsString());
        return List.copyOf(out);
    }

    // ------------------------------------------------------------------ text fit (pure, font-free)

    public static final int BOX_CHARS = 52, BOX_LINES = 3;

    /** Greedy word wrap by characters (the selftest's font-free estimate of the 320 px text box). */
    public static List<String> wrapChars(String text, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String w : text.split(" ")) {
            if (line.length() > 0 && line.length() + 1 + w.length() > width) {
                out.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(w);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    /** Whether a line (with its placeholders filled by typical values) fits the dialogue box. */
    public static boolean fits(String text) {
        String filled = text.replaceAll("%(\\d\\$)?s", "XXXXXXXXXXXX").replace("%%", "%");
        return wrapChars(filled, BOX_CHARS).size() <= BOX_LINES;
    }
}
