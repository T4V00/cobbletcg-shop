package dev.tcgshop.mixin.client;

import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.MeshData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.5.0 (Phase 1 test gate): counts immediate-mode draw calls for /tcgshop debug drawcalls. Count only. */
@Mixin(BufferUploader.class)
public abstract class BufferUploaderMixin {
    @Inject(method = "drawWithShader", at = @At("HEAD"), require = 0)
    private static void tcgshop$countDraw(MeshData mesh, CallbackInfo ci) {
        dev.tcgshop.debug.DrawCallCounter.onDraw();
    }
}
