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
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.4.0 (O, A6-02), server -> client: what changed in the General Binder sync since the last {@link CollectionSyncPayload}
 * or delta the server sent this player (CollectionService keeps that snapshot). The client applies it on top of what it
 * holds and ends up with exactly what a full CollectionSyncPayload would have given.
 * <ul>
 *   <li>put / removed: count entries set to that value / keys no longer in the map;</li>
 *   <li>freshAdded / freshRemoved: ids that became / stopped being new;</li>
 *   <li>stats, title, hasGeneral: always (small);</li>
 *   <li>wishlist, titles, specials + specialCounts: null when unchanged (then the client keeps its own).</li>
 * </ul>
 */
public record CollectionDeltaPayload(Map<String, Integer> put, List<String> removed, List<String> freshAdded, List<String> freshRemoved,
                                     List<Long> stats, String title, boolean hasGeneral, @Nullable List<String> wishlist,
                                     @Nullable List<String> titles, @Nullable List<ItemStack> specials,
                                     @Nullable List<Integer> specialCounts) implements CustomPacketPayload {
    public static final Type<CollectionDeltaPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "collection_delta"));

    private static final StreamCodec<RegistryFriendlyByteBuf, Map<String, Integer>> COUNTS =
            ByteBufCodecs.<RegistryFriendlyByteBuf, String, Integer, Map<String, Integer>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT);
    private static final StreamCodec<RegistryFriendlyByteBuf, List<String>> STRINGS = ByteBufCodecs.STRING_UTF8.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list());
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Long>> LONGS = ByteBufCodecs.VAR_LONG.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list());
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Integer>> INTS = ByteBufCodecs.VAR_INT.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list());
    private static final StreamCodec<RegistryFriendlyByteBuf, List<ItemStack>> STACKS = ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list());

    private static final int WISHLIST = 1, TITLES = 2, SPECIALS = 4, HAS_GENERAL = 8;

    public static final StreamCodec<RegistryFriendlyByteBuf, CollectionDeltaPayload> CODEC = new StreamCodec<>() {
        @Override
        public CollectionDeltaPayload decode(RegistryFriendlyByteBuf buf) {
            int flags = buf.readVarInt();
            Map<String, Integer> put = COUNTS.decode(buf);
            List<String> removed = STRINGS.decode(buf);
            List<String> freshAdded = STRINGS.decode(buf);
            List<String> freshRemoved = STRINGS.decode(buf);
            List<Long> stats = LONGS.decode(buf);
            String title = ByteBufCodecs.STRING_UTF8.decode(buf);
            List<String> wishlist = (flags & WISHLIST) != 0 ? STRINGS.decode(buf) : null;
            List<String> titles = (flags & TITLES) != 0 ? STRINGS.decode(buf) : null;
            List<ItemStack> specials = null;
            List<Integer> specialCounts = null;
            if ((flags & SPECIALS) != 0) {
                specials = STACKS.decode(buf);
                specialCounts = INTS.decode(buf);
            }
            return new CollectionDeltaPayload(put, removed, freshAdded, freshRemoved, stats, title, (flags & HAS_GENERAL) != 0,
                    wishlist, titles, specials, specialCounts);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, CollectionDeltaPayload p) {
            boolean sp = p.specials != null && p.specialCounts != null;
            buf.writeVarInt((p.wishlist != null ? WISHLIST : 0) | (p.titles != null ? TITLES : 0) | (sp ? SPECIALS : 0) | (p.hasGeneral ? HAS_GENERAL : 0));
            COUNTS.encode(buf, p.put);
            STRINGS.encode(buf, p.removed);
            STRINGS.encode(buf, p.freshAdded);
            STRINGS.encode(buf, p.freshRemoved);
            LONGS.encode(buf, p.stats);
            ByteBufCodecs.STRING_UTF8.encode(buf, p.title);
            if (p.wishlist != null) STRINGS.encode(buf, p.wishlist);
            if (p.titles != null) STRINGS.encode(buf, p.titles);
            if (sp) {
                STACKS.encode(buf, p.specials);
                INTS.encode(buf, p.specialCounts);
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() { return ID; }
}
