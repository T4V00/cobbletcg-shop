package dev.tcgshop.client.layout;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * 2.1.1: selftest "ui_layout". Pure (UiLayout + the lang files on the classpath, no client classes), so it runs on the
 * server. For the GUI sizes 320x240, 427x240, 480x270, 640x360 and 854x480 and both languages (en_us / es_es, texts
 * measured with the vanilla font's advance widths) it checks the layout math the binder and phone screens now use:
 * every phone rail section is drawn, top-bar controls never cover the app title nor each other, the Displays bulk
 * buttons stay inside the phone, the General Binder rarity row never overlaps its right-hand chips, the Personal Binder
 * book leaves room for both page arrows, its title plate stays between the tools and "Customize", the customize
 * swatches fit above "Done", and the detail card never pushes the buttons into the selection controls.
 */
public final class UiLayoutSelfTest {
    private UiLayoutSelfTest() {}

    private static final int[][] SIZES = {{320, 240}, {427, 240}, {480, 270}, {640, 360}, {854, 480}};
    private static int ok, fail;

    public static String run() {
        ok = 0;
        fail = 0;
        try {
            units();
            for (String lang : new String[]{"en_us", "es_es"}) {
                JsonObject l = lang("tcgshop", lang), api = lang("masterball", lang);
                for (int[] s : SIZES) {
                    String tag = lang + " " + s[0] + "x" + s[1];
                    phone(tag, l, s[0], s[1]);
                    generalBinder(tag, l, api, s[0], s[1]);
                    personalBinder(tag, l, s[0], s[1]);
                }
            }
        } catch (RuntimeException ex) {
            fail++;
            TcgShop.LOGGER.error("[selftest] ui_layout FAIL: exception", ex);
        }
        return (fail == 0 ? "OK " : "FAIL ") + ok + "/" + (ok + fail);
    }

    // ------------------------------------------------------------------ pure helpers

    private static void units() {
        int[] w = UiLayout.fitWidths(100, 4, new int[]{30, 30}, new int[]{10, 10});
        check("fit: room enough keeps preferred widths", w[0] == 30 && w[1] == 30);
        w = UiLayout.fitWidths(44, 4, new int[]{30, 30}, new int[]{10, 10});
        check("fit: shrinks to the room", w[0] + w[1] + 4 <= 44 && w[0] >= 10 && w[1] >= 10);
        w = UiLayout.fitWidths(25, 4, new int[]{30, 30}, new int[]{20, 20});
        check("fit: drops from the end", w[0] == 25 && w[1] == 0);
        w = UiLayout.fitWidths(5, 4, new int[]{30}, new int[]{20});
        check("fit: nothing fits", w[0] == 0);
        int[] p = UiLayout.packRight(50, 200, 6, new int[]{34, 150, 60}, new int[]{34, 60, 20});
        check("pack: right-aligned, inside, no overlap", p[0] + p[1] == 200 && p[2] + p[3] <= p[0] - 6 && p[4] + p[5] <= p[2] - 6 && p[4] >= 50 && p[5] > 0);
        check("centerClamp", UiLayout.centerClamp(100, 40, 0, 300) == 80 && UiLayout.centerClamp(10, 40, 30, 300) == 30
                && UiLayout.centerClamp(290, 40, 0, 300) == 260 && UiLayout.centerClamp(100, 40, 0, 30) == Integer.MIN_VALUE);
        check("detailCardH", UiLayout.detailCardH(140, 0, 300, 100, 20) == 140 && UiLayout.detailCardH(140, 0, 200, 100, 20) == 100
                && UiLayout.detailCardH(140, 0, 110, 100, 20) == 0);
    }

    // ------------------------------------------------------------------ phone

    private static void phone(String tag, JsonObject l, int width, int height) {
        int[] ps = UiLayout.phoneLandscape(width, height);
        int sw = ps[0], sh = ps[1];
        // side rails: Settings / Grade 5, Prices 8, Market / Shop 9, League 10 sections
        for (int n : new int[]{5, 8, 9, 10}) {
            int rowH = UiLayout.railRowH(sh, n);
            check(tag + ": rail of " + n + " fully drawn", UiLayout.railVisible(sh, n, rowH) == n && rowH >= UiLayout.RAIL_ROW_MIN
                    && UiLayout.RAIL_TOP + n * rowH <= sh - UiLayout.RAIL_BOTTOM);
        }
        // Market: sort chip, search, lock filter
        int te = titleEnd(l, "tcgshop.phone.market");
        int lock = 0;
        for (int i = 0; i < 3; i++) lock = Math.max(lock, width(t(l, "tcgshop.phone.market.lock." + i)) + 10 + 12);
        checkBar(tag + ": Market bar", UiLayout.packRight(te, sw - 10, 6, new int[]{34, 150, lock}, new int[]{34, 60, 20}), te, sw - 10, 2);
        // Prices: search, set selector
        te = titleEnd(l, "tcgshop.phone.prices");
        checkBar(tag + ": Prices bar", UiLayout.packRight(te, sw - 10, 8, new int[]{152, Math.min(150, sw / 4)}, new int[]{60, 40}), te, sw - 10, 2);
        // Shop: zone selector, size button (dropped first)
        te = titleEnd(l, "tcgshop.phone.shop");
        int sz = width("⤢ 48×48") + 12;
        int[] sb = UiLayout.packRight(te, sw - 10, 6, new int[]{190, sz}, new int[]{80, sz});
        checkBar(tag + ": Shop bar", sb, te, sw - 10, 1);
        // Displays: 4 bulk buttons inside the panel
        int pw = sw - 16;
        String[] bulk = {"tcgshop.displays.all_market", "tcgshop.displays.all_90", "tcgshop.displays.all_110", "tcgshop.displays.all_125"};
        int[] pref = new int[4], min = {36, 36, 36, 36};
        for (int i = 0; i < 4; i++) pref[i] = width(t(l, bulk[i])) + 10;
        int[] bw = UiLayout.fitWidths(pw, 4, pref, min);
        int sum = 12;
        boolean all = true;
        for (int b : bw) { sum += b; all &= b > 0; }
        check(tag + ": Displays bulk buttons inside the phone", all && sum <= pw);
        // side rail + content panel stay positive
        int rw = UiLayout.railW(sw) + 14;
        check(tag + ": phone content panel width", sw - rw - 8 >= 150);
    }

    private static int titleEnd(JsonObject l, String key) {
        String s = t(l, key);
        return 39 + width(s) + s.length() + 6; // bold: +1 px per letter
    }

    /** Every kept item inside [left, right], items in order right-to-left without overlap; at least {@code mustKeep} kept. */
    private static void checkBar(String what, int[] p, int left, int right, int mustKeep) {
        boolean good = true;
        int prevX = right + 1, kept = 0;
        for (int i = 0; i < p.length / 2; i++) {
            int x = p[i * 2], w = p[i * 2 + 1];
            if (w <= 0) continue;
            kept++;
            good &= x >= left && x + w <= right && x + w < prevX;
            prevX = x;
        }
        check(what + " (kept " + kept + ")", good && kept >= mustKeep);
    }

    // ------------------------------------------------------------------ binders

    private static void generalBinder(String tag, JsonObject l, JsonObject api, int width, int height) {
        int[] gb = UiLayout.generalBinder(width, height);
        int gridW = gb[4];
        check(tag + ": General Binder grid has room for a card column", gridW >= 27 + 10);
        // rarity row (as GeneralBinderScreen.renderRarityTabs / extrasWrap)
        String[] fam = {"common", "rare", "double_rare", "ultra_rare", "illustration_rare", "special_illustration_rare", "hyper_rare"};
        int n = fam.length + 1;
        int[] pref = new int[n], mins = new int[n];
        pref[0] = chip(t(l, "tcgshop.binder.all_rarities"));
        for (int i = 0; i < fam.length; i++) pref[i + 1] = chip(t(api, "masterball.rarity.short." + fam[i]));
        for (int i = 0; i < n; i++) mins[i] = Math.min(pref[i], 16);
        int missW = Math.max(chip(t(l, "tcgshop.binder.missing_on")), chip(t(l, "tcgshop.binder.missing_off")));
        int extras = missW + chip(t(l, "tcgshop.binderui.dupes")) + chip(t(l, "tcgshop.binderui.wish_missing")) + 6;
        boolean wrap = n * 16 + (n - 1) * 3 + 6 + extras > gridW;
        int avail = wrap ? gridW : gridW - extras - 6;
        int[] rw = UiLayout.fitWidths(avail, 3, pref, mins);
        int used = 3 * (n - 1);
        boolean all = true;
        for (int w : rw) { used += w; all &= w > 0; }
        check(tag + ": rarity tabs all drawn and clear of the right-hand chips" + (wrap ? " (own row)" : ""), all && used <= avail);
        int dup = chip(t(l, "tcgshop.binderui.dupes")), wm = chip(t(l, "tcgshop.binderui.wish_missing"));
        int[] ew = wrap ? UiLayout.fitWidths(gridW, 3, new int[]{missW, wm, dup}, new int[]{40, 40, 40}) : new int[]{missW, wm, dup};
        check(tag + ": right-hand chips fit their row", ew[0] > 0 && ew[1] > 0 && ew[2] > 0 && ew[0] + ew[1] + ew[2] + 6 <= gridW);
        // detail column: with a selection and a 3-line name the take buttons stay above the selection controls
        int ph = gb[1], sideH = ph - 44, sideY = 36;
        int belowH = 10 + 3 * 10 + 20 + 10 + 13 + 18 + 15 + 2;
        int controlsTop = sideY + sideH - 22 - 69;
        int ch = UiLayout.detailCardH(140, sideY + 8, controlsTop, belowH, 20);
        int bottom = (ch > 0 ? sideY + 8 + ch : sideY - 2) + belowH;
        check(tag + ": detail text above the selection controls", bottom <= controlsTop || ch == 0);
    }

    private static void personalBinder(String tag, JsonObject l, int width, int height) {
        int[] b = UiLayout.personalBook(width, height, 128);
        int bookX = b[0], bookY = b[1], bookW = b[2], bookH = b[3];
        check(tag + ": book arrows on screen", bookX - 24 >= 8 + 128 && bookX + bookW + 6 + 18 <= width);
        check(tag + ": page counter above the help bar", bookY + bookH + 4 + 13 <= height - 20 && bookY >= 26);
        // top tools, title plate and Customize
        int x = 8 + width(t(l, "tcgshop.binderui.layout").replace("%s", "12")) + 12 + 4;
        x += width(t(l, "tcgshop.binderui.overview")) + 12 + 4;
        int hi = width - 104 - 4;
        int fill = width(t(l, "tcgshop.binderui.autofill")) + 12;
        if (x + fill <= hi) x += fill + 4;
        check(tag + ": binder tools end before Customize", x - 4 <= hi);
        String title = t(l, "item.tcgshop.personal_binder");
        int tw = Math.min(140, width(title) + title.length() + 16);
        int tx = UiLayout.centerClamp(bookX + bookW / 2, tw, x, hi);
        if (tx == Integer.MIN_VALUE) { tw = hi - x; tx = x; }
        check(tag + ": title plate between the tools and Customize", tw < 40 || (tx >= x && tx + tw <= hi));
        // customize swatches (16 palettes, 12 patterns, 10 backgrounds) above Done
        int w = Math.min(360, width - 40), h = Math.min(240, height - 40);
        for (int count : new int[]{16, 12, 10}) {
            float s = UiLayout.swatchScale(count, w - 16, h - 44 - 26, 56, 36, 6, 16, 0.5f);
            int sw = Math.round(56 * s), sh = Math.round(36 * s), cols = Math.max(1, (w - 16 + 6) / (sw + 6));
            int rows = (count + cols - 1) / cols;
            check(tag + ": " + count + " swatches above Done", 44 + rows * (sh + 16) <= h - 26);
        }
    }

    // ------------------------------------------------------------------ text measurement

    /** Chip width as Ui.chipWidth (text + 10). */
    private static int chip(String s) {
        return width(s) + 10;
    }

    /**
     * Width in GUI pixels with the vanilla default font (glyph advance incl. the 1 px spacing): i, l, !, '.', ',', ':',
     * ';', '|' and ' are narrow, t / I / [ ] are 4, f / k / < > / space-like 5, the rest 6 (accented letters too).
     */
    static int width(String s) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ("!',.:;i|".indexOf(c) >= 0) w += 2;
            else if (c == 'l' || c == '`') w += 3;
            else if ("tI[] ".indexOf(c) >= 0) w += 4;
            else if ("fk<>\"()*{}".indexOf(c) >= 0) w += 5;
            else if (c == '§' && i + 1 < s.length()) i++;
            else w += 6;
        }
        return w;
    }

    private static String t(JsonObject l, String key) {
        return l != null && l.has(key) ? l.get(key).getAsString() : key.substring(key.lastIndexOf('.') + 1);
    }

    private static JsonObject lang(String ns, String lang) {
        try (InputStream in = UiLayoutSelfTest.class.getResourceAsStream("/assets/" + ns + "/lang/" + lang + ".json")) {
            if (in == null) return null;
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    private static void check(String what, boolean cond) {
        if (cond) ok++;
        else {
            fail++;
            TcgShop.LOGGER.error("[selftest] ui_layout FAIL: {}", what);
        }
    }
}
