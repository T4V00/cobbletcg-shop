package dev.tcgshop.partners.games;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 2.4.0 (partner games): the quiz, favours and banter of a partner, read on both sides from the mod jar
 * (data/tcgshop/scenes/&lt;owner&gt;.json, compiled by tools/scenes.py; the texts are lang keys). A missing file or section
 * is an empty one: that feature hides.
 */
public record GameData(List<Question> quiz, List<Favour> favours, Map<String, List<String>> banter) {
    /** Lang keys: the question, its right answer and the three wrong ones. */
    public record Question(String q, String a, List<String> wrong) {
        /** 0 = the right answer, 1..3 = the wrong ones. */
        public String option(int i) {
            return i <= 0 ? a : wrong.get(Math.min(i, wrong.size()) - 1);
        }
    }

    /** kind = one of {@link #KINDS}; arg = the type of catch_type, else ""; n = how many. */
    public record Favour(String kind, String arg, int n, String ask, String done) {}

    public static final String CATCH = "catch_type", DUEL = "duel_wins", BATTLE = "battle_wins", SELL = "sell", PACKS = "open_packs", GRADE = "grade";
    public static final Set<String> KINDS = Set.of(CATCH, DUEL, BATTLE, SELL, PACKS, GRADE);
    public static final String START = "start", WIN = "win", LOSE = "lose";
    public static final GameData EMPTY = new GameData(List.of(), List.of(), Map.of());

    private static final Map<String, GameData> CACHE = new ConcurrentHashMap<>();

    public static GameData of(String owner) {
        if (owner == null || !owner.matches("[a-z0-9_]+")) return EMPTY;
        return CACHE.computeIfAbsent(owner, GameData::load);
    }

    public boolean hasQuiz() {
        return quiz.size() >= Quiz.QUESTIONS;
    }

    public List<String> banter(String when) {
        return banter.getOrDefault(when, List.of());
    }

    private static GameData load(String owner) {
        try (InputStream in = GameData.class.getClassLoader().getResourceAsStream("data/tcgshop/scenes/" + owner + ".json")) {
            if (in == null) return EMPTY;
            return parse(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (Exception e) {
            TcgShop.LOGGER.error("2.4.0 partner games: could not read the games of {}", owner, e);
            return EMPTY;
        }
    }

    /** Broken entries are left out. */
    static GameData parse(JsonObject o) {
        List<Question> quiz = new ArrayList<>();
        for (JsonElement e : list(o, "quiz")) {
            JsonObject q = e.getAsJsonObject();
            List<String> w = strings(list(q, "w"));
            if (w.size() == Quiz.ANSWERS - 1 && !str(q, "q").isEmpty() && !str(q, "a").isEmpty()) quiz.add(new Question(str(q, "q"), str(q, "a"), w));
        }
        List<Favour> favours = new ArrayList<>();
        for (JsonElement e : list(o, "favours")) {
            JsonObject f = e.getAsJsonObject();
            int n = f.has("n") ? f.get("n").getAsInt() : 0;
            String kind = str(f, "kind");
            if (KINDS.contains(kind) && n > 0 && !str(f, "ask").isEmpty() && !str(f, "done").isEmpty())
                favours.add(new Favour(kind, str(f, "arg"), n, str(f, "ask"), str(f, "done")));
        }
        Map<String, List<String>> banter = new java.util.HashMap<>();
        if (o.has("banter") && o.get("banter").isJsonObject())
            for (String k : List.of(START, WIN, LOSE)) banter.put(k, List.copyOf(strings(list(o.getAsJsonObject("banter"), k))));
        return new GameData(List.copyOf(quiz), List.copyOf(favours), Map.copyOf(banter));
    }

    private static JsonArray list(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray();
    }

    private static List<String> strings(JsonArray a) {
        List<String> out = new ArrayList<>();
        for (JsonElement e : a) out.add(e.getAsString());
        return out;
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
    }
}
