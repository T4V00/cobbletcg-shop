package dev.tcgshop.mixin.client;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 1.4.0 (O): the frame's frustums, so the always-rendered shop block entities can skip what is off screen (ClientCull). */
@Mixin(LevelRenderer.class)
public interface LevelRendererAccessor {
    @Accessor("cullingFrustum")
    Frustum tcgshop$cullingFrustum();

    @Accessor("capturedFrustum")
    @Nullable
    Frustum tcgshop$capturedFrustum();
}
