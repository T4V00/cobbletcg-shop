package dev.tcgshop.partners;

import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 2.3.0 (partners phase 3): what kind of gift an item is. Tags are plain words ({@link #TAGS}) or "species:&lt;name&gt;"
 * (a card of that Pokémon). The classification is pure ({@link Facts} carries what the server read from the stack), so
 * the selftest can check it without items; {@link PartnerBond#facts} builds the facts from a real stack.
 */
public final class GiftTags {
    private GiftTags() {}

    public static final List<String> TAGS = List.of("card", "slab", "pack", "food", "sweets", "berries", "flowers", "fish", "gems",
            "pokeball", "fossil", "ancient", "tech", "book", "plush", "ghostly", "bug", "junk");
    public static final String SPECIES = "species:";

    /** Reactions, best first; {@link Bond#giftPoints} maps them to bond points. */
    public static final String LOVED = "loved", LIKED = "liked", NEUTRAL = "neutral", DISLIKED = "disliked";
    public static final List<String> REACTIONS = List.of(LOVED, LIKED, NEUTRAL, DISLIKED);

    /**
     * What the server knows about a gift: the item id ("ns:path"), whether it is food, a card (graded = a slab), a
     * booster pack, in the vanilla flower / fish tags, and the card's Pokémon species (null if none).
     */
    public record Facts(String id, boolean food, boolean card, boolean graded, boolean pack, boolean flower, boolean fish,
                        @Nullable String species) {}

    public static boolean valid(String tag) {
        if (tag == null) return false;
        // 2.3.0: hyphens are allowed (the species map spells "ho-oh", "porygon-z", "jangmo-o"...)
        if (tag.startsWith(SPECIES)) return tag.length() > SPECIES.length() && tag.substring(SPECIES.length()).matches("[a-z0-9_]+(-[a-z0-9_]+)*");
        return TAGS.contains(tag);
    }

    /** Every tag an item has. */
    public static Set<String> classify(Facts f) {
        Set<String> out = new LinkedHashSet<>();
        String id = f.id() == null ? "" : f.id().toLowerCase(Locale.ROOT);
        int c = id.indexOf(':');
        String ns = c < 0 ? "minecraft" : id.substring(0, c), path = c < 0 ? id : id.substring(c + 1);
        if (f.card()) {
            out.add("card");
            if (f.graded()) out.add("slab");
            if (f.species() != null && !f.species().isEmpty()) out.add(SPECIES + f.species().toLowerCase(Locale.ROOT));
        }
        if (f.pack()) out.add("pack");
        if (f.card() || f.pack()) return out; // a card's path is a card number: no word tags
        if (f.food()) out.add("food");
        if (path.endsWith("pie") || any(path, "cake", "cookie", "honey", "sweet", "candy", "chocolate", "sugar", "puff", "poffin", "macaron", "donut", "ice_cream"))
            out.add("sweets");
        if (path.contains("berry") || path.contains("berries")) out.add("berries");
        if (f.flower() || any(path, "flower", "tulip", "rose", "orchid", "daisy", "lily", "allium", "bluet", "dandelion", "poppy",
                "peony", "lilac", "blossom", "petal")) out.add("flowers");
        if (f.fish() || any(path, "fish", "salmon", "cod", "tropical")) out.add("fish");
        if (any(path, "diamond", "emerald", "amethyst", "gem", "quartz", "lapis", "star_piece", "ruby", "sapphire")) out.add("gems");
        if (ns.equals("cobblemon") && path.endsWith("_ball")) out.add("pokeball");
        if (path.contains("fossil")) out.add("fossil");
        if (path.contains("fossil") || any(path, "ancient", "relic", "echo_shard", "amber", "sherd")) out.add("ancient");
        if (any(path, "redstone", "repeater", "comparator", "observer", "piston", "circuit", "copper", "hopper", "dispenser",
                "lightning_rod", "machine", "computer", "magnet")) out.add("tech");
        if (path.contains("book")) out.add("book");
        if (any(path, "plush", "doll")) out.add("plush");
        if (any(path, "soul", "phantom", "ghast", "spirit", "spell_tag", "reaper", "dusk", "wither_rose")) out.add("ghostly");
        if (any(path, "spider_eye", "cobweb", "string", "silk", "silverfish", "insect")) out.add("bug");
        if (any(path, "rotten_flesh", "poisonous_potato", "spider_eye", "gravel", "dead_bush", "black_sludge", "spoiled")
                || path.equals("dirt") || path.equals("coarse_dirt") || path.equals("stick") || path.equals("bone") || path.equals("cobblestone"))
            out.add("junk");
        return out;
    }

    /** A partner's reaction to an item with these tags: loved, else liked, else disliked, else neutral. */
    public static String react(Partners.Gifts g, Set<String> tags) {
        if (g == null) g = Partners.Gifts.DEFAULT;
        if (hits(g.loved(), tags)) return LOVED;
        if (hits(g.liked(), tags)) return LIKED;
        if (hits(g.disliked(), tags)) return DISLIKED;
        return NEUTRAL;
    }

    private static boolean hits(List<String> wanted, Set<String> tags) {
        for (String t : wanted) if (tags.contains(t)) return true;
        return false;
    }

    private static boolean any(String s, String... parts) {
        for (String p : parts) if (s.contains(p)) return true;
        return false;
    }
}
