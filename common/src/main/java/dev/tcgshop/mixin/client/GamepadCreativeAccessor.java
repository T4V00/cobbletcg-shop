package dev.tcgshop.mixin.client;

import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 2.3.0: controller support: LB / RB switch the creative inventory tab (its tabs are not widgets). */
@Mixin(CreativeModeInventoryScreen.class)
public interface GamepadCreativeAccessor {
    @Accessor("selectedTab")
    static CreativeModeTab tcgshop$selectedTab() {
        throw new AssertionError();
    }

    @Invoker("selectTab")
    void tcgshop$selectTab(CreativeModeTab tab);
}
