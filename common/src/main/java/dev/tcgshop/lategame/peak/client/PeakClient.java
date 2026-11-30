package dev.tcgshop.lategame.peak.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.lategame.peak.PeakBlocks;
import net.minecraft.client.renderer.RenderType;

/**
 * 1.3 (C4a) client registrations of the "shop at its peak" blocks (called from ShopClient): the statues' renderers,
 * cut-out render types (ropes, sofa, neon sign, plinths) and the full-bright faces ("shade": false elements: neon
 * tubes, the VIP entrance lights, the pedestal's gold inlays).
 */
public final class PeakClient {
    private PeakClient() {}

    public static void init() {
        ClientPlatform.INSTANCE.blockEntityRenderer(PeakBlocks.HOF_STATUE_BE, dev.tcgshop.lategame.halloffame.client.HofStatueRenderer::new);
        ClientPlatform.INSTANCE.blockEntityRenderer(PeakBlocks.GIANT_STATUE_BE, dev.tcgshop.lategame.giantcards.client.GiantStatueRenderer::new);
        ClientPlatform.INSTANCE.blockRenderType(RenderType.cutout(), PeakBlocks.LUX_NEON_SIGN, PeakBlocks.LUX_VELVET_ROPE, PeakBlocks.LUX_VIP_ENTRANCE,
                PeakBlocks.VIP_SOFA, PeakBlocks.HOF_STATUE, PeakBlocks.GIANT_STATUE, PeakBlocks.LUX_VELVET_CARPET);
        ClientPlatform.INSTANCE.emissiveFaces(PeakBlocks.LUX_NEON_SIGN, PeakBlocks.LUX_VIP_ENTRANCE, PeakBlocks.GIANT_STATUE, PeakBlocks.HOF_STATUE);
    }
}
