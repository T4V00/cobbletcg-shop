package dev.tcgshop.progress;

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
 * 2.2.0: config/tcgshop-progress.json, the progression system (objectives, chapters, the end goal) and its HUD. Read on
 * both sides: the server uses the reward / evaluation fields, the client the HUD fields (each side reads its own copy of
 * the file; in single player they are the same file). Reloaded by /tcgshop reload.
 */
public class ProgressConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-progress.json");

    public static ProgressConfig INSTANCE = new ProgressConfig();

    public Map<String, String> _help = new LinkedHashMap<>();

    /** Master switch of the whole system (objectives, rewards, sync). Off = no evaluation and no HUD data. */
    public boolean enabled = true;
    /** The objectives HUD (top-left by default; movable in game). Config only: there is no in-game toggle. */
    public boolean hudEnabled = true;
    /** HUD scale (0.5-2.0) on top of the GUI scale. */
    public double hudScale = 1.0;
    /** 2.2.1: legacy 2.2.0 position (left edge, -1 = right side / top edge); migrated to the anchor fields, then dropped. */
    public Integer hudX = null, hudY = null;
    /** 2.2.1: HUD corner anchor: 0 top-left (default), 1 top-right, 2 bottom-left, 3 bottom-right. */
    public int hudAnchor = 0;
    /** 2.2.1: inward offsets from the anchor corner, in HUD units (GUI pixels / hudScale). Default 4,4. */
    public int hudOffX = 4, hudOffY = 4;
    /** 2.2.1: opacity of the HUD background panel in percent (0-100); the text always stays fully opaque. */
    public int hudOpacity = 45;
    /** Objectives pay their CobbleDollars reward. */
    public boolean rewards = true;
    /** Multiplier for every objective / end goal reward (0-10). */
    public double rewardMult = 1.0;
    /** Objectives a player had already met the first time the system saw them are marked done; pay them too? */
    public boolean retroRewards = false;
    /** Ticks between two automatic evaluations of an online player (staggered per player; 20-6000). */
    public int evalTicks = 200;
    /** Seconds the expanded details panel stays open (5-120). */
    public int detailsSeconds = 20;
    /** Chat lines when an objective / chapter is completed (the HUD toast always shows). */
    public boolean chatMessages = true;

    public int configVersion = 2;

    private void sanitize() {
        if (!(hudScale >= 0.5)) hudScale = hudScale < 0.5 ? 0.5 : 1.0;
        hudScale = Math.min(2.0, hudScale);
        if (configVersion < 2) { // 2.2.1: anchored position; the old default (right side, y 52) moves to the new top-left default
            int ox = hudX == null ? -1 : hudX, oy = hudY == null ? 52 : hudY;
            if (ox < 0 && oy == 52) { hudAnchor = 0; hudOffX = 4; hudOffY = 4; }
            else if (ox < 0) { hudAnchor = 1; hudOffX = 6; hudOffY = Math.max(0, oy); }
            else { hudAnchor = 0; hudOffX = ox; hudOffY = Math.max(0, oy); }
            hudOpacity = 45;
            configVersion = 2;
        }
        hudX = null;
        hudY = null;
        hudAnchor = Math.max(0, Math.min(3, hudAnchor));
        hudOffX = Math.max(0, Math.min(4000, hudOffX));
        hudOffY = Math.max(0, Math.min(4000, hudOffY));
        hudOpacity = Math.max(0, Math.min(100, hudOpacity));
        if (!(rewardMult >= 0)) rewardMult = 1.0;
        rewardMult = Math.min(10, rewardMult);
        evalTicks = Math.max(20, Math.min(6000, evalTicks));
        detailsSeconds = Math.max(5, Math.min(120, detailsSeconds));
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit and use /tcgshop reload (operator) or restart. HUD options apply when the client reloads its config (restart or rejoin).");
        _help.put("enabled", "Master switch of the progression system (objectives, chapters, end goal, HUD data).");
        _help.put("hudEnabled", "Shows the objectives HUD (top-left by default). There is no in-game toggle: this is the only way to hide it.");
        _help.put("hudScale/hudAnchor/hudOffX/hudOffY", "HUD scale (0.5-2.0) and position: anchor corner (0 top-left, 1 top-right, 2 bottom-left, 3 bottom-right) and the inward offsets from it. Easier in game: Options (Y) > Move objectives HUD.");
        _help.put("hudOpacity", "Opacity of the HUD background panel, 0-100 (default 45). The text always stays readable.");
        _help.put("rewards/rewardMult", "Objectives pay CobbleDollars; every reward is multiplied by rewardMult (0-10).");
        _help.put("retroRewards", "When a player is first seen, objectives they already met are marked done. true = pay those rewards as well.");
        _help.put("evalTicks", "Ticks between automatic checks of each online player (20-6000). Events (gyms, events...) also trigger a check.");
        _help.put("detailsSeconds", "Seconds the expanded details panel stays open after pressing the details key (5-120).");
        _help.put("chatMessages", "Chat lines when an objective or a chapter is completed.");
    }

    /** 2.2.0: reward after the multiplier (0 when rewards are off). */
    public long scaled(long reward) {
        if (!rewards || reward <= 0) return 0;
        return Math.max(0, Math.round(reward * rewardMult));
    }

    public static void load() {
        ProgressConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, ProgressConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new ProgressConfig();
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
