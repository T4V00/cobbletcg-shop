package dev.tcgshop.mixin.client;

import dev.tcgshop.client.ui.NightMode;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 2.2.1: night mode colour remap. Only while a light-palette screen has a remap scope open (NightMode.beginRemap, the
 * duel screen) and night mode is on: fills go through NightPalette.surface and plain text through NightPalette.ink.
 * Textures (card art, sleeves, icons) are blits and never pass here. Otherwise a field check and the colour unchanged.
 */
@Mixin(GuiGraphics.class)
public abstract class GuiGraphicsNightMixin {
    @ModifyVariable(method = "fill(Lnet/minecraft/client/renderer/RenderType;IIIIII)V", at = @At("HEAD"), argsOnly = true, ordinal = 5, require = 0)
    private int tcgshop$nightFill(int color) {
        return NightMode.fill(color);
    }

    @ModifyVariable(method = "fillGradient(Lcom/mojang/blaze3d/vertex/VertexConsumer;IIIIIII)V", at = @At("HEAD"), argsOnly = true, ordinal = 5, require = 0)
    private int tcgshop$nightGradientFrom(int color) {
        return NightMode.fill(color);
    }

    @ModifyVariable(method = "fillGradient(Lcom/mojang/blaze3d/vertex/VertexConsumer;IIIIIII)V", at = @At("HEAD"), argsOnly = true, ordinal = 6, require = 0)
    private int tcgshop$nightGradientTo(int color) {
        return NightMode.fill(color);
    }

    @ModifyVariable(method = "drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)I", at = @At("HEAD"), argsOnly = true, ordinal = 2, require = 0)
    private int tcgshop$nightText(int color) {
        return NightMode.text(color);
    }

    @ModifyVariable(method = "drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)I", at = @At("HEAD"), argsOnly = true, ordinal = 2, require = 0)
    private int tcgshop$nightTextSeq(int color) {
        return NightMode.text(color);
    }
}
