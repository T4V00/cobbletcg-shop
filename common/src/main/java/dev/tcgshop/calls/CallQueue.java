package dev.tcgshop.calls;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 2.2.0: one player's call line as a pure state machine (no Minecraft types, so the selftest drives it with a fake clock).
 * <ul>
 *   <li>At most one queued call; a higher priority replaces a lower one; the same script is never queued twice.</li>
 *   <li>2.2.0: progress / milestone calls are never lost: one that is replaced, or that arrives while an equal or higher
 *       call waits, goes to a small backlog (highest priority first, then oldest) and is queued as soon as the line's
 *       queued slot is free again. Only advice calls (priority 0) are simply dropped.</li>
 *   <li>A queued call rings when nothing rings, the player is not in a call, and the global cooldown has passed (priority
 *       2 milestones and player-placed calls ignore the cooldown).</li>
 *   <li>A ring that is not answered in time becomes a missed call; answering / declining / missing all count as "the last
 *       call" for the cooldown.</li>
 * </ul>
 */
public final class CallQueue {
    private CallQueue() {}

    public static final int ADVICE = 0, PROGRESS = 1, MILESTONE = 2;

    /** A call. direct = placed by the player (Calls app, call back). */
    public record Call(long id, String script, String prof, int priority, String[] args, boolean direct) {
        public Call {
            script = script == null ? "" : script;
            prof = prof == null ? "" : prof;
            args = args == null ? new String[0] : args.clone();
            for (int i = 0; i < args.length; i++) if (args[i] == null) args[i] = "";
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Call c && c.id == id && c.script.equals(script) && c.prof.equals(prof) && c.priority == priority
                    && c.direct == direct && Arrays.equals(c.args, args);
        }

        @Override
        public int hashCode() {
            return Long.hashCode(id) * 31 + script.hashCode();
        }
    }

    /** One player's line (runtime only). */
    public static final class Line {
        @Nullable Call queued;
        @Nullable Call ringing;
        long ringEndsMs;
        @Nullable Call active;
        long lastCallMs = Long.MIN_VALUE / 4;
        long lastDialMs = Long.MIN_VALUE / 4;
        /** 2.2.0: progress / milestone calls waiting behind the queued one (runtime only). */
        final List<Call> backlog = new ArrayList<>();

        public @Nullable Call queued() { return queued; }

        /** 2.2.0: a copy of the waiting progress / milestone calls, in the order they will be queued. */
        public List<Call> backlog() { return List.copyOf(backlog); }

        public @Nullable Call ringing() { return ringing; }

        public @Nullable Call active() { return active; }

        public long lastCallMs() { return lastCallMs; }

        public void lastCallMs(long v) { lastCallMs = v; }

        public boolean busy() { return ringing != null || active != null; }
    }

    /** 2.2.0: most calls kept waiting behind the queued one. */
    public static final int BACKLOG_MAX = 4;

    /**
     * Queues a call. False if the same script is already queued / ringing / active / waiting, or (advice only) a call of
     * equal or higher priority waits. 2.2.0: a progress / milestone call that cannot take the queued slot, or that is
     * pushed out of it, waits in the backlog instead of being lost (true is returned: it will ring).
     */
    public static boolean offer(Line l, Call c) {
        if (l == null || c == null || c.script().isEmpty()) return false;
        if (l.ringing != null && same(l.ringing, c)) return false;
        if (l.active != null && same(l.active, c)) return false;
        if (c.direct()) { // 2.4.1: the player calls first: the same call waiting to ring is not a reason to refuse
            l.backlog.removeIf(b -> same(b, c));
            if (l.queued != null && same(l.queued, c)) l.queued = null;
        }
        for (Call b : l.backlog) if (same(b, c)) return false;
        if (l.queued != null) {
            if (same(l.queued, c)) return false;
            boolean outranked = !c.direct() && l.queued.priority() >= c.priority();
            boolean ownCall = l.queued.direct() && !c.direct(); // the player's own call is never replaced by ours
            if (outranked || ownCall) return keep(l, c);
            if (!l.queued.direct()) keep(l, l.queued); // 2.2.0: the replaced call waits (advice is dropped)
        }
        l.queued = c;
        return true;
    }

    /** 2.4.1: the same call twice? Conversations share one script ("scene"), so theirs also compares who and which one. */
    static boolean same(Call a, Call b) {
        return a.script().equals(b.script()) && (!a.script().equals("scene") || Arrays.equals(a.args(), b.args()));
    }

    /** 2.2.0: puts a progress / milestone call into the backlog. False for advice / direct calls (not kept). */
    private static boolean keep(Line l, Call c) {
        if (c.direct() || c.priority() < PROGRESS) return false;
        if (l.backlog.size() >= BACKLOG_MAX) {
            Call low = null;
            for (Call b : l.backlog) if (low == null || b.priority() < low.priority()) low = b; // oldest of the lowest
            if (low == null || low.priority() > c.priority()) return false;
            if (low.priority() == c.priority()) return false; // full of equal calls: the newest one is the one dropped
            l.backlog.remove(low);
        }
        int at = l.backlog.size();
        for (int i = 0; i < l.backlog.size(); i++) {
            if (l.backlog.get(i).priority() < c.priority()) {
                at = i;
                break;
            }
        }
        l.backlog.add(at, c);
        return true;
    }

    /** 2.2.0: fills a free queued slot from the backlog. */
    private static void promote(Line l) {
        if (l.queued == null && !l.backlog.isEmpty()) l.queued = l.backlog.remove(0);
    }

    /** Whether the queued call may ring now. */
    public static boolean canRing(Line l, long nowMs, long cooldownMs) {
        if (l == null || l.queued == null || l.busy()) return false;
        Call q = l.queued;
        return q.direct() || q.priority() >= MILESTONE || nowMs - l.lastCallMs >= cooldownMs;
    }

    /** Moves the queued call to ringing; returns it (or null if there was none). */
    public static @Nullable Call startRing(Line l, long nowMs, long ringMs) {
        if (l == null || l.queued == null || l.busy()) return null;
        l.ringing = l.queued;
        l.queued = null;
        promote(l); // 2.2.0: the next waiting call takes the queued slot (it still waits for the ring / call to end)
        l.ringEndsMs = nowMs + Math.max(1, ringMs);
        return l.ringing;
    }

    /** A ring that ran out: returns the missed call and clears the ring (it counts as the last call). */
    public static @Nullable Call timeout(Line l, long nowMs) {
        if (l == null || l.ringing == null || nowMs < l.ringEndsMs) return null;
        Call c = l.ringing;
        l.ringing = null;
        l.lastCallMs = nowMs;
        return c;
    }

    /**
     * 2.4.0 (silent mode): the queued call is over without ringing: returned as if it had rung and been missed (it counts
     * as the last call), and the next waiting one takes its place. Null if nothing is queued or the line is busy; the
     * player's own calls are never silenced.
     */
    public static @Nullable Call silence(Line l, long nowMs) {
        if (l == null || l.queued == null || l.busy() || l.queued.direct()) return null;
        Call c = l.queued;
        l.queued = null;
        promote(l);
        l.lastCallMs = nowMs;
        return c;
    }

    /** The player answered the ringing call with that id; returns it (now active) or null. */
    public static @Nullable Call answer(Line l, long id, long nowMs) {
        if (l == null || l.ringing == null || l.ringing.id() != id) return null;
        Call c = l.ringing;
        l.ringing = null;
        l.active = c;
        l.lastCallMs = nowMs;
        return c;
    }

    /** The player declined the ringing call with that id; returns it or null. */
    public static @Nullable Call decline(Line l, long id, long nowMs) {
        if (l == null || l.ringing == null || l.ringing.id() != id) return null;
        Call c = l.ringing;
        l.ringing = null;
        l.lastCallMs = nowMs;
        return c;
    }

    /** The active call ended; returns it or null. */
    public static @Nullable Call hangup(Line l, long id, long nowMs) {
        if (l == null || l.active == null || l.active.id() != id) return null;
        Call c = l.active;
        l.active = null;
        l.lastCallMs = nowMs;
        return c;
    }

    /** Drops everything (phone gone, logout, calls disabled). Returns the ringing call, if any. */
    public static @Nullable Call clear(Line l) {
        if (l == null) return null;
        Call r = l.ringing;
        l.ringing = null;
        l.queued = null;
        l.backlog.clear();
        l.active = null;
        return r;
    }

    /** 2.4.1: a call the player placed and closed before it connected: the line is free again at once. */
    public static boolean cancelDial(Line l, long id) {
        if (l == null || l.ringing == null || !l.ringing.direct() || l.ringing.id() != id) return false;
        l.ringing = null;
        l.lastDialMs = Long.MIN_VALUE / 4;
        return true;
    }

    /** 2.4.1: ms until the player may place a call again (0 = now). */
    public static long dialWait(Line l, long nowMs, long cooldownMs) {
        return l == null ? 0 : Math.max(0, cooldownMs - (nowMs - l.lastDialMs));
    }

    /** 2.4.1: a placed call that never went out does not count for the cooldown. */
    public static void undoDial(Line l) {
        if (l != null) l.lastDialMs = Long.MIN_VALUE / 4;
    }

    /** Player-placed calls: true (and the clock is stamped) if the dial cooldown has passed. */
    public static boolean tryDial(Line l, long nowMs, long cooldownMs) {
        if (l == null || l.busy()) return false;
        if (nowMs - l.lastDialMs < cooldownMs) return false;
        l.lastDialMs = nowMs;
        return true;
    }
}
