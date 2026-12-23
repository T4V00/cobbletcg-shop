package dev.tcgshop.client.render;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 2.2.0: the booster box redesign and the masterball kit / promo product shapes, as PURE geometry.
 *
 * <p>Nothing here touches Minecraft or the client: every product is a list of {@link Quad}s (four corners in model
 * space, per-vertex colours and UVs, the outward normal, and the {@link Layer} that says which texture / render type
 * draws it). {@code ShopRenderers} (booster boxes) and {@code KitBoxDrawer} (kits, promos) only emit these quads, one
 * buffer per layer. Being pure, the selftest "models_22" builds them on the server and checks them (no NaN, inside
 * the product bounds, winding matches the normal).
 *
 * <p>Booster box (replaces the old tiled {@code box_print.png} look): a clean two-tone print (set colour to a darker
 * shade through vertex colours over a near-flat paper grain), a diagonal foil band, and a real panel layout. Front:
 * a framed "fan" of three packs (or the official photo), a set-name plate with a gold border and a drop shadow, a
 * series plate and a gold "36 BOOSTER PACKS" ribbon with folded tails. Sides: the pack art, a vertical name plate and,
 * on the right side, the barcode / age-rating block. Top: the lid with the art, a name plate, a series plate and a
 * starburst "36" seal. The lid has thickness, a rounded bevel (two segments per edge, mitred corners), a corrugated
 * rim, an inner lining, and a perforated "PULL HERE" tear strip on its front. Opened, the tray shows its inner walls,
 * corrugated top rim and folded dust flaps. The shrink wrap gets corner pinches and a heat-seal seam; the moving
 * specular sweep is built per frame ({@link #wrapSheen}).
 *
 * <p>TCG Pocket sets get a "digital crate" instead: a dark plinth with a glowing accent strip and a projector disc, a
 * translucent glass case with glowing edges and corner caps; the renderer adds the floating hologram of the pack.
 *
 * <p>Kits ({@code ProductKind.KIT}) are a tuck box (theme deck box) with a cover window showing the pack art, a name
 * plate, the tuck flap; opened tiers show the flap up and the deck inside. Promos ({@code ProductKind.PROMO}) are a
 * blister: a backing card with a hang hole, a card-back slab inside a clear plastic shell and a gold "PROMO" starburst.
 */
public final class BoxArt22 {
    private BoxArt22() {}

    /** Pack art proportions (width / height), same as Draw.PACK_RATIO / CardItemRenderer.PACK_RATIO. */
    public static final float PACK_RATIO = 0.56f;
    /** Card proportions (63 x 88 mm). */
    public static final float CARD_RATIO = 63f / 88f;

    /** 2.2.0: set by KitBoxDrawer.init() (client); read by the selftest. */
    public static volatile boolean kitDrawerRegistered;

    /** Which texture / render type draws a quad. */
    public enum Layer {
        /** tcgshop:textures/block/box_print.png (near-flat paper grain; the colour comes from the vertices). */
        PRINT,
        /** plain white (vanilla white concrete), vertex coloured. */
        WHITE,
        /** tcgshop:textures/block/box_foil_22.png (foil gradient rows, perforation rows, barcode rows). */
        FOIL,
        CARDBOARD,
        /** cardboard, no culling (inner walls seen from both sides). */
        CARDBOARD_NC,
        /** corrugated cardboard edge. */
        EDGE,
        /** the set's pack art. */
        ART,
        /** the official booster box photo (opt-in). */
        PHOTO,
        /** the API card back. */
        CARD_BACK,
        /** translucent shrink wrap / plastic / glass. */
        WRAP,
        /** translucent emissive white (glows, sheen). */
        GLOW;

        public boolean translucent() {
            return this == WRAP || this == GLOW;
        }
    }

    /** One quad: corners a b c d (already ordered counter-clockwise seen from the normal side). */
    public static final class Quad {
        public final Layer layer;
        /** x y z of a, b, c, d. */
        public final float[] p = new float[12];
        /** u v of a, b, c, d. */
        public final float[] uv = new float[8];
        /** ARGB of a, b, c, d. */
        public final int[] c = new int[4];
        public final float nx, ny, nz;

        Quad(Layer layer, float nx, float ny, float nz) {
            this.layer = layer;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
        }
    }

    /**
     * Where the renderer writes its texts, in model space (box centred at x = z = 0.5, front toward -Z). Each slot is
     * {centre x, centre y, centre z, max width, max height}; unused slots are null.
     */
    public static final class Layout {
        public float w, h, d, lidY, lidBottom, ov;
        public boolean photo, pocket;
        /** front name plate, front series plate, front ribbon, lid-front tear strip, top name plate, top series plate,
         *  top seal centre (width = diameter), side vertical plates (x0 side / x1 side), lid side centres (x0 / x1),
         *  pocket plinth pill, pocket plinth name. */
        public float[] frontName, frontSeries, ribbon, pull, topName, topSeries, seal, sideLeft, sideRight, lidLeft, lidRight,
                pocketPill, pocketName;
        /** 2.2.0: memo of the last {@link #wrapSheen} of this layout (same time + alpha = same quads, no allocation). */
        float sheenTime = Float.NaN;
        int sheenAlpha = -1;
        List<Quad> sheen;
    }

    /** A built box: body (static), lid (swings), inner (only drawn when open), wrap (sealed only). */
    public static final class Geo {
        public final List<Quad> body = new ArrayList<>(), lid = new ArrayList<>(), inner = new ArrayList<>(), wrap = new ArrayList<>();
        public final Layout layout = new Layout();

        public int size() {
            return body.size() + lid.size() + inner.size() + wrap.size();
        }
    }

    // ================================================================================================ colours

    public static int shade(int argb, float k) {
        int r = clamp((int) (((argb >> 16) & 0xFF) * k)), g = clamp((int) (((argb >> 8) & 0xFF) * k)), b = clamp((int) ((argb & 0xFF) * k));
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    public static int mix(int a, int b, float t) {
        int r = 0;
        for (int s = 0; s <= 24; s += 8) {
            int ca = (a >>> s) & 0xFF, cb = (b >>> s) & 0xFF;
            r |= clamp(Math.round(ca + (cb - ca) * t)) << s;
        }
        return r;
    }

    public static int lighten(int argb, float t) {
        return mix(argb, argb | 0x00FFFFFF, t);
    }

    public static int alpha(int argb, int a) {
        return (clamp(a) << 24) | (argb & 0xFFFFFF);
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }

    static final int GOLD = 0xFFE8B730, GOLD_LIGHT = 0xFFFFE08A, GOLD_DARK = 0xFF9A7414, PAPER = 0xFFF6F3EA, INK = 0xFF15151C;

    // ================================================================================================ builder core

    /** A face frame: origin, right and up vectors (unit) and the outward normal. */
    record F(float ox, float oy, float oz, float rx, float ry, float rz, float ux, float uy, float uz, float nx, float ny, float nz) {}

    private static final float OFF = 0.0009f;

    static void quad(List<Quad> out, Layer layer, float[] pts, float[] uv, int[] col, float nx, float ny, float nz) {
        Quad q = new Quad(layer, nx, ny, nz);
        float e1x = pts[3] - pts[0], e1y = pts[4] - pts[1], e1z = pts[5] - pts[2];
        float e2x = pts[6] - pts[0], e2y = pts[7] - pts[1], e2z = pts[8] - pts[2];
        float gx = e1y * e2z - e1z * e2y, gy = e1z * e2x - e1x * e2z, gz = e1x * e2y - e1y * e2x;
        if (gx * gx + gy * gy + gz * gz < 1e-14f) { // degenerate first triangle (a == b): use a c d
            float e3x = pts[9] - pts[0], e3y = pts[10] - pts[1], e3z = pts[11] - pts[2];
            gx = e2y * e3z - e2z * e3y;
            gy = e2z * e3x - e2x * e3z;
            gz = e2x * e3y - e2y * e3x;
        }
        int[] order = gx * nx + gy * ny + gz * nz >= 0 ? new int[]{0, 1, 2, 3} : new int[]{0, 3, 2, 1};
        for (int i = 0; i < 4; i++) {
            int k = order[i];
            q.p[i * 3] = pts[k * 3];
            q.p[i * 3 + 1] = pts[k * 3 + 1];
            q.p[i * 3 + 2] = pts[k * 3 + 2];
            q.uv[i * 2] = uv[k * 2];
            q.uv[i * 2 + 1] = uv[k * 2 + 1];
            q.c[i] = col[k];
        }
        out.add(q);
    }

    /** A polygon of four face-local points (s, t) lifted `off` along the normal. */
    static void poly(List<Quad> out, Layer layer, F f, float off, float[] st, float[] uv, int[] col) {
        float[] p = new float[12];
        for (int i = 0; i < 4; i++) {
            float s = st[i * 2], t = st[i * 2 + 1];
            p[i * 3] = f.ox + f.rx * s + f.ux * t + f.nx * off;
            p[i * 3 + 1] = f.oy + f.ry * s + f.uy * t + f.ny * off;
            p[i * 3 + 2] = f.oz + f.rz * s + f.uz * t + f.nz * off;
        }
        quad(out, layer, p, uv, col, f.nx, f.ny, f.nz);
    }

    /** Face-local rectangle with a vertical gradient (bottom, top colour). UV: u0 at the viewer's left, v0 at the top. */
    static void rect(List<Quad> out, Layer layer, F f, float off, float s0, float t0, float s1, float t1, int cb, int ct,
                     float u0, float v0, float u1, float v1) {
        poly(out, layer, f, off, new float[]{s0, t0, s0, t1, s1, t1, s1, t0}, new float[]{u0, v1, u0, v0, u1, v0, u1, v1}, new int[]{cb, ct, ct, cb});
    }

    static void rect(List<Quad> out, Layer layer, F f, float off, float s0, float t0, float s1, float t1, int cb, int ct) {
        rect(out, layer, f, off, s0, t0, s1, t1, cb, ct, 0, 0, 1, 1);
    }

    /** Paper-grain rectangle: the UVs repeat every 0.25 blocks. */
    static void print(List<Quad> out, F f, float off, float s0, float t0, float s1, float t1, int cb, int ct) {
        rect(out, Layer.PRINT, f, off, s0, t0, s1, t1, cb, ct, s0 * 4, -t1 * 4, s1 * 4, -t0 * 4);
    }

    /** A triangle (fourth corner = third). */
    static void tri(List<Quad> out, Layer layer, F f, float off, float s0, float t0, float s1, float t1, float s2, float t2, int col) {
        poly(out, layer, f, off, new float[]{s0, t0, s1, t1, s2, t2, s2, t2}, new float[]{0, 1, 0, 0, 1, 0, 1, 0}, new int[]{col, col, col, col});
    }

    /** Diagonal band across a face: bottom edge from (0, a0) to (w, a1), `bt` thick (foil gradient across the band). */
    static void band(List<Quad> out, F f, float off, float w, float a0, float a1, float bt, int tint, float vRow0, float vRow1) {
        poly(out, Layer.FOIL, f, off, new float[]{0, a0, 0, a0 + bt, w, a1 + bt, w, a1},
                new float[]{0, vRow0, 1, vRow0, 1, vRow1, 0, vRow1}, new int[]{lighten(tint, 0.15f), tint, tint, shade(tint, 0.92f)});
    }

    /** Pack art rectangle rotated by `deg` around its bottom centre (pivot). */
    static float[] packCorners(float ps, float pt, float pw, float ph, float deg) {
        double a = Math.toRadians(deg);
        float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
        float[] local = {-pw / 2, 0, -pw / 2, ph, pw / 2, ph, pw / 2, 0};
        float[] r = new float[8];
        for (int i = 0; i < 4; i++) {
            float x = local[i * 2], y = local[i * 2 + 1];
            r[i * 2] = ps + x * cs - y * sn;
            r[i * 2 + 1] = pt + x * sn + y * cs;
        }
        return r;
    }

    /** Framed picture: drop shadow, paper frame, then the caller draws the picture inside (returns the inner rect). */
    static float[] frame(List<Quad> out, F f, float off, float s0, float t0, float s1, float t1, float border, int shadow) {
        float sh = border * 0.9f;
        rect(out, Layer.WHITE, f, off, s0 + sh, t0 - sh, s1 + sh, t1 - sh, shadow, shadow);
        rect(out, Layer.WHITE, f, off + OFF, s0, t0, s1, t1, shade(PAPER, 0.9f), PAPER);
        return new float[]{s0 + border, t0 + border, s1 - border, t1 - border};
    }

    /** Ribbon with folded, notched tails (tails drop by `drop`). */
    static void ribbon(List<Quad> out, F f, float off, float s0, float t0, float s1, float t1, float tail, float drop) {
        float notch = tail * 0.55f, in = tail * 0.75f, mid;
        // tails behind (left then right)
        for (int side = 0; side < 2; side++) {
            float sIn = side == 0 ? s0 + in : s1 - in, sOut = side == 0 ? s0 - tail : s1 + tail, sNotch = side == 0 ? sOut + notch : sOut - notch;
            float b0 = t0 - drop, b1 = t1 - drop;
            mid = (b0 + b1) / 2;
            poly(out, Layer.WHITE, f, off, new float[]{sIn, mid, sIn, b1, sOut, b1, sNotch, mid}, new float[]{0, 1, 0, 0, 1, 0, 1, 1},
                    new int[]{GOLD_DARK, GOLD_DARK, shade(GOLD_DARK, 1.1f), GOLD_DARK});
            poly(out, Layer.WHITE, f, off, new float[]{sIn, b0, sIn, mid, sNotch, mid, sOut, b0}, new float[]{0, 1, 0, 0, 1, 0, 1, 1},
                    new int[]{shade(GOLD_DARK, 0.8f), GOLD_DARK, GOLD_DARK, shade(GOLD_DARK, 0.8f)});
            if (drop > 0) { // the fold: a dark triangle where the tail goes behind the ribbon
                float sEdge = side == 0 ? s0 : s1;
                tri(out, Layer.WHITE, f, off + OFF, sEdge, t0, sIn, t0, sIn, t0 - drop, shade(GOLD_DARK, 0.55f));
            }
        }
        rect(out, Layer.WHITE, f, off + OFF * 2, s0, t0, s1, t1, GOLD, GOLD_LIGHT);
        float line = (t1 - t0) * 0.08f; // two thin embossed lines
        rect(out, Layer.WHITE, f, off + OFF * 3, s0, t1 - line * 2.2f, s1, t1 - line * 1.4f, GOLD_DARK, GOLD_DARK);
        rect(out, Layer.WHITE, f, off + OFF * 3, s0, t0 + line * 1.4f, s1, t0 + line * 2.2f, GOLD_DARK, GOLD_DARK);
    }

    /** Starburst seal: `points` spikes, kites from the centre. */
    static void starburst(List<Quad> out, Layer layer, F f, float off, float cs, float ct, float rOut, float rIn, int points, int inner, int outer) {
        for (int i = 0; i < points; i++) {
            double a0 = Math.PI * 2 * (i - 0.5) / points, a1 = Math.PI * 2 * i / points, a2 = Math.PI * 2 * (i + 0.5) / points;
            poly(out, layer, f, off, new float[]{cs, ct,
                            cs + (float) Math.cos(a0) * rIn, ct + (float) Math.sin(a0) * rIn,
                            cs + (float) Math.cos(a1) * rOut, ct + (float) Math.sin(a1) * rOut,
                            cs + (float) Math.cos(a2) * rIn, ct + (float) Math.sin(a2) * rIn},
                    new float[]{0.5f, 0.5f, 0, 0, 1, 0, 1, 1}, new int[]{inner, mix(inner, outer, 0.6f), outer, mix(inner, outer, 0.6f)});
        }
    }

    /** Regular polygon disc (`n` triangles from the centre; centre colour inner, rim colour outer). */
    static void disc(List<Quad> out, Layer layer, F f, float off, float cs, float ct, float r, int n, int inner, int outer) {
        for (int i = 0; i < n; i++) {
            double a0 = Math.PI * 2 * i / n, a1 = Math.PI * 2 * (i + 1) / n;
            float s0 = cs + (float) Math.cos(a0) * r, t0 = ct + (float) Math.sin(a0) * r, s1 = cs + (float) Math.cos(a1) * r, t1 = ct + (float) Math.sin(a1) * r;
            poly(out, layer, f, off, new float[]{cs, ct, s0, t0, s1, t1, s1, t1}, new float[]{0.5f, 0.5f, 0, 0, 1, 0, 1, 0}, new int[]{inner, outer, outer, outer});
        }
    }

    /** Axis-aligned cuboid, six faces, one colour per face direction (top, sides, bottom). */
    static void cuboid(List<Quad> out, Layer layer, float x0, float y0, float z0, float x1, float y1, float z1, int top, int side, int bottom) {
        F fr = new F(x1, y0, z0, -1, 0, 0, 0, 1, 0, 0, 0, -1), bk = new F(x0, y0, z1, 1, 0, 0, 0, 1, 0, 0, 0, 1);
        F lf = new F(x0, y0, z0, 0, 0, 1, 0, 1, 0, -1, 0, 0), rt = new F(x1, y0, z1, 0, 0, -1, 0, 1, 0, 1, 0, 0);
        F tp = new F(x1, y1, z0, -1, 0, 0, 0, 0, 1, 0, 1, 0), bt = new F(x0, y0, z0, 1, 0, 0, 0, 0, 1, 0, -1, 0);
        float w = x1 - x0, h = y1 - y0, d = z1 - z0;
        rect(out, layer, fr, 0, 0, 0, w, h, side, side);
        rect(out, layer, bk, 0, 0, 0, w, h, shade(side, 0.8f), shade(side, 0.8f));
        rect(out, layer, lf, 0, 0, 0, d, h, shade(side, 0.9f), shade(side, 0.9f));
        rect(out, layer, rt, 0, 0, 0, d, h, shade(side, 0.9f), shade(side, 0.9f));
        rect(out, layer, tp, 0, 0, 0, w, d, top, top);
        rect(out, layer, bt, 0, 0, 0, w, d, bottom, bottom);
    }

    // ================================================================================================ booster box

    private static int cacheGen = Integer.MIN_VALUE;

    /** 2.2.0: cache key without string building (sizes as raw float bits). */
    private record BoxKey(String set, int w, int h, int d, boolean photo, int aspect, boolean pocket) {}

    private static final Map<BoxKey, Geo> CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<BoxKey, Geo> e) {
            return size() > 96;
        }
    };

    /** Cached {@link #box} (key = set + sizes + photo + pocket; `gen` = RenderCaches.gen(), a new value clears it). */
    public static Geo boxCached(String set, int col, float w, float h, float d, boolean photo, float photoAspect, boolean pocket,
                                int accent, int accent2, int gen) {
        if (gen != cacheGen) {
            CACHE.clear();
            cacheGen = gen;
        }
        // 2.2.0: a record key (no float-to-string per call)
        BoxKey key = new BoxKey(set, Float.floatToIntBits(w), Float.floatToIntBits(h), Float.floatToIntBits(d), photo,
                Float.floatToIntBits(photoAspect), pocket);
        Geo g = CACHE.get(key);
        if (g == null) CACHE.put(key, g = box(col, w, h, d, photo, photoAspect, pocket, accent, accent2));
        return g;
    }

    /**
     * Builds a booster box centred at (0.5, 0, 0.5), front toward -Z, `w` x `h` x `d` blocks, printed in `col`.
     * photo: the official photo replaces the front art panel (photoAspect = width / height). pocket: digital crate.
     */
    public static Geo box(int col, float w, float h, float d, boolean photo, float photoAspect, boolean pocket, int accent, int accent2) {
        Geo g = new Geo();
        Layout L = g.layout;
        L.w = w;
        L.h = h;
        L.d = d;
        L.photo = photo && !pocket;
        L.pocket = pocket;
        L.ov = Math.max(0.006f, w * 0.012f);
        L.lidY = h * 0.72f;
        L.lidBottom = L.lidY - h * 0.02f;
        col |= 0xFF000000;
        if (pocket) crate(g, col, accent, accent2);
        else {
            tray(g, col, photoAspect);
            lid(g, col);
            inner(g);
            wrap(g);
        }
        for (List<Quad> l : List.of(g.body, g.lid, g.inner, g.wrap)) byLayer(l);
        return g;
    }

    /**
     * 2.2.0: a GUI-slot copy of a product with fewer render types (GuiGraphics flushes every item, so each layer is one
     * draw call per slot): plain-white parts use the near-flat print texture, no-cull cardboard is culled (a slot only
     * shows the front three-quarter view) and the faint glows are left out. Sorted by layer.
     */
    public static List<Quad> forGui(List<Quad> in) {
        List<Quad> out = new ArrayList<>(in.size());
        for (Quad q : in) {
            Layer l = switch (q.layer) {
                case WHITE -> Layer.PRINT;
                case CARDBOARD_NC -> Layer.CARDBOARD;
                case GLOW -> null;
                default -> q.layer;
            };
            if (l == null) continue;
            if (l == q.layer) {
                out.add(q);
                continue;
            }
            Quad c = new Quad(l, q.nx, q.ny, q.nz);
            System.arraycopy(q.p, 0, c.p, 0, 12);
            System.arraycopy(q.uv, 0, c.uv, 0, 8);
            System.arraycopy(q.c, 0, c.c, 0, 4);
            out.add(c);
        }
        return byLayer(out);
    }

    /** Stable sort by layer: the emitter then asks for each buffer once per list. */
    static List<Quad> byLayer(List<Quad> l) {
        l.sort(java.util.Comparator.comparingInt(q -> q.layer.ordinal()));
        return l;
    }

    private static void tray(Geo g, int col, float photoAspect) {
        Layout L = g.layout;
        float w = L.w, h = L.h, d = L.d, x0 = 0.5f - w / 2, x1 = 0.5f + w / 2, z0 = 0.5f - d / 2, z1 = 0.5f + d / 2;
        float lidY = L.lidY, Ly = L.lidBottom;
        List<Quad> o = g.body;
        int deep = shade(col, 0.34f), dark = shade(col, 0.55f), mid = shade(col, 0.8f), lite = lighten(col, 0.18f);
        F front = new F(x1, 0, z0, -1, 0, 0, 0, 1, 0, 0, 0, -1), back = new F(x0, 0, z1, 1, 0, 0, 0, 1, 0, 0, 0, 1);
        F left = new F(x0, 0, z0, 0, 0, 1, 0, 1, 0, -1, 0, 0), right = new F(x1, 0, z1, 0, 0, -1, 0, 1, 0, 1, 0, 0);
        F bottom = new F(x0, 0, z0, 1, 0, 0, 0, 0, 1, 0, -1, 0);

        // --- base print: clean two-tone gradient (darker at the bottom), no tiled pattern
        print(o, front, 0, 0, 0, w, lidY, dark, lite);
        print(o, back, 0, 0, 0, w, lidY, shade(dark, 0.85f), shade(col, 0.9f));
        print(o, left, 0, 0, 0, d, lidY, shade(dark, 0.9f), shade(lite, 0.92f));
        print(o, right, 0, 0, 0, d, lidY, shade(dark, 0.9f), shade(lite, 0.92f));
        rect(o, Layer.CARDBOARD, bottom, 0, 0, 0, w, d, 0xFFFFFFFF, 0xFFFFFFFF, 0, 0, w * 2, d * 2);

        // --- front
        band(o, front, OFF, w, 0.12f * Ly, 0.62f * Ly, 0.22f * Ly, lighten(col, 0.45f), 0.02f, 0.48f);
        band(o, front, OFF, w, 0.38f * Ly, 0.88f * Ly, 0.05f * Ly, lighten(col, 0.7f), 0.02f, 0.48f);
        rect(o, Layer.WHITE, front, OFF * 2, 0, 0, w, 0.1f * Ly, shade(deep, 0.8f), deep); // bottom strip
        rect(o, Layer.WHITE, front, OFF * 3, 0, 0.1f * Ly, w, 0.1f * Ly + h * 0.01f, GOLD, GOLD_LIGHT); // pinstripe
        float crease = w * 0.006f; // folded corners
        rect(o, Layer.WHITE, front, OFF * 2, 0, 0.1f * Ly + h * 0.012f, crease, lidY, shade(col, 0.62f), shade(col, 0.7f));
        rect(o, Layer.WHITE, front, OFF * 2, w - crease, 0.1f * Ly + h * 0.012f, w, lidY, shade(col, 0.62f), shade(col, 0.7f));
        if (L.photo) {
            float pw = w * 0.86f, ph = 0.8f * Ly, qw = pw, qh = pw / Math.max(0.2f, photoAspect);
            if (qh > ph) { qh = ph; qw = ph * photoAspect; }
            float qs = (w - qw) / 2, qt = 0.14f * Ly + (ph - qh) / 2;
            float[] in = frame(o, front, OFF * 3, qs - 0.01f, qt - 0.01f, qs + qw + 0.01f, qt + qh + 0.01f, 0.01f, shade(col, 0.22f));
            rect(o, Layer.PHOTO, front, OFF * 5, in[0], in[1], in[2], in[3], 0xFFFFFFFF, 0xFFFFFFFF);
            ribbon(o, front, OFF * 4, 0.3f * w, 0.012f * Ly, 0.7f * w, 0.1f * Ly, 0.035f * w, 0);
            L.ribbon = slot(front, 0.5f * w, 0.056f * Ly, 0.36f * w, 0.07f * Ly);
        } else {
            // framed fan of three packs
            float[] in = frame(o, front, OFF * 3, 0.05f * w, 0.16f * Ly, 0.47f * w, 0.94f * Ly, 0.012f, shade(col, 0.22f));
            rect(o, Layer.WHITE, front, OFF * 5, in[0], in[1], in[2], in[3], deep, mid);
            // rays behind the packs
            float rc = (in[0] + in[2]) / 2, rt = in[1] + (in[3] - in[1]) * 0.45f;
            starburst(o, Layer.WHITE, front, OFF * 6, rc, rt, Math.min(in[2] - in[0], in[3] - in[1]) * 0.48f, 0.006f, 10, lighten(col, 0.35f), mid);
            fan(o, front, OFF * 7, in);
            // name plate with a gold border and a drop shadow
            plate(o, front, OFF * 3, 0.52f * w, 0.6f * Ly, 0.96f * w, 0.8f * Ly, deep, shade(col, 0.5f));
            L.frontName = slot(front, 0.74f * w, 0.7f * Ly, 0.4f * w, 0.15f * Ly);
            // series plate
            rect(o, Layer.WHITE, front, OFF * 3, 0.6f * w, 0.455f * Ly, 0.88f * w, 0.555f * Ly, deep, deep);
            rect(o, Layer.WHITE, front, OFF * 4, 0.6f * w + 0.004f, 0.455f * Ly + 0.004f, 0.88f * w - 0.004f, 0.555f * Ly - 0.004f,
                    lighten(col, 0.72f), lighten(col, 0.88f));
            L.frontSeries = slot(front, 0.74f * w, 0.505f * Ly, 0.26f * w, 0.07f * Ly);
            // "36 BOOSTER PACKS" ribbon
            ribbon(o, front, OFF * 3, 0.55f * w, 0.2f * Ly, 0.93f * w, 0.35f * Ly, 0.04f * w, 0.035f * Ly);
            L.ribbon = slot(front, 0.74f * w, 0.275f * Ly, 0.34f * w, 0.1f * Ly);
        }

        // --- sides: pack art, vertical name plate; barcode + age rating on the right side
        for (int side = 0; side < 2; side++) {
            F f = side == 0 ? left : right;
            band(o, f, OFF, d, 0.1f * Ly, 0.55f * Ly, 0.18f * Ly, lighten(col, 0.45f), 0.02f, 0.48f);
            rect(o, Layer.WHITE, f, OFF * 2, 0, 0, d, 0.1f * Ly, shade(deep, 0.8f), deep);
            rect(o, Layer.WHITE, f, OFF * 3, 0, 0.1f * Ly, d, 0.1f * Ly + h * 0.01f, GOLD, GOLD_LIGHT);
            float aw = Math.min(0.36f * d, 0.55f * Ly * PACK_RATIO), ah = aw / PACK_RATIO, as = 0.1f * d, at = 0.3f * Ly;
            float[] in = frame(o, f, OFF * 3, as - 0.008f, at - 0.008f, as + aw + 0.008f, at + ah + 0.008f, 0.008f, shade(col, 0.22f));
            rect(o, Layer.ART, f, OFF * 5, in[0], in[1], in[2], in[3], 0xFFFFFFFF, 0xFFFFFFFF);
            float ps0 = 0.6f * d, ps1 = 0.88f * d, pt0 = 0.26f * Ly, pt1 = 0.96f * Ly;
            plate(o, f, OFF * 3, ps0, pt0, ps1, pt1, deep, shade(col, 0.5f));
            float[] s = slot(f, (ps0 + ps1) / 2, (pt0 + pt1) / 2, pt1 - pt0 - 0.02f, ps1 - ps0 - 0.012f);
            if (side == 0) L.sideLeft = s;
            else {
                L.sideRight = s;
                float bs0 = 0.52f * d, bs1 = 0.93f * d, bh = (bs1 - bs0) / 7.5f, bt0 = 0.13f * Ly;
                rect(o, Layer.WHITE, f, OFF * 3, bs0 - 0.006f, bt0 - 0.006f, bs1 + 0.006f, bt0 + bh + 0.006f, PAPER, PAPER);
                rect(o, Layer.FOIL, f, OFF * 4, bs0, bt0, bs1, bt0 + bh, 0xFFFFFFFF, 0xFFFFFFFF, 0, 24.5f / 32f, 1, 31.5f / 32f);
            }
        }

        // --- back: info panel with "text" lines and a small pack picture
        band(o, back, OFF, w, 0.1f * Ly, 0.55f * Ly, 0.2f * Ly, lighten(col, 0.4f), 0.02f, 0.48f);
        rect(o, Layer.WHITE, back, OFF * 2, 0, 0, w, 0.1f * Ly, shade(deep, 0.8f), deep);
        rect(o, Layer.WHITE, back, OFF * 3, 0, 0.1f * Ly, w, 0.1f * Ly + h * 0.01f, GOLD, GOLD_LIGHT);
        rect(o, Layer.WHITE, back, OFF * 3, 0.08f * w, 0.2f * Ly, 0.6f * w, 0.86f * Ly, shade(col, 0.3f), shade(col, 0.3f));
        rect(o, Layer.WHITE, back, OFF * 4, 0.08f * w + 0.006f, 0.2f * Ly + 0.006f, 0.6f * w - 0.006f, 0.86f * Ly - 0.006f, lighten(col, 0.8f), lighten(col, 0.9f));
        for (int i = 0; i < 6; i++) {
            float lt = 0.74f * Ly - i * 0.085f * Ly, len = (i == 0 ? 0.36f : i % 3 == 2 ? 0.28f : 0.44f) * w;
            rect(o, Layer.WHITE, back, OFF * 5, 0.12f * w, lt, 0.12f * w + len, lt + 0.022f * Ly, shade(col, 0.4f), shade(col, 0.4f));
        }
        float aw = Math.min(0.24f * w, 0.62f * Ly * PACK_RATIO), ah = aw / PACK_RATIO;
        float[] in = frame(o, back, OFF * 3, 0.7f * w, 0.22f * Ly, 0.7f * w + aw, 0.22f * Ly + ah, 0.008f, shade(col, 0.22f));
        rect(o, Layer.ART, back, OFF * 5, in[0], in[1], in[2], in[3], 0xFFFFFFFF, 0xFFFFFFFF);
    }

    /** Plate with a gold border and a drop shadow. */
    private static void plate(List<Quad> o, F f, float off, float s0, float t0, float s1, float t1, int fill, int fillTop) {
        float b = 0.006f;
        rect(o, Layer.WHITE, f, off - OFF, s0 + b * 1.4f, t0 - b * 1.6f, s1 + b * 1.4f, t1 - b * 1.6f, 0xFF101014, 0xFF101014);
        rect(o, Layer.WHITE, f, off, s0, t0, s1, t1, GOLD_DARK, GOLD_LIGHT);
        rect(o, Layer.WHITE, f, off + OFF, s0 + b, t0 + b, s1 - b, t1 - b, fill, fillTop);
    }

    /** Three packs fanned out inside the rect (centre one in front), shrunk until every corner fits. */
    private static void fan(List<Quad> o, F f, float off, float[] in) {
        float iw = in[2] - in[0], ih = in[3] - in[1], cs = (in[0] + in[2]) / 2;
        float ph = ih * 0.86f;
        float[][] packs = null;
        for (int tries = 0; tries < 40; tries++) {
            float pw = ph * PACK_RATIO, base = in[1] + ih * 0.04f + pw * 0.14f; // the side packs dip by ~0.12 pw when tilted
            packs = new float[][]{
                    packCorners(cs - pw * 0.55f, base - ih * 0.01f, pw * 0.9f, ph * 0.9f, 15),
                    packCorners(cs + pw * 0.55f, base - ih * 0.01f, pw * 0.9f, ph * 0.9f, -15),
                    packCorners(cs, base, pw, ph, 0)};
            boolean fits = true;
            for (float[] p : packs)
                for (int i = 0; i < 4; i++)
                    if (p[i * 2] < in[0] + iw * 0.03f || p[i * 2] > in[2] - iw * 0.03f || p[i * 2 + 1] < in[1] + ih * 0.02f || p[i * 2 + 1] > in[3] - ih * 0.02f)
                        fits = false;
            if (fits) break;
            ph *= 0.95f;
        }
        int dim = 0xFFC8C8C8;
        for (int i = 0; i < 3; i++)
            poly(o, Layer.ART, f, off + OFF * i, packs[i], new float[]{0, 1, 0, 0, 1, 0, 1, 1},
                    i < 2 ? new int[]{dim, dim, dim, dim} : new int[]{0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF});
    }

    /** Text slot in model space: centre of the face-local point (s, t) lifted above the decals. */
    private static float[] slot(F f, float s, float t, float maxW, float maxH) {
        float off = OFF * 12;
        return new float[]{f.ox + f.rx * s + f.ux * t + f.nx * off, f.oy + f.ry * s + f.uy * t + f.ny * off, f.oz + f.rz * s + f.uz * t + f.nz * off, maxW, maxH};
    }

    private static void lid(Geo g, int col) {
        Layout L = g.layout;
        float w = L.w, h = L.h, d = L.d, ov = L.ov;
        float X0 = 0.5f - w / 2 - ov, X1 = 0.5f + w / 2 + ov, Z0 = 0.5f - d / 2 - ov, Z1 = 0.5f + d / 2 + ov, Y0 = L.lidBottom, Y1 = h;
        float W = X1 - X0, D = Z1 - Z0, LH = Y1 - Y0, r = Math.min(0.022f, LH * 0.18f);
        List<Quad> o = g.lid;
        int wallLo = shade(col, 0.74f), wallHi = shade(col, 0.92f), top = lighten(col, 0.08f), deep = shade(col, 0.34f);
        F front = new F(X1, Y0, Z0, -1, 0, 0, 0, 1, 0, 0, 0, -1), back = new F(X0, Y0, Z1, 1, 0, 0, 0, 1, 0, 0, 0, 1);
        F left = new F(X0, Y0, Z0, 0, 0, 1, 0, 1, 0, -1, 0, 0), right = new F(X1, Y0, Z1, 0, 0, -1, 0, 1, 0, 1, 0, 0);
        print(o, front, 0, 0, 0, W, LH - r, wallLo, wallHi);
        print(o, back, 0, 0, 0, W, LH - r, shade(wallLo, 0.85f), shade(wallHi, 0.85f));
        print(o, left, 0, 0, 0, D, LH - r, shade(wallLo, 0.9f), shade(wallHi, 0.9f));
        print(o, right, 0, 0, 0, D, LH - r, shade(wallLo, 0.9f), shade(wallHi, 0.9f));

        // --- rounded bevel: rings at 0, 45 and 90 degrees, two mitred segments per edge
        float[] ins = {0, r * (1 - (float) Math.cos(Math.PI / 4)), r}, ys = {Y1 - r, Y1 - r + r * (float) Math.sin(Math.PI / 4), Y1};
        int[] cols = {wallHi, mix(wallHi, top, 0.6f), top};
        for (int k = 0; k < 2; k++) {
            float i0 = ins[k], i1 = ins[k + 1], y0 = ys[k], y1 = ys[k + 1];
            double phi = Math.PI / 8 + k * Math.PI / 4;
            float ny = (float) Math.sin(phi), nh = (float) Math.cos(phi);
            int c0 = cols[k], c1 = cols[k + 1];
            float[] uv = {0, 1, 0, 0, 1, 0, 1, 1};
            // front (-Z), back (+Z), left (-X), right (+X)
            quad(o, Layer.PRINT, new float[]{X0 + i0, y0, Z0 + i0, X0 + i1, y1, Z0 + i1, X1 - i1, y1, Z0 + i1, X1 - i0, y0, Z0 + i0}, uv, new int[]{c0, c1, c1, c0}, 0, ny, -nh);
            quad(o, Layer.PRINT, new float[]{X1 - i0, y0, Z1 - i0, X1 - i1, y1, Z1 - i1, X0 + i1, y1, Z1 - i1, X0 + i0, y0, Z1 - i0}, uv,
                    new int[]{shade(c0, 0.85f), shade(c1, 0.85f), shade(c1, 0.85f), shade(c0, 0.85f)}, 0, ny, nh);
            quad(o, Layer.PRINT, new float[]{X0 + i0, y0, Z1 - i0, X0 + i1, y1, Z1 - i1, X0 + i1, y1, Z0 + i1, X0 + i0, y0, Z0 + i0}, uv,
                    new int[]{shade(c0, 0.9f), shade(c1, 0.9f), shade(c1, 0.9f), shade(c0, 0.9f)}, -nh, ny, 0);
            quad(o, Layer.PRINT, new float[]{X1 - i0, y0, Z0 + i0, X1 - i1, y1, Z0 + i1, X1 - i1, y1, Z1 - i1, X1 - i0, y0, Z1 - i0}, uv,
                    new int[]{shade(c0, 0.9f), shade(c1, 0.9f), shade(c1, 0.9f), shade(c0, 0.9f)}, nh, ny, 0);
        }

        // --- top
        float TW = W - 2 * r, TD = D - 2 * r;
        F tp = new F(X1 - r, Y1, Z0 + r, -1, 0, 0, 0, 0, 1, 0, 1, 0);
        print(o, tp, 0, 0, 0, TW, TD, lighten(col, 0.16f), shade(col, 0.94f));
        band(o, tp, OFF, TW, 0.08f * TD, 0.52f * TD, 0.24f * TD, lighten(col, 0.45f), 0.02f, 0.48f);
        band(o, tp, OFF, TW, 0.36f * TD, 0.8f * TD, 0.05f * TD, lighten(col, 0.7f), 0.02f, 0.48f);
        float cl = 0.0035f, ci = 0.018f; // fold creases along the top edges
        int cr = shade(col, 0.66f);
        rect(o, Layer.WHITE, tp, OFF * 2, ci, ci, TW - ci, ci + cl, cr, cr);
        rect(o, Layer.WHITE, tp, OFF * 2, ci, TD - ci - cl, TW - ci, TD - ci, cr, cr);
        rect(o, Layer.WHITE, tp, OFF * 2, ci, ci, ci + cl, TD - ci, cr, cr);
        rect(o, Layer.WHITE, tp, OFF * 2, TW - ci - cl, ci, TW - ci, TD - ci, cr, cr);
        float ah = 0.74f * TD, aw = ah * PACK_RATIO, as = 0.08f * TW, at = 0.13f * TD;
        float[] in = frame(o, tp, OFF * 3, as - 0.01f, at - 0.01f, as + aw + 0.01f, at + ah + 0.01f, 0.01f, shade(col, 0.22f));
        rect(o, Layer.ART, tp, OFF * 5, in[0], in[1], in[2], in[3], 0xFFFFFFFF, 0xFFFFFFFF);
        plate(o, tp, OFF * 3, 0.45f * TW, 0.52f * TD, 0.95f * TW, 0.76f * TD, deep, shade(col, 0.5f));
        L.topName = slot(tp, 0.7f * TW, 0.64f * TD, 0.46f * TW, 0.18f * TD);
        rect(o, Layer.WHITE, tp, OFF * 3, 0.54f * TW, 0.3f * TD, 0.86f * TW, 0.42f * TD, deep, deep);
        rect(o, Layer.WHITE, tp, OFF * 4, 0.54f * TW + 0.004f, 0.3f * TD + 0.004f, 0.86f * TW - 0.004f, 0.42f * TD - 0.004f, lighten(col, 0.72f), lighten(col, 0.88f));
        L.topSeries = slot(tp, 0.7f * TW, 0.36f * TD, 0.3f * TW, 0.08f * TD);
        float sr = Math.min(0.085f * TD, 0.06f * TW), ss = as + aw - sr * 0.2f, st = at + ah - sr * 0.4f;
        starburst(o, Layer.WHITE, tp, OFF * 7, ss, st, sr, sr * 0.8f, 16, GOLD_LIGHT, GOLD);
        disc(o, Layer.WHITE, tp, OFF * 8, ss, st, sr * 0.62f, 16, 0xFFFFF4C8, GOLD_LIGHT);
        L.seal = slot(tp, ss, st, sr * 1.1f, sr * 0.7f);

        // --- lid front: pinstripe, perforated tear strip, finger notch
        rect(o, Layer.WHITE, front, OFF, 0, 0.1f * LH, W, 0.13f * LH, GOLD, GOLD_LIGHT);
        float ps0 = 0.03f * W, ps1 = 0.97f * W, pt0 = 0.38f * LH, pt1 = 0.74f * LH, dash = 0.016f, period = 0.035f;
        rect(o, Layer.WHITE, front, OFF, ps0, pt0, ps1, pt1, lighten(col, 0.3f), lighten(col, 0.42f));
        float du = (ps1 - ps0) / period;
        rect(o, Layer.FOIL, front, OFF * 2, ps0, pt1 - dash / 2, ps1, pt1 + dash / 2, 0xFFFFFFFF, 0xFFFFFFFF, 0, 16.5f / 32f, du, 23.5f / 32f);
        rect(o, Layer.FOIL, front, OFF * 2, ps0, pt0 - dash / 2, ps1, pt0 + dash / 2, 0xFFFFFFFF, 0xFFFFFFFF, 0, 16.5f / 32f, du, 23.5f / 32f);
        L.pull = slot(front, W / 2, (pt0 + pt1) / 2, (ps1 - ps0) * 0.9f, (pt1 - pt0) * 0.62f);
        float nw = W * 0.12f;
        poly(o, Layer.WHITE, front, OFF * 2, new float[]{W / 2 - nw / 2, 0, W / 2 - nw / 3, 0.26f * LH, W / 2 + nw / 3, 0.26f * LH, W / 2 + nw / 2, 0},
                new float[]{0, 1, 0, 0, 1, 0, 1, 1}, new int[]{shade(col, 0.3f), shade(col, 0.42f), shade(col, 0.42f), shade(col, 0.3f)});
        // lid sides / back: pinstripe; side name slots
        rect(o, Layer.WHITE, left, OFF, 0, 0.1f * LH, D, 0.13f * LH, GOLD, GOLD_LIGHT);
        rect(o, Layer.WHITE, right, OFF, 0, 0.1f * LH, D, 0.13f * LH, GOLD, GOLD_LIGHT);
        rect(o, Layer.WHITE, back, OFF, 0, 0.1f * LH, W, 0.13f * LH, GOLD, GOLD_LIGHT);
        L.lidLeft = slot(left, D / 2, 0.55f * LH, D * 0.9f, LH * 0.45f);
        L.lidRight = slot(right, D / 2, 0.55f * LH, D * 0.9f, LH * 0.45f);

        // --- inside of the lid (seen when it swings open): lining walls, ceiling, corrugated rim
        float t = 0.006f, yi = Y1 - 0.004f;
        float[] uvc = {0, 1, 0, 0, 1, 0, 1, 1};
        int lining = 0xFFB89268;
        quad(o, Layer.CARDBOARD_NC, new float[]{X0 + t, Y0, Z0 + t, X0 + t, yi, Z0 + t, X1 - t, yi, Z0 + t, X1 - t, Y0, Z0 + t}, uvc, new int[]{lining, lining, lining, lining}, 0, 0, 1);
        quad(o, Layer.CARDBOARD_NC, new float[]{X0 + t, Y0, Z1 - t, X0 + t, yi, Z1 - t, X1 - t, yi, Z1 - t, X1 - t, Y0, Z1 - t}, uvc, new int[]{lining, lining, lining, lining}, 0, 0, -1);
        quad(o, Layer.CARDBOARD_NC, new float[]{X0 + t, Y0, Z0 + t, X0 + t, yi, Z0 + t, X0 + t, yi, Z1 - t, X0 + t, Y0, Z1 - t}, uvc, new int[]{lining, lining, lining, lining}, 1, 0, 0);
        quad(o, Layer.CARDBOARD_NC, new float[]{X1 - t, Y0, Z0 + t, X1 - t, yi, Z0 + t, X1 - t, yi, Z1 - t, X1 - t, Y0, Z1 - t}, uvc, new int[]{lining, lining, lining, lining}, -1, 0, 0);
        quad(o, Layer.CARDBOARD, new float[]{X0 + t, yi, Z0 + t, X1 - t, yi, Z0 + t, X1 - t, yi, Z1 - t, X0 + t, yi, Z1 - t},
                new float[]{0, 0, W * 2, 0, W * 2, D * 2, 0, D * 2}, new int[]{0xFFC09A70, 0xFFC09A70, 0xFFC09A70, 0xFFC09A70}, 0, -1, 0);
        int rim = 0xFFE0E0E0;
        int[] rc = {rim, rim, rim, rim};
        quad(o, Layer.EDGE, new float[]{X0, Y0, Z0, X1, Y0, Z0, X1 - t, Y0, Z0 + t, X0 + t, Y0, Z0 + t}, new float[]{0, 0, W / 0.08f, 0, W / 0.08f, 0.2f, 0, 0.2f}, rc, 0, -1, 0);
        quad(o, Layer.EDGE, new float[]{X0, Y0, Z1, X0 + t, Y0, Z1 - t, X1 - t, Y0, Z1 - t, X1, Y0, Z1}, new float[]{0, 0, 0, 0.2f, W / 0.08f, 0.2f, W / 0.08f, 0}, rc, 0, -1, 0);
        quad(o, Layer.EDGE, new float[]{X0, Y0, Z0, X0 + t, Y0, Z0 + t, X0 + t, Y0, Z1 - t, X0, Y0, Z1}, new float[]{0, 0, 0, 0.2f, D / 0.08f, 0.2f, D / 0.08f, 0}, rc, 0, -1, 0);
        quad(o, Layer.EDGE, new float[]{X1, Y0, Z0, X1, Y0, Z1, X1 - t, Y0, Z1 - t, X1 - t, Y0, Z0 + t}, new float[]{0, 0, D / 0.08f, 0, D / 0.08f, 0.2f, 0, 0.2f}, rc, 0, -1, 0);
    }

    /** Open tray: inner walls, floor, corrugated top rim, folded dust flaps. */
    private static void inner(Geo g) {
        Layout L = g.layout;
        float w = L.w, d = L.d, x0 = 0.5f - w / 2, x1 = 0.5f + w / 2, z0 = 0.5f - d / 2, z1 = 0.5f + d / 2, top = L.lidY, in = 0.012f;
        List<Quad> o = g.inner;
        int inn = 0xFFB08A60;
        int[] c = {inn, inn, inn, inn}, c2 = {shade(inn, 0.85f), shade(inn, 0.85f), shade(inn, 0.85f), shade(inn, 0.85f)};
        float bw = w * 2, bh = top * 2, bd = d * 2;
        quad(o, Layer.CARDBOARD_NC, new float[]{x0 + in, 0.01f, z0 + in, x0 + in, top, z0 + in, x1 - in, top, z0 + in, x1 - in, 0.01f, z0 + in}, new float[]{0, bh, 0, 0, bw, 0, bw, bh}, c, 0, 0, 1);
        quad(o, Layer.CARDBOARD_NC, new float[]{x0 + in, 0.01f, z1 - in, x0 + in, top, z1 - in, x1 - in, top, z1 - in, x1 - in, 0.01f, z1 - in}, new float[]{0, bh, 0, 0, bw, 0, bw, bh}, c2, 0, 0, -1);
        quad(o, Layer.CARDBOARD_NC, new float[]{x0 + in, 0.01f, z0 + in, x0 + in, top, z0 + in, x0 + in, top, z1 - in, x0 + in, 0.01f, z1 - in}, new float[]{0, bh, 0, 0, bd, 0, bd, bh}, c2, 1, 0, 0);
        quad(o, Layer.CARDBOARD_NC, new float[]{x1 - in, 0.01f, z0 + in, x1 - in, top, z0 + in, x1 - in, top, z1 - in, x1 - in, 0.01f, z1 - in}, new float[]{0, bh, 0, 0, bd, 0, bd, bh}, c2, -1, 0, 0);
        quad(o, Layer.CARDBOARD, new float[]{x0 + in, 0.012f, z0 + in, x1 - in, 0.012f, z0 + in, x1 - in, 0.012f, z1 - in, x0 + in, 0.012f, z1 - in},
                new float[]{0, 0, bw, 0, bw, bd, 0, bd}, new int[]{0xFF9C7A52, 0xFF9C7A52, 0xFF9C7A52, 0xFF9C7A52}, 0, 1, 0);
        int rim = 0xFFE8E8E8;
        int[] rc = {rim, rim, rim, rim};
        float[] ruv = {0, 0, w / 0.08f, 0, w / 0.08f, 0.2f, 0, 0.2f}, ruvd = {0, 0, d / 0.08f, 0, d / 0.08f, 0.2f, 0, 0.2f};
        quad(o, Layer.EDGE, new float[]{x0, top, z0, x1, top, z0, x1 - in, top, z0 + in, x0 + in, top, z0 + in}, ruv, rc, 0, 1, 0);
        quad(o, Layer.EDGE, new float[]{x1, top, z1, x0, top, z1, x0 + in, top, z1 - in, x1 - in, top, z1 - in}, ruv, rc, 0, 1, 0);
        quad(o, Layer.EDGE, new float[]{x0, top, z1, x0, top, z0, x0 + in, top, z0 + in, x0 + in, top, z1 - in}, ruvd, rc, 0, 1, 0);
        quad(o, Layer.EDGE, new float[]{x1, top, z0, x1, top, z1, x1 - in, top, z1 - in, x1 - in, top, z0 + in}, ruvd, rc, 0, 1, 0);
        // dust flaps folded inward (front and back long flaps, 35 degrees down)
        float fl = d * 0.16f, dy = fl * (float) Math.sin(Math.toRadians(35)), dz = fl * (float) Math.cos(Math.toRadians(35));
        int fc = 0xFFC7A274;
        quad(o, Layer.CARDBOARD_NC, new float[]{x0 + in, top, z0 + in, x1 - in, top, z0 + in, x1 - in, top - dy, z0 + in + dz, x0 + in, top - dy, z0 + in + dz},
                new float[]{0, 0, bw, 0, bw, 0.3f, 0, 0.3f}, new int[]{fc, fc, shade(fc, 0.8f), shade(fc, 0.8f)}, 0, 0.82f, 0.57f);
        quad(o, Layer.CARDBOARD_NC, new float[]{x1 - in, top, z1 - in, x0 + in, top, z1 - in, x0 + in, top - dy, z1 - in - dz, x1 - in, top - dy, z1 - in - dz},
                new float[]{0, 0, bw, 0, bw, 0.3f, 0, 0.3f}, new int[]{fc, fc, shade(fc, 0.8f), shade(fc, 0.8f)}, 0, 0.82f, -0.57f);
    }

    /** Shrink wrap: five faces, corner pinches on the top corners and a heat-seal seam on the back. */
    private static void wrap(Geo g) {
        Layout L = g.layout;
        float gp = L.ov + 0.004f, x0 = 0.5f - L.w / 2 - gp, x1 = 0.5f + L.w / 2 + gp, z0 = 0.5f - L.d / 2 - gp, z1 = 0.5f + L.d / 2 + gp, y = L.h + 0.004f, yb = -0.001f;
        List<Quad> o = g.wrap;
        int c = 0xFFFFFFFF;
        int[] cc = {c, c, c, c};
        quad(o, Layer.WRAP, new float[]{x1, yb, z0, x1, y, z0, x0, y, z0, x0, yb, z0}, new float[]{0, 1, 0, 0, 1.4f, 0, 1.4f, 1}, cc, 0, 0, -1);
        quad(o, Layer.WRAP, new float[]{x0, yb, z1, x0, y, z1, x1, y, z1, x1, yb, z1}, new float[]{0, 1, 0, 0, 1.4f, 0, 1.4f, 1}, cc, 0, 0, 1);
        quad(o, Layer.WRAP, new float[]{x0, yb, z0, x0, y, z0, x0, y, z1, x0, yb, z1}, new float[]{0, 1, 0, 0, 0.8f, 0, 0.8f, 1}, cc, -1, 0, 0);
        quad(o, Layer.WRAP, new float[]{x1, yb, z1, x1, y, z1, x1, y, z0, x1, yb, z0}, new float[]{0, 1, 0, 0, 0.8f, 0, 0.8f, 1}, cc, 1, 0, 0);
        quad(o, Layer.WRAP, new float[]{x0, y, z0, x0, y, z1, x1, y, z1, x1, y, z0}, new float[]{0, 0, 0, 0.8f, 1.4f, 0.8f, 1.4f, 0}, cc, 0, 1, 0);
        // corner pinches: small heat-sealed "ears" sticking out diagonally at the four top corners
        float e = 0.012f;
        float[][] corners = {{x0, z0, -1, -1}, {x1, z0, 1, -1}, {x1, z1, 1, 1}, {x0, z1, -1, 1}};
        int ear = 0xFFFFFFFF;
        for (float[] k : corners) {
            float cx = k[0], cz = k[1], sx = k[2], sz = k[3];
            float nx = sx * 0.7071f, nz = sz * 0.7071f;
            // a thin triangle in the corner's diagonal plane (both sides: the wrap layer does not cull)
            quad(o, Layer.WRAP, new float[]{cx - sx * e, y, cz, cx + sx * e * 0.7f, y + e * 0.35f, cz + sz * e * 0.7f, cx, y, cz - sz * e, cx, y, cz - sz * e},
                    new float[]{0.2f, 0.5f, 0.3f, 0.4f, 0.4f, 0.5f, 0.4f, 0.5f}, new int[]{ear, ear, ear, ear}, nx * 0.3f, 0.95f, nz * 0.3f);
            quad(o, Layer.WRAP, new float[]{cx, y - e, cz, cx, y, cz, cx + sx * e * 0.7f, y + e * 0.35f, cz + sz * e * 0.7f, cx + sx * e * 0.7f, y + e * 0.35f, cz + sz * e * 0.7f},
                    new float[]{0.2f, 0.5f, 0.3f, 0.4f, 0.4f, 0.5f, 0.4f, 0.5f}, new int[]{ear, ear, ear, ear}, nx, 0, nz);
        }
        // heat-seal seam down the back
        float sw = 0.006f, sz2 = z1 + 0.0012f;
        quad(o, Layer.WRAP, new float[]{0.5f - sw, yb, sz2, 0.5f - sw, y, sz2, 0.5f + sw, y, sz2, 0.5f + sw, yb, sz2}, new float[]{0.1f, 1, 0.1f, 0, 0.12f, 0, 0.12f, 1}, cc, 0, 0, 1);
    }

    /** Per-frame specular sweep over the wrap (front and top), `time` in ticks. Empty for Pocket crates. */
    public static List<Quad> wrapSheen(Layout L, float time, int alpha) {
        if (L.pocket) return List.of();
        if (L.sheen != null && L.sheenTime == time && L.sheenAlpha == alpha) return L.sheen; // 2.2.0: same frame / tick
        List<Quad> o = new ArrayList<>(2);
        L.sheen = o;
        L.sheenTime = time;
        L.sheenAlpha = alpha;
        float gp = L.ov + 0.0055f, w = L.w + 2 * gp, d = L.d + 2 * gp, h = L.h + 0.005f;
        float x1 = 0.5f + w / 2, z0 = 0.5f - d / 2;
        float bw = w * 0.16f, skew = w * 0.22f, span = w + bw + skew;
        float p = ((time * 0.006f) % 1f) * span - bw - skew;
        int c = alpha(0xFFFFFF, alpha), c0 = alpha(0xFFFFFF, 0);
        F front = new F(x1, 0, z0, -1, 0, 0, 0, 1, 0, 0, 0, -1);
        float[] st = {cl(p, w), 0, cl(p + skew, w), h, cl(p + skew + bw, w), h, cl(p + bw, w), 0};
        if (st[2] - st[0] > 1e-4f || st[4] - st[6] > 1e-4f || st[4] - st[2] > 1e-4f)
            poly(o, Layer.GLOW, front, 0, st, new float[]{0, 1, 0, 0, 1, 0, 1, 1}, new int[]{c0, c, c0, c0});
        F top = new F(x1, h, z0, -1, 0, 0, 0, 0, 1, 0, 1, 0);
        float q = p + skew;
        float[] st2 = {cl(q, w), 0, cl(q + skew * 0.6f, w), d, cl(q + skew * 0.6f + bw, w), d, cl(q + bw, w), 0};
        if (st2[2] - st2[0] > 1e-4f || st2[4] - st2[6] > 1e-4f || st2[4] - st2[2] > 1e-4f)
            poly(o, Layer.GLOW, top, 0, st2, new float[]{0, 1, 0, 0, 1, 0, 1, 1}, new int[]{c, c0, c0, c});
        return o;
    }

    private static float cl(float v, float max) {
        return v < 0 ? 0 : Math.min(max, v);
    }

    /** TCG Pocket "digital crate": plinth, glowing strip, projector disc, glass case with glowing edges and caps. */
    private static void crate(Geo g, int col, int accent, int accent2) {
        Layout L = g.layout;
        float w = L.w, h = L.h, d = L.d, x0 = 0.5f - w / 2, x1 = 0.5f + w / 2, z0 = 0.5f - d / 2, z1 = 0.5f + d / 2, hb = h * 0.13f;
        List<Quad> o = g.body, lid = g.lid;
        int base = 0xFF1A2232, baseTop = 0xFF263149;
        cuboid(o, Layer.WHITE, x0, 0, z0, x1, hb, z1, baseTop, base, 0xFF10151F);
        F front = new F(x1, 0, z0, -1, 0, 0, 0, 1, 0, 0, 0, -1), back = new F(x0, 0, z1, 1, 0, 0, 0, 1, 0, 0, 0, 1);
        F left = new F(x0, 0, z0, 0, 0, 1, 0, 1, 0, -1, 0, 0), right = new F(x1, 0, z1, 0, 0, -1, 0, 1, 0, 1, 0, 0);
        int glow = alpha(accent, 0xE6), glow2 = alpha(accent2, 0xCC);
        for (F f : new F[]{front, back, left, right}) {
            float len = f == front || f == back ? w : d;
            rect(o, Layer.GLOW, f, OFF * 2, 0, hb - 0.016f, len, hb - 0.008f, glow, glow);
        }
        // the set colour as a thin strip on the plinth front, a pill for "POCKET" and the name area
        rect(o, Layer.WHITE, front, OFF, 0.03f * w, 0.012f * h, 0.97f * w, hb - 0.022f, shade(col, 0.5f), shade(col, 0.7f));
        rect(o, Layer.WHITE, front, OFF * 2, 0.05f * w, 0.02f * h, 0.27f * w, hb - 0.03f, accent, lighten(accent, 0.4f));
        L.pocketPill = slot(front, 0.16f * w, (0.02f * h + hb - 0.03f) / 2, 0.2f * w, hb * 0.5f);
        L.pocketName = slot(front, 0.62f * w, (0.012f * h + hb - 0.022f) / 2, 0.64f * w, hb * 0.5f);
        // projector disc on the plinth
        F tp = new F(x1, hb, z0, -1, 0, 0, 0, 0, 1, 0, 1, 0);
        disc(o, Layer.GLOW, tp, OFF * 2, w / 2, d / 2, Math.min(w, d) * 0.3f, 16, alpha(accent2, 0x90), alpha(accent, 0x10));
        disc(o, Layer.WHITE, tp, OFF, w / 2, d / 2, Math.min(w, d) * 0.12f, 12, 0xFF3A4766, 0xFF2A3550);
        // glass walls
        float gi = 0.01f, gx0 = x0 + gi, gx1 = x1 - gi, gz0 = z0 + gi, gz1 = z1 - gi, gy0 = hb, gy1 = h;
        int glass = alpha(mix(accent, 0xFFFFFFFF, 0.45f), 0x80), glassTop = alpha(glass, 0x48);
        int[] gc = {glass, glassTop, glassTop, glass};
        float[] guv = {0, 1, 0, 0, 1, 0, 1, 1};
        quad(o, Layer.WRAP, new float[]{gx1, gy0, gz0, gx1, gy1, gz0, gx0, gy1, gz0, gx0, gy0, gz0}, guv, gc, 0, 0, -1);
        quad(o, Layer.WRAP, new float[]{gx0, gy0, gz1, gx0, gy1, gz1, gx1, gy1, gz1, gx1, gy0, gz1}, guv, gc, 0, 0, 1);
        quad(o, Layer.WRAP, new float[]{gx0, gy0, gz0, gx0, gy1, gz0, gx0, gy1, gz1, gx0, gy0, gz1}, guv, gc, -1, 0, 0);
        quad(o, Layer.WRAP, new float[]{gx1, gy0, gz1, gx1, gy1, gz1, gx1, gy1, gz0, gx1, gy0, gz0}, guv, gc, 1, 0, 0);
        quad(lid, Layer.WRAP, new float[]{gx0, gy1, gz0, gx0, gy1, gz1, gx1, gy1, gz1, gx1, gy1, gz0}, guv, new int[]{glass, glass, glass, glass}, 0, 1, 0);
        // the projector's light beam: a frustum of glowing planes fading out towards the top
        float r0 = Math.min(w, d) * 0.11f, r1 = Math.min(w, d) * 0.3f, by0 = hb + 0.002f, by1 = hb + (h - hb) * 0.86f, bcx = 0.5f, bcz = 0.5f;
        int b0 = alpha(accent2, 0x55), b1 = alpha(accent, 0x00);
        int[] bc = {b0, b1, b1, b0};
        quad(o, Layer.GLOW, new float[]{bcx + r0, by0, bcz - r0, bcx + r1, by1, bcz - r1, bcx - r1, by1, bcz - r1, bcx - r0, by0, bcz - r0}, guv, bc, 0, 0.3f, -1);
        quad(o, Layer.GLOW, new float[]{bcx - r0, by0, bcz + r0, bcx - r1, by1, bcz + r1, bcx + r1, by1, bcz + r1, bcx + r0, by0, bcz + r0}, guv, bc, 0, 0.3f, 1);
        quad(o, Layer.GLOW, new float[]{bcx - r0, by0, bcz - r0, bcx - r1, by1, bcz - r1, bcx - r1, by1, bcz + r1, bcx - r0, by0, bcz + r0}, guv, bc, -1, 0.3f, 0);
        quad(o, Layer.GLOW, new float[]{bcx + r0, by0, bcz + r0, bcx + r1, by1, bcz + r1, bcx + r1, by1, bcz - r1, bcx + r0, by0, bcz - r0}, guv, bc, 1, 0.3f, 0);
        // glowing edges: vertical four on the body, top four on the lid
        float e = 0.007f, lift = 0.0015f;
        float[][] verts = {{gx0, gz0}, {gx1, gz0}, {gx1, gz1}, {gx0, gz1}};
        for (int i = 0; i < 4; i++) {
            float cx = verts[i][0], cz = verts[i][1], sx = cx < 0.5f ? 1 : -1, sz = cz < 0.5f ? 1 : -1;
            float ox = cx - sx * lift, oz = cz - sz * lift;
            int[] ec = {glow, glow2, glow2, glow};
            // on the face whose normal is along z, then the one along x
            quad(o, Layer.GLOW, new float[]{ox, gy0, oz, ox, gy1, oz, ox + sx * e, gy1, oz, ox + sx * e, gy0, oz}, guv, ec, 0, 0, -sz);
            quad(o, Layer.GLOW, new float[]{ox, gy0, oz, ox, gy1, oz, ox, gy1, oz + sz * e, ox, gy0, oz + sz * e}, guv, ec, -sx, 0, 0);
        }
        float ty = gy1 + lift;
        int[] ec = {glow2, glow2, glow2, glow2};
        quad(lid, Layer.GLOW, new float[]{gx0, ty, gz0, gx0, ty, gz0 + e, gx1, ty, gz0 + e, gx1, ty, gz0}, guv, ec, 0, 1, 0);
        quad(lid, Layer.GLOW, new float[]{gx0, ty, gz1 - e, gx0, ty, gz1, gx1, ty, gz1, gx1, ty, gz1 - e}, guv, ec, 0, 1, 0);
        quad(lid, Layer.GLOW, new float[]{gx0, ty, gz0, gx0, ty, gz1, gx0 + e, ty, gz1, gx0 + e, ty, gz0}, guv, ec, 0, 1, 0);
        quad(lid, Layer.GLOW, new float[]{gx1 - e, ty, gz0, gx1 - e, ty, gz1, gx1, ty, gz1, gx1, ty, gz0}, guv, ec, 0, 1, 0);
        // corner caps (top)
        float cs = 0.028f;
        for (float[] v : verts) {
            float cx = v[0] < 0.5f ? x0 : x1 - cs, cz = v[1] < 0.5f ? z0 : z1 - cs;
            cuboid(lid, Layer.WHITE, cx, h - cs * 0.6f, cz, cx + cs, h + 0.004f, cz + cs, baseTop, base, base);
        }
        L.lidBottom = gy1 - 0.01f;
    }

    // ================================================================================================ kits and promos

    /** Kit tuck box bounds in the pack model space (centre 0.5, 0.5, 0; front toward +Z). */
    public static final float KIT_X0 = 0.21f, KIT_X1 = 0.79f, KIT_Y0 = 0.1f, KIT_Y1 = 0.9f, KIT_Z0 = -0.1f, KIT_Z1 = 0.1f;
    /** Text slots of the kit front: name plate and top band (centre x, y, z, max width, max height). */
    public static final float[] KIT_NAME = {0.5f, KIT_Y0 + (KIT_Y1 - KIT_Y0) * 0.175f, KIT_Z1 + OFF * 9, (KIT_X1 - KIT_X0) * 0.78f, (KIT_Y1 - KIT_Y0) * 0.1f},
            KIT_BAND = {0.5f, KIT_Y0 + (KIT_Y1 - KIT_Y0) * 0.925f, KIT_Z1 + OFF * 9, (KIT_X1 - KIT_X0) * 0.86f, (KIT_Y1 - KIT_Y0) * 0.05f};
    /** Promo blister: backing bounds and the header text slot. */
    public static final float PROMO_X0 = 0.22f, PROMO_X1 = 0.78f, PROMO_Y0 = 0.06f, PROMO_Y1 = 0.94f, PROMO_Z0 = -0.006f, PROMO_Z1 = 0.006f;
    public static final float[] PROMO_HEADER = {0.55f, 0.764f, PROMO_Z1 + OFF * 9, 0.36f, 0.06f};
    /** Promo seal: centre x, centre y, radius. */
    public static final float[] PROMO_SEAL = {0.69f, 0.66f, 0.062f};

    /** Z of the promo seal's front (text goes just above it). */
    public static float promoSealZ(int tier) {
        return (tier <= 0 ? PROMO_Z1 + 0.036f : PROMO_Z1 + OFF * 4) + OFF * 3;
    }

    /** Kit (theme deck tuck box). tier > 0 = opened: the flap stands up and the deck shows inside. */
    public static List<Quad> kit(int col, int tier) {
        List<Quad> o = new ArrayList<>(96);
        col |= 0xFF000000;
        float x0 = KIT_X0, x1 = KIT_X1, y0 = KIT_Y0, y1 = KIT_Y1, z0 = KIT_Z0, z1 = KIT_Z1;
        float w = x1 - x0, h = y1 - y0, d = z1 - z0;
        int deep = shade(col, 0.34f), dark = shade(col, 0.55f), lite = lighten(col, 0.2f);
        F front = new F(x0, y0, z1, 1, 0, 0, 0, 1, 0, 0, 0, 1), back = new F(x1, y0, z0, -1, 0, 0, 0, 1, 0, 0, 0, -1);
        F left = new F(x0, y0, z0, 0, 0, 1, 0, 1, 0, -1, 0, 0), right = new F(x1, y0, z1, 0, 0, -1, 0, 1, 0, 1, 0, 0);
        F top = new F(x0, y1, z1, 1, 0, 0, 0, 0, -1, 0, 1, 0), bottom = new F(x0, y0, z0, 1, 0, 0, 0, 0, 1, 0, -1, 0);
        print(o, front, 0, 0, 0, w, h, dark, lite);
        print(o, back, 0, 0, 0, w, h, shade(dark, 0.9f), shade(col, 0.9f));
        print(o, left, 0, 0, 0, d, h, shade(dark, 0.85f), shade(col, 0.85f));
        print(o, right, 0, 0, 0, d, h, shade(dark, 0.85f), shade(col, 0.85f));
        rect(o, Layer.WHITE, bottom, 0, 0, 0, w, d, deep, deep);
        // front: foil band, cover window with the pack art, name plate, top band, gold base stripe
        band(o, front, OFF, w, 0.2f * h, 0.62f * h, 0.2f * h, lighten(col, 0.45f), 0.02f, 0.48f);
        rect(o, Layer.WHITE, front, OFF * 2, 0, 0, w, 0.06f * h, GOLD, GOLD_LIGHT);
        rect(o, Layer.WHITE, front, OFF * 2, 0, 0.88f * h, w, 0.97f * h, deep, shade(col, 0.45f));
        float ws0 = 0.08f * w, ws1 = 0.92f * w, wt0 = 0.3f * h, wt1 = 0.86f * h;
        rect(o, Layer.WHITE, front, OFF * 2, ws0 - 0.006f, wt0 - 0.006f, ws1 + 0.006f, wt1 + 0.006f, GOLD_DARK, GOLD_LIGHT);
        rect(o, Layer.WHITE, front, OFF * 3, ws0, wt0, ws1, wt1, PAPER, PAPER);
        float aspect = (ws1 - ws0 - 0.016f) / (wt1 - wt0 - 0.016f), vspan = Math.min(1f, PACK_RATIO / aspect), v0 = 0.12f;
        rect(o, Layer.ART, front, OFF * 4, ws0 + 0.008f, wt0 + 0.008f, ws1 - 0.008f, wt1 - 0.008f, 0xFFFFFFFF, 0xFFFFFFFF, 0, v0, 1, Math.min(1f, v0 + vspan));
        plate(o, front, OFF * 3, 0.06f * w, 0.1f * h, 0.94f * w, 0.25f * h, deep, shade(col, 0.5f));
        // sides: gold edge stripes
        for (F f : new F[]{left, right}) {
            band(o, f, OFF, d, 0.15f * h, 0.45f * h, 0.12f * h, lighten(col, 0.45f), 0.02f, 0.48f);
            rect(o, Layer.WHITE, f, OFF * 2, 0, 0, d, 0.06f * h, GOLD, GOLD_LIGHT);
            rect(o, Layer.WHITE, f, OFF * 2, 0, 0.88f * h, d, 0.97f * h, deep, deep);
        }
        // back: deck list panel and a card back
        rect(o, Layer.WHITE, back, OFF, 0.08f * w, 0.12f * h, 0.62f * w, 0.84f * h, lighten(col, 0.82f), lighten(col, 0.92f));
        for (int i = 0; i < 9; i++) {
            float lt = 0.78f * h - i * 0.07f * h;
            rect(o, Layer.WHITE, back, OFF * 2, 0.12f * w, lt, 0.12f * w + (i % 3 == 0 ? 0.32f : 0.44f) * w, lt + 0.018f * h, shade(col, 0.4f), shade(col, 0.4f));
        }
        float cw = 0.26f * w, ch = cw / CARD_RATIO;
        rect(o, Layer.WHITE, back, OFF, 0.68f * w - 0.006f, 0.5f * h - 0.006f, 0.68f * w + cw + 0.006f, 0.5f * h + ch + 0.006f, PAPER, PAPER);
        rect(o, Layer.CARD_BACK, back, OFF * 2, 0.68f * w, 0.5f * h, 0.68f * w + cw, 0.5f * h + ch, 0xFFFFFFFF, 0xFFFFFFFF);
        rect(o, Layer.WHITE, back, OFF * 2, 0, 0, w, 0.06f * h, GOLD, GOLD_LIGHT);
        if (tier <= 0) {
            // closed: top, the tuck tongue on the front with a thumb notch, the hinge crease
            print(o, top, 0, 0, 0, w, d, lite, shade(col, 0.95f));
            rect(o, Layer.WHITE, top, OFF, 0, d - 0.012f, w, d - 0.008f, shade(col, 0.55f), shade(col, 0.55f));
            rect(o, Layer.WHITE, front, OFF * 3, 0, 0.97f * h, w, h, lighten(col, 0.3f), lighten(col, 0.4f));
            poly(o, Layer.WHITE, front, OFF * 4, new float[]{0.4f * w, h, 0.44f * w, 0.955f * h, 0.56f * w, 0.955f * h, 0.6f * w, h},
                    new float[]{0, 1, 0, 0, 1, 0, 1, 1}, new int[]{deep, deep, deep, deep});
        } else {
            // opened: the deck inside (card backs on top) and the flap standing up behind
            float in = 0.012f;
            quad(o, Layer.CARD_BACK, new float[]{x0 + in, y1 - 0.03f, z1 - in, x1 - in, y1 - 0.03f, z1 - in, x1 - in, y1 - 0.03f, z0 + in, x0 + in, y1 - 0.03f, z0 + in},
                    new float[]{0, 1, 1, 1, 1, 0, 0, 0}, new int[]{0xFFDDDDDD, 0xFFDDDDDD, 0xFFDDDDDD, 0xFFDDDDDD}, 0, 1, 0);
            int lin = 0xFFB89268;
            int[] lc = {lin, lin, lin, lin};
            float[] luv = {0, 1, 0, 0, 1, 0, 1, 1};
            quad(o, Layer.CARDBOARD_NC, new float[]{x0 + 0.004f, y1 - 0.03f, z1 - 0.004f, x0 + 0.004f, y1, z1 - 0.004f, x1 - 0.004f, y1, z1 - 0.004f, x1 - 0.004f, y1 - 0.03f, z1 - 0.004f}, luv, lc, 0, 0, -1);
            quad(o, Layer.CARDBOARD_NC, new float[]{x0 + 0.004f, y1 - 0.03f, z0 + 0.004f, x0 + 0.004f, y1, z0 + 0.004f, x1 - 0.004f, y1, z0 + 0.004f, x1 - 0.004f, y1 - 0.03f, z0 + 0.004f}, luv, lc, 0, 0, 1);
            // the flap swung open on the back hinge (150 degrees: leaning back over the box's back)
            float fl = d * 0.97f, a = (float) Math.toRadians(150), ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            float fy = y1 + fl * sa, fz = z0 + fl * ca, ey = 0.002f * ca, ez = -0.002f * sa;
            quad(o, Layer.PRINT, new float[]{x0, y1, z0, x0, fy, fz, x1, fy, fz, x1, y1, z0}, new float[]{0, 1, 0, 0, 1, 0, 1, 1},
                    new int[]{shade(col, 0.9f), lite, lite, shade(col, 0.9f)}, 0, ca, -sa);
            quad(o, Layer.CARDBOARD, new float[]{x0, y1 - ey, z0 - ez, x1, y1 - ey, z0 - ez, x1, fy - ey, fz - ez, x0, fy - ey, fz - ez}, new float[]{0, 1, 1, 1, 1, 0, 0, 0},
                    new int[]{0xFFC09A70, 0xFFC09A70, 0xFFC09A70, 0xFFC09A70}, 0, -ca, sa);
            // tier seal: silver / gold / rainbow-ish sticker on the front
            int seal = tier == 1 ? 0xFFD8DDE6 : tier == 2 ? GOLD_LIGHT : 0xFFFF7AD0;
            starburst(o, Layer.WHITE, front, OFF * 6, 0.86f * w, 0.84f * h, 0.07f * w, 0.055f * w, 12, 0xFFFFFFFF, seal);
        }
        return byLayer(o);
    }

    /** Promo blister. tier > 0 = opened: no shell front, the card slid up out of the blister. */
    public static List<Quad> promo(int col, int tier) {
        List<Quad> o = new ArrayList<>(96);
        col |= 0xFF000000;
        float x0 = PROMO_X0, x1 = PROMO_X1, y0 = PROMO_Y0, y1 = PROMO_Y1, z0 = PROMO_Z0, z1 = PROMO_Z1;
        float w = x1 - x0, h = y1 - y0;
        int deep = shade(col, 0.34f), lite = lighten(col, 0.25f);
        F front = new F(x0, y0, z1, 1, 0, 0, 0, 1, 0, 0, 0, 1), back = new F(x1, y0, z0, -1, 0, 0, 0, 1, 0, 0, 0, -1);
        // backing card with a euro-slot hang hole (four pieces around the hole), front and back
        float hs0 = 0.4f * w, hs1 = 0.6f * w, ht0 = 0.9f * h, ht1 = 0.95f * h;
        float[][] pieces = {{0, 0, w, ht0}, {0, ht1, w, h}, {0, ht0, hs0, ht1}, {hs1, ht0, w, ht1}};
        for (float[] p : pieces) {
            float c0 = p[1] / h, c1 = p[3] / h;
            print(o, front, 0, p[0], p[1], p[2], p[3], mix(shade(col, 0.6f), lite, c0), mix(shade(col, 0.6f), lite, c1));
            print(o, back, 0, w - p[2], p[1], w - p[0], p[3], 0xFFE8E4DA, 0xFFF4F1EA);
        }
        F left = new F(x0, y0, z0, 0, 0, 1, 0, 1, 0, -1, 0, 0), right = new F(x1, y0, z1, 0, 0, -1, 0, 1, 0, 1, 0, 0);
        F top = new F(x0, y1, z1, 1, 0, 0, 0, 0, -1, 0, 1, 0), bottom = new F(x0, y0, z0, 1, 0, 0, 0, 0, 1, 0, -1, 0);
        float th = z1 - z0;
        rect(o, Layer.WHITE, left, 0, 0, 0, th, h, PAPER, PAPER);
        rect(o, Layer.WHITE, right, 0, 0, 0, th, h, PAPER, PAPER);
        rect(o, Layer.WHITE, top, 0, 0, 0, w, th, PAPER, PAPER);
        rect(o, Layer.WHITE, bottom, 0, 0, 0, w, th, PAPER, PAPER);
        // hole walls (inside the slot)
        float hx0 = x0 + hs0, hx1 = x0 + hs1, hy0 = y0 + ht0, hy1 = y0 + ht1;
        int hw = 0xFFBDB7AA;
        int[] hc = {hw, hw, hw, hw};
        float[] huv = {0, 1, 0, 0, 1, 0, 1, 1};
        quad(o, Layer.WHITE, new float[]{hx0, hy0, z0, hx0, hy0, z1, hx1, hy0, z1, hx1, hy0, z0}, huv, hc, 0, 1, 0);
        quad(o, Layer.WHITE, new float[]{hx0, hy1, z0, hx1, hy1, z0, hx1, hy1, z1, hx0, hy1, z1}, huv, hc, 0, -1, 0);
        quad(o, Layer.WHITE, new float[]{hx0, hy0, z0, hx0, hy1, z0, hx0, hy1, z1, hx0, hy0, z1}, huv, hc, 1, 0, 0);
        quad(o, Layer.WHITE, new float[]{hx1, hy0, z0, hx1, hy0, z1, hx1, hy1, z1, hx1, hy1, z0}, huv, hc, -1, 0, 0);
        // header: deep band, gold stripe, a small square crop of the set art on the left
        rect(o, Layer.WHITE, front, OFF, 0, 0.74f * h, w, 0.86f * h, deep, shade(col, 0.5f));
        rect(o, Layer.WHITE, front, OFF * 2, 0, 0.735f * h, w, 0.745f * h, GOLD, GOLD_LIGHT);
        float sq = 0.1f * h;
        rect(o, Layer.WHITE, front, OFF * 2, 0.05f * w - 0.004f, 0.75f * h - 0.004f, 0.05f * w + sq * 0.9f + 0.004f, 0.75f * h + sq + 0.004f, PAPER, PAPER);
        rect(o, Layer.ART, front, OFF * 3, 0.05f * w, 0.75f * h, 0.05f * w + sq * 0.9f, 0.75f * h + sq, 0xFFFFFFFF, 0xFFFFFFFF, 0.05f, 0.18f, 0.95f, 0.18f + 0.9f * PACK_RATIO * 0.9f);
        // the card: a card-back slab in a clear shell
        float cw = 0.66f * w, ch = cw / CARD_RATIO, cs0 = (w - cw) / 2, ct0 = 0.06f * h;
        if (ct0 + ch > 0.72f * h) { ch = 0.66f * h; cw = ch * CARD_RATIO; cs0 = (w - cw) / 2; }
        float lift = tier > 0 ? 0.12f * h : 0, cz0 = z1 + 0.002f, cz1 = z1 + 0.012f;
        float cx0 = x0 + cs0, cx1 = cx0 + cw, cy0 = y0 + ct0 + lift, cy1 = cy0 + ch;
        int edge = 0xFFF2F2F2;
        cuboidCard(o, cx0, cy0, cz0, cx1, cy1, cz1, edge);
        if (tier <= 0) {
            float m = 0.014f, sx0 = cx0 - m, sx1 = cx1 + m, sy0 = y0 + ct0 - m, sy1 = y0 + ct0 + ch + m, sz0 = z1 + 0.0005f, sz1 = z1 + 0.034f;
            int shell = 0x80FFFFFF, rim = 0xB0FFFFFF;
            int[] sc = {shell, shell, shell, shell}, rc = {rim, rim, rim, rim};
            float[] suv = {0, 1, 0, 0, 1, 0, 1, 1};
            quad(o, Layer.WRAP, new float[]{sx0, sy0, sz1, sx1, sy0, sz1, sx1, sy1, sz1, sx0, sy1, sz1}, suv, sc, 0, 0, 1);
            quad(o, Layer.WRAP, new float[]{sx0, sy0, sz0, sx0, sy0, sz1, sx0, sy1, sz1, sx0, sy1, sz0}, suv, rc, -1, 0, 0);
            quad(o, Layer.WRAP, new float[]{sx1, sy0, sz0, sx1, sy1, sz0, sx1, sy1, sz1, sx1, sy0, sz1}, suv, rc, 1, 0, 0);
            quad(o, Layer.WRAP, new float[]{sx0, sy1, sz0, sx0, sy1, sz1, sx1, sy1, sz1, sx1, sy1, sz0}, suv, rc, 0, 1, 0);
            quad(o, Layer.WRAP, new float[]{sx0, sy0, sz0, sx1, sy0, sz0, sx1, sy0, sz1, sx0, sy0, sz1}, suv, rc, 0, -1, 0);
            // the flat flange (sealed rim) around the bubble
            F flange = new F(x0, y0, z1 + 0.0004f, 1, 0, 0, 0, 1, 0, 0, 0, 1);
            int fl = 0x40FFFFFF;
            rect(o, Layer.WRAP, flange, 0, cs0 - m - 0.02f, ct0 - m - 0.02f, cs0 + cw + m + 0.02f, ct0 + ch + m + 0.02f, fl, fl);
            // a diagonal glare stripe on the shell front
            int gl = 0x60FFFFFF, g0 = 0x00FFFFFF;
            quad(o, Layer.GLOW, new float[]{sx0 + 0.02f, sy0, sz1 + 0.0008f, sx0 + 0.06f, sy0, sz1 + 0.0008f, sx1 - 0.02f, sy1, sz1 + 0.0008f, sx1 - 0.06f, sy1, sz1 + 0.0008f},
                    suv, new int[]{g0, gl, g0, gl}, 0, 0, 1);
        }
        // the gold PROMO starburst (on the shell front, or on the backing when opened)
        float sz = promoSealZ(tier) - OFF * 3;
        F seal = new F(x0, y0, sz, 1, 0, 0, 0, 1, 0, 0, 0, 1);
        float scs = PROMO_SEAL[0] - x0, sct = PROMO_SEAL[1] - y0, sr = PROMO_SEAL[2];
        starburst(o, Layer.WHITE, seal, 0, scs, sct, sr, sr * 0.78f, 14, GOLD_LIGHT, GOLD);
        disc(o, Layer.WHITE, seal, OFF, scs, sct, sr * 0.66f, 14, 0xFFFFF4C8, GOLD_LIGHT);
        return byLayer(o);
    }

    /** Card slab: card back on the front (+Z) and the back, white edges. */
    private static void cuboidCard(List<Quad> o, float x0, float y0, float z0, float x1, float y1, float z1, int edge) {
        float[] uv = {0, 1, 0, 0, 1, 0, 1, 1};
        int wc = 0xFFFFFFFF;
        int[] w4 = {wc, wc, wc, wc}, e4 = {edge, edge, edge, edge};
        quad(o, Layer.CARD_BACK, new float[]{x0, y0, z1, x0, y1, z1, x1, y1, z1, x1, y0, z1}, uv, w4, 0, 0, 1);
        quad(o, Layer.CARD_BACK, new float[]{x1, y0, z0, x1, y1, z0, x0, y1, z0, x0, y0, z0}, uv, w4, 0, 0, -1);
        quad(o, Layer.WHITE, new float[]{x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1}, uv, e4, -1, 0, 0);
        quad(o, Layer.WHITE, new float[]{x1, y0, z1, x1, y1, z1, x1, y1, z0, x1, y0, z0}, uv, e4, 1, 0, 0);
        quad(o, Layer.WHITE, new float[]{x0, y1, z1, x0, y1, z0, x1, y1, z0, x1, y1, z1}, uv, e4, 0, 1, 0);
        quad(o, Layer.WHITE, new float[]{x0, y0, z0, x0, y0, z1, x1, y0, z1, x1, y0, z0}, uv, e4, 0, -1, 0);
    }

    // ================================================================================================ checks (selftest)

    /**
     * Pure check of a quad list: no NaN / infinity, every corner inside [min, max] (x y z), the corner order agrees
     * with the normal (non-degenerate quads), the UVs are finite. Returns null when fine, else the first problem.
     */
    public static String check(List<Quad> quads, float[] min, float[] max) {
        int i = 0;
        for (Quad q : quads) {
            for (int k = 0; k < 12; k++) {
                float v = q.p[k];
                if (!Float.isFinite(v)) return "quad " + i + " (" + q.layer + ") has a non-finite coordinate";
                if (v < min[k % 3] - 1e-4f || v > max[k % 3] + 1e-4f)
                    return "quad " + i + " (" + q.layer + ") leaves the bounds on axis " + "xyz".charAt(k % 3) + ": " + v;
            }
            for (float u : q.uv) if (!Float.isFinite(u)) return "quad " + i + " (" + q.layer + ") has a non-finite UV";
            if (!Float.isFinite(q.nx + q.ny + q.nz)) return "quad " + i + " has a non-finite normal";
            float e1x = q.p[3] - q.p[0], e1y = q.p[4] - q.p[1], e1z = q.p[5] - q.p[2], e2x = q.p[6] - q.p[0], e2y = q.p[7] - q.p[1], e2z = q.p[8] - q.p[2];
            float gx = e1y * e2z - e1z * e2y, gy = e1z * e2x - e1x * e2z, gz = e1x * e2y - e1y * e2x;
            if (gx * gx + gy * gy + gz * gz > 1e-12f && gx * q.nx + gy * q.ny + gz * q.nz < 0)
                return "quad " + i + " (" + q.layer + ") is wound against its normal";
            i++;
        }
        return null;
    }
}
