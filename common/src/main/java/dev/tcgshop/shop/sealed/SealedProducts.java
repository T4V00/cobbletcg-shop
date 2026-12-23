package dev.tcgshop.shop.sealed;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.item.CardItems;
import dev.masterball.api.platform.Net;
import dev.tcgshop.TcgShop;
import dev.tcgshop.TcgSounds;
import dev.tcgshop.shop.BoosterBox;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.jetbrains.annotations.Nullable;

/**
 * 1.7.0 (Phase 3): sealed products of every set that really had them (catalog "products"): ETBs, bundles, tins,
 * blisters, collection boxes, UPCs, Build &amp; Battle and theme decks. One item ("tcgshop:sealed_product") with a
 * {kind, set} component, and one placeable block per {@link SealedKind.Family} (a block entity keeps the data).
 * Opening one gives its sealed packs (opened later the usual way, with the box animation for 6+ packs), the promo card
 * and, for a theme deck, its cards.
 */
public final class SealedProducts {
    private SealedProducts() {}

    public static final DataComponentType<SealedData> DATA = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "sealed_product"),
            DataComponentType.<SealedData>builder().persistent(SealedData.CODEC).networkSynchronized(SealedData.STREAM_CODEC).build());

    /** 1.7.0: placed block per model family ("tcgshop:sealed_&lt;family&gt;"). */
    public static final Map<SealedKind.Family, SealedBlock> BLOCKS = new EnumMap<>(SealedKind.Family.class);

    static {
        for (SealedKind.Family f : SealedKind.Family.values()) {
            SoundType sound = f == SealedKind.Family.TIN || f == SealedKind.Family.MINI_TIN ? SoundType.METAL : SoundType.WOOL;
            BLOCKS.put(f, Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "sealed_" + f.id()),
                    new SealedBlock(f, BlockBehaviour.Properties.of().strength(0.6f).sound(sound).noOcclusion())));
        }
    }

    public static final BlockEntityType<SealedBlockEntity> BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "sealed_product"),
            BlockEntityType.Builder.of(SealedBlockEntity::new, BLOCKS.values().toArray(new SealedBlock[0])).build(null));

    public static final Item ITEM = Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "sealed_product"),
            new SealedProductItem(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON).component(DATA, new SealedData(SealedKind.ETB.key, "mew151"))));

    /** Cards in a theme deck ("deck" kind, no packs): commons / uncommons of the set (1.7.0: a real 60-card list is Phase 4). */
    public static final int DECK_CARDS = 20;

    /** Called from TcgBlocks.init(): registers the blocks, block entity, item and vaults (on class load). */
    public static void init() {
        Vaults.init();
    }

    // ------------------------------------------------------------------ stacks

    public static ItemStack of(SealedKind kind, String set) {
        ItemStack st = new ItemStack(ITEM);
        st.set(DATA, new SealedData(kind.key, set));
        return st;
    }

    public static boolean is(ItemStack st) {
        return st != null && st.is(ITEM);
    }

    @Nullable
    public static SealedKind kind(ItemStack st) {
        if (!is(st)) return null;
        SealedData d = st.get(DATA);
        return d == null ? null : SealedKind.byKey(d.kind());
    }

    @Nullable
    public static String set(ItemStack st) {
        if (!is(st)) return null;
        SealedData d = st.get(DATA);
        return d == null || d.set().isEmpty() ? null : d.set();
    }

    /** Kinds whose key is in the set's catalog products (never for Pocket or removed sets, nor sets listing none). */
    public static List<SealedKind> kindsFor(String set) {
        if (set == null || dev.masterball.api.migrate.RemovedItems.isRemovedSet(set)) return List.of();
        CardCatalog.SetInfo info = CardCatalog.set(set);
        // 1.7.0: products() is read directly (hasProduct treats an empty list as "everything": promos would get ETBs)
        if (info == null || info.pocket() || info.products() == null || info.products().isEmpty()) return List.of();
        List<SealedKind> out = new ArrayList<>();
        for (SealedKind k : SealedKind.values()) if (info.products().contains(k.key)) out.add(k);
        return out;
    }

    /** Is this product of this set offered (it really existed and the set's pack items exist)? */
    public static boolean sold(SealedKind kind, String set) {
        return kind != null && kindsFor(set).contains(kind) && BoosterBox.sealedFor(set) != null;
    }

    /**
     * Is a booster box of this set sold? {@link BoosterBox#sold} and the set's catalog products really list
     * "booster_box" (1.7.0: hasProduct() treats an empty products list as "everything", e.g. promo sets).
     */
    public static boolean boxSold(String set) {
        if (!BoosterBox.sold(set)) return false;
        CardCatalog.SetInfo info = CardCatalog.set(set);
        return info != null && info.products() != null && info.products().contains("booster_box");
    }

    /** Model tint for a set (RGB): a hue picked from the hash of the set code, so every set has its own colour. */
    public static int tint(@Nullable String set) {
        if (set == null || set.isEmpty()) return 0xC0C0C0;
        CardCatalog.SetInfo info = CardCatalog.set(set);
        String code = info != null && info.code() != null && !info.code().isEmpty() ? info.code() : set;
        int h = code.hashCode() * 0x9E3779B1;
        float hue = ((h >>> 8) & 0xFFFF) / 65536f;
        float sat = 0.45f + ((h >>> 4) & 0xF) / 15f * 0.35f;
        float val = 0.72f + (h & 0xF) / 15f * 0.23f;
        return net.minecraft.util.Mth.hsvToRgb(hue, sat, val) & 0xFFFFFF;
    }

    // ------------------------------------------------------------------ contents

    /**
     * Pure contents of one product (no player): kind.packs sealed packs of the set in stacks of at most 16, the promo
     * card when kind.promo, the deck's cards for {@link SealedKind#DECK}. Empty packs part if the set has no pack item.
     */
    public static List<ItemStack> contents(SealedKind kind, String set, RandomSource r) {
        List<ItemStack> out = new ArrayList<>();
        Item pack = BoosterBox.sealedFor(set);
        if (pack != null) for (int i = 0; i < kind.packs; i += 16) out.add(new ItemStack(pack, Math.min(16, kind.packs - i)));
        if (kind.promo) {
            ItemStack promo = promoCard(set, r);
            if (!promo.isEmpty()) out.add(promo);
        }
        if (kind == SealedKind.DECK) out.addAll(deckCards(set, r));
        return out;
    }

    /** Number of sealed packs of the set in a contents list. */
    public static int packCount(List<ItemStack> contents, String set) {
        Item pack = BoosterBox.sealedFor(set);
        int n = 0;
        if (pack != null) for (ItemStack st : contents) if (st.is(pack)) n += st.getCount();
        return n;
    }

    /** A random promo card of the set; else a holo-tier card (holo rare, ex, ...); else any rare or better; else any card. */
    public static ItemStack promoCard(String set, RandomSource r) {
        List<Item> cards = CardItems.cards(set);
        if (cards.isEmpty()) return ItemStack.EMPTY;
        List<Item> promo = new ArrayList<>(), holo = new ArrayList<>(), rare = new ArrayList<>();
        for (Item it : cards) {
            dev.masterball.api.card.Rarity ra = dev.masterball.api.card.Rarity.of(BuiltInRegistries.ITEM.getKey(it));
            if (ra == dev.masterball.api.card.Rarity.PROMO) promo.add(it);
            if (ra.tier == 1) holo.add(it);
            if (ra.tier >= 1) rare.add(it);
        }
        List<Item> pool = !promo.isEmpty() ? promo : !holo.isEmpty() ? holo : !rare.isEmpty() ? rare : cards;
        return new ItemStack(pool.get(r.nextInt(pool.size())));
    }

    /** The theme deck's cards: {@link #DECK_CARDS} random commons / uncommons of the set (any card if it has none). */
    private static List<ItemStack> deckCards(String set, RandomSource r) {
        List<Item> cards = CardItems.cards(set);
        if (cards.isEmpty()) return List.of();
        List<Item> common = new ArrayList<>();
        for (Item it : cards)
            if (dev.masterball.api.card.Rarity.of(BuiltInRegistries.ITEM.getKey(it)).family == dev.masterball.api.card.Rarity.Family.COMMON) common.add(it);
        List<Item> pool = common.isEmpty() ? cards : common;
        Map<Item, Integer> counts = new java.util.LinkedHashMap<>();
        for (int i = 0; i < DECK_CARDS; i++) counts.merge(pool.get(r.nextInt(pool.size())), 1, Integer::sum);
        List<ItemStack> out = new ArrayList<>();
        for (Map.Entry<Item, Integer> e : counts.entrySet()) out.add(new ItemStack(e.getKey(), e.getValue()));
        return out;
    }

    // ------------------------------------------------------------------ opening

    /** Server: opens one product for the player: its packs go to the inventory (opened the usual way), promo/extras given. */
    public static void open(ServerPlayer p, ItemStack st) {
        SealedKind kind = kind(st);
        String set = set(st);
        if (kind == null || set == null) return;
        if (!openFor(p, kind, set)) return;
        st.consume(1, p);
    }

    /** Gives the contents of one (kind, set) product to the player (overflow dropped). false = it cannot be opened. */
    static boolean openFor(ServerPlayer p, SealedKind kind, String set) {
        if (kind.packs > 0 && BoosterBox.isDeadSet(set)) {
            p.displayClientMessage(Component.translatable("tcgshop.sealed.cannot_open").withStyle(ChatFormatting.RED), true);
            return false;
        }
        List<ItemStack> got = contents(kind, set, p.getRandom());
        if (got.isEmpty()) {
            p.displayClientMessage(Component.translatable("tcgshop.sealed.cannot_open").withStyle(ChatFormatting.RED), true);
            return false;
        }
        int packs = packCount(got, set);
        ItemStack promo = ItemStack.EMPTY;
        Item pack = BoosterBox.sealedFor(set);
        for (ItemStack g : got) {
            if (kind.promo && promo.isEmpty() && (pack == null || !g.is(pack))) promo = g.copy();
            p.getInventory().placeItemBackInInventory(g);
        }
        Component name = Component.translatable(kind.langKey());
        Component setName = Component.translatableWithFallback("masterball.set." + set, set);
        p.displayClientMessage(Component.translatable("tcgshop.sealed.opened", name, setName, packs).withStyle(ChatFormatting.GOLD), false);
        if (!promo.isEmpty())
            p.displayClientMessage(Component.translatable("tcgshop.sealed.promo", promo.getHoverName()).withStyle(ChatFormatting.LIGHT_PURPLE), false);
        String extra = extraKey(kind);
        if (extra != null) p.displayClientMessage(Component.translatable(extra).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
        dev.tcgshop.coins.TcgCoins.giveSealedCoin(p, kind, set); // 2.2.1: ETBs, collections, UPCs and theme decks hold a collector coin
        p.level().playSound(null, p.blockPosition(), TcgSounds.PACK_OPEN, SoundSource.PLAYERS, 1f, 0.8f);
        p.level().playSound(null, p.blockPosition(), SoundEvents.BUNDLE_DROP_CONTENTS, SoundSource.PLAYERS, 0.8f, 1f);
        // the box-opening animation for the bigger products (it shows the packs flying out)
        if (packs >= 6 && Net.INSTANCE.canSend(p, dev.tcgshop.network.BoxOpenPayload.ID))
            Net.INSTANCE.send(p, new dev.tcgshop.network.BoxOpenPayload(set, packs));
        return true;
    }

    /** Cosmetic extras line (sleeves, dice, playmat, ...) of a kind, or null. 1.7.0: chat only for now. */
    @Nullable
    static String extraKey(SealedKind kind) {
        return switch (kind) {
            case ETB, PC_ETB -> "tcgshop.sealed.extra.etb";
            case UPC -> "tcgshop.sealed.extra.upc";
            case PREMIUM_COLLECTION, SPC, COLLECTION -> "tcgshop.sealed.extra.collection";
            case BUILD_BATTLE -> "tcgshop.sealed.extra.build_battle";
            case DECK -> "tcgshop.sealed.extra.deck";
            case MINI_TIN -> "tcgshop.sealed.extra.mini_tin";
            default -> null;
        };
    }

    // ------------------------------------------------------------------ creative tab

    /** Sets shown in the creative tab with every product they have. */
    private static final String[] SHOWCASE = {"mew151", "prismaticevolutions", "drivals"};

    /**
     * Creative tab entries: every set's booster box that is sold, then each sold product of a few showcase sets,
     * then one product of every remaining kind (the first set that sells it), then the two vaults.
     */
    public static List<ItemStack> creativeStacks() {
        List<ItemStack> out = new ArrayList<>();
        for (CardCatalog.SetInfo s : CardCatalog.setsInDisplayOrder()) if (boxSold(s.id())) out.add(BoosterBox.of(s.id()));
        Set<SealedKind> shown = new LinkedHashSet<>();
        Set<String> keys = new LinkedHashSet<>();
        for (String set : SHOWCASE) {
            for (SealedKind k : kindsFor(set)) {
                if (!sold(k, set) || !keys.add(k.key + "|" + set)) continue;
                out.add(of(k, set));
                shown.add(k);
            }
        }
        for (SealedKind k : SealedKind.values()) {
            if (shown.contains(k)) continue;
            for (CardCatalog.SetInfo s : CardCatalog.setsInDisplayOrder()) {
                if (sold(k, s.id()) && keys.add(k.key + "|" + s.id())) {
                    out.add(of(k, s.id()));
                    break;
                }
            }
        }
        out.add(new ItemStack(Vaults.COLLECTORS_VAULT));
        out.add(new ItemStack(Vaults.PACK_VAULT));
        return Collections.unmodifiableList(out);
    }
}
