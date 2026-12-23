package dev.tcgshop.bandolier;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** 2.3.0: config/tcgshop-bandolier.json (server side; the client gets the cap with every screen update). */
public final class BandolierConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-bandolier.json");

    public static BandolierConfig INSTANCE = new BandolierConfig();

    /** Most balls of ONE type a bandolier holds (1..100000). Lowering it never deletes stored balls, it only stops deposits. */
    public int maxPerType = 300;
    /** Balls on the ground go straight into a carried / equipped bandolier (each bandolier can still turn it off). */
    public boolean groundPickup = true;
    /** Volume of the soft pickup sound (0 = silent). */
    public double pickupSoundVolume = 0.35;

    public int cap() {
        return Math.max(1, Math.min(100_000, maxPerType));
    }

    public static void load() {
        try {
            if (Files.exists(FILE)) {
                try (Reader r = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                    BandolierConfig c = GSON.fromJson(r, BandolierConfig.class);
                    if (c != null) INSTANCE = c;
                }
            }
            Files.createDirectories(FILE.getParent());
            try (Writer w = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8)) {
                GSON.toJson(INSTANCE, w);
            }
        } catch (Exception ex) {
            TcgShop.LOGGER.warn("[bandolier] could not read {}: {}", FILE, ex.toString());
        }
    }
}
