package dev.tcgshop.world.npcshop;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.PrintVariant;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.duel.Cosmetics;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0: what only the village card shops sell or give: the shop-stamped promo (a card in the API's EXPANSION_STAMP
 * print with the shop's design id), the Local Exclusive Pack (odds by the shop's archetype), the Pokemon Center ETB (the
 * keeper's catalog), one cosmetic per design (granted with your first purchase there) and the loyalty stamp card.
 *
 * <p>The static part ({@link #cosmetics()}) is pure: Cosmetics builds its table from it during its own static init.
 */
public final class ShopExclusives {
    private ShopExclusives() {}

    /** CUSTOM_DATA key: design id of the shop a promo / Local Exclusive Pack comes from. */
    public static final String STAMP = "tcgshop_shop_stamp";
    /** CUSTOM_DATA key: stamps on a loyalty card. */
    public static final String STAMPS = "tcgshop_stamps";

    public static final String[] ARCHETYPES = {"kiosk", "cottage", "townhouse", "market", "barn", "lighthouse", "greenhouse", "traincar"};
    public static final String[] THEMES = {"oak", "sandstone", "spruce", "acacia", "cherry"};
    /** Main colour per theme (ARGB). */
    private static final int[] THEME_COLOR = {0xFF9C6B3A, 0xFFD9C27E, 0xFF4E3A26, 0xFFC2622E, 0xFFE8A0B4};
    /** Trim colour per archetype (ARGB). */
    private static final int[] ARCH_TRIM = {0xFFF2C14E, 0xFF6FB36F, 0xFF3A6FD8, 0xFFD94B4B, 0xFFF4F6FA, 0xFF2E86DE, 0xFF3FA34D, 0xFF2B2B33};

    /** Every village shop design id, "<archetype>_<theme>" (40). */
    public static List<String> designIds() {
        List<String> l = new ArrayList<>(40);
        for (String a : ARCHETYPES) for (String t : THEMES) l.add(a + "_" + t);
        return l;
    }

    /** Archetype of a design id ("market_oak" -> "market"), or "" if unknown. */
    public static String archetypeOf(@Nullable String designId) {
        if (designId == null) return "";
        for (String a : ARCHETYPES) if (designId.startsWith(a + "_")) return a;
        return "";
    }

    /** Cosmetic kind of an archetype: kiosk/barn sleeve, cottage/lighthouse playmat, townhouse/greenhouse binder cover, market/traincar phone frame. */
    public static Cosmetics.Kind cosmeticKind(String archetype) {
        return switch (archetype) {
            case "cottage", "lighthouse" -> Cosmetics.Kind.PLAYMAT;
            case "townhouse", "greenhouse" -> Cosmetics.Kind.BINDER_COVER;
            case "market", "traincar" -> Cosmetics.Kind.PHONE_FRAME;
            default -> Cosmetics.Kind.SLEEVE;
        };
    }

    /** "<kind>:lcs_<designId>" of a design's cosmetic. */
    public static String cosmeticKey(String designId) {
        return cosmeticKind(archetypeOf(designId)).prefix + ":lcs_" + designId;
    }

    /** The 40 shop cosmetics (grant-only). Pure: no registry or config access. */
    public static List<Cosmetics.Extra> cosmetics() {
        List<Cosmetics.Extra> l = new ArrayList<>(40);
        for (int a = 0; a < ARCHETYPES.length; a++)
            for (int t = 0; t < THEMES.length; t++)
                l.add(new Cosmetics.Extra("lcs_" + ARCHETYPES[a] + "_" + THEMES[t], cosmeticKind(ARCHETYPES[a]), Cosmetics.Rule.CHALLENGE, 0,
                        THEME_COLOR[t], ARCH_TRIM[a]));
        return l;
    }

    // ------------------------------------------------------------------ stamps

    /** Design id stamped on a stack, or null. */
    @Nullable
    public static String stampOf(ItemStack st) {
        CustomData c = st.get(DataComponents.CUSTOM_DATA);
        if (c == null || !c.contains(STAMP)) return null;
        String s = c.copyTag().getString(STAMP);
        return s.isEmpty() ? null : s;
    }

    /** Marks a stack with the shop's design id and a lore line naming the shop. */
    public static ItemStack stamp(ItemStack st, String designId, String nameKey) {
        CustomData.update(DataComponents.CUSTOM_DATA, st, nbt -> nbt.putString(STAMP, designId));
        if (nameKey != null && !nameKey.isEmpty())
            st.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("tcgshop.lcs.stamp_lore", Component.translatable(nameKey))
                    .withStyle(ChatFormatting.GOLD))));
        return st;
    }

    /** A shop-stamped promo of that card item. */
    public static ItemStack promo(Item card, String designId, String nameKey) {
        ItemStack st = PrintVariant.apply(new ItemStack(card), PrintVariant.EXPANSION_STAMP);
        return stamp(st, designId, nameKey);
    }

    /** A Local Exclusive Pack of that shop. */
    public static ItemStack localPack(String designId, String nameKey) {
        return stamp(new ItemStack(NpcShopItems.LOCAL_EXCLUSIVE_PACK), designId, nameKey);
    }

    // ------------------------------------------------------------------ Local Exclusive Pack

    /** Odds of the pack's hit slot by archetype: {chance of tier >= 2, chance of tier >= 3, chance the hit is shop-stamped}. */
    static double[] packOdds(String archetype) {
        return switch (archetype) {
            case "kiosk" -> new double[]{0.30, 0.03, 0.10};
            case "cottage" -> new double[]{0.35, 0.04, 0.15};
            case "townhouse" -> new double[]{0.40, 0.06, 0.15};
            case "market" -> new double[]{0.45, 0.06, 0.10};
            case "barn" -> new double[]{0.38, 0.05, 0.25};
            case "lighthouse" -> new double[]{0.50, 0.10, 0.20};
            case "greenhouse" -> new double[]{0.42, 0.05, 0.30};
            case "traincar" -> new double[]{0.55, 0.12, 0.12};
            default -> new double[]{0.35, 0.04, 0.10};
        };
    }

    /** Cards in one Local Exclusive Pack: 3 commons/uncommons, 1 rare, 1 hit (archetype odds, maybe shop-stamped). Pure apart from the registry. */
    public static List<ItemStack> packContents(@Nullable String designId, RandomSource r) {
        String arch = archetypeOf(designId);
        double[] odds = packOdds(arch);
        List<ItemStack> out = new ArrayList<>(5);
        for (int i = 0; i < 3; i++) add(out, NpcShopStock.randomCard(r, 0, 0));
        add(out, NpcShopStock.randomCard(r, 1, 1));
        double roll = r.nextDouble();
        int min = roll < odds[1] ? 3 : roll < odds[0] ? 2 : 1;
        Item hit = NpcShopStock.randomCard(r, min, 3);
        if (hit != null) {
            ItemStack st = new ItemStack(hit);
            if (designId != null && r.nextDouble() < odds[2]) st = promo(hit, designId, "tcgshop.lcs.design." + designId);
            out.add(st);
        }
        return out;
    }

    private static void add(List<ItemStack> out, @Nullable Item it) {
        if (it != null) out.add(new ItemStack(it));
    }

    /** Opens one pack for the player (the cards go to the inventory). */
    static void openPack(ServerPlayer p, ItemStack pack) {
        List<ItemStack> cards = packContents(stampOf(pack), p.getRandom());
        if (cards.isEmpty()) {
            p.displayClientMessage(Component.translatable("tcgshop.lcs.pack.empty").withStyle(ChatFormatting.RED), true);
            return;
        }
        pack.consume(1, p);
        ItemStack best = ItemStack.EMPTY;
        int bestTier = -1;
        for (ItemStack c : cards) {
            int tier = CardInfo.isCard(c) ? Rarity.of(CardInfo.id(c)).tier : 0;
            if (tier > bestTier) { bestTier = tier; best = c; }
            p.getInventory().placeItemBackInInventory(c);
        }
        p.displayClientMessage(Component.translatable("tcgshop.lcs.pack.opened", cards.size(), best.getHoverName()).withStyle(ChatFormatting.GOLD), false);
        p.level().playSound(null, p.blockPosition(), dev.tcgshop.TcgSounds.PACK_OPEN, SoundSource.PLAYERS, 1f, 1.1f);
    }

    // ------------------------------------------------------------------ loyalty + per-shop cosmetic

    public static int stamps(ItemStack card) {
        CustomData c = card.get(DataComponents.CUSTOM_DATA);
        return c == null ? 0 : c.copyTag().getInt(STAMPS);
    }

    static void setStamps(ItemStack card, int n) {
        CustomData.update(DataComponents.CUSTOM_DATA, card, nbt -> nbt.putInt(STAMPS, n));
    }

    /**
     * After a purchase in a village shop: the design's cosmetic (first time), and a loyalty stamp when the purchase is
     * worth at least loyaltyMinPurchase (a card is given on the first one; a full card pays out a free Local Exclusive Pack).
     */
    public static void onPurchase(ServerPlayer p, NpcShopState.Shop shop, long paid) {
        if (!shop.designId.isEmpty()) Cosmetics.grant(p, cosmeticKey(shop.designId)); // false when owned: no message
        NpcShopConfig c = NpcShopConfig.INSTANCE;
        if (paid < c.loyaltyMinPurchase) return;
        ItemStack card = ItemStack.EMPTY;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.is(NpcShopItems.LOYALTY_CARD)) { card = st; break; }
        }
        if (card.isEmpty()) {
            card = new ItemStack(NpcShopItems.LOYALTY_CARD);
            setStamps(card, 1);
            p.getInventory().placeItemBackInInventory(card);
            p.displayClientMessage(Component.translatable("tcgshop.lcs.loyalty.new", c.loyaltyStamps).withStyle(ChatFormatting.AQUA), false);
            return;
        }
        int n = stamps(card) + 1;
        if (n >= c.loyaltyStamps) {
            setStamps(card, 0);
            p.getInventory().placeItemBackInInventory(localPack(shop.designId, shop.nameKey));
            p.displayClientMessage(Component.translatable("tcgshop.lcs.loyalty.full").withStyle(ChatFormatting.GOLD), false);
            p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.4f);
        } else {
            setStamps(card, n);
            p.displayClientMessage(Component.translatable("tcgshop.lcs.loyalty.stamp", n, c.loyaltyStamps).withStyle(ChatFormatting.AQUA), true);
        }
    }

    /** Visit advancements: 1, 10, 25 and 40 distinct village shops. */
    static void visitAdvancements(ServerPlayer p, int visited) {
        if (visited >= 1) CardAdvancements.grant(p, "lcs_visit_1");
        if (visited >= 10) CardAdvancements.grant(p, "lcs_visit_10");
        if (visited >= 25) CardAdvancements.grant(p, "lcs_visit_25");
        if (visited >= 40) CardAdvancements.grant(p, "lcs_visit_40");
    }
}
