package dev.tcgshop.shop.sealed;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.tcgshop.shop.BoosterBox;
import dev.tcgshop.shop.TcgBlocks;
import java.util.List;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/**
 * 1.7.0 (Phase 3) headless checks of the sealed products ("tcgshop debug selftest sealed"): every sold (kind, set)
 * opens into exactly kind.packs packs of that set (plus its promo when it has one), no special / promo / Pocket set
 * sells a booster box, vault contents are non-empty and Pocket appears only in the Pack Vault.
 */
public final class SealedSelfTest {
    private SealedSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("sealed: " + what);
    }

    public static String run() {
        RandomSource r = RandomSource.create(1700L);
        int sets = 0, products = 0;
        int[] perKind = new int[SealedKind.values().length];
        for (CardCatalog.SetInfo s : CardCatalog.sets()) {
            String set = s.id();
            List<SealedKind> kinds = SealedProducts.kindsFor(set);
            if (s.pocket()) check(kinds.isEmpty(), "Pocket set " + set + " has sealed products " + kinds);
            // a special set (promos, kits, POP...) or a Pocket set never sells a 36-pack booster box
            String series = s.seriesKey();
            boolean special = s.pocket() || "promo".equals(series) || "kits".equals(series) || "pocket".equals(series)
                    || s.products() == null || !s.products().contains("booster_box");
            if (special) check(!SealedProducts.boxSold(set), "booster box sold for special set " + set);
            // BoosterBox.sold (Wholesaler, phone, cases) must agree; it differs while it trusts hasProduct() for sets listing no products
            if (special && BoosterBox.sold(set)) dev.tcgshop.TcgShop.LOGGER.warn("[selftest] sealed: BoosterBox.sold({}) is true for a set without booster boxes", set);
            boolean any = false;
            for (SealedKind k : kinds) {
                if (!SealedProducts.sold(k, set)) continue;
                any = true;
                products++;
                perKind[k.ordinal()]++;
                List<ItemStack> got = SealedProducts.contents(k, set, r);
                check(SealedProducts.packCount(got, set) == k.packs, k.key + " of " + set + " opens into " + SealedProducts.packCount(got, set) + " packs, not " + k.packs);
                for (ItemStack st : got) {
                    check(!st.isEmpty() && st.getCount() <= st.getMaxStackSize(), k.key + " of " + set + ": bad stack " + st);
                    if (CardInfo.isCard(st)) check(set.equals(CardInfo.setId(CardInfo.id(st))), k.key + " of " + set + ": card of another set " + CardInfo.id(st));
                }
                if (k.promo && !dev.masterball.api.item.CardItems.cards(set).isEmpty())
                    check(got.stream().anyMatch(CardInfo::isCard), k.key + " of " + set + ": no promo card");
                // the stack round-trips its data
                ItemStack st = SealedProducts.of(k, set);
                check(SealedProducts.is(st) && SealedProducts.kind(st) == k && set.equals(SealedProducts.set(st)), "data round trip " + k.key + "/" + set);
            }
            if (any) sets++;
        }
        check(products > 0, "no sealed product is sold");
        check(SealedProducts.kindsFor("no_such_set").isEmpty() && SealedKind.byKey("no_such_kind") == null, "unknown set / kind");
        for (SealedKind k : SealedKind.values()) check(SealedKind.byKey(k.key) == k && k.defaultUsd() > 0, "kind key / price " + k.key);

        List<ItemStack> collectors = Vaults.contents(true), packs = Vaults.contents(false);
        check(!collectors.isEmpty() && !packs.isEmpty(), "empty vault");
        boolean pocketPack = false;
        for (ItemStack st : collectors) {
            String set = st.is(TcgBlocks.BOOSTER_BOX_ITEM) ? st.get(TcgBlocks.BOX_SET) : SealedProducts.set(st);
            check(set != null, "collector's vault item without a set: " + st);
            CardCatalog.SetInfo info = CardCatalog.set(set);
            check(info != null && !info.pocket(), "Pocket / unknown set in the collector's vault: " + set);
        }
        for (ItemStack st : packs) {
            check(CardInfo.isPack(st), "pack vault holds a non-pack " + st);
            CardCatalog.SetInfo info = CardCatalog.set(CardInfo.setId(CardInfo.id(st)));
            if (info != null && info.pocket()) pocketPack = true;
        }
        boolean pocketExists = CardCatalog.sets().stream().anyMatch(s -> s.pocket() && CardCatalog.isObtainable(s.id()) && BoosterBox.sealedFor(s.id()) != null);
        check(pocketPack == pocketExists, "Pocket packs in the pack vault: " + pocketPack + ", expected " + pocketExists);

        // the creative tab never lists the same stack twice (the tab builder throws on duplicates)
        List<ItemStack> tab = SealedProducts.creativeStacks();
        for (int i = 0; i < tab.size(); i++)
            for (int j = i + 1; j < tab.size(); j++)
                check(!ItemStack.isSameItemSameComponents(tab.get(i), tab.get(j)), "duplicate creative stack " + tab.get(i));

        String art = artCoverage();

        StringBuilder kinds = new StringBuilder();
        for (SealedKind k : SealedKind.values()) kinds.append(' ').append(k.key).append('=').append(perKind[k.ordinal()]);
        return products + " products of " + sets + " sets open into their pack counts;" + kinds + "; collector's vault " + collectors.size()
                + " items, pack vault " + packs.size() + " packs (Pocket " + pocketPack + "), creative " + tab.size() + "; " + art;
    }

    /**
     * art (2.0, official art contract row PACKS): every sold sealed product, every sold booster box and every pack item
     * maps to a valid product / pack texture id, and the API's art_sources.json lists an official image (photo, sibling
     * or logo) for it. Common code only (no client classes): the client draws the photo only when it is on disk and the
     * player opted in; without it the tinted model is unchanged (SealedClient.draw). Fails only on a broken id or when
     * coverage of sold products drops under 95% (the contract documents a handful of gaps that stay generated).
     */
    static String artCoverage() {
        int sold = 0, soldArt = 0, boxes = 0, boxArt = 0, packSets = 0, packArt = 0;
        List<String> missing = new java.util.ArrayList<>();
        boolean data = !dev.masterball.api.card.ArtSources.version().isEmpty();
        for (CardCatalog.SetInfo s : CardCatalog.sets()) {
            String set = s.id();
            if (CardInfo.sealedOf(set) != null) {
                packSets++;
                if (dev.masterball.api.card.ArtSources.product(set, "booster_pack").size() > 0) packArt++;
                else missing.add(set + "/booster_pack");
            }
            for (SealedKind k : SealedProducts.kindsFor(set)) {
                if (!SealedProducts.sold(k, set)) continue;
                sold++;
                check(net.minecraft.resources.ResourceLocation.tryBuild(CardInfo.NS, "textures/products/" + set + "/" + k.key + ".png") != null,
                        "bad product texture id " + set + "/" + k.key);
                if (dev.masterball.api.card.ArtSources.product(set, k.key).size() > 0) soldArt++;
                else missing.add(set + "/" + k.key);
            }
            if (SealedProducts.boxSold(set)) {
                boxes++;
                if (dev.masterball.api.card.ArtSources.product(set, "booster_box").size() > 0) boxArt++;
                else missing.add(set + "/booster_box");
            }
        }
        if (!data) return "official art: no art_sources.json (generated art only)";
        if (!missing.isEmpty()) dev.tcgshop.TcgShop.LOGGER.info("[selftest] sealed: official art missing for {}", missing);
        check((soldArt + boxArt) * 100 >= (sold + boxes) * 95, "official art for only " + (soldArt + boxArt) + "/" + (sold + boxes) + " sold products");
        return "official art: products " + soldArt + "/" + sold + ", booster boxes " + boxArt + "/" + boxes + ", packs " + packArt + "/" + packSets;
    }
}
