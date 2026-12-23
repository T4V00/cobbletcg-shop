package dev.tcgshop.world.tower.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.client.render.ShopRenderers;
import dev.tcgshop.world.tower.TowerBlocks;
import dev.tcgshop.world.tower.TowerPrizeBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemStack;

/**
 * 1.9.0 (Phase 5) client side of the TCG Tower: see-through gate bars and prize case (cutout), and the prize card
 * slowly turning inside its case (only within 32 blocks; vanilla culls the block entity by section).
 */
public final class TowerClient {
    private TowerClient() {}

    public static void init() {
        ClientPlatform.INSTANCE.blockRenderType(RenderType.cutout(), TowerBlocks.GATE, TowerBlocks.PRIZE);
        ClientPlatform.INSTANCE.blockEntityRenderer(TowerBlocks.PRIZE_BE, PrizeRenderer::new);
    }

    public static class PrizeRenderer implements BlockEntityRenderer<TowerPrizeBlockEntity> {
        public PrizeRenderer(BlockEntityRendererProvider.Context ctx) {}

        @Override
        public void render(TowerPrizeBlockEntity be, float tickDelta, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
            ItemStack card = be.card();
            Minecraft mc = Minecraft.getInstance();
            if (card.isEmpty() || mc.player == null || mc.level == null) return;
            if (mc.player.distanceToSqr(be.getBlockPos().getCenter()) > 32 * 32) return;
            float t = (mc.level.getGameTime() % 360L) + tickDelta;
            m.pushPose();
            m.translate(0.5, 0.62 + Math.sin(t / 18.0) * 0.03, 0.5);
            m.mulPose(Axis.YP.rotationDegrees(t * 1.5f));
            ShopRenderers.frameCard(card, m, vcp, 0xF000F0, overlay, 0.42f);
            m.popPose();
        }
    }
}
