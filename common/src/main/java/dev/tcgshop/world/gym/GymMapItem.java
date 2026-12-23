package dev.tcgshop.world.gym;

import dev.tcgshop.world.StructureMaps;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 1.9.0 (Phase 5b): the TCG Gym Map (phone Store and Wholesaler). Use it in the Overworld: the server looks for the
 * nearest gym whose badge you do not have yet (all 15 once you have every badge; queued, one search per tick,
 * per-player cooldown, see StructureMaps) and turns the map into an explorer map with a red X on it.
 */
public class GymMapItem extends Item {
    public GymMapItem(Properties settings) {
        super(settings);
    }

    /** The gym structures still worth a visit for that player (unbeaten leaders; every gym once all are beaten). */
    public static List<Holder<Structure>> targets(ServerPlayer p) {
        Registry<Structure> reg = p.serverLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        GymState.Player ps = GymState.get(p.getServer()).peek(p.getUUID());
        Set<String> badges = ps == null ? Set.of() : ps.badges;
        List<Holder<Structure>> out = new ArrayList<>(), all = new ArrayList<>();
        for (GymLeaders.Leader l : GymLeaders.ALL) {
            var h = reg.getHolder(Gyms.structureKey(l.type()));
            if (h.isEmpty()) continue;
            all.add(h.get());
            if (!badges.contains(l.type())) out.add(h.get());
        }
        return out.isEmpty() ? all : out;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResultHolder.success(st);
        // 1.9.0: no gyms generate: the search would walk every ring for nothing (and stall the server)
        if (!dev.tcgshop.world.WorldLootConfig.INSTANCE.tcgGymsEnabled) {
            sp.displayClientMessage(Component.translatable("tcgshop.world.map.none").withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(st);
        }
        List<Holder<Structure>> t = targets(sp);
        if (t.isEmpty()) {
            sp.displayClientMessage(Component.translatable("tcgshop.tcg_gym.map.none").withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(st);
        }
        GymConfig c = GymConfig.INSTANCE;
        StructureMaps.locate(sp, hand, HolderSet.direct(t), "tcgshop.tcg_gym.map.name", c.mapSearchRadius, c.mapCooldownSeconds * 20, null);
        return InteractionResultHolder.consume(st);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        tooltip.add(Component.translatable("tcgshop.tcg_gym.map.tip").withStyle(ChatFormatting.GRAY));
    }
}
