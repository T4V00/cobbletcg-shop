package dev.tcgshop.social.friends;

import dev.tcgshop.TcgShop;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 2.0.0 (Phase 6): friends trading and sharing network. Act (client -> server, "a" = owners, share_card, share_page,
 * gift, trade_*, wonder_*) and Sync (server -> client, "k" = owners, trade, wonder, wonder_friends). The server
 * validates everything; the client only shows what it was sent.
 */
public final class FriendPayloads {
    private FriendPayloads() {}

    public record Act(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Act> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "friend_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Act::data, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record Sync(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Sync> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "friend_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Sync::data, Sync::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }
}
