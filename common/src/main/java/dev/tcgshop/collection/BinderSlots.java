package dev.tcgshop.collection;

import dev.masterball.api.card.CardInfo;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * General Binder cards as extra "slots" for everything that used to use only the inventory (Collector,
 * grading, Wholesaler, player-to-player trades...). Slots 0-35 = inventory; 1000+i = card i of the Binder
 * (ids sorted alphabetically, same on client and server). Always revalidated on the server when used.
 */
public final class BinderSlots {
    private BinderSlots() {}

    public static final int BASE = 1000;

    public static boolean isBinder(int slot) { return slot >= BASE; }

    /** Binder ids with at least one copy, in stable order. */
    public static List<String> ids(Map<String, Integer> counts) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : counts.entrySet()) if (e.getValue() != null && e.getValue() > 0) out.add(e.getKey());
        Collections.sort(out);
        return out;
    }

    public static ItemStack stackFor(String id, int count) {
        ResourceLocation ident = ResourceLocation.tryParse(id);
        Item item = ident == null ? null : CardInfo.item(ident);
        return item == null || count <= 0 ? ItemStack.EMPTY : new ItemStack(item, count);
    }

    // ------------------------------------------------------------------ server

    /** What is in that slot (view copy for the Binder: do not modify). */
    public static ItemStack peek(ServerPlayer p, int slot) {
        return new View(p).peek(slot);
    }

    /** Takes n cards out of that slot (from the inventory or the Binder) and returns them. */
    public static ItemStack take(ServerPlayer p, int slot, int n) {
        return new View(p).take(slot, n);
    }

    /** Does the Binder hold this exact (ungraded) card? Returns its slot or -1. */
    public static int findInBinder(ServerPlayer p, ItemStack want) {
        return new View(p).find(want);
    }

    /**
     * 1.4.0 (O, A6-01/A6-07): the slots of one request, with the player's own Binder and its sorted id list resolved once
     * (lazily, on the first Binder slot, so an inventory-only request never binds a binder, as before) instead of on every
     * peek / take. Same slot numbering as {@link #peek} / {@link #take} / {@link #findInBinder}: a take that empties an
     * entry drops its id from the snapshot, exactly as the next call of the old methods saw it. Use one view only while
     * nothing else changes the Binder (one request, within one tick).
     */
    public static final class View {
        private final ServerPlayer p;
        private boolean resolved;
        private BinderData b;
        private List<String> ids;

        public View(ServerPlayer p) { this.p = p; }

        /** Selftest only: a view over this binder data (no player: nothing is marked dirty). */
        static View of(BinderData b) {
            View v = new View(null);
            v.resolved = true;
            v.b = b;
            v.ids = b == null ? new ArrayList<>() : ids(b.counts);
            return v;
        }

        private void resolve() {
            if (resolved) return;
            resolved = true;
            b = CollectionService.ownedBinder(p);
            ids = b == null ? new ArrayList<>() : ids(b.counts);
        }

        /** The player's own Binder (binds an unowned one, like {@link CollectionService#ownedBinder}); null if none. */
        public BinderData binder() { resolve(); return b; }

        /** How many Binder slots there are (ids with at least one copy). */
        public int binderSize() { resolve(); return b == null ? 0 : ids.size(); }

        private int index(int slot) {
            resolve();
            int i = slot - BASE;
            return b != null && i >= 0 && i < ids.size() ? i : -1;
        }

        /** {@link BinderSlots#peek} */
        public ItemStack peek(int slot) {
            if (slot >= 0 && slot < 36) return p.getInventory().getItem(slot);
            if (!isBinder(slot)) return ItemStack.EMPTY;
            int i = index(slot);
            if (i < 0) return ItemStack.EMPTY;
            String id = ids.get(i);
            return stackFor(id, b.count(id));
        }

        /** {@link BinderSlots#take} */
        public ItemStack take(int slot, int n) {
            if (slot >= 0 && slot < 36) return p.getInventory().getItem(slot).split(n);
            if (!isBinder(slot)) return ItemStack.EMPTY;
            int i = index(slot);
            if (i < 0) return ItemStack.EMPTY;
            String id = ids.get(i);
            int got = b.remove(id, Math.max(1, n));
            if (b.count(id) <= 0) ids.remove(i); // what ids(b.counts) gives now
            if (p != null) CollectionService.dirty(p);
            return stackFor(id, got);
        }

        /** {@link BinderSlots#findInBinder} */
        public int find(ItemStack want) {
            if (!CardInfo.isCard(want) || dev.tcgshop.grading.Grading.isGraded(want) || dev.tcgshop.grading.Grading.isDamaged(want)) return -1;
            resolve();
            if (b == null) return -1;
            String id = CardInfo.id(want).toString();
            if (b.count(id) <= 0) return -1;
            return BASE + Collections.binarySearch(ids, id);
        }
    }

    /** After taking cards out of the Binder: save and notify the client. */
    public static void sync(ServerPlayer p) {
        CollectionService.dirty(p);
        CollectionService.sync(p);
    }
}
