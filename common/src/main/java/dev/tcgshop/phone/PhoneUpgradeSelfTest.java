package dev.tcgshop.phone;

import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.shop.ShopCoreSelfTest;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 2.2.1: the phone upgrade purchase, end to end on the server (a fake player with a TCG Phone and CobbleDollars buys
 * tier 1, is charged once, and a stale or repeated request changes nothing). Run by "tcgshop debug selftest".
 */
public final class PhoneUpgradeSelfTest {
    private PhoneUpgradeSelfTest() {}

    public static String run(MinecraftServer server) {
        List<String> fails = new ArrayList<>();
        PhoneConfig c = PhoneConfig.INSTANCE;
        if (!c.enabled) return "skipped (phone upgrades disabled in config)";
        if (!CobbleDollarsBridge.isAvailable()) return "skipped (no CobbleDollars)";
        UUID id = UUID.fromString("5e1f7e57-0000-4000-8000-0000000000a1");
        ServerPlayer sp = ShopCoreSelfTest.fakePlayer(server.overworld(), id, "selftest_phoneup");
        PhoneState.Entry e = PhoneState.get(server).getOrCreate(id);
        e.tier = 0;
        e.legacy = false;
        long cost = c.cost(1);

        // without a phone: refused, nothing charged
        CobbleDollarsBridge.add(sp, cost * 3 - CobbleDollarsBridge.getBalance(sp));
        PhoneUpgrades.buy(sp, 1);
        check(e.tier == 0 && CobbleDollarsBridge.getBalance(sp) == cost * 3, "no phone: refused, not charged", fails);

        // with a phone: bought and charged once
        sp.getInventory().add(new ItemStack(TcgItems.TCG_PHONE));
        PhoneUpgrades.buy(sp, 1);
        check(e.tier == 1, "tier 1 bought (tier now " + e.tier + ")", fails);
        check(CobbleDollarsBridge.getBalance(sp) == cost * 2, "charged exactly " + cost + " (balance " + CobbleDollarsBridge.getBalance(sp) + ")", fails);

        // the same request again (stale client): no change
        PhoneUpgrades.buy(sp, 1);
        check(e.tier == 1 && CobbleDollarsBridge.getBalance(sp) == cost * 2, "repeated request ignored", fails);

        // not enough money for the next tier: refused, not charged
        CobbleDollarsBridge.add(sp, -CobbleDollarsBridge.getBalance(sp));
        PhoneUpgrades.buy(sp, 2);
        check(e.tier == 1 && CobbleDollarsBridge.getBalance(sp) == 0, "no money: refused", fails);

        e.tier = 0; // leaves the fake player's entry harmless
        PhoneState.get(server).setDirty();
        return fails.isEmpty() ? "OK (tier 1 for " + cost + ")" : "FAILED: " + String.join("; ", fails);
    }

    private static void check(boolean ok, String what, List<String> fails) {
        if (!ok) fails.add(what);
    }
}
