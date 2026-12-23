package dev.tcgshop.mixin.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 2.3.0: controller support: the hotspot frame of a screen (clickable areas registered while it draws, plus its vanilla
 * widgets and slots) opens and closes around renderWithTooltip; Shift reads as held while the controller holds it (and
 * Ctrl during a synthetic Ctrl+Tab).
 */
@Mixin(Screen.class)
public abstract class GamepadScreenMixin {
    @Inject(method = "renderWithTooltip(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("HEAD"), require = 0)
    private void tcgshop$hotspotsBegin(GuiGraphics ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        dev.tcgshop.client.gamepad.Hotspots.begin((Screen) (Object) this);
    }

    @Inject(method = "renderWithTooltip(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("TAIL"), require = 0)
    private void tcgshop$hotspotsEnd(GuiGraphics ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        dev.tcgshop.client.gamepad.Hotspots.finish((Screen) (Object) this);
    }

    @Inject(method = "hasShiftDown()Z", at = @At("HEAD"), cancellable = true, require = 0)
    private static void tcgshop$gamepadShift(CallbackInfoReturnable<Boolean> cir) {
        if (dev.tcgshop.client.gamepad.GamepadClient.shiftDown()) cir.setReturnValue(true);
    }

    /** LB / RB on a vanilla tab bar: a synthetic Ctrl+Tab (Ctrl reads as held only during that call). */
    @Inject(method = "hasControlDown()Z", at = @At("HEAD"), cancellable = true, require = 0)
    private static void tcgshop$gamepadControl(CallbackInfoReturnable<Boolean> cir) {
        if (dev.tcgshop.client.gamepad.GamepadClient.controlDown()) cir.setReturnValue(true);
    }
}
