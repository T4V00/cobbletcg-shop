package dev.tcgshop.theft;

import net.minecraft.server.MinecraftServer;

import java.util.UUID;

/**
 * 1.9.0 (Phase 5): the Wanted list (data inside {@link TheftCase}). A thief who escapes a village card shop (or beat its
 * guards) is Wanted for TheftConfig.wantedDays Minecraft days: banned from that shop, prices x wantedPriceFactor at every
 * village card shop, and any shop guard within wantedAggroRange blocks attacks. Entries expire on their own.
 */
public final class Wanted {
    private Wanted() {}

    public static boolean isWanted(MinecraftServer s, UUID p) {
        return wantedUntil(s, p) > 0;
    }

    /** Overworld game time when it ends, or 0 if not Wanted. */
    public static long wantedUntil(MinecraftServer s, UUID p) {
        return TheftCase.get(s).wantedUntilAt(p, s.overworld().getGameTime());
    }

    /** Banned from that shop (it refuses to sell to them) until their ban ends. */
    public static boolean isBanned(MinecraftServer s, UUID p, String shopId) {
        return TheftCase.get(s).isBannedAt(p, shopId, s.overworld().getGameTime());
    }

    /** Price multiplier at village card shops: wantedPriceFactor (1.20) while Wanted, else 1. */
    public static double priceFactor(MinecraftServer s, UUID p) {
        return isWanted(s, p) ? TheftConfig.INSTANCE.wantedPriceFactor : 1.0;
    }

    /** Marks them Wanted for `days` (and banned from shopId if not null); never shortens an existing entry. */
    public static void mark(MinecraftServer s, UUID p, String shopId, int days) {
        TheftCase.get(s).markWanted(p, shopId, days, s.overworld().getGameTime());
    }
}
