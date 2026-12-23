package dev.tcgshop.phone;

import dev.tcgshop.TcgShop;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.shop.DisplayKind;
import dev.tcgshop.shop.ShopDisplayBlock;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.TcgBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Blocks;

/**
 * 2.1.1 selftest "basic_items": the Basic Card Stand and the Basic Phone are registered (block, item, block entity,
 * catalog price), their recipes and the Basic -> TCG Phone recipe load with the right results, the Basic Phone exposes
 * only the Market + Upgrades apps (every other built-in app key refused), and the upgrade keeps the player's data (the
 * phone tier lives in PhoneState, untouched by the item swap; the custom name moves to the new stack). Returns a summary.
 */
public final class BasicItemsSelfTest {
    private BasicItemsSelfTest() {}

    /** Every built-in phone app key (client BuiltinApps.KEYS, copied here: that class is client-only) plus the API art app. */
    private static final List<String> APP_KEYS = List.of("market", "prices", "shop", "collection", "messages", "stats", "loans", "ranking",
            "tourney", "empire", "park", "gyms", "titles", "grade", "league", "advancements", "sell", "displays", "friends", "calls",
            "info", "upgrades", "settings", "art");

    public static String run(ServerLevel world, BlockPos base) {
        List<String> bad = new ArrayList<>();
        registered(bad);
        recipes(world, bad);
        apps(bad);
        upgrade(world, bad);
        stand(world, base, bad);
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] basic_items FAIL: {}", b);
        return bad.isEmpty() ? "OK" : "FAIL (" + bad.size() + "): " + String.join("; ", bad);
    }

    private static void registered(List<String> bad) {
        if (BuiltInRegistries.ITEM.get(id("basic_phone")) != TcgItems.BASIC_PHONE) bad.add("item basic_phone not registered");
        if (BuiltInRegistries.ITEM.get(id("basic_card_stand")) != TcgBlocks.BASIC_CARD_STAND_ITEM) bad.add("item basic_card_stand not registered");
        if (BuiltInRegistries.BLOCK.get(id("basic_card_stand")) != TcgBlocks.BASIC_CARD_STAND) bad.add("block basic_card_stand not registered");
        if (TcgBlocks.BASIC_CARD_STAND.kind != DisplayKind.BASIC_STAND || !TcgBlocks.BASIC_CARD_STAND.shopOnly())
            bad.add("basic_card_stand: wrong kind or not a shop display");
        if (!TcgBlocks.DISPLAY_BE.isValid(TcgBlocks.BASIC_CARD_STAND.defaultBlockState())) bad.add("display block entity does not accept the stand");
        if (ShopServer.priceOf(new ItemStack(TcgBlocks.BASIC_CARD_STAND_ITEM), 1.0) <= 0) bad.add("basic_card_stand has no price");
        if (ShopServer.priceOf(new ItemStack(TcgBlocks.BASIC_CARD_STAND_ITEM), 1.0) >= ShopServer.priceOf(new ItemStack(TcgBlocks.CARD_FRAME_ITEM), 1.0))
            bad.add("basic_card_stand is not the cheapest shop display");
        boolean listed = false;
        for (var it : TcgBlocks.NEW_SHOP_DISPLAYS) listed |= it == TcgBlocks.BASIC_CARD_STAND_ITEM;
        if (!listed) bad.add("basic_card_stand missing from the display catalog");
        if (BasicPhone.upgradeCost() <= 0) bad.add("upgrade cost " + BasicPhone.upgradeCost());
    }

    private static void recipes(ServerLevel world, List<String> bad) {
        var rm = world.getServer().getRecipeManager();
        var access = world.registryAccess();
        String[][] want = {{"basic_card_stand", "tcgshop:basic_card_stand"}, {"basic_phone", "tcgshop:basic_phone"}};
        for (String[] w : want) {
            RecipeHolder<?> r = rm.byKey(id(w[0])).orElse(null);
            if (r == null) {
                bad.add("recipe " + w[0] + " not loaded");
                continue;
            }
            ItemStack out = r.value().getResultItem(access);
            if (!BuiltInRegistries.ITEM.getKey(out.getItem()).toString().equals(w[1])) bad.add("recipe " + w[0] + " makes " + out);
        }
        // 2.1.1: no recipe may make the TCG Phone (the paid in-phone upgrade / Market is the only way; 5,000 CD sink)
        for (var r : rm.getRecipes())
            if (r.value().getResultItem(access).is(TcgItems.TCG_PHONE)) bad.add("recipe " + r.id() + " crafts the TCG Phone");
    }

    private static void apps(List<String> bad) {
        for (String k : APP_KEYS) {
            boolean want = k.equals("market") || k.equals("upgrades") || k.equals("furncall"); // 2.4.0: + furncall
            if (BasicPhone.allows(k) != want) bad.add("app " + k + (want ? " hidden" : " exposed") + " on the Basic Phone");
        }
        if (BasicPhone.APPS.size() != 3) bad.add("basic apps " + BasicPhone.APPS);
    }

    private static void upgrade(ServerLevel world, List<String> bad) {
        ItemStack basic = new ItemStack(TcgItems.BASIC_PHONE);
        basic.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
        ItemStack up = BasicPhone.upgradedStack(basic);
        if (!up.is(TcgItems.TCG_PHONE) || up.getCount() != 1) bad.add("upgrade result " + up);
        Component name = up.get(DataComponents.CUSTOM_NAME);
        if (name == null || !name.getString().equals("Mine")) bad.add("upgrade lost the custom name");
        if (BasicPhone.upgradedStack(new ItemStack(TcgItems.BASIC_PHONE)).has(DataComponents.CUSTOM_NAME)) bad.add("upgrade invented a name");
        // the tier (and everything else) is per player: the swap only replaces the item, and a TCG Phone shows the
        // player's stored tier (PhoneItem.inventoryTick stamps it), so nothing on the stack has to carry over
        if (up.has(dev.tcgshop.item.PhoneItem.TIER)) bad.add("upgrade stamped a tier on the stack");
    }

    private static void stand(ServerLevel world, BlockPos base, List<String> bad) {
        BlockPos pos = base.offset(-12, 6, 4);
        ShopDisplayBlock b = TcgBlocks.BASIC_CARD_STAND;
        world.setBlockAndUpdate(pos, b.defaultBlockState());
        b.setPlacedBy(world, pos, b.defaultBlockState(), null, ItemStack.EMPTY);
        if (!(world.getBlockEntity(pos) instanceof ShopDisplayBlockEntity be) || be.getContainerSize() != b.slots() || b.slots() != 2)
            bad.add("basic_card_stand: no 2-slot inventory");
        world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path);
    }
}
