package dev.tcgshop.client.gamepad;

import com.mojang.blaze3d.platform.Window;
import dev.tcgshop.mixin.client.GamepadCreativeAccessor;
import dev.tcgshop.mixin.client.GamepadMouseInvoker;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 2.3.0: controller support in menus (any screen: vanilla, modded, ours). The left stick moves the real cursor (it
 * slows to 45% over a target), the D-pad snaps it to the next target in that direction ({@link Hotspots}), and the
 * rebindable {@link #ACTIONS} send real mouse / key input through MouseHandler / KeyboardHandler, so hover, drag and
 * every screen's own key handling just work: click (A, hold = drag), right click (X), shift click (Y), Shift held (LT),
 * Escape (B / START), previous / next page or tab (LB / RB: Page Up / Page Down, else the vanilla tab bar's Ctrl+Tab /
 * Ctrl+Shift+Tab, else the creative inventory tabs), right stick = mouse wheel.
 * Last input wins: moving the real mouse hides the controller highlight until the controller is used again.
 */
public final class MenuControls {
    private MenuControls() {}

    public static final String[] ACTIONS = {"click", "right_click", "shift_click", "shift_hold", "back", "back_alt",
            "page_prev", "page_next", "snap_up", "snap_down", "snap_left", "snap_right"};

    /** Cursor speed at full tilt and cursorSpeed 1, GUI pixels per second. */
    private static final double CURSOR_PX_PER_SEC = 320.0;
    private static final double MAGNET = 0.45;
    private static final long SNAP_DELAY_MS = 380, SNAP_REPEAT_MS = 120;
    private static final double SCROLL_PER_SEC = 14.0;

    private static final ComboEngine ENGINE = new ComboEngine();
    private static final float[] STICK = new float[3];
    private static final double[] CX = new double[1], CY = new double[1];

    /** The controller was the last input (draw the highlight); false once the real mouse moves. */
    private static boolean controllerLast;
    /** Last cursor position we set (window coordinates), to tell our moves from the real mouse; NaN = none. */
    private static double setWX = Double.NaN, setWY = Double.NaN;
    /**
     * Precise controller cursor in WINDOW coordinates (sub-pixel stick moves). Kept in window coordinates so a GUI
     * scale change or a window resize never warps it; GUI coordinates are derived from it each time ({@link #gx}).
     */
    private static double wx, wy;
    private static boolean shiftHold, shiftClick;
    /** Set only during a synthetic Ctrl(+Shift)+Tab (LB / RB on a vanilla tab bar). */
    private static boolean controlPulse, shiftPulse;
    private static String snapHeld;
    private static long snapNext;
    private static double scrollV, scrollH;
    private static Screen lastScreen;

    private static final ComboEngine.Sink SINK = new ComboEngine.Sink() {
        @Override
        public void press(String id) {
            Minecraft mc = Minecraft.getInstance();
            controllerLast = true;
            switch (id) {
                case "click" -> mouse(mc, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS);
                case "right_click" -> mouse(mc, GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_PRESS);
                case "shift_click" -> {
                    shiftClick = true;
                    mouse(mc, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS);
                }
                case "shift_hold" -> shiftHold = true;
                case "back", "back_alt" -> {
                    // Escape may close the screen (KeyMapping.setAll then reads the Shift keys): no controller Shift now
                    shiftHold = shiftClick = false;
                    key(mc, GLFW.GLFW_KEY_ESCAPE);
                }
                case "page_prev" -> page(mc, false);
                case "page_next" -> page(mc, true);
                case "snap_up", "snap_down", "snap_left", "snap_right" -> {
                    snap(mc, id);
                    snapHeld = id;
                    snapNext = Util.getMillis() + SNAP_DELAY_MS;
                }
                default -> {
                }
            }
        }

        @Override
        public void release(String id) {
            Minecraft mc = Minecraft.getInstance();
            switch (id) {
                case "click" -> mouse(mc, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE);
                case "right_click" -> mouse(mc, GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_RELEASE);
                case "shift_click" -> {
                    mouse(mc, GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE);
                    shiftClick = false;
                }
                case "shift_hold" -> shiftHold = false;
                default -> {
                    if (id.equals(snapHeld)) snapHeld = null;
                }
            }
        }
    };

    /**
     * Rebuilds the menu matcher. Lockout guard: when "click" is unbound (a hand-edited config), A clicks anyway; when
     * both "back" entries are unbound, B goes back anyway (the settings screen refuses to leave them empty).
     */
    static void reload(GamepadConfig cfg) {
        Map<String, String> combos = new LinkedHashMap<>(cfg.menu);
        if (Pad.parse(combos.get("click")) == 0) combos.put("click", Pad.format(Pad.A.bit()));
        if (Pad.parse(combos.get("back")) == 0 && Pad.parse(combos.get("back_alt")) == 0)
            combos.put("back", Pad.format(Pad.B.bit()));
        ENGINE.load(combos, SINK);
    }

    /** Leaving the menu mode (screen closed, controller gone): buttons are released, nothing stays held. */
    static void leave() {
        ENGINE.releaseAll(SINK);
        shiftHold = shiftClick = false;
        controlPulse = shiftPulse = false;
        snapHeld = null;
        scrollV = scrollH = 0;
        lastScreen = null;
        Hotspots.clear();
    }

    /** Shift held by the controller (LT, or during a Y shift click). */
    static boolean shiftDown() {
        return shiftHold || shiftClick;
    }

    /** Shift of a synthetic Ctrl+Shift+Tab (only during that call). */
    static boolean shiftPulse() {
        return shiftPulse;
    }

    /** Ctrl of a synthetic Ctrl+Tab (only during that call). */
    static boolean controlPulse() {
        return controlPulse;
    }

    static boolean controllerLast() {
        return controllerLast;
    }

    /** A cursor position (window coordinates) the controller itself set (not a real mouse move). */
    static boolean ownCursor(double x, double y) {
        return !Double.isNaN(setWX) && Math.abs(x - setWX) <= 2 && Math.abs(y - setWY) <= 2;
    }

    /** Controller cursor, GUI coordinates (derived from the window position with the current GUI scale). */
    private static double gx(Window win) {
        return wx * win.getGuiScaledWidth() / Math.max(1, win.getScreenWidth());
    }

    private static double gy(Window win) {
        return wy * win.getGuiScaledHeight() / Math.max(1, win.getScreenHeight());
    }

    /** Once per frame while a screen is open. */
    static void frame(Minecraft mc, Screen screen, GamepadConfig cfg, float dt) {
        Window win = mc.getWindow();
        long handle = win.getWindow();
        if (screen != lastScreen) { // another screen: the old one's targets are gone (the new one fills them as it draws)
            lastScreen = screen;
            Hotspots.screenChanged(screen);
            snapHeld = null;
        }
        // real mouse moved since our last set: it wins (highlight off, start again from where it is)
        GLFW.glfwGetCursorPos(handle, CX, CY);
        if (Double.isNaN(setWX) || Math.abs(CX[0] - setWX) > 2 || Math.abs(CY[0] - setWY) > 2) {
            if (!Double.isNaN(setWX)) controllerLast = false;
            setWX = setWY = Double.NaN;
            wx = mc.mouseHandler.xpos();
            wy = mc.mouseHandler.ypos();
        }

        ENGINE.update(GamepadInput.held, GamepadInput.pressed, SINK);
        if (mc.screen != screen) return; // an action closed or replaced the screen
        if (snapHeld != null && ENGINE.isOn(snapHeld) && Util.getMillis() >= snapNext) {
            snapNext = Util.getMillis() + SNAP_REPEAT_MS;
            snap(mc, snapHeld);
        }

        // left stick: cursor
        GamepadInput.stick(GamepadInput.lx, GamepadInput.ly, cfg.deadzone, STICK);
        if (STICK[2] > 0) {
            double mag = STICK[2];
            double speed = CURSOR_PX_PER_SEC * cfg.cursorSpeed * (0.12 + 0.88 * mag * mag);
            double gx = gx(win), gy = gy(win);
            if (Hotspots.at(gx, gy) >= 0) speed *= MAGNET;
            double nx = STICK[0] / mag, ny = STICK[1] / mag;
            moveTo(mc, gx + nx * speed * dt, gy + ny * speed * dt);
        }

        // right stick: mouse wheel (vertical and horizontal), repeat rate by deflection
        GamepadInput.stick(GamepadInput.rx, GamepadInput.ry, cfg.deadzone, STICK);
        if (STICK[2] > 0) {
            scrollV = scrollAxis(mc, scrollV, -STICK[1], dt, false);
            scrollH = scrollAxis(mc, scrollH, STICK[0], dt, true);
        } else scrollV = scrollH = 0;
    }

    /** One axis of the wheel: 0 = at rest; the first notch comes at once, then the rate grows with the tilt. */
    private static double scrollAxis(Minecraft mc, double acc, float v, float dt, boolean horizontal) {
        if (Math.abs(v) < 0.2f) return 0;
        double sign = Math.signum(v);
        if (acc == 0 || Math.signum(acc) != sign) {
            notch(mc, sign, horizontal);
            return sign * 1e-6; // engaged: the next notch waits for the rate
        }
        acc += sign * v * v * SCROLL_PER_SEC * dt;
        while (Math.abs(acc) >= 1) {
            notch(mc, sign, horizontal);
            acc -= sign;
        }
        return acc == 0 ? sign * 1e-6 : acc;
    }

    private static void notch(Minecraft mc, double sign, boolean horizontal) {
        controllerLast = true;
        GamepadMouseInvoker inv = (GamepadMouseInvoker) mc.mouseHandler;
        long handle = mc.getWindow().getWindow();
        GamepadClient.syntheticBegin();
        try {
            if (horizontal) inv.tcgshop$onScroll(handle, sign, 0);
            else inv.tcgshop$onScroll(handle, 0, sign);
        } finally {
            GamepadClient.syntheticEnd();
        }
    }

    /** Moves the real cursor to a GUI position (GLFW cursor + MouseHandler.onMove, so hover and drag update). */
    private static void moveTo(Minecraft mc, double x, double y) {
        Window win = mc.getWindow();
        int gw = Math.max(1, win.getGuiScaledWidth()), gh = Math.max(1, win.getGuiScaledHeight());
        double gx = Math.max(0, Math.min(gw - 0.5, x));
        double gy = Math.max(0, Math.min(gh - 0.5, y));
        wx = gx * win.getScreenWidth() / gw;
        wy = gy * win.getScreenHeight() / gh;
        long handle = win.getWindow();
        GLFW.glfwSetCursorPos(handle, wx, wy);
        GLFW.glfwGetCursorPos(handle, CX, CY); // the OS may round it: compare against what it really is
        setWX = CX[0];
        setWY = CY[0];
        GamepadClient.syntheticBegin();
        try {
            ((GamepadMouseInvoker) mc.mouseHandler).tcgshop$onMove(handle, wx, wy);
        } finally {
            GamepadClient.syntheticEnd();
        }
        controllerLast = true;
    }

    private static void mouse(Minecraft mc, int button, int action) {
        int mods = shiftDown() ? GLFW.GLFW_MOD_SHIFT : 0;
        GamepadClient.syntheticBegin();
        try {
            ((GamepadMouseInvoker) mc.mouseHandler).tcgshop$onPress(mc.getWindow().getWindow(), button, action, mods);
        } finally {
            GamepadClient.syntheticEnd();
        }
    }

    private static void key(Minecraft mc, int key) {
        long handle = mc.getWindow().getWindow();
        int scan = GLFW.glfwGetKeyScancode(key);
        GamepadClient.syntheticBegin();
        try {
            mc.keyboardHandler.keyPress(handle, key, scan, GLFW.GLFW_PRESS, 0);
            mc.keyboardHandler.keyPress(handle, key, scan, GLFW.GLFW_RELEASE, 0);
        } finally {
            GamepadClient.syntheticEnd();
        }
    }

    // ------------------------------------------------------------------ LB / RB

    /**
     * Previous / next page or tab: Page Up / Page Down straight to the screen first (our screens, many mods); when the
     * screen does not take it, a vanilla tab bar (Create World...) gets Ctrl+Tab / Ctrl+Shift+Tab, and the creative
     * inventory switches to the previous / next tab of its current page.
     */
    private static void page(Minecraft mc, boolean next) {
        Screen screen = mc.screen;
        if (screen == null) return;
        int key = next ? GLFW.GLFW_KEY_PAGE_DOWN : GLFW.GLFW_KEY_PAGE_UP;
        int scan = GLFW.glfwGetKeyScancode(key);
        // 2.3.0 fix: vanilla AbstractContainerScreen.keyPressed returns true for every key on Fabric, so the creative
        // inventory is handled first
        if (screen instanceof CreativeModeInventoryScreen creative) {
            creativeTab(creative, next);
            return;
        }
        boolean used = screen.keyPressed(key, scan, 0);
        if (mc.screen == screen) screen.keyReleased(key, scan, 0);
        if (used || mc.screen != screen) return;
        if (screen instanceof CreativeModeInventoryScreen creative) {
            creativeTab(creative, next);
            return;
        }
        TabNavigationBar bar = tabBar(screen);
        if (bar == null) return;
        controlPulse = true; // TabNavigationBar reads Screen.hasControlDown / hasShiftDown (GamepadScreenMixin)
        shiftPulse = !next;
        try {
            bar.keyPressed(GLFW.GLFW_KEY_TAB);
        } finally {
            controlPulse = shiftPulse = false;
        }
    }

    @Nullable
    private static TabNavigationBar tabBar(Screen screen) {
        for (GuiEventListener l : screen.children()) if (l instanceof TabNavigationBar bar) return bar;
        return null;
    }

    private static void creativeTab(CreativeModeInventoryScreen screen, boolean next) {
        List<CreativeModeTab> tabs = creativePageTabs(screen);
        if (tabs.isEmpty()) return;
        int i = tabs.indexOf(GamepadCreativeAccessor.tcgshop$selectedTab());
        int j = i < 0 ? 0 : Math.floorMod(i + (next ? 1 : -1), tabs.size());
        ((GamepadCreativeAccessor) screen).tcgshop$selectTab(tabs.get(j));
    }

    private static boolean pageLookup;
    @Nullable
    private static Method currentPage, groupsOnPage, visibleTabs;

    /**
     * The creative tabs on the page shown now. NeoForge (getCurrentPage().getVisibleTabs()) and Fabric API
     * (getItemGroupsOnPage(getCurrentPage())) both paginate the tabs; found by reflection so common code needs neither.
     * Plain vanilla: every displayed tab. The page arrows stay ordinary buttons (snap targets).
     */
    private static List<CreativeModeTab> creativePageTabs(CreativeModeInventoryScreen screen) {
        List<?> raw = null;
        try {
            if (!pageLookup) {
                pageLookup = true;
                currentPage = find(screen.getClass(), "getCurrentPage");
                groupsOnPage = find(screen.getClass(), "getItemGroupsOnPage", int.class);
            }
            if (currentPage != null) {
                Object page = currentPage.invoke(screen);
                if (page instanceof Integer n && groupsOnPage != null) raw = (List<?>) groupsOnPage.invoke(screen, n);
                else if (page != null) {
                    if (visibleTabs == null) visibleTabs = find(page.getClass(), "getVisibleTabs");
                    if (visibleTabs != null) raw = (List<?>) visibleTabs.invoke(page);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            raw = null; // unknown pagination: fall back to every tab
        }
        if (raw == null) raw = CreativeModeTabs.tabs();
        List<CreativeModeTab> out = new ArrayList<>(raw.size());
        for (Object o : raw) if (o instanceof CreativeModeTab t && t.shouldDisplay()) out.add(t);
        return out;
    }

    @Nullable
    private static Method find(Class<?> c, String name, Class<?>... args) {
        try {
            return c.getMethod(name, args);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ snapping

    /** D-pad: to the best target in that direction; with no target under the cursor, to the nearest one first. */
    private static void snap(Minecraft mc, String id) {
        if (!GamepadConfig.get().snapping || Hotspots.count() == 0) return;
        int dx = 0, dy = 0;
        switch (id) {
            case "snap_up" -> dy = -1;
            case "snap_down" -> dy = 1;
            case "snap_left" -> dx = -1;
            default -> dx = 1;
        }
        Window win = mc.getWindow();
        double gx = gx(win), gy = gy(win);
        int under = Hotspots.at(gx, gy);
        int target;
        if (under < 0) target = Hotspots.nearest(gx, gy);
        else target = Hotspots.towards(Hotspots.centerX(under), Hotspots.centerY(under), dx, dy, under);
        if (target >= 0) moveTo(mc, Hotspots.centerX(target), Hotspots.centerY(target));
    }

    /** After the screen drew (SCREEN_RENDER): a pulsing ring around the target under the controller cursor. */
    static void renderHighlight(GuiGraphics ctx) {
        if (!controllerLast || !GamepadConfig.get().snapping) return;
        String hid = dev.tcgshop.client.hud.HudElements.HIGHLIGHT; // 2.3.0: HUD layout: switch, size (padding / thickness), opacity
        if (!dev.tcgshop.client.hud.Hud.shown(hid)) return;
        float hs = dev.tcgshop.client.hud.Hud.scale(hid), ho = dev.tcgshop.client.hud.Hud.opacity(hid);
        int pad = Math.round(2 * hs), th = Math.max(1, Math.round(hs));
        Window win = Minecraft.getInstance().getWindow();
        int i = Hotspots.at(gx(win), gy(win));
        if (i < 0) return;
        float[] r = Hotspots.rect(i);
        int x0 = (int) Math.floor(r[0]) - pad, y0 = (int) Math.floor(r[1]) - pad, x1 = (int) Math.ceil(r[2]) + pad, y1 = (int) Math.ceil(r[3]) + pad;
        double t = Util.getMillis() / 1000.0;
        int a = Math.round((150 + (int) (90 * (0.5 + 0.5 * Math.sin(t * 5)))) * ho);
        int color = (a << 24) | 0xFFD34D;
        var pose = ctx.pose();
        pose.pushPose();
        pose.translate(0, 0, 500);
        ctx.fill(x0, y0, x1, y0 + th, color);
        ctx.fill(x0, y1 - th, x1, y1, color);
        ctx.fill(x0, y0 + th, x0 + th, y1 - th, color);
        ctx.fill(x1 - th, y0 + th, x1, y1 - th, color);
        int soft = (a / 3 << 24) | 0xFFD34D; // outer glow
        ctx.fill(x0 - 1, y0 - 1, x1 + 1, y0, soft);
        ctx.fill(x0 - 1, y1, x1 + 1, y1 + 1, soft);
        ctx.fill(x0 - 1, y0, x0, y1, soft);
        ctx.fill(x1, y0, x1 + 1, y1, soft);
        pose.popPose();
    }
}
