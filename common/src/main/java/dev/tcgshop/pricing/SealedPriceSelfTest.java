package dev.tcgshop.pricing;

import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.sealed.SealedKind;
import dev.tcgshop.shop.sealed.SealedProducts;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * 1.7.0 selftest "sealed_prices" (/tcgshop debug selftest): sealed product and vault pricing (Phase 3).
 * <ul>
 *   <li>every sold (kind, set) has a market price above 0, in the shop (ShopServer.priceOf) and in PriceService,
 *       and is never below its packs (plus one pack for a promo), trend-free and at today's prices;</li>
 *   <li>every sold (kind, set) is in the phone catalog, except Pokemon Center ETBs (1.7.0: reserved for the village
 *       card shops, never in the phone);</li>
 *   <li>both vault prices are finite, at least 1, and at most VAULT_FACTOR x the sum of their contents; no
 *       collector's vault content is above VAULT_ITEM_CAP_USD (trend-free).</li>
 * </ul>
 */
public final class SealedPriceSelfTest {
    private SealedPriceSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("sealed_prices: " + what);
    }

    /** 1.7.0: trend-free USD price of a collector's vault content (booster box or sealed product). */
    private static double trendFreeUsd(ItemStack st) {
        if (st.is(dev.tcgshop.shop.TcgBlocks.BOOSTER_BOX_ITEM))
            return PriceService.sealedUsd(st.getOrDefault(dev.tcgshop.shop.TcgBlocks.BOX_SET, "mew151"), PriceService.Sealed.BOX);
        SealedKind k = SealedProducts.kind(st);
        return k == null ? Double.MAX_VALUE : PriceService.sealedUsd(SealedProducts.set(st), k);
    }

    public static String run() {
        // every set with a sealed pack item
        Set<String> sets = new LinkedHashSet<>();
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet())
            if (dev.masterball.api.card.CardInfo.NS.equals(id.getNamespace()) && id.getPath().contains("/sealed_"))
                sets.add(dev.masterball.api.card.CardInfo.setId(id));
        check(!sets.isEmpty(), "no sealed pack items");

        // phone catalog keys "kind|set"
        Set<String> phone = new java.util.HashSet<>();
        for (ItemStack st : ShopServer.phoneCatalog())
            if (SealedProducts.is(st)) {
                SealedKind k = SealedProducts.kind(st);
                phone.add((k == null ? "?" : k.key) + "|" + SealedProducts.set(st));
            }

        int sold = 0, real = 0;
        for (String set : sets) {
            for (SealedKind k : SealedProducts.kindsFor(set)) {
                if (!SealedProducts.sold(k, set)) continue;
                sold++;
                double usd = PriceService.sealedUsd(set, k);
                check(Double.isFinite(usd) && usd > 0, k.key + " of " + set + " has no USD price (" + usd + ")");
                long cd = PriceService.sealedCd(set, k);
                check(cd > 0, k.key + " of " + set + " costs " + cd);
                long shop = ShopServer.priceOf(SealedProducts.of(k, set), 1.0);
                check(shop > 0, k.key + " of " + set + " shop price " + shop);
                int inside = k.packs + (k.promo ? 1 : 0);
                double packs = PriceService.sealedUsd(set, PriceService.Sealed.PACK) * inside;
                check(usd + 1e-6 >= packs, k.key + " of " + set + " is below its packs: " + usd + " < " + packs);
                long packsCd = PriceService.sealedCd(set, PriceService.Sealed.PACK) * inside;
                check(cd >= packsCd, k.key + " of " + set + " costs " + cd + " today, below its packs " + packsCd);
                if (k == SealedKind.PC_ETB)
                    check(!phone.contains(k.key + "|" + set), k.key + " of " + set + " is in the phone catalog (village shops only)");
                else check(phone.contains(k.key + "|" + set), k.key + " of " + set + " is missing from the phone catalog");
                if (PriceService.hasRealSealedPrice(set, k)) real++;
            }
        }

        // vaults
        StringBuilder vaults = new StringBuilder();
        for (boolean collectors : new boolean[]{true, false}) {
            List<ItemStack> contents = dev.tcgshop.shop.sealed.Vaults.contents(collectors);
            String name = collectors ? "collectors_vault" : "pack_vault";
            check(!contents.isEmpty(), name + " is empty");
            double max = 0;
            for (ItemStack st : contents) {
                long each = PriceService.sealedStackCd(st);
                check(each > 0, name + " holds an unpriced " + st);
                max += (double) each * Math.max(1, st.getCount());
                if (collectors) check(trendFreeUsd(st) <= PriceService.VAULT_ITEM_CAP_USD, name + " holds " + st + " above the cap: " + trendFreeUsd(st));
            }
            long price = PriceService.vaultCd(collectors);
            check(price >= 1 && price < Long.MAX_VALUE / 4, name + " price out of range: " + price);
            check(price <= Math.round(max * PriceService.VAULT_FACTOR) + 1, name + " price " + price + " above its contents " + max);
            check(price == PriceService.vaultCd(collectors), name + " price memo unstable");
            // 1.7.0: an opened vault (rest of the contents inside) is not a product and has no price
            ItemStack opened = ShopServer.vaultStack(collectors);
            if (!opened.isEmpty()) {
                opened.set(net.minecraft.core.component.DataComponents.CONTAINER,
                        net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(contents.get(0).copy())));
                check(!ShopServer.isVault(opened) && !ShopServer.isProduct(opened) && ShopServer.priceOf(opened, 1.0) == 0,
                        name + ": an opened vault is still a priced product");
            }
            if (!ShopServer.vaultStack(collectors).isEmpty())
                check(ShopServer.priceOf(ShopServer.vaultStack(collectors), ShopServer.PHONE_FACTOR) == price, name + " shop price differs from vaultCd");
            vaults.append(name).append(' ').append(contents.size()).append(" items = ").append(PriceService.format(price)).append("; ");
        }
        check(sold > 0, "no sold sealed products");
        check(ShopServer.sealedGoods(new java.util.ArrayList<>(sets)).stream().noneMatch(st -> SealedProducts.kind(st) == SealedKind.PC_ETB),
                "a Pokemon Center ETB is in the general catalog");
        return sold + " sold sealed products priced (" + real + " with a real price), " + vaults;
    }
}
