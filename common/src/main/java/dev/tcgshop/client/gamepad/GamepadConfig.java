package dev.tcgshop.client.gamepad;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.masterball.api.platform.Platform;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 2.3.0: controller settings, saved in config/tcgshop-gamepad.json (client only). Combos are saved as text ("LB+A",
 * empty = unbound): {@link #menu} maps a menu action id ({@link MenuControls#ACTIONS}) to its combo, {@link #game} maps a
 * built-in game action ({@link GameControls#BUILTIN}) or any KeyMapping name ("key.jump", "key.cobblemon.summary"...)
 * to its combo. Missing entries get their default on load, so a binding the player cleared stays cleared.
 */
public final class GamepadConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-gamepad.json");

    private static GamepadConfig instance = new GamepadConfig();
    /** Mods that bring their own controller support (mode "auto" stays off when one of them is loaded). */
    private static Boolean otherControllerMod;

    public Map<String, String> _help = new LinkedHashMap<>();
    /** "auto" (on unless Controlify / MidnightControls is installed), "on" or "off". */
    public String mode = "auto";
    public float lookSensitivity = 1.0f;
    public float cursorSpeed = 1.0f;
    public float deadzone = 0.15f;
    public float triggerThreshold = 0.5f;
    public boolean invertY = false;
    /** D-pad snapping between buttons in menus (and the highlight ring). */
    public boolean snapping = true;
    public Map<String, String> menu = new LinkedHashMap<>();
    public Map<String, String> game = new LinkedHashMap<>();

    public static GamepadConfig get() {
        return instance;
    }

    /** Is the built-in controller support on? */
    public boolean enabled() {
        return switch (mode) {
            case "on" -> true;
            case "off" -> false;
            default -> !otherControllerMod();
        };
    }

    public static boolean otherControllerMod() {
        if (otherControllerMod == null) {
            Platform p = Platform.INSTANCE;
            otherControllerMod = p.isModLoaded("controlify") || p.isModLoaded("midnightcontrols");
        }
        return otherControllerMod;
    }

    // ------------------------------------------------------------------ defaults

    public static Map<String, String> defaultMenu() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("click", "A");
        m.put("right_click", "X");
        m.put("shift_click", "Y");
        m.put("shift_hold", "LT");
        m.put("back", "B");
        m.put("back_alt", "START");
        m.put("page_prev", "LB");
        m.put("page_next", "RB");
        m.put("snap_up", "UP");
        m.put("snap_down", "DOWN");
        m.put("snap_left", "LEFT");
        m.put("snap_right", "RIGHT");
        return m;
    }

    public static Map<String, String> defaultGame() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(GameControls.PAUSE, "START");
        m.put(GameControls.HOTBAR_PREV, "LB");
        m.put(GameControls.HOTBAR_NEXT, "RB");
        m.put("key.jump", "A");
        m.put("key.sneak", "B");
        m.put("key.drop", "X");
        m.put("key.inventory", "Y");
        m.put("key.use", "LT");
        m.put("key.attack", "RT");
        m.put("key.sprint", "LS");
        m.put("key.pickItem", "RS");
        m.put("key.togglePerspective", "UP");
        m.put("key.swapOffhand", "DOWN");
        m.put("key.chat", "RIGHT");
        m.put("key.playerlist", "LEFT");
        // this mod: BACK (View / Share) is the modifier
        m.put("key.tcgshop.open_binder", "BACK+Y");
        m.put("key.tcgshop.options", "BACK+X");
        m.put("key.tcgshop.answer_call", "BACK+A");
        m.put("key.tcgshop.progress_details", "BACK+B");
        // Cobblemon (skipped at runtime when it is not installed)
        m.put("key.cobblemon.throwpartypokemon", "BACK+RT");
        m.put("key.cobblemon.upshiftparty", "BACK+UP");
        m.put("key.cobblemon.downshiftparty", "BACK+DOWN");
        m.put("key.cobblemon.summary", "BACK+RIGHT");
        m.put("key.cobblemon.pokenavigator", "BACK+LEFT");
        m.put("key.cobblemon.pokedex", "BACK+LB");
        return m;
    }

    // ------------------------------------------------------------------ load / save

    public static void load() {
        GamepadConfig c = null;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) {
                c = GSON.fromJson(r, GamepadConfig.class);
            }
        } catch (Exception e) {
            dev.tcgshop.TcgShop.LOGGER.warn("Could not read {}", FILE, e);
        }
        instance = c != null ? c : new GamepadConfig();
        instance.sanitize();
        save();
    }

    public static void save() {
        try (Writer w = Files.newBufferedWriter(FILE)) {
            GSON.toJson(instance, w);
        } catch (Exception e) {
            dev.tcgshop.TcgShop.LOGGER.warn("Could not save {}", FILE, e);
        }
        // deferred to the start of the next frame: save() runs from inside a controller click (a combo update)
        GamepadClient.bindingsChanged();
    }

    /** Clamps the numbers, normalizes the combos and fills in missing defaults. */
    public void sanitize() {
        if (!"on".equals(mode) && !"off".equals(mode)) mode = "auto";
        lookSensitivity = clamp(lookSensitivity, 0.1f, 3f, 1f);
        cursorSpeed = clamp(cursorSpeed, 0.2f, 3f, 1f);
        deadzone = clamp(deadzone, 0.05f, 0.5f, 0.15f);
        triggerThreshold = clamp(triggerThreshold, 0.1f, 0.9f, 0.5f);
        menu = normalize(menu, defaultMenu(), true);
        game = normalize(game, defaultGame(), false);
        _help = new LinkedHashMap<>();
        _help.put("mode", "auto = on unless Controlify or MidnightControls is installed; on; off");
        _help.put("combos", "Buttons joined with '+', e.g. \"BACK+Y\". Empty = unbound. Buttons: "
                + "A B X Y LB RB LT RT BACK START GUIDE LS RS UP DOWN LEFT RIGHT");
        _help.put("menu", "Menu actions: " + String.join(", ", MenuControls.ACTIONS));
        _help.put("game", "Built-in actions (pause, hotbar_prev, hotbar_next) or any key mapping name (key.jump...)");
    }

    private static Map<String, String> normalize(Map<String, String> in, Map<String, String> defaults, boolean onlyKnown) {
        Map<String, String> out = new LinkedHashMap<>();
        if (in != null) in.forEach((k, v) -> {
            if (k == null || k.isBlank()) return;
            if (onlyKnown && !defaults.containsKey(k)) return;
            out.put(k, Pad.format(Pad.parse(v)));
        });
        defaults.forEach(out::putIfAbsent);
        return out;
    }

    private static float clamp(float v, float min, float max, float def) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return def;
        return Math.max(min, Math.min(max, v));
    }

    /** Restores every binding (menus and game) to its default; keeps the other settings. */
    public void resetBindings() {
        menu = defaultMenu();
        game = defaultGame();
    }
}
