package dev.tcgshop.mixin.client;

import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** 2.3.0: controller support: only widgets the screen actually draws become snap targets. */
@Mixin(Screen.class)
public interface GamepadRenderablesAccessor {
    @Accessor("renderables")
    List<Renderable> tcgshop$renderables();
}
