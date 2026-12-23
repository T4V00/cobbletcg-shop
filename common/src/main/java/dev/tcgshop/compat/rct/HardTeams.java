package dev.tcgshop.compat.rct;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import org.jetbrains.annotations.Nullable;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 2.2.0: the Hard Mode team files, data/tcgshop/rct_hard/&lt;trainerId&gt;.json (written by tools/gen_hard_teams_22.py;
 * datapacks may override them). Loaded from the server resource manager (present on both loaders), checked by
 * {@link #validate} and parsed with rctmod's own Gson into rctmod TrainerTeam objects. An invalid file only disables
 * that leader (one warning), never the whole feature.
 *
 * Without mega_showdown the mega stones and Z-crystals would not resolve in RCT, so they are swapped for plain Cobblemon
 * items (the Pokémon then simply fights without its gimmick); tera types stay (Cobblemon supports Terastal itself).
 */
public final class HardTeams {
    private HardTeams() {}

    public static final String FORMAT = "GEN_9_DOUBLES";
    public static final Set<String> TERA_TYPES = Set.of("normal", "fire", "water", "grass", "electric", "ice", "fighting",
            "poison", "ground", "flying", "psychic", "bug", "rock", "ghost", "dragon", "dark", "steel", "fairy", "stellar");
    /** mega_showdown 1.3.3 mega stones (the only ids a team may hold). */
    public static final Set<String> MEGA_STONES = Set.of(("abomasite absolite aerodactylite aggronite alakazite altarianite "
            + "ampharosite audinite banettite barbaracite baxcalibrite beedrillite blastoisinite blazikenite cameruptite chandelurite "
            + "charizardite_x charizardite_y chesnaughtite chimechite clefablite crabominite delphoxite diancite dragalgite dragoninite "
            + "drampanite eelektrossite emboarite excadrite falinksite feraligite floettite froslassite galladite garchompite gardevoirite "
            + "gengarite glalitite glimmoranite golisopite golurkite greninjite gyaradosite hawluchanite heracronite houndoominite "
            + "kangaskhanite latiasite latiosite lopunnite lucarionite malamarite manectite mawilite medichamite meganiumite meowsticite "
            + "metagrossite mewtwonite_x mewtwonite_y pidgeotite pinsirite pyroarite raichunite_x raichunite_y sablenite salamencite "
            + "sceptilite scizorite scolipite scovillainite scraftinite sharpedonite skarmorite slowbronite staraptite starminite "
            + "steelixite swampertite tyranitarite venusaurite victreebelite").split(" "));
    /** Z-crystal ids (mega_showdown): every "&lt;x&gt;ium_z" plus the species crystals named "&lt;stone&gt;_z". */
    public static boolean isZCrystal(String item) {
        String b = bare(item);
        return b.endsWith("ium_z") || b.equals("absolite_z") || b.equals("garchompite_z") || b.equals("lucarionite_z");
    }

    public static boolean isMegaStone(String item) {
        return MEGA_STONES.contains(bare(item));
    }

    /** Items given instead of mega_showdown items when that mod is absent (first one the team does not hold yet). */
    private static final String[] FALLBACK_ITEMS = {"cobblemon:life_orb", "cobblemon:expert_belt", "cobblemon:sitrus_berry",
            "cobblemon:leftovers", "cobblemon:lum_berry", "cobblemon:shell_bell", "cobblemon:muscle_band", "cobblemon:wise_glasses"};

    // ------------------------------------------------------------------ cache (rebuilt after every data reload)

    /** id -> parsed rctmod TrainerTeam (only valid ones). */
    private static final Map<String, Object> TEAMS = new LinkedHashMap<>();
    /** id -> why its file was rejected. */
    private static final Map<String, String> INVALID = new LinkedHashMap<>();
    private static boolean loaded;

    static synchronized void invalidate() {
        loaded = false;
        TEAMS.clear();
        INVALID.clear();
    }

    /** The parsed Hard Mode team of a leader, or null (no file / invalid / rctmod absent). */
    @Nullable
    static synchronized Object team(MinecraftServer server, String trainerId) {
        ensure(server);
        return TEAMS.get(trainerId);
    }

    static synchronized Map<String, String> invalid(MinecraftServer server) {
        ensure(server);
        return new LinkedHashMap<>(INVALID);
    }

    static synchronized int validCount(MinecraftServer server) {
        ensure(server);
        return TEAMS.size();
    }

    private static void ensure(MinecraftServer server) {
        if (loaded || server == null) return;
        loaded = true;
        if (!RctReflect.available()) return;
        boolean megaShowdown = Platform.INSTANCE.isModLoaded("mega_showdown");
        for (RctGyms.Leader l : RctGyms.leaders()) {
            JsonObject json = read(server, l.trainerId());
            if (json == null) {
                INVALID.put(l.trainerId(), "missing file");
                continue;
            }
            if (!megaShowdown) stripMegaShowdown(json);
            applyBagOverride(json, HardGymsConfig.INSTANCE.bagFullRestores);
            List<String> problems = validate(json, l);
            if (!problems.isEmpty()) {
                INVALID.put(l.trainerId(), String.join("; ", problems));
                TcgShop.LOGGER.warn("[tcgshop] Hard Mode team of {} rejected: {}", l.trainerId(), INVALID.get(l.trainerId()));
                continue;
            }
            try {
                Object team = RctReflect.parseTeam(json.toString());
                if (team == null || RctReflect.teamSize(team) != 6) throw new IllegalStateException("RCT read an empty team");
                TEAMS.put(l.trainerId(), team);
            } catch (Throwable t) {
                INVALID.put(l.trainerId(), "RCT could not read it: " + t.getMessage());
                TcgShop.LOGGER.warn("[tcgshop] Hard Mode team of {} could not be parsed by RCT", l.trainerId(), t);
            }
        }
        TcgShop.LOGGER.info("[tcgshop] Hard Mode gyms: {} / {} leader teams ready{}", TEAMS.size(), RctGyms.leaders().size(),
                megaShowdown ? "" : " (mega_showdown absent: mega stones and Z-crystals replaced)");
    }

    /** data/tcgshop/rct_hard/&lt;id&gt;.json from the server resources, or null. */
    @Nullable
    static JsonObject read(MinecraftServer server, String trainerId) {
        try {
            Optional<Resource> res = server.getResourceManager().getResource(file(trainerId));
            if (res.isEmpty()) return null;
            try (Reader r = res.get().openAsReader()) {
                JsonElement e = JsonParser.parseReader(r);
                return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
            }
        } catch (Throwable t) {
            TcgShop.LOGGER.warn("[tcgshop] Could not read the Hard Mode team of {}", trainerId, t);
            return null;
        }
    }

    public static ResourceLocation file(String trainerId) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "rct_hard/" + trainerId + ".json");
    }

    // ------------------------------------------------------------------ pure checks (also used by the selftest)

    /** Gimmicks of a team file: mega stone holders, Z-crystal holders, tera types. */
    public record Gimmicks(int megas, int zs, int teras) {}

    public static Gimmicks gimmicks(JsonObject team) {
        int m = 0, z = 0, t = 0;
        for (JsonObject mon : mons(team)) {
            for (String it : items(mon)) {
                if (isMegaStone(it)) m++;
                if (isZCrystal(it)) z++;
            }
            if (tera(mon) != null) t++;
        }
        return new Gimmicks(m, z, t);
    }

    /** Gimmick budget by level cap: &lt;=25 none; 26-45 one in total; 46-60 one mega + one tera; &gt;=61 one of each (Z not on the mega). */
    public static boolean budgetOk(int cap, Gimmicks g) {
        if (cap <= 25) return g.megas() == 0 && g.zs() == 0 && g.teras() == 0;
        if (cap <= 45) return g.megas() + g.zs() + g.teras() <= 1;
        if (cap <= 60) return g.megas() <= 1 && g.teras() <= 1 && g.zs() == 0;
        return g.megas() <= 1 && g.teras() <= 1 && g.zs() <= 1;
    }

    /**
     * Every rule a Hard Mode team must follow; empty list = valid. 6 Pokémon, all at the leader's level cap (so RCT's
     * level cap never changes), &lt;=4 moves, EVs &lt;=252 each and &lt;=510 in total, IVs 0..31, doubles, at most one mega stone
     * and one Z-crystal, known tera types, the gimmick budget, and (when Cobblemon is loaded) species that exist.
     */
    public static List<String> validate(JsonObject team, RctGyms.Leader l) {
        List<String> out = new ArrayList<>();
        if (!FORMAT.equals(str(team, "battleFormat"))) out.add("battleFormat must be " + FORMAT);
        List<JsonObject> mons = mons(team);
        if (mons.size() != 6) out.add("needs 6 Pokemon, has " + mons.size());
        Set<String> held = new HashSet<>();
        for (JsonObject mon : mons) {
            String sp = str(mon, "species");
            if (sp.isEmpty()) out.add("a Pokemon without species");
            int lv = mon.has("level") ? mon.get("level").getAsInt() : -1;
            if (lv != l.levelCap()) out.add(sp + " level " + lv + " != cap " + l.levelCap());
            JsonArray moves = mon.has("moveset") && mon.get("moveset").isJsonArray() ? mon.getAsJsonArray("moveset") : new JsonArray();
            if (moves.isEmpty() || moves.size() > 4) out.add(sp + " has " + moves.size() + " moves");
            int sum = 0;
            JsonObject evs = mon.has("evs") && mon.get("evs").isJsonObject() ? mon.getAsJsonObject("evs") : new JsonObject();
            for (Map.Entry<String, JsonElement> e : evs.entrySet()) {
                int v = e.getValue().getAsInt();
                if (v < 0 || v > 252) out.add(sp + " EV " + e.getKey() + "=" + v);
                sum += v;
            }
            if (sum > 510) out.add(sp + " EV total " + sum);
            JsonObject ivs = mon.has("ivs") && mon.get("ivs").isJsonObject() ? mon.getAsJsonObject("ivs") : new JsonObject();
            for (Map.Entry<String, JsonElement> e : ivs.entrySet()) {
                int v = e.getValue().getAsInt();
                if (v < 0 || v > 31) out.add(sp + " IV " + e.getKey() + "=" + v);
            }
            for (String it : items(mon)) if (!held.add(bare(it))) out.add("item " + it + " held twice");
            String tera = tera(mon);
            if (tera != null && !TERA_TYPES.contains(tera)) out.add(sp + " unknown tera type " + tera);
            if (!sp.isEmpty() && !CobblemonSpecies.exists(sp)) out.add("unknown species " + sp);
        }
        Gimmicks g = gimmicks(team);
        if (g.megas() > 1) out.add(g.megas() + " mega stones");
        if (g.zs() > 1) out.add(g.zs() + " Z-crystals");
        if (!budgetOk(l.levelCap(), g)) out.add("gimmick budget exceeded for cap " + l.levelCap());
        for (JsonObject mon : mons)
            for (String it : items(mon))
                if (it.contains(":") && !it.startsWith("cobblemon:") && !it.startsWith("mega_showdown:") && !it.startsWith("minecraft:"))
                    out.add("unexpected item namespace " + it);
        return out;
    }

    /** Replaces mega_showdown items by plain Cobblemon items (no duplicates within the team). */
    static void stripMegaShowdown(JsonObject team) {
        Set<String> used = new HashSet<>();
        for (JsonObject mon : mons(team)) for (String it : items(mon)) used.add(full(it));
        for (JsonObject mon : mons(team)) {
            List<String> its = items(mon);
            if (its.isEmpty() || !full(its.get(0)).startsWith("mega_showdown:")) continue;
            String repl = null;
            for (String f : FALLBACK_ITEMS) if (!used.contains(f)) { repl = f; break; }
            JsonArray arr = new JsonArray();
            if (repl != null) {
                arr.add(repl);
                used.add(repl);
            }
            mon.add("heldItem", arr);
        }
    }

    static void applyBagOverride(JsonObject team, @Nullable Integer fullRestores) {
        if (fullRestores == null) return;
        JsonArray bag = new JsonArray();
        if (fullRestores > 0) {
            JsonObject o = new JsonObject();
            o.addProperty("item", "cobblemon:full_restore");
            o.addProperty("quantity", fullRestores);
            bag.add(o);
        }
        team.add("bag", bag);
        JsonObject rules = team.has("battleRules") && team.get("battleRules").isJsonObject() ? team.getAsJsonObject("battleRules") : new JsonObject();
        rules.addProperty("maxItemUses", fullRestores);
        team.add("battleRules", rules);
    }

    static List<JsonObject> mons(JsonObject team) {
        List<JsonObject> out = new ArrayList<>();
        if (team.has("team") && team.get("team").isJsonArray())
            for (JsonElement e : team.getAsJsonArray("team")) if (e.isJsonObject()) out.add(e.getAsJsonObject());
        return out;
    }

    static List<String> items(JsonObject mon) {
        List<String> out = new ArrayList<>();
        if (!mon.has("heldItem")) return out;
        JsonElement e = mon.get("heldItem");
        if (e.isJsonArray()) {
            for (JsonElement x : e.getAsJsonArray()) if (x.isJsonPrimitive()) out.add(x.getAsString());
        } else if (e.isJsonPrimitive()) out.add(e.getAsString());
        return out;
    }

    @Nullable
    static String tera(JsonObject mon) {
        if (!mon.has("gimmicks") || !mon.get("gimmicks").isJsonObject()) return null;
        JsonObject g = mon.getAsJsonObject("gimmicks");
        return g.has("tera") && g.get("tera").isJsonPrimitive() ? g.get("tera").getAsString().toLowerCase(Locale.ROOT) : null;
    }

    static String str(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
    }

    /** "mega_showdown:gengarite" / "gengarite" -> "gengarite". */
    static String bare(String item) {
        int c = item.indexOf(':');
        return (c < 0 ? item : item.substring(c + 1)).toLowerCase(Locale.ROOT);
    }

    /** RCT resolves bare item ids in the cobblemon namespace. */
    static String full(String item) {
        return item.contains(":") ? item : "cobblemon:" + item;
    }

    /** Species check through Cobblemon's registry (reflection; always true when Cobblemon is absent). */
    static final class CobblemonSpecies {
        private static Object registry;
        private static java.lang.reflect.Method getByName;
        private static boolean tried;

        static synchronized boolean exists(String species) {
            if (!tried) {
                tried = true;
                if (Platform.INSTANCE.isModLoaded("cobblemon")) {
                    try {
                        Class<?> c = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
                        registry = c.getField("INSTANCE").get(null);
                        getByName = c.getMethod("getByName", String.class);
                    } catch (Throwable t) {
                        registry = null;
                    }
                }
            }
            if (registry == null || getByName == null) return true;
            try {
                // the species registry is empty until Cobblemon loaded its data: never reject on that
                Object count = registry.getClass().getMethod("count").invoke(registry);
                if (count instanceof Integer n && n == 0) return true;
            } catch (Throwable ignored) {
                // no count(): just ask
            }
            try {
                return getByName.invoke(registry, species.toLowerCase(Locale.ROOT)) != null;
            } catch (Throwable t) {
                return true;
            }
        }
    }
}
