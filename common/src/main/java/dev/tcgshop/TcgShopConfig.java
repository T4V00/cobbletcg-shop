package dev.tcgshop;

import dev.masterball.api.platform.Platform;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/** config/tcgshop.json */
public class TcgShopConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop.json");

    public static TcgShopConfig INSTANCE = new TcgShopConfig();
    /** Last error when reading the file (null = fine). If the JSON is broken it is NOT overwritten and a warning is shown. */
    public static String lastError;

    /** 1.3: explanation of some keys (rewritten on every load; editing it does nothing). */
    public java.util.Map<String, String> _help = new java.util.LinkedHashMap<>();
    /** 1.3 (C1): "easy" | "normal" | "hard" (lategame.difficulty.Difficulty). Normal = the values of the other files as they are. */
    public String difficulty = "normal";

    /**
     * How many CobbleDollars 1 real-market USD is worth.
     * 250 => a modern pack (~5-10 USD) costs 1,250-2,500 ₽ (3-6 Poké Balls from the CobbleDollars shop),
     * a common (~0.27 USD) ~70 ₽ and a top 100 USD card 25,000 ₽ (an elytra at the bank).
     */
    public double cobbleDollarsPerUsd = 1000.0;
    /** Config file version (to migrate old default values). */
    public int configVersion = 2;
    /** Text after money amounts. */
    public String currencySuffix = " ₽";

    /** Dynamic market: prices go up and down every market day. */
    public boolean marketEnabled = true;
    /** 0 = fixed prices, 1 = normal (±20-40%), 2 = crazy market. */
    public double marketVolatility = 1.0;
    /** Length of a market day in ticks (24000 = one Minecraft day, 20 min). */
    public int marketDayTicks = 24000;
    /** Market seed (generated automatically the first time). Changing it "resets" the trends. */
    public long marketSeed = 0;
    /**
     * 1.6.0: server. true = download fresh card prices at most once a day (async; cached in
     * config/tcgshop-prices-online.json) and use them instead of the bundled snapshot. Off by default.
     */
    public boolean onlinePrices = false;
    /** 1.6.0: where onlinePrices downloads from (https only; a tcgshop_prices JSON file, max 20 MB). */
    public String onlinePricesUrl = "https://github.com/T4V00/masterball-api/releases/download/prices/prices.json";
    /** Minimum rarity (tier 0-3) to announce the pull in chat. -1 = never. */
    public int announcePullMinTier = 3;
    /** Announcement radius in blocks (0 = whole server). */
    public int announceRadius = 0;

    /** CobbleDollars the mysterious Wholesaler pays per emerald (one block = 9). */
    public long emeraldPriceCd = 300;
    /** When joining a world for the first time you receive random sealed packs. */
    public boolean starterPacks = true;
    /** How many welcome packs (random from the cheapest sets; 0 = none). */
    public int starterPackCount = 5; // 1.0: five starter packs
    /** 0.9.5: customers sit for a while on the shop's chairs/sofas/benches (CobbleFurnies, Cozyhome...). */
    public boolean customerSeats = true;
    /** Chance of sitting down for customers who only browse (don't buy). */
    public double customerSitChance = 0.45;
    /** Chance of sitting down after paying. */
    public double customerSitChanceBuyer = 0.35;
    /**
     * 1.3.5 (F8): how often new NPC names come from each culture pool (relative weights, see entity/NpcIdentity).
     * Defaults are the pool sizes; "classic" = the pre-1.3.5 first-name pools (0 = off).
     */
    public java.util.Map<String, Double> npcNameWeights = dev.tcgshop.entity.NpcIdentity.defaultCultureWeights();

    // --- Client ---
    public boolean packOpeningAnimation = true;
    public boolean showPriceInTooltip = true;
    /** 1.3.5 (F1): right-click with cards in hand asks to store them in your Binder (client setting). */
    public boolean quickStoreCards = true;

    public static void load() {
        lastError = null;
        try {
            if (Files.exists(FILE)) {
                try (Reader r = Files.newBufferedReader(FILE)) {
                    TcgShopConfig c = GSON.fromJson(r, TcgShopConfig.class);
                    if (c != null) INSTANCE = c;
                }
            }
            if (INSTANCE.configVersion < 2) { // v2: prices x4 for a balanced shop economy
                if (INSTANCE.cobbleDollarsPerUsd == 250.0) INSTANCE.cobbleDollarsPerUsd = 1000.0;
                INSTANCE.configVersion = 2;
            }
            if (INSTANCE.marketSeed == 0) INSTANCE.marketSeed = new java.util.Random().nextLong() | 1L;
            if (INSTANCE.marketDayTicks <= 0) INSTANCE.marketDayTicks = 24000;
            // 1.3 (C1): difficulty presets; an unknown value falls back to normal (and is written back as "normal")
            dev.tcgshop.lategame.difficulty.Difficulty d = dev.tcgshop.lategame.difficulty.Difficulty.parse(INSTANCE.difficulty);
            INSTANCE.difficulty = d.key;
            dev.tcgshop.lategame.difficulty.Difficulty.set(d);
            // 1.3.5 (F8): culture weights of NPC names; unknown keys dropped, missing ones get their default, bad values 0
            INSTANCE.npcNameWeights = dev.tcgshop.entity.NpcIdentity.sanitizeCultureWeights(INSTANCE.npcNameWeights);
            if (INSTANCE._help == null) INSTANCE._help = new java.util.LinkedHashMap<>();
            INSTANCE._help.clear();
            INSTANCE._help.put("npcNameWeights", "Relative chance that a new NPC (customer, staff, visitor...) gets a full name from each pool: us (500 US English names), latam (300 Latin American Spanish), chinese (100), indian (30), russian (50), japanese (100); defaults are the pool sizes. classic = the old first-name pools from before 1.3.5 (default 0 = off). 0 turns a pool off; negative values become 0; if every weight is 0 the defaults are used. NPCs that already have a name keep it.");
            // 1.6.0: online price refresh (off by default); an empty URL falls back to the default one
            if (INSTANCE.onlinePricesUrl == null || INSTANCE.onlinePricesUrl.isBlank())
                INSTANCE.onlinePricesUrl = new TcgShopConfig().onlinePricesUrl;
            INSTANCE._help.put("onlinePrices", "Server. false (default): card and sealed prices come from the snapshot bundled with the mod. true: the server downloads fresh prices (TCGplayer market prices, refreshed daily) from onlinePricesUrl at most once a day in the background, caches them in config/tcgshop-prices-online.json and sends them to players. If the download fails the last download (up to 7 days old) or the bundled prices are used. Datapack price overrides always win.");
            INSTANCE._help.put("onlinePricesUrl", "Server. https URL of the prices file used by onlinePrices (same format as data/tcgshop/tcgshop_prices/cards.json, max 20 MB).");
            INSTANCE._help.put("difficulty", dev.tcgshop.lategame.difficulty.Difficulty.help());
            INSTANCE._help.put("quickStoreCards", "Client. true (default): right-clicking with cards in hand (in the air, or on something that does not use them) asks \"Store N card(s) in your Binder?\" Yes / No. false: right-click does nothing with cards. Dropping cards from the cursor onto a Binder item in the inventory always works.");
            save();
        } catch (Exception e) {
            lastError = String.valueOf(e.getCause() != null ? e.getCause().getMessage() : e.getMessage());
            TcgShop.LOGGER.error("Could not read {}", FILE, e);
        }
    }

    public static void save() {
        try (Writer w = Files.newBufferedWriter(FILE)) {
            GSON.toJson(INSTANCE, w);
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not save {}", FILE, e);
        }
    }
}
