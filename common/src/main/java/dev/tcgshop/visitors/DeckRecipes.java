package dev.tcgshop.visitors;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * 2.0.0 (Phase 6): the Retired Pro's deck recipes = the competitive meta decks the duel AI uses
 * (data/tcgshop/ptcg_meta_decks.json: engine full names like "Dreepy TWM"). Read once, lazily; pure afterwards.
 */
public final class DeckRecipes {
    private DeckRecipes() {}

    /** All recipes are Standard decks (the meta list is the Standard metagame). */
    public static final String FORMAT = "standard";

    public record Recipe(String id, String name, List<String> cards) {}

    private static volatile List<Recipe> recipes;

    public static List<Recipe> all() {
        List<Recipe> r = recipes;
        if (r != null) return r;
        List<Recipe> out = new ArrayList<>();
        try (var in = DeckRecipes.class.getResourceAsStream("/data/tcgshop/ptcg_meta_decks.json")) {
            if (in != null) for (JsonElement e : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                List<String> cards = new ArrayList<>();
                for (JsonElement c : o.getAsJsonArray("cards")) cards.add(c.getAsString());
                if (!cards.isEmpty()) out.add(new Recipe(o.get("id").getAsString(), o.get("name").getAsString(), Collections.unmodifiableList(cards)));
            }
        } catch (Exception ex) {
            TcgShop.LOGGER.warn("[visitors] could not read the meta decks: {}", ex.toString());
        }
        recipes = r = Collections.unmodifiableList(out);
        return r;
    }

    /** The recipe a player gets for that week (and n-th recipe of the week): seeded, so it does not change on re-talks. */
    public static Recipe pick(UUID player, long week, int n) {
        List<Recipe> all = all();
        if (all.isEmpty()) return null;
        long h = player.getMostSignificantBits() * 31 + player.getLeastSignificantBits();
        h = h * 0x9E3779B97F4A7C15L + week * 1_000_003L + n * 7919L;
        h ^= h >>> 29;
        return all.get((int) Math.floorMod(h, (long) all.size()));
    }
}
