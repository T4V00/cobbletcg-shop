package dev.tcgshop.shop;

import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.CobbleFurniesCompat;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.network.FurniturePayloads;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 2.4.0 selftest "goods_split": everything the phone Market and the Wholesaler sold before 2.4.0 (the list is written out
 * here again, on purpose) is still sold by somebody, nothing is sold on both sides, and every good moved to the Furniture
 * Seller has a price, a category with a tab and no buy-back.
 */
public final class GoodsSplitSelfTest {
    private GoodsSplitSelfTest() {}

    /** Item ids of the 2.3.0 wholesaleGoods + phoneCatalog (one per kind; sealed product is checked by its first set). */
    static Set<Item> before() {
        Set<Item> g = new java.util.LinkedHashSet<>();
        g.add(TcgBlocks.MYSTERY_BOX.asItem());
        for (ShopTier t : ShopTier.values()) g.add(TcgBlocks.CORE_ITEMS.get(t));
        g.addAll(Arrays.asList(TcgBlocks.NEW_SHOP_DISPLAYS));
        g.addAll(Arrays.asList(TcgBlocks.HOME_DISPLAYS));
        g.addAll(RgbDisplays.ITEMS);
        g.addAll(dev.tcgshop.casino.CasinoBlocks.ITEMS);
        g.addAll(List.of(TcgBlocks.CARD_STAND_ITEM, TcgBlocks.DISPLAY_CASE_ITEM, TcgBlocks.PACK_SHELF_ITEM, TcgBlocks.GONDOLA_ITEM,
                TcgBlocks.BOX_PALLET_ITEM, TcgBlocks.PEDESTAL_ITEM, TcgBlocks.CARD_WALL_ITEM, TcgBlocks.CASH_REGISTER_ITEM, TcgBlocks.POSTER_ITEM,
                TcgBlocks.PLAY_TABLE_ITEM, TcgBlocks.THEFT_DETECTOR_ITEM, TcgItems.MANAGER_GOGGLES, TcgItems.TCG_PHONE, TcgItems.DEODORANT_SPRAY,
                TcgItems.NERD_GLOVES, TcgItems.BOX_GLOVES, TcgItems.GENERAL_BINDER, TcgItems.PERSONAL_BINDER, TcgItems.MOP, TcgItems.REPAIR_KIT,
                CleanBlocks.WALL_FRESHENER_ITEM, TcgItems.GRADE_PLIERS, TcgItems.CLOSING_BELL, TcgBlocks.ROULETTE_ITEM,
                dev.tcgshop.world.tower.TowerBlocks.TOWER_MAP, dev.tcgshop.world.gym.GymItems.GYM_MAP));
        g.addAll(dev.tcgshop.world.prefab.PrefabShops.items());
        for (ItemStack st : dev.tcgshop.coins.TcgCoins.wholesaleStacks()) g.add(st.getItem());
        for (ItemStack st : dev.tcgshop.compat.Cobblemon18Items.wholesalerGoods()) g.add(st.getItem());
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            if (id.getNamespace().equals("pokeblocks") && id.getPath().contains("pokedoll")) g.add(BuiltInRegistries.ITEM.get(id));
            if (dev.masterball.api.card.CardInfo.NS.equals(id.getNamespace()) && id.getPath().contains("/sealed_")) g.add(BuiltInRegistries.ITEM.get(id)); // single packs
        }
        for (boolean c : new boolean[]{false, true}) {
            ItemStack v = ShopServer.vaultStack(c);
            if (!v.isEmpty()) g.add(v.getItem());
        }
        return g;
    }

    public static String run() {
        List<String> bad = new ArrayList<>();
        Set<Item> store = new HashSet<>(), seller = new HashSet<>();
        for (ItemStack st : ShopServer.phoneCatalog()) store.add(st.getItem());
        for (ItemStack st : ShopServer.wholesaleGoods(List.of(), null)) {
            store.add(st.getItem());
            boolean phone = false;
            for (ItemStack q : ShopServer.phoneCatalog()) if (q.is(st.getItem())) { phone = true; break; }
            if (!phone) bad.add("the Wholesaler sells " + st + " and the phone does not");
        }
        List<ResourceLocation> ids = FurnitureShop.catalogIds();
        if (ids.size() > FurniturePayloads.MAX_ENTRIES) bad.add("the Furniture Seller has " + ids.size() + " goods, over the packet limit");
        for (ResourceLocation id : ids) {
            if (!BuiltInRegistries.ITEM.containsKey(id)) bad.add("unknown item " + id);
            seller.add(BuiltInRegistries.ITEM.get(id));
        }
        Set<Item> old = before();
        for (Item it : old) if (!store.contains(it) && !seller.contains(it)) bad.add("nobody sells " + BuiltInRegistries.ITEM.getKey(it) + " any more");
        for (Item it : seller) if (store.contains(it)) bad.add("sold on both sides: " + BuiltInRegistries.ITEM.getKey(it));
        Set<String> cats = new HashSet<>(Arrays.asList(FurnitureShop.CATEGORIES));
        for (Item it : FurnitureShop.movedGoods()) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(it);
            if (!seller.contains(it)) bad.add("moved good without seller: " + id);
            if (!FurnitureShop.isFurnitureGood(new ItemStack(it))) bad.add("the phone would still sell " + id);
            if (ShopServer.priceOf(new ItemStack(it), 1.0) <= 0 || FurnitureShop.buyPrice(id, FurnitureShop.KIND_SELLER) <= 0) bad.add("no price: " + id);
            if (!cats.contains(FurnitureShop.category(id))) bad.add("no tab for " + id + ": " + FurnitureShop.category(id));
            if (FurnitureShop.sellPrice(id, FurnitureShop.KIND_SELLER) != 0) bad.add("bought back: " + id);
        }
        if (!seller.contains(TcgItems.GROUND_LEVELER)) bad.add("Ground Leveler not sold");
        for (Item it : new Item[]{TcgItems.TCG_PHONE, TcgBlocks.MYSTERY_BOX.asItem(), TcgItems.MOP, TcgItems.GENERAL_BINDER, TcgBlocks.CORE_ITEMS.get(ShopTier.values()[0])})
            if (FurnitureShop.isFurnitureGood(new ItemStack(it)) || !store.contains(it)) bad.add("should still be a store good: " + it);
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] goods_split FAIL: {}", b);
        return bad.isEmpty() ? "OK (" + old.size() + " old goods: all still sold; store " + store.size() + ", Furniture Seller " + seller.size()
                + (CobbleFurniesCompat.available() ? "" : ", no furniture mods") + ")" : "FAIL (" + bad.size() + "): " + String.join("; ", bad);
    }
}
