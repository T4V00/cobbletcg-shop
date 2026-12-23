package dev.tcgshop.ptcg.pocket;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import dev.tcgshop.ptcg.PtcgCards;
import dev.tcgshop.ptcg.PtcgEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 2.1.0 selftest "pocket_cards" (GENERATOR part of the Pocket format): the generated Java card map
 * data/tcgshop/tcgshop_ptcg/pocket.json covers every registered A1 / A1a / P-A item and nothing else, every name has the
 * engine naming of the generated sets, the canonical print comes first (PtcgCards.itemId resolves to it), the loaded
 * map agrees with the file, and (asynchronously, when the engine is loaded) every mapped name is a registered Pocket card
 * of A1 / A1a / P-A with Pocket stats (Weakness +20, no Resistance, no Energy cards), every engine Pocket card has an item,
 * and the stub count. Returns "ok ..." or "FAIL ..."; the engine part is logged as "[selftest] pocket_cards engine: ...".
 */
public final class PocketCardsSelfTest {
    private PocketCardsSelfTest() {}

    private static final Gson GSON = new Gson();
    private static final String MAP = "/data/tcgshop/tcgshop_ptcg/pocket.json";
    /** Engine fullName of a generated Pocket card: "<name> <A1|A1a|P-A>" with an optional " <number>" on a clash. */
    private static final Pattern NAME = Pattern.compile("^.+ (A1|A1a|P-A)( \\d+)?$");
    private static final Pattern ITEM = Pattern.compile("^masterball:(tcgp_a1|tcgp_a1a|tcgp_pa)/cards/\\d{3}$");

    public static String run(ServerLevel world, BlockPos base) {
        List<String> bad = new ArrayList<>();
        JsonObject map;
        try (InputStream in = PocketCardsSelfTest.class.getResourceAsStream(MAP)) {
            if (in == null) return "FAIL missing " + MAP;
            map = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return "FAIL " + MAP + ": " + e;
        }
        // file: only playable sets, engine names, canonical print first
        Map<String, String> firstItem = new HashMap<>();
        Set<String> names = new LinkedHashSet<>();
        for (Map.Entry<String, JsonElement> e : map.entrySet()) {
            String item = e.getKey(), f = e.getValue().getAsString();
            if (!ITEM.matcher(item).matches() || !PocketRules.isPlayableItem(item)) { bad.add("bad item id " + item); break; }
            if (!NAME.matcher(f).matches()) { bad.add("bad engine name " + f); break; }
            firstItem.putIfAbsent(f, item);
            names.add(f);
        }
        for (Map.Entry<String, String> e : firstItem.entrySet()) {
            String f = e.getKey();
            String set = f.contains(" P-A") ? "tcgp_pa" : f.contains(" A1a") ? "tcgp_a1a" : "tcgp_a1";
            if (!e.getValue().startsWith("masterball:" + set + "/")) { bad.add("canonical print of " + f + " is " + e.getValue()); break; }
        }
        // registry: every playable Pocket item is mapped (file + loaded map), no collectible-only Pocket item is
        int playable = 0, mappedLoaded = 0;
        for (var id : BuiltInRegistries.ITEM.keySet()) {
            String s = id.toString();
            if (!PocketRules.isPocketItem(s) || !s.contains("/cards/")) continue;
            String loaded = PtcgCards.engineName(s);
            if (!PocketRules.isPlayableItem(s)) {
                if (map.has(s) || loaded != null) { bad.add("collectible-only item mapped " + s); break; }
                continue;
            }
            playable++;
            if (!map.has(s)) { bad.add("unmapped " + s); break; }
            if (loaded != null) {
                mappedLoaded++;
                if (!loaded.equals(map.get(s).getAsString())) { bad.add("loaded map differs for " + s); break; }
            }
        }
        if (playable == 0) bad.add("no A1 / A1a / P-A items registered (masterball-api missing?)");
        if (mappedLoaded > 0 && mappedLoaded != playable) bad.add("loaded map has " + mappedLoaded + " of " + playable);
        for (String f : names) {
            String item = PtcgCards.itemId(f);
            if (mappedLoaded > 0 && (item == null || !item.equals(firstItem.get(f)))) { bad.add("itemId(" + f + ") = " + item + ", expected " + firstItem.get(f)); break; }
        }
        if (PtcgEngine.ready()) engineAsync(names);
        String sum = map.size() + " prints, " + names.size() + " cards, " + playable + " playable items, loaded " + mappedLoaded;
        return bad.isEmpty() ? "ok card map (" + sum + ")" : "FAIL " + bad + " (" + sum + ")";
    }

    /** Engine side (engine thread, logged): mapped names are registered Pocket cards with Pocket stats; stub count. */
    private static void engineAsync(Set<String> names) {
        PtcgEngine.call(api -> {
            List<String> out = new ArrayList<>();
            JsonArray all = JsonParser.parseString(PtcgEngine.str(api, "cardsJson")).getAsJsonArray();
            Map<String, JsonObject> pocket = new HashMap<>();
            for (JsonElement e : all) {
                JsonObject o = e.getAsJsonObject();
                if (o.has("pk")) pocket.put(o.get("f").getAsString(), o);
            }
            int stubs = 0;
            for (JsonObject o : pocket.values()) {
                String s = o.get("s").getAsString();
                if (!s.equals("A1") && !s.equals("A1a") && !s.equals("P-A")) { out.add("Pocket card of set " + s); break; }
                if (o.get("st").getAsInt() == 3) { out.add("Energy card in a Pocket set: " + o.get("f").getAsString()); break; }
                if (o.has("stub")) stubs++;
            }
            for (String f : names) if (!pocket.containsKey(f)) { out.add("mapped name not a Pocket card in the engine: " + f); break; }
            for (String f : pocket.keySet()) if (!names.contains(f)) { out.add("engine Pocket card without an item: " + f); break; }
            JsonObject details = JsonParser.parseString(PtcgEngine.str(api, "detailsJson", GSON.toJson(new ArrayList<>(pocket.keySet())))).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : details.entrySet()) {
                JsonObject d = e.getValue().getAsJsonObject();
                if (!d.has("weak")) continue;
                boolean weakOk = true;
                for (JsonElement w : d.getAsJsonArray("weak")) if (w.getAsJsonObject().get("v").getAsInt() != 20) weakOk = false;
                if (!weakOk) { out.add("Weakness not +20: " + e.getKey()); break; }
                if (d.getAsJsonArray("res").size() > 0) { out.add("has Resistance: " + e.getKey()); break; }
                if (d.get("hp").getAsInt() <= 0) { out.add("hp: " + e.getKey()); break; }
            }
            String sum = pocket.size() + " Pocket cards, " + (pocket.size() - stubs) + " finished, " + stubs + " stubs";
            return out.isEmpty() ? "ok " + sum : "FAIL " + out + " (" + sum + ")";
        }).whenComplete((r, ex) -> TcgShop.LOGGER.info("[selftest] pocket_cards engine: {}", ex != null ? "FAIL " + ex : r));
    }
}
