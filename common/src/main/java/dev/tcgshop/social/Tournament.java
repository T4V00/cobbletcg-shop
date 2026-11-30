package dev.tcgshop.social;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.2 phone tournament: data, bracket and escrow math (no players, no world: the server side is {@link Tournaments}).
 *
 * <ul>
 *   <li>OPEN: the host's prize (money or one card) is already in escrow; players join by paying {@link #fee}, which is
 *       held too ({@link Seat#paid}).</li>
 *   <li>RUNNING: the seats are filled with AI duelists up to {@link #size} and shuffled into a single-elimination
 *       bracket. {@link #rounds} holds the seats still in at the start of each round; {@link #duels} the matches of the
 *       current round (seats 2k and 2k+1).</li>
 *   <li>FINISHED: {@link #settle} pays the prize to the winner and the host's share of the fees; the rest of the fees is
 *       the house cut. An AI winner sends the prize back to the host, but then the host gets no fee share: that share is
 *       refunded to the entrants who paid (so hosting a hard tournament against a champion AI is not free profit). CANCELLED: {@link #refund} gives every fee back and
 *       returns the prize. Either way the money that leaves escrow is exactly the money that entered it.</li>
 * </ul>
 */
public final class Tournament {
    public enum State { OPEN, RUNNING, FINISHED, CANCELLED }

    public static final String[] DIFFICULTIES = {"easy", "medium", "hard"};
    public static final int[] SIZES = {4, 8};

    /** Duel status. */
    public static final int WAITING = 0, PLAYING = 1, DONE = 2;

    public static final class Seat {
        @Nullable public UUID player; // null = AI duelist
        public String name = "";
        public int aiLevel;
        /** Entry fee held in escrow for this seat (0 for the host and the AI). */
        public long paid;

        public boolean ai() { return player == null; }

        static Seat human(UUID u, String name, long paid) {
            Seat s = new Seat();
            s.player = u;
            s.name = name;
            s.paid = paid;
            return s;
        }

        static Seat bot(String name, int level) {
            Seat s = new Seat();
            s.name = name;
            s.aiLevel = level;
            return s;
        }

        CompoundTag write() {
            CompoundTag c = new CompoundTag();
            if (player != null) c.putUUID("u", player);
            c.putString("n", name);
            c.putInt("l", aiLevel);
            c.putLong("p", paid);
            return c;
        }

        static Seat read(CompoundTag c) {
            Seat s = new Seat();
            if (c.hasUUID("u")) s.player = c.getUUID("u");
            s.name = c.getString("n");
            s.aiLevel = c.getInt("l");
            s.paid = c.getLong("p");
            return s;
        }
    }

    /** One match of the current round. */
    public static final class Duel {
        public int a, b;
        public int winner = -1;
        public int status = WAITING;
        public boolean readyA, readyB, walkover;
        /** Game time: last moment to start it (players), or when an AI-vs-AI duel is decided. */
        public long deadline;
        public long playingSince;
        /** Draws / aborted games so far; the attempt number guards against late results of an older game. */
        public int retries, attempt;
        /** The players were told their match is ready. */
        public boolean notified;

        CompoundTag write() {
            CompoundTag c = new CompoundTag();
            c.putInt("a", a);
            c.putInt("b", b);
            c.putInt("w", winner);
            c.putInt("s", status);
            c.putBoolean("ra", readyA);
            c.putBoolean("rb", readyB);
            c.putBoolean("wo", walkover);
            c.putLong("d", deadline);
            c.putInt("r", retries);
            return c;
        }

        static Duel read(CompoundTag c) {
            Duel d = new Duel();
            d.a = c.getInt("a");
            d.b = c.getInt("b");
            d.winner = c.getInt("w");
            d.status = c.getInt("s");
            d.readyA = c.getBoolean("ra");
            d.readyB = c.getBoolean("rb");
            d.walkover = c.getBoolean("wo");
            d.deadline = c.getLong("d");
            d.retries = c.getInt("r");
            return d;
        }
    }

    public int id;
    public UUID host;
    public String hostName = "";
    public int difficulty;
    public int size = 4;
    public boolean cardPrize;
    public long prizeMoney;
    public ItemStack prizeCard = ItemStack.EMPTY;
    /** Money prize, or the card's market value when it was put up (drives the fee). */
    public long prizeValue;
    public long fee;
    public State state = State.OPEN;
    /** Game time: registration end (OPEN) / when it ended (FINISHED, CANCELLED). */
    public long deadline, endedAt;
    public final List<Seat> seats = new ArrayList<>();
    public final List<int[]> rounds = new ArrayList<>();
    public final List<Duel> duels = new ArrayList<>();
    public int winner = -1;
    /** Why it was cancelled (translation key), for the app. */
    public String cancelReason = "";
    /** The card prize already left escrow (paid or returned); the stack stays only to show it. */
    public boolean released;

    // ------------------------------------------------------------------ math

    /** Entry fee per seat: prize value x rate[difficulty] x 4 / seats, clamped to [min, max]. */
    public static long fee(long prizeValue, int difficulty, int size, double[] rates, long min, long max) {
        int d = Math.max(0, Math.min(rates.length - 1, difficulty));
        double raw = Math.max(0, prizeValue) * rates[d] * 4.0 / Math.max(2, size);
        long f = Math.round(Math.min(raw, 9.0e15));
        return Math.max(min, Math.min(max, f));
    }

    /** Fees held in escrow. */
    public long feesHeld() {
        long s = 0;
        for (Seat x : seats) s += x.paid;
        return s;
    }

    public int humans() {
        int n = 0;
        for (Seat s : seats) if (!s.ai()) n++;
        return n;
    }

    /** Seat index of that player, or -1. */
    public int seatOf(UUID u) {
        for (int i = 0; i < seats.size(); i++) if (u.equals(seats.get(i).player)) return i;
        return -1;
    }

    public boolean active() { return state == State.OPEN || state == State.RUNNING; }

    /**
     * Where the escrow goes. money: player -> amount (several entries add up); cardTo: who gets the card prize (null =
     * no card); house: the fee cut that leaves the economy.
     */
    public record Settlement(Map<UUID, Long> money, @Nullable UUID cardTo, long house) {
        public long paidOut() {
            long s = 0;
            for (long v : money.values()) s += v;
            return s;
        }
    }

    /**
     * Escrow at the end. A player won: the prize to them and floor(fees x hostShare) to the host. An AI won: the prize
     * back to the host and, instead of the host's share, each entrant gets floor(their fee x hostShare) back. The rest
     * of the fees is the house cut either way.
     */
    public Settlement settle(double hostShare) {
        Map<UUID, Long> out = new LinkedHashMap<>();
        double share = Math.max(0, Math.min(1, hostShare));
        long fees = feesHeld(), shared = 0;
        boolean humanWon = winner >= 0 && winner < seats.size() && !seats.get(winner).ai();
        if (humanWon) {
            shared = (long) Math.floor(fees * share);
            if (shared > 0) out.merge(host, shared, Long::sum);
        } else {
            for (Seat x : seats) {
                long back = x.player == null || x.paid <= 0 ? 0 : (long) Math.floor(x.paid * share);
                if (back <= 0) continue;
                out.merge(x.player, back, Long::sum);
                shared += back;
            }
        }
        UUID prizeTo = humanWon ? seats.get(winner).player : host;
        if (!cardPrize && prizeMoney > 0) out.merge(prizeTo, prizeMoney, Long::sum);
        return new Settlement(out, cardPrize && !prizeCard.isEmpty() && !released ? prizeTo : null, fees - shared);
    }

    /** Escrow on a cancel: every fee back to whoever paid it and the prize back to the host. */
    public Settlement refund() {
        Map<UUID, Long> out = new LinkedHashMap<>();
        for (Seat s : seats) if (s.player != null && s.paid > 0) out.merge(s.player, s.paid, Long::sum);
        if (!cardPrize && prizeMoney > 0) out.merge(host, prizeMoney, Long::sum);
        return new Settlement(out, cardPrize && !prizeCard.isEmpty() && !released ? host : null, 0);
    }

    /** Money in escrow (what any settlement must hand out, house cut included). */
    public long escrowMoney() {
        return feesHeld() + (cardPrize ? 0 : prizeMoney);
    }

    // ------------------------------------------------------------------ bracket

    /** AI level of a seat for the current round (hard tournaments: champion level in the final). */
    public int aiLevelFor(int seat, boolean hardFinalChampion) {
        Seat s = seats.get(seat);
        boolean fin = !rounds.isEmpty() && rounds.get(rounds.size() - 1).length == 2;
        return fin && hardFinalChampion && difficulty == 2 ? 3 : s.aiLevel;
    }

    /** Fills the empty seats with AI duelists, shuffles and opens round 1. */
    public void begin(Random rnd, List<String> aiNames, int aiLevel, long now, int startTicks, int aiTicks) {
        List<String> names = new ArrayList<>(aiNames);
        Collections.shuffle(names, rnd);
        int k = 0;
        while (seats.size() < size) {
            String n = names.isEmpty() ? "AI " + (k + 1) : names.get(k % names.size());
            seats.add(Seat.bot(n, aiLevel));
            k++;
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < seats.size(); i++) order.add(i);
        Collections.shuffle(order, rnd);
        int[] r = new int[order.size()];
        for (int i = 0; i < r.length; i++) r[i] = order.get(i);
        rounds.clear();
        rounds.add(r);
        state = State.RUNNING;
        makeDuels(now, startTicks, aiTicks);
    }

    private void makeDuels(long now, int startTicks, int aiTicks) {
        duels.clear();
        int[] r = rounds.get(rounds.size() - 1);
        for (int i = 0; i + 1 < r.length; i += 2) {
            Duel d = new Duel();
            d.a = r[i];
            d.b = r[i + 1];
            boolean bots = seats.get(d.a).ai() && seats.get(d.b).ai();
            d.deadline = now + (bots ? aiTicks : startTicks);
            duels.add(d);
        }
    }

    public void decide(Duel d, int winnerSeat, boolean walkover) {
        if (d.status == DONE || (winnerSeat != d.a && winnerSeat != d.b)) return;
        d.winner = winnerSeat;
        d.status = DONE;
        d.walkover = walkover;
    }

    public boolean roundDone() {
        if (duels.isEmpty()) return false;
        for (Duel d : duels) if (d.status != DONE) return false;
        return true;
    }

    /** After a finished round: the next one, or the champion. true = the tournament just finished. */
    public boolean advance(long now, int startTicks, int aiTicks) {
        if (!roundDone()) return false;
        int[] next = new int[duels.size()];
        for (int i = 0; i < duels.size(); i++) next[i] = duels.get(i).winner;
        if (next.length == 1) {
            winner = next[0];
            rounds.add(next);
            duels.clear();
            state = State.FINISHED;
            endedAt = now;
            return true;
        }
        rounds.add(next);
        makeDuels(now, startTicks, aiTicks);
        return false;
    }

    /** Index in {@link #duels} of that player's unfinished duel, or -1. */
    public int duelOf(UUID u) {
        int s = seatOf(u);
        if (s < 0 || state != State.RUNNING) return -1;
        for (int i = 0; i < duels.size(); i++) {
            Duel d = duels.get(i);
            if (d.status != DONE && (d.a == s || d.b == s)) return i;
        }
        return -1;
    }

    public int totalRounds() {
        return Integer.numberOfTrailingZeros(Integer.highestOneBit(Math.max(2, size)));
    }

    // ------------------------------------------------------------------ save

    public CompoundTag write(HolderLookup.Provider lookup) {
        CompoundTag c = new CompoundTag();
        c.putInt("id", id);
        c.putUUID("host", host);
        c.putString("hn", hostName);
        c.putInt("diff", difficulty);
        c.putInt("size", size);
        c.putBoolean("card", cardPrize);
        c.putLong("money", prizeMoney);
        if (!prizeCard.isEmpty()) c.put("item", prizeCard.save(lookup));
        c.putLong("value", prizeValue);
        c.putLong("fee", fee);
        c.putString("state", state.name());
        c.putLong("dl", deadline);
        c.putLong("end", endedAt);
        c.putInt("win", winner);
        c.putString("why", cancelReason);
        c.putBoolean("rel", released);
        ListTag s = new ListTag();
        for (Seat x : seats) s.add(x.write());
        c.put("seats", s);
        ListTag r = new ListTag();
        for (int[] x : rounds) r.add(new IntArrayTag(x));
        c.put("rounds", r);
        ListTag d = new ListTag();
        for (Duel x : duels) d.add(x.write());
        c.put("duels", d);
        return c;
    }

    public static Tournament read(CompoundTag c, HolderLookup.Provider lookup) {
        Tournament t = new Tournament();
        t.id = c.getInt("id");
        t.host = c.hasUUID("host") ? c.getUUID("host") : new UUID(0, 0);
        t.hostName = c.getString("hn");
        t.difficulty = c.getInt("diff");
        t.size = c.getInt("size");
        t.cardPrize = c.getBoolean("card");
        t.prizeMoney = c.getLong("money");
        if (c.contains("item", Tag.TAG_COMPOUND)) t.prizeCard = ItemStack.parseOptional(lookup, c.getCompound("item"));
        t.prizeValue = c.getLong("value");
        t.fee = c.getLong("fee");
        try { t.state = State.valueOf(c.getString("state")); } catch (IllegalArgumentException e) { t.state = State.CANCELLED; }
        t.deadline = c.getLong("dl");
        t.endedAt = c.getLong("end");
        t.winner = c.getInt("win");
        t.cancelReason = c.getString("why");
        t.released = c.getBoolean("rel");
        ListTag s = c.getList("seats", Tag.TAG_COMPOUND);
        for (int i = 0; i < s.size(); i++) t.seats.add(Seat.read(s.getCompound(i)));
        ListTag r = c.getList("rounds", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < r.size(); i++) t.rounds.add(r.getIntArray(i));
        ListTag d = c.getList("duels", Tag.TAG_COMPOUND);
        for (int i = 0; i < d.size(); i++) t.duels.add(Duel.read(d.getCompound(i)));
        return t;
    }
}
