package dev.tcgshop.client.gamepad;

import com.mojang.blaze3d.platform.InputConstants;
import dev.tcgshop.mixin.client.GamepadKeyMappingAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ToggleKeyMapping;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * 2.3.0: controller support in the world (no screen open). Left stick = analog movement ({@link #applyMovement}, from
 * KeyboardInput.tick), right stick = camera (every frame, quadratic response), and combos bound to any KeyMapping
 * (vanilla, this mod, Cobblemon, any mod: held = setDown(true), the press edge = one click) or to the built-in actions
 * {@link #BUILTIN} (pause, previous / next hotbar slot).
 *
 * <p>NeoForge note: NeoForge's KeyMapping.isDown() also requires the mapping's key modifier (Ctrl / Shift / Alt) to be
 * physically held. A mapping the player bound with a modifier (e.g. Ctrl+K) therefore never reads as held from the
 * controller there; its clicks (consumeClick) still work, so press-type actions are fine. Such mappings are not
 * re-asserted every frame ({@link #hasKeyModifier}). Fabric has no key modifiers.
 */
public final class GameControls {
    private GameControls() {}

    public static final String PAUSE = "pause", HOTBAR_PREV = "hotbar_prev", HOTBAR_NEXT = "hotbar_next";
    public static final String[] BUILTIN = {PAUSE, HOTBAR_PREV, HOTBAR_NEXT};

    /** Peak camera speed at full tilt and sensitivity 1, degrees per second. */
    private static final double LOOK_DEG_PER_SEC = 260.0;

    private static final ComboEngine ENGINE = new ComboEngine();
    private static final Map<String, KeyMapping> BY_NAME = new HashMap<>();
    private static KeyMapping[] indexed;
    private static final float[] STICK = new float[3];
    private static boolean inGame;

    private static final ComboEngine.Sink SINK = new ComboEngine.Sink() {
        @Override
        public void press(String id) {
            Minecraft mc = Minecraft.getInstance();
            switch (id) {
                case PAUSE -> {
                    if (mc.screen == null) mc.pauseGame(false);
                }
                case HOTBAR_PREV -> hotbar(mc.player, -1);
                case HOTBAR_NEXT -> hotbar(mc.player, 1);
                default -> {
                    KeyMapping k = mapping(id);
                    if (k == null) return;
                    k.setDown(true);
                    GamepadKeyMappingAccessor acc = (GamepadKeyMappingAccessor) k;
                    acc.tcgshop$setClickCount(acc.tcgshop$getClickCount() + 1);
                }
            }
        }

        @Override
        public void release(String id) {
            KeyMapping k = mapping(id);
            if (k == null) return;
            // the physical key of the mapping is still held (in the world): the keyboard hold goes on (do not cancel it)
            if (Minecraft.getInstance().screen == null && physicallyDown(k)) {
                // a toggle key in toggle mode flips on setDown(true): leave it as it is
                if (!(k instanceof ToggleKeyMapping)) k.setDown(true);
                return;
            }
            // a toggle key in toggle mode ignores setDown(false): it only flips on presses
            k.setDown(false);
        }
    };

    private static void hotbar(@Nullable LocalPlayer player, int dir) {
        if (player == null || player.isSpectator()) return;
        Inventory inv = player.getInventory();
        inv.selected = Math.floorMod(inv.selected + dir, Inventory.getSelectionSize());
    }

    /** 2.3.0: the key / mouse button the mapping is bound to is held on the real keyboard / mouse right now. */
    private static boolean physicallyDown(KeyMapping k) {
        try {
            InputConstants.Key key = ((GamepadKeyMappingAccessor) k).tcgshop$key();
            if (key == null || key.getValue() < 0) return false;
            long window = Minecraft.getInstance().getWindow().getWindow();
            if (key.getType() == InputConstants.Type.KEYSYM) return InputConstants.isKeyDown(window, key.getValue());
            if (key.getType() == InputConstants.Type.MOUSE) return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        } catch (RuntimeException ignored) {
            // an odd modded mapping: treat it as not held
        }
        return false;
    }

    private static boolean modifierLookup;
    @Nullable
    private static Method getKeyModifier;

    /** NeoForge: the mapping is bound with a key modifier (KeyMapping.getKeyModifier() != NONE); always false on Fabric. */
    private static boolean hasKeyModifier(KeyMapping k) {
        try {
            if (!modifierLookup) {
                modifierLookup = true;
                getKeyModifier = KeyMapping.class.getMethod("getKeyModifier");
            }
            if (getKeyModifier == null) return false;
            Object m = getKeyModifier.invoke(k);
            return m instanceof Enum<?> e && !"NONE".equals(e.name());
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    @Nullable
    static KeyMapping mapping(String name) {
        KeyMapping[] all = Minecraft.getInstance().options.keyMappings;
        if (all != indexed) { // mods may add mappings late (the array is replaced then)
            BY_NAME.clear();
            for (KeyMapping k : all) BY_NAME.put(k.getName(), k);
            indexed = all;
        }
        return BY_NAME.get(name);
    }

    static void reload(GamepadConfig cfg) {
        ENGINE.load(cfg.game, SINK);
    }

    /** Leaving the world mode (a screen opened, controller gone): everything held is released. */
    static void leave() {
        inGame = false;
        ENGINE.releaseAll(SINK);
    }

    /** Once per frame with no screen open and a player in the world. */
    static void frame(Minecraft mc, GamepadConfig cfg, float dt) {
        inGame = true;
        ENGINE.update(GamepadInput.held, GamepadInput.pressed, SINK);
        // keep held mappings down (KeyMapping.setAll / releaseAll may reset them); toggle keys only change on edges.
        // NeoForge mappings with a key modifier read as up whatever we set (see the class note): not re-asserted.
        for (String id : ENGINE.onIds()) {
            KeyMapping k = mapping(id);
            if (k != null && !(k instanceof ToggleKeyMapping) && !k.isDown() && !hasKeyModifier(k)) k.setDown(true);
        }
        look(mc, cfg, dt);
    }

    private static void look(Minecraft mc, GamepadConfig cfg, float dt) {
        LocalPlayer p = mc.player;
        if (p == null || mc.isPaused()) return;
        GamepadInput.stick(GamepadInput.rx, GamepadInput.ry, cfg.deadzone, STICK);
        if (STICK[2] <= 0) return;
        // quadratic response: fine aim near the center, full speed at the rim
        double curve = STICK[2] * STICK[2], speed = LOOK_DEG_PER_SEC * cfg.lookSensitivity * curve * dt;
        double nx = STICK[0] / STICK[2], ny = STICK[1] / STICK[2];
        double yaw = nx * speed, pitch = ny * speed * (cfg.invertY ? -1 : 1);
        // Entity.turn takes mouse units (0.15 degree each)
        p.turn(yaw / 0.15, pitch / 0.15);
    }

    /** KeyboardInput.tick TAIL: the tilted left stick replaces the movement keys (analog). */
    public static void applyMovement(Input input, boolean sneaking, float sneakFactor) {
        if (!inGame || !GamepadClient.active()) return;
        GamepadInput.stick(GamepadInput.lx, GamepadInput.ly, GamepadConfig.get().deadzone, STICK);
        if (STICK[2] <= 0) return;
        float forward = -STICK[1], left = -STICK[0];
        input.forwardImpulse = forward;
        input.leftImpulse = left;
        input.up = forward > 0.3f;
        input.down = forward < -0.3f;
        input.left = left > 0.3f;
        input.right = left < -0.3f;
        if (sneaking) {
            input.forwardImpulse *= sneakFactor;
            input.leftImpulse *= sneakFactor;
        }
    }
}
