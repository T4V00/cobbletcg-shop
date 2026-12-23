package dev.tcgshop.mixin.client;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 2.3.0: controller support: the controller cursor moves, clicks and scrolls through the same MouseHandler paths as a
 * real mouse (GLFW callbacks), so hover, drag (mouseDragged) and release work in every screen.
 */
@Mixin(MouseHandler.class)
public interface GamepadMouseInvoker {
    @Invoker("onPress")
    void tcgshop$onPress(long window, int button, int action, int mods);

    @Invoker("onScroll")
    void tcgshop$onScroll(long window, double xOffset, double yOffset);

    @Invoker("onMove")
    void tcgshop$onMove(long window, double x, double y);
}
