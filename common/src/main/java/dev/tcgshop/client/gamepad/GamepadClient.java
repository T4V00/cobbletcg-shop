package dev.tcgshop.client.gamepad;

import dev.masterball.api.platform.event.ClientEvents;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * 2.3.0: built-in game controller support (no extra dependency: GLFW gamepad API, which Minecraft's LWJGL ships). Polled
 * once per frame from MouseHandler.handleAccumulatedMovement (GamepadMouseMixin); with a screen open it drives the
 * menu cursor ({@link MenuControls}), in the world it drives movement, camera and key bindings ({@link GameControls}).
 * Settings: {@link GamepadConfig} (config/tcgshop-gamepad.json), edited in {@link GamepadScreen} (Mod options ->
 * Controller). Mode "auto" stays off when Controlify or MidnightControls is installed.
 *
 * <p>A connected pad only becomes active after a real input from it (a button press, or a stick leaving the deadzone
 * after having been at rest), so a pad left on the desk or a device with a drifting axis never moves anything. It goes
 * inactive again after {@link #IDLE_MS} without controller input while the mouse / keyboard is being used.
 */
public final class GamepadClient {
    private GamepadClient() {}

    private enum Mode { NONE, MENU, GAME }

    /** Controller idle this long while the mouse / keyboard is used: the controller support steps back. */
    private static final long IDLE_MS = 10_000;

    private static Mode mode = Mode.NONE;
    private static boolean active, loaded, broken;
    /** The config was saved: the bindings are rebuilt at the start of the next frame (never inside a combo update). */
    private static boolean bindingsDirty;
    private static long lastNanos;
    /** Last controller input / last real mouse or keyboard input (Util.getMillis). */
    private static long padMillis, kbmMillis;
    /** Depth of our own synthetic mouse / key events (they are not "the player used the mouse / keyboard"). */
    private static int synthetic;

    public static void init() {
        GamepadConfig.load();
        ClientEvents.SCREEN_RENDER.register((screen, ctx, mouseX, mouseY, delta) -> {
            if (active && mode == Mode.MENU) MenuControls.renderHighlight(ctx);
        });
        ClientEvents.DISCONNECT.register(mc -> switchMode(Mode.NONE));
    }

    /** The controller is in use (connected, support on, woken by a real input; hotspot navigation runs then). */
    public static boolean active() {
        return active;
    }

    /** Support on and a pad connected (it may still be waiting for its first input): hotspots are collected then. */
    static boolean ready() {
        return !broken && GamepadConfig.get().enabled() && GamepadInput.connected();
    }

    /**
     * Shift held by the controller in a menu (Screen.hasShiftDown / InputConstants.isKeyDown mixins). Only while a
     * screen is open: closing a screen runs KeyMapping.setAll, which must not read the controller's Shift as the
     * physical one (sneak would stick).
     */
    public static boolean shiftDown() {
        if (MenuControls.shiftPulse()) return true;
        return active && mode == Mode.MENU && Minecraft.getInstance().screen != null && MenuControls.shiftDown();
    }

    /** Ctrl reads as held only during a synthetic Ctrl+Tab of LB / RB (Screen.hasControlDown mixin). */
    public static boolean controlDown() {
        return MenuControls.controlPulse();
    }

    /** GamepadConfig.save: rebuild the matchers at the start of the next frame. */
    static void bindingsChanged() {
        bindingsDirty = true;
    }

    private static void rebuildBindings() {
        bindingsDirty = false;
        GamepadConfig cfg = GamepadConfig.get();
        MenuControls.reload(cfg);
        GameControls.reload(cfg);
        loaded = true;
    }

    // ------------------------------------------------------------------ real mouse / keyboard (mixins)

    /** Around our own MouseHandler / KeyboardHandler calls, so they do not count as mouse / keyboard use. */
    static void syntheticBegin() {
        synthetic++;
    }

    static void syntheticEnd() {
        if (synthetic > 0) synthetic--;
    }

    /** MouseHandler.onPress / onScroll, KeyboardHandler.keyPress HEAD (GamepadMouseMixin, GamepadKeyboardMixin). */
    public static void onKeyboardMouse() {
        if (synthetic == 0) kbmMillis = Util.getMillis();
    }

    /** MouseHandler.onMove HEAD: a move to where the controller put the cursor is not the real mouse. */
    public static void onMouseMove(double x, double y) {
        if (synthetic == 0 && !MenuControls.ownCursor(x, y)) kbmMillis = Util.getMillis();
    }

    // ------------------------------------------------------------------ frame

    /** Once per frame, on the render thread, before the mouse movement of the frame is handled. */
    public static void onFrame() {
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0f : Math.min(0.1f, (now - lastNanos) / 1_000_000_000f);
        lastNanos = now;
        if (broken) return;
        try {
            frame(Minecraft.getInstance(), dt);
        } catch (RuntimeException e) {
            // never break the game loop over controller input: log it once and turn the support off for this session
            dev.tcgshop.TcgShop.LOGGER.error("Controller input failed; built-in controller support is off until restart", e);
            broken = true;
            active = false;
            try {
                switchMode(Mode.NONE);
            } catch (RuntimeException ignored) {
                // already failing: nothing more to release
            } finally {
                synthetic = 0;
            }
        }
    }

    private static void frame(Minecraft mc, float dt) {
        if (!loaded || bindingsDirty) rebuildBindings();
        GamepadConfig cfg = GamepadConfig.get();
        if (!cfg.enabled()) {
            GamepadInput.clear(); // nothing stale is read later (the settings screen's capture, a re-enable)
            deactivate();
            return;
        }
        if (!GamepadInput.poll(cfg.triggerThreshold, cfg.deadzone)) {
            deactivate();
            return;
        }
        long nowMs = Util.getMillis();
        if (!active) {
            if (!GamepadInput.woke()) return; // connected but untouched: the mouse and keyboard keep full control
            active = true;
            padMillis = nowMs;
        } else if (GamepadInput.activity()) {
            padMillis = nowMs;
        } else if (nowMs - padMillis > IDLE_MS && kbmMillis > padMillis) {
            deactivate(); // the player went back to the mouse / keyboard
            return;
        }
        if (!mc.isWindowActive() || mc.getOverlay() != null) {
            switchMode(Mode.NONE);
            return;
        }
        Screen screen = mc.screen;
        Mode want = screen != null ? Mode.MENU : mc.player != null ? Mode.GAME : Mode.NONE;
        switchMode(want);
        if (GamepadScreen.capturing(screen)) {
            MenuControls.leave(); // the settings screen is reading raw buttons for a new combo
            return;
        }
        if (want == Mode.MENU) MenuControls.frame(mc, screen, cfg, dt);
        else if (want == Mode.GAME) GameControls.frame(mc, cfg, dt);
    }

    private static void deactivate() {
        if (!active) return;
        switchMode(Mode.NONE);
        active = false;
    }

    private static void switchMode(Mode next) {
        if (next == mode) return;
        if (mode == Mode.MENU) MenuControls.leave();
        if (mode == Mode.GAME) GameControls.leave();
        mode = next;
    }
}
