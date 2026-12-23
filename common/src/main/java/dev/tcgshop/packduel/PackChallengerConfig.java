package dev.tcgshop.packduel;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.pricing.PriceService;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** 2.4.0: config/tcgshop-packchallengers.json (the Pack Challenger). Applied with /tcgshop reload. */
public class PackChallengerConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-packchallengers.json");

    public static PackChallengerConfig INSTANCE = new PackChallengerConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int configVersion = 1;

    // ---- how often
    public boolean enabled = true;
    /** Seconds between two rolls (every online player rolls). */
    public int checkSeconds = 60;
    /** Average visits per in-game day (20 min) for a player out in the wild, cooldowns aside. */
    public double visitsPerDay = 0.4;
    /** The same is multiplied by this within 96 blocks of a village or of a shop the player runs. */
    public double shopVillageMultiplier = 2.0;
    /** Most of them on the server at once. */
    public int maxAlive = 6;
    /** How long one waits for an answer (ticks). */
    public int stayTicks = 3600;
    /** Real seconds until the next one may come to a player: after a win / after a loss, a no or no answer. */
    public int winCooldownSeconds = 3600;
    public int otherCooldownSeconds = 1200;

    // ---- the pack
    /** How rare expensive packs are: chance ~ value^-rarityBias (0 = every pack alike, 1 = ten times the price, ten times as rare). */
    public double rarityBias = 0.8;
    /** Also packs of the locked (most expensive) sets. */
    public boolean includeLockedPacks = true;
    /** Only packs within these market values (CobbleDollars, 0 = no limit). */
    public long minPackValue = 0, maxPackValue = 0;

    // ---- the battle
    /** Market value (CobbleDollars) of the easiest / hardest battle; 0 = 5 USD / 1000 USD at the server's CobbleDollars per USD. */
    public long easyPackValue = 0, hardPackValue = 0;
    /** Team level compared with the best Pokémon of the player's party, for the easiest / hardest battle. */
    public int levelOffsetEasy = -3, levelOffsetHard = 6;
    /** The hardest battle is never below this level, whatever the party (cheaper packs: less; the cheapest: no minimum). */
    public int hardLevelFloor = 80;
    public int maxTeamSize = 6;
    /** Highest Cobblemon AI skill used (0-5). */
    public int maxAiSkill = 5;
    /** Walking farther than this from the challenger during the battle counts as fleeing (blocks). */
    public int walkAwayBlocks = 32;

    private void sanitize() {
        checkSeconds = clamp(checkSeconds, 5, 3600);
        visitsPerDay = clamp(visitsPerDay, 0, 100);
        shopVillageMultiplier = clamp(shopVillageMultiplier, 0, 100);
        maxAlive = clamp(maxAlive, 0, 100);
        stayTicks = clamp(stayTicks, 400, 48_000);
        winCooldownSeconds = clamp(winCooldownSeconds, 0, 7 * 24 * 3600);
        otherCooldownSeconds = clamp(otherCooldownSeconds, 0, 7 * 24 * 3600);
        rarityBias = clamp(rarityBias, 0, 5);
        minPackValue = Math.max(0, minPackValue);
        maxPackValue = Math.max(0, maxPackValue);
        easyPackValue = Math.max(0, easyPackValue);
        hardPackValue = Math.max(0, hardPackValue);
        levelOffsetEasy = clamp(levelOffsetEasy, -50, 50);
        levelOffsetHard = clamp(levelOffsetHard, -50, 50);
        hardLevelFloor = clamp(hardLevelFloor, 0, 100);
        maxTeamSize = clamp(maxTeamSize, 1, 6);
        maxAiSkill = clamp(maxAiSkill, 0, 5);
        walkAwayBlocks = clamp(walkAwayBlocks, 8, 128);
        _help.clear();
        _help.put("apply", "Edit this file and run /tcgshop reload (operator) or restart.");
        _help.put("what", "The Pack Challenger walks up to a player holding a booster pack and offers a Cobblemon battle for it. Win: the pack is "
                + "yours. Lose: you lose nothing. enabled=false turns them off (needs Cobblemon anyway).");
        _help.put("howOften", "Every checkSeconds each online player rolls: visitsPerDay per in-game day on average, x shopVillageMultiplier near a "
                + "village or your own shop. At most maxAlive on the server. winCooldownSeconds / otherCooldownSeconds: real time until the next one.");
        _help.put("pack", "Any booster pack of the catalogue; rarityBias makes expensive ones rarer. minPackValue / maxPackValue limit the market value.");
        _help.put("difficulty", "From easyPackValue (easiest) to hardPackValue (hardest), on a logarithmic scale; 0 = automatic (5 and 1000 USD). It "
                + "sets the level (your best Pokemon + levelOffsetEasy..levelOffsetHard, never below the pack's own minimum, up to hardLevelFloor), "
                + "2 to maxTeamSize Pokemon, perfect IVs, held items, competitive sets and the AI (up to maxAiSkill).");
    }

    public double easy() { return easyPackValue > 0 ? easyPackValue : Math.max(1, 5 * PriceService.cdPerUsd()); }

    public double hard() { return Math.max(easy() * 1.01, hardPackValue > 0 ? hardPackValue : 1000 * PriceService.cdPerUsd()); }

    public PackDuelRules.Curve curve() {
        return new PackDuelRules.Curve(levelOffsetEasy, levelOffsetHard, hardLevelFloor, maxTeamSize, maxAiSkill);
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    private static double clamp(double v, double lo, double hi) { return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v)); }

    public static void load() {
        PackChallengerConfig c = null;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, PackChallengerConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values)", FILE, e);
        }
        if (c == null) c = new PackChallengerConfig();
        if (c._help == null) c._help = new LinkedHashMap<>();
        c.sanitize();
        INSTANCE = c;
        try (Writer w = Files.newBufferedWriter(FILE)) {
            GSON.toJson(c, w);
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not save {}", FILE, e);
        }
    }
}
