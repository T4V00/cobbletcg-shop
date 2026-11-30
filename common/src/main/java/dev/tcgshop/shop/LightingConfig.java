package dev.tcgshop.shop;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * config/tcgshop-lighting.json (1.4.0, F7): the light level of the Lighting collection ({@link LightingBlocks}). Block light
 * is baked into every block state when the blocks are registered, so these values apply on the next game start (not with
 * /tcgshop reload). Prices live with the other fixed prices (config/tcgshop-economy.json "itemPrices").
 */
public class LightingConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** Current file version (bump it and migrate old defaults in {@link #migrate} when a default changes). */
    public static final int VERSION = 1;

    public static LightingConfig INSTANCE = new LightingConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int configVersion = VERSION;

    /** Light level of the 30 ceiling lamps (1-15). */
    public int ceilingLampLight = 15;
    /** Highest light level of the 10 other lighting pieces (each keeps its own design level up to this cap, 1-15). */
    public int otherLightMax = 15;

    private void sanitize() {
        ceilingLampLight = Math.max(1, Math.min(15, ceilingLampLight));
        otherLightMax = Math.max(1, Math.min(15, otherLightMax));
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit this file and RESTART the game / server (block light is fixed when the blocks are registered; "
                + "/tcgshop reload does not change it). Use the same values on the server and on every client. Prices: "
                + "config/tcgshop-economy.json itemPrices (tcgshop:lamp_crystal_chandelier, tcgshop:light_wall_sconce...).");
        _help.put("ceilingLampLight", "Light level (1-15, default 15) of every ceiling lamp of the Lighting collection "
                + "(10 large, 10 medium, 10 small).");
        _help.put("otherLightMax", "Cap (1-15, default 15) for the 10 other lighting pieces (wall sconce 14, torchiere 15, desk lamp 13, "
                + "LED strip 10, neon tube 11, track spotlight 15, glow tile 12, shelf under-light 12, fairy lights 10, card light box 12): "
                + "each one gives min(its level, otherLightMax).");
    }

    /** Old files: replace a changed default only when the file still holds the old one (none yet: version 1 is the first). */
    private void migrate() {
        if (configVersion < VERSION) configVersion = VERSION;
    }

    public static void load() {
        Path file = Platform.INSTANCE.configDir().resolve("tcgshop-lighting.json");
        LightingConfig c = null;
        try {
            if (Files.exists(file)) try (Reader r = Files.newBufferedReader(file)) { c = GSON.fromJson(r, LightingConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values)", file, e);
        }
        if (c == null) c = new LightingConfig();
        c.migrate();
        c.sanitize();
        INSTANCE = c;
        try (Writer w = Files.newBufferedWriter(file)) {
            GSON.toJson(c, w);
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not save {}", file, e);
        }
    }
}
