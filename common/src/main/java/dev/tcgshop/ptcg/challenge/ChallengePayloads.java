package dev.tcgshop.ptcg.challenge;

import dev.tcgshop.TcgShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.8.0: League "Challenges" tab → server. action: "start" / "continue" / "abandon"; id: the challenge id. The
 * server validates everything; the tab's data comes back in the League sync (Cosmetics.json → "challenges").
 */
public final class ChallengePayloads {
    private ChallengePayloads() {}

    public record Act(String action, String id) implements CustomPacketPayload {
        public static final Type<Act> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "challenge_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Act::action, ByteBufCodecs.STRING_UTF8, Act::id, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }
}
