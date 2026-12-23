package dev.tcgshop.world.gym;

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
 * 1.9.0 (Phase 5b): config/tcgshop-gyms.json. Placement numbers (chances, distances, slope, Cobbleverse avoid radius)
 * live in WorldLootConfig (tcgGym*); the grid in data/tcgshop/worldgen/structure_set/tcg_gyms.json.
 */
public class GymConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-gyms.json");

    public static GymConfig INSTANCE = new GymConfig();

    public Map<String, String> _help = new LinkedHashMap<>();

    /** Leaders and trainers accept challenges (false = the gyms still generate but nobody plays). */
    public boolean enabled = true;
    /** AI levels (0..4, 4 = challenger): trainers and leaders. */
    public int trainerLevel = 2, leaderLevel = 4;
    /** CobbleDollars for beating a trainer (first time per gym), a leader (badge) and the Champion of Champions. */
    public long trainerPrize = 2_500, leaderPrize = 40_000, championPrize = 250_000;
    /** A leader rematch after a lost best-of-3 waits this long (real minutes). */
    public int retryMinutes = 10;
    /**
     * Gym map: search radius and per-player cooldown (seconds). 1.9.0: the radius counts placement regions (rings of the
     * 40-chunk gym grid), not chunks: 12 rings reach about 480 chunks; each ring costs more than the last (main thread).
     */
    public int mapSearchRadius = 12, mapCooldownSeconds = 30;
    /** NPCs appear when a player is this close to the gym (blocks) and leave after this many seconds with nobody within 96. */
    public int spawnRadius = 48, despawnSeconds = 60;
    /** Add a Xaero's Minimap waypoint when a player finds a gym (client side; skipped without Xaero). */
    public boolean xaeroWaypoints = true;

    private void sanitize() {
        trainerLevel = Math.max(0, Math.min(4, trainerLevel));
        leaderLevel = Math.max(0, Math.min(4, leaderLevel));
        trainerPrize = Math.max(0, trainerPrize);
        leaderPrize = Math.max(0, leaderPrize);
        championPrize = Math.max(0, championPrize);
        retryMinutes = Math.max(0, Math.min(1440, retryMinutes));
        mapSearchRadius = Math.max(1, Math.min(32, mapSearchRadius)); // 1.9.0: rings, not chunks (was 16..256)
        mapCooldownSeconds = Math.max(0, Math.min(3600, mapCooldownSeconds));
        spawnRadius = Math.max(16, Math.min(96, spawnRadius));
        despawnSeconds = Math.max(10, Math.min(3600, despawnSeconds));
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit this file and use /tcgshop reload (operator) or restart.");
        _help.put("trainerLevel/leaderLevel", "AI level of the gym trainers and leaders: 0 easy, 1 normal, 2 hard, 3 champion, 4 challenger.");
        _help.put("trainerPrize/leaderPrize/championPrize", "CobbleDollars for the first win over a trainer, a leader (with the badge) and the Champion of Champions.");
        _help.put("retryMinutes", "Real minutes before a leader accepts a rematch after you lost the best-of-3.");
        _help.put("map*", "TCG Gym Map: search radius in placement regions (rings of the 40-chunk gym grid, 1..32; big values lag the server) and cooldown per player in seconds (its price: itemPrices \"tcgshop:tcg_gym_map\" in tcgshop-economy.json).");
        _help.put("spawnRadius/despawnSeconds", "Gym NPCs appear when a player is this close and leave after this many seconds with nobody within 96 blocks.");
        _help.put("placement", "Gym placement (chances, distances, slope, Cobbleverse avoid radius) is in tcgshop-worldloot.json (tcgGym*).");
    }

    public static void load() {
        GymConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, GymConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new GymConfig();
        c.sanitize();
        INSTANCE = c;
        if (!broken) save();
    }

    public static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer w = Files.newBufferedWriter(FILE)) { GSON.toJson(INSTANCE, w); }
        } catch (Exception e) {
            TcgShop.LOGGER.warn("Could not save {}", FILE, e);
        }
    }
}
