package dev.tcgshop.poster.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.client.CobblemonModelRender;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;

/**
 * 2.0.0: one shared 2048x2048 {@link DynamicTexture} of 256 portrait slots (128x128), so every baked poster in a shop
 * draws through one render type. A portrait is baked once per (species, aspects, yaw): Cobblemon's GUI model draw into
 * an offscreen {@link TextureTarget} (the StyleBake method), read back with {@code downloadTexture}, flipped into the
 * atlas image and uploaded as a sub-rectangle. Silhouettes ({@link PosterSilhouette}) are painted straight into a
 * slot. Least-recently-used slots are reused past 256. Requests are queued from the renderer and baked at the end of
 * a client tick (outside world rendering), at most {@link #BAKES_PER_TICK} per tick. Freed on disconnect.
 */
public final class PosterAtlas {
    private PosterAtlas() {}

    public static final int SIZE = 2048, CELL = 128, ROW = SIZE / CELL, SLOTS = ROW * ROW;
    public static final float UV = CELL / (float) SIZE;
    static final int BAKES_PER_TICK = 2;
    public static final ResourceLocation LOC = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "dynamic/poster_atlas");

    private record Req(String key, String species, Set<String> aspects, int yaw, boolean silhouette) {}

    private static DynamicTexture tex;
    private static RenderType type;
    /** key -> slot, access order (get() = touch). */
    private static final LinkedHashMap<String, Integer> BY_KEY = new LinkedHashMap<>(SLOTS, 0.75f, true);
    private static final BitSet USED = new BitSet(SLOTS);
    private static final ArrayDeque<Req> QUEUE = new ArrayDeque<>();
    private static final Set<String> QUEUED = new HashSet<>();
    /** Keys whose model bake failed: drawn as silhouettes. */
    private static final Set<String> FAILED = new HashSet<>();
    private static TextureTarget target;
    private static boolean bakeOff, testDone;
    /** 2.0.0: creating the atlas failed: not retried (and nothing queued) until the next disconnect. */
    private static boolean createFailed;
    /** 2.0.0: client tick of the last draw of each slot; a slot drawn in the last two ticks is never evicted. */
    private static final int[] LAST_USE = new int[SLOTS];
    private static int now;

    /** Slot of a baked key (touching it), or -1. */
    public static int slot(String key) {
        Integer s = BY_KEY.get(key);
        if (s == null) return -1;
        LAST_USE[s] = now;
        return s;
    }

    public static boolean failed(String key) {
        return FAILED.contains(key);
    }

    /** Asks for a bake (no-op when baked or queued). {@code silhouette}: a seeded silhouette instead of a model. */
    public static void request(String key, String species, Set<String> aspects, int yaw, boolean silhouette) {
        if (createFailed || BY_KEY.containsKey(key) || !QUEUED.add(key)) return; // 2.0.0: no atlas, no queue
        if (QUEUE.size() > 512) { // a burst of new posters: keep the newest requests
            Req old = QUEUE.pollFirst();
            if (old != null) QUEUED.remove(old.key);
        }
        QUEUE.addLast(new Req(key, species, aspects, yaw, silhouette || bakeOff || !CobblemonModelRender.available()));
    }

    /** The cutout render type of the atlas (null until the texture exists). */
    public static RenderType renderType() {
        return type;
    }

    public static float u0(int slot) {
        return (slot % ROW) * UV;
    }

    public static float v0(int slot) {
        return (slot / ROW) * UV;
    }

    /** Client tick end: create the texture, bake a few queued portraits. */
    public static void tick(Minecraft mc) {
        now++;
        if (mc.level == null || QUEUE.isEmpty() || createFailed) return;
        if (tex == null && !create(mc)) return;
        for (int i = 0; i < BAKES_PER_TICK && !QUEUE.isEmpty(); i++) {
            Req r = QUEUE.pollFirst();
            QUEUED.remove(r.key);
            if (BY_KEY.containsKey(r.key)) continue;
            int slot = freeSlot();
            if (slot < 0) { // 2.0.0: every slot is in view: wait instead of evicting (and re-baking) a visible portrait
                if (QUEUED.add(r.key)) QUEUE.addFirst(r);
                break;
            }
            boolean ok = false;
            if (!r.silhouette) {
                ok = bakeModel(mc, r, slot);
                if (!ok) {
                    // 2.0.0: nothing stored under the model key: the renderer switches to its silhouette key, which
                    // then takes the single slot (was two slots per failed species)
                    FAILED.add(r.key);
                    USED.clear(slot);
                    continue;
                }
            }
            if (!ok) PosterSilhouette.paint(tex.getPixels(), (slot % ROW) * CELL, (slot / ROW) * CELL, CELL, r.species);
            upload(slot);
            USED.set(slot);
            BY_KEY.put(r.key, slot);
            LAST_USE[slot] = now;
            if (ok && !testDone && Boolean.getBoolean("tcgshop.posterBakeTest")) {
                testDone = true;
                PosterBakeTest.run(mc, r.species, r.aspects, r.yaw, slot);
            }
        }
    }

    private static boolean create(Minecraft mc) {
        try {
            tex = new DynamicTexture(SIZE, SIZE, true);
            tex.upload(); // all transparent
            mc.getTextureManager().register(LOC, tex);
            type = dev.masterball.api.client.RenderTypeCache.entityCutoutNoCull(LOC);
            return true;
        } catch (RuntimeException e) {
            TcgShop.LOGGER.warn("[posters] could not create the poster atlas (not retried until the next world)", e);
            createFailed = true; // 2.0.0: was retried (16 MB + a stack trace) every client tick
            if (tex != null) {
                try { tex.close(); } catch (RuntimeException ignored) {}
            }
            tex = null;
            type = null;
            QUEUE.clear();
            QUEUED.clear();
            return false;
        }
    }

    private static int freeSlot() {
        int s = USED.nextClearBit(0);
        if (s < SLOTS) return s;
        Iterator<Map.Entry<String, Integer>> it = BY_KEY.entrySet().iterator(); // eldest = least recently drawn
        if (!it.hasNext()) return -1;
        Map.Entry<String, Integer> e = it.next();
        if (now - LAST_USE[e.getValue()] <= 2) return -1; // 2.0.0: the eldest is still in view, so are all the others
        it.remove();
        return e.getValue();
    }

    private static void upload(int slot) {
        int sx = (slot % ROW) * CELL, sy = (slot / ROW) * CELL;
        tex.bind();
        tex.getPixels().upload(0, sx, sy, sx, sy, CELL, CELL, false, false, false, false);
    }

    /** Renders the model into the offscreen target and copies it (flipped) into the slot of the atlas image. */
    private static boolean bakeModel(Minecraft mc, Req r, int slot) {
        NativeImage img = renderOffscreen(mc, r.species, r.aspects, r.yaw);
        if (img == null) return false;
        try {
            NativeImage dst = tex.getPixels();
            int sx = (slot % ROW) * CELL, sy = (slot / ROW) * CELL;
            for (int y = 0; y < CELL; y++)
                for (int x = 0; x < CELL; x++) dst.setPixelRGBA(sx + x, sy + y, img.getPixelRGBA(x, CELL - 1 - y)); // framebuffers are bottom-up
            return true;
        } finally {
            img.close();
        }
    }

    /**
     * One portrait rendered offscreen exactly like the GUI path (CobblemonModelRender.drawBox at a 128 box, fresh
     * animation state), read back bottom-up. Null on failure (baking then stays off for the session). Caller closes.
     */
    static NativeImage renderOffscreen(Minecraft mc, String species, Set<String> aspects, int yaw) {
        if (bakeOff) return null;
        Matrix4f prevProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting prevSort = RenderSystem.getVertexSorting();
        Matrix4fStack mv = RenderSystem.getModelViewStack();
        mv.pushMatrix();
        NativeImage img = null;
        try {
            if (target == null) target = new TextureTarget(CELL, CELL, true, Minecraft.ON_OSX);
            target.setClearColor(0f, 0f, 0f, 0f);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            // the GUI camera of a 128 x 128 screen (same depth range and model view as GameRenderer's GUI pass)
            mv.translation(0f, 0f, -11000f);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0f, CELL, CELL, 0f, 1000f, 21000f), VertexSorting.ORTHOGRAPHIC_Z);
            GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            boolean drawn = CobblemonModelRender.drawBox(g, species, aspects, 0, 0, CELL, yaw, true);
            g.flush();
            if (!drawn) return null;
            img = new NativeImage(CELL, CELL, false);
            RenderSystem.bindTexture(target.getColorTextureId());
            img.downloadTexture(0, false);
            NativeImage out = img;
            img = null;
            return out;
        } catch (RuntimeException e) {
            bakeOff = true;
            TcgShop.LOGGER.warn("[posters] portrait baking disabled (silhouettes are drawn instead)", e);
            return null;
        } finally {
            if (img != null) img.close();
            RenderSystem.setProjectionMatrix(prevProj, prevSort);
            mv.popMatrix();
            RenderSystem.applyModelViewMatrix();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    /** The atlas texture id (bake test), -1 before creation. */
    static int textureId() {
        return tex == null ? -1 : tex.getId();
    }

    /** Disconnect: free the texture and every slot. */
    public static void clear() {
        BY_KEY.clear();
        USED.clear();
        QUEUE.clear();
        QUEUED.clear();
        FAILED.clear();
        createFailed = false;
        java.util.Arrays.fill(LAST_USE, 0);
        if (tex != null) {
            Minecraft.getInstance().getTextureManager().release(LOC);
            tex = null;
            type = null;
        }
        if (target != null) {
            target.destroyBuffers();
            target = null;
        }
    }
}
