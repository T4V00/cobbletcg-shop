package dev.tcgshop.client.binder;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * 1.4.0 (O, A1-02): the Personal Binder's static cover patterns and background scenes, baked once into an offscreen
 * texture at framebuffer resolution and blitted every frame, instead of thousands of 1-2 px fills per frame.
 * <p>
 * Identical pixels: the bake runs the very same StylePainter code into a target of exactly w x h GUI pixels times the GUI
 * scale, with the same projection depth, the same render types and blending, and a pure translation (integer device
 * pixels), so every fill lands on the same pixels with the same colors. Every baked style starts with a fully opaque
 * gradient (all palettes and the static scenes are alpha FF), so what was under it never shows through and the target's
 * color AND alpha equal what the live path leaves in the main framebuffer. The blit copies those texels 1:1 (nearest
 * filter, blending off) with the GUI depth test, like the GUI fills it replaces.
 * <p>
 * Only used when it can be exact: integer GUI scale, a pose that is a pure translation with no x / y offset, and no
 * scissor active (the live pattern scissor is replaced by the target's own bounds). Otherwise, or if anything fails
 * (baking is then off for the session), the caller draws live as before. Animated styles always draw live. The targets
 * are keyed on everything the pixels depend on (style, palette, position, size, GUI scale) and freed by {@link #clear}
 * (screen closed or resized) or when replaced.
 */
public final class StyleBake {
    private StyleBake() {}

    private static final Set<String> STATIC_PATTERNS = Set.of("dots", "pokeballs", "lightning", "leaves", "scales", "paws", "diamonds", "crystals");
    private static final Set<String> STATIC_BACKGROUNDS = Set.of("meadow", "berry_grove", "ancient_ruins");
    /** Previews of the customize panel (many small targets) are capped; past it they draw live. */
    private static final int MAX_TARGETS = 48;

    private static final Map<String, TextureTarget> TARGETS = new HashMap<>();
    /** Slot -> key currently baked for it ("cover@x,y" / "bg" ...), so a replaced bake frees the old target. */
    private static final Map<String, String> SLOT_KEY = new HashMap<>();
    private static boolean failed;

    public static boolean staticPattern(String id) { return STATIC_PATTERNS.contains(id); }

    public static boolean staticBackground(String id) { return STATIC_BACKGROUNDS.contains(id); }

    /** Cover (palette gradient + static pattern). False: draw it live. */
    public static boolean cover(GuiGraphics ctx, String palette, String pattern, int x, int y, int w, int h) {
        String slot = "cover@" + x + "," + y + "," + w + "," + h;
        return draw(ctx, slot, "cover|" + palette + "|" + pattern, x, y, w, h, g -> {
            StylePainter.coverBase(g, palette, x, y, w, h);
            StylePainter.pattern(g, pattern, x, y, w, h, 0);
        });
    }

    /** Static background scene. False: draw it live. */
    public static boolean background(GuiGraphics ctx, String id, int x, int y, int w, int h) {
        String slot = "bg@" + x + "," + y + "," + w + "," + h;
        return draw(ctx, slot, "bg|" + id, x, y, w, h, g -> StylePainter.backgroundLive(g, id, x, y, w, h, 0));
    }

    /**
     * 1.5.0: the static layer of a phone wallpaper ({@code style} names the design and its colour), drawn by
     * {@code painter} at the same GUI coordinates; it must start with an opaque fill of the whole rectangle, like the
     * binder styles. One slot: a new size or position replaces the old target. False: draw it live.
     */
    public static boolean wallpaper(GuiGraphics ctx, String style, int x, int y, int w, int h, Consumer<GuiGraphics> painter) {
        return draw(ctx, "wallpaper", "wp|" + style, x, y, w, h, painter);
    }

    /** Frees every baked texture (screen closed, resized or GUI scale changed). */
    public static void clear() {
        for (TextureTarget t : TARGETS.values()) {
            try { t.destroyBuffers(); } catch (RuntimeException ignored) {}
        }
        TARGETS.clear();
        SLOT_KEY.clear();
    }

    private static boolean draw(GuiGraphics ctx, String slot, String style, int x, int y, int w, int h, Consumer<GuiGraphics> painter) {
        if (failed || w <= 0 || h <= 0) return false;
        Minecraft mc = Minecraft.getInstance();
        Window win = mc.getWindow();
        double scale = win.getGuiScale();
        if (scale <= 0 || scale != Math.rint(scale)) return false;
        Matrix4f pose = ctx.pose().last().pose();
        // pure translation without x / y offset (z is fine: the blit uses the same pose)
        if (pose.m00() != 1f || pose.m11() != 1f || pose.m22() != 1f || pose.m01() != 0f || pose.m02() != 0f || pose.m10() != 0f
                || pose.m12() != 0f || pose.m20() != 0f || pose.m21() != 0f || pose.m03() != 0f || pose.m13() != 0f || pose.m23() != 0f
                || pose.m30() != 0f || pose.m31() != 0f || pose.m33() != 1f) return false;
        if (GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)) return false;
        int s = (int) scale;
        String key = style + "|" + x + "," + y + "," + w + "," + h + "|" + s;
        TextureTarget target = TARGETS.get(key);
        try {
            if (target == null) {
                String old = SLOT_KEY.remove(slot);
                if (old != null) {
                    TextureTarget o = TARGETS.remove(old);
                    if (o != null) o.destroyBuffers();
                }
                if (TARGETS.size() >= MAX_TARGETS) return false;
                target = bake(ctx, mc, w, h, s, x, y, painter);
                TARGETS.put(key, target);
                SLOT_KEY.put(slot, key);
            }
            blit(ctx, target, x, y, w, h);
            return true;
        } catch (RuntimeException e) {
            failed = true;
            dev.tcgshop.TcgShop.LOGGER.warn("Binder style baking disabled (drawing live instead)", e);
            mc.getMainRenderTarget().bindWrite(true);
            return false;
        }
    }

    private static TextureTarget bake(GuiGraphics ctx, Minecraft mc, int w, int h, int scale, int x, int y, Consumer<GuiGraphics> painter) {
        ctx.flush(); // what was batched so far belongs to the main framebuffer
        TextureTarget t = new TextureTarget(w * scale, h * scale, true, Minecraft.ON_OSX);
        Matrix4f prevProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting prevSort = RenderSystem.getVertexSorting();
        try {
            t.setClearColor(0f, 0f, 0f, 0f);
            t.clear(Minecraft.ON_OSX);
            t.bindWrite(true);
            // the GUI projection of a w x h screen (same depth range as GameRenderer's), drawn at the same GUI coordinates
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0f, w, h, 0f, 1000f, 21000f), VertexSorting.ORTHOGRAPHIC_Z);
            GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            g.pose().translate(-x, -y, 0);
            painter.accept(g);
            g.flush();
        } catch (RuntimeException e) {
            t.destroyBuffers();
            throw e;
        } finally {
            RenderSystem.setProjectionMatrix(prevProj, prevSort);
            mc.getMainRenderTarget().bindWrite(true);
        }
        return t;
    }

    private static void blit(GuiGraphics ctx, TextureTarget t, int x, int y, int w, int h) {
        ctx.flush(); // keep the order: what was drawn before (shadows, backgrounds) goes under
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND), depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        RenderSystem.setShaderTexture(0, t.getColorTextureId());
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend(); // copy the baked color and alpha as they are
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        Matrix4f m = ctx.pose().last().pose();
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        // framebuffer textures are stored bottom-up: GUI top = v 1
        b.addVertex(m, x, y, 0).setUv(0f, 1f);
        b.addVertex(m, x, y + h, 0).setUv(0f, 0f);
        b.addVertex(m, x + w, y + h, 0).setUv(1f, 0f);
        b.addVertex(m, x + w, y, 0).setUv(1f, 1f);
        BufferUploader.drawWithShader(b.buildOrThrow());
        // back to the state found (normally the one a GUI render type leaves behind: no depth test, no blending)
        if (depth) RenderSystem.enableDepthTest();
        else RenderSystem.disableDepthTest();
        if (blend) RenderSystem.enableBlend();
        else RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    }
}
