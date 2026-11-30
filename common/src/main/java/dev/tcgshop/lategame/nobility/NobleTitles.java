package dev.tcgshop.lategame.nobility;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.buyout.DonBuyout;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.milestones.Milestones;
import dev.tcgshop.lategame.prestige.Prestige;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.phone.PhonePayloads;
import dev.tcgshop.pricing.PriceService;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C2 item 39) Noble titles, bought in order (EmpireConfig.noblePrices): Baron, Viscount, Count, Marquis, Duke,
 * Archduke, Emperor of the TCG; buying out Don Cobbledome's title adds "Don of the TCG" (index {@link #DON}). The player
 * picks which owned title is shown (or none); a newly bought one is shown at once.
 * <p>
 * Above the player's name every client draws one line with the shown title, the prestige rank (Prestige) and the
 * milestone badge (Milestones): the "badge line". This class keeps every client's copy: on join the joining player gets
 * every online player's line and the others get theirs; any change is sent to everyone (PhonePayloads.Apps k = "nobles",
 * client: lategame.nobility.client.NobleClient). Save: Empire.data(player, "nobles") = {n (titles owned), show (-1 = none)}.
 */
public final class NobleTitles implements EmpireSystem {
    public static final String ID = "nobles";
    public static final int COUNT = 7, DON = 7;

    private static EmpireConfig c() {
        return EmpireConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 60; }
    @Override public long defaultUnlockPrice() { return 100_000_000L; }
    @Override public String icon() { return "minecraft:name_tag"; }
    @Override public boolean enabled() { return c().noblesEnabled; }

    public static void register() {
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> {
            sendAll(p);
            broadcast(p);
        }));
    }

    static int owned(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        return d == null ? 0 : Math.max(0, Math.min(COUNT, d.getInt("n")));
    }

    /** Shown title: 0-6 noble, 7 Don of the TCG, -1 none. */
    static int shown(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        int s = d == null ? -1 : d.contains("show") ? d.getInt("show") : owned(server, player) - 1;
        if (s == DON) return DonBuyout.crowned(server, player) ? DON : -1;
        return s >= 0 && s < owned(server, player) ? s : -1;
    }

    /** Badge line of a player: {title (-1 none), prestige level, milestone tier}. */
    static CompoundTag entry(MinecraftServer server, UUID player) {
        CompoundTag e = new CompoundTag();
        e.putUUID("u", player);
        e.putInt("t", shown(server, player));
        e.putInt("p", Prestige.level(server, player));
        e.putInt("m", Milestones.badge(server, player));
        e.putInt("f", dev.tcgshop.lategame.charity.Foundations.shownTitle(server, player)); // 1.3 (C6): philanthropy rank title (-1 none)
        return e;
    }

    private static void send(ServerPlayer to, ListTag l, boolean full) {
        if (!Net.INSTANCE.canSend(to, PhonePayloads.Apps.ID)) return;
        CompoundTag d = new CompoundTag();
        d.putString("k", "nobles");
        d.putBoolean("full", full);
        d.put("l", l);
        Net.INSTANCE.send(to, new PhonePayloads.Apps(d));
    }

    /** Every online player's badge line to that player (on join). */
    static void sendAll(ServerPlayer to) {
        ListTag l = new ListTag();
        for (ServerPlayer o : to.server.getPlayerList().getPlayers()) l.add(entry(to.server, o.getUUID()));
        send(to, l, true);
    }

    /** This player's badge line to everyone (after a change: title, prestige, milestone). */
    public static void broadcast(ServerPlayer p) {
        ListTag l = new ListTag();
        l.add(entry(p.server, p.getUUID()));
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) send(o, l.copy(), false);
    }

    /** DonBuyout: the last piece adds "Don of the TCG" and shows it. */
    public static void onCrowned(ServerPlayer p) {
        CompoundTag d = Empire.data(p.server, p.getUUID(), ID);
        d.putInt("show", DON);
        Empire.dirty(p.server);
        broadcast(p);
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        out.putInt("n", owned(p.server, p.getUUID()));
        out.putInt("show", shown(p.server, p.getUUID()));
        out.putBoolean("don", DonBuyout.crowned(p.server, p.getUUID()));
        out.putLongArray("prices", c().noblePrices.clone());
        out.putInt("prestige", Prestige.level(p.server, p.getUUID()));
        out.putInt("badge", Milestones.badge(p.server, p.getUUID()));
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer server = p.server;
        CompoundTag d = Empire.data(server, p.getUUID(), ID);
        int n = owned(server, p.getUUID());
        switch (a.getString("op")) {
            case "buy" -> {
                if (n >= COUNT || a.getInt("t") != n) break;
                long price = c().noblePrices[n];
                if (a.getLong("seen") != price) {
                    PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
                    break;
                }
                if (!EmpireKit.charge(p, price, "tcgshop.empire.sys.nobles.name")) break;
                d.putInt("n", n + 1);
                d.putInt("show", n);
                PhoneApps.notice(p, "success", "tcgshop.empire.sys.nobles.name", "tcgshop.noble.bought", PhoneApps.KEY_ARG + "tcgshop.noble." + n,
                        PriceService.format(price));
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1f, 0.9f);
                TcgShop.LOGGER.info("[empire] {} bought the noble title {} for {}", p.getGameProfile().getName(), n, price);
                if (c().announceNobles)
                    EmpireKit.broadcast(server, Component.translatable("tcgshop.noble.announce", p.getDisplayName(),
                            Component.translatable("tcgshop.noble." + n)).withStyle(ChatFormatting.GOLD));
            }
            case "show" -> {
                int t = a.getInt("t");
                if (t == -1 || (t >= 0 && t < n) || (t == DON && DonBuyout.crowned(server, p.getUUID()))) d.putInt("show", t);
                else break;
            }
            default -> { return; }
        }
        Empire.dirty(server);
        broadcast(p);
        Empire.send(p);
    }
}
