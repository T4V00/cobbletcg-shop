package dev.tcgshop.world.build;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.luxury.LuxuryConfig;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

/**
 * 1.9.0: a tick-budgeted build queue shared by every code-built structure (the mansion, the prefab shops). Pulled out of
 * MansionBuilder: one job runs at a time (FIFO), each tick it gets at most {@link Budget#maxSets} block sets and a
 * 10 / 6 / 3 ms time budget depending on how loaded the server already is, and its box's chunks are kept loaded with a
 * {@code tcgshop_build} ticket while it runs. A step that throws counts as a failed attempt: the job is told to
 * {@link Job#retry()} (start over, skipping what is already right) and goes to the back of the queue, until
 * {@link Job#maxAttempts()} failures, then it is finished with {@code ok = false}. The queue lives in memory only:
 * each owner persists its own records and re-submits unfinished jobs when the server starts.
 */
public final class TickBuilder {
    private TickBuilder() {}

    /** One build. step() does one tick of work within the budget; true = done. */
    public interface Job {
        String id();

        ServerLevel world();

        /** World box of the build (chunk tickets, overlap checks). */
        AABB box();

        /** One tick of work. true = finished. Throwing = a failed attempt. */
        boolean step(Budget b);

        /** Called once when the job leaves the queue for good (done, or given up after maxAttempts failures). */
        void finish(boolean ok);

        /** Failures of this submission after which the job is given up. */
        default int maxAttempts() { return 5; }

        /** After a failure, before the job is queued again: reset the job's cursors (it starts over). */
        default void retry() {}
    }

    /** Per-tick budget: at most maxSets block sets, and stop when System.nanoTime() passes deadlineNanos. */
    public record Budget(int maxSets, long deadlineNanos) {
        public boolean timeUp() {
            return System.nanoTime() > deadlineNanos;
        }
    }

    private static final TicketType<ChunkPos> TICKET = TicketType.create("tcgshop_build", Comparator.comparingLong(ChunkPos::toLong));
    /** Time budget per tick with the server idle / busy / very busy (the mansion's numbers). */
    private static final long NANOS_IDLE = 10_000_000L, NANOS_BUSY = 6_000_000L, NANOS_LAGGING = 3_000_000L;

    private static final class Entry {
        final Job job;
        final List<ChunkPos> chunks = new ArrayList<>();
        boolean ticketed;
        int failures;

        Entry(Job job) {
            this.job = job;
        }
    }

    private static final List<Entry> QUEUE = new ArrayList<>();
    private static boolean registered;

    /** TICK_END + STOPPING. Idempotent (PrefabShops and MansionService both call it). */
    public static synchronized void register() {
        if (registered) return;
        registered = true;
        ServerEvents.TICK_END.register(TickBuilder::tick);
        ServerEvents.STOPPING.register(server -> {
            // the chunk tickets go away with the server; owners resume from their saved records on the next start
            QUEUE.clear();
        });
    }

    /** Adds a job at the end of the queue (a job with the same id already queued is replaced). */
    public static void submit(Job job) {
        cancel(job.id());
        QUEUE.add(new Entry(job));
    }

    public static boolean running(String id) {
        for (Entry e : QUEUE) if (e.job.id().equals(id)) return true;
        return false;
    }

    /** Removes that job from the queue (without calling finish). false if it was not queued. */
    public static boolean cancel(String id) {
        boolean any = false;
        for (Iterator<Entry> it = QUEUE.iterator(); it.hasNext(); ) {
            Entry e = it.next();
            if (!e.job.id().equals(id)) continue;
            it.remove();
            release(e);
            any = true;
        }
        return any;
    }

    public static int queued() {
        return QUEUE.size();
    }

    /** Is there a queued build in that world whose box intersects this one? */
    public static boolean overlapsJob(ServerLevel w, AABB box) {
        for (Entry e : QUEUE) if (e.job.world() == w && e.job.box().intersects(box)) return true;
        return false;
    }

    /** This tick's time budget: smaller the more loaded the server already is (average of the last ticks). */
    public static long budgetNanos(MinecraftServer server) {
        long avg;
        try {
            avg = server.getAverageTickTimeNanos();
        } catch (Throwable t) {
            return NANOS_BUSY;
        }
        if (avg > 40_000_000L) return NANOS_LAGGING;
        if (avg > 25_000_000L) return NANOS_BUSY;
        return NANOS_IDLE;
    }

    private static void tick(MinecraftServer server) {
        if (QUEUE.isEmpty()) return;
        Entry e = QUEUE.get(0);
        Job job = e.job;
        boolean done;
        try {
            ensureTickets(e);
            // 1.9.0: one block cap for every builder (the mansion's existing setting)
            Budget b = new Budget(Math.max(1, LuxuryConfig.INSTANCE.mansionBlocksPerTick), System.nanoTime() + budgetNanos(server));
            done = job.step(b);
        } catch (Throwable t) {
            TcgShop.LOGGER.error("[build] job {} failed", job.id(), t);
            failed(e);
            return;
        }
        if (done) end(e, true);
    }

    private static void failed(Entry e) {
        e.failures++;
        if (e.failures >= e.job.maxAttempts()) {
            end(e, false);
            return;
        }
        QUEUE.remove(e);
        release(e);
        try {
            e.job.retry();
        } catch (Throwable t) {
            TcgShop.LOGGER.error("[build] job {} could not be reset", e.job.id(), t);
            safeFinish(e.job, false);
            return;
        }
        QUEUE.add(e); // back of the queue: the others get their turn
    }

    private static void end(Entry e, boolean ok) {
        QUEUE.remove(e);
        release(e);
        safeFinish(e.job, ok);
    }

    private static void safeFinish(Job job, boolean ok) {
        try {
            job.finish(ok);
        } catch (Throwable t) {
            TcgShop.LOGGER.error("[build] job {} finish({}) failed", job.id(), ok, t);
        }
    }

    private static void ensureTickets(Entry e) {
        if (e.ticketed) return;
        e.ticketed = true;
        AABB b = e.job.box();
        ServerLevel w = e.job.world();
        int cx0 = ((int) Math.floor(b.minX)) >> 4, cx1 = ((int) Math.floor(b.maxX - 1)) >> 4;
        int cz0 = ((int) Math.floor(b.minZ)) >> 4, cz1 = ((int) Math.floor(b.maxZ - 1)) >> 4;
        for (int cx = cx0; cx <= cx1; cx++)
            for (int cz = cz0; cz <= cz1; cz++) {
                ChunkPos cp = new ChunkPos(cx, cz);
                w.getChunkSource().addRegionTicket(TICKET, cp, 1, cp);
                e.chunks.add(cp);
            }
    }

    private static void release(Entry e) {
        ServerLevel w = e.job.world();
        for (ChunkPos cp : e.chunks) {
            try {
                w.getChunkSource().removeRegionTicket(TICKET, cp, 1, cp);
            } catch (Throwable ignored) {}
        }
        e.chunks.clear();
        e.ticketed = false;
    }

    /** Selftest helper: runs the queue head for up to `ticks` ticks right now (no server tick needed). */
    public static int drain(MinecraftServer server, String id, int ticks) {
        int n = 0;
        while (n < ticks && running(id)) {
            if (QUEUE.isEmpty() || !QUEUE.get(0).job.id().equals(id)) {
                // only drive the requested job: move it to the front
                Entry mine = null;
                for (Entry e : QUEUE) if (e.job.id().equals(id)) mine = e;
                if (mine == null) break;
                QUEUE.remove(mine);
                QUEUE.add(0, mine);
            }
            tick(server);
            n++;
        }
        return n;
    }
}
