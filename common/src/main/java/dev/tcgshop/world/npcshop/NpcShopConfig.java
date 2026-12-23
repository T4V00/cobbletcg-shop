package dev.tcgshop.world.npcshop;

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
 * 1.9.0: config/tcgshop-npcshops.json, the village card shops ("Local Card Shops") once a player finds them: hydration,
 * stock, prices, restock, NPC despawn and the shop exclusives. Read live, so /tcgshop reload applies it to the next
 * hydration, restock and purchase.
 */
public class NpcShopConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-npcshops.json");

    public static NpcShopConfig INSTANCE = new NpcShopConfig();

    public Map<String, String> _help = new LinkedHashMap<>();

    /** Master switch for hydration and the shopkeeper (worldgen is in tcgshop-worldloot.json). */
    public boolean enabled = true;
    /** A shop gets its fixtures and stock the first time a player comes this close (blocks). */
    public int hydrateRadius = 48;
    /** Shopkeeper and guards despawn (state kept) when no player is this close... */
    public int despawnRadius = 96;
    /** ...for this many seconds, and no alarm is running. */
    public int despawnSeconds = 60;
    /** Minecraft days between restocks. */
    public int restockDays = 5;
    /** Shop price = market value x a factor rolled in [priceMin, priceMax] per product. */
    public double priceMin = 1.05, priceMax = 1.25;
    /** Value window (market, CobbleDollars) of the counter singles. */
    public long counterMin = 50, counterMax = 5_000;
    /** Value window of the showcase chase card. */
    public long chaseMin = 5_000, chaseMax = 60_000;
    /** Price of a Local Exclusive Pack at the shopkeeper. */
    public long localPackPrice = 6_000;
    /** Loyalty card: stamps for one free Local Exclusive Pack. */
    public int loyaltyStamps = 10;
    /** A purchase earns a stamp only from this price up. */
    public long loyaltyMinPurchase = 1_000;
    /** Guards spawned per shop (the first carries a crossbow). */
    public int guardsMin = 2, guardsMax = 3;
    /** Copies of each sealed product the shopkeeper has per restock (min..max). */
    public int sealedStockMin = 2, sealedStockMax = 6;
    /** Shop-stamped promos the shopkeeper has per restock. */
    public int promoStock = 3;

    public int configVersion = 1;

    private void sanitize() {
        hydrateRadius = Math.max(8, Math.min(96, hydrateRadius));
        despawnRadius = Math.max(hydrateRadius, Math.min(96, despawnRadius)); // the anchor only reports players within 96
        despawnSeconds = Math.max(5, Math.min(3600, despawnSeconds));
        restockDays = Math.max(1, Math.min(365, restockDays));
        if (!(priceMin >= 0.5)) priceMin = 1.05;
        if (!(priceMax >= priceMin)) priceMax = Math.max(priceMin, 1.25);
        priceMax = Math.min(5, priceMax);
        counterMin = Math.max(1, counterMin);
        counterMax = Math.max(counterMin, counterMax);
        chaseMin = Math.max(1, chaseMin);
        chaseMax = Math.max(chaseMin, chaseMax);
        localPackPrice = Math.max(1, localPackPrice);
        loyaltyStamps = Math.max(1, Math.min(100, loyaltyStamps));
        loyaltyMinPurchase = Math.max(0, loyaltyMinPurchase);
        guardsMin = Math.max(0, Math.min(6, guardsMin));
        guardsMax = Math.max(guardsMin, Math.min(6, guardsMax));
        sealedStockMin = Math.max(1, Math.min(64, sealedStockMin));
        sealedStockMax = Math.max(sealedStockMin, Math.min(64, sealedStockMax));
        promoStock = Math.max(0, Math.min(64, promoStock));
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit and use /tcgshop reload (operator) or restart. Applies to the next hydration, restock and purchase.");
        _help.put("hydrateRadius", "A village card shop places its fixtures and stock the first time a player comes this close (8-96 blocks).");
        _help.put("despawnRadius/despawnSeconds", "Shopkeeper and guards leave (the shop keeps its state) when no player is this close for this long and no alarm runs.");
        _help.put("restockDays", "Minecraft days between restocks (1-365).");
        _help.put("priceMin/priceMax", "Shop price = market value x a factor in this window (Wanted players pay +20% on top).");
        _help.put("counterMin/counterMax, chaseMin/chaseMax", "Market value windows of the counter singles and the showcase chase card.");
        _help.put("localPackPrice", "Price of a Local Exclusive Pack at the shopkeeper.");
        _help.put("loyaltyStamps/loyaltyMinPurchase", "Loyalty card: stamps for a free Local Exclusive Pack; purchases below the minimum earn no stamp.");
        _help.put("guardsMin/guardsMax", "Guards per shop (0-6); the first carries a crossbow.");
    }

    public static void load() {
        NpcShopConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, NpcShopConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new NpcShopConfig();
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
