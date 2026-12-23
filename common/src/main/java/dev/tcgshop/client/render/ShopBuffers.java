package dev.tcgshop.client.render;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import dev.masterball.api.client.images.CardTextures;
import dev.tcgshop.TcgShop;
import dev.tcgshop.mixin.client.BufferSourceAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.SequencedMap;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/**
 * 1.4.0 (O, A2-01): batches the constant render types of the shop renderers.
 *
 * <p>A {@link MultiBufferSource.BufferSource} draws (ends) the batch of a non-fixed render type every time a different
 * non-fixed type is requested. The display / booster box / slab renderers switch between white plastic, cardboard,
 * card faces and text on almost every quad, so a shop drew thousands of tiny batches per frame. Here the constant types
 * get their own fixed buffer in the main buffer source (like vanilla's chests and signs), so all of them are drawn
 * once per frame, whatever comes in between.
 *
 * <p>The buffers are added on the first frame by {@code LevelRendererMixin}, which also ends them right after the
 * vanilla block entity batches (before the translucent terrain, exactly where they were drawn before: drawing them in
 * the final {@code endBatch()} would put them behind glass and water). If that hook does not apply or the map cannot be
 * changed (another mod replaced it), nothing is registered and everything renders as before. The renderers never keep
 * a VertexConsumer across a getBuffer call of another type, so they are correct either way.
 */
public final class ShopBuffers {
    private static List<RenderType> types;
    private static boolean registered, failed;

    private ShopBuffers() {}

    /**
     * The batched types: the shop's plain/cardboard/print textures and the API's card and pack backs, then the
     * translucent glow and shrink wrap. Order matters: afterBlockEntities() and BufferSource.endBatch() (GUI flush)
     * draw the fixed buffers in this order, so every opaque batch must come before the translucent ones.
     */
    public static List<RenderType> types() {
        if (types == null) {
            List<RenderType> l = new ArrayList<>(ShopRenderers.batchedTypes());
            l.add(dev.masterball.api.client.RenderTypeCache.entityCutout(CardTextures.CARD_BACK));
            l.add(dev.masterball.api.client.RenderTypeCache.entityCutout(CardTextures.PACK_BACK));
            l.addAll(ShopRenderers.batchedTranslucentTypes());
            types = List.copyOf(l);
        }
        return types;
    }

    /** True once the types have fixed buffers in the main buffer source. */
    public static boolean active() {
        return registered;
    }

    /** From LevelRendererMixin (render thread), after the block entities of the frame: draw the batches. */
    public static void afterBlockEntities(MultiBufferSource.BufferSource bs) {
        List<RenderType> t = types();
        for (int i = 0; i < t.size(); i++) bs.endBatch(t.get(i)); // also ends a still-open shared batch of one of them
        if (!registered && !failed) register(bs, t);
    }

    private static void register(MultiBufferSource.BufferSource bs, List<RenderType> t) {
        try {
            SequencedMap<RenderType, ByteBufferBuilder> map = ((BufferSourceAccessor) bs).tcgshop$fixedBuffers();
            for (RenderType rt : t) if (!map.containsKey(rt)) map.put(rt, new ByteBufferBuilder(rt.bufferSize()));
            registered = true;
        } catch (Throwable e) { // immutable or replaced map (another renderer mod): keep the unbatched path
            failed = true;
            TcgShop.LOGGER.info("[MasterBall Traders Co.] shop render batching disabled: {}", e.toString());
        }
    }
}
