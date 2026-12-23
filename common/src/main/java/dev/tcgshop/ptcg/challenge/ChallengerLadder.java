package dev.tcgshop.ptcg.challenge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 1.8.0: the Challenger ladder (data/tcgshop/challenges/challengers.json): 10 named challengers, one per week in
 * rotation (week = UTC weeks, Monday to Sunday). Each has a signature deck (game 1) and two other top decks (games 2
 * and 3), a skin and a unique playmat. The run is a best-of-3 at AI level 4.
 */
public record ChallengerLadder(String format, int level, long fee, long prize, int points, List<String> sealedSets,
                               List<String> cosmetics, String advancement, String ladderAdvancement, List<String> ladderCosmetics,
                               int offset, List<Entry> challengers) {

    /** One challenger. epithet: tcgshop.challenger.<id>.epithet; species: the title shown above the name. */
    public record Entry(String id, String name, boolean female, String species, String script, List<List<String>> decks, String cosmetic) {}

    public static final ChallengerLadder EMPTY = new ChallengerLadder("standard", 4, 0, 0, 0, List.of(), List.of(), "", "", List.of(), 0, List.of());

    /** Index of this week's challenger. */
    public int indexForWeek(long week) {
        return challengers.isEmpty() ? -1 : (int) Math.floorMod(week + offset, challengers.size());
    }

    public Entry forWeek(long week) {
        int i = indexForWeek(week);
        return i < 0 ? null : challengers.get(i);
    }

    public Entry byId(String id) {
        for (Entry e : challengers) if (e.id.equals(id)) return e;
        return null;
    }

    /** This week's run as a ChallengeDef (id "challenger"): one best-of-3 stage with the challenger's 3 decks. */
    public ChallengeDef def(Entry e) {
        List<String> cos = new ArrayList<>(cosmetics);
        if (e.cosmetic != null && !e.cosmetic.isEmpty()) cos.add(e.cosmetic);
        ChallengeDef.Stage st = new ChallengeDef.Stage(e.name, true, level, e.script, e.decks);
        return new ChallengeDef(Challenges.CHALLENGER, "challenger", 0, format, 3, fee, 0xFFD94BC9, "challenger", List.of(), List.of(),
                List.of(st), new ChallengeDef.Rewards(prize, points, List.copyOf(cos), advancement, 1, 0));
    }

    public static ChallengerLadder parse(JsonObject o) {
        String format = ChallengeDef.str(o, "format", "standard").toLowerCase(Locale.ROOT);
        if (!ChallengeDef.FORMATS.contains(format)) throw new IllegalArgumentException("unknown format " + format);
        int level = o.has("level") ? o.get("level").getAsInt() : 4;
        if (level < 0 || level > 4) throw new IllegalArgumentException("level must be 0..4");
        List<Entry> list = new ArrayList<>();
        for (JsonElement el : o.getAsJsonArray("challengers")) {
            JsonObject c = el.getAsJsonObject();
            ChallengeDef.Stage st = ChallengeDef.stage(c, true); // decks + script, validated the same way
            if (st.decks().size() < 3) throw new IllegalArgumentException(ChallengeDef.str(c, "id", "?") + ": needs 3 deck slots");
            list.add(new Entry(ChallengeDef.str(c, "id", ""), ChallengeDef.str(c, "name", "Challenger"),
                    "f".equalsIgnoreCase(ChallengeDef.str(c, "sex", "m")), ChallengeDef.str(c, "species", ""), st.script(), st.decks(),
                    ChallengeDef.str(c, "cosmetic", "")));
        }
        if (list.isEmpty()) throw new IllegalArgumentException("no challengers");
        JsonObject r = o.has("rewards") ? o.getAsJsonObject("rewards") : new JsonObject();
        return new ChallengerLadder(format, level, Math.max(0, o.has("fee") ? o.get("fee").getAsLong() : 0),
                Math.max(0, r.has("money") ? r.get("money").getAsLong() : 0), r.has("points") ? r.get("points").getAsInt() : 0,
                ChallengeDef.strings(r, "sealed_sets"), ChallengeDef.strings(r, "cosmetics"), ChallengeDef.str(r, "advancement", ""),
                ChallengeDef.str(r, "ladder_advancement", ""), ChallengeDef.strings(r, "ladder_cosmetics"),
                o.has("week_offset") ? o.get("week_offset").getAsInt() : 0, List.copyOf(list));
    }
}
