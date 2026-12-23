package dev.tcgshop.client.gamepad;

import net.minecraft.Util;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;

import java.util.Locale;

/**
 * 2.3.0: controller support. Reads the first connected gamepad straight from GLFW (glfwJoystickIsGamepad /
 * glfwGetGamepadState, SDL mappings built into GLFW), once per frame on the render thread. Hot-plug: a missing pad is
 * looked for again every second, a pad that disappears is dropped at once.
 */
public final class GamepadInput {
    private GamepadInput() {}

    private static final GLFWGamepadState STATE = GLFWGamepadState.create();
    private static final long RESCAN_MS = 1000;

    private static int jid = -1;
    private static String name = "";
    private static boolean playStation;
    private static long nextScan;
    /** 2.3.0: the first poll after a (re)connect reports no press edges (a stuck trigger / button never "presses"). */
    private static boolean fresh;
    /** Buttons seen released at least once since the pad connected (a button stuck down is never controller input). */
    private static int seenUp;
    /** Each stick was seen at rest (inside the deadzone) since the pad connected / at the previous poll. */
    private static boolean lRested, rRested, lWasIn, rWasIn;
    /** Results of the last poll for the activation logic of GamepadClient (see {@link #woke} / {@link #activity}). */
    private static boolean stickWake, stickActive;

    /** Buttons held now / held at the previous poll / pressed since the previous poll (bit masks of {@link Pad}). */
    static int held, prevHeld, pressed;
    /** Sticks (-1..1, y down positive, raw: no deadzone) and triggers (0..1). */
    static float lx, ly, rx, ry, lt, rt;

    /** Polls the pad; false when none is connected (then every state is cleared). */
    static boolean poll(float triggerThreshold, float deadzone) {
        if (GLFW.glfwGetWindowAttrib(net.minecraft.client.Minecraft.getInstance().getWindow().getWindow(), GLFW.GLFW_FOCUSED) == 0) {
            clear(); // 2.7.0: the pad is being used in another window: GLFW reads it anyway
            fresh = true;
            return false;
        }
        if (jid >= 0 && !GLFW.glfwJoystickIsGamepad(jid)) drop();
        if (jid < 0) {
            long now = Util.getMillis();
            if (now >= nextScan) {
                nextScan = now + RESCAN_MS;
                scan();
            }
        }
        if (jid < 0 || !GLFW.glfwGetGamepadState(jid, STATE)) {
            clear();
            return false;
        }
        int h = 0;
        for (Pad b : Pad.all()) if (b.glfw >= 0 && STATE.buttons(b.glfw) == GLFW.GLFW_PRESS) h |= b.bit();
        lx = STATE.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_X);
        ly = STATE.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_Y);
        rx = STATE.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_X);
        ry = STATE.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_Y);
        lt = (STATE.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_TRIGGER) + 1f) / 2f; // GLFW reports triggers as -1 (rest) .. 1
        rt = (STATE.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER) + 1f) / 2f;
        if (lt > triggerThreshold) h |= Pad.LT.bit();
        if (rt > triggerThreshold) h |= Pad.RT.bit();
        prevHeld = fresh ? h : held;
        fresh = false;
        held = h;
        pressed = h & ~prevHeld;
        seenUp |= ~h;
        // sticks: a stick only counts as input once it was seen at rest (a drifting / misreported axis never wakes it)
        boolean lIn = lx * lx + ly * ly <= deadzone * deadzone, rIn = rx * rx + ry * ry <= deadzone * deadzone;
        stickWake = (!lIn && lWasIn) || (!rIn && rWasIn);
        if (lIn) lRested = true;
        if (rIn) rRested = true;
        stickActive = (!lIn && lRested) || (!rIn && rRested);
        lWasIn = lIn;
        rWasIn = rIn;
        // a stick never seen at rest since the pad connected (drift, a misreported axis) drives nothing
        if (!lRested) lx = ly = 0;
        if (!rRested) rx = ry = 0;
        return true;
    }

    /** 2.3.0: a real input this poll that may turn the controller support on: a new press, or a stick leaving rest. */
    static boolean woke() {
        return pressed != 0 || stickWake;
    }

    /** 2.3.0: the controller is being used this poll (keeps it on): a press, a held button, a tilted stick. */
    static boolean activity() {
        return pressed != 0 || (held & seenUp) != 0 || stickActive;
    }

    private static void scan() {
        for (int j = GLFW.GLFW_JOYSTICK_1; j <= GLFW.GLFW_JOYSTICK_LAST; j++) {
            if (!GLFW.glfwJoystickIsGamepad(j)) continue;
            jid = j;
            fresh = true;
            seenUp = 0;
            lRested = rRested = lWasIn = rWasIn = false;
            String n = GLFW.glfwGetGamepadName(j);
            name = n != null ? n : "Gamepad";
            String l = name.toLowerCase(Locale.ROOT);
            playStation = l.contains("ps3") || l.contains("ps4") || l.contains("ps5") || name.contains("PS")
                    || l.contains("dualsense") || l.contains("dualshock") || l.contains("wireless controller");
            dev.tcgshop.TcgShop.LOGGER.info("Controller connected: {} (joystick {})", name, j);
            return;
        }
    }

    private static void drop() {
        dev.tcgshop.TcgShop.LOGGER.info("Controller disconnected: {}", name);
        jid = -1;
        name = "";
        nextScan = 0;
    }

    /** Forgets the button / stick state (no pad, or the support turned off: nothing stale is read later). */
    static void clear() {
        held = prevHeld = pressed = 0;
        lx = ly = rx = ry = lt = rt = 0;
        stickWake = stickActive = false;
        lWasIn = rWasIn = false;
        fresh = true; // the next poll sees whatever is held as already held, not as a press
    }

    public static boolean connected() {
        return jid >= 0;
    }

    public static String name() {
        return name;
    }

    /** PlayStation glyphs (Cross / Circle / L1...) instead of Xbox ones. */
    public static boolean playStation() {
        return playStation;
    }

    /** Buttons held right now (for the binding capture of the settings screen). */
    public static int held() {
        return held;
    }

    /**
     * Radial deadzone: the stick vector rescaled so it starts at 0 just past the deadzone and reaches 1 at full tilt.
     * Writes {x, y, magnitude} into out.
     */
    static void stick(float x, float y, float deadzone, float[] out) {
        float m = (float) Math.sqrt(x * x + y * y);
        if (m <= deadzone || m < 1e-4f) {
            out[0] = out[1] = out[2] = 0;
            return;
        }
        float scaled = Math.min(1f, (Math.min(1f, m) - deadzone) / (1f - deadzone));
        out[0] = x / m * scaled;
        out[1] = y / m * scaled;
        out[2] = scaled;
    }
}
