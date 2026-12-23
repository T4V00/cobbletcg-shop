package dev.tcgshop.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.ProductKind;
import dev.masterball.api.client.PackDrawers;
import dev.masterball.api.client.images.CardTextures;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * 2.2.0 (part "models"): draws the MasterBall "pack" items that are not booster packs as 3D products, through the API's
 * {@link PackDrawers} hook (CardItemRenderer asks it first):
 * <ul>
 *   <li>{@link ProductKind#KIT} (trainer kits, theme decks): a tuck box in the set colour with the pack art in a cover
 *       window, the kit name on a plate, "READY-TO-PLAY DECK - N CARDS" on the top band; opened tiers show the flap up,
 *       the deck inside and a tier seal;</li>
 *   <li>{@link ProductKind#PROMO}: a blister card with a hang hole, a sleeved card in a clear shell and a gold PROMO
 *       starburst; opened tiers have the card slid out of the open blister.</li>
 * </ul>
 * Energy bundles and real booster packs are left to the API (return false). The geometry is BoxArt22's (pure, built
 * once per set and tier); in the GUI the product is turned a little so its depth shows. Shop displays draw the same
 * product through {@link #drawProduct}.
 */
public final class KitBoxDrawer implements PackDrawers.Drawer {
    private KitBoxDrawer() {}

    /** Client init (TcgShopClient): registers the drawer once. */
    public static void init() {
        PackDrawers.register("tcgshop:kits", new KitBoxDrawer());
        BoxArt22.kitDrawerRegistered = true;
    }

    private record Key(String set, ProductKind kind, int tier, boolean gui) {}

    private static final Map<Key, List<BoxArt22.Quad>> GEO = new HashMap<>();
    private static int geoGen = Integer.MIN_VALUE;
    /** 2.2.0: set -> {"kitname|set", "kitband|set"} label keys. */
    private static final Map<String, String[]> LABEL_KEYS = new HashMap<>();

    private static List<BoxArt22.Quad> geometry(String set, ProductKind kind, int tier, boolean gui) {
        int gen = RenderCaches.gen();
        if (gen != geoGen) {
            GEO.clear();
            geoGen = gen;
        }
        if (GEO.size() > 256) GEO.clear();
        return GEO.computeIfAbsent(new Key(set, kind, Math.max(0, tier), gui), k -> {
            int col = ShopRenderers.setColor(k.set());
            List<BoxArt22.Quad> q = k.kind() == ProductKind.KIT ? BoxArt22.kit(col, k.tier()) : BoxArt22.promo(col, k.tier());
            return k.gui() ? BoxArt22.forGui(q) : q; // 2.2.0: fewer render types (draw calls) in GUI slots
        });
    }

    /** The pack art (or the generic pack while it loads / downloads), the same way CardItemRenderer resolves it. */
    private static ResourceLocation art(ResourceLocation packId, String set) {
        ResourceLocation front = CardTextures.orBack(CardInfo.packTexture(packId), true);
        if (front == CardTextures.PACK_BACK) dev.masterball.api.client.images.PackArt.requestPack(set);
        return CardTextures.throttled(front, CardTextures.PACK_BACK);
    }

    @Override
    public boolean draw(ItemStack stack, ResourceLocation packId, String set, int tier, ItemDisplayContext ctx, PoseStack pose,
                        MultiBufferSource buffers, int light, int overlay) {
        ProductKind kind = ProductKind.of(set);
        if (kind != ProductKind.KIT && kind != ProductKind.PROMO) return false;
        pose.pushPose();
        if (ctx == ItemDisplayContext.GUI) { // a three-quarter view so the box reads as 3D in a slot
            pose.translate(0.5f, 0.5f, 0);
            pose.mulPose(Axis.YP.rotationDegrees(kind == ProductKind.KIT ? -26f : -18f));
            pose.mulPose(Axis.XP.rotationDegrees(10f));
            pose.scale(0.96f, 0.96f, 0.96f);
            pose.translate(-0.5f, -0.5f, 0);
        }
        render(pose, buffers, packId, set, kind, tier, light, overlay, ctx != ItemDisplayContext.GUI);
        pose.popPose();
        return true;
    }

    private static void render(PoseStack pose, MultiBufferSource buffers, ResourceLocation packId, String set, ProductKind kind, int tier,
                               int light, int overlay, boolean texts) {
        ShopRenderers.emitBoxQuads(pose.last(), buffers, geometry(set, kind, tier, !texts), art(packId, set), null, light, overlay, 1f, 0f);
        if (!texts) return; // unreadable at 16 px: the GUI skips the text batches
        String[] keys = LABEL_KEYS.get(set); // 2.2.0: no string building per frame
        if (keys == null) {
            if (LABEL_KEYS.size() > 1024) LABEL_KEYS.clear();
            LABEL_KEYS.put(set, keys = new String[]{"kitname|" + set, "kitband|" + set});
        }
        ShopRenderers.BoxText name = ShopRenderers.boxLabel(keys[0],
                () -> Component.translatable("masterball.set." + set).withStyle(ChatFormatting.BOLD));
        if (kind == ProductKind.KIT) {
            ShopRenderers.slotText(pose, buffers, BoxArt22.KIT_NAME, name, 0xFFFFFFFF, light, 180, 0, false, 0.006f);
            ShopRenderers.BoxText band = ShopRenderers.boxLabel(keys[1], () -> {
                CardCatalog.SetInfo info = CardCatalog.set(set);
                int cards = info == null ? 0 : info.cards().size();
                return Component.translatable("tcgshop.models22.kit_band", cards).withStyle(ChatFormatting.BOLD);
            });
            ShopRenderers.slotText(pose, buffers, BoxArt22.KIT_BAND, band, 0xFFFFE08A, light, 180, 0, false, 0.004f);
        } else {
            ShopRenderers.slotText(pose, buffers, BoxArt22.PROMO_HEADER, name, 0xFFFFFFFF, light, 180, 0, false, 0.005f);
            ShopRenderers.BoxText promo = ShopRenderers.boxLabel("promo", () -> Component.translatable("tcgshop.models22.promo").withStyle(ChatFormatting.BOLD));
            float[] seal = BoxArt22.PROMO_SEAL;
            float[] slot = {seal[0], seal[1], BoxArt22.promoSealZ(tier), seal[2] * 1.5f, seal[2] * 0.6f};
            ShopRenderers.slotText(pose, buffers, slot, promo, 0xFF5A3A00, light, 180, 0, false, 0.004f);
        }
    }

    /**
     * Shop displays (ShopRenderers.product): a kit / promo centred at the origin, `size` blocks tall, facing -Z.
     * False for anything else (the caller draws its flat pack).
     */
    public static boolean drawProduct(ItemStack st, PoseStack m, MultiBufferSource vcp, int light, int overlay, float size) {
        ResourceLocation id = CardInfo.id(st);
        String set = CardInfo.setId(id);
        ProductKind kind = ProductKind.of(set);
        if (kind != ProductKind.KIT && kind != ProductKind.PROMO) return false;
        float k = size / 0.86f; // both products are about 0.8-0.9 tall in the pack model space
        m.pushPose();
        m.mulPose(Axis.YP.rotationDegrees(180)); // the pack model faces +Z; displays want -Z
        m.scale(k, k, k);
        m.translate(-0.5f, -0.5f, 0);
        render(m, vcp, id, set, kind, CardInfo.packTier(id), light, overlay, true);
        m.popPose();
        return true;
    }
}
