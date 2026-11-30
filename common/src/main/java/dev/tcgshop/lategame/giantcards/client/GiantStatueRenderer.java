package dev.tcgshop.lategame.giantcards.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.tcgshop.client.render.ShopRenderers;
import dev.tcgshop.lategame.giantcards.GiantStatueBlock;
import dev.tcgshop.lategame.giantcards.GiantStatueBlockEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * 1.3 (C4a item 40) draws the slab mounted on a giant card statue: the card in its CobbleGrade slab
 * (ShopRenderers.product) {@link #SIZE} blocks tall, standing on the pedestal's post, front and back, swaying gently.
 * The pedestal is the block model (tools/gen_peak_14_assets.py).
 */
public class GiantStatueRenderer implements BlockEntityRenderer<GiantStatueBlockEntity> {
    public static final float SIZE = 3.2f;

    public GiantStatueRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public boolean shouldRenderOffScreen(GiantStatueBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    @Override
    public void render(GiantStatueBlockEntity be, float tickDelta, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        ItemStack st = be.slab();
        if (st.isEmpty()) return;
        if (!dev.tcgshop.client.render.ClientCull.visible(be, GiantStatueRenderer::cullBox)) return; // 1.4.0 (O): off screen
        Direction facing = be.getBlockState().hasProperty(GiantStatueBlock.FACING) ? be.getBlockState().getValue(GiantStatueBlock.FACING) : Direction.NORTH;
        float rot = switch (facing) {
            case SOUTH -> 180;
            case WEST -> 90;
            case EAST -> -90;
            default -> 0;
        };
        long t = be.getLevel() == null ? 0 : be.getLevel().getGameTime();
        float sway = Mth.sin((t + tickDelta) / 40f) * 4f;
        int lit = LightTexture.pack(Math.max(LightTexture.block(light), 11), LightTexture.sky(light));
        m.pushPose();
        m.translate(0.5, 1.0 + SIZE * 0.5 + 0.05, 0.5);
        m.mulPose(Axis.YP.rotationDegrees(rot + sway));
        m.pushPose();
        m.translate(0, 0, -0.02);
        ShopRenderers.product(st, m, vcp, lit, overlay, SIZE);
        m.popPose();
        m.pushPose(); // the back shows the card too, so the statue looks right from every side
        m.mulPose(Axis.YP.rotationDegrees(180));
        m.translate(0, 0, -0.02);
        ShopRenderers.product(st, m, vcp, lit, overlay, SIZE);
        m.popPose();
        m.popPose();
    }

    /** 1.4.0 (O): the same box for the Fabric frustum test (ClientCull). */
    private static AABB cullBox(GiantStatueBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(2, 0, 2).expandTowards(0, SIZE + 1, 0);
    }

    public AABB getRenderBoundingBox(GiantStatueBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(2, 0, 2).expandTowards(0, SIZE + 1, 0);
    }
}
