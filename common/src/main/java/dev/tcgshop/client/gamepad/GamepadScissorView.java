package dev.tcgshop.client.gamepad;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.Nullable;

/** 2.3.0: controller support: GuiGraphics' scissor rectangle in effect (GamepadScissorMixin), null = none / unknown. */
public interface GamepadScissorView {
    @Nullable
    ScreenRectangle tcgshop$scissor();
}
