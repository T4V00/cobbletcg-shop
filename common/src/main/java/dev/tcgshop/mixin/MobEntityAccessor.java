package dev.tcgshop.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Access to mob targets so that Minecraft monsters also attack the Scalpers. */
@Mixin(Mob.class)
public interface MobEntityAccessor {
    @Accessor("targetSelector")
    GoalSelector tcgshop$targetSelector();

    /** 2.1.1: the Closing Bell (entity.ClosingBell) drops the goals of an NPC it sends away. */
    @Accessor("goalSelector")
    GoalSelector tcgshop$goalSelector();
}
