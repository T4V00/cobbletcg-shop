package dev.tcgshop.bandolier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * 2.3.0: the contents of a Ball Bandolier (data component tcgshop:bandolier): ball item id -> count (sorted, immutable,
 * never a zero or negative count) and whether it picks balls up from the ground.
 */
public record BandolierData(Map<String, Integer> balls, boolean autoPickup) {
    public static final BandolierData EMPTY = new BandolierData(Map.of(), true);

    public BandolierData {
        balls = Collections.unmodifiableMap(BandolierMath.clean(balls));
    }

    public static final Codec<BandolierData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("balls", Map.of()).forGetter(BandolierData::balls),
            Codec.BOOL.optionalFieldOf("auto_pickup", true).forGetter(BandolierData::autoPickup)
    ).apply(i, BandolierData::new));

    public static final StreamCodec<ByteBuf, BandolierData> PACKET_CODEC = StreamCodec.composite(
            ByteBufCodecs.<ByteBuf, String, Integer, Map<String, Integer>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT, 512),
            BandolierData::balls,
            ByteBufCodecs.BOOL, BandolierData::autoPickup,
            BandolierData::new);

    public int count(String id) {
        return balls.getOrDefault(id, 0);
    }

    public long total() {
        return BandolierMath.total(balls);
    }

    /** A copy with {@code delta} more (or fewer) of that ball, within [0, cap]. */
    public BandolierData add(String id, long delta, int cap) {
        TreeMap<String, Integer> m = BandolierMath.with(balls, id, delta, cap);
        return new BandolierData(m, autoPickup);
    }

    public BandolierData withAutoPickup(boolean on) {
        return new BandolierData(balls, on);
    }
}
