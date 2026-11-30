package dev.tcgshop.collection;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.world.item.ItemStack;

/**
 * 1.4.0 (O, A6-02): the map / set differences behind CollectionDeltaPayload and OwnedCountsDeltaPayload, shared by the
 * server (which works them out against what it sent last) and the client (which applies them). Applying the difference of
 * old -> cur to a copy of old gives a map equal to cur (keys and values, a 0 or negative value included), checked by the
 * "sync_caches" selftest.
 */
public final class CollectionDelta {
    private CollectionDelta() {}

    /** Fills put (new or changed entries of cur) and removed (keys of old not in cur). True if anything differs. */
    public static boolean diff(Map<String, Integer> old, Map<String, Integer> cur, Map<String, Integer> put, List<String> removed) {
        for (Map.Entry<String, Integer> e : cur.entrySet()) {
            String k = e.getKey();
            Integer v = e.getValue();
            Integer o = old.get(k);
            if (o == null ? (v != null || !old.containsKey(k)) : !o.equals(v)) put.put(k, v);
        }
        // every key of old missing from cur shows as a size gap once the new keys are counted
        int added = 0;
        for (String k : put.keySet()) if (!old.containsKey(k)) added++;
        if (old.size() + added != cur.size()) for (String k : old.keySet()) if (!cur.containsKey(k)) removed.add(k);
        return !put.isEmpty() || !removed.isEmpty();
    }

    /** Applies a {@link #diff} to target (changed in place). */
    public static void apply(Map<String, Integer> target, Map<String, Integer> put, Collection<String> removed) {
        for (String k : removed) target.remove(k);
        target.putAll(put);
    }

    /** Fills added (in cur, not in old) and removed (in old, not in cur). True if anything differs. */
    public static boolean diff(Set<String> old, Set<String> cur, List<String> added, List<String> removed) {
        for (String k : cur) if (!old.contains(k)) added.add(k);
        if (old.size() + added.size() != cur.size()) for (String k : old) if (!cur.contains(k)) removed.add(k);
        return !added.isEmpty() || !removed.isEmpty();
    }

    /** Applies a set {@link #diff} to target (changed in place). */
    public static void apply(Set<String> target, Collection<String> added, Collection<String> removed) {
        removed.forEach(target::remove);
        target.addAll(added);
    }

    /** Same stacks (item, count, components) and counts, in the same order. */
    public static boolean sameSpecials(List<ItemStack> a, List<Integer> ac, List<ItemStack> b, List<Integer> bc) {
        if (a.size() != b.size() || ac.size() != bc.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!ItemStack.matches(a.get(i), b.get(i))) return false;
        for (int i = 0; i < ac.size(); i++) if (!Objects.equals(ac.get(i), bc.get(i))) return false;
        return true;
    }
}
