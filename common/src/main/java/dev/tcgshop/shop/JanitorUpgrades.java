package dev.tcgshop.shop;

import dev.tcgshop.EconomyConfig;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.entity.JanitorEntity;
import dev.tcgshop.pricing.PriceService;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.2: janitor upgrades, bought per shop from the phone (Shop app, Upgrades tab) and kept in {@link SecurityLedger} next
 * to the guard and cashier upgrades, so every janitor of the shop uses them.
 *
 *  · SPEED  walking speed and how fast a mess is cleaned (one dropping / graffiti in 3 s / 2.2 s / 1.6 s / 1.1 s).
 *  · RANGE  how far from the shop's center a janitor looks for messes (a third of the zone / half / the whole zone /
 *           the zone plus its eaves) and how much grime and smell each mopping pass removes.
 *
 * Bought through StaffPayload role "janitor_up_<stat>" (routed by ShopServer.manageStaff).
 */
public final class JanitorUpgrades {
    public enum Stat { SPEED, RANGE }

    public static final int MAX_LEVEL = 3;
    /** Base price of each level per stat, before EconomyConfig.janitorUpgradeCostMult. */
    private static final long[][] COST = {
            {5_000, 12_000, 30_000},   // speed
            {5_000, 12_000, 30_000}};  // range
    private static final int[] CLEAN_TICKS = {60, 44, 32, 22};
    private static final double[] REACH = {0.35, 0.5, 0.75, 1.0};

    private JanitorUpgrades() {}

    public static int[] levels(MinecraftServer server, UUID zoneId) {
        if (server == null || zoneId == null) return new int[2];
        return SecurityLedger.zone(server, zoneId).janitor;
    }

    private static int lv(int[] lv, Stat s) {
        return lv == null || lv.length <= s.ordinal() ? 0 : Math.max(0, Math.min(MAX_LEVEL, lv[s.ordinal()]));
    }

    /** Ticks a janitor needs to clean one dropping or graffiti. */
    public static int cleanTicks(int[] lv) { return CLEAN_TICKS[lv(lv, Stat.SPEED)]; }

    /** Navigation speed of a janitor. */
    public static double walkSpeed(int[] lv) { return 0.8 + 0.12 * lv(lv, Stat.SPEED); }

    /** Blocks (horizontal, from the shop's core) a janitor searches for messes in a zone of that side. */
    public static int reach(int[] lv, int zoneSize) {
        int half = Math.max(2, zoneSize / 2);
        int r = (int) Math.ceil(half * REACH[lv(lv, Stat.RANGE)]);
        return lv(lv, Stat.RANGE) >= MAX_LEVEL ? half + ShopZones.ROOF_OVERHANG : Math.max(4, r);
    }

    /** Grime removed by one mopping pass (every few seconds while there is grime and nothing else to clean). */
    public static int grimePerPass(int[] lv) { return 1 + lv(lv, Stat.RANGE) / 2; }

    /** Smell removed by one pass. */
    public static int smellPerPass(int[] lv) { return 1 + (lv(lv, Stat.RANGE) + 1) / 2; }

    public static long cost(Stat s, int nextLevel) {
        if (nextLevel < 1 || nextLevel > MAX_LEVEL) return -1;
        double mult = Math.max(0, Math.min(100, EconomyConfig.INSTANCE.janitorUpgradeCostMult));
        return Math.max(0, Math.round(COST[s.ordinal()][nextLevel - 1] * mult));
    }

    @org.jetbrains.annotations.Nullable
    public static Stat parse(String key) {
        if (key == null) return null;
        try {
            return Stat.valueOf(key.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static Component statName(Stat s) {
        return Component.translatable("tcgshop.janup.stat." + s.name().toLowerCase(Locale.ROOT));
    }

    /** Buys the next level of `statKey` for that shop's janitors (owner or partner, with a janitor hired). */
    public static void buy(ServerPlayer player, UUID zoneId, String statKey) {
        ServerLevel world = player.serverLevel();
        ShopZones zones = ShopZones.get(world);
        ShopZones.Zone z = zones.byId(zoneId);
        if (!ShopZones.canManage(player, z)) return;
        Stat s = parse(statKey);
        if (s == null) return;
        if (z.janitorCount() == 0) {
            player.displayClientMessage(Component.translatable("tcgshop.janup.no_janitor").withStyle(ChatFormatting.RED), false);
            return;
        }
        int[] lv = levels(world.getServer(), z.id);
        int cur = lv(lv, s);
        if (cur >= MAX_LEVEL) {
            player.displayClientMessage(Component.translatable("tcgshop.janup.maxed", statName(s)).withStyle(ChatFormatting.YELLOW), false);
            return;
        }
        if (dev.tcgshop.phone.Loans.blocksPurchase(player, "tcgshop.loan.notice.blocked_staff")) return;
        long price = cost(s, cur + 1);
        if (!CobbleDollarsBridge.tryCharge(player, price)) {
            player.displayClientMessage(Component.translatable("tcgshop.shop.no_money", PriceService.format(price)).withStyle(ChatFormatting.RED), false);
            return;
        }
        zones.addCost(player.getUUID(), price);
        lv[s.ordinal()] = cur + 1;
        SecurityLedger.dirty(world.getServer());
        zones.setDirty();
        for (JanitorEntity e : world.getEntitiesOfClass(JanitorEntity.class, z.box().inflate(32), e -> z.id.equals(e.zoneId())))
            e.announce(Component.translatable("tcgshop.janup.thanks." + world.random.nextInt(4)));
        world.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.3f);
        player.displayClientMessage(Component.translatable("tcgshop.janup.bought", statName(s), cur + 1, MAX_LEVEL,
                Component.literal(PriceService.format(price)).withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.GREEN), false);
        ShopServer.syncZones(world.getServer());
    }
}
