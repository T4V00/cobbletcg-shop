package dev.tcgshop.poster.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.tcgshop.client.render.ClientCull;
import dev.tcgshop.client.render.ShopRenderers;
import dev.tcgshop.compat.client.CobblemonModelRender;
import dev.tcgshop.poster.PosterBlockEntity;
import dev.tcgshop.poster.PosterData;
import dev.tcgshop.poster.PosterServer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 2.0.0: draws a whole poster from its master block entity (parts are invisible). Layers on the wall plane (local
 * frame of the facing, viewer at -Z): optional canvas backing / banner rod, background (shape-clipped fan, generated
 * or player PNG), the art (pack art; a baked Cobblemon portrait from {@link PosterAtlas}, or the live model within 8
 * blocks, at most {@link #LIVE_PER_FRAME} per frame and never with a shader pack; a player PNG; a silhouette + dex
 * plate as fallback), the frame ring and the holo shimmer.
 * <p>
 * Shapes are static unit polygons (no per-frame allocation); clipping = drawing the polygon as a fan with UVs taken
 * from the positions. Culled first with {@link ClientCull} on a box that covers the largest size (3x3).
 */
public class PosterRenderer implements BlockEntityRenderer<PosterBlockEntity> {
    static final float Z = 0.93f, MARGIN = 0.04f, FRAME = 0.045f;
    static final int FULL = 0xF000F0, LIVE_PER_FRAME = 3;
    static final float LIVE_DIST_SQ = 8 * 8, PLATE_DIST_SQ = 24 * 24;
    /** Pack art aspect (width / height) of the pre-2.0 poster: 0.52 x 0.92. */
    static final float PACK_ASPECT = 0.52f / 0.92f, CARD_ASPECT = 63f / 88f;

    /** Live models drawn this frame (reset by PosterClient after the entity pass). */
    static int liveBudget = LIVE_PER_FRAME;
    /** Bumped when species data may have changed (join, species sync): keys are rebuilt. */
    static int epoch;

    // unit polygons: x 0..1 = viewer's left -> right, y 0..1 = bottom -> top; [0], [1] = fan centre
    static final float[] RECT = rect(0f), ROUNDED = rect(0.1f), CARD = rect(0.07f), CIRCLE = circle(), BANNER = banner();

    private static final Map<String, RenderType> PACK_TYPES = new HashMap<>();
    // per-call geometry of the content box (render thread only)
    private static float cx0, cy0, cx1, cy1;

    public PosterRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public boolean shouldRenderOffScreen(PosterBlockEntity be) { return true; }

    /** NeoForge per-renderer frustum box (IBlockEntityRendererExtension#getRenderBoundingBox); unused on Fabric. */
    public AABB getRenderBoundingBox(PosterBlockEntity be) { return box(be); }

    /** Everything a poster of any size (up to 3x3) may draw, so the box never depends on the data. */
    public static AABB box(PosterBlockEntity be) {
        BlockPos m = be.getBlockPos();
        BlockState st = be.getBlockState();
        if (!st.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return new AABB(m).inflate(0.5);
        BlockPos far = PosterServer.cell(m, st.getValue(BlockStateProperties.HORIZONTAL_FACING), PosterData.MAX_SIZE - 1, PosterData.MAX_SIZE - 1);
        return new AABB(Vec3.atLowerCornerOf(m), Vec3.atLowerCornerOf(far).add(1, 1, 1)).inflate(0.5);
    }

    @Override
    public void render(PosterBlockEntity be, float pt, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        BlockState st = be.getBlockState();
        if (!st.hasProperty(BlockStateProperties.HORIZONTAL_FACING) || !ClientCull.visible(be, PosterRenderer::box)) return;
        PosterData d = be.data;
        Minecraft mc = Minecraft.getInstance();
        float now = (be.getLevel() == null ? 0 : be.getLevel().getGameTime()) + pt;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        BlockPos p = be.getBlockPos();
        double dx = cam.x - (p.getX() + 0.5), dy = cam.y - (p.getY() + 0.5), dz = cam.z - (p.getZ() + 0.5);
        double dist2 = dx * dx + dy * dy + dz * dz;
        m.pushPose();
        rotateToFacing(m, st.getValue(BlockStateProperties.HORIZONTAL_FACING));
        boolean cutout = d.type.equals("cutout");
        float[] poly = polygon(d);
        layout(d, poly);
        PoseStack.Pose e = m.last();
        // canvas backing / banner rod
        if (d.type.equals("canvas")) canvas(vcp, e, light);
        else if (d.type.equals("banner")) rod(vcp, e, light);
        // background
        if (!cutout) {
            RenderType bt = PosterBackgrounds.type(d.bg);
            if (bt != null) fan(vcp.getBuffer(bt), e, poly, Z, 0xFFFFFFFF, light, 0f, 0f, 1f, 1f, cx0, cy0, cx1, cy1);
        }
        // art
        art(be, d, m, vcp, light, pt, dist2, cutout);
        // frame + holo
        if (!cutout && !d.frame.equals("none")) frame(vcp, m.last(), poly, d.frame, now, light);
        if (d.type.equals("holo")) holo(vcp.getBuffer(PosterBackgrounds.glow()), m.last(), poly, now);
        m.popPose();
    }

    // ------------------------------------------------------------------ layout

    private static float[] polygon(PosterData d) {
        if (d.kind.equals("pack") && d.shape.equals("circle")) return ROUNDED; // pack art is not square
        return switch (d.shape) {
            case "rounded" -> ROUNDED;
            case "circle" -> CIRCLE;
            case "card" -> CARD;
            case "banner" -> BANNER;
            default -> RECT;
        };
    }

    /** The content box in local coordinates (the poster area is x 1-W..1, y 0..H; the viewer's right is -X). */
    private static void layout(PosterData d, float[] poly) {
        float m = d.type.equals("cutout") ? 0.01f : MARGIN;
        float ax0 = 1 - d.w + m, ax1 = 1 - m, ay0 = m, ay1 = d.h - m;
        float aw = ax1 - ax0, ah = ay1 - ay0;
        float aspect = 0;
        if (d.kind.equals("pack")) aspect = PACK_ASPECT;
        else if (poly == CIRCLE) aspect = 1f;
        else if (poly == CARD) aspect = CARD_ASPECT;
        if (aspect > 0) {
            float w = aw, h = aw / aspect;
            if (h > ah) {
                h = ah;
                w = ah * aspect;
            }
            float mx = (ax0 + ax1) / 2, my = (ay0 + ay1) / 2;
            ax0 = mx - w / 2;
            ax1 = mx + w / 2;
            ay0 = my - h / 2;
            ay1 = my + h / 2;
        }
        cx0 = ax0;
        cx1 = ax1;
        cy0 = ay0;
        cy1 = ay1;
    }

    // ------------------------------------------------------------------ art

    private void art(PosterBlockEntity be, PosterData d, PoseStack m, MultiBufferSource vcp, int light, float pt, double dist2, boolean cutout) {
        float z = cutout ? Z - 0.05f : Z - 0.002f;
        PoseStack.Pose e = m.last();
        if (d.kind.equals("pack")) {
            fan(vcp.getBuffer(packType(d.set)), e, polygon(d), z, 0xFFFFFFFF, light, 0f, 0f, 1f, 1f, cx0, cy0, cx1, cy1);
            return;
        }
        // portrait square: centred (banner: top part, above the notch)
        float cw = cx1 - cx0, ch = cy1 - cy0;
        boolean banner = polygon(d) == BANNER;
        float s = Math.min(cw, banner ? ch * 0.78f : ch);
        float px0 = (cx0 + cx1) / 2 - s / 2, py0 = banner ? cy1 - s : (cy0 + cy1) / 2 - s / 2;
        if (d.kind.equals("png")) {
            PosterImages.Img img = PosterImages.get(PosterImages.ART, d.png);
            if (img != null) {
                float w = cw, h = cw / img.aspect();
                if (h > ch) {
                    h = ch;
                    w = ch * img.aspect();
                }
                float qx = (cx0 + cx1) / 2 - w / 2, qy = (cy0 + cy1) / 2 - h / 2;
                fan(vcp.getBuffer(img.cutout()), e, RECT, z, 0xFFFFFFFF, light, 0f, 0f, 1f, 1f, qx, qy, qx + w, qy + h);
                return;
            }
            if (!PosterImages.missing(PosterImages.ART, d.png)) return; // still loading
        }
        keys(be, d);
        boolean model = d.kind.equals("mon") && be.renderHasModel;
        if (model && dist2 < LIVE_DIST_SQ && liveBudget > 0 && !PosterClient.shaderPack()) {
            liveBudget--;
            m.pushPose();
            m.translate((px0 + px0 + s) / 2, py0 + s / 2, z - 0.12f);
            boolean drawn = CobblemonModelRender.drawWorld(m, vcp, d.species, be.renderAspects, s, d.yaw, pt, light);
            m.popPose();
            if (drawn) return;
        }
        String key = model && !PosterAtlas.failed(be.renderKey) ? be.renderKey : be.renderAlt;
        int slot = PosterAtlas.slot(key);
        RenderType at = PosterAtlas.renderType();
        if (slot < 0 || at == null) {
            if (key == be.renderKey) PosterAtlas.request(key, d.species, be.renderAspects, d.yaw, false);
            else PosterAtlas.request(key, d.kind.equals("png") ? "png:" + d.png : d.species, Set.of(), 0, true);
            return;
        }
        float u0 = PosterAtlas.u0(slot), v0 = PosterAtlas.v0(slot);
        float[] poly = polygon(d) == CIRCLE ? CIRCLE : RECT;
        fan(vcp.getBuffer(at), e, poly, z, 0xFFFFFFFF, light, u0, v0, u0 + PosterAtlas.UV, v0 + PosterAtlas.UV, px0, py0, px0 + s, py0 + s);
        if (key == be.renderAlt && dist2 < PLATE_DIST_SQ) plate(be, d, m, vcp, light, (px0 + px0 + s) / 2, py0, s, z - 0.003f);
    }

    /** Builds the cached atlas keys of a poster (once per data change / species epoch). */
    private static void keys(PosterBlockEntity be, PosterData d) {
        if (be.renderKeyVersion == be.renderVersion && be.renderKeyEpoch == epoch) return;
        be.renderKeyVersion = be.renderVersion;
        be.renderKeyEpoch = epoch;
        Set<String> aspects = new TreeSet<>(d.aspects);
        be.renderAspects = Set.copyOf(aspects);
        be.renderHasModel = d.kind.equals("mon") && CobblemonModelRender.hasModel(d.species);
        be.renderKey = "m|" + d.species + "|" + String.join(",", aspects) + "|" + d.yaw;
        be.renderAlt = "s|" + (d.kind.equals("png") ? "png:" + d.png : d.species);
        be.renderPlate = null;
    }

    /** "#025 Pikachu" under a silhouette (the name of the PNG file for a missing picture). */
    private static void plate(PosterBlockEntity be, PosterData d, PoseStack m, MultiBufferSource vcp, int light, float x, float y, float s, float z) {
        Font font = Minecraft.getInstance().font;
        if (be.renderPlate == null) {
            Component c;
            if (d.kind.equals("png")) c = Component.literal(d.png);
            else {
                int dex = CobblemonModelRender.dex(d.species);
                c = dex > 0 ? Component.literal(String.format(java.util.Locale.ROOT, "#%03d ", dex)).append(CobblemonModelRender.name(d.species))
                        : CobblemonModelRender.name(d.species);
            }
            be.renderPlate = c;
            be.renderPlateWidth = font.width(c);
        }
        Component c = (Component) be.renderPlate;
        float scale = Math.min(0.012f, s * 0.9f / Math.max(1, be.renderPlateWidth));
        PoseStack.Pose e = m.last();
        float pw = be.renderPlateWidth * scale / 2 + 0.03f;
        quad(vcp.getBuffer(PosterBackgrounds.white()), e, x - pw, y + 0.02f, x + pw, y + 0.02f + 10 * scale + 0.02f, z + 0.001f, 0xFF1E2233, light, 0, 0, 1, 1);
        m.pushPose();
        m.translate(x, y + 0.03f + 9 * scale, z);
        m.scale(-scale, -scale, scale);
        Matrix4f mat = m.last().pose();
        font.drawInBatch(c, -be.renderPlateWidth / 2f, 0, 0xFFF2EEE6, false, mat, vcp, Font.DisplayMode.POLYGON_OFFSET, 0, light);
        m.popPose();
    }

    private static RenderType packType(String set) {
        RenderType t = PACK_TYPES.get(set);
        if (t == null) {
            t = dev.masterball.api.client.RenderTypeCache.entityCutoutNoCull(ShopRenderers.packTextureForSet(set));
            if (PACK_TYPES.size() > 256) PACK_TYPES.clear();
            PACK_TYPES.put(set, t);
        }
        return t;
    }

    /** Disconnect: forget cached render types. */
    static void clearCaches() {
        PACK_TYPES.clear();
        epoch++;
    }

    // ------------------------------------------------------------------ frame, backing, holo

    private static void frame(MultiBufferSource vcp, PoseStack.Pose e, float[] poly, String frame, float now, int light) {
        boolean bright = frame.equals("neon") || frame.equals("holo");
        VertexConsumer vc = vcp.getBuffer(PosterBackgrounds.white());
        int n = poly.length / 2 - 1;
        float z = Z - 0.004f;
        for (int i = 0; i < n; i++) {
            int a = 2 + 2 * i, b = 2 + 2 * ((i + 1) % n);
            int col = frameColor(frame, i, n, (poly[a + 1] + poly[b + 1]) / 2, now);
            ring(vc, e, poly, a, b, 0f, FRAME, z, col, bright ? FULL : light);
        }
        if (frame.equals("neon")) { // soft halo outside the tube
            VertexConsumer g = vcp.getBuffer(PosterBackgrounds.glow());
            for (int i = 0; i < n; i++) {
                int a = 2 + 2 * i, b = 2 + 2 * ((i + 1) % n);
                int col = frameColor(frame, i, n, 0.5f, now) & 0x00FFFFFF | 0x50000000;
                ring(g, e, poly, a, b, FRAME, FRAME * 2.2f, z + 0.001f, col, FULL);
            }
        }
    }

    private static int frameColor(String frame, int i, int n, float midY, float now) {
        return switch (frame) {
            case "wood" -> (i & 1) == 0 ? 0xFF7A5230 : 0xFF6B4628;
            case "gold" -> (i & 1) == 0 ? 0xFFE2B33C : 0xFFD4A22E;
            case "pokeball" -> midY > 0.54f ? 0xFFE03A3A : midY < 0.46f ? 0xFFF2F2F2 : 0xFF1A1A1A;
            case "neon" -> 0xFF000000 | Mth.hsvToRgb(((i / (float) n) + now * 0.01f) % 1f, 0.85f, 1f);
            case "holo" -> 0xFF000000 | Mth.hsvToRgb(((i / (float) n) * 2f + now * 0.015f) % 1f, 0.35f, 1f);
            default -> 0xFFFFFFFF;
        };
    }

    /** One segment of a ring between the content polygon grown by {@code in} and by {@code out}. */
    private static void ring(VertexConsumer vc, PoseStack.Pose e, float[] poly, int a, int b, float in, float out, float z, int col, int light) {
        float ax = mapX(poly[a], in), ay = mapY(poly[a + 1], in), bx = mapX(poly[b], in), by = mapY(poly[b + 1], in);
        float ox = mapX(poly[a], out), oy = mapY(poly[a + 1], out), qx = mapX(poly[b], out), qy = mapY(poly[b + 1], out);
        vert(vc, e, ax, ay, z, col, 0, 0, light);
        vert(vc, e, bx, by, z, col, 1, 0, light);
        vert(vc, e, qx, qy, z, col, 1, 1, light);
        vert(vc, e, ox, oy, z, col, 0, 1, light);
    }

    private static float mapX(float ux, float grow) {
        return cx1 + grow - ux * (cx1 - cx0 + 2 * grow); // u = 0 at the viewer's left (+X)
    }

    private static float mapY(float uy, float grow) {
        return cy0 - grow + uy * (cy1 - cy0 + 2 * grow);
    }

    private static void canvas(MultiBufferSource vcp, PoseStack.Pose e, int light) {
        VertexConsumer vc = vcp.getBuffer(PosterBackgrounds.white());
        float z1 = 0.995f;
        int side = 0xFFE9E1CF;
        // left, right, top and bottom sides of the stretched canvas (seen from the room)
        vert(vc, e, cx1, cy0, Z, side, 0, 0, light); vert(vc, e, cx1, cy1, Z, side, 0, 1, light);
        vert(vc, e, cx1, cy1, z1, side, 1, 1, light); vert(vc, e, cx1, cy0, z1, side, 1, 0, light);
        vert(vc, e, cx0, cy0, Z, side, 0, 0, light); vert(vc, e, cx0, cy1, Z, side, 0, 1, light);
        vert(vc, e, cx0, cy1, z1, side, 1, 1, light); vert(vc, e, cx0, cy0, z1, side, 1, 0, light);
        vert(vc, e, cx0, cy1, Z, side, 0, 0, light); vert(vc, e, cx1, cy1, Z, side, 0, 1, light);
        vert(vc, e, cx1, cy1, z1, side, 1, 1, light); vert(vc, e, cx0, cy1, z1, side, 1, 0, light);
        vert(vc, e, cx0, cy0, Z, side, 0, 0, light); vert(vc, e, cx1, cy0, Z, side, 0, 1, light);
        vert(vc, e, cx1, cy0, z1, side, 1, 1, light); vert(vc, e, cx0, cy0, z1, side, 1, 0, light);
        quad(vc, e, cx0, cy0, cx1, cy1, Z + 0.001f, 0xFFF4EFE4, light, 0, 0, 1, 1); // the canvas itself under a transparent background
    }

    private static void rod(MultiBufferSource vcp, PoseStack.Pose e, int light) {
        VertexConsumer vc = vcp.getBuffer(PosterBackgrounds.white());
        float x0 = cx0 - 0.06f, x1 = cx1 + 0.06f, y0 = cy1 + 0.005f, y1 = cy1 + 0.055f, z0 = Z - 0.04f;
        quad(vc, e, x0, y0, x1, y1, z0, 0xFF5A3A22, light, 0, 0, 1, 1); // front
        int top = 0xFF6E4A2C;
        vert(vc, e, x0, y1, z0, top, 0, 0, light); vert(vc, e, x1, y1, z0, top, 1, 0, light);
        vert(vc, e, x1, y1, Z, top, 1, 1, light); vert(vc, e, x0, y1, Z, top, 0, 1, light);
        // the two cords up to the wall hook
        float mx = (cx0 + cx1) / 2;
        quad(vc, e, mx - 0.006f, y1, mx + 0.006f, y1 + 0.12f, Z - 0.01f, 0xFF2A1E14, light, 0, 0, 1, 1);
    }

    private static void holo(VertexConsumer vc, PoseStack.Pose e, float[] poly, float now) {
        int n = poly.length / 2 - 1;
        float z = Z - 0.006f, sweep = (now * 0.02f) % 2f - 0.5f;
        int cc = holoColor(poly[0], poly[1], sweep);
        for (int i = 0; i < n; i++) {
            int a = 2 + 2 * i, b = 2 + 2 * ((i + 1) % n);
            vert(vc, e, mapX(poly[0], 0), mapY(poly[1], 0), z, cc, 0, 0, FULL);
            vert(vc, e, mapX(poly[a], 0), mapY(poly[a + 1], 0), z, holoColor(poly[a], poly[a + 1], sweep), 0, 0, FULL);
            vert(vc, e, mapX(poly[b], 0), mapY(poly[b + 1], 0), z, holoColor(poly[b], poly[b + 1], sweep), 0, 0, FULL);
            vert(vc, e, mapX(poly[b], 0), mapY(poly[b + 1], 0), z, holoColor(poly[b], poly[b + 1], sweep), 0, 0, FULL);
        }
    }

    /** Rainbow tint, brighter along a moving diagonal band. */
    private static int holoColor(float ux, float uy, float sweep) {
        float t = ux * 0.6f + uy * 0.4f;
        float band = Math.max(0f, 1f - Math.abs(t - sweep) * 4f);
        int a = (int) (40 + 70 * band);
        return (a << 24) | Mth.hsvToRgb((t * 1.5f + sweep * 0.3f + 1f) % 1f, 0.45f, 1f);
    }

    // ------------------------------------------------------------------ primitives

    /** Fan of a unit polygon mapped to the box (x0, y0)-(x1, y1); UVs from the unit positions inside (u0, v0)-(u1, v1). */
    private static void fan(VertexConsumer vc, PoseStack.Pose e, float[] poly, float z, int col, int light, float u0, float v0, float u1, float v1,
                            float x0, float y0, float x1, float y1) {
        int n = poly.length / 2 - 1;
        float du = u1 - u0, dv = v1 - v0, w = x1 - x0, h = y1 - y0;
        float cx = x1 - poly[0] * w, cy = y0 + poly[1] * h, cu = u0 + poly[0] * du, cv = v0 + (1 - poly[1]) * dv;
        for (int i = 0; i < n; i++) {
            int a = 2 + 2 * i, b = 2 + 2 * ((i + 1) % n);
            vert(vc, e, cx, cy, z, col, cu, cv, light);
            vert(vc, e, x1 - poly[a] * w, y0 + poly[a + 1] * h, z, col, u0 + poly[a] * du, v0 + (1 - poly[a + 1]) * dv, light);
            vert(vc, e, x1 - poly[b] * w, y0 + poly[b + 1] * h, z, col, u0 + poly[b] * du, v0 + (1 - poly[b + 1]) * dv, light);
            vert(vc, e, x1 - poly[b] * w, y0 + poly[b + 1] * h, z, col, u0 + poly[b] * du, v0 + (1 - poly[b + 1]) * dv, light);
        }
    }

    /** Axis-aligned quad at z (x0 &lt; x1 in local coordinates). */
    private static void quad(VertexConsumer vc, PoseStack.Pose e, float x0, float y0, float x1, float y1, float z, int col, int light,
                             float u0, float v0, float u1, float v1) {
        vert(vc, e, x1, y0, z, col, u0, v1, light);
        vert(vc, e, x1, y1, z, col, u0, v0, light);
        vert(vc, e, x0, y1, z, col, u1, v0, light);
        vert(vc, e, x0, y0, z, col, u1, v1, light);
    }

    private static void vert(VertexConsumer vc, PoseStack.Pose e, float x, float y, float z, int argb, float u, float v, int light) {
        vc.addVertex(e.pose(), x, y, z).setColor(argb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(e, 0, 0, -1);
    }

    private static void rotateToFacing(PoseStack m, Direction facing) {
        m.translate(0.5, 0, 0.5);
        float deg = switch (facing) {
            case SOUTH -> 180;
            case WEST -> 90;
            case EAST -> -90;
            default -> 0;
        };
        m.mulPose(Axis.YP.rotationDegrees(deg));
        m.translate(-0.5, 0, -0.5);
    }

    // ------------------------------------------------------------------ unit polygons

    /** Rounded rectangle (r = 0: plain), boundary sampled densely so per-segment frame colours look right. */
    private static float[] rect(float r) {
        List<float[]> pts = new java.util.ArrayList<>();
        if (r <= 0) {
            int k = 10;
            for (int i = 0; i < k; i++) pts.add(new float[]{i / (float) k, 1f});
            for (int i = 0; i < k; i++) pts.add(new float[]{1f, 1f - i / (float) k});
            for (int i = 0; i < k; i++) pts.add(new float[]{1f - i / (float) k, 0f});
            for (int i = 0; i < k; i++) pts.add(new float[]{0f, i / (float) k});
        } else {
            float[][] c = {{1 - r, 1 - r, 0f}, {1 - r, r, -90f}, {r, r, -180f}, {r, 1 - r, -270f}}; // TR, BR, BL, TL (clockwise)
            for (float[] cc : c)
                for (int i = 0; i <= 6; i++) {
                    double a = Math.toRadians(90 + cc[2] - i * 15);
                    pts.add(new float[]{cc[0] + (float) Math.cos(a) * r, cc[1] + (float) Math.sin(a) * r});
                }
        }
        return pack(0.5f, 0.5f, pts);
    }

    private static float[] circle() {
        List<float[]> pts = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) {
            double a = Math.toRadians(90 - i * 9);
            pts.add(new float[]{0.5f + 0.5f * (float) Math.cos(a), 0.5f + 0.5f * (float) Math.sin(a)});
        }
        return pack(0.5f, 0.5f, pts);
    }

    private static float[] banner() {
        List<float[]> pts = new java.util.ArrayList<>();
        int k = 10;
        for (int i = 0; i < k; i++) pts.add(new float[]{i / (float) k, 1f});
        for (int i = 0; i < k; i++) pts.add(new float[]{1f, 1f - i / (float) k});
        for (int i = 0; i < 5; i++) pts.add(new float[]{1f - i * 0.1f, i * 0.04f}); // right half of the notch
        for (int i = 0; i < 5; i++) pts.add(new float[]{0.5f - i * 0.1f, 0.2f - i * 0.04f}); // left half
        for (int i = 0; i < k; i++) pts.add(new float[]{0f, i / (float) k});
        return pack(0.5f, 0.6f, pts);
    }

    private static float[] pack(float cx, float cy, List<float[]> pts) {
        float[] out = new float[2 + pts.size() * 2];
        out[0] = cx;
        out[1] = cy;
        for (int i = 0; i < pts.size(); i++) {
            out[2 + 2 * i] = pts.get(i)[0];
            out[3 + 2 * i] = pts.get(i)[1];
        }
        return out;
    }
}
