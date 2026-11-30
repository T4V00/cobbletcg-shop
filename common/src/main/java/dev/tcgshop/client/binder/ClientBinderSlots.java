package dev.tcgshop.client.binder;

import dev.tcgshop.collection.BinderSlots;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Client: the cards in your Binder as slots 1000+ (see BinderSlots), so they can be picked just like inventory ones.
 * 1.2 (X1): the sorted id list and the stacks are built once per collection sync, not on every call. Before, every
 * {@link #stack} call collected and sorted every Binder id again, and the card grids call it for every slot several times
 * per frame, so a 5,000-card Binder cost millions of string comparisons per frame (the collector menu lag).
 */
public final class ClientBinderSlots {
    private ClientBinderSlots() {}

    /** The counts map the cache was built from (ClientCollection replaces the map on every sync, never edits it). */
    private static Map<String, Integer> builtFrom;
    private static List<String> ids = List.of();
    private static List<Integer> slots = List.of();
    private static ItemStack[] stacks = new ItemStack[0];
    private static int version;

    private static void ensure() {
        Map<String, Integer> counts = ClientCollection.counts;
        if (counts == builtFrom) return;
        builtFrom = counts;
        ids = Collections.unmodifiableList(BinderSlots.ids(counts));
        List<Integer> s = new ArrayList<>(ids.size());
        for (int i = 0; i < ids.size(); i++) s.add(BinderSlots.BASE + i);
        slots = Collections.unmodifiableList(s);
        stacks = new ItemStack[ids.size()]; // built lazily: only the cells that are looked at
        version++;
    }

    /** Changes whenever the Binder slots were rebuilt (a new collection sync arrived). */
    public static int version() {
        ensure();
        return version;
    }

    /** The Binder slots (unmodifiable; the same list until the next collection sync). */
    public static List<Integer> slots() {
        ensure();
        return slots;
    }

    /**
     * What is in a slot (inventory or Binder). A Binder slot returns a shared view stack (the same instance until the next
     * sync, so caches keyed on it stay valid): read it, never modify it.
     */
    public static ItemStack stack(Player p, int slot) {
        if (slot >= 0 && slot < 36) return p == null ? ItemStack.EMPTY : p.getInventory().getItem(slot);
        if (!BinderSlots.isBinder(slot)) return ItemStack.EMPTY;
        ensure();
        int i = slot - BinderSlots.BASE;
        if (i < 0 || i >= ids.size()) return ItemStack.EMPTY;
        ItemStack st = stacks[i];
        if (st == null) stacks[i] = st = BinderSlots.stackFor(ids.get(i), ClientCollection.count(ids.get(i)));
        return st;
    }
}
