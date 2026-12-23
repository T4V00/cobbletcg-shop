package dev.tcgshop.world.tower;

import dev.tcgshop.world.StructureMaps;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.List;
import java.util.Optional;

/**
 * 1.9.0 (Phase 5): the Tower Map (sold by the Wholesaler). Use it in the Overworld: the server looks for the nearest
 * TCG Tower (queued, one search per tick, per-player cooldown, see StructureMaps) and turns it into an explorer map
 * with a red X on the tower.
 */
public class TowerMapItem extends Item {
    public TowerMapItem(Properties settings) {
        super(settings);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.success(st);
        // 1.9.0: no towers generate: the search would walk every ring for nothing (and stall the server)
        if (!dev.tcgshop.world.WorldLootConfig.INSTANCE.towerEnabled) {
            sp.displayClientMessage(Component.translatable("tcgshop.world.map.none").withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(st);
        }
        Optional<Holder.Reference<Structure>> h = sp.serverLevel().registryAccess().registryOrThrow(Registries.STRUCTURE).getHolder(TowerBlocks.STRUCTURE);
        if (h.isEmpty()) {
            sp.displayClientMessage(Component.translatable("tcgshop.world.map.none").withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(st);
        }
        TowerConfig c = TowerConfig.INSTANCE;
        StructureMaps.locate(sp, hand, HolderSet.direct(h.get()), "tcgshop.tower.map.name", c.mapSearchRadius, c.mapCooldownSeconds * 20, null);
        return InteractionResultHolder.consume(st);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        tooltip.add(Component.translatable("tcgshop.tower.map.tip").withStyle(ChatFormatting.GRAY));
    }
}
