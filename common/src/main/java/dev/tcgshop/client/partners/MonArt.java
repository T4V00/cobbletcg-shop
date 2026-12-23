package dev.tcgshop.client.partners;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import dev.tcgshop.partners.Partners;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 2.4.0: official art of the partners' Pokemon, shown when they put one in front of the camera (partners/mon_art.json). */
public final class MonArt {
    private MonArt() {}

    private static @Nullable Map<String, List<Partners.Card>> data;

    /** The cards of a species for a partner (empty = none known). */
    static List<Partners.Card> cards(String partner, String species) {
        if (data == null) data = load();
        return data.getOrDefault(partner + "/" + species, List.of());
    }

    private static Map<String, List<Partners.Card>> load() {
        Map<String, List<Partners.Card>> out = new HashMap<>();
        try (InputStream in = MonArt.class.getClassLoader().getResourceAsStream("data/tcgshop/partners/mon_art.json")) {
            if (in == null) return out;
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> p : root.entrySet()) {
                for (Map.Entry<String, JsonElement> s : p.getValue().getAsJsonObject().entrySet()) {
                    List<Partners.Card> l = new ArrayList<>();
                    for (JsonElement e : s.getValue().getAsJsonArray()) {
                        JsonObject o = e.getAsJsonObject();
                        String key = o.get("key").getAsString();
                        JsonArray v = o.getAsJsonArray("video");
                        int slash = key.indexOf('/');
                        if (slash <= 0 || v.size() != 4) continue;
                        l.add(new Partners.Card(key, key.substring(0, slash), key.substring(slash + 1), "neutral",
                                new float[]{v.get(0).getAsFloat(), v.get(1).getAsFloat(), v.get(2).getAsFloat(), v.get(3).getAsFloat()},
                                new float[]{0.5f, 0.3f, 0.2f}, true, 4, ""));
                    }
                    out.put(p.getKey() + "/" + s.getKey(), l);
                }
            }
        } catch (Exception e) {
            TcgShop.LOGGER.warn("[partners] mon_art.json could not be read: {}", e.toString());
        }
        return out;
    }
}
