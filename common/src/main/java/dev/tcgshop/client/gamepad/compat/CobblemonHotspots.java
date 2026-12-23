package dev.tcgshop.client.gamepad.compat;

import dev.tcgshop.TcgShop;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.mixin.client.GamepadRenderablesAccessor;
import dev.tcgshop.mixin.client.GamepadSelectionListAccessor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 2.3.0: controller support for Cobblemon's menus (party summary, PC, battle, starter selection, interaction wheel,
 * Pokedex, trade, dialogue, NPC / pasture / TM / cooking screens...). A {@link Hotspots} provider: at the end of every
 * collected frame of a Cobblemon screen it replaces the automatic targets (which miss everything Cobblemon nests inside
 * its ParentWidget panels and count the panels themselves as targets) with the real clickable areas:
 * <ul>
 *   <li>ParentWidget panels are walked (getChildren()); only small clickable panels are targets themselves;</li>
 *   <li>list rows, split into their cells where a row holds several (Pokedex entries, marks, TM types, starter
 *       categories) by probing the row's own hit test once (cached until the row moves);</li>
 *   <li>Cobblemon's own visibility rules (ScaledButton.isVisible, SummaryButton.renderRequirement, disabled wheel
 *       options, unselectable dialogue options...);</li>
 *   <li>battle tiles (actions, moves, targets, switch party, gimmicks, shift, back), which are not widgets at all;</li>
 *   <li>the interaction wheel's options at their icon (the wedge's bounding box centre can belong to a neighbour).</li>
 * </ul>
 * Also LB / RB (Page Up / Page Down, see GamepadCobblemonPageMixin): summary tabs, Pokedex info tabs, PC boxes, wheel
 * pages and starter arrows. Cobblemon is not on the compile classpath: everything goes through reflection (Cobblemon's
 * own member names, the same on Fabric and NeoForge) with cached lookups; any failure only costs that screen its
 * targets (the automatic ones stay) and is logged once per screen class.
 */
public final class CobblemonHotspots {
    private CobblemonHotspots() {}

    private static final String PKG = "com.cobblemon.mod.";
    private static final String PARENT_WIDGET = "com.cobblemon.mod.common.api.gui.ParentWidget";
    private static final int MAX_DEPTH = 8;

    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    // targets of the frame being built (applied only when the whole screen was read without errors)
    private static float[] buf = new float[512 * 4];
    private static int n;
    private static Screen screen;

    // ------------------------------------------------------------------ provider

    /** Hotspots provider (registered in Hotspots): the real clickable areas of a Cobblemon screen. */
    public static void collect(Screen s) {
        if (s == null || !cobblemon(s.getClass())) return;
        n = 0;
        screen = s;
        try {
            walkScreen(s);
            String name = s.getClass().getSimpleName();
            if (name.equals("BattleGUI")) battle(s);
        } catch (Throwable t) {
            warn(s.getClass(), t);
            return; // keep the automatic targets
        } finally {
            screen = null;
        }
        // container screens (TM machine, cooking pot) keep the automatic targets: they hold the inventory slots
        if (!(s instanceof AbstractContainerScreen<?>)) Hotspots.cover();
        for (int i = 0; i < n; i++) {
            int o = i * 4;
            Hotspots.addScreenRect(buf[o], buf[o + 1], buf[o + 2] - buf[o], buf[o + 3] - buf[o + 1]);
        }
    }

    private static void out(float x0, float y0, float x1, float y1) {
        if (!(x1 - x0 >= 3f) || !(y1 - y0 >= 3f)) return;
        Screen s = screen;
        if (s != null) { // off-screen parts never count
            x0 = Math.max(x0, 0);
            y0 = Math.max(y0, 0);
            x1 = Math.min(x1, s.width);
            y1 = Math.min(y1, s.height);
            if (x1 - x0 < 3f || y1 - y0 < 3f) return;
        }
        if (n * 4 + 4 > buf.length) {
            if (buf.length >= 4096 * 4) return;
            float[] b = new float[buf.length * 2];
            System.arraycopy(buf, 0, b, 0, n * 4);
            buf = b;
        }
        int o = n * 4;
        buf[o] = x0;
        buf[o + 1] = y0;
        buf[o + 2] = x1;
        buf[o + 3] = y1;
        n++;
    }

    /** Adds the part of a rectangle inside the clip area, if its centre is visible there. */
    private static void clipped(float x0, float y0, float x1, float y1, float[] clip) {
        float mx = (x0 + x1) / 2f, my = (y0 + y1) / 2f;
        if (mx < clip[0] || mx > clip[2] || my < clip[1] || my > clip[3]) return;
        out(Math.max(x0, clip[0]), Math.max(y0, clip[1]), Math.min(x1, clip[2]), Math.min(y1, clip[3]));
    }

    private static void widgetRect(AbstractWidget w, float[] clip) {
        clipped(w.getX(), w.getY(), w.getX() + w.getWidth(), w.getY() + w.getHeight(), clip);
    }

    /**
     * The hit box of a Cobblemon widget: ScaledButton / SummaryButton test buttonX..buttonX + buttonWidth * scale (the
     * vanilla box is the unscaled size). Widgets with their own isHovered(double, double) are checked at the centre;
     * when it disagrees (scaled or offset art) the real box is found by probing that test once (cached).
     */
    private static void cobbleWidget(AbstractWidget w, float[] clip) {
        float[] r = hitBox(w);
        Method hm = method(w.getClass(), "isHovered", double.class, double.class);
        if (hm == null || hovered(w, (r[0] + r[2]) / 2f, (r[1] + r[3]) / 2f) != Boolean.FALSE) {
            clipped(r[0], r[1], r[2], r[3], clip);
            return;
        }
        int x0 = (int) Math.floor(Math.min(r[0], w.getX())), y0 = (int) Math.floor(Math.min(r[1], w.getY()));
        int x1 = (int) Math.ceil(Math.max(r[2], w.getX() + w.getWidth())), y1 = (int) Math.ceil(Math.max(r[3], w.getY() + w.getHeight()));
        // isHovered may depend on state (shown / hidden): redone every PROBE_TTL_MS
        probe(w, x0, y0, x1, y1, 2, PROBE_TTL_MS, (x, y) -> Boolean.TRUE.equals(hm.invoke(w, x + 0.5, y + 0.5)) ? 0 : -1, clip);
    }

    /** {x0, y0, x1, y1}: the scaled box of ScaledButton / SummaryButton style widgets, else the widget's box. */
    private static float[] hitBox(AbstractWidget w) {
        if (cobblemon(w.getClass()) && get(w, "buttonX") instanceof Number bx && get(w, "buttonY") instanceof Number by
                && get(w, "buttonWidth") instanceof Number bw && get(w, "buttonHeight") instanceof Number bh) {
            float sc = get(w, "scale") instanceof Number n ? n.floatValue() : 1f;
            if (sc > 0f) {
                float x = bx.floatValue(), y = by.floatValue();
                return new float[]{x, y, x + bw.floatValue() * sc, y + bh.floatValue() * sc};
            }
        }
        return new float[]{w.getX(), w.getY(), w.getX() + w.getWidth(), w.getY() + w.getHeight()};
    }

    // ------------------------------------------------------------------ generic walk

    private static void walkScreen(Screen s) {
        List<Renderable> drawn = ((GamepadRenderablesAccessor) s).tcgshop$renderables();
        float[] clip = {0, 0, s.width, s.height};
        List<? extends GuiEventListener> children = s.children();
        for (int i = 0, k = children.size(); i < k; i++) {
            GuiEventListener l = children.get(i);
            if (l instanceof Renderable r && !containsRef(drawn, r)) continue; // addWidget-only: not drawn by the screen
            node(l, clip, 0);
        }
    }

    private static boolean containsRef(List<?> list, Object o) {
        for (int i = 0, k = list.size(); i < k; i++) if (list.get(i) == o) return true;
        return false;
    }

    private static void node(Object o, float[] clip, int depth) {
        if (!(o instanceof GuiEventListener l) || depth > MAX_DEPTH) return;
        Class<?> c = l.getClass();
        if (skipped(c)) return;
        if (l instanceof AbstractWidget w) {
            if (!w.visible || !w.active || !shown(w)) return;
            if (isa(c, PARENT_WIDGET)) {
                parent(w, clip, depth);
                return;
            }
            if (isa(c, "com.cobblemon.mod.common.client.gui.interact.wheel.InteractWheelButton")) {
                wheelButton(w, clip);
                return;
            }
            if (isa(c, "com.cobblemon.mod.common.client.gui.dialogue.widgets.DialogueBox")) { // click = next line
                widgetRect(w, clip);
                return;
            }
            if (l instanceof AbstractSelectionList<?> list) {
                rows(list, clip, depth);
                return;
            }
            if (isa(c, "com.cobblemon.mod.common.client.gui.VariableObjectSelectionList")) {
                variableRows(w, clip, depth);
                return;
            }
            if (l instanceof ContainerEventHandler ce) {
                nodes(ce.children(), clip, depth + 1);
                return;
            }
            if (!cobblemon(c)) {
                widgetRect(w, clip);
                return;
            }
            if (!clickable(c)) return; // labels, portraits, timers, type badges...
            cobbleWidget(w, clip);
        } else if (l instanceof ContainerEventHandler ce) {
            nodes(ce.children(), clip, depth + 1);
        }
    }

    private static void nodes(List<?> list, float[] clip, int depth) {
        if (list == null) return;
        for (int i = 0, k = list.size(); i < k; i++) node(list.get(i), clip, depth);
    }

    /** Text-only lists and drag-to-rotate models: never targets. */
    private static boolean skipped(Class<?> c) {
        return isa(c, "com.cobblemon.mod.common.client.gui.battle.widgets.BattleMessagePane")
                || isa(c, "com.cobblemon.mod.common.client.gui.summary.widgets.screens.moves.MoveDescriptionScrollList")
                || isa(c, "com.cobblemon.mod.common.client.gui.pokedex.widgets.InfoTextScrollWidget")
                || isa(c, "com.cobblemon.mod.common.client.gui.pokedex.widgets.MovesLearnsetWidget$MoveDescriptionWidget")
                || isa(c, "com.cobblemon.mod.common.client.gui.summary.widgets.ModelWidget")
                || isa(c, "com.cobblemon.mod.common.client.gui.trade.ModelWidget");
    }

    /** Cobblemon's own visibility / enabled flags on top of AbstractWidget's. */
    private static boolean shown(AbstractWidget w) {
        Class<?> c = w.getClass();
        if (!cobblemon(c)) return true;
        String sn = c.getSimpleName();
        switch (sn) {
            case "ScaledButton":
                return bool(w, "isVisible", true) && bool(w, "isWidgetActive", true);
            case "SummaryButton":
                return fn1(w, "renderRequirement", w, true) && fn1(w, "clickRequirement", w, true);
            case "InteractWheelButton":
                return bool(w, "isEnabled", true);
            case "DialogueOptionWidget":
                return bool(w, "selectable", true);
            case "PokeNavImageButton":
                return fn0(w, "canClick", true);
            default:
                return true;
        }
    }

    // ------------------------------------------------------------------ ParentWidget panels

    private static void parent(AbstractWidget w, float[] clip, int depth) {
        Class<?> c = w.getClass();
        String sn = c.getSimpleName();
        if (isa(c, "com.cobblemon.mod.common.client.gui.battle.subscreen.BattleActionSelection")) return; // battle()

        boolean kids = false;
        switch (sn) {
            case "StatWidget" -> { // summary stats: the stat tabs are drawn, not widgets
                statTabs(w, clip);
                // the children are the "other" page arrows: only on that page
                if (!"other".equals(statOption(w))) return;
            }
            case "StorageWidget" -> storage(w, clip, depth);
            case "PastureWidget" -> { // drawn by hand, not children
                node(get(w, "recallButton"), clip, depth + 1);
                node(get(w, "pastureScrollList"), clip, depth + 1);
            }
            default -> {
            }
        }

        Object list = call(w, "getChildren");
        if (list instanceof List<?> ch && !ch.isEmpty()) {
            int before = n;
            nodes(ch, clip, depth + 1);
            kids = n > before;
        }
        // buttons kept in fields and drawn by hand; these two types carry their own visibility
        for (Field f : buttonFields(c)) {
            Object b = read(f, w);
            if (b != null && !(list instanceof List<?> ch && containsRef(ch, b))) node(b, clip, depth + 1);
        }

        if (!clickable(c) || bigPanel(sn)) return;
        int ww = w.getWidth(), hh = w.getHeight();
        boolean small = kids ? ww <= 160 && hh <= 48 : ww * hh <= 160 * 100;
        if (small) widgetRect(w, clip);
    }

    /** Panels whose own click only forwards to parts already registered (or drags). */
    private static boolean bigPanel(String sn) {
        return switch (sn) {
            case "StorageWidget", "PastureWidget", "PartyWidget", "MovesWidget", "StatWidget", "MarksWidget",
                 "PokemonInfoWidget", "EvolutionTreeWidget", "MovesLearnsetWidget", "StatsWidget" -> true;
            default -> false;
        };
    }

    private static final Map<Class<?>, List<Field>> BUTTON_FIELDS = new ConcurrentHashMap<>();

    /** Declared ScaledButton / SummaryButton fields of a panel class (up to ParentWidget). */
    private static List<Field> buttonFields(Class<?> c) {
        return BUTTON_FIELDS.computeIfAbsent(c, k -> {
            List<Field> out = new ArrayList<>();
            for (Class<?> x = k; x != null && cobblemon(x) && !x.getName().equals(PARENT_WIDGET); x = x.getSuperclass()) {
                for (Field f : x.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    String tn = f.getType().getName();
                    if (!tn.endsWith(".ScaledButton") && !tn.endsWith(".SummaryButton")) continue;
                    if (x.getSimpleName().equals("StatWidget")) continue; // the "other" page arrows: see parent()
                    try {
                        f.setAccessible(true);
                        out.add(f);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
            return out.isEmpty() ? Collections.emptyList() : out;
        });
    }

    /** Summary stats tabs (stats / IVs / EVs / other / ride): cells of StatWidget.getTabIndexFromPos. */
    private static void statTabs(AbstractWidget w, float[] clip) {
        Method m = method(w.getClass(), "getTabIndexFromPos", double.class, double.class);
        if (m == null) return;
        // the tab strip runs along the bottom of the panel (y + 140 of a ~150 px panel in 1.7 / 1.8)
        int x0 = w.getX(), y1 = w.getY() + w.getHeight() + 12, y0 = Math.max(w.getY(), y1 - 60);
        probe(w, x0, y0, x0 + w.getWidth(), y1, 2, Long.MAX_VALUE,
                (x, y) -> ((Number) m.invoke(w, x + 0.5, y + 0.5)).intValue(), clip);
    }

    private static String statOption(AbstractWidget w) {
        Object opts = get(w, "statOptions");
        Object idx = get(w, "_statTabIndex");
        if (opts instanceof List<?> l && idx instanceof Integer i && i >= 0 && i < l.size()) return String.valueOf(l.get(i));
        return null;
    }

    /** PC storage: release / confirm buttons and the pasture panel are drawn by hand, not children. */
    private static void storage(AbstractWidget w, float[] clip, int depth) {
        boolean canDelete = Boolean.TRUE.equals(call(w, "canDeleteSelected"));
        if (bool(w, "displayConfirmRelease", false)) {
            if (canDelete) {
                hoverChecked(get(w, "releaseYesButton"), clip);
                hoverChecked(get(w, "releaseNoButton"), clip);
            }
        } else if (canDelete) {
            hoverChecked(get(w, "releaseButton"), clip);
        }
        Object pasture = get(w, "pastureWidget");
        if (pasture != null) node(pasture, clip, depth + 1);
    }

    /** A hand-drawn Cobblemon button (not a child of anything): its hit box. */
    private static void hoverChecked(Object o, float[] clip) {
        if (!(o instanceof AbstractWidget w) || !w.visible) return;
        cobbleWidget(w, clip);
    }

    // ------------------------------------------------------------------ lists

    /** Vanilla-style lists (Cobblemon ScrollingWidget, SummaryScrollList, pasture, config lists...): visible rows. */
    private static void rows(AbstractSelectionList<?> list, float[] parentClip, int depth) {
        float[] clip = {
                Math.max(parentClip[0], list.getX()), Math.max(parentClip[1], list.getY()),
                Math.min(parentClip[2], list.getX() + list.getWidth()), Math.min(parentClip[3], list.getY() + list.getHeight())};
        if (clip[2] <= clip[0] || clip[3] <= clip[1]) return;
        List<? extends GuiEventListener> entries = list.children();
        GamepadSelectionListAccessor acc = (GamepadSelectionListAccessor) list;
        int h = acc.tcgshop$itemHeight(), left = list.getRowLeft(), w = list.getRowWidth();
        for (int i = 0, k = entries.size(); i < k; i++) {
            int top = acc.tcgshop$rowTop(i);
            if (top > clip[3]) break;
            if (top + h < clip[1]) continue;
            GuiEventListener e = entries.get(i);
            float[] rowClip = {clip[0], Math.max(clip[1], top), clip[2], Math.min(clip[3], top + h)};
            if (e instanceof ContainerEventHandler ce) {
                if (rowClip[3] > rowClip[1]) nodes(ce.children(), rowClip, depth + 1);
                continue;
            }
            int bottom = h > 8 ? top + h - 4 : top + h;
            // cells may sit outside the row's nominal width (scroll bar side): probe across the whole list
            if (cells(e, list.getX(), top, list.getX() + list.getWidth(), top + h, rowClip, top, left)) continue;
            if (rowButtons(e, rowClip, depth)) continue;
            clipped(left, top, left + w, bottom, clip);
        }
    }

    /** Cobblemon's own variable-height list (1.7+ starter categories). */
    private static void variableRows(AbstractWidget list, float[] parentClip, int depth) {
        float[] clip = {
                Math.max(parentClip[0], list.getX()), Math.max(parentClip[1], list.getY()),
                Math.min(parentClip[2], list.getX() + list.getWidth()), Math.min(parentClip[3], list.getY() + list.getHeight())};
        if (clip[2] <= clip[0] || clip[3] <= clip[1]) return;
        Object entries = call(list, "getChildren");
        if (!(entries instanceof List<?> es)) return;
        Method rowTop = methodByName(list.getClass(), "getRowTop", 1);
        if (rowTop == null) return;
        int left = list.getX(), right = left + list.getWidth();
        for (Object e : es) {
            if (e == null) continue;
            Object t = invoke(rowTop, list, e);
            Object hh = call(e, "getHeight");
            if (!(t instanceof Integer top) || !(hh instanceof Integer h) || h <= 0) continue;
            if (top > clip[3]) break;
            if (top + h < clip[1]) continue;
            float[] rowClip = {clip[0], Math.max(clip[1], top), clip[2], Math.min(clip[3], top + h)};
            if (cells(e, left, top, right, top + h, rowClip, top, left)) continue;
            clipped(left, top, right, top + h, clip);
        }
    }

    /**
     * Rows holding several clickable cells (Pokedex entry rows, marks, TM types, starter category grids): their own hit
     * test probed over the row. True when the row has such a test (even if no cell is visible).
     */
    private static boolean cells(Object e, int x0, int y0, int x1, int y1, float[] clip, int rowTop, int rowLeft) {
        Class<?> c = e.getClass();
        if (!cobblemon(c)) return false;
        Method slot = method(c, "getHoveredSlotIndex", int.class, int.class);
        if (slot != null) {
            probe(e, x0, y0, x1, y1, 2, Long.MAX_VALUE, (x, y) -> ((Number) slot.invoke(e, x, y)).intValue(), clip);
            return true;
        }
        Method button = method(c, "getButtonHovered", int.class, int.class, double.class, double.class);
        if (button != null) {
            probe(e, x0, y0, x1, y1, 2, Long.MAX_VALUE,
                    (x, y) -> ((Number) button.invoke(e, rowTop, rowLeft, x + 0.5, y + 0.5)).intValue(), clip);
            return true;
        }
        return false;
    }

    private static final Map<Class<?>, List<Field>> ROW_WIDGETS = new ConcurrentHashMap<>();

    /** Rows whose click is a button inside them (evolution "select"...): those buttons instead of the whole row. */
    private static boolean rowButtons(Object e, float[] rowClip, int depth) {
        List<Field> fs = ROW_WIDGETS.computeIfAbsent(e.getClass(), k -> {
            List<Field> out = new ArrayList<>();
            if (cobblemon(k)) {
                for (Field f : k.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || !AbstractWidget.class.isAssignableFrom(f.getType())) continue;
                    try {
                        f.setAccessible(true);
                        out.add(f);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
            return out.isEmpty() ? Collections.emptyList() : out;
        });
        if (fs.isEmpty()) return false;
        boolean any = false;
        for (Field f : fs) {
            if (read(f, e) instanceof AbstractWidget w && w.visible && w.active && shown(w)) {
                int before = n;
                cobbleWidget(w, rowClip);
                any |= n > before;
            }
        }
        return any;
    }

    // ------------------------------------------------------------------ hit-test probing

    @FunctionalInterface
    private interface IntProbe {
        int at(int x, int y) throws Throwable;
    }

    private record Probed(int x0, int y0, int x1, int y1, long time, float[] rects) {}

    private static final Map<Object, Probed> PROBED = new WeakHashMap<>();
    private static final int MAX_CELLS = 64;
    /** Probes of state-dependent hit tests are redone after this long even if the area did not move. */
    private static final long PROBE_TTL_MS = 3000; // 2.3.0 fix: fewer reflective re-probes (hitch)

    /**
     * Splits an area into the cells an index hit test reports (one rectangle per index, bounding box of its samples).
     * Cached per object until the area moves (or ttlMs passes), so a still row costs nothing after its first frame.
     */
    private static void probe(Object key, int x0, int y0, int x1, int y1, int step, long ttlMs, IntProbe p, float[] clip) {
        if (x1 - x0 < 2 || y1 - y0 < 2) return;
        Probed c = PROBED.get(key);
        long now = System.currentTimeMillis();
        if (c == null || c.x0 != x0 || c.y0 != y0 || c.x1 != x1 || c.y1 != y1 || now - c.time > ttlMs) {
            while ((long) (x1 - x0) * (y1 - y0) / ((long) step * step) > 40_000) step++;
            int[] bx0 = new int[MAX_CELLS], by0 = new int[MAX_CELLS], bx1 = new int[MAX_CELLS], by1 = new int[MAX_CELLS];
            boolean[] seen = new boolean[MAX_CELLS];
            int found = 0;
            try {
                for (int y = y0; y < y1; y += step) {
                    for (int x = x0; x < x1; x += step) {
                        int i = p.at(x, y);
                        if (i < 0 || i >= MAX_CELLS) continue;
                        if (!seen[i]) {
                            seen[i] = true;
                            found++;
                            bx0[i] = x;
                            by0[i] = y;
                            bx1[i] = x + step;
                            by1[i] = y + step;
                        } else {
                            bx0[i] = Math.min(bx0[i], x);
                            by0[i] = Math.min(by0[i], y);
                            bx1[i] = Math.max(bx1[i], x + step);
                            by1[i] = Math.max(by1[i], y + step);
                        }
                    }
                }
            } catch (Throwable t) { // this element simply gets no cells (cached: not retried every frame)
                warn(key.getClass(), t);
                found = 0;
                java.util.Arrays.fill(seen, false);
            }
            float[] r = new float[found * 4];
            int o = 0;
            for (int i = 0; i < MAX_CELLS; i++) {
                if (!seen[i]) continue;
                r[o++] = bx0[i];
                r[o++] = by0[i];
                r[o++] = bx1[i];
                r[o++] = by1[i];
            }
            PROBED.put(key, c = new Probed(x0, y0, x1, y1, now, r));
        }
        float[] r = c.rects;
        for (int o = 0; o < r.length; o += 4) clipped(r[o], r[o + 1], r[o + 2], r[o + 3], clip);
    }

    // ------------------------------------------------------------------ interaction wheel

    /** A wheel option: its icon (the wedge's bounding box centre can lie in a neighbouring wedge). */
    private static void wheelButton(AbstractWidget w, float[] clip) {
        Object orientation = get(w, "orientation");
        Method icon = methodByName(w.getClass(), "getIconPosition", 1);
        float size = 16f; // ICON_SIZE 32 * ICON_SCALE 0.5
        if (icon != null && orientation != null) {
            Object pair = invoke(icon, w, orientation);
            Object a = call(pair, "getFirst"), b = call(pair, "getSecond");
            if (a instanceof Number fx && b instanceof Number fy) {
                float scale = 0.5f;
                float x = fx.floatValue() * scale, y = fy.floatValue() * scale;
                clipped(x, y, x + size, y + size, clip);
                return;
            }
        }
        float cx = w.getX() + w.getWidth() / 2f, cy = w.getY() + w.getHeight() / 2f;
        clipped(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2, clip);
    }

    // ------------------------------------------------------------------ battle

    /** Battle menu tiles: drawn by hand, hit-tested with isHovered (sizes from Cobblemon 1.7 / 1.8, checked live). */
    private static void battle(Screen s) {
        float[] clip = {0, 0, s.width, s.height};
        Object sel = call(s, "getCurrentActionSelection");
        if (sel != null) {
            for (String getter : new String[]{"getTiles", "getMoveTiles", "getTargetTiles"}) {
                if (call(sel, getter) instanceof List<?> tiles) for (Object t : tiles) tile(t, clip);
            }
            tile(call(sel, "getBackButton"), clip);
            if (call(sel, "getGimmickButtons") instanceof List<?> gimmicks) for (Object g : gimmicks) tile(g, clip);
            tile(call(sel, "getShiftButton"), clip);
            hoverChecked(call(sel, "getAcceptButton"), clip); // forfeit confirmation
            hoverChecked(call(sel, "getDeclineButton"), clip);
        }
        if (call(s, "getActor") == null) tile(call(s, "getSpecBackButton"), clip); // spectating
    }

    private static void tile(Object t, float[] clip) {
        if (t == null) return;
        float[] size = tileSize(t.getClass());
        if (size == null) return;
        // a target this move cannot hit, or a move with no PP / disabled (2.3.0 fix: move tiles too)
        if ((isa(t.getClass(), "com.cobblemon.mod.common.client.gui.battle.subscreen.BattleTargetSelection$TargetTile")
                || isa(t.getClass(), "com.cobblemon.mod.common.client.gui.battle.subscreen.BattleMoveSelection$MoveTile"))
                && Boolean.FALSE.equals(call(t, "getSelectable"))) return;
        if (!(call(t, "getX") instanceof Number nx) || !(call(t, "getY") instanceof Number ny)) return;
        float x = nx.floatValue(), y = ny.floatValue();
        if (hovered(t, x + size[0] / 2f, y + size[1] / 2f) == Boolean.FALSE) return;
        clipped(x, y, x + size[0], y + size[1], clip);
    }

    /** Hit-box sizes of the battle tiles, as their isHovered tests them. */
    private static float[] tileSize(Class<?> c) {
        String base = "com.cobblemon.mod.common.client.gui.battle.";
        if (isa(c, base + "widgets.BattleOptionTile")) return new float[]{90, 26};
        if (isa(c, base + "subscreen.BattleMoveSelection$MoveTile")) return new float[]{92, 24};
        if (isa(c, base + "subscreen.BattleTargetSelection$TargetTile")) return new float[]{93, 33};
        if (isa(c, base + "subscreen.BattleSwitchPokemonSelection$SwitchTile")) return new float[]{94, 29};
        if (isa(c, base + "subscreen.BattleBackButton")) return new float[]{29, 17};
        if (isa(c, base + "subscreen.BattleGimmickButton")) return new float[]{18, 17};
        if (isa(c, base + "subscreen.BattleShiftButton")) return new float[]{36, 17};
        return null;
    }

    // ------------------------------------------------------------------ LB / RB

    /**
     * Page Up / Page Down on a Cobblemon screen (LB / RB): summary tabs, Pokedex info tabs, otherwise the screen's
     * arrow / navigation buttons (PC boxes, wheel pages, starter preview). True when something was switched.
     */
    public static boolean page(Screen s, boolean next) {
        if (s == null || !cobblemon(s.getClass())) return false;
        try {
            switch (s.getClass().getSimpleName()) {
                case "Summary":
                    if (tabs(s, "summaryTabs", "mainScreenIndex", next)) return true;
                    break;
                case "PokedexGUI":
                    if (tabs(s, "tabButtons", "tabInfoIndex", next)) return true;
                    break;
                default:
                    break;
            }
            return arrows(s, next);
        } catch (Throwable t) {
            warn(s.getClass(), t);
            return false;
        }
    }

    /** Presses the previous / next usable tab button of a list field, starting from the index field (wraps). */
    private static boolean tabs(Screen s, String listField, String indexField, boolean next) {
        if (!(get(s, listField) instanceof List<?> tabs) || tabs.isEmpty()) return false;
        int cur = get(s, indexField) instanceof Integer i ? i : -1;
        int k = tabs.size();
        for (int step = 1; step < k + 1; step++) {
            int j = Math.floorMod((cur < 0 ? 0 : cur) + (next ? step : -step), k);
            if (j == cur) break;
            if (tabs.get(j) instanceof AbstractWidget w && w.visible && w.active && shown(w)) {
                press(w);
                return true;
            }
        }
        return false;
    }

    /** Arrow / navigation buttons drawn by the screen (direct children or one panel deep): left = LB, right = RB. */
    private static boolean arrows(Screen s, boolean next) {
        List<AbstractWidget> found = new ArrayList<>();
        List<Renderable> drawn = ((GamepadRenderablesAccessor) s).tcgshop$renderables();
        for (GuiEventListener l : s.children()) {
            if (l instanceof Renderable r && !containsRef(drawn, r)) continue;
            arrowCandidate(l, found);
            if (l instanceof AbstractWidget w && w.visible && isa(l.getClass(), PARENT_WIDGET)
                    && call(w, "getChildren") instanceof List<?> ch) {
                for (Object o : ch) arrowCandidate(o, found);
            }
        }
        if (found.isEmpty()) return false;
        AbstractWidget pick = null;
        if (found.size() == 1) {
            AbstractWidget only = found.get(0);
            Object dir = get(only, "isRight");
            if (dir == null) dir = get(only, "forward");
            boolean right = dir instanceof Boolean b ? b : only.getX() + only.getWidth() / 2f > s.width / 2f;
            if (right == next) pick = only;
        } else {
            for (AbstractWidget w : found) {
                if (pick == null) pick = w;
                else if (next ? w.getX() > pick.getX() : w.getX() < pick.getX()) pick = w;
            }
        }
        if (pick == null) return false;
        press(pick);
        return true;
    }

    private static void arrowCandidate(Object o, List<AbstractWidget> found) {
        if (!(o instanceof AbstractButton b) || !b.visible || !b.active || !cobblemon(b.getClass())) return;
        String sn = b.getClass().getSimpleName();
        if (sn.contains("Arrow") || sn.contains("Navigation")) found.add(b);
    }

    /** A real click at the button's centre (sounds, Cobblemon's own checks), else its plain press. */
    private static void press(AbstractWidget w) {
        float[] r = hitBox(w);
        double cx = (r[0] + r[2]) / 2.0, cy = (r[1] + r[3]) / 2.0;
        boolean used = w.mouseClicked(cx, cy, 0);
        if (used) w.mouseReleased(cx, cy, 0);
        else if (w instanceof AbstractButton b) b.onPress();
    }

    // ------------------------------------------------------------------ class checks

    private static final Map<Class<?>, Boolean> COBBLEMON = new ConcurrentHashMap<>();

    /** The class or one of its superclasses belongs to Cobblemon. */
    private static boolean cobblemon(Class<?> c) {
        return COBBLEMON.computeIfAbsent(c, k -> {
            for (Class<?> x = k; x != null && x != Object.class; x = x.getSuperclass()) {
                if (x.getName().startsWith(PKG)) return true;
            }
            return false;
        });
    }

    private static final Map<Class<?>, Map<String, Boolean>> ISA = new ConcurrentHashMap<>();

    /** The class is (or extends) the named class. */
    private static boolean isa(Class<?> c, String name) {
        return ISA.computeIfAbsent(c, k -> new ConcurrentHashMap<>()).computeIfAbsent(name, nm -> {
            for (Class<?> x = c; x != null && x != Object.class; x = x.getSuperclass()) if (x.getName().equals(nm)) return true;
            return false;
        });
    }

    private static final Map<Class<?>, Boolean> CLICKABLE = new ConcurrentHashMap<>();
    private static final Set<String> CLICK_METHODS = Set.of("mouseClicked", "method_25402", "onClick", "method_25348",
            "onPress", "method_25306");

    /** Buttons, text boxes, or a widget class (below AbstractWidget / ParentWidget) that handles clicks itself. */
    private static boolean clickable(Class<?> c) {
        return CLICKABLE.computeIfAbsent(c, k -> {
            if (AbstractButton.class.isAssignableFrom(k) || EditBox.class.isAssignableFrom(k)) return true;
            for (Class<?> x = k; x != null && x != AbstractWidget.class && !x.getName().equals(PARENT_WIDGET); x = x.getSuperclass()) {
                for (Method m : x.getDeclaredMethods()) if (CLICK_METHODS.contains(m.getName())) return true;
            }
            return false;
        });
    }

    // ------------------------------------------------------------------ reflection (cached, never throws)

    private static final Map<String, Method> METHODS = new ConcurrentHashMap<>();
    private static final Map<String, Field> FIELDS = new ConcurrentHashMap<>();
    private static final Method NO_METHOD;
    private static final Field NO_FIELD;

    static {
        try {
            NO_METHOD = Object.class.getDeclaredMethod("hashCode");
            NO_FIELD = Holder.class.getDeclaredField("none");
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static final class Holder {
        @SuppressWarnings("unused")
        private Object none;
    }

    /** A method of the class or a superclass by exact parameter types, made accessible; null when missing. */
    private static Method method(Class<?> c, String name, Class<?>... params) {
        if (c == null) return null;
        for (Class<?> p : params) if (p == null) return null;
        StringBuilder key = new StringBuilder(c.getName()).append('#').append(name);
        for (Class<?> p : params) key.append(',').append(p.getName());
        Method m = METHODS.computeIfAbsent(key.toString(), k -> {
            for (Class<?> x = c; x != null; x = x.getSuperclass()) {
                try {
                    Method found = x.getDeclaredMethod(name, params);
                    found.setAccessible(true);
                    return found;
                } catch (NoSuchMethodException ignored) {
                } catch (RuntimeException e) {
                    return NO_METHOD;
                }
            }
            return NO_METHOD;
        });
        return m == NO_METHOD ? null : m;
    }

    /** A method by name and parameter count (when a parameter type is a Cobblemon class). */
    private static Method methodByName(Class<?> c, String name, int params) {
        if (c == null) return null;
        Method m = METHODS.computeIfAbsent(c.getName() + "#" + name + "/" + params, k -> {
            for (Class<?> x = c; x != null; x = x.getSuperclass()) {
                for (Method found : x.getDeclaredMethods()) {
                    if (!found.getName().equals(name) || found.getParameterCount() != params || found.isBridge()) continue;
                    try {
                        found.setAccessible(true);
                        return found;
                    } catch (RuntimeException e) {
                        return NO_METHOD;
                    }
                }
            }
            return NO_METHOD;
        });
        return m == NO_METHOD ? null : m;
    }

    private static Object invoke(Method m, Object target, Object... args) {
        if (m == null || target == null) return null;
        try {
            return m.invoke(target, args);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** No-argument getter / method of the object; null when missing or failing. */
    private static Object call(Object target, String name) {
        if (target == null) return null;
        return invoke(method(target.getClass(), name), target);
    }

    /** isHovered(double, double) of a Cobblemon element: TRUE / FALSE, or null when it has no such test. */
    private static Boolean hovered(Object o, double x, double y) {
        Method m = method(o.getClass(), "isHovered", double.class, double.class);
        if (m == null) return null;
        return invoke(m, o, x, y) instanceof Boolean b ? b : null;
    }

    private static Field field(Class<?> c, String name) {
        Field f = FIELDS.computeIfAbsent(c.getName() + "#" + name, k -> {
            for (Class<?> x = c; x != null; x = x.getSuperclass()) {
                try {
                    Field found = x.getDeclaredField(name);
                    found.setAccessible(true);
                    return found;
                } catch (NoSuchFieldException ignored) {
                } catch (RuntimeException e) {
                    return NO_FIELD;
                }
            }
            return NO_FIELD;
        });
        return f == NO_FIELD ? null : f;
    }

    private static Object read(Field f, Object target) {
        try {
            return f.get(target);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Field value of the object (any declared visibility, superclasses included); null when missing. */
    private static Object get(Object target, String name) {
        if (target == null) return null;
        Field f = field(target.getClass(), name);
        return f == null ? null : read(f, target);
    }

    private static boolean bool(Object target, String name, boolean fallback) {
        return get(target, name) instanceof Boolean b ? b : fallback;
    }

    /** A kotlin Function0&lt;Boolean&gt; field, called; fallback when missing or not a Boolean. */
    private static boolean fn0(Object target, String name, boolean fallback) {
        Object f = get(target, name);
        if (f == null) return fallback;
        return invoke(functionInvoke(f.getClass(), 0), f) instanceof Boolean b ? b : fallback;
    }

    /** A kotlin Function1&lt;T, Boolean&gt; field, called with arg; fallback when missing or not a Boolean. */
    private static boolean fn1(Object target, String name, Object arg, boolean fallback) {
        Object f = get(target, name);
        if (f == null) return fallback;
        return invoke(functionInvoke(f.getClass(), 1), f, arg) instanceof Boolean b ? b : fallback;
    }

    private static final Map<Class<?>, Method[]> FUNCTION_INVOKE = new ConcurrentHashMap<>();

    /**
     * kotlin.jvm.functions.FunctionN.invoke of a lambda class, taken from the public interface (Kotlin lambdas can be
     * hidden / synthetic classes whose own methods are not reliably reachable by reflection).
     */
    private static Method functionInvoke(Class<?> c, int arity) {
        Method[] cached = FUNCTION_INVOKE.computeIfAbsent(c, k -> new Method[3]);
        if (arity < 0 || arity > 2) return null;
        if (cached[arity] == null) {
            Method found = NO_METHOD;
            String want = "kotlin.jvm.functions.Function" + arity;
            search:
            for (Class<?> x = c; x != null; x = x.getSuperclass()) {
                for (Class<?> itf : x.getInterfaces()) {
                    if (!itf.getName().equals(want)) continue;
                    for (Method m : itf.getMethods()) {
                        if (m.getName().equals("invoke") && m.getParameterCount() == arity) {
                            found = m;
                            break search;
                        }
                    }
                }
            }
            cached[arity] = found;
        }
        return cached[arity] == NO_METHOD ? null : cached[arity];
    }

    private static void warn(Class<?> c, Throwable t) {
        if (WARNED.add(c.getName())) {
            TcgShop.LOGGER.warn("Controller support: could not read the Cobblemon screen {} (automatic targets kept): {}",
                    c.getName(), t.toString());
        }
    }
}
