package dev.tcgshop.lategame.walloffame.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.tcgshop.client.render.ShopRenderers;
import dev.tcgshop.lategame.cards.CardExtras;
import dev.tcgshop.lategame.walloffame.WallOfFameBlock;
import dev.tcgshop.lategame.walloffame.WallOfFameBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/**
 * 1.3 (C3b item 44) draws the slabs of a Wall of Fame frame in its three niches (ShopRenderers.product: the card with
 * its CobbleGrade slab) and, behind a slab with a premium finish, a soft glow in the finish's colour (holographic: hue
 * cycling). The frame itself is the block model (tools/gen_cards_14_assets.py); its front faces north before rotation.
 */
public class WallOfFameRenderer implements BlockEntityRenderer<WallOfFameBlockEntity> {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    private static final int FULL = 0xF000F0;
    /** Slab height (card) in blocks and the niches' centres (block x, viewer's left to right, before rotation). */
    private static final float SIZE = 0.36f, CY = 7.2f / 16f, Z = 12.2f / 16f;
    private static final float[] CX = {13.2f / 16f, 8f / 16f, 2.8f / 16f};

    public WallOfFameRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(WallOfFameBlockEntity be, float tickDelta, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        Direction facing = be.getBlockState().hasProperty(WallOfFameBlock.FACING) ? be.getBlockState().getValue(WallOfFameBlock.FACING) : Direction.NORTH;
        m.pushPose();
        m.translate(0.5, 0, 0.5);
        m.mulPose(Axis.YP.rotationDegrees(switch (facing) {
            case SOUTH -> 180;
            case WEST -> 90;
            case EAST -> -90;
            default -> 0;
        }));
        m.translate(-0.5, 0, -0.5);
        for (int i = 0; i < WallOfFameBlockEntity.SLOTS; i++) {
            ItemStack st = be.slab(i);
            if (st.isEmpty()) continue;
            m.pushPose();
            m.translate(CX[i], CY, Z);
            int f = CardExtras.finish(st);
            if (f >= 0) glow(m, vcp, f);
            ShopRenderers.product(st, m, vcp, light, overlay, SIZE);
            m.popPose();
        }
        m.popPose();
    }

    private static void glow(PoseStack m, MultiBufferSource vcp, int f) {
        int rgb = CardExtras.FINISH_COLORS[f] & 0xFFFFFF;
        if (f == 1) rgb = Mth.hsvToRgb((System.currentTimeMillis() % 4000L) / 4000f, 0.6f, 1f) & 0xFFFFFF;
        VertexConsumer vc = vcp.getBuffer(dev.masterball.api.client.RenderTypeCache.entityTranslucentEmissive(WHITE));
        Matrix4f p = m.last().pose();
        float w = SIZE * 0.5f, h = SIZE * 0.82f, dy = SIZE * 0.12f;
        for (int k = 3; k >= 1; k--) {
            float g = k * 0.022f, z = 0.018f + k * 0.003f;
            int a = (int) (110 / k);
            quad(vc, m, p, -w - g, -h + dy - g, w + g, h + dy + g, z, (a << 24) | rgb);
        }
    }

    private static void quad(VertexConsumer vc, PoseStack m, Matrix4f p, float x0, float y0, float x1, float y1, float z, int argb) {
        int a = argb >>> 24, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        PoseStack.Pose e = m.last();
        // counter-clockwise seen from -Z (the viewer's side), so the face is not culled
        vc.addVertex(p, x1, y0, z).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL).setNormal(e, 0, 0, -1);
        vc.addVertex(p, x0, y0, z).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL).setNormal(e, 0, 0, -1);
        vc.addVertex(p, x0, y1, z).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL).setNormal(e, 0, 0, -1);
        vc.addVertex(p, x1, y1, z).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL).setNormal(e, 0, 0, -1);
    }
}
