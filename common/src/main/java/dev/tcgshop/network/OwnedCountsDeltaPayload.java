package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.4.0 (O, A6-02), server -> client: what changed in the "owned" counts since the last {@link OwnedCountsPayload} or delta
 * the server sent this player: entries set to that value (put) and keys no longer in the map (removed).
 */
public record OwnedCountsDeltaPayload(Map<String, Integer> put, List<String> removed) implements CustomPacketPayload {
    public static final Type<OwnedCountsDeltaPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "owned_counts_delta"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OwnedCountsDeltaPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.<RegistryFriendlyByteBuf, String, Integer, Map<String, Integer>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT),
            OwnedCountsDeltaPayload::put,
            ByteBufCodecs.STRING_UTF8.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list()),
            OwnedCountsDeltaPayload::removed,
            OwnedCountsDeltaPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
