package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 2.4.0. Client -> server: a screen that belongs to this NPC is open (heartbeat, one per second) or was just closed.
 * The server decides whether to believe it (dev.tcgshop.entity.NpcAttention#beat).
 */
public record NpcTalkPayload(int entityId, boolean open) implements CustomPacketPayload {
    public static final Type<NpcTalkPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "npc_talk"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NpcTalkPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, NpcTalkPayload::entityId, ByteBufCodecs.BOOL, NpcTalkPayload::open, NpcTalkPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
