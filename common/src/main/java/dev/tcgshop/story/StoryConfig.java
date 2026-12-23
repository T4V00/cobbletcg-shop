package dev.tcgshop.story;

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
 * 2.3.0: config/tcgshop-story.json, the story mode (Prof. Oak, Don Cobbledome, the Title Match and the Fair Market).
 * Server side; reloaded by /tcgshop reload through {@link #load}.
 */
public class StoryConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-story.json");

    public static StoryConfig INSTANCE = new StoryConfig();

    public Map<String, String> _help = new LinkedHashMap<>();

    /** Master switch: false = no prologue, no What's New, no story calls; partners and calls behave like before 2.3.0. */
    public boolean enabled = true;
    /** Don Cobbledome's short messages at story beats (phone contact "Cobbledome Holdings"). */
    public boolean donMessages = true;
    /** Prof. Oak's short texts (first visit to the Nether / the End). */
    public boolean oakTexts = true;

    /** Title Match: the AI level (0 easy .. 4 challenger), format and forced pool deck of Don Cobbledome. */
    public int titleMatchLevel = 4;
    public String titleMatchFormat = "standard";
    public String titleMatchDeck = "don_portfolio";
    /** Real minutes between two Title Match attempts (after a loss). */
    public int titleMatchRetryMinutes = 5;
    /** Real minutes between the Title Match win (Oak's champion call) and Oak's last call (the epilogue). */
    public int epilogueDelayMinutes = 15;

    /**
     * Fair Market: a permanent per-world modifier switched on by the first Title Match won. fairMarketBuyMult scales
     * what players pay for cards, packs and sealed products in NPC markets (phone Market, Wholesaler, village card shops;
     * 0.8 = 20% cheaper); fairMarketCustomerMult scales customer arrivals in every shop (1.25 = 25% more); with
     * fairMarketNoScalpers scalpers stop spawning (natural spawns and shop visits).
     */
    public boolean fairMarketEnabled = true;
    public double fairMarketBuyMult = 0.8;
    public double fairMarketCustomerMult = 1.25;
    public boolean fairMarketNoScalpers = true;

    private void sanitize() {
        titleMatchLevel = Math.max(0, Math.min(4, titleMatchLevel));
        if (titleMatchFormat == null || titleMatchFormat.isBlank()) titleMatchFormat = "standard";
        if (titleMatchDeck == null) titleMatchDeck = "don_portfolio";
        titleMatchRetryMinutes = Math.max(0, Math.min(1440, titleMatchRetryMinutes));
        epilogueDelayMinutes = Math.max(0, Math.min(1440, epilogueDelayMinutes));
        fairMarketBuyMult = fairMarketBuyMult > 0 && fairMarketBuyMult <= 1.5 ? fairMarketBuyMult : 0.8;
        fairMarketCustomerMult = fairMarketCustomerMult > 0 && fairMarketCustomerMult <= 5 ? fairMarketCustomerMult : 1.25;
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit and use /tcgshop reload (operator) or restart.");
        _help.put("enabled", "2.3.0: story mode. New players see Prof. Oak's prologue the first time they use a phone; players from older versions get a What's New screen and choose. false = no story at all (calls and partners work like before).");
        _help.put("donMessages/oakTexts", "Don Cobbledome's messages at story beats and Prof. Oak's short texts.");
        _help.put("titleMatch*", "The finale: a TCG duel against Don Cobbledome (needs the Cobbledome buyout piece and all 15 TCG Gym badges). Level 0-4, format, his forced pool deck id (data/tcgshop/ptcg_decks), minutes between attempts.");
        _help.put("epilogueDelayMinutes", "Real minutes between the Title Match win and Prof. Oak's last call.");
        _help.put("fairMarket*", "Fair Market, switched on for the whole world by the first Title Match won: buy prices of cards / packs / sealed products in NPC markets x fairMarketBuyMult (0.8 = -20%), customer arrivals x fairMarketCustomerMult, scalpers stop spawning (fairMarketNoScalpers). fairMarketEnabled = false keeps prices as they are.");
    }

    public static void load() {
        StoryConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, StoryConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new StoryConfig();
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
