package dev.tcgshop.shop.sealed;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * 1.7.0: a kind of sealed product (Phase 3). key = the catalog product key (CardCatalog.SetInfo.products()),
 * packs = booster packs inside, promo = holds a promo card, family = placed block model family.
 */
public enum SealedKind {
    ETB("etb", 9, true, Family.ETB, 49.99),
    PC_ETB("pc_etb", 11, true, Family.ETB, 59.99),
    BOOSTER_BUNDLE("booster_bundle", 6, false, Family.BUNDLE, 26.94),
    HALF_BOX("half_box", 18, false, Family.BUNDLE, 79.99),
    TIN("tin", 4, true, Family.TIN, 26.99),
    MINI_TIN("mini_tin", 2, false, Family.MINI_TIN, 9.99),
    BLISTER_1("blister_1", 1, true, Family.BLISTER, 5.99),
    BLISTER_3("blister_3", 3, true, Family.BLISTER, 14.99),
    CHECKLANE("checklane", 1, false, Family.BLISTER, 4.99),
    SLEEVED_PACK("sleeved_pack", 1, false, Family.BLISTER, 4.49),
    COLLECTION("collection", 4, true, Family.COLLECTION, 21.99),
    PREMIUM_COLLECTION("premium_collection", 7, true, Family.COLLECTION, 39.99),
    SPC("spc", 12, true, Family.COLLECTION, 129.99),
    UPC("upc", 16, true, Family.UPC, 119.99),
    BUILD_BATTLE("build_battle", 4, true, Family.DECK_BOX, 21.99),
    DECK("deck", 0, false, Family.DECK_BOX, 14.99);

    public final String key;
    public final int packs;
    public final boolean promo;
    public final Family family;
    private final double usd;

    SealedKind(String key, int packs, boolean promo, Family family, double usd) {
        this.key = key;
        this.packs = packs;
        this.promo = promo;
        this.family = family;
        this.usd = usd;
    }

    /** 1.7.0: fallback price (USD, about the retail price) when no real price exists. */
    public double defaultUsd() {
        return usd;
    }

    /** 1.7.0: lang key of the kind's name. */
    public String langKey() {
        return "tcgshop.sealed.kind." + key;
    }

    /** 1.7.0: key lookup without values() copies (called per frame by the item renderer). */
    private static final java.util.Map<String, SealedKind> BY_KEY = new java.util.HashMap<>();

    static {
        for (SealedKind k : values()) BY_KEY.put(k.key, k);
    }

    @Nullable
    public static SealedKind byKey(String key) {
        return key == null ? null : BY_KEY.get(key);
    }

    /** 1.7.0: placed block model family (one block and one model each). */
    public enum Family {
        ETB, BUNDLE, TIN, MINI_TIN, BLISTER, COLLECTION, UPC, DECK_BOX;

        /** Lower-case id: block "tcgshop:sealed_&lt;id&gt;", model "tcgshop:block/sealed/&lt;id&gt;". */
        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
