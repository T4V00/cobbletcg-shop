package dev.tcgshop.world.npcshop.events;

import dev.tcgshop.TcgShop;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 2.2.0: village event payloads. Open (server -> client): the event card of a shopkeeper (VillageEvents.cardData).
 * Act (client -> server): {"a": "register" | "play" | "retry" | "cashout" | "shop", "k": keeper entity id}.
 */
public final class VillageEventPayloads {
    private VillageEventPayloads() {}

    public record Open(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Open> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "vevent_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Open::data, Open::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record Act(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Act> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "vevent_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Act::data, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }
}
