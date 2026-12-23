package dev.tcgshop.events;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 2.0.0 (Phase 6): schema check for event definitions (data/&lt;ns&gt;/tcgshop_events/*.json), so a typo in a datapack is
 * reported instead of silently ignored. {@link #validate} returns messages, each starting with {@link #ERROR} or
 * {@link #WARN}:
 * <ul>
 *   <li>errors: not an object, bad category/tier, effects/variants of the wrong shape, an effect without a known type,
 *       bad pickSpecies.from / npc.npc;</li>
 *   <li>warnings: unknown keys (top level, conditions, variants, effects per type; "_comment" is always fine).</li>
 * </ul>
 * {@link #validateWithLang} also checks (for the tcgshop namespace) the lang keys in both bundled lang files
 * (en_us, es_es): {@code tcgshop.event.<path>.name/.desc/.start} (and {@code .pick} with pickSpecies) are errors,
 * a missing {@code .fix} of a negative event is a warning. EventRegistry logs the messages on reload; the eventtest and
 * the npcs_events selftest fail on errors. Pure apart from reading the lang files from the classpath once.
 */
public final class EventSchema {
    private EventSchema() {}

    public static final String ERROR = "error: ", WARN = "warning: ";

    static final Set<String> TOP = Set.of("_comment", "enabled", "category", "tier", "template", "weight", "duration", "conditions",
            "effects", "variants", "review", "notify", "chain", "pickSpecies");
    static final Set<String> CONDITIONS = Set.of("biomes", "cooldownDays", "exclusiveGroup", "flags", "maxPerWeek", "maxTemp", "maxTier",
            "minDecor", "minDisplays", "minRegulars", "minSales", "minStars", "minTemp", "minTier", "nearbyPokemon", "notBiomes", "notFlags",
            "rep", "requires", "time", "weather");
    static final Set<String> VARIANT = Set.of("key", "weight", "replace", "effects", "conditions");
    static final Set<String> REVIEW = Set.of("tag", "chance", "mood", "fixedChance");
    static final Set<String> NOTIFY = Set.of("toast", "lines", "count", "chance");
    static final Set<String> CHAIN = Set.of("next", "withinDays", "weightMult");
    static final Set<String> PICK = Set.of("from");
    static final Set<String> CATEGORIES = Set.of("positive", "neutral", "negative");
    static final Set<String> TIERS = Set.of("common", "uncommon", "rare", "extraordinary");

    /** Known keys per effect type ("type" and "_comment" are always allowed). A type not listed only gets the type check. */
    static final Map<String, Set<String>> EFFECT_KEYS = Map.of(
            "modifier", Set.of("buy", "buyMult", "decorDelta", "haggleMult", "lightDelta", "lighting", "maxCustAdd", "moodStart", "patienceMult",
                    "perceivedMult", "repDelta", "revenueMult", "serviceMult", "spawnMult", "typeW", "while"),
            "visitor", Set.of("browses", "buyMult", "charity", "count", "customer", "delay", "fairSeller", "filter", "gap", "inspector", "lines",
                    "linesCount", "minStars", "money", "moodStart", "noBuy", "outcome", "patienceMult", "priceCap", "purchases", "regular", "rep",
                    "resolveOnVisit", "selfTag", "spawn", "ticks", "title", "troublemaker"),
            "supplier", Set.of("factor", "perk", "spawn", "speedup", "uses"),
            "reward", Set.of("charity", "loot", "minDecor", "money", "perUnit", "rank", "rankMinRep", "rolls", "scale", "smellReset", "tempRep",
                    "tempRepMax", "tempRepScale", "tip", "when"),
            "staff", Set.of("count", "distracted", "lines", "serviceMult"),
            "notify", Set.of("message", "particles", "whileUnresolved"),
            "metric", Set.of("count", "metric"),
            "actor", Set.of("behaviour", "closeDoor", "count", "cry", "disable", "disableCount", "endWhenGone", "feed", "hidden", "leaveCustomers",
                    "level", "lighting", "particles", "pet", "petLeaves", "registerDown", "resolve", "resolveEvent", "resolveEvents", "revealRadius",
                    "reviewTag", "reward", "serviceFlicker", "shiny", "shooHits", "species", "speciesByBiome", "theft", "trainer"),
            "incident", Set.of("closeDoor", "consume", "count", "delay", "disable", "fix", "hand", "hits", "items", "kind", "lighting", "loot",
                    "message", "money", "near", "registerDown", "resolveWhen", "reviewTag", "rolls", "uses", "weeklyCap"),
            "npc", Set.of("npc", "count", "delay", "stay"));
    static final Set<String> TRAINER = Set.of("name", "team", "skill", "advancement");
    static final Set<String> NPCS = Set.of("retired_pro", "card_artist", "binder_kid", "officer");

    public static boolean isError(String msg) { return msg.startsWith(ERROR); }

    public static long errors(List<String> msgs) { return msgs.stream().filter(EventSchema::isError).count(); }

    /** Structure check (no lang). */
    public static List<String> validate(String id, JsonObject def) {
        List<String> out = new ArrayList<>();
        if (def == null) {
            out.add(ERROR + id + ": not a JSON object");
            return out;
        }
        unknown(out, id, "", def, TOP);
        enumField(out, id, def, "category", CATEGORIES);
        enumField(out, id, def, "tier", TIERS);
        object(out, id, def, "conditions", CONDITIONS);
        object(out, id, def, "review", REVIEW);
        object(out, id, def, "notify", NOTIFY);
        object(out, id, def, "chain", CHAIN);
        if (object(out, id, def, "pickSpecies", PICK)) {
            String from = str(def.getAsJsonObject("pickSpecies"), "from");
            if (!from.isEmpty() && !from.equals("nearby") && !from.equals("catalog")) out.add(ERROR + id + ": pickSpecies.from '" + from + "' (nearby|catalog)");
        }
        effects(out, id, "effects", def.get("effects"));
        JsonElement vs = def.get("variants");
        if (vs != null) {
            if (!vs.isJsonArray()) out.add(ERROR + id + ": variants must be an array");
            else for (int i = 0; i < vs.getAsJsonArray().size(); i++) {
                JsonElement ve = vs.getAsJsonArray().get(i);
                String where = "variants[" + i + "]";
                if (!ve.isJsonObject()) { out.add(ERROR + id + ": " + where + " must be an object"); continue; }
                JsonObject v = ve.getAsJsonObject();
                unknown(out, id, where + ".", v, VARIANT);
                object(out, id, v, "conditions", CONDITIONS);
                effects(out, id, where + ".effects", v.get("effects"));
            }
        }
        if (def.get("effects") == null && vs == null) out.add(ERROR + id + ": no effects");
        return out;
    }

    /** Structure plus the lang keys in both bundled lang files (tcgshop namespace only). */
    public static List<String> validateWithLang(String id, JsonObject def) {
        List<String> out = validate(id, def);
        if (def == null || !id.startsWith("tcgshop:")) return out;
        String k = EventDef.langKey(id);
        boolean negative = "negative".equalsIgnoreCase(str(def, "category"));
        for (String file : List.of("en_us", "es_es")) {
            Map<String, String> lang = lang(file);
            if (lang.isEmpty()) { out.add(WARN + id + ": lang " + file + " not readable"); continue; }
            for (String s : List.of(".name", ".desc", ".start")) if (!lang.containsKey(k + s)) out.add(ERROR + id + ": missing " + file + " " + k + s);
            if (def.has("pickSpecies") && !lang.containsKey(k + ".pick")) out.add(ERROR + id + ": missing " + file + " " + k + ".pick");
            if (negative && !lang.containsKey(k + ".fix")) out.add(WARN + id + ": missing " + file + " " + k + ".fix");
        }
        return out;
    }

    /**
     * Every event JSON the server sees (datapacks included, disabled ones skipped), with or without the lang check.
     * Reads the files again: for the selftests only.
     */
    public static List<String> checkAll(net.minecraft.server.packs.resources.ResourceManager rm, boolean withLang) {
        List<String> out = new ArrayList<>();
        for (var e : rm.listResources(EventRegistry.FOLDER, p -> p.getPath().endsWith(".json")).entrySet()) {
            String path = e.getKey().getPath().substring(EventRegistry.FOLDER.length() + 1, e.getKey().getPath().length() - 5);
            String id = e.getKey().getNamespace() + ":" + path;
            try (var r = e.getValue().openAsReader()) {
                JsonElement el = JsonParser.parseReader(r);
                if (!el.isJsonObject()) { out.add(ERROR + id + ": not a JSON object"); continue; }
                JsonObject o = el.getAsJsonObject();
                if (o.has("enabled") && !o.get("enabled").getAsBoolean()) continue;
                out.addAll(withLang ? validateWithLang(id, o) : validate(id, o));
            } catch (Exception ex) {
                out.add(ERROR + id + ": unreadable (" + ex.getMessage() + ")");
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers

    private static void effects(List<String> out, String id, String where, JsonElement el) {
        if (el == null) return;
        if (!el.isJsonArray()) { out.add(ERROR + id + ": " + where + " must be an array"); return; }
        for (int i = 0; i < el.getAsJsonArray().size(); i++) {
            JsonElement e = el.getAsJsonArray().get(i);
            String w = where + "[" + i + "]";
            if (!e.isJsonObject()) { out.add(ERROR + id + ": " + w + " must be an object"); continue; }
            JsonObject o = e.getAsJsonObject();
            String type = str(o, "type").toLowerCase(Locale.ROOT);
            if (type.isEmpty()) { out.add(ERROR + id + ": " + w + " has no type"); continue; }
            if (EffectTypes.get(type) == null && !EFFECT_KEYS.containsKey(type)) { out.add(ERROR + id + ": " + w + " unknown effect type '" + type + "'"); continue; }
            Set<String> known = EFFECT_KEYS.get(type);
            if (known != null) for (String key : o.keySet())
                if (!key.equals("type") && !key.equals("_comment") && !known.contains(key)) out.add(WARN + id + ": " + w + " (" + type + ") unknown key '" + key + "'");
            if (type.equals("npc") && !NPCS.contains(str(o, "npc").toLowerCase(Locale.ROOT)))
                out.add(ERROR + id + ": " + w + " npc '" + str(o, "npc") + "' (retired_pro|card_artist|binder_kid|officer)");
            if (type.equals("actor") && o.has("trainer")) {
                if (!o.get("trainer").isJsonObject()) out.add(ERROR + id + ": " + w + ".trainer must be an object");
                else {
                    JsonObject t = o.getAsJsonObject("trainer");
                    unknown(out, id, w + ".trainer.", t, TRAINER);
                    if (!t.has("team") || !t.get("team").isJsonArray() || t.getAsJsonArray("team").isEmpty()) out.add(ERROR + id + ": " + w + ".trainer.team must be a non-empty array");
                }
            }
        }
    }

    private static void unknown(List<String> out, String id, String prefix, JsonObject o, Set<String> known) {
        for (String key : o.keySet()) if (!key.equals("_comment") && !known.contains(key)) out.add(WARN + id + ": unknown key '" + prefix + key + "'");
    }

    /** true when present and an object (then its keys are checked). */
    private static boolean object(List<String> out, String id, JsonObject o, String key, Set<String> known) {
        if (!o.has(key)) return false;
        if (!o.get(key).isJsonObject()) { out.add(ERROR + id + ": " + key + " must be an object"); return false; }
        unknown(out, id, key + ".", o.getAsJsonObject(key), known);
        return true;
    }

    private static void enumField(List<String> out, String id, JsonObject o, String key, Set<String> allowed) {
        if (!o.has(key)) return;
        String v = str(o, key).trim().toLowerCase(Locale.ROOT);
        if (!allowed.contains(v)) out.add(ERROR + id + ": " + key + " '" + str(o, key) + "' (" + String.join("|", allowed) + ")");
    }

    private static String str(JsonObject o, String k) {
        try {
            JsonElement e = o.get(k);
            return e == null || !e.isJsonPrimitive() ? "" : e.getAsString();
        } catch (Exception ex) {
            return "";
        }
    }

    private static final Map<String, Map<String, String>> LANG = new HashMap<>();

    /** Bundled lang file (assets/tcgshop/lang/&lt;name&gt;.json), read once. */
    static synchronized Map<String, String> lang(String name) {
        return LANG.computeIfAbsent(name, n -> {
            Map<String, String> m = new HashMap<>();
            try (InputStream in = EventSchema.class.getResourceAsStream("/assets/tcgshop/lang/" + n + ".json")) {
                if (in != null) for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().entrySet())
                    if (e.getValue().isJsonPrimitive()) m.put(e.getKey(), e.getValue().getAsString());
            } catch (Exception ignored) {}
            return m;
        });
    }

    /** Set of all keys of a bundled lang file (selftests). */
    public static Set<String> langKeys(String name) {
        return new HashSet<>(lang(name).keySet());
    }
}
