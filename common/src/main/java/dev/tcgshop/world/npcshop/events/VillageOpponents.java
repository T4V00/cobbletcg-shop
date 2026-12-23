package dev.tcgshop.world.npcshop.events;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.NpcIdentity;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

/**
 * 2.2.0: the duelists of a village event. Their decks come from the engine's NPC deck pools
 * (data/tcgshop/ptcg_decks/index.json + &lt;format&gt;/&lt;id&gt;.json, the same files DeckPools loads into the engine), read
 * here once from the jar without the engine: id, archetype name ("Mewtwo ex / Gardevoir") and tier. The TCG Gym decks
 * (gym_*) are left out (they belong to the gym leaders). Round 3 plays one of the strongest decks of the format.
 */
public final class VillageOpponents {
    private VillageOpponents() {}

    public record DeckRef(String id, String name, int tier) {}

    private static final String DIR = "/data/tcgshop/ptcg_decks/";
    @Nullable private static Map<String, List<DeckRef>> pool;

    /** Pool decks of a format usable by the events (empty when the files are missing). */
    public static synchronized List<DeckRef> pool(String format) {
        if (pool == null) pool = read();
        return pool.getOrDefault(format, List.of());
    }

    private static Map<String, List<DeckRef>> read() {
        Map<String, List<DeckRef>> out = new HashMap<>();
        JsonElement index = json(DIR + "index.json");
        if (index == null || !index.isJsonObject()) {
            TcgShop.LOGGER.warn("[village events] deck pool index missing: opponents will use the engine's own pick");
            return out;
        }
        for (Map.Entry<String, JsonElement> fe : index.getAsJsonObject().entrySet()) {
            if (!fe.getValue().isJsonArray()) continue;
            List<DeckRef> l = new ArrayList<>();
            for (JsonElement idE : fe.getValue().getAsJsonArray()) {
                String id = idE.getAsString();
                if (id.startsWith("gym_")) continue;
                JsonElement d = json(DIR + fe.getKey() + "/" + id + ".json");
                if (d == null || !d.isJsonObject()) continue;
                JsonObject o = d.getAsJsonObject();
                String name = o.has("name") ? o.get("name").getAsString() : id;
                int tier = o.has("tier") ? o.get("tier").getAsInt() : 2;
                l.add(new DeckRef(id, name, tier));
            }
            out.put(fe.getKey(), List.copyOf(l));
        }
        return out;
    }

    @Nullable
    private static JsonElement json(String res) {
        try (InputStream in = VillageOpponents.class.getResourceAsStream(res)) {
            if (in == null) return null;
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (Exception ex) {
            return null;
        }
    }

    /**
     * The three opponents of an event (deterministic in the seed): rounds 1-2 any deck of the format, round 3 a deck of
     * the best tier available, all distinct; names from the NPC name pool. levels = AI level of rounds 1..3.
     */
    public static List<VillageEvent.Opponent> pick(String format, long seed, int[] levels) {
        List<DeckRef> all = new ArrayList<>(pool(format));
        RandomSource r = RandomSource.create(seed ^ 0x7E57C0DEL);
        List<VillageEvent.Opponent> out = new ArrayList<>(VillageEvent.ROUNDS);
        Set<String> names = new HashSet<>();
        int bestTier = Integer.MAX_VALUE;
        for (DeckRef d : all) bestTier = Math.min(bestTier, d.tier());
        DeckRef finalDeck = null;
        if (!all.isEmpty()) {
            List<DeckRef> top = new ArrayList<>();
            for (DeckRef d : all) if (d.tier() == bestTier) top.add(d);
            finalDeck = top.get(r.nextInt(top.size()));
            all.remove(finalDeck);
        }
        for (int round = 1; round <= VillageEvent.ROUNDS; round++) {
            DeckRef d = round == VillageEvent.ROUNDS ? finalDeck : all.isEmpty() ? null : all.remove(r.nextInt(all.size()));
            String name = NpcIdentity.randomName(r);
            for (int i = 0; i < 8 && !names.add(name); i++) name = NpcIdentity.randomName(r);
            int level = levels[Math.max(0, Math.min(levels.length - 1, round - 1))];
            out.add(new VillageEvent.Opponent(name, d == null ? "" : d.id(), d == null ? "" : d.name(), level));
        }
        return out;
    }
}
