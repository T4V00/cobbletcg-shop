package dev.tcgshop.social;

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
 * config/tcgshop-social.json (1.2, group D "phone and social"): pack-opening spectators ({@link dev.tcgshop.pack.PackSpectators})
 * and phone tournaments ({@link Tournaments}). Applied with /tcgshop reload.
 */
public class SocialConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-social.json");
    /** Current file version (bump it and migrate old defaults in {@link #migrate} when a default changes). */
    public static final int VERSION = 2; // 2.0.0: v2 = friends trading / gifts / shares / Wonder Pick

    public static SocialConfig INSTANCE = new SocialConfig();

    public Map<String, String> _help = new LinkedHashMap<>();
    public int configVersion = VERSION;

    // ---- pack-opening spectators
    public boolean spectateEnabled = true;
    /** Players within this many blocks (same dimension) get the "Watch" notice and may watch. 0 = anyone online. */
    public int spectateRange = 32;
    /** Friends (phone Friends app) may watch from anywhere on the server. */
    public boolean spectateFriendsAnywhere = true;
    /** Seconds between two "X is opening packs" notices of the same player. */
    public int spectateNoticeCooldown = 45;
    /** Most players watching one opener at once. */
    public int spectateMaxWatchers = 16;
    /** Smallest group (packs per tear) that sends the notice (watching is still possible for any group). */
    public int spectateNoticeMinPacks = 1;

    // ---- tournaments
    public boolean tournamentsEnabled = true;
    /** Phone tier needed to host (0 Basic .. 6; joining needs no phone). */
    public int tournamentMinTier = 2;
    /** Entry fee per seat = prize value x feeRate[difficulty] x 4 / bracket size (easy, medium, hard). */
    public double[] tournamentFeeRate = {0.25, 0.18, 0.10};
    public long tournamentMinFee = 100;
    public long tournamentMaxFee = 5_000_000;
    public long tournamentMinPrize = 1_000;
    public long tournamentMaxPrize = 10_000_000;
    /** Smallest market value of a card prize. */
    public long tournamentMinCardPrize = 200;
    /** Share of the collected entry fees the host gets when the tournament ends (the rest is the house cut). */
    public double tournamentHostFeeShare = 0.8;
    /** AI duelist level per difficulty (0 easy, 1 normal, 2 hard, 3 champion). */
    public int[] tournamentAiLevel = {0, 1, 2};
    /** Hard tournaments: the AI in the final plays at champion level. */
    public boolean tournamentHardFinalChampion = true;
    /** Seconds the registration stays open; then it starts on its own (empty seats are filled by AI duelists). */
    public int tournamentRegistrationSeconds = 180;
    /** Seconds a player has to start their match (Play); then it is a walkover for the opponent. */
    public int tournamentMatchStartSeconds = 120;
    /** Seconds before an AI-vs-AI match of the bracket is decided (so players can follow the bracket). */
    public int tournamentAiMatchSeconds = 8;
    /** Most open or running tournaments at once on the server. */
    public int tournamentMaxActive = 6;
    /** Players within this many blocks of the host get the invitation in chat (0 = everyone online; the phone app always lists them). */
    public int tournamentInviteRange = 0;

    // ---- 2.0.0 (Phase 6): friends trading and sharing (social/friends)
    /** Completed phone (Trade app) trades per player per in-game day. */
    public int phoneTradesPerDay = 5;
    /** Most cards on each side of a phone trade. */
    public int phoneTradeMaxCards = 5;
    /** Players who are not friends may only phone-trade within this many blocks (same dimension). */
    public int phoneTradeNearbyRange = 12;
    /** Gifts a player may send per in-game day (one gift = up to phoneTradeMaxCards cards). */
    public int giftsPerDay = 3;
    /** Card / page shares a player may send per in-game day. */
    public int sharesPerDay = 30;
    /** Wonder Picks per player per in-game day. */
    public int wonderPicksPerDay = 1;
    /** Recent pulls remembered per player for Wonder Pick. */
    public int wonderPickPool = 20;
    /** false = the Trade app only works between nearby players (friends or not). */
    public boolean remoteTradesEnabled = true;

    private void sanitize() {
        spectateRange = Math.max(0, Math.min(512, spectateRange));
        spectateNoticeCooldown = Math.max(0, Math.min(3600, spectateNoticeCooldown));
        spectateMaxWatchers = Math.max(1, Math.min(64, spectateMaxWatchers));
        spectateNoticeMinPacks = Math.max(1, Math.min(100, spectateNoticeMinPacks));
        tournamentMinTier = Math.max(0, Math.min(6, tournamentMinTier));
        tournamentFeeRate = fix(tournamentFeeRate, new double[]{0.25, 0.18, 0.10});
        for (int i = 0; i < 3; i++) tournamentFeeRate[i] = clampD(tournamentFeeRate[i], 0, 5);
        tournamentMinFee = Math.max(0, Math.min(1_000_000_000L, tournamentMinFee));
        tournamentMaxFee = Math.max(tournamentMinFee, Math.min(1_000_000_000_000L, tournamentMaxFee));
        tournamentMinPrize = Math.max(1, Math.min(1_000_000_000_000L, tournamentMinPrize));
        tournamentMaxPrize = Math.max(tournamentMinPrize, Math.min(1_000_000_000_000L, tournamentMaxPrize));
        tournamentMinCardPrize = Math.max(0, Math.min(1_000_000_000_000L, tournamentMinCardPrize));
        tournamentHostFeeShare = clampD(tournamentHostFeeShare, 0, 1);
        if (tournamentAiLevel == null || tournamentAiLevel.length != 3) tournamentAiLevel = new int[]{0, 1, 2};
        for (int i = 0; i < 3; i++) tournamentAiLevel[i] = Math.max(0, Math.min(3, tournamentAiLevel[i]));
        tournamentRegistrationSeconds = Math.max(20, Math.min(3600, tournamentRegistrationSeconds));
        tournamentMatchStartSeconds = Math.max(30, Math.min(1800, tournamentMatchStartSeconds));
        tournamentAiMatchSeconds = Math.max(0, Math.min(120, tournamentAiMatchSeconds));
        tournamentMaxActive = Math.max(1, Math.min(64, tournamentMaxActive));
        tournamentInviteRange = Math.max(0, Math.min(10_000, tournamentInviteRange));
        phoneTradesPerDay = Math.max(0, Math.min(1000, phoneTradesPerDay)); // 2.0.0
        phoneTradeMaxCards = Math.max(1, Math.min(9, phoneTradeMaxCards));
        phoneTradeNearbyRange = Math.max(1, Math.min(256, phoneTradeNearbyRange));
        giftsPerDay = Math.max(0, Math.min(1000, giftsPerDay));
        sharesPerDay = Math.max(0, Math.min(10_000, sharesPerDay));
        wonderPicksPerDay = Math.max(0, Math.min(100, wonderPicksPerDay));
        wonderPickPool = Math.max(5, Math.min(200, wonderPickPool));
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit this file and run /tcgshop reload (operator) or restart.");
        _help.put("spectate*", "Pack-opening spectators: when a player opens packs, players within spectateRange blocks (0 = anyone online) and, "
                + "with spectateFriendsAnywhere, their friends get a chat notice with a Watch button (at most one per spectateNoticeCooldown "
                + "seconds per opener). Watching shows a read-only copy of the same reveal, in sync; it never gives or moves any card. "
                + "Each player can refuse to be watched in the mod options.");
        _help.put("tournament*", "Phone tournaments (Tournaments app, needs phone tier tournamentMinTier to host): the host puts up a prize "
                + "(money between tournamentMinPrize and tournamentMaxPrize, or a card from their General Binder worth at least "
                + "tournamentMinCardPrize) that is held in escrow. Entry fee per seat = prize value x tournamentFeeRate[easy, medium, hard] x 4 / "
                + "seats (clamped to tournamentMinFee..tournamentMaxFee). Empty seats of the 4 or 8 player bracket are filled with AI duelists "
                + "(tournamentAiLevel per difficulty). The winner gets the prize and the host gets tournamentHostFeeShare of the fees; "
                + "if an AI duelist wins, the prize goes back to the host and that share of each fee is refunded to the entrants instead. "
                + "With tournamentInviteRange > 0 only players within that range of the host see, are invited to and can join a tournament. A cancelled tournament (host cancel, host leaving before the start, server restart) "
                + "refunds every fee and returns the prize; payouts for offline players are kept until they join.");
        _help.put("phoneTrade*", "2.0.0 Trade app: friends who are both online trade from anywhere (remoteTradesEnabled), anyone else only within "
                + "phoneTradeNearbyRange blocks in the same dimension. 1..phoneTradeMaxCards cards each side, from the inventory or the General "
                + "Binder; graded / damaged cards only between friends. Both sides are re-checked and swapped in one server tick. "
                + "phoneTradesPerDay = completed trades per player per in-game day. Every trade is logged.");
        _help.put("gifts/shares/wonder", "2.0.0: giftsPerDay gifts (friends only, General Binder copies; offline friends get them on join), "
                + "sharesPerDay card / binder page shares, wonderPicksPerDay Wonder Picks (one of 5 face-down cards from a friend's last "
                + "wonderPickPool pulls: you get a new copy, the friend loses nothing).");
    }

    private static double[] fix(double[] v, double[] def) {
        return v == null || v.length != def.length ? def.clone() : v;
    }

    private static double clampD(double v, double lo, double hi) {
        return Double.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
    }

    /** Old files: replace a changed default only when the file still holds the old one (none yet: version 1 is the first). */
    private void migrate() {
        if (configVersion < VERSION) configVersion = VERSION;
    }

    public static void load() {
        SocialConfig c = null;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, SocialConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values)", FILE, e);
        }
        if (c == null) c = new SocialConfig();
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
