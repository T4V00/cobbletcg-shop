package dev.tcgshop.compat.rct;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.masterball.api.platform.Platform;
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
 * 2.2.0: config/tcgshop-hardgyms.json, Hard Mode for the 32 Cobbleverse gym leaders (Radical Cobblemon Trainers).
 * Default OFF. /tcgshop reload (or /tcghardgyms on|off) applies it at once: the leader teams are swapped in RCT's live
 * data, no restart and no /datapack command needed.
 */
public class HardGymsConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-hardgyms.json");

    public static HardGymsConfig INSTANCE = new HardGymsConfig();

    public Map<String, String> _help = new LinkedHashMap<>();

    /** Master switch (default OFF): the 32 gym leaders fight 2v2 doubles with the Hard Mode teams. */
    public boolean enabled = false;
    /** CobbleDollars paid once per leader per player for the first Hard Mode win. */
    public long rewardCd = 50_000;
    /** Give the leader's Gym Leader Card with the first Hard Mode win. */
    public boolean leaderCards = true;
    /** Players who already beat a leader in normal mode get ONE hard rematch (RCT maxTrainerDefeats 1 -> 2 while on). */
    public boolean allowRematchAfterNormalWin = true;
    /** Tell the whole server when someone beats a Hard Mode leader. */
    public boolean announce = true;
    /** Leader trainer ids that keep their normal team even when hard mode is on (e.g. "kanto_giovanni"). */
    public List<String> exclude = new ArrayList<>();
    /** Full Restores in the leader's bag (null = the original count + 1, which is what the team files ship with). */
    public Integer bagFullRestores = null;
    /** Hard Mode leaders open the battle with their own Hard Mode line (RCT dialog "on_battle_start"). */
    public boolean hardDialog = true;

    public int configVersion = 1;

    private void sanitize() {
        rewardCd = Math.max(0, Math.min(100_000_000L, rewardCd));
        if (exclude == null) exclude = new ArrayList<>();
        exclude.removeIf(s -> s == null || s.isBlank());
        if (bagFullRestores != null) bagFullRestores = Math.max(0, Math.min(20, bagFullRestores));
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit and use /tcgshop reload (operator) or /tcghardgyms on|off. Takes effect at once, no restart.");
        _help.put("enabled", "Hard Mode for ALL 32 Cobbleverse gym leaders (needs Radical Cobblemon Trainers): 2v2 doubles, "
                + "max EVs, new teams with Mega Evolution, Terastal and Z-moves, same level caps. Default false.");
        _help.put("rewardCd", "CobbleDollars for the first Hard Mode win against each leader (once per leader per player).");
        _help.put("leaderCards", "Also give that leader's Gym Leader Card (a trophy item) with the first Hard Mode win.");
        _help.put("allowRematchAfterNormalWin", "Players who already beat a leader normally may fight its Hard Mode version once. "
                + "No second badge: RCT only drops the badge on the first defeat.");
        _help.put("announce", "Announce Hard Mode victories to every player.");
        _help.put("exclude", "Trainer ids that keep their normal team (kanto_brock ... sinnoh_corrado).");
        _help.put("bagFullRestores", "null = original +1 (default). A number overrides the leader's Full Restores (0-20).");
        _help.put("hardDialog", "Hard Mode leaders greet you with their own Hard Mode line.");
        _help.put("teams", "Team files: data/tcgshop/rct_hard/<trainerId>.json (a datapack can override them).");
    }

    public boolean excluded(String trainerId) {
        return exclude != null && exclude.contains(trainerId);
    }

    public static void load() {
        HardGymsConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, HardGymsConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new HardGymsConfig();
        c.sanitize();
        INSTANCE = c;
        if (!broken) save();
        HardGyms.onConfigReload(); // 2.2.0: drop the cached teams (bag override baked in) + old failures
        HardGyms.requestApply(); // 2.2.0: /tcgshop reload toggles hard mode without a restart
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
