package dev.tcgshop.mixin;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 2.1.0: a mod NPC you right-click stops walking and looks at you for a while (dev.tcgshop.entity.NpcAttention).
 * Mob#interact (final, calls mobInteract) starts / refreshes the hold; the end of Mob#serverAiStep keeps it still.
 */
@Mixin(Mob.class)
public abstract class MobAttentionMixin {
    @Inject(method = "interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;", at = @At("HEAD"))
    private void tcgshop$npcAttention(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        Mob self = (Mob) (Object) this;
        if (hand == InteractionHand.MAIN_HAND && self instanceof dev.tcgshop.entity.TcgNpc) {
            if (!self.level().isClientSide) dev.tcgshop.entity.NpcAttention.focus(self, player);
            else dev.tcgshop.entity.NpcAttention.clientClick.accept(self); // 2.4.0: its screen may open next
        }
    }

    @Inject(method = "serverAiStep", at = @At("TAIL"))
    private void tcgshop$npcAttentionTick(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        if (!self.level().isClientSide) dev.tcgshop.entity.NpcAttention.tick(self);
    }
}
