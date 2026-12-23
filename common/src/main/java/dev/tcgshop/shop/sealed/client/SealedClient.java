package dev.tcgshop.shop.sealed.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.masterball.api.client.images.PackArt;
import dev.masterball.api.client.images.ProductArt;
import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.shop.sealed.SealedBlock;
import dev.tcgshop.shop.sealed.SealedBlockEntity;
import dev.tcgshop.shop.sealed.SealedKind;
import dev.tcgshop.shop.sealed.SealedProducts;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.7.0 (Phase 3): client side of the sealed products. One baked model per family ("tcgshop:block/sealed/&lt;family&gt;",
 * loaded as extra models), drawn by the block entity renderer and the item renderer and tinted with
 * {@link SealedProducts#tint}: faces with "tintindex": 0 take the set colour, the rest (labels, foil, window) do not.
 * Call {@link #init} once from the client initializer (before the first resource reload).
 *
 * <p>art (2.0): when the player opted in to official art, the product's official photo ({@link ProductArt}, downloaded on
 * demand) is drawn as a quad on the model's front face ({@link #FRONTS}); a set logo (no photo exists) is drawn as a
 * smaller sticker. Without an image the model is unchanged. GUIs use {@link #drawPhotoGui} for a flat photo.
 */
public final class SealedClient {
    private SealedClient() {}

    /** 1.7.0: model ids built once (draw runs per frame). */
    private static final Map<SealedKind.Family, ResourceLocation> MODEL_IDS = new EnumMap<>(SealedKind.Family.class);

    static {
        for (SealedKind.Family f : SealedKind.Family.values())
            MODEL_IDS.put(f, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "block/sealed/" + f.id()));
    }

    /** 1.7.0: per-set tint cache (tint() hashes and converts HSV; concurrent in case an item renders off-thread). */
    private static final Map<String, Integer> TINTS = new ConcurrentHashMap<>();

    /**
     * art: front face of each family model, in model pixels (0-16): {x0, y0, x1, y1, z} for a face looking north (-Z),
     * or for MINI_TIN the lid top {x0, z0, x1, z1, y} looking up. Taken from models/block/sealed/*.json (the label or
     * window plane, so the photo sits in front of it).
     */
    static final Map<SealedKind.Family, float[]> FRONTS = new EnumMap<>(SealedKind.Family.class);

    static {
        FRONTS.put(SealedKind.Family.ETB, new float[]{2.5f, 0f, 13.5f, 8f, 3.5f});
        FRONTS.put(SealedKind.Family.BUNDLE, new float[]{3.5f, 0f, 12.5f, 6f, 4.48f});
        FRONTS.put(SealedKind.Family.TIN, new float[]{4f, 0f, 12f, 9f, 4.98f});
        FRONTS.put(SealedKind.Family.MINI_TIN, new float[]{5.2f, 6.2f, 10.8f, 9.8f, 2.52f});
        FRONTS.put(SealedKind.Family.BLISTER, new float[]{4f, 1f, 12f, 13f, 6.5f});
        FRONTS.put(SealedKind.Family.COLLECTION, new float[]{2f, 0f, 14f, 9f, 3.98f});
        FRONTS.put(SealedKind.Family.UPC, new float[]{1f, 0f, 15f, 10.5f, 1.98f});
        FRONTS.put(SealedKind.Family.DECK_BOX, new float[]{4.5f, 0f, 11.5f, 8f, 5.98f});
    }

    /** art: how far in front of the model face the photo quad sits (blocks). */
    private static final float PHOTO_OFFSET = 0.003f;

    public static ResourceLocation modelId(SealedKind.Family f) {
        return MODEL_IDS.get(f);
    }

    private static int tint(String set) {
        if (set == null) return SealedProducts.tint(null);
        return TINTS.computeIfAbsent(set, SealedProducts::tint);
    }

    public static void init() {
        PackArt.register(); // art: official pack / product post-processing (idempotent; the API registers it too)
        List<ResourceLocation> models = new ArrayList<>();
        for (SealedKind.Family f : SealedKind.Family.values()) models.add(modelId(f));
        ClientPlatform.INSTANCE.extraModels(models);
        ClientPlatform.INSTANCE.blockEntityRenderer(SealedProducts.BE, Renderer::new);
        // the item model is builtin/entity: the pose is already in model space (0-1 cube)
        ClientPlatform.INSTANCE.itemRenderer(SealedProducts.ITEM, (stack, mode, m, vcp, light, overlay) -> {
            SealedKind k = SealedProducts.kind(stack);
            draw(k == null ? SealedKind.Family.ETB : k.family, k == null ? null : k.key, SealedProducts.set(stack), m, vcp, light, overlay);
        });
    }

    /**
     * art: {@link #draw(SealedKind.Family, String, PoseStack, MultiBufferSource, int, int)} plus the product's official
     * photo (or logo sticker) on the front face when the player opted in and it is on disk. kindKey = catalog product key.
     */
    public static void draw(SealedKind.Family family, String kindKey, String set, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        draw(family, set, m, vcp, light, overlay);
        if (kindKey == null || set == null) return;
        ResourceLocation photo = ProductArt.ifPresent(set, kindKey);
        if (photo != null) frontPhoto(family, photo, ProductArt.aspect(set, kindKey), ProductArt.isLogo(set, kindKey), m, vcp, light, overlay);
    }

    /** art: the photo quad on the family's front face, fitted with its proportions (contain), centered. */
    static void frontPhoto(SealedKind.Family family, ResourceLocation tex, float aspect, boolean logo, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        float[] f = FRONTS.get(family);
        if (f == null) return;
        float rx0 = f[0] / 16f, ra0 = f[1] / 16f, rx1 = f[2] / 16f, ra1 = f[3] / 16f, plane = f[4] / 16f;
        if (logo) { // a sticker in the upper middle of the face, not the whole face
            float cw = (rx1 - rx0) * 0.7f, ch = (ra1 - ra0) * 0.45f, cx = (rx0 + rx1) / 2, ca = ra0 + (ra1 - ra0) * 0.62f;
            rx0 = cx - cw / 2; rx1 = cx + cw / 2; ra0 = ca - ch / 2; ra1 = ca + ch / 2;
        }
        float rw = rx1 - rx0, rh = ra1 - ra0, a = aspect > 0 ? aspect : 0.75f;
        float qw = rw, qh = rw / a;
        if (qh > rh) { qh = rh; qw = rh * a; }
        float x0 = (rx0 + rx1 - qw) / 2, x1 = x0 + qw, a0 = (ra0 + ra1 - qh) / 2, a1 = a0 + qh;
        VertexConsumer vc = vcp.getBuffer(dev.masterball.api.client.RenderTypeCache.entityCutoutNoCull(tex));
        PoseStack.Pose e = m.last();
        if (family == SealedKind.Family.MINI_TIN) {
            // lid top, looking up; the image's bottom edge toward the front (north, -Z), its left toward +X (viewer's left)
            float y = plane + PHOTO_OFFSET;
            v(vc, e, x1, y, a0, 0, 1, 0, 1, 0, light, overlay);
            v(vc, e, x0, y, a0, 1, 1, 0, 1, 0, light, overlay);
            v(vc, e, x0, y, a1, 1, 0, 0, 1, 0, light, overlay);
            v(vc, e, x1, y, a1, 0, 0, 0, 1, 0, light, overlay);
        } else {
            // front face looking north (-Z): seen from the front, +X is the viewer's left
            float z = plane - PHOTO_OFFSET;
            v(vc, e, x1, a0, z, 0, 1, 0, 0, -1, light, overlay);
            v(vc, e, x0, a0, z, 1, 1, 0, 0, -1, light, overlay);
            v(vc, e, x0, a1, z, 1, 0, 0, 0, -1, light, overlay);
            v(vc, e, x1, a1, z, 0, 0, 0, 0, -1, light, overlay);
        }
    }

    private static void v(VertexConsumer vc, PoseStack.Pose e, float x, float y, float z, float u, float vv, float nx, float ny, float nz, int light, int overlay) {
        vc.addVertex(e, x, y, z).setColor(0xFFFFFFFF).setUv(u, vv).setOverlay(overlay).setLight(light).setNormal(e, nx, ny, nz);
    }

    /**
     * art: draws the official product photo flat in a GUI box (contain fit, centered, with a drop shadow) when the player
     * opted in and it is on disk; logos are not drawn (the caller keeps its item render, which shows the sticker).
     * Returns true if it drew. Render thread.
     */
    public static boolean drawPhotoGui(GuiGraphics ctx, String set, String key, float x, float y, float w, float h) {
        if (set == null || key == null) return false;
        ResourceLocation tex = ProductArt.ifPresent(set, key);
        if (tex == null || ProductArt.isLogo(set, key)) return false;
        float a = ProductArt.aspect(set, key), qw = w, qh = w / a;
        if (qh > h) { qh = h; qw = h * a; }
        float qx = x + (w - qw) / 2, qy = y + (h - qh) / 2;
        dev.tcgshop.client.screen.Draw.texture(ctx, tex, qx, qy, qw, qh, 1f);
        return true;
    }

    /** Draws a family model (facing north, 0-1 block space) tinted with the set's colour. */
    public static void draw(SealedKind.Family family, String set, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        BakedModel bm = ClientPlatform.INSTANCE.extraModel(modelId(family));
        if (bm == null) bm = Minecraft.getInstance().getModelManager().getMissingModel();
        int c = tint(set);
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(m.last(), vcp.getBuffer(Sheets.cutoutBlockSheet()), null, bm,
                ((c >> 16) & 0xFF) / 255f, ((c >> 8) & 0xFF) / 255f, (c & 0xFF) / 255f, light, overlay);
    }

    public static class Renderer implements BlockEntityRenderer<SealedBlockEntity> {
        public Renderer(BlockEntityRendererProvider.Context ctx) {}

        @Override
        public void render(SealedBlockEntity be, float tickDelta, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
            if (!(be.getBlockState().getBlock() instanceof SealedBlock block)) return;
            Direction facing = be.getBlockState().getValue(SealedBlock.FACING);
            m.pushPose();
            m.translate(0.5, 0, 0.5);
            m.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot())); // the models face north
            m.translate(-0.5, 0, -0.5);
            draw(block.family, be.kind, be.set, m, vcp, light, overlay);
            m.popPose();
        }
    }
}
