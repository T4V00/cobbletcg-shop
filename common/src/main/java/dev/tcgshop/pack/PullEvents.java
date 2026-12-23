package dev.tcgshop.pack;

import dev.tcgshop.TcgShop;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * 2.0.0 (Phase 6): "a player pulled these cards" for other systems (Wonder Pick recent pulls, Cobblemon party cry...).
 * Fired as the last line of CardAdvancements.creditPull (every clean pack, sealed case and error pack), on the server
 * thread. A failing listener is logged and never breaks the pack opening or the other listeners.
 */
public final class PullEvents {
    private PullEvents() {}

    @FunctionalInterface
    public interface Listener {
        void onPull(ServerPlayer player, List<ItemStack> cards, List<Long> prices);
    }

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    /** Register once during mod init. */
    public static void register(Listener l) {
        if (l != null) LISTENERS.add(l);
    }

    public static void fire(ServerPlayer player, List<ItemStack> cards, List<Long> prices) {
        if (player == null || cards == null || cards.isEmpty()) return;
        for (Listener l : LISTENERS) {
            try {
                l.onPull(player, cards, prices == null ? List.of() : prices);
            } catch (Throwable t) {
                TcgShop.LOGGER.warn("2.0.0: pull listener failed", t);
            }
        }
    }
}
