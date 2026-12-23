package dev.tcgshop.mixin;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/**
 * 2.3.0: Ball Bandolier ground pickup. Before the vanilla pickup, a Poke Ball item entity the player may pick up (same
 * pickup delay / owner rules as vanilla) goes into the player's bandolier(s) first (bandolier.BallBandolier#pickup);
 * whatever does not fit stays on the entity and vanilla picks it up into the inventory as usual.
 */
@Mixin(ItemEntity.class)
public abstract class BandolierPickupMixin {
    @Shadow private UUID target;

    @Shadow public abstract boolean hasPickUpDelay();

    @Inject(method = "playerTouch(Lnet/minecraft/world/entity/player/Player;)V", at = @At("HEAD"), cancellable = true)
    private void tcgshop$bandolierPickup(Player player, CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (self.level().isClientSide || hasPickUpDelay() || self.isRemoved()) return;
        if (target != null && !target.equals(player.getUUID())) return;
        if (dev.tcgshop.bandolier.BallBandolier.pickup(self, player)) ci.cancel();
    }
}
