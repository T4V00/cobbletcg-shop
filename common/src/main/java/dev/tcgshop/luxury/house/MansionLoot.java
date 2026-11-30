package dev.tcgshop.luxury.house;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.shop.PackLock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.4.0 (M): the MasterBall Mansion's one-time welcome loot. The tables {@code tcgshop:chests/mansion_<kind>}
 * (data/tcgshop/loot_table/chests, written by tools/gen_mansion_14_data.py) hold modest everyday items for each room;
 * here each one also gets a chance at one random sealed pack of an unlocked set (the collector's room always has one).
 * No CobbleDollars or money items. {@link MansionBuilder} rolls them into the chests right away, and only on the
 * owner's first build, so rebuilding can't farm them.
 */
public final class MansionLoot {
    /** Loot kinds used by {@link MansionDesign} (one table each). */
    public static final List<String> KINDS = List.of("bedroom", "storage", "office", "collector", "shed", "kitchen");

    private MansionLoot() {}

    /** Chance of one sealed pack per chest of that kind. */
    static float packChance(String kind) {
        return switch (kind) {
            case "collector" -> 1.0f;
            case "office" -> 0.35f;
            case "bedroom" -> 0.25f;
            case "storage" -> 0.15f;
            default -> 0.10f;
        };
    }

    static void register() {
        ServerEvents.LOOT_TABLE.register((key, builtin, registries, addPool) -> {
            ResourceLocation id = key.location();
            if (!TcgShop.MOD_ID.equals(id.getNamespace()) || !id.getPath().startsWith("chests/mansion_")) return;
            String kind = id.getPath().substring("chests/mansion_".length());
            if (!KINDS.contains(kind)) return;
            List<Item> packs = new ArrayList<>();
            for (ResourceLocation item : BuiltInRegistries.ITEM.keySet())
                if (CardInfo.NS.equals(item.getNamespace()) && item.getPath().contains("/sealed_")) packs.add(BuiltInRegistries.ITEM.get(item));
            if (packs.isEmpty()) return;
            LootPool.Builder pool = LootPool.lootPool().setRolls(ConstantValue.exactly(1))
                    .when(LootItemRandomChanceCondition.randomChance(packChance(kind)));
            for (Item it : packs) {
                String set = CardInfo.setId(BuiltInRegistries.ITEM.getKey(it));
                pool.add(LootItem.lootTableItem(it).when(() -> new PackLock.Unlocked(set)));
            }
            addPool.accept(pool);
        });
    }
}
