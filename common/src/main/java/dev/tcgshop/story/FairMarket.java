package dev.tcgshop.story;

import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;

/**
 * 2.3.0: the Fair Market, the story's ending made mechanical. A permanent per-world modifier switched on by the first
 * Title Match won (StoryState.fairMarket). While on (and StoryConfig.fairMarketEnabled):
 * <ul>
 *   <li>{@link #buyPrice}: what players pay for cards, packs, booster boxes and sealed products in NPC markets (phone
 *       Market, Wholesaler, village card shops) x StoryConfig.fairMarketBuyMult (default 0.8, -20%);</li>
 *   <li>{@link #customerMult}: customer arrivals in every shop x fairMarketCustomerMult (default 1.25, through
 *       DonBuyout.arrivalMult);</li>
 *   <li>{@link #scalpersBlocked}: scalpers stop spawning (natural spawns and shop visits) with fairMarketNoScalpers.</li>
 * </ul>
 * The flag is mirrored in a static (one server per JVM) so price code without a server handle can read it.
 */
public final class FairMarket {
    private FairMarket() {}

    private static volatile boolean active;

    /** Server start / Title Match won: the mirror follows the saved flag. */
    static void refresh(@Nullable MinecraftServer server) {
        active = server != null && StoryState.get(server).fairMarket;
    }

    static void clear() {
        active = false;
    }

    /** Switches the Fair Market on for this world (once; later calls change nothing). True if it was off before. */
    static boolean activate(MinecraftServer server, String by) {
        StoryState st = StoryState.get(server);
        boolean was = st.fairMarket;
        if (!was) {
            st.fairMarket = true;
            st.fairBy = by == null ? "" : by;
            st.fairDay = server.overworld().getDayTime() / 24000L;
            st.setDirty();
        }
        active = true;
        return !was;
    }

    /** The world's Fair Market is open (and the config lets it change anything). */
    public static boolean active() {
        return active && StoryConfig.INSTANCE.fairMarketEnabled;
    }

    /** A buy price in an NPC market with the Fair Market applied (never below 1 when the price was positive). */
    public static long buyPrice(long price) {
        if (price <= 0 || !active()) return price;
        return Math.max(1, Math.round(price * StoryConfig.INSTANCE.fairMarketBuyMult));
    }

    /** Customer arrival multiplier of every shop (1 without the Fair Market). */
    public static double customerMult() {
        return active() ? StoryConfig.INSTANCE.fairMarketCustomerMult : 1.0;
    }

    /** Scalpers no longer spawn. */
    public static boolean scalpersBlocked() {
        return active() && StoryConfig.INSTANCE.fairMarketNoScalpers;
    }

    /** Pure rule for the selftest: price x mult, rounded, at least 1. */
    static long scaled(long price, double mult) {
        return price <= 0 ? price : Math.max(1, Math.round(price * mult));
    }
}
