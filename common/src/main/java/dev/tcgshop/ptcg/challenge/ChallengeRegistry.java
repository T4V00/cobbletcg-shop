package dev.tcgshop.ptcg.challenge;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jetbrains.annotations.Nullable;

import java.io.Reader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 1.8.0: loads data/tcgshop/challenges/*.json (challengers.json = the Challenger ladder, every other file = one
 * {@link ChallengeDef}) and notes which pool decks exist (data/tcgshop/ptcg_decks/<format>/<id>.json) so a missing
 * deck id falls back to the engine's own pick instead of failing.
 */
public final class ChallengeRegistry implements ResourceManagerReloadListener {
    public static final String FOLDER = "challenges", DECKS = "ptcg_decks", LADDER_FILE = "challengers";

    private static volatile Map<String, ChallengeDef> defs = Map.of();
    private static volatile ChallengerLadder ladder = ChallengerLadder.EMPTY;
    /** "<format>/<id>" of every pool deck file. */
    private static volatile Set<String> decks = Set.of();
    private static volatile List<String> errors = List.of();
    private static volatile boolean loaded;

    public static Collection<ChallengeDef> all() { return defs.values(); }

    @Nullable
    public static ChallengeDef get(String id) { return defs.get(id); }

    public static ChallengerLadder ladder() { return ladder; }

    public static Set<String> knownDecks() { return decks; }

    public static List<String> errors() { return errors; }

    public static boolean loaded() { return loaded; }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Map<String, ChallengeDef> out = new LinkedHashMap<>();
        List<String> errs = new ArrayList<>();
        ChallengerLadder lad = ChallengerLadder.EMPTY;
        List<Map.Entry<ResourceLocation, Resource>> files = new ArrayList<>(
                manager.listResources(FOLDER, p -> p.getNamespace().equals(TcgShop.MOD_ID) && p.getPath().endsWith(".json")).entrySet());
        files.sort(Map.Entry.comparingByKey());
        for (Map.Entry<ResourceLocation, Resource> e : files) {
            String path = e.getKey().getPath();
            String id = path.substring(FOLDER.length() + 1, path.length() - 5);
            try (Reader r = e.getValue().openAsReader()) {
                JsonObject o = JsonParser.parseReader(r).getAsJsonObject();
                if (id.equals(LADDER_FILE)) lad = ChallengerLadder.parse(o);
                else {
                    if (o.has("enabled") && !o.get("enabled").getAsBoolean()) continue;
                    if (id.equals(Challenges.CHALLENGER)) throw new IllegalArgumentException("reserved id");
                    out.put(id, ChallengeDef.parse(id, o));
                }
            } catch (Exception ex) {
                errs.add(id + ": " + ex.getMessage());
                TcgShop.LOGGER.warn("[challenges] discarded {}: {}", id, ex.getMessage());
            }
        }
        Set<String> d = new HashSet<>();
        for (ResourceLocation f : manager.listResources(DECKS, p -> p.getNamespace().equals(TcgShop.MOD_ID) && p.getPath().endsWith(".json")).keySet()) {
            String rel = f.getPath().substring(DECKS.length() + 1, f.getPath().length() - 5); // "<format>/<id>"
            if (rel.indexOf('/') > 0) d.add(rel);
        }
        List<ChallengeDef> sorted = new ArrayList<>(out.values());
        sorted.sort((a, b) -> a.type().equals(b.type()) ? Integer.compare(a.order(), b.order()) : Integer.compare(typeRank(a.type()), typeRank(b.type())));
        Map<String, ChallengeDef> ordered = new LinkedHashMap<>();
        for (ChallengeDef c : sorted) ordered.put(c.id(), c);
        defs = Collections.unmodifiableMap(ordered);
        ladder = lad;
        decks = Set.copyOf(d);
        errors = List.copyOf(errs);
        loaded = true;
        TcgShop.LOGGER.info("[challenges] {} challenges, {} challengers, {} pool decks known ({} discarded)",
                ordered.size(), lad.challengers().size(), d.size(), errs.size());
    }

    private static int typeRank(String t) {
        return switch (t) {
            case "gym" -> 0;
            case "elite_four" -> 1;
            case "rocket" -> 2;
            case "fossil" -> 3;
            default -> 4;
        };
    }

    /**
     * The pool deck to force for one game: the first id of the slot that exists ("<id>" in the challenge's format,
     * or an explicit "<format>/<id>"), as the bare id; null = none found (the engine picks by format and level).
     */
    @Nullable
    public static String resolveDeck(String format, List<String> slot) {
        Set<String> known = decks;
        for (String id : slot) {
            if (id.indexOf('/') > 0) {
                if (known.contains(id)) return id.substring(id.indexOf('/') + 1);
                continue;
            }
            if (known.contains(format + "/" + id)) return id;
        }
        // 1.8.0: no "any format" fallback any more: a deck of another format would fail the match's format check and be
        // swapped for a random pick (the selftest now fails on slots that resolve to nothing)
        return null;
    }
}
