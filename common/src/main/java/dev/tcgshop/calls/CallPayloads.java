package dev.tcgshop.calls;

import dev.tcgshop.TcgShop;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.2.0: professor call payloads (pattern of duel/quests/QuestPayloads).
 * <ul>
 *   <li>Ring (s2c): {@code {id, prof, script, args[], ringTicks, pri, direct, ctx{...}}}. direct = the player placed the
 *       call (Calls app / call back): the client opens the call screen at once in "calling..." mode.</li>
 *   <li>State (s2c): {@code {a: "stop"|"missed"|"refused", id, why}}: the ring ended on the server (timeout, phone gone);
 *       2.4.0: {@code {a: "phone", silent, seen, log[{id, t, w, age, r, s}], contacts[{k, who, why, tier}]}}: the Calls app
 *       (see {@link PhoneContacts#write}).</li>
 *   <li>Act (c2s): {@code {a: "answer"|"decline"|"hangup"|"asked"|"dial"|"callback", id, q, msg}}; 2.4.0: + {@code phone_sync},
 *       {@code silent {on}}, {@code contact {k}}, {@code recent {n}}, {@code recents_seen}.</li>
 * </ul>
 * ctx = the progress snapshot the dialogue placeholders use (see {@link Calls#context}); nothing is localized on the
 * server.
 */
public final class CallPayloads {
    private CallPayloads() {}

    public record Ring(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Ring> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "call_ring"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Ring> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Ring::data, Ring::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record State(CompoundTag data) implements CustomPacketPayload {
        public static final Type<State> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "call_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::data, State::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record Act(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Act> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "call_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Act::data, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    // ------------------------------------------------------------------ NBT helpers (shared by both sides + selftest)

    /** The ring NBT of a call. */
    public static CompoundTag ringTag(CallQueue.Call c, int ringTicks, CompoundTag ctx) {
        CompoundTag t = new CompoundTag();
        t.putLong("id", c.id());
        t.putString("prof", c.prof());
        t.putString("script", c.script());
        ListTag args = new ListTag();
        for (String a : c.args()) args.add(StringTag.valueOf(a == null ? "" : a));
        t.put("args", args);
        t.putInt("ringTicks", ringTicks);
        t.putInt("pri", c.priority());
        t.putBoolean("direct", c.direct());
        t.put("ctx", ctx == null ? new CompoundTag() : ctx.copy());
        return t;
    }

    /** Reads a ring NBT back (unknown / missing fields get safe defaults). */
    public static CallQueue.Call readCall(CompoundTag t) {
        ListTag l = t.getList("args", Tag.TAG_STRING);
        List<String> args = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) args.add(l.getString(i));
        return new CallQueue.Call(t.getLong("id"), t.getString("script"), t.getString("prof"), t.getInt("pri"),
                args.toArray(new String[0]), t.getBoolean("direct"));
    }

    public static CompoundTag act(String a, long id) {
        CompoundTag t = new CompoundTag();
        t.putString("a", a);
        t.putLong("id", id);
        return t;
    }
}
