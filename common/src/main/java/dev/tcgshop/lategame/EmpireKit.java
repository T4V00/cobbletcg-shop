package dev.tcgshop.lategame;

import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.lategame.buyout.DonBuyout;
import dev.tcgshop.lategame.prestige.Prestige;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * 1.3 (C2) helpers shared by the Empire systems: wallet charges and payouts (CobbleDollars, counted as costs of the
 * Ranking's profit %), saturating arithmetic, the day counter of the daily processing, the player's display stock and
 * the Empire income multipliers (Don Cobbledome pieces + prestige).
 */
public final class EmpireKit {
    private EmpireKit() {}

    /** Sender of the Empire's phone messages (lang key). */
    public static final String SENDER = "tcgshop.msg.sender.empire";

    /** Kinds of Empire income (each has its own Don Cobbledome bonus). */
    public enum Income { FRANCHISE, VENDING, CONTRACT }

    public static long sat(long a, long b) {
        if (b < 0) return a + b;
        return a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b;
    }

    /** a x f, rounded, never above Long.MAX_VALUE (a >= 0, f >= 0). */
    public static long mul(long a, double f) {
        double v = (double) a * f;
        return v >= 9.0e18 ? Long.MAX_VALUE : Math.max(0, Math.round(v));
    }

    /**
     * Charges the wallet (late-game purchases). Shows the reason in the phone when it fails. The amount also counts as a
     * cost of the player's shops (Ranking profit %), like the other purchases of the mod.
     */
    public static boolean charge(ServerPlayer p, long price, String titleKey) {
        if (!hold(p, price, titleKey)) return false;
        if (price > 0) ShopZones.get(p.serverLevel()).addCost(p.getUUID(), price);
        return true;
    }

    /**
     * 1.3: takes money from the wallet like {@link #charge} but does NOT count it as a shop cost (money that may come
     * back, e.g. an auction bid hold; call {@link #addCost} once it is really spent).
     */
    public static boolean hold(ServerPlayer p, long price, String titleKey) {
        if (price <= 0) return true;
        if (!CobbleDollarsBridge.isAvailable()) {
            PhoneApps.notice(p, "error", titleKey, "tcgshop.shop.no_cobbledollars");
            return false;
        }
        if (!CobbleDollarsBridge.tryCharge(p, price)) {
            PhoneApps.notice(p, "error", titleKey, "tcgshop.empire.err.money", PriceService.format(price));
            return false;
        }
        return true;
    }

    /** 1.3: counts money already taken (see {@link #hold}) as a cost of the player's shops (Ranking profit %). */
    public static void addCost(MinecraftServer server, UUID player, long amount) {
        if (amount <= 0) return;
        ServerPlayer sp = server.getPlayerList().getPlayer(player);
        ShopZones.get(sp != null ? sp.serverLevel() : server.overworld()).addCost(player, amount);
    }

    /** Pays into the wallet; false (nothing paid) without CobbleDollars. */
    public static boolean pay(ServerPlayer p, long amount) {
        if (amount <= 0) return true;
        if (!CobbleDollarsBridge.isAvailable()) {
            PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.shop.no_cobbledollars");
            return false;
        }
        return CobbleDollarsBridge.add(p, amount);
    }

    public static long wallet(ServerPlayer p) {
        return CobbleDollarsBridge.isAvailable() ? Math.max(0, CobbleDollarsBridge.getBalance(p)) : 0;
    }

    /**
     * Days of the system's daily processing to run now (0 = nothing): the compound's "day" is the last processed day. The
     * first call only stores today; a day counter that went back (time set) stores today and pays nothing; a jump of
     * many days pays at most {@link EmpireConfig#maxCatchUpDays}.
     */
    public static int daysToRun(CompoundTag d, long today) {
        if (!d.contains("day")) {
            d.putLong("day", today);
            return 0;
        }
        long last = d.getLong("day");
        d.putLong("day", today);
        if (today <= last) return 0;
        return (int) Math.min(today - last, EmpireConfig.INSTANCE.maxCatchUpDays);
    }

    /** Market value of the stock on the displays of the player's active shops (as last seen by ShopLife). */
    public static long stockValue(MinecraftServer server, UUID player) {
        long v = 0;
        for (ServerLevel w : server.getAllLevels())
            for (ShopZones.Zone z : ShopZones.get(w).all())
                if (z.owner.equals(player) && !z.dormant) v = sat(v, Math.max(0, z.stockValue));
        return v;
    }

    /** Empire income multiplier of that kind: 1 + Don Cobbledome pieces + prestige levels. */
    public static double incomeMult(MinecraftServer server, UUID player, Income kind) {
        return 1 + DonBuyout.incomeBonus(server, player, kind) + Prestige.incomeBonus(server, player);
    }

    /** Day number used by the daily processing (the phone's day). */
    public static long today(MinecraftServer server) {
        return PhoneMessages.day(server);
    }

    /** A message in the player's phone inbox (kept while offline). */
    public static void message(MinecraftServer server, UUID to, Component body) {
        PhoneMessages.send(server, to, SENDER, body, true);
    }

    public static void broadcast(MinecraftServer server, Component c) {
        server.getPlayerList().broadcastSystemMessage(c, false);
    }
}
