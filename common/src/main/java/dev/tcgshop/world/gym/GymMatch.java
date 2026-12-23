package dev.tcgshop.world.gym;

import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.duel.Cosmetics;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.ptcg.PtcgDuels;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 1.9.0 (Phase 5b): gym matches. A trainer is one game at AI level {@link GymConfig#trainerLevel} with a pool deck of the
 * gym's format; a leader is a best-of-3 at {@link GymConfig#leaderLevel} with his forced decks (game 2 = deck B when he
 * has one) and his archetype script; the Champion of Champions (15 badges) is a best-of-3 rotating through every
 * leader deck. Games are played at the gym's play tables when the player stands near them (else on the phone screen),
 * through PtcgDuels.startAi with a hook (no house prize; this class pays). Draws and aborted games are replayed; the
 * next game starts by itself a few seconds later (or /tcggym continue). Runs are runtime only: a server stop ends them.
 */
public final class GymMatch {
    private GymMatch() {}

    public enum Kind { TRAINER, LEADER, CHAMPION }

    /** A pending offer (the NPC asked; /tcggym accept within OFFER_TICKS). */
    private record Offer(String gymId, String type, Kind kind, int trainer, String opponent, int at) {}

    static final class Run {
        String gymId, type, opponent;
        Kind kind;
        int trainer, game, wins, losses, token;
        boolean playing, started;
        long nextAt;
    }

    private static final int OFFER_TICKS = 60 * 20, NEXT_GAME_DELAY = 160;
    private static final Map<UUID, Offer> OFFERS = new HashMap<>();
    private static final Map<UUID, Run> RUNS = new HashMap<>();
    private static int tokens;

    public static boolean active(UUID player) { return RUNS.containsKey(player); }

    /** True when somebody plays (or is about to play) in that gym: its NPCs stay while a run is on. */
    public static boolean gymBusy(String gymId) {
        for (Run r : RUNS.values()) if (r.gymId.equals(gymId)) return true;
        return false;
    }

    static void clear() {
        OFFERS.clear();
        RUNS.clear();
    }

    static void forget(MinecraftServer server, UUID player) {
        OFFERS.remove(player);
        Run r = RUNS.get(player);
        if (r != null && !r.playing) drop(server, player, r); // a game in progress ends through its hook (a loss)
    }

    /**
     * 1.9.0: ends a run whose player left. A started leader series counts as lost (retry cooldown), like /tcggym abandon:
     * logging out between games must not reset a losing best-of-3.
     */
    private static void drop(MinecraftServer server, UUID who, Run r) {
        RUNS.remove(who);
        if (r.kind == Kind.LEADER && r.started) lost(server, who, r);
    }

    // ------------------------------------------------------------------ offers

    static void offer(ServerPlayer p, String gymId, String type, Kind kind, int trainer, String opponent) {
        OFFERS.put(p.getUUID(), new Offer(gymId, type, kind, trainer, opponent, p.getServer().getTickCount()));
        GymLeaders.Leader l = GymLeaders.byType(type);
        String format = kind == Kind.TRAINER && l != null ? l.format() : kind == Kind.LEADER && l != null ? l.deckForGame(0).format() : "unlimited";
        Component fmt = Component.translatable("tcgshop.ptcg.format." + format);
        if (kind == Kind.LEADER && l != null) { // 1.9.0: some leaders play game 2 (deck B) in another format: say so up front
            String f2 = l.deckForGame(1).format();
            if (!f2.equals(format)) fmt = Component.empty().append(fmt).append(" / ").append(Component.translatable("tcgshop.ptcg.format." + f2));
        }
        Component what = switch (kind) {
            case TRAINER -> Component.translatable("tcgshop.tcg_gym.offer.trainer", Component.literal(opponent).withStyle(ChatFormatting.AQUA), fmt,
                    PriceService.format(GymConfig.INSTANCE.trainerPrize));
            case LEADER -> Component.translatable("tcgshop.tcg_gym.offer.leader", Component.literal(opponent).withStyle(ChatFormatting.GOLD), fmt,
                    PriceService.format(GymConfig.INSTANCE.leaderPrize));
            case CHAMPION -> Component.translatable("tcgshop.tcg_gym.offer.champion", PriceService.format(GymConfig.INSTANCE.championPrize));
        };
        Component yes = Component.translatable("tcgshop.tcg_gym.accept").withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcggym accept"))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("tcgshop.tcg_gym.accept_hint"))));
        Component no = Component.translatable("tcgshop.tcg_gym.decline").withStyle(s -> s.withColor(ChatFormatting.RED)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcggym decline")));
        p.displayClientMessage(Component.empty().append(what.copy().withStyle(ChatFormatting.YELLOW)).append(" [").append(yes).append("] [").append(no).append("]"), false);
        PtcgDuels.warmUp();
    }

    static void answer(ServerPlayer p, boolean accept) {
        Offer o = OFFERS.remove(p.getUUID());
        if (o == null || p.getServer().getTickCount() - o.at > OFFER_TICKS) {
            msg(p, "tcgshop.tcg_gym.no_offer", ChatFormatting.GRAY);
            return;
        }
        if (!accept) {
            msg(p, "tcgshop.tcg_gym.declined", ChatFormatting.GRAY);
            return;
        }
        if (RUNS.containsKey(p.getUUID()) || PtcgDuels.busy(p.getUUID())) {
            msg(p, "tcgshop.ptcg.challenge.busy_self", ChatFormatting.RED);
            return;
        }
        Run r = new Run();
        r.gymId = o.gymId;
        r.type = o.type;
        r.kind = o.kind;
        r.trainer = o.trainer;
        r.opponent = o.opponent;
        RUNS.put(p.getUUID(), r);
        if (r.kind == Kind.CHAMPION) {
            GymState.Player ps = GymState.get(p.getServer()).of(p.getUUID());
            r.game = 0;
            r.trainer = ps.championRuns * 3; // rotation offset through the leader decks
        }
        startGame(p);
    }

    /** /tcggym continue: starts the next game of a paused run now. */
    static void resume(ServerPlayer p) {
        Run r = RUNS.get(p.getUUID());
        if (r == null) { msg(p, "tcgshop.tcg_gym.no_run", ChatFormatting.GRAY); return; }
        if (r.playing) { msg(p, "tcgshop.challenge.playing", ChatFormatting.GRAY); return; }
        startGame(p);
    }

    /** /tcggym abandon: ends a paused run (a leader run counts as lost). */
    static void abandon(ServerPlayer p) {
        Run r = RUNS.get(p.getUUID());
        if (r == null) { msg(p, "tcgshop.tcg_gym.no_run", ChatFormatting.GRAY); return; }
        if (r.playing) { msg(p, "tcgshop.challenge.playing", ChatFormatting.RED); return; }
        RUNS.remove(p.getUUID());
        if (r.kind == Kind.LEADER && r.started) lost(p.getServer(), p.getUUID(), r);
        msg(p, "tcgshop.tcg_gym.abandoned", ChatFormatting.GRAY);
    }

    // ------------------------------------------------------------------ games

    private static void startGame(ServerPlayer p) {
        Run r = RUNS.get(p.getUUID());
        if (r == null || r.playing) return;
        GymLeaders.Leader l = GymLeaders.byType(r.type);
        if (l == null) { RUNS.remove(p.getUUID()); return; }
        GymConfig c = GymConfig.INSTANCE;
        String format, deck = null, script = null, name = r.opponent;
        int level;
        BlockPos table;
        switch (r.kind) {
            case TRAINER -> {
                format = l.format();
                level = c.trainerLevel;
                table = Gyms.tableFor(p, r.gymId, r.trainer + 1);
            }
            case LEADER -> {
                GymLeaders.Deck d = l.deckForGame(r.game);
                format = d.format();
                deck = d.id();
                script = "generic".equals(d.script()) ? null : d.script();
                level = c.leaderLevel;
                table = Gyms.tableFor(p, r.gymId, 0);
            }
            default -> { // CHAMPION: every leader deck in turn
                List<GymLeaders.Deck> all = GymLeaders.allDecks();
                GymLeaders.Deck d = all.get(Math.floorMod(r.trainer + r.game, all.size()));
                GymLeaders.Leader owner = GymLeaders.ownerOf(d.id());
                format = d.format();
                deck = d.id();
                script = "generic".equals(d.script()) ? null : d.script();
                level = c.leaderLevel;
                name = (owner == null ? l.name() : owner.name()) + " ★";
                table = Gyms.tableFor(p, r.gymId, 0);
            }
        }
        r.token = ++tokens;
        r.playing = true;
        r.nextAt = 0;
        int token = r.token;
        UUID who = p.getUUID();
        MinecraftServer server = p.getServer();
        if (r.kind != Kind.TRAINER)
            p.displayClientMessage(Component.translatable("tcgshop.tcg_gym.game", r.game + 1, Component.literal(name).withStyle(ChatFormatting.AQUA),
                    Component.translatable("tcgshop.ptcg.format." + format), r.wins, r.losses).withStyle(ChatFormatting.YELLOW), false);
        try {
            PtcgDuels.startAi(p, table, PtcgDuels.Mode.CHALLENGE, level, name, format, deck, script,
                    (winner, outcome) -> server.execute(() -> onGameEnd(server, who, token, winner, outcome)));
        } catch (RuntimeException ex) {
            TcgShop.LOGGER.warn("[gyms] could not start a game: {}", ex.toString());
            r.playing = false;
            p.displayClientMessage(continueHint(), false);
        }
    }

    private static void onGameEnd(MinecraftServer server, UUID who, int token, @Nullable UUID winner, int outcome) {
        Run r = RUNS.get(who);
        if (r == null || r.token != token) return;
        r.playing = false;
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        if (outcome == -2) { // never started (busy, engine loading, deck refused): the player was told why
            if (!r.started) RUNS.remove(who);
            else if (p != null) p.displayClientMessage(continueHint(), false);
            return;
        }
        r.started = true;
        if (outcome != 1) { // draw or aborted: replayed
            if (p != null) {
                msg(p, "tcgshop.challenge.replay", ChatFormatting.GRAY);
                r.nextAt = server.getTickCount() + NEXT_GAME_DELAY;
            } else drop(server, who, r); // 1.9.0: offline: a started leader run is lost (was a silent remove)
            return;
        }
        boolean won = who.equals(winner);
        if (won) r.wins++;
        else r.losses++;
        r.game++;
        int need = r.kind == Kind.TRAINER ? 1 : 2;
        if (r.wins >= need) {
            RUNS.remove(who);
            switch (r.kind) {
                case TRAINER -> trainerWon(server, who, r);
                case LEADER -> leaderWon(server, who, r.type);
                case CHAMPION -> championWon(server, who);
            }
        } else if (r.losses >= need) {
            RUNS.remove(who);
            lost(server, who, r);
        } else {
            if (p != null) {
                p.displayClientMessage(Component.translatable("tcgshop.challenge.score", r.wins, r.losses, 3)
                        .withStyle(won ? ChatFormatting.GREEN : ChatFormatting.GOLD), false);
                r.nextAt = server.getTickCount() + NEXT_GAME_DELAY;
            } else drop(server, who, r); // 1.9.0: offline: a started leader run is lost (was a silent remove)
        }
    }

    static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        if (now % 20 != 11) return;
        OFFERS.values().removeIf(o -> now - o.at > OFFER_TICKS);
        if (RUNS.isEmpty()) return;
        List<ServerPlayer> due = new java.util.ArrayList<>();
        for (Iterator<Map.Entry<UUID, Run>> it = RUNS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Run> e = it.next();
            Run r = e.getValue();
            if (r.playing || r.nextAt <= 0 || now < r.nextAt) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null) { // 1.9.0: offline: a started leader run is lost (was a silent remove)
                it.remove();
                if (r.kind == Kind.LEADER && r.started) lost(server, e.getKey(), r);
                continue;
            }
            r.nextAt = 0;
            due.add(p);
        }
        for (ServerPlayer p : due) startGame(p); // 1.9.0: outside the iteration (a hook may end the run right away)
    }

    private static Component continueHint() {
        Component next = Component.translatable("tcgshop.challenge.next_button").withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcggym continue")));
        return Component.translatable("tcgshop.challenge.paused").withStyle(ChatFormatting.GRAY).append(" [").append(next).append("]");
    }

    // ------------------------------------------------------------------ results and rewards

    private static void lost(MinecraftServer server, UUID who, Run r) {
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        if (r.kind == Kind.LEADER) {
            GymState st = GymState.get(server);
            st.of(who).retryUntil.put(r.type, System.currentTimeMillis() + GymConfig.INSTANCE.retryMinutes * 60_000L);
            st.setDirty();
        }
        if (p == null) return;
        p.displayClientMessage(Component.translatable("tcgshop.tcg_gym.lost", Component.literal(r.opponent)).withStyle(ChatFormatting.RED), false);
        p.playNotifySound(SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.8f, 0.8f);
        Gyms.say(p, r.gymId, r.kind == Kind.TRAINER ? r.trainer : -1, "won");
    }

    private static void trainerWon(MinecraftServer server, UUID who, Run r) {
        GymState st = GymState.get(server);
        GymState.Player ps = st.of(who);
        ps.beaten.add(r.gymId + "#" + r.trainer); // per gym instance: unlocks this gym's leader
        // 1.9.0: the prize is once per gym type and trainer slot (every copy of a gym used to pay again)
        boolean first = ps.beaten.add("prize:" + r.type + "#" + r.trainer);
        st.setDirty();
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        long prize = first ? GymConfig.INSTANCE.trainerPrize : 0;
        if (p == null) {
            if (prize > 0) ps.owed.add("money|" + prize + "|" + System.nanoTime());
            return;
        }
        if (prize > 0) CobbleDollarsBridge.add(p, prize);
        p.displayClientMessage(Component.translatable("tcgshop.tcg_gym.trainer_beaten", Component.literal(r.opponent).withStyle(ChatFormatting.AQUA),
                PriceService.format(prize)).withStyle(ChatFormatting.GREEN), false);
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.4f);
        Gyms.say(p, r.gymId, r.trainer, "lost");
        int left = Gyms.trainersLeft(ps, r.gymId);
        if (left == 0) msg(p, "tcgshop.tcg_gym.leader_ready", ChatFormatting.GOLD);
    }

    private static void leaderWon(MinecraftServer server, UUID who, String type) {
        GymState st = GymState.get(server);
        GymState.Player ps = st.of(who);
        ps.retryUntil.remove(type);
        boolean first = ps.badges.add(type);
        st.setDirty();
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        if (!first) return;
        if (p == null) { ps.owed.add("badge|" + type); return; }
        giveBadge(p, type, ps);
    }

    /** Badge item, advancements, sleeve, signature promo and the prize; announces it. */
    static void giveBadge(ServerPlayer p, String type, GymState.Player ps) {
        GymLeaders.Leader l = GymLeaders.byType(type);
        if (l == null) return;
        try {
            dev.tcgshop.partners.PartnerReactions.onTcgBadge(p, type, ps.badges.size()); // 2.3.0 (story phase 3)
        } catch (Throwable ignored) {
            // partners unavailable
        }
        MinecraftServer server = p.getServer();
        give(p, new ItemStack(GymItems.BADGES.get(type)));
        // 1.9.0: the first badge comes with the Badge Case (it had no other survival source)
        if (ps.badges.size() == 1) {
            give(p, new ItemStack(GymItems.BADGE_CASE));
            p.displayClientMessage(Component.translatable("tcgshop.tcg_gym.badge_case_given").withStyle(ChatFormatting.GOLD), false);
        }
        ItemStack promo = GymItems.signaturePromo(l);
        if (!promo.isEmpty()) give(p, promo);
        long prize = GymConfig.INSTANCE.leaderPrize;
        if (prize > 0) CobbleDollarsBridge.add(p, prize);
        Cosmetics.grant(p, "sleeve:tcg_gym_" + type);
        CardAdvancements.grant(p, "tcg_gym_first");
        CardAdvancements.grant(p, "tcg_gym_" + type);
        if (ps.badges.size() >= GymLeaders.ALL.size()) CardAdvancements.grant(p, "tcg_gym_all");
        MutableComponent badge = Component.translatable(l.badgeKey()).withStyle(ChatFormatting.GOLD);
        p.displayClientMessage(Component.translatable("tcgshop.tcg_gym.badge_won", Component.literal(l.name()).withStyle(ChatFormatting.AQUA), badge,
                PriceService.format(prize)).withStyle(ChatFormatting.GREEN), false);
        if (!promo.isEmpty()) p.displayClientMessage(Component.translatable("tcgshop.tcg_gym.promo_won", promo.getHoverName()).withStyle(ChatFormatting.LIGHT_PURPLE), false);
        p.displayClientMessage(Component.translatable("tcgshop.tcg_gym.badge_count", ps.badges.size(), GymLeaders.ALL.size()).withStyle(ChatFormatting.YELLOW), false);
        if (ps.badges.size() >= GymLeaders.ALL.size()) msg(p, "tcgshop.tcg_gym.champion_ready", ChatFormatting.LIGHT_PURPLE);
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.9f, 1f);
        PhoneMessages.send(server, p.getUUID(), Gyms.SENDER, Component.translatable("tcgshop.tcg_gym.msg.badge", badge), true);
        Cosmetics.check(p);
        Gyms.sendPhone(p);
    }

    private static void championWon(MinecraftServer server, UUID who) {
        GymState st = GymState.get(server);
        GymState.Player ps = st.of(who);
        boolean first = !ps.champion;
        ps.champion = true;
        ps.championRuns++;
        st.setDirty();
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        if (p == null) {
            if (first) ps.owed.add("champion");
            return;
        }
        if (first) giveChampion(p);
        else msg(p, "tcgshop.tcg_gym.champion_again", ChatFormatting.GOLD);
    }

    static void giveChampion(ServerPlayer p) {
        long prize = GymConfig.INSTANCE.championPrize;
        if (prize > 0) CobbleDollarsBridge.add(p, prize);
        Cosmetics.grant(p, "playmat:champion_of_champions");
        Cosmetics.grant(p, "phone_frame:champion_of_champions");
        CardAdvancements.grant(p, "tcg_gym_champion");
        p.displayClientMessage(Component.translatable("tcgshop.tcg_gym.champion_won", PriceService.format(prize)).withStyle(ChatFormatting.LIGHT_PURPLE), false);
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 0.8f);
        PhoneMessages.send(p.getServer(), p.getUUID(), Gyms.SENDER, Component.translatable("tcgshop.tcg_gym.msg.champion"), true);
        Cosmetics.check(p);
        Gyms.sendPhone(p);
    }

    /** Rewards earned while offline ("money|amount|nonce", "badge|type", "champion"). */
    static void payOwed(ServerPlayer p) {
        GymState st = GymState.get(p.getServer());
        GymState.Player ps = st.peek(p.getUUID());
        if (ps == null || ps.owed.isEmpty()) return;
        List<String> owed = List.copyOf(ps.owed);
        ps.owed.clear();
        st.setDirty();
        for (String o : owed) {
            String[] a = o.split("\\|");
            switch (a[0]) {
                case "money" -> { if (a.length > 1) CobbleDollarsBridge.add(p, Long.parseLong(a[1])); }
                case "badge" -> { if (a.length > 1) giveBadge(p, a[1], ps); }
                case "champion" -> giveChampion(p);
                default -> {}
            }
        }
    }

    private static void give(ServerPlayer p, ItemStack st) {
        if (st.isEmpty()) return;
        if (!p.getInventory().add(st)) p.drop(st, false);
    }

    static void msg(ServerPlayer p, String key, ChatFormatting c) {
        p.displayClientMessage(Component.translatable(key).withStyle(c), false);
    }
}
