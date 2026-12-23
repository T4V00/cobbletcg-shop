package dev.tcgshop.client.ui;

/**
 * 2.2.1: night mode palette and colour rules. Pure (no Minecraft classes, int math only, no allocations) so the
 * "night_mode" selftest can check it on a dedicated server too; {@link NightMode} holds the client state.
 *
 * <p>Two parts:
 * <ul>
 *   <li>Named slots (background, panel, text...) for a day and a night variant: {@link #DAY}, {@link #NIGHT}.</li>
 *   <li>Colour rules for screens drawn with a light palette (the duel screen): {@link #surface} turns light, low-saturation
 *   fills into deep navy (keeping their order: lighter in = darker out, so hover states and borders stay distinct) and
 *   dims light translucent sheens; {@link #ink} lifts dark text to a light tint of its own hue. A colour whose alpha is
 *   exactly {@link #KEEP_ALPHA} and an RGB in {@link #KEPT_RGB} is never changed (see {@link #isKept}).</li>
 * </ul>
 */
public final class NightPalette {
    private NightPalette() {}

    // ------------------------------------------------------------------ slots
    public static final int BACKGROUND = 0, PANEL = 1, PANEL_ALT = 2, TEXT = 3, TEXT_DIM = 4, ACCENT = 5, BORDER = 6,
            BUTTON = 7, BUTTON_HOVER = 8, BUTTON_DISABLED = 9, BUTTON_TEXT = 10, VEIL = 11, SLOTS = 12;

    /** Day: the mod's usual dark UI (Ui.TEXT / Ui.MUTED, phone SURF / SURF2 / LINE); no veil. */
    public static final int[] DAY = {
            0xFF161A2A, // background
            0xF0171A26, // panel
            0xF01F2333, // panel alt
            0xFFF2EEE6, // text
            0xFF9A9AAE, // text dim
            0xFFFFD34D, // accent
            0xFF2C3149, // border
            0xFF2A2E40, // button
            0xFF41465E, // button hover
            0xFF3A3B44, // button disabled
            0xFFFFFFFF, // button text
            0x00000000  // veil
    };

    /** Night: deeper, bluer surfaces, slightly warmer and softer text, a calmer accent and a dimming veil. */
    public static final int[] NIGHT = {
            0xFF0A0C15, // background
            0xF20F1119, // panel
            0xF2151826, // panel alt
            0xFFE4E0D8, // text
            0xFF9396AB, // text dim
            0xFFE8BE48, // accent
            0xFF23273A, // border
            0xFF1D2030, // button
            0xFF2E3247, // button hover
            0xFF2A2B33, // button disabled
            0xFFF0F0F5, // button text
            0x66040610  // veil (~40 % deep blue-black)
    };

    public static int get(boolean night, int slot) {
        return (night ? NIGHT : DAY)[slot];
    }

    // ------------------------------------------------------------------ auto rule

    /** Auto: night from dusk (12500) to dawn (23500) of the day cycle, and always in dimensions without a sky light. */
    public static final long DUSK = 12500, DAWN = 23500;

    public static boolean autoNight(long dayTime, boolean hasSkyLight) {
        if (!hasSkyLight) return true;
        long t = Math.floorMod(dayTime, 24000L);
        return t >= DUSK && t < DAWN;
    }

    /** Mode values (ClientSettings.nightMode): 0 off, 1 on, 2 auto. */
    public static final int OFF = 0, ON = 1, AUTO = 2, MODES = 3;

    public static boolean resolve(int mode, long dayTime, boolean hasSkyLight, boolean inWorld) {
        return switch (Math.floorMod(mode, MODES)) {
            case OFF -> false;
            case ON -> true;
            default -> inWorld && autoNight(dayTime, hasSkyLight);
        };
    }

    // ------------------------------------------------------------------ colour rules

    /** A colour with this alpha (visually the same as opaque) is left alone by {@link #surface} and {@link #ink}. */
    public static final int KEEP_ALPHA = 0xFE;
    /** Fills at least this light (luma 0..1000) and at most this saturated (0..1000) count as "light surfaces". */
    static final int SURFACE_LUMA = 780, SURFACE_SAT = 300;
    /** Text darker than this luma (0..1000) is lifted. */
    static final int INK_LUMA = 560;
    private static final int NAVY = 0x1A2238;

    /** That colour marked so the night rules keep it (dark text on a bright colour chip, etc.). Its RGB must be in {@link #KEPT_RGB}. */
    public static int keep(int argb) {
        return (KEEP_ALPHA << 24) | (argb & 0xFFFFFF);
    }

    /**
     * 2.2.1: the only RGB values the keep marker applies to (energy ink on Lightning / Colorless chips, HP heal flash,
     * Colorless energy). An alpha of 0xFE alone is not enough: a light fill faded close to 1 (withAlpha rounding) can land
     * on 254 too, and must still be themed.
     */
    static final int[] KEPT_RGB = {0x2A2F3A, 0xB9F5CF, 0xD9DEE5};

    /** True when that colour carries the keep marker and is one of the {@link #KEPT_RGB} colours. */
    public static boolean isKept(int argb) {
        if ((argb >>> 24) != KEEP_ALPHA) return false;
        int rgb = argb & 0xFFFFFF;
        for (int k : KEPT_RGB) if (k == rgb) return true;
        return false;
    }

    /** Rec. 601 luma of the RGB part, 0..1000. */
    public static int luma(int argb) {
        return (299 * ((argb >> 16) & 0xFF) + 587 * ((argb >> 8) & 0xFF) + 114 * (argb & 0xFF)) * 1000 / (255 * 1000);
    }

    /** HSV saturation, 0..1000. */
    public static int sat(int argb) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        return mx == 0 ? 0 : (mx - mn) * 1000 / mx;
    }

    /**
     * Night version of a fill colour: light, low-saturation fills (white / pale panels, pills, borders) become deep navy
     * whose lightness runs the other way (white -> darkest); light translucent sheens (alpha below {@link #SHEEN_ALPHA})
     * keep their colour but drop to 35 % of their alpha; in between the two blend smoothly, so a panel fading in never
     * jumps from white to navy. Everything else (saturated accents, dark fills, shadows) is unchanged.
     */
    public static int surface(int argb) {
        int a = argb >>> 24;
        if (a == 0 || isKept(argb)) return argb;
        int l = luma(argb);
        if (l < SURFACE_LUMA || sat(argb) > SURFACE_SAT) return argb;
        int sheenA = a * 35 / 100;
        if (a < SHEEN_ALPHA) return (sheenA << 24) | (argb & 0xFFFFFF);
        // target luma: 1000 -> 100, SURFACE_LUMA -> 100 + (1000 - SURFACE_LUMA) * 0.9
        int target = 100 + (1000 - l) * 9 / 10;
        int navyL = luma(NAVY);
        int r = mix(((argb >> 16) & 0xFF) * target / Math.max(1, l), ((NAVY >> 16) & 0xFF) * target / navyL);
        int g = mix(((argb >> 8) & 0xFF) * target / Math.max(1, l), ((NAVY >> 8) & 0xFF) * target / navyL);
        int b = mix((argb & 0xFF) * target / Math.max(1, l), (NAVY & 0xFF) * target / navyL);
        if (a < PANEL_ALPHA) { // blend band: from the dimmed sheen (f = 0) to the navy panel (f = 1000)
            int f = (a - SHEEN_ALPHA) * 1000 / (PANEL_ALPHA - SHEEN_ALPHA);
            r = lerp((argb >> 16) & 0xFF, r, f);
            g = lerp((argb >> 8) & 0xFF, g, f);
            b = lerp(argb & 0xFF, b, f);
            a = lerp(sheenA, a, f);
        }
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Below this alpha a light fill is a sheen; from {@link #PANEL_ALPHA} up it is a panel. */
    static final int SHEEN_ALPHA = 0x60, PANEL_ALPHA = 0xC0;

    private static int lerp(int from, int to, int f) {
        return from + (to - from) * f / 1000;
    }

    private static int mix(int own, int navy) {
        return Math.max(0, Math.min(255, (own + navy) / 2));
    }

    /**
     * Night version of a text colour: text darker than {@link #INK_LUMA} is lifted towards white keeping its hue, to a luma
     * of 950 - 0.6 x its own (so the darkest ink becomes the brightest text and secondary grey stays secondary).
     */
    public static int ink(int argb) {
        int a = argb >>> 24;
        if (isKept(argb)) return argb;
        int l = luma(argb);
        if (l >= INK_LUMA) return argb;
        int target = 950 - l * 6 / 10;
        int k = (1000 - target) * 1000 / Math.max(1, 1000 - l); // 255 - (255 - c) * k
        int r = 255 - (255 - ((argb >> 16) & 0xFF)) * k / 1000;
        int g = 255 - (255 - ((argb >> 8) & 0xFF)) * k / 1000;
        int b = 255 - (255 - (argb & 0xFF)) * k / 1000;
        return (a << 24) | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    // ------------------------------------------------------------------ contrast (selftest)

    /** WCAG relative luminance of the RGB part (0..1). */
    public static double relLum(int argb) {
        return 0.2126 * lin((argb >> 16) & 0xFF) + 0.7152 * lin((argb >> 8) & 0xFF) + 0.0722 * lin(argb & 0xFF);
    }

    private static double lin(int c) {
        double s = c / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    /** WCAG contrast ratio of two colours (1..21), alpha ignored. */
    public static double contrast(int a, int b) {
        double la = relLum(a), lb = relLum(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** That colour drawn over an opaque background (alpha blended), opaque. */
    public static int over(int fg, int bg) {
        int a = fg >>> 24;
        int r = (((fg >> 16) & 0xFF) * a + ((bg >> 16) & 0xFF) * (255 - a)) / 255;
        int g = (((fg >> 8) & 0xFF) * a + ((bg >> 8) & 0xFF) * (255 - a)) / 255;
        int b = ((fg & 0xFF) * a + (bg & 0xFF) * (255 - a)) / 255;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
