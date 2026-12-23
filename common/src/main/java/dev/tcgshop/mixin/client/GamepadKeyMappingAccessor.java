package dev.tcgshop.mixin.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 2.3.0: controller support: a bound combo counts as a key click (consumeClick) of any KeyMapping; the bound key tells
 * whether the physical key is still held when the controller lets go.
 */
@Mixin(KeyMapping.class)
public interface GamepadKeyMappingAccessor {
    @Accessor("clickCount")
    int tcgshop$getClickCount();

    @Accessor("clickCount")
    void tcgshop$setClickCount(int count);

    @Accessor("key")
    InputConstants.Key tcgshop$key();
}
