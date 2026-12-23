package dev.tcgshop.shop;

import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.platform.Net;
import dev.tcgshop.TcgShop;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * 2.2.0 (misc, item 6): the two droppings switches.
 * <ul>
 *  <li>per shop: the owner (or a partner) flips Zone.droppings from the status window ({"a":"shop","zone":uuid,"on":bool});</li>
 *  <li>server: an operator (or the single-player host) flips CleanConfig.poopEnabled from Mod options ({"a":"server","on":bool}),
 *      saved to config/tcgshop-clean.json at once. The client asks for the current value first ({"a":"query"}): the reply tells it
 *      whether to show the row at all (operators only) and its state.</li>
 * </ul>
 * Everything is checked again on the server; Cleanliness does the work.
 */
public final class DroppingsToggle {
    private DroppingsToggle() {}

    public record Act(CompoundTag data) implements CustomPacketPayload {
        public static final Type<Act> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "droppings_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Act::data, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record State(CompoundTag data) implements CustomPacketPayload {
        public static final Type<State> ID = new Type<>(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "droppings_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::data, State::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    private static boolean registered;

    /** TcgShop init (both sides): the payloads and the server handler. Idempotent. */
    public static synchronized void register() {
        if (registered) return;
        registered = true;
        Net.INSTANCE.c2s(Act.ID, Act.CODEC);
        Net.INSTANCE.s2c(State.ID, State.CODEC);
        Net.INSTANCE.receive(Act.ID, (p, player) -> player.server.execute(() -> handle(player, p.data())));
    }

    /** May this player flip the server-wide switch (operator level 2, or the host of a single-player world)? */
    public static boolean mayEditServer(ServerPlayer p) {
        return p.hasPermissions(2) || p.server.isSingleplayerOwner(p.getGameProfile());
    }

    static void handle(ServerPlayer p, CompoundTag d) {
        switch (d.getString("a")) {
            case "shop" -> {
                if (d.hasUUID("zone")) Cleanliness.setDroppings(p, d.getUUID("zone"), d.getBoolean("on"));
            }
            case "server" -> {
                if (!mayEditServer(p)) {
                    p.displayClientMessage(Component.translatable("tcgshop.misc22.poop.not_op").withStyle(ChatFormatting.RED), true);
                } else if (CleanConfig.INSTANCE.poopEnabled != d.getBoolean("on")) {
                    CleanConfig.INSTANCE.poopEnabled = d.getBoolean("on");
                    CleanConfig.save();
                    TcgShop.LOGGER.info("[clean] {} turned shop droppings {} for the server", p.getGameProfile().getName(),
                            CleanConfig.INSTANCE.poopEnabled ? "on" : "off");
                    p.displayClientMessage(Component.translatable(CleanConfig.INSTANCE.poopEnabled ? "tcgshop.misc22.poop.server_on" : "tcgshop.misc22.poop.server_off")
                            .withStyle(CleanConfig.INSTANCE.poopEnabled ? ChatFormatting.GOLD : ChatFormatting.GREEN), false);
                }
                reply(p);
            }
            case "query" -> reply(p);
            default -> {}
        }
    }

    private static void reply(ServerPlayer p) {
        if (!Net.INSTANCE.canSend(p, State.ID)) return;
        CompoundTag t = new CompoundTag();
        t.putBoolean("op", mayEditServer(p));
        t.putBoolean("on", CleanConfig.INSTANCE.poopEnabled);
        Net.INSTANCE.send(p, new State(t));
    }

    // ------------------------------------------------------------------ client

    /** Client: last answer from the server (null = not asked yet / server without the switch). */
    public static volatile Boolean clientOp, clientServerOn;
    /** Client: called when a State arrives (the options screen rebuilds its row). */
    public static volatile Runnable clientListener;

    /** TcgShopClient.init: the State receiver (the client-only code lives in {@link Client}, never loaded on a server). */
    public static void clientInit() {
        Client.init();
    }

    /** 2.2.0: client-only half (Minecraft is referenced here only). */
    public static final class Client {
        private Client() {}

        static void init() {
            ClientPlatform.INSTANCE.receive(State.ID, p -> net.minecraft.client.Minecraft.getInstance().execute(() -> {
                clientOp = p.data().getBoolean("op");
                clientServerOn = p.data().getBoolean("on");
                Runnable r = clientListener;
                if (r != null) r.run();
            }));
        }
    }

    /** Client: sends one action ("query", "server" + on, "shop" + zone + on). False when the server lacks the switch. */
    public static boolean clientSend(CompoundTag d) {
        if (!ClientPlatform.INSTANCE.canSend(Act.ID)) return false;
        ClientPlatform.INSTANCE.send(new Act(d));
        return true;
    }
}
