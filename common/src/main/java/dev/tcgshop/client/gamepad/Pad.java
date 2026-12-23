package dev.tcgshop.client.gamepad;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/**
 * 2.3.0: controller support. The buttons of a standard (SDL-mapped) gamepad as GLFW reports them, plus both triggers
 * read as digital buttons (past GamepadConfig.triggerThreshold). A combo is a bit mask of these buttons (bit = ordinal);
 * its text form, as saved in config/tcgshop-gamepad.json, is the names joined by "+" ("LB+A"), empty = unbound.
 * The enum order is the display order (modifiers first, face buttons last).
 */
public enum Pad {
    BACK(GLFW.GLFW_GAMEPAD_BUTTON_BACK, "View", "Share"),
    START(GLFW.GLFW_GAMEPAD_BUTTON_START, "Menu", "Options"),
    GUIDE(GLFW.GLFW_GAMEPAD_BUTTON_GUIDE, "Guide", "PS"),
    LB(GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER, "LB", "L1"),
    RB(GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER, "RB", "R1"),
    LT(-1, "LT", "L2"),
    RT(-1, "RT", "R2"),
    LS(GLFW.GLFW_GAMEPAD_BUTTON_LEFT_THUMB, "LS", "L3"),
    RS(GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_THUMB, "RS", "R3"),
    UP(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP, null, null),
    DOWN(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN, null, null),
    LEFT(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT, null, null),
    RIGHT(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, null, null),
    A(GLFW.GLFW_GAMEPAD_BUTTON_A, "A", "Cross"),
    B(GLFW.GLFW_GAMEPAD_BUTTON_B, "B", "Circle"),
    X(GLFW.GLFW_GAMEPAD_BUTTON_X, "X", "Square"),
    Y(GLFW.GLFW_GAMEPAD_BUTTON_Y, "Y", "Triangle");

    private static final Pad[] VALUES = values();

    /** GLFW gamepad button index, -1 for the triggers (read from the axes). */
    public final int glfw;
    private final String xbox, playStation;

    Pad(int glfw, String xbox, String playStation) {
        this.glfw = glfw;
        this.xbox = xbox;
        this.playStation = playStation;
    }

    public int bit() {
        return 1 << ordinal();
    }

    /** Glyph name on the connected controller family (Xbox or PlayStation); the D-pad is translated. */
    public Component glyph(boolean ps) {
        if (xbox == null) return Component.translatable("tcgshop.gamepad.btn." + name().toLowerCase(Locale.ROOT));
        return Component.literal(ps ? playStation : xbox);
    }

    // ------------------------------------------------------------------ combos

    /** Parses "LB+A" (case-insensitive, spaces ignored); unknown names are skipped, "" or nothing valid = 0 (unbound). */
    public static int parse(String text) {
        if (text == null || text.isBlank()) return 0;
        int mask = 0;
        for (String part : text.split("\\+")) {
            String p = part.trim().toUpperCase(Locale.ROOT);
            for (Pad b : VALUES) if (b.name().equals(p)) mask |= b.bit();
        }
        return mask;
    }

    /** Text form saved in the config ("LB+A"); 0 = "". */
    public static String format(int mask) {
        StringBuilder sb = new StringBuilder();
        for (Pad b : VALUES) {
            if ((mask & b.bit()) == 0) continue;
            if (!sb.isEmpty()) sb.append('+');
            sb.append(b.name());
        }
        return sb.toString();
    }

    /** Display form with the controller's glyph names ("L1 + Cross"); 0 = "Unbound". */
    public static Component label(int mask, boolean ps) {
        if (mask == 0) return Component.translatable("tcgshop.gamepad.unbound");
        MutableComponent out = Component.empty();
        boolean first = true;
        for (Pad b : VALUES) {
            if ((mask & b.bit()) == 0) continue;
            if (!first) out.append(" + ");
            out.append(b.glyph(ps));
            first = false;
        }
        return out;
    }

    public static int count(int mask) {
        return Integer.bitCount(mask);
    }

    public static Pad[] all() {
        return VALUES;
    }
}
