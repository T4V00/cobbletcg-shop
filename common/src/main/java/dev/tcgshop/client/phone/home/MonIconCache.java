package dev.tcgshop.client.phone.home;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.tcgshop.compat.client.CobblemonModelRender;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * 2.0.0: Pokémon heads for custom phone icons ({@code mon:<species>[:shiny]}). Each (species, shiny, size, GUI scale) is
 * drawn ONCE with Cobblemon's own model at runtime ({@link CobblemonModelRender#drawGui}, nothing bundled) into an
 * offscreen texture (like StyleBake) and blitted afterwards, so a home page of mon icons costs a few textured quads per
 * frame. At most one bake every {@link #BAKE_GAP_NS} (no hitch when a page of new icons appears), at most {@link #MAX}
 * textures (least recently used freed). Without Cobblemon, without a model, with Data saver or after any GL error:
 * false, and the caller draws its Poké Ball fallback.
 */
public final class MonIconCache {
    private MonIconCache() {}

    private static final int MAX = 96;
    private static final long BAKE_GAP_NS = 25_000_000L;
    /** Sentinel: that species has no model (never baked again this session). */
    private static final TextureTarget NONE = null;
    private static final Map<Key, TextureTarget> CACHE = new LinkedHashMap<>(64, 0.75f, true);

    /** Cache key; {@link #LOOKUP} is reused for lookups (render thread only), stored keys are copies. */
    private static final class Key {
        String species;
        boolean shiny;
        int size, scale;

        Key set(String species, boolean shiny, int size, int scale) {
            this.species = species;
            this.shiny = shiny;
            this.size = size;
            this.scale = scale;
            return this;
        }

        Key copy() { return new Key().set(species, shiny, size, scale); }

        @Override public boolean equals(Object o) {
            return o instanceof Key k && k.shiny == shiny && k.size == size && k.scale == scale && k.species.equals(species);
        }

        @Override public int hashCode() { return ((species.hashCode() * 31 + size) * 31 + scale) * 2 + (shiny ? 1 : 0); }
    }

    private static final Key LOOKUP = new Key();
    private static final Map<String, Boolean> NO_MODEL = new java.util.HashMap<>();
    private static final Set<String> SHINY = Set.of("shiny"), PLAIN = Set.of();
    private static boolean failed;
    private static long lastBake;
    private static final int[] SCISSOR = new int[4];

    /** Draws the baked head in the s x s box at (x, y). False: not available (draw a fallback). */
    public static boolean draw(GuiGraphics g, String species, boolean shiny, int x, int y, int s) {
        if (failed || s <= 0 || species.isEmpty() || PhoneClientConfig.dataSaver()) return false;
        Minecraft mc = Minecraft.getInstance();
        double gs = mc.getWindow().getGuiScale();
        int scale = Math.max(1, (int) Math.ceil(gs));
        Key key = LOOKUP.set(species, shiny, s, scale);
        TextureTarget t = CACHE.get(key);
        if (t == null) {
            if (NO_MODEL.containsKey(species)) return false;
            long now = System.nanoTime();
            if (now - lastBake < BAKE_GAP_NS) return false;
            lastBake = now;
            try {
                if (!CobblemonModelRender.available()) {
                    NO_MODEL.put(species, Boolean.TRUE);
                    return false;
                }
                if (!CobblemonModelRender.hasModel(species)) {
                    // 2.0.0: before Cobblemon's species sync (just joined) nothing has a model yet: retry later instead
                    // of caching "no model" for the whole session
                    if (!CobblemonModelRender.species().isEmpty()) NO_MODEL.put(species, Boolean.TRUE);
                    return false;
                }
                t = bake(g, mc, species, shiny, s, scale);
            } catch (RuntimeException | LinkageError e) {
                failed = true;
                dev.tcgshop.TcgShop.LOGGER.warn("Phone Pokémon icons disabled (Poké Ball icons instead)", e);
                mc.getMainRenderTarget().bindWrite(true);
                return false;
            }
            if (t == null) {
                if (!CobblemonModelRender.species().isEmpty()) NO_MODEL.put(species, Boolean.TRUE); // 2.0.0: see above
                return false;
            }
            CACHE.put(key.copy(), t);
            if (CACHE.size() > MAX) {
                Iterator<Map.Entry<Key, TextureTarget>> it = CACHE.entrySet().iterator();
                TextureTarget old = it.next().getValue();
                it.remove();
                if (old != null) old.destroyBuffers();
            }
        }
        blit(g, t, x, y, s);
        return true;
    }

    /** Frees every texture (disconnect). */
    public static void clear() {
        for (TextureTarget t : CACHE.values()) {
            try { if (t != null) t.destroyBuffers(); } catch (RuntimeException ignored) {}
        }
        CACHE.clear();
        NO_MODEL.clear();
    }

    private static TextureTarget bake(GuiGraphics ctx, Minecraft mc, String species, boolean shiny, int s, int scale) {
        ctx.flush(); // what was batched so far belongs to the main framebuffer
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        if (scissor) {
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, SCISSOR);
            RenderSystem.disableScissor(); // the phone's scissor is in screen pixels, not in this target's
        }
        TextureTarget t = new TextureTarget(s * scale, s * scale, true, Minecraft.ON_OSX);
        Matrix4f prevProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting prevSort = RenderSystem.getVertexSorting();
        boolean drawn;
        try {
            t.setClearColor(0f, 0f, 0f, 0f);
            t.clear(Minecraft.ON_OSX);
            t.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0f, s, s, 0f, 1000f, 21000f), VertexSorting.ORTHOGRAPHIC_Z);
            GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            // 2.0.0: drawBox, not drawGui: GuiGraphics.enableScissor works in MAIN window pixels (window height, GUI
            // scale), which lands outside this small target and clipped the whole model; the target itself is the box
            RenderSystem.enableScissor(0, 0, s * scale, s * scale);
            try {
                drawn = CobblemonModelRender.drawBox(g, species, shiny ? SHINY : PLAIN, 0, 0, s, -25f, false);
                g.flush();
            } finally {
                RenderSystem.disableScissor();
            }
        } catch (RuntimeException | LinkageError e) {
            t.destroyBuffers();
            throw e;
        } finally {
            RenderSystem.setProjectionMatrix(prevProj, prevSort);
            mc.getMainRenderTarget().bindWrite(true);
            if (scissor) RenderSystem.enableScissor(SCISSOR[0], SCISSOR[1], SCISSOR[2], SCISSOR[3]);
        }
        if (!drawn) {
            t.destroyBuffers();
            return NONE;
        }
        return t;
    }

    private static void blit(GuiGraphics ctx, TextureTarget t, int x, int y, int s) {
        ctx.flush(); // keep the order: the icon background goes under
        RenderSystem.setShaderTexture(0, t.getColorTextureId());
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.enableBlend();
        // the target holds colour already multiplied by its alpha (drawn with the GUI blend onto transparent black)
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        Matrix4f m = ctx.pose().last().pose();
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        // framebuffer textures are stored bottom-up: GUI top = v 1
        b.addVertex(m, x, y, 0).setUv(0f, 1f);
        b.addVertex(m, x, y + s, 0).setUv(0f, 0f);
        b.addVertex(m, x + s, y + s, 0).setUv(1f, 0f);
        b.addVertex(m, x + s, y, 0).setUv(1f, 1f);
        BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }
}
