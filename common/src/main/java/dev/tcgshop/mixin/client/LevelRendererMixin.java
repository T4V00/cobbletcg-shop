package dev.tcgshop.mixin.client;

import dev.tcgshop.client.render.ShopBuffers;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.4.0 (O, A2-01): right after vanilla ends the block entity batches (chests, signs...), end the shop's batched render
 * types too, so they are drawn at the same point of the frame as before (before translucent terrain). Optional: if it
 * does not apply, ShopBuffers never registers its fixed buffers and the shop renders unbatched, as in 1.3.5.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Shadow @Final private RenderBuffers renderBuffers;

    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/OutlineBufferSource;endOutlineBatch()V"), require = 0)
    private void tcgshop$endShopBatches(CallbackInfo ci) {
        ShopBuffers.afterBlockEntities(renderBuffers.bufferSource());
    }
}
