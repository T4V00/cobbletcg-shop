package dev.tcgshop.item;

import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.binder.PersonalBinderData;
import dev.tcgshop.entity.TcgEntities;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SpawnEggItem;

public final class TcgItems {
    public static final DataComponentType<PersonalBinderData> PERSONAL_BINDER_DATA = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "personal_binder"),
            DataComponentType.<PersonalBinderData>builder().persistent(PersonalBinderData.CODEC).networkSynchronized(PersonalBinderData.PACKET_CODEC.cast()).build());

    public static final DataComponentType<dev.tcgshop.collection.BinderTag> BINDER_TAG = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "binder_tag"),
            DataComponentType.<dev.tcgshop.collection.BinderTag>builder().persistent(dev.tcgshop.collection.BinderTag.CODEC)
                    .networkSynchronized(dev.tcgshop.collection.BinderTag.PACKET_CODEC.cast()).build());

    public static final Item GENERAL_BINDER = register("general_binder",
            new GeneralBinderItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));
    public static final Item PERSONAL_BINDER = register("personal_binder",
            new PersonalBinderItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)
                    .component(PERSONAL_BINDER_DATA, PersonalBinderData.DEFAULT)));
    public static final Item NERD_GLOVES = register("nerd_gloves", new NerdGlovesItem(new Item.Properties().stacksTo(1)));
    /** 1.1: Box-Opening Gloves (buy-only, no recipe): Nerd Gloves + "open the whole box" (pack.BoxGloves). */
    public static final Item BOX_GLOVES = register("box_gloves", new BoxGlovesItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    public static final Item MANAGER_GOGGLES = register("manager_goggles", new ManagerGogglesItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));
    public static final Item TCG_PHONE = register("tcg_phone", new PhoneItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));
    /** 2.1.1: Basic Phone (survival-craftable): only the phone Market + the upgrade into the TCG Phone (phone.BasicPhone). */
    public static final Item BASIC_PHONE = register("basic_phone", new BasicPhoneItem(new Item.Properties().stacksTo(1)));
    public static final Item DEODORANT_SPRAY = register("deodorant_spray", new DeodorantSprayItem(new Item.Properties().durability(72)));
    /** 0.9 events: mop (puddles, droppings, mess) and repair kit (sparks, scorch marks, showcases). */
    public static final Item MOP = register("mop", new dev.tcgshop.events.incident.IncidentToolItem(new Item.Properties().durability(64), "mop"));
    public static final Item REPAIR_KIT = register("repair_kit", new dev.tcgshop.events.incident.IncidentToolItem(new Item.Properties().durability(12), "repair_kit"));
    /** 1.2: Grade-Breaking Pliers (buy-only): crack a slab below Grade 5.0 into a partially damaged card (Card Restorer). */
    public static final Item GRADE_PLIERS = register("grade_pliers", new GradePliersItem(new Item.Properties().durability(GradePliersItem.USES).rarity(Rarity.UNCOMMON)));
    /** 2.1.1: Closing Bell: right-click one customer / visiting NPC and it walks far away, then vanishes unseen (entity.ClosingBell). */
    public static final Item CLOSING_BELL = register("closing_bell", new ClosingBellItem(new Item.Properties().stacksTo(1)));
    /** 2.4.0: Ground Leveler: flattens a square of natural land, 2 uses (world.leveler.GroundLeveler). */
    public static final Item GROUND_LEVELER = register("ground_leveler", new GroundLevelerItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE).fireResistant()));
    public static final Item WHOLESALER_SPAWN_EGG = register("wholesaler_spawn_egg",
            new SpawnEggItem(TcgEntities.WHOLESALER, 0x5B3A1E, 0xF2C230, new Item.Properties()));
    public static final Item FURNITURE_SELLER_SPAWN_EGG = register("furniture_seller_spawn_egg",
            new SpawnEggItem(TcgEntities.FURNITURE_SELLER, 0x8D6E63, 0xFFD9A0, new Item.Properties()));
    public static final Item TRADER_SPAWN_EGG = register("trader_spawn_egg",
            new SpawnEggItem(TcgEntities.TRADER, 0x2E6B5A, 0xF5E6A8, new Item.Properties()));
    public static final Item SCALPER_SPAWN_EGG = register("scalper_spawn_egg",
            new SpawnEggItem(TcgEntities.SCALPER, 0x3B3F4A, 0xE0B33C, new Item.Properties()));

    public static final CreativeModeTab GROUP = Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "main"),
            Platform.INSTANCE.creativeTab()
                    .icon(() -> new ItemStack(GENERAL_BINDER))
                    .title(Component.translatable("itemGroup.tcgshop"))
                    .displayItems((ctx, e) -> {
                        e.accept(GENERAL_BINDER);
                        e.accept(PERSONAL_BINDER);
                        e.accept(NERD_GLOVES);
                        e.accept(BOX_GLOVES);
                        e.accept(MANAGER_GOGGLES);
                        e.accept(TCG_PHONE);
                        e.accept(BASIC_PHONE); // 2.1.1
                        e.accept(DEODORANT_SPRAY);
                        e.accept(MOP);
                        e.accept(REPAIR_KIT);
                        e.accept(GRADE_PLIERS); // 1.2
                        e.accept(CLOSING_BELL); // 2.1.1
                        e.accept(GROUND_LEVELER); // 2.4.0
                        e.accept(dev.tcgshop.bandolier.BallBandolier.ITEM); // 2.3.0: Ball Bandolier
                        for (dev.tcgshop.shop.ShopTier t : dev.tcgshop.shop.ShopTier.values()) e.accept(dev.tcgshop.shop.TcgBlocks.CORE_ITEMS.get(t));
                        e.accept(dev.tcgshop.shop.TcgBlocks.DISPLAY_CASE_ITEM);
                        e.accept(dev.tcgshop.shop.TcgBlocks.CARD_STAND_ITEM);
                        e.accept(dev.tcgshop.shop.TcgBlocks.PACK_SHELF_ITEM);
                        e.accept(dev.tcgshop.shop.TcgBlocks.CASH_REGISTER_ITEM);
                        e.accept(dev.tcgshop.shop.TcgBlocks.GONDOLA_ITEM);
                        e.accept(dev.tcgshop.shop.TcgBlocks.BOX_PALLET_ITEM);
                        e.accept(dev.tcgshop.shop.TcgBlocks.PEDESTAL_ITEM);
                        e.accept(dev.tcgshop.shop.TcgBlocks.CARD_WALL_ITEM);
                        for (Item it : dev.tcgshop.shop.TcgBlocks.NEW_SHOP_DISPLAYS) e.accept(it);
                        for (Item it : dev.tcgshop.shop.TcgBlocks.HOME_DISPLAYS) e.accept(it);
                        for (Item it : dev.tcgshop.shop.RgbDisplays.ITEMS) e.accept(it); // 1.0 RGB displays
                        e.accept(dev.tcgshop.shop.TcgBlocks.POSTER_ITEM);
                        e.accept(dev.tcgshop.shop.TcgBlocks.PLAY_TABLE_ITEM);
                        e.accept(dev.tcgshop.shop.TcgBlocks.THEFT_DETECTOR_ITEM);
                        e.accept(dev.tcgshop.shop.TcgBlocks.ROULETTE_ITEM);
                        for (Item it : dev.tcgshop.casino.CasinoBlocks.ITEMS) e.accept(it); // 1.0 beta 3 casino
                        e.accept(dev.tcgshop.shop.TcgBlocks.MYSTERY_BOX);
                        for (Item it : dev.tcgshop.luxury.LuxuryBlocks.items()) e.accept(it);
                        e.accept(dev.tcgshop.lategame.hall.HallBlocks.ITEM); // 1.3 (C1) Customer's Hall
                        e.accept(dev.tcgshop.lategame.hall.HallBlocks.WIDE_ITEM); // 1.4.0 (H) Customer's Hall (Wide)
                        e.accept(dev.tcgshop.lategame.vending.VendingBlocks.ITEM); // 1.3 (C2) village vending machine
                        for (Item it : dev.tcgshop.lategame.milestones.MilestoneItems.TROPHIES) e.accept(it); // 1.3 (C2) trillionaire trophies
                        for (Item it : dev.tcgshop.lategame.cards.CardItems.items()) e.accept(it); // 1.3 (C3b) cases, premium pack, crown, walls, board
                        for (Item it : dev.tcgshop.lategame.peak.PeakBlocks.items()) e.accept(it); // 1.3 (C4a) luxury cosmetics, VIP sofa, statues
                        for (Item it : dev.tcgshop.lategame.life.LifeBlocks.items()) e.accept(it); // 1.3 (C6) shuttle stop, high-roller table, membership card
                        // 1.3 (C7) theme park structures, path, lamp: operator-items view only (park content is licence-gated)
                        if (ctx.hasPermissions()) for (Item it : dev.tcgshop.lategame.park.ParkBlocks.items()) e.accept(it);
                        e.accept(dev.tcgshop.world.WorldLoot.TRASH_CAN_ITEM); // 1.0 decorative trash can
                        for (Item it : dev.tcgshop.shop.CleanBlocks.CATALOG) e.accept(it); // 1.1 wall freshener, wide door, decor
                        for (Item it : dev.tcgshop.shop.BlackShelves.ITEMS) e.accept(it); // 1.2 Noir shelves
                        for (Item it : dev.tcgshop.shop.LightingBlocks.ITEMS) e.accept(it); // 1.4.0 (F7) Lighting collection
                        e.accept(dev.tcgshop.shop.CleaningRobot.ITEM); // 1.3.5 cleaning robot
                        e.accept(dev.tcgshop.shop.PokemonRepeller.ITEM); // 1.3.5 (F5) Pokemon repeller
                        // 1.7.0: every sold booster box, the sealed products of a few showcase sets (one of each kind) and the vaults
                        for (ItemStack st : dev.tcgshop.shop.sealed.SealedProducts.creativeStacks()) e.accept(st);
                        for (Item it : dev.tcgshop.world.tower.TowerBlocks.items()) e.accept(it); // 1.9.0: Tower Map
                        e.accept(dev.tcgshop.world.sanctuary.Sanctuary.SHEET); // 2.6.0
                        for (Item it : dev.tcgshop.world.npcshop.NpcShopItems.items()) e.accept(it); // 1.9.0: Local Exclusive Pack, loyalty card
                        for (Item it : dev.tcgshop.world.plan.BuildingPlans.items()) e.accept(it); // 2.7.0
                        for (Item it : dev.tcgshop.world.prefab.PrefabShops.items()) e.accept(it); // 1.9.0: Shop Kits
                        for (Item it : dev.tcgshop.world.gym.GymItems.items()) e.accept(it); // 1.9.0: badges, badge case, Gym Map
                        for (ItemStack st : dev.tcgshop.compat.rct.RctItems.creativeStacks()) e.accept(st); // 2.2.0 (gyms): the 32 Gym Leader Cards
                        for (ItemStack st : dev.tcgshop.coins.TcgCoins.creativeStacks()) e.accept(st); // 2.2.1: the collector coins
                        e.accept(WHOLESALER_SPAWN_EGG);
                        e.accept(FURNITURE_SELLER_SPAWN_EGG);
                        e.accept(TRADER_SPAWN_EGG);
                        e.accept(SCALPER_SPAWN_EGG);
                    })
                    .build());

    private TcgItems() {}

    private static Item register(String name, Item item) {
        return Registry.register(BuiltInRegistries.ITEM, ResourceKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, name)), item);
    }

    public static void init() {
        dev.tcgshop.compat.rct.RctItems.init(); // 2.2.0 (gyms): Gym Leader Card + its components
        dev.tcgshop.coins.TcgCoins.init(); // 2.2.1: collector coins (tcgshop:tcg_coin + tcgshop:coin_design)
        dev.tcgshop.bandolier.BallBandolier.init(); // 2.3.0: Ball Bandolier (tcgshop:ball_bandolier + tcgshop:bandolier)
    }
}
