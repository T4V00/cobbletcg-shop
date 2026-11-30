package dev.tcgshop.client.binder;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Catalog of all cobbletcg cards grouped by set, in number order (client). */
public final class Catalog {
    /** Chronological order of the sets (from 1999 to 2026). */
    private static final String[] SET_ORDER = {
            "baseset", "trocket", "gchallange", "rskies", "hfates", "teamup", "ubounds", "uminds", "vvoltage", "bstyles",
            "creign", "eskies", "celebr25", "fstrike", "bstars", "aradiance", "lorigin", "silvertempest", "czenith",
            "sviolet", "paldeanevolved", "oflames", "mew151", "prift", "pfates", "tforces", "tmasquerade", "sfable",
            "scrown", "ssparks", "prismaticevolutions", "jtogether", "drivals", "bbolt", "wflare", "mevolution",
            "pflames", "ascended", "porder", "crising", "pblack"
    };

    public record Card(ResourceLocation id, String key, ItemStack stack, Rarity rarity, int number, ResourceLocation texture, String set) {
        public Component name() { return stack.getHoverName(); }
    }

    public record CardSet(String id, Component name, List<Card> cards, ResourceLocation packTexture, ItemStack packStack) {}

    private static List<CardSet> sets;
    private static Map<String, Card> byKey;
    /** 1.4.0 (O, A1-06): bumped on every rebuild (caches that hold Card instances or depend on the card list key on it). */
    private static int version;

    private Catalog() {}

    /**
     * 1.4.0 (O, A1-06): built once, lazily, and again only after a client resource reload. It used to be rebuilt in every
     * init() of the binders and the phone (open and every resize): a walk of the whole item registry creating 11,767
     * stacks each time. Nothing in it changes within a session: the item registry is fixed, rarities come from the API's
     * bundled RarityData and textures are plain id paths; names are resolved live through getHoverName / translatable.
     */
    public static void initClient() {
        dev.masterball.api.platform.ClientPlatform.INSTANCE.clientReloadListener(
                ResourceLocation.fromNamespaceAndPath(dev.tcgshop.TcgShop.MOD_ID, "binder_catalog"), manager -> invalidate());
    }

    /** Drops the catalog: the next access builds it again (resource reload). */
    public static void invalidate() {
        sets = null;
        byKey = null;
        LOWER.clear();
    }

    /** Changes whenever the catalog was rebuilt (its Card instances are new). */
    public static int version() {
        if (sets == null) rebuild();
        return version;
    }

    public static void rebuild() {
        Map<String, List<Card>> grouped = new HashMap<>();
        Map<String, Card> keys = new HashMap<>();
        Map<String, ResourceLocation> sealedOf = new HashMap<>();
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            if (!CardInfo.NS.equals(id.getNamespace())) continue;
            Item item = BuiltInRegistries.ITEM.get(id);
            if (CardInfo.isCard(id)) {
                ItemStack st = new ItemStack(item);
                Card c = new Card(id, id.toString(), st, Rarity.of(st), CardInfo.cardNumber(id), CardInfo.texture(id), CardInfo.setId(id));
                grouped.computeIfAbsent(c.set, k -> new ArrayList<>()).add(c);
                keys.put(c.key, c);
            } else if (id.getPath().contains("/sealed_")) {
                sealedOf.put(CardInfo.setId(id), id);
            }
        }
        Map<String, CardSet> ordered = new LinkedHashMap<>();
        List<String> order = new ArrayList<>(List.of(SET_ORDER));
        for (String s : grouped.keySet()) if (!order.contains(s)) order.add(s);
        for (String s : order) {
            List<Card> cs = grouped.get(s);
            if (cs == null) continue;
            cs.sort(Comparator.comparingInt(Card::number).thenComparing(Card::key));
            ResourceLocation sealed = sealedOf.get(s);
            Item sealedItem = sealed == null ? null : BuiltInRegistries.ITEM.get(sealed);
            ordered.put(s, new CardSet(s, Component.translatable("masterball.set." + s), cs,
                    sealed == null ? ResourceLocation.fromNamespaceAndPath("minecraft", "missingno") : CardInfo.packTexture(sealed),
                    sealedItem == null ? ItemStack.EMPTY : new ItemStack(sealedItem)));
        }
        sets = new ArrayList<>(ordered.values());
        byKey = keys;
        version++;
        LOWER.clear();
    }

    // 1.4.0 (O, A1-07): lowercase card names for the searches (General Binder, Personal Binder drawer, phone Prices),
    // resolved once per card and language instead of once per card per keystroke / frame
    private static final Map<Card, String> LOWER = new IdentityHashMap<>();
    private static int lowerGen = Integer.MIN_VALUE;

    /**
     * Drops the cached lowercase names if the language, the fonts or the resources changed (RenderCaches.gen). Call it
     * once before a loop of {@link #lowerName} calls (render thread).
     */
    public static void syncNames() {
        int g = dev.tcgshop.client.render.RenderCaches.gen();
        if (g != lowerGen) {
            LOWER.clear();
            lowerGen = g;
        }
    }

    /**
     * The card's name as the searches compare it: {@code name().getString().toLowerCase(Locale.ROOT)}. Cached for catalog
     * cards (valid since the last {@link #syncNames}); any other Card (special cards built per layout) is resolved on the
     * spot. Render thread.
     */
    public static String lowerName(Card c) {
        String s = LOWER.get(c);
        if (s != null) return s;
        s = c.name().getString().toLowerCase(Locale.ROOT);
        if (byKey != null && byKey.get(c.key()) == c) LOWER.put(c, s);
        return s;
    }

    public static List<CardSet> sets() {
        if (sets == null) rebuild();
        return sets;
    }

    public static Card card(String key) {
        if (byKey == null) rebuild();
        return byKey.get(key);
    }

    public static int totalCards() {
        int n = 0;
        for (CardSet s : sets()) n += s.cards.size();
        return n;
    }
}
