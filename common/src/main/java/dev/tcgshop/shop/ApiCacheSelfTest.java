package dev.tcgshop.shop;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.RarityData;
import dev.masterball.api.item.CardItems;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/**
 * 1.4.0 (O, B5) selftest "api_caches" (/tcgshop debug selftest): the masterball-api memos give what the old code gave.
 * <ul>
 *   <li>CardInfo.texture / packTexture / sealedTexture (memoized per id, precompiled patterns) against the uncached
 *       versions and against the pre-1.4.0 String.replaceAll formulas, for every card and pack item, twice (the second
 *       pass reads the memo);</li>
 *   <li>RarityData.card (memoized per id) against the uncached lookup for every card, an unknown id and a non-card id.</li>
 * </ul>
 * The client-only caches (CardArt.faceOrBack, the texture byte budget, the original-art disk cache) need a client and
 * cannot run on a dedicated server: faceOrBack is cleared with CardTextures.clearExistsCache, the disk cache key holds a
 * fingerprint of the painter classes, its data and the translated labels.
 */
public final class ApiCacheSelfTest {
    private ApiCacheSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("api_caches: " + what);
    }

    private static ResourceLocation oldPackTexture(ResourceLocation id) {
        String[] parts = id.getPath().split("/");
        String leaf = parts[parts.length - 1].replaceAll("riped\\d+", "riped");
        return ResourceLocation.fromNamespaceAndPath(CardInfo.NS, "textures/packs/" + parts[0] + "/" + leaf + ".png");
    }

    private static ResourceLocation oldSealedTexture(ResourceLocation id) {
        return oldPackTexture(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), id.getPath().replaceAll("riped\\d+_", "sealed_")));
    }

    public static String run() {
        int cards = 0, packs = 0;
        for (int pass = 0; pass < 2; pass++) {
            cards = 0;
            packs = 0;
            for (Item i : CardItems.cards()) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(i);
                ResourceLocation t = CardInfo.texture(id);
                check(t.equals(CardInfo.textureUncached(id)), "texture differs for " + id);
                check(t.equals(ResourceLocation.fromNamespaceAndPath(CardInfo.NS, "textures/cards/" + CardInfo.setId(id) + "/" + CardInfo.cardId(id) + ".png")),
                        "texture differs from the old formula for " + id);
                check(RarityData.card(id).equals(RarityData.cardUncached(id)), "rarity data differs for " + id);
                cards++;
            }
            for (Item i : CardItems.packs()) {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(i);
                check(CardInfo.packTexture(id).equals(CardInfo.packTextureUncached(id)) && CardInfo.packTexture(id).equals(oldPackTexture(id)),
                        "pack texture differs for " + id);
                check(CardInfo.sealedTexture(id).equals(CardInfo.sealedTextureUncached(id)) && CardInfo.sealedTexture(id).equals(oldSealedTexture(id)),
                        "sealed texture differs for " + id);
                packs++;
            }
        }
        ResourceLocation unknown = ResourceLocation.fromNamespaceAndPath(CardInfo.NS, "no_such_set/cards/zz999");
        ResourceLocation other = ResourceLocation.withDefaultNamespace("stone");
        check(RarityData.card(unknown).equals(RarityData.cardUncached(unknown)) && RarityData.card(other).equals(RarityData.cardUncached(other)),
                "rarity data differs for an unknown id");
        check(CardInfo.texture(unknown).equals(CardInfo.textureUncached(unknown)), "texture differs for an unknown id");
        check(cards > 0 && packs > 0, "no card or pack items");
        return cards + " card textures and rarity entries, " + packs + " pack textures (memo = uncached = old formula)";
    }
}
