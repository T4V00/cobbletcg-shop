package dev.tcgshop.delivery;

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

/** 2.4.0: config/tcgshop-delivery.json, the couriers that bring what you buy on the phone. Applied with /tcgshop reload. */
public class DeliveryConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-delivery.json");
    public static final int VERSION = 1;

    public static DeliveryConfig INSTANCE = new DeliveryConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int configVersion = VERSION;
    /** false = phone purchases go straight into the inventory, as before 2.4.0. */
    public boolean enabled = true;
    /** Ticks between the order and its courier (20 = 1 second). */
    public int delayTicks = 1200;
    /** Most couriers around one player at once; the other orders wait for a free one. */
    public int maxCouriersPerPlayer = 6;
    /** Ticks a courier has to reach the player (time spent waiting for a busy player does not count). */
    public int courierTimeoutTicks = 900;
    /** Couriers sent for one order before it is dropped off without one. */
    public int maxAttempts = 3;
    /** Ticks before another courier is sent when one could not come. */
    public int retryTicks = 100;

    void sanitize() {
        delayTicks = clamp(delayTicks, 0, 72_000);
        maxCouriersPerPlayer = clamp(maxCouriersPerPlayer, 1, 16);
        courierTimeoutTicks = clamp(courierTimeoutTicks, 100, 12_000);
        maxAttempts = clamp(maxAttempts, 1, 20);
        retryTicks = clamp(retryTicks, 20, 6_000);
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit this file and run /tcgshop reload (operator) or restart.");
        _help.put("enabled", "true = what you buy on the phone is brought by a courier; false = it goes straight to the inventory. Orders already placed are "
                + "handed over at once when you turn it off.");
        _help.put("delayTicks", "Ticks between the order and its courier (20 per second; 1200 = 1 minute). It only counts down while the buyer is online.");
        _help.put("maxCouriersPerPlayer", "Couriers around one player at the same time; further orders wait their turn.");
        _help.put("courierTimeoutTicks", "A courier who has not reached you after this long gives up and the goods are dropped off by themselves.");
        _help.put("maxAttempts", "Couriers sent for one order (no ground to stand on, courier removed...) before it is dropped off without one.");
        _help.put("retryTicks", "Wait before the next try.");
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public static void load() {
        DeliveryConfig c = null;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, DeliveryConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values)", FILE, e);
        }
        if (c == null) c = new DeliveryConfig();
        c.configVersion = VERSION;
        c.sanitize();
        INSTANCE = c;
        try (Writer w = Files.newBufferedWriter(FILE)) {
            GSON.toJson(c, w);
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not save {}", FILE, e);
        }
    }
}
