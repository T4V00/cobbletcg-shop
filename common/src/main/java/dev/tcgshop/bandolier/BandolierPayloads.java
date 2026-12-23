package dev.tcgshop.bandolier;

import dev.tcgshop.TcgShop;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 2.3.0: Ball Bandolier payloads. State (server -> client): {"balls": {id: count}, "auto": bool, "cap": int,
 * "types": [every ball id the server knows], "open": bool (true = open the screen, false = refresh it if open)}.
 * Act (client -> server): {"a": action, "id": ball id, "slot": inventory slot, "all": bool}; see BallBandolier#act.
 */
public final class BandolierPayloads {
    private BandolierPayloads() {}

    public record State(CompoundTag data) implements CustomPacketPayload {
        public static final Type<State> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "bandolier_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::data, State::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record Act(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Act> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "bandolier_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Act::data, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }
}
