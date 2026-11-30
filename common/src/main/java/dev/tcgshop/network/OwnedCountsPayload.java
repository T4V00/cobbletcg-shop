package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.2, server -> client: copies of each card (base card id) the player keeps in their own binders: their own General
 * Binder (plain copies, print variants, graded copies) and their own Personal Binder. The client adds the cards in its
 * inventory and shows the "owned / missing" badge (OwnedBadge). Always the player's OWN binders, whichever binder is
 * open on screen, so the badge and the server-side count (CollectionService.ownedCopies) agree. Sent on join and with
 * every collection sync (1.4.0: only when the counts changed, then as an OwnedCountsDeltaPayload after the first one).
 */
public record OwnedCountsPayload(Map<String, Integer> counts) implements CustomPacketPayload {
    public static final Type<OwnedCountsPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "owned_counts"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OwnedCountsPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.<RegistryFriendlyByteBuf, String, Integer, Map<String, Integer>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT),
            OwnedCountsPayload::counts, OwnedCountsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
