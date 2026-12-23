package dev.tcgshop.world.npcshop;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.entity.CardPools;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.BoosterBox;
import dev.tcgshop.shop.DisplayKind;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.sealed.SealedKind;
import dev.tcgshop.shop.sealed.SealedProducts;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0: what a village card shop stocks. Everything is rolled from the shop's seed and its restock count, so a shop
 * restocks to a new but reproducible assortment:
 * <ul>
 *   <li>shopkeeper catalog ({@link #rollOffers}): sealed products of 2-4 sets matching the shop's focus (Phase 3 products),
 *       1-2 booster boxes, a Pokemon Center ETB (only sold here), the Local Exclusive Pack and a few shop-stamped promos;</li>
 *   <li>fixtures ({@link #rollDisplay}): counters with singles worth counterMin..counterMax, the showcase's chase card
 *       (chaseMin..chaseMax) plus a shop promo, box shelves / pallets with booster boxes, and so on.</li>
 * </ul>
 * Prices are market value x a factor in [priceMin, priceMax]; Wanted players pay Wanted.priceFactor on top, at purchase.
 * The card lists are built once (the item registry is frozen); prices are read live.
 */
public final class NpcShopStock {
    private NpcShopStock() {}

    public static final long DAY = 24_000L;

    /** Game time of the next restock: the start of the day `days` days after the one `gameTime` falls in. */
    public static long nextRestock(long gameTime, int days) {
        return (Math.floorDiv(gameTime, DAY) + Math.max(1, days)) * DAY;
    }

    /** Price factor in permille, rolled in the config window. */
    public static int rollFactor(RandomSource r) {
        NpcShopConfig c = NpcShopConfig.INSTANCE;
        double f = c.priceMin + r.nextDouble() * (c.priceMax - c.priceMin);
        return (int) Math.round(f * 1000);
    }

    /** Shop price of one unit worth `value` at that factor. */
    public static long price(long value, int factorPermille) {
        return Math.max(1, Math.round(value * (factorPermille / 1000.0)));
    }

    /** Seeded random for a shop's restock number n. */
    public static RandomSource random(NpcShopState.Shop s, int restock) {
        return RandomSource.create(s.seed * 31L + restock * 0x9E3779B97F4A7C15L + s.id.hashCode());
    }

    // ------------------------------------------------------------------ cards

    private static volatile List<List<Item>> tiers;

    /** Cards by Rarity.tier (0..3), built once from CardPools. */
    private static List<List<Item>> tiers() {
        List<List<Item>> t = tiers;
        if (t == null) {
            List<List<Item>> b = new ArrayList<>();
            for (int i = 0; i < 4; i++) b.add(new ArrayList<>());
            for (Item it : CardPools.cards()) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(it);
                int tier = Math.max(0, Math.min(3, Rarity.of(id).tier));
                b.get(tier).add(it);
            }
            for (int i = 0; i < 4; i++) b.set(i, List.copyOf(b.get(i)));
            t = List.copyOf(b);
            tiers = t;
        }
        return t;
    }

    /** A random card whose rarity tier is in [minTier, maxTier] (uniform over those cards), or null if none exists. */
    @Nullable
    public static Item randomCard(RandomSource r, int minTier, int maxTier) {
        List<List<Item>> t = tiers();
        int lo = Math.max(0, minTier), hi = Math.min(3, Math.max(lo, maxTier));
        int n = 0;
        for (int i = lo; i <= hi; i++) n += t.get(i).size();
        if (n == 0) return lo > 0 ? randomCard(r, lo - 1, hi) : null; // no card of those tiers: one tier lower
        int k = r.nextInt(n);
        for (int i = lo; i <= hi; i++) {
            List<Item> l = t.get(i);
            if (k < l.size()) return l.get(k);
            k -= l.size();
        }
        return null;
    }

    /** Market value of one plain copy of a card. */
    public static long cardValue(Item card) {
        return PriceService.priceCd(new ItemStack(card));
    }

    /**
     * A card whose market value is in [min, max] (up to 400 random tries, higher tiers for dearer windows); when none
     * hits, the closest one seen. Null only when there are no cards at all.
     */
    @Nullable
    public static Item cardInWindow(RandomSource r, long min, long max) {
        int minTier = min >= 5_000 ? 2 : min >= 1_000 ? 1 : 0;
        Item best = null;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < 400; i++) {
            Item it = randomCard(r, i % 4 == 3 ? 0 : minTier, 3);
            if (it == null) return null;
            long v = cardValue(it);
            if (v >= min && v <= max) return it;
            double d = v < min ? Math.log((double) min / Math.max(1, v)) : Math.log((double) v / max);
            if (d < bestDist) { bestDist = d; best = it; }
        }
        return best;
    }

    // ------------------------------------------------------------------ sets by focus

    private record SetRec(String id, String series) {}

    private static volatile List<SetRec> sealedSets, boxSets, pcEtbSets;

    private static void buildSets() {
        List<SetRec> sealed = new ArrayList<>(), box = new ArrayList<>(), pc = new ArrayList<>();
        for (CardCatalog.SetInfo info : CardCatalog.sets()) {
            String id = info.id();
            if (info.pocket() || BoosterBox.isDeadSet(id)) continue;
            SetRec rec = new SetRec(id, info.series() == null ? "" : info.series());
            boolean any = false;
            for (SealedKind k : SealedProducts.kindsFor(id)) {
                if (!SealedProducts.sold(k, id)) continue;
                if (k == SealedKind.PC_ETB) pc.add(rec);
                else any = true;
            }
            if (any) sealed.add(rec);
            if (SealedProducts.boxSold(id)) box.add(rec);
        }
        sealedSets = List.copyOf(sealed);
        boxSets = List.copyOf(box);
        pcEtbSets = List.copyOf(pc);
    }

    private static List<SetRec> sets(int which) {
        if (sealedSets == null) buildSets();
        return which == 0 ? sealedSets : which == 1 ? boxSets : pcEtbSets;
    }

    private static final Set<String> VINTAGE = Set.of("wotc", "ecard", "ex", "dp", "pt", "hgss"),
            MODERN = Set.of("sv", "me", "swsh"), MIDDLE = Set.of("bw", "xy", "sm", "col");

    /** Does a set's series suit the shop's focus? */
    static boolean suits(String focus, String series) {
        return switch (focus) {
            case "vintage" -> VINTAGE.contains(series);
            case "modern", "kids", "pocket" -> MODERN.contains(series);
            case "graded" -> !MODERN.contains(series);
            case "warehouse" -> MODERN.contains(series) || MIDDLE.contains(series);
            default -> true;
        };
    }

    /** n distinct random sets of the list (focus first, any set when the focus has too few). */
    static List<String> pickSets(RandomSource r, int which, String focus, int n) {
        List<SetRec> all = sets(which);
        List<String> pool = new ArrayList<>(), rest = new ArrayList<>();
        for (SetRec s : all) (suits(focus, s.series()) ? pool : rest).add(s.id());
        List<String> out = new ArrayList<>();
        while (out.size() < n && (!pool.isEmpty() || !rest.isEmpty())) {
            List<String> from = !pool.isEmpty() ? pool : rest;
            out.add(from.remove(r.nextInt(from.size())));
        }
        return out;
    }

    /** Kinds the focus prefers (kids/pocket: the small ones; warehouse: the big ones); empty = any. */
    private static boolean kindSuits(String focus, SealedKind k) {
        return switch (focus) {
            case "kids", "pocket" -> k.family == SealedKind.Family.MINI_TIN || k.family == SealedKind.Family.BLISTER || k.family == SealedKind.Family.TIN
                    || k == SealedKind.BOOSTER_BUNDLE || k.family == SealedKind.Family.DECK_BOX;
            case "warehouse" -> k == SealedKind.HALF_BOX || k == SealedKind.BOOSTER_BUNDLE || k.family == SealedKind.Family.ETB || k.family == SealedKind.Family.UPC;
            default -> true;
        };
    }

    // ------------------------------------------------------------------ shopkeeper catalog

    /** The keeper's offers for a restock. */
    public static List<NpcShopState.Offer> rollOffers(NpcShopState.Shop s, RandomSource r) {
        NpcShopConfig c = NpcShopConfig.INSTANCE;
        List<NpcShopState.Offer> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String set : pickSets(r, 0, s.focus, 2 + r.nextInt(3))) {
            List<SealedKind> kinds = new ArrayList<>();
            for (SealedKind k : SealedProducts.kindsFor(set)) if (k != SealedKind.PC_ETB && SealedProducts.sold(k, set) && kindSuits(s.focus, k)) kinds.add(k);
            if (kinds.isEmpty()) for (SealedKind k : SealedProducts.kindsFor(set)) if (k != SealedKind.PC_ETB && SealedProducts.sold(k, set)) kinds.add(k);
            int n = Math.min(kinds.size(), 2 + r.nextInt(2));
            for (int i = 0; i < n; i++) {
                SealedKind k = kinds.remove(r.nextInt(kinds.size()));
                String spec = "sealed:" + k.key + ":" + set;
                if (seen.add(spec)) out.add(new NpcShopState.Offer(spec, rollFactor(r), stockCount(r)));
            }
        }
        List<String> pc = pickSets(r, 2, s.focus, 1); // 1.9.0: the Pokemon Center ETB is only sold in village shops
        if (!pc.isEmpty()) out.add(new NpcShopState.Offer("sealed:" + SealedKind.PC_ETB.key + ":" + pc.get(0), rollFactor(r), Math.max(1, stockCount(r) / 2)));
        for (String set : pickSets(r, 1, s.focus, 1 + r.nextInt(2)))
            out.add(new NpcShopState.Offer("box:" + set, rollFactor(r), 1 + r.nextInt(2)));
        out.add(new NpcShopState.Offer("lep", 1000, -1));
        Item promo = randomCard(r, 1, 3);
        if (promo != null && c.promoStock > 0)
            out.add(new NpcShopState.Offer("promo:" + BuiltInRegistries.ITEM.getKey(promo), rollFactor(r), c.promoStock));
        return out;
    }

    private static int stockCount(RandomSource r) {
        NpcShopConfig c = NpcShopConfig.INSTANCE;
        return c.sealedStockMin + r.nextInt(c.sealedStockMax - c.sealedStockMin + 1);
    }

    /** The stack an offer sells (one unit), or EMPTY when it no longer resolves (set removed, item missing). */
    public static ItemStack stackOf(NpcShopState.Shop s, NpcShopState.Offer o) {
        String[] p = o.spec.split(":", 3);
        switch (p[0]) {
            case "sealed" -> {
                if (p.length < 3) return ItemStack.EMPTY;
                SealedKind k = SealedKind.byKey(p[1]);
                return k != null && SealedProducts.sold(k, p[2]) ? SealedProducts.of(k, p[2]) : ItemStack.EMPTY;
            }
            case "box" -> {
                return p.length >= 2 && BoosterBox.sold(p[1]) ? BoosterBox.of(p[1]) : ItemStack.EMPTY;
            }
            case "lep" -> {
                return ShopExclusives.localPack(s.designId, s.nameKey);
            }
            case "promo" -> {
                if (p.length < 2) return ItemStack.EMPTY;
                ResourceLocation id = ResourceLocation.tryParse(o.spec.substring("promo:".length()));
                if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return ItemStack.EMPTY;
                return ShopExclusives.promo(BuiltInRegistries.ITEM.get(id), s.designId, s.nameKey);
            }
            default -> {
                return ItemStack.EMPTY;
            }
        }
    }

    /** Price of one unit of an offer (before the Wanted factor). */
    public static long offerPrice(NpcShopState.Offer o, ItemStack st) {
        // 2.3.0 (story): the Fair Market (after the Title Match) relaxes village card shop prices too
        if (o.spec.equals("lep")) return dev.tcgshop.story.FairMarket.buyPrice(NpcShopConfig.INSTANCE.localPackPrice);
        return dev.tcgshop.story.FairMarket.buyPrice(price(marketValue(st), o.factorPermille));
    }

    /** Market value of one unit of a product (cards: PriceService; the rest: the shop catalog price at factor 1). */
    public static long marketValue(ItemStack st) {
        if (CardInfo.isCard(st)) return Math.max(1, PriceService.priceCd(st));
        return Math.max(1, ShopServer.priceOf(st.copyWithCount(1), 1.0));
    }

    // ------------------------------------------------------------------ fixtures

    /** One stocked slot: the stack (count = copies) and the unit price. */
    public record Slot(ItemStack stack, long price) {}

    /** Stock of one fixture: exactly `slots` entries for SHOWCASE/COUNTER-like kinds, at most `slots` otherwise (EMPTY stack = leave the slot empty). */
    public static List<Slot> rollDisplay(NpcShopState.Shop s, DisplayKind kind, int slots, RandomSource r) {
        NpcShopConfig c = NpcShopConfig.INSTANCE;
        List<Slot> out = new ArrayList<>();
        switch (kind) {
            case COUNTER, CARD_WALL, CARD_STAND, LEDGE -> {
                int n = kind == DisplayKind.COUNTER ? slots : Math.max(1, slots - r.nextInt(Math.max(1, slots / 3) + 1));
                for (int i = 0; i < slots; i++) out.add(i < n ? single(r, c.counterMin, c.counterMax) : empty());
            }
            case DISPLAY_CASE -> {
                for (int i = 0; i < slots; i++) out.add(single(r, Math.max(c.counterMin, Math.min(500, c.counterMax)), c.counterMax));
            }
            case SHOWCASE -> {
                out.add(single(r, c.chaseMin, c.chaseMax)); // the chase card, top shelf
                if (slots > 1) {
                    Item promo = randomCard(r, 1, 3);
                    out.add(promo == null ? empty() : priced(ShopExclusives.promo(promo, s.designId, s.nameKey), r));
                }
                for (int i = 2; i < slots; i++) out.add(single(r, Math.max(c.counterMin, Math.min(1_000, c.counterMax)), c.counterMax));
            }
            case PEDESTAL -> out.add(r.nextBoolean() ? single(r, Math.min(2_000, c.chaseMin), c.chaseMin * 4) : sealedSlot(s, r, true));
            case BOX_SHELF, BOX_PALLET -> {
                List<String> sets = pickSets(r, 1, s.focus, 2 + r.nextInt(3));
                int n = sets.isEmpty() ? 0 : Math.max(2, Math.min(slots, 2 + r.nextInt(Math.max(1, slots - 1))));
                for (int i = 0; i < slots; i++) {
                    if (i >= n) { out.add(empty()); continue; }
                    ItemStack box = BoosterBox.of(sets.get(i % sets.size()));
                    out.add(new Slot(box.copyWithCount(Math.min(box.getMaxStackSize(), 1 + r.nextInt(4))), price(marketValue(box), rollFactor(r))));
                }
            }
            case PACK_SHELF -> {
                List<String> sets = pickSets(r, 0, s.focus, 3 + r.nextInt(3));
                for (int i = 0; i < slots; i++) {
                    Item pack = sets.isEmpty() ? null : BoosterBox.sealedFor(sets.get(i % sets.size()));
                    if (pack == null) { out.add(empty()); continue; }
                    ItemStack st = new ItemStack(pack);
                    out.add(new Slot(st.copyWithCount(Math.min(st.getMaxStackSize(), 4 + r.nextInt(9))), price(marketValue(st), rollFactor(r))));
                }
            }
            default -> { // GONDOLA and any other fixture: sealed products
                for (int i = 0; i < slots; i++) out.add(sealedSlot(s, r, false));
            }
        }
        return out;
    }

    /** 2.1.1: every village shop shows at least this many loose cards (the stealable / affordable singles). */
    public static final int MIN_SINGLES = 2;

    /** 2.1.1: fixtures that take a loose card first, best first (any other fixture only when none of these has room). */
    private static final DisplayKind[] SINGLES_ORDER = {DisplayKind.COUNTER, DisplayKind.SHOWCASE, DisplayKind.DISPLAY_CASE,
            DisplayKind.CARD_STAND, DisplayKind.CARD_WALL, DisplayKind.LEDGE, DisplayKind.PEDESTAL};

    /**
     * 2.1.1: the whole shop's rolled fixture stock (kinds.get(i) -> stock.get(i), each list as long as that fixture's
     * slots) gets loose cards until it shows at least `min`: counter singles (counterMin..counterMax) on empty slots of
     * the card fixtures first, then replacing a sealed product on them, then any fixture. Mutates `stock`; returns how
     * many cards it added (0 when the shop already had enough, or there are no cards at all).
     */
    public static int ensureSingles(List<DisplayKind> kinds, List<List<Slot>> stock, RandomSource r, int min) {
        int have = 0;
        for (List<Slot> l : stock) for (Slot sl : l) if (sl != null && CardInfo.isCard(sl.stack())) have++;
        int added = 0;
        NpcShopConfig c = NpcShopConfig.INSTANCE;
        List<Integer> cardFixtures = new ArrayList<>(), all = new ArrayList<>();
        for (DisplayKind k : SINGLES_ORDER) for (int i = 0; i < kinds.size(); i++) if (kinds.get(i) == k) cardFixtures.add(i);
        for (int i = 0; i < Math.min(kinds.size(), stock.size()); i++) all.add(i);
        // pass 0: empty slots of card fixtures; 1: sealed slots of card fixtures; 2: empty slots anywhere; 3: any non-card slot
        for (int pass = 0; pass < 4 && have < min; pass++) {
            for (int fi : pass < 2 ? cardFixtures : all) {
                if (have >= min) break;
                if (fi >= stock.size()) continue;
                List<Slot> l = stock.get(fi);
                for (int i = 0; i < l.size() && have < min; i++) {
                    Slot sl = l.get(i);
                    boolean empty = sl == null || sl.stack().isEmpty();
                    if (empty ? pass == 1 || pass == 3 : pass == 0 || pass == 2 || CardInfo.isCard(sl.stack())) continue;
                    Slot single = single(r, c.counterMin, c.counterMax);
                    if (single.stack().isEmpty()) return added; // no cards at all
                    l.set(i, single);
                    have++;
                    added++;
                }
            }
        }
        return added;
    }

    private static Slot empty() {
        return new Slot(ItemStack.EMPTY, 0);
    }

    private static Slot single(RandomSource r, long min, long max) {
        Item it = cardInWindow(r, min, max);
        if (it == null) return empty();
        return priced(new ItemStack(it), r);
    }

    private static Slot priced(ItemStack st, RandomSource r) {
        return new Slot(st, price(marketValue(st), rollFactor(r)));
    }

    /** A sealed product of a focus set (premium = the big ones when the set has them). */
    private static Slot sealedSlot(NpcShopState.Shop s, RandomSource r, boolean premium) {
        List<String> sets = pickSets(r, 0, s.focus, 1);
        if (sets.isEmpty()) return empty();
        String set = sets.get(0);
        List<SealedKind> kinds = new ArrayList<>();
        for (SealedKind k : SealedProducts.kindsFor(set)) {
            if (k == SealedKind.PC_ETB || !SealedProducts.sold(k, set)) continue;
            if (premium && k.family != SealedKind.Family.UPC && k != SealedKind.SPC && k.family != SealedKind.Family.ETB) continue;
            if (!premium && !kindSuits(s.focus, k)) continue;
            kinds.add(k);
        }
        if (kinds.isEmpty()) for (SealedKind k : SealedProducts.kindsFor(set)) if (k != SealedKind.PC_ETB && SealedProducts.sold(k, set)) kinds.add(k);
        if (kinds.isEmpty()) return empty();
        ItemStack st = SealedProducts.of(kinds.get(r.nextInt(kinds.size())), set);
        return new Slot(st.copyWithCount(Math.min(st.getMaxStackSize(), 1 + r.nextInt(3))), price(marketValue(st), rollFactor(r)));
    }
}
