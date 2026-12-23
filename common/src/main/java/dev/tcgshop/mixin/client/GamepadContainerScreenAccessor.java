package dev.tcgshop.mixin.client;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 2.3.0: controller support: inventory slots become snap targets (slot position = leftPos / topPos + slot.x / y). */
@Mixin(AbstractContainerScreen.class)
public interface GamepadContainerScreenAccessor {
    @Accessor("leftPos")
    int tcgshop$leftPos();

    @Accessor("topPos")
    int tcgshop$topPos();
}
