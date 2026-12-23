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
 * Server -> client on join / data reload: price table and market parameters.
 * Sent only once; the day change goes in MarketDayPayload.
 * <p>1.6.0: with ~26,000 cards the plain map was ~1 MB, over the 1 MiB clientbound custom-payload limit (players would be
 * disconnected on join). Card prices are now grouped by id prefix ("masterball:&lt;set&gt;/cards/"), which writes each prefix
 * once: ~400 KB for the full catalog, values unchanged (still doubles).
 */
public record PriceSyncPayload(Map<String, Double> cardsUsd, Map<String, Double> sealedUsd, Map<String, Double> rarityMedianUsd,
                               Map<String, Double> gradedUsd, Market market, String economy) implements CustomPacketPayload {
    public static final Type<PriceSyncPayload> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "price_sync"));

    public record Market(double cdPerUsd, long seed, double volatility, long day) {
        static final StreamCodec<RegistryFriendlyByteBuf, Market> CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, Market::cdPerUsd,
                ByteBufCodecs.VAR_LONG, Market::seed,
                ByteBufCodecs.DOUBLE, Market::volatility,
                ByteBufCodecs.VAR_LONG, Market::day,
                Market::new);
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, Map<String, Double>> MAP =
            ByteBufCodecs.<RegistryFriendlyByteBuf, String, Double, Map<String, Double>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.DOUBLE);

    /** 1.6.0: card id -> price, grouped by everything up to and including the last '/' of the id. */
    static final StreamCodec<RegistryFriendlyByteBuf, Map<String, Double>> GROUPED = StreamCodec.of(
            (buf, map) -> {
                Map<String, Map<String, Double>> groups = new java.util.LinkedHashMap<>();
                for (Map.Entry<String, Double> e : map.entrySet()) {
                    String k = e.getKey();
                    int cut = k.lastIndexOf('/') + 1;
                    groups.computeIfAbsent(k.substring(0, cut), x -> new java.util.LinkedHashMap<>()).put(k.substring(cut), e.getValue());
                }
                buf.writeVarInt(groups.size());
                for (Map.Entry<String, Map<String, Double>> g : groups.entrySet()) {
                    buf.writeUtf(g.getKey());
                    buf.writeVarInt(g.getValue().size());
                    for (Map.Entry<String, Double> e : g.getValue().entrySet()) {
                        buf.writeUtf(e.getKey());
                        buf.writeDouble(e.getValue());
                    }
                }
            },
            buf -> {
                int groups = buf.readVarInt();
                Map<String, Double> out = new HashMap<>();
                for (int i = 0; i < groups; i++) {
                    String prefix = buf.readUtf();
                    int n = buf.readVarInt();
                    for (int j = 0; j < n; j++) {
                        String leaf = buf.readUtf();
                        out.put(prefix + leaf, buf.readDouble());
                    }
                }
                return out;
            });

    public static final StreamCodec<RegistryFriendlyByteBuf, PriceSyncPayload> CODEC = StreamCodec.composite(
            GROUPED, PriceSyncPayload::cardsUsd,
            MAP, PriceSyncPayload::sealedUsd,
            MAP, PriceSyncPayload::rarityMedianUsd,
            MAP, PriceSyncPayload::gradedUsd,
            Market.CODEC, PriceSyncPayload::market,
            ByteBufCodecs.stringUtf8(262_144), PriceSyncPayload::economy,
            PriceSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
