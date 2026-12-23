package dev.tcgshop.client.phone.home;

import dev.tcgshop.client.phone.PhoneAppsClient;
import dev.tcgshop.client.phone.PhoneClient;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.lategame.empire.client.EmpireClient;
import dev.tcgshop.phone.PhoneTier;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** 2.4.0: which phone apps are still locked, what unlocks them and how near that is (the "Not unlocked" page). */
public final class AppLocks {
    private AppLocks() {}

    /** Belongs on the "Not unlocked" page. An app the server says nothing about yet stays where it is. */
    static boolean locked(AppDef a) {
        String k = a.key();
        if (PhoneLayout.isFixed(k)) return false;
        boolean listed = PhoneClientConfig.layout().locked.contains(k);
        if (!PhoneAppRegistry.visible(a)) return listed;
        if (k.equals("loans") && PhoneAppsClient.hasLoan()) return false; // a loan can always be repaid
        if (!PhoneClient.appUnlocked(k)) return true;
        if (k.equals("empire")) return EmpireClient.data == null ? listed : !EmpireClient.reached();
        return false;
    }

    /** Phone tier an app needs. */
    public static int tier(String key) {
        AppDef a = PhoneAppRegistry.get(key);
        return Math.max(PhoneClient.appTier(key), a == null ? 0 : a.minTier());
    }

    private static boolean byTier(String key) { return !PhoneClient.appUnlocked(key); }

    /** "Needs the Pro phone" / "Business capital: 1.2M of 100M". */
    static Component requirement(String key) {
        if (byTier(key) || EmpireClient.data == null) return Component.translatable("tcgshop.phoneup.requires", PhoneClient.tierName(tier(key)));
        return Component.translatable("tcgshop.phonehome.locked.capital", dev.tcgshop.client.phone.RankingApp.compact(EmpireClient.data.getLong("capital")),
                dev.tcgshop.client.phone.RankingApp.compact(EmpireClient.data.getLong("threshold")));
    }

    static int color(String key) { return byTier(key) ? PhoneTier.of(tier(key)).color : 0xFF9B6BFF; }

    /** 0..1: how close it is to being unlocked. */
    static double near(String key) {
        if (byTier(key)) {
            int need = Math.max(1, tier(key)), have = PhoneClient.tier;
            long cost = PhoneClient.cost(have + 1);
            var p = Minecraft.getInstance().player;
            double next = cost <= 0 || p == null || !CobbleDollarsBridge.isAvailable() ? 0
                    : Math.max(0, Math.min(0.99, CobbleDollarsBridge.getBalance(p) / (double) cost));
            return Math.min(0.99, (have + next) / need);
        }
        if (EmpireClient.data == null) return 0;
        return Math.max(0, Math.min(1, EmpireClient.data.getLong("capital") / (double) Math.max(1, EmpireClient.data.getLong("threshold"))));
    }
}
