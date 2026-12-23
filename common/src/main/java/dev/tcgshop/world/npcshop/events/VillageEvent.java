package dev.tcgshop.world.npcshop.events;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * 2.2.0: one competitive event of a village card shop (data + the pure rules the selftest checks).
 *
 * <p>Rotation: the Minecraft days are cut into windows of {@code everyDays}; in each window a shop rolls, from its own
 * seed and the window number only, whether it hosts an event, on which day of the window it starts, and its format.
 * The plan is therefore the same after a restart or a reload of the chunk, and no state is needed to know it.
 *
 * <p>Entrants: register (fee) → play round 1..3 (best of 1). A win moves on; a loss eliminates, unless the player buys
 * the one Last Chance re-entry (keeps the wins, replays the lost round). A match that never started refunds the fee
 * that paid for it. Money is paid once per player per event (by wins), when they are eliminated, take their prize,
 * become champion, or when the event ends.
 */
public final class VillageEvent {
    /** Match outcomes as seen by an entrant (PtcgDuels.startAi hook mapped). */
    public static final int WIN = 1, LOSS = 0, NO_RESULT = -1, NOT_STARTED = -2;
    public static final int ROUNDS = 3;

    // ------------------------------------------------------------------ rotation (pure)

    /** A shop's planned event for a window: id is unique per shop and window. Days are Minecraft days (dayTime / 24000). */
    public record Plan(String id, String format, long window, long startDay, long endDay) {}

    /** The event live on that day for this shop, or null. Deterministic in (shopId, seed, day, config). */
    @Nullable
    public static Plan plan(String shopId, long seed, long day, VillageEventsConfig c) {
        if (!c.enabled) return null;
        Plan p = windowPlan(shopId, seed, Math.floorDiv(day, (long) c.everyDays), c);
        return p != null && day >= p.startDay && day < p.endDay ? p : null;
    }

    /** The plan of a whole window (null = no event in it). The rolls are always drawn in the same order. */
    @Nullable
    public static Plan windowPlan(String shopId, long seed, long window, VillageEventsConfig c) {
        java.util.Random r = new java.util.Random(mix(seed, window));
        double roll = r.nextDouble();
        int span = Math.max(1, c.everyDays - c.durationDays + 1);
        int offset = r.nextInt(span);
        double fmt = r.nextDouble(), side = r.nextDouble();
        if (roll >= c.eventChance) return null;
        String format = fmt < c.expandedShare ? "expanded" : side < c.pocketShare ? "pocket" : "standard";
        long start = window * c.everyDays + offset;
        return new Plan(shopId + "@" + window, format, window, start, start + c.durationDays);
    }

    /** The next window (from the current one on) whose event has not ended yet, or null within 64 windows. */
    @Nullable
    public static Plan next(String shopId, long seed, long day, VillageEventsConfig c) {
        if (!c.enabled) return null;
        long w = Math.floorDiv(day, (long) c.everyDays);
        for (int i = 0; i < 64; i++) {
            Plan p = windowPlan(shopId, seed, w + i, c);
            if (p != null && p.endDay > day) return p;
        }
        return null;
    }

    static long mix(long seed, long window) {
        long z = seed * 0x9E3779B97F4A7C15L ^ (window + 0x632BE59BD9B4E019L) * 0xC2B2AE3D27D4EB4FL;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    // ------------------------------------------------------------------ data

    /** One opponent of the bracket: duelist name, the pool deck it plays ("" = picked by the engine), its label, AI level. */
    public record Opponent(String name, String deckId, String deckName, int level) {
        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("n", name);
            t.putString("d", deckId);
            t.putString("dn", deckName);
            t.putInt("l", level);
            return t;
        }

        static Opponent load(CompoundTag t) {
            return new Opponent(t.getString("n"), t.getString("d"), t.getString("dn"), t.getInt("l"));
        }
    }

    /** One player's run. pendingKind: what paid the match about to start (0 nothing, 1 the entry fee, 2 the Last Chance fee). */
    public static final class Entry {
        public int wins;
        public boolean lost, retried, paidOut, inMatch;
        public long paid, pendingFee, prize;
        public int pendingKind;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("w", wins);
            t.putBoolean("lo", lost);
            t.putBoolean("re", retried);
            t.putBoolean("po", paidOut);
            t.putLong("pa", paid);
            t.putLong("pr", prize);
            // inMatch / pendingFee are not saved: a match does not survive a restart (the round is replayed for free)
            return t;
        }

        static Entry load(CompoundTag t) {
            Entry e = new Entry();
            e.wins = Math.max(0, Math.min(ROUNDS, t.getInt("w")));
            e.lost = t.getBoolean("lo");
            e.retried = t.getBoolean("re");
            e.paidOut = t.getBoolean("po");
            e.paid = t.getLong("pa");
            e.prize = t.getLong("pr");
            return e;
        }

        /** Champion of the event. */
        public boolean champion() { return wins >= ROUNDS; }

        /** May still play a round now (registered, not eliminated, not paid, not champion, not in a match). */
        public boolean canPlay() { return !paidOut && !lost && !champion() && !inMatch; }

        /** May buy the Last Chance re-entry now. */
        public boolean canRetry(boolean lastChanceOn) { return lastChanceOn && lost && !retried && !paidOut && !inMatch && !champion(); }
    }

    public final String id, shopId, format;
    public final long window, startDay, endDay;
    /** Where the shop is (messages, distance checks): dimension id and anchor (BlockPos.asLong). */
    public String dim = "minecraft:overworld", nameKey = "";
    public long anchor;
    public boolean ended, announced;
    /** 2.2.0: the sign line was written for this event (so it is cleared once it ends). */
    public boolean signed;
    public final List<Opponent> opponents = new ArrayList<>(ROUNDS);
    public final Map<UUID, Entry> entrants = new LinkedHashMap<>();

    public VillageEvent(String id, String shopId, String format, long window, long startDay, long endDay) {
        this.id = id;
        this.shopId = shopId;
        this.format = format;
        this.window = window;
        this.startDay = startDay;
        this.endDay = endDay;
    }

    public static VillageEvent of(String shopId, Plan p) {
        return new VillageEvent(p.id(), shopId, p.format(), p.window(), p.startDay(), p.endDay());
    }

    @Nullable
    public Opponent opponent(int round) {
        return round >= 1 && round <= opponents.size() ? opponents.get(round - 1) : null;
    }

    /** Live on that day (not ended, inside its days). */
    public boolean live(long day) {
        return !ended && day >= startDay && day < endDay;
    }

    CompoundTag save() {
        CompoundTag c = new CompoundTag();
        c.putString("id", id);
        c.putString("shop", shopId);
        c.putString("fmt", format);
        c.putLong("win", window);
        c.putLong("start", startDay);
        c.putLong("end", endDay);
        c.putString("dim", dim);
        c.putString("name", nameKey);
        c.putLong("anchor", anchor);
        c.putBoolean("ended", ended);
        c.putBoolean("announced", announced);
        c.putBoolean("signed", signed);
        ListTag o = new ListTag();
        for (Opponent x : opponents) o.add(x.save());
        c.put("opp", o);
        CompoundTag en = new CompoundTag();
        for (Map.Entry<UUID, Entry> e : entrants.entrySet()) en.put(e.getKey().toString(), e.getValue().save());
        c.put("entrants", en);
        return c;
    }

    @Nullable
    static VillageEvent load(CompoundTag c) {
        String id = c.getString("id"), shop = c.getString("shop"), fmt = c.getString("fmt");
        if (id.isEmpty() || shop.isEmpty() || fmt.isEmpty()) return null;
        VillageEvent ev = new VillageEvent(id, shop, fmt, c.getLong("win"), c.getLong("start"), c.getLong("end"));
        ev.dim = c.contains("dim") ? c.getString("dim") : ev.dim;
        ev.nameKey = c.getString("name");
        ev.anchor = c.getLong("anchor");
        ev.ended = c.getBoolean("ended");
        ev.announced = c.getBoolean("announced");
        ev.signed = c.getBoolean("signed");
        ListTag o = c.getList("opp", Tag.TAG_COMPOUND);
        for (int i = 0; i < o.size(); i++) ev.opponents.add(Opponent.load(o.getCompound(i)));
        CompoundTag en = c.getCompound("entrants");
        for (String k : en.getAllKeys()) {
            try { ev.entrants.put(UUID.fromString(k), Entry.load(en.getCompound(k))); } catch (IllegalArgumentException ignored) {}
        }
        return ev;
    }

    // ------------------------------------------------------------------ entrant rules (pure; selftest)

    /** What a match result did to an entrant. refund = money to give back now; removeEntry = the registration is undone. */
    public enum Step { CONTINUE, CHAMPION, ELIMINATED, RETRY_OFFERED, REPLAY, REFUNDED, IGNORED }

    public record Result(Step step, long refund, boolean removeEntry) {}

    /** Registers a player (the caller charged the fee). Returns null when they already have an entry in this event. */
    @Nullable
    public Entry register(UUID player, long fee) {
        if (entrants.containsKey(player)) return null;
        Entry e = new Entry();
        e.paid = fee;
        e.pendingFee = fee;
        e.pendingKind = 1;
        entrants.put(player, e);
        return e;
    }

    /** Buys the Last Chance re-entry (the caller charged the fee). false = not allowed now. */
    public static boolean retry(Entry e, long fee, boolean lastChanceOn) {
        if (!e.canRetry(lastChanceOn)) return false;
        e.retried = true;
        e.lost = false;
        e.paid += fee;
        e.pendingFee = fee;
        e.pendingKind = 2;
        return true;
    }

    /** Applies a match outcome to an entrant (the match must have been started by them: inMatch). */
    public static Result apply(Entry e, int outcome, boolean lastChanceOn) {
        if (!e.inMatch || e.paidOut) return new Result(Step.IGNORED, 0, false);
        e.inMatch = false;
        long fee = e.pendingFee;
        int kind = e.pendingKind;
        e.pendingFee = 0;
        e.pendingKind = 0;
        switch (outcome) {
            case WIN -> {
                e.wins = Math.min(ROUNDS, e.wins + 1);
                return new Result(e.champion() ? Step.CHAMPION : Step.CONTINUE, 0, false);
            }
            case LOSS -> {
                e.lost = true;
                return new Result(e.canRetry(lastChanceOn) ? Step.RETRY_OFFERED : Step.ELIMINATED, 0, false);
            }
            case NOT_STARTED -> {
                if (kind == 1) {
                    e.paid -= fee;
                    return new Result(Step.REFUNDED, fee, e.wins == 0);
                }
                if (kind == 2) { // the Last Chance never started: give it back, the player is out again (and may buy it again)
                    e.paid -= fee;
                    e.retried = false;
                    e.lost = true;
                    return new Result(Step.REFUNDED, fee, false);
                }
                return new Result(Step.REPLAY, 0, false);
            }
            default -> { return new Result(Step.REPLAY, 0, false); } // draw / aborted after it started: replay the round for free
        }
    }

    /**
     * Pays an entrant once: marks them paid and returns the money prize for their wins (0 when they won nothing).
     * Returns -1 when they were already paid (never pay twice).
     */
    public static long settle(Entry e, String format, VillageEventsConfig c) {
        if (e.paidOut) return -1;
        e.paidOut = true;
        e.prize = c.prize(format, e.wins);
        return e.prize;
    }
}
