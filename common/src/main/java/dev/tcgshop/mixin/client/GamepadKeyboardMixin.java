package dev.tcgshop.mixin.client;

import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 2.3.0: controller support: real keyboard use (the controller steps back after a while without its own input). */
@Mixin(KeyboardHandler.class)
public abstract class GamepadKeyboardMixin {
    @Inject(method = "keyPress(JIIII)V", at = @At("HEAD"), require = 0)
    private void tcgshop$keyboardUsed(long window, int key, int scan, int action, int mods, CallbackInfo ci) {
        dev.tcgshop.client.gamepad.GamepadClient.onKeyboardMouse();
    }
}
