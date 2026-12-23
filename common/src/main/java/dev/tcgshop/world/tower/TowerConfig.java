package dev.tcgshop.world.tower;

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
 * 1.9.0 (Phase 5): config/tcgshop-tower.json, the TCG Tower's rules. World generation numbers (enabled, distance from
 * villages, slope) live in WorldLootConfig (tower*); the grid in data/tcgshop/worldgen/structure_set/tcg_tower.json.
 * Arrays are per floor 1..5 (index 0 = floor 1). Read every time they are used, so /tcgshop reload applies them.
 */
public class TowerConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-tower.json");
    public static final String PER_PLAYER = "per_player", FIRST_ONLY = "first_only";

    public static TowerConfig INSTANCE = new TowerConfig();

    public Map<String, String> _help = new LinkedHashMap<>();

    /** "per_player": every player who clears all 5 floors claims one copy of the vault card; "first_only": only the first one. */
    public String towerPrizeMode = PER_PLAYER;
    /** CobbleDollars paid the first time a player clears each floor of a tower (plus one sealed pack). */
    public long[] floorRewards = {2_000, 4_000, 7_000, 12_000, 20_000};
    /** Minutes before a player may challenge the same tower again after a loss. */
    public int lossCooldownMinutes = 10;
    /** Market value window of the vault card (SIR / hyper / gold star preferred). */
    public long prizeMinValue = 50_000, prizeMaxValue = 500_000;

    /** TCG floors: format, AI level per floor (2 = hard, 3 = champion) and a forced pool deck id ("" = picked by level). */
    public String tcgFormat = "standard";
    public int[] tcgLevels = {2, 2, 2, 3, 3};
    public String[] tcgForcedDecks = {"", "", "dragapult", "", ""};

    /** Pokemon floors (only with Cobblemon): team size, level bonus over the best party level, AI skill (1..5). */
    public int[] pokemonTeamSizes = {3, 4, 5, 6, 6};
    public int[] pokemonLevelBonus = {0, 2, 4, 6, 8};
    public int[] pokemonSkill = {3, 4, 5, 5, 5};
    public int pokemonMinLevel = 10, pokemonMaxLevel = 100;

    /** Floor masters leave (their state is kept) when no player is within 96 blocks for this long. */
    public int npcDespawnSeconds = 60;
    /** Tower Map: structure search radius (placement regions of 64 chunks) and per-player cooldown. */
    public int mapSearchRadius = 16;
    public int mapCooldownSeconds = 10;

    public int configVersion = 1;

    private void sanitize() {
        if (!FIRST_ONLY.equals(towerPrizeMode)) towerPrizeMode = PER_PLAYER;
        floorRewards = fixLongs(floorRewards, new long[]{2_000, 4_000, 7_000, 12_000, 20_000});
        for (int i = 0; i < 5; i++) floorRewards[i] = Math.max(0, floorRewards[i]);
        lossCooldownMinutes = Math.max(0, Math.min(24 * 60, lossCooldownMinutes));
        prizeMinValue = Math.max(1, prizeMinValue);
        prizeMaxValue = Math.max(prizeMinValue, prizeMaxValue);
        if (tcgFormat == null || tcgFormat.isBlank()) tcgFormat = "standard";
        tcgLevels = fixInts(tcgLevels, new int[]{2, 2, 2, 3, 3}, 0, 4);
        if (tcgForcedDecks == null || tcgForcedDecks.length != 5) tcgForcedDecks = new String[]{"", "", "dragapult", "", ""};
        for (int i = 0; i < 5; i++) if (tcgForcedDecks[i] == null) tcgForcedDecks[i] = "";
        pokemonTeamSizes = fixInts(pokemonTeamSizes, new int[]{3, 4, 5, 6, 6}, 1, 6);
        pokemonLevelBonus = fixInts(pokemonLevelBonus, new int[]{0, 2, 4, 6, 8}, -50, 50);
        pokemonSkill = fixInts(pokemonSkill, new int[]{3, 4, 5, 5, 5}, 1, 5);
        pokemonMinLevel = Math.max(1, Math.min(100, pokemonMinLevel));
        pokemonMaxLevel = Math.max(pokemonMinLevel, Math.min(100, pokemonMaxLevel));
        npcDespawnSeconds = Math.max(10, Math.min(3600, npcDespawnSeconds));
        mapSearchRadius = Math.max(1, Math.min(64, mapSearchRadius));
        mapCooldownSeconds = Math.max(0, Math.min(600, mapCooldownSeconds));
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit this file and use /tcgshop reload (operator) or restart. Arrays have 5 entries: floors 1 to 5.");
        _help.put("towerPrizeMode", "per_player: every player who clears all 5 floors claims one copy of the vault card. first_only: only the first.");
        _help.put("floorRewards", "CobbleDollars for the first clear of each floor of a tower (a sealed pack is added).");
        _help.put("lossCooldownMinutes", "Minutes before the same tower can be challenged again after a loss.");
        _help.put("tcg*", "TCG floors: format, AI level (2 = hard, 3 = champion, 4 = challenger) and forced pool deck id per floor.");
        _help.put("pokemon*", "Pokemon floors (Cobblemon only): team size, level bonus over your best party level, AI skill 1-5, level clamp.");
        _help.put("mapSearchRadius", "Tower Map search radius in placement regions (one region = 64 chunks). Keep it small: big values lag.");
        _help.put("worldgen", "Spawning rules (enabled, distance from villages, slope) are in tcgshop-worldloot.json (tower*).");
    }

    private static int[] fixInts(int[] a, int[] def, int min, int max) {
        int[] out = a == null || a.length != 5 ? def.clone() : a.clone();
        for (int i = 0; i < out.length; i++) out[i] = Math.max(min, Math.min(max, out[i]));
        return out;
    }

    private static long[] fixLongs(long[] a, long[] def) {
        return a == null || a.length != 5 ? def.clone() : a.clone();
    }

    /** Loss cooldown in ticks. */
    public long cooldownTicks() {
        return lossCooldownMinutes * 60L * 20L;
    }

    public static void load() {
        TowerConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, TowerConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new TowerConfig();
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
