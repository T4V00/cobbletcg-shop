package dev.tcgshop.shop;

import dev.tcgshop.EconomyConfig;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.1: reselling old shop cores (shop_core_&lt;tier&gt;, e.g. the one handed back when a shop is upgraded) through the phone's
 * quick sell and the Wholesaler, at {@link EconomyConfig#coreResaleRate} of what that core costs to buy
 * ({@link ShopServer#priceOf}, so an admin's itemPrices override is followed).
 * A core linked to a dormant shop ({@link TcgBlocks#SHOP_LINK}, Feature "dormant shops") is never bought while that shop
 * still exists: it is the owner's only way to restore it. A stale link (shop abandoned) sells like a plain core.
 * Tiers that can be crafted (Paper: data/tcgshop/recipe/shop_core_paper.json) are never bought, or crafting and reselling
 * them would turn the ingredients (a diamond) into money with no limit. The rate is capped at {@link #maxRate()} so that
 * buying a core during the biggest store sale and reselling it never makes a profit.
 * Shared by client (grid prices) and server (the sale itself).
 */
public final class CoreResale {
    private CoreResale() {}

    /** Is it a shop core item (any tier, linked or not)? */
    public static boolean isCore(ItemStack st) {
        return st != null && !st.isEmpty() && st.getItem() instanceof ShopCoreItem;
    }

    /** Zone id a linked core points at, or null for a plain core / any other item. */
    @Nullable
    public static UUID linkedZone(ItemStack st) {
        if (!isCore(st)) return null;
        CompoundTag l = st.get(TcgBlocks.SHOP_LINK);
        return l != null && l.hasUUID("zone") ? l.getUUID("zone") : null;
    }

    /** Core tiers that have a crafting recipe: never resold (no ingredients-to-money loop). */
    public static final java.util.Set<ShopTier> CRAFTED_TIERS = java.util.EnumSet.of(ShopTier.PAPER);

    /** Highest allowed resale rate: 1 minus the biggest store sale (Discounts.PERCENTS, 50 %), so no buy-low / resell loop. */
    public static double maxRate() {
        int max = 0;
        for (int p : Discounts.PERCENTS) max = Math.max(max, p);
        return Math.max(0, 1 - max / 100.0);
    }

    /** Resale rate (clamped to 0..maxRate; 0 = cores are not bought). */
    public static double rate() {
        return Math.max(0, Math.min(maxRate(), EconomyConfig.INSTANCE.coreResaleRate));
    }

    /** The tier of a core item, or null for any other item. */
    @Nullable
    public static ShopTier tierOf(ItemStack st) {
        return isCore(st) && ((ShopCoreItem) st.getItem()).getBlock() instanceof ShopCoreBlock b ? b.tier : null;
    }

    /** Can this core be resold at all (a core of a tier that cannot be crafted)? */
    public static boolean resellable(ItemStack st) {
        ShopTier t = tierOf(st);
        return t != null && !CRAFTED_TIERS.contains(t);
    }

    /** What one core of this tier pays (0 = not bought: not a core, a crafted tier, or resale off). */
    public static long unitPrice(ItemStack st) {
        if (!resellable(st) || rate() <= 0) return 0;
        return Math.max(1, Math.round(ShopServer.priceOf(st.copyWithCount(1), 1.0) * rate()));
    }

    /** Server: is this core still the key of a dormant shop (so it must not be sold)? */
    public static boolean lockedByDormantShop(MinecraftServer server, ItemStack st) {
        return dormantOwner(server, st) != null;
    }

    /** Server: owner of the dormant shop this core is still the key of, or null (plain core, stale link, active shop). */
    @Nullable
    public static UUID dormantOwner(MinecraftServer server, ItemStack st) {
        UUID id = linkedZone(st);
        if (id == null || server == null) return null;
        ShopOpenClose.Found f = ShopOpenClose.find(server, id);
        return f != null && f.zone().dormant ? f.zone().owner : null;
    }

    // ------------------------------------------------------------------ 1.2 (D5): stale links

    /** Drops a core's shop link (and its glint): it becomes a plain core of the same tier. */
    public static void unlink(ItemStack st) {
        st.remove(TcgBlocks.SHOP_LINK);
        st.remove(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
    }

    /**
     * Server: does this core carry a link that no longer points at a dormant shop (the shop was abandoned, restored with
     * another copy of the key, or deleted)? Such a core works like a plain one everywhere.
     */
    public static boolean staleLink(MinecraftServer server, ItemStack st) {
        return linkedZone(st) != null && dormantOwner(server, st) == null;
    }

    /** Server: turns every stale linked core in this container (a player's inventory) into a plain core; returns how many stacks changed. */
    public static int unlinkStale(MinecraftServer server, net.minecraft.world.Container inv) {
        if (server == null || inv == null) return 0;
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!staleLink(server, st)) continue;
            unlink(st);
            inv.setChanged();
            n++;
        }
        return n;
    }

    /**
     * Server: every place a player keeps items at hand: the inventory (all slots, armour and offhand included), the item on
     * the cursor of an open menu, the ender chest and the container of the open menu (a chest, a backpack...). Stale keys
     * in any of them become plain cores, so the sell grids never keep one locked as "unknown". Returns how many stacks
     * changed. Containers that are not open stay as they are until the core is taken out (then this catches it).
     */
    public static int unlinkStale(MinecraftServer server, net.minecraft.server.level.ServerPlayer player) {
        if (server == null || player == null) return 0;
        int n = unlinkStale(server, player.getInventory()) + unlinkStale(server, player.getEnderChestInventory());
        net.minecraft.world.inventory.AbstractContainerMenu menu = player.containerMenu;
        if (menu != null) {
            ItemStack carried = menu.getCarried();
            if (staleLink(server, carried)) { unlink(carried); n++; }
            if (menu != player.inventoryMenu) {
                java.util.Set<net.minecraft.world.Container> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
                seen.add(player.getInventory());
                seen.add(player.getEnderChestInventory());
                for (net.minecraft.world.inventory.Slot slot : menu.slots) {
                    if (seen.contains(slot.container)) continue;
                    ItemStack st = slot.getItem();
                    if (!staleLink(server, st)) continue;
                    unlink(st);
                    slot.setChanged();
                    n++;
                }
            }
            if (n > 0) menu.broadcastChanges();
        }
        return n;
    }

    /**
     * Why a core can't be picked in a sell grid, as a lang key, or null if it can (shared by the client grids and the
     * selftest). knownZone answers "is that shop known here, and is it dormant?": TRUE = a known dormant shop (the key is
     * locked), FALSE = a known active shop (stale link: sells as a plain core), null = unknown (someone else's dormant
     * shop, or one not synced to this client: locked, the server unlinks stale keys in inventories within 2 s).
     */
    @Nullable
    public static String gridLockReason(ItemStack st, java.util.function.Function<UUID, Boolean> knownZone) {
        UUID id = linkedZone(st);
        if (id == null) return null;
        Boolean dormant = knownZone.apply(id);
        if (dormant == null) return "tcgshop.sell.core_unknown_tip";
        return dormant ? "tcgshop.sell.core_locked_tip" : null;
    }
}
