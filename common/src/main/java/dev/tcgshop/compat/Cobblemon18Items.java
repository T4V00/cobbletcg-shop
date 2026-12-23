package dev.tcgshop.compat;

import dev.tcgshop.TcgShop;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 2.0.0 (Phase 6): Cobblemon 1.8 items (blank TMs, the 18 Type Gems, Tera Shards from any installed mod) as Wholesaler
 * goods and as Pokémon-trader bonus prizes (2.0.0: not event prizes; no event reward draws from {@link #prizePool}). Only by item id in the registry, never a compile dependency; gated by a
 * version marker (cobblemon:tm_machine, new in 1.8: Type Gems already exist in 1.7.3 but are not sold there) and by
 * MonConfig.cobblemon18Items. Below 1.8 or without Cobblemon every list is empty.
 */
public final class Cobblemon18Items {
    private Cobblemon18Items() {}

    private static final String[] TYPES = {"normal", "fire", "water", "grass", "electric", "ice", "fighting", "poison", "ground", "flying",
            "psychic", "bug", "rock", "ghost", "dragon", "dark", "steel", "fairy"};

    /** Registry is frozen once the game runs: scanned once. */
    private static volatile List<Item> cache;

    private static List<Item> items() {
        List<Item> c = cache;
        if (c != null) return c;
        List<Item> out = new ArrayList<>();
        try {
            if (CobblemonSpawn.available() && has("cobblemon", "tm_machine")) {
                add(out, "cobblemon", "blank_tm");
                for (String t : TYPES) add(out, "cobblemon", t + "_gem");
                for (ResourceLocation id : BuiltInRegistries.ITEM.keySet())
                    if (id.getPath().contains("tera_shard") && out.size() < 64) out.add(BuiltInRegistries.ITEM.get(id));
            }
        } catch (Throwable e) {
            TcgShop.LOGGER.warn("2.0.0: Cobblemon 1.8 items lookup failed: {}", e.toString());
            out.clear();
        }
        c = List.copyOf(out);
        cache = c;
        return c;
    }

    private static boolean has(String ns, String path) {
        return BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath(ns, path));
    }

    private static void add(List<Item> out, String ns, String path) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(ns, path);
        if (!BuiltInRegistries.ITEM.containsKey(id)) return;
        Item it = BuiltInRegistries.ITEM.get(id);
        if (it != Items.AIR) out.add(it);
    }

    public static boolean available() {
        return dev.tcgshop.cobblemon.MonConfig.INSTANCE.cobblemon18Items && !items().isEmpty();
    }

    /** One stack of each (empty below 1.8). */
    public static List<ItemStack> wholesalerGoods() {
        List<ItemStack> out = new ArrayList<>();
        if (!available()) return out;
        for (Item it : items()) out.add(new ItemStack(it));
        return out;
    }

    /** n random prizes (repeats allowed; empty below 1.8). */
    public static List<ItemStack> prizePool(RandomSource r, int n) {
        List<ItemStack> out = new ArrayList<>();
        if (!available() || r == null || n <= 0) return out;
        List<Item> all = items();
        for (int i = 0; i < Math.min(n, 64); i++) out.add(new ItemStack(all.get(r.nextInt(all.size()))));
        return out;
    }

    /** Is it one of these items (for a price line; false below 1.8)? */
    public static boolean is(ItemStack st) {
        return st != null && !st.isEmpty() && available() && items().contains(st.getItem());
    }
}
