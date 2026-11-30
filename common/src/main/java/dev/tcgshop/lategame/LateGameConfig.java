package dev.tcgshop.lategame;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.shop.ShopTier;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 1.3 (C1) config/tcgshop-lategame.json: shop size choice, the Customer's Hall and the late-game stage (Empire app).
 * <p>
 * {@link #version} is the file's schema version: a file without it (or with an older one) is migrated by
 * {@link #sanitize()} (missing values keep their defaults, nothing already set is changed) and written back with the
 * current version. Empire unlock prices are a map filled with the default of every system registered in
 * dev.tcgshop.lategame.empire.Empire: a system added by a later version appears in the file with its default price,
 * a price already written is kept.
 */
public class LateGameConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-lategame.json");
    /** Current schema version of the file. */
    public static final int VERSION = 1;
    /** Safety cap for any price (10^15). */
    public static final long MAX_PRICE = 1_000_000_000_000_000L;

    public static LateGameConfig INSTANCE = new LateGameConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int version = VERSION;

    // ---------------------------------------------------------------- shop size choice
    /** From {@link #sizeChoiceFromTier} up, the owner picks the shop's side when placing / upgrading (and from the phone). */
    public boolean chooseShopSize = true;
    /** First tier with a size choice (key, e.g. "iron"). */
    public String sizeChoiceFromTier = "iron";
    /** Smallest side any choosable tier can be shrunk to (owner, 2026-11-29: 32); 0 = the previous tier's side + 2. */
    public int minShopSide = 32;

    // ---------------------------------------------------------------- Customer's Hall
    /** The Customer's Hall is sold (Furniture Seller / phone Furniture app, Exclusives). Halls already placed keep working. */
    public boolean hallEnabled = true;
    /** Price in CobbleDollars. */
    public long hallPrice = 10_000_000L;
    /** Extra customer arrival chance of a shop with a working hall (0.05 = +5%). */
    public double hallArrivalBonus = 0.05;
    /**
     * Share (0-1) of arriving customers who appear on the hall's tiles instead of walking in from outside. 1.4.0 (H): 1.0
     * (the default) = with a working hall the halls are the shop's ONLY entrance (customers wait for a free tile / room
     * instead of walking in); below 1.0 the rest walk in from outside as before 1.4.0.
     */
    public double hallSpawnShare = 1.0;
    /** 1.4.0 (H): how many Customer's Halls (any mix of the 10x10 and the 11x10 type) one shop may hold. */
    public int hallMaxPerShop = 4;
    /** 1.4.0 (H): how many working halls of a shop add hallArrivalBonus each (4 = up to 4x the bonus). */
    public int hallBonusMaxHalls = 4;
    /** 1.4.0 (H): a few particles and a soft chime when a customer appears on a hall (rate-limited per hall). */
    public boolean hallArrivalEffects = true;

    // ---------------------------------------------------------------- late game / Empire
    /** Ranking capital that starts the late game (the Empire app). */
    public long lateGameCapital = 100_000_000L;
    /** Tell the whole server when a player reaches the late game. */
    public boolean announceLateGame = true;
    /** Unlock price of each Empire system (id -> CobbleDollars). Filled with the defaults of the registered systems. */
    public Map<String, Long> empireUnlockPrices = new LinkedHashMap<>();

    /** First tier with a size choice (Iron when the key is unknown). */
    public ShopTier sizeTier() {
        ShopTier t = ShopTier.byKey(sizeChoiceFromTier);
        return t == null ? ShopTier.IRON : t;
    }

    /** Unlock price of an Empire system: the file's value, or the system's default. */
    public long unlockPrice(String id, long def) {
        Long v = empireUnlockPrices == null ? null : empireUnlockPrices.get(id);
        return v == null ? Math.max(0, Math.min(MAX_PRICE, def)) : Math.max(0, Math.min(MAX_PRICE, v));
    }

    private void sanitize() {
        // migration: version 0 = a file written before the version field existed (none shipped; kept for the pattern)
        if (version < 1) version = 1;
        version = VERSION;
        ShopTier t = ShopTier.byKey(sizeChoiceFromTier);
        sizeChoiceFromTier = (t == null ? ShopTier.IRON : t).key;
        if (sizeTier().rank() < 1) sizeChoiceFromTier = ShopTier.byRank(1).key; // the first tier has no "previous tier" to start from
        if (minShopSide != 0) { minShopSide = Math.max(10, Math.min(1000, minShopSide)); if (minShopSide % 2 != 0) minShopSide++; }
        hallPrice = Math.max(1L, Math.min(MAX_PRICE, hallPrice));
        hallArrivalBonus = Double.isNaN(hallArrivalBonus) ? 0.05 : Math.max(0, Math.min(1, hallArrivalBonus));
        hallSpawnShare = Double.isNaN(hallSpawnShare) ? 1.0 : Math.max(0, Math.min(1, hallSpawnShare));
        hallMaxPerShop = Math.max(1, Math.min(16, hallMaxPerShop));
        hallBonusMaxHalls = Math.max(1, Math.min(16, hallBonusMaxHalls));
        lateGameCapital = Math.max(1L, Math.min(MAX_PRICE, lateGameCapital));
        Map<String, Long> merged = new LinkedHashMap<>();
        for (dev.tcgshop.lategame.empire.EmpireSystem s : dev.tcgshop.lategame.empire.Empire.systems()) {
            Long v = empireUnlockPrices == null ? null : empireUnlockPrices.get(s.id());
            merged.put(s.id(), v == null ? s.defaultUnlockPrice() : Math.max(0, Math.min(MAX_PRICE, v)));
        }
        if (empireUnlockPrices != null) // keep prices of systems this build does not know (a newer file, a removed system)
            empireUnlockPrices.forEach((k, v) -> { if (!merged.containsKey(k) && v != null) merged.put(k, Math.max(0, Math.min(MAX_PRICE, v))); });
        empireUnlockPrices = merged;
        _help = new LinkedHashMap<>();
        _help.put("aplicar", "Edit this file and use /tcgshop reload (operator) or restart the server.");
        _help.put("version", "Schema version of this file (managed by the mod, do not edit).");
        _help.put("chooseShopSize", "true = from the sizeChoiceFromTier tier up, a shop's side is chosen by its owner: any even side from minShopSide "
                + "(or the previous tier's side + 2 when it is 0) up to its own tier's side. Placing or upgrading a core picks the "
                + "largest side that fits next to other shops and opens the size selector; the phone's Shop app can change it later. Customers, "
                + "capacity, staff caps and display limits still come from the tier; decoration needs, cleanliness and everything measured on the "
                + "area use the real side. false = every shop uses its tier's full side again for new placements and upgrades (existing shops keep theirs).");
        _help.put("minShopSide", "Smallest side (even, blocks) any shop from the sizeChoiceFromTier tier up can be set to, whatever its tier (default 32: "
                + "Iron 32-40, Gold 32-48 ... Netherite 32-100). 0 = the old rule: the previous tier's side + 2.");
        _help.put("sizeChoiceFromTier", "First tier with a size choice (paper, wood, brick, stone, copper, iron, gold, lapis, diamond, amethyst, emerald, netherite). Default iron.");
        _help.put("hallEnabled", "false = the Customer's Halls (10x10 and the 11x10 wide one) are not sold any more (halls already placed keep working).");
        _help.put("hallPrice", "Price of a Customer's Hall in CobbleDollars, the same for the 10x10 and the 11x10 wide hall (default 10000000). Bought from the Furniture Seller or the phone's Furniture app (Exclusives), never resold.");
        _help.put("hallArrivalBonus", "Extra customer arrival chance per working Customer's Hall (0.05 = +5% each; 4 halls = +20%, up to hallBonusMaxHalls "
                + "halls). A hall works when all of its floor (10x10, or 11x10 for the wide hall) is inside that shop's area and the shop is active.");
        _help.put("hallSpawnShare", "Share (0-1) of the customers of a shop with a working hall who appear on a hall's floor (default 1 = the halls are the "
                + "shop's ONLY entrance: every arriving customer appears on a free tile of a random working hall; with every tile taken or the shop full "
                + "they wait and arrive later, never from outside). Below 1, the rest walk in from outside as before 1.4.0. Shops without a hall are not "
                + "affected. Customers still leave through a door or past the edge of the area.");
        _help.put("hallMaxPerShop", "How many Customer's Halls one shop may hold, any mix of the 10x10 and the 11x10 (wide) hall (default 4, 1-16). "
                + "Halls left outside the area (shop moved or shrunk) do not count.");
        _help.put("hallBonusMaxHalls", "How many working halls of a shop add hallArrivalBonus each (default 4, 1-16).");
        _help.put("hallArrivalEffects", "true = a few particles and a soft chime when a customer appears on a hall (at most once every 2 seconds per hall).");
        _help.put("lateGameCapital", "Ranking capital (wallet + registers + shop value + assets - loan owed) that starts the late game: the phone's Empire app "
                + "unlocks for good the first time a player reaches it (default 100000000).");
        _help.put("announceLateGame", "true = the whole server is told when a player reaches the late game.");
        _help.put("empireUnlockPrices", "Unlock price (CobbleDollars) of each late-game system of the Empire app, by id. Systems added by updates appear here with their default price.");
    }

    public static void load() {
        LateGameConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, LateGameConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new LateGameConfig();
        if (c.empireUnlockPrices == null) c.empireUnlockPrices = new LinkedHashMap<>();
        if (c.sizeChoiceFromTier == null) c.sizeChoiceFromTier = "iron";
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
