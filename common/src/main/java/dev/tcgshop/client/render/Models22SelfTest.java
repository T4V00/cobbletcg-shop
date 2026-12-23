package dev.tcgshop.client.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 2.2.0 selftest "models_22" (part "models"). Pure: the model / texture files on the classpath and BoxArt22's
 * geometry builders (no client classes), so it runs on the server too.
 * <ul>
 *   <li>every converted item model (tools/gen_models_22.py) parses, has 1..64 elements, legal element bounds and
 *       rotations, every face UV inside 0..16, every referenced texture in the jar, and the display transforms;</li>
 *   <li>the new box_print.png has no visible pattern (luminance stdev &lt; 6) and box_foil_22.png is the 64x32 atlas;</li>
 *   <li>BoxArt22 boxes (art / photo / Pocket, block and item sizes, several colours) have quads, no NaN, stay inside the
 *       box bounds, follow their normals and are sorted by layer; the cache reuses and invalidates; the wrap sheen is
 *       finite at any time;</li>
 *   <li>kit and promo products have quads for every tier and stay inside the pack model space;</li>
 *   <li>KitBoxDrawer is registered with the API (client only; skipped on a dedicated server);</li>
 *   <li>the tcgshop.models22.* texts exist in en_us and es_es.</li>
 * </ul>
 */
public final class Models22SelfTest {
    private Models22SelfTest() {}

    /** Kept in sync with tools/gen_models_22.py CONVERTED. */
    static final List<String> MODELS = List.of("mystery_box", "sealed_case_6", "sealed_case_12", "premium_pack", "local_exclusive_pack",
            "pack_vault", "collectors_vault", "tcg_badge_case", "league_medal", "ultimate_crown", "closing_bell", "prefab_shop_stone",
            "prefab_shop_iron", "prefab_shop_gold", "giant_card_statue", "hall_of_fame_statue", "scratch_card_bronze", "scratch_card_silver",
            "scratch_card_gold", "loyalty_card", "membership_card", "tower_map", "tcg_gym_map");
    static final List<String> LANG = List.of("tcgshop.models22.ribbon", "tcgshop.models22.pull", "tcgshop.models22.pocket",
            "tcgshop.models22.kit_band", "tcgshop.models22.promo");
    private static final List<String> DISPLAYS = List.of("gui", "ground", "fixed", "thirdperson_righthand", "firstperson_righthand");

    private static int ok, fail;
    private static String firstFail;

    public static String run() {
        ok = 0;
        fail = 0;
        firstFail = null;
        try {
            models();
            textures();
            boxes();
            products();
            check("KitBoxDrawer registered (client) or skipped (server)", !Platform.INSTANCE.isClient() || BoxArt22.kitDrawerRegistered);
            for (String lang : new String[]{"en_us", "es_es"}) {
                JsonObject l = json("/assets/tcgshop/lang/" + lang + ".json");
                for (String k : LANG) check("lang " + lang + " " + k, l != null && l.has(k) && !l.get(k).getAsString().isBlank());
            }
        } catch (RuntimeException ex) {
            fail++;
            TcgShop.LOGGER.error("[selftest] models_22 FAIL: exception", ex);
        }
        return (fail == 0 ? "OK " : "FAIL ") + ok + "/" + (ok + fail) + (firstFail == null ? "" : " first failure: " + firstFail);
    }

    // ------------------------------------------------------------------ item models

    private static void models() {
        for (String name : MODELS) {
            JsonObject m = json("/assets/tcgshop/models/item/" + name + ".json");
            if (!check(name + ": model parses", m != null)) continue;
            check(name + ": no longer item/generated", !m.has("parent"));
            JsonArray els = m.has("elements") ? m.getAsJsonArray("elements") : new JsonArray();
            check(name + ": 1..64 elements", !els.isEmpty() && els.size() <= 64);
            boolean bounds = true, uvs = true, rots = true, faces = true;
            for (JsonElement je : els) {
                JsonObject e = je.getAsJsonObject();
                for (String k : new String[]{"from", "to"})
                    for (JsonElement v : e.getAsJsonArray(k)) bounds &= v.getAsFloat() >= -16 && v.getAsFloat() <= 32;
                if (e.has("rotation")) {
                    float a = e.getAsJsonObject("rotation").get("angle").getAsFloat();
                    rots &= a == 0 || Math.abs(a) == 22.5f || Math.abs(a) == 45f;
                }
                JsonObject f = e.getAsJsonObject("faces");
                faces &= f != null && !f.isEmpty();
                if (f == null) continue;
                for (Map.Entry<String, JsonElement> fe : f.entrySet()) {
                    JsonArray uv = fe.getValue().getAsJsonObject().getAsJsonArray("uv");
                    if (uv == null || uv.size() != 4) { uvs = false; continue; }
                    for (JsonElement v : uv) uvs &= v.getAsFloat() >= 0 && v.getAsFloat() <= 16;
                }
            }
            check(name + ": element bounds -16..32", bounds);
            check(name + ": rotations are 0 / 22.5 / 45", rots);
            check(name + ": every element has faces", faces);
            check(name + ": face UVs inside 0..16", uvs);
            JsonObject tex = m.getAsJsonObject("textures");
            boolean texOk = tex != null && tex.has("0") && tex.has("particle");
            if (tex != null)
                for (Map.Entry<String, JsonElement> t : tex.entrySet()) texOk &= resource(texturePath(t.getValue().getAsString()));
            check(name + ": textures exist in the jar", texOk);
            JsonObject disp = m.getAsJsonObject("display");
            boolean dispOk = disp != null;
            for (String d : DISPLAYS) dispOk &= disp != null && disp.has(d);
            check(name + ": display transforms", dispOk);
        }
    }

    private static String texturePath(String id) {
        int c = id.indexOf(':');
        String ns = c < 0 ? "minecraft" : id.substring(0, c), path = c < 0 ? id : id.substring(c + 1);
        return "/assets/" + ns + "/textures/" + path + ".png";
    }

    // ------------------------------------------------------------------ box textures

    private static void textures() {
        BufferedImage print = image("/assets/tcgshop/textures/block/box_print.png");
        if (check("box_print.png loads", print != null)) {
            double sum = 0, sq = 0;
            int n = print.getWidth() * print.getHeight();
            for (int y = 0; y < print.getHeight(); y++)
                for (int x = 0; x < print.getWidth(); x++) {
                    int c = print.getRGB(x, y);
                    double l = 0.2126 * ((c >> 16) & 0xFF) + 0.7152 * ((c >> 8) & 0xFF) + 0.0722 * (c & 0xFF);
                    sum += l;
                    sq += l * l;
                }
            double mean = sum / n, sd = Math.sqrt(Math.max(0, sq / n - mean * mean));
            check("box_print.png has no visible pattern (stdev " + String.format("%.2f", sd) + " < 6)", sd < 6);
        }
        BufferedImage foil = image("/assets/tcgshop/textures/block/box_foil_22.png");
        check("box_foil_22.png is the 64x32 atlas", foil != null && foil.getWidth() == 64 && foil.getHeight() == 32);
    }

    // ------------------------------------------------------------------ BoxArt22

    private static void boxes() {
        float[][] sizes = {{0.94f, 0.6f, 0.64f}, {1f, 0.62f, 0.8f}};
        int[] cols = {0xFF9E3B3B, 0xFF2F5FA0, 0xFF101010, 0xFFF0F0F0};
        for (float[] s : sizes)
            for (int col : cols)
                for (int variant = 0; variant < 3; variant++) {
                    boolean photo = variant == 1, pocket = variant == 2;
                    BoxArt22.Geo g = BoxArt22.box(col, s[0], s[1], s[2], photo, 1.4f, pocket, 0xFF7FD8FF, 0xFFB98CFF);
                    String tag = "box " + Integer.toHexString(col) + " " + s[0] + "x" + s[1] + (photo ? " photo" : pocket ? " pocket" : "");
                    float tol = g.layout.ov + 0.03f;
                    float[] min = {0.5f - s[0] / 2 - tol, -0.01f, 0.5f - s[2] / 2 - tol}, max = {0.5f + s[0] / 2 + tol, s[1] + 0.02f, 0.5f + s[2] / 2 + tol};
                    check(tag + ": has quads", g.body.size() > 20 && !g.lid.isEmpty());
                    String err = null;
                    for (List<BoxArt22.Quad> l : List.of(g.body, g.lid, g.inner, g.wrap)) if (err == null) err = BoxArt22.check(l, min, max);
                    check(tag + ": " + (err == null ? "finite, inside the box, wound by the normals" : err), err == null);
                    check(tag + ": sorted by layer", sorted(g.body) && sorted(g.lid) && sorted(g.inner) && sorted(g.wrap));
                    check(tag + ": text slots", pocket ? g.layout.pocketName != null : g.layout.pull != null && g.layout.ribbon != null && g.layout.topName != null);
                    for (float t : new float[]{0, 17.5f, 123.4f, 9999f}) {
                        List<BoxArt22.Quad> sheen = BoxArt22.wrapSheen(g.layout, t, 64);
                        check(tag + ": sheen at " + t, BoxArt22.check(sheen, min, max) == null);
                    }
                }
        BoxArt22.Geo a = BoxArt22.boxCached("selftest", 0xFF336699, 1, 0.62f, 0.8f, false, 1, false, 0xFF7FD8FF, 0xFFB98CFF, 1);
        BoxArt22.Geo b = BoxArt22.boxCached("selftest", 0xFF336699, 1, 0.62f, 0.8f, false, 1, false, 0xFF7FD8FF, 0xFFB98CFF, 1);
        BoxArt22.Geo c = BoxArt22.boxCached("selftest", 0xFF336699, 1, 0.62f, 0.8f, false, 1, false, 0xFF7FD8FF, 0xFFB98CFF, 2);
        check("box cache: same instance, rebuilt on a new generation", a == b && a != c);
    }

    private static void products() {
        float[] min = {0, 0, -0.3f}, max = {1, 1, 0.3f};
        for (int tier = 0; tier <= 3; tier++) {
            List<BoxArt22.Quad> kit = BoxArt22.kit(0xFF2F8F4F, tier), promo = BoxArt22.promo(0xFFB0302A, tier);
            String ek = BoxArt22.check(kit, min, max), ep = BoxArt22.check(promo, min, max);
            check("kit tier " + tier + ": " + (ek == null ? kit.size() + " quads, in bounds" : ek), kit.size() > 20 && ek == null && sorted(kit));
            check("promo tier " + tier + ": " + (ep == null ? promo.size() + " quads, in bounds" : ep), promo.size() > 20 && ep == null && sorted(promo));
        }
    }

    private static boolean sorted(List<BoxArt22.Quad> l) {
        for (int i = 1; i < l.size(); i++) if (l.get(i).layer.ordinal() < l.get(i - 1).layer.ordinal()) return false;
        return true;
    }

    // ------------------------------------------------------------------ helpers

    private static JsonObject json(String path) {
        try (InputStream in = Models22SelfTest.class.getResourceAsStream(path)) {
            if (in == null) return null;
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean resource(String path) {
        try (InputStream in = Models22SelfTest.class.getResourceAsStream(path)) {
            return in != null;
        } catch (Exception e) {
            return false;
        }
    }

    private static BufferedImage image(String path) {
        try (InputStream in = Models22SelfTest.class.getResourceAsStream(path)) {
            return in == null ? null : javax.imageio.ImageIO.read(in);
        } catch (Throwable e) { // also a runtime without java.desktop: the check then fails with a clear message
            return null;
        }
    }

    private static boolean check(String what, boolean cond) {
        if (cond) ok++;
        else {
            fail++;
            if (firstFail == null) firstFail = what;
            TcgShop.LOGGER.warn("[selftest] models_22 FAIL: {}", what);
        }
        return cond;
    }
}
