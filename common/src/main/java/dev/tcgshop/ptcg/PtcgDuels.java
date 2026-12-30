package dev.tcgshop.ptcg;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import dev.tcgshop.advancement.CardAdvancements;
import dev.masterball.api.card.CardInfo;
import dev.tcgshop.collection.BinderData;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.duel.League;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.network.PtcgPayloads;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.ptcg.pocket.PocketRules;
import dev.tcgshop.shop.DecorBlocks;
import dev.tcgshop.shop.TcgBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * REAL Pokémon TCG matches (twinleaf.gg engine).
 *  · Play table: click = wait for an opponent (player-vs-player league) · Shift + click = friendly match against the AI.
 *  · Phone (TCG League → Play): friendly vs the AI (4 levels), LEAGUE vs the AI (ELO against its rating) and
 *    league queue against other players. Phone matches don't need a table.
 *  · Before starting, the deck is checked (60 legal cards and that you own the copies) and what's wrong is reported.
 *  · Suggestions: the engine's AI proposes your next move. Attack/ability animations come from the engine.
 */
public final class PtcgDuels {
    /** 1.8.0: index 4 = "challenger" (the Challenger NPC's tier: Champion search + archetype script, top pool decks). */
    public static final String[] LEVELS = {"easy", "normal", "hard", "champion", "challenger"};
    private static final double[] LEVEL_CHAOS = {1.0, 0.6, 0.25, 0.0, 0.0};
    public static final int[] LEVEL_RATING = {900, 1100, 1300, 1550, 1750};
    public static long[] LEVEL_REWARD = {800, 1_500, 3_000, 6_000, 10_000};
    /** The cost of losing a competitive match (League vs the AI per level; between players, fixed). */
    public static long[] LEVEL_PENALTY = {200, 400, 800, 1_500, 2_000};
    /** 1.8.0: levels the phone offers (easy..champion); the Challenger tier is only played through startAi callers. */
    public static final int PHONE_LEVELS = 4;
    /** 1.8.0: pool deck tier accepted per level (1 = only the best decks); easy and normal keep today's house decks. */
    private static final int[] LEVEL_TIER = {3, 3, 3, 2, 1};

    /** 1.8.0: a per-level table value; configs written before 1.8.0 have 4 entries, so missing levels use the last one. */
    public static long atLevel(long[] a, int level) {
        return a.length == 0 ? 0 : a[Math.max(0, Math.min(a.length - 1, level))];
    }

    public static int atLevel(int[] a, int level) {
        return a.length == 0 ? 0 : a[Math.max(0, Math.min(a.length - 1, level))];
    }
    public static long PVP_PENALTY = 600; // EconomyConfig
    /** 1.3 (C1): house bonus for the winner of a League match between players, and how many such wins per day pay it (EconomyConfig pvpHouseBonus*). */
    public static long PVP_HOUSE_BONUS = 100_000;
    public static int PVP_HOUSE_BONUS_DAILY = 5;
    /** 1.3: anti-farming rules of the PvP house bonus: paid wins per day against the same opponent, minimum turns and real minutes. */
    public static int PVP_HOUSE_BONUS_PER_OPPONENT = 1, PVP_HOUSE_BONUS_MIN_TURNS = 6, PVP_HOUSE_BONUS_MIN_MINUTES = 5;
    /** 1.3: house prizes (wins against the AI, friendly or League) paid per player and real day; 0 = no limit (EconomyConfig houseDuelDailyWins). */
    public static int HOUSE_PRIZE_DAILY = 10;

    /** 1.3: the real day (UTC) the daily duel counters use, so they cannot be reset by sleeping or fast game time. */
    public static long realDay() { return java.time.LocalDate.now(java.time.ZoneOffset.UTC).toEpochDay(); }

    private record MetaDeck(String id, String name, List<String> cards) {}

    private static List<MetaDeck> metaDecks;

    /** Competitive metagame decks (data/tcgshop/ptcg_meta_decks.json, generated with engine/meta_decks.js). */
    private static List<MetaDeck> metaDecks() {
        if (metaDecks == null) {
            metaDecks = new ArrayList<>();
            try (var in = PtcgDuels.class.getResourceAsStream("/data/tcgshop/ptcg_meta_decks.json")) {
                if (in != null) for (JsonElement e : JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray()) {
                    JsonObject o = e.getAsJsonObject();
                    List<String> cards = new ArrayList<>();
                    for (JsonElement c : o.getAsJsonArray("cards")) cards.add(c.getAsString());
                    metaDecks.add(new MetaDeck(o.get("id").getAsString(), o.get("name").getAsString(), cards));
                }
            } catch (Exception ex) {
                dev.tcgshop.TcgShop.LOGGER.warn("Could not read the meta decks: {}", ex.toString());
            }
        }
        return metaDecks;
    }
    private static final int IDLE_SECONDS = 150;
    private static final Gson GSON = new Gson();

    /** 1.8.0: public for the public startAi overload (Challenger, challenges, Tower). */
    public enum Mode { TABLE_PVP, CASUAL_AI, RANKED_AI, QUEUE_PVP, CHALLENGE }

    /** Bot pacing (ticks): pause between moves and before the first one. */
    private static final int BOT_STEP_DELAY = 38, BOT_FIRST_DELAY = 90;

    private static final class Match {
        final String id;
        final ServerLevel world;
        @Nullable final BlockPos table;
        final Mode mode;
        final int level;
        final UUID[] players = new UUID[2]; // null = AI
        final String[] names = new String[2];
        final JsonObject[] views = new JsonObject[2];
        final JsonObject[] gradedCards = {new JsonObject(), new JsonObject()};
        final long[] penalty = new long[2];
        final String[] suggestion = {"", ""};
        final int[] timeouts = new int[2];
        long lastChange, endedAt = -1;
        /** Next moment (world time) when the bot may act: gives time to read and see each move. */
        long botNext;
        int pending, ratingDelta;
        boolean over, started;
        /** 1.0 beta 3: told how a hooked NPC match ended (Wandering Duelist); it pays its own stakes. Fired once. */
        @Nullable NpcMatchHook hook;
        /** Prize shown on the result screen instead of the house reward (-1 = the house reward). */
        long shownReward = -1;
        /** 1.3: house bonus paid to the winner of this League PvP match (0 = none), shown on the result screen. */
        long houseBonus;
        /** 1.3: house prize really paid for this win against the AI (0 = none or daily limit reached), shown on the result screen. */
        long housePrize;
        /** 1.3: real time (ms) when the engine started the match (PvP house bonus minimum length). */
        long startedMs;
        /** 1.2 tournaments: told who won a player-vs-player match (friendly, no rating). Fired once. */
        @Nullable PvpMatchHook pvpHook;
        /** 1.8.0: the match's format, the AI's pool deck (id + archetype script, "" = house deck) and seat 0's energy types. */
        String format = "standard", aiDeckId = "", script = "";
        @Nullable String forcedDeckId;
        /** 1.8.0: the archetype script a challenge stage asks for (null = the pool deck's own script). */
        @Nullable String scriptOverride;
        List<String> playerTypes = List.of();
        /** 1.8.0: the energy types of each seat's deck (PvP: both players; vs the AI: seat 0 only). */
        @SuppressWarnings("unchecked") final List<String>[] seatTypes = new List[]{List.of(), List.of()};
        /** 1.8.0: seat 0's deck (challenge type / mono-type rules read it from MatchEnd). */
        List<String> deck0 = List.of();
        /** 2.1.0: each seat's Pocket Energy Zone (empty = the engine suggests one); unused in paper formats. */
        @SuppressWarnings("unchecked") final List<String>[] zones = new List[]{List.of(), List.of()};
        /** 2.2.1: the AI's deck (set on the engine thread) and the collector coin it flips (its main type; "" = by level). */
        volatile List<String> aiDeckCards;
        String aiCoin = "";

        Match(String id, ServerLevel world, @Nullable BlockPos table, Mode mode, int level) {
            this.id = id;
            this.world = world;
            this.table = table;
            this.mode = mode;
            this.level = level;
        }

        int seat(UUID u) { return u.equals(players[0]) ? 0 : u.equals(players[1]) ? 1 : -1; }

        boolean ai() { return players[1] == null; }

        boolean ranked() { return rankedMatch(mode, format); } // CHALLENGE = friendly; 2.1.0: Pocket never ranked
    }

    /** 2.1.0: does a match of this mode and format change the rating? (Pocket matches never do.) */
    public static boolean rankedMatch(Mode mode, @Nullable String format) {
        return (mode == Mode.TABLE_PVP || mode == Mode.QUEUE_PVP || mode == Mode.RANKED_AI) && !PocketRules.isPocket(format);
    }

    /**
     * 2.1.0: may a match of this kind play a selected Pocket format (League play, format null)? Only friendly matches
     * against the AI and table PvP, without a hook (tournaments, Tower, gyms, challenges, queue and ranked: Standard).
     */
    public static boolean pocketAllowed(Mode mode, boolean hooked) {
        return !hooked && (mode == Mode.CASUAL_AI || mode == Mode.TABLE_PVP);
    }

    /**
     * 1.0 beta 3 (Wandering Duelist): how a hooked NPC match ended. outcome: 1 = the player won; 0 = the player lost
     * (conceding, walking away from the table or disconnecting included); -1 = no winner after it started (draw or
     * aborted); -2 = it never started (deck refused, table taken...: the player was told why). Called once, on the
     * server thread; the player may be offline by then. With a hook the house reward is not paid (the hook pays).
     */
    public interface NpcMatchHook { void onEnd(UUID player, int outcome); }

    /**
     * 1.2 (phone tournaments): how a hooked player-vs-player match ended. winner = the winning player (null when there
     * is none); outcome: 1 = decided (winner set; conceding, walking away and disconnecting count as a loss), -1 = no
     * winner after it started (draw or aborted), -2 = it never started (deck refused, a player busy...).
     */
    public interface PvpMatchHook { void onEnd(@Nullable UUID winner, int outcome); }

    /**
     * 1.3 (C5): one finished match as seen by the listeners (official leagues, sponsored PvP...). players[1] is null
     * against the AI; winnerSeat -1 = no winner (draw / aborted after it started); hooked = a tournament / Wandering
     * Duelist / arena match whose result went to its own hook; turns and minutes = its length (real minutes).
     */
    public record MatchEnd(MinecraftServer server, UUID[] players, String[] names, boolean ai, boolean ranked, int level, int winnerSeat,
                           int turns, long minutes, boolean hooked,
                           // 1.8.0: format key, the AI's pool deck id ("" = house deck / PvP), energy types of seat 0's deck ("fire", "darkness"...)
                           String format, String aiDeckId, List<String> playerTypes,
                           // 1.8.0: energy types of seat 1's deck (PvP; empty vs the AI), Prize cards each seat took, seat 0's deck (engine names)
                           List<String> seat1Types, int[] prizesTaken, List<String> deck0) {
        /** 1.8.0: the energy types of that seat's deck. */
        public List<String> typesOf(int seat) {
            List<String> t = seat == 0 ? playerTypes : seat == 1 ? seat1Types : null;
            return t == null ? List.of() : t;
        }

        /** 1.8.0: Prize cards that seat took (0 if unknown). */
        public int prizesOf(int seat) {
            return prizesTaken != null && seat >= 0 && seat < prizesTaken.length ? prizesTaken[seat] : 0;
        }
    }

    /** 1.3 (C5): told about every match that ended with its engine result (called on the server thread, after the rewards). */
    public interface MatchListener { void onEnd(MatchEnd e); }

    private static final List<MatchListener> LISTENERS = new ArrayList<>();

    public static void addListener(MatchListener l) {
        if (l != null) LISTENERS.add(l);
    }

    private static void fireListeners(Match m, int ws, boolean hooked) {
        if (LISTENERS.isEmpty()) return;
        int turns = m.views[0] != null && m.views[0].has("turn") ? m.views[0].get("turn").getAsInt() : 0;
        long minutes = m.startedMs > 0 ? (System.currentTimeMillis() - m.startedMs) / 60_000L : 0;
        MatchEnd e = new MatchEnd(m.world.getServer(), m.players.clone(), m.names.clone(), m.ai(), m.ranked(), m.level, ws, turns, minutes, hooked,
                m.format, m.aiDeckId, m.playerTypes, m.ai() ? List.of() : m.seatTypes[1], prizesTaken(m), m.deck0);
        for (MatchListener l : LISTENERS) {
            try {
                l.onEnd(e);
            } catch (RuntimeException ex) {
                dev.tcgshop.TcgShop.LOGGER.warn("Match listener failed: {}", ex.toString());
            }
        }
    }

    /**
     * 1.8.0: Prize cards taken by each seat, from seat 0's view.
     * 2.1.0: a player takes Prize cards from their OWN Prize slots (engine check-effect), so each seat reads its own side
     * ("me" for seat 0, "opp" for seat 1) in both paper (6 minus own Prizes left) and Pocket (own points).
     */
    private static int[] prizesTaken(Match m) {
        int[] out = new int[2];
        JsonObject v = m.views[0];
        if (v == null) return out;
        for (int s = 0; s < 2; s++) {
            String own = s == 0 ? "me" : "opp";
            if (!v.has(own) || !v.get(own).isJsonObject()) continue;
            JsonObject o = v.getAsJsonObject(own);
            if (PocketRules.isPocket(m.format)) {
                if (o.has("points")) out[s] = Math.max(0, o.get("points").getAsInt());
                continue;
            }
            if (o.has("prizes")) out[s] = Math.max(0, 6 - o.get("prizes").getAsInt());
        }
        return out;
    }

    private static void firePvp(@Nullable PvpMatchHook h, @Nullable UUID winner, int outcome) {
        if (h == null) return;
        try {
            h.onEnd(winner, outcome);
        } catch (RuntimeException ex) {
            dev.tcgshop.TcgShop.LOGGER.warn("PvP match hook failed: {}", ex.toString());
        }
    }

    private static void fireHook(@Nullable NpcMatchHook h, UUID player, int outcome) {
        if (h == null || player == null) return;
        try {
            h.onEnd(player, outcome);
        } catch (RuntimeException ex) {
            dev.tcgshop.TcgShop.LOGGER.warn("NPC match hook failed: {}", ex.toString());
        }
    }

    private static final Map<UUID, Match> BY_PLAYER = new HashMap<>();
    private static final Map<String, Match> MATCHES = new LinkedHashMap<>();
    private static final Map<BlockPos, UUID> WAITING = new HashMap<>();
    private static final List<UUID> QUEUE = new ArrayList<>();
    /** Pending challenges: challenged -> (challenger, expires at server tick). */
    private static final Map<UUID, Object[]> CHALLENGES = new HashMap<>();
    /**
     * 1.2 review fix: tournament matches accepted but still checking the decks (async), player -> since (ms). They count
     * as busy so the tournament watchdog does not take a slow deck check for a dead game. Cleared when the match
     * registers or its hook fires; the timeout only covers an engine that never answers.
     */
    private static final Map<UUID, Long> STARTING = new HashMap<>();
    private static final long STARTING_TIMEOUT_MS = 120_000;
    private static int counter;

    private PtcgDuels() {}

    public static void register() {
        ServerEvents.TICK_END.register(PtcgDuels::tick);
        PlayerEvents.LEAVE.register(player -> {
            UUID u = player.getUUID();
            Match m = BY_PLAYER.get(u);
            // 1.0 beta 3: leaving a hooked NPC match (Wandering Duelist) is a loss settled right now, not after the async
            // concede below (on a server stop or a single-player quit that result may never arrive)
            if (m != null && m.hook != null && m.started && !m.over && u.equals(m.players[0])) {
                NpcMatchHook hook = m.hook;
                m.hook = null;
                fireHook(hook, u, 0);
            }
            if (m != null) concede(m, u);
            WAITING.values().removeIf(x -> x.equals(u));
            QUEUE.remove(u);
            LAST_ACTION.remove(u); // 1.8.0: League anti-spam state
            SYNC_AGAIN.remove(u);
        });
    }

    private static int clientId(int seat) { return seat + 1; }

    public static boolean inQueue(UUID u) { return QUEUE.contains(u); }

    @Nullable
    private static Match tableMatch(BlockPos table) {
        for (Match m : MATCHES.values()) if (table.equals(m.table)) return m;
        return null;
    }

    private static boolean engineReady(ServerPlayer p) {
        if (PtcgEngine.ready() && PtcgCards.briefReady()) return true;
        if (PtcgEngine.unloadedIdle() && PtcgCards.briefReady()) {
            // 1.4.0 (O, B6): closed for idleness only; start reloading now, the match's first call() waits for it
            PtcgEngine.preload();
            return true;
        }
        if (PtcgEngine.failed()) p.displayClientMessage(Component.translatable("tcgshop.ptcg.engine_failed").withStyle(ChatFormatting.RED), false);
        else {
            p.displayClientMessage(Component.translatable("tcgshop.ptcg.loading").withStyle(ChatFormatting.GRAY), true);
            PtcgEngine.preload().thenRun(PtcgCards::loadBrief);
        }
        return false;
    }

    // ------------------------------------------------------------------ tables

    public static void useTable(ServerPlayer p, BlockPos tablePos, boolean vsAi) {
        final BlockPos table = tablePos.immutable();
        Match mine = BY_PLAYER.get(p.getUUID());
        if (mine != null) { sendViews(mine, true); return; }
        // 1.0 beta 3: the Wandering Duelist's own table (stakes window, busy with someone else...)
        if (dev.tcgshop.world.duelist.WanderingDuelists.interceptTable(p, table)) return;
        // 1.0: chairs requirement, customer exhibitions holding the table and pending customer challenges (PlayTables)
        if (PlayTables.intercept(p, table)) return;
        if (!engineReady(p)) return;
        if (tableMatch(table) != null) {
            p.displayClientMessage(Component.translatable("tcgshop.duel.table_busy").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (vsAi) {
            startAi(p, table, Mode.CASUAL_AI, 1);
            return;
        }
        UUID waiting = WAITING.get(table);
        ServerPlayer other = waiting == null ? null : p.getServer().getPlayerList().getPlayer(waiting);
        if (other == p) {
            WAITING.remove(table);
            p.displayClientMessage(Component.translatable("tcgshop.duel.wait_cancel").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (other == null || other.distanceToSqr(table.getCenter()) > 12 * 12 || playing(waiting)) {
            deckFor(p, null, true, (deck, f) -> { // 2.1.0: a table PvP match may be Pocket
                if (deck == null) return;
                WAITING.put(table, p.getUUID());
                p.displayClientMessage(Component.translatable("tcgshop.duel.waiting").withStyle(ChatFormatting.AQUA), false);
                for (ServerPlayer o : p.serverLevel().getPlayers(o -> o != p && o.distanceToSqr(table.getCenter()) < 24 * 24))
                    o.displayClientMessage(Component.translatable("tcgshop.duel.waiting_other", p.getDisplayName()).withStyle(ChatFormatting.AQUA), false);
            });
            return;
        }
        WAITING.remove(table);
        startPvp(other, p, table, Mode.TABLE_PVP);
    }

    // ------------------------------------------------------------------ 1.0: helpers for PlayTables (customer challenges)

    /** Is that table taken: a match on it (running or just finished) or a player waiting there for an opponent? */
    public static boolean tableInUse(BlockPos table) {
        return tableMatch(table) != null || WAITING.containsKey(table);
    }

    /** Is a match running (not yet over) on that table? */
    public static boolean tableMatchRunning(BlockPos table) {
        Match m = tableMatch(table);
        return m != null && !m.over;
    }

    /**
     * 2.7.1: is that player in a match that is still going on? A finished match stays registered for a few seconds (its
     * result screen); it used to count as busy, so the next game of a best-of-3 was refused. It is closed here instead.
     */
    private static boolean playing(UUID player) {
        Match m = BY_PLAYER.get(player);
        if (m == null) return false;
        if (!m.over) return true;
        remove(m);
        return false;
    }

    /** Is that player in a match (any mode) or in the league queue? */
    public static boolean busy(UUID player) {
        Match m = BY_PLAYER.get(player);
        return m != null && !m.over || QUEUE.contains(player) || starting(player);
    }

    /** Is a tournament match of that player accepted and still being set up (deck check)? */
    public static boolean starting(UUID player) {
        Long since = STARTING.get(player);
        if (since == null) return false;
        if (System.currentTimeMillis() - since > STARTING_TIMEOUT_MS) { STARTING.remove(player); return false; }
        return true;
    }

    /**
     * 1.2 (tournaments): a free play table within {@code radius} blocks of the player (no match, nobody waiting, no
     * customer scene, not a Wandering Duelist's table, chairs requirement met), nearest first; null = none.
     */
    @Nullable
    public static BlockPos freeTableNear(ServerPlayer p, int radius) {
        ServerLevel w = p.serverLevel();
        BlockPos c = p.blockPosition(), best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-radius, -2, -radius), c.offset(radius, 2, radius))) {
            if (!w.getBlockState(q).is(TcgBlocks.PLAY_TABLE)) continue;
            double d = q.getCenter().distanceToSqr(p.position());
            if (d >= bestD || d > (double) radius * radius) continue;
            BlockPos t = q.immutable();
            if (tableInUse(t) || !PlayTables.availableForPlayers(w, t) || dev.tcgshop.world.duelist.WanderingDuelists.isDuelistTable(w, t)) continue;
            best = t;
            bestD = d;
        }
        return best;
    }

    /** Starts loading the engine in the background (so an accepted challenge can begin right away). */
    public static void warmUp() {
        if (!PtcgEngine.ready() && !PtcgEngine.failed()) PtcgEngine.preload().thenRun(PtcgCards::loadBrief);
    }

    /**
     * 1.0: a shop customer challenged the player at a play table and they accepted: a friendly match against the AI at
     * that level, shown with the customer's name (same rewards as a friendly match against the house, no penalty).
     * false = it could not start now (busy, table taken or the engine still loading: the player was told why).
     */
    public static boolean startNpcMatch(ServerPlayer p, BlockPos table, String npcName, int level) {
        return startNpcMatch(p, table, npcName, level, -1, null);
    }

    /**
     * 1.0 beta 3 (Wandering Duelist): same as above, but the hook is told the result and pays its own stakes (no house
     * reward); shownReward is the prize shown on the result screen. When this returns true the hook is always called
     * later (with -2 if the match then could not start).
     */
    public static boolean startNpcMatch(ServerPlayer p, BlockPos table, String npcName, int level, long shownReward, @Nullable NpcMatchHook hook) {
        BlockPos t = table.immutable();
        if (playing(p.getUUID())) return false;
        if (tableMatch(t) != null) {
            p.displayClientMessage(Component.translatable("tcgshop.duel.table_busy").withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!engineReady(p)) return false;
        WAITING.values().removeIf(x -> x.equals(p.getUUID()));
        QUEUE.remove(p.getUUID());
        startAi(p, t, Mode.CASUAL_AI, level, npcName, hook, shownReward);
        return true;
    }

    /**
     * 1.2 (phone tournaments): a friendly match against an AI duelist of that level with no table (played on the phone
     * duel screen), shown with the duelist's name. The hook is told the result like {@link #startNpcMatch} (no house
     * reward, no penalty). false = it could not start now (busy or the engine still loading: the player was told why);
     * when this returns true the hook is always called later (with -2 if the match then could not start).
     */
    public static boolean startTournamentAi(ServerPlayer p, String npcName, int level, NpcMatchHook hook) {
        return startTournamentAi(p, null, npcName, level, hook);
    }

    /** Same, played at that play table when it is not null (board on the table, result line for the bystanders). */
    public static boolean startTournamentAi(ServerPlayer p, @Nullable BlockPos table, String npcName, int level, NpcMatchHook hook) {
        if (playing(p.getUUID()) || starting(p.getUUID())) {
            p.displayClientMessage(Component.translatable("tcgshop.ptcg.challenge.busy_self").withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!engineReady(p)) return false;
        if (table != null && tableMatch(table) != null) table = null; // taken meanwhile: phone screen instead
        WAITING.values().removeIf(x -> x.equals(p.getUUID()));
        QUEUE.remove(p.getUUID());
        UUID who = p.getUUID();
        STARTING.put(who, System.currentTimeMillis());
        startAi(p, table == null ? null : table.immutable(), Mode.CASUAL_AI, level, npcName, (u, outcome) -> {
            STARTING.remove(who);
            hook.onEnd(u, outcome);
        }, 0);
        return true;
    }

    /**
     * 1.2 (phone tournaments): a friendly player-vs-player match (no rating, no penalty, no table) whose result goes to
     * the hook. false = it could not start now (someone busy or the engine still loading); when this returns true the
     * hook is always called later (with -2 if the match then could not start).
     */
    public static boolean startTournamentPvp(ServerPlayer a, ServerPlayer b, PvpMatchHook hook) {
        return startTournamentPvp(a, b, null, hook);
    }

    /** Same, played at that play table when it is not null. */
    public static boolean startTournamentPvp(ServerPlayer a, ServerPlayer b, @Nullable BlockPos table, PvpMatchHook hook) {
        if (a == b || playing(a.getUUID()) || playing(b.getUUID()) || starting(a.getUUID()) || starting(b.getUUID())) return false;
        if (!engineReady(a) || !engineReady(b)) return false;
        for (ServerPlayer x : new ServerPlayer[]{a, b}) {
            WAITING.values().removeIf(u -> u.equals(x.getUUID()));
            QUEUE.remove(x.getUUID());
        }
        if (table != null && tableMatch(table) != null) table = null;
        UUID ua = a.getUUID(), ub = b.getUUID();
        long now = System.currentTimeMillis();
        STARTING.put(ua, now);
        STARTING.put(ub, now);
        startPvp(a, b, table == null ? null : table.immutable(), Mode.CHALLENGE, (winner, outcome) -> {
            STARTING.remove(ua);
            STARTING.remove(ub);
            hook.onEnd(winner, outcome);
        });
        return true;
    }

    private static void startAi(ServerPlayer p, @Nullable BlockPos table, Mode mode, int level) {
        startAi(p, table, mode, level, null);
    }

    /** opponentName: shown instead of the AI level name (1.0: a shop customer who challenged you at a table). */
    private static void startAi(ServerPlayer p, @Nullable BlockPos table, Mode mode, int level, @Nullable String opponentName) {
        startAi(p, table, mode, level, opponentName, null, -1);
    }

    private static void startAi(ServerPlayer p, @Nullable BlockPos table, Mode mode, int level, @Nullable String opponentName,
                                @Nullable NpcMatchHook hook, long shownReward) {
        startAi(p, table, mode, level, opponentName, hook, shownReward, null, null);
    }

    /**
     * 1.8.0 (Challenger, PvE challenges, later the Tower): a match against the AI at any level (0..4, 4 = challenger) in a
     * format ("standard", "expanded", "unlimited", "glc", "retro"; null = standard) with an optional forced pool deck id
     * (null = picked from the format's pool by level; an unknown id falls back to that pick). table null = phone screen.
     * With a hook no house prize is paid (the caller pays) and the hook is called exactly once: winner = the player
     * if they won; outcome 1 with winner null = the AI won (conceding or leaving included); -1 = no winner; -2 = it never
     * started (busy, engine loading, deck refused). Returns false when it could not start now (the hook already got -2).
     */
    public static boolean startAi(ServerPlayer p, @Nullable BlockPos table, Mode mode, int level, @Nullable String opponentName,
                                  @Nullable String format, @Nullable String forcedDeckId, @Nullable PvpMatchHook hook) {
        return startAi(p, table, mode, level, opponentName, format, forcedDeckId, null, hook);
    }

    /** 1.8.0: same, with the bot's archetype script (a challenge stage's "script"; null or "" = the pool deck's own script). */
    public static boolean startAi(ServerPlayer p, @Nullable BlockPos table, Mode mode, int level, @Nullable String opponentName,
                                  @Nullable String format, @Nullable String forcedDeckId, @Nullable String script, @Nullable PvpMatchHook hook) {
        UUID who = p.getUUID();
        if (playing(who) || starting(who)) {
            p.displayClientMessage(Component.translatable("tcgshop.ptcg.challenge.busy_self").withStyle(ChatFormatting.RED), true);
            firePvp(hook, null, -2);
            return false;
        }
        if (!engineReady(p)) { firePvp(hook, null, -2); return false; }
        if (table != null && tableMatch(table) != null) table = null; // taken: phone screen instead
        WAITING.values().removeIf(x -> x.equals(who));
        QUEUE.remove(who);
        NpcMatchHook inner = null;
        if (hook != null) {
            STARTING.put(who, System.currentTimeMillis());
            inner = (u, outcome) -> {
                STARTING.remove(who);
                firePvp(hook, outcome == 1 ? u : null, outcome == 0 ? 1 : outcome);
            };
        }
        startAi(p, table == null ? null : table.immutable(), mode, level, opponentName, inner, hook == null ? -1 : 0, format, forcedDeckId, script);
        return true;
    }

    private static void startAi(ServerPlayer p, @Nullable BlockPos table, Mode mode, int level, @Nullable String opponentName,
                                @Nullable NpcMatchHook hook, long shownReward, @Nullable String format, @Nullable String forcedDeckId) {
        startAi(p, table, mode, level, opponentName, hook, shownReward, format, forcedDeckId, null);
    }

    private static void startAi(ServerPlayer p, @Nullable BlockPos table, Mode mode, int level, @Nullable String opponentName,
                                @Nullable NpcMatchHook hook, long shownReward, @Nullable String format, @Nullable String forcedDeckId,
                                @Nullable String script) {
        UUID who = p.getUUID();
        // 1.8.0: a format match uses that format's saved deck; League play (format null) the selected format's deck
        // 2.1.0: a selected Pocket format only plays in friendly matches against the AI with no hook (else Standard)
        deckFor(p, format == null || format.isBlank() ? null : format, pocketAllowed(mode, hook != null), (deck, used) -> {
            if (deck == null || playing(p.getUUID())) { fireHook(hook, who, -2); return; }
            if (opponentName != null && table != null && tableMatch(table) != null) { fireHook(hook, who, -2); return; } // someone took the table meanwhile
            Match m = new Match("m" + (++counter), p.serverLevel(), table, mode, Math.max(0, Math.min(LEVELS.length - 1, level)));
            m.hook = hook;
            m.shownReward = shownReward;
            m.format = used; // 1.8.0: the format the deck was checked in (the AI's pool and MatchEnd.format follow it)
            m.forcedDeckId = forcedDeckId == null || forcedDeckId.isBlank() ? null : forcedDeckId;
            m.scriptOverride = script == null || script.isBlank() ? null : script;
            m.playerTypes = deckTypes(deck);
            m.seatTypes[0] = m.playerTypes;
            m.deck0 = List.copyOf(deck);
            if (PocketRules.isPocket(used)) m.zones[0] = pocketZone(p); // 2.1.0
            m.players[0] = p.getUUID();
            m.names[0] = p.getName().getString();
            m.names[1] = opponentName != null ? opponentName : Component.translatable("tcgshop.ptcg.ai_name." + LEVELS[m.level]).getString();
            // 1.8.0: Hard and up (or a forced deck) play a deck from the format's pool, picked in start() by the engine;
            // the old meta list is only the fallback when the pool is empty. Easy and Normal keep today's house decks.
            if (m.level >= 2 || m.forcedDeckId != null) {
                List<MetaDeck> metas = metaDecks();
                MetaDeck md = metas.isEmpty() ? null : metas.get(new java.util.Random().nextInt(metas.size()));
                start(m, deck, null, md == null ? null : md.cards());
                return;
            }
            start(m, deck, null);
        });
    }

    /** 1.8.0: the energy types a deck plays ("fire", "darkness"...; its Pokemon types when it has no Energy). */
    public static List<String> deckTypes(@Nullable List<String> deck) {
        if (deck == null) return List.of();
        java.util.LinkedHashSet<String> energy = new java.util.LinkedHashSet<>(), pokemon = new java.util.LinkedHashSet<>();
        for (String f : deck) {
            JsonObject b = PtcgCards.brief(f);
            if (b == null) continue;
            if (b.has("prov") && b.get("prov").isJsonArray()) for (JsonElement t : b.getAsJsonArray("prov")) addType(energy, t);
            else if (b.has("ct") && b.get("ct").isJsonArray()) for (JsonElement t : b.getAsJsonArray("ct")) addType(pokemon, t);
        }
        return List.copyOf(energy.isEmpty() ? pokemon : energy);
    }

    /** twinleaf CardType ordinals: 0 any, 1 grass ... 8 metal, 9 colorless, 10 fairy, 11 dragon. */
    private static final String[] TYPE_KEYS = {"", "grass", "fire", "water", "lightning", "psychic", "fighting", "darkness", "metal", "colorless", "fairy", "dragon"};

    /** 1.8.0: twinleaf CardType ordinals of a brief's "ct" / "prov" (an array, or a single number). */
    private static List<Integer> typeOrdinals(@Nullable JsonElement e) {
        List<Integer> out = new ArrayList<>();
        if (e == null || e.isJsonNull()) return out;
        try {
            if (e.isJsonArray()) for (JsonElement x : e.getAsJsonArray()) out.add(x.getAsInt());
            else out.add(e.getAsInt());
        } catch (RuntimeException ignored) { /* not numbers */ }
        return out;
    }

    /**
     * 1.8.0: challenge type rules, checked on the Pokémon too (not only the Energy). mono: every Pokémon is that type or
     * Colorless, at least one is that type, and every Energy provides only that type or Colorless (an any-type special
     * Energy breaks it). Otherwise ("type:"): more than half of the Pokémon are that type. Unknown cards are ignored.
     */
    public static boolean typeRuleOk(@Nullable List<String> deck, String type, boolean mono) {
        if (deck == null || deck.isEmpty()) return false;
        int want = java.util.Arrays.asList(TYPE_KEYS).indexOf(dev.tcgshop.duel.quests.QuestDefs.normType(type));
        if (want <= 0) return false;
        final int colorless = 9;
        int pokemon = 0, ofType = 0;
        for (String f : deck) {
            JsonObject b = PtcgCards.brief(f);
            if (b == null) continue;
            if (b.has("prov")) {
                if (mono) for (int t : typeOrdinals(b.get("prov"))) if (t != want && t != colorless) return false;
                continue;
            }
            if (!b.has("ct")) continue; // a Trainer
            List<Integer> ct = typeOrdinals(b.get("ct"));
            pokemon++;
            if (ct.contains(want)) ofType++;
            else if (mono && !(ct.size() == 1 && ct.get(0) == colorless)) return false;
        }
        return mono ? ofType > 0 : ofType * 2 > pokemon;
    }

    private static void addType(java.util.Set<String> out, JsonElement t) {
        try {
            int i = t.getAsInt();
            if (i > 0 && i < TYPE_KEYS.length) out.add(TYPE_KEYS[i]);
        } catch (RuntimeException ignored) { /* not a number */ }
    }

    private static void startPvp(ServerPlayer a, ServerPlayer b, @Nullable BlockPos table, Mode mode) {
        startPvp(a, b, table, mode, null);
    }

    private static void startPvp(ServerPlayer a, ServerPlayer b, @Nullable BlockPos table, Mode mode, @Nullable PvpMatchHook hook) {
        startPvp(a, b, table, mode, hook, false, false);
    }

    /** 2.1.0: quietA/quietB = that player's deck was already checked (queue join, challenge sent), so the "Pocket: Standard instead" notice was already shown. */
    private static void startPvp(ServerPlayer a, ServerPlayer b, @Nullable BlockPos table, Mode mode, @Nullable PvpMatchHook hook, boolean quietA, boolean quietB) {
        boolean pocketOk = pocketAllowed(mode, hook != null); // 2.1.0: Pocket only at a table, unhooked
        deckFor(a, null, pocketOk, quietA, (d1, f1) -> {
            if (d1 == null) { b.displayClientMessage(Component.translatable("tcgshop.ptcg.opp_no_deck", a.getDisplayName()).withStyle(ChatFormatting.RED), false); firePvp(hook, null, -2); return; }
            deckFor(b, null, pocketOk, quietB, (d2, f2) -> {
                if (d2 == null) { a.displayClientMessage(Component.translatable("tcgshop.ptcg.opp_no_deck", b.getDisplayName()).withStyle(ChatFormatting.RED), false); firePvp(hook, null, -2); return; }
                if (playing(a.getUUID()) || playing(b.getUUID()) || (table != null && tableMatch(table) != null)) { firePvp(hook, null, -2); return; }
                if (PocketRules.isPocket(f1) != PocketRules.isPocket(f2)) { // 2.1.0: a Pocket deck never meets a paper deck
                    for (ServerPlayer x : new ServerPlayer[]{a, b})
                        x.displayClientMessage(Component.translatable("tcgshop.ptcg.pocket.mismatch").withStyle(ChatFormatting.RED), false);
                    firePvp(hook, null, -2);
                    return;
                }
                Match m = new Match("m" + (++counter), b.serverLevel(), table, mode, 1);
                m.pvpHook = hook;
                // 1.8.0: each seat's deck types (type quests for both players); the format only when both decks share it
                m.seatTypes[0] = deckTypes(d1);
                m.seatTypes[1] = deckTypes(d2);
                m.playerTypes = m.seatTypes[0];
                m.deck0 = List.copyOf(d1);
                m.format = f1.equals(f2) ? f1 : "mixed";
                if (PocketRules.isPocket(m.format)) { m.zones[0] = pocketZone(a); m.zones[1] = pocketZone(b); } // 2.1.0
                m.players[0] = a.getUUID();
                m.names[0] = a.getName().getString();
                m.players[1] = b.getUUID();
                m.names[1] = b.getName().getString();
                start(m, d1, d2);
            });
        });
    }

    private static void start(Match m, List<String> deck1, @Nullable List<String> deck2) { start(m, deck1, deck2, null); }

    private static void start(Match m, List<String> deck1, @Nullable List<String> deck2, @Nullable List<String> aiDeck) {
        MATCHES.put(m.id, m);
        MinecraftServer srv = m.world.getServer();
        m.gradedCards[0] = gradedInDeck(m.players[0] == null ? null : srv.getPlayerList().getPlayer(m.players[0]), deck1);
        if (deck2 != null) m.gradedCards[1] = gradedInDeck(m.players[1] == null ? null : srv.getPlayerList().getPlayer(m.players[1]), deck2);
        for (UUID u : m.players) if (u != null) { BY_PLAYER.put(u, m); QUEUE.remove(u); STARTING.remove(u); }
        m.pending++;
        MinecraftServer server = m.world.getServer();
        int seed = (int) (System.nanoTime() & 0x7FFFFFFF);
        boolean pocket = PocketRules.isPocket(m.format); // 2.1.0
        List<String> zone0 = m.zones[0], zone1 = m.zones[1];
        PtcgEngine.call(api -> {
            // 1.8.0: Hard and up / a forced deck: the format's deck pool first ({id, name, script, deck}), else the old meta deck
            JsonObject pick = deck2 == null && m.ai() && (m.level >= 2 || m.forcedDeckId != null) ? poolPick(api, m, seed) : null;
            List<String> d2 = deck2 != null ? deck2 : pick != null ? GSON.fromJson(pick.get("deck"), new TypeToken<List<String>>() {}.getType()) : null;
            // 1.8.0: fallbacks are checked in the match's format: the old meta list (Hard and up only), then a house deck
            if (d2 == null && aiDeck != null && !pocket && m.level >= 2 && PtcgEngine.str(api, "validateDeck", GSON.toJson(aiDeck), m.format).isEmpty()) d2 = aiDeck;
            if (d2 == null) {
                d2 = GSON.fromJson(pocket // 2.1.0: a 20-card Pocket house deck from the playable Pocket cards
                        ? PtcgEngine.str(api, "buildDeck", pocketHousePool(), seed & 0xFFFFFF, LEVEL_CHAOS[m.level], null, PocketRules.FORMAT)
                        : PtcgEngine.str(api, "buildDeck", housePool(), seed & 0xFFFFFF, LEVEL_CHAOS[m.level]), new TypeToken<List<String>>() {}.getType());
                // a house deck is the tradition in Standard; another format never gets an off-format AI deck: a deck from that
                // format's pool instead (Easy / Normal too), else the match is refused (-2: a challenge refunds its fee)
                if (m.ai() && !m.format.equals(League.FORMATS[0]) && !PtcgEngine.str(api, "validateDeck", GSON.toJson(d2), m.format).isEmpty()) {
                    if (pick == null) {
                        DeckPools.ensure(api);
                        pick = legalPick(api, m, PtcgEngine.str(api, "pickDeck", m.format, atLevel(LEVEL_TIER, m.level), seed));
                    }
                    if (pick == null) return new String[]{"NO_AI_DECK:" + m.format, "", "", ""};
                    d2 = GSON.fromJson(pick.get("deck"), new TypeToken<List<String>>() {}.getType());
                }
            }
            String script = m.scriptOverride != null ? m.scriptOverride : pick != null && pick.has("script") ? pick.get("script").getAsString() : "generic";
            JsonObject p1 = new JsonObject(), p2 = new JsonObject();
            p1.addProperty("id", 1);
            p1.addProperty("name", m.names[0]);
            p1.add("deck", GSON.toJsonTree(deck1));
            p2.addProperty("id", 2);
            p2.addProperty("name", m.names[1]);
            p2.add("deck", GSON.toJsonTree(d2));
            if (m.ai()) m.aiDeckCards = List.copyOf(d2); // 2.2.1: its collector coin follows its main type
            if (pocket) { // 2.1.0: Energy Zones (empty = the engine suggests one; the AI's from its pool deck)
                List<String> z2 = zone1;
                if (m.ai()) {
                    z2 = pick != null && pick.has("zone") && pick.get("zone").isJsonArray()
                            ? PocketRules.cleanZone(GSON.fromJson(pick.get("zone"), new TypeToken<List<String>>() {}.getType())) : List.of();
                    if (z2.isEmpty()) z2 = suggestZone(api, d2);
                }
                p1.add("zone", GSON.toJsonTree(zone0));
                p2.add("zone", GSON.toJsonTree(z2));
            }
            if (m.ai()) {
                JsonObject bot = new JsonObject(); // 1.8.0: {level, script, seed}: 0-1 SimpleTacticsAi as before, 2+ ProAi
                bot.addProperty("level", m.level);
                bot.addProperty("script", script);
                bot.addProperty("seed", seed);
                p2.add("bot", bot);
            } else p2.addProperty("bot", false);
            String err;
            if (pocket) {
                JsonObject opts = new JsonObject(); // 2.1.0
                opts.addProperty("format", PocketRules.FORMAT);
                opts.addProperty("seed", seed);
                err = PtcgEngine.str(api, "create", m.id, p1.toString(), p2.toString(), opts.toString());
            } else err = PtcgEngine.str(api, "create", m.id, p1.toString(), p2.toString());
            return new String[]{err, pick != null ? pick.get("id").getAsString() : "", pick != null && pick.has("name") ? pick.get("name").getAsString() : "", script};
        }).whenComplete((res, ex) -> server.execute(() -> {
            m.pending--;
            String err = res == null ? null : res[0];
            if (res != null && ex == null) m.script = res[3];
            if (m.ai() && m.aiDeckCards != null) m.aiCoin = dev.tcgshop.coins.TcgCoins.aiCoin(m.aiDeckCards, m.level); // 2.2.1
            if (res != null && ex == null && !res[1].isEmpty()) {
                m.aiDeckId = res[1];
                if (!res[2].isEmpty()) m.names[1] = m.names[1] + " · " + res[2];
            }
            if (ex != null || (err != null && !err.isEmpty())) {
                for (UUID u : m.players) {
                    ServerPlayer pl = u == null ? null : server.getPlayerList().getPlayer(u);
                    if (pl != null) pl.displayClientMessage(Component.translatable("tcgshop.ptcg.start_failed", ex != null ? ex.getMessage() : err).withStyle(ChatFormatting.RED), false);
                }
                remove(m);
                return;
            }
            m.started = true;
            m.startedMs = System.currentTimeMillis();
            m.lastChange = m.world.getGameTime();
            for (UUID u : m.players) {
                ServerPlayer pl = u == null ? null : server.getPlayerList().getPlayer(u);
                if (pl != null) pl.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.9f);
            }
            refresh(m, true);
        }));
    }

    /**
     * 1.8.0: the AI's pool deck (engine thread): the forced id when it exists, else pickDeck(format, tier, seed) by level.
     * null = no pool (FORMATS not loaded / empty / an engine without the pool API) or an illegal deck.
     */
    @Nullable
    private static JsonObject poolPick(PtcgEngine.Api api, Match m, int seed) {
        try {
            DeckPools.ensure(api); // 1.8.0: formats + deck pool into this engine instance (again after an idle unload)
            if (m.forcedDeckId != null) {
                JsonObject forced = legalPick(api, m, PtcgEngine.str(api, "poolDeck", m.forcedDeckId));
                if (forced != null) return forced;
                dev.tcgshop.TcgShop.LOGGER.warn("[duels] forced AI deck '{}' is missing or not legal in {}: falling back", m.forcedDeckId, m.format);
                if (m.level < 2) return null; // an easy stage gets a house deck, not a random strong pool deck
            }
            return legalPick(api, m, PtcgEngine.str(api, "pickDeck", m.format, atLevel(LEVEL_TIER, m.level), seed));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** 1.8.0: a pool deck JSON ({id, name, script, deck}) if it parses and is legal in the match's format, else null. */
    @Nullable
    private static JsonObject legalPick(PtcgEngine.Api api, Match m, @Nullable String json) {
        if (json == null || json.isEmpty()) return null;
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        if (!o.has("id") || !o.has("deck") || !o.get("deck").isJsonArray()) return null;
        return PtcgEngine.str(api, "validateDeck", o.get("deck").toString(), m.format).isEmpty() ? o : null;
    }

    // ------------------------------------------------------------------ decks

    private static String poolCache;

    /** AI pool: every cobbletcg card the engine has implemented (so they always have an image). */
    private static String housePool() {
        if (poolCache == null) {
            JsonObject o = new JsonObject();
            for (var id : net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet()) {
                String f = CardInfo.isCard(id) && !PocketRules.isPocketItem(id.toString()) ? PtcgCards.engineName(id.toString()) : null; // 2.1.0: no Pocket
                if (f != null) o.addProperty(f, 4);
            }
            o.addProperty("__house", 1);
            poolCache = o.toString();
        }
        return poolCache;
    }

    private static String pocketPoolCache;

    /** 2.1.0: Pocket AI pool: every playable Pocket card (A1 / A1a / P-A) the engine knows, 2 copies (stubs are skipped by buildDeck). */
    public static String pocketHousePool() {
        if (pocketPoolCache == null) {
            JsonObject o = new JsonObject();
            for (var id : net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet()) {
                String f = CardInfo.isCard(id) && PocketRules.isPlayableItem(id.toString()) ? PtcgCards.engineName(id.toString()) : null;
                if (f != null) o.addProperty(f, PocketRules.MAX_COPIES);
            }
            o.addProperty("__house", 1);
            pocketPoolCache = o.toString();
        }
        return pocketPoolCache;
    }

    /** Your cards playable in the real TCG: engine name -> copies (General Binder you carry, your Personal Binders + inventory). */
    public static Map<String, Integer> pool(ServerPlayer p) {
        Map<String, Integer> out = new LinkedHashMap<>();
        BinderData d = CollectionService.ownedBinder(p);
        if (d != null) for (var e : d.counts.entrySet()) {
            String f = PtcgCards.engineName(e.getKey());
            if (f != null) out.merge(f, e.getValue(), Integer::sum);
        }
        // 1.0: print variants and graded cards are filed in the General Binder as full stacks, and cards can live in a
        // Personal Binder (the starter one); before 1.0 both stayed in the inventory, so they must still count as owned
        if (d != null) for (BinderData.Special s : d.specials) {
            String f = PtcgCards.engineName(CardInfo.id(s.stack).toString());
            if (f != null && s.count > 0) out.merge(f, s.count, Integer::sum);
        }
        for (ItemStack pb : personalBinders(p)) {
            for (String id : pb.getOrDefault(dev.tcgshop.item.TcgItems.PERSONAL_BINDER_DATA, dev.tcgshop.binder.PersonalBinderData.DEFAULT).slots()) {
                if (id.isEmpty() || id.startsWith("wish:")) continue;
                String f = PtcgCards.engineName(id);
                if (f != null) out.merge(f, 1, Integer::sum);
            }
        }
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!CardInfo.isCard(st)) continue;
            String f = PtcgCards.engineName(CardInfo.id(st).toString());
            if (f != null) out.merge(f, st.getCount(), Integer::sum);
        }
        return out;
    }

    /** Graded cards in your inventory: engine name -> {copies, best grade}. */
    public static Map<String, int[]> graded(ServerPlayer p) {
        Map<String, int[]> out = new HashMap<>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!CardInfo.isCard(st) || !Grading.isGraded(st)) continue;
            String f = PtcgCards.engineName(CardInfo.id(st).toString());
            if (f == null) continue;
            int[] g = out.computeIfAbsent(f, k -> new int[2]);
            g[0] += st.getCount();
            g[1] = Math.max(g[1], Grading.grade(st));
        }
        // 1.0: graded slabs filed in the General Binder (specials) or in a Personal Binder pocket
        List<ItemStack> slabs = new ArrayList<>();
        BinderData d = CollectionService.ownedBinder(p);
        if (d != null) for (BinderData.Special s : d.specials) if (s.count > 0) slabs.add(s.stack.copyWithCount(s.count));
        for (ItemStack pb : personalBinders(p))
            slabs.addAll(pb.getOrDefault(dev.tcgshop.item.TcgItems.PERSONAL_BINDER_DATA, dev.tcgshop.binder.PersonalBinderData.DEFAULT).extra().values());
        for (ItemStack st : slabs) {
            if (!CardInfo.isCard(st) || !Grading.isGraded(st)) continue;
            String f = PtcgCards.engineName(CardInfo.id(st).toString());
            if (f == null) continue;
            int[] g = out.computeIfAbsent(f, k -> new int[2]);
            g[0] += st.getCount();
            g[1] = Math.max(g[1], Grading.grade(st));
        }
        return out;
    }

    /** Personal Binders the player carries that are bound to them (their pockets hold real cards). */
    private static List<ItemStack> personalBinders(ServerPlayer p) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack st : dev.tcgshop.binder.PersonalBinders.carried(p, null)) {
            dev.tcgshop.collection.BinderTag tag = st.get(dev.tcgshop.item.TcgItems.BINDER_TAG);
            if (tag != null && tag.owner().equals(p.getUUID())) out.add(st);
        }
        return out;
    }

    /** Grade of the deck cards you have a graded copy of (the table shows them in their slab). */
    private static JsonObject gradedInDeck(@Nullable ServerPlayer p, List<String> deck) {
        JsonObject o = new JsonObject();
        if (p == null) return o;
        Map<String, int[]> g = graded(p);
        for (String f : deck) if (g.containsKey(f)) o.addProperty(f, g.get(f)[1]);
        return o;
    }

    /** Validates ownership (basic Energies are free). Returns null if valid, or the missing card. */
    @Nullable
    public static String ownership(List<String> deck, Map<String, Integer> pool) {
        Map<String, Integer> used = new HashMap<>();
        for (String f : deck) {
            if (PtcgCards.isBasicEnergy(f)) continue;
            if (used.merge(f, 1, Integer::sum) > pool.getOrDefault(f, 0)) return f;
        }
        return null;
    }

    private interface DeckCallback { void accept(@Nullable List<String> deck); }

    /** 1.8.0: the deck and the format it was checked in (the match's format). */
    private interface FormatDeckCallback { void accept(@Nullable List<String> deck, String format); }

    /**
     * Checks the deck before playing. If you have a saved one and it's invalid, tells you exactly why (and doesn't play);
     * if you have none saved, uses an automatic one built from your cards.
     */
    private static void deckFor(ServerPlayer p, DeckCallback cb) {
        deckFor(p, null, (deck, f) -> cb.accept(deck));
    }

    /**
     * 1.8.0: the deck a match uses and the rules it is checked with always agree. format null = League play (tables,
     * queue, phone, tournaments...): the deck of the selected format, checked in that format; an explicit format
     * (challenges, including "standard") = that format's saved deck, checked in that format. With no saved deck, an
     * automatic one built only from your cards that are legal in that format. A pre-1.8 deck that is not legal in strict
     * Standard is moved to Unlimited the first time (League play then goes on with it; see {@link #legacyMigrate}).
     */
    private static void deckFor(ServerPlayer p, @Nullable String format, FormatDeckCallback cb) {
        deckFor(p, format, false, cb);
    }

    /**
     * 2.1.0: pocketOk = this kind of match may use a selected Pocket format (friendly vs the AI / table PvP, no hook);
     * otherwise League play with Pocket selected falls back to the Standard deck. An explicit "pocket" always plays Pocket.
     */
    private static void deckFor(ServerPlayer p, @Nullable String format, boolean pocketOk, FormatDeckCallback cb) {
        deckFor(p, format, pocketOk, false, cb);
    }

    /** 2.1.0: quiet = do not repeat the "Pocket: Standard instead" notice (this player's deck was already checked once for this action). */
    private static void deckFor(ServerPlayer p, @Nullable String format, boolean pocketOk, boolean quiet, FormatDeckCallback cb) {
        Map<String, Integer> pool = pool(p);
        League lg = League.get(p.getServer());
        League.Entry e = lg.entry(p.getUUID(), p.getName().getString());
        String selected = format == null || format.isBlank() ? e.format : League.format(format);
        boolean toStandard = (format == null || format.isBlank()) && PocketRules.isPocket(selected) && !pocketOk; // 2.1.0
        String fmt = toStandard ? League.FORMATS[0] : selected;
        if (toStandard && !quiet)
            p.displayClientMessage(Component.translatable("tcgshop.ptcg.pocket.standard_instead").withStyle(ChatFormatting.GRAY), false);
        // snapshot on the server thread (the engine thread never reads the live lists)
        List<String> saved = new ArrayList<>(e.deckFor(fmt));
        List<String> zone = PocketRules.isPocket(fmt) ? PocketRules.cleanZone(e.pocketZone) : List.of(); // 2.1.0
        boolean legacy = e.legacyCheck && format == null && fmt.equals(League.FORMATS[0]);
        // 2.7.1: no deck saved for this format: a deck of another format that is also legal here comes before an automatic one
        List<List<String>> others = new ArrayList<>();
        if (saved.isEmpty()) for (League.SavedDeck sd : e.library(fmt)) // 2.8.0: first, another saved deck of this format
            if (!sd.cards.isEmpty() && !PocketRules.isPocket(fmt)) others.add(new ArrayList<>(sd.cards));
        if (saved.isEmpty() && !PocketRules.isPocket(fmt))
            for (String f : new String[]{e.format, "standard", "expanded", "unlimited", "glc"})
                if (!PocketRules.isPocket(f) && !e.deckFor(f).isEmpty()) others.add(new ArrayList<>(e.deckFor(f)));
        List<String> standardDeck = e.legacyCheck ? new ArrayList<>(e.deckFor(League.FORMATS[0])) : List.of();
        boolean checkLegacy = e.legacyCheck;
        MinecraftServer server = p.getServer();
        PtcgEngine.call(api -> {
            DeckPools.ensure(api);
            Boolean legacyIllegal = checkLegacy ? legacyIllegal(api, standardDeck) : null;
            if (legacy && Boolean.TRUE.equals(legacyIllegal) && !saved.isEmpty()) {
                // League play with a pre-1.8 deck that strict Standard rejects: it plays in Unlimited from now on
                String own = ownership(saved, pool);
                String v = own != null ? "NOT_OWNED:" + own : PtcgEngine.str(api, "validateDeck", GSON.toJson(saved), "unlimited");
                return new Object[]{v.isEmpty() ? saved : null, v, false, "unlimited", legacyIllegal};
            }
            if (!saved.isEmpty()) {
                String own = ownership(saved, pool);
                String v = own != null ? "NOT_OWNED:" + own : PtcgEngine.str(api, "validateDeck", deckJson(saved, fmt, zone), fmt);
                return new Object[]{v.isEmpty() ? saved : null, v, false, fmt, legacyIllegal};
            }
            for (List<String> d : others)
                if (ownership(d, pool) == null && PtcgEngine.str(api, "validateDeck", GSON.toJson(d), fmt).isEmpty())
                    return new Object[]{d, "", false, fmt, legacyIllegal};
            Map<String, Integer> legalPool = legalPool(api, pool, fmt);
            if (legalPool.isEmpty()) return new Object[]{null, "NO_CARDS", true, fmt, legacyIllegal};
            List<String> auto = GSON.fromJson(PocketRules.isPocket(fmt) // 2.1.0: a 20-card Pocket deck
                    ? PtcgEngine.str(api, "buildDeck", GSON.toJson(legalPool), p.getUUID().hashCode(), -1.0, null, PocketRules.FORMAT)
                    : PtcgEngine.str(api, "buildDeck", GSON.toJson(legalPool), p.getUUID().hashCode()),
                    new TypeToken<List<String>>() {}.getType());
            String v = PtcgEngine.str(api, "validateDeck", GSON.toJson(auto), fmt);
            return new Object[]{v.isEmpty() ? auto : null, v, true, fmt, legacyIllegal};
        }).whenComplete((r, ex) -> server.execute(() -> {
            if (ex != null || r == null) {
                p.displayClientMessage(Component.translatable("tcgshop.ptcg.no_deck").withStyle(ChatFormatting.RED), false);
                cb.accept(null, fmt);
                return;
            }
            if (r[4] != null) legacyMigrate(p, lg, e, (Boolean) r[4]);
            @SuppressWarnings("unchecked") List<String> deck = (List<String>) r[0];
            String why = (String) r[1], used = (String) r[3];
            if (deck == null) {
                p.displayClientMessage(Component.translatable("tcgshop.ptcg.deck_invalid", reason(why)).withStyle(ChatFormatting.RED), false);
                if (!used.equals(League.FORMATS[0]) || format != null) // 1.8.0: say which format the deck was checked in
                    p.displayClientMessage(Component.translatable("tcgshop.ptcg.deck_format", Component.translatable("tcgshop.ptcg.format." + used))
                            .withStyle(ChatFormatting.GRAY), false);
                p.displayClientMessage(Component.translatable("tcgshop.ptcg.deck_fix_hint").withStyle(ChatFormatting.GRAY), false);
                cb.accept(null, used);
                return;
            }
            if ((Boolean) r[2]) p.displayClientMessage(Component.translatable("tcgshop.ptcg.using_auto_deck").withStyle(ChatFormatting.GRAY), true);
            cb.accept(deck, used);
        }));
    }

    /**
     * 1.8.0 (engine thread): is this pre-1.8 standard deck one that strict Standard rejects but that is otherwise a legal
     * deck (so it plays in Unlimited)? false for an empty deck or one that is fine in Standard.
     */
    private static boolean legacyIllegal(PtcgEngine.Api api, List<String> deck) {
        if (deck.isEmpty()) return false;
        String json = GSON.toJson(deck);
        return !PtcgEngine.str(api, "validateDeck", json, League.FORMATS[0]).isEmpty() && PtcgEngine.str(api, "validateDeck", json, "unlimited").isEmpty();
    }

    /**
     * 1.8.0 (server thread): settles the pending pre-1.8 deck check. A deck strict Standard rejects keeps its copy in
     * Unlimited (filled again if that slot was emptied), Unlimited becomes the selected format while Standard was, and
     * the player is told; the deck builder shows a notice until a Standard deck is saved.
     */
    private static void legacyMigrate(ServerPlayer p, League lg, League.Entry e, boolean illegal) {
        if (!e.legacyCheck) return;
        e.legacyCheck = false;
        if (illegal) {
            if (e.deckFor("unlimited").isEmpty()) e.setDeck("unlimited", e.deckFor(League.FORMATS[0]));
            if (e.format.equals(League.FORMATS[0])) e.selectFormat("unlimited");
            e.legacyDeck = true;
            p.displayClientMessage(Component.translatable("tcgshop.league.legacy_moved").withStyle(ChatFormatting.GOLD), false);
        }
        lg.setDirty();
    }

    /** 1.8.0 (engine thread): only the cards of a pool that are legal in a format (auto-built decks of a format match). */
    private static Map<String, Integer> legalPool(PtcgEngine.Api api, Map<String, Integer> pool, String format) {
        if (pool.isEmpty() || format.equals("unlimited")) return pool;
        try {
            JsonObject legal = JsonParser.parseString(PtcgEngine.str(api, "cardFormatsJson", GSON.toJson(pool.keySet()))).getAsJsonObject();
            Map<String, Integer> out = new LinkedHashMap<>();
            for (var en : pool.entrySet()) {
                JsonElement fs = legal.get(en.getKey());
                if (fs == null || !fs.isJsonArray()) continue;
                for (JsonElement f : fs.getAsJsonArray()) if (format.equals(f.getAsString())) { out.put(en.getKey(), en.getValue()); break; }
            }
            return out;
        } catch (RuntimeException ex) {
            return pool; // an engine without cardFormatsJson: the validation below still decides
        }
    }

    /** 2.1.0: a Pocket deck for validateDeck: {"cards", "zone"} (the zone is checked too, ZONE_EMPTY when none). */
    private static String pocketDeckJson(List<String> deck, List<String> zone) {
        JsonObject o = new JsonObject();
        o.add("cards", GSON.toJsonTree(deck));
        o.add("zone", GSON.toJsonTree(zone));
        return o.toString();
    }

    /** 2.1.0: the validateDeck argument: in Pocket with a zone {"cards", "zone"}, else the plain card array. */
    private static String deckJson(List<String> deck, String format, List<String> zone) {
        return !PocketRules.isPocket(format) || zone.isEmpty() ? GSON.toJson(deck) : pocketDeckJson(deck, zone);
    }

    /** 2.1.0 (server thread): the player's saved Pocket Energy Zone (cleaned copy; empty = the engine suggests one). */
    private static List<String> pocketZone(ServerPlayer p) {
        return PocketRules.cleanZone(League.get(p.getServer()).entry(p.getUUID(), p.getName().getString()).pocketZone);
    }

    /** 2.1.0 (engine thread): suggestZone for a deck, as a list (empty if the engine has none). */
    private static List<String> suggestZone(PtcgEngine.Api api, List<String> deck) {
        try {
            return PocketRules.cleanZone(GSON.fromJson(PtcgEngine.str(api, "suggestZone", GSON.toJson(deck)), new TypeToken<List<String>>() {}.getType()));
        } catch (RuntimeException ex) {
            return List.of();
        }
    }

    /** Readable text of the reason a deck is invalid. */
    public static Component reason(String why) {
        if (why == null || why.isEmpty()) return Component.empty();
        String[] parts = why.split(":", 2);
        return Component.translatable("tcgshop.ptcg.deck_err." + parts[0], parts.length > 1 ? parts[1] : "");
    }

    // ------------------------------------------------------------------ actions

    public static void action(ServerPlayer p, String json) {
        Match m = BY_PLAYER.get(p.getUUID());
        if (m == null || !m.started || m.over) return;
        int seat = m.seat(p.getUUID());
        if (seat < 0) return;
        JsonObject o;
        try { o = JsonParser.parseString(json).getAsJsonObject(); } catch (Exception ex) { return; }
        m.timeouts[seat] = 0;
        if ("suggest".equals(o.has("k") ? o.get("k").getAsString() : "")) { suggest(m, seat); return; }
        run(m, seat, o, p);
    }

    private static void suggest(Match m, int seat) {
        m.pending++;
        MinecraftServer server = m.world.getServer();
        PtcgEngine.call(api -> PtcgEngine.str(api, "suggest", m.id, clientId(seat))).whenComplete((s, ex) -> server.execute(() -> {
            m.pending--;
            m.suggestion[seat] = ex != null || s == null || s.isEmpty() ? "none" : s;
            sendViews(m, false);
            m.suggestion[seat] = "";
        }));
    }

    private static void run(Match m, int seat, JsonObject o, @Nullable ServerPlayer p) {
        int cid = clientId(seat);
        String kind = o.has("k") ? o.get("k").getAsString() : "";
        m.pending++;
        MinecraftServer server = m.world.getServer();
        PtcgEngine.call(api -> switch (kind) {
            case "act" -> PtcgEngine.str(api, "act", m.id, cid, o.get("a").toString());
            case "resolve" -> PtcgEngine.str(api, "resolve", m.id, cid, o.get("id").getAsInt(), o.get("r").toString());
            case "auto" -> PtcgEngine.str(api, "auto", m.id, cid);
            default -> "UNKNOWN_ACTION";
        }).whenComplete((err, ex) -> server.execute(() -> {
            m.pending--;
            if (p != null && (ex != null || (err != null && !err.isEmpty()))) {
                JsonObject v = m.views[seat];
                if (v != null) v.addProperty("error", ex != null ? "ERROR" : err);
                sendViews(m, false);
                if (v != null) v.remove("error");
            }
            m.lastChange = m.world.getGameTime();
            refresh(m, false);
        }));
    }

    private static void concede(Match m, UUID u) {
        if (m.over || !m.started) { remove(m); return; }
        int seat = m.seat(u);
        if (seat < 0) return;
        JsonObject o = new JsonObject();
        o.addProperty("k", "act");
        JsonObject a = new JsonObject();
        a.addProperty("t", "concede");
        o.add("a", a);
        run(m, seat, o, null);
    }

    // ------------------------------------------------------------------ views

    private static void refresh(Match m, boolean open) {
        m.pending++;
        MinecraftServer server = m.world.getServer();
        PtcgEngine.call(api -> new String[]{PtcgEngine.str(api, "view", m.id, 1), PtcgEngine.str(api, "view", m.id, 2)})
                .whenComplete((v, ex) -> server.execute(() -> {
                    m.pending--;
                    if (ex != null || v == null || MATCHES.get(m.id) != m) return; // 2.7.1: closed meanwhile (the next game may be on screen)
                    for (int i = 0; i < 2; i++) {
                        try { m.views[i] = JsonParser.parseString(v[i]).getAsJsonObject(); } catch (Exception ignored) {}
                    }
                    checkOver(m);
                    updateTable(m);
                    sendViews(m, open);
                }));
    }

    /** The house's coin according to its level. */
    private static final String[] BOT_COINS = {"copper", "silver", "ultra", "master", "obsidian"};

    private static void sendViews(Match m, boolean open) {
        MinecraftServer server = m.world.getServer();
        for (int i = 0; i < 2; i++) {
            if (m.players[i] == null || m.views[i] == null) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(m.players[i]);
            if (p == null || !Net.INSTANCE.canSend(p, PtcgPayloads.View.ID)) continue;
            JsonObject v = m.views[i];
            v.addProperty("ranked", m.ranked());
            v.addProperty("mode", m.mode.name().toLowerCase());
            v.addProperty("level", m.level);
            v.addProperty("ai", m.ai());
            v.addProperty("idle", IDLE_SECONDS);
            v.addProperty("idleLeft", Math.max(0, IDLE_SECONDS - (int) ((m.world.getGameTime() - m.lastChange) / 20)));
            v.addProperty("ratingDelta", m.over && m.ranked() ? (winnerSeat(m) == i ? Math.abs(m.ratingDelta) : -Math.abs(m.ratingDelta)) : 0);
            if (m.mode == Mode.RANKED_AI && m.over) v.addProperty("ratingDelta", m.ratingDelta);
            v.addProperty("suggest", m.suggestion[i]);
            v.add("gMe", m.gradedCards[i]);
            v.addProperty("penalty", m.penalty[i]);
            v.add("gOpp", m.gradedCards[1 - i]);
            v.addProperty("reward", m.over && winnerSeat(m) == 0 && m.ai() ? (m.shownReward >= 0 ? m.shownReward : m.housePrize)
                    : m.over && !m.ai() && winnerSeat(m) == i ? m.houseBonus : 0); // 1.3: PvP house bonus
            v.addProperty("coinMe", dev.tcgshop.duel.Cosmetics.coinOf(p));
            v.addProperty("board", dev.tcgshop.duel.Cosmetics.boardOf(p));
            ServerPlayer op = m.players[1 - i] == null ? null : server.getPlayerList().getPlayer(m.players[1 - i]);
            v.addProperty("coinOpp", op != null ? dev.tcgshop.duel.Cosmetics.coinOf(op) // 2.2.1: the AI flips the collector coin of its deck's type
                    : !m.aiCoin.isEmpty() ? m.aiCoin : BOT_COINS[Math.floorMod(m.level, BOT_COINS.length)]);
            // 1.9.0: equipped sleeves/playmat for the duel screen (the AI side uses "classic")
            v.addProperty("sleeveMe", dev.tcgshop.duel.Cosmetics.equippedOf(p, dev.tcgshop.duel.Cosmetics.Kind.SLEEVE));
            v.addProperty("sleeveOpp", op != null ? dev.tcgshop.duel.Cosmetics.equippedOf(op, dev.tcgshop.duel.Cosmetics.Kind.SLEEVE) : "classic");
            v.addProperty("playmat", dev.tcgshop.duel.Cosmetics.equippedOf(p, dev.tcgshop.duel.Cosmetics.Kind.PLAYMAT));
            Net.INSTANCE.send(p, new PtcgPayloads.View(v.toString(), open));
        }
    }

    private static int winnerSeat(Match m) {
        JsonObject v = m.views[0];
        if (v == null) return -1;
        int w = v.get("winner").getAsInt();
        return w == 0 || w == 1 ? w : -1;
    }

    private static void checkOver(Match m) {
        if (m.over || m.views[0] == null) return;
        int phase = m.views[0].get("phase").getAsInt(), w = m.views[0].get("winner").getAsInt();
        if (phase != 7 && w == -1) return;
        m.over = true;
        m.endedAt = m.world.getGameTime();
        MinecraftServer server = m.world.getServer();
        League lg = League.get(server);
        int ws = w == 0 || w == 1 ? w : -1;
        boolean hooked = m.hook != null || m.pvpHook != null; // 1.3 (C5): for the match listeners
        if (ws >= 0) {
            int ls = 1 - ws;
            ServerPlayer wp = m.players[ws] == null ? null : server.getPlayerList().getPlayer(m.players[ws]);
            if (!m.ai()) {
                if (m.ranked()) {
                    m.ratingDelta = lg.record(m.players[ws], m.names[ws], m.players[ls], m.names[ls]);
                    if (wp != null) CardAdvancements.grant(wp, "duel_ranked_win");
                    penalize(server.getPlayerList().getPlayer(m.players[ls]), PVP_PENALTY, m, ls);
                    if (m.pvpHook == null) payHouseBonus(server, lg, m, ws, wp);
                }
            } else {
                boolean humanWon = ws == 0;
                ServerPlayer hp = server.getPlayerList().getPlayer(m.players[0]);
                if (m.mode == Mode.RANKED_AI) m.ratingDelta = lg.recordVsAi(m.players[0], m.names[0], m.level, humanWon);
                else if (humanWon) { lg.entry(m.players[0], m.names[0]).aiWins++; lg.setDirty(); }
                if (!humanWon && m.mode == Mode.RANKED_AI) penalize(hp, atLevel(LEVEL_PENALTY, m.level), m, 0);
                if (humanWon && hp != null) {
                    if (m.hook == null) payHousePrize(lg, m, hp); // a hooked NPC match (Wandering Duelist) pays its own stakes
                    CardAdvancements.grant(hp, "duel_house_win");
                    if (m.mode == Mode.RANKED_AI) CardAdvancements.grant(hp, "duel_ranked_win");
                }
            }
            for (UUID u : m.players) {
                ServerPlayer pl = u == null ? null : server.getPlayerList().getPlayer(u);
                if (pl == null) continue;
                int rating = lg.entry(u, pl.getName().getString()).rating;
                if (rating >= League.RANK_AT[3]) CardAdvancements.grant(pl, "duel_gold");
                if (rating >= League.RANK_AT[5]) CardAdvancements.grant(pl, "duel_master");
            }
            if (wp != null) {
                CardAdvancements.grant(wp, "duel_win");
                wp.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1f);
            }
            if (m.table != null)
                for (ServerPlayer o : m.world.getPlayers(o -> o.distanceToSqr(m.table.getCenter()) < 24 * 24))
                    o.displayClientMessage(Component.translatable("tcgshop.ptcg.result", m.names[ws], m.names[ls]).withStyle(ChatFormatting.GOLD), false);
        }
        for (int seat = 0; seat < 2; seat++) {
            UUID u = m.players[seat];
            ServerPlayer pl = u == null ? null : server.getPlayerList().getPlayer(u);
            if (pl == null) continue;
            CardAdvancements.grant(pl, "duel_play");
            lg.entry(u, pl.getName().getString()).finished(ws == seat, m.ranked());
            lg.setDirty();
            dev.tcgshop.duel.Cosmetics.check(pl);
        }
        if (m.hook != null) { // 1.0 beta 3: the Wandering Duelist settles its stakes
            NpcMatchHook h = m.hook;
            m.hook = null;
            fireHook(h, m.players[0], ws == 0 ? 1 : ws == 1 ? 0 : -1);
        }
        if (m.pvpHook != null) { // 1.2: tournament match between two players
            PvpMatchHook h = m.pvpHook;
            m.pvpHook = null;
            firePvp(h, ws >= 0 ? m.players[ws] : null, ws >= 0 ? 1 : -1);
        }
        fireListeners(m, ws, hooked); // 1.3 (C5): official leagues, sponsored PvP
    }

    /**
     * 1.3: the level's prize for beating the house (friendly or League vs the AI), for at most HOUSE_PRIZE_DAILY wins
     * per player and real day (0 = no limit; counted in the League save). Later wins pay nothing and say so.
     */
    private static void payHousePrize(League lg, Match m, ServerPlayer hp) {
        League.Entry e = lg.entry(m.players[0], m.names[0]);
        long day = realDay();
        if (e.prizeDay != day) { e.prizeDay = day; e.prizePaid = 0; lg.setDirty(); }
        if (HOUSE_PRIZE_DAILY > 0 && e.prizePaid >= HOUSE_PRIZE_DAILY) {
            hp.displayClientMessage(Component.translatable("tcgshop.duel.reward_limit", HOUSE_PRIZE_DAILY).withStyle(ChatFormatting.GRAY), false);
            return;
        }
        long reward = atLevel(LEVEL_REWARD, m.level);
        if (reward <= 0) return;
        e.prizePaid++;
        lg.setDirty();
        m.housePrize = reward;
        CobbleDollarsBridge.add(hp, reward);
        hp.displayClientMessage(Component.translatable("tcgshop.duel.reward", PriceService.format(reward)).withStyle(ChatFormatting.GOLD), false);
    }

    /**
     * 1.3 (C1): the house pays PVP_HOUSE_BONUS to the winner of a League match between two players. Anti-farming: at most
     * PVP_HOUSE_BONUS_DAILY paid wins per player and real day (UTC), at most PVP_HOUSE_BONUS_PER_OPPONENT of them against
     * the same opponent, and only when the match reached PVP_HOUSE_BONUS_MIN_TURNS turns and lasted
     * PVP_HOUSE_BONUS_MIN_MINUTES real minutes (so an instant concede pays nothing). Counted in the League save; needs
     * the winner online.
     */
    private static void payHouseBonus(MinecraftServer server, League lg, Match m, int ws, @Nullable ServerPlayer wp) {
        if (wp == null || PVP_HOUSE_BONUS <= 0 || PVP_HOUSE_BONUS_DAILY <= 0 || !CobbleDollarsBridge.isAvailable()) return;
        League.Entry e = lg.entry(m.players[ws], m.names[ws]);
        UUID opp = m.players[1 - ws];
        long day = realDay();
        if (e.bonusDay != day) { e.bonusDay = day; e.bonusWins = 0; e.bonusOpponents.clear(); lg.setDirty(); }
        if (e.bonusWins >= PVP_HOUSE_BONUS_DAILY) {
            wp.displayClientMessage(Component.translatable("tcgshop.duel.pvp_bonus.limit", PVP_HOUSE_BONUS_DAILY).withStyle(ChatFormatting.GRAY), false);
            return;
        }
        int vsOpp = 0;
        for (UUID o : e.bonusOpponents) if (o.equals(opp)) vsOpp++;
        if (vsOpp >= PVP_HOUSE_BONUS_PER_OPPONENT) {
            wp.displayClientMessage(Component.translatable("tcgshop.duel.pvp_bonus.same_opponent", PVP_HOUSE_BONUS_PER_OPPONENT).withStyle(ChatFormatting.GRAY), false);
            return;
        }
        int turns = m.views[0] != null && m.views[0].has("turn") ? m.views[0].get("turn").getAsInt() : 0;
        long minutes = m.startedMs > 0 ? (System.currentTimeMillis() - m.startedMs) / 60_000L : 0;
        if (turns < PVP_HOUSE_BONUS_MIN_TURNS || minutes < PVP_HOUSE_BONUS_MIN_MINUTES) {
            wp.displayClientMessage(Component.translatable("tcgshop.duel.pvp_bonus.short", PVP_HOUSE_BONUS_MIN_TURNS, PVP_HOUSE_BONUS_MIN_MINUTES)
                    .withStyle(ChatFormatting.GRAY), false);
            return;
        }
        e.bonusWins++;
        if (opp != null) e.bonusOpponents.add(opp);
        lg.setDirty();
        m.houseBonus = PVP_HOUSE_BONUS;
        CobbleDollarsBridge.add(wp, PVP_HOUSE_BONUS);
        wp.displayClientMessage(Component.translatable("tcgshop.duel.pvp_bonus", PriceService.format(PVP_HOUSE_BONUS),
                e.bonusWins, PVP_HOUSE_BONUS_DAILY).withStyle(ChatFormatting.GOLD), false);
    }

    /** Competitive loss: you lose a bit of money (never more than you have). */
    private static void penalize(@Nullable ServerPlayer pl, long amount, Match m, int seat) {
        if (pl == null || !CobbleDollarsBridge.isAvailable()) return;
        long take = Math.min(amount, Math.max(0, CobbleDollarsBridge.getBalance(pl)));
        if (take <= 0) return;
        CobbleDollarsBridge.add(pl, -take);
        m.penalty[seat] = take;
        pl.displayClientMessage(Component.translatable("tcgshop.ptcg.penalty", PriceService.format(take)).withStyle(ChatFormatting.RED), false);
    }

    /** Cards in play (Active + 3 Bench on each side) are shown on the table. */
    private static void updateTable(Match m) {
        if (m.table == null || !(m.world.getBlockEntity(m.table) instanceof DecorBlocks.DecorEntity be) || m.views[0] == null) return;
        be.board.clear();
        for (String side : new String[]{"me", "opp"}) {
            JsonObject pl = m.views[0].has(side) && m.views[0].get(side).isJsonObject() ? m.views[0].getAsJsonObject(side) : null;
            be.board.add(itemFor(pl == null ? null : pl.get("active")));
            JsonArray bench = pl == null ? new JsonArray() : pl.getAsJsonArray("bench");
            for (int i = 0; i < 3; i++) be.board.add(itemFor(i < bench.size() ? bench.get(i) : null));
        }
        be.setChanged();
        m.world.sendBlockUpdated(m.table, be.getBlockState(), be.getBlockState(), 3);
    }

    private static String itemFor(@Nullable JsonElement mon) {
        if (mon == null || !mon.isJsonObject()) return "";
        String id = PtcgCards.itemId(mon.getAsJsonObject().get("f").getAsString());
        return id == null ? "" : id;
    }

    private static void remove(Match m) {
        if (m.hook != null) { // removed without a result (start failed or aborted)
            NpcMatchHook h = m.hook;
            m.hook = null;
            fireHook(h, m.players[0], m.started ? -1 : -2);
        }
        if (m.pvpHook != null) {
            PvpMatchHook h = m.pvpHook;
            m.pvpHook = null;
            firePvp(h, null, m.started ? -1 : -2);
        }
        MATCHES.remove(m.id);
        for (UUID u : m.players) if (u != null) BY_PLAYER.remove(u, m);
        if (m.table != null && m.world.getBlockEntity(m.table) instanceof DecorBlocks.DecorEntity be) {
            be.board.clear();
            be.setChanged();
            m.world.sendBlockUpdated(m.table, be.getBlockState(), be.getBlockState(), 3);
        }
        PtcgEngine.call(api -> { api.run("dispose", m.id); return true; });
    }

    // ------------------------------------------------------------------ loop

    private static void tick(MinecraftServer server) {
        // phone league queue
        if (QUEUE.size() >= 2 && server.getTickCount() % 20 == 0) {
            ServerPlayer a = server.getPlayerList().getPlayer(QUEUE.get(0)), b = server.getPlayerList().getPlayer(QUEUE.get(1));
            QUEUE.remove(0);
            QUEUE.remove(0);
            if (a != null && b != null) {
                a.displayClientMessage(Component.translatable("tcgshop.ptcg.match_found", b.getDisplayName()).withStyle(ChatFormatting.GREEN), false);
                b.displayClientMessage(Component.translatable("tcgshop.ptcg.match_found", a.getDisplayName()).withStyle(ChatFormatting.GREEN), false);
                startPvp(a, b, null, Mode.QUEUE_PVP, null, true, true); // 2.1.0: both checked when they joined
            }
        }
        if (MATCHES.isEmpty()) {
            if (server.getTickCount() % 200 == 0) PtcgEngine.unloadIfIdle(); // 1.4.0 (O, B6): free an idle GraalJS engine
            return;
        }
        for (Match m : new ArrayList<>(MATCHES.values())) {
            long now = m.world.getGameTime();
            if (!m.started) continue;
            if (m.over) {
                if (now - m.endedAt > 300 && m.pending == 0) remove(m);
                continue;
            }
            if (m.table != null && !m.world.getBlockState(m.table).is(TcgBlocks.PLAY_TABLE)) {
                for (UUID u : m.players) if (u != null) concede(m, u);
                continue;
            }
            if (now % 20 == 0) {
                for (int i = 0; i < 2; i++) {
                    if (m.players[i] == null) continue;
                    ServerPlayer p = server.getPlayerList().getPlayer(m.players[i]);
                    boolean far = m.table != null && (p == null || p.serverLevel() != m.world || p.distanceToSqr(m.table.getCenter()) > 20 * 20);
                    if (p == null || far) {
                        concede(m, m.players[i]);
                        break;
                    }
                }
            }
            if (m.pending > 0) continue;
            if (m.ai() && m.botNext == 0) m.botNext = now + BOT_FIRST_DELAY; // lets the intro and the coin flip be seen
            if (m.ai() && now >= m.botNext) {
                m.pending++;
                m.botNext = now + 10;
                PtcgEngine.call(api -> PtcgEngine.bool(api, "botStep", m.id)).whenComplete((acted, ex) -> server.execute(() -> {
                    m.pending--;
                    if (ex != null) dev.tcgshop.TcgShop.LOGGER.warn("[duels] the AI's move failed in match {}", m.id, ex); // 2.7.1
                    if (Boolean.TRUE.equals(acted)) {
                        m.lastChange = m.world.getGameTime();
                        m.botNext = m.world.getGameTime() + BOT_STEP_DELAY;
                        refresh(m, false);
                    }
                }));
                continue;
            }
            if (now - m.lastChange > IDLE_SECONDS * 20L) {
                for (int i = 0; i < 2; i++) {
                    JsonObject v = m.views[i];
                    if (m.players[i] == null || v == null) continue;
                    boolean prompt = v.has("prompt") && v.get("prompt").isJsonObject();
                    boolean turn = v.get("myTurn").getAsBoolean() && !(v.has("waiting") && v.get("waiting").getAsBoolean());
                    if (!prompt && !turn) continue;
                    m.timeouts[i]++;
                    if (m.timeouts[i] >= 3) { concede(m, m.players[i]); break; }
                    JsonObject o = new JsonObject();
                    if (prompt) o.addProperty("k", "auto");
                    else {
                        o.addProperty("k", "act");
                        JsonObject a = new JsonObject();
                        a.addProperty("t", "pass");
                        o.add("a", a);
                    }
                    run(m, i, o, null);
                    break;
                }
                m.lastChange = now;
            } else if (now % 100 == 0) sendViews(m, false); // refreshes the idle timer
        }
    }

    // ------------------------------------------------------------------ challenges (Cobblemon wheel / /tcgduel)

    /** Challenges another player to a friendly real-TCG match (no league points). */
    public static void challenge(ServerPlayer from, @Nullable ServerPlayer to) {
        if (to == null || to == from) return;
        if (playing(from.getUUID())) { from.displayClientMessage(Component.translatable("tcgshop.ptcg.challenge.busy_self").withStyle(ChatFormatting.RED), true); return; }
        if (playing(to.getUUID())) { from.displayClientMessage(Component.translatable("tcgshop.ptcg.challenge.busy", to.getDisplayName()).withStyle(ChatFormatting.RED), true); return; }
        if (!engineReady(from)) return;
        deckFor(from, deck -> {
            if (deck == null) return;
            CHALLENGES.put(to.getUUID(), new Object[]{from.getUUID(), from.getServer().getTickCount() + 20 * 60});
            from.displayClientMessage(Component.translatable("tcgshop.ptcg.challenge.sent", to.getDisplayName()).withStyle(ChatFormatting.AQUA), false);
            Component accept = Component.translatable("tcgshop.ptcg.challenge.accept").withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                    .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/tcgduel accept"))
                    .withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, Component.translatable("tcgshop.ptcg.challenge.accept_hint"))));
            Component decline = Component.translatable("tcgshop.ptcg.challenge.decline").withStyle(s -> s.withColor(ChatFormatting.RED)
                    .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/tcgduel decline")));
            to.displayClientMessage(Component.translatable("tcgshop.ptcg.challenge.received", from.getDisplayName()).withStyle(ChatFormatting.GOLD), false);
            to.displayClientMessage(Component.literal("   ").append(accept).append(Component.literal("   ")).append(decline), false);
            to.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.8f, 1.4f);
        });
    }

    public static void answerChallenge(ServerPlayer to, boolean accept) {
        Object[] c = CHALLENGES.remove(to.getUUID());
        ServerPlayer from = c == null ? null : to.getServer().getPlayerList().getPlayer((UUID) c[0]);
        if (c == null || from == null || to.getServer().getTickCount() > (Integer) c[1]) {
            to.displayClientMessage(Component.translatable("tcgshop.ptcg.challenge.none").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (!accept) {
            from.displayClientMessage(Component.translatable("tcgshop.ptcg.challenge.declined", to.getDisplayName()).withStyle(ChatFormatting.GRAY), false);
            to.displayClientMessage(Component.translatable("tcgshop.ptcg.challenge.you_declined").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (!engineReady(to)) return;
        from.displayClientMessage(Component.translatable("tcgshop.ptcg.challenge.accepted", to.getDisplayName()).withStyle(ChatFormatting.GREEN), false);
        startPvp(from, to, null, Mode.CHALLENGE, null, true, false); // 2.1.0: the challenger was checked when sending
    }

    // ------------------------------------------------------------------ league (phone)

    public static void league(ServerPlayer p, String json) {
        JsonObject o;
        try { o = JsonParser.parseString(json).getAsJsonObject(); } catch (Exception ex) { return; }
        String a = o.has("a") ? o.get("a").getAsString() : "sync";
        // 1.8.0: anti-spam: unknown actions are a plain sync (coalesced in leagueSync); real actions at most one per LEAGUE_ACTION_MS
        boolean known = LEAGUE_ACTIONS.contains(a) || a.startsWith("format:") || a.startsWith("deck:") || a.equals("play") || a.equals("cosmetic") || a.equals("challenge");
        if (!known) a = "sync";
        if (!a.equals("sync")) {
            long now = System.currentTimeMillis();
            Long last = LAST_ACTION.get(p.getUUID());
            if (last != null && now - last < LEAGUE_ACTION_MS) return;
            LAST_ACTION.put(p.getUUID(), now);
        }
        PtcgCards.loadBrief(); // the engine loads the first time someone opens the League or a table
        switch (a) {
            case "play" -> {
                Match mine = BY_PLAYER.get(p.getUUID());
                if (mine != null && mine.over && mine.pending == 0) { remove(mine); mine = null; } // rematch
                if (mine != null) { sendViews(mine, true); return; }
                if (!engineReady(p)) return;
                String mode = o.has("mode") ? o.get("mode").getAsString() : "casual";
                int level = Math.max(0, Math.min(PHONE_LEVELS - 1, o.has("level") ? o.get("level").getAsInt() : 1)); // 1.8.0: no Challenger from the phone
                switch (mode) {
                    case "ranked_ai" -> {
                        int r = League.get(p.getServer()).entry(p.getUUID(), p.getName().getString()).rating;
                        if (!League.aiLevelAllowed(r, level)) {
                            p.displayClientMessage(Component.translatable("tcgshop.league.level_locked",
                                    Component.translatable("tcgshop.ptcg.ui.level." + Math.max(0, Math.min(3, level))),
                                    Component.translatable("tcgshop.league.rank." + League.rank(r))).withStyle(ChatFormatting.RED), false);
                            return;
                        }
                        startAi(p, null, Mode.RANKED_AI, level);
                    }
                    case "queue" -> deckFor(p, deck -> {
                        if (deck == null) return;
                        if (!QUEUE.contains(p.getUUID())) QUEUE.add(p.getUUID());
                        p.displayClientMessage(Component.translatable("tcgshop.ptcg.queue_joined", QUEUE.size()).withStyle(ChatFormatting.AQUA), true);
                        leagueSync(p, "QUEUED", null);
                    });
                    case "cancel_queue" -> {
                        QUEUE.remove(p.getUUID());
                        leagueSync(p, "UNQUEUED", null);
                    }
                    default -> startAi(p, null, Mode.CASUAL_AI, level);
                }
                return;
            }
            case "cosmetic" -> {
                String kind = o.has("kind") ? o.get("kind").getAsString() : "", id = o.has("id") ? o.get("id").getAsString() : "";
                if (dev.tcgshop.duel.Cosmetics.equip(p, kind, id))
                    p.playNotifySound(SoundEvents.ARMOR_EQUIP_GOLD.value(), SoundSource.PLAYERS, 0.8f, 1.2f);
                leagueSync(p, "sync", null);
            }
            case "challenge" -> {
                try {
                    challenge(p, p.getServer().getPlayerList().getPlayer(UUID.fromString(o.get("target").getAsString())));
                } catch (Exception ignored) {}
            }
            default -> {
                if (a.startsWith("deck:")) { // 2.8.0: saved decks: deck:new | deck:copy | deck:use:id | deck:delete:id | deck:rename:id:name
                    League lg = League.get(p.getServer());
                    League.Entry e = lg.entry(p.getUUID(), p.getName().getString());
                    String[] d = a.split(":", 4);
                    int id = 0;
                    if (d.length > 2) try { id = Integer.parseInt(d[2]); } catch (NumberFormatException ex) { return; }
                    boolean done = switch (d[1]) {
                        case "new" -> e.addDeck(e.format, false);
                        case "copy" -> e.addDeck(e.format, true);
                        case "use" -> e.useDeck(e.format, id);
                        case "delete" -> e.removeDeck(e.format, id);
                        case "rename" -> d.length > 3 && e.renameDeck(e.format, id, d[3]);
                        default -> false;
                    };
                    if (done) lg.setDirty();
                    leagueSync(p, "sync", null);
                } else if (a.startsWith("format:")) { // 1.8.0: deck builder format chips
                    League lg = League.get(p.getServer());
                    if (lg.entry(p.getUUID(), p.getName().getString()).selectFormat(a.substring(7))) lg.setDirty();
                    leagueSync(p, "sync", null);
                } else leagueSync(p, a, o.has("deck") ? o.getAsJsonArray("deck") : null,
                        o.has("zone") && o.get("zone").isJsonArray() ? o.getAsJsonArray("zone") : null); // 2.1.0: Pocket Energy Zone
            }
        }
    }

    /** 1.8.0: League syncs in flight per player, and players whose plain "sync" arrived meanwhile (sent once it ends). */
    private static final Map<UUID, Long> SYNC_BUSY = new HashMap<>(); // player -> since (ms); older than 30 s = stale (a lost job)
    private static final java.util.Set<UUID> SYNC_AGAIN = new java.util.HashSet<>();
    /** 1.8.0: last League action (anything but a plain sync) per player, ms: actions closer than LEAGUE_ACTION_MS are ignored. */
    private static final Map<UUID, Long> LAST_ACTION = new HashMap<>();
    private static final long LEAGUE_ACTION_MS = 200;
    private static final java.util.Set<String> LEAGUE_ACTIONS = java.util.Set.of("sync", "save", "draft", "check", "auto", "clear");

    private static void leagueSync(ServerPlayer p, String a, @Nullable JsonArray deckArr) {
        leagueSync(p, a, deckArr, null);
    }

    /** 2.1.0: zoneArr = the Pocket Energy Zone sent with Save / Check (null = the saved one). */
    private static void leagueSync(ServerPlayer p, String a, @Nullable JsonArray deckArr, @Nullable JsonArray zoneArr) {
        // 1.8.0: plain syncs are coalesced (one engine job per player at a time) so packet spam cannot flood the engine thread
        if (a.equals("sync")) {
            long now = System.currentTimeMillis();
            Long since = SYNC_BUSY.get(p.getUUID());
            if (since != null && now - since < 30_000) { SYNC_AGAIN.add(p.getUUID()); return; }
            SYNC_BUSY.put(p.getUUID(), now);
        }
        League lg = League.get(p.getServer());
        League.Entry e = lg.entry(p.getUUID(), p.getName().getString());
        Map<String, Integer> pool = pool(p);
        Map<String, int[]> gradedPool = graded(p);
        MinecraftServer server = p.getServer();
        List<String> wanted = new ArrayList<>();
        if (deckArr != null) for (JsonElement el : deckArr) wanted.add(el.getAsString());
        String fmt = e.format; // 1.8.0: Check / Save follow the selected format
        int deckId = e.deckId(fmt); // 2.8.0: the saved deck this action is for
        boolean pocket = PocketRules.isPocket(fmt); // 2.1.0
        List<String> savedZone = PocketRules.cleanZone(e.pocketZone), sentZone = new ArrayList<>();
        if (zoneArr != null) for (JsonElement el : zoneArr) if (el.isJsonPrimitive()) sentZone.add(el.getAsString());
        List<String> wantedZone = zoneArr != null ? PocketRules.cleanZone(sentZone) : savedZone;
        // 1.8.0: snapshots taken on the server thread; the engine thread never touches the live lists
        List<String> current = new ArrayList<>(e.deck);
        boolean checkLegacy = e.legacyCheck;
        List<String> standardDeck = checkLegacy ? new ArrayList<>(e.deckFor(League.FORMATS[0])) : List.of();
        PtcgEngine.call(api -> {
            DeckPools.ensure(api);
            String msg = "";
            List<String> deck = current;
            List<String> zone = savedZone; // 2.1.0: the Pocket zone answered / saved
            if (a.equals("save") || a.equals("check")) {
                // 2.1.0: a Pocket deck saved with no zone picked gets the engine's suggestion
                List<String> z = pocket && wantedZone.isEmpty() && !wanted.isEmpty() ? suggestZone(api, wanted) : wantedZone;
                String own = ownership(wanted, pool);
                String v = own != null ? "NOT_OWNED:" + own : PtcgEngine.str(api, "validateDeck", pocket ? pocketDeckJson(wanted, z) : GSON.toJson(wanted), fmt);
                if (a.equals("check")) return new Object[]{wanted, "CHECK", v, DeckPools.formatsOf(api, deck), DeckPools.formatsOf(api, wanted),
                        checkLegacy ? legacyIllegal(api, standardDeck) : null, z};
                if (!v.isEmpty()) msg = v;
                else { deck = wanted; zone = z; msg = "SAVED"; }
            } else if (a.equals("draft")) { // 2.8.0: an unfinished deck, kept as it is (playing with it says what is wrong)
                deck = new ArrayList<>();
                for (String f : wanted) if (deck.size() < 60 && (PtcgCards.brief(f) != null || PtcgCards.isBasicEnergy(f))) deck.add(f);
                zone = wantedZone;
                msg = "DRAFT";
            } else if (a.equals("auto") && !pool.isEmpty()) {
                // with cards already placed in the deck, auto-build fills the rest around them (evolution lines, type, Trainers)
                Map<String, Integer> legal = legalPool(api, pool, fmt); // 1.8.0: only cards legal in the selected format
                List<String> seeds = new ArrayList<>();
                Map<String, Integer> left = new HashMap<>(legal);
                for (String f : wanted) {
                    if (PtcgCards.isBasicEnergy(f)) continue;
                    if (left.getOrDefault(f, 0) > 0) { seeds.add(f); left.merge(f, -1, Integer::sum); }
                }
                deck = legal.isEmpty() ? new ArrayList<>() : GSON.fromJson(pocket // 2.1.0: 20 Pocket cards
                        ? PtcgEngine.str(api, "buildDeck", GSON.toJson(legal), (int) System.nanoTime(), -1.0, GSON.toJson(seeds), PocketRules.FORMAT)
                        : PtcgEngine.str(api, "buildDeck", GSON.toJson(legal), (int) System.nanoTime(), -1.0,
                        GSON.toJson(seeds)), new TypeToken<List<String>>() {}.getType());
                if (pocket && !deck.isEmpty()) zone = suggestZone(api, deck); // 2.1.0: the zone the built deck needs
                msg = seeds.isEmpty() ? "AUTO" : "AUTO_SEED";
            } else if (a.equals("clear")) {
                deck = new ArrayList<>();
                msg = "CLEARED";
            } else if (!a.equals("sync")) msg = a;
            String valid = deck.isEmpty() ? "EMPTY" : ownership(deck, pool) != null ? "NOT_OWNED:" + ownership(deck, pool)
                    : PtcgEngine.str(api, "validateDeck", deckJson(deck, fmt, zone), fmt); // 2.1.0: no zone yet = cards only
            return new Object[]{deck, msg, valid, DeckPools.formatsOf(api, deck), null, checkLegacy ? legacyIllegal(api, standardDeck) : null, zone};
        }).whenComplete((r, ex) -> server.execute(() -> {
            boolean again = a.equals("sync") && SYNC_BUSY.remove(p.getUUID()) != null && SYNC_AGAIN.remove(p.getUUID()); // 1.8.0
            if (ex != null || r == null) {
                SYNC_AGAIN.remove(p.getUUID());
                p.displayClientMessage(Component.translatable(PtcgEngine.failed() ? "tcgshop.ptcg.engine_failed" : "tcgshop.ptcg.loading").withStyle(ChatFormatting.GRAY), true);
                return;
            }
            @SuppressWarnings("unchecked") List<String> deck = (List<String>) r[0];
            String msg = (String) r[1], valid = (String) r[2];
            boolean check = msg.equals("CHECK");
            if (msg.equals("SAVED") || msg.equals("DRAFT") || msg.startsWith("AUTO") || msg.equals("CLEARED")) {
                // 1.8.0: written by the format it was built / checked for, even if another format was selected meanwhile
                // 2.8.0: and in the saved deck it was sent for, even if another one is in use by now
                @SuppressWarnings("unchecked") List<String> z = (List<String>) r[6]; // 2.1.0: the Pocket deck's Energy Zone
                e.writeDeck(fmt, deckId, deck, pocket ? z : List.of());
                if (msg.equals("SAVED") && fmt.equals(League.FORMATS[0])) e.legacyDeck = false; // a Standard deck now: no more notice
                lg.setDirty();
            }
            if (r[5] != null) legacyMigrate(p, lg, e, (Boolean) r[5]);
            boolean moved = !fmt.equals(e.format) || e.deckId(fmt) != deckId; // 2.8.0: + another saved deck in use
            if (moved || again) { // 1.8.0: the selected format changed meanwhile: answer with a fresh sync of it
                leagueSync(p, "sync", null);
                if (moved) return;
            }
            JsonObject out = new JsonObject();
            out.addProperty("rating", e.rating);
            out.addProperty("wins", e.wins);
            out.addProperty("losses", e.losses);
            out.addProperty("aiWins", e.aiWins);
            out.addProperty("msg", msg);
            out.addProperty("valid", valid);
            out.addProperty("check", check);
            out.addProperty("queued", QUEUE.contains(p.getUUID()));
            out.addProperty("queueSize", QUEUE.size());
            out.addProperty("inMatch", playing(p.getUUID()));
            out.add("deck", GSON.toJsonTree(check ? e.deck : deck));
            if (check) out.add("checked", GSON.toJsonTree(deck));
            JsonArray saved = new JsonArray(); // 2.8.0: the saved decks of this format
            for (League.SavedDeck sd : e.library(e.format)) {
                JsonObject s = new JsonObject();
                s.addProperty("id", sd.id);
                s.addProperty("name", sd.name);
                s.addProperty("n", sd.cards.size());
                saved.add(s);
            }
            out.add("decks", saved);
            out.addProperty("deckId", deckId);
            out.addProperty("format", e.format); // 1.8.0: format chips + legality badges
            out.add("pocketZone", GSON.toJsonTree(check && pocket ? r[6] : PocketRules.cleanZone(e.pocketZone))); // 2.1.0
            out.addProperty("legacy", e.legacyDeck); // 1.8.0: the pre-1.8 deck was moved to Unlimited (deck builder notice)
            out.addProperty("challengePoints", e.challengePoints); // 1.8.0: challenge League points (apart from the rating)
            out.add("legal", GSON.toJsonTree(r[3]));
            if (check && r[4] != null) out.add("checkedLegal", GSON.toJsonTree(r[4]));
            JsonArray levels = new JsonArray();
            for (int i = 0; i < PHONE_LEVELS; i++) { // 1.8.0: the Challenger tier is not offered on the phone
                JsonObject l = new JsonObject();
                l.addProperty("key", LEVELS[i]);
                l.addProperty("rating", LEVEL_RATING[i]);
                l.addProperty("reward", atLevel(LEVEL_REWARD, i));
                l.addProperty("gain", League.AI_WIN[i]);
                l.addProperty("loss", League.AI_LOSS[i]);
                l.addProperty("allowed", League.aiLevelAllowed(e.rating, i));
                levels.add(l);
            }
            out.add("levels", levels);
            JsonArray poolArr = new JsonArray();
            for (var en : pool.entrySet()) {
                JsonObject b = PtcgCards.brief(en.getKey());
                JsonObject c = b == null ? new JsonObject() : b.deepCopy();
                c.addProperty("f", en.getKey());
                c.addProperty("count", Math.min(4, en.getValue()));
                int[] gp = gradedPool.get(en.getKey());
                if (gp != null) { c.addProperty("graded", gp[0]); c.addProperty("grade", gp[1]); }
                String item = PtcgCards.itemId(en.getKey());
                if (item != null) c.addProperty("item", item);
                poolArr.add(c);
            }
            out.add("pool", poolArr);
            JsonArray en = new JsonArray();
            for (JsonObject x : PtcgCards.ENERGIES) en.add(x);
            out.add("energies", en);
            JsonArray top = new JsonArray();
            for (var t : lg.top(10)) {
                JsonObject r1 = new JsonObject();
                r1.addProperty("name", t.getValue().name);
                r1.addProperty("rating", t.getValue().rating);
                r1.addProperty("wins", t.getValue().wins);
                r1.addProperty("losses", t.getValue().losses);
                top.add(r1);
            }
            out.add("top", top);
            dev.tcgshop.duel.Cosmetics.check(p);
            out.add("cos", dev.tcgshop.duel.Cosmetics.json(p));
            if (Net.INSTANCE.canSend(p, PtcgPayloads.League.ID)) Net.INSTANCE.send(p, new PtcgPayloads.League(out.toString()));
        }));
    }

    /**
     * 1.8.0 selftest "duel_levels": the five AI levels and every per-level table line up, configs with four entries
     * still resolve level 4, the public startAi overload exists with the contract's signature, the Wandering Duelist's
     * level roll stays in 1..3, and the engine (when loaded) builds a level-4 bot from a pool deck. Returns a summary
     * line; problems are listed in it.
     */
    public static String selfTestLevels() {
        List<String> bad = new ArrayList<>();
        if (LEVELS.length != 5 || !"challenger".equals(LEVELS[4])) bad.add("LEVELS");
        if (LEVEL_CHAOS.length != LEVELS.length) bad.add("LEVEL_CHAOS");
        if (LEVEL_RATING.length != LEVELS.length) bad.add("LEVEL_RATING");
        if (LEVEL_TIER.length != LEVELS.length) bad.add("LEVEL_TIER");
        if (BOT_COINS.length < LEVELS.length) bad.add("BOT_COINS");
        if (League.AI_WIN.length != LEVELS.length) bad.add("League.AI_WIN=" + League.AI_WIN.length);
        if (League.AI_LOSS.length != LEVELS.length) bad.add("League.AI_LOSS=" + League.AI_LOSS.length);
        if (League.AI_BLOCKED_FROM.length != LEVELS.length) bad.add("League.AI_BLOCKED_FROM=" + League.AI_BLOCKED_FROM.length);
        if (atLevel(new long[]{1, 2, 3, 4}, 4) != 4 || atLevel(LEVEL_REWARD, 4) <= 0 || atLevel(LEVEL_PENALTY, 9) <= 0) bad.add("atLevel");
        if (PHONE_LEVELS != 4) bad.add("PHONE_LEVELS");
        try {
            PtcgDuels.class.getMethod("startAi", ServerPlayer.class, BlockPos.class, Mode.class, int.class, String.class, String.class, String.class, PvpMatchHook.class);
        } catch (NoSuchMethodException ex) {
            bad.add("startAi overload");
        }
        java.util.Random r = new java.util.Random(42);
        for (int i = 0; i < 200; i++) {
            int lv = dev.tcgshop.entity.WanderingDuelistEntity.rollLevel(r, r.nextInt(6000), dev.tcgshop.lategame.difficulty.Difficulty.values()[i % 3]);
            if (lv < 1 || lv > 3) { bad.add("duelist level " + lv); break; }
        }
        List<String> types = deckTypes(List.of("Fire Energy SVE", "Darkness Energy SVE"));
        if (PtcgCards.briefReady() && !types.equals(List.of("fire", "darkness"))) bad.add("deckTypes " + types);
        String engine = "engine not loaded";
        if (PtcgEngine.ready()) {
            try {
                engine = PtcgEngine.call(api -> {
                    String pick = "";
                    try { DeckPools.ensure(api); pick = PtcgEngine.str(api, "pickDeck", "standard", LEVEL_TIER[4], 7); } catch (RuntimeException ignored) { /* no pool API */ }
                    List<String> deck = pick.isEmpty() ? GSON.fromJson(PtcgEngine.str(api, "buildDeck", "", 7), new TypeToken<List<String>>() {}.getType())
                            : GSON.fromJson(JsonParser.parseString(pick).getAsJsonObject().get("deck"), new TypeToken<List<String>>() {}.getType());
                    JsonObject p1 = new JsonObject(), p2 = new JsonObject(), bot = new JsonObject();
                    bot.addProperty("level", 4);
                    bot.addProperty("script", "generic");
                    bot.addProperty("seed", 7);
                    p1.addProperty("id", 1); p1.addProperty("name", "a"); p1.add("deck", GSON.toJsonTree(deck)); p1.add("bot", bot);
                    p2.addProperty("id", 2); p2.addProperty("name", "b"); p2.add("deck", GSON.toJsonTree(deck)); p2.addProperty("bot", true);
                    String err = PtcgEngine.str(api, "create", "selftest_levels", p1.toString(), p2.toString());
                    int steps = 0;
                    for (int k = 0; k < 6; k++) if (PtcgEngine.bool(api, "botStep", "selftest_levels")) steps++;
                    PtcgEngine.str(api, "dispose", "selftest_levels");
                    return (err == null || err.isEmpty() ? "level-4 match ok" : "create failed " + err) + " (" + (pick.isEmpty() ? "house deck" : "pool deck") + ", " + steps + " bot steps)";
                }).get(60, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Exception ex) {
                engine = "engine error " + ex;
            }
            if (!engine.startsWith("level-4 match ok")) bad.add(engine);
        }
        return (bad.isEmpty() ? "OK" : "FAIL " + bad) + " · levels " + String.join("/", LEVELS) + " · " + engine;
    }
}
