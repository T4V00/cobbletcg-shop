package dev.tcgshop.mixin.client;

import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 2.3.0: controller support: container screens test the Shift keys directly (quick move on click), so while the
 * controller holds Shift in a menu both Shift keys read as down here too.
 */
@Mixin(InputConstants.class)
public abstract class GamepadShiftKeyMixin {
    @Inject(method = "isKeyDown(JI)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private static void tcgshop$gamepadShift(long window, int key, CallbackInfoReturnable<Boolean> cir) {
        if ((key == GLFW.GLFW_KEY_LEFT_SHIFT || key == GLFW.GLFW_KEY_RIGHT_SHIFT)
                && dev.tcgshop.client.gamepad.GamepadClient.shiftDown()) cir.setReturnValue(true);
    }
}
