package dev.tcgshop.world;

import com.mojang.datafixers.util.Pair;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0 (Phase 5): explorer maps to our structures (Tower Map, TCG Gym Map). {@link #locate} queues the request; the
 * server runs at most ONE structure search per tick (ChunkGenerator.findNearestMapStructure, the vanilla explorer-map
 * search, skipping already-found structures is off so a map always points somewhere), then turns one of the item the
 * player used into a filled explorer map with a red X (renamed with mapNameKey). Per-player cooldown; chat keys
 * tcgshop.world.map.searching|none|cooldown|found.
 */
public final class StructureMaps {
    private StructureMaps() {}

    private record Job(UUID player, InteractionHand hand, Item item, HolderSet<Structure> targets, String mapNameKey, int radius,
                       @Nullable Consumer<BlockPos> onFound) {}

    private static final ArrayDeque<Job> QUEUE = new ArrayDeque<>();
    /** Player -> server tick when the next request is allowed. */
    private static final Map<UUID, Integer> COOLDOWN = new HashMap<>();
    private static boolean registered;

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        ServerEvents.TICK_END.register(StructureMaps::tick);
        ServerEvents.STOPPED.register(s -> { QUEUE.clear(); COOLDOWN.clear(); });
    }

    /**
     * Queues a search from the player's position; `hand` holds the map item that is turned into the explorer map.
     * 1.9.0: `radiusRings` is what vanilla findNearestMapStructure takes: rings of the structure set's placement grid, not chunks.
     */
    public static void locate(ServerPlayer p, InteractionHand hand, HolderSet<Structure> targets, String mapNameKey, int radiusRings,
                              int cooldownTicks, @Nullable Consumer<BlockPos> onFound) {
        MinecraftServer server = p.getServer();
        if (server == null) return;
        int now = server.getTickCount();
        Integer until = COOLDOWN.get(p.getUUID());
        if (until != null && now < until) {
            p.displayClientMessage(Component.translatable("tcgshop.world.map.cooldown", (until - now + 19) / 20).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        for (Job j : QUEUE) if (j.player().equals(p.getUUID())) return;
        ItemStack held = p.getItemInHand(hand);
        if (held.isEmpty()) return;
        COOLDOWN.put(p.getUUID(), now + Math.max(0, cooldownTicks));
        QUEUE.add(new Job(p.getUUID(), hand, held.getItem(), targets, mapNameKey, Math.max(1, radiusRings), onFound));
        p.displayClientMessage(Component.translatable("tcgshop.world.map.searching").withStyle(ChatFormatting.GRAY), true);
    }

    private static void tick(MinecraftServer server) {
        Job j = QUEUE.poll();
        if (j == null) return;
        ServerPlayer p = server.getPlayerList().getPlayer(j.player());
        if (p == null || p.isRemoved()) return;
        ServerLevel level = p.serverLevel();
        Pair<BlockPos, Holder<Structure>> found;
        try {
            found = level.getChunkSource().getGenerator().findNearestMapStructure(level, j.targets(), p.blockPosition(), j.radius(), false);
        } catch (RuntimeException e) {
            TcgShop.LOGGER.warn("[maps] structure search failed", e);
            found = null;
        }
        if (found == null) {
            COOLDOWN.remove(p.getUUID()); // nothing was used up: the player may try again elsewhere at once
            p.displayClientMessage(Component.translatable("tcgshop.world.map.none").withStyle(ChatFormatting.GRAY), false);
            return;
        }
        if (!takeOne(p, j.hand(), j.item())) return; // the item is gone (dropped, stored): no map
        BlockPos pos = found.getFirst();
        ItemStack map = MapItem.create(level, pos.getX(), pos.getZ(), (byte) 2, true, true);
        MapItem.renderBiomePreviewMap(level, map);
        MapItemSavedData.addTargetDecoration(map, pos, "+", MapDecorationTypes.RED_X);
        map.set(DataComponents.ITEM_NAME, Component.translatable(j.mapNameKey()));
        if (p.getItemInHand(j.hand()).isEmpty()) p.setItemInHand(j.hand(), map);
        else if (!p.getInventory().add(map)) p.drop(map, false);
        int dist = (int) Math.round(Math.sqrt(p.blockPosition().distSqr(new BlockPos(pos.getX(), p.getBlockY(), pos.getZ()))));
        p.displayClientMessage(Component.translatable("tcgshop.world.map.found", Component.translatable(j.mapNameKey()), dist)
                .withStyle(ChatFormatting.GOLD), false);
        p.playNotifySound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.PLAYERS, 1f, 1f);
        if (j.onFound() != null) {
            try {
                j.onFound().accept(pos);
            } catch (RuntimeException e) {
                TcgShop.LOGGER.warn("[maps] onFound failed", e);
            }
        }
    }

    /** Uses up one of `item`: from that hand first, else from anywhere in the inventory. */
    private static boolean takeOne(ServerPlayer p, InteractionHand hand, Item item) {
        ItemStack h = p.getItemInHand(hand);
        if (h.is(item)) {
            h.shrink(1);
            return true;
        }
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) {
                s.shrink(1);
                return true;
            }
        }
        return false;
    }
}
