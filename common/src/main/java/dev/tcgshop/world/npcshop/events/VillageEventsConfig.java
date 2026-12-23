package dev.tcgshop.world.npcshop.events;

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
 * 2.2.0: config/tcgshop-village-events.json, the competitive TCG events the village card shops host (Pocket Cup,
 * Standard Open, Expanded Masters). Read live: /tcgshop reload applies it to the next rotation check, entry and payout
 * (an event already running keeps its format and opponents).
 */
public class VillageEventsConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-village-events.json");

    /** 2.2.0: format keys of the events, in the order the record arrays use. */
    public static final String[] FORMATS = {"standard", "pocket", "expanded"};

    public static VillageEventsConfig INSTANCE = new VillageEventsConfig();

    public Map<String, String> _help = new LinkedHashMap<>();

    /** Master switch: no new events when false (a running event ends at the next check and pays what was won). */
    public boolean enabled = true;
    /** Each village shop rolls one event per window of this many Minecraft days... */
    public int everyDays = 3;
    /** ...that lasts this many days. */
    public int durationDays = 1;
    /** Chance that a shop hosts an event in a window. */
    public double eventChance = 0.6;
    /** Share of Pocket Cups among the events that are not Expanded Masters. */
    public double pocketShare = 0.5;
    /** Share of Expanded Masters among all events. */
    public double expandedShare = 0.15;
    /** Entry fee per format (CobbleDollars). */
    public Map<String, Long> fees = defaultFees();
    /** Standard-format prizes by wins (win3 = champion). Pocket and Expanded scale them with the multipliers below. */
    public Map<String, Long> prizes = defaultPrizes();
    public double pocketMult = 0.6;
    public double expandedMult = 1.3;
    /** AI level of rounds 1, 2 and 3 (0 easy .. 3 Champion, 4 Challenger). */
    public int[] levels = {3, 3, 4};
    /** The champion also gets a sealed booster box of an in-print set. */
    public boolean boxPrize = true;
    /** One Last Chance re-entry per event after a loss... */
    public boolean lastChance = true;
    /** ...for this share of the entry fee. */
    public double lastChanceFeeFactor = 0.5;
    /** Players this close (blocks, same dimension) hear the opening in chat. */
    public int announceRadius = 160;
    /** Players who visited the shop get a phone message (at most one per player per Minecraft day) and a professor call. */
    public boolean phoneAnnouncements = true;

    public int configVersion = 1;

    static Map<String, Long> defaultFees() {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("standard", 25_000L);
        m.put("pocket", 15_000L);
        m.put("expanded", 35_000L);
        return m;
    }

    static Map<String, Long> defaultPrizes() {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("win3", 300_000L);
        m.put("win2", 60_000L);
        m.put("win1", 15_000L);
        return m;
    }

    // ------------------------------------------------------------------ tables (pure; selftest)

    /** Entry fee of a format. */
    public long fee(String format) {
        Long v = fees.get(format);
        return v == null ? defaultFees().getOrDefault(format, 25_000L) : v;
    }

    /** Last Chance re-entry fee of a format. */
    public long lastChanceFee(String format) {
        return Math.max(0, Math.round(fee(format) * lastChanceFeeFactor));
    }

    /** Prize multiplier of a format (Standard 1). */
    public double mult(String format) {
        return switch (format) {
            case "pocket" -> pocketMult;
            case "expanded" -> expandedMult;
            default -> 1.0;
        };
    }

    /** Money prize for that many wins (0..3) in that format. */
    public long prize(String format, int wins) {
        if (wins <= 0) return 0;
        Long base = prizes.get("win" + Math.min(3, wins));
        if (base == null) base = defaultPrizes().get("win" + Math.min(3, wins));
        return Math.max(0, Math.round(base * mult(format)));
    }

    /** AI level of a round (1..3). */
    public int level(int round) {
        return levels[Math.max(0, Math.min(levels.length - 1, round - 1))];
    }

    // ------------------------------------------------------------------ load / save

    private void sanitize() {
        everyDays = Math.max(1, Math.min(60, everyDays));
        durationDays = Math.max(1, Math.min(everyDays, durationDays));
        eventChance = clamp01(eventChance, 0.6);
        pocketShare = clamp01(pocketShare, 0.5);
        expandedShare = clamp01(expandedShare, 0.15);
        Map<String, Long> f = defaultFees();
        if (fees != null) for (String k : FORMATS) if (fees.get(k) != null) f.put(k, Math.max(0, fees.get(k)));
        fees = f;
        Map<String, Long> p = defaultPrizes();
        if (prizes != null) for (String k : p.keySet().toArray(new String[0])) if (prizes.get(k) != null) p.put(k, Math.max(0, prizes.get(k)));
        prizes = p;
        if (!(pocketMult >= 0)) pocketMult = 0.6;
        if (!(expandedMult >= 0)) expandedMult = 1.3;
        pocketMult = Math.min(10, pocketMult);
        expandedMult = Math.min(10, expandedMult);
        int[] l = {3, 3, 4};
        if (levels != null) for (int i = 0; i < 3 && i < levels.length; i++) l[i] = Math.max(0, Math.min(4, levels[i]));
        levels = l;
        lastChanceFeeFactor = Double.isFinite(lastChanceFeeFactor) ? Math.max(0, Math.min(2, lastChanceFeeFactor)) : 0.5;
        announceRadius = Math.max(0, Math.min(1024, announceRadius));
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit and use /tcgshop reload (operator) or restart. A running event keeps its format and opponents.");
        _help.put("enabled", "Village card shops host competitive TCG events (Pocket Cup, Standard Open, Expanded Masters).");
        _help.put("everyDays/durationDays", "Each shop rolls one event per window of everyDays Minecraft days; it lasts durationDays (1..everyDays).");
        _help.put("eventChance", "Chance (0..1) that a shop hosts an event in a window. The roll is fixed per shop and window (same result after a restart).");
        _help.put("expandedShare/pocketShare", "expandedShare of the events are Expanded Masters; of the rest, pocketShare are Pocket Cups, the others Standard Opens.");
        _help.put("fees", "Entry fee per format. The fee is refunded when the first match cannot start (no legal deck, busy...).");
        _help.put("prizes", "Standard prizes by wins (3 rounds, best of 1, one loss eliminates). Pocket x pocketMult, Expanded x expandedMult. Each player is paid once per event.");
        _help.put("levels", "AI level of rounds 1..3: 0 Easy, 1 Normal, 2 Hard, 3 Champion, 4 Challenger. The opponents play decks from the format's pool.");
        _help.put("boxPrize", "The champion (3/3) also gets a sealed booster box of an in-print set and a Village Cup trophy.");
        _help.put("lastChance/lastChanceFeeFactor", "After a loss a player may re-enter once per event for this share of the fee, keeping their wins; or take the prize they already earned.");
        _help.put("announceRadius", "Players this close (blocks) hear the opening in chat. 0 = no chat announcement.");
        _help.put("phoneAnnouncements", "Players who visited the shop get a phone message (one per Minecraft day at most) and a professor call when an event opens.");
    }

    private static double clamp01(double v, double def) {
        return Double.isFinite(v) ? Math.max(0, Math.min(1, v)) : def;
    }

    public static void load() {
        VillageEventsConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, VillageEventsConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new VillageEventsConfig();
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

    /** Selftest: a fresh, sanitized default config (never saved). */
    static VillageEventsConfig defaults() {
        VillageEventsConfig c = new VillageEventsConfig();
        c.sanitize();
        return c;
    }
}
