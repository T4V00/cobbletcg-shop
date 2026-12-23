package dev.tcgshop.entity;

import dev.masterball.api.card.CardInfo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/**
 * 1.4.0 (O, B3): the card and sealed-pack lists the NPCs pick from (customers selling or trading, the Beggar, the Black
 * Market dealer, the Scalper, the Wholesaler), built once from the item registry with exactly the predicates the NPCs
 * used on every spawn / offer (a whole-registry scan of tens of thousands of ids each time). The item registry is frozen
 * once the game has started, so its key order (which the Wholesaler's seeded shuffle depends on) is the same on every
 * pass and the lists equal what a fresh scan gives. Config-dependent filters (PackLock) are still applied live by the
 * callers.
 */
public final class CardPools {
    private CardPools() {}

    private static volatile Pools pools;

    /** Cards ({@code CardInfo.isCard(id)}), sealed pack ids (masterball namespace, "/sealed_" in the path), their items and set ids, in registry key order. */
    private record Pools(List<Item> cards, List<ResourceLocation> sealedIds, List<Item> sealedItems, List<String> sealedSets) {}

    private static Pools pools() {
        Pools p = pools;
        if (p == null) {
            List<Item> cards = new ArrayList<>();
            List<ResourceLocation> ids = new ArrayList<>();
            List<Item> items = new ArrayList<>();
            List<String> sets = new ArrayList<>();
            for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
                if (CardInfo.isCard(id)) cards.add(BuiltInRegistries.ITEM.get(id));
                if (CardInfo.NS.equals(id.getNamespace()) && id.getPath().contains("/sealed_")) {
                    ids.add(id);
                    items.add(BuiltInRegistries.ITEM.get(id));
                    sets.add(CardInfo.setId(id));
                }
            }
            p = new Pools(List.copyOf(cards), List.copyOf(ids), List.copyOf(items), List.copyOf(sets));
            pools = p;
        }
        return p;
    }

    /** Every card item, in registry key order (read-only). */
    public static List<Item> cards() { return pools().cards(); }

    /** Every sealed pack id, in registry key order (read-only). */
    public static List<ResourceLocation> sealedIds() { return pools().sealedIds(); }

    /** The items of {@link #sealedIds} (same order and size). */
    static List<Item> sealedItems() { return pools().sealedItems(); }

    /** {@code CardInfo.setId} of every {@link #sealedIds} entry (same order and size). */
    static List<String> sealedSets() { return pools().sealedSets(); }

    /** The sealed pack items whose set is not locked right now (PackLock, live), in registry order. */
    static List<Item> unlockedSealedItems() {
        List<ResourceLocation> ids = sealedIds();
        List<Item> items = sealedItems();
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) if (!dev.tcgshop.shop.PackLock.locked(ids.get(i))) out.add(items.get(i));
        return out;
    }

    /** For the selftest: the lists match a fresh registry scan (same entries, same order). */
    public static boolean matchesFreshScan() {
        List<Item> cards = new ArrayList<>();
        List<ResourceLocation> ids = new ArrayList<>();
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            if (CardInfo.isCard(id)) cards.add(BuiltInRegistries.ITEM.get(id));
            if (CardInfo.NS.equals(id.getNamespace()) && id.getPath().contains("/sealed_")) ids.add(id);
        }
        return cards.equals(cards()) && ids.equals(sealedIds());
    }
}
