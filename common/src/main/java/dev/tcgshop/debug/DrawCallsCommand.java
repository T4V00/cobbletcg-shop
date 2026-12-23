package dev.tcgshop.debug;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * 1.5.0 (Phase 1 test gate): /tcgshop debug drawcalls [delaySeconds]. Prints the client's immediate-mode draw calls
 * (last frame, average and peak of the last frames, see DrawCallCounter) to whoever ran it, and logs them.
 * The count lives in the client, so this reads it straight from the same JVM: it only works on the integrated server
 * (singleplayer or LAN host) and only for the host's own client. That needs no packets and no client command
 * registration on either loader. The optional delay (1-60 s) lets you close the chat and open a screen (e.g. the phone
 * home) first: the render thread takes the sample by wall clock (so a pause screen doesn't delay it) and the server
 * reports it on its next tick (in chat once the screen is closed, and in the log).
 */
public final class DrawCallsCommand {
    private DrawCallsCommand() {}

    private static boolean hooked;
    @Nullable private static CommandSourceStack waiting;
    private static long giveUpAt;

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("drawcalls")
                .executes(ctx -> run(ctx.getSource(), 0))
                .then(Commands.argument("delaySeconds", IntegerArgumentType.integer(1, 60))
                        .executes(ctx -> run(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "delaySeconds"))));
    }

    private static int run(CommandSourceStack src, int delaySeconds) {
        MinecraftServer server = src.getServer();
        if (server.isDedicatedServer()) {
            src.sendFailure(Component.literal("[drawcalls] counts the client's frames: run it in singleplayer or as the LAN host"));
            return 0;
        }
        ServerPlayer p = src.getPlayer();
        if (p != null && !server.isSingleplayerOwner(p.getGameProfile())) {
            src.sendFailure(Component.literal("[drawcalls] only the host's client is counted"));
            return 0;
        }
        if (DrawCallCounter.lastFrame() < 0) {
            src.sendFailure(Component.literal("[drawcalls] no frame counted yet (client mixin not applied?)"));
            return 0;
        }
        if (delaySeconds <= 0) {
            send(src, DrawCallCounter.lastFrame(), DrawCallCounter.average(), DrawCallCounter.peak());
            return 1;
        }
        if (!hooked) { // 1.5.0: the API has no unregister, so these idle when nothing is waiting
            hooked = true;
            ServerEvents.TICK_END.register(DrawCallsCommand::tick);
            ServerEvents.STOPPING.register(s -> { waiting = null; DrawCallCounter.clearSnapshot(); });
        }
        waiting = src; // a newer request replaces an older one
        giveUpAt = System.nanoTime() + (delaySeconds + 120) * 1_000_000_000L;
        DrawCallCounter.scheduleSnapshot(delaySeconds * 1_000_000_000L);
        src.sendSuccess(() -> Component.literal("[drawcalls] sampling in " + delaySeconds + " s: open the screen to measure now"), false);
        return 1;
    }

    private static void tick(MinecraftServer server) {
        CommandSourceStack src = waiting;
        if (src == null) return;
        if (DrawCallCounter.snapshotReady()) {
            waiting = null;
            DrawCallCounter.clearSnapshot();
            send(src, DrawCallCounter.snapshotLast(), DrawCallCounter.snapshotAverage(), DrawCallCounter.snapshotPeak());
        } else if (System.nanoTime() - giveUpAt >= 0) {
            waiting = null;
            DrawCallCounter.clearSnapshot();
            try { src.sendFailure(Component.literal("[drawcalls] no frame rendered since the request")); } catch (Throwable ignored) {}
        }
    }

    private static void send(CommandSourceStack src, int last, double avg, int peak) {
        String msg = String.format("[drawcalls] last frame %d · avg %.1f · peak %d (over the last %d frames)",
                last, avg, peak, DrawCallCounter.window());
        TcgShop.LOGGER.info(msg);
        try { src.sendSuccess(() -> Component.literal(msg), false); } catch (Throwable ignored) {} // the source may be gone
    }
}
