package dev.tcgshop.social.friends;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.pack.PullEvents;
import dev.tcgshop.phone.PhoneMessages;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 2.0.0 (Phase 6, roadmap item 20): friends trading and sharing, server side. Registers the friend_act / friend_sync
 * payloads and routes the actions:
 * <ul>
 *   <li>{@link RemoteTrades}: the phone Trade app (friends online anywhere, others nearby; 1..N cards each side);</li>
 *   <li>{@link Gifts}: General Binder copies to a friend (offline: delivered on join);</li>
 *   <li>{@link Shares}: a card snapshot or a read-only Personal Binder page as a Messages item; "friends who own this";</li>
 *   <li>{@link WonderPick}: one of 5 face-down cards from a friend's recent pulls, daily.</li>
 * </ul>
 * Settings: config/tcgshop-social.json (SocialConfig v2). State: {@link FriendData} (tcgshop_friends2).
 */
public final class FriendSocial {
    private FriendSocial() {}

    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        Net.INSTANCE.c2s(FriendPayloads.Act.ID, FriendPayloads.Act.CODEC);
        Net.INSTANCE.s2c(FriendPayloads.Sync.ID, FriendPayloads.Sync.CODEC);
        Net.INSTANCE.receive(FriendPayloads.Act.ID, (p, player) -> player.server.execute(() -> {
            try {
                handle(player, p.data());
            } catch (Exception e) {
                TcgShop.LOGGER.warn("2.0.0: friend action {} failed for {}", p.data().getString("a"), player.getName().getString(), e);
            }
        }));
        PullEvents.register(WonderPick::onPull);
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> { if (!p.hasDisconnected()) Gifts.onJoin(p); }));
        PlayerEvents.LEAVE.register(p -> {
            RemoteTrades.leave(p);
            WonderPick.forget(p.getUUID());
            Shares.forget(p.getUUID());
        });
        ServerEvents.TICK_END.register(RemoteTrades::tick);
        ServerEvents.STOPPED.register(s -> {
            RemoteTrades.clear();
            WonderPick.clear();
            Shares.clear();
        });
    }

    static void handle(ServerPlayer p, CompoundTag d) {
        String a = d.getString("a");
        if (a.startsWith("trade_")) RemoteTrades.handle(p, d);
        else if (a.startsWith("wonder_")) WonderPick.handle(p, d);
        else if (a.equals("gift")) Gifts.handle(p, d);
        else if (a.equals("owners") || a.startsWith("share_")) Shares.handle(p, d);
    }

    // ------------------------------------------------------------------ shared helpers

    static void send(ServerPlayer p, CompoundTag d) {
        if (p != null && Net.INSTANCE.canSend(p, FriendPayloads.Sync.ID)) Net.INSTANCE.send(p, new FriendPayloads.Sync(d));
    }

    /** A notice in the phone (category "social", filtered by the phone's notification settings); kind success|error|info. */
    static void notice(ServerPlayer p, String kind, String key, Object... args) {
        if (p == null) return;
        dev.tcgshop.phone.PhoneApps.noticeCat(p, "social", kind, "tcgshop.social.n.title", key, args);
    }

    static boolean hasPhone(ServerPlayer p) {
        return p.getInventory().contains(st -> st.is(TcgItems.TCG_PHONE));
    }

    static long day(MinecraftServer s) {
        return PhoneMessages.day(s);
    }

    static dev.tcgshop.social.SocialConfig cfg() {
        return dev.tcgshop.social.SocialConfig.INSTANCE;
    }
}
