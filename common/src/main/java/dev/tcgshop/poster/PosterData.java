package dev.tcgshop.poster;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0: what a poster shows (the {@link PosterBlockEntity} NBT, also the {@code poster_edit} payload). Pure data plus
 * the server-side validation of edits: enums, sizes, string lengths and file names (never a path).
 * <p>
 * NBT: {@code Kind} pack|mon|png, {@code Set} (pack art; default mew151 = the pre-2.0 look), {@code Species}
 * (Cobblemon id path), {@code Aspects} (e.g. shiny), {@code Png} (file name in config/tcgshop/posters/pokemon),
 * {@code Bg} (background id | png:&lt;file&gt; | none), {@code Shape}, {@code Frame}, {@code Type}, {@code W}/{@code H}
 * 1..3 and {@code Yaw}.
 */
public final class PosterData {
    public static final List<String> KINDS = List.of("pack", "mon", "png");
    public static final List<String> SHAPES = List.of("rect", "rounded", "circle", "card", "banner");
    public static final List<String> FRAMES = List.of("none", "wood", "gold", "neon", "pokeball", "holo");
    public static final List<String> TYPES = List.of("flat", "canvas", "cutout", "banner", "holo");
    /** Generated backgrounds, textures/poster/bg/&lt;id&gt;.png (tools/gen_poster_bg.py). */
    public static final List<String> BACKGROUNDS = List.of("normal", "fire", "water", "grass", "electric", "ice", "fighting", "poison", "ground",
            "flying", "psychic", "bug", "rock", "ghost", "dragon", "dark", "steel", "fairy", "stadium", "night_sky");
    public static final List<String> ASPECTS = List.of("shiny");
    public static final int MAX_SIZE = 3, MAX_ASPECTS = 4, MAX_ID = 64, MAX_FILE = 64;
    public static final String DEFAULT_SET = "mew151";

    private static final Pattern ID = Pattern.compile("[a-z0-9_.:-]{1,64}");
    private static final Pattern ASPECT = Pattern.compile("[a-z0-9_=-]{1,24}");
    private static final Pattern FILE = Pattern.compile("[A-Za-z0-9 _().-]{1,60}\\.png");

    public String kind = "pack";
    public String set = DEFAULT_SET;
    public String species = "";
    public final List<String> aspects = new ArrayList<>();
    public String png = "";
    public String bg = "none";
    public String shape = "rect";
    public String frame = "gold";
    public String type = "flat";
    public int w = 1, h = 1;
    public int yaw = -35;

    public void save(CompoundTag t) {
        t.putString("Kind", kind);
        t.putString("Set", set);
        t.putString("Species", species);
        ListTag a = new ListTag();
        for (String s : aspects) a.add(StringTag.valueOf(s));
        t.put("Aspects", a);
        t.putString("Png", png);
        t.putString("Bg", bg);
        t.putString("Shape", shape);
        t.putString("Frame", frame);
        t.putString("Type", type);
        t.putInt("W", w);
        t.putInt("H", h);
        t.putInt("Yaw", yaw);
    }

    /** Lenient load (saved data): unknown values fall back to the defaults, sizes are clamped. */
    public void load(CompoundTag t) {
        PosterData d = new PosterData();
        kind = pick(t.getString("Kind"), KINDS, d.kind);
        set = t.contains("Set") && ID.matcher(t.getString("Set")).matches() ? t.getString("Set") : d.set;
        species = ID.matcher(t.getString("Species")).matches() ? t.getString("Species") : "";
        aspects.clear();
        ListTag a = t.getList("Aspects", Tag.TAG_STRING);
        for (int i = 0; i < a.size() && aspects.size() < MAX_ASPECTS; i++)
            if (ASPECT.matcher(a.getString(i)).matches() && !aspects.contains(a.getString(i))) aspects.add(a.getString(i));
        png = validFile(t.getString("Png")) ? t.getString("Png") : "";
        bg = validBg(t.getString("Bg")) ? t.getString("Bg") : d.bg;
        shape = pick(t.getString("Shape"), SHAPES, d.shape);
        frame = pick(t.getString("Frame"), FRAMES, d.frame);
        type = pick(t.getString("Type"), TYPES, d.type);
        w = t.contains("W") ? Math.max(1, Math.min(MAX_SIZE, t.getInt("W"))) : 1;
        h = t.contains("H") ? Math.max(1, Math.min(MAX_SIZE, t.getInt("H"))) : 1;
        yaw = t.contains("Yaw") ? wrapYaw(t.getInt("Yaw")) : d.yaw;
    }

    public PosterData copy() {
        PosterData d = new PosterData();
        CompoundTag t = new CompoundTag();
        save(t);
        d.load(t);
        return d;
    }

    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        save(t);
        return t;
    }

    /**
     * Strict parse of an edit sent by a client: null (and {@code error[0]} = a lang key suffix) when anything is out of
     * range or not allowed. Nothing is clamped: a bad edit is rejected as a whole.
     */
    @Nullable
    public static PosterData parseEdit(CompoundTag t, String[] error) {
        error[0] = "invalid";
        if (!KINDS.contains(t.getString("Kind")) || !SHAPES.contains(t.getString("Shape")) || !FRAMES.contains(t.getString("Frame"))
                || !TYPES.contains(t.getString("Type"))) return null;
        int w = t.getInt("W"), h = t.getInt("H"), yaw = t.getInt("Yaw");
        if (w < 1 || w > MAX_SIZE || h < 1 || h > MAX_SIZE || yaw < -180 || yaw > 180) return null;
        String kind = t.getString("Kind"), set = t.getString("Set"), species = t.getString("Species"), png = t.getString("Png"), bg = t.getString("Bg");
        if (set.length() > MAX_ID || species.length() > MAX_ID || png.length() > MAX_FILE || bg.length() > MAX_FILE + 4) return null;
        if (!validBg(bg)) return null;
        switch (kind) {
            case "pack" -> { if (!ID.matcher(set).matches()) return null; }
            case "mon" -> { if (!ID.matcher(species).matches()) { error[0] = "no_species"; return null; } }
            default -> { if (!validFile(png)) { error[0] = "no_png"; return null; } }
        }
        ListTag a = t.getList("Aspects", Tag.TAG_STRING);
        if (a.size() > MAX_ASPECTS) return null;
        PosterData d = new PosterData();
        for (int i = 0; i < a.size(); i++) {
            String s = a.getString(i);
            if (!ASPECT.matcher(s).matches()) return null;
            if (!d.aspects.contains(s)) d.aspects.add(s);
        }
        d.kind = kind;
        d.set = ID.matcher(set).matches() ? set : DEFAULT_SET;
        d.species = kind.equals("mon") ? species : "";
        d.png = kind.equals("png") ? png : "";
        d.bg = bg;
        d.shape = t.getString("Shape");
        d.frame = t.getString("Frame");
        d.type = t.getString("Type");
        d.w = w;
        d.h = h;
        d.yaw = yaw;
        error[0] = null;
        return d;
    }

    public static boolean validBg(String bg) {
        if (bg == null) return false;
        if (bg.equals("none") || BACKGROUNDS.contains(bg)) return true;
        return bg.startsWith("png:") && validFile(bg.substring(4));
    }

    /** A plain file name ending in .png (no folders, no "..", no drive letters). */
    public static boolean validFile(String f) {
        return f != null && FILE.matcher(f).matches() && !f.contains("..");
    }

    private static String pick(String v, List<String> allowed, String def) {
        return allowed.contains(v) ? v : def;
    }

    private static int wrapYaw(int y) {
        return ((y + 180) % 360 + 360) % 360 - 180;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PosterData d && toTag().equals(d.toTag());
    }

    @Override
    public int hashCode() {
        return toTag().hashCode();
    }
}
