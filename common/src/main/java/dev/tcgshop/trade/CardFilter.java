package dev.tcgshop.trade;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * 1.2: the filters of every card picker in the trade screens (Wandering Collector, player trades). Pure: the screens turn
 * each card into {@link Facts} (client side) and this decides what is shown and in which order, so the logic is testable
 * on the server (CardFilterSelfTest).
 * <ul>
 *   <li>search: every word must appear in the card's name, set, rarity or print variant (case and accents ignored);</li>
 *   <li>set, rarity family, exact rarity (one of the 42), kind (Pokémon / Trainer / Energy), print variant: one value or any;</li>
 *   <li>price range: min / max (-1 = open);</li>
 *   <li>owned / missing (the player's collection, Group A's badge), duplicates only (2+ copies owned);</li>
 *   <li>graded / ungraded and a grade range (10..100 = 1.0..10; a narrowed range implies graded);</li>
 *   <li>sort: default (as given), price high-low / low-high, rarity, name, set, newest (set year, then number).</li>
 * </ul>
 * The state is saved per screen as a short string ({@link #encode} / {@link #decode}).
 */
public final class CardFilter {
    public static final int OWN_ANY = 0, OWN_OWNED = 1, OWN_MISSING = 2;
    public static final int GRADED_ANY = 0, GRADED_ONLY = 1, GRADED_RAW = 2;
    public static final int KIND_ANY = 0, KIND_POKEMON = 1, KIND_TRAINER = 2, KIND_ENERGY = 3;
    public static final int SORT_DEFAULT = 0, SORT_PRICE_DESC = 1, SORT_PRICE_ASC = 2, SORT_RARITY = 3, SORT_NAME = 4, SORT_SET = 5, SORT_NEWEST = 6;
    public static final String[] SORT_KEYS = {"default", "price_desc", "price_asc", "rarity", "name", "set", "newest"};
    public static final String[] KIND_KEYS = {"any", "pokemon", "trainer", "energy"};
    public static final int GRADE_LO = 10, GRADE_HI = 100;

    /**
     * What a filter needs to know about one card. search = extra searchable text (set name, rarity, variant: already
     * translated by the client); grade 0 = ungraded; owned = copies the player owns; order = position in the source list;
     * rarity = the exact rarity key ("" = unknown).
     */
    public record Facts(String name, String search, String setId, String setName, int rarityRank, String family, int kind, long price,
                        int owned, int grade, String variant, int year, int number, int order, String rarity) {
        /** Without the exact rarity (non-card entries, older callers). */
        public Facts(String name, String search, String setId, String setName, int rarityRank, String family, int kind, long price,
                     int owned, int grade, String variant, int year, int number, int order) {
            this(name, search, setId, setName, rarityRank, family, kind, price, owned, grade, variant, year, number, order, "");
        }
    }

    public String query = "";
    public String set = "";
    public String family = "";
    /** 1.2: one exact rarity key (e.g. illustration_rare vs special_illustration_rare), "" = any. */
    public String rarity = "";
    public int kind = KIND_ANY;
    public long priceMin = -1, priceMax = -1;
    public int owned = OWN_ANY;
    public boolean dupes;
    public int graded = GRADED_ANY;
    public int gradeMin = GRADE_LO, gradeMax = GRADE_HI;
    public String variant = "";
    public int sort = SORT_DEFAULT;

    public CardFilter copy() {
        return decode(encode());
    }

    public void reset() {
        int s = sort;
        CardFilter d = new CardFilter();
        apply(d);
        sort = s; // the sort is not a filter: "reset" keeps it
    }

    private void apply(CardFilter o) {
        query = o.query; set = o.set; family = o.family; rarity = o.rarity; kind = o.kind; priceMin = o.priceMin; priceMax = o.priceMax; owned = o.owned;
        dupes = o.dupes; graded = o.graded; gradeMin = o.gradeMin; gradeMax = o.gradeMax; variant = o.variant; sort = o.sort;
    }

    /** True when the grade range was narrowed (then only graded cards pass). */
    public boolean gradeRangeSet() {
        return gradeMin > GRADE_LO || gradeMax < GRADE_HI;
    }

    /** Filters in use (the search and the sort not counted): for the "Filters (n)" button. */
    public int activeCount() {
        int n = 0;
        if (!set.isEmpty()) n++;
        if (!family.isEmpty()) n++;
        if (!rarity.isEmpty()) n++;
        if (kind != KIND_ANY) n++;
        if (priceMin >= 0 || priceMax >= 0) n++;
        if (owned != OWN_ANY) n++;
        if (dupes) n++;
        if (graded != GRADED_ANY) n++;
        if (gradeRangeSet()) n++;
        if (!variant.isEmpty()) n++;
        return n;
    }

    public boolean matches(Facts f) {
        if (!query.isBlank()) {
            String hay = norm(f.name() + " " + f.search() + " " + f.setName() + " " + f.setId());
            for (String w : norm(query).split("\\s+")) if (!w.isEmpty() && !hay.contains(w)) return false;
        }
        if (!set.isEmpty() && !set.equals(f.setId())) return false;
        if (!family.isEmpty() && !family.equals(f.family())) return false;
        if (!rarity.isEmpty() && !rarity.equals(f.rarity())) return false;
        if (kind != KIND_ANY && kind != f.kind()) return false;
        if (priceMin >= 0 && f.price() < priceMin) return false;
        if (priceMax >= 0 && f.price() > priceMax) return false;
        if (owned == OWN_OWNED && f.owned() <= 0) return false;
        if (owned == OWN_MISSING && f.owned() > 0) return false;
        if (dupes && f.owned() < 2) return false;
        boolean isGraded = f.grade() > 0;
        if (graded == GRADED_ONLY && !isGraded) return false;
        if (graded == GRADED_RAW && isGraded) return false;
        if (gradeRangeSet() && (!isGraded || f.grade() < gradeMin || f.grade() > gradeMax)) return false;
        if (!variant.isEmpty() && !variant.equals(f.variant())) return false;
        return true;
    }

    /** Order of the shown cards (ties keep the source order). */
    public Comparator<Facts> comparator() {
        Comparator<Facts> byOrder = Comparator.comparingInt(Facts::order);
        Comparator<Facts> byName = Comparator.comparing((Facts f) -> norm(f.name()));
        return switch (sort) {
            case SORT_PRICE_DESC -> Comparator.comparingLong(Facts::price).reversed().thenComparing(byOrder);
            case SORT_PRICE_ASC -> Comparator.comparingLong(Facts::price).thenComparing(byOrder);
            case SORT_RARITY -> Comparator.comparingInt(Facts::rarityRank).reversed().thenComparing(Comparator.comparingLong(Facts::price).reversed()).thenComparing(byOrder);
            case SORT_NAME -> byName.thenComparing(byOrder);
            case SORT_SET -> Comparator.comparing((Facts f) -> norm(f.setName())).thenComparingInt(Facts::number).thenComparing(byOrder);
            case SORT_NEWEST -> Comparator.comparingInt(Facts::year).reversed().thenComparing((Facts f) -> f.setId())
                    .thenComparing(Comparator.comparingInt(Facts::number).reversed()).thenComparing(byOrder);
            default -> byOrder;
        };
    }

    /** Filters and sorts a list (facts = how to see each element). */
    public <T> List<T> apply(List<T> items, Function<T, Facts> facts) {
        List<Facts> fs = new ArrayList<>();
        List<T> out = new ArrayList<>();
        java.util.Map<Facts, T> back = new java.util.IdentityHashMap<>();
        for (T t : items) {
            Facts f = facts.apply(t);
            if (f == null || !matches(f)) continue;
            fs.add(f);
            back.put(f, t);
        }
        fs.sort(comparator());
        for (Facts f : fs) out.add(back.get(f));
        return out;
    }

    // ------------------------------------------------------------------ helpers

    /** Lower case without accents (so "pokemon" finds "Pokémon"). */
    public static String norm(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.toLowerCase(Locale.ROOT).trim();
    }

    private static final String[] TRAINER_WORDS = {"ball", "rod", "candy", "potion", "switch", "orders", "research", "belt", "band", "catcher", "cape",
            "helmet", "stretcher", "gear", "vessel", "communication", "retrieval", "scope", "lure", "charm", "tower", "gym", "stadium", "town", "city",
            "lab", "laboratory", "professor", "trainer", "computer search", "energy removal", "energy search", "pokegear", "pokedex", "pokenav",
            "devolution spray", "defender", "plus power", "pluspower", "full heal", "revive", "hammer", "glasses", "headband", "fossil",
            "technical machine", "ambition", "determination", "lesson", "hospitality", "guidance", "favor", "kindness", "resolve", "scheme", "plan",
            "conviction", "strategy", "training", "assistance", "letter", "secret", "excavation", "drill", "board", "capsule", "cushion",
            "nurse", "cyclist", "hiker", "ranger", "grunt", "judge", "pal pad", "picnic basket", "vitality band", "super rod", "arven", "penny", "nemona"};
    private static final String[] POKEMON_TAGS = {"ex", "gx", "v", "vmax", "vstar", "lv.x", "prime", "legend", "break", "star", "δ", "tag team"};

    /**
     * Pokémon / Trainer / Energy from the card's name, for cards the client has no game data for (the League sync gives
     * the real one): names ending in "Energy" are Energy; Pokémon suffixes (ex, GX, V, VMAX...) are Pokémon; Trainer
     * keywords ("... Ball", "Professor's Research", "Boss's Orders", "... Stadium"...) are Trainers; the rest Pokémon.
     * A heuristic: possessive Pokémon ("Misty's Psyduck") stay Pokémon because their second word is a species.
     */
    public static int kindOf(String name) {
        String n = norm(name);
        if (n.isEmpty()) return KIND_POKEMON;
        // a set code / number suffix some names carry ("Fire Energy SVE")
        if (n.equals("energy") || n.matches(".* energy( [a-z0-9]{2,5})?")) return KIND_ENERGY;
        String padded = " " + n.replace("’", "'") + " ";
        for (String t : POKEMON_TAGS) if (padded.contains(" " + t + " ")) return KIND_POKEMON;
        for (String w : TRAINER_WORDS) if (padded.contains(" " + w + " ")) return KIND_TRAINER;
        return KIND_POKEMON;
    }

    // ------------------------------------------------------------------ save

    /** Short text of the whole state (search included), for ClientSettings.cardFilters. */
    public String encode() {
        StringBuilder b = new StringBuilder();
        put(b, "q", query);
        put(b, "s", set);
        put(b, "f", family);
        put(b, "r", rarity);
        put(b, "k", Integer.toString(kind));
        put(b, "pl", Long.toString(priceMin));
        put(b, "ph", Long.toString(priceMax));
        put(b, "o", Integer.toString(owned));
        put(b, "d", dupes ? "1" : "0");
        put(b, "g", Integer.toString(graded));
        put(b, "gl", Integer.toString(gradeMin));
        put(b, "gh", Integer.toString(gradeMax));
        put(b, "v", variant);
        put(b, "o2", Integer.toString(sort));
        return b.toString();
    }

    private static void put(StringBuilder b, String k, String v) {
        if (b.length() > 0) b.append(';');
        b.append(k).append('=').append(v == null ? "" : v.replace(";", "").replace("=", ""));
    }

    /** Reads {@link #encode}'s text; anything unknown or broken falls back to the default. */
    public static CardFilter decode(String s) {
        CardFilter f = new CardFilter();
        if (s == null || s.isEmpty()) return f;
        for (String part : s.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String k = part.substring(0, eq), v = part.substring(eq + 1);
            try {
                switch (k) {
                    case "q" -> f.query = v.length() > 64 ? v.substring(0, 64) : v;
                    case "s" -> f.set = v;
                    case "f" -> f.family = v;
                    case "r" -> f.rarity = v;
                    case "k" -> f.kind = clamp(Integer.parseInt(v), 0, 3);
                    case "pl" -> f.priceMin = Math.max(-1, Long.parseLong(v));
                    case "ph" -> f.priceMax = Math.max(-1, Long.parseLong(v));
                    case "o" -> f.owned = clamp(Integer.parseInt(v), 0, 2);
                    case "d" -> f.dupes = v.equals("1");
                    case "g" -> f.graded = clamp(Integer.parseInt(v), 0, 2);
                    case "gl" -> f.gradeMin = clamp(Integer.parseInt(v), GRADE_LO, GRADE_HI);
                    case "gh" -> f.gradeMax = clamp(Integer.parseInt(v), GRADE_LO, GRADE_HI);
                    case "v" -> f.variant = v;
                    case "o2" -> f.sort = clamp(Integer.parseInt(v), 0, SORT_KEYS.length - 1);
                    default -> {}
                }
            } catch (NumberFormatException ignored) {
                // keep that field's default
            }
        }
        if (f.gradeMin > f.gradeMax) { int t = f.gradeMin; f.gradeMin = f.gradeMax; f.gradeMax = t; }
        if (f.priceMin >= 0 && f.priceMax >= 0 && f.priceMin > f.priceMax) { long t = f.priceMin; f.priceMin = f.priceMax; f.priceMax = t; }
        return f;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
