package dev.tcgshop.pricing;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import dev.tcgshop.TcgShopConfig;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemStack;
import java.io.Reader;
import java.text.NumberFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Prices of cards and sealed products in CobbleDollars.
 *
 * <h2>Base price (USD)</h2>
 * <ol>
 *   <li>Real TCGplayer market price of that card (data/&lt;ns&gt;/tcgshop_prices/*.json, field cards_usd),
 *       generated with tools/fetch_prices.py from tcgcsv.com. Covers 99% of cobbletcg 1.6.0 cards.</li>
 *   <li>If missing: real median of its set and rarity (rarity_median_usd) × stable per-card variation.</li>
 *   <li>If that is missing too: global rarity median ("*") or the value of {@link Rarity#baseUsd}.</li>
 * </ol>
 *
 * <h2>Current price (CobbleDollars)</h2>
 * base × {@link MarketModel the day's market trend} × {@link TcgShopConfig#cobbleDollarsPerUsd}.
 *
 * Datapacks can override any price: files are merged in load order.
 * The server sends the table to the client on join (PriceSyncPayload) and the market day when it changes (MarketDayPayload).
 */
public final class PriceService {
    public static final String DATA_FOLDER = "tcgshop_prices";

    /** card id -> USD */
    private static Map<String, Double> cardUsd = new HashMap<>();
    /** "set|type" -> USD   (type = pack, box, etb) */
    private static Map<String, Double> sealedUsd = new HashMap<>();
    /** "set|rarity" -> USD  (set "*" = global) */
    private static Map<String, Double> rarityMedianUsd = new HashMap<>();
    /** "id|grade" -> USD of the graded card (grades "7", "8", "9", "9.5", "10"; PriceCharting via tools/import_pricecharting.py) */
    private static Map<String, Double> gradedUsd = new HashMap<>();

    private static double cdPerUsd = 250.0;
    private static long marketSeed = 0;
    private static double marketVolatility = 1.0;
    private static long marketDay = 0;

    private PriceService() {}

    // ------------------------------------------------------------------ cards

    public static long priceCd(ItemStack stack) {
        if (!CardInfo.isCard(stack)) return 0;
        ResourceLocation id = CardInfo.id(stack);
        Rarity r = Rarity.of(id); // = Rarity.of(stack) for a card
        double usd = stackBaseUsd(stack, id, r);
        int g = dev.tcgshop.grading.Grading.grade(stack);
        if (g > 0) usd *= GradeModel.mult(gradeM10(id, r), g);
        else if (dev.tcgshop.grading.Grading.isDamaged(stack)) usd *= dev.tcgshop.grading.Grading.DAMAGED_VALUE; // 1.2: cracked slab
        // 1.3 (C3b): error card (misprint) and premium slab finish, multipliers stored on the stack
        // 1.3 (C4b): a counterfeit (lategame.staff.Counterfeits) is worth 1
        return dev.tcgshop.lategame.staff.Counterfeits.adjustValue(stack,
                dev.tcgshop.lategame.cards.CardExtras.adjustValue(stack, toCd(usd * marketMultiplier(id, r, marketDay))));
    }

    /**
     * Reference price (USD, without trend or Grade) of that specific copy: that of its print variant
     * (reverse holo, Poké Ball, 1st edition...) or that of the standard print.
     */
    public static double stackBaseUsd(ItemStack stack) {
        ResourceLocation id = CardInfo.id(stack);
        return stackBaseUsd(stack, id, Rarity.of(stack));
    }

    private static double stackBaseUsd(ItemStack stack, ResourceLocation id, Rarity rarity) {
        double base = baseUsd(id, rarity);
        return base * dev.masterball.api.card.PrintVariant.of(stack).ratio(id, base);
    }

    // ------------------------------------------------------------------ graded

    private static final double[] GRADE_PTS = {7, 8, 9, 9.5, 10};
    private static final String[] GRADE_KEYS = {"7", "8", "9", "9.5", "10"};
    /** USD value (without market trend) of the card at Grade g (tenths, 100 = 10): ungraded price · Mg. */
    public static double gradedUsd(ResourceLocation id, Rarity rarity, int g) {
        return baseUsd(id, rarity) * GradeModel.mult(gradeM10(id, rarity), g);
    }

    /** Maximum multiplier (Grade 10) of this card according to GradeModel. */
    public static double gradeM10(ResourceLocation id, Rarity rarity) {
        Double pack = sealedUsd.get(info(id).set + "|pack");
        return GradeModel.m10(id, rarity, pack != null ? pack : Sealed.PACK.defaultUsd);
    }

    /** Effective multiplier of that grade for that card (for on-screen display). */
    public static double gradedMultiplier(ResourceLocation id, Rarity rarity, int g) {
        double raw = baseUsd(id, rarity);
        return raw <= 0 ? 1 : gradedUsd(id, rarity, g) / raw;
    }

    /** 1.1: today's price of a Grade 10 copy of this card (standard print, with the market trend), for the Prices app. */
    public static long grade10Cd(ResourceLocation id, Rarity rarity) {
        return toCd(gradedUsd(id, rarity, 100) * marketMultiplier(id, rarity, marketDay));
    }

    public static boolean hasRealGraded(ResourceLocation id) {
        return gradedUsd.containsKey(id + "|10") || gradedUsd.containsKey(id + "|9");
    }

    public static long priceCd(ResourceLocation id, Rarity rarity) {
        return priceCdOnDay(id, rarity, marketDay);
    }

    /** Price on a specific market day (for history and charts). */
    public static long priceCdOnDay(ResourceLocation id, Rarity rarity, long day) {
        double usd = baseUsd(id, rarity) * marketMultiplier(id, rarity, day);
        return toCd(usd);
    }

    public static double marketMultiplier(ResourceLocation id, Rarity rarity, long day) {
        IdInfo i = info(id);
        return MarketModel.multiplier(marketSeed, i.set, i.str, rarity.tier, day, marketVolatility);
    }

    /** Reference price without the market trend, in USD (memoized per id and revision, see {@link #info}). */
    public static double baseUsd(ResourceLocation id, Rarity rarity) {
        IdInfo i = info(id);
        BaseMemo m = i.base;
        if (m != null && m.rarity == rarity) return m.usd;
        double usd = baseUsdUncached(i.str, i.set, rarity);
        i.base = new BaseMemo(rarity, usd);
        return usd;
    }

    /** The pre-1.4.0 baseUsd (no memo), for the selftest. */
    static double baseUsdUncached(ResourceLocation id, Rarity rarity) {
        return baseUsdUncached(id.toString(), CardInfo.setId(id), rarity);
    }

    private static double baseUsdUncached(String idStr, String setId, Rarity rarity) {
        Double real = cardUsd.get(idStr);
        if (real != null) return real;
        Double median = rarityMedianUsd.get(setId + "|" + rarity.key);
        if (median == null) median = rarityMedianUsd.get("*|" + rarity.key);
        if (median == null) median = rarity.baseUsd;
        return median * variance(idStr);
    }

    public static boolean hasRealPrice(ResourceLocation id) {
        return cardUsd.containsKey(info(id).str);
    }

    // ------------------------------------------------------------------ 1.4.0 (O, B6): per-id memo

    /** baseUsd of an id for the rarity it was asked with (callers always pass Rarity.of(id); the check keeps any other rarity exact). */
    private record BaseMemo(Rarity rarity, double usd) {}

    /** Per-id invariants: the id string, its set and its base USD. Immutable apart from the published (volatile) base memo. */
    private static final class IdInfo {
        final String str, set;
        volatile BaseMemo base;
        IdInfo(ResourceLocation id) { str = id.toString(); set = CardInfo.setId(id); }
    }

    /** One memo table per price revision: a new revision (market day, table sync, config or data reload) starts an empty one. */
    private record IdMemo(int rev, java.util.concurrent.ConcurrentHashMap<ResourceLocation, IdInfo> map) {}

    private static volatile IdMemo idMemo = new IdMemo(Integer.MIN_VALUE, new java.util.concurrent.ConcurrentHashMap<>());

    /**
     * Memoized id string / set id / base USD of a card id. Thread-safe (the integrated server and the client share this
     * class). The revision is read before the memo: tables are written before revision++, so a memo tagged with the new
     * revision only ever holds values computed from the new tables.
     */
    private static IdInfo info(ResourceLocation id) {
        int rev = revision;
        IdMemo m = idMemo;
        if (m.rev != rev) {
            m = new IdMemo(rev, new java.util.concurrent.ConcurrentHashMap<>());
            idMemo = m;
        }
        IdInfo i = m.map.get(id);
        if (i == null) {
            i = new IdInfo(id);
            IdInfo prev = m.map.putIfAbsent(id, i);
            if (prev != null) i = prev;
        }
        return i;
    }

    // ------------------------------------------------------------------ sealed

    public enum Sealed {
        PACK("pack", 4.5), BOX("box", 160.0), ETB("etb", 55.0);
        public final String key;
        public final double defaultUsd;
        Sealed(String key, double defaultUsd) { this.key = key; this.defaultUsd = defaultUsd; }
    }

    /** Market price of a sealed product of the set (cobbletcg set id, e.g. "mew151"). */
    public static long sealedCd(String setId, Sealed kind) {
        if (kind == Sealed.BOX) {
            long fixed = fixedBoxCd(setId);
            if (fixed > 0) return fixed; // 1.3.5 (F6): exact price, no daily trend
        }
        if (kind == Sealed.PACK) {
            long fp = fixedPackCd(setId);
            if (fp > 0) return fp; // 1.3.5: box / 36 exactly, no daily trend
        }
        String priced = kind == Sealed.PACK ? packPriceSet(setId) : setId; // a linked pack also follows its reference set's trend
        double mult = MarketModel.multiplier(marketSeed, priced, priced + "#" + kind.key, 0, marketDay, marketVolatility);
        return toCd(sealedUsd(setId, kind) * mult);
    }

    /** 1.3.5 (F6): fixed box price of the set in CobbleDollars (EconomyConfig.sealedBoxPrices), or 0 = priced from the data. */
    public static long fixedBoxCd(String setId) {
        Map<String, Long> m = dev.tcgshop.EconomyConfig.INSTANCE.sealedBoxPrices;
        Long v = m == null || setId == null ? null : m.get(setId);
        return v == null ? 0 : Math.max(0, v);
    }

    /** 1.3.5 (owner): single pack price of a set with a fixed box price = box / 36 (EconomyConfig.sealedPackFromBox), or 0. */
    public static long fixedPackCd(String setId) {
        if (!dev.tcgshop.EconomyConfig.INSTANCE.sealedPackFromBox) return 0;
        long box = fixedBoxCd(setId);
        return box <= 0 ? 0 : Math.max(1, box / 36); // rounded down: 36 packs never cost more than the box
    }

    /** 1.3.5 (F6): the set whose single pack price this set's packs use (EconomyConfig.sealedPackPriceAs, one hop). */
    public static String packPriceSet(String setId) {
        Map<String, String> m = dev.tcgshop.EconomyConfig.INSTANCE.sealedPackPriceAs;
        String to = m == null || setId == null ? null : m.get(setId);
        return to == null || to.isBlank() ? setId : to;
    }

    /** 1.3.5 (F6): the economy config (fixed box prices, pack links) was loaded or synced: prices may have changed. */
    public static void sealedConfigChanged() {
        revision++;
    }

    /** A sealed pack's average contents can't be worth much more than the pack: minimum price = 85 % of that value. */
    public static final double PACK_EV_FLOOR = 0.85;
    /** No real pack price (sets not sold sealed or with no sales): average contents value + 10 %. */
    public static final double PACK_EV_MARKUP = 1.10;
    private static final Map<String, Double> PACK_EV = new java.util.concurrent.ConcurrentHashMap<>();

    /** Average value (USD, without trend) of what a sealed pack of the set contains (MasterBall Traders API). */
    public static double packExpectedUsd(String setId) {
        return PACK_EV.computeIfAbsent(setId, s -> dev.masterball.api.pack.PackContents.expectedValue(s,
                id -> baseUsd(id, Rarity.of(id))));
    }

    /** Reference price (USD, without trend) of a sealed product of the set. */
    public static double sealedUsd(String setId, Sealed kind) {
        if (kind == Sealed.PACK && fixedPackCd(setId) > 0) return fixedPackCd(setId) / Math.max(1e-9, cdPerUsd); // box / 36
        if (kind == Sealed.PACK) setId = packPriceSet(setId); // 1.3.5 (F6): e.g. Skyridge / Base Set packs = Aquapolis packs
        return sealedUsdOwn(setId, kind);
    }

    /**
     * 1.3.5 (F6): like {@link #sealedUsd} but a pack uses the set's OWN price, ignoring sealedPackPriceAs
     * (PackLock ranks the most expensive sets on this, so linking a pack's price doesn't change which sets are locked).
     */
    public static double sealedUsdOwn(String setId, Sealed kind) {
        if (kind == Sealed.BOX) {
            long fixed = fixedBoxCd(setId);
            if (fixed > 0) return fixed / Math.max(1e-9, cdPerUsd); // 1.3.5 (F6): the fixed CobbleDollar price, in USD
        }
        if (kind == Sealed.PACK && fixedPackCd(setId) > 0) return fixedPackCd(setId) / Math.max(1e-9, cdPerUsd); // box / 36
        Double usd = sealedUsd.get(setId + "|" + kind.key);
        if (kind == Sealed.PACK) {
            if (usd == null) {
                Double box = sealedUsd.get(setId + "|box");
                if (box != null) usd = box / 36.0;
            }
            double ev = packExpectedUsd(setId);
            if (usd == null) usd = ev > 0 ? ev * PACK_EV_MARKUP : kind.defaultUsd;
            else if (ev > 0) usd = Math.max(usd, ev * PACK_EV_FLOOR);
            return usd;
        }
        double pack = sealedUsd(setId, Sealed.PACK); // box ~36 packs, ETB ~10: never below its packs
        double min = pack * (kind == Sealed.BOX ? 36 : 10) * 0.9;
        return usd == null ? pack * (kind == Sealed.BOX ? 36 : 10) : Math.max(usd, min);
    }

    // ------------------------------------------------------------------ util

    private static long toCd(double usd) {
        return Math.max(1L, Math.round(usd * cdPerUsd));
    }

    /** Stable per-card variation (0.41x .. 2.46x, approx. log-normal) for the estimates. */
    private static double variance(String idStr) {
        long h = idStr.hashCode() * 0x9E3779B97F4A7C15L;
        double a = ((h >>> 1) & 0xFFFF) / 65535.0;
        double b = ((h >>> 17) & 0xFFFF) / 65535.0;
        double c = ((h >>> 33) & 0xFFFF) / 65535.0;
        return Math.exp(((a + b + c) / 3.0 - 0.5) * 1.8);
    }

    public static String format(long cd) {
        return groupDots(cd) + TcgShopConfig.INSTANCE.currencySuffix;
    }

    /**
     * 1.4.0 (O, B6): the integer with '.' every 3 digits ("-1.234.567"), exactly what
     * NumberFormat.getIntegerInstance(Locale.ROOT).format(v).replace(',', '.') gave, without building a DecimalFormat per
     * call. Works on the string form, so Long.MIN_VALUE is right too.
     */
    public static String groupDots(long v) {
        String s = Long.toString(v);
        int start = v < 0 ? 1 : 0, digits = s.length() - start;
        if (digits <= 3) return s;
        StringBuilder b = new StringBuilder(s.length() + (digits - 1) / 3);
        b.append(s, 0, start);
        int first = digits % 3 == 0 ? 3 : digits % 3;
        b.append(s, start, start + first);
        for (int k = start + first; k < s.length(); k += 3) b.append('.').append(s, k, k + 3);
        return b.toString();
    }

    /** The pre-1.4.0 formatter, for the selftest. */
    static String groupDotsOld(long v) {
        return NumberFormat.getIntegerInstance(Locale.ROOT).format(v).replace(',', '.');
    }

    // ------------------------------------------------------------------ synchronization

    public static Map<String, Double> cardUsdView() { return cardUsd; }
    public static Map<String, Double> sealedUsdView() { return sealedUsd; }
    public static Map<String, Double> rarityMedianView() { return rarityMedianUsd; }
    public static Map<String, Double> gradedUsdView() { return gradedUsd; }
    public static double cdPerUsd() { return cdPerUsd; }
    public static long marketSeed() { return marketSeed; }
    public static double marketVolatility() { return marketVolatility; }
    public static long marketDay() { return marketDay; }

    public static void setMarketDay(long day) {
        boolean changed = day != marketDay;
        marketDay = day;
        if (changed) revision++;
    }

    /**
     * 1.2 (X1): bumped whenever card prices may have changed (new market day, price table sync, config or data reload).
     * Client screens key their cached prices / sorted lists on it instead of recomputing every card every frame.
     */
    private static volatile int revision;

    public static int revision() { return revision; }

    /** Client: applies the table received from the server. */
    public static void applySync(Map<String, Double> cards, Map<String, Double> sealed, Map<String, Double> medians,
                                 Map<String, Double> graded, double rate, long seed, double volatility, long day) {
        gradedUsd = new HashMap<>(graded);
        PACK_EV.clear();
        cardUsd = new HashMap<>(cards);
        sealedUsd = new HashMap<>(sealed);
        rarityMedianUsd = new HashMap<>(medians);
        cdPerUsd = rate;
        marketSeed = seed;
        marketVolatility = volatility;
        marketDay = day;
        revision++; // after the new tables are in place, so a cache can't pair the new revision with old prices
    }

    /** Server: refreshes the config parameters (when loading data or the world). */
    public static void applyConfig() {
        TcgShopConfig c = TcgShopConfig.INSTANCE;
        cdPerUsd = c.cobbleDollarsPerUsd;
        marketSeed = c.marketSeed;
        marketVolatility = c.marketEnabled ? c.marketVolatility : 0;
        revision++;
    }

    // ------------------------------------------------------------------ data loading

    public static class ReloadListener implements ResourceManagerReloadListener {
        public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "prices");

        @Override
        public void onResourceManagerReload(ResourceManager manager) {
            Map<String, Double> cards = new HashMap<>(), sealed = new HashMap<>(), medians = new HashMap<>(), graded = new HashMap<>();
            Map<ResourceLocation, List<Resource>> files = new java.util.TreeMap<>(manager.listResourceStacks(DATA_FOLDER, p -> p.getPath().endsWith(".json")));
            for (Map.Entry<ResourceLocation, List<Resource>> e : files.entrySet()) { // alphabetical order: pricecharting.json wins over cards.json
                for (Resource res : e.getValue()) { // all datapacks, in order: the last one wins
                    try (Reader r = res.openAsReader()) {
                        JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
                        readFlat(root, "cards_usd", cards);
                        readNested(root, "sealed_usd", sealed);
                        readNested(root, "rarity_median_usd", medians);
                        readNested(root, "graded_usd", graded);
                    } catch (Exception ex) {
                        TcgShop.LOGGER.error("Invalid price file: {}", e.getKey(), ex);
                    }
                }
            }
            cardUsd = cards;
            sealedUsd = sealed;
            PACK_EV.clear();
            rarityMedianUsd = medians;
            gradedUsd = graded;
            applyConfig(); // bumps revision after the new tables are in place
            TcgShop.LOGGER.info("Prices: {} cards with real price, {} sealed products, {} medians, {} graded prices",
                    cards.size(), sealed.size(), medians.size(), graded.size());
        }

        private static void readFlat(JsonObject root, String key, Map<String, Double> out) {
            if (!root.has(key)) return;
            for (Map.Entry<String, JsonElement> c : root.getAsJsonObject(key).entrySet())
                out.put(c.getKey(), c.getValue().getAsDouble());
        }

        private static void readNested(JsonObject root, String key, Map<String, Double> out) {
            if (!root.has(key)) return;
            for (Map.Entry<String, JsonElement> s : root.getAsJsonObject(key).entrySet())
                for (Map.Entry<String, JsonElement> k : s.getValue().getAsJsonObject().entrySet())
                    out.put(s.getKey() + "|" + k.getKey(), k.getValue().getAsDouble());
        }
    }
}
