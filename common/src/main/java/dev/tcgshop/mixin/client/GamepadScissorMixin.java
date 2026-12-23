package dev.tcgshop.mixin.client;

import dev.tcgshop.client.gamepad.GamepadScissorView;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 2.3.0: controller support: remembers the scissor rectangle in effect (GUI coordinates; enableScissor / disableScissor
 * both end in applyScissor with the new top of the stack, already intersected, or null when none is left), so
 * Hotspots.add can clip a target to the visible part of a scrolled area.
 */
@Mixin(GuiGraphics.class)
public abstract class GamepadScissorMixin implements GamepadScissorView {
    @Unique
    @Nullable
    private ScreenRectangle tcgshop$scissor;

    @Inject(method = "applyScissor(Lnet/minecraft/client/gui/navigation/ScreenRectangle;)V", at = @At("HEAD"), require = 0)
    private void tcgshop$trackScissor(@Nullable ScreenRectangle rect, CallbackInfo ci) {
        tcgshop$scissor = rect;
    }

    @Override
    @Nullable
    public ScreenRectangle tcgshop$scissor() {
        return tcgshop$scissor;
    }
}
