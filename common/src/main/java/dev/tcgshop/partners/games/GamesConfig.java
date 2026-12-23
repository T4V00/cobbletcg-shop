package dev.tcgshop.partners.games;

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

/** 2.4.0: config/tcgshop-partnergames.json (daily puzzle, practice, quiz and favours of the partner; server side). */
public class GamesConfig {
    private static final long[] DEFAULT_MONEY = {1_000, 2_000, 3_500, 5_000, 8_000}; // before INSTANCE: its fields read it
    public static GamesConfig INSTANCE = new GamesConfig();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-partnergames.json");

    public Map<String, String> _help;
    public boolean enabled = true;
    public boolean practice = true;
    public boolean share = true;
    public boolean favours = true;
    public int dailyPoints = 2;
    public int quizMaxPoints = 3;
    public int favourPoints = 4;
    public long[] favourMoney = DEFAULT_MONEY.clone();

    private void sanitize() {
        dailyPoints = Math.max(0, Math.min(100, dailyPoints));
        quizMaxPoints = Math.max(0, Math.min(100, quizMaxPoints));
        favourPoints = Math.max(0, Math.min(100, favourPoints));
        if (favourMoney == null || favourMoney.length == 0) favourMoney = DEFAULT_MONEY.clone();
        for (int i = 0; i < favourMoney.length; i++) favourMoney[i] = Math.max(0, Math.min(1_000_000_000L, favourMoney[i]));
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit and use /tcgshop reload (operator) or restart.");
        _help.put("enabled", "The partner's daily puzzle, quiz and favours.");
        _help.put("practice", "Free practice puzzles (no reward).");
        _help.put("share", "The Share button that posts a daily result in the chat (once per puzzle, only when the player presses it).");
        _help.put("favours", "Partners ask for favours (one at a time, at most one finished per in-game day).");
        _help.put("dailyPoints/quizMaxPoints/favourPoints", "Bond for a daily win, the most for a new best quiz score, and for a favour (before the bond's own daily limits).");
        _help.put("favourMoney", "CobbleDollars for the 1st, 2nd... favour of each partner (the last value repeats).");
    }

    public long money(int favour) {
        return favourMoney[Math.max(0, Math.min(favourMoney.length - 1, favour))];
    }

    public static void load() {
        GamesConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, GamesConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new GamesConfig();
        c.sanitize();
        INSTANCE = c;
        if (broken) return;
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer w = Files.newBufferedWriter(FILE)) { GSON.toJson(c, w); }
        } catch (Exception e) {
            TcgShop.LOGGER.warn("Could not save {}", FILE, e);
        }
    }
}
