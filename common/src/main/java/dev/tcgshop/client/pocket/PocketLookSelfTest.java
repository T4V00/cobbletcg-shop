package dev.tcgshop.client.pocket;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.masterball.api.item.CardItem;
import dev.masterball.api.platform.Platform;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 2.2.0 (pocketlook): selftest "pocket_look". Throws IllegalStateException on a failure, returns a one-line summary.
 * <ul>
 *   <li>any side: the Pocket / official format of every set and its pack id (CardItem.isPocket = catalog pocket flag),
 *       every Pocket rarity maps to 1..4 symbols and official rarities to none, the format lang keys exist in en_us and
 *       es_es, and ProductKind (when present) routes "sve" / "mee" to ENERGY;</li>
 *   <li>client only (loaded reflectively, so a dedicated server never touches client classes): PocketLook matches the
 *       catalog, the generated Energy pack is 288 x 512 with the 8 emblems in their type colours and no hole inside the
 *       pack, the Energy / Pocket pack routing of the image pack, the Pocket wrapper's transparent sides, and a throwing
 *       PackDrawers drawer is caught and disabled.</li>
 * </ul>
 */
public final class PocketLookSelfTest {
    private PocketLookSelfTest() {}

    static final String[] LANG_KEYS = {"masterball.pocket.pocket", "masterball.pocket.official", "masterball.pocket.pill.pocket",
            "masterball.pocket.pill.official", "masterball.pocket.pack.pocket", "masterball.pocket.pack.official"};

    public static String run() {
        List<String> parts = new ArrayList<>();
        // formats
        int sets = 0, pocketSets = 0;
        for (CardCatalog.SetInfo s : CardCatalog.sets()) {
            sets++;
            if (s.pocket()) pocketSets++;
            net.minecraft.resources.ResourceLocation pack = CardInfo.sealedOf(s.id());
            if (pack != null && CardItem.isPocket(pack) != s.pocket())
                throw new IllegalStateException("pocket_look: format of " + s.id() + " is wrong (pocket=" + s.pocket() + ")");
            for (String leaf : s.cards().keySet()) {
                net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(CardInfo.NS, s.id() + "/cards/" + leaf);
                if (CardItem.isPocket(id) != s.pocket()) throw new IllegalStateException("pocket_look: card format wrong " + id);
                break; // one card per set is enough: the set decides
            }
        }
        if (pocketSets == 0) throw new IllegalStateException("pocket_look: no Pocket set in the catalog");
        parts.add("sets=" + sets + " pocket=" + pocketSets);
        // rarity symbols
        int pr = 0;
        for (Rarity r : Rarity.values()) {
            String sym = CardItem.pocketSymbols(r);
            int n = CardItem.pocketSymbolCount(r);
            if (r.isPocket()) {
                if (n < 1 || n > 4 || sym.codePointCount(0, sym.length()) != n)
                    throw new IllegalStateException("pocket_look: rarity " + r.key + " -> '" + sym + "' (" + n + ")");
                pr++;
            } else if (!sym.isEmpty() || n != 0) throw new IllegalStateException("pocket_look: official rarity " + r.key + " has symbols");
        }
        if (!"◆◆◆".equals(CardItem.pocketSymbols(Rarity.POCKET_DIAMOND_3)) || !"♛".equals(CardItem.pocketSymbols(Rarity.POCKET_CROWN)))
            throw new IllegalStateException("pocket_look: symbol mapping changed");
        parts.add("pocketRarities=" + pr);
        // lang
        for (String lang : new String[]{"en_us", "es_es"}) {
            JsonObject o = lang(lang);
            for (String k : LANG_KEYS)
                if (!o.has(k) || o.get(k).getAsString().isBlank()) throw new IllegalStateException("pocket_look: " + lang + " misses " + k);
        }
        parts.add("lang=" + LANG_KEYS.length + "x2");
        // ProductKind (misc, API 1.2.0): soft, by reflection, so this step compiles and runs either way
        try {
            Class<?> pk = Class.forName("dev.masterball.api.card.ProductKind");
            Object sve = pk.getMethod("of", String.class).invoke(null, "sve"), mee = pk.getMethod("of", String.class).invoke(null, "mee");
            if (!"ENERGY".equals(String.valueOf(sve)) || !"ENERGY".equals(String.valueOf(mee)))
                throw new IllegalStateException("pocket_look: ProductKind sve/mee = " + sve + "/" + mee + " (expected ENERGY)");
            parts.add("kinds=ENERGY");
        } catch (ClassNotFoundException e) {
            parts.add("kinds=absent");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("pocket_look: ProductKind.of failed " + e, e);
        }
        // client art
        if (Platform.INSTANCE.isClient()) {
            try {
                Object r = Class.forName("dev.tcgshop.client.pocket.PocketLookClientSelfTest").getMethod("run").invoke(null);
                parts.add("client: " + r);
            } catch (java.lang.reflect.InvocationTargetException e) {
                Throwable c = e.getCause();
                if (c instanceof IllegalStateException ise) throw ise;
                throw new IllegalStateException("pocket_look: client selftest error " + c, c);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("pocket_look: client selftest missing " + e, e);
            }
        } else parts.add("client: skipped (dedicated server)");
        return String.join(" | ", parts);
    }

    private static JsonObject lang(String lang) {
        String path = "assets/masterball/lang/" + lang + ".json";
        try (InputStream in = CardCatalog.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("pocket_look: " + path + " missing");
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("pocket_look: cannot read " + path, e);
        }
    }
}
