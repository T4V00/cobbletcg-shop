package dev.tcgshop.client.gamepad;

import dev.tcgshop.mixin.client.GamepadContainerScreenAccessor;
import dev.tcgshop.mixin.client.GamepadRenderablesAccessor;
import dev.tcgshop.mixin.client.GamepadSelectionListAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.List;

/**
 * 2.3.0: controller support. Clickable rectangles of the screen being drawn this frame, so the controller cursor can
 * snap between them (D-pad) and slow down over them (stick). Ui.button / Ui.chip / PanelKit buttons register
 * themselves; custom hit areas call {@link #add} from render() with the same rectangle mouseClicked() tests.
 * Coordinates are in the current pose (GuiGraphics transforms are applied), so call it right where the area is drawn;
 * the rectangle is clipped to the scissor area in effect (a scrolled list never leaves targets outside its viewport).
 * Cheap no-op while no controller is connected ({@link #collecting}).
 *
 * <p>An overlay / modal / child screen drawn on top calls {@link #cover} right before drawing itself: every target
 * collected so far in the frame (and the vanilla ones of the frame end) is dropped, so only the overlay's targets stay.
 *
 * <p>A frame opens at Screen.renderWithTooltip HEAD and closes at its TAIL (GamepadScreenMixin), where the vanilla
 * targets are added too (visible + active widgets the screen draws, the visible rows of lists, container slots);
 * navigation uses the last closed frame. Rectangles are stored in screen (GUI-scaled) coordinates.
 */
public final class Hotspots {
    private Hotspots() {}

    private static final int MAX = 1024;
    private static final float MIN_SIZE = 3f;

    private static float[] cur = new float[MAX * 4];
    private static int curN;
    private static float[] last = new float[MAX * 4];
    private static int lastN;
    private static boolean building;
    /** {@link #cover} was called in this frame: no vanilla targets at the frame end. */
    private static boolean covered;
    private static Screen owner;
    /** Screen the last closed frame belongs to. */
    private static Screen lastOwner;
    private static final Vector3f TMP = new Vector3f();

    /**
     * True only while a frame is being collected (a controller is connected and the support is on): screens can skip
     * building their per-frame hotspot data otherwise.
     */
    public static boolean collecting() {
        return building;
    }

    /**
     * Drops every target collected so far in this frame, including the vanilla widgets / slots normally added at the
     * frame end. Call it right before drawing an overlay, modal or child screen on top, so only its targets stay.
     */
    public static void cover() {
        if (!building) return;
        curN = 0;
        covered = true;
    }

    /** Registers a clickable area drawn this frame (x, y, width, height in the current pose). */
    public static void add(GuiGraphics ctx, int x, int y, int w, int h) {
        add(ctx, (float) x, (float) y, (float) w, (float) h);
    }

    /** Float version (screens that lay out with floats). */
    public static void add(GuiGraphics ctx, float x, float y, float w, float h) {
        if (!building || ctx == null || w <= 0 || h <= 0) return;
        Matrix4f m = ctx.pose().last().pose();
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) { // all four corners: rotated / scaled poses get their bounding box
            m.transformPosition((i & 1) == 0 ? x : x + w, (i & 2) == 0 ? y : y + h, 0f, TMP);
            x0 = Math.min(x0, TMP.x);
            y0 = Math.min(y0, TMP.y);
            x1 = Math.max(x1, TMP.x);
            y1 = Math.max(y1, TMP.y);
        }
        if (x1 - x0 < MIN_SIZE || y1 - y0 < MIN_SIZE) return;
        ScreenRectangle sc = (Object) ctx instanceof GamepadScissorView v ? v.tcgshop$scissor() : null;
        if (sc != null) { // only the visible part of the area is a target (GUI coordinates, like the scissor)
            x0 = Math.max(x0, sc.left());
            y0 = Math.max(y0, sc.top());
            x1 = Math.min(x1, sc.right());
            y1 = Math.min(y1, sc.bottom());
            if (x1 - x0 < MIN_SIZE || y1 - y0 < MIN_SIZE) return;
        } else if (!visibleInScissor(ctx, x0, y0, x1, y1)) return; // scissor unknown (mixin missing): coarse test
        put(x0, y0, x1, y1);
    }

    /** Fallback: dropped when the center and all (slightly inset) corners lie outside the current scissor area. */
    private static boolean visibleInScissor(GuiGraphics ctx, float x0, float y0, float x1, float y1) {
        int cx = (int) ((x0 + x1) / 2f), cy = (int) ((y0 + y1) / 2f);
        if (ctx.containsPointInScissor(cx, cy)) return true;
        int ix0 = (int) Math.ceil(x0 + 1), iy0 = (int) Math.ceil(y0 + 1), ix1 = (int) Math.floor(x1 - 1), iy1 = (int) Math.floor(y1 - 1);
        return ctx.containsPointInScissor(ix0, iy0) || ctx.containsPointInScissor(ix1, iy0)
                || ctx.containsPointInScissor(ix0, iy1) || ctx.containsPointInScissor(ix1, iy1);
    }

    private static void put(float x0, float y0, float x1, float y1) {
        // skip duplicates (a Ui.button inside a widget, the same area registered twice)
        for (int i = 0; i < curN; i++) {
            int o = i * 4;
            if (Math.abs(cur[o] - x0) < 1f && Math.abs(cur[o + 1] - y0) < 1f && Math.abs(cur[o + 2] - x1) < 1f && Math.abs(cur[o + 3] - y1) < 1f) return;
        }
        if (curN >= MAX) return;
        int o = curN * 4;
        cur[o] = x0;
        cur[o + 1] = y0;
        cur[o + 2] = x1;
        cur[o + 3] = y1;
        curN++;
    }

    // ------------------------------------------------------------------ frame (GamepadScreenMixin)

    /** Screen.renderWithTooltip HEAD: a new frame for the screen on display (only while a controller is in use). */
    public static void begin(Screen screen) {
        // nested renderWithTooltip (a screen drawing another one): one frame. The same screen again means the last frame
        // never closed (its render threw): start over.
        if (owner != null && owner != screen) return;
        if (!GamepadClient.ready() || screen != Minecraft.getInstance().screen) return;
        owner = screen;
        building = true;
        covered = false;
        curN = 0;
    }

    /** Screen.renderWithTooltip TAIL: adds the vanilla targets and makes this frame the one navigation uses. */
    public static void finish(Screen screen) {
        if (owner != screen) return;
        owner = null;
        if (!building) return;
        try {
            if (!covered) { // an overlay covered the screen: only its own targets count
                collect(screen);
                if (screen instanceof AbstractContainerScreen<?> acs) slots(acs);
                providers(screen); // 2.3.0: mod compat (Cobblemon menus...)
            }
        } catch (RuntimeException ignored) {
            // a modded widget throwing from a getter never breaks the screen; navigation simply has fewer targets
        }
        building = false; // 2.3.0 fix: only after the providers, which add through addScreenRect / cover
        float[] t = last;
        last = cur;
        lastN = curN;
        lastOwner = screen;
        cur = t;
        curN = 0;
        covered = false;
    }

    /** Another screen is on display: the last frame's targets are dropped unless they already belong to it. */
    static void screenChanged(Screen screen) {
        if (lastOwner == screen) return;
        lastN = 0;
        lastOwner = null;
    }

    /** Forgets the targets (the controller stopped being used, a capture runs). */
    static void clear() {
        lastN = 0;
        lastOwner = null;
        curN = 0;
        building = false;
        covered = false;
        owner = null;
    }

    /**
     * The screen's own widgets: only those it draws (in its renderables; addWidget-only listeners are not drawn by it)
     * and that are visible + active. Listeners that are not drawable themselves (plain containers) are walked.
     */
    private static void collect(Screen screen) {
        List<Renderable> drawn = ((GamepadRenderablesAccessor) screen).tcgshop$renderables();
        for (GuiEventListener l : screen.children()) {
            if (l instanceof Renderable r && !containsRef(drawn, r)) continue;
            node(l, 0, 0, screen.width, screen.height, 0);
        }
    }

    private static boolean containsRef(List<Renderable> list, Renderable r) {
        for (int i = 0, n = list.size(); i < n; i++) if (list.get(i) == r) return true;
        return false;
    }

    private static void nodes(List<? extends GuiEventListener> children, float cx0, float cy0, float cx1, float cy1, int depth) {
        for (int i = 0, n = children.size(); i < n; i++) node(children.get(i), cx0, cy0, cx1, cy1, depth);
    }

    private static void node(GuiEventListener l, float cx0, float cy0, float cx1, float cy1, int depth) {
        if (l instanceof AbstractWidget w) {
            if (!w.isActive()) return; // visible and active
            float x0 = w.getX(), y0 = w.getY(), x1 = x0 + w.getWidth(), y1 = y0 + w.getHeight();
            if (l instanceof ContainerEventHandler c) {
                float nx0 = Math.max(cx0, x0), ny0 = Math.max(cy0, y0), nx1 = Math.min(cx1, x1), ny1 = Math.min(cy1, y1);
                if (nx1 <= nx0 || ny1 <= ny0) return;
                if (l instanceof AbstractSelectionList<?> list) rows(list, nx0, ny0, nx1, ny1, depth);
                else if (depth < 4) nodes(c.children(), nx0, ny0, nx1, ny1, depth + 1);
            } else clipped(x0, y0, x1, y1, cx0, cy0, cx1, cy1);
        } else if (l instanceof ContainerEventHandler c && depth < 4) {
            nodes(c.children(), cx0, cy0, cx1, cy1, depth + 1);
        }
    }

    /**
     * Rows of a vanilla list, walked by index: only rows overlapping the list's visible area (the ones it drew this
     * frame, so their positions are current; rows scrolled away keep stale positions and are never visited). Rows whose
     * entry holds widgets (options, key binds...) give those widgets, clipped to the row; plain rows (worlds, servers,
     * packs...) are one target each.
     */
    private static void rows(AbstractSelectionList<?> list, float cx0, float cy0, float cx1, float cy1, int depth) {
        List<? extends GuiEventListener> entries = list.children();
        GamepadSelectionListAccessor acc = (GamepadSelectionListAccessor) list;
        int h = acc.tcgshop$itemHeight(), left = list.getRowLeft(), w = list.getRowWidth();
        for (int i = 0, n = entries.size(); i < n; i++) {
            int top = acc.tcgshop$rowTop(i);
            if (top > cy1) break;
            if (top + h < cy0) continue;
            GuiEventListener e = entries.get(i);
            if (e instanceof ContainerEventHandler c) {
                float ry0 = Math.max(cy0, top), ry1 = Math.min(cy1, top + h);
                if (ry1 > ry0 && depth < 4) nodes(c.children(), cx0, ry0, cx1, ry1, depth + 1);
            } else clipped(left, top, left + w, top + h - 4, cx0, cy0, cx1, cy1);
        }
    }

    private static void slots(AbstractContainerScreen<?> screen) {
        GamepadContainerScreenAccessor acc = (GamepadContainerScreenAccessor) screen;
        int left = acc.tcgshop$leftPos(), top = acc.tcgshop$topPos();
        for (Slot s : screen.getMenu().slots) {
            if (!s.isActive()) continue;
            put(left + s.x, top + s.y, left + s.x + 16, top + s.y + 16);
        }
    }

    /** Adds the part of a rectangle inside the clip area, if its center is visible there. */
    private static void clipped(float x0, float y0, float x1, float y1, float cx0, float cy0, float cx1, float cy1) {
        float mx = (x0 + x1) / 2f, my = (y0 + y1) / 2f;
        if (mx < cx0 || mx > cx1 || my < cy0 || my > cy1) return;
        x0 = Math.max(x0, cx0);
        y0 = Math.max(y0, cy0);
        x1 = Math.min(x1, cx1);
        y1 = Math.min(y1, cy1);
        if (x1 - x0 < MIN_SIZE || y1 - y0 < MIN_SIZE) return;
        put(x0, y0, x1, y1);
    }

    // ------------------------------------------------------------------ queries (last closed frame)

    static int count() {
        return lastN;
    }

    /** Index of the smallest target containing the point, or -1. */
    static int at(double x, double y) {
        int best = -1;
        float bestArea = Float.MAX_VALUE;
        for (int i = 0; i < lastN; i++) {
            int o = i * 4;
            if (x >= last[o] && y >= last[o + 1] && x < last[o + 2] && y < last[o + 3]) {
                float a = (last[o + 2] - last[o]) * (last[o + 3] - last[o + 1]);
                if (a < bestArea) {
                    bestArea = a;
                    best = i;
                }
            }
        }
        return best;
    }

    /** Copy of the rectangle {x0, y0, x1, y1} of target i. */
    static float[] rect(int i) {
        return Arrays.copyOfRange(last, i * 4, i * 4 + 4);
    }

    static float centerX(int i) {
        return (last[i * 4] + last[i * 4 + 2]) / 2f;
    }

    static float centerY(int i) {
        return (last[i * 4 + 1] + last[i * 4 + 3]) / 2f;
    }

    /** Target nearest to the point (by center), or -1. */
    static int nearest(double x, double y) {
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < lastN; i++) {
            double dx = centerX(i) - x, dy = centerY(i) - y, d = dx * dx + dy * dy;
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /**
     * Best target from (ox, oy) in direction (dx, dy) (a unit axis): inside a +-60 degree cone, lowest
     * forward distance + 2 * sideways distance; the target {@code skip} (the one under the cursor) is ignored.
     */
    static int towards(double ox, double oy, int dx, int dy, int skip) {
        int best = -1;
        double bestScore = Double.MAX_VALUE;
        for (int i = 0; i < lastN; i++) {
            if (i == skip) continue;
            double vx = centerX(i) - ox, vy = centerY(i) - oy;
            double forward = vx * dx + vy * dy;
            if (forward < 1.0) continue;
            double side = Math.abs(vx * dy - vy * dx);
            if (side > forward * 1.7320508) continue; // tan(60 deg)
            double score = forward + 2 * side;
            if (score < bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ 2.3.0: extra providers (mod compat)

    private static final List<java.util.function.Consumer<Screen>> PROVIDERS = new java.util.concurrent.CopyOnWriteArrayList<>();

    static {
        addProvider(dev.tcgshop.client.gamepad.compat.CobblemonHotspots::collect);
    }

    /**
     * Registers a provider run at the end of every collected frame (after the vanilla widgets / slots, skipped when an
     * overlay {@link #cover covered} the screen). It may call {@link #cover} to replace the automatic targets and then
     * {@link #addScreenRect} its own. A provider that throws only loses its own targets.
     */
    public static void addProvider(java.util.function.Consumer<Screen> provider) {
        if (provider != null && !PROVIDERS.contains(provider)) PROVIDERS.add(provider);
    }

    /** Registers a clickable area in screen (GUI-scaled) coordinates, no pose / scissor applied. Frame end only. */
    public static void addScreenRect(float x, float y, float w, float h) {
        if (!building || !(w >= MIN_SIZE) || !(h >= MIN_SIZE)) return; // also drops NaN
        put(x, y, x + w, y + h);
    }

    private static void providers(Screen screen) {
        for (java.util.function.Consumer<Screen> p : PROVIDERS) {
            try {
                p.accept(screen);
            } catch (Throwable ignored) {
                // a provider never breaks the frame
            }
        }
    }
}
