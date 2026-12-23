package dev.tcgshop.partners.games;

import dev.tcgshop.TcgShop;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 2.4.0: packets of the partner games.
 * <ul>
 *   <li>Act (c2s): what = one of the constants below, text = a guess or a puzzle kind, n = a quiz answer position or 1 when the
 *       client can show official card art, practice = the practice round instead of the daily one. Short on purpose:
 *       nothing else is accepted from a client.</li>
 *   <li>State (s2c): {@code {a: "puzzle"|"quiz"|"favours"|"none", ...}}, always with "sum" = {@link PartnerGames#write}.</li>
 * </ul>
 */
public final class GamePayloads {
    private GamePayloads() {}

    public static final String OPEN = "open", GUESS = "guess", NO_ART = "noart", SHARE = "share", QUIZ = "quiz", ANSWER = "answer", FAVOURS = "favours";

    public record Act(String what, String text, int n, boolean practice) implements CustomPacketPayload {
        public static final Type<Act> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "partner_game_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(16), Act::what,
                ByteBufCodecs.stringUtf8(48), Act::text, ByteBufCodecs.VAR_INT, Act::n, ByteBufCodecs.BOOL, Act::practice, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record State(CompoundTag data) implements CustomPacketPayload {
        public static final Type<State> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "partner_game_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::data, State::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }
}
