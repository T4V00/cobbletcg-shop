package dev.tcgshop.client.render;

import dev.tcgshop.mixin.client.LevelRendererAccessor;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * 1.4.0 (O, A2-02): frustum test for block entity renderers that return shouldRenderOffScreen = true. Vanilla puts
 * those in a global list drawn every frame with no frustum test (NeoForge's getRenderBoundingBox does not exist on
 * Fabric), so a whole shop behind the player was still drawn. The renderers keep shouldRenderOffScreen = true (parts
 * outside the master's section must still draw) and return early when the box of everything they draw, floating labels
 * included, is outside the frame's frustum.
 *
 * <p>Only block entities of the client level are culled (Create contraptions, ponder scenes and other virtual levels
 * draw with their own transforms), never during an Iris shadow pass (shadows of off-screen things still fall on
 * screen), and everything is visible when there is no frustum yet. The box of each block entity is cached and rebuilt
 * when its block state changes (block entity positions never change).
 */
public final class ClientCull {
    private ClientCull() {}

    /** The world box of everything a renderer may draw for that block entity. */
    @FunctionalInterface
    public interface BoxFn<T extends BlockEntity> {
        AABB box(T be);
    }

    private record Cached(BlockState state, AABB box) {}

    private static final Map<BlockEntity, Cached> BOXES = new WeakHashMap<>();

    /** Is any of that block entity's box inside the frame's frustum? (render thread; pass a static method reference) */
    public static <T extends BlockEntity> boolean visible(T be, BoxFn<T> fn) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || be.getLevel() != mc.level || mc.levelRenderer == null) return true;
        LevelRendererAccessor lr = (LevelRendererAccessor) mc.levelRenderer;
        Frustum f = lr.tcgshop$capturedFrustum();
        if (f == null) f = lr.tcgshop$cullingFrustum();
        if (f == null || shadowPass()) return true;
        BlockState st = be.getBlockState();
        Cached c = BOXES.get(be);
        if (c == null || c.state != st) {
            c = new Cached(st, fn.box(be));
            BOXES.put(be, c);
        }
        return f.isVisible(c.box);
    }

    /** Forget the cached boxes (disconnect). */
    public static void clear() {
        BOXES.clear();
    }

    // ---------------------------------------------------------------- Iris (optional, by reflection)

    private static MethodHandle irisShadow;
    private static boolean irisLooked;

    private static boolean shadowPass() {
        if (!irisLooked) {
            irisLooked = true;
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                Object inst = api.getMethod("getInstance").invoke(null);
                irisShadow = MethodHandles.publicLookup().findVirtual(api, "isRenderingShadowPass", MethodType.methodType(boolean.class)).bindTo(inst);
            } catch (Throwable ignored) { // no Iris
                irisShadow = null;
            }
        }
        if (irisShadow == null) return false;
        try {
            return (boolean) irisShadow.invokeExact();
        } catch (Throwable e) {
            irisShadow = null;
            return false;
        }
    }
}
