package dev.tcgshop.folk;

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

/** config/tcgshop-folk.json (2.7.0): the neighbours ({@link Townsfolk}). Applied with /tcgshop reload. */
public class FolkConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-folk.json");
    public static FolkConfig INSTANCE = new FolkConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public boolean enabled = true;
    /** Neighbours around a player who is in or near a village. */
    public int perVillage = 6;
    /** Chance per Minecraft day to meet somebody on the road, away from villages. */
    public double roadPerDay = 2.5;
    /** They hand you something small once a day. */
    public boolean gifts = true;

    void sanitize() {
        perVillage = Math.max(0, Math.min(30, perVillage));
        roadPerDay = Double.isNaN(roadPerDay) ? 0 : Math.max(0, Math.min(40, roadPerDay));
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit this file and run /tcgshop reload (operator) or restart.");
        _help.put("enabled", "false = no new neighbours or travellers. Those who moved into a building you bought stay.");
        _help.put("perVillage", "How many walk around near a player who is in a village.");
        _help.put("roadPerDay", "How often you meet one on the road, per Minecraft day.");
        _help.put("gifts", "true = most of them hand you something small once a day.");
    }

    public static void load() {
        FolkConfig c = null;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, FolkConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values)", FILE, e);
        }
        if (c == null) c = new FolkConfig();
        c.sanitize();
        INSTANCE = c;
        try (Writer w = Files.newBufferedWriter(FILE)) {
            GSON.toJson(c, w);
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not save {}", FILE, e);
        }
    }
}
