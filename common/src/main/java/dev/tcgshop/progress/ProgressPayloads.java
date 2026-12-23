package dev.tcgshop.progress;

import dev.tcgshop.TcgShop;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 2.2.0: progression payloads. Sync (server -> client): the HUD data (see {@link ProgressTracker#syncData}); every text
 * is a lang key derived from ids on the client, nothing is localized on the server. Act (client -> server):
 * {"a":"sync"} asks for a fresh Sync, {"a":"pin","id":"&lt;objective id&gt;"} pins an objective ("" = automatic).
 */
public final class ProgressPayloads {
    private ProgressPayloads() {}

    public record Sync(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Sync> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "progress_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Sync::data, Sync::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record Act(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Act> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "progress_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Act::data, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }
}
