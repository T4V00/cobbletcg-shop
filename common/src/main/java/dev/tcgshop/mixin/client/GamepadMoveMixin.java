package dev.tcgshop.mixin.client;

import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 2.3.0: controller support: the left stick is analog movement (overrides the keys while it is tilted). */
@Mixin(KeyboardInput.class)
public abstract class GamepadMoveMixin {
    @Inject(method = "tick(ZF)V", at = @At("TAIL"), require = 0)
    private void tcgshop$gamepadMove(boolean sneaking, float sneakFactor, CallbackInfo ci) {
        dev.tcgshop.client.gamepad.GameControls.applyMovement((Input) (Object) this, sneaking, sneakFactor);
    }
}
