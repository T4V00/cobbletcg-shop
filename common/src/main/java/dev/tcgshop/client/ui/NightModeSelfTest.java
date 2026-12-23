package dev.tcgshop.client.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * 2.2.1: selftest "night_mode". Pure (NightPalette + the lang files on the classpath, no client classes), so it runs on
 * the server. Checks: both palettes are complete and readable (text, dim text, accent and button text at least 4.5:1 on
 * their surfaces, the night look darker than the day one, the veil only at night); the light-palette remap of the duel
 * screen keeps every ink / surface pair of that screen at 4.5:1 or more, leaves saturated / dark fills, light text and
 * kept colours alone, keeps the surface order (lighter in = darker out), is stable when applied twice and has no jump
 * where a fading light panel turns from sheen to panel; the Auto rule (dusk 12500 to dawn 23500, any day, negative
 * times, dimensions without a sky light, no world) and Off / On; the en_us / es_es lang keys.
 */
public final class NightModeSelfTest {
    private NightModeSelfTest() {}

    private static int ok, fail;

    /** The duel screen's light palette: ink colours (text) and surface colours (panels / pills / chips). */
    private static final int[] DUEL_INK = {0xFF22324A, 0xFF6B7F99, 0xFF1A2236, 0xFF3E506A, 0xFFB0213A, 0xFFB07A00, 0xFF2F8CFF,
            0xFF1F5FC4, 0xFFC2253F, 0xFFE23A4E, 0xFF1FA35A, 0xFF8E1230, 0xFFC98700, 0xFF7A8AA0, 0xFF8B55E8, 0xFF2E9E6A};
    private static final int[] DUEL_SURFACE = {0xFFFFFFFF, 0xFFF3F7FC, 0xFFEAF2FB, 0xFFF7FAFE, 0xF0FFFFFF, 0xFFFFF3D6, 0xFFE3EEFB,
            0xFFFFE3E8, 0xFFF6F2FF, 0xFFEDE4FF, 0xFFFFF7F9, 0xFFE6F0FF, 0xFFF4F8FF, 0xFFFBFCFE, 0xFFE9EEF5, 0xFFEEF4FB};

    public static String run() {
        ok = 0;
        fail = 0;
        try {
            palettes();
            remap();
            auto();
            lang();
        } catch (RuntimeException ex) {
            fail++;
            TcgShop.LOGGER.error("[selftest] night_mode FAIL: exception", ex);
        }
        return (fail == 0 ? "OK " : "FAIL ") + ok + "/" + (ok + fail);
    }

    private static void palettes() {
        check("day palette complete", NightPalette.DAY.length == NightPalette.SLOTS);
        check("night palette complete", NightPalette.NIGHT.length == NightPalette.SLOTS);
        for (boolean night : new boolean[]{false, true}) {
            String tag = night ? "night" : "day";
            int bg = NightPalette.get(night, NightPalette.BACKGROUND);
            int panel = NightPalette.over(NightPalette.get(night, NightPalette.PANEL), bg);
            int alt = NightPalette.over(NightPalette.get(night, NightPalette.PANEL_ALT), bg);
            int text = NightPalette.get(night, NightPalette.TEXT), dim = NightPalette.get(night, NightPalette.TEXT_DIM);
            for (int s : new int[]{bg, panel, alt}) {
                ratio(tag + " text on " + hex(s), text, s);
                ratio(tag + " dim text on " + hex(s), dim, s);
                ratio(tag + " accent on " + hex(s), NightPalette.get(night, NightPalette.ACCENT), s);
            }
            int bt = NightPalette.get(night, NightPalette.BUTTON_TEXT);
            ratio(tag + " button text", bt, NightPalette.over(NightPalette.get(night, NightPalette.BUTTON), panel));
            ratio(tag + " button text (hover)", bt, NightPalette.over(NightPalette.get(night, NightPalette.BUTTON_HOVER), panel));
            check(tag + " border visible on the panel", NightPalette.contrast(NightPalette.get(night, NightPalette.BORDER), panel) > 1.1);
            check(tag + " disabled button differs from the button",
                    NightPalette.get(night, NightPalette.BUTTON_DISABLED) != NightPalette.get(night, NightPalette.BUTTON));
        }
        for (int slot : new int[]{NightPalette.BACKGROUND, NightPalette.PANEL, NightPalette.PANEL_ALT, NightPalette.BUTTON})
            check("night surface " + slot + " darker than day", NightPalette.relLum(NightPalette.NIGHT[slot]) < NightPalette.relLum(NightPalette.DAY[slot]));
        check("night text softer than day (less glare)", NightPalette.relLum(NightPalette.NIGHT[NightPalette.TEXT]) <= NightPalette.relLum(NightPalette.DAY[NightPalette.TEXT]));
        check("veil only at night", (NightPalette.DAY[NightPalette.VEIL] >>> 24) == 0 && (NightPalette.NIGHT[NightPalette.VEIL] >>> 24) >= 0x30
                && (NightPalette.NIGHT[NightPalette.VEIL] >>> 24) <= 0x99);
    }

    private static void remap() {
        // every ink of the duel screen on every surface of it, both after the night remap
        for (int s : DUEL_SURFACE) {
            int night = NightPalette.surface(s);
            check("surface " + hex(s) + " becomes dark", NightPalette.relLum(night) < 0.06);
            check("surface " + hex(s) + " keeps its alpha", (night >>> 24) == (s >>> 24));
            int back = NightPalette.over(night, 0xFF0A0C15);
            for (int ink : DUEL_INK) ratio("ink " + hex(ink) + " on " + hex(s), NightPalette.ink(ink), back);
            ratio("white text on " + hex(s), 0xFFFFFFFF, back);
            check("surface stable twice " + hex(s), NightPalette.surface(night) == night);
        }
        for (int ink : DUEL_INK) check("ink stable twice " + hex(ink), NightPalette.ink(NightPalette.ink(ink)) == NightPalette.ink(ink));
        // order: lighter in -> darker out (white panel vs its light border)
        check("order: white darker than the border", NightPalette.relLum(NightPalette.surface(0xFFFFFFFF)) < NightPalette.relLum(NightPalette.surface(0xFFD3E0EE)));
        check("order: border still visible on the panel",
                NightPalette.contrast(NightPalette.surface(0xFFD3E0EE), NightPalette.surface(0xFFFFFFFF)) > 1.25);
        // left alone: saturated accents, dark fills, shadows, light text, kept colours, transparent
        for (int c : new int[]{0xFF2F8CFF, 0xFFFF4D6D, 0xFF22B866, 0xFFFFB020, 0xFFF7C928, 0xFF0A1A30, 0x300A2A50, 0x00FFFFFF})
            check("fill unchanged " + hex(c), NightPalette.surface(c) == c);
        for (int c : new int[]{0xFFFFFFFF, 0xFFFFD34D, 0xFF9AA6B8, 0xFFE4E0D8})
            check("light text unchanged " + hex(c), NightPalette.ink(c) == c);
        int kept = NightPalette.keep(0xFF2A2F3A);
        check("kept ink unchanged", NightPalette.ink(kept) == kept && NightPalette.surface(NightPalette.keep(0xFFD9DEE5)) == NightPalette.keep(0xFFD9DEE5));
        // 2.2.1: a light panel faded to alpha 254 by rounding is not mistaken for a kept colour
        check("faded panel at alpha 254 still themed", NightPalette.surface(0xFEF7FAFE) != 0xFEF7FAFE && NightPalette.ink(0xFE1A2238) != 0xFE1A2238);
        check("kept colour looks the same", (kept & 0xFFFFFF) == 0x2A2F3A && (kept >>> 24) == NightPalette.KEEP_ALPHA);
        // a light sheen is only dimmed; a fading panel moves smoothly from sheen to panel
        int sheen = NightPalette.surface(0x40FFFFFF);
        check("sheen keeps its colour, dimmed", (sheen & 0xFFFFFF) == 0xFFFFFF && (sheen >>> 24) < 0x40 && (sheen >>> 24) > 0);
        int prev = NightPalette.surface(0x5FFFFFFF);
        boolean smooth = true;
        for (int a = 0x60; a <= 0xFF; a++) {
            int cur = NightPalette.surface((a << 24) | 0xFFFFFF);
            if (Math.abs(((cur >>> 24) - (prev >>> 24))) > 6 || Math.abs(((cur >> 16) & 0xFF) - ((prev >> 16) & 0xFF)) > 12) smooth = false;
            prev = cur;
        }
        check("fading light panel has no jump", smooth);
    }

    private static void auto() {
        long[][] cases = { // dayTime, expected night (1) / day (0)
                {0, 0}, {1000, 0}, {6000, 0}, {12499, 0}, {12500, 1}, {18000, 1}, {23499, 1}, {23500, 0}, {23999, 0},
                {24000 + 13000, 1}, {24000 * 5L + 100, 0}, {-1000, 1}, {-24000 + 6000, 0}};
        for (long[] c : cases) check("auto at " + c[0], NightPalette.autoNight(c[0], true) == (c[1] == 1));
        check("auto: no sky light (Nether / End) = night at noon", NightPalette.autoNight(6000, false));
        check("off never", !NightPalette.resolve(NightPalette.OFF, 18000, false, true));
        check("on always", NightPalette.resolve(NightPalette.ON, 6000, true, true) && NightPalette.resolve(NightPalette.ON, 0, true, false));
        check("auto follows the rule", NightPalette.resolve(NightPalette.AUTO, 18000, true, true) && !NightPalette.resolve(NightPalette.AUTO, 6000, true, true));
        check("auto outside a world = day", !NightPalette.resolve(NightPalette.AUTO, 18000, true, false));
        check("bad mode values wrap", NightPalette.resolve(NightPalette.MODES + NightPalette.ON, 6000, true, true));
    }

    private static final String[] KEYS = {"tcgshop.night.option", "tcgshop.night.tip", "tcgshop.night.mode.0", "tcgshop.night.mode.1",
            "tcgshop.night.mode.2", "tcgshop.night.value.auto_night", "tcgshop.night.value.auto_day", "tcgshop.night.auto_now_night",
            "tcgshop.night.auto_now_day"};

    private static void lang() {
        JsonObject en = lang("en_us"), es = lang("es_es");
        check("lang files found", en != null && es != null);
        if (en == null || es == null) return;
        for (String k : KEYS) {
            check("en_us has " + k, en.has(k) && !en.get(k).getAsString().isBlank());
            check("es_es has " + k, es.has(k) && !es.get(k).getAsString().isBlank());
        }
        check("es_es is translated", !en.get("tcgshop.night.option").getAsString().equals(es.get("tcgshop.night.option").getAsString()));
        for (String k : new String[]{"tcgshop.night.auto_now_night", "tcgshop.night.auto_now_day"}) {
            check(k + " has its %s (en)", en.get(k).getAsString().contains("%s"));
            check(k + " has its %s (es)", es.get(k).getAsString().contains("%s"));
        }
        // the phone's Settings row button is at least 64 px and fits ~13 characters at the vanilla font
        for (String k : new String[]{"tcgshop.night.mode.0", "tcgshop.night.mode.1", "tcgshop.night.value.auto_night", "tcgshop.night.value.auto_day"}) {
            check(k + " short enough (en)", en.get(k).getAsString().length() <= 14);
            check(k + " short enough (es)", es.get(k).getAsString().length() <= 14);
        }
    }

    private static JsonObject lang(String lang) {
        try (InputStream in = NightModeSelfTest.class.getResourceAsStream("/assets/tcgshop/lang/" + lang + ".json")) {
            if (in == null) return null;
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    private static void ratio(String what, int fg, int bg) {
        double r = NightPalette.contrast(fg, bg);
        check(what + " >= 4.5:1 (" + Math.round(r * 10) / 10.0 + ")", r >= 4.5);
    }

    private static String hex(int c) {
        return String.format("%08X", c);
    }

    private static void check(String what, boolean cond) {
        if (cond) ok++;
        else {
            fail++;
            TcgShop.LOGGER.error("[selftest] night_mode FAIL: {}", what);
        }
    }
}
