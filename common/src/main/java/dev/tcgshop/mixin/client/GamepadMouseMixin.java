package dev.tcgshop.mixin.client;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 2.3.0: controller support: once per frame, before the game handles the accumulated mouse movement (camera turn,
 * screen hover / drag), the controller is polled and applied, so its cursor moves are handled in the same frame.
 * Real mouse use is reported too (the controller steps back after a while without its own input); the controller's
 * own synthetic events are told apart in GamepadClient.
 */
@Mixin(MouseHandler.class)
public abstract class GamepadMouseMixin {
    @Inject(method = "handleAccumulatedMovement()V", at = @At("HEAD"), require = 0)
    private void tcgshop$gamepadFrame(CallbackInfo ci) {
        dev.tcgshop.client.gamepad.GamepadClient.onFrame();
    }

    @Inject(method = "onPress(JIII)V", at = @At("HEAD"), require = 0)
    private void tcgshop$mousePressed(long window, int button, int action, int mods, CallbackInfo ci) {
        dev.tcgshop.client.gamepad.GamepadClient.onKeyboardMouse();
    }

    @Inject(method = "onScroll(JDD)V", at = @At("HEAD"), require = 0)
    private void tcgshop$mouseScrolled(long window, double xOffset, double yOffset, CallbackInfo ci) {
        dev.tcgshop.client.gamepad.GamepadClient.onKeyboardMouse();
    }

    @Inject(method = "onMove(JDD)V", at = @At("HEAD"), require = 0)
    private void tcgshop$mouseMoved(long window, double x, double y, CallbackInfo ci) {
        dev.tcgshop.client.gamepad.GamepadClient.onMouseMove(x, y);
    }
}
