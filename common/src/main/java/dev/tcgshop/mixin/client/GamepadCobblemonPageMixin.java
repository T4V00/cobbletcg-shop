package dev.tcgshop.mixin.client;

import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 2.3.0: controller support: LB / RB (Page Up / Page Down) on Cobblemon screens switch summary tabs, Pokedex info tabs,
 * PC boxes, wheel pages... Cobblemon's screens pass the keys they do not handle to Screen.keyPressed (or do not
 * override it), so a hook here reaches all of them without targeting Cobblemon classes; other screens are untouched.
 */
@Mixin(Screen.class)
public abstract class GamepadCobblemonPageMixin {
    @Inject(method = "keyPressed(III)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void tcgshop$cobblemonPage(int key, int scanCode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (key != GLFW.GLFW_KEY_PAGE_UP && key != GLFW.GLFW_KEY_PAGE_DOWN) return;
        if (dev.tcgshop.client.gamepad.compat.CobblemonHotspots.page((Screen) (Object) this, key == GLFW.GLFW_KEY_PAGE_DOWN)) {
            cir.setReturnValue(true);
        }
    }
}
