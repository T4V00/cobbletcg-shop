package dev.tcgshop.shop;

import dev.masterball.api.platform.Net;
import dev.tcgshop.compat.CobbleFurniesCompat;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.entity.FurnitureSellerEntity;
import dev.tcgshop.entity.NpcLines;
import dev.tcgshop.entity.TcgNpc;
import dev.tcgshop.entity.WholesalerEntity;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.network.FurniturePayloads;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Furniture (CobbleFurnies) and plush (Pokéblocks) shop.
 * <ul>
 *   <li>Catalog: everything registered by those mods, with the category inferred from the words in the id
 *       (chair, sofa, stove, lamp, potted...).</li>
 *   <li>Prices in CobbleDollars: base by furniture type (a fridge costs more than a stool, a floor block
 *       very little, a statue a lot), surcharge for Poké Ball themed ones, × global multiplier; plushes use
 *       the economy's plush price (tcgshop-economy.json). A fixed price in itemPrices overrides everything.</li>
 *   <li>Where: 2.4.0: ONLY the Furniture Vendor. He also sells every display, machine, poster, play table, casino game...
 *       that the phone Market and the Wholesaler had ({@link #movedGoods()}: same price as there, no buyback).</li>
 *   <li>Buyback at a reduced % and only for furniture bought in the shop and still unused (they carry the
 *       {@link #STOCK_MARK} mark in CUSTOM_DATA; placing and breaking them loses it). This way you can't craft furniture from
 *       cheap materials in the Furnicrafter and sell it to the shop. Plushes aren't craftable: they are always bought back.</li>
 *   <li>Exclusives (v0.9): the luxury statues from dev.tcgshop.luxury, only at the Furniture Vendor (2.4.0: not on the phone),
 *       at a fixed price (config/tcgshop-luxury.json) and with no buyback.</li>
 *   <li>Everything is validated on the server (distance to the NPC, phone in the inventory, item
 *       in the catalog, balance and units you actually have).</li>
 *   <li>1.0: the Furniture Vendor (and the Wholesaler) also buy Mega Stones: Trade with item {@link TraderGoods#MEGA_TRADE_ID}
 *       and sell = true sells every one you carry ({@link TraderGoods#sellMegaStones}).</li>
 * </ul>
 */
public final class FurnitureShop {
    /** Categories in UI order. */
    public static final String[] CATEGORIES = {"all", "luxury", "shop", "displays", "casino", "seating", "tables", "kitchen", "storage", "lighting", "textiles",
            "building", "plants", "bathroom", "decor", "plush", "other"};

    public static final int KIND_NONE = -1, KIND_SELLER = 0, KIND_WHOLESALER = 1, KIND_PHONE = 2;

    // Default values; can be overridden from the economy (hook in EconomyConfig.apply)
    /** Global multiplier for furniture prices. */
    public static double PRICE_MULT = 1.0;
    /** Purchase factor by location: Furniture Vendor, Wholesaler, phone (home delivery). */
    public static double SELLER_FACTOR = 0.9, WHOLESALER_FACTOR = 1.0, PHONE_FACTOR = 1.15;
    /** Share of the base price you get back when selling: to the Furniture Vendor / to the Wholesaler or by phone. */
    public static double SELLER_BUYBACK = 0.5, OTHER_BUYBACK = 0.35;
    /** Chance that the Furniture Vendor appears on each attempt (2 per Minecraft day). */
    public static double SELLER_CHANCE = 0.35;
    /** Plushes: factor applied to the economy's plush price. */
    public static double PLUSH_FACTOR = 1.0;

    private static final double MAX_DISTANCE = 10.0;

    /** Mark (boolean in CUSTOM_DATA) on furniture sold by the shop: only those are bought back. */
    public static final String STOCK_MARK = "tcgshop_furniture";

    private FurnitureShop() {}

    // ------------------------------------------------------------------ "bought in the shop" mark (common)

    /** Can it be sold to the shop? Plushes always; furniture only if it carries the purchase mark (never placed). */
    public static boolean isShopStock(ItemStack st) {
        if (st.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(st.getItem());
        if (CobbleFurniesCompat.isPlush(id)) return true;
        CustomData data = st.get(DataComponents.CUSTOM_DATA);
        return data != null && data.contains(STOCK_MARK);
    }

    /** n units exactly as the shop delivers them (furniture with the purchase mark). */
    public static ItemStack stockStack(Item item, int n) {
        ItemStack st = new ItemStack(item, n);
        if (!CobbleFurniesCompat.isPlush(BuiltInRegistries.ITEM.getKey(item)))
            CustomData.update(DataComponents.CUSTOM_DATA, st, nbt -> nbt.putBoolean(STOCK_MARK, true));
        return st;
    }

    // ------------------------------------------------------------------ catalog and prices (common client / server)

    private static Set<String> tokens(ResourceLocation id) {
        return new HashSet<>(Arrays.asList(id.getPath().toLowerCase(Locale.ROOT).split("[_/]")));
    }

    private static boolean any(Set<String> t, String... words) {
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }

    /** The mod's own furniture: 1.1 decor / freshener / wide door ({@link CleanBlocks#CATALOG}) and 1.2 Noir shelves ({@link BlackShelves}). */
    public static boolean ownCatalog(ResourceLocation id) {
        return CleanBlocks.isCatalog(id) || BlackShelves.isCatalog(id) || CleaningRobot.isCatalog(id) // 1.3.5: the cleaning robot
                || PokemonRepeller.isCatalog(id) // 1.3.5 (F5): the Pokemon repeller
                || LightingBlocks.isCatalog(id); // 1.4.0 (F7): the Lighting collection
    }

    private static Set<Item> moved;

    /**
     * 2.4.0: what the phone Market and the Wholesaler used to sell and is now only the Furniture Seller's: shop and home
     * displays, RGB displays, casino games and scratch tickets, the Poké Roulette, cash register, posters, play table,
     * theft detector and Closing Bell; plus the new Ground Leveler. Sold at their old price (ShopServer.priceOf, with the
     * store sale event), unmarked (they stack with crafted ones) and never bought back. The wall freshener and the
     * plushies were already in his catalog.
     */
    public static Set<Item> movedGoods() {
        if (moved != null) return moved;
        Set<Item> s = new java.util.LinkedHashSet<>(List.of(TcgBlocks.CASH_REGISTER_ITEM, TcgBlocks.THEFT_DETECTOR_ITEM, TcgItems.CLOSING_BELL,
                TcgItems.GROUND_LEVELER, TcgBlocks.POSTER_ITEM, TcgBlocks.PLAY_TABLE_ITEM, TcgBlocks.CARD_STAND_ITEM, TcgBlocks.DISPLAY_CASE_ITEM,
                TcgBlocks.PACK_SHELF_ITEM, TcgBlocks.GONDOLA_ITEM, TcgBlocks.BOX_PALLET_ITEM, TcgBlocks.PEDESTAL_ITEM, TcgBlocks.CARD_WALL_ITEM));
        s.addAll(Arrays.asList(TcgBlocks.NEW_SHOP_DISPLAYS));
        s.addAll(Arrays.asList(TcgBlocks.HOME_DISPLAYS));
        s.addAll(RgbDisplays.ITEMS);
        s.addAll(dev.tcgshop.casino.CasinoBlocks.ITEMS);
        s.add(TcgBlocks.ROULETTE_ITEM);
        return moved = java.util.Collections.unmodifiableSet(s);
    }

    public static boolean isMoved(ResourceLocation id) {
        return id != null && ownItem(id) && movedGoods().contains(BuiltInRegistries.ITEM.get(id));
    }

    private static boolean ownItem(ResourceLocation id) {
        return dev.tcgshop.TcgShop.MOD_ID.equals(id.getNamespace()) && BuiltInRegistries.ITEM.containsKey(id);
    }

    /**
     * Is it sold only by the Furniture Seller (his own catalog, CobbleFurnies / Cozyhome furniture, luxury statues, and since
     * 2.4.0 plushies and {@link #movedGoods()})? The phone Market and the Wholesaler refuse all of it (PhoneStore.buy).
     */
    public static boolean isFurnitureGood(ItemStack st) {
        if (st == null || st.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(st.getItem());
        return ownCatalog(id) || CobbleFurniesCompat.isFurniture(id) || CobbleFurniesCompat.isFurnitureBlock(id)
                || dev.tcgshop.luxury.LuxuryShop.isExclusive(id) || CobbleFurniesCompat.isPlush(id) || isMoved(id);
    }

    /** 2.4.0: every plain (non-luxury) item id of his catalog, in catalog order. The selftest "goods_split" reads it too. */
    public static List<ResourceLocation> catalogIds() {
        Set<ResourceLocation> ids = new java.util.LinkedHashSet<>();
        for (Item it : movedGoods()) ids.add(BuiltInRegistries.ITEM.getKey(it));
        for (Item it : CleanBlocks.CATALOG) ids.add(BuiltInRegistries.ITEM.getKey(it)); // 1.1: our own decor is always on sale
        for (Item it : BlackShelves.ITEMS) ids.add(BuiltInRegistries.ITEM.getKey(it)); // 1.2: the Noir shelves
        for (Item it : LightingBlocks.ITEMS) ids.add(BuiltInRegistries.ITEM.getKey(it)); // 1.4.0 (F7): the Lighting collection
        ids.add(BuiltInRegistries.ITEM.getKey(CleaningRobot.ITEM)); // 1.3.5
        ids.add(BuiltInRegistries.ITEM.getKey(PokemonRepeller.ITEM)); // 1.3.5 (F5)
        if (CobbleFurniesCompat.available()) ids.addAll(CobbleFurniesCompat.all());
        return new ArrayList<>(ids);
    }

    /** Category of a furniture/plush item from the words in its id. */
    public static String category(ResourceLocation id) {
        if (dev.tcgshop.luxury.LuxuryShop.isExclusive(id)) return "luxury"; // luxury statues and the mansion key (Exclusives)
        if (LightingBlocks.isCatalog(id)) return "lighting"; // 1.4.0 (F7): our own lamps have their own category
        if (isMoved(id)) { // 2.4.0
            Item it = BuiltInRegistries.ITEM.get(id);
            if (it == TcgBlocks.POSTER_ITEM) return "decor";
            if (it == TcgBlocks.ROULETTE_ITEM || dev.tcgshop.casino.CasinoBlocks.ITEMS.contains(it)) return "casino";
            return it == TcgBlocks.CASH_REGISTER_ITEM || it == TcgBlocks.THEFT_DETECTOR_ITEM || it == TcgBlocks.PLAY_TABLE_ITEM
                    || it == TcgItems.CLOSING_BELL || it == TcgItems.GROUND_LEVELER ? "shop" : "displays";
        }
        if (ownCatalog(id)) return "shop"; // 1.1: our own decor, the wall freshener and the wide door; 1.2: the Noir shelves
        if (CobbleFurniesCompat.isPlush(id)) return "plush";
        Set<String> t = tokens(id);
        String path = id.getPath();
        if (any(t, "toilet", "bath", "bathtub", "shower", "towel")) return "bathroom";
        if (any(t, "stove", "sink", "fridge", "oven", "microwave", "cabinetry", "kitchen", "toaster", "counter") || path.contains("upper_cabinet"))
            return "kitchen";
        if (any(t, "chair", "stool", "sofa", "armchair", "couch", "bench", "seat")) return "seating";
        if (any(t, "table", "desk", "nightstand")) return "tables";
        if (any(t, "cabinet", "drawer", "shelf", "bookshelf", "wardrobe", "dresser", "locker", "support", "crate")) return "storage";
        if (any(t, "lamp", "lantern", "chandelier", "sconce", "candle")) return "lighting";
        if (any(t, "curtain", "carpet", "rug", "wool", "pillow", "cushion")) return "textiles";
        if (any(t, "potted", "plant", "topiary", "bonsai", "pothos", "fern", "cactus", "flower", "vase")) return "plants";
        if (any(t, "floor", "planks", "mosaic", "porcelain", "ceramic", "tile", "tiles", "brick", "wall")) return "building";
        if (any(t, "tv", "statue", "painting", "clock", "mirror", "poster", "radio", "computer", "pc", "trophy")) return "decor";
        return "other";
    }

    /** Base price (before the where-you-buy factor) in CobbleDollars. */
    public static long basePrice(ResourceLocation id) {
        if (isMoved(id)) return Math.max(1, ShopServer.storePrice(new ItemStack(BuiltInRegistries.ITEM.get(id)), 1.0)); // 2.4.0: the old store price
        Long fixed = dev.tcgshop.EconomyConfig.INSTANCE.itemPrices == null ? null : dev.tcgshop.EconomyConfig.INSTANCE.itemPrices.get(id.toString());
        if (fixed != null) return Math.max(1, fixed);
        if (CleaningRobot.isCatalog(id)) return Math.max(1, CleaningRobot.price()); // 1.3.5: CleanConfig.robotPrice
        if (PokemonRepeller.isCatalog(id)) return Math.max(1, PokemonRepeller.price()); // 1.3.5 (F5): CleanConfig.repellerPrice
        if (ownCatalog(id)) { // 1.1: our own items have fixed prices (CleanBlocks.PRICES; 1.2: BlackShelves.PRICES)
            Item ownItem = BuiltInRegistries.ITEM.get(id);
            Long own = CleanBlocks.PRICES.containsKey(ownItem) ? CleanBlocks.PRICES.get(ownItem)
                    : BlackShelves.PRICES.containsKey(ownItem) ? BlackShelves.PRICES.get(ownItem) : LightingBlocks.PRICES.get(ownItem); // 1.4.0 (F7)
            return Math.max(1, own == null ? 3_000 : own);
        }
        if (CobbleFurniesCompat.isPlush(id)) {
            Item it = BuiltInRegistries.ITEM.get(id);
            return Math.max(1, Math.round(ShopServer.priceOf(new ItemStack(it), 1.0) * PLUSH_FACTOR));
        }
        Set<String> t = tokens(id);
        String path = id.getPath();
        double p;
        if (any(t, "statue")) p = t.contains("ancient") ? 60_000 : 35_000;
        else if (any(t, "tv", "computer", "pc")) p = 18_000;
        else if (any(t, "fridge")) p = 14_000;
        else if (any(t, "stove", "oven")) p = 10_000;
        else if (any(t, "sink", "toilet", "bathtub", "bath", "shower")) p = 7_000;
        else if (any(t, "sofa", "couch")) p = 7_500;
        else if (any(t, "armchair")) p = 5_500;
        else if (any(t, "desk")) p = 6_000;
        else if (any(t, "furnicrafter")) p = 9_000;
        else if (any(t, "bonsai")) p = 5_000;
        else if (path.contains("upper_cabinet") || any(t, "cabinetry")) p = 3_800;
        else if (any(t, "cabinet", "wardrobe", "dresser")) p = 4_500;
        else if (any(t, "drawer", "bookshelf", "shelf")) p = 4_000;
        else if (any(t, "table")) p = 3_800;
        else if (any(t, "nightstand")) p = 2_800;
        else if (any(t, "chair", "bench")) p = 2_600;
        else if (any(t, "stool", "seat")) p = 1_600;
        else if (any(t, "lamp", "lantern", "chandelier", "sconce")) p = 3_200;
        else if (any(t, "curtain")) p = 1_800;
        else if (any(t, "potted", "plant", "topiary", "pothos", "fern", "cactus", "flower", "vase")) p = 2_200;
        else if (any(t, "support")) p = 900;
        else if (any(t, "carpet", "rug")) p = 650;
        else if (any(t, "wool")) p = 900;
        else if (any(t, "floor", "planks", "mosaic", "porcelain", "ceramic", "tile", "tiles", "brick")) p = 450;
        else p = 3_000;
        // Poké Ball / "dark" themed: somewhat more expensive
        if (path.contains("poke_ball") || path.contains("pokeball")) p *= 1.6;
        else if (t.contains("dark")) p *= 1.1;
        // round nicely to 50
        long v = Math.round(p * PRICE_MULT / 50.0) * 50L;
        return Math.max(50, v);
    }

    private static double buyFactor(int kind) {
        return switch (kind) {
            case KIND_SELLER -> SELLER_FACTOR;
            case KIND_PHONE -> PHONE_FACTOR;
            default -> WHOLESALER_FACTOR;
        };
    }

    /** What you pay for one unit. */
    public static long buyPrice(ResourceLocation id, int kind) {
        if (isMoved(id)) return basePrice(id); // 2.4.0: exactly what the store charged
        if (CleaningRobot.isCatalog(id)) return basePrice(id); // 1.3.5: the robot costs the same at the seller and on the phone
        if (PokemonRepeller.isCatalog(id)) return basePrice(id); // 1.3.5 (F5): so does the Pokemon repeller
        return Math.max(1, Math.round(basePrice(id) * buyFactor(kind)));
    }

    /**
     * What you get for one unit. Never more than the cheapest purchase price (no arbitrage with the shop itself;
     * arbitrage with the Furnicrafter is blocked by the purchase mark, see isShopStock).
     */
    public static long sellPrice(ResourceLocation id, int kind) {
        if (isMoved(id)) return 0; // 2.4.0: never bought back (craftable, stealable from a sale, and it never was)
        double rate = kind == KIND_SELLER ? SELLER_BUYBACK : OTHER_BUYBACK;
        double minFactor = Math.min(SELLER_FACTOR, Math.min(WHOLESALER_FACTOR, PHONE_FACTOR));
        rate = Math.max(0, Math.min(rate, minFactor * 0.9));
        // plushes are also sold at the Market/Wholesaler at ~80% of their price: reselling them must never be profitable
        if (CobbleFurniesCompat.isPlush(id)) rate = Math.min(rate, 0.7);
        return Math.max(1, Math.round(basePrice(id) * rate));
    }

    // ------------------------------------------------------------------ server

    /** Shop kind for that source, or KIND_NONE if the player can't use it right now. */
    public static int kindOf(ServerPlayer player, int source) {
        if (source == -1)
            // by item type, ignoring components (a phone renamed on an anvil also counts)
            return player.getInventory().contains(st -> st.is(TcgItems.TCG_PHONE)) ? KIND_PHONE : KIND_NONE;
        Entity e = player.level().getEntity(source);
        if (e == null || !e.isAlive() || e.distanceToSqr(player) > MAX_DISTANCE * MAX_DISTANCE) return KIND_NONE;
        if (dev.tcgshop.entity.ClosingBell.isLeaving(e)) return KIND_NONE; // 2.1.1: rung out: no more business by payload either
        if (e instanceof FurnitureSellerEntity) return KIND_SELLER;
        if (e instanceof WholesalerEntity) return KIND_WHOLESALER;
        return KIND_NONE;
    }

    /** Reason (translation key) why that source is unavailable. */
    private static String deniedReason(int source) {
        return source == -1 ? SELLER_ONLY : "tcgshop.furn.err_far";
    }

    /** 2.4.0: furniture is not sold by phone or by the Wholesaler. */
    public static final String SELLER_ONLY = "tcgshop.furn.seller_only";

    private static void send(ServerPlayer player, FurniturePayloads.Open p) {
        if (Net.INSTANCE.canSend(player, FurniturePayloads.Open.ID)) Net.INSTANCE.send(player, p);
    }

    /** Sends the catalog with that source's prices. openScreen = open the Vendor screen on the client. */
    public static void open(ServerPlayer player, int source, boolean openScreen) {
        int kind = kindOf(player, source);
        // always reply: otherwise the panel stays on "Loading catalog" forever
        if (kind == KIND_NONE) {
            send(player, FurniturePayloads.Open.denied(source, balance(player), deniedReason(source)));
            return;
        }
        if (kind != KIND_SELLER) { // 2.4.0: only the Furniture Seller, whatever the phone tier
            send(player, FurniturePayloads.Open.denied(source, balance(player), SELLER_ONLY));
            return;
        }
        // luxury statues (Exclusives): at a fixed price and with no buyback
        List<ResourceLocation> statues = dev.tcgshop.luxury.LuxuryShop.catalog();
        List<ResourceLocation> all = catalogIds();
        List<String> ids = new ArrayList<>(all.size() + statues.size());
        List<Long> buy = new ArrayList<>(all.size() + statues.size()), sell = new ArrayList<>(all.size() + statues.size());
        for (ResourceLocation id : statues) {
            long pr = dev.tcgshop.luxury.LuxuryShop.priceOf(id);
            if (pr <= 0) continue;
            ids.add(id.toString());
            buy.add(pr);
            sell.add(0L); // not resellable
        }
        for (ResourceLocation id : all) {
            if (ids.size() >= FurniturePayloads.MAX_ENTRIES) break;
            ids.add(id.toString());
            buy.add(buyPrice(id, kind));
            sell.add(sellPrice(id, kind));
        }
        send(player, new FurniturePayloads.Open(source, openScreen, true, balance(player), ids, buy, sell, ""));
    }

    private static long balance(ServerPlayer player) {
        return CobbleDollarsBridge.isAvailable() ? CobbleDollarsBridge.getBalance(player) : -1;
    }

    /** Client -> server: requests the catalog (2.4.0: refused unless the source is the Furniture Seller). */
    public static void handleRequest(ServerPlayer player, FurniturePayloads.Request p) {
        open(player, p.source(), false);
    }

    /** Client -> server: buy or sell. */
    public static void handleTrade(ServerPlayer player, FurniturePayloads.Trade p) {
        int kind = kindOf(player, p.source());
        if (kind == KIND_NONE) {
            // a click must never do nothing silently: explain why (without clearing the catalog already shown)
            player.displayClientMessage(Component.translatable(deniedReason(p.source())).withStyle(ChatFormatting.RED), true);
            return;
        }
        if (TraderGoods.MEGA_TRADE_ID.equals(p.item())) { // 1.0: any trader buys Mega Stones (not the phone: it isn't a trader)
            if (p.sell() && TraderGoods.sellMegaStones(player) > 0
                    && player.level().getEntity(p.source()) instanceof FurnitureSellerEntity s) {
                NpcLines.say(s, player, "furn_sell");
                s.flashEmote(TcgNpc.EMOTE_DEAL);
            }
            send(player, new FurniturePayloads.Open(p.source(), false, false, balance(player), List.of(), List.of(), List.of(), ""));
            return;
        }
        if (kind != KIND_SELLER) { // 2.4.0: no furniture trade with the Wholesaler any more
            player.displayClientMessage(Component.translatable(SELLER_ONLY).withStyle(ChatFormatting.RED), true);
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(p.item());
        boolean statue = dev.tcgshop.luxury.LuxuryShop.isExclusive(id); // statues and the mansion key
        if (id == null || (!statue && !ownCatalog(id) && !isMoved(id) && !CobbleFurniesCompat.tradeable(id))) return;
        if (!CobbleDollarsBridge.isAvailable()) {
            player.displayClientMessage(Component.translatable("tcgshop.sell.no_bank").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (!p.sell()) {
            // only charge the price the player saw and confirmed: if it changed (/tcgshop reload with the catalog
            // open), reject it and send them the catalog with the new prices
            long unit = statue ? dev.tcgshop.luxury.LuxuryShop.priceOf(id) : buyPrice(id, kind);
            if (p.price() != unit) {
                player.displayClientMessage(Component.translatable("tcgshop.furn.price_changed").withStyle(ChatFormatting.RED), true);
                open(player, p.source(), false);
                return;
            }
        }
        if (statue) {
            // luxury statues: exclusive to the Furniture Vendor, never resold
            if (p.sell()) dev.tcgshop.luxury.LuxuryShop.refuseSale(player, id);
            else dev.tcgshop.luxury.LuxuryShop.buy(player, id, player.level().getEntity(p.source()));
            send(player, new FurniturePayloads.Open(p.source(), false, false, balance(player), List.of(), List.of(), List.of(), ""));
            return;
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        Entity npc = player.level().getEntity(p.source());
        if (p.sell()) sell(player, kind, id, item, p.qty(), npc);
        else buy(player, kind, id, item, p.qty(), npc);
        // updated balance (without resending the catalog)
        send(player, new FurniturePayloads.Open(p.source(), false, false, balance(player), List.of(), List.of(), List.of(), ""));
    }

    private static void buy(ServerPlayer player, int kind, ResourceLocation id, Item item, int qtyIn, Entity npc) {
        int qty = Math.max(1, Math.min(64, qtyIn));
        // no gambling while a loan is active (the rule the Wholesaler applied to scratch tickets)
        if (item instanceof dev.tcgshop.casino.ScratchCardItem && dev.tcgshop.phone.Loans.blocksPurchase(player, "tcgshop.casino.loan_blocked")) return;
        long total = buyPrice(id, kind) * qty;
        if (!CobbleDollarsBridge.tryCharge(player, total)) {
            player.displayClientMessage(Component.translatable("tcgshop.shop.no_money", PriceService.format(total)).withStyle(ChatFormatting.RED), true);
            if (npc instanceof FurnitureSellerEntity s) NpcLines.say(s, player, "furn_no_money");
            return;
        }
        int max = Math.max(1, new ItemStack(item).getMaxStackSize());
        int left = qty;
        while (left > 0) {
            int n = Math.min(max, left);
            player.getInventory().placeItemBackInInventory(isMoved(id) ? new ItemStack(item, n) : stockStack(item, n)); // with the purchase mark (can be bought back)
            left -= n;
        }
        ShopZones.get(player.serverLevel()).addCost(player.getUUID(), total);
        if (isMoved(id)) { // 2.4.0: shop gear keeps the sales history entry it had when the Wholesaler sold it
            ShopZones.Zone here = ShopZones.get(player.serverLevel()).at(player.blockPosition());
            if (here != null && here.canManage(player.getUUID()))
                SalesHistory.log(player.getServer(), here, SalesHistory.BUY, new ItemStack(item, qty), total, "", SalesHistory.managerKind(here, player),
                        player.getGameProfile().getName(), "supplier");
        }
        dev.tcgshop.lategame.life.LifeHub.cashback(player, total); // 1.3 (C6): VIP membership cashback
        ItemStack shown = new ItemStack(item);
        player.displayClientMessage(Component.translatable("tcgshop.furn.bought", qty, shown.getHoverName(),
                Component.literal(PriceService.format(total)).withStyle(ChatFormatting.GOLD)), false);
        player.level().playSound(null, player.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.PLAYERS, 0.6f, 1.2f);
        if (npc instanceof FurnitureSellerEntity s) {
            NpcLines.say(s, player, "furn_buy");
            s.flashEmote(TcgNpc.EMOTE_MONEY);
        }
        ShopServer.syncZones(player);
    }

    private static void sell(ServerPlayer player, int kind, ResourceLocation id, Item item, int qtyIn, Entity npc) {
        if (sellPrice(id, kind) <= 0) { // 2.4.0: moved shop gear is never bought back
            player.displayClientMessage(Component.translatable("tcgshop.furn.none_to_sell").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        var inv = player.getInventory();
        int want = Math.max(1, Math.min(64 * 36, qtyIn));
        int removed = 0;
        boolean unmarked = false;
        // main inventory only (0-35): never armor or the offhand
        // and only unused items bought in the shop (crafted or already placed ones lack the mark)
        for (int i = 0; i < 36 && removed < want; i++) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty() || !st.is(item)) continue;
            if (!isShopStock(st)) { unmarked = true; continue; }
            int n = Math.min(st.getCount(), want - removed);
            st.shrink(n);
            if (st.isEmpty()) inv.setItem(i, ItemStack.EMPTY);
            removed += n;
        }
        if (removed == 0) {
            player.displayClientMessage(Component.translatable(unmarked ? "tcgshop.furn.not_from_shop" : "tcgshop.furn.none_to_sell")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        inv.setChanged();
        long total = sellPrice(id, kind) * removed;
        CobbleDollarsBridge.add(player, total);
        player.displayClientMessage(Component.translatable("tcgshop.furn.sold", removed, new ItemStack(item).getHoverName(),
                Component.literal(PriceService.format(total)).withStyle(ChatFormatting.GOLD)), false);
        player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.3f);
        if (npc instanceof FurnitureSellerEntity s) {
            NpcLines.say(s, player, "furn_sell");
            s.flashEmote(TcgNpc.EMOTE_DEAL);
        }
        ShopServer.syncZones(player);
    }
}
