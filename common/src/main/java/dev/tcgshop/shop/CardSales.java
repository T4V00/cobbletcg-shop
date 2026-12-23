package dev.tcgshop.shop;

import dev.tcgshop.TcgShopConfig;
import dev.masterball.api.card.CardInfo;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.entity.WholesalerEntity;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.network.MarketPayloads;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Quick card selling: from the phone at 50% of their value (to get rid of them instantly) or to the Mysterious
 * Wholesaler at 40%. The Wholesaler also buys emeralds and almost any vanilla item ({@link VanillaPrices}), plus Cobblemon
 * Poké Balls and Mega Stones ({@link TraderGoods}) for CobbleDollars. Both also buy old shop cores ({@link CoreResale}, 1.1).
 * Plus the starter kit (5 random packs).
 */
public final class CardSales {
    public static double PHONE_RATE = 0.5, WHOLESALER_RATE = 0.4; // EconomyConfig
    /** Starter kit tag (reused by Onboarding: anyone who already got the old kit receives no more packs). */
    public static final String STARTER_TAG = "tcgshop_starter";

    private CardSales() {}

    /** Market value of one unit. Items the Wholesaler buys by table (vanilla, Poké Balls, Mega Stones): what he pays. */
    public static long unitValue(ItemStack st) {
        if (!st.isEmpty() && !CardInfo.isCard(st) && !ShopServer.isProduct(st)) {
            double v = VanillaPrices.price(st);
            if (v > 0) return Math.max(1, (long) Math.floor(v));
        }
        return ShopServer.priceOf(st.copyWithCount(1), 1.0);
    }

    /** What you get paid for one unit. */
    public static long offer(ItemStack st, double rate) {
        return Math.max(1, Math.round(unitValue(st) * rate));
    }

    /** Emerald price: the one from the vanilla table (config/tcgshop-vanilla-prices.json). */
    public static long emeraldPrice() {
        return Math.max(1, Math.round(VanillaPrices.price(new ItemStack(Items.EMERALD))));
    }

    public static void handle(ServerPlayer player, MarketPayloads.Sell p) {
        double rate;
        if (p.source() == -1) {
            if (!player.getInventory().contains(st -> st.is(TcgItems.TCG_PHONE))) return;
            if (p.mode() != MarketPayloads.SELL_CARDS) return;
            rate = PHONE_RATE + dev.tcgshop.phone.PhoneUpgrades.sellBonus(player);
        } else if (player.level().getEntity(p.source()) instanceof WholesalerEntity w && w.distanceToSqr(player) < 10 * 10
                && !dev.tcgshop.entity.ClosingBell.isLeaving(w)) { // 2.1.1: a rung-out Wholesaler buys nothing more
            rate = WHOLESALER_RATE;
        } else return;
        if (!CobbleDollarsBridge.isAvailable()) {
            player.displayClientMessage(Component.translatable("tcgshop.sell.no_bank").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (p.mode() == MarketPayloads.SELL_EMERALDS) {
            sellEmeralds(player);
            return;
        }
        Sale sale = sellSlots(player, p.slots(), rate, p.source() != -1);
        if (sale.count() == 0) return;
        long total = dev.tcgshop.lategame.life.LifeHub.sellBonus(player, sale.total()); // 1.3 (C6): VIP membership bonus
        CobbleDollarsBridge.add(player, total);
        player.displayClientMessage(Component.translatable("tcgshop.sell.done", sale.count(), Component.literal(PriceService.format(total)).withStyle(ChatFormatting.GOLD)), false);
        if (sale.cores() > 0) dev.tcgshop.TcgShop.LOGGER.info("[shop] {} sold {} old shop core(s) ({} in the sale)", player.getGameProfile().getName(), sale.cores(), PriceService.format(total));
        player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.3f);
        ShopServer.syncZones(player);
    }

    /** What a sale took: items sold, total paid (to be paid by the caller), old shop cores among them. */
    public record Sale(int count, long total, int cores) {}

    /**
     * Takes the chosen slots (inventory 0..35, Binder 1000+) that this seller buys and works out the payout; the caller
     * pays it. Refused items stay where they are, with the matching chat explanation (hot cards, the key of a dormant
     * shop). 1.2 (D5): split from {@link #handle} so the selftest can run the real sale path without CobbleDollars.
     */
    static Sale sellSlots(ServerPlayer player, java.util.Collection<Integer> slots, double rate, boolean wholesaler) {
        CoreResale.unlinkStale(player.getServer(), player); // 1.2 (D5): stale shop links sell as plain cores
        double sum = 0;
        int cards = 0;
        boolean fromBinder = false, hot = false, lockedCore = false, signed = false; // 2.3.0: signed = a partner-signed card was kept
        ItemStack gift = ItemStack.EMPTY; // 2.3.0: a partner's gift pack / box that was kept
        int cores = 0;
        java.util.UUID lockedZone = null, otherZone = null; // 1.2 (D5): the dormant shop whose key was refused (mine / someone else's)

        // from highest to lowest slot: removing a card from the Binder doesn't change the index of the ones still to process
        java.util.List<Integer> order = new java.util.ArrayList<>(new LinkedHashSet<>(slots));
        order.sort((x, y) -> Integer.compare(y, x));
        dev.tcgshop.collection.BinderSlots.View binder = new dev.tcgshop.collection.BinderSlots.View(player); // 1.4.0 (O): one Binder snapshot
        for (int slot : order) {
            if (dev.tcgshop.collection.BinderSlots.isBinder(slot)) { // Binder cards (other items are not emptied)
                ItemStack view = binder.peek(slot);
                if (!CardInfo.isCard(view)) continue;
                if (dev.tcgshop.partners.PartnerSigned.isSigned(view)) { signed = true; continue; } // 2.3.0: never sold to NPCs
                ItemStack got = binder.take(slot, view.getCount());
                sum += offer(got, rate) * (double) got.getCount() * dev.tcgshop.cobblemon.CaughtBonus.mult(player, got); // 2.0.0: +5% caught species
                cards += got.getCount();
                fromBinder = true;
                continue;
            }
            if (slot < 0 || slot >= 36) continue;
            ItemStack st = player.getInventory().getItem(slot);
            // 1.0 beta 3: a card stolen from a collector who is still hunting for it is not bought
            // 2.1.1: any hot item (a stolen sealed product / pack / box too), not only cards
            if (dev.tcgshop.entity.CollectorTheft.isHot(player.getServer(), st)) { hot = true; continue; }
            if (dev.tcgshop.partners.PartnerSigned.isSigned(st)) { signed = true; continue; } // 2.3.0: a partner's signed card is kept
            if (dev.tcgshop.partners.PartnerGiftPacks.isGift(st)) { if (gift.isEmpty()) gift = st.copy(); continue; } // 2.3.0: gifts are never sold
            if (CoreResale.isCore(st)) { // 1.1: old shop cores, phone and Wholesaler alike, at coreResaleRate of their price
                java.util.UUID keyOf = CoreResale.dormantOwner(player.getServer(), st); // the key of a dormant shop: never sold
                if (keyOf != null) {
                    if (keyOf.equals(player.getUUID())) { lockedCore = true; if (lockedZone == null) lockedZone = CoreResale.linkedZone(st); }
                    else if (otherZone == null) otherZone = CoreResale.linkedZone(st);
                    continue;
                }
                long cp = CoreResale.unitPrice(st);
                if (cp <= 0) continue;
                sum += cp * (double) st.getCount();
                cores += st.getCount();
            } else if (CardInfo.isCard(st)) sum += offer(st, rate) * (double) st.getCount() * dev.tcgshop.cobblemon.CaughtBonus.mult(player, st); // 2.0.0: +5% caught species
            else if (wholesaler && VanillaPrices.sellable(st)) sum += VanillaPrices.price(st) * st.getCount(); // the Wholesaler buys almost everything
            else continue;
            cards += st.getCount();
            player.getInventory().setItem(slot, ItemStack.EMPTY);
        }
        if (fromBinder) dev.tcgshop.collection.BinderSlots.sync(player);
        if (hot) dev.tcgshop.entity.CollectorTheft.sayHot(player);
        if (!gift.isEmpty()) dev.tcgshop.partners.PartnerGiftPacks.refuse(player, gift); // 2.3.0
        if (signed) player.displayClientMessage(Component.translatable("tcgshop.signed.no_npc").withStyle(ChatFormatting.LIGHT_PURPLE), false); // 2.3.0
        if (lockedCore) sayLockedKey(player, lockedZone);
        if (otherZone != null) sayOthersKey(player, otherZone);
        return new Sale(cards, (long) Math.floor(sum), cores);
    }

    /**
     * 1.2 (D5): info only, never sells. A click on a locked shop core in a sell grid (phone quick sell, Wholesaler) asks
     * why: the key of my dormant shop -> how to free it ("[Abandon it]"); a dormant shop where I'm a partner -> only its
     * owner can free it; a stale link (the shop was abandoned / restored / deleted, the client didn't know yet) -> it is
     * unlinked now and sells as a plain core on the next try. Before, the click sent a real sale, which sold such a core at
     * once with no confirmation when the client's view was out of date.
     */
    public static void explainCore(ServerPlayer player, int slot) {
        if (slot < 0 || slot >= player.getInventory().getContainerSize()) return;
        ItemStack st = player.getInventory().getItem(slot);
        if (CoreResale.linkedZone(st) == null) { // plain (or already unlinked) core, or the slot changed
            if (CoreResale.isCore(st)) player.displayClientMessage(Component.translatable("tcgshop.core_sell.free").withStyle(ChatFormatting.GREEN), false);
            ShopServer.syncZones(player);
            return;
        }
        java.util.UUID zone = CoreResale.linkedZone(st);
        java.util.UUID keyOf = CoreResale.dormantOwner(player.getServer(), st);
        if (keyOf == null) { // stale: free it now (the whole inventory, like the 2 s sweep)
            CoreResale.unlinkStale(player.getServer(), player);
            player.displayClientMessage(Component.translatable("tcgshop.core_sell.unlinked").withStyle(ChatFormatting.GREEN), false);
        } else if (keyOf.equals(player.getUUID())) sayLockedKey(player, zone);
        else sayOthersKey(player, zone);
        ShopServer.syncZones(player);
    }

    /**
     * 1.2 (D5): the key of someone else's dormant shop was not sold. A partner of that shop is told the way out (only the
     * owner can abandon it; placing the key restores it); anyone else gets the plain refusal.
     */
    static void sayOthersKey(ServerPlayer player, java.util.UUID zone) {
        ShopOpenClose.Found f = ShopOpenClose.find(player.getServer(), zone);
        if (f != null && f.zone().dormant && f.zone().canManage(player.getUUID())) {
            ShopZones.Zone z = f.zone();
            player.displayClientMessage(Component.translatable("tcgshop.core_sell.partner_key", z.ownerName,
                    Component.translatable("tcgshop.shop.tier." + z.tierInfo().key), z.size(), z.size()).withStyle(ChatFormatting.RED), false);
            return;
        }
        player.displayClientMessage(Component.translatable("tcgshop.sell.core_linked_other").withStyle(ChatFormatting.RED), false);
    }

    /**
     * 1.2 (D5): the key of the player's own dormant shop was not sold: say which shop it is and offer the clean path,
     * restore it (place the core) or "[Abandon it]" (asks for a confirmation, pays out its till; the key then becomes a plain
     * core that sells normally). Before 1.2 this was a single red line and, after abandoning, the core stayed locked.
     */
    static void sayLockedKey(ServerPlayer player, @org.jetbrains.annotations.Nullable java.util.UUID zone) {
        ShopOpenClose.Found f = zone == null ? null : ShopOpenClose.find(player.getServer(), zone);
        if (f == null || !f.zone().dormant) {
            player.displayClientMessage(Component.translatable("tcgshop.sell.core_linked").withStyle(ChatFormatting.RED), false);
            return;
        }
        ShopZones.Zone z = f.zone();
        player.displayClientMessage(Component.translatable("tcgshop.core_sell.locked", Component.translatable("tcgshop.shop.tier." + z.tierInfo().key),
                z.size(), z.size(), PriceService.format(z.balance)).withStyle(ChatFormatting.RED), false);
        player.displayClientMessage(Component.translatable("tcgshop.core_sell.locked_how").withStyle(ChatFormatting.GRAY).append(" ")
                .append(ShopOpenClose.abandonButton(z)), false);
    }

    private static void sellEmeralds(ServerPlayer player) {
        int n = 0;
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.is(Items.EMERALD)) { n += st.getCount(); inv.setItem(i, ItemStack.EMPTY); }
            else if (st.is(Items.EMERALD_BLOCK)) { n += st.getCount() * 9; inv.setItem(i, ItemStack.EMPTY); }
        }
        if (n == 0) {
            player.displayClientMessage(Component.translatable("tcgshop.sell.no_emeralds").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        long total = (long) Math.floor(n * VanillaPrices.price(new ItemStack(Items.EMERALD)));
        CobbleDollarsBridge.add(player, total);
        player.displayClientMessage(Component.translatable("tcgshop.sell.emeralds", n, Component.literal(PriceService.format(total)).withStyle(ChatFormatting.GOLD)), false);
        player.level().playSound(null, player.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.PLAYERS, 0.8f, 1.1f);
    }

    // ------------------------------------------------------------------ starter kit

    /** The first time you join: 5 random sealed packs from any collection. */
    public static void starterKit(ServerPlayer player) {
        if (!TcgShopConfig.INSTANCE.starterPacks || player.getTags().contains(STARTER_TAG)) return;
        List<Item> sealed = new ArrayList<>();
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet())
            if (CardInfo.NS.equals(id.getNamespace()) && id.getPath().contains("/sealed_") && !dev.tcgshop.shop.PackLock.locked(id)) sealed.add(BuiltInRegistries.ITEM.get(id));
        if (sealed.isEmpty()) return;
        player.addTag(STARTER_TAG);
        int n = Math.max(0, TcgShopConfig.INSTANCE.starterPackCount);
        for (int i = 0; i < n; i++) player.getInventory().placeItemBackInInventory(new ItemStack(sealed.get(player.getRandom().nextInt(sealed.size()))));
        player.displayClientMessage(Component.translatable("tcgshop.starter.packs", n).withStyle(ChatFormatting.GOLD), false);
        player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.4f);
    }
}
