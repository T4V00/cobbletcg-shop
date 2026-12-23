package dev.tcgshop.visitors;

import dev.tcgshop.TcgShop;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 2.0.0 (Phase 6): visiting NPC offers. Open (server -> client): an offer to confirm ("k" = sign | kid, with the
 * shown values and an "n" nonce). Act (client -> server): "a" = accept | decline with that nonce; the server
 * re-checks everything before anything moves.
 */
public final class VisitorPayloads {
    private VisitorPayloads() {}

    public record Open(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Open> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "visitor_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Open::data, Open::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record Act(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Act> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "visitor_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Act::data, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }
}
