package dev.tcgshop.mixin.client;

import dev.tcgshop.client.ui.NightMode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 2.2.1: night mode veil over the standard background (the blurred world / menu backdrop) of this mod's screens and the
 * MasterBall Traders API's (Official art settings...), drawn before their content. Screens with their own background
 * (binders, phone, duel) add the veil themselves.
 */
@Mixin(Screen.class)
public abstract class ScreenNightMixin {
    @Shadow
    public int width;
    @Shadow
    public int height;

    @Inject(method = "renderBackground(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("TAIL"), require = 0)
    private void tcgshop$nightVeil(GuiGraphics ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (NightMode.active() && NightMode.ours(this)) NightMode.veil(ctx, 0, 0, width, height);
    }
}
