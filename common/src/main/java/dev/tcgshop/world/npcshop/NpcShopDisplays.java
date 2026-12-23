package dev.tcgshop.world.npcshop;

import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopDisplayBlock;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.ShopServer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/**
 * 1.9.0: right-clicks on the displays of a village card shop (hook in ShopDisplayBlock.useWithoutItem, before the
 * player-shop logic). A normal click buys one unit at the display's price (x Wanted.priceFactor); the money goes
 * nowhere (the owner is {@link NpcShopState#NPC_SHOP_UUID}). Sneak + right-click on any stocked slot (2.1.1: any
 * fixture, any item, anything in hand) hands over to ShopTheft.trySteal (confirm, then the alarm). Closed (crime scene),
 * alarmed or banned: no sale.
 */
public final class NpcShopDisplays {
    private NpcShopDisplays() {}

    /** 2.1.1: players who already got the "how to steal" tip this session. */
    private static final java.util.Set<java.util.UUID> TIPPED = new java.util.HashSet<>();

    /**
     * 2.1.1 (ShopTheft.register calls it): sneak + right-click on a village shop display with ANYTHING in either hand.
     * Vanilla never calls a block's use handlers while the player sneaks holding an item in either hand (an off-hand
     * torch / shield / phone was enough to make stealing silently do nothing), so this UseBlockCallback catches the
     * sneak click first, on both sides: the client answers SUCCESS (swing + the packet), the server runs onUse.
     * The display's owner is synced to the client (update tag), so player-shop and home displays are never touched.
     */
    public static void register() {
        dev.masterball.api.platform.event.PlayerEvents.USE_BLOCK.register((player, world, hand, hit) -> {
            if (hand != net.minecraft.world.InteractionHand.MAIN_HAND || player.isSpectator() || !player.isShiftKeyDown())
                return net.minecraft.world.InteractionResult.PASS;
            net.minecraft.core.BlockPos pos = hit.getBlockPos();
            net.minecraft.world.level.block.state.BlockState state = world.getBlockState(pos);
            if (!(state.getBlock() instanceof ShopDisplayBlock b) || b.home) return net.minecraft.world.InteractionResult.PASS;
            net.minecraft.core.BlockPos master = b.master(state, pos);
            if (!(world.getBlockEntity(master) instanceof ShopDisplayBlockEntity be) || !NpcShopState.NPC_SHOP_UUID.equals(be.owner))
                return net.minecraft.world.InteractionResult.PASS;
            if (player instanceof ServerPlayer sp && world instanceof ServerLevel)
                onUse(sp, be, b.slotFor(state, master, hit, sp.getEyePosition(), be));
            return net.minecraft.world.InteractionResult.SUCCESS;
        });
        dev.masterball.api.platform.event.PlayerEvents.LEAVE.register(p -> TIPPED.remove(p.getUUID()));
        dev.masterball.api.platform.event.ServerEvents.STOPPING.register(s -> TIPPED.clear());
    }

    /** 2.1.1: the once-per-session tip (chat, so the purchase's action-bar line can't hide it). */
    static void tip(ServerPlayer sp) {
        if (!dev.tcgshop.theft.TheftConfig.INSTANCE.shopTheftEnabled || !TIPPED.add(sp.getUUID())) return;
        sp.displayClientMessage(Component.translatable("tcgshop.theft.tip").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
    }

    /** true = it was an NPC shop display and the click was handled. */
    public static boolean onUse(ServerPlayer sp, ShopDisplayBlockEntity be, int slot) {
        if (!NpcShopState.NPC_SHOP_UUID.equals(be.owner)) return false;
        ServerLevel w = sp.serverLevel();
        NpcShopState state = NpcShopState.get(w);
        NpcShopState.Shop shop = state.shopAt(be.getBlockPos());
        if (shop == null) { // an orphan NPC fixture (selftest leftovers, /clone): never sells, never edits
            sp.displayClientMessage(Component.translatable("tcgshop.lcs.closed").withStyle(ChatFormatting.GRAY), true);
            return true;
        }
        ItemStack st = slot >= 0 && slot < be.getContainerSize() ? be.getItem(slot) : ItemStack.EMPTY;
        // 2.1.1: any item on any fixture can be stolen (cards, packs, sealed products, boxes), whatever the player holds;
        // trySteal answers false only when theft is off (config) and the click then buys as usual
        if (sp.isShiftKeyDown() && !st.isEmpty() && dev.tcgshop.theft.ShopTheft.trySteal(sp, be, slot, shop.id)) return true;
        if (!sp.isShiftKeyDown()) tip(sp); // 2.1.1
        if (st.isEmpty()) {
            sp.displayClientMessage(Component.translatable("tcgshop.shop.empty_slot").withStyle(ChatFormatting.GRAY), true);
            return true;
        }
        String refusal = refusal(w, sp, shop);
        if (refusal != null) {
            sp.displayClientMessage(Component.translatable(refusal).withStyle(ChatFormatting.RED), true);
            w.playSound(null, be.getBlockPos(), SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.6f, 1f);
            return true;
        }
        long price = Math.round(be.price(slot) * dev.tcgshop.theft.Wanted.priceFactor(w.getServer(), sp.getUUID()));
        if (!CobbleDollarsBridge.isAvailable()) {
            sp.displayClientMessage(Component.translatable("tcgshop.sell.no_bank").withStyle(ChatFormatting.RED), true);
            return true;
        }
        if (!CobbleDollarsBridge.tryCharge(sp, price)) {
            sp.displayClientMessage(Component.translatable("tcgshop.shop.no_money", PriceService.format(price)).withStyle(ChatFormatting.RED), true);
            w.playSound(null, be.getBlockPos(), SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.6f, 1f);
            return true;
        }
        ItemStack bought = be.removeItem(slot, 1);
        sp.getInventory().placeItemBackInInventory(bought.copy());
        sp.displayClientMessage(Component.translatable("tcgshop.shop.bought", bought.getDisplayName(),
                Component.literal(PriceService.format(price)).withStyle(ChatFormatting.GOLD)), true);
        ShopServer.ringRegister(w, be.getBlockPos());
        w.playSound(null, be.getBlockPos(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.8f, 1.4f);
        ShopExclusives.onPurchase(sp, shop, price);
        NpcShops.keeperThanks(w, shop, sp);
        return true;
    }

    /** Lang key of why this player can't buy here right now, or null. */
    static String refusal(ServerLevel w, ServerPlayer sp, NpcShopState.Shop shop) {
        if (!NpcShopConfig.INSTANCE.enabled) return "tcgshop.lcs.disabled";
        if (shop.crimeSceneUntil > w.getGameTime()) return "tcgshop.lcs.crime_scene";
        if (shop.alarmed()) return "tcgshop.lcs.alarm_no_sale";
        if (dev.tcgshop.theft.Wanted.isBanned(w.getServer(), sp.getUUID(), shop.id)) return "tcgshop.lcs.banned";
        return null;
    }
}
