package dev.tcgshop.lategame.life;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.lategame.charity.Foundations;
import dev.tcgshop.lategame.highroller.Lottery;
import dev.tcgshop.lategame.island.PrivateIsland;
import dev.tcgshop.lategame.mascot.Mascots;
import dev.tcgshop.lategame.membership.Membership;
import dev.tcgshop.lategame.ranch.PokemonRanch;
import dev.tcgshop.shop.ShopZones;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C6) "lifestyle and Cobblemon": the hooks the shop code calls (ShopLife arrivals / customer types / reputation,
 * CustomerEntity whale price ceiling, purchase cashback and quick-sell bonus of the VIP membership) and the periodic
 * processing of this block (lategame.ranch, travel, membership, invest, charity, highroller, mascot, delivery,
 * island). Every hook returns the neutral value (1 / 0 / false / the same amount) for a shop or player with nothing of
 * these systems, so a world without them plays exactly as before.
 */
public final class LifeHub {
    private LifeHub() {}

    public static void register() {
        LifeMons.register();
        PokemonRanch.register();
        dev.tcgshop.lategame.travel.FastTravel.register();
        dev.tcgshop.lategame.invest.Investments.register();
        Foundations.register();
        dev.tcgshop.lategame.delivery.PokeDelivery.register();
        PrivateIsland.register();
        ServerEvents.TICK_END.register(s -> {
            if (s.getTickCount() % 200 == 61) process(s);
        });
    }

    private static void process(MinecraftServer s) {
        Runnable[] steps = {
                () -> Membership.process(s),
                () -> Lottery.process(s),
                () -> PokemonRanch.syncMons(s),
                () -> Mascots.syncMons(s),
        };
        for (Runnable r : steps) {
            try {
                r.run();
            } catch (Exception ex) {
                TcgShop.LOGGER.error("[life] periodic processing failed", ex);
            }
        }
    }

    // ---------------------------------------------------------------- shop hooks

    /** Customer arrival multiplier of a shop: ranch fame, mascot, private island. */
    public static double arrivalMult(ServerLevel world, ShopZones.Zone z) {
        MinecraftServer s = world.getServer();
        return PokemonRanch.arrivalMult(s, z) * Mascots.arrivalMult(s, z) * PrivateIsland.arrivalMult(s, z);
    }

    /** Arrival weight multiplier of a customer type at a shop (mascot). */
    public static double typeWeight(@Nullable MinecraftServer s, ShopZones.Zone z, CustomerEntity.Type type) {
        return Mascots.typeWeight(s, z, type);
    }

    /** Only whales come to this shop (it stands on its owner's private island). */
    public static boolean whalesOnly(@Nullable MinecraftServer s, ShopZones.Zone z) {
        return PrivateIsland.whalesOnly(s, z);
    }

    /** Multiplier of the whales' price ceiling at a shop (private island). */
    public static double whaleCeiling(@Nullable MinecraftServer s, @Nullable ShopZones.Zone z) {
        return PrivateIsland.whaleCeiling(s, z);
    }

    /** Reputation factors of a shop: puts them into factors and returns their sum (charity ranks and patronages). */
    public static int repFactors(ServerLevel world, ShopZones.Zone z, Map<String, Integer> factors) {
        int v = Foundations.repBonus(world.getServer(), z.owner);
        if (v != 0) factors.put("foundations", v);
        return v;
    }

    // ---------------------------------------------------------------- purchase hooks (VIP membership)

    /** A purchase of amount was charged to the player (Furniture Seller, shop display, grading / restoration fee). */
    public static void cashback(ServerPlayer p, long amount) {
        try {
            Membership.cashback(p, amount);
        } catch (Exception e) {
            TcgShop.LOGGER.error("[life] cashback failed", e);
        }
    }

    /** Total of a quick-sale of cards plus the VIP membership bonus. */
    public static long sellBonus(ServerPlayer p, long total) {
        try {
            return Membership.sellBonus(p, total);
        } catch (Exception e) {
            TcgShop.LOGGER.error("[life] sell bonus failed", e);
            return total;
        }
    }
}
