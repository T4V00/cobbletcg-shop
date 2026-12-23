package dev.tcgshop.lategame.highroller;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.LifeConfig;
import dev.tcgshop.lategame.compete.CompeteHub;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.life.LifeState;
import dev.tcgshop.lategame.membership.Membership;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 1.3 (C6 item 28) the server-wide lottery of the high-roller room. One draw every lotteryDays phone days. Tickets cost
 * lotteryTicket (at most lotteryMaxTickets per player per draw, high-roller room unlocked); active VIP members get
 * free tickets when a draw opens or when their membership starts (Membership.lotteryTickets). Jackpot = lotterySeed +
 * lotteryPotShare of the ticket money + what rolled over. At the draw one ticket wins among all players' tickets and
 * lotteryNpcTickets NPC tickets: a player wins the whole jackpot (paid at once, or on their next join while offline,
 * announced to the entrants of the draw only since 2.1.1); an NPC ticket rolls the jackpot over to the next draw. Turning the lottery off refunds the
 * paid tickets of the running draw. Save: LifeState (lottery fields).
 */
public final class Lottery {
    private Lottery() {}

    private static LifeConfig c() {
        return LifeConfig.INSTANCE;
    }

    public static int tickets(MinecraftServer s, UUID player) {
        Integer n = LifeState.get(s).tickets.get(player);
        return n == null ? 0 : n;
    }

    /** Buys n tickets (the caller checked the high-roller unlock). */
    static void buy(ServerPlayer p, int n, long seenPrice) {
        MinecraftServer s = p.getServer();
        String title = HighRoller.TITLE;
        if (!c().lotteryEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            return;
        }
        LifeState st = LifeState.get(s);
        if (st.drawNo <= 0) open(s, st);
        int have = tickets(s, p.getUUID());
        n = Math.min(n, c().lotteryMaxTickets - have);
        if (n <= 0) {
            PhoneApps.notice(p, "error", title, "tcgshop.lottery.err.max", c().lotteryMaxTickets);
            return;
        }
        if (seenPrice != c().lotteryTicket) {
            PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(c().lotteryTicket));
            return;
        }
        long cost = c().lotteryTicket * n;
        if (!EmpireKit.charge(p, cost, title)) return;
        st.tickets.merge(p.getUUID(), n, Integer::sum);
        st.paidTickets.merge(p.getUUID(), n, Integer::sum);
        st.pot = EmpireKit.sat(st.pot, EmpireKit.mul(cost, c().lotteryPotShare));
        st.setDirty();
        PhoneApps.notice(p, "success", title, "tcgshop.lottery.bought", n, PriceService.format(cost), have + n);
    }

    /** Gives the member's free tickets of the running draw once. */
    public static void giveFree(MinecraftServer s, UUID player) {
        if (!c().lotteryEnabled) return;
        LifeState st = LifeState.get(s);
        if (st.drawNo <= 0 || st.freeGiven.contains(player)) return;
        int free = Membership.lotteryTickets(s, player);
        if (free <= 0) return;
        int n = Math.min(free, c().lotteryMaxTickets - tickets(s, player));
        st.freeGiven.add(player);
        if (n > 0) st.tickets.merge(player, n, Integer::sum);
        st.setDirty();
    }

    private static void open(MinecraftServer s, LifeState st) {
        st.drawNo++;
        st.drawDay = EmpireKit.today(s) + c().lotteryDays;
        st.tickets.clear();
        st.paidTickets.clear();
        st.freeGiven.clear();
        st.pot = EmpireKit.sat(st.pot, c().lotterySeed);
        st.setDirty();
        Empire.forEachUnlocked(s, Membership.ID, (u, d) -> giveFree(s, u));
    }

    /** LifeHub, every 10 s: opens the first draw, draws when its day comes, refunds when turned off. */
    public static void process(MinecraftServer s) {
        LifeState st = LifeState.get(s);
        if (!c().lotteryEnabled) {
            if (st.tickets.isEmpty() && st.paidTickets.isEmpty()) return;
            for (Map.Entry<UUID, Integer> e : new ArrayList<>(st.paidTickets.entrySet()))
                CompeteHub.payout(s, e.getKey(), c().lotteryTicket * e.getValue(), HighRoller.TITLE, "tcgshop.lottery.refunded", e.getValue(),
                        PriceService.format(c().lotteryTicket * e.getValue()));
            st.tickets.clear();
            st.paidTickets.clear();
            st.freeGiven.clear();
            st.drawNo = 0;
            st.pot = 0;
            st.setDirty();
            return;
        }
        if (st.drawNo <= 0) {
            st.pot = 0;
            open(s, st);
            return;
        }
        if (EmpireKit.today(s) < st.drawDay) return;
        draw(s, st);
    }

    private static void draw(MinecraftServer s, LifeState st) {
        long players = 0;
        for (int n : st.tickets.values()) players += n;
        long total = players + c().lotteryNpcTickets;
        long pot = st.pot;
        st.lastNo = st.drawNo;
        st.lastAmount = pot;
        UUID winner = null;
        if (total > 0) {
            long r = (long) (new Random(s.overworld().getSeed() ^ st.drawNo * 0x9E3779B97F4A7C15L ^ System.nanoTime()).nextDouble() * total);
            for (Map.Entry<UUID, Integer> e : st.tickets.entrySet()) {
                if (r < e.getValue()) {
                    winner = e.getKey();
                    break;
                }
                r -= e.getValue();
            }
        }
        if (winner != null) {
            ServerPlayer wp = s.getPlayerList().getPlayer(winner);
            String name = wp != null ? wp.getGameProfile().getName() : s.getProfileCache() != null
                    ? s.getProfileCache().get(winner).map(com.mojang.authlib.GameProfile::getName).orElse("?") : "?";
            st.lastWinner = name;
            CompeteHub.payout(s, winner, pot, HighRoller.TITLE, "tcgshop.lottery.won", st.drawNo, PriceService.format(pot));
            // 2.1.1: only the entrants of this draw hear the result (was a server-wide broadcast)
            tellEntrants(s, recipients(st.tickets, winner),
                    Component.translatable("tcgshop.lottery.announce_win", name, PriceService.format(pot), st.drawNo).withStyle(ChatFormatting.GOLD));
            st.pot = 0;
            TcgShop.LOGGER.info("[lottery] draw {}: {} won {}", st.drawNo, name, pot);
        } else {
            st.lastWinner = "";
            // 2.1.1: only the entrants of this draw hear the roll-over (was a server-wide broadcast)
            tellEntrants(s, recipients(st.tickets, null),
                    Component.translatable("tcgshop.lottery.announce_roll", st.drawNo, PriceService.format(pot)).withStyle(ChatFormatting.YELLOW));
            TcgShop.LOGGER.info("[lottery] draw {}: an NPC ticket won, {} rolls over", st.drawNo, pot);
        }
        for (UUID u : st.tickets.keySet())
            if (!u.equals(winner)) CompeteHub.tell(s, u, "info", HighRoller.TITLE, "tcgshop.lottery.lost", st.drawNo, st.tickets.get(u));
        open(s, st);
    }

    /**
     * 2.1.1: who hears a draw's announcement: every player holding at least one ticket of that draw, plus the winner
     * (null = an NPC ticket won). Pure, so the selftest can check it. Non-entrants get nothing; they still see the
     * running draw and the last result when they open the lottery tab of the high-roller panel.
     */
    public static java.util.Set<UUID> recipients(Map<UUID, Integer> tickets, @org.jetbrains.annotations.Nullable UUID winner) {
        java.util.Set<UUID> out = new java.util.LinkedHashSet<>();
        for (Map.Entry<UUID, Integer> e : tickets.entrySet())
            if (e.getKey() != null && e.getValue() != null && e.getValue() > 0) out.add(e.getKey());
        if (winner != null) out.add(winner);
        return out;
    }

    /** 2.1.1: sends a draw announcement to the online entrants only (replaces EmpireKit.broadcast). */
    private static void tellEntrants(MinecraftServer s, java.util.Set<UUID> to, Component msg) {
        for (UUID u : to) {
            ServerPlayer p = s.getPlayerList().getPlayer(u);
            if (p != null) p.sendSystemMessage(msg);
        }
    }

    /** 2.1.1: selftest "lottery_recipients" (pure): only ticket holders + the winner get draw messages. */
    public static String selfTestRecipients() {
        UUID a = new UUID(0, 1), b = new UUID(0, 2), c = new UUID(0, 3), w = new UUID(0, 4);
        Map<UUID, Integer> t = new java.util.HashMap<>();
        t.put(a, 3);
        t.put(b, 0); // zero tickets = not entered
        t.put(c, 1);
        java.util.Set<UUID> r = recipients(t, null);
        if (!r.equals(java.util.Set.of(a, c))) throw new IllegalStateException("roll-over recipients " + r);
        r = recipients(t, a);
        if (!r.equals(java.util.Set.of(a, c))) throw new IllegalStateException("winner among entrants " + r);
        r = recipients(t, w); // defensive: a winner always hears it
        if (!r.equals(java.util.Set.of(a, c, w))) throw new IllegalStateException("winner added " + r);
        if (!recipients(new java.util.HashMap<>(), null).isEmpty()) throw new IllegalStateException("empty draw must reach nobody");
        return "entrants-only OK (4 cases)";
    }

    static void write(MinecraftServer s, UUID player, CompoundTag out) {
        LifeState st = LifeState.get(s);
        CompoundTag l = new CompoundTag();
        l.putBoolean("on", c().lotteryEnabled);
        l.putInt("no", st.drawNo);
        l.putLong("day", st.drawDay);
        l.putLong("today", EmpireKit.today(s));
        l.putLong("pot", st.pot);
        long sold = 0;
        for (int n : st.tickets.values()) sold += n;
        l.putLong("sold", sold);
        l.putInt("npc", c().lotteryNpcTickets);
        l.putInt("mine", tickets(s, player));
        l.putInt("max", c().lotteryMaxTickets);
        l.putLong("ticket", c().lotteryTicket);
        l.putLong("share", Math.round(c().lotteryPotShare * 100));
        l.putInt("lastNo", st.lastNo);
        l.putString("lastWinner", st.lastWinner);
        l.putLong("lastAmount", st.lastAmount);
        out.put("lottery", l);
    }
}
