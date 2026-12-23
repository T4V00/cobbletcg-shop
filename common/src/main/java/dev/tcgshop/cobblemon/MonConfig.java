package dev.tcgshop.cobblemon;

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
 * 2.0.0 (Phase 6): config/tcgshop-cobblemon.json, the Cobblemon interactions (MonFeatures). Applied with /tcgshop reload.
 * Without Cobblemon every feature is simply idle.
 */
public class MonConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-cobblemon.json");
    public static final int VERSION = 2; // 2.3.0: catchCardShinyGuaranteed

    public static MonConfig INSTANCE = new MonConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int configVersion = VERSION;

    // ---- caught species, starter promo, party cry
    public double caughtSellBonus = 0.05;
    public boolean starterPromo = true;
    public boolean partyCry = true;
    public int partyCryCooldownSeconds = 5;

    // ---- shop helpers
    public boolean helpersEnabled = true;
    public int helpersPerPlayer = 3;
    public boolean helperShowInShop = true;
    public int helperPickupPacksPerDay = 1;
    public double helperPsychicGradeChance = 0.15;
    public double helperGuardSpotChance = 0.35;

    // ---- card lures
    public double lureChancePerHour = 0.25;
    public int lureMaxPerShopPerDay = 3;
    public int lureMaxAlivePerShop = 1;
    public int lureDespawnMinutes = 10;

    // ---- Pokémon trader
    public boolean traderEnabled = true;
    public int traderIntervalMinutes = 40;
    public int traderStayMinutes = 8;
    public int traderMaxAlive = 3;
    public int traderTradesPerDay = 3;
    public int traderMaxCards = 5;
    public long traderBaseValue = 1_500;
    public double traderShinyMult = 8.0;
    public double traderLegendaryMult = 6.0;
    public double traderPrizeChance = 0.25;

    // ---- Cobblemon 1.8 items
    public boolean cobblemon18Items = true;

    // ---- 2.2.0: catch a Pokémon -> a card of that species (CatchCards)
    public boolean catchCards = true;
    public long catchCardThreshold = 20_000L;
    public double catchCardHighChance = 0.01;
    public double catchCardShinyMult = 1.0; // 2.2.0: flat 1% by default (raise it to favor shiny captures)
    public int catchCardCooldownTicks = 0;
    public boolean catchCardShinyGuaranteed = true; // 2.3.0: a shiny capture always gives a shiny card (or a valuable one)
    public long catchCardShinyFallbackMaxCd = 300_000L; // 2.3.0: upper value of that valuable fallback card

    private void sanitize() {
        caughtSellBonus = clampD(caughtSellBonus, 0, 1);
        partyCryCooldownSeconds = Math.max(0, Math.min(600, partyCryCooldownSeconds));
        helpersPerPlayer = Math.max(0, Math.min(16, helpersPerPlayer));
        helperPickupPacksPerDay = Math.max(0, Math.min(10, helperPickupPacksPerDay));
        helperPsychicGradeChance = clampD(helperPsychicGradeChance, 0, 1);
        helperGuardSpotChance = clampD(helperGuardSpotChance, 0, 1);
        lureChancePerHour = clampD(lureChancePerHour, 0, 10);
        lureMaxPerShopPerDay = Math.max(0, Math.min(100, lureMaxPerShopPerDay));
        lureMaxAlivePerShop = Math.max(0, Math.min(8, lureMaxAlivePerShop));
        lureDespawnMinutes = Math.max(1, Math.min(240, lureDespawnMinutes));
        traderIntervalMinutes = Math.max(1, Math.min(24 * 60, traderIntervalMinutes));
        traderStayMinutes = Math.max(1, Math.min(120, traderStayMinutes));
        traderMaxAlive = Math.max(0, Math.min(32, traderMaxAlive));
        traderTradesPerDay = Math.max(0, Math.min(100, traderTradesPerDay));
        traderMaxCards = Math.max(1, Math.min(9, traderMaxCards));
        traderBaseValue = Math.max(1, Math.min(100_000_000L, traderBaseValue));
        traderShinyMult = clampD(traderShinyMult, 1, 100);
        traderLegendaryMult = clampD(traderLegendaryMult, 1, 100);
        traderPrizeChance = clampD(traderPrizeChance, 0, 1);
        catchCardThreshold = Math.max(1, Math.min(1_000_000_000_000L, catchCardThreshold)); // 2.2.0
        catchCardHighChance = clampD(catchCardHighChance, 0, 1);
        catchCardShinyMult = clampD(catchCardShinyMult, 1, 100);
        catchCardCooldownTicks = Math.max(0, Math.min(24000 * 7, catchCardCooldownTicks));
        catchCardShinyFallbackMaxCd = Math.max(1, Math.min(1_000_000_000_000L, catchCardShinyFallbackMaxCd)); // 2.3.0
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit this file and run /tcgshop reload (operator) or restart. Needs Cobblemon; without it nothing here runs.");
        _help.put("caughtSellBonus", "Selling a card of a species you have caught (or evolved, or had in your party) pays this much more (0.05 = +5%).");
        _help.put("starterPromo", "Your first starter or first capture gives one promo card of that species, once per player.");
        _help.put("partyCry", "Pulling a card of a species in your party plays its cry (at most once per partyCryCooldownSeconds).");
        _help.put("helper*", "Phone Helpers app: assign a party Pokemon to one of your shops (helpersPerPlayer at most). It is shown at the shop. "
                + "Pickup ability: one sealed pack per day (helperPickupPacksPerDay per player). Psychic type: helperPsychicGradeChance to roll "
                + "a grading result again and keep the better. Fighting or Dark type: helperGuardSpotChance to spot a thief the guard missed.");
        _help.put("lure*", "A holo card of a species on a shop display may lure a wild Pokemon of that species near the shop: lureChancePerHour per "
                + "shop (owner online, shop loaded), at most lureMaxPerShopPerDay per in-game day and lureMaxAlivePerShop at once; an uncaught one "
                + "leaves after lureDespawnMinutes.");
        _help.put("trader*", "Pokemon trader NPC: every traderIntervalMinutes it may visit the shop of an online player for traderStayMinutes. "
                + "It offers fair cards (market value) for a party Pokemon: traderBaseValue x (1 + level/25) x (1 + IVs/186), x traderShinyMult "
                + "shiny, x traderLegendaryMult legendary. traderTradesPerDay per player; the cards are given only after the Pokemon left the party.");
        _help.put("cobblemon18Items", "Cobblemon 1.8+ only: blank TMs, Type Gems and Tera Shards are sold by the Wholesaler and given as prizes.");
        _help.put("catchCard*", "2.2.0: every Pokemon you catch gives you one random card of that species (Official TCG and TCG Pocket cards), "
                + "straight into your binder (or inventory). Cards worth less than catchCardThreshold CobbleDollars are the usual outcome (cheaper "
                + "ones more often: weight 1/sqrt(price + 100)); with catchCardHighChance (0.01 = 1%) it is a card worth catchCardThreshold or more, "
                + "with no upper limit (with catchCardShinyGuaranteed off, a shiny capture multiplies that chance by catchCardShinyMult; 1 = the same flat 1%, opt-in above 1). "
                + "A species with only expensive cards gives one on that chance and nothing otherwise; a species with no card gives nothing. catchCardCooldownTicks = minimum ticks between two catch cards per player "
                + "(0 = none). Each card needs a new wild Pokemon caught, so releasing and catching again is the only way to farm it.");
        _help.put("catchCardShinyGuaranteed", "2.3.0: true = a shiny capture always gives a card, even inside catchCardCooldownTicks: one of "
                + "that species' shiny cards (Shiny Rare / Shiny Vault, Shining, Gold Star, Radiant, TCG Pocket Shiny...; cheaper ones more often) "
                + "or, if it has none, a valuable card of it (one worth catchCardThreshold up to catchCardShinyFallbackMaxCd, cheaper ones "
                + "more often; else the cheaper of its 3 most expensive). false = shiny captures use the normal roll above (catchCardShinyMult).");
        _help.put("catchCardShinyFallbackMaxCd", "2.3.0: the most a shiny capture's valuable fallback card (species without a shiny card) "
                + "may be worth, in CobbleDollars (default 300000). If no card fits between catchCardThreshold and this, the cheapest-first "
                + "pick among the species' 3 most expensive cards is used (the cheapest of them if all are above this).");
    }

    private static double clampD(double v, double lo, double hi) {
        return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
    }

    private void migrate() {
        // 2.3.0 (v2): catchCardShinyGuaranteed is new: a v1 file never set it, so it starts at the default (on)
        if (configVersion < 2) catchCardShinyGuaranteed = true;
        if (configVersion < VERSION) configVersion = VERSION;
    }

    public static void load() {
        MonConfig c = null;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, MonConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values)", FILE, e);
        }
        if (c == null) c = new MonConfig();
        c.migrate();
        c.sanitize();
        INSTANCE = c;
        try (Writer w = Files.newBufferedWriter(FILE)) {
            GSON.toJson(c, w);
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not save {}", FILE, e);
        }
    }
}
