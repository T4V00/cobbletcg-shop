package dev.tcgshop.phone;

import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopServer;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * 2.1.1: the Basic Phone (item {@code tcgshop:basic_phone}), a survival-craftable starter phone that only has the Market
 * (plus the Upgrades app, which here only offers the upgrade into the full TCG Phone).
 *
 * <p>It is a separate item, not a phone tier: tiers belong to the PLAYER (PhoneState), so a "tier below Basic" would
 * have to live on the player too and would change every existing save. Instead, the phone runs in "basic mode" whenever
 * the player carries a Basic Phone and no TCG Phone ({@link #basicMode}); PhoneUpgrades.sync tells the client
 * ({@code "basic"}), which then shows only {@link #APPS}. Server side, the Basic Phone only opens the phone Market
 * (TcgShop StoreBuyPayload source -1, {@link #canUseMarket}) and the upgrade ({@link #upgrade}); every other phone
 * handler keeps requiring a real TCG Phone (PhoneUpgrades.hasPhone and the existing TCG_PHONE checks), so nothing else
 * is reachable with it.</p>
 *
 * <p>Upgrading (2.1.1: only the paid in-phone button, or buying a TCG Phone in the Market; no recipe) swaps the item for a
 * TCG Phone. The phone tier, collection, shops, messages and so on are stored per player, so they are kept as they are;
 * the stack's custom name is copied too.</p>
 */
public final class BasicPhone {
    private BasicPhone() {}

    /** Apps the Basic Phone shows (the client hides every other one; the server never served them to it). */
    public static final Set<String> APPS = Set.of("market", "upgrades", "furncall"); // 2.4.0: + the Furniture Seller call (first cash register, displays)

    /** Whether an app key is available on the Basic Phone. */
    public static boolean allows(String app) {
        return APPS.contains(app);
    }

    public static boolean hasFull(ServerPlayer p) {
        return PhoneUpgrades.hasPhone(p);
    }

    public static boolean hasBasic(ServerPlayer p) {
        return p.getInventory().contains(st -> st.is(TcgItems.BASIC_PHONE));
    }

    /** Basic mode: a Basic Phone and no TCG Phone in the inventory. */
    public static boolean basicMode(ServerPlayer p) {
        return !hasFull(p) && hasBasic(p);
    }

    /** May this player buy from the phone Market? (a TCG Phone, or a Basic Phone). */
    public static boolean canUseMarket(ServerPlayer p) {
        return hasFull(p) || hasBasic(p);
    }

    /** Price of the in-phone upgrade: the TCG Phone's own store price (config: economy fixed prices, default 5,000). */
    public static long upgradeCost() {
        // 2.1.1: the same figure as the phone Market (PHONE_FACTOR + store sale event), so the button never costs more
        return Math.max(0, ShopServer.storePrice(new ItemStack(TcgItems.TCG_PHONE), ShopServer.PHONE_FACTOR));
    }

    /** The TCG Phone a Basic Phone stack becomes (custom name kept). Pure: the selftest uses it. */
    public static ItemStack upgradedStack(ItemStack basic) {
        ItemStack out = new ItemStack(TcgItems.TCG_PHONE);
        Component name = basic.get(DataComponents.CUSTOM_NAME);
        if (name != null) out.set(DataComponents.CUSTOM_NAME, name);
        return out;
    }

    /** phone_act {a:"basic_upgrade"}: pays the TCG Phone's price and swaps the carried Basic Phone for a TCG Phone. */
    static void upgrade(ServerPlayer p) {
        if (!basicMode(p)) { // already has a TCG Phone (or no Basic Phone at all): nothing to upgrade
            PhoneUpgrades.sync(p, null, null);
            return;
        }
        if (Loans.blocksPhonePurchase(p)) return; // like every other phone purchase while a loan is active
        Inventory inv = p.getInventory();
        int slot = -1;
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(TcgItems.BASIC_PHONE)) { slot = i; break; }
        if (slot < 0) return;
        long cost = upgradeCost();
        if (cost > 0) {
            if (!CobbleDollarsBridge.isAvailable()) {
                p.displayClientMessage(Component.translatable("tcgshop.sell.no_bank").withStyle(ChatFormatting.RED), true);
                PhoneStore.sendResult(p, PhoneStore.NO_BANK, -1, new ItemStack(TcgItems.TCG_PHONE), 1, cost, 0);
                return;
            }
            long balance = CobbleDollarsBridge.getBalance(p);
            if (!CobbleDollarsBridge.tryCharge(p, cost)) {
                p.displayClientMessage(Component.translatable("tcgshop.shop.no_money", PriceService.format(cost)).withStyle(ChatFormatting.RED), true);
                p.level().playSound(null, p.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.6f, 1f);
                PhoneStore.sendResult(p, PhoneStore.NO_MONEY, -1, new ItemStack(TcgItems.TCG_PHONE), 1, cost, 0, balance);
                return;
            }
        }
        ItemStack old = inv.getItem(slot);
        ItemStack phone = upgradedStack(old);
        old.shrink(1);
        if (old.isEmpty()) inv.setItem(slot, phone);
        else inv.placeItemBackInInventory(phone);
        p.displayClientMessage(Component.translatable("tcgshop.basicphone.upgraded",
                Component.literal(PriceService.format(cost)).withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.GREEN), false);
        p.level().playSound(null, p.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.2f);
        PhoneStore.sendResult(p, PhoneStore.BOUGHT, -1, phone, 1, cost, 0);
        // refresh the open phone: the next sync says "basic": false, so the full home screen comes back
        ShopServer.openStore(p, -1, ShopServer.phoneCatalog(), ShopServer.PHONE_FACTOR, true);
    }
}
