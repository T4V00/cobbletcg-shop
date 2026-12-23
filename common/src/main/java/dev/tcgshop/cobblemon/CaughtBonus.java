package dev.tcgshop.cobblemon;

import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.collection.Titles;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * 2.0.0 (Phase 6): "+5% for the Pokémon you caught". CardSales.sellSlots multiplies each card's offer by
 * {@link #mult} once. Caught = captured, evolved into, chosen as starter, or seen in your party (MonFeatures records them).
 */
public final class CaughtBonus {
    private CaughtBonus() {}

    /** Players already granted mon_caught_bonus this session (no advancement lookup per card). */
    private static final Set<UUID> GRANTED = new HashSet<>();

    /** 1 + caughtSellBonus when the card's species was caught by this player, else 1. Never throws. */
    public static double mult(ServerPlayer player, ItemStack card) {
        try {
            if (player == null || card == null || card.isEmpty()) return 1;
            double bonus = MonConfig.INSTANCE.caughtSellBonus;
            if (bonus <= 0) return 1;
            String sp = Titles.speciesOf(card);
            if (sp == null || !MonProgress.caught(player.getServer(), player.getUUID(), sp)) return 1;
            if (GRANTED.add(player.getUUID())) CardAdvancements.grant(player, "mon_caught_bonus");
            return multFor(true, bonus);
        } catch (Throwable t) {
            return 1;
        }
    }

    /** Pure math (selftest). */
    public static double multFor(boolean caught, double bonus) {
        return caught ? 1 + Math.max(0, Math.min(1, bonus)) : 1;
    }

    static void forget(UUID p) { GRANTED.remove(p); }
}
