package dev.tcgshop.partners;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 2.3.0 (partners phase 4): the sidecar JSON of a fan art image, pure (the client loads the images: FanArt).
 * <p>
 * Folder: {@code <game>/masterball/partner_fanart/<partner id>/<name>.png} + {@code <name>.json}:
 * {@code {"artist": "Name" (required), "url": "https://..." (optional, shown in the Partner app), "mood": "happy"
 * (optional, one of Partners.MOODS, default neutral), "video": [u0, v0, uw, vh] (optional 4:3 feed crop, fractions of the
 * image), "face": [uc, vc, r] (optional avatar circle, r = fraction of the image width)}}. An image without a sidecar or
 * an artist is never shown (the credit is mandatory). Fan art is never bundled or downloaded by the mod.
 */
public final class FanArtMeta {
    private FanArtMeta() {}

    /** Longest artist name kept (the credit is drawn small in a corner). */
    public static final int MAX_ARTIST = 40, MAX_URL = 200;

    public record Meta(String artist, String url, String mood, float[] video, float[] face) {}

    /** Parses a sidecar (throws IllegalArgumentException with the reason). aspect = image width / height. */
    public static Meta parse(String json, float aspect) {
        JsonObject o;
        try {
            o = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("not a JSON object");
        }
        String artist = str(o, "artist").trim();
        if (artist.isEmpty()) throw new IllegalArgumentException("no artist");
        if (artist.length() > MAX_ARTIST) artist = artist.substring(0, MAX_ARTIST);
        artist = artist.replaceAll("[\\p{Cntrl}§]", "");
        String url = str(o, "url").trim();
        if (url.length() > MAX_URL || (!url.isEmpty() && !url.matches("(?i)https?://\\S+"))) url = "";
        String mood = str(o, "mood").trim().toLowerCase(Locale.ROOT);
        if (mood.isEmpty()) mood = "neutral";
        if (!Partners.MOODS.contains(mood)) throw new IllegalArgumentException("unknown mood '" + mood + "'");
        float a = aspect > 0 && Float.isFinite(aspect) ? aspect : 1f;
        float[] video = floats(o, "video", 4);
        if (video == null) video = defaultVideo(a);
        float[] face = floats(o, "face", 3);
        if (face == null) face = new float[]{0.5f, 0.3f, Math.min(0.3f, 0.3f / a)};
        if (!inside(video, face, a)) throw new IllegalArgumentException("crop outside the image");
        return new Meta(artist, url, mood, video, face);
    }

    /** The largest centred 4:3 window in the upper part of the image. */
    static float[] defaultVideo(float aspect) {
        // width fraction uw and height fraction vh with (uw * aspect) / vh = 4 / 3
        float uw = 1f, vh = uw * aspect * 3f / 4f;
        if (vh > 1f) {
            vh = 1f;
            uw = vh * 4f / (3f * aspect);
        }
        return new float[]{(1 - uw) / 2, (1 - vh) * 0.25f, uw, vh}; // a quarter of the spare height above: faces sit high
    }

    /** Crop rectangle and face circle inside the image (aspect = width / height; the face radius is a width fraction). */
    public static boolean inside(float[] v, float[] f, float aspect) {
        if (v == null || f == null || v.length != 4 || f.length != 3) return false;
        boolean video = v[0] >= 0 && v[1] >= 0 && v[2] > 0 && v[3] > 0 && v[0] + v[2] <= 1.0001f && v[1] + v[3] <= 1.0001f;
        float rv = f[2] * aspect; // the radius as a height fraction
        boolean face = f[2] > 0 && f[0] - f[2] >= -0.0001f && f[0] + f[2] <= 1.0001f && f[1] - rv >= -0.0001f && f[1] + rv <= 1.0001f;
        return video && face;
    }

    /** A partner folder name is a known partner id. */
    public static boolean validFolder(String name) {
        return name != null && name.matches("[a-z0-9_]+") && Partners.find(name) != null;
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
    }

    @Nullable
    private static float[] floats(JsonObject o, String k, int n) {
        if (!o.has(k)) return null;
        if (!o.get(k).isJsonArray()) throw new IllegalArgumentException(k + " is not an array");
        JsonArray a = o.getAsJsonArray(k);
        if (a.size() != n) throw new IllegalArgumentException(k + " needs " + n + " numbers");
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            out[i] = a.get(i).getAsFloat();
            if (!Float.isFinite(out[i])) throw new IllegalArgumentException(k + " is not finite");
        }
        return out;
    }
}
