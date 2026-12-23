package dev.tcgshop.binder;

import dev.masterball.api.platform.Net;
import dev.tcgshop.advancement.CardAdvancements;
import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.tcgshop.collection.BinderData;
import dev.tcgshop.collection.BinderRegistry;
import dev.tcgshop.collection.BinderSlots;
import dev.tcgshop.collection.BinderTag;
import dev.tcgshop.collection.CardCollection;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.collection.Titles;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.network.BinderActionPayload;
import dev.tcgshop.network.OpenBinderPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Server: opening binders and applying the actions that come from their screens. */
public final class BinderServer {
    /** Prefix of the "wanted card" slots in the Personal Binder (they don't consume cards). */
    public static final String WISH = "wish:";

    private BinderServer() {}

    public static void openGeneral(ServerPlayer player, @Nullable ItemStack stack) {
        if (stack == null && CollectionService.ownedBinderId(player) == null) {
            // No General Binder: the binder key opens the Personal Binder (1.0 starter binder, e.g. in the accessory slot)
            ItemStack personal = PersonalBinders.ownedOrUnbound(player, null);
            if (!personal.isEmpty()) {
                openPersonal(player, personal, InteractionHand.MAIN_HAND);
                return;
            }
        }
        if (CollectionService.openGeneral(player, stack)) send(player, new OpenBinderPayload(0, 0, List.of()));
    }

    public static void openPersonal(ServerPlayer player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        if (!st.is(TcgItems.PERSONAL_BINDER)) return;
        openPersonal(player, st, hand);
    }

    private static void openPersonal(ServerPlayer player, ItemStack st, InteractionHand hand) {
        BinderTag tag = st.get(TcgItems.BINDER_TAG);
        if (tag == null) {
            st.set(TcgItems.BINDER_TAG, new BinderTag(UUID.randomUUID(), player.getUUID(), player.getName().getString()));
            player.displayClientMessage(Component.translatable("tcgshop.binder.bound").withStyle(ChatFormatting.GREEN), true);
        } else if (!tag.owner().equals(player.getUUID())) {
            player.displayClientMessage(Component.translatable("tcgshop.binder.foreign", tag.ownerName()).withStyle(ChatFormatting.RED), true);
            return;
        }
        PersonalBinderData d = st.getOrDefault(TcgItems.PERSONAL_BINDER_DATA, PersonalBinderData.DEFAULT);
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < d.slots().size(); i++) {
            String s = d.slots().get(i);
            if (s.isEmpty() || s.startsWith(WISH) || CardCatalog.isRemovedId(s)) continue;
            ItemStack sp = d.special(i);
            if (sp != null && dev.tcgshop.grading.Grading.isGradedOrDamaged(sp)) continue; // graded slabs and damaged cards don't count
            ids.add(s);
        }
        CardAdvancements.credit(player, CollectionService.playerData(player), null, ids);
        CardAdvancements.grant(player, "first_binder");
        CollectionService.syncFull(player); // the drawer shows the cards in your General Binder (1.4.0, O: whole collection on open)
        List<String> unlocked = new ArrayList<>();
        for (BinderStyles.Style s : BinderStyles.ALL) {
            if (s.advancement() == null || CardAdvancements.isDone(player, s.advancement())) unlocked.add(s.kind() + "=" + s.id());
        }
        send(player, new OpenBinderPayload(1, hand.ordinal(), unlocked));
    }

    /** 1.2: last game time a player asked for a collection sync (at most one per second). */
    private static final java.util.Map<java.util.UUID, Long> SYNC_AT = new java.util.HashMap<>();
    /** 2.0.0: last game time a player auto-filled (at most twice a second). */
    private static final java.util.Map<java.util.UUID, Long> FILL_AT = new java.util.HashMap<>();

    public static void handle(BinderActionPayload p, ServerPlayer player) {
        switch (p.action()) {
            case BinderActionPayload.OPEN_GENERAL -> openGeneral(player, null);
            case BinderActionPayload.WITHDRAW -> CollectionService.withdraw(player, p.arg(), p.amount());
            case BinderActionPayload.WITHDRAW_MANY -> CollectionService.withdrawMany(player, p.arg());
            case BinderActionPayload.DEPOSIT_ALL -> CollectionService.depositAll(player);
            case BinderActionPayload.MARK_SEEN -> CollectionService.markSeen(player, Arrays.asList(p.arg().split(",")));
            case BinderActionPayload.CLEAR_FRESH -> CollectionService.clearFresh(player, p.arg());
            case BinderActionPayload.WISH_TOGGLE -> CollectionService.toggleWish(player, p.arg());
            case BinderActionPayload.WISH_MANY -> CollectionService.wishMany(player, p.arg()); // 2.0.0: "Wishlist missing"
            case BinderActionPayload.SYNC -> { // 1.2: a screen offering cards wants the "owned" badges up to date
                long now = player.serverLevel().getGameTime();
                Long last = SYNC_AT.get(player.getUUID());
                if (last == null || now - last >= 20 || now < last) {
                    SYNC_AT.put(player.getUUID(), now);
                    if (SYNC_AT.size() > 512) SYNC_AT.clear();
                    CollectionService.sync(player);
                }
            }
            case BinderActionPayload.STORE_HELD -> QuickStore.storeHeld(player, p.amount(), p.arg()); // 1.3.5 (F1)
            case BinderActionPayload.TITLE_SET -> {
                Titles.select(player, p.arg());
                CollectionService.sync(player);
            }
            case BinderActionPayload.PERSONAL_PLACE, BinderActionPayload.PERSONAL_REMOVE,
                 BinderActionPayload.PERSONAL_ADD_PAGE, BinderActionPayload.PERSONAL_STYLE,
                 BinderActionPayload.PERSONAL_REMOVE_MANY, BinderActionPayload.PERSONAL_MOVE,
                 BinderActionPayload.PERSONAL_DEPOSIT, BinderActionPayload.PERSONAL_LAYOUT,
                 BinderActionPayload.PERSONAL_PAGE_NAME, BinderActionPayload.PERSONAL_AUTOFILL -> personal(p, player);
            default -> {}
        }
    }

    /**
     * Personal Binder actions. Cards move between your General Binder and the personal one; without a General Binder
     * (1.0 starter binder) they come from and go back to the inventory.
     */
    private static void personal(BinderActionPayload p, ServerPlayer player) {
        ItemStack st = PersonalBinders.owned(player, null);
        if (st.isEmpty()) return;
        PersonalBinderData d = st.getOrDefault(TcgItems.PERSONAL_BINDER_DATA, PersonalBinderData.DEFAULT);
        BinderData general = CollectionService.ownedBinder(player);
        boolean generalChanged = false;
        // 2.0.0: layout / page names live in their own component (PersonalBinderData codecs unchanged)
        PersonalBinderMeta meta = st.get(BinderComponents.META);
        if (meta == null) meta = PersonalBinderMeta.DEFAULT;
        PersonalBinderMeta newMeta = meta;
        int lay = meta.layout();

        switch (p.action()) {
            case BinderActionPayload.PERSONAL_LAYOUT -> { // 2.0.0: 4 / 9 / 12 pockets per page
                int l = p.amount();
                if (l != 4 && l != 9 && l != 12) return;
                newMeta = meta.withLayout(l);
                if (!d.fixedSize()) d = d.withMinSlots(BinderUi.alignUp(d.slots().size(), l)); // whole pages in the new layout
            }
            case BinderActionPayload.PERSONAL_PAGE_NAME -> { // 2.0.0: amount = first pocket of the page
                int first = p.amount();
                if (first < 0 || first >= d.slots().size() || first % lay != 0 || p.arg().length() > 200) return;
                newMeta = meta.withPageName(first, p.arg());
                if (newMeta == meta) return;
            }
            case BinderActionPayload.PERSONAL_AUTOFILL -> { // 2.0.0: file a whole set in collector-number order
                long now = player.serverLevel().getGameTime();
                Long last = FILL_AT.get(player.getUUID());
                if (last != null && now - last < 10 && now >= last) return; // at most twice a second
                FILL_AT.put(player.getUUID(), now);
                if (FILL_AT.size() > 512) FILL_AT.clear();
                List<String> ids = BinderUi.setCardIds(p.arg());
                if (ids.isEmpty()) return;
                if (ids.size() > BinderUi.MAX_IDS_PER_ACTION) ids = ids.subList(0, BinderUi.MAX_IDS_PER_ACTION);
                final BinderData g = general;
                // availability is read from the live General Binder inside this same server-thread action, and every
                // taken copy is removed right below before anything else can run: no window for duplication
                BinderUi.Fill fill = BinderUi.autofill(d, lay, ids, id -> g == null ? 0 : g.count(id));
                if (!fill.taken().isEmpty()) {
                    // re-check every copy before touching anything: all or nothing
                    java.util.Map<String, Integer> need = new java.util.HashMap<>();
                    for (String id : fill.taken()) need.merge(id, 1, Integer::sum);
                    for (java.util.Map.Entry<String, Integer> e : need.entrySet())
                        if (general == null || general.count(e.getKey()) < e.getValue()) return;
                    for (String id : fill.taken()) general.remove(id, 1);
                    dev.tcgshop.TcgShop.LOGGER.debug("[binder] {} auto-filled {}: {} cards, {} wishes", player.getName().getString(), p.arg(),
                            fill.taken().size(), fill.wished());
                }
                d = fill.data();
                generalChanged = !fill.taken().isEmpty();
                player.displayClientMessage(Component.translatable("tcgshop.binderui.autofill_done", fill.taken().size(), fill.wished(), fill.already())
                        .withStyle(ChatFormatting.GREEN), true);
                if (fill.noRoom() > 0) player.displayClientMessage(Component.translatable(d.fixedSize() ? "tcgshop.binderui.autofill_full_fixed"
                        : "tcgshop.binderui.autofill_full", fill.noRoom()).withStyle(ChatFormatting.RED), false);
            }
            case BinderActionPayload.PERSONAL_PLACE -> {
                int slot = p.amount();
                if (slot < 0 || slot >= d.limit()) return;
                String arg = p.arg();
                boolean wish = arg.startsWith(WISH);
                ResourceLocation id = ResourceLocation.tryParse(wish ? arg.substring(WISH.length()) : arg);
                if (id == null || !CardInfo.isCard(id)) return;
                if (!wish) {
                    if (general == null) {
                        player.displayClientMessage(Component.translatable("tcgshop.binder.need").withStyle(ChatFormatting.RED), true);
                        return;
                    }
                    if (general.count(arg) <= 0) return; // you don't have it in the General Binder
                }
                String prev = d.slots().get(slot);
                if (isRealCard(prev) && !returnCard(player, general, prev, d.special(slot))) return;
                if (!wish) general.remove(arg, 1);
                d = d.withSlot(slot, arg);
                generalChanged = true;
            }
            case BinderActionPayload.PERSONAL_REMOVE -> {
                int slot = p.amount();
                if (slot < 0 || slot >= d.slots().size() || d.slots().get(slot).isEmpty()) return;
                String prev = d.slots().get(slot);
                // wishes and TCG Pocket cards (removed) just empty the slot
                if (isRealCard(prev) && !returnCard(player, general, prev, d.special(slot))) return;
                d = d.withSlot(slot, "");
                generalChanged = true;
            }
            case BinderActionPayload.PERSONAL_REMOVE_MANY -> {
                Set<Integer> slots = new LinkedHashSet<>();
                for (String s : p.arg().split(",")) {
                    try { slots.add(Integer.parseInt(s.trim())); } catch (NumberFormatException ignored) {}
                    if (slots.size() >= d.slots().size()) break;
                }
                int moved = 0, stayed = 0;
                for (int slot : slots) {
                    if (slot < 0 || slot >= d.slots().size()) continue;
                    String prev = d.slots().get(slot);
                    if (prev.isEmpty()) continue;
                    if (isRealCard(prev)) {
                        if (stayed > 0 || !returnCard(player, general, prev, d.special(slot), false)) { stayed++; continue; }
                        moved++;
                    }
                    d = d.withSlot(slot, "");
                }
                if (moved > 0) player.displayClientMessage(Component.translatable(general != null ? "tcgshop.personal.took_many_general" : "tcgshop.personal.took_many_inv",
                        moved).withStyle(ChatFormatting.GREEN), true);
                if (stayed > 0) player.displayClientMessage(Component.translatable("tcgshop.personal.inv_full_many", stayed).withStyle(ChatFormatting.RED), false);
                generalChanged = true;
            }
            case BinderActionPayload.PERSONAL_MOVE -> {
                int from, to = p.amount();
                try { from = Integer.parseInt(p.arg().trim()); } catch (NumberFormatException e) { return; }
                if (from == to || from < 0 || from >= d.slots().size() || to < 0 || to >= d.limit() || d.slots().get(from).isEmpty()) return;
                d = d.swap(from, to);
            }
            case BinderActionPayload.PERSONAL_DEPOSIT -> d = depositInventory(player, d);
            case BinderActionPayload.PERSONAL_ADD_PAGE -> {
                if (d.fixedSize()) {
                    player.displayClientMessage(Component.translatable("tcgshop.personal.fixed_size", d.capacity()).withStyle(ChatFormatting.RED), true);
                    return;
                }
                if (d.slots().size() >= PersonalBinderData.MAX_SLOTS) return;
                d = d.withMinSlots(BinderUi.alignUp(d.slots().size() + 2 * lay, lay)); // 2.0.0: two pages of the current layout
            }
            case BinderActionPayload.PERSONAL_STYLE -> {
                String[] kv = p.arg().split("=", 2);
                if (kv.length != 2) return;
                BinderStyles.Style s = BinderStyles.find(kv[0], kv[1]);
                if (s == null) return;
                if (s.advancement() != null && !CardAdvancements.isDone(player, s.advancement())) return;
                d = d.withStyle(kv[0], kv[1]);
                CardAdvancements.grant(player, "customize_binder");
            }
            default -> { return; }
        }
        st.set(TcgItems.PERSONAL_BINDER_DATA, d);
        if (newMeta != meta) st.set(BinderComponents.META, newMeta); // 2.0.0
        if (generalChanged && general != null) BinderRegistry.get(player.getServer()).setDirty();
        // 1.3.5: cards filed into this Personal Binder (or moved to the General Binder) may complete a set: checked with the
        // binder data just saved on the stack (depositInventory's own credit ran before the stack was updated)
        if (p.action() == BinderActionPayload.PERSONAL_DEPOSIT || generalChanged) CardAdvancements.rewardCompletedSets(player);
        CollectionService.sync(player);
    }

    private static boolean isRealCard(String slot) {
        return !slot.isEmpty() && !slot.startsWith(WISH) && !CardCatalog.isRemovedId(slot);
    }

    private static boolean returnCard(ServerPlayer player, @Nullable BinderData general, String id, @Nullable ItemStack special) {
        return returnCard(player, general, id, special, true);
    }

    /**
     * A card leaves a pocket: to the General Binder if you have one, otherwise to the inventory. false (and nothing
     * changes) if the inventory has no room.
     */
    private static boolean returnCard(ServerPlayer player, @Nullable BinderData general, String id, @Nullable ItemStack special, boolean warn) {
        if (general != null) {
            if (special != null) general.addSpecial(special, 1);
            else general.add(id, 1);
            return true;
        }
        ItemStack out = special != null ? special.copyWithCount(1) : BinderSlots.stackFor(id, 1);
        if (out.isEmpty()) return true; // the card no longer exists: the pocket is just emptied
        if (CollectionService.giveToInventory(player, out) > 0) {
            if (warn) player.displayClientMessage(Component.translatable("tcgshop.personal.inv_full").withStyle(ChatFormatting.RED), true);
            return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ filing cards into a Personal Binder

    /** Pocket where this card goes: one reserved for it as a wish, else the first free one. -1 if full. */
    private static int pickSlot(PersonalBinderData d, ItemStack card) {
        int w = d.wishSlot(CardInfo.id(card).toString());
        return w >= 0 ? w : d.firstFree();
    }

    private static PersonalBinderData placeOne(PersonalBinderData d, int slot, ItemStack card) {
        return BinderData.isSpecial(card) ? d.withSpecial(slot, card) : d.withSlot(slot, CardInfo.id(card).toString());
    }

    /**
     * Files cards straight into the player's Personal Binder (used by CollectionService.store when they carry no General
     * Binder). Cards that don't fit go to the inventory with a clear "binder full" message. false if they carry no
     * Personal Binder of their own either.
     */
    public static boolean storePersonal(ServerPlayer player, List<ItemStack> cards) {
        ItemStack st = PersonalBinders.ownedOrUnbound(player, null);
        if (st.isEmpty()) return false;
        storePersonalInto(player, st, cards, rest -> player.getInventory().placeItemBackInInventory(rest));
        return true;
    }

    /**
     * 1.3.5 (F1): {@link #storePersonal} into this exact Personal Binder stack (own or unbound: the caller checks; an
     * unbound one is bound here). Whatever is not filed (full binder, non-cards, hot cards) is handed to back.
     */
    public static void storePersonalInto(ServerPlayer player, ItemStack st, List<ItemStack> cards, java.util.function.Consumer<ItemStack> back) {
        if (st.get(TcgItems.BINDER_TAG) == null) {
            st.set(TcgItems.BINDER_TAG, new BinderTag(UUID.randomUUID(), player.getUUID(), player.getName().getString()));
            player.displayClientMessage(Component.translatable("tcgshop.binder.bound").withStyle(ChatFormatting.GREEN), false);
        }
        PersonalBinderData d = st.getOrDefault(TcgItems.PERSONAL_BINDER_DATA, PersonalBinderData.DEFAULT);
        CardCollection pd = CollectionService.playerData(player);
        List<String> credit = new ArrayList<>();
        int filed = 0, left = 0;
        for (ItemStack card : cards) {
            if (card.isEmpty()) continue;
            if (!CardInfo.isCard(card)) { back.accept(card.copy()); continue; }
            // 1.0 beta 3: a card stolen from a collector who is still hunting for it stays in the inventory
            if (dev.tcgshop.entity.CollectorTheft.refuseHot(player, card)) { back.accept(card.copy()); continue; }
            boolean graded = dev.tcgshop.grading.Grading.isGradedOrDamaged(card); // 1.2: damaged cards were counted before grading
            ItemStack rest = card.copy();
            while (!rest.isEmpty()) {
                int slot = pickSlot(d, rest);
                if (slot < 0) break;
                d = placeOne(d, slot, rest);
                rest.shrink(1);
                filed++;
            }
            // 1.3.5: count only what was actually filed (a full binder can be retried endlessly via F1), never counterfeits
            if (!graded && !dev.tcgshop.lategame.staff.Counterfeits.is(card)) pd.totalObtained += card.getCount() - rest.getCount();
            String id = CardInfo.id(card).toString();
            if (!graded && rest.getCount() < card.getCount() && !credit.contains(id)) credit.add(id);
            if (!rest.isEmpty()) {
                left += rest.getCount();
                back.accept(rest);
            }
        }
        st.set(TcgItems.PERSONAL_BINDER_DATA, d);
        if (!credit.isEmpty()) CardAdvancements.credit(player, pd, null, credit);
        else if (filed > 0) CardAdvancements.rewardCompletedSets(player); // 1.3.5: a Personal Binder filing can complete a set
        notifyFiled(player, d, filed, left);
        CollectionService.sync(player); // stats (cards obtained) shown in the binder screens
    }

    /** Personal Binder button: files the inventory cards into free pockets (the rest stays in the inventory). */
    private static PersonalBinderData depositInventory(ServerPlayer player, PersonalBinderData d) {
        Inventory inv = player.getInventory();
        List<String> credit = new ArrayList<>();
        int filed = 0, left = 0;
        boolean hot = false;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack card = inv.getItem(i);
            if (!CardInfo.isCard(card)) continue;
            if (dev.tcgshop.entity.CollectorTheft.isHot(player.getServer(), card)) { hot = true; continue; } // 1.0 beta 3: stays in the inventory
            String id = CardInfo.id(card).toString();
            boolean graded = dev.tcgshop.grading.Grading.isGradedOrDamaged(card); // 1.2: damaged cards were counted before grading
            int before = card.getCount();
            while (!card.isEmpty()) {
                int slot = pickSlot(d, card);
                if (slot < 0) break;
                d = placeOne(d, slot, card);
                card.shrink(1);
                filed++;
            }
            if (!graded && card.getCount() < before && !credit.contains(id)) credit.add(id);
            if (card.isEmpty()) inv.setItem(i, ItemStack.EMPTY);
            else left += card.getCount();
        }
        if (!credit.isEmpty()) CardAdvancements.credit(player, CollectionService.playerData(player), null, credit);
        if (hot) dev.tcgshop.entity.CollectorTheft.sayHot(player);
        if (filed == 0 && left == 0) player.displayClientMessage(Component.translatable("tcgshop.binder.nothing_to_deposit").withStyle(ChatFormatting.GRAY), true);
        else notifyFiled(player, d, filed, left);
        return d;
    }

    private static void notifyFiled(ServerPlayer player, PersonalBinderData d, int filed, int left) {
        if (left > 0) {
            // truly full: say it clearly (chat, not just the action bar) instead of silently leaving cards in the inventory
            player.displayClientMessage(Component.translatable(d.fixedSize() ? "tcgshop.personal.full_store_fixed" : "tcgshop.personal.full_store",
                    left, d.cards(), d.limit()).withStyle(ChatFormatting.RED), false);
        } else if (filed > 0) {
            player.displayClientMessage(Component.translatable("tcgshop.personal.stored", filed, d.cards(), d.limit()).withStyle(ChatFormatting.GREEN), true);
        }
    }

    private static void send(ServerPlayer player, net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        if (Net.INSTANCE.canSend(player, payload.type())) Net.INSTANCE.send(player, payload);
    }
}
