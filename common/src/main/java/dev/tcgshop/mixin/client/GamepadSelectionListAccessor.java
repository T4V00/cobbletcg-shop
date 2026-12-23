package dev.tcgshop.mixin.client;

import net.minecraft.client.gui.components.AbstractSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 2.3.0: controller support: rows of vanilla lists (worlds, servers, packs...) become snap targets. */
@Mixin(AbstractSelectionList.class)
public interface GamepadSelectionListAccessor {
    @Invoker("getRowTop")
    int tcgshop$rowTop(int index);

    @Accessor("itemHeight")
    int tcgshop$itemHeight();
}
