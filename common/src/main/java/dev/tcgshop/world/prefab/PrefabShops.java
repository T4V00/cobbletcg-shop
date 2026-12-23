package dev.tcgshop.world.prefab;

import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.EconomyConfig;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.difficulty.Difficulty;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.ShopTier;
import dev.tcgshop.shop.TcgBlocks;
import dev.tcgshop.world.build.TickBuilder;
import dev.tcgshop.world.design.StructureDesign;
import dev.tcgshop.world.protect.ProtectedBoxes;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0 (Phase 5): the three Shop Kits ({@code tcgshop:prefab_shop_stone|iron|gold}). Holding one and using it previews a
 * ready-made shop building in front of the player; sneak-use within 10 s builds it ({@link PrefabService}, run by
 * {@link TickBuilder}); at the end the tier's shop core is placed and the zone created like a normally placed core. Designs:
 * data/tcgshop/tcgshop_prefab/&lt;stone|iron|gold&gt;.json (tools/gen_prefab_shops.py). Price: EconomyConfig.prefabShop*Price
 * (about the fixtures and core x 0.9 + a build fee), scaled by the difficulty, applied into ShopServer's fixed prices.
 * Registration runs on class load ({@link #register()}, called from TcgShop.init).
 */
public final class PrefabShops {
    private PrefabShops() {}

    public static final String FOLDER = "tcgshop_prefab";

    /** A kit: its core tier, design id and build fee (the part of the price that is not fixtures or core). */
    public enum Kit {
        STONE(ShopTier.STONE, "stone", 15_000L),
        IRON(ShopTier.IRON, "iron", 50_000L),
        GOLD(ShopTier.GOLD, "gold", 85_000L);

        public final ShopTier tier;
        public final String design;
        public final long fee;

        Kit(ShopTier tier, String design, long fee) {
            this.tier = tier;
            this.design = design;
            this.fee = fee;
        }

        @Nullable
        public static Kit byKey(String key) {
            for (Kit k : values()) if (k.design.equals(key)) return k;
            return null;
        }

        /** Configured price (EconomyConfig, before the difficulty). */
        public long configPrice(EconomyConfig c) {
            return switch (this) {
                case STONE -> c.prefabShopStonePrice;
                case IRON -> c.prefabShopIronPrice;
                case GOLD -> c.prefabShopGoldPrice;
            };
        }

        @Nullable
        public StructureDesign design() {
            return StructureDesign.get(FOLDER, design);
        }
    }

    public static final Map<Kit, PrefabShopItem> ITEMS = new EnumMap<>(Kit.class);

    static {
        for (Kit k : Kit.values())
            ITEMS.put(k, Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "prefab_shop_" + k.design),
                    new PrefabShopItem(k, new Item.Properties().stacksTo(1).fireResistant().rarity(k == Kit.GOLD ? Rarity.EPIC : k == Kit.IRON ? Rarity.RARE : Rarity.UNCOMMON))));
    }

    private static boolean registered;

    /** Items (class load), the build queue, resume / hand-over hooks and the PREFAB_SITE protected boxes. */
    public static void register() {
        if (registered) return;
        registered = true;
        TickBuilder.register();
        ServerEvents.TICK_END.register(PrefabService::tickPreviews);
        ServerEvents.STARTED.register(PrefabService::resumeAll);
        ServerEvents.STOPPING.register(server -> PrefabService.clear());
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> PrefabService.onJoin(p)));
        ProtectedBoxes.register(ProtectedBoxes.Kind.PREFAB_SITE, PrefabService::collectSites);
    }

    /** Creative tab entries. */
    public static List<Item> items() {
        return new ArrayList<>(ITEMS.values());
    }

    /** ShopServer.applyEconomy: the kits' prices (config, scaled by the difficulty) into the fixed prices. */
    public static void applyPrices(Map<Item, Long> fixed, EconomyConfig c) {
        for (Kit k : Kit.values()) fixed.put(ITEMS.get(k), Difficulty.cost(k.configPrice(c)));
    }

    // ------------------------------------------------------------------ fixtures

    /** Block placed for a design "display" marker kind (DisplayKind name, CASH_REGISTER or PLAY_TABLE); null = unknown. */
    @Nullable
    public static Block fixtureBlock(String kind) {
        return switch (kind) {
            case "CARD_STAND" -> TcgBlocks.CARD_STAND;
            case "DISPLAY_CASE" -> TcgBlocks.DISPLAY_CASE;
            case "PACK_SHELF" -> TcgBlocks.PACK_SHELF;
            case "GONDOLA" -> TcgBlocks.GONDOLA;
            case "BOX_PALLET" -> TcgBlocks.BOX_PALLET;
            case "PEDESTAL" -> TcgBlocks.PEDESTAL;
            case "CARD_WALL" -> TcgBlocks.CARD_WALL;
            case "COUNTER" -> TcgBlocks.COUNTER_DISPLAY;
            case "SHOWCASE" -> TcgBlocks.SHOWCASE;
            case "LEDGE" -> TcgBlocks.CARD_LEDGE;
            case "BOX_SHELF" -> TcgBlocks.BOX_SHELF;
            case "CASH_REGISTER" -> TcgBlocks.CASH_REGISTER;
            case "PLAY_TABLE" -> TcgBlocks.PLAY_TABLE;
            default -> null;
        };
    }

    /**
     * The roadmap formula for a kit: (every fixture of its design + its core, at the DEFAULT fixed prices) x 0.9 + the build
     * fee. -1 when the design or a fixture is missing. The configured price should stay close to it (PrefabSelfTest).
     */
    public static long formulaPrice(Kit k) {
        StructureDesign d = k.design();
        if (d == null) return -1;
        Map<String, Long> def = ShopServer.defaultFixedPrices();
        long sum = k.tier.price;
        for (StructureDesign.Marker m : d.markers("display")) {
            Block b = fixtureBlock(m.kind());
            if (b == null) return -1;
            Long p = def.get(BuiltInRegistries.ITEM.getKey(b.asItem()).toString());
            if (p == null) return -1;
            sum += p;
        }
        return Math.round(sum * 0.9) + k.fee;
    }
}
