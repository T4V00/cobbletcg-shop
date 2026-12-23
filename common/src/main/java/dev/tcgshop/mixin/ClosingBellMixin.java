package dev.tcgshop.mixin;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 2.1.1: the Closing Bell (item.ClosingBellItem) is used on an NPC before the NPC's own right-click (Mob#interact,
 * final, calls mobInteract): the mod's NPCs answer every click themselves (deal windows, offers, talk), so
 * Item#interactLivingEntity would never be reached. Only for the bell held in that hand and an NPC class the bell works
 * on (entity.ClosingBell#eligibleClass); everything else goes on unchanged, except that an NPC already rung out
 * ignores further right-clicks on the server (no deal / trade windows on its way out).
 */
@Mixin(Mob.class)
public abstract class ClosingBellMixin {
    @Inject(method = "interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;",
            at = @At("HEAD"), cancellable = true)
    private void tcgshop$closingBell(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        InteractionResult r = dev.tcgshop.item.ClosingBellItem.useOnNpc((Mob) (Object) this, player, hand);
        if (r != null) cir.setReturnValue(r);
    }
}
