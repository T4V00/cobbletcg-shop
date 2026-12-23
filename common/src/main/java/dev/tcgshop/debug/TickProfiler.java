package dev.tcgshop.debug;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 1.5.0 (Phase 1 test gate): /tcgshop debug tickprof [ticks] (default 6000) and /tcgshop debug tickprof stop.
 * Times the mod's own ServerEvents.TICK_END and LEVEL_TICK_END listeners (those whose class is under dev.tcgshop) over
 * N server ticks and logs a summary (top entries also go to whoever ran it).
 * How: while profiling, each of those listeners is swapped in place (the API's listener lists are CopyOnWriteArrayLists,
 * so swapping never disturbs a running fire loop) for a wrapper that times it; the originals are put back when the run
 * ends, is stopped, or the server stops. Nothing changes when no run is active, apart from one idle TICK_END listener
 * added on the first run.
 */
public final class TickProfiler {
    private TickProfiler() {}

    private static final String PREFIX = "dev.tcgshop.";
    private static final int DEFAULT_TICKS = 6000;
    private static final int TOP_IN_CHAT = 10;

    /** One profiled listener: the original, its wrapper and the times measured. */
    private static final class Entry {
        final String label;
        final List<Object> list;
        final Object original;
        Object wrapper;
        long total, max, calls;

        Entry(String label, List<Object> list, Object original) {
            this.label = label;
            this.list = list;
            this.original = original;
        }

        void record(long nanos) {
            total += nanos;
            calls++;
            if (nanos > max) max = nanos;
            tickSum += nanos;
        }
    }

    private static final Consumer<MinecraftServer> COUNTER = TickProfiler::onTick;
    private static boolean hooked;

    private static boolean active;
    private static int target, done;
    private static long tickSum, worstTick, startNanos;
    @Nullable private static CommandSourceStack source;
    private static final List<Entry> entries = new ArrayList<>();

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("tickprof")
                .executes(ctx -> start(ctx.getSource(), DEFAULT_TICKS))
                .then(Commands.literal("stop").executes(ctx -> stop(ctx.getSource())))
                .then(Commands.argument("ticks", IntegerArgumentType.integer(20, 720_000))
                        .executes(ctx -> start(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "ticks"))));
    }

    private static int start(CommandSourceStack src, int ticks) {
        if (active) {
            src.sendFailure(Component.literal("[tickprof] already running: " + done + "/" + target + " ticks (/tcgshop debug tickprof stop to end it now)"));
            return 0;
        }
        if (!hooked) { // 1.5.0: the API has no unregister, so the counter stays registered and idles between runs
            hooked = true;
            ServerEvents.TICK_END.register(COUNTER);
            ServerEvents.STOPPING.register(s -> { if (active) finish("server stopping"); });
        }
        entries.clear();
        wrapServer();
        wrapLevel();
        if (entries.isEmpty()) {
            src.sendFailure(Component.literal("[tickprof] no tcgshop tick listeners found"));
            return 0;
        }
        active = true;
        target = ticks;
        done = 0;
        tickSum = 0;
        worstTick = 0;
        startNanos = System.nanoTime();
        source = src;
        src.sendSuccess(() -> Component.literal("[tickprof] profiling " + entries.size() + " listeners for " + ticks + " ticks (~" + (ticks / 20) + " s)"), false);
        TcgShop.LOGGER.info("[tickprof] profiling {} tcgshop tick listeners for {} ticks", entries.size(), ticks);
        return 1;
    }

    private static int stop(CommandSourceStack src) {
        if (!active) {
            src.sendFailure(Component.literal("[tickprof] not running"));
            return 0;
        }
        source = src;
        finish("stopped early");
        return 1;
    }

    @SuppressWarnings("unchecked")
    private static void wrapServer() {
        List<Object> list = (List<Object>) (List<?>) ServerEvents.TICK_END.listeners();
        for (int i = 0; i < list.size(); i++) {
            Object l = list.get(i);
            if (l == COUNTER || !isOurs(l)) continue;
            Entry e = new Entry(label(l), list, l);
            Consumer<MinecraftServer> orig = (Consumer<MinecraftServer>) l;
            Consumer<MinecraftServer> w = s -> {
                long t = System.nanoTime();
                try { orig.accept(s); } finally { e.record(System.nanoTime() - t); }
            };
            e.wrapper = w;
            list.set(i, w);
            entries.add(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static void wrapLevel() {
        List<Object> list = (List<Object>) (List<?>) ServerEvents.LEVEL_TICK_END.listeners();
        for (int i = 0; i < list.size(); i++) {
            Object l = list.get(i);
            if (!isOurs(l)) continue;
            Entry e = new Entry("[level] " + label(l), list, l);
            Consumer<ServerLevel> orig = (Consumer<ServerLevel>) l;
            Consumer<ServerLevel> w = s -> {
                long t = System.nanoTime();
                try { orig.accept(s); } finally { e.record(System.nanoTime() - t); }
            };
            e.wrapper = w;
            list.set(i, w);
            entries.add(e);
        }
    }

    private static boolean isOurs(Object l) {
        return l.getClass().getName().startsWith(PREFIX) && !l.getClass().getName().startsWith(TickProfiler.class.getName());
    }

    /** "dev.tcgshop.shop.CleaningRobot$$Lambda/0x..." becomes "shop.CleaningRobot". */
    private static String label(Object l) {
        String n = l.getClass().getName().substring(PREFIX.length());
        int cut = n.indexOf("$$");
        return cut > 0 ? n.substring(0, cut) : n;
    }

    private static void onTick(MinecraftServer server) {
        if (!active) return;
        worstTick = Math.max(worstTick, tickSum);
        tickSum = 0;
        if (++done >= target) finish("done");
    }

    private static void restore() {
        for (Entry e : entries) {
            int i = e.list.indexOf(e.wrapper);
            if (i >= 0) e.list.set(i, e.original);
        }
    }

    private static void finish(String why) {
        active = false;
        restore();
        int ticks = Math.max(1, done);
        long sum = 0;
        for (Entry e : entries) sum += e.total;
        // same label from one class (e.g. several method references registered in TcgShop) are told apart by #n
        Map<String, Integer> seen = new HashMap<>();
        List<Entry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparingLong((Entry e) -> e.total).reversed());
        List<String> lines = new ArrayList<>();
        for (Entry e : sorted) {
            int k = seen.merge(e.label, 1, Integer::sum);
            String name = k > 1 ? e.label + " #" + k : e.label;
            lines.add(String.format("%-48s total %9.2f ms  avg %8.2f us/tick  max %8.1f us  calls %7d  %5.1f%%",
                    name, e.total / 1e6, e.total / 1e3 / ticks, e.max / 1e3, e.calls, sum == 0 ? 0 : 100.0 * e.total / sum));
        }
        double wallS = (System.nanoTime() - startNanos) / 1e9;
        String head = String.format("[tickprof] %s after %d ticks (%.1f s): tcgshop listeners %.2f ms total, avg %.1f us/tick, worst tick %.1f us",
                why, done, wallS, sum / 1e6, sum / 1e3 / ticks, worstTick / 1e3);
        CommandSourceStack src = source;
        double serverMs = -1;
        try { if (src != null) serverMs = src.getServer().getAverageTickTimeNanos() / 1e6; } catch (Throwable ignored) {}
        TcgShop.LOGGER.info("{}{}", head, serverMs >= 0 ? String.format(" (server avg tick %.2f ms)", serverMs) : "");
        for (String s : lines) TcgShop.LOGGER.info("[tickprof]   {}", s);
        if (src != null) {
            try {
                src.sendSuccess(() -> Component.literal(head), false);
                for (int i = 0; i < Math.min(TOP_IN_CHAT, lines.size()); i++) {
                    String s = lines.get(i).replaceAll(" {2,}", " ");
                    src.sendSuccess(() -> Component.literal("  " + s), false);
                }
                src.sendSuccess(() -> Component.literal("[tickprof] full list (" + lines.size() + " listeners) in the log"), false);
            } catch (Throwable ignored) {} // the player may have left
        }
        source = null;
        entries.clear();
    }
}
