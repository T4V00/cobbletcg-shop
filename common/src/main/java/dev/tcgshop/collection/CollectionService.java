package dev.tcgshop.collection;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.PlayerData;
import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.compat.AccessoriesCompat;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.network.CollectionSyncPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * General Binder: each binder is UNIQUE. When first opened it becomes bound to whoever opens it (id + owner
 * on the item) and its contents are stored in BinderRegistry. If you have two binders, the second one you register
 * starts empty. Another player's binders cannot be opened.
 */
public final class CollectionService {
    public static final PlayerData<CardCollection> PLAYER_DATA = Platform.INSTANCE.playerData(
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "collection"), CardCollection.CODEC, CardCollection::new, true);

    /** Binder each player has open on screen (screen actions go to that one). */
    private static final Map<UUID, UUID> OPEN = new HashMap<>();

    private CollectionService() {}

    public static void init() {
        // 1.4.0 (O, A6-02): what was last sent is per connection
        dev.masterball.api.platform.event.PlayerEvents.JOIN.register(CollectionService::forgetSent);
        dev.masterball.api.platform.event.PlayerEvents.LEAVE.register(CollectionService::forgetSent);
        dev.masterball.api.platform.event.ServerEvents.STOPPED.register(server -> SENT.clear());
    }

    public static CardCollection playerData(ServerPlayer player) {
        return PLAYER_DATA.get(player);
    }

    // ------------------------------------------------------------------ locate / bind binders

    /** All General Binders the player carries (inventory + Accessories slots). */
    public static List<ItemStack> carried(ServerPlayer player) {
        List<ItemStack> out = new ArrayList<>();
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(TcgItems.GENERAL_BINDER)) out.add(inv.getItem(i));
        out.addAll(AccessoriesCompat.equipped(player, TcgItems.GENERAL_BINDER));
        return out;
    }

    public static boolean hasGeneralBinder(ServerPlayer player) {
        return !carried(player).isEmpty();
    }

    /**
     * Binds the binder to the player if it has no owner yet. Returns its contents, or null if it belongs to another player.
     * The first time a player registers a binder, they receive their collection from previous versions of the mod.
     */
    @Nullable
    public static BinderData bind(ServerPlayer player, ItemStack stack) {
        BinderRegistry reg = BinderRegistry.get(player.getServer());
        BinderTag tag = stack.get(TcgItems.BINDER_TAG);
        if (tag == null) {
            UUID id = UUID.randomUUID();
            stack.set(TcgItems.BINDER_TAG, new BinderTag(id, player.getUUID(), player.getName().getString()));
            BinderData d = reg.create(id, player.getUUID(), player.getName().getString());
            CardCollection pd = playerData(player);
            if (!pd.legacyCounts.isEmpty()) { // migration from the previous version
                d.counts.putAll(pd.legacyCounts);
                d.fresh.addAll(pd.legacyFresh);
                pd.legacyCounts.clear();
                pd.legacyFresh.clear();
            }
            reg.setDirty();
            player.displayClientMessage(Component.translatable("tcgshop.binder.bound").withStyle(ChatFormatting.GREEN), true);
            return d;
        }
        if (!tag.owner().equals(player.getUUID())) return null;
        BinderData d = reg.get(tag.id());
        if (d == null) d = reg.create(tag.id(), player.getUUID(), player.getName().getString()); // lost data: empty
        return d;
    }

    /** The player's own binder they carry (if none is bound, binds an unowned one). */
    @Nullable
    public static UUID ownedBinderId(ServerPlayer player) {
        ItemStack unbound = null;
        for (ItemStack st : carried(player)) {
            BinderTag tag = st.get(TcgItems.BINDER_TAG);
            if (tag == null) { if (unbound == null) unbound = st; }
            else if (tag.owner().equals(player.getUUID())) return tag.id();
        }
        if (unbound != null && bind(player, unbound) != null) return unbound.get(TcgItems.BINDER_TAG).id();
        return null;
    }

    @Nullable
    public static BinderData ownedBinder(ServerPlayer player) {
        UUID id = ownedBinderId(player);
        return id == null ? null : BinderRegistry.get(player.getServer()).get(id);
    }

    /** Binder open on screen, if the player still carries it. */
    @Nullable
    private static BinderData openBinder(ServerPlayer player) {
        UUID id = OPEN.get(player.getUUID());
        if (id == null) return null;
        for (ItemStack st : carried(player)) {
            BinderTag tag = st.get(TcgItems.BINDER_TAG);
            if (tag != null && tag.id().equals(id) && tag.owner().equals(player.getUUID())) return BinderRegistry.get(player.getServer()).get(id);
        }
        return null;
    }

    /** Binder for actions: the one open on screen or, failing that, the player's own. */
    @Nullable
    public static BinderData activeBinder(ServerPlayer player) {
        BinderData d = openBinder(player);
        return d != null ? d : ownedBinder(player);
    }

    public static void dirty(ServerPlayer player) {
        BinderRegistry.get(player.getServer()).setDirty();
    }

    // ------------------------------------------------------------------ operations

    /** Opens a specific binder (right click) or the player's own (key). Counts its cards for advancements. */
    public static boolean openGeneral(ServerPlayer player, @Nullable ItemStack stack) {
        BinderData d;
        if (stack != null) {
            d = bind(player, stack);
            if (d == null) {
                BinderTag tag = stack.get(TcgItems.BINDER_TAG);
                player.displayClientMessage(Component.translatable("tcgshop.binder.foreign", tag == null ? "?" : tag.ownerName()).withStyle(ChatFormatting.RED), true);
                return false;
            }
            BinderTag bt = stack.get(TcgItems.BINDER_TAG);
            if (bt == null) return false; // 2.2.1: the stack was emptied/moved mid-use (never NPE the packet handler)
            OPEN.put(player.getUUID(), bt.id());
        } else {
            UUID id = ownedBinderId(player);
            if (id == null) {
                player.displayClientMessage(Component.translatable("tcgshop.binder.need").withStyle(ChatFormatting.RED), true);
                return false;
            }
            OPEN.put(player.getUUID(), id);
            d = BinderRegistry.get(player.getServer()).get(id);
        }
        List<String> ids = new ArrayList<>(d.counts.keySet());
        for (BinderData.Special s : d.specials) { // print variants count toward the collection too (graded slabs don't)
            String id = CardInfo.id(s.stack).toString();
            if (!dev.tcgshop.grading.Grading.isGradedOrDamaged(s.stack) && !ids.contains(id)) ids.add(id);
        }
        CardAdvancements.credit(player, playerData(player), d, ids);
        syncFull(player); // 1.4.0 (O, A6-02): opening a binder gets the whole collection (when anything changed)
        return true;
    }

    /**
     * Can {@link #store} file cards for this player? (an own/unbound General Binder, or failing that an own/unbound
     * Personal Binder such as the 1.0 starter binder). Pack opening should use this instead of only checking the
     * General Binder, so starter players' pack cards go into their Personal Binder.
     */
    public static boolean hasCardStorage(ServerPlayer player) {
        return ownedBinderId(player) != null || !dev.tcgshop.binder.PersonalBinders.ownedOrUnbound(player, null).isEmpty();
    }

    /**
     * Stores cards in the player's own General Binder or, if they carry none, in their Personal Binder (1.0: the
     * starter binder in the accessory slot). Every card item can be filed: plain cards by id, print variants and graded
     * cards as full stacks (before 1.0 those two were silently handed back, which is why "some cards stayed in your hand").
     * Anything that does not fit (full Personal Binder) or is not a card goes to the inventory, with a message.
     * false only if the player carries no binder at all (the caller then gives the cards itself).
     */
    public static boolean store(ServerPlayer player, List<ItemStack> cards) {
        BinderData d = ownedBinder(player);
        if (d == null) return dev.tcgshop.binder.BinderServer.storePersonal(player, cards);
        storeInto(player, d, cards);
        return true;
    }

    /**
     * 1.3.5 (F1): {@link #store} into this exact General Binder (the player's own: the caller checks, e.g. with
     * {@link #bind}). Non-cards and hot cards go back to the inventory.
     */
    public static void storeInto(ServerPlayer player, BinderData d, List<ItemStack> cards) {
        CardCollection pd = playerData(player);
        List<String> newVariants = new ArrayList<>();
        for (ItemStack st : cards) {
            if (st.isEmpty()) continue;
            if (!CardInfo.isCard(st)) { player.getInventory().placeItemBackInInventory(st.copy()); continue; } // never lose a non-card
            // 1.0 beta 3: a card stolen from a collector who is still hunting for it stays in the inventory
            if (dev.tcgshop.entity.CollectorTheft.refuseHot(player, st)) { player.getInventory().placeItemBackInInventory(st.copy()); continue; }
            file(d, pd, st, newVariants);
            if (!dev.tcgshop.grading.Grading.isGradedOrDamaged(st) && !dev.tcgshop.lategame.staff.Counterfeits.is(st)) pd.totalObtained += st.getCount();
        }
        if (!newVariants.isEmpty()) CardAdvancements.credit(player, pd, d, newVariants);
        else CardAdvancements.rewardCompletedSets(player, pd, d); // 1.1: set completion reward as soon as the last card is filed
        dirty(player);
        sync(player);
    }

    /**
     * Files one stack into a General Binder: plain cards by id (marked as new if never seen), variants and graded cards
     * as special stacks. Variant ids not yet counted for advancements are added to creditLater.
     */
    private static void file(BinderData d, CardCollection pd, ItemStack st, List<String> creditLater) {
        String id = CardInfo.id(st).toString();
        if (BinderData.isSpecial(st)) {
            d.addSpecial(st, st.getCount());
            // 1.3: a counterfeit is filed (its own entry) but never credits the card for collection / advancements / sets
            if (!dev.tcgshop.grading.Grading.isGradedOrDamaged(st) && !dev.tcgshop.lategame.staff.Counterfeits.is(st)
                    && !pd.credited.contains(id) && !creditLater.contains(id)) creditLater.add(id);
            return;
        }
        if (d.count(id) == 0 && !pd.credited.contains(id)) d.fresh.add(id);
        d.add(id, st.getCount());
    }

    /** Upper bound of cards per withdraw request (a full inventory of stacks). */
    private static final int MAX_WITHDRAW = 64 * 36;
    /** Upper bound of entries per batch request (the client splits bigger selections into several packets). */
    private static final int MAX_BATCH = 400;

    /** Withdraws copies of one card. id = card id, or "#" + signature for a special card (variant / graded). */
    public static void withdraw(ServerPlayer player, String id, int amount) {
        BinderData d = openBinder(player);
        if (d == null) return;
        ItemStack out = takeOut(d, id, Math.max(1, Math.min(amount, 64)));
        if (!out.isEmpty()) player.getInventory().placeItemBackInInventory(out);
        dirty(player);
        sync(player);
    }

    /** Takes up to n copies of that entry out of the binder (validated). EMPTY if there is nothing valid to take. */
    private static ItemStack takeOut(BinderData d, String key, int n) {
        if (n <= 0) return ItemStack.EMPTY;
        if (key.startsWith("#")) {
            BinderData.Special s = d.findSpecial(key.substring(1));
            return s == null ? ItemStack.EMPTY : d.removeSpecial(s, n);
        }
        ResourceLocation ident = ResourceLocation.tryParse(key);
        Item item = ident == null ? null : CardInfo.item(ident);
        if (item == null || !CardInfo.isCard(ident)) return ItemStack.EMPTY;
        int got = d.remove(key, n);
        return got > 0 ? new ItemStack(item, got) : ItemStack.EMPTY;
    }

    /**
     * Multi-select: takes several cards out at once. arg = "key=amount;key=amount..." (key as in {@link #withdraw}).
     * Only what fits in the inventory is taken (nothing is dropped on the ground); the rest stays in the binder.
     */
    public static void withdrawMany(ServerPlayer player, String arg) {
        BinderData d = openBinder(player);
        if (d == null || arg == null || arg.isEmpty()) return;
        String[] parts = arg.split(";");
        java.util.Set<String> seen = new java.util.HashSet<>();
        int taken = 0, stayed = 0;
        for (int i = 0; i < parts.length && i < MAX_BATCH; i++) {
            String part = parts[i];
            int eq = part.lastIndexOf('=');
            if (eq <= 0) continue;
            String key = part.substring(0, eq);
            int n;
            try { n = Integer.parseInt(part.substring(eq + 1)); } catch (NumberFormatException e) { continue; }
            if (n <= 0 || !seen.add(key)) continue;
            ItemStack out = takeOut(d, key, Math.min(n, MAX_WITHDRAW));
            if (out.isEmpty()) continue;
            int total = out.getCount();
            int left = giveToInventory(player, out);
            if (left > 0) { // no room: put the rest back where it was
                ItemStack back = out.copyWithCount(left);
                if (BinderData.isSpecial(back)) d.addSpecial(back, left);
                else d.add(CardInfo.id(back).toString(), left);
                stayed += left;
            }
            taken += total - left;
        }
        if (taken > 0) player.displayClientMessage(Component.translatable("tcgshop.binder.took_many", taken).withStyle(ChatFormatting.GREEN), true);
        if (stayed > 0) player.displayClientMessage(Component.translatable("tcgshop.binder.inv_full", stayed).withStyle(ChatFormatting.RED), false);
        dirty(player);
        sync(player);
    }

    /**
     * Puts the stack in the inventory without dropping anything. Returns how many did not fit (the stack is not
     * modified). In creative the vanilla insert would delete what does not fit, so the free space is checked first.
     */
    public static int giveToInventory(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return 0;
        int room = roomFor(player.getInventory(), stack);
        int put = Math.min(room, stack.getCount());
        if (put > 0) {
            ItemStack in = stack.copyWithCount(put);
            player.getInventory().add(in);
            if (!in.isEmpty()) { put -= in.getCount(); } // should not happen: room was checked
        }
        return stack.getCount() - put;
    }

    /** How many more of this exact item fit in the main inventory (36 slots). */
    private static int roomFor(Inventory inv, ItemStack stack) {
        int room = 0, max = stack.getMaxStackSize();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack s = inv.items.get(i);
            if (s.isEmpty()) room += max;
            else if (ItemStack.isSameItemSameComponents(s, stack)) room += Math.max(0, Math.min(max, s.getMaxStackSize()) - s.getCount());
        }
        return room;
    }

    public static void depositAll(ServerPlayer player) {
        BinderData d = openBinder(player);
        if (d == null) return;
        Inventory inv = player.getInventory();
        CardCollection pd = playerData(player);
        List<String> newVariants = new ArrayList<>();
        int filed = 0;
        boolean hot = false;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!CardInfo.isCard(st)) continue;
            if (dev.tcgshop.entity.CollectorTheft.isHot(player.getServer(), st)) { hot = true; continue; } // 1.0 beta 3: stays in the inventory
            file(d, pd, st, newVariants);
            filed += st.getCount();
            inv.setItem(i, ItemStack.EMPTY);
        }
        if (!newVariants.isEmpty()) CardAdvancements.credit(player, pd, d, newVariants);
        else if (filed > 0) CardAdvancements.rewardCompletedSets(player, pd, d); // 1.3.5: "deposit all" can complete a set too
        if (hot) dev.tcgshop.entity.CollectorTheft.sayHot(player);
        player.displayClientMessage(filed > 0 ? Component.translatable("tcgshop.binder.deposited", filed).withStyle(ChatFormatting.GREEN)
                : Component.translatable("tcgshop.binder.nothing_to_deposit").withStyle(ChatFormatting.GRAY), true);
        dirty(player);
        sync(player);
    }

    public static void markSeen(ServerPlayer player, Collection<String> ids) {
        BinderData d = openBinder(player);
        if (d != null && d.fresh.removeAll(ids)) dirty(player);
    }

    /** Double click on a tab: clears the notifications for that filter ("all", "set:<id>", "rarity:<key>"). */
    public static void clearFresh(ServerPlayer player, String filter) {
        BinderData d = openBinder(player);
        if (d == null) return;
        if (filter.equals("all")) d.fresh.clear();
        else if (filter.startsWith("set:")) {
            String set = filter.substring(4);
            d.fresh.removeIf(id -> CardInfo.setId(ResourceLocation.parse(id)).equals(set));
        } else if (filter.startsWith("rarity:")) {
            String key = filter.substring(7);
            d.fresh.removeIf(id -> {
                Item item = CardInfo.item(ResourceLocation.parse(id));
                return item != null && Rarity.of(new ItemStack(item)).family.key.equals(key);
            });
        }
        dirty(player);
        sync(player);
    }

    public static void toggleWish(ServerPlayer player, String id) {
        ResourceLocation ident = ResourceLocation.tryParse(id);
        if (ident == null || !CardInfo.isCard(ident)) return;
        CardCollection pd = playerData(player);
        if (!pd.wishlist.remove(id)) pd.wishlist.add(id);
        sync(player);
    }

    /**
     * 2.0.0: WISH_MANY ("Wishlist missing" in the General Binder): adds every valid card id of the comma list to the
     * wishlist (never removes one), at most BinderUi.MAX_IDS_PER_ACTION per call and BinderUi.MAX_WISHLIST in total.
     */
    public static void wishMany(ServerPlayer player, String arg) {
        List<String> ids = dev.tcgshop.binder.BinderUi.parseIds(arg, dev.tcgshop.binder.BinderUi.MAX_IDS_PER_ACTION);
        if (ids.isEmpty()) return;
        CardCollection pd = playerData(player);
        int added = dev.tcgshop.binder.BinderUi.wishMany(pd.wishlist, ids, id -> {
            ResourceLocation ident = ResourceLocation.tryParse(id);
            return ident != null && CardInfo.isCard(ident) && net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(ident);
        });
        player.displayClientMessage(Component.translatable("tcgshop.binderui.wished_many", added).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        if (added > 0) sync(player);
    }

    /**
     * 1.2: copies of a card (id) the player owns: their own General Binder and Personal Binder ({@link #storedCopies})
     * plus the inventory. Same count as the client's "owned" badge (OwnedBadge), which gets storedCopies through
     * OwnedCountsPayload and adds its own inventory.
     */
    public static int ownedCopies(ServerPlayer player, String id) {
        int n = storedCopies(player).getOrDefault(id, 0);
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (!st.isEmpty() && dev.masterball.api.card.CardInfo.isCard(st) && dev.masterball.api.card.CardInfo.id(st).toString().equals(id)) n += st.getCount();
        }
        return n;
    }

    /** 1.2: the player's own General Binder they carry, WITHOUT binding an unowned one (null if none). */
    @Nullable
    private static BinderData ownBinderNoBind(ServerPlayer player) {
        for (ItemStack st : carried(player)) {
            BinderTag tag = st.get(TcgItems.BINDER_TAG);
            if (tag != null && tag.owner().equals(player.getUUID())) return BinderRegistry.get(player.getServer()).get(tag.id());
        }
        return null;
    }

    /**
     * 1.2: copies per base card id in the player's own binders: their General Binder (plain copies, print variants and
     * graded copies) and their Personal Binder (one card per pocket, wish pockets left out). Never binds a binder.
     */
    public static Map<String, Integer> storedCopies(ServerPlayer player) {
        return storedCopies(player, false);
    }

    /** 1.3: {@link #storedCopies(ServerPlayer)}; genuineOnly leaves counterfeit cards out. */
    public static Map<String, Integer> storedCopies(ServerPlayer player, boolean genuineOnly) {
        Map<String, Integer> out = new HashMap<>();
        BinderData b = ownBinderNoBind(player);
        if (b != null) {
            for (Map.Entry<String, Integer> e : b.counts.entrySet()) if (e.getValue() > 0) out.merge(e.getKey(), e.getValue(), Integer::sum);
            for (BinderData.Special s : b.specials)
                if (s.count > 0 && !s.stack.isEmpty() && CardInfo.isCard(s.stack)
                        && !(genuineOnly && dev.tcgshop.lategame.staff.Counterfeits.is(s.stack))) out.merge(CardInfo.id(s.stack).toString(), s.count, Integer::sum);
        }
        ItemStack pb = dev.tcgshop.binder.PersonalBinders.owned(player, null);
        if (!pb.isEmpty()) {
            dev.tcgshop.binder.PersonalBinderData d = pb.getOrDefault(TcgItems.PERSONAL_BINDER_DATA, dev.tcgshop.binder.PersonalBinderData.DEFAULT);
            int lim = Math.min(d.limit(), d.slots().size());
            for (int i = 0; i < lim; i++) {
                String s = d.slots().get(i);
                if (s.isEmpty() || s.startsWith("wish:")) continue;
                ItemStack special = d.special(i);
                if (special == null) { // 1.4.0 (O, A6-05): a plain pocket's base id without building a stack (never counterfeit)
                    String id = pocketId(s);
                    if (!id.isEmpty()) out.merge(id, 1, Integer::sum);
                    continue;
                }
                ItemStack card = special;
                if (!card.isEmpty() && CardInfo.isCard(card) && !(genuineOnly && dev.tcgshop.lategame.staff.Counterfeits.is(card)))
                    out.merge(CardInfo.id(card).toString(), 1, Integer::sum);
            }
        }
        return out;
    }

    /** 1.4.0 (O, A6-05): Personal Binder pocket id -> base card id it counts as ("" = not a card), see {@link #pocketId}. */
    private static final Map<String, String> POCKET_IDS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 1.4.0 (O, A6-05): the base card id a plain Personal Binder pocket counts as in {@link #storedCopies}, "" when it is
     * not a card (removed or unknown ids). Same string as CardInfo.id(BinderSlots.stackFor(id, 1)) (a legacy id resolves
     * to the current card through CardInfo.item), cached per pocket string: the item registry is fixed after load.
     */
    static String pocketId(String pocket) {
        String hit = POCKET_IDS.get(pocket);
        if (hit != null) return hit;
        String id = pocketIdUncached(pocket);
        if (POCKET_IDS.size() > 65_536) POCKET_IDS.clear(); // never grows without bound (only odd saved strings could)
        POCKET_IDS.put(pocket, id);
        return id;
    }

    static String pocketIdUncached(String pocket) {
        ResourceLocation ident = ResourceLocation.tryParse(pocket);
        Item item = ident == null ? null : CardInfo.item(ident);
        if (item == null || item == net.minecraft.world.item.Items.AIR) return "";
        ResourceLocation key = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
        return CardInfo.isCard(key) ? key.toString() : "";
    }

    /** Selftest: the old path of a plain pocket (a one-card stack, then its id), "" when it was skipped. */
    static String pocketIdOld(String pocket) {
        ItemStack card = BinderSlots.stackFor(pocket, 1);
        return !card.isEmpty() && CardInfo.isCard(card) ? CardInfo.id(card).toString() : "";
    }

    /**
     * 1.3 (C3b, master sets / ultimate challenge): visits every copy the player owns, as stacks with their components
     * (print variant, grade, error...), never binding a binder: their own General Binder (plain copies as one standard
     * stack per id with its count, special copies as they are stored), their Personal Binder (one card per pocket, wish
     * pockets left out) and the cards in the inventory. The stacks passed may be shared copies: read them, never keep or
     * change them.
     */
    public static void forEachOwned(ServerPlayer player, java.util.function.Consumer<ItemStack> visit) {
        BinderData b = ownBinderNoBind(player);
        if (b != null) {
            for (Map.Entry<String, Integer> e : b.counts.entrySet()) {
                if (e.getValue() <= 0) continue;
                ResourceLocation ident = ResourceLocation.tryParse(e.getKey());
                Item item = ident == null ? null : CardInfo.item(ident);
                if (item != null && CardInfo.isCard(ident)) visit.accept(new ItemStack(item, Math.min(99, e.getValue())));
            }
            for (BinderData.Special s : b.specials)
                if (s.count > 0 && !s.stack.isEmpty() && CardInfo.isCard(s.stack)) visit.accept(s.stack);
        }
        ItemStack pb = dev.tcgshop.binder.PersonalBinders.owned(player, null);
        if (!pb.isEmpty()) {
            dev.tcgshop.binder.PersonalBinderData d = pb.getOrDefault(TcgItems.PERSONAL_BINDER_DATA, dev.tcgshop.binder.PersonalBinderData.DEFAULT);
            int lim = Math.min(d.limit(), d.slots().size());
            for (int i = 0; i < lim; i++) {
                String s = d.slots().get(i);
                if (s.isEmpty() || s.startsWith("wish:")) continue;
                ItemStack special = d.special(i);
                ItemStack card = special != null ? special : BinderSlots.stackFor(s, 1);
                if (!card.isEmpty() && CardInfo.isCard(card)) visit.accept(card);
            }
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (!st.isEmpty() && CardInfo.isCard(st)) visit.accept(st);
        }
    }

    /**
     * 1.3 (C3b): changes ONE copy the player owns (in the places {@link #forEachOwned} visits) that matches: mark gets a
     * one-copy stack and returns the changed copy, which replaces it where it was. A copy that shares a stack or a
     * General Binder entry with others is split off first (the marked copy must be a special binder entry, see
     * BinderData.isSpecial). Order: General Binder (plain copies, then specials), Personal Binder, inventory. False if
     * no copy matches (nothing changes then). The caller syncs the collection afterwards.
     */
    public static boolean markOwnedCopy(ServerPlayer player, java.util.function.Predicate<ItemStack> match, java.util.function.UnaryOperator<ItemStack> mark) {
        BinderData b = ownBinderNoBind(player);
        if (b != null) {
            for (Map.Entry<String, Integer> e : new ArrayList<>(b.counts.entrySet())) {
                if (e.getValue() <= 0) continue;
                ResourceLocation ident = ResourceLocation.tryParse(e.getKey());
                Item item = ident == null ? null : CardInfo.item(ident);
                if (item == null || !CardInfo.isCard(ident)) continue;
                ItemStack one = new ItemStack(item);
                if (!match.test(one)) continue;
                if (b.remove(e.getKey(), 1) <= 0) continue;
                b.addSpecial(mark.apply(one), 1);
                dirty(player);
                return true;
            }
            for (BinderData.Special s : new ArrayList<>(b.specials)) {
                if (s.count <= 0 || s.stack.isEmpty() || !CardInfo.isCard(s.stack) || !match.test(s.stack)) continue;
                ItemStack one = b.removeSpecial(s, 1);
                if (one.isEmpty()) continue;
                b.addSpecial(mark.apply(one), 1);
                dirty(player);
                return true;
            }
        }
        ItemStack pb = dev.tcgshop.binder.PersonalBinders.owned(player, null);
        if (!pb.isEmpty()) {
            dev.tcgshop.binder.PersonalBinderData d = pb.getOrDefault(TcgItems.PERSONAL_BINDER_DATA, dev.tcgshop.binder.PersonalBinderData.DEFAULT);
            int lim = Math.min(d.limit(), d.slots().size());
            for (int i = 0; i < lim; i++) {
                String s = d.slots().get(i);
                if (s.isEmpty() || s.startsWith("wish:")) continue;
                ItemStack special = d.special(i);
                ItemStack card = special != null ? special : BinderSlots.stackFor(s, 1);
                if (card.isEmpty() || !CardInfo.isCard(card) || !match.test(card)) continue;
                pb.set(TcgItems.PERSONAL_BINDER_DATA, d.withSpecial(i, mark.apply(card.copyWithCount(1))));
                return true;
            }
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty() || !CardInfo.isCard(st) || !match.test(st)) continue;
            ItemStack marked = mark.apply(st.copyWithCount(1));
            if (st.getCount() > 1) {
                st.shrink(1);
                inv.placeItemBackInInventory(marked);
            } else inv.setItem(i, marked);
            return true;
        }
        return false;
    }

    /**
     * 1.2 (phone tournaments): the cards of the player's own General Binder that can be put up as a prize, as one-copy
     * stacks keyed like {@link #withdraw} ("id" for plain copies, "#" + signature for variants / graded copies).
     * Never binds a binder. Empty without a General Binder.
     */
    public static Map<String, ItemStack> prizeCandidates(ServerPlayer player) {
        Map<String, ItemStack> out = new java.util.LinkedHashMap<>();
        BinderData b = ownBinderNoBind(player);
        if (b == null) return out;
        for (Map.Entry<String, Integer> e : b.counts.entrySet()) {
            if (e.getValue() <= 0) continue;
            ResourceLocation ident = ResourceLocation.tryParse(e.getKey());
            Item item = ident == null ? null : CardInfo.item(ident);
            if (item != null && CardInfo.isCard(ident)) out.put(e.getKey(), new ItemStack(item));
        }
        for (BinderData.Special s : b.specials)
            if (s.count > 0 && !s.stack.isEmpty() && CardInfo.isCard(s.stack)) out.put("#" + s.signature(), s.stack.copyWithCount(1));
        return out;
    }

    /**
     * 1.2 (phone tournaments): takes ONE copy of that entry (key as in {@link #prizeCandidates}) out of the player's own
     * General Binder, for escrow. EMPTY if they have no such copy (nothing changes then).
     */
    public static ItemStack takeOwnedCopy(ServerPlayer player, String key) {
        BinderData b = ownBinderNoBind(player);
        if (b == null || key == null || key.isEmpty()) return ItemStack.EMPTY;
        ItemStack out = takeOut(b, key, 1);
        if (!out.isEmpty()) {
            dirty(player);
            sync(player);
        }
        return out;
    }

    /** 1.2: sends {@link #storedCopies} for the client's "owned / missing" badges (join, every collection sync). */
    public static void syncOwned(ServerPlayer player) {
        syncOwned(player, false);
    }

    /**
     * 1.4.0 (O, A6-02/A6-03): what the server last sent each player (General Binder sync and owned counts), so a sync
     * sends only what changed (CollectionDeltaPayload / OwnedCountsDeltaPayload) and nothing at all when nothing did: the
     * client already holds exactly that state. Private copies (never handed to a payload); forgotten when the player
     * joins or leaves and when the server stops, so the next sync is a full one.
     */
    private static final class Sent {
        boolean coll;
        @Nullable BinderData binder;
        Map<String, Integer> counts;
        java.util.Set<String> fresh;
        List<Long> stats;
        java.util.Set<String> wishlist;
        List<String> titles;
        String title;
        List<ItemStack> specials;
        List<Integer> specialCounts;
        boolean hasGeneral;
        @Nullable Map<String, Integer> owned;
    }

    private static final Map<UUID, Sent> SENT = new HashMap<>();

    private static Sent sent(ServerPlayer player) {
        return SENT.computeIfAbsent(player.getUUID(), k -> new Sent());
    }

    /** 1.4.0 (O, A6-02): forgets what was sent to this player (join / leave): the next sync is a full one. */
    public static void forgetSent(ServerPlayer player) {
        SENT.remove(player.getUUID());
    }

    /**
     * 1.4.0 (O): true for a player who is leaving or gone. LEAVE listeners that run after {@link #forgetSent} (pack
     * opener, trades) may still sync; without this they would re-create a {@code SENT} entry that nothing removes. On
     * Fabric the LEAVE event fires before vanilla marks the player disconnected, but the connection is already closed.
     */
    private static boolean gone(ServerPlayer player) {
        return player.hasDisconnected() || player.connection == null || !player.connection.isAcceptingMessages();
    }

    private static void syncOwned(ServerPlayer player, boolean full) {
        if (gone(player)) return;
        if (!Net.INSTANCE.canSend(player, dev.tcgshop.network.OwnedCountsPayload.ID)) return;
        Map<String, Integer> cur = storedCopies(player); // a new map, never shared
        Sent s = sent(player);
        if (s.owned != null) {
            if (s.owned.equals(cur)) return; // A6-03: the client already has exactly this
            if (!full && Net.INSTANCE.canSend(player, dev.tcgshop.network.OwnedCountsDeltaPayload.ID)) {
                Map<String, Integer> put = new HashMap<>();
                List<String> removed = new ArrayList<>();
                CollectionDelta.diff(s.owned, cur, put, removed);
                Net.INSTANCE.send(player, new dev.tcgshop.network.OwnedCountsDeltaPayload(put, removed));
                s.owned = cur; // not handed to any payload
                return;
            }
        }
        Net.INSTANCE.send(player, new dev.tcgshop.network.OwnedCountsPayload(cur));
        s.owned = new HashMap<>(cur);
    }

    public static void sync(ServerPlayer player) {
        sync(player, false);
    }

    /**
     * 1.4.0 (O, A6-02): {@link #sync} that sends the whole collection (never a delta) when anything changed: opening a
     * binder or the binder market. Still nothing when the client already holds exactly that state (A6-03).
     */
    public static void syncFull(ServerPlayer player) {
        sync(player, true);
    }

    private static void sync(ServerPlayer player, boolean full) {
        if (gone(player)) return;
        syncOwned(player, full);
        if (!Net.INSTANCE.canSend(player, CollectionSyncPayload.ID)) return;
        BinderData d = activeBinder(player);
        CardCollection pd = playerData(player);
        List<ItemStack> specials = new ArrayList<>();
        List<Integer> specialCounts = new ArrayList<>();
        if (d != null) for (BinderData.Special sp : d.specials) {
            if (sp.count <= 0 || sp.stack.isEmpty()) continue;
            specials.add(sp.stack); // live stacks: copied below only when they are sent or kept
            specialCounts.add(sp.count);
        }
        // 1.1: [5] set completion reward money, [6] its Master Balls (0 without Cobblemon), shown in the General Binder
        List<Long> stats = List.of(pd.totalObtained, (long) pd.packsOpened, (long) pd.packsRuined, (long) pd.godPacks, (long) pd.credited.size(),
                dev.tcgshop.EconomyConfig.INSTANCE.setCompleteMoney,
                (long) (dev.tcgshop.advancement.CardAdvancements.masterBall() == null ? 0 : dev.tcgshop.EconomyConfig.INSTANCE.setCompleteMasterBalls));
        List<String> titles = Titles.available(player, pd); // 2.3.0: + partner titles
        String title = pd.title == null ? "" : pd.title;
        boolean hasGeneral = d != null;
        Map<String, Integer> counts = d == null ? Map.of() : d.counts;
        java.util.Set<String> fresh = d == null ? java.util.Set.of() : d.fresh;
        Sent s = sent(player);
        if (s.coll && s.binder == d) {
            Map<String, Integer> put = new HashMap<>();
            List<String> removed = new ArrayList<>(), freshAdded = new ArrayList<>(), freshRemoved = new ArrayList<>();
            boolean countsChanged = CollectionDelta.diff(s.counts, counts, put, removed);
            boolean freshChanged = CollectionDelta.diff(s.fresh, fresh, freshAdded, freshRemoved);
            boolean wishChanged = !s.wishlist.equals(pd.wishlist);
            boolean titlesChanged = !s.titles.equals(titles);
            boolean specialsChanged = !CollectionDelta.sameSpecials(s.specials, s.specialCounts, specials, specialCounts);
            if (!countsChanged && !freshChanged && !wishChanged && !titlesChanged && !specialsChanged
                    && s.stats.equals(stats) && s.title.equals(title) && s.hasGeneral == hasGeneral) return; // A6-03: nothing new
            if (!full && Net.INSTANCE.canSend(player, dev.tcgshop.network.CollectionDeltaPayload.ID)) {
                Net.INSTANCE.send(player, new dev.tcgshop.network.CollectionDeltaPayload(put, removed, freshAdded, freshRemoved, stats, title, hasGeneral,
                        wishChanged ? List.copyOf(pd.wishlist) : null, titlesChanged ? new ArrayList<>(titles) : null,
                        specialsChanged ? copies(specials) : null, specialsChanged ? new ArrayList<>(specialCounts) : null));
                CollectionDelta.apply(s.counts, put, removed);
                CollectionDelta.apply(s.fresh, freshAdded, freshRemoved);
                if (wishChanged) s.wishlist = new java.util.HashSet<>(pd.wishlist);
                if (titlesChanged) s.titles = titles; // the payload got its own copy
                if (specialsChanged) {
                    s.specials = copies(specials);
                    s.specialCounts = specialCounts;
                }
                s.stats = stats;
                s.title = title;
                s.hasGeneral = hasGeneral;
                return;
            }
        }
        // full payload: first sync, another binder, a binder opened, or a client without the delta type. A6-08: snapshots,
        // never the live maps (the payload is encoded later on the network thread, or handed as it is to the integrated client)
        Net.INSTANCE.send(player, new CollectionSyncPayload(new HashMap<>(counts), List.copyOf(fresh), stats, List.copyOf(pd.wishlist),
                new ArrayList<>(titles), title, copies(specials), new ArrayList<>(specialCounts), hasGeneral));
        s.coll = true;
        s.binder = d;
        s.counts = new HashMap<>(counts);
        s.fresh = new java.util.HashSet<>(fresh);
        s.stats = stats;
        s.wishlist = new java.util.HashSet<>(pd.wishlist);
        s.titles = titles;
        s.title = title;
        s.specials = copies(specials);
        s.specialCounts = specialCounts;
        s.hasGeneral = hasGeneral;
    }

    private static List<ItemStack> copies(List<ItemStack> stacks) {
        List<ItemStack> out = new ArrayList<>(stacks.size());
        for (ItemStack st : stacks) out.add(st.copy());
        return out;
    }
}
