package dev.tcgshop.visitors;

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
 * 2.0.0 (Phase 6): config/tcgshop-visitors.json. The visiting NPCs (Retired Pro, Card Artist, Kid with a binder), the
 * Officer and the Pelipper Courier. Applied with /tcgshop reload.
 */
public class VisitorsConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-visitors.json");
    /** Current file version (bump it and migrate old defaults in {@link #migrate} when a default changes). */
    public static final int VERSION = 1;

    public static VisitorsConfig INSTANCE = new VisitorsConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int configVersion = VERSION;

    // ---- visits
    public boolean enabled = true;
    /** Seconds between two visit rolls (each online player rolls each NPC once per check). */
    public int checkSeconds = 60;
    /** Chance per in-game day that each NPC visits a player (spread over the checks). */
    public double retiredProChancePerDay = 0.6;
    public double cardArtistChancePerDay = 0.3;
    public double binderKidChancePerDay = 0.35;
    /** How long a visit lasts (ticks). */
    public int visitTicks = 6000;
    /** Most visits at once on the whole server (respawned visits included). */
    public int maxVisits = 24;
    /** Least in-game days between two visits of the same NPC to the same player. */
    public int visitCooldownDays = 1;

    // ---- Card Artist
    /** Fee = card value x signFeeFraction, clamped to signFeeMin..signFeeMax. */
    public double signFeeFraction = 0.12;
    public long signFeeMin = 500;
    public long signFeeMax = 75_000;
    public int signsPerDay = 2;
    /** Value multiplier of a signed copy (SignedCards.adjustValue); 2.0.0: the premium never exceeds the signing fee. */
    public double signedValueMult = 1.25;

    // ---- Kid with a binder
    public int kidTradesPerDay = 2;
    /** Least market value of the card the kid offers. */
    public long kidMinValue = 120;

    // ---- Retired Pro
    /** Deck recipes per player per week (in-game weeks of 7 days). */
    public int proRecipesPerWeek = 1;

    // ---- Officer
    public boolean officerOnLcsReinforce = true;
    public boolean officerOnHeist = true;
    public int officerHeistCount = 2;
    /** Seconds an officer stays at your shop after a heist alarm (or an event patrol without its own stay). */
    public int officerStaySeconds = 180;

    // ---- Pelipper Courier
    public boolean pelipperCourier = true;
    /** Least seconds between two Pelipper flights for the same player. */
    public int pelipperCooldownSeconds = 20;

    private void sanitize() {
        checkSeconds = Math.max(5, Math.min(3600, checkSeconds));
        retiredProChancePerDay = clampD(retiredProChancePerDay, 0, 24);
        cardArtistChancePerDay = clampD(cardArtistChancePerDay, 0, 24);
        binderKidChancePerDay = clampD(binderKidChancePerDay, 0, 24);
        visitTicks = Math.max(600, Math.min(48_000, visitTicks));
        maxVisits = Math.max(0, Math.min(256, maxVisits));
        visitCooldownDays = Math.max(0, Math.min(60, visitCooldownDays));
        signFeeFraction = clampD(signFeeFraction, 0, 10);
        signFeeMin = Math.max(0, Math.min(1_000_000_000L, signFeeMin));
        signFeeMax = Math.max(signFeeMin, Math.min(1_000_000_000_000L, signFeeMax));
        signsPerDay = Math.max(0, Math.min(100, signsPerDay));
        signedValueMult = clampD(signedValueMult, 1, 5);
        kidTradesPerDay = Math.max(0, Math.min(100, kidTradesPerDay));
        kidMinValue = Math.max(1, Math.min(1_000_000_000L, kidMinValue));
        proRecipesPerWeek = Math.max(0, Math.min(7, proRecipesPerWeek));
        officerHeistCount = Math.max(0, Math.min(6, officerHeistCount));
        officerStaySeconds = Math.max(20, Math.min(3600, officerStaySeconds));
        pelipperCooldownSeconds = Math.max(0, Math.min(3600, pelipperCooldownSeconds));
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit this file and run /tcgshop reload (operator) or restart.");
        _help.put("visits", "2.0.0 visiting NPCs: every checkSeconds each online player rolls each NPC (chance per in-game day spread over the "
                + "checks). The NPC appears at the player's shop when they are within 64 blocks of it, else next to the player, and stays "
                + "visitTicks. At most one visit per player at once, maxVisits on the server, visitCooldownDays between two visits of the "
                + "same NPC. Visits are not saved with the world: they are kept in tcgshop_visitors and come back when you return.");
        _help.put("retiredPro", "Retired Pro: talk to get a competitive deck recipe in your phone Messages (proRecipesPerWeek per in-game week); "
                + "'Open in Deck Builder' loads it into the League deck tab.");
        _help.put("cardArtist", "Card Artist: signs the card in your main hand for value x signFeeFraction (signFeeMin..signFeeMax), signsPerDay per "
                + "day. A signed copy is worth signedValueMult x its value, "
                + "the premium capped at the signing fee for that value (signing never makes money by itself).");
        _help.put("binderKid", "Kid with a binder: offers one better card for 2 or 3 of your commons/uncommons, always a fair trade by market "
                + "value (95%..110%). kidTradesPerDay per day; kidMinValue = least value of the card offered.");
        _help.put("officer", "Officer: joins village card shop reinforcements (officerOnLcsReinforce) and answers your own shop's heist alarm "
                + "(officerOnHeist: officerHeistCount officers for officerStaySeconds).");
        _help.put("pelipper", "Pelipper Courier (Cobblemon only, visual): flies in when a phone order no courier could bring or a Pokemon delivery shipment arrives. "
                + "No items move with it.");
    }

    private static double clampD(double v, double lo, double hi) {
        return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
    }

    private void migrate() {
        if (configVersion < VERSION) configVersion = VERSION;
    }

    public static void load() {
        VisitorsConfig c = null;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, VisitorsConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values)", FILE, e);
        }
        if (c == null) c = new VisitorsConfig();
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
