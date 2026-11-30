package dev.tcgshop.binder;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.collection.BinderData;
import dev.tcgshop.collection.BinderTag;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.compat.AccessoriesCompat;
import dev.tcgshop.entity.CollectorTheft;
import dev.tcgshop.item.TcgItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.3.5 (F1): quick ways to put cards into your Binder.
 * <ul>
 *   <li>Right-click with cards in hand (in the air, or on a block / entity that doesn't use them: the client only sees
 *   the use when nothing else took it) opens a Yes / No screen (client.screen.QuickStoreScreen). Yes sends
 *   {@code BinderActionPayload.STORE_HELD} and {@link #storeHeld} files the whole held stack, exactly like pack
 *   cards are filed ({@link CollectionService#store}: own General Binder first, else own Personal Binder).</li>
 *   <li>Inventory drag and drop: a card stack on the cursor clicked onto a General / Personal Binder item
 *   ({@link #stackedOnBinder}, called from the binder items' {@code overrideOtherStackedOnMe}) files the cards into
 *   THAT binder at once. Left click = the whole cursor stack, right click = one card.</li>
 * </ul>
 * Owning a Binder = the same rule as {@link CollectionService#hasCardStorage}: a General or Personal Binder carried in
 * the inventory or the Accessories slots that is bound to you or still unbound. Raw cards, print variants, graded slabs,
 * damaged and counterfeit cards are all accepted (the binders store every card item); cards stolen from a collector who
 * is still hunting for them are refused, as everywhere else.
 */
public final class QuickStore {
    private QuickStore() {}

    /** Does this player own a Binder that {@link CollectionService#store} can file into? Works on both sides. */
    public static boolean hasBinder(Player player) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (usableGeneral(player, inv.getItem(i))) return true;
        for (ItemStack st : AccessoriesCompat.equipped(player, TcgItems.GENERAL_BINDER)) if (usableGeneral(player, st)) return true;
        return !PersonalBinders.ownedOrUnbound(player, null).isEmpty();
    }

    private static boolean usableGeneral(Player player, ItemStack st) {
        return st.is(TcgItems.GENERAL_BINDER) && mine(player, st);
    }

    /** Bound to this player, or not bound yet. */
    private static boolean mine(Player player, ItemStack binder) {
        BinderTag tag = binder.get(TcgItems.BINDER_TAG);
        return tag == null || tag.owner().equals(player.getUUID());
    }

    // ------------------------------------------------------------------ right-click confirm

    /** Server: the player said Yes. Files the whole stack in that hand if it is still the card they were asked about. */
    public static void storeHeld(ServerPlayer player, int handIndex, String expectedId) {
        InteractionHand hand = handIndex == 1 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack held = player.getItemInHand(hand);
        if (!CardInfo.isCard(held) || (expectedId != null && !expectedId.isEmpty() && !CardInfo.id(held).toString().equals(expectedId))) {
            player.displayClientMessage(Component.translatable("tcgshop.quickstore.changed").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (!CollectionService.hasCardStorage(player)) {
            player.displayClientMessage(Component.translatable("tcgshop.quickstore.no_binder").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (CollectorTheft.refuseHot(player, held)) return;
        boolean general = CollectionService.ownedBinderId(player) != null; // Personal Binder filings print their own message
        ItemStack cards = held.copy();
        int n = cards.getCount();
        player.setItemInHand(hand, ItemStack.EMPTY);
        if (!CollectionService.store(player, List.of(cards))) { // can't happen (checked above): never lose the cards
            player.setItemInHand(hand, cards);
            player.displayClientMessage(Component.translatable("tcgshop.quickstore.no_binder").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (general) player.displayClientMessage(Component.translatable("tcgshop.quickstore.stored", n).withStyle(ChatFormatting.GREEN), true);
        sound(player);
    }

    // ------------------------------------------------------------------ drag and drop in the inventory

    /**
     * Client: true while this player's container clicks never reach the server (the creative inventory screen runs
     * them on the client only and syncs slots with creative set-slot packets). Drag and drop then falls back to the
     * plain vanilla swap instead of swallowing the click; filing by drag and drop works in survival / adventure menus
     * (and in any server-backed menu a creative player opens). Set by TcgShopClient (client classes stay out of here).
     */
    public static java.util.function.Predicate<Player> clientOnlyClicks = p -> false;

    /**
     * Binder items' {@code overrideOtherStackedOnMe}: cards on the cursor clicked onto this binder. Returns true when
     * the click is taken (vanilla then neither swaps nor picks up). The client only predicts "taken" and leaves the
     * cursor alone; the server files the cards and its menu sync updates the client's cursor. Exception: client-only
     * clicks ({@link #clientOnlyClicks}, the creative inventory) are not taken, so vanilla swaps as usual.
     */
    public static boolean stackedOnBinder(ItemStack binder, ItemStack cursor, Slot slot, ClickAction action, Player player, SlotAccess access) {
        if (cursor.isEmpty() || !CardInfo.isCard(cursor) || !slot.allowModification(player)) return false;
        if (!binder.is(TcgItems.GENERAL_BINDER) && !binder.is(TcgItems.PERSONAL_BINDER)) return false;
        if (!mine(player, binder)) return false; // somebody else's binder: plain vanilla click (swap)
        if (!(player instanceof ServerPlayer sp)) return !clientOnlyClicks.test(player);
        if (CollectorTheft.refuseHot(sp, cursor)) return true;
        int n = action == ClickAction.SECONDARY ? 1 : cursor.getCount();
        ItemStack cards = cursor.copyWithCount(n);
        List<ItemStack> back = new ArrayList<>();
        int filed;
        if (binder.is(TcgItems.GENERAL_BINDER)) {
            BinderData d = CollectionService.bind(sp, binder);
            if (d == null) return false;
            CollectionService.storeInto(sp, d, List.of(cards));
            filed = n;
            sp.displayClientMessage(Component.translatable("tcgshop.quickstore.dropped", n).withStyle(ChatFormatting.GREEN), true);
        } else {
            BinderServer.storePersonalInto(sp, binder, List.of(cards), back::add); // prints its own "filed / full" message
            int left = 0;
            for (ItemStack b : back) left += b.getCount();
            filed = n - left;
        }
        // what was not filed (full Personal Binder) stays on the cursor; anything odd goes to the inventory
        ItemStack rest = cursor.copyWithCount(cursor.getCount() - n);
        for (ItemStack b : back) {
            if (rest.isEmpty() && CardInfo.isCard(b)) rest = b.copy();
            else if (ItemStack.isSameItemSameComponents(rest, b) && rest.getCount() + b.getCount() <= rest.getMaxStackSize()) rest.grow(b.getCount());
            else sp.getInventory().placeItemBackInInventory(b);
        }
        access.set(rest);
        if (filed > 0) sound(sp);
        return true;
    }

    private static void sound(ServerPlayer player) {
        player.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.9f, 1.15f);
        player.playNotifySound(SoundEvents.BUNDLE_INSERT, SoundSource.PLAYERS, 0.6f, 1.0f);
    }
}
