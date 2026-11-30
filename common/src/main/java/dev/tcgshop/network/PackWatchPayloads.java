package dev.tcgshop.network;

import dev.tcgshop.TcgShop;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * 1.2 pack-opening spectators (dev.tcgshop.pack.PackSpectators). Purely visual: nothing in these payloads can give,
 * move or duplicate a card; the spectator's screen only draws what it gets.
 */
public final class PackWatchPayloads {
    private PackWatchPayloads() {}

    /** State kinds. */
    public static final int FULL = 0, PROGRESS = 1, END = 2;
    /** Opener phases (as in PackOpeningScreen). */
    public static final int PREPARING = 0, PACKS = 1, REVEAL = 2, SUMMARY = 3, CLOSED = 4;

    /**
     * Server -> spectator. FULL: the whole current group (packs, and the cards once they were cut) plus the progress;
     * before the cut (no cards yet) {@code damaged} holds which packs were already torn, and {@code reason} is an optional
     * subtitle key (a Box-Opening Gloves summary). PROGRESS: only phase / pack / card (PACKS: pack = the pack just torn,
     * card = packs torn so far); END: the opening is over (reason = translation key).
     */
    public record State(int kind, String opener, int phase, int pack, int card, int group, List<ResourceLocation> ripped,
                        List<Integer> tiers, List<List<ItemStack>> cards, List<List<Long>> prices, List<Boolean> damaged,
                        String reason) implements CustomPacketPayload {
        public static final Type<State> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "pack_watch"));
        private static final StreamCodec<io.netty.buffer.ByteBuf, List<ResourceLocation>> RL = ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list());
        private static final StreamCodec<io.netty.buffer.ByteBuf, List<Integer>> INTS = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list());
        private static final StreamCodec<RegistryFriendlyByteBuf, List<List<ItemStack>>> CARDS = ItemStack.LIST_STREAM_CODEC.apply(ByteBufCodecs.list());
        private static final StreamCodec<io.netty.buffer.ByteBuf, List<List<Long>>> PRICES = ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list()).apply(ByteBufCodecs.list());
        private static final StreamCodec<io.netty.buffer.ByteBuf, List<Boolean>> BOOLS = ByteBufCodecs.BOOL.apply(ByteBufCodecs.list());
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buf, s) -> {
            buf.writeVarInt(s.kind);
            buf.writeUtf(s.opener, 64);
            buf.writeVarInt(s.phase);
            buf.writeVarInt(s.pack);
            buf.writeVarInt(s.card);
            buf.writeVarInt(s.group);
            RL.encode(buf, s.ripped);
            INTS.encode(buf, s.tiers);
            CARDS.encode(buf, s.cards);
            PRICES.encode(buf, s.prices);
            BOOLS.encode(buf, s.damaged);
            buf.writeUtf(s.reason, 128);
        }, buf -> new State(buf.readVarInt(), buf.readUtf(64), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                RL.decode(buf), INTS.decode(buf), CARDS.decode(buf), PRICES.decode(buf), BOOLS.decode(buf), buf.readUtf(128)));

        public static State progress(String opener, int phase, int pack, int card, int group) {
            return new State(PROGRESS, opener, phase, pack, card, group, List.of(), List.of(), List.of(), List.of(), List.of(), "");
        }

        public static State end(String opener, String reason) {
            return new State(END, opener, CLOSED, 0, 0, 0, List.of(), List.of(), List.of(), List.of(), List.of(), reason);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** Act kinds. */
    public static final int PREF = 0, MY_PROGRESS = 1, UNWATCH = 2;

    /**
     * Client -> server. PREF: the opener allows being watched (flag); MY_PROGRESS: the opener's reveal progress
     * (phase, pack, card); UNWATCH: the spectator closed the view (flag = card holds the hash of the
     * opener's name, so a late UNWATCH never cancels a newer watch).
     */
    public record Act(int kind, int phase, int pack, int card, boolean flag) implements CustomPacketPayload {
        public static final Type<Act> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "pack_watch_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Act::kind, ByteBufCodecs.VAR_INT, Act::phase, ByteBufCodecs.VAR_INT, Act::pack,
                ByteBufCodecs.VAR_INT, Act::card, ByteBufCodecs.BOOL, Act::flag, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }
}
