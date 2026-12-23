package dev.tcgshop.partners.games;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallState;
import dev.tcgshop.calls.Calls;
import dev.tcgshop.calls.CallsConfig;
import dev.tcgshop.compat.CobblemonDex;
import dev.tcgshop.compat.CobblemonHooks;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.partners.PartnerBond;
import dev.tcgshop.partners.Partners;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.GameRules;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * 2.4.0: the games with the chosen partner, server side: one daily puzzle per partner and in-game day (plus practice
 * without reward), one attempt a day at the partner's quiz, and their favours. Everything is decided here; a client only
 * sends guesses. The rules are in {@link Daily}, {@link Round}, {@link Quiz} and {@link GameRecord}.
 */
public final class PartnerGames {
    private PartnerGames() {}

    public static final String EARN_DAILY = "daily", EARN_QUIZ = "quiz", EARN_FAVOUR = "favour";

    /** May this player take this partner's quiz / be asked for favours? Replaced by the story code; true by default. */
    public static volatile BiPredicate<ServerPlayer, String> quizUnlocked = (p, partner) -> true;
    public static volatile BiPredicate<ServerPlayer, String> favoursUnlocked = (p, partner) -> true;

    /** Runtime only: the practice round and the packet limits of each online player. */
    private static final class Session {
        @Nullable Round practice;
        final RateLimit acts = new RateLimit(8, 250, now()), opens = new RateLimit(4, 1500, now());
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static boolean registered;

    /** Mod init, both sides. */
    public static void register() {
        if (registered) return;
        registered = true;
        GamesConfig.load();
        Net.INSTANCE.s2c(GamePayloads.State.ID, GamePayloads.State.CODEC);
        Net.INSTANCE.c2s(GamePayloads.Act.ID, GamePayloads.Act.CODEC, (a, p) -> p.server.execute(() -> handle(p, a)));
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> sync(p)));
        PlayerEvents.LEAVE.register(p -> SESSIONS.remove(p.getUUID()));
        ServerEvents.DATAPACK_RELOADED.register((s, ok) -> CobblemonDex.invalidate());
        ServerEvents.STOPPED.register(s -> {
            SESSIONS.clear();
            CobblemonDex.invalidate();
        });
        ServerEvents.TICK_END.register(PartnerGames::tick);
        // favour counters
        CobblemonHooks.register(); // idempotent
        CobblemonHooks.onCapture(c -> caught(c.player(), c.species()));
        CobblemonHooks.onVictory(v -> count(v.player().server, v.player().getUUID(), GameData.BATTLE, 1));
        dev.tcgshop.pack.PullEvents.register((p, cards, prices) -> count(p.server, p.getUUID(), GameData.PACKS, 1));
        dev.tcgshop.ptcg.PtcgDuels.addListener(e -> {
            if (e.server() != null && e.winnerSeat() >= 0 && e.winnerSeat() < e.players().length && e.players()[e.winnerSeat()] != null)
                count(e.server(), e.players()[e.winnerSeat()], GameData.DUEL, 1);
        });
    }

    private static long now() {
        return System.currentTimeMillis();
    }

    private static boolean on() {
        return GamesConfig.INSTANCE.enabled && CallsConfig.INSTANCE.enabled;
    }

    // ------------------------------------------------------------------ public API

    /** Daily puzzles won with that partner. */
    public static int wins(MinecraftServer server, UUID player, String partner) {
        GameRecord r = GamesState.get(server).find(player, partner);
        return r == null ? 0 : r.wins;
    }

    /** Best quiz score with that partner, 0-100. */
    public static int quizBest(MinecraftServer server, UUID player, String partner) {
        GameRecord r = GamesState.get(server).find(player, partner);
        return r == null ? 0 : r.quizBest;
    }

    /** Favours done for that partner. */
    public static int favours(MinecraftServer server, UUID player, String partner) {
        GameRecord r = GamesState.get(server).find(player, partner);
        return r == null ? 0 : r.favoursDone;
    }

    /** Bond earned with the games: the only place that touches the bond. */
    public static void onEarned(ServerPlayer p, String partner, int points, String reason) {
        if (points > 0) PartnerBond.add(p, partner, points);
    }

    /**
     * The summary the client shows in menus, written under "games": per partner w(ins), s(treak), b(est streak), q(uiz best),
     * f(avours done); and for the current partner: p, day (0 = new puzzle waiting, 1 = started, 2 = won, 3 = lost), qday (quiz
     * done today), quiz / fav (offered now), fn (number of favours), left (ticks until the next in-game day).
     */
    public static void write(ServerPlayer p, CompoundTag t) {
        long today = PartnerBond.day(p.server);
        CompoundTag out = new CompoundTag(), each = new CompoundTag();
        GamesState st = GamesState.get(p.server);
        for (Map.Entry<String, GameRecord> e : st.all(p.getUUID()).entrySet()) {
            GameRecord r = e.getValue();
            CompoundTag c = new CompoundTag();
            c.putInt("w", r.wins);
            c.putInt("s", r.streakOn(today));
            c.putInt("b", r.best);
            c.putInt("q", r.quizBest);
            c.putInt("f", r.favoursDone);
            each.put(e.getKey(), c);
        }
        out.put("each", each);
        String partner = on() ? Calls.partnerOf(p) : "";
        out.putString("p", partner);
        out.putBoolean("on", on());
        out.putBoolean("practice", GamesConfig.INSTANCE.practice);
        out.putBoolean("share", GamesConfig.INSTANCE.share);
        out.putInt("left", ticksLeft(p.server));
        if (!partner.isEmpty()) {
            GameRecord r = st.find(p.getUUID(), partner);
            GameData d = GameData.of(partner);
            out.putInt("day", r == null || !r.startedToday(today) ? 0 : 1 + r.daily.status);
            out.putBoolean("qday", r != null && r.quizDay == today && quizOver(r, d));
            out.putBoolean("quiz", d.hasQuiz() && quizUnlocked.test(p, partner));
            out.putBoolean("fav", !d.favours().isEmpty() && GamesConfig.INSTANCE.favours && favoursUnlocked.test(p, partner));
            out.putInt("fn", d.favours().size());
        }
        t.put("games", out);
    }

    /** Sends the summary alone (join, partner changed, a favour moved). */
    public static void sync(ServerPlayer p) {
        send(p, "sum", new CompoundTag());
    }

    /** Ticks until the in-game day the games use changes (the frozen clock rule of PartnerBond.day). */
    static int ticksLeft(MinecraftServer server) {
        ServerLevel w = server.overworld();
        long t = w.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT) ? w.getDayTime() : w.getGameTime();
        return (int) (24000 - Math.floorMod(t, 24000L));
    }

    // ------------------------------------------------------------------ packets

    private static void send(ServerPlayer p, String what, CompoundTag t) {
        if (!Net.INSTANCE.canSend(p, GamePayloads.State.ID)) return;
        t.putString("a", what);
        write(p, t);
        Net.INSTANCE.send(p, new GamePayloads.State(t));
    }

    private static void handle(ServerPlayer p, GamePayloads.Act a) {
        Session s = SESSIONS.computeIfAbsent(p.getUUID(), k -> new Session());
        if (!s.acts.allow(now())) return; // too fast: the client asks again after a moment
        String partner = on() ? Calls.partnerOf(p) : "";
        Partners.Partner pt = Partners.find(partner);
        if (pt == null) {
            send(p, "none", new CompoundTag());
            return;
        }
        switch (a.what()) {
            case GamePayloads.OPEN -> open(p, s, pt, a);
            case GamePayloads.GUESS -> guess(p, s, pt, a);
            case GamePayloads.NO_ART -> noArt(p, s, pt, a);
            case GamePayloads.SHARE -> share(p, pt);
            case GamePayloads.QUIZ -> quiz(p, pt);
            case GamePayloads.ANSWER -> answer(p, pt, a.n());
            case GamePayloads.FAVOURS -> {
                updateFavour(p, true);
                favourView(p, pt);
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ puzzles

    private static void open(ServerPlayer p, Session s, Partners.Partner pt, GamePayloads.Act a) {
        GamesState st = GamesState.get(p.server);
        GameRecord r = st.record(p.getUUID(), pt.id());
        boolean art = a.n() == 1;
        if (a.practice()) {
            if (!GamesConfig.INSTANCE.practice || !Daily.KINDS.contains(a.text()) || !s.opens.allow(now())) return;
            s.practice = PuzzleMaker.make(pt, a.text(), Daily.mix(now(), p.getRandom().nextLong()), Daily.level(r.wins), r.recent, art);
            if (s.practice != null) s.practice.practice = true;
            puzzle(p, pt, s.practice, "", true);
            return;
        }
        long today = PartnerBond.day(p.server);
        if (!r.startedToday(today)) {
            if (!s.opens.allow(now())) return;
            long base = Daily.base(p.server.overworld().getSeed(), p.getUUID(), pt.id());
            Round made = PuzzleMaker.make(pt, Daily.kind(base, today), Daily.seed(base, today), Daily.level(r.wins), r.recent, art);
            if (made != null) {
                made.day = today;
                r.start(made);
                st.setDirty();
            }
            puzzle(p, pt, made, "", true);
            return;
        }
        puzzle(p, pt, r.daily, "", true);
    }

    private static @Nullable Round current(ServerPlayer p, Session s, Partners.Partner pt, boolean practice) {
        if (practice) return s.practice;
        GameRecord r = GamesState.get(p.server).find(p.getUUID(), pt.id());
        return r == null ? null : r.daily; // yesterday's unfinished puzzle may still be ended while its screen is open
    }

    private static void guess(ServerPlayer p, Session s, Partners.Partner pt, GamePayloads.Act a) {
        Round r = current(p, s, pt, a.practice());
        if (r == null) return;
        Round.Result res = r.guess(a.text(), PuzzleMaker::find);
        if (res == Round.Result.OK && !r.practice) {
            GamesState st = GamesState.get(p.server);
            GameRecord rec = st.record(p.getUUID(), pt.id());
            if (r.over()) rec.finish(r.status == Round.WON, r.day);
            st.setDirty();
            if (r.status == Round.WON) onEarned(p, pt.id(), GamesConfig.INSTANCE.dailyPoints, EARN_DAILY);
        }
        puzzle(p, pt, r, res.name().toLowerCase(java.util.Locale.ROOT), false);
    }

    /** The Close-up picture could not be shown: another kind instead, only before the first guess. */
    private static void noArt(ServerPlayer p, Session s, Partners.Partner pt, GamePayloads.Act a) {
        Round r = current(p, s, pt, a.practice());
        if (r == null || !r.kind.equals(Daily.CLOSE) || r.over() || !r.guesses.isEmpty()) return;
        GamesState st = GamesState.get(p.server);
        GameRecord rec = st.record(p.getUUID(), pt.id());
        Round other = PuzzleMaker.make(pt, Daily.WHO, Daily.mix(Daily.base(p.server.overworld().getSeed(), p.getUUID(), pt.id()), r.practice ? now() : r.day),
                r.level, rec.recent, false);
        if (other == null) return;
        other.practice = r.practice;
        other.day = r.day;
        if (r.practice) s.practice = other;
        else {
            rec.daily = other; // the same attempt: not counted again
            rec.remember(other);
            st.setDirty();
        }
        puzzle(p, pt, other, "swapped", true);
    }

    private static void puzzle(ServerPlayer p, Partners.Partner pt, @Nullable Round r, String result, boolean opened) {
        CompoundTag t = new CompoundTag();
        t.putString("p", pt.id());
        t.putString("r", r == null ? "unavailable" : result);
        if (r != null) {
            t.put("round", r.view());
            if (opened && (r.kind.equals(Daily.WHO) || r.kind.equals(Daily.CLOSE))) { // names for the suggestions
                StringBuilder b = new StringBuilder();
                for (Mon m : CobblemonDex.playable()) {
                    if (b.length() > 60_000) break;
                    if (!b.isEmpty()) b.append(',');
                    b.append(m.id());
                }
                t.putString("names", b.toString());
            }
        }
        send(p, "puzzle", t);
    }

    /** The player pressed Share: one line in the chat with the result, once per daily puzzle. */
    private static void share(ServerPlayer p, Partners.Partner pt) {
        GamesState st = GamesState.get(p.server);
        GameRecord rec = st.find(p.getUUID(), pt.id());
        Round r = rec == null ? null : rec.daily;
        if (!GamesConfig.INSTANCE.share || r == null || !r.over() || r.shared) return;
        r.shared = true;
        st.setDirty();
        String score = r.status == Round.LOST ? "X" : String.valueOf(r.kind.equals(Daily.HILO) ? r.revealed - 1 - (Daily.LIVES - r.lives) : r.guesses.size());
        MutableComponent line = Component.translatable("tcgshop.pgames.share.line", p.getDisplayName(), Component.translatable("tcgshop.pgames.kind." + r.kind),
                Component.translatable(pt.nameKey()), score + "/" + r.tries());
        p.server.getPlayerList().broadcastSystemMessage(line.append(" ").append(squares(r)), false);
        puzzle(p, pt, r, "shared", false);
    }

    /** One shape per guess (per letter in Six Letters); shape and colour both tell the result. */
    static Component squares(Round r) {
        MutableComponent out = Component.empty();
        for (Round.Guess g : r.guesses) {
            byte[] m = g.marks();
            if (r.kind.equals(Daily.LETTERS)) {
                for (byte b : m) out.append(square(b));
                out.append(" ");
            } else if (r.kind.equals(Daily.WHO)) {
                int same = Clues.count(m, Clues.MATCH);
                out.append(square(g.value().equals(r.answer.id()) ? Clues.MATCH : same >= 3 ? Clues.PARTIAL : Clues.MISS));
            } else out.append(square(m.length == 0 ? Clues.MISS : m[0]));
        }
        return out;
    }

    private static Component square(byte mark) {
        return switch (mark) {
            case Clues.MATCH -> Component.literal("\u25A0").withStyle(ChatFormatting.GREEN);
            case Clues.PARTIAL -> Component.literal("\u25C6").withStyle(ChatFormatting.YELLOW);
            default -> Component.literal("\u25A1").withStyle(ChatFormatting.GRAY);
        };
    }

    // ------------------------------------------------------------------ quiz

    private static @Nullable Quiz loaded(GameRecord r, GameData d) {
        return r.quiz.isEmpty() ? null : Quiz.load(r.quiz, d.quiz().size());
    }

    private static boolean quizOver(GameRecord r, GameData d) {
        Quiz q = loaded(r, d);
        return q == null || q.over();
    }

    private static void quiz(ServerPlayer p, Partners.Partner pt) {
        GameData d = GameData.of(pt.id());
        CompoundTag t = new CompoundTag();
        t.putString("p", pt.id());
        if (!d.hasQuiz() || !quizUnlocked.test(p, pt.id())) {
            t.putString("r", d.hasQuiz() ? "locked" : "unavailable");
            send(p, "quiz", t);
            return;
        }
        GamesState st = GamesState.get(p.server);
        GameRecord r = st.record(p.getUUID(), pt.id());
        long today = PartnerBond.day(p.server);
        Quiz q = r.quizDay == today ? loaded(r, d) : null;
        if (q == null) {
            q = Quiz.create(today, d.quiz().size(), Daily.mix(p.getRandom().nextLong(), today));
            r.quizDay = today;
            r.quiz = q.save();
            st.setDirty();
        }
        quizView(p, pt, q, "", 0);
    }

    private static void answer(ServerPlayer p, Partners.Partner pt, int position) {
        GameData d = GameData.of(pt.id());
        GamesState st = GamesState.get(p.server);
        GameRecord r = st.find(p.getUUID(), pt.id());
        Quiz q = r == null ? null : loaded(r, d);
        if (q == null || !q.answer(position)) return;
        r.quiz = q.save();
        int pts = 0;
        if (q.over()) pts = r.quizDone(q.percent(), GamesConfig.INSTANCE.quizMaxPoints);
        st.setDirty();
        if (pts > 0) onEarned(p, pt.id(), pts, EARN_QUIZ);
        quizView(p, pt, q, q.right[q.at - 1] ? "right" : "wrong", pts);
    }

    /** The current question and which earlier answers were right; never which answer would have been right. */
    private static void quizView(ServerPlayer p, Partners.Partner pt, Quiz q, String result, int points) {
        CompoundTag t = new CompoundTag();
        t.putString("p", pt.id());
        t.putString("r", result);
        t.putInt("at", q.at);
        t.putInt("pts", points);
        byte[] right = new byte[q.at];
        for (int i = 0; i < q.at; i++) right[i] = (byte) (q.right[i] ? 1 : 0);
        t.putByteArray("right", right);
        if (q.over()) t.putInt("score", q.percent());
        else {
            t.putInt("q", q.questions[q.at]);
            t.putIntArray("o", q.order[q.at].clone());
        }
        send(p, "quiz", t);
    }

    // ------------------------------------------------------------------ favours

    /** Every 5 seconds: asks for the next favour and pays one that was finished while the player was away. */
    private static void tick(MinecraftServer server) {
        if (server.getTickCount() % 100 != 61 || !on() || !GamesConfig.INSTANCE.favours) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            try {
                updateFavour(p, false);
            } catch (RuntimeException e) {
                TcgShop.LOGGER.warn("2.4.0 partner games: the favour check of {} failed", p.getGameProfile().getName(), e);
            }
        }
    }

    private static void updateFavour(ServerPlayer p, boolean open) {
        String partner = Calls.partnerOf(p);
        Partners.Partner pt = Partners.find(partner);
        if (pt == null || !GamesConfig.INSTANCE.favours) return;
        List<GameData.Favour> all = GameData.of(partner).favours();
        if (all.isEmpty()) return;
        GamesState st = GamesState.get(p.server);
        GameRecord r = st.find(p.getUUID(), partner);
        if (r != null && r.favourActive && r.favoursDone < all.size()) {
            GameData.Favour f = all.get(r.favoursDone);
            if (r.favourProgress >= f.n()) complete(p, pt, st, r, f);
            return;
        }
        if (!favoursUnlocked.test(p, partner) || !open && !Calls.hasAnyPhone(p)) return;
        if (r == null) r = st.record(p.getUUID(), partner);
        if (!r.canAsk(PartnerBond.day(p.server), all.size())) return;
        r.ask();
        st.setDirty();
        message(p, pt, all.get(r.favoursDone).ask());
        sync(p);
    }

    private static void complete(ServerPlayer p, Partners.Partner pt, GamesState st, GameRecord r, GameData.Favour f) {
        long money = GamesConfig.INSTANCE.money(r.favoursDone);
        r.favourDone(PartnerBond.day(p.server));
        st.setDirty();
        message(p, pt, f.done());
        boolean paid = money > 0 && CobbleDollarsBridge.add(p, money);
        MutableComponent line = Component.translatable("tcgshop.pgames.favour.done", Component.translatable(pt.nameKey())).withStyle(ChatFormatting.LIGHT_PURPLE);
        if (paid) line.append(Component.literal(" +" + PriceService.format(money)).withStyle(ChatFormatting.GOLD));
        p.sendSystemMessage(line);
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.3f);
        onEarned(p, pt.id(), GamesConfig.INSTANCE.favourPoints, EARN_FAVOUR);
        sync(p);
    }

    private static void message(ServerPlayer p, Partners.Partner pt, String key) {
        PhoneMessages.send(p.server, p.getUUID(), pt.nameKey(), Component.translatable(key, p.getGameProfile().getName()), false);
    }

    private static void favourView(ServerPlayer p, Partners.Partner pt) {
        GameRecord r = GamesState.get(p.server).record(p.getUUID(), pt.id());
        CompoundTag t = new CompoundTag();
        t.putString("p", pt.id());
        t.putString("r", GameData.of(pt.id()).favours().isEmpty() || !GamesConfig.INSTANCE.favours ? "unavailable"
                : favoursUnlocked.test(p, pt.id()) ? "" : "locked");
        t.putInt("done", r.favoursDone);
        t.putBoolean("on", r.favourActive);
        t.putInt("at", r.favourProgress);
        ListTag money = new ListTag();
        for (int i = 0; i < GameData.of(pt.id()).favours().size(); i++) money.add(net.minecraft.nbt.LongTag.valueOf(GamesConfig.INSTANCE.money(i)));
        t.put("money", money);
        send(p, "favours", t);
    }

    private static void caught(ServerPlayer p, String species) {
        GameData.Favour f = active(p.server, p.getUUID(), GameData.CATCH);
        if (f == null) return;
        Mon m = CobblemonDex.find(species);
        if (m != null && m.hasType(f.arg())) count(p.server, p.getUUID(), GameData.CATCH, 1);
    }

    /** events/EventManager: an NPC bought something in a shop of this owner (cards count, the owner may be offline). */
    public static void sold(MinecraftServer server, UUID owner, net.minecraft.world.item.ItemStack item) {
        if (dev.masterball.api.card.CardInfo.isCard(item)) count(server, owner, GameData.SELL, 1);
    }

    /** grading/GradingService: cards came back graded. */
    public static void graded(ServerPlayer p, int cards) {
        count(p.server, p.getUUID(), GameData.GRADE, cards);
    }

    private static String partnerOf(MinecraftServer server, UUID player) {
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        if (p != null) return Calls.partnerOf(p);
        CallState.Entry e = CallState.get(server).existing(player);
        return e == null || e.partner == null ? "" : e.partner;
    }

    /** The active favour of the player's current partner, if it is of that kind. */
    private static GameData.@Nullable Favour active(MinecraftServer server, UUID player, String kind) {
        if (server == null || player == null || !on() || !GamesConfig.INSTANCE.favours) return null;
        String partner = partnerOf(server, player);
        GameRecord r = partner.isEmpty() ? null : GamesState.get(server).find(player, partner);
        List<GameData.Favour> all = GameData.of(partner).favours();
        if (r == null || !r.favourActive || r.favoursDone >= all.size()) return null;
        GameData.Favour f = all.get(r.favoursDone);
        return f.kind().equals(kind) ? f : null;
    }

    /** Something a favour may be waiting for happened. Never throws: it is called from other systems. */
    private static void count(MinecraftServer server, UUID player, String kind, int amount) {
        try {
            GameData.Favour f = active(server, player, kind);
            if (f == null) return;
            GamesState st = GamesState.get(server);
            String partner = partnerOf(server, player);
            GameRecord r = st.record(player, partner);
            if (!r.count(amount, f.n())) return;
            st.setDirty();
            ServerPlayer p = server.getPlayerList().getPlayer(player);
            if (p == null) return; // paid when they are back
            if (r.favourProgress >= f.n()) updateFavour(p, false);
            else p.displayClientMessage(Component.translatable("tcgshop.pgames.favour.progress", Component.translatable(Partners.nameKey(partner)),
                    r.favourProgress, f.n()).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        } catch (Throwable t) {
            TcgShop.LOGGER.debug("2.4.0 partner games: favour counter {} failed: {}", kind, t.toString());
        }
    }
}
