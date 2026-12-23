package dev.tcgshop.world;

import dev.masterball.api.platform.Platform;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.tcgshop.TcgShop;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * config/tcgshop-worldloot.json (1.0): searchable trash cans and the "Bankrupt Card Shop" structure; 1.9.0: placement of
 * the village card shops, the TCG Tower and the TCG Gyms (VillageAdjacentPlacement).
 *
 * <p>Loot odds and the structure's placement rules are read every time they are used, so /tcgshop reload applies
 * them to newly generated chunks and to the next search. Turning the world generation of trash cans on/off
 * ({@link #trashCansWorldgen}) needs a restart (biome modifications are applied when the server starts).
 * The structure's grid (spacing/separation) lives in data/tcgshop/worldgen/structure_set/bankrupt_card_shop.json.
 */
public class WorldLootConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-worldloot.json");

    /** 1.9.0: default village sets (declared before INSTANCE: its field initializer reads it). */
    private static final List<String> DEFAULT_VILLAGE_SETS = List.of("minecraft:villages", "repurposed_structures:villages_overworld");

    public static WorldLootConfig INSTANCE = new WorldLootConfig();

    public Map<String, String> _help = new LinkedHashMap<>();

    // ------------------------------------------------------------------ trash cans: world generation
    /** Natural trash cans generate in new chunks (restart needed). */
    public boolean trashCansWorldgen = true;
    /** Chance that a chunk with a village street (dirt path) gets one trash can next to the path. */
    public double streetCanChance = 0.15;
    /** Chance per chunk of a lonely trash can in plains-like biomes (tag tcgshop:spawns_wild_trash_cans). */
    public double wildCanChance = 0.012;

    // ------------------------------------------------------------------ trash cans: loot
    /** Street/wild can: chance of a sealed pack. */
    public double packChance = 0.10;
    /** Street/wild can: chance of a single card worth less than {@link #cardMaxValue}. */
    public double cardChance = 0.30;
    /** Street/wild can: the card is worth strictly less than this (market price, CobbleDollars). */
    public long cardMaxValue = 2_000;
    /** When there is no pack/card: chance of some junk (paper, string, a bone...) instead of nothing at all. */
    public double junkChance = 0.5;
    /** Minecraft days until a searched street (village) can is full again (0 = never refills). Wild cans never refill. */
    public int refillDays = 7;

    // ------------------------------------------------------------------ Bankrupt Card Shop
    public boolean bankruptShopEnabled = true;
    /** Chance that the shop's unique trash can holds one card. */
    public double bankruptCardChance = 0.5;
    /** Value window of that card (cheap cards are much more likely, see TrashLoot.bankruptCard). */
    public long bankruptMinValue = 300, bankruptMaxValue = 20_000;
    /** Candidate spot with a village nearby: chance of actually building the shop. */
    public double nearVillageChance = 0.6;
    /** Candidate spot with NO village nearby: chance of building a lonely shop anyway. */
    public double standaloneChance = 0.08;
    /** Distance (blocks) between the village's start and the shop. */
    public int villageMinDistance = 44, villageMaxDistance = 76;
    /** Structure sets whose structures count as "villages" (random_spread placement only). 1.9.0: + Repurposed Structures. */
    public List<String> villageStructureSets = new ArrayList<>(DEFAULT_VILLAGE_SETS);
    /** Max height difference of the ground under the shop. */
    public int maxSlope = 4;
    /** Chance of one cheap CobbleFurnies piece inside (only when CobbleFurnies is installed). */
    public double furnitureChance = 0.6;
    /** "Cheap" furniture: base price (FurnitureShop.basePrice) up to this. */
    public long furnitureMaxPrice = 2_800;
    /** Chance of a regular (searchable) street trash can by the shop's door. */
    public double outsideCanChance = 0.35;

    // ------------------------------------------------------------------ 1.9.0 (Phase 5): village card shops, TCG Tower, TCG Gyms
    /** Village card shops ("Local Card Shops", structure tcgshop:village_card_shop) generate in new chunks. */
    public boolean villageShopsEnabled = true;
    /** Candidate spot with a village nearby: chance of building a village card shop. */
    public double villageShopNearChance = 0.95;
    /** Candidate spot with NO village nearby: chance of a lonely card shop (0 = only next to villages). */
    public double villageShopStandaloneChance = 0.0;
    /** Distance (blocks) between the village's start and the card shop. */
    public int villageShopMinDistance = 36, villageShopMaxDistance = 64;
    /** How far (blocks) from a candidate spot a village start may be to count as "nearby". */
    public int villageShopSearch = 128;
    /** Max height difference of the ground under a card shop. */
    public int villageShopMaxSlope = 5;
    /** TCG Tower (structure tcgshop:tcg_tower). */
    public boolean towerEnabled = true;
    /** The Tower never generates closer than this to a village start (blocks). */
    public int towerMinVillageDistance = 160;
    /** Chance that a Tower candidate spot (far from villages) builds one. */
    public double towerChance = 1.0;
    public int towerMaxSlope = 4;
    /** TCG Gyms (structures tcgshop:tcg_gym_*). */
    public boolean tcgGymsEnabled = true;
    public double tcgGymNearChance = 0.5, tcgGymStandaloneChance = 0.15;
    public int tcgGymMinDistance = 56, tcgGymMaxDistance = 80;
    /** TCG Gyms keep this far (blocks) from the starts of the Cobbleverse structure sets (its own gyms, towers...). */
    public int tcgGymAvoidRadius = 128;
    public int tcgGymMaxSlope = 4;

    /** Format version of this file (absent in older files = 0). Bumped to CURRENT_VERSION by {@link #migrate()}. */
    public int configVersion = 0;

    /**
     * 1: street cans refill after 7 days instead of 3. 2 (1.9.0): Repurposed Structures villages count as villages.
     * 3 (2.3.0): village card shops near almost every village (near chance 0.70 -> 0.95, max slope 3 -> 5).
     */
    private static final int CURRENT_VERSION = 3;
    private static final int OLD_REFILL_DAYS = 3;

    /** One-time migrations of files written by older versions; values customized by the server admin are kept. */
    private void migrate() {
        if (configVersion >= CURRENT_VERSION) return;
        if (configVersion < 1 && refillDays == OLD_REFILL_DAYS) refillDays = new WorldLootConfig().refillDays;
        // 1.9.0: the old one-entry default gains the Repurposed Structures villages (a customized list is kept)
        if (configVersion < 2 && villageStructureSets != null && villageStructureSets.equals(List.of("minecraft:villages")))
            villageStructureSets = new ArrayList<>(DEFAULT_VILLAGE_SETS);
        // 2.3.0: village card shops were too rare; only the old defaults are raised (customized values are kept)
        if (configVersion < 3) {
            if (villageShopNearChance == 0.70) villageShopNearChance = 0.95;
            if (villageShopMaxSlope == 3) villageShopMaxSlope = 5;
        }
        configVersion = CURRENT_VERSION;
    }

    private void sanitize() {
        streetCanChance = clamp01(streetCanChance);
        wildCanChance = clamp01(wildCanChance);
        packChance = clamp01(packChance);
        cardChance = Math.min(clamp01(cardChance), 1 - packChance);
        cardMaxValue = Math.max(2, cardMaxValue);
        junkChance = clamp01(junkChance);
        refillDays = Math.max(0, Math.min(3650, refillDays));
        bankruptCardChance = clamp01(bankruptCardChance);
        bankruptMinValue = Math.max(1, bankruptMinValue);
        bankruptMaxValue = Math.max(bankruptMinValue, bankruptMaxValue);
        nearVillageChance = clamp01(nearVillageChance);
        standaloneChance = clamp01(standaloneChance);
        // the shop must stay within ~7 chunks of its start chunk (structure references reach 8 chunks)
        villageMinDistance = Math.max(16, Math.min(80, villageMinDistance));
        villageMaxDistance = Math.max(villageMinDistance, Math.min(80, villageMaxDistance));
        if (villageStructureSets == null) villageStructureSets = new ArrayList<>(DEFAULT_VILLAGE_SETS);
        // 1.9.0: everything must stay within VillageAdjacentPlacement.MAX_OFFSET (96) of its candidate chunk
        villageShopNearChance = clamp01(villageShopNearChance);
        villageShopStandaloneChance = clamp01(villageShopStandaloneChance);
        villageShopMinDistance = Math.max(16, Math.min(80, villageShopMinDistance));
        villageShopMaxDistance = Math.max(villageShopMinDistance, Math.min(80, villageShopMaxDistance));
        villageShopSearch = Math.max(32, Math.min(176, villageShopSearch));
        villageShopMaxSlope = Math.max(0, Math.min(16, villageShopMaxSlope));
        towerMinVillageDistance = Math.max(0, Math.min(1024, towerMinVillageDistance));
        towerChance = clamp01(towerChance);
        towerMaxSlope = Math.max(0, Math.min(16, towerMaxSlope));
        tcgGymNearChance = clamp01(tcgGymNearChance);
        tcgGymStandaloneChance = clamp01(tcgGymStandaloneChance);
        tcgGymMinDistance = Math.max(16, Math.min(88, tcgGymMinDistance));
        tcgGymMaxDistance = Math.max(tcgGymMinDistance, Math.min(88, tcgGymMaxDistance));
        tcgGymAvoidRadius = Math.max(0, Math.min(512, tcgGymAvoidRadius));
        tcgGymMaxSlope = Math.max(0, Math.min(16, tcgGymMaxSlope));
        maxSlope = Math.max(0, Math.min(16, maxSlope));
        furnitureChance = clamp01(furnitureChance);
        furnitureMaxPrice = Math.max(0, furnitureMaxPrice);
        outsideCanChance = clamp01(outsideCanChance);
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit this file and use /tcgshop reload (operator) or restart. trashCansWorldgen needs a restart. Only NEW chunks are affected by world generation changes.");
        _help.put("streetCanChance", "Chance that a chunk with a village street gets a searchable trash can next to the path (0-1).");
        _help.put("wildCanChance", "Chance per chunk of a lonely trash can in plains-like biomes (biome tag tcgshop:spawns_wild_trash_cans).");
        _help.put("packChance/cardChance", "Street can loot: pack chance, then chance of a card worth less than cardMaxValue. Otherwise junk (junkChance) or nothing.");
        _help.put("refillDays", "Minecraft days until a searched street (village) can can be searched again (0 = never). Wild cans and the Bankrupt Card Shop's can are searched only once.");
        _help.put("configVersion", "Internal: format version of this file. Do not edit.");
        _help.put("bankrupt*", "Bankrupt Card Shop: chance its unique trash can holds a card, and the card's value window (cheap is more likely).");
        _help.put("nearVillageChance/standaloneChance", "Bankrupt Card Shop candidate spots: chance to build it when a village is nearby / when none is.");
        _help.put("villageMinDistance/villageMaxDistance", "Distance in blocks from the village start to the shop (16-80).");
        _help.put("villageStructureSets", "Structure sets whose structures count as villages for the Bankrupt Card Shop, the village card shops and the TCG Gyms (random_spread sets only; missing sets are skipped).");
        _help.put("villageShop*", "Village card shops (1.9.0): enabled, chance near a village / alone, distance from the village start (16-80), village search radius (32-176), max ground slope.");
        _help.put("tower*", "TCG Tower (1.9.0): enabled, min distance from any village start, chance per candidate spot, max ground slope.");
        _help.put("tcgGym*", "TCG Gyms (1.9.0): enabled, chance near a village / alone, distance from the village start (16-88), distance kept from Cobbleverse structures, max ground slope.");
    }

    private static double clamp01(double v) {
        return Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, v));
    }

    public static void load() {
        WorldLootConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, WorldLootConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new WorldLootConfig();
        c.migrate();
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
