package dev.tcgshop.pricing;

import dev.masterball.api.card.CardInfo;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 1.4.0 (O, B6): revision-keyed memos of standard prices, shared by the server's late-game valuations (Ranking binder
 * value, Grail auction pool, Card Museum set values, Master Set values).
 *
 * <p>The price of a plain new ItemStack of a card depends only on its id, the market day, cdPerUsd, the volatility and
 * the price tables. Every change of those bumps {@link PriceService#revision()} (new market day, table sync, config,
 * datapack reload), so each memo is dropped as soon as the revision differs from the one it was built for. A fresh
 * stack has no grade, print variant, misprint, finish or counterfeit component, so nothing else can change its price.
 *
 * <p>Thread-safe (concurrent maps, the table swapped as a whole), like {@link PriceService} itself.
 */
public final class StandardPrices {
    private StandardPrices() {}

    private record Table<V>(int rev, ConcurrentHashMap<String, V> map) {}

    /** Memoized value plus the source object it was computed from (checked by identity). */
    private record Valued(Object source, long value) {}

    private static volatile Table<Long> units = new Table<>(Integer.MIN_VALUE, new ConcurrentHashMap<>());
    private static volatile Table<Valued> values = new Table<>(Integer.MIN_VALUE, new ConcurrentHashMap<>());

    private static Table<Long> units() {
        int rev = PriceService.revision();
        Table<Long> t = units;
        if (t.rev() != rev) units = t = new Table<>(rev, new ConcurrentHashMap<>());
        return t;
    }

    private static Table<Valued> values() {
        int rev = PriceService.revision();
        Table<Valued> t = values;
        if (t.rev() != rev) values = t = new Table<>(rev, new ConcurrentHashMap<>());
        return t;
    }

    /**
     * Today's price (never below 0) of one plain standard copy of the card with that id string (a General Binder key,
     * legacy ids migrated by CardInfo.item), or 0 if no such card item exists.
     */
    public static long unitCd(String id) {
        Table<Long> t = units();
        Long v = t.map().get(id);
        if (v == null) {
            v = unitCdUncached(id);
            t.map().putIfAbsent(id, v);
        }
        return v;
    }

    /** The uncached formula (what Ranking.binderValue computed per entry before 1.4.0). */
    public static long unitCdUncached(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        Item item = rl == null ? null : CardInfo.item(rl);
        return item == null ? 0L : Math.max(0, PriceService.priceCd(new ItemStack(item)));
    }

    /**
     * A value memoized for the current price revision under that key, recomputed when the revision changed or when
     * {@code source} is not the same object it was computed from (e.g. the set's card list was rebuilt).
     * {@code compute} must depend only on the prices and on {@code source}.
     */
    public static long memo(String key, Object source, LongSupplier compute) {
        Table<Valued> t = values();
        Valued v = t.map().get(key);
        if (v != null && v.source() == source) return v.value();
        long value = compute.getAsLong();
        t.map().put(key, new Valued(source, value));
        return value;
    }
}
