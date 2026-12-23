package dev.tcgshop.foes;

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

/** config/tcgshop-foes.json (2.7.0): the attackers ({@link Foes}). Applied with /tcgshop reload. */
public class FoeConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-foes.json");
    public static FoeConfig INSTANCE = new FoeConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public boolean enabled = true;
    /** Chance per Minecraft day and player. */
    public double donRaidsPerDay = 0.18, scalperHordesPerDay = 0.14, patrolsPerDay = 0.35;
    /** Minecraft days between two raids on the same player, and quiet days at the start of a world. */
    public double daysBetweenRaids = 2;
    public int quietDays = 2;
    public double healthMultiplier = 1, damageMultiplier = 1, pokemonDamageMultiplier = 1, rewardMultiplier = 1;
    /** false = nobody sends Pokemon out. */
    public boolean pokemon = true;
    /** true = Don's people wait for the story chapter that introduces them. */
    public boolean followStory = true;
    /** Largest share of your money the debt collector grabs with one hit, and the most he takes. */
    public double stealShare = 0.01;
    public long stealMax = 2_000;

    void sanitize() {
        donRaidsPerDay = c(donRaidsPerDay, 0, 20);
        scalperHordesPerDay = c(scalperHordesPerDay, 0, 20);
        patrolsPerDay = c(patrolsPerDay, 0, 20);
        daysBetweenRaids = c(daysBetweenRaids, 0, 100);
        quietDays = (int) c(quietDays, 0, 1000);
        healthMultiplier = c(healthMultiplier, 0.1, 20);
        damageMultiplier = c(damageMultiplier, 0, 20);
        pokemonDamageMultiplier = c(pokemonDamageMultiplier, 0, 20);
        rewardMultiplier = c(rewardMultiplier, 0, 100);
        stealShare = c(stealShare, 0, 1);
        stealMax = Math.max(0, stealMax);
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit this file and run /tcgshop reload (operator) or restart. Nobody attacks in Peaceful or players in Creative.");
        _help.put("raids", "donRaidsPerDay / scalperHordesPerDay / patrolsPerDay: chance per Minecraft day for each player. 0 = never.");
        _help.put("daysBetweenRaids", "Minecraft days between two raids on the same player.");
        _help.put("quietDays", "No attacks before this day of the world.");
        _help.put("pokemon", "false = attackers fight alone, without sending out Pokemon.");
        _help.put("followStory", "true = Don's people wait for the story chapter that introduces them (only while the story is on).");
        _help.put("steal", "stealShare / stealMax: what Don's debt collector grabs per hit. Beating him gives it back. 0 = nothing.");
    }

    private static double c(double v, double lo, double hi) { return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v)); }

    public static void load() {
        FoeConfig c = null;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, FoeConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values)", FILE, e);
        }
        if (c == null) c = new FoeConfig();
        c.sanitize();
        INSTANCE = c;
        try (Writer w = Files.newBufferedWriter(FILE)) {
            GSON.toJson(c, w);
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not save {}", FILE, e);
        }
    }
}
