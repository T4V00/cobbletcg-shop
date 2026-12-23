package dev.tcgshop.shop.sealed;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** 1.7.0: data component of a sealed product: kind = SealedKind.key, set = catalog set id. */
public record SealedData(String kind, String set) {
    public static final Codec<SealedData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("kind").forGetter(SealedData::kind),
            Codec.STRING.fieldOf("set").forGetter(SealedData::set)).apply(i, SealedData::new));
    public static final StreamCodec<ByteBuf, SealedData> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, SealedData::kind, ByteBufCodecs.STRING_UTF8, SealedData::set, SealedData::new);
}
