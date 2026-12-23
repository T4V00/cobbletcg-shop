package dev.tcgshop.phone;

import dev.tcgshop.TcgShop;
import dev.tcgshop.shop.FurnitureShop;
import dev.tcgshop.shop.ShopServer;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;

/**
 * 2.1.1 selftest "furniture_tier", rewritten for 2.4.0: the phone's Furniture app is retired at every tier (legacy players
 * included), the phone Market and the Wholesaler list nothing the Furniture Seller sells, and in exchange the seller can be
 * called from the lowest tier (old config files holding the old default are migrated, customized ones are kept).
 * Pure: no player needed.
 */
public final class FurnitureTierSelfTest {
    private FurnitureTierSelfTest() {}

    public static String run() {
        List<String> bad = new ArrayList<>();
        for (int t = 0; t <= PhoneTier.MAX_LEVEL; t++)
            for (boolean legacy : new boolean[]{false, true})
                if (PhoneUpgrades.appUnlockedFor(t, legacy, "furniture")) bad.add("furniture app unlocked at tier " + t + (legacy ? " (legacy)" : ""));
        if (!PhoneUpgrades.appUnlockedFor(0, true, "displays")) bad.add("legacy players lost the Displays app");
        if (!PhoneUpgrades.appUnlockedFor(PhoneTier.appTier("displays"), false, "displays")) bad.add("displays locked at its own tier");
        // the call
        if (PhoneTier.FURN_CALL_TIER != 0 || PhoneTier.appTier("furncall") != 0) bad.add("the Furniture Seller call is not a Basic tier perk");
        if (new PhoneConfig().furnitureCallMinTier != 0) bad.add("furnitureCallMinTier default " + new PhoneConfig().furnitureCallMinTier);
        int[][] mig = {{0, 1, 0}, {2, 1, 0}, {2, 3, 3}, {2, 0, 0}, {2, 7, 7}, {3, 1, 1}}; // file version, value, expected
        for (int[] m : mig)
            if (PhoneConfig.migratedCallTier(m[0], m[1]) != m[2]) bad.add("migration v" + m[0] + " " + m[1] + " -> " + PhoneConfig.migratedCallTier(m[0], m[1]));
        // no furniture on the phone or at the Wholesaler
        int n = 0;
        for (ItemStack st : ShopServer.phoneCatalog()) {
            n++;
            if (FurnitureShop.isFurnitureGood(st)) bad.add("phone Market sells " + st);
        }
        for (ItemStack st : ShopServer.wholesaleGoods(List.of(), null)) if (FurnitureShop.isFurnitureGood(st)) bad.add("Wholesaler sells " + st);
        lang("en_us", bad);
        lang("es_es", bad);
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] furniture_tier FAIL: {}", b);
        return bad.isEmpty() ? "OK (" + n + " phone goods, none of them furniture; call from tier 0)" : "FAIL (" + bad.size() + "): " + String.join("; ", bad);
    }

    private static void lang(String code, List<String> bad) {
        try (InputStream in = FurnitureTierSelfTest.class.getResourceAsStream("/assets/tcgshop/lang/" + code + ".json")) {
            if (in == null) {
                bad.add(code + " not found");
                return;
            }
            var o = com.google.gson.JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!o.has(FurnitureShop.SELLER_ONLY)) bad.add(code + " misses " + FurnitureShop.SELLER_ONLY);
            if (o.has("tcgshop.furn.err_tier")) bad.add(code + " still has tcgshop.furn.err_tier");
        } catch (Exception e) {
            bad.add(code + ": " + e);
        }
    }
}
