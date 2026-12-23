package dev.tcgshop.mixin.client;

import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.5.0 (Phase 1 test gate): frame boundary for DrawCallCounter (flipFrame runs once per frame, at buffer swap). */
@Mixin(RenderSystem.class)
public abstract class RenderSystemFrameMixin {
    @Inject(method = "flipFrame", at = @At("HEAD"), require = 0, remap = false)
    private static void tcgshop$endFrame(long window, CallbackInfo ci) {
        dev.tcgshop.debug.DrawCallCounter.onFrame();
    }
}
