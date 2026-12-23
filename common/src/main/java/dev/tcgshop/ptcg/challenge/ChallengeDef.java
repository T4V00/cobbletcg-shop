package dev.tcgshop.ptcg.challenge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 1.8.0: a themed PvE challenge (data/tcgshop/challenges/<id>.json): a gauntlet of stages against the AI. Each stage
 * is best-of-{@link #bestOf}; losing a stage ends the run (a new run pays the fee again). Clearing the last stage pays
 * the rewards (the full ones once, {@code repeatMoney} on later clears).
 * <pre>
 * { "type": "gym", "order": 1, "format": "standard", "best_of": 1, "fee": 2000, "color": "#3FA34D", "icon": "grass",
 *   "requires": ["gym_grass"], "rules": ["type:grass", "event_week:4:0"],
 *   "stages": [ { "name": "tcgshop.challenge.gym_grass.leader", "level": 2, "script": "generic",
 *                 "decks": [ ["hydrapple", "mega_venusaur"] ] } ],
 *   "rewards": { "money": 6000, "points": 12, "cosmetics": ["sleeve:gym_grass"], "advancement": "challenge_gym_grass",
 *                "sealed": 0, "repeat_money": 1500 } }
 * </pre>
 * A deck slot is a list of pool deck ids tried in order ("<id>" in the challenge's format, or "<format>/<id>"); none
 * found = the engine picks a deck by format and level. Names are translation keys.
 */
public record ChallengeDef(String id, String type, int order, String format, int bestOf, long fee, int color, String icon,
                           List<String> requires, List<String> rules, List<Stage> stages, Rewards rewards) {

    public static final Set<String> TYPES = Set.of("gym", "elite_four", "rocket", "fossil", "rule", "challenger");
    public static final Set<String> FORMATS = Set.of("standard", "expanded", "unlimited", "glc", "retro");
    /** Archetype script ids of the engine (phase4_contract.md). */
    public static final Set<String> SCRIPTS = Set.of("dragapult", "basic_box", "alakazam", "crustle", "slowking", "festival_lead",
            "zoroark", "excadrill", "generic");
    public static final Set<String> ENERGY_TYPES = Set.of("grass", "fire", "water", "lightning", "psychic", "fighting", "darkness",
            "metal", "dragon", "colorless", "fairy");

    /** name: translation key or (Challenger) a literal name; decks: one slot per game of the stage. */
    public record Stage(String name, boolean literal, int level, String script, List<List<String>> decks) {}

    public record Rewards(long money, int points, List<String> cosmetics, String advancement, int sealed, long repeatMoney) {}

    /** Wins needed to take a stage. */
    public int need() { return bestOf / 2 + 1; }

    public String nameKey() { return "tcgshop.challenge." + id + ".name"; }

    public String descKey() { return "tcgshop.challenge." + id + ".desc"; }

    // ------------------------------------------------------------------ rules

    /** The energy type a "type:<t>" or "mono_type:<t>" rule asks for, or null. */
    public String typeRule() {
        for (String r : rules) if (r.startsWith("type:") || r.startsWith("mono_type:")) return r.substring(r.indexOf(':') + 1);
        return null;
    }

    public boolean mono() {
        for (String r : rules) if (r.startsWith("mono_type:")) return true;
        return false;
    }

    /** "event_week:<every>:<offset>": only open on the weeks where week % every == offset. */
    public boolean openOnWeek(long week) {
        for (String r : rules)
            if (r.startsWith("event_week:")) {
                String[] p = r.split(":");
                int every = Integer.parseInt(p[1]), off = Integer.parseInt(p[2]);
                if (every > 0 && Math.floorMod(week, every) != off) return false;
            }
        return true;
    }

    /** Checks one rule string; returns a problem or "". */
    static String checkRule(String r) {
        String[] p = r.split(":");
        return switch (p[0]) {
            case "type", "mono_type" -> p.length == 2 && ENERGY_TYPES.contains(p[1]) ? "" : "bad type rule " + r;
            case "event_week" -> {
                try {
                    int every = Integer.parseInt(p[1]), off = Integer.parseInt(p[2]);
                    yield p.length == 3 && every > 0 && off >= 0 && off < every ? "" : "bad event_week " + r;
                } catch (RuntimeException ex) {
                    yield "bad event_week " + r;
                }
            }
            default -> "unknown rule " + r;
        };
    }

    // ------------------------------------------------------------------ parsing

    public static ChallengeDef parse(String id, JsonObject o) {
        String type = str(o, "type", "rule");
        if (!TYPES.contains(type)) throw new IllegalArgumentException("unknown type " + type);
        String format = str(o, "format", "standard").toLowerCase(Locale.ROOT);
        if (!FORMATS.contains(format)) throw new IllegalArgumentException("unknown format " + format);
        int bestOf = o.has("best_of") ? o.get("best_of").getAsInt() : 1;
        if (bestOf != 1 && bestOf != 3 && bestOf != 5) throw new IllegalArgumentException("best_of must be 1, 3 or 5");
        List<String> rules = strings(o, "rules");
        for (String r : rules) {
            String why = checkRule(r);
            if (!why.isEmpty()) throw new IllegalArgumentException(why);
        }
        List<Stage> stages = new ArrayList<>();
        if (o.has("stages"))
            for (JsonElement el : o.getAsJsonArray("stages")) stages.add(stage(el.getAsJsonObject(), false));
        if (stages.isEmpty() && !type.equals("challenger")) throw new IllegalArgumentException("no stages");
        return new ChallengeDef(id, type, o.has("order") ? o.get("order").getAsInt() : 0, format, bestOf,
                Math.max(0, o.has("fee") ? o.get("fee").getAsLong() : 0), color(str(o, "color", "#C62828")), str(o, "icon", type),
                strings(o, "requires"), rules, List.copyOf(stages), rewards(o.has("rewards") ? o.getAsJsonObject("rewards") : new JsonObject()));
    }

    static Stage stage(JsonObject s, boolean literal) {
        int level = s.has("level") ? s.get("level").getAsInt() : 2;
        if (level < 0 || level > 4) throw new IllegalArgumentException("level must be 0..4");
        String script = str(s, "script", "generic");
        if (!SCRIPTS.contains(script)) throw new IllegalArgumentException("unknown script " + script);
        List<List<String>> decks = new ArrayList<>();
        if (s.has("decks"))
            for (JsonElement slot : s.getAsJsonArray("decks")) {
                List<String> ids = new ArrayList<>();
                if (slot.isJsonArray()) for (JsonElement d : slot.getAsJsonArray()) ids.add(d.getAsString());
                else ids.add(slot.getAsString());
                decks.add(List.copyOf(ids));
            }
        return new Stage(str(s, "name", "tcgshop.challenge.opponent"), literal, level, script, List.copyOf(decks));
    }

    static Rewards rewards(JsonObject r) {
        return new Rewards(Math.max(0, r.has("money") ? r.get("money").getAsLong() : 0), r.has("points") ? r.get("points").getAsInt() : 0,
                strings(r, "cosmetics"), str(r, "advancement", ""), Math.max(0, r.has("sealed") ? r.get("sealed").getAsInt() : 0),
                Math.max(0, r.has("repeat_money") ? r.get("repeat_money").getAsLong() : 0));
    }

    static String str(JsonObject o, String k, String def) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : def;
    }

    static List<String> strings(JsonObject o, String k) {
        List<String> l = new ArrayList<>();
        if (o.has(k) && o.get(k).isJsonArray()) for (JsonElement e : (JsonArray) o.get(k)) l.add(e.getAsString());
        return List.copyOf(l);
    }

    static int color(String hex) {
        String h = hex.startsWith("#") ? hex.substring(1) : hex;
        try {
            return 0xFF000000 | (int) Long.parseLong(h, 16);
        } catch (NumberFormatException ex) {
            return 0xFFC62828;
        }
    }
}
