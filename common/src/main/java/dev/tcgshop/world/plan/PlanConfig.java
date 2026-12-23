package dev.tcgshop.world.plan;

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

/** config/tcgshop-plans.json (2.7.0): the buildings you can buy ({@link BuildingPlans}). Applied with /tcgshop reload. */
public class PlanConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-plans.json");
    public static PlanConfig INSTANCE = new PlanConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    /** false = nobody sells plans (the ones players already have still work). */
    public boolean enabled = true;
    /** Somebody moves into the small shops, the clinic, the day care and the workshop when they are finished. */
    public boolean residents = true;
    public double priceMultiplier = 1.0;
    /** Plan id -> price (before the difficulty). 0 = that plan is not sold. */
    public Map<String, Long> prices = new LinkedHashMap<>();

    void sanitize() {
        priceMultiplier = Math.max(0, Math.min(1000, priceMultiplier));
        if (prices == null) prices = new LinkedHashMap<>();
        for (BuildingPlans.Plan p : BuildingPlans.ALL) if (prices.get(p.id()) == null) prices.put(p.id(), p.price());
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit this file and run /tcgshop reload (operator) or restart.");
        _help.put("enabled", "false = plans are not sold any more; plans players already own keep working.");
        _help.put("residents", "true = a neighbour moves into the small shops, the clinic, the day care and the workshop when the build ends.");
        _help.put("prices", "Plan id -> price before the difficulty. 0 = not sold. Create plans are only sold with Create installed.");
    }

    public long price(String id) {
        return Math.round(Math.max(0, prices.getOrDefault(id, 0L)) * priceMultiplier);
    }

    public static void load() {
        PlanConfig c = null;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, PlanConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values)", FILE, e);
        }
        if (c == null) c = new PlanConfig();
        c.sanitize();
        INSTANCE = c;
        try (Writer w = Files.newBufferedWriter(FILE)) {
            GSON.toJson(c, w);
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not save {}", FILE, e);
        }
    }
}
