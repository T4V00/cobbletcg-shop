package dev.tcgshop.ptcg.challenge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.duel.Cosmetics;
import dev.tcgshop.duel.League;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.entity.ChallengerEntity;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.ptcg.PtcgCards;
import dev.tcgshop.ptcg.PtcgDuels;
import dev.tcgshop.ptcg.PtcgEngine;
import dev.tcgshop.shop.sealed.SealedKind;
import dev.tcgshop.shop.sealed.SealedProducts;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 1.8.0 (Phase 4): themed PvE challenges and the weekly Challenger.
 * <ul>
 *   <li>A run starts from the League "Challenges" tab (themed challenges) or by accepting the Challenger NPC
 *   ({@link ChallengerEntity}). The entry fee is charged then; it comes back only if the very first game never starts.</li>
 *   <li>Each game is a phone match against the AI ({@code PtcgDuels.startAi} with the challenge's format, level and a
 *   forced pool deck). Stages are best-of-N; losing a stage ends the run. Draws and aborted games are replayed.</li>
 *   <li>The next game starts by itself a few seconds after the last one (or with "Continue" / /tcgchallenge next).</li>
 *   <li>Clearing a challenge pays money, League points, cosmetics ({@link Cosmetics#grant}), an advancement and
 *   (Challenger) a sealed deck; later clears pay {@code repeat_money} once a week.</li>
 *   <li>"type:"/"mono_type:" rules: a win only counts if the player's deck had that energy type
 *   (MatchEnd.playerTypes, read by the match listener right after the hook).</li>
 * </ul>
 */
public final class Challenges {
    public static final String CHALLENGER = "challenger";
    public static final String SENDER = "tcgshop.msg.sender.challenges";
    /** NPC lines (tcgshop.challenger.line.<cat>.<n>): counts must match the lang files. */
    public static final Map<String, Integer> LINES = Map.of("arrive", 3, "greet", 3, "offer", 3, "accept", 3, "decline", 2,
            "won", 3, "lost", 3, "beaten", 2, "leave", 2);
    /** Ticks between two games of a run; then retried every RETRY ticks while the last match clears or the engine loads. */
    private static final int NEXT_GAME_DELAY = 160, RETRY = 40, MAX_TRIES = 45;

    private record Pending(int token, int at, String type, boolean mono) {}

    /** Wins waiting for the match listener's energy-type check (cleared within the same server tick normally). */
    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static final Map<UUID, Integer> TRIES = new HashMap<>();
    /** 1.8.0: last challenge action per player (ms) and the minimum gap between two. */
    private static final Map<UUID, Long> LAST_ACT = new HashMap<>();
    private static final long ACT_MS = 250;

    private Challenges() {}

    public static void register() {
        Platform.INSTANCE.serverReloadListener(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "challenges"), new ChallengeRegistry());
        Net.INSTANCE.c2s(ChallengePayloads.Act.ID, ChallengePayloads.Act.CODEC);
        Net.INSTANCE.receive(ChallengePayloads.Act.ID, (p, player) -> player.server.execute(() -> act(player, p.action(), p.id())));
        PtcgDuels.addListener(Challenges::onMatchEnd);
        ServerEvents.TICK_END.register(Challenges::tick);
        ServerEvents.STOPPED.register(s -> { PENDING.clear(); TRIES.clear(); LAST_ACT.clear(); });
        PlayerEvents.JOIN.register(Challenges::onJoin);
        PlayerEvents.LEAVE.register(pl -> LAST_ACT.remove(pl.getUUID())); // 1.8.0
        ServerEvents.COMMANDS.register((d, access, env) -> {
            d.register(Commands.literal("tcgchallenge")
                    .then(Commands.literal("next").executes(ctx -> { act(ctx.getSource().getPlayerOrException(), "continue", ""); return 1; }))
                    .then(Commands.literal("abandon").executes(ctx -> { act(ctx.getSource().getPlayerOrException(), "abandon", ""); return 1; }))
                    .then(Commands.literal("start").then(Commands.argument("id", StringArgumentType.word()).executes(ctx -> {
                        act(ctx.getSource().getPlayerOrException(), "start", StringArgumentType.getString(ctx, "id"));
                        return 1;
                    }))));
            d.register(Commands.literal("tcgchallenger")
                    .then(Commands.literal("accept").executes(ctx -> { answerChallenger(ctx.getSource().getPlayerOrException(), true); return 1; }))
                    .then(Commands.literal("decline").executes(ctx -> { answerChallenger(ctx.getSource().getPlayerOrException(), false); return 1; }))
                    .then(Commands.literal("spawn").requires(src -> src.hasPermission(2)).executes(ctx -> {
                        ServerPlayer p = ctx.getSource().getPlayerOrException();
                        ChallengerEntity e = ChallengerSpawns.trySpawn(p.serverLevel(), p, true);
                        if (e == null) ctx.getSource().sendFailure(Component.translatable("tcgshop.challenger.cmd.failed"));
                        else ctx.getSource().sendSuccess(() -> Component.translatable("tcgshop.challenger.cmd.spawned", e.getName()), false);
                        return e == null ? 0 : 1;
                    })));
        });
        ChallengerSpawns.register();
    }

    /** UTC week number (Monday to Sunday): the Challenger rotation and event weeks. */
    public static long week() {
        return Math.floorDiv(PtcgDuels.realDay() + 3, 7);
    }

    public static Component line(RandomSource r, String cat) {
        return Component.translatable("tcgshop.challenger.line." + cat + "." + r.nextInt(LINES.getOrDefault(cat, 1)));
    }

    @Nullable
    static ChallengeDef defFor(ChallengeState.Run r) {
        if (!CHALLENGER.equals(r.def)) return ChallengeRegistry.get(r.def);
        ChallengerLadder lad = ChallengeRegistry.ladder();
        ChallengerLadder.Entry e = lad.byId(r.challenger);
        return e == null ? null : lad.def(e);
    }

    /** Display name of a challenge (a translation key, or the Challenger's name). */
    static Component title(ChallengeDef d, @Nullable ChallengeState.Run r) {
        if (CHALLENGER.equals(d.id())) return Component.translatable("tcgshop.challenge.challenger.name", d.stages().get(0).name());
        return Component.translatable(d.nameKey());
    }

    static String opponentName(ChallengeDef.Stage st) {
        return st.literal() ? st.name() : Component.translatable(st.name()).getString();
    }

    // ------------------------------------------------------------------ actions

    /** From the League tab (payload) or /tcgchallenge: "start" <id>, "continue", "abandon". Always re-checked here. */
    public static void act(ServerPlayer p, String action, String id) {
        MinecraftServer server = p.getServer();
        if (server == null) return;
        // 1.8.0: anti-spam: one action per ACT_MS per player; unknown actions are ignored without a League sync
        if (!action.equals("start") && !action.equals("continue") && !action.equals("abandon")) return;
        long nowMs = System.currentTimeMillis();
        Long last = LAST_ACT.get(p.getUUID());
        if (last != null && nowMs - last < ACT_MS) return;
        LAST_ACT.put(p.getUUID(), nowMs);
        ChallengeState st = ChallengeState.get(server);
        ChallengeState.Player ps = st.of(p.getUUID());
        switch (action) {
            case "start" -> {
                if (CHALLENGER.equals(id)) { msg(p, "tcgshop.challenge.find_challenger", ChatFormatting.GRAY); break; }
                ChallengeDef d = ChallengeRegistry.get(id);
                if (d == null) { msg(p, "tcgshop.challenge.unknown", ChatFormatting.RED); break; }
                begin(p, d, null);
            }
            case "continue" -> {
                if (ps.run == null) { msg(p, "tcgshop.challenge.no_run", ChatFormatting.GRAY); break; }
                if (ps.run.playing) { msg(p, "tcgshop.challenge.playing", ChatFormatting.GRAY); break; }
                TRIES.remove(p.getUUID());
                startGame(p);
            }
            case "abandon" -> {
                if (ps.run == null) break;
                if (ps.run.playing) { msg(p, "tcgshop.challenge.playing", ChatFormatting.RED); break; }
                ChallengeState.Run r = ps.run;
                ps.run = null;
                st.setDirty();
                if (r.untouched()) { // 1.8.0: no game was ever played: the fee comes back and a Challenger streak is kept
                    refund(server, p.getUUID(), ps, r.fee);
                } else if (CHALLENGER.equals(r.def)) ps.streak = 0; // walking out of a Challenger run ends the streak
                msg(p, "tcgshop.challenge.abandoned", ChatFormatting.GRAY);
            }
            default -> {}
        }
        sync(p);
    }

    /** 1.8.0: pays an entry fee back now, or on the next join when the player is offline ("refund|amount" in owed). */
    private static void refund(MinecraftServer server, UUID who, ChallengeState.Player ps, long fee) {
        if (fee <= 0) return;
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        if (p != null && CobbleDollarsBridge.add(p, fee)) msg(p, "tcgshop.challenge.refunded", ChatFormatting.GRAY);
        else {
            ps.owed.add("refund|" + fee + "|" + System.nanoTime()); // unique, so two refunds are never merged by the Set
            ChallengeState.get(server).setDirty();
        }
    }

    /** Why that challenge cannot start now (a translation key), or null. */
    @Nullable
    static String blocked(ServerPlayer p, ChallengeDef d, ChallengeState.Player ps) {
        for (String req : d.requires()) if (ps.clears(req) <= 0) return "tcgshop.challenge.why.locked";
        if (!d.openOnWeek(week())) return "tcgshop.challenge.why.closed";
        if (ps.run != null) return "tcgshop.challenge.why.run";
        if (PtcgDuels.busy(p.getUUID())) return "tcgshop.challenge.why.busy";
        if (PtcgEngine.failed()) return "tcgshop.ptcg.engine_failed"; // 1.8.0: never charge a fee for a game that cannot start
        if (d.fee() > 0 && !CobbleDollarsBridge.isAvailable()) return "tcgshop.challenge.why.no_bank";
        if (d.fee() > 0 && CobbleDollarsBridge.getBalance(p) < d.fee()) return "tcgshop.challenge.why.money";
        return null;
    }

    /** Starts a run (fee charged now) and its first game. challenger: the ladder entry for a Challenger run. */
    static boolean begin(ServerPlayer p, ChallengeDef d, @Nullable ChallengerLadder.Entry challenger) {
        MinecraftServer server = p.getServer();
        ChallengeState st = ChallengeState.get(server);
        ChallengeState.Player ps = st.of(p.getUUID());
        String why = blocked(p, d, ps);
        if (why != null) {
            p.displayClientMessage(Component.translatable(why, PriceService.format(d.fee())).withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (d.fee() > 0 && !CobbleDollarsBridge.tryCharge(p, d.fee())) {
            msg(p, "tcgshop.challenge.why.money", ChatFormatting.RED);
            return false;
        }
        ChallengeState.Run r = new ChallengeState.Run();
        r.def = d.id();
        r.fee = d.fee();
        if (challenger != null) {
            r.week = week();
            r.challenger = challenger.id();
        }
        ps.run = r;
        st.setDirty();
        p.displayClientMessage(Component.translatable("tcgshop.challenge.started", title(d, r).copy().withStyle(ChatFormatting.GOLD),
                PriceService.format(d.fee())).withStyle(ChatFormatting.YELLOW), false);
        p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.9f, 0.8f);
        TRIES.remove(p.getUUID());
        PtcgDuels.warmUp();
        startGame(p);
        return true;
    }

    /** Starts the run's next game (phone duel screen). Waits (retried by tick) while the player is busy or the engine loads. */
    static void startGame(ServerPlayer p) {
        MinecraftServer server = p.getServer();
        ChallengeState st = ChallengeState.get(server);
        ChallengeState.Player ps = st.of(p.getUUID());
        ChallengeState.Run r = ps.run;
        if (r == null || r.playing) return;
        ChallengeDef d = defFor(r);
        if (d == null || r.stage >= d.stages().size()) { // removed by a datapack: the run is over (the fee stays paid)
            ps.run = null;
            st.setDirty();
            msg(p, "tcgshop.challenge.gone", ChatFormatting.GRAY);
            return;
        }
        boolean engine = (PtcgEngine.ready() || PtcgEngine.unloadedIdle()) && PtcgCards.briefReady();
        if (PtcgEngine.failed()) {
            r.nextAt = 0;
            p.displayClientMessage(Component.translatable("tcgshop.ptcg.engine_failed").withStyle(ChatFormatting.RED), false);
            if (r.untouched()) { // 1.8.0: the run can never start: cancel it and pay the fee back
                ps.run = null;
                st.setDirty();
                refund(server, p.getUUID(), ps, r.fee);
            }
            return;
        }
        if (!engine || PtcgDuels.busy(p.getUUID())) {
            if (!engine) {
                PtcgDuels.warmUp();
                if (!PtcgCards.briefReady()) PtcgCards.loadBrief();
            }
            int tries = TRIES.merge(p.getUUID(), 1, Integer::sum);
            if (tries == 1) msg(p, engine ? "tcgshop.challenge.waiting_table" : "tcgshop.ptcg.loading", ChatFormatting.GRAY);
            if (tries < MAX_TRIES) r.nextAt = server.getTickCount() + RETRY;
            else {
                r.nextAt = 0;
                TRIES.remove(p.getUUID());
                p.displayClientMessage(continueHint(), false);
            }
            return;
        }
        TRIES.remove(p.getUUID());
        ChallengeDef.Stage stage = d.stages().get(r.stage);
        List<String> slot = stage.decks().isEmpty() ? List.of() : stage.decks().get(Math.floorMod(r.game, stage.decks().size()));
        String deck = ChallengeRegistry.resolveDeck(d.format(), slot); // null = the engine picks by format and level
        String name = opponentName(stage);
        r.token++;
        r.playing = true;
        r.nextAt = 0;
        st.setDirty();
        int token = r.token;
        UUID who = p.getUUID();
        p.displayClientMessage(Component.translatable("tcgshop.challenge.game", r.stage + 1, d.stages().size(), r.game + 1,
                Component.literal(name).withStyle(ChatFormatting.AQUA), r.wins, r.losses).withStyle(ChatFormatting.YELLOW), false);
        try {
            // 1.8.0: the stage's archetype script drives the bot ("generic" = the pool deck's own script)
            String script = "generic".equals(stage.script()) ? null : stage.script();
            PtcgDuels.startAi(p, null, PtcgDuels.Mode.CASUAL_AI, stage.level(), name, d.format(), deck, script,
                    (winner, outcome) -> onGameEnd(server, who, token, winner, outcome));
        } catch (RuntimeException ex) {
            TcgShop.LOGGER.warn("[challenges] could not start a game: {}", ex.toString());
            r.playing = false;
            p.displayClientMessage(continueHint(), false);
        }
    }

    private static Component continueHint() {
        Component next = Component.translatable("tcgshop.challenge.next_button").withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcgchallenge next"))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("tcgshop.challenge.next_hint"))));
        return Component.translatable("tcgshop.challenge.paused").withStyle(ChatFormatting.GRAY).append(" [").append(next).append("]");
    }

    // ------------------------------------------------------------------ results

    /** The match hook (PvpMatchHook): winner = the player on a win; outcome 1 decided, -1 draw/aborted, -2 never started. */
    private static void onGameEnd(MinecraftServer server, UUID who, int token, @Nullable UUID winner, int outcome) {
        if (server == null) return;
        ChallengeState st = ChallengeState.get(server);
        ChallengeState.Player ps = st.peek(who);
        ChallengeState.Run r = ps == null ? null : ps.run;
        if (r == null || r.token != token) return; // a stale game (run abandoned or replaced)
        r.playing = false;
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        if (outcome == -2) {
            if (r.untouched()) { // the run never got going: fee back (1.8.0: kept for an offline player until they join)
                ps.run = null;
                refund(server, who, ps, r.fee);
            } else if (p != null) p.displayClientMessage(continueHint(), false);
            st.setDirty();
            if (p != null) sync(p);
            return;
        }
        r.started = true; // 1.8.0: a game reached a result (a draw included): no refund from now on
        if (outcome != 1) { // draw or aborted after it started: the game is replayed
            if (p != null) {
                msg(p, "tcgshop.challenge.replay", ChatFormatting.GRAY);
                schedule(server, r);
            }
            st.setDirty();
            return;
        }
        boolean won = who.equals(winner);
        ChallengeDef d = defFor(r);
        if (won && d != null && d.typeRule() != null) { // checked by the listener (MatchEnd.playerTypes) right after
            PENDING.put(who, new Pending(token, server.getTickCount(), d.typeRule(), d.mono()));
            return;
        }
        applyGame(server, who, won);
    }

    /** 1.8.0: right after the hook, the same match's end with the player's deck types. */
    private static void onMatchEnd(PtcgDuels.MatchEnd e) {
        if (!e.ai() || e.players().length == 0 || e.players()[0] == null) return;
        UUID who = e.players()[0];
        Pending pe = PENDING.remove(who);
        if (pe == null) return;
        // 1.8.0: the rule looks at the Pokémon too (mono: all of that type or Colorless, no off-type / any-type Energy;
        // type: most Pokémon of that type); only without the deck list does it fall back to the Energy types
        boolean ok;
        if (e.deck0() != null && !e.deck0().isEmpty()) ok = PtcgDuels.typeRuleOk(e.deck0(), pe.type, pe.mono);
        else {
            List<String> types = e.playerTypes() == null ? List.of() : e.playerTypes();
            ok = types.contains(pe.type) && (!pe.mono || types.stream().allMatch(t -> t.equals(pe.type) || t.equals("colorless")));
        }
        if (ok) { applyGame(e.server(), who, true); return; }
        ChallengeState st = ChallengeState.get(e.server());
        ChallengeState.Player ps = st.peek(who);
        ServerPlayer p = e.server().getPlayerList().getPlayer(who);
        if (p != null) p.displayClientMessage(Component.translatable(pe.mono ? "tcgshop.challenge.rule_mono" : "tcgshop.challenge.rule_type",
                Component.translatable("tcgshop.challenge.type." + pe.type)).withStyle(ChatFormatting.RED), false);
        if (ps != null && ps.run != null) {
            schedule(e.server(), ps.run); // not counted: replayed
            st.setDirty();
        }
    }

    private static void applyGame(MinecraftServer server, UUID who, boolean won) {
        ChallengeState st = ChallengeState.get(server);
        ChallengeState.Player ps = st.peek(who);
        ChallengeState.Run r = ps == null ? null : ps.run;
        if (r == null) return;
        ChallengeDef d = defFor(r);
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        if (d == null) { ps.run = null; st.setDirty(); return; }
        if (won) r.wins++;
        else r.losses++;
        r.game++;
        st.setDirty();
        if (r.wins >= d.need()) {
            r.stage++;
            r.wins = r.losses = r.game = 0;
            if (r.stage >= d.stages().size()) { complete(server, who, ps, r, d); return; }
            if (p != null) {
                p.displayClientMessage(Component.translatable("tcgshop.challenge.stage_won", r.stage, d.stages().size(),
                        Component.literal(opponentName(d.stages().get(r.stage))).withStyle(ChatFormatting.AQUA)).withStyle(ChatFormatting.GREEN), false);
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.4f);
            }
            schedule(server, r);
        } else if (r.losses >= d.need()) {
            ps.run = null;
            boolean challenger = CHALLENGER.equals(d.id());
            if (challenger) ps.streak = 0;
            if (p != null) {
                p.displayClientMessage(Component.translatable("tcgshop.challenge.failed", title(d, r)).withStyle(ChatFormatting.RED), false);
                p.playNotifySound(SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.8f, 0.8f);
                if (challenger) ChallengerSpawns.say(p, "won");
            }
            PhoneMessages.send(server, who, SENDER, Component.translatable("tcgshop.challenge.msg.failed", title(d, r)), false);
        } else {
            if (p != null) p.displayClientMessage(Component.translatable("tcgshop.challenge.score", r.wins, r.losses, d.bestOf())
                    .withStyle(won ? ChatFormatting.GREEN : ChatFormatting.GOLD), false);
            schedule(server, r);
        }
        if (p != null) sync(p);
    }

    private static void schedule(MinecraftServer server, ChallengeState.Run r) {
        r.nextAt = server.getTickCount() + NEXT_GAME_DELAY;
    }

    private static void complete(MinecraftServer server, UUID who, ChallengeState.Player ps, ChallengeState.Run r, ChallengeDef d) {
        ChallengeState st = ChallengeState.get(server);
        ps.run = null;
        long wk = week();
        boolean challenger = CHALLENGER.equals(d.id());
        int before = ps.clears(d.id());
        Long lastWeek = ps.clearedWeek.get(d.id());
        ps.clears.put(d.id(), before + 1);
        ps.clearedWeek.put(d.id(), wk);
        String owedKey = d.id();
        if (challenger) {
            ps.streak++;
            ps.bestStreak = Math.max(ps.bestStreak, ps.streak);
            ps.challengerWins++;
            ps.challengerWeek = r.week;
            ps.beaten.add(r.challenger);
            owedKey = CHALLENGER + ":" + r.challenger;
        }
        // full rewards: the first clear (every weekly Challenger win); later: repeat money once a week
        int mode = challenger || before == 0 ? 2 : (lastWeek == null || lastWeek != wk) ? 1 : 0;
        st.setDirty();
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        if (p == null) {
            if (mode > 0) ps.owed.add(owedKey + "|" + mode);
            return;
        }
        reward(p, d, mode, ps);
        if (challenger) ChallengerSpawns.say(p, "lost");
    }

    /** mode: 2 full rewards, 1 repeat money only, 0 nothing (already paid this week). */
    private static void reward(ServerPlayer p, ChallengeDef d, int mode, ChallengeState.Player ps) {
        MinecraftServer server = p.getServer();
        ChallengeDef.Rewards rw = d.rewards();
        long money = mode == 2 ? rw.money() : mode == 1 ? rw.repeatMoney() : 0;
        if (money > 0) CobbleDollarsBridge.add(p, money);
        List<Component> got = new ArrayList<>();
        if (money > 0) got.add(Component.literal(PriceService.format(money)).withStyle(ChatFormatting.GOLD));
        if (mode == 2) {
            if (rw.points() > 0) {
                // 1.8.0: challenge League points are their own counter: the rating (rank, season reward, AI locks) only moves in matches
                League lg = League.get(server);
                League.Entry e = lg.entry(p.getUUID(), p.getName().getString());
                e.challengePoints += rw.points();
                lg.setDirty();
                got.add(Component.translatable("tcgshop.challenge.reward.points", rw.points()).withStyle(ChatFormatting.AQUA));
            }
            for (String c : rw.cosmetics()) Cosmetics.grant(p, c); // announces itself; already owned = nothing
            if (!rw.advancement().isEmpty()) CardAdvancements.grant(p, rw.advancement());
            for (int i = 0; i < rw.sealed(); i++) {
                ItemStack box = sealedDeck();
                if (box.isEmpty()) break;
                got.add(box.getHoverName().copy().withStyle(ChatFormatting.LIGHT_PURPLE));
                if (!p.getInventory().add(box)) p.drop(box, false);
            }
            if (CHALLENGER.equals(d.id())) ladderCheck(p, ps);
        }
        MutableComponent list = Component.empty();
        for (int i = 0; i < got.size(); i++) {
            if (i > 0) list.append(Component.literal(", ").withStyle(ChatFormatting.GRAY));
            list.append(got.get(i));
        }
        p.displayClientMessage(Component.translatable("tcgshop.challenge.cleared", title(d, null).copy().withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.GREEN), false);
        if (!got.isEmpty()) p.displayClientMessage(Component.translatable("tcgshop.challenge.rewards", list).withStyle(ChatFormatting.YELLOW), false);
        else if (mode == 0) msg(p, "tcgshop.challenge.no_repeat", ChatFormatting.GRAY);
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.9f, 1f);
        PhoneMessages.send(server, p.getUUID(), SENDER, Component.translatable("tcgshop.challenge.msg.cleared", title(d, null)), true);
        Cosmetics.check(p);
        sync(p);
    }

    /** Beat every challenger of the ladder at least once: the ladder advancement and cosmetics. */
    private static void ladderCheck(ServerPlayer p, ChallengeState.Player ps) {
        ChallengerLadder lad = ChallengeRegistry.ladder();
        if (lad.challengers().isEmpty()) return;
        for (ChallengerLadder.Entry e : lad.challengers()) if (!ps.beaten.contains(e.id())) return;
        if (!lad.ladderAdvancement().isEmpty()) CardAdvancements.grant(p, lad.ladderAdvancement());
        for (String c : lad.ladderCosmetics()) Cosmetics.grant(p, c);
    }

    /** The "League Battle Deck" stand-in: a sealed theme deck of the first listed set that sells one (else the newest). */
    static ItemStack sealedDeck() {
        for (String s : ChallengeRegistry.ladder().sealedSets()) if (SealedProducts.sold(SealedKind.DECK, s)) return SealedProducts.of(SealedKind.DECK, s);
        CardCatalog.SetInfo best = null;
        for (CardCatalog.SetInfo s : CardCatalog.sets())
            if (SealedProducts.sold(SealedKind.DECK, s.id()) && (best == null || s.release().compareTo(best.release()) > 0)) best = s;
        return best == null ? ItemStack.EMPTY : SealedProducts.of(SealedKind.DECK, best.id());
    }

    // ------------------------------------------------------------------ server events

    private static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        if (!PENDING.isEmpty()) { // the listener never came: count the win (the deck types are unknown)
            for (Iterator<Map.Entry<UUID, Pending>> it = PENDING.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<UUID, Pending> e = it.next();
                if (now - e.getValue().at < 40) continue;
                it.remove();
                applyGame(server, e.getKey(), true);
            }
        }
        if (now % 20 != 7) return;
        ChallengeState st = ChallengeState.get(server);
        for (Map.Entry<UUID, ChallengeState.Player> e : st.all().entrySet()) {
            ChallengeState.Run r = e.getValue().run;
            if (r == null || r.playing || r.nextAt <= 0 || now < r.nextAt) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) { r.nextAt = 0; continue; }
            startGame(p);
        }
    }

    /** Rewards owed (cleared while offline) are paid on join; a run left mid-game waits for "Continue". */
    private static void onJoin(ServerPlayer p) {
        if (p.getServer() == null) return;
        ChallengeState st = ChallengeState.get(p.getServer());
        ChallengeState.Player ps = st.peek(p.getUUID());
        if (ps == null) return;
        if (ps.run != null && ps.run.playing && !PtcgDuels.busy(p.getUUID())) {
            // 1.8.0: the game was cut without a result (server stop / crash): it counts as a loss, as leaving it would
            ps.run.playing = false;
            ps.run.started = true;
            ps.run.token++; // a late hook of that game is ignored
            st.setDirty();
            msg(p, "tcgshop.challenge.interrupted", ChatFormatting.RED);
            applyGame(p.getServer(), p.getUUID(), false);
        }
        if (ps.owed.isEmpty()) return;
        List<String> owed = new ArrayList<>(ps.owed);
        ps.owed.clear();
        st.setDirty();
        for (String o : owed) {
            if (o.startsWith("refund|")) { // 1.8.0: an entry fee owed back while offline
                String[] parts = o.split("\\|");
                try {
                    long fee = Long.parseLong(parts[1]);
                    if (fee > 0 && CobbleDollarsBridge.add(p, fee)) msg(p, "tcgshop.challenge.refunded", ChatFormatting.GRAY);
                    else if (fee > 0) ps.owed.add(o); // no bank right now: kept for the next join
                } catch (RuntimeException ex) {
                    TcgShop.LOGGER.warn("[challenges] bad owed refund {}", o);
                }
                continue;
            }
            int bar = o.lastIndexOf('|');
            String key = bar < 0 ? o : o.substring(0, bar);
            int mode = bar < 0 ? 2 : Integer.parseInt(o.substring(bar + 1));
            ChallengeDef d;
            if (key.startsWith(CHALLENGER + ":")) {
                ChallengerLadder.Entry e = ChallengeRegistry.ladder().byId(key.substring(CHALLENGER.length() + 1));
                d = e == null ? null : ChallengeRegistry.ladder().def(e);
            } else d = ChallengeRegistry.get(key);
            if (d != null) reward(p, d, mode, ps);
        }
    }

    // ------------------------------------------------------------------ Challenger NPC

    /** Right-click on the Challenger: the offer in chat with clickable answers. */
    public static void offerChallenger(ServerPlayer p, ChallengerEntity npc) {
        ChallengerLadder lad = ChallengeRegistry.ladder();
        ChallengerLadder.Entry e = lad.byId(npc.challengerId());
        if (e == null) { msg(p, "tcgshop.challenger.none", ChatFormatting.GRAY); return; }
        ChallengeState.Player ps = ChallengeState.get(p.getServer()).of(p.getUUID());
        if (ps.challengerWeek == week()) {
            npc.say("beaten");
            msg(p, "tcgshop.challenger.already", ChatFormatting.GRAY);
            return;
        }
        ChallengeDef d = lad.def(e);
        npc.say("offer");
        npc.offer(p.getUUID());
        Component name = npc.getDisplayName().copy().withStyle(ChatFormatting.LIGHT_PURPLE);
        p.displayClientMessage(Component.translatable("tcgshop.challenger.header", name,
                Component.translatable("tcgshop.challenger." + e.id() + ".epithet")).withStyle(ChatFormatting.GOLD), false);
        p.displayClientMessage(Component.translatable("tcgshop.challenger.terms", d.bestOf(), PriceService.format(d.fee())).withStyle(ChatFormatting.YELLOW), false);
        p.displayClientMessage(Component.translatable("tcgshop.challenger.prize", PriceService.format(lad.prize()), lad.points(),
                Component.translatable(Cosmetics.nameKey(e.cosmetic()))).withStyle(ChatFormatting.GREEN), false);
        p.displayClientMessage(Component.translatable("tcgshop.challenger.streak", ps.streak, ps.bestStreak).withStyle(ChatFormatting.AQUA), false);
        Component accept = Component.translatable("tcgshop.challenger.accept").withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcgchallenger accept")));
        Component decline = Component.translatable("tcgshop.challenger.decline").withStyle(s -> s.withColor(ChatFormatting.RED)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcgchallenger decline")));
        p.displayClientMessage(Component.literal("   [").append(accept).append(Component.literal("]   [")).append(decline).append(Component.literal("]")), false);
        p.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.8f, 1.4f);
        PtcgDuels.warmUp();
    }

    private static void answerChallenger(ServerPlayer p, boolean accept) {
        ChallengerEntity npc = null;
        for (ChallengerEntity c : p.serverLevel().getEntitiesOfClass(ChallengerEntity.class, p.getBoundingBox().inflate(12), x -> x.offeredTo(p.getUUID()))) {
            npc = c;
            break;
        }
        if (npc == null) { msg(p, "tcgshop.challenger.none", ChatFormatting.GRAY); return; }
        npc.clearOffer(p.getUUID());
        if (!accept) { npc.say("decline"); return; }
        ChallengerLadder lad = ChallengeRegistry.ladder();
        ChallengerLadder.Entry e = lad.byId(npc.challengerId());
        if (e == null) { msg(p, "tcgshop.challenger.none", ChatFormatting.GRAY); return; }
        ChallengeState.Player ps = ChallengeState.get(p.getServer()).of(p.getUUID());
        if (ps.challengerWeek == week()) { msg(p, "tcgshop.challenger.already", ChatFormatting.GRAY); return; }
        if (begin(p, lad.def(e), e)) npc.say("accept");
    }

    // ------------------------------------------------------------------ sync (League tab)

    /** Data of the League "Challenges" tab (sent inside the League sync, Cosmetics.json → "challenges"). */
    public static JsonObject json(ServerPlayer p) {
        JsonObject o = new JsonObject();
        long wk = week();
        o.addProperty("week", wk);
        ChallengeState.Player ps = ChallengeState.get(p.getServer()).of(p.getUUID());
        if (ps.run != null) {
            ChallengeDef d = defFor(ps.run);
            if (d != null) {
                JsonObject r = new JsonObject();
                r.addProperty("id", d.id());
                if (CHALLENGER.equals(d.id())) r.addProperty("challenger", d.stages().get(0).name()); // literal name; others translate on the client
                r.addProperty("stage", ps.run.stage);
                r.addProperty("stages", d.stages().size());
                r.addProperty("game", ps.run.game);
                r.addProperty("wins", ps.run.wins);
                r.addProperty("losses", ps.run.losses);
                r.addProperty("bestOf", d.bestOf());
                r.addProperty("playing", ps.run.playing);
                if (ps.run.stage < d.stages().size()) {
                    ChallengeDef.Stage s = d.stages().get(ps.run.stage);
                    r.addProperty("opponent", s.name());
                    r.addProperty("literal", s.literal());
                }
                o.add("run", r);
            }
        }
        JsonArray list = new JsonArray();
        for (ChallengeDef d : ChallengeRegistry.all()) {
            JsonObject c = new JsonObject();
            c.addProperty("id", d.id());
            c.addProperty("type", d.type());
            c.addProperty("format", d.format());
            c.addProperty("color", d.color());
            c.addProperty("fee", d.fee());
            c.addProperty("stages", d.stages().size());
            c.addProperty("bestOf", d.bestOf());
            c.addProperty("clears", ps.clears(d.id()));
            c.addProperty("money", d.rewards().money());
            c.addProperty("points", d.rewards().points());
            c.addProperty("repeat", d.rewards().repeatMoney());
            JsonArray cos = new JsonArray();
            for (String k : d.rewards().cosmetics()) cos.add(k);
            c.add("cosmetics", cos);
            String why = null;
            for (String req : d.requires()) if (ps.clears(req) <= 0) why = "tcgshop.challenge.why.locked";
            if (why == null && !d.openOnWeek(wk)) why = "tcgshop.challenge.why.closed";
            if (why != null) c.addProperty("why", why);
            String t = d.typeRule();
            if (t != null) c.addProperty("rule", (d.mono() ? "mono:" : "type:") + t);
            list.add(c);
        }
        o.add("list", list);
        ChallengerLadder lad = ChallengeRegistry.ladder();
        ChallengerLadder.Entry e = lad.forWeek(wk);
        JsonObject ch = new JsonObject();
        if (e != null) {
            ch.addProperty("id", e.id());
            ch.addProperty("name", e.name());
            ch.addProperty("cosmetic", e.cosmetic());
        }
        ch.addProperty("fee", lad.fee());
        ch.addProperty("prize", lad.prize());
        ch.addProperty("points", lad.points());
        ch.addProperty("streak", ps.streak);
        ch.addProperty("best", ps.bestStreak);
        ch.addProperty("wins", ps.challengerWins);
        ch.addProperty("beatenWeek", ps.challengerWeek == wk);
        ch.addProperty("beaten", ps.beaten.size());
        ch.addProperty("total", lad.challengers().size());
        o.add("challenger", ch);
        return o;
    }

    /** Refreshes the League app (its sync carries the Challenges tab). */
    static void sync(ServerPlayer p) {
        try {
            PtcgDuels.league(p, "{\"a\":\"sync\"}");
        } catch (RuntimeException ex) {
            TcgShop.LOGGER.debug("League sync after a challenge failed: {}", ex.toString());
        }
    }

    private static void msg(ServerPlayer p, String key, ChatFormatting c) {
        p.displayClientMessage(Component.translatable(key).withStyle(c), false);
    }
}
