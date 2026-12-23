package dev.tcgshop.partners;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallScripts;
import dev.tcgshop.calls.CallsConfig;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 2.3.0: the partner roster (data/tcgshop/partners/partners.json, read from the mod jar on both sides, like
 * progress/Objectives): professors, gym leaders, champions and friends the player can pick as the character who calls
 * them. Every partner lists candidate cards of the masterball-api catalog whose official art is cropped for the video
 * feed and the round avatar; a card is drawn ONLY when its {@code approved} flag is true (the user approves each crop).
 * Immutable after parsing; a broken file logs an error and leaves an empty roster (calls fall back to the 4 legacy
 * professors).
 */
public final class Partners {
    public static final String PATH = "data/tcgshop/partners/partners.json";

    public static final List<String> GROUPS = List.of("professor", "gym_leader", "champion", "friend");
    public static final List<String> MOODS = List.of("neutral", "happy", "thinking", "serious", "flustered");
    /**
     * The first release's roster (2.3.0 phase 1-4). 2.3.0 (phase 5): every bundled partner is flagged v1 (selectable
     * without allPartners and fully voiced); this list only records the original 12.
     */
    public static final List<String> V1 = List.of("oak", "sada", "turo", "magnolia", "iono", "erika", "misty", "morty",
            "cynthia", "geeta", "penny", "arven");
    /** 2.3.0 (phase 5): the bundled roster size (12 of v1 + the 20 of the roster expansion). */
    public static final int ROSTER = 32;

    /**
     * One candidate card. key = "set/leaf" of the masterball-api catalog; video = {u0, v0, uw, vh} (fractions of the card
     * image) for the 4:3 feed; face = {uc, vc, r} (centre and radius, r a fraction of the card width) for avatars.
     */
    public record Card(String key, String set, String leaf, String mood, float[] video, float[] face, boolean approved, int quality,
                       String illustrator) {} // 2.3.0 (phase 4): illustrator = optional credit ("" = unknown, never fetched)

    /**
     * 2.3.0 (phase 3): what a partner thinks of gifts. Each list holds {@link GiftTags} tags ("food", "flowers",
     * "species:eevee"...); an item matching a loved tag is loved, else liked, else disliked, else neutral.
     */
    public record Gifts(List<String> loved, List<String> liked, List<String> disliked) {
        public static final Gifts DEFAULT = new Gifts(List.of(), List.of("card"), List.of("junk"));
    }

    /**
     * 2.3.0: how a partner sounds on a call. speed = text speed multiplier (0.5..2); ring = the 6-note ringtone in semitones
     * above F#3 (0..24, null = the default melody); moods = per-topic portrait mood ({@link PartnerLines#topic}) that
     * replaces the script's mood when the partner speaks their own lines.
     */
    public record Voice(float speed, int @Nullable [] ring, Map<String, String> moods) {
        public static final Voice DEFAULT = new Voice(1f, null, Map.of());

        /** The mood for a topic, or the given default. */
        public String mood(String topic, String def) {
            return moods.getOrDefault(topic, def);
        }
    }

    /**
     * 2.3.0 (phase 3): reward = the card key ("set/leaf") of the character's most valuable card (the max-bond reward,
     * "" = none); gifts = gift likes.
     * 2.3.0 (phase 4): cafe = the cafe hangout prompts (same score arrays, lang tcgshop.pcafe.&lt;id&gt;.&lt;n&gt;.*); deck =
     * the TCG gym type whose deck A the partner plays in the practice duel ("" = a pool deck picked by level).
     * 2.3.0 (bond): mons = the partner's signature Pokemon (species ids, lower case; one of their cards is the partner gift,
     * PartnerGifts; an unknown species just has no cards); badge = the item id of their COBBLEVERSE Badges badge ("" = none;
     * a once-only gift at high bond, skipped when the item does not exist).
     */
    public record Partner(String id, String group, String region, int accent, boolean v1, int birthMonth, int birthDay,
                          float pitch, Voice voice, List<Card> cards, String reward, Gifts gifts, String deck, List<String> mons, String badge) {
        /** Lang key of the display name. */
        public String nameKey() { return Partners.nameKey(id); }

        /** The legacy pixel professor with a CallArt sprite sheet (oak / elm / birch / rowan). */
        public boolean legacy() { return CallScripts.PROFS.contains(id); }

        /** 2.3.0 (phase 3): the set of the max-bond reward card ("" = none). */
        public String rewardSet() {
            int s = reward.indexOf('/');
            return s > 0 ? reward.substring(0, s) : "";
        }

        /** Approved cards only (file order). */
        public List<Card> approvedCards() {
            List<Card> out = new ArrayList<>();
            for (Card c : cards) if (c.approved()) out.add(c);
            return out;
        }
    }

    public record Data(int version, List<Partner> partners, Map<String, Partner> byId) {
        @Nullable
        public Partner find(String id) { return id == null ? null : byId.get(id); }
    }

    public static final Data EMPTY = new Data(0, List.of(), Map.of());

    private static volatile Data data;

    private Partners() {}

    /** The roster from the jar (parsed once). */
    public static Data get() {
        Data d = data;
        if (d == null) {
            synchronized (Partners.class) {
                d = data;
                if (d == null) data = d = loadJar();
            }
        }
        return d;
    }

    @Nullable
    public static Partner find(String id) {
        return get().find(id);
    }

    public static String nameKey(String id) {
        return "tcgshop.partner." + id;
    }

    public static String groupKey(String group) {
        return "tcgshop.partner.group." + group;
    }

    /** Selectable with the current config: exists and is in the v1 roster, or the allPartners switch is on. */
    public static boolean selectable(String id) {
        return selectable(id, CallsConfig.INSTANCE.allPartners);
    }

    public static boolean selectable(String id, boolean all) {
        return selectableRule(find(id), all);
    }

    /** 2.3.0 (phase 5): the selectable rule itself (pure: a parsed partner, flagged v1 or the allPartners switch). */
    public static boolean selectableRule(@Nullable Partner p, boolean all) {
        return p != null && (all || p.v1());
    }

    /** The selectable partners, file order. */
    public static List<Partner> selectableList(boolean all) {
        List<Partner> out = new ArrayList<>();
        for (Partner p : get().partners()) if (all || p.v1()) out.add(p);
        return out;
    }

    private static Data loadJar() {
        try (InputStream in = Partners.class.getClassLoader().getResourceAsStream(PATH)) {
            if (in == null) {
                TcgShop.LOGGER.error("2.3.0 partners: {} is missing from the jar; partners are disabled", PATH);
                return EMPTY;
            }
            try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return parse(JsonParser.parseReader(r).getAsJsonObject());
            }
        } catch (Exception e) {
            TcgShop.LOGGER.error("2.3.0 partners: could not read {}; partners are disabled", PATH, e);
            return EMPTY;
        }
    }

    /** Parses and validates a roster (throws IllegalArgumentException with the reason). */
    public static Data parse(String json) {
        return parse(JsonParser.parseString(json).getAsJsonObject());
    }

    public static Data parse(JsonObject root) {
        int version = root.has("version") ? root.get("version").getAsInt() : 1;
        List<Partner> list = new ArrayList<>();
        Map<String, Partner> byId = new LinkedHashMap<>();
        for (JsonElement e : arr(root, "partners")) {
            JsonObject o = e.getAsJsonObject();
            String id = str(o, "id", "");
            if (id.isEmpty() || !id.matches("[a-z0-9_]+")) throw new IllegalArgumentException("bad partner id '" + id + "'");
            if (byId.containsKey(id)) throw new IllegalArgumentException("duplicate partner id " + id);
            String group = str(o, "group", "");
            if (!GROUPS.contains(group)) throw new IllegalArgumentException(id + ": unknown group '" + group + "'");
            int month = 1, day = 1;
            if (o.has("birthday") && o.get("birthday").isJsonObject()) {
                JsonObject b = o.getAsJsonObject("birthday");
                month = b.has("month") ? b.get("month").getAsInt() : 1;
                day = b.has("day") ? b.get("day").getAsInt() : 1;
            }
            if (month < 1 || month > 12 || day < 1 || day > 31) throw new IllegalArgumentException(id + ": bad birthday " + month + "/" + day);
            List<Card> cards = new ArrayList<>();
            for (JsonElement ce : arr(o, "cards")) {
                JsonObject c = ce.getAsJsonObject();
                String key = str(c, "key", "");
                int slash = key.indexOf('/');
                if (!validKey(key))
                    throw new IllegalArgumentException(id + ": bad card key '" + key + "'");
                String mood = str(c, "mood", "neutral");
                if (!MOODS.contains(mood)) throw new IllegalArgumentException(id + " " + key + ": unknown mood '" + mood + "'");
                float[] video = floats(c, "video", new float[]{0.04f, 0.12f, 0.92f, 0.52f}, 4, id + " " + key);
                float[] face = floats(c, "face", new float[]{0.5f, 0.28f, 0.14f}, 3, id + " " + key);
                int quality = c.has("quality") ? c.get("quality").getAsInt() : 3; // 2.3.0: crop quality 1..5 (5 = best)
                if (quality < 1 || quality > 5) throw new IllegalArgumentException(id + " " + key + ": quality " + quality + " outside 1..5");
                cards.add(new Card(key, key.substring(0, slash), key.substring(slash + 1), mood, video, face,
                        c.has("approved") && c.get("approved").getAsBoolean(), quality, str(c, "illustrator", "").trim()));
            }
            float pitch = o.has("pitch") ? o.get("pitch").getAsFloat() : 1f;
            Voice voice = o.has("voice") && o.get("voice").isJsonObject() ? voice(o.getAsJsonObject("voice"), id) : Voice.DEFAULT;
            // 2.3.0 (phase 3): max-bond reward card, gift likes
            String reward = str(o, "reward", "");
            if (!reward.isEmpty() && !validKey(reward)) throw new IllegalArgumentException(id + ": bad reward card key '" + reward + "'");
            Gifts gifts = o.has("gifts") && o.get("gifts").isJsonObject() ? gifts(o.getAsJsonObject("gifts"), id) : Gifts.DEFAULT;
            String deck = str(o, "deck", "").toLowerCase(Locale.ROOT); // 2.3.0 (phase 4): practice duel deck (a TCG gym type)
            if (!deck.isEmpty() && !deck.matches("[a-z]+")) throw new IllegalArgumentException(id + ": bad deck '" + deck + "'");
            List<String> mons = new ArrayList<>(); // 2.3.0 (bond): signature Pokemon (the partner gift cards)
            for (JsonElement me : arr(o, "mons")) {
                String m = me.getAsString().trim().toLowerCase(Locale.ROOT);
                if (!validSpecies(m)) throw new IllegalArgumentException(id + ": bad species '" + m + "' in mons");
                if (!mons.contains(m)) mons.add(m);
            }
            if (mons.size() > MAX_MONS) throw new IllegalArgumentException(id + ": more than " + MAX_MONS + " mons");
            String badge = str(o, "badge", "").trim().toLowerCase(Locale.ROOT); // 2.3.0 (bond): their badge item
            if (!badge.isEmpty() && !validItemId(badge)) throw new IllegalArgumentException(id + ": bad badge item '" + badge + "'");
            Partner p = new Partner(id, group, str(o, "region", "").toLowerCase(Locale.ROOT), color(str(o, "accent", "#5A6A8A")),
                    o.has("v1") && o.get("v1").getAsBoolean(), month, day, Math.max(0.5f, Math.min(2f, pitch)), voice, List.copyOf(cards),
                    reward, gifts, deck, List.copyOf(mons), badge);
            byId.put(id, p);
            list.add(p);
        }
        return new Data(version, Collections.unmodifiableList(list), Collections.unmodifiableMap(byId));
    }

    /** 2.3.0 (bond): most signature Pokemon a partner may list. */
    public static final int MAX_MONS = 12;

    /** 2.3.0 (bond): a species id ("pikachu", "ho-oh", "mr-mime", "iron_moth"): lower-case words joined by - or _. */
    public static boolean validSpecies(String s) {
        return s != null && s.length() <= 40 && s.matches("[a-z0-9]+(?:[-_][a-z0-9]+)*");
    }

    /** 2.3.0 (bond): an item id "namespace:path" (Minecraft resource location characters). */
    public static boolean validItemId(String s) {
        return s != null && s.matches("[a-z0-9_.-]+:[a-z0-9_./-]+");
    }

    /** 2.3.0: a "set/leaf" card key (exactly one slash, both parts non-empty). */
    public static boolean validKey(String key) {
        int slash = key == null ? -1 : key.indexOf('/');
        return slash > 0 && slash < key.length() - 1 && key.indexOf('/', slash + 1) < 0;
    }

    /** 2.3.0 (phase 3): parses a "gifts" object (throws IllegalArgumentException on an unknown tag). */
    private static Gifts gifts(JsonObject g, String id) {
        List<List<String>> out = new ArrayList<>();
        for (String k : new String[]{"loved", "liked", "disliked"}) {
            List<String> l = new ArrayList<>();
            for (JsonElement e : arr(g, k)) {
                String t = e.getAsString();
                if (!GiftTags.valid(t)) throw new IllegalArgumentException(id + ": unknown gift tag '" + t + "'");
                l.add(t);
            }
            out.add(List.copyOf(l));
        }
        return new Gifts(out.get(0), out.get(1), out.get(2));
    }

    /** 2.3.0: parses a "voice" object (throws IllegalArgumentException on a bad ringtone or mood). */
    private static Voice voice(JsonObject v, String id) {
        float speed = v.has("speed") ? v.get("speed").getAsFloat() : 1f;
        if (!(speed >= 0.5f && speed <= 2f)) throw new IllegalArgumentException(id + ": voice speed " + speed + " outside 0.5..2");
        int[] ring = null;
        if (v.has("ring")) {
            JsonArray a = v.getAsJsonArray("ring");
            if (a.size() != RING_NOTES) throw new IllegalArgumentException(id + ": ring needs " + RING_NOTES + " notes");
            ring = new int[RING_NOTES];
            for (int i = 0; i < RING_NOTES; i++) {
                ring[i] = a.get(i).getAsInt();
                if (ring[i] < 0 || ring[i] > 24) throw new IllegalArgumentException(id + ": ring note " + ring[i] + " outside 0..24");
            }
        }
        Map<String, String> moods = new LinkedHashMap<>();
        if (v.has("moods") && v.get("moods").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : v.getAsJsonObject("moods").entrySet()) {
                String m = e.getValue().getAsString();
                if (!MOODS.contains(m)) throw new IllegalArgumentException(id + ": voice mood '" + m + "' for " + e.getKey());
                if (!PartnerLines.TOPICS.containsKey(e.getKey())) throw new IllegalArgumentException(id + ": voice mood for unknown topic " + e.getKey());
                moods.put(e.getKey(), m);
            }
        }
        return new Voice(speed, ring, Collections.unmodifiableMap(moods));
    }

    /** 2.3.0: notes in a partner ringtone (the legacy professors' melodies have 6 too). */
    public static final int RING_NOTES = 6;

    /** A crop rectangle / circle inside the card image (0..1 on both axes; the face radius is checked on u only). */
    public static boolean cropInside(Card c) {
        float[] v = c.video(), f = c.face();
        boolean video = v[0] >= 0 && v[1] >= 0 && v[2] > 0 && v[3] > 0 && v[0] + v[2] <= 1.0001f && v[1] + v[3] <= 1.0001f;
        boolean face = f[2] > 0 && f[0] - f[2] >= -0.0001f && f[0] + f[2] <= 1.0001f
                && f[1] - f[2] * CARD_ASPECT >= -0.0001f && f[1] + f[2] * CARD_ASPECT <= 1.0001f;
        return video && face;
    }

    /** Width / height of a card image (734 x 1024 official scans, 367 x 512 Pocket). */
    public static final float CARD_ASPECT = 0.716f;

    private static float[] floats(JsonObject o, String k, float[] def, int n, String what) {
        if (!o.has(k)) return def;
        JsonArray a = o.getAsJsonArray(k);
        if (a.size() != n) throw new IllegalArgumentException(what + ": " + k + " needs " + n + " numbers");
        float[] out = new float[n];
        for (int i = 0; i < n; i++) out[i] = a.get(i).getAsFloat();
        return out;
    }

    private static JsonArray arr(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray();
    }

    private static String str(JsonObject o, String k, String def) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : def;
    }

    private static int color(String s) {
        String h = s.startsWith("#") ? s.substring(1) : s;
        try {
            long v = Long.parseLong(h, 16);
            return h.length() <= 6 ? (int) (0xFF000000L | v) : (int) v;
        } catch (NumberFormatException e) {
            return 0xFF5A6A8A;
        }
    }
}
