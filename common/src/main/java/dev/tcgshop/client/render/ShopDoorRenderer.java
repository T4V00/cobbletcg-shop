package dev.tcgshop.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.tcgshop.TcgShop;
import dev.tcgshop.shop.WideDoorBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/**
 * 1.2 (C4): the rolling panel of a storefront shutter (every size) while it opens or closes. Only drawn while the
 * door's state says MOVING; then the block models show just the frame (floor rail, side guide tracks, housing) and
 * this draws the panel from the floor up to the housing, its bottom edge at {@code eased progress * (height - 1/4)} and
 * the texture moving up with it (the slats disappear into the housing like a real roll-up shutter), plus its raised
 * bottom bar. The position comes from the main part's synced {@link WideDoorBlock.DoorEntity} clock (eased in and out),
 * so every player sees the same roll. Each block cell gets its own light. The panel's outer {@link #GUIDE} px run
 * inside the guide tracks, as on the resting models.
 * Textures: the same panel sprite as the resting block models (tools/gen_clean_assets.py, wide_door_panel_WxH) and
 * wide_door_guide for the bottom bar.
 */
public class ShopDoorRenderer implements BlockEntityRenderer<WideDoorBlock.DoorEntity> {
    /** A hair inside the resting panel's faces: no z-fighting in the frames where both are drawn. */
    private static final float INSET = 0.003f, Z0 = 13 / 16f + INSET, Z1 = 1f - INSET, HOUSING = 0.25f;
    /** Width of the panel edge hidden in each side guide track (tools/gen_clean_assets.py GUIDE = 2 px). */
    private static final float GUIDE = 2 / 16f;
    /** The bottom bar: 1.5 px high, sticking out 0.5 px on the inner face (a hair inside the resting model's bar). */
    private static final float BAR_H = 1.5f / 16f - INSET, BAR_Z0 = 12.5f / 16f + INSET;
    private static final ResourceLocation GUIDE_SPRITE = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "block/wide_door_guide");
    /** Ticks the final pose stays drawn after the roll ended, until the chunk mesh shows the resting panel. */
    private static final int REST_GRACE = 3;

    public ShopDoorRenderer(BlockEntityRendererProvider.Context ctx) {}

    public static ResourceLocation panelSprite(WideDoorBlock door) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "block/wide_door_panel_" + door.width() + "x" + door.height());
    }

    private static boolean moving(WideDoorBlock.DoorEntity be) {
        BlockState st = be.getBlockState();
        return st.getBlock() instanceof WideDoorBlock && st.getValue(WideDoorBlock.MOVING);
    }

    /** The panel reaches far outside the main block (up to 5x6): render it even when that block is off screen. */
    @Override
    public boolean shouldRenderOffScreen(WideDoorBlock.DoorEntity be) { return moving(be) || be.drawn; }

    /**
     * NeoForge's per-renderer frustum box (IBlockEntityRendererExtension#getRenderBoundingBox; the NeoForge build compiles
     * this file against it, so this overrides it there):
     * the whole door. Unused on Fabric.
     */
    public AABB getRenderBoundingBox(WideDoorBlock.DoorEntity be) {
        return cullBox(be);
    }

    /** 1.4.0 (O): the same box for the Fabric frustum test (ClientCull). */
    private static AABB cullBox(WideDoorBlock.DoorEntity be) {
        BlockState st = be.getBlockState();
        if (!(st.getBlock() instanceof WideDoorBlock door)) return new AABB(be.getBlockPos());
        return door.box(be.getBlockPos(), st.getValue(DoorBlock.FACING)).inflate(0.5);
    }

    @Override
    public void render(WideDoorBlock.DoorEntity be, float tickDelta, PoseStack m, MultiBufferSource buffers, int light, int overlay) {
        Level level = be.getLevel();
        BlockState st = be.getBlockState();
        if (level == null || !(st.getBlock() instanceof WideDoorBlock door)) return;
        long now = level.getGameTime();
        boolean open = st.getValue(DoorBlock.OPEN);
        if (st.getValue(WideDoorBlock.MOVING)) {
            be.drawn = true;
            be.restTick = Long.MIN_VALUE;
            if (be.target != open) { // the new state arrived before the synced clock: roll from here, the server data corrects it
                be.toggle(now, open);
                be.local = true;
            }
        } else {
            // the roll is over: the block models take the panel back once the section is re-meshed (a frame or two)
            if (!be.drawn) return;
            if (be.restTick == Long.MIN_VALUE) be.restTick = now;
            if (now - be.restTick > REST_GRACE || be.target != open) {
                be.drawn = false;
                be.restTick = Long.MIN_VALUE;
                return;
            }
        }
        if (!ClientCull.visible(be, ShopDoorRenderer::cullBox)) return; // 1.4.0 (O): after the state above, so it stays the same
        int w = door.width(), h = door.height(), hw = door.halfWidth();
        float top = h - HOUSING;
        float yb = be.easedProgress(now, tickDelta) * top;
        if (yb >= top - 1e-4f) return;
        var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        TextureAtlasSprite sp = atlas.apply(panelSprite(door)), gs = atlas.apply(GUIDE_SPRITE);
        VertexConsumer vc = buffers.getBuffer(dev.masterball.api.client.RenderTypeCache.entityCutout(InventoryMenu.BLOCK_ATLAS));
        Direction facing = st.getValue(DoorBlock.FACING), side = WideDoorBlock.side(facing);
        BlockPos main = be.getBlockPos();
        m.pushPose();
        // the models face north at y = 0 (blockstate "y" rotation); local +X is the door's side direction
        m.translate(0.5, 0, 0.5);
        m.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        m.translate(-0.5, 0, -0.5);
        PoseStack.Pose pose = m.last();
        // the panel's end faces (inside the guide tracks) use the frame column at the texture's left edge
        float edgeU = 3f / (16 * w), xl = -hw + GUIDE, xr = hw + 1 - GUIDE, ybf = yb + INSET;
        for (int o = -hw; o <= hw; o++) {
            float x0 = o == -hw ? xl : o, x1 = o == hw ? xr : o + 1;
            float u0 = sp.getU((x0 + hw) / w), u1 = sp.getU((x1 + hw) / w);
            for (int r = 0; r < h; r++) {
                float y0 = Math.max(r, yb), y1 = Math.min(r + 1, top);
                if (y1 <= y0) continue;
                int lc = LevelRenderer.getLightColor(level, main.relative(side, o).above(r));
                // texture fraction from the top: the panel's bottom edge always shows the texture's bottom row
                float v0 = sp.getV((h - (y1 - yb)) / h), v1 = sp.getV((h - (y0 - yb)) / h);
                // outside (south in model space) and inside (north) faces
                quad(vc, pose, x0, y0, Z1, x1, y0, Z1, x1, y1, Z1, x0, y1, Z1, u0, v1, u1, v1, u1, v0, u0, v0, 0, 0, 1, lc, overlay);
                quad(vc, pose, x0, y0, Z0, x1, y0, Z0, x1, y1, Z0, x0, y1, Z0, u0, v1, u1, v1, u1, v0, u0, v0, 0, 0, -1, lc, overlay);
                if (o == -hw || o == hw) { // the two ends of the panel
                    float x = o == -hw ? xl : xr, nx = o == -hw ? -1 : 1;
                    float e0 = sp.getU(0), e1 = sp.getU(edgeU);
                    quad(vc, pose, x, y0, Z0, x, y0, Z1, x, y1, Z1, x, y1, Z0, e0, v1, e1, v1, e1, v0, e0, v0, nx, 0, 0, lc, overlay);
                }
            }
            // the bottom edge of the panel (its lowest frame row)
            int lb = LevelRenderer.getLightColor(level, main.relative(side, o).above(Math.min(h - 1, (int) yb)));
            float b0 = sp.getV(1 - 1f / (16 * h)), b1 = sp.getV(1);
            quad(vc, pose, x0, ybf, Z0, x1, ybf, Z0, x1, ybf, Z1, x0, ybf, Z1, u0, b0, u1, b0, u1, b1, u0, b1, 0, -1, 0, lb, overlay);
            // the raised bottom bar (its inner lip; the outer face is the panel's own bottom frame row)
            float bt = Math.min(ybf + BAR_H, top);
            if (bt > ybf) {
                float gu0 = gs.getU(0), gu1 = gs.getU(1), gv0 = gs.getV(0), gv1 = gs.getV(1.5f / 16f);
                quad(vc, pose, x0, ybf, BAR_Z0, x1, ybf, BAR_Z0, x1, bt, BAR_Z0, x0, bt, BAR_Z0, gu0, gv1, gu1, gv1, gu1, gv0, gu0, gv0, 0, 0, -1, lb, overlay);
                quad(vc, pose, x0, bt, BAR_Z0, x1, bt, BAR_Z0, x1, bt, Z0, x0, bt, Z0, gu0, gv0, gu1, gv0, gu1, gv1, gu0, gv1, 0, 1, 0, lb, overlay);
                quad(vc, pose, x0, ybf, BAR_Z0, x1, ybf, BAR_Z0, x1, ybf, Z0, x0, ybf, Z0, gu0, gv0, gu1, gv0, gu1, gv1, gu0, gv1, 0, -1, 0, lb, overlay);
            }
        }
        m.popPose();
    }

    /** One quad a-b-c-d with per-corner UVs, wound so it faces the given normal (entity render types cull back faces). */
    private static void quad(VertexConsumer vc, PoseStack.Pose e, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float ua, float va, float ub, float vb, float uc, float vcc, float ud, float vd,
                             float nx, float ny, float nz, int light, int overlay) {
        Matrix4f mat = e.pose();
        float e1x = bx - ax, e1y = by - ay, e1z = bz - az, e2x = cx - ax, e2y = cy - ay, e2z = cz - az;
        float gx = e1y * e2z - e1z * e2y, gy = e1z * e2x - e1x * e2z, gz = e1x * e2y - e1y * e2x;
        int ov = OverlayTexture.NO_OVERLAY;
        if (gx * nx + gy * ny + gz * nz >= 0) {
            vertex(vc, mat, e, ax, ay, az, ua, va, nx, ny, nz, light, ov);
            vertex(vc, mat, e, bx, by, bz, ub, vb, nx, ny, nz, light, ov);
            vertex(vc, mat, e, cx, cy, cz, uc, vcc, nx, ny, nz, light, ov);
            vertex(vc, mat, e, dx, dy, dz, ud, vd, nx, ny, nz, light, ov);
        } else {
            vertex(vc, mat, e, dx, dy, dz, ud, vd, nx, ny, nz, light, ov);
            vertex(vc, mat, e, cx, cy, cz, uc, vcc, nx, ny, nz, light, ov);
            vertex(vc, mat, e, bx, by, bz, ub, vb, nx, ny, nz, light, ov);
            vertex(vc, mat, e, ax, ay, az, ua, va, nx, ny, nz, light, ov);
        }
    }

    private static void vertex(VertexConsumer vc, Matrix4f mat, PoseStack.Pose e, float x, float y, float z, float u, float v,
                               float nx, float ny, float nz, int light, int overlay) {
        vc.addVertex(mat, x, y, z).setColor(255, 255, 255, 255).setUv(u, v).setOverlay(overlay).setLight(light).setNormal(e, nx, ny, nz);
    }
}
