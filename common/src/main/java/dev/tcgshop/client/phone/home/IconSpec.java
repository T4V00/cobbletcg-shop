package dev.tcgshop.client.phone.home;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0: a custom home-screen icon of one app, as saved in {@code config/tcgshop-phone-client.json} ("icons" of "home").
 * Pure Java + Gson (no client classes): {@link PhoneLayout} and its selftest use it on the server too.
 * <ul>
 *   <li>{@code icon}: "" (the app's own), {@code glyph:<name>}, {@code item:<ns:path>} or {@code mon:<species>[:shiny]};</li>
 *   <li>{@code bg}: "" (the app's colour), {@code #RRGGBB} or {@code grad:#RRGGBB:#RRGGBB};</li>
 *   <li>{@code shape}: squircle (default), circle or square.</li>
 * </ul>
 * Anything malformed is replaced by its default when read, so a hand-edited file never breaks the phone.
 */
public record IconSpec(String icon, String bg, String shape) {
    public static final Set<String> SHAPES = Set.of("squircle", "circle", "square");
    private static final Pattern HEX = Pattern.compile("#[0-9A-Fa-f]{6}");
    private static final Pattern ID = Pattern.compile("[a-z0-9_.\\-]+:[a-z0-9_./\\-]+");
    private static final Pattern NAME = Pattern.compile("[a-z0-9_\\-]{1,40}");
    // 2.1.0: DEFAULT must come after SHAPES/patterns: the canonical constructor reads them (was an NPE in <clinit>).
    public static final IconSpec DEFAULT = new IconSpec("", "", "squircle");

    /** A spec with every field validated (invalid fields become their default). */
    public IconSpec {
        icon = validIcon(icon) ? icon : "";
        bg = validBg(bg) ? bg : "";
        shape = shape != null && SHAPES.contains(shape) ? shape : "squircle";
    }

    public boolean isDefault() { return icon.isEmpty() && bg.isEmpty() && shape.equals("squircle"); }

    public IconSpec withIcon(String v) { return new IconSpec(v, bg, shape); }

    public IconSpec withBg(String v) { return new IconSpec(icon, v, shape); }

    public IconSpec withShape(String v) { return new IconSpec(icon, bg, v); }

    /** "glyph", "item", "mon" or "" (the app's own icon). */
    public String kind() {
        int c = icon.indexOf(':');
        return c < 0 ? "" : icon.substring(0, c);
    }

    /** What follows the kind ("stats", "minecraft:name_tag", "pikachu:shiny"). */
    public String value() {
        int c = icon.indexOf(':');
        return c < 0 ? "" : icon.substring(c + 1);
    }

    /** Pokémon species of a mon: icon (without ":shiny"). */
    public String monSpecies() {
        String v = value();
        return v.endsWith(":shiny") ? v.substring(0, v.length() - 6) : v;
    }

    public boolean monShiny() { return value().endsWith(":shiny"); }

    /** Parsed backgrounds ({top, bottom} ARGB), so drawing an icon never parses its colour again. */
    private static final java.util.Map<String, int[]> PARSED = new java.util.concurrent.ConcurrentHashMap<>();

    private int[] parsed() {
        return PARSED.computeIfAbsent(bg, b -> b.startsWith("#")
                ? new int[]{0xFF000000 | Integer.parseInt(b.substring(1), 16), 0xFF000000 | Integer.parseInt(b.substring(1), 16)}
                : new int[]{0xFF000000 | Integer.parseInt(b.substring(6, 12), 16), 0xFF000000 | Integer.parseInt(b.substring(14, 20), 16)});
    }

    /** Top / bottom colour (ARGB) of the background, or {@code fallback} for the app's colour. */
    public int bgTop(int fallback) {
        return bg.isEmpty() ? fallback : parsed()[0];
    }

    public int bgBottom(int fallback) {
        return bg.isEmpty() ? fallback : parsed()[1];
    }

    public boolean gradient() { return bg.startsWith("grad:"); }

    public static String hex(int rgb) { return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF); }

    public static boolean validIcon(@Nullable String s) {
        if (s == null || s.length() > 96) return false;
        if (s.isEmpty()) return true;
        if (s.startsWith("glyph:")) return NAME.matcher(s.substring(6)).matches();
        if (s.startsWith("item:")) return ID.matcher(s.substring(5)).matches();
        if (s.startsWith("mon:")) {
            String v = s.substring(4);
            if (v.endsWith(":shiny")) v = v.substring(0, v.length() - 6);
            return NAME.matcher(v).matches();
        }
        return false;
    }

    public static boolean validBg(@Nullable String s) {
        if (s == null) return false;
        if (s.isEmpty()) return true;
        if (s.startsWith("#")) return HEX.matcher(s).matches();
        if (s.startsWith("grad:") && s.length() == 20 && s.charAt(12) == ':')
            return HEX.matcher(s.substring(5, 12)).matches() && HEX.matcher(s.substring(13)).matches();
        return false;
    }

    public static IconSpec fromJson(@Nullable JsonElement e) {
        if (e == null || !e.isJsonObject()) return DEFAULT;
        JsonObject o = e.getAsJsonObject();
        return new IconSpec(str(o, "icon"), str(o, "bg"), str(o, "shape"));
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("icon", icon);
        o.addProperty("bg", bg);
        o.addProperty("shape", shape);
        return o;
    }

    private static String str(JsonObject o, String k) {
        try {
            return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
        } catch (RuntimeException ex) {
            return "";
        }
    }
}
