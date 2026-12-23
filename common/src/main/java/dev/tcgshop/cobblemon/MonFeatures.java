package dev.tcgshop.cobblemon;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.CobblemonHooks;
import dev.tcgshop.compat.CobblemonParty;
import dev.tcgshop.compat.CobblemonSpawn;
import dev.tcgshop.pack.PullEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 2.0.0 (Phase 6): Cobblemon interactions (ROADMAP Phase 6 item 6), all through reflection (compat.CobblemonHooks,
 * CobblemonMonInfo, CobblemonParty, CobblemonSpawn, Cobblemon18Items) so they fail soft without Cobblemon or on API
 * changes: caught-species sell bonus (CaughtBonus), starter promo (StarterPromo), party cry on pulls (PartyCry), shop
 * helpers (ShopHelpers, phone app "helpers"), card lures (CardLures), the Pokémon trader (MonTrades + MonTraderEntity)
 * and Cobblemon 1.8 items as goods / prizes. Called once from TcgShop.init(); the entity type itself lives in
 * TcgEntities.MON_TRADER.
 */
public final class MonFeatures {
    private MonFeatures() {}

    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        MonConfig.load();
        Net.INSTANCE.s2c(MonPayloads.Open.ID, MonPayloads.Open.CODEC);
        Net.INSTANCE.c2s(MonPayloads.Act.ID, MonPayloads.Act.CODEC, MonTrades::handle);

        CobblemonHooks.register();
        CobblemonHooks.onCapture(MonFeatures::onCapture);
        CobblemonHooks.onStarter(MonFeatures::onStarter);
        CobblemonHooks.onEvolution(ev -> MonProgress.get(ev.player().getServer()).addCaught(ev.player().getUUID(), ev.to()));
        PullEvents.register(PartyCry::onPull);

        ServerEvents.TICK_END.register(MonFeatures::tick);
        ServerEvents.ENTITY_LOAD.register(CardLures::onLoad);
        ServerEvents.DATAPACK_RELOADED.register((s, ok) -> MonTrades.clearIndex());
        ServerEvents.STOPPED.register(s -> {
            MonTrades.clear();
            MonTrades.clearIndex();
            CardLures.clear();
            ShopHelpers.clear();
        });
        // 2.0.0: /tcgmon trader (operators): a Pokémon trader visits the shop you stand in, for testing
        ServerEvents.COMMANDS.register((d, access, env) -> d.register(net.minecraft.commands.Commands.literal("tcgmon")
                .requires(src -> src.hasPermission(2))
                .then(net.minecraft.commands.Commands.literal("trader").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    net.minecraft.server.level.ServerLevel w = p.serverLevel();
                    for (dev.tcgshop.shop.ShopZones.Zone z : dev.tcgshop.shop.ShopZones.get(w).all())
                        if (z.contains(p.blockPosition()) && MonTrades.spawn(w, z, w.getServer().getTickCount() + MonConfig.INSTANCE.traderStayMinutes * 1200L) != null) {
                            ctx.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.translatable("tcgshop.mon.trader.arrived"), false);
                            return 1;
                        }
                    ctx.getSource().sendFailure(net.minecraft.network.chat.Component.translatable("tcgshop.mon.trader.off"));
                    return 0;
                }))));
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> seedParty(p)));
        PlayerEvents.LEAVE.register(p -> {
            MonTrades.forget(p.getUUID());
            PartyCry.forget(p.getUUID());
            CaughtBonus.forget(p.getUUID());
        });
    }

    private static void tick(MinecraftServer s) {
        try {
            MonTrades.tick(s);
            CardLures.tick(s);
            ShopHelpers.tick(s);
        } catch (Throwable t) {
            if (s.getTickCount() % 6000 == 0) TcgShop.LOGGER.warn("2.0.0: Cobblemon features tick failed: {}", t.toString());
        }
    }

    private static void onCapture(CobblemonHooks.Capture c) {
        MonProgress.get(c.player().getServer()).addCaught(c.player().getUUID(), c.species());
        StarterPromo.onCapture(c);
    }

    private static void onStarter(CobblemonHooks.Capture c) {
        MonProgress.get(c.player().getServer()).addCaught(c.player().getUUID(), c.species());
        StarterPromo.onCapture(c);
    }

    /** On join: species already in the party count as caught (players who had Pokémon before 2.0). */
    private static void seedParty(ServerPlayer p) {
        if (!CobblemonSpawn.available() || p.isRemoved()) return;
        try {
            MonProgress mp = MonProgress.get(p.getServer());
            for (CobblemonParty.Mon m : CobblemonParty.list(p)) mp.addCaught(p.getUUID(), m.species());
        } catch (Throwable t) {
            TcgShop.LOGGER.debug("2.0.0: party seed failed: {}", t.toString());
        }
    }
}
