package dev.tcgshop.poster;

import dev.tcgshop.TcgShop;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 2.0.0 poster payloads. Open (server -> client): {@code pos} (long) + {@code d} (the poster's {@link PosterData} tag),
 * opens the PosterScreen. Edit (client -> server): {@code pos} + {@code d} (the wanted data), validated by
 * {@link PosterServer}. Player PNGs never travel: only their file names.
 */
public final class PosterPayloads {
    private PosterPayloads() {}

    public record Open(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Open> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "poster_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Open::data, Open::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record Edit(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Edit> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "poster_edit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Edit> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Edit::data, Edit::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }
}
