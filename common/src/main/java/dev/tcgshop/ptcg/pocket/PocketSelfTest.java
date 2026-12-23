package dev.tcgshop.ptcg.pocket;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import dev.tcgshop.TcgShop;
import dev.tcgshop.duel.League;
import dev.tcgshop.events.EventSchema;
import dev.tcgshop.ptcg.DeckPools;
import dev.tcgshop.ptcg.PtcgCards;
import dev.tcgshop.ptcg.PtcgDuels;
import dev.tcgshop.ptcg.PtcgEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 2.1.0 selftest "pocket_format" (UI part of the Pocket format): rules constants and format keys, item id helpers, zone
 * cleaning, the League Pocket deck + Energy Zone round trip, which matches may play Pocket and that they are never
 * ranked, deck sizes per format, the Java card map (only A1 / A1a / P-A mapped to the engine), the UI lang keys in both
 * languages, and (asynchronously, when the engine is loaded) a 20-card Pocket house deck, suggestZone and validateDeck.
 * Returns "ok ..." or "FAIL ..."; the engine part is logged as "[selftest] pocket_format engine: ...".
 */
public final class PocketSelfTest {
    private PocketSelfTest() {}

    private static final Gson GSON = new Gson();

    /** Lang keys the UI uses (both languages must have them). */
    static final List<String> LANG = List.of("tcgshop.ptcg.format.pocket", "tcgshop.league.db.format.hint.pocket",
            "tcgshop.ptcg.pocket.mismatch", "tcgshop.ptcg.pocket.standard_instead",
            "tcgshop.league.db.pocket.zone", "tcgshop.league.db.pocket.zone_hint", "tcgshop.league.db.pocket.zone_auto",
            "tcgshop.league.db.pocket.zone_mismatch", "tcgshop.league.db.pocket.stub", "tcgshop.league.db.pocket.stub_in_deck",
            "tcgshop.league.db.pocket.no_energy_cards",
            "tcgshop.ptcg.ui.pocket.zone", "tcgshop.ptcg.ui.pocket.next", "tcgshop.ptcg.ui.pocket.none", "tcgshop.ptcg.ui.pocket.zone_types",
            "tcgshop.ptcg.ui.pocket.zone_cur", "tcgshop.ptcg.ui.pocket.zone_next", "tcgshop.ptcg.ui.pocket.zone_hint", "tcgshop.ptcg.ui.pocket.zone_wait",
            "tcgshop.ptcg.ui.pocket.drop_zone", "tcgshop.ptcg.ui.pocket.pick_zone_target", "tcgshop.ptcg.ui.pocket.suggest_zone",
            "tcgshop.ptcg.ui.pocket.points_hint", "tcgshop.ptcg.ui.pocket.points_taken", "tcgshop.ptcg.ui.pocket.log_points",
            "tcgshop.ptcg.ui.pocket.result_points_you", "tcgshop.ptcg.ui.pocket.result_points_opp", "tcgshop.ptcg.ui.pocket.hand_of",
            "tcgshop.ptcg.ui.pocket.turn_of");

    public static String run(ServerLevel world, BlockPos base) {
        List<String> bad = new ArrayList<>();
        // constants and format keys
        if (PocketRules.DECK_SIZE != 20 || PocketRules.MAX_COPIES != 2 || PocketRules.BENCH != 3 || PocketRules.POINTS != 3
                || PocketRules.HAND_MAX != 10 || PocketRules.ZONE_MIN != 1 || PocketRules.ZONE_MAX != 3) bad.add("constants");
        if (!PocketRules.ZONE_TYPES.equals(List.of("grass", "fire", "water", "lightning", "psychic", "fighting", "darkness", "metal"))) bad.add("ZONE_TYPES");
        if (!PocketRules.PLAYABLE_SETS.equals(Set.of("tcgp_a1", "tcgp_a1a", "tcgp_pa"))) bad.add("PLAYABLE_SETS");
        String[] f = League.FORMATS;
        if (f.length != 6 || !f[0].equals("standard") || !f[5].equals(PocketRules.FORMAT) || !League.format("pocket").equals("pocket")) bad.add("League.FORMATS");
        if (!PocketRules.isPocket("pocket") || PocketRules.isPocket("standard") || PocketRules.isPocket(null)) bad.add("isPocket");
        // item ids
        if (!PocketRules.isPocketItem("masterball:tcgp_a1/cards/001") || !PocketRules.isPocketItem("masterball:tcgp_b1/cards/001")
                || PocketRules.isPocketItem("masterball:paldeanevolved/cards/pal269")) bad.add("isPocketItem");
        if (!PocketRules.isPlayableItem("masterball:tcgp_a1/cards/001") || !PocketRules.isPlayableItem("masterball:tcgp_a1a/cards/010")
                || !PocketRules.isPlayableItem("masterball:tcgp_pa/cards/005") || PocketRules.isPlayableItem("masterball:tcgp_a2/cards/001")
                || PocketRules.isPlayableItem("masterball:tcgp_a1b/cards/001")) bad.add("isPlayableItem");
        if (!PocketRules.cleanZone(java.util.Arrays.asList("Fire", "fire", "nope", null, "water", "grass", "metal")).equals(List.of("fire", "water", "grass")))
            bad.add("cleanZone");
        // League: Pocket deck + zone (round trip inside League.selfTest)
        String lg = League.selfTest();
        if (!lg.startsWith("ok") || !lg.contains("pocket")) bad.add("league " + lg);
        // which matches may play Pocket, and never ranked
        if (!PtcgDuels.pocketAllowed(PtcgDuels.Mode.CASUAL_AI, false) || !PtcgDuels.pocketAllowed(PtcgDuels.Mode.TABLE_PVP, false)) bad.add("pocketAllowed casual/table");
        for (PtcgDuels.Mode m : new PtcgDuels.Mode[]{PtcgDuels.Mode.RANKED_AI, PtcgDuels.Mode.QUEUE_PVP, PtcgDuels.Mode.CHALLENGE})
            if (PtcgDuels.pocketAllowed(m, false)) bad.add("pocketAllowed " + m);
        if (PtcgDuels.pocketAllowed(PtcgDuels.Mode.CASUAL_AI, true) || PtcgDuels.pocketAllowed(PtcgDuels.Mode.TABLE_PVP, true)) bad.add("pocketAllowed hooked");
        for (PtcgDuels.Mode m : PtcgDuels.Mode.values()) if (PtcgDuels.rankedMatch(m, "pocket")) bad.add("ranked pocket " + m);
        if (!PtcgDuels.rankedMatch(PtcgDuels.Mode.RANKED_AI, "standard") || !PtcgDuels.rankedMatch(PtcgDuels.Mode.TABLE_PVP, null)
                || PtcgDuels.rankedMatch(PtcgDuels.Mode.CHALLENGE, "standard")) bad.add("ranked paper changed");
        // deck sizes per format
        if (DeckPools.deckSize("pocket") != 20 || DeckPools.deckSize("standard") != 60 || DeckPools.deckSize(null) != 60) bad.add("deckSize");
        // Java card map: only the playable Pocket sets reach the engine; paper house pool has no Pocket card
        int mapped = 0, pocketItems = 0;
        for (var id : BuiltInRegistries.ITEM.keySet()) {
            String s = id.toString();
            if (!PocketRules.isPocketItem(s)) continue;
            pocketItems++;
            if (PtcgCards.engineName(s) == null) continue;
            mapped++;
            if (!PocketRules.isPlayableItem(s)) { bad.add("collectible-only Pocket item mapped: " + s); break; }
        }
        JsonObject pocketPool = JsonParser.parseString(PtcgDuels.pocketHousePool()).getAsJsonObject();
        for (var e : pocketPool.entrySet()) if (!e.getKey().equals("__house") && e.getValue().getAsInt() != PocketRules.MAX_COPIES) { bad.add("pocket pool copies " + e.getKey()); break; }
        // lang keys in both languages
        Set<String> en = EventSchema.langKeys("en_us"), es = EventSchema.langKeys("es_es");
        for (String k : LANG) {
            if (!en.contains(k)) bad.add("en_us " + k);
            if (!es.contains(k)) bad.add("es_es " + k);
        }
        int poolCards = pocketPool.size() - 1;
        if (PtcgEngine.ready()) engineAsync();
        String sum = "Pocket items " + pocketItems + ", mapped " + mapped + ", house pool " + poolCards;
        return bad.isEmpty() ? "ok rules, formats, League deck + zone, match gates, card map (" + sum + "), lang" : "FAIL " + bad + " (" + sum + ")";
    }

    /** Engine side (engine thread, logged): a Pocket house deck of 20 Pocket cards, its suggested zone, validation codes. */
    private static void engineAsync() {
        String pool = PtcgDuels.pocketHousePool();
        PtcgEngine.call(api -> {
            List<String> out = new ArrayList<>();
            DeckPools.ensure(api);
            if (JsonParser.parseString(pool).getAsJsonObject().size() <= 1) return "skipped: no Pocket cards mapped yet";
            List<String> deck = GSON.fromJson(PtcgEngine.str(api, "buildDeck", pool, 7, 0.25, null, PocketRules.FORMAT), new TypeToken<List<String>>() {}.getType());
            if (deck.size() != PocketRules.DECK_SIZE) out.add("house deck size " + deck.size());
            JsonObject details = JsonParser.parseString(PtcgEngine.str(api, "detailsJson", GSON.toJson(deck))).getAsJsonObject();
            for (var e : details.entrySet())
                if (!e.getValue().isJsonObject() || !e.getValue().getAsJsonObject().has("pk")) { out.add("non-Pocket card in house deck " + e.getKey()); break; }
            List<String> zone = PocketRules.cleanZone(GSON.fromJson(PtcgEngine.str(api, "suggestZone", GSON.toJson(deck)), new TypeToken<List<String>>() {}.getType()));
            if (zone.isEmpty()) out.add("suggestZone empty");
            JsonObject withZone = new JsonObject();
            withZone.add("cards", GSON.toJsonTree(deck));
            withZone.add("zone", GSON.toJsonTree(zone));
            String v = PtcgEngine.str(api, "validateDeck", withZone.toString(), PocketRules.FORMAT);
            if (!v.isEmpty()) out.add("house deck not legal: " + v);
            if (!PtcgEngine.str(api, "validateDeck", GSON.toJson(deck), "standard").startsWith("DECK_SIZE")) out.add("20-card deck legal in standard?");
            JsonObject noZone = new JsonObject();
            noZone.add("cards", GSON.toJsonTree(deck));
            noZone.add("zone", new JsonArray());
            if (!PtcgEngine.str(api, "validateDeck", noZone.toString(), PocketRules.FORMAT).startsWith("ZONE_EMPTY")) out.add("empty zone not refused");
            String pick = PtcgEngine.str(api, "pickDeck", PocketRules.FORMAT, 3, 11);
            if (!pick.isEmpty()) {
                JsonObject o = JsonParser.parseString(pick).getAsJsonObject();
                if (o.getAsJsonArray("deck").size() != PocketRules.DECK_SIZE) out.add("pool deck size");
            }
            return out.isEmpty() ? "ok house deck " + deck.size() + " cards, zone " + zone + (pick.isEmpty() ? ", no Pocket pool decks yet" : ", pool pick ok") : "FAIL " + out;
        }).whenComplete((r, ex) -> TcgShop.LOGGER.info("[selftest] pocket_format engine: {}", ex != null ? "FAIL " + ex : r));
    }
}
